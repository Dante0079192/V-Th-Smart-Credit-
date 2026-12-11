package vn.vithe.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import java.time.LocalDate

/** Cách ngân hàng thu phí chuyển đổi trả góp. */
enum class InstallmentFeeMode(val label: String) {
    /** Thu toàn bộ phí ở kỳ góp đầu tiên (VD Techcombank: mức %/tháng × số kỳ × số tiền, thu một lần). */
    UPFRONT("Thu một lần ở kỳ đầu"),
    /** Chia đều phí vào từng kỳ cùng với gốc (phí / lãi trả góp hằng tháng). */
    MONTHLY("Chia đều mỗi kỳ"),
}

/**
 * Kế hoạch trả góp của một giao dịch, lưu dạng JSON trên chính giao dịch đó.
 * [fee]: tổng phí chuyển đổi (đồng), người dùng tự nhập hoặc tính từ %/tháng.
 * [firstStatement]: ngày sao kê có kỳ góp đầu tiên (yyyy-MM-dd).
 * [settledOn]: ngày tất toán trước hạn; toàn bộ gốc còn lại lên sao kê kế tiếp kèm [settleFee].
 */
@Serializable
data class InstallmentPlan(
    val months: Int,
    val feeMode: InstallmentFeeMode = InstallmentFeeMode.UPFRONT,
    val fee: Long = 0,
    val firstStatement: String,
    val settledOn: String? = null,
    val settleFee: Long = 0,
    /** Số tiền người dùng đã trả cho từng kỳ (chỉ số kỳ từ 0 → đồng), tự đánh dấu khi có khoản tiền vào. */
    val paid: Map<Int, Long> = emptyMap(),
    /** Khoản tiền vào (id giao dịch thanh toán thẻ) đã dùng trả từng kỳ. */
    val paidTx: Map<Int, Long> = emptyMap(),
    /** Ngày chuyển đổi trả góp (yyyy-MM-dd); null = khoản cũ, coi như ngày giao dịch. Phí thu một lần trừ vào hạn mức từ ngày này. */
    val convertedOn: String? = null,
) {
    /** Đánh dấu / bỏ đánh dấu kỳ [index] đã trả [amount] (0 = bỏ), gắn với khoản tiền vào [txId] nếu có. */
    fun withPaid(index: Int, amount: Long, txId: Long? = null): InstallmentPlan = if (amount > 0) {
        copy(paid = paid + (index to amount), paidTx = if (txId != null) paidTx + (index to txId) else paidTx - index)
    } else copy(paid = paid - index, paidTx = paidTx - index)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
        fun decode(raw: String?): InstallmentPlan? = raw?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
        fun encode(plan: InstallmentPlan): String = json.encodeToString(serializer(), plan)
    }
}

/** Một kỳ góp: lên sao kê ngày [statement], gồm [principal] gốc và [fee] phí. */
data class InstallmentPortion(val index: Int, val statement: LocalDate, val principal: Long, val fee: Long) {
    val total: Long get() = principal + fee
}

/** Tình trạng trả của một kỳ góp theo đánh dấu của người dùng. */
enum class PortionPayState { UNPAID, PARTIAL, PAID }

fun InstallmentPlan.paidFor(p: InstallmentPortion): Long = paid[p.index] ?: 0

fun InstallmentPlan.stateOf(p: InstallmentPortion): PortionPayState = when {
    paidFor(p) <= 0 -> PortionPayState.UNPAID
    paidFor(p) < p.total -> PortionPayState.PARTIAL
    else -> PortionPayState.PAID
}

