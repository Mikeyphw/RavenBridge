package io.github.mikeyphw.ravenbridge;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Future;

public final class MainActivity extends AppCompatActivity {
    private TextView status;
    private TextView discoveryStatus;
    private TextView trustStatus;
    private TextView diagnosticStatus;
    private Button appearanceButton;
    private AlertDialog appearanceDialog;
    private ConfigurationStatus.Appearance appearance;
    private static final String APPEARANCE_PREFS = "rb10_appearance";
    private static final String APPEARANCE_KEY = "mode";
    private AlertDialog trustDialog;
    private AlertDialog chatDialog;
    private boolean chatReviewing;
    private long reviewGeneration;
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
        appearance = readAppearance();
        getDelegate().setLocalNightMode(nightMode(appearance));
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
        LinearLayout appearanceSection = section(body, R.string.appearance_heading);
        appearanceButton = action(appearanceSection, appearanceLabel(appearance));
        appearanceButton.setOnClickListener(view -> chooseAppearance());

        LinearLayout instagram = section(body, R.string.instagram_heading);
        status = addText(instagram, "", 16, false);
        action(instagram, R.string.refresh).setOnClickListener(view -> refreshConfiguration());
        addText(instagram, getString(R.string.module_heading), 20, true);
        addText(instagram, getString(R.string.module_status), 16, false);

        LinearLayout trust = section(body, R.string.ipc_heading);
        addText(trust, getString(R.string.ipc_explanation), 16, false);
        trustStatus = addText(trust, "", 14, false);
        trustStatus.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Button approve = action(trust, R.string.ipc_approve);
        approve.setFilterTouchesWhenObscured(true);
        approve.setOnClickListener(view -> approveClient());
        Button revoke = action(trust, R.string.ipc_revoke);
        revoke.setFilterTouchesWhenObscured(true);
        revoke.setOnClickListener(view -> {
            if (!canConfigure()) return;
            boolean saved = BridgeTrust.revoke(this);
            refreshConfiguration();
            if (!saved) trustStatus.setText(R.string.ipc_save_failed);
        });

        LinearLayout navigation = section(body, R.string.navigation_heading);
        Button chatReview = action(navigation, R.string.chat_review);
        chatReview.setFilterTouchesWhenObscured(true);
        chatReview.setOnClickListener(view -> reviewChat());
        addText(navigation, getString(R.string.chat_explanation), 14, false);
        Button returnClient = action(navigation, R.string.return_client);
        returnClient.setFilterTouchesWhenObscured(true);
        returnClient.setOnClickListener(view -> {
            if (!canConfigure()) return;
            boolean requested = ReturnNavigation.request(this);
            android.widget.Toast.makeText(this, requested ? R.string.return_requested : R.string.return_unavailable,
                    android.widget.Toast.LENGTH_LONG).show();
        });
        addText(navigation, getString(R.string.return_explanation), 14, false);

        LinearLayout diagnostics = section(body, R.string.diagnostics_heading);
        addText(diagnostics, getString(R.string.diagnostics_explanation), 14, false);
        diagnosticStatus = addText(diagnostics, "", 14, false);
        diagnosticStatus.setTextIsSelectable(true);
        diagnosticStatus.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        action(diagnostics, R.string.diagnostics_refresh).setOnClickListener(view -> refreshConfiguration());
        action(diagnostics, R.string.diagnostics_copy).setOnClickListener(view -> {
            if (!canConfigure()) return;
            refreshConfiguration();
            copyText("RavenBridge diagnostics", diagnosticStatus.getText().toString(),
                    R.string.diagnostics_copied, R.string.diagnostics_copy_failed);
        });

        LinearLayout discovery = section(body, R.string.discovery_heading);
        addText(discovery, getString(R.string.discovery_explanation), 16, false);
        scanButton = action(discovery, R.string.discovery_scan);
        scanButton.setOnClickListener(view -> {
            if (scanTask != null) clearDiscovery();
            else startDiscovery();
        });
        discoveryStatus = addText(discovery, getString(R.string.discovery_idle), 14, false);
        discoveryStatus.setTextIsSelectable(true);
        discoveryStatus.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        copyButton = action(discovery, R.string.discovery_copy);
        copyButton.setEnabled(false);
        copyButton.setOnClickListener(view -> copyDiscovery());

