/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.insights;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.text.TextPaint;
import android.graphics.RectF;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.jseasycount.R;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.L10n;
import com.jseasycount.data.model.CatNode;
import com.jseasycount.domain.Money;

import java.util.ArrayList;
import java.util.List;

/**
 * 分类占比环形图：中心默认显示合计，点某一区改为该分类的名字 + 占比 + 金额。
 *
 * <p>每一段都是一端鼓出半圆、另一端挖掉同样大小的半圆：相邻两段的凸头与凹口
 * 是同一条弧，正好嵌在一起，既不重叠也不留缝，首尾相接的那一接也一样。</p>
 */
public class DonutChartView extends View {

    private static final float STROKE_DP = 14f;

    /** 中心两行文字共用一套字号：两行信息同等重要 */
    private static final float CENTER_TEXT_SP = 16f;

    /**
     * 选中态下其余分区保留的颜色比例（0..1），剩下的部分融进卡片底色。
     * 越小越暗；用「向底色混合」而不是调 paint alpha，是因为透明叠加
     * 会让相邻分区共享的抗锯齿边缘叠出更深的一圈发丝线。
     */
    private static final float DIM_KEEP = 0.31f;

    private static final long SELECT_ANIM_MS = 150L;

    /** 接缝要做圆头，两侧分段的弧长至少要是半条描边的这个倍数，否则放不下半圆 */
    private static final float SEAM_MIN_LEN = 1.1f;

    /** 平头接缝两侧各向外压一点点（设备像素），盖住抗锯齿留下的发丝缝 */
    private static final float FLAT_OVERLAP_PX = 1f;

    private static final class Slice {
        CatNode node;
        float start;
        float sweep;
        /** 头部是否做凸半圆（= 上一条接缝是否为圆头） */
        boolean roundStart;
        /** 尾部是否做凹半圆（= 本条接缝是否为圆头） */
        boolean roundEnd;
    }

    private final List<Slice> slices = new ArrayList<>();

    /** 中心要画的各行文字，按行顺序暂存，避免每帧新建列表 */
    private final List<String> centerLines = new ArrayList<>(3);

    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final TextPaint centerPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    /** 描边宽度与卡片底色都在构造时定下，绘制时不再查资源、不再算 dp */
    private final float strokePx;

    private final int surfaceColor;

    private final GestureDetector gestures;

    private final RectF box = new RectF();

    private final RectF outerRect = new RectF();

    private final RectF innerRect = new RectF();

    private final RectF capRect = new RectF();

    private final Path slicePath = new Path();

    private long total;

    private boolean hideAmounts;

    private String currency = "CNY";

    /** 选中的分区下标，-1 表示未选（中心显示合计） */
    private int selected = -1;

    /** 选中态的展开进度 0..1，切换分区时做一小段过渡 */
    private float selectProgress;

    @Nullable
    private ValueAnimator selectAnimator;

    public DonutChartView(Context context) {
        this(context, null);
    }

    public DonutChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        strokePx = dp(STROKE_DP);
        surfaceColor = ContextCompat.getColor(context, R.color.surface);
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeWidth(strokePx);
        arcPaint.setStrokeCap(Paint.Cap.BUTT);

