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

import androidx.appcompat.widget.SwitchCompat;

import com.jseasycount.R;
import com.jseasycount.ai.OcrPackClient;
import com.jseasycount.ai.OcrPackDownloader;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

/**
 * 「智能记账」里的本地分区：开关 + 资源包。
 *
 * <p>开关只管一句话与 AI 对话；下面的资源包一行负责图片记账的本地识图能力：
 * 没装时给「下载」，装好了给「卸载」，下载中给进度和「取消」。</p>
 *
 * <p>状态不存 Prefs，每次都以包管理器为准：用户可能从系统设置里把资源包卸了，
 * 主包只有实时复查才不会显示一个不存在的「已安装」。</p>
 */
final class OfflineParsePanel implements OcrPackDownloader.Listener {

    private final Activity activity;

    private final LinearLayout container;

    private final Runnable onStateChanged;

    private TextView packSub;

    private TextView packAction;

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

        card.addView(spacer(12));
        card.addView(UiKit.divider(activity));
        card.addView(spacer(10));

        // 资源包一行：左边两行文字，右边一个胶囊按钮——尺寸和上面的开关同一档，
        // 右边缘与开关对齐，点起来比一行小字明显得多
        LinearLayout packRow = UiKit.row(activity);
        packRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout packTexts = UiKit.column(activity);
        packTexts.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        packTexts.addView(UiKit.body(activity, L10n.s(R.string.ocr_pack_title),
                R.color.text_primary, 13f));
        packSub = UiKit.body(activity, "", R.color.text_hint, 11f);
        packSub.setPadding(0, UiKit.dp(activity, 3), 0, 0);
        packTexts.addView(packSub);
        packRow.addView(packTexts);

        packAction = UiKit.body(activity, "", R.color.text_primary, 13f);
        packAction.setGravity(Gravity.CENTER);
        packAction.setTypeface(packAction.getTypeface(), android.graphics.Typeface.BOLD);
        packAction.setBackgroundResource(R.drawable.bg_chip_selected);
        packAction.setMinHeight(UiKit.dp(activity, 36));
        packAction.setMinWidth(UiKit.dp(activity, 68));
        packAction.setPadding(UiKit.dp(activity, 14), UiKit.dp(activity, 8),
                UiKit.dp(activity, 14), UiKit.dp(activity, 8));
        packAction.setOnClickListener(v -> onPackAction());
        packRow.addView(packAction);
        card.addView(packRow);

        // 来源说清楚：资源包不是随包带的，也不走私有服务器，直接从 GitHub Releases 取
        TextView source = UiKit.body(activity, L10n.s(R.string.ocr_pack_source),
                R.color.text_hint, 10f);
        source.setLineSpacing(UiKit.dp(activity, 2), 1f);
        source.setPadding(0, UiKit.dp(activity, 8), 0, 0);
        card.addView(source);

        container.addView(card);

        TextView note = UiKit.body(activity, L10n.s(R.string.offline_note), R.color.text_hint, 11f);
        note.setLineSpacing(UiKit.dp(activity, 3), 1f);
        note.setPadding(UiKit.dp(activity, 4), UiKit.dp(activity, 10),
                UiKit.dp(activity, 4), 0);
        container.addView(note);

        refreshPack();
    }

    /** 设置页可见时接管下载回调；隐藏时交回去，避免界面销毁后还被回调 */
    void attach() {
        OcrPackDownloader.setListener(this);
        // 装完那一刻本页在后台，收不到 PACKAGE_ADDED；回到页面补删缓存里的安装包
        if (OcrPackClient.ready(activity)) {
            OcrPackDownloader.cleanup(activity);
        }
        refreshPack();
        // 下完就离开页面（或还没授权安装）的那次，回到页面时补装
        if (OcrPackDownloader.hasPendingInstall()) {
            OcrPackDownloader.install(activity);
            OcrPackDownloader.clearPendingInstall();
        }
    }

    void detach() {
        OcrPackDownloader.setListener(null);
    }

    /** 按包管理器 + 下载状态刷新这一行 */
    void refreshPack() {
        if (packSub == null || packAction == null) {
            return;
        }
        if (OcrPackDownloader.running()) {
            packSub.setText(L10n.fmt(R.string.ocr_pack_downloading, percent(),
                    mb(OcrPackDownloader.done()), mb(OcrPackDownloader.total())));
            packAction.setText(R.string.ocr_pack_cancel);
            packAction.setVisibility(View.VISIBLE);
            return;
        }

        OcrPackClient.State state = OcrPackClient.state(activity);
        switch (state) {
            case READY:
                packSub.setText(R.string.ocr_pack_installed);
                packAction.setText(R.string.ocr_pack_uninstall);
                break;
            case OUTDATED:
                packSub.setText(R.string.ocr_pack_outdated);
                packAction.setText(R.string.ocr_pack_update);
                break;
            case SIGNATURE_MISMATCH:
                packSub.setText(R.string.ocr_pack_bad_signature);
                packAction.setText(R.string.ocr_pack_uninstall);
                break;
            case NOT_INSTALLED:
            default:
                packSub.setText(L10n.fmt(R.string.ocr_pack_absent, OcrPackDownloader.approxSize()));
                packAction.setText(R.string.ocr_pack_download);
                break;
        }
        packAction.setVisibility(View.VISIBLE);
    }

    private void onPackAction() {
        if (OcrPackDownloader.running()) {
            OcrPackDownloader.cancel();
            return;
        }
        OcrPackClient.State state = OcrPackClient.state(activity);
        if (state == OcrPackClient.State.READY || state == OcrPackClient.State.SIGNATURE_MISMATCH) {
            OcrPackDownloader.uninstall(activity);
            return;
        }
        OcrPackDownloader.start(activity, this);
        refreshPack();
    }

    // ---- 下载回调（主线程） ----

    @Override
    public void onProgress(long done, long total) {
        refreshPack();
    }

    @Override
    public void onResult(String error) {
        if (error == null) {
            OcrPackDownloader.install(activity);
        } else if (OcrPackDownloader.ERROR_CANCELLED.equals(error)) {
            UiKit.toast(activity, R.string.ocr_pack_failed_cancel);
        } else {
            UiKit.toastLong(activity, messageOf(error));
        }
        refreshPack();
    }

    private static int messageOf(String error) {
        if (OcrPackDownloader.ERROR_SIGNATURE.equals(error)) {
            return R.string.ocr_pack_failed_signature;
        }
        if (OcrPackDownloader.ERROR_PERMISSION.equals(error)) {
            return R.string.ocr_pack_failed_permission;
        }
        if (OcrPackDownloader.ERROR_NO_URL.equals(error)) {
            return R.string.ocr_pack_failed_no_url;
        }
        if (OcrPackDownloader.ERROR_INSTALL.equals(error)) {
            return R.string.ocr_pack_failed_install;
        }
        return R.string.ocr_pack_failed_network;
    }

    // ---- 小工具 ----

    private int percent() {
        long total = OcrPackDownloader.total();
        if (total <= 0) {
            return 0;
        }
        return (int) Math.min(100, OcrPackDownloader.done() * 100 / total);
    }

    private static String mb(long bytes) {
        if (bytes <= 0) {
            return "0.0 MB";
        }
        return String.format(java.util.Locale.US, "%.1f MB", bytes / 1024f / 1024f);
    }

    private View spacer(int heightDp) {
        View view = new View(activity);
        view.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(activity, heightDp)));
        return view;
    }
}
