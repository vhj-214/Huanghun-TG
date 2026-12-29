package tw.nekomimi.nekogram.helpers;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.LinearLayout;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.radolyn.ayugram.messages.AyuSavePreferences;
import com.radolyn.ayugram.utils.AyuGhostPreferences;

import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.PushListenerController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import kotlin.text.StringsKt;
import tw.nekomimi.nekogram.DialogConfig;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import tw.nekomimi.nekogram.utils.AlertUtil;
import tw.nekomimi.nekogram.utils.FileUtil;
import tw.nekomimi.nekogram.utils.GsonUtil;
import tw.nekomimi.nekogram.utils.ShareUtil;
import xyz.nextalone.nagram.NaConfig;
import xyz.nextalone.nagram.helper.BookmarksHelper;
import xyz.nextalone.nagram.helper.LocalPeerColorHelper;
import xyz.nextalone.nagram.helper.LocalProfileGiftHelper;
import xyz.nextalone.nagram.helper.LocalPremiumStatusHelper;

public final class SettingsBackupHelper {
    // These preferences only keep account-scoped selections of app-private video files. The files
    // themselves remain on the device and are never embedded in a settings JSON export.
    private static final String HUANGHUN_BUILTIN_VIDEO_LIBRARY_PREFS = "huanghun_builtin_video_library";
    private static final String HUANGHUN_CALL_VIDEO_LIBRARY_PREFS = "huanghun_call_virtual_video_library";
    private static final String HUANGHUN_SIGN_IN_PREFS = "huanghun_sign_in";
    private static final String BACKUP_FORMAT = "huanghun-tg-settings-backup";
    private static final int BACKUP_VERSION = 1;
    private static final String PENDING_ACCOUNT_PREFS = "huanghun_pending_account_restore";
    private static final String PENDING_KEY_PREFIX = "account_";
    private static final int MAX_PENDING_ACCOUNTS = 100;
    private static final int MAX_PENDING_ENTRY_CHARS = 1_000_000;
    // Whole preference files that hold Huanghun plugin feature data and
    // therefore belong in every backup. Pet / video / camera files are
    // deliberately absent (huanghun_pets, the video libraries and the
    // dynamic-video-wallpaper files never leave the device), as are the
    // cloud transport's own settings (nekocloud: server address, device
    // registration flags) and one-time bootstrap markers.
    private static final String[] GLOBAL_EXTRA_PREFS = {
            "nekox_config",
            "bing_translator_config",
            "microsoft_translator_config",
            "nekoemojis",
            "nekorecentdialogs",
            "huanghun_glass_tuning",
            "huanghun_local_gifts",
            "huanghun_local_gifted_premium",
            "huanghun_wallet_local",
            // Seen marks for merged wallet transfers / gift records,
            // keyed "<uid>:<id>" inside each file. They must travel
            // with huanghun_wallet_local: restoring the credited
            // balance without them re-credits every transfer still
            // in the published state and re-inserts its chat record.
            "huanghun_wallet_transfers_seen",
            "huanghun_gift_records_seen",
            "gram_wallet"
    };
    // nkmrcfg keys that embed the account slot ("<prefix><slot>_...").
    // They are backed up per Telegram account (see extraPreferences) and
    // remapped to whatever slot that account occupies on restore, so
    // they are excluded from the global nkmrcfg dump.
    private static final String[] SLOT_KEY_PREFIXES = {
            "huanghun_comeback_",
            "localMessageText_",
            "localMessageDate_",
            "localMessageReaction_",
            "localProfileBio_"
    };
    private static final long PENDING_TTL_MS = 180L * 24 * 60 * 60 * 1000;

    public static String backupSettingsJson(boolean isCloud, int indentSpaces) throws JSONException {
        return backupSettingsJson(isCloud, indentSpaces, true);
    }

    public static String backupSettingsJson(boolean isCloud, int indentSpaces, boolean includeApiKeys) throws JSONException {
        JSONObject backup = new JSONObject();
        backup.put("format", BACKUP_FORMAT);
        backup.put("version", BACKUP_VERSION);

        JSONObject global = new JSONObject();
        ArrayList<String> userconfig = new ArrayList<>();
        userconfig.add("saveIncomingPhotos");
        userconfig.add("passcodeHash");
        userconfig.add("passcodeType");
        userconfig.add("autoLockIn");
        userconfig.add("useFingerprint");
        spToJSON("userconfing", global, userconfig::contains, includeApiKeys, isCloud);

        ArrayList<String> mainconfig = new ArrayList<>();
        mainconfig.add("saveToGallery");
        mainconfig.add("autoplayGifs");
        mainconfig.add("autoplayVideo");
        mainconfig.add("mapPreviewType");
        mainconfig.add("raiseToSpeak");
        mainconfig.add("customTabs");
        mainconfig.add("directShare");
        mainconfig.add("shuffleMusic");
        mainconfig.add("playOrderReversed");
        mainconfig.add("inappCamera");
        mainconfig.add("repeatMode");
        mainconfig.add("fontSize");
        mainconfig.add("bubbleRadius");
        mainconfig.add("ivFontSize");
        mainconfig.add("allowBigEmoji");
        mainconfig.add("streamMedia");
        mainconfig.add("saveStreamMedia");
        mainconfig.add("smoothKeyboard");
        mainconfig.add("pauseMusicOnRecord");
        mainconfig.add("streamAllVideo");
        mainconfig.add("streamMkv");
        mainconfig.add("suggestStickers");
        mainconfig.add("sortContactsByName");
        mainconfig.add("sortFilesByName");
        mainconfig.add("noSoundHintShowed");
        mainconfig.add("directShareHash");
        mainconfig.add("useThreeLinesLayout");
        mainconfig.add("archiveHidden");
        mainconfig.add("distanceSystemType");
        mainconfig.add("loopStickers");
        mainconfig.add("keepMedia");
        mainconfig.add("noStatusBar");
        mainconfig.add("lastKeepMediaCheckTime");
        mainconfig.add("searchMessagesAsListHintShows");
        mainconfig.add("searchMessagesAsListUsed");
        mainconfig.add("stickersReorderingHintUsed");
        mainconfig.add("textSelectionHintShows");
        mainconfig.add("scheduledOrNoSoundHintShows");
        mainconfig.add("lockRecordAudioVideoHint");
        mainconfig.add("disableVoiceAudioEffects");
        mainconfig.add("chatSwipeAction");
        if (!isCloud) mainconfig.add("theme");
        mainconfig.add("selectedAutoNightType");
        mainconfig.add("autoNightScheduleByLocation");
        mainconfig.add("autoNightBrighnessThreshold");
        mainconfig.add("autoNightDayStartTime");
        mainconfig.add("autoNightDayEndTime");
        mainconfig.add("autoNightSunriseTime");
        mainconfig.add("autoNightCityName");
        mainconfig.add("autoNightSunsetTime");
        mainconfig.add("autoNightLocationLatitude3");
        mainconfig.add("autoNightLocationLongitude3");
        mainconfig.add("autoNightLastSunCheckDay");
        mainconfig.add("lang_code");
        mainconfig.add("web_restricted_domains2");
        spToJSON("mainconfig", global, key -> mainconfig.contains(key) || key.startsWith("huanghun_"), includeApiKeys, isCloud);
        if (!isCloud) spToJSON("themeconfig", global, null, includeApiKeys, false);
        spToJSON("nkmrcfg", global, key -> !isSlotKey(key) && !key.startsWith("localProfileAvatar_"),
                includeApiKeys, isCloud);
        for (String extraPrefs : GLOBAL_EXTRA_PREFS) {
            spToJSON(extraPrefs, global, null, includeApiKeys, isCloud);
        }
        // Per-account passcode keys travel in extraPreferences (slot
        // remapped); only the global lock settings stay here.
        spToJSON("nekopasscode", global, key -> key.equals("settingsHash")
                || key.equals("hideSettings")
                || key.endsWith(String.valueOf(Integer.MAX_VALUE)), includeApiKeys, isCloud);
        backup.put("globalPreferences", global);
        backup.put("accountsByTelegramId", buildAccountBackups(includeApiKeys, isCloud));
        return backup.toString(indentSpaces);
    }

