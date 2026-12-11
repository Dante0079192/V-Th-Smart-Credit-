package vn.vithe.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
abstract class AppDao {
    // Thẻ
    @Query("SELECT * FROM cards ORDER BY id")
    abstract fun observeCards(): Flow<List<CardEntity>>

    @Query("SELECT * FROM cards ORDER BY id")
    abstract suspend fun getCards(): List<CardEntity>

    @Query("SELECT * FROM cards WHERE bank = :bank")
    abstract suspend fun cardsByBank(bank: Bank): List<CardEntity>

    @Upsert
    abstract suspend fun upsertCard(card: CardEntity): Long

    @Query("SELECT * FROM cards WHERE id = :id")
    abstract suspend fun getCard(id: Long): CardEntity?

    @Query("DELETE FROM cards WHERE id = :id")
    abstract suspend fun deleteCardOnly(id: Long)

    @Query("DELETE FROM transactions WHERE cardId = :cardId")
    abstract suspend fun deleteTxOfCard(cardId: Long)

    @Transaction
    open suspend fun deleteCard(id: Long) {
        deleteTxOfCard(id)
        deleteLoungeVisitsOfCard(id)
        deleteCardOnly(id)
    }

    // Giao dịch
    @Query("SELECT * FROM transactions ORDER BY time DESC")
    abstract fun observeTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY time DESC")
    abstract suspend fun getTransactions(): List<TransactionEntity>

    @Upsert
    abstract suspend fun upsertTx(tx: TransactionEntity): Long

    @Query("DELETE FROM transactions WHERE id = :id")
    abstract suspend fun deleteTx(id: Long)

    // Nhật ký thông báo
    @Query("SELECT * FROM notification_logs ORDER BY time DESC LIMIT 200")
    abstract fun observeLogs(): Flow<List<NotificationLogEntity>>

    @Insert
    abstract suspend fun insertLog(log: NotificationLogEntity): Long

    @Query("SELECT COUNT(*) FROM notification_logs WHERE text = :text AND time > :since")
    abstract suspend fun countRecentLogs(text: String, since: Long): Int

    @Query("UPDATE notification_logs SET savedTxId = :txId WHERE id = :id")
    abstract suspend fun markLogSaved(id: Long, txId: Long)

    @Query("DELETE FROM notification_logs WHERE id NOT IN (SELECT id FROM notification_logs ORDER BY time DESC LIMIT 300)")
    abstract suspend fun pruneLogs()

    @Query("DELETE FROM notification_logs")
    abstract suspend fun clearLogs()

    // Khôi phục sao lưu: thay toàn bộ dữ liệu trong một giao dịch
    @Query("SELECT * FROM custom_rules")
    abstract suspend fun getRules(): List<CustomRuleEntity>

    @Query("DELETE FROM cards")
    abstract suspend fun deleteAllCards()

    @Query("DELETE FROM transactions")
    abstract suspend fun deleteAllTx()

    @Query("DELETE FROM custom_rules")
    abstract suspend fun deleteAllRules()

    @Insert
    abstract suspend fun insertCards(cards: List<CardEntity>)

    @Insert
    abstract suspend fun insertTxs(txs: List<TransactionEntity>)

    @Insert
    abstract suspend fun insertRules(rules: List<CustomRuleEntity>)

    @Transaction
    open suspend fun replaceAll(
        cards: List<CardEntity>,
        txs: List<TransactionEntity>,
        rules: List<CustomRuleEntity>,
        merchantCategories: List<MerchantCategoryEntity>,
        loungeVisits: List<LoungeVisitEntity>,
        debtEntries: List<DebtEntryEntity> = emptyList(),
        debtAllocations: List<DebtAllocationEntity> = emptyList(),
    ) {
        deleteAllDebtAllocations()
        deleteAllDebtEntries()
        deleteAllTx()
        deleteAllCards()
        deleteAllRules()
        deleteAllMerchantCategories()
        deleteAllLoungeVisits()
        insertCards(cards)
        insertTxs(txs)
        insertRules(rules)
        insertMerchantCategories(merchantCategories)
        insertLoungeVisits(loungeVisits)
        insertDebtEntries(debtEntries)
        insertDebtAllocations(debtAllocations)
    }

    // Sổ nợ
    @Query("SELECT * FROM debt_entries ORDER BY time DESC, id DESC")
    abstract fun observeDebtEntries(): Flow<List<DebtEntryEntity>>

    @Query("SELECT * FROM debt_entries")
    abstract suspend fun getDebtEntries(): List<DebtEntryEntity>

    @Query("SELECT * FROM debt_allocations")
    abstract fun observeDebtAllocations(): Flow<List<DebtAllocationEntity>>

    @Query("SELECT * FROM debt_allocations")
    abstract suspend fun getDebtAllocations(): List<DebtAllocationEntity>

    @Insert
    abstract suspend fun insertDebtEntry(entry: DebtEntryEntity): Long

    @Upsert
    abstract suspend fun upsertDebtEntry(entry: DebtEntryEntity): Long

    @Insert
    abstract suspend fun insertDebtEntries(entries: List<DebtEntryEntity>)

