package vn.vithe.domain

import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class ReportUnit(val label: String) { WEEK("Tuần"), MONTH("Tháng"), QUARTER("Quý"), YEAR("Năm") }

enum class CompareWith(val label: String) { PREVIOUS("Kỳ trước"), YEAR_AGO("Cùng kỳ năm trước") }

/** Bộ lọc dùng chung cho các mục báo cáo. Báo cáo theo lịch dương để so sánh được giữa các thẻ. */
data class ReportFilter(
    val unit: ReportUnit = ReportUnit.MONTH,
    /** Một ngày bất kỳ trong kỳ đang xem. */
    val anchor: LocalDate = LocalDate.now(),
    val compare: CompareWith = CompareWith.PREVIOUS,
    /** Bỏ các khoản lớn bất thường để thấy xu hướng thật. */
    val excludeUnusual: Boolean = false,
)

data class ReportRange(val start: LocalDate, val end: LocalDate, val label: String, val shortLabel: String) {
    operator fun contains(date: LocalDate) = !date.isBefore(start) && !date.isAfter(end)
}

data class Comparison(val current: Long, val previous: Long, val previousLabel: String, val partial: Boolean) {
    val delta: Long get() = current - previous
    /** null khi kỳ so sánh không có dữ liệu. */
    val percent: Int? get() = if (previous > 0) (delta * 100 / previous).toInt() else null
}

data class CategoryChange(val category: Category, val current: Long, val previous: Long) {
    val delta: Long get() = current - previous
}

data class CardReport(
    val card: CardEntity,
    val spend: Long,
    val previous: Long,
    val count: Int,
    val average: Long,
    /** % trong tổng chi tiêu kỳ. */
    val share: Int,
)

object Reports {
    /** Khoản bất thường: từ 5tr trở lên và gấp 5 lần khoản chi điển hình. */
    private const val UNUSUAL_MIN = 5_000_000L
    private const val UNUSUAL_FACTOR = 5
    /** Không phát sinh chi tiêu trong số ngày này thì coi là thẻ ít dùng. */
    const val IDLE_DAYS = 60L

    fun range(unit: ReportUnit, anchor: LocalDate): ReportRange = when (unit) {
        // Tuần từ thứ Hai đến Chủ nhật
        ReportUnit.WEEK -> {
            val s = anchor.minusDays((anchor.dayOfWeek.value - 1).toLong())
            val e = s.plusDays(6)
            val dm = java.time.format.DateTimeFormatter.ofPattern("dd/MM")
            ReportRange(s, e, "Tuần ${s.format(dm)} – ${e.format(dm)}/${e.year}", s.format(dm))
        }
        ReportUnit.MONTH -> {
            val s = anchor.withDayOfMonth(1)
            ReportRange(s, s.plusMonths(1).minusDays(1), "Tháng ${s.monthValue}/${s.year}", "T${s.monthValue}")
        }
        ReportUnit.QUARTER -> {
            val (s, e) = Rewards.quarterOf(anchor)
            val q = (s.monthValue - 1) / 3 + 1
            ReportRange(s, e, "Quý $q/${s.year}", "Q$q/${s.year % 100}")
        }
        ReportUnit.YEAR -> {
            val s = LocalDate.of(anchor.year, 1, 1)
            ReportRange(s, s.plusYears(1).minusDays(1), "Năm ${s.year}", "${s.year}")
        }
    }

    fun shift(unit: ReportUnit, anchor: LocalDate, by: Long): LocalDate = when (unit) {
        ReportUnit.WEEK -> anchor.plusWeeks(by)
        ReportUnit.MONTH -> anchor.plusMonths(by)
        ReportUnit.QUARTER -> anchor.plusMonths(by * 3)
        ReportUnit.YEAR -> anchor.plusYears(by)
    }

    /** `count` kỳ liên tiếp, kết thúc ở kỳ chứa `anchor`, cũ nhất trước. */
    fun series(unit: ReportUnit, anchor: LocalDate, count: Int): List<ReportRange> =
        (count - 1 downTo 0).map { range(unit, shift(unit, anchor, -it.toLong())) }

    fun trendCount(unit: ReportUnit) = when (unit) {
        ReportUnit.WEEK -> 12
        ReportUnit.MONTH -> 12
        ReportUnit.QUARTER -> 8
        ReportUnit.YEAR -> 5
    }

    /** Giao dịch tính vào báo cáo: đã gán thẻ, là chi tiêu hoặc hoàn tiền. */
    fun spendTxs(txs: List<TransactionEntity>, excludeUnusual: Boolean): List<TransactionEntity> {
        val list = Refunds.netted(txs).filter { it.cardId != null && !it.needsReview && it.type != TxType.PAYMENT }
        if (!excludeUnusual) return list
        val unusual = unusualThreshold(list)
        return list.filter { it.amount < unusual }
    }

