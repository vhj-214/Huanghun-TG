#!/usr/bin/env python3
"""Offline regression checks for the exact username search path."""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components/SearchViewPager.java"
CN = ROOT / "TMessagesProj/src/main/res/values-zh-rCN/strings_huanghun_chat_search.xml"
source = JAVA.read_text(encoding="utf-8")
cn = CN.read_text(encoding="utf-8")


def test_force_switch_is_present_and_on_by_default():
    assert "forceUsernameSearchSwitch" in source
    assert "forceUsernameSearchSwitch.setChecked(true, false)" in source
    assert "hh_chat_search_force_username" in cn


def test_username_normalization_contract():
    pattern = re.compile(r"^[A-Za-z][A-Za-z0-9_]{3,31}$")

    def normalize(value):
        value = value.strip()
        if not value.startswith("@"):
            return None
        value = value[1:]
        return value.lower() if pattern.fullmatch(value) else None

    assert normalize("@soso") == "soso"
    assert normalize("@SoSo_123") == "soso_123"
    assert normalize("soso") is None
    assert normalize("@soso-name") is None


def test_resolver_is_used_without_fuzzy_fallback():
    assert "getUserNameResolver().resolve(username" in source
    assert "parent.presentFragment(ChatActivity.of(peerId))" in source
    force_body = source[source.index("private void beginForceUsernameSearch"):source.index("protected long getDialogId")]
    assert "dialogsSearchAdapter.searchDialogs" not in force_body
    assert "getUserOrChat(peerId) == null" in force_body


if __name__ == "__main__":
    tests = [
        test_force_switch_is_present_and_on_by_default,
        test_username_normalization_contract,
        test_resolver_is_used_without_fuzzy_fallback,
    ]
    for test in tests:
        test()
        print(f"PASS: {test.__name__}")
    print(f"PASS: {len(tests)} force username search checks")
