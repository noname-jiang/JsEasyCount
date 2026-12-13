/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount;

import android.app.Application;

import androidx.appcompat.app.AppCompatDelegate;

import com.jseasycount.data.SeedData;
import com.jseasycount.data.db.AppDatabase;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.ui.UiState;
import com.jseasycount.util.AppExecutors;
import com.jseasycount.util.L10n;
import com.jseasycount.util.Prefs;

public class App extends Application {

    private static App instance;

    private AppDatabase db;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        L10n.init(this);
        Prefs prefs = Prefs.get(this);
        AppCompatDelegate.setDefaultNightMode(prefs.nightMode());

        // 资源包装好后缓存里的 APK 就没用了：启动时顺手删掉，不让 14MB 安装包留在手机上
        com.jseasycount.ai.OcrPackDownloader.cleanupStale(this);

        db = AppDatabase.get(this);
        UiState.init(prefs);

        // 种子数据在后台写入（Room 禁止主线程访问数据库），完成后回主线程广播一次，
        // 首屏若因数据未就绪而空列表，会因这次广播自动刷新。
        AppExecutors.get().disk().execute(() -> {
            // 上一版把对话附件复制在 cache/chat；新版不落盘，启动时清掉旧残留
            com.jseasycount.ai.ChatAttachments.cleanupLegacy(this);
            SeedData.ensure(this, db);
            Ledger ledger = db.ledgerDao().first();
            if (ledger != null && db.ledgerDao().byId(prefs.ledgerId()) == null) {
                prefs.setLedgerId(ledger.id);
            }
            long ledgerId = prefs.ledgerId();
            AppExecutors.get().mainHandler().post(() -> {
                UiState.currentLedgerId.setValue(ledgerId);
                UiState.bumpData();
            });
            // 系统可能清掉旧闹钟（升级、重启），每次启动按设置重排一次
            com.jseasycount.export.PeriodicBackup.schedule(this);
        });
    }

    public static App get() {
        return instance;
    }

    public AppDatabase db() {
        return db;
    }
}
