/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * 币种。code 是内部唯一标识（ISO 代码），界面上只显示中文名称与符号。
 *
 * <p>rateToCny 表示 1 单位该币种折合多少人民币，人民币自身恒为 1。
 * 汇率只影响“折算成账本币种”的统计口径，不改变流水原始金额。</p>
 */
@Entity(tableName = "currencies")
public class Currency {

    @PrimaryKey
    @NonNull
    public String code = "CNY";

    /** 中文名称，如「美元」 */
    @NonNull
    public String name = "";

    /** 符号，如「$」 */
    @NonNull
    public String symbol = "";

    /** 1 单位该币种 = N 人民币 */
    public double rateToCny = 1.0;

    /** 预设的七种主流币种，固定顺序且不允许删除 */
    public boolean preset;

    public int sortOrder;

    /** 汇率最近一次更新时间，0 表示从未更新 */
    public long updatedAt;

    /** 英文名，仅用于添加币种时的联网搜索匹配 */
    public String englishName;
}
