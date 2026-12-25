package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.tgnet.TLRPC;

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
 */
public final class LocalGiftedPremium {

    private static final String PREFS = "huanghun_local_gifted_premium";

    private LocalGiftedPremium() {}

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

    /** Records (or extends) the local badge for {@code months} from now. */
    public static synchronized void gift(int account, long recipientId, int months) {
        SharedPreferences prefs = prefs();
        if (prefs == null || recipientId <= 0 || months <= 0) return;
        long now = System.currentTimeMillis() / 1000L;
        long until = Math.max(prefs.getLong(key(account, recipientId), 0), now)
                + months * 30L * 24 * 3600;
        prefs.edit().putLong(key(account, recipientId), until).commit();
        TLRPC.User user = MessagesController.getInstance(account).getUser(recipientId);
        if (user != null) {
            user.premium = true;
        }
        NotificationCenter.getInstance(account)
                .postNotificationName(NotificationCenter.updateInterfaces,
                        MessagesController.UPDATE_MASK_STATUS);
    }

    public static synchronized boolean isGifted(int account, long recipientId) {
        SharedPreferences prefs = prefs();
        if (prefs == null || recipientId <= 0) return false;
        return prefs.getLong(key(account, recipientId), 0) > System.currentTimeMillis() / 1000L;
    }

    /** Stamps the badge onto a user object being put into MessagesController. */
    public static void apply(int account, TLRPC.User user) {
        if (user == null || user.premium || user.bot) return;
        if (isGifted(account, user.id)) {
            user.premium = true;
        }
    }
}
