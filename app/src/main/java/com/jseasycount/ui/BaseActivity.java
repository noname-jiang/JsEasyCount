/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui;

import android.content.Context;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.jseasycount.util.L10n;

/**
 * 统一处理字号缩放与系统边距。字号缩放通过覆盖 Configuration 实现，
 * 配色固定走 Theme.JsEasyCount，不再按主题动态叠加。
 */
public abstract class BaseActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(L10n.wrap(newBase));
    }

    @Override
    protected void onPostCreate(@Nullable Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        applyWindowInsets();
    }

    /** targetSdk 37 默认 edge-to-edge，统一给内容区补上状态栏/导航栏与输入法的内边距。 */
    private void applyWindowInsets() {
        View root = findViewById(android.R.id.content);
        if (root == null) {
            return;
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            boolean imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime());
            // 输入法弹出时以输入法高度为准，否则内容会被键盘盖住
            int bottom = Math.max(bars.bottom, imeVisible ? ime.bottom : 0);
            view.setPadding(0, bars.top, 0, bottom);
            onInsetsApplied(imeVisible, ime.bottom);
            // 内边距已经在本层消费掉，子 View 不要再各加一遍，
            // 否则底部导航栏会拿到一次导航条 inset，把图标和文字挤在一起。
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(root);
    }

    /** 子类按需覆盖：输入法是否可见、其高度（px）。默认不关心。 */
    protected void onInsetsApplied(boolean imeVisible, int imeHeightPx) {
    }

    /**
     * 点到聚焦中的输入框以外就收走焦点并收起输入法。
     *
     * <p>放在 Activity 的触摸入口统一处理：列表、卡片、空白处怎么滚动怎么点都不用管，
     * 页面里也不必各自加「点空白收键盘」的监听。点在输入框内照常输入。</p>
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            dismissKeyboardOutside(ev);
        }
        return super.dispatchTouchEvent(ev);
    }

    private void dismissKeyboardOutside(MotionEvent ev) {
        View focused = getCurrentFocus();
        if (!(focused instanceof EditText)) {
            return;
        }
        int[] at = new int[2];
        focused.getLocationOnScreen(at);
        float x = ev.getRawX();
        float y = ev.getRawY();
        if (x >= at[0] && x <= at[0] + focused.getWidth()
                && y >= at[1] && y <= at[1] + focused.getHeight()) {
            return;
        }
        focused.clearFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
        }
    }
}
