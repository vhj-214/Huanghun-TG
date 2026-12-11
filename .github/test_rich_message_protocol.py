#!/usr/bin/env python3
"""Static protocol-closure guards for rich messages.

This test intentionally checks source contracts rather than pretending to be a
server fixture: the full Android build performs Java type checking afterwards.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


class RichMessageProtocolRegression(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tlrpc = (JAVA / "org/telegram/tgnet/TLRPC.java").read_text()
        cls.iv = (JAVA / "org/telegram/tgnet/tl/TL_iv.java").read_text()
        cls.update = (JAVA / "org/telegram/tgnet/tl/TL_update.java").read_text()
        cls.store = (JAVA / "org/telegram/tgnet/TLClassStore.java").read_text()
        cls.connections = (JAVA / "org/telegram/tgnet/ConnectionsManager.java").read_text()

    def test_layer_and_rich_message_wire_closure(self):
        self.assertRegex(self.tlrpc, r"public static final int LAYER = 237;")
        for constructor in (
            "0xbaf39d8b",  # RichMessage
            "0x38FA3BA3",  # pageBlockDocument
            "0x3382fa83",  # pageBlockGroup
            "0x6D640318",  # pageBlockButtonRow
            "0xAFC79CD6",  # textButton
            "0x3cd2a36a",  # textTonAddress
        ):
            self.assertIn(constructor, self.iv)

    def test_old_and_new_blockquote_readers_are_separate(self):
        self.assertIn("class pageBlockBlockquote_layer228", self.iv)
        self.assertIn("class pageBlockBlockquoteBlocks_layer233", self.iv)
        self.assertIn("class pageBlockBlockquote extends", self.iv)
        self.assertIn("class pageBlockBlockquoteBlocks extends", self.iv)

    def test_push_update_registry_was_not_lost_during_protocol_upgrade(self):
        for name in ("TL_updateShortChatMessage", "TL_updates", "TL_updateShortMessage",
                     "TL_updateShort", "TL_updatesCombined", "TL_updateShortSentMessage",
                     "TL_updatesTooLong"):
            self.assertIn(f"TLRPC.{name}.constructor", self.store)
        self.assertIn("onUnparsedMessageReceived", self.connections)

    def test_decode_failure_reaches_request_callback(self):
        self.assertIn("RPC_RESPONSE_DECODE_FAILED", self.connections)
        self.assertIn("error = new TLRPC.TL_error()", self.connections)
        self.assertNotIn("FileLog.fatal(e2);\n                            return;", self.connections)

    def test_schema_files_have_expected_dispatchers(self):
        self.assertIn("class TL_updateChannelTooLong", self.update)
        self.assertIn("RichMessage.TLdeserialize", self.tlrpc)
        self.assertIn("TL_messages_channelMessages", self.tlrpc)


if __name__ == "__main__":
    unittest.main(verbosity=2)
