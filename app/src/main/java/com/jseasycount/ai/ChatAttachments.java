/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * AI 对话的附件：直接从 content:// 流式读，不写缓存文件。
 *
 * <p>图片解码成 data URI、文本读成字符串就发走，**磁盘上不留任何副本**，
 * 所以「清空对话」不需要额外扫目录，也不会有卸载/异常退出后的残留。</p>
 */
public final class ChatAttachments {

    /** 文本塞进请求体的上限（字符），超出截断并注明，避免一次请求几十万 token */
    private static final int MAX_TEXT_CHARS = 30_000;

    /** 单张图上限：再大也不像账单，直接拒绝，避免把内存打满 */
    private static final int MAX_IMAGE_BYTES = 12 * 1024 * 1024;

    /** 发给模型的图不需要原图分辨率 */
    private static final int IMAGE_MAX_SIDE = 1024;

    private ChatAttachments() {
    }

    /** 图片 → data URI：长边 1024、JPEG 75，一般 100–250KB */
    public static String imageDataUrl(Context context, Uri uri) throws IOException {
        // 先把字节读进内存再解码：有的 provider 的流不能重复打开，
        // 一次读入既兼容这类 Uri，也省得为了取尺寸再开一次流
        byte[] bytes = readBytes(context, uri, MAX_IMAGE_BYTES);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        if (longest <= 0) {
            throw new IOException("CHAT_ATTACH_IMAGE");
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        // inSampleSize 默认是 0，必须先置 1 再往下乘，否则除零
        options.inSampleSize = 1;
        // 先按 2 的幂降采样，解码出来的图最多是目标的两倍，省内存又不糊
        while (longest / options.inSampleSize > IMAGE_MAX_SIDE * 2) {
            options.inSampleSize *= 2;
        }
        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (bitmap == null) {
            throw new IOException("CHAT_ATTACH_IMAGE");
        }
        Bitmap scaled = bitmap;
        try {
            int side = Math.max(bitmap.getWidth(), bitmap.getHeight());
            if (side > IMAGE_MAX_SIDE) {
                float scale = (float) IMAGE_MAX_SIDE / side;
                scaled = Bitmap.createScaledBitmap(bitmap,
                        Math.max(1, Math.round(bitmap.getWidth() * scale)),
                        Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 75, out);
            return "data:image/jpeg;base64,"
                    + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } finally {
            if (scaled != bitmap) {
                scaled.recycle();
            }
            bitmap.recycle();
        }
    }

    /** 文本 → 字符串；读到上限就停，并留一句说明，不会把整个大文件读进内存 */
    public static String readText(Context context, Uri uri) throws IOException {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                open(context, uri), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append('\n');
                if (builder.length() > MAX_TEXT_CHARS) {
                    builder.setLength(MAX_TEXT_CHARS);
                    builder.append("\n…（已截断）");
                    break;
                }
            }
        }
        return builder.toString();
    }

    private static InputStream open(Context context, Uri uri) throws IOException {
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new IOException("CHAT_ATTACH_OPEN");
        }
        return in;
    }

    private static byte[] readBytes(Context context, Uri uri, int limit) throws IOException {
        try (InputStream in = open(context, uri);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > limit) {
                    throw new IOException("CHAT_ATTACH_TOO_LARGE");
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    /**
     * 1.5 版曾把附件复制到 {@code cacheDir/chat}；现在不再写盘，启动时顺手把这个旧目录删掉，
     * 免得升级用户带着上一版残留的副本。
     */
    public static void cleanupLegacy(Context context) {
        deleteTree(new java.io.File(context.getCacheDir(), "chat"));
    }

    private static void deleteTree(java.io.File file) {
        java.io.File[] children = file == null ? null : file.listFiles();
        if (children != null) {
            for (java.io.File child : children) {
                deleteTree(child);
            }
        }
        if (file != null && file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
