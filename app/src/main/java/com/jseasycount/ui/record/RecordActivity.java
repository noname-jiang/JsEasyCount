/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.record;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.GridLayoutManager;

import com.jseasycount.R;
import com.jseasycount.util.L10n;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.TransactionEntity;
import com.jseasycount.data.repo.AccountRepository;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.TransactionRepository;
import com.jseasycount.databinding.ActivityRecordBinding;
import com.jseasycount.domain.AmountExpression;
import com.jseasycount.domain.Currencies;
import com.jseasycount.domain.Money;
import com.jseasycount.domain.Period;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.RecordNotice;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.currency.CurrencyPickerDialog;
import com.jseasycount.ui.widget.TimeSecondPickerDialog;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.Prefs;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 记账页：金额表达式键盘 + 分类网格 + 账户/日期/标签。 */
public class RecordActivity extends BaseActivity {

    private ActivityRecordBinding binding;

    private final CategoryRepository categoryRepo = new CategoryRepository();

    private final AccountRepository accountRepo = new AccountRepository();

    private final TransactionRepository txRepo = new TransactionRepository();

    private final StringBuilder expression = new StringBuilder();

    private String type = "expense";

    private long editingId;

    private long ledgerId;

    private Long categoryId;

    private Long accountId;

    private Long toAccountId;

    private long happenedAt = System.currentTimeMillis();

    /** 用户已经手动改过日期/时间，异步加载旧流水时不要把它覆盖回去 */
    private boolean timeEdited;

    private final List<Long> tagIds = new ArrayList<>();

    /** 是否不计入收支统计：默认记入，转账恒为不记入。 */
    private boolean excludeFromStats;

    /** 当前流水币种：默认人民币，点金额行最左边的币种切换 */
    private String txCurrency = "CNY";

    /** 编辑已有流水时的原金额：用户不动金额就直接沿用，不必再敲一遍 */
    private boolean amountPrefilled;

    private List<Account> accounts = new ArrayList<>();

    private final Map<Long, Long> balances = new HashMap<>();

    private CategoryGridAdapter adapter;

    private Ledger ledger;

    private List<Category> parents = new ArrayList<>();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityRecordBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        editingId = getIntent().getLongExtra("id", 0L);
        ledgerId = getIntent().getLongExtra("ledgerId", UiState.currentLedgerId.getValue() == null
                ? 1L : UiState.currentLedgerId.getValue());

        adapter = new CategoryGridAdapter();
        adapter.setListener(this::onCategoryPicked);
        // 固定一行 5 个；分类超过三行时在网格内部滚动，整页不再跟着滚
        binding.categoryGrid.setLayoutManager(new GridLayoutManager(this, 5));
        binding.categoryGrid.setAdapter(adapter);
        binding.categoryGrid.setMaxHeightPx(UiKit.dp(this, 212));

        buildPad();
        bindSegments();
        bindChips();

        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnMore.setOnClickListener(v -> showMore());

