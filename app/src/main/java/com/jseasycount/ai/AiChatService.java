/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;

import org.json.JSONObject;

import java.util.List;

/**
 * AI 助手的对话分派：把「识别方式」四档翻译成「这次问本地规则还是在线模型」。
 *
 * <p>和一句话记账同一套规则，只是失败时的手感不同：一句话记账没解析出来要报错，
 * 对话则可以顺着档位往下退一步再试。附件（图片 / 文本文件）只有在线模型能吃，
 * 所以带附件时直接压到在线，本地规则不参与。</p>
 */
public final class AiChatService {

    private final Context context;

    public AiChatService(Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * @param forceOnline 本轮带了附件，只能走在线（本地规则不读文件）
     * @throws AiClient.AiException 两档都顶不住时抛出，由界面转成一句提示
     */
    public String run(List<JSONObject> history, AiAgent.Listener listener, boolean forceOnline)
            throws AiClient.AiException {
        AiMode mode = AiMode.of(context);
        if (forceOnline) {
            if (mode == AiMode.LOCAL_ONLY) {
                throw new AiClient.AiException("LOCAL_ONLY_ATTACH");
            }
            return online(history, listener);
        }
        switch (mode) {
            case LOCAL_ONLY:
                return new LocalAgent(context).run(history, listener);
            case ONLINE_ONLY:
                return online(history, listener);
            case LOCAL_FIRST: {
                LocalAgent local = new LocalAgent(context);
                String answer = local.tryRun(history, listener);
                if (answer != null) {
                    return answer;
                }
                if (!AiConfig.load(context).configured()) {
                    // 本地接不住、在线也没配：照实说本地只认哪几件事
                    return local.unhandled();
                }
                return online(history, listener);
            }
            case ONLINE_FIRST:
            default: {
                AiClient.AiException onlineError = null;
                try {
                    return online(history, listener);
                } catch (AiClient.AiException e) {
                    // 没网、超时、Key 失效都算「在线顶不住」，退到本机规则再答一次
                    onlineError = e;
                    android.util.Log.d("JsSpeed", "chat online failed: " + e.getMessage());
                }
                String answer = new LocalAgent(context).tryRun(history, listener);
                if (answer != null) {
                    return answer;
                }
                throw onlineError;
            }
        }
    }

    private String online(List<JSONObject> history, AiAgent.Listener listener)
            throws AiClient.AiException {
        return new AiAgent(context).run(history, listener);
    }
}