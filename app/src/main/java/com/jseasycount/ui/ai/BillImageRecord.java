/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.content.Context;
import android.net.Uri;

import com.jseasycount.R;
import com.jseasycount.ai.AiCapability;
import com.jseasycount.ai.AiConfig;
import com.jseasycount.ai.AiMode;

/**
 * 图片记账入口：应用内选图与别处分享进来共用同一条后台链路。
 *
 * <p>两条路径都不留任何进度窗或确认卡：选完图 / 分享完直接把识别与落库交给
 * {@link RecordRunner}，进度、成功、失败统一走系统通知；失败通知点开就是带原图的补全弹窗
 * （见 {@link QuickRecordDialog#showFix}）。</p>
 */
public final class BillImageRecord {

    private BillImageRecord() {
    }

    /** 提交一张账单截图：后台识别并落库，前台立即回到原来的页面 */
    public static void record(Context context, Uri uri) {
        RecordRunner.submitImage(context, uri);
    }

    /**
     * 点「图片记账」之前先问一句这条链路通不通：不通就直接提示，不再拉起选图器让用户白挑一张图。
     *
     * <p>顺序与 {@link com.jseasycount.ai.QuickRecordService#parseImage} 的检查一致，
     * 保证「点的时候拦下来的」和「真跑起来会报的」永远是同一句话。</p>
     *
     * @return 0 表示可以用；否则是要展示给用户的提示文案
     */
    public static int blockedReason(Context context) {
        if (AiMode.of(context) == AiMode.LOCAL_ONLY) {
            return R.string.image_record_local_only;
        }
        if (!AiConfig.load(context).configured()) {
            return R.string.image_record_need_online;
        }
        if (Boolean.FALSE.equals(AiCapability.visionSupported(context))) {
            return R.string.ai_no_vision;
        }
        return 0;
    }
}