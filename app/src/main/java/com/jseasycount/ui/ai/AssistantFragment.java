/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.jseasycount.util.Prefs;
import com.jseasycount.R;
import com.jseasycount.ai.AiAgent;
import com.jseasycount.ai.AiChatStore;
import com.jseasycount.ai.AiClient;
import com.jseasycount.ai.LocalAgent;


import com.jseasycount.databinding.FragmentAssistantBinding;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** AI 助手：对话 + 工具调用（查询统计、记账、预算、分类等），可控制整个应用。 */
public class AssistantFragment extends Fragment {

    private FragmentAssistantBinding binding;

    private ChatAdapter adapter;

    /** 只保留 role/content 的纯文本历史，system 与工具消息由 AiAgent 重新拼装 */
    private final List<JSONObject> history = new ArrayList<>();

    private boolean running;

    /** 输入栏默认的下外边距，用于叠加胶囊导航让出的高度 */
    private int inputBarBaseBottom = -1;

    /**
     * 输入栏是浮在画布上的胶囊，胶囊导航也浮在同一层：
     * 把导航高度加进下外边距，让整条输入胶囊抬到导航之上，而不是把胶囊本身撑高。
     */
    public void setBottomInset(int px) {
        if (binding == null) {
            return;
        }
        ViewGroup.MarginLayoutParams params =
                (ViewGroup.MarginLayoutParams) binding.inputBar.getLayoutParams();
        if (inputBarBaseBottom < 0) {
            inputBarBaseBottom = params.bottomMargin;
        }
        int bottom = inputBarBaseBottom + Math.max(0, px);
        if (params.bottomMargin == bottom) {
            return;
        }
        params.bottomMargin = bottom;
        binding.inputBar.setLayoutParams(params);
    }

