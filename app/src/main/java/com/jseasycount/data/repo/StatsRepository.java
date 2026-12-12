/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.repo;

import com.jseasycount.R;
import com.jseasycount.util.L10n;

import com.jseasycount.App;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.model.BucketPoint;
import com.jseasycount.data.model.BucketRow;
import com.jseasycount.data.model.CatNode;
import com.jseasycount.data.model.CategoryTotal;
import com.jseasycount.data.model.InsightsData;
import com.jseasycount.data.model.SummaryRow;
import com.jseasycount.domain.Period;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 洞察页聚合：区间汇总、趋势分桶、分类排行。口径与明细一致（剔除 excludeFromStats 与转账）。 */
public class StatsRepository {

    public static final String SCOPE_MONTH = "month";
    public static final String SCOPE_YEAR = "year";
    public static final String SCOPE_ALL = "all";
    public static final String SCOPE_CUSTOM = "custom";

    private final AppDatabase db = App.get().db();

    public static class Request {
        public long ledgerId;
        public String scope = SCOPE_MONTH;
        public int year;
        public int month;
        public int startDay = 1;
        public long customStart;
        public long customEnd;
        public String type = "expense";
        public long ledgerCreatedAt = System.currentTimeMillis();
    }

    public InsightsData load(Request req) {
        InsightsData data = new InsightsData();
        data.scope = req.scope;
        data.type = req.type;

        Period period = resolvePeriod(req);
        data.periodLabel = periodLabel(req, period);
        data.rangeLabel = rangeLabel(req, period);

        List<SummaryRow> summary = db.transactionDao().summary(req.ledgerId, period.start, period.end);
        long count = 0;
        for (SummaryRow row : summary) {
            if ("income".equals(row.type)) {
                data.incomeTotal = row.total;
                count += row.count;
            } else if ("expense".equals(row.type)) {
                data.expenseTotal = row.total;
                count += row.count;
            }
        }
        data.count = count;

        String bucketFormat = bucketFormat(req);
        data.series.addAll(buildSeries(req, period, bucketFormat));

        if ("balance".equals(req.type)) {
            data.total = data.incomeTotal - data.expenseTotal;
        } else {
            data.total = "income".equals(req.type) ? data.incomeTotal : data.expenseTotal;
            data.categories.addAll(buildCategories(req, period));
        }

        long denominator = denominator(req, period, data.series.size());
        data.average = denominator > 0 ? data.total / denominator : 0L;
        data.chartAverage = data.series.isEmpty() ? 0L : data.total / data.series.size();
        return data;
    }

    private Period resolvePeriod(Request req) {
        switch (req.scope) {
            case SCOPE_YEAR:
                return Period.ofYear(req.year, req.startDay);
            case SCOPE_ALL:
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(req.ledgerCreatedAt);
                long start = Period.ofYear(c.get(Calendar.YEAR), req.startDay).start;
                Calendar now = Calendar.getInstance();
                long end = Period.ofMonth(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, req.startDay)
                        .end;
                return new Period(start, end);
            case SCOPE_CUSTOM:
                return Period.custom(req.customStart, req.customEnd);
            case SCOPE_MONTH:
            default:
                return Period.ofMonth(req.year, req.month, req.startDay);
        }
    }

    private String periodLabel(Request req, Period period) {
        switch (req.scope) {
            case SCOPE_YEAR:
                return req.year + L10n.s(R.string.scope_year);
            case SCOPE_ALL:
                return L10n.s(R.string.all);
            case SCOPE_CUSTOM: {
                Calendar s = Calendar.getInstance();
                s.setTimeInMillis(req.customStart);
                Calendar e = Calendar.getInstance();
                e.setTimeInMillis(req.customEnd);
                boolean sameYear = s.get(Calendar.YEAR) == e.get(Calendar.YEAR);
                String pattern = sameYear ? "%1$tm.%1$td" : "%1$ty.%1$tm.%1$td";
                return String.format(pattern, s) + " - " + String.format(pattern, e);
            }
            case SCOPE_MONTH:
            default:
                return Period.label(req.year, req.month);
        }
    }

    /**
     * 卡片头用的区间边界：11月01日 – 11月30日。整年口径只给月份（1月 – 12月），
     * 「全部」没有边界，直接用「全部」。
     */
    private String rangeLabel(Request req, Period period) {
        if (SCOPE_ALL.equals(req.scope)) {
            return L10n.s(R.string.all);
        }
        if (SCOPE_YEAR.equals(req.scope) && Period.clampStartDay(req.startDay) == 1) {
            return L10n.monthRange(period.start, period.end - 1);
        }
        return L10n.dateRange(period.start, period.end);
    }

