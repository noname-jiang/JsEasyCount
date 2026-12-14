/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;

import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.repo.AccountRepository;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.TagRepository;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.jseasycount.util.Dates;

/**
 * 本地规则解析：完全不联网，把一句话拆成金额、收支方向、日期、分类、账户与账本，
 * 输出格式与模型返回的 JSON 一致，交给 {@link QuickRecordService#fromJson} 做名字到 id 的匹配。
 *
 * <p>这是「只用本地 / 本地优先 / 在线优先」三档里会用到的解析器：金额、日期、分类/账户名这些信息
 * 都在句子里，规则匹配可以稳定覆盖「今天午饭花了 20 现金」这类日常表达；规则没把握的字段留空，
 * 由用户在弹出的结果卡里直接改，不会阻塞记账。</p>
 */
public final class LocalQuickParser {

    private static final String[] INCOME_WORDS = {
            "工资", "薪水", "薪资", "收入", "收到", "进账", "报销", "退款", "退货",
            "红包", "奖金", "分红", "利息", "收益", "中奖", "卖了", "转入",
    };

    /** 金额后面常跟的单位/动作词，用来在多个数字里挑出真正的金额 */
    private static final String[] AMOUNT_SUFFIX = {
            "元", "块", "圆", "美元", "美金", "欧元", "英镑", "日元", "港元", "港币",
            "澳元", "rmb", "RMB", "usd", "USD", "¥", "￥", "$", "€", "£"
    };

    /** 各币种常见说法；顺序很重要，「日元」「港元」等要先于只含「元」的人民币 */
    private static final String[][] CURRENCY_HINTS = {
            {"美元", "USD"}, {"美金", "USD"}, {"usd", "USD"}, {"us$", "USD"}, {"$", "USD"},
            {"欧元", "EUR"}, {"eur", "EUR"}, {"€", "EUR"},
            {"英镑", "GBP"}, {"gbp", "GBP"}, {"£", "GBP"},
            {"日元", "JPY"}, {"日币", "JPY"}, {"jpy", "JPY"}, {"円", "JPY"},
            {"港元", "HKD"}, {"港币", "HKD"}, {"hkd", "HKD"},
            {"澳元", "AUD"}, {"aud", "AUD"},
            {"人民币", "CNY"}, {"cny", "CNY"}, {"rmb", "CNY"}, {"¥", "CNY"}, {"￥", "CNY"},
            {"块", "CNY"}, {"元", "CNY"},
    };

    private static final Pattern NUMBER = Pattern.compile("(\\d+(?:\\.\\d{1,2})?)");

    /**
     * 口语说法 → 默认分类名。分类是用户可改的，所以这里只做「能对上就用」的软映射，
     * 对不上就留空让用户自己选，不会写错分类。
     */
    private static final String[][] CATEGORY_ALIASES = {
            {"早饭", "cat_breakfast"}, {"早点", "cat_breakfast"}, {"早餐", "cat_breakfast"},
            {"午饭", "cat_lunch"}, {"中饭", "cat_lunch"}, {"午餐", "cat_lunch"},
            {"晚饭", "cat_dinner"}, {"夜宵", "cat_dinner"}, {"晚餐", "cat_dinner"},
            {"奶茶", "cat_drinks"}, {"咖啡", "cat_drinks"}, {"饮料", "cat_drinks"},
            {"coffee", "cat_drinks"}, {"lunch", "cat_lunch"}, {"dinner", "cat_dinner"},
            {"水果", "cat_fruit"}, {"零食", "cat_snacks"},
            {"聚餐", "cat_gathering"}, {"下馆子", "cat_gathering"},
            {"买菜", "cat_groceries"}, {"菜钱", "cat_groceries"},
            {"打车", "cat_taxi"}, {"滴滴", "cat_taxi"}, {"出租", "cat_taxi"},
            {"网约车", "cat_taxi"}, {"taxi", "cat_taxi"},
            {"地铁", "cat_metro"}, {"metro", "cat_metro"}, {"subway", "cat_metro"},
            {"公交", "cat_bus"}, {"加油", "cat_fuel"}, {"充电", "cat_fuel"},
            {"电影", "cat_movie"}, {"movie", "cat_movie"},
            {"ktv", "cat_ktv"}, {"KTV", "cat_ktv"},
            {"游戏", "cat_games"}, {"按摩", "cat_massage"},
            {"违章", "cat_traffic_fine"}, {"罚款", "cat_traffic_fine"},
            {"旅游", "cat_travel"}, {"旅行", "cat_travel"}, {"机票", "cat_travel"},
            {"酒店", "cat_travel"}, {"travel", "cat_travel"},
            {"衣服", "cat_clothing"}, {"买衣服", "cat_clothing"}, {"日用品", "cat_daily"},
            {"房租", "cat_rent"}, {"租房", "cat_rent"}, {"rent", "cat_rent"},
            {"水电", "cat_utilities"}, {"燃气", "cat_utilities"}, {"水电费", "cat_utilities"},
            {"物业", "cat_property"}, {"家居", "cat_home_goods"},
            {"维修", "cat_repair"}, {"修理", "cat_repair"},
            {"药", "cat_medicine"}, {"买药", "cat_medicine"}, {"medicine", "cat_medicine"},
            {"挂号", "cat_clinic"}, {"门诊", "cat_clinic"}, {"住院", "cat_hospital"},
            {"体检", "cat_checkup"}, {"看牙", "cat_dental"}, {"牙科", "cat_dental"},
            {"红包", "cat_red_packet"}, {"礼物", "cat_gift"},
            {"随礼", "cat_wedding_gift"}, {"份子钱", "cat_wedding_gift"},
            {"请客", "cat_treat"}, {"孝敬", "cat_family_support"}, {"给爸妈", "cat_family_support"},
            {"书", "cat_books"}, {"买书", "cat_books"}, {"books", "cat_books"},
            {"课程", "cat_course"}, {"培训班", "cat_course"},
            {"考试", "cat_exam"}, {"报名费", "cat_exam"}, {"文具", "cat_stationery"},
            {"话费", "cat_phone_bill"}, {"流量", "cat_data"}, {"宽带", "cat_broadband"},
            {"订阅", "cat_subscription"}, {"会员", "cat_subscription"},
            {"工资", "cat_salary"}, {"薪水", "cat_salary"}, {"薪金", "cat_salary"},
            {"奖金", "cat_bonus"}, {"礼金", "cat_gift_money"}, {"份子", "cat_gift_money"},
            {"利息", "cat_invest_income"}, {"理财", "cat_invest_income"},
    };

