#!/usr/bin/env python3
"""Offline source-extraction regression tests; requires Python 3 and JDK 21+.

Run: python3 .github/test_protocol_entrypoints.py

Complete production Java methods / inner classes are extracted without rewriting
and compiled with ``javac --release 21`` in a temporary directory. Small recording
stubs replace Android, the UI queue, and native protocol operations; no Gradle,
network, Android SDK, account files, or real account data are used. These tests
exercise production callback / bridge control flow, NOT an Android build, actual
WebView integration, real file pickers, or device / emulator validation.
"""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[1]
JAVA_ROOT = ROOT / "TMessagesProj/src/main/java"
PAGER_SOURCE = JAVA_ROOT / "org/telegram/ui/ViewPagerActivity.java"
WEB_SOURCE = JAVA_ROOT / "com/Huanghun/protocol/maker/ProtocolWebUi.java"


# Preserve offsets while ignoring braces / declaration-looking text in comments
# and literals. Extraction returns the original, complete source block verbatim.
JAVA_NON_CODE = re.compile(
    r'//[^\n]*|/\*[\s\S]*?\*/|"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\''
)


def java_block(source, declaration):
    code = JAVA_NON_CODE.sub(lambda m: re.sub(r"[^\n]", " ", m.group()), source)
    starts = [m.start() for m in re.finditer(re.escape(declaration), code)]
    if len(starts) != 1:
        raise AssertionError(f"Expected one Java declaration {declaration!r}; found {len(starts)}")
    start = starts[0]
    opening = code.find("{", start)
    if opening < 0:
        raise AssertionError(f"Missing body for {declaration!r}")
    depth = 0
    for end in range(opening, len(code)):
        depth += (code[end] == "{") - (code[end] == "}")
        if depth == 0:
            return source[start:end + 1]
    raise AssertionError(f"Unterminated Java body for {declaration!r}")


COMMON_STUBS = {
    "android/content/Intent.java": """
package android.content;
public class Intent { public final Object identityToken = new Object(); }
""",
    "android/app/Activity.java": """
package android.app;
public class Activity {
    public boolean finishing, destroyed;
    public boolean isFinishing() {
        org.telegram.messenger.AndroidUtilities.requireUi(); return finishing;
    }
    public boolean isDestroyed() {
        org.telegram.messenger.AndroidUtilities.requireUi(); return destroyed;
    }
}
""",
    "android/webkit/JavascriptInterface.java": """
package android.webkit;
public @interface JavascriptInterface {}
""",
    "androidx/annotation/NonNull.java": """
package androidx.annotation;
public @interface NonNull {}
""",
    "org/telegram/messenger/AndroidUtilities.java": """
package org.telegram.messenger;
import java.util.ArrayDeque;
public class AndroidUtilities {
    public static final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    public static boolean onUi;
    public static void runOnUIThread(Runnable task) { queue.add(task); }
    public static void requireUi() {
        if (!onUi) throw new AssertionError("native/lifecycle work ran off UI queue");
    }
    public static void drain() {
        int count = 0;
        while (!queue.isEmpty()) {
            if (++count > 100) throw new AssertionError("unbounded UI queue");
            onUi = true;
            try { queue.remove().run(); } finally { onUi = false; }
        }
    }
}
""",
    "org/telegram/messenger/FileLog.java": """
package org.telegram.messenger;
import java.util.ArrayList;
public class FileLog {
    public static final ArrayList<Throwable> errors = new ArrayList<>();
    public static void e(Throwable error) { errors.add(error); }
}
""",
    "org/telegram/ui/ActionBar/BaseFragment.java": """
package org.telegram.ui.ActionBar;
import android.app.Activity;
import android.content.Intent;
import java.util.ArrayList;
public class BaseFragment {
    public static class Result {
        public final int requestCode, resultCode;
        public final Intent data;
        Result(int request, int result, Intent intent) {
            requestCode = request; resultCode = result; data = intent;
        }
    }
    public final ArrayList<Result> results = new ArrayList<>();
    public Activity activity = new Activity();
    public Object fragmentView;
    public Activity getParentActivity() {
        org.telegram.messenger.AndroidUtilities.requireUi(); return activity;
    }
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        results.add(new Result(requestCode, resultCode, data));
    }
    public void onResume() {}
    public void onPause() {}
    public void onTransitionAnimationStart(boolean open, boolean backward) {}
    public void onTransitionAnimationProgress(boolean open, float progress) {}
    public void onTransitionAnimationEnd(boolean open, boolean backward) {}
    public void onBecomeFullyVisible() {}
    public void onBecomeFullyHidden() {}
}
""",
    "org/telegram/ui/SettingsActivity.java": """
package org.telegram.ui;
public class SettingsActivity extends org.telegram.ui.ActionBar.BaseFragment {}
""",
    "com/Huanghun/HuanghunServiceActivity.java": """
package com.Huanghun;
public class HuanghunServiceActivity extends org.telegram.ui.ActionBar.BaseFragment {}
""",
    "org/telegram/ui/ActionBar/Theme.java": """
package org.telegram.ui.ActionBar;
public class Theme { public static boolean isCurrentThemeDark() { return true; } }
""",
    "org/json/JSONObject.java": r'''
package org.json;
public class JSONObject {
    public static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }
}
''',
}


