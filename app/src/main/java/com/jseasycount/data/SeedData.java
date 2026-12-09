/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data;

import android.content.Context;

import com.jseasycount.R;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Currency;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.domain.Currencies;
import com.jseasycount.util.L10n;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 首次启动写入默认账本、账户与两级分类。
 *
 * <p>默认分类按产品定义生成，名称走字符串资源，因此中文/English 环境各得一套：
 * 餐饮（早餐、午餐、晚餐、水果、聚餐、饮料、零食、其他）、
 * 购物（食材、衣服、日用品、电子产品、家具、其他）、
 * 娱乐（电影、KTV、电子游戏、按摩、其他）、
 * 交通（地铁、公交、打车、车油电费、违章、其他）。</p>
 */
public final class SeedData {

    private SeedData() {
    }

    private static final int[] DINNER_CHILDREN = {
            R.string.cat_breakfast, R.string.cat_lunch, R.string.cat_dinner, R.string.cat_fruit,
            R.string.cat_gathering, R.string.cat_drinks, R.string.cat_snacks, R.string.cat_other};

    private static final int[] SHOPPING_CHILDREN = {
            R.string.cat_groceries, R.string.cat_clothing, R.string.cat_daily,
            R.string.cat_electronics, R.string.cat_furniture, R.string.cat_other};

    private static final int[] LEISURE_CHILDREN = {
            R.string.cat_movie, R.string.cat_ktv, R.string.cat_games,
            R.string.cat_massage, R.string.cat_other};

    private static final int[] TRANSPORT_CHILDREN = {
            R.string.cat_metro, R.string.cat_bus, R.string.cat_taxi,
            R.string.cat_fuel, R.string.cat_traffic_fine, R.string.cat_other};

    public static void ensure(Context context, AppDatabase db) {
        try {
            if (db.ledgerDao().count() == 0) {
                Ledger ledger = new Ledger();
                ledger.name = L10n.s(R.string.seed_ledger);
                ledger.currency = "CNY";
                ledger.type = "personal";
                ledger.createdAt = System.currentTimeMillis();
                ledger.monthStartDay = 1;
                db.ledgerDao().insert(ledger);
            }

            if (db.accountDao().count() == 0) {
                insertAccount(db, L10n.s(R.string.acc_cash), "cash", 0);
                insertAccount(db, L10n.s(R.string.acc_bank_card), "bank_card", 1);
                insertAccount(db, L10n.s(R.string.acc_credit_card), "credit_card", 2);
            }

            if (db.categoryDao().count() == 0) {
                seedCategories(db);
            }
            if (db.currencyDao().count() == 0) {
                db.currencyDao().insertAll(Currencies.seed());
            }
            normalizePresets(db);
            Currencies.setAll(db.currencyDao().all());
            ensureOtherParent(db);
            pruneLegacyParents(db);
        } catch (Exception e) {
            android.util.Log.e("SeedData", "seed failed", e);
        }
    }

    /**
     * 每次启动都校正预设币种：固定七种、固定顺序、固定基础符号；
     * 其余币种一律降级为自建币种并排在后面（兼容旧备份恢复）。
     */
    private static void normalizePresets(AppDatabase db) {
        List<Currency> rows = db.currencyDao().all();
        Map<String, Currency> byCode = new HashMap<>();
        for (Currency currency : rows) {
            byCode.put(currency.code, currency);
        }
        String[] codes = Currencies.presetCodes();
        List<Currency> defaults = Currencies.seed();
        for (int i = 0; i < codes.length; i++) {
            Currency currency = byCode.get(codes[i]);
            if (currency == null) {
                db.currencyDao().insert(defaults.get(i));
                continue;
            }
            String symbol = Currencies.baseSymbol(codes[i]);
            if (!currency.preset || currency.sortOrder != i || !symbol.equals(currency.symbol)) {
                currency.preset = true;
                currency.sortOrder = i;
                currency.symbol = symbol;
                db.currencyDao().update(currency);
            }
        }
        int extraSort = 100;
        for (Currency currency : rows) {
            if (Currencies.isPreset(currency.code)) {
                continue;
            }
            if (currency.preset || currency.sortOrder != extraSort) {
                currency.preset = false;
                currency.sortOrder = extraSort;
                db.currencyDao().update(currency);
            }
            extraSort++;
        }
    }