    /** 收键盘统一由 BaseActivity 的「点到输入框之外」处理，这里只管把键盘叫回来 */
    private void showKeyboard() {
        InputMethodManager imm = (InputMethodManager)
                requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(binding.input, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentAssistantBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        adapter = new ChatAdapter();
        binding.messages.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.messages.setAdapter(adapter);

        binding.btnSend.setOnClickListener(v -> send());
        binding.btnClear.setOnClickListener(v -> {
            history.clear();
            adapter.clear();
            AiChatStore.clear(requireContext());
            refreshEmpty();
        });
        binding.suggestion1.setOnClickListener(v -> submit(L10n.s(R.string.ai_suggestion_1)));
        binding.suggestion2.setOnClickListener(v -> submit(L10n.s(R.string.ai_suggestion_2)));
        binding.suggestion3.setOnClickListener(v -> submit(L10n.s(R.string.ai_suggestion_3)));
        binding.btnMore.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), AiSettingsActivity.class)));
        binding.input.setOnClickListener(v -> showKeyboard());
        restoreHistory();
        refreshEmpty();
        refreshMode();
    }

    /** 标题旁的来源标识：端侧模型就绪时对话完全在本机跑，否则用配置的在线接口 */
    private void refreshMode() {
        if (binding == null) {
            return;
        }
        boolean local = Prefs.get(requireContext()).onDeviceEnabled();
        binding.modeTag.setText(local ? R.string.ai_mode_offline : R.string.ai_mode_online);
        binding.modeTag.setVisibility(View.VISIBLE);
    }

    /** 打开时把上次的对话恢复出来（清空数据或点「清空对话」后为空） */
    private void restoreHistory() {
        history.clear();
        adapter.clear();
        for (JSONObject item : AiChatStore.load(requireContext())) {
            String role = item.optString("role", "");
            String content = item.optString("content", "");
            if (content.isEmpty()) {
                continue;
            }
            history.add(item);
            adapter.add(new ChatAdapter.Item("user".equals(role), content, false));
        }
        if (!history.isEmpty()) {
            scrollToBottom();
        }
    }

    private void send() {
        submit(binding.input.getText().toString().trim());
    }

    private void submit(String text) {
        if (running || TextUtils.isEmpty(text)) {
            return;
        }
        if (!AiSettingsActivity.ensure(requireActivity())) {
            return;
        }
        binding.input.setText("");
        adapter.add(new ChatAdapter.Item(true, text, false));
        history.add(AiClient.message("user", text));
        AiChatStore.save(requireContext(), history);
        adapter.add(new ChatAdapter.Item(false, L10n.s(R.string.ai_thinking), true));
        refreshEmpty();
        scrollToBottom();

        running = true;
        setBusy(true);
        // 端侧模型就绪时整轮对话都在本机跑，不产生网络请求；否则照旧走在线接口
        final boolean local = Prefs.get(requireContext()).onDeviceEnabled();
        final android.content.Context host = requireContext().getApplicationContext();
        AppExecutors.get().disk().execute(() -> {
            String answer;
            boolean failed = false;
            try {
                AiAgent.Listener listener = tool ->
                        AppExecutors.get().mainHandler().post(() -> {
                            if (binding == null || adapter.size() == 0) {
                                return;
                            }
                            adapter.updateLast(new ChatAdapter.Item(false,
                                    L10n.fmt(R.string.ai_tool_running, AiToolsName.of(tool)), true));
                        });
                answer = local ? new LocalAgent(host).run(history, listener)
                        : new AiAgent(host).run(history, listener);
            } catch (AiClient.AiException e) {
                failed = true;
                answer = "AI_NOT_CONFIGURED".equals(e.getMessage())
                        ? L10n.s(R.string.ai_not_configured) : e.getMessage();
            } catch (Exception e) {
                failed = true;
                answer = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            final String message = answer == null || answer.trim().isEmpty()
                    ? L10n.s(R.string.quick_record_failed) : plainText(answer);
            final boolean error = failed;
            AppExecutors.get().mainHandler().post(() -> {
                if (binding == null) {
                    return;
                }
                adapter.updateLast(new ChatAdapter.Item(false,
                        error ? "⚠️ " + message : message, false));
                history.add(AiClient.message("assistant", message));
                AiChatStore.save(requireContext(), history);
                running = false;
                setBusy(false);
                UiState.bumpData();
                scrollToBottom();
            });
        });
    }

    /** 模型常带 Markdown 标记，气泡是纯文本，这里去掉 ** 与行首 #，避免界面上出现符号 */
    private static String plainText(String raw) {
        String text = raw.replace("**", "").replace("__", "").replace("`", "");
        StringBuilder builder = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            String trimmed = line.replaceAll("^\\s*#{1,6}\\s*", "");
            trimmed = trimmed.replaceAll("^\\s*[-*•]\\s+", "· ");
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(trimmed);
        }
        return builder.toString().trim();
    }

    private void setBusy(boolean busy) {        binding.btnSend.setEnabled(!busy);
        binding.btnSend.setAlpha(busy ? 0.4f : 1f);
    }

    private void refreshEmpty() {
        boolean empty = adapter == null || adapter.size() == 0;
        binding.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private void scrollToBottom() {
        if (adapter.getItemCount() > 0) {
            binding.messages.scrollToPosition(adapter.getItemCount() - 1);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        // 清空数据或恢复备份后回到本页，重新按本地记录刷新一次
        if (binding != null && !running) {
            restoreHistory();
            refreshEmpty();
        }
        refreshMode();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    /** 工具名 → 中文短语，避免界面出现 add_transaction 这种内部名 */
    private static final class AiToolsName {

        static String of(String tool) {
            return com.jseasycount.ai.AiTools.displayName(tool);
        }
    }

    /** 语言切换后重建 Activity，这里保留历史不额外处理 */
    static JSONObject message(String role, String content) throws JSONException {
        JSONObject object = new JSONObject();
        object.put("role", role);
        object.put("content", content);
        return object;
    }
}
