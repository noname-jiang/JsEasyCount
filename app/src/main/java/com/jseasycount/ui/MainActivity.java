/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.jseasycount.R;
import com.jseasycount.databinding.ActivityMainBinding;
import com.jseasycount.ui.ai.AiSettingsActivity;
import com.jseasycount.ui.ai.AssistantFragment;
import com.jseasycount.ui.ai.BillImageRecord;
import com.jseasycount.ui.ai.QuickRecordDialog;
import com.jseasycount.ui.home.HomeFragment;
import com.jseasycount.ui.insights.InsightsFragment;
import com.jseasycount.ui.record.RecordActivity;
import com.jseasycount.ui.settings.SettingsFragment;
import com.jseasycount.util.Prefs;

/** 主壳：明细 / 分析 / AI 助手 / 设置 四个 Tab，右下角记账与 AI 一句话记账。 */
public class MainActivity extends BaseActivity {

    /** 桌面长按图标 →「普通记账」 */
    private static final String ACTION_SHORTCUT_RECORD = "com.jseasycount.SHORTCUT_RECORD";

    /** 桌面长按图标 →「智能记账」 */
    private static final String ACTION_SHORTCUT_AI = "com.jseasycount.SHORTCUT_AI";

    private static final String TAG_HOME = "tab-home";

    private static final String TAG_INSIGHTS = "tab-insights";

    private static final String TAG_ASSISTANT = "tab-assistant";

    private static final String TAG_SETTINGS = "tab-settings";

    private ActivityMainBinding binding;

    private Fragment current;

