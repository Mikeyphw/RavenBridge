import importlib.util
import io
import os
import subprocess
import tempfile
import unittest
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('verify_module_apk', ROOT / 'scripts/verify_module_apk.py')
verify = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verify)


class ModuleTests(unittest.TestCase):
    def test_metadata(self):
        root = ROOT / 'app/src/main/resources'
        self.assertEqual({str(p.relative_to(root)) for p in root.rglob('*') if p.is_file()}, set(verify.METADATA))
        for name, value in verify.METADATA.items():
            self.assertEqual((root / name).read_bytes(), value)

    def test_lifecycle(self):
        src = ROOT / 'app/src/main/java/io/github/mikeyphw/ravenbridge/module/Readiness.java'
        with tempfile.TemporaryDirectory(dir=os.environ['TMPDIR']) as work:
            subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', work, str(src), str(ROOT / 'tests/ReadinessTest.java')], check=True)
            subprocess.run(['java', '-cp', work, 'io.github.mikeyphw.ravenbridge.module.ReadinessTest'], check=True)

    def test_entry_boundary(self):
        entry = (ROOT / 'app/src/main/java/io/github/mikeyphw/ravenbridge/module/RavenModule.java').read_text()
        self.assertIn('extends XposedModule', entry)
        self.assertIn('readiness.moduleLoaded(getApiVersion(), param.isSystemServer(), param.getProcessName())', entry)
        self.assertIn('readiness.packageReady(param.getPackageName(), param.isFirstPackage())', entry)
        self.assertEqual(entry.count('hook('), 1)
        self.assertIn('ReviewedInstagram.matches(info)', entry)
        self.assertIn('hook(route.focusMethod()).intercept', entry)
        self.assertIn('Object result = chain.proceed();', entry)
        self.assertEqual(entry.count('chain.proceed()'), 1)
        self.assertNotIn('de.robv.android', entry)

    def test_apk_metadata_negative_controls(self):
        for mode in ('valid', 'wrong_scope', 'extra_entry', 'no_dex'):
            with self.subTest(mode=mode):
                b = io.BytesIO()
                with zipfile.ZipFile(b, 'w') as z:
                    for name, value in verify.METADATA.items():
                        z.writestr(name, b'other\n' if mode == 'wrong_scope' and name.endswith('scope.list') else value)
                    if mode == 'extra_entry': z.writestr('META-INF/xposed/native_init.list', 'other')
                    if mode != 'no_dex': z.writestr('classes.dex', b'fixture')
                with zipfile.ZipFile(b) as z:
                    if mode == 'valid': self.assertEqual(verify.verify_metadata(z), ['classes.dex'])
                    else:
                        with self.assertRaises(ValueError): verify.verify_metadata(z)

    def test_dex_declarations(self):
        verify.verify_declarations([verify.ENTRY, 'Lother;'])
        for values in ([], [verify.ENTRY, verify.ENTRY], [verify.ENTRY, 'Lio/github/libxposed/api/XposedModule;'], [verify.ENTRY, 'Lde/robv/android/xposed/XposedBridge;']):
            with self.assertRaises(ValueError): verify.verify_declarations(values)


if __name__ == '__main__': unittest.main(verbosity=2)
