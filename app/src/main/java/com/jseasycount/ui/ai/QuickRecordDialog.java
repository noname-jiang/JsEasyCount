/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.jseasycount.R;
import com.jseasycount.ai.AiClient;
import com.jseasycount.ai.QuickRecordService;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.databinding.DialogQuickAmountBinding;
import com.jseasycount.domain.Currencies;
import com.jseasycount.domain.Money;
import com.jseasycount.domain.Period;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.RecordNotice;
import com.jseasycount.ui.currency.CurrencyPickerDialog;
import com.jseasycount.ui.record.CategoryPickerDialog;
import com.jseasycount.ui.record.TagPickerDialog;
import com.jseasycount.ui.widget.MaxHeightScrollView;
import com.jseasycount.ui.widget.TimeSecondPickerDialog;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 一句话记账弹窗：边输入边自动解析，结果用一排可点的胶囊展示，随时点「记账」。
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

    /**
     * 图片记账：解析结果已经拿到，弹窗只做核对——输入框收起，胶囊照常可改，
     * 点「记账」就落库。字段与一句话记账完全一致，改法与提示也都共用。
     *
     * @param note 备注，一般是识别出的商户名；为空时用默认文案
     */
    public static void showParsed(Activity activity, QuickRecordService.Draft draft, String note,
                                  Runnable onSaved, Runnable onDismiss) {
        if (draft == null) {
            if (onDismiss != null) {
                onDismiss.run();
            }
            return;
        }
        new Panel(activity, draft, note, onSaved, onDismiss).show();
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

        /** 图片记账：已经解析好的草稿；非空时弹窗只核对，不再有输入框 */
        private final QuickRecordService.Draft seeded;

        /** 图片记账的备注，一般是识别出的商户名 */
        private final String seededNote;

        private final QuickRecordService service;

        private final Handler handler = AppExecutors.get().mainHandler();

        private EditText input;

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

        /** 结果对应的原文，输入一改就作废，避免拿旧结果入账；空串表示当前只是默认占位 */
        private String draftFor = "";

        /** 弹窗打开时的时间，用作还没解析出日期/时间时的占位 */
        private final long fallbackHappenedAt = System.currentTimeMillis();

        /** 默认账本，打开时先按它展示；解析出账本后以解析结果为准 */
        private long defaultLedgerId;

        private String defaultLedgerName = "";

        private String defaultCurrency = "CNY";

        /** AI 解析出的标签；用户手动改过标签后，解析结果不再覆盖 */
        private final List<Long> tagIds = new ArrayList<>();

        private final List<String> tagNames = new ArrayList<>();

        /** 用户手动改过标签后，解析结果不再覆盖标签 */
        private boolean tagsTouched;

        /** 每发起一轮解析 +1，回来的旧结果凭 token 丢弃 */
        private long parseToken;

        /** 上一次提示过的降级说明，避免同一个结果反复弹 */
        private int lastNoticeRes;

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
            this(activity, null, null, onSaved, onDismiss);
        }

        Panel(Activity activity, QuickRecordService.Draft seeded, String seededNote,
              Runnable onSaved, Runnable onDismiss) {
            this.activity = activity;
            this.onSaved = onSaved;
            this.onDismiss = onDismiss;
            this.seeded = seeded;
            this.seededNote = seededNote == null ? "" : seededNote;
            this.service = new QuickRecordService(activity);
        }

        void show() {
            View content = LayoutInflater.from(activity).inflate(R.layout.dialog_quick_record, null);
            input = content.findViewById(R.id.inputSentence);
            status = content.findViewById(R.id.statusText);
            chipAmount = content.findViewById(R.id.chipAmount);
            chipLedger = content.findViewById(R.id.chipLedger);
            chipCategory = content.findViewById(R.id.chipCategory);
            chipTag = content.findViewById(R.id.chipTag);
            chipDate = content.findViewById(R.id.chipDate);
            chipTime = content.findViewById(R.id.chipTime);
            scroll = content.findViewById(R.id.dialogScroll);

            // 内容最多占屏幕高度的 45%，超出就在弹窗内部滚动，输入法弹出时也不会把结果挤掉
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

            // 一句话记账：打开就把光标放进输入框并拉起键盘，少一次点击。
            // 图片记账没有输入框，不抢焦点，免得键盘盖住结果卡。
            if (seeded == null) {
                input.requestFocus();
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setSoftInputMode(
                            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                }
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

            // 「记账」按钮不再等解析，任何时候点了都能走
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> commit());

            // 胶囊始终显示，点哪一项都能就地修改
            chipAmount.setOnClickListener(v -> editAmount());
            chipLedger.setOnClickListener(v -> pickLedger());
            chipCategory.setOnClickListener(v -> pickCategory());
            chipTag.setOnClickListener(v -> pickTags());
            chipDate.setOnClickListener(v -> pickDate());
            chipTime.setOnClickListener(v -> pickTime());

            resetDraft();
            if (seeded != null) {
                applySeed();
            }
            render();
            loadDefaultLedger();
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
            if (result.noticeRes != 0 && result.noticeRes != lastNoticeRes) {
                // 「本地优先 / 在线优先」这类降级：让用户知道这一笔是哪边解析的
                lastNoticeRes = result.noticeRes;
                toast(L10n.s(result.noticeRes));
            }
            if (!tagsTouched) {
                tagIds.clear();
                tagIds.addAll(result.tagIds);
                tagNames.clear();
                tagNames.addAll(result.tagNames);
            }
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
            if (seeded != null) {
                // 图片记账没有原文可解析，直接存当前这份（用户改过的胶囊都在 draft 上）
                saving = true;
                setStatus(L10n.s(R.string.quick_record_saving), false);
                save(draft, draft == null ? "" : draft.note);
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
                    service.save(saved, tagIds);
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
            if (seeded != null) {
                // 图片记账没有可解锁的输入框：错误留在状态行，用户改胶囊再点一次即可
                if (dismissed || activity.isFinishing()) {
                    toast(message);
                    return;
                }
                setStatus(message, true);
                toast(message);
                return;
            }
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

        /** 回到默认占位：金额 0、默认账本、空分类、当前时间，标签选择保留 */
        private void resetDraft() {
            QuickRecordService.Draft next = new QuickRecordService.Draft();
            next.ledgerId = defaultLedgerId;
            next.ledgerName = defaultLedgerName;
            next.currency = defaultCurrency;
            next.happenedAt = fallbackHappenedAt;
            draft = next;
            draftFor = "";
        }

        /** 图片记账：把解析结果铺到胶囊上，收起输入框，提示改成交付前的核对 */
        private void applySeed() {
            input.setVisibility(View.GONE);
            draft = seeded;
            draftFor = seededNote;
            if (!tagsTouched) {
                tagIds.clear();
                tagIds.addAll(seeded.tagIds);
                tagNames.clear();
                tagNames.addAll(seeded.tagNames);
            }
            setStatus(L10n.s(R.string.image_record_review), false);
        }

        /** 默认账本异步查一次，查到后只补齐还没被解析结果覆盖的占位 */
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

        private void invalidateDraft() {
            draftFor = "";
            lastNoticeRes = 0;
            parsing = false;
            parseToken++;
            if (!tagsTouched) {
                tagIds.clear();
                tagNames.clear();
            }
            resetDraft();
            render();
        }

        private QuickRecordService.Draft currentDraft() {
            return saving ? null : draft;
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
                render();
            });
        }

        private void pickTags() {
            if (currentDraft() == null) {
                return;
            }
            TagPickerDialog.show(activity, tagIds, (ids, names) -> {
                tagsTouched = true;
                tagIds.clear();
                tagIds.addAll(ids);
                tagNames.clear();
                tagNames.addAll(names);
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

        private void dismiss() {
            dismissed = true;
            handler.removeCallbacks(autoParse);
            if (dialog != null && dialog.isShowing()) {
                dialog.dismiss();
            }
        }
    }
}
