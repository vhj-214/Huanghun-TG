package tw.nekomimi.nekogram.helpers;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReferenceArray;

import tw.nekomimi.nekogram.NekoConfig;

/**
 * Huanghun blocking zone, unified engine.
 *
 * <p>All state is local to this device and isolated per logged-in account UID
 * (preferences file {@code huanghun_block_<uid>}). Hiding never deletes server
 * history; only the explicit DELETE disposition deletes the single hit message
 * for this account, and only the explicit BLOCK disposition calls the official
 * block API. Removing a user/dialog from the lists restores visibility.</p>
 *
 * <p>Group-level hiding is deliberately conservative: a single spammer in
 * somebody else's group only gets that person hidden, never the group. A whole
 * group/channel is auto-hidden only when the group itself looks like a
 * category group (title/username hit, or about text with several category
 * words, optionally corroborated by many hits from several distinct members).</p>
 */
public final class HuanghunBlockHelper {

    public static final int DISPOSITION_HIDE = 0;   // hide this message only
    public static final int DISPOSITION_BOX = 1;    // hide + record in box + local blacklist (default)
    public static final int DISPOSITION_DELETE = 2; // hide + record + delete hit message for me
    public static final int DISPOSITION_BLOCK = 3;  // hide + record + official block


    private static final int MAX_RECORDS = 500;
    private static final int GROUP_MESSAGE_HIT_THRESHOLD = 5;
    private static final int GROUP_DISTINCT_SENDER_THRESHOLD = 3;

    public static final class Category {
        public final String id;
        public final String name;
        public final String defaultWords;

        Category(String id, String name, String defaultWords) {
            this.id = id;
            this.name = name;
            this.defaultWords = defaultWords;
        }
    }

    public static final List<Category> CATEGORIES = new ArrayList<>();
    static {
        // Short, high-precision spam phrases (2-4 chars where possible):
        // long phrases rarely appear verbatim, so only part of them ever
        // triggered. Generic everyday words (USDT/手机/赚钱/客服/退款...)
        // are deliberately excluded: one hit hides the message and, with
        // the default disposition, locally blacklists the sender.
        CATEGORIES.add(new Category("gambling", "赌博",
                "博彩网站\n线上赌场\n海外bc\n百家乐\n六合彩\n时时彩\n赌球\n棋牌游戏\n真人荷官\n上分下分\n包赔\n稳赚不赔\n"
                + "网络赌博\n赌博平台\n博彩平台\n赌场开户\n下注返水\n投注返利\n彩票投注\n足球投注\n电竞投注\n老虎机\n"
                + "捕鱼赚钱\n龙虎斗\n牛牛棋牌\n现金局\n麻将棋牌\n开奖预测\n杀庄\n跟单下注\n代理招募博彩\n"
                + "bc平台\nbc网站\n菠菜平台\n菠菜网站\n赌资\n庄家跑路\n充值送彩金\n首充送彩金\n"
                + "博彩\n网赌\n返水\n彩金\n免压\n两部手机\n上下分\n洗码\n打码量\n幸运飞艇\n分分彩\n秒秒彩\n"
                + "骰宝\n真人视讯\n特码\n包赢\n稳赢\n外围盘\n私庄"));
        CATEGORIES.add(new Category("porn", "色情",
                "色情服务\n私密直播\n福利姬\n成人视频\n约炮\n一夜情\n"
                + "裸聊\n色情直播\n成人直播\n私密相册\n付费裸照\n同城上门\n外围女\n楼凤\n莞式服务\n援交\n"
                + "成人用品\n催情药\n迷药出售\n网红流出\n会员看片\n破解版看片\n"
                + "色情视频\n成人网站\n黄色网站\n免费看片\n在线看片\n看片神器\n色图\n涩图\n黄图\n无码\n"
                + "不雅视频\n私密视频\n自拍流出\n偷拍视频\n兼职外围\n模特上门\n少妇上门"));
        CATEGORIES.add(new Category("fraud", "诈骗",
                "账户异常\n刷流水\n解冻账户\n保证金退还\n客服退款\n冒充客服\n中奖通知\n免费领取\n点击链接验证\n"
                + "账号冻结\n资金冻结\n缴纳保证金\n先交保证金\n垫付资金\n刷单垫付\n理赔链接\n快递理赔\n"
                + "退改签理赔\n征信修复\n注销校园贷\n注销网贷\n安全账户\n"
                + "公检法办案\n洗钱调查\n屏幕共享\n会议共享\n验证码发我\n"
                + "卡号验证码\n刷脸退款\n扫码领取补贴\n点击链接领取\n免费领手机\n中奖交税\n"
                + "代办退费\n培训退费\n冒充领导\n冒充老板\n换汇被骗\n私下换汇\n低价换汇\n跑分赚钱\n"
                + "租售银行卡\n收购银行卡\n收购电话卡\n实名出租\n接码平台\n"
                + "跑分\n四件套出售\n八件套出售\n卡商\n代收代付\n流水包装\n征信包装\n解冻金\n涉案账户\n"
                + "资金清查\n保密办案\n医保停用\n社保停用\n银行卡冻结\n资金解冻\n共享屏幕\n发我验证码"));
        CATEGORIES.add(new Category("ads", "引流广告",
                "加Q\nQQ群\n飞机群\nTG群\n联系客服\n流量变现\n代办签证\n"
                + "发票代开\n兼职招聘\n高薪诚聘\n加我微信\n微信同号\n私聊加微\n扫码进群\n进群领取\n"
                + "买流量\n刷粉丝\n刷播放量\n刷评论\n代刷业务\n"
                + "游戏代练\n账号买卖\n出售账号\n收售账号\n代办执照\n代开发票\n"
                + "学历代办\n论文代写\n"
                + "引流\n加V\n加微\n客源出售\n精准客源\n涨粉\n刷粉\n买粉\n买赞\n刷赞\n办证\n刻章\n假证\n"
                + "代充\n群发\n短信群发\n广告代发\n卖号\n收号\n租号\n代考\n替考\n快速拿证"));
        CATEGORIES.add(new Category("loan", "贷款",
                "贷款代办\n无抵押贷款\n低息贷款\n快速放款\n套现\n信用卡代还\n"
                + "网贷口子\n贷款口子\n强制下款\n无视征信\n"
                + "先交手续费贷款\n解冻费贷款\n"
                + "下款\n秒批\n养卡\n代还\n垫还\n黑户\n白户\n征信洗白\n逾期修复\n不看征信\n不查征信\n"
                + "快速下款\n当天放款\n免息贷款\n贷款中介\n无视黑白"));
        CATEGORIES.add(new Category("brush", "刷单",
                "点赞赚钱\n做任务赚钱\n垫付返利\n日赚\n"
                + "关注赚钱\n做单返佣\n垫付做单\n"
                + "试玩赚钱\n挂机赚钱\n"
                + "刷单\n返佣\n做单\n连单\n卡单\n补单\n刷好评\n刷销量\n刷信誉\n点赞任务\n关注任务\n"
                + "试玩任务\n任务返利\n首单返利\n宝妈兼职\n手机兼职\n在家兼职\n居家兼职\n躺赚"));
        CATEGORIES.add(new Category("crypto", "加密货币杀猪盘",
                "币圈投资\n杀猪盘\n带单盈利\n合约带单\n稳赚\n"
                + "内部渠道投资\n保本高收益\n"
                + "承兑\n跑分U\n"
                + "带单\n喊单\n荐币\n出U\n收U\n买U\n卖U\nU商\n洗U\n冻卡\n云挖矿\n搬砖套利\n"
                + "质押返利\n挖矿返利\n保本保息\n静态收益\n团队返利\n直推奖励\n注册送币"));
    }

    /**
     * Preset search bots seeded into the whitelist: their result pages are
     * full of other people's spam links/keywords, so keyword rules kept
     * hiding their replies and they looked unresponsive. Usernames are
     * resolved to IDs at runtime (never hardcode unverified IDs); the one
     * numeric seed is the SOSO bot from the user's own screenshot.
     * Seeding is tombstoned per username: removing a preset bot from the
     * whitelist sticks and it is not re-seeded.
     */
    public static final String[] PRESET_SEARCH_BOT_USERNAMES = {
            "soso", "kuai", "smss", "antseekbot", "haisou", "cjyq", "shsou",
            "zwsy", "nisou", "syjq", "jpsy", "cjsy", "supersuo"
    };
    /** Display names parallel to {@link #PRESET_SEARCH_BOT_USERNAMES}. */
    public static final String[] PRESET_SEARCH_BOT_NAMES = {
            "SOSO搜搜", "快搜", "神马", "蚂蚁", "海搜", "超级引擎", "瞬搜",
            "中文索引", "你搜", "索引机器", "精品索引", "超级索引", "超级搜索"
    };
    private static final long PRESET_SOSO_ID = 7387311095L;
    private static final int KEYWORD_PRESET_VERSION = 2;
    /** Generic words removed from defaults in v2; purged from stored lists once. */
    private static final String[] REMOVED_GENERIC_WORDS = {
            "USDT", "数字货币", "投资理财", "量化交易", "内部消息", "专业导师",
            "高收益", "年化收益百分之", "安全验证", "上门服务", "原声视频"
    };

    public static final class Hit {
        public String categoryId = "";
        public String categoryName = "";
        public String keyword = "";
        public int disposition = DISPOSITION_BOX;
    }

    public static final class Record {
        public String key = "";
        public long senderId;
        public String senderName = "";
        public long dialogId;
        public String dialogName = "";
        public String dialogKind = "";
        public long joinedAt;      // seconds, 0 = unknown
        public long firstHitAt;    // millis
        public long blockedAt;     // millis, when person/dialog entered blacklist/hidden list
        public long lastHitAt;     // millis
        public int hitCount;
        public String categoryName = "";
        public String keyword = "";
        public String text = "";
        public int disposition = DISPOSITION_BOX;
        public int messageId;
        public long messageDate;   // seconds
        transient boolean joinedAtChecked; // negative-cache for participant scan
    }

    private static final class CategoryState {
        // Default checked categories: gambling + fraud only (news settings
        // and the blocking zone share this); the rest are opt-in.
        boolean enabled;
        int disposition = -1; // -1 = follow global
        String words = null;  // null = built-in default
    }

    private static final class ListsSnapshot {
        static final ListsSnapshot EMPTY = new ListsSnapshot(
                Collections.emptySet(), Collections.emptySet(),
                Collections.emptySet(), Collections.emptySet());
        final Set<Long> blacklist, whitelist, hiddenDialogs, dialogWhitelist;
        ListsSnapshot(Set<Long> b, Set<Long> w, Set<Long> h, Set<Long> d) {
            blacklist = b; whitelist = w; hiddenDialogs = h; dialogWhitelist = d;
        }
    }

    private static final class State {
        // Read on hot paths without synchronized(state); written under it.
        volatile boolean masterEnabled = true;
        int disposition = DISPOSITION_BOX;
        String excludeWords = "";
        boolean whitelistContacts = true;
        final LinkedHashSet<Long> blacklist = new LinkedHashSet<>();
        final LinkedHashSet<Long> whitelist = new LinkedHashSet<>();
        final LinkedHashSet<Long> hiddenDialogs = new LinkedHashSet<>();
        final LinkedHashSet<Long> dialogWhitelist = new LinkedHashSet<>();
        final Map<String, CategoryState> categories = new HashMap<>();
        final ArrayList<Record> records = new ArrayList<>();
        final Map<String, Record> recordIndex = new HashMap<>();
        // Lock-free immutable snapshots of the four lists, republished on
        // every list change. Hot read paths (sortDialogs over thousands of
        // dialogs, per-cell bind, per-message verdict) used to take
        // synchronized(state) per call and queue behind incoming-hit
        // processing; they now read these volatile sets directly.
        volatile ListsSnapshot listsSnap = ListsSnapshot.EMPTY;
        String key = "";
        long saveGeneration;
        long persistedGeneration;
        // dialogId -> [hiddenUnreadCount, maxHiddenMessageId]
        final Map<Long, AtomicLongArray> unreadOffsets = new ConcurrentHashMap<>();
        volatile long version = 1;
        // Finer-grained epochs so one incoming hit does not invalidate every
        // cached verdict/score: settingsVersion changes only on user-driven
        // saves, listVersion only when a black/white/hidden list actually
        // changes, and dialogRecordRevisions only for the dialog whose
        // records changed.
        volatile long settingsVersion = 1;
        volatile long listVersion = 1;
        final Map<Long, Long> dialogRecordRevisions = new ConcurrentHashMap<>();
        // Compiled word lists, keyed by source-string identity: a category's
        // words string object is only replaced when the user edits it, so an
        // identity hit means the compiled form is still exact. Parsing and
        // normalizing ~45 words per category per message/dialog was the v14
        // hot path; this makes it a one-time cost per edit.
        final CompiledWords[] categoryWordsCache = new CompiledWords[CATEGORIES.size()];
        final String[] categoryWordsSource = new String[CATEGORIES.size()];
        CompiledWords excludeWordsCache;
        String excludeWordsSource;
        volatile MatchSnapshot matchSnapshot;
        // Preset search-bot seeding: username -> resolved id (0 = tombstone
        // placeholder before resolution finishes is not stored; only
        // resolved ids are kept, and presence means "already seeded", so a
        // user removal from the whitelist is not undone).
        final Map<String, Long> seededPresets = new HashMap<>();
        int keywordPresetVersion;
        volatile boolean presetSeedingStarted;
    }

