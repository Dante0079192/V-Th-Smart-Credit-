package vn.vithe.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Nền đang tối (chế độ tối của máy). */
val isDarkUi: Boolean
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** Tiền vào / tiền hoàn: xanh lục sẫm trên nền sáng, xanh ngọc tươi trên nền đen để đủ tương phản. */
val PositiveGreen: Color
    @Composable @ReadOnlyComposable get() = if (isDarkUi) Color(0xFF4ADE80) else Color(0xFF15803D)

/** Tiền ra / cần trả / quá hạn. */
val NegativeRed: Color
    @Composable @ReadOnlyComposable get() = if (isDarkUi) Color(0xFFFF7B7B) else Color(0xFFD32F2F)

val WarningAmber: Color
    @Composable @ReadOnlyComposable get() = if (isDarkUi) Color(0xFFFBBF24) else Color(0xFFB45309)

/** Bảng màu nhấn cho các khối (biểu tượng đầu khối), cùng độ sáng để đồng đều. */
object Accent {
    val blue: Color @Composable @ReadOnlyComposable get() = if (isDarkUi) Color(0xFF7AA7FF) else Color(0xFF2563EB)
    val violet: Color @Composable @ReadOnlyComposable get() = if (isDarkUi) Color(0xFFB79CFF) else Color(0xFF7C3AED)
    val teal: Color @Composable @ReadOnlyComposable get() = if (isDarkUi) Color(0xFF2DD4BF) else Color(0xFF0F766E)
    val amber: Color @Composable @ReadOnlyComposable get() = WarningAmber
    val sky: Color @Composable @ReadOnlyComposable get() = if (isDarkUi) Color(0xFF38BDF8) else Color(0xFF0369A1)
    val pink: Color @Composable @ReadOnlyComposable get() = if (isDarkUi) Color(0xFFF472B6) else Color(0xFFBE185D)
}

@Composable
fun ViTheTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(primary = Color(0xFF9CC3FF))
        else -> lightColorScheme(primary = Color(0xFF1A4D8F))
    }
    MaterialTheme(colorScheme = if (dark) scheme.trueBlack() else scheme, content = content)
}

/** Dark mode nền đen hẳn; thẻ và khối nội dung chỉ sáng hơn một chút để vẫn tách khỏi nền. */
private fun ColorScheme.trueBlack() = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0D0D0D),
    surfaceContainer = Color(0xFF121212),
    surfaceContainerHigh = Color(0xFF1A1A1A),
    surfaceContainerHighest = Color(0xFF1E1E1E),
    surfaceVariant = Color(0xFF1E1E1E),
    // Đỏ của bảng màu tự động trên nền đen ngả hồng nhạt, khó phân biệt: dùng đỏ san hô rõ hơn
    error = Color(0xFFFF7B7B),
    errorContainer = Color(0xFF3B1517),
    onErrorContainer = Color(0xFFFFC9C6),
)
