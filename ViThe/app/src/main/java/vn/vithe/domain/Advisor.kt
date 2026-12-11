package vn.vithe.domain

import vn.vithe.data.LoungeVisitEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Khoản lặp lại. `months` là chu kỳ: 1 = hằng tháng, 12 = hằng năm. */
data class Recurring(
    val name: String,
    val amount: Long,
    val cardId: Long?,
    val months: Int,
    val last: LocalDate,
    val next: LocalDate,
    /** true = đã thấy lặp lại trong giao dịch; false = đoán theo tên dịch vụ, mới thấy một lần. */
    val confirmed: Boolean,
    /** Số tiền kỳ trước nếu có thay đổi đáng kể. */
    val previousAmount: Long? = null,
) {
    val monthlyCost: Long get() = amount / months
}

object Recurrings {
    /** Dịch vụ thu hằng tháng phổ biến: thấy một lần đã coi là có thể định kỳ. */
    private val SUBSCRIPTIONS = listOf(
        "NETFLIX", "SPOTIFY", "YOUTUBE", "ICLOUD", "APPLE.COM", "GOOGLE ONE", "CHATGPT", "OPENAI", "CLAUDE", "ANTHROPIC",
        "DISNEY", "FPT PLAY", "VIEON", "CANVA", "ADOBE",
    )
    private val MONTHLY = 25L..35L
    private val YEARLY = 350L..380L
    /** Số tiền các lần chênh quá 30% thì không coi là cùng một khoản định kỳ. */
    private const val SIMILAR = 1.3
    /** Quá hạn kỳ tiếp theo từng này ngày thì coi như đã huỷ. */
    private const val STALE_DAYS = 15L

    fun detect(txs: List<TransactionEntity>, today: LocalDate, zone: ZoneId): List<Recurring> =
        txs.filter { it.type == TxType.EXPENSE && it.merchant.isNotBlank() }
            .groupBy { Insights.merchantKey(it.merchant) }
            .mapNotNull { (key, list) ->
                val sorted = list.sortedBy { it.time }
                val days = sorted.map { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }
                val last = sorted.last()
                val name = last.merchant.substringBefore('*').trim()
                if (sorted.size >= 2) {
                    val gaps = days.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }
                    val months = when {
                        gaps.all { it in MONTHLY } -> 1
                        gaps.all { it in YEARLY } -> 12
                        else -> return@mapNotNull null
                    }
                    val amounts = sorted.map { it.amount }
                    if (amounts.max() > amounts.min() * SIMILAR) return@mapNotNull null
                    val next = days.last().plusMonths(months.toLong())
                    if (ChronoUnit.DAYS.between(next, today) > STALE_DAYS) return@mapNotNull null
                    val before = sorted[sorted.size - 2].amount
                    Recurring(name, last.amount, last.cardId, months, days.last(), next, true, before.takeIf { last.amount > before * 1.05 })
                } else {
                    if (SUBSCRIPTIONS.none { key.contains(it) }) return@mapNotNull null
                    val next = days.last().plusMonths(1)
                    if (ChronoUnit.DAYS.between(next, today) > STALE_DAYS) return@mapNotNull null
                    Recurring(name, last.amount, last.cardId, 1, days.last(), next, false)
                }
            }
            .sortedByDescending { it.monthlyCost }
}

data class Forecast(val spent: Long, val projected: Long, val daysLeft: Long)

object Forecasts {
    private const val MIN_DAYS = 7L
    private const val MIN_TXS = 3

    /**
     * Dự báo chi tiêu cuối kỳ đang chạy theo tốc độ chi thường ngày. Khoản bất thường đã phát sinh giữ nguyên,
     * không nhân lên. Null khi kỳ đã xong hoặc dữ liệu còn quá ít để đoán.
     */
    fun project(txs: List<TransactionEntity>, filter: ReportFilter, today: LocalDate, zone: ZoneId): Forecast? {
        val range = Reports.range(filter.unit, filter.anchor)
        if (today !in range || today == range.end) return null
        val elapsed = ChronoUnit.DAYS.between(range.start, today) + 1
        val inRange = Reports.inRange(txs, range, zone).filter { !Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate().isAfter(today) }
        if (elapsed < MIN_DAYS || inRange.size < MIN_TXS) return null
        val threshold = Reports.unusualThreshold(txs)
        val (unusual, normal) = inRange.partition { it.amount >= threshold }
        val total = ChronoUnit.DAYS.between(range.start, range.end) + 1
        val rate = normal.sumOf { Billing.signedAmount(it) }.coerceAtLeast(0).toDouble() / elapsed
        val spent = inRange.sumOf { Billing.signedAmount(it) }.coerceAtLeast(0)
        return Forecast(spent, unusual.sumOf { Billing.signedAmount(it) } + (rate * total).toLong(), ChronoUnit.DAYS.between(today, range.end))
    }
}

enum class AdviceKind { RISK, SAVE, EARN, INFO }

data class Advice(val kind: AdviceKind, val text: String, val cardId: Long? = null)

