package vn.vithe.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity

/** Tỉ lệ thẻ ngân hàng thật (ISO/IEC 7810 ID-1). */
const val CARD_RATIO = 1.586f

/** Nền thẻ: ảnh thật nếu có, không thì gradient theo kiểu đã chọn, có bóng đổ như thẻ thật. */
@Composable
private fun CardSurface(
    card: CardEntity, corner: Dp, modifier: Modifier, elevation: Dp = 0.dp,
    content: @Composable BoxScope.(CardLook, Boolean) -> Unit,
) {
    val look = CardLook.of(card)
    val photo by rememberCardBitmap(card.imagePath)
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .aspectRatio(CARD_RATIO)
            .then(if (elevation > 0.dp) Modifier.shadow(elevation, shape, ambientColor = look.from, spotColor = look.from) else Modifier)
            .clip(shape)
            .background(Brush.linearGradient(listOf(look.from, look.to)))
    ) {
        photo?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        if (photo == null) {
            // Vệt sáng chéo cho cảm giác thẻ nhựa bóng
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Color.White.copy(alpha = 0.07f), size.width * 0.55f, Offset(size.width * 0.95f, size.height * 0.05f))
                drawCircle(Color.White.copy(alpha = 0.05f), size.width * 0.45f, Offset(size.width * 0.1f, size.height * 1.1f))
            }
        }
        content(look, photo != null)
    }
}

/** Chip EMV vẽ đơn giản. */
@Composable
private fun CardChip(modifier: Modifier = Modifier, width: Dp = 34.dp) {
    Canvas(modifier.size(width, width * 0.76f)) {
        val r = androidx.compose.ui.geometry.CornerRadius(size.height * 0.18f)
        drawRoundRect(Brush.linearGradient(listOf(Color(0xFFE9D38C), Color(0xFFB8963E))), cornerRadius = r)
        val line = Color(0xFF8A6D24).copy(alpha = 0.55f)
        val w = 1.2f * density
        drawLine(line, Offset(size.width * 0.33f, 0f), Offset(size.width * 0.33f, size.height), w)
        drawLine(line, Offset(size.width * 0.67f, 0f), Offset(size.width * 0.67f, size.height), w)
        drawLine(line, Offset(0f, size.height * 0.5f), Offset(size.width * 0.33f, size.height * 0.5f), w)
        drawLine(line, Offset(size.width * 0.67f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), w)
    }
}

/**
 * Thẻ cỡ lớn kiểu ví / app ngân hàng: tên ngân hàng, chip, 4 số cuối, dư nợ to ở góc dưới.
 * Dùng ở danh sách thẻ, trang chi tiết và màn hình sửa thẻ.
 */
@Composable
fun CreditCardView(card: CardEntity, debt: Long, modifier: Modifier = Modifier, elevation: Dp = 6.dp) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        // Chữ co giãn theo bề ngang thẻ (thẻ 340dp = cỡ chuẩn)
        val k = (maxWidth.value / 340f).coerceIn(0.8f, 1.3f)
        val pad = (18 * k).dp
        CardSurface(card, (16 * k).dp, Modifier.fillMaxWidth(), elevation) { look, hasPhoto ->
            if (hasPhoto) {
                // Ảnh thật đã có logo / số thẻ: chỉ thêm dải tối phía dưới để đọc số liệu
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                        .padding(start = pad, end = pad, top = pad * 2, bottom = pad * 0.8f)
                ) { AmountsRow(card, debt, Color.White, k) }
                return@CardSurface
            }
            val c = look.content
            Column(Modifier.align(Alignment.TopStart).padding(pad).fillMaxWidth(0.72f)) {
                Text(card.bank.label, color = c.copy(alpha = 0.78f), fontSize = (12 * k).sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(card.name, color = c, fontSize = (17 * k).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            CardNetwork.of(card.network)?.let {
                NetworkMark(it, c, Modifier.align(Alignment.TopEnd).padding(pad), large = true)
            }
            Row(
                Modifier.align(Alignment.CenterStart).padding(horizontal = pad).padding(top = (6 * k).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardChip(width = (34 * k).dp)
                Text(
                    "••••  ${card.last4}", color = c.copy(alpha = 0.92f), fontSize = (16 * k).sp, letterSpacing = (2 * k).sp,
                    fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = (14 * k).dp),
                )
            }
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(pad)) { AmountsRow(card, debt, c, k) }
        }
    }
}

