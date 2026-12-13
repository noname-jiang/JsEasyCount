/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.settings;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;

import com.jseasycount.R;
import com.jseasycount.data.SeedData;
import com.jseasycount.databinding.ActivityAppearanceBinding;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.MainActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

/** 外观设置：深色模式 / 字号 / 语言。 */
public class AppearanceActivity extends BaseActivity {

    private String[] FONT_NAMES;

    private static final float[] FONT_VALUES = {0.9f, 1f, 1.12f, 1.25f};

    private ActivityAppearanceBinding binding;

    private Prefs prefs;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAppearanceBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.btnBack.setOnClickListener(v -> finish());
        prefs = Prefs.get(this);
        FONT_NAMES = new String[]{L10n.s(R.string.font_small), L10n.s(R.string.font_normal),
                L10n.s(R.string.font_large), L10n.s(R.string.font_xlarge)};
        build();
    }

    private void build() {
        LinearLayout content = binding.content;
        content.removeAllViews();

        content.addView(UiKit.sectionTitle(this, L10n.s(R.string.dark_mode)));
        LinearLayout modeCard = UiKit.column(this);
        modeCard.setBackgroundResource(R.drawable.bg_card);
        modeCard.addView(option(L10n.s(R.string.follow_system), prefs.nightMode() == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                () -> applyNight(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)));
        modeCard.addView(option(L10n.s(R.string.light), prefs.nightMode() == AppCompatDelegate.MODE_NIGHT_NO,
                () -> applyNight(AppCompatDelegate.MODE_NIGHT_NO)));
        modeCard.addView(option(L10n.s(R.string.dark), prefs.nightMode() == AppCompatDelegate.MODE_NIGHT_YES,
                () -> applyNight(AppCompatDelegate.MODE_NIGHT_YES)));
        content.addView(modeCard);

        content.addView(UiKit.sectionTitle(this, L10n.s(R.string.font_size)));
        LinearLayout fontCard = UiKit.column(this);
        fontCard.setBackgroundResource(R.drawable.bg_card);
        for (int i = 0; i < FONT_NAMES.length; i++) {
            final float value = FONT_VALUES[i];
            boolean selected = Math.abs(prefs.fontScale() - value) < 0.01f;
            fontCard.addView(option(FONT_NAMES[i], selected, () -> {
                prefs.setFontScale(value);
                recreate();
            }));
        }
        content.addView(fontCard);

        content.addView(UiKit.sectionTitle(this, L10n.s(R.string.language)));
        LinearLayout languageCard = UiKit.column(this);
        languageCard.setBackgroundResource(R.drawable.bg_card);
        String language = prefs.language();
        languageCard.addView(option(L10n.s(R.string.language_system), L10n.SYSTEM.equals(language),
                () -> applyLanguage(L10n.SYSTEM)));
        languageCard.addView(option(L10n.s(R.string.language_zh), L10n.ZH.equals(language),
                () -> applyLanguage(L10n.ZH)));
        languageCard.addView(option(L10n.s(R.string.language_en), L10n.EN.equals(language),
                () -> applyLanguage(L10n.EN)));
        content.addView(languageCard);
    }

    /** 语言切换：写入偏好 → 重建本地化上下文 → 同步预设名称 → 重建任务栈，让所有页面按新语言重新填充。 */
    private void applyLanguage(String language) {
        if (language.equals(prefs.language())) {
            return;
        }
        prefs.setLanguage(language);
        L10n.refresh();
        // 预设分类/账户/账本的名称是库里的快照，必须在此刻改写，否则要等下次冷启动；
        // Room 不允许主线程访问，改完再重建任务栈，让所有页面按新语言重新填充
        android.content.Context app = getApplicationContext();
        AppExecutors.get().query().execute(() -> {
            SeedData.syncNow(app);
            AppExecutors.get().mainHandler().post(() -> {
                Intent intent = new Intent(app, MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                finishAffinity();
                app.startActivity(intent);
            });
        });
    }

    private void applyNight(int mode) {
        prefs.setNightMode(mode);
        AppCompatDelegate.setDefaultNightMode(mode);
    }

    private View option(String label, boolean selected, Runnable action) {
        LinearLayout row = UiKit.row(this);
        row.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14),
                UiKit.dp(this, 16), UiKit.dp(this, 14));
        row.setBackgroundResource(android.R.drawable.list_selector_background);

        TextView text = UiKit.body(this, label, R.color.text_primary, 14f);
        text.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(text);

        TextView mark = UiKit.body(this, selected ? "✓" : "", R.color.accent, 15f);
        row.addView(mark);
        row.setOnClickListener(v -> action.run());
        return row;
    }
}
