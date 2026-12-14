package io.github.mikeyphw.ravenbridge;

import android.app.BroadcastOptions;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.os.Build;
import android.os.SystemClock;

/** Only the companion sends, after explicit approval and current client trust verification. */
final class ChatTransport {
    private ChatTransport() { }
    static boolean targetReviewed(Context c) {
        if (Build.VERSION.SDK_INT < 34) return false;
        try { return ReviewedInstagram.matches(c.getPackageManager().getApplicationInfo(ChatRequest.TARGET, PackageManager.ApplicationInfoFlags.of(0))); }
        catch (PackageManager.NameNotFoundException | RuntimeException e) { return false; }
    }
    static boolean dispatch(Context c, ChatQueue.Pending pending) {
        if (!ChatQueue.claimDispatch(pending)) return false;
        boolean submitted = false;
        try {
            submitted = send(c, pending);
            return submitted;
        } catch (RuntimeException | LinkageError e) { return false; }
        finally { ChatQueue.finishDispatch(pending, submitted); }
    }
    private static boolean send(Context c, ChatQueue.Pending pending) {
        if (Build.VERSION.SDK_INT < 34 || !ChatQueue.canDispatch(pending) || !pending.request.fresh(SystemClock.elapsedRealtime())
                || !BridgeTrust.authorized(c, BridgeProtocol.CLIENT, pending.uid)) return false;
        try {
            PackageManager pm = c.getPackageManager();
            PermissionInfo permission = pm.getPermissionInfo(ChatRequest.PERMISSION, 0);
            if (!ChatRequest.COMPANION.equals(permission.packageName) || permission.getProtection() != PermissionInfo.PROTECTION_SIGNATURE) return false;
            ApplicationInfo target = pm.getApplicationInfo(ChatRequest.TARGET, PackageManager.ApplicationInfoFlags.of(0));
            if (!ReviewedInstagram.matches(target) || !ChatQueue.canDispatch(pending) || !pending.request.fresh(SystemClock.elapsedRealtime())
                    || !BridgeTrust.authorized(c, BridgeProtocol.CLIENT, pending.uid)) return false;
            ChatRequest request = pending.request;
            Intent intent = new Intent(request.broadcastAction()).setPackage(ChatRequest.TARGET)
                    .putExtra("account", request.account).putExtra("thread", request.thread)
                    .putExtra("nonce", request.nonce).putExtra("issued", request.issued);
            if (request.message != null) intent.putExtra("message", request.message);
            BroadcastOptions options = BroadcastOptions.makeBasic().setShareIdentityEnabled(true);
            // Submission only; not evidence of receiver registration or chat opened.
            return ChatQueue.submit(pending, () -> c.sendBroadcast(intent, null, options.toBundle()));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) { return false; }
    }
}
