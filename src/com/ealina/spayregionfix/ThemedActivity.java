package com.ealina.spayregionfix;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Shared HeroUI-inspired theme surface: dark palette, rounded cards, accent
 * section headers. All module activities extend this so the look stays
 * consistent across the primary page and the secondary pages.
 */
abstract class ThemedActivity extends Activity {
    protected static final int COLOR_BG = Color.parseColor("#0A0A0C");
    protected static final int COLOR_CARD = Color.parseColor("#141417");
    protected static final int COLOR_CARD_STROKE = Color.parseColor("#232329");
    protected static final int COLOR_INNER = Color.parseColor("#1C1C21");
    protected static final int COLOR_INPUT = Color.parseColor("#1C1C21");
    protected static final int COLOR_TEXT = Color.parseColor("#F4F4F5");
    protected static final int COLOR_MUTED = Color.parseColor("#9D9DA7");
    protected static final int COLOR_ACCENT = Color.parseColor("#A78BFA");
    protected static final int COLOR_HERO_START = Color.parseColor("#4F46E5");
    protected static final int COLOR_HERO_MID = Color.parseColor("#7C3AED");
    protected static final int COLOR_HERO_END = Color.parseColor("#C026D3");
    protected static final int COLOR_OK = Color.parseColor("#34D399");
    protected static final int COLOR_BAD = Color.parseColor("#F87171");

