package vn.vithe.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

enum class TxType(val label: String) {
    EXPENSE("Chi tiêu"),
    REFUND("Hoàn tiền"),
    PAYMENT("Thanh toán thẻ"),
}

/** Nguồn giao dịch. STATEMENT: nhập từ sao kê (PDF / ảnh). Lưu tên enum, thêm giá trị không cần đổi database. */
enum class TxSource { MANUAL, NOTIFICATION, STATEMENT }

/** Loại của một khoản tiền cộng vào thẻ (giao dịch REFUND). Lưu tên enum trong database. */
enum class CreditKind(val label: String, val short: String) {
    /** Trả lại tiền đơn hàng: trừ vào đơn gốc, cashback đơn đó giảm theo. */
    MERCHANT_REFUND("Hoàn hàng / huỷ đơn", "Hoàn hàng"),
    /** Ngân hàng trả ưu đãi hoàn tiền: không phải chi tiêu bị huỷ. */
    CASHBACK("Cashback từ ngân hàng", "Cashback"),
    /** Hoàn phí, điều chỉnh...: chỉ giảm dư nợ. */
    OTHER("Khoản cộng khác", "Khoản khác");

    companion object {
        fun of(name: String?): CreditKind? = entries.firstOrNull { it.name == name }
    }
}

@Serializable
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
    // Từ phiên bản database 2
    /** Tổ chức thẻ (CardNetwork.name), null = chưa chọn. */
    val network: String? = null,
    /** Kiểu hiển thị (CardStyle.name), null = màu ngân hàng. */
    val style: String? = null,
    /** Ảnh thẻ thật trong bộ nhớ riêng của app, ưu tiên hơn style. */
    val imagePath: String? = null,
    val expiryMonth: Int? = null,
    /** Năm đủ 4 chữ số. */
    val expiryYear: Int? = null,
    @ColumnInfo(defaultValue = "0") val annualFee: Long = 0,
    /** Tháng thu phí thường niên (1-12), null = không rõ. */
    val feeMonth: Int? = null,
    // Từ phiên bản database 9
    /** Ưu đãi mở thẻ: miễn phí thường niên đến hết tháng này (yyyy-MM), null = không có. */
    val feeFreeUntil: String? = null,
    // Từ phiên bản database 4
    /** Chính sách ưu đãi (RewardPolicy dạng JSON), null = chưa thiết lập. */
    val rewardPolicy: String? = null,
)

@Serializable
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
    // Từ phiên bản database 4
    /** Danh mục người dùng chọn riêng cho giao dịch (Category.name); null = tự gán theo nơi giao dịch. */
    val category: String? = null,
    // Từ phiên bản database 6
    /** Giao dịch ở nước ngoài / ngoại tệ, người dùng tự đánh dấu. */
    @ColumnInfo(defaultValue = "0") val overseas: Boolean = false,
    // Từ phiên bản database 8
    /** Với khoản cộng: CreditKind.name; null = chưa phân loại (trừ vào chi tiêu ngày nhận như trước). */
    val creditKind: String? = null,
    /** Với hoàn hàng: id giao dịch chi tiêu gốc. */
    val refundOf: Long? = null,
    // Từ phiên bản database 11
    /** Ảnh hoá đơn trong bộ nhớ riêng của app (filesDir/receipts), null = không có. */
    val receiptPath: String? = null,
    // Từ phiên bản database 12
    /** Kế hoạch trả góp (InstallmentPlan dạng JSON), null = không trả góp. */
    val installment: String? = null,
    // Từ phiên bản database 13
    /** Thanh toán online (web / app, không quẹt trực tiếp); null = tự đoán theo danh mục (Mua sắm online). */
    val online: Boolean? = null,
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

/** Nguồn của mẫu tự tạo: thông báo của một app (theo tên gói) hoặc email (theo người gửi / tên miền). */
enum class RuleSource(val label: String) { APP("App ngân hàng"), EMAIL("Email") }

/**
 * Mẫu thông báo người dùng tự dạy cho ngân hàng chưa có bộ đọc sẵn.
 * Lưu mẫu gốc và vị trí các trường đã đánh dấu; khuôn so khớp được dựng lại khi chạy (CustomRules).
 */
@Serializable
@Entity(tableName = "custom_rules")
data class CustomRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bank: Bank,
    val name: String,
    val sourceType: RuleSource,
    /** Tên gói app, hoặc địa chỉ / tên miền người gửi email (viết thường). */
    val sourceValue: String,
    val sample: String,
    val amountStart: Int,
    val amountEnd: Int,
    val last4Start: Int? = null,
    val last4End: Int? = null,
    val merchantStart: Int? = null,
    val merchantEnd: Int? = null,
    /** Loại giao dịch khi mẫu không có dấu +/− trước số tiền và không khớp từ khoá. */
    val defaultType: TxType = TxType.EXPENSE,
    /** Từ khoá (cách nhau dấu phẩy) để nhận là thanh toán thẻ / hoàn tiền. */
    val paymentKeywords: String = "",
    val refundKeywords: String = "",
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Danh mục người dùng đã chọn cho một nơi giao dịch, áp dụng cho mọi giao dịch ở đó (cũ và mới). */
@Serializable
@Entity(tableName = "merchant_categories")
data class MerchantCategoryEntity(
    /** Categorizer.merchantKey(...) */
    @PrimaryKey val merchantKey: String,
    val category: String,
)

/** Một lần dùng phòng chờ sân bay, người dùng tự ghi. Ngày dạng yyyy-MM-dd. */
@Serializable
@Entity(tableName = "lounge_visits", indices = [Index("cardId")])
data class LoungeVisitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardId: Long,
    val date: String,
    val international: Boolean,
    val note: String = "",
)

/**
 * Sổ nợ trong gia đình. CHARGE: một khoản người kia nợ, thường gắn với một giao dịch chi tiêu ([txId]),
 * hoặc nhập tay cho khoản cũ (txId = null). PAYMENT: một lần trả, gắn với khoản thanh toán thẻ ([txId]) hoặc nhập tay.
 * Không ảnh hưởng dư nợ thẻ, chi tiêu hay ưu đãi.
 */
@Serializable
@Entity(tableName = "debt_entries", indices = [Index("txId")])
data class DebtEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: DebtKind,
    val amount: Long,
    val time: Long,
    val note: String = "",
    val txId: Long? = null,
)

enum class DebtKind { CHARGE, PAYMENT }

/** Một lần trả cấn trừ bao nhiêu vào khoản nợ nào. */
@Serializable
@Entity(tableName = "debt_allocations", indices = [Index("paymentId"), Index("chargeId")])
data class DebtAllocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val paymentId: Long,
    val chargeId: Long,
    val amount: Long,
)

enum class AppNotificationKind(val label: String) { REMINDER("Nhắc lịch"), TRANSACTION("Biến động") }

/** Lịch sử thông báo của Ví Thẻ, xem lại ở biểu tượng chuông. Giữ 90 ngày, không đưa vào file sao lưu. */
@Entity(tableName = "app_notifications", indices = [Index("time")])
data class AppNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: AppNotificationKind,
    val title: String,
    val text: String,
    val time: Long,
    val read: Boolean = false,
    val cardId: Long? = null,
    val txId: Long? = null,
)
