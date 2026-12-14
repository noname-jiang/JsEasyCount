/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

import com.jseasycount.ai.AiMode;

/**
 * 本地偏好：当前账本、隐藏金额、夜间模式、字号、分类列数、默认账户。
 */
public final class Prefs {

    private static final String NAME = "jseasy_prefs";

    public static final String KEY_LEDGER = "ledger_id";
    public static final String KEY_HIDE_AMOUNT = "hide_amount";
    public static final String KEY_NIGHT_MODE = "night_mode";
    public static final String KEY_FONT_SCALE = "font_scale";

    public static final String KEY_DEFAULT_ACCOUNT_EXPENSE = "default_account_expense";
    public static final String KEY_DEFAULT_ACCOUNT_INCOME = "default_account_income";
    public static final String KEY_LANGUAGE = "language";

    public static final String KEY_AI_BASE_URL = "ai_base_url";
    public static final String KEY_AI_API_KEY = "ai_api_key";
    public static final String KEY_AI_MODEL = "ai_model";
    public static final String KEY_AI_TEMPERATURE = "ai_temperature";
    public static final String KEY_AI_MAX_TOKENS = "ai_max_tokens";

    /** 关思考模式：默认开。识别这类任务只要一个 JSON，让模型先「思考」一遍纯属白等 */
    public static final String KEY_AI_FAST_MODE = "ai_fast_mode";
    public static final String KEY_AI_CHAT_LOG = "ai_chat_log";

    /** 上一次在线模型测试的能力结论：文本通不通、认不认得图，以及测试时间 */
    public static final String KEY_AI_TEST_AT = "ai_test_at";

    public static final String KEY_AI_TEST_TEXT_OK = "ai_test_text_ok";

    public static final String KEY_AI_TEST_VISION_OK = "ai_test_vision_ok";

    /** 测试失败的原因原文，只在文本测试失败时写，用来在下次进页面时还原那句话 */
    public static final String KEY_AI_TEST_DETAIL = "ai_test_detail";

    /** 测试时的「接口地址 + 模型名」，换了模型旧结论就不能再拿来拦图片记账 */
    public static final String KEY_AI_TEST_SIG = "ai_test_sig";

    /** 识别方式，四档见 {@link com.jseasycount.ai.AiMode}：本地 / 在线 / 本地优先 / 在线优先 */
    public static final String KEY_AI_MODE = "ai_mode";

    /** 老版本的「本地规则解析」布尔开关，只用于把老用户的选择迁到新档位 */
    private static final String KEY_ON_DEVICE_ENABLED = "ondevice_enabled";

    /** 已经为「图片记账通知」弹过一次权限申请，别每次启动都弹 */
    public static final String KEY_NOTIFY_ASKED = "notify_permission_asked";

    /** 图片记账的系统通知开关（默认开），在「设置 → 通知管理」里改 */
    public static final String KEY_NOTIFY_IMAGE_RECORD = "notify_image_record";

    public static final String KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled";
    public static final String KEY_AUTO_BACKUP_TREE = "auto_backup_tree";
    public static final String KEY_AUTO_BACKUP_DAYS = "auto_backup_days";
    public static final String KEY_AUTO_BACKUP_KEEP = "auto_backup_keep";
    public static final String KEY_AUTO_BACKUP_LAST = "auto_backup_last";
    public static final String KEY_AUTO_BACKUP_LAST_TRY = "auto_backup_last_try";
    public static final String KEY_AUTO_BACKUP_ERROR = "auto_backup_error";
    public static final String KEY_AUTO_BACKUP_FAILS = "auto_backup_fails";

    private final SharedPreferences sp;

    private Prefs(Context context) {
        sp = context.getSharedPreferences(NAME, Context.MODE_PRIVATE);
        // 主题色已下线：清掉老版本残留的键，免得它继续被写进备份
        if (sp.contains("theme_color")) {
            sp.edit().remove("theme_color").apply();
        }
    }

    public static Prefs get(Context context) {
        return new Prefs(context.getApplicationContext());
    }

    public long ledgerId() {
        return sp.getLong(KEY_LEDGER, 1L);
    }

