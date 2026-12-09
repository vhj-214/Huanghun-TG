#!/usr/bin/env python3
"""Offline execution of real cache/reload Java; no Android SDK, Gradle or network.

Run: python3 .github/test_rich_message_cache.py (requires a JDK on PATH).
The helper is compiled unchanged. Complete production storage/reload methods and
one cache-selection block are extracted verbatim and linked to recording stubs.
The stubs provide Android/network dependencies, not replacement cache logic.
"""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/messenger"
NON_CODE = re.compile(r'//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'')


def java_block(source, declaration):
    """Return a complete original block, ignoring braces in strings/comments."""
    code = NON_CODE.sub(lambda m: re.sub(r"[^\n]", " ", m.group()), source)
    starts = [m.start() for m in re.finditer(re.escape(declaration), code)]
    if len(starts) != 1:
        raise AssertionError(f"Expected one {declaration!r}, got {len(starts)}")
    start = starts[0]
    opening = code.index("{", start)
    depth = 0
    for end in range(opening, len(code)):
        depth += (code[end] == "{") - (code[end] == "}")
        if depth == 0:
            return source[start:end + 1]
    raise AssertionError(f"Unterminated production block: {declaration}")


CACHE_HARNESS = r'''
package org.telegram.messenger;
import java.util.*;
public class CacheTest {
    static class TLRPC {
        static final int LAYER = 236, MESSAGE_FLAG_HAS_MEDIA = 512;
        static class Message { int id=1, flags, layer; boolean legacy; Media media; }
        static class Media { byte[] bytes; WebPage webpage; }
        static class TL_messageMediaUnsupported extends Media {}
        static class TL_messageMediaUnsupported_old extends TL_messageMediaUnsupported {}
        static class TL_messageMediaWebPage extends Media {}
        static class WebPage { int date; String url; }
        static class TL_webPagePending extends WebPage {}
        static class TL_webPageUrlPending extends WebPage {}
    }
    static class MessageObject {
        boolean deleted, deletedByThanos, ayuDeleted;
        boolean isAyuDeleted() { return ayuDeleted; }
        static TLRPC.Media getMedia(TLRPC.Message message) { return message.media; }
    }
    static class DialogObject {
        static boolean isEncryptedDialog(long id) {
            return (id & 0x4000000000000000L) != 0 && id >= 0;
        }
    }
    static class Network { int getCurrentTime() { return 100; } }
    Network getConnectionsManager() { return new Network(); }
    static class Storage {
__STORAGE__
    }
    ArrayList<Integer> select(boolean isCache, long dialogId, TLRPC.Message message, MessageObject messageObject) {
        ArrayList<Integer> messagesToReload = new ArrayList<>();
        HashMap<String, ArrayList<MessageObject>> webpagesToReload = new HashMap<>();
__SELECT__
        return messagesToReload;
    }
    static void check(boolean v, String m) { if (!v) throw new AssertionError(m); }
    static byte[] be(int n) { return new byte[]{(byte)(n>>>24),(byte)(n>>>16),(byte)(n>>>8),(byte)n}; }
    static byte[] le(int n) { return new byte[]{(byte)n,(byte)(n>>>8),(byte)(n>>>16),(byte)(n>>>24)}; }
    public static void main(String[] args) {
        for (int layer : new int[]{1, 127, 128, 228, 235, 236, 237, 255, 256, 257, 1024, 65535}) {
            byte[] marker = UnsupportedMessageCompatibility.cacheMarker(layer);
            check(Arrays.equals(marker, be(layer)), "historical writer byte order: " + layer);
            for (byte[] bytes : new byte[][]{marker, be(layer), le(layer)}) {
                check(!UnsupportedMessageCompatibility.needsReload(bytes, layer), "current layer terminal: " + layer);
                check(UnsupportedMessageCompatibility.needsReload(bytes, layer+1), "old layer: " + layer);
                if (layer > 1) check(!UnsupportedMessageCompatibility.needsReload(bytes, layer-1), "future layer: " + layer);
            }
            if (layer <= 255) {
                byte[] one = new byte[]{(byte) layer};
                check(!UnsupportedMessageCompatibility.needsReload(one, layer), "unsigned single-byte current: " + layer);
                check(UnsupportedMessageCompatibility.needsReload(one, layer+1), "unsigned single-byte old: " + layer);
                if (layer > 1) check(!UnsupportedMessageCompatibility.needsReload(one, layer-1), "unsigned single-byte future: " + layer);
            }
        }
        check(UnsupportedMessageCompatibility.needsReload(null,236), "missing marker eligible");
        check(UnsupportedMessageCompatibility.needsReload(new byte[0],236), "empty marker eligible");
        check(!UnsupportedMessageCompatibility.needsReload(null,0), "invalid current layer");
        check(!UnsupportedMessageCompatibility.needsReload(null,-1), "negative current layer");
        for (byte[] b : new byte[][]{new byte[]{0}, new byte[]{1,2}, new byte[]{1,2,3}, new byte[]{1,2,3,4},
                new byte[12], be(-1), le(-1), be(0), be(70000), le(70000)}) {
            check(!UnsupportedMessageCompatibility.needsReload(b,236), "opaque/invalid payload not guessed");
        }
        Storage storage = new Storage();
        storage.fixUnsupportedMedia(null);
        TLRPC.Message m = new TLRPC.Message();
        storage.fixUnsupportedMedia(m);
        m.media = new TLRPC.Media();
        TLRPC.Media supported = m.media;
        storage.fixUnsupportedMedia(m);
        check(m.media == supported, "supported media untouched");
        m.flags = 64;
        m.media = new TLRPC.TL_messageMediaUnsupported();
        storage.fixUnsupportedMedia(m);
        check(m.media instanceof TLRPC.TL_messageMediaUnsupported_old, "serializable cache subtype");
        check(m.flags == (64 | 512), "media flag added without losing flags");
        check(!UnsupportedMessageCompatibility.needsReload(m.media.bytes,236), "network unsupported stamped current");
        byte[] fresh = m.media.bytes;
        storage.fixUnsupportedMedia(m);
        check(m.media.bytes == fresh, "preserve existing marker");
        for (byte[] empty : new byte[][]{null, new byte[0]}) {
            m.media.bytes = empty;
            storage.fixUnsupportedMedia(m);
            check(Arrays.equals(m.media.bytes, be(236)), "old null/empty bytes safely normalized");
        }
        for (byte[] old : new byte[][]{be(228),le(228),new byte[]{(byte)228},new byte[]{1,2,3,4},be(237)}) {
            m.media.bytes = old;
            storage.fixUnsupportedMedia(m);
            check(m.media.bytes == old, "existing historical/opaque marker not falsely stamped");
        }
        CacheTest c = new CacheTest();
        MessageObject object = new MessageObject();
        m.media.bytes = be(228);
        check(c.select(true,7,m,object).equals(Arrays.asList(1)), "old cache selected");
        check(c.select(false,7,m,object).isEmpty(), "network messages do not trigger cache reload");
        check(c.select(true,0x4000000000000007L,m,object).isEmpty(), "encrypted dialog never reloaded");
        object.ayuDeleted = true;
        check(c.select(true,7,m,object).isEmpty(), "Ayu-deleted message not revived");
        object.ayuDeleted = false; object.deleted = true;
        check(c.select(true,7,m,object).isEmpty(), "deleted object not revived");
        object.deleted = false; object.deletedByThanos = true;
        check(c.select(true,7,m,object).isEmpty(), "deleted-by-Thanos object not revived");
        object.deletedByThanos = false;
        for (int id : new int[]{0,-1,Integer.MIN_VALUE}) {
            m.id = id;
            check(c.select(true,7,m,object).isEmpty(), "local ID not reloaded");
        }
        m.id = 1; m.legacy = true; m.layer = 1;
        for (byte[] bytes : new byte[][]{be(236),le(236),be(237),new byte[]{(byte)255},new byte[]{1,2,3,4}}) {
            m.media.bytes = bytes;
            check(c.select(true,7,m,object).isEmpty(), "legacy flag must not override current/future/opaque marker");
        }
        for (byte[] bytes : new byte[][]{null,new byte[0],be(228),le(228)}) {
            m.media.bytes = bytes;
            check(c.select(true,7,m,object).equals(Arrays.asList(1)), "missing/old marker selected");
        }
        m.media = supported;
        check(c.select(true,7,m,object).equals(Arrays.asList(1)), "existing legacy supported-message migration retained");
        System.out.println("Cache helper + extracted storage/cache-selection production Java: PASS");
    }
}
'''

RELOAD_HARNESS = r'''
package org.telegram.messenger;
import java.util.*;
public class ReloadTest {
    static class TLObject {}
    static class TLRPC {
        static class Chat { long id; }
        static class User { long id; }
        static class Peer { long channel_id; }
        static class Message { int id; long dialog_id; boolean unread,out; Peer peer_id = new Peer(); }
        static class messages_Messages extends TLObject {
            ArrayList<User> users = new ArrayList<>(); ArrayList<Chat> chats = new ArrayList<>();
            ArrayList<Message> messages = new ArrayList<>();
        }
        static class TL_channels_getMessages extends TLObject { Object channel; ArrayList<Integer> id; }
        static class TL_messages_getMessages extends TLObject { ArrayList<Integer> id; }
    }
    static class LongSparseArray<V> extends HashMap<Long,V> {
        V get(long id) { return super.get(id); }
        void put(long id,V value) { super.put(id,value); }
        V remove(long id) { return super.remove(id); }
    }
    static class MessageObject {
        TLRPC.Message messageOwner;
        MessageObject(int account,TLRPC.Message m,LongSparseArray<TLRPC.User> u,LongSparseArray<TLRPC.Chat> c,boolean a,boolean b) { messageOwner=m; }
        int getId() { return messageOwner.id; }
    }
    static class ChatActivity { static final int MODE_SCHEDULED=1,MODE_SAVED=3; }
    static class ChatObject { static boolean isChannel(TLRPC.Chat c) { return c != null; } }
    static class DialogObject {
        static boolean isChatDialog(long id) { return id < 0; }
        static boolean isEncryptedDialog(long id) { return (id & 0x4000000000000000L) != 0 && id >= 0; }
    }
    static class AndroidUtilities {
        static ArrayDeque<Runnable> queue = new ArrayDeque<>();
        static void runOnUIThread(Runnable r) { queue.add(r); }
        static void drain() { while (!queue.isEmpty()) queue.remove().run(); }
    }
    static class ImageLoader { static void saveMessagesThumbs(ArrayList<TLRPC.Message> m) {} }
    static class NotificationCenter {
        static final int dialogsNeedReload=1,replaceMessagesObjects=2;
        int replacements;
        void postNotificationName(int event,Object... args) { if (event==2) replacements++; }
    }
    interface Callback { void run(TLObject response,Object error); }
    static class Network {
        int requests; TLObject last; Callback pending;
        void sendRequest(TLObject r,Callback callback) { requests++; last=r; pending=callback; }
    }
    static class Storage {
        int writes;
        int getDialogReadMax(boolean out,long id) { return 0; }
        void putMessages(TLRPC.messages_Messages m,long id,int type,int max,boolean create,int mode,long thread) { writes++; }
    }
    int currentAccount;
    LongSparseArray<ArrayList<Integer>> reloadingMessages = new LongSparseArray<>();
    LongSparseArray<ArrayList<MessageObject>> dialogMessage = new LongSparseArray<>();
    HashMap<Integer,MessageObject> dialogMessagesByIds = new HashMap<>();
    HashMap<Long,Integer> dialogs_read_inbox_max = new HashMap<>(), dialogs_read_outbox_max = new HashMap<>();
    Network network = new Network(); Storage storage = new Storage(); NotificationCenter notifications = new NotificationCenter();
    TLRPC.Chat getChat(long id) { return new TLRPC.Chat(); }
    Object getInputChannel(TLRPC.Chat chat) { return chat; }
    Network getConnectionsManager() { return network; }
    Storage getMessagesStorage() { return storage; }
    NotificationCenter getNotificationCenter() { return notifications; }
__RELOAD__
__FINISH__
    static void check(boolean v,String m) { if (!v) throw new AssertionError(m); }
    static ArrayList<Integer> ids(Integer... ids) { return new ArrayList<>(Arrays.asList(ids)); }
    public static void main(String[] args) {
        ReloadTest c = new ReloadTest();
        c.reloadMessages(null,7,0);
        c.reloadMessages(ids(),7,0);
        c.reloadMessages(ids(0,-1,null,Integer.MIN_VALUE),7,0);
        c.reloadMessages(ids(1),0,0);
        c.reloadMessages(ids(1),0x4000000000000007L,0);
        check(c.network.requests==0, "invalid/local/encrypted inputs never touch network");
        c.reloadMessages(ids(1,1,0,-1,null,2,2),7,0);
        check(c.network.requests==1, "one batched request");
        check(((TLRPC.TL_messages_getMessages)c.network.last).id.equals(ids(1,2)), "only unique positive IDs");
        Callback first = c.network.pending;
        c.reloadMessages(ids(1,2),7,0);
        check(c.network.requests==1, "in-flight dedup");
        c.reloadMessages(ids(2,3,3),7,0);
        check(((TLRPC.TL_messages_getMessages)c.network.last).id.equals(ids(3)), "overlapping request only sends new ID");
        Callback overlap = c.network.pending;
        first.run(null,new Object());
        check(c.reloadingMessages.get(7L).equals(ids(1,2,3)), "failure cleanup waits for UI thread");
        check(AndroidUtilities.queue.size()==1, "failure schedules UI cleanup");
        AndroidUtilities.drain();
        check(c.reloadingMessages.get(7L).equals(ids(3)), "failure preserves unrelated in-flight IDs");
        c.reloadMessages(ids(1,2),7,0);
        check(c.network.requests==3, "failed IDs can retry");
        c.network.pending.run(null,null);
        AndroidUtilities.drain();
        check(c.reloadingMessages.get(7L).equals(ids(3)), "null response releases only matching IDs");
        overlap.run(new TLObject(),null);
        check(c.reloadingMessages.get(7L).equals(ids(3)), "malformed response cleanup also waits for UI");
        AndroidUtilities.drain();
        check(c.reloadingMessages.get(7L)==null, "malformed response releases IDs");
        check(c.storage.writes==0 && c.notifications.replacements==0, "failure never persists or replaces messages");
        c.reloadMessages(ids(1),-7,0);
        check(c.network.last instanceof TLRPC.TL_channels_getMessages, "channel-aware reload");
        TLRPC.Message oldMessage = new TLRPC.Message(); oldMessage.id=1;
        MessageObject oldObject = new MessageObject(0,oldMessage,null,null,true,true);
        c.dialogMessage.put(-7L,new ArrayList<>(Arrays.asList(oldObject)));
        TLRPC.messages_Messages response = new TLRPC.messages_Messages();
        TLRPC.Message fresh = new TLRPC.Message(); fresh.id=1; response.messages.add(fresh);
        c.network.pending.run(response,null);
        check(c.reloadingMessages.get(-7L).equals(ids(1)), "success cleanup waits for UI");
        check(c.storage.writes==1 && c.notifications.replacements==0, "persistence before UI replacement retained");
        AndroidUtilities.drain();
        check(c.reloadingMessages.get(-7L)==null, "success releases in-flight IDs");
        check(c.dialogMessage.get(-7L).get(0).messageOwner==fresh, "dialog object actually replaced");
        check(c.notifications.replacements==1 && fresh.dialog_id==-7 && fresh.unread, "replacement notification and message metadata retained");
        int requests = c.network.requests;
        c.reloadMessages(ids(1),-7,0);
        check(c.network.requests==requests+1, "successful ID can be requested again");
        c.network.pending.run(new TLRPC.messages_Messages(),null);
        AndroidUtilities.drain();
        ArrayList<Integer> many = new ArrayList<>();
        for (int id=1;id<=600;id++) many.add(id);
        c.reloadMessages(many,7,0);
        check(((TLRPC.TL_messages_getMessages)c.network.last).id.size()==600, "no 256-message session cap");
        c.network.pending.run(null,new Object());
        AndroidUtilities.drain();
        c.reloadMessages(many,7,0);
        check(((TLRPC.TL_messages_getMessages)c.network.last).id.size()==600, "entire failed batch can retry");
        c.network.pending.run(new TLRPC.messages_Messages(),null);
        AndroidUtilities.drain();
        check(c.reloadingMessages.isEmpty(), "all request bookkeeping released");
        System.out.println("Extracted controller reload + UI success/failure/retry production Java: PASS");
    }
}
'''


class CacheRegression(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if not shutil.which("javac") or not shutil.which("java"):
            raise AssertionError("JDK required: javac and java must be on PATH")
        controller = (JAVA / "MessagesController.java").read_text(encoding="utf-8")
        storage = (JAVA / "MessagesStorage.java").read_text(encoding="utf-8")
        cache = CACHE_HARNESS.replace("__STORAGE__", java_block(storage, "private void fixUnsupportedMedia("))
        cache = cache.replace("__SELECT__", java_block(controller, "if (isCache && message.id > 0"))
        reload = RELOAD_HARNESS.replace("__RELOAD__", java_block(controller, "private void reloadMessages("))
        reload = reload.replace("__FINISH__", java_block(controller, "private void finishReloadingMessages("))
        cls.tmp = tempfile.TemporaryDirectory(prefix="rich-message-cache-")
        cls.addClassCleanup(cls.tmp.cleanup)
        package = Path(cls.tmp.name) / "org/telegram/messenger"
        package.mkdir(parents=True)
        shutil.copyfile(JAVA / "UnsupportedMessageCompatibility.java", package / "UnsupportedMessageCompatibility.java")
        (package / "CacheTest.java").write_text(cache, encoding="utf-8")
        (package / "ReloadTest.java").write_text(reload, encoding="utf-8")
        subprocess.run(["javac", "--release", "8", "-d", cls.tmp.name,
                        *map(str, package.glob("*.java"))], check=True)

    def test_cache_markers_storage_and_automatic_selection(self):
        subprocess.run(["java", "-cp", self.tmp.name, "org.telegram.messenger.CacheTest"], check=True)

    def test_reload_success_failure_ui_release_and_retry(self):
        subprocess.run(["java", "-cp", self.tmp.name, "org.telegram.messenger.ReloadTest"], check=True)


if __name__ == "__main__":
    unittest.main(verbosity=2)
