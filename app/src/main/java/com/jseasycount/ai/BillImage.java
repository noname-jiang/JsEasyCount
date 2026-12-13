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
import java.io.InputStream;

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

    /** 过 Binder 的硬上限留点余量：超过就再压一档 */
    private static final int MAX_BYTES = 700_000;

    private BillImage() {
    }

    /** 读图、缩放、压 JPEG、转 base64；失败抛带文案的异常，由界面直接展示 */
    public static String dataUrl(Context context, Uri uri) throws AiClient.AiException {
        return "data:image/jpeg;base64,"
                + Base64.encodeToString(jpegBytes(context, uri), Base64.NO_WRAP);
    }

    /**
     * 只出 JPEG 字节，不上 base64：本地资源包通过 Binder 收的就是这份字节。
     *
     * <p>Binder 单次事务约 1MB，1280 长边 q80 一般 150–300KB；万一遇到信息量特别大的截图，
     * 就地按 q50 再压一次，绝不把超限的 payload 丢过去。</p>
     */
    public static byte[] jpegBytes(Context context, Uri uri) throws AiClient.AiException {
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
