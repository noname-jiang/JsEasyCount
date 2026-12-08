/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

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
import com.jseasycount.domain.Period;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.widget.MaxHeightScrollView;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 一句话记账弹窗：边输入边自动解析，结果卡随时可改，随时点「记账」。
 *
 * <p>输入停顿一小会儿就把这句话送去后台解析，不需要手动点解析；
 * 「记账」按钮任何时候都能点：已经解析好的直接落库，还没解析完的就等这一轮解析回来再落库，
 * 解析和写入都在后台线程完成。无论成功还是失败，最后都用一条 Toast 回报。</p>
 *
 * <p>原文始终作为备注写入。</p>
 */
public final class QuickRecordDialog {

    private QuickRecordDialog() {
    }

    public static void show(Activity activity, Runnable onSaved) {
        show(activity, onSaved, null);
    }

    /**
     * @param onSaved  保存成功后的回调，可为 null
     * @param onDismiss 弹窗收起时的回调（保存成功与取消都会走到），可为 null。
     *                  独立入口的透明页靠它退出，用完不必再访问界面。
     */
    public static void show(Activity activity, Runnable onSaved, Runnable onDismiss) {
        if (!AiSettingsActivity.ensure(activity)) {
            if (onDismiss != null) {
                onDismiss.run();
            }
            return;
        }
        new Panel(activity, onSaved, onDismiss).show();
    }

    /** 一次弹窗的全部状态：输入监听、在途解析、保存进度都收在这里，避免回调里到处传变量。 */
    private static final class Panel {

        /** 输入停顿多久开始自动解析：太短会边打字边发请求，太长会显得迟钝 */
        private static final long PARSE_DEBOUNCE_MS = 700L;

        /** 一两个字就发请求没意义，至少两个字符才开始自动解析 */
        private static final int MIN_AUTO_PARSE_LENGTH = 2;

        private final Activity activity;

        private final Runnable onSaved;

        /** 弹窗收起后回调一次，供独立入口的透明页退出 */
        private final Runnable onDismiss;

        private final QuickRecordService service;

        private final Handler handler = AppExecutors.get().mainHandler();

        private EditText input;

        private TextView status;

        private LinearLayout resultCard;

        private TextView valueLedger;

        private TextView valueCategory;

        private TextView valueAmount;

        private TextView valueDate;

        private TextView valueTime;

        private MaxHeightScrollView scroll;

        private AlertDialog dialog;

        /** 当前解析结果；null 表示这句话还没解析出东西 */
        private QuickRecordService.Draft draft;

        /** 结果对应的原文，输入一改就作废，避免拿旧结果入账 */
        private String draftFor = "";

        /** 每发起一轮解析 +1，回来的旧结果凭 token 丢弃 */
        private long parseToken;

        private boolean parsing;

        private boolean saving;

        /** 解析途中点了「记账」：这一轮解析回来就直接落库，不再重复请求模型 */
        private boolean commitPending;

        private boolean dismissed;

        /** onDismiss 只回调一次：保存成功会先 dismiss 再走回调，取消也走同一处 */
        private boolean dismissNotified;

        /** 防抖后的自动解析入口，输入变化时先 remove 再重新 post */
        private final Runnable autoParse = () -> {
            String sentence = sentence();
            if (sentence.length() >= MIN_AUTO_PARSE_LENGTH && !sentence.equals(draftFor)) {
                parse(sentence, false);
            }
        };

        Panel(Activity activity, Runnable onSaved, Runnable onDismiss) {
            this.activity = activity;
            this.onSaved = onSaved;
            this.onDismiss = onDismiss;
            this.service = new QuickRecordService(activity);
        }

