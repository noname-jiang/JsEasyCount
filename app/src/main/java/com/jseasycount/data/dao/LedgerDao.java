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

import com.jseasycount.data.entity.Ledger;

import java.util.List;

@Dao
public interface LedgerDao {

    @Query("SELECT * FROM ledgers ORDER BY id")
    LiveData<List<Ledger>> observeAll();

    @Query("SELECT * FROM ledgers ORDER BY id")
    List<Ledger> all();

    @Query("SELECT * FROM ledgers WHERE id = :id")
    Ledger byId(long id);

    @Query("SELECT * FROM ledgers ORDER BY id LIMIT 1")
    Ledger first();

    /** 全量恢复前清空 */
    @Query("DELETE FROM ledgers")
    void deleteAll();

    @Query("SELECT COUNT(*) FROM ledgers")
    int count();

    @Insert
    long insert(Ledger ledger);

    @Update
    void update(Ledger ledger);

    @Delete
    void delete(Ledger ledger);
}
