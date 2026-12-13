/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** 本地账单版面解析：金额、收支方向、时间的取舍，以及各种版式的误读防护。 */
public class LocalBillParserTest {

    private static final int HEIGHT = 2400;

    private static LocalBillParser.Line line(String text, int top) {
        return new LocalBillParser.Line(text, 40, top, 800, top + 60);
    }

    private static List<LocalBillParser.Line> lines(String... texts) {
        List<LocalBillParser.Line> list = new ArrayList<>();
        // 顶部 0~120 留给状态栏，正文从 240 起逐行往下排
        for (int i = 0; i < texts.length; i++) {
            list.add(line(texts[i], 240 + i * 90));
        }
        return list;
    }

    @Test
    public void readsAlipayStyleAmountWithMerchant() {
        List<LocalBillParser.Line> list = lines(
                "美团外卖",
                "-¥35.50",
                "支付成功",
                "2026-12-13 12:30:00");
        LocalBillParser.Bill bill = LocalBillParser.parse(list, HEIGHT, now());
        assertNotNull(bill);
        assertEquals(3550, bill.amountCents);
        assertEquals("expense", bill.type);
        assertEquals("美团外卖", bill.note);
        assertEquals("餐饮", bill.category);
    }

    @Test
    public void prefersPaidTotalOverOriginalPriceAndDiscount() {
        List<LocalBillParser.Line> list = lines(
                "小票",
                "原价 42.00",
                "优惠 -6.50",
                "合计 35.50",
                "2026-12-13 12:31:00");
        LocalBillParser.Bill bill = LocalBillParser.parse(list, HEIGHT, now());
        assertNotNull(bill);
        // 原价和优惠必须被排除，只认合计
        assertEquals(3550, bill.amountCents);
    }

    @Test
    public void treatsReceiptAsIncome() {
        List<LocalBillParser.Line> list = lines(
                "收款到账",
                "¥88.00",
                "2026-12-13 09:05:00");
        LocalBillParser.Bill bill = LocalBillParser.parse(list, HEIGHT, now());
        assertNotNull(bill);
        assertEquals("income", bill.type);
        assertEquals(8800, bill.amountCents);
    }

    @Test
    public void ignoresOrderNumberAndCardTail() {
        List<LocalBillParser.Line> list = lines(
                "订单号 2026121312345678",
                "银行卡(尾号8888)",
                "实付 ¥29.90");
        LocalBillParser.Bill bill = LocalBillParser.parse(list, HEIGHT, now());
        assertNotNull(bill);
        assertEquals(2990, bill.amountCents);
    }

    @Test
    public void ignoresStatusBarClock() {
        List<LocalBillParser.Line> list = new ArrayList<>(lines("便利店", "¥12.00"));
        // 状态栏：时间、电量、信号挤在最顶上那一条，不能当成账单时间
        list.add(new LocalBillParser.Line("21:36", 10, 10, 200, 60));
        list.add(new LocalBillParser.Line("59%", 800, 10, 900, 60));
        LocalBillParser.Bill bill = LocalBillParser.parse(list, HEIGHT, now());
        assertNotNull(bill);
        assertEquals(1200, bill.amountCents);
        // 图上没有账单时间，就该落成「现在」（12:00），而不是状态栏那个 21:36
        assertEquals(12, hourOf(bill.happenedAt));
        assertEquals(0, minuteOf(bill.happenedAt));
    }

    @Test
    public void readsMonthDayWithoutYear() {
        List<LocalBillParser.Line> list = lines(
                "星巴克",
                "¥33.00",
                "12月1日 12:30");
        LocalBillParser.Bill bill = LocalBillParser.parse(list, HEIGHT, now());
        assertNotNull(bill);
        assertEquals(3300, bill.amountCents);
        assertEquals("餐饮", bill.category);
        assertEquals(12, monthOf(bill.happenedAt));
        assertEquals(1, dayOf(bill.happenedAt));
    }

    @Test
    public void returnsNullWhenNoAmount() {
        List<LocalBillParser.Line> list = lines(
                "账单详情",
                "支付成功",
                "订单号 2026121312345678");
        assertNull(LocalBillParser.parse(list, HEIGHT, now()));
    }

    @Test
    public void ignoresSmallIntegerCounts() {
        List<LocalBillParser.Line> list = lines(
                "瑞幸咖啡",
                "3 件商品",
                "12 期",
                "实付 ¥18.00");
        LocalBillParser.Bill bill = LocalBillParser.parse(list, HEIGHT, now());
        assertNotNull(bill);
        // 「3 件」「12 期」没有 ¥ 也没有两位小数，不能被当成金额
        assertEquals(1800, bill.amountCents);
    }

    @Test
    public void payeeLabelDoesNotFlipToIncome() {
        List<LocalBillParser.Line> list = lines(
                "美团外卖",
                "- ¥35.50",
                "支付成功",
                "收款方",
                "北京三快在线科技有限公司");
        LocalBillParser.Bill bill = LocalBillParser.parse(list, HEIGHT, now());
        assertNotNull(bill);
        // 「收款方」只是字段名，不能因为含「收款」就翻成收入
        assertEquals("expense", bill.type);
        assertEquals(3550, bill.amountCents);
    }

    @Test
    public void ignoresAccountBalance() {
        List<LocalBillParser.Line> list = lines(
                "账户余额¥1,200.00",
                "实付 ¥20.00");
        LocalBillParser.Bill bill = LocalBillParser.parse(list, HEIGHT, now());
        assertNotNull(bill);
        // 余额、原价这类数字不是这笔的金额
        assertEquals(2000, bill.amountCents);
    }

    // ---- 时间断言工具（按本机时区取字段，避免测试依赖固定时区） ----

    private static long now() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(2026, Calendar.DECEMBER, 13, 12, 0, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    private static int hourOf(long time) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(time);
        return calendar.get(Calendar.HOUR_OF_DAY);
    }

    private static int minuteOf(long time) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(time);
        return calendar.get(Calendar.MINUTE);
    }

    private static int dayOf(long time) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(time);
        return calendar.get(Calendar.DAY_OF_MONTH);
    }

    private static int monthOf(long time) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(time);
        return calendar.get(Calendar.MONTH) + 1;
    }
}
