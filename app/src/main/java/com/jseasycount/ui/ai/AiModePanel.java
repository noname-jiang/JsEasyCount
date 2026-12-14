/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.app.Activity;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.jseasycount.R;
import com.jseasycount.ai.AiMode;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.L10n;

/**
 * 「智能记账」的第一张卡：识别方式四档。
 *
 * <p>本地规则与在线模型是两条各有取舍的路，不是一个开关加一个兜底：本地快、离线、
 * 不花钱，但只认得记账查账那几类句子；在线听得懂长句和口语，但要网、要 Key、按量计费。
 * 四档把它们摆平——只用其一、或者互相兜底——选中哪档，卡片里那行说明就换成哪档的实际行为，
 * 不用再猜「这个开关到底影响哪些功能」。</p>
 *
 * <p>状态不存界面字段，每次都以 {@link AiMode#of} 现取：别处改了档位，回到本页自然同步。</p>
 */
final class AiModePanel {

    private final Activity activity;

    private final LinearLayout container;

    /** 换档后通知设置页重算「在线模型」那块的置灰状态 */
    private final Runnable onChanged;

    private final TextView[] chips = new TextView[AiMode.values().length];

    private TextView summary;

    AiModePanel(Activity activity, LinearLayout container, Runnable onChanged) {
        this.activity = activity;
        this.container = container;
        this.onChanged = onChanged;
    }

    void render() {
        container.removeAllViews();

        LinearLayout card = UiKit.column(activity);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(UiKit.dp(activity, 16), UiKit.dp(activity, 14),
                UiKit.dp(activity, 16), UiKit.dp(activity, 14));
        card.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.addView(UiKit.body(activity, L10n.s(R.string.mode_title),
                R.color.text_primary, 15f));

        summary = UiKit.body(activity, "", R.color.text_hint, 11f);
        summary.setLineSpacing(UiKit.dp(activity, 2), 1f);
        summary.setPadding(0, UiKit.dp(activity, 4), 0, 0);
        card.addView(summary);

        // 2×2 排布：四档中文各四字，一行四个会挤，两行两列点起来也更稳
        chipRow(card, AiMode.LOCAL_ONLY, AiMode.ONLINE_ONLY, 10);
        chipRow(card, AiMode.LOCAL_FIRST, AiMode.ONLINE_FIRST, 8);

        container.addView(card);
        applySelection();
    }

    private void chipRow(LinearLayout parent, AiMode left, AiMode right, int topDp) {
        LinearLayout row = UiKit.row(activity);
        row.setPadding(0, UiKit.dp(activity, topDp), 0, 0);
        row.addView(chip(left, 0));
        row.addView(chip(right, UiKit.dp(activity, 8)));
        parent.addView(row);
    }

    private TextView chip(AiMode mode, int startMargin) {
        TextView view = new TextView(activity);
        view.setText(L10n.s(mode.labelRes()));
        view.setTextSize(12f);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, UiKit.dp(activity, 10), 0, UiKit.dp(activity, 10));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMarginStart(startMargin);
        view.setLayoutParams(params);
        view.setOnClickListener(v -> {
            mode.save(activity);
            applySelection();
            if (onChanged != null) {
                onChanged.run();
            }
        });
        chips[mode.id()] = view;
        return view;
    }

    /** 只刷新选中态与说明文字：不重建视图，点击时不会有闪一下的观感 */
    void applySelection() {
        AiMode current = AiMode.of(activity);
        for (AiMode mode : AiMode.values()) {
            TextView view = chips[mode.id()];
            if (view != null) {
                UiKit.setChipSelected(view, mode == current);
            }
        }
        if (summary != null) {
            summary.setText(L10n.s(current.descRes()));
        }
    }
}