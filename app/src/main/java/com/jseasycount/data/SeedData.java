/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data;

import android.content.Context;
import android.content.res.Configuration;

import com.jseasycount.R;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Currency;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.domain.Currencies;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 首次启动写入默认账本、账户与两级分类，并在每次启动把预设项同步成当前语言的文案。
 *
 * <p>预设项带 {@code seedKey}（等于文案资源名），名称只是「快照」：切到英文后
 * 启动一次，库里的「餐饮」就变成 Dining，切回中文再变回来；用户自建项没有
 * seedKey，永远不会被翻译。名称比对同时接受中英两种写法，因此不会因为
 * 语言不同而重复插入（旧版本就出现过两个「其他 / Other」）。</p>
 */
public final class SeedData {

    private SeedData() {
    }

    /** 一个预设父分类：key 是身份，icon/sort 是固定的外观与顺序。 */
    private static final class Parent {

        final String kind;

        final String key;

        final String icon;

        final int sort;

        final String[] children;

        /** 历史名称/旧 key，仅用于把老库遗留的同类项并回本条，不参与写入。 */
        final String[] legacy;

        Parent(String kind, String key, String icon, int sort, String[] children) {
            this(kind, key, icon, sort, children, new String[0]);
        }

        Parent(String kind, String key, String icon, int sort, String[] children, String[] legacy) {
            this.kind = kind;
            this.key = key;
            this.icon = icon;
            this.sort = sort;
            this.children = children;
            this.legacy = legacy;
        }
    }

    private static final Parent[] PARENTS = {
            new Parent("expense", "cat_dining", "🍜", 10, new String[]{
                    "cat_breakfast", "cat_lunch", "cat_dinner", "cat_fruit",
                    "cat_gathering", "cat_drinks", "cat_snacks", "cat_other"}),
            new Parent("expense", "cat_shopping", "🛒", 20, new String[]{
                    "cat_groceries", "cat_clothing", "cat_daily",
                    "cat_electronics", "cat_furniture", "cat_other"}),
            new Parent("expense", "cat_entertainment", "🎬", 30, new String[]{
                    "cat_travel", "cat_movie", "cat_ktv", "cat_games",
                    "cat_massage", "cat_other"}),
            new Parent("expense", "cat_transport", "🚌", 40, new String[]{
                    "cat_metro", "cat_bus", "cat_taxi",
                    "cat_fuel", "cat_traffic_fine", "cat_other"}),
            new Parent("expense", "cat_home", "🏠", 50, new String[]{
                    "cat_rent", "cat_utilities", "cat_property",
                    "cat_home_goods", "cat_repair", "cat_other"}),
            new Parent("expense", "cat_medical", "💊", 60, new String[]{
                    "cat_medicine", "cat_clinic", "cat_hospital",
                    "cat_checkup", "cat_dental", "cat_other"}),
            new Parent("expense", "cat_social", "🧧", 70, new String[]{
                    "cat_red_packet", "cat_gift", "cat_wedding_gift",
                    "cat_treat", "cat_family_support", "cat_other"}),
            new Parent("expense", "cat_study", "📚", 80, new String[]{
                    "cat_books", "cat_course", "cat_exam", "cat_stationery", "cat_other"}),
            new Parent("expense", "cat_telecom", "📱", 90, new String[]{
                    "cat_phone_bill", "cat_data", "cat_broadband",
                    "cat_subscription", "cat_other"}),
            new Parent("expense", "cat_other", "🧾", 100, new String[0]),
            new Parent("income", "cat_salary", "💰", 10, new String[0]),
            new Parent("income", "cat_bonus", "🎁", 20, new String[0]),
            new Parent("income", "cat_gift_money", "💝", 30, new String[0]),
            new Parent("income", "cat_invest_income", "📈", 40, new String[0],
                    new String[]{"cat_investment", "投资收益", "Investment income"}),
            new Parent("income", "cat_other_income", "➕", 50, new String[0],
                    new String[]{"cat_income", "其他收入", "Other income", "收入", "Income"})
    };

    /** 预设版本：提升后老库会补齐新增的默认分类，且只补一次 */
    private static final int SEED_VERSION = 3;

    /** 默认账户：key 与账户类型。 */
    private static final String[][] ACCOUNTS = {
            {"acc_cash", "cash"},
            {"acc_bank_card", "bank_card"},
            {"acc_credit_card", "credit_card"}
    };

    private static final String LEDGER_KEY = "seed_ledger";

    private static final Map<String, Integer> RES = new HashMap<>();

