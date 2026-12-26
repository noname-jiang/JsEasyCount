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

import java.lang.ref.WeakReference;

/**
 * 记账弹窗的独立入口页：桌面「一句话记账」快捷方式与「解析失败通知」共用这一页，
 * 页面本身只有一层不透明暗底，按 intent 决定弹哪种窗，关掉弹窗就回到桌面。
 *
 * <ul>
 *   <li>默认（快捷方式）：一句话输入弹窗，边输入边实时解析；点「记账」时若还没解析完就收起弹窗交给后台；</li>
 *   <li>{@link RecordFix#ACTION_FIX}（失败通知）：按 {@link RecordFix} 里存的原文 / 原图
 *       弹出手动补全窗，不需要模型配置检查。</li>
 * </ul>
 *
 * <p>底色必须不透明（见 {@code Theme.JsEasyCount.Transparent}）：ColorOS 从桌面启动时会用
 * 本页上一次的画面做「启动遮罩」并保留约 2 秒，窗口一透明那张带黑底的快照就会透出来。
 * 本页跑在独立任务里（taskAffinity 为空、不进最近任务），不会把主页一起带到前台。</p>
 */
public class QuickRecordActivity extends BaseActivity {

    /** 当前存活的实例：快捷方式连点时旧实例直接退出，保证同一时刻只有一个弹窗页 */
    private static WeakReference<QuickRecordActivity> live;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        QuickRecordActivity previous = live == null ? null : live.get();
        if (previous != null && previous != this) {
            previous.finish();
        }
        live = new WeakReference<>(this);
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            // 重建（旋屏等）后弹窗已经没了，留一个全空的透明页没有意义，直接收起
            finish();
            return;
        }
        if (getWindow() != null) {
            // 底色由主题给（不透明的 quick_record_scrim），这里只摘掉 dim：
            // 独立入口背后是自己的暗底，不需要再压一层 60% 黑
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        dispatch(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // singleTop 复用旧实例（快捷方式弹窗还开着时点了失败通知，或反过来）：
        // 静默收起旧弹窗（不动 RecordFix 数据），再按新 intent 弹对应内容
        QuickRecordDialog.dismissActive();
        dispatch(intent);
    }

    /** 按进来时的 intent 决定弹输入窗还是补全窗，onCreate 与 onNewIntent 共用 */
    private void dispatch(Intent intent) {
        if (intent == null) {
            finish();
            return;
        }
        if (RecordFix.ACTION_FIX.equals(intent.getAction())) {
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