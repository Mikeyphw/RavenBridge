package io.github.mikeyphw.ravenbridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Private local trust enrollment. Only the visible, explicit confirmation UI can change trust. */
final class BridgeTrust {
    private static final String FILE = "rb03_client_trust";
    private static final String KEY = "approved_current_signers";
    private static final Object LOCK = new Object();
    private static boolean storageFailed;
    private BridgeTrust() { }

    static final class Identity {
        final int uid;
        final boolean exclusiveUid;
        final Set<String> pins;
        Identity(int uid, boolean exclusiveUid, Set<String> pins) {
            this.uid = uid;
            this.exclusiveUid = exclusiveUid;
            this.pins = pins;
        }
        boolean valid() { return uid >= 0 && exclusiveUid && !pins.isEmpty(); }
        boolean same(Identity other) {
            return other != null && valid() && other.valid() && uid == other.uid && pins.equals(other.pins);
        }
    }

    @SuppressWarnings("deprecation") // Shared UID and pre-28 signing metadata are needed for fail-closed legacy support.
    static Identity installed(Context context) {
        PackageManager pm = context.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        try {
            PackageInfo info = Build.VERSION.SDK_INT >= 33
                    ? pm.getPackageInfo(BridgeProtocol.CLIENT, PackageManager.PackageInfoFlags.of(flags))
                    : pm.getPackageInfo(BridgeProtocol.CLIENT, flags);
            if (!BridgeProtocol.CLIENT.equals(info.packageName) || info.applicationInfo == null || !info.applicationInfo.enabled) return null;
            int uid = info.applicationInfo.uid;
            String[] packages = pm.getPackagesForUid(uid);
            boolean exclusive = info.sharedUserId == null && packages != null && packages.length == 1
                    && BridgeProtocol.CLIENT.equals(packages[0]);
            Signature[] signatures = Build.VERSION.SDK_INT >= 28
                    ? (info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners()) : info.signatures;
            if (signatures == null || signatures.length == 0 || signatures.length > 8) return null;
            List<String> hashes = new ArrayList<>();
            for (Signature signature : signatures) {
                if (signature == null) return null;
                hashes.add(NavigationDiscovery.sha256(signature.toByteArray()));
            }
            return new Identity(uid, exclusive, BridgeProtocol.pins(hashes));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static Set<String> trustedLocked(Context context) {
        if (storageFailed) return Collections.emptySet();
        try {
            return BridgeProtocol.pins(prefs(context).getStringSet(KEY, Collections.emptySet()));
        } catch (RuntimeException e) {
            storageFailed = true;
            return Collections.emptySet();
        }
    }

    static boolean hasEnrollment(Context context) {
        synchronized (LOCK) { return !trustedLocked(context).isEmpty(); }
    }

    static boolean authorized(Context context, String callingPackage, int callingUid) {
        if (!BridgeProtocol.CLIENT.equals(callingPackage)) return false;
        synchronized (LOCK) {
            Identity current = installed(context);
            return current != null && BridgeProtocol.authorized(callingPackage, callingUid, current.uid,
                    current.exclusiveUid, trustedLocked(context), current.pins);
        }
    }

    static boolean approve(Context context, Identity reviewed) {
        synchronized (LOCK) {
            if (reviewed == null || !reviewed.same(installed(context))) return false;
            ChatQueue.clear();
            try {
                boolean saved = prefs(context).edit().putStringSet(KEY, reviewed.pins).commit();
                storageFailed = !saved;
                return saved;
            } catch (RuntimeException e) { storageFailed = true; return false; }
        }
    }

    static boolean revoke(Context context) {
        synchronized (LOCK) {
            ChatQueue.clear();
            try {
                boolean saved = prefs(context).edit().remove(KEY).commit();
                storageFailed = !saved;
                return saved;
            } catch (RuntimeException e) { storageFailed = true; return false; }
        }
    }
}
