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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
        state.carryIn = carryIn(ledgerId, year, month, startDay);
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

    /**
     * 上月结转额：从本月往前逐月累加「可用 − 支出」，上月未开启结转或已花超则归零。
     * 预算一次读全，最多再查 {@link #MAX_CARRY_MONTHS} 个月的支出。
     */
    private long carryIn(long ledgerId, int year, int month, int startDay) {
        Map<String, Budget> budgets = new HashMap<>();
        for (Budget budget : db.budgetDao().byLedger(ledgerId)) {
            budgets.put(budget.year + "/" + budget.month, budget);
        }
        // 先按时间正序攒出连续的预算链，再从最早的一个往回结算，等效于原来的递归
        List<Budget> chain = new ArrayList<>();
        int cursorYear = year;
        int cursorMonth = month;
        for (int i = 0; i < MAX_CARRY_MONTHS; i++) {
            int prevYear = cursorMonth == 1 ? cursorYear - 1 : cursorYear;
            int prevMonth = cursorMonth == 1 ? 12 : cursorMonth - 1;
            Budget prev = budgets.get(prevYear + "/" + prevMonth);
            if (prev == null) {
                break;
            }
            chain.add(prev);
            cursorYear = prevYear;
            cursorMonth = prevMonth;
        }
        long carried = 0;
        for (int i = chain.size() - 1; i >= 0; i--) {
            Budget budget = chain.get(i);
            long left = budget.amount + carried - expense(ledgerId, budget.year, budget.month, startDay);
            carried = budget.carryOver && left > 0 ? left : 0;
        }
        return carried;
    }

    private long expense(long ledgerId, int year, int month, int startDay) {
        Period period = Period.ofMonth(year, month, startDay);
        return db.transactionDao().budgetExpense(ledgerId, period.start, period.end);
    }
}
