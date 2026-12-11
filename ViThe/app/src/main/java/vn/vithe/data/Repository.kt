package vn.vithe.data

import vn.vithe.parser.CustomRules
import vn.vithe.parser.NotificationParser
import vn.vithe.parser.ParsedTx

class Repository(
    private val dao: AppDao,
    /**
     * Gọi sau khi một giao dịch được tự ghi nhận từ thông báo ngân hàng.
     * `matches`: với khoản cộng chưa phân loại, các đơn trước đó có đúng số tiền này (cần hỏi người dùng).
     */
    private val onAutoRecorded: suspend (TransactionEntity, CardEntity?, List<TransactionEntity>) -> Unit = { _, _, _ -> },
) {

    val cards = dao.observeCards()
    val transactions = dao.observeTransactions()
    val logs = dao.observeLogs()

    suspend fun getCards() = dao.getCards()
    suspend fun getTransactions() = dao.getTransactions()

    suspend fun saveCard(card: CardEntity) = dao.upsertCard(card)
    suspend fun getCard(id: Long) = dao.getCard(id)
    suspend fun deleteCard(id: Long) = dao.deleteCard(id)

    suspend fun saveTx(tx: TransactionEntity) = dao.upsertTx(tx)
    /** Xoá giao dịch cùng khoản nợ / lần trả gắn với nó. */
    suspend fun deleteTx(id: Long) {
        dao.getDebtEntries().filter { it.txId == id }.forEach { dao.deleteDebtEntry(it.id) }
        dao.deleteTx(id)
    }

    /** Danh mục đã nhớ theo nơi giao dịch: merchantKey -> Category.name */
    suspend fun learnedCategories(): Map<String, String> = dao.getMerchantCategories().associate { it.merchantKey to it.category }

    // Sổ nợ
    val debtEntries = dao.observeDebtEntries()
    val debtAllocations = dao.observeDebtAllocations()

    suspend fun ledger() = vn.vithe.domain.Debts.ledger(dao.getDebtEntries(), dao.getDebtAllocations(), dao.getTransactions())

    /** Ghi nợ một giao dịch chi tiêu (null = toàn bộ số tiền). Đã ghi nợ thì cập nhật số tiền. */
    suspend fun chargeTx(txId: Long, amount: Long? = null) {
        val tx = dao.getTransactions().firstOrNull { it.id == txId && it.type == TxType.EXPENSE } ?: return
        val existing = dao.getDebtEntries().firstOrNull { it.kind == DebtKind.CHARGE && it.txId == txId }
        val value = (amount ?: tx.amount).coerceIn(1, tx.amount)
        dao.upsertDebtEntry((existing ?: DebtEntryEntity(kind = DebtKind.CHARGE, amount = value, time = tx.time, txId = txId)).copy(amount = value))
    }

    suspend fun chargeTxs(ids: Collection<Long>) = ids.forEach { chargeTx(it) }

    /** Bỏ ghi nợ: phần đã cấn của khoản này trở thành tiền trả trước. */
    suspend fun unchargeTx(txId: Long) {
        dao.getDebtEntries().filter { it.kind == DebtKind.CHARGE && it.txId == txId }.forEach { dao.deleteDebtEntry(it.id) }
    }

    suspend fun addManualCharge(amount: Long, time: Long, note: String) =
        dao.insertDebtEntry(DebtEntryEntity(kind = DebtKind.CHARGE, amount = amount, time = time, note = note))

    /** Lưu lần trả (mới hoặc sửa) và phần cấn trừ: chargeId -> số tiền. */
    suspend fun savePayment(payment: DebtEntryEntity, allocations: Map<Long, Long>) = dao.savePayment(payment, allocations)

    /** Lần trả gắn với một khoản tiền vào thẻ: đánh dấu khoản đó đã trả lời (vẫn là thanh toán / khoản khác). */
    suspend fun payFromCredit(creditTxId: Long, allocations: Map<Long, Long>) {
        val tx = dao.getTransactions().firstOrNull { it.id == creditTxId && it.type != TxType.EXPENSE } ?: return
        val existing = dao.getDebtEntries().firstOrNull { it.kind == DebtKind.PAYMENT && it.txId == creditTxId }
        val entry = (existing ?: DebtEntryEntity(kind = DebtKind.PAYMENT, amount = tx.amount, time = tx.time, txId = creditTxId))
            .copy(amount = tx.amount, time = tx.time)
        dao.savePayment(entry, allocations)
        if (tx.creditKind == null) classifyCredit(creditTxId, CreditKind.OTHER, null)
    }

    /** Bỏ gắn lần trả khỏi khoản tiền vào. */
    suspend fun unpayCredit(creditTxId: Long) {
        dao.getDebtEntries().filter { it.kind == DebtKind.PAYMENT && it.txId == creditTxId }.forEach { dao.deleteDebtEntry(it.id) }
    }

    suspend fun deleteDebtEntry(id: Long) = dao.deleteDebtEntry(id)

    /** Trả lời câu hỏi "hoàn hàng hay khoản khác" cho một khoản cộng. */
    suspend fun classifyCredit(txId: Long, kind: CreditKind, refundOf: Long?) {
        val tx = dao.getTransactions().firstOrNull { it.id == txId && it.type != TxType.EXPENSE } ?: return
        // "Khoản khác" với một khoản ghi là thanh toán: giữ là thanh toán, chỉ đánh dấu đã trả lời
        val type = if (kind == CreditKind.OTHER) tx.type else TxType.REFUND
        dao.upsertTx(tx.copy(type = type, creditKind = kind.name, refundOf = refundOf.takeIf { kind == CreditKind.MERCHANT_REFUND }))
    }

    suspend fun clearLogs() = dao.clearLogs()

    val notifications = dao.observeNotifications()
    suspend fun markNotificationRead(id: Long) = dao.markNotificationRead(id)
    suspend fun markAllNotificationsRead(kind: AppNotificationKind) = dao.markAllNotificationsRead(kind)
    suspend fun clearNotifications(kind: AppNotificationKind) = dao.clearNotifications(kind)

    /** Lưu vào lịch sử chuông. Nhắc lịch trùng nội dung trong ngày chỉ giữ một dòng vì bộ nhắc có thể chạy lại. */
    suspend fun addNotification(item: AppNotificationEntity) {
        val startOfDay = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (item.kind == AppNotificationKind.REMINDER && dao.countSameNotification(item.title, item.text, startOfDay) > 0) return
        dao.insertNotification(item)
        dao.pruneNotifications(item.time - NOTIFICATION_KEEP_MS)
    }

    val loungeVisits = dao.observeLoungeVisits()
    suspend fun addLoungeVisit(visit: LoungeVisitEntity) = dao.insertLoungeVisit(visit)
    suspend fun deleteLoungeVisit(id: Long) = dao.deleteLoungeVisit(id)

    val merchantCategories = dao.observeMerchantCategories()
    suspend fun setMerchantCategory(merchantKey: String, category: String) =
        dao.upsertMerchantCategory(MerchantCategoryEntity(merchantKey, category))

    val rules = dao.observeRules()
    suspend fun saveRule(rule: CustomRuleEntity) = dao.upsertRule(rule)
    suspend fun deleteRule(id: Long) = dao.deleteRule(id)

    /** Mẫu tự tạo đang bật áp dụng cho thông báo này: cùng tên gói app, hoặc email có chứa người gửi đã nhập. */
    private suspend fun rulesForSource(packageName: String, text: String): List<CustomRuleEntity> {
        val isEmail = packageName in Bank.EMAIL_APPS
        val lower = text.lowercase()
        return dao.enabledRules().filter { rule ->
            when (rule.sourceType) {
                RuleSource.APP -> rule.sourceValue == packageName
                RuleSource.EMAIL -> isEmail && rule.sourceValue.isNotBlank() && lower.contains(rule.sourceValue.lowercase())
            }
        }
    }

    /** Được gọi mỗi khi app ngân hàng hiện một thông báo. */
    suspend fun ingestNotification(packageName: String, appName: String, title: String, text: String, time: Long) {
        val full = listOf(title, text).filter { it.isNotBlank() }.joinToString(" - ")
        val isEmail = packageName in Bank.EMAIL_APPS
        val rules = rulesForSource(packageName, full)
        // Mẫu tự tạo khớp được thì dùng ngân hàng của mẫu đó
        val custom = rules.firstNotNullOfOrNull { rule -> CustomRules.parse(rule, full)?.let { rule to it } }
        val bank = custom?.first?.bank
            ?: (if (isEmail) Bank.detectEmail(full) else Bank.detect(packageName, appName))
            ?: rules.firstOrNull()?.bank
            ?: return

        // Một số app gửi lại cùng thông báo nhiều lần khi cập nhật
        if (dao.countRecentLogs(full, time - 2 * 60_000) > 0) return

        val logId = dao.insertLog(NotificationLogEntity(packageName = packageName, appName = appName, bank = bank, text = full, time = time))
        dao.pruneLogs()

        val parsed = custom?.second ?: NotificationParser.parse(full) ?: return
        val card = matchCard(dao.cardsByBank(bank), parsed)
        // Không khớp thẻ nào và không giống thẻ tín dụng -> có thể là tài khoản thanh toán, bỏ qua
        if (card == null && !parsed.isCreditCard) return

        // Thông báo phụ (VD "đủ điều kiện trả góp") và biến động số dư của cùng một lần quẹt: chỉ giữ một giao dịch
        val twin = card?.let { c ->
            dao.getTransactions().firstOrNull {
                it.cardId == c.id && it.amount == parsed.amount && it.type == parsed.type && kotlin.math.abs(it.time - time) <= TWIN_WINDOW_MS &&
                    (parsed.secondary || it.rawText?.let { raw -> NotificationParser.parse(raw)?.secondary } == true)
            }
        }
        if (twin != null) {
            // Giao dịch đã ghi từ thông báo phụ: thay bằng nội dung biến động số dư (nơi bán gọn hơn), giữ danh mục, sổ nợ...
            if (!parsed.secondary) dao.upsertTx(twin.copy(merchant = parsed.merchant ?: twin.merchant, rawText = full))
            dao.markLogSaved(logId, twin.id)
            return
        }

        val parsedTx = toTransaction(parsed, card, full, time, needsReview = card == null)
        // Cashback ngân hàng nhận ra được theo nội dung; khoản cộng khác để người dùng trả lời nếu khớp đơn nào
        val tx = if (parsedTx.type == TxType.REFUND && vn.vithe.domain.Refunds.looksLikeCashback(full)) {
            parsedTx.copy(creditKind = CreditKind.CASHBACK.name)
        } else parsedTx
        val txId = dao.upsertTx(tx)
        dao.markLogSaved(logId, txId)
        val saved = tx.copy(id = txId)
        val matches = if (vn.vithe.domain.Refunds.isCredit(saved) && saved.creditKind == null) {
            vn.vithe.domain.Refunds.exactMatches(saved, dao.getTransactions()).map { it.tx }
        } else emptyList()
        onAutoRecorded(saved, card, matches)
    }

    /** Người dùng chủ động tạo giao dịch từ một dòng nhật ký. */
    suspend fun createTxFromLog(log: NotificationLogEntity): Boolean {
        val parsed = dao.enabledRules().filter { it.bank == log.bank }.firstNotNullOfOrNull { CustomRules.parse(it, log.text) }
            ?: NotificationParser.parse(log.text) ?: return false
        val card = matchCard(dao.cardsByBank(log.bank), parsed)
        val txId = dao.upsertTx(toTransaction(parsed, card, log.text, log.time, needsReview = true))
        dao.markLogSaved(log.id, txId)
        return true
    }

    private fun matchCard(cards: List<CardEntity>, parsed: ParsedTx): CardEntity? = when {
        parsed.last4 != null -> cards.firstOrNull { it.last4 == parsed.last4 }
        cards.size == 1 && parsed.isCreditCard -> cards.first()
        else -> null
    }

    private fun toTransaction(parsed: ParsedTx, card: CardEntity?, raw: String, time: Long, needsReview: Boolean) =
        TransactionEntity(
            cardId = card?.id,
            amount = parsed.amount,
            type = parsed.type,
            merchant = parsed.merchant.orEmpty(),
            time = time,
            source = TxSource.NOTIFICATION,
            rawText = raw,
            needsReview = needsReview,
        )
}

/** Hai thông báo cùng thẻ, cùng số tiền cách nhau trong khoảng này coi là một lần quẹt (khi một bên là thông báo phụ). */
private const val TWIN_WINDOW_MS = 10L * 60 * 1000

private const val NOTIFICATION_KEEP_MS = 90L * 24 * 60 * 60 * 1000
