#!/usr/bin/env python3
"""Offline checks for the Telegram 13.4 rich-message renderer migration.

Run: python3 .github/test_rich_message_rendering.py

The Android build cannot run in a plain environment without an Android SDK. This
suite compiles the production document-lookup method verbatim against small stubs,
then checks the official renderer's document/details/quote paths and local adapters.
"""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
LAYOUT_PATH = JAVA / "org/telegram/messenger/RichMessageLayout.java"
LAYOUT = LAYOUT_PATH.read_text(encoding="utf-8")
CELL = (JAVA / "org/telegram/ui/Cells/ChatMessageCell.java").read_text(encoding="utf-8")
THEME = (JAVA / "org/telegram/ui/ActionBar/Theme.java").read_text(encoding="utf-8")
TRANSLATION = (JAVA / "tw/nekomimi/nekogram/parts/MessageTrans.kt").read_text(encoding="utf-8")
RES = ROOT / "TMessagesProj/src/main/res"


def java_block(source, declaration):
    starts = [m.start() for m in re.finditer(re.escape(declaration), source)]
    if len(starts) != 1:
        raise AssertionError(f"Expected one declaration {declaration!r}; found {len(starts)}")
    opening = source.find("{", starts[0])
    if opening < 0:
        raise AssertionError(f"No method body for {declaration}")
    depth = 0
    in_string = False
    escaped = False
    for i in range(opening, len(source)):
        ch = source[i]
        if in_string:
            if escaped:
                escaped = False
            elif ch == "\\":
                escaped = True
            elif ch == '"':
                in_string = False
            continue
        if ch == '"':
            in_string = True
        elif ch == "{":
            depth += 1
        elif ch == "}":
            depth -= 1
            if depth == 0:
                return source[starts[0]:i + 1]
    raise AssertionError(f"Unclosed body for {declaration}")


