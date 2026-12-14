/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui;

import android.content.Context;

import com.jseasycount.R;
import com.jseasycount.ai.QuickRecordService;
import com.jseasycount.domain.Money;
import com.jseasycount.domain.Period;
import com.jseasycount.util.L10n;

/**
 * 记账完成的统一提示：普通记账、一句话记账、图片记账（确认与分享两条路径）都走这里，
 * 保证一笔账落地后屏幕上出现的永远是同一句话。
 *
 * <p>文案格式：已记账：-¥35.00 · 午餐 · 日常账本，不是今天时前面再带日期。</p>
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
                draft.categoryName, draft.ledgerName, draft.happenedAt);
    }

    /** 同上，但要的是纯文本：分享图片记账把它塞进系统通知 */
    public static String text(QuickRecordService.Draft draft) {
        if (draft == null) {
            return "";
        }
        return text(draft.type, draft.amountCents, draft.currency,
                draft.categoryName, draft.ledgerName, draft.happenedAt);
    }

    /** 普通记账页按字段拼出同一句话；分类名、账本名可以是空串 */
    public static void done(Context context, String type, long amountCents, String currency,
                           String categoryName, String ledgerName, long happenedAt) {
        UiKit.toast(context, text(type, amountCents, currency, categoryName, ledgerName, happenedAt));
    }

    /** 一句话的纯文本版本：Toast 与系统通知共用，保证两处永远是同一句话 */
    public static String text(String type, long amountCents, String currency,
                              String categoryName, String ledgerName, long happenedAt) {
        StringBuilder detail = new StringBuilder();
        if (Period.dayStart(happenedAt) != Period.dayStart(System.currentTimeMillis())) {
            detail.append(L10n.monthDay(happenedAt)).append(" · ");
        }
        detail.append(Money.signed(amountCents, currency, type));
        if (categoryName != null && !categoryName.isEmpty()) {
            detail.append(" · ").append(categoryName);
        }
        if (ledgerName != null && !ledgerName.isEmpty()) {
            detail.append(" · ").append(ledgerName);
        }
        return L10n.fmt(R.string.quick_record_toast_done, detail.toString());
    }
}
