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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 账单截图 → data URI。
 *
 * <p>截图动辄 1080×2400、原图 PNG 两三兆：按长边 1280 采样再压 JPEG 80，
 * 一般落在 150–300KB，识别精度够，上传和模型侧计费都省。</p>
 *
 * <p>图只在这里过一次内存：从相册的 content:// 直接读流解码，用完立刻 recycle，
 * 既不复制到私有目录、也不写缓存——记账只需要那几个字段，原图没有留存的必要。</p>
 */
public final class BillImage {

    /** 长边上限：再大对识别没有帮助，只会让请求体变重、模型侧的图像 token 变多 */
    private static final int MAX_SIDE = 1280;

    private static final int QUALITY = 80;

    /** 超过就再压一档：base64 会膨胀三分之一，留给请求体的余量要留足 */
    private static final int MAX_BYTES = 700_000;

    private BillImage() {
    }

    /** 读图、缩放、压 JPEG、转 base64；失败抛带文案的异常，由界面直接展示 */
    public static String dataUrl(Context context, Uri uri) throws AiClient.AiException {
        return "data:image/jpeg;base64,"
                + Base64.encodeToString(jpegBytes(context, uri), Base64.NO_WRAP);
    }

    /**
     * 把压缩后的 JPEG 存到指定文件，供识别失败后弹窗里预览原图。
     *
     * <p>只在失败路径调用；写盘前先按长边 1280 / q80 压过，通常 150–300KB。
     * 失败时删掉半截文件并返回 false，弹窗就不显示图片区域。</p>
     */
    public static boolean saveJpeg(Context context, Uri uri, File target) {
        if (context == null || uri == null || target == null) {
            return false;
        }
        try {
            byte[] bytes = jpegBytes(context, uri);
            File parent = target.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            try (OutputStream out = new FileOutputStream(target)) {
                out.write(bytes);
            }
            return target.length() > 0;
        } catch (Exception e) {
            if (target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
            return false;
        }
    }

    /**
     * 只出 JPEG 字节，不上 base64。
     *
     * <p>长边 1280、质量 80 一般 150–300KB；万一遇到信息量特别大的截图，
     * 就地按 q50 再压一次，避免请求体过大。</p>
     */
    private static byte[] jpegBytes(Context context, Uri uri) throws AiClient.AiException {
        Bitmap bitmap = null;
        try {
            bitmap = bitmap(context, uri, MAX_SIDE);
            if (bitmap == null) {
                throw new AiClient.AiException("IMAGE_DECODE_FAILED");
            }
            byte[] bytes = compress(bitmap, QUALITY);
            if (bytes.length > MAX_BYTES) {
                bytes = compress(bitmap, 50);
            }
            return bytes;
        } catch (AiClient.AiException e) {
            throw e;
        } catch (Exception e) {
            throw new AiClient.AiException("IMAGE_DECODE_FAILED");
        } finally {
            recycle(bitmap);
        }
    }

    private static byte[] compress(Bitmap bitmap, int quality) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out);
        return out.toByteArray();
    }

    private static void recycle(Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }

    private static Bitmap bitmap(Context context, Uri uri, int maxSide) throws Exception {
        // 第一遍只读尺寸：截图长边两千多像素，直接整张解码在低端机上就 OOM 了
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                return null;
            }
            BitmapFactory.decodeStream(in, null, bounds);
        }
        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        if (longest <= 0) {
            return null;
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        options.inSampleSize = 1;
        while (longest / (options.inSampleSize * 2) >= maxSide) {
            options.inSampleSize *= 2;
        }

        Bitmap decoded;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                return null;
            }
            decoded = BitmapFactory.decodeStream(in, null, options);
        }
        if (decoded == null) {
            return null;
        }

        int w = decoded.getWidth();
        int h = decoded.getHeight();
        int side = Math.max(w, h);
        if (side <= maxSide) {
            return decoded;
        }
        float scale = (float) maxSide / side;
        Bitmap scaled = Bitmap.createScaledBitmap(decoded,
                Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
        if (scaled != decoded) {
            decoded.recycle();
        }
        return scaled;
    }
}
