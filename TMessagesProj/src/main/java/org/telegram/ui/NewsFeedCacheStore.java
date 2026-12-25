package org.telegram.ui;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_feed;

import java.io.File;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * [NEWS-CACHE] Huanghun domain-local equivalent of the official
 * MessagesStorage news_feed_messages / news_feed_state cache (13.4.6).
 *
 * Huanghun's MessagesStorage does not expose putNewsFeedCache /
 * getNewsFeedCache / updateNewsFeedState yet, and this domain may not edit
 * that shared host file, so the same schema and semantics live here in a
 * per-account database file under the app's private files directory:
 *
 *   news_feed_messages(feed_type, pos, uid, mid, date, data)
 *   news_feed_state(feed_type, offset_pos, read_pos, updated_at, owner_id)
 *   news_feed_peers(feed_type, kind, peer_id, data)   -- users/chats of the
 *        cached posts, which the official store reloads from its users/chats
 *        tables; here they are serialized alongside the posts instead.
 *
 * owner_id guards the account slot: if the slot is later used by another
 * user (logout / account switch), a mismatched cache is discarded and
 * deleted rather than shown. All work runs on one serial background thread;
 * callbacks are delivered on the UI thread. Every failure is logged and
 * degrades to "no cache" -- the feed then loads from the network as before.
 *
 * If the coordinator later adds the official MessagesStorage methods, the
 * three call sites in NewsActivity can switch back and this file can go.
 */
public final class NewsFeedCacheStore {

