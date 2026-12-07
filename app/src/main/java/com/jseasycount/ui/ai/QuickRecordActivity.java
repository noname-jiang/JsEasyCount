/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.jseasycount.R;
import com.jseasycount.ai.AiConfig;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.util.L10n;

/**
 * 一句话记账的独立入口：桌面快捷方式直接拉起本页，窗口透明、没有内容，
 * 屏幕上只有记账弹窗本身，不加载明细主页；关掉弹窗就回到桌面。
 *
 * <p>本页跑在独立任务里（taskAffinity 为空、不进最近任务），所以即使 App 已在后台，
 * 也不会把主页一起带到前台。</p>
 */
public class QuickRecordActivity extends BaseActivity {

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            // 重建（旋屏等）后弹窗已经没了，留一个全空的透明页没有意义，直接收起
            finish();
            return;
        }
        if (getWindow() != null) {
            getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        if (!AiConfig.load(this).configured()) {
            // 没配 AI 接口时没有「一句话」可解析，直接送去设置页，别让用户对着空透明页发呆
            Toast.makeText(getApplicationContext(), L10n.s(R.string.ai_not_configured),
                    Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, AiSettingsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        // 保存成功或用户取消都会走到 onDismiss，收起本页即回到桌面
        QuickRecordDialog.show(this, null, this::finish);
    }
}
