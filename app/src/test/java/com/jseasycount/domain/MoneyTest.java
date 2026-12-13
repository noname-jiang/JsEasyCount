package com.jseasycount.domain;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Locale;

/**
 * 金额格式化的边界：小数舍入、千分位、符号与遮罩。
 * 固定 Locale，避免 DecimalFormat 跟随运行环境的区域设置改变分隔符。
 */
public class MoneyTest {

    private Locale original;

    @Before
    public void pinLocale() {
        original = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @After
    public void restoreLocale() {
        Locale.setDefault(original);
    }

    @Test
    public void parseReadsPlainDecimals() {
        assertEquals(1234L, Money.parse("12.34"));
        assertEquals(0L, Money.parse("0"));
        assertEquals(-500L, Money.parse("-5"));
    }

    @Test
    public void parseIgnoresSeparatorsAndSymbols() {
        assertEquals(123450L, Money.parse("1,234.5"));
        assertEquals(123450L, Money.parse("1，234.5"));
        assertEquals(8800L, Money.parse("¥88"));
    }

    @Test
    public void parseRoundsHalfUpToCents() {
        assertEquals(1235L, Money.parse("12.345"));
        assertEquals(1L, Money.parse("0.005"));
    }

    @Test
    public void parseReturnsZeroForUnusableInput() {
        assertEquals(0L, Money.parse(null));
        assertEquals(0L, Money.parse(""));
        assertEquals(0L, Money.parse("."));
        assertEquals(0L, Money.parse("-"));
        assertEquals(0L, Money.parse("abc"));
    }

    @Test
    public void plainKeepsTwoDecimalsAndGroupsThousands() {
        assertEquals("0.00", Money.plain(0L));
        assertEquals("12.34", Money.plain(1234L));
        assertEquals("1,234,567.89", Money.plain(123456789L));
        assertEquals("5.00", Money.plain(500L));
    }

    @Test
    public void toDecimalMovesPointLeft() {
        assertEquals("12.34", Money.toDecimal(1234L).toPlainString());
        assertEquals("-0.05", Money.toDecimal(-5L).toPlainString());
    }

    @Test
    public void formatPrependsCurrencySymbol() {
        assertEquals("¥12.34", Money.format(1234L, "CNY"));
    }

    @Test
    public void signedUsesDirectionForSign() {
        assertEquals("-¥12.34", Money.signed(1234L, "CNY", "expense"));
        assertEquals("+¥12.34", Money.signed(1234L, "CNY", "income"));
        assertEquals("-¥12.34", Money.signed(-1234L, "CNY", "expense"));
    }

    @Test
    public void maskHidesFormattedAmount() {
        assertEquals("****", Money.mask("¥12.34", true));
        assertEquals("¥12.34", Money.mask("¥12.34", false));
    }
}
