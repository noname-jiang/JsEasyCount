/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 极简 OpenAI 兼容客户端：只实现 /chat/completions（含 function calling）。
 * 不引入 OkHttp，HTTP 用 HttpURLConnection，JSON 用系统自带 org.json，
 * 保证 APK 体积不因 AI 功能明显变大。
 */
public final class AiClient {

    private static final int CONNECT_TIMEOUT_MS = 15000;

    private static final int READ_TIMEOUT_MS = 90000;

    /** 单次对话中的一条工具调用 */
    public static final class ToolCall {

        public String id;

        public String name;

        public String arguments;
    }

    /** 模型回复：要么是正文，要么是要调用的工具 */
    public static final class Reply {

        public String content = "";

        public final List<ToolCall> toolCalls = new ArrayList<>();

        public boolean hasToolCalls() {
            return !toolCalls.isEmpty();
        }
    }

    /** 统一的可读错误：直接展示给用户 */
    public static class AiException extends Exception {

        public AiException(String message) {
            super(message);
        }
    }

    public static JSONObject message(String role, String content) {
        JSONObject object = new JSONObject();
        try {
            object.put("role", role);
            object.put("content", content == null ? "" : content);
        } catch (JSONException ignored) {
            // org.json 不会在 put(String,String) 上抛异常
        }
        return object;
    }

    public Reply chat(AiConfig config, List<JSONObject> messages, JSONArray tools) throws AiException {
        if (!config.configured()) {
            throw new AiException("AI_NOT_CONFIGURED");
        }
        JSONObject body = new JSONObject();
        try {
            body.put("model", config.model);
            body.put("messages", new JSONArray(messages));
            body.put("temperature", config.temperature);
            body.put("max_tokens", config.maxTokens);
            body.put("stream", false);
            if (tools != null && tools.length() > 0) {
                body.put("tools", tools);
                body.put("tool_choice", "auto");
            }
        } catch (JSONException e) {
            throw new AiException("请求参数构造失败：" + e.getMessage());
        }

        HttpURLConnection connection = null;
        try {
            URL url = new URL(config.endpoint());
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Authorization", "Bearer " + config.apiKey);

            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload);
                out.flush();
            }

            int code = connection.getResponseCode();
            String text = read(code >= 200 && code < 300
                    ? connection.getInputStream() : connection.getErrorStream());
            if (code < 200 || code >= 300) {
                throw new AiException(explainHttpError(code, text));
            }
            return parse(text);
        } catch (AiException e) {
            throw e;
        } catch (UnknownHostException e) {
            throw new AiException("无法解析接口地址，请检查网络或 Base URL");
        } catch (SocketTimeoutException e) {
            throw new AiException("请求超时，请检查网络后重试");
        } catch (IOException e) {
            throw new AiException("网络请求失败：" + e.getMessage());
        } catch (JSONException e) {
            throw new AiException("返回内容解析失败：" + e.getMessage());
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private Reply parse(String text) throws JSONException, AiException {
        JSONObject root = new JSONObject(text);
        if (!root.has("choices")) {
            // 部分服务商把错误塞在 200 里
            String message = root.optString("message", text);
            throw new AiException("服务返回异常：" + message);
        }
        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new AiException("服务没有返回内容");
        }
        JSONObject message = choices.getJSONObject(0).optJSONObject("message");
        if (message == null) {
            throw new AiException("服务返回内容为空");
        }
        Reply reply = new Reply();
        reply.content = message.optString("content", "");
        JSONArray calls = message.optJSONArray("tool_calls");
        if (calls != null) {
            for (int i = 0; i < calls.length(); i++) {
                JSONObject call = calls.optJSONObject(i);
                if (call == null) {
                    continue;
                }
                JSONObject function = call.optJSONObject("function");
                if (function == null) {
                    continue;
                }
                ToolCall toolCall = new ToolCall();
                toolCall.id = call.optString("id", "call_" + i);
                toolCall.name = function.optString("name", "");
                toolCall.arguments = function.optString("arguments", "{}");
                if (!toolCall.name.isEmpty()) {
                    reply.toolCalls.add(toolCall);
                }
            }
        }
        return reply;
    }

    private String read(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
        }
        return builder.toString();
    }

    /** HTTP 状态码 + 服务商错误体 → 用户能看懂的一句话 */
    private String explainHttpError(int code, String body) {
        String detail = "";
        try {
            JSONObject root = new JSONObject(body);
            JSONObject error = root.optJSONObject("error");
            if (error != null) {
                detail = error.optString("message", "");
            } else {
                detail = root.optString("message", "");
            }
        } catch (JSONException ignored) {
            detail = body.length() > 200 ? body.substring(0, 200) : body;
        }
        String prefix;
        switch (code) {
            case 400:
                prefix = "请求被拒绝（400），请检查模型名称";
                break;
            case 401:
                prefix = "API Key 无效或已过期（401）";
                break;
            case 402:
                prefix = "账户余额不足（402）";
                break;
            case 403:
                prefix = "没有访问权限（403），请确认 Key 与模型";
                break;
            case 404:
                prefix = "接口地址或模型不存在（404），请检查 Base URL";
                break;
            case 429:
                prefix = "请求过于频繁或超出额度（429），请稍后再试";
                break;
            case 500:
            case 502:
            case 503:
            case 504:
                prefix = "服务商暂时不可用（" + code + "），请稍后再试";
                break;
            default:
                prefix = "请求失败（" + code + "）";
                break;
        }
        return detail.isEmpty() ? prefix : prefix + "：" + detail;
    }
}
