package vn.vithe.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.parser.NotificationParser
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.floor

enum class RewardKind(val label: String) { CASHBACK("Hoàn tiền"), POINTS("Dặm / điểm") }

enum class RewardPeriod(val label: String) { CYCLE("Kỳ sao kê"), MONTH("Tháng"), QUARTER("Quý") }

/**
 * Tỷ lệ (`rate`): với hoàn tiền là % (0.5 = 0,5%); với dặm / điểm là số điểm cho mỗi `unitSpend` đồng.
 * Hạn mức trần (`cap`) tính bằng đồng với hoàn tiền, bằng điểm với dặm / điểm.
 */
@Serializable
data class RewardTier(val minSpend: Long, val rate: Double)

/**
 * Nhóm ưu đãi: một hoặc nhiều danh mục dùng chung tỷ lệ và chung một trần.
 * VD Ăn uống + Mua sắm online hoàn 2%, tối đa 400.000₫ cho cả hai.
 */
@Serializable
data class CategoryReward(
    val categories: List<String> = emptyList(),
    val rate: Double,
    val cap: Long? = null,
    /** Bản cũ (một danh mục mỗi mục), vẫn đọc được. */
    val category: String? = null,
) {
    constructor(category: String, rate: Double, cap: Long? = null) : this(listOf(category), rate, cap)

    val allCategories: List<String> get() = (categories + listOfNotNull(category)).distinct()
}

/**
 * Thưởng số tiền cố định theo khoảng chi tiêu, VD chi từ 15tr đến dưới 30tr được 500.000₫.
 * `maxSpend` null = từ minSpend trở lên. Chỉ áp dụng mốc cao nhất đạt được, không cộng dồn.
 */
@Serializable
data class SpendMilestone(
    val minSpend: Long,
    val maxSpend: Long? = null,
    val amount: Long,
    /**
     * Thưởng thêm bằng đúng số đã tích ở phần cơ bản (nhân đôi), khi đó [amount] là tổng tối đa gồm cả phần cơ bản.
     * VD Techcombank Everyday: chi 15–30tr được nhân đôi, tổng tối đa 500.000; từ 30tr tổng tối đa 700.000.
     */
    val matchBase: Boolean = false,
)

/**
 * Ưu đãi riêng tại đối tác, VD mua vé Vietjet hoàn 5%. Nhận theo từ khoá trên nơi giao dịch,
 * được ưu tiên trước danh mục và không bị danh mục loại trừ. Ngày dạng yyyy-MM-dd, null = không giới hạn.
 */
@Serializable
data class PartnerReward(
    val keywords: List<String>,
    val rate: Double,
    val cap: Long? = null,
    val start: String? = null,
    val end: String? = null,
)

