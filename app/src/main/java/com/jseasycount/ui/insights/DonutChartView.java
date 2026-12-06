/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.insights;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.jseasycount.R;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.L10n;
import com.jseasycount.data.model.CatNode;
import com.jseasycount.domain.Money;

import java.util.ArrayList;
import java.util.List;

/** 分类占比环形图：自绘，中心显示合计。 */
public class DonutChartView extends View {

    private final List<CatNode> nodes = new ArrayList<>();

    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint centerSubPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private long total;

    private boolean hideAmounts;

    private String currency = "CNY";

    public DonutChartView(Context context) {
        this(context, null);
    }

    public DonutChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeWidth(dp(14));
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        centerPaint.setTextAlign(Paint.Align.CENTER);
        centerPaint.setTextSize(dp(15));
        centerPaint.setFakeBoldText(true);
        centerPaint.setColor(ContextCompat.getColor(context, R.color.text_primary));
        centerSubPaint.setTextAlign(Paint.Align.CENTER);
        centerSubPaint.setTextSize(dp(10));
        centerSubPaint.setColor(ContextCompat.getColor(context, R.color.text_hint));
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    public void setData(List<CatNode> data, long total, String currency, boolean hideAmounts) {
        nodes.clear();
        if (data != null) {
            nodes.addAll(data);
        }
        this.total = total;
        this.currency = currency == null ? "CNY" : currency;
        this.hideAmounts = hideAmounts;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width == 0 || height == 0) {
            return;
        }
        float size = Math.min(width, height) - dp(10);
        float cx = width / 2f;
        float cy = height / 2f;
        RectF box = new RectF(cx - size / 2f + dp(7), cy - size / 2f + dp(7),
                cx + size / 2f - dp(7), cy + size / 2f - dp(7));

        if (nodes.isEmpty() || total <= 0) {
            arcPaint.setColor(ContextCompat.getColor(getContext(), R.color.surface_alt));
            canvas.drawArc(box, 0, 360, false, arcPaint);
            canvas.drawText(L10n.s(R.string.none), cx, cy + dp(4), centerSubPaint);
            return;
        }

        float start = -90f;
        for (CatNode node : nodes) {
            float sweep = 360f * (node.total / (float) total);
            arcPaint.setColor(UiKit.chartColor(node.id));
            canvas.drawArc(box, start + 1.2f, Math.max(1f, sweep - 2.4f), false, arcPaint);
            start += sweep;
        }

        String main = hideAmounts ? "****" : Money.format(total, currency);
        canvas.drawText(main, cx, cy + dp(2), centerPaint);
        canvas.drawText(L10n.s(R.string.chart_donut_total), cx, cy + dp(16), centerSubPaint);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = (int) dp(190);
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            height = MeasureSpec.getSize(heightMeasureSpec);
        }
        setMeasuredDimension(width, height);
    }
}
