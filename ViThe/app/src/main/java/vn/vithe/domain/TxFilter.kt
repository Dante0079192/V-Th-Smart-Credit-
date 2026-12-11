package vn.vithe.domain

import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.parser.NotificationParser
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Tiền ra = chi tiêu; tiền vào = thanh toán thẻ và hoàn tiền. */
enum class Direction(val label: String) { ALL("Tất cả"), OUT("Tiền ra"), IN("Tiền vào") }

enum class Period(val label: String) {
    ALL("Mọi lúc"),
    TODAY("Hôm nay"),
    LAST_7_DAYS("7 ngày"),
    THIS_MONTH("Tháng này"),
    /** Kỳ sao kê đang chạy của từng thẻ (chưa chốt). */
    CURRENT_CYCLE("Kỳ đang chạy"),
    /** Đã lên sao kê: quẹt đến hết ngày chốt gần nhất của từng thẻ, phải trả trước hạn sắp tới. */
    STATEMENTED("Đã lên sao kê"),
    CUSTOM("Tự chọn"),
}

data class TxFilter(
    val query: String = "",
    val cardIds: Set<Long> = emptySet(),
    val direction: Direction = Direction.ALL,
    val period: Period = Period.ALL,
    val customFrom: LocalDate? = null,
    val customTo: LocalDate? = null,
    /** Category.name; rỗng = mọi danh mục. Lọc danh mục thì bỏ qua thanh toán thẻ. */
    val categories: Set<String> = emptySet(),
    /** Chỉ giao dịch đã chuyển trả góp. */
    val installmentOnly: Boolean = false,
) {
    val isActive: Boolean
        get() = query.isNotBlank() || cardIds.isNotEmpty() || direction != Direction.ALL || period != Period.ALL ||
            categories.isNotEmpty() || installmentOnly

    /**
     * @param cycleStarts ngày đầu kỳ sao kê hiện tại của từng thẻ, dùng cho Period.CURRENT_CYCLE.
     */
    fun apply(
        txs: List<TransactionEntity>,
        today: LocalDate,
        zone: ZoneId,
        cycleStarts: Map<Long, LocalDate> = emptyMap(),
        categoryOf: (TransactionEntity) -> Category? = { null },
    ): List<TransactionEntity> {
        val q = NotificationParser.fold(query.trim())
        return txs.filter { tx ->
            val date = Instant.ofEpochMilli(tx.time).atZone(zone).toLocalDate()
            (cardIds.isEmpty() || tx.cardId in cardIds) &&
                (!installmentOnly || tx.installment != null) &&
                (categories.isEmpty() || categoryOf(tx)?.name in categories) &&
                when (direction) {
                    Direction.ALL -> true
                    Direction.OUT -> tx.type == TxType.EXPENSE
                    Direction.IN -> tx.type != TxType.EXPENSE
                } &&
                when (period) {
                    Period.ALL -> true
                    Period.TODAY -> date == today
                    Period.LAST_7_DAYS -> !date.isBefore(today.minusDays(6)) && !date.isAfter(today)
                    Period.THIS_MONTH -> date.year == today.year && date.month == today.month
                    Period.CURRENT_CYCLE -> tx.cardId?.let(cycleStarts::get)?.let { !date.isBefore(it) } ?: false
                    Period.STATEMENTED -> tx.cardId?.let(cycleStarts::get)?.let { date.isBefore(it) } ?: false
                    Period.CUSTOM -> (customFrom == null || !date.isBefore(customFrom)) &&
                        (customTo == null || !date.isAfter(customTo))
                } &&
                (q.isEmpty() || NotificationParser.fold("${tx.merchant} ${tx.note} ${tx.rawText.orEmpty()}").contains(q))
        }
    }
}
