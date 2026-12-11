package vn.vithe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Bảng màu đã kiểm bằng validate_palette.js (CVD ≥ 8, sáng và tối). Gán theo đối tượng, không theo thứ hạng. */
private val SERIES_LIGHT = listOf(0xFF2A78D6, 0xFFEB6834, 0xFF1BAF7A, 0xFFEDA100, 0xFFE87BA4, 0xFF008300, 0xFF6250D6)
private val SERIES_DARK = listOf(0xFF3987E5, 0xFFD95926, 0xFF199E70, 0xFFC98500, 0xFFD55181, 0xFF008300, 0xFF9085E9)

/** Màu ô thứ `slot`; vượt số màu thì dùng xám, không lặp lại màu đã có. */
@Composable
fun seriesColor(slot: Int): Color {
    val list = if (isSystemInDarkTheme()) SERIES_DARK else SERIES_LIGHT
    return list.getOrNull(slot)?.let(::Color) ?: neutralSeries()
}

@Composable
fun neutralSeries(): Color = MaterialTheme.colorScheme.outline

data class ChartColumn(val label: String, val segments: List<Pair<Color, Long>>) {
    val total: Long get() = segments.sumOf { it.second }
}

private val PLOT_HEIGHT = 150.dp
private val MAX_BAR = 124.dp

/**
 * Biểu đồ cột (đơn hoặc xếp chồng) một trục, gốc 0. Chạm cột để chọn kỳ; kỳ đang chọn đậm màu và hiện giá trị.
 * Không dùng BoxWithConstraints / Lazy để đặt được trong hàng cao bằng nhau.
 */
@Composable
fun ColumnChart(
    columns: List<ChartColumn>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    average: Long? = null,
    modifier: Modifier = Modifier,
) {
    val max = maxOf(columns.maxOfOrNull { it.total } ?: 0, average ?: 0).coerceAtLeast(1)
    val axis = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.outline
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(PLOT_HEIGHT).drawBehind {
                drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                average?.takeIf { it > 0 }?.let {
                    val y = size.height - MAX_BAR.toPx() * it / max
                    drawLine(muted, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
                }
            },
            verticalAlignment = Alignment.Bottom,
        ) {
            columns.forEachIndexed { i, c ->
                val on = selected == null || i == selected
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    if (i == selected && c.total > 0) {
                        Text(shortMoney(c.total), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        Spacer(Modifier.height(2.dp))
                    }
                    // Xếp từ trên xuống; đoạn đầu tiên bo góc, khe 2dp giữa các đoạn
                    c.segments.filter { it.second > 0 }.asReversed().forEachIndexed { s, (color, value) ->
                        if (s > 0) Spacer(Modifier.height(2.dp))
                        val shape = if (s == 0) RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp) else RoundedCornerShape(0.dp)
                        Box(
                            Modifier.fillMaxWidth(0.72f).widthIn(max = 24.dp)
                                .height((MAX_BAR * (value.toFloat() / max)).coerceAtLeast(2.dp))
                                .clip(shape).background(if (on) color else color.copy(alpha = 0.4f)),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            columns.forEachIndexed { i, c ->
                Text(
                    c.label, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = if (i == selected) MaterialTheme.colorScheme.onSurface else muted,
                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Clip,
                )
            }
        }
    }
}

/** Chú thích cho biểu đồ nhiều series. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChartLegend(items: List<Pair<Color, String>>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEach { (color, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(4.dp))
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** "28,5tr", "850k", "0". */
fun shortMoney(value: Long): String = when {
    value >= 1_000_000_000 -> "%.1f tỷ".format(value / 1e9).replace('.', ',').replace(",0 ", " ")
    value >= 1_000_000 -> "%.1ftr".format(value / 1e6).replace('.', ',').replace(",0tr", "tr")
    value >= 1_000 -> "${value / 1_000}k"
    else -> value.toString()
}