    private LocalQuickParser() {
    }

    /** 解析一句话，返回可直接交给 fromJson 的 JSON 文本 */
    public static String parse(Context context, String sentence) throws AiClient.AiException {
        String text = sentence == null ? "" : sentence.trim();
        if (text.isEmpty()) {
            throw new AiClient.AiException("AI_PARSE_FAILED");
        }
        JSONObject json = new JSONObject();
        try {
            String type = isIncome(text) ? "income" : "expense";
            json.put("type", type);

            double amount = amount(text);
            if (amount > 0) {
                json.put("amount", amount);
            }
            json.put("date", dateString(date(text)));
            String time = time(text);
            if (!time.isEmpty()) {
                json.put("time", time);
            }
            json.put("note", text);

            String currency = currency(text);
            if (!currency.isEmpty()) {
                json.put("currency", currency);
            }
            List<String> tags = tags(context, text);
            if (!tags.isEmpty()) {
                JSONArray tagArray = new JSONArray();
                for (String tag : tags) {
                    tagArray.put(tag);
                }
                json.put("tags", tagArray);
            }

            Category category = matchCategory(context, type, text);
            if (category != null) {
                json.put("category", category.name);
            }
            Account account = matchAccount(context, text);
            if (account != null) {
                json.put("account", account.name);
            }
            Ledger ledger = matchLedger(context, text);
            if (ledger != null) {
                json.put("ledger", ledger.name);
            }
        } catch (Exception e) {
            throw new AiClient.AiException("AI_PARSE_FAILED");
        }
        return json.toString();
    }

    // ---- 收支方向 ----

    private static boolean isIncome(String text) {
        for (String word : INCOME_WORDS) {
            if (text.contains(word)) {
                return true;
            }
        }
        return false;
    }

    // ---- 金额 ----

    /** 先按阿拉伯数字找，找不到再试「五十」「一百二」这类中文数字 */
    static double amount(String text) {
        Matcher matcher = NUMBER.matcher(text);
        while (matcher.find()) {
            String raw = matcher.group(1);
            double value = safeDouble(raw);
            if (value <= 0) {
                continue;
            }
            int end = matcher.end();
            String after = text.substring(end, Math.min(text.length(), end + 3));
            String before = text.substring(Math.max(0, matcher.start() - 1), matcher.start());
            // 排除日期与时段里的数字：12月、8日、3点、7:30（包括冒号后面的分钟/秒）
            if (after.startsWith("月") || after.startsWith("日") || after.startsWith("号")
                    || after.startsWith("点") || after.startsWith("时")
                    || after.startsWith(":") || after.startsWith("：")
                    || before.endsWith(":") || before.endsWith("：")) {
                continue;
            }
            if (value >= 1900 && value <= 2100 && after.startsWith("年")) {
                continue;
            }
            // 带货币单位的数字优先，命中即返回
            for (String unit : AMOUNT_SUFFIX) {
                if (after.startsWith(unit)) {
                    return value;
                }
            }
        }
        // 没有单位时退一步：取第一个不像日期/时间的小数字
        matcher = NUMBER.matcher(text);
        while (matcher.find()) {
            String raw = matcher.group(1);
            double value = safeDouble(raw);
            if (value <= 0) {
                continue;
            }
            int end = matcher.end();
            String after = text.substring(end, Math.min(text.length(), end + 3));
            if (after.startsWith("月") || after.startsWith("日") || after.startsWith("号")
                    || after.startsWith("点") || after.startsWith("时")
                    || after.startsWith(":") || after.startsWith("：")) {
                continue;
            }
            return value;
        }
        return chineseAmount(text);
    }