/** Gợi ý tự động: chỉ nêu việc làm được ngay, việc gấp xếp trước. */
object Advisor {
    private const val SPIKE_PERCENT = 50
    private const val SPIKE_MIN = 500_000L
    private const val HIGH_USAGE = 0.7f
    /** Chỉ nhắc mốc còn thiếu không quá 30% ngưỡng. */
    private const val NEAR = 0.3
    private const val FEE_DAYS = 60L
    private const val LOUNGE_DAYS = 14L
    /** Tiền bỏ lỡ trong tháng từ mức này mới nhắc. */
    private const val MISSED_MIN = 50_000L

    fun advise(
        statuses: List<CardStatus>,
        txs: List<TransactionEntity>,
        visits: List<LoungeVisitEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        today: LocalDate,
        zone: ZoneId,
        money: (Long) -> String,
        limit: Int = 4,
    ): List<Advice> {
        val out = mutableListOf<Advice>()
        val spend = Reports.spendTxs(txs, false)
        statuses.filter { it.utilization > HIGH_USAGE }.forEach {
            out += Advice(AdviceKind.RISK, "${it.card.name} đã dùng ${(it.utilization * 100).toInt()}% hạn mức, nên trả bớt hoặc chuyển chi tiêu sang thẻ khác.", it.card.id)
        }
        Recurrings.detect(spend, today, zone).filter { it.previousAmount != null }.forEach {
            out += Advice(AdviceKind.SAVE, "${it.name} tăng từ ${money(it.previousAmount!!)} lên ${money(it.amount)}.", it.cardId)
        }
        statuses.forEach { s ->
            val policy = RewardPolicy.decode(s.card.rewardPolicy) ?: return@forEach
            val mine = spend.filter { it.cardId == s.card.id }
            val e = Rewards.estimate(policy, s, mine, categoryOf, today, zone)
            // Đã chi trên thẻ này nhưng chưa đủ tối thiểu thì cả kỳ không được hoàn
            if (e.eligibleSpend > 0 && e.minSpendRemaining > 0) {
                out += Advice(AdviceKind.EARN, "${s.card.name}: còn thiếu ${money(e.minSpendRemaining)} chi tối thiểu, chưa đủ thì kỳ này không được hoàn.", s.card.id)
            }
            if (e.capReached) {
                val other = statuses.filter { it.card.id != s.card.id && it.card.rewardPolicy != null }.maxByOrNull { it.available }
                out += Advice(AdviceKind.SAVE, "${s.card.name} đã chạm trần kỳ này" + (other?.let { ", nên chuyển chi tiêu sang ${it.card.name}." } ?: "."), s.card.id)
            }
            e.nextMilestone?.let { (need, amount) ->
                val target = e.milestoneSpend + need
                if (need <= target * NEAR) out += Advice(AdviceKind.EARN, "${s.card.name}: chi thêm ${money(need)} để nhận thưởng ${money(amount)}.", s.card.id)
            }
            if (e.nextMilestone == null) e.nextTier?.let { (need, _) ->
                val target = e.eligibleSpend + need
                if (need <= target * NEAR) out += Advice(AdviceKind.EARN, "${s.card.name}: chi thêm ${money(need)} để lên bậc hoàn cao hơn.", s.card.id)
            }
            Rewards.feeWaiver(s.card, policy, mine, today, zone)?.let { w ->
                val deadline = w.deadline
                if (!w.done && deadline != null && ChronoUnit.DAYS.between(today, deadline) in 0..FEE_DAYS && w.remaining <= w.target * NEAR) {
                    out += Advice(AdviceKind.SAVE, "${s.card.name}: chi thêm ${money(w.remaining)} trước tháng ${deadline.monthValue} để miễn phí thường niên.", s.card.id)
                }
            }
            policy.lounge?.let { l ->
                val summary = Lounge.summary(s.card, policy, l, mine, visits.filter { it.cardId == s.card.id }, categoryOf, today, zone)
                summary.nextExpiry?.let { (count, date) ->
                    if (ChronoUnit.DAYS.between(today, date) in 0..LOUNGE_DAYS) {
                        out += Advice(AdviceKind.INFO, "${s.card.name} có $count lượt phòng chờ hết hạn ngày ${date.dayOfMonth}/${date.monthValue}.", s.card.id)
                    }
                }
            }
        }
        val filter = ReportFilter(ReportUnit.MONTH, today)
        val missed = Efficiency.missed(statuses.map { it.card }, spend, Reports.range(ReportUnit.MONTH, today), categoryOf, zone)
        if (missed.total >= MISSED_MIN) {
            out += Advice(AdviceKind.SAVE, "Tháng này bỏ lỡ khoảng ${money(missed.total)} vì quẹt chưa đúng thẻ, xem chi tiết ở mục Hiệu quả.")
        }
        Reports.categoryChanges(spend, filter, categoryOf, today, zone)
            .filter { it.previous > 0 && it.delta >= SPIKE_MIN && it.delta * 100 / it.previous >= SPIKE_PERCENT }
            .maxByOrNull { it.delta }?.let {
                out += Advice(AdviceKind.SAVE, "${it.category.label} tăng ${money(it.delta)} so với cùng kỳ tháng trước.")
            }
        return out.sortedBy { it.kind.ordinal }.take(limit)
    }
}
