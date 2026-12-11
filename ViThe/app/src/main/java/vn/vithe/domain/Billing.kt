package vn.vithe.domain

import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Tình trạng một thẻ tại một ngày cụ thể. */
data class CardStatus(
    val card: CardEntity,
    /** Tổng dư nợ hiện tại. */
    val currentDebt: Long,
    /** Chi tiêu (trừ hoàn tiền) trong kỳ hiện tại, chưa lên sao kê. */
    val cycleSpending: Long,
    /** Số tiền của các kỳ đã chốt sao kê mà chưa trả. */
    val amountDue: Long,
    val lastStatementDate: LocalDate,
    val nextStatementDate: LocalDate,
    /** Hạn thanh toán của kỳ sao kê gần nhất. */
    val dueDate: LocalDate,
    val daysUntilDue: Long,
) {
    val available: Long get() = card.creditLimit - currentDebt
    val utilization: Float
        get() = if (card.creditLimit > 0) (currentDebt.toFloat() / card.creditLimit).coerceIn(0f, 1f) else 0f
    val isPaid: Boolean get() = amountDue <= 0
    val isOverdue: Boolean get() = !isPaid && daysUntilDue < 0
    val nextDueDate: LocalDate get() = nextStatementDate.plusDays(card.dueDays.toLong())
}

object Billing {

    /** Ngày chốt sao kê gần nhất, tính cả hôm nay. Ngày 31 sẽ thành ngày cuối tháng với tháng ngắn. */
    fun statementOnOrBefore(day: Int, ref: LocalDate): LocalDate {
        val inMonth = ref.withDayOfMonth(minOf(day, ref.lengthOfMonth()))
        if (!inMonth.isAfter(ref)) return inMonth
        val prev = ref.minusMonths(1)
        return prev.withDayOfMonth(minOf(day, prev.lengthOfMonth()))
    }

    /** Ngày chốt sao kê sắp tới, tính cả hôm nay: giao dịch hôm nay sẽ nằm trong sao kê này. */
    fun statementOnOrAfter(day: Int, ref: LocalDate): LocalDate {
        val inMonth = ref.withDayOfMonth(minOf(day, ref.lengthOfMonth()))
        if (!inMonth.isBefore(ref)) return inMonth
        val next = ref.plusMonths(1)
        return next.withDayOfMonth(minOf(day, next.lengthOfMonth()))
    }

    fun signedAmount(tx: TransactionEntity): Long = when (tx.type) {
        TxType.EXPENSE -> tx.amount
        TxType.REFUND, TxType.PAYMENT -> -tx.amount
    }

    /**
     * Giao dịch đến hết ngày sao kê thuộc kỳ đó; từ hôm sau thuộc kỳ mới.
     * Số tiền cần trả = toàn bộ dư nợ trừ phần chi tiêu của kỳ hiện tại (chưa lên sao kê).
     */
    fun status(
        card: CardEntity,
        cardTransactions: List<TransactionEntity>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): CardStatus {
        val lastStatement = statementOnOrBefore(card.statementDay, today)
        val nextMonth = lastStatement.plusMonths(1)
        val nextStatement = nextMonth.withDayOfMonth(minOf(card.statementDay, nextMonth.lengthOfMonth()))
        val cycleStart = lastStatement.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        // Trả góp: phí đã lên sao kê cộng vào dư nợ; gốc chưa đến kỳ góp vẫn chiếm hạn mức nhưng chưa phải trả
        // Phí thu một lần đã trừ hạn mức từ ngày chuyển đổi: cộng vào dư nợ ngay, nhưng chỉ phải trả ở sao kê có kỳ góp đầu
        val installments = Installments.adjustment(card, cardTransactions, lastStatement, zone, today)
        val currentDebt = card.initialDebt + cardTransactions.sumOf { signedAmount(it) } + installments.billedFee + installments.earlyFee
        val cycleSpending = cardTransactions
            .filter { it.time >= cycleStart && it.type != TxType.PAYMENT }
            .sumOf { signedAmount(it) }
        val amountDue = (currentDebt - cycleSpending - installments.unbilledPrincipal - installments.earlyFee).coerceAtLeast(0)

        val dueDate = lastStatement.plusDays(card.dueDays.toLong())
        return CardStatus(
            card = card,
            currentDebt = currentDebt,
            cycleSpending = cycleSpending,
            amountDue = amountDue,
            lastStatementDate = lastStatement,
            nextStatementDate = nextStatement,
            dueDate = dueDate,
            daysUntilDue = ChronoUnit.DAYS.between(today, dueDate),
        )
    }
}