@Serializable
data class RewardPolicy(
    val kind: RewardKind = RewardKind.CASHBACK,
    val baseRate: Double = 0.0,
    /** Dặm / điểm: số đồng chi tiêu cho mỗi đơn vị tỷ lệ (VD 1 dặm mỗi 20.000₫ → rate 1, unitSpend 20.000). */
    val unitSpend: Long = 20_000,
    /** Giá trị 1 dặm / điểm bằng đồng, 0 = chưa biết. */
    val pointValue: Double = 0.0,
    /** Bậc theo tổng chi tiêu hợp lệ trong kỳ, thay cho baseRate (không áp cho danh mục có tỷ lệ riêng). */
    val tiers: List<RewardTier> = emptyList(),
    val categories: List<CategoryReward> = emptyList(),
    /** Danh mục không được hoàn (Category.name). */
    val excluded: Set<String> = emptySet(),
    /** Trần ưu đãi cả kỳ, tính gộp cả thưởng cố định theo mốc. */
    val cap: Long? = null,
    /** Chi tiêu hợp lệ tối thiểu trong kỳ để được hoàn. */
    val minSpend: Long = 0,
    val period: RewardPeriod = RewardPeriod.CYCLE,
    /** Chi đủ số này trong 12 tháng thì miễn phí thường niên, 0 = không có. */
    val feeWaiverSpend: Long = 0,
    /**
     * Số đã chi tính cho miễn phí thường niên trước khi app ghi nhận đủ (xem trong app ngân hàng),
     * tính đến hết ngày [feeWaiverOpeningDate] (yyyy-MM-dd). Giao dịch trong app đến ngày đó không cộng thêm.
     */
    val feeWaiverOpening: Long = 0,
    val feeWaiverOpeningDate: String? = null,
    val milestones: List<SpendMilestone> = emptyList(),
    val milestonePeriod: RewardPeriod = RewardPeriod.CYCLE,
    /** Ngày chiến dịch thưởng mốc (yyyy-MM-dd), null = không giới hạn. Chỉ tính chi tiêu trong khoảng này. */
    val milestoneStart: String? = null,
    val milestoneEnd: String? = null,
    val lounge: LoungePolicy? = null,
    val partners: List<PartnerReward> = emptyList(),
    /** Tỷ lệ riêng cho chi tiêu nước ngoài, null = tính như chi tiêu thường. */
    val overseasRate: Double? = null,
    val overseasCap: Long? = null,
    /** Phí chuyển đổi ngoại tệ (%), VD 1.99. */
    val overseasFeePercent: Double = 0.0,
    /** Trần ưu đãi theo % trong một năm dương lịch; không gồm thưởng cố định theo mốc. */
    val yearCap: Long? = null,
    /** Giao dịch đã chuyển trả góp vẫn được hoàn / tích dặm (đa số ngân hàng: không). */
    val installmentEarns: Boolean = false,
    /** Giao dịch đã chuyển trả góp vẫn tính vào chi tiêu miễn phí thường niên. */
    val installmentCountsForWaiver: Boolean = true,
    /**
     * Ưu đãi "Mua sắm online" tính theo kênh thanh toán: mọi giao dịch online (kể cả bảo hiểm, vé máy bay trả qua web / app)
     * hưởng tỷ lệ của danh mục Mua sắm online. VD Techcombank Everyday tích điểm cho "tiêu dùng online" bất kể ngành hàng.
     */
    val onlineByChannel: Boolean = false,
    /** Chỉ giao dịch từ số tiền này mới được hoàn / tích điểm (VD Techcombank Everyday: từ 200.000₫), 0 = mọi giao dịch. */
    val minTxAmount: Long = 0,
    /** Quyền lợi khác không tính được thành tiền: bảo hiểm du lịch, trả góp 0%, sân golf... */
    val notes: String = "",
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
        fun decode(raw: String?): RewardPolicy? =
            raw?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }?.withNewCategories()

        /** 13 danh mục có trước khi thêm Dịch vụ số (04/11/2026). */
        private val BEFORE_DIGITAL = Category.entries.map { it.name } - Category.DIGITAL.name

        /** Nhóm đã chọn đủ mọi danh mục cũ nghĩa là "mọi chi tiêu", nên gồm luôn danh mục mới thêm sau. */
        private fun RewardPolicy.withNewCategories(): RewardPolicy {
            if (categories.none { it.allCategories.containsAll(BEFORE_DIGITAL) && Category.DIGITAL.name !in it.allCategories }) return this
            return copy(categories = categories.map { g ->
                if (g.allCategories.containsAll(BEFORE_DIGITAL) && Category.DIGITAL.name !in g.allCategories) {
                    g.copy(categories = g.allCategories + Category.DIGITAL.name, category = null)
                } else g
            })
        }
        fun encode(policy: RewardPolicy): String = json.encodeToString(serializer(), policy)
    }

    /** Tỷ lệ mặc định theo tổng chi tiêu hợp lệ của kỳ. */
    fun defaultRate(totalSpend: Long): Double =
        tiers.filter { totalSpend >= it.minSpend }.maxByOrNull { it.minSpend }?.rate ?: baseRate

    fun reward(amount: Long, rate: Double): Double = when (kind) {
        RewardKind.CASHBACK -> amount * rate / 100.0
        RewardKind.POINTS -> if (unitSpend > 0) amount.toDouble() / unitSpend * rate else 0.0
    }

    /** Quy ra đồng; dặm / điểm chưa có giá trị thì 0. */
    fun toVnd(amount: Long): Long = when (kind) {
        RewardKind.CASHBACK -> amount
        RewardKind.POINTS -> (amount * pointValue).toLong()
    }
}

/**
 * Khung mẫu trong màn hình thiết lập: chỉ chọn loại ưu đãi và thêm dòng trống, không có số liệu sẵn
 * vì mỗi thẻ một chính sách. Không xoá những gì người dùng đã nhập.
 */
enum class RewardTemplate(
    val label: String,
    val kind: RewardKind,
    val groups: Int = 0,
    val tiers: Int = 0,
    val milestones: Int = 0,
) {
    FLAT("Hoàn tiền đều", RewardKind.CASHBACK),
    CATEGORY("Hoàn theo danh mục", RewardKind.CASHBACK, groups = 1),
    TIER("Hoàn theo bậc chi tiêu", RewardKind.CASHBACK, tiers = 2),
    MILESTONE("Thưởng theo mốc", RewardKind.CASHBACK, milestones = 2),
    MILES("Tích dặm", RewardKind.POINTS),
}