        LinearLayout privacy = section(body, R.string.privacy_heading);
        addText(privacy, getString(R.string.privacy_status), 16, false);
        setContentView(scroll);
    }
    private TextView addText(LinearLayout parent, String text, int sp, boolean heading) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(getColor(R.color.rb_on_surface));
        if (heading) {
            view.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
            if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(heading ? 20 : 8);
        parent.addView(view, params);
        return view;
    }
    private LinearLayout section(LinearLayout body, int heading) {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(getColor(R.color.rb_surface));
        card.setCardElevation(0);
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(getColor(R.color.rb_outline));
        card.setRadius(dp(20));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(16);
        body.addView(card, params);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(0), dp(16), dp(16));
        card.addView(content);
        addText(content, getString(heading), 20, true);
        return content;
    }
    private Button action(LinearLayout section, int label) {
        MaterialButton button = new MaterialButton(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        section.addView(button, params);
        return button;
    }
    private ConfigurationStatus.Appearance readAppearance() {
        try {
            return ConfigurationStatus.Appearance.parse(getSharedPreferences(APPEARANCE_PREFS, MODE_PRIVATE)
                    .getString(APPEARANCE_KEY, null));
        } catch (RuntimeException e) { return ConfigurationStatus.Appearance.SYSTEM; }
    }
    private static int nightMode(ConfigurationStatus.Appearance value) {
        switch (value) {
            case LIGHT: return AppCompatDelegate.MODE_NIGHT_NO;
            case DARK: return AppCompatDelegate.MODE_NIGHT_YES;
            default: return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
    }
    private static int appearanceLabel(ConfigurationStatus.Appearance value) {
        switch (value) {
            case LIGHT: return R.string.appearance_light;
            case DARK: return R.string.appearance_dark;
            default: return R.string.appearance_system;
        }
    }
    private boolean canConfigure() {
        return resumed && !chatReviewing && chatDialog == null && trustDialog == null && appearanceDialog == null;
    }
    private void chooseAppearance() {
        if (!canConfigure() || scanTask != null) return;
        ConfigurationStatus.Appearance[] options = ConfigurationStatus.Appearance.values();
        CharSequence[] labels = new CharSequence[options.length];
        for (int i = 0; i < options.length; i++) labels[i] = getString(appearanceLabel(options[i]));
        appearanceDialog = new MaterialAlertDialogBuilder(this).setTitle(R.string.appearance_change)
                .setSingleChoiceItems(labels, appearance.ordinal(), (dialog, which) -> {
                    if (!resumed || appearanceDialog != dialog || which < 0 || which >= options.length) return;
                    ConfigurationStatus.Appearance next = options[which];
                    dialog.dismiss();
                    if (next == appearance) return;
                    boolean saved;
                    try {
                        saved = getSharedPreferences(APPEARANCE_PREFS, MODE_PRIVATE).edit()
                                .putString(APPEARANCE_KEY, next.name()).commit();
                    } catch (RuntimeException e) { saved = false; }
                    if (!saved) {
                        android.widget.Toast.makeText(this, R.string.appearance_save_failed, android.widget.Toast.LENGTH_LONG).show();
                        return;
                    }
                    appearance = next;
                    appearanceButton.setText(appearanceLabel(next));
                    refreshConfiguration();
                    getDelegate().setLocalNightMode(nightMode(next));
                }).setNegativeButton(android.R.string.cancel, null).create();
        appearanceDialog.setOnDismissListener(dialog -> appearanceDialog = null);
        appearanceDialog.show();
    }
    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        refreshConfiguration();
    }
    @Override protected void onPause() {
        resumed = false;
        reviewGeneration++;
        if (chatDialog != null) chatDialog.dismiss();
        chatDialog = null;
        if (trustDialog != null) trustDialog.dismiss();
        trustDialog = null;
        if (appearanceDialog != null) appearanceDialog.dismiss();
        appearanceDialog = null;
        clearDiscovery();
        super.onPause();
    }
    @Override protected void onDestroy() {
        clearDiscovery();
        scanWorker.shutdownNow();
        super.onDestroy();
    }
    private void reviewChat() {
        if (!canConfigure() || scanTask != null) return;
        ChatQueue.Pending pending = ChatQueue.peek();
        if (pending == null || !BridgeTrust.authorized(this, BridgeProtocol.CLIENT, pending.uid)) {
            ChatQueue.invalidateIfPending(pending);
            android.widget.Toast.makeText(this, R.string.chat_no_request, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        chatReviewing = true;
        final long generation = ++reviewGeneration;
        scanWorker.submit(() -> {
            boolean reviewed = ChatTransport.targetReviewed(getApplicationContext());
            runOnUiThread(() -> {
                chatReviewing = false;
                if (!resumed || generation != reviewGeneration || ChatQueue.peek() != pending) return;
                if (!reviewed) {
                    ChatQueue.reject(pending);
                    android.widget.Toast.makeText(this, R.string.chat_unsupported, android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                chatDialog = new MaterialAlertDialogBuilder(this).setTitle(R.string.chat_review)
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
                            if (!resumed || generation != reviewGeneration || chatDialog != dialog
                                    || chatReviewing || !ChatQueue.beginDispatch(pending)) return;
                            chatReviewing = true;
                            try {
                                scanWorker.submit(() -> {
                                    boolean sent = ChatTransport.dispatch(getApplicationContext(), pending);
                                    runOnUiThread(() -> {
                                        chatReviewing = false;
                                        if (!isDestroyed()) android.widget.Toast.makeText(this, sent ? R.string.chat_submitted : R.string.chat_unsupported, android.widget.Toast.LENGTH_LONG).show();
                                    });
                                });
                            } catch (java.util.concurrent.RejectedExecutionException e) {
                                ChatQueue.finishDispatch(pending, false);
                                chatReviewing = false;
                            }
                        }).create();
                chatDialog.setOnDismissListener(dialog -> chatDialog = null);
                chatDialog.show();
                chatDialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
            });
        });
    }
    private ConfigurationStatus.Trust updateTrust() {
        BridgeTrust.Identity current = BridgeTrust.installed(this);
        boolean valid = current != null && current.valid();
        boolean approved = valid && BridgeTrust.authorized(this, BridgeProtocol.CLIENT, current.uid);
        ConfigurationStatus.Trust trust = ConfigurationStatus.trust(valid, approved, BridgeTrust.hasEnrollment(this));
        switch (trust) {
            case ABSENT_OR_UNSUPPORTED: trustStatus.setText(R.string.ipc_client_missing); break;
            case APPROVED: trustStatus.setText(R.string.ipc_trusted); break;
            case IDENTITY_CHANGED: trustStatus.setText(R.string.ipc_changed); break;
            default: trustStatus.setText(R.string.ipc_not_trusted); break;
        }
        return trust;
    }
    private void refreshConfiguration() {
        FoundationStatus value = readStatus();
        updateStatus(value);
        ConfigurationStatus.Trust trust = updateTrust();
        diagnosticStatus.setText(ConfigurationStatus.summary(value.presence(), trust, Build.VERSION.SDK_INT, appearance));
    }
    private void approveClient() {
        if (!canConfigure() || scanTask != null) return;
        BridgeTrust.Identity current = BridgeTrust.installed(this);
        if (current == null || !current.valid()) {
            trustStatus.setText(R.string.ipc_client_missing);
            return;
        }
        trustDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.ipc_confirm_title)
                .setMessage(getString(R.string.ipc_confirm_message, BridgeProtocol.CLIENT,
                        String.join("\n", current.pins)))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.ipc_confirm, (dialog, which) -> {
                    if (resumed && trustDialog == dialog) {
                        boolean saved = BridgeTrust.approve(this, current);
                        refreshConfiguration();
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
        if (!canConfigure() || scanTask != null) return;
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
        copyText("RavenBridge RB02", report.text(), R.string.discovery_copied, R.string.discovery_copy_failed);
    }
    private void copyText(String label, String text, int success, int failure) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            android.widget.Toast.makeText(this, failure, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text));
            android.widget.Toast.makeText(this, success, android.widget.Toast.LENGTH_SHORT).show();
        } catch (SecurityException e) {
            android.widget.Toast.makeText(this, failure, android.widget.Toast.LENGTH_SHORT).show();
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
    private void updateStatus(FoundationStatus value) {
        switch (value.presence()) {
            case INSTALLED:
                status.setText(getString(R.string.installed, value.version().isEmpty() ? getString(R.string.unknown_version) : value.version()));
                break;
            case NOT_VISIBLE: status.setText(R.string.not_found); break;
            case UNAVAILABLE: status.setText(R.string.unavailable); break;
        }
    }
}
