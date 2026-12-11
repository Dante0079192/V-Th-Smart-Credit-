package vn.vithe.domain

import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Số liệu cho tab Tổng quan. Mọi hàm là hàm thuần để kiểm tra được bằng unit test. */
object Insights {

    /** Thẻ quẹt hôm nay được miễn lãi bao nhiêu ngày (đến hạn của kỳ sao kê chứa giao dịch hôm nay). */
    data class SwipeAdvice(val status: CardStatus, val statementDate: LocalDate, val dueDate: LocalDate, val freeDays: Long)

    fun swipeAdvice(statuses: List<CardStatus>, today: LocalDate): List<SwipeAdvice> = statuses
        .filter { it.available > 0 }
        .map { s ->
            val statement = Billing.statementOnOrAfter(s.card.statementDay, today)
            val due = statement.plusDays(s.card.dueDays.toLong())
            SwipeAdvice(s, statement, due, ChronoUnit.DAYS.between(today, due))
        }
        .sortedByDescending { it.freeDays }

    data class MonthSpending(
        val total: Long,
        /** Cùng khoảng ngày của tháng trước (1 → hôm nay), để so sánh công bằng. */
        val lastMonthSamePeriod: Long,
        val byCard: List<Pair<Long, Long>>,
    ) {
        /** % thay đổi so với cùng kỳ tháng trước, null nếu tháng trước không chi gì. */
        val changePercent: Int?
            get() = if (lastMonthSamePeriod > 0) (((total - lastMonthSamePeriod) * 100) / lastMonthSamePeriod).toInt() else null
    }

    /** Chi tiêu ròng (chi tiêu trừ hoàn tiền), chỉ tính giao dịch đã gán thẻ. */
    fun monthSpending(txs: List<TransactionEntity>, today: LocalDate, zone: ZoneId): MonthSpending {
        val thisStart = today.withDayOfMonth(1)
        val lastStart = thisStart.minusMonths(1)
        val lastEnd = lastStart.withDayOfMonth(minOf(today.dayOfMonth, lastStart.lengthOfMonth()))
        fun inRange(tx: TransactionEntity, from: LocalDate, to: LocalDate): Boolean {
            val d = date(tx.time, zone)
            return !d.isBefore(from) && !d.isAfter(to)
        }
        val spend = Refunds.netted(txs).filter { it.cardId != null && it.type != TxType.PAYMENT }
        val thisMonth = spend.filter { inRange(it, thisStart, today) }
        return MonthSpending(
            total = thisMonth.sumOf { Billing.signedAmount(it) },
            lastMonthSamePeriod = spend.filter { inRange(it, lastStart, lastEnd) }.sumOf { Billing.signedAmount(it) },
            byCard = thisMonth.groupBy { it.cardId!! }
                .map { (id, list) -> id to list.sumOf { Billing.signedAmount(it) } }
                .filter { it.second > 0 }
                .sortedByDescending { it.second },
        )
    }

