package com.ealina.spayregionfix;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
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
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Primary configuration page: identity model selection, quick toggles and the
 * entry point to developer settings.
 */
public final class SettingsActivity extends ThemedActivity {
    private static final String REPOSITORY_URL = "https://github.com/TGP258/SamsungPay_Fix";

    private static final String[][] MODEL_PRESETS = {
            {"SM-S9110", "Galaxy S23"},
            {"SM-S9160", "Galaxy S23+"},
            {"SM-S9180", "Galaxy S23 Ultra"},
            {"SM-S9210", "Galaxy S24"},
            {"SM-S9260", "Galaxy S24+"},
            {"SM-S9280", "Galaxy S24 Ultra"},
            {"SM-S9310", "Galaxy S25"},
            {"SM-S9380", "Galaxy S25 Ultra"},
            {"custom", "自定义型号"},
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

        View developer = buildPillButton("开发者选项", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, DeveloperActivity.class));
            }
        });
        content.addView(developer, matchWidthWrapHeight());
        content.addView(verticalGap(14));

        content.addView(buildNoticeCard(), matchWidthWrapHeight());
        content.addView(verticalGap(12));

        content.addView(buildRepositoryFooter(), matchWidthWrapHeight());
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
        subtitle.setText("三星钱包区域适配模块");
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
        chips.addView(buildChip("当前型号 " + model));
        chips.addView(buildChip("区域 CHC"));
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
                    bg.setColor(COLOR_CARD);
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
        card.addView(buildSectionHeader("功能开关"));
        TextView hint = new TextView(this);
        hint.setText("下列组合为已验证配置，默认启用");
        hint.setTextColor(COLOR_MUTED);
        hint.setTextSize(12);
        hint.setPadding(dp(13), 0, 0, dp(8));
        card.addView(hint, matchWidthWrapHeight());

        LinearLayout list = buildInnerList();
        addSwitchRow(list, "交通卡入口重建",
                "恢复交通卡菜单、深链与页面入口",
                ModuleSettings.KEY_FAKE_TRANSIT_SUPPORTED, true);
        addSwitchRow(list, "设备型号伪装",
                "四条身份通道统一为国行型号",
                ModuleSettings.KEY_FAKE_RTSM_MODEL, true);
        addSwitchRow(list, "旧卡迁移资格",
                "绕过迁移列表的资格标志位",
                ModuleSettings.KEY_FAKE_TRANSFER_ELIGIBILITY, true);
        addSwitchRow(list, "智能门卡入口",
                "重建门卡入口与添加流程",
                ModuleSettings.KEY_FAKE_DOORKEY, true);
        addSwitchRow(list, "eSE 会话穿透",
                "将 90202009 结果改写为成功，流程穿透 SKMS 层",
                ModuleSettings.KEY_FAKE_ESE, true);
        addSwitchRow(list, "失败卡片清理",
                "下载失败时自动执行 deleteAMSD，清除 eSE 与 TSM 服务器残留记录。"
                        + "清理完成后建议关闭；钱包条目可能需服务端同步后移除。",
                ModuleSettings.KEY_PURGE_FAILED_CARDS, false);
        card.addView(list, matchWidthWrapHeight());

        LinearLayout.LayoutParams resetParams = matchWidthWrapHeight();
        resetParams.topMargin = dp(12);
        View reset = buildPillButton("恢复推荐配置", new View.OnClickListener() {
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

    private View buildNoticeCard() {
        LinearLayout card = buildCard();
        TextView message = new TextView(this);
        message.setTextColor(COLOR_MUTED);
        message.setTextSize(12);
        message.setLineSpacing(dp(3), 1f);
        message.setText("修改配置后需强制停止并重新启动三星钱包方可生效。\n"
                + "本模块仅调整客户端身份与判定结果，不生成 TSM、eSE 或服务端资格。");
        card.addView(message, matchWidthWrapHeight());
        return card;
    }

    private View buildRepositoryFooter() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COLOR_CARD);
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(1), COLOR_CARD_STROKE);
        panel.setBackground(bg);
        panel.setPadding(dp(18), dp(16), dp(18), dp(16));

        LinearLayout linkRow = new LinearLayout(this);
        linkRow.setOrientation(LinearLayout.HORIZONTAL);
        linkRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(this);
        badge.setText("!");
        badge.setTextColor(0xFFFFFFFF);
        badge.setTextSize(11);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(COLOR_ACCENT);
        badge.setBackground(ring);
        LinearLayout.LayoutParams badgeParams =
                new LinearLayout.LayoutParams(dp(18), dp(18));
        badgeParams.rightMargin = dp(10);
        linkRow.addView(badge, badgeParams);

        TextView link = new TextView(this);
        link.setText("项目仓库与更新");
        link.setTextColor(COLOR_TEXT);
        link.setTextSize(14);
        link.setTypeface(Typeface.DEFAULT_BOLD);
        linkRow.addView(link, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextColor(COLOR_MUTED);
        arrow.setTextSize(18);
        linkRow.addView(arrow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        linkRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse(REPOSITORY_URL)));
                } catch (Throwable ignored) {
                }
            }
        });
        panel.addView(linkRow, matchWidthWrapHeight());

        TextView url = new TextView(this);
        url.setText(REPOSITORY_URL);
        url.setTextColor(COLOR_ACCENT);
        url.setTextSize(12);
        LinearLayout.LayoutParams urlParams = matchWidthWrapHeight();
        urlParams.leftMargin = dp(28);
        urlParams.topMargin = dp(2);
        panel.addView(url, urlParams);

        View divider = new View(this);
        divider.setBackgroundColor(COLOR_CARD_STROKE);
        LinearLayout.LayoutParams dividerParams =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dividerParams.topMargin = dp(14);
        dividerParams.bottomMargin = dp(12);
        panel.addView(divider, dividerParams);

        TextView license = new TextView(this);
        license.setTextColor(COLOR_MUTED);
        license.setTextSize(11);
        license.setLineSpacing(dp(3), 1f);
        license.setText("开源协议：GNU General Public License v3.0（GPL-3.0）\n"
                + "声明：本模块仅用于个人设备的学习与研究，旨在修正地区初始化与客户端"
                + "判定逻辑。使用者需自行承担合规与设备风险；作者不对任何设备损坏、"
                + "数据丢失或账号异常承担责任。");
        panel.addView(license, matchWidthWrapHeight());
        return panel;
    }
}
