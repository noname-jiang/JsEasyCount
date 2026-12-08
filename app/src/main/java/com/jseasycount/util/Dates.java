/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.util;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 全 App 共用的日期格式与解析。账本里只出现这几种日期串，
 * 统一在这里维护，避免各页面重复 new SimpleDateFormat。
 */
public final class Dates {

    /** 记一笔、明细、备份内容里统一使用的「日」格式 */
    public static final String DAY = "yyyy-MM-dd";

    /** 备份包文件名里的时间戳格式：jseasycount-yyyyMMdd-HHmm.zip */
    public static final String STAMP = "yyyyMMdd-HHmm";

    private Dates() {
    }

    public static String day(long millis) {
        return of(DAY, millis);
    }

    public static String stamp(long millis) {
        return of(STAMP, millis);
    }

    public static String of(String pattern, long millis) {
        return new SimpleDateFormat(pattern, Locale.US).format(new Date(millis));
    }

    /** 解析 {@link #DAY} 格式的日期串，失败返回 -1。 */
    public static long parseDay(String value) {
        if (value == null) {
            return -1L;
        }
        try {
            SimpleDateFormat format = new SimpleDateFormat(DAY, Locale.US);
            format.setLenient(false);
            Date date = format.parse(value);
            return date == null ? -1L : date.getTime();
        } catch (Exception e) {
            return -1L;
        }
    }
}