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
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.TransactionEntity;
import com.jseasycount.data.repo.AccountRepository;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.TransactionRepository;
import com.jseasycount.domain.Period;
import com.jseasycount.util.Dates;
import com.jseasycount.util.Prefs;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 一句话记账：把自然语言交给模型，解析成结构化流水；名称到 id 的匹配在本机完成，
 * 模型只负责理解语义，避免臆造 id。
 */
public final class QuickRecordService {

    private final Context context;

    private final CategoryRepository categoryRepo = new CategoryRepository();

    private final LedgerRepository ledgerRepo = new LedgerRepository();

    private final AccountRepository accountRepo = new AccountRepository();

    private final TransactionRepository txRepo = new TransactionRepository();

    /** 解析结果，字段全部可直接展示 */
    public static final class Draft {

        public String type = "expense";

        public long amountCents;

        public Long categoryId;

        public String categoryName = "";

        public long ledgerId;

        public String ledgerName = "";

        public String currency = "CNY";

        public Long accountId;

        public String accountName = "";

        public long happenedAt = System.currentTimeMillis();

        public String note = "";
    }

    public QuickRecordService(Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * 一句话 → 结构化流水。
     *
     * <p>启用了端侧模型（且模型已下载完整）时走 {@link LocalQuickParser}：整段解析留在本机，
     * 不产生任何网络请求；否则走用户自己配置的在线接口。</p>
     */
    public Draft parse(String sentence) throws AiClient.AiException {
        if (OnDeviceModel.ready(context)) {
            return fromJson(LocalQuickParser.parse(context, sentence), sentence);
        }
        AiConfig config = AiConfig.load(context);
        List<JSONObject> messages = new ArrayList<>();
        messages.add(AiClient.message("system", buildSystemPrompt()));
        messages.add(AiClient.message("user", sentence));
        AiClient.Reply reply = new AiClient().chat(config, messages, null);
        return fromJson(reply.content, sentence);
    }

    /** 把模型返回的 JSON 文本转成 Draft，不做网络请求，便于单测 */
    public Draft fromJson(String content, String sentence) throws AiClient.AiException {
        String json = extractJson(content);
        if (json == null) {
            throw new AiClient.AiException("AI_PARSE_FAILED");
        }
        JSONObject object;
        try {
            object = new JSONObject(json);
        } catch (JSONException e) {
            throw new AiClient.AiException("AI_PARSE_FAILED");
        }
        Draft draft = new Draft();
        draft.type = "income".equals(object.optString("type")) ? "income" : "expense";
        double amount = object.optDouble("amount", 0);
        draft.amountCents = Math.round(Math.abs(amount) * 100);
        draft.note = object.optString("note", sentence);
        if (draft.note == null || draft.note.trim().isEmpty()) {
            draft.note = sentence;
        }
        draft.happenedAt = parseDate(object.optString("date", ""));

        Ledger ledger = resolveLedger(object.optString("ledger", ""));
        draft.ledgerId = ledger == null ? Prefs.get(context).ledgerId() : ledger.id;
        draft.ledgerName = ledger == null ? "" : ledger.name;
        draft.currency = ledger == null ? "CNY" : ledger.currency;

        Category category = resolveCategory(draft.type, object.optString("category", ""));
        if (category != null) {
            draft.categoryId = category.id;
            draft.categoryName = category.name;
        }

        Account account = resolveAccount(object.optString("account", ""));
        if (account != null) {
            draft.accountId = account.id;
            draft.accountName = account.name;
        }
        return draft;
    }

    public long save(Draft draft, List<Long> tagIds) {
        TransactionEntity tx = new TransactionEntity();
        tx.ledgerId = draft.ledgerId;
        tx.type = draft.type;
        tx.amount = draft.amountCents;
        tx.currency = draft.currency == null || draft.currency.isEmpty()
                ? "CNY" : draft.currency;
        tx.categoryId = draft.categoryId;
        tx.accountId = draft.accountId;
        tx.toAccountId = null;
        tx.happenedAt = draft.happenedAt;
        tx.note = draft.note;
        tx.excludeFromStats = false;
        tx.excludeFromBudget = false;
        return txRepo.save(tx, tagIds);
    }

    // ---- 名称匹配（模型不返回 id，只返回名字） ----

    public Category resolveCategory(String kind, String query) {
        List<Category> all = categoryRepo.byKind(kind);
        if (all.isEmpty()) {
            return null;
        }
        String target = normalize(query);
        Category best = null;
        if (!target.isEmpty()) {
            String path = "";
            for (Category category : all) {
                if (category.parentId == null) {
                    path = normalize(category.name);
                }
                String full = category.parentId == null ? path : path + "/" + normalize(category.name);
                if (full.equals(target)) {
                    return category;
                }
            }
            // 只用叶子名或父名匹配，例如「午饭」→「午餐」「餐饮」
            for (Category category : all) {
                String name = normalize(category.name);
                if (name.equals(target)) {
                    if (category.parentId != null) {
                        return category;
                    }
                    best = category;
                }
            }
            if (best == null) {
                for (Category category : all) {
                    String name = normalize(category.name);
                    if (!name.isEmpty() && (target.contains(name) || name.contains(target))) {
                        if (category.parentId != null) {
                            return category;
                        }
                        if (best == null) {
                            best = category;
                        }
                    }
                }
            }
        }
        if (best != null) {
            return best;
        }
        // 兜底：优先「其他」，否则第一个父分类
        for (Category category : all) {
            if (category.parentId == null && normalize(category.name).equals("其他")) {
                return category;
            }
        }
        for (Category category : all) {
            if (category.parentId == null) {
                return category;
            }
        }
        return all.get(0);
    }

    public Ledger resolveLedger(String query) {
        String target = normalize(query);
        List<Ledger> ledgers = ledgerRepo.all();
        if (ledgers.isEmpty()) {
            return null;
        }
        if (!target.isEmpty()) {
            for (Ledger ledger : ledgers) {
                if (normalize(ledger.name).equals(target)) {
                    return ledger;
                }
            }
            for (Ledger ledger : ledgers) {
                if (normalize(ledger.name).contains(target) || target.contains(normalize(ledger.name))) {
                    return ledger;
                }
            }
        }
        long current = Prefs.get(context).ledgerId();
        for (Ledger ledger : ledgers) {
            if (ledger.id == current) {
                return ledger;
            }
        }
        return ledgers.get(0);
    }

    public Account resolveAccount(String query) {
        List<Account> accounts = accountRepo.visible();
        if (accounts.isEmpty()) {
            return null;
        }
        String target = normalize(query);
        if (!target.isEmpty()) {
            for (Account account : accounts) {
                if (normalize(account.name).equals(target)) {
                    return account;
                }
            }
            for (Account account : accounts) {
                if (normalize(account.name).contains(target) || target.contains(normalize(account.name))) {
                    return account;
                }
            }
        }
        long preferred = Prefs.get(context).defaultAccount("expense");
        for (Account account : accounts) {
            if (account.id == preferred) {
                return account;
            }
        }
        return accounts.get(0);
    }

    // ---- 提示词 ----

    private String buildSystemPrompt() {
        StringBuilder builder = new StringBuilder();
        builder.append("You convert one sentence of a user's daily spending/income into a single ledger entry.\n");
        builder.append("Today is ").append(dateString(System.currentTimeMillis())).append(".\n");
        builder.append("Ledgers: ").append(joinNames(ledgerNames())).append(".\n");
        builder.append("Expense categories (parent/child): ").append(joinNames(categoryPaths("expense"))).append(".\n");
        builder.append("Income categories (parent/child): ").append(joinNames(categoryPaths("income"))).append(".\n");
        builder.append("Accounts: ").append(joinNames(accountNames())).append(".\n");
        builder.append("Rules:\n");
        builder.append("1. type is \"expense\" unless the sentence clearly describes income (salary, refund, received money).\n");
        builder.append("2. amount is a number in yuan, always positive. If no amount is mentioned, use 0.\n");
        builder.append("3. category must be one of the listed paths, written exactly as listed (use the child when it fits).\n");
        builder.append("4. date must be resolved from relative words (today/yesterday/the day before/前天/上周五) and formatted yyyy-MM-dd; default today.\n");
        builder.append("5. note is the user's sentence, copied verbatim.\n");
        builder.append("6. ledger and account must be chosen from the lists; if unsure, use your best match.\n");
        builder.append("Reply with ONLY a JSON object, no markdown:\n");
        builder.append("{\"type\":\"expense\",\"amount\":35.5,\"category\":\"餐饮/午餐\",\"ledger\":\"日常账本\",\"account\":\"现金\",\"date\":\"2026-12-06\",\"note\":\"今天午饭花了35\"}");
        return builder.toString();
    }

    private List<String> ledgerNames() {
        List<String> names = new ArrayList<>();
        for (Ledger ledger : ledgerRepo.all()) {
            names.add(ledger.name);
        }
        return names;
    }

    private List<String> accountNames() {
        List<String> names = new ArrayList<>();
        for (Account account : accountRepo.visible()) {
            names.add(account.name);
        }
        return names;
    }

    private List<String> categoryPaths(String kind) {
        List<Category> all = categoryRepo.byKind(kind);
        List<String> paths = new ArrayList<>();
        String parentName = "";
        for (Category category : all) {
            if (category.parentId == null) {
                parentName = category.name;
                paths.add(category.name);
            } else {
                paths.add(parentName + "/" + category.name);
            }
        }
        return paths;
    }

    private String joinNames(List<String> values) {
        if (values.isEmpty()) {
            return "(none)";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                builder.append(", ");
            }
            builder.append(values.get(i));
        }
        return builder.toString();
    }

