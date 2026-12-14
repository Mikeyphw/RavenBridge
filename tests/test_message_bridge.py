"""Execute the production IPC, queue and sender through a controlled Android boundary."""
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/io/github/mikeyphw/ravenbridge'
STUBS = {
    'android/content/Context.java': '''package android.content; public class Context {
      public final android.content.pm.PackageManager pm=new android.content.pm.PackageManager();
      public Intent last;public android.os.Bundle options;public android.content.pm.PackageManager getPackageManager(){return pm;}
      public void sendBroadcast(Intent i,String p,android.os.Bundle b){last=i;options=b;}}''',
    'android/content/ContentProvider.java': '''package android.content; import android.os.*;import android.net.Uri;import android.database.Cursor;
      public abstract class ContentProvider {
        public Context context=new Context();public String caller="io.github.mikeyphw.instadmx";
        public Context getContext(){return context;}public String getCallingPackage(){return caller;}
        public abstract boolean onCreate();public abstract Bundle call(String m,String a,Bundle b);
        public abstract Cursor query(Uri u,String[] p,String s,String[] a,String o);public abstract String getType(Uri u);
        public abstract Uri insert(Uri u,ContentValues v);public abstract int update(Uri u,ContentValues v,String s,String[] a);
        public abstract int delete(Uri u,String s,String[] a);public abstract int bulkInsert(Uri u,ContentValues[] v);
        public abstract ContentProviderResult[] applyBatch(java.util.ArrayList<ContentProviderOperation> o);
        public abstract Uri canonicalize(Uri u);public abstract Uri uncanonicalize(Uri u);public abstract boolean refresh(Uri u,Bundle b,CancellationSignal s); }''',
    'android/content/Intent.java': '''package android.content;public class Intent {
        public String action,pkg;public android.os.Bundle extras=new android.os.Bundle();
        public Intent(String a){action=a;}public Intent setPackage(String p){pkg=p;return this;}
        public Intent putExtra(String k,String v){extras.putString(k,v);return this;}public Intent putExtra(String k,long v){extras.putLong(k,v);return this;} }''',
    'android/content/pm/ApplicationInfo.java': 'package android.content.pm;public class ApplicationInfo {}',
    'android/content/pm/PermissionInfo.java': '''package android.content.pm;public class PermissionInfo {public static final int PROTECTION_SIGNATURE=2;
        public String packageName="io.github.mikeyphw.ravenbridge";public int protection=2;public int getProtection(){return protection;}}''',
    'android/content/pm/PackageManager.java': '''package android.content.pm;public class PackageManager {
        public static class NameNotFoundException extends Exception {private static final long serialVersionUID=1L;}
        public static class ApplicationInfoFlags {public static ApplicationInfoFlags of(long n){return new ApplicationInfoFlags();}}
        public PermissionInfo permission=new PermissionInfo();public boolean missing;
        public PermissionInfo getPermissionInfo(String p,int f)throws NameNotFoundException{if(missing)throw new NameNotFoundException();return permission;}
        public ApplicationInfo getApplicationInfo(String p,ApplicationInfoFlags f)throws NameNotFoundException{if(missing)throw new NameNotFoundException();return new ApplicationInfo();}}''',
    'android/os/Bundle.java': '''package android.os;public class Bundle {public final java.util.Map<String,Object> data=new java.util.HashMap<>();
      public void putString(String k,String v){data.put(k,v);}public void putInt(String k,int v){data.put(k,v);}public void putLong(String k,long v){data.put(k,v);}public void putBoolean(String k,boolean v){data.put(k,v);}
      public String getString(String k){Object v=data.get(k);return v instanceof String?(String)v:null;}
      public boolean containsKey(String k){return data.containsKey(k);}public int size(){return data.size();}}''',
    'android/os/Binder.java': '''package android.os;public class Binder {public static int uid=77;public static boolean cleared;
       public static int getCallingUid(){return uid;}public static long clearCallingIdentity(){if(cleared)throw new AssertionError("nested");cleared=true;return 1;}
       public static void restoreCallingIdentity(long x){if(!cleared||x!=1)throw new AssertionError("identity");cleared=false;}}''',
    'android/os/SystemClock.java': 'package android.os;public class SystemClock {public static long now=1000;public static long elapsedRealtime(){return now;}}',
    'android/os/Build.java': 'package android.os;public class Build {public static class VERSION {public static int SDK_INT=35;}}',
    'android/app/BroadcastOptions.java': '''package android.app;public class BroadcastOptions {private boolean shared;
       public static BroadcastOptions makeBasic(){return new BroadcastOptions();}public BroadcastOptions setShareIdentityEnabled(boolean b){shared=b;return this;}
       public android.os.Bundle toBundle(){android.os.Bundle b=new android.os.Bundle();b.putBoolean("shared",shared);return b;}}''',
    'io/github/mikeyphw/ravenbridge/BridgeTrust.java': '''package io.github.mikeyphw.ravenbridge;class BridgeTrust {static boolean allowed=true;
       static boolean authorized(android.content.Context c,String p,int u){return allowed&&BridgeProtocol.CLIENT.equals(p)&&u==77;}}''',
    'io/github/mikeyphw/ravenbridge/ReviewedInstagram.java': '''package io.github.mikeyphw.ravenbridge;class ReviewedInstagram {static boolean matches=true;
       static boolean matches(android.content.pm.ApplicationInfo i){return matches;}}''',
    'io/github/mikeyphw/ravenbridge/MessageBridgeFixture.java': '''package io.github.mikeyphw.ravenbridge;
      import android.os.*;import android.content.*;public final class MessageBridgeFixture {
        static int checks;static String thread="340282366920938463463374607431768211455",msg="340282366920938463463374607431768211454";
        static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
        static Bundle payload(String m){Bundle b=new Bundle();b.putString("account","123");b.putString("long_thread_id",thread);if(m!=null)b.putString("message_id",m);return b;}
        static String call(BridgeProvider p,String op,String v,Bundle b){String result=p.call(op,v,b).getString("status");check(!Binder.cleared);return result;}
        static Bundle handle(String id){Bundle b=new Bundle();b.putString("request_id",id);return b;}
        static String tracked(BridgeProvider p,String op,Bundle data){Bundle b=p.call(op,"6",data);check(b.getString("status").equals("QUEUED_FOR_REVIEW"));String id=b.getString("request_id");check(ChatQueue.validHandle(id));return id;}
        static void receiptTests(BridgeProvider p){
          Bundle n=p.call("negotiate","6",null);check(n.data.get("request_receipt_supported").equals(true));check(n.data.get("native_outcome_verified").equals(false));check(n.data.get("automatic_return_available").equals(false));
          check(!p.call("status","5",null).containsKey("request_receipt_supported"));
          check(call(p,"request_status","5",null).equals("UNSUPPORTED_OPERATION"));
          check(call(p,"request_status","6",null).equals("INVALID_REQUEST"));
          check(call(p,"request_status","6",handle("bad")).equals("INVALID_REQUEST"));
          String id=tracked(p,"request_replay_handoff",payload(msg));Bundle h=handle(id);
          check(!id.equals(ChatQueue.peek().request.nonce));
          check(call(p,"request_status","6",h).equals("QUEUED_FOR_REVIEW"));
          check(ChatQueue.status(id,88,ChatQueue.epoch()).equals("UNKNOWN_OR_EXPIRED"));
          check(call(p,"request_status","6",handle("12345678-1234-4234-8234-123456789abc")).equals("UNKNOWN_OR_EXPIRED"));
          Bundle extra=handle(id);extra.putString("account","123");check(call(p,"request_status","6",extra).equals("INVALID_REQUEST"));
          Bundle typed=new Bundle();typed.putLong("request_id",1);check(call(p,"request_status","6",typed).equals("INVALID_REQUEST"));
          check(call(p,"acknowledge_request","6",h).equals("NOT_TERMINAL"));
          ChatQueue.Pending pending=ChatQueue.peek();check(call(p,"cancel_request","6",h).equals("CANCELLED"));
          check(!ChatQueue.beginDispatch(pending));check(!ChatTransport.dispatch(p.context,pending));
          check(call(p,"request_status","6",h).equals("CANCELLED"));check(call(p,"request_chat","6",payload(null)).equals("BUSY"));
          check(call(p,"acknowledge_request","6",h).equals("ACKNOWLEDGED"));check(call(p,"request_status","6",h).equals("UNKNOWN_OR_EXPIRED"));
          id=tracked(p,"request_composer_handoff",payload(null));h=handle(id);pending=ChatQueue.peek();check(ChatQueue.beginDispatch(pending));
          check(call(p,"request_status","6",h).equals("DISPATCHING"));check(call(p,"cancel_request","6",h).equals("NOT_CANCELLABLE"));
          check(call(p,"request_chat","2",payload(null)).equals("BUSY"));check(call(p,"acknowledge_request","6",h).equals("NOT_TERMINAL"));
          check(ChatTransport.dispatch(p.context,pending));check(!ChatTransport.dispatch(p.context,pending));check(p.context.last.action.equals(ChatRequest.COMPOSER_HANDOFF_ACTION));
          check(!p.context.last.extras.containsKey("request_id"));check(call(p,"request_status","6",h).equals("SUBMITTED_UNVERIFIED"));check(call(p,"cancel_request","6",h).equals("NOT_CANCELLABLE"));
          check(call(p,"acknowledge_request","6",h).equals("ACKNOWLEDGED"));
          id=tracked(p,"request_media_handoff",payload(msg));h=handle(id);pending=ChatQueue.peek();check(ChatQueue.beginDispatch(pending));
          ReviewedInstagram.matches=false;check(!ChatTransport.dispatch(p.context,pending));ReviewedInstagram.matches=true;
          check(call(p,"request_status","6",h).equals("SUBMISSION_UNCONFIRMED"));check(call(p,"acknowledge_request","6",h).equals("ACKNOWLEDGED"));
          id=tracked(p,"request_chat",payload(null));h=handle(id);pending=ChatQueue.peek();check(ChatQueue.reject(pending));
          ChatQueue.invalidateIfPending(null);check(call(p,"request_status","6",h).equals("SUBMISSION_UNCONFIRMED"));
          check(call(p,"request_chat","2",payload(null)).equals("QUEUED_FOR_REVIEW"));ChatQueue.Pending legacy=ChatQueue.peek();check(ChatQueue.take(legacy));
          check(call(p,"request_status","6",h).equals("SUBMISSION_UNCONFIRMED"));check(call(p,"acknowledge_request","6",h).equals("ACKNOWLEDGED"));
          id=tracked(p,"request_chat",payload(null));h=handle(id);pending=ChatQueue.peek();check(ChatQueue.beginDispatch(pending));check(ChatQueue.claimDispatch(pending));check(!ChatQueue.claimDispatch(pending));
          final int[] sent={0};check(ChatQueue.submit(pending,()->sent[0]++));check(!ChatQueue.submit(pending,()->sent[0]++));check(sent[0]==1);
          long epoch=ChatQueue.epoch();ChatQueue.clear();check(ChatQueue.epoch()!=epoch);check(!ChatQueue.submit(pending,()->{throw new AssertionError("stale dispatch");}));
          check(ChatQueue.offer(ChatRequest.create("123",thread,SystemClock.now),77,true,epoch)==null);
          String newer=tracked(p,"request_message",payload(msg));ChatQueue.finishDispatch(pending,true);check(call(p,"request_status","6",handle(newer)).equals("QUEUED_FOR_REVIEW"));check(call(p,"request_status","6",h).equals("UNKNOWN_OR_EXPIRED"));
          SystemClock.now+=ChatRequest.TTL+1;check(ChatQueue.peek()==null);check(call(p,"request_status","6",handle(newer)).equals("UNKNOWN_OR_EXPIRED"));
          Build.VERSION.SDK_INT=33;check(call(p,"request_status","6",h).equals("UNAVAILABLE"));Build.VERSION.SDK_INT=35;
          BridgeTrust.allowed=false;try{p.call("request_status","6",h);throw new AssertionError("trust");}catch(SecurityException expected){check(!Binder.cleared);}BridgeTrust.allowed=true;
        }
        public static void main(String[] args){BridgeProvider p=new BridgeProvider();check(p.onCreate());
          Bundle n=p.call("negotiate","3",null);check(n.data.get("protocol_max").equals(6));check(n.data.get("message_request_supported").equals(true));
          check(n.data.get("chat_request_supported").equals(true));check(n.data.get("navigation_available").equals(false));check(n.data.get("module_activation_verified").equals(false));
          check(p.call("status","2",null).data.get("message_request_supported").equals(false));check(p.call("status","1",null).data.get("chat_request_supported").equals(false));
          check(call(p,"request_message","1",null).equals("UNSUPPORTED_OPERATION"));
          check(call(p,"request_message","2",payload(msg)).equals("INVALID_REQUEST"));
          for(String bad:new String[]{null,"","local-1","0","01"," 1","mid.$opaque"})check(call(p,"request_message","3",payload(bad)).equals("INVALID_REQUEST"));
          Bundle extra=payload(msg);extra.putString("other","1");check(call(p,"request_message","3",extra).equals("INVALID_REQUEST"));
          Bundle typed=payload(null);typed.putLong("message_id",123);check(call(p,"request_message","3",typed).equals("INVALID_REQUEST"));
          check(call(p,"request_chat","3",payload(msg)).equals("INVALID_REQUEST"));check(ChatQueue.peek()==null);
          Build.VERSION.SDK_INT=33;check(call(p,"request_message","3",payload(msg)).equals("UNAVAILABLE"));Build.VERSION.SDK_INT=35;
          BridgeTrust.allowed=false;try{p.call("request_message","3",payload(msg));throw new AssertionError("trust");}catch(SecurityException expected){check(!Binder.cleared);}
          BridgeTrust.allowed=true;p.caller="foreign";try{p.call("request_message","3",payload(msg));throw new AssertionError("caller");}catch(SecurityException expected){check(!Binder.cleared);}p.caller=BridgeProtocol.CLIENT;
          check(call(p,"request_message","3",payload(msg)).equals("QUEUED_FOR_REVIEW"));ChatQueue.Pending pending=ChatQueue.peek();
          check(msg.equals(pending.request.message));check(thread.equals(pending.request.thread));check(pending.uid==77);check(call(p,"request_chat","2",payload(null)).equals("BUSY"));
          check(ChatQueue.beginDispatch(pending));check(!ChatQueue.beginDispatch(pending));check(ChatTransport.dispatch(p.context,pending));
          check(p.context.last.action.equals(ChatRequest.ACTION));check(p.context.last.pkg.equals(ChatRequest.TARGET));check(p.context.last.extras.size()==5);
          check(msg.equals(p.context.last.extras.getString("message")));check(thread.equals(p.context.last.extras.getString("thread")));check(p.context.options.data.get("shared").equals(true));
          p.context.last=null;check(!ChatTransport.dispatch(p.context,pending));check(p.context.last==null);
          for(int failure=0;failure<4;failure++) {
            check(call(p,"request_message","3",payload(msg)).equals("QUEUED_FOR_REVIEW"));pending=ChatQueue.peek();check(ChatQueue.beginDispatch(pending));
            if(failure==0) ReviewedInstagram.matches=false;
            if(failure==1) p.context.pm.permission.protection=0;
            if(failure==2) BridgeTrust.allowed=false;
            if(failure==3) SystemClock.now+=ChatRequest.TTL+1;
            check(!ChatTransport.dispatch(p.context,pending));check(p.context.last==null);
            ReviewedInstagram.matches=true;p.context.pm.permission.protection=2;BridgeTrust.allowed=true;
          }
          check(call(p,"request_chat","3",payload(null)).equals("QUEUED_FOR_REVIEW"));pending=ChatQueue.peek();check(pending.request.message==null);check(ChatQueue.beginDispatch(pending));
          check(ChatTransport.dispatch(p.context,pending));check(p.context.last.extras.size()==4);check(!p.context.last.extras.containsKey("message"));
          check(call(p,"request_chat","2",payload(null)).equals("QUEUED_FOR_REVIEW"));SystemClock.now+=ChatRequest.TTL+1;check(ChatQueue.peek()==null);
          Bundle v4=p.call("negotiate","4",null);check(v4.data.get("protocol_max").equals(6));check(v4.data.get("media_handoff_supported").equals(true));
          check(v4.data.get("direct_media_view_available").equals(false));check(v4.data.get("message_request_supported").equals(true));
          for(String v:new String[]{"1","2","3"}){check(p.call("status",v,null).data.get("media_handoff_supported").equals(false));
            check(call(p,"request_media_handoff",v,payload(msg)).equals("INVALID_REQUEST"));}
          check(call(p,"request_media_handoff","7",null).equals("UNSUPPORTED_VERSION"));
          for(String bad:new String[]{null,"","0","01","local-1","mid.$opaque"})check(call(p,"request_media_handoff","4",payload(bad)).equals("INVALID_REQUEST"));
          check(call(p,"request_media_handoff","4",typed).equals("INVALID_REQUEST"));check(call(p,"request_media_handoff","4",extra).equals("INVALID_REQUEST"));
          Build.VERSION.SDK_INT=33;check(call(p,"request_media_handoff","4",payload(msg)).equals("UNAVAILABLE"));
          check(p.call("status","4",null).data.get("media_handoff_supported").equals(false));Build.VERSION.SDK_INT=35;
          BridgeTrust.allowed=false;try{p.call("request_media_handoff","4",payload(msg));throw new AssertionError("trust");}catch(SecurityException expected){check(!Binder.cleared);}BridgeTrust.allowed=true;
          check(call(p,"request_media_handoff","4",payload(msg)).equals("QUEUED_FOR_REVIEW"));pending=ChatQueue.peek();
          check(pending.request.mediaHandoff);check(msg.equals(pending.request.message));check(thread.equals(pending.request.thread));
          check(call(p,"request_message","4",payload(msg)).equals("BUSY"));check(ChatQueue.beginDispatch(pending));
          check(ChatTransport.dispatch(p.context,pending));check(p.context.last.action.equals(ChatRequest.MEDIA_HANDOFF_ACTION));
          check(p.context.last.pkg.equals(ChatRequest.TARGET));check(p.context.last.extras.size()==5);
          check(msg.equals(p.context.last.extras.getString("message")));check(p.context.options.data.get("shared").equals(true));
          p.context.last=null;check(!ChatTransport.dispatch(p.context,pending));check(p.context.last==null);
          for(int failure=0;failure<3;failure++) {
            check(call(p,"request_media_handoff","4",payload(msg)).equals("QUEUED_FOR_REVIEW"));pending=ChatQueue.peek();check(ChatQueue.beginDispatch(pending));
            if(failure==0) BridgeTrust.allowed=false;
            if(failure==1) ReviewedInstagram.matches=false;
            if(failure==2) SystemClock.now+=ChatRequest.TTL+1;
            check(!ChatTransport.dispatch(p.context,pending));check(p.context.last==null);
            BridgeTrust.allowed=true;ReviewedInstagram.matches=true;
          }
          check(call(p,"request_message","4",payload(msg)).equals("QUEUED_FOR_REVIEW"));pending=ChatQueue.peek();check(!pending.request.mediaHandoff);check(ChatQueue.beginDispatch(pending));
          check(ChatTransport.dispatch(p.context,pending));check(p.context.last.action.equals(ChatRequest.ACTION));
          Bundle v5=p.call("negotiate","5",null);
          check(v5.data.get("protocol_max").equals(6));check(v5.data.get("replay_handoff_supported").equals(true));
          check(v5.data.get("composer_handoff_supported").equals(true));check(v5.data.get("media_handoff_supported").equals(true));
          check(v5.data.get("direct_replay_available").equals(false));check(v5.data.get("direct_composer_available").equals(false));
          for(String v:new String[]{"1","2","3","4"}) {
            check(p.call("status",v,null).data.get("replay_handoff_supported").equals(false));
            check(p.call("status",v,null).data.get("composer_handoff_supported").equals(false));
            check(call(p,"request_replay_handoff",v,payload(msg)).equals("INVALID_REQUEST"));
            check(call(p,"request_composer_handoff",v,payload(null)).equals("INVALID_REQUEST"));
          }
          for(String bad:new String[]{null,"","0","01","local-1","mid.$opaque"})check(call(p,"request_replay_handoff","5",payload(bad)).equals("INVALID_REQUEST"));
          check(call(p,"request_replay_handoff","5",typed).equals("INVALID_REQUEST"));
          check(call(p,"request_replay_handoff","5",extra).equals("INVALID_REQUEST"));
          check(call(p,"request_composer_handoff","5",payload(msg)).equals("INVALID_REQUEST"));
          Bundle draft=payload(null);draft.putString("text","draft");check(call(p,"request_composer_handoff","5",draft).equals("INVALID_REQUEST"));
          Bundle uri=payload(null);uri.putString("uri","content://example");check(call(p,"request_composer_handoff","5",uri).equals("INVALID_REQUEST"));
          Build.VERSION.SDK_INT=33;check(call(p,"request_replay_handoff","5",payload(msg)).equals("UNAVAILABLE"));
          check(call(p,"request_composer_handoff","5",payload(null)).equals("UNAVAILABLE"));Build.VERSION.SDK_INT=35;
          BridgeTrust.allowed=false;for(String op:new String[]{"request_replay_handoff","request_composer_handoff"}){try{p.call(op,"5",payload(null));throw new AssertionError("trust");}catch(SecurityException expected){check(!Binder.cleared);}}BridgeTrust.allowed=true;
          check(call(p,"request_replay_handoff","5",payload(msg)).equals("QUEUED_FOR_REVIEW"));pending=ChatQueue.peek();
          check(pending.request.replayHandoff && msg.equals(pending.request.message));
          check(call(p,"request_composer_handoff","5",payload(null)).equals("BUSY"));check(ChatQueue.beginDispatch(pending));
          check(ChatTransport.dispatch(p.context,pending));check(p.context.last.action.equals(ChatRequest.REPLAY_HANDOFF_ACTION));check(p.context.last.extras.size()==5);
          check(call(p,"request_composer_handoff","5",payload(null)).equals("QUEUED_FOR_REVIEW"));pending=ChatQueue.peek();
          check(pending.request.composerHandoff && pending.request.message==null);check(ChatQueue.beginDispatch(pending));
          check(ChatTransport.dispatch(p.context,pending));check(p.context.last.action.equals(ChatRequest.COMPOSER_HANDOFF_ACTION));check(p.context.last.extras.size()==4);
          check(!p.context.last.extras.containsKey("message"));
          SystemClock.now+=ChatRequest.TTL+1;check(!ChatTransport.dispatch(p.context,pending));
          check(call(p,"request_media_handoff","5",payload(msg)).equals("QUEUED_FOR_REVIEW"));pending=ChatQueue.peek();check(pending.request.mediaHandoff);check(ChatQueue.take(pending));
          receiptTests(p);
          System.out.println("MessageBridge: "+checks+" assertions PASS");}}
      ''',
}
for fqcn in ('android.content.ContentValues', 'android.content.ContentProviderOperation', 'android.content.ContentProviderResult',
             'android.os.CancellationSignal', 'android.net.Uri', 'android.database.Cursor'):
    package, name = fqcn.rsplit('.', 1)
    STUBS[fqcn.replace('.', '/') + '.java'] = f'package {package}; public class {name} {{}}'


