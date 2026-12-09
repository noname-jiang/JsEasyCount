/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;

import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.util.L10n;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * AI 助手的一次对话：模型可以连续调用工具，最多 5 轮，最终把自然语言回答返回给界面。
 * 只把「用户/助手」的文本留在历史里，system 与 tool 消息每次重新拼装。
 */
public final class AiAgent {

    private static final int MAX_ROUNDS = 5;

    public interface Listener {

        /** 模型决定调用某个工具时回调，用于界面显示「正在执行…」 */
        void onTool(String toolName);
    }

    private final Context context;

    private final AiClient client = new AiClient();

    private final AiTools tools;

    public AiAgent(Context context) {
        this.context = context.getApplicationContext();
        this.tools = new AiTools(context);
    }

    /**
     * 跑完一轮完整对话（可能包含多次工具调用），返回最终自然语言回复。
     * history 为纯文本对话历史（role/content），方法内部会拼接 system 与工具消息。
     */
    public String run(List<JSONObject> history, Listener listener) throws AiClient.AiException {
        AiConfig config = AiConfig.load(context);
        if (!config.configured()) {
            throw new AiClient.AiException("AI_NOT_CONFIGURED");
        }
        List<JSONObject> payload = new ArrayList<>();
        payload.add(systemMessage());
        payload.addAll(history);

        JSONArray definitions = AiTools.definitions();
        String lastContent = "";
        for (int round = 0; round < MAX_ROUNDS; round++) {
            AiClient.Reply reply = client.chat(config, payload, definitions);
            lastContent = reply.content == null ? "" : reply.content.trim();
            if (!reply.hasToolCalls()) {
                return lastContent;
            }
            payload.add(assistantToolCallMessage(reply));
            for (AiClient.ToolCall call : reply.toolCalls) {
                if (listener != null) {
                    listener.onTool(call.name);
                }
                String result = tools.execute(call.name, call.arguments);
                JSONObject toolMessage = new JSONObject();
                try {
                    toolMessage.put("role", "tool");
                    toolMessage.put("tool_call_id", call.id);
                    toolMessage.put("content", result);
                } catch (JSONException ignored) {
                    // 不会失败
                }
                payload.add(toolMessage);
            }
        }
        return lastContent.isEmpty() ? L10n.s(com.jseasycount.R.string.ai_thinking) : lastContent;
    }

    private JSONObject systemMessage() {
        Ledger ledger = new LedgerRepository().first();
        String today = new SimpleDateFormat("yyyy-MM-dd EEEE HH:mm:ss", Locale.US).format(new Date());
        boolean chinese = "zh".equals(L10n.locale().getLanguage());
        StringBuilder builder = new StringBuilder();
        builder.append("You are the built-in assistant of JsEasyCount, a personal finance app.\n");
        builder.append("Today is ").append(today).append(".\n");
        if (ledger != null) {
            builder.append("Current ledger: ").append(ledger.name).append(" (")
                    .append(ledger.currency).append(").\n");
        }
        builder.append("You can call tools to read or modify the app's data: summaries, transactions, categories, ")
                .append("accounts, tags, budgets, currencies, and you can navigate the UI with open_screen.\n");
        builder.append("Guidelines:\n");
        builder.append("1. Always use tools to get real numbers; never invent data.\n");
        builder.append("2. Ledger totals use the ledger's currency, but a transaction may use a different one. ")
                .append("When the user mentions a currency (USD/美元, EUR/欧元, JPY/日元, HKD/港元, AUD/澳元...), ")
                .append("pass it as currency; otherwise the ledger currency applies. Format money with its symbol.\n");
        builder.append("3. When the user asks to record something, call add_transaction directly and resolve ")
                .append("date/time from relative words (昨天, 上周五, 上午/下午/晚上, 点半) and tags from existing tags.\n");
        builder.append("4. Keep answers short and concrete; list at most 5 rows unless asked for more.\n");
        builder.append("5. If a tool returns an error, explain it briefly and suggest what to fix.\n");
        builder.append("6. Reply in ").append(chinese ? "Simplified Chinese" : "English").append(".\n");
        return AiClient.message("system", builder.toString());
    }

    private JSONObject assistantToolCallMessage(AiClient.Reply reply) {
        JSONObject message = new JSONObject();
        JSONArray calls = new JSONArray();
        try {
            for (AiClient.ToolCall call : reply.toolCalls) {
                JSONObject function = new JSONObject();
                function.put("name", call.name);
                function.put("arguments", call.arguments == null || call.arguments.isEmpty()
                        ? "{}" : call.arguments);
                JSONObject item = new JSONObject();
                item.put("id", call.id);
                item.put("type", "function");
                item.put("function", function);
                calls.put(item);
            }
            message.put("role", "assistant");
            message.put("content", reply.content == null ? "" : reply.content);
            message.put("tool_calls", calls);
        } catch (JSONException ignored) {
            // 不会失败
        }
        return message;
    }
}
