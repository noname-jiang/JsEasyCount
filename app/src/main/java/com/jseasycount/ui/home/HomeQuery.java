/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.home;

import com.jseasycount.domain.Period;

/** 明细列表的一次查询条件。 */
public class HomeQuery {

    public long ledgerId;

    public long start;

    public long end;

    public String type;

    public Long accountId;

    public Long categoryId;

    public Long tagId;

    public String keyword;

    public static HomeQuery month(long ledgerId, int year, int month, int monthStartDay) {
        Period period = Period.ofMonth(year, month, monthStartDay);
        HomeQuery query = new HomeQuery();
        query.ledgerId = ledgerId;
        query.start = period.start;
        query.end = period.end;
        return query;
    }

    /** 不限时间，全部流水（列表靠滚动翻历史） */
    public static HomeQuery all(long ledgerId) {
        Period period = Period.ofAll();
        HomeQuery query = new HomeQuery();
        query.ledgerId = ledgerId;
        query.start = period.start;
        query.end = period.end;
        return query;
    }
}