PAGER_WRAPPER = r'''
package org.telegram.ui;
import android.content.Intent;
import androidx.annotation.NonNull;
import java.util.HashMap;
import org.telegram.ui.ActionBar.BaseFragment;
public class ViewPagerActivity extends BaseFragment {
    final HashMap<Integer, FragmentState> fragmentsArr = new HashMap<>();
    Pager viewPager;
    static class Pager { int position; int getCurrentPosition() { return position; } }
    static class CountingPager extends ViewPagerActivity {
        int lookups;
        @Override public BaseFragment getCurrentVisibleFragment() {
            lookups++;
            return super.getCurrentVisibleFragment();
        }
    }
__PRODUCTION__
    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    static CountingPager fresh() {
        CountingPager pager = new CountingPager();
        pager.viewPager = new Pager();
        pager.putFragmentAtPosition(0, new BaseFragment());
        pager.putFragmentAtPosition(1, new SettingsActivity());
        pager.putFragmentAtPosition(2, new BaseFragment());
        pager.viewPager.position = 1;
        return pager;
    }
    static void exactForwarding(int[] codes) {
        for (int code : codes) {
            for (int result : new int[]{-1, 0, 37, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
                for (boolean nullData : new boolean[]{false, true}) {
                    CountingPager pager = fresh();
                    Intent data = nullData ? null : new Intent();
                    Object token = data == null ? null : data.identityToken;
                    BaseFragment selected = pager.fragmentsArr.get(1).fragment;
                    pager.onActivityResultFragment(code, result, data);
                    check(pager.lookups == 1, "resolve current visible page exactly once");
                    check(selected.results.size() == 1, "delegate exactly once, including cancel/null data: " + code);
                    BaseFragment.Result seen = selected.results.get(0);
                    check(seen.requestCode == code, "request code preserved: " + code);
                    check(seen.resultCode == result, "result code preserved: " + result);
                    check(seen.data == data, "Intent object identity (including null) preserved");
                    check(data == null || seen.data.identityToken == token, "Intent payload untouched");
                    check(pager.results.isEmpty(), "do not also dispatch to the container/superclass");
                    check(pager.fragmentsArr.get(0).fragment.results.isEmpty(), "previous page untouched");
                    check(pager.fragmentsArr.get(2).fragment.results.isEmpty(), "other cached page untouched");
                }
            }
        }
    }
    static void selection() {
        CountingPager pager = fresh();
        BaseFragment old = pager.fragmentsArr.get(0).fragment;
        BaseFragment next = pager.fragmentsArr.get(1).fragment;
        Intent first = new Intent(), second = new Intent();
        pager.viewPager.position = 0;
        pager.onActivityResultFragment(5004, -1, first);
        pager.viewPager.position = 1;
        pager.onActivityResultFragment(5010, 0, second);
        check(old.results.size() == 1 && old.results.get(0).data == first, "first selected page only");
        check(next.results.size() == 1 && next.results.get(0).data == second, "new selection, not stale cached page");
        check(pager.lookups == 2 && pager.results.isEmpty(), "one lookup and dispatch per event");
        check(pager.fragmentsArr.get(2).fragment.results.isEmpty(), "never broadcast to hidden page");
    }
    static void noVisible() {
        for (int state = 0; state < 5; state++) {
            CountingPager pager = fresh();
            switch (state) {
                case 0 -> pager.viewPager = null;
                case 1 -> pager.fragmentsArr.clear();
                case 2 -> pager.fragmentsArr.put(1, null);
                case 3 -> pager.putFragmentAtPosition(1, null);
                case 4 -> pager.viewPager.position = 99;
            }
            pager.onActivityResultFragment(5005, 0, null);
            pager.onActivityResultFragment(5012, -1, new Intent());
            check(pager.lookups == 2, "absent page resolved safely");
            check(pager.results.isEmpty(), "absent page does not dispatch to super");
            for (FragmentState cached : pager.fragmentsArr.values()) {
                if (cached != null && cached.fragment != null) {
                    check(cached.fragment.results.isEmpty(), "no fallback to hidden page");
                }
            }
        }
    }
    public static void main(String[] args) {
        switch (args[0]) {
            case "conversion" -> exactForwarding(new int[]{5004, 5005, 5006});
            case "passkey" -> exactForwarding(new int[]{5010, 5011, 5012});
            case "transparent" -> exactForwarding(new int[]{0, -99, 42, Integer.MIN_VALUE, Integer.MAX_VALUE});
            case "selection" -> selection();
            case "absent" -> noVisible();
            default -> throw new AssertionError("unknown scenario: " + args[0]);
        }
        System.out.println("PASS ViewPagerActivity " + args[0]);
    }
}
'''


