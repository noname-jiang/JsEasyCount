/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.entity;

import androidx.room.Entity;
import androidx.room.Index;

/** 流水与标签的多对多关联。 */
@Entity(tableName = "transaction_tags", primaryKeys = {"transactionId", "tagId"}, indices = {@Index("tagId")})
public class TransactionTag {

    public long transactionId;

    public long tagId;

    public TransactionTag(long transactionId, long tagId) {
        this.transactionId = transactionId;
        this.tagId = tagId;
    }
}
