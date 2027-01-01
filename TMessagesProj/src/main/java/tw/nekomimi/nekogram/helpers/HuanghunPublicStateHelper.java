package tw.nekomimi.nekogram.helpers;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/**
 * Cross-account, read-only Huanghun display state.
 *
 * <p>Every Huanghun client publishes its own local Premium / gifts /
 * Stars / Gram / wallet display data to the backup server
 * ({@code PUT /v1/public-state}, see {@link CloudSettingsHelper}) and can
 * read another Huanghun user's published state
 * ({@code GET /v1/public-state/{uid}}) so their profile shows the same
 * membership and gifts they see themselves. This is display data only:
 * nothing here grants real Telegram Premium, gifts or balance, nothing
 * is written to Telegram's servers, and official clients never see it.
 *
 * <p>Reads are cached (memory + disk) and throttled; the synchronous
 * accessors used on hot paths (premium badge, gift wall) only ever read
 * the cache and never touch the network. {@link #fetchIfStale} is the
 * only entry point that may start a request, and it is called from
 * profile screens, not from list rendering.
 */
public final class HuanghunPublicStateHelper {

    private static final String PREFS = "huanghun_public_state_cache";
    private static final long FETCH_THROTTLE_MS = 1_000L;
    private static final long SUCCESS_TTL_MS = 5 * 60_000L;
    private static final long POLL_MS = 3_000L;
    private static final Handler POLL_HANDLER = new Handler(Looper.getMainLooper());
    private static int watchedAccount = -1;
    private static long watchedUid;
    private static final Runnable POLL_RUNNABLE = new Runnable() {
        @Override public void run() {
            if (watchedUid > 0 && watchedAccount >= 0) {
                // Background: nobody is looking, skip this tick's two
                // requests (interval unchanged; foreground resumes).
                if (ApplicationLoader.mainInterfacePaused) {
                    POLL_HANDLER.postDelayed(this, POLL_MS);
                    return;
                }
                fetchInternal(watchedAccount, watchedUid, true);
                // Own state carries gift records merged in by senders;
                // polling only the peer hid incoming records in chat.
                long ownUid = UserConfig.getInstance(watchedAccount).getClientUserId();
                if (ownUid > 0 && ownUid != watchedUid) {
                    fetchInternal(watchedAccount, ownUid, true);
                }
                POLL_HANDLER.postDelayed(this, POLL_MS);
            }
        }
    };

    public static final class Gift {
        public long collectibleId;
        public long documentId;
        public String title = "";
        public String slug = "";
        public long patternDocumentId;
        public int centerColor;
        public int edgeColor;
        public int patternColor;
        public int textColor;
        public boolean localStyle = true;
        public String senderName = "";
        public long catalogGiftId;
        public int giftNum;
        public String modelName = "";
        public String patternName = "";
        public String backdropName = "";
        public long valueAmount;
        public String valueCurrency = "";
        public long valueUsdAmount;
        public int availabilityIssued;
        public int availabilityTotal;
        public long originalSenderId;
        public long originalRecipientId;
        public int originalDate;
        public String originalMessage = "";
        public String patternDocumentData = "";
        public String giftData = "";
    }

    public static final class State {
        public boolean premiumActive;
        public long premiumUntilMs;
        public final ArrayList<Gift> gifts = new ArrayList<>();
        public long stars;
        public long gram;
        public double walletBalance;
        public org.telegram.tgnet.tl.TL_account.TL_businessWorkHours businessHours;
        public org.telegram.tgnet.TLRPC.TL_businessLocation businessLocation;
        public long emojiDocumentId;
        public long emojiUntilSec;
        // Gifts worn around the avatar (挂件), as an explicit id set.
        // The gifts list alone cannot express unwearing: a sender-merged
        // card is preserved by the server after the owner unwears it,
        // so viewers must filter by this set, not the card's flag.
        public final ArrayList<Long> mountedGiftIds = new ArrayList<>();
        public boolean hasMountedGiftIds;
        public long mountedUpdatedAt;
        public long fetchedAtMs;
        public final ArrayList<JSONObject> walletTransfers = new ArrayList<>();
        public final ArrayList<JSONObject> giftRecords = new ArrayList<>();
    }

    private static final java.util.concurrent.ConcurrentHashMap<Long, State> CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final HashMap<Long, Long> LAST_FETCH_MS = new HashMap<>();
    private static final HashSet<Long> IN_FLIGHT = new HashSet<>();
    // uid -> earliest retry time after an error/empty response. Without
    // this, clearing the throttle on error made every dialog-cell bind
    // of a non-Huanghun user (404) fire a fresh network request, so
    // scrolling a long chat list turned into a request storm.
    private static final HashMap<Long, Long> RETRY_AFTER_MS = new HashMap<>();
    private static final long ERROR_RETRY_MS = 30_000L;
    // uid -> last local-mirror rebuild. refreshLocalAccount rebuilds the
    // whole public state (gift JSON, parse, prefs rewrite) on the calling
    // thread; the 3s own-uid poll used to run it every tick. Local changes
    // publish immediately through their own paths, so mirroring at most
    // every 30s (fetchNow forces) loses nothing.
    private static final HashMap<Long, Long> LAST_LOCAL_REFRESH_MS = new HashMap<>();
    private static final long LOCAL_REFRESH_THROTTLE_MS = 30_000L;
    private static volatile boolean diskLoaded;

