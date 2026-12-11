package io.github.mikeyphw.ravenbridge;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.graphics.Color;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Future;

public final class MainActivity extends Activity {
    private TextView status;
    private TextView discoveryStatus;
    private Button scanButton;
    private Button copyButton;
    private final ThreadPoolExecutor scanWorker = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(1));
    private Future<?> scanTask;
    private long scanGeneration;
    private boolean resumed;
    private NavigationDiscovery.Report report;
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24), dp(24), dp(24), dp(24));
        if (Build.VERSION.SDK_INT >= 30) {
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                body.setPadding(dp(24) + bars.left, dp(24) + bars.top, dp(24) + bars.right, dp(24) + bars.bottom);
                return insets;
            });
        }
        scroll.addView(body);
        addText(body, getString(R.string.app_name), 32, true);
        addText(body, getString(R.string.subtitle), 16, false);
        addText(body, getString(R.string.milestone_version), 13, false);
        addText(body, getString(R.string.instagram_heading), 20, true);
        status = addText(body, "", 16, false);
        Button refresh = new Button(this);
        refresh.setText(R.string.refresh);
        refresh.setOnClickListener(view -> updateStatus());
        body.addView(refresh);
        addText(body, getString(R.string.module_heading), 20, true);
        addText(body, getString(R.string.module_status), 16, false);
        addText(body, getString(R.string.discovery_heading), 20, true);
        addText(body, getString(R.string.discovery_explanation), 16, false);
        scanButton = new Button(this);
        scanButton.setText(R.string.discovery_scan);
        scanButton.setOnClickListener(view -> {
            if (scanTask != null) clearDiscovery();
            else startDiscovery();
        });
        body.addView(scanButton);
        discoveryStatus = addText(body, getString(R.string.discovery_idle), 13, false);
        discoveryStatus.setTextIsSelectable(true);
        copyButton = new Button(this);
        copyButton.setText(R.string.discovery_copy);
        copyButton.setEnabled(false);
        copyButton.setOnClickListener(view -> copyDiscovery());
        body.addView(copyButton);
        addText(body, getString(R.string.privacy_heading), 20, true);
        addText(body, getString(R.string.privacy_status), 16, false);
        setContentView(scroll);
    }
    private TextView addText(LinearLayout parent, String text, int sp, boolean heading) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(Color.rgb(29, 34, 52));
        if (heading) {
            view.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
            if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(heading ? 20 : 8);
        parent.addView(view, params);
        return view;
    }
    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        updateStatus();
    }
    @Override protected void onPause() {
        resumed = false;
        clearDiscovery();
        super.onPause();
    }
    @Override protected void onDestroy() {
        clearDiscovery();
        scanWorker.shutdownNow();
        super.onDestroy();
    }
    private void clearDiscovery() {
        scanGeneration++;
        if (scanTask != null) scanTask.cancel(true);
        scanWorker.purge(); // Cancelled queued scans must not accumulate behind a blocked provider.
        scanTask = null;
        report = null;
        scanButton.setText(R.string.discovery_scan);
        discoveryStatus.setText(R.string.discovery_idle);
        copyButton.setEnabled(false);
    }
    private void startDiscovery() {
        if (!resumed || scanTask != null) return;
        report = null;
        copyButton.setEnabled(false);
        scanButton.setText(R.string.discovery_cancel);
        discoveryStatus.setText(R.string.discovery_scanning);
        long generation = ++scanGeneration;
        InstalledNavigationProbe probe = new InstalledNavigationProbe(getApplicationContext().getPackageManager());
        scanTask = scanWorker.submit(() -> {
            NavigationDiscovery.Report result = NavigationDiscovery.scan(probe);
            runOnUiThread(() -> {
                if (!resumed || scanGeneration != generation) return;
                scanTask = null;
                scanButton.setText(R.string.discovery_scan);
                if (result.hasEvidence()) {
                    report = result;
                    discoveryStatus.setText(result.text());
                    copyButton.setEnabled(true);
                } else {
                    switch (result.status()) {
                        case NOT_VISIBLE: discoveryStatus.setText(R.string.not_found); break;
                        case STALE: discoveryStatus.setText(R.string.discovery_stale); break;
                        case CANCELLED: discoveryStatus.setText(R.string.discovery_idle); break;
                        case LIMIT: discoveryStatus.setText(R.string.discovery_limit); break;
                        default: discoveryStatus.setText(R.string.discovery_unavailable); break;
                    }
                }
            });
        });
    }
    private void copyDiscovery() {
        if (!resumed || report == null || !report.hasEvidence()) return;
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            android.widget.Toast.makeText(this, R.string.discovery_copy_failed, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            clipboard.setPrimaryClip(ClipData.newPlainText("RavenBridge RB02", report.text()));
            android.widget.Toast.makeText(this, R.string.discovery_copied, android.widget.Toast.LENGTH_SHORT).show();
        } catch (SecurityException e) {
            android.widget.Toast.makeText(this, R.string.discovery_copy_failed, android.widget.Toast.LENGTH_SHORT).show();
        }
    }
    @SuppressWarnings("deprecation") // Legacy Android package flags are required below API 33.
    private FoundationStatus readStatus() {
        try {
            PackageInfo info;
            if (Build.VERSION.SDK_INT >= 33) {
                info = getPackageManager().getPackageInfo(FoundationStatus.TARGET, PackageManager.PackageInfoFlags.of(0));
            } else {
                info = getPackageManager().getPackageInfo(FoundationStatus.TARGET, 0);
            }
            return FoundationStatus.installed(info.versionName);
        } catch (PackageManager.NameNotFoundException e) {
            return FoundationStatus.notVisible();
        } catch (SecurityException e) {
            return FoundationStatus.unavailable();
        }
    }
    private void updateStatus() {
        FoundationStatus value = readStatus();
        switch (value.presence()) {
            case INSTALLED:
                status.setText(getString(R.string.installed, value.version().isEmpty() ? getString(R.string.unknown_version) : value.version()));
                break;
            case NOT_VISIBLE: status.setText(R.string.not_found); break;
            case UNAVAILABLE: status.setText(R.string.unavailable); break;
        }
    }
}
