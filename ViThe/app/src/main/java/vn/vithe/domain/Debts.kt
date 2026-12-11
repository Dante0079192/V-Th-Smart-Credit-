package vn.vithe.domain

import vn.vithe.data.DebtAllocationEntity
import vn.vithe.data.DebtEntryEntity
import vn.vithe.data.DebtKind
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType

/**
 * Sổ nợ: người dùng chung thẻ quẹt, sau đó chuyển khoản trả lại. Không đụng tới dư nợ thẻ hay ưu đãi.
 *
 * Khoản nợ gắn với giao dịch thì không vượt quá số còn lại của đơn sau khi hoàn hàng / huỷ đơn:
 * đơn bị huỷ thì khoản nợ tự giảm. Giao dịch đã xoá thì khoản nợ không còn được tính.
 */
object Debts {

    /** [paid] gồm cả [autoPaid]: phần tự cấn từ tiền đã trả dư (trả trước, hoặc khoản đã cấn bị hoàn hàng). */
    data class Charge(val entry: DebtEntryEntity, val tx: TransactionEntity?, val amount: Long, val paid: Long, val autoPaid: Long = 0) {
        val remaining: Long get() = (amount - paid).coerceAtLeast(0)
        val settled: Boolean get() = remaining == 0L
        val label: String get() = tx?.merchant?.ifBlank { null } ?: entry.note.ifBlank { "Khoản nợ" }
        val time: Long get() = tx?.time ?: entry.time
    }

    /**
     * [allocations]: các khoản người dùng chọn cấn. [auto]: phần tiền dư tự cấn vào khoản nợ còn mở (id khoản nợ → số tiền).
     * [free]: tiền chưa dùng trước khi tự cấn = chưa chọn cấn + phần đã cấn nhưng khoản nợ giảm do hoàn hàng / bị xoá.
     */
    data class Payment(
        val entry: DebtEntryEntity,
        val allocations: List<DebtAllocationEntity>,
        val auto: Map<Long, Long> = emptyMap(),
        val free: Long = (entry.amount - allocations.sumOf { it.amount }).coerceAtLeast(0),
    ) {
        val allocated: Long get() = allocations.sumOf { it.amount }
        /** Còn dư sau khi đã tự cấn hết các khoản nợ đang mở. */
        val unallocated: Long get() = (free - auto.values.sum()).coerceAtLeast(0)
    }

    data class Ledger(val charges: List<Charge>, val payments: List<Payment>) {
        val open: List<Charge> get() = charges.filter { !it.settled }.sortedBy { it.time }
        val totalCharged: Long get() = charges.sumOf { it.amount }
        val totalPaid: Long get() = payments.sumOf { it.entry.amount }
        /** Đã trả nhưng chưa chọn cấn khoản nào (trả trước). */
        val unallocated: Long get() = payments.sumOf { it.unallocated }
        /** Số còn nợ: tổng khoản nợ trừ tổng đã trả, kể cả phần trả trước chưa cấn. */
        val owed: Long get() = totalCharged - totalPaid
        val isEmpty: Boolean get() = charges.isEmpty() && payments.isEmpty()

        fun chargeOfTx(txId: Long): Charge? = charges.firstOrNull { it.entry.txId == txId }
        fun paymentOfTx(txId: Long): Payment? = payments.firstOrNull { it.entry.txId == txId }
    }

