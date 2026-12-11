package vn.vithe.reminder

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import vn.vithe.ViTheApp
import vn.vithe.data.CreditKind

/** Nút trên thông báo hỏi khoản cộng: "Hoàn đơn này" (ghép vào đơn gốc) hoặc "Khoản khác". */
class CreditActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val txId = intent.getLongExtra(EXTRA_TX, 0L).takeIf { it != 0L } ?: return
        val refundOf = intent.getLongExtra(EXTRA_REFUND_OF, 0L).takeIf { it != 0L }
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION, 0)
        val pending = goAsync()
        val repo = (context.applicationContext as ViTheApp).repository
        CoroutineScope(Dispatchers.IO).launch {
            try {
                repo.classifyCredit(txId, if (refundOf != null) CreditKind.MERCHANT_REFUND else CreditKind.OTHER, refundOf)
                NotificationManagerCompat.from(context).cancel(notificationId)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val EXTRA_TX = "tx"
        private const val EXTRA_REFUND_OF = "refund_of"
        private const val EXTRA_NOTIFICATION = "notification"

        fun intent(context: Context, notificationId: Int, txId: Long, refundOf: Long?): PendingIntent {
            val i = Intent(context, CreditActionReceiver::class.java)
                .putExtra(EXTRA_TX, txId)
                .putExtra(EXTRA_REFUND_OF, refundOf ?: 0L)
                .putExtra(EXTRA_NOTIFICATION, notificationId)
            // Mỗi nút một request code riêng để hai PendingIntent không đè nhau
            val code = notificationId * 2 + if (refundOf != null) 1 else 0
            return PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