        void show() {
            View content = LayoutInflater.from(activity).inflate(R.layout.dialog_quick_record, null);
            input = content.findViewById(R.id.inputSentence);
            status = content.findViewById(R.id.statusText);
            resultCard = content.findViewById(R.id.resultCard);
            valueLedger = content.findViewById(R.id.valueLedger);
            valueCategory = content.findViewById(R.id.valueCategory);
            valueAmount = content.findViewById(R.id.valueAmount);
            valueDate = content.findViewById(R.id.valueDate);
            valueTime = content.findViewById(R.id.valueTime);
            scroll = content.findViewById(R.id.dialogScroll);

            // 内容最多占屏幕高度的 45%，超出就在弹窗内部滚动，输入法弹出时也不会把结果卡挤掉
            int maxHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.45f);
            if (scroll != null) {
                scroll.setMaxHeightPx(maxHeight);
            }

            dialog = new MaterialAlertDialogBuilder(activity)
                    .setView(content)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.quick_record_confirm, null)
                    .create();
            if (activity instanceof QuickRecordActivity) {
                // 独立入口后面就是桌面：再去压一层 60% 的黑色 dim，看起来就变成黑底了
                dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                dialog.getWindow().setDimAmount(0f);
            }
            dialog.setOnDismissListener(d -> {
                dismissed = true;
                handler.removeCallbacks(autoParse);
                if (!dismissNotified) {
                    dismissNotified = true;
                    if (onDismiss != null) {
                        onDismiss.run();
                    }
                }
            });
            dialog.show();

            // 打开就把光标放进输入框并拉起键盘，少一次点击
            input.requestFocus();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(
                        WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }

            input.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    // 正在落库时输入框已禁用，这里再兜一层，避免旧原文被改动
                    if (saving) {
                        return;
                    }
                    handler.removeCallbacks(autoParse);
                    invalidateDraft();
                    String sentence = s.toString().trim();
                    if (sentence.isEmpty()) {
                        setStatus(L10n.s(R.string.quick_record_note), false);
                        return;
                    }
                    handler.postDelayed(autoParse, PARSE_DEBOUNCE_MS);
                }
            });

            bindRows(content);

            // 「记账」按钮不再等解析，任何时候点了都能走
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> commit());

            render();
        }

        // ---- 主流程 ----

        /** 发起一轮解析：输入停顿后的自动解析，或用户点「记账」时的补解析 */
        private void parse(String sentence, boolean notifyFailure) {
            final long token = ++parseToken;
            parsing = true;
            setStatus(L10n.s(commitPending ? R.string.quick_record_saving
                    : R.string.quick_record_parsing), false);
            AppExecutors.get().disk().execute(() -> {
                QuickRecordService.Draft parsed = null;
                String error = null;
                try {
                    parsed = service.parse(sentence);
                } catch (AiClient.AiException e) {
                    error = "AI_PARSE_FAILED".equals(e.getMessage())
                            ? L10n.s(R.string.quick_record_failed) : e.getMessage();
                } catch (Exception e) {
                    error = e.getMessage();
                }
                final QuickRecordService.Draft result = parsed;
                final String message = error == null || error.trim().isEmpty()
                        ? L10n.s(R.string.quick_record_failed) : error;
                handler.post(() -> onParsed(token, sentence, result, message, notifyFailure));
            });
        }

        private void onParsed(long token, String sentence, QuickRecordService.Draft result,
                              String message, boolean notifyFailure) {
            if (dismissed || token != parseToken) {
                // 弹出已被关掉，或者用户又改了输入，这轮结果直接作废
                return;
            }
            parsing = false;
            if (result == null) {
                if (notifyFailure || commitPending) {
                    fail(message);
                } else {
                    setStatus(message, true);
                    render();
                }
                return;
            }
            draft = result;
            draftFor = sentence;
            setStatus(L10n.s(commitPending ? R.string.quick_record_saving
                    : R.string.quick_record_note), false);
            render();
            if (commitPending) {
                commitPending = false;
                save(result, sentence);
            }
        }

        /** 点「记账」：有结果就直接存，没结果就在后台解析完再存 */
        private void commit() {
            if (saving) {
                return;
            }
            String sentence = sentence();
            if (sentence.isEmpty()) {
                toast(L10n.s(R.string.quick_record_empty));
                return;
            }
            handler.removeCallbacks(autoParse);
            saving = true;
            // 落库期间锁住输入，避免保存的和界面上的不是同一句话
            input.setEnabled(false);
            setStatus(L10n.s(R.string.quick_record_saving), false);
            if (parsing) {
                // 正在解析的这句话就是用户要记的，等它回来直接入账
                commitPending = true;
                return;
            }
            if (draft != null && sentence.equals(draftFor)) {
                save(draft, sentence);
                return;
            }
            commitPending = true;
            parse(sentence, true);
        }

        private void save(QuickRecordService.Draft target, String sentence) {
            if (target.amountCents <= 0) {
                fail(L10n.s(R.string.quick_record_no_amount));
                return;
            }
            if (target.categoryId == null) {
                fail(L10n.s(R.string.select_category));
                return;
            }
            if (!sentence.isEmpty()) {
                target.note = sentence;
            }
            final QuickRecordService.Draft saved = target;
            AppExecutors.get().disk().execute(() -> {
                boolean ok = true;
                try {
                    service.save(saved, new ArrayList<>());
                } catch (Exception e) {
                    ok = false;
                }
                final boolean success = ok;
                handler.post(() -> {
                    saving = false;
                    if (!success) {
                        fail(L10n.s(R.string.quick_record_save_failed));
                        return;
                    }
                    UiState.bumpData();
                    toast(summary(saved));
                    if (onSaved != null) {
                        onSaved.run();
                    }
                    dismiss();
                });
            });
        }

        /** 解析失败或保存失败：状态行标红、解锁输入，再补一条 Toast */
        private void fail(String message) {
            saving = false;
            commitPending = false;
            if (dismissed || activity.isFinishing()) {
                toast(message);
                return;
            }
            setStatus(message, true);
            input.setEnabled(true);
            input.requestFocus();
            toast(message);
        }

        // ---- 展示 ----

        private void render() {
            if (draft == null) {
                resultCard.setVisibility(View.GONE);
                return;
            }
            boolean wasHidden = resultCard.getVisibility() != View.VISIBLE;
            resultCard.setVisibility(View.VISIBLE);
            valueLedger.setText(draft.ledgerName.isEmpty() ? "—" : draft.ledgerName);
            valueCategory.setText(draft.categoryName.isEmpty() ? "—" : draft.categoryName);
            valueAmount.setText(Money.signed(draft.amountCents, draft.currency, draft.type));
            valueAmount.setTextColor(activity.getColor("income".equals(draft.type)
                    ? R.color.income : R.color.expense));
            valueDate.setText(L10n.monthDay(draft.happenedAt));
            valueTime.setText(L10n.timeWithSeconds(draft.happenedAt));
            if (wasHidden && scroll != null) {
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            }
        }

        private void invalidateDraft() {
            draft = null;
            draftFor = "";
            parsing = false;
            parseToken++;
            render();
        }

        private void bindRows(View content) {
            content.findViewById(R.id.rowLedger).setOnClickListener(v -> {
                QuickRecordService.Draft current = currentDraft();
                if (current == null) {
                    return;
                }
                AppExecutors.get().query().execute(() -> {
                    List<Ledger> ledgers = new LedgerRepository().all();
                    AppExecutors.get().mainHandler().post(() -> {
                        if (dismissed || ledgers.isEmpty()) {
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
                                    current.ledgerId = picked.id;
                                    current.ledgerName = picked.name;
                                    current.currency = picked.currency;
                                    render();
                                })
                                .show();
                    });
                });
            });

            content.findViewById(R.id.rowCategory).setOnClickListener(v -> {
                QuickRecordService.Draft current = currentDraft();
                if (current == null) {
                    return;
                }
                AppExecutors.get().query().execute(() -> {
                    CategoryRepository repo = new CategoryRepository();
                    List<Category> all = repo.byKind(current.type);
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
                                current.categoryId = picked.id;
                                current.categoryName = picked.name;
                                render();
                            })
                            .show());
                });
            });

            // 金额、日期、时间三行都能直接点开改，改完立刻回填
            content.findViewById(R.id.rowAmount).setOnClickListener(v -> {
                QuickRecordService.Draft current = currentDraft();
                if (current == null) {
                    return;
                }
                EditText edit = new EditText(activity);
                edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                        | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
                edit.setText(Money.plain(current.amountCents));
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
                                current.amountCents = cents;
                                render();
                            }
                        })
                        .show();
            });

            content.findViewById(R.id.rowDate).setOnClickListener(v -> {
                QuickRecordService.Draft current = currentDraft();
                if (current == null) {
                    return;
                }
                Calendar base = Calendar.getInstance();
                base.setTimeInMillis(current.happenedAt);
                new DatePickerDialog(activity, (picker, year, month, day) -> {
                    Calendar next = Calendar.getInstance();
                    next.setTimeInMillis(current.happenedAt);
                    next.set(Calendar.YEAR, year);
                    next.set(Calendar.MONTH, month);
                    next.set(Calendar.DAY_OF_MONTH, day);
                    current.happenedAt = next.getTimeInMillis();
                    render();
                }, base.get(Calendar.YEAR), base.get(Calendar.MONTH),
                        base.get(Calendar.DAY_OF_MONTH)).show();
            });

            content.findViewById(R.id.rowTime).setOnClickListener(v -> {
                QuickRecordService.Draft current = currentDraft();
                if (current == null) {
                    return;
                }
                Calendar base = Calendar.getInstance();
                base.setTimeInMillis(current.happenedAt);
                new TimePickerDialog(activity, (picker, hour, minute) -> {
                    Calendar next = Calendar.getInstance();
                    next.setTimeInMillis(current.happenedAt);
                    next.set(Calendar.HOUR_OF_DAY, hour);
                    next.set(Calendar.MINUTE, minute);
                    current.happenedAt = next.getTimeInMillis();
                    render();
                }, base.get(Calendar.HOUR_OF_DAY), base.get(Calendar.MINUTE),
                        android.text.format.DateFormat.is24HourFormat(activity)).show();
            });
        }

        private QuickRecordService.Draft currentDraft() {
            return saving ? null : draft;
        }

        // ---- 小工具 ----

        private String sentence() {
            return input == null ? "" : input.getText().toString().trim();
        }

        private void setStatus(String text, boolean error) {
            status.setTextColor(activity.getColor(error ? R.color.expense : R.color.text_hint));
            status.setText(text);
        }

        /** 一句话回报：已记账：-¥35.00 · 午餐 · 日常账本（不是今天会带上日期） */
        private String summary(QuickRecordService.Draft saved) {
            StringBuilder detail = new StringBuilder();
            if (Period.dayStart(saved.happenedAt) != Period.dayStart(System.currentTimeMillis())) {
                detail.append(L10n.monthDay(saved.happenedAt)).append(" · ");
            }
            detail.append(Money.signed(saved.amountCents, saved.currency, saved.type));
            if (!saved.categoryName.isEmpty()) {
                detail.append(" · ").append(saved.categoryName);
            }
            if (!saved.ledgerName.isEmpty()) {
                detail.append(" · ").append(saved.ledgerName);
            }
            return L10n.fmt(R.string.quick_record_toast_done, detail.toString());
        }

        private void toast(String message) {
            if (message == null || message.isEmpty()) {
                return;
            }
            UiKit.toast(activity, message);
        }

        private void dismiss() {
            dismissed = true;
            handler.removeCallbacks(autoParse);
            if (dialog != null && dialog.isShowing()) {
                dialog.dismiss();
            }
        }
    }
}
