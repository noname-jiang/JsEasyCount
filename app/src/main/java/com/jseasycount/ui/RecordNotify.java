/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import com.jseasycount.R;
import com.jseasycount.ui.ai.RecordFix;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

/**
 * 记账相关的系统通知：后台解析进度、记账结果、解析失败后点开手动补全、以及设置页的测试通知。
 *
 * <p>所有通知共用渠道 {@code record} 与 {@code NOTIFY_ID 3201}，同一时刻通知栏只有一条：
 * 进度（不可划掉）→ 结果 / 失败补全，原地替换不堆条。</p>
 */
public final class RecordNotify {

    private static final String CHANNEL_ID = "record";

    private static final int NOTIFY_ID = 3201;

    /** 「点通知去手动补全」的 PendingIntent 请求码，与「点通知回首页」的 0 区分 */
    private static final int REQ_FIX = 1;

    private RecordNotify() {
    }

    /** 记账成功：带提示音弹出横幅，点一下回明细页；受「记账通知」开关控制 */
    public static void done(Context context, String text) {
        if (Prefs.get(context).recordNotify()) {
            postResult(context, L10n.s(R.string.record_notify_title), text, null);
        }
    }

    /** 后台解析 / 识别进度：不响不弹不可划掉；受「记账通知」开关控制 */
    public static void progress(Context context, String text) {
        if (!Prefs.get(context).recordNotify()) {
            return;
        }
        NotificationCompat.Builder builder = builder(context,
                L10n.s(R.string.record_notify_progress_title), text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setProgress(0, 0, true);
        post(context, builder.build());
    }

    /**
     * 解析失败但可以手动补全：点通知拉起弹窗，带着原文与（图片记账时的）原图。
     * 不检查「记账通知」开关——失败时界面已收起，这条通知是用户唯一能发现并补全的入口。
     */
    public static void needsFix(Context context, String title, String text) {
        PendingIntent fix = PendingIntent.getActivity(context, REQ_FIX, RecordFix.intent(context),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        postResult(context, title, text, fix);
    }

    /** 无法手动补全的失败（如分享进来的图读不出来）：只提示，点一下回首页 */
    public static void failed(Context context, String title, String text) {
        postResult(context, title, text, null);
    }

    /** 通知管理页的「发一条测试通知」，忽略开关，否则测不出来 */
    public static void test(Context context) {
        failed(context, L10n.s(R.string.record_notify_title),
                L10n.s(R.string.notify_test_text));
    }

    /** 用户已经点进来处理过了：收起那条失败 / 进度通知 */
    public static void cancel(Context context) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            try {
                manager.cancel(NOTIFY_ID);
            } catch (Exception ignored) {
                // 取消失败不影响记账本身
            }
        }
    }

    /** 结果类通知（成功 / 失败 / 测试）共用：大文本、点了自动消失；有 action 就覆盖默认的「回首页」 */
    private static void postResult(Context context, String title, String text,
                                   PendingIntent action) {
        NotificationCompat.Builder builder = builder(context, title, text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true);
        if (action != null) {
            builder.setContentIntent(action);
        }
        post(context, builder.build());
    }

    private static NotificationCompat.Builder builder(Context context, String title, String text) {
        ensureChannel(context);
        return new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_glyph_image)
                .setColor(0xFFFFC53D)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(openApp(context));
    }

    private static PendingIntent openApp(Context context) {
        Intent intent = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void post(Context context, Notification notification) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        // 通知权限被关时 notify 会抛，这里吞掉：认账结果在 App 里照样能查到
        try {
            manager.notify(NOTIFY_ID, notification);
        } catch (Exception ignored) {
            // 同上，提示失败不该影响记账本身
        }
    }

    /** 1.6.2 测试期的「图片记账」渠道已并入记账通知，启动时删掉，免得系统设置里留一条死渠道 */
    public static void cleanupOldChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.deleteNotificationChannel("image_record");
        }
    }

    private static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                L10n.s(R.string.record_notify_channel),
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(L10n.s(R.string.record_notify_channel_desc));
        channel.setShowBadge(false);
        channel.enableVibration(true);
        manager.createNotificationChannel(channel);
    }
}