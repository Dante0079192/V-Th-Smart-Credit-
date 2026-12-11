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
import vn.vithe.domain.Billing
import vn.vithe.domain.CardStatus
import vn.vithe.ui.Format
import vn.vithe.ui.MainActivity
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object Reminders {
    private const val CHANNEL_ID = "payment_reminders"
    private const val WORK_NAME = "daily_payment_check"

    /** Nhắc vào các mốc còn 7, 3, 1 ngày và đúng ngày đến hạn. */
    private val REMIND_DAYS = setOf(7L, 3L, 1L, 0L)

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Nhắc thanh toán thẻ", NotificationManager.IMPORTANCE_HIGH)
            .apply { description = "Nhắc ngày sao kê và hạn thanh toán thẻ tín dụng" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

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

    @SuppressLint("MissingPermission") // đã kiểm tra quyền ngay bên dưới
    fun notify(context: Context, id: Int, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_card)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as ViTheApp).repository
        val today = LocalDate.now()
        val txs = repo.getTransactions()
        for (card in repo.getCards()) {
            val status = Billing.status(card, txs.filter { it.cardId == card.id }, today)
            val message = Reminders.messageFor(status, today) ?: continue
            Reminders.notify(applicationContext, card.id.toInt(), "${card.bank.label} · ${card.name} (${card.last4})", message)
        }
        return Result.success()
    }
}
