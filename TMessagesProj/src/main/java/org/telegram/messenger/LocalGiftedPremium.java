package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.tgnet.TLRPC;

import java.util.HashMap;
import java.util.Map;

/**
 * Huanghun local Premium gift badge.
 *
 * Gifting Premium locally records, on this device only and keyed by the
 * gifter's own uid + the recipient's uid, until when the recipient wears a
 * Premium badge here. {@link #apply} stamps {@code user.premium} on the
 * in-memory user object whenever MessagesController puts a user, so every
 * surface that reads the official flag (chat title, profile, dialog list,
 * member lists) shows the badge immediately and after restarts. The
 * recipient's real account is untouched and nothing is sent to the server.
 *
 * Entries are cached in memory after the first load: apply() runs on the
 * putUser hot path (dialog lists, group members, updates), so it must not
 * touch SharedPreferences per user.
 */
public final class LocalGiftedPremium {

    private static final String PREFS = "huanghun_local_gifted_premium";
    private static HashMap<String, Long> cache;

    private LocalGiftedPremium() {}

    /** Drops the in-memory cache after a cloud restore rewrote the prefs. */
    public static synchronized void invalidateCache() {
        cache = null;
    }

    private static SharedPreferences prefs() {
        Context context = ApplicationLoader.applicationContext;
        return context == null ? null : context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(int account, long recipientId) {
        long uid = 0;
        try {
            uid = UserConfig.getInstance(account).getClientUserId();
        } catch (Throwable ignored) {
        }
        return uid + "_" + recipientId;
    }

    private static HashMap<String, Long> cache() {
        if (cache == null) {
            cache = new HashMap<>();
            SharedPreferences prefs = prefs();
            if (prefs != null) {
                for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                    if (entry.getValue() instanceof Long) {
                        cache.put(entry.getKey(), (Long) entry.getValue());
                    }
                }
            }
        }
        return cache;
    }

    /** Records (or extends) the local badge for {@code months} from now. */
    public static synchronized void gift(int account, long recipientId, int months) {
        if (recipientId <= 0 || months <= 0) return;
        String key = key(account, recipientId);
        long now = System.currentTimeMillis() / 1000L;
        Long existing = cache().get(key);
        long until = Math.max(existing != null ? existing : 0, now)
                + months * 30L * 24 * 3600;
        cache.put(key, until);
        SharedPreferences prefs = prefs();
        if (prefs != null) {
            prefs.edit().putLong(key, until).apply();
        }
        TLRPC.User user = MessagesController.getInstance(account).getUser(recipientId);
        if (user != null) {
            user.premium = true;
        }
        NotificationCenter.getInstance(account)
                .postNotificationName(NotificationCenter.updateInterfaces,
                        MessagesController.UPDATE_MASK_STATUS);
        // Immediately publish into recipient public state so the other
        // Huanghun client sees membership without waiting for a backup.
        try {
            tw.nekomimi.nekogram.helpers.CloudSettingsHelper
                    .publishPremiumGiftImmediately(account, recipientId, until * 1000L);
        } catch (Throwable ignored) {
        }
    }

    public static synchronized boolean isGifted(int account, long recipientId) {
        if (recipientId <= 0) return false;
        Long until = cache().get(key(account, recipientId));
        return until != null && until > System.currentTimeMillis() / 1000L;
    }

    /** Stamps the badge onto a user object being put into MessagesController. */
    public static void apply(int account, TLRPC.User user) {
        if (user == null || user.premium || user.bot) return;
        if (isGifted(account, user.id)) {
            user.premium = true;
        }
    }
}
