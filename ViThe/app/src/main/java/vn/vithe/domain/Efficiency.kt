package vn.vithe.domain

import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Một giao dịch nếu quẹt thẻ khác thì được nhiều ưu đãi hơn. Giá trị đã quy ra đồng. */
data class MissedItem(
    val tx: TransactionEntity,
    val actualCard: CardEntity,
    val bestCard: CardEntity,
    val actual: Long,
    val best: Long,
    /** Thẻ tốt nhất còn được mở thêm ưu đãi cả kỳ nhờ khoản này (đạt mốc, đủ chi tối thiểu); không tính vào tiền bỏ lỡ. */
    val unlock: Long = 0,
) {
    val missed: Long get() = best - actual
}

/** Tình trạng tiền hoàn của một giao dịch. */
enum class RewardStatus { EARNED, PENDING_MIN, MISSED_MIN, CAPPED, NONE }

data class TxReward(val amount: Long, val status: RewardStatus)

data class MissedReport(val total: Long, val items: List<MissedItem>)

enum class MissedOrder(val label: String) { RECENT("Gần nhất"), AMOUNT("Bỏ lỡ nhiều nhất") }

fun List<MissedItem>.sortedBy(order: MissedOrder): List<MissedItem> = when (order) {
    MissedOrder.RECENT -> sortedByDescending { it.tx.time }
    MissedOrder.AMOUNT -> sortedByDescending { it.missed }
}

data class CardValue(
    val card: CardEntity,
    val hasPolicy: Boolean,
    val spend: Long,
    /** Ưu đãi quy ra đồng; dặm chưa có giá trị thì 0. */
    val earned: Long,
    /** Số dặm / điểm, 0 với thẻ hoàn tiền. */
    val points: Long,
    /** Phí thường niên chia theo kỳ đang xem; 0 nếu đã đủ điều kiện miễn phí. */
    val fee: Long,
) {
    val net: Long get() = earned - fee
    /** Ưu đãi trên chi tiêu (%), null nếu không có chi tiêu. */
    val effectiveRate: Double? get() = if (spend > 0) earned * 100.0 / spend else null
}

data class PaymentDiscipline(val statements: Int, val paidOnTime: Int, val averageFreeDays: Long?)

object Efficiency {
    /** Kỳ ưu đãi dài nhất là quý, nên lùi thêm từng này tháng trước đầu năm là đủ. */
    private const val LOOKBACK_MONTHS = 3L

    private fun date(tx: TransactionEntity, zone: ZoneId) = Instant.ofEpochMilli(tx.time).atZone(zone).toLocalDate()

    /**
     * Ưu đãi nếu `tx` được quẹt bằng `card` (đồng, đã trừ phí đổi tiền).
     * `own` là phần của chính khoản này theo tỷ lệ áp dụng, có tính trần còn lại; `unlock` là phần thêm khi khoản này
     * giúp vượt ngưỡng (chi tối thiểu, bậc, mốc), vốn là ưu đãi của cả kỳ chứ không riêng khoản đó.
     */
    private data class Gain(val own: Long, val unlock: Long, val status: RewardStatus = RewardStatus.EARNED)

