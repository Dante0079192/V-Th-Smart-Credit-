package vn.vithe.ui

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Format {
    private val vi = Locale("vi", "VN")
    private val dayMonth = DateTimeFormatter.ofPattern("dd/MM")
    private val fullDate = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val dateTime = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy")

    /** "08/29", null nếu chưa nhập ngày hết hạn. */
    fun expiry(card: vn.vithe.data.CardEntity): String? {
        val m = card.expiryMonth ?: return null
        val y = card.expiryYear ?: return null
        return "%02d/%02d".format(m, y % 100)
    }

    fun money(value: Long): String = NumberFormat.getIntegerInstance(vi).format(value) + " ₫"

    fun dayMonth(date: LocalDate): String = date.format(dayMonth)
    fun dayMonth(millis: Long): String = toLocal(millis).format(dayMonth)
    fun date(date: LocalDate): String = date.format(fullDate)
    fun date(millis: Long): String = toLocal(millis).format(fullDate)
    fun dateTime(millis: Long): String = toLocal(millis).format(dateTime)
    fun time(millis: Long): String = toLocal(millis).format(DateTimeFormatter.ofPattern("HH:mm"))

    private val weekdays = listOf("Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy", "Chủ Nhật")

    /** "Hôm nay, 30/10" / "Hôm qua, 29/10" / "Thứ Ba, 27/10/2026" */
    fun dayLabel(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
        today -> "Hôm nay, ${date.format(dayMonth)}"
        today.minusDays(1) -> "Hôm qua, ${date.format(dayMonth)}"
        else -> "${weekdays[date.dayOfWeek.value - 1]}, ${date.format(fullDate)}"
    }

    fun toLocal(millis: Long): LocalDateTime =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())

    /** "còn 3 ngày" / "hôm nay" / "quá hạn 2 ngày" */
    fun daysLeft(days: Long): String = when {
        days > 0 -> "còn $days ngày"
        days == 0L -> "hôm nay"
        else -> "quá hạn ${-days} ngày"
    }
}
