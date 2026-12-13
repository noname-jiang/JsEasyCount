/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.content.Intent;
import android.os.Bundle;
import android.view.WindowManager;

import androidx.annotation.Nullable;

import com.jseasycount.util.Prefs;
import com.jseasycount.R;
import com.jseasycount.ai.AiConfig;


import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.L10n;

/**
 * 一句话记账的独立入口：桌面快捷方式直接拉起本页，页面本身没有内容、只有一层不透明暗底，
 * 屏幕上只有记账弹窗本身，不加载明细主页；关掉弹窗就回到桌面。
 *
 * <p>底色必须不透明（见 {@code Theme.JsEasyCount.Transparent}）：ColorOS 从桌面启动时会用
 * 本页上一次的画面做「启动遮罩」并保留约 2 秒，窗口一透明那张带黑底的快照就会透出来。</p>
 *
 * <p>本页跑在独立任务里（taskAffinity 为空、不进最近任务），所以即使 App 已在后台，
 * 也不会把主页一起带到前台。</p>
 */
public class QuickRecordActivity extends BaseActivity {

    /**
     * 当前存活的实例。快捷方式可能被连点，或者上一次的弹窗被 HOME 压到后台没退出，
     * 这时旧实例还在，新的一次启动会再叠一层弹窗；这里保证同一时刻只有一个。
     */
    private static java.lang.ref.WeakReference<QuickRecordActivity> live;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        QuickRecordActivity previous = live == null ? null : live.get();
        if (previous != null && previous != this) {
            previous.finish();
        }
        live = new java.lang.ref.WeakReference<>(this);
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            // 重建（旋屏等）后弹窗已经没了，留一个全空的透明页没有意义，直接收起
            finish();
            return;
        }
        if (getWindow() != null) {
            // 底色由主题给（不透明的 quick_record_scrim），这里不能再去设成透明：
            // 窗口一旦全透明，ColorOS 的启动遮罩（上一次画面的快照，带黑底）就会透出来。
            // 只摘掉 dim，独立入口背后是自己的暗底，不需要再压一层 60% 黑。
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        if (!AiConfig.load(this).configured() && !Prefs.get(this).onDeviceEnabled()) {
            // 没配 AI 接口时没有「一句话」可解析，直接送去设置页，别让用户对着空透明页发呆
            UiKit.toastLong(getApplicationContext(), R.string.ai_not_configured);
            startActivity(new Intent(this, AiSettingsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        // 保存成功或用户取消都会走到 onDismiss，收起本页即回到桌面
        QuickRecordDialog.show(this, null, this::finish);
    }

    @Override
    protected void onDestroy() {
        if (live != null && live.get() == this) {
            live = null;
        }
        super.onDestroy();
    }
}
