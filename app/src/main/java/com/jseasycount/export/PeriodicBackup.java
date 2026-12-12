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
import android.util.Log;

import com.jseasycount.util.Dates;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

import java.io.FileNotFoundException;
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
 *
 * <p>写入失败不再静默：失败原因记进 Prefs，弹窗里会显示「备份失败：xxx」，同时按
 * 1 分钟 → 2 → 4 …（封顶 6 小时或一个周期）退避重试，避免每分钟唤醒一次设备。</p>
 */
public final class PeriodicBackup {

    private static final String TAG = "PeriodicBackup";

    private static final int REQUEST_CODE = 20251206;

    /** 导出/备份文件名的统一前缀，也是清理旧包时唯一认可的归属标记 */
    public static final String FILE_PREFIX = "jseasycount-";

    public static final String FILE_SUFFIX = ".zip";

    /** 错过周期后的首次补偿：1 分钟 */
    private static final long FIRST_RETRY = 60_000L;

    /** 连续失败时的退避上限：6 小时（周期更短时以周期为准） */
    private static final long MAX_RETRY = 6L * 60L * 60L * 1000L;

    private static final long DAY = 24L * 60L * 60L * 1000L;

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
        long interval = prefs.autoBackupDays() * DAY;
        long base = prefs.autoBackupLast();
        long now = System.currentTimeMillis();
        if (base <= 0) {
            base = now;
            prefs.setAutoBackupLast(base);
        }
        long trigger = base + interval;
        if (trigger <= now) {
            // 已经过期说明上一次没跑成（目录失效、授权被回收、关机错过等），
            // 按连续失败次数退避，而不是每分钟硬顶一次。
            trigger = now + retryDelay(prefs.autoBackupFails(), interval);
        }
        // 非精确闹钟：允许系统合并唤醒，账本备份不需要秒级准时
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending);
    }

    /** 首次 1 分钟，之后每失败一次翻倍，封顶 6 小时且不超过正常周期。 */
    private static long retryDelay(int fails, long interval) {
        long delay = FIRST_RETRY;
        int steps = Math.min(Math.max(fails, 0), 8);
        for (int i = 0; i < steps; i++) {
            delay *= 2L;
        }
        long cap = Math.max(FIRST_RETRY, Math.min(MAX_RETRY, interval));
        return Math.min(delay, cap);
    }

    /**
     * 立即执行一次全量备份到已选目录，返回写入的文件名。
     * 失败时抛异常，并已把原因记进 Prefs（弹窗据此提示）。
     */
    public static String runNow(Context context) throws Exception {
        Context app = context.getApplicationContext();
        Prefs prefs = Prefs.get(app);
        prefs.setAutoBackupLastTry(System.currentTimeMillis());
        try {
            String name = write(app, prefs);
            prefs.setAutoBackupLast(System.currentTimeMillis());
            prefs.setAutoBackupFails(0);
            prefs.setAutoBackupError("");
            // 存新的之后立刻检查旧包，把超出保留数量的删掉
            prune(app, prefs.autoBackupKeep());
            return name;
        } catch (Exception e) {
            prefs.setAutoBackupFails(prefs.autoBackupFails() + 1);
            prefs.setAutoBackupError(describe(e));
            Log.w(TAG, "定期备份失败：" + prefs.autoBackupError(), e);
            throw e;
        }
    }

    private static String write(Context app, Prefs prefs) throws Exception {
        String tree = prefs.autoBackupTree();
        if (tree == null || tree.isEmpty()) {
            throw new IllegalStateException(L10n.s(com.jseasycount.R.string.backup_error_no_folder));
        }
        Uri treeUri = Uri.parse(tree);
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(treeUri,
                DocumentsContract.getTreeDocumentId(treeUri));
        String stamp = Dates.stamp(System.currentTimeMillis());
        String name = FILE_PREFIX + stamp + FILE_SUFFIX;
        Uri doc = DocumentsContract.createDocument(app.getContentResolver(), parent,
                "application/zip", name);
        if (doc == null) {
            throw new IllegalStateException(
                    L10n.s(com.jseasycount.R.string.backup_error_create_failed));
        }
        byte[] payload = FullBackup.buildZip(app);
        try (OutputStream out = app.getContentResolver().openOutputStream(doc)) {
            if (out == null) {
                throw new IllegalStateException(L10n.s(com.jseasycount.R.string.cannot_write));
            }
            out.write(payload);
            out.flush();
        }
        return name;
    }

    /**
     * 探一下这个目录是不是真的能写：创建一个临时文件再立刻删掉。
     * 可用返回 null，否则返回可直接展示给用户的失败原因。
     */
    public static String probe(Context context, String tree) {
        Context app = context.getApplicationContext();
        if (tree == null || tree.isEmpty()) {
            return L10n.s(com.jseasycount.R.string.backup_error_no_folder);
        }
        Uri doc = null;
        try {
            Uri treeUri = Uri.parse(tree);
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri));
            String name = FILE_PREFIX + "probe-" + System.currentTimeMillis() + ".tmp";
            doc = DocumentsContract.createDocument(app.getContentResolver(), parent,
                    "application/octet-stream", name);
            if (doc == null) {
                return L10n.s(com.jseasycount.R.string.backup_error_create_failed);
            }
            return null;
        } catch (Exception e) {
            return describe(e);
        } finally {
            if (doc != null) {
                try {
                    DocumentsContract.deleteDocument(app.getContentResolver(), doc);
                } catch (Exception ignored) {
                    // 临时文件删不掉不影响使用：它不叫 jseasycount-*.zip，不会被当成备份包
                }
            }
        }
    }

    /** 把底层异常翻译成用户能看懂的一句话。 */
    private static String describe(Exception e) {
        if (e instanceof SecurityException) {
            return L10n.s(com.jseasycount.R.string.backup_error_permission);
        }
        if (e instanceof FileNotFoundException) {
            return L10n.s(com.jseasycount.R.string.backup_error_missing_folder);
        }
        String raw = e.getMessage();
        if (raw != null && !raw.trim().isEmpty()) {
            String lower = raw.toLowerCase(Locale.US);
            if (lower.contains("not found") || lower.contains("no such file")
                    || lower.contains("doesn't exist") || lower.contains("enoent")) {
                return L10n.s(com.jseasycount.R.string.backup_error_missing_folder);
            }
            if (lower.contains("invalid uri") || lower.contains("unsupported")
                    || lower.contains("unknown document")) {
                return L10n.s(com.jseasycount.R.string.backup_error_tree_bad);
            }
            return raw;
        }
        return e.getClass().getSimpleName();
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
        // 复用 listBackups：没配目录时它返回空表，已按时间倒序，最新的在前
        List<BackupFile> files = listBackups(context);
        if (files.size() <= Math.max(1, keep)) {
            return 0;
        }
        Uri treeUri = Uri.parse(Prefs.get(app).autoBackupTree());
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

    /** 列出备份目录里现有的备份包（按时间倒序，最新的在前）；没配置目录时返回空表。 */
    public static List<BackupFile> listBackups(Context context) {
        Context app = context.getApplicationContext();
        String tree = Prefs.get(app).autoBackupTree();
        if (tree == null || tree.isEmpty()) {
            return new ArrayList<>();
        }
        List<BackupFile> files = listBackups(app.getContentResolver(), Uri.parse(tree));
        Collections.sort(files, (left, right) -> Long.compare(right.time, left.time));
        return files;
    }

    /** 列出备份目录里符合 {@code jseasycount-yyyyMMdd-HHmm.zip} 命名的文件。 */
    private static List<BackupFile> listBackups(ContentResolver resolver, Uri treeUri) {
        List<BackupFile> files = new ArrayList<>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri,
                DocumentsContract.getTreeDocumentId(treeUri));
        try (Cursor cursor = resolver.query(children, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE}, null, null, null)) {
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
                long size = cursor.isNull(2) ? -1L : cursor.getLong(2);
                files.add(new BackupFile(docId, name, timeOf(name), size));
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

    /** 目录里的一个备份包：给清理和「查看所有备份」共用。 */
    public static final class BackupFile {

        public final String documentId;

        public final String name;

        /** 由文件名解析出的备份时间；解析失败为 0 */
        public final long time;

        /** 文件大小（字节），provider 不提供时为 -1 */
        public final long size;

        BackupFile(String documentId, String name, long time, long size) {
            this.documentId = documentId;
            this.name = name;
            this.time = time;
            this.size = size;
        }
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent intent = new Intent(context, BackupAlarmReceiver.class);
        intent.setAction(BackupAlarmReceiver.ACTION_RUN_BACKUP);
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
