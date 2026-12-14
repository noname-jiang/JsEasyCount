/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import com.jseasycount.data.entity.TransactionEntity;
import com.jseasycount.data.model.AccountDelta;
import com.jseasycount.data.model.BucketRow;
import com.jseasycount.data.model.CategoryTotal;
import com.jseasycount.data.model.SummaryRow;
import com.jseasycount.data.model.TxRow;

import java.util.List;

@Dao
public interface TransactionDao {

    @Query("SELECT t.id AS id, t.ledgerId AS ledgerId, t.type AS type, t.amount AS amount, t.currency AS currency, t.baseAmount AS baseAmount, "
            + "t.categoryId AS categoryId, t.accountId AS accountId, t.toAccountId AS toAccountId, "
            + "t.happenedAt AS happenedAt, t.note AS note, t.excludeFromStats AS excludeFromStats, "
            + "t.excludeFromBudget AS excludeFromBudget, "
            + "c.name AS categoryName, cp.name AS categoryParentName, c.icon AS categoryIcon, c.parentId AS categoryParentId, "
            + "a.name AS accountName, a2.name AS toAccountName, "
            + "(SELECT GROUP_CONCAT(tg.name, ' ') FROM transaction_tags tt JOIN tags tg ON tg.id = tt.tagId "
            + "WHERE tt.transactionId = t.id) AS tagNames "
            + "FROM transactions t "
            + "LEFT JOIN categories c ON c.id = t.categoryId "
            + "LEFT JOIN categories cp ON cp.id = c.parentId "
            + "LEFT JOIN accounts a ON a.id = t.accountId "
            + "LEFT JOIN accounts a2 ON a2.id = t.toAccountId "
            + "WHERE t.ledgerId = :ledgerId "
            + "AND (:start IS NULL OR t.happenedAt >= :start) "
            + "AND (:end IS NULL OR t.happenedAt < :end) "
            + "AND (:type IS NULL OR t.type = :type) "
            + "AND (:accountId IS NULL OR t.accountId = :accountId OR t.toAccountId = :accountId) "
            + "AND (:categoryId IS NULL OR t.categoryId = :categoryId OR c.parentId = :categoryId) "
            + "AND (:tagId IS NULL OR EXISTS(SELECT 1 FROM transaction_tags tt2 "
            + "WHERE tt2.transactionId = t.id AND tt2.tagId = :tagId)) "
            + "AND (:keyword IS NULL OR t.note LIKE :keyword OR c.name LIKE :keyword OR a.name LIKE :keyword) "
            + "ORDER BY t.happenedAt DESC, t.id DESC")
    LiveData<List<TxRow>> observeFiltered(long ledgerId, Long start, Long end, String type,
                                          Long accountId, Long categoryId, Long tagId, String keyword);

    @Query("SELECT t.id AS id, t.ledgerId AS ledgerId, t.type AS type, t.amount AS amount, t.currency AS currency, t.baseAmount AS baseAmount, "
            + "t.categoryId AS categoryId, t.accountId AS accountId, t.toAccountId AS toAccountId, "
            + "t.happenedAt AS happenedAt, t.note AS note, t.excludeFromStats AS excludeFromStats, "
            + "t.excludeFromBudget AS excludeFromBudget, "
            + "c.name AS categoryName, cp.name AS categoryParentName, c.icon AS categoryIcon, c.parentId AS categoryParentId, "
            + "a.name AS accountName, a2.name AS toAccountName, "
            + "(SELECT GROUP_CONCAT(tg.name, ' ') FROM transaction_tags tt JOIN tags tg ON tg.id = tt.tagId "
            + "WHERE tt.transactionId = t.id) AS tagNames "
            + "FROM transactions t "
            + "LEFT JOIN categories c ON c.id = t.categoryId "
            + "LEFT JOIN categories cp ON cp.id = c.parentId "
            + "LEFT JOIN accounts a ON a.id = t.accountId "
            + "LEFT JOIN accounts a2 ON a2.id = t.toAccountId "
            + "WHERE t.id = :id")
    TxRow byId(long id);

