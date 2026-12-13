/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** 账本。本位币与自定义月起始日决定统计与预算口径。 */
@Entity(tableName = "ledgers")
public class Ledger {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String name = "";

    @NonNull
    public String currency = "CNY";

    /** personal / shared，本轮只支持 personal */
    @NonNull
    public String type = "personal";

    public long createdAt;

    /** 1-28，1 表示自然月 */
    public int monthStartDay = 1;

    /** 预设项身份（文案资源名），用户自建账本为 null */
    public String seedKey;
}
