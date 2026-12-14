"""RB05 account matching, session replacement and foreground confirmation."""
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/io/github/mikeyphw/ravenbridge'


class AccountGateTests(unittest.TestCase):
    def test_account_state(self):
        with tempfile.TemporaryDirectory(dir=os.environ['TMPDIR']) as work:
            subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', work,
                            str(SRC / 'ChatRequest.java'), str(SRC / 'module/AccountGate.java'),
                            str(ROOT / 'tests/AccountGateTest.java')], check=True)
            subprocess.run(['java', '-cp', work, 'io.github.mikeyphw.ravenbridge.module.AccountGateTest'], check=True)

    def test_runtime_wiring(self):
        receiver = (SRC / 'module/ChatReceiver.java').read_text()
        route = (SRC / 'module/NativeChatRoute.java').read_text()
        self.assertIn('accounts.offer(request, now)', receiver)
        self.assertIn('accounts.begin(current, now)', receiver)
        self.assertIn('accounts.take(reviewed, route.snapshot(activity)', receiver)
        self.assertIn('route.open(activity, accepted,', receiver)
        self.assertIn('accounts.lostForeground()', receiver)
        self.assertIn('accounts.reviewValid(route.snapshot(activity)', receiver)
        self.assertIn('main.postDelayed(expiry, request.issued + ChatRequest.TTL - now + 1)', receiver)
        self.assertIn('if (!approval.claim(current, now)) return false;', route)
        self.assertIn('if (!approval.matches(snapshot(activity), android.os.SystemClock.elapsedRealtime())) return false;', route)
        self.assertNotIn('route.open(activity, request', receiver)
        self.assertNotIn('startActivity(', receiver)
        self.assertNotIn('startActivity(', route)
        self.assertIn('tests/test_account_gate.py', (ROOT / '.github/workflows/ci.yml').read_text())


if __name__ == '__main__': unittest.main(verbosity=2)
