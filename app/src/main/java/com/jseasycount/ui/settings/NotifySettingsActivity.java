/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.settings;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;

import com.jseasycount.R;
import com.jseasycount.databinding.ActivityNotifySettingsBinding;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.ai.ImageRecordNotify;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

/**
 * 通知管理：系统通知状态（关了就跳系统设置）、图片记账通知开关、发一条测试通知。
 *
 * <p>只有一类通知，所以不做「按类型分组」的花架子：三行能说清的事不摊成三页。</p>
 */
public class NotifySettingsActivity extends BaseActivity {

    private ActivityNotifySettingsBinding binding;

    private Prefs prefs;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityNotifySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.btnBack.setOnClickListener(v -> finish());
        prefs = Prefs.get(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
    }

    private void build() {
        LinearLayout content = binding.content;
        content.removeAllViews();

        boolean allowed = NotificationManagerCompat.from(this).areNotificationsEnabled();

        content.addView(UiKit.sectionTitle(this, L10n.s(R.string.notify_section_system)));
        LinearLayout systemCard = UiKit.column(this);
        systemCard.setBackgroundResource(R.drawable.bg_card);
        systemCard.addView(option(L10n.s(R.string.notify_system),
                L10n.s(allowed ? R.string.notify_state_on : R.string.notify_state_off),
                () -> openSystemSettings()));
        systemCard.addView(UiKit.divider(this));
        boolean imageRecord = prefs.imageRecordNotify();
        systemCard.addView(option(L10n.s(R.string.notify_image_record),
                imageRecord ? "✓" : "",
                () -> {
                    prefs.setImageRecordNotify(!imageRecord);
                    build();
                }));
        content.addView(systemCard);

        content.addView(UiKit.sectionTitle(this, L10n.s(R.string.notify_section_test)));
        LinearLayout testCard = UiKit.column(this);
        testCard.setBackgroundResource(R.drawable.bg_card);
        testCard.addView(option(L10n.s(R.string.notify_test), "", () -> {
            ImageRecordNotify.test(this);
            UiKit.toast(this, R.string.notify_test_sent);
        }));
        content.addView(testCard);

        TextView hint = UiKit.body(this, L10n.s(R.string.notify_hint),
                R.color.text_secondary, 12f);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hintParams.setMargins(UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 4), 0);
        hint.setLayoutParams(hintParams);
        content.addView(hint);
    }

    private void openSystemSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(intent);
        } catch (Exception e) {
            // 个别 ROM 没有这个页面，退回应用详情
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {
                UiKit.toast(this, R.string.notify_no_settings);
            }
        }
    }

    /** 一行：左边标题，右边状态或勾，点击水波纹 */
    private View option(String label, String status, Runnable action) {
        LinearLayout row = UiKit.row(this);
        row.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                UiKit.dp(this, 16), UiKit.dp(this, 14));
        row.setBackgroundResource(android.R.drawable.list_selector_background);

        TextView text = UiKit.body(this, label, R.color.text_primary, 14f);
        text.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(text);

        TextView mark = UiKit.body(this, status, R.color.text_secondary, 13f);
        row.addView(mark);
        row.setOnClickListener(v -> action.run());
        return row;
    }
}