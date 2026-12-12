/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.insights;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.jseasycount.R;
import com.jseasycount.util.L10n;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.model.BucketPoint;
import com.jseasycount.data.model.CatNode;
import com.jseasycount.data.model.InsightsData;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.StatsRepository;
import com.jseasycount.databinding.FragmentInsightsBinding;
import com.jseasycount.domain.Money;
import com.jseasycount.domain.Period;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.AppExecutors;

import java.util.Calendar;
import java.util.List;

/** 洞察页：区间汇总 + 趋势 + 分类占比。 */
public class InsightsFragment extends Fragment {

    private static final String[] SCOPE_VALUES = {
            StatsRepository.SCOPE_MONTH, StatsRepository.SCOPE_YEAR,
            StatsRepository.SCOPE_ALL, StatsRepository.SCOPE_CUSTOM};

    private static final String[] SCOPE_LABELS = {L10n.s(R.string.scope_month), L10n.s(R.string.scope_year), L10n.s(R.string.all), L10n.s(R.string.scope_custom)};

    private static final String[] TYPE_VALUES = {"expense", "income", "balance"};

    private static final String[] TYPE_LABELS = {L10n.s(R.string.type_expense), L10n.s(R.string.type_income), L10n.s(R.string.type_balance)};

    private FragmentInsightsBinding binding;

    private InsightsViewModel viewModel;

    private Ledger ledger;

    private String scope = StatsRepository.SCOPE_MONTH;

    private String type = "expense";

    private int year;

    private int month;

    private long customStart;

    private long customEnd;

    private final TextView[] scopeChips = new TextView[SCOPE_VALUES.length];

    private final TextView[] typeChips = new TextView[TYPE_VALUES.length];

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentInsightsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(InsightsViewModel.class);

        Calendar now = Calendar.getInstance();
        year = now.get(Calendar.YEAR);
        month = now.get(Calendar.MONTH) + 1;
        customEnd = Period.dayStart(System.currentTimeMillis());
        Calendar startCal = Calendar.getInstance();
        startCal.add(Calendar.DAY_OF_MONTH, -29);
        customStart = Period.dayStart(startCal.getTimeInMillis());

        buildChips();
        binding.periodPicker.setOnClickListener(v -> pickPeriod());
        binding.btnPrevPeriod.setOnClickListener(v -> shiftPeriod(-1));
        binding.btnNextPeriod.setOnClickListener(v -> shiftPeriod(1));

        viewModel.data.observe(getViewLifecycleOwner(), this::render);

