/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.jseasycount.R;
import com.jseasycount.ai.AiCapability;
import com.jseasycount.ai.AiClient;
import com.jseasycount.ai.AiConfig;
import com.jseasycount.ai.OcrPackDownloader;
import com.jseasycount.ai.VisionProbe;
import com.jseasycount.databinding.ActivityAiSettingsBinding;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能记账配置，只有两块：本地规则（开关）、在线模型（地址 + Key + 模型名）。
 *
 * <p>没有「保存」按钮：三个输入框改完自动落库（停止输入 400ms 后写一次），
 * 退出页面时再补写一次，避免用户改了最后一位就返回的情况。
 * 采样温度、最大回复长度这类参数不开放——记账只要一个短 JSON，
 * 参数已经固定在 {@link AiConfig} 里（温度 0、关闭思考），比让用户自己猜更稳也更快。</p>
 */
public class AiSettingsActivity extends BaseActivity {

    private ActivityAiSettingsBinding binding;

    private boolean keyVisible;

    private OfflineParsePanel devicePanel;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable autosave = this::persist;

    /** 资源包装上/被卸掉都发生在系统界面里，回到本页时靠这个广播立刻刷新状态 */
    private final BroadcastReceiver packReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (devicePanel == null) {
                return;
            }
            if (Intent.ACTION_PACKAGE_ADDED.equals(intent.getAction())) {
                // 装完就把缓存里的安装包删掉，不在手机上留一份 14MB
                OcrPackDownloader.cleanup(AiSettingsActivity.this);
                OcrPackDownloader.clearPendingInstall();
            }
            devicePanel.refreshPack();
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAiSettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnTest.setOnClickListener(v -> test());
        binding.btnToggleKey.setOnClickListener(v -> toggleKey());

        devicePanel = new OfflineParsePanel(this, binding.deviceSection, this::applyModeHint);
        devicePanel.render();

        watch(binding.inputBaseUrl);
        watch(binding.inputApiKey);
        watch(binding.inputModel);

