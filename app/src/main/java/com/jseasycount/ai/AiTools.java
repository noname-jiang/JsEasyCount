/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;

import com.jseasycount.App;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Currency;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.model.BudgetState;
import com.jseasycount.data.model.SummaryRow;
import com.jseasycount.data.model.TxRow;
import com.jseasycount.data.repo.AccountRepository;
import com.jseasycount.data.repo.BudgetRepository;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.data.repo.CurrencyRepository;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.TagRepository;
import com.jseasycount.domain.Currencies;
import com.jseasycount.domain.Money;
import com.jseasycount.domain.Period;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.L10n;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * AI 助手的工具箱：模型通过 function calling 调这些方法查询或改动本地数据。
 * 所有方法都在后台线程执行，返回值都是给模型看的纯文本 / JSON。
 */
public final class AiTools {

    private final Context context;

    private final CategoryRepository categoryRepo = new CategoryRepository();

    private final LedgerRepository ledgerRepo = new LedgerRepository();

    private final AccountRepository accountRepo = new AccountRepository();

    private final TagRepository tagRepo = new TagRepository();

    private final BudgetRepository budgetRepo = new BudgetRepository();

    private final QuickRecordService records;

    public AiTools(Context context) {
        this.context = context.getApplicationContext();
        this.records = new QuickRecordService(context);
    }

    // ---- 工具声明 ----

    /** 参数表：required 之外，按「名称, 类型, 说明」三连给出属性 */
    private static JSONObject params(String[] required, String... triples) throws JSONException {
        JSONObject properties = new JSONObject();
        for (int i = 0; i + 2 < triples.length; i += 3) {
            properties.put(triples[i], new JSONObject()
                    .put("type", triples[i + 1])
                    .put("description", triples[i + 2]));
        }
        JSONObject object = new JSONObject();
        object.put("type", "object");
        object.put("properties", properties);
        JSONArray requiredArray = new JSONArray();
        for (String key : required) {
            requiredArray.put(key);
        }
        object.put("required", requiredArray);
        return object;
    }

    public static JSONArray definitions() {
        JSONArray tools = new JSONArray();
        try {
            tools.put(function("get_summary",
                    "汇总某个时间范围内的收入、支出、结余，以及当月预算使用情况。",
                    params(new String[]{"period"},
                            "period", "string", "today / yesterday / week / month / last_month / year / all，默认 month",
                            "ledger", "string", "账本名称，默认当前账本",
                            "month", "string", "可选，指定月份 yyyy-MM")));

            tools.put(function("list_transactions",
                    "按时间范围列出流水明细，可用于回答「上周都买了什么」「最近几笔」这类问题。",
                    params(new String[]{"period"},
                            "period", "string", "同 get_summary，默认 month",
                            "type", "string", "expense / income / all，默认 all",
                            "keyword", "string", "可选，按备注或分类名过滤",
                            "limit", "integer", "最多返回条数，默认 20，上限 50")));

            tools.put(function("add_transaction",
                    "记一笔支出或收入。分类、账户、账本、币种都用名称或代码，本机会做匹配；支持时间与已有标签。",
                    params(new String[]{"amount", "category"},
                            "amount", "number", "金额，正数；单位与 currency 一致",
                            "type", "string", "expense 或 income，默认 expense",
                            "category", "string", "分类名或「父/子」路径，如 餐饮/午餐",
                            "note", "string", "备注，默认空",
                            "date", "string", "日期 yyyy-MM-dd，默认今天",
                            "time", "string", "时间 HH:mm 或 HH:mm:ss，默认当前时间",
                            "currency", "string", "币种代码或名称，如 USD / 美元；默认账本币种",
                            "tags", "string", "标签名称，多个用逗号分隔；只接受已有标签",
                            "ledger", "string", "账本名称，默认当前账本",
                            "account", "string", "账户名称，默认上次使用的账户")));

            tools.put(function("list_categories",
                    "列出分类树，回答「有哪些分类」时使用。",
                    params(new String[]{"kind"},
                            "kind", "string", "expense 或 income，默认 expense")));

            tools.put(function("list_ledgers", "列出所有账本及其币种。",
                    params(new String[]{})));

            tools.put(function("list_currencies", "列出所有币种、符号以及折算人民币的汇率。",
                    params(new String[]{})));

            tools.put(function("list_accounts", "列出所有账户与余额。",
                    params(new String[]{})));

            tools.put(function("list_tags", "列出所有标签。",
                    params(new String[]{})));

            tools.put(function("get_budget",
                    "查询某个月的预算额度、已用、剩余与结转情况。",
                    params(new String[]{"month"},
                            "month", "string", "yyyy-MM，默认当前月")));

            tools.put(function("set_budget",
                    "设置某个月的预算，可选择结余是否结转到下个月。",
                    params(new String[]{"amount"},
                            "amount", "number", "预算金额，单位元；填 0 表示删除该月预算",
                            "month", "string", "yyyy-MM，默认当前月",
                            "carry", "boolean", "结余是否结转到下月，默认沿用原设置")));

            tools.put(function("create_category",
                    "新建分类；传 parent 时建为子分类。",
                    params(new String[]{"name"},
                            "name", "string", "分类名称",
                            "kind", "string", "expense 或 income，默认 expense",
                            "parent", "string", "父分类名称，可选")));

            tools.put(function("create_tag",
                    "新建标签。",
                    params(new String[]{"name"},
                            "name", "string", "标签名称")));

            tools.put(function("open_screen",
                    "在应用里跳到某个页面，用户说「打开预算」「去看看分析」时使用。",
                    params(new String[]{"screen"},
                            "screen", "string", "records / analysis / me / assistant / budget / categories / tags / appearance / ai_settings / data")));
        } catch (JSONException ignored) {
            // 参数都在代码里，不会失败
        }
        return tools;
    }
    private static JSONObject function(String name, String description, JSONObject parameters)
            throws JSONException {
        JSONObject function = new JSONObject();
        function.put("name", name);
        function.put("description", description);
        function.put("parameters", parameters);
        JSONObject wrapper = new JSONObject();
        wrapper.put("type", "function");
        wrapper.put("function", function);
        return wrapper;
    }