/** Ước tính ưu đãi của một kỳ. `earned` là đồng (hoàn tiền) hoặc điểm (dặm / điểm). */
data class RewardEstimate(
    val policy: RewardPolicy,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val eligibleSpend: Long,
    val earned: Long,
    /** Ưu đãi nếu không có trần, để biết đã chạm trần chưa. */
    val earnedBeforeCap: Long,
    val capRemaining: Long?,
    /** Còn thiếu bao nhiêu để đạt chi tiêu tối thiểu, 0 = đã đạt. */
    val minSpendRemaining: Long,
    /** Bậc kế tiếp: (chi thêm bao nhiêu, tỷ lệ mới). */
    val nextTier: Pair<Long, Double>?,
    val byCategory: List<Pair<Category, Long>>,
    val groups: List<GroupResult> = emptyList(),
    /** Tiền thưởng cố định đã đạt, đã gồm trong `earned`. */
    val milestoneBonus: Long = 0,
    val milestoneSpend: Long = 0,
    /** Mốc kế tiếp: (chi thêm bao nhiêu, mức thưởng). */
    val nextMilestone: Pair<Long, Long>? = null,
    val partners: List<PartnerResult> = emptyList(),
    val overseasSpend: Long = 0,
    val overseasEarned: Long = 0,
    /** Phí đổi ngoại tệ ước tính trong kỳ (đồng). */
    val overseasFee: Long = 0,
    /** Phần ưu đãi còn được nhận trong năm, null = không có trần năm. */
    val yearCapRemaining: Long? = null,
    /** Đã nhận ở các kỳ trước trong năm. */
    val yearEarnedBefore: Long = 0,
) {
    val valueVnd: Long get() = policy.toVnd(earned)
    val capReached: Boolean get() = capRemaining != null && capRemaining <= 0
}

data class PartnerResult(val partner: PartnerReward, val spend: Long, val earned: Long)

/** Khoản chi giả định để so sánh thẻ. `merchant` để nhận ưu đãi đối tác. */
data class ExtraSpend(val category: Category?, val amount: Long, val merchant: String = "", val overseas: Boolean = false, val online: Boolean = false)

/** Kết quả của một nhóm ưu đãi trong kỳ. */
data class GroupResult(val group: CategoryReward, val spend: Long, val earned: Long, val earnedBeforeCap: Long) {
    val capReached: Boolean get() = group.cap != null && earnedBeforeCap >= group.cap
    val capRemaining: Long? get() = group.cap?.let { (it - earnedBeforeCap).coerceAtLeast(0) }
}

data class Recommendation(
    val status: CardStatus,
    val policy: RewardPolicy?,
    /** Ưu đãi thêm nhờ giao dịch này (đồng hoặc điểm). */
    val extra: Long,
    val extraVnd: Long,
    val freeDays: Long,
    val note: String?,
    /** Quẹt khoản này là đủ chi tiêu miễn phí thường niên. */
    val waivesFee: Boolean = false,
)

/** Thẻ tốt nhất cho một danh mục lúc này. `capLeft` quy ra đồng, null = không có trần. */
data class CategoryPick(
    val category: Category,
    val recommendation: Recommendation?,
    /** Tỷ lệ quy ra % chi tiêu. */
    val ratePercent: Double,
    val capLeft: Long?,
    val milestone: MilestoneHint? = null,
)

/** Thẻ chưa đủ chi tiêu miễn phí thường niên: quẹt thẻ này dù hoàn ít vẫn có thể lợi hơn. */
data class FeeWaiverHint(val card: CardEntity, val remaining: Long, val fee: Long, val deadline: LocalDate?)

/** Thẻ khác đang trên đường tới mốc thưởng: gom chi tiêu sang thẻ đó có thể lợi hơn nếu chi đủ. */
data class MilestoneHint(val card: CardEntity, val need: Long, val bonus: Long)

data class FeeWaiverProgress(
    val spent: Long,
    val target: Long,
    /** Ngày 1 tháng thu phí, null khi chưa nhập tháng thu phí. */
    val deadline: LocalDate?,
    /** Phần đã chi nhập tay (trước khi app ghi nhận), đã gồm trong [spent]. */
    val opening: Long = 0,
    /** Lần thu phí sắp tới được miễn theo ưu đãi mở thẻ, miễn đến hết tháng này. */
    val freeUntil: java.time.YearMonth? = null,
) {
    val remaining: Long get() = if (freeUntil != null) 0 else (target - spent).coerceAtLeast(0)
    val done: Boolean get() = freeUntil != null || spent >= target
}

object Rewards {

