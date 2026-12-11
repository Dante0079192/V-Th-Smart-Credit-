package vn.vithe.reminder

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import vn.vithe.R
import vn.vithe.ViTheApp
import vn.vithe.data.AppNotificationEntity
import vn.vithe.data.AppNotificationKind
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Billing
import vn.vithe.domain.Insights
import vn.vithe.domain.CardStatus
import vn.vithe.ui.Format
import vn.vithe.ui.MainActivity
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object Reminders {
    private const val CHANNEL_ID = "payment_reminders"
    private const val RECORDED_CHANNEL_ID = "recorded_transactions"
    const val RENEWAL_CHANNEL_ID = "card_renewal"

    /** Intent extra: mở màn hình sửa giao dịch này khi bấm thông báo. */
    const val EXTRA_OPEN_TX = "open_tx_id"
    private const val WORK_NAME = "daily_payment_check"

    /** Nhắc vào các mốc còn 7, 3, 1 ngày và đúng ngày đến hạn. */
    private val REMIND_DAYS = setOf(7L, 3L, 1L, 0L)

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Nhắc thanh toán thẻ", NotificationManager.IMPORTANCE_HIGH)
            .apply { description = "Nhắc ngày sao kê và hạn thanh toán thẻ tín dụng" }
        val recorded = NotificationChannel(RECORDED_CHANNEL_ID, "Giao dịch đã ghi nhận", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "Báo khi Ví Thẻ tự ghi nhận giao dịch từ thông báo ngân hàng" }
        val renewal = NotificationChannel(RENEWAL_CHANNEL_ID, "Gia hạn thẻ và phí thường niên", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "Nhắc thẻ sắp hết hạn và tháng thu phí thường niên" }
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannels(listOf(channel, recorded, renewal))
    }

    /** Tiêu đề và nội dung của thông báo "đã ghi nhận", dùng chung cho thông báo hệ thống và lịch sử chuông. */
    fun recordedLines(tx: TransactionEntity, card: CardEntity?, nudge: vn.vithe.domain.Plans.Nudge? = null): Pair<String, String> {
        val sign = if (tx.type == TxType.EXPENSE) "−" else "+"
        val base = listOfNotNull(
            card?.let { "${it.bank.label} · ${it.name} ·${it.last4}" } ?: "Chưa gán thẻ, bấm để chọn thẻ",
            tx.type.label,
            tx.merchant.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        val tip = nudge?.let { n ->
            "\n💡 Lần sau quẹt ${n.better.bank.short} ·${n.better.last4} được thêm ≈ ${Format.money(n.extra)}" +
                if (n.waivesFee) " (gồm phí thường niên được miễn)" else ""
        }.orEmpty()
        return "Đã ghi nhận $sign${Format.money(tx.amount)}" to base + tip
    }

    /** Bấm để mở giao dịch và sửa nếu đọc sai. [chargeLabel] khác null thì thêm nút ghi nợ (VD "Ghi nợ Vợ"). */
    fun notifyRecorded(context: Context, tx: TransactionEntity, card: CardEntity?, chargeLabel: String? = null, nudge: vn.vithe.domain.Plans.Nudge? = null) {
        val (title, text) = recordedLines(tx, card, nudge)
        val id = recordedId(tx.id)
        val actions = listOfNotNull(chargeLabel?.let { NotificationCompat.Action(0, it, DebtActionReceiver.charge(context, id, tx.id)) })
        notify(context, id, title, text, RECORDED_CHANNEL_ID, openTxId = tx.id, actions = actions)
    }

    fun recordedId(txId: Long) = RECORDED_ID_BASE + txId.toInt()

    /**
     * Câu hỏi cho khoản tiền vào chưa phân loại: khớp số tiền một đơn trước đó ([matches], có thể là hoàn hàng),
     * khớp một khoản nợ ([debtMatches], có thể là người kia trả), hoặc là thanh toán thẻ trong lúc người kia còn nợ ([askPayment]).
     */
    fun creditQuestionLines(
        tx: TransactionEntity,
        card: CardEntity?,
        matches: List<TransactionEntity>,
        debtMatches: List<vn.vithe.domain.Debts.Charge> = emptyList(),
        askPayment: Boolean = false,
        name: String = "Vợ",
        owed: Long = 0,
    ): Pair<String, String> {
        val amount = "+${Format.money(tx.amount)}"
        val other = if (tx.type == TxType.PAYMENT) "thanh toán thẻ" else "khoản khác"
        val cardLine = card?.let { "${it.name} ·${it.last4}" }
        val orderLine = matches.firstOrNull()?.let { first ->
            val order = "${first.merchant.ifBlank { "khoản chi" }} ${Format.dayMonth(first.time)}"
            if (matches.size == 1) "Khớp đơn $order" else "Khớp ${matches.size} đơn, gần nhất là $order"
        }
        val debtLine = debtMatches.firstOrNull()?.let { c ->
            val which = "${c.label} ${Format.dayMonth(c.time)}"
            if (debtMatches.size == 1) "Khớp khoản $name nợ: $which" else "Khớp ${debtMatches.size} khoản $name nợ, gần nhất là $which"
        }
        val title = when {
            orderLine != null && debtLine != null -> "Khoản cộng $amount: hoàn đơn, $name trả nợ hay $other?"
            orderLine != null -> "Khoản cộng $amount: hoàn hàng hay $other?"
            debtLine != null -> "Khoản cộng $amount: có phải $name trả nợ?"
            else -> "Thanh toán $amount: có phải tiền $name trả nợ?"
        }
        val hint = when {
            orderLine != null && debtLine != null -> "Hoàn đơn thì đơn được huỷ và $name không còn nợ khoản đó. $name trả thì đơn vẫn tính, chỉ cấn trừ nợ."
            orderLine != null -> "Nếu là hoàn hàng, cashback của đơn đó sẽ được trừ đúng."
            debtLine != null -> null
            askPayment -> "$name đang nợ ${Format.money(owed)}. Bấm để chọn các khoản cấn trừ."
            else -> null
        }
        return title to listOfNotNull(cardLine, orderLine, debtLine, hint).joinToString(" · ")
    }

    /** Thông báo hỏi, có nút trả lời ngay. Nhiều khả năng thì bấm để mở app chọn. */
    fun notifyCreditQuestion(
        context: Context,
        tx: TransactionEntity,
        card: CardEntity?,
        matches: List<TransactionEntity>,
        debtMatches: List<vn.vithe.domain.Debts.Charge> = emptyList(),
        askPayment: Boolean = false,
        name: String = "Vợ",
        owed: Long = 0,
    ) {
        val (title, text) = creditQuestionLines(tx, card, matches, debtMatches, askPayment, name, owed)
        val id = questionId(tx.id)
        val actions = buildList {
            if (matches.size == 1) {
                add(NotificationCompat.Action(0, "Hoàn đơn này", CreditActionReceiver.intent(context, id, tx.id, matches.first().id)))
            }
            if (debtMatches.size == 1) {
                add(NotificationCompat.Action(0, "$name trả khoản này", DebtActionReceiver.pay(context, id, tx.id, debtMatches.first().entry.id)))
            } else if (askPayment && matches.isEmpty() && debtMatches.isEmpty()) {
                add(NotificationCompat.Action(0, "Chọn khoản", openIntent(context, id, tx.id)))
            }
            val other = when {
                matches.isEmpty() && debtMatches.isEmpty() -> "Không, tôi tự trả"
                tx.type == TxType.PAYMENT -> "Là thanh toán"
                else -> "Khoản khác"
            }
            add(NotificationCompat.Action(0, other, CreditActionReceiver.intent(context, id, tx.id, null)))
        }
        notify(context, id, title, text, RECORDED_CHANNEL_ID, openTxId = tx.id, actions = actions)
    }

    fun questionId(txId: Long) = QUESTION_ID_BASE + txId.toInt()

    private const val QUESTION_ID_BASE = 3_000_000
    private const val RECORDED_ID_BASE = 1_000_000
    const val RENEWAL_ID_BASE = 2_000_000

    /** Kiểm tra mỗi ngày lúc khoảng 8:30 sáng. */
    fun scheduleDaily(context: Context) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(8, 30)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next))
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<ReminderWorker>().build())
    }

    fun messageFor(status: CardStatus, today: LocalDate): String? {
        val due = Format.money(status.amountDue)
        val dueDate = Format.date(status.dueDate)
        return when {
            status.isPaid -> null
            today == status.lastStatementDate -> "Đã chốt sao kê: $due. Hạn thanh toán $dueDate."
            status.daysUntilDue in REMIND_DAYS ->
                if (status.daysUntilDue == 0L) "Hôm nay là hạn thanh toán $due!"
                else "Còn ${status.daysUntilDue} ngày đến hạn thanh toán $due ($dueDate)."
            status.daysUntilDue < 0 -> "Đã quá hạn ${-status.daysUntilDue} ngày, còn nợ $due. Hãy thanh toán sớm để tránh phí phạt."
            else -> null
        }
    }

    /** Mở app, và mở giao dịch [txId] nếu có. */
    fun openIntent(context: Context, requestCode: Int, txId: Long?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply { txId?.let { putExtra(EXTRA_OPEN_TX, it) } }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    @SuppressLint("MissingPermission") // đã kiểm tra quyền ngay bên dưới
    fun notify(
        context: Context,
        id: Int,
        title: String,
        text: String,
        channel: String = CHANNEL_ID,
        openTxId: Long? = null,
        actions: List<NotificationCompat.Action> = emptyList(),
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val open = openIntent(context, id, openTxId)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_card)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (channel == CHANNEL_ID) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .setAutoCancel(true)
            .apply { actions.forEach { addAction(it) } }
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as ViTheApp
        val repo = app.repository
        val today = LocalDate.now()
        val txs = repo.getTransactions()
        for (card in repo.getCards()) {
            val status = Billing.status(card, txs.filter { it.cardId == card.id }, today)
            val message = Reminders.messageFor(status, today) ?: continue
            val title = "${card.bank.label} · ${card.name} (${card.last4})"
            Reminders.notify(applicationContext, card.id.toInt(), title, message)
            repo.addNotification(AppNotificationEntity(kind = AppNotificationKind.REMINDER, title = title, text = message, time = System.currentTimeMillis(), cardId = card.id))
        }
        if (app.prefs.renewalReminder.value) {
            for (card in repo.getCards()) {
                val messages = Insights.renewalMessages(card, today, app.prefs.renewalLeadDays.value, Format::money)
                if (messages.isEmpty()) continue
                val title = "${card.bank.label} · ${card.name} (${card.last4})"
                val text = messages.joinToString("\n")
                Reminders.notify(applicationContext, Reminders.RENEWAL_ID_BASE + card.id.toInt(), title, text, channel = Reminders.RENEWAL_CHANNEL_ID)
                repo.addNotification(AppNotificationEntity(kind = AppNotificationKind.REMINDER, title = title, text = text, time = System.currentTimeMillis(), cardId = card.id))
            }
        }
        return Result.success()
    }
}
