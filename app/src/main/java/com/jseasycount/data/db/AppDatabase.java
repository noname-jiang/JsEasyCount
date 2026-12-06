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
import com.jseasycount.data.dao.LedgerDao;
import com.jseasycount.data.dao.TagDao;
import com.jseasycount.data.dao.TransactionDao;
import com.jseasycount.data.entity.Account;
import com.jseasycount.data.entity.Budget;
import com.jseasycount.data.entity.Category;
import com.jseasycount.data.entity.Ledger;
import com.jseasycount.data.entity.Tag;
import com.jseasycount.data.entity.TransactionEntity;
import com.jseasycount.data.entity.TransactionTag;

@Database(entities = {Ledger.class, Account.class, Category.class, TransactionEntity.class,
        Tag.class, TransactionTag.class, Budget.class}, version = 2, exportSchema = true)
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

    public abstract LedgerDao ledgerDao();

    public abstract AccountDao accountDao();

    public abstract CategoryDao categoryDao();

    public abstract TransactionDao transactionDao();

    public abstract TagDao tagDao();

    public abstract BudgetDao budgetDao();

    public static AppDatabase get(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                                    AppDatabase.class, "jseasycount.db")
                            .addMigrations(MIGRATION_1_2)
                            .build();
                }
            }
        }
        return instance;
    }
}
