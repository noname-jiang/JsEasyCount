/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;

import com.jseasycount.util.Prefs;

/**
 * 上一次「测试」测出来的能力，存在 Prefs 里随备份走。
 *
 * <p>为什么要记：图片记账和 AI 对话导图都要回答一个问题——这个在线模型到底看不看得懂图。
 * 每次现测会让用户多等两秒，所以把结论留下来，界面上按它决定是直接发、还是提前说清楚
 * 「需要本地 OCR 资源包或换多模态模型」。</p>
 *
 * <p>只记布尔与时间，不记原始回复，免得一条测试结果把设置文件撑大。</p>
 */
public final class AiCapability {

    /** 三个字段一起读，避免界面一会儿读文本结果、一会儿读识图结果 */
    public static final class Result {

        public final boolean textOk;

        public final boolean visionOk;

        /** 测试时间戳（毫秒）；0 表示从没测过 */
        public final long at;

        /** 文本测试失败时的原因原文；成功时为空 */
        public final String detail;

        Result(boolean textOk, boolean visionOk, long at, String detail) {
            this.textOk = textOk;
            this.visionOk = visionOk;
            this.at = at;
            this.detail = detail == null ? "" : detail;
        }

        public boolean exists() {
            return at > 0;
        }
    }

    private AiCapability() {
    }

    public static Result last(Context context) {
        Prefs prefs = Prefs.get(context);
        long at = prefs.aiTestAt();
        return new Result(prefs.aiTestTextOk(), prefs.aiTestVisionOk(), at, prefs.aiTestDetail());
    }

    public static void record(Context context, boolean textOk, boolean visionOk, String detail) {
        Prefs prefs = Prefs.get(context);
        prefs.setAiTestTextOk(textOk);
        prefs.setAiTestVisionOk(textOk && visionOk);
        prefs.setAiTestDetail(textOk ? "" : detail);
        prefs.setAiTestAt(System.currentTimeMillis());
        prefs.setAiTestSig(signature(context));
    }

    /** 结论只对测它的那套「地址 + 模型」有效；换了模型就退回未知，别拿旧模型的标准拦新模型 */
    private static String signature(Context context) {
        AiConfig config = AiConfig.load(context);
        return config.baseUrl + "|" + config.model;
    }

    /** 上一次测试跑的是不是现在这套配置；界面上据此决定要不要加「模型已更换」的注脚 */
    public static boolean appliesToCurrentConfig(Context context) {
        return signature(context).equals(Prefs.get(context).aiTestSig());
    }

    /**
     * 在线模型能不能识图：true / false，未知（没测过、文本不通、或测完又换了模型）返回 null。
     * 未知时调用方照常尝试，失败再给提示，不拿没测过的结论拦用户。
     */
    public static Boolean visionSupported(Context context) {
        Result result = last(context);
        if (!result.exists() || !result.textOk) {
            return null;
        }
        if (!appliesToCurrentConfig(context)) {
            return null;
        }
        return result.visionOk;
    }
}
