package io.github.mikeyphw.ravenbridge;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** PackageManager-only adapter: fixed target, metadata queries, and read-only APK hashing. */
final class InstalledNavigationProbe implements NavigationDiscovery.Provider {
    private final PackageManager pm;
    InstalledNavigationProbe(PackageManager pm) { this.pm = pm; }

    @SuppressWarnings("deprecation") // Android 26/27 compatibility; current APIs selected when available.
    private PackageInfo info(int flags) throws NavigationDiscovery.Failure {
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                return pm.getPackageInfo(NavigationDiscovery.TARGET, PackageManager.PackageInfoFlags.of(flags));
            }
            return pm.getPackageInfo(NavigationDiscovery.TARGET, flags);
        } catch (PackageManager.NameNotFoundException e) {
            throw new NavigationDiscovery.Failure(NavigationDiscovery.Status.NOT_VISIBLE);
        }
    }

    @Override @SuppressWarnings("deprecation")
    public NavigationDiscovery.Snapshot snapshot() throws IOException, NavigationDiscovery.Failure {
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo pkg = info(flags);
        if (pkg.applicationInfo == null) throw new NavigationDiscovery.Failure(NavigationDiscovery.Status.UNAVAILABLE);
        Signature[] signatures;
        long versionCode;
        if (Build.VERSION.SDK_INT >= 28) {
            signatures = pkg.signingInfo == null ? null : pkg.signingInfo.getApkContentsSigners();
            versionCode = pkg.getLongVersionCode();
        } else {
            signatures = pkg.signatures;
            versionCode = Integer.toUnsignedLong(pkg.versionCode);
        }
        List<String> signers = new ArrayList<>();
        if (signatures != null) for (Signature signature : signatures) signers.add(NavigationDiscovery.sha256(signature.toByteArray()));
        List<NavigationDiscovery.Part> parts = new ArrayList<>();
        parts.add(new NavigationDiscovery.Part("base.apk", Paths.get(pkg.applicationInfo.sourceDir)));
        String[] splits = pkg.applicationInfo.splitSourceDirs;
        if (splits != null) {
            if (splits.length >= NavigationDiscovery.MAX_PARTS) throw new NavigationDiscovery.Failure(NavigationDiscovery.Status.LIMIT);
            for (String split : splits) {
                Path path = Paths.get(split);
                parts.add(new NavigationDiscovery.Part(path.getFileName().toString(), path));
            }
        }
        return new NavigationDiscovery.Snapshot(pkg.packageName, pkg.versionName, versionCode,
                pkg.lastUpdateTime, signers, parts);
    }

    @SuppressWarnings("deprecation")
    private void query(List<NavigationDiscovery.Candidate> out, NavigationDiscovery.Kind kind, String uri) throws NavigationDiscovery.Failure {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
        intent.setPackage(NavigationDiscovery.TARGET);
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        List<ResolveInfo> matches;
        if (Build.VERSION.SDK_INT >= 33) {
            matches = pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY));
        } else {
            matches = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
        }
        if (matches == null) throw new IllegalArgumentException("Unavailable resolver");
        for (ResolveInfo match : matches) add(out, kind, match.activityInfo);
    }

    private void add(List<NavigationDiscovery.Candidate> out, NavigationDiscovery.Kind kind, ActivityInfo activity) throws NavigationDiscovery.Failure {
        if (Thread.currentThread().isInterrupted()) throw new NavigationDiscovery.Failure(NavigationDiscovery.Status.CANCELLED);
        if (out.size() >= NavigationDiscovery.MAX_CANDIDATES) throw new NavigationDiscovery.Failure(NavigationDiscovery.Status.LIMIT);
        if (activity == null || !NavigationDiscovery.TARGET.equals(activity.packageName) || activity.applicationInfo == null) {
            throw new IllegalArgumentException("Foreign or incomplete component");
        }
        out.add(new NavigationDiscovery.Candidate(kind, activity.packageName, activity.name, activity.exported,
                activity.enabled && activity.applicationInfo.enabled, activity.permission != null && !activity.permission.isEmpty()));
    }

    @Override public List<NavigationDiscovery.Candidate> candidates() throws NavigationDiscovery.Failure {
        List<NavigationDiscovery.Candidate> result = new ArrayList<>();
        query(result, NavigationDiscovery.Kind.HTTPS_INBOX, NavigationDiscovery.HTTPS_INBOX);
        query(result, NavigationDiscovery.Kind.SCHEME_INBOX_HYPOTHESIS, NavigationDiscovery.SCHEME_INBOX);
        PackageInfo pkg = info(PackageManager.GET_ACTIVITIES | PackageManager.MATCH_DISABLED_COMPONENTS);
        if (!NavigationDiscovery.TARGET.equals(pkg.packageName)) throw new NavigationDiscovery.Failure(NavigationDiscovery.Status.UNAVAILABLE);
        if (pkg.activities != null) for (ActivityInfo activity : pkg.activities) {
            if (NavigationDiscovery.nameHint(activity.name)) add(result, NavigationDiscovery.Kind.DECLARED_NAME_HINT, activity);
        }
        return result;
    }
}
