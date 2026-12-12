/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.export;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.jseasycount.util.Prefs;

/**
 * 定期备份的闹钟接收器；顺带在开机后恢复闹钟（重启会清掉所有 alarm）。
 */
public class BackupAlarmReceiver extends BroadcastReceiver {

    public static final String ACTION_RUN_BACKUP = "com.jseasycount.RUN_PERIODIC_BACKUP";

    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            PeriodicBackup.schedule(app);
            return;
        }
        final PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                if (Prefs.get(app).autoBackupEnabled()) {
                    PeriodicBackup.runNow(app);
                }
            } catch (Exception ignored) {
                // 原因已由 runNow 记进 Prefs 与日志；下一次按退避间隔重试
            } finally {
                PeriodicBackup.schedule(app);
                pending.finish();
            }
        }, "periodic-backup").start();
    }
}
