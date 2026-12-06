/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.category;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.jseasycount.R;
import com.jseasycount.util.L10n;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.databinding.ActivityCategoryManageBinding;
import com.jseasycount.databinding.DialogCategoryEditBinding;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.AppExecutors;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 分类管理：支出/收入两套两级分类的增删改与排序。 */
public class CategoryManageActivity extends BaseActivity implements CategoryAdapter.Listener {

    private ActivityCategoryManageBinding binding;

    private final CategoryRepository repo = new CategoryRepository();

    private final List<Category> all = new ArrayList<>();

    private final Map<Long, Integer> txCounts = new HashMap<>();

    private final Set<Long> expanded = new HashSet<>();

    private CategoryAdapter adapter;

    private String kind = "expense";

    private TextView expenseChip;

    private TextView incomeChip;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCategoryManageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnAdd.setOnClickListener(v -> showEditor(this, null, kind, null, null,
                this::reloadCounts));

        expenseChip = UiKit.chip(this, L10n.s(R.string.expense_categories));
        incomeChip = UiKit.chip(this, L10n.s(R.string.income_categories));
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        chipParams.rightMargin = UiKit.dp(this, 8);
        expenseChip.setLayoutParams(chipParams);
        expenseChip.setOnClickListener(v -> switchKind("expense"));
        incomeChip.setOnClickListener(v -> switchKind("income"));
        binding.kindChips.addView(expenseChip);
        binding.kindChips.addView(incomeChip);
        updateChips();

        binding.hint.setText(L10n.s(R.string.category_hint));

        adapter = new CategoryAdapter(this);
        binding.list.setLayoutManager(new LinearLayoutManager(this));
        binding.list.setAdapter(adapter);

