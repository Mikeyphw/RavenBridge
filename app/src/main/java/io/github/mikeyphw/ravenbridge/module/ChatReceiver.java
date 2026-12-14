package io.github.mikeyphw.ravenbridge.module;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import io.github.mikeyphw.ravenbridge.ChatRequest;

/** Main-thread one-way receiver. OS caller identity plus signature permission, then human confirmation. */
final class ChatReceiver extends BroadcastReceiver implements Application.ActivityLifecycleCallbacks {
    private final NativeChatRoute route;
    private final ChatRequest.ReplayGate replay = new ChatRequest.ReplayGate();
    private Activity foreground;
    private final AccountGate accounts = new AccountGate();
    private boolean waitingNotice;
    private final Handler main = new Handler(Looper.getMainLooper());
    private AlertDialog prompt;
    private final Runnable expiry = () -> {
        if (accounts.inspect(null, SystemClock.elapsedRealtime()) == AccountGate.State.EMPTY && prompt != null) {
            prompt.dismiss();
        }
    };
    private boolean registered;
    ChatReceiver(NativeChatRoute route) { this.route = route; }
    void focus(Activity activity) {
        if (Build.VERSION.SDK_INT < 34 || !activity.hasWindowFocus() || activity.isFinishing() || activity.isDestroyed()) return;
        if (!registered) {
            Application app = activity.getApplication();
            IntentFilter filter = new IntentFilter(ChatRequest.ACTION);
            filter.addAction(ChatRequest.MEDIA_HANDOFF_ACTION);
            filter.addAction(ChatRequest.REPLAY_HANDOFF_ACTION);
            filter.addAction(ChatRequest.COMPOSER_HANDOFF_ACTION);
            app.registerReceiver(this, filter, ChatRequest.PERMISSION, null, Context.RECEIVER_EXPORTED);
            app.registerActivityLifecycleCallbacks(this);
            registered = true;
        }
        foreground = activity;
        if (prompt != null) {
            try {
                if (!accounts.reviewValid(route.snapshot(activity), SystemClock.elapsedRealtime())) prompt.dismiss();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { prompt.dismiss(); }
        }
        show();
    }
    @Override public void onReceive(Context context, Intent intent) {
        if (Build.VERSION.SDK_INT < 34 || intent == null || !ChatRequest.TARGET.equals(intent.getPackage())) return;
        boolean mediaHandoff = ChatRequest.MEDIA_HANDOFF_ACTION.equals(intent.getAction());
        boolean replayHandoff = ChatRequest.REPLAY_HANDOFF_ACTION.equals(intent.getAction());
        boolean composerHandoff = ChatRequest.COMPOSER_HANDOFF_ACTION.equals(intent.getAction());
        if (!mediaHandoff && !replayHandoff && !composerHandoff && !ChatRequest.ACTION.equals(intent.getAction())) return;
        try {
            PackageManager pm = context.getPackageManager();
            PermissionInfo permission = pm.getPermissionInfo(ChatRequest.PERMISSION, 0);
            if (!ChatRequest.COMPANION.equals(permission.packageName) || permission.getProtection() != PermissionInfo.PROTECTION_SIGNATURE
                    || !ChatRequest.COMPANION.equals(getSentFromPackage()) || getSentFromUid() < 0) return;
            int uid = pm.getApplicationInfo(ChatRequest.COMPANION, PackageManager.ApplicationInfoFlags.of(0)).uid;
            String[] packages = pm.getPackagesForUid(uid);
            if (uid != getSentFromUid() || packages == null || packages.length != 1 || !ChatRequest.COMPANION.equals(packages[0])) return;
            Bundle extras = intent.getExtras();
            if (extras == null || !extras.containsKey("account") || !extras.containsKey("thread")
                    || !extras.containsKey("nonce") || !extras.containsKey("issued")) return;
            boolean hasMessage = extras.containsKey("message");
            if (extras.size() != (hasMessage ? 5 : 4) || ((mediaHandoff || replayHandoff) && !hasMessage) || (composerHandoff && hasMessage)) return;
            long now = SystemClock.elapsedRealtime();
            String account = intent.getStringExtra("account"), thread = intent.getStringExtra("thread"), nonce = intent.getStringExtra("nonce");
            long issued = intent.getLongExtra("issued", -1);
            ChatRequest request = replayHandoff
                    ? ChatRequest.parseReplayHandoff(account, thread, intent.getStringExtra("message"), nonce, issued, now)
                    : composerHandoff ? ChatRequest.parseComposerHandoff(account, thread, nonce, issued, now)
                    : mediaHandoff
                    ? ChatRequest.parseMediaHandoff(account, thread, intent.getStringExtra("message"), nonce, issued, now)
                    : hasMessage ? ChatRequest.parseMessage(account, thread, intent.getStringExtra("message"), nonce, issued, now)
                    : ChatRequest.parse(account, thread, nonce, issued, now);
            if (!replay.admit(request, now) || prompt != null || !accounts.offer(request, now)) return;
            waitingNotice = false;
            main.removeCallbacks(expiry);
            main.postDelayed(expiry, request.issued + ChatRequest.TTL - now + 1);
            show();
        } catch (PackageManager.NameNotFoundException | RuntimeException e) { /* fail closed */ }
    }
    private void show() {
        Activity activity = foreground;
        long now = SystemClock.elapsedRealtime();
        if (prompt != null || activity == null || !activity.hasWindowFocus() || !accounts.waiting(now)) return;
        AccountGate.Approval approval = null;
        try {
            AccountGate.Snapshot current = route.snapshot(activity);
            AccountGate.State state = accounts.inspect(current, now);
            if (state == AccountGate.State.WAITING_ACCOUNT || state == AccountGate.State.SESSION_UNAVAILABLE) {
                if (!waitingNotice) notify(activity, "RavenBridge: switch manually to the requested account before the request expires");
                waitingNotice = true;
                return;
            }
            approval = accounts.begin(current, now);
            if (approval == null) return;
            final AccountGate.Approval reviewed = approval;
            final ChatRequest request = reviewed.request;
            String title = request.replayHandoff ? "RavenBridge: find item for native replay?"
                    : request.composerHandoff ? "RavenBridge: open conversation for native composer?"
                    : request.mediaHandoff ? "RavenBridge: find temporary media in Instagram?"
                    : request.message == null ? "RavenBridge: open existing chat?" : "RavenBridge: navigate to message?";
            String mediaNotice = request.replayHandoff
                    ? "\nVerify the exact item in Instagram. Replay only if Instagram offers its own replay control and permits it. Stop if expired, consumed or denied. RavenBridge does not replay or alter viewing limits."
                    : request.composerHandoff
                    ? "\nOpen the existing conversation and use Instagram's composer yourself if available. RavenBridge does not insert text, attach files, focus a private editor or send messages."
                    : request.mediaHandoff
                    ? "\nVerify the exact item in the native chat before opening it yourself. Instagram controls availability, viewing limits and expiry. Opening may consume a permitted view. RavenBridge does not open, replay, save or confirm viewing."
                    : "";
            prompt = new AlertDialog.Builder(activity).setTitle(title)
                    .setMessage("Confirm this conversation in the currently matching account. No message will be sent. Account: " + request.account + "\nExisting thread: " + request.thread
                            + (request.message == null ? "" : "\nTarget message: " + request.message) + mediaNotice)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(request.replayHandoff ? "Find replay item" : request.composerHandoff ? "Open conversation" : request.mediaHandoff ? "Find item" : request.message == null ? "Open chat" : "Go to message", (dialog, which) -> {
                        try {
                            if (foreground == activity && prompt != null && prompt.getWindow() != null
                                    && prompt.getWindow().getDecorView().hasWindowFocus()) {
                                AccountGate.Approval accepted = accounts.take(reviewed, route.snapshot(activity), SystemClock.elapsedRealtime());
                                if (accepted != null && route.open(activity, accepted, SystemClock.elapsedRealtime())) {
                                    notify(activity, request.replayHandoff
                                            ? "RavenBridge: item navigation requested; replay only with Instagram's own permitted control"
                                            : request.composerHandoff ? "RavenBridge: conversation navigation requested; compose yourself in Instagram"
                                            : request.mediaHandoff
                                            ? "RavenBridge: item navigation requested; verify it and open only in Instagram"
                                            : "RavenBridge: navigation requested");
                                    return;
                                }
                            }
                            notify(activity, "RavenBridge: request expired or account session changed; submit again");
                        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { notify(activity, "RavenBridge: navigation unavailable"); }
                    }).create();
            prompt.setOnDismissListener(dialog -> { accounts.cancel(reviewed); if (prompt == dialog) prompt = null; });
            prompt.show();
            prompt.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            accounts.cancel(approval);
            if (prompt != null) { prompt.dismiss(); prompt = null; }
            notify(activity, "RavenBridge: navigation unavailable");
        }
    }
    private static void notify(Activity a, String text) { Toast.makeText(a, text, Toast.LENGTH_SHORT).show(); }
    private void invalidate(Activity a) { if (foreground == a) { foreground = null; accounts.lostForeground(); if (prompt != null) prompt.dismiss(); prompt = null; } }
    @Override public void onActivityCreated(Activity a, Bundle b) { }
    @Override public void onActivityStarted(Activity a) { }
    @Override public void onActivityResumed(Activity a) { }
    @Override public void onActivityPaused(Activity a) { invalidate(a); }
    @Override public void onActivityStopped(Activity a) { invalidate(a); }
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
    @Override public void onActivityDestroyed(Activity a) { invalidate(a); }
}