    /** Giao dịch online: người dùng đánh dấu, nếu chưa thì coi danh mục Mua sắm online là online. */
    fun isOnline(tx: TransactionEntity, categoryOf: (TransactionEntity) -> Category?): Boolean =
        tx.online ?: (categoryOf(tx) == Category.ONLINE)

    fun periodOf(policy: RewardPolicy, status: CardStatus, today: LocalDate): Pair<LocalDate, LocalDate> = when (policy.period) {
        RewardPeriod.CYCLE -> status.lastStatementDate.plusDays(1) to status.nextStatementDate
        RewardPeriod.MONTH -> today.withDayOfMonth(1) to today.withDayOfMonth(today.lengthOfMonth())
        RewardPeriod.QUARTER -> quarterOf(today)
    }

    /** Ngày đầu và ngày cuối quý dương lịch chứa `date`. */
    fun quarterOf(date: LocalDate): Pair<LocalDate, LocalDate> {
        val start = LocalDate.of(date.year, (date.monthValue - 1) / 3 * 3 + 1, 1)
        return start to start.plusMonths(3).minusDays(1)
    }

    private class Item(val category: Category?, val amount: Long, val merchant: String, val overseas: Boolean, val date: LocalDate)

    private fun parseDate(raw: String): LocalDate? = runCatching { LocalDate.parse(raw) }.getOrNull()

    private fun partnerFor(policy: RewardPolicy, merchant: String, date: LocalDate): PartnerReward? {
        if (merchant.isBlank()) return null
        val m = NotificationParser.fold(merchant)
        return policy.partners.firstOrNull { p ->
            (p.start?.let(::parseDate)?.let { !date.isBefore(it) } ?: true) &&
                (p.end?.let(::parseDate)?.let { !date.isAfter(it) } ?: true) &&
                p.keywords.any { k -> NotificationParser.fold(k.trim()).let { it.isNotEmpty() && m.contains(it) } }
        }
    }