    private static double safeDouble(String raw) {
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 「二十」「一百五」「三十五块五」这类写法：只处理一百以内的常见形式 */
    private static double chineseAmount(String text) {
        String[] digits = {"零", "一", "二", "三", "四", "五", "六", "七", "八", "九"};
        int index = -1;
        for (int i = 0; i < digits.length; i++) {
            if (text.contains(digits[i])) {
                index = i;
                break;
            }
        }
        if (index <= 0) {
            if (text.contains("两")) {
                index = 2;
            } else {
                return 0;
            }
        }
        // 十X / X十 / X十Y
        if (text.contains("十")) {
            int tenPos = text.indexOf("十");
            int before = digitValue(text, tenPos - 1, digits);
            int after = digitValue(text, tenPos + 1, digits);
            double tens = before <= 0 ? 1 : before;
            return tens * 10 + Math.max(0, after);
        }
        if (text.contains("百")) {
            int hundredPos = text.indexOf("百");
            int before = digitValue(text, hundredPos - 1, digits);
            return (before <= 0 ? 1 : before) * 100;
        }
        return index;
    }

    private static int digitValue(String text, int pos, String[] digits) {
        if (pos < 0 || pos >= text.length()) {
            return -1;
        }
        String value = text.substring(pos, pos + 1);
        for (int i = 0; i < digits.length; i++) {
            if (digits[i].equals(value)) {
                return i;
            }
        }
        return -1;
    }

    // ---- 日期 ----

    static long date(String text) {
        Calendar base = Calendar.getInstance();
        int offsetDays = 0;
        boolean matched = false;
        if (text.contains("大前天")) {
            offsetDays = -3;
            matched = true;
        } else if (text.contains("前天")) {
            offsetDays = -2;
            matched = true;
        } else if (text.contains("昨天") || text.contains("昨日")) {
            offsetDays = -1;
            matched = true;
        } else if (text.contains("今天") || text.contains("今日")) {
            offsetDays = 0;
            matched = true;
        } else if (text.contains("明天") || text.contains("明日")) {
            offsetDays = 1;
            matched = true;
        } else if (text.contains("后天")) {
            offsetDays = 2;
            matched = true;
        }
        if (!matched) {
            Matcher relative = Pattern.compile("(\\d+)\\s*天(前|后)").matcher(text);
            if (relative.find()) {
                int days = (int) safeDouble(relative.group(1));
                offsetDays = "前".equals(relative.group(2)) ? -days : days;
                matched = true;
            }
        }
        if (matched) {
            base.add(Calendar.DAY_OF_MONTH, offsetDays);
            return base.getTimeInMillis();
        }
        // 「8月6日」「12月5号」：按今年算
        Matcher absolute = Pattern.compile("(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*(?:日|号)").matcher(text);
        if (absolute.find()) {
            int month = (int) safeDouble(absolute.group(1));
            int day = (int) safeDouble(absolute.group(2));
            if (month >= 1 && month <= 12 && day >= 1 && day <= 31) {
                Calendar calendar = Calendar.getInstance();
                calendar.set(Calendar.MONTH, month - 1);
                calendar.set(Calendar.DAY_OF_MONTH, Math.min(day, calendar.getMaximum(Calendar.DAY_OF_MONTH)));
                return calendar.getTimeInMillis();
            }
        }
        return base.getTimeInMillis();
    }

    private static String dateString(long time) {
        return Dates.day(time);
    }

    // ---- 时间 / 币种 / 标签 ----

    /** 从「18:25」「下午3点半」「晚上8点20分」里取时间，输出 HH:mm:ss */
    static String time(String text) {
        Matcher clock = Pattern.compile("(\\d{1,2}):(\\d{1,2})(?::(\\d{1,2}))?").matcher(text);
        if (clock.find()) {
            int hour = (int) safeDouble(clock.group(1));
            int minute = (int) safeDouble(clock.group(2));
            int second = clock.group(3) == null ? 0 : (int) safeDouble(clock.group(3));
            if (validClock(hour, minute, second)) {
                return formatClock(hour, minute, second);
            }
        }

        Matcher spoken = Pattern.compile(
                "(\\d{1,2})\\s*点\\s*(?:(半)|(\\d{1,2})\\s*分?)?(?:\\s*(\\d{1,2})\\s*秒)?")
                .matcher(text);
        if (!spoken.find()) {
            return "";
        }
        int hour = (int) safeDouble(spoken.group(1));
        int minute = spoken.group(2) != null ? 30
                : (spoken.group(3) == null ? 0 : (int) safeDouble(spoken.group(3)));
        int second = spoken.group(4) == null ? 0 : (int) safeDouble(spoken.group(4));
        String prefix = text.substring(Math.max(0, spoken.start() - 3), spoken.start());
        if ((prefix.contains("下午") || prefix.contains("晚上") || prefix.contains("傍晚"))
                && hour < 12) {
            hour += 12;
        } else if (prefix.contains("中午") && hour < 11) {
            hour += 12;
        } else if ((prefix.contains("凌晨") || prefix.contains("上午") || prefix.contains("早上"))
                && hour == 12) {
            hour = 0;
        }
        if (!validClock(hour, minute, second)) {
            return "";
        }
        return formatClock(hour, minute, second);
    }

    private static boolean validClock(int hour, int minute, int second) {
        return hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59 && second >= 0 && second <= 59;
    }

    private static String formatClock(int hour, int minute, int second) {
        return String.format(Locale.US, "%02d:%02d:%02d", hour, minute, second);
    }

    /** 句子里明确指出币种时返回 ISO 代码；没提就返回空，交给账本币种兜底 */
    static String currency(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String[] hint : CURRENCY_HINTS) {
            if (text.contains(hint[0]) || lower.contains(hint[0].toLowerCase(Locale.ROOT))) {
                return hint[1];
            }
        }
        return "";
    }

