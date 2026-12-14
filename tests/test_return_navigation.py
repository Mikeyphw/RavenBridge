"""RB09: execute the actual return route against a controlled Android boundary."""
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/io/github/mikeyphw/ravenbridge'
STUBS = {
    'android/content/Context.java': 'package android.content; public class Context {}',
    'android/content/ComponentName.java': '''package android.content; public class ComponentName {
        public final String pkg,name;public ComponentName(String p,String n){pkg=p;name=n;}}''',
    'android/content/Intent.java': '''package android.content; public class Intent {
        public static final String ACTION_MAIN="android.intent.action.MAIN",CATEGORY_LAUNCHER="android.intent.category.LAUNCHER";
        public static final int FLAG_ACTIVITY_NEW_TASK=0x10000000;
        public final String action;public String category,pkg;public ComponentName component;public int flags;
        public Intent(String a){action=a;}public Intent addCategory(String c){category=c;return this;}
        public Intent setPackage(String p){pkg=p;return this;}public Intent setComponent(ComponentName c){component=c;return this;}
        public Intent addFlags(int f){flags|=f;return this;}}''',
    'android/content/pm/ApplicationInfo.java': '''package android.content.pm; public class ApplicationInfo {
        public int uid=77;public boolean enabled=true;}''',
    'android/content/pm/ActivityInfo.java': '''package android.content.pm; public class ActivityInfo {
        public boolean enabled=true,exported=true;public String packageName="io.github.mikeyphw.instadmx",name="ClientActivity";
        public ApplicationInfo applicationInfo=new ApplicationInfo();}''',
    'android/content/pm/ResolveInfo.java': '''package android.content.pm; public class ResolveInfo {
        public ActivityInfo activityInfo=new ActivityInfo();}''',
    'android/content/pm/PackageManager.java': '''package android.content.pm;import android.content.Intent;
        public class PackageManager {public ResolveInfo result=new ResolveInfo();public Intent query;public Runnable afterResolve;
        public ResolveInfo resolveActivity(Intent i,int f){query=i;if(afterResolve!=null)afterResolve.run();return result;}}''',
    'android/app/Activity.java': '''package android.app;import android.content.*;import android.content.pm.*;
        public class Activity extends Context {public boolean finishing,destroyed,focused=true,throwsLaunch;public int launches;
        public Intent last;public PackageManager pm=new PackageManager();public boolean isFinishing(){return finishing;}
        public boolean isDestroyed(){return destroyed;}public boolean hasWindowFocus(){return focused;}
        public PackageManager getPackageManager(){return pm;}public void startActivity(Intent i){if(throwsLaunch)throw new SecurityException();last=i;launches++;}}''',
    'android/os/SystemClock.java': 'package android.os; public class SystemClock {public static long elapsedRealtime(){return 1000;}}',
    'io/github/mikeyphw/ravenbridge/BridgeTrust.java': '''package io.github.mikeyphw.ravenbridge;
        class BridgeTrust {static boolean allowed=true;static Identity identity=new Identity(77,"pin");
        static final class Identity {final int uid;final String pin;Identity(int u,String p){uid=u;pin=p;}
        boolean valid(){return uid>=0&&pin!=null;}boolean same(Identity i){return i!=null&&valid()&&i.valid()&&uid==i.uid&&pin.equals(i.pin);}}
        static Identity installed(android.content.Context c){return identity;}
        static boolean authorized(android.content.Context c,String p,int u){return allowed&&identity!=null&&identity.uid==u&&BridgeProtocol.CLIENT.equals(p);}}''',
    'io/github/mikeyphw/ravenbridge/ReturnFixture.java': '''package io.github.mikeyphw.ravenbridge;
        import android.app.Activity;import android.content.Intent;import android.content.pm.*;
        public final class ReturnFixture {static int checks;static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
        static Activity fresh(){BridgeTrust.allowed=true;BridgeTrust.identity=new BridgeTrust.Identity(77,"pin");return new Activity();}
        static void denied(Activity a){check(!ReturnNavigation.request(a));check(a.launches==0);}
        public static void main(String[] args){check(!ReturnNavigation.request(null));Activity a=fresh();check(ReturnNavigation.request(a));
        check(a.launches==1);check(a.pm.query.action.equals(Intent.ACTION_MAIN));check(a.pm.query.category.equals(Intent.CATEGORY_LAUNCHER));
        check(a.pm.query.pkg.equals(BridgeProtocol.CLIENT));check(a.last.component.pkg.equals(BridgeProtocol.CLIENT));check(a.last.component.name.equals("ClientActivity"));
        check(a.last.flags==Intent.FLAG_ACTIVITY_NEW_TASK);check(a.last.action.equals(Intent.ACTION_MAIN));check(a.last.category.equals(Intent.CATEGORY_LAUNCHER));
        a=fresh();a.finishing=true;denied(a);a=fresh();a.destroyed=true;denied(a);a=fresh();a.focused=false;denied(a);
        a=fresh();BridgeTrust.allowed=false;denied(a);a=fresh();BridgeTrust.identity=null;denied(a);
        a=fresh();a.pm.result=null;denied(a);a=fresh();a.pm.result.activityInfo=null;denied(a);
        a=fresh();a.pm.result.activityInfo.packageName="foreign";denied(a);a=fresh();a.pm.result.activityInfo.exported=false;denied(a);
        a=fresh();a.pm.result.activityInfo.enabled=false;denied(a);a=fresh();a.pm.result.activityInfo.name="";denied(a);
        a=fresh();a.pm.result.activityInfo.applicationInfo=null;denied(a);a=fresh();a.pm.result.activityInfo.applicationInfo.uid=78;denied(a);
        a=fresh();a.pm.result.activityInfo.applicationInfo.enabled=false;denied(a);
        a=fresh();a.pm.afterResolve=()->BridgeTrust.identity=new BridgeTrust.Identity(77,"changed");denied(a);
        a=fresh();a.pm.afterResolve=()->BridgeTrust.allowed=false;denied(a);a=fresh();a.pm.afterResolve=ChatQueue::clear;denied(a);
        a=fresh();final Activity lost=a;a.pm.afterResolve=()->lost.focused=false;denied(a);
        a=fresh();a.throwsLaunch=true;denied(a);System.out.println("ReturnNavigation: "+checks+" assertions PASS");}}
    ''',
}