    public void setLedgerId(long id) {
        sp.edit().putLong(KEY_LEDGER, id).apply();
    }

    /** 已补齐过的预设分类版本，见 {@code SeedData.SEED_VERSION} */
    public int seedVersion() {
        return sp.getInt("seed_version", 1);
    }

    public void setSeedVersion(int version) {
        sp.edit().putInt("seed_version", version).apply();
    }

    public boolean hideAmounts() {
        return sp.getBoolean(KEY_HIDE_AMOUNT, false);
    }

    public void setHideAmounts(boolean hide) {
        sp.edit().putBoolean(KEY_HIDE_AMOUNT, hide).apply();
    }

    /** 通知权限只在第一次进 App 时问一次 */
    public boolean notifyAsked() {
        return sp.getBoolean(KEY_NOTIFY_ASKED, false);
    }

    public void setNotifyAsked(boolean asked) {
        sp.edit().putBoolean(KEY_NOTIFY_ASKED, asked).apply();
    }

    /** 图片记账的通知开关，默认开 */
    public boolean imageRecordNotify() {
        return sp.getBoolean(KEY_NOTIFY_IMAGE_RECORD, true);
    }

    public void setImageRecordNotify(boolean enabled) {
        sp.edit().putBoolean(KEY_NOTIFY_IMAGE_RECORD, enabled).apply();
    }

    public int nightMode() {
        return sp.getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
    }

    public void setNightMode(int mode) {
        sp.edit().putInt(KEY_NIGHT_MODE, mode).apply();
    }

    public float fontScale() {
        return sp.getFloat(KEY_FONT_SCALE, 1f);
    }

    public void setFontScale(float scale) {
        sp.edit().putFloat(KEY_FONT_SCALE, scale).apply();
    }

    /** system / zh / en，默认跟随系统。 */
    public String language() {
        String value = sp.getString(KEY_LANGUAGE, L10n.SYSTEM);
        return value == null ? L10n.SYSTEM : value;
    }

    public void setLanguage(String language) {
        sp.edit().putString(KEY_LANGUAGE, language).apply();
    }

    public long defaultAccount(String kind) {
        return sp.getLong("expense".equals(kind) ? KEY_DEFAULT_ACCOUNT_EXPENSE : KEY_DEFAULT_ACCOUNT_INCOME, -1L);
    }

    public void setDefaultAccount(String kind, long accountId) {
        sp.edit().putLong("expense".equals(kind) ? KEY_DEFAULT_ACCOUNT_EXPENSE : KEY_DEFAULT_ACCOUNT_INCOME, accountId).apply();
    }

    // ---- AI 智能记账 / AI 助手配置 ----

    /**
     * 清空 AI 配置（地址、Key、模型、采样参数）与 AI 对话记录。
     * 只用裸 key 删除，不碰外观、语言、定期备份等其它设置。
     */
    public void clearAiData() {
        sp.edit()
                .remove(KEY_AI_BASE_URL)
                .remove(KEY_AI_API_KEY)
                .remove(KEY_AI_MODEL)
                .remove(KEY_AI_TEMPERATURE)
                .remove(KEY_AI_MAX_TOKENS)
                .remove(KEY_AI_FAST_MODE)
                .remove(KEY_AI_CHAT_LOG)
                .remove(KEY_AI_TEST_AT)
                .remove(KEY_AI_TEST_TEXT_OK)
                .remove(KEY_AI_TEST_VISION_OK)
                .remove(KEY_AI_TEST_DETAIL)
                .remove(KEY_AI_TEST_SIG)
                // 旧版本留下的两个键，一并清掉
                .remove("ai_provider")
                .remove("ai_name")
                .apply();
    }

    public String aiBaseUrl() {
        String value = sp.getString(KEY_AI_BASE_URL, "");
        return value == null ? "" : value;
    }

    public void setAiBaseUrl(String baseUrl) {
        sp.edit().putString(KEY_AI_BASE_URL, baseUrl).apply();
    }

    public String aiApiKey() {
        String value = sp.getString(KEY_AI_API_KEY, "");
        return value == null ? "" : value;
    }

