/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.export;

import android.content.Context;

import com.jseasycount.App;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Budget;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Currency;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.entity.TransactionEntity;
import com.jseasycount.data.entity.TransactionTag;
import com.jseasycount.domain.Currencies;
import com.jseasycount.util.Prefs;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 全量备份 / 恢复：把 8 张表（账本、账户、分类、标签、流水、流水标签、预算、币种）与全部设置
 * 写成一份 backup.json 装进 ZIP；恢复时清空当前库后原样回插，并覆盖设置，做到换机一键还原。
 */
public final class FullBackup {

    /** 备份清单文件名，恢复时按它定位。 */
    public static final String MANIFEST = "backup.json";

    /** 备份格式版本，后续结构变化时据此兼容。2 起包含币种表与流水币种/折算金额。 */
    public static final int FORMAT = 2;

    private static final String APP_TAG = "JsEasyCount";

    private FullBackup() {
    }

    // ---------------------------------------------------------------- 导出

    public static byte[] buildZip(Context context) throws Exception {
        AppDatabase db = App.get().db();
        JSONObject root = new JSONObject();
        root.put("app", APP_TAG);
        root.put("format", FORMAT);
        root.put("exportedAt", System.currentTimeMillis());

        JSONArray ledgers = new JSONArray();
        for (Ledger item : db.ledgerDao().all()) {
            JSONObject o = new JSONObject();
            o.put("id", item.id);
            o.put("name", item.name);
            o.put("currency", item.currency);
            o.put("type", item.type);
            o.put("createdAt", item.createdAt);
            o.put("monthStartDay", item.monthStartDay);
            ledgers.put(o);
        }
        root.put("ledgers", ledgers);

        JSONArray accounts = new JSONArray();
        for (Account item : db.accountDao().all()) {
            JSONObject o = new JSONObject();
            o.put("id", item.id);
            o.put("name", item.name);
            o.put("type", item.type);
            o.put("currency", item.currency);
            o.put("initialBalance", item.initialBalance);
            o.put("sortOrder", item.sortOrder);
            o.put("hidden", item.hidden);
            o.put("creditLimit", nullable(item.creditLimit));
            o.put("billingDay", nullable(item.billingDay));
            o.put("paymentDueDay", nullable(item.paymentDueDay));
            o.put("bankName", nullable(item.bankName));
            o.put("cardLastFour", nullable(item.cardLastFour));
            o.put("note", nullable(item.note));
            o.put("createdAt", item.createdAt);
            accounts.put(o);
        }
        root.put("accounts", accounts);

        JSONArray categories = new JSONArray();
        for (Category item : db.categoryDao().all()) {
            JSONObject o = new JSONObject();
            o.put("id", item.id);
            o.put("name", item.name);
            o.put("kind", item.kind);
            o.put("icon", nullable(item.icon));
            o.put("sortOrder", item.sortOrder);
            o.put("parentId", nullable(item.parentId));
            o.put("level", item.level);
            categories.put(o);
        }
        root.put("categories", categories);

        JSONArray tags = new JSONArray();
        for (Tag item : db.tagDao().all()) {
            JSONObject o = new JSONObject();
            o.put("id", item.id);
            o.put("name", item.name);
            o.put("color", item.color);
            o.put("sortOrder", item.sortOrder);
            o.put("createdAt", item.createdAt);
            tags.put(o);
        }
        root.put("tags", tags);

        JSONArray transactions = new JSONArray();
        JSONArray links = new JSONArray();
        for (com.jseasycount.data.model.TxRow item : db.transactionDao().allRows()) {
            TransactionEntity tx = item.tx;
            JSONObject o = new JSONObject();
            o.put("id", tx.id);
            o.put("ledgerId", tx.ledgerId);
            o.put("type", tx.type);
            o.put("amount", tx.amount);
            o.put("currency", tx.currency);
            o.put("baseAmount", tx.baseAmount);
            o.put("categoryId", nullable(tx.categoryId));
            o.put("accountId", nullable(tx.accountId));
            o.put("toAccountId", nullable(tx.toAccountId));
            o.put("happenedAt", tx.happenedAt);
            o.put("note", nullable(tx.note));
            o.put("excludeFromStats", tx.excludeFromStats);
            o.put("excludeFromBudget", tx.excludeFromBudget);
            transactions.put(o);
        }
        root.put("transactions", transactions);

        // 标签关联单独导出：allRows 里的 tagNames 只够展示，恢复需要 id 对应关系
        for (TransactionTag link : db.tagDao().allLinks()) {
            JSONObject o = new JSONObject();
            o.put("transactionId", link.transactionId);
            o.put("tagId", link.tagId);
            links.put(o);
        }
        root.put("transactionTags", links);

        JSONArray budgets = new JSONArray();
        for (Budget item : db.budgetDao().all()) {
            JSONObject o = new JSONObject();
            o.put("id", item.id);
            o.put("ledgerId", item.ledgerId);
            o.put("year", item.year);
            o.put("month", item.month);
            o.put("amount", item.amount);
            o.put("carryOver", item.carryOver);
            o.put("updatedAt", item.updatedAt);
            budgets.put(o);
        }
        root.put("budgets", budgets);

        JSONArray currencies = new JSONArray();
        for (Currency item : db.currencyDao().all()) {
            JSONObject o = new JSONObject();
            o.put("code", item.code);
            o.put("name", item.name);
            o.put("symbol", item.symbol);
            o.put("rateToCny", item.rateToCny);
            o.put("preset", item.preset);
            o.put("sortOrder", item.sortOrder);
            o.put("updatedAt", item.updatedAt);
            o.put("englishName", nullable(item.englishName));
            currencies.put(o);
        }
        root.put("currencies", currencies);

        root.put("prefs", prefsToJson(Prefs.get(context)));

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(buffer)) {
            put(zip, MANIFEST, root.toString());
            put(zip, "README.txt",
                    "JsEasyCount full backup / 全量备份\n"
                            + "backup.json 包含账本、账户、分类、标签、流水、标签关联、预算、币种，以及全部设置"
                            + "（外观、语言、定期备份、AI 配置与 AI 对话记录）。\n"
                            + "在 App 的「我的 → 数据管理 → 备份 → 全量恢复」中选择本 ZIP 即可完整还原。\n"
                            + "金额字段单位为分。\n");
        }
        return buffer.toByteArray();
    }

    private static Object nullable(Object value) {
        return value == null ? JSONObject.NULL : value;
    }

    private static JSONObject prefsToJson(Prefs prefs) throws JSONException {
        JSONObject json = new JSONObject();
        for (Map.Entry<String, ?> entry : prefs.all().entrySet()) {
            // 备份失败状态是本机运行态：换机恢复后沿用旧值只会误导用户
            if (Prefs.isTransientKey(entry.getKey())) {
                continue;
            }
            Object value = entry.getValue();
            JSONObject boxed = new JSONObject();
            if (value instanceof String) {
                boxed.put("t", "s");
                boxed.put("v", value);
            } else if (value instanceof Integer) {
                boxed.put("t", "i");
                boxed.put("v", value);
            } else if (value instanceof Long) {
                boxed.put("t", "l");
                boxed.put("v", value);
            } else if (value instanceof Float) {
                boxed.put("t", "f");
                boxed.put("v", value);
            } else if (value instanceof Boolean) {
                boxed.put("t", "b");
                boxed.put("v", value);
            } else {
                continue;
            }
            json.put(entry.getKey(), boxed);
        }
        return json;
    }

    // ---------------------------------------------------------------- 恢复

    /** 读取 ZIP 里的 backup.json 并覆盖当前全部数据与设置。必须在后台线程调用。 */
    public static void restore(Context context, InputStream input) throws Exception {
        JSONObject root = readManifest(input);
        if (root == null) {
            throw new IllegalArgumentException("ZIP 中没有 " + MANIFEST);
        }
        if (!APP_TAG.equals(root.optString("app"))) {
            throw new IllegalArgumentException("不是 JsEasyCount 的备份文件");
        }
        int format = root.optInt("format", 0);
        if (format > FORMAT) {
            throw new IllegalArgumentException("备份格式 " + format + " 高于当前版本支持的 " + FORMAT);
        }

        List<Ledger> ledgers = new ArrayList<>();
        JSONArray ledgerArray = root.optJSONArray("ledgers");
        for (int i = 0; ledgerArray != null && i < ledgerArray.length(); i++) {
            JSONObject o = ledgerArray.getJSONObject(i);
            Ledger item = new Ledger();
            item.id = o.optLong("id");
            item.name = o.optString("name", "");
            item.currency = o.optString("currency", "CNY");
            item.type = o.optString("type", "personal");
            item.createdAt = o.optLong("createdAt");
            item.monthStartDay = o.optInt("monthStartDay", 1);
            ledgers.add(item);
        }
        if (ledgers.isEmpty()) {
            throw new IllegalArgumentException("备份里没有账本数据");
        }

        List<Currency> currencies = new ArrayList<>();
        JSONArray currencyArray = root.optJSONArray("currencies");
        for (int i = 0; currencyArray != null && i < currencyArray.length(); i++) {
            JSONObject o = currencyArray.getJSONObject(i);
            Currency item = new Currency();
            item.code = o.optString("code", "");
            if (item.code.isEmpty()) {
                continue;
            }
            item.name = o.optString("name", item.code);
            item.symbol = o.optString("symbol", item.code);
            item.rateToCny = o.optDouble("rateToCny", 1.0);
            item.preset = o.optBoolean("preset");
            item.sortOrder = o.optInt("sortOrder");
            item.updatedAt = o.optLong("updatedAt");
            item.englishName = nullableString(o, "englishName");
            currencies.add(item);
        }
        if (currencies.isEmpty()) {
            currencies.addAll(Currencies.seed());
        }

        List<Account> accounts = new ArrayList<>();
        JSONArray accountArray = root.optJSONArray("accounts");
        for (int i = 0; accountArray != null && i < accountArray.length(); i++) {
            JSONObject o = accountArray.getJSONObject(i);
            Account item = new Account();
            item.id = o.optLong("id");
            item.name = o.optString("name", "");
            item.type = o.optString("type", "cash");
            item.currency = o.optString("currency", "CNY");
            item.initialBalance = o.optLong("initialBalance");
            item.sortOrder = o.optInt("sortOrder");
            item.hidden = o.optBoolean("hidden");
            item.creditLimit = nullableLong(o, "creditLimit");
            item.billingDay = nullableInt(o, "billingDay");
            item.paymentDueDay = nullableInt(o, "paymentDueDay");
            item.bankName = nullableString(o, "bankName");
            item.cardLastFour = nullableString(o, "cardLastFour");
            item.note = nullableString(o, "note");
            item.createdAt = o.optLong("createdAt");
            accounts.add(item);
        }

        List<Category> categories = new ArrayList<>();
        JSONArray categoryArray = root.optJSONArray("categories");
        for (int i = 0; categoryArray != null && i < categoryArray.length(); i++) {
            JSONObject o = categoryArray.getJSONObject(i);
            Category item = new Category();
            item.id = o.optLong("id");
            item.name = o.optString("name", "");
            item.kind = o.optString("kind", "expense");
            item.icon = nullableString(o, "icon");
            item.sortOrder = o.optInt("sortOrder");
            item.parentId = nullableLong(o, "parentId");
            item.level = o.optInt("level", 1);
            categories.add(item);
        }

        List<Tag> tags = new ArrayList<>();
        JSONArray tagArray = root.optJSONArray("tags");
        for (int i = 0; tagArray != null && i < tagArray.length(); i++) {
            JSONObject o = tagArray.getJSONObject(i);
            Tag item = new Tag();
            item.id = o.optLong("id");
            item.name = o.optString("name", "");
            item.color = o.optInt("color");
            item.sortOrder = o.optInt("sortOrder");
            item.createdAt = o.optLong("createdAt");
            tags.add(item);
        }

        List<TransactionEntity> transactions = new ArrayList<>();
        Map<Long, String> ledgerCurrency = new HashMap<>();
        for (Ledger item : ledgers) {
            ledgerCurrency.put(item.id, item.currency);
        }
        JSONArray transactionArray = root.optJSONArray("transactions");
        for (int i = 0; transactionArray != null && i < transactionArray.length(); i++) {
            JSONObject o = transactionArray.getJSONObject(i);
            TransactionEntity item = new TransactionEntity();
            item.id = o.optLong("id");
            item.ledgerId = o.optLong("ledgerId");
            item.type = o.optString("type", "expense");
            item.amount = o.optLong("amount");
            String fallbackCurrency = ledgerCurrency.get(item.ledgerId);
            item.currency = o.optString("currency",
                    fallbackCurrency == null ? "CNY" : fallbackCurrency);
            item.baseAmount = o.optLong("baseAmount", 0);
            item.categoryId = nullableLong(o, "categoryId");
            item.accountId = nullableLong(o, "accountId");
            item.toAccountId = nullableLong(o, "toAccountId");
            item.happenedAt = o.optLong("happenedAt");
            item.note = nullableString(o, "note");
            item.excludeFromStats = o.optBoolean("excludeFromStats");
            item.excludeFromBudget = o.optBoolean("excludeFromBudget");
            transactions.add(item);
        }

        List<TransactionTag> transactionTags = new ArrayList<>();
        JSONArray linkArray = root.optJSONArray("transactionTags");
        for (int i = 0; linkArray != null && i < linkArray.length(); i++) {
            JSONObject o = linkArray.getJSONObject(i);
            transactionTags.add(new TransactionTag(o.optLong("transactionId"), o.optLong("tagId")));
        }

        List<Budget> budgets = new ArrayList<>();
        JSONArray budgetArray = root.optJSONArray("budgets");
        for (int i = 0; budgetArray != null && i < budgetArray.length(); i++) {
            JSONObject o = budgetArray.getJSONObject(i);
            Budget item = new Budget();
            item.id = o.optLong("id");
            item.ledgerId = o.optLong("ledgerId");
            item.year = o.optInt("year");
            item.month = o.optInt("month");
            item.amount = o.optLong("amount");
            item.carryOver = o.optBoolean("carryOver");
            item.updatedAt = o.optLong("updatedAt");
            budgets.add(item);
        }

        AppDatabase db = App.get().db();
        // 单事务清空 + 回插：中途失败就整份回滚，不会留下半套数据
        db.runInTransaction(() -> {
            db.transactionDao().deleteAll();
            db.tagDao().deleteAllLinks();
            db.tagDao().deleteAll();
            db.budgetDao().deleteAll();
            db.categoryDao().deleteAll();
            db.accountDao().deleteAll();
            db.ledgerDao().deleteAll();
            db.currencyDao().deleteAll();

            for (Ledger item : ledgers) {
                db.ledgerDao().insert(item);
            }
            for (Account item : accounts) {
                db.accountDao().insert(item);
            }
            for (Category item : categories) {
                db.categoryDao().insert(item);
            }
            for (Currency item : currencies) {
                db.currencyDao().insert(item);
            }
            // 汇率先回到内存，再按备份里的汇率算一次基准金额
            Currencies.setAll(db.currencyDao().all());
            for (Tag item : tags) {
                db.tagDao().insert(item);
            }
            for (TransactionEntity item : transactions) {
                String target = ledgerCurrency.get(item.ledgerId);
                item.baseAmount = Currencies.convert(
                        item.amount, item.currency, target == null ? "CNY" : target);
                db.transactionDao().insert(item);
            }
            for (TransactionTag item : transactionTags) {
                db.tagDao().link(item);
            }
            for (Budget item : budgets) {
                db.budgetDao().insert(item);
            }
        });

        // 设置最后覆盖，并把当前账本修正为备份里的第一个账本，避免指向已不存在的 id
        Map<String, Object> restored = prefsFromJson(root.optJSONObject("prefs"));
        if (!restored.containsKey(Prefs.KEY_LEDGER) && !ledgers.isEmpty()) {
            restored.put(Prefs.KEY_LEDGER, ledgers.get(0).id);
        }
        Prefs.get(context).replaceAll(restored);
    }

    /** 从 ZIP 流里取出 backup.json；找不到返回 null。 */
    private static JSONObject readManifest(InputStream input) throws IOException, JSONException {
        try (ZipInputStream zip = new ZipInputStream(input)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!MANIFEST.equals(entry.getName())) {
                    continue;
                }
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int read;
                while ((read = zip.read(chunk)) > 0) {
                    buffer.write(chunk, 0, read);
                }
                return new JSONObject(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
            }
        }
        return null;
    }

    private static Map<String, Object> prefsFromJson(JSONObject json) throws JSONException {
        Map<String, Object> values = new HashMap<>();
        if (json == null) {
            return values;
        }
        java.util.Iterator<String> keys = json.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONObject boxed = json.optJSONObject(key);
            if (boxed == null) {
                continue;
            }
            String type = boxed.optString("t", "s");
            switch (type) {
                case "i":
                    values.put(key, boxed.optInt("v"));
                    break;
                case "l":
                    values.put(key, boxed.optLong("v"));
                    break;
                case "f":
                    values.put(key, (float) boxed.optDouble("v"));
                    break;
                case "b":
                    values.put(key, boxed.optBoolean("v"));
                    break;
                default:
                    values.put(key, boxed.optString("v", ""));
                    break;
            }
        }
        return values;
    }

    private static Long nullableLong(JSONObject o, String key) {
        return o.isNull(key) ? null : o.optLong(key);
    }

    private static Integer nullableInt(JSONObject o, String key) {
        return o.isNull(key) ? null : o.optInt(key);
    }

    private static String nullableString(JSONObject o, String key) {
        return o.isNull(key) ? null : o.optString(key);
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