class ReturnNavigationTests(unittest.TestCase):
    def test_public_launcher_boundary(self):
        with tempfile.TemporaryDirectory(dir=os.environ['TMPDIR']) as tmp:
            root = Path(tmp)
            paths = []
            for name, content in STUBS.items():
                path = root / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content)
                paths.append(str(path))
            subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(root/'classes'),
                            *paths, *(str(SRC / f) for f in ('BridgeProtocol.java', 'ChatQueue.java', 'ChatRequest.java', 'ReturnNavigation.java'))], check=True)
            subprocess.run(['java', '-cp', str(root/'classes'), 'io.github.mikeyphw.ravenbridge.ReturnFixture'], check=True)

    def test_ui_and_trust_wiring(self):
        ui = (SRC / 'MainActivity.java').read_text()
        trust = (SRC / 'BridgeTrust.java').read_text()
        route = (SRC / 'ReturnNavigation.java').read_text()
        self.assertEqual(ui.count('ReturnNavigation.request(this)'), 1)
        self.assertIn('returnClient.setOnClickListener', ui)
        self.assertIn('returnClient.setFilterTouchesWhenObscured(true)', ui)
        self.assertIn('generation != reviewGeneration', ui)
        self.assertIn('ChatQueue.invalidateIfPending(pending)', ui)
        self.assertIn('ChatQueue.reject(pending)', ui)
        self.assertEqual(trust.count('ChatQueue.clear()'), 2)
        self.assertNotIn('putExtra(', route)
        self.assertNotIn('FLAG_ACTIVITY_CLEAR', route)
        self.assertNotIn('finish(', route)
        self.assertIn('epoch != ChatQueue.epoch()', route)


if __name__ == '__main__':
    unittest.main(verbosity=2)
