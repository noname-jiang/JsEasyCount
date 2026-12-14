/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.model;

import com.jseasycount.R;
import com.jseasycount.util.L10n;

import androidx.room.Embedded;

import com.jseasycount.data.entity.TransactionEntity;

/** 列表/详情用的流水投影：流水本体 + 分类/账户/标签名称。 */
public class TxRow {

    @Embedded
    public TransactionEntity tx;

    public String categoryName;

    /** 父分类名：分类挂在父分类下时用于显示「父分类-子分类」 */
    public String categoryParentName;

    public String categoryIcon;

    public Long categoryParentId;

    public String accountName;

    public String toAccountName;

    /** 空格分隔的标签名，用于列表展示 */
    public String tagNames;

    public String displayTitle() {
        if (categoryName != null) {
            return categoryParentName == null ? categoryName : categoryParentName + "-" + categoryName;
        }
        if (tx.note != null && !tx.note.trim().isEmpty()) {
            return tx.note;
        }
        return L10n.s(R.string.type_transfer);
    }
}
