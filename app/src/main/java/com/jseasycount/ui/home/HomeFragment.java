/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.home;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.PopupMenu;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.appcompat.view.ActionMode;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.jseasycount.R;
import com.jseasycount.util.L10n;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.model.BudgetState;
import com.jseasycount.data.model.SummaryRow;
import com.jseasycount.data.model.TxRow;
import com.jseasycount.data.repo.BudgetRepository;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.TransactionRepository;
import com.jseasycount.databinding.DialogBudgetBinding;
import com.jseasycount.databinding.FragmentHomeBinding;
import com.jseasycount.domain.Money;
import com.jseasycount.domain.Period;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.detail.TransactionDetailActivity;
import com.jseasycount.ui.ledger.LedgerManageActivity;
import com.jseasycount.ui.account.AccountManageActivity;
import com.jseasycount.ui.search.SearchActivity;
import com.jseasycount.util.AppExecutors;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** 明细页：按月展示流水，含汇总、筛选、批量删除。 */
public class HomeFragment extends Fragment implements JournalAdapter.Listener {

    private FragmentHomeBinding binding;

    private HomeViewModel viewModel;

    private JournalAdapter adapter;

    private final LedgerRepository ledgerRepo = new LedgerRepository();

    private final TransactionRepository txRepo = new TransactionRepository();

    private final BudgetRepository budgetRepo = new BudgetRepository();

    private BudgetState budgetState;

    private Ledger ledger;

    private Long lastLedgerId;

    private int year;

    private int month;

    private String filterType;

    private Long filterAccountId;

    private Long filterCategoryId;

    private Long filterTagId;

    private ActionMode actionMode;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(HomeViewModel.class);

        Calendar now = Calendar.getInstance();
        year = savedInstanceState != null ? savedInstanceState.getInt("year", now.get(Calendar.YEAR))
                : now.get(Calendar.YEAR);
        month = savedInstanceState != null ? savedInstanceState.getInt("month", now.get(Calendar.MONTH) + 1)
                : now.get(Calendar.MONTH) + 1;

