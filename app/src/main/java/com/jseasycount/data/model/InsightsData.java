/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.model;

import java.util.ArrayList;
import java.util.List;

/** 洞察页一次查询的全部结果。 */
public class InsightsData {

    public String scope = "month";

    public String type = "expense";

    public String periodLabel = "";

    public long total;

    public long count;

    public long average;

    public long chartAverage;

    public long incomeTotal;

    public long expenseTotal;

    public final List<BucketPoint> series = new ArrayList<>();

    public final List<CatNode> categories = new ArrayList<>();

    public boolean isEmpty() {
        return total == 0 && count == 0;
    }
}
