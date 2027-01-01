package xyz.nextalone.nagram.helper;

import android.content.SharedPreferences;

import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

import xyz.nextalone.nagram.NaConfig;

/** Local-only message text/date overrides. Never sends an edit request to Telegram. */
public final class LocalMessageOverrideHelper {
    private static final String TEXT_PREFIX = "localMessageText_";
    private static final String DATE_PREFIX = "localMessageDate_";

    // Dialogs that have any override. apply() runs in every
    // MessageObject constructor; without this gate every message paid
    // two key builds + two synchronized prefs lookups even when the
    // user never used local overrides.
    private static final java.util.Set<Long> OVERRIDE_DIALOGS =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static volatile boolean overrideDialogsLoaded;

    private LocalMessageOverrideHelper() { }

    private static boolean hasOverrideDialog(long dialogId) {
        if (!overrideDialogsLoaded) {
            synchronized (LocalMessageOverrideHelper.class) {
                if (!overrideDialogsLoaded) {
                    for (String key : NaConfig.getPreferences().getAll().keySet()) {
                        String rest = null;
                        if (key.startsWith(TEXT_PREFIX)) {
                            rest = key.substring(TEXT_PREFIX.length());
                        } else if (key.startsWith(DATE_PREFIX)) {
                            rest = key.substring(DATE_PREFIX.length());
                        }
                        if (rest != null) {
                            // account_dialogId_messageId
                            int first = rest.indexOf('_');
                            int last = rest.lastIndexOf('_');
                            if (first > 0 && last > first) {
                                try {
                                    OVERRIDE_DIALOGS.add(Long.parseLong(
                                            rest.substring(first + 1, last)));
                                } catch (NumberFormatException ignored) {
                                }
                            }
                        }
                    }
                    overrideDialogsLoaded = true;
                }
            }
        }
        return OVERRIDE_DIALOGS.contains(dialogId);
    }

    private static String key(String prefix, int account, long dialogId, int messageId) {
        return prefix + account + "_" + dialogId + "_" + messageId;
    }

    public static String getText(int account, long dialogId, int messageId) {
        return NaConfig.getPreferences().getString(key(TEXT_PREFIX, account, dialogId, messageId), null);
    }

    public static int getDate(int account, long dialogId, int messageId, int fallback) {
        return NaConfig.getPreferences().getInt(key(DATE_PREFIX, account, dialogId, messageId), fallback);
    }

    public static void setText(int account, long dialogId, int messageId, String text) {
        SharedPreferences.Editor editor = NaConfig.getPreferences().edit();
        String key = key(TEXT_PREFIX, account, dialogId, messageId);
        if (text == null) editor.remove(key); else editor.putString(key, text);
        OVERRIDE_DIALOGS.add(dialogId);
        editor.apply();
    }

    public static void setDate(int account, long dialogId, int messageId, int date) {
        NaConfig.getPreferences().edit().putInt(key(DATE_PREFIX, account, dialogId, messageId), date).apply();
        OVERRIDE_DIALOGS.add(dialogId);
    }

    public static void apply(TLRPC.Message message, int account) {
        if (message == null || message.id == 0) return;
        long dialogId = MessageObject.getDialogId(message);
        if (!hasOverrideDialog(dialogId)) return;
        String text = getText(account, dialogId, message.id);
        if (text != null) message.message = text;
        message.date = getDate(account, dialogId, message.id, message.date);
    }
}