    fun unusualThreshold(txs: List<TransactionEntity>): Long {
        val amounts = txs.filter { it.type == TxType.EXPENSE }.map { it.amount }.sorted()
        val median = amounts.getOrNull(amounts.size / 2) ?: 0
        return maxOf(UNUSUAL_MIN, median * UNUSUAL_FACTOR)
    }

    private fun date(tx: TransactionEntity, zone: ZoneId) = Instant.ofEpochMilli(tx.time).atZone(zone).toLocalDate()

    fun inRange(txs: List<TransactionEntity>, range: ReportRange, zone: ZoneId) = txs.inRange(range, zone)

    private fun List<TransactionEntity>.inRange(range: ReportRange, zone: ZoneId, until: LocalDate = range.end) =
        filter { val d = date(it, zone); d in range && !d.isAfter(until) }

    fun total(txs: List<TransactionEntity>, range: ReportRange, zone: ZoneId): Long =
        txs.inRange(range, zone).sumOf { Billing.signedAmount(it) }.coerceAtLeast(0)

    private fun compareRange(filter: ReportFilter): ReportRange = when (filter.compare) {
        CompareWith.PREVIOUS -> range(filter.unit, shift(filter.unit, filter.anchor, -1))
        // Tuần: cùng tuần thứ mấy của năm trước (52 tuần trước), không theo ngày dương lịch
        CompareWith.YEAR_AGO -> range(filter.unit, if (filter.unit == ReportUnit.WEEK) filter.anchor.minusWeeks(52) else filter.anchor.minusYears(1))
    }

    /** Ngày cuối được so ở kỳ so sánh: kỳ đang chạy dở thì chỉ so đúng số ngày đã qua, cho công bằng. */
    private fun compareUntil(current: ReportRange, other: ReportRange, today: LocalDate): LocalDate {
        if (today !in current) return other.end
        return minOf(other.end, other.start.plusDays(ChronoUnit.DAYS.between(current.start, today)))
    }

    fun compare(txs: List<TransactionEntity>, filter: ReportFilter, today: LocalDate, zone: ZoneId): Comparison {
        val cur = range(filter.unit, filter.anchor)
        val other = compareRange(filter)
        val until = compareUntil(cur, other, today)
        return Comparison(
            total(txs, cur, zone),
            txs.inRange(other, zone, until).sumOf { Billing.signedAmount(it) }.coerceAtLeast(0),
            other.label,
            partial = today in cur,
        )
    }

    private fun byCategoryIn(list: List<TransactionEntity>, categoryOf: (TransactionEntity) -> Category?): Map<Category, Long> =
        list.groupBy { categoryOf(it) ?: Category.OTHER }
            .mapValues { (_, v) -> v.sumOf { Billing.signedAmount(it) } }
            .filterValues { it > 0 }

    fun categoryChanges(
        txs: List<TransactionEntity>,
        filter: ReportFilter,
        categoryOf: (TransactionEntity) -> Category?,
        today: LocalDate,
        zone: ZoneId,
    ): List<CategoryChange> {
        val cur = range(filter.unit, filter.anchor)
        val other = compareRange(filter)
        val now = byCategoryIn(txs.inRange(cur, zone), categoryOf)
        val before = byCategoryIn(txs.inRange(other, zone, compareUntil(cur, other, today)), categoryOf)
        return (now.keys + before.keys).map { CategoryChange(it, now[it] ?: 0, before[it] ?: 0) }
            .sortedByDescending { it.current }
    }

    /** Danh mục lớn nhất trong các kỳ đang xem, phần còn lại gộp vào Khác để biểu đồ không quá 6 mục. */
    fun topCategories(
        txs: List<TransactionEntity>,
        ranges: List<ReportRange>,
        categoryOf: (TransactionEntity) -> Category?,
        zone: ZoneId,
        limit: Int = 5,
    ): List<Category> = byCategoryIn(txs.filter { t -> ranges.any { date(t, zone) in it } }, categoryOf)
        .filterKeys { it != Category.OTHER }
        .entries.sortedByDescending { it.value }.take(limit).map { it.key }

    /** Chi tiêu theo danh mục trong từng kỳ; danh mục ngoài `top` gộp vào OTHER. */
    fun categorySeries(
        txs: List<TransactionEntity>,
        ranges: List<ReportRange>,
        top: List<Category>,
        categoryOf: (TransactionEntity) -> Category?,
        zone: ZoneId,
    ): List<Map<Category, Long>> = ranges.map { r ->
        byCategoryIn(txs.inRange(r, zone)) { t -> (categoryOf(t) ?: Category.OTHER).takeIf { it in top } ?: Category.OTHER }
    }