    public void setAiApiKey(String key) {
        sp.edit().putString(KEY_AI_API_KEY, key).apply();
    }

    public String aiModel() {
        String value = sp.getString(KEY_AI_MODEL, "");
        return value == null ? "" : value;
    }

    public void setAiModel(String model) {
        sp.edit().putString(KEY_AI_MODEL, model).apply();
    }

    /** 关思考模式，默认开启：一句话记账和图片记账都只要一个短 JSON，思考只会拖慢 */
    public boolean aiFastMode() {
        return sp.getBoolean(KEY_AI_FAST_MODE, true);
    }

    public void setAiFastMode(boolean value) {
        sp.edit().putBoolean(KEY_AI_FAST_MODE, value).apply();
    }

    /** AI 助手的对话记录（JSON 数组字符串），随备份一起走 */
    public String aiChatLog() {
        String value = sp.getString(KEY_AI_CHAT_LOG, "");
        return value == null ? "" : value;
    }

    public void setAiChatLog(String json) {
        sp.edit().putString(KEY_AI_CHAT_LOG, json == null ? "" : json).apply();
    }

    public void clearAiChatLog() {
        sp.edit().remove(KEY_AI_CHAT_LOG).apply();
    }

    // ---- 在线模型测试结论（文本 / 识图） ----

    public long aiTestAt() {
        return sp.getLong(KEY_AI_TEST_AT, 0L);
    }

    public void setAiTestAt(long at) {
        sp.edit().putLong(KEY_AI_TEST_AT, at).apply();
    }

    public boolean aiTestTextOk() {
        return sp.getBoolean(KEY_AI_TEST_TEXT_OK, false);
    }

    public void setAiTestTextOk(boolean ok) {
        sp.edit().putBoolean(KEY_AI_TEST_TEXT_OK, ok).apply();
    }

    public boolean aiTestVisionOk() {
        return sp.getBoolean(KEY_AI_TEST_VISION_OK, false);
    }

    public void setAiTestVisionOk(boolean ok) {
        sp.edit().putBoolean(KEY_AI_TEST_VISION_OK, ok).apply();
    }

    public String aiTestDetail() {
        String value = sp.getString(KEY_AI_TEST_DETAIL, "");
        return value == null ? "" : value;
    }

    public void setAiTestDetail(String detail) {
        sp.edit().putString(KEY_AI_TEST_DETAIL, detail == null ? "" : detail).apply();
    }

    public String aiTestSig() {
        String value = sp.getString(KEY_AI_TEST_SIG, "");
        return value == null ? "" : value;
    }

    public void setAiTestSig(String sig) {
        sp.edit().putString(KEY_AI_TEST_SIG, sig == null ? "" : sig).apply();
    }

    // ---- 识别方式 ----

    /**
     * 当前档位。
     *
     * <p>新键优先；老用户只存过一个「本地规则解析」开关，开着的等价于「只用本地」
     * （当年这一档就是纯本地、无兜底），关着等价于「只用在线」。迁移只做一次，
     * 写新键时把老键删掉，之后就不必再判断。</p>
     */
    public AiMode aiMode() {
        int fallback = sp.getBoolean(KEY_ON_DEVICE_ENABLED, false)
                ? AiMode.LOCAL_ONLY.id()
                : AiMode.ONLINE_ONLY.id();
        return AiMode.fromId(sp.getInt(KEY_AI_MODE, fallback));
    }

    public void setAiMode(AiMode mode) {
        sp.edit()
                .putInt(KEY_AI_MODE, mode == null ? AiMode.ONLINE_ONLY.id() : mode.id())
                .remove(KEY_ON_DEVICE_ENABLED)
                .apply();
    }

    // ---- 定期备份 ----

    public boolean autoBackupEnabled() {
        return sp.getBoolean(KEY_AUTO_BACKUP_ENABLED, false) && !autoBackupTree().isEmpty();
    }

