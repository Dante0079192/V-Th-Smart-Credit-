package vn.vithe.domain

import kotlinx.serialization.Serializable
import vn.vithe.data.CardEntity
import vn.vithe.data.LoungeVisitEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Loại lượt tặng. ANY dùng được cho cả quốc nội lẫn quốc tế. */
enum class LoungePool(val label: String) { ANY("Dùng chung"), DOMESTIC("Quốc nội"), INTERNATIONAL("Quốc tế") }

enum class LoungeRefresh(val label: String) { ONCE("Một lần"), YEAR("Mỗi năm"), QUARTER("Mỗi quý") }

/**
 * Quy định phòng chờ của thẻ. Lượt có sẵn cấp theo `refresh`; lượt thưởng cấp theo chi tiêu trong `stepPeriod`.
 * VD cứ 20tr trong quý thêm 1 lượt, tối đa 2 lượt, dùng được đến hết quý: stepSpend 20tr, stepMax 2, stepValidityMonths 0.
 */
@Serializable
data class LoungePolicy(
    val startAny: Int = 0,
    val startDomestic: Int = 0,
    val startInternational: Int = 0,
    val refresh: LoungeRefresh = LoungeRefresh.YEAR,
    /** Ngày làm mới lượt mỗi năm, VD theo ngày mở thẻ. null = 1/1 (năm dương lịch). */
    val resetDay: Int? = null,
    val resetMonth: Int? = null,
    /** Hạn dùng của lượt cấp một lần (yyyy-MM-dd), null = không hết hạn. */
    val onceExpiry: String? = null,
    /** Giới hạn số lượt được dùng mỗi quý, null = không giới hạn. */
    val quarterLimit: Int? = null,
    /** Bao nhiêu lượt quốc nội đổi được 1 lượt quốc tế, 0 = không đổi. */
    val domesticPerInternational: Int = 0,
    /** Cứ chi đủ số này thì thêm lượt, 0 = không có. */
    val stepSpend: Long = 0,
    val stepVisits: Int = 1,
    val stepPool: LoungePool = LoungePool.ANY,
    val stepPeriod: RewardPeriod = RewardPeriod.QUARTER,
    /** Tối đa số lượt thưởng mỗi kỳ, null = không giới hạn. */
    val stepMax: Int? = null,
    /** Lượt thưởng còn dùng được bao nhiêu tháng sau khi hết kỳ, 0 = hết kỳ là hết. */
    val stepValidityMonths: Int = 0,
)

data class LoungeSummary(
    /** Lượt còn lại theo loại, chưa tính giới hạn quý. */
    val remaining: Map<LoungePool, Int>,
    val quarterUsed: Int,
    val quarterLimit: Int?,
    /** Lượt sắp hết hạn sớm nhất: (số lượt, ngày hết hạn). */
    val nextExpiry: Pair<Int, LocalDate>?,
    /** Chi tiêu trong kỳ tính lượt thưởng, null = thẻ không có lượt thưởng. */
    val stepSpend: Long?,
    /** Chi thêm bao nhiêu để có lượt tiếp theo, null = không áp dụng hoặc đã đủ tối đa. */
    val nextStepNeed: Long?,
    /** Lượt quốc tế dùng được, gồm cả lượt đổi từ quốc nội. */
    val internationalAvailable: Int,
    /** Lượt quốc nội dùng được. */
    val domesticAvailable: Int,
    /** Số lượt đã ghi nhưng không còn lượt nào để trừ (có thể đã phải trả phí). */
    val overdrawn: Int,
) {
    val quarterRemaining: Int? get() = quarterLimit?.let { (it - quarterUsed).coerceAtLeast(0) }
}

object Lounge {

    private class Grant(val pool: LoungePool, var count: Int, val from: LocalDate, val until: LocalDate?)