    private String bucketFormat(Request req) {
        switch (req.scope) {
            case SCOPE_YEAR:
                return "%Y-%m";
            case SCOPE_ALL:
                return "%Y";
            case SCOPE_CUSTOM: {
                long days = Math.max(1, Math.round((req.customEnd - req.customStart) / 86400000.0) + 1);
                if (days <= 60) {
                    return "%Y-%m-%d";
                }
                long months = Math.max(1, days / 30);
                return months <= 24 ? "%Y-%m" : "%Y";
            }
            case SCOPE_MONTH:
            default:
                return "%Y-%m-%d";
        }
    }

    private List<BucketPoint> buildSeries(Request req, Period period, String format) {
        Map<String, Long> totals = new LinkedHashMap<>();
        for (BucketRow row : db.transactionDao().series(req.ledgerId, "income".equals(req.type) || "balance".equals(req.type) ? "income" : "expense",
                period.start, period.end, format)) {
            totals.put(row.bucket, row.total);
        }
        Map<String, Long> merged = new LinkedHashMap<>();
        if ("balance".equals(req.type)) {
            Map<String, Long> expenses = new LinkedHashMap<>();
            for (BucketRow row : db.transactionDao().series(req.ledgerId, "expense",
                    period.start, period.end, format)) {
                expenses.put(row.bucket, row.total);
            }
            for (String key : totals.keySet()) {
                merged.put(key, totals.get(key));
            }
            for (Map.Entry<String, Long> entry : expenses.entrySet()) {
                Long income = merged.get(entry.getKey());
                merged.put(entry.getKey(), (income == null ? 0L : income) - entry.getValue());
            }
        } else {
            merged.putAll(totals);
        }

        List<String> labels = generateLabels(period, format);
        List<BucketPoint> points = new ArrayList<>(labels.size());
        for (String label : labels) {
            Long value = merged.get(label);
            points.add(new BucketPoint(label, value == null ? 0L : value));
        }
        return points;
    }

    private List<String> generateLabels(Period period, String format) {
        List<String> labels = new ArrayList<>();
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(period.start);
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat(
                "%Y-%m-%d".equals(format) ? "yyyy-MM-dd" : ("%Y-%m".equals(format) ? "yyyy-MM" : "yyyy"),
                java.util.Locale.CHINA);
        int field = "%Y-%m-%d".equals(format) ? Calendar.DAY_OF_MONTH
                : ("%Y-%m".equals(format) ? Calendar.MONTH : Calendar.YEAR);
        int guard = 0;
        while (c.getTimeInMillis() < period.end && guard < 600) {
            labels.add(sdf.format(c.getTime()));
            c.add(field, 1);
            guard++;
        }
        return labels;
    }

    private long denominator(Request req, Period period, int seriesSize) {
        switch (req.scope) {
            case SCOPE_YEAR:
                return 12;
            case SCOPE_ALL:
                return Math.max(1, seriesSize);
            case SCOPE_CUSTOM:
                return period.days();
            case SCOPE_MONTH:
            default:
                return period.days();
        }
    }

    private List<CatNode> buildCategories(Request req, Period period) {
        List<Category> categories = db.categoryDao().byKind(req.type);
        Map<Long, Category> byId = new HashMap<>();
        Map<Long, CatNode> nodes = new HashMap<>();
        for (Category category : categories) {
            byId.put(category.id, category);
            nodes.put(category.id, new CatNode(category.id, category.name, category.icon));
        }

        List<CategoryTotal> totals = db.transactionDao().categoryTotals(req.ledgerId, req.type,
                period.start, period.end);
        Map<Long, Long> parentTotals = new HashMap<>();
        Map<Long, Integer> parentCounts = new HashMap<>();
        for (CategoryTotal total : totals) {
            Category category = byId.get(total.categoryId);
            CatNode node = nodes.get(total.categoryId);
            if (category == null || node == null) {
                continue;
            }
            node.total = total.total;
            node.count = total.count;
            Long rootId = category.parentId != null ? category.parentId : category.id;
            Long current = parentTotals.get(rootId);
            parentTotals.put(rootId, (current == null ? 0L : current) + total.total);
            Integer currentCount = parentCounts.get(rootId);
            parentCounts.put(rootId, (currentCount == null ? 0 : currentCount) + total.count);
        }

        List<CatNode> roots = new ArrayList<>();
        for (Category category : categories) {
            if (category.parentId != null) {
                continue;
            }
            Long total = parentTotals.get(category.id);
            if (total == null || total <= 0) {
                continue;
            }
            CatNode root = nodes.get(category.id);
            if (root == null) {
                continue;
            }
            root.total = total;
            Integer count = parentCounts.get(category.id);
            root.count = count == null ? 0 : count;
            for (Category child : categories) {
                if (child.parentId != null && child.parentId.equals(category.id)) {
                    CatNode childNode = nodes.get(child.id);
                    if (childNode != null && childNode.total > 0) {
                        root.children.add(childNode);
                    }
                }
            }
            Collections.sort(root.children, (a, b) -> Long.compare(b.total, a.total));
            roots.add(root);
        }
        Collections.sort(roots, (a, b) -> Long.compare(b.total, a.total));
        return roots;
    }
}
