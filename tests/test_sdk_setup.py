"""Exercise the actual hosted SDK setup script with disposable SDK fixtures."""
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / 'scripts/ensure_android_sdk.py'


class SdkSetupTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(dir=os.environ['TMPDIR'])
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / 'sdk with spaces'
        self.root.mkdir()
        self.env = dict(os.environ, ANDROID_HOME=str(self.root),
                        ANDROID_SDK_ROOT=str(self.root), PATH='/nonexistent')

    def manager(self, version='latest', status=0, executable=True):
        path = self.root / 'cmdline-tools' / version / 'bin/sdkmanager'
        path.parent.mkdir(parents=True)
        path.write_text('#!/bin/sh\nprintf "%s\\n" "$@" > "$ANDROID_HOME/args"\nprintf "%s\\n" "$0" > "$ANDROID_HOME/manager"\nexit ' + str(status) + '\n')
        path.chmod(0o755 if executable else 0o644)
        return path

    def inputs(self):
        for name in ('platforms/android-35/android.jar', 'build-tools/35.0.0/aapt',
                     'build-tools/35.0.0/apksigner'):
            path = self.root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text('fixture')
            path.chmod(0o755)

    def run_setup(self):
        return subprocess.run([sys.executable, '-B', str(SCRIPT)], env=self.env,
                              capture_output=True, text=True, check=False)

    def test_no_path_latest(self):
        manager = self.manager()
        self.manager('99.0')
        self.inputs()
        result = self.run_setup()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual((self.root / 'manager').read_text().strip(), str(manager))
        self.assertEqual((self.root / 'args').read_text().splitlines(), [
            f'--sdk_root={self.root}', 'platforms;android-35', 'build-tools;35.0.0'])

    def test_versioned_fallback(self):
        self.manager(executable=False)
        self.manager('9.0')
        manager = self.manager('12.0')
        self.inputs()
        self.assertEqual(self.run_setup().returncode, 0)
        self.assertEqual((self.root / 'manager').read_text().strip(), str(manager))

    def test_missing_manager(self):
        self.inputs()
        result = self.run_setup()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('No executable sdkmanager', result.stderr)

    def test_install_failure(self):
        self.manager(status=7)
        self.inputs()
        self.assertNotEqual(self.run_setup().returncode, 0)

    def test_missing_sdk_input(self):
        self.manager()
        self.assertIn('Missing or empty required SDK input', self.run_setup().stderr)

    def test_empty_platform_jar(self):
        self.manager()
        self.inputs()
        (self.root / 'platforms/android-35/android.jar').write_bytes(b'')
        self.assertIn('Missing or empty required SDK input', self.run_setup().stderr)

    def test_nonexecutable_tool(self):
        self.manager()
        self.inputs()
        (self.root / 'build-tools/35.0.0/aapt').chmod(0o644)
        self.assertIn('SDK tool not executable', self.run_setup().stderr)

    def test_conflicting_roots(self):
        self.manager()
        self.inputs()
        self.env['ANDROID_SDK_ROOT'] = self.temp.name
        self.assertIn('disagree', self.run_setup().stderr)
        self.assertFalse((self.root / 'args').exists())

    def test_missing_home(self):
        del self.env['ANDROID_HOME']
        self.assertIn('ANDROID_HOME must name', self.run_setup().stderr)


if __name__ == '__main__':
    unittest.main(verbosity=2)
