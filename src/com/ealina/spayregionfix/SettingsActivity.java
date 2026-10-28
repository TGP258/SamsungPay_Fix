package com.ealina.spayregionfix;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

public final class SettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Spay CN Region Fix");

        int pagePadding = dp(24);
        int sectionGap = dp(20);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pagePadding, pagePadding, pagePadding, pagePadding);

        TextView title = new TextView(this);
        title.setText("Spay CN Region Fix");
        title.setTextSize(20);
        title.setPadding(0, 0, 0, sectionGap);
        content.addView(title, matchWidthWrapHeight());

        TextView heading = new TextView(this);
        heading.setText("Experimental transit overrides");
        heading.setTextSize(22);
        content.addView(heading, matchWidthWrapHeight());

        TextView summary = new TextView(this);
        summary.setText("Changes are read by Samsung Wallet at runtime. "
                + "Restart Wallet after changing a switch.");
        summary.setTextSize(16);
        summary.setPadding(0, dp(8), 0, sectionGap);
        content.addView(summary, matchWidthWrapHeight());

        final SharedPreferences preferences = getSharedPreferences(
                ModuleSettings.PREFERENCES_NAME, MODE_PRIVATE);
        final Switch transitSwitch = new Switch(this);
        transitSwitch.setText("Fake isTransitSupportedCHN()");
        transitSwitch.setTextSize(17);
        transitSwitch.setChecked(preferences.getBoolean(
                ModuleSettings.KEY_FAKE_TRANSIT_SUPPORTED, false));
        transitSwitch.setPadding(0, sectionGap, 0, dp(4));
        content.addView(transitSwitch, matchWidthWrapHeight());

        TextView transitDescription = new TextView(this);
        transitDescription.setText(
                "Bypasses TransitUtils.L(), the global China transit support gate.");
        transitDescription.setTextSize(14);
        transitDescription.setPadding(0, 0, 0, sectionGap);
        content.addView(transitDescription, matchWidthWrapHeight());

        final Switch transferSwitch = new Switch(this);
        transferSwitch.setText("Fake transfer eligibility (K masks)");
        transferSwitch.setTextSize(17);
        transferSwitch.setChecked(preferences.getBoolean(
                ModuleSettings.KEY_FAKE_TRANSFER_ELIGIBILITY, false));
        transferSwitch.setPadding(0, sectionGap, 0, dp(4));
        content.addView(transferSwitch, matchWidthWrapHeight());

        TextView transferDescription = new TextView(this);
        transferDescription.setText("Bypasses only TransitUtils.K(4, ...) and "
                + "K(0x40, ...), used by the old-card migration list.");
        transferDescription.setTextSize(14);
        transferDescription.setPadding(0, 0, 0, sectionGap);
        content.addView(transferDescription, matchWidthWrapHeight());

        TextView warning = new TextView(this);
        warning.setText("These switches do not create a TSM, eSE, server entitlement, "
                + "or transport card. Real activation and migration can still fail.");
        warning.setTextSize(14);
        warning.setPadding(0, dp(4), 0, sectionGap);
        content.addView(warning, matchWidthWrapHeight());

        TextView scope = new TextView(this);
        scope.setText("Target: com.samsung.android.spay\n"
                + "TransitUtils.L(): boolean\n"
                + "TransitUtils.K(int, String): boolean\n"
                + "Default: both disabled");
        scope.setTextSize(14);
        content.addView(scope, matchWidthWrapHeight());

        transitSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                preferences.edit()
                        .putBoolean(ModuleSettings.KEY_FAKE_TRANSIT_SUPPORTED, isChecked)
                        .apply();
            }
        });

        transferSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                preferences.edit()
                        .putBoolean(ModuleSettings.KEY_FAKE_TRANSFER_ELIGIBILITY, isChecked)
                        .apply();
            }
        });

        ScrollView scrollView = new ScrollView(this);
        scrollView.addView(content, matchWidthWrapHeight());
        final int basePagePadding = pagePadding;
        scrollView.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets windowInsets) {
                Insets bars = windowInsets.getInsets(WindowInsets.Type.systemBars());
                content.setPadding(
                        basePagePadding,
                        basePagePadding + bars.top,
                        basePagePadding,
                        basePagePadding + bars.bottom);
                return windowInsets;
            }
        });
        setContentView(scrollView);
    }

    private LinearLayout.LayoutParams matchWidthWrapHeight() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