    /** Pre-parsed word list with lowercase/normalized forms computed once. */
    private static final class CompiledWords {
        final String[] words;
        final String[] lower;
        final String[] normalized;

        CompiledWords(List<String> source) {
            words = source.toArray(new String[0]);
            lower = new String[words.length];
            normalized = new String[words.length];
            for (int i = 0; i < words.length; i++) {
                lower[i] = words[i].toLowerCase(Locale.ROOT);
                normalized[i] = normalizeForMatch(words[i]);
            }
        }
    }

    /** Immutable view of everything keyword matching needs, rebuilt per settings version. */
    private static final class MatchSnapshot {
        final long version;
        final boolean whitelistContacts;
        final int disposition;
        final CompiledWords excludeWords;
        final int[] categoryIndexes;      // enabled categories only
        final CompiledWords[] categoryWords;
        final int[] categoryDispositions;

        MatchSnapshot(long version, boolean whitelistContacts, int disposition,
                      CompiledWords excludeWords, int[] categoryIndexes,
                      CompiledWords[] categoryWords, int[] categoryDispositions) {
            this.version = version;
            this.whitelistContacts = whitelistContacts;
            this.disposition = disposition;
            this.excludeWords = excludeWords;
            this.categoryIndexes = categoryIndexes;
            this.categoryWords = categoryWords;
            this.categoryDispositions = categoryDispositions;
        }
    }

    private static final Map<String, State> STATES = new ConcurrentHashMap<>();
    // Verdict/score caches are keyed by a mixed long that includes the state
    // version, so a settings/record save invalidates by key change alone;
    // entries are trimmed by size instead of cleared wholesale (a clear on
    // every incoming hit forced a full re-evaluation storm in sortDialogs).
    // Keyword-hit cache only: list membership (black/white/hidden) is an
    // O(1) snapshot lookup done live on every verdict, so a new blacklist
    // entry no longer invalidates every cached keyword result. Previously
    // the verdict key mixed listVersion + per-dialog recordRevision, and
    // each incoming hit bumped one of them, so during a spam storm the
    // cache was permanently cold and every bind/sort/search re-ran the
    // full keyword scan on the UI thread.
    private static final Map<Long, Hit> HIT_CACHE = new ConcurrentHashMap<>();
    private static final Hit NO_HIT = new Hit();
    private static final Map<Long, DialogScore> DIALOG_SCORE_CACHE = new ConcurrentHashMap<>();
    // dialogId-key -> [score, expiryMs, settingsVersion, recordRevision]:
    // dialogCategoryScore otherwise does getChat+getChatFull+3 hashCodes
    // on every verdict/bind even on cache hit.
    private static final Map<Long, long[]> DIALOG_SCORE_TTL = new ConcurrentHashMap<>();

    // Incoming-hit batching. processIncoming runs on the notifications
    // queue (via NotificationsController.processNewMessages), and during login sync a
    // difference batch can contain many hits at once. Saving the whole
    // state JSON and firing notifyChanged (dialogsNeedReload + a full
    // sortDialogs over every dialog) once per hit made the cost
    // hits x dialogs on the UI thread, which is what froze accounts with
    // many dialogs while blocking was running. Within one incoming batch
    // the save is deferred and flushed once at the end, and the UI
    // notification is coalesced/throttled (see scheduleNotifyChanged).
    private static final Object BATCH_LOCK = new Object();
    // Lock-free batch depth: listContains() runs on every block verdict
    // (sortDialogs x N, every row bind, search/news per message) and the
    // old synchronized HashMap lookup made each miss pay a lock + boxing.
    private static final java.util.concurrent.atomic.AtomicIntegerArray BATCH_DEPTHS =
            new java.util.concurrent.atomic.AtomicIntegerArray(128);
    // account -> accumulated listsChanged flag for the deferred save
    private static final Map<Integer, Integer> PENDING_SAVES = new HashMap<>();
    private static final Map<Integer, State> PENDING_SAVE_STATES = new HashMap<>();
    // account -> scheduled coalesced notifyChanged runnable
    private static final Map<Integer, Runnable> PENDING_NOTIFIES = new HashMap<>();
    private static final Map<Integer, Long> PENDING_NOTIFY_DEADLINES = new HashMap<>();
    private static final long NOTIFY_COALESCE_MS = 1500L;
    // Unread-offset-only changes (already-blacklisted sender spamming a
    // visible group) only move a badge number; a full sort + reload +
    // chat rebind every 1.5s for that was a steady jank source.
    private static final long NOTIFY_OFFSET_COALESCE_MS = 5000L;
    private static final long SAVE_DEBOUNCE_MS = 2000L;
    private static final Map<String, Runnable> PENDING_SAVES_RUNNABLE = new HashMap<>();