WEB_NATIVE_STUBS = r'''
class ProtocolBuildUi {
    record Call(String name, BaseFragment fragment, Object argument) {}
    static final ArrayList<Call> calls = new ArrayList<>();
    static Throwable failure;
    static void record(String name, BaseFragment fragment, Object argument) {
        AndroidUtilities.requireUi();
        calls.add(new Call(name, fragment, argument));
        if (failure instanceof RuntimeException runtime) throw runtime;
        if (failure instanceof Error error) throw error;
    }
    static void exportCurrentAccount(BaseFragment fragment) { record("export", fragment, null); }
    static void convertFromUi(BaseFragment fragment, String kind) { record("convert", fragment, kind); }
    static void externalExtractFromUi(BaseFragment fragment, boolean qr) { record("external", fragment, qr); }
    static void externalPasskeyFromUi(BaseFragment fragment, String kind) { record("passkey", fragment, kind); }
    static void localPasskeyFromUi(BaseFragment fragment) { record("localPasskey", fragment, null); }
}
class ProtocolConverter {
    static String describe(Throwable error) { return "stub-description:" + error.getMessage(); }
}
class ProtocolShareHelper {
    static boolean share(BaseFragment fragment, ArrayList<File> files) {
        throw new AssertionError("share is outside the entrypoint scenarios");
    }
}
'''


