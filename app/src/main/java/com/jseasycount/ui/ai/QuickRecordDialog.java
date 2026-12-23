/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.jseasycount.R;
import com.jseasycount.ai.QuickRecordService;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.databinding.DialogQuickAmountBinding;
import com.jseasycount.domain.Currencies;
import com.jseasycount.domain.Money;
import com.jseasycount.domain.Period;
import com.jseasycount.ui.RecordNotice;
import com.jseasycount.ui.RecordNotify;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.currency.CurrencyPickerDialog;
import com.jseasycount.ui.record.CategoryPickerDialog;
import com.jseasycount.ui.record.TagPickerDialog;
import com.jseasycount.ui.widget.MaxHeightScrollView;
import com.jseasycount.ui.widget.TimeSecondPickerDialog;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 一句话记账 / 图片记账补记的弹窗。
 *
 * <p>两种用法：</p>
 * <ul>
 *   <li>{@link #show} 正常输入：只填一句话，点「记账」立刻收起弹窗，解析与落库交给
 *       {@link RecordRunner} 在后台跑，进度、成功、失败都走系统通知，不阻塞前台。
 *       也可以在弹窗里直接点任意胶囊手动填写，改过任何一项后点「记账」就按手填内容直接保存，
 *       不再发解析请求。</li>
 *   <li>{@link #showFix} 解析失败后从通知点回来：带着失败原因与原始内容——一句话记账保留原文可改，
 *       图片记账把当时那张图显示在弹窗顶部，照着补全金额与分类后点「记账」直接保存。</li>
 * </ul>
 */
public final class QuickRecordDialog {

    /** 当前显示的弹窗，onNewIntent 要换弹窗类型时先静默收掉它（不走 onDismiss 回调） */
    private static java.lang.ref.WeakReference<Panel> active;

    private QuickRecordDialog() {
    }

    /** 静默收起当前弹窗：用于同一入口页连续收到不同 intent（快捷方式 ↔ 失败通知）时切换内容 */
    public static void dismissActive() {
        Panel panel = active == null ? null : active.get();
        if (panel != null) {
            panel.closeSilently();
        }
    }

    public static void show(Activity activity, Runnable onSaved) {
        show(activity, onSaved, null);
    }

    /**
     * @param onSaved   保存成功后的回调，可为 null
     * @param onDismiss 弹窗收起时的回调（保存成功、直接提交后台或取消都会走到），可为 null。
     *                  独立入口的透明页靠它退出，用完不必再访问界面。
     */
    public static void show(Activity activity, Runnable onSaved, Runnable onDismiss) {
        if (!AiSettingsActivity.ensure(activity)) {
            if (onDismiss != null) {
                onDismiss.run();
            }
            return;
        }
        new Panel(activity, null, onSaved, onDismiss).show();
    }

    /**
     * 解析失败后的手动补全弹窗：不走在线配置检查（手动保存不需要模型）。
     *
     * @param fix       失败时落盘的上下文，含失败原因、原文 / 草稿与（图片记账时的）原图
     * @param onSaved   保存成功后的回调，可为 null
     * @param onDismiss 弹窗收起时的回调，可为 null
     */
    public static void showFix(Activity activity, RecordFix fix,
                               Runnable onSaved, Runnable onDismiss) {
        if (fix == null) {
            if (onDismiss != null) {
                onDismiss.run();
            }
            return;
        }
        new Panel(activity, fix, onSaved, onDismiss).show();
    }

    /** 一次弹窗的全部状态：手动填写、保存进度与失败清理都收在这里。 */
    private static final class Panel {

        private final Activity activity;

        private final Runnable onSaved;

        /** 弹窗收起后回调一次，供独立入口的透明页退出 */
        private final Runnable onDismiss;

        /** 非空表示这是解析失败后的补全弹窗 */
        private final RecordFix fix;

        private final boolean fixMode;

        /** 图片记账的补全弹窗：原图预览 + 无输入框 */
        private final boolean imageFix;

        private final QuickRecordService service;

        private final Handler handler = AppExecutors.get().mainHandler();

        private EditText input;

        private ImageView imagePreview;

        private Bitmap previewBitmap;

        private TextView status;

        private TextView chipAmount;

        private TextView chipLedger;

        private TextView chipCategory;

        private TextView chipTag;

        private TextView chipDate;

        private TextView chipTime;

        private MaxHeightScrollView scroll;

        private AlertDialog dialog;

        /** 当前展示的数据；没有解析结果时也保留一份默认值，保证胶囊位置和数量固定 */
        private QuickRecordService.Draft draft;

        /** 弹窗打开时的时间，用作还没解析出日期/时间时的占位 */
        private final long fallbackHappenedAt = System.currentTimeMillis();

        /** 默认账本，打开时先按它展示；解析出账本后以解析结果为准 */
        private long defaultLedgerId;

        private String defaultLedgerName = "";

        private String defaultCurrency = "CNY";

        /** 当前选中的标签 */
        private final List<Long> tagIds = new ArrayList<>();

        private final List<String> tagNames = new ArrayList<>();

        /** 手动模式：点「记账」直接按当前胶囊内容保存，不再发解析请求；补全弹窗恒为 true */
        private boolean manual;

        private boolean saving;

        private boolean dismissed;

        /** onDismiss 只回调一次：保存成功会先 dismiss 再走回调，取消也走同一处 */
        private boolean dismissNotified;

        Panel(Activity activity, RecordFix fix, Runnable onSaved, Runnable onDismiss) {
            this.activity = activity;
            this.fix = fix;
            this.fixMode = fix != null;
            this.imageFix = fixMode && RecordFix.KIND_IMAGE.equals(fix.kind);
            this.onSaved = onSaved;
            this.onDismiss = onDismiss;
            this.service = new QuickRecordService(activity);
        }

        void show() {
            View content = LayoutInflater.from(activity).inflate(R.layout.dialog_quick_record, null);
            input = content.findViewById(R.id.inputSentence);
            imagePreview = content.findViewById(R.id.imagePreview);
            status = content.findViewById(R.id.statusText);
            chipAmount = content.findViewById(R.id.chipAmount);
            chipLedger = content.findViewById(R.id.chipLedger);
            chipCategory = content.findViewById(R.id.chipCategory);
            chipTag = content.findViewById(R.id.chipTag);
            chipDate = content.findViewById(R.id.chipDate);
            chipTime = content.findViewById(R.id.chipTime);
            scroll = content.findViewById(R.id.dialogScroll);

            // 内容最多占屏幕高度的 45%，超出就在弹窗内部滚动（图片补全时也能滚到胶囊）
            int maxHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.45f);
            if (scroll != null) {
                scroll.setMaxHeightPx(maxHeight);
            }

            dialog = new AlertDialog.Builder(activity)
                    .setView(content)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.quick_record_confirm, null)
                    .create();
            if (activity instanceof QuickRecordActivity) {
                // 独立入口那一页自己已经铺了一层不透明暗底，弹窗再压一层 60% 的黑色 dim
                // 就成了"黑底上的黑底"，观感发闷；这里直接关掉
                dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                dialog.getWindow().setDimAmount(0f);
            }
            // 按返回键 / 点弹窗外取消：补全上下文（含失败时缓存的原图）一并清掉
            dialog.setOnCancelListener(d -> {
                if (fixMode) {
                    RecordFix.clear(activity);
                    RecordNotify.cancel(activity);
                }
            });
            dialog.setOnDismissListener(d -> {
                dismissed = true;
                if (active != null && active.get() == this) {
                    active = null;
                }
                if (previewBitmap != null && !previewBitmap.isRecycled()) {
                    previewBitmap.recycle();
                    previewBitmap = null;
                }
                if (!dismissNotified) {
                    dismissNotified = true;
                    if (onDismiss != null) {
                        onDismiss.run();
                    }
                }
            });
            active = new java.lang.ref.WeakReference<>(this);
            dialog.show();

            if (fixMode) {
                // 补全模式：一进来就是手动模式，点「记账」直接保存
                manual = true;
                if (imageFix) {
                    input.setVisibility(View.GONE);
                    showImagePreview();
                } else {
                    input.setText(fix.sentence == null ? "" : fix.sentence);
                    input.setSelection(input.getText().length());
                }
                seedDraft();
                setStatus(L10n.fmt(R.string.quick_record_fix_status,
                        fix.error == null ? "" : fix.error), true);
            } else {
                // 正常输入：打开就把光标放进输入框并拉起键盘，少一次点击
                input.requestFocus();
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setSoftInputMode(
                            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                }
                resetDraft();
                setStatus(L10n.s(R.string.quick_record_note), false);
            }
            render();

            // 「记账」按钮：正常输入时交给后台解析；手动填过 / 补全模式下直接保存
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> commit());
            // 「取消」：补全弹窗要清掉待补全上下文与失败通知，不走 OnCancel（按钮触发的是 dismiss）
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> cancel());

            // 胶囊始终显示，点哪一项都能就地修改；改过任意一项就进入手动模式
            chipAmount.setOnClickListener(v -> editAmount());
            chipLedger.setOnClickListener(v -> pickLedger());
            chipCategory.setOnClickListener(v -> pickCategory());
            chipTag.setOnClickListener(v -> pickTags());
            chipDate.setOnClickListener(v -> pickDate());
            chipTime.setOnClickListener(v -> pickTime());

            loadDefaultLedger();
        }

        // ---- 主流程 ----

        /** 点「记账」：正常输入交给后台解析；手动填过 / 补全模式直接保存当前胶囊内容 */
        private void commit() {
            if (saving) {
                return;
            }
            if (fixMode) {
                saving = true;
                setStatus(L10n.s(R.string.quick_record_saving), false);
                save(draft, noteForFix());
                return;
            }
            if (manual) {
                saving = true;
                setStatus(L10n.s(R.string.quick_record_saving), false);
                if (input != null) {
                    input.setEnabled(false);
                }
                save(draft, sentence());
                return;
            }
            String sentence = sentence();
            if (sentence.isEmpty()) {
                toast(L10n.s(R.string.quick_record_empty));
                return;
            }
            // 不等解析：先收起弹窗，解析与落库交给后台，进度和结果都走系统通知
            dismiss();
            RecordRunner.submitText(activity.getApplicationContext(), sentence);
        }

        private void save(QuickRecordService.Draft target, String note) {
            if (target == null) {
                fail(L10n.s(R.string.quick_record_save_failed));
                return;
            }
            if (target.amountCents <= 0) {
                fail(L10n.s(R.string.quick_record_no_amount));
                return;
            }
            if (target.categoryId == null) {
                fail(L10n.s(R.string.select_category));
                return;
            }
            if (note != null && !note.isEmpty()) {
                target.note = note;
            }
            final QuickRecordService.Draft saved = target;
            final List<Long> tags = new ArrayList<>(tagIds);
            AppExecutors.get().disk().execute(() -> {
                boolean ok = true;
                try {
                    service.save(saved, tags);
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
                    RecordNotice.done(activity, saved);
                    if (fixMode) {
                        // 补全完成：上下文（含失败时缓存的图）用完即删
                        RecordFix.clear(activity);
                    }
                    if (onSaved != null) {
                        onSaved.run();
                    }
                    dismiss();
                });
            });
        }

        /** 校验或保存失败：状态行标红、解锁输入，再补一条 Toast */
        private void fail(String message) {
            saving = false;
            if (dismissed || activity.isFinishing()) {
                toast(message);
                return;
            }
            setStatus(message, true);
            if (input != null && !imageFix) {
                input.setEnabled(true);
            }
            toast(message);
        }

        // ---- 展示 ----

        private void render() {
            if (chipAmount == null) {
                return;
            }
            QuickRecordService.Draft shown = draft;
            String type = shown == null ? "expense" : shown.type;
            String currency = shown == null || shown.currency == null || shown.currency.isEmpty()
                    ? defaultCurrency : shown.currency;

            // 默认金额不带负号，避免空状态看起来像一笔负支出；有真实金额后恢复收支符号
            boolean hasAmount = shown != null && shown.amountCents > 0;
            chipAmount.setText(hasAmount
                    ? Money.signed(shown.amountCents, currency, type)
                    : Money.format(0, currency));
            chipAmount.setTextColor(UiKit.amountColor(activity, type));

            String ledger = shown != null && !shown.ledgerName.isEmpty()
                    ? shown.ledgerName
                    : (defaultLedgerName.isEmpty()
                    ? L10n.s(R.string.quick_record_pick_ledger) : defaultLedgerName);
            chipLedger.setText(ledger);

            chipCategory.setText(shown != null && !shown.categoryName.isEmpty()
                    ? shown.categoryName : L10n.s(R.string.quick_record_category_placeholder));
            chipTag.setText(tagNames.isEmpty()
                    ? L10n.s(R.string.tags) : String.join("、", tagNames));

            long when = shown == null ? fallbackHappenedAt : shown.happenedAt;
            chipDate.setText(Period.dayStart(when) == Period.dayStart(System.currentTimeMillis())
                    ? L10n.s(R.string.today) : L10n.monthDay(when));
            chipTime.setText(L10n.timeWithSeconds(when));
        }

        /** 回到默认占位：金额 0、默认账本、空分类、当前时间 */
        private void resetDraft() {
            QuickRecordService.Draft next = new QuickRecordService.Draft();
            next.ledgerId = defaultLedgerId;
            next.ledgerName = defaultLedgerName;
            next.currency = defaultCurrency;
            next.happenedAt = fallbackHappenedAt;
            draft = next;
        }

        /** 补全弹窗：把失败时保存的草稿（如有）铺到胶囊上；没有就用默认占位 */
        private void seedDraft() {
            if (fix != null && fix.draft != null) {
                draft = fix.draft;
                tagIds.clear();
                tagIds.addAll(fix.draft.tagIds);
                tagNames.clear();
                tagNames.addAll(fix.draft.tagNames);
                return;
            }
            resetDraft();
            if (imageFix) {
                draft.note = L10n.s(R.string.image_record_note_default);
            } else if (fix != null) {
                draft.note = fix.sentence == null ? "" : fix.sentence;
            }
        }

        /** 图片记账补全：把失败时缓存的原图缩略图显示在弹窗顶部，读不出来就隐藏图片区 */
        private void showImagePreview() {
            if (imagePreview == null) {
                return;
            }
            File file = RecordFix.imageFile(activity);
            if (file == null || !file.exists() || file.length() == 0) {
                imagePreview.setVisibility(View.GONE);
                return;
            }
            try {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inPreferredConfig = Bitmap.Config.RGB_565;
                previewBitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            } catch (Exception e) {
                previewBitmap = null;
            }
            if (previewBitmap == null) {
                imagePreview.setVisibility(View.GONE);
                return;
            }
            imagePreview.setImageBitmap(previewBitmap);
            imagePreview.setVisibility(View.VISIBLE);
        }

        /** 补全弹窗保存时的备注：图片取草稿里的商户名，文字取输入框里的原文 */
        private String noteForFix() {
            if (imageFix) {
                String note = draft == null || draft.note == null ? "" : draft.note.trim();
                return note.isEmpty() ? L10n.s(R.string.image_record_note_default) : note;
            }
            String text = sentence();
            if (!text.isEmpty()) {
                return text;
            }
            return draft == null || draft.note == null ? "" : draft.note.trim();
        }

        /** 正常输入模式下用户改了任意一个胶囊：切到手动模式，状态行改口，点「记账」直接保存 */
        private void markManual() {
            if (manual) {
                return;
            }
            manual = true;
            setStatus(L10n.s(R.string.quick_record_manual_note), false);
        }

        /** 默认账本异步查一次，查到后只补齐还没被草稿覆盖的占位 */
        private void loadDefaultLedger() {
            AppExecutors.get().query().execute(() -> {
                Ledger ledger = service.resolveLedger("");
                handler.post(() -> {
                    if (dismissed) {
                        return;
                    }
                    if (ledger != null) {
                        defaultLedgerId = ledger.id;
                        defaultLedgerName = ledger.name;
                        defaultCurrency = ledger.currency == null || ledger.currency.isEmpty()
                                ? "CNY" : ledger.currency;
                    }
                    if (draft != null && draft.ledgerName.isEmpty()) {
                        draft.ledgerId = defaultLedgerId;
                        draft.ledgerName = defaultLedgerName;
                        draft.currency = defaultCurrency;
                    }
                    render();
                });
            });
        }

        private QuickRecordService.Draft currentDraft() {
            return saving || dismissed ? null : draft;
        }

        // ---- 各个胶囊的编辑弹窗 ----

        private void pickLedger() {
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
                        Ledger item = ledgers.get(i);
                        names[i] = item.name + " · " + Currencies.label(item.currency);
                    }
                    new AlertDialog.Builder(activity)
                            .setTitle(L10n.s(R.string.quick_record_pick_ledger))
                            .setItems(names, (d, which) -> {
                                Ledger picked = ledgers.get(which);
                                current.ledgerId = picked.id;
                                current.ledgerName = picked.name;
                                current.currency = picked.currency;
                                markManual();
                                render();
                            })
                            .show();
                });
            });
        }

        private void pickCategory() {
            QuickRecordService.Draft current = currentDraft();
            if (current == null) {
                return;
            }
            CategoryPickerDialog.show(activity, current.type, current.categoryId, picked -> {
                current.categoryId = picked.id;
                current.categoryName = picked.name;
                markManual();
                render();
            });
        }

        private void pickTags() {
            if (currentDraft() == null) {
                return;
            }
            TagPickerDialog.show(activity, tagIds, (ids, names) -> {
                tagIds.clear();
                tagIds.addAll(ids);
                tagNames.clear();
                tagNames.addAll(names);
                markManual();
                render();
            });
        }

        private void editAmount() {
            QuickRecordService.Draft current = currentDraft();
            if (current == null) {
                return;
            }
            DialogQuickAmountBinding binding = DialogQuickAmountBinding.inflate(
                    LayoutInflater.from(activity));
            String[] type = {current.type};
            String[] currency = {current.currency};

            binding.amountSymbol.setText(Currencies.symbol(currency[0]));
            binding.currencyChip.setText(Currencies.label(currency[0]));
            styleAmountType(binding, type[0]);
            binding.amountInput.setText(Money.plain(current.amountCents));
            binding.amountInput.setSelection(binding.amountInput.getText().length());

            binding.typeExpense.setOnClickListener(v -> {
                type[0] = "expense";
                styleAmountType(binding, type[0]);
            });
            binding.typeIncome.setOnClickListener(v -> {
                type[0] = "income";
                styleAmountType(binding, type[0]);
            });
            binding.currencyChip.setOnClickListener(v ->
                    CurrencyPickerDialog.show(activity, currency[0], info -> {
                        currency[0] = info.code;
                        binding.amountSymbol.setText(Currencies.symbol(info.code));
                        binding.currencyChip.setText(info.label());
                    }));

            new AlertDialog.Builder(activity)
                    .setTitle(L10n.s(R.string.quick_record_edit_amount))
                    .setView(binding.getRoot())
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.confirm, (d, which) -> {
                        long cents = Money.parse(binding.amountInput.getText().toString());
                        if (cents <= 0) {
                            return;
                        }
                        if (!type[0].equals(current.type)) {
                            // 收支类型换了，原分类属于另一侧，清掉避免记到错误的分类
                            current.categoryId = null;
                            current.categoryName = "";
                        }
                        current.type = type[0];
                        current.amountCents = cents;
                        current.currency = currency[0];
                        markManual();
                        render();
                    })
                    .show();
        }

        private void styleAmountType(DialogQuickAmountBinding binding, String type) {
            boolean expense = !"income".equals(type);
            binding.typeExpense.setBackgroundResource(expense
                    ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
            binding.typeExpense.setTextColor(ContextCompat.getColor(activity,
                    expense ? R.color.expense : R.color.text_secondary));
            binding.typeExpense.setTypeface(null, expense
                    ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);

            binding.typeIncome.setBackgroundResource(expense
                    ? R.drawable.bg_chip : R.drawable.bg_chip_selected);
            binding.typeIncome.setTextColor(ContextCompat.getColor(activity,
                    expense ? R.color.text_secondary : R.color.income));
            binding.typeIncome.setTypeface(null, expense
                    ? android.graphics.Typeface.NORMAL : android.graphics.Typeface.BOLD);
        }

        private void pickDate() {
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
                markManual();
                render();
            }, base.get(Calendar.YEAR), base.get(Calendar.MONTH),
                    base.get(Calendar.DAY_OF_MONTH)).show();
        }

        private void pickTime() {
            QuickRecordService.Draft current = currentDraft();
            if (current == null) {
                return;
            }
            TimeSecondPickerDialog.show(activity, current.happenedAt, picked -> {
                current.happenedAt = picked;
                markManual();
                render();
            });
        }

        // ---- 小工具 ----

        private String sentence() {
            return input == null ? "" : input.getText().toString().trim();
        }

        private void setStatus(String text, boolean error) {
            status.setTextColor(activity.getColor(error ? R.color.expense : R.color.text_hint));
            status.setText(text);
        }

        /** 一句话回报统一收口在 RecordNotice：与普通记账、图片记账同一句文案 */
        private void toast(String message) {
            if (message == null || message.isEmpty()) {
                return;
            }
            UiKit.toast(activity, message);
        }

        /** 用户点「取消」：补全模式清掉待补全上下文与失败通知，任何模式都收起弹窗 */
        private void cancel() {
            if (fixMode) {
                RecordFix.clear(activity);
                RecordNotify.cancel(activity);
            }
            dismiss();
        }

        /** 换弹窗类型时的静默关闭：不触发 onDismiss（入口页不退出），也不碰 RecordFix 数据 */
        void closeSilently() {
            dismissNotified = true;
            dismiss();
        }

        private void dismiss() {
            dismissed = true;
            if (dialog != null && dialog.isShowing()) {
                dialog.dismiss();
            }
        }
    }
}