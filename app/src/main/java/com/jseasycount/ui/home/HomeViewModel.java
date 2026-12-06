/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.home;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;

import com.jseasycount.data.model.SummaryRow;
import com.jseasycount.data.model.TxRow;
import com.jseasycount.data.repo.TransactionRepository;

import java.util.List;

/**
 * 明细页数据：列表查全部流水（靠滚动翻历史），汇总卡仍按月单独查，两者互不干扰。
 */
public class HomeViewModel extends AndroidViewModel {

    private final TransactionRepository repo = new TransactionRepository();

    private final MutableLiveData<HomeQuery> listQuery = new MutableLiveData<>();

    private final MutableLiveData<HomeQuery> summaryQuery = new MutableLiveData<>();

    public final LiveData<List<TxRow>> rows;

    public final LiveData<List<SummaryRow>> summary;

    public HomeViewModel(@NonNull Application application) {
        super(application);
        rows = Transformations.switchMap(listQuery, q -> repo.observe(q.ledgerId, q.start, q.end, q.type,
                q.accountId, q.categoryId, q.tagId, q.keyword));
        summary = Transformations.switchMap(summaryQuery,
                q -> repo.observeSummary(q.ledgerId, q.start, q.end));
    }

    public void setListQuery(HomeQuery value) {
        listQuery.setValue(value);
    }

    public void setSummaryQuery(HomeQuery value) {
        summaryQuery.setValue(value);
    }
}