    fun cardSeries(txs: List<TransactionEntity>, ranges: List<ReportRange>, zone: ZoneId): List<Map<Long, Long>> = ranges.map { r ->
        txs.inRange(r, zone).groupBy { it.cardId!! }
            .mapValues { (_, v) -> v.sumOf { Billing.signedAmount(it) } }
            .filterValues { it > 0 }
    }

    fun cardReports(
        cards: List<CardEntity>,
        txs: List<TransactionEntity>,
        filter: ReportFilter,
        today: LocalDate,
        zone: ZoneId,
    ): List<CardReport> {
        val cur = range(filter.unit, filter.anchor)
        val other = compareRange(filter)
        val until = compareUntil(cur, other, today)
        val total = total(txs, cur, zone)
        return cards.map { card ->
            val mine = txs.filter { it.cardId == card.id }
            val now = mine.inRange(cur, zone)
            val spend = now.sumOf { Billing.signedAmount(it) }.coerceAtLeast(0)
            val count = now.count { it.type == TxType.EXPENSE }
            CardReport(
                card, spend,
                previous = mine.inRange(other, zone, until).sumOf { Billing.signedAmount(it) }.coerceAtLeast(0),
                count = count,
                average = if (count > 0) spend / count else 0,
                share = if (total > 0) (spend * 100 / total).toInt() else 0,
            )
        }.sortedByDescending { it.spend }
    }

    /** Tổng dư nợ cuối mỗi kỳ, tính lại từ giao dịch. Kỳ đang chạy tính đến hôm nay; kỳ trước khi có thẻ không tính. */
    fun debtSeries(
        cards: List<CardEntity>,
        allTxs: List<TransactionEntity>,
        ranges: List<ReportRange>,
        today: LocalDate,
        zone: ZoneId,
    ): List<Long> = ranges.map { r ->
        val end = minOf(r.end, today)
        cards.sumOf { card ->
            val opened = Instant.ofEpochMilli(card.createdAt).atZone(zone).toLocalDate()
            if (opened.isAfter(end)) return@sumOf 0L
            card.initialDebt + allTxs.filter { it.cardId == card.id && !date(it, zone).isAfter(end) }.sumOf { Billing.signedAmount(it) }
        }.coerceAtLeast(0)
    }

    /** Thẻ không có chi tiêu trong IDLE_DAYS ngày; kèm số ngày kể từ lần chi gần nhất (null = chưa chi lần nào). */
    fun idleCards(cards: List<CardEntity>, txs: List<TransactionEntity>, today: LocalDate, zone: ZoneId): List<Pair<CardEntity, Long?>> =
        cards.mapNotNull { card ->
            val last = txs.filter { it.cardId == card.id && it.type == TxType.EXPENSE }.maxOfOrNull { date(it, zone) }
            val days = last?.let { ChronoUnit.DAYS.between(it, today) }
            val opened = ChronoUnit.DAYS.between(Instant.ofEpochMilli(card.createdAt).atZone(zone).toLocalDate(), today)
            if ((days ?: opened) >= IDLE_DAYS) card to days else null
        }

    /** Câu kết luận đầu mục Chi tiêu. */
    fun spendingSummary(c: Comparison, changes: List<CategoryChange>, money: (Long) -> String): String {
        if (c.current == 0L && c.previous == 0L) return "Kỳ này chưa có chi tiêu nào."
        val top = changes.maxByOrNull { it.current }
        val largest = top?.takeIf { it.current > 0 }?.let { "Chi nhiều nhất: ${it.category.label} (${money(it.current)})." }.orEmpty()
        val pct = c.percent ?: return "Chưa có dữ liệu ${c.previousLabel.lowercase()} để so sánh. $largest".trim()
        val driver = changes.maxByOrNull { if (c.delta >= 0) it.delta else -it.delta }?.takeIf { it.delta != 0L }
        val direction = when {
            pct > 0 -> "cao hơn"
            pct < 0 -> "thấp hơn"
            else -> return "Chi tiêu bằng ${c.previousLabel.lowercase()}. $largest".trim()
        }
        val why = driver?.let { ", chủ yếu do ${it.category.label}" }.orEmpty()
        return "Chi $direction ${c.previousLabel.lowercase()} ${kotlin.math.abs(pct)}%$why."
    }

    /** Câu kết luận đầu mục Thẻ. */
    fun cardSummary(reports: List<CardReport>): String {
        val top = reports.firstOrNull()?.takeIf { it.spend > 0 } ?: return "Kỳ này chưa có thẻ nào phát sinh chi tiêu."
        val used = reports.count { it.spend > 0 }
        return "${top.card.name} chiếm ${top.share}% chi tiêu kỳ này, dùng $used/${reports.size} thẻ."
    }
}