    public void setAutoBackupEnabled(boolean enabled) {
        sp.edit().putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled).apply();
    }

    /** 用户选定的备份目录（SAF tree URI 字符串）。 */
    public String autoBackupTree() {
        String value = sp.getString(KEY_AUTO_BACKUP_TREE, "");
        return value == null ? "" : value;
    }

    public void setAutoBackupTree(String treeUri) {
        sp.edit().putString(KEY_AUTO_BACKUP_TREE, treeUri == null ? "" : treeUri).apply();
    }

    public int autoBackupDays() {
        int days = sp.getInt(KEY_AUTO_BACKUP_DAYS, 7);
        return days < 1 ? 7 : days;
    }

    public void setAutoBackupDays(int days) {
        sp.edit().putInt(KEY_AUTO_BACKUP_DAYS, Math.max(1, days)).apply();
    }

    public long autoBackupLast() {
        return sp.getLong(KEY_AUTO_BACKUP_LAST, 0L);
    }

    public void setAutoBackupLast(long time) {
        sp.edit().putLong(KEY_AUTO_BACKUP_LAST, time).apply();
    }

    /** 最近一次「尝试」备份的时间（无论成功失败），用于弹窗里解释失败发生在什么时候。 */
    public long autoBackupLastTry() {
        return sp.getLong(KEY_AUTO_BACKUP_LAST_TRY, 0L);
    }

    public void setAutoBackupLastTry(long time) {
        sp.edit().putLong(KEY_AUTO_BACKUP_LAST_TRY, time).apply();
    }

    /** 最近一次失败的原因，空串表示上一条记录是成功。 */
    public String autoBackupError() {
        String value = sp.getString(KEY_AUTO_BACKUP_ERROR, "");
        return value == null ? "" : value;
    }

    public void setAutoBackupError(String error) {
        sp.edit().putString(KEY_AUTO_BACKUP_ERROR, error == null ? "" : error).apply();
    }

    /** 连续失败次数：0 表示上次成功，用于安排退避重试的间隔。 */
    public int autoBackupFails() {
        return Math.max(0, sp.getInt(KEY_AUTO_BACKUP_FAILS, 0));
    }

    public void setAutoBackupFails(int fails) {
        sp.edit().putInt(KEY_AUTO_BACKUP_FAILS, Math.max(0, fails)).apply();
    }

    /**
     * 本机事实/运行态、不该随备份包搬运的键：
     * 「上次备份」是这台设备上的事实，恢复进一个旧包只会把时间拨回过去，
     * 让弹窗显示一个并不存在的备份时间，并把下一次定期备份推迟一整个周期。
     */
    public static boolean isTransientKey(String key) {
        return KEY_AUTO_BACKUP_LAST.equals(key)
                || KEY_AUTO_BACKUP_LAST_TRY.equals(key)
                || KEY_AUTO_BACKUP_ERROR.equals(key)
                || KEY_AUTO_BACKUP_FAILS.equals(key);
    }

    /** 备份位置里最多保留几个备份包，默认 5 个；超出后删最旧的。 */
    public int autoBackupKeep() {
        int keep = sp.getInt(KEY_AUTO_BACKUP_KEEP, 5);
        return keep < 1 ? 5 : keep;
    }

    public void setAutoBackupKeep(int keep) {
        sp.edit().putInt(KEY_AUTO_BACKUP_KEEP, Math.max(1, keep)).apply();
    }

    // ---- 全量备份 / 恢复用到的整份设置快照 ----

    public java.util.Map<String, ?> all() {
        return sp.getAll();
    }

    /** 全量恢复：清空后按备份写入，使用 commit 保证重启前已经落盘。 */
    @android.annotation.SuppressLint("ApplySharedPref")
    public void replaceAll(java.util.Map<String, Object> values) {
        SharedPreferences.Editor editor = sp.edit().clear();
        for (java.util.Map.Entry<String, Object> entry : values.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value instanceof String) {
                editor.putString(key, (String) value);
            } else if (value instanceof Integer) {
                editor.putInt(key, (Integer) value);
            } else if (value instanceof Long) {
                editor.putLong(key, (Long) value);
            } else if (value instanceof Float) {
                editor.putFloat(key, (Float) value);
            } else if (value instanceof Boolean) {
                editor.putBoolean(key, (Boolean) value);
            }
        }
        editor.commit();
    }
}
