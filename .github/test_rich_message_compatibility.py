#!/usr/bin/env python3
"""Offline tests of production cache compatibility Java (no Android/Gradle/network).

Run: python3 .github/test_rich_message_compatibility.py
The helper is compiled unchanged; complete storage/controller methods are extracted
verbatim, then compiled against recording stubs. This is not a device/UI test.
"""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/messenger"
NON_CODE = re.compile(r'//[^\n]*|/\*[\s\S]*?\*/|"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'')


def java_block(source, declaration):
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
    raise AssertionError("Unterminated production block")


CACHE_HARNESS = r'''
package org.telegram.messenger;
import java.util.*;
public class CacheTest {
    static class TLRPC {
        static final int LAYER = 236, MESSAGE_FLAG_HAS_MEDIA = 512;
        static class Message { Media media; int flags; }
        static class Media { byte[] bytes; }
        static class TL_messageMediaUnsupported extends Media {}
        static class TL_messageMediaUnsupported_old extends TL_messageMediaUnsupported {}
    }
    static class Storage {
__STORAGE__
    }
    static void check(boolean v, String m) { if (!v) throw new AssertionError(m); }
    static byte[] be(int n) { return new byte[]{(byte)(n>>>24),(byte)(n>>>16),(byte)(n>>>8),(byte)n}; }
    static byte[] le(int n) { return new byte[]{(byte)n,(byte)(n>>>8),(byte)(n>>>16),(byte)(n>>>24)}; }
    static void putInt(byte[] a, int at, int n) { System.arraycopy(be(n),0,a,at,4); }
    public static void main(String[] args) {
        for (int layer : new int[]{1,127,128,228,236,255,256,1024,65535}) {
            byte[] marker = UnsupportedMessageCompatibility.cacheMarker(layer);
            check(marker.length == 12, "tagged local cache metadata");
            check(!UnsupportedMessageCompatibility.needsReload(marker, layer), "fresh unsupported is terminal");
            if (layer < 65535) check(UnsupportedMessageCompatibility.needsReload(marker, layer+1), "layer upgrade");
            if (layer > 1) check(!UnsupportedMessageCompatibility.needsReload(marker, layer-1), "future layer preserved");
            check(UnsupportedMessageCompatibility.needsReload(be(layer), layer), "BE same-layer migration");
            check(UnsupportedMessageCompatibility.needsReload(le(layer), layer), "LE same-layer migration");
            if (layer > 1) {
                check(!UnsupportedMessageCompatibility.needsReload(be(layer), layer-1), "BE future preserved");
                check(!UnsupportedMessageCompatibility.needsReload(le(layer), layer-1), "LE future preserved");
            }
        }
        check(UnsupportedMessageCompatibility.needsReload(null,236), "missing metadata");
        check(UnsupportedMessageCompatibility.needsReload(new byte[0],236), "empty metadata");
        check(!UnsupportedMessageCompatibility.needsReload(new byte[]{(byte)255},236), "unsigned single byte future");
        check(UnsupportedMessageCompatibility.needsReload(new byte[]{(byte)228},236), "unsigned single byte old");
        check(!UnsupportedMessageCompatibility.needsReload(new byte[]{0},236), "invalid zero");
        for (byte[] b : new byte[][]{new byte[]{1,2},new byte[]{1,2,3},new byte[12],be(-1),be(0),be(70000)})
            check(!UnsupportedMessageCompatibility.needsReload(b,236), "opaque/invalid payload not guessed");
        byte[] old = UnsupportedMessageCompatibility.cacheMarker(236);
        putInt(old,8,0);
        check(UnsupportedMessageCompatibility.needsReload(old,236), "same-layer old revision");
        putInt(old,8,2);
        check(!UnsupportedMessageCompatibility.needsReload(old,236), "future revision");
        check(!UnsupportedMessageCompatibility.needsReload(null,0), "invalid current layer");
        UnsupportedMessageCompatibility budget = new UnsupportedMessageCompatibility();
        check(!budget.tryAcquire(7,0,0,null,236), "zero ID local only");
        check(!budget.tryAcquire(7,-1,0,null,236), "negative ID local only");
        check(budget.tryAcquire(7,1,0,null,236), "first attempt");
        check(!budget.tryAcquire(7,1,0,null,236), "failure cannot loop");
        check(budget.tryAcquire(8,1,0,null,236), "dialog isolation");
        check(budget.tryAcquire(7,1,1,null,236), "mode isolation");
        budget.clear();
        for (int i=1;i<=256;i++) check(budget.tryAcquire(7,i,0,null,236), "bounded migration " + i);
        check(!budget.tryAcquire(7,257,0,null,236), "hard cap, no eviction retry loop");
        budget.clear();
        check(budget.tryAcquire(7,1,0,null,236), "account cleanup reset");
        Storage storage = new Storage();
        storage.fixUnsupportedMedia(null);
        TLRPC.Message m = new TLRPC.Message();
        storage.fixUnsupportedMedia(m);
        m.media = new TLRPC.TL_messageMediaUnsupported();
        storage.fixUnsupportedMedia(m);
        check(m.media instanceof TLRPC.TL_messageMediaUnsupported_old, "serializable cache subtype");
        check((m.flags & 512) != 0, "media flag preserved");
        check(!UnsupportedMessageCompatibility.needsReload(m.media.bytes,236), "network unsupported stamped current revision");
        byte[] fresh = m.media.bytes;
        storage.fixUnsupportedMedia(m);
        check(m.media.bytes == fresh, "do not rewrite existing marker");
        m.media.bytes = null;
        storage.fixUnsupportedMedia(m);
        check(m.media.bytes != null, "null old bytes cannot crash storage");
        m.media.bytes = new byte[0];
        storage.fixUnsupportedMedia(m);
        check(!UnsupportedMessageCompatibility.needsReload(m.media.bytes,236), "empty old bytes normalized");
        byte[] legacy = be(228); m.media.bytes = legacy;
        storage.fixUnsupportedMedia(m);
        check(m.media.bytes == legacy, "do not falsely stamp legacy cache as newly fetched");
        check(UnsupportedMessageCompatibility.needsReload(m.media.bytes,236), "legacy remains eligible");
        System.out.println("Cache compatibility production Java: PASS");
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
    static class DialogObject { static boolean isChatDialog(long id) { return id < 0; } }
    static class AndroidUtilities { static void runOnUIThread(Runnable r) { r.run(); } }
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
        c.reloadMessages(ids(0,-1,null,-100),7,0);
        check(c.network.requests==0, "local/zero IDs never touch network");
        c.reloadMessages(ids(1,1,0,-1,null,2),7,0);
        check(c.network.requests==1, "one batched request");
        check(((TLRPC.TL_messages_getMessages)c.network.last).id.equals(ids(1,2)), "only unique positive IDs");
        c.reloadMessages(ids(1,2),7,0);
        check(c.network.requests==1, "in-flight dedup");
        c.network.pending.run(null,new Object());
        check(c.reloadingMessages.get(7L)==null, "error releases in-flight IDs");
        c.reloadMessages(ids(1),7,0);
        c.network.pending.run(new TLObject(),null);
        check(c.reloadingMessages.get(7L)==null, "bad response releases in-flight IDs");
        c.reloadMessages(ids(1),-7,0);
        check(c.network.last instanceof TLRPC.TL_channels_getMessages, "channel-aware reload");
        c.network.pending.run(new TLRPC.messages_Messages(),null);
        check(c.reloadingMessages.get(-7L)==null, "success releases in-flight IDs");
        check(c.storage.writes==1 && c.notifications.replacements==1, "existing persistence/replacement chain kept");
        c.reloadingMessages.put(7L,ids(1,2,3));
        c.finishReloadingMessages(7L,ids(1,3));
        check(c.reloadingMessages.get(7L).equals(ids(2)), "do not clear unrelated request IDs");
        System.out.println("Controller reload production Java: PASS");
    }
}
'''


class CompatibilityTests(unittest.TestCase):
    def test_production_java(self):
        self.assertIsNotNone(shutil.which("javac"), "JDK required")
        controller = (JAVA / "MessagesController.java").read_text()
        storage = (JAVA / "MessagesStorage.java").read_text()
        cache = CACHE_HARNESS.replace("__STORAGE__", java_block(storage, "private void fixUnsupportedMedia("))
        reload = RELOAD_HARNESS.replace("__RELOAD__", java_block(controller, "private void reloadMessages("))
        reload = reload.replace("__FINISH__", java_block(controller, "private void finishReloadingMessages("))
        with tempfile.TemporaryDirectory(prefix="rich-message-compat-") as tmp:
            tmp = Path(tmp)
            package = tmp / "org/telegram/messenger"
            package.mkdir(parents=True)
            shutil.copyfile(JAVA / "UnsupportedMessageCompatibility.java", package / "UnsupportedMessageCompatibility.java")
            (package / "CacheTest.java").write_text(cache)
            (package / "ReloadTest.java").write_text(reload)
            subprocess.run(["javac", "--release", "8", "-d", str(tmp), *map(str, package.glob("*.java"))], check=True)
            for cls in ("CacheTest", "ReloadTest"):
                subprocess.run(["java", "-cp", str(tmp), f"org.telegram.messenger.{cls}"], check=True)

    def test_controller_cache_guards(self):
        source = (JAVA / "MessagesController.java").read_text()
        self.assertIn("unsupportedMessageCompatibility.tryAcquire(dialogId, message.id, mode, MessageObject.getMedia(message).bytes, TLRPC.LAYER)", source)
        self.assertIn("!DialogObject.isEncryptedDialog(dialogId) && message.ephemeralReceiverBotId == 0 && !messageObject.isAyuDeleted()", source)
        self.assertIn("unsupportedMessageCompatibility.clear();", source)
        # Don't revive the signed-byte/little-endian comparison in this receive path.
        process = java_block(source, "public void processLoadedMessages(") if "public void processLoadedMessages(" in source else source[source.index("final ArrayList<Integer> messagesToReload ="):]
        self.assertNotIn("Utilities.bytesToInt(MessageObject.getMedia(message).bytes)", process)


if __name__ == "__main__":
    unittest.main(verbosity=2)
