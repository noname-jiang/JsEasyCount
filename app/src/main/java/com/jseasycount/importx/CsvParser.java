/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.importx;

import com.jseasycount.R;
import com.jseasycount.util.L10n;

import com.jseasycount.domain.Money;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * CSV 账单解析。支持带表头（中文/英文别名）与无表头两种形态，
 * 列顺序兜底为：日期, 类型, 金额, 分类, 账户, 备注。
 */
public final class CsvParser {

    public static class Result {

        public final List<Row> rows = new ArrayList<>();

        public int skipped;

        public boolean hasHeader;
    }

    /** 导入用的中间行。金额单位：分 */
    public static final class Row {

        public long happenedAt;

        public String type = "expense";

        public long amount;

        public String categoryName;

        public String accountName;

        public String toAccountName;

        public String note;

        public String tagNames;

        /** CSV 里的「账本」列：为空表示落到当前账本 */
        public String ledgerName;

        /** CSV 里的「币种」列：中文名称，为空表示按账本币种 */
        public String currencyName;

        public boolean usable = true;

        public String reason;

        public long ledgerId;
    }

    private CsvParser() {
    }

    /** 文本解码：优先 UTF-8，遇到非法字节回退 GBK（微信/支付宝导出的常见编码） */
    public static String decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        String utf8 = tryDecode(bytes, StandardCharsets.UTF_8);
        if (utf8 != null) {
            return stripBom(utf8);
        }
        String gbk = tryDecode(bytes, Charset.forName("GBK"));
        return gbk == null ? stripBom(new String(bytes, StandardCharsets.UTF_8)) : stripBom(gbk);
    }

    private static String tryDecode(byte[] bytes, Charset charset) {
        try {
            return charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private static String stripBom(String text) {
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            return text.substring(1);
        }
        return text;
    }

    private static final Map<String, String> ALIASES = new HashMap<>();

    static {
        alias("date", "日期", "交易时间", "交易日期", "记账日期", "date", "datetime");
        alias("timeOfDay", "时间", "时刻", "time");
        alias("type", "类型", "收支", "收支类型", "交易类型", "type");
        alias("amount", "金额", "金额(元)", "金额（元）", "交易金额", "收支金额", "amount");
        alias("category", "分类", "类别", "交易分类", "category");
        alias("account", "账户", "支付账户", "账号", "account");
        alias("toAccount", "转入账户", "对方账户", "to", "toaccount");
        alias("note", "备注", "说明", "交易说明", "note", "memo", "description");
        alias("tags", "标签", "tag", "tags");
        alias("ledger", "账本", "账本名称", "所属账本", "ledger", "book");
        alias("currency", "币种", "货币", "currency");
    }

    private static void alias(String field, String... names) {
        for (String name : names) {
            ALIASES.put(name.toLowerCase(Locale.CHINA).trim(), field);
        }
    }

    public static Result parse(String text) {
        Result result = new Result();
        if (text == null || text.trim().isEmpty()) {
            return result;
        }
        char delimiter = detectDelimiter(text);

        List<List<String>> table = new ArrayList<>();
        for (String line : splitLines(text)) {
            if (line.trim().isEmpty()) {
                continue;
            }
            table.add(splitLine(line, delimiter));
        }
        if (table.isEmpty()) {
            return result;
        }

        Map<String, Integer> columns = detectHeader(table.get(0));
        int start = 1;
        if (columns.isEmpty()) {
            columns.put("date", 0);
            columns.put("type", 1);
            columns.put("amount", 2);
            columns.put("category", 3);
            columns.put("account", 4);
            columns.put("note", 5);
            start = 0;
            result.hasHeader = false;
        } else {
            result.hasHeader = true;
        }

        for (int i = start; i < table.size(); i++) {
            List<String> cells = table.get(i);
            Row row = new Row();
            String date = cell(cells, columns.get("date"));
            String type = cell(cells, columns.get("type"));
            String amount = cell(cells, columns.get("amount"));
            row.categoryName = cell(cells, columns.get("category"));
            row.accountName = cell(cells, columns.get("account"));
            row.toAccountName = cell(cells, columns.get("toAccount"));
            row.note = cell(cells, columns.get("note"));
            row.tagNames = cell(cells, columns.get("tags"));
            row.ledgerName = cell(cells, columns.get("ledger"));
            row.currencyName = cell(cells, columns.get("currency"));

            Long cents = parseAmountCents(amount);
            if (cents == null || cents == 0L) {
                row.usable = false;
                row.reason = L10n.s(com.jseasycount.R.string.import_reason_amount);
                result.skipped++;
                continue;
            }
            row.amount = Math.abs(cents);
            row.type = normalizeType(type, cents);
            row.happenedAt = parseDate(date, cell(cells, columns.get("timeOfDay")));
            if (row.happenedAt <= 0) {
                row.usable = false;
                row.reason = L10n.s(com.jseasycount.R.string.import_reason_date);
                result.skipped++;
                continue;
            }
            result.rows.add(row);
        }
        return result;
    }

    /** 金额列：支持 ¥/￥、千分位、括号与前置负号（部分银行导出把支出写成负数）。 */
    private static Long parseAmountCents(String raw) {
        String value = raw == null ? "" : raw
                .replace("¥", "").replace("￥", "").replace(",", "").replace("，", "")
                .replace(" ", "").replace("\u00A0", "").trim();
        if (value.isEmpty()) {
            return null;
        }
        boolean negative = false;
        // (12.34) 视为 -12.34
        if (value.startsWith("(") && value.endsWith(")")) {
            negative = true;
            value = value.substring(1, value.length() - 1);
        }
        while (!value.isEmpty() && (value.charAt(0) == '-' || value.charAt(0) == '−'
                || value.charAt(0) == '+')) {
            if (value.charAt(0) != '+') {
                negative = !negative;
            }
            value = value.substring(1);
        }
        Long cents = com.jseasycount.domain.AmountExpression.evalToCents(value);
        if (cents == null) {
            return null;
        }
        return negative ? -cents : cents;
    }

    private static char detectDelimiter(String text) {
        int limit = Math.min(text.length(), 2000);
        int tabs = 0;
        int commas = 0;
        for (int i = 0; i < limit; i++) {
            char ch = text.charAt(i);
            if (ch == '\n') {
                break;
            }
            if (ch == '\t') {
                tabs++;
            } else if (ch == ',') {
                commas++;
            }
        }
        return tabs > commas ? '\t' : ',';
    }

    private static Map<String, Integer> detectHeader(List<String> header) {
        Map<String, Integer> columns = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String key = header.get(i).toLowerCase(Locale.CHINA).trim()
                    .replace("\uFEFF", "");
            String field = ALIASES.get(key);
            if (field != null && !columns.containsKey(field)) {
                columns.put(field, i);
            }
        }
        if (!columns.containsKey("date") || !columns.containsKey("amount")) {
            return new HashMap<>();
        }
        return columns;
    }

    private static String cell(List<String> cells, Integer index) {
        if (index == null || index < 0 || index >= cells.size()) {
            return "";
        }
        return cells.get(index).trim();
    }

    private static String normalizeType(String raw, long cents) {
        String value = raw == null ? "" : raw.trim();
        String lower = value.toLowerCase(Locale.ROOT);
        if (value.contains("收入") || lower.startsWith("income") || value.contains("收款")
                || value.contains("转入")) {
            return "transfer".equals(raw) ? "transfer" : "income";
        }
        if (value.contains("转账") || lower.startsWith("transfer")) {
            return "transfer";
        }
        if (value.contains("支出") || lower.startsWith("expense") || value.contains("付款")
                || value.contains("消费")) {
            return "expense";
        }
        return cents < 0 ? "expense" : "expense";
    }

    private static long parseDate(String raw, String timeRaw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return 0L;
        }
        value = value.replace("年", "-").replace("月", "-").replace("日", "")
                .replace("/", "-").replace(".", "-").trim();
        String[] dateTime = value.split("[ T]+");
        String[] parts = dateTime[0].split("-");
        if (parts.length < 3) {
            return 0L;
        }
        try {
            int year = Integer.parseInt(parts[0]);
            int month = Integer.parseInt(parts[1]);
            int day = Integer.parseInt(parts[2]);
            // 两位年份（23-12-01 / 12/01/23 转写后）按 1970 起算，避免落到公元 23 年
            if (year >= 0 && year < 100) {
                year += year >= 70 ? 1900 : 2000;
            }
            int[] clock = {0, 0, 0};
            if (dateTime.length > 1) {
                StringBuilder rest = new StringBuilder();
                for (int i = 1; i < dateTime.length; i++) {
                    rest.append(dateTime[i]);
                }
                int[] parsed = parseClock(rest.toString());
                if (parsed != null) {
                    clock = parsed;
                }
            }
            // 自家导出与部分银行账单把日期、时间拆成两列，时间列单独给出时以它为准
            int[] column = parseClock(timeRaw);
            if (column != null) {
                clock = column;
            }
            Calendar calendar = Calendar.getInstance();
            calendar.clear();
            calendar.set(year, month - 1, day, clock[0], clock[1], clock[2]);
            return calendar.getTimeInMillis();
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    /**
     * 解析时间片段：24 小时制与带 上午/下午/AM/PM 的写法都能认，
     * "14:05"、"14:05:37"、"14:05:37.0"、"下午2:05"、"2:05 PM" 均返回 {时, 分, 秒}；
     * 认不出来返回 null，由调用方沿用已有时间。
     */
    private static int[] parseClock(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        boolean pm = value.contains("下午") || value.contains("晚上") || lower.contains("pm");
        boolean am = value.contains("上午") || value.contains("早上") || value.contains("凌晨")
                || lower.contains("am");
        value = value.replace("上午", "").replace("下午", "").replace("晚上", "")
                .replace("早上", "").replace("凌晨", "").replace("中午", "")
                .replaceAll("(?i)[ap]m", "").trim();
        String[] parts = value.split(":");
        if (parts.length < 2) {
            return null;
        }
        int hour = leadingNumber(parts[0]);
        int minute = leadingNumber(parts[1]);
        int second = parts.length > 2 ? leadingNumber(parts[2]) : 0;
        if (hour < 0 || minute < 0 || second < 0) {
            return null;
        }
        if (pm && hour < 12) {
            hour += 12;
        }
        if (am && hour == 12) {
            hour = 0;
        }
        if (hour > 23 || minute > 59 || second > 59) {
            return null;
        }
        return new int[]{hour, minute, second};
    }

    /** 取字符串里的第一段连续数字："37-0" → 37、"05" → 5，没有数字返回 -1。 */
    private static int leadingNumber(String value) {
        int index = 0;
        while (index < value.length() && !Character.isDigit(value.charAt(index))) {
            index++;
        }
        int start = index;
        while (index < value.length() && Character.isDigit(value.charAt(index))) {
            index++;
        }
        if (index == start) {
            return -1;
        }
        try {
            return Integer.parseInt(value.substring(start, index));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '"') {
                inQuotes = !inQuotes;
                current.append(ch);
            } else if ((ch == '\n' || ch == '\r') && !inQuotes) {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                lines.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        if (current.length() > 0) {
            lines.add(current.toString());
        }
        return lines;
    }

    private static List<String> splitLine(String line, char delimiter) {
        List<String> cells = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (ch == delimiter && !inQuotes) {
                cells.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        cells.add(current.toString());
        return cells;
    }
}