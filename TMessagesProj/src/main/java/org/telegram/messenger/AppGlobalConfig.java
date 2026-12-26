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
    // Huanghun: forced on for every signed-in account (user request) — the
    // server only pushes wallet_available=true to some accounts, which hid
    // every wallet entry on the others. Local ledger stays per-UID.
    public final ConfigBoolean walletAvailable = ofBooleanForcedTrue("wallet_available");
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

    // Remaining official 13.4.6 registry keys (types/defaults per official
    // AppGlobalConfig), so server config for these limits/switches is parsed
    // and persisted instead of dropped. Legacy MessagesController parsing of
    // the same keys is unchanged.
    public final ConfigInt quickReplyMessagesLimit = ofInt("quick_reply_messages_limit", 20, 1, Integer.MAX_VALUE);
    public final ConfigBoolean downloadImprovementKillswitch = ofBooleanReset("android_download_improvement_killswitch", false);
    public final ConfigBoolean pkpassPreviewDisabled = ofBoolean("pkpass_preview_disabled", false);
    public final ConfigLong boostsPerSentGift = ofLong("boosts_per_sent_gift", 3);
    public final ConfigLong giveawayBoostsPerPremium = ofLong("giveaway_boosts_per_premium", 4);
    public final ConfigLong giveawayPeriodMax = ofLong("giveaway_period_max", 7);
    public final ConfigLong giveawayAddPeersMax = ofLong("giveaway_add_peers_max", 10);
    public final ConfigLong giveawayCountriesMax = ofLong("giveaway_countries_max", 10);
    public final ConfigBoolean uploadMarkupVideo = ofBoolean("upload_markup_video", true);
    public final ConfigString premiumBotUsername = ofString("premium_bot_username", null);
    public final ConfigInt verifyAgeMin = ofInt("verify_age_min", 18);
    public final ConfigString premiumInvoiceSlug = ofString("premium_invoice_slug", null);
    public final ConfigBoolean filtersEnabled = ofBoolean("dialog_filters_enabled", false);
    public final ConfigString youtubePipType = ofString("youtube_pip", "disabled");
    public final ConfigBoolean qrLoginCamera = ofBoolean("qr_login_camera", true);
    public final ConfigBoolean saveGifsWithStickers = ofBoolean("save_gifs_with_stickers", false);
    public final ConfigBoolean autoarchiveAvailable = ofBoolean("autoarchive_setting_available", false);
    public final ConfigInt groupCallVideoMaxParticipants = ofInt("groupcall_video_participants_max", 30);
    public final ConfigInt chatReadMarkSizeThreshold = ofInt("chat_read_mark_size_threshold", 100);
    public final ConfigBoolean suggestStickersApiOnly = ofBoolean("stickers_emoji_suggest_only_api", false);
    public final ConfigInt ringtoneSizeMax = ofInt("ringtone_size_max", 1024_00);
    public final ConfigInt ringtoneDurationMax = ofInt("ringtone_duration_max", 5);
    public final ConfigInt savedGifsLimitDefault = ofInt("saved_gifs_limit_default", 200);
    public final ConfigInt savedGifsLimitPremium = ofInt("saved_gifs_limit_premium", 400);
    public final ConfigInt stickersFavedLimitDefault = ofInt("stickers_faved_limit_default", 5);
    public final ConfigInt stickersFavedLimitPremium = ofInt("stickers_faved_limit_premium", 200);
    public final ConfigInt maxPinnedDialogsCountDefault = ofInt("pinned_dialogs_count_max_default", 5);
    public final ConfigInt maxPinnedDialogsCountPremium = ofInt("pinned_dialogs_count_max_premium", 5);
    public final ConfigInt dialogFiltersLimitDefault = ofInt("dialog_filters_limit_default", 10);
    public final ConfigInt dialogFiltersLimitPremium = ofInt("dialog_filters_limit_premium", 20);
    public final ConfigInt dialogFiltersChatsLimitDefault = ofInt("dialog_filters_chats_limit_default", 100);
    public final ConfigInt dialogFiltersChatsLimitPremium = ofInt("dialog_filters_chats_limit_premium", 200);
    public final ConfigInt dialogFiltersPinnedLimitDefault = ofInt("dialog_filters_pinned_limit_default", 5);
    public final ConfigInt dialogFiltersPinnedLimitPremium = ofInt("dialog_filters_pinned_limit_premium", 10);
    public final ConfigInt publicLinksLimitPremium = ofInt("channels_public_limit_premium", 20);
    public final ConfigInt storyCaptionLengthLimitDefault = ofInt("story_caption_length_limit_default", 200);
    public final ConfigInt storyCaptionLengthLimitPremium = ofInt("story_caption_length_limit_premium", 2048);
    public final ConfigInt aboutLengthLimitDefault = ofInt("about_length_limit_default", 70);
    public final ConfigInt aboutLengthLimitPremium = ofInt("about_length_limit_premium", 140);
    public final ConfigInt reactionsUserMaxDefault = ofInt("reactions_user_max_default", 1);
    public final ConfigInt reactionsUserMaxPremium = ofInt("reactions_user_max_premium", 3);
    public final ConfigInt reactionsInChatMax = ofInt("reactions_in_chat_max", 3);
    public final ConfigInt forumUpgradeParticipantsMin = ofInt("forum_upgrade_participants_min", 200);
    public final ConfigInt topicsPinnedLimit = ofInt("topics_pinned_limit", 3);
    public final ConfigInt telegramAntispamGroupSizeMin = ofInt("telegram_antispam_group_size_min", 100);
    public final ConfigInt hiddenMembersGroupSizeMin = ofInt("hidden_members_group_size_min", 100);
    public final ConfigInt chatlistUpdatePeriod = ofInt("chatlist_update_period", 3600);
    public final ConfigInt checkResetLangpack = ofInt("android_check_reset_langpack", 0);
    public final ConfigInt chatlistInvitesLimitDefault = ofInt("chatlist_invites_limit_default", 3);
    public final ConfigInt storyExpiringLimitDefault = ofInt("story_expiring_limit_default", 50);
    public final ConfigInt storyExpiringLimitPremium = ofInt("story_expiring_limit_premium", 100);
    public final ConfigInt storiesSuggestedReactionsLimitDefault = ofInt("stories_suggested_reactions_limit_default", 1);
    public final ConfigInt storiesSuggestedReactionsLimitPremium = ofInt("stories_suggested_reactions_limit_premium", 5);
    public final ConfigInt storiesSentWeeklyLimitDefault = ofInt("stories_sent_weekly_limit_default", 7);
    public final ConfigInt storiesSentWeeklyLimitPremium = ofInt("stories_sent_weekly_limit_premium", 70);
    public final ConfigInt storiesSentMonthlyLimitDefault = ofInt("stories_sent_monthly_limit_default", 30);
    public final ConfigInt storiesSentMonthlyLimitPremium = ofInt("stories_sent_monthly_limit_premium", 300);
    public final ConfigInt chatlistJoinedLimitDefault = ofInt("chatlists_joined_limit_default", 2);
    public final ConfigBoolean disableBotFullscreenBlur = ofBoolean("bot_fullscreen_blur_disable", false);
    public final ConfigLong starsPaidMessageAmountMax = ofLong("stars_paid_message_amount_max", 10_000L);
    public final ConfigInt starsPaidMessageCommissionPermille = ofInt("stars_paid_message_commission_permille", 850);
    public final ConfigInt stargiftsPinnedToTopLimit = ofInt("stargifts_pinned_to_top_limit", 6);
    public final ConfigBoolean starsPaidMessagesAvailable = ofBoolean("stars_paid_messages_available", true);
    public final ConfigBoolean enableGiftsInProfile = ofBoolean("enable_gifts_in_profile", true);
    public final ConfigString storiesEntities = ofString("stories_entities", "premium");
    public final ConfigBoolean storiesExportNopublicLink = ofBoolean("stories_export_nopublic_link", false);
    public final ConfigInt quoteLengthMax = ofInt("quote_length_max", 1024);
    public final ConfigBoolean giveawayGiftsPurchaseAvailable = ofBoolean("giveaway_gifts_purchase_available", false);
    public final ConfigInt transcribeAudioTrialDurationMax = ofInt("transcribe_audio_trial_duration_max", 300);
    public final ConfigInt recommendedChannelsLimitDefault = ofInt("recommended_channels_limit_default", 10);
    public final ConfigInt recommendedChannelsLimitPremium = ofInt("recommended_channels_limit_premium", 100);
    public final ConfigInt boostsChannelLevelMax = ofInt("boosts_channel_level_max", 100);
    public final ConfigInt channelRestrictSponsoredLevelMin = ofInt("channel_restrict_sponsored_level_min", 30);
    public final ConfigInt channelAutotranslationLevelMin = ofInt("channel_autotranslation_level_min", 3);
    public final ConfigInt channelBgIconLevelMin = ofInt("channel_bg_icon_level_min", 1);
    public final ConfigInt channelProfileIconLevelMin = ofInt("channel_profile_bg_icon_level_min", 1);
    public final ConfigInt channelEmojiStatusLevelMin = ofInt("channel_emoji_status_level_min", 1);
    public final ConfigInt groupCustomWallpaperLevelMin = ofInt("group_custom_wallpaper_level_min", 1);
    public final ConfigInt groupTranscribeLevelMin = ofInt("group_transcribe_level_min", 1);
    public final ConfigInt quickRepliesLimit = ofInt("quick_replies_limit", 10);
    public final ConfigInt groupWallpaperLevelMin = ofInt("group_wallpaper_level_min", 1);
    public final ConfigInt groupEmojiStatusLevelMin = ofInt("group_emoji_status_level_min", 1);
    public final ConfigInt groupEmojiStickersLevelMin = ofInt("group_emoji_stickers_level_min", 1);
    public final ConfigInt groupProfileBgIconLevelMin = ofInt("group_profile_bg_icon_level_min", 1);
    public final ConfigInt channelWallpaperLevelMin = ofInt("channel_wallpaper_level_min", 1);
    public final ConfigInt channelCustomWallpaperLevelMin = ofInt("channel_custom_wallpaper_level_min", 1);
    public final ConfigInt savedDialogsPinnedLimitDefault = ofInt("saved_dialogs_pinned_limit_default", 4);
    public final ConfigInt savedDialogsPinnedLimitPremium = ofInt("saved_dialogs_pinned_limit_premium", 6);
    public final ConfigInt uploadPremiumSpeedupNotifyPeriod = ofInt("upload_premium_speedup_notify_period", 3600);
    public final ConfigInt introTitleLengthLimit = ofInt("intro_title_length_limit", 32);
    public final ConfigInt introDescriptionLengthLimit = ofInt("intro_description_length_limit", 72);
    public final ConfigInt businessChatLinksLimit = ofInt("business_chat_links_limit", 100);
    public final ConfigBoolean newNoncontactPeersRequirePremiumWithoutOwnpremium = ofBoolean("new_noncontact_peers_require_premium_without_ownpremium", false);
    public final ConfigInt storiesPinnedToTopCountMax = ofInt("stories_pinned_to_top_count_max", 3);
    public final ConfigLong starsRevenueWithdrawalMin = ofLong("stars_revenue_withdrawal_min", 1000);
    public final ConfigLong starsPaidPostAmountMax = ofLong("stars_paid_post_amount_max", 10_000);
    public final ConfigInt botPreviewMediasMax = ofInt("bot_preview_medias_max", 10);
    public final ConfigString tonProxyAddress = ofString("ton_proxy_address", "magic.org");
    public final ConfigString weatherSearchUsername = ofString("weather_search_username", "izweatherbot");
    public final ConfigBoolean storyWeatherPreload = ofBoolean("story_weather_preload", true);
    public final ConfigBoolean starsGiftsEnabled = ofBoolean("stars_gifts_enabled", true);
    public final ConfigBoolean stargiftsBlocked = ofBoolean("stargifts_blocked", true);
    public final ConfigLong starsPaidReactionAmountMax = ofLong("stars_paid_reaction_amount_max", 10_000L);
    public final ConfigLong starsSubscriptionAmountMax = ofLong("stars_subscription_amount_max", 2500L);
    public final ConfigBoolean starrefProgramAllowed = ofBoolean("starref_program_allowed", false);
    public final ConfigBoolean starrefConnectAllowed = ofBoolean("starref_connect_allowed", false);
    public final ConfigInt starrefMinCommissionPermille = ofInt("starref_min_commission_permille", 1);
    public final ConfigInt starrefMaxCommissionPermille = ofInt("starref_max_commission_permille", 400);
    public final ConfigInt botVerificationDescriptionLengthLimit = ofInt("bot_verification_description_length_limit", 70);
    public final ConfigBoolean callRequestsDisabled = ofBoolean("call_requests_disabled", false);
    public final ConfigInt todoTitleLengthMax = ofInt("todo_title_length_max", 32);
    public final ConfigInt todoItemLengthMax = ofInt("todo_item_length_max", 64);
    public final ConfigString translationsManualEnabled = ofString("translations_manual_enabled", "enabled");
    public final ConfigString translationsAutoEnabled = ofString("translations_auto_enabled", "enabled");
    public final ConfigInt starsGroupcallMessageAmountMax = ofInt("stars_groupcall_message_amount_max", 10_000);
    public final ConfigLong tonStakeddiceStakeAmountMin = ofLong("ton_stakedice_stake_amount_min", 100000000L);
    public final ConfigLong tonStakeddiceStakeAmountMax = ofLong("ton_stakedice_stake_amount_max", 50000000000L);
    public final ConfigBoolean starsLocked = ofBooleanReset("stars_purchase_blocked", true);
    public final ConfigString verifyAgeBotUsername = ofString("verify_age_bot_username", null);
    public final ConfigString verifyAgeCountry = ofStringReset("verify_age_country", "GB");
    public final ConfigBoolean getfileExperimentalParams = ofBooleanReset("getfile_experimental_params", false);
    public final ConfigBoolean smsjobsStickyNotificationEnabled = ofBooleanReset("smsjobs_sticky_notification_enabled", false);
    public final ConfigBoolean videoIgnoreAltDocuments = ofBooleanReset("video_ignore_alt_documents", false);
    public final ConfigBoolean channelRevenueWithdrawalEnabled = ofBooleanReset("channel_revenue_withdrawal_enabled", false);
    public final ConfigBoolean showAnnualPerMonth = ofBooleanReset("show_annual_per_month", false);
    public final ConfigBoolean canEditFactcheck = ofBooleanReset("can_edit_factcheck", false);
    public final ConfigInt factcheckLengthLimit = ofInt("factcheck_length_limit", 1024);
    public final ConfigLong freezeSinceDate = ofLong("freeze_since_date", 0L);
    public final ConfigLong freezeUntilDate = ofLong("freeze_until_date", 0L);
    public final ConfigString freezeAppealUrl = ofStringReset("freeze_appeal_url", "t.me/spambot");
    public final ConfigBoolean premiumLocked = ofBoolean("premium_purchase_blocked", false);
    public final ConfigLong storiesChangelogUserId = ofLong("stories_changelog_user_id", 777000);
    public final ConfigInt largeQueueMaxActiveOperations = ofInt("large_queue_max_active_operations_count", 2);
    public final ConfigInt smallQueueMaxActiveOperations = ofInt("small_queue_max_active_operations_count", 5);
    public final ConfigInt publicLinksLimitDefault = ofInt("channels_public_limit_default", 10);
    public final ConfigTime authorizationAutoconfirmPeriod = ofTime("authorization_autoconfirm_period", 604800, TimeUnit.SECONDS);
    public final ConfigInt reactionsUniqMax = ofInt("reactions_uniq_max", 11);
    public final ConfigBoolean collectDeviceStats = ofBooleanReset("android_collect_device_stats", false);
    public final ConfigInt channelsLimitDefault = ofInt("channels_limit_default", 500);
    public final ConfigBoolean keepAliveService = ofBoolean("keep_alive_service", false);
    public final ConfigBoolean backgroundConnection = ofBoolean("background_connection", false);
    public final ConfigStringSet directPaymentsCurrency = ofStringSet("premium_playmarket_direct_currency_list");
    public final ConfigStringSet authDomains = ofStringSet("url_auth_domains");
    public final ConfigStringSet autologinDomains = ofStringSet("autologin_domains");
    public final ConfigStringSet exportGroupUri = ofStringSet("export_group_urls", Collections.singleton("@g.us/"));
    public final ConfigStringSet exportPrivateUri = ofStringSet("export_private_urls", Collections.singleton("@s.whatsapp.net/"));
    public final ConfigTime chatReadMarkExpirePeriod = ofTime("chat_read_mark_expire_period", 7 * 86400, TimeUnit.SECONDS);
    public final ConfigTime pmReadDateExpirePeriod = ofTime("pm_read_date_expire_period", 7 * 86400, TimeUnit.SECONDS);
    public final ConfigString premiumManageSubscriptionUrl = ofString("premium_manage_subscription_url", "https://play.google.com/store/account/subscriptions?sku=telegram_premium&package=org.telegram.messenger");
    public final ConfigDouble animatedEmojisZoom = ofDouble("emojies_animated_zoom", 0.625);
    public final ConfigTime storiesStealthFuturePeriod = ofTime("stories_stealth_future_period", 25 * 60, TimeUnit.SECONDS);
    public final ConfigTime storiesStealthPastPeriod = ofTime("stories_stealth_past_period", 5 * 60, TimeUnit.SECONDS);
    public final ConfigTime storiesStealthCooldownPeriod = ofTime("stories_stealth_cooldown_period", 60 * 60, TimeUnit.SECONDS);
    public final ConfigInt channelsLimitPremium = ofInt("channels_limit_premium", 1000);
    public final ConfigInt uploadMaxFileParts = ofInt("upload_max_fileparts_default", 4000);
    public final ConfigInt uploadMaxFilePartsPremium = ofInt("upload_max_fileparts_premium", 8000);
    public final ConfigDouble uploadPremiumSpeedupUpload = ofDouble("upload_premium_speedup_upload", 10);
    public final ConfigDouble uploadPremiumSpeedupDownload = ofDouble("upload_premium_speedup_download", 10);
    public final ConfigDouble starsUsdSellRate1000 = ofDouble("stars_usd_sell_rate_x1000", 2000);
    public final ConfigInt chatlistInvitesLimitPremium = ofInt("chatlist_invites_limit_premium", 20);
    public final ConfigInt chatlistsJoinedLimitPremium = ofInt("chatlists_joined_limit_premium", 20);
    public final ConfigTime stargiftsConvertPeriodMax = ofTime("stargifts_convert_period_max", 90 * 86400, TimeUnit.SECONDS);
    public final ConfigInt conferenceCallSizeLimit = ofInt("conference_call_size_limit", 100);
    public final ConfigInt todoItemsMax = ofInt("todo_items_max", 30);
    public final ConfigStringSet exportUri = ofStringSet("export_regex");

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
            try {
                changed |= configHandler.apply(editor, value.value);
            } catch (Throwable e) {
                // A single malformed/mistyped server value must never take
                // down startup config application for every other key.
                FileLog.e(e);
            }
        }

        // Official AbsentPolicy.RESET_TO_DEFAULT: a key the server stops sending goes back to
        // its default instead of keeping the last sent value (e.g. wallet_available withdrawn
        // must close the wallet again). Keys not marked reset keep their last value, as before.
        for (java.util.Map.Entry<String, ConfigInternal> entry : map.entrySet()) {
            if (!present.contains(entry.getKey())) {
                try {
                    changed |= entry.getValue().applyAbsent(editor);
                } catch (Throwable e) {
                    FileLog.e(e);
                }
            }
        }

        return changed;
    }

    public void load(SharedPreferences preferences) {
        for (ConfigInternal configHandler : map.values()) {
            try {
                configHandler.load(preferences);
            } catch (Throwable e) {
                // Stored type may disagree with the registered type (legacy
                // writers, older builds): keep the default, never crash
                // MessagesController construction at startup.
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
        private final boolean forcedTrue;

        private ConfigBoolean(String name, boolean defaultValue) {
            this(name, defaultValue, false, false);
        }

        private ConfigBoolean(String name, boolean defaultValue, boolean resetToDefault) {
            this(name, defaultValue, resetToDefault, false);
        }

        private ConfigBoolean(String name, boolean defaultValue, boolean resetToDefault, boolean forcedTrue) {
            this.handler = new Internal(name, defaultValue, resetToDefault);
            this.forcedTrue = forcedTrue;
        }

        public boolean get() {
            return forcedTrue || handler.value;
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

    /** Huanghun forced-on switch: server config cannot turn it off. */
    private ConfigBoolean ofBooleanForcedTrue(String name) {
        ConfigBoolean configBoolean = new ConfigBoolean(name, true, false, true);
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
