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
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

/**
 * 记账相关的系统通知：一笔账落地后的结果、分享图片时的解析进度、以及设置页的测试通知。
 *
 * <p>为什么不再用 Toast：分享图片记账时 App 停在后台，系统会直接丢掉后台应用的 Toast
 * （ColorOS 日志就是 Suppressing toast）；既然结果要能看见，四条记账路径就统一都用通知。</p>
 *
 * <p>进度与结果共用一个 id：解析完结果原地替换进度，通知栏里不会堆两条。</p>
 */
public final class RecordNotify {

    private static final String CHANNEL_ID = "record";

    private static final int NOTIFY_ID = 3201;

    private RecordNotify() {
    }

    /** 记账成功：带提示音弹出横幅，点一下回明细页 */
    public static void done(Context context, String text) {
        if (!Prefs.get(context).recordNotify()) {
            return;
        }
        post(context, result(context, L10n.s(R.string.record_notify_title), text));
    }

    /** 分享图片没记成：标题换成「图片记账」，免得误以为账已经记上了 */
    public static void failed(Context context, String text) {
        if (!Prefs.get(context).recordNotify()) {
            return;
        }
        post(context, result(context, L10n.s(R.string.image_record_button), text));
    }

    /** 分享图片的解析进度：不可划掉、不响不弹 */
    public static void progress(Context context) {
        if (!Prefs.get(context).recordNotify()) {
            return;
        }
        NotificationCompat.Builder builder = builder(context)
                .setContentTitle(L10n.s(R.string.image_record_button))
                .setContentText(L10n.s(R.string.image_record_parsing))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setProgress(0, 0, true);
        post(context, builder.build());
    }

    /** 通知管理页的「发一条测试通知」，忽略开关，否则测不出来 */
    public static void test(Context context) {
        post(context, result(context, L10n.s(R.string.record_notify_title),
                L10n.s(R.string.notify_test_text)));
    }

    private static Notification result(Context context, String title, String text) {
        return builder(context)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .build();
    }

    private static NotificationCompat.Builder builder(Context context) {
        ensureChannel(context);
        return new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_glyph_image)
                .setColor(0xFFFFC53D)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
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