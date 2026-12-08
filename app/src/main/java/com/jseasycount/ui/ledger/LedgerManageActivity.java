/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ledger;

import android.os.Bundle;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.jseasycount.ui.UiKit;
import com.jseasycount.R;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.L10n;
import com.jseasycount.ui.UiKit;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.ui.UiKit;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.ui.UiKit;
import com.jseasycount.databinding.ActivityLedgerManageBinding;
import com.jseasycount.ui.UiKit;
import com.jseasycount.databinding.DialogLedgerEditBinding;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.AppExecutors;

import java.util.ArrayList;
import java.util.List;

/** 账本管理：新建、重命名、改月起始日、删除。 */
public class LedgerManageActivity extends BaseActivity {

    private ActivityLedgerManageBinding binding;

    private final LedgerRepository repo = new LedgerRepository();

    private final List<Ledger> ledgers = new ArrayList<>();

    private Adapter adapter;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityLedgerManageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnAdd.setOnClickListener(v -> edit(null));

        adapter = new Adapter();
        binding.list.setLayoutManager(new LinearLayoutManager(this));
        binding.list.setAdapter(adapter);
        repo.observeAll().observe(this, list -> {
            ledgers.clear();
            if (list != null) {
                ledgers.addAll(list);
            }
            adapter.notifyDataSetChanged();
        });
    }

    private void edit(@Nullable Ledger ledger) {
        DialogLedgerEditBinding form = DialogLedgerEditBinding.inflate(getLayoutInflater());
        form.editName.setText(ledger == null ? "" : ledger.name);
        form.editStartDay.setText(String.valueOf(ledger == null ? 1 : ledger.monthStartDay));
        form.editCurrency.setText(ledger == null ? "CNY" : ledger.currency);

        EditText name = form.editName;
        EditText startDay = form.editStartDay;
        EditText currency = form.editCurrency;

        new MaterialAlertDialogBuilder(this)
                .setTitle(ledger == null ? L10n.s(R.string.new_ledger) : L10n.s(R.string.edit_ledger))
                .setView(form.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String ledgerName = name.getText().toString().trim();
                    if (ledgerName.isEmpty()) {
                        UiKit.toast(this, R.string.ledger_name_required);
                        return;
                    }
                    int day = 1;
                    try {
                        day = Integer.parseInt(startDay.getText().toString().trim());
                    } catch (NumberFormatException ignored) {
                    }
                    String curr = currency.getText().toString().trim();
                    int finalDay = Math.max(1, Math.min(28, day));
                    String finalCurr = curr.isEmpty() ? "CNY" : curr.toUpperCase(java.util.Locale.ROOT);
                    AppExecutors.get().disk().execute(() -> {
                        if (ledger == null) {
                            long id = repo.create(ledgerName, finalCurr, finalDay, "personal");
                            AppExecutors.get().mainHandler().post(() -> UiState.setLedger(this, id));
                        } else {
                            ledger.name = ledgerName;
                            ledger.currency = finalCurr;
                            ledger.monthStartDay = finalDay;
                            repo.update(ledger);
                            AppExecutors.get().mainHandler().post(UiState::bumpData);
                        }
                    });
                })
                .show();
    }

    private void confirmDelete(Ledger ledger) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.fmt(R.string.delete_ledger_named, ledger.name))
                .setMessage(L10n.s(R.string.delete_ledger_warning))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    AppExecutors.get().disk().execute(() -> {
                        repo.delete(ledger);
                        AppExecutors.get().mainHandler().post(() -> {
                            if (UiState.currentLedgerId.getValue() != null
                                    && UiState.currentLedgerId.getValue() == ledger.id) {
                                List<Ledger> rest = repo.all();
                                if (!rest.isEmpty()) {
                                    UiState.setLedger(this, rest.get(0).id);
                                }
                            }
                            UiState.bumpData();
                        });
                    });
                })
                .show();
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_ledger_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Ledger ledger = ledgers.get(position);
            boolean current = UiState.currentLedgerId.getValue() != null
                    && UiState.currentLedgerId.getValue() == ledger.id;
            holder.title.setText(ledger.name);
            int accent = getColor(R.color.accent);
            int normal = getColor(R.color.text_primary);
            holder.title.setTextColor(current ? accent : normal);
            holder.title.setTypeface(null, current ? Typeface.BOLD : Typeface.NORMAL);
            holder.dot.setVisibility(current ? View.VISIBLE : View.INVISIBLE);
            holder.subtitle.setVisibility(View.VISIBLE);
            holder.subtitle.setText(ledger.currency + L10n.fmt(R.string.month_starts_on, ledger.monthStartDay));
            holder.itemView.setOnClickListener(v -> {
                UiState.setLedger(LedgerManageActivity.this, ledger.id);
                UiKit.toast(LedgerManageActivity.this, L10n.fmt(R.string.switched_to, ledger.name));
                notifyDataSetChanged();
            });
            holder.itemView.setOnLongClickListener(v -> {
                new MaterialAlertDialogBuilder(LedgerManageActivity.this)
                        .setItems(new String[]{L10n.s(R.string.edit), L10n.s(R.string.delete)}, (dialog, which) -> {
                            if (which == 0) {
                                edit(ledger);
                            } else {
                                confirmDelete(ledger);
                            }
                        })
                        .show();
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return ledgers.size();
        }

        class Holder extends RecyclerView.ViewHolder {

            final TextView title;

            final TextView subtitle;

            final View dot;

            Holder(@NonNull View itemView) {
                super(itemView);
                title = itemView.findViewById(R.id.title);
                subtitle = itemView.findViewById(R.id.subtitle);
                dot = itemView.findViewById(R.id.dot);
            }
        }
    }
}