        load();
        applyModeHint();
    }
    @Override
    protected void onResume() {
        super.onResume();
        registerPackReceiver();
        if (devicePanel != null) {
            devicePanel.attach();
        }
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(autosave);
        persist();
        if (devicePanel != null) {
            devicePanel.detach();
        }
        try {
            unregisterReceiver(packReceiver);
        } catch (Exception ignored) {
            // 没注册成功时（例如 onCreate 后被立刻销毁）忽略
        }
        super.onPause();
    }

    private void registerPackReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addDataScheme("package");
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(packReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(packReceiver, filter);
            }
        } catch (Exception ignored) {
            // 注册失败不影响主流程，onResume 还会再刷新一次
        }
    }

    /**
     * 本地规则开着时，在线模型这一整块置灰且不可编辑：这个模式下不会走在线接口，
     * 留着能点的输入框只会让人以为还要再填一遍。配置本身不删，关掉开关立刻恢复。
     */
    private void applyModeHint() {
        boolean local = Prefs.get(this).onDeviceEnabled();

        float alpha = local ? 0.4f : 1f;
        binding.onlineTitle.setAlpha(alpha);
        binding.onlineCard.setAlpha(alpha);
        binding.onlineNote.setAlpha(alpha);

        boolean editable = !local;
        binding.inputBaseUrl.setEnabled(editable);
        binding.inputApiKey.setEnabled(editable);
        binding.inputModel.setEnabled(editable);
        binding.btnToggleKey.setEnabled(editable);
        binding.btnTest.setEnabled(editable);
        if (local) {
            // 正在输入时切到本地：收起键盘，别留下一个「看起来还能改」的光标
            binding.inputBaseUrl.clearFocus();
            binding.inputApiKey.clearFocus();
            binding.inputModel.clearFocus();
        }

        binding.onlineModeHint.setVisibility(local ? View.VISIBLE : View.GONE);
        if (local) {
            binding.testResult.setVisibility(View.GONE);
            binding.visionNote.setVisibility(View.GONE);
        } else {
            // 回到在线模式时把上次测出来的结论重新挂出来，不用再点一次「测试」
            renderLastResult();
        }
    }

    private void load() {
        Prefs prefs = Prefs.get(this);
        AiConfig config = AiConfig.load(this);
        binding.inputBaseUrl.setText(config.baseUrl);
        binding.inputModel.setText(config.model);
        binding.inputApiKey.setText(prefs.aiApiKey());
    }

    /** 输入停下 400ms 再落库：连续打字不会每敲一个字符写一次盘 */
    private void watch(EditText input) {
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                handler.removeCallbacks(autosave);
                handler.postDelayed(autosave, 400);
            }
        });
    }

    private void persist() {
        Prefs prefs = Prefs.get(this);
        prefs.setAiBaseUrl(text(binding.inputBaseUrl));
        prefs.setAiApiKey(text(binding.inputApiKey));
        prefs.setAiModel(text(binding.inputModel));
    }

    private void toggleKey() {
        keyVisible = !keyVisible;
        binding.inputApiKey.setInputType(keyVisible
                ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        binding.inputApiKey.setSelection(binding.inputApiKey.getText().length());
        binding.btnToggleKey.setText(L10n.s(keyVisible ? R.string.ai_hide_key : R.string.ai_show_key));
    }

    /** 三项齐了才算能测；缺哪项就提示哪项，不拿半截配置去发请求 */
    private boolean filled() {
        if (text(binding.inputBaseUrl).isEmpty()) {
            toast(R.string.ai_need_base_url);
            return false;
        }
        if (text(binding.inputApiKey).isEmpty()) {
            toast(R.string.ai_need_key);
            return false;
        }
        if (text(binding.inputModel).isEmpty()) {
            toast(R.string.ai_need_model);
            return false;
        }
        return true;
    }

    /**
     * 一次测试两件事：文本通不通、看不看得懂图。
     *
     * <p>识图用运行时画的探针图（{@link VisionProbe}），不占包体；两项结果都落到
     * {@link AiCapability}，下次进页面照样显示，图片记账也按这份结论提示。</p>
     */
    private void test() {
        if (Prefs.get(this).onDeviceEnabled()) {
            // 按钮已置灰；这里再兜一层，避免无障碍/脚本点到时发无意义的请求
            return;
        }
        if (!filled()) {
            return;
        }
        handler.removeCallbacks(autosave);
        persist();

        binding.btnTest.setEnabled(false);
        binding.btnTest.setAlpha(0.5f);
        binding.testResult.setVisibility(View.VISIBLE);
        binding.testResult.setTextColor(getColor(R.color.text_secondary));
        binding.testResult.setText(L10n.s(R.string.ai_testing));
        binding.visionNote.setVisibility(View.GONE);

        AiConfig config = AiConfig.load(this);
        AppExecutors.get().disk().execute(() -> {
            AiClient client = new AiClient();
            boolean textOk = true;
            String failure = null;
            try {
                client.chat(config, once(AiClient.message("user", "Reply with the single word: pong")), null);
            } catch (AiClient.AiException e) {
                textOk = false;
                failure = "AI_NOT_CONFIGURED".equals(e.getMessage())
                        ? L10n.s(R.string.ai_not_configured) : e.getMessage();
            }
            // 文本不通就没必要再验图，省一次请求
            boolean visionOk = textOk && readsDigits(client, config);
            AiCapability.record(this, textOk, visionOk, failure);
            final boolean textPassed = textOk;
            final boolean visionPassed = visionOk;
            AppExecutors.get().mainHandler().post(() -> {
                if (binding == null) {
                    return;
                }
                binding.btnTest.setEnabled(true);
                binding.btnTest.setAlpha(1f);
                renderLastResult();
                if (textPassed && !visionPassed) {
                    // 测试刚发现不支持识图时再提示一句，别让用户以为只是没填全
                    toast(R.string.ai_test_vision_hint);
                }
            });
        });
    }

    /** 识图探针：能认出一个写着的四位数才算支持，被拒或答错都算不支持 */
    private static boolean readsDigits(AiClient client, AiConfig config) {
        try {
            AiClient.Reply reply = client.chat(config, once(AiClient.imageMessage("user",
                    "What four digits are in this image? Reply with the digits only.",
                    VisionProbe.dataUrl())), null);
            return VisionProbe.matched(reply.content);
        } catch (AiClient.AiException e) {
            android.util.Log.d("JsSpeed", "vision probe failed: " + e.getMessage());
            return false;
        }
    }

    private static List<JSONObject> once(JSONObject message) {
        List<JSONObject> list = new ArrayList<>(1);
        list.add(message);
        return list;
    }

    /**
     * 把最近一次测试结论画出来：成功项绿、不支持/失败项红，
     * 末尾统一跟一句「此为历史测试结果，可重新测试」。
     */
    private void renderLastResult() {
        if (binding == null) {
            return;
        }
        AiCapability.Result result = AiCapability.last(this);
        boolean fresh = AiCapability.appliesToCurrentConfig(this);
        boolean show = result.exists() && !Prefs.get(this).onDeviceEnabled();
        binding.testResult.setVisibility(show ? View.VISIBLE : View.GONE);
        binding.visionNote.setVisibility(
                show && fresh && result.textOk && !result.visionOk ? View.VISIBLE : View.GONE);
        if (show && fresh && result.textOk && !result.visionOk) {
            // 结论已经用红色写在上面了，这里只做解释，用弱色避免整页像报错
            binding.visionNote.setTextColor(getColor(R.color.text_hint));
        }
        if (!show) {
            return;
        }

        SpannableStringBuilder text = new SpannableStringBuilder();
        if (result.textOk) {
            append(text, L10n.s(R.string.ai_test_text_ok), R.color.income);
            append(text, L10n.s(result.visionOk
                    ? R.string.ai_test_vision_ok : R.string.ai_test_vision_no),
                    result.visionOk ? R.color.income : R.color.expense);
        } else {
            append(text, result.detail.isEmpty()
                    ? L10n.s(R.string.ai_test_failed) : result.detail, R.color.expense);
        }
        // 换了地址或模型，旧结论还对得上就不再强调「历史」；对不上时顺带说明一声
        append(text, L10n.s(fresh
                ? R.string.ai_test_history : R.string.ai_test_history_changed), R.color.text_hint);
        binding.testResult.setText(text);
    }

    /** 给一段文字上色并追加到 Spannable，避免每次都写一遍 setSpan 三件套 */
    private void append(SpannableStringBuilder builder, String part, int colorRes) {
        if (part == null || part.isEmpty()) {
            return;
        }
        int start = builder.length();
        builder.append(part);
        builder.setSpan(new ForegroundColorSpan(getColor(colorRes)), start, builder.length(),
                SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private String text(EditText input) {
        return input.getText() == null ? "" : input.getText().toString().trim();
    }

    private void toast(int resId) {
        UiKit.toast(this, resId);
    }

    /** 已配置返回 true；未配置时弹窗引导到本页设置，调用方直接 return 即可 */
    public static boolean ensure(Activity activity) {
        // 本地规则开着时一句话记账用不到在线接口，不需要再拦用户去填 Key
        if (Prefs.get(activity).onDeviceEnabled() || AiConfig.load(activity).configured()) {
            return true;
        }
        new AlertDialog.Builder(activity)
                .setTitle(L10n.s(R.string.ai_smart_record))
                .setMessage(L10n.s(R.string.ai_not_configured))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ai_go_settings, (dialog, which) ->
                        activity.startActivity(new Intent(activity, AiSettingsActivity.class)))
                .show();
        return false;
    }
}
