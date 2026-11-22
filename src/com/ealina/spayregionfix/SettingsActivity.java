package com.ealina.spayregionfix;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.CompoundButton;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Primary page: hero status, model spoof selection, quick settings and the
 * entries into the secondary pages (compatibility report, developer settings).
 */
public final class SettingsActivity extends ThemedActivity {
    private static final String[][] MODEL_PRESETS = {
            {"SM-S9110", "Galaxy S23"},
            {"SM-S9160", "Galaxy S23+"},
            {"SM-S9180", "Galaxy S23 Ultra"},
            {"SM-S9210", "Galaxy S24"},
            {"SM-S9260", "Galaxy S24+"},
            {"SM-S9280", "Galaxy S24 Ultra"},
            {"SM-S9310", "Galaxy S25"},
            {"SM-S9380", "Galaxy S25 Ultra"},
            {"custom", "自定义型号…"},
    };

    private EditText customModelInput;
    private TextView productCodePreview;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("SamsungPayFix");

        LinearLayout content = buildPage();
        content.addView(buildHero(), matchWidthWrapHeight());
        content.addView(verticalGap(18));

        content.addView(buildModelCard(), matchWidthWrapHeight());
        content.addView(verticalGap(14));

        content.addView(buildQuickCard(), matchWidthWrapHeight());
        content.addView(verticalGap(14));

        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        View report = buildPillButton("📋 兼容性报告", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, ReportActivity.class));
            }
        });
        report.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        navRow.addView(report);
        View dev = buildPillButton("🛠 开发者设置", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, DeveloperActivity.class));
            }
        });
        LinearLayout.LayoutParams devParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        devParams.leftMargin = dp(12);
        dev.setLayoutParams(devParams);
        navRow.addView(dev);
        content.addView(navRow, matchWidthWrapHeight());
        content.addView(verticalGap(14));

        LinearLayout footer = buildCard();
        TextView footerText = new TextView(this);
        footerText.setTextColor(COLOR_MUTED);
        footerText.setTextSize(12);
        footerText.setText("改任意设置后请强制停止并重新打开三星钱包。\n\n"
                + "这些开关不会凭空创建 TSM / eSE / 服务端资格。");
        footer.addView(footerText, matchWidthWrapHeight());
        content.addView(footer, matchWidthWrapHeight());
    }

    private View buildHero() {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{COLOR_HERO_START, COLOR_HERO_MID, COLOR_HERO_END});
        bg.setCornerRadius(dp(28));
        hero.setBackground(bg);
        hero.setPadding(dp(22), dp(26), dp(22), dp(24));

        TextView title = new TextView(this);
        title.setText("SamsungPayFix");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        hero.addView(title, matchWidthWrapHeight());

        TextView subtitle = new TextView(this);
        subtitle.setText("三星钱包国行化");
        subtitle.setTextColor(0xD9FFFFFF);
        subtitle.setTextSize(14);
        subtitle.setPadding(0, dp(4), 0, dp(14));
        hero.addView(subtitle, matchWidthWrapHeight());

        String model = preferences.getString(ModuleSettings.KEY_BUILD_MODEL, "");
        if (model.length() == 0) {
            model = "SM-S9110";
        }
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.addView(buildChip("当前伪装 " + model));
        chips.addView(buildChip("EG/EGY → CN"));
        hero.addView(chips, matchWidthWrapHeight());
        return hero;
    }

    private View buildChip(String text) {
        TextView chip = new TextView(this);
        chip.setText(text);
        chip.setTextColor(0xFFFFFFFF);
        chip.setTextSize(12);
        chip.setPadding(dp(12), dp(5), dp(12), dp(5));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x2EFFFFFF);
        bg.setCornerRadius(dp(999));
        chip.setBackground(bg);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.rightMargin = dp(8);
        chip.setLayoutParams(params);
        return chip;
    }

    private View buildModelCard() {
        LinearLayout card = buildCard();
        card.addView(buildSectionHeader("设备型号伪装"));

        String[] labels = new String[MODEL_PRESETS.length];
        String current = preferences.getString(ModuleSettings.KEY_BUILD_MODEL, "");
        int selectedIndex = MODEL_PRESETS.length - 1;
        for (int i = 0; i < MODEL_PRESETS.length; i++) {
            String model = MODEL_PRESETS[i][0];
            labels[i] = model.equals("custom")
                    ? MODEL_PRESETS[i][1]
                    : MODEL_PRESETS[i][1] + "  ·  " + model;
            if (model.equals(current)) {
                selectedIndex = i;
            }
        }

        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, labels) {
            private TextView themed(View view, boolean dropdown) {
                TextView text = (TextView) view;
                text.setTextColor(COLOR_TEXT);
                text.setTextSize(dropdown ? 15 : 16);
                if (dropdown) {
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(darkTheme ? COLOR_CARD : COLOR_CARD);
                    bg.setCornerRadius(dp(10));
                    text.setBackground(bg);
                    text.setPadding(dp(14), dp(10), dp(14), dp(10));
                }
                return text;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                return themed(super.getView(position, convertView, parent), false);
            }

            @Override
            public View getDropDownView(int position, View convertView,
                    ViewGroup parent) {
                return themed(super.getDropDownView(position, convertView, parent),
                        true);
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selectedIndex, false);
        GradientDrawable popupBg = new GradientDrawable();
        popupBg.setColor(COLOR_CARD);
        popupBg.setCornerRadius(dp(14));
        popupBg.setStroke(dp(1), COLOR_CARD_STROKE);
        spinner.setPopupBackgroundDrawable(popupBg);
        card.addView(spinner, matchWidthWrapHeight());

        customModelInput = new EditText(this);
        customModelInput.setSingleLine(true);
        customModelInput.setHint("例如 SM-S9110");
        customModelInput.setText(current);
        customModelInput.setTextColor(COLOR_TEXT);
        customModelInput.setHintTextColor(COLOR_MUTED);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(COLOR_INPUT);
        inputBg.setCornerRadius(dp(14));
        inputBg.setStroke(dp(1), COLOR_CARD_STROKE);
        customModelInput.setBackground(inputBg);
        customModelInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams inputParams = matchWidthWrapHeight();
        inputParams.topMargin = dp(10);
        card.addView(customModelInput, inputParams);
        applyCustomVisibility(selectedIndex);

        productCodePreview = new TextView(this);
        productCodePreview.setTextColor(COLOR_MUTED);
        productCodePreview.setTextSize(13);
        productCodePreview.setPadding(dp(6), dp(8), dp(6), 0);
        card.addView(productCodePreview, matchWidthWrapHeight());
        refreshProductPreview();

        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view,
                    int position, long id) {
                applyCustomVisibility(position);
                if (position < MODEL_PRESETS.length - 1) {
                    String model = MODEL_PRESETS[position][0];
                    customModelInput.setText(model);
                    preferences.edit()
                            .putString(ModuleSettings.KEY_BUILD_MODEL, model)
                            .apply();
                }
                refreshProductPreview();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        customModelInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                preferences.edit()
                        .putString(ModuleSettings.KEY_BUILD_MODEL,
                                s == null ? "" : s.toString().trim())
                        .apply();
                refreshProductPreview();
            }
        });

        TextView note = new TextView(this);
        note.setText("覆盖系统属性、ril.product_code、Build.MODEL（含 SKMS 进程）"
                + "与 RTSM 请求头四条身份通道。");
        note.setTextColor(COLOR_MUTED);
        note.setTextSize(12);
        note.setPadding(dp(6), dp(10), dp(6), 0);
        card.addView(note, matchWidthWrapHeight());
        return card;
    }

    private void applyCustomVisibility(int selectedIndex) {
        boolean custom = selectedIndex == MODEL_PRESETS.length - 1;
        customModelInput.setVisibility(custom ? View.VISIBLE : View.GONE);
    }

    private void refreshProductPreview() {
        String model = customModelInput.getText().toString().trim();
        if (model.length() == 0) {
            model = "SM-S9110";
        }
        String override = preferences.getString(ModuleSettings.KEY_PRODUCT_CODE, "");
        String productCode = override.length() > 0 ? override : model + "ZKDCHC";
        productCodePreview.setText("产品码 "
                + (override.length() > 0 ? productCode + "（开发者覆盖）" : productCode));
    }

    private View buildQuickCard() {
        LinearLayout card = buildCard();
        card.addView(buildSectionHeader("快速设置"));
        TextView hint = new TextView(this);
        hint.setText("已证实可正常发卡的组合，默认开启");
        hint.setTextColor(COLOR_MUTED);
        hint.setTextSize(12);
        hint.setPadding(dp(13), 0, 0, dp(8));
        card.addView(hint, matchWidthWrapHeight());

        LinearLayout list = buildInnerList();
        addSwitchRow(list, "恢复中国交通卡入口",
                "重建交通卡菜单、深链与页面入口",
                ModuleSettings.KEY_FAKE_TRANSIT_SUPPORTED, true);
        addSwitchRow(list, "伪装设备型号（国行）",
                "四条身份通道全部一致",
                ModuleSettings.KEY_FAKE_RTSM_MODEL, true);
        addSwitchRow(list, "旧卡迁移资格放行",
                "绕过迁移列表的资格标志位",
                ModuleSettings.KEY_FAKE_TRANSFER_ELIGIBILITY, true);
        addSwitchRow(list, "启用智能门卡",
                "重建门卡入口与添加流程",
                ModuleSettings.KEY_FAKE_DOORKEY, true);
        addSwitchRow(list, "穿越 eSE 会话检查",
                "90202009 改写为成功，流程穿过 SKMS 层",
                ModuleSettings.KEY_FAKE_ESE, true);
        addSwitchRow(list, "清除不可下载卡片",
                "开启后重试一次失败的卡：下载失败时自动执行 deleteAMSD，"
                        + "清掉 eSE 与 TSM 服务端的残留记录。清理完成后建议关闭。"
                        + "钱包条目可能仍需服务端同步后才消失。",
                ModuleSettings.KEY_PURGE_FAILED_CARDS, false);
        card.addView(list, matchWidthWrapHeight());

        LinearLayout.LayoutParams resetParams = matchWidthWrapHeight();
        resetParams.topMargin = dp(12);
        View reset = buildPillButton("↺ 恢复推荐配置", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                applyRecommendedDefaults();
                recreate();
            }
        });
        reset.setLayoutParams(resetParams);
        card.addView(reset);
        return card;
    }

    private LinearLayout buildInnerList() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COLOR_INNER);
        bg.setCornerRadius(dp(16));
        list.setBackground(bg);
        list.setPadding(dp(4), dp(2), dp(4), dp(2));
        return list;
    }

    private void addSwitchRow(LinearLayout list, String label, String description,
            final String key, boolean defaultOn) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        list.addView(row, matchWidthWrapHeight());

        Switch toggle = new Switch(this);
        toggle.setText(label);
        toggle.setTextSize(15);
        toggle.setTextColor(COLOR_TEXT);
        toggle.setChecked(preferences.getBoolean(key, defaultOn));
        row.addView(toggle, matchWidthWrapHeight());

        TextView detail = new TextView(this);
        detail.setText(description);
        detail.setTextColor(COLOR_MUTED);
        detail.setTextSize(12);
        detail.setPadding(dp(12), 0, 0, 0);
        row.addView(detail, matchWidthWrapHeight());

        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                preferences.edit().putBoolean(key, isChecked).apply();
            }
        });
    }
}
