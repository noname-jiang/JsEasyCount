/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.widget;

import android.content.Context;
import android.view.LayoutInflater;
import android.widget.NumberPicker;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jseasycount.R;
import com.jseasycount.databinding.DialogTimeSecondBinding;
import com.jseasycount.util.L10n;

import java.util.Calendar;
import java.util.Locale;

/**
 * 时 / 分 / 秒三滚轮的时间弹窗。系统 TimePicker 只能选到分钟，这里单独做一套，
 * 让一句话记账和普通记账都能把时间改到秒。
 */
public final class TimeSecondPickerDialog {

    public interface OnPicked {
        void onPicked(long timeMillis);
    }

    private TimeSecondPickerDialog() {
    }

    public static void show(Context context, long timeMillis, OnPicked listener) {
        DialogTimeSecondBinding binding = DialogTimeSecondBinding.inflate(
                LayoutInflater.from(context));
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(timeMillis);

        bindPicker(binding.hourPicker, 0, 23, calendar.get(Calendar.HOUR_OF_DAY));
        bindPicker(binding.minutePicker, 0, 59, calendar.get(Calendar.MINUTE));
        bindPicker(binding.secondPicker, 0, 59, calendar.get(Calendar.SECOND));

        new MaterialAlertDialogBuilder(context)
                .setTitle(L10n.s(R.string.time_picker_title))
                .setView(binding.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm, (dialog, which) -> {
                    Calendar picked = Calendar.getInstance();
                    picked.setTimeInMillis(timeMillis);
                    picked.set(Calendar.HOUR_OF_DAY, binding.hourPicker.getValue());
                    picked.set(Calendar.MINUTE, binding.minutePicker.getValue());
                    picked.set(Calendar.SECOND, binding.secondPicker.getValue());
                    picked.set(Calendar.MILLISECOND, 0);
                    listener.onPicked(picked.getTimeInMillis());
                })
                .show();
    }

    private static void bindPicker(NumberPicker picker, int min, int max, int value) {
        picker.setMinValue(min);
        picker.setMaxValue(max);
        picker.setValue(value);
        picker.setWrapSelectorWheel(true);
        picker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        picker.setFormatter(number -> String.format(Locale.CHINA, "%02d", number));
    }
}
