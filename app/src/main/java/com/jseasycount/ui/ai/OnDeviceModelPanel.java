/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.jseasycount.R;
import com.jseasycount.ai.OnDeviceDownloader;
import com.jseasycount.ai.OnDeviceModel;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

/**
 * 「智能记账」里的端侧模型分区：开关 + 模型列表（名称/大小 + 下载/卸载）。
 *
 * <p>开关只有在模型下载完成后才允许打开；打开后由 {@code AiSettingsActivity}
 * 把在线接口相关的分区置灰。列表目前只有 MNN-Pocket-0.3B 一项，
 * 新增模型时在这里加行即可。</p>
 *
 * <p>下载任务本身跑在 {@link OnDeviceDownloader} 单例里，退出本页不会中断；
 * 这里只负责挂监听与显示进度。</p>
 */
final class OnDeviceModelPanel {

    private final Activity activity;

    private final LinearLayout container;

    /** 开关或安装状态变化时回调，让外面同步置灰在线分区 */
    private final Runnable onStateChanged;

    /** 下载回调：Activity 销毁后弱引用失效，不会再碰界面 */
    private final OnDeviceDownloader.Listener downloadListener = new OnDeviceDownloader.Listener() {

        @Override
        public void onProgress(int percent) {
            if (released) {
                return;
            }
            currentPercent = percent;
            updateAction(false);
            updateStatus(false);
        }

        @Override
        public void onFinished(boolean success, String message) {
            if (released) {
                return;
            }
            if (success) {
                toast(L10n.s(R.string.ondevice_download_done));
            } else if (message == null || message.isEmpty()) {
                toast(L10n.s(R.string.ondevice_download_failed));
            } else {
                toast(message);
            }
            render();
            if (onStateChanged != null) {
                onStateChanged.run();
            }
        }
    };

    /** 程序内改开关状态时不要再触发一次监听 */
    private boolean syncing;

    /** 页面已经销毁：下载线程的回调不要再碰界面 */
    private boolean released;

    private int currentPercent;

    private TextView action;

    private TextView status;

    OnDeviceModelPanel(Activity activity, LinearLayout container, Runnable onStateChanged) {
        this.activity = activity;
        this.container = container;
        this.onStateChanged = onStateChanged;
    }

    /** 重建整个分区（下载中不重建，避免按钮文字被打回） */
    void render() {
        if (OnDeviceDownloader.get().isRunning()) {
            currentPercent = OnDeviceDownloader.get().percent();
        }
        container.removeAllViews();
        container.addView(buildSwitchCard());
        container.addView(buildModelCard());
        container.addView(buildNote());
        OnDeviceDownloader.get().setListener(downloadListener);
    }

    /** 页面销毁时只解绑回调；下载本身继续跑 */
    void release() {
        released = true;
        OnDeviceDownloader.get().clearListener();
    }

    // ---- 开关 ----

