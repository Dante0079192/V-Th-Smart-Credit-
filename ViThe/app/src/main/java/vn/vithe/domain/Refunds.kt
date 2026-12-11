package vn.vithe.domain

import vn.vithe.data.CreditKind
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.parser.NotificationParser

/**
 * Khoản tiền cộng vào thẻ: hoàn hàng (trừ vào đơn gốc), cashback ngân hàng, khoản khác.
 *
 * Khi tính chi tiêu và ưu đãi, dùng [netted]: đơn gốc giảm đúng số đã hoàn ở kỳ và danh mục của chính nó,
 * cashback và khoản khác không phải chi tiêu nên bị bỏ ra. Khoản chưa phân loại giữ cách tính cũ
 * (trừ vào chi tiêu của ngày nhận). Dư nợ (Billing) luôn dùng số tiền gốc.
 */
object Refunds {
    /** Chỉ ghép khoản hoàn với đơn trong vòng này. */
    const val MATCH_DAYS = 90L
    private const val DAY_MS = 86_400_000L

    private val CASHBACK_WORDS = listOf(
        "cashback", "cash back", "hoan tien uu dai", "uu dai hoan tien", "hoan tien chi tieu", "tien thuong",
        "thuong chi tieu", "cash rebate", "rebate",
    )

    /**
     * Khoản tiền vào có thể là hoàn hàng. Gồm cả "thanh toán thẻ": một số ngân hàng (VD MB "Hoàn hạn mức thẻ")
     * dùng cùng một câu cho trả nợ và hoàn đơn. Với thanh toán, creditKind = OTHER nghĩa là người dùng xác nhận đúng là trả nợ.
     */
    fun isCredit(tx: TransactionEntity) = tx.type == TxType.REFUND || tx.type == TxType.PAYMENT

    fun kind(tx: TransactionEntity): CreditKind? = if (tx.type == TxType.REFUND) CreditKind.of(tx.creditKind) else null

    fun looksLikeCashback(text: String): Boolean {
        val f = NotificationParser.fold(text)
        return CASHBACK_WORDS.any { f.contains(it) }
    }

    /** Số đã hoàn của từng đơn chi tiêu (id đơn gốc → tổng tiền hoàn đã ghép). */
    fun refundedById(txs: List<TransactionEntity>): Map<Long, Long> = txs
        .filter { it.type == TxType.REFUND && it.refundOf != null && kind(it) == CreditKind.MERCHANT_REFUND }
        .groupBy { it.refundOf!! }
        .mapValues { (_, list) -> list.sumOf { it.amount } }

    /** Giao dịch dùng để tính chi tiêu và ưu đãi. Gọi lại nhiều lần vẫn cho cùng kết quả. */
    fun netted(txs: List<TransactionEntity>): List<TransactionEntity> {
        if (txs.none { it.type == TxType.REFUND && (it.creditKind != null || it.refundOf != null) }) return txs
        val refunded = refundedById(txs)
        return txs.mapNotNull { tx ->
            when {
                tx.type == TxType.EXPENSE -> {
                    val r = refunded[tx.id] ?: 0
                    // Hoàn hết thì đơn không còn được tính
                    if (r == 0L) tx else (tx.amount - r).takeIf { it > 0 }?.let { tx.copy(amount = it) }
                }
                tx.type != TxType.REFUND -> tx
                kind(tx) == CreditKind.CASHBACK || kind(tx) == CreditKind.OTHER -> null
                // Đã ghép vào đơn gốc (đơn gốc ở thẻ khác hoặc đã xoá thì cũng không tính lại ở ngày nhận)
                tx.refundOf != null && kind(tx) == CreditKind.MERCHANT_REFUND -> null
                else -> tx
            }
        }
    }

    /**
     * Các đơn có thể là đơn gốc của khoản hoàn: cùng thẻ, chi trước khoản hoàn trong [MATCH_DAYS] ngày,
     * còn số chưa hoàn. Đơn bằng đúng số tiền xếp trước, rồi đơn cùng nơi giao dịch, rồi đơn gần nhất.
     */
    fun candidates(refund: TransactionEntity, txs: List<TransactionEntity>): List<Candidate> {
        if (!isCredit(refund) || refund.cardId == null) return emptyList()
        val refunded = refundedById(txs.filter { it.id != refund.id })
        val key = Categorizer.merchantKey(refund.merchant)
        return txs.asSequence()
            .filter { it.type == TxType.EXPENSE && it.cardId == refund.cardId }
            .filter { it.time <= refund.time && refund.time - it.time <= MATCH_DAYS * DAY_MS }
            .map { Candidate(it, it.amount - (refunded[it.id] ?: 0)) }
            .filter { it.remaining > 0 || it.tx.id == refund.refundOf }
            .sortedWith(
                compareByDescending<Candidate> { it.remaining == refund.amount }
                    .thenByDescending { key.isNotBlank() && Categorizer.merchantKey(it.tx.merchant) == key }
                    .thenByDescending { it.tx.time },
            )
            .toList()
    }

    /** Đơn có số tiền còn lại bằng đúng khoản cộng: lúc này app hỏi người dùng. */
    fun exactMatches(refund: TransactionEntity, txs: List<TransactionEntity>): List<Candidate> =
        candidates(refund, txs).filter { it.remaining == refund.amount }

    /** Khoản cộng chưa phân loại nhưng khớp số tiền một đơn trước đó. */
    fun needsAnswer(tx: TransactionEntity, txs: List<TransactionEntity>): Boolean =
        isCredit(tx) && tx.creditKind == null && exactMatches(tx, txs).isNotEmpty()

    data class Candidate(val tx: TransactionEntity, val remaining: Long)
}