    /**
     * @param cardTxs giao dịch của thẻ
     * @param extra khoản chi giả định thêm vào hôm nay, dùng để so sánh thẻ
     */
    fun estimate(
        policy: RewardPolicy,
        status: CardStatus,
        cardTxs: List<TransactionEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        today: LocalDate,
        zone: ZoneId,
        extra: ExtraSpend? = null,
    ): RewardEstimate {
        val (start, end) = periodOf(policy, status, today)
        // Thẻ tính ưu đãi online theo kênh: giao dịch online nào cũng vào danh mục Mua sắm online
        // (khoản Mua sắm online mà người dùng đánh dấu không online thì tính như mua sắm trực tiếp)
        fun categoryFor(tx: TransactionEntity): Category? {
            val c = categoryOf(tx)
            if (!policy.onlineByChannel) return c
            return if (isOnline(tx, categoryOf)) Category.ONLINE else if (c == Category.ONLINE) Category.SHOPPING else c
        }
        val items = Refunds.netted(cardTxs).filter { it.type != TxType.PAYMENT && (policy.installmentEarns || it.installment == null) }.map {
            Item(categoryFor(it), Billing.signedAmount(it), it.merchant, it.overseas, Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate())
        } + listOfNotNull(extra?.let {
            Item(if (policy.onlineByChannel && it.online) Category.ONLINE else it.category, it.amount, it.merchant, it.overseas, today)
        })

        // Chi tiêu ròng theo danh mục, bỏ danh mục loại trừ; null = không rõ danh mục
        fun categorySpend(list: List<Item>): Map<Category?, Long> = list.groupBy { it.category }
            .filterKeys { it?.name !in policy.excluded }
            .mapValues { (_, v) -> v.sumOf { it.amount }.coerceAtLeast(0) }

        // Khoản nhỏ hơn mức tối thiểu mỗi giao dịch không được hoàn (vẫn tính vào tổng chi để xét mốc)
        val inPeriod = items.filter { !it.date.isBefore(start) && !it.date.isAfter(end) }
            .filter { policy.minTxAmount <= 0 || it.amount < 0 || it.amount >= policy.minTxAmount }
        // Mỗi khoản chỉ vào một nhóm: đối tác > nước ngoài > danh mục
        val partnerItems = inPeriod.groupBy { partnerFor(policy, it.merchant, it.date) }
        val rest = partnerItems[null].orEmpty()
        val overseasItems = if (policy.overseasRate != null) rest.filter { it.overseas } else emptyList()
        val eligible = categorySpend(rest.filterNot { policy.overseasRate != null && it.overseas })

        val partners = policy.partners.mapNotNull { p ->
            val list = partnerItems[p] ?: return@mapNotNull null
            val spent = list.sumOf { it.amount }.coerceAtLeast(0)
            val r = policy.reward(spent, p.rate)
            PartnerResult(p, spent, floor(p.cap?.let { minOf(r, it.toDouble()) } ?: r).toLong())
        }
        val overseasSpend = overseasItems.sumOf { it.amount }.coerceAtLeast(0)
        val overseasEarned = policy.overseasRate?.let { rate ->
            val r = policy.reward(overseasSpend, rate)
            floor(policy.overseasCap?.let { minOf(r, it.toDouble()) } ?: r).toLong()
        } ?: 0
        val allOverseas = inPeriod.filter { it.overseas }.sumOf { it.amount }.coerceAtLeast(0)
        val overseasFee = (allOverseas * policy.overseasFeePercent / 100).toLong()

        val total = eligible.values.sum() + partners.sumOf { it.spend } + overseasSpend
        val defaultRate = policy.defaultRate(total)
        // Danh mục thuộc nhóm đầu tiên có chứa nó; còn lại dùng tỷ lệ mặc định
        fun groupOf(c: Category?) = c?.let { cat -> policy.categories.firstOrNull { cat.name in it.allCategories } }
        val rawByCategory = eligible.map { (c, amount) -> c to policy.reward(amount, groupOf(c)?.rate ?: defaultRate) }
        // Trần nhóm áp cho tổng các danh mục trong nhóm, chia lại theo tỷ lệ để biết từng danh mục được bao nhiêu
        val groups = policy.categories.map { g ->
            val members = rawByCategory.filter { (c, _) -> groupOf(c) === g }
            val raw = members.sumOf { it.second }
            GroupResult(
                g,
                spend = eligible.filterKeys { groupOf(it) === g }.values.sum(),
                earned = floor(g.cap?.let { minOf(raw, it.toDouble()) } ?: raw).toLong(),
                earnedBeforeCap = floor(raw).toLong(),
            )
        }
        val byCategory = rawByCategory.map { (c, r) ->
            val g = groupOf(c)
            val scale = g?.cap?.let { cap ->
                val groupRaw = rawByCategory.filter { groupOf(it.first) === g }.sumOf { it.second }
                if (groupRaw > cap) cap / groupRaw else 1.0
            } ?: 1.0
            (c ?: Category.OTHER) to floor(r * scale).toLong()
        }.filter { it.second > 0 }.sortedByDescending { it.second }

        val minRemaining = (policy.minSpend - total).coerceAtLeast(0)
        // Tổng lấy theo nhóm (đã áp trần) + danh mục ngoài nhóm; phần chia theo danh mục chỉ để hiển thị
        val ungrouped = rawByCategory.filter { groupOf(it.first) == null }.sumOf { floor(it.second).toLong() }
        val raw = if (minRemaining > 0) 0 else groups.sumOf { it.earned } + ungrouped + partners.sumOf { it.earned } + overseasEarned

        // Thưởng cố định theo mốc: tính riêng theo kỳ của mốc, cùng nằm trong trần cả kỳ
        var bonus = 0L
        var milestoneSpend = 0L
        var nextMilestone: Pair<Long, Long>? = null
        // Phần cơ bản sau trần cả kỳ, dùng cho mốc kiểu nhân đôi
        val base = policy.cap?.let { minOf(raw, it) } ?: raw
        fun valueOf(m: SpendMilestone) = if (m.matchBase) (minOf(base * 2, m.amount) - base).coerceAtLeast(0) else m.amount
        var reached: SpendMilestone? = null
        if (policy.milestones.isNotEmpty()) {
            val (mStart, mEnd) = periodOf(policy.copy(period = policy.milestonePeriod), status, today)
            val from = listOfNotNull(mStart, policy.milestoneStart?.let(::parseDate)).max()
            val to = listOfNotNull(mEnd, policy.milestoneEnd?.let(::parseDate)).min()
            if (!from.isAfter(to)) {
                milestoneSpend = categorySpend(items.filter { !it.date.isBefore(from) && !it.date.isAfter(to) }).values.sum()
                reached = policy.milestones
                    .filter { milestoneSpend >= it.minSpend && (it.maxSpend == null || milestoneSpend < it.maxSpend) }
                    .maxByOrNull { it.minSpend }
                bonus = reached?.let(::valueOf) ?: 0
                nextMilestone = policy.milestones.filter { it.minSpend > milestoneSpend && valueOf(it) > bonus }
                    .minByOrNull { it.minSpend }?.let { (it.minSpend - milestoneSpend) to valueOf(it) }
            }
        }

        // Mốc nhân đôi có trần riêng (đã tính trong valueOf); mốc tiền cố định nằm chung trần cả kỳ
        val doubling = reached?.matchBase == true
        val cappedBonus = if (doubling) bonus else policy.cap?.let { minOf(bonus, it) } ?: bonus
        var percent = if (doubling) base else policy.cap?.let { minOf(raw, it - cappedBonus) } ?: raw
        var yearBefore = 0L
        var yearRemaining: Long? = null
        policy.yearCap?.let { yearCap ->
            yearBefore = earnedEarlierThisYear(policy, status, cardTxs, categoryOf, start, zone)
            val left = (yearCap - yearBefore).coerceAtLeast(0)
            percent = minOf(percent, left)
            yearRemaining = left - percent
        }
        return RewardEstimate(
            policy, start, end, total, percent + cappedBonus, raw + bonus,
            capRemaining = if (doubling) reached?.let { (it.amount - percent - cappedBonus).coerceAtLeast(0) }
                else policy.cap?.let { (it - raw - bonus).coerceAtLeast(0) },
            minSpendRemaining = minRemaining,
            nextTier = policy.tiers.filter { it.minSpend > total }.minByOrNull { it.minSpend }?.let { (it.minSpend - total) to it.rate },
            byCategory = byCategory,
            groups = groups,
            milestoneBonus = cappedBonus,
            milestoneSpend = milestoneSpend,
            nextMilestone = nextMilestone,
            partners = partners,
            overseasSpend = overseasSpend,
            overseasEarned = overseasEarned,
            overseasFee = overseasFee,
            yearCapRemaining = yearRemaining,
            yearEarnedBefore = yearBefore,
        )
    }

