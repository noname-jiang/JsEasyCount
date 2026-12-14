/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;

import androidx.annotation.Nullable;

import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Currency;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.repo.AccountRepository;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.data.repo.CurrencyRepository;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.TagRepository;
import com.jseasycount.domain.Currencies;
import com.jseasycount.domain.Money;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.L10n;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/**
 * 本地规则的对话执行器：只要本轮落到本地（{@link AiMode#LOCAL_ONLY}，或优先档里在线顶不住），
 * 回答就完全在本机生成，不发请求。
 *
 * <p>它不加载任何模型权重，而是用一套确定性规则把用户的句子映射到
 * 与在线模型相同的工具集（{@link AiTools}）：查汇总、列流水、查/设预算、列分类账户标签、
 * 记账、跳页面，另带一个本地算式求值。好处是完全离线、结果可预期；代价是只认这些意图，
 * 其它话题由 {@link #tryRun} 返回 null 交给上层决定是否转在线，而不是硬编一个答案。</p>
 */
public final class LocalAgent {

    private final Context context;

    private final AiTools tools;

    private final QuickRecordService records;

    private final boolean chinese = "zh".equals(L10n.locale().getLanguage());

    public LocalAgent(Context context) {
        this.context = context.getApplicationContext();
        this.tools = new AiTools(context);
        this.records = new QuickRecordService(context);
    }

    /** 与 {@link AiAgent#run} 对齐：给一段对话历史，返回一句可以直接显示的回复 */
    public String run(List<JSONObject> history, AiAgent.Listener listener) {
        String handled = tryRun(history, listener);
        return handled == null ? unhandled() : handled;
    }

    /**
     * 「本地优先 / 在线优先」两档里用：接得住就返回回复，接不住返回 null。
     *
     * <p>null 与「返回一句能力边界说明」是两件事：前者表示本地规则压根不认识这句话，
     * 换在线模型可能就明白了；后者表示规则已经答了（哪怕答得不全），再转在线只会得到重复答案。</p>
     */
    @Nullable
    public String tryRun(List<JSONObject> history, AiAgent.Listener listener) {
        try {
            return answer(lastUserText(history), listener);
        } catch (Exception e) {
            return t("本地规则处理出错：" + describe(e), "Local rule error: " + describe(e));
        }
    }

    /** 本地规则接不住时的那句话，措辞与以前保持一致 */
    public String unhandled() {
        return t("本地规则只认记账、查账、预算、分类账户标签这几件事，这句我理解不了。"
                        + "\n换个说法试试，比如「昨天打车 35 微信」「上个月支出多少」。",
                "Local rules handle entry, lookups, budgets and category/account/tag lists. "
                        + "I can't understand this sentence.");
    }

