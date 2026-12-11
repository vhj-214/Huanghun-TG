#!/usr/bin/env python3
"""Host JVM tests of extracted production methods, not Android UI/device tests."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

from test_protocol_entrypoints import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'


def run_java(source):
    with tempfile.TemporaryDirectory() as directory:
        work = Path(directory)
        (work / 'Harness.java').write_text(source, encoding='utf-8')
        subprocess.run(['javac', '--release', '21', 'Harness.java'], cwd=work, check=True, capture_output=True, text=True)
        subprocess.run(['java', '-ea', '-cp', str(work), 'Harness'], check=True, capture_output=True, text=True)


class OfficialDatabaseThemeTests(unittest.TestCase):
    def test_production_file_deletion_binds_reuses_and_disposes(self):
        source = (JAVA / 'org/telegram/messenger/FilePathDatabase.java').read_text()
        remove = java_block(source, 'public void removeFiles(List<CacheModel.FileInfo> filesToRemove)')
        shield = java_block(source, 'private String shield(String path)')
        run_java('''
import java.io.File;
import java.util.*;
public class Harness {
    static class CacheModel { static class FileInfo {
        File file;
        FileInfo(String path) { file = new File(path); }
    }}
    static class FileLog { static int failures; static void e(Throwable e) { failures++; } }
    static class SQLitePreparedStatement {
        int resets, steps, disposals;
        boolean failStep;
        String bound;
        List<String> values = new ArrayList<>();
        void requery() { resets++; }
        void bindString(int index, String value) { assert index == 1; bound = value; }
        void step() { if (failStep) throw new IllegalStateException("step"); steps++; values.add(bound); }
        void dispose() { disposals++; }
    }
    static class Database {
        String sql;
        int begins, commits, prepares;
        boolean failPrepare;
        SQLitePreparedStatement state = new SQLitePreparedStatement();
        void beginTransaction() { begins++; }
        SQLitePreparedStatement executeFast(String query) {
            prepares++; sql = query;
            if (failPrepare) throw new IllegalStateException("prepare");
            return state;
        }
        void commitTransaction() { commits++; }
    }
    Database database = new Database();
    void ensureDatabaseCreated() {}
    void postRunnable(Runnable r) { r.run(); }
''' + remove + '\n' + shield + '''
    public static void main(String[] args) {
        Harness h = new Harness();
        String path = "/tmp/中文 '; DELETE FROM paths; -- \\\".mp4";
        h.removeFiles(Arrays.asList(new CacheModel.FileInfo(path), new CacheModel.FileInfo("/tmp/second")));
        assert h.database.sql.equals("DELETE FROM paths_by_dialog_id WHERE path = ?");
        assert h.database.prepares == 1;
        assert h.database.state.resets == 2 && h.database.state.steps == 2;
        assert h.database.state.values.get(0).equals(h.shield(path));
        assert h.database.state.values.get(1).equals("/tmp/second");
        assert h.database.state.disposals == 1 && h.database.commits == 1;
        h = new Harness(); h.database.state.failStep = true;
        h.removeFiles(List.of(new CacheModel.FileInfo("/tmp/failure")));
        assert h.database.state.disposals == 1 && h.database.commits == 1;
        h = new Harness(); h.database.failPrepare = true;
        h.removeFiles(List.of(new CacheModel.FileInfo("/tmp/failure")));
        assert h.database.state.disposals == 0 && h.database.commits == 1;
        h = new Harness(); h.removeFiles(List.of());
        assert h.database.state.steps == 0 && h.database.state.disposals == 1;
        assert h.database.commits == 1;
    }
}
''')

    def test_production_reveal_radius_covers_all_corners(self):
        source = (JAVA / 'org/telegram/ui/Components/ThemeRevealView.java').read_text()
        radius = java_block(source, 'public static float coverRadius(float cx, float cy, float w, float h)')
        self.assertIn('public static final float SOFT_EDGE = 0.4f;', source)
        run_java('''
public class Harness {
    static final float SOFT_EDGE = 0.4f;
''' + radius + '''
    public static void main(String[] args) {
        for (float[] v : new float[][] {{0,0,1080,2400}, {540,1200,1080,2400}, {1080,2400,1080,2400}, {900,100,1080,2400}, {0,0,0,0}}) {
            float r = coverRadius(v[0], v[1], v[2], v[3]);
            assert Float.isFinite(r) && r >= 0;
            for (float x : new float[] {0, v[2]}) for (float y : new float[] {0, v[3]}) {
                assert r * (1f - SOFT_EDGE) + .01f >= Math.hypot(v[0] - x, v[1] - y);
            }
        }
    }
}
''')

    def test_launch_activity_reveal_wiring_source_guard(self):
        source = (JAVA / 'org/telegram/ui/LaunchActivity.java').read_text()
        self.assertIn('private ThemeRevealView themeSwitchImageView;', source)
        self.assertIn('ThemeRevealView.eraseFromSnapshot(bitmap, windowBitmap ? null : drawerLayoutContainer, darkThemeView)', source)
        self.assertIn('ObjectAnimator.ofFloat(themeSwitchImageView, ThemeRevealView.RADIUS', source)
        self.assertIn('themeSwitchImageView.setMask(pos[0], pos[1], toDark)', source)
        self.assertGreaterEqual(source.count('themeSwitchImageView.clearMask()'), 2)

    def test_component_compiles_against_android_sdk_when_available(self):
        sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
        if not sdk:
            self.skipTest('Android SDK not configured; host method tests still execute')
        jars = sorted((Path(sdk) / 'platforms').glob('*/android.jar'))
        if not jars:
            self.skipTest('Android platform android.jar not installed')
        with tempfile.TemporaryDirectory() as directory:
            subprocess.run(['javac', '--release', '21', '-cp', str(jars[-1]), '-d', directory,
                            str(JAVA / 'org/telegram/ui/Components/ThemeRevealView.java')],
                           check=True, capture_output=True, text=True)


if __name__ == '__main__':
    unittest.main(verbosity=2)
