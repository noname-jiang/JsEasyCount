/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.data;

import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.jseasycount.R;
import com.jseasycount.databinding.ActivityDataManagementBinding;
import com.jseasycount.databinding.DialogPeriodicBackupBinding;
import com.jseasycount.export.CsvWriter;
import com.jseasycount.export.FullBackup;
import com.jseasycount.export.PeriodicBackup;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.MainActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.ui.widget.MaxHeightScrollView;
import com.jseasycount.util.Dates;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 数据管理：上半是账单导入/导出（CSV），下半是备份（全量备份 / 全量恢复 / 定期备份）。
 * 全量备份用 ZIP 里的 backup.json 承载全部表与设置，恢复后重启进程让主题、语言一并生效。
 */
public class DataManagementActivity extends BaseActivity {

    private ActivityDataManagementBinding binding;

    private ActivityResultLauncher<Intent> createDocLauncher;

    private ActivityResultLauncher<Intent> openCsvLauncher;

    private ActivityResultLauncher<Intent> openZipLauncher;

    private ActivityResultLauncher<Intent> openTreeLauncher;

    /** create/export 的产物品类：csv 或 zip */
    private String pendingKind;

    private DialogPeriodicBackupBinding periodicBinding;

    private AlertDialog periodicDialog;

    private String pendingTree = "";

    private int pendingDays = 7;

    private int pendingKeep = 5;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityDataManagementBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.btnBack.setOnClickListener(v -> finish());
        binding.title.setText(L10n.s(R.string.data_management));

        createDocLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null
                            || result.getData().getData() == null) {
                        return;
                    }
                    writeTo(result.getData().getData(), pendingKind);
                });

        openCsvLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null
                            || result.getData().getData() == null) {
                        return;
                    }
                    Intent intent = new Intent(this, ImportActivity.class);
                    intent.setData(result.getData().getData());
                    startActivity(intent);
                });

        openZipLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null
                            || result.getData().getData() == null) {
                        return;
                    }
                    confirmRestore(result.getData().getData());
                });

        openTreeLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null
                            || result.getData().getData() == null) {
                        return;
                    }
                    Uri tree = result.getData().getData();
                    try {
                        getContentResolver().takePersistableUriPermission(tree,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    } catch (SecurityException ignored) {
                        // 部分文件的 provider 不支持持久授权，仍先记住路径
                    }
                    pendingTree = tree.toString();
                    if (periodicBinding != null) {
                        periodicBinding.folderValue.setText(folderLabel(pendingTree));
                    }
                });

        buildContent();
    }

    private void buildContent() {
        LinearLayout content = binding.content;
        content.removeAllViews();

        content.addView(UiKit.sectionTitle(this, L10n.s(R.string.data_import_export)));
        LinearLayout bills = UiKit.column(this);
        bills.setBackgroundResource(R.drawable.bg_card);
        bills.addView(row(L10n.s(R.string.import_csv), L10n.s(R.string.import_csv_sub), v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{"text/csv", "text/comma-separated-values", "text/plain"});
            openCsvLauncher.launch(intent);
        }));
        bills.addView(divider());
        bills.addView(row(L10n.s(R.string.export_csv), L10n.s(R.string.export_csv_sub), v -> startCreate("csv")));
        content.addView(bills);

        content.addView(UiKit.sectionTitle(this, L10n.s(R.string.data_backup)));
        LinearLayout backup = UiKit.column(this);
        backup.setBackgroundResource(R.drawable.bg_card);
        backup.addView(row(L10n.s(R.string.backup_full), L10n.s(R.string.backup_full_sub), v -> startCreate("zip")));
        backup.addView(divider());
        backup.addView(row(L10n.s(R.string.backup_restore), L10n.s(R.string.backup_restore_sub), v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{"application/zip", "application/octet-stream"});
            openZipLauncher.launch(intent);
        }));
        backup.addView(divider());
        backup.addView(row(L10n.s(R.string.backup_periodic), periodicSubtitle(), v -> showPeriodicDialog()));
        content.addView(backup);

        content.addView(UiKit.sectionTitle(this, L10n.s(R.string.data_other)));
        LinearLayout other = UiKit.column(this);
        other.setBackgroundResource(R.drawable.bg_card);
        other.addView(row(L10n.s(R.string.clear_data), L10n.s(R.string.clear_data_sub),
                R.color.expense, v -> confirmClear(0)));
        content.addView(other);

        content.addView(UiKit.sectionTitle(this, L10n.s(R.string.data_notes)));
        TextView note = UiKit.body(this,
                L10n.s(R.string.data_note_1) + "\n"
                        + L10n.s(R.string.data_note_2) + "\n"
                        + L10n.s(R.string.data_note_3),
                R.color.text_hint, 12f);
        note.setLineSpacing(UiKit.dp(this, 4), 1f);
        note.setPadding(UiKit.dp(this, 4), 0, UiKit.dp(this, 4), 0);
        content.addView(note);

        TextView version = UiKit.body(this, L10n.s(R.string.data_storage_info), R.color.text_hint, 11f);
        version.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 16), 0, 0);
        content.addView(version);
    }

    private String periodicSubtitle() {
        Prefs prefs = Prefs.get(this);
        if (!prefs.autoBackupEnabled()) {
            return L10n.s(R.string.backup_periodic_off_sub);
        }
        return L10n.fmt(R.string.backup_periodic_on_sub, prefs.autoBackupDays(),
                folderLabel(prefs.autoBackupTree()), prefs.autoBackupKeep());
    }

    private String folderLabel(String treeUri) {
        if (treeUri == null || treeUri.isEmpty()) {
            return L10n.s(R.string.backup_folder_none);
        }
        String label = null;
        try {
            String docId = DocumentsContract.getTreeDocumentId(Uri.parse(treeUri));
            int colon = docId.indexOf(':');
            label = colon >= 0 ? docId.substring(colon + 1) : docId;
        } catch (Exception ignored) {
            // 解析失败就退回显示原始 uri 的末段
        }
        if (label == null || label.isEmpty()) {
            return L10n.s(R.string.backup_folder_root);
        }
        int slash = label.lastIndexOf('/');
        return slash >= 0 ? label.substring(slash + 1) : label;
    }

    private View divider() {
        View view = new View(this);
        view.setBackgroundColor(getColor(R.color.divider));
        view.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 1)));
        return view;
    }

    private View row(String title, String subtitle, View.OnClickListener click) {
        return row(title, subtitle, R.color.text_primary, click);
    }

    private View row(String title, String subtitle, int titleColor, View.OnClickListener click) {
        LinearLayout row = UiKit.row(this);
        row.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14));
        row.setBackgroundResource(android.R.drawable.list_selector_background);

        LinearLayout column = UiKit.column(this);
        column.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        column.setPadding(0, 0, UiKit.dp(this, 10), 0);
        TextView titleView = UiKit.body(this, title, titleColor, 15f);
        column.addView(titleView);
        if (subtitle != null) {
            TextView subView = UiKit.body(this, subtitle, R.color.text_hint, 11f);
            subView.setPadding(0, UiKit.dp(this, 3), 0, 0);
            column.addView(subView);
        }
        row.addView(column);

        TextView arrow = UiKit.body(this, "›", R.color.text_hint, 16f);
        arrow.setGravity(Gravity.CENTER);
        row.addView(arrow);
        row.setOnClickListener(click);
        return row;
    }

    private void startCreate(String kind) {
        pendingKind = kind;
        String suffix = kind.equals("zip") ? PeriodicBackup.FILE_SUFFIX : ".csv";
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(kind.equals("zip") ? "application/zip" : "text/csv");
        intent.putExtra(Intent.EXTRA_TITLE,
                PeriodicBackup.FILE_PREFIX + Dates.stamp(System.currentTimeMillis()) + suffix);
        createDocLauncher.launch(intent);
    }

    private void writeTo(Uri uri, String kind) {
        AppExecutors.get().query().execute(() -> {
            String error = null;
            try {
                byte[] payload;
                if ("zip".equals(kind)) {
                    payload = FullBackup.buildZip(this);
                } else {
                    payload = CsvWriter.transactionsCsv().getBytes(StandardCharsets.UTF_8);
                }
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) {
                        throw new IllegalStateException(L10n.s(R.string.cannot_write));
                    }
                    out.write(payload);
                    out.flush();
                }
            } catch (Exception e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            final String message = error;
            AppExecutors.get().mainHandler().post(() -> {
                if (message == null) {
                    UiKit.toast(this, R.string.exported);
                } else {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle(L10n.s(R.string.export_failed))
                            .setMessage(message)
                            .setPositiveButton(R.string.confirm, null)
                            .show();
                }
            });
        });
    }

    // ------------------------------------------------------------ 清空数据

    /** step 0 = 第一次确认，step 1 = 最终确认（红色按钮） */
    private void confirmClear(int step) {
        if (step == 0) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(L10n.s(R.string.clear_data_confirm_title))
                    .setMessage(L10n.s(R.string.clear_data_confirm_msg))
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.clear_data_continue, (dialog, which) -> confirmClear(1))
                    .show();
            return;
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(R.string.clear_data_final_title))
                .setMessage(L10n.s(R.string.clear_data_final_msg))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.clear_data_btn, (d, which) -> doClear())
                .show();
        // Android 的 AlertDialog 按钮不能直接改色，弹窗显示后覆写一次
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(getColor(R.color.expense));
    }

    private void doClear() {
        AppExecutors.get().disk().execute(() -> {
            long ledger = -1L;
            String error = null;
            try {
                ledger = com.jseasycount.data.DataReset.wipeAll();
            } catch (Exception e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            final long newLedger = ledger;
            final String message = error;
            AppExecutors.get().mainHandler().post(() -> {
                if (message != null) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle(L10n.s(R.string.clear_data_failed))
                            .setMessage(message)
                            .setPositiveButton(R.string.confirm, null)
                            .show();
                    return;
                }
                if (newLedger > 0) {
                    UiState.setLedger(this, newLedger);
                }
                UiState.bumpData();
                UiKit.toast(this, R.string.clear_data_done);
            });
        });
    }

    // ------------------------------------------------------------ 全量恢复

    private void confirmRestore(Uri uri) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(R.string.backup_restore_confirm_title))
                .setMessage(L10n.s(R.string.backup_restore_confirm_msg))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.backup_restore_btn, (dialog, which) -> restore(uri))
                .show();
    }

    private void restore(Uri uri) {
        AppExecutors.get().query().execute(() -> {
            String error = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    throw new IllegalStateException(L10n.s(R.string.import_cannot_read));
                }
                FullBackup.restore(this, in);
            } catch (Exception e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            final String message = error;
            AppExecutors.get().mainHandler().post(() -> {
                if (message != null) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle(L10n.s(R.string.backup_restore_failed))
                            .setMessage(message)
                            .setPositiveButton(R.string.confirm, null)
                            .show();
                    return;
                }
                new MaterialAlertDialogBuilder(this)
                        .setTitle(L10n.s(R.string.backup_restore_done))
                        .setCancelable(false)
                        .setPositiveButton(R.string.restart_now, (dialog, which) -> restartApp())
                        .show();
            });
        });
    }

    /** 设置与数据整体换过之后，重启进程让主题色、语言、账本全部重新装载。 */
    private void restartApp() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        binding.getRoot().postDelayed(() -> Runtime.getRuntime().exit(0), 400);
    }

    // ------------------------------------------------------------ 定期备份

    private void showPeriodicDialog() {
        Prefs prefs = Prefs.get(this);
        pendingTree = prefs.autoBackupTree();
        pendingDays = prefs.autoBackupDays();
        pendingKeep = prefs.autoBackupKeep();

        periodicBinding = DialogPeriodicBackupBinding.inflate(getLayoutInflater());
        periodicBinding.folderValue.setText(folderLabel(pendingTree));
        periodicBinding.daysValue.setText(L10n.fmt(R.string.backup_cycle_value, pendingDays));
        periodicBinding.keepValue.setText(L10n.fmt(R.string.backup_keep_value, pendingKeep));
        periodicBinding.lastValue.setText(prefs.autoBackupLast() <= 0
                ? L10n.s(R.string.backup_never)
                : L10n.fmt(R.string.backup_last,
                L10n.dateTime(prefs.autoBackupLast())));
        // 失败过的备份必须让用户看见：上次尝试的时间 + 原因，否则「一直不备份」永远是静默的
        String backupError = prefs.autoBackupError();
        if (backupError.isEmpty()) {
            periodicBinding.lastError.setVisibility(View.GONE);
        } else {
            periodicBinding.lastError.setVisibility(View.VISIBLE);
            periodicBinding.lastError.setText(L10n.fmt(R.string.backup_fail_line, backupError,
                    L10n.dateTime(Math.max(prefs.autoBackupLastTry(), prefs.autoBackupLast()))));
        }
        periodicBinding.disable.setVisibility(prefs.autoBackupEnabled() ? View.VISIBLE : View.GONE);

        periodicBinding.pickFolder.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            openTreeLauncher.launch(intent);
        });
        periodicBinding.pickDays.setOnClickListener(v -> askDays());
        periodicBinding.pickKeep.setOnClickListener(v -> askKeep());
        periodicBinding.viewAll.setOnClickListener(v -> showBackupList());

        periodicDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(R.string.backup_periodic))
                .setView(periodicBinding.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .create();
        // 保存要先在后台探一次目录能不能写，所以自己接管按钮点击：
        // 校验不过时弹窗留在原地并提示原因，不会出现「保存成功但其实每分钟失败」
        periodicDialog.setOnShowListener(d -> periodicDialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> savePeriodic()));
        periodicDialog.show();

        periodicBinding.disable.setOnClickListener(v -> {
            prefs.setAutoBackupEnabled(false);
            prefs.setAutoBackupFails(0);
            prefs.setAutoBackupError("");
            PeriodicBackup.schedule(this);
            if (periodicDialog != null) {
                periodicDialog.dismiss();
            }
            buildContent();
            UiKit.toast(this, R.string.backup_disabled);
        });
    }

    private void askDays() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(pendingDays));
        input.setSelection(input.getText().length());
        input.setHint(R.string.backup_cycle_hint);
        int pad = UiKit.dp(this, 20);
        input.setPadding(pad, pad / 2, pad, pad / 2);

        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(R.string.backup_cycle_label))
                .setView(input)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm, (dialog, which) -> {
                    int days;
                    try {
                        days = Integer.parseInt(input.getText().toString().trim());
                    } catch (NumberFormatException e) {
                        days = 7;
                    }
                    pendingDays = Math.max(1, Math.min(365, days));
                    if (periodicBinding != null) {
                        periodicBinding.daysValue.setText(
                                L10n.fmt(R.string.backup_cycle_value, pendingDays));
                    }
                })
                .show();
    }

    private void askKeep() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(pendingKeep));
        input.setSelection(input.getText().length());
        input.setHint(R.string.backup_keep_hint);
        int pad = UiKit.dp(this, 20);
        input.setPadding(pad, pad / 2, pad, pad / 2);

        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(R.string.backup_keep_label))
                .setView(input)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm, (dialog, which) -> {
                    int keep;
                    try {
                        keep = Integer.parseInt(input.getText().toString().trim());
                    } catch (NumberFormatException e) {
                        keep = 5;
                    }
                    // 1～50 份：太少没有回退余地，太多把目录塞满
                    pendingKeep = Math.max(1, Math.min(50, keep));
                    if (periodicBinding != null) {
                        periodicBinding.keepValue.setText(
                                L10n.fmt(R.string.backup_keep_value, pendingKeep));
                    }
                })
                .show();
    }

    private void savePeriodic() {
        if (pendingTree == null || pendingTree.isEmpty()) {
            UiKit.toast(this, R.string.backup_need_folder);
            return;
        }
        final String tree = pendingTree;
        final int days = pendingDays;
        final int keep = pendingKeep;
        // 探针写盘要碰 DocumentsProvider，放后台线程，避免云端目录触发主线程网络异常
        AppExecutors.get().query().execute(() -> {
            final String error = PeriodicBackup.probe(this, tree);
            AppExecutors.get().mainHandler().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (error != null) {
                    // 目录写不进去就别保存：否则又会变成一个每分钟失败一次的闹钟
                    UiKit.toastLong(this, error);
                    if (periodicBinding != null) {
                        periodicBinding.lastError.setVisibility(View.VISIBLE);
                        periodicBinding.lastError.setText(L10n.fmt(R.string.backup_fail_line,
                                error, L10n.dateTime(System.currentTimeMillis())));
                    }
                    return;
                }
                applyPeriodic(tree, days, keep);
            });
        });
    }

    private void applyPeriodic(String tree, int days, int keep) {
        Prefs prefs = Prefs.get(this);
        prefs.setAutoBackupTree(tree);
        prefs.setAutoBackupDays(days);
        prefs.setAutoBackupKeep(keep);
        prefs.setAutoBackupEnabled(true);
        prefs.setAutoBackupFails(0);
        prefs.setAutoBackupError("");
        if (prefs.autoBackupLast() <= 0) {
            prefs.setAutoBackupLast(System.currentTimeMillis());
        }
        if (periodicDialog != null && periodicDialog.isShowing()) {
            periodicDialog.dismiss();
        }
        PeriodicBackup.schedule(this);
        // 数量调小后立即生效：后台按新数量清一次旧包
        AppExecutors.get().disk().execute(() -> {
            int deleted = PeriodicBackup.prune(this);
            AppExecutors.get().mainHandler().post(() -> {
                if (isFinishing() || deleted <= 0) {
                    return;
                }
                UiKit.toast(this, L10n.fmt(R.string.backup_keep_pruned, deleted));
            });
        });
        buildContent();
        UiKit.toast(this, R.string.backup_saved);
    }

    // ------------------------------------------------------------ 查看所有备份

    private void showBackupList() {
        if (Prefs.get(this).autoBackupTree().isEmpty()) {
            UiKit.toast(this, R.string.backup_need_folder);
            return;
        }
        AppExecutors.get().query().execute(() -> {
            final List<PeriodicBackup.BackupFile> files = PeriodicBackup.listBackups(this);
            AppExecutors.get().mainHandler().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                showBackupListDialog(files);
            });
        });
    }

    private void showBackupListDialog(List<PeriodicBackup.BackupFile> files) {
        MaxHeightScrollView scroll = new MaxHeightScrollView(this);
        scroll.setMaxHeightPx((int) (getResources().getDisplayMetrics().heightPixels * 0.5f));
        LinearLayout list = UiKit.column(this);
        int pad = UiKit.dp(this, 20);
        list.setPadding(pad, UiKit.dp(this, 4), pad, UiKit.dp(this, 2));
        scroll.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 条目数量就是「备份数量」上限（≤50），选中只是切高亮，不需要 RecyclerView
        final PeriodicBackup.BackupFile[] selected = new PeriodicBackup.BackupFile[1];
        final List<LinearLayout> rows = new ArrayList<>();

        if (files.isEmpty()) {
            TextView empty = UiKit.body(this, L10n.s(R.string.backup_list_empty), R.color.text_hint, 13f);
            empty.setPadding(0, UiKit.dp(this, 12), 0, UiKit.dp(this, 12));
            list.addView(empty);
        } else {
            for (int i = 0; i < files.size(); i++) {
                if (i > 0) {
                    list.addView(divider());
                }
                LinearLayout row = backupRow(files.get(i));
                rows.add(row);
                list.addView(row);
            }
        }

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.fmt(R.string.backup_list_title, files.size()))
                .setView(scroll)
                .setNeutralButton(R.string.backup_restore_selected, null)
                .setNegativeButton(R.string.close, null)
                .create();
        // 按钮顺序：neutral 在最左、negative 在最右。「用此恢复」选中一行后才可用
        dialog.setOnShowListener(d -> {
            final Button restoreButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            restoreButton.setEnabled(false);
            for (int i = 0; i < rows.size(); i++) {
                final PeriodicBackup.BackupFile file = files.get(i);
                rows.get(i).setOnClickListener(v -> {
                    selected[0] = file;
                    for (int j = 0; j < rows.size(); j++) {
                        setBackupRowSelected(rows.get(j), files.get(j) == file);
                    }
                    restoreButton.setEnabled(true);
                });
            }
            restoreButton.setOnClickListener(v -> {
                if (selected[0] != null) {
                    confirmRestoreFromList(selected[0], dialog);
                }
            });
        });
        dialog.show();
    }

    private LinearLayout backupRow(PeriodicBackup.BackupFile file) {
        LinearLayout row = UiKit.row(this);
        row.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));
        row.setBackgroundResource(R.drawable.bg_row_ripple);

        // 选中样式与「账本管理」保持一致：左侧 7dp 圆点（未选中用 invisible 占位）+ 标题 accent 加粗
        View dot = new View(this);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(
                UiKit.dp(this, 7), UiKit.dp(this, 7));
        dotParams.setMarginEnd(UiKit.dp(this, 9));
        dot.setLayoutParams(dotParams);
        dot.setBackgroundResource(R.drawable.bg_ledger_dot);
        dot.setVisibility(View.INVISIBLE);
        row.addView(dot);

        LinearLayout column = UiKit.column(this);
        column.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView name = UiKit.body(this, file.name, R.color.text_primary, 13f);
        // 备份包名有 30 个字符，宁可折成两行也不要中间省略（前后缀都带信息）
        name.setMaxLines(2);
        column.addView(name);
        TextView sub = UiKit.body(this, L10n.dateTime(file.time) + " · " + sizeLabel(file.size),
                R.color.text_secondary, 11f);
        sub.setAlpha(0.85f);
        sub.setPadding(0, UiKit.dp(this, 3), 0, 0);
        column.addView(sub);
        row.addView(column);
        return row;
    }

    private void setBackupRowSelected(LinearLayout row, boolean selected) {
        row.getChildAt(0).setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        LinearLayout column = (LinearLayout) row.getChildAt(1);
        TextView name = (TextView) column.getChildAt(0);
        name.setTextColor(getColor(selected ? R.color.accent : R.color.text_primary));
        name.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
    }

    /** 列表里选中的备份：二次确认里写清用的是哪一份、会发生什么，再走原来的恢复流程。 */
    private void confirmRestoreFromList(PeriodicBackup.BackupFile file, AlertDialog listDialog) {
        String tree = Prefs.get(this).autoBackupTree();
        if (tree.isEmpty()) {
            UiKit.toast(this, R.string.backup_need_folder);
            return;
        }
        final Uri doc = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree),
                file.documentId);
        new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(R.string.backup_restore_confirm_title))
                .setMessage(L10n.fmt(R.string.backup_restore_confirm_named,
                        file.name, L10n.dateTime(file.time)))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.backup_restore_btn, (dialog, which) -> {
                    if (listDialog != null && listDialog.isShowing()) {
                        listDialog.dismiss();
                    }
                    restore(doc);
                })
                .show();
    }

    private String sizeLabel(long bytes) {
        if (bytes < 0) {
            return "—";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024f);
        }
        return String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f));
    }
}
