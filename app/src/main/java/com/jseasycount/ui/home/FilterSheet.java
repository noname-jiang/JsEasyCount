/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.home;

import android.app.Dialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import androidx.appcompat.app.AppCompatDialog;
import androidx.fragment.app.DialogFragment;
import com.jseasycount.R;
import com.jseasycount.util.L10n;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.repo.AccountRepository;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.data.repo.TagRepository;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.AppExecutors;

import java.util.ArrayList;
import java.util.List;

/** 筛选面板：类型 / 账户 / 分类 / 标签，单选，再次点击取消。 */
public class FilterSheet extends DialogFragment {

    public interface Listener {
        void onApply(String type, Long accountId, Long categoryId, Long tagId);
    }

    private interface ValueSink {
        void accept(Long value);
    }

    private long ledgerId;

    private String type;

    private Long accountId;

    private Long categoryId;

    private Long tagId;

    private Listener listener;

    private LinearLayout accountRow;

    private LinearLayout categoryRow;

    private LinearLayout tagRow;

    private final List<TextView> typeChips = new ArrayList<>();

    private final String[] typeValues = {null, "expense", "income", "transfer"};

    public static FilterSheet newInstance(long ledgerId, String type, Long accountId,
                                          Long categoryId, Long tagId) {
        FilterSheet sheet = new FilterSheet();
        Bundle args = new Bundle();
        args.putLong("ledgerId", ledgerId);
        if (type != null) {
            args.putString("type", type);
        }
        if (accountId != null) {
            args.putLong("accountId", accountId);
        }
        if (categoryId != null) {
            args.putLong("categoryId", categoryId);
        }
        if (tagId != null) {
            args.putLong("tagId", tagId);
        }
        sheet.setArguments(args);
        return sheet;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle args = getArguments();
        if (args == null) {
            return;
        }
        ledgerId = args.getLong("ledgerId", 1L);
        type = args.getString("type");
        if (args.containsKey("accountId")) {
            accountId = args.getLong("accountId");
        }
        if (args.containsKey("categoryId")) {
            categoryId = args.getLong("categoryId");
        }
        if (args.containsKey("tagId")) {
            tagId = args.getLong("tagId");
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        AppCompatDialog dialog = new AppCompatDialog(requireContext(), R.style.Theme_Js_Sheet);
        dialog.setContentView(buildContent());
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog == null || dialog.getWindow() == null) {
            return;
        }
        dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dialog.getWindow().setGravity(Gravity.BOTTOM);
    }