        centerPaint.setTextAlign(Paint.Align.CENTER);
        centerPaint.setTextSize(sp(CENTER_TEXT_SP));
        centerPaint.setFakeBoldText(true);
        centerPaint.setColor(ContextCompat.getColor(context, R.color.text_primary));

        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                pick(e.getX(), e.getY());
                return true;
            }

            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }
        });
        setClickable(true);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    /** 画布文字跟随系统字号，dp 换算会让设置里的字号对图表失效 */
    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }

    public void setData(List<CatNode> data, long total, String currency, boolean hideAmounts) {
        slices.clear();
        this.total = total;
        this.currency = currency == null ? "CNY" : currency;
        this.hideAmounts = hideAmounts;
        this.selected = -1;
        this.selectProgress = 0f;
        // 换数据时停掉还在跑的选中动画，否则它会接着把 selectProgress 推回 1
        if (selectAnimator != null) {
            selectAnimator.cancel();
            selectAnimator = null;
        }
        if (data != null && total > 0) {
            float start = -90f;
            for (CatNode node : data) {
                Slice slice = new Slice();
                slice.node = node;
                slice.start = start;
                slice.sweep = 360f * (node.total / (float) total);
                if (slice.sweep <= 0f) {
                    continue;
                }
                slices.add(slice);
                start += slice.sweep;
            }
        }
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
        box.set(cx - size / 2f + dp(7), cy - size / 2f + dp(7),
                cx + size / 2f - dp(7), cy + size / 2f - dp(7));

        if (slices.isEmpty()) {
            arcPaint.setColor(ContextCompat.getColor(getContext(), R.color.surface_alt));
            arcPaint.setStrokeCap(Paint.Cap.BUTT);
            arcPaint.setStrokeWidth(strokePx);
            canvas.drawArc(box, 0, 360, false, arcPaint);
            canvas.drawText(L10n.s(R.string.none), cx, cy + dp(7), centerPaint);
            return;
        }

        float radius = box.width() / 2f;
        float halfSw = strokePx / 2f;
        float dimKeep = DIM_KEEP + (1f - DIM_KEEP) * (1f - selectProgress);
        boolean hasSelection = selected >= 0 && selected < slices.size();

        outerRect.set(cx - radius - halfSw, cy - radius - halfSw,
                cx + radius + halfSw, cy + radius + halfSw);
        innerRect.set(cx - radius + halfSw, cy - radius + halfSw,
                cx + radius - halfSw, cy + radius - halfSw);

        if (slices.size() == 1) {
            // 只有一类：整环没有接缝，直接描一圈
            Slice only = slices.get(0);
            int color = UiKit.chartColor(only.node.id);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.BUTT);
            arcPaint.setStrokeWidth(strokePx);
            arcPaint.setColor(color);
            canvas.drawArc(box, 0, 360, false, arcPaint);
            arcPaint.setStyle(Paint.Style.FILL);
            arcPaint.setStrokeWidth(0f);
            drawCenter(canvas, cx, cy, radius, strokePx);
            return;
        }

        prepareSeams(radius, halfSw);

        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < slices.size(); i++) {
                boolean isSelected = hasSelection && i == selected;
                if (isSelected != (pass == 1)) {
                    continue;
                }
                drawSlice(canvas, i, isSelected, cx, cy, radius, dimKeep);
            }
        }

        drawCenter(canvas, cx, cy, radius, strokePx);
    }

    /**
     * 逐条接缝决定是否做圆头咬合。
     *
     * <p>半圆半径固定为半条描边，只有这样才能和内外弧相切；因此它要求两侧分段
     * 都够长。遇到零点几个百分点的小分区时，那一侧的接缝统一改成平头，
     * 两边同时切齐，既不会被大分区的圆头戳穿，也不会留下缺口。</p>
     */
    private void prepareSeams(float radius, float halfSw) {
        int n = slices.size();
        if (n < 2) {
            return;
        }
        float minLen = halfSw * SEAM_MIN_LEN;
        for (int i = 0; i < n; i++) {
            float here = arcLength(slices.get(i).sweep, radius);
            float next = arcLength(slices.get((i + 1) % n).sweep, radius);
            boolean round = Math.min(here, next) >= minLen;
            slices.get(i).roundEnd = round;
            slices.get((i + 1) % n).roundStart = round;
        }
    }

    private float arcLength(float sweepDeg, float radius) {
        return (float) Math.toRadians(sweepDeg) * radius;
    }

    /**
     * 一段的轮廓：外弧 → 尾部凹口 → 内弧 → 头部圆头（接缝为平头时省略对应半圆）。
     *
     * <p>头部的半圆和上一段尾部的半圆是同一个圆、同一条弧，两段刚好拼在一起，
     * 既不重叠也不留缝；圆头和内外弧之间是相切的，接缝是平滑的 S 形。</p>
     */
    private void drawSlice(Canvas canvas, int index, boolean isSelected, float cx, float cy,
                           float radius, float dimKeep) {
        Slice slice = slices.get(index);
        if (slice.sweep <= 0.02f) {
            return;
        }
        int color = UiKit.chartColor(slice.node.id);
        arcPaint.setAlpha(255);
        arcPaint.setColor(selected < 0 || isSelected ? color : dimColor(color, dimKeep));
        arcPaint.setStyle(Paint.Style.FILL);

        // 平头那一侧略微外扩，后画的压住先画的，遮掉抗锯齿的发丝缝
        float pad = (float) Math.toDegrees(FLAT_OVERLAP_PX / radius);
        float halfSw = strokePx / 2f;
        float start = slice.start - (slice.roundStart ? 0f : pad);
        float end = slice.start + slice.sweep + (slice.roundEnd ? 0f : pad);
        float sweep = end - start;

        slicePath.reset();
        slicePath.arcTo(outerRect, start, sweep, true);
        if (slice.roundEnd) {
            capRect(capRect, cx, cy, radius, end, halfSw);
            slicePath.arcTo(capRect, end, -180f, false);
        }
        slicePath.arcTo(innerRect, end, -sweep, false);
        if (slice.roundStart) {
            capRect(capRect, cx, cy, radius, start, halfSw);
            slicePath.arcTo(capRect, start + 180f, 180f, false);
        }
        slicePath.close();
        canvas.drawPath(slicePath, arcPaint);
    }

    /** 按 keep 比例把颜色与卡片底色混合：keep=1 是原色，keep=0 完全没进背景 */
    private int dimColor(int color, float keep) {
        int bg = surfaceColor;
        float k = Math.max(0f, Math.min(1f, keep));
        return Color.rgb(
                Math.round(Color.red(color) * k + Color.red(bg) * (1f - k)),
                Math.round(Color.green(color) * k + Color.green(bg) * (1f - k)),
                Math.round(Color.blue(color) * k + Color.blue(bg) * (1f - k)));
    }

    /** 以环中线上某角度为圆心、半径 halfSw 的小圆，头部的凸半圆和尾部的凹半圆都用它 */
    private void capRect(RectF rect, float cx, float cy, float radius, float deg, float halfSw) {
        double angle = Math.toRadians(deg);
        float x = cx + (float) Math.cos(angle) * radius;
        float y = cy + (float) Math.sin(angle) * radius;
        rect.set(x - halfSw, y - halfSw, x + halfSw, y + halfSw);
    }

    private void drawCenter(Canvas canvas, float cx, float cy, float radius, float stroke) {
        float innerWidth = (radius - stroke / 2f - dp(5)) * 2f;
        centerLines.clear();

        if (selected >= 0 && selected < slices.size()) {
            // 点中分区：分类名 / 金额 / 占比，各占一行
            Slice slice = slices.get(selected);
            centerLines.add(slice.node.name);
            centerLines.add(Money.mask(Money.format(slice.node.total, currency), hideAmounts));
            centerLines.add(L10n.percent(slice.node.total, total));
        } else {
            // 未选中：第一行「合计」，第二行金额
            centerLines.add(L10n.s(R.string.chart_donut_total));
            centerLines.add(hideAmounts ? "****" : Money.format(total, currency));
        }

        // 按整块文字的高度做垂直居中，行数变化时也不会偏
        Paint.FontMetrics metrics = centerPaint.getFontMetrics();
        float lineHeight = metrics.descent - metrics.ascent;
        float lineGap = lineHeight;
        float blockHeight = lineHeight + (centerLines.size() - 1) * lineGap;
        float top = cy - blockHeight / 2f;

        for (int i = 0; i < centerLines.size(); i++) {
            CharSequence text = TextUtils.ellipsize(centerLines.get(i), centerPaint, innerWidth,
                    TextUtils.TruncateAt.END);
            float baseline = top - metrics.ascent + i * lineGap;
            canvas.drawText(text.toString(), cx, baseline, centerPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // 抬手时补一次 performClick，读屏等无障碍服务才拿得到点击事件
        if (event.getAction() == MotionEvent.ACTION_UP) {
            performClick();
        }
        // 交给手势识别；ScrollView 在手指下拉时会照常接管滚动
        if (gestures.onTouchEvent(event)) {
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void pick(float x, float y) {
        if (slices.isEmpty()) {
            return;
        }
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float dx = x - cx;
        float dy = y - cy;
        float distance = (float) Math.sqrt(dx * dx + dy * dy);
        float radius = box.width() / 2f;
        float half = dp(STROKE_DP) / 2f;
        // 命中环体才算数：点中心回到合计，点到环外的空白也回到合计
        if (distance < radius - half - dp(4) || distance > radius + half + dp(4)) {
            select(-1);
            return;
        }
        float angle = (float) Math.toDegrees(Math.atan2(dy, dx)) + 90f;
        if (angle < 0f) {
            angle += 360f;
        }
        int hit = -1;
        for (int i = 0; i < slices.size(); i++) {
            Slice slice = slices.get(i);
            float from = normalize(slice.start + 90f);
            if (normalize(angle - from) <= slice.sweep) {
                hit = i;
                break;
            }
        }
        select(hit == selected ? -1 : hit);
    }

    private void select(int index) {
        if (index == selected) {
            return;
        }
        // 从一个分区直接点到另一个分区时，压暗状态不该闪回全亮
        boolean switching = selected >= 0 && index >= 0;
        selected = index;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (selectAnimator != null) {
            selectAnimator.cancel();
        }
        float from = switching ? 1f : selectProgress;
        ValueAnimator animator = ValueAnimator.ofFloat(from, index < 0 ? 0f : 1f);
        animator.setDuration(SELECT_ANIM_MS);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            selectProgress = (float) animation.getAnimatedValue();
            invalidate();
        });
        selectAnimator = animator;
        animator.start();
    }

    private float normalize(float deg) {
        float value = deg % 360f;
        return value < 0f ? value + 360f : value;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (selectAnimator != null) {
            selectAnimator.cancel();
            selectAnimator = null;
        }
        super.onDetachedFromWindow();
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