    /** @return 一句回复；本地规则接不住时为 null */
    @Nullable
    private String answer(String text, AiAgent.Listener listener) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            return capability();
        }
        if (isMath(t)) {
            try {
                return t("= ", "= ") + number(evaluate(t));
            } catch (Exception ignored) {
                // 不是合法算式，继续往下按意图处理
            }
        }
        String lower = t.toLowerCase(Locale.ROOT);
        if (greeting(lower)) {
            return t("你好，我在。可以说「午饭 20」「这个月花了多少」「预算还剩多少」「打开分析」。",
                    "Hi. Try “lunch 20”, “how much did I spend this month”, “budget left”, or “open analysis”.");
        }
        if (t.contains("能做什么") || t.contains("怎么用") || t.contains("帮助")
                || lower.contains("help") || lower.contains("what can you do")) {
            return capability();
        }
        if (t.contains("预算") || lower.contains("budget")) {
            return budget(t, listener);
        }
        if (record(t)) {
            return record(t, listener);
        }
        if (summary(t, lower)) {
            return summary(t, listener);
        }
        if (listTx(t, lower)) {
            return transactions(t, listener);
        }
        if (t.contains("分类") || lower.contains("categor")) {
            return categories(t);
        }
        if (t.contains("标签") || lower.contains("tag")) {
            return tagsText();
        }
        if (t.contains("币种") || t.contains("汇率") || lower.contains("currenc")
                || lower.contains("exchange")) {
            return currenciesText();
        }
        if (t.contains("账户") || lower.contains("account")) {
            return accountsText();
        }
        if (t.contains("账本") || lower.contains("ledger") || lower.contains("book")) {
            return ledgersText();
        }
        if (t.contains("打开") || t.contains("跳转") || t.contains("看看") || lower.contains("open")) {
            return open(t, listener);
        }
        // 接不住：交给调用方决定是照这个文案回一句，还是转给在线模型
        return null;
    }

    // ---- 意图判定 ----

    private boolean greeting(String lower) {
        return lower.startsWith("你好") || lower.equals("hi") || lower.equals("hello")
                || lower.startsWith("在吗") || lower.contains("谢谢");
    }

    /** 只由数字、空格、运算符和括号组成，且真的含运算符，才当算式算 */
    private boolean isMath(String text) {
        String value = text.replace('＋', '+').replace('－', '-').replace('×', '*')
                .replace('÷', '/').replace('＝', '=').replace(" ", "");
        if (value.endsWith("=")) {
            value = value.substring(0, value.length() - 1);
        }
        if (value.isEmpty()) {
            return false;
        }
        if (!value.matches("[0-9+\\-*/().]+")) {
            return false;
        }
        return value.matches(".*[+\\-*/].*");
    }

    private boolean record(String text) {
        double amount = LocalQuickParser.amount(text);
        if (amount <= 0) {
            return false;
        }
        if (text.contains("多少") || text.contains("几笔") || text.contains("明细")
                || text.contains("统计") || text.contains("预算是")) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        String[] verbs = {"记", "买了", "买", "花了", "花", "付", "消费", "充", "交", "吃", "喝",
                "打车", "收入", "收到", "工资", "报销", "退", "spent", "paid", "buy"};
        for (String verb : verbs) {
            if (text.contains(verb) || lower.contains(verb)) {
                return true;
            }
        }
        return false;
    }

    private boolean summary(String text, String lower) {
        String[] keys = {"支出", "收入", "结余", "花销", "花费", "收支", "汇总", "统计", "账单", "多少"};
        for (String key : keys) {
            if (text.contains(key)) {
                return true;
            }
        }
        return lower.contains("summary") || lower.contains("how much") || lower.contains("spend");
    }

    private boolean listTx(String text, String lower) {
        String[] keys = {"明细", "流水", "最近", "几笔", "记录", "清单", "买了什么"};
        for (String key : keys) {
            if (text.contains(key)) {
                return true;
            }
        }
        return lower.contains("transactions") || lower.contains("recent");
    }

    /** 从「今天/昨天/本周/上个月/今年」这样的说法里挑时间范围，默认本月 */
    private String period(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (text.contains("今天") || text.contains("今日") || lower.contains("today")) {
            return "today";
        }
        if (text.contains("昨天") || text.contains("昨日") || lower.contains("yesterday")) {
            return "yesterday";
        }
        if (text.contains("本周") || text.contains("这周") || text.contains("最近一周")
                || text.contains("最近7天")) {
            return "week";
        }
        if (text.contains("上个月") || text.contains("上月")) {
            return "last_month";
        }
        if (text.contains("今年") || text.contains("全年") || text.contains("这一年")) {
            return "year";
        }
        if (text.contains("所有") || text.contains("全部") || text.contains("一共")) {
            return "all";
        }
        return "month";
    }

    // ---- 各意图的回答 ----

    private String record(String text, AiAgent.Listener listener) {
        try {
            if (listener != null) {
                listener.onTool("add_transaction");
            }
            QuickRecordService.Draft draft = records.fromJson(
                    LocalQuickParser.parse(context, text), text);
            if (draft.amountCents <= 0) {
                return t("没听出金额，说「午饭 20」这样就行。", "No amount found — try “lunch 20”.");
            }
            records.save(draft, draft.tagIds);
            UiState.bumpData();
            String category = draft.categoryName == null || draft.categoryName.isEmpty()
                    ? t("其他", "Other") : draft.categoryName;
            String ledger = draft.ledgerName == null || draft.ledgerName.isEmpty()
                    ? t("当前账本", "current ledger") : draft.ledgerName;
            return t("已记账：", "Recorded: ")
                    + Money.signed(draft.amountCents, draft.currency, draft.type)
                    + " · " + category + " · " + ledger;
        } catch (Exception e) {
            return t("没记上：", "Not saved: ") + describe(e);
        }
    }

    private String summary(String text, AiAgent.Listener listener) {
        if (listener != null) {
            listener.onTool("get_summary");
        }
        JSONObject args = args("period", period(text));
        JSONObject data = parse(tools.execute("get_summary", args.toString()));
        if (data == null || data.has("error")) {
            return t("查不到汇总：", "Lookup failed: ") + (data == null ? "" : data.optString("error"));
        }
        String currency = data.optString("currency", "CNY");
        StringBuilder builder = new StringBuilder();
        builder.append(data.optString("range", "")).append(" · ").append(data.optString("ledger", ""));
        builder.append('\n').append(t("支出 ", "Expense ")).append(symbol(currency)).append(data.optString("expense"));
        builder.append(" · ").append(t("收入 ", "Income ")).append(symbol(currency)).append(data.optString("income"));
        builder.append(" · ").append(t("结余 ", "Balance ")).append(signedBalance(currency, data.optString("balance")));
        builder.append('\n').append(t("共 " + data.optInt("records") + " 笔", data.optInt("records") + " records"));
        JSONObject budget = data.optJSONObject("budget_this_month");
        if (budget != null && budget.optBoolean("exists")) {
            builder.append('\n').append(t("本月预算 ", "Budget ")).append(symbol(currency))
                    .append(budget.optString("total"))
                    .append(t("，已用 ", ", used ")).append(symbol(currency)).append(budget.optString("used"))
                    .append(t("，剩余 ", ", left ")).append(symbol(currency)).append(budget.optString("remaining"));
        }
        return builder.toString();
    }

    private String transactions(String text, AiAgent.Listener listener) {
        if (listener != null) {
            listener.onTool("list_transactions");
        }
        String type = text.contains("收入") ? "income" : (text.contains("支出") ? "expense" : "all");
        JSONObject args = args("period", period(text), "type", type, "limit", 10);
        JSONObject data = parse(tools.execute("list_transactions", args.toString()));
        if (data == null || data.has("error")) {
            return t("查不到流水：", "Lookup failed: ") + (data == null ? "" : data.optString("error"));
        }
        JSONArray items = data.optJSONArray("items");
        String range = data.optString("range", "");
        if (items == null || items.length() == 0) {
            return t(range + "没有找到流水", "No records in " + range);
        }
        StringBuilder builder = new StringBuilder();
        builder.append(t(range + " 共 " + items.length() + " 笔", items.length() + " records in " + range));
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            String sign = "income".equals(item.optString("type")) ? "+" : "-";
            builder.append('\n').append("· ").append(item.optString("date")).append("  ")
                    .append(item.optString("category").isEmpty() ? t("未分类", "uncategorised") : item.optString("category"));
            String note = item.optString("note");
            if (!note.isEmpty()) {
                builder.append(" · ").append(note);
            }
            builder.append("  ").append(sign).append(symbol("CNY")).append(item.optString("amount"));
        }
        return builder.toString();
    }

    private String budget(String text, AiAgent.Listener listener) {
        double amount = LocalQuickParser.amount(text);
        boolean write = amount > 0 && (text.contains("设置") || text.contains("设成")
                || text.contains("改成") || text.contains("调到") || text.contains("设"));
        if (write) {
            if (listener != null) {
                listener.onTool("set_budget");
            }
            JSONObject args = args("amount", amount);
            JSONObject data = parse(tools.execute("set_budget", args.toString()));
            if (data == null || data.has("error")) {
                return t("预算没设上：", "Budget not saved: ")
                        + (data == null ? "" : data.optString("error"));
            }
            return t("已把 " + data.optString("month") + " 的预算设为 ",
                    "Budget for " + data.optString("month") + " set to ")
                    + symbol("CNY") + data.optString("amount");
        }
        if (listener != null) {
            listener.onTool("get_budget");
        }
        JSONObject data = parse(tools.execute("get_budget", args().toString()));
        if (data == null || data.has("error")) {
            return t("查不到预算：", "Budget lookup failed: ")
                    + (data == null ? "" : data.optString("error"));
        }
        if (!data.optBoolean("exists")) {
            return t(data.optString("month") + " 还没有设置预算，可以说「预算设置 3000」。",
                    "No budget set for " + data.optString("month") + ". Try “set budget 3000”.");
        }
        return data.optString("month") + t(" 预算 ", " budget ")
                + symbol("CNY") + data.optString("total")
                + t("，已用 ", ", used ") + symbol("CNY") + data.optString("used")
                + t("（" + data.optInt("percent") + "%），剩余 ", " (" + data.optInt("percent") + "%), left ")
                + symbol("CNY") + data.optString("remaining");
    }

    private String categories(String text) {
        String kind = text.contains("收入") ? "income" : "expense";
        List<Category> all = new CategoryRepository().byKind(kind);
        if (all.isEmpty()) {
            return t("还没有分类。", "No categories yet.");
        }
        StringBuilder builder = new StringBuilder();
        builder.append(t("支出分类：", "Expense categories: "));
        if ("income".equals(kind)) {
            builder.setLength(0);
            builder.append(t("收入分类：", "Income categories: "));
        }
        String parent = "";
        int count = 0;
        for (Category category : all) {
            if (category.parentId == null) {
                if (count > 0) {
                    builder.append('\n');
                }
                builder.append("· ").append(category.name);
                parent = category.name;
            } else {
                builder.append("（").append(category.name).append("）");
            }
            count++;
        }
        return builder.toString();
    }

    private String tagsText() {
        List<Tag> tags = new TagRepository().all();
        if (tags.isEmpty()) {
            return t("还没有标签。", "No tags yet.");
        }
        StringBuilder builder = new StringBuilder(t("标签：", "Tags: "));
        for (int i = 0; i < tags.size(); i++) {
            if (i > 0) {
                builder.append("、");
            }
            builder.append(tags.get(i).name);
        }
        return builder.toString();
    }

    private String currenciesText() {
        List<Currency> currencies = new CurrencyRepository().all();
        if (currencies.isEmpty()) {
            return t("还没有币种。", "No currencies yet.");
        }
        StringBuilder builder = new StringBuilder(t("币种（1 单位 ≈ 人民币）：", "Currencies (1 unit ≈ CNY): "));
        for (Currency currency : currencies) {
            builder.append('\n').append("· ").append(currency.name)
                    .append(' ').append(Currencies.symbol(currency.code))
                    .append(" · ").append(String.format(Locale.US, "%.2f", currency.rateToCny));
        }
        return builder.toString();
    }

    private String accountsText() {
        StringBuilder builder = new StringBuilder(t("账户：", "Accounts: "));
        List<Account> accounts = new AccountRepository().visible();
        AccountRepository repo = new AccountRepository();
        for (int i = 0; i < accounts.size(); i++) {
            Account account = accounts.get(i);
            builder.append('\n').append("· ").append(account.name).append("  ")
                    .append(Money.format(repo.balance(account), "CNY"));
        }
        return builder.toString();
    }

    private String ledgersText() {
        List<Ledger> ledgers = new LedgerRepository().all();
        StringBuilder builder = new StringBuilder(t("账本：", "Ledgers: "));
        for (int i = 0; i < ledgers.size(); i++) {
            if (i > 0) {
                builder.append("、");
            }
            builder.append(ledgers.get(i).name);
        }
        return builder.toString();
    }

    private String open(String text, AiAgent.Listener listener) {
        String screen = "records";
        if (text.contains("分析") || text.contains("统计")) {
            screen = "analysis";
        } else if (text.contains("预算")) {
            screen = "budget";
        } else if (text.contains("设置") || text.contains("我的")) {
            screen = "me";
        } else if (text.contains("分类")) {
            screen = "categories";
        } else if (text.contains("标签")) {
            screen = "tags";
        }
        if (listener != null) {
            listener.onTool("open_screen");
        }
        tools.execute("open_screen", args("screen", screen).toString());
        return t("已经帮你打开了。", "Opened for you.");
    }

    private String capability() {
        if (chinese) {
            return "本地规则：完全在本机处理，不联网。可以做这些事——\n"
                    + "· 记账：「昨天晚上8点半打车 35 美元 #出差」「午饭 20」\n"
                    + "· 查账：「这个月花了多少」「最近 5 笔」\n"
                    + "· 预算：「预算还剩多少」「预算设置 3000」\n"
                    + "· 列表：「有哪些分类」「账户余额」「币种汇率」\n"
                    + "· 算式：「(120-35)*0.8」\n"
                    + "闲聊和复杂推理目前理解不了，那部分需要在线模型或后续接入模型权重。";
        }
        return "Local rules: everything runs on this phone, no network. I can do:\n"
                + "· record: “taxi 35 USD yesterday 8:30pm”, “lunch 20”\n"
                + "· look up: “how much did I spend this month”, “last 5 records”\n"
                + "· budget: “budget left”, “set budget 3000”\n"
                + "· lists: “categories”, “account balances”, “currency rates”\n"
                + "· arithmetic: “(120-35)*0.8”\n"
                + "Free-form chat and reasoning need the online model or the real weights.";
    }

    // ---- 工具函数 ----

    private static String lastUserText(List<JSONObject> history) {
        if (history == null) {
            return "";
        }
        for (int i = history.size() - 1; i >= 0; i--) {
            JSONObject item = history.get(i);
            if (item != null && "user".equals(item.optString("role"))) {
                return item.optString("content");
            }
        }
        return "";
    }

    private static JSONObject json() {
        return new JSONObject();
    }

    /** 拼工具参数：键值成对传入，JSONException 不可能发生，这里直接吞掉 */
    private static JSONObject args(Object... pairs) {
        JSONObject object = new JSONObject();
        try {
            for (int i = 0; i + 1 < pairs.length; i += 2) {
                object.put(String.valueOf(pairs[i]), pairs[i + 1]);
            }
        } catch (Exception ignored) {
            // 键值都是常量，不会失败
        }
        return object;
    }

    private static JSONObject parse(String raw) {
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            return null;
        }
    }

    private static String symbol(String currency) {
        return Money.symbol(currency);
    }

    private static String signedBalance(String currency, String balance) {
        String value = balance == null ? "0.00" : balance;
        if (value.startsWith("-")) {
            return "-" + Money.symbol(currency) + value.substring(1);
        }
        return "+" + Money.symbol(currency) + value;
    }

    private String t(String zh, String en) {
        return chinese ? zh : en;
    }

    private static String describe(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static String number(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-9) {
            return String.valueOf((long) Math.rint(value));
        }
        return String.format(Locale.US, "%.4f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    // ---- 算式：只有四则运算和括号，不引入脚本引擎 ----

    private static double evaluate(String expression) {
        String value = expression.replace('＋', '+').replace('－', '-')
                .replace('×', '*').replace('÷', '/').replace(" ", "");
        if (value.endsWith("=")) {
            value = value.substring(0, value.length() - 1);
        }
        return new MathParser(value).parse();
    }

    private static final class MathParser {

        private final String text;

        private int index;

        MathParser(String text) {
            this.text = text;
        }

        double parse() {
            double value = expression();
            skip();
            if (index < text.length()) {
                throw new IllegalArgumentException("bad expression");
            }
            return value;
        }

        private double expression() {
            double value = term();
            while (true) {
                skip();
                if (index >= text.length()) {
                    return value;
                }
                char op = text.charAt(index);
                if (op != '+' && op != '-') {
                    return value;
                }
                index++;
                double right = term();
                value = op == '+' ? value + right : value - right;
            }
        }

        private double term() {
            double value = factor();
            while (true) {
                skip();
                if (index >= text.length()) {
                    return value;
                }
                char op = text.charAt(index);
                if (op != '*' && op != '/') {
                    return value;
                }
                index++;
                double right = factor();
                if (op == '/') {
                    if (right == 0) {
                        throw new ArithmeticException("divide by zero");
                    }
                    value /= right;
                } else {
                    value *= right;
                }
            }
        }

        private double factor() {
            skip();
            if (index < text.length() && text.charAt(index) == '(') {
                index++;
                double value = expression();
                skip();
                if (index < text.length() && text.charAt(index) == ')') {
                    index++;
                }
                return value;
            }
            int start = index;
            while (index < text.length()) {
                char c = text.charAt(index);
                if (Character.isDigit(c) || c == '.') {
                    index++;
                } else {
                    break;
                }
            }
            if (start == index) {
                throw new IllegalArgumentException("number expected");
            }
            return Double.parseDouble(text.substring(start, index));
        }

        private void skip() {
            while (index < text.length()) {
                if (!Character.isWhitespace(text.charAt(index))) {
                    return;
                }
                index++;
            }
        }
    }
}
