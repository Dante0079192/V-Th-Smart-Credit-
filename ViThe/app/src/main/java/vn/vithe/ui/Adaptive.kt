package vn.vithe.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Từ mức này dùng thanh điều hướng dọc và bố cục 2 khung: màn hình trong máy gập, màn hình ngoài khi xoay ngang. */
private const val WIDE_DP = 700

/** Từ mức này Tổng quan có 3 cột: màn hình trong khi xoay ngang. */
private const val EXTRA_WIDE_DP = 1000

@Composable
fun isWide(): Boolean = LocalConfiguration.current.screenWidthDp >= WIDE_DP

@Composable
fun dashboardColumns(): Int = LocalConfiguration.current.screenWidthDp.let {
    when {
        it >= EXTRA_WIDE_DP -> 3
        it >= WIDE_DP -> 2
        else -> 1
    }
}

/** Form và danh sách cài đặt: trên màn hình rộng giữ độ rộng dễ đọc, căn giữa. */
fun Modifier.readableWidth(): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 720.dp)

/** Khung bên phải khi chưa chọn gì. */
@Composable
fun EmptyPane(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline, textAlign = TextAlign.Center)
        }
    }
}