    private String dateString(long time) {
        return Dates.day(time);
    }

    private long parseDate(String text) {
        if (text != null) {
            String value = text.trim();
            if (value.length() >= 10) {
                long day = Dates.parseDay(value.substring(0, 10));
                if (day >= 0) {
                    Calendar calendar = Calendar.getInstance();
                    calendar.setTimeInMillis(day);
                    Calendar now = Calendar.getInstance();
                    calendar.set(Calendar.HOUR_OF_DAY, now.get(Calendar.HOUR_OF_DAY));
                    calendar.set(Calendar.MINUTE, now.get(Calendar.MINUTE));
                    calendar.set(Calendar.SECOND, now.get(Calendar.SECOND));
                    return calendar.getTimeInMillis();
                }
            }
        }
        return Math.max(System.currentTimeMillis(), Period.dayStart(System.currentTimeMillis()));
    }

    /** 模型偶尔会包一层 ```json，这里只取第一个 { 到最后一个 } */
    static String extractJson(String content) {
        if (content == null) {
            return null;
        }
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        return content.substring(start, end + 1);
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase(Locale.ROOT).replace(" ", "");
    }

    /** 供 AI 工具复用：按名字记一笔 */
    public long addByNames(String type, long amountCents, String categoryName, String ledgerName,
                           String accountName, String date, String note) {
        Draft draft = new Draft();
        draft.type = "income".equals(type) ? "income" : "expense";
        draft.amountCents = amountCents;
        Category category = resolveCategory(draft.type, categoryName);
        if (category != null) {
            draft.categoryId = category.id;
            draft.categoryName = category.name;
        }
        Ledger ledger = resolveLedger(ledgerName);
        draft.ledgerId = ledger == null ? Prefs.get(context).ledgerId() : ledger.id;
        draft.ledgerName = ledger == null ? "" : ledger.name;
        draft.currency = ledger == null ? "CNY" : ledger.currency;
        Account account = resolveAccount(accountName);
        if (account != null) {
            draft.accountId = account.id;
            draft.accountName = account.name;
        }
        draft.happenedAt = parseDate(date);
        draft.note = note == null ? "" : note;
        return save(draft, new ArrayList<>());
    }
}
