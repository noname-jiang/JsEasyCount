/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.model;

import java.util.ArrayList;
import java.util.List;

/** 分类排行节点：一级分类汇总，children 为二级明细。 */
public class CatNode {

    public long id;

    public String name;

    public String icon;

    public long total;

    public int count;

    public final List<CatNode> children = new ArrayList<>();

    public CatNode(long id, String name, String icon) {
        this.id = id;
        this.name = name;
        this.icon = icon;
    }
}