    private fun gain(
        card: CardEntity,
        ledger: List<TransactionEntity>,
        tx: TransactionEntity,
        categoryOf: (TransactionEntity) -> Category?,
        zone: ZoneId,
        today: LocalDate = LocalDate.now(zone),
    ): Gain {
        val policy = RewardPolicy.decode(card.rewardPolicy) ?: return Gain(0, 0, RewardStatus.NONE)
        // Giao dịch đã chuyển trả góp không được hoàn nếu thẻ không hoàn cho trả góp
        if (tx.installment != null && !policy.installmentEarns) return Gain(0, 0, RewardStatus.NONE)
        val day = date(tx, zone)
        val status = Billing.status(card, ledger, day, zone)
        val extra = ExtraSpend(categoryOf(tx), tx.amount, tx.merchant, tx.overseas, Rewards.isOnline(tx, categoryOf))
        fun run(p: RewardPolicy, e: ExtraSpend?) = Rewards.estimate(p, status, ledger, categoryOf, day, zone, e)

        val before = run(policy, null)
        val after = run(policy, extra)
        val whole = policy.toVnd(after.earned - before.earned)
        val fee = after.overseasFee - before.overseasFee
        // Chưa đủ chi tối thiểu: kỳ đã đóng thì thật sự không được hoàn; kỳ còn mở thì tính phần sẽ nhận khi đủ
        val pending = after.minSpendRemaining > 0
        if (pending && after.periodEnd.isBefore(today)) return Gain(-fee, 0, RewardStatus.MISSED_MIN)
        // Bỏ các ngưỡng để chỉ còn ưu đãi theo tỷ lệ; phần trần đã dành cho thưởng mốc thì trừ ra
        val flat = policy.copy(
            minSpend = 0, milestones = emptyList(), tiers = emptyList(), baseRate = policy.defaultRate(after.eligibleSpend),
            // Mốc nhân đôi có trần riêng, không chiếm trần của phần cơ bản
            cap = if (policy.milestones.any { it.matchBase }) policy.cap else policy.cap?.let { (it - before.milestoneBonus).coerceAtLeast(0) },
        )
        val own = policy.toVnd(run(flat, extra).earned - run(flat, null).earned)
        if (pending) return Gain(own - fee, 0, RewardStatus.PENDING_MIN)
        // Không còn gì vì trần (nhóm hoặc cả kỳ) chứ không phải vì danh mục không được hoàn
        if (own <= 0) {
            val noCap = flat.copy(cap = null, yearCap = null, categories = flat.categories.map { it.copy(cap = null) })
            val possible = policy.toVnd(run(noCap, extra).earned - run(noCap, null).earned)
            return Gain(own - fee, (whole - own).coerceAtLeast(0), if (possible > 0) RewardStatus.CAPPED else RewardStatus.NONE)
        }
        return Gain(own - fee, (whole - own).coerceAtLeast(0))
    }

    /**
     * Ưu đãi ước tính của từng giao dịch trên chính thẻ đã quẹt (đồng). Mỗi khoản xét theo các khoản trước nó trong kỳ,
     * nên khoản trước dùng trần trước. Chỉ phần của chính khoản đó; phần mở khoá mốc không gán cho riêng giao dịch nào.
     * Dặm chưa có giá trị thì bằng 0.
     */
    /**
     * Như [rewardsByTx] nhưng kèm tình trạng: đã nhận, chờ đủ chi tối thiểu (kỳ còn mở, [TxReward.amount] là phần
     * sẽ nhận khi đủ), đã chạm trần, hoặc không được hoàn.
     */
    fun rewardDetails(
        cards: List<CardEntity>,
        txs: List<TransactionEntity>,
        targets: List<TransactionEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        zone: ZoneId,
        today: LocalDate = LocalDate.now(zone),
    ): Map<Long, TxReward> {
        val byCard = cards.associateBy { it.id }
        val net = Refunds.netted(txs)
        val netById = net.associateBy { it.id }
        val ledgers = net.groupBy { it.cardId }
        // Kỳ (theo thẻ và ngày bắt đầu kỳ) đã đủ chi tối thiểu chưa, tính cả các khoản quẹt sau
        val minReached = HashMap<Pair<Long, LocalDate>, Boolean>()
        fun periodMet(card: CardEntity, day: LocalDate): Boolean {
            val policy = RewardPolicy.decode(card.rewardPolicy) ?: return false
            val all = ledgers[card.id].orEmpty()
            val e = Rewards.estimate(policy, Billing.status(card, all, day, zone), all, categoryOf, day, zone)
            return minReached.getOrPut(card.id to e.periodStart) { e.minSpendRemaining <= 0 }
        }
        return targets.filter { it.type == TxType.EXPENSE }.mapNotNull { target ->
            val tx = netById[target.id] ?: return@mapNotNull target.id to TxReward(0, RewardStatus.NONE)
            val card = byCard[tx.cardId] ?: return@mapNotNull null
            val ledger = ledgers[card.id].orEmpty().filter { it.time < tx.time || (it.time == tx.time && it.id < tx.id) }
            val g = gain(card, ledger, tx, categoryOf, zone, today)
            val status = if (g.status == RewardStatus.PENDING_MIN && periodMet(card, date(tx, zone))) RewardStatus.EARNED else g.status
            tx.id to TxReward(g.own.coerceAtLeast(0), if (g.own > 0 || status != RewardStatus.EARNED) status else RewardStatus.NONE)
        }.toMap()
    }

