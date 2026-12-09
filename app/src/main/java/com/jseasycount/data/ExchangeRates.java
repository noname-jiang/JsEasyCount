/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 汇率联网获取。只用无需密钥的公共接口，按顺序尝试，全部失败就返回失败让界面提示。
 *
 * <p>接口返回的都是「1 人民币 = X 外币」，这里统一换算成「1 外币 = Y 人民币」，
 * 与 currencies 表的 rateToCny 对齐。</p>
 */
public final class ExchangeRates {

    private static final String[] RATE_ENDPOINTS = {
            "https://open.er-api.com/v6/latest/CNY",
            "https://api.frankfurter.app/latest?from=CNY",
    };

    private static final String NAMES_ENDPOINT = "https://api.frankfurter.app/currencies";

    /** 单个接口的等待上限；两个接口加起来最多 12 秒，避免按钮长时间转圈 */
    private static final int TIMEOUT_MS = 6000;

    public static final class Result {

        /** true 表示至少有一个接口成功返回 */
        public boolean ok;

        /** 币种代码 → 1 单位该币种折合人民币 */
        public final Map<String, Double> cnyPerUnit = new HashMap<>();

        public String error;
    }

    private ExchangeRates() {
    }

    /** 拉取以人民币为基准的汇率。必须在后台线程调用。 */
    public static Result fetchRates() {
        Result result = new Result();
        result.cnyPerUnit.put("CNY", 1.0);
        StringBuilder errors = new StringBuilder();
        for (String endpoint : RATE_ENDPOINTS) {
            try {
                String body = get(endpoint);
                JSONObject json = new JSONObject(body);
                JSONObject rates = json.optJSONObject("rates");
                if (rates == null) {
                    errors.append("rates empty; ");
                    continue;
                }
                boolean erApi = json.has("result");
                if (erApi && !"success".equals(json.optString("result"))) {
                    errors.append("result ").append(json.optString("result")).append("; ");
                    continue;
                }
                Iterator<String> keys = rates.keys();
                while (keys.hasNext()) {
                    String code = keys.next();
                    double foreignPerCny = rates.optDouble(code, 0);
                    if (code.isEmpty() || foreignPerCny <= 0) {
                        if (!"CNY".equals(code)) {
                            continue;
                        }
                        foreignPerCny = 1;
                    }
                    result.cnyPerUnit.put(code, 1.0 / foreignPerCny);
                }
                result.ok = true;
                result.error = null;
                return result;
            } catch (Exception e) {
                errors.append(e.getClass().getSimpleName()).append("; ");
            }
        }
        result.error = errors.length() == 0 ? "network" : errors.toString();
        return result;
    }

    /** 拉取接口支持的币种英文名称，用于添加币种时联网搜索。失败返回空表。 */
    public static Map<String, String> fetchNames() {
        Map<String, String> names = new HashMap<>();
        try {
            JSONObject json = new JSONObject(get(NAMES_ENDPOINT));
            Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                String code = keys.next();
                String name = json.optString(code);
                if (!code.isEmpty() && !name.isEmpty()) {
                    names.put(code, name);
                }
            }
        } catch (Exception ignored) {
            // 搜索失败不致命：本地词库仍可给出候选
        }
        return names;
    }

    private static String get(String endpoint) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "JsEasyCount/Android");
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }
            StringBuilder text = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    connection.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    text.append(line);
                }
            }
            return text.toString();
        } finally {
            connection.disconnect();
        }
    }
}
