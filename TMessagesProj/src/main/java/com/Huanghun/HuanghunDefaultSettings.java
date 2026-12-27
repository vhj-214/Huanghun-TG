package com.Huanghun;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import tw.nekomimi.nekogram.translate.Translator;
import xyz.nextalone.nagram.NaConfig;

/**
 * Huanghun plugin preset defaults, written directly in code.
 * No bundled/cloud backup data is read: every plugin feature that should be
 * on is switched on here. The preset is also the code-level default of
 * every ConfigItem (see fixedDefaultValue), so a fresh install, an app
 * clone (separate data dir) and a settings reset all start from exactly
 * the same values with no marker or backup data involved.
 */
public final class HuanghunDefaultSettings {
    private static final String PREFS_NAME = "huanghun_bootstrap";
    private static final String KEY_APPLIED = "builtin_default_settings_v1_applied";
    private static final String KEY_PRESET_V2_APPLIED = "huanghun_plugin_preset_v3_applied";
    private static final String KEY_PRESET_PENDING = "huanghun_plugin_preset_pending";
    private static final String KEY_DEFAULT_LANGUAGE_APPLIED = "official_zh_hans_language_applied";
    private static final String KEY_CHINESE_PREFERENCE_SEEDED = "official_zh_hans_preference_seeded_v2";
    private static final String KEY_TRANSLATION_PROVIDERS_APPLIED = "translation_providers_v1_applied";
    private static final String KEY_OUTGOING_AUTO_TRANSLATE_DISABLED = "outgoing_auto_translate_default_off_v1_applied";
    private static final String KEY_CUSTOM_SAVE_PATH_MIGRATED = "custom_save_path_v2_migrated";
    private static final String CUSTOM_SAVE_PATH = "黄昏-资料保存";
    public static final String OFFICIAL_SIMPLIFIED_CHINESE = "zh_hans";

    private HuanghunDefaultSettings() {
    }

