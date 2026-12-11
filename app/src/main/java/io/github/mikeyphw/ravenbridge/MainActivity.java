package io.github.mikeyphw.ravenbridge;

import android.app.Activity;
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

public final class MainActivity extends Activity {
    private TextView status;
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
        updateStatus();
    }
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