/** Tình hình một khoản trả góp tại một ngày. */
data class InstallmentProgress(
    val tx: TransactionEntity,
    val plan: InstallmentPlan,
    val portions: List<InstallmentPortion>,
    /** Số kỳ đã lên sao kê. */
    val billed: Int,
    val remainingPrincipal: Long,
    /** Kỳ góp kế tiếp (chưa lên sao kê), null = đã xong. */
    val next: InstallmentPortion?,
    /** Phí thu một lần lên sao kê riêng trước kỳ góp đầu: (ngày sao kê, số phí). */
    val separateFee: Pair<LocalDate, Long>? = null,
) {
    val done: Boolean get() = next == null
    val totalFee: Long get() = portions.sumOf { it.fee } + (separateFee?.second ?: 0)
    /** Số kỳ đã trả đủ theo đánh dấu. */
    val paidCount: Int get() = portions.count { plan.stateOf(it) == PortionPayState.PAID }
    /** Kỳ sớm nhất chưa đánh dấu trả đủ (kể cả kỳ chưa lên sao kê mà bạn trả trước), null = đã trả hết. */
    val nextUnpaid: InstallmentPortion? get() = portions.firstOrNull { plan.stateOf(it) != PortionPayState.PAID }
    /** Gốc còn phải trả theo đánh dấu của bạn (trừ phần đã trả của từng kỳ). */
    val principalLeftToPay: Long get() = portions.sumOf { (it.principal - plan.paidFor(it)).coerceIn(0, it.principal) }
    val allPaid: Boolean get() = nextUnpaid == null
    /** Kỳ đã lên sao kê nhưng chưa đánh dấu trả đủ. */
    val unpaidBilled: List<InstallmentPortion> get() = portions.take(billed).filter { plan.stateOf(it) != PortionPayState.PAID }
}

object Installments {
    fun plan(tx: TransactionEntity): InstallmentPlan? = InstallmentPlan.decode(tx.installment)

    /** Ngày sao kê thứ [k] tính từ kỳ đầu, theo ngày sao kê của thẻ (ngày 31 thành cuối tháng với tháng ngắn). */
    private fun statementAt(first: LocalDate, k: Int, day: Int): LocalDate {
        val m = first.plusMonths(k.toLong())
        return m.withDayOfMonth(minOf(day, m.lengthOfMonth()))
    }

    /** Ngày chuyển đổi trả góp: ngày đã lưu, khoản cũ thì lấy ngày giao dịch. */
    fun convertedOn(tx: TransactionEntity, plan: InstallmentPlan, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): LocalDate =
        plan.convertedOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: java.time.Instant.ofEpochMilli(tx.time).atZone(zone).toLocalDate()

    /**
     * Phí thu một lần lên sao kê ngay sau ngày chuyển đổi (như Techcombank), trước kỳ góp đầu:
     * trả về (ngày sao kê có phí, số phí). Null khi phí đi cùng kỳ góp đầu hoặc không có phí thu một lần.
     */
    fun separateFee(tx: TransactionEntity, plan: InstallmentPlan, card: CardEntity): Pair<LocalDate, Long>? {
        if (plan.feeMode != InstallmentFeeMode.UPFRONT || plan.fee <= 0) return null
        val feeStatement = Billing.statementOnOrAfter(card.statementDay, convertedOn(tx, plan))
        val first = runCatching { LocalDate.parse(plan.firstStatement) }.getOrNull() ?: return null
        return if (feeStatement.isBefore(first)) feeStatement to plan.fee else null
    }

    /** Lịch góp đầy đủ. Kỳ cuối gánh phần lẻ để tổng gốc đúng bằng số tiền giao dịch. */
    fun schedule(tx: TransactionEntity, plan: InstallmentPlan, card: CardEntity): List<InstallmentPortion> {
        val n = plan.months.coerceAtLeast(1)
        val first = LocalDate.parse(plan.firstStatement)
        // Phí đã lên sao kê riêng (trước kỳ góp đầu) thì kỳ đầu chỉ còn gốc
        val feeAlone = separateFee(tx, plan, card) != null
        val per = tx.amount / n
        val feePer = plan.fee / n
        val full = (0 until n).map { k ->
            val principal = if (k == n - 1) tx.amount - per * (n - 1) else per
            val fee = when (plan.feeMode) {
                InstallmentFeeMode.UPFRONT -> if (k == 0 && !feeAlone) plan.fee else 0
                InstallmentFeeMode.MONTHLY -> if (k == n - 1) plan.fee - feePer * (n - 1) else feePer
            }
            InstallmentPortion(k, statementAt(first, k, card.statementDay), principal, fee)
        }
        val settled = plan.settledOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return full
        // Tất toán: các kỳ đã lên sao kê giữ nguyên; gốc còn lại dồn vào sao kê kế tiếp, phí các kỳ sau không thu
        val settleStatement = Billing.statementOnOrAfter(card.statementDay, settled)
        val kept = full.filter { it.statement.isBefore(settleStatement) }
        val rest = tx.amount - kept.sumOf { it.principal }
        return if (rest <= 0 && plan.settleFee == 0L) kept
        else kept + InstallmentPortion(kept.size, settleStatement, rest.coerceAtLeast(0), plan.settleFee)
    }

