/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本地账单解析：把 OCR 出来的文字行（带坐标）读成一笔账，整段逻辑留在本机。
 *
 * <p>做法是「关键字打分 + 位置辅助」，不是语义模型：账单截图的金额通常挨着
 * 实付/合计/支付金额这类字样，或者单独占一行带 ¥；原价、优惠、余额这些数字要排除；
 * 状态栏的时间电量单独待在图片最顶上那一条，按位置直接丢掉。认不准就返回 null，
 * 交给调用方决定是回退在线模型还是提示重试，绝不猜一个金额记上去。</p>
 *
 * <p>纯 Java，不碰 Android API，便于直接用单测覆盖各种版式。</p>
 */
public final class LocalBillParser {

    /** 一行 OCR 文字，坐标用于判位置（状态栏、合计金额靠下、商户名靠上） */
    public static final class Line {

        public final String text;

        public final int left;

        public final int top;

        public final int right;

        public final int bottom;

        public Line(String text, int left, int top, int right, int bottom) {
            this.text = text == null ? "" : text;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        /** 去掉空白后的文本：OCR 常在数字中间断开，比较前先压平 */
        public String flat() {
            return text.replaceAll("\\s+", "");
        }
    }

    /** 解析结果，金额为 0 表示没认出来 */
    public static final class Bill {

        public String type = "expense";

        public long amountCents;

        public String category = "";

        public String note = "";

        public long happenedAt = System.currentTimeMillis();
    }

    private static final Pattern DATE_FULL =
            Pattern.compile("(20\\d{2})[-/.年](\\d{1,2})[-/.月](\\d{1,2})");

    private static final Pattern DATE_MONTH_DAY = Pattern.compile("(\\d{1,2})月(\\d{1,2})日");

    private static final Pattern CLOCK = Pattern.compile("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?");

    private static final Pattern MONEY = Pattern.compile("(\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.(\\d{1,2}))?");

    private static final String[] AMOUNT_KEYS = {
            "实付", "付款金额", "支付金额", "交易金额", "消费金额", "应付", "合计", "总计", "总金额",
    };

    private static final String[] NOISE_KEYS = {
            "原价", "优惠", "立减", "红包", "折扣", "积分", "余额", "找零", "满减", "券", "运费险",
    };

    private static final String[] ID_KEYS = {
            "订单号", "单号", "手机号", "尾号", "卡号", "流水号", "时间", "日期", "商户单号",
    };

    private static final String[] NOTE_BLOCK_KEYS = {
            "账单", "详情", "合计", "实付", "支付", "订单", "客服", "返回", "更多", "查看", "余额", "优惠",
            "收款方", "商品说明", "全部", "完成",
    };

    private static final String[] INCOME_KEYS =
            {"收款到账", "到账", "退款", "入账", "收入", "转入", "收款成功"};

    /** 出现这些字样就是支出，「收款方」这类标签不算收入，所以只认「收款到账」这种完整说法 */
    private static final String[] EXPENSE_KEYS =
            {"支出", "支付成功", "付款成功", "已支付", "消费", "转出"};

    /** 关键词 → 分类名，命中越长的关键词优先，交给 resolveCategory 做最终匹配 */
    private static final String[][] CATEGORY_RULES = {
            {"餐饮", "美团", "饿了么", "外卖", "餐厅", "饭店", "麦当劳", "肯德基", "星巴克", "瑞幸",
                    "咖啡", "奶茶", "火锅", "烧烤", "食堂", "面馆", "小吃", "美食", "早餐", "午餐", "晚餐"},
            {"打车", "滴滴", "出租车", "网约车", "曹操出行", "T3出行", "高德打车"},
            {"地铁", "地铁", "轨道交通"},
            {"公交", "公交", "巴士"},
            {"车油电费", "加油", "中石化", "中石油", "充电桩", "停车费"},
            {"购物", "淘宝", "天猫", "京东", "拼多多", "超市", "便利店", "商场", "盒马", "永辉",
                    "沃尔玛", "优衣库", "山姆"},
            {"日用品", "纸巾", "洗发水", "牙膏", "日用"},
            {"电子产品", "小米", "数码", "耳机", "充电宝"},
            {"电影", "电影", "影院", "影城"},
            {"电子游戏", "游戏", "Steam", "点券"},
            {"话费", "话费", "中国移动", "中国联通", "中国电信", "运营商"},
            {"水电燃气", "电费", "水费", "燃气", "国家电网", "自来水"},
            {"房租", "房租", "租金"},
            {"物业", "物业费"},
            {"医疗", "医院", "药房", "药店", "挂号", "诊所", "体检", "门诊"},
            {"娱乐", "KTV", "按摩", "足疗", "桌游", "剧本杀"},
            {"学习", "书店", "课程", "培训", "考试"},
            {"旅游", "酒店", "机票", "携程", "飞猪", "民宿", "高铁票"},
            {"人情", "红包", "随礼", "礼金"},
    };