    public static void applyForFreshInstall() {
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return;
        }
        SharedPreferences bootstrap = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean pending = readBooleanPreference(bootstrap, KEY_PRESET_PENDING, false);
        boolean presetApplied = readBooleanPreference(bootstrap, KEY_PRESET_V2_APPLIED, false);
        // Fresh install, explicit reset, or the one-time v2 restore for
        // installs whose preset diverged (app clones start from a separate
        // data dir and an old cloud backup could overwrite the preset;
        // reset used to clear the plugin
        // prefs but never re-applied the preset, and upgrades were skipped
        // by the old fresh-install-only gate).
        if (!pending && presetApplied) {
            return;
        }
        try {
            applyPresetDefaults();
            seedOfficialChinesePreference(context, pending || isFreshInstall(context));
            if (!bootstrap.edit()
                    .putBoolean(KEY_APPLIED, true)
                    .putBoolean(KEY_PRESET_V2_APPLIED, true)
                    .putBoolean(KEY_PRESET_PENDING, false)
                    .commit()) {
                throw new IllegalStateException("Unable to save Huanghun preset marker");
            }
        } catch (Throwable error) {
            FileLog.e(error);
        }
    }

    /** Called by the reset-settings entry before restart. */
    public static void requestPresetRestore() {
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return;
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_PRESET_PENDING, true)
                .putBoolean(KEY_PRESET_V2_APPLIED, false)
                .commit();
    }

    /**
     * Direct preset for Huanghun plugin features: features that should be
     * on are on. Boolean semantics are per-key: show/enable/use/save style
     * keys turn on, disable/hide/skip style keys turn off so the underlying
     * feature stays available. Explicit overrides below carry the old
     * hand-tuned preset values (without any personal/backup data).
     */
    public static void applyPresetDefaults() {
        NekoConfig.loadConfig(true);
        NaConfig.INSTANCE.loadConfig(true);
        Map<String, Boolean> overrides = presetBoolOverrides();
        for (ConfigItem item : NekoConfig.getConfigs()) {
            applyPresetItem(item, overrides);
        }
        for (ConfigItem item : NaConfig.INSTANCE.getConfigs()) {
            applyPresetItem(item, overrides);
        }
        // Explicit Huanghun defaults, fully user-editable afterwards.
        NekoConfig.customSavePath.setConfigString(CUSTOM_SAVE_PATH);
        NaConfig.INSTANCE.getCustomTitle().setConfigString("黄昏");
        NekoConfig.translationProvider.setConfigInt(Translator.providerGoogle);
        NaConfig.INSTANCE.getOutgoingAutoTranslateProvider().setConfigInt(Translator.providerYandex);
        NaConfig.INSTANCE.getSaveToChatSubfolder().setConfigBool(true);
        NekoConfig.loadConfig(true);
        NaConfig.INSTANCE.loadConfig(true);
        // Preset is the newest local state: a cloud backup must not
        // overwrite it on the next foreground pull.
        Context context = ApplicationLoader.applicationContext;
        if (context != null) {
            context.getSharedPreferences("nekocloud", Context.MODE_PRIVATE).edit()
                    .putLong("pending_auto_sync_at", System.currentTimeMillis())
                    .apply();
        }
    }

    /**
     * Code-level default for a plugin config item: the preset value.
     * ConfigItem's constructor routes every declared default through
     * here, so the preset is fixed in code and identical on every
     * install / app clone / reset, before any preference is written.
     * Explicit user edits are stored in preferences and still win.
     */
    public static Object fixedDefaultValue(String key, int type, Object declaredDefault) {
        if (key == null) {
            return declaredDefault;
        }
        switch (key) {
            case "CustomTitle":
                return "黄昏";
            case "customSavePath":
                return CUSTOM_SAVE_PATH;
            case "translationProvider":
                return Translator.providerGoogle;
            case "OutgoingAutoTranslateProvider":
                return Translator.providerYandex;
            default:
                break;
        }
        if (type == ConfigItem.configTypeBool) {
            Boolean override = presetBoolOverrides().get(key);
            return override != null ? override : presetBoolForKey(key);
        }
        return declaredDefault;
    }

    /** True for nkmrcfg keys whose value the preset fixes as default. */
    public static boolean isPresetManagedKey(String key) {
        return key != null && (presetBoolOverrides().containsKey(key)
                || "CustomTitle".equals(key) || "customSavePath".equals(key)
                || "translationProvider".equals(key)
                || "OutgoingAutoTranslateProvider".equals(key)
                || "SaveToChatSubfolder".equals(key));
    }

    private static void applyPresetItem(ConfigItem item, Map<String, Boolean> overrides) {
        if (item.type != ConfigItem.configTypeBool) {
            return;
        }
        Boolean override = overrides.get(item.key);
        item.setConfigBool(override != null ? override : presetBoolForKey(item.key));
    }

    private static boolean presetBoolForKey(String key) {
        String k = key.toLowerCase(Locale.ROOT);
        // Negative-semantics switches: off keeps the feature available.
        if (k.contains("disable") || k.contains("hide") || k.contains("dont")
                || k.contains("skip") || k.contains("ignore") || k.contains("noauto")
                || k.contains("block") && !k.contains("blockmutual")) {
            return false;
        }
        return true;
    }

    private static volatile Map<String, Boolean> presetOverridesCache;

    private static Map<String, Boolean> presetBoolOverrides() {
        Map<String, Boolean> cached = presetOverridesCache;
        if (cached != null) {
            return cached;
        }
        Map<String, Boolean> m = new HashMap<>();
        // Core Huanghun features on.
        m.put("localPremium", true);
        m.put("HuanghunAppleStyle", true);
        m.put("HuanghunBlockMutualGroupMessages", true);
        m.put("HuanghunActiveZoneEnabled", true);
        m.put("HuanghunLocalEditMessage", true);
        m.put("HuanghunLocalEditTime", true);
        m.put("HuanghunLocalEditAvatar", true);
        m.put("HuanghunLocalEditBio", true);
        m.put("HuanghunBuiltinCameraEnabled", true);
        m.put("HuanghunBuiltinVideoSound", true);
        m.put("HuanghunBuiltinRoundVideo", true);
        // Outgoing auto-translation stalls sending on slow provider calls:
        // off by default, user can still enable it manually.
        m.put("OutgoingAutoTranslate", false);
        // Mutually exclusive / layout-replacing options stay off by preset.
        m.put("HuanghunBuiltinSquareVideo", false);
        m.put("HuanghunBuiltinRectangleVideo", false);
        m.put("HuanghunVideoToGif", false);
        m.put("HuanghunSpecialAttentionEnabled", false);
        m.put("HuanghunCallVirtualCameraEnabled", false);
        m.put("HuanghunCallVirtualVideoSound", true);
        m.put("DisableInstantCamera", false);
        // Ghost mode preset: packets off and locked on.
        m.put("sendReadMessagePackets", false);
        m.put("sendReadStoriesPackets", false);
        m.put("sendOnlinePackets", false);
        m.put("sendUploadProgress", false);
        m.put("sendOfflinePacketAfterOnline", true);
        m.put("sendReadMessagePacketsLocked", true);
        m.put("sendReadStoriesPacketsLocked", true);
        m.put("sendOnlinePacketsLocked", true);
        m.put("sendUploadProgressLocked", true);
        m.put("sendOfflinePacketAfterOnlineLocked", true);
        m.put("markReadAfterSend", false);
        m.put("showGhostInDrawer", true);
        m.put("showGhostModeStatus", true);
        // Hand-tuned preset values kept from the original defaults.
        m.put("HidePhone", false);
        m.put("HideAllTab", false);
        m.put("DisableSystemAccount", false);
        m.put("DisableDialogsFloatingButton", false);
        m.put("DisableLinkPreviewByDefault", false);
        m.put("DontSendGreetingSticker", false);
        m.put("DontAutoPlayNextVoice", false);
        m.put("EnableSeparateArticleTranslator", false);
        m.put("CenterActionBarTitle", false);
        m.put("CustomTitleUserName", false);
        m.put("HideHelpSection", false);
        m.put("HidePremiumSection", false);
        m.put("HideReactions", false);
        m.put("KeepTranslatorPreferences", false);
        m.put("LlmUseContext", false);
        m.put("PushServiceTypeInAppDialog", false);
        m.put("RearVideoMessages", false);
        m.put("RegexFiltersEnableInChats", false);
        m.put("ShowRPCError", false);
        m.put("ShowSmallGIF", false);
        m.put("SortByUnread", false);
        m.put("TranslatorKeepMarkdown", false);
        m.put("TypefaceUseDefault", false);
        m.put("UseDeletedIcon", false);
        m.put("disableNotificationBubbles", false);
        m.put("hideGroupSticker", false);
        m.put("mapDriftingFixForGoogleMaps", false);
        m.put("sort_by_unread", false);
        m.put("sort_by_unmuted", false);
        m.put("sort_by_user", false);
        m.put("sort_by_contacts", false);
        // Historical preset: these negative-named switches were on.
        m.put("DisableStories", true);
        m.put("DisableAvatarBlur", true);
        m.put("DisableChannelMuteButton", true);
        m.put("DisableNumberRounding", true);
        m.put("DisableProximityEvents", true);
        m.put("DisableVibration", true);
        m.put("HideArchive", true);
        m.put("HideDividers", true);
        m.put("HideShareButtonInChannel", true);
        m.put("HideStoriesFromHeader", true);
        m.put("HideTimeForSticker", true);
        m.put("HideKeyboardOnChatScroll", true);
        m.put("disableChoosingSticker", true);
        m.put("disableSwipeToNextChannel", true);
        m.put("disableSwipeToNextTopic", true);
        m.put("hideSendAsChannel", true);
        m.put("SkipOpenLinkConfirm", true);
        m.put("SilentMessageByDefault", true);
        m.put("ConfirmAllLinks", false);
        m.put("UsePersianCalendar", false);
        m.put("DisplayPersianCalendarByLatin", false);
        m.put("EmojiUseDefault", false);
        presetOverridesCache = m;
        return m;
    }

    /**
     * Migrates the old bundled download directory names without overwriting a user-selected
     * custom directory. The migration is persisted once so the user can freely edit it later.
     */
    public static void migrateCustomSavePathIfNeeded() {
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return;
        }
        SharedPreferences bootstrap = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (readBooleanPreference(bootstrap, KEY_CUSTOM_SAVE_PATH_MIGRATED, false)) {
            return;
        }
        try {
            NekoConfig.loadConfig(true);
            String current = NekoConfig.customSavePath.String();
            if ("Nagram".equals(current) || "黄昏".equals(current)) {
                NekoConfig.customSavePath.setConfigString(CUSTOM_SAVE_PATH);
        NaConfig.INSTANCE.getCustomTitle().setConfigString("黄昏");
            }
            if (!bootstrap.edit().putBoolean(KEY_CUSTOM_SAVE_PATH_MIGRATED, true).commit()) {
                throw new IllegalStateException("Unable to save custom-save-path migration marker");
            }
        } catch (Throwable error) {
            FileLog.e(error);
        }
    }

    /**
     * One-time migration: existing installs may have outgoing
     * auto-translation stored on (the old preset turned every bool on).
     * Force it off once; afterwards the user may re-enable it manually
     * and that choice is kept.
     */
    public static void disableOutgoingAutoTranslateIfNeeded() {
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return;
        }
        SharedPreferences bootstrap = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (readBooleanPreference(bootstrap, KEY_OUTGOING_AUTO_TRANSLATE_DISABLED, false)) {
            return;
        }
        try {
            NaConfig.INSTANCE.loadConfig(true);
            NaConfig.INSTANCE.getOutgoingAutoTranslate().setConfigBool(false);
            if (!bootstrap.edit().putBoolean(KEY_OUTGOING_AUTO_TRANSLATE_DISABLED, true).commit()) {
                throw new IllegalStateException("Unable to save outgoing-auto-translate migration marker");
            }
        } catch (Throwable error) {
            FileLog.e(error);
        }
    }

    /**
     * Applies the user-selected translation providers once after an upgrade or a fresh install.
     * Later manual selections remain fully editable and are not overwritten on subsequent starts.
     */
    public static void applyTranslationProviderDefaultsIfNeeded() {
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return;
        }
        SharedPreferences bootstrap = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (readBooleanPreference(bootstrap, KEY_TRANSLATION_PROVIDERS_APPLIED, false)) {
            return;
        }
        try {
            NekoConfig.loadConfig(true);
            NaConfig.INSTANCE.loadConfig(true);
            NekoConfig.translationProvider.setConfigInt(Translator.providerGoogle);
            NaConfig.INSTANCE.getOutgoingAutoTranslateProvider().setConfigInt(Translator.providerYandex);
            if (!bootstrap.edit().putBoolean(KEY_TRANSLATION_PROVIDERS_APPLIED, true).commit()) {
                throw new IllegalStateException("Unable to save translation-provider migration marker");
            }
        } catch (Throwable error) {
            FileLog.e(error);
        }
    }

    /**
     * Seeds the official Chinese preference once before LocaleController is created.
     * This also upgrades Huanghun's previous English / zhcncc default without changing
     * users who had already selected a different language themselves.
     */
    public static void applyOfficialChineseDefaultIfNeeded() {
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return;
        }
        seedOfficialChinesePreference(context, false);
    }

    /** Returns true while the seeded zh-hans preference still needs its official remote pack. */
    public static boolean isOfficialChineseLanguagePending() {
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return false;
        }
        SharedPreferences bootstrap = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String language = readLanguagePreference(getLanguagePreferences(context));
        return readBooleanPreference(bootstrap, KEY_CHINESE_PREFERENCE_SEEDED, false)
                && OFFICIAL_SIMPLIFIED_CHINESE.equals(language)
                && !readBooleanPreference(bootstrap, KEY_DEFAULT_LANGUAGE_APPLIED, false);
    }

    /** Marks the bundled language preference as resolved without changing any later user choice. */
    public static void markOfficialChineseLanguageApplied() {
        Context context = ApplicationLoader.applicationContext;
        if (context != null) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_DEFAULT_LANGUAGE_APPLIED, true)
                    .apply();
        }
    }

    private static void seedOfficialChinesePreference(Context context, boolean force) {
        SharedPreferences bootstrap = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (readBooleanPreference(bootstrap, KEY_CHINESE_PREFERENCE_SEEDED, false)) {
            return;
        }
        SharedPreferences languagePreferences = getLanguagePreferences(context);
        String currentLanguage = readLanguagePreference(languagePreferences);
        boolean isPreviousHuanghunDefault = currentLanguage == null
                || "en".equalsIgnoreCase(currentLanguage)
                || "zhcncc".equalsIgnoreCase(currentLanguage)
                || "zh_cn".equalsIgnoreCase(currentLanguage);
        if (!force && !isPreviousHuanghunDefault) {
            return;
        }
        languagePreferences.edit().putString("language", OFFICIAL_SIMPLIFIED_CHINESE).apply();
        bootstrap.edit().putBoolean(KEY_CHINESE_PREFERENCE_SEEDED, true).apply();
    }

    private static SharedPreferences getLanguagePreferences(Context context) {
        // Match MessagesController's global account-0 preferences without forcing its large
        // constructor (and all of its typed preference reads) during early startup.
        return context.getSharedPreferences("mainconfig", Context.MODE_PRIVATE);
    }

    private static String readLanguagePreference(SharedPreferences preferences) {
        try {
            return preferences.getString("language", null);
        } catch (ClassCastException error) {
            FileLog.e("Ignoring malformed mainconfig.language preference", error);
            preferences.edit().remove("language").apply();
            return null;
        }
    }

    private static boolean readBooleanPreference(SharedPreferences preferences, String key, boolean defaultValue) {
        try {
            return preferences.getBoolean(key, defaultValue);
        } catch (ClassCastException error) {
            FileLog.e("Ignoring malformed " + PREFS_NAME + "." + key + " preference", error);
            preferences.edit().remove(key).apply();
            return defaultValue;
        }
    }

    /** Disable account-region language recommendation dialogs; manual language selection remains available. */
    public static boolean suppressSuggestedLanguageAlerts() {
        return true;
    }

    private static boolean isFreshInstall(Context context) {
        try {
            PackageInfo packageInfo = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return packageInfo.firstInstallTime == packageInfo.lastUpdateTime;
        } catch (Throwable error) {
            FileLog.e(error);
            return false;
        }
    }

}
