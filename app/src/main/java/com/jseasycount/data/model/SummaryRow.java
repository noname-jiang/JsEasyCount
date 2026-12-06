/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.model;

/** 区间收支汇总：按 type 分组的合计与笔数。 */
public class SummaryRow {

    public String type;

    public long total;

    public int count;
}
