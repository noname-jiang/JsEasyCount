/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.settings;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.jseasycount.R;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.databinding.FragmentSettingsBinding;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.account.AccountManageActivity;
import com.jseasycount.ui.ai.AiSettingsActivity;
import com.jseasycount.ui.category.CategoryManageActivity;
import com.jseasycount.ui.currency.CurrencyManageActivity;
import com.jseasycount.ui.data.DataManagementActivity;
import com.jseasycount.ui.ledger.LedgerManageActivity;
import com.jseasycount.ui.tag.TagManageActivity;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

/**
 * 设置：「记账」放账本 / 币种 / 账户 / 分类 / 标签，「其他」放智能记账 / 数据 / 外观，
 * 「关于」放版本信息与「支持我」。
 */
public class SettingsFragment extends Fragment {

    /** 分区标题与卡片左边缘对齐：卡片左外边距 16dp */
    private static final int SECTION_START_DP = 16;

    private FragmentSettingsBinding binding;

    /** 当前账本，只用于「账本管理」这行的小字 */
    private Ledger ledger;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSettingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        UiState.currentLedgerId.observe(getViewLifecycleOwner(), id -> {
            if (id != null) {
                loadLedger(id);
            }
        });
    }

    private void loadLedger(long id) {
        AppExecutors.get().query().execute(() -> {
            Ledger loaded = new LedgerRepository().byId(id);
            AppExecutors.get().mainHandler().post(() -> {
                ledger = loaded;
                render();
            });
        });
    }

    private void render() {
        if (binding == null) {
            return;
        }
        LinearLayout content = binding.content;
        content.removeAllViews();

        content.addView(header());

        content.addView(sectionTitle(R.string.section_ledger));
        content.addView(card(ledgerRow(), currencyRow(), accountRow(), categoryRow(), tagRow()));

        content.addView(sectionTitle(R.string.section_features));
        content.addView(card(aiRow(), dataRow(), appearanceRow()));

        content.addView(sectionTitle(R.string.section_about));
        content.addView(card(aboutRow(), supportRow()));
    }

    private TextView sectionTitle(int textRes) {
        return UiKit.sectionTitle(requireContext(), L10n.s(textRes), SECTION_START_DP);
    }

    /** 页头只显示「设置」，不再带当前账本名与币种 */
    private View header() {
        TextView title = UiKit.body(requireContext(), L10n.s(R.string.tab_settings),
                R.color.text_primary, 20f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(UiKit.dp(requireContext(), 18), UiKit.dp(requireContext(), 14),
                UiKit.dp(requireContext(), 18), UiKit.dp(requireContext(), 6));
        return title;
    }

    private View card(View... rows) {
        LinearLayout card = UiKit.column(requireContext());
        card.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = UiKit.dp(requireContext(), 16);
        params.rightMargin = UiKit.dp(requireContext(), 16);
        card.setLayoutParams(params);
        for (View row : rows) {
            card.addView(row);
        }
        return card;
    }

    private View row(String title, String subtitle, View.OnClickListener click) {
        View view = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_menu_row, binding.content, false);
        ((TextView) view.findViewById(R.id.title)).setText(title);
        TextView sub = view.findViewById(R.id.subtitle);
        if (subtitle == null || subtitle.isEmpty()) {
            sub.setVisibility(View.GONE);
        } else {
            sub.setVisibility(View.VISIBLE);
            sub.setText(subtitle);
        }
        view.setOnClickListener(click);
        return view;
    }

    private View ledgerRow() {
        return row(L10n.s(R.string.ledger_manage), ledger == null ? "" : ledger.name,
                v -> startActivity(new Intent(requireContext(), LedgerManageActivity.class)));
    }

    private View currencyRow() {
        return row(L10n.s(R.string.currency_manage), L10n.s(R.string.currency_manage_sub), v ->
                startActivity(new Intent(requireContext(), CurrencyManageActivity.class)));
    }

    private View accountRow() {
        return row(L10n.s(R.string.account_manage), L10n.s(R.string.row_account_sub), v ->
                startActivity(new Intent(requireContext(), AccountManageActivity.class)));
    }

    private View dataRow() {
        return row(L10n.s(R.string.data_management), L10n.s(R.string.row_data_sub), v ->
                startActivity(new Intent(requireContext(), DataManagementActivity.class)));
    }

    private View aiRow() {
        return row(L10n.s(R.string.ai_smart_record), L10n.s(R.string.ai_smart_record_sub), v ->
                startActivity(new Intent(requireContext(), AiSettingsActivity.class)));
    }

    private View categoryRow() {
        return row(L10n.s(R.string.category_manage), L10n.s(R.string.row_category_sub), v ->
                startActivity(new Intent(requireContext(), CategoryManageActivity.class)));
    }

    private View tagRow() {
        return row(L10n.s(R.string.tag_manage), L10n.s(R.string.row_tag_sub), v ->
                startActivity(new Intent(requireContext(), TagManageActivity.class)));
    }

    private View appearanceRow() {
        return row(L10n.s(R.string.appearance), L10n.s(R.string.row_appearance_sub), v ->
                startActivity(new Intent(requireContext(), AppearanceActivity.class)));
    }

    private View aboutRow() {
        String version = versionName();
        return row(L10n.s(R.string.about_title),
                version.isEmpty() ? "" : L10n.fmt(R.string.about_version, version), v ->
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                        .setTitle(L10n.s(R.string.about_title))
                        .setMessage(L10n.s(R.string.about_message) + "\n\n"
                                + L10n.fmt(R.string.about_developer, L10n.s(R.string.developer_name)) + "\n"
                                + L10n.fmt(R.string.about_license, L10n.s(R.string.about_license_name)) + "\n\n"
                                + L10n.s(R.string.about_privacy))
                        .setPositiveButton(R.string.confirm, null)
                        .show());
    }

    private View supportRow() {
        return row(L10n.s(R.string.support_me), L10n.s(R.string.support_sub), v -> {
            View content = LayoutInflater.from(requireContext())
                    .inflate(R.layout.dialog_support, binding.content, false);
            ((TextView) content.findViewById(R.id.supportMessage))
                    .setText(L10n.s(R.string.support_message));
            androidx.appcompat.app.AlertDialog dialog =
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                            .setTitle(L10n.s(R.string.support_me))
                            .setView(content)
                            .create();
            content.findViewById(R.id.btnSupportLater)
                    .setOnClickListener(v1 -> dialog.dismiss());
            content.findViewById(R.id.btnSupportGithub).setOnClickListener(v1 -> {
                dialog.dismiss();
                openProjectPage();
            });
            dialog.show();
        });
    }

    private void openProjectPage() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse(L10n.s(R.string.about_github_url))));
        } catch (ActivityNotFoundException e) {
            UiKit.toast(requireContext(), R.string.support_no_browser);
        }
    }

    /** 版本号取自安装包，避免文案与构建配置脱节 */
    private String versionName() {
        try {
            return requireContext().getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        Long id = UiState.currentLedgerId.getValue();
        if (id != null) {
            loadLedger(id);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