        if (editingId > 0) {
            // 编辑已有流水：先读回流水（含它所属的账本），再按流水的账本/类型加载分类、账户，
            // 避免先按当前账本加载一轮又被覆盖，跨账本编辑时出现短暂错位。
            loadTransaction();
        } else {
            loadLedger();
            loadAccounts();
            loadCategories();
            Long defaultAccount = Prefs.get(this).defaultAccount(type);
            if (defaultAccount > 0) {
                accountId = defaultAccount;
            }
        }
        refreshAmount();
        updateChipLabels();
    }

    /**
     * 输入法弹出时收起数字键盘，避免“系统键盘 + 数字键盘”叠在一起；
     * 键盘收起后恢复，分类网格按剩余高度重新收缩。
     */
    @Override
    protected void onInsetsApplied(boolean imeVisible, int imeHeightPx) {
        if (binding == null) {
            return;
        }
        binding.padContainer.setVisibility(imeVisible ? View.GONE : View.VISIBLE);
    }

    private void loadLedger() {
        AppExecutors.get().query().execute(() -> {
            Ledger loaded = new LedgerRepository().byId(ledgerId);
            AppExecutors.get().mainHandler().post(() -> {
                ledger = loaded;
                updateChipLabels();
                refreshAmount();
            });
        });
    }

    private void loadAccounts() {
        AppExecutors.get().query().execute(() -> {
            List<Account> loaded = accountRepo.visible();
            // 余额在后台算好，弹选择框时只读内存，避免主线程查库
            Map<Long, Long> balanceMap = new HashMap<>();
            for (Account account : loaded) {
                balanceMap.put(account.id, accountRepo.balance(account));
            }
            AppExecutors.get().mainHandler().post(() -> {
                accounts = loaded;
                balances.clear();
                balances.putAll(balanceMap);
                if (accountId == null && !loaded.isEmpty()) {
                    accountId = loaded.get(0).id;
                }
                updateChipLabels();
            });
        });
    }

    private void loadCategories() {
        AppExecutors.get().query().execute(() -> {
            List<Category> loaded = categoryRepo.parents(type);
            AppExecutors.get().mainHandler().post(() -> {
                parents = loaded;
                adapter.submit(loaded);
                refreshCategoryLabel();
            });
        });
    }

    private void loadTransaction() {
        AppExecutors.get().query().execute(() -> {
            com.jseasycount.data.model.TxRow row = txRepo.byId(editingId);
            List<Long> tags = txRepo.tagIdsOf(editingId);
            AppExecutors.get().mainHandler().post(() -> {
                if (row == null) {
                    return;
                }
                TransactionEntity tx = row.tx;
                ledgerId = tx.ledgerId;
                type = tx.type;
                categoryId = tx.categoryId;
                accountId = tx.accountId;
                toAccountId = tx.toAccountId;
                if (!timeEdited) {
                    happenedAt = tx.happenedAt;
                }
                txCurrency = tx.currency == null || tx.currency.isEmpty() ? "CNY" : tx.currency;
                // 转账本身不计入统计，回到支出/收入时按“记入”处理，避免状态串味
                excludeFromStats = tx.excludeFromStats && !"transfer".equals(tx.type);
                binding.noteInput.setText(tx.note);
                // 编辑时把原金额填进金额区，第一次按键就清空重输
                expression.setLength(0);
                expression.append(Money.toDecimal(tx.amount).toPlainString());
                amountPrefilled = true;
                tagIds.clear();
                tagIds.addAll(tags);
                bindSegments();
                loadCategories();
                loadAccounts();
                loadLedger();
                refreshAmount();
                updateChipLabels();
            });
        });
    }

    private void bindSegments() {
        binding.segExpense.setOnClickListener(v -> switchType("expense"));
        binding.segIncome.setOnClickListener(v -> switchType("income"));
        binding.segTransfer.setOnClickListener(v -> switchType("transfer"));
        applySegmentStyle();
    }

    private void switchType(String value) {
        if (value.equals(type)) {
            return;
        }
        type = value;
        categoryId = null;
        applySegmentStyle();
        boolean transfer = "transfer".equals(type);
        binding.categoryGrid.setVisibility(transfer ? View.GONE : View.VISIBLE);
        binding.categoryHint.setVisibility(transfer ? View.GONE : View.VISIBLE);
        binding.transferSection.setVisibility(transfer ? View.VISIBLE : View.GONE);
        loadCategories();
        refreshCategoryLabel();
        updateChipLabels();
    }

    private void applySegmentStyle() {
        styleSegment(binding.segExpense, "expense".equals(type));
        styleSegment(binding.segIncome, "income".equals(type));
        styleSegment(binding.segTransfer, "transfer".equals(type));
        boolean transfer = "transfer".equals(type);
        binding.categoryGrid.setVisibility(transfer ? View.GONE : View.VISIBLE);
        binding.categoryHint.setVisibility(transfer ? View.GONE : View.VISIBLE);
        binding.transferSection.setVisibility(transfer ? View.VISIBLE : View.GONE);
        // 转账恒不计入统计，统计胶囊只在支出/收入下出现
        binding.chipStats.setVisibility(transfer ? View.GONE : View.VISIBLE);
    }

    private void styleSegment(TextView view, boolean selected) {
        view.setTextColor(getColor(selected ? R.color.text_primary : R.color.text_secondary));
        view.setTypeface(null, selected ? android.graphics.Typeface.BOLD
                : android.graphics.Typeface.NORMAL);
        view.setBackgroundResource(selected ? R.drawable.bg_chip_selected : 0);
    }

    private void bindChips() {
        binding.currencyText.setOnClickListener(v -> pickCurrency());
        binding.chipAccount.setOnClickListener(v -> pickAccount(true));
        binding.chipDate.setOnClickListener(v -> pickDate());
        binding.chipTime.setOnClickListener(v -> pickTime());
        binding.chipStats.setOnClickListener(v -> pickStats());
        binding.chipTag.setOnClickListener(v -> TagPickerDialog.show(this, tagIds,
                (ids, names) -> {
                    tagIds.clear();
                    tagIds.addAll(ids);
                    updateChipLabels(names);
                }));
        binding.fromAccount.setOnClickListener(v -> pickAccount(true));
        binding.toAccount.setOnClickListener(v -> pickAccount(false));
    }

    private void pickAccount(boolean primary) {
        if (accounts.isEmpty()) {
            UiKit.toast(this, R.string.no_accounts);
            return;
        }
        String[] names = new String[accounts.size()];
        for (int i = 0; i < accounts.size(); i++) {
            names[i] = accounts.get(i).name + "  " + Money.plain(accountRepo.balance(accounts.get(i), balances));
        }
        new AlertDialog.Builder(this)
                .setTitle(primary ? L10n.s(R.string.select_account) : L10n.s(R.string.select_transfer_account))
                .setItems(names, (dialog, which) -> {
                    if (primary) {
                        accountId = accounts.get(which).id;
                    } else {
                        toAccountId = accounts.get(which).id;
                    }
                    updateChipLabels();
                })
                .show();
    }

    private void pickTime() {
        TimeSecondPickerDialog.show(this, happenedAt, picked -> {
            timeEdited = true;
            happenedAt = picked;
            updateChipLabels();
        });
    }

    private void pickDate() {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(happenedAt);
        new DatePickerDialog(this, (view, y, m, d) -> {
            Calendar picked = Calendar.getInstance();
            picked.setTimeInMillis(happenedAt);
            picked.set(y, m, d);
            timeEdited = true;
            happenedAt = picked.getTimeInMillis();
            updateChipLabels();
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)).show();
    }

    /** 统计胶囊：单选弹窗切换“记入统计 / 不记入统计”。 */
    private void pickStats() {
        String[] options = {
                L10n.s(R.string.stats_included),
                L10n.s(R.string.stats_excluded)
        };
        new AlertDialog.Builder(this)
                .setTitle(L10n.s(R.string.stats_picker_title))
                .setSingleChoiceItems(options, excludeFromStats ? 1 : 0, (dialog, which) -> {
                    excludeFromStats = which == 1;
                    updateChipLabels();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** 币种胶囊：从「币种管理」维护的列表里选，显示名称 + 符号。 */
    private void pickCurrency() {
        CurrencyPickerDialog.show(this, txCurrency, info -> {
            txCurrency = info.code;
            updateChipLabels();
            refreshAmount();
        });
    }

    private void updateChipLabels() {
        updateChipLabels(null);
    }

    private void updateChipLabels(List<String> tagNames) {
        if (binding == null) {
            return;
        }
        binding.currencyText.setText(Currencies.label(txCurrency));

        String accountLabel = L10n.s(R.string.select_account);
        for (Account account : accounts) {
            if (accountId != null && account.id == accountId) {
                accountLabel = account.name;
            }
        }
        binding.chipAccount.setText(accountLabel);

        String fromLabel = L10n.s(R.string.transfer_from);
        String toLabel = L10n.s(R.string.transfer_to);
        for (Account account : accounts) {
            if (accountId != null && account.id == accountId) {
                fromLabel = account.name;
            }
            if (toAccountId != null && account.id == toAccountId) {
                toLabel = account.name;
            }
        }
        binding.fromAccount.setText(fromLabel);
        binding.toAccount.setText(toLabel);

        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(happenedAt);
        String label = L10n.monthDay(happenedAt);
        if (Period.dayStart(happenedAt) == Period.dayStart(System.currentTimeMillis())) {
            label = L10n.s(R.string.today);
        }
        binding.chipDate.setText(label);
        binding.chipTime.setText(L10n.timeWithSeconds(happenedAt));

        if (tagNames != null && !tagNames.isEmpty()) {
            binding.chipTag.setText(tagNames.size() == 1 ? tagNames.get(0)
                    : tagNames.get(0) + " +" + (tagNames.size() - 1));
        } else if (!tagIds.isEmpty()) {
            binding.chipTag.setText(L10n.fmt(R.string.tag_chip_count, tagIds.size()));
        } else {
            binding.chipTag.setText(L10n.s(R.string.tags));
        }

        binding.chipStats.setText(L10n.s(excludeFromStats
                ? R.string.stats_excluded : R.string.stats_included));
        binding.chipStats.setTextColor(getColor(excludeFromStats
                ? R.color.text_primary : R.color.text_secondary));
        binding.chipStats.setBackgroundResource(excludeFromStats
                ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
    }

    /**
     * 分类行：没选时显示「请选择分类…」，选了就显示「父分类-子分类」。
     * 名字只能在后台查（子分类要再查一次父分类），回主线程前再确认一次选择没被改动。
     */
    private void refreshCategoryLabel() {
        if (binding == null) {
            return;
        }
        final Long id = categoryId;
        if (id == null) {
            binding.categoryHint.setText(L10n.s(R.string.category_hint_double_tap));
            binding.categoryHint.setTextColor(getColor(R.color.text_hint));
            binding.categoryHint.setTypeface(null, android.graphics.Typeface.NORMAL);
            return;
        }
        AppExecutors.get().query().execute(() -> {
            Category picked = categoryRepo.byId(id);
            String label = "";
            if (picked != null) {
                label = picked.name;
                if (picked.parentId != null) {
                    Category parent = categoryRepo.byId(picked.parentId);
                    if (parent != null) {
                        label = parent.name + "-" + picked.name;
                    }
                }
            }
            final String text = label;
            AppExecutors.get().mainHandler().post(() -> {
                if (binding == null || categoryId == null || !categoryId.equals(id)) {
                    return;
                }
                // 查不到（分类刚被删掉）就退回选择提示，别留一行空字
                binding.categoryHint.setText(text.isEmpty()
                        ? L10n.s(R.string.category_hint_double_tap) : text);
                binding.categoryHint.setTextColor(getColor(text.isEmpty()
                        ? R.color.text_hint : R.color.text_primary));
                binding.categoryHint.setTypeface(null, text.isEmpty()
                        ? android.graphics.Typeface.NORMAL : android.graphics.Typeface.BOLD);
            });
        });
    }

    private void onCategoryPicked(Category category) {
        // 已经是当前选中的父分类时，再点一次直接进子分类选择；
        // 取消子分类弹窗后 categoryId 仍指向该父分类，所以下次点击也能一次打开。
        boolean alreadySelected = categoryId != null && categoryId == category.id;
        categoryId = category.id;
        adapter.setSelected(category.id);
        refreshCategoryLabel();
        if (!alreadySelected) {
            return;
        }
        AppExecutors.get().query().execute(() -> {
            List<Category> children = categoryRepo.children(category.id);
            AppExecutors.get().mainHandler().post(() -> {
                if (!children.isEmpty() && !isFinishing()) {
                    showChildrenDialog(category, children);
                }
            });
        });
    }

    /** 子分类选择弹窗：小图标 + 紧凑行，首行为父分类本身。 */
    private void showChildrenDialog(Category parent, List<Category> children) {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(this, 6);
        list.setPadding(0, pad, 0, pad);

        AlertDialog[] holder = new AlertDialog[1];

        final int rowPaddingH = UiKit.dp(this, 18);
        final int rowPaddingV = UiKit.dp(this, 9);
        final int iconSize = UiKit.dp(this, 24);

        List<Category> options = new ArrayList<>();
        options.add(parent);
        options.addAll(children);

        for (int i = 0; i < options.size(); i++) {
            Category option = options.get(i);
            boolean isParentRow = i == 0;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(rowPaddingH, rowPaddingV, rowPaddingH, rowPaddingV);
            row.setBackgroundResource(android.R.drawable.list_selector_background);

            TextView icon = new TextView(this);
            icon.setText(option.icon == null || option.icon.isEmpty() ? (isParentRow ? "📁" : "🏷")
                    : option.icon);
            icon.setTextSize(12f);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(UiKit.oval(UiKit.softColor(option.id)));
            row.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

            TextView name = new TextView(this);
            name.setText(isParentRow ? L10n.fmt(R.string.parent_category_suffix, option.name)
                    : option.name);
            name.setTextSize(14f);
            name.setTextColor(getColor(R.color.text_primary));
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nameParams.leftMargin = UiKit.dp(this, 12);
            row.addView(name, nameParams);

            if (option.id == categoryId) {
                TextView check = new TextView(this);
                check.setText("✓");
                check.setTextSize(14f);
                check.setTextColor(getColor(R.color.accent));
                row.addView(check);
            }

            row.setOnClickListener(v -> {
                categoryId = option.id;
                adapter.setSelected(parent.id);
                refreshCategoryLabel();
                if (holder[0] != null) {
                    holder[0].dismiss();
                }
            });
            list.addView(row);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);

        holder[0] = new AlertDialog.Builder(this)
                .setTitle(parent.name)
                .setView(scroll)
                .setNegativeButton(R.string.cancel, null)
                .create();
        holder[0].show();
    }

    private void buildPad() {
        LinearLayout pad = binding.padContainer;
        pad.removeAllViews();
        String[][] rows = {
                {"7", "8", "9", "÷"},
                {"4", "5", "6", "×"},
                {"1", "2", "3", "-"},
                {".", "0", "⌫", "+"},
        };
        for (String[] rowKeys : rows) {
            LinearLayout row = UiKit.row(getLayoutInflater().getContext());
            for (String key : rowKeys) {
                TextView keyView = new TextView(this);
                keyView.setText(key);
                keyView.setTextSize(18f);
                keyView.setGravity(Gravity.CENTER);
                keyView.setTextColor(getColor("⌫".equals(key) ? R.color.text_secondary
                        : R.color.text_primary));
                keyView.setBackgroundResource(R.drawable.bg_chip);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                        UiKit.dp(this, 44), 1f);
                params.setMargins(UiKit.dp(this, 3), UiKit.dp(this, 3),
                        UiKit.dp(this, 3), UiKit.dp(this, 3));
                keyView.setLayoutParams(params);
                keyView.setOnClickListener(v -> onKey(key));
                row.addView(keyView);
            }
            pad.addView(row);
        }

        // 底行：再记（1 键宽）+ 保存（2 键宽）+ 等号（1 键宽）
        LinearLayout bottom = UiKit.row(getLayoutInflater().getContext());
        String[] labels = {L10n.s(R.string.save_and_new), L10n.s(R.string.save), "="};
        float[] weights = {1f, 2f, 1f};
        View.OnClickListener[] actions = {
                v -> commit(true),
                v -> save(),
                v -> applyEquals()
        };
        for (int i = 0; i < labels.length; i++) {
            TextView cell = padCell(labels[i], i == 1);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, UiKit.dp(this, 44), weights[i]);
            params.setMargins(UiKit.dp(this, 3), UiKit.dp(this, 6),
                    UiKit.dp(this, 3), UiKit.dp(this, 3));
            cell.setLayoutParams(params);
            cell.setOnClickListener(actions[i]);
            bottom.addView(cell);
        }
        pad.addView(bottom);
    }

    /** 键盘通用按键外观；primary 用于高亮的主按钮（保存）。 */
    private TextView padCell(String text, boolean primary) {
        TextView cell = new TextView(this);
        cell.setText(text);
        cell.setTextSize(primary ? 15f : 17f);
        cell.setGravity(Gravity.CENTER);
        cell.setTextColor(getColor(R.color.text_primary));
        if (primary) {
            cell.setTypeface(null, android.graphics.Typeface.BOLD);
        }
        cell.setBackgroundResource(primary ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
        return cell;
    }

    /** 等号：把算式结果直接换成金额，接着可以继续按运算符。 */
    private void applyEquals() {
        Long cents = AmountExpression.evalToCents(expression.toString());
        if (cents == null) {
            return;
        }
        amountPrefilled = false;
        expression.setLength(0);
        expression.append(Money.toDecimal(Math.abs(cents)).toPlainString());
        refreshAmount();
    }

    private void onKey(String key) {
        // 编辑流水时金额区是预填的原金额：按数字直接重输，按退格只删最后一位
        if (amountPrefilled) {
            amountPrefilled = false;
            if (!"⌫".equals(key)) {
                expression.setLength(0);
            }
        }
        if ("⌫".equals(key)) {
            if (expression.length() > 0) {
                expression.deleteCharAt(expression.length() - 1);
            }
        } else if ("+".equals(key) || "-".equals(key) || "×".equals(key) || "÷".equals(key)) {
            if (expression.length() == 0) {
                return;
            }
            char last = expression.charAt(expression.length() - 1);
            if (last == '+' || last == '-' || last == '×' || last == '÷') {
                expression.setCharAt(expression.length() - 1, key.charAt(0));
            } else {
                expression.append(key);
            }
        } else if (".".equals(key)) {
            int lastOperator = Math.max(Math.max(expression.lastIndexOf("+"), expression.lastIndexOf("-")),
                    Math.max(expression.lastIndexOf("×"), expression.lastIndexOf("÷")));
            String segment = expression.substring(lastOperator + 1);
            if (segment.contains(".")) {
                return;
            }
            if (segment.isEmpty()) {
                expression.append("0.");
            } else {
                expression.append(".");
            }
        } else {
            if (expression.length() >= 12) {
                return;
            }
            String segment = expression.toString();
            int dot = segment.lastIndexOf('.');
            if (dot >= 0 && segment.length() - dot > 2 && !segment.substring(dot).contains("+")) {
                return;
            }
            expression.append(key);
        }
        refreshAmount();
    }

    private void refreshAmount() {
        if (binding == null) {
            return;
        }
        String raw = expression.toString();
        if (raw.isEmpty()) {
            binding.amountText.setText("0.00");
            binding.amountPreview.setText("");
            return;
        }
        binding.amountText.setText(raw);
        boolean hasOperator = raw.contains("+") || raw.contains("-")
                || raw.contains("×") || raw.contains("÷");
        Long cents = AmountExpression.evalToCents(raw);
        if (cents == null) {
            binding.amountPreview.setText(L10n.s(R.string.amount_invalid));
        } else if (hasOperator) {
            binding.amountPreview.setText("= " + Money.format(cents, txCurrency));
        } else {
            binding.amountPreview.setText(Money.format(cents, txCurrency));
        }
    }

    private void showMore() {
        List<String> actions = new ArrayList<>();
        actions.add(L10n.s(R.string.save));
        if (editingId > 0) {
            actions.add(L10n.s(R.string.delete));
        }
        new AlertDialog.Builder(this)
                .setItems(actions.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        save();
                    } else {
                        confirmDelete();
                    }
                })
                .show();
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle(L10n.s(R.string.delete_tx_title))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    AppExecutors.get().disk().execute(() -> {
                        txRepo.delete(editingId);
                        AppExecutors.get().mainHandler().post(() -> {
                            UiState.bumpData();
                            finish();
                        });
                    });
                })
                .show();
    }

    private void save() {
        commit(false);
    }

    /** again = true 表示「再记」：存完留在本页，清空金额/备注/分类接着记下一笔。 */
    private void commit(boolean again) {
        Long cents = AmountExpression.evalToCents(expression.toString());
        if (cents == null || cents <= 0) {
            UiKit.toast(this, R.string.enter_amount);
            return;
        }
        if (!"transfer".equals(type) && categoryId == null) {
            UiKit.toast(this, R.string.select_category);
            return;
        }
        if ("transfer".equals(type)) {
            if (accountId == null || toAccountId == null) {
                UiKit.toast(this, R.string.select_transfer_accounts);
                return;
            }
            if (accountId.equals(toAccountId)) {
                UiKit.toast(this, R.string.transfer_same_account);
                return;
            }
        }
        if (accountId == null) {
            UiKit.toast(this, R.string.select_account_first);
            return;
        }

        TransactionEntity tx = new TransactionEntity();
        tx.id = editingId;
        tx.ledgerId = ledgerId;
        tx.type = type;
        tx.amount = Math.abs(cents);
        tx.currency = txCurrency;
        tx.categoryId = "transfer".equals(type) ? null : categoryId;
        tx.accountId = accountId;
        tx.toAccountId = "transfer".equals(type) ? toAccountId : null;
        tx.happenedAt = happenedAt;
        tx.note = binding.noteInput.getText().toString().trim();
        // 转账恒不计入统计，其余由统计胶囊决定；预算仍只对转账排除
        tx.excludeFromStats = "transfer".equals(type) || excludeFromStats;
        tx.excludeFromBudget = "transfer".equals(type);

        Prefs.get(this).setDefaultAccount(type, accountId);

        AppExecutors.get().disk().execute(() -> {
            txRepo.save(tx, tagIds);
            // 提示文案要带分类名与账本名，两个都只能在后台线程查一次
            String categoryName = "";
            if (tx.categoryId != null) {
                Category saved = categoryRepo.byId(tx.categoryId);
                if (saved != null) {
                    categoryName = saved.name;
                }
            }
            final String shownCategory = categoryName;
            final String shownLedger = ledger == null ? "" : ledger.name;
            AppExecutors.get().mainHandler().post(() -> {
                RecordNotice.done(this, tx.type, tx.amount, tx.currency,
                        shownCategory, shownLedger, tx.happenedAt);
                UiState.bumpData();
                if (again) {
                    resetForNext();
                } else {
                    finish();
                }
            });
        });
    }

    /** 「再记」之后回到空白状态：金额、备注、分类、标签、时间重置，账户与账本沿用。 */
    private void resetForNext() {
        editingId = 0;
        amountPrefilled = false;
        expression.setLength(0);
        categoryId = null;
        toAccountId = null;
        tagIds.clear();
        happenedAt = System.currentTimeMillis();
        timeEdited = false;
        binding.noteInput.setText("");
        adapter.setSelected(-1);
        refreshAmount();
        refreshCategoryLabel();
        updateChipLabels();
    }
}