    private static long mixKey(long seed, long value) {
        long z = seed + value + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static void trimCache(Map<?, ?> cache, int maxSize) {
        if (cache.size() <= maxSize) {
            return;
        }
        // Amortized trim: dropping half the cache in one call deleted
        // ~8000 entries on the UI thread once the verdict cache filled
        // (busy accounts reach the cap quickly), causing a periodic
        // hitch. Removing a small slice per miss keeps the cache near
        // the cap with no single expensive call; ConcurrentHashMap
        // iteration tolerates removal.
        int toRemove = Math.min(cache.size() - maxSize / 2, 256);
        for (Object key : cache.keySet()) {
            if (toRemove-- <= 0) {
                break;
            }
            cache.remove(key);
        }
    }

    private HuanghunBlockHelper() {
    }

    // ------------------------------------------------------------------ state

    private static String accountKey(int account) {
        long uid = 0;
        try {
            uid = UserConfig.getInstance(account).getClientUserId();
        } catch (Throwable ignored) {
        }
        return uid != 0 ? String.valueOf(uid) : ("slot" + account);
    }

    private static SharedPreferences preferences(int account) {
        return preferencesForKey(accountKey(account));
    }

    private static SharedPreferences preferencesForKey(String key) {
        return ApplicationLoader.applicationContext.getSharedPreferences(
                "huanghun_block_" + key, Context.MODE_PRIVATE);
    }

    // Slot -> (uid, state) fast path: state() runs per message verdict and
    // per dialog-cell bind, and the map path allocates the account key
    // string and hashes it on every call. The uid check keeps a slot that
    // switched to a different logged-in user from serving the old state.
    private static final AtomicReferenceArray<State> SLOT_STATES =
            new AtomicReferenceArray<>(UserConfig.MAX_ACCOUNT_COUNT);
    private static final AtomicLongArray SLOT_UIDS =
            new AtomicLongArray(UserConfig.MAX_ACCOUNT_COUNT);

    private static State state(int account) {
        long uid = 0;
        if (account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT) {
            try {
                uid = UserConfig.getInstance(account).getClientUserId();
            } catch (Throwable ignored) {
            }
            if (uid != 0 && SLOT_UIDS.get(account) == uid) {
                State cached = SLOT_STATES.get(account);
                if (cached != null) {
                    return cached;
                }
            }
        }
        String key = accountKey(account);
        State state = STATES.get(key);
        if (state == null) {
            synchronized (HuanghunBlockHelper.class) {
                state = STATES.get(key);
                if (state == null) {
                    state = load(account, key);
                    STATES.put(key, state);
                }
            }
        }
        if (uid != 0) {
            // Publish uid last (cleared first) so a concurrent reader never
            // pairs one user's uid with another user's state during a
            // slot account switch.
            SLOT_UIDS.set(account, 0);
            SLOT_STATES.set(account, state);
            SLOT_UIDS.set(account, uid);
            maybeStartPresetSeeding(account, state);
        }
        return state;
    }

    private static void maybeStartPresetSeeding(int account, State state) {
        if (state.presetSeedingStarted) {
            return;
        }
        synchronized (state) {
            if (state.presetSeedingStarted) {
                return;
            }
            state.presetSeedingStarted = true;
            if (!state.seededPresets.containsKey("soso")) {
                state.blacklist.remove(PRESET_SOSO_ID);
                state.whitelist.add(PRESET_SOSO_ID);
            }
        }
        AndroidUtilities.runOnUIThread(() -> seedPresetSearchBot(account, state, 0));
    }

    private static State load(int account, String key) {
        State state = new State();
        state.key = key;
        try {
            String raw = preferencesForKey(key).getString("state_v1", "");
            if (TextUtils.isEmpty(raw)) {
                publishListSnapshots(state);
                return state;
            }
            JSONObject json = new JSONObject(raw);
            state.masterEnabled = json.optBoolean("masterEnabled", true);
            state.disposition = clampDisposition(json.optInt("disposition", DISPOSITION_BOX));
            // Legacy matchMode/custom keywords in old state are ignored:
            // category rules are the only word rules now.
            state.excludeWords = json.optString("excludeWords", "");
            state.whitelistContacts = json.optBoolean("whitelistContacts", true);
            state.keywordPresetVersion = json.optInt("keywordPresetVersion", 0);
            JSONObject seeded = json.optJSONObject("seededPresets");
            if (seeded != null) {
                JSONArray names = seeded.names();
                if (names != null) {
                    for (int i = 0; i < names.length(); i++) {
                        String name = names.optString(i);
                        long id = seeded.optLong(name);
                        if (!TextUtils.isEmpty(name) && id != 0) {
                            state.seededPresets.put(name, id);
                        }
                    }
                }
            }
            readLongSet(json.optJSONArray("blacklist"), state.blacklist);
            readLongSet(json.optJSONArray("whitelist"), state.whitelist);
            readLongSet(json.optJSONArray("hiddenDialogs"), state.hiddenDialogs);
            readLongSet(json.optJSONArray("dialogWhitelist"), state.dialogWhitelist);
            JSONObject categories = json.optJSONObject("categories");
            if (categories != null) {
                for (Category category : CATEGORIES) {
                    JSONObject item = categories.optJSONObject(category.id);
                    if (item == null) {
                        continue;
                    }
                    CategoryState categoryState = new CategoryState();
                    categoryState.enabled = item.optBoolean("enabled",
                            "gambling".equals(category.id) || "fraud".equals(category.id));
                    categoryState.disposition = item.optInt("disposition", -1);
                    categoryState.words = item.has("words") && !item.isNull("words")
                            ? item.optString("words", null) : null;
                    state.categories.put(category.id, categoryState);
                }
            }
            if (state.keywordPresetVersion < KEYWORD_PRESET_VERSION) {
                // One-time keyword preset upgrade: stored custom word lists
                // shadow the built-in defaults entirely, so without this
                // merge existing users would never see the shorter/expanded
                // v2 words. New defaults are merged in, removed generic
                // words (USDT etc.) are purged, user-added words are kept.
                for (Category category : CATEGORIES) {
                    CategoryState categoryState = state.categories.get(category.id);
                    if (categoryState == null || categoryState.words == null) {
                        continue;
                    }
                    LinkedHashSet<String> merged = new LinkedHashSet<>();
                    for (String word : categoryState.words.split("\\n")) {
                        String trimmed = word.trim();
                        if (!trimmed.isEmpty()) {
                            merged.add(trimmed);
                        }
                    }
                    for (String removed : REMOVED_GENERIC_WORDS) {
                        merged.remove(removed);
                    }
                    for (String word : category.defaultWords.split("\\n")) {
                        merged.add(word.trim());
                    }
                    categoryState.words = TextUtils.join("\n", merged);
                }
                state.keywordPresetVersion = KEYWORD_PRESET_VERSION;
            }
            JSONArray records = json.optJSONArray("records");
            if (records != null) {
                for (int i = 0; i < records.length(); i++) {
                    JSONObject item = records.optJSONObject(i);
                    if (item == null) {
                        continue;
                    }
                    Record record = new Record();
                    record.key = item.optString("key", "");
                    record.senderId = item.optLong("senderId");
                    record.senderName = item.optString("senderName", "");
                    record.dialogId = item.optLong("dialogId");
                    record.dialogName = item.optString("dialogName", "");
                    record.dialogKind = item.optString("dialogKind", "");
                    record.joinedAt = item.optLong("joinedAt");
                    record.firstHitAt = item.optLong("firstHitAt");
                    record.blockedAt = item.optLong("blockedAt");
                    record.lastHitAt = item.optLong("lastHitAt");
                    record.hitCount = item.optInt("hitCount", 1);
                    record.categoryName = item.optString("categoryName", "");
                    record.keyword = item.optString("keyword", "");
                    record.text = item.optString("text", "");
                    record.disposition = clampDisposition(item.optInt("disposition", DISPOSITION_BOX));
                    record.messageId = item.optInt("messageId");
                    record.messageDate = item.optLong("messageDate");
                    Record dup = record.key.isEmpty() ? null : state.recordIndex.get(record.key);
                    if (dup == null) {
                        state.records.add(record);
                        if (!record.key.isEmpty()) {
                            state.recordIndex.put(record.key, record);
                        }
                    } else if (record.lastHitAt >= dup.lastHitAt) {
                        state.records.remove(dup);
                        state.records.add(record);
                        state.recordIndex.put(record.key, record);
                    }
                }
            }
            // Records are kept chronological (append + trim head drops
            // the oldest); older saves stored newest-first.
            Collections.sort(state.records,
                    Comparator.comparingLong((Record r) -> r.lastHitAt));
            while (state.records.size() > MAX_RECORDS) {
                Record dropped = state.records.remove(0);
                state.recordIndex.remove(dropped.key, dropped);
            }
            JSONObject offsets = json.optJSONObject("unreadOffsets");
            if (offsets != null) {
                JSONArray names = offsets.names();
                if (names != null) {
                    for (int i = 0; i < names.length(); i++) {
                        String name = names.optString(i);
                        JSONArray pair = offsets.optJSONArray(name);
                        if (pair != null && pair.length() >= 2) {
                            try {
                                state.unreadOffsets.put(Long.parseLong(name),
                                        new AtomicLongArray(new long[]{pair.optLong(0), pair.optLong(1)}));
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    }
                }
            }
        } catch (Throwable error) {
            FileLog.e(error);
        }
        publishListSnapshots(state);
        return state;
    }

    /** Caller holds synchronized(state) or the state is not yet shared. */
    private static final int LIST_BLACKLIST = 1, LIST_WHITELIST = 2,
            LIST_HIDDEN = 4, LIST_DIALOG_WHITELIST = 8, LIST_ALL = 15;

    private static void publishListSnapshots(State state) {
        publishListSnapshots(state, LIST_ALL);
    }

    /** Single volatile publish; unchanged sets are reused, not recopied. */
    private static void publishListSnapshots(State state, int mask) {
        ListsSnapshot old = state.listsSnap;
        state.listsSnap = new ListsSnapshot(
                (mask & LIST_BLACKLIST) != 0 ? copySet(state.blacklist) : old.blacklist,
                (mask & LIST_WHITELIST) != 0 ? copySet(state.whitelist) : old.whitelist,
                (mask & LIST_HIDDEN) != 0 ? copySet(state.hiddenDialogs) : old.hiddenDialogs,
                (mask & LIST_DIALOG_WHITELIST) != 0 ? copySet(state.dialogWhitelist) : old.dialogWhitelist);
    }

    private static Set<Long> copySet(Set<Long> set) {
        return set.isEmpty() ? Collections.emptySet()
                : Collections.unmodifiableSet(new HashSet<>(set));
    }

    private static boolean inIncomingBatch(int account) {
        return account >= 0 && account < BATCH_DEPTHS.length()
                && BATCH_DEPTHS.get(account) > 0;
    }

    /**
     * Snapshot contains, plus live-set fallback during an incoming batch:
     * list additions inside a batch are only published at batch end (to
     * avoid copying a large blacklist per new spammer), but later messages
     * in the same batch must already see the new blacklist/hidden dialog.
     */
    private static boolean listContains(int account, State state, Set<Long> snap,
                                        Set<Long> live, long id) {
        if (snap.contains(id)) {
            return true;
        }
        if (inIncomingBatch(account)) {
            synchronized (state) {
                return live.contains(id);
            }
        }
        return false;
    }

    private static void readLongSet(JSONArray array, Set<Long> out) {
        if (array == null) {
            return;
        }
        for (int i = 0; i < array.length(); i++) {
            long value = array.optLong(i);
            if (value != 0) {
                out.add(value);
            }
        }
    }

    private static JSONArray writeLongSet(Set<Long> values) {
        JSONArray array = new JSONArray();
        for (Long value : values) {
            array.put(value.longValue());
        }
        return array;
    }

    private static void save(int account, State state) {
        // Epoch bumps alone invalidate verdict/score cache keys; do not
        // clear the caches here (see HIT_CACHE declaration). This is
        // the user-driven save path, so invalidate conservatively.
        state.version++;
        state.settingsVersion++;
        state.listVersion++;
        publishListSnapshots(state);
        // Serialize off the caller's (usually UI) thread and outside
        // synchronized(state): ~8500 JSONObject puts per settings tap
        // froze the settings page and blocked every verdict behind it.
        StateSnapshot snap = snapshotState(state);
        Utilities.globalQueue.postRunnable(() -> saveSnapshotJson(state, snap));
    }

    /** Deep-enough copy of everything saveStateJson serializes. */
    private static final class StateSnapshot {
        boolean masterEnabled;
        int disposition;
        String excludeWords;
        boolean whitelistContacts;
        Set<Long> blacklist, whitelist, hiddenDialogs, dialogWhitelist;
        Map<String, CategoryState> categories;
        ArrayList<Record> records;
        Map<Long, long[]> unreadOffsets;
        Map<String, Long> seededPresets;
        int keywordPresetVersion;
        long generation;
    }

    /** Caller must hold synchronized(state). Copying is far cheaper than JSON. */
    private static StateSnapshot snapshotState(State state) {
        StateSnapshot snap = new StateSnapshot();
        snap.generation = ++state.saveGeneration;
        snap.masterEnabled = state.masterEnabled;
        snap.disposition = state.disposition;
        snap.excludeWords = state.excludeWords;
        snap.whitelistContacts = state.whitelistContacts;
        snap.seededPresets = new HashMap<>(state.seededPresets);
        snap.keywordPresetVersion = state.keywordPresetVersion;
        snap.blacklist = new LinkedHashSet<>(state.blacklist);
        snap.whitelist = new LinkedHashSet<>(state.whitelist);
        snap.hiddenDialogs = new LinkedHashSet<>(state.hiddenDialogs);
        snap.dialogWhitelist = new LinkedHashSet<>(state.dialogWhitelist);
        snap.categories = new HashMap<>();
        for (Map.Entry<String, CategoryState> e : state.categories.entrySet()) {
            if (e.getValue() == null) continue;
            CategoryState copy = new CategoryState();
            copy.enabled = e.getValue().enabled;
            copy.disposition = e.getValue().disposition;
            copy.words = e.getValue().words;
            snap.categories.put(e.getKey(), copy);
        }
        snap.records = new ArrayList<>(state.records.size());
        for (Record r : state.records) {
            Record copy = new Record();
            copy.key = r.key; copy.senderId = r.senderId; copy.senderName = r.senderName;
            copy.dialogId = r.dialogId; copy.dialogName = r.dialogName; copy.dialogKind = r.dialogKind;
            copy.joinedAt = r.joinedAt; copy.firstHitAt = r.firstHitAt; copy.blockedAt = r.blockedAt;
            copy.lastHitAt = r.lastHitAt; copy.hitCount = r.hitCount; copy.categoryName = r.categoryName;
            copy.keyword = r.keyword; copy.text = r.text; copy.disposition = r.disposition;
            copy.messageId = r.messageId; copy.messageDate = r.messageDate;
            snap.records.add(copy);
        }
        snap.unreadOffsets = new HashMap<>();
        for (Map.Entry<Long, AtomicLongArray> e : state.unreadOffsets.entrySet()) {
            snap.unreadOffsets.put(e.getKey(),
                    new long[]{e.getValue().get(0), e.getValue().get(1)});
        }
        return snap;
    }

    private static void saveSnapshotJson(State owner, StateSnapshot state) {
        try {
            JSONObject json = new JSONObject();
            json.put("masterEnabled", state.masterEnabled);
            json.put("disposition", state.disposition);
            json.put("excludeWords", state.excludeWords);
            json.put("whitelistContacts", state.whitelistContacts);
            json.put("keywordPresetVersion", state.keywordPresetVersion);
            JSONObject seeded = new JSONObject();
            for (Map.Entry<String, Long> entry : state.seededPresets.entrySet()) {
                seeded.put(entry.getKey(), entry.getValue().longValue());
            }
            json.put("seededPresets", seeded);
            json.put("blacklist", writeLongSet(state.blacklist));
            json.put("whitelist", writeLongSet(state.whitelist));
            json.put("hiddenDialogs", writeLongSet(state.hiddenDialogs));
            json.put("dialogWhitelist", writeLongSet(state.dialogWhitelist));
            JSONObject categories = new JSONObject();
            for (Map.Entry<String, CategoryState> entry : state.categories.entrySet()) {
                // Never let a null/unknown category key poison the whole
                // state save: JSONObject rejects a null name, which would
                // make every later save fail. Unknown categories are not
                // part of the persisted schema and are dropped here.
                if (findCategory(entry.getKey()) == null || entry.getValue() == null) {
                    continue;
                }
                JSONObject item = new JSONObject();
                item.put("enabled", entry.getValue().enabled);
                item.put("disposition", entry.getValue().disposition);
                if (entry.getValue().words != null) {
                    item.put("words", entry.getValue().words);
                }
                categories.put(entry.getKey(), item);
            }
            json.put("categories", categories);
            JSONArray records = new JSONArray();
            for (Record record : state.records) {
                JSONObject item = new JSONObject();
                item.put("key", record.key);
                item.put("senderId", record.senderId);
                item.put("senderName", record.senderName);
                item.put("dialogId", record.dialogId);
                item.put("dialogName", record.dialogName);
                item.put("dialogKind", record.dialogKind);
                item.put("joinedAt", record.joinedAt);
                item.put("firstHitAt", record.firstHitAt);
                item.put("blockedAt", record.blockedAt);
                item.put("lastHitAt", record.lastHitAt);
                item.put("hitCount", record.hitCount);
                item.put("categoryName", record.categoryName);
                item.put("keyword", record.keyword);
                item.put("text", record.text);
                item.put("disposition", record.disposition);
                item.put("messageId", record.messageId);
                item.put("messageDate", record.messageDate);
                records.put(item);
            }
            json.put("records", records);
            JSONObject offsets = new JSONObject();
            for (Map.Entry<Long, long[]> entry : state.unreadOffsets.entrySet()) {
                JSONArray pair = new JSONArray();
                pair.put(entry.getValue()[0]);
                pair.put(entry.getValue()[1]);
                offsets.put(String.valueOf(entry.getKey()), pair);
            }
            json.put("unreadOffsets", offsets);
            String raw = json.toString();
            synchronized (owner) {
                // A debounced snapshot taken before a newer user save must
                // not overwrite it when it lands late.
                if (state.generation <= owner.persistedGeneration) {
                    return;
                }
                owner.persistedGeneration = state.generation;
                preferencesForKey(owner.key).edit().putString("state_v1", raw).apply();
            }
        } catch (Throwable error) {
            FileLog.e(error);
        }
    }

    private static long recordRevision(State state, long dialogId) {
        Long revision = state.dialogRecordRevisions.get(dialogId);
        return revision == null ? 0 : revision;
    }

    /**
     * Save after an incoming-message hit: only that dialog's record
     * revision moves (bumped by the caller when the record changes, plus
     * listVersion if a list really changed), so the
     * sortDialogs triggered by notifyChanged reuses cached scores/verdicts
     * for every other dialog instead of recomputing all of them per hit.
     * Caller must hold synchronized(state); serialization is shared with
     * save() through the version bump being skipped here.
     */
    private static void saveAfterIncoming(int account, State state, int listsChangedMask) {
        synchronized (BATCH_LOCK) {
            if (inIncomingBatch(account)) {
                // Defer to the end of the incoming batch: one full-state
                // serialization per batch instead of one per hit. The
                // listVersion bump is deferred with it; verdicts computed
                // later in the same batch still read the live black/white
                // lists on a cache miss, and the bump at flush invalidates
                // every pre-batch cache key.
                Integer pending = PENDING_SAVES.get(account);
                PENDING_SAVES.put(account, listsChangedMask | (pending == null ? 0 : pending));
                PENDING_SAVE_STATES.put(account, state);
                return;
            }
        }
        if (listsChangedMask != 0) {
            state.listVersion++;
            publishListSnapshots(state, listsChangedMask);
        }
        scheduleDebouncedSave(state);
    }

    /**
     * Incoming-hit persistence, debounced and off the UI thread. Real-time
     * spam arrives in batches of one, so the old per-batch save serialized
     * the full state (500 records, ~8500 JSONObject puts) on the UI thread
     * under synchronized(state) for nearly every hidden message. Now hits
     * only mark the state dirty; one snapshot is taken under the lock and
     * serialized on globalQueue SAVE_DEBOUNCE_MS after the last hit.
     * In-memory lists/records apply immediately regardless.
     */
    private static void scheduleDebouncedSave(State state) {
        Runnable runnable;
        synchronized (BATCH_LOCK) {
            if (PENDING_SAVES_RUNNABLE.containsKey(state.key)) {
                return;
            }
            runnable = () -> {
                synchronized (BATCH_LOCK) {
                    PENDING_SAVES_RUNNABLE.remove(state.key);
                }
                StateSnapshot snap;
                synchronized (state) {
                    snap = snapshotState(state);
                }
                saveSnapshotJson(state, snap);
            };
            PENDING_SAVES_RUNNABLE.put(state.key, runnable);
        }
        Utilities.globalQueue.postRunnable(runnable, SAVE_DEBOUNCE_MS);
    }

    private static void beginIncomingBatch(int account) {
        if (account >= 0 && account < BATCH_DEPTHS.length()) {
            BATCH_DEPTHS.incrementAndGet(account);
        }
    }

    private static void endIncomingBatch(int account) {
        Integer listsChanged;
        State pendingState;
        synchronized (BATCH_LOCK) {
            int depth = account >= 0 && account < BATCH_DEPTHS.length()
                    ? BATCH_DEPTHS.get(account) : 0;
            if (depth <= 1) {
                if (depth == 1) {
                    BATCH_DEPTHS.set(account, 0);
                }
                listsChanged = PENDING_SAVES.remove(account);
                pendingState = PENDING_SAVE_STATES.remove(account);
            } else {
                BATCH_DEPTHS.decrementAndGet(account);
                return;
            }
        }
        if (listsChanged != null && pendingState != null) {
            synchronized (pendingState) {
                if (listsChanged != 0) {
                    pendingState.listVersion++;
                    publishListSnapshots(pendingState, listsChanged);
                }
            }
            scheduleDebouncedSave(pendingState);
        }
    }

    /**
     * Coalesced UI refresh for incoming hits: at most one notifyChanged
     * (full dialogs reload + sortDialogs) per NOTIFY_COALESCE_MS window,
     * with the final state always delivered within that window after the
     * hit that scheduled it. User-driven changes keep using the immediate
     * {@link #notifyChanged(int)}.
     */
    private static void scheduleNotifyChanged(int account) {
        scheduleNotifyChanged(account, NOTIFY_COALESCE_MS);
    }

    private static void scheduleNotifyChanged(int account, long delayMs) {
        Runnable runnable;
        Runnable superseded = null;
        long deadline = System.currentTimeMillis() + delayMs;
        synchronized (BATCH_LOCK) {
            Long pendingDeadline = PENDING_NOTIFY_DEADLINES.get(account);
            if (pendingDeadline != null && pendingDeadline <= deadline) {
                return;
            }
            superseded = PENDING_NOTIFIES.remove(account);
            runnable = () -> {
                synchronized (BATCH_LOCK) {
                    PENDING_NOTIFIES.remove(account);
                    PENDING_NOTIFY_DEADLINES.remove(account);
                }
                notifyChanged(account);
            };
            PENDING_NOTIFIES.put(account, runnable);
            PENDING_NOTIFY_DEADLINES.put(account, deadline);
        }
        if (superseded != null) {
            AndroidUtilities.cancelRunOnUIThread(superseded);
        }
        AndroidUtilities.runOnUIThread(runnable, delayMs);
    }

    public static void notifyChanged(int account) {
        // sortDialogs and the notification observers (adapter reloads) are
        // UI-thread only; a background caller must not run them inline.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            AndroidUtilities.runOnUIThread(() -> notifyChanged(account));
            return;
        }
        // An immediate refresh supersedes a scheduled coalesced one.
        Runnable pending;
        synchronized (BATCH_LOCK) {
            pending = PENDING_NOTIFIES.remove(account);
            PENDING_NOTIFY_DEADLINES.remove(account);
        }
        if (pending != null) {
            AndroidUtilities.cancelRunOnUIThread(pending);
        }
        try {
            // Sort before notifying: the old order rebuilt the whole list
            // in the old order, then sorted with nobody notified, so every
            // refresh paid two full rebuilds and only took effect a round
            // later.
            try {
                MessagesController.getInstance(account).sortDialogs(null);
            } catch (Throwable error) {
                FileLog.e(error);
            }
            NotificationCenter center = NotificationCenter.getInstance(account);
            center.postNotificationName(NotificationCenter.huanghunMutualGroupMessageBlockChanged);
            center.postNotificationName(NotificationCenter.dialogsNeedReload, true);
            center.postNotificationName(NotificationCenter.needReloadRecentDialogsSearch);
        } catch (Throwable error) {
            FileLog.e(error);
        }
    }

    private static int clampDisposition(int value) {
        return Math.max(0, Math.min(3, value));
    }

    public static String dispositionName(int disposition) {
        switch (disposition) {
            case DISPOSITION_HIDE: return "仅隐藏";
            case DISPOSITION_DELETE: return "删除消息";
            case DISPOSITION_BLOCK: return "拉黑";
            case DISPOSITION_BOX:
            default: return "隐藏进屏蔽箱";
        }
    }

    // ------------------------------------------------------------- settings

    /** Master switch (消息屏蔽), default on; shared by news settings and the blocking zone. */
    public static boolean isMasterEnabled(int account) {
        return state(account).masterEnabled;
    }

    public static void setMasterEnabled(int account, boolean enabled) {
        State state = state(account);
        synchronized (state) {
            state.masterEnabled = enabled;
            save(account, state);
        }
        notifyChanged(account);
    }

    /** Names of the currently enabled categories, for settings row values. */
    public static List<String> enabledCategoryNames(int account) {
        ArrayList<String> names = new ArrayList<>();
        for (Category category : CATEGORIES) {
            if (isCategoryEnabled(account, category.id)) {
                names.add(category.name);
            }
        }
        return names;
    }

    public static int getDisposition(int account) {
        return state(account).disposition;
    }

    public static void setDisposition(int account, int disposition) {
        State state = state(account);
        synchronized (state) {
            state.disposition = clampDisposition(disposition);
            save(account, state);
        }
        notifyChanged(account);
    }

    public static String getExcludeWords(int account) {
        return state(account).excludeWords;
    }

    public static void setExcludeWords(int account, String words) {
        State state = state(account);
        synchronized (state) {
            state.excludeWords = words == null ? "" : words.trim();
            save(account, state);
        }
        notifyChanged(account);
    }

    public static boolean isWhitelistContacts(int account) {
        return state(account).whitelistContacts;
    }

    public static void setWhitelistContacts(int account, boolean enabled) {
        State state = state(account);
        synchronized (state) {
            state.whitelistContacts = enabled;
            save(account, state);
        }
        notifyChanged(account);
    }

    private static CategoryState categoryState(State state, String categoryId) {
        if (findCategory(categoryId) == null) {
            // Unknown/null ids get a transient default only. Inserting
            // them into state.categories would persist a bogus entry,
            // and a null key makes JSONObject.put throw on every save.
            return new CategoryState();
        }
        CategoryState categoryState = state.categories.get(categoryId);
        if (categoryState == null) {
            categoryState = new CategoryState();
            categoryState.enabled = "gambling".equals(categoryId) || "fraud".equals(categoryId);
            state.categories.put(categoryId, categoryState);
        }
        return categoryState;
    }

    public static Category findCategory(String categoryId) {
        for (Category category : CATEGORIES) {
            if (category.id.equals(categoryId)) {
                return category;
            }
        }
        return null;
    }

    public static boolean isCategoryEnabled(int account, String categoryId) {
        State state = state(account);
        synchronized (state) {
            return categoryState(state, categoryId).enabled;
        }
    }

    public static void setCategoryEnabled(int account, String categoryId, boolean enabled) {
        if (findCategory(categoryId) == null) {
            return;
        }
        State state = state(account);
        synchronized (state) {
            categoryState(state, categoryId).enabled = enabled;
            save(account, state);
        }
        notifyChanged(account);
    }

    /** -1 means follow the global disposition. */
    /** 0=recommended (gambling+fraud), 1=strict (all), 2=off. One save. */
    public static void applyCategoryPreset(int account, int preset) {
        State state = state(account);
        synchronized (state) {
            for (Category category : CATEGORIES) {
                categoryState(state, category.id).enabled = preset == 1
                        || (preset == 0 && ("gambling".equals(category.id) || "fraud".equals(category.id)));
            }
            save(account, state);
        }
        notifyChanged(account);
    }

    public static int getCategoryDisposition(int account, String categoryId) {
        State state = state(account);
        synchronized (state) {
            return categoryState(state, categoryId).disposition;
        }
    }

    public static void setCategoryDisposition(int account, String categoryId, int disposition) {
        if (findCategory(categoryId) == null) {
            return;
        }
        State state = state(account);
        synchronized (state) {
            categoryState(state, categoryId).disposition =
                    disposition < 0 ? -1 : clampDisposition(disposition);
            save(account, state);
        }
        notifyChanged(account);
    }

    public static String getCategoryWords(int account, String categoryId) {
        State state = state(account);
        synchronized (state) {
            CategoryState categoryState = categoryState(state, categoryId);
            if (categoryState.words != null) {
                return categoryState.words;
            }
        }
        Category category = findCategory(categoryId);
        return category == null ? "" : category.defaultWords;
    }

    public static void setCategoryWords(int account, String categoryId, String words) {
        if (findCategory(categoryId) == null) {
            return;
        }
        State state = state(account);
        synchronized (state) {
            categoryState(state, categoryId).words = words == null ? "" : words.trim();
            save(account, state);
        }
        notifyChanged(account);
    }

    public static void resetCategoryWords(int account, String categoryId) {
        if (findCategory(categoryId) == null) {
            return;
        }
        State state = state(account);
        synchronized (state) {
            categoryState(state, categoryId).words = null;
            save(account, state);
        }
        notifyChanged(account);
    }

    // ------------------------------------------------------------ lists

    public static Set<Long> getBlacklist(int account) {
        State state = state(account);
        synchronized (state) {
            return new LinkedHashSet<>(state.blacklist);
        }
    }

    public static Set<Long> getWhitelist(int account) {
        State state = state(account);
        synchronized (state) {
            return new LinkedHashSet<>(state.whitelist);
        }
    }

    public static Set<Long> getHiddenDialogs(int account) {
        State state = state(account);
        synchronized (state) {
            return new LinkedHashSet<>(state.hiddenDialogs);
        }
    }

    public static Set<Long> getDialogWhitelist(int account) {
        State state = state(account);
        synchronized (state) {
            return new LinkedHashSet<>(state.dialogWhitelist);
        }
    }

    public static void addToBlacklist(int account, long userId) {
        if (userId <= 0) {
            return;
        }
        State state = state(account);
        synchronized (state) {
            state.whitelist.remove(userId);
            state.blacklist.add(userId);
            save(account, state);
        }
        notifyChanged(account);
    }

    public static void removeFromBlacklist(int account, long userId) {
        State state = state(account);
        synchronized (state) {
            state.blacklist.remove(userId);
            save(account, state);
        }
        notifyChanged(account);
    }

    /** One-tap restore + whitelist: exempt from every automatic and manual hiding. */
    public static void addToWhitelist(int account, long userId) {
        if (userId <= 0) {
            return;
        }
        State state = state(account);
        synchronized (state) {
            state.blacklist.remove(userId);
            state.whitelist.add(userId);
            save(account, state);
        }
        notifyChanged(account);
    }

    public static void removeFromWhitelist(int account, long userId) {
        State state = state(account);
        synchronized (state) {
            state.whitelist.remove(userId);
            save(account, state);
        }
        notifyChanged(account);
    }

    public static void hideDialog(int account, long dialogId) {
        if (dialogId == 0) {
            return;
        }
        State state = state(account);
        synchronized (state) {
            state.dialogWhitelist.remove(dialogId);
            state.hiddenDialogs.add(dialogId);
            save(account, state);
        }
        notifyChanged(account);
    }

    public static void restoreDialog(int account, long dialogId) {
        State state = state(account);
        synchronized (state) {
            state.hiddenDialogs.remove(dialogId);
            save(account, state);
        }
        notifyChanged(account);
    }

    /**
     * Restore a group/channel and whitelist it: neither the whole dialog
     * nor individual messages inside it are hidden by this helper again
     * (keyword hits, local blacklist and official-block mirroring alike).
     */
    public static void whitelistDialog(int account, long dialogId) {
        if (dialogId == 0) {
            return;
        }
        State state = state(account);
        synchronized (state) {
            state.hiddenDialogs.remove(dialogId);
            state.dialogWhitelist.add(dialogId);
            save(account, state);
        }
        notifyChanged(account);
    }

    public static void removeDialogWhitelist(int account, long dialogId) {
        State state = state(account);
        synchronized (state) {
            state.dialogWhitelist.remove(dialogId);
            save(account, state);
        }
        notifyChanged(account);
    }

    /**
     * Batch list change: one save + one notify for many peers (username
     * resolution and preset seeding add several at once; per-peer saves
     * each trigger a full sortDialogs). Positive ids are users, negative
     * ids are groups/channels; routing follows the sign.
     */
    public static void addAllToWhitelist(int account, java.util.Collection<Long> peerIds) {
        if (peerIds == null || peerIds.isEmpty()) {
            return;
        }
        State state = state(account);
        synchronized (state) {
            for (Long peerId : peerIds) {
                if (peerId == null || peerId == 0) {
                    continue;
                }
                if (peerId > 0) {
                    state.blacklist.remove(peerId);
                    state.whitelist.add(peerId);
                } else {
                    state.hiddenDialogs.remove(peerId);
                    state.dialogWhitelist.add(peerId);
                }
            }
            save(account, state);
        }
        notifyChanged(account);
    }

    /** Batch counterpart of addToBlacklist/hideDialog, routed by sign. */
    public static void addAllToBlacklist(int account, java.util.Collection<Long> peerIds) {
        if (peerIds == null || peerIds.isEmpty()) {
            return;
        }
        State state = state(account);
        synchronized (state) {
            for (Long peerId : peerIds) {
                if (peerId == null || peerId == 0) {
                    continue;
                }
                if (peerId > 0) {
                    state.whitelist.remove(peerId);
                    state.blacklist.add(peerId);
                } else {
                    state.dialogWhitelist.remove(peerId);
                    state.hiddenDialogs.add(peerId);
                }
            }
            save(account, state);
        }
        notifyChanged(account);
    }

    public static boolean isPresetSearchBot(int account, long userId) {
        State state = state(account);
        synchronized (state) {
            return state.seededPresets.containsValue(userId) || userId == PRESET_SOSO_ID;
        }
    }

    /**
     * Username a preset search bot was seeded from, or null. The seeded
     * map is persisted, so this still resolves after a restart when the
     * bot's user object is no longer in the in-memory user cache (the
     * whitelist used to degrade to a bare numeric ID then).
     */
    public static String presetSearchBotUsername(int account, long userId) {
        if (userId == PRESET_SOSO_ID) {
            return "soso";
        }
        State state = state(account);
        synchronized (state) {
            for (Map.Entry<String, Long> entry : state.seededPresets.entrySet()) {
                if (entry.getValue() != null && entry.getValue() == userId) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }

    /** Display name for a preset search bot username, or null. */
    public static String presetSearchBotName(String username) {
        if (username == null) {
            return null;
        }
        for (int i = 0; i < PRESET_SEARCH_BOT_USERNAMES.length; i++) {
            if (PRESET_SEARCH_BOT_USERNAMES[i].equalsIgnoreCase(username)) {
                return PRESET_SEARCH_BOT_NAMES[i];
            }
        }
        return null;
    }

    /**
     * Seed preset search bots into this account's whitelist. Safe to call
     * often: an AtomicBoolean-style guard on the state makes repeat calls
     * no-ops, usernames already seeded (or removed by the user) are never
     * re-resolved, and resolution is serialized with a delay so thirteen
     * resolves do not trip FLOOD_WAIT. Resolution failures are not
     * tombstoned; the next process start retries them.
     */
    public static void ensurePresetSearchBots(int account) {
        long uid = 0;
        try {
            uid = UserConfig.getInstance(account).getClientUserId();
        } catch (Throwable ignored) {
        }
        if (uid == 0) {
            return;
        }
        maybeStartPresetSeeding(account, state(account));
    }

    private static void seedPresetSearchBot(int account, State state, int index) {
        if (!state.key.equals(accountKey(account))) {
            // Slot switched to another user mid-seeding; do not resolve on
            // the wrong account or write into the old user's state.
            state.presetSeedingStarted = false;
            return;
        }
        if (index >= PRESET_SEARCH_BOT_USERNAMES.length) {
            synchronized (state) {
                save(account, state);
            }
            notifyChanged(account);
            return;
        }
        String username = PRESET_SEARCH_BOT_USERNAMES[index];
        synchronized (state) {
            if (state.seededPresets.containsKey(username)) {
                AndroidUtilities.runOnUIThread(
                        () -> seedPresetSearchBot(account, state, index + 1));
                return;
            }
        }
        try {
            MessagesController.getInstance(account).getUserNameResolver().resolve(username, peerId -> {
                if (peerId != null && peerId != 0 && peerId != Long.MAX_VALUE) {
                    synchronized (state) {
                        state.seededPresets.put(username, peerId);
                        if (peerId > 0) {
                            state.blacklist.remove(peerId);
                            state.whitelist.add(peerId);
                        } else {
                            state.hiddenDialogs.remove(peerId);
                            state.dialogWhitelist.add(peerId);
                        }
                    }
                }
                AndroidUtilities.runOnUIThread(
                        () -> seedPresetSearchBot(account, state, index + 1), 350);
            });
        } catch (Throwable error) {
            FileLog.e(error);
            AndroidUtilities.runOnUIThread(
                    () -> seedPresetSearchBot(account, state, index + 1), 350);
        }
    }

    /** Re-seed preset search bots the user removed (settings entry). */
    public static void restorePresetSearchBots(int account) {
        State state = state(account);
        synchronized (state) {
            state.seededPresets.clear();
            state.presetSeedingStarted = false;
        }
        ensurePresetSearchBots(account);
    }

    // ------------------------------------------- block-hint prompt state
    // Stored as independent keys in the same per-account preferences file;
    // saveSnapshotJson only writes state_v1, so these survive state saves.

    public static boolean isBlockHintNever(int account, long dialogId) {
        return preferences(account).getBoolean("block_hint_never_" + dialogId, false);
    }

    public static void setBlockHintNever(int account, long dialogId) {
        preferences(account).edit().putBoolean("block_hint_never_" + dialogId, true).apply();
    }

    // No cooldown / last-shown state: the hint returns on every entry
    // until the user resolves it (whitelist, blocking off, or never).

    /** Clear every "此聊天不再提醒" (and legacy cooldown keys). */
    public static void clearBlockHintMutes(int account) {
        SharedPreferences prefs = preferences(account);
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith("block_hint_")) {
                editor.remove(key);
            }
        }
        editor.apply();
    }

    /** Most recent hit record for a private dialog, O(1) via recordIndex. */
    public static Record latestRecordForDialog(int account, long dialogId) {
        State state = state(account);
        synchronized (state) {
            if (dialogId > 0) {
                return state.recordIndex.get(dialogId + ":" + dialogId);
            }
            Record latest = null;
            for (Record record : state.records) {
                if (record.dialogId == dialogId
                        && (latest == null || record.lastHitAt > latest.lastHitAt)) {
                    latest = record;
                }
            }
            return latest;
        }
    }

    public static boolean isBlacklisted(int account, long userId) {
        return userId > 0 && state(account).listsSnap.blacklist.contains(userId);
    }

    public static boolean isWhitelisted(int account, long peerId) {
        ListsSnapshot lists = state(account).listsSnap;
        return peerId > 0 ? lists.whitelist.contains(peerId)
                : lists.dialogWhitelist.contains(peerId);
    }

    // ------------------------------------------------------------ records

    public static List<Record> getRecords(int account) {
        State state = state(account);
        synchronized (state) {
            ArrayList<Record> copy = new ArrayList<>(state.records);
            Collections.sort(copy, Comparator.comparingLong((Record r) -> r.lastHitAt).reversed());
            return copy;
        }
    }

    public static void removeRecord(int account, String key) {
        State state = state(account);
        synchronized (state) {
            for (int i = state.records.size() - 1; i >= 0; i--) {
                if (state.records.get(i).key.equals(key)) {
                    state.recordIndex.remove(key, state.records.get(i));
                    state.records.remove(i);
                }
            }
            save(account, state);
        }
        notifyChanged(account);
    }

    public static void clearRecords(int account) {
        State state = state(account);
        synchronized (state) {
            state.records.clear();
            state.recordIndex.clear();
            save(account, state);
        }
        notifyChanged(account);
    }

    /** Batch restore: clear local blacklist + hidden dialogs (records kept for reference). */
    public static void restoreAll(int account) {
        State state = state(account);
        synchronized (state) {
            state.blacklist.clear();
            state.hiddenDialogs.clear();
            state.unreadOffsets.clear();
            save(account, state);
        }
        notifyChanged(account);
    }

    /** Batch official-block every recorded user sender. */
    public static int blockAllRecorded(int account) {
        Set<Long> senders = new LinkedHashSet<>();
        State state = state(account);
        synchronized (state) {
            for (Record record : state.records) {
                if (record.senderId > 0) {
                    senders.add(record.senderId);
                    state.whitelist.remove(record.senderId);
                    state.blacklist.add(record.senderId);
                }
            }
            save(account, state);
        }
        for (Long senderId : senders) {
            try {
                MessagesController.getInstance(account).blockPeer(senderId);
            } catch (Throwable error) {
                FileLog.e(error);
            }
        }
        notifyChanged(account);
        return senders.size();
    }

    public static String statisticsText(int account) {
        State state = state(account);
        synchronized (state) {
            long dayStart = System.currentTimeMillis() - 24L * 60 * 60 * 1000;
            int today = 0;
            int hits = 0;
            Map<String, Integer> byCategory = new LinkedHashMap<>();
            for (Record record : state.records) {
                hits += Math.max(1, record.hitCount);
                if (record.lastHitAt >= dayStart) {
                    today++;
                }
                String name = TextUtils.isEmpty(record.categoryName) ? "其他" : record.categoryName;
                Integer count = byCategory.get(name);
                byCategory.put(name, count == null ? 1 : count + 1);
            }
            StringBuilder builder = new StringBuilder();
            builder.append("命中记录 ").append(state.records.size()).append(" 条（累计命中 ")
                    .append(hits).append(" 次，近24小时 ").append(today).append(" 条）\n");
            builder.append("本地黑名单 ").append(state.blacklist.size()).append(" 人，白名单 ")
                    .append(state.whitelist.size()).append(" 人\n");
            builder.append("已隐藏群/频道 ").append(state.hiddenDialogs.size()).append(" 个，群白名单 ")
                    .append(state.dialogWhitelist.size()).append(" 个");
            if (!byCategory.isEmpty()) {
                builder.append("\n分类：");
                boolean first = true;
                for (Map.Entry<String, Integer> entry : byCategory.entrySet()) {
                    if (!first) {
                        builder.append("、");
                    }
                    first = false;
                    builder.append(entry.getKey()).append(" ").append(entry.getValue());
                }
            }
            return builder.toString();
        }
    }

    // ------------------------------------------------------------ matching

    public static List<String> parseWordLines(String raw) {
        LinkedHashSet<String> words = new LinkedHashSet<>();
        if (raw == null) {
            return new ArrayList<>();
        }
        for (String line : raw.split("\\r?\\n")) {
            String word = line.trim();
            if (!word.isEmpty() && !word.startsWith("#")) {
                words.add(word);
            }
        }
        return new ArrayList<>(words);
    }

    /**
     * Category matching: normalized contains only. The caller lowercases
     * and normalizes the text once and shares both forms across the
     * exclude list and every enabled category (previously each category
     * re-lowercased and re-normalized the whole message); separator
     * evasions (博 彩 / 博*彩 / 全角) are caught by the normalized form.
     */
    private static String matchCompiled(String lowerText, String normalizedText,
                                        CompiledWords compiled) {
        if (compiled == null || compiled.words.length == 0) {
            return null;
        }
        for (int i = 0; i < compiled.words.length; i++) {
            if (compiled.words[i].isEmpty()) {
                continue;
            }
            // When the word is pure letters/digits its normalized form
            // equals its lowercase form, and a hit in the raw text implies
            // a hit in the separator-stripped text: the first scan is then
            // pure waste (most category words are pure Chinese, so this
            // halves the scan). Words containing separators still need it.
            if (!compiled.normalized[i].equals(compiled.lower[i])
                    && lowerText.contains(compiled.lower[i])) {
                return compiled.words[i];
            }
            if (!compiled.normalized[i].isEmpty()
                    && normalizedText.contains(compiled.normalized[i])) {
                return compiled.words[i];
            }
        }
        return null;
    }

    /** Compiled words for one category; caller must hold synchronized(state). */
    private static CompiledWords compiledCategoryWords(State state, int categoryIndex) {
        Category category = CATEGORIES.get(categoryIndex);
        CategoryState categoryState = categoryState(state, category.id);
        String source = categoryState.words != null ? categoryState.words : category.defaultWords;
        if (state.categoryWordsSource[categoryIndex] != source
                || state.categoryWordsCache[categoryIndex] == null) {
            state.categoryWordsCache[categoryIndex] = new CompiledWords(parseWordLines(source));
            state.categoryWordsSource[categoryIndex] = source;
        }
        return state.categoryWordsCache[categoryIndex];
    }

    /** Compiled exclude words; caller must hold synchronized(state). */
    private static CompiledWords compiledExcludeWords(State state) {
        if (state.excludeWordsSource != state.excludeWords || state.excludeWordsCache == null) {
            state.excludeWordsCache = TextUtils.isEmpty(state.excludeWords)
                    ? new CompiledWords(Collections.emptyList())
                    : new CompiledWords(parseWordLines(
                            state.excludeWords.replace(',', '\n').replace('，', '\n')));
            state.excludeWordsSource = state.excludeWords;
        }
        return state.excludeWordsCache;
    }

    /** Snapshot for matching, rebuilt only when the state version changes. */
    private static MatchSnapshot matchSnapshot(State state) {
        MatchSnapshot snapshot = state.matchSnapshot;
        if (snapshot != null && snapshot.version == state.settingsVersion) {
            return snapshot;
        }
        synchronized (state) {
            snapshot = state.matchSnapshot;
            if (snapshot != null && snapshot.version == state.settingsVersion) {
                return snapshot;
            }
            ArrayList<Integer> indexes = new ArrayList<>();
            ArrayList<CompiledWords> words = new ArrayList<>();
            ArrayList<Integer> dispositions = new ArrayList<>();
            for (int i = 0; i < CATEGORIES.size(); i++) {
                CategoryState categoryState = categoryState(state, CATEGORIES.get(i).id);
                if (!categoryState.enabled) {
                    continue;
                }
                indexes.add(i);
                words.add(compiledCategoryWords(state, i));
                dispositions.add(categoryState.disposition >= 0
                        ? categoryState.disposition : state.disposition);
            }
            int[] indexArray = new int[indexes.size()];
            int[] dispositionArray = new int[dispositions.size()];
            for (int i = 0; i < indexes.size(); i++) {
                indexArray[i] = indexes.get(i);
                dispositionArray[i] = dispositions.get(i);
            }
            snapshot = new MatchSnapshot(state.settingsVersion, state.whitelistContacts,
                    state.disposition, compiledExcludeWords(state),
                    indexArray, words.toArray(new CompiledWords[0]), dispositionArray);
            state.matchSnapshot = snapshot;
            return snapshot;
        }
    }

    /** Lowercase, fullwidth->halfwidth, drop whitespace/punctuation/symbols/emoji separators. */
    static String normalizeForMatch(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\uFF01' && c <= '\uFF5E') {
                c = (char) (c - 0xFEE0);
            } else if (c == '\u3000') {
                continue;
            }
            if (Character.isLetterOrDigit(c)) {
                builder.append(Character.toLowerCase(c));
            }
        }
        return builder.toString();
    }

