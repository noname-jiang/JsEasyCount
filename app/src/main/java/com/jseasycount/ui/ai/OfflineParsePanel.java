/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.app.Activity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import com.jseasycount.R;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

/** 「智能记账」里的离线解析分区：一个开关 + 一段说明。 */
final class OfflineParsePanel {

    private final Activity activity;

    private final LinearLayout container;

    private final Runnable onStateChanged;

    OfflineParsePanel(Activity activity, LinearLayout container, Runnable onStateChanged) {
        this.activity = activity;
        this.container = container;
        this.onStateChanged = onStateChanged;
    }

    void render() {
        container.removeAllViews();

        LinearLayout card = UiKit.column(activity);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(UiKit.dp(activity, 16), UiKit.dp(activity, 14),
                UiKit.dp(activity, 16), UiKit.dp(activity, 14));
        card.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout row = UiKit.row(activity);
        LinearLayout texts = UiKit.column(activity);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(UiKit.body(activity, L10n.s(R.string.offline_title),
                R.color.text_primary, 15f));
        TextView sub = UiKit.body(activity, L10n.s(R.string.offline_sub), R.color.text_hint, 11f);
        sub.setPadding(0, UiKit.dp(activity, 3), 0, 0);
        texts.addView(sub);
        row.addView(texts);

        SwitchCompat toggle = new SwitchCompat(activity);
        toggle.setChecked(Prefs.get(activity).onDeviceEnabled());
        toggle.setOnCheckedChangeListener((button, checked) -> {
            Prefs.get(activity).setOnDeviceEnabled(checked);
            if (onStateChanged != null) {
                onStateChanged.run();
            }
        });
        row.addView(toggle);
        card.addView(row);
        container.addView(card);

        TextView note = UiKit.body(activity, L10n.s(R.string.offline_note), R.color.text_hint, 11f);
        note.setLineSpacing(UiKit.dp(activity, 3), 1f);
        note.setPadding(UiKit.dp(activity, 4), UiKit.dp(activity, 10),
                UiKit.dp(activity, 4), 0);
        container.addView(note);
    }
}
