/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import com.jseasycount.R;
import com.jseasycount.ui.MainActivity;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

/**
 * 分享图片记账的两条系统通知：解析中挂一条进度，结束后换成结果。
 *
 * <p>为什么要用通知而不是 Toast：分享完界面停在相册或聊天里，本 App 在后台，
 * 系统会直接丢掉后台应用的 Toast（ColorOS 日志里就是 Suppressing toast），
 * 于是用户什么都看不到。通知在后台照样能出。</p>
 *
 * <p>两条用同一个 id：进度那条被结果原地替换，用户不会收到两条堆在一起的通知。</p>
 *
 * <p>进度那条安静（调了也不该响），结果那条走渠道默认提示音、按高优先级弹横幅——
 * 只在通知栏留一条「静默通知」等于没提示。</p>
 */
public final class ImageRecordNotify {

    private static final String CHANNEL_ID = "image_record";

    private static final int NOTIFY_ID = 3201;

    private ImageRecordNotify() {
    }

    /** 解析开始：一条不可划掉的进度通知，不响不弹 */
    public static void progress(Context context) {
        if (!Prefs.get(context).imageRecordNotify()) {
            return;
        }
        ensureChannel(context);
        NotificationCompat.Builder builder = builder(context)
                .setContentText(L10n.s(R.string.image_record_parsing))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setProgress(0, 0, true);
        post(context, builder.build());
    }

    /** 解析结束：进度那条原地换成结果，带提示音弹出横幅，点一下回 App */
    public static void result(Context context, String text) {
        if (!Prefs.get(context).imageRecordNotify()) {
            return;
        }
        ensureChannel(context);
        NotificationCompat.Builder builder = builder(context)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setOngoing(false)
                .setAutoCancel(true);
        post(context, builder.build());
    }

    /** 通知管理页的「发送一条测试通知」，内容与真实结果长得一样 */
    public static void test(Context context) {
        ensureChannel(context);
        String text = L10n.s(R.string.notify_test_text);
        NotificationCompat.Builder builder = builder(context)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true);
        post(context, builder.build());
    }

    private static NotificationCompat.Builder builder(Context context) {
        return new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_glyph_image)
                .setContentTitle(L10n.s(R.string.image_record_notify_title))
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
        // 没给通知权限时 notify 会抛，这里吞掉：识别与落库不因为一条提示而失败
        try {
            manager.notify(NOTIFY_ID, notification);
        } catch (Exception ignored) {
            // 用户关掉了通知，认账结果在 App 里照样能查到
        }
    }

    /** 渠道文案写死在中英两套资源里，跟着 App 语言走 */
    static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                L10n.s(R.string.image_record_notify_channel),
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(L10n.s(R.string.image_record_notify_channel_desc));
        channel.setShowBadge(false);
        channel.enableVibration(true);
        manager.createNotificationChannel(channel);
    }
}