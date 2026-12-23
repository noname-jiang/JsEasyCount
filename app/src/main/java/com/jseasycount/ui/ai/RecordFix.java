/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.jseasycount.ai.QuickRecordService;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;

/**
 * 解析失败后等待用户手动补全的一笔记录。
 *
 * <p>新链路里解析与落库都在后台，失败时界面早已收起，只能在通知里放一个「点此手动补全」的入口。
 * 通知被点开时可能已经过去很久（进程可能被系统回收过），所以这份上下文必须落盘：
 * 原始一句话 / 失败的草稿字段存在独立的 prefs 文件里（不进 jseasy_prefs，不随全量备份走）；
 * 图片记账失败时额外把压缩后的 JPEG 写到 cache 下的固定文件，供弹窗里对照着补全。</p>
 *
 * <p>弹窗收起（保存成功或取消）时 {@link #clear(Context)} 会一并删掉图片文件，
 * 成功路径仍然不落盘。</p>
 */
public final class RecordFix {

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
    public String kind = KIND_TEXT;

    /** 一句话记账的原文；图片记账时可为空 */
    public String sentence = "";

    /** 给用户看的失败原因（已经是人话，不再二次映射） */
    public String error = "";

    /** 是否带了一张可预览的图（文件在 {@link #imageFile(Context)}） */
    public boolean hasImage;

    /** 解析出了一部分字段时带上（例如图片认出了商户但金额为 0）；完全失败时为 null */
    public QuickRecordService.Draft draft;

    private RecordFix() {
    }

    public static RecordFix text(String sentence, String error, QuickRecordService.Draft draft) {
        RecordFix fix = new RecordFix();
        fix.kind = KIND_TEXT;
        fix.sentence = sentence == null ? "" : sentence;
        fix.error = error == null ? "" : error;
        fix.draft = draft;
        return fix;
    }

    public static RecordFix image(String error, QuickRecordService.Draft draft, boolean hasImage) {
        RecordFix fix = new RecordFix();
        fix.kind = KIND_IMAGE;
        fix.sentence = draft == null || draft.note == null ? "" : draft.note;
        fix.error = error == null ? "" : error;
        fix.draft = draft;
        fix.hasImage = hasImage;
        return fix;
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
            File stale = imageFile(app);
            if (stale.exists()) {
                //noinspection ResultOfMethodCallIgnored
                stale.delete();
            }
        }
        SharedPreferences sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            sp.edit().putString(KEY_PAYLOAD, toJson(fix).toString()).commit();
        } catch (JSONException ignored) {
            // 序列化失败不该影响主流程，最坏情况是通知点进来没有上下文
        }
    }

    /** 读取待补全记录；没有或已损坏时返回 null */
    public static RecordFix load(Context context) {
        if (context == null) {
            return null;
        }
        Context app = context.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY_PAYLOAD, "");
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            RecordFix fix = fromJson(new JSONObject(raw));
            if (KIND_IMAGE.equals(fix.kind)) {
                File file = imageFile(app);
                fix.hasImage = fix.hasImage && file.exists() && file.length() > 0;
            }
            return fix;
        } catch (JSONException e) {
            return null;
        }
    }

    /** 补全完成或弹窗取消：清掉上下文与图片文件 */
    public static void clear(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_PAYLOAD).apply();
        File file = imageFile(app);
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    // ---- JSON 持久化 ----

    private static JSONObject toJson(RecordFix fix) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("kind", fix.kind == null ? KIND_TEXT : fix.kind);
        o.put("sentence", fix.sentence == null ? "" : fix.sentence);
        o.put("error", fix.error == null ? "" : fix.error);
        o.put("hasImage", fix.hasImage);
        if (fix.draft != null) {
            o.put("draft", draftToJson(fix.draft));
        }
        return o;
    }

    private static RecordFix fromJson(JSONObject o) {
        RecordFix fix = new RecordFix();
        fix.kind = o.optString("kind", KIND_TEXT);
        fix.sentence = o.optString("sentence", "");
        fix.error = o.optString("error", "");
        fix.hasImage = o.optBoolean("hasImage", false);
        JSONObject draft = o.optJSONObject("draft");
        if (draft != null) {
            fix.draft = draftFromJson(draft);
        }
        return fix;
    }

    private static JSONObject draftToJson(QuickRecordService.Draft d) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("type", d.type == null ? "expense" : d.type);
        o.put("amountCents", d.amountCents);
        o.put("categoryId", d.categoryId == null ? -1L : d.categoryId);
        o.put("categoryName", nvl(d.categoryName));
        o.put("categoryPath", nvl(d.categoryPath));
        o.put("ledgerId", d.ledgerId);
        o.put("ledgerName", nvl(d.ledgerName));
        o.put("currency", nvl(d.currency));
        o.put("accountId", d.accountId == null ? -1L : d.accountId);
        o.put("accountName", nvl(d.accountName));
        o.put("happenedAt", d.happenedAt);
        o.put("note", nvl(d.note));
        JSONArray tagIds = new JSONArray();
        for (Long id : d.tagIds) {
            tagIds.put(id == null ? -1L : id);
        }
        o.put("tagIds", tagIds);
        JSONArray tagNames = new JSONArray();
        for (String name : d.tagNames) {
            tagNames.put(name == null ? "" : name);
        }
        o.put("tagNames", tagNames);
        return o;
    }

    private static QuickRecordService.Draft draftFromJson(JSONObject o) {
        QuickRecordService.Draft d = new QuickRecordService.Draft();
        d.type = "income".equals(o.optString("type")) ? "income" : "expense";
        d.amountCents = o.optLong("amountCents", 0L);
        long categoryId = o.optLong("categoryId", -1L);
        d.categoryId = categoryId < 0 ? null : categoryId;
        d.categoryName = o.optString("categoryName", "");
        d.categoryPath = o.optString("categoryPath", "");
        d.ledgerId = o.optLong("ledgerId", 0L);
        d.ledgerName = o.optString("ledgerName", "");
        d.currency = o.optString("currency", "CNY");
        long accountId = o.optLong("accountId", -1L);
        d.accountId = accountId < 0 ? null : accountId;
        d.accountName = o.optString("accountName", "");
        d.happenedAt = o.optLong("happenedAt", System.currentTimeMillis());
        d.note = o.optString("note", "");
        JSONArray tagIds = o.optJSONArray("tagIds");
        if (tagIds != null) {
            for (int i = 0; i < tagIds.length(); i++) {
                long id = tagIds.optLong(i, -1L);
                if (id >= 0) {
                    d.tagIds.add(id);
                }
            }
        }
        JSONArray tagNames = o.optJSONArray("tagNames");
        if (tagNames != null) {
            for (int i = 0; i < tagNames.length(); i++) {
                d.tagNames.add(tagNames.optString(i, ""));
            }
        }
        return d;
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }
}