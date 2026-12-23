/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.content.Context;
import android.net.Uri;

import com.jseasycount.R;
import com.jseasycount.ai.BillImage;
import com.jseasycount.ai.QuickRecordService;
import com.jseasycount.ui.RecordNotice;
import com.jseasycount.ui.RecordNotify;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import java.util.ArrayList;

/**
 * 后台记账：一句话记账与图片记账共用的「解析 → 落库」执行器。
 *
 * <p>界面不再等解析：点击「记账」或选完图之后，调用方直接把活交给这里，前台该退就退、
 * 该继续用就继续用。整个过程只通过同一条系统通知回报：</p>
 * <ul>
 *   <li>解析中：{@link RecordNotify#progress} 挂一条不可划掉的「记账解析中」；</li>
 *   <li>成功：直接落库，原地换成「已记账」；</li>
 *   <li>失败：把原文 / 图片与已识别到的部分字段存进 {@link RecordFix}，原地换成可点击的失败通知，
 *       点一下进弹窗手动补全（图片会带缩略图对照）。</li>
 * </ul>
 */
public final class RecordRunner {

    private RecordRunner() {
    }

    /** 一句话记账：后台解析并直接落库 */
    public static void submitText(Context context, String sentence) {
        if (context == null || sentence == null || sentence.trim().isEmpty()) {
            return;
        }
        final String text = sentence.trim();
        final Context app = context.getApplicationContext();
        RecordNotify.progress(app, L10n.s(R.string.quick_record_parsing));
        AppExecutors.get().disk().execute(() -> {
            QuickRecordService service = new QuickRecordService(app);
            QuickRecordService.Draft draft = null;
            String error = null;
            boolean saved = false;
            try {
                draft = service.parse(text);
                if (draft.amountCents <= 0) {
                    // 没解析出金额就不静默记 0 元账，交给用户手动补
                    error = L10n.s(R.string.quick_record_no_amount);
                } else if (draft.categoryId == null) {
                    error = L10n.s(R.string.select_category);
                } else {
                    try {
                        service.save(draft, new ArrayList<>(draft.tagIds));
                        saved = true;
                    } catch (Exception e) {
                        error = L10n.s(R.string.quick_record_save_failed);
                    }
                }
            } catch (Exception e) {
                error = readableText(e);
            }
            final QuickRecordService.Draft result = draft;
            final String message = error;
            final boolean didSave = saved;
            AppExecutors.get().mainHandler().post(() -> {
                if (didSave && result != null) {
                    UiState.bumpData();
                    RecordNotice.done(app, result);
                    return;
                }
                RecordFix fix = RecordFix.text(text, message == null
                        ? L10n.s(R.string.quick_record_failed) : message, result);
                RecordFix.save(app, fix);
                RecordNotify.needsFix(app,
                        L10n.s(R.string.record_notify_fix_title), fix.error);
            });
        });
    }

    /** 图片记账（应用内选图与分享进来两条入口共用）：后台识别并直接落库 */
    public static void submitImage(Context context, Uri uri) {
        if (context == null || uri == null) {
            return;
        }
        final Context app = context.getApplicationContext();
        RecordNotify.progress(app, L10n.s(R.string.image_record_parsing));
        AppExecutors.get().disk().execute(() -> {
            QuickRecordService service = new QuickRecordService(app);
            QuickRecordService.Draft draft = null;
            String error = null;
            boolean saved = false;
            try {
                draft = service.parseImage(uri);
                if (draft.amountCents <= 0) {
                    error = L10n.s(R.string.image_record_no_amount);
                } else if (draft.categoryId == null) {
                    error = L10n.s(R.string.select_category);
                } else {
                    try {
                        service.save(draft, new ArrayList<>(draft.tagIds));
                        saved = true;
                    } catch (Exception e) {
                        error = L10n.s(R.string.quick_record_save_failed);
                    }
                }
            } catch (Exception e) {
                error = readableImage(e);
            }
            boolean preview = false;
            if (!saved) {
                // 只有失败才把压缩后的图落到缓存，供用户点通知回来对照；成功路径仍然不落盘
                preview = BillImage.saveJpeg(app, uri, RecordFix.imageFile(app));
            }
            final QuickRecordService.Draft result = draft;
            final String message = error == null ? L10n.s(R.string.image_record_failed) : error;
            final boolean didSave = saved;
            final boolean hasPreview = preview;
            AppExecutors.get().mainHandler().post(() -> {
                if (didSave && result != null) {
                    UiState.bumpData();
                    RecordNotice.done(app, result);
                    return;
                }
                RecordFix fix = RecordFix.image(message, result, hasPreview);
                RecordFix.save(app, fix);
                RecordNotify.needsFix(app,
                        L10n.s(R.string.record_notify_fix_image_title), message);
            });
        });
    }

    /** 一句话记账的内部错误码 → 一句人话 */
    private static String readableText(Exception e) {
        String raw = e == null ? null : e.getMessage();
        if ("AI_PARSE_FAILED".equals(raw)) {
            return L10n.s(R.string.quick_record_failed);
        }
        if ("AI_NOT_CONFIGURED".equals(raw)) {
            return L10n.s(R.string.ai_not_configured);
        }
        if (raw == null || raw.trim().isEmpty()) {
            return L10n.s(R.string.quick_record_failed);
        }
        return raw;
    }

    /** 图片记账的内部错误码 → 一句人话；模型侧原文保留，便于用户自己判断 */
    private static String readableImage(Exception e) {
        String raw = e == null ? null : e.getMessage();
        if ("IMAGE_DECODE_FAILED".equals(raw)) {
            return L10n.s(R.string.image_record_decode_failed);
        }
        if ("IMAGE_NEED_ONLINE".equals(raw)) {
            return L10n.s(R.string.image_record_need_online);
        }
        if ("IMAGE_NEED_VISION".equals(raw)) {
            return L10n.s(R.string.ai_no_vision);
        }
        if ("IMAGE_LOCAL_ONLY".equals(raw)) {
            return L10n.s(R.string.image_record_local_only);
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