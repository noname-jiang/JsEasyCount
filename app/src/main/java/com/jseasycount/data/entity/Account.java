/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** 账户。余额 = 初始余额 + 收入 - 支出 - 转出 + 转入。 */
@Entity(tableName = "accounts")
public class Account {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String name = "";

    @NonNull
    public String type = "cash";

    @NonNull
    public String currency = "CNY";

    /** 单位：分 */
    public long initialBalance;

    public int sortOrder;

    public boolean hidden;

    /** 信用额度（分） */
    public Long creditLimit;

    /** 账单日 1-28 */
    public Integer billingDay;

    /** 还款日 1-28 */
    public Integer paymentDueDay;

    public String bankName;

    public String cardLastFour;

    public String note;

    public long createdAt;

    /** 预设项身份（文案资源名），用户自建账户为 null */
    public String seedKey;}