        repo.observeAll().observe(this, list -> {
            all.clear();
            if (list != null) {
                all.addAll(list);
            }
            rebuild();
            reloadCounts();
        });
        UiState.dataVersion.observe(this, version -> reloadCounts());
    }

    private void switchKind(String newKind) {
        if (kind.equals(newKind)) {
            return;
        }
        kind = newKind;
        expanded.clear();
        updateChips();
        rebuild();
    }

    private void updateChips() {
        boolean expense = "expense".equals(kind);
        UiKit.setChipSelected(expenseChip, expense);
        UiKit.setChipSelected(incomeChip, !expense);
    }

    private void reloadCounts() {
        AppExecutors.get().disk().execute(() -> {
            Map<Long, Integer> counts = repo.countsById();
            AppExecutors.get().mainHandler().post(() -> {
                txCounts.clear();
                txCounts.putAll(counts);
                rebuild();
            });
        });
    }

    private List<Category> parents() {
        List<Category> list = new ArrayList<>();
        for (Category category : all) {
            if (category.kind.equals(kind) && category.isParent()) {
                list.add(category);
            }
        }
        return list;
    }

    private Map<Long, List<Category>> childrenMap() {
        Map<Long, List<Category>> map = new LinkedHashMap<>();
        for (Category category : all) {
            if (category.kind.equals(kind) && category.parentId != null) {
                List<Category> list = map.get(category.parentId);
                if (list == null) {
                    list = new ArrayList<>();
                    map.put(category.parentId, list);
                }
                list.add(category);
            }
        }
        return map;
    }

    private void rebuild() {
        if (adapter == null) {
            return;
        }
        Map<Long, List<Category>> children = childrenMap();
        List<CategoryAdapter.Row> rows = new ArrayList<>();
        for (Category parent : parents()) {
            List<Category> kids = children.get(parent.id);
            int childCount = kids == null ? 0 : kids.size();
            int count = countOf(parent.id);
            if (kids != null) {
                for (Category child : kids) {
                    count += countOf(child.id);
                }
            }
            rows.add(CategoryAdapter.Row.parent(parent, childCount, count, expanded.contains(parent.id)));
            if (kids != null && expanded.contains(parent.id)) {
                for (Category child : kids) {
                    rows.add(CategoryAdapter.Row.child(child, countOf(child.id)));
                }
            }
        }
        adapter.submit(rows);
        binding.hint.setVisibility(rows.isEmpty() ? View.VISIBLE : View.VISIBLE);
        if (rows.isEmpty()) {
            binding.hint.setText(L10n.s(R.string.category_hint_empty));
        } else {
            binding.hint.setText(L10n.s(R.string.category_hint));
        }
    }

    private int countOf(long categoryId) {
        Integer value = txCounts.get(categoryId);
        return value == null ? 0 : value;
    }

    private Category findById(long id) {
        for (Category category : all) {
            if (category.id == id) {
                return category;
            }
        }
        return null;
    }

    private String parentNameOf(Category child) {
        if (child.parentId == null) {
            return null;
        }
        Category parent = findById(child.parentId);
        return parent == null ? null : parent.name;
    }

    @Override
    public void onParentClick(Category category) {
        if (expanded.contains(category.id)) {
            expanded.remove(category.id);
        } else {
            expanded.add(category.id);
        }
        rebuild();
    }

    @Override
    public void onChildClick(Category category) {
        edit(category);
    }

    @Override
    public void onAddChild(Category parent) {
        showEditor(this, null, kind, parent.id, parent.name, this::reloadCounts);
    }

    private void edit(Category category) {
        showEditor(this, category, kind, category.parentId,
                parentNameOf(category), this::reloadCounts);
    }

    @Override
    public void onLongClick(Category category) {
        List<String> actions = new ArrayList<>();
        actions.add(L10n.s(R.string.edit_name_icon));
        if (category.isParent()) {
            actions.add(L10n.s(R.string.add_child));
        }
        actions.add(L10n.s(R.string.move_up));
        actions.add(L10n.s(R.string.move_down));
        actions.add(L10n.s(R.string.delete));

        new MaterialAlertDialogBuilder(this)
                .setTitle(category.name)
                .setItems(actions.toArray(new String[0]), (dialog, which) -> {
                    String action = actions.get(which);
                    if (action.startsWith(L10n.s(R.string.edit))) {
                        edit(category);
                    } else if (action.equals(L10n.s(R.string.add_child))) {
                        onAddChild(category);
                    } else if (action.equals(L10n.s(R.string.move_up))) {
                        move(category, -1);
                    } else if (action.equals(L10n.s(R.string.move_down))) {
                        move(category, 1);
                    } else {
                        confirmDelete(category);
                    }
                })
                .show();
    }

    private void move(Category category, int delta) {
        AppExecutors.get().disk().execute(() -> {
            repo.move(category, delta);
            AppExecutors.get().mainHandler().post(UiState::bumpData);
        });
    }

    private void confirmDelete(Category category) {
        AppExecutors.get().disk().execute(() -> {
            int count = repo.countTransactions(category.id);
            int childCount = 0;
            if (category.isParent()) {
                for (Category child : repo.children(category.id)) {
                    childCount++;
                    count += repo.countTransactions(child.id);
                }
            }
            final int total = count;
            final int kids = childCount;
            AppExecutors.get().mainHandler().post(() -> {
                if (total == 0) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle(L10n.s(R.string.delete_category))
                            .setMessage(kids > 0
                                    ? L10n.fmt(R.string.delete_category_children, category.name, kids)
                                    : L10n.fmt(R.string.delete_category_named, category.name))
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.delete, (dialog, which) -> doDelete(category, null))
                            .show();
                    return;
                }
                new MaterialAlertDialogBuilder(this)
                        .setTitle(L10n.fmt(R.string.delete_category_named, category.name))
                        .setMessage(kids > 0
                                ? L10n.fmt(R.string.delete_category_used_children, kids, total)
                                : L10n.fmt(R.string.delete_category_used, category.name, total))
                        .setNegativeButton(R.string.cancel, null)
                        .setNeutralButton(L10n.s(R.string.mark_uncategorized), (dialog, which) -> doDelete(category, null))
                        .setPositiveButton(L10n.s(R.string.migrate_to), (dialog, which) -> pickMigration(category))
                        .show();
            });
        });
    }

    private void pickMigration(Category category) {
        List<Category> candidates = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        Set<Long> excluded = new HashSet<>();
        excluded.add(category.id);
        Map<Long, List<Category>> children = childrenMap();
        List<Category> kids = children.get(category.id);
        if (kids != null) {
            for (Category child : kids) {
                excluded.add(child.id);
            }
        }
        for (Category candidate : all) {
            if (!candidate.kind.equals(kind) || excluded.contains(candidate.id)) {
                continue;
            }
            candidates.add(candidate);
            labels.add(candidate.isParent() ? candidate.name : "    " + candidate.name);
        }
        if (candidates.isEmpty()) {
            Toast.makeText(this, L10n.s(R.string.no_other_category), Toast.LENGTH_SHORT).show();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(R.string.migrate_title))
                .setItems(labels.toArray(new String[0]), (dialog, which) ->
                        doDelete(category, candidates.get(which).id))
                .show();
    }

    private void doDelete(Category category, Long moveToId) {
        AppExecutors.get().disk().execute(() -> {
            repo.delete(category, moveToId);
            AppExecutors.get().mainHandler().post(() -> {
                expanded.remove(category.id);
                UiState.bumpData();
                Toast.makeText(this, L10n.fmt(R.string.category_deleted, category.name),
                        Toast.LENGTH_SHORT).show();
            });
        });
    }

    private static final String[] EDITOR_ICONS = {
            "🍜", "🍚", "🍰", "🍎", "🥤", "☕",
            "🍺", "🍦", "🍳", "🛒", "🧺", "👕",
            "👟", "💄", "💊", "🚌", "🚕", "⛽",
            "🚇", "🏠", "💡", "📱", "🛜", "🎁",
            "🎬", "🎮", "📚", "✈️", "🏨", "🎓",
            "💼", "💰", "🧧", "📈", "🪙", "🐱",
            "🐶", "🌱", "🧾", "🧹", "🛠️", "🎵",
            "🎯", "🏋️", "🎨", "🩺", "🚭", "💳"
    };

    /** 新建/编辑分类：名称 + 内置字符图标 */
    private static void showEditor(Context context, @Nullable Category existing, String kind,
                                   @Nullable Long parentId, @Nullable String parentName,
                                   Runnable onSaved) {
        DialogCategoryEditBinding binding = DialogCategoryEditBinding.inflate(
                LayoutInflater.from(context));
        CategoryRepository categoryRepo = new CategoryRepository();

        if (existing != null) {
            binding.nameInput.setText(existing.name);
            binding.nameInput.setSelection(existing.name.length());
        }
        if (parentName != null) {
            binding.parentHint.setText(L10n.s(R.string.parent_label) + parentName);
            binding.parentHint.setVisibility(View.VISIBLE);
        }

        String[] selected = {existing != null && existing.icon != null && !existing.icon.isEmpty()
                ? existing.icon : EDITOR_ICONS[0]};

        GridLayout grid = binding.iconGrid;
        int size = UiKit.dp(context, 42);
        int margin = UiKit.dp(context, 4);
        for (String icon : EDITOR_ICONS) {
            TextView cell = new TextView(context);
            cell.setText(icon);
            cell.setTextSize(20f);
            cell.setGravity(Gravity.CENTER);
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = size;
            params.height = size;
            params.setMargins(margin, margin, margin, margin);
            cell.setLayoutParams(params);
            cell.setOnClickListener(v -> {
                selected[0] = icon;
                paintEditorSelection(grid, selected[0], context);
            });
            grid.addView(cell);
        }
        paintEditorSelection(grid, selected[0], context);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(existing == null
                        ? L10n.s(parentId == null ? R.string.new_category : R.string.new_subcategory)
                        : L10n.s(R.string.edit_category))
                .setView(binding.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .create();
        dialog.show();
        // 自管点击：校验失败时不关闭对话框
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = binding.nameInput.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(context, L10n.s(R.string.name_required), Toast.LENGTH_SHORT).show();
                return;
            }
            AppExecutors.get().disk().execute(() -> {
                Category same = categoryRepo.findByName(name, kind);
                if (same != null && (existing == null || same.id != existing.id)) {
                    AppExecutors.get().mainHandler().post(() ->
                            Toast.makeText(context, L10n.fmt(R.string.duplicate_name, name),
                                    Toast.LENGTH_SHORT).show());
                    return;
                }
                if (existing == null) {
                    categoryRepo.create(name, kind, selected[0], parentId);
                } else {
                    existing.name = name;
                    existing.icon = selected[0];
                    categoryRepo.update(existing);
                }
                AppExecutors.get().mainHandler().post(() -> {
                    UiState.bumpData();
                    if (onSaved != null) {
                        onSaved.run();
                    }
                    dialog.dismiss();
                });
            });
        });
    }

    private static void paintEditorSelection(GridLayout grid, String selected, Context context) {
        for (int i = 0; i < grid.getChildCount(); i++) {
            TextView cell = (TextView) grid.getChildAt(i);
            if (selected.equals(cell.getText().toString())) {
                GradientDrawable drawable = new GradientDrawable();
                drawable.setShape(GradientDrawable.OVAL);
                drawable.setColor(context.getColor(R.color.brand_container));
                drawable.setStroke(UiKit.dp(context, 2), context.getColor(R.color.accent));
                cell.setBackground(drawable);
            } else {
                cell.setBackground(null);
            }
        }
    }
}