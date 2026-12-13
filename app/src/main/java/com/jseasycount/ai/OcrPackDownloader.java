/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import com.jseasycount.BuildConfig;
import com.jseasycount.R;
import com.jseasycount.ui.UiKit;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * 本地 OCR 资源包的下载、安装与卸载。
 *
 * <p>资源包是独立 APK，不随主包分发：下载到缓存目录，装完立刻删掉，主包不背这 14MB。
 * 装之前先校验「包名 + 签名 + 版本」——签名是安全边界（系统安装器也会再拦一次），
 * 比在代码里写死一个 SHA-256 更可靠，因为不同 ABI 的文件本来就不一样。</p>
 *
 * <p>安装要过系统两道门：本应用得有「安装未知应用」权限，用户还要在系统弹窗里点确认。
 * 所以下载完只负责拉起安装器，装没装成由 {@link OcrPackClient#state} 复查。</p>
 */
public final class OcrPackDownloader {

    /** 进度与结果回调：都在主线程 */
    public interface Listener {

        void onProgress(long done, long total);

        /** @param error 失败码，见本类常量；成功为 null */
        void onResult(String error);
    }

    public static final String ERROR_NETWORK = "NETWORK";

    public static final String ERROR_SIGNATURE = "SIGNATURE";

    public static final String ERROR_NO_URL = "NO_URL";

    public static final String ERROR_INSTALL = "INSTALL";

    public static final String ERROR_PERMISSION = "PERMISSION";

    public static final String ERROR_CANCELLED = "CANCELLED";

    private static final Object LOCK = new Object();

    private static volatile boolean running;

    private static volatile boolean cancelled;

    private static volatile long done;

    private static volatile long total;

    private static volatile Listener listener;

    /** 下完但界面不在前台（或还没给安装权限）：等回到设置页再拉起安装器 */
    private static volatile boolean pendingInstall;

    /** 进度回调统一回主线程 */
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private OcrPackDownloader() {
    }

    public static boolean running() {
        return running;
    }

    public static long done() {
        return done;
    }

    public static long total() {
        return total;
    }

    public static void setListener(Listener value) {
        listener = value;
    }

    public static boolean hasPendingInstall() {
        return pendingInstall;
    }

    public static void clearPendingInstall() {
        pendingInstall = false;
    }

    /** 资源包按 ABI 分开托管，只下当前设备需要的那份 */
    public static String fileName() {
        String abi = preferredAbi();
        return "ocrpack-" + (abi == null ? "arm64-v8a" : abi) + ".apk";
    }

    private static String preferredAbi() {
        if (Build.SUPPORTED_ABIS == null) {
            return null;
        }
        for (String abi : Build.SUPPORTED_ABIS) {
            if ("arm64-v8a".equals(abi) || "armeabi-v7a".equals(abi) || "x86_64".equals(abi)) {
                return abi;
            }
        }
        return null;
    }

    /** 下载大小的粗估，只用于界面提示；按实际打出来的三个 APK 取整 */
    public static String approxSize() {
        return "armeabi-v7a".equals(preferredAbi()) ? "11 MB" : "16 MB";
    }

    /** 下载缓存文件：装完就删，不留在设备上 */
    public static File apkFile(Context context) {
        return new File(context.getCacheDir(), fileName());
    }

    public static void start(Context context, Listener target) {
        synchronized (LOCK) {
            if (running) {
                return;
            }
            running = true;
            cancelled = false;
            done = 0;
            total = 0;
            pendingInstall = false;
            listener = target;
        }
        Context app = context.getApplicationContext();
        new Thread(() -> download(app), "ocr-pack-download").start();
    }

    public static void cancel() {
        cancelled = true;
    }

    private static void download(Context context) {
        String error = null;
        HttpURLConnection connection = null;
        File target = apkFile(context);
        try {
            String base = BuildConfig.OCR_PACK_BASE;
            if (base == null || base.trim().isEmpty()) {
                error = ERROR_NO_URL;
            } else {
                String url = base.endsWith("/") ? base + fileName() : base + "/" + fileName();
                connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setInstanceFollowRedirects(true);
                connection.connect();
                int code = connection.getResponseCode();
                if (code < 200 || code >= 300) {
                    error = ERROR_NETWORK;
                } else {
                    long length = connection.getContentLengthLong();
                    File dir = target.getParentFile();
                    if (dir != null && !dir.exists()) {
                        dir.mkdirs();
                    }
                    try (InputStream in = connection.getInputStream();
                         FileOutputStream out = new FileOutputStream(target)) {
                        byte[] buffer = new byte[8192];
                        long sum = 0;
                        int lastPercent = -1;
                        while (!cancelled) {
                            int read = in.read(buffer);
                            if (read <= 0) {
                                break;
                            }
                            out.write(buffer, 0, read);
                            sum += read;
                            done = sum;
                            total = length;
                            int percent = length > 0 ? (int) (sum * 100 / length) : -1;
                            if (percent != lastPercent) {
                                lastPercent = percent;
                                notifyProgress(sum, length);
                            }
                        }
                        if (cancelled) {
                            error = ERROR_CANCELLED;
                        }
                    }
                    if (error == null && !cancelled) {
                        error = verify(context, target);
                    }
                }
            }
        } catch (Exception e) {
            android.util.Log.w("JsOcr", "download failed: " + e, e);
            error = ERROR_NETWORK;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
            if (cancelled || error != null) {
                // 半截文件留在缓存里会污染下次安装，直接删
                deleteQuietly(target);
            }
            synchronized (LOCK) {
                running = false;
            }
            if (error == null) {
                pendingInstall = true;
            }
            final String result = error;
            notifyResult(result);
        }
    }

    /** 装之前先自检：包名对不对、是不是同一把证书、版本够不够 */
    private static String verify(Context context, File apk) {
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo info = pm.getPackageArchiveInfo(apk.getAbsolutePath(),
                    PackageManager.GET_SIGNING_CERTIFICATES);
            if (info == null || !OcrPackClient.PACKAGE.equals(info.packageName)) {
                return ERROR_SIGNATURE;
            }
            long code = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            if (code < 1) {
                return ERROR_SIGNATURE;
            }
            byte[] theirs = digest(info);
            byte[] ours = digest(context);
            if (theirs == null || ours == null || !MessageDigest.isEqual(theirs, ours)) {
                return ERROR_SIGNATURE;
            }
            return null;
        } catch (Exception e) {
            return ERROR_SIGNATURE;
        }
    }

    @SuppressWarnings("deprecation")
    private static byte[] digest(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo info = pm.getPackageInfo(context.getPackageName(),
                    Build.VERSION.SDK_INT >= 28
                            ? PackageManager.GET_SIGNING_CERTIFICATES
                            : PackageManager.GET_SIGNATURES);
            return digest(info);
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static byte[] digest(PackageInfo info) {
        try {
            Signature[] signatures;
            if (Build.VERSION.SDK_INT >= 28) {
                signatures = info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
            } else {
                signatures = info.signatures;
            }
            if (signatures == null || signatures.length == 0) {
                return null;
            }
            return MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray());
        } catch (Exception e) {
            return null;
        }
    }

    /** 拉起系统安装器；没有「安装未知应用」权限时先带用户去开 */
    public static void install(Context context) {
        if (!canInstall(context)) {
            openInstallPermission(context);
            notifyResult(ERROR_PERMISSION);
            return;
        }
        File apk = apkFile(context);
        if (!apk.exists()) {
            pendingInstall = false;
            notifyResult(ERROR_INSTALL);
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(context,
                    context.getPackageName() + ".fileprovider", apk);
            Intent intent = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception e) {
            notifyResult(ERROR_INSTALL);
        }
    }

    public static boolean canInstall(Context context) {
        if (Build.VERSION.SDK_INT < 26) {
            return true;
        }
        return context.getPackageManager().canRequestPackageInstalls();
    }

    public static void openInstallPermission(Context context) {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + context.getPackageName()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception ignored) {
            // 个别 ROM 没这个入口，用户只能自己找「安装未知应用」设置
        }
    }

    /**
     * 卸载资源包：交给系统卸载器（{@code ACTION_DELETE}）弹二次确认，
     * 这样「确认框文案、风险提示」都由 ROM 自己出，兼容性最好。
     */
    public static void uninstall(Context context) {
        try {
            Intent intent = new Intent(Intent.ACTION_DELETE,
                    Uri.parse("package:" + OcrPackClient.PACKAGE))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception e) {
            // 极少数 ROM 没有卸载入口：给出可操作的提示，别让按钮点了没反应
            android.util.Log.w("JsOcr", "uninstall intent failed: " + e);
            UiKit.toast(context, R.string.ocr_pack_uninstall_failed);
        }
    }

    /** 装完（或启动时）清掉缓存里的 APK，不把安装包留在手机上 */
    public static void cleanup(Context context) {
        deleteQuietly(apkFile(context));
    }

    /**
     * 启动时的保守清理：只在「资源包已经装好、没在下、也没等着装」时删缓存。
     * 三种情况都必须留住文件，否则用户下完切到别处再回来就装不上了。
     */
    public static void cleanupStale(Context context) {
        if (running || pendingInstall) {
            return;
        }
        if (OcrPackClient.ready(context)) {
            cleanup(context);
        }
    }

    private static void deleteQuietly(File file) {
        try {
            if (file != null && file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        } catch (Exception ignored) {
            // 删不掉就算了，下次启动还会再试
        }
    }

    private static void notifyProgress(long sum, long length) {
        final Listener target = listener;
        if (target == null) {
            return;
        }
        MAIN.post(() -> target.onProgress(sum, length));
    }

    private static void notifyResult(String error) {
        final Listener target = listener;
        if (target == null) {
            return;
        }
        MAIN.post(() -> target.onResult(error));
    }
}
