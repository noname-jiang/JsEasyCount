/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.repo;

import androidx.lifecycle.LiveData;

import com.jseasycount.App;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Currency;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.TransactionEntity;
import com.jseasycount.domain.Currencies;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 币种目录读写、汇率落库，以及汇率变化后的基准金额重算。 */
public class CurrencyRepository {

    private final AppDatabase db = App.get().db();

    public LiveData<List<Currency>> observeAll() {
        return db.currencyDao().observeAll();
    }

    public List<Currency> all() {
        return db.currencyDao().all();
    }

    public Currency byCode(String code) {
        return db.currencyDao().byCode(code);
    }

    /** 把数据库内容灌进内存目录，界面符号随即可用 */
    public void refreshCache() {
        Currencies.setAll(db.currencyDao().all());
    }

    public void save(Currency currency) {
        if (currency.code == null || currency.code.isEmpty()) {
            return;
        }
        if (currency.code.equals("CNY")) {
            currency.rateToCny = 1.0;
        }
        db.currencyDao().insert(currency);
        refreshCache();
    }

    public boolean deleteIfUnused(Currency currency) {
        if (currency == null || currency.preset) {
            return false;
        }
        if (db.currencyDao().ledgerUsage(currency.code) > 0
                || db.currencyDao().transactionUsage(currency.code) > 0) {
            return false;
        }
        db.currencyDao().delete(currency);
        refreshCache();
        return true;
    }

    /** 保存新汇率并重算全部流水的账本币种金额；返回实际更新的币种数量。 */
    public int applyRates(Map<String, Double> cnyPerUnit) {
        if (cnyPerUnit == null || cnyPerUnit.isEmpty()) {
            return 0;
        }
        long now = System.currentTimeMillis();
        int updated = 0;
        for (Currency currency : db.currencyDao().all()) {
            if ("CNY".equals(currency.code)) {
                db.currencyDao().updateRate("CNY", 1.0, now);
                continue;
            }
            Double rate = cnyPerUnit.get(currency.code);
            if (rate == null || rate <= 0) {
                continue;
            }
            db.currencyDao().updateRate(currency.code, rate, now);
            updated++;
        }
        refreshCache();
        recalcAll();
        return updated;
    }

    /** 手动改单个币种的汇率，并把受影响流水重算一遍。 */
    public void updateRate(String code, double rate) {
        if (code == null || code.isEmpty() || rate <= 0) {
            return;
        }
        db.currencyDao().updateRate(code, "CNY".equals(code) ? 1.0 : rate,
                System.currentTimeMillis());
        refreshCache();
        recalcAll();
    }

    /** 所有流水按当前汇率重算基准金额（账本币种为折算目标）。 */
    public void recalcAll() {
        recalc(db.transactionDao().allEntities(), ledgerCurrencies());
    }

    /** 单个账本换币种后，只重算它自己的流水。 */
    public void recalcLedger(long ledgerId) {
        Ledger ledger = db.ledgerDao().byId(ledgerId);
        String target = ledger == null || ledger.currency == null || ledger.currency.isEmpty()
                ? "CNY" : ledger.currency;
        recalc(db.transactionDao().entitiesInLedger(ledgerId),
                Collections.singletonMap(ledgerId, target));
    }

    private void recalc(List<TransactionEntity> transactions, Map<Long, String> ledgerCurrency) {
        db.runInTransaction(() -> {
            for (TransactionEntity tx : transactions) {
                String target = ledgerCurrency.get(tx.ledgerId);
                if (target == null || target.isEmpty()) {
                    target = "CNY";
                }
                db.transactionDao().updateBaseAmount(tx.id,
                        Currencies.convert(tx.amount, tx.currency, target));
            }
        });
    }

    private Map<Long, String> ledgerCurrencies() {
        Map<Long, String> map = new HashMap<>();
        for (Ledger ledger : db.ledgerDao().all()) {
            map.put(ledger.id, ledger.currency);
        }
        return map;
    }
}
