/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.Nullable;

import com.jseasycount.R;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.RecordNotify;
import com.jseasycount.util.L10n;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 分享进来的账单截图：别的 App（系统截屏编辑器、相册、微信）点「分享 → 姜易记账」就落到这里。
 *
 * <p>本页不出任何界面：拿到图片地址就把它转给 {@link BillImageRecord#autoSave} 在后台识别并落库，
 * 然后立刻把任务一起移除，前台还停在相册或聊天里；识别进度与结果只走系统通知。
 * 识别失败或没认出金额也只提示，不写脏数据。</p>
 */
public class ShareImageActivity extends BaseActivity {

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            // 重建（旋屏等）后不要重复记一次账
            finishAndRemoveTask();
            return;
        }
        handle(getIntent());
        // 不在前台留任何窗口：解析在后台线程跑，本页拿完图就可以走了
        finishAndRemoveTask();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handle(intent);
    }

    private void handle(Intent intent) {
        Uri uri = imageOf(intent);
        if (uri == null) {
            return;
        }
        // 先把图落到缓存再走：本页一关闭，系统就收回分享进来的临时读权限，
        // 后台线程再去 content:// 读只会拿到“打不开”
        Uri local = cacheCopy(uri);
        if (local == null) {
            RecordNotify.failed(getApplicationContext(),
                    L10n.s(R.string.image_record_button),
                    L10n.s(R.string.image_record_decode_failed));
            return;
        }
        BillImageRecord.autoSave(getApplicationContext(), local);
    }

    /**
     * 把分享进来的图整份读进私有缓存。分享给的读权限绑在这个任务上，
     * 任务一移除就失效，所以必须在关闭本页之前同步读完。
     */
    private Uri cacheCopy(Uri source) {
        File target = new File(getCacheDir(), "share_bill");
        try (InputStream in = getContentResolver().openInputStream(source);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) {
                return null;
            }
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            out.flush();
            return Uri.fromFile(target);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * ACTION_SEND 的图片在 EXTRA_STREAM 里；个别 App 只塞 ClipData、或干脆放了个字符串地址，
     * 这里都兜住，读不出来就当没收到图。
     */
    private Uri imageOf(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return null;
        }
        Uri uri = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            } catch (Exception ignored) {
                // 类型对不上时退回下面的通用读取
            }
        }
        if (uri == null) {
            Object raw = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (raw instanceof Uri) {
                uri = (Uri) raw;
            } else if (raw instanceof String) {
                uri = Uri.parse((String) raw);
            }
        }
        if (uri == null && intent.getClipData() != null
                && intent.getClipData().getItemCount() > 0) {
            uri = intent.getClipData().getItemAt(0).getUri();
        }
        return uri;
    }
}