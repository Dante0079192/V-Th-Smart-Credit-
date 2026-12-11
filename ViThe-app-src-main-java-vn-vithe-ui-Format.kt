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

    fun money(value: Long): String = NumberFormat.getIntegerInstance(vi).format(value) + " ₫"

    fun dayMonth(date: LocalDate): String = date.format(dayMonth)
    fun date(date: LocalDate): String = date.format(fullDate)
    fun date(millis: Long): String = toLocal(millis).format(fullDate)
    fun dateTime(millis: Long): String = toLocal(millis).format(dateTime)

    fun toLocal(millis: Long): LocalDateTime =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())

    /** "còn 3 ngày" / "hôm nay" / "quá hạn 2 ngày" */
    fun daysLeft(days: Long): String = when {
        days > 0 -> "còn $days ngày"
        days == 0L -> "hôm nay"
        else -> "quá hạn ${-days} ngày"
    }
}
