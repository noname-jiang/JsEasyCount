/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.jseasycount.R;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.L10n;

import java.util.ArrayList;
import java.util.List;

/**
 * 底部浮起的胶囊导航：每一项是「图标 + 文字」的竖排组合，
 * 选中时整块的圆角底色同时包住图标与文字（而不是只圈图标）。
 */
public class PillNavBar extends LinearLayout {

    public interface OnItemSelectedListener {
        void onSelected(int itemId);
    }

    private static final class Item {
        final int id;
        final int iconRes;
        final int titleRes;

        Item(int id, @DrawableRes int iconRes, @StringRes int titleRes) {
            this.id = id;
            this.iconRes = iconRes;
            this.titleRes = titleRes;
        }
    }

    private final List<Item> items = new ArrayList<>();

    private final List<LinearLayout> cells = new ArrayList<>();

    private int selectedId = View.NO_ID;

    @Nullable
    private OnItemSelectedListener listener;

    public PillNavBar(Context context) {
        this(context, null);
    }

    public PillNavBar(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        int pad = UiKit.dp(context, 6);
        setPadding(pad, 0, pad, 0);
    }

    /** 依次添加导航项，id 使用 R.id.nav_* 以便与既有跳转代码保持一致。 */
    public void setItems(int[] ids, int[] icons, int[] titles) {
        items.clear();
        cells.clear();
        removeAllViews();
        for (int i = 0; i < ids.length; i++) {
            items.add(new Item(ids[i], icons[i], titles[i]));
        }
        for (Item item : items) {
            cells.add(buildCell(item));
        }
        applySelection();
    }

    private LinearLayout buildCell(Item item) {
        Context context = getContext();
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(UiKit.dp(context, 13), UiKit.dp(context, 5),
                UiKit.dp(context, 13), UiKit.dp(context, 5));
        cell.setTag(item.id);
        // 同时把 nav_* 设成 view id：与 BottomNavigationView 语义对齐，也便于自动化测试定位
        cell.setId(item.id);

        ImageView icon = new ImageView(context);
        icon.setImageResource(item.iconRes);
        cell.addView(icon, new LinearLayout.LayoutParams(
                UiKit.dp(context, 20), UiKit.dp(context, 20)));

        TextView label = new TextView(context);
        label.setText(L10n.s(item.titleRes));
        label.setTextSize(10.5f);
        label.setIncludeFontPadding(false);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        // 图标与文字的间距收紧，选中底色看起来才是一整块
        labelParams.topMargin = UiKit.dp(context, 1);
        cell.addView(label, labelParams);

        cell.setOnClickListener(v -> setSelectedItemId(item.id));

        LayoutParams cellParams = new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        cellParams.gravity = Gravity.CENTER_VERTICAL;
        cellParams.setMarginStart(UiKit.dp(context, 2));
        cellParams.setMarginEnd(UiKit.dp(context, 2));
        addView(cell, cellParams);
        return cell;
    }

    public void setOnItemSelectedListener(@Nullable OnItemSelectedListener listener) {
        this.listener = listener;
    }

    public int getSelectedItemId() {
        return selectedId;
    }

    /**
     * 选中某一项。与 BottomNavigationView 语义一致：重复选中同一项不回调，
     * 需要重新加载页面时由调用方自己处理。
     */
    public void setSelectedItemId(int itemId) {
        boolean exists = false;
        for (Item item : items) {
            if (item.id == itemId) {
                exists = true;
                break;
            }
        }
        if (!exists || itemId == selectedId) {
            return;
        }
        selectedId = itemId;
        applySelection();
        if (listener != null) {
            listener.onSelected(itemId);
        }
    }

    /** 只更新选中样式，不触发回调（进程重建后恢复选中态用）。 */
    public void syncSelection(int itemId) {
        for (Item item : items) {
            if (item.id == itemId) {
                selectedId = itemId;
                applySelection();
                return;
            }
        }
    }

    private void applySelection() {
        Context context = getContext();
        for (int i = 0; i < cells.size(); i++) {
            LinearLayout cell = cells.get(i);
            boolean selected = items.get(i).id == selectedId;
            cell.setBackgroundResource(selected ? R.drawable.bg_nav_item_selected : 0);
            ImageView icon = (ImageView) cell.getChildAt(0);
            TextView label = (TextView) cell.getChildAt(1);
            int color = context.getColor(selected ? R.color.text_primary : R.color.text_hint);
            icon.setColorFilter(color);
            label.setTextColor(color);
            label.setTypeface(null, selected ? android.graphics.Typeface.BOLD
                    : android.graphics.Typeface.NORMAL);
        }
    }
}