    protected SharedPreferences preferences;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences(ModuleSettings.PREFERENCES_NAME, MODE_PRIVATE);
        seedRecommendedDefaults();
    }

    /** Applies the proven-good configuration exactly once. */
    protected void seedRecommendedDefaults() {
        if (preferences.getBoolean(ModuleSettings.SEEDED_FLAG, false)) {
            return;
        }
        applyRecommendedDefaults();
    }

    protected void applyRecommendedDefaults() {
        SharedPreferences.Editor editor = preferences.edit();
        for (String key : ModuleSettings.DEFAULT_TRUE_KEYS) {
            editor.putBoolean(key, true);
        }
        if (preferences.getString(ModuleSettings.KEY_BUILD_MODEL, "").length() == 0) {
            editor.putString(ModuleSettings.KEY_BUILD_MODEL, "SM-S9110");
        }
        editor.putBoolean(ModuleSettings.KEY_FAKE_SKMS_IDENTITY, false);
        editor.putBoolean(ModuleSettings.KEY_FAKE_ESE_OPEN, false);
        editor.putBoolean(ModuleSettings.KEY_PROBE_HTTP, false);
        editor.putBoolean(ModuleSettings.KEY_PROBE_ESE, false);
        editor.putBoolean(ModuleSettings.KEY_PROBE_DOORKEY, false);
        editor.putBoolean(ModuleSettings.KEY_VERBOSE_RTSM, false);
        editor.putBoolean(ModuleSettings.KEY_DELETE_SSD, false);
        editor.putBoolean(ModuleSettings.KEY_FAKE_SE_AGENT, false);
        editor.putBoolean(ModuleSettings.SEEDED_FLAG, true);
        editor.apply();
    }

    // ------------------------------------------------------------- building

    protected LinearLayout buildPage() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(COLOR_BG);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(40));
        scroll.addView(content, matchWidthWrapHeight());
        final int basePadding = dp(16);
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public android.view.WindowInsets onApplyWindowInsets(
                    View view, android.view.WindowInsets windowInsets) {
                android.graphics.Insets bars =
                        windowInsets.getInsets(android.view.WindowInsets.Type.systemBars());
                content.setPadding(basePadding, basePadding + bars.top,
                        basePadding, basePadding + bars.bottom);
                return windowInsets;
            }
        });
        // Stash the content column so subclasses can append rows.
        scroll.setTag(content);
        setContentView(scroll);
        return content;
    }

    protected LinearLayout buildCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COLOR_CARD);
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(1), COLOR_CARD_STROKE);
        card.setBackground(bg);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        return card;
    }

    protected View buildCardTitle(String title, String subtitle) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(COLOR_TEXT);
        titleView.setTextSize(19);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        block.addView(titleView, matchWidthWrapHeight());
        if (subtitle != null && subtitle.length() > 0) {
            TextView subtitleView = new TextView(this);
            subtitleView.setText(subtitle);
            subtitleView.setTextColor(COLOR_MUTED);
            subtitleView.setTextSize(12);
            subtitleView.setPadding(0, dp(3), 0, dp(10));
            block.addView(subtitleView, matchWidthWrapHeight());
        } else {
            block.setPadding(0, 0, 0, dp(6));
        }
        return block;
    }

    protected View buildSectionHeader(String title) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(2), 0, dp(10));
        View bar = new View(this);
        bar.setBackgroundColor(COLOR_ACCENT);
        header.addView(bar, new LinearLayout.LayoutParams(dp(3), dp(16)));
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(COLOR_TEXT);
        titleView.setTextSize(16);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setPadding(dp(10), 0, 0, 0);
        header.addView(titleView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return header;
    }

    protected void addSectionHeading(LinearLayout content, String text) {
        TextView heading = new TextView(this);
        heading.setText(text);
        heading.setTextColor(COLOR_ACCENT);
        heading.setTextSize(13);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(dp(4), dp(16), 0, dp(6));
        content.addView(heading, matchWidthWrapHeight());
    }

    protected void addSwitch(LinearLayout content, String label, String description,
            final String key, boolean defaultOn) {
        Switch toggle = new Switch(this);
        toggle.setText(label);
        toggle.setTextSize(16);
        toggle.setTextColor(COLOR_TEXT);
        toggle.setChecked(preferences.getBoolean(key, defaultOn));
        toggle.setPadding(dp(6), dp(12), 0, dp(4));
        content.addView(toggle, matchWidthWrapHeight());

        TextView detail = new TextView(this);
        detail.setText(description);
        detail.setTextColor(COLOR_MUTED);
        detail.setTextSize(13);
        detail.setPadding(dp(10), 0, dp(6), dp(10));
        content.addView(detail, matchWidthWrapHeight());

        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                preferences.edit().putBoolean(key, isChecked).apply();
            }
        });
    }

    protected void addTextField(LinearLayout content, String label, String description,
            final String key) {
        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextColor(COLOR_TEXT);
        caption.setTextSize(14);
        caption.setPadding(dp(6), dp(12), 0, dp(4));
        content.addView(caption, matchWidthWrapHeight());

        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("empty = unchanged");
        input.setHintTextColor(COLOR_MUTED);
        input.setTextColor(COLOR_TEXT);
        input.setText(preferences.getString(key, ""));
        input.setSelection(input.getText().length());
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(COLOR_INPUT);
        inputBg.setCornerRadius(dp(12));
        inputBg.setStroke(dp(1), COLOR_CARD_STROKE);
        input.setBackground(inputBg);
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
        content.addView(input, matchWidthWrapHeight());

        TextView detail = new TextView(this);
        detail.setText(description);
        detail.setTextColor(COLOR_MUTED);
        detail.setTextSize(12);
        detail.setPadding(dp(8), 0, dp(4), dp(8));
        content.addView(detail, matchWidthWrapHeight());

        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                preferences.edit()
                        .putString(key, s == null ? "" : s.toString().trim())
                        .apply();
            }
        });
    }

    protected View buildPillButton(String text, View.OnClickListener listener) {
        TextView button = new TextView(this);
        button.setText(text);
        button.setTextColor(COLOR_TEXT);
        button.setTextSize(15);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COLOR_INNER);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), COLOR_CARD_STROKE);
        button.setBackground(bg);
        button.setPadding(0, dp(14), 0, dp(14));
        button.setOnClickListener(listener);
        return button;
    }

    protected View verticalGap(int heightDp) {
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)));
        return gap;
    }

    protected LinearLayout.LayoutParams matchWidthWrapHeight() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    protected int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
