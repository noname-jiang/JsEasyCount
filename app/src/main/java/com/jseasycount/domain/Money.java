/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;

/**
 * 金额统一以"分"(long) 存储与计算，仅在格式化/解析的边界转换为 BigDecimal。
 */
public final class Money {

    private Money() {
    }

    /** 符号统一走币种目录，随账本/流水币种自动切换，也支持用户添加的币种。 */
    public static String symbol(String currency) {
        return Currencies.symbol(currency);
    }

    /** 12.34 -> 1234 */
    public static long parse(String text) {
        if (text == null) {
            return 0L;
        }
        String cleaned = text.replace(",", "").replace("，", "").replaceAll("[^0-9.\\-]", "");
        if (cleaned.isEmpty() || "-".equals(cleaned) || ".".equals(cleaned)) {
            return 0L;
        }
        try {
            return new BigDecimal(cleaned).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    public static BigDecimal toDecimal(long cents) {
        return BigDecimal.valueOf(cents).movePointLeft(2);
    }

    /** 1234 -> "12.34"，带千分位 */
    public static String plain(long cents) {
        DecimalFormat format = new DecimalFormat("#,##0.00");
        return format.format(toDecimal(cents));
    }

    /** 1234 -> "¥12.34" */
    public static String format(long cents, String currency) {
        return symbol(currency) + plain(cents);
    }

    /** 收支展示：支出带负号，收入带正号 */
    public static String signed(long cents, String currency, String type) {
        String value = plain(Math.abs(cents));
        String sign = "income".equals(type) ? "+" : "-";
        return sign + symbol(currency) + value;
    }

    public static String mask(String formatted, boolean hide) {
        return hide ? "****" : formatted;
    }
}
