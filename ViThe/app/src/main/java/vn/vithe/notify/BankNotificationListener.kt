package vn.vithe.notify

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import vn.vithe.ViTheApp

/**
 * Nhận mọi thông báo trên máy (khi người dùng đã cấp quyền), nhưng chỉ xử lý
 * thông báo của app ngân hàng. Mọi dữ liệu chỉ lưu trên máy.
 */
class BankNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val notification = sbn.notification
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        // App email thường để tiêu đề thư ở EXTRA_TEXT và phần xem trước ở EXTRA_BIG_TEXT / EXTRA_TEXT_LINES
        val parts = listOfNotNull(
            extras.getCharSequence(Notification.EXTRA_TEXT),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n"),
        ).map { it.toString() }.filter { it.isNotBlank() }.distinct()
        val text = parts.filterNot { p -> parts.any { it != p && it.contains(p) } }.joinToString("\n")
        if (text.isBlank()) return

        val appName = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: Exception) {
            sbn.packageName
        }

        val repo = (application as ViTheApp).repository
        scope.launch { repo.ingestNotification(sbn.packageName, appName, title, text, sbn.postTime) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
