/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.util;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.os.LocaleList;

import com.jseasycount.domain.Period;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 语言与文案：中英文双语文案 + 本地化日期格式。
 *
 * <p>文案以 values/strings.xml（英文）为默认，values-zh/strings.xml 提供中文。
 * 语言偏好支持跟随系统、简体中文、English 三档。
 * Activity 通过 {@link #wrap(Context)} 应用语言与字号；
 * 非 Context 场景（领域类、适配器）用 {@link #s(int)} / {@link #fmt(int, Object...)} 取文案。</p>
 *
 * <p>两个静态 Context 字段都来自 Application（{@code getApplicationContext()} 与其包装），
 * 生命周期与应用一致，不构成泄漏；语言切换是应用内自选语言，不经 Play 分包下载语言资源。</p>
 */
@SuppressLint({"StaticFieldLeak", "AppBundleLocaleChanges"})
public final class L10n {

    public static final String SYSTEM = "system";
    public static final String ZH = "zh";
    public static final String EN = "en";

    private static Context appContext;

    private static Context cached;

    private L10n() {
    }

    public static void init(Context context) {
        appContext = context.getApplicationContext();
        refresh();
    }

    /** 语言切换后调用，重建缓存的本地化上下文。 */
    public static void refresh() {
        cached = appContext == null ? null : wrap(appContext);
    }

    /** 按当前语言偏好与字号包装 Context（Activity 的 attachBaseContext 使用）。 */
    public static Context wrap(Context base) {
        if (base == null) {
            return null;
        }
        Prefs prefs = Prefs.get(base);
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        boolean changed = false;

        float scale = prefs.fontScale();
        if (Math.abs(scale - 1f) >= 0.01f) {
            configuration.fontScale = scale;
            changed = true;
        }

        Locale locale = localeOf(prefs.language());
        if (locale != null) {
            configuration.setLocale(locale);
            configuration.setLocales(new LocaleList(locale));
            changed = true;
        }
        return changed ? base.createConfigurationContext(configuration) : base;
    }

    private static Locale localeOf(String language) {
        if (ZH.equals(language)) {
            return Locale.SIMPLIFIED_CHINESE;
        }
        if (EN.equals(language)) {
            return Locale.ENGLISH;
        }
        return null;
    }

    private static Context ctx() {
        if (cached == null && appContext != null) {
            refresh();
        }
        return cached == null ? appContext : cached;
    }

    public static Locale locale() {
        Locale locale = ctx() == null ? null : ctx().getResources().getConfiguration().getLocales().get(0);
        return locale == null ? Locale.getDefault() : locale;
    }

    public static String s(int resId) {
        Context context = ctx();
        return context == null ? "" : context.getString(resId);
    }

    public static String fmt(int resId, Object... args) {
        Context context = ctx();
        return context == null ? "" : context.getString(resId, args);
    }

    /** 复数形式：1 record / 2 records */
    public static String plural(int resId, int quantity, Object... args) {
        Context context = ctx();
        return context == null ? "" : context.getResources().getQuantityString(resId, quantity, args);
    }

    /** 占比：保留两位小数，如 55.00% */
    public static String percent(long part, long total) {
        double value = total > 0 ? part * 100.0 / total : 0;
        return String.format(locale(), "%.2f%%", value);
    }

    private static String pattern(int resId) {
        Context context = ctx();
        return context == null ? "" : context.getString(resId);
    }

    /**
     * 日期格式器按「模式 + 语言」缓存到线程内：列表每行都要格式化日期与时间，
     * 每次 new SimpleDateFormat 在长列表滚动时是明显开销；SimpleDateFormat 非线程安全，
     * 因此按线程各存一份。
     */
    private static final ThreadLocal<Map<String, SimpleDateFormat>> FORMATS =
            ThreadLocal.withInitial(HashMap::new);

    private static String format(int patternRes, long time) {
        String text = pattern(patternRes);
        Locale current = locale();
        String key = text + '@' + current.toLanguageTag();
        Map<String, SimpleDateFormat> cache = FORMATS.get();
        SimpleDateFormat format = cache.get(key);
        if (format == null) {
            format = new SimpleDateFormat(text, current);
            cache.put(key, format);
        }
        return format.format(new Date(time));
    }

    /** 2026年12月 / December 2026 */
    public static String monthLabel(int year, int month) {
        return format(com.jseasycount.R.string.period_month_pattern,
                Period.atStartOfDay(year, month, 1));
    }

    /** 2026年 / 2026 */
    public static String yearLabel(int year) {
        return format(com.jseasycount.R.string.period_year_pattern,
                Period.atStartOfDay(year, 1, 1));
    }

    /** 12月06日 周六 / Sat, Dec 6 */
    public static String dayHeader(long time) {
        return format(com.jseasycount.R.string.day_header_pattern, time);
    }

    /** 跨年时带年份的日期头：2025年12月06日 周六 */
    public static String dayHeader(long time, boolean withYear) {
        return format(withYear ? com.jseasycount.R.string.day_header_year_pattern
                : com.jseasycount.R.string.day_header_pattern, time);
    }

    /** 2026年12月6日 14:05 / Dec 6, 2026 14:05 */
    public static String dateTime(long time) {
        return format(com.jseasycount.R.string.date_time_pattern, time);
    }

    /** 14:05:32 —— 金额下方的小字时间 */
    public static String timeWithSeconds(long time) {
        return format(com.jseasycount.R.string.time_pattern_seconds, time);
    }

    /** 12月6日 / Dec 6 */
    public static String monthDay(long time) {
        return format(com.jseasycount.R.string.date_chip_format, time);
    }

    /**
     * 区间文案：11月01日 – 11月30日 / Nov 1 – Nov 30。
     * 两端不在同一年时补上年份，避免「12月25日 – 1月24日」看不出是跨年账期。
     *
     * @param endExclusive 半开区间的结束时间（不含），显示时回退 1 毫秒落到最后一刻
     */
    public static String dateRange(long startInclusive, long endExclusive) {
        long end = endExclusive > startInclusive ? endExclusive - 1 : startInclusive;
        Calendar s = Calendar.getInstance();
        s.setTimeInMillis(startInclusive);
        Calendar e = Calendar.getInstance();
        e.setTimeInMillis(end);
        boolean sameYear = s.get(Calendar.YEAR) == e.get(Calendar.YEAR);
        int pattern = sameYear ? com.jseasycount.R.string.date_chip_format
                : com.jseasycount.R.string.date_chip_year_pattern;
        return fmt(com.jseasycount.R.string.range_label,
                format(pattern, startInclusive), format(pattern, end));
    }

    /** 只给月份时的区间：1月 – 12月 / Jan – Dec（整年口径用） */
    public static String monthRange(long startInclusive, long endInclusive) {
        return fmt(com.jseasycount.R.string.range_label,
                format(com.jseasycount.R.string.period_month_only_pattern, startInclusive),
                format(com.jseasycount.R.string.period_month_only_pattern, endInclusive));
    }

    /** 把 2026-12-06 / 2026-12 / 2026 这类桶标签转成本地化写法 */
    public static String bucketLabel(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        try {
            if (value.matches("\\d{4}-\\d{2}-\\d{2}")) {
                long day = Dates.parseDay(value);
                return day < 0 ? value : format(com.jseasycount.R.string.date_chip_format, day);
            }
            if (value.matches("\\d{4}-\\d{2}")) {
                String[] parts = value.split("-");
                return monthLabel(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
            }
            if (value.matches("\\d{4}")) {
                return yearLabel(Integer.parseInt(value));
            }
        } catch (Exception ignored) {
            // 解析失败就原样返回
        }
        return value;
    }
}
