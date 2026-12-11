package vn.vithe.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class TxType(val label: String) {
    EXPENSE("Chi tiêu"),
    REFUND("Hoàn tiền"),
    PAYMENT("Thanh toán thẻ"),
}

enum class TxSource { MANUAL, NOTIFICATION }

@Entity(tableName = "cards")
data class CardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bank: Bank,
    val name: String,
    /** Chỉ lưu 4 số cuối, không bao giờ lưu số thẻ đầy đủ. */
    val last4: String,
    val creditLimit: Long,
    /** Ngày chốt sao kê trong tháng (1-31). */
    val statementDay: Int,
    /** Số ngày từ ngày sao kê đến hạn thanh toán. */
    val dueDays: Int,
    /** Số tiền sao kê gần nhất còn phải trả tại thời điểm thêm thẻ. */
    val initialDebt: Long = 0,
    val color: Long = bank.color,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "transactions", indices = [Index("cardId"), Index("time")])
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** null = chưa gán được thẻ, cần người dùng xác nhận. */
    val cardId: Long?,
    val amount: Long,
    val type: TxType,
    val merchant: String = "",
    val note: String = "",
    val time: Long = System.currentTimeMillis(),
    val source: TxSource = TxSource.MANUAL,
    val rawText: String? = null,
    val needsReview: Boolean = false,
)

/** Nhật ký thông báo ngân hàng đã bắt được, dùng để kiểm tra và cải thiện bộ đọc. */
@Entity(tableName = "notification_logs", indices = [Index("time")])
data class NotificationLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appName: String,
    val bank: Bank,
    val text: String,
    val time: Long,
    val savedTxId: Long? = null,
)
