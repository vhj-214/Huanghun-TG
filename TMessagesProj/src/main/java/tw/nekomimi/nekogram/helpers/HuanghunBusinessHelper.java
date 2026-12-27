package tw.nekomimi.nekogram.helpers;

import android.content.Context;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;

/**
 * Local business hours / location (official-style display, Huanghun data).
 *
 * <p>Stored per Telegram uid in {@code nkmrcfg} under
 * {@code huanghun_business_<uid>}: that file is listened to for auto
 * sync and included in the private per-account cloud backup, so edits
 * upload with the backup like every other Huanghun setting. The same
 * JSON is published in the shared public state (see
 * {@link CloudSettingsHelper#buildPublicState}) so other Huanghun
 * clients/accounts see it in real time. Nothing is written to
 * Telegram's servers; official clients never see it.
 */
public final class HuanghunBusinessHelper {

    private HuanghunBusinessHelper() {
    }

    private static String key(long uid) {
        return "huanghun_business_" + uid;
    }

    /** Local JSON for own uid, or null when never set / cleared. */
    public static JSONObject getLocalJson(long uid) {
        if (uid <= 0 || ApplicationLoader.applicationContext == null) return null;
        try {
            String raw = ApplicationLoader.applicationContext
                    .getSharedPreferences("nkmrcfg", Context.MODE_PRIVATE)
                    .getString(key(uid), null);
            if (TextUtils.isEmpty(raw)) return null;
            JSONObject json = new JSONObject(raw);
            return isEmpty(json) ? null : json;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    public static boolean isEmpty(JSONObject json) {
        if (json == null) return true;
        JSONArray weekly = json.optJSONArray("weekly");
        boolean hasHours = weekly != null && weekly.length() > 0;
        boolean hasLocation = !TextUtils.isEmpty(json.optString("location", ""));
        return !hasHours && !hasLocation;
    }

    private static JSONObject loadOrNew(long uid) {
        JSONObject json = getLocalJson(uid);
        return json != null ? json : new JSONObject();
    }

    private static void save(long uid, JSONObject json) {
        try {
            json.put("updatedAt", System.currentTimeMillis());
            ApplicationLoader.applicationContext
                    .getSharedPreferences("nkmrcfg", Context.MODE_PRIVATE)
                    .edit().putString(key(uid), json.toString()).apply();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Save local hours (null clears), then publish shared state now. */
    public static void saveHours(int account, long uid,
                                 TL_account.TL_businessWorkHours hours) {
        try {
            JSONObject json = loadOrNew(uid);
            if (hours == null || hours.weekly_open == null || hours.weekly_open.isEmpty()) {
                json.remove("weekly");
                json.remove("timezone");
            } else {
                json.put("timezone", hours.timezone_id == null ? "" : hours.timezone_id);
                JSONArray weekly = new JSONArray();
                for (TL_account.TL_businessWeeklyOpen period : hours.weekly_open) {
                    JSONArray pair = new JSONArray();
                    pair.put(period.start_minute);
                    pair.put(period.end_minute);
                    weekly.put(pair);
                }
                json.put("weekly", weekly);
            }
            save(uid, json);
            CloudSettingsHelper.getInstance().publishPublicState(account);
            HuanghunPublicStateHelper.refreshLocalAccount(account);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Save local location (null clears), then publish shared state now. */
    public static void saveLocation(int account, long uid,
                                    TLRPC.TL_businessLocation location) {
        try {
            JSONObject json = loadOrNew(uid);
            if (location == null || TextUtils.isEmpty(location.address)) {
                json.remove("location");
                json.remove("lat");
                json.remove("lon");
            } else {
                json.put("location", location.address);
                if (location.geo_point != null
                        && !(location.geo_point instanceof TLRPC.TL_geoPointEmpty)) {
                    json.put("lat", location.geo_point.lat);
                    json.put("lon", location.geo_point._long);
                } else {
                    json.remove("lat");
                    json.remove("lon");
                }
            }
            save(uid, json);
            CloudSettingsHelper.getInstance().publishPublicState(account);
            HuanghunPublicStateHelper.refreshLocalAccount(account);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static TL_account.TL_businessWorkHours hoursFromJson(JSONObject json) {
        if (json == null) return null;
        JSONArray weekly = json.optJSONArray("weekly");
        if (weekly == null || weekly.length() == 0) return null;
        TL_account.TL_businessWorkHours hours = new TL_account.TL_businessWorkHours();
        hours.timezone_id = json.optString("timezone", "");
        for (int i = 0; i < weekly.length(); i++) {
            JSONArray pair = weekly.optJSONArray(i);
            if (pair == null || pair.length() < 2) continue;
            TL_account.TL_businessWeeklyOpen period = new TL_account.TL_businessWeeklyOpen();
            period.start_minute = pair.optInt(0);
            period.end_minute = pair.optInt(1);
            if (period.end_minute > period.start_minute) {
                hours.weekly_open.add(period);
            }
        }
        return hours.weekly_open.isEmpty() ? null : hours;
    }

    public static TLRPC.TL_businessLocation locationFromJson(JSONObject json) {
        if (json == null) return null;
        String address = json.optString("location", "");
        if (TextUtils.isEmpty(address)) return null;
        TLRPC.TL_businessLocation location = new TLRPC.TL_businessLocation();
        location.address = address;
        if (json.has("lat") && json.has("lon")) {
            TLRPC.TL_geoPoint geo = new TLRPC.TL_geoPoint();
            geo.lat = json.optDouble("lat");
            geo._long = json.optDouble("lon");
            location.geo_point = geo;
            location.flags |= 1;
        }
        return location;
    }

    /**
     * Effective hours to display: local edit wins, then shared published
     * state, then the official server value.
     */
    public static TL_account.TL_businessWorkHours effectiveHours(
            long uid, TL_account.TL_businessWorkHours official) {
        TL_account.TL_businessWorkHours local = hoursFromJson(getLocalJson(uid));
        if (local != null) return local;
        HuanghunPublicStateHelper.State shared = HuanghunPublicStateHelper.getCached(uid);
        if (shared != null && shared.businessHours != null) return shared.businessHours;
        return official;
    }

    public static TLRPC.TL_businessLocation effectiveLocation(
            long uid, TLRPC.TL_businessLocation official) {
        TLRPC.TL_businessLocation local = locationFromJson(getLocalJson(uid));
        if (local != null) return local;
        HuanghunPublicStateHelper.State shared = HuanghunPublicStateHelper.getCached(uid);
        if (shared != null && shared.businessLocation != null) return shared.businessLocation;
        return official;
    }

    public static boolean hasLocalHours(long uid) {
        return hoursFromJson(getLocalJson(uid)) != null;
    }

    public static boolean hasLocalLocation(long uid) {
        return locationFromJson(getLocalJson(uid)) != null;
    }
}
