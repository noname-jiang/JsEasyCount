/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.jseasycount.R;
import com.jseasycount.ai.AiClient;
import com.jseasycount.ai.QuickRecordService;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.domain.Money;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.widget.MaxHeightScrollView;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 一句话记账弹窗：输入 → 解析 → 展示账本/分类/金额 → 确认记账。
 * 原文始终作为备注写入。
 */
public final class QuickRecordDialog {

    private QuickRecordDialog() {
    }

    public static void show(Activity activity, Runnable onSaved) {
        if (!AiSettingsActivity.ensure(activity)) {
            return;
        }
        View content = LayoutInflater.from(activity).inflate(R.layout.dialog_quick_record, null);
        EditText input = content.findViewById(R.id.inputSentence);
        TextView status = content.findViewById(R.id.statusText);
        TextView btnParse = content.findViewById(R.id.btnParse);
        LinearLayout resultCard = content.findViewById(R.id.resultCard);
        TextView valueLedger = content.findViewById(R.id.valueLedger);
        TextView valueCategory = content.findViewById(R.id.valueCategory);
        TextView valueAmount = content.findViewById(R.id.valueAmount);
        TextView valueDate = content.findViewById(R.id.valueDate);
        TextView valueTime = content.findViewById(R.id.valueTime);
        MaxHeightScrollView scroll = content.findViewById(R.id.dialogScroll);

        // 内容最多占屏幕高度的 45%，超出就在弹窗内部滚动，输入法弹出时也不会把结果卡挤掉
        int maxHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.45f);
        if (scroll != null) {
            scroll.setMaxHeightPx(maxHeight);
        }