    @Query("SELECT t.id AS id, t.ledgerId AS ledgerId, t.type AS type, t.amount AS amount, t.currency AS currency, t.baseAmount AS baseAmount, "
            + "t.categoryId AS categoryId, t.accountId AS accountId, t.toAccountId AS toAccountId, "
            + "t.happenedAt AS happenedAt, t.note AS note, t.excludeFromStats AS excludeFromStats, "
            + "t.excludeFromBudget AS excludeFromBudget, "
            + "c.name AS categoryName, cp.name AS categoryParentName, c.icon AS categoryIcon, c.parentId AS categoryParentId, "
            + "a.name AS accountName, a2.name AS toAccountName, "
            + "(SELECT GROUP_CONCAT(tg.name, ' ') FROM transaction_tags tt JOIN tags tg ON tg.id = tt.tagId "
            + "WHERE tt.transactionId = t.id) AS tagNames "
            + "FROM transactions t "
            + "LEFT JOIN categories c ON c.id = t.categoryId "
            + "LEFT JOIN categories cp ON cp.id = c.parentId "
            + "LEFT JOIN accounts a ON a.id = t.accountId "
            + "LEFT JOIN accounts a2 ON a2.id = t.toAccountId "
            + "WHERE t.ledgerId = :ledgerId "
            + "AND (:start IS NULL OR t.happenedAt >= :start) "
            + "AND (:end IS NULL OR t.happenedAt < :end) "
            + "AND (:type IS NULL OR t.type = :type) "
            + "AND (:keyword IS NULL OR t.note LIKE :keyword OR c.name LIKE :keyword) "
            + "ORDER BY t.happenedAt DESC, t.id DESC LIMIT :limit")
    List<TxRow> rows(long ledgerId, Long start, Long end, String type, String keyword, int limit);

    @Query("SELECT t.id AS id, t.ledgerId AS ledgerId, t.type AS type, t.amount AS amount, t.currency AS currency, t.baseAmount AS baseAmount, "
            + "t.categoryId AS categoryId, t.accountId AS accountId, t.toAccountId AS toAccountId, "
            + "t.happenedAt AS happenedAt, t.note AS note, t.excludeFromStats AS excludeFromStats, "
            + "t.excludeFromBudget AS excludeFromBudget, "
            + "c.name AS categoryName, cp.name AS categoryParentName, c.icon AS categoryIcon, c.parentId AS categoryParentId, "
            + "a.name AS accountName, a2.name AS toAccountName, "
            + "(SELECT GROUP_CONCAT(tg.name, ' ') FROM transaction_tags tt JOIN tags tg ON tg.id = tt.tagId "
            + "WHERE tt.transactionId = t.id) AS tagNames "
            + "FROM transactions t "
            + "LEFT JOIN categories c ON c.id = t.categoryId "
            + "LEFT JOIN categories cp ON cp.id = c.parentId "
            + "LEFT JOIN accounts a ON a.id = t.accountId "
            + "LEFT JOIN accounts a2 ON a2.id = t.toAccountId "
            + "ORDER BY t.happenedAt DESC, t.id DESC")
    List<TxRow> allRows();

    @Query("SELECT type, COALESCE(SUM(baseAmount), 0) AS total, COUNT(*) AS count FROM transactions "
            + "WHERE ledgerId = :ledgerId AND happenedAt >= :start AND happenedAt < :end "
            + "AND excludeFromStats = 0 AND type IN ('income', 'expense') GROUP BY type")
    LiveData<List<SummaryRow>> observeSummary(long ledgerId, long start, long end);

    @Query("SELECT type, COALESCE(SUM(baseAmount), 0) AS total, COUNT(*) AS count FROM transactions "
            + "WHERE ledgerId = :ledgerId AND happenedAt >= :start AND happenedAt < :end "
            + "AND excludeFromStats = 0 AND type IN ('income', 'expense') GROUP BY type")
    List<SummaryRow> summary(long ledgerId, long start, long end);

    @Query("SELECT COALESCE(SUM(baseAmount), 0) FROM transactions "
            + "WHERE ledgerId = :ledgerId AND happenedAt >= :start AND happenedAt < :end "
            + "AND type = 'expense' AND excludeFromStats = 0 AND excludeFromBudget = 0")
    long budgetExpense(long ledgerId, long start, long end);

    @Query("SELECT categoryId AS categoryId, COALESCE(SUM(baseAmount), 0) AS total, COUNT(*) AS count "
            + "FROM transactions WHERE ledgerId = :ledgerId AND happenedAt >= :start AND happenedAt < :end "
            + "AND excludeFromStats = 0 AND type = :type AND categoryId IS NOT NULL GROUP BY categoryId")
    List<CategoryTotal> categoryTotals(long ledgerId, String type, long start, long end);

    @Query("SELECT strftime(:format, happenedAt / 1000, 'unixepoch', 'localtime') AS bucket, "
            + "COALESCE(SUM(baseAmount), 0) AS total FROM transactions "
            + "WHERE ledgerId = :ledgerId AND happenedAt >= :start AND happenedAt < :end "
            + "AND excludeFromStats = 0 AND type = :type GROUP BY bucket ORDER BY bucket")
    List<BucketRow> series(long ledgerId, String type, long start, long end, String format);

