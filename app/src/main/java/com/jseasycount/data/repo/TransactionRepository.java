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
import com.jseasycount.data.entity.TransactionEntity;
import com.jseasycount.data.entity.TransactionTag;
import com.jseasycount.data.model.TxRow;
import com.jseasycount.domain.Currencies;

import java.util.ArrayList;
import java.util.List;

public class TransactionRepository {

    private final AppDatabase db = App.get().db();

    public LiveData<List<TxRow>> observe(long ledgerId, Long start, Long end, String type,
                                        Long accountId, Long categoryId, Long tagId, String keyword) {
        return db.transactionDao().observeFiltered(ledgerId, start, end, type, accountId, categoryId, tagId, keyword);
    }

    public LiveData<List<com.jseasycount.data.model.SummaryRow>> observeSummary(long ledgerId, long start, long end) {
        return db.transactionDao().observeSummary(ledgerId, start, end);
    }

    public TxRow byId(long id) {
        return db.transactionDao().byId(id);
    }

    /** 保存流水与标签关联，单事务完成；顺手按当前汇率算好账本币种基准金额。 */
    public long save(TransactionEntity tx, List<Long> tagIds) {
        Ledger ledger = db.ledgerDao().byId(tx.ledgerId);
        String ledgerCurrency = ledger == null || ledger.currency == null || ledger.currency.isEmpty()
                ? "CNY" : ledger.currency;
        if (tx.currency == null || tx.currency.isEmpty() || !Currencies.has(tx.currency)) {
            tx.currency = ledgerCurrency;
        }
        tx.baseAmount = Currencies.convert(tx.amount, tx.currency, ledgerCurrency);
        long[] result = new long[1];
        db.runInTransaction(() -> {
            if (tx.id > 0) {
                db.transactionDao().update(tx);
                result[0] = tx.id;
            } else {
                result[0] = db.transactionDao().insert(tx);
            }
            db.tagDao().clearLinks(result[0]);
            if (tagIds != null && !tagIds.isEmpty()) {
                List<TransactionTag> links = new ArrayList<>();
                for (Long tagId : tagIds) {
                    links.add(new TransactionTag(result[0], tagId));
                }
                db.tagDao().linkAll(links);
            }
        });
        return result[0];
    }

    public List<Long> tagIdsOf(long transactionId) {
        return db.tagDao().tagIdsOf(transactionId);
    }

    public void delete(long id) {
        db.runInTransaction(() -> {
            db.tagDao().clearLinks(id);
            db.transactionDao().deleteByIds(java.util.Collections.singletonList(id));
        });
    }

    public void deleteMany(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        db.runInTransaction(() -> {
            for (Long id : ids) {
                db.tagDao().clearLinks(id);
            }
            db.transactionDao().deleteByIds(ids);
        });
    }
}
