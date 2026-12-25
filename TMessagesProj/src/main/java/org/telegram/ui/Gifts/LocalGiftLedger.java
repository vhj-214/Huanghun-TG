package org.telegram.ui.Gifts;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

/**
 * Huanghun local gift record.
 *
 * Every local gift action (star gift sent, Premium gifted, sold-out
 * collectible bought locally) is written here, on this device only, keyed by
 * the sender's own user id. The gift itself is mounted through
 * LocalProfileGiftHelper so it shows in the profile gifts area exactly like
 * an official one; this ledger is the sender-side history of what was given,
 * to whom, for how many local Stars, and when. Nothing is sent to the
 * recipient and no server payment is made.
 */
public final class LocalGiftLedger {

    public static final String TYPE_STAR_GIFT = "star_gift";
    public static final String TYPE_PREMIUM = "premium";
    public static final String TYPE_LOCAL_BUY = "local_buy";

    private static final String PREFS = "huanghun_local_gifts";
    private static final int MAX_ENTRIES = 200;

    private LocalGiftLedger() {}

    public static final class Entry {
        public String type;
        public long dialogId;
        public String name;
        public long giftId;
        public String title;
        public int months;
        public long stars;
        public int date;
        public boolean anonymous;
        public String message;
    }

    private static SharedPreferences prefs() {
        Context context = ApplicationLoader.applicationContext;
        return context == null ? null : context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static long uid(int account) {
        try {
            TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
            return user != null ? user.id : UserConfig.getInstance(account).getClientUserId();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static synchronized void record(int account, String type, long dialogId, String name,
                                           long giftId, String title, int months, long stars,
                                           boolean anonymous, String message) {
        SharedPreferences prefs = prefs();
        long uid = uid(account);
        if (prefs == null || uid == 0) return;
        Entry entry = new Entry();
        entry.type = type;
        entry.dialogId = dialogId;
        entry.name = name;
        entry.giftId = giftId;
        entry.title = title;
        entry.months = months;
        entry.stars = stars;
        entry.date = (int) (System.currentTimeMillis() / 1000);
        entry.anonymous = anonymous;
        entry.message = message;
        ArrayList<Entry> entries = read(prefs, uid);
        entries.add(0, entry);
        while (entries.size() > MAX_ENTRIES) entries.remove(entries.size() - 1);
        JSONArray array = new JSONArray();
        for (Entry e : entries) {
            try {
                JSONObject object = new JSONObject();
                object.put("type", e.type);
                object.put("dialogId", e.dialogId);
                object.put("name", e.name == null ? "" : e.name);
                object.put("giftId", e.giftId);
                object.put("title", e.title == null ? "" : e.title);
                object.put("months", e.months);
                object.put("stars", e.stars);
                object.put("date", e.date);
                object.put("anonymous", e.anonymous);
                object.put("message", e.message == null ? "" : e.message);
                array.put(object);
            } catch (Throwable ignored) {
            }
        }
        prefs.edit().putString(uid + "_entries", array.toString()).apply();
    }

    public static synchronized ArrayList<Entry> entries(int account) {
        SharedPreferences prefs = prefs();
        long uid = uid(account);
        if (prefs == null || uid == 0) return new ArrayList<>();
        return read(prefs, uid);
    }

    private static ArrayList<Entry> read(SharedPreferences prefs, long uid) {
        ArrayList<Entry> entries = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(uid + "_entries", "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) continue;
                Entry entry = new Entry();
                entry.type = object.optString("type");
                entry.dialogId = object.optLong("dialogId");
                entry.name = emptyToNull(object.optString("name"));
                entry.giftId = object.optLong("giftId");
                entry.title = emptyToNull(object.optString("title"));
                entry.months = object.optInt("months");
                entry.stars = object.optLong("stars");
                entry.date = object.optInt("date");
                entry.anonymous = object.optBoolean("anonymous");
                entry.message = emptyToNull(object.optString("message"));
                entries.add(entry);
            }
        } catch (Throwable ignored) {
        }
        return entries;
    }

    private static String emptyToNull(String value) {
        return TextUtils.isEmpty(value) ? null : value;
    }

    /** Local Stars price of a Premium gift tier when the server gave no Stars option. */
    public static long premiumStarsPrice(int months, long serverStarsPrice) {
        if (serverStarsPrice > 0) return serverStarsPrice;
        switch (months) {
            case 3: return 1000;
            case 6: return 1500;
            case 12: return 2500;
            default: return Math.max(1, months) * 350L;
        }
    }
}