    /**
     * 图片记账的选图入口：GetContent 走系统的图片选择器，不申请任何存储/相册权限，
     * 用户在自己的相册里挑刚截的那张截图即可。
     */
    private final ActivityResultLauncher<String> imagePicker =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null) {
                    return;
                }
                BillImageRecord.edit(this, uri, this::refreshData, null);
            });

    /** 输入法是否可见；可见时底部胶囊导航收起，把高度让给输入栏 */
    private boolean imeVisible;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.fabRecord.setOnClickListener(v -> startActivity(new Intent(this, RecordActivity.class)));
        binding.fabAi.setOnClickListener(v -> QuickRecordDialog.show(this, this::refreshData));
        // 图片记账：先确认在线模型能识图，不行就当场提示；能用再拉系统图片选择器
        binding.fabImage.setOnClickListener(v -> {
            int blocked = BillImageRecord.blockedReason(this);
            if (blocked != 0) {
                UiKit.toastLong(this, blocked);
                return;
            }
            imagePicker.launch("image/*");
        });

        binding.bottomNav.setItems(
                new int[]{R.id.nav_home, R.id.nav_insights, R.id.nav_ai, R.id.nav_settings},
                new int[]{R.drawable.ic_tab_home, R.drawable.ic_tab_insights,
                        R.drawable.ic_tab_ai, R.drawable.ic_tab_settings},
                new int[]{R.string.tab_home, R.string.tab_insights,
                        R.string.tab_ai, R.string.tab_settings});
        binding.bottomNav.setOnItemSelectedListener(id -> {
            if (id == R.id.nav_home) {
                show(home());
            } else if (id == R.id.nav_insights) {
                show(insights());
            } else if (id == R.id.nav_ai) {
                show(assistant());
            } else if (id == R.id.nav_settings) {
                show(settings());
            }
            // 记账按钮只在明细页出现，避免遮挡其它页正文
            binding.fabRecord.setVisibility(id == R.id.nav_home ? View.VISIBLE : View.GONE);
            binding.fabAi.setVisibility(id == R.id.nav_home ? View.VISIBLE : View.GONE);
            binding.fabImage.setVisibility(id == R.id.nav_home ? View.VISIBLE : View.GONE);
        });

        // 底部导航是一条浮在内容上的胶囊，容器要让出它的高度 + 外边距，
        // 否则各页底部内容（如 AI 页输入栏）会被压住
        binding.bottomNav.post(this::updateBottomSpacing);

        askNotifyPermission();

        UiState.navigation.observe(this, this::handleNavigation);

        if (savedInstanceState != null) {
            restore();
            return;
        }
        show(home());
        binding.bottomNav.syncSelection(R.id.nav_home);
        dispatchShortcut(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        dispatchShortcut(intent);
    }

    /**
     * 分享图片记账的结果靠系统通知回报，第一次进 App 时问一次通知权限；
     * 用户拒绝后不再反复弹，需要时自己在系统设置里打开。
     */
    private void askNotifyPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        Prefs prefs = Prefs.get(this);
        if (prefs.notifyAsked()) {
            return;
        }
        prefs.setNotifyAsked(true);
        ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0x2A);
    }

    /**
     * 桌面长按图标的快捷方式分发。冷启动与后台唤回走同一条路径；
     * 处理完把 action 从 activity 的 intent 上摘掉，避免旋屏/重建时重复触发。
     */
    private void dispatchShortcut(Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (!ACTION_SHORTCUT_RECORD.equals(action) && !ACTION_SHORTCUT_AI.equals(action)) {
            return;
        }
        Intent cleaned = new Intent(this, MainActivity.class);
        if (intent.getExtras() != null) {
            cleaned.putExtras(intent.getExtras());
        }
        setIntent(cleaned);

        // 快捷方式落在明细页，返回时也就回到明细，而不是用户上次停留的 Tab
        binding.bottomNav.setSelectedItemId(R.id.nav_home);
        binding.getRoot().post(() -> {
            if (ACTION_SHORTCUT_RECORD.equals(action)) {
                startActivity(new Intent(this, RecordActivity.class));
            } else {
                QuickRecordDialog.show(this, this::refreshData);
            }
        });
    }

    /** AI 助手通过 open_screen 工具请求跳转 */
    private void handleNavigation(String screen) {
        if (screen == null) {
            return;
        }
        UiState.navigation.setValue(null);
        switch (screen) {
            case "records":
                binding.bottomNav.setSelectedItemId(R.id.nav_home);
                break;
            case "analysis":
                binding.bottomNav.setSelectedItemId(R.id.nav_insights);
                break;
            case "assistant":
                binding.bottomNav.setSelectedItemId(R.id.nav_ai);
                break;
            case "me":
            case "settings":
                binding.bottomNav.setSelectedItemId(R.id.nav_settings);
                break;
            case "budget":
                binding.bottomNav.setSelectedItemId(R.id.nav_home);
                binding.getRoot().postDelayed(this::openBudget, 260);
                break;
            case "categories":
                startActivity(new Intent(this,
                        com.jseasycount.ui.category.CategoryManageActivity.class));
                break;
            case "tags":
                startActivity(new Intent(this, com.jseasycount.ui.tag.TagManageActivity.class));
                break;
            case "appearance":
                startActivity(new Intent(this, com.jseasycount.ui.settings.AppearanceActivity.class));
                break;
            case "ai_settings":
                startActivity(new Intent(this, AiSettingsActivity.class));
                break;
            case "data":
                startActivity(new Intent(this, com.jseasycount.ui.data.DataManagementActivity.class));
                break;
            default:
                break;
        }
    }

    private void openBudget() {
        Fragment fragment = getSupportFragmentManager().findFragmentByTag(TAG_HOME);
        if (fragment instanceof HomeFragment) {
            ((HomeFragment) fragment).openBudgetDialog();
        }
    }

    /**
     * 面板铺满整屏，胶囊导航作为前置控件浮在内容之上（内容从它下方穿过）。
     * 不再把容器截短——否则看起来是面板边缘压着导航。各页正文靠自身底部留白避让。
     */
    private void updateBottomSpacing() {
        ViewGroup.MarginLayoutParams params =
                (ViewGroup.MarginLayoutParams) binding.container.getLayoutParams();
        if (params.bottomMargin != 0) {
            params.bottomMargin = 0;
            binding.container.setLayoutParams(params);
        }
        applyBottomInset();
    }

    /** 只有 AI 助手页底部是常驻输入栏，需要单独让出导航高度 */
    private void applyBottomInset() {
        if (!(current instanceof AssistantFragment)) {
            return;
        }
        ((AssistantFragment) current).setBottomInset(imeVisible ? 0 : navBlockHeight());
    }

    private int navBlockHeight() {
        int navHeight = binding.bottomNav.getHeight();
        if (navHeight <= 0) {
            navHeight = UiKit.dp(this, 58);
        }
        return navHeight + UiKit.dp(this, 10) + UiKit.dp(this, 6);
    }

    @Override
    protected void onInsetsApplied(boolean imeVisible, int imeHeightPx) {
        boolean changed = this.imeVisible != imeVisible;
        this.imeVisible = imeVisible;
        // 内容区被键盘顶起多少，胶囊导航就原地下移多少：屏幕上的位置保持不变，
        // 由键盘把它盖住。这里必须跟着 inset 一起变、且不做补间动画，
        // 否则会出现「先被顶上去、再滑下来」的跳动。
        binding.bottomNav.setTranslationY(imeVisible ? imeHeightPx : 0f);
        if (changed) {
            updateBottomSpacing();
        }
    }

    /** 进程重建后复用已有 Fragment，避免重复 add */
    private void restore() {
        androidx.fragment.app.FragmentManager manager = getSupportFragmentManager();
        Fragment home = manager.findFragmentByTag(TAG_HOME);
        Fragment insights = manager.findFragmentByTag(TAG_INSIGHTS);
        Fragment assistant = manager.findFragmentByTag(TAG_ASSISTANT);
        Fragment settings = manager.findFragmentByTag(TAG_SETTINGS);
        current = null;
        if (home != null && !home.isHidden()) {
            current = home;
        } else if (insights != null && !insights.isHidden()) {
            current = insights;
        } else if (assistant != null && !assistant.isHidden()) {
            current = assistant;
        } else if (settings != null && !settings.isHidden()) {
            current = settings;
        }
        if (current == null) {
            current = home != null ? home : insights != null ? insights : settings;
            if (current != null) {
                FragmentTransaction transaction = manager.beginTransaction();
                transaction.show(current);
                transaction.commitAllowingStateLoss();
            }
        }
        boolean homeVisible = current == home;
        binding.fabRecord.setVisibility(homeVisible ? View.VISIBLE : View.GONE);
        binding.fabAi.setVisibility(homeVisible ? View.VISIBLE : View.GONE);
        binding.fabImage.setVisibility(homeVisible ? View.VISIBLE : View.GONE);
        binding.bottomNav.syncSelection(current == home ? R.id.nav_home
                : current == insights ? R.id.nav_insights
                : current == assistant ? R.id.nav_ai : R.id.nav_settings);
        binding.container.post(this::updateBottomSpacing);
    }

    private Fragment home() {
        Fragment existing = getSupportFragmentManager().findFragmentByTag(TAG_HOME);
        return existing != null ? existing : new HomeFragment();
    }

    private Fragment insights() {
        Fragment existing = getSupportFragmentManager().findFragmentByTag(TAG_INSIGHTS);
        return existing != null ? existing : new InsightsFragment();
    }

    private Fragment assistant() {
        Fragment existing = getSupportFragmentManager().findFragmentByTag(TAG_ASSISTANT);
        return existing != null ? existing : new AssistantFragment();
    }

    private Fragment settings() {
        Fragment existing = getSupportFragmentManager().findFragmentByTag(TAG_SETTINGS);
        return existing != null ? existing : new SettingsFragment();
    }

    private String tagOf(Fragment fragment) {
        if (fragment instanceof HomeFragment) {
            return TAG_HOME;
        }
        if (fragment instanceof InsightsFragment) {
            return TAG_INSIGHTS;
        }
        if (fragment instanceof AssistantFragment) {
            return TAG_ASSISTANT;
        }
        return TAG_SETTINGS;
    }

    private void show(Fragment target) {
        if (target == current) {
            return;
        }
        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        if (current != null) {
            transaction.hide(current);
        }
        if (target.isAdded()) {
            transaction.show(target);
        } else {
            transaction.add(R.id.container, target, tagOf(target));
        }
        transaction.commitAllowingStateLoss();
        current = target;
        binding.container.post(this::applyBottomInset);
    }

    /** 记账页保存后回到明细，并刷新数据 */
    public void refreshData() {
        UiState.bumpData();
    }
}