    private View buildSwitchCard() {
        LinearLayout card = card(0);
        LinearLayout row = UiKit.row(activity);

        LinearLayout texts = UiKit.column(activity);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(UiKit.body(activity, L10n.s(R.string.ondevice_switch_title),
                R.color.text_primary, 15f));
        TextView sub = UiKit.body(activity, L10n.s(R.string.ondevice_switch_sub),
                R.color.text_hint, 11f);
        sub.setPadding(0, UiKit.dp(activity, 3), 0, 0);
        texts.addView(sub);
        row.addView(texts);

        SwitchMaterial toggle = new SwitchMaterial(activity);
        toggle.setChecked(Prefs.get(activity).onDeviceEnabled()
                && OnDeviceModel.isInstalled(activity));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (syncing) {
                return;
            }
            if (checked && !OnDeviceModel.isInstalled(activity)) {
                // 没下载就打开开关没意义：提示后把开关拨回去
                UiKit.toast(activity, R.string.ondevice_need_download);
                syncing = true;
                button.setChecked(false);
                syncing = false;
                return;
            }
            OnDeviceModel.setEnabled(activity, checked);
            if (onStateChanged != null) {
                onStateChanged.run();
            }
        });
        row.addView(toggle);
        card.addView(row);
        return card;
    }

    // ---- 模型列表 ----

    private View buildModelCard() {
        LinearLayout card = card(10);
        LinearLayout row = UiKit.row(activity);

        LinearLayout texts = UiKit.column(activity);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(UiKit.body(activity, OnDeviceModel.NAME, R.color.text_primary, 15f));

        status = UiKit.body(activity, statusText(), R.color.text_hint, 11f);
        status.setPadding(0, UiKit.dp(activity, 3), 0, 0);
        texts.addView(status);
        row.addView(texts);

        action = new TextView(activity);
        action.setTextSize(13f);
        action.setGravity(Gravity.CENTER);
        action.setPadding(UiKit.dp(activity, 14), UiKit.dp(activity, 8),
                UiKit.dp(activity, 14), UiKit.dp(activity, 8));
        action.setBackgroundResource(R.drawable.bg_chip);
        action.setTextColor(activity.getColor(R.color.text_primary));
        action.setOnClickListener(v -> onAction());
        row.addView(action);
        card.addView(row);

        updateAction(OnDeviceModel.isInstalled(activity));
        return card;
    }

    private String statusText() {
        if (OnDeviceDownloader.get().isRunning()) {
            return L10n.fmt(R.string.ondevice_downloading, currentPercent);
        }
        boolean installed = OnDeviceModel.isInstalled(activity);
        return OnDeviceModel.SIZE_LABEL + " · " + L10n.s(installed
                ? R.string.ondevice_installed : R.string.ondevice_not_installed);
    }

    private void updateStatus(boolean installed) {
        if (status == null) {
            return;
        }
        if (OnDeviceDownloader.get().isRunning()) {
            status.setText(L10n.fmt(R.string.ondevice_downloading, currentPercent));
        } else {
            status.setText(OnDeviceModel.SIZE_LABEL + " · " + L10n.s(installed
                    ? R.string.ondevice_installed : R.string.ondevice_not_installed));
        }
    }

    private void updateAction(boolean installed) {
        if (action == null) {
            return;
        }
        if (OnDeviceDownloader.get().isRunning()) {
            action.setText(L10n.fmt(R.string.ondevice_downloading, currentPercent));
        } else {
            action.setText(L10n.s(installed
                    ? R.string.ondevice_uninstall : R.string.ondevice_download));
        }
    }

    private void onAction() {
        if (OnDeviceDownloader.get().isRunning()) {
            // 下载中再点一次＝取消，已下好的部分保留，下次续传
            OnDeviceDownloader.get().cancel();
            return;
        }
        if (OnDeviceModel.isInstalled(activity)) {
            confirmUninstall();
        } else {
            startDownload();
        }
    }

    private void startDownload() {
        currentPercent = 0;
        updateAction(false);
        updateStatus(false);
        OnDeviceDownloader.get().setListener(downloadListener);
        OnDeviceDownloader.get().start(activity);
    }

    private void confirmUninstall() {
        new MaterialAlertDialogBuilder(activity)
                .setTitle(L10n.s(R.string.ondevice_uninstall_title))
                .setMessage(L10n.s(R.string.ondevice_uninstall_msg))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ondevice_uninstall, (dialog, which) -> {
                    OnDeviceModel.uninstall(activity);
                    toast(L10n.s(R.string.ondevice_uninstall_done));
                    render();
                    if (onStateChanged != null) {
                        onStateChanged.run();
                    }
                })
                .show();
    }

    // ---- 说明 ----

    private View buildNote() {
        TextView note = UiKit.body(activity, L10n.s(R.string.ondevice_note), R.color.text_hint, 11f);
        note.setLineSpacing(UiKit.dp(activity, 3), 1f);
        note.setPadding(UiKit.dp(activity, 4), UiKit.dp(activity, 10),
                UiKit.dp(activity, 4), 0);
        return note;
    }

    private LinearLayout card(int topMarginDp) {
        LinearLayout card = UiKit.column(activity);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(UiKit.dp(activity, 16), UiKit.dp(activity, 14),
                UiKit.dp(activity, 16), UiKit.dp(activity, 14));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = UiKit.dp(activity, topMarginDp);
        card.setLayoutParams(params);
        return card;
    }

    private void toast(String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        UiKit.toast(activity, message);
    }
}