    /** Cấp lượt có sẵn trong suốt thời gian có thẻ. */
    private fun baseGrants(p: LoungePolicy, opened: LocalDate, today: LocalDate): List<Grant> {
        val periods: List<Pair<LocalDate, LocalDate?>> = when (p.refresh) {
            LoungeRefresh.ONCE -> listOf(opened to p.onceExpiry?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
            LoungeRefresh.YEAR -> {
                val month = p.resetMonth?.takeIf { it in 1..12 } ?: 1
                val day = p.resetDay ?: 1
                // Bắt đầu từ năm trước ngày có thẻ để gồm cả năm lượt đang chạy khi thêm thẻ
                (opened.year - 1..today.year).map { y ->
                    val start = LocalDate.of(y, month, 1).let { it.withDayOfMonth(day.coerceIn(1, it.lengthOfMonth())) }
                    start to start.plusYears(1).minusDays(1)
                }.filter { (start, end) -> !end.isBefore(opened) && !start.isAfter(today) }
            }
            LoungeRefresh.QUARTER -> generateSequence(Rewards.quarterOf(opened).first) { it.plusMonths(3) }
                .takeWhile { !it.isAfter(today) }.map { it to it.plusMonths(3).minusDays(1) }.toList()
        }
        return periods.flatMap { (from, until) ->
            listOf(
                Grant(LoungePool.ANY, p.startAny, from, until),
                Grant(LoungePool.DOMESTIC, p.startDomestic, from, until),
                Grant(LoungePool.INTERNATIONAL, p.startInternational, from, until),
            )
        }.filter { it.count > 0 }
    }

    /** Các kỳ tính lượt thưởng từ lúc có thẻ đến kỳ hiện tại. */
    private fun stepPeriods(p: LoungePolicy, card: CardEntity, opened: LocalDate, today: LocalDate): List<Pair<LocalDate, LocalDate>> {
        val first = when (p.stepPeriod) {
            RewardPeriod.QUARTER -> Rewards.quarterOf(opened).first
            RewardPeriod.MONTH -> opened.withDayOfMonth(1)
            RewardPeriod.CYCLE -> Billing.statementOnOrBefore(card.statementDay, opened).plusDays(1)
        }
        val months = if (p.stepPeriod == RewardPeriod.QUARTER) 3L else 1L
        return generateSequence(first) { it.plusMonths(months) }
            .takeWhile { !it.isAfter(today) }
            .map { start ->
                val end = when (p.stepPeriod) {
                    RewardPeriod.CYCLE -> Billing.statementOnOrAfter(card.statementDay, start)
                    else -> start.plusMonths(months).minusDays(1)
                }
                start to end
            }.toList()
    }

    fun summary(
        card: CardEntity,
        policy: RewardPolicy,
        lounge: LoungePolicy,
        cardTxs: List<TransactionEntity>,
        visits: List<LoungeVisitEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        today: LocalDate,
        zone: ZoneId,
    ): LoungeSummary {
        val opened = Instant.ofEpochMilli(card.createdAt).atZone(zone).toLocalDate()
        val netted = Refunds.netted(cardTxs)
        fun spend(from: LocalDate, to: LocalDate): Long = netted
            .filter { it.type != TxType.PAYMENT && categoryOf(it)?.name !in policy.excluded }
            .filter {
                val d = Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate()
                !d.isBefore(from) && !d.isAfter(to)
            }.sumOf { Billing.signedAmount(it) }.coerceAtLeast(0)

        val grants = baseGrants(lounge, opened, today).toMutableList()
        var currentSpend: Long? = null
        var nextNeed: Long? = null
        if (lounge.stepSpend > 0) {
            for ((from, to) in stepPeriods(lounge, card, opened, today)) {
                val spent = spend(from, to)
                val earned = (spent / lounge.stepSpend * lounge.stepVisits).toInt()
                val capped = lounge.stepMax?.let { minOf(earned, it) } ?: earned
                if (capped > 0) grants += Grant(lounge.stepPool, capped, from, to.plusMonths(lounge.stepValidityMonths.toLong()))
                if (!today.isBefore(from) && !today.isAfter(to)) {
                    currentSpend = spent
                    nextNeed = if (lounge.stepMax != null && earned >= lounge.stepMax) null else lounge.stepSpend - spent % lounge.stepSpend
                }
            }
        }

        // Trừ lượt theo thứ tự thời gian, ưu tiên lượt sắp hết hạn
        grants.sortWith(compareBy(nullsLast()) { it.until })
        var overdrawn = 0
        fun take(pool: LoungePool, date: LocalDate): Boolean {
            val g = grants.firstOrNull { it.pool == pool && it.count > 0 && !date.isBefore(it.from) && (it.until == null || !date.isAfter(it.until)) }
            g?.let { it.count-- }
            return g != null
        }
        fun availableAt(pool: LoungePool, date: LocalDate) = grants
            .filter { it.pool == pool && !date.isBefore(it.from) && (it.until == null || !date.isAfter(it.until)) }
            .sumOf { it.count }
        visits.sortedBy { it.date }.forEach { v ->
            val date = LocalDate.parse(v.date)
            val ok = if (v.international) {
                take(LoungePool.INTERNATIONAL, date) || take(LoungePool.ANY, date) || (
                    lounge.domesticPerInternational > 0 && availableAt(LoungePool.DOMESTIC, date) >= lounge.domesticPerInternational &&
                        (1..lounge.domesticPerInternational).all { take(LoungePool.DOMESTIC, date) }
                    )
            } else {
                take(LoungePool.DOMESTIC, date) || take(LoungePool.ANY, date)
            }
            if (!ok) overdrawn++
        }

        val active = grants.filter { it.count > 0 && !today.isBefore(it.from) && (it.until == null || !today.isAfter(it.until)) }
        val remaining = LoungePool.entries.associateWith { pool -> active.filter { it.pool == pool }.sumOf { it.count } }
        val (qStart, qEnd) = Rewards.quarterOf(today)
        val quarterUsed = visits.count { val d = LocalDate.parse(it.date); !d.isBefore(qStart) && !d.isAfter(qEnd) }
        val nextExpiry = active.filter { it.until != null }.groupBy { it.until!! }.minByOrNull { it.key }
            ?.let { (date, list) -> list.sumOf { it.count } to date }
        val any = remaining.getValue(LoungePool.ANY)
        val dom = remaining.getValue(LoungePool.DOMESTIC)
        val intl = remaining.getValue(LoungePool.INTERNATIONAL)
        val converted = if (lounge.domesticPerInternational > 0) dom / lounge.domesticPerInternational else 0
        return LoungeSummary(
            remaining, quarterUsed, lounge.quarterLimit, nextExpiry, currentSpend, nextNeed,
            internationalAvailable = intl + any + converted,
            domesticAvailable = dom + any,
            overdrawn = overdrawn,
        )
    }
}
