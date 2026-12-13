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
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.jseasycount.R;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.util.L10n;

/**
 * 分享进来的账单截图：别的 App（系统截屏编辑器、相册、微信）点「分享 → 姜易记账」就落到这里。
 *
 * <p>页面只有一层全透明的底 + 中间一张「正在识别截图…」的小卡片，识别与落库都在后台跑，
 * 完成后回一条统一提示就退出：用户看到的是「分享完就记好了」，不需要再确认。
 * 识别失败或没认出金额时只提示，不写脏数据。</p>
 */
public class ShareImageActivity extends BaseActivity {

    /** 自己的窗口画出第一帧之前 finish，系统的启动快照会留在屏幕上占着焦点 */
    private boolean drawn;
    private boolean pendingClose;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            // 重建（旋屏等）后不要重复记一次账
            closeNow();
            return;
        }
        View root = getLayoutInflater().inflate(R.layout.activity_share_progress, null);
        TextView text = root.findViewById(R.id.progressText);
        if (text != null) {
            text.setText(L10n.s(R.string.image_record_parsing));
        }
        setContentView(root);
        root.post(() -> {
            drawn = true;
            if (pendingClose) {
                closeNow();
            }
        });
        handle(getIntent());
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
            close();
            return;
        }
        BillImageRecord.autoSave(this, uri, this::close);
    }

    /** 自己的窗口画出第一帧之后再收尾，太早 finish 会把系统的启动快照留在屏上占着焦点 */
    private void close() {
        if (!drawn) {
            pendingClose = true;
            return;
        }
        closeNow();
    }

    /**
     * 收尾必须连任务一起移除：本页跑在自己的任务里、窗口又是全透明的，
     * 只调 finish() 会把这个空任务留在任务栈顶上占着焦点，后面的相册反而点不动。
     */
    private void closeNow() {
        finishAndRemoveTask();
    }

    /**
     * ACTION_SEND 的图片在 EXTRA_STREAM 里；个别 App 只塞 ClipData、或干脆放了个字符串地址，
     * 这里都兜住，读不出来就当没收到图，直接退出。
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
