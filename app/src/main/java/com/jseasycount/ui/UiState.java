/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui;

import android.content.Context;
import android.os.Looper;

import androidx.lifecycle.MutableLiveData;

import com.jseasycount.util.Prefs;

/** 跨页面共享的轻量 UI 状态。 */
public final class UiState {

    public static final MutableLiveData<Long> currentLedgerId = new MutableLiveData<>(1L);

    public static final MutableLiveData<Boolean> hideAmounts = new MutableLiveData<>(false);

    /** 数据版本号，写操作后自增，驱动洞察页刷新 */
    public static final MutableLiveData<Integer> dataVersion = new MutableLiveData<>(0);

    /** AI 助手要求跳转的页面，消费后置空 */
    public static final MutableLiveData<String> navigation = new MutableLiveData<>();

    private UiState() {
    }

    public static void init(Prefs prefs) {
        currentLedgerId.setValue(prefs.ledgerId());
        hideAmounts.setValue(prefs.hideAmounts());
    }

    public static void setLedger(Context context, long ledgerId) {
        Prefs.get(context).setLedgerId(ledgerId);
        currentLedgerId.setValue(ledgerId);
    }

    public static void setHideAmounts(Context context, boolean hide) {
        Prefs.get(context).setHideAmounts(hide);
        hideAmounts.setValue(hide);
    }

    /** 写操作后自增，驱动列表刷新；工具调用跑在后台线程，所以这里按线程分派 */
    public static void bumpData() {
        Integer current = dataVersion.getValue();
        Integer next = current == null ? 1 : current + 1;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dataVersion.setValue(next);
        } else {
            dataVersion.postValue(next);
        }
    }

    /** AI 助手通过工具请求切换页面 */
    public static void navigate(String screen) {
        navigation.postValue(screen);
    }
}
