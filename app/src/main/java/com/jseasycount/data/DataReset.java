/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data;

import com.jseasycount.App;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.util.Prefs;

import java.util.List;

/** 清空数据：删掉全部业务表，再重建一份默认账本与默认分类/账户；AI 配置与对话一并清空，其它设置保留。 */
public final class DataReset {

    private DataReset() {
    }

    /** 必须在后台线程调用。返回重建后的默认账本 id（失败返回 -1）。 */
    public static long wipeAll() {
        AppDatabase db = App.get().db();
        db.runInTransaction(() -> {
            db.transactionDao().deleteAll();
            db.tagDao().deleteAllLinks();
            db.tagDao().deleteAll();
            db.budgetDao().deleteAll();
            db.categoryDao().deleteAll();
            db.accountDao().deleteAll();
            db.ledgerDao().deleteAll();
            db.currencyDao().deleteAll();
        });
        // AI 地址、Key、模型与对话记录不属于业务数据，但用户要求"清空"时一并清掉
        Prefs.get(App.get()).clearAiData();
        SeedData.ensure(App.get(), db);
        List<Ledger> ledgers = db.ledgerDao().all();
        return ledgers.isEmpty() ? -1L : ledgers.get(0).id;
    }
}