class OfficialRichMessageMigration(unittest.TestCase):
    def test_document_lookup_handles_multiple_and_incomplete_document_vectors(self):
        self.assertIsNotNone(shutil.which("javac"), "JDK is required for extracted production-method test")
        method = java_block(LAYOUT, "public TLRPC.Document getDocument(long documentId)")
        harness = r'''import java.util.ArrayList;
class TLRPC {
    static class Document {
        final long id;
        Document(long id) { this.id = id; }
    }
}
class TL_iv {
    static class RichMessage {
        ArrayList<TLRPC.Document> documents;
    }
}
class RichMessageLayout {
    TL_iv.RichMessage richMessage;
''' + method + r'''
    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        RichMessageLayout layout = new RichMessageLayout();
        check(layout.getDocument(1) == null, "null message is safe");
        layout.richMessage = new TL_iv.RichMessage();
        check(layout.getDocument(1) == null, "null document vector is safe");
        layout.richMessage.documents = new ArrayList<>();
        layout.richMessage.documents.add(null);
        layout.richMessage.documents.add(new TLRPC.Document(1));
        layout.richMessage.documents.add(new TLRPC.Document(2));
        check(layout.getDocument(2).id == 2, "second document is found independently");
        check(layout.getDocument(3) == null, "missing document returns null");
        System.out.println("PASS: production getDocument handles multi-document and incomplete vectors");
    }
}
'''
        with tempfile.TemporaryDirectory(prefix="rich-message-13-4-") as directory:
            source = Path(directory) / "RichMessageLayoutHarness.java"
            source.write_text(harness, encoding="utf-8")
            compiled = subprocess.run(["javac", "--release", "17", str(source)], capture_output=True, text=True)
            self.assertEqual(0, compiled.returncode, compiled.stdout + compiled.stderr)
            result = subprocess.run(["java", "-cp", directory, "RichMessageLayout"], capture_output=True, text=True, timeout=10)
            self.assertEqual(0, result.returncode, result.stdout + result.stderr)
            self.assertIn("PASS: production", result.stdout)

    def test_official_baseline_and_target_block_dispatch_are_present(self):
        self.assertIn("Telegram Android 13.4.6 (7421), commit 4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7", LAYOUT)
        self.assertIn("private RichBlock emitBlock(TL_iv.PageBlock pageBlock", LAYOUT)
        self.assertIn("pageBlock instanceof TL_iv.pageBlockGroup", LAYOUT)
        self.assertIn("typingSegment", LAYOUT)
        self.assertIn("setStrippedLocation", LAYOUT)
        self.assertIn("pageBlock instanceof TL_iv.pageBlockDocument", LAYOUT)
        self.assertIn("new RichDocumentBlock(", LAYOUT)
        self.assertIn("pageBlock instanceof TL_iv.pageBlockDetails", LAYOUT)
        self.assertIn("new RichDetailsBlock(", LAYOUT)
        self.assertIn("pageBlock instanceof TL_iv.pageBlockBlockquote", LAYOUT)
        self.assertIn("new RichTextBlockQuote(", LAYOUT)
        self.assertIn("RichButtonRowBlock", LAYOUT)

    def test_transition_and_delegate_adapters_match_the_current_cell(self):
        self.assertIn("ChatMessageCell.TransitionParams", LAYOUT)
        self.assertNotIn("ChatMessageTransitionParams", LAYOUT)
        self.assertIn("public boolean isCompactIn() { return false; }", LAYOUT)
        for callback in (
            "didPressAppUpdateButton",
            "didPressRichCodeCopy",
            "didPressRichDocumentOptions",
            "canSaveRichDocument",
        ):
            self.assertIn(callback, CELL)
        self.assertIn("setChatMessageCellDelegate(ChatMessageCell cell", LAYOUT)

    def test_translation_cache_is_only_a_text_and_invalidation_adapter(self):
        self.assertIn("RichMessageTransHelper.isTranslated(messageObject)", LAYOUT)
        self.assertIn("RichMessageTransHelper.getTranslatedLanguage(messageObject)", LAYOUT)
        self.assertIn("RichMessageTransHelper.getCachedTranslation(messageObject, plainText)", LAYOUT)
        self.assertIn("translated != newTranslated", LAYOUT)
        self.assertIn("!TextUtils.equals(translatedLanguage, newTranslatedLanguage)", LAYOUT)

    def test_new_official_theme_aliases_and_resources_exist(self):
        keys = (
            "key_chat_inArticleCodeBackground", "key_chat_outArticleCodeBackground",
            "key_chat_inArticleDetailsArrow", "key_chat_outArticleDetailsArrow",
            "key_chat_inArticleDetailsLine", "key_chat_outArticleDetailsLine",
            "key_chat_inDivider", "key_chat_outDivider",
            "key_chat_inTableBackground", "key_chat_outTableBackground",
            "key_chat_inTableBorder", "key_chat_outTableBorder",
        )
        for key in keys:
            self.assertIn(key, THEME)
        for name in (
            "mini_inline_arrow_16", "mini_inline_copy_16", "mini_inline_profile_16",
            "mini_inline_switch_16", "send_plane_26", "large_unsupported",
        ):
            self.assertTrue(any((RES / "drawable").glob(name + ".*")), f"missing drawable {name}")
        for name in ("arrow_more", "bot_card", "bot_webview", "map_pin", "mini_quote", "msg_copy"):
            self.assertTrue(any(RES.glob("drawable-*/" + name + ".webp")), f"missing density drawable {name}")
        strings = (RES / "values/strings.xml").read_text(encoding="utf-8")
        for name in ("AccDescrIVButtons", "UnsupportedBlockMessage", "UnsupportedBlockTitle", "UnsupportedUpdate"):
            self.assertIn(f'name="{name}"', strings)

    def test_translation_walk_remains_null_safe_for_nested_vectors(self):
        for guard in (
            "block.blocks?.forEach",
            "block.items?.forEach",
            "item.blocks?.forEach",
            "block.rows?.forEach",
            "row?.cells?.forEach",
            "richText.texts?.forEach",
        ):
            self.assertIn(guard, TRANSLATION)


if __name__ == "__main__":
    unittest.main(verbosity=2)
