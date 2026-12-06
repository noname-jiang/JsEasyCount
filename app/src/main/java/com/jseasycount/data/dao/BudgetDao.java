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

import com.jseasycount.data.entity.Budget;

import java.util.List;

@Dao
public interface BudgetDao {

    @Query("SELECT * FROM budgets WHERE ledgerId = :ledgerId AND year = :year AND month = :month")
    Budget byMonth(long ledgerId, int year, int month);

    /** 全量恢复前清空 */
    @Query("SELECT * FROM budgets ORDER BY ledgerId, year, month")
    List<Budget> all();

    @Query("DELETE FROM budgets")
    void deleteAll();

    @Query("SELECT * FROM budgets WHERE ledgerId = :ledgerId ORDER BY year, month")
    List<Budget> byLedger(long ledgerId);

    @Query("SELECT * FROM budgets WHERE ledgerId = :ledgerId ORDER BY year, month")
    LiveData<List<Budget>> observeByLedger(long ledgerId);

    @Insert
    long insert(Budget budget);

    @Update
    void update(Budget budget);

    @Delete
    void delete(Budget budget);

    @Query("DELETE FROM budgets WHERE ledgerId = :ledgerId")
    void deleteInLedger(long ledgerId);

    /** 账本合并时把预算迁到目标账本（同月已存在则丢弃来源记录） */
    @Query("UPDATE OR IGNORE budgets SET ledgerId = :targetId WHERE ledgerId = :sourceId")
    void moveToLedger(long sourceId, long targetId);

    @Query("DELETE FROM budgets WHERE ledgerId = :ledgerId")
    void dropForLedger(long ledgerId);
}