WEB_WRAPPER = r'''
package com.Huanghun.protocol.maker;
import android.app.Activity;
import android.webkit.JavascriptInterface;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
public final class ProtocolWebUi {
    private static ProtocolWebUi current;
    private final WeakReference<BaseFragment> fragmentRef;
    private final boolean settingsMode;
    private boolean pageReady, released;
    private final ArrayList<File> resultFiles = new ArrayList<>();
    final ArrayList<String> scripts = new ArrayList<>();
    private void callJs(String script) { scripts.add(script); }
    private void applyReportedHeight(float height) {}
    public static void dismissCurrent() { current = null; }
__PRODUCTION__
    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    static ProtocolWebUi fresh(BaseFragment fragment, boolean settings) {
        check(AndroidUtilities.queue.isEmpty(), "previous UI queue was fully drained");
        ProtocolBuildUi.calls.clear();
        ProtocolBuildUi.failure = null;
        FileLog.errors.clear();
        ProtocolWebUi ui = new ProtocolWebUi(fragment, settings);
        current = ui;
        return ui;
    }
    static ProtocolWebUi live(BaseFragment fragment, boolean settings) {
        ProtocolWebUi ui = fresh(fragment, settings);
        ui.new Bridge().ready();
        check(!ui.pageReady && ui.scripts.isEmpty(), "ready must wait for UI queue");
        AndroidUtilities.drain();
        check(ui.pageReady, "production ready marks live page ready");
        ui.scripts.clear();
        return ui;
    }
    static void invoke(ProtocolWebUi ui, int action, String argument) {
        Bridge bridge = ui.new Bridge();
        switch (action) {
            case 0 -> bridge.exportLocal();
            case 1 -> bridge.convert(argument);
            case 2 -> bridge.external(argument);
            case 3 -> bridge.passkey(argument);
            case 4 -> bridge.localPasskey();
            default -> throw new AssertionError("unknown action");
        }
    }
    static void queued(ProtocolWebUi ui) {
        check(ProtocolBuildUi.calls.isEmpty(), "native action cannot execute on JS caller thread");
        check(ui.scripts.isEmpty(), "error cannot be presented before UI callback");
        check(AndroidUtilities.queue.size() == 1, "exactly one UI dispatch per bridge call");
    }
    static void oneNative(ProtocolWebUi ui, String name, BaseFragment fragment, Object argument) {
        check(ProtocolBuildUi.calls.size() == 1, "native delegate called exactly once: " + name);
        ProtocolBuildUi.Call call = ProtocolBuildUi.calls.get(0);
        check(call.name().equals(name), "correct native operation: " + name);
        check(call.fragment() == fragment, "original fragment instance forwarded");
        check(call.argument() == argument, "original kind / mode argument forwarded");
        check(ui.scripts.isEmpty() && FileLog.errors.isEmpty(), "success must not show/log an error");
    }
    static void oneError(ProtocolWebUi ui, String expected) {
        check(ui.scripts.size() == 1, "one visible error, not a silent idle page");
        check(ui.scripts.get(0).startsWith("HH.error("), "error reaches production presentError JS path");
        check(ui.scripts.get(0).contains(expected), "error includes reason: " + expected);
    }
    static void localSettings() {
        // Stub class names deliberately match the REAL SettingsActivity and legacy
        // service page, so a reintroduced instanceof restriction fails at runtime.
        for (BaseFragment fragment : new BaseFragment[]{new org.telegram.ui.SettingsActivity(),
                new com.Huanghun.HuanghunServiceActivity(), new BaseFragment()}) {
            ProtocolWebUi ui = live(fragment, true);
            ui.new Bridge().localPasskey();
            queued(ui);
            AndroidUtilities.drain();
            oneNative(ui, "localPasskey", fragment, null);
        }
    }
    static void settingsGuard() {
        for (int action : new int[]{0, 4}) {
            // Even the legacy subclass is not authorized when settingsMode=false.
            for (BaseFragment fragment : new BaseFragment[]{new org.telegram.ui.SettingsActivity(),
                    new com.Huanghun.HuanghunServiceActivity()}) {
                ProtocolWebUi ui = live(fragment, false);
                invoke(ui, action, null);
                queued(ui);
                AndroidUtilities.drain();
                check(ProtocolBuildUi.calls.isEmpty(), "settings-only action denied outside settingsMode");
                oneError(ui, "设置页");
                check(FileLog.errors.isEmpty(), "settings guard is not a native exception");
            }
        }
    }
    static void dispatch() {
        String[] names = {"export", "convert", "external", "passkey", "localPasskey"};
        for (int action = 0; action < names.length; action++) {
            for (String argument : new String[]{new String("tdata"), new String("telethon"),
                    new String("pyrogram"), new String("QR"), null}) {
                BaseFragment fragment = new org.telegram.ui.SettingsActivity();
                ProtocolWebUi ui = live(fragment, true);
                invoke(ui, action, argument);
                queued(ui);
                AndroidUtilities.drain();
                Object expected = switch (action) {
                    case 1, 3 -> argument;
                    case 2 -> Boolean.valueOf("qr".equalsIgnoreCase(argument));
                    default -> null;
                };
                oneNative(ui, names[action], fragment, expected);
            }
        }
        // Public conversions/external operations do not depend on settingsMode.
        for (int action : new int[]{1, 2, 3}) {
            BaseFragment fragment = new BaseFragment();
            ProtocolWebUi ui = live(fragment, false);
            String kind = new String("qr");
            invoke(ui, action, kind);
            queued(ui);
            AndroidUtilities.drain();
            oneNative(ui, names[action], fragment, action == 2 ? Boolean.TRUE : kind);
        }
    }
    static void invalidLifecycle() {
        for (int action = 0; action < 5; action++) {
            for (int state = 0; state < 4; state++) {
                BaseFragment fragment = new org.telegram.ui.SettingsActivity();
                ProtocolWebUi ui = live(fragment, true);
                invoke(ui, action, "qr");
                queued(ui);
                // Invalidate AFTER enqueuing: validation must happen on UI thread,
                // rather than capture a previously valid activity on JS thread.
                switch (state) {
                    case 0 -> ui.fragmentRef.clear(); // deterministic weak-ref loss, not GC timing
                    case 1 -> fragment.activity = null;
                    case 2 -> fragment.activity.finishing = true;
                    case 3 -> fragment.activity.destroyed = true;
                }
                AndroidUtilities.drain();
                check(ProtocolBuildUi.calls.isEmpty(), "invalid lifecycle cannot start native action");
                oneError(ui, "页面已失效");
                check(FileLog.errors.isEmpty(), "invalid lifecycle handled without exception");
            }
        }
    }
    static void staleActions() {
        for (int action = 0; action < 5; action++) {
            for (int state = 0; state < 3; state++) {
                BaseFragment fragment = new org.telegram.ui.SettingsActivity();
                ProtocolWebUi ui = live(fragment, true);
                invoke(ui, action, "qr");
                queued(ui);
                ProtocolWebUi replacement = new ProtocolWebUi(new BaseFragment(), true);
                replacement.pageReady = true;
                switch (state) {
                    case 0 -> ui.released = true;
                    case 1 -> current = null;
                    case 2 -> current = replacement;
                }
                // Stale pages must be ignored even when their activity is invalid;
                // otherwise presentError could corrupt the replacement page.
                fragment.activity = null;
                AndroidUtilities.drain();
                check(ProtocolBuildUi.calls.isEmpty(), "released/replaced bridge cannot run native action");
                check(ui.scripts.isEmpty() && replacement.scripts.isEmpty(), "stale action silently ignored on BOTH pages");
                check(FileLog.errors.isEmpty(), "stale page produces no error log");
            }
        }
    }
    static void nativeErrors() {
        String[] names = {"本机账号提取", "协议转换", "外部账号提取", "外部通行密钥制作", "本机密钥制作"};
        for (int action = 0; action < 5; action++) {
            for (Throwable failure : new Throwable[]{new IllegalStateException("synthetic native failure"),
                    new AssertionError("synthetic native error")}) {
                BaseFragment fragment = new org.telegram.ui.SettingsActivity();
                ProtocolWebUi ui = live(fragment, true);
                ui.resultFiles.add(new File("synthetic-not-read.zip"));
                ProtocolBuildUi.failure = failure;
                invoke(ui, action, "qr");
                queued(ui);
                AndroidUtilities.drain();
                check(ProtocolBuildUi.calls.size() == 1, "failing native operation invoked once, never retried");
                check(ProtocolBuildUi.calls.get(0).fragment() == fragment, "failed call still receives original fragment");
                check(FileLog.errors.size() == 1 && FileLog.errors.get(0) == failure, "original Throwable logged once");
                oneError(ui, names[action] + "未能启动：" + ProtocolConverter.describe(failure));
                check(ui.resultFiles.isEmpty(), "production presentError clears obsolete result files");
            }
        }
    }
    static void ready() {
        for (boolean settings : new boolean[]{false, true}) {
            ProtocolWebUi ui = fresh(new BaseFragment(), settings);
            ui.new Bridge().ready();
            check(!ui.pageReady && ui.scripts.isEmpty(), "ready is UI-thread asynchronous");
            check(AndroidUtilities.queue.size() == 1, "ready posts exactly one callback");
            AndroidUtilities.drain();
            check(ui.pageReady, "ready sets pageReady for a current live page");
            check(ui.scripts.size() == 2, "ready initializes theme and settings once");
            check(ui.scripts.get(0).equals("HH.setTheme(true)"), "theme sent to JS");
            check(ui.scripts.get(1).equals("HH.setSettingsMode(" + settings + ")"), "settings mode sent to JS");
            check(ProtocolWebUi.presentError("synthetic ready error"), "error presentation is available after bridge ready");
            check(ui.scripts.get(2).contains("synthetic ready error"), "ready enables real presentError path");
        }
    }
    static void staleReady() {
        for (int state = 0; state < 3; state++) {
            ProtocolWebUi ui = fresh(new BaseFragment(), true);
            ui.new Bridge().ready();
            ProtocolWebUi replacement = new ProtocolWebUi(new BaseFragment(), true);
            switch (state) {
                case 0 -> ui.released = true;
                case 1 -> current = null;
                case 2 -> current = replacement;
            }
            AndroidUtilities.drain();
            check(!ui.pageReady && ui.scripts.isEmpty(), "late ready cannot revive old page");
            check(!replacement.pageReady && replacement.scripts.isEmpty(), "old ready cannot initialize replacement");
            check(ProtocolBuildUi.calls.isEmpty() && FileLog.errors.isEmpty(), "late ready has no native side effects");
        }
    }
    public static void main(String[] args) {
        switch (args[0]) {
            case "local-settings" -> localSettings();
            case "settings-guard" -> settingsGuard();
            case "dispatch" -> dispatch();
            case "invalid-lifecycle" -> invalidLifecycle();
            case "stale-actions" -> staleActions();
            case "native-errors" -> nativeErrors();
            case "ready" -> ready();
            case "stale-ready" -> staleReady();
            default -> throw new AssertionError("unknown scenario: " + args[0]);
        }
        check(AndroidUtilities.queue.isEmpty(), "no abandoned UI callbacks");
        System.out.println("PASS ProtocolWebUi " + args[0]);
    }
}
'''


