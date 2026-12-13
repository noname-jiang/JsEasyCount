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
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.jseasycount.R;
import com.jseasycount.data.model.BucketPoint;
import com.jseasycount.domain.Money;
import com.jseasycount.util.L10n;

import java.util.ArrayList;
import java.util.List;

/**
 * 趋势柱状图：自绘。
 *
 * <p>布局分三层：顶部留白（选中数值由外部文本展示）、中部柱子区、底部刻度。
 * 刻度按可用宽度自适应抽稀，避免 30 天的日刻度互相重叠。</p>
 */
public class BarChartView extends View {

    public interface Listener {
        void onPointSelected(BucketPoint point);
    }

    private final List<BucketPoint> points = new ArrayList<>();

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint avgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint emptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private long average;

    private boolean hideAmounts;

    private String currency = "CNY";

    private int selected = -1;

    private float left;

    private float right;

    private float top;

    private float bottom;

    private float slot;

    /** 复用同一个矩形，onDraw 里不再为每根柱子新建对象 */
    private final RectF barRect = new RectF();

    private Listener listener;

    public BarChartView(Context context) {
        this(context, null);
    }

    public BarChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setClickable(true);

        textPaint.setColor(ContextCompat.getColor(context, R.color.text_hint));
        textPaint.setTextSize(sp(9));
        textPaint.setTextAlign(Paint.Align.CENTER);

        valuePaint.setColor(ContextCompat.getColor(context, R.color.text_primary));
        valuePaint.setTextSize(sp(10));
        valuePaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setFakeBoldText(true);

        axisPaint.setColor(ContextCompat.getColor(context, R.color.divider));
        axisPaint.setStrokeWidth(dp(1));

        barPaint.setColor(ContextCompat.getColor(context, R.color.brand));
        avgPaint.setColor(ContextCompat.getColor(context, R.color.text_hint));
        avgPaint.setStrokeWidth(dp(1));
        avgPaint.setStyle(Paint.Style.STROKE);

        emptyPaint.setColor(ContextCompat.getColor(context, R.color.text_hint));
        emptyPaint.setTextSize(sp(12));
        emptyPaint.setTextAlign(Paint.Align.CENTER);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    /** 画布里的文字要跟随系统字号，dp 换算会让设置里的字号对图表失效 */
    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setData(List<BucketPoint> data, long average, String currency, boolean hideAmounts) {
        points.clear();
        if (data != null) {
            points.addAll(data);
        }
        this.average = average;
        this.currency = currency == null ? "CNY" : currency;
        this.hideAmounts = hideAmounts;
        this.selected = -1;
        invalidate();
    }

    public void clearSelection() {
        selected = -1;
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
        left = dp(6);
        right = width - dp(6);
        top = dp(16);
        bottom = height - dp(20);

        if (points.isEmpty()) {
            canvas.drawText(L10n.s(R.string.chart_no_data), width / 2f, height / 2f, emptyPaint);
            return;
        }

        long max = 0;
        for (BucketPoint point : points) {
            max = Math.max(max, Math.abs(point.value));
        }
        if (max == 0) {
            max = 1;
        }

        slot = (right - left) / points.size();
        float barWidth = Math.min(dp(16), Math.max(dp(2), slot * 0.62f));

        // 基线
        canvas.drawLine(left, bottom, right, bottom, axisPaint);

        // 平均值虚线 + 右侧标签
        if (average > 0 && average <= max) {
            float y = bottom - (bottom - top) * (average / (float) max);
            float dash = dp(3);
            for (float x = left; x < right; x += dash * 3) {
                canvas.drawLine(x, y, Math.min(right, x + dash * 2), y, avgPaint);
            }
            String avgLabel = L10n.s(R.string.chart_average);
            textPaint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(avgLabel, right, y - dp(3), textPaint);
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        for (int i = 0; i < points.size(); i++) {
            BucketPoint point = points.get(i);
            float cx = left + slot * i + slot / 2f;
            float value = Math.abs(point.value);
            float barHeight = (bottom - top) * (value / (float) max);
            if (value > 0 && barHeight < dp(3)) {
                barHeight = dp(3);
            }
            boolean isSelected = i == selected;
            barRect.set(cx - barWidth / 2f, bottom - barHeight,
                    cx + barWidth / 2f, bottom);
            barPaint.setColor(ContextCompat.getColor(getContext(),
                    isSelected ? R.color.accent : R.color.brand));
            barPaint.setAlpha(isSelected ? 255 : 170);
            float radius = Math.min(dp(4), barWidth / 2f);
            canvas.drawRoundRect(barRect, radius, radius, barPaint);

            if (isSelected && value > 0) {
                String text = hideAmounts ? "****" : Money.plain(point.value);
                float textY = Math.max(top, barRect.top - dp(5));
                canvas.drawText(text, cx, textY, valuePaint);
            }
        }

        drawAxisLabels(canvas);
    }

    private void drawAxisLabels(Canvas canvas) {
        int count = points.size();
        float tickY = bottom + dp(13);

        // 按文字宽度决定抽稀步长，保证相邻刻度不重叠
        float widest = 0;
        for (BucketPoint point : points) {
            widest = Math.max(widest, textPaint.measureText(shortLabel(point.label)));
        }
        int step = Math.max(1, (int) Math.ceil((widest + dp(6)) / Math.max(1f, slot)));

        for (int i = 0; i < count; i += step) {
            if (count > 1 && i == count - 1) {
                continue;
            }
            drawTick(canvas, i, tickY);
        }
        if (count > 1 && (count - 1) % step != 0) {
            drawTick(canvas, count - 1, tickY);
        }
    }

    private void drawTick(Canvas canvas, int index, float tickY) {
        String label = shortLabel(points.get(index).label);
        float cx = left + slot * index + slot / 2f;
        float half = textPaint.measureText(label) / 2f;
        cx = Math.max(left + half, Math.min(right - half, cx));
        canvas.drawText(label, cx, tickY, textPaint);
    }

    /** 2026-12-06 → 06；2026-12 → 12月/Mar 之类，交给本地化后缀。 */
    private String shortLabel(String label) {
        if (label == null) {
            return "";
        }
        String value = label.trim();
        int dash = value.lastIndexOf('-');
        if (dash < 0) {
            return value;
        }
        String tail = value.substring(dash + 1);
        boolean monthly = value.indexOf('-') == dash;
        return monthly ? tail + L10n.s(R.string.scope_month) : tail;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            return true;
        }
        if (event.getAction() == MotionEvent.ACTION_UP) {
            if (points.isEmpty() || slot <= 0) {
                return true;
            }
            float x = event.getX();
            int index = (int) ((x - left) / slot);
            if (index >= 0 && index < points.size()) {
                selected = selected == index ? -1 : index;
                invalidate();
                if (listener != null) {
                    listener.onPointSelected(selected < 0 ? null : points.get(selected));
                }
                performClick();
            }
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        int height = (int) dp(190);
        if (heightMode == MeasureSpec.EXACTLY) {
            height = MeasureSpec.getSize(heightMeasureSpec);
        }
        setMeasuredDimension(width, height);
    }
}
