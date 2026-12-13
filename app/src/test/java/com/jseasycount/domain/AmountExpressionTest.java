package com.jseasycount.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.math.BigDecimal;

/** 记账键盘表达式求值：优先级、非法输入、除零与分单位换算。 */
public class AmountExpressionTest {

    @Test
    public void multipliesBeforeAdding() {
        assertEquals(new BigDecimal("7"), AmountExpression.eval("1+2*3"));
        assertEquals(new BigDecimal("5"), AmountExpression.eval("2×3-1"));
    }

    @Test
    public void acceptsKeyboardSymbols() {
        assertEquals(new BigDecimal("2.5"), AmountExpression.eval("10÷4"));
        assertEquals(new BigDecimal("6"), AmountExpression.eval("2×3"));
    }

    @Test
    public void keepsDecimalPrecision() {
        assertEquals(new BigDecimal("0.3"), AmountExpression.eval("0.1+0.2"));
    }

    @Test
    public void rejectsIncompleteOrMalformedInput() {
        assertNull(AmountExpression.eval(null));
        assertNull(AmountExpression.eval(""));
        assertNull(AmountExpression.eval("1+"));
        assertNull(AmountExpression.eval("+1"));
        assertNull(AmountExpression.eval("1.2.3"));
        assertNull(AmountExpression.eval("1..2"));
        assertNull(AmountExpression.eval("abc"));
        assertNull(AmountExpression.eval("(1+2)"));
    }

    @Test
    public void rejectsDivisionByZero() {
        assertNull(AmountExpression.eval("1/0"));
        assertNull(AmountExpression.eval("5÷0.0"));
    }

    @Test
    public void singleNumberIsItsOwnValue() {
        assertEquals(new BigDecimal("12"), AmountExpression.eval("12"));
        assertEquals(new BigDecimal("12.34"), AmountExpression.eval("12.34"));
    }

    @Test
    public void evalToCentsRoundsHalfUp() {
        assertEquals(Long.valueOf(250L), AmountExpression.evalToCents("10÷4"));
        assertEquals(Long.valueOf(1L), AmountExpression.evalToCents("0.005"));
        assertEquals(Long.valueOf(0L), AmountExpression.evalToCents("0"));
        assertNull(AmountExpression.evalToCents("1/0"));
    }
}