    static {
        RES.put("cat_dining", R.string.cat_dining);
        RES.put("cat_shopping", R.string.cat_shopping);
        RES.put("cat_entertainment", R.string.cat_entertainment);
        RES.put("cat_transport", R.string.cat_transport);
        RES.put("cat_other", R.string.cat_other);
        RES.put("cat_breakfast", R.string.cat_breakfast);
        RES.put("cat_lunch", R.string.cat_lunch);
        RES.put("cat_dinner", R.string.cat_dinner);
        RES.put("cat_fruit", R.string.cat_fruit);
        RES.put("cat_gathering", R.string.cat_gathering);
        RES.put("cat_drinks", R.string.cat_drinks);
        RES.put("cat_snacks", R.string.cat_snacks);
        RES.put("cat_groceries", R.string.cat_groceries);
        RES.put("cat_clothing", R.string.cat_clothing);
        RES.put("cat_daily", R.string.cat_daily);
        RES.put("cat_electronics", R.string.cat_electronics);
        RES.put("cat_furniture", R.string.cat_furniture);
        RES.put("cat_movie", R.string.cat_movie);
        RES.put("cat_ktv", R.string.cat_ktv);
        RES.put("cat_games", R.string.cat_games);
        RES.put("cat_massage", R.string.cat_massage);
        RES.put("cat_metro", R.string.cat_metro);
        RES.put("cat_bus", R.string.cat_bus);
        RES.put("cat_taxi", R.string.cat_taxi);
        RES.put("cat_fuel", R.string.cat_fuel);
        RES.put("cat_traffic_fine", R.string.cat_traffic_fine);
        RES.put("cat_salary", R.string.cat_salary);
        RES.put("cat_bonus", R.string.cat_bonus);
        RES.put("cat_gift_money", R.string.cat_gift_money);
        RES.put("cat_invest_income", R.string.cat_invest_income);
        RES.put("cat_other_income", R.string.cat_other_income);
        RES.put("cat_home", R.string.cat_home);
        RES.put("cat_medical", R.string.cat_medical);
        RES.put("cat_social", R.string.cat_social);
        RES.put("cat_study", R.string.cat_study);
        RES.put("cat_telecom", R.string.cat_telecom);
        RES.put("cat_rent", R.string.cat_rent);
        RES.put("cat_utilities", R.string.cat_utilities);
        RES.put("cat_property", R.string.cat_property);
        RES.put("cat_home_goods", R.string.cat_home_goods);
        RES.put("cat_repair", R.string.cat_repair);
        RES.put("cat_medicine", R.string.cat_medicine);
        RES.put("cat_clinic", R.string.cat_clinic);
        RES.put("cat_hospital", R.string.cat_hospital);
        RES.put("cat_checkup", R.string.cat_checkup);
        RES.put("cat_dental", R.string.cat_dental);
        RES.put("cat_red_packet", R.string.cat_red_packet);
        RES.put("cat_gift", R.string.cat_gift);
        RES.put("cat_wedding_gift", R.string.cat_wedding_gift);
        RES.put("cat_treat", R.string.cat_treat);
        RES.put("cat_family_support", R.string.cat_family_support);
        RES.put("cat_books", R.string.cat_books);
        RES.put("cat_course", R.string.cat_course);
        RES.put("cat_exam", R.string.cat_exam);
        RES.put("cat_stationery", R.string.cat_stationery);
        RES.put("cat_phone_bill", R.string.cat_phone_bill);
        RES.put("cat_data", R.string.cat_data);
        RES.put("cat_broadband", R.string.cat_broadband);
        RES.put("cat_subscription", R.string.cat_subscription);
        RES.put("cat_travel", R.string.cat_travel);
        RES.put("acc_cash", R.string.acc_cash);
        RES.put("acc_bank_card", R.string.acc_bank_card);
        RES.put("acc_credit_card", R.string.acc_credit_card);
        RES.put(LEDGER_KEY, R.string.seed_ledger);
    }

    /** 运行中切换语言后，立即把预设项名称改写成新语言（需在 L10n.refresh() 之后调用）。 */
    public static void syncNow(Context context) {
        try {
            AppDatabase db = AppDatabase.get(context);
            syncPresets(context, db);
            backfillPresets(context, db);
            Currencies.setAll(db.currencyDao().all());
        } catch (Exception e) {
            android.util.Log.e("SeedData", "sync failed", e);
        }
    }

