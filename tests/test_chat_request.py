"""RB04 request grammar, lifetime and replay controls."""
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/io/github/mikeyphw/ravenbridge'


class ChatTests(unittest.TestCase):
    def test_request_behavior(self):
        with tempfile.TemporaryDirectory(dir=os.environ['TMPDIR']) as work:
            subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', work,
                            str(SRC / 'ChatRequest.java'), str(ROOT / 'tests/ChatRequestTest.java')], check=True)
            subprocess.run(['java', '-cp', work, 'io.github.mikeyphw.ravenbridge.ChatRequestTest'], check=True)

    def test_native_boundary(self):
        route = (SRC / 'module/NativeChatRoute.java').read_text()
        receiver = (SRC / 'module/ChatReceiver.java').read_text()
        transport = (SRC / 'ChatTransport.java').read_text()
        self.assertIn('declaredMethod(activityClass, "A20")', route)
        self.assertIn('new AccountGate.Snapshot(activity, current, (String) userId.invoke(current))', route)
        self.assertIn('approval.matches(snapshot(activity), android.os.SystemClock.elapsedRealtime())', route)
        self.assertIn('key.newInstance(approval.request.thread)', route)
        self.assertNotIn('startActivity(', route)
        self.assertIn('ChatRequest.PERMISSION, null, Context.RECEIVER_EXPORTED', receiver)
        self.assertIn('getSentFromPackage()', receiver)
        self.assertIn('getSentFromUid()', receiver)
        self.assertIn('replay.admit(request, now)', receiver)
        self.assertIn('prompt.getWindow().getDecorView().hasWindowFocus()', receiver)
        self.assertIn('onActivityPaused(Activity a) { invalidate(a); }', receiver)
        self.assertIn('ReviewedInstagram.matches(target)', transport)
        self.assertIn('setShareIdentityEnabled(true)', transport)
        self.assertIn('setPackage(ChatRequest.TARGET)', transport)
        self.assertNotIn('startActivity(', transport)


if __name__ == '__main__': unittest.main(verbosity=2)
