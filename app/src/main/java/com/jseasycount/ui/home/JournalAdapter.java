/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.home;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.jseasycount.R;
import com.jseasycount.data.model.TxRow;
import com.jseasycount.domain.Money;
import com.jseasycount.domain.Period;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.L10n;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 明细列表：按日分组，支持批量选择。 */
public class JournalAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_TX = 1;

    public interface Listener {
        void onTxClick(TxRow row);

        void onTxLongClick(TxRow row);
    }

    private final List<Object> items = new ArrayList<>();

    private final Set<Long> selected = new LinkedHashSet<>();

    private final Set<Long> expanded = new LinkedHashSet<>();

    private boolean selectionMode;

    private boolean hideAmounts;

    private String currency = "CNY";

    /** 今天 0 点：按天判断未来流水，当天（含当天所有时间）都算当前流水 */
    private long todayStart = Period.dayStart(System.currentTimeMillis());

    private final Listener listener;
    private Runnable onSelectionChanged;

    public JournalAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<TxRow> rows) {
        items.clear();
        todayStart = Period.dayStart(System.currentTimeMillis());
        Map<Long, List<TxRow>> byDay = new LinkedHashMap<>();
        if (rows != null) {
            for (TxRow row : rows) {
                long day = Period.dayStart(row.tx.happenedAt);
                List<TxRow> list = byDay.get(day);
                if (list == null) {
                    list = new ArrayList<>();
                    byDay.put(day, list);
                }
                list.add(row);
            }
        }
        for (Map.Entry<Long, List<TxRow>> entry : byDay.entrySet()) {
            items.add(new DayHeader(entry.getKey(), entry.getValue()));
            items.addAll(entry.getValue());
        }
        selected.clear();
        notifyDataSetChanged();
    }

    public void setHideAmounts(boolean hide) {
        this.hideAmounts = hide;
        notifyItemRangeChanged(0, items.size());
    }

    public void setCurrency(String currency) {
        this.currency = currency == null ? "CNY" : currency;
        notifyItemRangeChanged(0, items.size());
    }

    public void setSelectionMode(boolean mode) {
        this.selectionMode = mode;
        if (!mode) {
            selected.clear();
        }
        notifyItemRangeChanged(0, items.size());
    }

    public void setOnSelectionChanged(Runnable callback) {
        this.onSelectionChanged = callback;
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public void toggle(long id) {
        if (selected.contains(id)) {
            selected.remove(id);
        } else {
            selected.add(id);
        }
        int index = indexOfRow(id);
        if (index >= 0) {
            notifyItemChanged(index);
        }
        if (onSelectionChanged != null) {
            onSelectionChanged.run();
        }
    }

    private int indexOfRow(long id) {
        for (int i = 0; i < items.size(); i++) {
            Object item = items.get(i);
            if (item instanceof TxRow && ((TxRow) item).tx.id == id) {
                return i;
            }
        }
        return -1;
    }

    public Set<Long> selectedIds() {
        return new LinkedHashSet<>(selected);
    }

    public List<TxRow> allRows() {
        List<TxRow> rows = new ArrayList<>();
        for (Object item : items) {
            if (item instanceof TxRow) {
                rows.add((TxRow) item);
            }
        }
        return rows;
    }

    /** 第 position 项对应的记账时间（日头取当天 0 点） */
    public long dateAt(int position) {
        if (position < 0 || position >= items.size()) {
            return 0L;
        }
        Object item = items.get(position);
        if (item instanceof DayHeader) {
            return ((DayHeader) item).day;
        }
        return ((TxRow) item).tx.happenedAt;
    }

    /** 列表按时间倒序，返回第一条早于 time 的位置；没有则返回 itemCount */
    public int firstPositionBefore(long time) {
        for (int i = 0; i < items.size(); i++) {
            if (dateAt(i) < time) {
                return i;
            }
        }
        return items.size();
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position) instanceof DayHeader ? TYPE_HEADER : TYPE_TX;
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            return new HeaderHolder(inflater.inflate(R.layout.item_day_header, parent, false));
        }
        return new TxHolder(inflater.inflate(R.layout.item_transaction, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object item = items.get(position);
        if (holder instanceof HeaderHolder) {
            bindHeader((HeaderHolder) holder, (DayHeader) item);
        } else {
            bindTx((TxHolder) holder, (TxRow) item);
        }
    }

    private void bindHeader(HeaderHolder holder, DayHeader header) {
        Context context = holder.itemView.getContext();
        // 现在列表会一直往下翻历史，跨年时日期头必须带年份，否则"12月05日"会有歧义
        java.util.Calendar day = java.util.Calendar.getInstance();
        day.setTimeInMillis(header.day);
        boolean otherYear = day.get(java.util.Calendar.YEAR)
                != java.util.Calendar.getInstance().get(java.util.Calendar.YEAR);
        String label = L10n.dayHeader(header.day, otherYear);
        if (header.day == Period.dayStart(System.currentTimeMillis())) {
            label = L10n.fmt(R.string.today_prefix, label);
        }
        holder.dateLabel.setText(label);
        // 未来日期（按天比较，当天不算）的日期头压暗，和已发生的流水区分开；点击等交互不受影响
        holder.dateLabel.setTextColor(ContextCompat.getColor(context,
                header.day > todayStart ? R.color.text_hint : R.color.text_secondary));

        long expense = 0;
        long income = 0;
        for (TxRow row : header.rows) {
            if ("expense".equals(row.tx.type)) {
                expense += row.tx.baseAmount;
            } else if ("income".equals(row.tx.type)) {
                income += row.tx.baseAmount;
            }
        }
        StringBuilder builder = new StringBuilder();
        if (expense > 0) {
            builder.append(L10n.fmt(R.string.day_expense_prefix,
                    hideAmounts ? "****" : Money.format(expense, currency)));
        }
        if (income > 0) {
            if (builder.length() > 0) {
                builder.append("   ");
            }
            builder.append(L10n.fmt(R.string.day_income_prefix,
                    hideAmounts ? "****" : Money.format(income, currency)));
        }
        holder.dayTotal.setText(builder.toString());
        holder.dayTotal.setTextColor(ContextCompat.getColor(context, R.color.text_hint));
    }

    private void bindTx(TxHolder holder, TxRow row) {
        Context context = holder.itemView.getContext();
        String icon = row.categoryIcon;
        if (icon == null || icon.trim().isEmpty()) {
            icon = "transfer".equals(row.tx.type) ? "🔄" : "💸";
        }
        holder.icon.setText(icon);
        holder.icon.setBackground(UiKit.oval(UiKit.softColor(row.categoryParentId != null
                ? row.categoryParentId : row.tx.categoryId != null ? row.tx.categoryId : 0L)));

        holder.title.setText(row.displayTitle());

        // 小字换成备注：备注为空时退回账户（转账还带上转入账户）与标签，行内才不至于空一片
        StringBuilder subtitle = new StringBuilder();
        String note = row.tx.note == null ? "" : row.tx.note.trim();
        if (!note.isEmpty()) {
            subtitle.append(note);
        } else {
            if (row.accountName != null) {
                subtitle.append(row.accountName);
            }
            if ("transfer".equals(row.tx.type) && row.toAccountName != null) {
                subtitle.append(" → ").append(row.toAccountName);
            }
        }
        if (row.tagNames != null && !row.tagNames.trim().isEmpty()) {
            if (subtitle.length() > 0) {
                subtitle.append(" · ");
            }
            subtitle.append("#").append(row.tagNames.trim().replace(" ", " #"));
        }
        if (subtitle.length() == 0) {
            holder.subtitle.setVisibility(View.GONE);
        } else {
            holder.subtitle.setVisibility(View.VISIBLE);
            holder.subtitle.setText(subtitle.toString());
        }

        String txCurrency = row.tx.currency == null || row.tx.currency.isEmpty()
                ? currency : row.tx.currency;
        String amount = Money.signed(row.tx.amount, txCurrency, row.tx.type);
        holder.amount.setText(Money.mask(amount, hideAmounts));
        holder.amount.setTextColor(UiKit.amountColor(context, row.tx.type));
        holder.time.setText(hideAmounts ? "" : L10n.timeWithSeconds(row.tx.happenedAt));

        holder.check.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        holder.check.setChecked(selected.contains(row.tx.id));

        // 未来流水整行压暗：只是视觉区分，点击、长按、批量选择都照常。
        // 注意压在子 View 上而不是整行：RecyclerView 的增删改动画会把 itemView 的
        // alpha 从 0 拉到 1，压整行会被动画覆盖掉（刚新增的未来流水就会恢复成全亮）。
        dimChildren(holder.itemView, Period.dayStart(row.tx.happenedAt) > todayStart);

        holder.itemView.setOnClickListener(v -> {
            if (selectionMode) {
                toggle(row.tx.id);
            } else if (listener != null) {
                listener.onTxClick(row);
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (listener != null) {
                listener.onTxLongClick(row);
                return true;
            }
            return false;
        });
    }

    /** 整行压暗：只改子 View 的 alpha，躲开 RecyclerView 对 itemView 的动画 */
    private void dimChildren(View itemView, boolean dim) {
        // 清掉可能被动画留下的整行 alpha，避免叠加成双重变淡
        itemView.setAlpha(1f);
        if (!(itemView instanceof android.view.ViewGroup)) {
            return;
        }
        android.view.ViewGroup group = (android.view.ViewGroup) itemView;
        for (int i = 0; i < group.getChildCount(); i++) {
            group.getChildAt(i).setAlpha(dim ? 0.45f : 1f);
        }
    }

    private static class DayHeader {

        final long day;

        final List<TxRow> rows;

        DayHeader(long day, List<TxRow> rows) {
            this.day = day;
            this.rows = rows;
        }
    }

    static class HeaderHolder extends RecyclerView.ViewHolder {

        final TextView dateLabel;

        final TextView dayTotal;

        HeaderHolder(@NonNull View itemView) {
            super(itemView);
            dateLabel = itemView.findViewById(R.id.dateLabel);
            dayTotal = itemView.findViewById(R.id.dayTotal);
        }
    }

    static class TxHolder extends RecyclerView.ViewHolder {

        final TextView icon;

        final TextView title;

        final TextView subtitle;

        final TextView amount;

        final TextView time;

        final CheckBox check;

        TxHolder(@NonNull View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.icon);
            title = itemView.findViewById(R.id.title);
            subtitle = itemView.findViewById(R.id.subtitle);
            amount = itemView.findViewById(R.id.amount);
            time = itemView.findViewById(R.id.time);
            check = itemView.findViewById(R.id.check);
        }
    }
}