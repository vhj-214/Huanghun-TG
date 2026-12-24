#!/usr/bin/env python3
"""Execute VoIPService's real signaling methods in a small JVM harness.

Run: python3 .github/test_official_voip_signaling.py
Requires a JDK (javac + java), not Android/Gradle. The state machine is extracted
verbatim from production source; only TL data, native delivery and logging are
stubbed. Source checks below additionally verify Android lifecycle wiring, but
are NOT a substitute for the executable behavior/concurrency tests.

Reference: telegram/master (4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7),
TMessagesProj/src/main/java/org/telegram/messenger/voip/VoIPService.java.
"""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SOURCE_PATH = ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/voip/VoIPService.java"
SOURCE = SOURCE_PATH.read_text(encoding="utf-8")


def production_method(signature):
    """Extract a complete Java method, ignoring braces in comments/strings."""
    start = SOURCE.index(signature)
    opening = SOURCE.index("{", start)
    tokens = re.compile(r'//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|[{}]')
    depth = 0
    for match in tokens.finditer(SOURCE, opening):
        token = match.group()
        if token == "{":
            depth += 1
        elif token == "}":
            depth -= 1
            if depth == 0:
                return SOURCE[start:match.end()]
    raise AssertionError(f"Unterminated production method: {signature}")


def production_fields():
    start = SOURCE.index("private final Object signalingLock")
    last = "private boolean signalingStopped;"
    end = SOURCE.index(last, start) + len(last)
    return SOURCE[start:end]


