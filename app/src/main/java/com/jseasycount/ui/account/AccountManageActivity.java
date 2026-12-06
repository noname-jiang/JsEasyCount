/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.account;

import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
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
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.repo.AccountRepository;
import com.jseasycount.databinding.ActivityAccountManageBinding;
import com.jseasycount.domain.AccountTypes;
import com.jseasycount.domain.Money;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.AppExecutors;

import java.util.ArrayList;
import java.util.List;

/** 账户管理：新增/编辑/删除，展示余额。 */
public class AccountManageActivity extends BaseActivity {

    private ActivityAccountManageBinding binding;

    private final AccountRepository repo = new AccountRepository();

    private final List<Account> accounts = new ArrayList<>();

    private final java.util.Map<Long, Long> deltas = new java.util.HashMap<>();

    private Adapter adapter;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAccountManageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnAdd.setOnClickListener(v -> edit(null));

        adapter = new Adapter();
        binding.list.setLayoutManager(new LinearLayoutManager(this));
        androidx.recyclerview.widget.DividerItemDecoration divider =
                new androidx.recyclerview.widget.DividerItemDecoration(this,
                        LinearLayoutManager.VERTICAL);
        divider.setDrawable(androidx.core.content.ContextCompat.getDrawable(this,
                R.drawable.divider_line));
        binding.list.addItemDecoration(divider);
        binding.list.setAdapter(adapter);
        repo.observeAll().observe(this, list -> {
            accounts.clear();
            if (list != null) {
                accounts.addAll(list);
            }
            adapter.notifyDataSetChanged();
        });
        // 余额增量单独观察，避免在 RecyclerView 绑定阶段查库（Room 禁止主线程访问）
        repo.observeDeltas().observe(this, map -> {
            deltas.clear();
            if (map != null) {
                deltas.putAll(map);
            }
            adapter.notifyDataSetChanged();
        });
    }

    private void edit(@Nullable Account account) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(this, 16);
        box.setPadding(pad, pad, pad, 0);

        EditText name = new EditText(this);
        name.setHint(L10n.s(R.string.account_name));
        if (account != null) {
            name.setText(account.name);
        }
        box.addView(name);

        TextView typeLabel = UiKit.body(this, L10n.fmt(R.string.type_prefix, AccountTypes.label(
                account == null ? AccountTypes.CASH : account.type)), R.color.text_secondary, 13f);
        typeLabel.setPadding(0, UiKit.dp(this, 8), 0, 0);
        box.addView(typeLabel);
        String[] selectedType = {account == null ? AccountTypes.CASH : account.type};
        typeLabel.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(R.string.account_type))
                .setItems(labels(), (dialog, which) -> {
                    selectedType[0] = AccountTypes.ORDER.get(which);
                    typeLabel.setText(L10n.fmt(R.string.type_prefix, AccountTypes.label(selectedType[0])));
                })
                .show());

        EditText balance = new EditText(this);
        balance.setHint(account == null ? L10n.s(R.string.initial_balance) : L10n.s(R.string.current_balance_hint));
        balance.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (account != null) {
            balance.setText(Money.plain(repo.balance(account, deltas)).replace(",", ""));
        }
        box.addView(balance);

        new MaterialAlertDialogBuilder(this)
                .setTitle(account == null ? L10n.s(R.string.new_account) : L10n.s(R.string.edit_account))
                .setView(box)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String accountName = name.getText().toString().trim();
                    if (accountName.isEmpty()) {
                        Toast.makeText(this, L10n.s(R.string.account_name_required), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    long cents = Money.parse(balance.getText().toString());
                    AppExecutors.get().disk().execute(() -> {
                        if (account == null) {
                            Account created = new Account();
                            created.name = accountName;
                            created.type = selectedType[0];
                            created.initialBalance = cents;
                            repo.create(created);
                        } else {
                            account.name = accountName;
                            account.type = selectedType[0];
                            long current = repo.balance(account);
                            account.initialBalance = account.initialBalance + (cents - current);
                            repo.update(account);
                        }
                        AppExecutors.get().mainHandler().post(com.jseasycount.ui.UiState::bumpData);
                    });
                })
                .show();
    }

    private String[] labels() {
        List<String> list = new ArrayList<>();
        for (String type : AccountTypes.ORDER) {
            list.add(AccountTypes.label(type));
        }
        return list.toArray(new String[0]);
    }

    private void confirmDelete(Account account) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.fmt(R.string.delete_account_named, account.name))
                .setMessage(L10n.s(R.string.delete_account_warning))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) ->
                        AppExecutors.get().disk().execute(() -> {
                            repo.delete(account);
                            AppExecutors.get().mainHandler().post(com.jseasycount.ui.UiState::bumpData);
                        }))
                .show();
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_menu_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Account account = accounts.get(position);
            holder.title.setText(account.name);
            holder.subtitle.setVisibility(View.VISIBLE);
            long balance = repo.balance(account, deltas);
            holder.subtitle.setText(L10n.fmt(R.string.balance_prefix, Money.plain(balance)) + " · "
                    + AccountTypes.label(account.type)
                    + (account.hidden ? L10n.s(R.string.hidden_suffix) : ""));
            holder.itemView.setOnClickListener(v -> edit(account));
            holder.itemView.setOnLongClickListener(v -> {
                new MaterialAlertDialogBuilder(AccountManageActivity.this)
                        .setItems(new String[]{L10n.s(R.string.edit), L10n.s(R.string.delete)}, (dialog, which) -> {
                            if (which == 0) {
                                edit(account);
                            } else {
                                confirmDelete(account);
                            }
                        })
                        .show();
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return accounts.size();
        }

        class Holder extends RecyclerView.ViewHolder {

            final TextView title;

            final TextView subtitle;

            Holder(@NonNull View itemView) {
                super(itemView);
                title = itemView.findViewById(R.id.title);
                subtitle = itemView.findViewById(R.id.subtitle);
            }
        }
    }
}