    private HuanghunPublicStateHelper() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void ensureDiskLoaded() {
        if (diskLoaded || ApplicationLoader.applicationContext == null) {
            return;
        }
        synchronized (HuanghunPublicStateHelper.class) {
            if (diskLoaded) {
                return;
            }
            diskLoaded = true;
            loadDiskCacheLocked();
        }
    }

    private static void loadDiskCacheLocked() {
        try {
            for (java.util.Map.Entry<String, ?> entry : prefs().getAll().entrySet()) {
                if (!(entry.getValue() instanceof String)) {
                    continue;
                }
                try {
                    long uid = Long.parseLong(entry.getKey());
                    State state = parse(new JSONObject((String) entry.getValue()));
                    if (state != null) {
                        CACHE.put(uid, state);
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Cached state for a user, or null when never fetched. Never blocks. */
    public static State getCached(long uid) {
        if (uid <= 0) {
            return null;
        }
        ensureDiskLoaded();
        return CACHE.get(uid);
    }

    /** Display-only Premium flag for the badge paths. Cache only. */
    public static boolean isPremiumActive(long uid) {
        State state = getCached(uid);
        return state != null && state.premiumActive
                && (state.premiumUntilMs <= 0 || state.premiumUntilMs > System.currentTimeMillis());
    }

    /** Published local emoji-status document id, 0 when none/expired. */
    public static long emojiStatusDocumentId(long uid) {
        State s = getCached(uid);
        if (s == null || s.emojiDocumentId <= 0) return 0L;
        if (s.emojiUntilSec > 0 && s.emojiUntilSec <= System.currentTimeMillis() / 1000) return 0L;
        return s.emojiDocumentId;
    }

    public static long premiumUntilMs(long uid) {
        State s = getCached(uid);
        return s == null ? 0L : s.premiumUntilMs;
    }

    /** Published wallet balance in nanotons, 0 when unknown. Cache only. */
    public static long walletBalanceNanos(long uid) {
        State state = getCached(uid);
        return state == null ? 0L : Math.round(state.walletBalance * 1_000_000_000.0);
    }

    public static ArrayList<Gift> getCachedGifts(long uid) {
        State state = getCached(uid);
        return state == null ? new ArrayList<>() : new ArrayList<>(state.gifts);
    }

    /**
     * Published worn-gift ids, or null when the publisher predates the
     * explicit set (viewers then fall back to each gift's localStyle).
     */
    public static ArrayList<Long> mountedGiftIds(long uid) {
        State state = getCached(uid);
        if (state == null || !state.hasMountedGiftIds) return null;
        return new ArrayList<>(state.mountedGiftIds);
    }

    public static boolean hasCachedGifts(long uid) {
        State state = getCached(uid);
        return state != null && !state.gifts.isEmpty();
    }

    /** One-line Chinese summary for a profile subtitle, or null. */
    public static String summaryText(long uid) {
        State state = getCached(uid);
        if (state == null) {
            return null;
        }
        ArrayList<String> parts = new ArrayList<>();
        if (isPremiumActive(uid)) {
            parts.add("黄昏会员");
        }
        if (!state.gifts.isEmpty()) {
            parts.add("礼物 " + state.gifts.size());
        }
        if (state.stars > 0) {
            parts.add("星星 " + String.format(Locale.US, "%,d", state.stars));
        }
        if (state.gram > 0) {
            parts.add("Gram " + String.format(Locale.US, "%,d", state.gram));
        }
        if (state.walletBalance > 0) {
            parts.add("钱包 " + String.format(Locale.US, "%.2f", state.walletBalance));
        }
        return parts.isEmpty() ? null : String.join(" · ", parts);
    }

    /**
     * Display-relevant equality for poll dedup: every field a badge,
     * profile, gift wall or merged-record surface can show. Gift identity
     * is compared by collectible id + worn flag; transfer/record identity
     * by id, so a same-size replacement still counts as changed.
     */
    private static boolean displayStateEquals(State a, State b) {
        if (a.premiumActive != b.premiumActive
                || a.premiumUntilMs != b.premiumUntilMs
                || a.stars != b.stars
                || a.gram != b.gram
                || Double.compare(a.walletBalance, b.walletBalance) != 0
                || a.emojiDocumentId != b.emojiDocumentId
                || a.emojiUntilSec != b.emojiUntilSec
                || a.hasMountedGiftIds != b.hasMountedGiftIds
                || a.mountedUpdatedAt != b.mountedUpdatedAt
                || !a.mountedGiftIds.equals(b.mountedGiftIds)
                || (a.businessHours == null) != (b.businessHours == null)
                || (a.businessLocation == null) != (b.businessLocation == null)
                || a.gifts.size() != b.gifts.size()
                || a.walletTransfers.size() != b.walletTransfers.size()
                || a.giftRecords.size() != b.giftRecords.size()) {
            return false;
        }
        for (int i = 0; i < a.gifts.size(); i++) {
            Gift ga = a.gifts.get(i);
            Gift gb = b.gifts.get(i);
            if (ga.collectibleId != gb.collectibleId || ga.localStyle != gb.localStyle) {
                return false;
            }
        }
        for (int i = 0; i < a.walletTransfers.size(); i++) {
            if (!a.walletTransfers.get(i).optString("id", "")
                    .equals(b.walletTransfers.get(i).optString("id", ""))) {
                return false;
            }
        }
        for (int i = 0; i < a.giftRecords.size(); i++) {
            if (!a.giftRecords.get(i).optString("id", "")
                    .equals(b.giftRecords.get(i).optString("id", ""))) {
                return false;
            }
        }
        return true;
    }

    /** True when a state carries no display effect or merged record at all. */
    private static boolean isEmptyState(State state) {
        return state == null
                || (!state.premiumActive
                && state.gifts.isEmpty()
                && state.mountedGiftIds.isEmpty()
                && state.stars == 0
                && state.gram == 0
                && state.walletBalance == 0
                && state.emojiDocumentId == 0
                && state.businessHours == null
                && state.businessLocation == null
                && state.walletTransfers.isEmpty()
                && state.giftRecords.isEmpty());
    }

    /**
     * Refreshes another user's state when the cache is stale. Safe to
     * call on every profile open: throttled per uid, de-duplicated while
     * in flight, and a no-op for bots, channels and our own accounts
     * (our own state is local and always fresher than the published one).
     */
    public static void fetchIfStale(int currentAccount, long targetUid) { fetchInternal(currentAccount,targetUid,false); }
    private static void fetchInternal(int currentAccount, long targetUid, boolean bypassSuccessTtl) {
        if (targetUid <= 0 || ApplicationLoader.applicationContext == null) {
            return;
        }
        // Throttle/in-flight/backoff check FIRST. This is called from
        // badge rendering (MessagesController.isPremiumUser) on every
        // dialog-cell bind; the account scan below walks all 100 slots
        // (and refreshLocalAccount rebuilds + reparses + rewrites the
        // local mirror), so running it before the throttle check made
        // every bind of a user dialog pay that cost even when the fetch
        // itself was throttled away.
        long now = System.currentTimeMillis();
        synchronized (HuanghunPublicStateHelper.class) {
            ensureDiskLoaded();
            State cachedState = CACHE.get(targetUid);
            if (!bypassSuccessTtl && cachedState != null && cachedState.fetchedAtMs > 0
                    && now - cachedState.fetchedAtMs < SUCCESS_TTL_MS) return;
            Long last = LAST_FETCH_MS.get(targetUid);
            Long retryAfter = RETRY_AFTER_MS.get(targetUid);
            if (IN_FLIGHT.contains(targetUid)
                    || (last != null && now - last < FETCH_THROTTLE_MS)
                    || (retryAfter != null && now < retryAfter)) {
                return;
            }
            IN_FLIGHT.add(targetUid);
            LAST_FETCH_MS.put(targetUid, now);
        }
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            UserConfig config = UserConfig.getInstance(account);
            if (config.isClientActivated() && config.getClientUserId() == targetUid) {
                // Another account logged in on this device: its local
                // membership/gifts/balances are the freshest copy, so
                // mirror them into the display cache instead of skipping
                // (skipping left its profile at balance 0 with no summary
                // even after that account had uploaded its backup).
                boolean refreshDue;
                synchronized (HuanghunPublicStateHelper.class) {
                    Long lastRefresh = LAST_LOCAL_REFRESH_MS.get(targetUid);
                    refreshDue = lastRefresh == null
                            || now - lastRefresh >= LOCAL_REFRESH_THROTTLE_MS;
                    if (refreshDue) {
                        LAST_LOCAL_REFRESH_MS.put(targetUid, now);
                    }
                }
                if (refreshDue) {
                    refreshLocalAccount(account);
                }
                // Own/other logged-in account: still pull published state.
                // Gifts/premium merged in by another Huanghun sender only
                // exist server-side until this fetch; returning on a
                // non-empty local mirror hid them indefinitely.
                break;
            }
        }
        CloudStorageHelper.getInstance(currentAccount).getPublicState(targetUid, (stateJson, error) -> {
            synchronized (HuanghunPublicStateHelper.class) {
                IN_FLIGHT.remove(targetUid);
            }
            if (error != null) {
                // 404 simply means that user is not a Huanghun user (or
                // never published); keep any older cache untouched and
                // back off instead of clearing the throttle: badge
                // rendering calls fetchIfStale on every cell bind, so an
                // immediate retry turned scrolling into a request storm.
                // fetchNow (profile/chat open) still forces a retry.
                synchronized (HuanghunPublicStateHelper.class) {
                    RETRY_AFTER_MS.put(targetUid,
                            System.currentTimeMillis() + ERROR_RETRY_MS);
                }
                return;
            }
            if (stateJson == null || stateJson.length() == 0) {
                // Empty response (no "state" object server-side): it
                // carries no information, so it must not overwrite the
                // cached membership / gifts / balances in memory or on
                // disk. Back off like an error; the next profile/chat
                // open (fetchNow) or a later poll retries.
                synchronized (HuanghunPublicStateHelper.class) {
                    RETRY_AFTER_MS.put(targetUid,
                            System.currentTimeMillis() + ERROR_RETRY_MS);
                }
                return;
            }
            State state = parse(stateJson);
            if (state == null) {
                return;
            }
            if (isEmptyState(state)) {
                State cached = getCached(targetUid);
                if (cached != null && !isEmptyState(cached)) {
                    // Semantically empty state over a non-empty cache
                    // is the same wipe in a fuller envelope; keep the
                    // known effects and retry after the backoff window.
                    synchronized (HuanghunPublicStateHelper.class) {
                        RETRY_AFTER_MS.put(targetUid,
                                System.currentTimeMillis() + ERROR_RETRY_MS);
                    }
                    return;
                }
            }
            state.fetchedAtMs = System.currentTimeMillis();
            // The 3s poll refetches the watched uid forever; when nothing
            // display-relevant changed, skip the prefs rewrite and the
            // UI notifications below (updateInterfaces rebinds visible
            // rows, whose badge check fetched again: a self-exciting
            // loop that kept the main thread busy every poll tick).
            State previous = getCached(targetUid);
            boolean unchanged = previous != null && displayStateEquals(previous, state);
            // v44 marked customEmoji records seen even when the store
            // or the live refresh never happened; one heal pass after
            // upgrading re-stores them regardless of the seen mark.
            boolean emojiHeal = !ApplicationLoader.applicationContext
                    .getSharedPreferences("huanghun_gift_records_seen", Context.MODE_PRIVATE)
                    .getBoolean(targetUid + ":emojiHealV2", false);
            if (!unchanged || previous.fetchedAtMs <= 0 || emojiHeal) {
                applyWalletTransfers(currentAccount, targetUid, state);
                applyGiftRecords(currentAccount, targetUid, state);
            }
            synchronized (HuanghunPublicStateHelper.class) {
                CACHE.put(targetUid, state);
                RETRY_AFTER_MS.remove(targetUid);
            }
            if (unchanged) {
                return;
            }
            // Same account, another device: adopt its worn-gift set so
            // this device's own avatar gifts match (no-op for others).
            try {
                xyz.nextalone.nagram.helper.LocalProfileGiftHelper
                        .applyRemoteMountedState(targetUid, state);
            } catch (Throwable ignored) {
            }
            try {
                prefs().edit().putString(Long.toString(targetUid), stateJson.toString()).apply();
            } catch (Throwable ignored) {
            }
            // Stamp membership marker onto live user object so direct
            // user.premium badge surfaces refresh without restart.
            try {
                org.telegram.tgnet.TLRPC.User live =
                        org.telegram.messenger.MessagesController
                                .getInstance(currentAccount).getUser(targetUid);
                if (live != null && state.premiumActive) live.premium = true;
                if (live != null && state.emojiDocumentId > 0
                        && (state.emojiUntilSec <= 0
                        || state.emojiUntilSec > System.currentTimeMillis() / 1000)) {
                    org.telegram.tgnet.TLRPC.TL_emojiStatus es =
                            new org.telegram.tgnet.TLRPC.TL_emojiStatus();
                    es.document_id = state.emojiDocumentId;
                    if (state.emojiUntilSec > 0) {
                        es.flags |= 1;
                        es.until = (int) state.emojiUntilSec;
                    }
                    live.emoji_status = es;
                }
            } catch (Throwable ignored) {
            }
            NotificationCenter.getInstance(currentAccount)
                    .postNotificationName(NotificationCenter.updateInterfaces,
                            org.telegram.messenger.MessagesController.UPDATE_MASK_STATUS
                            | org.telegram.messenger.MessagesController.UPDATE_MASK_EMOJI_STATUS);
            NotificationCenter.getInstance(currentAccount)
                    .postNotificationName(NotificationCenter.starUserGiftsLoaded, targetUid, null);
        });
    }

    /**
     * Credits merged local TON transfers into the recipient's own local
     * ledger exactly once (by transfer id), so profile pill and wallet
     * page show the received balance and the next whole-state publish
     * does not overwrite the merged credit with the old local number.
     */
    private static void applyWalletTransfers(int currentAccount, long targetUid, State state) {
        if (state.walletTransfers.isEmpty()) return;
        try {
            int ownAccount = -1;
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                UserConfig config = UserConfig.getInstance(account);
                if (config.isClientActivated() && config.getClientUserId() == targetUid) {
                    ownAccount = account;
                    break;
                }
            }
            if (ownAccount < 0) return;
            SharedPreferences seen = ApplicationLoader.applicationContext
                    .getSharedPreferences("huanghun_wallet_transfers_seen", Context.MODE_PRIVATE);
            boolean credited = false;
            for (JSONObject t : state.walletTransfers) {
                String id = t.optString("id", "");
                long amount = t.optLong("amountNanos", 0L);
                if (id.isEmpty() || amount <= 0 || seen.getBoolean(targetUid + ":" + id, false)) {
                    continue;
                }
                org.telegram.ui.Wallet.WalletLocalLedger.Entry entry =
                        org.telegram.ui.Wallet.WalletLocalLedger.credit(
                                ownAccount, amount, t.optLong("senderId", 0L), null, null);
                if (entry != null) {
                    // commit, not apply: the credit is already durable
                    // in the ledger, so the seen mark must be durable
                    // too; an async apply lost to process death would
                    // credit the same transfer again on the next fetch.
                    seen.edit().putBoolean(targetUid + ":" + id, true).commit();
                    credited = true;
                }
            }
            if (credited) {
                refreshLocalAccount(ownAccount);
                State refreshed = getCached(targetUid);
                if (refreshed != null) {
                    state.walletBalance = Math.max(state.walletBalance, refreshed.walletBalance);
                }
                CloudSettingsHelper.getInstance().publishPublicState(ownAccount);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /**
     * Inserts incoming chat records for TON/gift/Premium merged into
     * this account's shared state by the sender, exactly once per
     * record id, so the recipient chat shows the same card the
     * sender sees instead of nothing.
     */
    private static void applyGiftRecords(int currentAccount, long targetUid, State state) {
        if (state.giftRecords.isEmpty()) {
            ApplicationLoader.applicationContext
                    .getSharedPreferences("huanghun_gift_records_seen", Context.MODE_PRIVATE)
                    .edit().putBoolean(targetUid + ":emojiHealV2", true).commit();
            return;
        }
        try {
            int ownAccount = -1;
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                UserConfig config = UserConfig.getInstance(account);
                if (config.isClientActivated() && config.getClientUserId() == targetUid) {
                    ownAccount = account;
                    break;
                }
            }
            if (ownAccount < 0) return;
            SharedPreferences seen = ApplicationLoader.applicationContext
                    .getSharedPreferences("huanghun_gift_records_seen", Context.MODE_PRIVATE);
            boolean emojiHeal = !seen.getBoolean(targetUid + ":emojiHealV2", false);
            boolean emojiHealOk = true;
            java.util.HashSet<Long> emojiSenders = new java.util.HashSet<>();
            // Catch-up can land many records at once; per-record synchronous
            // commits on the UI thread froze re-entry. Emoji stores batch
            // into one commit, seen marks commit every 20 records and at
            // the end (after the emoji batch flush, preserving order).
            SharedPreferences.Editor seenEditor = seen.edit();
            int seenPending = 0;
            HuanghunCustomEmojiHelper.beginBatch();
            try {
            for (JSONObject r : state.giftRecords) {
                String id = r.optString("id", "");
                long senderId = r.optLong("senderId", 0L);
                boolean isEmoji = HuanghunCustomEmojiHelper.RECORD_TYPE
                        .equals(r.optString("type", ""));
                if (id.isEmpty() || senderId <= 0 || senderId == targetUid
                        || (!emojiHeal || !isEmoji)
                                && seen.getBoolean(targetUid + ":" + id, false)) {
                    continue;
                }
                org.telegram.tgnet.TLRPC.MessageAction action = null;
                String type = r.optString("type", "");
                if ("ton".equals(type)) {
                    org.telegram.tgnet.TLRPC.TL_messageActionGramTransfer a =
                            new org.telegram.tgnet.TLRPC.TL_messageActionGramTransfer();
                    a.amount = r.optLong("amountNanos", 0L);
                    a.peer_address = r.optString("senderAddress", "");
                    a.transaction_id = "";
                    a.comment = r.optString("comment", "");
                    if (a.amount > 0) action = a;
                } else if ("gift".equals(type) || "giftUnique".equals(type)) {
                    // Exact serialized gift first: catalog lookup alone
                    // dropped records when the catalog was unloaded or
                    // the gift sold out, and rebuilt ordinary-looking
                    // cards. Catalog/minimal are only fallbacks for
                    // records sent by older builds.
                    org.telegram.tgnet.tl.TL_stars.StarGift gift =
                            xyz.nextalone.nagram.helper.LocalProfileGiftHelper
                                    .deserializeGift(r.optString("giftData", ""));
                    if (gift == null) {
                        gift = org.telegram.ui.Stars.StarsController
                                .getInstance(ownAccount)
                                .getStarGift(r.optLong("catalogGiftId", 0L));
                    }
                    if (gift == null && r.optLong("catalogGiftId", 0L) != 0L) {
                        org.telegram.tgnet.tl.TL_stars.TL_starGift g =
                                new org.telegram.tgnet.tl.TL_stars.TL_starGift();
                        g.id = r.optLong("catalogGiftId", 0L);
                        g.title = r.optString("giftTitle", "");
                        g.sticker = org.telegram.ui.Components.AnimatedEmojiDrawable
                                .findDocument(ownAccount, r.optLong("documentId", 0L));
                        gift = g;
                    }
                    if (gift == null) continue;
                    if (gift instanceof org.telegram.tgnet.tl.TL_stars.TL_starGiftUnique
                            || "giftUnique".equals(type)) {
                        org.telegram.tgnet.TLRPC.TL_messageActionStarGiftUnique a =
                                new org.telegram.tgnet.TLRPC.TL_messageActionStarGiftUnique();
                        a.gift = gift;
                        a.transferred = true;
                        a.saved = true;
                        a.name_hidden = r.optBoolean("anonymous", false);
                        String text = r.optString("message", "");
                        if (!text.isEmpty()) {
                            a.message = new org.telegram.tgnet.TLRPC.TL_textWithEntities();
                            a.message.text = text;
                            a.message.entities = new ArrayList<>();
                        }
                        a.from_id = org.telegram.messenger.MessagesController
                                .getInstance(ownAccount).getPeer(senderId);
                        a.peer = org.telegram.messenger.MessagesController
                                .getInstance(ownAccount).getPeer(targetUid);
                        action = a;
                    } else {
                        org.telegram.tgnet.TLRPC.TL_messageActionStarGift a =
                                new org.telegram.tgnet.TLRPC.TL_messageActionStarGift();
                        a.gift = gift;
                        a.name_hidden = r.optBoolean("anonymous", false);
                        if (a.name_hidden) a.flags |= 1;
                        a.flags |= 2;
                        a.message = new org.telegram.tgnet.TLRPC.TL_textWithEntities();
                        a.message.text = r.optString("message", "");
                        a.message.entities = new ArrayList<>();
                        a.can_upgrade = r.optBoolean("canUpgrade", false);
                        if (a.can_upgrade) a.flags |= 1024;
                        a.convert_stars = r.optLong("convertStars", 0L);
                        if (a.convert_stars > 0) a.flags |= 16;
                        a.upgrade_stars = r.optLong("upgradeStars", 0L);
                        if (a.upgrade_stars > 0) a.flags |= 256;
                        action = a;
                    }
                } else if ("premium".equals(type)) {
                    org.telegram.tgnet.TLRPC.TL_messageActionGiftPremium a =
                            new org.telegram.tgnet.TLRPC.TL_messageActionGiftPremium();
                    a.months = r.optInt("months", 0);
                    a.days = r.optInt("days", a.months * 30);
                    a.currency = r.optString("currency", "");
                    a.amount = r.optLong("amount", 0L);
                    String text = r.optString("message", "");
                    if (!text.isEmpty()) {
                        a.message = new org.telegram.tgnet.TLRPC.TL_textWithEntities();
                        a.message.text = text;
                        a.message.entities = new ArrayList<>();
                        a.flags |= 2;
                    }
                    if (a.months > 0 || a.days > 0) action = a;
                }
                if (HuanghunCustomEmojiHelper.RECORD_TYPE.equals(type)) {
                    // Not a chat card: store the frozen entities so the
                    // received message itself renders the Premium emoji
                    // instead of the plain fallback the server recorded.
                    // Only mark seen after a durable store; a failed
                    // store must retry on the next poll.
                    boolean stored = HuanghunCustomEmojiHelper
                            .storeIncomingRecord(targetUid, r);
                    if (stored) {
                        emojiSenders.add(senderId);
                        seenEditor.putBoolean(targetUid + ":" + id, true);
                        seenPending++;
                    } else if (!seen.getBoolean(targetUid + ":" + id, false)) {
                        emojiHealOk = false;
                    } else {
                        // Heal pass: already stored in v44, but the
                        // open chat never refreshed; refresh it now.
                        emojiSenders.add(senderId);
                    }
                    continue;
                }
                if (action == null) continue;
                ensureSenderUserKnown(ownAccount, senderId, r);
                org.telegram.messenger.MessageObject inserted =
                        org.telegram.messenger.SendMessagesHelper.getInstance(ownAccount)
                                .createIncomingLocalServiceMessage(
                                        senderId, action, r.optInt("date", 0));
                if (inserted != null) {
                    // Seen marks commit in batches below (and at the end):
                    // the inserted chat record is already stored, so its
                    // seen mark must survive process death or the record
                    // is inserted twice. Batching bounds that window to
                    // at most 20 records during a large catch-up.
                    seenEditor.putBoolean(targetUid + ":" + id, true);
                    seenPending++;
                }
                if (seenPending >= 20) {
                    HuanghunCustomEmojiHelper.endBatch();
                    seenEditor.commit();
                    seenEditor = seen.edit();
                    seenPending = 0;
                    HuanghunCustomEmojiHelper.beginBatch();
                }
            }
            } finally {
                HuanghunCustomEmojiHelper.endBatch();
            }
            if (emojiHeal && emojiHealOk) {
                seenEditor.putBoolean(targetUid + ":emojiHealV2", true);
            }
            seenEditor.commit();
            // The Telegram message almost always renders before its
            // custom-emoji record lands; tell the open chat to rebuild
            // the affected rows instead of waiting for re-entry.
            for (long senderId : emojiSenders) {
                NotificationCenter.getInstance(ownAccount)
                        .postNotificationName(NotificationCenter.updateInterfaces,
                                org.telegram.messenger.MessagesController.UPDATE_MASK_MESSAGE_TEXT,
                                senderId);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /**
     * No-history case: recipient never chatted with the sender, so the
     * sender may be unknown locally and a dialog row would render
     * blank/filtered. Seed a minimal display user from the record so
     * the conversation entry appears and opens; a real user object
     * from Telegram replaces it whenever one arrives.
     */
    private static void ensureSenderUserKnown(int ownAccount, long senderId, JSONObject r) {
        try {
            org.telegram.messenger.MessagesController mc =
                    org.telegram.messenger.MessagesController.getInstance(ownAccount);
            if (mc.getUser(senderId) != null) return;
            org.telegram.tgnet.TLRPC.TL_user user =
                    new org.telegram.tgnet.TLRPC.TL_user();
            user.id = senderId;
            String name = r.optString("senderName", "").trim();
            user.first_name = name.isEmpty() ? ("ID " + senderId) : name;
            user.last_name = "";
            user.flags |= 2 | 4;
            String username = r.optString("senderUsername", "").trim();
            if (!username.isEmpty()) {
                user.username = username;
                user.flags |= 8;
            }
            ArrayList<org.telegram.tgnet.TLRPC.User> users = new ArrayList<>();
            users.add(user);
            mc.putUsers(users, false);
            org.telegram.messenger.MessagesStorage.getInstance(ownAccount)
                    .putUsersAndChats(users, null, false, true);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /**
     * Chat-list entry point: pull every logged-in account's own shared
     * state so gift records from someone with no prior chat still
     * create a conversation entry, without opening any chat first.
     */
    public static void fetchOwnStates(int currentAccount) {
        CloudSettingsHelper.retryGiftRecordOutbox();
        try {
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                UserConfig config = UserConfig.getInstance(account);
                if (config.isClientActivated() && config.getClientUserId() > 0) {
                    fetchIfStale(account, config.getClientUserId());
                }
            }
            long ownUid = UserConfig.getInstance(currentAccount).getClientUserId();
            if (ownUid > 0) {
                // 15s poll while the chat list is up: a record sent
                // now appears as a new conversation without re-entry.
                watch(currentAccount, ownUid);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Force-refresh now (profile/chat open, gift just sent/received). */
    public static void fetchNow(int currentAccount, long targetUid) {
        synchronized (HuanghunPublicStateHelper.class) {
            LAST_FETCH_MS.remove(targetUid);
            RETRY_AFTER_MS.remove(targetUid);
            LAST_LOCAL_REFRESH_MS.remove(targetUid);
        }
        fetchInternal(currentAccount, targetUid, true);
    }

    /** Polling fallback while a profile/chat is being viewed. */
    public static synchronized void watch(int currentAccount, long targetUid) {
        if (targetUid <= 0) return;
        watchedAccount = currentAccount;
        watchedUid = targetUid;
        POLL_HANDLER.removeCallbacks(POLL_RUNNABLE);
        POLL_HANDLER.postDelayed(POLL_RUNNABLE, POLL_MS);
    }

    /** Mirrors one logged-in account's local display state into the cache. */
    public static void refreshLocalAccount(int account) {
        try {
            UserConfig config = UserConfig.getInstance(account);
            if (!config.isClientActivated() || config.getClientUserId() <= 0) {
                return;
            }
            long uid = config.getClientUserId();
            JSONObject json = CloudSettingsHelper.buildPublicState(account);
            if (json == null) {
                return;
            }
            State state = parse(json);
            if (state == null) {
                return;
            }
            State cached = getCached(uid);
            if (cached != null) {
                // Union: sender-merged gifts live only in published cache
                // until fetched; local mirror must not erase them.
                java.util.HashSet<Long> ids = new java.util.HashSet<>();
                for (Gift g : state.gifts) ids.add(g.collectibleId);
                for (Gift g : cached.gifts) {
                    if (!ids.contains(g.collectibleId)) {
                        // Cached card kept for the gift wall only; the
                        // local mounted set decides avatar display, so
                        // an unworn gift is not resurrected around it.
                        if (state.hasMountedGiftIds) {
                            g.localStyle = state.mountedGiftIds.contains(g.collectibleId);
                        }
                        state.gifts.add(g);
                    }
                }
                if (state.businessHours == null) state.businessHours = cached.businessHours;
                if (state.businessLocation == null) state.businessLocation = cached.businessLocation;
                if (cached.premiumActive && !state.premiumActive) {
                    state.premiumActive = true;
                    state.premiumUntilMs = cached.premiumUntilMs;
                }
            }
            if (cached != null && state.gifts.isEmpty()
                    && state.stars == 0 && state.gram == 0
                    && state.walletBalance == 0
                    && (!cached.gifts.isEmpty() || cached.stars > 0
                    || cached.gram > 0 || cached.walletBalance > 0)) {
                // Empty local mirror must not erase published effects.
                return;
            }
            state.fetchedAtMs = System.currentTimeMillis();
            synchronized (HuanghunPublicStateHelper.class) {
                CACHE.put(uid, state);
            }
            try {
                prefs().edit().putString(Long.toString(uid), json.toString()).apply();
            } catch (Throwable ignored) {
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private static long lastRefreshAllMs;

    /** Refreshes the display cache for every logged-in account. */
    public static void refreshAllLocalAccounts() {
        // Foreground-only caller: rebuilding + reparsing + rewriting
        // every account's mirror on each app switch was a main-thread
        // hitch. Local changes publish immediately through their own
        // paths, so a 30s floor here loses nothing.
        long now = System.currentTimeMillis();
        synchronized (HuanghunPublicStateHelper.class) {
            if (now - lastRefreshAllMs < LOCAL_REFRESH_THROTTLE_MS) {
                return;
            }
            lastRefreshAllMs = now;
        }
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            refreshLocalAccount(account);
        }
    }

    private static State parse(JSONObject json) {
        if (json == null) {
            return null;
        }
        try {
            State state = new State();
            JSONObject premium = json.optJSONObject("premium");
            if (premium != null) {
                state.premiumActive = premium.optBoolean("active", false);
                state.premiumUntilMs = premium.isNull("until") ? 0L : premium.optLong("until", 0L);
            }
            JSONArray gifts = json.optJSONArray("gifts");
            if (gifts != null) {
                for (int i = 0; i < gifts.length() && i < 100; i++) {
                    JSONObject item = gifts.optJSONObject(i);
                    if (item == null) {
                        continue;
                    }
                    Gift gift = new Gift();
                    gift.collectibleId = item.optLong("collectibleId");
                    gift.documentId = item.optLong("documentId");
                    gift.title = item.optString("title", "");
                    gift.slug = item.optString("slug", "");
                    gift.patternDocumentId = item.optLong("patternDocumentId");
                    // Colors travel as unsigned 32-bit values because the
                    // server rejects negative gift numbers.
                    gift.centerColor = (int) item.optLong("centerColor");
                    gift.edgeColor = (int) item.optLong("edgeColor");
                    gift.patternColor = (int) item.optLong("patternColor");
                    gift.textColor = (int) item.optLong("textColor");
                    gift.localStyle = item.optBoolean("localStyle", true);
                    gift.senderName = item.optString("senderName", "");
                    gift.catalogGiftId = item.optLong("catalogGiftId");
                    gift.giftNum = item.optInt("giftNum");
                    gift.modelName = item.optString("modelName", "");
                    gift.patternName = item.optString("patternName", "");
                    gift.backdropName = item.optString("backdropName", "");
                    gift.valueAmount = item.optLong("valueAmount");
                    gift.valueCurrency = item.optString("valueCurrency", "");
                    gift.valueUsdAmount = item.optLong("valueUsdAmount");
                    gift.availabilityIssued = item.optInt("availabilityIssued");
                    gift.availabilityTotal = item.optInt("availabilityTotal");
                    gift.originalSenderId = item.optLong("originalSenderId");
                    gift.originalRecipientId = item.optLong("originalRecipientId");
                    gift.originalDate = item.optInt("originalDate");
                    gift.originalMessage = item.optString("originalMessage", "");
                    gift.patternDocumentData = item.optString("patternDocumentData", "");
                    gift.giftData = item.optString("giftData", "");
                    if (gift.collectibleId != 0L) {
                        state.gifts.add(gift);
                    }
                }
            }
            JSONArray mounted = json.optJSONArray("mountedGiftIds");
            if (mounted != null) {
                state.hasMountedGiftIds = true;
                for (int i = 0; i < mounted.length(); i++) {
                    long id = mounted.optLong(i, 0L);
                    if (id != 0L && !state.mountedGiftIds.contains(id)) {
                        state.mountedGiftIds.add(id);
                    }
                }
            }
            state.mountedUpdatedAt = Math.max(0L, json.optLong("mountedUpdatedAt", 0L));
            JSONObject emoji = json.optJSONObject("emojiStatus");
            if (emoji != null) {
                state.emojiDocumentId = Math.max(0L, emoji.optLong("documentId", 0L));
                state.emojiUntilSec = Math.max(0L, emoji.optLong("until", 0L));
            }
            JSONObject business = json.optJSONObject("business");
            state.businessHours = HuanghunBusinessHelper.hoursFromJson(business);
            state.businessLocation = HuanghunBusinessHelper.locationFromJson(business);
            state.stars = Math.max(0L, json.optLong("stars", 0L));
            state.gram = Math.max(0L, json.optLong("gram", 0L));
            state.walletBalance = Math.max(0.0, json.optDouble("walletBalance", 0.0));
            JSONArray records = json.optJSONArray("giftRecords");
            if (records != null) {
                for (int i = 0; i < records.length(); i++) {
                    JSONObject r = records.optJSONObject(i);
                    if (r != null) state.giftRecords.add(r);
                }
            }
            JSONArray transfers = json.optJSONArray("walletTransfers");
            if (transfers != null) {
                for (int i = 0; i < transfers.length(); i++) {
                    JSONObject t = transfers.optJSONObject(i);
                    if (t != null) state.walletTransfers.add(t);
                }
            }
            return state;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }
}