@Composable
private fun AmountsRow(card: CardEntity, debt: Long, c: Color, k: Float) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
        Column {
            Text("Dư nợ", color = c.copy(alpha = 0.75f), fontSize = (11 * k).sp)
            Text(Format.money(debt), color = c, fontSize = (22 * k).sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Format.expiry(card)?.let { Text("HSD $it", color = c.copy(alpha = 0.75f), fontSize = (10 * k).sp) }
            Text("Hạn mức", color = c.copy(alpha = 0.75f), fontSize = (11 * k).sp)
            Text(Format.money(card.creditLimit), color = c, fontSize = (13 * k).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** Thẻ thu nhỏ, chữ co giãn theo chiều rộng thẻ để không đè lên nhau. */
@Composable
fun MiniCard(card: CardEntity, modifier: Modifier = Modifier, width: Dp = 84.dp) {
    // Chữ to lên chậm hơn thẻ (căn bậc hai) để thẻ lớn không bị chữ lấn át
    val scale = kotlin.math.sqrt(width.value / 84f)
    val pad = (6 * width.value / 84f).dp
    CardSurface(card, (width.value * 0.07f).dp, modifier.width(width)) { look, hasPhoto ->
        if (hasPhoto) return@CardSurface
        val c = look.content
        // Thẻ quá nhỏ (VD trong hộp chọn thẻ): chỉ hiện tên ngân hàng
        if (width < 60.dp) {
            Text(card.bank.short, color = c, fontSize = 8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
            return@CardSurface
        }
        Text(
            card.bank.short, color = c, fontSize = (9 * scale).sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.align(Alignment.TopStart).padding(pad),
        )
        Text(
            "•• ${card.last4}", color = c.copy(alpha = 0.9f), fontSize = (8.5f * scale).sp, letterSpacing = (0.5f * scale).sp, maxLines = 1,
            modifier = Modifier.align(Alignment.BottomStart).padding(pad),
        )
        CardNetwork.of(card.network)?.let {
            NetworkMark(it, c, Modifier.align(Alignment.BottomEnd).padding(pad), large = width >= 140.dp)
        }
    }
}

/** Logo tổ chức thẻ vẽ bằng chữ / hình đơn giản (không dùng logo có bản quyền). */
@Composable
fun NetworkMark(network: CardNetwork, color: Color, modifier: Modifier = Modifier, large: Boolean = true) {
    val textSize: TextUnit = if (large) 18.sp else 8.sp
    when (network) {
        CardNetwork.MASTERCARD -> Canvas(modifier.size(if (large) 40.dp else 16.dp, if (large) 24.dp else 10.dp)) {
            val r = size.height / 2
            drawCircle(Color(0xFFEB001B), r, Offset(r, r))
            drawCircle(Color(0xFFF79E1B).copy(alpha = 0.9f), r, Offset(size.width - r, r))
        }
        CardNetwork.VISA -> Text("VISA", modifier, color = color, fontSize = textSize, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
        CardNetwork.JCB -> Text("JCB", modifier, color = color, fontSize = textSize, fontWeight = FontWeight.Black)
        CardNetwork.AMEX -> Text(
            "AMEX", modifier.border(1.dp, color, RoundedCornerShape(2.dp)).padding(horizontal = 2.dp),
            color = color, fontSize = textSize * 0.8f, fontWeight = FontWeight.Black,
        )
        CardNetwork.NAPAS -> Text("napas", modifier, color = color, fontSize = textSize * 0.9f, fontWeight = FontWeight.Bold)
        CardNetwork.UNIONPAY -> Text("UnionPay", modifier, color = color, fontSize = textSize * 0.75f, fontWeight = FontWeight.Bold)
    }
}

/** Huy hiệu tròn màu ngân hàng với chữ viết tắt. */
@Composable
fun BankBadge(bank: Bank, size: Dp = 36.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(bank.color)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            bank.short,
            color = Color.White,
            fontSize = (size.value * if (bank.short.length > 3) 0.26f else 0.32f).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
    }
}