    fun ledger(entries: List<DebtEntryEntity>, allocations: List<DebtAllocationEntity>, txs: List<TransactionEntity>): Ledger {
        val byId = Refunds.netted(txs).associateBy { it.id }
        val allTx = txs.associateBy { it.id }
        val chargeEntries = entries.filter { it.kind == DebtKind.CHARGE }.mapNotNull { e ->
            val txId = e.txId
            if (txId != null && txId !in allTx) return@mapNotNull null
            // Đơn đã hoàn hết thì netted bỏ ra: khoản nợ về 0
            val cap = if (txId == null) e.amount else byId[txId]?.amount ?: 0
            Triple(e, allTx[txId], minOf(e.amount, cap))
        }
        val paymentEntries = entries.filter { it.kind == DebtKind.PAYMENT }
        val paymentTime = paymentEntries.associate { it.id to it.time }
        val chargeIds = chargeEntries.map { it.first.id }.toSet()

        // Phần đã chọn cấn vượt quá số nợ hiện tại (đơn bị hoàn hàng sau khi đã trả) hoặc khoản nợ đã xoá: trả lại thành tiền dư
        val freed = HashMap<Long, Long>()
        val manual = chargeEntries.associate { (e, _, amount) ->
            var room = amount
            var taken = 0L
            allocations.filter { it.chargeId == e.id }.sortedBy { paymentTime[it.paymentId] ?: 0 }.forEach { a ->
                val t = minOf(room, a.amount)
                room -= t
                taken += t
                if (a.amount > t) freed[a.paymentId] = (freed[a.paymentId] ?: 0) + a.amount - t
            }
            e.id to taken
        }
        allocations.filter { it.chargeId !in chargeIds }.forEach { a -> freed[a.paymentId] = (freed[a.paymentId] ?: 0) + a.amount }

        // Tiền dư của các lần trả (cũ trước) tự cấn vào khoản nợ còn mở (cũ trước), không phân biệt thẻ
        val allocByPayment = allocations.groupBy { it.paymentId }
        val free = paymentEntries.associate { p ->
            p.id to ((p.amount - allocByPayment[p.id].orEmpty().sumOf { it.amount }).coerceAtLeast(0) + (freed[p.id] ?: 0))
        }
        val remaining = chargeEntries.sortedBy { it.second?.time ?: it.first.time }
            .associate { (e, _, amount) -> e.id to (amount - (manual[e.id] ?: 0)).coerceAtLeast(0) }.toMutableMap()
        val auto = HashMap<Long, MutableMap<Long, Long>>()   // payment → (charge → số tiền)
        val autoPaid = HashMap<Long, Long>()
        for (p in paymentEntries.sortedBy { it.time }) {
            var left = free[p.id] ?: 0
            for ((chargeId, need) in remaining) {
                if (left <= 0) break
                if (need <= 0) continue
                val t = minOf(left, need)
                remaining[chargeId] = need - t
                left -= t
                auto.getOrPut(p.id) { LinkedHashMap() }[chargeId] = t
                autoPaid[chargeId] = (autoPaid[chargeId] ?: 0) + t
            }
        }
        val charges = chargeEntries.map { (e, tx, amount) ->
            val a = autoPaid[e.id] ?: 0
            Charge(e, tx, amount, (manual[e.id] ?: 0) + a, a)
        }
        val payments = paymentEntries.map { Payment(it, allocByPayment[it.id].orEmpty(), auto[it.id].orEmpty(), free[it.id] ?: 0) }
        return Ledger(charges, payments)
    }

    /** Khoản nợ chưa trả có số còn lại bằng đúng khoản tiền vào. */
    fun exactCharges(credit: TransactionEntity, ledger: Ledger): List<Charge> =
        if (credit.amount <= 0) emptyList()
        else ledger.open.filter { it.remaining == credit.amount && it.time <= credit.time && onCard(it, credit.cardId) }

    /** Khoản nợ quẹt bằng thẻ này. Tiền trả vào thẻ nào thì cấn khoản của thẻ đó. */
    fun onCard(c: Charge, cardId: Long?): Boolean = cardId != null && c.tx?.cardId == cardId