HARNESS = r'''
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public class SignalingHarness {
    static class TL_update {
        static class TL_updatePhoneCallSignalingData {
            long phone_call_id;
            byte[] data;
        }
    }
    static class BuildVars { static boolean LOGS_ENABLED = true; }
    static class FileLog { static void d(String message) {} }
    static class NativeInstance {
        final List<Integer> received = new ArrayList<>();
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        boolean blockFirst;
        volatile boolean stopped;
        void onSignalingDataReceive(byte[] data) {
            check(!stopped, "delivered to a stopped native instance");
            if (blockFirst && received.isEmpty()) {
                entered.countDown();
                await(release);
            }
            check(!stopped, "instance stopped during an in-flight delivery");
            received.add((data[0] & 255) | ((data[1] & 255) << 8));
        }
    }
    static class VoIPService {
        // PRODUCTION_FIELDS
        // PRODUCTION_METHODS
    }
    static final AtomicReference<Throwable> threadFailure = new AtomicReference<>();
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static void await(CountDownLatch latch) {
        try {
            check(latch.await(5, TimeUnit.SECONDS), "latch timed out");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AssertionError(ex);
        }
    }
    static Thread start(Runnable action) {
        Thread thread = new Thread(() -> {
            try { action.run(); }
            catch (Throwable error) { threadFailure.compareAndSet(null, error); }
        });
        thread.setDaemon(true);
        thread.start();
        return thread;
    }
    static void join(Thread thread) {
        try { thread.join(5000); }
        catch (InterruptedException ex) { throw new AssertionError(ex); }
        check(!thread.isAlive(), "worker timed out");
        if (threadFailure.get() != null) throw new AssertionError(threadFailure.get());
    }
    static void blocked(Thread thread) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (thread.getState() != Thread.State.BLOCKED && System.nanoTime() < deadline) {
            check(thread.isAlive(), "worker finished instead of waiting for signalingLock");
            Thread.yield();
        }
        check(thread.getState() == Thread.State.BLOCKED, "worker did not acquire the same monitor");
    }
    static TL_update.TL_updatePhoneCallSignalingData packet(long callId, int value) {
        TL_update.TL_updatePhoneCallSignalingData data = new TL_update.TL_updatePhoneCallSignalingData();
        data.phone_call_id = callId;
        data.data = new byte[]{(byte) value, (byte) (value >> 8)};
        return data;
    }
    static void received(NativeInstance instance, Integer... expected) {
        check(instance.received.equals(Arrays.asList(expected)),
            "expected " + Arrays.toString(expected) + ", got " + instance.received);
    }
    static void earlyReplay() {
        VoIPService service = new VoIPService();
        NativeInstance nativeCall = new NativeInstance();
        service.onSignalingData(packet(41, 1));
        service.onSignalingData(packet(99, 90));
        service.onSignalingData(packet(41, 2));
        check(service.pendingSignalingData.size() == 3, "early packets were dropped");
        service.attachSignalingTarget(nativeCall, 41);
        received(nativeCall, 1, 2);
        check(service.pendingSignalingData.isEmpty(), "attach did not release all buffered packets");
        check(service.signalingTarget == nativeCall && service.signalingTargetCallId == 41,
            "attach did not publish the target and call ID");
        service.onSignalingData(packet(41, 3));
        service.onSignalingData(packet(99, 91));
        received(nativeCall, 1, 2, 3);
        check(service.pendingSignalingData.isEmpty(), "wrong live call was buffered");
    }
    static void boundedQueue() {
        VoIPService service = new VoIPService();
        int limit = VoIPService.MAX_PENDING_SIGNALING_DATA;
        check(limit == 256, "official startup packet limit changed");
        for (int i = 0; i < limit + 500; i++) service.onSignalingData(packet(41, i));
        check(service.pendingSignalingData.size() == limit, "queue is not bounded");
        NativeInstance nativeCall = new NativeInstance();
        service.attachSignalingTarget(nativeCall, 41);
        check(nativeCall.received.size() == limit, "bounded replay has the wrong size");
        for (int i = 0; i < limit; i++) {
            check(nativeCall.received.get(i) == i, "overflow replaced/reordered an earlier packet");
        }
        check(service.pendingSignalingData.isEmpty(), "bounded replay leaked packets");
        service.onSignalingData(packet(41, 999));
        check(nativeCall.received.get(limit) == 999, "overflow disabled subsequent live signaling");
    }
    static void wrongCallIsolation() {
        VoIPService service = new VoIPService();
        service.onSignalingData(packet(99, 1));
        NativeInstance nativeCall = new NativeInstance();
        service.attachSignalingTarget(nativeCall, 41);
        received(nativeCall);
        check(service.pendingSignalingData.isEmpty(), "foreign-call backlog survived attach");
        service.onSignalingData(packet(99, 2));
        received(nativeCall);
        check(service.pendingSignalingData.isEmpty(), "foreign call was queued after attach");
    }
    static void terminalCleanup() {
        VoIPService early = new VoIPService();
        early.onSignalingData(packet(41, 1));
        early.detachSignalingTarget();
        early.onSignalingData(packet(41, 2));
        NativeInstance late = new NativeInstance();
        early.attachSignalingTarget(late, 41);
        check(early.pendingSignalingData.isEmpty(), "terminal updates refilled the startup queue");
        check(early.signalingTarget == null && early.signalingTargetCallId == 0,
            "late attach resurrected a terminated call");
        received(late);
        VoIPService active = new VoIPService();
        NativeInstance nativeCall = new NativeInstance();
        active.attachSignalingTarget(nativeCall, 41);
        active.onSignalingData(packet(41, 1));
        active.detachSignalingTarget();
        nativeCall.stopped = true;
        for (int i = 0; i < 1000; i++) active.onSignalingData(packet(41, i));
        active.detachSignalingTarget(); // cleanup is idempotent
        received(nativeCall, 1);
        check(active.signalingStopped && active.signalingTarget == null
            && active.signalingTargetCallId == 0 && active.pendingSignalingData.isEmpty(),
            "terminal state retained native/packet references");
    }
    static void nullPayload() {
        VoIPService service = new VoIPService();
        service.onSignalingData(null);
        TL_update.TL_updatePhoneCallSignalingData malformed = packet(41, 1);
        malformed.data = null;
        service.onSignalingData(malformed);
        check(service.pendingSignalingData.isEmpty(), "null payload entered the queue");
        NativeInstance nativeCall = new NativeInstance();
        service.attachSignalingTarget(nativeCall, 41);
        service.onSignalingData(null);
        service.onSignalingData(malformed);
        received(nativeCall);
    }
    static void replayIsAtomic() {
        VoIPService service = new VoIPService();
        service.onSignalingData(packet(41, 1));
        service.onSignalingData(packet(41, 2));
        NativeInstance nativeCall = new NativeInstance();
        nativeCall.blockFirst = true;
        Thread attach = start(() -> service.attachSignalingTarget(nativeCall, 41));
        await(nativeCall.entered);
        Thread live = start(() -> service.onSignalingData(packet(41, 3)));
        try { blocked(live); }
        finally { nativeCall.release.countDown(); }
        join(attach);
        join(live);
        received(nativeCall, 1, 2, 3);
        check(service.pendingSignalingData.isEmpty(), "concurrent replay leaked its backlog");
    }
    static void detachWaitsForDelivery() {
        VoIPService service = new VoIPService();
        NativeInstance nativeCall = new NativeInstance();
        nativeCall.blockFirst = true;
        service.attachSignalingTarget(nativeCall, 41);
        Thread delivery = start(() -> service.onSignalingData(packet(41, 1)));
        await(nativeCall.entered);
        Thread teardown = start(() -> {
            service.detachSignalingTarget();
            nativeCall.stopped = true; // exactly the production detach-before-stop ordering
        });
        try { blocked(teardown); }
        finally { nativeCall.release.countDown(); }
        join(delivery);
        join(teardown);
        service.onSignalingData(packet(41, 2));
        received(nativeCall, 1);
        check(service.pendingSignalingData.isEmpty(), "late delivery after stop was retained");
    }
    static void concurrentBound() {
        VoIPService service = new VoIPService();
        List<Thread> workers = new ArrayList<>();
        CountDownLatch go = new CountDownLatch(1);
        for (int t = 0; t < 8; t++) {
            final int base = t * 1000;
            workers.add(start(() -> {
                await(go);
                for (int i = 0; i < 1000; i++) service.onSignalingData(packet(41, base + i));
            }));
        }
        go.countDown();
        for (Thread worker : workers) join(worker);
        check(service.pendingSignalingData.size() == 256, "concurrent receive exceeded/lost the bound");
        NativeInstance nativeCall = new NativeInstance();
        service.attachSignalingTarget(nativeCall, 41);
        check(nativeCall.received.size() == 256, "concurrent backlog was not replayed exactly once");
        check(new HashSet<>(nativeCall.received).size() == 256, "concurrent replay duplicated a packet");
    }
    public static void main(String[] args) {
        switch (args[0]) {
            case "earlyReplay": earlyReplay(); break;
            case "boundedQueue": boundedQueue(); break;
            case "wrongCallIsolation": wrongCallIsolation(); break;
            case "terminalCleanup": terminalCleanup(); break;
            case "nullPayload": nullPayload(); break;
            case "replayIsAtomic": replayIsAtomic(); break;
            case "detachWaitsForDelivery": detachWaitsForDelivery(); break;
            case "concurrentBound": concurrentBound(); break;
            default: throw new AssertionError("Unknown case: " + args[0]);
        }
        System.out.println("PASS production Java: " + args[0]);
    }
}
'''


class ProductionSignalingTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        for tool in ("javac", "java"):
            if not shutil.which(tool):
                raise RuntimeError(f"{tool} is required: install a JDK (tests cannot silently skip execution)")
        cls.workspace = tempfile.TemporaryDirectory(prefix="voip-signaling-")
        cls.addClassCleanup(cls.workspace.cleanup)
        signatures = [
            "public void onSignalingData(TL_update.TL_updatePhoneCallSignalingData data)",
            "private void attachSignalingTarget(NativeInstance instance, long callId)",
            "private void detachSignalingTarget()",
        ]
        harness = HARNESS.replace("// PRODUCTION_FIELDS", production_fields()).replace(
            "// PRODUCTION_METHODS", "\n".join(production_method(signature) for signature in signatures)
        )
        java_path = Path(cls.workspace.name) / "SignalingHarness.java"
        java_path.write_text(harness, encoding="utf-8")
        result = subprocess.run(
            ["javac", "--release", "8", "-Xlint:all,-options", "-Werror", "-d", cls.workspace.name, str(java_path)],
            capture_output=True, text=True, timeout=30,
        )
        if result.returncode:
            raise AssertionError(f"Production Java compilation failed:\n{result.stdout}{result.stderr}")

    def run_case(self, name):
        result = subprocess.run(
            ["java", "-ea", "-cp", self.workspace.name, "SignalingHarness", name],
            capture_output=True, text=True, timeout=20,
        )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn(f"PASS production Java: {name}", result.stdout)

    def test_early_fifo_replay_and_live_delivery(self):
        self.run_case("earlyReplay")

    def test_official_256_packet_bound_drops_new_overflow(self):
        self.run_case("boundedQueue")

    def test_call_id_isolation_before_and_after_attach(self):
        self.run_case("wrongCallIsolation")

    def test_terminal_clear_late_receive_and_late_attach(self):
        self.run_case("terminalCleanup")

    def test_null_data_is_not_delivered(self):
        self.run_case("nullPayload")

    def test_replay_and_live_delivery_share_one_lock(self):
        self.run_case("replayIsAtomic")

    def test_detach_waits_for_inflight_native_delivery(self):
        self.run_case("detachWaitsForDelivery")

    def test_concurrent_receivers_cannot_exceed_bound(self):
        self.run_case("concurrentBound")


