/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jseasycount.R;
import com.jseasycount.databinding.DialogYearMonthBinding;
import com.jseasycount.util.L10n;

import java.util.Calendar;

/** 轻量 UI 工具：dp、圆形/圆角背景、分类色、动态 chip。 */
public final class UiKit {

    private UiKit() {
    }

    public static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    /** 统一的轻提示：内部用 ApplicationContext，页面正在关闭时也不会漏弹。 */
    public static void toast(Context context, @StringRes int resId) {
        toast(context, L10n.s(resId));
    }

    public static void toast(Context context, CharSequence text) {
        show(context, text, Toast.LENGTH_SHORT);
    }

    public static void toastLong(Context context, CharSequence text) {
        show(context, text, Toast.LENGTH_LONG);
    }

    public static void toastLong(Context context, @StringRes int resId) {
        toastLong(context, L10n.s(resId));
    }

    private static void show(Context context, CharSequence text, int duration) {
        Toast.makeText(context.getApplicationContext(), text, duration).show();
    }

    public static GradientDrawable rounded(int color, float radiusDp, Context context) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radiusDp));
        return drawable;
    }

    public static GradientDrawable oval(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    /** 由 id 推导稳定的柔和底色，深浅主题都可读（低透明度叠加） */
    public static int softColor(long seed) {
        float hue = Math.abs(seed * 47L % 360L);
        int hueColor = Color.HSVToColor(new float[]{hue, 0.55f, 0.88f});
        return (hueColor & 0x00FFFFFF) | 0x2E000000;
    }

    public static int amountColor(Context context, String type) {
        if ("income".equals(type)) {
            return ContextCompat.getColor(context, R.color.income);
        }
        if ("expense".equals(type)) {
            return ContextCompat.getColor(context, R.color.expense);
        }
        return ContextCompat.getColor(context, R.color.text_secondary);
    }

    public static TextView chip(Context context, String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(13f);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8));
        setChipSelected(view, false);
        return view;
    }

    public static void setChipSelected(TextView view, boolean selected) {
        Context context = view.getContext();
        view.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
        view.setTextColor(ContextCompat.getColor(context,
                selected ? R.color.text_primary : R.color.text_secondary));
        view.setTypeface(null, selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    public static TextView sectionTitle(Context context, String text) {
        return sectionTitle(context, text, 4);
    }

    /** 指定左缩进（dp）：页面里的分区标题要和下方卡片的左边缘对齐时用 */
    public static TextView sectionTitle(Context context, String text, int startDp) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(12f);
        view.setTextColor(ContextCompat.getColor(context, R.color.text_hint));
        view.setPadding(dp(context, startDp), dp(context, 18),
                dp(context, Math.max(startDp, 4)), dp(context, 8));
        return view;
    }

    public static TextView body(Context context, String text, int colorRes, float sizeSp) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(sizeSp);
        view.setTextColor(ContextCompat.getColor(context, colorRes));
        return view;
    }

    public static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return layout;
    }

    public static LinearLayout row(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        layout.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return layout;
    }

    public static ViewGroup.MarginLayoutParams margins(int width, int height, int left, int top, int right, int bottom) {
        ViewGroup.MarginLayoutParams params = new ViewGroup.MarginLayoutParams(width, height);
        params.setMargins(left, top, right, bottom);
        return params;
    }

    /** 设置页 / 数据页共用的卡片容器：白底 20dp 圆角、竖向排列。 */
    public static LinearLayout card(Context context) {
        LinearLayout card = column(context);
        card.setBackgroundResource(R.drawable.bg_card);
        return card;
    }

    /** 带左右外边距的卡片，子行直接追加进来。 */
    public static LinearLayout card(Context context, int horizontalMarginDp, View... rows) {
        LinearLayout card = card(context);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int margin = dp(context, horizontalMarginDp);
        params.leftMargin = margin;
        params.rightMargin = margin;
        card.setLayoutParams(params);
        for (View row : rows) {
            card.addView(row);
        }
        return card;
    }

    /** 内边距卡片：内容自绘（图表、说明文字）时用，避免每处再写一遍 padding。 */
    public static LinearLayout cardPadded(Context context, int horizontalPaddingDp,
                                         int verticalPaddingDp, int bottomMarginDp) {
        LinearLayout card = card(context);
        card.setPadding(dp(context, horizontalPaddingDp), dp(context, verticalPaddingDp),
                dp(context, horizontalPaddingDp), dp(context, verticalPaddingDp));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(context, bottomMarginDp);
        card.setLayoutParams(params);
        return card;
    }

    /** 卡片内的一行菜单：左侧标题+副标题，右侧统一箭头，点击有水波纹。 */
    public static View menuRow(Context context, ViewGroup parent, String title, String subtitle,
                               int titleColorRes, View.OnClickListener click) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_menu_row, parent, false);
        TextView titleView = view.findViewById(R.id.title);
        titleView.setText(title);
        if (titleColorRes != 0) {
            titleView.setTextColor(ContextCompat.getColor(context, titleColorRes));
        }
        TextView sub = view.findViewById(R.id.subtitle);
        if (subtitle == null || subtitle.isEmpty()) {
            sub.setVisibility(View.GONE);
        } else {
            sub.setVisibility(View.VISIBLE);
            sub.setText(subtitle);
        }
        view.setOnClickListener(click);
        return view;
    }

    public static View menuRow(Context context, ViewGroup parent, String title, String subtitle,
                               View.OnClickListener click) {
        return menuRow(context, parent, title, subtitle, 0, click);
    }

    /** 卡片内的 1dp 分隔线，与 XML 里的分隔线同宽同色。 */
    public static View divider(Context context) {
        View view = new View(context);
        view.setBackgroundColor(ContextCompat.getColor(context, R.color.divider));
        view.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1)));
        return view;
    }

    /** 图表配色：按分类 id 取稳定色相，避免相邻色过近 */
    public static int chartColor(long seed) {
        int index = (int) Math.abs(seed % 12);
        float hue = (index * 31f + 8f) % 360f;
        return android.graphics.Color.HSVToColor(new float[]{hue, 0.52f, 0.82f});
    }

    /** 年月选择的回调：yearOnly 时 month 恒为原值 */
    public interface PeriodListener {
        void onPicked(int year, int month);
    }

    /**
     * 年月滚轮弹窗。明细页顶部换月与「预算」里的换月、分析页顶部换期共用这一套，
     * 滚轮只显示数字（与时分秒弹窗同一写法，不加单位）。
     *
     * @param yearOnly 只看年份：分析页选「年」口径时把月份滚轮藏掉
     */
    public static void pickYearMonth(Context context, int year, int month, boolean yearOnly,
                                     PeriodListener listener) {
        DialogYearMonthBinding binding = DialogYearMonthBinding.inflate(LayoutInflater.from(context));

        NumberPicker yearPicker = binding.yearPicker;
        yearPicker.setMinValue(1970);
        yearPicker.setMaxValue(Calendar.getInstance().get(Calendar.YEAR) + 10);
        yearPicker.setValue(year);
        yearPicker.setWrapSelectorWheel(false);

        NumberPicker monthPicker = binding.monthPicker;
        monthPicker.setMinValue(1);
        monthPicker.setMaxValue(12);
        monthPicker.setValue(month);
        monthPicker.setWrapSelectorWheel(true);
        if (yearOnly) {
            monthPicker.setVisibility(View.GONE);
        }

        // 数字上不再拼「月」或别的单位：NumberPicker 中间被选中的那一行是控件内部的输入框文本，
        // 不走 setFormatter，拼上去会出现选中项缺字
        yearPicker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        monthPicker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);

        new MaterialAlertDialogBuilder(context)
                .setTitle(yearOnly ? R.string.year_picker_title : R.string.month_picker_title)
                .setView(binding.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm, (dialog, which) ->
                        listener.onPicked(yearPicker.getValue(), monthPicker.getValue()))
                .show();
    }
}
