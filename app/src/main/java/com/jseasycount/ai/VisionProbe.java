/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.Base64;

import java.io.ByteArrayOutputStream;

/**
 * 识图能力探针：运行时画一张写着几个数字的小图，转成 data URI 发给模型。
 *
 * <p>不打包测试图片，省掉几十 KB 资源，也避免「图被压缩后认不出」的误判——
 * 生成的图是纯白底黑字，唯一变量就是模型有没有视觉能力。</p>
 */
public final class VisionProbe {

    /** 探针内容；测试时逐位比对，模型回别的数字就算不支持 */
    public static final String DIGITS = "7391";

    private static final int WIDTH = 360;

    private static final int HEIGHT = 140;

    private VisionProbe() {
    }

    public static String dataUrl() {
        Bitmap bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Color.WHITE);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.BLACK);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(96f);
            canvas.drawText(DIGITS, 44f, 108f, paint);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            return "data:image/png;base64,"
                    + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } finally {
            bitmap.recycle();
        }
    }

    /** 模型回复里出现探针数字就算看得懂图；多余文字不算错 */
    public static boolean matched(String reply) {
        return reply != null && reply.contains(DIGITS);
    }
}