    /** Chi tiêu ròng tháng này theo danh mục, lớn nhất trước. */
    fun byCategory(
        txs: List<TransactionEntity>,
        today: LocalDate,
        zone: ZoneId,
        categoryOf: (TransactionEntity) -> Category?,
    ): List<Pair<Category, Long>> {
        val start = today.withDayOfMonth(1)
        return Refunds.netted(txs)
            .filter { it.cardId != null && it.type != TxType.PAYMENT && !date(it.time, zone).isBefore(start) && !date(it.time, zone).isAfter(today) }
            .groupBy { categoryOf(it) ?: Category.OTHER }
            .map { (c, list) -> c to list.sumOf { Billing.signedAmount(it) } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
    }

    data class Merchant(val name: String, val total: Long, val count: Int)

    /** Nơi chi tiêu nhiều nhất trong tháng, gộp các biến thể tên ("Grab* ABC123" và "GRAB"). */
    fun topMerchants(txs: List<TransactionEntity>, today: LocalDate, zone: ZoneId, limit: Int = 5): List<Merchant> {
        val start = today.withDayOfMonth(1)
        return txs
            .filter { it.type == TxType.EXPENSE && it.merchant.isNotBlank() && !date(it.time, zone).isBefore(start) }
            .groupBy { displayKey(it.merchant) }
            .map { (_, list) ->
                val name = list.groupingBy { cleanName(it.merchant) }.eachCount().maxBy { it.value }.key
                Merchant(name, list.sumOf { it.amount }, list.size)
            }
            .sortedByDescending { it.total }
            .take(limit)
    }

    /**
     * Khoá gộp tên để thống kê: bỏ dấu, hoa thường, dấu câu ("Shopee.." = "SHOPEE" = "shopee",
     * "Bệnh viện Hồng Ngọc" = "BENH VIEN HONG NGOC"). Không dùng cho danh mục đã nhớ (vẫn theo [merchantKey]).
     */
    fun displayKey(merchant: String): String =
        vn.vithe.parser.NotificationParser.fold(merchant.substringBefore('*')).replace(Regex("""[^a-z0-9]+"""), " ").trim()

    /** Tên hiển thị: bỏ phần sau dấu * và dấu câu thừa ở cuối ("Shopee.." → "Shopee"). */
    fun cleanName(merchant: String): String = merchant.substringBefore('*').trim().trimEnd('.', ',', '-', ' ', ':')

    fun merchantKey(merchant: String): String = merchant.substringBefore('*').trim().uppercase().replace(Regex("""\s+"""), " ")

    /** Ngày cuối cùng thẻ còn dùng được (cuối tháng hết hạn). */
    fun expiryDate(card: CardEntity): LocalDate? {
        val m = card.expiryMonth ?: return null
        val y = card.expiryYear ?: return null
        if (m !in 1..12) return null
        return YearMonth.of(y, m).atEndOfMonth()
    }

    /** Ngày 1 của tháng thu phí thường niên sắp tới (tính cả tháng hiện tại). */
    fun nextFeeDate(card: CardEntity, today: LocalDate): LocalDate? {
        val m = card.feeMonth?.takeIf { it in 1..12 } ?: return null
        val thisYear = LocalDate.of(today.year, m, 1)
        return if (YearMonth.from(thisYear) >= YearMonth.from(today)) thisYear else thisYear.plusYears(1)
    }

    /** Tháng cuối cùng được miễn phí theo ưu đãi mở thẻ. */
    fun feeFreeUntil(card: CardEntity): YearMonth? = card.feeFreeUntil?.let { runCatching { YearMonth.parse(it) }.getOrNull() }

    /** Lần thu phí vào tháng của [feeDate] có được miễn theo ưu đãi mở thẻ không. Không rõ tháng thu phí thì xét chính ngày đó. */
    fun isFeeFree(card: CardEntity, feeDate: LocalDate): Boolean = feeFreeUntil(card)?.let { YearMonth.from(feeDate) <= it } ?: false

    /** Năm phí chứa ngày [day]: ngày 1 tháng thu phí gần nhất không sau [day]; không rõ tháng thu phí thì là chính [day]. */
    fun feeDateCovering(card: CardEntity, day: LocalDate): LocalDate {
        val m = card.feeMonth?.takeIf { it in 1..12 } ?: return day
        val thisYear = LocalDate.of(day.year, m, 1)
        return if (YearMonth.from(thisYear) <= YearMonth.from(day)) thisYear else thisYear.minusYears(1)
    }

    /** Nhắc gia hạn / phí thường niên vào đúng các mốc: leadDays, 7, 1 ngày và đúng ngày. */
    fun renewalMessages(card: CardEntity, today: LocalDate, leadDays: Int, formatMoney: (Long) -> String): List<String> {
        val marks = setOf(leadDays.toLong(), 7L, 1L, 0L).filter { it <= leadDays }
        val out = mutableListOf<String>()
        expiryDate(card)?.let { exp ->
            val days = ChronoUnit.DAYS.between(today, exp)
            if (days in marks) {
                out += if (days == 0L) "Thẻ hết hạn hôm nay (${"%02d/%d".format(card.expiryMonth, card.expiryYear)}). Liên hệ ngân hàng để nhận thẻ mới."
                else "Thẻ hết hạn sau $days ngày (${"%02d/%d".format(card.expiryMonth, card.expiryYear)}). Kiểm tra thẻ mới hoặc liên hệ ngân hàng."
            }
        }
        nextFeeDate(card, today)?.let { fee ->
            val days = ChronoUnit.DAYS.between(today, fee)
            if (days in marks && days > 0 && !isFeeFree(card, fee)) {
                val amount = if (card.annualFee > 0) " ${formatMoney(card.annualFee)}" else ""
                out += "Tháng ${fee.monthValue} ngân hàng thu phí thường niên$amount. Kiểm tra điều kiện miễn phí trước khi bị thu."
            }
        }
        return out
    }

    private fun date(millis: Long, zone: ZoneId): LocalDate =
        java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
}