    @Insert
    abstract suspend fun insertDebtAllocations(allocations: List<DebtAllocationEntity>)

    @Query("DELETE FROM debt_entries WHERE id = :id")
    abstract suspend fun deleteDebtEntryRow(id: Long)

    @Query("DELETE FROM debt_allocations WHERE paymentId = :id OR chargeId = :id")
    abstract suspend fun deleteAllocationsOf(id: Long)

    @Query("DELETE FROM debt_allocations WHERE paymentId = :paymentId")
    abstract suspend fun deleteAllocationsOfPayment(paymentId: Long)

    /** Xoá một khoản nợ / lần trả cùng các phần cấn trừ của nó. */
    @Transaction
    open suspend fun deleteDebtEntry(id: Long) {
        deleteAllocationsOf(id)
        deleteDebtEntryRow(id)
    }

    /** Lưu một lần trả và thay toàn bộ phần cấn trừ của nó. */
    @Transaction
    open suspend fun savePayment(payment: DebtEntryEntity, allocations: Map<Long, Long>): Long {
        val id = upsertDebtEntry(payment).let { if (it == -1L) payment.id else it }
        deleteAllocationsOfPayment(id)
        insertDebtAllocations(allocations.filterValues { it > 0 }.map { (charge, amount) -> DebtAllocationEntity(paymentId = id, chargeId = charge, amount = amount) })
        return id
    }

    @Query("DELETE FROM debt_entries")
    abstract suspend fun deleteAllDebtEntries()

    @Query("DELETE FROM debt_allocations")
    abstract suspend fun deleteAllDebtAllocations()

    // Danh mục theo nơi giao dịch
    @Query("SELECT * FROM merchant_categories")
    abstract fun observeMerchantCategories(): Flow<List<MerchantCategoryEntity>>

    @Query("SELECT * FROM merchant_categories")
    abstract suspend fun getMerchantCategories(): List<MerchantCategoryEntity>

    @Upsert
    abstract suspend fun upsertMerchantCategory(item: MerchantCategoryEntity)

    @Query("DELETE FROM merchant_categories")
    abstract suspend fun deleteAllMerchantCategories()

    @Insert
    abstract suspend fun insertMerchantCategories(items: List<MerchantCategoryEntity>)

    // Lịch sử thông báo của app
    @Query("SELECT * FROM app_notifications ORDER BY time DESC, id DESC")
    abstract fun observeNotifications(): Flow<List<AppNotificationEntity>>

    @Insert
    abstract suspend fun insertNotification(item: AppNotificationEntity)

    @Query("SELECT COUNT(*) FROM app_notifications WHERE title = :title AND text = :text AND time >= :since")
    abstract suspend fun countSameNotification(title: String, text: String, since: Long): Int

    @Query("UPDATE app_notifications SET read = 1 WHERE id = :id")
    abstract suspend fun markNotificationRead(id: Long)

    @Query("UPDATE app_notifications SET read = 1 WHERE kind = :kind")
    abstract suspend fun markAllNotificationsRead(kind: AppNotificationKind)

    @Query("DELETE FROM app_notifications WHERE kind = :kind")
    abstract suspend fun clearNotifications(kind: AppNotificationKind)

    @Query("DELETE FROM app_notifications WHERE time < :before")
    abstract suspend fun pruneNotifications(before: Long)

    // Lượt dùng phòng chờ
    @Query("SELECT * FROM lounge_visits ORDER BY date DESC, id DESC")
    abstract fun observeLoungeVisits(): Flow<List<LoungeVisitEntity>>

    @Query("SELECT * FROM lounge_visits")
    abstract suspend fun getLoungeVisits(): List<LoungeVisitEntity>

    @Insert
    abstract suspend fun insertLoungeVisit(visit: LoungeVisitEntity)

    @Insert
    abstract suspend fun insertLoungeVisits(visits: List<LoungeVisitEntity>)

    @Query("DELETE FROM lounge_visits WHERE id = :id")
    abstract suspend fun deleteLoungeVisit(id: Long)

    @Query("DELETE FROM lounge_visits WHERE cardId = :cardId")
    abstract suspend fun deleteLoungeVisitsOfCard(cardId: Long)

    @Query("DELETE FROM lounge_visits")
    abstract suspend fun deleteAllLoungeVisits()

    // Mẫu thông báo tự tạo
    @Query("SELECT * FROM custom_rules ORDER BY bank, name")
    abstract fun observeRules(): Flow<List<CustomRuleEntity>>

    @Query("SELECT * FROM custom_rules WHERE enabled = 1")
    abstract suspend fun enabledRules(): List<CustomRuleEntity>

    @Upsert
    abstract suspend fun upsertRule(rule: CustomRuleEntity): Long

    @Query("DELETE FROM custom_rules WHERE id = :id")
    abstract suspend fun deleteRule(id: Long)
}