    fun rewardsByTx(
        cards: List<CardEntity>,
        txs: List<TransactionEntity>,
        targets: List<TransactionEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        zone: ZoneId,
    ): Map<Long, Long> {
        val byCard = cards.associateBy { it.id }
        val net = Refunds.netted(txs)
        val netById = net.associateBy { it.id }
        val ledgers = net.groupBy { it.cardId }
        return targets.filter { it.type == TxType.EXPENSE }.mapNotNull { target ->
            // Đơn đã hoàn hết thì không còn ưu đãi; hoàn một phần thì tính trên số còn lại
            val tx = netById[target.id] ?: return@mapNotNull target.id to 0L
            val card = byCard[tx.cardId] ?: return@mapNotNull null
            val ledger = ledgers[card.id].orEmpty().filter { it.time < tx.time || (it.time == tx.time && it.id < tx.id) }
            // Phần còn chờ đủ chi tối thiểu chưa phải tiền đã nhận
            tx.id to gain(card, ledger, tx, categoryOf, zone).let { if (it.status == RewardStatus.PENDING_MIN) 0 else it.own }.coerceAtLeast(0)
        }.toMap()
    }

    /**
     * Ưu đãi theo danh mục trong khoảng ngày: cộng "hoàn ≈" của từng giao dịch (phần % của chính khoản đó, trên thẻ đã quẹt).
     * Không gồm thưởng mốc / phần mở khoá vì đó là ưu đãi của cả kỳ, không thuộc danh mục nào.
     */
    fun rewardsByCategory(
        cards: List<CardEntity>,
        txs: List<TransactionEntity>,
        range: ReportRange,
        categoryOf: (TransactionEntity) -> Category?,
        zone: ZoneId,
    ): Map<Category, Long> {
        val targets = txs.filter { it.type == TxType.EXPENSE && it.cardId != null && date(it, zone) in range }
        val rewards = rewardsByTx(cards, txs, targets, categoryOf, zone)
        return targets.groupBy { categoryOf(it) ?: Category.OTHER }
            .mapValues { (_, list) -> list.sumOf { rewards[it.id] ?: 0 } }
    }