class ExtractorTest(unittest.TestCase):
    def test_complete_block_ignores_comments_literals_and_nested_lambdas(self):
        block = r'''public void method() {
            String braces = "} { \\\"";
            char close = '}';
            // } do not end here
            /* { } public void method() { */
            Runnable run = () -> { if (true) { } };
        }'''
        source = '// public void method() {}\nclass Example {\n' + block + '\nvoid next() {}\n}'
        self.assertEqual(java_block(source, "public void method()"), block)

    def test_missing_or_duplicate_declaration_fails_instead_of_using_fake_method(self):
        with self.assertRaisesRegex(AssertionError, "found 0"):
            java_block("class Empty {}", "public void missing()")
        with self.assertRaisesRegex(AssertionError, "found 2"):
            java_block("void x() {} void x() {}", "void x()")
        with self.assertRaisesRegex(AssertionError, "Unterminated"):
            java_block("void x() {", "void x()")


class JavaHarnessTest(unittest.TestCase):
    """Each concrete class compiles once; each unittest runs a fresh JVM scenario."""
    @classmethod
    def compile_harness(cls, files, main_class):
        for command in ("javac", "java"):
            if shutil.which(command) is None:
                raise AssertionError(f"JDK 21+ required: {command} not found (not silently skipped)")
        version = subprocess.run(["javac", "-version"], capture_output=True, text=True, timeout=15)
        match = re.search(r"javac\s+(\d+)", version.stdout + version.stderr)
        if version.returncode or not match or int(match.group(1)) < 21:
            raise AssertionError(f"JDK 21+ required: {version.stdout}{version.stderr}")
        cls.temp = tempfile.TemporaryDirectory(prefix="huanghun-protocol-entrypoints-")
        cls.addClassCleanup(cls.temp.cleanup)
        directory = Path(cls.temp.name)
        sources = []
        for name, content in {**COMMON_STUBS, **files}.items():
            path = directory / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
            sources.append(str(path))
        cls.class_dir = directory / "classes"
        compiled = subprocess.run(
            ["javac", "--release", "21", "-encoding", "UTF-8", "-d", str(cls.class_dir), *sources],
            capture_output=True, text=True, timeout=60,
        )
        if compiled.returncode:
            raise AssertionError("Extracted production Java did not compile:\n" + compiled.stdout + compiled.stderr)
        cls.main_class = main_class

    def run_scenario(self, name):
        result = subprocess.run(
            ["java", "-ea", "-cp", str(self.class_dir), self.main_class, name],
            capture_output=True, text=True, timeout=20,
        )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("PASS ", result.stdout)


