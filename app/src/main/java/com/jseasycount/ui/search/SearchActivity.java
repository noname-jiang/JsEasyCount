/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.search;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.jseasycount.data.model.TxRow;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.data.repo.TransactionRepository;
import com.jseasycount.databinding.ActivitySearchBinding;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.record.RecordActivity;
import com.jseasycount.ui.home.JournalAdapter;
import com.jseasycount.util.AppExecutors;

/** 搜索：跨账本范围按关键词查备注/分类/账户。 */
public class SearchActivity extends BaseActivity implements JournalAdapter.Listener {

    /** 输入停顿多久后才真正查库，避免每敲一个字都换一次查询 */
    private static final long DEBOUNCE_MS = 280;

    private ActivitySearchBinding binding;

    private final TransactionRepository repo = new TransactionRepository();

    private final Handler debounce = new Handler(Looper.getMainLooper());

    private Runnable pendingSearch;

    private JournalAdapter adapter;

    private long ledgerId;

    private com.jseasycount.data.entity.Ledger ledger;

    private androidx.lifecycle.LiveData<java.util.List<TxRow>> live;

    private final androidx.lifecycle.Observer<java.util.List<TxRow>> observer = rows -> {
        adapter.submit(rows);
        binding.empty.setVisibility(rows == null || rows.isEmpty() ? View.VISIBLE : View.GONE);
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySearchBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ledgerId = getIntent().getLongExtra("ledgerId", UiState.currentLedgerId.getValue() == null
                ? 1L : UiState.currentLedgerId.getValue());

        adapter = new JournalAdapter(this);
        binding.list.setLayoutManager(new LinearLayoutManager(this));
        binding.list.setAdapter(adapter);

        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnFilter.setVisibility(android.view.View.GONE);
        binding.keyword.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                schedule(s.toString().trim());
            }
        });

        UiState.hideAmounts.observe(this, hide -> adapter.setHideAmounts(hide != null && hide));

        AppExecutors.get().query().execute(() -> {
            com.jseasycount.data.entity.Ledger loaded = new LedgerRepository().byId(ledgerId);
            AppExecutors.get().mainHandler().post(() -> {
                ledger = loaded;
                if (ledger != null) {
                    adapter.setCurrency(ledger.currency);
                }
                search(binding.keyword.getText().toString().trim());
            });
        });
    }

    /** 输入防抖：停顿 DEBOUNCE_MS 后才发起查询，连续输入只保留最后一次 */
    private void schedule(String keyword) {
        if (pendingSearch != null) {
            debounce.removeCallbacks(pendingSearch);
        }
        pendingSearch = () -> search(keyword);
        debounce.postDelayed(pendingSearch, DEBOUNCE_MS);
    }

    private void search(String keyword) {
        if (keyword.isEmpty()) {
            adapter.submit(null);
            binding.empty.setVisibility(View.GONE);
            return;
        }
        if (live != null) {
            live.removeObserver(observer);
        }
        live = repo.observe(ledgerId, null, null, null, null, null, null, "%" + keyword + "%");
        live.observe(this, observer);
    }

    @Override
    protected void onDestroy() {
        debounce.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onTxClick(TxRow row) {
        Intent intent = new Intent(this, RecordActivity.class);
        intent.putExtra("id", row.tx.id);
        startActivity(intent);
    }

    @Override
    public void onTxLongClick(TxRow row) {
        // 搜索页不支持批量
    }
}
