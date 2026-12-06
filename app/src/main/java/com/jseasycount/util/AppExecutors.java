/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.util;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 单写线程 + 主线程回调。数据写入全部串行，避免并发写库。
 */
public final class AppExecutors {

    private static final AppExecutors INSTANCE = new AppExecutors();

    private final ExecutorService disk = Executors.newSingleThreadExecutor();
    private final ExecutorService query = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    private AppExecutors() {
    }

    public static AppExecutors get() {
        return INSTANCE;
    }

    public ExecutorService disk() {
        return disk;
    }

    public ExecutorService query() {
        return query;
    }

    public void main(Runnable r) {
        main.post(r);
    }

    /** 需要 handler 语义（延迟、移除回调）时使用 */
    public Handler mainHandler() {
        return main;
    }
}
