package org.telegram.ui.Wallet;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_wallet;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.util.ArrayList;

/**
 * Huanghun local wallet ledger.
 *
 * A purely on-device balance, kept completely apart from the on-chain wallet
 * state: a local top-up credits this ledger, a local send debits it and writes
 * a history entry. Nothing here is signed, broadcast or sent to the recipient;
 * the entries exist only on this device, for this account. The wallet card
 * shows chain + local as one number (see WalletActivity.update), and every
 * purchase / gift / insufficient-funds check reads that same merged number:
 * when the local part takes part in a payment the whole amount is debited
 * from this ledger (the stored balance may go negative as an offset against
 * the chain part), so the merged display always drops by exactly the price
 * and nothing is ever signed or broadcast for a local payment.
 */
public final class WalletLocalLedger {

    /** 1 TON in nanotons, the unit GramWallet amounts use. */
    public static final long NANOS_PER_TON = 1_000_000_000L;
    /** Largest single local top-up: 1,000,000 TON. */
    public static final long MAX_TOP_UP_NANOS = 1_000_000L * NANOS_PER_TON;
    /** Largest local balance: 100,000,000 TON, far below long overflow in nanos. */
    public static final long MAX_BALANCE_NANOS = 100_000_000L * NANOS_PER_TON;
    private static final int MAX_ENTRIES = 200;
    private static final String PREFS = "huanghun_wallet_local";
    public static final String LOCAL_ID_PREFIX = "local:";

    // In-memory caches: entries()/mergedBalance() are called from wallet,
    // settings and gift surfaces on the main thread; re-parsing up to 200
    // JSON entries and re-reading prefs per call is avoidable jank. Balance
    // and entries carry separate uid keys: sharing one key let entries()
    // for account B re-key account A's cached balance as B's, so B then
    // read A's balance. Each cache is refreshed on every commit.
    private static long cachedBalanceUid;
    private static long cachedBalance;
    private static boolean balanceCached;
    private static long cachedEntriesUid;
    private static ArrayList<Entry> cachedEntries;

    private WalletLocalLedger() {}

    /** Drops the in-memory caches after a cloud restore rewrote the prefs. */
    public static synchronized void invalidateCache() {
        balanceCached = false;
        cachedEntries = null;
        cachedBalanceUid = 0;
        cachedEntriesUid = 0;
        cachedBalance = 0;
    }

    public static final String KIND_TOP_UP = "top_up";
    public static final String KIND_SEND = "send";
    public static final String KIND_PURCHASE = "purchase";
    public static final String KIND_RECEIVE = "receive";

    public static final class Entry {
        public String id;
        public boolean topUp;
        public String kind;
        public long amountNanos;
        public int date;
        public long userId;
        public String name;
        public String address;
        public String domain;
        public String comment;
    }

