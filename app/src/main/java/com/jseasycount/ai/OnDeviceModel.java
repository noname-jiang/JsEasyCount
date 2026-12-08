/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.ai;

import android.content.Context;

import com.jseasycount.util.Prefs;

import java.io.File;

/**
 * 端侧模型：目录、状态与开关。
 *
 * <p>模型资源不随 APK 打包，安装包里只有一个模型条目，真正的权重由用户在设置页点「下载」
 * 后从官方仓库（ModelScope / Hugging Face 的 MNN 镜像）拉取到应用私有目录。
 * 目前只登记一个模型 {@code MNN-Pocket-0.3B}，后续新增模型在 {@link #ID} / {@link #FILES}
 * 这一层扩展即可。</p>
 */
public final class OnDeviceModel {

    /** 当前唯一支持的端侧模型 */
    public static final String ID = "mnn-pocket-0.3b";

    public static final String NAME = "MNN-Pocket-0.3B";

    /** 列表右侧展示的体积（INT4 端侧部署包，官方约 173 MB） */
    public static final String SIZE_LABEL = "173 MB";

    /** 体积未知时的进度分母：官方 INT4 部署包 config/llm/权重/tokenizer 合计字节数 */
    public static final long NOMINAL_BYTES = 174_149_042L;

    /** 官方仓库里的文件顺序：先小文件，最后拉权重，进度看着更顺 */
    public static final String[] FILES = {
            "config.json",
            "llm_config.json",
            "tokenizer.mtok",
            "llm.mnn",
            "llm.mnn.weight",
    };

    /** 必须存在的两个文件，用来判断模型是否完整落盘 */
    private static final String[] REQUIRED = {"llm.mnn", "llm.mnn.weight"};

    /** 下载完成后写入的标记文件，避免半截文件被当成可用模型 */
    static final String MARKER = "install.json";

    private static final String MODELS_DIR = "ondevice";

    private OnDeviceModel() {
    }

    /** 模型目录：应用私有空间，卸载应用时一并删除 */
    public static File dir(Context context) {
        return new File(new File(context.getApplicationContext().getFilesDir(), MODELS_DIR), ID);
    }

    /** 下载完成且文件齐全 */
    public static boolean isInstalled(Context context) {
        File root = dir(context);
        if (!new File(root, MARKER).exists()) {
            return false;
        }
        for (String name : REQUIRED) {
            File file = new File(root, name);
            if (!file.exists() || file.length() <= 0) {
                return false;
            }
        }
        return true;
    }

    /** 开关状态（开关只在模型已下载时允许打开） */
    public static boolean isEnabled(Context context) {
        return Prefs.get(context).onDeviceEnabled() && isInstalled(context);
    }

    public static void setEnabled(Context context, boolean enabled) {
        Prefs.get(context).setOnDeviceEnabled(enabled);
    }

    /** 一句话记账要走端侧解析：开关开着且模型完整 */
    public static boolean ready(Context context) {
        return isEnabled(context);
    }

    /** 已占用的磁盘空间（字节） */
    public static long usedBytes(Context context) {
        return sizeOf(dir(context));
    }

    /** 删除模型目录（含未完成的 .part 文件） */
    public static boolean uninstall(Context context) {
        Prefs.get(context).setOnDeviceEnabled(false);
        return delete(dir(context));
    }

    static long sizeOf(File root) {
        if (root == null || !root.exists()) {
            return 0L;
        }
        if (root.isFile()) {
            return root.length();
        }
        File[] children = root.listFiles();
        if (children == null) {
            return 0L;
        }
        long total = 0L;
        for (File child : children) {
            total += sizeOf(child);
        }
        return total;
    }

    static boolean delete(File root) {
        if (root == null || !root.exists()) {
            return true;
        }
        File[] children = root.listFiles();
        if (children != null) {
            for (File child : children) {
                delete(child);
            }
        }
        return root.delete();
    }
}
