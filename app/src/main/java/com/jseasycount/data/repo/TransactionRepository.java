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
        prepare(tx, ledgerCurrencyOf(tx.ledgerId));
        long[] result = new long[1];
        db.runInTransaction(() -> result[0] = write(tx, tagIds));
        return result[0];
    }

    /**
     * 批量导入用：由调用方负责外层事务，这里只做折算与写入，不另开事务。
     *
     * @param ledgerCurrency 目标账本的币种，导入时已在内存里缓存，免得每条都去查账本
     */
    public void saveInTransaction(TransactionEntity tx, List<Long> tagIds, String ledgerCurrency) {
        prepare(tx, ledgerCurrency);
        write(tx, tagIds);
    }

    public String ledgerCurrencyOf(long ledgerId) {
        Ledger ledger = db.ledgerDao().byId(ledgerId);
        return ledger == null || ledger.currency == null || ledger.currency.isEmpty()
                ? "CNY" : ledger.currency;
    }

    /** 补齐币种并按当前汇率折算基准金额 */
    private void prepare(TransactionEntity tx, String ledgerCurrency) {
        if (tx.currency == null || tx.currency.isEmpty() || !Currencies.has(tx.currency)) {
            tx.currency = ledgerCurrency;
        }
        tx.baseAmount = Currencies.convert(tx.amount, tx.currency, ledgerCurrency);
    }

    private long write(TransactionEntity tx, List<Long> tagIds) {
        long id;
        if (tx.id > 0) {
            db.transactionDao().update(tx);
            id = tx.id;
        } else {
            id = db.transactionDao().insert(tx);
        }
        db.tagDao().clearLinks(id);
        if (tagIds != null && !tagIds.isEmpty()) {
            List<TransactionTag> links = new ArrayList<>();
            for (Long tagId : tagIds) {
                links.add(new TransactionTag(id, tagId));
            }
            db.tagDao().linkAll(links);
        }
        return id;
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
