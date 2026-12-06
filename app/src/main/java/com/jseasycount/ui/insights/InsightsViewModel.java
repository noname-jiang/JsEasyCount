/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.insights;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import com.jseasycount.data.model.InsightsData;
import com.jseasycount.data.repo.StatsRepository;
import com.jseasycount.util.AppExecutors;

public class InsightsViewModel extends AndroidViewModel {

    private final StatsRepository repo = new StatsRepository();

    public final MutableLiveData<InsightsData> data = new MutableLiveData<>();

    public final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);

    private int token;

    public InsightsViewModel(@NonNull Application application) {
        super(application);
    }

    public void load(StatsRepository.Request request) {
        final int current = ++token;
        loading.setValue(true);
        AppExecutors.get().query().execute(() -> {
            InsightsData result = repo.load(request);
            AppExecutors.get().mainHandler().post(() -> {
                if (current != token) {
                    return;
                }
                loading.setValue(false);
                data.setValue(result);
            });
        });
    }
}
