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

import com.jseasycount.R;
import com.jseasycount.ai.AiConfig;
import com.jseasycount.ai.AiMode;


import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;

/**
 * 一句话记账的独立入口：桌面快捷方式直接拉起本页，页面本身没有内容、只有一层不透明暗底，
 * 屏幕上只有记账弹窗本身，不加载明细主页；关掉弹窗就回到桌面。
 *
 * <p>同一个页面还承接「解析失败通知」的点击：{@link RecordFix#ACTION_FIX} 进来时不再弹输入框，
 * 而是按 {@link RecordFix} 里存的原文 / 原图弹出补全弹窗（图片记账带缩略图对照），
 * 补全后点「记账」直接保存。</p>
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
        if (isFixIntent(getIntent())) {
            // 解析失败后从通知点回来：不走在线配置检查，手动补全不需要模型
            RecordFix fix = RecordFix.load(this);
            if (fix == null) {
                finish();
                return;
            }
            QuickRecordDialog.showFix(this, fix, null, this::finish);
            return;
        }
        if (AiMode.of(this).needsOnlineConfig() && !AiConfig.load(this).configured()) {
            // 这一档必须走在线接口、又没配：直接送去设置页，别让用户对着空透明页发呆
            UiKit.toastLong(getApplicationContext(), R.string.ai_not_configured);
            startActivity(new Intent(this, AiSettingsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        // 输入框弹窗：点「记账」后立刻收起去后台解析，保存成功或取消都会走到 onDismiss，收起本页即回到桌面
        QuickRecordDialog.show(this, null, this::finish);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // singleTop 复用到旧实例（快捷方式弹窗还开着时点了失败通知，或反过来）：
        // 先静默收起旧弹窗（不动 RecordFix 数据），再按新 intent 弹对应内容
        QuickRecordDialog.dismissActive();
        if (intent == null) {
            finish();
            return;
        }
        if (isFixIntent(intent)) {
            RecordFix fix = RecordFix.load(this);
            if (fix == null) {
                finish();
                return;
            }
            QuickRecordDialog.showFix(this, fix, null, this::finish);
            return;
        }
        if (AiMode.of(this).needsOnlineConfig() && !AiConfig.load(this).configured()) {
            UiKit.toastLong(getApplicationContext(), R.string.ai_not_configured);
            startActivity(new Intent(this, AiSettingsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        QuickRecordDialog.show(this, null, this::finish);
    }

    @Override
    protected void onDestroy() {
        if (live != null && live.get() == this) {
            live = null;
        }
        super.onDestroy();
    }

    private static boolean isFixIntent(Intent intent) {
        return intent != null && RecordFix.ACTION_FIX.equals(intent.getAction());
    }
}