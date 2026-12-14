"""Exercise the production reflection route using controlled native-shape JVM fixtures.

IG uses DEX identifiers starting with digits, which Java source cannot express.
Fixture classes use an equal-length leading Z, then have their classfile UTF8
names rewritten before execution. No Instagram code is redistributed or run.
"""
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/io/github/mikeyphw/ravenbridge'
FIXTURES = {
    'android/app/Activity.java': '''package android.app; public class Activity {
      public boolean finishing, destroyed;
      public boolean isFinishing(){return finishing;} public boolean isDestroyed(){return destroyed;}
    }''',
    'android/os/SystemClock.java': '''package android.os; public final class SystemClock {
      public static long now=1000; public static long elapsedRealtime(){return now;}
    }''',
    'X/Z2be.java': 'package X; public class Z2be {}',
    'X/ZkBE.java': 'package X; public class ZkBE {}',
    'X/ZroX.java': 'package X; public interface ZroX {}',
    'X/Z4Tv.java': '''package X; public final class Z4Tv implements ZroX {
      public final String A00; public Z4Tv(String thread){A00=thread;}
    }''',
    'com/instagram/common/session/UserSession.java': '''package com.instagram.common.session;
      public class UserSession extends X.Z2be { public String id="123"; public boolean ended;
      public String getUserId(){return id;} public boolean hasEnded(){return ended;}}
    ''',
    'com/instagram/mainactivity/InstagramMainActivity.java': '''package com.instagram.mainactivity;
      public class InstagramMainActivity extends android.app.Activity {
      public X.Z2be session=new com.instagram.common.session.UserSession();
      public final X.Z2be A20(){return session;} public final void onWindowFocusChanged(boolean b){} }
    ''',
    'com/instagram/urlhandlers/direct/DirectUrlHandlerActivity.java': '''package com.instagram.urlhandlers.direct;
      public class DirectUrlHandlerActivity { public static final X.ZkBE A00=new X.ZkBE(); }
    ''',
    'X/Z000.java': '''package X; public class Z000 { public static String A00(int n){
      if(n!=0x4e7)throw new AssertionError("origin");return "reviewed";}}
    ''',
    'X/Z16P.java': '''package X; public class Z16P extends Z16B { public ZroX A0I; public String A0u; public String A0o; }''',
    'X/Z16B.java': '''package X; import android.app.Activity; import com.instagram.common.session.UserSession;
      public abstract class Z16B {
      public static int calls; public static String opened, scrolled, autoOpened; public static boolean switchAccount, replaceSession;
      public static Z16P A00(Activity a,ZkBE l,UserSession s,String o){
        if(!o.equals("reviewed")||l==null)throw new AssertionError("factory");
        if(switchAccount)s.id="999";
        if(replaceSession)((com.instagram.mainactivity.InstagramMainActivity)a).session=new UserSession();
        return new Z16P();}
      public final void A0C(){calls++;opened=((Z4Tv)((Z16P)this).A0I).A00;scrolled=((Z16P)this).A0u;autoOpened=((Z16P)this).A0o;if(autoOpened!=null)throw new AssertionError("automatic viewer forbidden");}}
    ''',
    'io/github/mikeyphw/ravenbridge/module/RouteFixture.java': '''package io.github.mikeyphw.ravenbridge.module;
      import com.instagram.mainactivity.InstagramMainActivity;
      import com.instagram.common.session.UserSession;
      import io.github.mikeyphw.ravenbridge.ChatRequest;
      import android.os.SystemClock;
      public final class RouteFixture {
        static int checks; static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
        public static void main(String[] args) throws Exception {
          NativeChatRoute route=new NativeChatRoute(RouteFixture.class.getClassLoader());
          InstagramMainActivity activity=new InstagramMainActivity();
          UserSession session=(UserSession)activity.session;
          String thread="340282366920938463463374607431768211455";
          ChatRequest request=ChatRequest.create("123",thread,1000);
          AccountGate gate = new AccountGate();
          AccountGate.Snapshot snap = route.snapshot(activity);
          check(snap != null && snap.account.equals("123"));
          check(gate.offer(request,1000));
          AccountGate.Approval a = gate.begin(snap,1000);
          check(!route.open(activity,a,1000)); // not explicitly accepted
          check(gate.take(a,route.snapshot(activity),1000)==a);
          check(route.open(activity,a,1000));
          check(!route.open(activity,a,1000));
          check(X.Z16B.calls==1); check(thread.equals(X.Z16B.opened));
          check(gate.offer(ChatRequest.create("456",thread,1000),1000));
          check(gate.inspect(route.snapshot(activity),1000)==AccountGate.State.WAITING_ACCOUNT);
          check(gate.begin(route.snapshot(activity),1000)==null);
          session.id="456"; check(gate.inspect(route.snapshot(activity),1000)==AccountGate.State.READY);
          a=gate.begin(route.snapshot(activity),1000);
          session.id="123"; check(gate.take(a,route.snapshot(activity),1000)==null);
          check(!route.open(activity,a,1000));
          session.ended=true;check(route.snapshot(activity)==null);session.ended=false;
          activity.finishing=true;check(route.snapshot(activity)==null);activity.finishing=false;
          activity.destroyed=true;check(route.snapshot(activity)==null);activity.destroyed=false;
          activity.session=null;check(route.snapshot(activity)==null);activity.session=session;
          check(gate.offer(request,1000));a=gate.begin(route.snapshot(activity),1000);
          check(gate.take(a,route.snapshot(activity),1000)==a);
          activity.session=new UserSession();check(!route.open(activity,a,1000)); // same ID, different session
          activity.session=session;
          check(gate.offer(request,1000));a=gate.begin(route.snapshot(activity),1000);
          check(gate.take(a,route.snapshot(activity),1000)==a);
          X.Z16B.switchAccount=true;check(!route.open(activity,a,1000));check(X.Z16B.calls==1);
          X.Z16B.switchAccount=false;session.id="123";
          check(gate.offer(request,1000));a=gate.begin(route.snapshot(activity),1000);
          check(gate.take(a,route.snapshot(activity),1000)==a);
          X.Z16B.replaceSession=true;check(!route.open(activity,a,1000));check(X.Z16B.calls==1);
          X.Z16B.replaceSession=false;activity.session=session;
          check(gate.offer(request,1000));a=gate.begin(route.snapshot(activity),1000);
          check(gate.take(a,route.snapshot(activity),1000)==a);
          SystemClock.now=1000+ChatRequest.TTL+1;check(!route.open(activity,a,1000));check(X.Z16B.calls==1);
          SystemClock.now=1000;
          check(gate.offer(request,1000));a=gate.begin(route.snapshot(activity),1000);
          check(gate.take(a,route.snapshot(activity),1000)==a);
          InstagramMainActivity other=new InstagramMainActivity();other.session=session;
          check(!route.open(other,a,1000));check(X.Z16B.calls==1);
          check(X.Z16B.scrolled==null);
          String message="340282366920938463463374607431768211454";
          ChatRequest msg=ChatRequest.createMessage("123",thread,message,1000);
          check(gate.offer(msg,1000));a=gate.begin(route.snapshot(activity),1000);
          check(gate.take(a,route.snapshot(activity),1000)==a);check(route.open(activity,a,1000));
          check(X.Z16B.calls==2);check(thread.equals(X.Z16B.opened));check(message.equals(X.Z16B.scrolled));
          check(!route.open(activity,a,1000));
          check(gate.offer(request,1000));a=gate.begin(route.snapshot(activity),1000);
          check(gate.take(a,route.snapshot(activity),1000)==a);check(route.open(activity,a,1000));check(X.Z16B.scrolled==null);
          check(NativeChatRoute.declaredMethod(X.Z16B.class,"A0C").getReturnType()==void.class);
          try {NativeChatRoute.declaredMethod(X.Z16P.class,"A0C");throw new AssertionError("inherited method");}catch(NoSuchMethodException expected){checks++;}
          try {NativeChatRoute.declaredMethod(X.Z16B.class,"A0C",String.class);throw new AssertionError("wrong signature");}catch(NoSuchMethodException expected){checks++;}
          try {NativeChatRoute.declaredField(X.Z16P.class,"missing");throw new AssertionError("missing field");}catch(NoSuchFieldException expected){checks++;}
          ChatRequest media=ChatRequest.createMediaHandoff("123",thread,message,1000);
          check(gate.offer(media,1000));a=gate.begin(route.snapshot(activity),1000);
          check(!route.open(activity,a,1000));check(gate.take(a,route.snapshot(activity),1000)==a);
          check(route.open(activity,a,1000));check(X.Z16B.calls==4);check(message.equals(X.Z16B.scrolled));check(X.Z16B.autoOpened==null);
          check(!route.open(activity,a,1000));
          System.out.println("NativeChatRoute: "+checks+" assertions PASS");
        }
      }
    ''',
}
RENAMES = {b'Z2be': b'02be', b'ZkBE': b'0kBE', b'ZroX': b'0roX', b'Z4Tv': b'04Tv',
           b'Z000': b'0000', b'Z16P': b'016P', b'Z16B': b'016B'}


class NativeRouteTests(unittest.TestCase):
    def test_reviewed_route(self):
        with tempfile.TemporaryDirectory(dir=os.environ['TMPDIR']) as tmp:
            work = Path(tmp)
            files = []
            for name, content in FIXTURES.items():
                path = work / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content)
                files.append(str(path))
            classes = work / 'classes'
            subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(classes),
                            *files, str(SRC / 'ChatRequest.java'), str(SRC / 'module/NativeChatRoute.java'), str(SRC / 'module/AccountGate.java')], check=True)
            for path in list(classes.rglob('*.class')):
                data = path.read_bytes()
                for old, new in RENAMES.items():
                    data = data.replace(b'X/' + old, b'X/' + new)
                path.write_bytes(data)
                if path.parent.name == 'X' and path.stem.encode() in RENAMES:
                    path.rename(path.with_name(RENAMES[path.stem.encode()].decode() + '.class'))
            subprocess.run(['java', '-cp', str(classes), 'io.github.mikeyphw.ravenbridge.module.RouteFixture'], check=True)


if __name__ == '__main__': unittest.main(verbosity=2)