    private static boolean isExcluded(CompiledWords excludeWords, String lowerText,
                                      String normalizedText) {
        if (excludeWords == null || excludeWords.words.length == 0) {
            return false;
        }
        for (int i = 0; i < excludeWords.lower.length; i++) {
            if (!excludeWords.lower[i].isEmpty()
                    && !excludeWords.normalized[i].equals(excludeWords.lower[i])
                    && lowerText.contains(excludeWords.lower[i])) {
                return true;
            }
            if (!excludeWords.normalized[i].isEmpty()
                    && normalizedText.contains(excludeWords.normalized[i])) {
                return true;
            }
        }
        return false;
    }

    public static String messageText(MessageObject message) {
        if (message == null) {
            return "";
        }
        String text = "";
        if (message.messageOwner != null && !TextUtils.isEmpty(message.messageOwner.message)) {
            text = message.messageOwner.message;
        } else if (!TextUtils.isEmpty(message.messageText)) {
            text = message.messageText.toString();
        }
        return text == null ? "" : text;
    }

    private static boolean isContact(int account, long userId) {
        try {
            return userId > 0 && ContactsController.getInstance(account).isContact(userId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isOfficiallyBlocked(int account, long userId) {
        try {
            return userId > 0
                    && MessagesController.getInstance(account).blockePeers.indexOfKey(userId) >= 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Pure keyword/category evaluation (no side effects). Returns null when the
     * message does not hit, is excluded, or the sender is exempt.
     */
    public static Hit evaluateHit(int account, MessageObject message) {
        if (message == null || message.messageOwner == null || message.isOutOwner()) {
            return null;
        }
        return evaluateHit(account, message.getFromChatId(), message.getDialogId(),
                messageText(message));
    }

    // Raw-field verdict for the storage path: building a full MessageObject
    // per backlog message just to judge it was a top catch-up cost.
    private static Hit evaluateHit(int account, long senderId, long dialogId, String text) {
        State state = state(account);
        if (!state.masterEnabled) {
            return null;
        }
        long selfId = UserConfig.getInstance(account).getClientUserId();
        if (senderId == selfId) {
            return null;
        }
        // Fast prechecks first: empty text and whitelist never reach matching.
        if (TextUtils.isEmpty(text)) {
            return null;
        }
        if (senderId > 0 && state.listsSnap.whitelist.contains(senderId)) {
            return null;
        }
        // A whitelisted group/channel also shields its messages from
        // keyword hits, so no record/disposition is created for them.
        if (dialogId < 0 && state.listsSnap.dialogWhitelist.contains(dialogId)) {
            return null;
        }
        // Matching runs outside synchronized(state) on an immutable snapshot:
        // holding the lock for the whole scan serialized the UI thread
        // against notification/storage threads evaluating other messages.
        MatchSnapshot snapshot = matchSnapshot(state);
        if (snapshot.whitelistContacts && isContact(account, senderId)) {
            return null;
        }
        if (snapshot.categoryIndexes.length == 0) {
            return null;
        }
        // Both match forms are built once here and shared by the exclude
        // list and all enabled categories below.
        // Cap the scanned length: channel ads can be thousands of chars
        // and every word scan is linear in text length.
        String scanText = text.length() > 6000
                ? text.substring(0, 4000) + text.substring(text.length() - 2000) : text;
        String lowerText = scanText.toLowerCase(Locale.ROOT);
        String normalizedText = normalizeForMatch(scanText);
        if (isExcluded(snapshot.excludeWords, lowerText, normalizedText)) {
            return null;
        }
        // Category rules are the only word rules. When several categories
        // hit, the strongest disposition wins (a fraud hit must not be
        // downgraded by an earlier ads hit); ties go to the longest,
        // most specific keyword.
        Hit best = null;
        for (int i = 0; i < snapshot.categoryIndexes.length; i++) {
            String keyword = matchCompiled(lowerText, normalizedText, snapshot.categoryWords[i]);
            if (keyword == null) continue;
            int disposition = snapshot.categoryDispositions[i];
            if (best == null || disposition > best.disposition
                    || (disposition == best.disposition && keyword.length() > best.keyword.length())) {
                Category category = CATEGORIES.get(snapshot.categoryIndexes[i]);
                best = new Hit();
                best.categoryId = category.id;
                best.categoryName = category.name;
                best.keyword = keyword;
                best.disposition = disposition;
            }
        }
        return best;
    }

    // ------------------------------------------------------------ verdicts

    public static boolean isHiddenSender(int account, long senderId) {
        if (senderId == 0) {
            return false;
        }
        State state = state(account);
        if (!state.masterEnabled) {
            return false;
        }
        long selfId = UserConfig.getInstance(account).getClientUserId();
        if (senderId == selfId) {
            return false;
        }
        if (senderId > 0 && state.listsSnap.whitelist.contains(senderId)) {
            return false;
        }
        if (senderId > 0 && state.listsSnap.blacklist.contains(senderId)) {
            return true;
        }
        if (senderId < 0 && state.listsSnap.hiddenDialogs.contains(senderId)
                && !state.listsSnap.dialogWhitelist.contains(senderId)) {
            return true;
        }
        // Official blacklist + mutual-group switch hides that person everywhere.
        return NekoConfig.huanghunBlockMutualGroupMessages.Bool()
                && isOfficiallyBlocked(account, senderId);
    }

    /**
     * Keyword hit with caching, shared by isHiddenMessage and
     * processIncoming so a hidden message is scanned once, not twice.
     * Keyed by settingsVersion only (plus message identity/text): list
     * changes are checked live against snapshots in isHiddenMessage and
     * must not invalidate this cache.
     */
    private static Hit keywordHit(int account, MessageObject message) {
        return keywordHit(account, message.getFromChatId(), message.getDialogId(),
                message.getId(), messageText(message));
    }

    private static Hit keywordHit(int account, long senderId, long dialogId,
                                  int messageId, String text) {
        State state = state(account);
        if (TextUtils.isEmpty(text)) {
            return null;
        }
        // Exemptions are not cached: evaluateHit returns null for them,
        // and caching that would keep messages visible after the user
        // removes the exemption (list changes do not bust this cache).
        if ((senderId > 0 && state.listsSnap.whitelist.contains(senderId))
                || (dialogId < 0 && state.listsSnap.dialogWhitelist.contains(dialogId))) {
            return null;
        }
        // Contact exemption is live, before the cache: a sender added as a
        // contact after a cached hit must stop being hidden immediately.
        MatchSnapshot snapshot = matchSnapshot(state);
        if (snapshot.whitelistContacts && isContact(account, senderId)) {
            return null;
        }
        long cacheKey = System.identityHashCode(state);
        cacheKey = mixKey(cacheKey, state.key.hashCode());
        cacheKey = mixKey(cacheKey, state.settingsVersion);
        cacheKey = mixKey(cacheKey, dialogId);
        cacheKey = mixKey(cacheKey, messageId);
        cacheKey = mixKey(cacheKey, senderId);
        cacheKey = mixKey(cacheKey, text.hashCode());
        cacheKey = mixKey(cacheKey, text.length());
        Hit cached = HIT_CACHE.get(cacheKey);
        if (cached != null) {
            return cached == NO_HIT ? null : cached;
        }
        Hit hit = evaluateHit(account, senderId, dialogId, text);
        trimCache(HIT_CACHE, 16000);
        HIT_CACHE.put(cacheKey, hit == null ? NO_HIT : hit);
        return hit;
    }

    public static boolean isHiddenMessage(int account, MessageObject message) {
        if (message == null || message.messageOwner == null || message.isOutOwner()) {
            return false;
        }
        return isHiddenMessage(account, message.getFromChatId(), message.getDialogId(),
                message.getId(), messageText(message));
    }

    /** Storage-path verdict on the raw TL message, no MessageObject build. */
    public static boolean isHiddenMessage(int account, TLRPC.Message message) {
        if (message == null || message.out) {
            return false;
        }
        return isHiddenMessage(account, MessageObject.getFromChatId(message),
                MessageObject.getDialogId(message), message.id,
                message.message == null ? "" : message.message);
    }

    private static boolean isHiddenMessage(int account, long senderId, long dialogId,
                                           int messageId, String text) {
        State state = state(account);
        if (!state.masterEnabled) {
            return false;
        }
        // Live list checks against lock-free snapshots. Group whitelist
        // wins over every message-level rule (local blacklist,
        // official-block mirroring, keyword hit).
        if (dialogId < 0 && state.listsSnap.dialogWhitelist.contains(dialogId)) {
            return false;
        }
        if (senderId > 0 && state.listsSnap.whitelist.contains(senderId)) {
            return false;
        }
        ListsSnapshot lists = state.listsSnap;
        if (listContains(account, state, lists.blacklist, state.blacklist, senderId)
                || (dialogId < 0 && listContains(account, state, lists.hiddenDialogs,
                        state.hiddenDialogs, dialogId))
                || (dialogId > 0 && listContains(account, state, lists.blacklist,
                        state.blacklist, dialogId)
                        && !lists.whitelist.contains(dialogId))) {
            return true;
        }
        if (NekoConfig.huanghunBlockMutualGroupMessages.Bool()
                && isOfficiallyBlocked(account, senderId)) {
            return true;
        }
        // Only the auto-category score remains; list cases handled above.
        if (dialogId < 0 && autoCategoryDialog(account, dialogId, state) != null) {
            return true;
        }
        return keywordHit(account, senderId, dialogId, messageId, text) != null;
    }

    /**
     * Private dialog whose sender is on the local blacklist (master on,
     * not whitelisted). Their messages stay hidden everywhere; whether
     * the dialog row itself leaves the chat list is isHiddenDialog's
     * separate call (non-contacts stay visible, see below).
     */
    public static boolean isBlockedPrivateDialog(int account, long dialogId) {
        if (dialogId <= 0) {
            return false;
        }
        State state = state(account);
        if (!state.masterEnabled) {
            return false;
        }
        if (dialogId == UserConfig.getInstance(account).getClientUserId()) {
            return false;
        }
        ListsSnapshot lists = state.listsSnap;
        return listContains(account, state, lists.blacklist, state.blacklist, dialogId)
                && !lists.whitelist.contains(dialogId);
    }

    /** Contact check for UI callers (block hint scope). */
    public static boolean isContactUser(int account, long userId) {
        return isContact(account, userId);
    }

    /**
     * Whole-dialog verdict. A group is never hidden merely because one member
     * is blacklisted or spammed once; see class doc for the conservative rule.
     * Called per dialog in sortDialogs and per dialog-cell bind, so the
     * category-score path behind it is cached (see dialogCategoryScore).
     */
    public static boolean isHiddenDialog(int account, long dialogId) {
        if (dialogId == 0) {
            return false;
        }
        State state = state(account);
        if (!state.masterEnabled) {
            return false;
        }
        long selfId = UserConfig.getInstance(account).getClientUserId();
        if (dialogId == selfId) {
            return false;
        }
        ListsSnapshot lists = state.listsSnap;
        if (dialogId > 0) {
            // Non-contact private chats (people and bots) stay in the
            // chat list even when blacklisted: their messages are still
            // hidden and raise no badge/preview, but the row remains so
            // the user can find the sender, open the chat and decide
            // via the block hint sheet. Only a blacklisted contact's
            // dialog leaves the list, as before.
            return isBlockedPrivateDialog(account, dialogId)
                    && isContact(account, dialogId);
        }
        if (lists.dialogWhitelist.contains(dialogId)) {
            return false;
        }
        if (listContains(account, state, lists.hiddenDialogs, state.hiddenDialogs, dialogId)) {
            return true;
        }
        return autoCategoryDialog(account, dialogId, state) != null;
    }

    /** Score at/above which a group/channel itself counts as a category group. */
    public static final int CATEGORY_DIALOG_SCORE_THRESHOLD = 50;

    /** Scoring breakdown for one dialog, shown in the blocking box / hidden list. */
    public static final class DialogScore {
        public String categoryName = "";
        public int score;
        public int titleScore;
        public int aboutScore;
        public int ownerScore;
        public int memberScore;
        public String detail = "";

        public boolean isCategoryDialog() {
            return score >= CATEGORY_DIALOG_SCORE_THRESHOLD;
        }
    }

    /**
     * Scoring rule separating a category group from a lone spammer:
     * title/username category word +50 each (cap 100) and about words +15 each
     * (cap 60) describe the group itself; owner/anonymous-admin/channel posts
     * hitting a category are owner-directed (+10 per hit, cap 60, only from
     * the 3rd hit); ordinary member hits are auxiliary only (distinct senders
     * and volume, hard cap 30) so member messages alone can never reach the
     * 50 threshold. One spammer in somebody else's group therefore only gets
     * that person hidden, never the group.
     */
    /**
     * Cached by (state, dialog, state version, title/username/about hash):
     * sortDialogs and dialog-cell binding ask this for every group/channel
     * on every update, and the uncached computation re-parsed every
     * category word list, re-normalized title/about per category and
     * re-scanned all records per category. The returned score is shared;
     * callers must not mutate it.
     */
    public static DialogScore dialogCategoryScore(int account, long dialogId) {
        DialogScore best = new DialogScore();
        if (dialogId >= 0) {
            return best;
        }
        State state = state(account);
        long ttlKey = mixKey(System.identityHashCode(state), dialogId);
        ttlKey = mixKey(ttlKey, state.key.hashCode());
        long[] ttl = DIALOG_SCORE_TTL.get(ttlKey);
        long nowMs = System.currentTimeMillis();
        // Rate-limit recomputation per dialog: during an offline catch-up
        // every hit bumps the record revision, which used to invalidate
        // this cache on the next verdict/sort and re-run the full record
        // scan + word match up to ~12 times per spammed group. A score at
        // most 2s stale only delays a whole-group hide by that much.
        if (ttl != null && ttl[2] == state.settingsVersion
                && (ttl[1] > nowMs && ttl[3] == recordRevision(state, dialogId)
                || nowMs - (ttl[1] - 30000) < 2000)) {
            best.score = (int) ttl[0];
            return best;
        }
        TLRPC.Chat chat;
        try {
            chat = MessagesController.getInstance(account).getChat(-dialogId);
        } catch (Throwable ignored) {
            return best;
        }
        if (chat == null) {
            return best;
        }
        String title = chat.title == null ? "" : chat.title;
        String username = chat.username == null ? "" : chat.username;
        String about = "";
        try {
            TLRPC.ChatFull full = MessagesController.getInstance(account).getChatFull(-dialogId);
            if (full != null && full.about != null) {
                about = full.about;
            }
        } catch (Throwable ignored) {
        }
        long cacheKey = System.identityHashCode(state);
        cacheKey = mixKey(cacheKey, dialogId);
        cacheKey = mixKey(cacheKey, state.settingsVersion);
        cacheKey = mixKey(cacheKey, recordRevision(state, dialogId));
        cacheKey = mixKey(cacheKey, title.hashCode());
        cacheKey = mixKey(cacheKey, username.hashCode());
        cacheKey = mixKey(cacheKey, about.hashCode());
        DialogScore cached = DIALOG_SCORE_CACHE.get(cacheKey);
        if (cached != null) {
            DIALOG_SCORE_TTL.put(ttlKey, new long[]{cached.score, nowMs + 30000,
                    state.settingsVersion, recordRevision(state, dialogId)});
            return cached;
        }
        // Normalize the dialog's own text once, not once per category.
        String normalizedTitle = normalizeForMatch(title);
        String normalizedUsername = normalizeForMatch(username);
        String normalizedAbout = normalizeForMatch(about);
        MatchSnapshot snapshot = matchSnapshot(state);
        String titleAbout = title + " " + about;
        boolean excluded = isExcluded(snapshot.excludeWords,
                titleAbout.toLowerCase(Locale.ROOT), normalizeForMatch(titleAbout));
        // Aggregate this dialog's records once, keyed by category name,
        // instead of scanning all records once per category.
        Map<String, int[]> recordHits = null; // name -> [ownerHits, memberHits]
        Map<String, Set<Long>> recordSenders = null;
        ArrayList<Record> recordsCopy = new ArrayList<>();
        if (!excluded) {
            synchronized (state) {
                for (Record r : state.records) {
                    if (r.dialogId == dialogId) {
                        recordsCopy.add(r);
                    }
                }
            }
        }
        {
            for (Record record : recordsCopy) {
                if (record.dialogId != dialogId) {
                    continue;
                }
                if (recordHits == null) {
                    recordHits = new HashMap<>();
                    recordSenders = new HashMap<>();
                }
                int[] hits = recordHits.get(record.categoryName);
                if (hits == null) {
                    hits = new int[2];
                    recordHits.put(record.categoryName, hits);
                }
                if (record.senderId == dialogId) {
                    // Channel posts / anonymous-admin posts: owner-directed.
                    hits[0] += Math.max(1, record.hitCount);
                } else if (record.senderId > 0) {
                    hits[1] += Math.max(1, record.hitCount);
                    Set<Long> senders = recordSenders.get(record.categoryName);
                    if (senders == null) {
                        senders = new HashSet<>();
                        recordSenders.put(record.categoryName, senders);
                    }
                    senders.add(record.senderId);
                }
            }
        }
        if (!excluded) {
            for (int i = 0; i < snapshot.categoryIndexes.length; i++) {
                Category category = CATEGORIES.get(snapshot.categoryIndexes[i]);
                CompiledWords compiled = snapshot.categoryWords[i];
                DialogScore current = new DialogScore();
                current.categoryName = category.name;
                StringBuilder detail = new StringBuilder();
                for (int w = 0; w < compiled.words.length; w++) {
                    String normalizedWord = compiled.normalized[w];
                    if (normalizedWord.isEmpty()) {
                        continue;
                    }
                    if (normalizedTitle.contains(normalizedWord)) {
                        current.titleScore += 50;
                        detail.append("群名命中「").append(compiled.words[w]).append("」+50；");
                    } else if (normalizedUsername.contains(normalizedWord)) {
                        current.titleScore += 40;
                        detail.append("用户名命中「").append(compiled.words[w]).append("」+40；");
                    }
                    if (normalizedAbout.contains(normalizedWord)) {
                        current.aboutScore += 15;
                        detail.append("简介命中「").append(compiled.words[w]).append("」+15；");
                    }
                }
                current.titleScore = Math.min(100, current.titleScore);
                current.aboutScore = Math.min(60, current.aboutScore);
                int ownerHits = 0;
                int memberHits = 0;
                int memberSenderCount = 0;
                if (recordHits != null) {
                    int[] hits = recordHits.get(category.name);
                    if (hits != null) {
                        ownerHits = hits[0];
                        memberHits = hits[1];
                    }
                    Set<Long> senders = recordSenders.get(category.name);
                    if (senders != null) {
                        memberSenderCount = senders.size();
                    }
                }
                if (ownerHits >= 3) {
                    current.ownerScore = Math.min(60, ownerHits * 10);
                    detail.append("群主/频道导向命中").append(ownerHits)
                            .append("次+").append(current.ownerScore).append("；");
                }
                if (memberSenderCount >= GROUP_DISTINCT_SENDER_THRESHOLD && memberHits >= GROUP_MESSAGE_HIT_THRESHOLD) {
                    current.memberScore = Math.min(30,
                            memberSenderCount * 5 + Math.min(10, memberHits));
                    detail.append("多成员命中").append(memberSenderCount).append("人/")
                            .append(memberHits).append("次+").append(current.memberScore)
                            .append("（辅助分，单靠成员消息不整群隐藏）；");
                } else if (memberHits > 0) {
                    detail.append("个别成员命中").append(memberHits)
                            .append("次，只屏蔽其本人、不计整群分；");
                }
                current.score = current.titleScore + current.aboutScore
                        + current.ownerScore + current.memberScore;
                current.detail = detail.toString();
                if (current.score > best.score) {
                    best = current;
                }
            }
        }
        trimCache(DIALOG_SCORE_CACHE, 8000);
        DIALOG_SCORE_CACHE.put(cacheKey, best);
        trimCache(DIALOG_SCORE_TTL, 8000);
        DIALOG_SCORE_TTL.put(ttlKey, new long[]{best.score, nowMs + 30000,
                state.settingsVersion, recordRevision(state, dialogId)});
        return best;
    }

    /** Returns the category name when the group/channel itself is a category group. */
    private static String autoCategoryDialog(int account, long dialogId, State state) {
        DialogScore score = dialogCategoryScore(account, dialogId);
        return score.isCategoryDialog() ? score.categoryName : null;
    }

    /** Display unread count after local hiding; server counts stay untouched. */
    public static int adjustUnread(int account, TLRPC.Dialog dialog, int unreadCount) {
        return adjustUnread(account, dialog, unreadCount, null);
    }

    /** knownHidden avoids a second isHiddenDialog when caller already asked. */
    public static int adjustUnread(int account, TLRPC.Dialog dialog, int unreadCount,
                                   Boolean knownHidden) {
        if (dialog == null || unreadCount <= 0) {
            return Math.max(0, unreadCount);
        }
        // Blocked private dialogs raise no badge even when the row stays
        // visible (non-contact): the messages are hidden, so their unread
        // must not count. knownHidden covers the group/channel verdict.
        if (isBlockedPrivateDialog(account, dialog.id)
                || (knownHidden != null ? knownHidden : isHiddenDialog(account, dialog.id))) {
            return 0;
        }
        State state = state(account);
        if (dialog.id < 0 && state.listsSnap.dialogWhitelist.contains(dialog.id)) {
            return unreadCount;
        }
        AtomicLongArray offset = state.unreadOffsets.get(dialog.id);
        if (offset == null) {
            return unreadCount;
        }
        long maxHiddenId = offset.get(1);
        if (dialog.read_inbox_max_id >= maxHiddenId && maxHiddenId > 0) {
            return unreadCount;
        }
        return (int) Math.max(0, unreadCount - offset.get(0));
    }

    // ------------------------------------------------------------ incoming

    private static String senderName(int account, long senderId) {
        try {
            if (senderId > 0) {
                TLRPC.User user = MessagesController.getInstance(account).getUser(senderId);
                if (user != null) {
                    String name = UserObject.getUserName(user);
                    if (!TextUtils.isEmpty(name)) {
                        return name;
                    }
                }
            } else if (senderId < 0) {
                TLRPC.Chat chat = MessagesController.getInstance(account).getChat(-senderId);
                if (chat != null && !TextUtils.isEmpty(chat.title)) {
                    return chat.title;
                }
            }
        } catch (Throwable ignored) {
        }
        return "ID " + senderId;
    }

    private static String dialogName(int account, long dialogId) {
        try {
            if (dialogId > 0) {
                return senderName(account, dialogId);
            }
            TLRPC.Chat chat = MessagesController.getInstance(account).getChat(-dialogId);
            if (chat != null && !TextUtils.isEmpty(chat.title)) {
                return chat.title;
            }
        } catch (Throwable ignored) {
        }
        return "ID " + dialogId;
    }

    private static String dialogKind(int account, long dialogId) {
        if (dialogId > 0) {
            return "私聊";
        }
        try {
            TLRPC.Chat chat = MessagesController.getInstance(account).getChat(-dialogId);
            if (chat != null) {
                return ChatObject.isChannel(chat) && !chat.megagroup ? "频道" : "群组";
            }
        } catch (Throwable ignored) {
        }
        return "群组/频道";
    }

    /** Join date from already-loaded participant data; 0 when unavailable. */
    private static long joinedAt(int account, long dialogId, long senderId) {
        if (dialogId >= 0 || senderId <= 0) {
            return 0;
        }
        try {
            TLRPC.ChatFull full = MessagesController.getInstance(account).getChatFull(-dialogId);
            if (full == null || full.participants == null
                    || full.participants.participants == null) {
                return -1; // not loaded yet: do not negative-cache
            }
            if (full.participants != null && full.participants.participants != null) {
                for (TLRPC.ChatParticipant participant : full.participants.participants) {
                    if (participant != null && participant.user_id == senderId && participant.date > 0) {
                        return participant.date;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    /**
     * Records a hit and applies its disposition. Returns true when the message
     * must be hidden from notifications. Safe to call for every incoming batch;
     * inside {@link #filterIncomingMessages} the state save is batched to
     * once per incoming batch and records merge per sender+dialog.
     */
    public static boolean processIncoming(int account, MessageObject message) {
        if (message == null || message.messageOwner == null || message.isOutOwner()) {
            return false;
        }
        long senderId = message.getFromChatId();
        long dialogId = message.getDialogId();
        // isHiddenMessage already runs evaluateHit on a cache miss and
        // caches the verdict; evaluating first as well doubled the keyword
        // scan for every incoming message. A non-hidden verdict implies no
        // hit, so only hidden messages need the detailed Hit.
        boolean alreadyHidden = isHiddenMessage(account, message);
        if (!alreadyHidden) {
            return false;
        }
        Hit hit = keywordHit(account, message);
        State state = state(account);
        boolean changed = false;
        int listsChangedMask = 0;
        boolean notifyNeeded = false;
        boolean offsetOnlyNotify = false;
        boolean deleteMessage = false;
        boolean blockSender = false;
        synchronized (state) {
            // Local unread offset so a blacklisted member does not raise the
            // group badge; expires when read past the hidden message.
            if (dialogId < 0 && !isHiddenDialog(account, dialogId)) {
                AtomicLongArray offset = state.unreadOffsets.get(dialogId);
                if (offset == null) {
                    offset = new AtomicLongArray(2);
                    state.unreadOffsets.put(dialogId, offset);
                }
                if (message.getId() > offset.get(1)) {
                    offset.incrementAndGet(0);
                    offset.set(1, message.getId());
                    changed = true;
                    notifyNeeded = true; // badge offset changed
                    offsetOnlyNotify = true;
                }
            }
            if (hit != null) {
                long now = System.currentTimeMillis();
                String key = senderId + ":" + dialogId;
                Record record = state.recordIndex.get(key);
                boolean newRecord = record == null;
                if (newRecord) {
                    record = new Record();
                    record.key = key;
                    record.senderId = senderId;
                    record.dialogId = dialogId;
                    record.firstHitAt = now;
                    // Append, not add(0): getRecords sorts by lastHitAt,
                    // and head-insert shifted up to 500 entries per hit.
                    state.records.add(record);
                    state.recordIndex.put(key, record);
                    while (state.records.size() > MAX_RECORDS) {
                        // Evict least-recently-hit, not queue head: an old
                        // record hit daily must not lose its hitCount.
                        Record dropped = state.records.get(0);
                        for (Record r : state.records) {
                            if (r.lastHitAt < dropped.lastHitAt) dropped = r;
                        }
                        state.records.remove(dropped);
                        state.recordIndex.remove(dropped.key, dropped);
                        state.dialogRecordRevisions.merge(dropped.dialogId, 1L, Long::sum);
                    }
                    notifyNeeded = true;
                    offsetOnlyNotify = false;
                }
                // Name/kind/join-date resolution (the last one linearly
                // scans the group's participant list) only needs to run
                // when the record is created or the field is still
                // unknown, not on every hit from the same sender.
                if (newRecord || TextUtils.isEmpty(record.senderName)) {
                    record.senderName = senderName(account, senderId);
                }
                if (newRecord || TextUtils.isEmpty(record.dialogName)) {
                    record.dialogName = dialogName(account, dialogId);
                }
                if (newRecord || TextUtils.isEmpty(record.dialogKind)) {
                    record.dialogKind = dialogKind(account, dialogId);
                }
                if (record.joinedAt == 0 && !record.joinedAtChecked) {
                    // Negative-cache: participants often are not loaded,
                    // and rescanning the participant list on every hit
                    // from this sender was pure repeated work.
                    long joined = joinedAt(account, dialogId, senderId);
                    if (joined >= 0) {
                        record.joinedAtChecked = true;
                        if (joined > 0) {
                            record.joinedAt = joined;
                        }
                    }
                }
                boolean categoryChanged = !hit.categoryName.equals(record.categoryName);
                record.lastHitAt = now;
                record.hitCount++;
                record.categoryName = hit.categoryName;
                record.keyword = hit.keyword;
                String text = messageText(message);
                record.text = text.length() > 500 ? text.substring(0, 500) : text;
                record.disposition = hit.disposition;
                record.messageId = message.getId();
                record.messageDate = message.messageOwner.date;
                changed = true;

                switch (hit.disposition) {
                    case DISPOSITION_BOX:
                    case DISPOSITION_BLOCK:
                        // Only a person is blacklisted. An anonymous-admin /
                        // channel sender (negative id) never hides the group.
                        if (senderId > 0 && !state.whitelist.contains(senderId)) {
                            boolean added = state.blacklist.add(senderId);
                            if (added) listsChangedMask |= LIST_BLACKLIST;
                            if (added || record.blockedAt == 0) {
                                record.blockedAt = now;
                            }
                        }
                        blockSender = hit.disposition == DISPOSITION_BLOCK && senderId > 0;
                        break;
                    case DISPOSITION_DELETE:
                        deleteMessage = true;
                        break;
                    case DISPOSITION_HIDE:
                    default:
                        break;
                }
                // Score inputs only move materially on a new record
                // (new distinct sender) or while hit counts are below
                // their score caps. Bumping the revision on every hit
                // forced a full rescore (500-record scan + word match,
                // under the lock) for every spam message.
                boolean scoreInputsChanged = newRecord || categoryChanged || record.hitCount <= 12;
                if (scoreInputsChanged) {
                    state.dialogRecordRevisions.merge(dialogId, 1L, Long::sum);
                }
                // Conservative whole-group rule, evaluated with fresh evidence.
                if (scoreInputsChanged && dialogId < 0 && !state.dialogWhitelist.contains(dialogId)
                        && !state.hiddenDialogs.contains(dialogId)
                        && autoCategoryDialog(account, dialogId, state) != null) {
                    if (state.hiddenDialogs.add(dialogId)) listsChangedMask |= LIST_HIDDEN;
                    if (record.blockedAt == 0) {
                        record.blockedAt = now;
                    }
                    changed = true;
                }
            }
            if (listsChangedMask != 0) {
                notifyNeeded = true;
                offsetOnlyNotify = false;
            }
            if (changed) {
                saveAfterIncoming(account, state, listsChangedMask);
            }
        }
        if (blockSender) {
            // processIncoming may run on the notifications queue now;
            // blockPeer touches UI-observed state, keep it on the UI thread.
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    MessagesController.getInstance(account).blockPeer(senderId);
                } catch (Throwable error) {
                    FileLog.e(error);
                }
            });
        }
        if (deleteMessage) {
            final int messageId = message.getId();
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    ArrayList<Integer> ids = new ArrayList<>();
                    ids.add(messageId);
                    MessagesController.getInstance(account)
                            .deleteMessages(ids, null, null, dialogId, 0, false, 0);
                } catch (Throwable error) {
                    FileLog.e(error);
                }
            });
        }
        if (notifyNeeded) {
            // Only a new record or a list change can alter what the list
            // shows. Repeat hits from an already-blacklisted sender used
            // to trigger a full dialogs reload + sortDialogs every
            // coalesce window for no visible change.
            scheduleNotifyChanged(account, offsetOnlyNotify
                    ? NOTIFY_OFFSET_COALESCE_MS : NOTIFY_COALESCE_MS);
        }
        return true;
    }

    /** Removes hidden messages from a notification batch, applying dispositions. */
    public static void filterIncomingMessages(int account, ArrayList<MessageObject> messageObjects) {
        if (messageObjects == null || messageObjects.isEmpty()) {
            return;
        }
        if (!state(account).masterEnabled) {
            return;
        }
        beginIncomingBatch(account);
        try {
            // Build the survivor list instead of remove(i) in a loop,
            // which is O(N^2) array shifting on large difference batches.
            ArrayList<MessageObject> survivors = new ArrayList<>(messageObjects.size());
            for (MessageObject message : messageObjects) {
                boolean hidden = false;
                try {
                    hidden = processIncoming(account, message);
                } catch (Throwable error) {
                    FileLog.e(error);
                }
                if (!hidden) {
                    survivors.add(message);
                }
            }
            if (survivors.size() != messageObjects.size()) {
                messageObjects.clear();
                messageObjects.addAll(survivors);
            }
        } finally {
            endIncomingBatch(account);
        }
    }

    // ------------------------------------------------------------ import/export

    public static String exportText(int account) {
        State state = state(account);
        StringBuilder builder = new StringBuilder();
        builder.append("# 黄昏屏蔽配置 v2（分类规则）（粘贴到导入即可恢复）\n");
        synchronized (state) {
            builder.append("处置=").append(dispositionName(state.disposition)).append('\n');
            builder.append("联系人白名单=").append(state.whitelistContacts ? "开" : "关").append('\n');
            builder.append("[排除词]\n").append(state.excludeWords).append('\n');
            for (Category category : CATEGORIES) {
                CategoryState categoryState = categoryState(state, category.id);
                builder.append("[分类:").append(category.name).append("] 开关=")
                        .append(categoryState.enabled ? "开" : "关")
                        .append(" 处置=").append(categoryState.disposition < 0
                                ? "跟随全局" : dispositionName(categoryState.disposition))
                        .append('\n');
                builder.append(categoryState.words != null
                        ? categoryState.words : category.defaultWords).append('\n');
            }
            builder.append("[黑名单ID]\n").append(joinIds(state.blacklist)).append('\n');
            builder.append("[白名单ID]\n").append(joinIds(state.whitelist)).append('\n');
            builder.append("[隐藏群频道ID]\n").append(joinIds(state.hiddenDialogs)).append('\n');
            builder.append("[群白名单ID]\n").append(joinIds(state.dialogWhitelist)).append('\n');
        }
        return builder.toString();
    }

    private static String joinIds(Set<Long> ids) {
        StringBuilder builder = new StringBuilder();
        for (Long id : ids) {
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(id);
        }
        return builder.toString();
    }

    private static int parseDisposition(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        if (value.contains("拉黑")) return DISPOSITION_BLOCK;
        if (value.contains("删除")) return DISPOSITION_DELETE;
        if (value.contains("屏蔽箱")) return DISPOSITION_BOX;
        if (value.contains("仅隐藏")) return DISPOSITION_HIDE;
        return fallback;
    }

    /** Imports the text produced by {@link #exportText}; returns a summary line. */
    public static String importText(int account, String raw) {
        if (TextUtils.isEmpty(raw)) {
            return "导入内容为空";
        }
        State state = state(account);
        String section = "";
        Map<String, StringBuilder> sections = new LinkedHashMap<>();
        synchronized (state) {
            for (String line : raw.split("\\r?\\n")) {
                String trimmed = line.trim();
                if (trimmed.startsWith("[") && trimmed.endsWith("]")
                        || trimmed.startsWith("[分类:")) {
                    section = trimmed;
                    sections.put(section, new StringBuilder());
                    // Category header carries switch/disposition on the same line.
                    if (trimmed.startsWith("[分类:")) {
                        int close = trimmed.indexOf(']');
                        String name = close > 4 ? trimmed.substring(4, close) : "";
                        for (Category category : CATEGORIES) {
                            if (category.name.equals(name)) {
                                CategoryState categoryState = categoryState(state, category.id);
                                categoryState.enabled = !trimmed.contains("开关=关");
                                categoryState.disposition = trimmed.contains("跟随全局")
                                        ? -1 : parseDisposition(trimmed, -1);
                            }
                        }
                    }
                    continue;
                }
                if (section.isEmpty()) {
                    if (trimmed.startsWith("处置=")) {
                        state.disposition = parseDisposition(trimmed, state.disposition);
                    } else if (trimmed.startsWith("联系人白名单=")) {
                        state.whitelistContacts = !trimmed.contains("关");
                    }
                    continue;
                }
                StringBuilder content = sections.get(section);
                if (content != null) {
                    if (content.length() > 0) {
                        content.append('\n');
                    }
                    content.append(line);
                }
            }
            for (Map.Entry<String, StringBuilder> entry : sections.entrySet()) {
                String name = entry.getKey();
                String content = entry.getValue().toString().trim();
                if (name.equals("[排除词]")) {
                    state.excludeWords = content;
                } else if (name.startsWith("[分类:")) {
                    int close = name.indexOf(']');
                    String categoryName = close > 4 ? name.substring(4, close) : "";
                    for (Category category : CATEGORIES) {
                        if (category.name.equals(categoryName)) {
                            categoryState(state, category.id).words = content;
                        }
                    }
                } else if (name.equals("[黑名单ID]")) {
                    readIds(content, state.blacklist);
                } else if (name.equals("[白名单ID]")) {
                    readIds(content, state.whitelist);
                    state.blacklist.removeAll(state.whitelist);
                } else if (name.equals("[隐藏群频道ID]")) {
                    readIds(content, state.hiddenDialogs);
                } else if (name.equals("[群白名单ID]")) {
                    readIds(content, state.dialogWhitelist);
                    state.hiddenDialogs.removeAll(state.dialogWhitelist);
                }
            }
            save(account, state);
        }
        notifyChanged(account);
        return "导入完成：黑名单 " + getBlacklist(account).size() + " 人，隐藏群/频道 "
                + getHiddenDialogs(account).size() + " 个";
    }

    private static void readIds(String content, Set<Long> out) {
        if (TextUtils.isEmpty(content)) {
            return;
        }
        for (String token : content.split("[^0-9\\-]+")) {
            if (TextUtils.isEmpty(token) || "-".equals(token)) {
                continue;
            }
            try {
                long id = Long.parseLong(token);
                if (id != 0) {
                    out.add(id);
                }
            } catch (NumberFormatException ignored) {
            }
        }
    }
}
