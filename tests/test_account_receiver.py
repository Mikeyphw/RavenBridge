"""Execute the actual receiver and native route in a controlled Android boundary fixture.

No Instagram implementation or device behavior is simulated as real acceptance.
"""
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

from tests.test_native_chat_route import FIXTURES, RENAMES, SRC

STUBS = {
    'android/app/Activity.java': '''package android.app; public class Activity extends android.content.Context {
      public boolean finishing,destroyed,focused=true;
      private final Application app=new Application();
      public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}
      public boolean hasWindowFocus(){return focused;} public Application getApplication(){return app;}}
    ''',
    'android/app/Application.java': '''package android.app; public class Application extends android.content.Context {
      public interface ActivityLifecycleCallbacks {
        void onActivityCreated(Activity a,android.os.Bundle b);void onActivityStarted(Activity a);
        void onActivityResumed(Activity a);void onActivityPaused(Activity a);void onActivityStopped(Activity a);
        void onActivitySaveInstanceState(Activity a,android.os.Bundle b);void onActivityDestroyed(Activity a);}
      public static int registrations;
      public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks c){registrations++;}}
    ''',
    'android/content/Context.java': '''package android.content; public class Context {
      public static final int RECEIVER_EXPORTED=2;
      public final android.content.pm.PackageManager pm=new android.content.pm.PackageManager();
      public android.content.pm.PackageManager getPackageManager(){return pm;}
      public void registerReceiver(BroadcastReceiver r,IntentFilter f,String p,Object h,int flags){
        if(!f.actions.equals(java.util.Set.of("io.github.mikeyphw.ravenbridge.OPEN_EXISTING_CHAT","io.github.mikeyphw.ravenbridge.REVIEW_TEMPORARY_MEDIA","io.github.mikeyphw.ravenbridge.REVIEW_NATIVE_REPLAY","io.github.mikeyphw.ravenbridge.REVIEW_NATIVE_COMPOSER")))throw new AssertionError("actions");
        if(!p.equals("io.github.mikeyphw.ravenbridge.permission.NATIVE_NAVIGATION")||flags!=2)throw new AssertionError("permission");}}
    ''',
    'android/content/BroadcastReceiver.java': '''package android.content; public abstract class BroadcastReceiver {
      public String sender="io.github.mikeyphw.ravenbridge";public int uid=77;
      public abstract void onReceive(Context c,Intent i);
      public String getSentFromPackage(){return sender;}public int getSentFromUid(){return uid;}}
    ''',
    'android/content/IntentFilter.java': 'package android.content; public class IntentFilter { public final java.util.Set<String> actions=new java.util.HashSet<>();public IntentFilter(String a){actions.add(a);}public void addAction(String a){actions.add(a);} }',
    'android/content/Intent.java': '''package android.content; public class Intent {
      String action,pkg; public final android.os.Bundle data=new android.os.Bundle();
      public Intent(String a){action=a;}public Intent setPackage(String p){pkg=p;return this;}
      public Intent putExtra(String k,String v){data.m.put(k,v);return this;} public Intent putExtra(String k,long v){data.m.put(k,v);return this;}
      public String getAction(){return action;} public String getPackage(){return pkg;}
      public android.os.Bundle getExtras(){return data;}public String getStringExtra(String k){return (String)data.m.get(k);}
      public long getLongExtra(String k,long d){Object v=data.m.get(k);return v instanceof Long?(Long)v:d;}}
    ''',
    'android/content/DialogInterface.java': '''package android.content; public interface DialogInterface {
      interface OnClickListener {void onClick(DialogInterface d,int which);}
      interface OnDismissListener {void onDismiss(DialogInterface d);} }
    ''',
    'android/content/pm/ApplicationInfo.java': 'package android.content.pm; public class ApplicationInfo {public int uid=77;}',
    'android/content/pm/PermissionInfo.java': '''package android.content.pm; public class PermissionInfo {
      public static final int PROTECTION_SIGNATURE=2;public String packageName="io.github.mikeyphw.ravenbridge";
      public int protection=2;public int getProtection(){return protection;}}
    ''',
    'android/content/pm/PackageManager.java': '''package android.content.pm; public class PackageManager {
      public static class NameNotFoundException extends Exception {private static final long serialVersionUID=1L;}
      public static class ApplicationInfoFlags {public static ApplicationInfoFlags of(long n){return new ApplicationInfoFlags();}}
      public final PermissionInfo permission=new PermissionInfo();public final ApplicationInfo info=new ApplicationInfo();
      public String[] packages={"io.github.mikeyphw.ravenbridge"};
      public PermissionInfo getPermissionInfo(String p,int f)throws NameNotFoundException{return permission;}
      public ApplicationInfo getApplicationInfo(String p,ApplicationInfoFlags f)throws NameNotFoundException{return info;}
      public String[] getPackagesForUid(int uid){return packages;}}
    ''',
    'android/os/Build.java': 'package android.os; public class Build {public static class VERSION {public static int SDK_INT=35;}}',
    'android/os/Bundle.java': 'package android.os; public class Bundle {public final java.util.Map<String,Object> m=new java.util.HashMap<>();public int size(){return m.size();}public boolean containsKey(String k){return m.containsKey(k);}}',
    'android/os/Looper.java': 'package android.os; public class Looper {public static Looper getMainLooper(){return new Looper();}}',
    'android/os/Handler.java': '''package android.os; public class Handler {public static Runnable pending;
      public Handler(Looper l){} public void removeCallbacks(Runnable r){if(pending==r)pending=null;}
      public boolean postDelayed(Runnable r,long d){if(d<0||d>90001)throw new AssertionError("delay");pending=r;return true;}
      public static void fire(){Runnable r=pending;pending=null;if(r!=null)r.run();}}
    ''',
    'android/widget/Toast.java': '''package android.widget; public class Toast {public static final int LENGTH_SHORT=0;
      public static Toast makeText(android.app.Activity a,String t,int d){return new Toast();}public void show(){}}
    ''',
    'android/widget/Button.java': 'package android.widget; public class Button {public void setFilterTouchesWhenObscured(boolean b){if(!b)throw new AssertionError("obscured");}}',
    'android/view/View.java': 'package android.view; public class View {public boolean focus=true;public boolean hasWindowFocus(){return focus;}}',
    'android/view/Window.java': 'package android.view; public class Window {public final View view=new View();public View getDecorView(){return view;}}',
    'android/R.java': 'package android; public class R {public static class string {public static final int cancel=0;}}',
    'android/app/AlertDialog.java': '''package android.app; import android.content.DialogInterface;
      public class AlertDialog implements DialogInterface {
        public static final int BUTTON_POSITIVE=-1;public static AlertDialog visible;
        public String title,message,button;private OnClickListener positive;private OnDismissListener dismiss;private final android.view.Window window=new android.view.Window();
        public static class Builder {private final AlertDialog d=new AlertDialog();public Builder(Activity a){}
          public Builder setTitle(String s){d.title=s;return this;}public Builder setMessage(String s){d.message=s;return this;}
          public Builder setNegativeButton(int n,OnClickListener l){return this;}
          public Builder setPositiveButton(String s,OnClickListener l){d.button=s;d.positive=l;return this;}public AlertDialog create(){return d;}}
        public void setOnDismissListener(OnDismissListener l){dismiss=l;}public void show(){visible=this;}
        public void dismiss(){if(visible==this)visible=null;if(dismiss!=null)dismiss.onDismiss(this);}
        public void click(){positive.onClick(this,BUTTON_POSITIVE);dismiss();}
        public android.widget.Button getButton(int b){return new android.widget.Button();}
        public android.view.Window getWindow(){return window;}}
    ''',
    'io/github/mikeyphw/ravenbridge/module/ReceiverFixture.java': '''package io.github.mikeyphw.ravenbridge.module;
      import com.instagram.mainactivity.InstagramMainActivity;
      import com.instagram.common.session.UserSession;
      import io.github.mikeyphw.ravenbridge.ChatRequest;
      import android.app.AlertDialog;import android.content.Intent;import android.os.SystemClock;import android.os.Handler;
      public final class ReceiverFixture {
        static int checks; static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
        static Intent message(String account){ChatRequest r=ChatRequest.create(account,"340282366920938463463374607431768211455",SystemClock.now);
          return new Intent(ChatRequest.ACTION).setPackage(ChatRequest.TARGET).putExtra("account",r.account).putExtra("thread",r.thread).putExtra("nonce",r.nonce).putExtra("issued",r.issued);}
        static Intent handoff(String account,String item){ChatRequest r=ChatRequest.create(account,"340282366920938463463374607431768211455",SystemClock.now);
          Intent i=new Intent(ChatRequest.MEDIA_HANDOFF_ACTION).setPackage(ChatRequest.TARGET).putExtra("account",r.account).putExtra("thread",r.thread).putExtra("nonce",r.nonce).putExtra("issued",r.issued);
          return item==null?i:i.putExtra("message",item);}
        static Intent rb08(String action,String account,String item){ChatRequest r=ChatRequest.create(account,"340282366920938463463374607431768211455",SystemClock.now);
          Intent i=new Intent(action).setPackage(ChatRequest.TARGET).putExtra("account",r.account).putExtra("thread",r.thread).putExtra("nonce",r.nonce).putExtra("issued",r.issued);
          return item==null?i:i.putExtra("message",item);}
        public static void main(String[] args)throws Exception {
          NativeChatRoute route=new NativeChatRoute(ReceiverFixture.class.getClassLoader());
          ChatReceiver receiver=new ChatReceiver(route);InstagramMainActivity a=new InstagramMainActivity();
          UserSession s=(UserSession)a.session;receiver.focus(a);check(android.app.Application.registrations==1);
          receiver.sender="evil";receiver.onReceive(a,message("123"));check(AlertDialog.visible==null);
          receiver.sender=ChatRequest.COMPANION;receiver.uid=78;receiver.onReceive(a,message("123"));check(AlertDialog.visible==null);receiver.uid=77;
          a.pm.permission.protection=0;receiver.onReceive(a,message("123"));check(AlertDialog.visible==null);a.pm.permission.protection=2;
          a.pm.packages=new String[]{ChatRequest.COMPANION,"evil"};receiver.onReceive(a,message("123"));check(AlertDialog.visible==null);a.pm.packages=new String[]{ChatRequest.COMPANION};
          Intent first=message("999");receiver.onReceive(a,first);check(AlertDialog.visible==null);check(X.Z16B.calls==0);
          receiver.onActivityPaused(a);s.id="999";receiver.focus(a);check(AlertDialog.visible!=null);check(android.app.Application.registrations==1);
          AlertDialog.visible.click();check(X.Z16B.calls==1);check(AlertDialog.visible==null);
          receiver.onReceive(a,first);check(AlertDialog.visible==null);check(X.Z16B.calls==1);
          receiver.onReceive(a,message("999"));check(AlertDialog.visible!=null);s.id="123";AlertDialog.visible.click();check(X.Z16B.calls==1);
          receiver.onReceive(a,message("123"));check(AlertDialog.visible!=null);a.session=new UserSession();AlertDialog.visible.click();check(X.Z16B.calls==1);
          receiver.onReceive(a,message("123"));check(AlertDialog.visible!=null);AlertDialog old=AlertDialog.visible;receiver.onActivityPaused(a);check(AlertDialog.visible==null);old.click();check(X.Z16B.calls==1);
          receiver.focus(a);receiver.onReceive(a,message("123"));check(AlertDialog.visible!=null);AlertDialog.visible.getWindow().view.focus=false;AlertDialog.visible.click();check(X.Z16B.calls==1);
          receiver.onReceive(a,message("123"));check(AlertDialog.visible!=null);SystemClock.now+=ChatRequest.TTL+1;Handler.fire();check(AlertDialog.visible==null);check(X.Z16B.calls==1);
          receiver.onReceive(a,message("999"));check(AlertDialog.visible==null);SystemClock.now+=ChatRequest.TTL+1;Handler.fire();((UserSession)a.session).id="999";receiver.focus(a);check(AlertDialog.visible==null);
          receiver.onReceive(a,message("999"));check(AlertDialog.visible!=null);((UserSession)a.session).id="123";receiver.focus(a);check(AlertDialog.visible==null);check(X.Z16B.calls==1);
          receiver.onReceive(a,message("123"));check(AlertDialog.visible!=null);AlertDialog.visible.click();check(X.Z16B.calls==2);
          Intent malformed=message("123").putExtra("message", "local-abc");receiver.onReceive(a,malformed);check(AlertDialog.visible==null);
          Intent exact=message("123").putExtra("message", "340282366920938463463374607431768211454");
          receiver.onReceive(a,exact);check(AlertDialog.visible!=null);AlertDialog.visible.click();check(X.Z16B.calls==3);
          check("340282366920938463463374607431768211454".equals(X.Z16B.scrolled));
          receiver.onReceive(a,exact);check(AlertDialog.visible==null);check(X.Z16B.calls==3);
          receiver.onReceive(a,message("123"));check(AlertDialog.visible!=null);AlertDialog.visible.click();check(X.Z16B.calls==4);check(X.Z16B.scrolled==null);
          String item="340282366920938463463374607431768211454";
          receiver.onReceive(a,handoff("123",null));check(AlertDialog.visible==null);
          receiver.onReceive(a,handoff("123","local-1"));check(AlertDialog.visible==null);
          receiver.onReceive(a,handoff("123",item).putExtra("url","bad"));check(AlertDialog.visible==null);
          Intent extraKey=handoff("123",item);extraKey.data.m.remove("message");extraKey.putExtra("other",item);receiver.onReceive(a,extraKey);check(AlertDialog.visible==null);
          Intent wrongType=handoff("123",item);wrongType.data.m.put("message",123L);receiver.onReceive(a,wrongType);check(AlertDialog.visible==null);
          receiver.sender="evil";receiver.onReceive(a,handoff("123",item));check(AlertDialog.visible==null);receiver.sender=ChatRequest.COMPANION;
          receiver.onReceive(a,handoff("999",item));check(AlertDialog.visible==null);check(X.Z16B.calls==4);
          SystemClock.now+=ChatRequest.TTL+1;Handler.fire();receiver.focus(a);check(AlertDialog.visible==null);
          Intent media=handoff("123",item);receiver.onReceive(a,media);check(AlertDialog.visible!=null);check(X.Z16B.calls==4);
          check(AlertDialog.visible.title.contains("temporary media"));check(AlertDialog.visible.message.contains("may consume"));
          check(AlertDialog.visible.message.contains(item));check(AlertDialog.visible.button.equals("Find item"));
          AlertDialog.visible.click();check(X.Z16B.calls==5);check(item.equals(X.Z16B.scrolled));check(X.Z16B.autoOpened==null);
          receiver.onReceive(a,media);check(AlertDialog.visible==null);check(X.Z16B.calls==5);
          receiver.onReceive(a,handoff("123",item));check(AlertDialog.visible!=null);a.session=new UserSession();AlertDialog.visible.click();check(X.Z16B.calls==5);
          receiver.onReceive(a,handoff("123",item));check(AlertDialog.visible!=null);old=AlertDialog.visible;receiver.onActivityPaused(a);old.click();check(X.Z16B.calls==5);
          receiver.focus(a);receiver.onReceive(a,handoff("123",item));check(AlertDialog.visible!=null);SystemClock.now+=ChatRequest.TTL+1;Handler.fire();check(AlertDialog.visible==null);check(X.Z16B.calls==5);
          receiver.onReceive(a,message("123"));check(AlertDialog.visible!=null);check(AlertDialog.visible.button.equals("Open chat"));AlertDialog.visible.click();check(X.Z16B.calls==6);check(X.Z16B.scrolled==null);check(X.Z16B.autoOpened==null);
          String replayAction=ChatRequest.REPLAY_HANDOFF_ACTION, composerAction=ChatRequest.COMPOSER_HANDOFF_ACTION;
          receiver.onReceive(a,rb08(replayAction,"123",null));check(AlertDialog.visible==null);
          receiver.onReceive(a,rb08(replayAction,"123","local-1"));check(AlertDialog.visible==null);
          receiver.onReceive(a,rb08(composerAction,"123",item));check(AlertDialog.visible==null);
          receiver.onReceive(a,rb08(composerAction,"123",null).putExtra("text","draft"));check(AlertDialog.visible==null);
          receiver.sender="evil";receiver.onReceive(a,rb08(composerAction,"123",null));check(AlertDialog.visible==null);receiver.sender=ChatRequest.COMPANION;
          Intent replayRequest=rb08(replayAction,"123",item);receiver.onReceive(a,replayRequest);check(AlertDialog.visible!=null);check(X.Z16B.calls==6);
          check(AlertDialog.visible.title.contains("native replay"));check(AlertDialog.visible.message.contains("only if Instagram"));check(AlertDialog.visible.button.equals("Find replay item"));
          AlertDialog.visible.click();check(X.Z16B.calls==7);check(item.equals(X.Z16B.scrolled));check(X.Z16B.autoOpened==null);
          receiver.onReceive(a,replayRequest);check(AlertDialog.visible==null);check(X.Z16B.calls==7);
          receiver.onReceive(a,rb08(composerAction,"123",null));check(AlertDialog.visible!=null);check(AlertDialog.visible.title.contains("native composer"));
          check(AlertDialog.visible.message.contains("does not insert text"));check(AlertDialog.visible.button.equals("Open conversation"));
          AlertDialog.visible.click();check(X.Z16B.calls==8);check(X.Z16B.scrolled==null);check(X.Z16B.autoOpened==null);
          receiver.onReceive(a,rb08(replayAction,"123",item));check(AlertDialog.visible!=null);a.session=new UserSession();AlertDialog.visible.click();check(X.Z16B.calls==8);
          receiver.onReceive(a,rb08(composerAction,"123",null));check(AlertDialog.visible!=null);old=AlertDialog.visible;receiver.onActivityPaused(a);old.click();check(X.Z16B.calls==8);
          receiver.focus(a);receiver.onReceive(a,rb08(composerAction,"123",null));check(AlertDialog.visible!=null);SystemClock.now+=ChatRequest.TTL+1;Handler.fire();check(AlertDialog.visible==null);check(X.Z16B.calls==8);
          receiver.onReceive(a,rb08(replayAction,"999",item));check(AlertDialog.visible==null);check(X.Z16B.calls==8);
          SystemClock.now+=ChatRequest.TTL+1;Handler.fire();receiver.focus(a);check(AlertDialog.visible==null);
          System.out.println("ChatReceiver: "+checks+" assertions PASS");
        }
      }
    ''',
}


class ReceiverTests(unittest.TestCase):
    def test_foreground_account_flow(self):
        with tempfile.TemporaryDirectory(dir=os.environ['TMPDIR']) as tmp:
            work = Path(tmp)
            files = []
            for name, content in (FIXTURES | STUBS).items():
                path = work / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content)
                files.append(str(path))
            classes = work / 'classes'
            subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(classes), *files,
                            str(SRC / 'ChatRequest.java'), str(SRC / 'module/AccountGate.java'),
                            str(SRC / 'module/NativeChatRoute.java'), str(SRC / 'module/ChatReceiver.java')], check=True)
            for path in list(classes.rglob('*.class')):
                data = path.read_bytes()
                for old, new in RENAMES.items():
                    data = data.replace(b'X/' + old, b'X/' + new)
                path.write_bytes(data)
                if path.parent.name == 'X' and path.stem.encode() in RENAMES:
                    path.rename(path.with_name(RENAMES[path.stem.encode()].decode() + '.class'))
            subprocess.run(['java', '-cp', str(classes), 'io.github.mikeyphw.ravenbridge.module.ReceiverFixture'], check=True)


if __name__ == '__main__': unittest.main(verbosity=2)
