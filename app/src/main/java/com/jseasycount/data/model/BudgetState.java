/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.model;

/** 某个月的预算快照：基础预算 + 上月结转 + 本月已用。金额单位：分。 */
public class BudgetState {

    public int year;

    public int month;

    /** 本月自己设置的预算（不含结转） */
    public long base;

    /** 上月结转进来的额度 */
    public long carryIn;

    /** 本月是否有预算记录（或结转后仍有额度） */
    public boolean exists;

    /** 本月「结余结转到下月」开关 */
    public boolean carryOver;

    /** 本月已用（支出，排除不计入预算的流水） */
    public long used;

    public long total() {
        return base + carryIn;
    }

    public long remaining() {
        return total() - used;
    }

    /** 0-100，超过 100 表示超支 */
    public int percent() {
        long total = total();
        if (total <= 0) {
            return 0;
        }
        return (int) Math.min(100, Math.round(used * 100.0 / total));
    }

    public int rawPercent() {
        long total = total();
        if (total <= 0) {
            return 0;
        }
        return (int) Math.round(used * 100.0 / total);
    }

    public boolean exceeded() {
        return exists && used > total();
    }
}
