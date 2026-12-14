package io.github.mikeyphw.ravenbridge;

import android.app.Activity;
import android.app.AlertDialog;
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
    private TextView trustStatus;
    private AlertDialog trustDialog;
    private AlertDialog chatDialog;
    private boolean chatReviewing;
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
        addText(body, getString(R.string.ipc_heading), 20, true);
        addText(body, getString(R.string.ipc_explanation), 16, false);
        trustStatus = addText(body, "", 13, false);
        Button approve = new Button(this);
        approve.setText(R.string.ipc_approve);
        approve.setFilterTouchesWhenObscured(true);
        approve.setOnClickListener(view -> approveClient());
        body.addView(approve);
        Button revoke = new Button(this);
        revoke.setText(R.string.ipc_revoke);
        revoke.setFilterTouchesWhenObscured(true);
        revoke.setOnClickListener(view -> {
            ChatQueue.clear();
            boolean saved = BridgeTrust.revoke(this);
            updateTrust();
            if (!saved) trustStatus.setText(R.string.ipc_save_failed);
        });
        body.addView(revoke);
        Button chatReview = new Button(this);
        chatReview.setText(R.string.chat_review);
        chatReview.setFilterTouchesWhenObscured(true);
        chatReview.setOnClickListener(view -> reviewChat());
        body.addView(chatReview);
        addText(body, getString(R.string.chat_explanation), 14, false);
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
        updateTrust();
    }
    @Override protected void onPause() {
        resumed = false;
        if (chatDialog != null) chatDialog.dismiss();
        chatDialog = null;
        if (trustDialog != null) trustDialog.dismiss();
        trustDialog = null;
        clearDiscovery();
        super.onPause();
    }
    @Override protected void onDestroy() {
        clearDiscovery();
        scanWorker.shutdownNow();
        super.onDestroy();
    }
    private void reviewChat() {
        if (!resumed || chatDialog != null || chatReviewing || scanTask != null) return;
        ChatQueue.Pending pending = ChatQueue.peek();
        if (pending == null || !BridgeTrust.authorized(this, BridgeProtocol.CLIENT, pending.uid)) {
            ChatQueue.clear();
            android.widget.Toast.makeText(this, R.string.chat_no_request, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        chatReviewing = true;
        scanWorker.submit(() -> {
            boolean reviewed = ChatTransport.targetReviewed(getApplicationContext());
            runOnUiThread(() -> {
                chatReviewing = false;
                if (!resumed || ChatQueue.peek() != pending) return;
                if (!reviewed) {
                    ChatQueue.take(pending);
                    android.widget.Toast.makeText(this, R.string.chat_unsupported, android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                chatDialog = new AlertDialog.Builder(this).setTitle(R.string.chat_review)
                        .setMessage(pending.request.replayHandoff
                                ? getString(R.string.replay_handoff_confirm, pending.request.account, pending.request.thread, pending.request.message)
                                : pending.request.composerHandoff
                                ? getString(R.string.composer_handoff_confirm, pending.request.account, pending.request.thread)
                                : pending.request.mediaHandoff
                                ? getString(R.string.media_handoff_confirm, pending.request.account, pending.request.thread, pending.request.message)
                                : pending.request.message == null
                                ? getString(R.string.chat_confirm, pending.request.account, pending.request.thread)
                                : getString(R.string.message_confirm, pending.request.account, pending.request.thread, pending.request.message))
                        .setNegativeButton(android.R.string.cancel, (dialog, which) -> ChatQueue.take(pending))
                        .setPositiveButton(R.string.chat_send, (dialog, which) -> {
                            if (!resumed || !ChatQueue.take(pending) || chatReviewing) return;
                            chatReviewing = true;
                            scanWorker.submit(() -> {
                                boolean sent = ChatTransport.send(getApplicationContext(), pending);
                                runOnUiThread(() -> {
                                    chatReviewing = false;
                                    if (!isDestroyed()) android.widget.Toast.makeText(this, sent ? R.string.chat_submitted : R.string.chat_unsupported, android.widget.Toast.LENGTH_LONG).show();
                                });
                            });
                        }).create();
                chatDialog.setOnDismissListener(dialog -> chatDialog = null);
                chatDialog.show();
                chatDialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
            });
        });
    }
    private void updateTrust() {
        BridgeTrust.Identity current = BridgeTrust.installed(this);
        if (current == null || !current.valid()) {
            trustStatus.setText(R.string.ipc_client_missing);
        } else if (BridgeTrust.authorized(this, BridgeProtocol.CLIENT, current.uid)) {
            trustStatus.setText(R.string.ipc_trusted);
        } else {
            trustStatus.setText(BridgeTrust.hasEnrollment(this) ? R.string.ipc_changed : R.string.ipc_not_trusted);
        }
    }
    private void approveClient() {
        if (!resumed || trustDialog != null) return;
        BridgeTrust.Identity current = BridgeTrust.installed(this);
        if (current == null || !current.valid()) {
            trustStatus.setText(R.string.ipc_client_missing);
            return;
        }
        trustDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.ipc_confirm_title)
                .setMessage(getString(R.string.ipc_confirm_message, BridgeProtocol.CLIENT,
                        String.join("\n", current.pins)))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.ipc_confirm, (dialog, which) -> {
                    if (resumed) {
                        boolean saved = BridgeTrust.approve(this, current);
                        updateTrust();
                        if (!saved) trustStatus.setText(R.string.ipc_save_failed);
                    }
                }).create();
        trustDialog.setOnDismissListener(dialog -> trustDialog = null);
        trustDialog.show();
        trustDialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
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
        if (!resumed || scanTask != null || chatReviewing) return;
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
