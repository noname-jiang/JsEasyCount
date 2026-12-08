/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.export;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import com.jseasycount.util.Dates;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 定期备份：用 AlarmManager 按「周期天数」触发一次全量备份，写完自动排下一次。
 * 不引入 WorkManager，避免额外依赖；备份体积只有几十 KB，跑在广播的异步线程里足够。
 *
 * <p>备份包命名固定为 {@code jseasycount-yyyyMMdd-HHmm.zip}，保留策略按这个时间戳排序，
 * 每次写完新包就把超出「备份数量」的旧包删掉。</p>
 */
public final class PeriodicBackup {

    private static final int REQUEST_CODE = 20251206;

    /** 导出/备份文件名的统一前缀，也是清理旧包时唯一认可的归属标记 */
    public static final String FILE_PREFIX = "jseasycount-";

    public static final String FILE_SUFFIX = ".zip";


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
        String stamp = Dates.stamp(System.currentTimeMillis());
        String name = FILE_PREFIX + stamp + FILE_SUFFIX;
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
        // 存新的之后立刻检查旧包，把超出保留数量的删掉
        prune(context, prefs.autoBackupKeep());
        return name;
    }

    /** 按当前设置清理一次旧备份，返回删掉的个数（用于设置保存后立即生效）。 */
    public static int prune(Context context) {
        return prune(context, Prefs.get(context).autoBackupKeep());
    }

    /**
     * 只清理备份位置里符合命名规则的备份包：按文件名里的时间戳倒序，保留最新 keep 个，
     * 其余删除。目录里用户自己的其它文件一律不碰。
     */
    public static int prune(Context context, int keep) {
        Context app = context.getApplicationContext();
        String tree = Prefs.get(app).autoBackupTree();
        if (tree == null || tree.isEmpty()) {
            return 0;
        }
        Uri treeUri = Uri.parse(tree);
        List<BackupFile> files = listBackups(app.getContentResolver(), treeUri);
        if (files.size() <= Math.max(1, keep)) {
            return 0;
        }
        Collections.sort(files, (left, right) -> Long.compare(right.time, left.time));
        int deleted = 0;
        ContentResolver resolver = app.getContentResolver();
        for (int i = Math.max(1, keep); i < files.size(); i++) {
            Uri doc = DocumentsContract.buildDocumentUriUsingTree(treeUri, files.get(i).documentId);
            try {
                if (DocumentsContract.deleteDocument(resolver, doc)) {
                    deleted++;
                }
            } catch (Exception ignored) {
                // 单个文件删不掉不影响其它包，下次备份再试
            }
        }
        return deleted;
    }

    /** 列出备份目录里符合 {@code jseasycount-yyyyMMdd-HHmm.zip} 命名的文件。 */
    private static List<BackupFile> listBackups(ContentResolver resolver, Uri treeUri) {
        List<BackupFile> files = new ArrayList<>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri,
                DocumentsContract.getTreeDocumentId(treeUri));
        try (Cursor cursor = resolver.query(children, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (cursor == null) {
                return files;
            }
            while (cursor.moveToNext()) {
                String docId = cursor.getString(0);
                String name = cursor.getString(1);
                if (docId == null || name == null) {
                    continue;
                }
                if (!name.startsWith(FILE_PREFIX) || !name.endsWith(FILE_SUFFIX)) {
                    continue;
                }
                files.add(new BackupFile(docId, timeOf(name)));
            }
        } catch (Exception ignored) {
            // 目录读不到（授权被回收等）就当作没有旧包
        }
        return files;
    }

    /** 从文件名里取出备份时间；解析不出来按最旧处理，保证它优先被清理 */
    private static long timeOf(String name) {
        int start = FILE_PREFIX.length();
        int end = name.length() - FILE_SUFFIX.length();
        String stamp = null;
        if (end - start >= Dates.STAMP.length()) {
            stamp = name.substring(start, start + Dates.STAMP.length());
        }
        if (stamp == null) {
            return 0L;
        }
        try {
            SimpleDateFormat format = new SimpleDateFormat(Dates.STAMP, Locale.CHINA);
            format.setLenient(false);
            Date date = format.parse(stamp);
            return date == null ? 0L : date.getTime();
        } catch (Exception e) {
            return 0L;
        }
    }

    private static final class BackupFile {

        final String documentId;

        final long time;

        BackupFile(String documentId, long time) {
            this.documentId = documentId;
            this.time = time;
        }
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent intent = new Intent(context, BackupAlarmReceiver.class);
        intent.setAction(BackupAlarmReceiver.ACTION_RUN_BACKUP);
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
