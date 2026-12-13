/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.app.Activity;
import android.net.Uri;
import android.os.Handler;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.jseasycount.R;
import com.jseasycount.ai.AiClient;
import com.jseasycount.ai.QuickRecordService;
import com.jseasycount.ui.RecordNotice;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import java.util.ArrayList;

/**
 * 图片记账的两条入口共用同一条链路：选图（或从分享进来）→ 识别 → 处理。
 *
 * <ul>
 *   <li>{@link #edit}：桌面点「图片记账」选一张截图，识别完弹确认卡，字段照常能改；</li>
 *   <li>{@link #autoSave}：别处分享图片给本 App，识别完直接落库，只回一条统一提示。</li>
 * </ul>
 *
 * <p>识别与落库都在后台线程，界面上先挂一个不可取消的进度框；失败一律用一条能看懂的话回报，
 * 不把异常字符串直接甩给用户。</p>
 */
public final class BillImageRecord {

    private BillImageRecord() {
    }

    public static void edit(Activity activity, Uri uri, Runnable onSaved, Runnable onDismiss) {
        analyze(activity, uri, false, onSaved, onDismiss);
    }

    /** @param done 落库并提示之后执行，分享入口用它关掉自己 */
    public static void autoSave(Activity activity, Uri uri, Runnable done) {
        analyze(activity, uri, true, null, done);
    }

    private static void analyze(Activity activity, Uri uri, boolean autoSave,
                                Runnable onSaved, Runnable onFinish) {
        // 分享入口那一页自己带一张「正在识别」的小卡片，这里不再叠一个弹窗
        final AlertDialog progress = autoSave ? null : showProgress(activity);
        final Handler handler = AppExecutors.get().mainHandler();
        AppExecutors.get().disk().execute(() -> {
            QuickRecordService service = new QuickRecordService(activity);
            QuickRecordService.Draft draft = null;
            String error = null;
            boolean saved = false;
            try {
                draft = service.parseImage(uri);
                if (autoSave) {
                    if (draft.amountCents <= 0) {
                        // 没认出金额就不自动记 0 元账，让用户自己决定
                        error = L10n.s(R.string.image_record_no_amount);
                    } else {
                        service.save(draft, new ArrayList<>(draft.tagIds));
                        saved = true;
                    }
                }
            } catch (Exception e) {
                error = readable(e);
            }

            final QuickRecordService.Draft result = draft;
            final String message = error;
            final boolean didSave = saved;
            handler.post(() -> {
                dismissQuietly(progress);
                if (autoSave) {
                    if (didSave && result != null) {
                        UiState.bumpData();
                        RecordNotice.done(activity, result);
                    } else if (message != null) {
                        UiKit.toastLong(activity, message);
                    }
                    if (onFinish != null) {
                        onFinish.run();
                    }
                    return;
                }
                if (result == null) {
                    UiKit.toastLong(activity, message == null
                            ? L10n.s(R.string.image_record_failed) : message);
                    if (onFinish != null) {
                        onFinish.run();
                    }
                    return;
                }
                if (result.noticeRes != 0) {
                    // 本地没认准、改用在线这类过程说明，先说明再弹确认卡，不打断核对
                    UiKit.toast(activity, result.noticeRes);
                }
                QuickRecordDialog.showParsed(activity, result, result.note, onSaved, onFinish);
            });
        });
    }

    private static AlertDialog showProgress(Activity activity) {
        View content = LayoutInflater.from(activity).inflate(R.layout.dialog_progress, null);
        TextView text = content.findViewById(R.id.progressText);
        if (text != null) {
            text.setText(L10n.s(R.string.image_record_parsing));
        }
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setView(content)
                .setCancelable(false)
                .create();
        dialog.show();
        return dialog;
    }

    private static void dismissQuietly(AlertDialog dialog) {
        if (dialog == null) {
            return;
        }
        try {
            if (dialog.isShowing()) {
                dialog.dismiss();
            }
        } catch (Exception ignored) {
            // 页面已经销毁时 dismiss 会抛，忽略即可
        }
    }

    /** 把内部错误码换成一句人话；模型侧返回的原文保留，便于用户自己判断 */
    private static String readable(Exception e) {
        String raw = e == null ? null : e.getMessage();
        if ("IMAGE_DECODE_FAILED".equals(raw)) {
            return L10n.s(R.string.image_record_decode_failed);
        }
        if ("IMAGE_NEED_ONLINE".equals(raw)) {
            return L10n.s(R.string.image_record_need_online);
        }
        if ("IMAGE_NEED_VISION".equals(raw)) {
            return L10n.s(R.string.image_record_need_vision);
        }
        if ("IMAGE_LOCAL_MISSED_VISION_OFF".equals(raw)) {
            return L10n.s(R.string.image_local_missed_vision_off);
        }
        if ("IMAGE_LOCAL_MISSED".equals(raw)) {
            return L10n.s(R.string.image_local_missed_online_off);
        }
        if ("AI_PARSE_FAILED".equals(raw)) {
            return L10n.s(R.string.image_record_failed);
        }
        if ("AI_NOT_CONFIGURED".equals(raw)) {
            return L10n.s(R.string.ai_not_configured);
        }
        if (raw == null || raw.trim().isEmpty()) {
            return L10n.s(R.string.image_record_failed);
        }
        return raw;
    }
}
