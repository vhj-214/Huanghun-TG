package tw.nekomimi.nekogram.helpers;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import android.util.Base64;

import java.util.ArrayList;

/**
 * Local overlay for Premium custom-emoji entities.
 *
 * Local Premium is display-only: Telegram's servers do not record the
 * account as Premium, so a message sent with custom-emoji entities comes
 * back (send acknowledgement, history reload, other device) with those
 * entities stripped to the plain fallback emoji. The sender therefore
 * freezes the entities into the message's local custom params (see
 * MessageCustomParamsHelper) and, for a private-chat recipient, merges a
 * record into the recipient's Huanghun public state through the existing
 * giftRecords channel so the recipient's Huanghun client can restore the
 * same entities on the message it received. Official clients and the
 * Telegram servers are untouched.
 */
public final class HuanghunCustomEmojiHelper {

    public static final String RECORD_TYPE = "customEmoji";
    private static final String PREFS = "huanghun_custom_emoji_records";
    private static final int MAX_RECORDS_PER_DIALOG = 500;
    // Recipient matching: the record carries the sender-side send time;
    // the server stamps the recipient copy within a few seconds of it.
    private static final int MATCH_DATE_WINDOW_SEC = 300;

    private static final java.util.Set<String> RECORD_KEYS =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static volatile boolean recordKeysLoaded;
    // Parsed records per dialog key. apply() runs in every MessageObject
    // constructor; re-parsing up to 500 JSON records per message made
    // history loads O(messages x records). storeRecord is the only
    // writer and refreshes this cache, so apply() never re-reads prefs
    // once a dialog's records are loaded.
    private static final java.util.concurrent.ConcurrentHashMap<String, JSONArray>
            RECORDS_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    // Text -> records index per dialog key, built lazily from
    // RECORDS_CACHE and dropped by storeRecord (the only writer).
    // Without it, every message constructed in a dialog with records
    // linearly scanned up to 500 records comparing text, so a backlog
    // in such a private chat cost O(messages x records).
    private static final java.util.concurrent.ConcurrentHashMap<String,
            java.util.HashMap<String, java.util.ArrayList<JSONObject>>>
            RECORDS_BY_TEXT = new java.util.concurrent.ConcurrentHashMap<>();
    // Batch store (public-state catch-up): many records landing at once
    // each paid a full JSONArray parse + serialize + synchronous commit
    // on the UI thread. Inside a batch, records mutate the cached array
    // and endBatch writes every dirty dialog in one commit. Callers must
    // only mark records seen after endBatch, preserving durability order.
    private static int batchDepth;
    private static final java.util.HashSet<String> batchDirtyKeys =
            new java.util.HashSet<>();

    public static synchronized void beginBatch() {
        batchDepth++;
    }

    public static synchronized void endBatch() {
        if (--batchDepth > 0) {
            return;
        }
        batchDepth = 0;
        if (batchDirtyKeys.isEmpty()) {
            return;
        }
        try {
            SharedPreferences.Editor editor = prefs().edit();
            for (String key : batchDirtyKeys) {
                JSONArray records = RECORDS_CACHE.get(key);
                if (records != null) {
                    editor.putString(key, records.toString());
                }
            }
            editor.commit();
        } catch (Throwable e) {
            FileLog.e(e);
        }
        batchDirtyKeys.clear();
    }

    private HuanghunCustomEmojiHelper() {
    }

    private static boolean hasRecords(String key) {
        if (!recordKeysLoaded) {
            synchronized (HuanghunCustomEmojiHelper.class) {
                if (!recordKeysLoaded) {
                    for (String existing : prefs().getAll().keySet()) {
                        if (!existing.startsWith("pack")) {
                            RECORD_KEYS.add(existing);
                        }
                    }
                    recordKeysLoaded = true;
                }
            }
        }
        return RECORD_KEYS.contains(key);
    }

    // ---- Locally added Premium emoji packs ----
    // Adding a pack sends installStickerSet, but the server does not
    // record it for a local-Premium account: the next sticker-list load
    // overwrites the local list with the server list and the pack (and
    // its keyboard tab) disappears. Remember the full set locally and
    // merge it back into every loaded emoji-pack list.

    private static String packIndexKey(long uid) {
        return "packs_" + uid;
    }