    // ---- 执行 ----

    public String execute(String name, String argumentsJson) {
        try {
            JSONObject args = argumentsJson == null || argumentsJson.trim().isEmpty()
                    ? new JSONObject() : new JSONObject(argumentsJson);
            switch (name) {
                case "get_summary":
                    return summary(args);
                case "list_transactions":
                    return transactions(args);
                case "add_transaction":
                    return addTransaction(args);
                case "list_categories":
                    return categories(args);
                case "list_ledgers":
                    return ledgers();
                case "list_currencies":
                    return currencies();
                case "list_accounts":
                    return accounts();
                case "list_tags":
                    return tags();
                case "get_budget":
                    return budget(args, false);
                case "set_budget":
                    return budget(args, true);
                case "create_category":
                    return createCategory(args);
                case "create_tag":
                    return createTag(args);
                case "open_screen":
                    return openScreen(args);
                default:
                    return error("未知工具：" + name);
            }
        } catch (Exception e) {
            return error(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private String summary(JSONObject args) throws JSONException {
        Ledger ledger = ledger(args.optString("ledger", ""));
        Range range = range(args.optString("period", "month"), args.optString("month", ""), ledger);
        List<SummaryRow> rows = App.get().db().transactionDao()
                .summary(ledger.id, range.period.start, range.period.end);
        long income = 0;
        long expense = 0;
        int count = 0;
        for (SummaryRow row : rows) {
            if ("income".equals(row.type)) {
                income = row.total;
            } else if ("expense".equals(row.type)) {
                expense = row.total;
            }
            count += row.count;
        }
        JSONObject result = new JSONObject();
        result.put("ledger", ledger.name);
        result.put("range", range.label);
        result.put("income", Money.plain(income));
        result.put("expense", Money.plain(expense));
        result.put("balance", Money.plain(income - expense));
        result.put("records", count);
        result.put("currency", ledger.currency);

        int[] label = Period.labelFor(System.currentTimeMillis(), ledger.monthStartDay);
        BudgetState budget = budgetRepo.state(ledger.id, label[0], label[1], ledger.monthStartDay);
        JSONObject budgetJson = new JSONObject();
        budgetJson.put("exists", budget.exists);
        if (budget.exists) {
            budgetJson.put("total", Money.plain(budget.total()));
            budgetJson.put("used", Money.plain(budget.used));
            budgetJson.put("remaining", Money.plain(budget.remaining()));
            budgetJson.put("carry_over", budget.carryOver);
        }
        result.put("budget_this_month", budgetJson);
        return result.toString();
    }

    private String transactions(JSONObject args) throws JSONException {
        Ledger ledger = ledger(args.optString("ledger", ""));
        Range range = range(args.optString("period", "month"), "", ledger);
        String type = args.optString("type", "all");
        String keyword = args.optString("keyword", "");
        int limit = Math.max(1, Math.min(50, args.optInt("limit", 20)));
        List<TxRow> rows = App.get().db().transactionDao().rows(ledger.id, range.period.start,
                range.period.end, "all".equals(type) || type.isEmpty() ? null : type,
                keyword.isEmpty() ? null : "%" + keyword + "%", limit);
        JSONArray list = new JSONArray();
        SimpleDateFormat format = new SimpleDateFormat("MM-dd", Locale.US);
        for (TxRow row : rows) {
            JSONObject item = new JSONObject();
            item.put("date", format.format(new Date(row.tx.happenedAt)));
            item.put("type", row.tx.type);
            item.put("amount", Money.plain(row.tx.amount));
            item.put("currency", Currencies.name(row.tx.currency));
            item.put("category", row.categoryName == null ? "" : row.categoryName);
            item.put("account", row.accountName == null ? "" : row.accountName);
            item.put("note", row.tx.note == null ? "" : row.tx.note);
            list.put(item);
        }
        JSONObject result = new JSONObject();
        result.put("range", range.label);
        result.put("count", list.length());
        result.put("items", list);
        return result.toString();
    }

    private String addTransaction(JSONObject args) throws JSONException {
        double amount = args.optDouble("amount", 0);
        if (amount <= 0) {
            return error("金额必须大于 0");
        }
        String category = args.optString("category", "");
        if (category.isEmpty()) {
            return error("缺少分类");
        }
        long cents = Math.round(amount * 100);
        long id = records.addByNames(args.optString("type", "expense"), cents, category,
                args.optString("ledger", ""), args.optString("account", ""),
                args.optString("date", ""), args.optString("time", ""),
                args.optString("currency", ""), args.optString("tags", ""),
                args.optString("note", ""));
        UiState.bumpData();
        JSONObject result = new JSONObject();
        result.put("ok", true);
        result.put("id", id);
        result.put("amount", Money.plain(cents));
        result.put("category", category);
        result.put("currency", args.optString("currency", ""));
        result.put("tags", args.optString("tags", ""));
        result.put("message", "已记账，界面会自动刷新");
        return result.toString();
    }

    private String categories(JSONObject args) throws JSONException {
        String kind = "income".equals(args.optString("kind")) ? "income" : "expense";
        List<Category> all = categoryRepo.byKind(kind);
        JSONArray list = new JSONArray();
        String parent = "";
        for (Category category : all) {
            if (category.parentId == null) {
                parent = category.name;
            }
            JSONObject item = new JSONObject();
            item.put("name", category.name);
            item.put("path", category.parentId == null ? category.name : parent + "/" + category.name);
            item.put("level", category.parentId == null ? 1 : 2);
            list.put(item);
        }
        JSONObject result = new JSONObject();
        result.put("kind", kind);
        result.put("items", list);
        return result.toString();
    }

    private String ledgers() throws JSONException {
        JSONArray list = new JSONArray();
        for (Ledger ledger : ledgerRepo.all()) {
            JSONObject item = new JSONObject();
            item.put("name", ledger.name);
            item.put("currency", ledger.currency);
            item.put("month_start_day", ledger.monthStartDay);
            item.put("current", ledger.id == com.jseasycount.util.Prefs.get(context).ledgerId());
            list.put(item);
        }
        JSONObject result = new JSONObject();
        result.put("items", list);
        return result.toString();
    }

    private String currencies() throws JSONException {
        JSONArray list = new JSONArray();
        for (Currency currency : new CurrencyRepository().all()) {
            JSONObject item = new JSONObject();
            item.put("code", currency.code);
            item.put("name", currency.name);
            item.put("symbol", Currencies.symbol(currency.code));
            item.put("rate_to_cny", currency.rateToCny);
            item.put("preset", currency.preset);
            list.put(item);
        }
        JSONObject result = new JSONObject();
        result.put("base", "CNY");
        result.put("items", list);
        return result.toString();
    }

    private String accounts() throws JSONException {
        JSONArray list = new JSONArray();
        Map<Long, Long> deltas = accountRepo.deltas();
        for (Account account : accountRepo.visible()) {
            JSONObject item = new JSONObject();
            item.put("name", account.name);
            item.put("type", account.type);
            item.put("balance", Money.plain(accountRepo.balance(account, deltas)));
            list.put(item);
        }
        JSONObject result = new JSONObject();
        result.put("items", list);
        return result.toString();
    }

    private String tags() throws JSONException {
        JSONArray list = new JSONArray();
        for (Tag tag : tagRepo.all()) {
            JSONObject item = new JSONObject();
            item.put("name", tag.name);
            list.put(item);
        }
        JSONObject result = new JSONObject();
        result.put("items", list);
        return result.toString();
    }

    private String budget(JSONObject args, boolean write) throws JSONException {
        Ledger ledger = ledger(args.optString("ledger", ""));
        int[] label = monthLabel(args.optString("month", ""), ledger);
        JSONObject result = new JSONObject();
        result.put("month", String.format(Locale.US, "%04d-%02d", label[0], label[1]));
        if (write) {
            BudgetState current = budgetRepo.state(ledger.id, label[0], label[1], ledger.monthStartDay);
            double amount = args.optDouble("amount", 0);
            long cents = Math.round(amount * 100);
            boolean carry = args.has("carry") ? args.optBoolean("carry") : current.carryOver;
            if (cents <= 0) {
                budgetRepo.delete(ledger.id, label[0], label[1]);
                result.put("deleted", true);
            } else {
                budgetRepo.save(ledger.id, label[0], label[1], cents, carry);
                result.put("saved", true);
                result.put("amount", Money.plain(cents));
                result.put("carry_over", carry);
            }
            UiState.bumpData();
            return result.toString();
        }
        BudgetState state = budgetRepo.state(ledger.id, label[0], label[1], ledger.monthStartDay);
        result.put("exists", state.exists);
        result.put("total", Money.plain(state.total()));
        result.put("base", Money.plain(state.base));
        result.put("carry_in", Money.plain(state.carryIn));
        result.put("used", Money.plain(state.used));
        result.put("remaining", Money.plain(state.remaining()));
        result.put("carry_over", state.carryOver);
        result.put("percent", state.rawPercent());
        return result.toString();
    }

    private String createCategory(JSONObject args) throws JSONException {
        String name = args.optString("name", "").trim();
        if (name.isEmpty()) {
            return error("分类名称不能为空");
        }
        String kind = "income".equals(args.optString("kind")) ? "income" : "expense";
        if (categoryRepo.findByName(name, kind) != null) {
            return error("分类「" + name + "」已存在");
        }
        Long parentId = null;
        String parent = args.optString("parent", "");
        if (!parent.isEmpty()) {
            Category parentCategory = categoryRepo.findByName(parent, kind);
            if (parentCategory == null) {
                return error("找不到父分类「" + parent + "」");
            }
            parentId = parentCategory.isParent() ? parentCategory.id : parentCategory.parentId;
        }
        long id = categoryRepo.create(name, kind, null, parentId);
        UiState.bumpData();
        JSONObject result = new JSONObject();
        result.put("ok", true);
        result.put("id", id);
        result.put("name", name);
        result.put("parent", parent);
        return result.toString();
    }

    private String createTag(JSONObject args) throws JSONException {
        String name = args.optString("name", "").trim();
        if (name.isEmpty()) {
            return error("标签名称不能为空");
        }
        long id = tagRepo.create(name);
        UiState.bumpData();
        JSONObject result = new JSONObject();
        result.put("ok", true);
        result.put("id", id);
        result.put("name", name);
        return result.toString();
    }

    private String openScreen(JSONObject args) {
        String screen = args.optString("screen", "records");
        UiState.navigate(screen);
        return "{\"ok\":true,\"screen\":\"" + screen + "\"}";
    }

    // ---- 辅助 ----

    private static final class Range {

        final Period period;

        final String label;

        Range(Period period, String label) {
            this.period = period;
            this.label = label;
        }
    }

    private Range range(String key, String month, Ledger ledger) {
        Calendar now = Calendar.getInstance();
        long nowTime = now.getTimeInMillis();
        switch (key == null ? "" : key) {
            case "today":
                return new Range(new Period(Period.dayStart(nowTime), Period.dayStart(nowTime) + 86400000L),
                        L10n.s(com.jseasycount.R.string.today));
            case "yesterday": {
                long start = Period.dayStart(nowTime) - 86400000L;
                return new Range(new Period(start, start + 86400000L), "yesterday");
            }
            case "week": {
                Calendar week = Calendar.getInstance();
                week.add(Calendar.DAY_OF_MONTH, -6);
                return new Range(new Period(Period.dayStart(week.getTimeInMillis()),
                        Period.dayStart(nowTime) + 86400000L), "last 7 days");
            }
            case "year": {
                Period period = Period.ofYear(now.get(Calendar.YEAR), ledger.monthStartDay);
                return new Range(period, L10n.yearLabel(now.get(Calendar.YEAR)));
            }
            case "all":
                return new Range(Period.ofAll(), "all");
            case "last_month": {
                Calendar previous = Calendar.getInstance();
                previous.add(Calendar.MONTH, -1);
                int[] label = Period.labelFor(previous.getTimeInMillis(), ledger.monthStartDay);
                return new Range(Period.ofMonth(label[0], label[1], ledger.monthStartDay),
                        L10n.monthLabel(label[0], label[1]));
            }
            case "month":
            default: {
                int[] label = month.isEmpty()
                        ? Period.labelFor(nowTime, ledger.monthStartDay) : parseMonth(month, ledger);
                return new Range(Period.ofMonth(label[0], label[1], ledger.monthStartDay),
                        L10n.monthLabel(label[0], label[1]));
            }
        }
    }

    private int[] monthLabel(String month, Ledger ledger) {
        if (month != null && !month.trim().isEmpty()) {
            return parseMonth(month, ledger);
        }
        return Period.labelFor(System.currentTimeMillis(), ledger.monthStartDay);
    }

    private int[] parseMonth(String month, Ledger ledger) {
        try {
            String value = month.trim().replace('/', '-');
            String[] parts = value.split("-");
            if (parts.length >= 2) {
                int year = Integer.parseInt(parts[0]);
                int monthValue = Integer.parseInt(parts[1]);
                if (monthValue >= 1 && monthValue <= 12) {
                    return new int[]{year, monthValue};
                }
            }
        } catch (NumberFormatException ignored) {
            // 落到当前月
        }
        return Period.labelFor(System.currentTimeMillis(), ledger.monthStartDay);
    }

    private Ledger ledger(String name) {
        Ledger ledger = records.resolveLedger(name);
        if (ledger == null) {
            ledger = ledgerRepo.first();
        }
        if (ledger == null) {
            ledger = new Ledger();
            ledger.id = 1L;
            ledger.name = "";
        }
        return ledger;
    }

    private String error(String message) {
        JSONObject object = new JSONObject();
        try {
            object.put("error", message);
        } catch (JSONException ignored) {
            // 不会失败
        }
        return object.toString();
    }

    /** 供 UI 展示工具名 */
    public static String displayName(String tool) {
        switch (tool) {
            case "add_transaction":
                return L10n.s(com.jseasycount.R.string.ai_tool_add_tx);
            case "get_summary":
                return L10n.s(com.jseasycount.R.string.ai_tool_summary);
            case "list_transactions":
                return L10n.s(com.jseasycount.R.string.ai_tool_list_tx);
            case "list_categories":
                return L10n.s(com.jseasycount.R.string.ai_tool_categories);
            case "get_budget":
            case "set_budget":
                return L10n.s(com.jseasycount.R.string.ai_tool_budget);
            default:
                return tool;
        }
    }

    static List<String> names(List<Category> categories) {
        List<String> list = new ArrayList<>();
        for (Category category : categories) {
            list.add(category.name);
        }
        return list;
    }
}
