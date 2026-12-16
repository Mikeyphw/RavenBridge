import importlib.util
import io
import os
import subprocess
import sys
import tempfile
import unittest
from unittest import mock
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


    def test_dexdump_output_encoding(self):
        # DEX Modified UTF-8 can contain encoded surrogate pairs that are
        # invalid in standard UTF-8. Exercise real subprocess decoding,
        # including failure propagation, rather than mocking decoded text.
        def declaration(descriptor):
            return ("  Class descriptor  : '" + descriptor + "'\n").encode('ascii')

        entry = declaration(verify.ENTRY)
        other = declaration('Lother;')
        mutf8 = b"  String value: \xed\xa0\xbd\xed\xb8\x80\n"
        cases = (
            ('valid', (entry + mutf8, other), None),
            ('duplicate', (entry + mutf8, entry), ValueError),
            ('missing', (other + mutf8,), ValueError),
            ('modern_framework', (entry + mutf8, declaration('Lio/github/libxposed/api/XposedModule;')), ValueError),
            ('legacy_framework', (entry + mutf8, declaration('Lde/robv/android/xposed/XposedBridge;')), ValueError),
            ('no_declarations', (entry, mutf8), ValueError),
            ('dexdump_failure', (entry + mutf8, b'FAIL'), subprocess.CalledProcessError),
        )
        check_output = subprocess.check_output

        def run_fixture(command, **kwargs):
            self.assertEqual(command[:2], ['dexdump', '-f'])
            return check_output(
                [sys.executable, '-c',
                 'import pathlib, sys; data = pathlib.Path(sys.argv[1]).read_bytes(); '
                 'sys.stdout.buffer.write(data); sys.exit(7 if data == b"FAIL" else 0)',
                 command[2]], **kwargs)

        for name, dex_outputs, error in cases:
            with self.subTest(name=name), tempfile.TemporaryDirectory() as work:
                apk = Path(work) / 'fixture.apk'
                with zipfile.ZipFile(apk, 'w') as z:
                    for path, value in verify.METADATA.items():
                        z.writestr(path, value)
                    for index, output in enumerate(dex_outputs, 1):
                        z.writestr('classes.dex' if index == 1 else f'classes{index}.dex', output)
                with mock.patch.object(sys, 'argv', ['verify_module_apk.py', str(apk), 'dexdump']), \
                        mock.patch.object(verify.subprocess, 'check_output', side_effect=run_fixture):
                    if error is None:
                        verify.main()
                    else:
                        with self.assertRaises(error) as caught:
                            verify.main()
                        if error is ValueError:
                            # UnicodeDecodeError is also a ValueError; do not
                            # let the original decoding bug satisfy a refusal.
                            self.assertIs(type(caught.exception), ValueError)
                        else:
                            self.assertEqual(caught.exception.returncode, 7)


if __name__ == '__main__': unittest.main(verbosity=2)
