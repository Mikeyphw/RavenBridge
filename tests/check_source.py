import os
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
A = '{http://schemas.android.com/apk/res/android}'
class Checks(unittest.TestCase):
    def test_manifest_scope(self):
        m = ET.parse(ROOT/'app/src/main/AndroidManifest.xml').getroot()
        self.assertEqual([x.get(A+'name') for x in m.findall('queries/package')], ['com.instagram.android', 'io.github.mikeyphw.instadmx'])
        self.assertEqual([x.get(A+'name') for x in m.findall('uses-permission')], ['io.github.mikeyphw.ravenbridge.permission.NATIVE_NAVIGATION'])
        app = m.find('application')
        self.assertEqual(app.get(A+'allowBackup'), 'false')
        self.assertEqual(len(list(app)), 2)
        self.assertEqual(app.find('provider').get(A+'name'), '.BridgeProvider')
        self.assertEqual(app.find('activity').get(A+'name'), '.MainActivity')
    def test_resources_and_identity(self):
        for path in (ROOT/'app/src/main/res').rglob('*.xml'): ET.parse(path)
        g = (ROOT/'app/build.gradle').read_text()
        self.assertIn("applicationId 'io.github.mikeyphw.ravenbridge'", g)
        self.assertIn('minSdk 26', g)
        self.assertIn('targetSdk 35', g)
        self.assertIn('compileOnly "io.github.libxposed:api:102.0.0"', g)
    def test_java_behavior(self):
        root = Path(os.environ['TMPDIR']).resolve(strict=True)
        with tempfile.TemporaryDirectory(dir=root) as d:
            src = ROOT/'app/src/main/java/io/github/mikeyphw/ravenbridge/FoundationStatus.java'
            subprocess.run(['javac','--release','17','-d',d,str(src),str(ROOT/'tests/FoundationStatusTest.java')],check=True)
            subprocess.run(['java','-cp',d,'io.github.mikeyphw.ravenbridge.FoundationStatusTest'],check=True)
def load_tests(loader, tests, pattern):
    if __package__:
        from .test_theme_compatibility import ThemeCompatibilityTests
    else:
        from test_theme_compatibility import ThemeCompatibilityTests
    tests.addTests(loader.loadTestsFromTestCase(ThemeCompatibilityTests))
    return tests

if __name__ == '__main__': unittest.main(verbosity=2)
