package vn.vithe.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Tuỳ chọn trong tab Cài đặt, lưu trong SharedPreferences. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _notifyRecorded = MutableStateFlow(sp.getBoolean(KEY_NOTIFY_RECORDED, true))
    /** Báo khi app tự ghi nhận một giao dịch từ thông báo ngân hàng. */
    val notifyRecorded: StateFlow<Boolean> = _notifyRecorded.asStateFlow()

    private val _renewalReminder = MutableStateFlow(sp.getBoolean(KEY_RENEWAL, true))
    /** Nhắc thẻ sắp hết hạn và tháng thu phí thường niên. */
    val renewalReminder: StateFlow<Boolean> = _renewalReminder.asStateFlow()

    private val _renewalLeadDays = MutableStateFlow(sp.getInt(KEY_RENEWAL_DAYS, 30))
    /** Nhắc trước bao nhiêu ngày (30 / 15 / 7). */
    val renewalLeadDays: StateFlow<Int> = _renewalLeadDays.asStateFlow()

    private val _appLock = MutableStateFlow(sp.getBoolean(KEY_APP_LOCK, false))
    /** Khoá app bằng vân tay / khuôn mặt / mã PIN của máy. */
    val appLock: StateFlow<Boolean> = _appLock.asStateFlow()

    private val _lockTimeoutSec = MutableStateFlow(sp.getInt(KEY_LOCK_TIMEOUT, 60))
    /** Rời app quá số giây này thì khoá lại (0 = khoá ngay). */
    val lockTimeoutSec: StateFlow<Int> = _lockTimeoutSec.asStateFlow()

    private val _lastBackupAt = MutableStateFlow(sp.getLong(KEY_LAST_BACKUP, 0L))
    /** Thời điểm sao lưu thành công gần nhất (0 = chưa từng). */
    val lastBackupAt: StateFlow<Long> = _lastBackupAt.asStateFlow()

    private val _debtorName = MutableStateFlow(sp.getString(KEY_DEBTOR, null) ?: "Vợ")
    /** Tên người dùng chung thẻ, hiện trong sổ nợ ("Ghi nợ Vợ"). */
    val debtorName: StateFlow<String> = _debtorName.asStateFlow()

    private val _askDebt = MutableStateFlow(sp.getBoolean(KEY_ASK_DEBT, true))
    /** Thêm nút "Ghi nợ" vào thông báo mỗi khoản chi, hỏi cấn trừ khi có tiền thanh toán vào thẻ. */
    val askDebt: StateFlow<Boolean> = _askDebt.asStateFlow()

    private val _nudge = MutableStateFlow(sp.getBoolean(KEY_NUDGE, true))
    /** Sau khi quẹt, gợi ý thẻ khác nếu được nhiều ưu đãi hơn. */
    val nudge: StateFlow<Boolean> = _nudge.asStateFlow()

    private val _cardView = MutableStateFlow(sp.getString(KEY_CARD_VIEW, null) ?: "LIST")
    /** Kiểu hiển thị tab Thẻ: LIST / CAROUSEL / STACK. */
    val cardView: StateFlow<String> = _cardView.asStateFlow()

    fun setCardView(v: String) {
        sp.edit().putString(KEY_CARD_VIEW, v).apply()
        _cardView.value = v
    }

    fun setNudge(on: Boolean) {
        sp.edit().putBoolean(KEY_NUDGE, on).apply()
        _nudge.value = on
    }

    fun setDebtorName(name: String) {
        val v = name.trim().ifBlank { "Vợ" }
        sp.edit().putString(KEY_DEBTOR, v).apply()
        _debtorName.value = v
    }

    fun setAskDebt(on: Boolean) {
        sp.edit().putBoolean(KEY_ASK_DEBT, on).apply()
        _askDebt.value = on
    }

    // Sao lưu tự động: không đưa vào file sao lưu vì gắn với máy này
    private val _autoBackupUri = MutableStateFlow(sp.getString(KEY_AUTO_URI, null))
    /** File đích (thường trên Google Drive) đã được cấp quyền ghi lâu dài. */
    val autoBackupUri: StateFlow<String?> = _autoBackupUri.asStateFlow()

    private val _autoBackupFrequency = MutableStateFlow(vn.vithe.backup.BackupFrequency.of(sp.getString(KEY_AUTO_FREQ, null)))
    val autoBackupFrequency: StateFlow<vn.vithe.backup.BackupFrequency> = _autoBackupFrequency.asStateFlow()

    private val _autoBackupLast = MutableStateFlow(sp.getLong(KEY_AUTO_LAST, 0L) to sp.getString(KEY_AUTO_ERROR, null))
    /** Lần chạy gần nhất (thời điểm, lỗi; lỗi null = thành công). */
    val autoBackupLast: StateFlow<Pair<Long, String?>> = _autoBackupLast.asStateFlow()

    private val _autoBackupEncrypted = MutableStateFlow(sp.getString(KEY_AUTO_PASSWORD, null) != null)
    val autoBackupEncrypted: StateFlow<Boolean> = _autoBackupEncrypted.asStateFlow()

    fun setAutoBackupTarget(uri: String?, passwordBlob: String?) {
        sp.edit().putString(KEY_AUTO_URI, uri).putString(KEY_AUTO_PASSWORD, passwordBlob).apply()
        _autoBackupUri.value = uri
        _autoBackupEncrypted.value = passwordBlob != null
    }

    fun autoBackupPasswordBlob(): String? = sp.getString(KEY_AUTO_PASSWORD, null)

    fun setAutoBackupFrequency(f: vn.vithe.backup.BackupFrequency) {
        sp.edit().putString(KEY_AUTO_FREQ, f.name).apply()
        _autoBackupFrequency.value = f
    }

    fun setAutoBackupResult(time: Long, error: String?) {
        sp.edit().putLong(KEY_AUTO_LAST, time).putString(KEY_AUTO_ERROR, error).apply()
        _autoBackupLast.value = time to error
    }

    fun setAppLock(on: Boolean) {
        sp.edit().putBoolean(KEY_APP_LOCK, on).apply()
        _appLock.value = on
    }

    fun setLockTimeoutSec(sec: Int) {
        sp.edit().putInt(KEY_LOCK_TIMEOUT, sec).apply()
        _lockTimeoutSec.value = sec
    }

    fun setLastBackupAt(time: Long) {
        sp.edit().putLong(KEY_LAST_BACKUP, time).apply()
        _lastBackupAt.value = time
    }

    /** Tuỳ chọn đưa vào file sao lưu (không gồm khoá app, để khôi phục sang máy khác không bị khoá ngoài ý muốn). */
    fun exportSettings(): Map<String, String> = mapOf(
        KEY_NOTIFY_RECORDED to notifyRecorded.value.toString(),
        KEY_RENEWAL to renewalReminder.value.toString(),
        KEY_RENEWAL_DAYS to renewalLeadDays.value.toString(),
        KEY_DEBTOR to debtorName.value,
        KEY_ASK_DEBT to askDebt.value.toString(),
        KEY_NUDGE to nudge.value.toString(),
    )

    fun importSettings(values: Map<String, String>) {
        values[KEY_NOTIFY_RECORDED]?.toBooleanStrictOrNull()?.let(::setNotifyRecorded)
        values[KEY_RENEWAL]?.toBooleanStrictOrNull()?.let(::setRenewalReminder)
        values[KEY_RENEWAL_DAYS]?.toIntOrNull()?.let(::setRenewalLeadDays)
        values[KEY_DEBTOR]?.let(::setDebtorName)
        values[KEY_ASK_DEBT]?.toBooleanStrictOrNull()?.let(::setAskDebt)
        values[KEY_NUDGE]?.toBooleanStrictOrNull()?.let(::setNudge)
    }

    fun setNotifyRecorded(on: Boolean) {
        sp.edit().putBoolean(KEY_NOTIFY_RECORDED, on).apply()
        _notifyRecorded.value = on
    }

    fun setRenewalReminder(on: Boolean) {
        sp.edit().putBoolean(KEY_RENEWAL, on).apply()
        _renewalReminder.value = on
    }

    fun setRenewalLeadDays(days: Int) {
        sp.edit().putInt(KEY_RENEWAL_DAYS, days).apply()
        _renewalLeadDays.value = days
    }

    private companion object {
        const val KEY_NOTIFY_RECORDED = "notify_recorded"
        const val KEY_RENEWAL = "renewal_reminder"
        const val KEY_RENEWAL_DAYS = "renewal_lead_days"
        const val KEY_APP_LOCK = "app_lock"
        const val KEY_LOCK_TIMEOUT = "lock_timeout_sec"
        const val KEY_LAST_BACKUP = "last_backup_at"
        const val KEY_DEBTOR = "debtor_name"
        const val KEY_ASK_DEBT = "ask_debt"
        const val KEY_NUDGE = "nudge_better_card"
        const val KEY_CARD_VIEW = "card_view"
        const val KEY_AUTO_URI = "auto_backup_uri"
        const val KEY_AUTO_FREQ = "auto_backup_frequency"
        const val KEY_AUTO_LAST = "auto_backup_last"
        const val KEY_AUTO_ERROR = "auto_backup_error"
        const val KEY_AUTO_PASSWORD = "auto_backup_password"
    }
}
