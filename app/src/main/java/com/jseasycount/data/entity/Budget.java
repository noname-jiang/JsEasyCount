/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.entity;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** 月度预算。每个账本每月最多一条，(ledgerId, year, month) 唯一。 */
@Entity(tableName = "budgets",
        indices = {@Index(value = {"ledgerId", "year", "month"}, unique = true)})
public class Budget {

    @PrimaryKey(autoGenerate = true)
    public long id;

    public long ledgerId;

    public int year;

    public int month;

    /** 当月基础预算，单位：分 */
    public long amount;

    /** 结余是否结转到下个月 */
    public boolean carryOver;

    public long updatedAt;
}
