/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Base64;

import com.jseasycount.ai.QuickRecordService;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;

/**
 * 解析失败后等待用户手动补全的一笔记录。
 *
 * <p>失败时界面早已收起，通知里的「点此手动补全」是唯一入口；通知可能隔很久才被点开（进程也可能
 * 被系统回收过），所以上下文必须落盘：整份对象序列化成 Base64 存在独立的 {@code record_fix}
 * prefs 里（不进 jseasy_prefs，不随全量备份走）；图片记账失败时额外把压缩后的 JPEG 写到 cache
 * 下的固定文件，供弹窗里对照补全。弹窗保存或取消时 {@link #clear(Context)} 一并清理。</p>
 */
public final class RecordFix implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 一句话记账解析失败 */
    public static final String KIND_TEXT = "text";

    /** 图片记账识别失败 */
    public static final String KIND_IMAGE = "image";

    /** 通知点击后进入 {@link QuickRecordActivity} 的动作 */
    public static final String ACTION_FIX = "com.jseasycount.action.FIX_RECORD";

    private static final String PREFS = "record_fix";

    private static final String KEY_PAYLOAD = "payload";

    private static final String IMAGE_NAME = "pending_bill.jpg";

    /** text / image */
    public final String kind;

    /** 一句话记账的原文；图片记账时为草稿备注 */
    public final String sentence;

    /** 给用户看的失败原因（已经是人话，不再二次映射） */
    public final String error;

    /** 是否带了一张可预览的图（文件在 {@link #imageFile(Context)}） */
    public final boolean hasImage;

    /** 解析出了一部分字段时带上（例如图片认出了商户但金额为 0）；完全失败时为 null */
    public final QuickRecordService.Draft draft;

    private RecordFix(String kind, String sentence, String error,
                      QuickRecordService.Draft draft, boolean hasImage) {
        this.kind = kind;
        this.sentence = sentence == null ? "" : sentence;
        this.error = error == null ? "" : error;
        this.draft = draft;
        this.hasImage = hasImage;
    }

    public static RecordFix text(String sentence, String error, QuickRecordService.Draft draft) {
        return new RecordFix(KIND_TEXT, sentence, error, draft, false);
    }

    public static RecordFix image(String error, QuickRecordService.Draft draft, boolean hasImage) {
        String note = draft == null ? "" : draft.note;
        return new RecordFix(KIND_IMAGE, note, error, draft, hasImage);
    }

    /** 失败图片的预览文件（固定路径，下一次失败覆盖，补全完删除） */
    public static File imageFile(Context context) {
        return new File(context.getApplicationContext().getCacheDir(), IMAGE_NAME);
    }

    /** 点击失败通知要拉起的页面：独立任务里的弹窗页，和桌面快捷方式同一套观感 */
    public static Intent intent(Context context) {
        return new Intent(context.getApplicationContext(), QuickRecordActivity.class)
                .setAction(ACTION_FIX)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    }

    /** 保存待补全记录；会在后台线程调用，用 commit 保证通知挂出前已经落盘 */
    public static void save(Context context, RecordFix fix) {
        if (context == null || fix == null) {
            return;
        }
        Context app = context.getApplicationContext();
        if (!fix.hasImage) {
            deleteImage(app);
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
                out.writeObject(fix);
            }
            String encoded = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
            prefs(app).edit().putString(KEY_PAYLOAD, encoded).commit();
        } catch (Exception ignored) {
            // 序列化失败不该影响主流程，最坏情况是通知点进来没有上下文
        }
    }

    /** 读取待补全记录；没有或已损坏时返回 null */
    public static RecordFix load(Context context) {
        if (context == null) {
            return null;
        }
        Context app = context.getApplicationContext();
        String raw = prefs(app).getString(KEY_PAYLOAD, "");
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            byte[] bytes = Base64.decode(raw, Base64.NO_WRAP);
            try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
                Object obj = in.readObject();
                if (!(obj instanceof RecordFix)) {
                    return null;
                }
                RecordFix fix = (RecordFix) obj;
                if (KIND_IMAGE.equals(fix.kind)) {
                    File file = imageFile(app);
                    boolean exists = file.exists() && file.length() > 0;
                    if (fix.hasImage && !exists) {
                        // 图丢了就重建一份不带图的，弹窗照常可用
                        return new RecordFix(fix.kind, fix.sentence, fix.error, fix.draft, false);
                    }
                }
                return fix;
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** 补全完成或弹窗取消：清掉上下文与图片文件 */
    public static void clear(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        prefs(app).edit().remove(KEY_PAYLOAD).apply();
        deleteImage(app);
    }

    private static SharedPreferences prefs(Context app) {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void deleteImage(Context app) {
        File file = imageFile(app);
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}