/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.domain;

import com.jseasycount.R;
import com.jseasycount.util.L10n;

import java.util.Calendar;

/**
 * 账期计算。all periods are [start, end) 半开区间。
 * monthStartDay 支持自定义月起始日（1-28），1 表示自然月。
 */
public final class Period {

    public final long start;
    public final long end;

    public Period(long start, long end) {
        this.start = start;
        this.end = end;
    }

    public static int clampStartDay(int startDay) {
        if (startDay < 1) {
            return 1;
        }
        return Math.min(startDay, 28);
    }

    /** month 取 1-12 */
    public static Period ofMonth(int year, int month, int startDay) {
        int sd = clampStartDay(startDay);
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, sd, 0, 0, 0);
        long start = c.getTimeInMillis();
        c.add(Calendar.MONTH, 1);
        return new Period(start, c.getTimeInMillis());
    }

    public static Period ofYear(int year, int startDay) {
        long start = ofMonth(year, 1, startDay).start;
        long end = ofMonth(year + 1, 1, startDay).start;
        return new Period(start, end);
    }

    public static Period ofAll() {
        return new Period(0L, Long.MAX_VALUE);
    }

    public static Period custom(long startInclusive, long endInclusive) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(endInclusive);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_MONTH, 1);
        return new Period(startInclusive, c.getTimeInMillis());
    }

    public long days() {
        return Math.max(1, Math.round((end - start) / 86400000.0));
    }

    /** 某时间点落在哪个"标签月"，返回 {year, month} */
    public static int[] labelFor(long time, int startDay) {
        int sd = clampStartDay(startDay);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(time);
        if (sd <= 1 || c.get(Calendar.DAY_OF_MONTH) >= sd) {
            return new int[]{c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1};
        }
        c.add(Calendar.MONTH, -1);
        return new int[]{c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1};
    }

    public static long dayStart(long time) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(time);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    public static long atStartOfDay(int year, int month, int day) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, day, 0, 0, 0);
        return c.getTimeInMillis();
    }

    public static String label(int year, int month) {
        return L10n.monthLabel(year, month);
    }
}
