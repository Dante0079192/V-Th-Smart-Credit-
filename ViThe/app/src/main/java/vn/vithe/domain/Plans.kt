package vn.vithe.domain

import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Nhắc sau khi quẹt và kế hoạch chi tháng. Dùng lại bộ tính ưu đãi ([Rewards]) nên tôn trọng trần,
 * mốc, chi tối thiểu và điều kiện miễn phí thường niên của từng thẻ.
 */
object Plans {
    /** Chênh lệch nhỏ hơn mức này thì không nhắc, tránh làm phiền. */
    private const val NUDGE_MIN = 2_000L
    private const val NUDGE_MIN_PERMILLE = 3L

    data class Nudge(val better: CardEntity, val extra: Long, val waivesFee: Boolean)

    /**
     * Sau khi quẹt [tx]: nếu một thẻ khác cho nhiều hơn rõ rệt thì gợi ý cho lần sau.
     * Không nhắc khi thẻ vừa quẹt đang gom chi tiêu cho miễn phí thường niên (người dùng chủ ý quẹt thẻ đó).
     */
    fun afterSwipe(
        tx: TransactionEntity,
        cards: List<CardEntity>,
        txs: List<TransactionEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        zone: ZoneId,
    ): Nudge? {
        if (tx.type != TxType.EXPENSE || tx.cardId == null || tx.amount <= 0) return null
        val day = Instant.ofEpochMilli(tx.time).atZone(zone).toLocalDate()
        val others = txs.filter { it.id != tx.id }
        val swiped = cards.firstOrNull { it.id == tx.cardId } ?: return null
        RewardPolicy.decode(swiped.rewardPolicy)?.let { p ->
            val w = Rewards.feeWaiver(swiped, p, others.filter { it.cardId == swiped.id }, day, zone)
            if (w != null && !w.done && swiped.annualFee > 0) return null
        }
        val statuses = cards.map { c -> Billing.status(c, others.filter { it.cardId == c.id }, day, zone) }
        val recs = Rewards.recommend(statuses, others, categoryOf, categoryOf(tx), tx.amount, day, zone, tx.merchant, tx.overseas)
        val best = recs.firstOrNull() ?: return null
        if (best.status.card.id == swiped.id) return null
        val mine = recs.firstOrNull { it.status.card.id == swiped.id }?.extraVnd ?: 0
        val diff = best.extraVnd - mine
        if (diff < maxOf(NUDGE_MIN, tx.amount * NUDGE_MIN_PERMILLE / 1000)) return null
        return Nudge(best.status.card, diff, best.waivesFee)
    }

    // ---------------- Kế hoạch tháng ----------------

    enum class GoalKind { MIN_SPEND, MILESTONE, CAP_ROOM, FEE_WAIVER }

    /**
     * Mục tiêu của một thẻ. [need]: còn phải chi (với CAP_ROOM là phần ưu đãi còn nhận được trước khi chạm trần),
     * [reward]: nhận được khi đạt, [perMonth]: cần chi mỗi tháng để kịp hạn (chỉ với miễn phí thường niên).
     */
    data class Goal(val card: CardEntity, val kind: GoalKind, val need: Long, val reward: Long?, val deadline: LocalDate?, val perMonth: Long? = null)

    /** Chi tiêu dự kiến của một danh mục trong tháng, giao cho thẻ nào, được bao nhiêu. */
    data class Allocation(val category: Category, val amount: Long, val card: CardEntity?, val reward: Long, val waivesFee: Boolean)

    data class Plan(val goals: List<Goal>, val allocations: List<Allocation>, val monthlySpend: Long, val historyDays: Long) {
        val expectedReward: Long get() = allocations.sumOf { it.reward }
    }

    /** Số phần chia mỗi danh mục khi phân bổ, để khi một thẻ chạm trần thì phần sau chuyển sang thẻ khác. */
    private const val CHUNKS = 4
    private const val HISTORY_DAYS = 90L

