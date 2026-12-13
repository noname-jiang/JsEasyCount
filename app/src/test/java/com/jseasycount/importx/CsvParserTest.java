package com.jseasycount.importx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;

/** CSV 导入解析：表头识别、分隔符、金额写法、日期时间与编码回退。 */
public class CsvParserTest {

    private static long timeOf(int year, int month, int day, int hour, int minute, int second) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, day, hour, minute, second);
        return calendar.getTimeInMillis();
    }

    @Test
    public void readsChineseHeaderAndRows() {
        String csv = "日期,类型,金额,分类,账户,备注\n"
                + "2026-12-07,支出,25.50,餐饮,现金,午饭\n"
                + "2026-12-07,收入,100,工资,银行卡,发薪\n";

        CsvParser.Result result = CsvParser.parse(csv);

        assertTrue(result.hasHeader);
        assertEquals(0, result.skipped);
        assertEquals(2, result.rows.size());

        CsvParser.Row expense = result.rows.get(0);
        assertEquals(2550L, expense.amount);
        assertEquals("expense", expense.type);
        assertEquals("餐饮", expense.categoryName);
        assertEquals("现金", expense.accountName);
        assertEquals("午饭", expense.note);
        assertTrue(expense.usable);

        CsvParser.Row income = result.rows.get(1);
        assertEquals(10000L, income.amount);
        assertEquals("income", income.type);
    }

    @Test
    public void splitsDateAndTimeColumns() {
        String csv = "日期,时间,金额,类型\n2026-12-07,14:05:37,12,支出\n";

        CsvParser.Row row = CsvParser.parse(csv).rows.get(0);

        assertEquals(timeOf(2026, 12, 7, 14, 5, 37), row.happenedAt);
    }

    @Test
    public void acceptsChineseDateAndAfternoonClock() {
        String csv = "交易时间,金额\n2026年3月9日 1:2:3,8.8\n";

        CsvParser.Row row = CsvParser.parse(csv).rows.get(0);

        assertEquals(timeOf(2026, 3, 9, 1, 2, 3), row.happenedAt);
        assertEquals(880L, row.amount);
    }

    @Test
    public void parenthesisAmountMeansNegative() {
        String csv = "日期,类型,金额\n2026-12-07,支出,(12.34)\n";

        CsvParser.Row row = CsvParser.parse(csv).rows.get(0);

        assertEquals(1234L, row.amount);
        assertEquals("expense", row.type);
    }

    @Test
    public void stripsCurrencySymbolsAndGrouping() {
        String csv = "日期,金额\n2026-12-07,\"¥1,234.50\"\n";

        assertEquals(123450L, CsvParser.parse(csv).rows.get(0).amount);
    }

    @Test
    public void detectsTabDelimiter() {
        String csv = "日期\t类型\t金额\t备注\n2026-12-07\t支出\t9.9\t地铁\n";

        CsvParser.Result result = CsvParser.parse(csv);

        assertEquals(1, result.rows.size());
        assertEquals(990L, result.rows.get(0).amount);
        assertEquals("地铁", result.rows.get(0).note);
    }

    @Test
    public void fallsBackToFixedColumnOrderWithoutHeader() {
        String csv = "2026-12-07,支出,18.5,交通,现金,打车\n";

        CsvParser.Result result = CsvParser.parse(csv);

        assertFalse(result.hasHeader);
        assertEquals(1, result.rows.size());
        assertEquals(1850L, result.rows.get(0).amount);
        assertEquals("交通", result.rows.get(0).categoryName);
    }

    @Test
    public void unrecognisedTypeFallsBackToExpense() {
        String csv = "日期,类型,金额\n2026-12-07,其他,5\n";

        assertEquals("expense", CsvParser.parse(csv).rows.get(0).type);
    }

    @Test
    public void transferTypeIsKept() {
        String csv = "日期,类型,金额,转入账户\n2026-12-07,转账,50,信用卡\n";

        CsvParser.Row row = CsvParser.parse(csv).rows.get(0);

        assertEquals("transfer", row.type);
        assertEquals("信用卡", row.toAccountName);
    }

    @Test
    public void emptyInputYieldsEmptyResult() {
        assertTrue(CsvParser.parse(null).rows.isEmpty());
        assertTrue(CsvParser.parse("   ").rows.isEmpty());
    }

    @Test
    public void decodeStripsBom() {
        byte[] bytes = ("\uFEFF日期,金额\n2026-12-07,1\n").getBytes(StandardCharsets.UTF_8);

        assertEquals("日期,金额", CsvParser.decode(bytes).split("\n")[0]);
    }

    @Test
    public void decodeFallsBackToGbk() {
        byte[] bytes = "日期,金额,备注\n2026-12-07,1,午饭\n".getBytes(Charset.forName("GBK"));

        String text = CsvParser.decode(bytes);

        assertTrue(text.startsWith("日期"));
        assertTrue(text.contains("午饭"));
    }

    @Test
    public void decodeHandlesEmptyInput() {
        assertEquals("", CsvParser.decode(null));
        assertEquals("", CsvParser.decode(new byte[0]));
    }
}
