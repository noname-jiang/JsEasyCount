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

import com.jseasycount.data.entity.Category;

import java.util.List;

@Dao
public interface CategoryDao {

    @Query("SELECT * FROM categories ORDER BY sortOrder, id")
    LiveData<List<Category>> observeAll();

    @Query("SELECT * FROM categories ORDER BY sortOrder, id")
    List<Category> all();

    @Query("SELECT * FROM categories WHERE kind = :kind ORDER BY sortOrder, id")
    LiveData<List<Category>> observeByKind(String kind);

    @Query("SELECT * FROM categories WHERE kind = :kind ORDER BY sortOrder, id")
    List<Category> byKind(String kind);

    @Query("SELECT * FROM categories WHERE kind = :kind AND parentId IS NULL ORDER BY sortOrder, id")
    List<Category> parents(String kind);

    @Query("SELECT * FROM categories WHERE parentId = :parentId ORDER BY sortOrder, id")
    List<Category> children(long parentId);

    @Query("SELECT * FROM categories WHERE id = :id")
    Category byId(long id);

    @Query("SELECT * FROM categories WHERE name = :name AND kind = :kind ORDER BY level LIMIT 1")
    Category findByName(String name, String kind);

    /** 全量恢复前清空 */
    @Query("DELETE FROM categories")
    void deleteAll();

    @Query("SELECT COUNT(*) FROM categories")
    int count();

    @Insert
    long insert(Category category);

    @Update
    void update(Category category);

    @Delete
    void delete(Category category);

    @Query("DELETE FROM categories WHERE parentId = :parentId")
    void deleteChildren(long parentId);

    @Query("UPDATE transactions SET categoryId = :targetId WHERE categoryId = :sourceId")
    void moveTransactions(long sourceId, long targetId);

    /** 合并重复的父分类时，把子分类挂到保留的那条下 */
    @Query("UPDATE categories SET parentId = :targetId WHERE parentId = :sourceId")
    void moveChildren(long sourceId, long targetId);

    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :categoryId")
    int countTransactions(long categoryId);

    /** 删除分类时把流水改为「未分类」 */
    @Query("UPDATE transactions SET categoryId = NULL WHERE categoryId = :categoryId")
    void clearCategory(long categoryId);

    /** 每个分类的流水笔数，列表页一次性取回后在内存里查表 */
    @Query("SELECT categoryId AS categoryId, COALESCE(SUM(amount), 0) AS total, COUNT(*) AS count "
            + "FROM transactions WHERE categoryId IS NOT NULL GROUP BY categoryId")
    List<com.jseasycount.data.model.CategoryTotal> categoryCounts();
}
