/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.record;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.jseasycount.R;
import com.jseasycount.data.entity.Category;
import com.jseasycount.ui.UiKit;

import java.util.ArrayList;
import java.util.List;

/** 记账页分类网格。 */
public class CategoryGridAdapter extends RecyclerView.Adapter<CategoryGridAdapter.Holder> {

    private final List<Category> items = new ArrayList<>();

    private long selectedId = -1;

    public void submit(List<Category> categories) {
        items.clear();
        if (categories != null) {
            items.addAll(categories);
        }
        notifyDataSetChanged();
    }

    public void setSelected(long id) {
        selectedId = id;
        notifyDataSetChanged();
    }

    public Category selected() {
        for (Category category : items) {
            if (category.id == selectedId) {
                return category;
            }
        }
        return null;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_category, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Category category = items.get(position);
        holder.name.setText(category.name);
        holder.icon.setText(category.icon == null || category.icon.isEmpty() ? "▦" : category.icon);
        boolean selected = category.id == selectedId;
        holder.icon.setBackground(UiKit.oval(selected
                ? UiKit.softColor(category.id) : 0x00000000));
        holder.name.setTextColor(holder.itemView.getContext().getColor(
                selected ? R.color.text_primary : R.color.text_secondary));
        holder.name.setTypeface(null, selected ? android.graphics.Typeface.BOLD
                : android.graphics.Typeface.NORMAL);
        holder.itemView.setOnClickListener(v -> {
            selectedId = category.id;
            notifyDataSetChanged();
            if (listener != null) {
                listener.onPick(category);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public interface Listener {
        void onPick(Category category);
    }

    private Listener listener;

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    static class Holder extends RecyclerView.ViewHolder {

        final TextView icon;

        final TextView name;

        Holder(@NonNull View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.icon);
            name = itemView.findViewById(R.id.name);
        }
    }
}
