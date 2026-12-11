package vn.vithe.data

import vn.vithe.parser.NotificationParser
import vn.vithe.parser.ParsedTx

class Repository(private val dao: AppDao) {

    val cards = dao.observeCards()
    val transactions = dao.observeTransactions()
    val logs = dao.observeLogs()

    suspend fun getCards() = dao.getCards()
    suspend fun getTransactions() = dao.getTransactions()

    suspend fun saveCard(card: CardEntity) = dao.upsertCard(card)
    suspend fun deleteCard(id: Long) = dao.deleteCard(id)

    suspend fun saveTx(tx: TransactionEntity) = dao.upsertTx(tx)
    suspend fun deleteTx(id: Long) = dao.deleteTx(id)

    suspend fun clearLogs() = dao.clearLogs()

    /** Được gọi mỗi khi app ngân hàng hiện một thông báo. */
    suspend fun ingestNotification(packageName: String, appName: String, title: String, text: String, time: Long) {
        val bank = Bank.detect(packageName, appName) ?: return
        val full = listOf(title, text).filter { it.isNotBlank() }.joinToString(" - ")

        // Một số app gửi lại cùng thông báo nhiều lần khi cập nhật
        if (dao.countRecentLogs(full, time - 2 * 60_000) > 0) return

        val logId = dao.insertLog(NotificationLogEntity(packageName = packageName, appName = appName, bank = bank, text = full, time = time))
        dao.pruneLogs()

        val parsed = NotificationParser.parse(full) ?: return
        val card = matchCard(dao.cardsByBank(bank), parsed)
        // Không khớp thẻ nào và không giống thẻ tín dụng -> có thể là tài khoản thanh toán, bỏ qua
        if (card == null && !parsed.isCreditCard) return

        val txId = dao.upsertTx(toTransaction(parsed, card, full, time, needsReview = card == null))
        dao.markLogSaved(logId, txId)
    }

    /** Người dùng chủ động tạo giao dịch từ một dòng nhật ký. */
    suspend fun createTxFromLog(log: NotificationLogEntity): Boolean {
        val parsed = NotificationParser.parse(log.text) ?: return false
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
