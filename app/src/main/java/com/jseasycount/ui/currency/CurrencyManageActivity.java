/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.currency;

import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.PopupMenu;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jseasycount.R;
import com.jseasycount.data.CurrencySearch;
import com.jseasycount.data.ExchangeRates;
import com.jseasycount.data.entity.Currency;
import com.jseasycount.data.repo.CurrencyRepository;
import com.jseasycount.databinding.ActivityCurrencyManageBinding;
import com.jseasycount.databinding.DialogCurrencyActionsBinding;
import com.jseasycount.databinding.DialogCurrencyAddBinding;
import com.jseasycount.databinding.DialogCurrencyEditBinding;
import com.jseasycount.databinding.ItemCurrencyResultBinding;
import com.jseasycount.databinding.ItemCurrencyRowBinding;
import com.jseasycount.domain.Currencies;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 币种管理：预设七种固定排序，汇率显示在右侧，支持编辑汇率、搜索添加与联网更新。 */
public class CurrencyManageActivity extends BaseActivity {

    private static final int MENU_ADD = 1;

    private static final int MENU_RATES = 2;

    private ActivityCurrencyManageBinding binding;

    private final CurrencyRepository repo = new CurrencyRepository();

    private final List<Currency> items = new ArrayList<>();

    private Adapter adapter;

    private boolean refreshing;

    private boolean searching;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCurrencyManageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnMore.setOnClickListener(this::showMenu);