class MessageBridgeTests(unittest.TestCase):
    def test_provider_queue_transport(self):
        with tempfile.TemporaryDirectory(dir=os.environ['TMPDIR']) as tmp:
            root = Path(tmp)
            paths = []
            for name, content in STUBS.items():
                path = root / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content)
                paths.append(str(path))
            subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(root/'classes'),
                            *paths, *(str(SRC / f) for f in ('BridgeProtocol.java','BridgeProvider.java','ChatRequest.java','ChatQueue.java','ChatTransport.java'))], check=True)
            subprocess.run(['java','-cp',str(root/'classes'),'io.github.mikeyphw.ravenbridge.MessageBridgeFixture'], check=True)

    def test_lint_contract(self):
        route = (SRC / 'module/NativeChatRoute.java').read_text()
        self.assertIn('owner.getDeclaredMethods()', route)
        self.assertIn('owner.getDeclaredFields()', route)
        self.assertNotIn('.getDeclaredMethod(', route)
        self.assertNotIn('.getDeclaredField(', route)
        self.assertNotIn('setAccessible(', route)
        self.assertNotIn('SuppressLint', route)
        self.assertIn('lint { abortOnError true; warningsAsErrors false }', (ROOT/'app/build.gradle').read_text())
        self.assertIn(':app:assembleDebug :app:lintDebug', (ROOT/'.github/workflows/ci.yml').read_text())


if __name__ == '__main__': unittest.main(verbosity=2)
