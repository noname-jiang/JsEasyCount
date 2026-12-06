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

import com.jseasycount.data.entity.Account;

import java.util.List;

@Dao
public interface AccountDao {

    @Query("SELECT * FROM accounts ORDER BY sortOrder, id")
    LiveData<List<Account>> observeAll();

    @Query("SELECT * FROM accounts WHERE hidden = 0 ORDER BY sortOrder, id")
    LiveData<List<Account>> observeVisible();

    @Query("SELECT * FROM accounts ORDER BY sortOrder, id")
    List<Account> all();

    @Query("SELECT * FROM accounts WHERE hidden = 0 ORDER BY sortOrder, id")
    List<Account> visible();

    @Query("SELECT * FROM accounts WHERE id = :id")
    Account byId(long id);

    @Query("SELECT COUNT(*) FROM accounts")
    int count();

    /** 全量恢复前清空 */
    @Query("DELETE FROM accounts")
    void deleteAll();

    @Query("SELECT COALESCE(MAX(sortOrder), 0) FROM accounts")
    int maxSortOrder();

    @Insert
    long insert(Account account);

    @Update
    void update(Account account);

    @Delete
    void delete(Account account);
}
