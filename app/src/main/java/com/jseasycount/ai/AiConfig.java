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

    public final String baseUrl;

    public final String apiKey;

    public final String model;

    public final float temperature;

    public final int maxTokens;

    private AiConfig(String baseUrl, String apiKey, String model,
                     float temperature, int maxTokens) {
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.temperature = temperature;
        this.maxTokens = maxTokens;
    }

    public static AiConfig load(Context context) {
        Prefs prefs = Prefs.get(context);
        return new AiConfig(trimUrl(prefs.aiBaseUrl()), prefs.aiApiKey().trim(),
                prefs.aiModel().trim(), prefs.aiTemperature(), prefs.aiMaxTokens());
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
