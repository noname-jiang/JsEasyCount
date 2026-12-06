/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.repo;

import com.jseasycount.App;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Budget;
import com.jseasycount.data.model.BudgetState;
import com.jseasycount.domain.Period;

import java.util.List;

/**
 * 月度预算。结转规则：
 * 某月可用额度 = 该月基础预算 + 上月结转；上月结转 = 上月可用额度 − 上月支出（仅当上月开启结转且为正）。
 * 只往前追溯 {@link #MAX_CARRY_MONTHS} 个月，避免历史数据无限递归。
 */
public class BudgetRepository {

    private static final int MAX_CARRY_MONTHS = 24;

    private final AppDatabase db = App.get().db();

    public Budget byMonth(long ledgerId, int year, int month) {
        return db.budgetDao().byMonth(ledgerId, year, month);
    }

    public List<Budget> byLedger(long ledgerId) {
        return db.budgetDao().byLedger(ledgerId);
    }

    /** 计算某个月的预算快照；无预算且无结转时 exists=false */
    public BudgetState state(long ledgerId, int year, int month, int monthStartDay) {
        int startDay = Period.clampStartDay(monthStartDay);
        BudgetState state = new BudgetState();
        state.year = year;
        state.month = month;

        Budget budget = db.budgetDao().byMonth(ledgerId, year, month);
        if (budget != null) {
            state.base = budget.amount;
            state.carryOver = budget.carryOver;
        }
        state.carryIn = carryIn(ledgerId, year, month, startDay, MAX_CARRY_MONTHS);
        state.exists = budget != null || state.carryIn > 0;
        state.used = expense(ledgerId, year, month, startDay);
        return state;
    }

    /** 保存或更新某月预算；amount <= 0 视为删除 */
    public void save(long ledgerId, int year, int month, long amount, boolean carryOver) {
        Budget existing = db.budgetDao().byMonth(ledgerId, year, month);
        if (amount <= 0) {
            if (existing != null) {
                db.budgetDao().delete(existing);
            }
            return;
        }
        if (existing == null) {
            Budget budget = new Budget();
            budget.ledgerId = ledgerId;
            budget.year = year;
            budget.month = month;
            budget.amount = amount;
            budget.carryOver = carryOver;
            budget.updatedAt = System.currentTimeMillis();
            db.budgetDao().insert(budget);
        } else {
            existing.amount = amount;
            existing.carryOver = carryOver;
            existing.updatedAt = System.currentTimeMillis();
            db.budgetDao().update(existing);
        }
    }

    public void delete(long ledgerId, int year, int month) {
        Budget existing = db.budgetDao().byMonth(ledgerId, year, month);
        if (existing != null) {
            db.budgetDao().delete(existing);
        }
    }

    /** 上月结转额：递归计算上月可用 − 上月支出，上月未开启结转则为 0 */
    private long carryIn(long ledgerId, int year, int month, int startDay, int depth) {
        if (depth <= 0) {
            return 0;
        }
        int prevYear = month == 1 ? year - 1 : year;
        int prevMonth = month == 1 ? 12 : month - 1;
        Budget prev = db.budgetDao().byMonth(ledgerId, prevYear, prevMonth);
        if (prev == null) {
            return 0;
        }
        long prevTotal = prev.amount + carryIn(ledgerId, prevYear, prevMonth, startDay, depth - 1);
        long left = prevTotal - expense(ledgerId, prevYear, prevMonth, startDay);
        return prev.carryOver && left > 0 ? left : 0;
    }

    private long expense(long ledgerId, int year, int month, int startDay) {
        Period period = Period.ofMonth(year, month, startDay);
        return db.transactionDao().budgetExpense(ledgerId, period.start, period.end);
    }
}