        QuickRecordService service = new QuickRecordService(activity);
        QuickRecordService.Draft[] draftHolder = new QuickRecordService.Draft[1];

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.quick_record_confirm, null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);

        // 打开就把光标放进输入框并拉起键盘，少一次点击
        input.requestFocus();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        Runnable resetHint = () -> {
            status.setTextColor(activity.getColor(R.color.text_hint));
            status.setText(L10n.s(R.string.quick_record_note));
        };

        Runnable render = () -> {
            QuickRecordService.Draft draft = draftHolder[0];
            if (draft == null) {
                resultCard.setVisibility(View.GONE);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                return;
            }
            resultCard.setVisibility(View.VISIBLE);
            valueLedger.setText(draft.ledgerName.isEmpty() ? "—" : draft.ledgerName);
            valueCategory.setText(draft.categoryName.isEmpty() ? "—" : draft.categoryName);
            valueAmount.setText(("income".equals(draft.type) ? "+" : "-")
                    + Money.format(draft.amountCents, draft.currency));
            valueAmount.setTextColor(activity.getColor("income".equals(draft.type)
                    ? R.color.income : R.color.expense));
            valueDate.setText(L10n.monthDay(draft.happenedAt));
            valueTime.setText(L10n.timeWithSeconds(draft.happenedAt));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(draft.amountCents > 0);
            if (scroll != null) {
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            }
        };

        btnParse.setOnClickListener(v -> {
            String sentence = input.getText().toString().trim();
            if (TextUtils.isEmpty(sentence)) {
                status.setTextColor(activity.getColor(R.color.expense));
                status.setText(L10n.s(R.string.quick_record_failed));
                return;
            }
            // 解析时收起键盘并把焦点从输入框拿走，让结果卡完整露出来
            input.clearFocus();
            if (dialog.getWindow() != null) {
                // 窗口原本是 ALWAYS_VISIBLE，不清掉会立刻把键盘弹回来
                dialog.getWindow().setSoftInputMode(
                        WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
                                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
            // 焦点交给可聚焦的容器，输入法才会真正把连接断掉（只 clearFocus 不一定收）
            if (scroll != null) {
                scroll.setFocusableInTouchMode(true);
                scroll.requestFocus();
            }
            InputMethodManager imm = (InputMethodManager)
                    activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
                imm.hideSoftInputFromWindow(scroll == null
                        ? input.getWindowToken() : scroll.getWindowToken(), 0);
            }
            btnParse.setEnabled(false);
            status.setTextColor(activity.getColor(R.color.text_hint));
            status.setText(L10n.s(R.string.quick_record_parsing));
            AppExecutors.get().disk().execute(() -> {
                String error = null;
                QuickRecordService.Draft draft = null;
                try {
                    draft = service.parse(sentence);
                } catch (AiClient.AiException e) {
                    error = "AI_PARSE_FAILED".equals(e.getMessage())
                            ? L10n.s(R.string.quick_record_failed) : e.getMessage();
                } catch (Exception e) {
                    error = e.getMessage();
                }
                final QuickRecordService.Draft parsed = draft;
                final String message = error;
                AppExecutors.get().mainHandler().post(() -> {
                    btnParse.setEnabled(true);
                    if (parsed == null) {
                        draftHolder[0] = null;
                        status.setTextColor(activity.getColor(R.color.expense));
                        status.setText(message == null ? L10n.s(R.string.quick_record_failed) : message);
                        render.run();
                        return;
                    }
                    draftHolder[0] = parsed;
                    resetHint.run();
                    render.run();
                });
            });
        });

        content.findViewById(R.id.rowLedger).setOnClickListener(v -> {
            QuickRecordService.Draft draft = draftHolder[0];
            if (draft == null) {
                return;
            }
            AppExecutors.get().query().execute(() -> {
                List<Ledger> ledgers = new LedgerRepository().all();
                AppExecutors.get().mainHandler().post(() -> {
                    if (ledgers.isEmpty()) {
                        return;
                    }
                    String[] names = new String[ledgers.size()];
                    for (int i = 0; i < ledgers.size(); i++) {
                        names[i] = ledgers.get(i).name;
                    }
                    new MaterialAlertDialogBuilder(activity)
                            .setTitle(L10n.s(R.string.quick_record_pick_ledger))
                            .setItems(names, (d, which) -> {
                                Ledger picked = ledgers.get(which);
                                draft.ledgerId = picked.id;
                                draft.ledgerName = picked.name;
                                draft.currency = picked.currency;
                                render.run();
                            })
                            .show();
                });
            });
        });

        content.findViewById(R.id.rowCategory).setOnClickListener(v -> {
            QuickRecordService.Draft draft = draftHolder[0];
            if (draft == null) {
                return;
            }
            AppExecutors.get().query().execute(() -> {
                CategoryRepository repo = new CategoryRepository();
                List<Category> all = repo.byKind(draft.type);
                List<String> labels = new ArrayList<>();
                List<Category> items = new ArrayList<>();
                String parent = "";
                for (Category category : all) {
                    if (category.parentId == null) {
                        parent = category.name;
                        labels.add(category.name);
                    } else {
                        labels.add("    " + parent + " / " + category.name);
                    }
                    items.add(category);
                }
                AppExecutors.get().mainHandler().post(() -> new MaterialAlertDialogBuilder(activity)
                        .setTitle(L10n.s(R.string.quick_record_pick_category))
                        .setItems(labels.toArray(new String[0]), (d, which) -> {
                            Category picked = items.get(which);
                            draft.categoryId = picked.id;
                            draft.categoryName = picked.name;
                            render.run();
                        })
                        .show());
            });
        });

        // 金额、日期、时间三行都能直接点开改，改完立刻回填
        content.findViewById(R.id.rowAmount).setOnClickListener(v -> {
            QuickRecordService.Draft draft = draftHolder[0];
            if (draft == null) {
                return;
            }
            EditText edit = new EditText(activity);
            edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                    | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
            edit.setText(Money.plain(draft.amountCents));
            edit.setSelection(edit.getText().length());
            edit.setPadding(UiKit.dp(activity, 8), UiKit.dp(activity, 8),
                    UiKit.dp(activity, 8), UiKit.dp(activity, 8));
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(L10n.s(R.string.quick_record_edit_amount))
                    .setView(edit)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.confirm, (d, which) -> {
                        long cents = Money.parse(edit.getText().toString());
                        if (cents > 0) {
                            draft.amountCents = cents;
                            render.run();
                        }
                    })
                    .show();
        });

        content.findViewById(R.id.rowDate).setOnClickListener(v -> {
            QuickRecordService.Draft draft = draftHolder[0];
            if (draft == null) {
                return;
            }
            Calendar base = Calendar.getInstance();
            base.setTimeInMillis(draft.happenedAt);
            new DatePickerDialog(activity, (picker, year, month, day) -> {
                Calendar next = Calendar.getInstance();
                next.setTimeInMillis(draft.happenedAt);
                next.set(Calendar.YEAR, year);
                next.set(Calendar.MONTH, month);
                next.set(Calendar.DAY_OF_MONTH, day);
                draft.happenedAt = next.getTimeInMillis();
                render.run();
            }, base.get(Calendar.YEAR), base.get(Calendar.MONTH),
                    base.get(Calendar.DAY_OF_MONTH)).show();
        });

        content.findViewById(R.id.rowTime).setOnClickListener(v -> {
            QuickRecordService.Draft draft = draftHolder[0];
            if (draft == null) {
                return;
            }
            Calendar base = Calendar.getInstance();
            base.setTimeInMillis(draft.happenedAt);
            new TimePickerDialog(activity, (picker, hour, minute) -> {
                Calendar next = Calendar.getInstance();
                next.setTimeInMillis(draft.happenedAt);
                next.set(Calendar.HOUR_OF_DAY, hour);
                next.set(Calendar.MINUTE, minute);
                draft.happenedAt = next.getTimeInMillis();
                render.run();
            }, base.get(Calendar.HOUR_OF_DAY), base.get(Calendar.MINUTE),
                    android.text.format.DateFormat.is24HourFormat(activity)).show();
        });

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            QuickRecordService.Draft draft = draftHolder[0];
            if (draft == null || draft.amountCents <= 0) {
                return;
            }
            if (draft.categoryId == null) {
                Toast.makeText(activity, L10n.s(R.string.select_category), Toast.LENGTH_SHORT).show();
                return;
            }
            String sentence = input.getText().toString().trim();
            if (!sentence.isEmpty()) {
                draft.note = sentence;
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            AppExecutors.get().disk().execute(() -> {
                service.save(draft, new ArrayList<>());
                AppExecutors.get().mainHandler().post(() -> {
                    UiState.bumpData();
                    Toast.makeText(activity, L10n.s(R.string.quick_record_done),
                            Toast.LENGTH_SHORT).show();
                    if (onSaved != null) {
                        onSaved.run();
                    }
                    dialog.dismiss();
                });
            });
        });
    }
}