    /** 账户余额以人民币计价：各账本币种的基准金额再按账本汇率折回人民币 */
    @Query("SELECT CAST(ROUND(COALESCE(SUM(CASE "
            + "WHEN t.type = 'income' AND t.accountId = :accountId THEN t.baseAmount "
            + "WHEN t.type = 'expense' AND t.accountId = :accountId THEN -t.baseAmount "
            + "WHEN t.type = 'transfer' AND t.accountId = :accountId THEN -t.baseAmount "
            + "WHEN t.type = 'transfer' AND t.toAccountId = :accountId THEN t.baseAmount "
            + "ELSE 0 END * COALESCE(c.rateToCny, 1)), 0)) AS INTEGER) "
            + "FROM transactions t "
            + "LEFT JOIN ledgers l ON l.id = t.ledgerId "
            + "LEFT JOIN currencies c ON c.code = l.currency "
            + "WHERE t.accountId = :accountId OR t.toAccountId = :accountId")
    long balanceDelta(long accountId);

    /** 出账侧净变化：支出与转出记负、收入记正，供账户列表在内存里合并后展示余额。 */
    @Query("SELECT t.accountId AS accountId, "
            + "CAST(ROUND(SUM(CASE WHEN t.type = 'expense' OR t.type = 'transfer' "
            + "THEN -t.baseAmount ELSE t.baseAmount END * COALESCE(c.rateToCny, 1))) AS INTEGER) AS delta "
            + "FROM transactions t "
            + "LEFT JOIN ledgers l ON l.id = t.ledgerId "
            + "LEFT JOIN currencies c ON c.code = l.currency "
            + "WHERE t.accountId IS NOT NULL GROUP BY t.accountId")
    androidx.lifecycle.LiveData<List<AccountDelta>> observeOutgoingDeltas();

    /** 入账侧净变化：转入的目标账户只加不减。 */
    @Query("SELECT t.toAccountId AS accountId, "
            + "CAST(ROUND(SUM(t.baseAmount * COALESCE(c.rateToCny, 1))) AS INTEGER) AS delta "
            + "FROM transactions t "
            + "LEFT JOIN ledgers l ON l.id = t.ledgerId "
            + "LEFT JOIN currencies c ON c.code = l.currency "
            + "WHERE t.type = 'transfer' AND t.toAccountId IS NOT NULL GROUP BY t.toAccountId")
    androidx.lifecycle.LiveData<List<AccountDelta>> observeIncomingDeltas();

    /** 所有账户的净变化，一次扫表算完，供账户列表与 AI 查询用（口径同 {@link #balanceDelta}）。 */
    @Query("SELECT accountId, CAST(ROUND(SUM(delta), 0) AS INTEGER) AS delta FROM ("
            + "SELECT t.accountId AS accountId, CASE WHEN t.type = 'expense' OR t.type = 'transfer' "
            + "THEN -t.baseAmount ELSE t.baseAmount END * COALESCE(c.rateToCny, 1) AS delta "
            + "FROM transactions t "
            + "LEFT JOIN ledgers l ON l.id = t.ledgerId "
            + "LEFT JOIN currencies c ON c.code = l.currency "
            + "WHERE t.accountId IS NOT NULL "
            + "UNION ALL "
            + "SELECT t.toAccountId AS accountId, t.baseAmount * COALESCE(c.rateToCny, 1) AS delta "
            + "FROM transactions t "
            + "LEFT JOIN ledgers l ON l.id = t.ledgerId "
            + "LEFT JOIN currencies c ON c.code = l.currency "
            + "WHERE t.type = 'transfer' AND t.toAccountId IS NOT NULL) GROUP BY accountId")
    List<AccountDelta> accountDeltas();

    /** 汇率或账本币种变化后重算基准金额用 */
    @Query("SELECT * FROM transactions")
    List<TransactionEntity> allEntities();

    @Query("SELECT * FROM transactions WHERE ledgerId = :ledgerId")
    List<TransactionEntity> entitiesInLedger(long ledgerId);

    @Query("UPDATE transactions SET baseAmount = :baseAmount WHERE id = :id")
    void updateBaseAmount(long id, long baseAmount);

    @Insert
    long insert(TransactionEntity tx);

    @Update
    void update(TransactionEntity tx);

    @Delete
    void delete(TransactionEntity tx);

    @Query("DELETE FROM transactions WHERE id IN (:ids)")
    void deleteByIds(List<Long> ids);

    @Query("SELECT COUNT(*) FROM transactions WHERE ledgerId = :ledgerId")
    int countInLedger(long ledgerId);

    /** 全量恢复前清空 */
    @Query("DELETE FROM transactions")
    void deleteAll();

    @Query("DELETE FROM transactions WHERE ledgerId = :ledgerId")
    void deleteInLedger(long ledgerId);
}
