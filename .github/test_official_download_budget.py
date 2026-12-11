#!/usr/bin/env python3
"""Executable download-budget reference and JNI-safety tests.

Run: python3 .github/test_official_download_budget.py -v

If the production budget header exists locally, compile that exact header.
Otherwise compile the pinned official production header obtained with git show.
The latter is REFERENCE coverage, not evidence that local downloads use budgets;
test_local_budget_is_integrated is explicitly skipped until integration exists.
No Android SDK, network access or repository mutation is required. g++ is required.
"""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
OFFICIAL = "4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7"
NATIVE = ROOT / "TMessagesProj/jni/tgnet"
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/tgnet/ConnectionsManager.java"
WRAPPER = ROOT / "TMessagesProj/jni/TgNetWrapper.cpp"
HEADER = NATIVE / "DownloadRequestBudget.h"

HARNESS = r'''
#include "DownloadRequestBudget.h"
#include <cstdint>
#include <cstdlib>
#include <iostream>
#include <limits>
#include <string>

static const uint32_t MiB = 1024u * 1024u;
static void check(bool ok, const char *message) {
    if (!ok) {
        std::cerr << message << '\n';
        std::exit(1);
    }
}

int main(int argc, char **argv) {
    if (argc != 2) return 2;
    const std::string test = argv[1];
    if (test == "free") {
        DownloadRequestBudget b(false);
        check(b.acquire(1, false, MiB), "first free chunk rejected");
        check(b.acquire(1, false, MiB), "exact 2 MiB rejected");
        check(!b.acquire(1, false, 1), "free limit exceeded");
    } else if (test == "premium") {
        DownloadRequestBudget b(true);
        for (int i = 0; i < 16; ++i)
            check(b.acquire(1, false, MiB), "premium limit below 16 MiB");
        check(!b.acquire(1, false, 1), "premium limit exceeded");
    } else if (test == "small_and_dc") {
        DownloadRequestBudget b(false);
        check(b.acquire(1, false, 2 * MiB), "normal budget unavailable");
        check(b.acquire(1, true, 2 * MiB), "small requests share normal budget");
        check(!b.acquire(1, true, 1), "small budget is unbounded");
        check(b.acquire(2, false, 2 * MiB), "DCs incorrectly share budget");
        check(b.acquire(2, true, 2 * MiB), "DC/small pair not independent");
    } else if (test == "zero_and_rejection") {
        DownloadRequestBudget b(false);
        check(!b.acquire(1, false, 2 * MiB + 1), "oversized chunk admitted");
        check(b.acquire(1, false, 2 * MiB), "rejection consumed budget");
        check(b.acquire(1, false, 0), "control request blocked at limit");
        check(!b.acquire(1, false, 1), "zero request changed admission state");
        check(!b.acquire(2, false, std::numeric_limits<uint32_t>::max()),
              "UINT32_MAX bypassed limit");
        check(b.acquire(2, false, 2 * MiB), "huge rejection consumed budget");
    } else if (test == "running_accounting") {
        DownloadRequestBudget b(false);
        b.account(1, false, MiB);
        check(b.acquire(1, false, MiB), "running snapshot lost available bytes");
        check(!b.acquire(1, false, 1), "running bytes not reserved");
        b.account(2, false, 3 * MiB);
        check(!b.acquire(2, false, 1), "over-limit running snapshot admitted bytes");
        check(b.acquire(2, false, 0), "over-limit snapshot blocked control RPC");
    } else if (test == "overflow") {
        DownloadRequestBudget b(false);
        b.account(1, false, std::numeric_limits<uint32_t>::max());
        b.account(1, false, 1);
        check(!b.acquire(1, false, 1), "running byte sum wrapped at 32 bits");
        check(b.acquire(1, true, 2 * MiB), "overflow leaked into small class");
    } else if (test == "fresh_snapshot") {
        // Model successive queue passes. The production queue must supply the
        // surviving running requests; the helper owns no persistent reservations.
        DownloadRequestBudget before(false);
        before.account(1, false, 2 * MiB);
        check(!before.acquire(1, false, 1), "initial snapshot not full");
        DownloadRequestBudget afterCancellation(false);
        check(afterCancellation.acquire(1, false, 2 * MiB), "reservation leaked");
        DownloadRequestBudget afterMigration(false);
        afterMigration.account(2, false, MiB);
        check(afterMigration.acquire(1, false, 2 * MiB), "old DC reservation leaked");
        check(afterMigration.acquire(2, false, MiB), "new DC snapshot incorrect");
        check(!afterMigration.acquire(2, false, 1), "migrated running bytes lost");
        DownloadRequestBudget afterDowngrade(false);
        afterDowngrade.account(1, false, 16 * MiB);
        check(!afterDowngrade.acquire(1, false, 1), "premium downgrade ignored");
    } else {
        return 2;
    }
    return 0;
}
'''


class DownloadBudgetHostTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        compiler = shutil.which("g++")
        if compiler is None:
            raise RuntimeError("g++ is required; this test must execute C++, not just scan text")
        cls.tmp = tempfile.TemporaryDirectory(prefix="tg-download-budget-")
        cls.addClassCleanup(cls.tmp.cleanup)
        directory = Path(cls.tmp.name)
        if HEADER.exists():
            header = HEADER.read_text(encoding="utf-8")
            print("C++ budget coverage: LOCAL production header", file=sys.stderr)
        else:
            header = subprocess.run(
                ["git", "show", f"{OFFICIAL}:TMessagesProj/jni/tgnet/DownloadRequestBudget.h"],
                cwd=ROOT, check=True, capture_output=True, text=True,
            ).stdout
            print("C++ budget coverage: PINNED OFFICIAL REFERENCE ONLY; local JNI integration is absent",
                  file=sys.stderr)
        (directory / "DownloadRequestBudget.h").write_text(header, encoding="utf-8")
        (directory / "host.cpp").write_text(HARNESS, encoding="utf-8")
        cls.executable = directory / "budget-test"
        subprocess.run(
            [compiler, "-std=c++11", "-Wall", "-Wextra", "-Werror", "-pedantic",
             "-fsanitize=undefined", "-fno-sanitize-recover=undefined",
             str(directory / "host.cpp"), "-o", str(cls.executable)],
            check=True, capture_output=True, text=True, timeout=60,
        )

    def run_case(self, case):
        result = subprocess.run([str(self.executable), case], capture_output=True, text=True, timeout=10)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_free_two_mib(self):
        self.run_case("free")

    def test_premium_sixteen_mib(self):
        self.run_case("premium")

    def test_small_class_and_dc_independence(self):
        self.run_case("small_and_dc")

    def test_zero_controls_and_non_consuming_rejection(self):
        self.run_case("zero_and_rejection")

    def test_running_requests_accounted(self):
        self.run_case("running_accounting")

    def test_running_sum_does_not_wrap_uint32(self):
        self.run_case("overflow")

    def test_fresh_snapshot_cancellation_migration_and_downgrade(self):
        self.run_case("fresh_snapshot")


class DownloadBudgetIntegrationSafetyTest(unittest.TestCase):
    def test_current_jni_signature_matches_registration_and_bridge(self):
        java = JAVA.read_text(encoding="utf-8")
        wrapper = WRAPPER.read_text(encoding="utf-8")
        declaration = re.search(r"native void native_sendRequest\(([^)]*)\)", java)
        self.assertIsNotNone(declaration)
        java_types = [p.strip().split()[0] for p in declaration.group(1).split(",")]
        type_codes = {"int": "I", "long": "J", "boolean": "Z"}
        descriptor = "(" + "".join(type_codes[t] for t in java_types) + ")V"
        registration = re.search(r'\{"native_sendRequest",\s*"([^"]+)"', wrapper)
        self.assertIsNotNone(registration)
        self.assertEqual(registration.group(1), descriptor,
                         "Changing only Java breaks RegisterNatives at library load")
        bridge = re.search(r"void sendRequest\(([^)]*)\)", wrapper)
        self.assertIsNotNone(bridge)
        bridge_types = [p.strip().split()[0] for p in bridge.group(1).split(",")][2:]
        native_types = {"int": "jint", "long": "jlong", "boolean": "jboolean"}
        self.assertEqual(bridge_types, [native_types[t] for t in java_types])

    def test_no_partially_enabled_metadata_route(self):
        java = JAVA.read_text(encoding="utf-8")
        native = (NATIVE / "ConnectionsManager.cpp").read_text(encoding="utf-8")
        # A header on its own is not an enabled route. Once either side starts
        # using metadata, every ABI/dependency link must land atomically.
        if "getDownloadSize" not in native and "int downloadSize =" not in java:
            return
        self.assertIn("int requestToken, int downloadSize", java)
        self.assertIn("jint token, jint downloadSize", WRAPPER.read_text(encoding="utf-8"))
        self.assertIn("request->downloadSize =", WRAPPER.read_text(encoding="utf-8"))
        self.assertIn("uint32_t downloadSize = 0", (NATIVE / "MTProtoScheme.h").read_text(encoding="utf-8"))
        self.assertTrue(HEADER.exists(), "queue integration requires the budget helper")

    @unittest.skipUnless(HEADER.exists(),
                         "BLOCKED: official byte budget is not integrated; TgNetWrapper.cpp is outside authorized scope")
    def test_local_budget_is_integrated(self):
        native = (NATIVE / "ConnectionsManager.cpp").read_text(encoding="utf-8")
        java = JAVA.read_text(encoding="utf-8")
        wrapper = WRAPPER.read_text(encoding="utf-8")
        self.assertIn("DownloadRequestBudget downloadBudget(currentUserPremium)", native)
        self.assertIn("downloadBudget.account(", native)
        self.assertIn("downloadBudget.acquire(", native)
        self.assertIn("RequestFlagDownloadByteBudget", java)
        self.assertIn("request->downloadSize =", wrapper)
        snapshot = native.index("DownloadRequestBudget downloadBudget(currentUserPremium)")
        running = native.index("for (auto iter = runningRequests.begin();", native.index("void ConnectionsManager::processRequestQueue("))
        queued = native.index("for (auto iter = requestsQueue.begin();", snapshot)
        self.assertLess(running, snapshot)
        self.assertLess(snapshot, queued)
        self.assertIn("!request->cancelled", native[snapshot:queued])
        self.assertIn("RequestFlagSmallDownload", native[snapshot:queued])
        self.assertIn("DEFAULT_DATACENTER_ID ? currentDatacenterId", native[snapshot:queued])


if __name__ == "__main__":
    unittest.main()