    private static JSONObject buildAccountBackups(boolean includeApiKeys, boolean isCloud) throws JSONException {
        JSONObject accounts = new JSONObject();
        Set<String> seenUserIds = new HashSet<>();
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            UserConfig userConfig = UserConfig.getInstance(account);
            long userId = userConfig.getClientUserId();
            if (!userConfig.isClientActivated() || userId <= 0) continue;
            String id = Long.toString(userId);
            if (!seenUserIds.add(id)) {
                FileLog.e("Skipping duplicate Telegram user ID in settings backup: " + id);
                continue;
            }

            JSONObject accountData = new JSONObject();
            JSONObject signIn = new JSONObject();
            SharedPreferences signInPrefs = ApplicationLoader.applicationContext.getSharedPreferences(HUANGHUN_SIGN_IN_PREFS, Activity.MODE_PRIVATE);
            copyPreference(signInPrefs, "enabled_" + account, signIn, "enabled", includeApiKeys);
            copyPreference(signInPrefs, "tasks_" + account, signIn, "tasks", includeApiKeys);
            if (!signIn.has("enabled")) signIn.put("enabled", false);
            if (!signIn.has("tasks")) signIn.put("tasks", "[]");
            accountData.put("signIn", signIn);

            JSONObject specialAttention = preferencesToJson(HuanghunSpecialAttentionHelper.getPreferencesName(account), null, includeApiKeys);
            if (!specialAttention.has("dialogs")) specialAttention.put("dialogs", "");
            if (!specialAttention.has("filter")) specialAttention.put("filter", HuanghunSpecialAttentionHelper.FILTER_ALL);
            accountData.put("specialAttention", specialAttention);

            accountData.put("extraPreferences", buildExtraPreferences(account, userId, includeApiKeys, isCloud));

            // Video libraries are device-local media selections. They are
            // kept in local file exports only; a cloud backup never
            // contains pet / video / camera data.
            if (isCloud) {
                accounts.put(id, accountData);
                continue;
            }
            SharedPreferences videoPrefs = ApplicationLoader.applicationContext.getSharedPreferences(HUANGHUN_BUILTIN_VIDEO_LIBRARY_PREFS, Activity.MODE_PRIVATE);
            JSONObject videos = new JSONObject();
            copyPreference(videoPrefs, "videos_" + account, videos, "paths", includeApiKeys);
            if (!videos.has("paths")) videos.put("paths", "[]");
            accountData.put("videoLibrary", videos);

            SharedPreferences callVideoPrefs = ApplicationLoader.applicationContext.getSharedPreferences(HUANGHUN_CALL_VIDEO_LIBRARY_PREFS, Activity.MODE_PRIVATE);
            JSONObject callVideos = new JSONObject();
            copyPreference(callVideoPrefs, "call_videos_" + account, callVideos, "paths", includeApiKeys);
            if (!callVideos.has("paths")) callVideos.put("paths", "[]");
            accountData.put("callVideoLibrary", callVideos);
            accounts.put(id, accountData);
        }
        return accounts;
    }

    private static JSONObject preferencesToJson(String preferencesName, Function<String, Boolean> filter, boolean includeApiKeys) throws JSONException {
        return preferencesToJson(preferencesName, filter, includeApiKeys, false);
    }

    private static JSONObject preferencesToJson(String preferencesName, Function<String, Boolean> filter, boolean includeApiKeys, boolean isCloud) throws JSONException {
        JSONObject container = new JSONObject();
        spToJSON(preferencesName, container, filter, includeApiKeys, isCloud);
        JSONObject result = container.optJSONObject(preferencesName);
        return result == null ? new JSONObject() : result;
    }

    /**
     * Per-account feature data that lives outside the global preference
     * files: the blocking zone (keyed by uid), the privacy folder and
     * wallet top-ups (keyed by slot), plus slot-keyed nkmrcfg entries
     * (comeback automation, local message overrides/reactions, local
     * bio overrides) with the slot stripped out of every key.
     */
    private static JSONObject buildExtraPreferences(int account, long userId, boolean includeApiKeys, boolean isCloud) throws JSONException {
        JSONObject extra = new JSONObject();
        extra.put("block", preferencesToJson("huanghun_block_" + userId, null, includeApiKeys, isCloud));
        extra.put("privacyFolder", preferencesToJson("huanghun_privacy_folder_" + account, null, includeApiKeys, isCloud));
        extra.put("gramWalletTopups", preferencesToJson("gram_wallet_topups" + account, null, includeApiKeys, isCloud));
        JSONObject passcode = new JSONObject();
        SharedPreferences passcodePrefs = ApplicationLoader.applicationContext
                .getSharedPreferences("nekopasscode", Activity.MODE_PRIVATE);
        for (String base : new String[]{"passcodeHash", "passcodeSalt", "allowPanic", "hide"}) {
            copyPreference(passcodePrefs, base + account, passcode, base, includeApiKeys);
        }
        extra.put("passcode", passcode);

        JSONObject slotKeys = new JSONObject();
        SharedPreferences nkmrcfg = ApplicationLoader.applicationContext
                .getSharedPreferences("nkmrcfg", Activity.MODE_PRIVATE);
        for (Map.Entry<String, ?> entry : nkmrcfg.getAll().entrySet()) {
            String key = entry.getKey();
            String stripped = stripSlotKey(key, account);
            if (stripped == null) continue;
            if (isCloud && isExcludedCloudKey(stripped)) continue;
            if (!includeApiKeys && isApiKeyName(stripped)) continue;
            putTypedValue(slotKeys, stripped, entry.getValue());
        }
        extra.put("nkmrcfgSlotKeys", slotKeys);
        return extra;
    }

    private static boolean isSlotKey(String key) {
        for (String prefix : SLOT_KEY_PREFIXES) {
            if (key.startsWith(prefix)) return true;
        }
        return false;
    }

    /** "huanghun_comeback_2_enabled" for slot 2 -&gt; "huanghun_comeback_enabled". */
    private static String stripSlotKey(String key, int account) {
        for (String prefix : SLOT_KEY_PREFIXES) {
            String slotPrefix = prefix + account + "_";
            if (key.startsWith(slotPrefix)) {
                return prefix + key.substring(slotPrefix.length());
            }
        }
        return null;
    }

    /** Inverse of {@link #stripSlotKey} for the restore target slot. */
    private static String unstripSlotKey(String key, int account) {
        for (String prefix : SLOT_KEY_PREFIXES) {
            if (key.startsWith(prefix)) {
                return prefix + account + "_" + key.substring(prefix.length());
            }
        }
        return null;
    }

    private static boolean isApiKeyName(String key) {
        return key.endsWith("Key") || key.contains("Token") || key.contains("AccountID")
                || key.equals("custom_app_hash");
    }

    /**
     * Pet / video / camera data never enters a cloud backup. This mirrors
     * the server's snapshot stripping exactly (case-insensitive substring
     * match) so the live key area and both snapshot generations agree.
     */
    static boolean isExcludedCloudKey(String key) {
        String lower = key.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("pet") || lower.contains("video") || lower.contains("camera");
    }

    private static void putTypedValue(JSONObject destination, String key, Object value) throws JSONException {
        if (value instanceof Long) {
            destination.put(key + "_long", value);
        } else if (value instanceof Float) {
            destination.put(key + "_float", value);
        } else if (value instanceof Boolean || value instanceof Integer || value instanceof String) {
            destination.put(key, value);
        } else if (value instanceof Set) {
            // String sets (e.g. emoji packs) travel as a JSON array string.
            org.json.JSONArray array = new org.json.JSONArray();
            for (Object item : (Set<?>) value) {
                if (item instanceof String) array.put(item);
            }
            destination.put(key + "_stringset", array.toString());
        }
    }

    private static void copyPreference(SharedPreferences source, String sourceKey, JSONObject destination, String destinationKey, boolean includeApiKeys) throws JSONException {
        if (!source.contains(sourceKey)) return;
        if (!includeApiKeys && isApiKeyName(sourceKey)) return;
        Object value = source.getAll().get(sourceKey);
        if (value instanceof Long) {
            destination.put(destinationKey + "_long", value);
        } else if (value instanceof Float) {
            destination.put(destinationKey + "_float", value);
        } else if (value instanceof Boolean || value instanceof Integer || value instanceof String) {
            destination.put(destinationKey, value);
        }
    }

    private static void spToJSON(String sp, JSONObject object, Function<String, Boolean> filter, boolean includeApiKeys, boolean isCloud) throws JSONException {
        SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences(sp, Activity.MODE_PRIVATE);
        JSONObject jsonConfig = new JSONObject();
        for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
            String key = entry.getKey();
            if ("nkmrcfg".equals(sp) && isDeviceSpecificPushKey(key)) {
                continue;
            }
            if (!includeApiKeys && isApiKeyName(key)) {
                continue;
            }
            if (isCloud && isExcludedCloudKey(key)) {
                continue;
            }
            if (filter != null && !filter.apply(key)) {
                continue;
            }
            putTypedValue(jsonConfig, key, entry.getValue());
        }
        object.put(sp, jsonConfig);
    }

    public static void importSettings(Context context, File settingsFile) {
        AlertUtil.showConfirm(context,
                getString(R.string.ImportSettingsAlert),
                R.drawable.msg_photo_settings_solar,
                getString(R.string.Import),
                true,
                () -> importSettingsConfirmed(context, settingsFile));
    }

    public static void importSettingsConfirmed(Context context, File settingsFile) {
        try {
            JsonObject configJson = GsonUtil.toJsonObject(FileUtil.readUtf8String(settingsFile));
            String importReport = importSettings(configJson);

            AlertDialog restart = new AlertDialog(context, 0);
            restart.setTitle(getString(R.string.NagramX));
            restart.setMessage(importReport + "\n\n" + getString(R.string.RestartAppToTakeEffect));
            restart.setPositiveButton(getString(R.string.OK), (__, ___) -> AppRestartHelper.triggerRebirth(context, new Intent(context, LaunchActivity.class)));
            restart.show();
        } catch (Exception e) {
            AlertUtil.showSimpleAlert(context, e);
        }
    }

    @SuppressLint("ApplySharedPref")
    public static String importSettings(JsonObject backup) throws JSONException {
        boolean supportedVersion = false;
        if (backup.has("version") && backup.get("version").isJsonPrimitive()
                && backup.get("version").getAsJsonPrimitive().isNumber()) {
            try {
                supportedVersion = backup.get("version").getAsDouble() == BACKUP_VERSION;
            } catch (RuntimeException ignored) {
            }
        }
        if (!backup.has("format") || !backup.get("format").isJsonPrimitive()
                || !BACKUP_FORMAT.equals(backup.get("format").getAsString()) || !supportedVersion) {
            throw new JSONException("不支持的设置备份格式");
        }
        if (!backup.has("globalPreferences") || !backup.get("globalPreferences").isJsonObject()) {
            throw new JSONException("设置备份缺少 globalPreferences 配置区");
        }
        if (!backup.has("accountsByTelegramId") || !backup.get("accountsByTelegramId").isJsonObject()) {
            throw new JSONException("设置备份缺少 accountsByTelegramId 账号区");
        }

        Map<String, Integer> configTypes = new HashMap<>();
        try {
            configTypes.putAll(NekoConfig.getConfigTypes());
            configTypes.putAll(NaConfig.INSTANCE.getConfigTypes());
        } catch (Throwable ignore) {
        }
        String[] preservePrefixes = {
                AyuGhostPreferences.ghostReadExclusionPrefix,
                AyuGhostPreferences.ghostTypingExclusionPrefix,
                AyuSavePreferences.saveExclusionPrefix,
                LocalNameHelper.chatNameOverridePrefix,
                LocalNameHelper.userNameOverridePrefix,
                DialogConfig.customForumTabPrefix,
                LocalPeerColorHelper.KEY_PREFIX,
                LocalProfileGiftHelper.KEY_PREFIX,
                LocalPremiumStatusHelper.KEY_PREFIX,
                BookmarksHelper.KEY_PREFIX,
                // Per-Telegram-account local balances and feature data
                // keyed by uid inside nkmrcfg. Without these the cloud
                // restore silently dropped Stars/Gram balances.
                "HuanghunLocalStars",
                "HuanghunLocalGram",
                "huanghun_comeback_",
                "localMessageText_",
                "localMessageDate_",
                "localMessageReaction_",
                "localProfileBio_"
        };

        // The Huanghun preset is fixed as the code default. A cloud/file
        // backup must not overwrite it on a fresh install or app clone
        // (that is how clones diverged: an old backup restored e.g.
        // CustomTitle=Nagram X over the preset). Remember which plugin
        // keys were explicitly set locally before the import; afterwards
        // drop preset-managed keys the backup introduced, so they fall
        // back to the fixed code defaults. Local explicit edits stay.
        java.util.Set<String> explicitPluginKeys = new HashSet<>(
                ApplicationLoader.applicationContext
                        .getSharedPreferences("nkmrcfg", Activity.MODE_PRIVATE)
                        .getAll().keySet());
        importGlobalPreferences(backup.getAsJsonObject("globalPreferences"), configTypes, preservePrefixes);
        SharedPreferences pluginPrefs = ApplicationLoader.applicationContext
                .getSharedPreferences("nkmrcfg", Activity.MODE_PRIVATE);
        SharedPreferences.Editor presetEditor = pluginPrefs.edit();
        boolean presetTrimmed = false;
        for (String key : pluginPrefs.getAll().keySet()) {
            // Outgoing auto-translation is off by default (slow provider
            // calls stall sending): an old backup must not re-enable it.
            if ("OutgoingAutoTranslate".equals(key)) {
                presetEditor.remove(key);
                presetTrimmed = true;
                continue;
            }
            if (explicitPluginKeys.contains(key)) continue;
            Integer type = configTypes.get(key);
            boolean presetManaged = com.Huanghun.HuanghunDefaultSettings.isPresetManagedKey(key)
                    || (type != null && type == ConfigItem.configTypeBool);
            if (presetManaged) {
                presetEditor.remove(key);
                presetTrimmed = true;
            }
        }
        if (presetTrimmed) presetEditor.commit();
        String report = importAccountPreferences(backup.getAsJsonObject("accountsByTelegramId"));
        PushListenerController.reconcilePushRegistration();
        HuanghunSignInScheduler.scheduleAll();
        reloadFeatureCaches();
        return report;
    }

    /**
     * Preference files were written directly, bypassing every in-memory
     * cache. Reload the config items and the local Premium / gift /
     * peer-color / wallet caches and tell balance and gift surfaces to
     * redraw, so restored membership data applies immediately.
     */
    public static void reloadFeatureCaches() {
        try {
            NekoConfig.loadConfig(true);
        } catch (Throwable e) {
            FileLog.e(e);
        }
        try {
            NaConfig.INSTANCE.loadConfig(true);
        } catch (Throwable e) {
            FileLog.e(e);
        }
        try {
            org.telegram.ui.Wallet.WalletLocalLedger.invalidateCache();
        } catch (Throwable ignored) {
        }
        try {
            org.telegram.messenger.LocalGiftedPremium.invalidateCache();
        } catch (Throwable ignored) {
        }
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            UserConfig config = UserConfig.getInstance(account);
            if (!config.isClientActivated() || config.getClientUserId() <= 0) continue;
            long uid = config.getClientUserId();
            try {
                LocalPremiumStatusHelper.initForUser(uid, true);
            } catch (Throwable ignored) {
            }
            try {
                LocalPeerColorHelper.initForUser(uid, true);
            } catch (Throwable ignored) {
            }
            try {
                LocalProfileGiftHelper.reloadForUser(uid);
            } catch (Throwable ignored) {
            }
            NotificationCenter.getInstance(account)
                    .postNotificationName(NotificationCenter.starBalanceUpdated);
            NotificationCenter.getInstance(account)
                    .postNotificationName(NotificationCenter.starUserGiftsLoaded, uid, null);
            NotificationCenter.getInstance(account)
                    .postNotificationName(NotificationCenter.updateInterfaces,
                            org.telegram.messenger.MessagesController.UPDATE_MASK_STATUS);
        }
    }

    @SuppressLint("ApplySharedPref")
    private static void importGlobalPreferences(JsonObject global, Map<String, Integer> configTypes, String[] preservePrefixes) {
        for (Map.Entry<String, JsonElement> element : global.entrySet()) {
            String spName = element.getKey();
            if (!element.getValue().isJsonObject()) continue;
            SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences(spName, Activity.MODE_PRIVATE);
            SharedPreferences.Editor editor = preferences.edit();
            for (Map.Entry<String, JsonElement> config : element.getValue().getAsJsonObject().entrySet()) {
                String key = config.getKey();
                if ("nkmrcfg".equals(spName) && isDeviceSpecificPushKey(key)) continue;
                if (!config.getValue().isJsonPrimitive()) continue;
                JsonPrimitive value = config.getValue().getAsJsonPrimitive();
                if ("nkmrcfg".equals(spName)) {
                    boolean shouldSkip = true;
                    for (String prefix : preservePrefixes) {
                        if (key.startsWith(prefix)) {
                            shouldSkip = false;
                            break;
                        }
                    }
                    if (shouldSkip) {
                        String actualKey = key;
                        if (key.endsWith("_long")) actualKey = StringsKt.substringBeforeLast(key, "_long", key);
                        else if (key.endsWith("_float")) actualKey = StringsKt.substringBeforeLast(key, "_float", key);
                        Integer type = configTypes.get(actualKey);
                        shouldSkip = type == null || !isCompatibleConfigValue(key, value, type);
                    }
                    if (shouldSkip) continue;
                }
                putJsonPreference(editor, key, value);
            }
            editor.commit();
        }
    }

    private static String importAccountPreferences(JsonObject accounts) {
        Map<String, Integer> targetSlots = new HashMap<>();
        Set<String> duplicateIds = new HashSet<>();
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            UserConfig config = UserConfig.getInstance(account);
            long userId = config.getClientUserId();
            if (!config.isClientActivated() || userId <= 0) continue;
            String id = Long.toString(userId);
            if (targetSlots.put(id, account) != null) duplicateIds.add(id);
        }
        for (String duplicate : duplicateIds) targetSlots.remove(duplicate);

        int restored = 0;
        int skipped = 0;
        int partial = 0;
        int pending = 0;
        for (Map.Entry<String, JsonElement> entry : accounts.entrySet()) {
            String userId = entry.getKey();
            if (!isValidTelegramUserId(userId) || !entry.getValue().isJsonObject()) {
                skipped++;
                continue;
            }
            Integer slot = targetSlots.get(userId);
            JsonObject data = entry.getValue().getAsJsonObject();
            if (slot == null) {
                // 未登录或重复 UID 都不直接落槽：按 UID 暂存，登录后且该 UID
                // 只对应一个已激活槽时再恢复，避免串号。
                if (stashPendingAccount(userId, data)) pending++;
                else skipped++;
                continue;
            }
            removePendingAccount(userId);
            boolean accountPartial = restoreSignIn(getJsonObjectOrNull(data, "signIn"), slot);
            accountPartial |= restoreVideoLibrary(getJsonObjectOrNull(data, "videoLibrary"), HUANGHUN_BUILTIN_VIDEO_LIBRARY_PREFS, "videos_" + slot, "huanghun_builtin_videos");
            accountPartial |= restoreVideoLibrary(getJsonObjectOrNull(data, "callVideoLibrary"), HUANGHUN_CALL_VIDEO_LIBRARY_PREFS, "call_videos_" + slot, "huanghun_call_virtual_videos");
            accountPartial |= restoreSpecialAttention(getJsonObjectOrNull(data, "specialAttention"), userId);
            accountPartial |= restoreExtraPreferences(getJsonObjectOrNull(data, "extraPreferences"), slot, Long.parseLong(userId));
            if (accountPartial) partial++;
            restored++;
        }
        return "按 Telegram 账号 ID 恢复了 " + restored + " 个账号的设置，未登录已暂存 " + pending
                + " 个（登录对应账号后自动恢复），无效或超限账号 " + skipped
                + " 个，存在被跳过字段的账号 " + partial + " 个。宠物/视频/相机数据不进入云备份，视频文件本体不在设置备份中。";
    }

    private static SharedPreferences pendingPrefs() {
        return ApplicationLoader.applicationContext
                .getSharedPreferences(PENDING_ACCOUNT_PREFS, Activity.MODE_PRIVATE);
    }

    private static boolean stashPendingAccount(String userId, JsonObject data) {
        JsonObject safe = new JsonObject();
        for (String section : new String[]{"signIn", "specialAttention", "videoLibrary", "callVideoLibrary", "extraPreferences"}) {
            JsonObject value = getJsonObjectOrNull(data, section);
            if (value != null) safe.add(section, value.deepCopy());
        }
        if (safe.size() == 0) return false;
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("savedAt", System.currentTimeMillis());
        wrapper.add("data", safe);
        String raw = wrapper.toString();
        if (raw.length() > MAX_PENDING_ENTRY_CHARS) return false;
        SharedPreferences prefs = pendingPrefs();
        String key = PENDING_KEY_PREFIX + userId;
        if (!prefs.contains(key) && prefs.getAll().size() >= MAX_PENDING_ACCOUNTS) return false;
        return prefs.edit().putString(key, raw).commit();
    }

    private static void removePendingAccount(String userId) {
        pendingPrefs().edit().remove(PENDING_KEY_PREFIX + userId).commit();
    }

    /** 登录激活后调用：该槽 UID 有暂存且全机只有一个已激活槽对应此 UID 时恢复一次。 */
    public static boolean restorePendingAccount(int slot) {
        if (slot < 0 || slot >= UserConfig.MAX_ACCOUNT_COUNT) return false;
        UserConfig config = UserConfig.getInstance(slot);
        long uid = config.getClientUserId();
        if (!config.isClientActivated() || uid <= 0) return false;
        String userId = Long.toString(uid);
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (account == slot) continue;
            UserConfig other = UserConfig.getInstance(account);
            if (other.isClientActivated() && other.getClientUserId() == uid) {
                FileLog.e("Pending account restore deferred, duplicate Telegram user ID: " + userId);
                return false;
            }
        }
        SharedPreferences prefs = pendingPrefs();
        String key = PENDING_KEY_PREFIX + userId;
        String raw = prefs.getString(key, null);
        if (raw == null) return false;
        try {
            JsonObject wrapper = GsonUtil.toJsonObject(raw);
            JsonElement savedAtEl = wrapper == null ? null : wrapper.get("savedAt");
            long savedAt = savedAtEl != null && savedAtEl.isJsonPrimitive()
                    && savedAtEl.getAsJsonPrimitive().isNumber() ? savedAtEl.getAsLong() : 0;
            JsonObject data = wrapper == null ? null : getJsonObjectOrNull(wrapper, "data");
            if (data == null || savedAt <= 0
                    || System.currentTimeMillis() - savedAt > PENDING_TTL_MS) {
                prefs.edit().remove(key).commit();
                return false;
            }
            restoreSignIn(getJsonObjectOrNull(data, "signIn"), slot);
            restoreVideoLibrary(getJsonObjectOrNull(data, "videoLibrary"),
                    HUANGHUN_BUILTIN_VIDEO_LIBRARY_PREFS, "videos_" + slot, "huanghun_builtin_videos");
            restoreVideoLibrary(getJsonObjectOrNull(data, "callVideoLibrary"),
                    HUANGHUN_CALL_VIDEO_LIBRARY_PREFS, "call_videos_" + slot, "huanghun_call_virtual_videos");
            restoreSpecialAttention(getJsonObjectOrNull(data, "specialAttention"), userId);
            restoreExtraPreferences(getJsonObjectOrNull(data, "extraPreferences"), slot, uid);
            prefs.edit().remove(key).commit();
            HuanghunSignInScheduler.schedule(slot);
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            prefs.edit().remove(key).commit();
            return false;
        }
    }

    public static void restoreAllPendingAccounts() {
        if (pendingPrefs().getAll().isEmpty()) return;
        for (int slot = 0; slot < UserConfig.MAX_ACCOUNT_COUNT; slot++) {
            restorePendingAccount(slot);
        }
    }

    /**
     * Restores the per-account sections built by
     * {@link #buildExtraPreferences}. The target slot is the slot this
     * Telegram account occupies on this device, which may differ from
     * the slot it had on the device that made the backup; uid-keyed
     * data (blocking zone) needs no remapping. Nothing here can land on
     * a different Telegram account: the caller only invokes this for a
     * slot whose client user id equals the backup section's uid.
     */
    private static boolean restoreExtraPreferences(JsonObject extra, int slot, long userId) {
        if (extra == null) return false;
        boolean partial = false;
        partial |= restorePreferenceSection(getJsonObjectOrNull(extra, "block"),
                "huanghun_block_" + userId);
        partial |= restorePreferenceSection(getJsonObjectOrNull(extra, "privacyFolder"),
                "huanghun_privacy_folder_" + slot);
        partial |= restorePreferenceSection(getJsonObjectOrNull(extra, "gramWalletTopups"),
                "gram_wallet_topups" + slot);
        JsonObject passcode = getJsonObjectOrNull(extra, "passcode");
        if (passcode != null) {
            SharedPreferences.Editor editor = ApplicationLoader.applicationContext
                    .getSharedPreferences("nekopasscode", Activity.MODE_PRIVATE).edit();
            for (Map.Entry<String, JsonElement> entry : passcode.entrySet()) {
                if (!entry.getValue().isJsonPrimitive()) {
                    partial = true;
                    continue;
                }
                putJsonPreference(editor, entry.getKey() + slot,
                        entry.getValue().getAsJsonPrimitive());
            }
            editor.commit();
        }
        JsonObject slotKeys = getJsonObjectOrNull(extra, "nkmrcfgSlotKeys");
        if (slotKeys != null) {
            SharedPreferences.Editor editor = ApplicationLoader.applicationContext
                    .getSharedPreferences("nkmrcfg", Activity.MODE_PRIVATE).edit();
            for (Map.Entry<String, JsonElement> entry : slotKeys.entrySet()) {
                if (!entry.getValue().isJsonPrimitive()) {
                    partial = true;
                    continue;
                }
                String restoredKey = unstripSlotKey(entry.getKey(), slot);
                if (restoredKey == null) {
                    partial = true;
                    continue;
                }
                putJsonPreference(editor, restoredKey, entry.getValue().getAsJsonPrimitive());
            }
            editor.commit();
        }
        return partial;
    }

    private static boolean restorePreferenceSection(JsonObject section, String preferencesName) {
        if (section == null) return false;
        boolean partial = false;
        SharedPreferences.Editor editor = ApplicationLoader.applicationContext
                .getSharedPreferences(preferencesName, Activity.MODE_PRIVATE).edit();
        for (Map.Entry<String, JsonElement> entry : section.entrySet()) {
            if (!entry.getValue().isJsonPrimitive()) {
                partial = true;
                continue;
            }
            putJsonPreference(editor, entry.getKey(), entry.getValue().getAsJsonPrimitive());
        }
        editor.commit();
        return partial;
    }

    private static boolean restoreSignIn(JsonObject signIn, int slot) {
        if (signIn == null) return false;
        SharedPreferences.Editor editor = ApplicationLoader.applicationContext
                .getSharedPreferences(HUANGHUN_SIGN_IN_PREFS, Activity.MODE_PRIVATE).edit();
        boolean changed = false;
        boolean partial = false;
        JsonElement enabled = signIn.get("enabled");
        if (enabled != null && enabled.isJsonPrimitive() && enabled.getAsJsonPrimitive().isBoolean()) {
            editor.putBoolean("enabled_" + slot, enabled.getAsBoolean());
            changed = true;
        } else {
            partial = true;
        }
        JsonElement tasks = signIn.get("tasks");
        if (tasks != null && tasks.isJsonPrimitive() && tasks.getAsJsonPrimitive().isString()) {
            String raw = tasks.getAsString();
            try {
                SanitizedTasks sanitized = sanitizeTasks(raw);
                editor.putString("tasks_" + slot, sanitized.tasks.toString());
                changed = true;
                partial |= sanitized.hadInvalidItems;
            } catch (JSONException e) {
                FileLog.e("Skipping invalid sign-in task array during restore");
                partial = true;
            }
        } else {
            partial = true;
        }
        if (changed) editor.commit();
        return partial;
    }

    private static boolean restoreVideoLibrary(JsonObject section, String preferencesName, String key, String directoryName) {
        // Cloud backups exclude video data entirely; an absent section
        // is expected there, not a partial restore.
        if (section == null) return false;
        JsonElement paths = section.get("paths");
        if (paths == null || !paths.isJsonPrimitive() || !paths.getAsJsonPrimitive().isString()) return true;
        String raw = paths.getAsString();
        try {
            org.json.JSONArray input = new org.json.JSONArray(raw);
            org.json.JSONArray safePaths = new org.json.JSONArray();
            boolean partial = false;
            for (int i = 0; i < input.length(); i++) {
                Object item = input.opt(i);
                if (!(item instanceof String) || !isOwnedVideoFile((String) item, directoryName)) {
                    partial = true;
                    continue;
                }
                safePaths.put(item);
            }
            ApplicationLoader.applicationContext.getSharedPreferences(preferencesName, Activity.MODE_PRIVATE)
                    .edit().putString(key, safePaths.toString()).commit();
            return partial;
        } catch (JSONException e) {
            FileLog.e("Skipping invalid video path array during restore");
            return true;
        }
    }

    private static boolean isOwnedVideoFile(String path, String directoryName) {
        if (path == null || path.isEmpty()) return false;
        try {
            File directory = new File(ApplicationLoader.applicationContext.getFilesDir(), directoryName).getCanonicalFile();
            File file = new File(path).getCanonicalFile();
            return file.getPath().startsWith(directory.getPath() + File.separator)
                    && file.isFile() && file.length() > 0;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    private static boolean restoreSpecialAttention(JsonObject section, String userId) {
        if (section == null) return false;
        SharedPreferences.Editor editor = ApplicationLoader.applicationContext
                .getSharedPreferences("huanghun_special_attention_" + userId, Activity.MODE_PRIVATE).edit();
        boolean partial = false;
        JsonElement dialogs = section.get("dialogs");
        if (dialogs != null && dialogs.isJsonPrimitive() && dialogs.getAsJsonPrimitive().isString()) {
            String rawDialogs = dialogs.getAsString();
            String safeDialogs = sanitizeDialogIds(rawDialogs);
            editor.putString("dialogs", safeDialogs);
            partial |= !safeDialogs.equals(rawDialogs);
        } else {
            partial = true;
        }
        JsonElement filter = section.get("filter");
        if (filter != null && filter.isJsonPrimitive() && filter.getAsJsonPrimitive().isNumber()) {
            try {
                double numericFilter = filter.getAsDouble();
                if (Double.isFinite(numericFilter) && numericFilter == Math.rint(numericFilter)
                        && numericFilter >= Integer.MIN_VALUE && numericFilter <= Integer.MAX_VALUE) {
                    int rawFilter = (int) numericFilter;
                    editor.putInt("filter", rawFilter & HuanghunSpecialAttentionHelper.FILTER_ALL_TYPES);
                    partial |= rawFilter < 0 || (rawFilter & ~HuanghunSpecialAttentionHelper.FILTER_ALL_TYPES) != 0;
                } else {
                    partial = true;
                }
            } catch (RuntimeException e) {
                partial = true;
            }
        } else {
            partial = true;
        }
        editor.commit();
        return partial;
    }

    private static String sanitizeDialogIds(String encoded) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        if (encoded != null && !encoded.isEmpty()) {
            for (String token : encoded.split(",")) {
                try {
                    long id = Long.parseLong(token.trim());
                    if (id != 0) ids.add(id);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        StringBuilder result = new StringBuilder();
        for (Long id : ids) {
            if (result.length() > 0) result.append(',');
            result.append(id);
        }
        return result.toString();
    }

    private static SanitizedTasks sanitizeTasks(String raw) throws JSONException {
        org.json.JSONArray input = new org.json.JSONArray(raw);
        org.json.JSONArray safe = new org.json.JSONArray();
        boolean invalid = false;
        for (int i = 0; i < input.length(); i++) {
            JSONObject task = input.optJSONObject(i);
            Object dialogId = task == null ? null : task.opt("dialogId");
            Object taskId = task == null ? null : task.opt("id");
            Object lastRunDay = task == null ? null : task.opt("lastRunDay");
            Object retryDay = task == null ? null : task.opt("retryDay");
            Object pendingMessageId = task == null ? null : task.opt("pendingMessageId");
            Object target = task == null ? null : task.opt("target");
            Object content = task == null ? null : task.opt("content");
            Object time = task == null ? null : task.opt("time");
            Object status = task == null ? null : task.opt("status");
            if (!isIntegralJsonNumber(dialogId) || ((Number) dialogId).longValue() == 0
                    || !(content instanceof String) || ((String) content).isEmpty()
                    || (task.has("id") && !isIntegralJsonNumber(taskId))
                    || (task.has("lastRunDay") && !isIntegralJsonNumber(lastRunDay))
                    || (task.has("retryDay") && !isIntegralJsonNumber(retryDay))
                    || (task.has("pendingMessageId") && (!isIntegralJsonNumber(pendingMessageId)
                    || ((Number) pendingMessageId).longValue() < Integer.MIN_VALUE
                    || ((Number) pendingMessageId).longValue() > Integer.MAX_VALUE))
                    || (task.has("target") && !(target instanceof String))
                    || (task.has("time") && !(time instanceof String))
                    || (task.has("status") && !(status instanceof String))) {
                invalid = true;
                continue;
            }
            safe.put(task);
        }
        return new SanitizedTasks(safe, invalid);
    }

    private static boolean isIntegralJsonNumber(Object value) {
        if (!(value instanceof Number)) return false;
        Number number = (Number) value;
        if (number instanceof Byte || number instanceof Short || number instanceof Integer || number instanceof Long) return true;
        double numeric = number.doubleValue();
        return Double.isFinite(numeric) && numeric == Math.rint(numeric)
                && numeric >= Long.MIN_VALUE && numeric <= Long.MAX_VALUE;
    }

    private static final class SanitizedTasks {
        final org.json.JSONArray tasks;
        final boolean hadInvalidItems;

        SanitizedTasks(org.json.JSONArray tasks, boolean hadInvalidItems) {
            this.tasks = tasks;
            this.hadInvalidItems = hadInvalidItems;
        }
    }

    private static JsonObject getJsonObjectOrNull(JsonObject source, String key) {
        JsonElement value = source.get(key);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }

    private static void putJsonPreference(SharedPreferences.Editor editor, String key, JsonPrimitive value) {
        if (key.endsWith("_stringset") && value.isString()) {
            try {
                org.json.JSONArray array = new org.json.JSONArray(value.getAsString());
                HashSet<String> set = new HashSet<>();
                for (int i = 0; i < array.length(); i++) {
                    set.add(array.optString(i));
                }
                editor.putStringSet(StringsKt.substringBeforeLast(key, "_stringset", key), set);
            } catch (Exception e) {
                FileLog.e(e);
            }
        } else if (value.isBoolean()) {
            editor.putBoolean(key, value.getAsBoolean());
        } else if (value.isNumber()) {
            boolean isLong = false;
            boolean isFloat = false;
            if (key.endsWith("_long")) {
                key = StringsKt.substringBeforeLast(key, "_long", key);
                isLong = true;
            } else if (key.endsWith("_float")) {
                key = StringsKt.substringBeforeLast(key, "_float", key);
                isFloat = true;
            }
            if (isLong) editor.putLong(key, value.getAsLong());
            else if (isFloat) editor.putFloat(key, value.getAsFloat());
            else editor.putInt(key, value.getAsInt());
        } else {
            editor.putString(key, value.getAsString());
        }
    }

    private static boolean isValidTelegramUserId(String userId) {
        if (userId == null || userId.isEmpty()) return false;
        for (int i = 0; i < userId.length(); i++) {
            if (userId.charAt(i) < '0' || userId.charAt(i) > '9') return false;
        }
        try {
            return Long.parseLong(userId) > 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean isCompatibleConfigValue(String key, JsonPrimitive value, int type) {
        if (key.equals(NaConfig.INSTANCE.getPushServiceType().getKey())) {
            return value.isNumber() && value.getAsInt() >= 0 && value.getAsInt() <= 3;
        }
        if (type == ConfigItem.configTypeBool || type == ConfigItem.configTypeBoolLinkInt) {
            return value.isBoolean();
        }
        if (type == ConfigItem.configTypeInt) {
            return value.isNumber() && !key.endsWith("_long") && !key.endsWith("_float");
        }
        if (type == ConfigItem.configTypeLong) {
            return value.isNumber() && key.endsWith("_long");
        }
        if (type == ConfigItem.configTypeFloat) {
            return value.isNumber() && key.endsWith("_float");
        }
        return value.isString();
    }

    public static void backupSettings(Context context, Theme.ResourcesProvider resourceProvider) {
        if (context == null) return;

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(getString(R.string.BackupSettings));

        LinearLayout linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(LinearLayout.VERTICAL);

        CheckBoxCell checkBoxCell = new CheckBoxCell(context, CheckBoxCell.TYPE_CHECK_BOX_DEFAULT, resourceProvider);
        checkBoxCell.setBackground(Theme.getSelectorDrawable(false));
        checkBoxCell.setText(getString(R.string.ExportSettingsIncludeApiKeys), "", true, false);
        checkBoxCell.setPadding(LocaleController.isRTL ? dp(16) : dp(8), 0, LocaleController.isRTL ? dp(8) : dp(16), 0);
        checkBoxCell.setChecked(true, false);
        checkBoxCell.setOnClickListener(v -> {
            CheckBoxCell cell = (CheckBoxCell) v;
            cell.setChecked(!cell.isChecked(), true);
        });
        linearLayout.addView(checkBoxCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));

        builder.setView(linearLayout);
        builder.setPositiveButton(getString(R.string.ExportTheme), (dialog, which) -> {
            boolean includeApiKeys = checkBoxCell.isChecked();
            try {
                File cacheFile = new File(AndroidUtilities.getCacheDir(), new Date().toLocaleString() + ".nekox-settings.json");
                FileUtil.writeUtf8String(SettingsBackupHelper.backupSettingsJson(false, 4, includeApiKeys), cacheFile);
                ShareUtil.shareFile(context, cacheFile);
            } catch (Exception e) {
                AlertUtil.showSimpleAlert(context, e);
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        builder.show();
    }

    private static boolean isDeviceSpecificPushKey(String key) {
        return key.equals(NaConfig.INSTANCE.getPushServiceTypeUnifiedSimple().getKey())
                || key.equals(NaConfig.INSTANCE.getPushServiceTypeUnifiedWebPushPrivateKey().getKey())
                || key.equals(NaConfig.INSTANCE.getPushServiceTypeUnifiedWebPushPublicKey().getKey())
                || key.equals(NaConfig.INSTANCE.getPushServiceTypeUnifiedWebPushAuthSecret().getKey());
    }
}
