package com.jseasycount.domain;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 账期区间：自定义月起始日、跨年、标签月归属与天数。 */
public class PeriodTest {

    private static long noon(int year, int month, int day) {
        return Period.atStartOfDay(year, month, day) + 12L * 3600 * 1000;
    }

    @Test
    public void clampStartDayKeepsOneToTwentyEight() {
        assertEquals(1, Period.clampStartDay(0));
        assertEquals(1, Period.clampStartDay(-5));
        assertEquals(1, Period.clampStartDay(1));
        assertEquals(15, Period.clampStartDay(15));
        assertEquals(28, Period.clampStartDay(28));
        assertEquals(28, Period.clampStartDay(31));
    }

    @Test
    public void naturalMonthIsHalfOpen() {
        Period period = Period.ofMonth(2026, 12, 1);
        assertEquals(Period.atStartOfDay(2026, 12, 1), period.start);
        assertEquals(Period.atStartOfDay(2027, 1, 1), period.end);
        assertEquals(31, period.days());
    }

    @Test
    public void customStartDayShiftsBothEnds() {
        Period period = Period.ofMonth(2026, 12, 15);
        assertEquals(Period.atStartOfDay(2026, 12, 15), period.start);
        assertEquals(Period.atStartOfDay(2027, 1, 15), period.end);
    }

    @Test
    public void startDayBeyondTwentyEightFallsBackToTwentyEight() {
        Period period = Period.ofMonth(2026, 2, 31);
        assertEquals(Period.atStartOfDay(2026, 2, 28), period.start);
        assertEquals(Period.atStartOfDay(2026, 3, 28), period.end);
    }

    @Test
    public void yearPeriodCoversTwelveMonths() {
        Period period = Period.ofYear(2026, 1);
        assertEquals(Period.atStartOfDay(2026, 1, 1), period.start);
        assertEquals(Period.atStartOfDay(2027, 1, 1), period.end);
        assertEquals(365, period.days());
    }

    @Test
    public void allPeriodCoversEverything() {
        Period period = Period.ofAll();
        assertEquals(0L, period.start);
        assertEquals(Long.MAX_VALUE, period.end);
    }

    @Test
    public void customRangeEndsAfterLastDay() {
        long start = Period.atStartOfDay(2026, 12, 1);
        long lastDay = Period.atStartOfDay(2026, 12, 7);
        Period period = Period.custom(start, lastDay);
        assertEquals(start, period.start);
        assertEquals(Period.atStartOfDay(2026, 12, 8), period.end);
        assertEquals(7, period.days());
    }

    @Test
    public void labelMonthDependsOnStartDay() {
        int[] beforeBoundary = Period.labelFor(noon(2026, 12, 10), 15);
        assertArrayEquals(new int[]{2026, 11}, beforeBoundary);

        int[] onBoundary = Period.labelFor(noon(2026, 12, 15), 15);
        assertArrayEquals(new int[]{2026, 12}, onBoundary);

        int[] afterBoundary = Period.labelFor(noon(2026, 12, 20), 15);
        assertArrayEquals(new int[]{2026, 12}, afterBoundary);
    }

    @Test
    public void naturalMonthBoundaryIgnoresStartDaySetting() {
        assertArrayEquals(new int[]{2026, 12}, Period.labelFor(noon(2026, 12, 1), 1));
        assertArrayEquals(new int[]{2026, 12}, Period.labelFor(noon(2026, 12, 31), 0));
    }

    @Test
    public void startOfDayIsBeforeNoon() {
        long start = Period.atStartOfDay(2026, 12, 13);
        assertTrue(start < noon(2026, 12, 13));
        assertEquals(start, Period.dayStart(noon(2026, 12, 13)));
    }
}
