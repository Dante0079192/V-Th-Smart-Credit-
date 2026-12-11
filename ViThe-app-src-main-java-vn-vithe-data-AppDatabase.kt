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

    @Query("DELETE FROM cards WHERE id = :id")
    abstract suspend fun deleteCardOnly(id: Long)

    @Query("DELETE FROM transactions WHERE cardId = :cardId")
    abstract suspend fun deleteTxOfCard(cardId: Long)

    @Transaction
    open suspend fun deleteCard(id: Long) {
        deleteTxOfCard(id)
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
}

@Database(
    entities = [CardEntity::class, TransactionEntity::class, NotificationLogEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "vithe.db")
                .build()
                .also { instance = it }
        }
    }
}
