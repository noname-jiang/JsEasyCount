/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui.ai;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.jseasycount.util.Prefs;
import com.jseasycount.R;
import com.jseasycount.ai.AiAgent;
import com.jseasycount.ai.AiCapability;
import com.jseasycount.ai.AiChatStore;
import com.jseasycount.ai.AiClient;
import com.jseasycount.ai.ChatAttachments;
import com.jseasycount.ai.LocalAgent;


import com.jseasycount.databinding.FragmentAssistantBinding;
import com.jseasycount.ui.UiKit;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;

import org.json.JSONArray;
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

    /** 待发送的附件：只记住 Uri、文件名和类型，真正复制进缓存发生在发送时 */
    private Uri attachUri;

    private String attachName;

    private boolean attachImage;

    private static final java.util.Set<String> TEXT_EXT = java.util.Set.of(
            "txt", "md", "csv", "json", "log", "xml", "yml", "yaml", "html");

    private static final java.util.Set<String> IMAGE_EXT = java.util.Set.of(
            "jpg", "jpeg", "png", "webp", "heic", "heif", "bmp", "gif");

    private final ActivityResultLauncher<String[]> pickFile =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onFilePicked);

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
        binding.btnAttach.setOnClickListener(v -> pickAttachment());
        binding.btnRemoveAttach.setOnClickListener(v -> resetAttachment());
        binding.btnClear.setOnClickListener(v -> {
            history.clear();
            adapter.clear();
            AiChatStore.clear(requireContext());
            // 附件不落盘，这里只需把待发送的选择撤回，避免清空后还留着上一个文件的意图
            resetAttachment();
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
        updateAttachBar();
    }

    /** 标题旁的来源标识：本地规则开启时对话完全在本机跑，否则用配置的在线接口 */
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

    /** 选一张图或一个文本文件；本地规则模式下整轮都在本机按规则跑，用不上附件 */
    private void pickAttachment() {
        if (running) {
            return;
        }
        if (Prefs.get(requireContext()).onDeviceEnabled()) {
            UiKit.toast(requireContext(), R.string.ai_attach_local_off);
            return;
        }
        pickFile.launch(new String[]{"image/*", "text/*", "application/json"});
    }

    private void onFilePicked(Uri uri) {
        if (uri == null || binding == null) {
            return;
        }
        String name = displayName(uri);
        String mime = requireContext().getContentResolver().getType(uri);
        boolean image = isImage(mime, name);
        boolean text = !image && isText(mime, name);
        if (!image && !text) {
            UiKit.toastLong(requireContext(), L10n.s(R.string.ai_attach_unsupported));
            return;
        }
        if (image && Boolean.FALSE.equals(AiCapability.visionSupported(requireContext()))) {
            // 上次「测试」已经证明这个模型看不懂图，就别白传一张、白等一次超时
            UiKit.toastLong(requireContext(), L10n.s(R.string.ai_attach_no_vision));
            return;
        }
        attachUri = uri;
        attachName = name;
        attachImage = image;
        updateAttachBar();
    }

    private void updateAttachBar() {
        if (binding == null) {
            return;
        }
        boolean has = attachUri != null;
        binding.attachBar.setVisibility(has ? View.VISIBLE : View.GONE);
        if (has) {
            binding.attachName.setText(L10n.fmt(R.string.ai_attach_label, attachName));
        }
    }

    private void resetAttachment() {
        attachUri = null;
        attachName = null;
        attachImage = false;
        updateAttachBar();
    }

    private static boolean isText(String mime, String name) {
        return (mime != null && (mime.startsWith("text/")
                || "application/json".equals(mime) || "application/xml".equals(mime)))
                || hasExt(name, TEXT_EXT);
    }

    private static boolean isImage(String mime, String name) {
        return (mime != null && mime.startsWith("image/")) || hasExt(name, IMAGE_EXT);
    }

    /** 扩展名兜底：文件选择器对 Downloads 里新文件常给 octet-stream 甚至 null */
    private static boolean hasExt(String name, java.util.Set<String> allowed) {
        if (name == null) {
            return false;
        }
        int dot = name.lastIndexOf('.');
        return dot >= 0 && dot < name.length() - 1
                && allowed.contains(name.substring(dot + 1).toLowerCase(java.util.Locale.US));
    }

    /** 系统文件选择器只给 content://，文件名要从 OpenableColumns 查 */
    private String displayName(Uri uri) {
        String name = null;
        try (Cursor cursor = requireContext().getContentResolver()
                .query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    name = cursor.getString(index);
                }
            }
        } catch (Exception ignored) {
            // 个别 provider 不支持查询，退回路径末段
        }
        if (name == null || name.isEmpty()) {
            name = uri.getLastPathSegment();
        }
        return name == null || name.isEmpty() ? "file" : name;
    }

    private void submit(String text) {
        final Uri uri = attachUri;
        final String name = attachName;
        final boolean image = attachImage;
        final boolean local = Prefs.get(requireContext()).onDeviceEnabled();

        if (running) {
            return;
        }
        if (TextUtils.isEmpty(text) && uri == null) {
            return;
        }
        if (uri != null && local) {
            UiKit.toast(requireContext(), R.string.ai_attach_local_off);
            return;
        }
        if (!AiSettingsActivity.ensure(requireActivity())) {
            return;
        }

        binding.input.setText("");
        // 气泡里只写文件名；真正的 base64 或文件正文留在后台线程拼
        String label = uri == null ? null
                : L10n.fmt(image ? R.string.ai_attach_image_note : R.string.ai_attach_file_note, name);
        String display = label == null ? text
                : (text.isEmpty() ? label : text + "\n" + label);
        final String prompt = text.isEmpty()
                ? L10n.s(image ? R.string.ai_attach_image_prompt : R.string.ai_attach_file_prompt)
                : text;

        adapter.add(new ChatAdapter.Item(true, display, false));
        final JSONObject placeholder = AiClient.message("user", display);
        history.add(placeholder);
        AiChatStore.save(requireContext(), history);
        resetAttachment();
        adapter.add(new ChatAdapter.Item(false, L10n.s(R.string.ai_thinking), true));
        refreshEmpty();
        scrollToBottom();

        running = true;
        setBusy(true);
        final android.content.Context host = requireContext().getApplicationContext();
        AppExecutors.get().disk().execute(() -> {
            String answer = "";
            boolean failed = false;
            JSONObject userMessage = placeholder;
            try {
                if (uri != null) {
                    // 直接从 content:// 读：图片转 data URI，文本读成字符串，磁盘不留副本
                    userMessage = image
                            ? AiClient.imageMessage("user", prompt,
                                    ChatAttachments.imageDataUrl(host, uri))
                            : AiClient.message("user", prompt + "\n\n"
                            + L10n.fmt(R.string.ai_attach_file_body, name)
                            + "\n" + ChatAttachments.readText(host, uri));
                }
            } catch (Exception e) {
                failed = true;
                answer = L10n.s(R.string.ai_attach_failed);
            }
            if (!failed) {
                replaceHistory(placeholder, userMessage);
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
            }
            final String message = answer == null || answer.trim().isEmpty()
                    ? L10n.s(R.string.quick_record_failed) : plainText(answer);
            final boolean error = failed;
            final JSONObject sent = userMessage;
            AppExecutors.get().mainHandler().post(() -> {
                if (binding == null) {
                    return;
                }
                adapter.updateLast(new ChatAdapter.Item(false,
                        error ? "⚠️ " + message : message, false));
                history.add(AiClient.message("assistant", message));
                // 图片那一条只留文件名，别把 base64 带进设置文件、也别在下一轮重发整张图
                replaceHistory(sent, AiClient.message("user", display));
                AiChatStore.save(requireContext(), history);
                running = false;
                setBusy(false);
                UiState.bumpData();
                scrollToBottom();
            });
        });
    }

    /** 把历史里的占位消息换成真实消息；同一对象只会在本轮出现一次 */
    private void replaceHistory(JSONObject from, JSONObject to) {
        for (int i = history.size() - 1; i >= 0; i--) {
            if (history.get(i) == from) {
                history.set(i, to);
                return;
            }
        }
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
