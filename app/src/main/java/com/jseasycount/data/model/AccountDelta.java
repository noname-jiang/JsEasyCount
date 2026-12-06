/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.model;

/** 账户余额增量聚合行：某账户所有流水的净变化（分）。 */
public class AccountDelta {

    public long accountId;

    public long delta;
}
