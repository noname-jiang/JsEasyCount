/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;

import com.jseasycount.util.Prefs;

/**
 * 当前生效的 AI 配置快照。设置页保存后重新读取即可。
 * 不内置服务商预设：地址、密钥、模型全部来自用户填写。
 */
public final class AiConfig {

    /** 用户可填的三项：地址、Key、模型名 */
    public final String baseUrl;

    public final String apiKey;

    public final String model;

    /**
     * 记账只要一个短 JSON：温度钉死 0，同一张图每次出来的结果一致。
     * 这类参数不开放给用户填——填高了只会让字段乱跳，对速度也没帮助。
     */
    public final float temperature = 0f;

    /**
     * 单次回复上限。够放一个 JSON 或一段短回复；模型答完就停，
     * 给得宽不会拖慢速度，倒是能避免长回复被截断。
     */
    public final int maxTokens = 800;

    /** 关思考模式：请求体带上各家的「别思考」字段，识别任务不用等模型推理一遍 */
    public final boolean fastMode;

    private AiConfig(String baseUrl, String apiKey, String model, boolean fastMode) {
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.fastMode = fastMode;
    }

    public static AiConfig load(Context context) {
        Prefs prefs = Prefs.get(context);
        return new AiConfig(trimUrl(prefs.aiBaseUrl()), prefs.aiApiKey().trim(),
                prefs.aiModel().trim(), prefs.aiFastMode());
    }

    /** 去掉末尾斜杠，避免拼出 //chat/completions */
    private static String trimUrl(String url) {
        String value = url == null ? "" : url.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    public boolean configured() {
        return !baseUrl.isEmpty() && !apiKey.isEmpty() && !model.isEmpty();
    }

    /** 完整接口地址；用户如果直接把 /chat/completions 抄进 baseUrl 也能用 */
    public String endpoint() {
        if (baseUrl.endsWith("/chat/completions")) {
            return baseUrl;
        }
        return baseUrl + "/chat/completions";
    }
}
