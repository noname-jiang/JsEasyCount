/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;

import com.jseasycount.util.Prefs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 助手对话记录的本地持久化。
 * 只存 role/content 两类纯文本消息，跟其它设置一起放在 SharedPreferences，
 * 因此全量备份、全量恢复、清空数据都会自然覆盖到它。
 */
public final class AiChatStore {

    /** 只留最近若干条，避免历史越滚越大撑爆设置文件 */
    private static final int MAX_MESSAGES = 60;

    private AiChatStore() {
    }

    public static List<JSONObject> load(Context context) {
        List<JSONObject> history = new ArrayList<>();
        String raw = Prefs.get(context).aiChatLog();
        if (raw.isEmpty()) {
            return history;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String role = item.optString("role", "");
                String content = item.optString("content", "");
                if (role.isEmpty() || content.isEmpty()) {
                    continue;
                }
                history.add(item);
            }
        } catch (Exception ignored) {
            // 记录损坏就当没有历史，不影响新对话
        }
        return history;
    }

    public static void save(Context context, List<JSONObject> history) {
        JSONArray array = new JSONArray();
        int start = Math.max(0, history.size() - MAX_MESSAGES);
        for (int i = start; i < history.size(); i++) {
            JSONObject item = history.get(i);
            if (item == null) {
                continue;
            }
            JSONObject slim = new JSONObject();
            try {
                slim.put("role", item.optString("role", ""));
                slim.put("content", item.optString("content", ""));
            } catch (Exception ignored) {
                continue;
            }
            array.put(slim);
        }
        Prefs.get(context).setAiChatLog(array.toString());
    }

    public static void clear(Context context) {
        Prefs.get(context).clearAiChatLog();
    }
}
