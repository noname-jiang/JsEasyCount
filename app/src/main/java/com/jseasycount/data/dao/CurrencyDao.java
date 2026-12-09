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
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.jseasycount.data.entity.Currency;

import java.util.List;

@Dao
public interface CurrencyDao {

    @Query("SELECT * FROM currencies ORDER BY sortOrder ASC, code ASC")
    LiveData<List<Currency>> observeAll();

    @Query("SELECT * FROM currencies ORDER BY sortOrder ASC, code ASC")
    List<Currency> all();

    @Query("SELECT * FROM currencies WHERE code = :code LIMIT 1")
    Currency byCode(String code);

    @Query("SELECT COUNT(*) FROM currencies")
    int count();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(Currency currency);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<Currency> currencies);

    @Update
    void update(Currency currency);

    @Query("UPDATE currencies SET rateToCny = :rate, updatedAt = :updatedAt WHERE code = :code")
    void updateRate(String code, double rate, long updatedAt);

    @Delete
    void delete(Currency currency);

    /** 全量恢复前清空 */
    @Query("DELETE FROM currencies")
    void deleteAll();

    /** 被账本引用的数量 */
    @Query("SELECT COUNT(*) FROM ledgers WHERE currency = :code")
    int ledgerUsage(String code);

    /** 被流水引用的数量 */
    @Query("SELECT COUNT(*) FROM transactions WHERE currency = :code")
    int transactionUsage(String code);
}