    private LocalBillParser() {
    }

    /**
     * @param lines  OCR 出的文字行
     * @param height 图片像素高，用来识别「最顶上那条状态栏」
     * @param now    当前时间，缺日期时用它兜底
     * @return 认不出金额时返回 null
     */
    public static Bill parse(List<Line> lines, int height, long now) {
        if (lines == null || lines.isEmpty()) {
            return null;
        }
        List<Line> sorted = new ArrayList<>(lines);
        sorted.sort((a, b) -> Integer.compare(a.top, b.top));

        List<Line> body = dropStatusBar(sorted, height);
        long cents = amountOf(body, height);
        if (cents <= 0) {
            return null;
        }
        Bill bill = new Bill();
        bill.amountCents = cents;
        bill.type = isIncome(body) ? "income" : "expense";
        bill.happenedAt = timeOf(body, now);
        bill.note = noteOf(body);
        bill.category = categoryOf(body);
        return bill;
    }

    /** 图片最顶上那一小条只可能是时间、电量、信号，读进来只会干扰金额和日期 */
    private static List<Line> dropStatusBar(List<Line> sorted, int height) {
        if (height <= 0) {
            return sorted;
        }
        int limit = (int) (height * 0.06);
        List<Line> body = new ArrayList<>();
        for (Line line : sorted) {
            if (line.top > limit) {
                body.add(line);
            }
        }
        return body.isEmpty() ? sorted : body;
    }

    // ---- 金额 ----

    private static long amountOf(List<Line> body, int height) {
        Line best = null;
        long bestCents = 0;
        int bestScore = Integer.MIN_VALUE;
        for (Line line : body) {
            String text = stripDateAndClock(line.flat());
            long cents = moneyIn(text);
            if (cents <= 0) {
                continue;
            }
            int score = scoreOf(text);
            if (score < 0) {
                continue;
            }
            // 小票把合计印在最下面，详情页把金额印在偏上；位置只做微调，不压过关键字
            if (height > 0) {
                score += (int) (line.top * 3L / height);
            }
            if (score > bestScore || (score == bestScore && line.top > (best == null ? -1 : best.top))) {
                best = line;
                bestCents = cents;
                bestScore = score;
            }
        }
        return bestCents;
    }

    /** 一行里出现的金额（分）。要求带 ¥ 或两位小数，避免把「3 件」「12 期」当成钱 */
    private static long moneyIn(String text) {
        Matcher matcher = MONEY.matcher(text);
        while (matcher.find()) {
            String integer = matcher.group(1).replace(",", "");
            String decimals = matcher.group(2);
            if (integer.length() >= 7) {
                continue;
            }
            boolean moneyLike = decimals != null || text.contains("¥") || text.contains("￥");
            if (!moneyLike) {
                continue;
            }
            long cents = Long.parseLong(integer) * 100L;
            if (decimals != null) {
                cents += Long.parseLong(decimals.length() == 1 ? decimals + "0" : decimals);
            }
            // 同一行有多个金额时取第一个：账单里先出现的是本笔金额，后面多是优惠/余额
            return cents;
        }
        return 0;
    }

    private static int scoreOf(String text) {
        int score = 0;
        if (hasAny(text, AMOUNT_KEYS)) {
            score += 6;
        }
        if (text.contains("¥") || text.contains("￥")) {
            score += 3;
        }
        if (hasAny(text, NOISE_KEYS)) {
            score -= 8;
        }
        if (hasAny(text, ID_KEYS)) {
            score -= 6;
        }
        if (text.matches(".*\\d{7,}.*")) {
            score -= 6;
        }
        return score;
    }