        adapter = new Adapter();
        binding.list.setLayoutManager(new LinearLayoutManager(this));
        binding.list.setAdapter(adapter);
        repo.observeAll().observe(this, list -> {
            items.clear();
            if (list != null) {
                items.addAll(list);
            }
            adapter.notifyDataSetChanged();
        });
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor, Gravity.END, 0, R.style.Widget_Js_PopupMenu);
        menu.getMenu().add(0, MENU_ADD, 0, L10n.s(R.string.add_currency));
        menu.getMenu().add(0, MENU_RATES, 1, L10n.s(R.string.update_rates));
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == MENU_ADD) {
                showAddDialog();
                return true;
            }
            if (item.getItemId() == MENU_RATES) {
                refreshRates();
                return true;
            }
            return false;
        });
        menu.show();
    }

    private void refreshRates() {
        if (refreshing) {
            return;
        }
        refreshing = true;
        UiKit.toast(this, R.string.updating_rates);
        AppExecutors.get().disk().execute(() -> {
            ExchangeRates.Result result = ExchangeRates.fetchRates();
            int updated = result.ok ? repo.applyRates(result.cnyPerUnit) : 0;
            AppExecutors.get().mainHandler().post(() -> {
                refreshing = false;
                if (!isAlive()) {
                    return;
                }
                if (result.ok) {
                    UiKit.toast(this, L10n.fmt(R.string.rates_updated, updated));
                    UiState.bumpData();
                } else {
                    UiKit.toastLong(this, L10n.s(R.string.rates_update_failed));
                }
            });
        });
    }

    private void showActions(Currency currency) {
        DialogCurrencyActionsBinding form = DialogCurrencyActionsBinding.inflate(getLayoutInflater());
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(form.getRoot())
                .create();
        form.actionEdit.setOnClickListener(v -> {
            dialog.dismiss();
            editCurrency(currency);
        });
        if (currency.preset) {
            // 预设币种不能删除，置灰不可点
            form.actionDelete.setEnabled(false);
            form.actionDelete.setAlpha(0.35f);
            form.actionDelete.setTextColor(getColor(R.color.text_hint));
        } else {
            form.actionDelete.setOnClickListener(v -> {
                dialog.dismiss();
                confirmDelete(currency);
            });
        }
        dialog.show();
    }

    private void editCurrency(Currency currency) {
        DialogCurrencyEditBinding form = DialogCurrencyEditBinding.inflate(getLayoutInflater());
        form.label.setText(Currencies.label(currency.code));
        form.hint.setText(L10n.fmt(R.string.currency_rate_edit_hint, currency.name));
        String raw = formatRate(currency.rateToCny);
        form.rate.setText(raw);
        form.rate.setSelection(raw.length());
        form.rate.setImeOptions(EditorInfo.IME_ACTION_DONE);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.currency_edit)
                .setView(form.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    double rate;
                    try {
                        rate = Double.parseDouble(form.rate.getText().toString().trim());
                    } catch (NumberFormatException e) {
                        UiKit.toast(this, R.string.currency_rate_invalid);
                        return;
                    }
                    if (!(rate > 0) || rate > 1_000_000) {
                        UiKit.toast(this, R.string.currency_rate_invalid);
                        return;
                    }
                    double finalRate = rate;
                    AppExecutors.get().disk().execute(() -> {
                        repo.updateRate(currency.code, finalRate);
                        AppExecutors.get().mainHandler().post(() -> {
                            if (!isAlive()) {
                                return;
                            }
                            UiKit.toast(this, L10n.fmt(R.string.currency_rate_updated, currency.name));
                            UiState.bumpData();
                        });
                    });
                })
                .show();
    }

    private void confirmDelete(Currency currency) {
        if (currency.preset) {
            UiKit.toast(this, R.string.currency_preset_undeletable);
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.fmt(R.string.delete_currency_named, currency.name))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) ->
                        AppExecutors.get().disk().execute(() -> {
                            boolean deleted = repo.deleteIfUnused(currency);
                            AppExecutors.get().mainHandler().post(() -> {
                                if (!isAlive()) {
                                    return;
                                }
                                UiKit.toast(this, deleted
                                        ? L10n.fmt(R.string.currency_deleted, currency.name)
                                        : L10n.s(R.string.currency_in_use));
                                if (deleted) {
                                    UiState.bumpData();
                                }
                            });
                        }))
                .show();
    }

    private void showAddDialog() {
        DialogCurrencyAddBinding form = DialogCurrencyAddBinding.inflate(getLayoutInflater());
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.add_currency)
                .setView(form.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.search_online, null)
                .create();
        dialog.setOnShowListener(d -> {
            Button search = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            search.setOnClickListener(v -> {
                String query = form.input.getText().toString().trim();
                if (query.isEmpty()) {
                    form.input.requestFocus();
                    return;
                }
                startSearch(query, form, search, dialog);
            });
            form.input.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || actionId == EditorInfo.IME_ACTION_DONE) {
                    String query = form.input.getText().toString().trim();
                    if (!query.isEmpty()) {
                        startSearch(query, form, search, dialog);
                    }
                    return true;
                }
                return false;
            });
            form.input.requestFocus();
        });
        dialog.setOnDismissListener(d -> searching = false);
        dialog.show();
    }

    /** 搜索中… → 在同一个弹窗里直接列出候选，点一项即添加。 */
    private void startSearch(String query, DialogCurrencyAddBinding form,
                             Button searchButton, AlertDialog dialog) {
        if (searching) {
            return;
        }
        searching = true;
        searchButton.setEnabled(false);
        searchButton.setAlpha(0.5f);
        form.status.setVisibility(View.VISIBLE);
        form.status.setText(R.string.currency_searching);
        form.results.removeAllViews();
        AppExecutors.get().disk().execute(() -> {
            Map<String, String> online = ExchangeRates.fetchNames();
            List<CurrencySearch.Entry> found = CurrencySearch.search(query, online);
            AppExecutors.get().mainHandler().post(() -> {
                searching = false;
                if (!isAlive() || !dialog.isShowing()) {
                    return;
                }
                searchButton.setEnabled(true);
                searchButton.setAlpha(1f);
                if (found.isEmpty()) {
                    form.status.setVisibility(View.VISIBLE);
                    form.status.setText(R.string.currency_search_empty);
                    return;
                }
                form.status.setVisibility(View.GONE);
                LayoutInflater inflater = getLayoutInflater();
                for (CurrencySearch.Entry entry : found) {
                    ItemCurrencyResultBinding row = ItemCurrencyResultBinding.inflate(
                            inflater, form.results, false);
                    row.title.setText(entry.label());
                    row.code.setText(entry.code);
                    row.getRoot().setOnClickListener(v -> {
                        dialog.dismiss();
                        addCurrency(entry);
                    });
                    form.results.addView(row.getRoot());
                }
            });
        });
    }

    private void addCurrency(CurrencySearch.Entry entry) {
        AppExecutors.get().disk().execute(() -> {
            if (repo.byCode(entry.code) != null) {
                AppExecutors.get().mainHandler().post(() -> {
                    if (isAlive()) {
                        UiKit.toast(this, L10n.fmt(R.string.currency_exists, entry.name));
                    }
                });
                return;
            }
            // 顺手取一次汇率；失败或接口没收录该币种就按 1:1 落库，之后可以再更新
            ExchangeRates.Result rates = ExchangeRates.fetchRates();
            boolean rateOk = rates.ok && rates.cnyPerUnit.containsKey(entry.code);
            double rate = rateOk ? rates.cnyPerUnit.get(entry.code) : 1.0;
            Currency currency = new Currency();
            currency.code = entry.code;
            currency.name = entry.name;
            currency.symbol = entry.symbol;
            currency.rateToCny = rate;
            currency.preset = false;
            currency.sortOrder = repo.all().size();
            currency.updatedAt = rateOk ? System.currentTimeMillis() : 0L;
            currency.englishName = entry.english;
            repo.save(currency);
            AppExecutors.get().mainHandler().post(() -> {
                if (!isAlive()) {
                    return;
                }
                UiKit.toast(this, L10n.fmt(R.string.currency_added, entry.name));
                if (!rateOk) {
                    UiKit.toastLong(this, L10n.s(R.string.currency_rate_missing));
                }
                UiState.bumpData();
            });
        });
    }

    /** 例：1 美元 ≈ 6.68 人民币 */
    private String rateLine(Currency currency) {
        return L10n.fmt(R.string.currency_rate_line, currency.name, formatRate(currency.rateToCny));
    }

    private static String formatRate(double rate) {
        return String.format(Locale.CHINA, "%.2f", rate);
    }

    private boolean isAlive() {
        return !isFinishing() && !isDestroyed();
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(ItemCurrencyRowBinding.inflate(
                    LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Currency currency = items.get(position);
            holder.binding.title.setText(Currencies.label(currency.code));
            holder.binding.rate.setText(rateLine(currency));
            holder.itemView.setOnLongClickListener(v -> {
                showActions(currency);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class Holder extends RecyclerView.ViewHolder {

            final ItemCurrencyRowBinding binding;

            Holder(@NonNull ItemCurrencyRowBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