@Database(
    entities = [
        CardEntity::class, TransactionEntity::class, NotificationLogEntity::class, CustomRuleEntity::class,
        MerchantCategoryEntity::class, LoungeVisitEntity::class, AppNotificationEntity::class,
        DebtEntryEntity::class, DebtAllocationEntity::class,
    ],
    version = 13,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        /** v2: tổ chức thẻ, kiểu / ảnh thẻ, ngày hết hạn, phí thường niên. Giữ nguyên dữ liệu cũ. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN network TEXT")
                db.execSQL("ALTER TABLE cards ADD COLUMN style TEXT")
                db.execSQL("ALTER TABLE cards ADD COLUMN imagePath TEXT")
                db.execSQL("ALTER TABLE cards ADD COLUMN expiryMonth INTEGER")
                db.execSQL("ALTER TABLE cards ADD COLUMN expiryYear INTEGER")
                db.execSQL("ALTER TABLE cards ADD COLUMN annualFee INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cards ADD COLUMN feeMonth INTEGER")
            }
        }

        /** v3: bảng mẫu thông báo tự tạo. SQL chép từ schema Room sinh ra. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_CUSTOM_RULES)
            }
        }

        /** v4: danh mục chi tiêu, danh mục đã nhớ theo nơi giao dịch, chính sách ưu đãi của thẻ. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN category TEXT")
                db.execSQL("ALTER TABLE cards ADD COLUMN rewardPolicy TEXT")
                db.execSQL(CREATE_MERCHANT_CATEGORIES)
            }
        }

        /** v7: lịch sử thông báo của app. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_APP_NOTIFICATIONS)
                db.execSQL(CREATE_APP_NOTIFICATIONS_INDEX)
            }
        }

        /** v8: loại khoản cộng (hoàn hàng / cashback / khác) và đơn gốc của khoản hoàn hàng. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `creditKind` TEXT")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `refundOf` INTEGER")
            }
        }

        /** v9: miễn phí thường niên những năm đầu. */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cards` ADD COLUMN `feeFreeUntil` TEXT")
            }
        }

        /** v12: chuyển đổi trả góp. */
        /** v13: đánh dấu giao dịch thanh toán online. */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `online` INTEGER")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `installment` TEXT")
            }
        }

        /** v11: ảnh hoá đơn của giao dịch. */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `receiptPath` TEXT")
            }
        }

        /** v10: sổ nợ trong gia đình. */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_DEBT_ENTRIES)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_entries_txId` ON `debt_entries` (`txId`)")
                db.execSQL(CREATE_DEBT_ALLOCATIONS)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_allocations_paymentId` ON `debt_allocations` (`paymentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_allocations_chargeId` ON `debt_allocations` (`chargeId`)")
            }
        }
        private const val CREATE_DEBT_ENTRIES = "CREATE TABLE IF NOT EXISTS `debt_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `amount` INTEGER NOT NULL, `time` INTEGER NOT NULL, `note` TEXT NOT NULL, `txId` INTEGER)"
        private const val CREATE_DEBT_ALLOCATIONS = "CREATE TABLE IF NOT EXISTS `debt_allocations` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `paymentId` INTEGER NOT NULL, `chargeId` INTEGER NOT NULL, `amount` INTEGER NOT NULL)"

        /** v6: đánh dấu giao dịch nước ngoài. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN overseas INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v5: lịch sử dùng phòng chờ. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_LOUNGE_VISITS)
                db.execSQL(CREATE_LOUNGE_VISITS_INDEX)
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "vithe.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13)
                .build()
                .also { instance = it }
        }
    }
}

private const val CREATE_CUSTOM_RULES =
    "CREATE TABLE IF NOT EXISTS `custom_rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `bank` TEXT NOT NULL, `name` TEXT NOT NULL, `sourceType` TEXT NOT NULL, `sourceValue` TEXT NOT NULL, `sample` TEXT NOT NULL, `amountStart` INTEGER NOT NULL, `amountEnd` INTEGER NOT NULL, `last4Start` INTEGER, `last4End` INTEGER, `merchantStart` INTEGER, `merchantEnd` INTEGER, `defaultType` TEXT NOT NULL, `paymentKeywords` TEXT NOT NULL, `refundKeywords` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"

private const val CREATE_MERCHANT_CATEGORIES =
    "CREATE TABLE IF NOT EXISTS `merchant_categories` (`merchantKey` TEXT NOT NULL, `category` TEXT NOT NULL, PRIMARY KEY(`merchantKey`))"

private const val CREATE_LOUNGE_VISITS =
    "CREATE TABLE IF NOT EXISTS `lounge_visits` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `cardId` INTEGER NOT NULL, `date` TEXT NOT NULL, `international` INTEGER NOT NULL, `note` TEXT NOT NULL)"
private const val CREATE_LOUNGE_VISITS_INDEX = "CREATE INDEX IF NOT EXISTS `index_lounge_visits_cardId` ON `lounge_visits` (`cardId`)"

private const val CREATE_APP_NOTIFICATIONS =
    "CREATE TABLE IF NOT EXISTS `app_notifications` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `text` TEXT NOT NULL, `time` INTEGER NOT NULL, `read` INTEGER NOT NULL, `cardId` INTEGER, `txId` INTEGER)"
private const val CREATE_APP_NOTIFICATIONS_INDEX = "CREATE INDEX IF NOT EXISTS `index_app_notifications_time` ON `app_notifications` (`time`)"
