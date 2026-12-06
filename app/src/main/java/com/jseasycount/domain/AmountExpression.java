/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * 金额键盘表达式求值，支持 + - × ÷ 与小数，遵循先乘除后加减。
 * 输入非法时返回 null，由调用方决定是否回退到上一次有效值。
 */
public final class AmountExpression {

    private AmountExpression() {
    }

    public static BigDecimal eval(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.replace("×", "*").replace("÷", "/").replace("−", "-").replace(" ", "");
        if (s.isEmpty()) {
            return null;
        }
        Deque<BigDecimal> values = new ArrayDeque<>();
        Deque<Character> ops = new ArrayDeque<>();
        int i = 0;
        boolean expectNumber = true;
        while (i < s.length()) {
            char ch = s.charAt(i);
            if (ch >= '0' && ch <= '9' || ch == '.') {
                if (!expectNumber) {
                    return null;
                }
                int j = i;
                while (j < s.length() && (s.charAt(j) >= '0' && s.charAt(j) <= '9' || s.charAt(j) == '.')) {
                    j++;
                }
                String number = s.substring(i, j);
                if (number.chars().filter(c -> c == '.').count() > 1 || ".".equals(number)) {
                    return null;
                }
                try {
                    values.push(new BigDecimal(number));
                } catch (NumberFormatException e) {
                    return null;
                }
                i = j;
                expectNumber = false;
            } else if (ch == '+' || ch == '-' || ch == '*' || ch == '/') {
                if (expectNumber) {
                    return null;
                }
                while (!ops.isEmpty() && precedence(ops.peek()) >= precedence(ch)) {
                    if (!apply(values, ops.pop())) {
                        return null;
                    }
                }
                ops.push(ch);
                i++;
                expectNumber = true;
            } else {
                return null;
            }
        }
        if (expectNumber) {
            return null;
        }
        while (!ops.isEmpty()) {
            if (!apply(values, ops.pop())) {
                return null;
            }
        }
        return values.size() == 1 ? values.pop() : null;
    }

    /** 求值并转换为分；非法返回 null */
    public static Long evalToCents(String raw) {
        BigDecimal value = eval(raw);
        if (value == null) {
            return null;
        }
        return value.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValue();
    }

    private static int precedence(char op) {
        return op == '*' || op == '/' ? 2 : 1;
    }

    private static boolean apply(Deque<BigDecimal> values, char op) {
        if (values.size() < 2) {
            return false;
        }
        BigDecimal b = values.pop();
        BigDecimal a = values.pop();
        switch (op) {
            case '+':
                values.push(a.add(b));
                return true;
            case '-':
                values.push(a.subtract(b));
                return true;
            case '*':
                values.push(a.multiply(b));
                return true;
            case '/':
                if (b.signum() == 0) {
                    return false;
                }
                values.push(a.divide(b, MathContext.DECIMAL64));
                return true;
            default:
                return false;
        }
    }
}
