/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.repo;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;

import com.jseasycount.App;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.model.AccountDelta;
import com.jseasycount.domain.AccountTypes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AccountRepository {

    private final AppDatabase db = App.get().db();

    public LiveData<List<Account>> observeAll() {
        return db.accountDao().observeAll();
    }

    public LiveData<List<Account>> observeVisible() {
        return db.accountDao().observeVisible();
    }

    public List<Account> visible() {
        return db.accountDao().visible();
    }

    public List<Account> all() {
        return db.accountDao().all();
    }

    public Account byId(long id) {
        return db.accountDao().byId(id);
    }

    /** 账户余额（分）。估值类账户直接取初始估值。 */
    public long balance(Account account) {
        if (account == null) {
            return 0L;
        }
        if (AccountTypes.usesInitialBalance(account.type)) {
            return account.initialBalance;
        }
        return account.initialBalance + db.transactionDao().balanceDelta(account.id);
    }

    /**
     * 余额（分），增量由 {@link #observeDeltas()} 提供。
     * 纯内存计算，可在主线程直接调用，避免在 RecyclerView 绑定里查库。
     */
    public long balance(Account account, Map<Long, Long> deltas) {
        if (account == null) {
            return 0L;
        }
        if (AccountTypes.usesInitialBalance(account.type)) {
            return account.initialBalance;
        }
        Long delta = deltas == null ? null : deltas.get(account.id);
        return account.initialBalance + (delta == null ? 0L : delta);
    }

    /** 所有账户的净变化（分），一次扫表；供批量展示和 AI 查询用，别在循环里调 balance(account)。 */
    public Map<Long, Long> deltas() {
        Map<Long, Long> map = new HashMap<>();
        putAll(map, db.transactionDao().accountDeltas());
        return map;
    }

    /** 所有账户的净变化（分），转账按出账/入账两侧分别累计。 */
    public LiveData<Map<Long, Long>> observeDeltas() {
        MediatorLiveData<Map<Long, Long>> result = new MediatorLiveData<>();
        Map<Long, Long> outgoing = new HashMap<>();
        Map<Long, Long> incoming = new HashMap<>();
        result.addSource(db.transactionDao().observeOutgoingDeltas(), list -> {
            outgoing.clear();
            putAll(outgoing, list);
            result.setValue(merge(outgoing, incoming));
        });
        result.addSource(db.transactionDao().observeIncomingDeltas(), list -> {
            incoming.clear();
            putAll(incoming, list);
            result.setValue(merge(outgoing, incoming));
        });
        return result;
    }

    private static void putAll(Map<Long, Long> target, List<AccountDelta> rows) {
        if (rows == null) {
            return;
        }
        for (AccountDelta row : rows) {
            target.put(row.accountId, row.delta);
        }
    }

    private static Map<Long, Long> merge(Map<Long, Long> outgoing, Map<Long, Long> incoming) {
        Map<Long, Long> merged = new HashMap<>(outgoing);
        for (Map.Entry<Long, Long> entry : incoming.entrySet()) {
            Long current = merged.get(entry.getKey());
            merged.put(entry.getKey(), (current == null ? 0L : current) + entry.getValue());
        }
        return merged;
    }

    public long create(Account account) {
        if (account.createdAt == 0) {
            account.createdAt = System.currentTimeMillis();
        }
        account.sortOrder = db.accountDao().maxSortOrder() + 1;
        return db.accountDao().insert(account);
    }

    public void update(Account account) {
        db.accountDao().update(account);
    }

    public void delete(Account account) {
        db.accountDao().delete(account);
    }
}