    /** 只接受已存在的标签，避免一句话记账凭空造标签 */
    private static List<String> tags(Context context, String text) {
        List<String> result = new ArrayList<>();
        String lower = text.toLowerCase(Locale.ROOT);
        for (Tag tag : new TagRepository().all()) {
            String name = tag.name == null ? "" : tag.name.trim();
            if (name.isEmpty()) {
                continue;
            }
            String lowerName = name.toLowerCase(Locale.ROOT);
            if (text.contains(name) || text.contains("#" + name) || lower.contains(lowerName)) {
                if (!result.contains(name)) {
                    result.add(name);
                }
            }
        }
        return result;
    }

    // ---- 分类 / 账户 / 账本：句子里出现最长的名字就选它 ----

    private static Category matchCategory(Context context, String kind, String text) {
        CategoryRepository repo = new CategoryRepository();
        List<Category> all = repo.byKind(kind);
        Category best = null;
        for (Category category : all) {
            String name = category.name;
            if (name == null || name.trim().isEmpty() || !text.contains(name)) {
                continue;
            }
            if (best == null || name.length() > best.name.length()) {
                best = category;
            }
        }
        if (best != null) {
            return best;
        }
        // 名字没直接出现时按口语别名再对一次：别名对应 seedKey，因此中英界面都能命中
        String lower = text.toLowerCase(java.util.Locale.ROOT);
        for (String[] alias : CATEGORY_ALIASES) {
            if (!text.contains(alias[0]) && !lower.contains(alias[0])) {
                continue;
            }
            for (Category category : all) {
                if (alias[1].equals(category.seedKey) || alias[1].equals(category.name)) {
                    if (category.parentId != null) {
                        return category;
                    }
                    if (best == null) {
                        best = category;
                    }
                }
            }
        }
        return best;
    }

    private static Account matchAccount(Context context, String text) {
        Account best = null;
        for (Account account : new AccountRepository().visible()) {
            String name = account.name;
            if (name == null || name.trim().isEmpty() || !text.contains(name)) {
                continue;
            }
            if (best == null || name.length() > best.name.length()) {
                best = account;
            }
        }
        if (best != null) {
            return best;
        }
        // 口语里常只写渠道，没有单独建同名账户，这里按关键字兜底
        String[] hints = {"现金", "微信", "支付宝", "银行卡", "信用卡"};
        for (String hint : hints) {
            if (!text.contains(hint)) {
                continue;
            }
            for (Account account : new AccountRepository().visible()) {
                if (account.name != null && account.name.contains(hint)) {
                    return account;
                }
            }
        }
        return null;
    }

    private static Ledger matchLedger(Context context, String text) {
        Ledger best = null;
        for (Ledger ledger : new LedgerRepository().all()) {
            String name = ledger.name;
            if (name == null || name.trim().isEmpty() || !text.contains(name)) {
                continue;
            }
            if (best == null || name.length() > best.name.length()) {
                best = ledger;
            }
        }
        return best;
    }
}
