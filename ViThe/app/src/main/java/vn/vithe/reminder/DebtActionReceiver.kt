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

/** Nút sổ nợ trên thông báo: "Ghi nợ Vợ" ở khoản chi, "Vợ trả khoản này" ở khoản tiền vào. */
class DebtActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val txId = intent.getLongExtra(EXTRA_TX, 0L).takeIf { it != 0L } ?: return
        val chargeId = intent.getLongExtra(EXTRA_CHARGE, 0L).takeIf { it != 0L }
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION, 0)
        val pending = goAsync()
        val repo = (context.applicationContext as ViTheApp).repository
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_CHARGE -> repo.chargeTx(txId)
                    ACTION_PAY -> {
                        val charge = chargeId?.let { id -> repo.ledger().charges.firstOrNull { it.entry.id == id } }
                        val credit = repo.getTransactions().firstOrNull { it.id == txId }
                        if (charge != null && credit != null) {
                            repo.payFromCredit(txId, vn.vithe.domain.Debts.allocate(credit.amount, listOf(charge)))
                        }
                    }
                }
                NotificationManagerCompat.from(context).cancel(notificationId)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_CHARGE = "vn.vithe.debt.CHARGE"
        private const val ACTION_PAY = "vn.vithe.debt.PAY"
        private const val EXTRA_TX = "tx"
        private const val EXTRA_CHARGE = "charge"
        private const val EXTRA_NOTIFICATION = "notification"

        fun charge(context: Context, notificationId: Int, txId: Long): PendingIntent =
            build(context, ACTION_CHARGE, notificationId, txId, null, 0)

        fun pay(context: Context, notificationId: Int, creditTxId: Long, chargeId: Long): PendingIntent =
            build(context, ACTION_PAY, notificationId, creditTxId, chargeId, 1)

        private fun build(context: Context, action: String, notificationId: Int, txId: Long, chargeId: Long?, slot: Int): PendingIntent {
            val i = Intent(context, DebtActionReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_TX, txId)
                .putExtra(EXTRA_CHARGE, chargeId ?: 0L)
                .putExtra(EXTRA_NOTIFICATION, notificationId)
            // Khác request code với nút của CreditActionReceiver trên cùng thông báo
            return PendingIntent.getBroadcast(context, notificationId * 4 + 2 + slot, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
