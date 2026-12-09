/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.record;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jseasycount.R;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.databinding.DialogCategoryPickerBinding;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import java.util.ArrayList;
import java.util.List;

/**
 * 分类选择：先只列父分类，点父分类再展开它下面的子分类。
 * 展开后第一行是「直接记在父分类」，子分类缩进排在后面。
 */
public final class CategoryPickerDialog {

    public interface OnPicked {
        void onPicked(Category category);
    }

    private CategoryPickerDialog() {
    }

    public static void show(Activity activity, String kind, Long currentId, OnPicked listener) {
        Picker picker = new Picker(activity, kind, currentId, listener);
        picker.show();
    }

    private static final class Picker {

        private final Activity activity;

        private final String kind;

        private final Long currentId;

        private final OnPicked listener;

        private final DialogCategoryPickerBinding binding;

        private AlertDialog dialog;

        private List<Category> all = new ArrayList<>();

        /** 当前展开的父分类；null 表示全部收起 */
        private Long expandedId;

        Picker(Activity activity, String kind, Long currentId, OnPicked listener) {
            this.activity = activity;
            this.kind = kind;
            this.currentId = currentId;
            this.listener = listener;
            this.binding = DialogCategoryPickerBinding.inflate(LayoutInflater.from(activity));
            if (currentId != null) {
                // 当前选的是子分类时，先把它的父分类展开，用户一眼能看到当前位置
                AppExecutors.get().query().execute(() -> {
                    List<Category> categories = new CategoryRepository().byKind(kind);
                    Long parent = null;
                    for (Category category : categories) {
                        if (category.id == currentId && category.parentId != null) {
                            parent = category.parentId;
                            break;
                        }
                    }
                    Long found = parent;
                    AppExecutors.get().mainHandler().post(() -> {
                        if (expandedId == null && found != null) {
                            expandedId = found;
                            rebuild();
                        }
                    });
                });
            }
        }

        void show() {
            binding.getRoot().setMaxHeightPx((int) (activity.getResources()
                    .getDisplayMetrics().heightPixels * 0.55f));
            dialog = new MaterialAlertDialogBuilder(activity)
                    .setTitle(L10n.s(R.string.quick_record_pick_category))
                    .setView(binding.getRoot())
                    .setNegativeButton(R.string.cancel, null)
                    .create();
            dialog.show();
            AppExecutors.get().query().execute(() -> {
                List<Category> categories = new CategoryRepository().byKind(kind);
                AppExecutors.get().mainHandler().post(() -> {
                    all = categories;
                    rebuild();
                });
            });
        }

        private void rebuild() {
            binding.categoryList.removeAllViews();
            if (all.isEmpty()) {
                binding.categoryList.addView(hint(L10n.s(R.string.no_category)));
                return;
            }
            for (Category parent : all) {
                if (!parent.isParent()) {
                    continue;
                }
                Long parentId = parent.id;
                boolean expanded = expandedId != null && expandedId == parent.id;
                binding.categoryList.addView(row(parent.name, parent.icon,
                        currentId != null && currentId == parent.id,
                        0, expanded ? "▾" : "▸", () -> {
                            expandedId = expanded ? null : parentId;
                            rebuild();
                        }));
                if (!expanded) {
                    continue;
                }
                binding.categoryList.addView(row(
                        L10n.fmt(R.string.category_parent_self, parent.name), null,
                        currentId != null && currentId == parent.id, 1, "", () -> pick(parent)));
                for (Category child : all) {
                    if (child.parentId != null && child.parentId == parent.id) {
                        binding.categoryList.addView(row(child.name, child.icon,
                                currentId != null && currentId == child.id, 1, "",
                                () -> pick(child)));
                    }
                }
            }
        }

        private void pick(Category category) {
            if (dialog != null) {
                dialog.dismiss();
            }
            listener.onPicked(category);
        }

        private View row(String text, String icon, boolean selected, int indentLevel,
                         String arrow, Runnable click) {
            LinearLayout row = UiKit.row(activity);
            row.setBackgroundResource(R.drawable.bg_row_ripple);
            row.setPadding(UiKit.dp(activity, 12 + indentLevel * 20), UiKit.dp(activity, 12),
                    UiKit.dp(activity, 12), UiKit.dp(activity, 12));
            row.setOnClickListener(v -> click.run());

            TextView iconView = new TextView(activity);
            iconView.setText(icon == null || icon.isEmpty() ? "·" : icon);
            iconView.setTextSize(17f);
            iconView.setGravity(android.view.Gravity.CENTER);
            iconView.setTextColor(activity.getColor(selected ? R.color.accent : R.color.text_primary));
            iconView.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(activity, 26),
                    UiKit.dp(activity, 26)));
            row.addView(iconView);

            TextView label = UiKit.body(activity, text,
                    selected ? R.color.accent : R.color.text_primary, 15f);
            label.setTypeface(null, selected ? android.graphics.Typeface.BOLD
                    : android.graphics.Typeface.NORMAL);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            labelParams.weight = 1;
            labelParams.leftMargin = UiKit.dp(activity, 6);
            label.setLayoutParams(labelParams);
            row.addView(label);

            if (selected) {
                TextView tick = UiKit.body(activity, "✓", R.color.accent, 15f);
                tick.setTypeface(null, android.graphics.Typeface.BOLD);
                row.addView(tick);
            } else if (!arrow.isEmpty()) {
                TextView arrowView = UiKit.body(activity, arrow, R.color.text_hint, 14f);
                row.addView(arrowView);
            }
            return row;
        }

        private View hint(String text) {
            TextView view = UiKit.body(activity, text, R.color.text_hint, 13f);
            view.setPadding(UiKit.dp(activity, 12), UiKit.dp(activity, 20),
                    UiKit.dp(activity, 12), UiKit.dp(activity, 20));
            return view;
        }
    }
}
