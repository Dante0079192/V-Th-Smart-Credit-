package vn.vithe.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import vn.vithe.ViTheApp
import vn.vithe.data.CardEntity
import vn.vithe.data.NotificationLogEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Billing
import vn.vithe.domain.CardStatus
import java.time.LocalDate

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as ViTheApp).repository
    private val prefs = (app as ViTheApp).prefs

    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val cards = repo.cards.state(emptyList())
    val transactions = repo.transactions.state(emptyList())
    val logs = repo.logs.state(emptyList())

    /** Thẻ sắp đến hạn và còn nợ lên đầu. */
    val statuses: StateFlow<List<CardStatus>> = combine(repo.cards, repo.transactions) { cards, txs ->
        val today = LocalDate.now()
        cards.map { card -> Billing.status(card, txs.filter { it.cardId == card.id }, today) }
            .sortedWith(compareBy<CardStatus> { it.isPaid }.thenBy { it.dueDate })
    }.state(emptyList())

    val reviewCount = repo.transactions.map { list -> list.count { it.needsReview } }.state(0)

    /** Thay ảnh thẻ thì xoá ảnh cũ khỏi bộ nhớ app. */
    fun saveCard(card: CardEntity, previousImage: String? = null) = viewModelScope.launch {
        repo.saveCard(card)
        if (previousImage != null && previousImage != card.imagePath) CardImages.delete(previousImage)
    }

    fun deleteCard(id: Long) = viewModelScope.launch {
        val image = repo.getCard(id)?.imagePath
        repo.deleteCard(id)
        CardImages.delete(image)
    }

    val loungeVisits = repo.loungeVisits.state(emptyList())
    fun addLoungeVisit(visit: vn.vithe.data.LoungeVisitEntity) = viewModelScope.launch { repo.addLoungeVisit(visit) }
    fun deleteLoungeVisit(id: Long) = viewModelScope.launch { repo.deleteLoungeVisit(id) }

    /** Danh mục đã nhớ theo nơi giao dịch: merchantKey -> Category.name */
    val learnedCategories = repo.merchantCategories.map { list -> list.associate { it.merchantKey to it.category } }.state(emptyMap())

    /**
     * Lưu giao dịch; nếu người dùng đổi danh mục và chọn "áp dụng cho nơi này" thì nhớ cho nơi giao dịch
     * và bỏ danh mục riêng của giao dịch để nó đi theo danh mục chung.
     */
    fun saveTx(tx: TransactionEntity, rememberForMerchant: Boolean) = viewModelScope.launch {
        val category = tx.category
        if (rememberForMerchant && category != null && tx.merchant.isNotBlank()) {
            repo.setMerchantCategory(vn.vithe.domain.Categorizer.merchantKey(tx.merchant), category)
            repo.saveTx(tx.copy(category = null))
        } else {
            repo.saveTx(tx)
        }
    }

    // Mẫu thông báo tự tạo
    val rules = repo.rules.state(emptyList())
    fun saveRule(rule: vn.vithe.data.CustomRuleEntity) = viewModelScope.launch { repo.saveRule(rule) }
    fun deleteRule(id: Long) = viewModelScope.launch { repo.deleteRule(id) }

    // Mục đang chọn ở khung bên phải trên màn hình rộng; giữ khi xoay / gập máy
    val selectedCardId = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)
    /** null = chưa chọn, 0 = đang thêm giao dịch mới. */
    val selectedTxId = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)

    // Chuông thông báo
    val notifications = repo.notifications.state(emptyList())
    fun markNotificationRead(id: Long) = viewModelScope.launch { repo.markNotificationRead(id) }
    fun markAllNotificationsRead(kind: vn.vithe.data.AppNotificationKind) = viewModelScope.launch { repo.markAllNotificationsRead(kind) }
    fun clearNotifications(kind: vn.vithe.data.AppNotificationKind) = viewModelScope.launch { repo.clearNotifications(kind) }

    /** Bộ lọc báo cáo, dùng chung cho mục Chi tiêu và Thẻ. */
    val reportFilter = kotlinx.coroutines.flow.MutableStateFlow(vn.vithe.domain.ReportFilter())

    /** Bộ lọc tab Sổ nợ (không dùng chiều tiền ra / vào). */
    val debtFilter = kotlinx.coroutines.flow.MutableStateFlow(vn.vithe.domain.TxFilter())

    /** Bộ lọc tab Giao dịch, giữ nguyên khi chuyển tab. */
    val txFilter = kotlinx.coroutines.flow.MutableStateFlow(vn.vithe.domain.TxFilter())

    // Bảo mật, sao lưu
    val backup = (app as ViTheApp).backup
    val cardView = prefs.cardView
    fun setCardView(v: String) = prefs.setCardView(v)
    val appLock = prefs.appLock
    val lockTimeoutSec = prefs.lockTimeoutSec
    val lastBackupAt = prefs.lastBackupAt
    fun setAppLock(on: Boolean) = prefs.setAppLock(on)
    fun setLockTimeoutSec(sec: Int) = prefs.setLockTimeoutSec(sec)

    // Cài đặt
    val notifyRecorded = prefs.notifyRecorded
    val renewalReminder = prefs.renewalReminder
    val renewalLeadDays = prefs.renewalLeadDays
    fun setNotifyRecorded(on: Boolean) = prefs.setNotifyRecorded(on)
    fun setRenewalReminder(on: Boolean) = prefs.setRenewalReminder(on)
    fun setRenewalLeadDays(days: Int) = prefs.setRenewalLeadDays(days)

    // Sao lưu tự động
    val autoBackupUri = prefs.autoBackupUri
    val autoBackupFrequency = prefs.autoBackupFrequency
    val autoBackupLast = prefs.autoBackupLast
    val autoBackupEncrypted = prefs.autoBackupEncrypted

    /** Lưu nơi sao lưu (đã được cấp quyền ghi lâu dài) và mật khẩu, rồi chạy thử ngay. */
    fun setAutoBackupTarget(uri: android.net.Uri, password: String?) {
        val ctx = getApplication<android.app.Application>()
        val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, flags) }
        // Bỏ quyền của file cũ nếu đổi nơi lưu
        prefs.autoBackupUri.value?.takeIf { it != uri.toString() }?.let { old ->
            runCatching { ctx.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(old), flags) }
        }
        prefs.setAutoBackupTarget(uri.toString(), password?.let { vn.vithe.backup.SecretStore.encrypt(it) })
        if (prefs.autoBackupFrequency.value == vn.vithe.backup.BackupFrequency.OFF) setAutoBackupFrequency(vn.vithe.backup.BackupFrequency.WEEKLY)
        vn.vithe.backup.AutoBackup.runNow(ctx)
    }

    fun setAutoBackupFrequency(f: vn.vithe.backup.BackupFrequency) {
        prefs.setAutoBackupFrequency(f)
        vn.vithe.backup.AutoBackup.schedule(getApplication(), f, replace = true)
    }

    fun runAutoBackupNow() = vn.vithe.backup.AutoBackup.runNow(getApplication())

    val nudge = prefs.nudge
    fun setNudge(on: Boolean) = prefs.setNudge(on)

    // Sổ nợ
    val debtorName = prefs.debtorName
    val askDebt = prefs.askDebt
    fun setDebtorName(name: String) = prefs.setDebtorName(name)
    fun setAskDebt(on: Boolean) = prefs.setAskDebt(on)
    val ledger: StateFlow<vn.vithe.domain.Debts.Ledger> = combine(repo.debtEntries, repo.debtAllocations, repo.transactions) { e, a, t ->
        vn.vithe.domain.Debts.ledger(e, a, t)
    }.state(vn.vithe.domain.Debts.Ledger(emptyList(), emptyList()))

    fun chargeTxs(ids: Collection<Long>) = viewModelScope.launch { repo.chargeTxs(ids) }
    fun unchargeTxs(ids: Collection<Long>) = viewModelScope.launch { ids.forEach { repo.unchargeTx(it) } }
    fun addManualCharge(amount: Long, time: Long, note: String) = viewModelScope.launch { repo.addManualCharge(amount, time, note) }
    fun savePayment(payment: vn.vithe.data.DebtEntryEntity, allocations: Map<Long, Long>) = viewModelScope.launch { repo.savePayment(payment, allocations) }
    fun deleteDebtEntry(id: Long) = viewModelScope.launch { repo.deleteDebtEntry(id) }

    /**
     * Lưu giao dịch kèm quyết định sổ nợ trong form: khoản chi ghi nợ bao nhiêu (null = không ghi nợ),
     * khoản tiền vào cấn trừ những khoản nào (null = không phải tiền trả nợ).
     */
    fun saveTxWithDebt(tx: TransactionEntity, rememberForMerchant: Boolean, charge: Long?, payment: Map<Long, Long>?) = viewModelScope.launch {
        // Đổi / xoá ảnh hoá đơn thì xoá file cũ
        if (tx.id != 0L) repo.getTransactions().firstOrNull { it.id == tx.id }?.receiptPath
            ?.takeIf { it != tx.receiptPath }?.let(ReceiptImages::delete)
        val category = tx.category
        val toSave = if (rememberForMerchant && category != null && tx.merchant.isNotBlank()) {
            repo.setMerchantCategory(vn.vithe.domain.Categorizer.merchantKey(tx.merchant), category)
            tx.copy(category = null)
        } else tx
        val saved = repo.saveTx(toSave)
        val id = if (tx.id != 0L) tx.id else saved
        if (tx.type == TxType.EXPENSE) {
            repo.unpayCredit(id)
            if (charge != null && charge > 0) repo.chargeTx(id, charge) else repo.unchargeTx(id)
        } else {
            repo.unchargeTx(id)
            if (payment != null) repo.payFromCredit(id, payment) else repo.unpayCredit(id)
        }
    }

    fun saveTx(tx: TransactionEntity) = viewModelScope.launch { repo.saveTx(tx) }

    /**
     * Đánh dấu kỳ góp [index] của khoản trả góp [tx] đã trả [amount]. Gắn với khoản tiền vào có sẵn [paymentTxId],
     * hoặc ghi một khoản thanh toán thẻ mới vào ngày [newPaymentTime] (dư nợ giảm theo khoản mới này).
     */
    fun markInstallmentPaid(tx: TransactionEntity, index: Int, amount: Long, paymentTxId: Long?, newPaymentTime: Long?) = viewModelScope.launch {
        val plan = vn.vithe.domain.InstallmentPlan.decode(tx.installment) ?: return@launch
        val payId = if (newPaymentTime != null) {
            repo.saveTx(
                TransactionEntity(
                    cardId = tx.cardId, amount = amount, type = TxType.PAYMENT, time = newPaymentTime,
                    merchant = "Trả kỳ góp ${index + 1} · ${tx.merchant.ifBlank { "trả góp" }}".take(60),
                    // Người dùng tự ghi: không hỏi lại là hoàn hàng hay trả nợ
                    creditKind = vn.vithe.data.CreditKind.OTHER.name,
                ),
            )
        } else paymentTxId
        repo.saveTx(tx.copy(installment = vn.vithe.domain.InstallmentPlan.encode(plan.withPaid(index, amount, payId))))
    }

    fun unmarkInstallmentPaid(tx: TransactionEntity, index: Int) = viewModelScope.launch {
        val plan = vn.vithe.domain.InstallmentPlan.decode(tx.installment) ?: return@launch
        repo.saveTx(tx.copy(installment = vn.vithe.domain.InstallmentPlan.encode(plan.withPaid(index, 0))))
    }

    /** Nhập các dòng sao kê đã chọn thành giao dịch của thẻ [cardId]. */
    fun importStatementLines(cardId: Long, lines: List<vn.vithe.domain.Statements.Line>) = viewModelScope.launch {
        val zone = java.time.ZoneId.systemDefault()
        lines.forEach { l ->
            repo.saveTx(
                TransactionEntity(
                    cardId = cardId, amount = l.amount, type = l.type, merchant = l.description.take(60),
                    time = l.date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
                    source = vn.vithe.data.TxSource.STATEMENT, note = "Từ sao kê",
                    // Khoản cộng từ sao kê coi như đã phân loại, không hỏi lại
                    creditKind = if (l.type == TxType.EXPENSE) null else vn.vithe.data.CreditKind.OTHER.name,
                )
            )
        }
    }

    /** Gắn hoá đơn vào giao dịch đã có: lưu ảnh, đặt tên nơi bán nếu đang trống, ghi chú lại nơi bán trên hoá đơn. */
    fun attachReceipt(tx: TransactionEntity, merchant: String, image: android.net.Uri?) = viewModelScope.launch {
        val m = merchant.trim()
        val note = if (tx.note.contains("Hoá đơn: $m")) tx.note else listOf(tx.note, "Hoá đơn: $m").filter { it.isNotBlank() }.joinToString("\n")
        val path = image?.let { ReceiptImages.import(getApplication(), it) }
        if (path != null) ReceiptImages.delete(tx.receiptPath)
        repo.saveTx(tx.copy(merchant = tx.merchant.ifBlank { m }, note = if (m.isBlank()) tx.note else note, receiptPath = path ?: tx.receiptPath))
    }

    /** Thêm giao dịch mới từ hoá đơn, kèm ảnh. */
    fun addReceiptTx(tx: TransactionEntity, image: android.net.Uri?) = viewModelScope.launch {
        val path = image?.let { ReceiptImages.import(getApplication(), it) }
        repo.saveTx(tx.copy(receiptPath = path))
    }

    /** Dung lượng ảnh hoá đơn (byte, số ảnh). Dọn luôn ảnh không còn gắn với giao dịch nào. */
    suspend fun receiptUsage(): Pair<Long, Int> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val used = repo.getTransactions().mapNotNull { it.receiptPath }.toSet()
        ReceiptImages.dir(getApplication()).listFiles().orEmpty().filter { it.absolutePath !in used && System.currentTimeMillis() - it.lastModified() > 86_400_000L }.forEach { it.delete() }
        ReceiptImages.usage(getApplication())
    }

    /** Xoá ảnh hoá đơn của các giao dịch cũ hơn [months] tháng (giữ giao dịch). Trả về số ảnh đã xoá. */
    suspend fun deleteOldReceipts(months: Long): Int {
        val before = java.time.LocalDate.now().minusMonths(months).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val old = repo.getTransactions().filter { it.receiptPath != null && it.time < before }
        old.forEach { ReceiptImages.delete(it.receiptPath); repo.saveTx(it.copy(receiptPath = null)) }
        return old.size
    }
    fun deleteTx(id: Long) = viewModelScope.launch { repo.deleteTx(id) }

    fun recordPayment(cardId: Long, amount: Long) = saveTx(
        TransactionEntity(cardId = cardId, amount = amount, type = TxType.PAYMENT, merchant = "Thanh toán dư nợ thẻ")
    )

    fun createFromLog(log: NotificationLogEntity, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        onResult(repo.createTxFromLog(log))
    }

    fun clearLogs() = viewModelScope.launch { repo.clearLogs() }
}