    private static SharedPreferences prefs() {
        Context context = ApplicationLoader.applicationContext;
        return context == null ? null : context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Keyed by the account's own user id, so a reused account slot never inherits another user's balance. */
    private static long uid(int account) {
        try {
            TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
            return user != null ? user.id : UserConfig.getInstance(account).getClientUserId();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** The local part alone, never negative (what a local top-up added). */
    public static synchronized long getBalance(int account) {
        return Math.max(0, getSignedBalance(account));
    }

    /**
     * The stored overlay balance. A merged payment debits the full price here,
     * so this can go negative by the part the chain balance notionally covered;
     * chain + signed is always the one merged number every screen shows.
     */
    public static synchronized long getSignedBalance(int account) {
        long uid = uid(account);
        if (uid == 0) return 0;
        if (balanceCached && cachedBalanceUid == uid) return cachedBalance;
        SharedPreferences prefs = prefs();
        if (prefs == null) return 0;
        cachedBalanceUid = uid;
        cachedBalance = prefs.getLong(uid + "_balance", 0);
        balanceCached = true;
        return cachedBalance;
    }

    /** Signed local balance for any uid (e.g. another logged-in account's profile). */
    public static synchronized long getSignedBalanceForUid(long uid) {
        if (uid == 0) return 0;
        SharedPreferences prefs = prefs();
        return prefs == null ? 0 : prefs.getLong(uid + "_balance", 0);
    }

    /** Chain + local: the balance every purchase / gift / funds check must read. */
    public static long mergedBalance(int account, long chainNanos) {
        long merged = chainNanos + getSignedBalance(account);
        if (merged < 0) return chainNanos < 0 ? Long.MAX_VALUE : 0;
        return merged;
    }

    /** True when a local top-up is (partly) unspent, so payments complete locally. */
    public static boolean hasLocalFunds(int account) {
        return getSignedBalance(account) > 0;
    }

    /**
     * Parses a typed TON amount into nanotons, or -1 when it is not a usable
     * top-up: empty, non-numeric, not positive, more than 9 decimal places
     * (below one nanoton) or above the single top-up cap.
     */
    public static long parseTopUpNanos(String text) {
        if (TextUtils.isEmpty(text)) return -1;
        try {
            BigDecimal tons = new BigDecimal(text.trim().replace(',', '.'));
            if (tons.signum() <= 0) return -1;
            if (tons.stripTrailingZeros().scale() > 9) return -1;
            long nanos = tons.movePointRight(9).longValueExact();
            return nanos > 0 && nanos <= MAX_TOP_UP_NANOS ? nanos : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    /** Credits the ledger and records the top-up; null when the balance cap would be exceeded. */
    public static synchronized Entry topUp(int account, long amountNanos) {
        if (amountNanos <= 0) return null;
        long balance = getSignedBalance(account);
        // Written as balance > cap - amount: amount > 0 keeps cap - amount
        // in range, while cap - balance overflows for a very negative
        // overlay balance.
        if (balance > MAX_BALANCE_NANOS - amountNanos) return null;
        Entry entry = new Entry();
        entry.topUp = true;
        entry.kind = KIND_TOP_UP;
        entry.amountNanos = amountNanos;
        entry.date = (int) (System.currentTimeMillis() / 1000);
        return commit(account, balance + amountNanos, entry) ? entry : null;
    }

    /**
     * Debits the ledger and records the send; null when the merged balance
     * (chain + local) does not cover it. The full amount leaves the overlay,
     * so the merged number drops by exactly the amount sent.
     */
    public static synchronized Entry send(int account, long chainNanos, long amountNanos, long userId, String name,
                                          String address, String domain, String comment) {
        return debit(account, chainNanos, amountNanos, KIND_SEND, userId, name, address, domain, comment);
    }

    /** Same debit for a local purchase (gift lot, offer, fee): recorded in wallet history. */
    public static synchronized Entry purchase(int account, long chainNanos, long amountNanos, long userId,
                                              String name, String comment) {
        return debit(account, chainNanos, amountNanos, KIND_PURCHASE, userId, name, null, null, comment);
    }

    /** Local receive (e.g. an offer accepted with local funds): credits the ledger, history row incoming. */
    public static synchronized Entry credit(int account, long amountNanos, long userId, String name, String comment) {
        if (amountNanos <= 0) return null;
        long balance = getSignedBalance(account);
        // Same balance cap as topUp: an unchecked credit (e.g. a merged
        // transfer amount from shared state) could push the stored
        // balance past the cap or overflow long into a negative number.
        // balance > cap - amount cannot overflow for amount > 0, and a
        // passing credit lands at or below the cap.
        if (balance > MAX_BALANCE_NANOS - amountNanos) return null;
        Entry entry = new Entry();
        entry.topUp = true;
        entry.kind = KIND_RECEIVE;
        entry.amountNanos = amountNanos;
        entry.date = (int) (System.currentTimeMillis() / 1000L);
        entry.userId = userId;
        entry.name = name;
        entry.address = userId != 0 ? localAddressForUser(account, userId) : null;
        entry.comment = comment;
        if (!commit(account, balance + amountNanos, entry)) return null;
        return entry;
    }

    private static Entry debit(int account, long chainNanos, long amountNanos, String kind, long userId,
                               String name, String address, String domain, String comment) {
        if (amountNanos <= 0) return null;
        if (amountNanos > mergedBalance(account, chainNanos)) return null;
        long balance = getSignedBalance(account);
        Entry entry = new Entry();
        entry.topUp = false;
        entry.kind = kind;
        entry.amountNanos = amountNanos;
        entry.date = (int) (System.currentTimeMillis() / 1000);
        entry.userId = userId;
        entry.name = name;
        entry.address = TextUtils.isEmpty(address) && userId != 0
                ? localAddressForUser(account, userId) : address;
        entry.domain = domain;
        entry.comment = comment;
        return commit(account, balance - amountNanos, entry) ? entry : null;
    }

    private static boolean commit(int account, long newBalance, Entry entry) {
        SharedPreferences prefs = prefs();
        long uid = uid(account);
        if (prefs == null || uid == 0) return false;
        entry.id = LOCAL_ID_PREFIX + entry.date + ":" + System.nanoTime();
        ArrayList<Entry> entries = readEntries(prefs, uid);
        entries.add(0, entry);
        while (entries.size() > MAX_ENTRIES) entries.remove(entries.size() - 1);
        JSONArray array = new JSONArray();
        for (Entry e : entries) {
            try {
                JSONObject object = new JSONObject();
                object.put("id", e.id);
                object.put("topUp", e.topUp);
                object.put("kind", e.kind == null ? (e.topUp ? KIND_TOP_UP : KIND_SEND) : e.kind);
                object.put("amount", e.amountNanos);
                object.put("date", e.date);
                object.put("userId", e.userId);
                object.put("name", e.name == null ? "" : e.name);
                object.put("address", e.address == null ? "" : e.address);
                object.put("domain", e.domain == null ? "" : e.domain);
                object.put("comment", e.comment == null ? "" : e.comment);
                array.put(object);
            } catch (Throwable ignored) {
            }
        }
        boolean ok = prefs.edit()
                .putLong(uid + "_balance", newBalance)
                .putString(uid + "_entries", array.toString())
                .commit();
        if (ok) {
            cachedBalanceUid = uid;
            cachedBalance = newBalance;
            balanceCached = true;
            cachedEntriesUid = uid;
            cachedEntries = entries;
        }
        return ok;
    }

    public static synchronized ArrayList<Entry> entries(int account) {
        long uid = uid(account);
        if (uid == 0) return new ArrayList<>();
        if (cachedEntries != null && cachedEntriesUid == uid) {
            return new ArrayList<>(cachedEntries);
        }
        SharedPreferences prefs = prefs();
        if (prefs == null) return new ArrayList<>();
        ArrayList<Entry> entries = readEntries(prefs, uid);
        // Only the entries key moves; the balance cache keeps its own
        // uid, so reading another account's history can never re-key
        // this account's cached balance onto that account.
        cachedEntriesUid = uid;
        cachedEntries = entries;
        return new ArrayList<>(entries);
    }

    private static ArrayList<Entry> readEntries(SharedPreferences prefs, long uid) {
        ArrayList<Entry> entries = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(uid + "_entries", "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) continue;
                Entry entry = new Entry();
                entry.id = object.optString("id");
                entry.topUp = object.optBoolean("topUp");
                entry.kind = emptyToNull(object.optString("kind"));
                entry.amountNanos = object.optLong("amount");
                entry.date = object.optInt("date");
                entry.userId = object.optLong("userId");
                entry.name = emptyToNull(object.optString("name"));
                entry.address = emptyToNull(object.optString("address"));
                entry.domain = emptyToNull(object.optString("domain"));
                entry.comment = emptyToNull(object.optString("comment"));
                if (entry.amountNanos > 0 && !TextUtils.isEmpty(entry.id)) entries.add(entry);
            }
        } catch (Throwable ignored) {
        }
        return entries;
    }

    private static String emptyToNull(String value) {
        return TextUtils.isEmpty(value) ? null : value;
    }

    /**
     * Display address for a recipient with no official wallet address on
     * record (WALLET_USER_UNAVAILABLE): a deterministic, official-format
     * non-bounceable mainnet friendly address (tag 0x51 + workchain 0 +
     * SHA-256 of this account + recipient + CRC16-XMODEM, base64url, 48
     * chars) so the chat card and the detail sheet show the same address row
     * an official transfer shows. It is derived locally, is not the
     * recipient's real wallet, and is never used to sign or send anything.
     */
    public static String localAddressForUser(int account, long userId) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(("huanghun-local-wallet:" + uid(account) + ":" + userId)
                            .getBytes("UTF-8"));
            byte[] raw = new byte[36];
            raw[0] = 0x51;
            raw[1] = 0;
            System.arraycopy(hash, 0, raw, 2, 32);
            int crc = 0;
            for (int i = 0; i < 34; i++) {
                crc ^= (raw[i] & 0xFF) << 8;
                for (int bit = 0; bit < 8; bit++) {
                    crc = (crc & 0x8000) != 0 ? (crc << 1) ^ 0x1021 : crc << 1;
                    crc &= 0xFFFF;
                }
            }
            raw[34] = (byte) (crc >> 8);
            raw[35] = (byte) crc;
            return android.util.Base64.encodeToString(raw,
                    android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isLocal(TL_wallet.walletTransaction transaction) {
        return transaction != null && transaction.id != null && transaction.id.startsWith(LOCAL_ID_PREFIX);
    }

    /**
     * The history row for an entry, in the official transaction shape so the
     * wallet history, the detail sheet and the send landing animation render
     * it exactly like an official row. It carries no tx hash and is never
     * merged into GramWallet's server history: WalletActivity mixes these in
     * at display time only.
     */
    public static TL_wallet.walletTransaction toTransaction(Entry entry) {
        TL_wallet.walletTransaction transaction = new TL_wallet.walletTransaction();
        transaction.id = entry.id;
        transaction.incoming = entry.topUp;
        transaction.amount = entry.amountNanos;
        transaction.fee = 0;
        transaction.date = entry.date;
        transaction.comment = entry.comment;
        transaction.comment_encrypted = false;
        if (entry.topUp && !KIND_RECEIVE.equals(entry.kind)) {
            TL_wallet.walletTransactionPeerOnramp peer = new TL_wallet.walletTransactionPeerOnramp();
            peer.provider_name = LocaleController.getString(R.string.WalletLocalTopUp);
            transaction.peer = peer;
        } else if (KIND_PURCHASE.equals(entry.kind) && entry.userId == 0) {
            // A local gift purchase: the official gift peer, so history and the
            // detail sheet render it like an official gift payment.
            TL_wallet.walletTransactionPeerTelegramGift peer = new TL_wallet.walletTransactionPeerTelegramGift();
            peer.own_profile = true;
            transaction.peer = peer;
        } else if (entry.userId != 0) {
            TL_wallet.walletTransactionPeerUser peer = new TL_wallet.walletTransactionPeerUser();
            peer.user_id = entry.userId;
            peer.address = entry.address;
            peer.domain = entry.domain;
            transaction.peer = peer;
        } else {
            TL_wallet.walletTransactionPeerAddress peer = new TL_wallet.walletTransactionPeerAddress();
            peer.address = entry.address;
            peer.domain = entry.domain;
            transaction.peer = peer;
        }
        return transaction;
    }

    public static ArrayList<TL_wallet.walletTransaction> transactions(int account) {
        ArrayList<TL_wallet.walletTransaction> result = new ArrayList<>();
        for (Entry entry : entries(account)) {
            // Entries recorded before the address fill: derive the same
            // deterministic display address so their detail sheet matches.
            if (TextUtils.isEmpty(entry.address) && entry.userId != 0) {
                entry.address = localAddressForUser(account, entry.userId);
            }
            result.add(toTransaction(entry));
        }
        return result;
    }
}
