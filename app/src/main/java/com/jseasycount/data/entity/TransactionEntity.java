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

/** 流水。转账时 categoryId 为空、toAccountId 必填。 */
@Entity(tableName = "transactions",
        indices = {@Index(value = {"ledgerId", "happenedAt"}), @Index("categoryId"), @Index("accountId")})
public class TransactionEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;

    public long ledgerId;

    /** expense / income / transfer */
    @NonNull
    public String type = "expense";

    /** 单位：分 */
    public long amount;

    public Long categoryId;

    public Long accountId;

    public Long toAccountId;

    public long happenedAt;

    public String note;

    /** 不计入收支统计 */
    public boolean excludeFromStats;

    /** 不计入预算用量 */
    public boolean excludeFromBudget;
}
