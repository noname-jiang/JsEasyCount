/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.mine;

import android.content.Intent;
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
import com.jseasycount.util.L10n;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.repo.LedgerRepository;
import com.jseasycount.databinding.FragmentMineBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.account.AccountManageActivity;
import com.jseasycount.ui.data.DataManagementActivity;
import com.jseasycount.ui.ledger.LedgerManageActivity;
import com.jseasycount.ui.settings.AppearanceActivity;
import com.jseasycount.util.AppExecutors;

/** 我的：账本 / 数据管理 / 外观设置 / 账户 / 关于。 */
public class MineFragment extends Fragment {

    private FragmentMineBinding binding;

    private Ledger ledger;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentMineBinding.inflate(inflater, container, false);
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

        content.addView(profileHeader());

        content.addView(UiKit.sectionTitle(requireContext(), L10n.s(R.string.section_ledger)));
        content.addView(card(ledgerRow(), accountRow()));

        content.addView(UiKit.sectionTitle(requireContext(), L10n.s(R.string.section_features)));
        content.addView(card(aiRow(), categoryRow(), tagRow(), dataRow(), appearanceRow()));

        content.addView(UiKit.sectionTitle(requireContext(), L10n.s(R.string.section_about)));
        content.addView(card(aboutRow()));
    }

    private View profileHeader() {
        LinearLayout box = UiKit.column(requireContext());
        box.setPadding(UiKit.dp(requireContext(), 18), UiKit.dp(requireContext(), 10),
                UiKit.dp(requireContext(), 18), UiKit.dp(requireContext(), 6));

        TextView name = UiKit.body(requireContext(), ledger == null ? L10n.s(R.string.my_ledger) : ledger.name,
                R.color.text_primary, 20f);
        name.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(name);

        TextView sub = UiKit.body(requireContext(),
                ledger == null ? "" : L10n.fmt(R.string.ledger_subtitle, ledger.currency, ledger.monthStartDay),
                R.color.text_hint, 12f);
        sub.setPadding(0, UiKit.dp(requireContext(), 4), 0, 0);
        box.addView(sub);
        return box;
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
                startActivity(new Intent(requireContext(),
                        com.jseasycount.ui.ai.AiSettingsActivity.class)));
    }

    private View categoryRow() {        return row(L10n.s(R.string.category_manage), L10n.s(R.string.row_category_sub), v ->
                startActivity(new Intent(requireContext(),
                        com.jseasycount.ui.category.CategoryManageActivity.class)));
    }

    private View tagRow() {
        return row(L10n.s(R.string.tag_manage), L10n.s(R.string.row_tag_sub), v ->
                startActivity(new Intent(requireContext(),
                        com.jseasycount.ui.tag.TagManageActivity.class)));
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