    /**
     * Tiền bỏ lỡ: duyệt giao dịch theo thời gian, so ưu đãi trên thẻ đã quẹt với thẻ khác tốt nhất.
     * - Thẻ đã quẹt luôn tính theo sổ thật: khoản chuyển giả định không được làm hết trần của thẻ đang có giao dịch thật.
     * - Thẻ nhận chuyển tính theo sổ giả định, để nhiều khoản không cùng dùng một phần trần.
     * - Không khuyên chuyển nếu thẻ đang dùng nhờ khoản này mà đạt mốc / đủ tối thiểu có lợi hơn.
     * - Mô phỏng từ đầu năm (lùi thêm để gồm kỳ vắt qua năm), chỉ báo các khoản trong `range`: tháng sau biết phần trần
     *   tháng trước đã dùng, nên cộng các tháng không tính trùng một trần.
     */
    fun missed(
        cards: List<CardEntity>,
        txs: List<TransactionEntity>,
        range: ReportRange,
        categoryOf: (TransactionEntity) -> Category?,
        zone: ZoneId,
    ): MissedReport {
        @Suppress("NAME_SHADOWING") val txs = Refunds.netted(txs)
        val real = cards.associate { c -> c.id to txs.filter { it.cardId == c.id } }
        val simulated = real.mapValues { (_, v) -> v.toMutableList() }
        fun same(a: TransactionEntity, b: TransactionEntity) = a === b || (a.id != 0L && a.id == b.id)
        val items = mutableListOf<MissedItem>()
        val from = range.start.withDayOfYear(1).minusMonths(LOOKBACK_MONTHS)
        txs.filter { it.type == TxType.EXPENSE && !date(it, zone).isBefore(from) && !date(it, zone).isAfter(range.end) }
            .sortedBy { it.time }.forEach { tx ->
            val source = cards.firstOrNull { it.id == tx.cardId } ?: return@forEach
            // Chỉ xét các khoản quẹt trước khoản này: khoản trước dùng trần trước, như ngân hàng tính thật
            fun earlier(list: List<TransactionEntity>) = list.filter { !same(it, tx) && (it.time < tx.time || (it.time == tx.time && it.id < tx.id)) }
            // Kỳ còn mở mà chưa đủ chi tối thiểu: tính như sẽ đủ, không coi là bỏ lỡ
            val actual = gain(source, earlier(real.getValue(source.id)), tx, categoryOf, zone)
            val best = cards.filter { it.id != source.id && it.creditLimit >= tx.amount }
                .map { it to gain(it, earlier(simulated.getValue(it.id)), tx, categoryOf, zone) }
                .maxByOrNull { it.second.own } ?: return@forEach
            val (card, gained) = best
            if (gained.own > actual.own && gained.own + gained.unlock > actual.own + actual.unlock) {
                if (date(tx, zone) in range) items += MissedItem(tx, source, card, actual.own, gained.own, gained.unlock)
                simulated.getValue(source.id).removeAll { same(it, tx) }
                simulated.getValue(card.id) += tx.copy(cardId = card.id)
            }
        }
        return MissedReport(items.sumOf { it.missed }, items.sortedByDescending { it.missed })
    }

    /**
     * Ưu đãi thuộc khoảng ngày. Ngân hàng tính theo kỳ của từng thẻ, kỳ thường vắt qua hai tháng, nên mỗi kỳ được chia
     * cho các tháng theo chi tiêu thực tế: một kỳ không bị tính hai lần, và tổng các tháng đúng bằng ưu đãi cả kỳ.
     */
    private fun earnedIn(
        card: CardEntity,
        policy: RewardPolicy,
        cardTxs: List<TransactionEntity>,
        range: ReportRange,
        categoryOf: (TransactionEntity) -> Category?,
        today: LocalDate,
        zone: ZoneId,
    ): Long {
        val last = minOf(range.end, today)
        val netted = Refunds.netted(cardTxs)
        fun spend(from: LocalDate, to: LocalDate) = netted
            .filter { it.type != TxType.PAYMENT && categoryOf(it)?.name !in policy.excluded }
            .filter { val d = date(it, zone); !d.isBefore(from) && !d.isAfter(to) }
            .sumOf { Billing.signedAmount(it) }.coerceAtLeast(0)
        fun walk(p: RewardPolicy, take: (RewardEstimate) -> Long): Long {
            var day = range.start
            var sum = 0L
            while (!day.isAfter(last)) {
                val e = Rewards.estimate(p, Billing.status(card, cardTxs, day, zone), cardTxs, categoryOf, day, zone)
                val whole = spend(e.periodStart, e.periodEnd)
                val part = spend(maxOf(e.periodStart, range.start), minOf(e.periodEnd, range.end))
                if (whole > 0) sum += take(e) * part / whole
                day = e.periodEnd.plusDays(1)
            }
            return sum
        }
        val percent = walk(policy) { it.earned - it.milestoneBonus }
        val bonus = if (policy.milestones.isEmpty()) 0 else walk(policy.copy(period = policy.milestonePeriod, yearCap = null)) { it.milestoneBonus }
        return percent + bonus
    }

