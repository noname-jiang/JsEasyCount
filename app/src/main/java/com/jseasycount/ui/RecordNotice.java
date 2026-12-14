/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui;

import android.content.Context;

import com.jseasycount.ai.QuickRecordService;
import com.jseasycount.domain.Money;
import com.jseasycount.util.L10n;

/**
 * 记账完成的统一提示：普通记账、一句话记账、图片记账（确认与分享两条路径）都走这里，
 * 保证一笔账落地后出现的永远是同一句话。
 *
 * <p>文案格式：-¥35.00 · 餐饮-午餐 · 12月6日 12:30 · 日常账本，点分隔，空项自动省略。</p>
 *
 * <p>载体是系统通知而不是 Toast：分享图片记账时 App 在后台，Toast 会被系统丢掉，
 * 四条路径统一用通知才不会「有的看得见、有的看不见」。</p>
 */
public final class RecordNotice {

    private RecordNotice() {
    }

    /** 一句话 / 图片记账的解析结果直接用这个重载 */
    public static void done(Context context, QuickRecordService.Draft draft) {
        if (draft == null) {
            return;
        }
        done(context, draft.type, draft.amountCents, draft.currency,
                draft.categoryPath, draft.ledgerName, draft.happenedAt);
    }

    /** 普通记账页按字段拼出同一句话；分类、账本可以是空串 */
    public static void done(Context context, String type, long amountCents, String currency,
                            String categoryPath, String ledgerName, long happenedAt) {
        RecordNotify.done(context, text(type, amountCents, currency,
                categoryPath, ledgerName, happenedAt));
    }

    /** 只取文案：分享图片记账要自己决定什么时候把结果发出去 */
    public static String text(QuickRecordService.Draft draft) {
        return draft == null ? "" : text(draft.type, draft.amountCents, draft.currency,
                draft.categoryPath, draft.ledgerName, draft.happenedAt);
    }

    public static String text(String type, long amountCents, String currency,
                              String categoryPath, String ledgerName, long happenedAt) {
        StringBuilder line = new StringBuilder(Money.signed(amountCents, currency, type));
        join(line, categoryPath);
        join(line, L10n.dateTime(happenedAt));
        join(line, ledgerName);
        return line.toString();
    }

    /** 空项直接跳过，省掉重复的分隔点 */
    private static void join(StringBuilder line, String part) {
        if (part != null && !part.isEmpty()) {
            line.append(" · ").append(part);
        }
    }
}