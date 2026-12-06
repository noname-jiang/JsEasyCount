/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.tag;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.jseasycount.R;
import com.jseasycount.util.L10n;
import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.repo.TagRepository;
import com.jseasycount.databinding.ActivityTagManageBinding;
import com.jseasycount.databinding.DialogTagEditBinding;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.AppExecutors;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 标签管理：列表展示使用次数，支持新建、改名换色、删除与查看明细。 */
public class TagManageActivity extends BaseActivity {

    private ActivityTagManageBinding binding;

    private final TagRepository repo = new TagRepository();

    private final List<Tag> tags = new ArrayList<>();

    private final Map<Long, Integer> counts = new HashMap<>();

    private Adapter adapter;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityTagManageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnAdd.setOnClickListener(v -> showTagEditor(this, null, null));

        adapter = new Adapter();
        binding.list.setLayoutManager(new LinearLayoutManager(this));
        binding.list.setAdapter(adapter);

        repo.observeAll().observe(this, list -> {
            tags.clear();
            if (list != null) {
                tags.addAll(list);
            }
            adapter.notifyDataSetChanged();
            updateEmpty();
        });
        repo.observeCounts().observe(this, map -> {
            counts.clear();
            if (map != null) {
                counts.putAll(map);
            }
            adapter.notifyDataSetChanged();
        });
    }

    private void updateEmpty() {
        boolean empty = tags.isEmpty();
        binding.empty.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.list.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private int countOf(long tagId) {
        Integer value = counts.get(tagId);
        return value == null ? 0 : value;
    }

    private void openDetail(Tag tag) {
        Intent intent = new Intent(this, TagDetailActivity.class);
        intent.putExtra("tagId", tag.id);
        startActivity(intent);
    }

    private void confirmDelete(Tag tag) {
        int used = countOf(tag.id);
        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.fmt(R.string.delete_tag_named, tag.name))
                .setMessage(used > 0
                        ? L10n.fmt(R.string.delete_tag_used, used)
                        : L10n.s(R.string.delete_tag_unused))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) ->
                        AppExecutors.get().disk().execute(() -> {
                            repo.delete(tag);
                            AppExecutors.get().mainHandler().post(UiState::bumpData);
                        }))
                .show();
    }

    private void showActions(Tag tag) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(tag.name)
                .setItems(new String[]{L10n.s(R.string.view_records), L10n.s(R.string.edit_name_color), L10n.s(R.string.delete)}, (dialog, which) -> {
                    if (which == 0) {
                        openDetail(tag);
                    } else if (which == 1) {
                        showTagEditor(this, tag, null);
                    } else {
                        confirmDelete(tag);
                    }
                })
                .show();
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_tag_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Tag tag = tags.get(position);
            holder.dot.setBackground(UiKit.oval(tag.color));
            holder.title.setText(tag.name);
            int used = countOf(tag.id);
            holder.subtitle.setText(used > 0 ? L10n.fmt(R.string.tx_count, used) : L10n.s(R.string.unused));
            holder.itemView.setOnClickListener(v -> openDetail(tag));
            holder.itemView.setOnLongClickListener(v -> {
                showActions(tag);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return tags.size();
        }

        class Holder extends RecyclerView.ViewHolder {

            final View dot;

            final TextView title;

            final TextView subtitle;

            Holder(@NonNull View itemView) {
                super(itemView);
                dot = itemView.findViewById(R.id.dot);
                title = itemView.findViewById(R.id.title);
                subtitle = itemView.findViewById(R.id.subtitle);
            }
        }
    }

    /** 新建/编辑标签：名称 + 8 色可选 */
    private static void showTagEditor(Context context, @Nullable Tag existing, Runnable onSaved) {
        DialogTagEditBinding binding = DialogTagEditBinding.inflate(LayoutInflater.from(context));
        TagRepository repo = new TagRepository();

        if (existing != null) {
            binding.nameInput.setText(existing.name);
            binding.nameInput.setSelection(existing.name.length());
        }
        int[] selected = {existing != null ? existing.color : TagRepository.COLORS[0]};

        // 8 个色点分两行（每行 4 个）居中排布，保证小屏也能完整显示
        LinearLayout colorRow = binding.colorRow;
        int size = UiKit.dp(context, 36);
        int margin = UiKit.dp(context, 5);
        List<View> chips = new ArrayList<>();
        for (int row = 0; row < 2; row++) {
            LinearLayout line = new LinearLayout(context);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_HORIZONTAL);
            line.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            for (int col = 0; col < 4; col++) {
                int color = TagRepository.COLORS[row * 4 + col];
                View dot = new View(context);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
                params.setMargins(margin, margin, margin, margin);
                dot.setLayoutParams(params);
                dot.setBackground(UiKit.oval(color));
                dot.setOnClickListener(v -> {
                    selected[0] = color;
                    paintTagColor(chips, selected[0], context);
                });
                line.addView(dot);
                chips.add(dot);
            }
            colorRow.addView(line);
        }
        paintTagColor(chips, selected[0], context);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(existing == null ? L10n.s(R.string.new_tag) : L10n.s(R.string.edit_tag))
                .setView(binding.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = binding.nameInput.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(context, L10n.s(R.string.name_required), Toast.LENGTH_SHORT).show();
                return;
            }
            AppExecutors.get().disk().execute(() -> {
                if (existing == null) {
                    repo.create(name);
                } else {
                    existing.name = name;
                    existing.color = selected[0];
                    repo.update(existing);
                }
                AppExecutors.get().mainHandler().post(() -> {
                    UiState.bumpData();
                    if (onSaved != null) {
                        onSaved.run();
                    }
                    dialog.dismiss();
                });
            });
        });
    }

    private static void paintTagColor(List<View> chips, int selected, Context context) {
        for (int i = 0; i < chips.size(); i++) {
            GradientDrawable drawable = new GradientDrawable();
            drawable.setShape(GradientDrawable.OVAL);
            drawable.setColor(TagRepository.COLORS[i]);
            if (TagRepository.COLORS[i] == selected) {
                drawable.setStroke(UiKit.dp(context, 3), context.getColor(R.color.text_primary));
            }
            chips.get(i).setBackground(drawable);
        }
    }
}