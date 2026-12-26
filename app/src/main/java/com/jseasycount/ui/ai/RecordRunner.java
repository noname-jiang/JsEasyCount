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
 * 该继续用就继续用。两条路径只在「解析哪段、失败文案」上有差别，其余流程（进度通知 →
 * 校验 → 落库 → 成功 / 失败通知）完全共用，靠 {@link Kind} 区分。</p>
 */
public final class RecordRunner {

    private RecordRunner() {
    }

    /** 记账来源：决定解析入口、文案与失败上下文怎么落 */
    private enum Kind {
        TEXT(R.string.quick_record_parsing, R.string.quick_record_no_amount,
                R.string.quick_record_failed, R.string.record_notify_fix_title),
        IMAGE(R.string.image_record_parsing, R.string.image_record_no_amount,
                R.string.image_record_failed, R.string.record_notify_fix_image_title);

        final int progressRes;
        final int noAmountRes;
        final int failedRes;
        final int fixTitleRes;

        Kind(int progressRes, int noAmountRes, int failedRes, int fixTitleRes) {
            this.progressRes = progressRes;
            this.noAmountRes = noAmountRes;
            this.failedRes = failedRes;
            this.fixTitleRes = fixTitleRes;
        }
    }

    /** 一句话记账：后台解析并直接落库 */
    public static void submitText(Context context, String sentence) {
        if (context == null || sentence == null || sentence.trim().isEmpty()) {
            return;
        }
        run(context, Kind.TEXT, sentence.trim(), null);
    }

    /** 图片记账（应用内选图与分享进来两条入口共用）：后台识别并直接落库 */
    public static void submitImage(Context context, Uri uri) {
        if (context == null || uri == null) {
            return;
        }
        run(context, Kind.IMAGE, null, uri);
    }

    /**
     * 实时解析还没回来用户就点了「记账」：弹窗收起，把在途解析的结果交回后台收尾
     * （校验 → 落库 → 通知），不再在弹窗里干等，也不重复请求模型。
     */
    public static void adoptText(Context context, String sentence,
                                 QuickRecordService.Draft draft, String error) {
        if (context == null || sentence == null || sentence.trim().isEmpty()) {
            return;
        }
        final String text = sentence.trim();
        final Context app = context.getApplicationContext();
        AppExecutors.get().disk().execute(() -> complete(app, Kind.TEXT, text, null, draft, error));
    }

    private static void run(Context context, Kind kind, String text, Uri uri) {
        final Context app = context.getApplicationContext();
        RecordNotify.progress(app, L10n.s(kind.progressRes));
        AppExecutors.get().disk().execute(() -> {
            QuickRecordService service = new QuickRecordService(app);
            QuickRecordService.Draft draft = null;
            String error = null;
            try {
                draft = kind == Kind.IMAGE ? service.parseImage(uri) : service.parse(text);
            } catch (Exception e) {
                error = readable(kind, e);
            }
            complete(app, kind, text, uri, draft, error);
        });
    }

    /** 解析结果（或失败原因）已就绪：校验 → 落库 → 回到主线程发通知 */
    private static void complete(Context app, Kind kind, String text, Uri uri,
                                 QuickRecordService.Draft draft, String error) {
        String message = error;
        if (message == null) {
            if (draft == null) {
                message = L10n.s(kind.failedRes);
            } else {
                message = validate(draft, kind);
                if (message == null) {
                    try {
                        new QuickRecordService(app).save(draft, new ArrayList<>(draft.tagIds));
                    } catch (Exception e) {
                        message = L10n.s(R.string.quick_record_save_failed);
                    }
                }
            }
        }
        // 只有图片失败才把压缩后的图落到缓存，供用户点通知回来对照；成功路径仍然不落盘
        final boolean preview = message != null && kind == Kind.IMAGE
                && BillImage.saveJpeg(app, uri, RecordFix.imageFile(app));
        final QuickRecordService.Draft result = draft;
        final String finalMessage = message;
        AppExecutors.get().mainHandler().post(
                () -> deliver(app, kind, text, result, finalMessage, preview));
    }

    private static String validate(QuickRecordService.Draft draft, Kind kind) {
        if (draft.amountCents <= 0) {
            // 没解析出金额就不静默记 0 元账，交给用户手动补
            return L10n.s(kind.noAmountRes);
        }
        if (draft.categoryId == null) {
            return L10n.s(R.string.select_category);
        }
        return null;
    }

    /** 回到主线程：成功原地换成「已记账」，失败落上下文并换成可点击的补全通知 */
    private static void deliver(Context app, Kind kind, String text, QuickRecordService.Draft draft,
                                String error, boolean preview) {
        if (error == null && draft != null) {
            UiState.bumpData();
            RecordNotice.done(app, draft);
            return;
        }
        String message = error == null ? L10n.s(kind.failedRes) : error;
        RecordFix fix = kind == Kind.IMAGE
                ? RecordFix.image(message, draft, preview)
                : RecordFix.text(text, message, draft);
        RecordFix.save(app, fix);
        RecordNotify.needsFix(app, L10n.s(kind.fixTitleRes), message);
    }

    /** 一句话实时解析用同一套错误码 → 人话映射，避免弹窗里再抄一份 */
    static String readableText(Exception e) {
        return readable(Kind.TEXT, e);
    }

    /** 内部错误码 → 一句人话；模型侧原文原样保留，便于用户自己判断 */
    private static String readable(Kind kind, Exception e) {
        String raw = e == null ? null : e.getMessage();
        String fallback = L10n.s(kind.failedRes);
        if (raw == null || raw.trim().isEmpty() || "AI_PARSE_FAILED".equals(raw)) {
            return fallback;
        }
        switch (raw) {
            case "AI_NOT_CONFIGURED":
                return L10n.s(R.string.ai_not_configured);
            case "IMAGE_DECODE_FAILED":
                return L10n.s(R.string.image_record_decode_failed);
            case "IMAGE_NEED_ONLINE":
                return L10n.s(R.string.image_record_need_online);
            case "IMAGE_NEED_VISION":
                return L10n.s(R.string.ai_no_vision);
            case "IMAGE_LOCAL_ONLY":
                return L10n.s(R.string.image_record_local_only);
            default:
                return raw;
        }
    }
}