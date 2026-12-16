import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
A = "{http://schemas.android.com/apk/res/android}"


class ThemeCompatibilityTests(unittest.TestCase):
    def test_navigation_bar_api_compatibility(self):
        res = ROOT/'app/src/main/res'
        base = ET.parse(res/'values/styles.xml').getroot()
        modern = ET.parse(res/'values-v27/styles.xml').getroot()
        def items(style):
            return {item.get('name'): item.text for item in style.findall('item')}
        common = base.find("style[@name='Theme.RavenBridge.Base']")
        legacy = base.find("style[@name='Theme.RavenBridge']")
        current = modern.find("style[@name='Theme.RavenBridge']")
        self.assertEqual(common.get('parent'), 'Theme.Material3.DayNight.NoActionBar')
        self.assertEqual(legacy.get('parent'), 'Theme.RavenBridge.Base')
        self.assertEqual(current.get('parent'), 'Theme.RavenBridge.Base')
        self.assertNotIn('android:windowLightNavigationBar', items(common) | items(legacy))
        self.assertEqual(items(common)['android:navigationBarColor'], '@color/rb_legacy_navigation')
        self.assertEqual(items(current), {
            'android:navigationBarColor': '@color/rb_surface',
            'android:windowLightNavigationBar': '@bool/rb_light_bars',
        })
        self.assertEqual(ET.parse(ROOT/'app/src/main/AndroidManifest.xml').getroot().find('application').get(A+'theme'), '@style/Theme.RavenBridge')
        for path in res.glob('values*/*.xml'):
            if path != res/'values-v27/styles.xml':
                self.assertFalse(any(item.get('name') == 'android:windowLightNavigationBar' for item in ET.parse(path).iter('item')), str(path))


if __name__ == "__main__":
    unittest.main(verbosity=2)
