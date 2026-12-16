"""RB03 authorization, protocol and production boundary regressions."""
import os
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/io/github/mikeyphw/ravenbridge'
A = '{http://schemas.android.com/apk/res/android}'


class BridgeProtocolTests(unittest.TestCase):
    def test_authorization_and_dispatch(self):
        with tempfile.TemporaryDirectory(dir=os.environ['TMPDIR']) as work:
            subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', work,
                            str(SRC / 'BridgeProtocol.java'), str(ROOT / 'tests/BridgeProtocolTest.java')], check=True)
            subprocess.run(['java', '-cp', work, 'io.github.mikeyphw.ravenbridge.BridgeProtocolTest'], check=True)

    def test_manifest(self):
        root = ET.parse(ROOT / 'app/src/main/AndroidManifest.xml').getroot()
        self.assertEqual([x.get(A + 'name') for x in root.findall('uses-permission')], ['io.github.mikeyphw.ravenbridge.permission.NATIVE_NAVIGATION'])
        self.assertEqual(root.find('permission').get(A + 'protectionLevel'), 'signature')
        app = root.find('application')
        self.assertEqual(app.get(A + 'allowBackup'), 'false')
        self.assertEqual(len(app.findall('provider')), 1)
        self.assertEqual(app.find('provider').attrib, {
            A + 'name': '.BridgeProvider', A + 'authorities': 'io.github.mikeyphw.ravenbridge.ipc',
            A + 'exported': 'true', A + 'grantUriPermissions': 'false',
        })
        self.assertFalse(app.findall('service') or app.findall('receiver'))
        self.assertIsNone(app.find('provider').get(A + 'process'))

    def test_provider_boundary(self):
        provider = (SRC / 'BridgeProvider.java').read_text()
        self.assertLess(provider.index('Binder.getCallingUid()'), provider.index('Binder.clearCallingIdentity()'))
        self.assertLess(provider.index('getCallingPackage()'), provider.index('Binder.clearCallingIdentity()'))
        self.assertLess(provider.index('BridgeTrust.authorized('), provider.index('BridgeProtocol.dispatch('))
        self.assertIn('finally { Binder.restoreCallingIdentity(token); }', provider)
        self.assertIn('extras != null', provider)
        self.assertLess(provider.index('BridgeTrust.authorized('), provider.index('extras.getString('))
        self.assertIn('BridgeProtocol.chatVersion(arg) && "request_chat".equals(method)', provider)
        self.assertIn('BridgeProtocol.messageVersion(arg) && "request_message".equals(method)', provider)
        self.assertIn('BridgeProtocol.mediaVersion(arg) && BridgeProtocol.MEDIA_HANDOFF.equals(method)', provider)
        self.assertIn('response.putBoolean("direct_media_view_available", false)', provider)
        self.assertIn('extras.size() != 2', provider)
        for route in ('query', 'getType', 'insert', 'update', 'delete', 'bulkInsert', 'applyBatch',
                      'canonicalize', 'uncanonicalize', 'refresh'):
            self.assertIn(route + '(', provider)
        self.assertIn('response.putBoolean("navigation_available", false)', provider)
        self.assertIn('response.putBoolean("module_activation_verified", false)', provider)
        self.assertNotIn('BridgeTrust.approve(', provider)
        self.assertNotIn('BridgeTrust.revoke(', provider)

    def test_enrollment_boundary(self):
        trust = (SRC / 'BridgeTrust.java').read_text()
        ui = (SRC / 'MainActivity.java').read_text()
        self.assertIn('getApkContentsSigners()', trust)
        self.assertNotIn('getSigningCertificateHistory()', trust)
        self.assertIn('info.sharedUserId == null', trust)
        self.assertIn('packages.length == 1', trust)
        self.assertIn('reviewed.same(installed(context))', trust)
        self.assertIn('Context.MODE_PRIVATE', trust)
        self.assertIn('storageFailed = !saved', trust)
        self.assertEqual(trust.count('.commit()'), 2)
        self.assertEqual(ui.count('BridgeTrust.approve('), 1)
        self.assertIn('setPositiveButton(R.string.ipc_confirm', ui)
        self.assertIn('if (resumed && trustDialog == dialog)', ui)
        self.assertIn('trustDialog.dismiss()', ui)
        self.assertIn('BridgeTrust.revoke(this)', ui)
        self.assertIn('setFilterTouchesWhenObscured(true)', ui)
        workflow = (ROOT / '.github/workflows/ci.yml').read_text()
        self.assertIn('python3 -B tests/test_bridge_protocol.py', workflow)
        self.assertIn("versionCode='11' versionName='0.11.0'", workflow)


if __name__ == '__main__':
    unittest.main(verbosity=2)
