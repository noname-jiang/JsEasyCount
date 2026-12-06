/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.record;

import com.jseasycount.R;
import com.jseasycount.util.L10n;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.repo.TagRepository;
import com.jseasycount.util.AppExecutors;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 标签选择弹窗：多选 + 就地新建。 */
public final class TagPickerDialog {

    public interface Listener {
        void onPicked(List<Long> tagIds, List<String> names);
    }

    private TagPickerDialog() {
    }

    public static void show(Context context, List<Long> selected, Listener listener) {
        AppExecutors.get().query().execute(() -> {
            List<Tag> tags = new TagRepository().all();
            String[] names = new String[tags.size()];
            boolean[] checked = new boolean[tags.size()];
            Set<Long> selectedSet = selected == null ? new LinkedHashSet<>()
                    : new LinkedHashSet<>(selected);
            for (int i = 0; i < tags.size(); i++) {
                names[i] = tags.get(i).name;
                checked[i] = selectedSet.contains(tags.get(i).id);
            }
            AppExecutors.get().mainHandler().post(() -> {
                MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context).setTitle(L10n.s(R.string.tags));
                if (tags.isEmpty()) {
                    builder.setMessage(L10n.s(R.string.tag_pick_empty));
                } else {
                    builder.setMultiChoiceItems(names, checked, (dialog, which, isChecked) -> {
                        if (isChecked) {
                            selectedSet.add(tags.get(which).id);
                        } else {
                            selectedSet.remove(tags.get(which).id);
                        }
                    });
                }
                builder.setNegativeButton(L10n.s(R.string.cancel), null)
                        .setNeutralButton(L10n.s(R.string.new_label), (dialog, which) -> create(context, listener, selectedSet))
                        .setPositiveButton(L10n.s(R.string.confirm), (dialog, which) -> {
                            List<Long> ids = new ArrayList<>(selectedSet);
                            List<String> picked = new ArrayList<>();
                            for (Tag tag : tags) {
                                if (selectedSet.contains(tag.id)) {
                                    picked.add(tag.name);
                                }
                            }
                            listener.onPicked(ids, picked);
                        })
                        .show();
            });
        });
    }

    private static void create(Context context, Listener listener, Set<Long> selectedSet) {
        EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(L10n.s(R.string.tag_name_hint));
        new MaterialAlertDialogBuilder(context)
                .setTitle(L10n.s(R.string.new_tag))
                .setView(input)
                .setNegativeButton(L10n.s(R.string.cancel), null)
                .setPositiveButton(L10n.s(R.string.create), (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        return;
                    }
                    AppExecutors.get().disk().execute(() -> {
                        long id = new TagRepository().create(name);
                        selectedSet.add(id);
                        AppExecutors.get().mainHandler().post(() -> show(context, new ArrayList<>(selectedSet),
                                listener));
                    });
                })
                .show();
    }
}