    fun cardValues(
        cards: List<CardEntity>,
        txs: List<TransactionEntity>,
        filter: ReportFilter,
        categoryOf: (TransactionEntity) -> Category?,
        today: LocalDate,
        zone: ZoneId,
    ): List<CardValue> {
        val range = Reports.range(filter.unit, filter.anchor)
        val share = when (filter.unit) {
            ReportUnit.WEEK -> 52
            ReportUnit.MONTH -> 12
            ReportUnit.QUARTER -> 4
            ReportUnit.YEAR -> 1
        }
        return cards.map { card ->
            val mine = txs.filter { it.cardId == card.id }
            val policy = RewardPolicy.decode(card.rewardPolicy)
            val spend = Reports.total(mine, range, zone)
            val raw = policy?.let { earnedIn(card, it, mine, range, categoryOf, today, zone) } ?: 0
            val waived = Insights.isFeeFree(card, Insights.feeDateCovering(card, range.start)) ||
                (policy?.let { Rewards.feeWaiver(card, it, mine, today, zone)?.done } ?: false)
            CardValue(
                card, policy != null, spend,
                earned = policy?.toVnd(raw) ?: 0,
                points = if (policy?.kind == RewardKind.POINTS) raw else 0,
                fee = if (waived) 0 else card.annualFee / share,
            )
        }.sortedByDescending { it.net }
    }

    /** Kỷ luật thanh toán: sao kê đã đến hạn trong kỳ có được trả đủ không, và số ngày miễn lãi trung bình đã tận dụng. */
    fun discipline(
        cards: List<CardEntity>,
        allTxs: List<TransactionEntity>,
        range: ReportRange,
        today: LocalDate,
        zone: ZoneId,
    ): PaymentDiscipline {
        var statements = 0
        var onTime = 0
        val freeDays = mutableListOf<Long>()
        cards.forEach { card ->
            val mine = allTxs.filter { it.cardId == card.id }
            val opened = Instant.ofEpochMilli(card.createdAt).atZone(zone).toLocalDate()
            var statement = Billing.statementOnOrAfter(card.statementDay, maxOf(range.start, opened))
            while (!statement.isAfter(range.end)) {
                val due = statement.plusDays(card.dueDays.toLong())
                if (!due.isAfter(today)) {
                    val debt = card.initialDebt + mine.filter { !date(it, zone).isAfter(statement) }.sumOf { Billing.signedAmount(it) }
                    if (debt > 0) {
                        statements++
                        val paid = mine.filter { it.type != TxType.EXPENSE && date(it, zone).isAfter(statement) && !date(it, zone).isAfter(due) }.sumOf { it.amount }
                        if (paid >= debt) onTime++
                    }
                }
                statement = Billing.statementOnOrAfter(card.statementDay, statement.plusDays(1))
            }
            mine.filter { it.type == TxType.EXPENSE && date(it, zone) in range }.forEach { tx ->
                val d = date(tx, zone)
                freeDays += ChronoUnit.DAYS.between(d, Billing.statementOnOrAfter(card.statementDay, d).plusDays(card.dueDays.toLong()))
            }
        }
        return PaymentDiscipline(statements, onTime, freeDays.takeIf { it.isNotEmpty() }?.average()?.toLong())
    }

    fun summary(missed: Long, values: List<CardValue>, money: (Long) -> String): String {
        val earned = values.sumOf { it.earned }
        return when {
            values.none { it.hasPolicy } -> "Chưa có thẻ nào thiết lập ưu đãi, vào Thẻ › Ưu đãi để bắt đầu."
            missed > 0 -> "Quẹt đúng thẻ có thể nhận thêm ${money(missed)} trong kỳ này."
            earned > 0 -> "Bạn đã chọn thẻ tốt nhất cho mọi giao dịch trong kỳ này."
            else -> "Kỳ này chưa có ưu đãi nào."
        }
    }
}