    private static void insertAccount(AppDatabase db, String name, String type, int sort) {
        Account account = new Account();
        account.name = name;
        account.type = type;
        account.currency = "CNY";
        account.initialBalance = 0L;
        account.sortOrder = sort;
        account.createdAt = System.currentTimeMillis();
        db.accountDao().insert(account);
    }

    private static void seedCategories(AppDatabase db) {
        seedParent(db, "expense", R.string.cat_dining, "🍜", 10, DINNER_CHILDREN);
        seedParent(db, "expense", R.string.cat_shopping, "🛒", 20, SHOPPING_CHILDREN);
        seedParent(db, "expense", R.string.cat_entertainment, "🎬", 30, LEISURE_CHILDREN);
        seedParent(db, "expense", R.string.cat_transport, "🚌", 40, TRANSPORT_CHILDREN);
        seedParent(db, "expense", R.string.cat_other, "🧾", 50, new int[]{});

        seedParent(db, "income", R.string.cat_salary, "💰", 10, new int[]{});
        seedParent(db, "income", R.string.cat_bonus, "🎁", 20, new int[]{});
        seedParent(db, "income", R.string.cat_invest_income, "📈", 30, new int[]{});
        seedParent(db, "income", R.string.cat_other_income, "➕", 40, new int[]{});
    }

    /** 早期版本遗留的默认父分类名称（图标同为 🏷️），仅用于清理，不影响用户自建分类。 */
    private static final String[] LEGACY_EXPENSE_PARENTS = {
            "食品餐饮", "出行交通", "购物消费", "健康医疗", "送礼人情",
            "居家生活", "休闲娱乐", "文化教育"};

    private static final String LEGACY_ICON = "🏷";

    /** 保证支出侧存在一个顶层「其他」父分类，旧库升级后也有。 */
    private static Category ensureOtherParent(AppDatabase db) {
        String name = L10n.s(R.string.cat_other);
        for (Category category : db.categoryDao().parents("expense")) {
            if (name.equals(category.name)) {
                return category;
            }
        }
        Category parent = new Category(name, "expense", "🧾", 50, null, 1);
        long id = db.categoryDao().insert(parent);
        parent.id = id;
        return parent;
    }

    /**
     * 删除早期版本遗留的 8 个默认父分类，其下流水改记到「其他」。
     * 只处理“图标 🏷️ + 顶层 + 无子分类 + 名称命中白名单”的项，避免误删用户自建分类。
     */
    private static void pruneLegacyParents(AppDatabase db) {
        Category other = ensureOtherParent(db);
        for (Category category : db.categoryDao().parents("expense")) {
            if (category.id == other.id || category.parentId != null) {
                continue;
            }
            if (!isLegacyName(category.name)) {
                continue;
            }
            // 图标可能带/不带变体选择符，这里只比对基础码位
            if (category.icon == null || !category.icon.startsWith(LEGACY_ICON)) {
                continue;
            }
            if (!db.categoryDao().children(category.id).isEmpty()) {
                continue;
            }
            db.categoryDao().moveTransactions(category.id, other.id);
            db.categoryDao().delete(category);
        }
    }

    private static boolean isLegacyName(String name) {
        if (name == null) {
            return false;
        }
        for (String legacy : LEGACY_EXPENSE_PARENTS) {
            if (legacy.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static void seedParent(AppDatabase db, String kind, int nameRes,
                                   String icon, int sort, int[] children) {
        Category parent = new Category(L10n.s(nameRes), kind, icon, sort, null, 1);
        long parentId = db.categoryDao().insert(parent);
        int childSort = 10;
        for (int nameResChild : children) {
            Category child = new Category(L10n.s(nameResChild), kind, icon, childSort, parentId, 2);
            db.categoryDao().insert(child);
            childSort += 10;
        }
    }
}
