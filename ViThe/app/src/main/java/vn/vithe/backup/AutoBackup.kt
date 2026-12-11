package vn.vithe.backup

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import vn.vithe.ViTheApp
import vn.vithe.reminder.Reminders
import java.util.concurrent.TimeUnit

/** Tần suất sao lưu tự động. */
enum class BackupFrequency(val label: String, val days: Long) {
    OFF("Tắt", 0), DAILY("Hằng ngày", 1), WEEKLY("Hằng tuần", 7), MONTHLY("Hằng tháng", 30);

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: OFF
    }
}

/**
 * Sao lưu tự động: ghi đè file người dùng đã chọn (thường nằm trên Google Drive) theo tần suất đã chọn.
 * Dùng trình chọn file của hệ thống nên không cần đăng nhập Google trong app; Drive tự đồng bộ file lên mạng.
 */
object AutoBackup {
    private const val WORK = "auto_backup"
    private const val WORK_NOW = "auto_backup_now"

    /** Đặt lại lịch theo tần suất hiện tại. [replace] = true khi người dùng vừa đổi tần suất. */
    fun schedule(context: Context, frequency: BackupFrequency, replace: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (frequency == BackupFrequency.OFF) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(frequency.days, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .setInitialDelay(if (replace) frequency.days else 0, TimeUnit.DAYS)
            .build()
        wm.enqueueUniquePeriodicWork(
            WORK,
            if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NOW, androidx.work.ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<AutoBackupWorker>().build(),
        )
    }

    /** Thực hiện một lần sao lưu tự động. Trả về null nếu thành công, ngược lại là lý do lỗi. */
    suspend fun run(app: ViTheApp): String? {
        val prefs = app.prefs
        val uri = prefs.autoBackupUri.value?.let(Uri::parse) ?: return "Chưa chọn nơi lưu"
        val password = prefs.autoBackupPasswordBlob()?.let { SecretStore.decrypt(it) ?: return "Không đọc được mật khẩu đã lưu, hãy đặt lại" }
        return runCatching { app.backup.export(uri, password) }.fold(
            onSuccess = { null },
            onFailure = { e ->
                if (e is SecurityException) "Mất quyền ghi vào file, hãy chọn lại nơi lưu" else (e.message ?: "Lỗi không rõ")
            },
        )
    }
}

class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as ViTheApp
        val error = AutoBackup.run(app)
        app.prefs.setAutoBackupResult(System.currentTimeMillis(), error)
        if (error != null) {
            Reminders.notify(applicationContext, AUTO_BACKUP_ID, "Sao lưu tự động chưa thành công", "$error. Mở Cài đặt → Sao lưu dữ liệu để kiểm tra.")
            // Lỗi tạm (mạng, Drive bận) thì thử lại vài lần; lỗi quyền thì thôi
            return if (runAttemptCount < 3 && !error.startsWith("Mất quyền") && !error.startsWith("Chưa chọn")) Result.retry() else Result.success()
        }
        return Result.success()
    }

    private companion object { const val AUTO_BACKUP_ID = 4_000_001 }
}
