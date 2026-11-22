package com.ealina.spayregionfix;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Secondary page: which card TSM vendors can issue on this device, with the
 * server-side rejection reason for each failing one. Data from the
 * 2026-11-22 session on SM-S911B disguised as SM-S9110.
 */
public final class ReportActivity extends ThemedActivity {
    private static final Object[][] VENDORS = {
            {"琴岛通（青岛）", "雪球 Snowball TSM", "正常下卡 · 刷卡可用", true},
            {"北京市政一卡通", "黑狗科技", "正常下卡", true},
            {"泉城通（济南）", "科翼 Kewei（经三星 SPTSM）", "putKey 会话生成被拒", false},
            {"上海公共交通卡", "复旦微 Fudan（经三星 SPTSM）", "putKey 会话生成被拒", false},
            {"银联银行卡", "银联 TSM", "安全载体型号不支持（1000111207）", false},
            {"智能门卡", "PMT", "Mobile-NFC 服务未激活", false},
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("兼容性报告");

        LinearLayout content = buildPage();

        LinearLayout hero = buildCard();
        TextView title = new TextView(this);
        title.setText("发卡服务商兼容性");
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        hero.addView(title, matchWidthWrapHeight());
        TextView subtitle = new TextView(this);
        subtitle.setText("2026-11-22 · SM-S911B（伪装 SM-S9110）实测");
        subtitle.setTextColor(COLOR_MUTED);
        subtitle.setTextSize(13);
        subtitle.setPadding(0, dp(4), 0, 0);
        hero.addView(subtitle, matchWidthWrapHeight());
        content.addView(hero, matchWidthWrapHeight());
        content.addView(verticalGap(14));

        LinearLayout card = buildCard();
        card.addView(buildSectionHeader("逐服务商结果"));

        for (Object[] vendor : VENDORS) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(6), dp(10), dp(6), dp(10));
            card.addView(row, matchWidthWrapHeight());

            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            TextView mark = new TextView(this);
            mark.setText(((Boolean) vendor[3]) ? "✓" : "✕");
            mark.setTextSize(16);
            mark.setTypeface(Typeface.DEFAULT_BOLD);
            mark.setTextColor(((Boolean) vendor[3]) ? COLOR_OK : COLOR_BAD);
            mark.setPadding(0, 0, dp(10), 0);
            line.addView(mark);
            TextView name = new TextView(this);
            name.setText((String) vendor[0]);
            name.setTextColor(COLOR_TEXT);
            name.setTextSize(16);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            line.addView(name, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(line, matchWidthWrapHeight());

            TextView vendorLine = new TextView(this);
            vendorLine.setText((String) vendor[1]);
            vendorLine.setTextColor(COLOR_MUTED);
            vendorLine.setTextSize(13);
            vendorLine.setPadding(dp(26), dp(2), 0, 0);
            row.addView(vendorLine, matchWidthWrapHeight());

            TextView statusLine = new TextView(this);
            statusLine.setText((String) vendor[2]);
            statusLine.setTextSize(13);
            statusLine.setTextColor(((Boolean) vendor[3]) ? COLOR_OK : COLOR_BAD);
            statusLine.setPadding(dp(26), dp(2), 0, 0);
            row.addView(statusLine, matchWidthWrapHeight());
        }

        TextView conclusion = new TextView(this);
        conclusion.setTextColor(COLOR_MUTED);
        conclusion.setTextSize(12);
        conclusion.setText("\n结论：正常下卡的服务商使用自己的 TSM 通道（雪球 / 黑狗）；"
                + "失败的服务商都经三星 SPTSM / 银联 TSM / PMT，在服务端按 eSE "
                + "型号白名单处被拒。详见 README 2.16 / 2.17。");
        card.addView(conclusion, matchWidthWrapHeight());
        content.addView(card, matchWidthWrapHeight());
    }
}
