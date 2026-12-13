/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** 分类。level=1 为父分类（parentId 为空），level=2 为子分类。 */
@Entity(tableName = "categories", indices = {@Index("parentId"), @Index("kind")})
public class Category {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String name = "";

    /** expense / income */
    @NonNull
    public String kind = "expense";

    /** 图标（当前批次用字符图标） */
    public String icon;

    public int sortOrder;

    public Long parentId;

    public int level = 1;

    /**
     * 预设项的语言无关身份（值等于文案资源名，如 {@code cat_dining}）。
     * 每次启动按当前语言把预设项改写成对应文案；用户自建分类为 null，永不被翻译。
     */
    public String seedKey;

    public Category() {
    }

    /** 便捷构造器，仅供业务代码新建分类；Room 取无参构造器，这里显式忽略以免编译告警 */
    @androidx.room.Ignore
    public Category(String name, String kind, String icon, int sortOrder, Long parentId, int level) {
        this.name = name;
        this.kind = kind;
        this.icon = icon;
        this.sortOrder = sortOrder;
        this.parentId = parentId;
        this.level = level;
    }

    public boolean isParent() {
        return parentId == null;
    }
}