class LifecycleWiringTests(unittest.TestCase):
    """Supplement JVM behavior tests with checks of Android-only call sites."""
    def test_attach_is_after_native_creation_and_all_listeners(self):
        body = production_method("private void initiateActualEncryptedCall()")
        attach = body.index("attachSignalingTarget(tgVoip[CAPTURE_DEVICE_CAMERA], privateCall.id)")
        for prerequisite in ("Instance.makeInstance(", "setOnStateUpdatedListener(",
                             "setOnSignalBarsUpdatedListener(", "setOnSignalDataListener(",
                             "setOnRemoteMediaStateUpdatedListener(", "setMuteMicrophone(micMute)"):
            self.assertLess(body.index(prerequisite), attach)

    def test_cleanup_precedes_native_stop_or_handover(self):
        destroy = production_method("public void onDestroy()")
        self.assertLess(destroy.index("detachSignalingTarget()"), destroy.index(".stop()"))
        convert = production_method("public void convertToConferenceCall(boolean video, HashSet<Long> inviteUserIds)")
        self.assertLess(convert.index("detachSignalingTarget()"), convert.index("convertingVoip ="))
        update = production_method("public void onCallUpdated(TL_phone.PhoneCall phoneCall)")
        discarded = update[update.index("if (phoneCall instanceof TL_phone.TL_phoneCallDiscarded)"):]
        self.assertLess(discarded.index("detachSignalingTarget()"), discarded.index("convertingVoip ="))
        self.assertLess(discarded.index("detachSignalingTarget()"), discarded.index("dispatchStateChanged(STATE_BUSY)"))

    def test_all_terminal_entrypoints_clear_before_async_work(self):
        for signature in ("private void callEnded()", "private void callFailed(String error)",
                          "public void declineIncomingCall(int reason, final Runnable onDone)"):
            with self.subTest(signature=signature):
                body = production_method(signature)
                self.assertEqual(body.split("{", 1)[1].lstrip().splitlines()[0], "detachSignalingTarget();")

    def test_gpl_header_remains(self):
        self.assertTrue(SOURCE.startswith("/*\n * This is the source code of Telegram"))
        self.assertIn("It is licensed under GNU GPL v. 2 or later.", SOURCE.split("*/", 1)[0])


if __name__ == "__main__":
    unittest.main(verbosity=2)
