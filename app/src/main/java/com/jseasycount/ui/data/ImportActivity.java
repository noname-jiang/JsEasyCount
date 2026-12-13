/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.data;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.Nullable;

import com.jseasycount.App;
import com.jseasycount.R;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.TransactionEntity;
import com.jseasycount.data.repo.AccountRepository;
import com.jseasycount.data.repo.CategoryRepository;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.TagRepository;
import com.jseasycount.data.repo.TransactionRepository;
import com.jseasycount.databinding.ActivityImportBinding;
import com.jseasycount.domain.Currencies;
import com.jseasycount.importx.CsvParser;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** CSV 导入：解析 → 预览 → 按名称匹配分类/账户（缺失自动建）→ 写入。 */
public class ImportActivity extends BaseActivity {

    private ActivityImportBinding binding;

    private CsvParser.Result parsed;

    private long ledgerId;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityImportBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ledgerId = UiState.currentLedgerId.getValue() == null ? 1L
                : UiState.currentLedgerId.getValue();

        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnCancel.setOnClickListener(v -> finish());
        binding.btnStart.setOnClickListener(v -> startImport());
        binding.btnStart.setEnabled(false);

        Uri uri = getIntent().getData();
        if (uri == null) {
            finish();
            return;
        }
        parse(uri);
    }

    private void parse(Uri uri) {
        binding.summary.setText(L10n.s(R.string.import_parsing));
        AppExecutors.get().query().execute(() -> {
            CsvParser.Result result = null;
            String error = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    error = L10n.s(R.string.import_cannot_read);
                } else {
                    byte[] bytes = readAll(in);
                    String text = CsvParser.decode(bytes);
                    result = CsvParser.parse(text);
                }
            } catch (Exception e) {
                error = e.getMessage();
            }
            CsvParser.Result finalResult = result;
            String finalError = error;
            AppExecutors.get().mainHandler().post(() -> {
                if (finalError != null) {
                    binding.summary.setText(L10n.fmt(R.string.import_parse_failed, finalError));
                    return;
                }
                parsed = finalResult;
                renderSummary();
            });
        });
    }

    private byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = in.read(chunk)) > 0) {
            buffer.write(chunk, 0, read);
        }
        return buffer.toByteArray();
    }

    private void renderSummary() {
        if (parsed == null) {
            return;
        }
        long expense = 0;
        long income = 0;
        for (CsvParser.Row row : parsed.rows) {
            if ("income".equals(row.type)) {
                income += row.amount;
            } else if ("expense".equals(row.type)) {
                expense += row.amount;
            }
        }
        String summary = L10n.fmt(R.string.import_ready, parsed.rows.size())
                + (parsed.skipped > 0 ? L10n.fmt(R.string.import_skipped, parsed.skipped) : "")
                + L10n.fmt(R.string.import_breakdown,
                com.jseasycount.domain.Money.plain(expense),
                com.jseasycount.domain.Money.plain(income))
                + "\n" + (parsed.hasHeader ? L10n.s(R.string.import_header_ok) : L10n.s(R.string.import_header_default));
        java.util.LinkedHashSet<String> ledgerNames = new java.util.LinkedHashSet<>();
        for (CsvParser.Row row : parsed.rows) {
            if (row.ledgerName != null && !row.ledgerName.trim().isEmpty()) {
                ledgerNames.add(row.ledgerName.trim());
            }
        }
        if (!ledgerNames.isEmpty()) {
            summary = summary + "\n" + L10n.fmt(R.string.import_ledger_hint, ledgerNames.size());
        }
        binding.summary.setText(summary);
        binding.btnStart.setEnabled(!parsed.rows.isEmpty());
        binding.progress.setVisibility(View.GONE);
        binding.progressText.setVisibility(View.GONE);
    }

    private void startImport() {
        if (parsed == null || parsed.rows.isEmpty()) {
            return;
        }
        binding.btnStart.setEnabled(false);
        binding.progress.setVisibility(View.VISIBLE);
        binding.progressText.setVisibility(View.VISIBLE);
        binding.progress.setProgress(0);

        AppExecutors.get().disk().execute(this::runImport);
    }

    /** 整个导入放在一个事务里：上千行也只提交一次，中途不会让界面反复刷新 */
    private void runImport() {
        CategoryRepository categoryRepo = new CategoryRepository();
        AccountRepository accountRepo = new AccountRepository();
        TagRepository tagRepo = new TagRepository();
        TransactionRepository txRepo = new TransactionRepository();
        LedgerRepository ledgerRepo = new LedgerRepository();

        Map<String, Long> categoryCache = new HashMap<>();
        Map<String, Long> accountCache = new HashMap<>();
        Map<String, Long> tagCache = new HashMap<>();
        // CSV 的「账本」列 → 账本 id；不存在就新建，已有账本直接在上面追加流水
        Map<String, Long> ledgerCache = new HashMap<>();
        Map<Long, String> ledgerCurrency = new HashMap<>();
        for (com.jseasycount.data.entity.Ledger item : ledgerRepo.all()) {
            ledgerCache.put(item.name == null ? "" : item.name.trim(), item.id);
            ledgerCurrency.put(item.id, item.currency == null || item.currency.isEmpty()
                    ? "CNY" : item.currency);
        }
        for (Account account : accountRepo.all()) {
            accountCache.put(account.name, account.id);
        }
        for (Category category : categoryRepo.all()) {
            categoryCache.put(category.kind + "|" + category.name, category.id);
        }
        for (com.jseasycount.data.entity.Tag tag : tagRepo.all()) {
            tagCache.put(tag.name, tag.id);
        }

        com.jseasycount.data.entity.Ledger currentLedger = ledgerRepo.byId(ledgerId);
        String defaultCurrency = currentLedger == null || currentLedger.currency == null
                || currentLedger.currency.isEmpty() ? "CNY" : currentLedger.currency;
        int total = parsed.rows.size();
        // [0] 已写入行数，[1] 新建账本数
        int[] progress = new int[2];

        App.get().db().runInTransaction(() -> {
            for (CsvParser.Row row : parsed.rows) {
                long targetLedger = ledgerId;
                String wantLedger = row.ledgerName == null ? "" : row.ledgerName.trim();
                if (!wantLedger.isEmpty()) {
                    Long found = ledgerCache.get(wantLedger);
                    if (found == null) {
                        found = ledgerRepo.create(wantLedger, defaultCurrency, 1, "personal");
                        ledgerCache.put(wantLedger, found);
                        ledgerCurrency.put(found, defaultCurrency);
                        progress[1]++;
                    }
                    targetLedger = found;
                }
                String kind = "income".equals(row.type) ? "income" : "expense";
                Long categoryId = null;
                if (!"transfer".equals(row.type) && row.categoryName != null
                        && !row.categoryName.trim().isEmpty()) {
                    String key = kind + "|" + row.categoryName.trim();
                    categoryId = categoryCache.get(key);
                    if (categoryId == null) {
                        categoryId = categoryRepo.create(row.categoryName.trim(), kind, "🏷", null);
                        categoryCache.put(key, categoryId);
                    }
                }

                Long accountId = null;
                if (row.accountName != null && !row.accountName.trim().isEmpty()) {
                    accountId = accountCache.get(row.accountName.trim());
                    if (accountId == null) {
                        Account account = new Account();
                        account.name = row.accountName.trim();
                        account.type = "other";
                        accountId = accountRepo.create(account);
                        accountCache.put(row.accountName.trim(), accountId);
                    }
                }
                if (accountId == null) {
                    if (accountCache.isEmpty()) {
                        Account account = new Account();
                        account.name = L10n.s(R.string.import_default_account);
                        account.type = "cash";
                        accountId = accountRepo.create(account);
                        accountCache.put(L10n.s(R.string.import_default_account), accountId);
                    } else {
                        accountId = accountCache.values().iterator().next();
                    }
                }

                List<Long> tagIds = new ArrayList<>();
                if (row.tagNames != null && !row.tagNames.trim().isEmpty()) {
                    for (String raw : row.tagNames.split("[|,，;；\\s]+")) {
                        String name = raw.trim().replace("#", "");
                        if (name.isEmpty()) {
                            continue;
                        }
                        Long tagId = tagCache.get(name);
                        if (tagId == null) {
                            tagId = tagRepo.create(name);
                            tagCache.put(name, tagId);
                        }
                        tagIds.add(tagId);
                    }
                }

                TransactionEntity tx = new TransactionEntity();
                tx.ledgerId = targetLedger;
                tx.type = "transfer".equals(row.type) ? "expense" : row.type;
                tx.amount = row.amount;
                // CSV 里带了币种就按它入账，否则交给仓储按目标账本的币种落库并折算
                tx.currency = "";
                String currencyName = row.currencyName == null ? "" : row.currencyName.trim();
                if (!currencyName.isEmpty()) {
                    for (Currencies.Info info : Currencies.all()) {
                        if (info.name.equals(currencyName) || info.code.equalsIgnoreCase(currencyName)) {
                            tx.currency = info.code;
                            break;
                        }
                    }
                }
                tx.categoryId = categoryId;
                tx.accountId = accountId;
                tx.happenedAt = row.happenedAt;
                tx.note = row.note;
                String target = ledgerCurrency.get(targetLedger);
                txRepo.saveInTransaction(tx, tagIds, target == null ? defaultCurrency : target);

                progress[0]++;
                final int current = progress[0];
                if (total > 0 && (current % 20 == 0 || current == total)) {
                    AppExecutors.get().mainHandler().post(() -> {
                        binding.progress.setProgress((int) (current * 100f / total));
                        binding.progressText.setText(L10n.fmt(R.string.import_progress, current, total));
                    });
                }
            }
        });

        final int imported = progress[0];
        final int addedLedgers = progress[1];
        AppExecutors.get().mainHandler().post(() -> {
            UiState.bumpData();
            String message = L10n.fmt(R.string.import_done, imported);
            if (addedLedgers > 0) {
                message = message + L10n.fmt(R.string.import_done_ledgers, addedLedgers);
            }
            UiKit.toastLong(this, message);
            finish();
        });
    }
}