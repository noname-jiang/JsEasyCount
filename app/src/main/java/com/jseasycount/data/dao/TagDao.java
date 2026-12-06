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

import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.entity.TransactionTag;

import java.util.List;

@Dao
public interface TagDao {

    @Query("SELECT * FROM tags ORDER BY sortOrder, id")
    LiveData<List<Tag>> observeAll();

    @Query("SELECT * FROM tags ORDER BY sortOrder, id")
    List<Tag> all();

    @Query("SELECT * FROM tags WHERE id IN (:ids)")
    List<Tag> byIds(List<Long> ids);

    /** 全量恢复前清空标签与关联 */
    @Query("DELETE FROM transaction_tags")
    void deleteAllLinks();

    @Query("DELETE FROM tags")
    void deleteAll();

    @Query("SELECT * FROM tags WHERE id = :id")
    Tag byId(long id);

    /** 每个标签被多少条流水引用 */
    @Query("SELECT tagId AS tagId, COUNT(*) AS count FROM transaction_tags GROUP BY tagId")
    LiveData<List<com.jseasycount.data.model.TagCount>> observeCounts();

    @Query("SELECT * FROM transaction_tags")
    List<TransactionTag> allLinks();

    @Query("DELETE FROM transaction_tags WHERE tagId = :tagId")
    void deleteLinks(long tagId);

    @Insert
    long insert(Tag tag);

    @Update
    void update(Tag tag);

    @Delete
    void delete(Tag tag);

    @Insert
    void link(TransactionTag link);

    @Insert
    void linkAll(List<TransactionTag> links);

    @Query("DELETE FROM transaction_tags WHERE transactionId = :transactionId")
    void clearLinks(long transactionId);

    @Query("SELECT tagId FROM transaction_tags WHERE transactionId = :transactionId")
    List<Long> tagIdsOf(long transactionId);

    @Query("SELECT COUNT(*) FROM transaction_tags WHERE tagId = :tagId")
    int countLinks(long tagId);
}