    /** Ưu đãi theo % đã nhận ở các kỳ trước trong năm dương lịch của `currentStart`. */
    private fun earnedEarlierThisYear(
        policy: RewardPolicy,
        status: CardStatus,
        cardTxs: List<TransactionEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        currentStart: LocalDate,
        zone: ZoneId,
    ): Long {
        val noYearCap = policy.copy(yearCap = null)
        var date = LocalDate.of(currentStart.year, 1, 1)
        var sum = 0L
        while (date.isBefore(currentStart)) {
            val s = Billing.status(status.card, cardTxs, date, zone)
            val e = estimate(noYearCap, s, cardTxs, categoryOf, date, zone)
            if (!e.periodEnd.isBefore(currentStart)) break
            sum += e.earned - e.milestoneBonus
            date = e.periodEnd.plusDays(1)
        }
        return sum
    }

    /**
     * Xếp hạng thẻ cho một khoản chi sắp tới: ưu đãi thêm nhận được (quy ra đồng) rồi đến số ngày miễn lãi.
     * Thẻ không đủ hạn mức còn lại bị loại.
     */
    fun recommend(
        statuses: List<CardStatus>,
        txs: List<TransactionEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        category: Category?,
        amount: Long,
        today: LocalDate,
        zone: ZoneId,
        merchant: String = "",
        overseas: Boolean = false,
    ): List<Recommendation> = statuses
        .filter { it.available >= amount }
        .map { s ->
            val policy = RewardPolicy.decode(s.card.rewardPolicy)
            val statement = Billing.statementOnOrAfter(s.card.statementDay, today)
            val freeDays = ChronoUnit.DAYS.between(today, statement.plusDays(s.card.dueDays.toLong()))
            if (policy == null) return@map Recommendation(s, null, 0, 0, freeDays, "Chưa thiết lập ưu đãi")
            val cardTxs = txs.filter { it.cardId == s.card.id }
            val before = estimate(policy, s, cardTxs, categoryOf, today, zone)
            val after = estimate(policy, s, cardTxs, categoryOf, today, zone, ExtraSpend(category, amount, merchant, overseas))
            val extra = after.earned - before.earned
            val fee = after.overseasFee - before.overseasFee
            val partner = partnerFor(policy, merchant, today)
            val note = when {
                partner != null -> "Ưu đãi đối tác ${partner.keywords.first().trim()}"
                before.yearCapRemaining == 0L -> "Đã hết trần ưu đãi năm nay"
                category?.name in policy.excluded -> "${category!!.label} không được hoàn"
                before.capReached -> "Đã chạm trần kỳ này"
                before.groups.any { it.capReached && category?.name in it.group.allCategories } -> "Nhóm ${category!!.label} đã chạm trần"
                after.minSpendRemaining > 0 -> "Chưa đủ chi tối thiểu, còn thiếu ${vnd(after.minSpendRemaining)}"
                policy.kind == RewardKind.POINTS && policy.pointValue <= 0 -> "Chưa nhập giá trị 1 dặm"
                else -> null
            }
            val feeNote = if (fee > 0) "Phí đổi tiền ≈ ${vnd(fee)}" else null
            // Khoản này đủ để miễn phí thường niên thì phần phí tiết kiệm được là chắc chắn, cộng vào xếp hạng
            val waiver = feeWaiver(s.card, policy, cardTxs, today, zone)?.takeIf { !it.done }
            val waives = waiver != null && s.card.annualFee > 0 && amount >= waiver.remaining
            val waiverNote = when {
                waiver == null -> null
                waives -> "Đủ miễn phí năm, tiết kiệm ${vnd(s.card.annualFee)}"
                else -> "Còn ${vnd(waiver.remaining)} để miễn phí năm"
            }
            Recommendation(
                s, policy, extra, policy.toVnd(extra) - fee + (if (waives) s.card.annualFee else 0), freeDays,
                listOfNotNull(note, waiverNote, feeNote).joinToString(" · ").ifEmpty { null },
                waivesFee = waives,
            )
        }
        .sortedWith(compareByDescending<Recommendation> { it.extraVnd }.thenByDescending { it.extra }.thenByDescending { it.freeDays })