    // ---- 收支方向 ----

    private static boolean isIncome(List<Line> body) {
        boolean income = false;
        for (Line line : body) {
            String text = line.flat();
            if (hasAny(text, EXPENSE_KEYS) || text.contains("-¥") || text.contains("-￥")) {
                return false;
            }
            if (hasAny(text, INCOME_KEYS)) {
                income = true;
            }
        }
        return income;
    }

    // ---- 时间 ----

    private static long timeOf(List<Line> body, long now) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(now);
        int[] clock = null;
        boolean dated = false;
        for (Line line : body) {
            String text = line.flat();
            Matcher full = DATE_FULL.matcher(text);
            Matcher monthDay = DATE_MONTH_DAY.matcher(text);
            if (full.find()) {
                calendar.set(Calendar.YEAR, Integer.parseInt(full.group(1)));
                calendar.set(Calendar.MONTH, Math.max(0, Integer.parseInt(full.group(2)) - 1));
                calendar.set(Calendar.DAY_OF_MONTH, Math.max(1, Integer.parseInt(full.group(3))));
                clock = clockIn(text);
                dated = true;
                break;
            }
            if (monthDay.find()) {
                calendar.set(Calendar.MONTH, Math.max(0, Integer.parseInt(monthDay.group(1)) - 1));
                calendar.set(Calendar.DAY_OF_MONTH, Math.max(1, Integer.parseInt(monthDay.group(2))));
                clock = clockIn(text);
                dated = true;
                break;
            }
        }
        if (clock != null) {
            calendar.set(Calendar.HOUR_OF_DAY, clock[0]);
            calendar.set(Calendar.MINUTE, clock[1]);
            calendar.set(Calendar.SECOND, clock[2]);
        }
        calendar.set(Calendar.MILLISECOND, 0);
        long time = calendar.getTimeInMillis();
        // 只有「今天几点」而没印日期时，落库时间不能跑到未来
        return dated ? time : Math.min(time, now + 60_000L);
    }

    private static int[] clockIn(String text) {
        Matcher matcher = CLOCK.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        int hour = Integer.parseInt(matcher.group(1));
        int minute = Integer.parseInt(matcher.group(2));
        int second = matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3));
        if (hour > 23 || minute > 59 || second > 59) {
            return null;
        }
        return new int[]{hour, minute, second};
    }

    // ---- 商户名 ----

    private static String noteOf(List<Line> body) {
        for (Line line : body) {
            String text = line.flat();
            if (text.length() < 2 || text.length() > 24) {
                continue;
            }
            if (text.matches(".*\\d{1,6}([.,]\\d{1,2})?元?.*")) {
                continue;
            }
            if (!text.matches(".*[\\u4e00-\\u9fa5A-Za-z]{2,}.*")) {
                continue;
            }
            if (hasAny(text, NOTE_BLOCK_KEYS)) {
                continue;
            }
            return text;
        }
        return "";
    }

    // ---- 分类 ----

    private static String categoryOf(List<Line> body) {
        StringBuilder all = new StringBuilder();
        for (Line line : body) {
            all.append(line.flat()).append(' ');
        }
        String text = all.toString().toLowerCase(Locale.ROOT);
        String best = "";
        int bestLength = 0;
        for (String[] rule : CATEGORY_RULES) {
            for (int i = 1; i < rule.length; i++) {
                String keyword = rule[i];
                if (keyword.length() > bestLength && text.contains(keyword.toLowerCase(Locale.ROOT))) {
                    best = rule[0];
                    bestLength = keyword.length();
                }
            }
        }
        return best;
    }

    // ---- 小工具 ----

    private static boolean hasAny(String text, String[] keys) {
        for (String key : keys) {
            if (text.contains(key)) {
                return true;
            }
        }
        return false;
    }

    /** 把日期和时间从行里抹掉，免得 2026-12-13 里的数字被当成金额 */
    private static String stripDateAndClock(String text) {
        String result = DATE_FULL.matcher(text).replaceAll(" ");
        result = DATE_MONTH_DAY.matcher(result).replaceAll(" ");
        return CLOCK.matcher(result).replaceAll(" ");
    }
}