    public static void rememberLocalEmojiPack(int account,
                                              TLRPC.TL_messages_stickerSet set) {
        if (set == null || set.set == null || !set.set.emojis) {
            return;
        }
        try {
            long uid = UserConfig.getInstance(account).getClientUserId();
            if (uid <= 0) {
                return;
            }
            NativeByteBuffer buffer = new NativeByteBuffer(set.getObjectSize());
            set.serializeToStream(buffer);
            byte[] bytes = new byte[buffer.position()];
            java.nio.ByteBuffer duplicate = buffer.buffer.duplicate();
            duplicate.position(0);
            duplicate.get(bytes);
            String encoded = Base64.encodeToString(bytes, Base64.NO_WRAP);
            buffer.reuse();
            SharedPreferences prefs = prefs();
            JSONArray index;
            try {
                index = new JSONArray(prefs.getString(packIndexKey(uid), "[]"));
            } catch (Throwable e) {
                index = new JSONArray();
            }
            boolean known = false;
            for (int i = 0; i < index.length(); i++) {
                if (index.optLong(i) == set.set.id) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                index.put(set.set.id);
            }
            prefs.edit()
                    .putString(packIndexKey(uid), index.toString())
                    .putString("pack_" + uid + "_" + set.set.id, encoded)
                    .apply();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void forgetLocalEmojiPack(int account, long setId) {
        try {
            long uid = UserConfig.getInstance(account).getClientUserId();
            if (uid <= 0 || setId == 0) {
                return;
            }
            SharedPreferences prefs = prefs();
            JSONArray index;
            try {
                index = new JSONArray(prefs.getString(packIndexKey(uid), "[]"));
            } catch (Throwable e) {
                index = new JSONArray();
            }
            JSONArray kept = new JSONArray();
            for (int i = 0; i < index.length(); i++) {
                if (index.optLong(i) != setId) {
                    kept.put(index.optLong(i));
                }
            }
            prefs.edit()
                    .putString(packIndexKey(uid), kept.toString())
                    .remove("pack_" + uid + "_" + setId)
                    .apply();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static ArrayList<TLRPC.TL_messages_stickerSet> loadLocalEmojiPacks(
            int account) {
        ArrayList<TLRPC.TL_messages_stickerSet> result = new ArrayList<>();
        try {
            long uid = UserConfig.getInstance(account).getClientUserId();
            if (uid <= 0) {
                return result;
            }
            SharedPreferences prefs = prefs();
            JSONArray index = new JSONArray(
                    prefs.getString(packIndexKey(uid), "[]"));
            for (int i = 0; i < index.length(); i++) {
                String encoded = prefs.getString(
                        "pack_" + uid + "_" + index.optLong(i), null);
                if (TextUtils.isEmpty(encoded)) {
                    continue;
                }
                byte[] bytes = Base64.decode(encoded, Base64.NO_WRAP);
                NativeByteBuffer buffer = new NativeByteBuffer(bytes.length);
                buffer.writeBytes(bytes);
                buffer.rewind();
                TLRPC.TL_messages_stickerSet set =
                        TLRPC.TL_messages_stickerSet.TLdeserialize(
                                buffer, buffer.readInt32(false), false);
                buffer.reuse();
                if (set != null && set.set != null) {
                    set.set.archived = false;
                    result.add(set);
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return result;
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Encodes custom-emoji entities as "offset,length,documentId;...". */
    public static String encode(ArrayList<TLRPC.MessageEntity> entities) {
        if (entities == null || entities.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (TLRPC.MessageEntity entity : entities) {
            if (entity instanceof TLRPC.TL_messageEntityCustomEmoji) {
                long documentId = ((TLRPC.TL_messageEntityCustomEmoji) entity).document_id;
                if (documentId == 0 || entity.length <= 0 || entity.offset < 0) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append(';');
                }
                sb.append(entity.offset).append(',')
                        .append(entity.length).append(',')
                        .append(documentId);
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /**
     * Merges encoded custom-emoji entities back into a message whose
     * server copy lost them. Existing entities at the same offset win,
     * so a real Premium account's server entities are never duplicated.
     */
    public static int applyEncoded(TLRPC.Message message, String encoded) {
        if (message == null || TextUtils.isEmpty(encoded)
                || TextUtils.isEmpty(message.message)) {
            return 0;
        }
        int added = 0;
        if (message.entities == null) {
            message.entities = new ArrayList<>();
        }
        for (String part : encoded.split(";")) {
            String[] fields = part.split(",");
            if (fields.length != 3) {
                continue;
            }
            try {
                int offset = Integer.parseInt(fields[0]);
                int length = Integer.parseInt(fields[1]);
                long documentId = Long.parseLong(fields[2]);
                if (documentId == 0 || length <= 0 || offset < 0
                        || offset + length > message.message.length()) {
                    continue;
                }
                boolean exists = false;
                for (TLRPC.MessageEntity entity : message.entities) {
                    if (entity instanceof TLRPC.TL_messageEntityCustomEmoji
                            && entity.offset == offset) {
                        exists = true;
                        break;
                    }
                }
                if (!exists) {
                    TLRPC.TL_messageEntityCustomEmoji entity =
                            new TLRPC.TL_messageEntityCustomEmoji();
                    entity.offset = offset;
                    entity.length = length;
                    entity.document_id = documentId;
                    message.entities.add(entity);
                    added++;
                }
            } catch (NumberFormatException ignored) {
                // Skip only the malformed entry.
            }
        }
        if (!message.entities.isEmpty()) {
            message.flags |= TLRPC.MESSAGE_FLAG_HAS_ENTITIES;
        }
        return added;
    }

    /**
     * Sender side: freeze the entities on the outgoing message and, for a
     * private chat, merge a record into the recipient's Huanghun state.
     * Call after dialog_id/date/random_id are set, before the message is
     * stored or sent.
     */
    public static void captureOutgoing(int account, TLRPC.Message message) {
        if (message == null) {
            return;
        }
        try {
            String encoded = encode(message.entities);
            if (encoded == null) {
                return;
            }
            message.huanghunCustomEmojiEntities = encoded;
            long dialogId = message.dialog_id;
            long ownUid = UserConfig.getInstance(account).getClientUserId();
            if (dialogId == 0 || ownUid <= 0) {
                return;
            }
            JSONObject record = new JSONObject();
            // Text/entities in the id: capture runs again after the
            // Pangu rewrite / poll caption assignment, and the corrected
            // record must not be deduped away by the earlier one.
            record.put("id", ownUid + ":emoji:" + message.random_id + ":"
                    + Integer.toHexString((message.message + "|" + encoded).hashCode()));
            record.put("type", RECORD_TYPE);
            record.put("senderId", ownUid);
            record.put("date", message.date > 0 ? message.date
                    : (int) (System.currentTimeMillis() / 1000));
            record.put("text", message.message == null ? "" : message.message);
            record.put("entities", encoded);
            // Own overlay as well as custom params: a history reload can
            // REPLACE the message row and clear custom_params, but this
            // record survives and re-applies in the MessageObject ctor.
            storeRecord(ownUid, dialogId, record);
            // Only a private-chat recipient has a Huanghun state to merge
            // into; groups/channels keep the sender-side local restore.
            if (dialogId > 0 && dialogId != ownUid) {
                CloudSettingsHelper.publishGiftRecordImmediately(
                        account, dialogId, record);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Edit path: re-freeze entities for the edited text. */
    public static void captureEdit(int account, long dialogId, int messageId,
                                   int date, String text,
                                   ArrayList<TLRPC.MessageEntity> entities) {
        try {
            String encoded = encode(entities);
            long ownUid = UserConfig.getInstance(account).getClientUserId();
            if (encoded == null || dialogId == 0 || ownUid <= 0) {
                return;
            }
            JSONObject record = new JSONObject();
            record.put("id", ownUid + ":emoji:edit:" + messageId + ":"
                    + System.currentTimeMillis());
            record.put("type", RECORD_TYPE);
            record.put("senderId", ownUid);
            record.put("date", date > 0 ? date
                    : (int) (System.currentTimeMillis() / 1000));
            record.put("text", text == null ? "" : text);
            record.put("entities", encoded);
            storeRecord(ownUid, dialogId, record);
            if (dialogId > 0 && dialogId != ownUid) {
                CloudSettingsHelper.publishGiftRecordImmediately(
                        account, dialogId, record);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /**
     * Recipient side: a customEmoji record merged into this account's
     * state. Stored per sender dialog; {@link #apply} matches it to the
     * received message by text and send time.
     */
    /** Returns true when a new record was stored (live refresh needed). */
    public static boolean storeIncomingRecord(long targetUid, JSONObject record) {
        if (record == null || targetUid <= 0) {
            return false;
        }
        long senderId = record.optLong("senderId");
        return senderId > 0 && storeRecord(targetUid, senderId, record);
    }

    private static boolean storeRecord(long targetUid, long dialogId,
                                    JSONObject record) {
        if (record == null || targetUid <= 0 || dialogId == 0) {
            return false;
        }
        try {
            String encoded = record.optString("entities", "");
            if (encoded.isEmpty()) {
                return false;
            }
            String key = targetUid + "_" + dialogId;
            SharedPreferences prefs = prefs();
            JSONArray records = RECORDS_CACHE.get(key);
            if (records == null) {
                try {
                    records = new JSONArray(prefs.getString(key, "[]"));
                } catch (Throwable e) {
                    records = new JSONArray();
                }
            }
            String id = record.optString("id", "");
            for (int i = 0; i < records.length(); i++) {
                JSONObject existing = records.optJSONObject(i);
                if (existing != null && id.equals(existing.optString("id", ""))) {
                    RECORD_KEYS.add(key);
                    RECORDS_CACHE.put(key, records);
                    RECORDS_BY_TEXT.remove(key);
                    return false;
                }
            }
            JSONObject stored = new JSONObject();
            stored.put("id", id);
            stored.put("date", record.optInt("date"));
            stored.put("text", record.optString("text", ""));
            stored.put("entities", encoded);
            records.put(stored);
            while (records.length() > MAX_RECORDS_PER_DIALOG) {
                records.remove(0);
            }
            // commit: the seen mark in the caller is durable, so this
            // record must be durable too or process death loses it
            // while the seen mark blocks any re-store. Inside a batch the
            // single endBatch commit provides the same guarantee, as long
            // as the caller marks seen only after endBatch.
            synchronized (HuanghunCustomEmojiHelper.class) {
                if (batchDepth > 0) {
                    batchDirtyKeys.add(key);
                } else {
                    prefs.edit().putString(key, records.toString()).commit();
                }
            }
            RECORD_KEYS.add(key);
            RECORDS_CACHE.put(key, records);
            RECORDS_BY_TEXT.remove(key);
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    /**
     * Restores entities on a received message from records merged into
     * this account's state. Cheap when no records exist for the dialog:
     * one preference lookup. Called from the MessageObject constructor
     * next to the local reaction overlay.
     */
    /** Returns true when entities were restored onto the message. */
    public static boolean apply(TLRPC.Message message, int account) {
        if (message == null || TextUtils.isEmpty(message.message)) {
            return false;
        }
        try {
            long dialogId = MessageObject.getDialogId(message);
            if (dialogId == 0) {
                return false;
            }
            long ownUid = UserConfig.getInstance(account).getClientUserId();
            if (ownUid <= 0) {
                return false;
            }
            String key = ownUid + "_" + dialogId;
            if (!hasRecords(key)) {
                return false;
            }
            JSONArray records = RECORDS_CACHE.get(key);
            if (records == null) {
                String raw = prefs().getString(key, null);
                if (TextUtils.isEmpty(raw)) {
                    return false;
                }
                records = new JSONArray(raw);
                RECORDS_CACHE.put(key, records);
            }
            java.util.HashMap<String, java.util.ArrayList<JSONObject>> byText =
                    RECORDS_BY_TEXT.get(key);
            if (byText == null) {
                byText = new java.util.HashMap<>();
                for (int i = 0; i < records.length(); i++) {
                    JSONObject record = records.optJSONObject(i);
                    if (record != null) {
                        byText.computeIfAbsent(record.optString("text", ""),
                                k -> new java.util.ArrayList<>()).add(record);
                    }
                }
                RECORDS_BY_TEXT.put(key, byText);
            }
            java.util.ArrayList<JSONObject> candidates = byText.get(message.message);
            if (candidates == null) {
                return false;
            }
            JSONObject best = null;
            int bestDelta = Integer.MAX_VALUE;
            for (int i = 0; i < candidates.size(); i++) {
                JSONObject record = candidates.get(i);
                int delta = Math.abs(message.date - record.optInt("date"));
                // Tie goes to the later record: an edit that only swaps
                // the emoji keeps text+date, newest must win.
                if (delta <= MATCH_DATE_WINDOW_SEC && delta <= bestDelta) {
                    best = record;
                    bestDelta = delta;
                }
            }
            return best != null && applyEncoded(message,
                    best.optString("entities", "")) > 0;
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }
}
