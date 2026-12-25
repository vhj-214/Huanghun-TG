package org.telegram.messenger;

import android.content.SharedPreferences;
import android.text.TextUtils;

import org.telegram.tgnet.TLRPC;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public class AppGlobalConfig {
    private final HashMap<String, ConfigInternal> map = new HashMap<>();

    public final ConfigInt starsPaidMessagesChannelAmountDefault = ofInt("stars_paid_messages_channel_amount_default", 10);

    public final ConfigInt starsSuggestedPostCommissionPermille = ofInt("stars_suggested_post_commission_permille", 850);
    public final ConfigInt starsSuggestedPostAmountMin = ofInt("stars_suggested_post_amount_min", 5);
    public final ConfigInt starsSuggestedPostAmountMax = ofInt("stars_suggested_post_amount_max", 100000);

    public final ConfigInt tonSuggestedPostCommissionPermille = ofInt("ton_suggested_post_commission_permille", 850);
    public final ConfigLong tonSuggestedPostAmountMin = ofLong("ton_suggested_post_amount_min", 10_000_000L); // 0.01 TON
    public final ConfigLong tonSuggestedPostAmountMax = ofLong("ton_suggested_post_amount_max", 10_000_000_000_000L); // 10000 TON

    public final ConfigTime starsSuggestedPostAgeMin = ofTime("stars_suggested_post_age_min", 86400, TimeUnit.SECONDS);
    public final ConfigTime starsSuggestedPostFutureMin = ofTime("stars_suggested_post_future_min", 300, TimeUnit.SECONDS);
    public final ConfigTime starsSuggestedPostFutureMax = ofTime("stars_suggested_post_future_max", 2678400, TimeUnit.SECONDS);

    public final ConfigDouble tonUsdRate = ofDouble("ton_usd_rate", 3);

    public final ConfigString starsRatingLearnMoreUrl = ofString("stars_rating_learnmore_url", "https://telegram.org/blog/telegram-stars");
    public final ConfigBoolean needAgeVideoVerification = ofBoolean("need_age_video_verification", false);
    public final ConfigBoolean audioRecorderV2Disabled = ofBoolean("android_audio_recorder_v2_disabled", false);

    public final ConfigInt starsStarGiftResaleCommissionPermille = ofInt("stars_stargift_resale_commission_permille", 800);
    public final ConfigInt tonStarGiftResaleCommissionPermille = ofInt("ton_stargift_resale_commission_permille", 800);
    public final ConfigInt starsStarGiftResaleAmountMin = ofInt("stars_stargift_resale_amount_min", 125);
    public final ConfigInt starsStarGiftResaleAmountMax = ofInt("stars_stargift_resale_amount_max", 35000);
    public final ConfigLong tonStarGiftResaleAmountMin = ofLong("ton_stargift_resale_amount_min", 10_000_000L);
    public final ConfigLong tonStarGiftResaleAmountMax = ofLong("ton_stargift_resale_amount_max", 10_000_000_000_000L);

    public final ConfigInt stargiftsCollectionsLimit = ofInt("stargifts_collections_limit", 100);
    public final ConfigInt stargiftsCollectionGiftsLimit = ofInt("stargifts_collection_gifts_limit", 100);
    public final ConfigInt storiesAlbumsLimit = ofInt("stories_albums_limit", 100);
    public final ConfigInt storiesAlbumStoriesLimit = ofInt("stories_album_stories_limit", 100);

    public final ConfigTime messageTypingDraftTtl = ofTime("message_typing_draft_ttl", 30, TimeUnit.SECONDS);

    public final ConfigTime groupCallMessageTtl = ofTime("group_call_message_ttl", 10, TimeUnit.SECONDS);
    public final ConfigInt groupCallMessageLengthLimit = ofInt("group_call_message_length_limit", 128);

    public final ConfigInt contactNoteLengthLimit = ofInt("contact_note_length_limit", 128);

    public final ConfigInt passkeysAccountPasskeysMax = ofInt("passkeys_account_passkeys_max", 5);

    public final ConfigBoolean settingsDisplayPasskeys = ofBoolean("settings_display_passkeys", BuildVars.DEBUG_VERSION ? true : false);

    public final ConfigBoolean disableBlurInLightTheme = ofBoolean("android_disable_blur_in_light_theme", false);
    public final ConfigBoolean disableBlurInDarkTheme = ofBoolean("android_disable_blur_in_dark_theme", false);

    public final ConfigTime noForwardsRequestExpirePeriod = ofTime("no_forwards_request_expire_period", 86400, TimeUnit.SECONDS);
    public final ConfigTime pollClosePeriodMax = ofTime("poll_close_period_max", 86400 * 30, TimeUnit.SECONDS);

    public final ConfigString musicSearchUsername = ofString("music_search_username", null);

    public final ConfigInt pollAnswersMax = ofInt("poll_answers_max", 12);
    public final ConfigInt pollCountriesMax = ofInt("poll_countries_max", 12);
    public final ConfigInt pollAnswerLengthMax = ofInt("poll_answer_length_max", 100);
    public final ConfigInt pollQuestionLengthMax = ofInt("poll_question_length_max", 255);
    public final ConfigInt pollSolutionLengthMax = ofInt("poll_solution_length_max", 200);
    public final ConfigInt pollCaptionLengthMax = ofInt("poll_caption_length_max", 300);

    public final ConfigTime pollAnswerDeletePeriod = ofTime("poll_answer_delete_period", 300, TimeUnit.SECONDS);

    public final ConfigInt botsCreateLimitDefault = ofInt("bots_create_limit_default", 20);
    public final ConfigInt botsCreateLimitPremium = ofInt("bots_create_limit_premium", 40);

    public final ConfigString phoneCountryIso2 = ofString("phone_country_iso2", "en");

    public final ConfigInt aicomposeToneExamplesNum = ofInt("aicompose_tone_examples_num", 3);
    public final ConfigInt aicomposeToneTitleLengthMax = ofInt("aicompose_tone_title_length_max", 12);
    public final ConfigInt aicomposeTonePromptLengthMax = ofInt("aicompose_tone_prompt_length_max", 1024);
    public final ConfigInt aicomposeToneSavedLimitDefault = ofInt("aicompose_tone_saved_limit_default", 5);
    public final ConfigInt aicomposeToneSavedLimitPremium = ofInt("aicompose_tone_saved_limit_premium", 20);

    public final ConfigBoolean messagePrimaryEditedDate = ofBoolean("message_primary_edited_date", false);

    public final ConfigInt richMessageLengthLimit = ofInt("rich_message_length_limit", 32_768);
    public final ConfigInt richMessageMaxBlocks = ofInt("rich_message_max_blocks", 500);
    public final ConfigInt richMessageMaxDepth = ofInt("rich_message_max_depth", 16);
    public final ConfigInt richMessageMaxMedia = ofInt("rich_message_max_media", 50);
    public final ConfigInt richMessageMaxTableCols = ofInt("rich_message_max_table_cols", 20);
    public final ConfigString richMessagePosting = ofString("rich_message_posting", "premium");

    public final ConfigInt communityPeersLimit = ofInt("community_peers_limit", 100);
    public final ConfigInt communityBotPeersLimit = ofInt("community_bot_peers_limit", 100);

    public final ConfigInt messageLengthLimitDefault = ofInt("message_length_limit_default", 4096);
    public final ConfigInt messageLengthLimitPremium = ofInt("message_length_limit_premium", 8192);

    public final ConfigBoolean starsSpendTopUpInvoiceDisabled = ofBoolean("stars_spend_topup_invoice_disabled", false);

    // Official 13.4.6 additions. wallet_available defaults to false here
    // (official defaults to DEBUG_VERSION): the wallet engine/native layer
    // (libtgrust) is linked and the shared entry points are wired, but this
    // is a funds feature, so it must stay closed until the server
    // explicitly enables it. Every wallet entry point gates on this flag.
    public final ConfigBoolean walletAvailable = ofBooleanReset("wallet_available", false);
    public final ConfigBoolean starsResaleTonTopupEnabled = ofBooleanReset("stars_resale_ton_topup_enabled", false);
    public final ConfigStringSet walletCardBgGifts = ofStringSet("wallet_card_bg_gifts");
    public final ConfigString speechToText = ofString("speech_to_text", "enabled");

    // Official 13.4.6 additions (types/defaults/config keys per official
    // AppGlobalConfig; wallet features stay off/safe by default until the
    // server enables them: walletStaking=false, and the paid-message amount
    // check stays enabled).
    public final ConfigLong walletTransferMinNanos = ofLong("wallet_transfer_min_nanos", 100_000_000L);
    public final ConfigBoolean walletPaidMessageRecipientMessageAmountCheck = ofBoolean("wallet_paid_message_recipient_message_amount_check", true);
    public final ConfigBoolean walletStaking = ofBooleanReset("wallet_staking", false);
    public final ConfigInt captionLengthLimitDefault = ofInt("caption_length_limit_default", 1024);
    public final ConfigInt captionLengthLimitPremium = ofInt("caption_length_limit_premium", 4096);
    public final ConfigBoolean giftAttachMenuIcon = ofBoolean("premium_gift_attach_menu_icon", false);
    public final ConfigBoolean giftTextFieldIcon = ofBoolean("premium_gift_text_field_icon", false);
    public final ConfigString tonBlockchainExplorerUrl = ofString("ton_blockchain_explorer_url", "https://tonviewer.com/");
    public final ConfigDouble starsUsdWithdrawRate1000 = ofDouble("stars_usd_withdraw_rate_x1000", 1200);
    public final ConfigInt stargiftsMessageLengthMax = ofInt("stargifts_message_length_max", 255);
    public final ConfigBoolean simBindDiagnostics = ofBooleanReset("sim_bind_diagnostics", false);
    public final ConfigString callAudioDevice = ofString("android_call_audio_device", "java");
    public final ConfigString groupCallEngine = ofString("android_group_call_engine", "reference");
    public final ConfigBoolean callDredKillswitch = ofBooleanReset("android_killswitch_disable_call_dred", false);
    public final ConfigInt groupCallDredLoss = ofInt("group_call_dred_loss", 25);
    public final ConfigBoolean groupCallDredReceiveKillswitch = ofBooleanReset("android_killswitch_disable_group_call_dred_receive", false);
    public final ConfigString newsFeed = ofString("news_feed", "premium");
    // Official key (default false, kept when absent); MessagesController's legacy
    // sponsoredLinksInappAllow field still parses the same key for the older call sites.
    public final ConfigBoolean sponsoredLinksInappAllow = ofBoolean("sponsored_links_inapp_allow", false);

    // Remaining official 13.4.6 keys that were absent from this tree entirely (the other 168
    // official keys not declared here are still parsed by MessagesController.applyAppConfig).
    // Types/defaults/ranges/absent policy follow official AppGlobalConfig, with two deliberate
    // exceptions: androidMtprotoEngine defaults to false (official defaults to DEBUG_VERSION,
    // which is hard-coded true in Huanghun's BuildConfig, and the Rust engine is not linked
    // here), and no key enables a feature by itself -- the consumers (resale filters, bot
    // usernames, welcome messages, widget kill switch, agent bots) still need their hooks.
    public final ConfigBoolean stargiftsFragmentResaleEnabled = ofBooleanReset("stargifts_fragment_resale_enabled", false);
    public final ConfigBoolean stargiftsFixedSaleEnabled = ofBooleanReset("stargifts_fixed_sale_enabled", false);
    public final ConfigString stargiftsStarsResale = ofStringReset("stargifts_stars_resale", "default");
    public final ConfigString stargiftsTonResale = ofStringReset("stargifts_ton_resale", "default");
    public final ConfigInt stargiftsMergedResaleCollectionsLimit = ofInt("stargifts_merged_resale_collections_limit", 5, 1, Integer.MAX_VALUE);
    public final ConfigBoolean stargiftsCraftMintedFirstSource = ofBoolean("stargifts_craft_minted_first_source", false);
    public final ConfigBoolean androidMtprotoEngine = ofBooleanReset("android_mtproto_engine", false);
    public final ConfigInt botAdditionalUsernamesLimit = ofInt("bot_additional_usernames_limit", 2, 0, Integer.MAX_VALUE);
    public final ConfigInt ephemeralWelcomeMessagesMax = ofInt("ephemeral_welcome_messages_max", 5, 1, Integer.MAX_VALUE);
    public final ConfigStringSet botAllowedSuffixes = ofStringSet("bot_allowed_suffixes", Collections.singleton("bot"));
    public final ConfigLong walletGaslessMinNanos = ofLong("wallet_gasless_min_nanos", 100_000_000L, 0, Long.MAX_VALUE);
    public final ConfigLongSet agentBotIds = ofLongSet("agent_bot_ids");
    public final ConfigBoolean widgetsDisabled = ofBoolean("widgets_disabled", false);
    public final ConfigInt widgetsProcesses = ofInt("widgets_processes", 6, 1, 8);

    /* * */

    public boolean apply(SharedPreferences.Editor editor, TLRPC.TL_jsonObject object) {
        boolean changed = false;
        final HashSet<String> present = new HashSet<>();

        for (int a = 0, N = object.value.size(); a < N; a++) {
            final TLRPC.TL_jsonObjectValue value = object.value.get(a);
            final ConfigInternal configHandler = map.get(value.key);
            if (configHandler == null) {
                continue;
            }

            present.add(value.key);
            changed |= configHandler.apply(editor, value.value);
        }

        // Official AbsentPolicy.RESET_TO_DEFAULT: a key the server stops sending goes back to
        // its default instead of keeping the last sent value (e.g. wallet_available withdrawn
        // must close the wallet again). Keys not marked reset keep their last value, as before.
        for (java.util.Map.Entry<String, ConfigInternal> entry : map.entrySet()) {
            if (!present.contains(entry.getKey())) {
                changed |= entry.getValue().applyAbsent(editor);
            }
        }

        return changed;
    }

    public void load(SharedPreferences preferences) {
        for (ConfigInternal configHandler : map.values()) {
            try {
                configHandler.load(preferences);
            } catch (ClassCastException e) {
                FileLog.e(e);
            }
        }
    }



    /* * */

    private interface ConfigInternal {
        boolean apply(SharedPreferences.Editor editor, TLRPC.JSONValue tlValue);
        void load(SharedPreferences preferences);
        default boolean applyAbsent(SharedPreferences.Editor editor) {
            return false;
        }
    }

    public static class ConfigInt {
        private final Internal handler;

        private ConfigInt(String name, int defaultValue) {
            this.handler = new Internal(name, defaultValue, Integer.MIN_VALUE, Integer.MAX_VALUE);
        }

        private ConfigInt(String name, int defaultValue, int min, int max) {
            this.handler = new Internal(name, defaultValue, min, max);
        }

        public int get() {
            return handler.value;
        }

        private static class Internal implements ConfigInternal {
            private final String name;
            private final int defaultValue;
            private final int min;
            private final int max;
            private int value;

            private Internal(String name, int defaultValue, int min, int max) {
                this.name = name;
                this.defaultValue = defaultValue;
                this.min = min;
                this.max = max;
                this.value = defaultValue;
            }

            private int clamp(int v) {
                return Math.max(min, Math.min(max, v));
            }

            @Override
            public boolean apply(SharedPreferences.Editor editor, TLRPC.JSONValue tlValue) {
                if (tlValue instanceof TLRPC.TL_jsonNumber) {
                    TLRPC.TL_jsonNumber num = (TLRPC.TL_jsonNumber) tlValue;
                    final int newValue = clamp((int) num.value);
                    if (newValue != value) {
                        value = newValue;
                        editor.putInt(name, value);
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void load(SharedPreferences preferences) {
                value = clamp(preferences.getInt(name, defaultValue));
            }
        }
    }

    public static class ConfigLong {
        private final Internal handler;

        private ConfigLong(String name, long defaultValue) {
            this.handler = new Internal(name, defaultValue);
        }

        private ConfigLong(String name, long defaultValue, long min, long max) {
            this.handler = new Internal(name, defaultValue, min, max);
        }

        public long get() {
            return handler.value;
        }

        private static class Internal implements ConfigInternal {
            private final String name;
            private final long defaultValue;
            private final long min;
            private final long max;
            private long value;

            private Internal(String name, long defaultValue) {
                this(name, defaultValue, Long.MIN_VALUE, Long.MAX_VALUE);
            }

            private Internal(String name, long defaultValue, long min, long max) {
                this.name = name;
                this.defaultValue = defaultValue;
                this.min = min;
                this.max = max;
                this.value = defaultValue;
            }

            private long clamp(long v) {
                return Math.max(min, Math.min(max, v));
            }

            @Override
            public boolean apply(SharedPreferences.Editor editor, TLRPC.JSONValue tlValue) {
                if (tlValue instanceof TLRPC.TL_jsonNumber) {
                    TLRPC.TL_jsonNumber num = (TLRPC.TL_jsonNumber) tlValue;
                    final long newValue = clamp((long) num.value);
                    if (newValue != value) {
                        value = newValue;
                        editor.putLong(name, value);
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void load(SharedPreferences preferences) {
                value = clamp(preferences.getLong(name, defaultValue));
            }
        }
    }

    public static class ConfigDouble {
        private final Internal handler;

        private ConfigDouble(String name, double defaultValue) {
            this.handler = new Internal(name, defaultValue);
        }

        public double get() {
            return handler.value;
        }

        private static class Internal implements ConfigInternal {
            private final String name;
            private final double defaultValue;
            private double value;

            private Internal(String name, double defaultValue) {
                this.name = name;
                this.defaultValue = defaultValue;
                this.value = defaultValue;
            }

            @Override
            public boolean apply(SharedPreferences.Editor editor, TLRPC.JSONValue tlValue) {
                if (tlValue instanceof TLRPC.TL_jsonNumber) {
                    TLRPC.TL_jsonNumber num = (TLRPC.TL_jsonNumber) tlValue;
                    if (num.value != value) {
                        value = num.value;
                        editor.putFloat(name, (float) value);
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void load(SharedPreferences preferences) {
                value = preferences.getFloat(name, (float) defaultValue);
            }
        }
    }

    public static class ConfigString {
        private final Internal handler;

        private ConfigString(String name, String defaultValue) {
            this.handler = new Internal(name, defaultValue, false);
        }

        private ConfigString(String name, String defaultValue, boolean resetToDefault) {
            this.handler = new Internal(name, defaultValue, resetToDefault);
        }

        public String get() {
            return handler.value;
        }

        public boolean is(String value) {
            return TextUtils.equals(get(), value);
        }

        private static class Internal implements ConfigInternal {
            private final String name;
            private final String defaultValue;
            private final boolean resetToDefault;
            private String value;

            private Internal(String name, String defaultValue, boolean resetToDefault) {
                this.name = name;
                this.defaultValue = defaultValue;
                this.resetToDefault = resetToDefault;
                this.value = defaultValue;
            }

            @Override
            public boolean apply(SharedPreferences.Editor editor, TLRPC.JSONValue tlValue) {
                if (tlValue instanceof TLRPC.TL_jsonString) {
                    TLRPC.TL_jsonString num = (TLRPC.TL_jsonString) tlValue;
                    if (!TextUtils.equals(num.value, value)) {
                        value = num.value;
                        editor.putString(name, value);
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void load(SharedPreferences preferences) {
                value = preferences.getString(name, defaultValue);
            }

            @Override
            public boolean applyAbsent(SharedPreferences.Editor editor) {
                if (!resetToDefault || TextUtils.equals(value, defaultValue)) {
                    return false;
                }
                value = defaultValue;
                editor.remove(name);
                return true;
            }
        }
    }

    public static class ConfigBoolean {
        private final Internal handler;

        private ConfigBoolean(String name, boolean defaultValue) {
            this.handler = new Internal(name, defaultValue, false);
        }

        private ConfigBoolean(String name, boolean defaultValue, boolean resetToDefault) {
            this.handler = new Internal(name, defaultValue, resetToDefault);
        }

        public boolean get() {
            return handler.value;
        }

        /** Called (on the applying thread) whenever the value actually changes. */
        public void addListener(Runnable listener) {
            handler.listeners.add(listener);
        }

        private static class Internal implements ConfigInternal {
            private final String name;
            private final boolean defaultValue;
            private final boolean resetToDefault;
            private boolean value;
            private final java.util.ArrayList<Runnable> listeners = new java.util.ArrayList<>();

            private void notifyListeners() {
                for (Runnable listener : listeners) {
                    listener.run();
                }
            }

            private Internal(String name, boolean defaultValue, boolean resetToDefault) {
                this.name = name;
                this.defaultValue = defaultValue;
                this.resetToDefault = resetToDefault;
                this.value = defaultValue;
            }

            @Override
            public boolean apply(SharedPreferences.Editor editor, TLRPC.JSONValue tlValue) {
                if (tlValue instanceof TLRPC.TL_jsonBool) {
                    TLRPC.TL_jsonBool num = (TLRPC.TL_jsonBool) tlValue;
                    if (num.value != value) {
                        value = num.value;
                        editor.putBoolean(name, value);
                        notifyListeners();
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void load(SharedPreferences preferences) {
                value = preferences.getBoolean(name, defaultValue);
            }

            @Override
            public boolean applyAbsent(SharedPreferences.Editor editor) {
                if (!resetToDefault || value == defaultValue) {
                    return false;
                }
                value = defaultValue;
                editor.remove(name);
                notifyListeners();
                return true;
            }
        }
    }

    public static class ConfigStringSet {
        private final Internal handler;

        private ConfigStringSet(String name) {
            this.handler = new Internal(name, Collections.emptySet());
        }

        private ConfigStringSet(String name, Set<String> defaultValue) {
            this.handler = new Internal(name, defaultValue);
        }

        public Set<String> get() {
            return handler.value;
        }

        private static class Internal implements ConfigInternal {
            private final String name;
            private final Set<String> defaultValue;
            private Set<String> value;

            private Internal(String name, Set<String> defaultValue) {
                this.name = name;
                this.defaultValue = Collections.unmodifiableSet(new HashSet<>(defaultValue));
                this.value = this.defaultValue;
            }

            @Override
            public boolean apply(SharedPreferences.Editor editor, TLRPC.JSONValue tlValue) {
                if (tlValue instanceof TLRPC.TL_jsonArray) {
                    final HashSet<String> newValue = new HashSet<>();
                    for (TLRPC.JSONValue item : ((TLRPC.TL_jsonArray) tlValue).value) {
                        if (item instanceof TLRPC.TL_jsonString) {
                            newValue.add(((TLRPC.TL_jsonString) item).value);
                        }
                    }
                    if (!newValue.equals(value)) {
                        value = newValue;
                        editor.putStringSet(name, new HashSet<>(newValue));
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void load(SharedPreferences preferences) {
                final Set<String> stored = preferences.getStringSet(name, null);
                value = stored != null ? new HashSet<>(stored) : defaultValue;
            }
        }
    }

    public static class ConfigLongSet {
        private final Internal handler;

        private ConfigLongSet(String name) {
            this.handler = new Internal(name);
        }

        public Set<Long> get() {
            return handler.value;
        }

        public boolean contains(long id) {
            return handler.value.contains(id);
        }

        private static class Internal implements ConfigInternal {
            private final String name;
            private Set<Long> value = Collections.emptySet();

            private Internal(String name) {
                this.name = name;
            }

            @Override
            public boolean apply(SharedPreferences.Editor editor, TLRPC.JSONValue tlValue) {
                if (tlValue instanceof TLRPC.TL_jsonArray) {
                    final HashSet<Long> newValue = new HashSet<>();
                    for (TLRPC.JSONValue item : ((TLRPC.TL_jsonArray) tlValue).value) {
                        if (item instanceof TLRPC.TL_jsonNumber) {
                            final double number = ((TLRPC.TL_jsonNumber) item).value;
                            if (number == Math.rint(number) && Math.abs(number) < 9.223372036854775807E18) {
                                newValue.add((long) number);
                            }
                        } else if (item instanceof TLRPC.TL_jsonString) {
                            // Ids past 2^53 come as strings: a JSON number would lose their low digits.
                            try {
                                newValue.add(Long.parseLong(((TLRPC.TL_jsonString) item).value));
                            } catch (NumberFormatException | NullPointerException ignored) {
                            }
                        }
                    }
                    if (!newValue.equals(value)) {
                        value = Collections.unmodifiableSet(newValue);
                        final HashSet<String> stored = new HashSet<>();
                        for (Long id : newValue) {
                            stored.add(Long.toString(id));
                        }
                        editor.putStringSet(name, stored);
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void load(SharedPreferences preferences) {
                final Set<String> stored = preferences.getStringSet(name, null);
                if (stored == null) {
                    value = Collections.emptySet();
                    return;
                }
                final HashSet<Long> newValue = new HashSet<>();
                for (String s : stored) {
                    try {
                        newValue.add(Long.parseLong(s));
                    } catch (NumberFormatException | NullPointerException ignored) {
                    }
                }
                value = Collections.unmodifiableSet(newValue);
            }
        }
    }

    public static class ConfigTime {
        private final ConfigLong.Internal handler;
        private final TimeUnit timeUnit;

        private ConfigTime(String name, TimeUnit timeUnit, long defaultValue) {
            this.handler = new ConfigLong.Internal(name, defaultValue);
            this.timeUnit = timeUnit;
        }

        public long get(TimeUnit timeUnit) {
            return timeUnit.convert(handler.value, this.timeUnit);
        }
    }

    private ConfigInt ofInt(String name, int defaultValue) {
        ConfigInt configInt = new ConfigInt(name, defaultValue);
        map.put(name, configInt.handler);

        return configInt;
    }

    private ConfigInt ofInt(String name, int defaultValue, int min, int max) {
        ConfigInt configInt = new ConfigInt(name, defaultValue, min, max);
        map.put(name, configInt.handler);

        return configInt;
    }

    private ConfigLong ofLong(String name, long defaultValue) {
        ConfigLong configInt = new ConfigLong(name, defaultValue);
        map.put(name, configInt.handler);

        return configInt;
    }

    private ConfigLong ofLong(String name, long defaultValue, long min, long max) {
        ConfigLong configLong = new ConfigLong(name, defaultValue, min, max);
        map.put(name, configLong.handler);

        return configLong;
    }

    private ConfigDouble ofDouble(String name, double defaultValue) {
        ConfigDouble configDouble = new ConfigDouble(name, defaultValue);
        map.put(name, configDouble.handler);

        return configDouble;
    }

    private ConfigBoolean ofBoolean(String name, boolean defaultValue) {
        ConfigBoolean configBoolean = new ConfigBoolean(name, defaultValue);
        map.put(name, configBoolean.handler);

        return configBoolean;
    }

    /** Official AbsentPolicy.RESET_TO_DEFAULT: absent from a server config means back to the default. */
    private ConfigBoolean ofBooleanReset(String name, boolean defaultValue) {
        ConfigBoolean configBoolean = new ConfigBoolean(name, defaultValue, true);
        map.put(name, configBoolean.handler);

        return configBoolean;
    }

    private ConfigString ofStringReset(String name, String defaultValue) {
        ConfigString config = new ConfigString(name, defaultValue, true);
        map.put(name, config.handler);

        return config;
    }

    private ConfigString ofString(String name, String defaultValue) {
        ConfigString config = new ConfigString(name, defaultValue);
        map.put(name, config.handler);

        return config;
    }

    private ConfigStringSet ofStringSet(String name) {
        ConfigStringSet config = new ConfigStringSet(name);
        map.put(name, config.handler);

        return config;
    }

    private ConfigStringSet ofStringSet(String name, Set<String> defaultValue) {
        ConfigStringSet config = new ConfigStringSet(name, defaultValue);
        map.put(name, config.handler);

        return config;
    }

    private ConfigLongSet ofLongSet(String name) {
        ConfigLongSet config = new ConfigLongSet(name);
        map.put(name, config.handler);

        return config;
    }

    private ConfigTime ofTime(String name, long defaultValue, TimeUnit timeUnit) {
        ConfigTime configInt = new ConfigTime(name, timeUnit, defaultValue);
        map.put(name, configInt.handler);

        return configInt;
    }

    public static AppGlobalConfig getInstance(int num) {
        return MessagesController.getInstance(num).config;
    }
}
