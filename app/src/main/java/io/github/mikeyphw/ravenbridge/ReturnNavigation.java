package io.github.mikeyphw.ravenbridge;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;

/** Explicit user return to the enrolled client's public launcher, never a private route. */
final class ReturnNavigation {
    private ReturnNavigation() { }
    static boolean request(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || !activity.hasWindowFocus()) return false;
        long epoch = ChatQueue.epoch();
        try {
            BridgeTrust.Identity client = BridgeTrust.installed(activity);
            if (client == null || !client.valid() || !BridgeTrust.authorized(activity, BridgeProtocol.CLIENT, client.uid)) return false;
            Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(BridgeProtocol.CLIENT);
            ResolveInfo resolved = activity.getPackageManager().resolveActivity(query, 0);
            ActivityInfo target = resolved == null ? null : resolved.activityInfo;
            if (target == null || !target.enabled || !target.exported || !BridgeProtocol.CLIENT.equals(target.packageName)
                    || target.name == null || target.name.isEmpty() || target.applicationInfo == null
                    || target.applicationInfo.uid != client.uid || !target.applicationInfo.enabled) return false;
            // Construct our own explicit intent; never forward caller data, flags, extras or grants.
            Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(new ComponentName(BridgeProtocol.CLIENT, target.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (!client.same(BridgeTrust.installed(activity)) || !BridgeTrust.authorized(activity, BridgeProtocol.CLIENT, client.uid)
                    || epoch != ChatQueue.epoch() || activity.isFinishing() || activity.isDestroyed() || !activity.hasWindowFocus()) return false;
            activity.startActivity(launch);
            return true; // Request only; never proof of actual foreground or restored InstaDMX screen.
        } catch (RuntimeException e) { return false; }
    }
}