    public static final class Cache {
        public final ArrayList<TLRPC.Message> messages = new ArrayList<>();
        public final ArrayList<TLRPC.User> users = new ArrayList<>();
        public final ArrayList<TLRPC.Chat> chats = new ArrayList<>();
        public TL_feed.FeedPosition offset;
        public TL_feed.FeedPosition readPosition;
        public long updatedAt;
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "NewsFeedCacheStore");
        thread.setDaemon(true);
        return thread;
    });

    private NewsFeedCacheStore() {
    }

    public static void put(int account, long ownerId, int feedType,
                           ArrayList<TLRPC.Message> messages,
                           ArrayList<TLRPC.User> users,
                           ArrayList<TLRPC.Chat> chats,
                           TL_feed.FeedPosition offset,
                           TL_feed.FeedPosition readPosition) {
        if (messages == null) {
            return;
        }
        final ArrayList<TLRPC.Message> copy = new ArrayList<>(messages);
        final ArrayList<TLRPC.User> usersCopy = users != null ? new ArrayList<>(users) : new ArrayList<>();
        final ArrayList<TLRPC.Chat> chatsCopy = chats != null ? new ArrayList<>(chats) : new ArrayList<>();
        EXECUTOR.execute(() -> {
            SQLiteDatabase db = null;
            try {
                db = open(account);
                if (db == null) {
                    return;
                }
                db.beginTransaction();
                try {
                    db.delete("news_feed_messages", "feed_type = ?", new String[]{String.valueOf(feedType)});
                    db.delete("news_feed_peers", "feed_type = ?", new String[]{String.valueOf(feedType)});
                    for (int i = 0; i < copy.size(); i++) {
                        TLRPC.Message message = copy.get(i);
                        if (message == null || message.peer_id == null) {
                            continue;
                        }
                        ContentValues values = new ContentValues();
                        values.put("feed_type", feedType);
                        values.put("pos", i);
                        values.put("uid", MessageObject.getDialogId(message));
                        values.put("mid", message.id);
                        values.put("date", message.date);
                        values.put("data", serialize(message));
                        db.replace("news_feed_messages", null, values);
                    }
                    for (TLRPC.User user : usersCopy) {
                        if (user == null) {
                            continue;
                        }
                        ContentValues values = new ContentValues();
                        values.put("feed_type", feedType);
                        values.put("kind", 0);
                        values.put("peer_id", user.id);
                        values.put("data", serialize(user));
                        db.replace("news_feed_peers", null, values);
                    }
                    for (TLRPC.Chat chat : chatsCopy) {
                        if (chat == null) {
                            continue;
                        }
                        ContentValues values = new ContentValues();
                        values.put("feed_type", feedType);
                        values.put("kind", 1);
                        values.put("peer_id", chat.id);
                        values.put("data", serialize(chat));
                        db.replace("news_feed_peers", null, values);
                    }
                    writeState(db, ownerId, feedType, offset, readPosition);
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                closeQuietly(db);
            }
        });
    }

    public static void updateState(int account, long ownerId, int feedType,
                                   TL_feed.FeedPosition offset,
                                   TL_feed.FeedPosition readPosition) {
        EXECUTOR.execute(() -> {
            SQLiteDatabase db = null;
            try {
                db = open(account);
                if (db == null) {
                    return;
                }
                // A state row for another owner means the slot changed user:
                // drop the cached posts with it.
                if (!ownerMatches(db, ownerId, feedType)) {
                    db.delete("news_feed_messages", "feed_type = ?", new String[]{String.valueOf(feedType)});
                    db.delete("news_feed_peers", "feed_type = ?", new String[]{String.valueOf(feedType)});
                }
                writeState(db, ownerId, feedType, offset, readPosition);
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                closeQuietly(db);
            }
        });
    }

    public static void get(int account, long ownerId, int feedType, Utilities.Callback<Cache> callback) {
        EXECUTOR.execute(() -> {
            Cache cache = new Cache();
            SQLiteDatabase db = null;
            try {
                db = open(account);
                if (db != null) {
                    if (!ownerMatches(db, ownerId, feedType)) {
                        db.delete("news_feed_messages", "feed_type = ?", new String[]{String.valueOf(feedType)});
                        db.delete("news_feed_peers", "feed_type = ?", new String[]{String.valueOf(feedType)});
                        db.delete("news_feed_state", "feed_type = ?", new String[]{String.valueOf(feedType)});
                    } else {
                        readState(db, feedType, cache);
                        readMessages(db, feedType, cache);
                        readPeers(db, feedType, cache);
                    }
                }
            } catch (Exception e) {
                FileLog.e(e);
                cache = new Cache();
            } finally {
                closeQuietly(db);
            }
            final Cache result = cache;
            AndroidUtilities.runOnUIThread(() -> callback.run(result));
        });
    }

    private static void writeState(SQLiteDatabase db, long ownerId, int feedType,
                                   TL_feed.FeedPosition offset,
                                   TL_feed.FeedPosition readPosition) {
        ContentValues values = new ContentValues();
        values.put("feed_type", feedType);
        if (offset != null && offset.peer != null) {
            values.put("offset_pos", serialize(offset));
        } else {
            values.putNull("offset_pos");
        }
        if (readPosition != null && readPosition.peer != null) {
            values.put("read_pos", serialize(readPosition));
        } else {
            values.putNull("read_pos");
        }
        values.put("updated_at", System.currentTimeMillis());
        values.put("owner_id", ownerId);
        db.replace("news_feed_state", null, values);
    }

    /** True when there is no state row yet, or it belongs to this owner. */
    private static boolean ownerMatches(SQLiteDatabase db, long ownerId, int feedType) {
        Cursor cursor = null;
        try {
            cursor = db.query("news_feed_state", new String[]{"owner_id"},
                    "feed_type = ?", new String[]{String.valueOf(feedType)}, null, null, null);
            if (!cursor.moveToFirst()) {
                return true;
            }
            return ownerId != 0 && cursor.getLong(0) == ownerId;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    private static void readState(SQLiteDatabase db, int feedType, Cache cache) {
        Cursor cursor = null;
        try {
            cursor = db.query("news_feed_state", new String[]{"offset_pos", "read_pos", "updated_at"},
                    "feed_type = ?", new String[]{String.valueOf(feedType)}, null, null, null);
            if (cursor.moveToFirst()) {
                byte[] offset = cursor.getBlob(0);
                if (offset != null) {
                    SerializedData data = new SerializedData(offset);
                    cache.offset = TL_feed.FeedPosition.TLdeserialize(data, data.readInt32(false), false);
                }
                byte[] read = cursor.getBlob(1);
                if (read != null) {
                    SerializedData data = new SerializedData(read);
                    cache.readPosition = TL_feed.FeedPosition.TLdeserialize(data, data.readInt32(false), false);
                }
                cache.updatedAt = cursor.getLong(2);
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    private static void readMessages(SQLiteDatabase db, int feedType, Cache cache) {
        Cursor cursor = null;
        try {
            cursor = db.query("news_feed_messages", new String[]{"data"},
                    "feed_type = ?", new String[]{String.valueOf(feedType)}, null, null, "pos ASC");
            while (cursor.moveToNext()) {
                byte[] bytes = cursor.getBlob(0);
                if (bytes == null) {
                    continue;
                }
                try {
                    SerializedData data = new SerializedData(bytes);
                    TLRPC.Message message = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
                    if (message != null && !(message instanceof TLRPC.TL_messageEmpty) && message.peer_id != null) {
                        cache.messages.add(message);
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    private static void readPeers(SQLiteDatabase db, int feedType, Cache cache) {
        Cursor cursor = null;
        try {
            cursor = db.query("news_feed_peers", new String[]{"kind", "data"},
                    "feed_type = ?", new String[]{String.valueOf(feedType)}, null, null, null);
            while (cursor.moveToNext()) {
                byte[] bytes = cursor.getBlob(1);
                if (bytes == null) {
                    continue;
                }
                try {
                    SerializedData data = new SerializedData(bytes);
                    if (cursor.getInt(0) == 0) {
                        TLRPC.User user = TLRPC.User.TLdeserialize(data, data.readInt32(false), false);
                        if (user != null) {
                            cache.users.add(user);
                        }
                    } else {
                        TLRPC.Chat chat = TLRPC.Chat.TLdeserialize(data, data.readInt32(false), false);
                        if (chat != null) {
                            cache.chats.add(chat);
                        }
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    private static byte[] serialize(TLObject object) {
        SerializedData data = new SerializedData(object.getObjectSize());
        object.serializeToStream(data);
        return data.toByteArray();
    }

    private static SQLiteDatabase open(int account) {
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return null;
        }
        File file = new File(context.getFilesDir(), "news_feed_cache_" + account + ".db");
        SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(file, null);
        db.execSQL("CREATE TABLE IF NOT EXISTS news_feed_messages(feed_type INTEGER, pos INTEGER, uid INTEGER, mid INTEGER, date INTEGER, data BLOB, PRIMARY KEY(feed_type, pos));");
        db.execSQL("CREATE TABLE IF NOT EXISTS news_feed_state(feed_type INTEGER PRIMARY KEY, offset_pos BLOB, read_pos BLOB, updated_at INTEGER, owner_id INTEGER);");
        db.execSQL("CREATE TABLE IF NOT EXISTS news_feed_peers(feed_type INTEGER, kind INTEGER, peer_id INTEGER, data BLOB, PRIMARY KEY(feed_type, kind, peer_id));");
        return db;
    }

    private static void closeQuietly(SQLiteDatabase db) {
        if (db != null) {
            try {
                db.close();
            } catch (Exception ignore) {
            }
        }
    }
}
