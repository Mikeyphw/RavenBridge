"""RB10 pure configuration behavior, resources and lifecycle wiring checks."""
import os
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/io/github/mikeyphw/ravenbridge'
RES = ROOT / 'app/src/main/res'


class ConfigurationTests(unittest.TestCase):
    def test_status_model(self):
        with tempfile.TemporaryDirectory(dir=os.environ['TMPDIR']) as work:
            subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', work,
                            *(str(SRC / f) for f in ('FoundationStatus.java', 'BridgeProtocol.java', 'ConfigurationStatus.java')),
                            str(ROOT / 'tests/ConfigurationStatusTest.java')], check=True)
            subprocess.run(['java', '-cp', work, 'io.github.mikeyphw.ravenbridge.ConfigurationStatusTest'], check=True)

    def test_material_dependency_and_theme(self):
        gradle = (ROOT / 'app/build.gradle').read_text()
        self.assertIn("implementation 'com.google.android.material:material:1.12.0'", gradle)
        self.assertIn("implementation 'androidx.appcompat:appcompat:1.7.0'", gradle)
        self.assertIn('android.useAndroidX=true', (ROOT / 'gradle.properties').read_text())
        for directory, expected in [('values', 'true'), ('values-night', 'false')]:
            values = ET.parse(RES / directory / 'rb_colors.xml').getroot()
            self.assertEqual(values.find("bool[@name='rb_light_bars']").text, expected)
            self.assertEqual(values.find("color[@name='rb_legacy_navigation']").text, '#1D2234')
            colors = {x.get('name'): x.text for x in values.findall('color')}
            def luminance(hex_color):
                rgb = [int(hex_color[i:i+2], 16) / 255 for i in (1, 3, 5)]
                rgb = [c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in rgb]
                return sum(c * w for c, w in zip(rgb, (0.2126, 0.7152, 0.0722)))
            for bg, fg in [('rb_surface', 'rb_on_surface'), ('rb_primary', 'rb_on_primary')]:
                high, low = sorted([luminance(colors[bg]), luminance(colors[fg])], reverse=True)
                self.assertGreaterEqual((high + .05) / (low + .05), 4.5)

    def test_ui_wiring(self):
        ui = (SRC / 'MainActivity.java').read_text()
        self.assertIn('extends AppCompatActivity', ui)
        self.assertIn('new MaterialCardView(this)', ui)
        self.assertIn('new MaterialButton(this)', ui)
        self.assertEqual(ui.count('new MaterialAlertDialogBuilder(this)'), 3)
        self.assertIn('button.setMinHeight(dp(48))', ui)
        self.assertIn('if (appearanceDialog != null) appearanceDialog.dismiss()', ui)
        self.assertIn('if (!canConfigure() || scanTask != null) return;', ui)
        self.assertIn('if (!resumed || appearanceDialog != dialog || which < 0 || which >= options.length) return;', ui)
        self.assertIn('ConfigurationStatus.Appearance.parse(getSharedPreferences(APPEARANCE_PREFS, MODE_PRIVATE)', ui)
        self.assertIn('.putString(APPEARANCE_KEY, next.name()).commit()', ui)
        self.assertIn('if (!saved)', ui)
        self.assertIn('generation != reviewGeneration || chatDialog != dialog', ui)
        self.assertIn('resumed && trustDialog == dialog', ui)
        self.assertIn('diagnosticStatus.setText(ConfigurationStatus.summary(value.presence(), trust, Build.VERSION.SDK_INT, appearance))', ui)
        self.assertIn('if (!canConfigure()) return;\n            refreshConfiguration();\n            copyText("RavenBridge diagnostics"', ui)
        self.assertEqual(ui.count('setPrimaryClip('), 1)
        self.assertEqual(ui.count('getSharedPreferences('), 2)
        self.assertIn('chatDialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true)', ui)
        self.assertIn('trustDialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true)', ui)
        self.assertNotIn('MaterialAlertDialogBuilder', (SRC / 'module/ChatReceiver.java').read_text())
        self.assertNotIn('getIntent()', ui)
        self.assertIn('tests.test_configuration', (ROOT / '.github/workflows/ci.yml').read_text())


if __name__ == '__main__':
    unittest.main(verbosity=2)
