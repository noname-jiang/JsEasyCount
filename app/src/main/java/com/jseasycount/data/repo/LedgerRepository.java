/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.repo;

import androidx.lifecycle.LiveData;

import com.jseasycount.App;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Ledger;

import java.util.List;

public class LedgerRepository {

    private final AppDatabase db = App.get().db();

    public LiveData<List<Ledger>> observeAll() {
        return db.ledgerDao().observeAll();
    }

    public List<Ledger> all() {
        return db.ledgerDao().all();
    }

    public Ledger byId(long id) {
        return db.ledgerDao().byId(id);
    }

    public Ledger first() {
        return db.ledgerDao().first();
    }

    public long create(String name, String currency, int monthStartDay, String type) {
        Ledger ledger = new Ledger();
        ledger.name = name;
        ledger.currency = currency == null || currency.isEmpty() ? "CNY" : currency;
        ledger.type = type;
        ledger.monthStartDay = monthStartDay;
        ledger.createdAt = System.currentTimeMillis();
        return db.ledgerDao().insert(ledger);
    }

    public void update(Ledger ledger) {
        db.ledgerDao().update(ledger);
    }

    public void delete(Ledger ledger) {
        db.runInTransaction(() -> {
            db.transactionDao().deleteInLedger(ledger.id);
            db.budgetDao().deleteInLedger(ledger.id);
            db.ledgerDao().delete(ledger);
        });
    }

    public int transactionCount(long ledgerId) {
        return db.transactionDao().countInLedger(ledgerId);
    }
}
