/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.data.db;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.jseasycount.data.dao.AccountDao;
import com.jseasycount.data.dao.BudgetDao;
import com.jseasycount.data.dao.CategoryDao;
import com.jseasycount.data.dao.CurrencyDao;
import com.jseasycount.data.dao.LedgerDao;
import com.jseasycount.data.dao.TagDao;
import com.jseasycount.data.dao.TransactionDao;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Budget;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Currency;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.entity.TransactionEntity;
import com.jseasycount.data.entity.TransactionTag;

@Database(entities = {Ledger.class, Account.class, Category.class, TransactionEntity.class,
        Tag.class, TransactionTag.class, Budget.class, Currency.class},
        version = 5, exportSchema = true)
public abstract class AppDatabase extends RoomDatabase {

    private static volatile AppDatabase instance;

    /** v1 → v2：新增月度预算表 */
    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `budgets` ("
                    + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`ledgerId` INTEGER NOT NULL, "
                    + "`year` INTEGER NOT NULL, "
                    + "`month` INTEGER NOT NULL, "
                    + "`amount` INTEGER NOT NULL, "
                    + "`carryOver` INTEGER NOT NULL, "
                    + "`updatedAt` INTEGER NOT NULL)");
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_budgets_ledgerId_year_month` "
                    + "ON `budgets` (`ledgerId`, `year`, `month`)");
        }
    };

    /**
     * v2 → v3：新增币种表，流水补上原币币种与「折算到账本币种」的基准金额。
     * 历史数据原本就按账本币种记账，因此基准金额直接等于原金额。
     */
    static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `currencies` ("
                    + "`code` TEXT NOT NULL, "
                    + "`name` TEXT NOT NULL, "
                    + "`symbol` TEXT NOT NULL, "
                    + "`rateToCny` REAL NOT NULL, "
                    + "`preset` INTEGER NOT NULL, "
                    + "`sortOrder` INTEGER NOT NULL, "
                    + "`updatedAt` INTEGER NOT NULL, "
                    + "`englishName` TEXT, "
                    + "PRIMARY KEY(`code`))");
            db.execSQL("ALTER TABLE `transactions` ADD COLUMN `currency` TEXT NOT NULL DEFAULT 'CNY'");
            db.execSQL("ALTER TABLE `transactions` ADD COLUMN `baseAmount` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE `transactions` SET `currency` = COALESCE("
                    + "(SELECT `currency` FROM `ledgers` WHERE `ledgers`.`id` = `transactions`.`ledgerId`), "
                    + "'CNY')");
            db.execSQL("UPDATE `transactions` SET `baseAmount` = `amount`");
        }
    };

    /**
     * v3 → v4：预设币种收缩到固定的七种，并重排顺序。
     * 人民币/美元/欧元/英镑只用符号；日元/港元/澳元改为「代码 + 符号」。
     * 旧的三个预设（SGD/CAD/CHF）没被使用就直接删掉，被使用则降级为自建币种。
     */
    static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("UPDATE `currencies` SET `preset` = 0 "
                    + "WHERE `code` NOT IN ('CNY','USD','EUR','GBP','JPY','HKD','AUD')");
            db.execSQL("DELETE FROM `currencies` WHERE `code` IN ('SGD','CAD','CHF') "
                    + "AND NOT EXISTS (SELECT 1 FROM `ledgers` "
                    + "WHERE `ledgers`.`currency` = `currencies`.`code`) "
                    + "AND NOT EXISTS (SELECT 1 FROM `transactions` "
                    + "WHERE `transactions`.`currency` = `currencies`.`code`)");

            // 保证七种预设都在（旧库理论上都有，这里兜底补齐）
            db.execSQL("INSERT OR IGNORE INTO `currencies` (`code`,`name`,`symbol`,`rateToCny`,"
                    + "`preset`,`sortOrder`,`updatedAt`,`englishName`) VALUES "
                    + "('CNY','人民币','¥',1.0,1,0,0,'Chinese Yuan'),"
                    + "('USD','美元','$',7.10,1,1,0,'US Dollar'),"
                    + "('EUR','欧元','€',8.30,1,2,0,'Euro'),"
                    + "('GBP','英镑','£',9.55,1,3,0,'British Pound'),"
                    + "('JPY','日元','¥',0.0415,1,4,0,'Japanese Yen'),"
                    + "('HKD','港元','$',0.8522,1,5,0,'Hong Kong Dollar'),"
                    + "('AUD','澳元','$',4.39,1,6,0,'Australian Dollar')");

            db.execSQL("UPDATE `currencies` SET `symbol` = '¥' WHERE `code` = 'JPY'");
            db.execSQL("UPDATE `currencies` SET `symbol` = '$' WHERE `code` IN ('HKD','AUD')");
            String[] codes = {"CNY", "USD", "EUR", "GBP", "JPY", "HKD", "AUD"};
            for (int i = 0; i < codes.length; i++) {
                db.execSQL("UPDATE `currencies` SET `preset` = 1, `sortOrder` = " + i
                        + " WHERE `code` = '" + codes[i] + "'");
            }
            // 自建/保留下来的币种排在预设之后
            db.execSQL("UPDATE `currencies` SET `sortOrder` = 100 + `rowid` "
                    + "WHERE `code` NOT IN ('CNY','USD','EUR','GBP','JPY','HKD','AUD')");
        }
    };

    /**
     * v4 → v5：给分类、账户、账本加 {@code seedKey}，记录预设项的语言无关身份。
     * 名称改由每次启动按当前语言同步，因此同一份数据在中英文界面下各自显示自己的文案。
     */
    static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `categories` ADD COLUMN `seedKey` TEXT");
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `seedKey` TEXT");
            db.execSQL("ALTER TABLE `ledgers` ADD COLUMN `seedKey` TEXT");
        }
    };

    public abstract LedgerDao ledgerDao();

    public abstract AccountDao accountDao();

    public abstract CategoryDao categoryDao();

    public abstract TransactionDao transactionDao();

    public abstract TagDao tagDao();

    public abstract BudgetDao budgetDao();

    public abstract CurrencyDao currencyDao();

    public static AppDatabase get(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                                    AppDatabase.class, "jseasycount.db")
                            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                            .build();
                }
            }
        }
        return instance;
    }
}