    private View buildContent() {
        LinearLayout root = UiKit.column(requireContext());
        root.setPadding(UiKit.dp(requireContext(), 18), UiKit.dp(requireContext(), 12),
                UiKit.dp(requireContext(), 18), UiKit.dp(requireContext(), 24));
        root.setBackgroundResource(R.drawable.bg_sheet);

        TextView title = UiKit.body(requireContext(), L10n.s(R.string.filter_title), R.color.text_primary, 16f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title);

        root.addView(UiKit.sectionTitle(requireContext(), L10n.s(R.string.field_type)));
        LinearLayout typeRow = UiKit.row(requireContext());
        String[] typeLabels = {L10n.s(R.string.all), L10n.s(R.string.type_expense), L10n.s(R.string.type_income), L10n.s(R.string.type_transfer)};
        for (int i = 0; i < typeLabels.length; i++) {
            final int index = i;
            TextView chip = UiKit.chip(requireContext(), typeLabels[i]);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.rightMargin = UiKit.dp(requireContext(), 8);
            chip.setLayoutParams(params);
            chip.setSelected(equalsType(typeValues[i]));
            UiKit.setChipSelected(chip, chip.isSelected());
            chip.setOnClickListener(v -> {
                type = typeValues[index];
                for (int k = 0; k < typeChips.size(); k++) {
                    TextView other = typeChips.get(k);
                    other.setSelected(equalsType(typeValues[k]));
                    UiKit.setChipSelected(other, other.isSelected());
                }
            });
            typeChips.add(chip);
            typeRow.addView(chip);
        }
        root.addView(typeRow);

        root.addView(UiKit.sectionTitle(requireContext(), L10n.s(R.string.field_account)));
        accountRow = addScrollRow(root);
        root.addView(UiKit.sectionTitle(requireContext(), L10n.s(R.string.field_category)));
        categoryRow = addScrollRow(root);
        root.addView(UiKit.sectionTitle(requireContext(), L10n.s(R.string.tags)));
        tagRow = addScrollRow(root);

        LinearLayout buttons = UiKit.row(requireContext());
        buttons.setPadding(0, UiKit.dp(requireContext(), 20), 0, 0);
        TextView reset = UiKit.chip(requireContext(), L10n.s(R.string.filter_reset));
        TextView apply = UiKit.chip(requireContext(), L10n.s(R.string.filter_apply));
        UiKit.setChipSelected(apply, true);
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        resetParams.rightMargin = UiKit.dp(requireContext(), 10);
        reset.setLayoutParams(resetParams);
        apply.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        reset.setOnClickListener(v -> {
            type = null;
            accountId = null;
            categoryId = null;
            tagId = null;
            if (listener != null) {
                listener.onApply(null, null, null, null);
            }
            dismiss();
        });
        apply.setOnClickListener(v -> {
            if (listener != null) {
                listener.onApply(type, accountId, categoryId, tagId);
            }
            dismiss();
        });
        buttons.addView(reset);
        buttons.addView(apply);
        root.addView(buttons);

        ScrollView scroll = new ScrollView(requireContext());
        scroll.addView(root);
        loadOptions();
        return scroll;
    }

    private LinearLayout addScrollRow(LinearLayout parent) {
        HorizontalScrollView scroll = new HorizontalScrollView(requireContext());
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = UiKit.row(requireContext());
        scroll.addView(row);
        parent.addView(scroll);
        return row;
    }

    private void loadOptions() {
        AppExecutors.get().query().execute(() -> {
            List<Account> accounts = new AccountRepository().visible();
            CategoryRepository categoryRepo = new CategoryRepository();
            List<Category> parents = new ArrayList<>(categoryRepo.parents("expense"));
            parents.addAll(categoryRepo.parents("income"));
            List<Tag> tags = new TagRepository().all();
            new Handler(Looper.getMainLooper()).post(() -> {
                if (accountRow == null) {
                    return;
                }
                for (Account account : accounts) {
                    addChip(accountRow, account.id, account.name,
                            accountId != null && accountId == account.id, value -> accountId = value);
                }
                for (Category category : parents) {
                    addChip(categoryRow, category.id, category.name,
                            categoryId != null && categoryId == category.id, value -> categoryId = value);
                }
                for (Tag tag : tags) {
                    addChip(tagRow, tag.id, tag.name,
                            tagId != null && tagId == tag.id, value -> tagId = value);
                }
            });
        });
    }

    private void addChip(LinearLayout parent, long id, String label, boolean selected, ValueSink sink) {
        TextView chip = UiKit.chip(requireContext(), label);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.rightMargin = UiKit.dp(requireContext(), 8);
        chip.setLayoutParams(params);
        chip.setSelected(selected);
        UiKit.setChipSelected(chip, selected);
        chip.setOnClickListener(v -> {
            boolean wasSelected = chip.isSelected();
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child instanceof TextView) {
                    child.setSelected(false);
                    UiKit.setChipSelected((TextView) child, false);
                }
            }
            if (wasSelected) {
                sink.accept(null);
            } else {
                chip.setSelected(true);
                UiKit.setChipSelected(chip, true);
                sink.accept(id);
            }
        });
        parent.addView(chip);
    }

    private boolean equalsType(String value) {
        return value == null ? type == null : value.equals(type);
    }
}