    /**
     * Khoản tiền vào chưa trả lời cần hỏi trong app: chỉ khi khớp đúng số tiền một khoản nợ có trước nó.
     * Thanh toán thẻ khác số tiền chỉ được hỏi một lần qua thông báo lúc ghi nhận ([shouldAskPayment]),
     * để các lần thanh toán cũ không dồn thành danh sách cần trả lời.
     */
    fun needsAnswer(tx: TransactionEntity, ledger: Ledger, @Suppress("UNUSED_PARAMETER") now: Long = 0): Boolean {
        if (!Refunds.isCredit(tx) || tx.creditKind != null || ledger.paymentOfTx(tx.id) != null) return false
        return exactCharges(tx, ledger).isNotEmpty()
    }

    /** Thanh toán thẻ vừa ghi nhận trong lúc còn khoản nợ có trước nó: hỏi qua thông báo. */
    fun shouldAskPayment(tx: TransactionEntity, ledger: Ledger): Boolean =
        tx.type == TxType.PAYMENT && tx.creditKind == null && ledger.open.any { it.time <= tx.time && onCard(it, tx.cardId) }

    /**
     * Chia số tiền trả vào các khoản đã chọn theo đúng thứ tự chọn: khoản trước trả đủ, khoản cuối có thể trả một phần.
     * Phần còn dư không cấn vào đâu (trả trước).
     */
    fun allocate(amount: Long, picked: List<Charge>): Map<Long, Long> {
        var left = amount
        val out = LinkedHashMap<Long, Long>()
        for (c in picked) {
            if (left <= 0) break
            val take = minOf(left, c.remaining)
            if (take > 0) out[c.entry.id] = take
            left -= take
        }
        return out
    }

    /** Bảng kê để gửi qua Zalo / tin nhắn. */
    fun statement(
        ledger: Ledger,
        name: String,
        money: (Long) -> String,
        date: (Long) -> String,
        card: (Charge) -> String? = { null },
        /** Chỉ các khoản này (VD đã lên sao kê), null = mọi khoản chưa trả. */
        only: List<Charge>? = null,
        title: String? = null,
    ): String = buildString {
        val list = only ?: ledger.open
        appendLine(title ?: "$name còn nợ ${money(if (only == null) ledger.owed.coerceAtLeast(0) else list.sumOf { it.remaining })}")
        appendStatement(list, money, date, card)
        if (only == null && ledger.unallocated > 0) appendLine("Đã trả trước ${money(ledger.unallocated)}, chưa cấn khoản nào.")
    }.trimEnd()

    private fun StringBuilder.appendStatement(list: List<Charge>, money: (Long) -> String, date: (Long) -> String, card: (Charge) -> String?) {
        list.groupBy(card).forEach { (label, items) ->
            if (label != null) appendLine("$label: ${money(items.sumOf { it.remaining })}")
            items.forEach { c ->
                val part = if (c.paid > 0) " (còn ${money(c.remaining)})" else ""
                appendLine("• ${date(c.time)} ${c.label}: ${money(c.amount)}$part")
            }
        }
    }


    /** Chi tiêu chia theo người: phần ghi nợ là của người kia, còn lại là của bạn. */
    data class Split(val total: Long, val theirs: Long) {
        val mine: Long get() = (total - theirs).coerceAtLeast(0)
        val theirShare: Float get() = if (total > 0) theirs.toFloat() / total else 0f
    }

    /** [spend]: các khoản chi đã trừ hoàn hàng trong kỳ đang xem. Trả về tổng và theo từng thẻ. */
    fun split(spend: List<TransactionEntity>, ledger: Ledger): Pair<Split, Map<Long, Split>> {
        val expenses = spend.filter { it.type == TxType.EXPENSE }
        fun theirs(tx: TransactionEntity) = ledger.chargeOfTx(tx.id)?.amount?.coerceAtMost(tx.amount) ?: 0
        val total = Split(expenses.sumOf { it.amount }, expenses.sumOf(::theirs))
        val byCard = expenses.filter { it.cardId != null }.groupBy { it.cardId!! }
            .mapValues { (_, l) -> Split(l.sumOf { it.amount }, l.sumOf(::theirs)) }
        return total to byCard
    }
}
