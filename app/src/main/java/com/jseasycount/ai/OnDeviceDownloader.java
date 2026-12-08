/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;
import android.os.Handler;

import com.jseasycount.R;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 端侧模型下载：按文件逐个拉取到应用私有目录，支持断点续传与取消。
 *
 * <p>下载器是进程级单例：174 MB 的包不该因为用户退出设置页就中断，所以界面只挂监听，
 * 离开页面只解绑、不停任务；重新进入时通过 {@link #percent()} 恢复进度显示。</p>
 *
 * <p>下载顺序是 {@link OnDeviceModel#FILES}，先小文件后权重；每个文件先写 {@code .part}，
 * 校验长度后再改名，全部拉完才写 {@link OnDeviceModel#MARKER}，所以中途失败不会留下
 * 「看起来可用」的半套模型。模型资源不进 APK，地址全部是官方仓库。</p>
 */
public final class OnDeviceDownloader {

    public interface Listener {

        /** 0-100，回调都在主线程 */
        void onProgress(int percent);

        /** success=false 时 message 是可直接展示的错误文案 */
        void onFinished(boolean success, String message);
    }

    /** 官方仓库：优先 ModelScope，失败的单个文件再回退 Hugging Face 镜像 */
    private static final String[] SOURCES = {
            "https://modelscope.cn/models/MNN/MNN-Pocket-0.3B-MNN/resolve/master/",
            "https://huggingface.co/taobao-mnn/MNN-Pocket-0.3B-MNN/resolve/main/",
    };

    private static final int CONNECT_TIMEOUT_MS = 15_000;

    private static final int READ_TIMEOUT_MS = 60_000;

    private static final OnDeviceDownloader INSTANCE = new OnDeviceDownloader();

    private final Handler main = AppExecutors.get().mainHandler();

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final AtomicBoolean canceled = new AtomicBoolean(false);

    /** 当前在跑的连接，取消时直接断开，read 会抛出来结束循环 */
    private volatile HttpURLConnection active;

    private volatile long doneBytes;

    private volatile boolean running;

    private volatile int percent;

    /** 界面监听用弱引用，页面销毁不会拦住 Activity 回收 */
    private WeakReference<Listener> listener;

    private OnDeviceDownloader() {
    }

    public static OnDeviceDownloader get() {
        return INSTANCE;
    }

    public boolean isRunning() {
        return running;
    }

    public int percent() {
        return percent;
    }

    /** 挂上界面监听；正在下载的话立刻回一次当前进度，便于重新进入页面时续上显示 */
    public void setListener(Listener value) {
        listener = value == null ? null : new WeakReference<>(value);
        if (value != null && running) {
            value.onProgress(percent);
        }
    }

    public void clearListener() {
        listener = null;
    }

    /** 开始下载；已经在跑就直接复用，不重复拉 */
    public void start(Context context) {
        if (running) {
            return;
        }
        Context app = context.getApplicationContext();
        running = true;
        canceled.set(false);
        doneBytes = 0L;
        percent = 0;
        executor.execute(() -> {
            boolean success = false;
            String message = "";
            try {
                File root = OnDeviceModel.dir(app);
                if (!root.exists() && !root.mkdirs()) {
                    throw new IOException("cannot create " + root);
                }
                for (String name : OnDeviceModel.FILES) {
                    if (canceled.get()) {
                        throw new CanceledException();
                    }
                    download(name, new File(root, name));
                    // 每完成一个文件就刷新一次进度，避免等最后一个大文件时才跳动
                    publish(computePercent());
                }
                writeMarker(root);
                success = true;
                publish(100);
            } catch (CanceledException e) {
                message = L10n.s(R.string.ondevice_download_canceled);
            } catch (Exception e) {
                message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            running = false;
            final boolean ok = success;
            final String result = message;
            main.post(() -> notifyFinished(ok, result));
        });
    }

    /** 用户主动取消：断开连接，保留下载了一半的 .part，下次接着下 */
    public void cancel() {
        canceled.set(true);
        HttpURLConnection connection = active;
        if (connection != null) {
            try {
                connection.disconnect();
            } catch (Exception ignored) {
                // 已经断开
            }
        }
    }

    // ---- 单文件 ----

    private void download(String name, File target) throws IOException {
        // 已下载过（上次失败在后面的文件）就直接跳过
        if (target.exists() && target.length() > 0) {
            doneBytes += target.length();
            return;
        }
        File part = new File(target.getParentFile(), name + ".part");
        Exception last = null;
        for (String base : SOURCES) {
            if (canceled.get()) {
                throw new CanceledException();
            }
            try {
                fetch(base + name, part, name);
                if (!part.renameTo(target)) {
                    throw new IOException("cannot rename " + part.getName());
                }
                return;
            } catch (CanceledException e) {
                throw e;
            } catch (Exception e) {
                last = e;
            }
        }
        throw last instanceof IOException ? (IOException) last
                : new IOException(last == null ? "download failed" : last.getMessage());
    }

    /** 带 Range 的下载：服务器支持 206 就续传，返回 200 就从头覆盖 */
    private void fetch(String url, File part, String name) throws IOException {
        long existing = part.exists() ? part.length() : 0L;
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        active = connection;
        try {
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Accept", "*/*");
            connection.setRequestProperty("User-Agent", "JsEasyCount/Android");
            if (existing > 0) {
                connection.setRequestProperty("Range", "bytes=" + existing + "-");
            }
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK && code != 206) {
                throw new IOException("HTTP " + code + " for " + name);
            }
            boolean append = code == 206 && existing > 0;
            long base = append ? existing : 0L;
            if (!append) {
                // 服务器不支持续传：已经把半截文件当进度算过了，这里扣回来
                doneBytes -= Math.max(0L, part.exists() ? part.length() : 0L);
            }
            long contentLength = connection.getContentLengthLong();

            try (InputStream in = connection.getInputStream();
                 FileOutputStream out = new FileOutputStream(part, append)) {
                byte[] buffer = new byte[64 * 1024];
                long read = 0L;
                int lastPercent = -1;
                while (true) {
                    if (canceled.get()) {
                        throw new CanceledException();
                    }
                    int count = in.read(buffer);
                    if (count <= 0) {
                        break;
                    }
                    out.write(buffer, 0, count);
                    read += count;
                    doneBytes += count;
                    int value = computePercent();
                    if (value != lastPercent) {
                        lastPercent = value;
                        publish(value);
                    }
                }
                if (contentLength > 0 && read < contentLength) {
                    // 连接被中途掐断：保留 .part 下次续传
                    throw new IOException("incomplete " + name + " (" + read + "/" + contentLength + ")");
                }
                if (read == 0 && base == 0) {
                    throw new IOException("empty " + name);
                }
            }
        } finally {
            active = null;
            connection.disconnect();
        }
    }

    private void writeMarker(File root) throws IOException {
        JSONObject marker = new JSONObject();
        try {
            marker.put("id", OnDeviceModel.ID);
            marker.put("name", OnDeviceModel.NAME);
            marker.put("installedAt", System.currentTimeMillis());
            marker.put("bytes", OnDeviceModel.sizeOf(root));
        } catch (Exception ignored) {
            // 标记文件只用于判断完整性，字段写不全也不影响
        }
        File file = new File(root, OnDeviceModel.MARKER);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(marker.toString().getBytes("UTF-8"));
        }
    }

    /** 原始进度（只算到 99），对外统一从 {@link #percent()} 读 */
    private int computePercent() {
        int value = (int) (doneBytes * 100L / OnDeviceModel.NOMINAL_BYTES);
        // 没真正写完之前最多显示 99%，完成时统一到 100
        return Math.max(0, Math.min(99, value));
    }

    private void publish(int value) {
        percent = Math.max(percent, value);
        main.post(() -> {
            Listener target = listener == null ? null : listener.get();
            if (target != null) {
                target.onProgress(percent);
            }
        });
    }

    private void notifyFinished(boolean success, String message) {
        Listener target = listener == null ? null : listener.get();
        if (target != null) {
            target.onFinished(success, message);
        }
    }

    /** 取消用异常跳出去，和网络错误分开处理 */
    private static final class CanceledException extends IOException {

        CanceledException() {
            super("canceled");
        }
    }
}
