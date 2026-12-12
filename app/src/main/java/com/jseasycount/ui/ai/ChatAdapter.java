/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.jseasycount.R;
import com.jseasycount.ui.UiKit;

import java.util.ArrayList;
import java.util.List;

/** AI 对话气泡列表：用户靠右、助手靠左，最后一条可为「正在执行」占位。 */
public class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.VH> {

    public static final class Item {

        public final boolean user;

        public final String text;

        public final boolean pending;

        public Item(boolean user, String text, boolean pending) {
            this.user = user;
            this.text = text;
            this.pending = pending;
        }
    }

    private final List<Item> items = new ArrayList<>();

    public void add(Item item) {
        items.add(item);
        notifyItemInserted(items.size() - 1);
    }

    public void updateLast(Item item) {
        if (items.isEmpty()) {
            return;
        }
        items.set(items.size() - 1, item);
        notifyItemChanged(items.size() - 1);
    }

    public void removeLast() {
        if (items.isEmpty()) {
            return;
        }
        items.remove(items.size() - 1);
        notifyItemRemoved(items.size());
    }

    public int size() {
        return items.size();
    }

    public void clear() {
        items.clear();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_chat_message, parent, false);
        return new VH(view);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Item item = items.get(position);
        holder.bubble.setText(item.text);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) holder.bubble.getLayoutParams();
        params.gravity = item.user ? Gravity.END : Gravity.START;
        holder.bubble.setLayoutParams(params);
        holder.bubble.setBackgroundResource(item.user
                ? R.drawable.bg_bubble_user : R.drawable.bg_bubble_ai);
        holder.bubble.setTextColor(holder.itemView.getContext().getColor(
                item.pending ? R.color.text_hint : R.color.text_primary));
        holder.bubble.setTextSize(item.pending ? 13f : 14f);
        // 长按可选中复制；「正在执行」的占位不是正文，不参与选择
        holder.bubble.setTextIsSelectable(!item.pending);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {

        final TextView bubble;

        VH(@NonNull View itemView) {
            super(itemView);
            bubble = itemView.findViewById(R.id.bubble);
        }
    }
}
