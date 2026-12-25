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
import java.util.ArrayList;

/**
 * Huanghun local wallet ledger.
 *
 * A purely on-device balance, kept completely apart from the on-chain wallet
 * state: a local top-up credits this ledger, a local send debits it and writes
 * a history entry. Nothing here is signed, broadcast or sent to the recipient;
 * the entries exist only on this device, for this account. The wallet card
 * shows chain + local as one number (see WalletActivity.update), while every
 * official flow keeps reading the chain balance from GramWallet and every
 * local flow reads only this ledger, so the two can never be spent together
 * or confused by the code.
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

    private WalletLocalLedger() {}

    public static final class Entry {
        public String id;
        public boolean topUp;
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

    public static synchronized long getBalance(int account) {
        SharedPreferences prefs = prefs();
        long uid = uid(account);
        if (prefs == null || uid == 0) return 0;
        return Math.max(0, prefs.getLong(uid + "_balance", 0));
    }

    /** Chain + local for display only; saturates instead of overflowing. */
    public static long mergedBalance(int account, long chainNanos) {
        long local = getBalance(account);
        long merged = chainNanos + local;
        return merged < 0 ? Long.MAX_VALUE : merged;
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
        long balance = getBalance(account);
        if (amountNanos > MAX_BALANCE_NANOS - balance) return null;
        Entry entry = new Entry();
        entry.topUp = true;
        entry.amountNanos = amountNanos;
        entry.date = (int) (System.currentTimeMillis() / 1000);
        return commit(account, balance + amountNanos, entry) ? entry : null;
    }

    /** Debits the ledger and records the send; null when the local balance does not cover it. */
    public static synchronized Entry send(int account, long amountNanos, long userId, String name,
                                          String address, String domain, String comment) {
        if (amountNanos <= 0) return null;
        long balance = getBalance(account);
        if (amountNanos > balance) return null;
        Entry entry = new Entry();
        entry.topUp = false;
        entry.amountNanos = amountNanos;
        entry.date = (int) (System.currentTimeMillis() / 1000);
        entry.userId = userId;
        entry.name = name;
        entry.address = address;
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
        return prefs.edit()
                .putLong(uid + "_balance", newBalance)
                .putString(uid + "_entries", array.toString())
                .commit();
    }

    public static synchronized ArrayList<Entry> entries(int account) {
        SharedPreferences prefs = prefs();
        long uid = uid(account);
        if (prefs == null || uid == 0) return new ArrayList<>();
        return readEntries(prefs, uid);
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

    public static boolean isLocal(TL_wallet.walletTransaction transaction) {
        return transaction != null && transaction.id != null && transaction.id.startsWith(LOCAL_ID_PREFIX);
    }

    /**
     * The history row for an entry, in the official transaction shape so the
     * wallet history, the detail sheet and the send landing animation render
     * it exactly like an official row. It carries no tx hash and is never
     * merged into GramWallet's server history: WalletActivity mixes these in
     * at display time only, and the sheet labels it as a local record.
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
        if (entry.topUp) {
            TL_wallet.walletTransactionPeerOnramp peer = new TL_wallet.walletTransactionPeerOnramp();
            peer.provider_name = LocaleController.getString(R.string.WalletLocalTopUp);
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
        for (Entry entry : entries(account)) result.add(toTransaction(entry));
        return result;
    }
}
