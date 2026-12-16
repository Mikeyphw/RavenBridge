"""Targeted RB02 JVM and production-integration checks."""
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/io/github/mikeyphw/ravenbridge'


class NavigationDiscoveryTests(unittest.TestCase):
    def test_scanner_behavior(self):
        with tempfile.TemporaryDirectory(dir=os.environ['TMPDIR']) as work:
            subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', work,
                            str(SRC / 'FoundationStatus.java'), str(SRC / 'NavigationDiscovery.java'),
                            str(ROOT / 'tests/NavigationDiscoveryTest.java')], check=True)
            subprocess.run(['java', '-cp', work, 'io.github.mikeyphw.ravenbridge.NavigationDiscoveryTest', work], check=True)

    def test_read_only_adapter(self):
        adapter = (SRC / 'InstalledNavigationProbe.java').read_text()
        scanner = (SRC / 'NavigationDiscovery.java').read_text()
        self.assertIn('intent.setPackage(NavigationDiscovery.TARGET)', adapter)
        self.assertEqual(adapter.count('queryIntentActivities('), 2)  # API 33 and legacy overloads
        self.assertIn('getApkContentsSigners()', adapter)
        self.assertIn('splitSourceDirs', adapter)
        self.assertIn('before.same(provider.snapshot())', scanner)
        for source in (adapter, scanner):
            for forbidden in ('startActivity(', 'getDeclaredMethod(', 'Class.forName(', '.invoke(', 'hook(',
                              'HttpURLConnection', 'getAccounts(', 'getIntent()', 'getSharedPreferences('):
                self.assertNotIn(forbidden, source)
        self.assertIn('boolean actionsAvailable() { return false; }', scanner)

    def test_ui_lifecycle(self):
        ui = (SRC / 'MainActivity.java').read_text()
        self.assertIn('scanWorker.submit(', ui)
        self.assertIn('scanTask.cancel(true)', ui)
        self.assertIn('if (!resumed || scanGeneration != generation) return;', ui)
        self.assertIn('scanWorker.shutdownNow()', ui)
        self.assertIn('copyButton.setOnClickListener(view -> copyDiscovery())', ui)
        self.assertEqual(ui.count('setPrimaryClip('), 1)
        self.assertIn('if (!resumed || report == null || !report.hasEvidence()) return;', ui)
        workflow = (ROOT / '.github/workflows/ci.yml').read_text()
        self.assertIn('python3 -B tests/test_navigation_discovery.py', workflow)
        self.assertIn(':app:assembleDebug :app:lintDebug', workflow)
        self.assertIn("versionCode='11' versionName='0.11.0'", workflow)


if __name__ == '__main__':
    unittest.main(verbosity=2)
