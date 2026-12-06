/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.repo;

import androidx.lifecycle.LiveData;

import com.jseasycount.App;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Tag;

import java.util.List;

public class TagRepository {

    /** 标签默认配色（ARGB），按创建顺序循环取用 */
    public static final int[] COLORS = {
            0xFFF8C91C, 0xFF3B82F6, 0xFF10B981, 0xFFEC4899,
            0xFF8B5CF6, 0xFFF97316, 0xFF14B8A6, 0xFF64748B
    };

    private final AppDatabase db;

    public TagRepository() {
        this(App.get().db());
    }

    /** 供测试注入内存数据库 */
    public TagRepository(AppDatabase db) {
        this.db = db;
    }

    public LiveData<List<Tag>> observeAll() {
        return db.tagDao().observeAll();
    }

    public List<Tag> all() {
        return db.tagDao().all();
    }

    public List<Tag> byIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        return db.tagDao().byIds(ids);
    }

    public long create(String name) {
        List<Tag> existing = all();
        Tag tag = new Tag();
        tag.name = name;
        tag.sortOrder = existing.size();
        tag.color = COLORS[existing.size() % COLORS.length];
        tag.createdAt = System.currentTimeMillis();
        return db.tagDao().insert(tag);
    }

    public Tag byId(long id) {
        return db.tagDao().byId(id);
    }

    public void update(Tag tag) {
        db.tagDao().update(tag);
    }

    /** 每个标签被引用的流水笔数 */
    public androidx.lifecycle.LiveData<java.util.Map<Long, Integer>> observeCounts() {
        return androidx.lifecycle.Transformations.map(db.tagDao().observeCounts(), list -> {
            java.util.Map<Long, Integer> map = new java.util.HashMap<>();
            if (list != null) {
                for (com.jseasycount.data.model.TagCount row : list) {
                    map.put(row.tagId, row.count);
                }
            }
            return map;
        });
    }

    /** 删除标签：先解绑所有流水，再删标签，避免留下孤儿关联 */
    public void delete(Tag tag) {
        db.runInTransaction(() -> {
            db.tagDao().deleteLinks(tag.id);
            db.tagDao().delete(tag);
        });
    }
}