    /**
     * Thẻ khác thẻ đang gợi ý còn thiếu chi tiêu để miễn phí thường niên. Chỉ nhắc khi có phí và còn trong năm phí;
     * thiếu ít nhất xếp trước. Không cộng vào xếp hạng vì một khoản chưa đủ thì chưa chắc tiết kiệm được.
     */
    fun feeWaiverHint(statuses: List<CardStatus>, txs: List<TransactionEntity>, bestCardId: Long?, today: LocalDate, zone: ZoneId): FeeWaiverHint? =
        statuses.filter { it.card.id != bestCardId && it.card.annualFee > 0 }.mapNotNull { s ->
            val policy = RewardPolicy.decode(s.card.rewardPolicy) ?: return@mapNotNull null
            val w = feeWaiver(s.card, policy, txs.filter { it.cardId == s.card.id }, today, zone)?.takeIf { !it.done } ?: return@mapNotNull null
            FeeWaiverHint(s.card, w.remaining, s.card.annualFee, w.deadline)
        }.minByOrNull { it.remaining }

    /**
     * Mốc gần nhất ở thẻ khác thẻ đang gợi ý. Chỉ để tham khảo, không cộng vào xếp hạng: mốc chỉ có giá trị khi
     * thật sự chạm, mà app chưa biết bạn sẽ chi bao nhiêu. `bonus` là phần thưởng thêm so với mức đang có.
     */
    fun milestoneHint(
        statuses: List<CardStatus>,
        txs: List<TransactionEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        category: Category?,
        bestCardId: Long?,
        today: LocalDate,
        zone: ZoneId,
    ): MilestoneHint? = statuses.filter { it.card.id != bestCardId }.mapNotNull { s ->
        val policy = RewardPolicy.decode(s.card.rewardPolicy) ?: return@mapNotNull null
        if (policy.milestones.isEmpty() || category?.name in policy.excluded) return@mapNotNull null
        val e = estimate(policy, s, txs.filter { it.cardId == s.card.id }, categoryOf, today, zone)
        e.nextMilestone?.let { (need, amount) ->
            // Thưởng thêm không vượt quá phần trần còn lại
            val extra = (amount - e.milestoneBonus).let { b -> e.capRemaining?.let { minOf(b, it) } ?: b }
            MilestoneHint(s.card, need, extra).takeIf { extra > 0 }
        }
    }.minByOrNull { it.need }

    /** Tỷ lệ áp dụng cho danh mục, quy ra % chi tiêu (dặm tính theo giá trị 1 dặm). */
    fun ratePercent(policy: RewardPolicy, category: Category, totalSpend: Long): Double {
        val rate = policy.categories.firstOrNull { category.name in it.allCategories }?.rate ?: policy.defaultRate(totalSpend)
        return when (policy.kind) {
            RewardKind.CASHBACK -> rate
            RewardKind.POINTS -> if (policy.unitSpend > 0) rate * policy.pointValue * 100 / policy.unitSpend else 0.0
        }
    }