    fun build(
        cards: List<CardEntity>,
        txs: List<TransactionEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        today: LocalDate,
        zone: ZoneId,
    ): Plan {
        val goals = goals(cards, txs, categoryOf, today, zone)
        val spend = Reports.spendTxs(txs, false).filter { it.type == TxType.EXPENSE }
        val first = spend.minOfOrNull { it.time }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            ?: return Plan(goals, emptyList(), 0, 0)
        // Trung bình 30 ngày theo dữ liệu đã có (tối đa 90 ngày gần nhất)
        val from = maxOf(first, today.minusDays(HISTORY_DAYS))
        val days = (ChronoUnit.DAYS.between(from, today) + 1).coerceAtLeast(1)
        val monthly = spend.filter { !Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate().isBefore(from) }
            .groupBy { categoryOf(it) ?: Category.OTHER }
            .mapValues { (_, l) -> l.sumOf { it.amount } * 30 / days }
            .filterValues { it > 0 }

        // Phân bổ tuần tự: mỗi phần giao cho thẻ lợi nhất lúc đó, rồi cộng vào như đã chi để phần sau tính đúng trần / mốc
        val simulated = txs.toMutableList()
        var fakeId = -1L
        val pieces = mutableListOf<Allocation>()
        val nowMillis = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        for ((category, amount) in monthly.entries.sortedByDescending { it.value }) {
            val chunk = amount / CHUNKS
            for (i in 0 until CHUNKS) {
                val part = if (i == CHUNKS - 1) amount - chunk * (CHUNKS - 1) else chunk
                if (part <= 0) continue
                val statuses = cards.map { c -> Billing.status(c, simulated.filter { it.cardId == c.id }, today, zone) }
                val rec = Rewards.recommend(statuses, simulated, categoryOf, category, part, today, zone).firstOrNull()
                val card = rec?.status?.card
                val fee = if (rec?.waivesFee == true) card?.annualFee ?: 0 else 0
                pieces += Allocation(category, part, card, ((rec?.extraVnd ?: 0) - fee).coerceAtLeast(0), rec?.waivesFee == true)
                if (card != null) {
                    simulated += TransactionEntity(
                        id = fakeId--, cardId = card.id, amount = part, type = TxType.EXPENSE,
                        merchant = "", category = category.name, time = nowMillis,
                    )
                }
            }
        }
        val allocations = pieces.groupBy { it.category to it.card?.id }.map { (_, l) ->
            Allocation(l.first().category, l.sumOf { it.amount }, l.first().card, l.sumOf { it.reward }, l.any { it.waivesFee })
        }.sortedWith(compareByDescending<Allocation> { monthly[it.category] ?: 0 }.thenByDescending { it.amount })
        return Plan(goals, allocations, monthly.values.sum(), days)
    }

    /** Mục tiêu trong kỳ hiện tại của từng thẻ: chi tối thiểu, mốc thưởng, phần còn tới trần, miễn phí thường niên. */
    fun goals(
        cards: List<CardEntity>,
        txs: List<TransactionEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        today: LocalDate,
        zone: ZoneId,
    ): List<Goal> = cards.flatMap { card ->
        val policy = RewardPolicy.decode(card.rewardPolicy) ?: return@flatMap emptyList()
        val mine = txs.filter { it.cardId == card.id }
        val status = Billing.status(card, mine, today, zone)
        val e = Rewards.estimate(policy, status, mine, categoryOf, today, zone)
        buildList {
            if (e.minSpendRemaining > 0) add(Goal(card, GoalKind.MIN_SPEND, e.minSpendRemaining, null, e.periodEnd))
            e.nextMilestone?.let { (need, bonus) -> add(Goal(card, GoalKind.MILESTONE, need, bonus - e.milestoneBonus, e.periodEnd)) }
            e.capRemaining?.takeIf { it > 0 }?.let { add(Goal(card, GoalKind.CAP_ROOM, policy.toVnd(it), null, e.periodEnd)) }
            Rewards.feeWaiver(card, policy, mine, today, zone)?.takeIf { !it.done && card.annualFee > 0 }?.let { w ->
                val months = w.deadline?.let { ChronoUnit.MONTHS.between(today.withDayOfMonth(1), it.withDayOfMonth(1)).coerceAtLeast(1) }
                add(Goal(card, GoalKind.FEE_WAIVER, w.remaining, card.annualFee, w.deadline, months?.let { w.remaining / it }))
            }
        }
    }
}
