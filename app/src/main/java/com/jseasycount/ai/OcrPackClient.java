/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.IBinder;

import com.jseasycount.ocrpack.IOcrPack;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 本地 OCR 资源包的客户端。
 *
 * <p>资源包是另一个同签名的 APK（{@code com.jseasycount.ocr}），内含 ML Kit 中文 bundled 模型。
 * 主包只关心三件事：装没装、能不能用、把文字拿回来。所以这里先按包管理器查状态
 * （签名、版本、协议），确认可用才 bindService——不靠「调一下试试」来判断，失败一次就是几百毫秒。</p>
 *
 * <p>图片是压缩好的 JPEG 字节，直接过 Binder；资源包那侧解码、识别、recycle，全程不落盘。
 * 任何一步失败（没装、签名不符、版本过旧、连接超时、进程被杀）都归一化成异常或
 * {@link State}，由调用方决定回退在线，绝不让记账卡住。</p>
 */
public final class OcrPackClient {

    /** 资源包的包名，与 :ocrpack 模块的 applicationId 对应 */
    public static final String PACKAGE = "com.jseasycount.ocr";

    private static final String SERVICE = "com.jseasycount.ocrpack.OcrService";

    /** 协议版本：资源包返回的首行标记，和 versionCode 分开，便于以后加字段 */
    private static final String PROTOCOL = "v1";

    /** 低于这个 versionCode 的资源包不认 */
    private static final int MIN_VERSION_CODE = 1;

    /** bind 超时：正常 30~80ms 就回来了，4 秒还没连上基本是被系统拦了 */
    private static final long BIND_TIMEOUT_MS = 4000L;

    /** 资源包状态：UI 与识别链路共用同一套判断 */
    public enum State {
        /** 没装 */
        NOT_INSTALLED,
        /** 装了但版本低于要求 */
        OUTDATED,
        /** 装了但签名和主包不一致（被换包），不可调用 */
        SIGNATURE_MISMATCH,
        /** 可用 */
        READY
    }

    /** 识别结果：文字行 + 原图尺寸（尺寸用来丢掉顶部状态栏那条） */
    public static final class Ocr {

        public final List<LocalBillParser.Line> lines;

        public final int width;

        public final int height;

        Ocr(List<LocalBillParser.Line> lines, int width, int height) {
            this.lines = lines;
            this.width = width;
            this.height = height;
        }
    }

    private OcrPackClient() {
    }

    public static State state(Context context) {
        PackageInfo info;
        try {
            info = context.getPackageManager().getPackageInfo(PACKAGE,
                    signingFlags());
        } catch (PackageManager.NameNotFoundException e) {
            return State.NOT_INSTALLED;
        } catch (Exception e) {
            return State.NOT_INSTALLED;
        }
        if (!sameSignature(context, info)) {
            return State.SIGNATURE_MISMATCH;
        }
        long code = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
        return code >= MIN_VERSION_CODE ? State.READY : State.OUTDATED;
    }

    public static boolean ready(Context context) {
        return state(context) == State.READY;
    }

    /**
     * 调资源包读图；只做一次，不做重试。
     *
     * @throws Exception 没装 / 连接失败 / 资源包内部报错，都由调用方兜底
     */
    public static Ocr read(Context context, byte[] jpeg) throws Exception {
        if (!ready(context)) {
            throw new IllegalStateException("ocr pack not ready");
        }
        Context app = context.getApplicationContext();
        final IOcrPack[] ref = new IOcrPack[1];
        final CountDownLatch latch = new CountDownLatch(1);
        ServiceConnection connection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                ref[0] = IOcrPack.Stub.asInterface(service);
                latch.countDown();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                ref[0] = null;
            }
        };
        Intent intent = new Intent().setComponent(new ComponentName(PACKAGE, SERVICE));
        if (!app.bindService(intent, connection, Context.BIND_AUTO_CREATE)) {
            throw new IllegalStateException("ocr pack bind failed");
        }
        try {
            if (!latch.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS) || ref[0] == null) {
                throw new IllegalStateException("ocr pack connect timeout");
            }
            long t0 = System.currentTimeMillis();
            Ocr ocr = parse(ref[0].recognize(jpeg));
            android.util.Log.d("JsSpeed", "local ocr ms=" + (System.currentTimeMillis() - t0)
                    + " lines=" + ocr.lines.size());
            return ocr;
        } finally {
            try {
                app.unbindService(connection);
            } catch (Exception ignored) {
                // 进程刚被杀时 unbind 会抛，忽略
            }
        }
    }

    /** 协议首行是 {@code v1\t宽\t高}，之后每行 {@code 文本\tleft\ttop\tright\tbottom} */
    private static Ocr parse(String raw) {
        if (raw == null || raw.isEmpty()) {
            throw new IllegalStateException("empty ocr result");
        }
        String[] rows = raw.split("\n");
        String[] header = rows[0].split("\t");
        if (header.length < 3 || !PROTOCOL.equals(header[0])) {
            throw new IllegalStateException("bad ocr protocol");
        }
        int width = parseInt(header[1]);
        int height = parseInt(header[2]);
        List<LocalBillParser.Line> lines = new ArrayList<>();
        for (int i = 1; i < rows.length; i++) {
            String[] cells = rows[i].split("\t");
            if (cells.length < 5) {
                continue;
            }
            String text = cells[0];
            if (text.trim().isEmpty()) {
                continue;
            }
            lines.add(new LocalBillParser.Line(text,
                    parseInt(cells[1]), parseInt(cells[2]), parseInt(cells[3]), parseInt(cells[4])));
        }
        return new Ocr(lines, width, height);
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    @SuppressWarnings("deprecation")
    private static int signingFlags() {
        return Build.VERSION.SDK_INT >= 28
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
    }

    /** 资源包必须和主包同一把证书，否则不认（防止有人塞个假包骗走截图） */
    @SuppressWarnings("deprecation")
    private static boolean sameSignature(Context context, PackageInfo info) {
        byte[] own = digestOf(context, context.getPackageName());
        byte[] other = digestOf(info);
        return own != null && other != null && MessageDigest.isEqual(own, other);
    }

    @SuppressWarnings("deprecation")
    private static byte[] digestOf(Context context, String pkg) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(pkg, signingFlags());
            return digestOf(info);
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static byte[] digestOf(PackageInfo info) {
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
}
