/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.tag;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.jseasycount.R;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.model.TxRow;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.TagRepository;
import com.jseasycount.databinding.ActivityTagDetailBinding;
import com.jseasycount.domain.Money;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.record.RecordActivity;
import com.jseasycount.ui.home.JournalAdapter;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import java.util.List;

/** 标签详情：该标签下的全部流水。 */
public class TagDetailActivity extends BaseActivity implements JournalAdapter.Listener {

    private ActivityTagDetailBinding binding;

    private final TagRepository tagRepo = new TagRepository();

    private final LedgerRepository ledgerRepo = new LedgerRepository();

    private JournalAdapter adapter;

    private long tagId;

    private String currency = "CNY";

    private List<TxRow> lastRows;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityTagDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.btnBack.setOnClickListener(v -> finish());

        tagId = getIntent().getLongExtra("tagId", 0L);
        adapter = new JournalAdapter(this);
        binding.list.setLayoutManager(new LinearLayoutManager(this));
        binding.list.setAdapter(adapter);

        UiState.hideAmounts.observe(this, hide -> {
            adapter.setHideAmounts(hide != null && hide);
            if (lastRows != null) {
                bind(lastRows);
            }
        });

        AppExecutors.get().query().execute(() -> {
            Tag tag = tagRepo.byId(tagId);
            Long ledgerId = UiState.currentLedgerId.getValue();
            Ledger ledger = ledgerId == null ? null : ledgerRepo.byId(ledgerId);
            AppExecutors.get().mainHandler().post(() -> {
                if (tag != null) {
                    binding.title.setText("#" + tag.name);
                }
                currency = ledger == null ? "CNY" : ledger.currency;
                adapter.setCurrency(currency);
                observe(ledgerId == null ? 1L : ledgerId);
            });
        });
    }

    private void observe(long ledgerId) {
        com.jseasycount.App.get().db().transactionDao()
                .observeFiltered(ledgerId, null, null, null, null, null, tagId, null)
                .observe(this, rows -> bind(rows));
    }

    private void bind(List<TxRow> rows) {
        lastRows = rows;
        adapter.submit(rows);
        int count = rows == null ? 0 : rows.size();
        boolean hide = Boolean.TRUE.equals(UiState.hideAmounts.getValue());
        long expense = 0;
        long income = 0;
        if (rows != null) {
            for (TxRow row : rows) {
                if ("expense".equals(row.tx.type)) {
                    expense += row.tx.baseAmount;
                } else if ("income".equals(row.tx.type)) {
                    income += row.tx.baseAmount;
                }
            }
        }
        if (expense > 0 || income > 0) {
            binding.subtitle.setText(L10n.fmt(R.string.tag_detail_summary, count,
                    Money.mask(Money.format(expense, currency), hide),
                    Money.mask(Money.format(income, currency), hide)));
        } else {
            binding.subtitle.setText(L10n.fmt(R.string.tag_detail_count, count));
        }
        binding.empty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onTxClick(TxRow row) {
        Intent intent = new Intent(this, RecordActivity.class);
        intent.putExtra("id", row.tx.id);
        startActivity(intent);
    }

    @Override
    public void onTxLongClick(TxRow row) {
        // 标签详情不做批量操作
    }
}