class ViewPagerRuntimeTest(JavaHarnessTest):
    @classmethod
    def setUpClass(cls):
        source = PAGER_SOURCE.read_text(encoding="utf-8")
        production = "\n\n".join(java_block(source, declaration) for declaration in (
            "public BaseFragment getCurrentVisibleFragment()",
            "public void onActivityResultFragment(",
            "protected void putFragmentAtPosition(",
            "protected static class FragmentState",
        ))
        cls.compile_harness({"org/telegram/ui/ViewPagerActivity.java":
                             PAGER_WRAPPER.replace("__PRODUCTION__", production)},
                            "org.telegram.ui.ViewPagerActivity")

    def test_conversion_5004_5005_5006_exact_once_and_cancel_null_transparency(self):
        self.run_scenario("conversion")

    def test_passkey_5010_5011_5012_exact_once_and_cancel_null_transparency(self):
        self.run_scenario("passkey")

    def test_other_request_and_result_codes_are_not_filtered_or_rewritten(self):
        self.run_scenario("transparent")

    def test_only_current_visible_page_receives_result_after_page_switch(self):
        self.run_scenario("selection")

    def test_missing_pager_state_or_fragment_is_safe_without_hidden_page_fallback(self):
        self.run_scenario("absent")


class ProtocolWebUiRuntimeTest(JavaHarnessTest):
    @classmethod
    def setUpClass(cls):
        source = WEB_SOURCE.read_text(encoding="utf-8")
        production = "\n\n".join(java_block(source, declaration) for declaration in (
            "private ProtocolWebUi(BaseFragment fragment, boolean settingsMode)",
            "public static boolean presentError(String message)",
            "private interface FragmentAction",
            "private void runAction(String actionName, FragmentAction action)",
            "private final class Bridge",
        ))
        java = WEB_WRAPPER.replace("__PRODUCTION__", production) + WEB_NATIVE_STUBS
        cls.compile_harness({"com/Huanghun/protocol/maker/ProtocolWebUi.java": java},
                            "com.Huanghun.protocol.maker.ProtocolWebUi")

    def test_local_passkey_from_settings_and_legacy_page_without_subclass_restriction(self):
        self.run_scenario("local-settings")

    def test_settings_mode_false_reports_error_for_local_actions(self):
        self.run_scenario("settings-guard")

    def test_all_five_bridge_actions_dispatch_once_on_ui_thread_with_original_arguments(self):
        self.run_scenario("dispatch")

    def test_fragment_loss_and_null_finishing_destroyed_activity_report_error_at_execution(self):
        self.run_scenario("invalid-lifecycle")

    def test_released_null_current_or_replaced_page_ignores_queued_native_actions(self):
        self.run_scenario("stale-actions")

    def test_native_exceptions_and_errors_logged_once_and_presented_in_live_page(self):
        self.run_scenario("native-errors")

    def test_ready_initializes_live_page_and_enables_error_presentation(self):
        self.run_scenario("ready")

    def test_late_ready_callback_cannot_revive_released_or_replaced_page(self):
        self.run_scenario("stale-ready")


if __name__ == "__main__":
    unittest.main(verbosity=2)