        UiState.currentLedgerId.observe(getViewLifecycleOwner(), id -> {
            if (id != null) {
                loadLedger(id);
            }
        });
        UiState.dataVersion.observe(getViewLifecycleOwner(), version -> {
            if (ledger != null) {
                reload();
            }
        });
        UiState.hideAmounts.observe(getViewLifecycleOwner(), hide -> {
            InsightsData current = viewModel.data.getValue();
            if (current != null) {
                render(current);
            }
        });
    }

    private void buildChips() {
        binding.scopeRow.removeAllViews();
        for (int i = 0; i < SCOPE_LABELS.length; i++) {
            final int index = i;
            TextView chip = UiKit.chip(requireContext(), SCOPE_LABELS[i]);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.rightMargin = UiKit.dp(requireContext(), 8);
            chip.setLayoutParams(params);
            chip.setOnClickListener(v -> {
                scope = SCOPE_VALUES[index];
                syncChips();
                reload();
            });
            scopeChips[i] = chip;
            binding.scopeRow.addView(chip);
        }

        binding.typeRow.removeAllViews();
        for (int i = 0; i < TYPE_LABELS.length; i++) {
            final int index = i;
            TextView chip = UiKit.chip(requireContext(), TYPE_LABELS[i]);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.rightMargin = UiKit.dp(requireContext(), 8);
            chip.setLayoutParams(params);
            chip.setOnClickListener(v -> {
                type = TYPE_VALUES[index];
                syncChips();
                reload();
            });
            typeChips[i] = chip;
            binding.typeRow.addView(chip);
        }
        syncChips();
    }

    private void syncChips() {
        for (int i = 0; i < scopeChips.length; i++) {
            UiKit.setChipSelected(scopeChips[i], SCOPE_VALUES[i].equals(scope));
        }
        for (int i = 0; i < typeChips.length; i++) {
            UiKit.setChipSelected(typeChips[i], TYPE_VALUES[i].equals(type));
        }
        syncPeriod();
    }

    /**
     * 顶部期间条跟随口径变形：
     * 月 → 2026年12月，年 → 2026年，全部 → 全部（不可点、无箭头），自定义 → 12.01 – 12.10 + 日历入口。
     */
    private void syncPeriod() {
        if (binding == null) {
            return;
        }
        boolean all = StatsRepository.SCOPE_ALL.equals(scope);
        boolean custom = StatsRepository.SCOPE_CUSTOM.equals(scope);

        if (all) {
            binding.periodLabel.setText(L10n.s(R.string.all));
        } else if (custom) {
            binding.periodLabel.setText(L10n.dateRange(customStart, Period.custom(customStart, customEnd).end));
        } else if (StatsRepository.SCOPE_YEAR.equals(scope)) {
            binding.periodLabel.setText(L10n.yearLabel(year));
        } else {
            binding.periodLabel.setText(L10n.monthLabel(year, month));
        }

        binding.periodChevron.setVisibility(all ? View.GONE : View.VISIBLE);
        binding.periodPicker.setEnabled(!all);
        // 自定义没有「前后一期」的概念，箭头收起；日期区间直接点标题改
        binding.periodArrows.setVisibility(all || custom ? View.GONE : View.VISIBLE);

        boolean atLatest = atLatestPeriod();
        binding.btnNextPeriod.setEnabled(!atLatest);
        binding.btnNextPeriod.setAlpha(atLatest ? 0.35f : 1f);
    }

    /** 当前是否已经停在最新一期——翻不到未来 */
    private boolean atLatestPeriod() {
        Calendar now = Calendar.getInstance();
        if (StatsRepository.SCOPE_YEAR.equals(scope)) {
            return year >= now.get(Calendar.YEAR);
        }
        int nowYear = now.get(Calendar.YEAR);
        int nowMonth = now.get(Calendar.MONTH) + 1;
        return year > nowYear || (year == nowYear && month >= nowMonth);
    }

    /** delta = -1 上一期 / +1 下一期；月口径按月走，年口径按年走 */
    private void shiftPeriod(int delta) {
        if (delta > 0 && atLatestPeriod()) {
            return;
        }
        if (StatsRepository.SCOPE_YEAR.equals(scope)) {
            year = Math.max(1970, year + delta);
        } else {
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(year, month - 1, 1);
            c.add(Calendar.MONTH, delta);
            year = c.get(Calendar.YEAR);
            month = c.get(Calendar.MONTH) + 1;
        }
        syncPeriod();
        reload();
    }

    private void pickPeriod() {
        if (StatsRepository.SCOPE_ALL.equals(scope)) {
            return;
        }
        if (StatsRepository.SCOPE_CUSTOM.equals(scope)) {
            pickCustomRange();
            return;
        }
        boolean yearOnly = StatsRepository.SCOPE_YEAR.equals(scope);
        UiKit.pickYearMonth(requireContext(), year, month, yearOnly, (pickedYear, pickedMonth) -> {
            year = pickedYear;
            if (!yearOnly) {
                month = pickedMonth;
            }
            syncPeriod();
            reload();
        });
    }

    /** 重新进入分析页就回到当前月/年：顶部没有「回本月」，靠这个兜底 */
    private void resetPeriodToNow() {
        Calendar now = Calendar.getInstance();
        year = now.get(Calendar.YEAR);
        month = now.get(Calendar.MONTH) + 1;
    }

    private void loadLedger(long ledgerId) {
        AppExecutors.get().query().execute(() -> {
            Ledger loaded = new LedgerRepository().byId(ledgerId);
            AppExecutors.get().mainHandler().post(() -> {
                if (binding == null) {
                    return;
                }
                ledger = loaded;
                reload();
            });
        });
    }

    private void reload() {
        if (ledger == null) {
            return;
        }
        StatsRepository.Request request = new StatsRepository.Request();
        request.ledgerId = ledger.id;
        request.scope = scope;
        request.type = type;
        request.year = year;
        request.month = month;
        request.startDay = ledger.monthStartDay;
        request.customStart = customStart;
        request.customEnd = customEnd;
        request.ledgerCreatedAt = ledger.createdAt;
        viewModel.load(request);
    }

    private void pickCustomRange() {
        Calendar initial = Calendar.getInstance();
        initial.setTimeInMillis(customStart);
        new DatePickerDialog(requireContext(), (view, y, m, d) -> {
            customStart = Period.atStartOfDay(y, m + 1, d);
            Calendar endInit = Calendar.getInstance();
            endInit.setTimeInMillis(customEnd);
            new DatePickerDialog(requireContext(), (view2, y2, m2, d2) -> {
                customEnd = Period.atStartOfDay(y2, m2 + 1, d2);
                if (customEnd < customStart) {
                    long temp = customStart;
                    customStart = customEnd;
                    customEnd = temp;
                }
                syncPeriod();
                reload();
            }, endInit.get(Calendar.YEAR), endInit.get(Calendar.MONTH),
                    endInit.get(Calendar.DAY_OF_MONTH)).show();
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH),
                initial.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void render(InsightsData data) {
        if (binding == null || data == null) {
            return;
        }
        boolean hide = Boolean.TRUE.equals(UiState.hideAmounts.getValue());
        String currency = ledger == null ? "CNY" : ledger.currency;
        LinearLayout content = binding.content;
        content.removeAllViews();

        content.addView(headerCard(data, currency, hide));
        content.addView(trendCard(data, currency, hide));
        if (!"balance".equals(data.type) && !data.categories.isEmpty()) {
            content.addView(donutCard(data, currency, hide));
            content.addView(rankCard(data, currency, hide));
        }
    }

    private View headerCard(InsightsData data, String currency, boolean hide) {
        LinearLayout card = card();
        String range = data.rangeLabel == null || data.rangeLabel.isEmpty()
                ? data.periodLabel : data.rangeLabel;
        TextView label = UiKit.body(requireContext(), range + " · " + typeLabel(data.type),
                R.color.text_secondary, 12f);
        card.addView(label);

        TextView total = UiKit.body(requireContext(),
                Money.mask(Money.format(Math.abs(data.total), currency), hide),
                R.color.text_primary, 30f);
        total.setTypeface(null, android.graphics.Typeface.BOLD);
        total.setPadding(0, UiKit.dp(requireContext(), 6), 0, 0);
        card.addView(total);

        if ("balance".equals(data.type)) {
            TextView sub = UiKit.body(requireContext(),
                    L10n.fmt(R.string.income_expense_summary,
                            Money.mask(Money.format(data.incomeTotal, currency), hide),
                            Money.mask(Money.format(data.expenseTotal, currency), hide)),
                    R.color.text_hint, 12f);
            sub.setPadding(0, UiKit.dp(requireContext(), 6), 0, 0);
            card.addView(sub);
        } else {
            String averageLabel = StatsRepository.SCOPE_MONTH.equals(data.scope) ? L10n.s(R.string.avg_per_day)
                    : StatsRepository.SCOPE_YEAR.equals(data.scope) ? L10n.s(R.string.avg_per_month) : L10n.s(R.string.avg);
            TextView sub = UiKit.body(requireContext(),
                    L10n.plural(R.plurals.record_count_plural, (int) data.count, data.count) + " · " + averageLabel + " "
                            + Money.mask(Money.format(data.average, currency), hide),
                    R.color.text_hint, 12f);
            sub.setPadding(0, UiKit.dp(requireContext(), 6), 0, 0);
            card.addView(sub);
        }
        return card;
    }

    private View trendCard(InsightsData data, String currency, boolean hide) {
        LinearLayout card = card();
        TextView title = UiKit.body(requireContext(), L10n.s(R.string.trend), R.color.text_primary, 13f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(title);

        // 选中柱子的数值放在图表上方，避免画在柱子顶部时互相压住
        TextView caption = UiKit.body(requireContext(), L10n.s(R.string.chart_tap_hint),
                R.color.text_hint, 11f);
        caption.setPadding(0, UiKit.dp(requireContext(), 4), 0, 0);
        card.addView(caption);

        BarChartView chart = new BarChartView(requireContext());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(requireContext(), 190));
        params.topMargin = UiKit.dp(requireContext(), 2);
        chart.setLayoutParams(params);
        chart.setData(data.series, data.chartAverage, currency, hide);
        chart.setListener(point -> {
            if (point == null) {
                caption.setText(L10n.s(R.string.chart_tap_hint));
                caption.setTextColor(requireContext().getColor(R.color.text_hint));
                return;
            }
            String value = Money.mask(Money.format(point.value, currency), hide);
            caption.setText(L10n.bucketLabel(point.label) + "   " + value);
            caption.setTextColor(requireContext().getColor(R.color.text_primary));
        });
        card.addView(chart);
        return card;
    }

    private View donutCard(InsightsData data, String currency, boolean hide) {
        LinearLayout card = card();
        TextView title = UiKit.body(requireContext(), L10n.s(R.string.category_share), R.color.text_primary, 13f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(title);

        DonutChartView chart = new DonutChartView(requireContext());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(requireContext(), 190));
        params.topMargin = UiKit.dp(requireContext(), 6);
        chart.setLayoutParams(params);
        chart.setData(data.categories, data.total, currency, hide);
        card.addView(chart);
        return card;
    }

    private View rankCard(InsightsData data, String currency, boolean hide) {
        LinearLayout card = card();
        TextView title = UiKit.body(requireContext(), L10n.s(R.string.ranking), R.color.text_primary, 13f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(title);

        int limit = Math.min(8, data.categories.size());
        for (int i = 0; i < limit; i++) {
            CatNode node = data.categories.get(i);
            card.addView(rankRow(node, data.total, currency, hide));
        }
        return card;
    }

    private View rankRow(CatNode node, long total, String currency, boolean hide) {
        LinearLayout row = UiKit.row(requireContext());
        row.setPadding(0, UiKit.dp(requireContext(), 10), 0, 0);

        TextView icon = new TextView(requireContext());
        icon.setText(node.icon == null || node.icon.isEmpty() ? "▦" : node.icon);
        icon.setTextSize(15f);
        icon.setGravity(Gravity.CENTER);
        icon.setWidth(UiKit.dp(requireContext(), 26));
        row.addView(icon);

        LinearLayout column = UiKit.column(requireContext());
        LinearLayout.LayoutParams columnParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        columnParams.leftMargin = UiKit.dp(requireContext(), 8);
        column.setLayoutParams(columnParams);

        View bar = new View(requireContext());
        double ratio = total > 0 ? node.total * 100.0 / total : 0;
        TextView name = UiKit.body(requireContext(), node.name + "  " + L10n.percent(node.total, total),
                R.color.text_primary, 12f);
        column.addView(name);

        bar.setBackground(UiKit.rounded(UiKit.chartColor(node.id), 2f, requireContext()));
        // 用权重模拟比例条，外层容器限制最大宽度；不画底色，露出卡片本身的背景
        LinearLayout barBox = UiKit.row(requireContext());
        bar.setLayoutParams(new LinearLayout.LayoutParams(0, UiKit.dp(requireContext(), 4),
                Math.max(1f, (float) ratio)));
        View spacer = new View(requireContext());
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, UiKit.dp(requireContext(), 4),
                Math.max(0.1f, (float) (100 - ratio))));
        barBox.setPadding(0, UiKit.dp(requireContext(), 5), 0,
                UiKit.dp(requireContext(), 5));
        barBox.addView(bar);
        barBox.addView(spacer);
        column.addView(barBox);

        row.addView(column);

        TextView amount = UiKit.body(requireContext(),
                Money.mask(Money.format(node.total, currency), hide), R.color.text_secondary, 12f);
        LinearLayout.LayoutParams amountParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        amountParams.leftMargin = UiKit.dp(requireContext(), 8);
        amount.setLayoutParams(amountParams);
        row.addView(amount);
        return row;
    }

    private String typeLabel(String value) {
        if ("income".equals(value)) {
            return L10n.s(R.string.type_income);
        }
        if ("balance".equals(value)) {
            return L10n.s(R.string.type_balance);
        }
        return L10n.s(R.string.type_expense);
    }

    private LinearLayout card() {
        LinearLayout card = UiKit.column(requireContext());
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(UiKit.dp(requireContext(), 16), UiKit.dp(requireContext(), 14),
                UiKit.dp(requireContext(), 16), UiKit.dp(requireContext(), 14));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = UiKit.dp(requireContext(), 12);
        card.setLayoutParams(params);
        return card;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (ledger != null) {
            reload();
        }
    }

    /** 从其它 Tab 回到分析页：期间回到当前月/年，顶部不设「回本月」按钮 */
    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && binding != null) {
            resetPeriodToNow();
            syncPeriod();
            reload();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
