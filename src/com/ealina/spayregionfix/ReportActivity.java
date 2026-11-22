package com.ealina.spayregionfix;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Secondary page: which card TSM vendors can issue on this device.
 *
 * Tiers:
 *  1. Verified OK on this device (2026-11-22).
 *  2. Predicted OK: vendors riding the same third-party TSM platform as the
 *     verified ones (Snowball's open TSM).
 *  3. Verified FAIL: routed through Samsung's SPTSM channel.
 *  4. Unknown: channel vendor not confirmed, needs an on-device test.
 */
public final class ReportActivity extends ThemedActivity {
    private static final Object[][] VENDORS_OK = {
            {"琴岛通（青岛）", "雪球 Snowball TSM", "正常下卡 · 刷卡可用"},
            {"北京市政一卡通", "雪球 + 黑狗科技", "正常下卡"},
    };
    private static final Object[][] VENDORS_PREDICTED = {
            {"深圳通", "雪球 TSM（2015 年首个空中发卡合作）", "预测可下卡"},
            {"江苏一卡通·苏州", "苏州市民卡 × 雪球 TSM", "预测可下卡"},
            {"武汉通", "雪球 TSM", "预测可下卡"},
            {"岭南通 / 羊城通（广东）", "雪球 TSM 空中发卡合作", "预测可下卡"},
            {"长安通（西安）", "雪球 TSM 峰会成员", "预测可下卡"},
            {"重庆畅通卡", "雪球 TSM 合作发行", "预测可下卡"},
            {"大连明珠卡", "雪球 TSM 峰会成员", "预测可下卡"},
    };
    private static final Object[][] VENDORS_FAIL = {
            {"泉城通（济南）", "科翼 Kewei（经三星 SPTSM）", "putKey 会话生成被拒"},
            {"上海公共交通卡", "复旦微 Fudan（经三星 SPTSM）", "putKey 会话生成被拒"},
    };
    private static final Object[][] VENDORS_UNKNOWN = {
            {"厦门e通卡 / 吉林通 / 河北一卡通", "通道服务商未确认", "需要实测"},
            {"潇湘卡（长沙） / 合肥通 / 盛京通（沈阳）", "通道服务商未确认", "需要实测"},
            {"哈尔滨城市通 / 台州 / 绿城通 / 常州 / 南通", "通道服务商未确认", "需要实测"},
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
        subtitle.setText("2026-11-22 · SM-S911B（伪装 SM-S9110）实测 + 公开资料推演");
        subtitle.setTextColor(COLOR_MUTED);
        subtitle.setTextSize(13);
        subtitle.setPadding(0, dp(4), 0, 0);
        hero.addView(subtitle, matchWidthWrapHeight());
        content.addView(hero, matchWidthWrapHeight());
        content.addView(verticalGap(14));

        LinearLayout card = buildCard();
        card.addView(buildSectionHeader("✅ 实测正常下卡"));
        for (Object[] vendor : VENDORS_OK) {
            card.addView(buildVendorRow(vendor, COLOR_OK));
        }

        card.addView(buildSectionHeader("🔷 预测可下卡（雪球自有 TSM 通道）"));
        for (Object[] vendor : VENDORS_PREDICTED) {
            card.addView(buildVendorRow(vendor, COLOR_ACCENT));
        }

        card.addView(buildSectionHeader("❌ 实测失败（三星 SPTSM 通道）"));
        for (Object[] vendor : VENDORS_FAIL) {
            card.addView(buildVendorRow(vendor, COLOR_BAD));
        }

        card.addView(buildSectionHeader("❓ 通道未知（需要实测）"));
        for (Object[] vendor : VENDORS_UNKNOWN) {
            card.addView(buildVendorRow(vendor, COLOR_MUTED));
        }

        TextView conclusion = new TextView(this);
        conclusion.setTextColor(COLOR_MUTED);
        conclusion.setTextSize(12);
        conclusion.setText("\n规律：服务商用自有/第三方 TSM 平台（雪球、黑狗）的卡种"
                + "走独立发卡通道，实测可下卡；经三星 SPTSM 通道的卡种在 putKey "
                + "会话生成处被拒（服务端无该 eSE 的密钥材料）。\"预测可下卡\"基于"
                + "公开资料确认其 TSM 服务商与实测成功卡种同通道，属推断，以实机"
                + "为准。");
        card.addView(conclusion, matchWidthWrapHeight());
        content.addView(card, matchWidthWrapHeight());
    }

    private View buildVendorRow(Object[] vendor, int statusColor) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(6), dp(9), dp(6), dp(9));

        TextView name = new TextView(this);
        name.setText((String) vendor[0]);
        name.setTextColor(COLOR_TEXT);
        name.setTextSize(15);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(name, matchWidthWrapHeight());

        TextView vendorLine = new TextView(this);
        vendorLine.setText((String) vendor[1]);
        vendorLine.setTextColor(COLOR_MUTED);
        vendorLine.setTextSize(12);
        vendorLine.setPadding(dp(2), dp(2), 0, 0);
        row.addView(vendorLine, matchWidthWrapHeight());

        TextView statusLine = new TextView(this);
        statusLine.setText((String) vendor[2]);
        statusLine.setTextSize(12);
        statusLine.setTextColor(statusColor);
        statusLine.setPadding(dp(2), dp(2), 0, 0);
        row.addView(statusLine, matchWidthWrapHeight());
        return row;
    }
}
