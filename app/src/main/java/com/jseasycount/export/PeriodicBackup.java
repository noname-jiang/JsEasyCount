/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.export;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.DocumentsContract;

import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 定期备份：用 AlarmManager 按「周期天数」触发一次全量备份，写完自动排下一次。
 * 不引入 WorkManager，避免额外依赖；备份体积只有几十 KB，跑在广播的异步线程里足够。
 */
public final class PeriodicBackup {

    private static final int REQUEST_CODE = 20251206;

    private PeriodicBackup() {
    }

    /** 取消旧闹钟，按当前设置重新排一次。 */
    public static void schedule(Context context) {
        Context app = context.getApplicationContext();
        AlarmManager manager = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) {
            return;
        }
        PendingIntent pending = pendingIntent(app);
        manager.cancel(pending);

        Prefs prefs = Prefs.get(app);
        if (!prefs.autoBackupEnabled()) {
            return;
        }
        long interval = prefs.autoBackupDays() * 24L * 60L * 60L * 1000L;
        long base = prefs.autoBackupLast();
        if (base <= 0) {
            base = System.currentTimeMillis();
            prefs.setAutoBackupLast(base);
        }
        long trigger = base + interval;
        long now = System.currentTimeMillis();
        if (trigger < now) {
            trigger = now + 60_000L;
        }
        // 非精确闹钟：允许系统合并唤醒，账本备份不需要秒级准时
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending);
    }

    /** 立即执行一次全量备份到已选目录，返回写入的文件名；未配置目录时返回 null。 */
    public static String runNow(Context context) throws Exception {
        Context app = context.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        String tree = prefs.autoBackupTree();
        if (tree == null || tree.isEmpty()) {
            return null;
        }
        Uri treeUri = Uri.parse(tree);
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(treeUri,
                DocumentsContract.getTreeDocumentId(treeUri));
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA).format(new Date());
        String name = "jseasycount-" + stamp + ".zip";
        Uri doc = DocumentsContract.createDocument(app.getContentResolver(), parent,
                "application/zip", name);
        if (doc == null) {
            return null;
        }
        byte[] payload = FullBackup.buildZip(app);
        try (OutputStream out = app.getContentResolver().openOutputStream(doc)) {
            if (out == null) {
                throw new IllegalStateException(L10n.s(com.jseasycount.R.string.cannot_write));
            }
            out.write(payload);
            out.flush();
        }
        prefs.setAutoBackupLast(System.currentTimeMillis());
        return name;
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent intent = new Intent(context, BackupAlarmReceiver.class);
        intent.setAction(BackupAlarmReceiver.ACTION_RUN_BACKUP);
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
