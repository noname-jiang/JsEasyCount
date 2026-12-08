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
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.jseasycount.R;
import com.jseasycount.util.L10n;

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

    /** 图表配色：按分类 id 取稳定色相，避免相邻色过近 */
    public static int chartColor(long seed) {
        int index = (int) Math.abs(seed % 12);
        float hue = (index * 31f + 8f) % 360f;
        return android.graphics.Color.HSVToColor(new float[]{hue, 0.52f, 0.82f});
    }
}
