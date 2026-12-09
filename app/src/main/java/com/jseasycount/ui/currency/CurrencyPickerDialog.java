/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.currency;

import android.app.Activity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jseasycount.R;
import com.jseasycount.domain.Currencies;
import com.jseasycount.util.L10n;

import java.util.List;

/** 记账页与账本编辑共用的币种单选弹窗：只列「币种管理」里的币种，显示名称 + 符号。 */
public final class CurrencyPickerDialog {

    public interface OnPick {
        void onPick(Currencies.Info info);
    }

    private CurrencyPickerDialog() {
    }

    public static void show(Activity activity, String currentCode, OnPick listener) {
        List<Currencies.Info> infos = Currencies.all();
        if (infos.isEmpty()) {
            return;
        }
        String[] labels = new String[infos.size()];
        int checked = 0;
        for (int i = 0; i < infos.size(); i++) {
            Currencies.Info info = infos.get(i);
            labels[i] = info.label();
            if (info.code.equals(currentCode)) {
                checked = i;
            }
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(L10n.s(R.string.pick_currency))
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    listener.onPick(infos.get(which));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
