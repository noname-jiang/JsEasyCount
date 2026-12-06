/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.category;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.jseasycount.R;
import com.jseasycount.util.L10n;
import com.jseasycount.data.entity.Category;
import com.jseasycount.ui.UiKit;

import java.util.ArrayList;
import java.util.List;

/** 分类管理列表：父分类可展开，展开后插入子分类与「添加子分类」。 */
public class CategoryAdapter extends RecyclerView.Adapter<CategoryAdapter.Holder> {

    public interface Listener {
        void onParentClick(Category category);

        void onChildClick(Category category);

        void onAddChild(Category parent);

        void onLongClick(Category category);
    }

    /** 列表里的一行：分类本体，或「添加子分类」占位。 */
    public static class Row {

        public final Category category;

        public final boolean child;

        public final boolean addChild;

        public final int childCount;

        public final int txCount;

        /** 仅父分类有意义：子分类是否已展开 */
        public final boolean expanded;

        private Row(Category category, boolean child, boolean addChild, int childCount, int txCount,
                    boolean expanded) {
            this.category = category;
            this.child = child;
            this.addChild = addChild;
            this.childCount = childCount;
            this.txCount = txCount;
            this.expanded = expanded;
        }

        public static Row parent(Category category, int childCount, int txCount, boolean expanded) {
            return new Row(category, false, false, childCount, txCount, expanded);
        }

        public static Row child(Category category, int txCount) {
            return new Row(category, true, false, 0, txCount, false);
        }

        public static Row addChild(Category parent) {
            return new Row(parent, false, true, 0, 0, false);
        }
    }

    private final List<Row> items = new ArrayList<>();

    private final Listener listener;

    public CategoryAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<Row> rows) {
        items.clear();
        if (rows != null) {
            items.addAll(rows);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_category_row, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Row row = items.get(position);
        Context context = holder.itemView.getContext();
        Category category = row.category;

        int indent = row.child ? 34 : 0;
        holder.itemView.setPadding(UiKit.dp(context, 12 + indent), holder.itemView.getPaddingTop(),
                holder.itemView.getPaddingRight(), holder.itemView.getPaddingBottom());

        if (row.addChild) {
            holder.icon.setText("＋");
            holder.icon.setTextColor(context.getColor(R.color.text_hint));
            holder.icon.setBackground(null);
            holder.title.setText(L10n.s(R.string.add_child));
            holder.title.setTextColor(context.getColor(R.color.text_hint));
            holder.subtitle.setVisibility(View.GONE);
            holder.chevron.setVisibility(View.GONE);
            holder.addChild.setVisibility(View.GONE);
        } else {
            String icon = category.icon == null || category.icon.trim().isEmpty()
                    ? (category.isParent() ? "📁" : "🏷") : category.icon;
            holder.icon.setText(icon);
            holder.icon.setTextColor(context.getColor(R.color.text_primary));
            holder.icon.setBackground(UiKit.oval(UiKit.softColor(category.id)));
            holder.title.setText(category.name);
            holder.title.setTextColor(context.getColor(R.color.text_primary));

            String subtitle;
            if (row.child) {
                subtitle = row.txCount > 0 ? L10n.fmt(R.string.tx_count, row.txCount) : "";
            } else if (row.childCount > 0) {
                subtitle = row.txCount > 0
                        ? L10n.fmt(R.string.subcategory_and_tx, row.childCount, row.txCount)
                        : L10n.fmt(R.string.subcategory_count, row.childCount);
            } else {
                subtitle = row.txCount > 0
                        ? L10n.fmt(R.string.tx_count, row.txCount)
                        : L10n.s(R.string.no_subcategories);
            }
            if (subtitle.isEmpty()) {
                holder.subtitle.setVisibility(View.GONE);
            } else {
                holder.subtitle.setText(subtitle);
                holder.subtitle.setVisibility(View.VISIBLE);
            }
            holder.chevron.setVisibility(row.child || row.childCount == 0 ? View.GONE : View.VISIBLE);
            // 展开后箭头由「›」转成「⌄」，一眼能看出这组子分类是开着的
            holder.chevron.setRotation(row.expanded ? 90f : 0f);
            // 父分类：行首加号可直接新建子分类，无需先展开
            holder.addChild.setVisibility(row.child ? View.GONE : View.VISIBLE);
            holder.addChild.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onAddChild(category);
                }
            });
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener == null) {
                return;
            }
            if (row.addChild) {
                listener.onAddChild(category);
            } else if (row.child) {
                listener.onChildClick(category);
            } else {
                listener.onParentClick(category);
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (listener != null && !row.addChild) {
                listener.onLongClick(category);
                return true;
            }
            return false;
        });
    }

    static class Holder extends RecyclerView.ViewHolder {

        final ImageView addChild;

        final TextView icon;

        final TextView title;

        final TextView subtitle;

        final ImageView chevron;

        Holder(@NonNull View itemView) {
            super(itemView);
            addChild = itemView.findViewById(R.id.addChild);
            icon = itemView.findViewById(R.id.icon);
            title = itemView.findViewById(R.id.title);
            subtitle = itemView.findViewById(R.id.subtitle);
            chevron = itemView.findViewById(R.id.chevron);
        }
    }
}
