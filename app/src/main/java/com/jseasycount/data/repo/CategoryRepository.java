/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.repo;

import androidx.lifecycle.LiveData;

import com.jseasycount.App;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Category;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CategoryRepository {

    private final AppDatabase db;

    public CategoryRepository() {
        this(App.get().db());
    }

    /** 供测试注入内存数据库 */
    public CategoryRepository(AppDatabase db) {
        this.db = db;
    }

    public LiveData<List<Category>> observeAll() {
        return db.categoryDao().observeAll();
    }

    public LiveData<List<Category>> observeByKind(String kind) {
        return db.categoryDao().observeByKind(kind);
    }

    public List<Category> all() {
        return db.categoryDao().all();
    }

    public List<Category> byKind(String kind) {
        return db.categoryDao().byKind(kind);
    }

    public List<Category> parents(String kind) {
        return db.categoryDao().parents(kind);
    }

    public List<Category> children(long parentId) {
        return db.categoryDao().children(parentId);
    }

    public Category byId(long id) {
        return db.categoryDao().byId(id);
    }

    public Category findByName(String name, String kind) {
        return db.categoryDao().findByName(name, kind);
    }

    /** 父分类 id -> 子分类列表，保持 sortOrder 顺序 */
    public Map<Long, List<Category>> childrenByParent(String kind) {
        Map<Long, List<Category>> map = new LinkedHashMap<>();
        for (Category category : byKind(kind)) {
            if (category.parentId != null) {
                List<Category> list = map.get(category.parentId);
                if (list == null) {
                    list = new ArrayList<>();
                    map.put(category.parentId, list);
                }
                list.add(category);
            }
        }
        return map;
    }

    public long create(String name, String kind, String icon, Long parentId) {
        int level = parentId == null ? 1 : 2;
        int sortOrder = 0;
        for (Category category : byKind(kind)) {
            sortOrder = Math.max(sortOrder, category.sortOrder);
        }
        Category category = new Category(name, kind, icon, sortOrder + 10, parentId, level);
        return db.categoryDao().insert(category);
    }

    public void update(Category category) {
        db.categoryDao().update(category);
    }

    /** 每个分类的流水笔数（后台线程调用） */
    public Map<Long, Integer> countsById() {
        Map<Long, Integer> map = new java.util.HashMap<>();
        for (com.jseasycount.data.model.CategoryTotal total : db.categoryDao().categoryCounts()) {
            map.put(total.categoryId, total.count);
        }
        return map;
    }

    /**
     * 同级内上移/下移。delta 为 -1 或 +1，越界时忽略。
     * 重排后按 10 的步长重写 sortOrder，避免历史数据里相等值导致顺序抖动。
     */
    public void move(Category category, int delta) {
        List<Category> siblings = category.isParent()
                ? parents(category.kind) : children(category.parentId);
        int index = -1;
        for (int i = 0; i < siblings.size(); i++) {
            if (siblings.get(i).id == category.id) {
                index = i;
                break;
            }
        }
        int target = index + delta;
        if (index < 0 || target < 0 || target >= siblings.size()) {
            return;
        }
        Category other = siblings.get(target);
        siblings.set(target, siblings.get(index));
        siblings.set(index, other);
        db.runInTransaction(() -> {
            for (int i = 0; i < siblings.size(); i++) {
                Category item = siblings.get(i);
                item.sortOrder = (i + 1) * 10;
                db.categoryDao().update(item);
            }
        });
    }

    /**
     * 删除分类：子分类随之删除；流水按 moveToId 迁移，moveToId 为空时改为「未分类」。
     */
    public void delete(Category category, Long moveToId) {
        db.runInTransaction(() -> {
            List<Category> kids = category.isParent()
                    ? children(category.id) : java.util.Collections.emptyList();
            if (moveToId != null) {
                for (Category child : kids) {
                    db.categoryDao().moveTransactions(child.id, moveToId);
                }
                db.categoryDao().moveTransactions(category.id, moveToId);
            } else {
                for (Category child : kids) {
                    db.categoryDao().clearCategory(child.id);
                }
                db.categoryDao().clearCategory(category.id);
            }
            for (Category child : kids) {
                db.categoryDao().delete(child);
            }
            db.categoryDao().delete(category);
        });
    }

    /** 删除分类：子分类一并删除前先把流水挪到目标分类 */
    public void deleteWithMoves(Category category, Long moveToId) {
        db.runInTransaction(() -> {
            if (category.isParent()) {
                for (Category child : children(category.id)) {
                    if (moveToId != null) {
                        db.categoryDao().moveTransactions(child.id, moveToId);
                    }
                    db.categoryDao().delete(child);
                }
            }
            if (moveToId != null) {
                db.categoryDao().moveTransactions(category.id, moveToId);
            }
            db.categoryDao().delete(category);
        });
    }

    public int countTransactions(long categoryId) {
        return db.categoryDao().countTransactions(categoryId);
    }
}