    public static void ensure(Context context, AppDatabase db) {
        try {
            if (db.ledgerDao().count() == 0) {
                Ledger ledger = new Ledger();
                ledger.name = L10n.s(R.string.seed_ledger);
                ledger.seedKey = LEDGER_KEY;
                ledger.currency = "CNY";
                ledger.type = "personal";
                ledger.createdAt = System.currentTimeMillis();
                ledger.monthStartDay = 1;
                db.ledgerDao().insert(ledger);
            }

            if (db.accountDao().count() == 0) {
                for (int i = 0; i < ACCOUNTS.length; i++) {
                    Account account = new Account();
                    account.name = L10n.s(RES.get(ACCOUNTS[i][0]));
                    account.seedKey = ACCOUNTS[i][0];
                    account.type = ACCOUNTS[i][1];
                    account.currency = "CNY";
                    account.initialBalance = 0L;
                    account.sortOrder = i;
                    account.createdAt = System.currentTimeMillis();
                    db.accountDao().insert(account);
                }
            }

            if (db.categoryDao().count() == 0) {
                seedCategories(db);
            }
            if (db.currencyDao().count() == 0) {
                db.currencyDao().insertAll(Currencies.seed());
            }
            normalizePresets(db);
            syncPresets(context, db);
            backfillPresets(context, db);
            Currencies.setAll(db.currencyDao().all());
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

    private static void seedCategories(AppDatabase db) {
        for (Parent parent : PARENTS) {
            Category row = new Category(L10n.s(RES.get(parent.key)), parent.kind,
                    parent.icon, parent.sort, null, 1);
            row.seedKey = parent.key;
            long parentId = db.categoryDao().insert(row);
            int childSort = 10;
            for (String childKey : parent.children) {
                Category child = new Category(L10n.s(RES.get(childKey)), parent.kind,
                        parent.icon, childSort, parentId, 2);
                child.seedKey = childKey;
                db.categoryDao().insert(child);
                childSort += 10;
            }
        }
    }

    /**
     * 老库一次性补齐新增的预设分类：按 seedKey 判断缺哪条就插哪条。
     * 只在 {@link #SEED_VERSION} 提升后的第一次启动执行，用户删掉的预设不会反复长回来。
     */
    private static void backfillPresets(Context context, AppDatabase db) {
        Prefs prefs = Prefs.get(context);
        if (prefs.seedVersion() >= SEED_VERSION) {
            return;
        }
        List<Category> all = db.categoryDao().all();
        for (Parent parent : PARENTS) {
            Category found = null;
            for (Category row : all) {
                if (parent.key.equals(row.seedKey)) {
                    found = row;
                    break;
                }
            }
            long parentId;
            if (found == null) {
                Category row = new Category(L10n.s(RES.get(parent.key)), parent.kind,
                        parent.icon, parent.sort, null, 1);
                row.seedKey = parent.key;
                parentId = db.categoryDao().insert(row);
            } else {
                parentId = found.id;
            }
            List<Category> children = db.categoryDao().children(parentId);
            for (String key : parent.children) {
                boolean exists = false;
                for (Category child : children) {
                    if (key.equals(child.seedKey)) {
                        exists = true;
                        break;
                    }
                }
                if (exists) {
                    continue;
                }
                // 旅游排在娱乐的第一位
                int sort = "cat_travel".equals(key) ? 5 : 10 + 10 * indexOf(parent.children, key);
                Category row = new Category(L10n.s(RES.get(key)), parent.kind,
                        parent.icon, sort, parentId, 2);
                row.seedKey = key;
                db.categoryDao().insert(row);
            }
        }
        prefs.setSeedVersion(SEED_VERSION);
    }

    private static int indexOf(String[] values, String target) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(target)) {
                return i;
            }
        }
        return 0;
    }

    // ---- 预设项同步（改名 + 去重） ----

    /** 按当前语言重写预设项名称，并把历史上因语言不同而重复插入的同名项合并掉。 */
    private static void syncPresets(Context context, AppDatabase db) {
        syncCategories(context, db);
        syncAccounts(context, db);
        syncLedgers(context, db);
    }

    private static void syncCategories(Context context, AppDatabase db) {
        List<Category> all = db.categoryDao().all();
        for (Parent parent : PARENTS) {
            String zh = text(context, parent.key, "zh");
            String en = text(context, parent.key, "en");
            String current = L10n.s(RES.get(parent.key));

            List<Category> hits = new ArrayList<>();
            for (Category row : all) {
                if (row.level != 1 || !parent.kind.equals(row.kind)) {
                    continue;
                }
                if (parent.key.equals(row.seedKey)) {
                    hits.add(row);
                } else if (row.seedKey == null && (row.name.equals(zh) || row.name.equals(en)
                        || matchesLegacy(parent, row.name, null))) {
                    hits.add(row);
                } else if (matchesLegacy(parent, null, row.seedKey)) {
                    hits.add(row);
                }
            }
            if (hits.isEmpty()) {
                continue;
            }
            hits.sort(Comparator.comparingLong(row -> row.id));
            Category keep = hits.get(0);
            for (int i = 1; i < hits.size(); i++) {
                Category duplicate = hits.get(i);
                db.categoryDao().moveChildren(duplicate.id, keep.id);
                db.categoryDao().moveTransactions(duplicate.id, keep.id);
                db.categoryDao().delete(duplicate);
            }

            boolean renamed = !keep.name.equals(zh) && !keep.name.equals(en)
                    && !keep.name.equals(current) && !matchesLegacy(parent, keep.name, null);
            if (renamed) {
                // 用户改过名字：从此视为自建分类，不再翻译
                keep.seedKey = null;
                db.categoryDao().update(keep);
            } else if (!parent.key.equals(keep.seedKey) || !keep.name.equals(current)
                    || keep.sortOrder != parent.sort) {
                keep.seedKey = parent.key;
                keep.name = current;
                keep.sortOrder = parent.sort;
                db.categoryDao().update(keep);
            }
            syncChildren(context, db, keep, parent);
        }
    }

    private static void syncChildren(Context context, AppDatabase db, Category parent,
                                     Parent spec) {
        List<Category> rows = db.categoryDao().children(parent.id);
        for (String key : spec.children) {
            String zh = text(context, key, "zh");
            String en = text(context, key, "en");
            String current = L10n.s(RES.get(key));

            Category keep = null;
            for (Category row : rows) {
                boolean hit = key.equals(row.seedKey)
                        || (row.seedKey == null && (row.name.equals(zh) || row.name.equals(en)));
                if (!hit) {
                    continue;
                }
                if (keep == null) {
                    keep = row;
                } else {
                    db.categoryDao().moveTransactions(row.id, keep.id);
                    db.categoryDao().delete(row);
                }
            }
            if (keep == null) {
                continue;
            }
            boolean renamed = !keep.name.equals(zh) && !keep.name.equals(en)
                    && !keep.name.equals(current);
            if (renamed) {
                keep.seedKey = null;
            } else if (!key.equals(keep.seedKey) || !keep.name.equals(current)) {
                keep.seedKey = key;
                keep.name = current;
            } else {
                continue;
            }
            db.categoryDao().update(keep);
        }
    }

    /** 判断某个旧名称或旧 key 是否属于该预设项。 */
    private static boolean matchesLegacy(Parent parent, String name, String seedKey) {
        for (String value : parent.legacy) {
            if (name != null && value.equals(name)) {
                return true;
            }
            if (seedKey != null && value.equals(seedKey)) {
                return true;
            }
        }
        return false;
    }

    private static void syncAccounts(Context context, AppDatabase db) {
        List<Account> rows = db.accountDao().all();
        for (String[] spec : ACCOUNTS) {
            String key = spec[0];
            String type = spec[1];
            String zh = text(context, key, "zh");
            String en = text(context, key, "en");
            String current = L10n.s(RES.get(key));
            for (Account row : rows) {
                boolean hit = key.equals(row.seedKey)
                        || (row.seedKey == null && type.equals(row.type)
                        && (row.name.equals(zh) || row.name.equals(en)));
                if (!hit) {
                    continue;
                }
                row.seedKey = key;
                row.name = current;
                db.accountDao().update(row);
                break;
            }
        }
    }

    private static void syncLedgers(Context context, AppDatabase db) {
        String zh = text(context, LEDGER_KEY, "zh");
        String en = text(context, LEDGER_KEY, "en");
        String current = L10n.s(RES.get(LEDGER_KEY));
        for (Ledger row : db.ledgerDao().all()) {
            boolean hit = LEDGER_KEY.equals(row.seedKey)
                    || (row.seedKey == null && (row.name.equals(zh) || row.name.equals(en)));
            if (!hit) {
                continue;
            }
            row.seedKey = LEDGER_KEY;
            row.name = current;
            db.ledgerDao().update(row);
            break;
        }
    }

    /** 取某个 key 在指定语言下的文案，与当前界面语言无关。 */
    private static String text(Context context, String key, String language) {
        Integer res = RES.get(key);
        if (res == null) {
            return "";
        }
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.setLocale(Locale.forLanguageTag(language));
        return context.createConfigurationContext(config).getString(res);
    }
}