    /** Thẻ tốt nhất cho `limit` danh mục bạn hay chi nhất (90 ngày gần đây), rồi đến danh mục có ưu đãi; Khác xếp cuối. */
    fun bestByCategory(
        statuses: List<CardStatus>,
        txs: List<TransactionEntity>,
        categoryOf: (TransactionEntity) -> Category?,
        today: LocalDate,
        zone: ZoneId,
        limit: Int = 5,
    ): List<CategoryPick> {
        val since = today.minusDays(90)
        val spent = txs.filter { it.type == TxType.EXPENSE && !Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate().isBefore(since) }
            .groupBy { categoryOf(it) ?: Category.OTHER }.mapValues { (_, v) -> v.sumOf { it.amount } }
        val policies = statuses.mapNotNull { RewardPolicy.decode(it.card.rewardPolicy) }
        val rewarded = Category.entries.filter { c -> policies.any { p -> c.name !in p.excluded && p.categories.any { c.name in it.allCategories } } }
        val order = (spent.entries.sortedByDescending { it.value }.map { it.key } + rewarded).distinct()
            .filter { it != Category.OTHER }.take(limit - 1) + Category.OTHER
        return order.map { c ->
            val best = recommend(statuses, txs, categoryOf, c, SAMPLE_AMOUNT, today, zone).firstOrNull()?.takeIf { it.extraVnd > 0 }
            val policy = best?.policy
            val hint = milestoneHint(statuses, txs, categoryOf, c, best?.status?.card?.id, today, zone)
            if (best == null || policy == null) return@map CategoryPick(c, null, 0.0, null, hint)
            val e = estimate(policy, best.status, txs.filter { it.cardId == best.status.card.id }, categoryOf, today, zone)
            val groupLeft = e.groups.firstOrNull { c.name in it.group.allCategories }?.capRemaining
            val left = listOfNotNull(groupLeft, e.capRemaining).minOrNull()?.let(policy::toVnd)
            CategoryPick(c, best, ratePercent(policy, c, e.eligibleSpend), left, hint)
        }
    }

    private const val SAMPLE_AMOUNT = 1_000_000L

    /** Tiến độ chi tiêu để miễn phí thường niên: 12 tháng trước tháng thu phí, không rõ tháng thì 12 tháng tính đến hôm nay. */
    fun feeWaiver(card: CardEntity, policy: RewardPolicy, cardTxs: List<TransactionEntity>, today: LocalDate, zone: ZoneId): FeeWaiverProgress? {
        if (policy.feeWaiverSpend <= 0) return null
        val deadline = Insights.nextFeeDate(card, today)
        val until = deadline ?: today.plusDays(1)
        val from = until.minusYears(1)
        // Số nhập tay chỉ còn hiệu lực khi ngày nhập nằm trong năm phí đang tính
        val openingDate = policy.feeWaiverOpeningDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.takeIf { policy.feeWaiverOpening > 0 && !it.isBefore(from) && it.isBefore(until) }
        val opening = if (openingDate != null) policy.feeWaiverOpening else 0
        val counted = Refunds.netted(cardTxs).filter { it.type != TxType.PAYMENT && (policy.installmentCountsForWaiver || it.installment == null) }.filter {
            val d = Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate()
            !d.isBefore(from) && d.isBefore(until) && (openingDate == null || d.isAfter(openingDate))
        }.sumOf { Billing.signedAmount(it) }
        val free = Insights.feeFreeUntil(card)?.takeIf { Insights.isFeeFree(card, deadline ?: today) }
        return FeeWaiverProgress((opening + counted).coerceAtLeast(0), policy.feeWaiverSpend, deadline, opening, free)
    }

    private fun vnd(amount: Long) = java.text.NumberFormat.getIntegerInstance(java.util.Locale("vi", "VN")).format(amount) + " ₫"

    /** Câu hỏi nhanh: "2tr ăn uống", "500k grab", "shopee 1.200.000" → (danh mục, số tiền). */
    data class Question(val category: Category?, val amount: Long?, val overseas: Boolean = false)

    private val OVERSEAS = Regex("""nuoc ngoai|ngoai te|quoc te|\busd\b|\bsgd\b|\bthb\b|\bjpy\b|\bkrw\b""")

    private val AMOUNT = Regex("""(\d+(?:[.,]\d+)*)\s*(trieu|tr|cu|k|nghin|ngan|d|vnd)?\b""")

    fun parseQuestion(text: String): Question {
        val f = NotificationParser.fold(text)
        val amount = AMOUNT.find(f)?.let { m ->
            val raw = m.groupValues[1]
            when (m.groupValues[2]) {
                "trieu", "tr", "cu" -> (raw.replace(',', '.').toDoubleOrNull() ?: return@let null).times(1_000_000).toLong()
                "k", "nghin", "ngan" -> (raw.replace(',', '.').toDoubleOrNull() ?: return@let null).times(1_000).toLong()
                else -> NotificationParser.toAmount(raw)
            }
        }?.takeIf { it > 0 }
        val byLabel = Category.entries.firstOrNull { it != Category.OTHER && f.contains(NotificationParser.fold(it.label).lowercase()) }
        val byMerchant = Categorizer.guess(text).takeIf { it != Category.OTHER }
        return Question(byLabel ?: byMerchant, amount, OVERSEAS.containsMatchIn(f))
    }
}
