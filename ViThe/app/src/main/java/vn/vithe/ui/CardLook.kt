package vn.vithe.ui

import androidx.compose.ui.graphics.Color
import vn.vithe.data.CardEntity

/** Kiểu hiển thị thẻ có sẵn. Lưu theo tên enum trong CardEntity.style. */
enum class CardStyle(val label: String, val from: Long, val to: Long, val darkText: Boolean = false) {
    BLACK("Đen nhám", 0xFF1C1C1E, 0xFF3A3A3C),
    CARBON("Than chì", 0xFF2B2D31, 0xFF5B5F66),
    SILVER("Bạc", 0xFFE3E6EA, 0xFF9EA4AC, darkText = true),
    GOLD("Vàng", 0xFFEED596, 0xFFB8913A, darkText = true),
    ROSE("Hồng vàng", 0xFFF0C4B6, 0xFFB97A6B, darkText = true),
    WHITE("Trắng", 0xFFFAFAFC, 0xFFD5D8DD, darkText = true),
    NAVY("Xanh navy", 0xFF13315C, 0xFF0B2545),
    BLUE("Xanh dương", 0xFF1E88E5, 0xFF0D47A1),
    TEAL("Xanh ngọc", 0xFF26A69A, 0xFF004D40),
    GREEN("Xanh lá", 0xFF43A047, 0xFF1B5E20),
    RED("Đỏ", 0xFFE53935, 0xFF7F0000),
    PURPLE("Tím", 0xFF8E24AA, 0xFF38006B);

    companion object {
        fun of(name: String?): CardStyle? = entries.firstOrNull { it.name == name }

        /**
         * Gợi ý kiểu theo tên thẻ người dùng gõ. Danh sách dựa trên màu phổ biến của dòng thẻ,
         * bổ sung dần khi có thẻ mới.
         */
        private val HINTS: List<Pair<Regex, CardStyle>> = listOf(
            Regex("""prvi|privi|infinite|world elite|signature|reserve|black|diamond|priority|premier""") to BLACK,
            Regex("""titanium|carbon""") to CARBON,
            Regex("""platinum|plat\b""") to SILVER,
            Regex("""rose|lady""") to ROSE,
            Regex("""gold""") to GOLD,
            Regex("""classic|standard""") to BLUE,
        )

        fun suggest(cardName: String): CardStyle? {
            val n = cardName.lowercase()
            return HINTS.firstOrNull { it.first.containsMatchIn(n) }?.second
        }
    }
}

enum class CardNetwork(val label: String, private val pattern: Regex) {
    VISA("Visa", Regex("""\bvisa\b""")),
    MASTERCARD("Mastercard", Regex("""master""")),
    JCB("JCB", Regex("""\bjcb\b""")),
    AMEX("American Express", Regex("""\bamex\b|american express""")),
    NAPAS("Napas", Regex("""\bnapas\b""")),
    UNIONPAY("UnionPay", Regex("""union ?pay"""));

    companion object {
        fun of(name: String?): CardNetwork? = entries.firstOrNull { it.name == name }
        fun suggest(cardName: String): CardNetwork? {
            val n = cardName.lowercase()
            return entries.firstOrNull { it.pattern.containsMatchIn(n) }
        }
    }
}

/** Màu nền và màu chữ của một thẻ: kiểu đã chọn, hoặc màu ngân hàng nếu chưa chọn. */
data class CardLook(val from: Color, val to: Color, val content: Color) {
    companion object {
        fun of(card: CardEntity): CardLook = CardStyle.of(card.style)?.let(::of) ?: run {
            val base = Color(card.color)
            CardLook(base, Color(
                red = base.red * 0.55f, green = base.green * 0.55f, blue = base.blue * 0.55f, alpha = 1f,
            ), Color.White)
        }

        fun of(style: CardStyle) = CardLook(
            Color(style.from), Color(style.to),
            if (style.darkText) Color(0xFF1F2328) else Color.White,
        )
    }
}
