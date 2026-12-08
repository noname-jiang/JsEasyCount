/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.Nullable;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.jseasycount.ui.UiKit;
import com.jseasycount.R;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ai.AiClient;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ai.AiConfig;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ai.OnDeviceModel;
import com.jseasycount.ui.UiKit;
import com.jseasycount.databinding.ActivityAiSettingsBinding;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.BaseActivity;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.L10n;
import com.jseasycount.ui.UiKit;
import com.jseasycount.util.Prefs;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能记账配置：端侧模型（第一分区）、基本信息（地址、密钥）、模型配置。
 * 不内置任何服务商预设，地址与模型全部由用户填写；
 * 所有字段保存在本机 SharedPreferences，不上传任何服务器。
 *
 * <p>端侧模型开关打开后，一句话记账完全在本机解析，下面的在线接口不再参与。</p>
 */
public class AiSettingsActivity extends BaseActivity {

    private ActivityAiSettingsBinding binding;

    private boolean keyVisible;

    private OnDeviceModelPanel devicePanel;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAiSettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnSave.setOnClickListener(v -> save(true));
        binding.btnSaveTop.setOnClickListener(v -> save(true));
        binding.btnTest.setOnClickListener(v -> testConnection());
        binding.btnToggleKey.setOnClickListener(v -> toggleKey());

        devicePanel = new OnDeviceModelPanel(this, binding.deviceSection, this::applyOnlineState);
        devicePanel.render();

        load();
        applyOnlineState();
    }

    /**
     * 端侧模型开着的时候，下面「基本信息」「模型」两段是自定义在线接口的配置，
     * 直接整段置灰并禁用输入，明确告诉用户当前不生效。
     */
    private void applyOnlineState() {
        boolean onDevice = OnDeviceModel.isEnabled(this);
        binding.onlineOffHint.setVisibility(onDevice ? View.VISIBLE : View.GONE);
        setSectionEnabled(binding.basicSection, !onDevice);
        setSectionEnabled(binding.modelSection, !onDevice);
        setSectionEnabled(binding.actionRow, !onDevice);
        if (onDevice) {
            binding.testResult.setVisibility(View.GONE);
        }
    }

    private void setSectionEnabled(View root, boolean enabled) {
        root.setAlpha(enabled ? 1f : 0.42f);
        setEnabledRecursive(root, enabled);
    }

    private void setEnabledRecursive(View view, boolean enabled) {
        if (view instanceof TextView) {
            view.setEnabled(enabled);
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                setEnabledRecursive(group.getChildAt(i), enabled);
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (devicePanel != null) {
            devicePanel.release();
        }
        super.onDestroy();
    }

    private void load() {
        Prefs prefs = Prefs.get(this);
        AiConfig config = AiConfig.load(this);
        binding.inputBaseUrl.setText(config.baseUrl);
        binding.inputModel.setText(config.model);
        binding.inputApiKey.setText(prefs.aiApiKey());
        binding.inputTemperature.setText(String.valueOf(prefs.aiTemperature()));
        binding.inputMaxTokens.setText(String.valueOf(prefs.aiMaxTokens()));
    }

    private void toggleKey() {
        keyVisible = !keyVisible;
        binding.inputApiKey.setInputType(keyVisible
                ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        binding.inputApiKey.setSelection(binding.inputApiKey.getText().length());
        binding.btnToggleKey.setText(L10n.s(keyVisible ? R.string.ai_hide_key : R.string.ai_show_key));
    }

    private boolean collect() {
        String baseUrl = text(binding.inputBaseUrl);
        String key = text(binding.inputApiKey);
        String model = text(binding.inputModel);
        if (baseUrl.isEmpty()) {
            toast(R.string.ai_need_base_url);
            return false;
        }
        if (key.isEmpty()) {
            toast(R.string.ai_need_key);
            return false;
        }
        if (model.isEmpty()) {
            toast(R.string.ai_need_model);
            return false;
        }
        Prefs prefs = Prefs.get(this);
        prefs.setAiBaseUrl(baseUrl);
        prefs.setAiApiKey(key);
        prefs.setAiModel(model);
        prefs.setAiTemperature(parseFloat(text(binding.inputTemperature), 0.2f));
        prefs.setAiMaxTokens((int) parseFloat(text(binding.inputMaxTokens), 800f));
        return true;
    }

    private void save(boolean finish) {
        if (!collect()) {
            return;
        }
        toast(R.string.ai_saved);
        if (finish) {
            finish();
        }
    }

    private void testConnection() {
        if (!collect()) {
            return;
        }
        binding.btnTest.setEnabled(false);
        binding.testResult.setVisibility(View.VISIBLE);
        binding.testResult.setTextColor(getColor(R.color.text_secondary));
        binding.testResult.setText(L10n.s(R.string.ai_testing));
        AiConfig config = AiConfig.load(this);
        AppExecutors.get().disk().execute(() -> {
            String message;
            boolean ok = false;
            try {
                List<org.json.JSONObject> messages = new ArrayList<>();
                messages.add(AiClient.message("user", "Reply with the single word: pong"));
                AiClient.Reply reply = new AiClient().chat(config, messages, null);
                ok = true;
                String content = reply.content == null ? "" : reply.content.trim();
                message = L10n.fmt(R.string.ai_test_ok,
                        content.isEmpty() ? config.model : content);
            } catch (AiClient.AiException e) {
                message = e.getMessage();
                if ("AI_NOT_CONFIGURED".equals(message)) {
                    message = L10n.s(R.string.ai_not_configured);
                }
            }
            final boolean success = ok;
            final String result = message;
            AppExecutors.get().mainHandler().post(() -> {
                if (binding == null) {
                    return;
                }
                binding.btnTest.setEnabled(true);
                binding.testResult.setTextColor(getColor(success ? R.color.income : R.color.expense));
                binding.testResult.setText(result);
            });
        });
    }

    private String text(EditText input) {
        return input.getText() == null ? "" : input.getText().toString().trim();
    }

    private float parseFloat(String value, float fallback) {
        if (TextUtils.isEmpty(value)) {
            return fallback;
        }
        try {
            return Float.parseFloat(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void toast(int resId) {
        UiKit.toast(this, resId);
    }

    /** 已配置返回 true；未配置时弹窗引导到本页设置，调用方直接 return 即可 */
    public static boolean ensure(Activity activity) {
        // 端侧模型已就绪时用不到在线接口，不需要再拦用户去填 Key
        if (OnDeviceModel.ready(activity) || AiConfig.load(activity).configured()) {
            return true;
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(L10n.s(R.string.ai_smart_record))
                .setMessage(L10n.s(R.string.ai_not_configured))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ai_go_settings, (dialog, which) ->
                        activity.startActivity(new Intent(activity, AiSettingsActivity.class)))
                .show();
        return false;
    }
}