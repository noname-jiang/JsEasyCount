/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.detail;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.jseasycount.R;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.model.TxRow;
import com.jseasycount.data.repo.AccountRepository;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.TransactionRepository;
import com.jseasycount.databinding.ActivityDetailBinding;
import com.jseasycount.domain.Money;
import com.jseasycount.domain.Currencies;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.record.TagPickerDialog;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 流水详情：字段逐行展示，点击任意一行即可就地修改，改完立即落库并刷新。
 */
public class TransactionDetailActivity extends BaseActivity {

    private ActivityDetailBinding binding;

    private final TransactionRepository txRepo = new TransactionRepository();

    private final AccountRepository accountRepo = new AccountRepository();

    private final CategoryRepository categoryRepo = new CategoryRepository();

    private long txId;

    private TxRow row;

    private String currency = "CNY";

    private String ledgerCurrency = "CNY";

    private List<Long> tagIds = new ArrayList<>();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        txId = getIntent().getLongExtra("id", 0L);

        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnDelete.setOnClickListener(v -> confirmDelete());
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        AppExecutors.get().query().execute(() -> {
            TxRow loaded = txRepo.byId(txId);
            List<Long> ids = loaded == null ? new ArrayList<>() : txRepo.tagIdsOf(txId);
            String curr = "CNY";
            String ledgerCurr = "CNY";
            if (loaded != null) {
                curr = loaded.tx.currency == null || loaded.tx.currency.isEmpty()
                        ? "CNY" : loaded.tx.currency;
                Ledger ledger = new LedgerRepository().byId(loaded.tx.ledgerId);
                if (ledger != null) {
                    ledgerCurr = ledger.currency;
                }
            }
            String finalCurr = curr;
            String finalLedgerCurr = ledgerCurr;
            AppExecutors.get().mainHandler().post(() -> {
                row = loaded;
                tagIds = ids == null ? new ArrayList<>() : new ArrayList<>(ids);
                currency = finalCurr;
                ledgerCurrency = finalLedgerCurr;
                render();
            });
        });
    }

    private void render() {
        if (binding == null) {
            return;
        }
        if (row == null) {
            finish();
            return;
        }
        boolean hide = Boolean.TRUE.equals(UiState.hideAmounts.getValue());
        binding.amount.setText(Money.mask(Money.signed(row.tx.amount, currency, row.tx.type), hide));
        binding.amount.setTextColor(UiKit.amountColor(this, row.tx.type));

        LinearLayout rows = binding.rows;
        rows.removeAllViews();

        boolean transfer = "transfer".equals(row.tx.type);
        String typeLabel = "expense".equals(row.tx.type) ? L10n.s(R.string.type_expense)
                : "income".equals(row.tx.type) ? L10n.s(R.string.type_income) : L10n.s(R.string.type_transfer);
        addRow(rows, L10n.s(R.string.field_type), typeLabel, false, null);
        addRow(rows, L10n.s(R.string.field_currency), Currencies.label(currency), false, null);
        if (!currency.equals(ledgerCurrency)) {
            addRow(rows, L10n.s(R.string.field_converted),
                    Money.format(row.tx.baseAmount, ledgerCurrency), false, null);
        }

        if (!transfer) {
            String category = row.categoryName == null ? L10n.s(R.string.uncategorized)
                    : (row.categoryIcon == null ? "" : row.categoryIcon + " ") + row.categoryName;
            addRow(rows, L10n.s(R.string.field_category), category, true, this::pickCategory);
        }

        addRow(rows, transfer ? L10n.s(R.string.transfer_from) : L10n.s(R.string.field_account),
                blankAsDash(row.accountName), true, () -> pickAccount(true));
        if (transfer) {
            addRow(rows, L10n.s(R.string.transfer_to), blankAsDash(row.toAccountName), true,
                    () -> pickAccount(false));
        }

        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        addRow(rows, L10n.s(R.string.field_date),
                dateFormat.format(new Date(row.tx.happenedAt)), true, this::pickDate);
        SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        addRow(rows, L10n.s(R.string.field_time),
                timeFormat.format(new Date(row.tx.happenedAt)), true, this::pickTime);

        String tagText = row.tagNames == null || row.tagNames.trim().isEmpty()
                ? L10n.s(R.string.add_tags) : "#" + row.tagNames.trim().replace(" ", " #");
        addRow(rows, L10n.s(R.string.tags), tagText, true, this::pickTags);

        boolean hasNote = row.tx.note != null && !row.tx.note.trim().isEmpty();
        addRow(rows, L10n.s(R.string.field_note),
                hasNote ? row.tx.note : L10n.s(R.string.add_note), true, this::editNote);

        addRow(rows, L10n.s(R.string.field_counted),
                row.tx.excludeFromStats ? L10n.s(R.string.no) : L10n.s(R.string.yes),
                true, this::toggleCounted);

        // 最后一行不需要分割线
        if (rows.getChildCount() > 0) {
            View last = rows.getChildAt(rows.getChildCount() - 1);
            if (last instanceof LinearLayout && ((LinearLayout) last).getChildCount() > 2) {
                ((LinearLayout) last).getChildAt(2).setVisibility(View.GONE);
            }
        }
    }

    private String blankAsDash(String value) {
        return value == null || value.trim().isEmpty() ? "-" : value;
    }

    /**
     * 一行「标签 + 值」，editable 为真时点击整行触发 onClick，并在右侧显示一个淡淡的箭头。
     * wrapper 的子项顺序固定为 row / divider，箭头挂在 row 内部。
     */
    private void addRow(LinearLayout parent, String label, String value, boolean editable, Runnable onClick) {
        LinearLayout rowView = UiKit.row(this);
        rowView.setPadding(0, UiKit.dp(this, 14), 0, UiKit.dp(this, 14));
        rowView.setGravity(Gravity.CENTER_VERTICAL);

        TextView labelView = UiKit.body(this, label, R.color.text_secondary, 13f);
        labelView.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(this, 76),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        rowView.addView(labelView);

        TextView valueView = UiKit.body(this, value, R.color.text_primary, 14f);
        valueView.setGravity(Gravity.END);
        valueView.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        rowView.addView(valueView);

        if (editable) {
            ImageView chevron = new ImageView(this);
            chevron.setImageResource(R.drawable.ic_chevron_right);
            chevron.setColorFilter(getColor(R.color.text_hint));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(UiKit.dp(this, 16),
                    UiKit.dp(this, 16));
            lp.setMarginStart(UiKit.dp(this, 6));
            rowView.addView(chevron, lp);
            rowView.setOnClickListener(v -> {
                if (onClick != null) {
                    onClick.run();
                }
            });
            rowView.setBackgroundResource(R.drawable.bg_row_ripple);
        }

        View divider = new View(this);
        divider.setBackgroundColor(getColor(R.color.divider));

        LinearLayout wrapper = UiKit.column(this);
        wrapper.addView(rowView);
        wrapper.addView(divider, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        parent.addView(wrapper);
    }

    private void pickCategory() {
        final String kind = "income".equals(row.tx.type) ? "income" : "expense";
        AppExecutors.get().query().execute(() -> {
            List<Category> flat = new ArrayList<>();
            for (Category parent : categoryRepo.parents(kind)) {
                flat.add(parent);
                flat.addAll(categoryRepo.children(parent.id));
            }
            AppExecutors.get().mainHandler().post(() -> {
                if (isFinishing() || flat.isEmpty()) {
                    return;
                }
                String[] names = new String[flat.size()];
                for (int i = 0; i < flat.size(); i++) {
                    Category category = flat.get(i);
                    String prefix = category.parentId == null ? "" : "      ";
                    names[i] = prefix + (category.icon == null ? "" : category.icon + " ") + category.name;
                }
                new MaterialAlertDialogBuilder(this)
                        .setTitle(L10n.s(R.string.field_category))
                        .setItems(names, (dialog, which) -> {
                            row.tx.categoryId = flat.get(which).id;
                            save();
                        })
                        .show();
            });
        });
    }

    private void pickAccount(boolean primary) {
        AppExecutors.get().query().execute(() -> {
            List<Account> accounts = accountRepo.visible();
            AppExecutors.get().mainHandler().post(() -> {
                if (isFinishing() || accounts.isEmpty()) {
                    return;
                }
                String[] names = new String[accounts.size()];
                for (int i = 0; i < accounts.size(); i++) {
                    names[i] = accounts.get(i).name;
                }
                new MaterialAlertDialogBuilder(this)
                        .setTitle(primary ? L10n.s(R.string.field_account)
                                : L10n.s(R.string.field_to_account))
                        .setItems(names, (dialog, which) -> {
                            if (primary) {
                                row.tx.accountId = accounts.get(which).id;
                            } else {
                                row.tx.toAccountId = accounts.get(which).id;
                            }
                            save();
                        })
                        .show();
            });
        });
    }

    private void pickDate() {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(row.tx.happenedAt);
        new DatePickerDialog(this, (view, y, m, d) -> {
            Calendar picked = Calendar.getInstance();
            picked.setTimeInMillis(row.tx.happenedAt);
            picked.set(y, m, d);
            row.tx.happenedAt = picked.getTimeInMillis();
            save();
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void pickTime() {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(row.tx.happenedAt);
        new TimePickerDialog(this, (view, hour, minute) -> {
            Calendar picked = Calendar.getInstance();
            picked.setTimeInMillis(row.tx.happenedAt);
            picked.set(Calendar.HOUR_OF_DAY, hour);
            picked.set(Calendar.MINUTE, minute);
            row.tx.happenedAt = picked.getTimeInMillis();
            save();
        }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), true).show();
    }

    private void pickTags() {
        TagPickerDialog.show(this, new ArrayList<>(tagIds), (ids, names) -> {
            tagIds = ids == null ? new ArrayList<>() : new ArrayList<>(ids);
            save();
        });
    }

    private void editNote() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(1);
        input.setMaxLines(3);
        input.setHint(R.string.note_hint);
        if (row.tx.note != null) {
            input.setText(row.tx.note);
            input.setSelection(input.getText().length());
        }
        int pad = UiKit.dp(this, 20);
        input.setPadding(pad, pad / 2, pad, pad / 2);

        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(R.string.field_note))
                .setView(input)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String text = input.getText().toString().trim();
                    row.tx.note = text.isEmpty() ? null : text;
                    save();
                })
                .show();
    }

    private void toggleCounted() {
        String[] options = {L10n.s(R.string.yes), L10n.s(R.string.no)};
        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(R.string.field_counted))
                .setItems(options, (dialog, which) -> {
                    row.tx.excludeFromStats = which == 1;
                    save();
                })
                .show();
    }

    /** 落库后重新读取，保证列表与会话里的数据一致。 */
    private void save() {
        TxRow snapshot = row;
        List<Long> ids = new ArrayList<>(tagIds);
        AppExecutors.get().disk().execute(() -> {
            txRepo.save(snapshot.tx, ids);
            AppExecutors.get().mainHandler().post(() -> {
                UiState.bumpData();
                load();
            });
        });
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(R.string.delete_tx_title))
                .setMessage(L10n.s(R.string.delete_irrecoverable))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    AppExecutors.get().disk().execute(() -> {
                        txRepo.delete(txId);
                        AppExecutors.get().mainHandler().post(() -> {
                            UiState.bumpData();
                            finish();
                        });
                    });
                })
                .show();
    }
}

