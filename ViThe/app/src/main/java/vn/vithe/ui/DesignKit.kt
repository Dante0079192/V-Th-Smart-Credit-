package vn.vithe.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Ngôn ngữ thiết kế chung, theo giao diện thẻ:
 * - Khối chính (hero) là một "thẻ" gradient xanh đậm → tím, chữ trắng, có vệt sáng như mặt thẻ.
 * - Khối nội dung bo 24dp, đầu khối có ô biểu tượng màu nhấn riêng để dễ phân biệt.
 * - Số tiền quan trọng: to, đậm, màu theo ý nghĩa (đỏ = phải trả / tiền ra, xanh = tiền vào / hoàn).
 */

/** Màu chữ số tiền trên nền gradient (đủ sáng để đọc trên xanh tím). */
object OnHero {
    val text = Color.White
    val muted = Color.White.copy(alpha = 0.72f)
    val red = Color(0xFFFFA4A4)
    val green = Color(0xFF7CF0A8)
    val gold = Color(0xFFFFD66B)
}

@Composable
fun heroBrush(): Brush = if (isDarkUi) {
    Brush.linearGradient(listOf(Color(0xFF1C2E6B), Color(0xFF2A2477), Color(0xFF3B1F6E)))
} else {
    Brush.linearGradient(listOf(Color(0xFF1E40AF), Color(0xFF3B4FD8), Color(0xFF6D28D9)))
}

/** Khối chính dạng thẻ gradient, nội dung chữ trắng. */
@Composable
fun HeroCard(modifier: Modifier = Modifier, padding: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier
            .shadow(10.dp, shape, ambientColor = Color(0xFF3B4FD8), spotColor = Color(0xFF3B4FD8))
            .clip(shape)
            .background(heroBrush()),
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Color.White.copy(alpha = 0.08f), size.width * 0.5f, Offset(size.width * 0.98f, -size.width * 0.05f))
            drawCircle(Color.White.copy(alpha = 0.05f), size.width * 0.35f, Offset(size.width * 0.05f, size.height * 1.05f))
        }
        CompositionLocalProvider(LocalContentColor provides OnHero.text) {
            Column(Modifier.padding(padding), content = content)
        }
    }
}

/** Ô số liệu kính mờ trong khối chính. */
@Composable
fun GlassStat(icon: ImageVector?, label: String, modifier: Modifier = Modifier, value: @Composable () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.11f)).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = OnHero.muted, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = OnHero.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(3.dp))
        value()
    }
}

/** Ô biểu tượng bo góc (kiểu app ngân hàng mới) thay cho vòng tròn. */
@Composable
fun IconTile(icon: ImageVector, color: Color, size: Dp = 40.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(color.copy(alpha = if (isDarkUi) 0.2f else 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(size * 0.52f))
    }
}

/** Khối nội dung: bo 24dp, đầu khối có ô biểu tượng màu nhấn. */
@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        colors = surfaceCard(),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDarkUi) 0.dp else 1.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxHeight().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    IconTile(icon, accent, 36.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                trailing?.invoke()
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

/** Thanh chọn mục dạng viên thuốc, chỉ báo trượt mềm giữa các mục. */
@Composable
fun PillTabs(labels: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    BoxWithConstraints(
        modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(4.dp),
    ) {
        val w = maxWidth / labels.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow), label = "pill")
        Box(
            Modifier.offset(x = x).width(w).fillMaxHeight().shadow(3.dp, RoundedCornerShape(50)).clip(RoundedCornerShape(50))
                .background(heroBrush()),
        )
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50)).clickable { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1,
                        fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (i == selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Nhãn nhỏ dạng viên có nền nhạt cùng màu chữ. */
@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = if (isDarkUi) 0.18f else 0.11f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
