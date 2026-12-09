/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.export;

import com.jseasycount.App;
import com.jseasycount.R;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.Tag;
import com.jseasycount.domain.Currencies;
import com.jseasycount.util.L10n;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** CSV 生成：账户 / 分类 / 标签 / 流水，UTF-8 带 BOM 便于 Excel 直接打开。 */
public final class CsvWriter {

    public static final String BOM = "\uFEFF";

    private CsvWriter() {
    }

    public static String ledgersCsv() {
        StringBuilder sb = new StringBuilder(BOM);
        sb.append("id,name,currency,type,monthStartDay,createdAt\n");
        for (Ledger ledger : App.get().db().ledgerDao().all()) {
            sb.append(ledger.id).append(',')
                    .append(quote(ledger.name)).append(',')
                    .append(quote(ledger.currency)).append(',')
                    .append(quote(ledger.type)).append(',')
                    .append(ledger.monthStartDay).append(',')
                    .append(ledger.createdAt).append('\n');
        }
        return sb.toString();
    }

    public static String accountsCsv() {
        StringBuilder sb = new StringBuilder(BOM);
        sb.append("id,name,type,currency,initialBalance,sortOrder,hidden\n");
        List<Account> accounts = App.get().db().accountDao().all();
        for (Account account : accounts) {
            sb.append(account.id).append(',')
                    .append(quote(account.name)).append(',')
                    .append(quote(account.type)).append(',')
                    .append(quote(account.currency)).append(',')
                    .append(account.initialBalance).append(',')
                    .append(account.sortOrder).append(',')
                    .append(account.hidden ? 1 : 0).append('\n');
        }
        return sb.toString();
    }

    public static String categoriesCsv() {
        StringBuilder sb = new StringBuilder(BOM);
        sb.append("id,name,kind,level,parentId,sortOrder,icon\n");
        for (Category category : App.get().db().categoryDao().all()) {
            sb.append(category.id).append(',')
                    .append(quote(category.name)).append(',')
                    .append(quote(category.kind)).append(',')
                    .append(category.level).append(',')
                    .append(category.parentId == null ? "" : category.parentId).append(',')
                    .append(category.sortOrder).append(',')
                    .append(quote(category.icon)).append('\n');
        }
        return sb.toString();
    }

    public static String tagsCsv() {
        StringBuilder sb = new StringBuilder(BOM);
        sb.append("id,name,color,sortOrder\n");
        for (Tag tag : App.get().db().tagDao().all()) {
            sb.append(tag.id).append(',')
                    .append(quote(tag.name)).append(',')
                    .append(tag.color).append(',')
                    .append(tag.sortOrder).append('\n');
        }
        return sb.toString();
    }

    public static String transactionsCsv() {
        StringBuilder sb = new StringBuilder(BOM);
        sb.append("日期,时间,类型,金额,分类,账户,转入账户,标签,备注,计入统计,账本,币种\n");
        List<com.jseasycount.data.model.TxRow> rows = App.get().db().transactionDao().allRows();
        // 和 App 列表看到的完全一致：手机当前时区、24 小时制、精确到秒
        SimpleDateFormat day = dateFormat("yyyy-MM-dd");
        SimpleDateFormat time = dateFormat("HH:mm:ss");
        for (com.jseasycount.data.model.TxRow row : rows) {
            Date date = new Date(row.tx.happenedAt);
            sb.append(day.format(date)).append(',')
                    .append(time.format(date)).append(',')
                    .append(typeLabel(row.tx.type)).append(',')
                    .append(amountOf(row.tx.amount)).append(',')
                    .append(quote(row.categoryName == null ? "" : row.categoryName)).append(',')
                    .append(quote(row.accountName == null ? "" : row.accountName)).append(',')
                    .append(quote(row.toAccountName == null ? "" : row.toAccountName)).append(',')
                    .append(quote(row.tagNames == null ? "" : row.tagNames.replace(' ', '|'))).append(',')
                    .append(quote(row.tx.note == null ? "" : row.tx.note)).append(',')
                    .append(row.tx.excludeFromStats ? 0 : 1).append(',')
                    .append(quote(ledgerName(row.tx.ledgerId))).append(',')
                    .append(quote(Currencies.name(row.tx.currency))).append('\n');
        }
        return sb.toString();
    }

    /**
     * 日期时间格式化：固定用手机当前时区、24 小时制，
     * 不跟随 App 语言或系统区域的日历差异，保证导出值就是列表里的值。
     */
    private static SimpleDateFormat dateFormat(String pattern) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.ROOT);
        format.setTimeZone(TimeZone.getDefault());
        return format;
    }

    private static String ledgerName(long ledgerId) {
        Ledger ledger = App.get().db().ledgerDao().byId(ledgerId);
        return ledger == null ? "" : ledger.name;
    }

    public static String typeLabel(String type) {
        if ("income".equals(type)) {
            return L10n.s(R.string.type_income);
        }
        if ("transfer".equals(type)) {
            return L10n.s(R.string.type_transfer);
        }
        return L10n.s(R.string.type_expense);
    }

    public static String amountOf(long cents) {
        return String.format(Locale.CHINA, "%.2f", cents / 100.0);
    }

    public static String quote(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
