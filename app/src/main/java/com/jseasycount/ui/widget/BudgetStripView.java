/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.jseasycount.R;
import com.jseasycount.util.L10n;

/**
 * 单行预算条：左边一段「已用」、右边一段「剩余」，中缝里放百分比。
 *
 * <p>两段各自是独立的圆角胶囊，断面自然收圆，不会出现一刀截断的硬边；
 * 文字中心就是进度点，0% 与 100% 时文字会被夹在轨道两端之内，永远不出框。
 * 超支时左段换成支出红，右段自然消失。</p>
 *
 * <p>没有预算的月份走 {@link #setNoBudget()}：同一条灰轨道断开、中缝显示「未设置预算」，
 * 高度与正常态完全一致——汇总卡片的固定高度就靠这一点，任何月份都不再改变卡片高度。</p>
 */
public class BudgetStripView extends View {

    private static final float BAR_HEIGHT_DP = 6f;
    private static final float GAP_DP = 6f;
    private static final float MIN_DASH_DP = 8f;
    private static final float TEXT_SIZE_SP = 11f;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float barHeight;
    private final float gap;
    private final float minDash;
    private final int trackColor;
    private final int brandColor;
    private final int expenseColor;
    private final int textColor;
    private final int dimTextColor;

    private float ratio;
    private boolean exceeded;
    private boolean placeholder;
    private String label = "0%";

    public BudgetStripView(Context context) {
        this(context, null);
    }

    public BudgetStripView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        barHeight = BAR_HEIGHT_DP * density;
        gap = GAP_DP * density;
        minDash = MIN_DASH_DP * density;

        trackColor = ContextCompat.getColor(context, R.color.divider);
        brandColor = ContextCompat.getColor(context, R.color.brand);
        expenseColor = ContextCompat.getColor(context, R.color.expense);

        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        textPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_SIZE_SP,
                getResources().getDisplayMetrics()));
        textColor = ContextCompat.getColor(context, R.color.text_primary);
        dimTextColor = ContextCompat.getColor(context, R.color.text_hint);
        textPaint.setColor(textColor);
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    /**
     * @param ratio    0~1 的进度，超支按 1 处理
     * @param percent  文字显示的百分比，可以超过 100
     * @param exceeded 是否已超支
     */
    public void setData(float ratio, int percent, boolean exceeded) {
        this.ratio = Math.max(0f, Math.min(1f, ratio));
        this.exceeded = exceeded;
        this.placeholder = false;
        this.label = percent + "%";
        setContentDescription(L10n.fmt(R.string.budget_used_percent, percent));
        invalidate();
    }

    /** 本月没有预算：整条轨道置灰、中缝显示「未设置预算」，高度与正常态一致 */
    public void setNoBudget() {
        this.ratio = 0f;
        this.exceeded = false;
        this.placeholder = true;
        this.label = getContext().getString(R.string.budget_not_set);
        setContentDescription(label);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float textHeight = fm.descent - fm.ascent;
        int desiredHeight = (int) Math.ceil(Math.max(barHeight, textHeight))
                + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(
                resolveSize(getSuggestedMinimumWidth(), widthMeasureSpec),
                resolveSize(desiredHeight, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float left = getPaddingLeft();
        float right = getWidth() - getPaddingRight();
        if (right <= left) {
            return;
        }
        float centerY = getHeight() / 2f;
        float top = centerY - barHeight / 2f;
        float bottom = top + barHeight;
        float radius = barHeight / 2f;

        float textWidth = textPaint.measureText(label);
        float progressX = left + (right - left) * ratio;

        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseline = centerY - (fm.ascent + fm.descent) / 2f;

        if (placeholder) {
            // 未设置预算：整条灰轨道断开，文字居中，整块呈置灰不可用态
            float textX = left + (right - left - textWidth) / 2f;
            float leftEnd = textX - gap;
            float rightStart = textX + textWidth + gap;
            barPaint.setColor(trackColor);
            if (leftEnd > left) {
                canvas.drawRoundRect(left, top, leftEnd, bottom, radius, radius, barPaint);
            }
            if (rightStart < right) {
                canvas.drawRoundRect(rightStart, top, right, bottom, radius, radius, barPaint);
            }
            textPaint.setColor(dimTextColor);
            canvas.drawText(label, textX, baseline, textPaint);
            textPaint.setColor(textColor);
            return;
        }

        // 文字中心对齐进度点，两端做夹取，保证任何时候都完整可见
        float textX = progressX - textWidth / 2f;
        if (textX < left) {
            textX = left;
        }
        if (textX + textWidth > right) {
            textX = right - textWidth;
        }

        float usedWidth = textX - gap - left;
        if (ratio > 0f && usedWidth < minDash) {
            // 极低占比时「已用」会被中缝吃掉，保底留一小截，文字随之右让
            usedWidth = minDash;
            textX = left + usedWidth + gap;
            if (textX + textWidth > right) {
                textX = right - textWidth;
            }
        }
        if (usedWidth < 0f) {
            usedWidth = 0f;
        }

        float restFrom = textX + textWidth + gap;
        float restWidth = right - restFrom;
        if (restWidth < 0f) {
            restWidth = 0f;
        }

        if (usedWidth > 0f) {
            barPaint.setColor(exceeded ? expenseColor : brandColor);
            canvas.drawRoundRect(left, top, left + usedWidth, bottom, radius, radius, barPaint);
        }
        if (restWidth > 0f) {
            barPaint.setColor(trackColor);
            canvas.drawRoundRect(restFrom, top, restFrom + restWidth, bottom, radius, radius, barPaint);
        }

        canvas.drawText(label, textX, baseline, textPaint);
    }
}
