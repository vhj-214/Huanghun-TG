#!/usr/bin/env python3
"""Compile production TL schema/serializer code and test byte round-trips on a host JVM.

Unrelated TLRPC leaf objects and Android helpers are stubbed; no live account,
server compatibility, JNI or end-to-end Android behavior is claimed.
"""
from pathlib import Path
import re
import subprocess
import tempfile
import unittest

from test_protocol_entrypoints import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'


class OfficialLayer237Tests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.temp.cleanup)
        cls.work = Path(cls.temp.name)

        def put(path, text):
            target = cls.work / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text, encoding='utf-8')

        production = ['InputSerializedData', 'OutputSerializedData', 'AbstractSerializedData',
                      'TLDataSourceType', 'SerializedData', 'TLObject', 'TLMethod', 'Vector']
        for name in production:
            put(f'org/telegram/tgnet/{name}.java', (JAVA / f'org/telegram/tgnet/{name}.java').read_text())
        feed = (JAVA / 'org/telegram/tgnet/tl/TL_feed.java').read_text()
        put('org/telegram/tgnet/tl/TL_feed.java', feed)
        account = (JAVA / 'org/telegram/tgnet/tl/TL_account.java').read_text()
        added = account[account.index('    public static class inputSimInfo'):account.rfind('\n}')]
        put('org/telegram/tgnet/tl/TL_account.java',
            'package org.telegram.tgnet.tl;\nimport org.telegram.tgnet.*;\nimport org.telegram.tgnet.Vector;\nimport java.util.ArrayList;\npublic class TL_account {\n' + added + '\n}\n')
        tlrpc = (JAVA / 'org/telegram/tgnet/TLRPC.java').read_text()
        leaf_names = set(re.findall(r'TLRPC\.(\w+)', feed + added))
        leaves = []
        for name in sorted(leaf_names):
            leaves.append(f'''public static class {name} extends TLObject {{
                public static {name} TLdeserialize(InputSerializedData s, int c, boolean e) {{
                    throw new UnsupportedOperationException("Unrelated leaf {name} is not exercised");
                }}
            }}''')
        authorization = java_block(tlrpc, 'public static class TL_authorization extends TLObject')
        put('org/telegram/tgnet/TLRPC.java', 'package org.telegram.tgnet;\npublic class TLRPC {\n' + '\n'.join(leaves) + '\n' + authorization + '\n}\n')
        put('org/telegram/tgnet/NativeByteBuffer.java', '''package org.telegram.tgnet;
            public class NativeByteBuffer extends SerializedData {
                public NativeByteBuffer(boolean calculate) { super(calculate); }
                public void rewind() { throw new UnsupportedOperationException("size calculator not exercised"); }
            }''')
        put('org/telegram/tgnet/TLParseException.java', '''package org.telegram.tgnet;
            public class TLParseException {
                public static void doThrowOrLog(InputSerializedData s, String name, int c, boolean e) {
                    if (e) throw new IllegalArgumentException(name + ": " + Integer.toHexString(c));
                }
            }''')
        put('org/telegram/messenger/BuildVars.java', 'package org.telegram.messenger; public class BuildVars { public static final boolean LOGS_ENABLED = false; }')
        put('org/telegram/messenger/FileLog.java', 'package org.telegram.messenger; public class FileLog { public static void e(Object value) {} }')
        put('org/telegram/messenger/Utilities.java', 'package org.telegram.messenger; public class Utilities { public interface Callback<T> { void run(T value); } public interface CallbackReturn<P, R> { R run(P value); } }')
        put('me/vkryl/core/BitwiseUtils.java', '''package me.vkryl.core; public class BitwiseUtils {
            public static int setFlag(int flags, int bit, boolean v) { return v ? flags | bit : flags & ~bit; }
            public static boolean hasFlag(int flags, int bit) { return (flags & bit) != 0; }
        }''')
        put('Harness.java', HARNESS)
        sources = [str(p.relative_to(cls.work)) for p in cls.work.rglob('*.java')]
        result = subprocess.run(['javac', '--release', '21', *sources], cwd=cls.work, capture_output=True, text=True)
        if result.returncode:
            raise AssertionError(result.stdout + result.stderr)

    def execute(self, name):
        result = subprocess.run(['java', '-ea', '-cp', str(self.work), 'Harness', name], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_feed_settings_optional_flags_and_vectors(self):
        self.execute('settings')

    def test_modern_feed_response_consumes_settings_and_vectors(self):
        self.execute('modern')

    def test_layer236_response_readers_preserve_wire_boundary(self):
        self.execute('legacy')

    def test_new_feed_request_constructor_settings_and_refresh_flag(self):
        self.execute('requests')

    def test_sim_types_roundtrip_without_requesting_device_data(self):
        self.execute('sim')

    def test_authorization_primary_flag_roundtrip(self):
        self.execute('authorization')

    def test_new_update_registration_and_legacy_bridges_source_guard(self):
        source = (JAVA / 'org/telegram/tgnet/TLRPC.java').read_text()
        self.assertIn('public static final int LAYER = 237;', source)
        self.assertIn('case TL_update.TL_updateForYouSettings.constructor:', source)
        self.assertIn('case TL_account.updateSimBindState.constructor:', source)
        self.assertIn('public static abstract class EphemeralMessage extends TLObject', source)
        self.assertIn('public int huanghunBubbleStyle;', source)
        store = (JAVA / 'org/telegram/tgnet/TLClassStore.java').read_text()
        self.assertIn('TLRPC.TL_updates.constructor', store)
        self.assertIn('TLRPC.TL_updateShort.constructor', store)


HARNESS = r'''
import java.util.*;
import org.telegram.tgnet.*;
import org.telegram.tgnet.tl.TL_feed;
import org.telegram.tgnet.tl.TL_account;
public class Harness {
    static SerializedData bytes(TLObject value) {
        SerializedData out = new SerializedData(); value.serializeToStream(out);
        return new SerializedData(out.toByteArray());
    }
    static TL_feed.FeedSettings settings() {
        TL_feed.FeedSettings s = new TL_feed.FeedSettings();
        s.exclude_archive = true; s.open_added = true;
        s.filter_ids.add(3); s.filter_ids.add(9);
        s.for_you_translate_to_lang = "zh";
        s.for_you_do_not_translate_langs = new ArrayList<>(List.of("zh", "en"));
        return s;
    }
    public static void main(String[] args) {
        switch (args[0]) {
            case "settings": {
                TL_feed.FeedSettings s = settings();
                SerializedData in = bytes(s);
                TL_feed.FeedSettings r = TL_feed.FeedSettings.TLdeserialize(in, in.readInt32(true), true);
                assert r.exclude_archive && r.open_added;
                assert r.filter_ids.equals(s.filter_ids);
                assert r.for_you_translate_to_lang.equals("zh");
                assert r.for_you_do_not_translate_langs.equals(s.for_you_do_not_translate_langs);
                assert in.remaining() == 0;
                s.for_you_translate_to_lang = null; s.for_you_do_not_translate_langs = null;
                in = bytes(s); r = TL_feed.FeedSettings.TLdeserialize(in, in.readInt32(true), true);
                assert r.for_you_translate_to_lang == null && r.for_you_do_not_translate_langs == null;
                assert (r.flags & 12) == 0 && in.remaining() == 0;
                break;
            }
            case "modern": {
                TL_feed.TL_feedMessages s = new TL_feed.TL_feedMessages(); s.settings = settings();
                SerializedData in = bytes(s);
                assert in.readInt32(true) == 0xb5704d14;
                TL_feed.TL_feedMessages r = (TL_feed.TL_feedMessages) TL_feed.FeedMessages.TLdeserialize(in, 0xb5704d14, true);
                assert r.settings.open_added && r.messages.isEmpty() && in.remaining() == 0;
                TL_feed.TL_feedMessagesNotModified n = new TL_feed.TL_feedMessagesNotModified(); n.settings = settings();
                in = bytes(n);
                assert in.readInt32(true) == 0xc7a196e2;
                TL_feed.TL_feedMessagesNotModified rn = (TL_feed.TL_feedMessagesNotModified) TL_feed.FeedMessages.TLdeserialize(in, 0xc7a196e2, true);
                assert rn.settings.filter_ids.equals(List.of(3, 9)) && in.remaining() == 0;
                break;
            }
            case "legacy": {
                SerializedData out = new SerializedData();
                out.writeInt32(0xdb1a3503); out.writeInt32(0x12345678);
                SerializedData in = new SerializedData(out.toByteArray());
                TL_feed.FeedMessages r = TL_feed.FeedMessages.TLdeserialize(in, in.readInt32(true), true);
                assert r instanceof TL_feed.TL_feedMessagesNotModified;
                assert in.readInt32(true) == 0x12345678 && in.remaining() == 0;
                out = new SerializedData(); out.writeInt32(0xdcf754b9); out.writeInt32(0);
                for (int k=0;k<3;k++) { out.writeInt32(0x1cb5c415); out.writeInt32(0); }
                out.writeInt32(0x12345678); in = new SerializedData(out.toByteArray());
                TL_feed.TL_feedMessages m = (TL_feed.TL_feedMessages) TL_feed.FeedMessages.TLdeserialize(in, in.readInt32(true), true);
                assert m.messages.isEmpty() && m.chats.isEmpty() && m.users.isEmpty();
                assert m.settings == null && in.readInt32(true) == 0x12345678 && in.remaining() == 0;
                SerializedData copy = bytes(m);
                assert copy.readInt32(true) == 0xdcf754b9;
                assert TL_feed.FeedMessages.TLdeserialize(copy, 0xdcf754b9, true) instanceof TL_feed.TL_feedMessages;
                assert copy.remaining() == 0;
                break;
            }
            case "requests": {
                TL_feed.TL_feed_getFeed q = new TL_feed.TL_feed_getFeed();
                q.settings = new TL_feed.FeedSourcesSettings();
                q.settings.exclude_archive = true; q.settings.filter_ids = new ArrayList<>();
                SerializedData in = bytes(q);
                assert in.readInt32(true) == 0x9be28f71;
                assert (in.readInt32(true) & 16) != 0; in.readInt32(true);
                TL_feed.FeedSourcesSettings s = TL_feed.FeedSourcesSettings.TLdeserialize(in, in.readInt32(true), true);
                assert s.exclude_archive && s.filter_ids.isEmpty();
                TL_feed.TL_feed_getForYou f = new TL_feed.TL_feed_getForYou(); f.refresh = true;
                in = bytes(f); assert in.readInt32(true) == 0x33b8e5eb;
                assert in.readInt32(true) == 2;
                break;
            }
            case "sim": {
                TL_account.inputSimInfo s = new TL_account.inputSimInfo();
                s.flags = 1; s.subscription_id = 5; s.ambiguous = true; s.carrier = "carrier";
                SerializedData in = bytes(s);
                TL_account.inputSimInfo r = TL_account.inputSimInfo.TLdeserialize(in, in.readInt32(true), true);
                assert r.subscription_id == 5 && r.ambiguous && r.carrier.equals("carrier") && in.remaining() == 0;
                TL_account.simBindState state = new TL_account.simBindState();
                state.flags = 8; state.bound = true; state.primary = true; state.restricted = true; state.until_date = 123;
                in = bytes(state);
                TL_account.simBindState sr = TL_account.simBindState.TLdeserialize(in, in.readInt32(true), true);
                assert sr.bound && sr.primary && sr.restricted && sr.until_date == 123 && in.remaining() == 0;
                TL_account.simBindChallenge ch = new TL_account.simBindChallenge(); ch.token = "test"; ch.expires = 123; ch.numbers.add("not-a-real-number");
                in = bytes(ch);
                TL_account.simBindChallenge cr = TL_account.simBindChallenge.TLdeserialize(in, in.readInt32(true), true);
                assert cr.token.equals(ch.token) && cr.numbers.equals(ch.numbers) && in.remaining() == 0;
                break;
            }
            case "authorization": {
                TLRPC.TL_authorization a = new TLRPC.TL_authorization(); a.current = true; a.sim_bind_primary = true;
                a.device_model=a.platform=a.system_version=a.app_name=a.app_version=a.ip=a.country=a.region="";
                SerializedData in = bytes(a);
                TLRPC.TL_authorization r = TLRPC.TL_authorization.TLdeserialize(in, in.readInt32(true), true);
                assert r.current && r.sim_bind_primary && in.remaining() == 0;
                a.sim_bind_primary = false; in = bytes(a);
                r = TLRPC.TL_authorization.TLdeserialize(in, in.readInt32(true), true);
                assert r.current && !r.sim_bind_primary && (r.flags & 64) == 0 && in.remaining() == 0;
                break;
            }
            default: throw new AssertionError(args[0]);
        }
    }
}
'''


if __name__ == '__main__':
    unittest.main(verbosity=2)
