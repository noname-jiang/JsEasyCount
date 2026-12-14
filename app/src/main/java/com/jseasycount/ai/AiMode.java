/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;

import com.jseasycount.R;
import com.jseasycount.util.Prefs;

/**
 * 记账识别方式：本地规则与在线模型不再是「一个开关 + 一个兜底」，而是四个并列的档位。
 *
 * <p>本地规则（{@link LocalQuickParser} / {@link LocalAgent}）只认记账、查账、预算、
 * 分类账户这几类句子，但不联网、不花钱、几十毫秒就回来；在线模型听得懂长句和口语，
 * 但要有网、有 Key、按 token 计费。两者各有各的适用场景，所以交给用户选，而不是
 * 让其中一个永远当另一个的备胎。</p>
 *
 * <p>图片记账没有本地版本（本地 OCR 已下线），因此无论哪一档，识图都要在线模型；
 * 差别只在于「只用本地」这一档会直接告诉用户不支持，而不是偷偷联网。</p>
 */
public enum AiMode {

    /** 只用本地规则：一句话与对话全部在本机解析，不产生网络请求 */
    LOCAL_ONLY(0, R.string.mode_local_only, R.string.mode_desc_local_only),

    /** 只用在线模型：全部走配置的接口，本地规则不参与 */
    ONLINE_ONLY(1, R.string.mode_online_only, R.string.mode_desc_online_only),

    /** 本地规则优先：先本机解析，接不住再交给在线模型 */
    LOCAL_FIRST(2, R.string.mode_local_first, R.string.mode_desc_local_first),

    /** 在线模型优先：先走接口，断网或失败时退回本机规则 */
    ONLINE_FIRST(3, R.string.mode_online_first, R.string.mode_desc_online_first);

    private final int id;

    private final int labelRes;

    private final int descRes;

    AiMode(int id, int labelRes, int descRes) {
        this.id = id;
        this.labelRes = labelRes;
        this.descRes = descRes;
    }

    public int id() {
        return id;
    }

    public int labelRes() {
        return labelRes;
    }

    public int descRes() {
        return descRes;
    }

    /** 这一档会不会用到在线模型（作为主力或兜底） */
    public boolean usesOnline() {
        return this != LOCAL_ONLY;
    }

    /**
     * 没配接口时要不要先拦一道。
     *
     * <p>{@link #LOCAL_FIRST} 不拦：本地是主力，在线只是补救，没 Key 也能记账；
     * 另外两档在线是必需条件，缺配置就直接引导去填。</p>
     */
    public boolean needsOnlineConfig() {
        return this == ONLINE_ONLY || this == ONLINE_FIRST;
    }

    public static AiMode fromId(int id) {
        for (AiMode mode : values()) {
            if (mode.id == id) {
                return mode;
            }
        }
        return ONLINE_ONLY;
    }

    /** 当前生效的档位；读写都走 {@link Prefs}，界面上任何地方都可以现取现用 */
    public static AiMode of(Context context) {
        return Prefs.get(context).aiMode();
    }

    public void save(Context context) {
        Prefs.get(context).setAiMode(this);
    }
}