    fun progress(tx: TransactionEntity, card: CardEntity, today: LocalDate): InstallmentProgress? {
        val plan = plan(tx) ?: return null
        val portions = schedule(tx, plan, card)
        val billed = portions.count { !it.statement.isAfter(today) }
        return InstallmentProgress(
            tx, plan, portions, billed, tx.amount - portions.take(billed).sumOf { it.principal }, portions.getOrNull(billed),
            separateFee(tx, plan, card),
        )
    }

    /**
     * Điều chỉnh dư nợ của thẻ tại ngày [asOf] (ngày sao kê gần nhất):
     * [unbilledPrincipal] gốc chưa lên sao kê của các khoản đã chi trước kỳ hiện tại (không phải trả ngay),
     * [billedFee] phí đã lên sao kê (cộng thêm vào dư nợ).
     */
    /**
     * [earlyFee]: phí thu một lần mà ngân hàng đã trừ vào hạn mức từ ngày chuyển đổi nhưng chưa lên sao kê
     * (cộng vào dư nợ, không cộng vào số phải trả của sao kê gần nhất).
     */
    data class Adjustment(val unbilledPrincipal: Long, val billedFee: Long, val earlyFee: Long = 0)

    fun adjustment(
        card: CardEntity, cardTxs: List<TransactionEntity>, lastStatement: LocalDate, zone: java.time.ZoneId,
        today: LocalDate = lastStatement,
    ): Adjustment {
        var unbilled = 0L
        var fee = 0L
        var early = 0L
        for (tx in cardTxs) {
            val plan = plan(tx) ?: continue
            val portions = schedule(tx, plan, card)
            val billed = portions.filter { !it.statement.isAfter(lastStatement) }
            fee += billed.sumOf { it.fee }
            // Giao dịch trong kỳ hiện tại nằm ở chi tiêu kỳ này, đã không tính vào số phải trả
            val txDay = java.time.Instant.ofEpochMilli(tx.time).atZone(zone).toLocalDate()
            if (!txDay.isAfter(lastStatement)) unbilled += tx.amount - billed.sumOf { it.principal }
            // Phí một lần: ngân hàng trừ hạn mức ngay khi chuyển đổi, trước khi lên sao kê
            val converted = convertedOn(tx, plan, zone)
            val alone = separateFee(tx, plan, card)
            if (alone != null) {
                if (!alone.first.isAfter(lastStatement)) fee += alone.second
                else if (!converted.isAfter(today)) early += alone.second
            } else {
                val first = portions.firstOrNull()
                if (plan.feeMode == InstallmentFeeMode.UPFRONT && first != null && first !in billed && !converted.isAfter(today)) early += first.fee
            }
        }
        return Adjustment(unbilled.coerceAtLeast(0), fee, early)
    }

    /**
     * Tổng phí từ tỷ lệ ngân hàng hiển thị (như app Techcombank):
     * - Thu một lần: [ratePercent] là % phí trên số tiền gốc, thu ở kỳ đầu (VD 2,61% × 17.338.000 = 452.522).
     * - Chia đều: [ratePercent] là % lãi mỗi kỳ trên số tiền gốc ban đầu (VD 1,58% → 273.940 mỗi kỳ), tổng = mỗi kỳ × số kỳ.
     */
    fun feeFromRate(amount: Long, ratePercent: Double, months: Int, mode: InstallmentFeeMode): Long {
        val once = Math.round(amount * ratePercent / 100.0)
        return if (mode == InstallmentFeeMode.UPFRONT) once else once * months
    }

    /** Tỷ lệ % tương ứng với tổng phí, để hiển thị lại khi sửa. */
    fun rateFromFee(amount: Long, fee: Long, months: Int, mode: InstallmentFeeMode): Double =
        if (amount <= 0) 0.0 else fee * 100.0 / amount / (if (mode == InstallmentFeeMode.UPFRONT) 1 else months.coerceAtLeast(1))
}
