package vn.vithe

import android.app.Application
import vn.vithe.backup.BackupManager
import vn.vithe.data.AppDatabase
import vn.vithe.data.AppNotificationEntity
import vn.vithe.data.AppNotificationKind
import vn.vithe.data.Prefs
import vn.vithe.data.Repository
import vn.vithe.reminder.Reminders
import vn.vithe.data.TxType
import vn.vithe.domain.Debts
import vn.vithe.domain.Refunds

class ViTheApp : Application() {
    lateinit var repository: Repository
        private set
    lateinit var prefs: Prefs
        private set
    lateinit var backup: BackupManager
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        backup = BackupManager(this, AppDatabase.get(this).dao(), prefs)
        repository = Repository(AppDatabase.get(this).dao()) { tx, card, matches ->
            val askDebt = prefs.askDebt.value
            val name = prefs.debtorName.value
            if (Refunds.isCredit(tx) && tx.creditKind == null) {
                val ledger = if (askDebt) repository.ledger() else null
                val debtMatches = ledger?.let { Debts.exactCharges(tx, it) }.orEmpty()
                val askPayment = ledger != null && Debts.shouldAskPayment(tx, ledger)
                if (matches.isNotEmpty() || debtMatches.isNotEmpty() || askPayment) {
                    // Khoản tiền vào cần trả lời: luôn hiện vì cần câu trả lời
                    val owed = ledger?.owed ?: 0
                    val (title, text) = Reminders.creditQuestionLines(tx, card, matches, debtMatches, askPayment, name, owed)
                    repository.addNotification(
                        AppNotificationEntity(kind = AppNotificationKind.TRANSACTION, title = title, text = text, time = tx.time, cardId = card?.id, txId = tx.id)
                    )
                    Reminders.notifyCreditQuestion(this, tx, card, matches, debtMatches, askPayment, name, owed)
                    return@Repository
                }
            }
            // Gợi ý thẻ lợi hơn cho lần sau (chỉ với khoản chi)
            val nudge = if (prefs.nudge.value && tx.type == TxType.EXPENSE && card != null) {
                runCatching {
                    val learned = repository.learnedCategories()
                    vn.vithe.domain.Plans.afterSwipe(tx, repository.getCards(), repository.getTransactions(), { vn.vithe.domain.Categorizer.of(it, learned) }, java.time.ZoneId.systemDefault())
                }.getOrNull()
            } else null
            // Lịch sử chuông luôn lưu, công tắc trong Cài đặt chỉ bật / tắt thông báo hệ thống
            val (title, text) = Reminders.recordedLines(tx, card, nudge)
            repository.addNotification(
                AppNotificationEntity(kind = AppNotificationKind.TRANSACTION, title = title, text = text, time = tx.time, cardId = card?.id, txId = tx.id)
            )
            // Khoản chi: thêm nút "Ghi nợ", nên vẫn hiện khi đã tắt báo ghi nhận
            val askCharge = askDebt && tx.type == TxType.EXPENSE && card != null
            if (prefs.notifyRecorded.value || askCharge) {
                Reminders.notifyRecorded(this, tx, card, chargeLabel = if (askCharge) "Ghi nợ $name" else null, nudge = nudge)
            }
        }
        Reminders.createChannel(this)
        Reminders.scheduleDaily(this)
        vn.vithe.backup.AutoBackup.schedule(this, prefs.autoBackupFrequency.value, replace = false)
    }
}