        adapter = new JournalAdapter(this);
        LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext());
        binding.list.setLayoutManager(layoutManager);
        binding.list.setAdapter(adapter);
        binding.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                syncMonthFromList();
            }
        });

        binding.monthPicker.setOnClickListener(v -> showMonthPicker());
        binding.ledgerPicker.setOnClickListener(v -> showLedgerPicker());
        binding.btnSearch.setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), SearchActivity.class);
            intent.putExtra("ledgerId", ledger == null ? UiState.currentLedgerId.getValue() : ledger.id);
            startActivity(intent);
        });
        binding.btnFilter.setOnClickListener(v -> showFilterSheet());
        binding.btnMore.setOnClickListener(this::showMoreMenu);
        binding.balanceColumn.setOnClickListener(v -> openBudgetDialog());
        binding.budgetStrip.setOnClickListener(v -> openBudgetDialog());

        viewModel.rows.observe(getViewLifecycleOwner(), rows -> {
            adapter.submit(rows);
            binding.emptyView.setVisibility(rows == null || rows.isEmpty() ? View.VISIBLE : View.GONE);
            updateActionModeTitle();
            // 数据换了以后列表顶部可能是另一个月，标题要跟上
            binding.list.post(this::syncMonthFromList);
        });
        viewModel.summary.observe(getViewLifecycleOwner(), this::bindSummary);

        UiState.currentLedgerId.observe(getViewLifecycleOwner(), id -> {
            if (id != null) {
                loadLedger(id);
            }
        });
        UiState.hideAmounts.observe(getViewLifecycleOwner(), hide -> {
            boolean value = hide != null && hide;
            adapter.setHideAmounts(value);
            updateSummaryTexts();
            bindBudgetStrip();
        });
        // 记账/删除后预算已用额度要跟着变
        UiState.dataVersion.observe(getViewLifecycleOwner(), version -> loadBudget());
    }

    private void loadLedger(long ledgerId) {
        AppExecutors.get().query().execute(() -> {
            Ledger loaded = ledgerRepo.byId(ledgerId);
            AppExecutors.get().mainHandler().post(() -> {
                if (binding == null) {
                    return;
                }
                ledger = loaded;
                if (ledger == null) {
                    return;
                }
                if (lastLedgerId == null || lastLedgerId.longValue() != ledger.id) {
                    // 换账本回到当前月、列表顶部
                    lastLedgerId = ledger.id;
                    Calendar now = Calendar.getInstance();
                    year = now.get(Calendar.YEAR);
                    month = now.get(Calendar.MONTH) + 1;
                    binding.list.scrollToPosition(0);
                }
                binding.ledgerName.setText(ledger.name);
                binding.monthLabel.setText(L10n.monthLabel(year, month));
                adapter.setCurrency(ledger.currency);
                query();
                updateSummaryTexts();
                loadBudget();
            });
        });
    }

    /** 读取当前账本 + 当前月份的预算快照（含上月结转） */
    private void loadBudget() {
        Ledger current = ledger;
        if (current == null) {
            return;
        }
        int targetYear = year;
        int targetMonth = month;
        AppExecutors.get().query().execute(() -> {
            BudgetState loaded = budgetRepo.state(current.id, targetYear, targetMonth, current.monthStartDay);
            AppExecutors.get().mainHandler().post(() -> {
                if (binding == null) {
                    return;
                }
                // 期间切了账本或月份就丢弃这次结果
                if (year != targetYear || month != targetMonth || ledger == null
                        || ledger.id != current.id) {
                    return;
                }
                budgetState = loaded;
                updateSummaryTexts();
                bindBudgetStrip();
            });
        });
    }

    private void query() {
        if (ledger == null) {
            return;
        }
        // 列表查全部流水，靠滚动一直往历史翻；汇总卡仍按左上角标题月份单独查
        HomeQuery all = HomeQuery.all(ledger.id);
        applyFilters(all);
        viewModel.setListQuery(all);
        viewModel.setSummaryQuery(monthlyQuery());
        binding.monthLabel.setText(L10n.monthLabel(year, month));
    }

    private HomeQuery monthlyQuery() {
        HomeQuery q = HomeQuery.month(ledger.id, year, month, ledger.monthStartDay);
        applyFilters(q);
        return q;
    }

    private void applyFilters(HomeQuery q) {
        q.type = filterType;
        q.accountId = filterAccountId;
        q.categoryId = filterCategoryId;
        q.tagId = filterTagId;
    }

    /** 滚动时让左上角年月跟着列表走 */
    private void syncMonthFromList() {
        if (binding == null || ledger == null || adapter.getItemCount() == 0) {
            return;
        }
        LinearLayoutManager lm = (LinearLayoutManager) binding.list.getLayoutManager();
        if (lm == null) {
            return;
        }
        int pos = lm.findFirstVisibleItemPosition();
        if (pos == RecyclerView.NO_POSITION || pos >= adapter.getItemCount()) {
            return;
        }
        long date = adapter.dateAt(pos);
        if (date <= 0L) {
            return;
        }
        int[] label = Period.labelFor(date, ledger.monthStartDay);
        applyMonth(label[0], label[1]);
    }

    private void applyMonth(int newYear, int newMonth) {
        if (newYear == year && newMonth == month) {
            return;
        }
        year = newYear;
        month = newMonth;
        if (binding == null || ledger == null) {
            return;
        }
        binding.monthLabel.setText(L10n.monthLabel(year, month));
        viewModel.setSummaryQuery(monthlyQuery());
        loadBudget();
    }

    private void bindSummary(List<SummaryRow> rows) {
        long expense = 0;
        long income = 0;
        if (rows != null) {
            for (SummaryRow row : rows) {
                if ("expense".equals(row.type)) {
                    expense = row.total;
                } else if ("income".equals(row.type)) {
                    income = row.total;
                }
            }
        }
        summaryExpense = expense;
        summaryIncome = income;
        updateSummaryTexts();
    }

    private long summaryExpense;

    private long summaryIncome;

    private void updateSummaryTexts() {
        if (binding == null) {
            return;
        }
        boolean hide = Boolean.TRUE.equals(UiState.hideAmounts.getValue());
        String currency = ledger == null ? "CNY" : ledger.currency;
        String expenseText = Money.format(summaryExpense, currency);
        String incomeText = Money.format(summaryIncome, currency);

        boolean hasBudget = budgetState != null && budgetState.exists;
        if (hasBudget) {
            // 有预算时结余口径改为「预算（含结转）− 支出」
            long remaining = budgetState.remaining();
            String remainingText = remaining >= 0
                    ? Money.format(remaining, currency)
                    : Money.signed(remaining, currency, "expense");
            binding.balanceLabel.setText(R.string.budget_balance_label);
            binding.balanceValue.setText(Money.mask(remainingText, hide));
            binding.balanceValue.setTextColor(ContextCompat.getColor(requireContext(),
                    remaining < 0 ? R.color.expense : R.color.text_primary));
        } else {
            long balance = summaryIncome - summaryExpense;
            String balanceText = balance == 0 ? Money.format(0L, currency)
                    : Money.signed(balance, currency, balance > 0 ? "income" : "expense");
            binding.balanceLabel.setText(R.string.balance_label);
            binding.balanceValue.setText(Money.mask(balanceText, hide));
            binding.balanceValue.setTextColor(ContextCompat.getColor(requireContext(),
                    R.color.text_primary));
        }

        binding.expenseValue.setText(Money.mask(expenseText, hide));
        binding.incomeValue.setText(Money.mask(incomeText, hide));
    }

    /** 预算条：总额、进度、已用百分比与结转提示 */
    private void bindBudgetStrip() {
        if (binding == null) {
            return;
        }
        boolean hasBudget = budgetState != null && budgetState.exists;
        binding.budgetStrip.setVisibility(hasBudget ? View.VISIBLE : View.GONE);
        if (!hasBudget) {
            return;
        }
        String currency = ledger == null ? "CNY" : ledger.currency;
        boolean hide = Boolean.TRUE.equals(UiState.hideAmounts.getValue());
        boolean exceeded = budgetState.exceeded();

        binding.budgetTitle.setText(budgetState.carryIn > 0
                ? L10n.fmt(R.string.budget_total_with_carry,
                Money.mask(Money.format(budgetState.carryIn, currency), hide))
                : L10n.s(R.string.budget_monthly));
        binding.budgetValue.setText(Money.mask(Money.format(budgetState.total(), currency), hide));
        binding.budgetValue.setTextColor(ContextCompat.getColor(requireContext(),
                exceeded ? R.color.expense : R.color.text_secondary));

        // 进度条用两个 View 的 weight 比例实现，避免 ProgressBar 主题色在不同 ROM 上不一致
        int percent = Math.max(0, Math.min(100, budgetState.rawPercent()));
        LinearLayout.LayoutParams fillParams =
                (LinearLayout.LayoutParams) binding.budgetBarFill.getLayoutParams();
        LinearLayout.LayoutParams restParams =
                (LinearLayout.LayoutParams) binding.budgetBarRest.getLayoutParams();
        fillParams.weight = percent;
        restParams.weight = Math.max(0, 100 - percent);
        binding.budgetBarFill.setLayoutParams(fillParams);
        binding.budgetBarRest.setLayoutParams(restParams);
        binding.budgetBarFill.setVisibility(percent > 0 ? View.VISIBLE : View.GONE);
        binding.budgetBarFill.setBackgroundTintList(ColorStateList.valueOf(
                ContextCompat.getColor(requireContext(), exceeded ? R.color.expense : R.color.brand)));

        String hint;
        if (exceeded) {
            // 超支时百分比会很夸张，直接给金额更直观
            hint = L10n.fmt(R.string.budget_used_portion,
                    Money.mask(Money.format(budgetState.used, currency), hide),
                    L10n.fmt(R.string.budget_over,
                            Money.mask(Money.format(budgetState.used - budgetState.total(), currency), hide)));
        } else {
            hint = L10n.fmt(R.string.budget_used_percent, budgetState.rawPercent())
                    + " · " + L10n.fmt(R.string.budget_remaining_short,
                    Money.mask(Money.format(budgetState.remaining(), currency), hide));
        }
        binding.budgetHint.setText(hint);
    }

    public void openBudgetDialog() {
        if (ledger == null) {
            return;
        }
        showBudgetSheet(requireContext(), ledger.id, ledger.currency, year, month,
                ledger.monthStartDay, this::loadBudget);
    }

    private void showMonthPicker() {
        pickMonth(requireContext(), year, month, this::jumpToMonth);
    }

    /** 选完年月后把列表滚到该月，标题与汇总随之切换 */
    private void jumpToMonth(int pickedYear, int pickedMonth) {
        if (ledger == null || binding == null) {
            return;
        }
        Period period = Period.ofMonth(pickedYear, pickedMonth, ledger.monthStartDay);
        int count = adapter.getItemCount();
        int pos = adapter.firstPositionBefore(period.end);
        boolean hasData = pos < count && adapter.dateAt(pos) >= period.start;
        if (pos >= count) {
            // 一个月都没有比该月更早的记录，说明该月在最新数据之后，回到列表顶部
            pos = 0;
        }
        year = pickedYear;
        month = pickedMonth;
        binding.monthLabel.setText(L10n.monthLabel(year, month));
        viewModel.setSummaryQuery(monthlyQuery());
        loadBudget();
        LinearLayoutManager lm = (LinearLayoutManager) binding.list.getLayoutManager();
        if (lm != null) {
            lm.scrollToPositionWithOffset(pos, 0);
        }
        if (!hasData) {
            Toast.makeText(requireContext(), R.string.no_records_in_month, Toast.LENGTH_SHORT).show();
        }
        // 该月没有数据时，标题最终以屏幕上实际显示的月份为准
        binding.list.post(this::syncMonthFromList);
    }

    private void showLedgerPicker() {
        AppExecutors.get().query().execute(() -> {
            List<Ledger> ledgers = ledgerRepo.all();
            List<String> names = new ArrayList<>();
            for (Ledger item : ledgers) {
                names.add(item.name);
            }
            names.add(L10n.s(R.string.manage_ledgers));
            AppExecutors.get().mainHandler().post(() -> {
                if (!isAdded()) {
                    return;
                }
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(L10n.s(R.string.select_ledger))
                        .setItems(names.toArray(new String[0]), (dialog, which) -> {
                            if (which == names.size() - 1) {
                                startActivity(new Intent(requireContext(), LedgerManageActivity.class));
                            } else {
                                UiState.setLedger(requireContext(), ledgers.get(which).id);
                            }
                        })
                        .show();
            });
        });
    }

    private void showMoreMenu(View anchor) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor, Gravity.END, 0,
                R.style.Widget_Js_PopupMenu);
        menu.getMenu().add(0, 6, 0, L10n.s(R.string.budget_settings));
        menu.getMenu().add(0, 1, 1, L10n.s(R.string.ledger_manage));
        menu.getMenu().add(0, 2, 2, L10n.s(R.string.account_manage));
        menu.getMenu().add(0, 3, 3, L10n.s(R.string.batch_select));
        menu.getMenu().add(0, 4, 4, L10n.s(R.string.clear_filters));
        menu.getMenu().add(0, 5, 5, Boolean.TRUE.equals(UiState.hideAmounts.getValue())
                ? L10n.s(R.string.show_amounts) : L10n.s(R.string.hide_amounts));
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 6:
                    openBudgetDialog();
                    return true;
                case 1:
                    startActivity(new Intent(requireContext(), LedgerManageActivity.class));
                    return true;
                case 2:
                    startActivity(new Intent(requireContext(), AccountManageActivity.class));
                    return true;
                case 3:
                    enterSelectionMode();
                    return true;
                case 4:
                    filterType = null;
                    filterAccountId = null;
                    filterCategoryId = null;
                    filterTagId = null;
                    query();
                    return true;
                case 5:
                    UiState.setHideAmounts(requireContext(),
                            !Boolean.TRUE.equals(UiState.hideAmounts.getValue()));
                    return true;
                default:
                    return false;
            }
        });
        menu.show();
    }

    private void showFilterSheet() {
        long ledgerId = ledger == null ? UiState.currentLedgerId.getValue() : ledger.id;
        FilterSheet sheet = FilterSheet.newInstance(ledgerId, filterType, filterAccountId,
                filterCategoryId, filterTagId);
        sheet.setListener((type, accountId, categoryId, tagId) -> {
            filterType = type;
            filterAccountId = accountId;
            filterCategoryId = categoryId;
            filterTagId = tagId;
            query();
        });
        sheet.show(getChildFragmentManager(), "filter");
    }

    @Override
    public void onTxClick(TxRow row) {
        Intent intent = new Intent(requireContext(), TransactionDetailActivity.class);
        intent.putExtra("id", row.tx.id);
        startActivity(intent);
    }

    @Override
    public void onTxLongClick(TxRow row) {
        enterSelectionMode();
        adapter.toggle(row.tx.id);
        updateActionModeTitle();
    }

    private void enterSelectionMode() {
        if (actionMode != null) {
            return;
        }
        adapter.setSelectionMode(true);
        actionMode = ((androidx.appcompat.app.AppCompatActivity) requireActivity())
                .startSupportActionMode(new ActionMode.Callback() {
                    @Override
                    public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                        menu.add(0, 1, 0, L10n.s(R.string.delete));
                        mode.setTitle(L10n.fmt(R.string.selected_count, 0));
                        return true;
                    }

                    @Override
                    public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                        return false;
                    }

                    @Override
                    public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                        if (item.getItemId() == 1) {
                            confirmDeleteSelected();
                            return true;
                        }
                        return false;
                    }

                    @Override
                    public void onDestroyActionMode(ActionMode mode) {
                        adapter.setSelectionMode(false);
                        actionMode = null;
                    }
                });
    }

    private void updateActionModeTitle() {
        if (actionMode != null) {
            actionMode.setTitle(L10n.fmt(R.string.selected_count, adapter.selectedIds().size()));
        }
    }

    private void confirmDeleteSelected() {
        List<Long> ids = new ArrayList<>(adapter.selectedIds());
        if (ids.isEmpty()) {
            if (actionMode != null) {
                actionMode.finish();
            }
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(L10n.fmt(R.string.delete_selected_title, ids.size()))
                .setMessage(L10n.s(R.string.delete_irrecoverable))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    AppExecutors.get().disk().execute(() -> {
                        txRepo.deleteMany(ids);
                        AppExecutors.get().mainHandler().post(UiState::bumpData);
                    });
                    if (actionMode != null) {
                        actionMode.finish();
                    }
                })
                .show();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("year", year);
        outState.putInt("month", month);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    @Override
    public void onResume() {
        super.onResume();
        // 返回时账本可能被改名或切换，重新读一次以刷新标题与月份起始日
        Long id = UiState.currentLedgerId.getValue();
        if (id != null) {
            loadLedger(id);
        }
    }

    private interface MonthListener {
        void onPicked(int year, int month);
    }

    /** 只选年份与月份的弹窗（明细页左上角的年月切换） */
    private static void pickMonth(Context context, int year, int month, MonthListener listener) {
        int currentYear = Calendar.getInstance().get(Calendar.YEAR);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        int pad = UiKit.dp(context, 12);
        row.setPadding(pad, pad, pad, 0);

        NumberPicker yearPicker = new NumberPicker(context);
        yearPicker.setMinValue(1970);
        yearPicker.setMaxValue(currentYear + 10);
        yearPicker.setValue(year);
        yearPicker.setWrapSelectorWheel(false);
        yearPicker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        yearPicker.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f));

        NumberPicker monthPicker = new NumberPicker(context);
        monthPicker.setMinValue(1);
        monthPicker.setMaxValue(12);
        monthPicker.setValue(month);
        monthPicker.setFormatter(value -> L10n.fmt(R.string.month_option, value));
        monthPicker.setWrapSelectorWheel(true);
        monthPicker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        monthPicker.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        row.addView(yearPicker);
        row.addView(monthPicker);

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.month_picker_title)
                .setView(row)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm, (dialog, which) ->
                        listener.onPicked(yearPicker.getValue(), monthPicker.getValue()))
                .show();
    }

    /** 月度预算：金额 + 是否结转 + 上月结转/本月已用提示 */
    private static void showBudgetSheet(Context context, long ledgerId, String currency,
                                        int year, int month, int monthStartDay, Runnable onSaved) {
        DialogBudgetBinding binding = DialogBudgetBinding.inflate(LayoutInflater.from(context));
        BudgetRepository repo = new BudgetRepository();

        int[] current = {year, month};

        binding.currencySymbol.setText(Money.symbol(currency));
        binding.monthLabel.setText(L10n.monthLabel(year, month));

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.budget_settings)
                .setView(binding.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.delete_budget, null)
                .setPositiveButton(R.string.save, null)
                .create();

        final Runnable reload = () -> AppExecutors.get().query().execute(() -> {
            BudgetState loaded = repo.state(ledgerId, current[0], current[1], monthStartDay);
            AppExecutors.get().mainHandler().post(() -> {
                bindBudget(binding, loaded, currency);
                if (dialog.getButton(AlertDialog.BUTTON_NEUTRAL) != null) {
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                            .setVisibility(loaded.base > 0 ? View.VISIBLE : View.GONE);
                }
            });
        });

        binding.monthRow.setOnClickListener(v -> pickMonth(context, current[0], current[1],
                (pickedYear, pickedMonth) -> {
                    current[0] = pickedYear;
                    current[1] = pickedMonth;
                    binding.monthLabel.setText(L10n.monthLabel(pickedYear, pickedMonth));
                    reload.run();
                }));

        dialog.setOnShowListener(d -> {
            reload.run();
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                    AppExecutors.get().disk().execute(() -> {
                        repo.delete(ledgerId, current[0], current[1]);
                        AppExecutors.get().mainHandler().post(() -> {
                            Toast.makeText(context, L10n.s(R.string.budget_removed),
                                    Toast.LENGTH_SHORT).show();
                            UiState.bumpData();
                            if (onSaved != null) {
                                onSaved.run();
                            }
                            dialog.dismiss();
                        });
                    }));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                long amount = Money.parse(binding.amountInput.getText().toString());
                boolean carry = binding.carrySwitch.isChecked();
                AppExecutors.get().disk().execute(() -> {
                    repo.save(ledgerId, current[0], current[1], amount, carry);
                    AppExecutors.get().mainHandler().post(() -> {
                        Toast.makeText(context,
                                L10n.s(amount > 0 ? R.string.budget_saved : R.string.budget_removed),
                                Toast.LENGTH_SHORT).show();
                        UiState.bumpData();
                        if (onSaved != null) {
                            onSaved.run();
                        }
                        dialog.dismiss();
                    });
                });
            });
        });
        dialog.show();
    }

    private static void bindBudget(DialogBudgetBinding binding, BudgetState state, String currency) {
        if (state.base > 0) {
            String plain = BigDecimal.valueOf(state.base).movePointLeft(2)
                    .stripTrailingZeros().toPlainString();
            binding.amountInput.setText(plain);
            binding.amountInput.setSelection(plain.length());
        } else {
            binding.amountInput.setText("");
        }
        binding.carrySwitch.setChecked(state.carryOver);

        if (state.carryIn > 0) {
            binding.carryInfo.setVisibility(View.VISIBLE);
            binding.carryInfo.setText(L10n.fmt(R.string.budget_carry_in,
                    Money.format(state.carryIn, currency)));
        } else {
            binding.carryInfo.setVisibility(View.GONE);
        }

        if (state.exists) {
            binding.usageInfo.setVisibility(View.VISIBLE);
            String used = Money.format(state.used, currency);
            String right = state.exceeded()
                    ? L10n.fmt(R.string.budget_over, Money.format(state.used - state.total(), currency))
                    : L10n.fmt(R.string.budget_remaining_short, Money.format(state.remaining(), currency));
            binding.usageInfo.setText(L10n.fmt(R.string.budget_used_portion, used, right));
        } else {
            binding.usageInfo.setVisibility(View.GONE);
        }
    }
}