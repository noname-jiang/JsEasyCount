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
import com.jseasycount.databinding.FragmentSettingsBinding;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.account.AccountManageActivity;
import com.jseasycount.ui.ai.AiSettingsActivity;
import com.jseasycount.ui.category.CategoryManageActivity;
import com.jseasycount.ui.currency.CurrencyManageActivity;
import com.jseasycount.ui.data.DataManagementActivity;
import com.jseasycount.ui.ledger.LedgerManageActivity;
import com.jseasycount.ui.tag.TagManageActivity;
import com.jseasycount.util.L10n;

/**
 * 设置：「记账」放账本 / 币种 / 账户 / 分类 / 标签，「其他」放智能记账 / 数据 / 外观 / 通知管理，
 * 「关于」放版本信息与「支持我」。所有行只留标题，说明都收进各自页面里。
 */
public class SettingsFragment extends Fragment {

    /** 分区标题与卡片左边缘对齐：卡片左外边距 16dp */
    private static final int SECTION_START_DP = 16;

    private FragmentSettingsBinding binding;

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
        render();
    }

    private void render() {
        if (binding == null) {
            return;
        }
        LinearLayout content = binding.content;
        content.removeAllViews();

        content.addView(sectionTitle(R.string.section_ledger));
        content.addView(card(ledgerRow(), currencyRow(), accountRow(), categoryRow(), tagRow()));

        content.addView(sectionTitle(R.string.section_features));
        content.addView(card(aiRow(), dataRow(), appearanceRow(), notifyRow()));

        content.addView(sectionTitle(R.string.section_about));
        content.addView(card(aboutRow(), supportRow()));
    }

    private TextView sectionTitle(int textRes) {
        return UiKit.sectionTitle(requireContext(), L10n.s(textRes), SECTION_START_DP);
    }

    private View card(View... rows) {
        return UiKit.card(requireContext(), 16, rows);
    }

    private View row(String title, String subtitle, View.OnClickListener click) {
        return UiKit.menuRow(requireContext(), binding.content, title, subtitle, click);
    }

    private View ledgerRow() {
        return row(L10n.s(R.string.ledger_manage), "",
                v -> startActivity(new Intent(requireContext(), LedgerManageActivity.class)));
    }

    private View currencyRow() {
        return row(L10n.s(R.string.currency_manage), "", v ->
                startActivity(new Intent(requireContext(), CurrencyManageActivity.class)));
    }

    private View accountRow() {
        return row(L10n.s(R.string.account_manage), "", v ->
                startActivity(new Intent(requireContext(), AccountManageActivity.class)));
    }

    private View dataRow() {
        return row(L10n.s(R.string.data_management), "", v ->
                startActivity(new Intent(requireContext(), DataManagementActivity.class)));
    }

    private View aiRow() {
        return row(L10n.s(R.string.ai_smart_record), "", v ->
                startActivity(new Intent(requireContext(), AiSettingsActivity.class)));
    }

    private View notifyRow() {
        return row(L10n.s(R.string.notify_manage), "", v ->
                startActivity(new Intent(requireContext(), NotifySettingsActivity.class)));
    }

    private View categoryRow() {
        return row(L10n.s(R.string.category_manage), "", v ->
                startActivity(new Intent(requireContext(), CategoryManageActivity.class)));
    }

    private View tagRow() {
        return row(L10n.s(R.string.tag_manage), "", v ->
                startActivity(new Intent(requireContext(), TagManageActivity.class)));
    }

    private View appearanceRow() {
        return row(L10n.s(R.string.appearance), "", v ->
                startActivity(new Intent(requireContext(), AppearanceActivity.class)));
    }

    private View aboutRow() {
        return row(L10n.s(R.string.about_title), "", v -> showAbout());
    }

    /** 关于：版本、开发者、许可、隐私各一行，不再铺技术栈介绍 */
    private void showAbout() {
        View content = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_about, binding.content, false);
        ((TextView) content.findViewById(R.id.aboutName)).setText(L10n.s(R.string.app_name));
        ((TextView) content.findViewById(R.id.aboutVersion))
                .setText(L10n.fmt(R.string.about_version_build, versionName(), versionCode()));
        ((TextView) content.findViewById(R.id.aboutDeveloper))
                .setText(L10n.fmt(R.string.about_developer, L10n.s(R.string.developer_name)));
        ((TextView) content.findViewById(R.id.aboutLicense))
                .setText(L10n.fmt(R.string.about_license, L10n.s(R.string.about_license_name)));
        ((TextView) content.findViewById(R.id.aboutPrivacy))
                .setText(L10n.s(R.string.about_privacy));
        androidx.appcompat.app.AlertDialog dialog =
                new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                        .setView(content)
                        .create();
        content.findViewById(R.id.btnAboutClose).setOnClickListener(v1 -> dialog.dismiss());
        dialog.show();
    }

    private View supportRow() {
        return row(L10n.s(R.string.support_me), "", v -> {
            View content = LayoutInflater.from(requireContext())
                    .inflate(R.layout.dialog_support, binding.content, false);
            ((TextView) content.findViewById(R.id.supportMessage))
                    .setText(L10n.s(R.string.support_message));
            androidx.appcompat.app.AlertDialog dialog =
                    new androidx.appcompat.app.AlertDialog.Builder(requireContext())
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

    /** 构建号一起给出来：反馈问题时能直接对上是第几个包 */
    private int versionCode() {
        try {
            return requireContext().getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
