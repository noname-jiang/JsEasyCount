/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ocrpack;

import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.os.Binder;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.MlKit;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;

/**
 * 资源包的全部实现：收一张 JPEG，回一份带坐标的文字行。
 *
 * <p>三点约束：<br>
 * 1）不联网——中文模型 bundled 在包内，GMS 缺失的国产 ROM 也能跑；<br>
 * 2）不落盘——字节进来就地解码、识别完立刻 recycle，全程不碰任何文件；<br>
 * 3）只认主包——signature 权限之外再按 UID 查一次证书，双签名校验。</p>
 */
public class OcrService extends Service {

    private static final String TAG = "JsOcrPack";

    /** 协议版本：主包按它判断「资源包能不能用」，与 versionCode 分开 */
    private static final String PROTOCOL = "v1";

    /** 单次识别上限，超时就算失败，由主包回退在线 */
    private static final long TIMEOUT_SECONDS = 20;

    private static TextRecognizer recognizer;

    private volatile String ownDigest;

    private final IOcrPack.Stub binder = new IOcrPack.Stub() {
        @Override
        public String recognize(byte[] jpeg) throws RemoteException {
            if (!trustedCaller()) {
                throw new SecurityException("untrusted caller");
            }
            try {
                return read(jpeg);
            } catch (Exception e) {
                Log.w(TAG, "recognize failed", e);
                throw new IllegalStateException(e.getMessage() == null ? "ocr failed" : e.getMessage());
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        // 服务跑在独立进程 :ocr 里，MlKitInitProvider 只在主进程初始化过模型上下文，
        // 这里必须自己初始化一次，否则 process() 会报 MlKitContext has not been initialized
        try {
            MlKit.initialize(getApplicationContext());
        } catch (Exception e) {
            Log.d(TAG, "mlkit already initialized: " + e);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    /** 调用方必须与资源包同签名；主包被换皮重打包时这条会拦住 */
    private boolean trustedCaller() {
        int uid = Binder.getCallingUid();
        PackageManager pm = getPackageManager();
        String[] packages = pm.getPackagesForUid(uid);
        if (packages == null || packages.length == 0) {
            return false;
        }
        String digest = ownDigest();
        for (String name : packages) {
            String caller = digestOf(name);
            if (caller != null && caller.equals(digest)) {
                return true;
            }
        }
        return false;
    }

    private String ownDigest() {
        if (ownDigest == null) {
            ownDigest = digestOf(getPackageName());
        }
        return ownDigest;
    }

    private String digestOf(String pkg) {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(pkg,
                    PackageManager.GET_SIGNING_CERTIFICATES);
            if (info.signingInfo == null) {
                return null;
            }
            Signature[] signatures = info.signingInfo.getApkContentsSigners();
            if (signatures == null || signatures.length == 0) {
                return null;
            }
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return toHex(md.digest(signatures[0].toByteArray()));
        } catch (Exception e) {
            return null;
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    /** 识别主流程：解码 → ML Kit → 拼协议文本 */
    private String read(byte[] jpeg) throws Exception {
        if (jpeg == null || jpeg.length == 0) {
            throw new IllegalArgumentException("empty image");
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
        if (bitmap == null) {
            throw new IllegalArgumentException("decode failed");
        }
        long t0 = System.currentTimeMillis();
        try {
            Text text = Tasks.await(client().process(InputImage.fromBitmap(bitmap, 0)),
                    TIMEOUT_SECONDS, TimeUnit.SECONDS);
            StringBuilder sb = new StringBuilder(PROTOCOL)
                    .append('\t').append(bitmap.getWidth())
                    .append('\t').append(bitmap.getHeight());
            for (Text.TextBlock block : text.getTextBlocks()) {
                for (Text.Line line : block.getLines()) {
                    Rect box = line.getBoundingBox();
                    String content = line.getText();
                    if (box == null || content == null || content.trim().isEmpty()) {
                        continue;
                    }
                    sb.append('\n')
                            .append(escape(content)).append('\t')
                            .append(box.left).append('\t')
                            .append(box.top).append('\t')
                            .append(box.right).append('\t')
                            .append(box.bottom);
                }
            }
            Log.d(TAG, "recognize " + bitmap.getWidth() + "x" + bitmap.getHeight()
                    + " " + (System.currentTimeMillis() - t0) + "ms");
            return sb.toString();
        } finally {
            if (!bitmap.isRecycled()) {
                bitmap.recycle();
            }
        }
    }

    /** 文本里的制表符/换行会把协议切坏，统一压成空格 */
    private static String escape(String text) {
        return text.replace('\t', ' ').replace('\n', ' ').trim();
    }

    private static synchronized TextRecognizer client() {
        if (recognizer == null) {
            recognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        }
        return recognizer;
    }
}
