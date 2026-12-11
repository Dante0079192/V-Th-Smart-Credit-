package vn.vithe.parser

import vn.vithe.data.TxType
import java.text.Normalizer

data class ParsedTx(
    val amount: Long,
    val type: TxType,
    val last4: String?,
    val merchant: String?,
    /** Nội dung có dấu hiệu là thẻ tín dụng (không phải tài khoản thanh toán). */
    val isCreditCard: Boolean,
)

/**
 * Bộ đọc chung cho thông báo giao dịch tiếng Việt và tiếng Anh.
 * Mọi so khớp chạy trên bản đã bỏ dấu + chữ thường, cùng độ dài với bản gốc
 * nên có thể cắt tên cửa hàng từ bản gốc theo đúng vị trí.
 */
object NotificationParser {

    private val OTP = Regex("""\b(otp|ma xac thuc|ma xac nhan|verification code|one-time)\b""")
    private val CREDIT = Regex("""the tin dung|\btin dung\b|credit card|\bttd\b|\bthe td\b|\bvisa\b|master ?card|\bjcb\b|\bamex\b|du no""")

    private val MASKED_LAST4 = Regex("""(?:[*•]+|[x.]{2,})\s?(\d{4})(?!\d)""")
    private val KEYWORD_LAST4 = Regex("""(?:so cuoi|cuoi|ending(?: in| with)?|ket thuc(?: bang)?|\bthe|\bcard)\s*(?:so\s*)?[:#]?\s*(\d{4})(?!\d)""")

    private val AMOUNT = Regex("""(vnd)?\s*([+-])?\s*(\d{1,3}(?:[.,]\d{3})+(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?)\s*(vnd|d(?![a-z]))?""")
    private val NOT_AMOUNT_CONTEXT = Regex("""(so du|\bsd|balance|kha dung|available|han muc|limit|\bhm)\W*$""")

    private val REFUND = Regex("""hoan tien|hoan tra|refund|cashback|reversal|huy giao dich|tra lai""")
    private val PAYMENT = Regex("""thanh toan du no|thanh toan sao ke|tra no|payment received|thank you for your payment|repayment|ghi co|nop tien vao the""")

    private val MERCHANT = Regex("""(?:\btai\b(?!\s*khoan)|\bat\b|\bnoi dung\b|\bnd\b)\s*:?\s*(.+?)(?=\s+(?:luc|on|vao|ngay|so du|sd|balance)\b|[;|]|\.\s|\.$|$)""")

    fun parse(text: String): ParsedTx? {
        val f = fold(text)
        if (OTP.containsMatchIn(f)) return null

        var amount: Long? = null
        var sign: Char? = null
        for (m in AMOUNT.findAll(f)) {
            val hasCurrency = m.groups[1] != null || m.groups[4] != null
            if (!hasCurrency) continue
            val before = f.substring(maxOf(0, m.range.first - 20), m.range.first)
            if (NOT_AMOUNT_CONTEXT.containsMatchIn(before)) continue
            val value = toAmount(m.groupValues[3]) ?: continue
            if (value <= 0) continue
            amount = value
            sign = m.groups[2]?.value?.firstOrNull()
            break
        }
        if (amount == null) return null

        val type = when {
            sign == '-' -> TxType.EXPENSE
            REFUND.containsMatchIn(f) -> TxType.REFUND
            sign == '+' || PAYMENT.containsMatchIn(f) -> TxType.PAYMENT
            else -> TxType.EXPENSE
        }

        val last4 = (MASKED_LAST4.find(f) ?: KEYWORD_LAST4.find(f))?.groupValues?.get(1)

        val merchant = MERCHANT.find(f)?.groups?.get(1)?.range
            ?.let { text.substring(it).trim().take(60) }
            ?.takeIf { it.isNotBlank() }

        return ParsedTx(amount, type, last4, merchant, CREDIT.containsMatchIn(f))
    }

    /** "150,000.00" / "150.000" / "150000" -> 150000. Bỏ phần lẻ thập phân. */
    fun toAmount(raw: String): Long? {
        val lastSep = raw.indexOfLast { it == '.' || it == ',' }
        val intPart = if (lastSep >= 0 && raw.length - lastSep - 1 in 1..2) raw.substring(0, lastSep) else raw
        return intPart.filter(Char::isDigit).toLongOrNull()
    }

    /** Bỏ dấu tiếng Việt, chữ thường, giữ nguyên độ dài chuỗi. */
    fun fold(s: String): String = buildString(s.length) {
        for (c in s) {
            val base = Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0]
            append(if (base == 'đ' || base == 'Đ') 'd' else base.lowercaseChar())
        }
    }
}
