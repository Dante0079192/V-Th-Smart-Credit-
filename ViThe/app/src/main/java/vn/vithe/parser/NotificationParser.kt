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
    /**
     * Thông báo phụ nhắc lại một giao dịch (VD MB "đủ điều kiện trả góp 0%" gửi cùng lúc với biến động số dư):
     * chỉ ghi khi chưa có giao dịch cùng thẻ, cùng số tiền trong vài phút.
     */
    val secondary: Boolean = false,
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

    /**
     * Mẫu thật của từng ngân hàng (ảnh chụp 29-30/10/2026), thử trước bộ đọc chung.
     * Viết trên bản đã bỏ dấu; mỗi dấu cách trong mẫu khớp một hoặc nhiều khoảng trắng / xuống dòng.
     * Nhóm có tên: amount, last4, sign (+/-), merchant. type = null thì suy ra từ dấu +/-.
     */
    private class Format(pattern: String, val type: TxType?) {
        val regex = Regex(pattern.replace(" ", """\s+"""), RegexOption.DOT_MATCHES_ALL)
    }

    private const val AMT = """(?<amount>\d{1,3}(?:[.,]\d{3})+|\d+)"""
    private const val DATE = """\d{1,2}/\d{1,2}/\d{4}"""

    private val FORMATS = listOf(
        // MB: "MB JCB: SD THE [356419....6849]\nNgày GD: [...]\nSố tiền GD: - 44,402 VND\n...\nNội dung giao dịch: Giao dịch chi tiêu tại Grab*"
        Format(
            """mb \w+:\s*sd the \[\d*[.x*]+(?<last4>\d{4})\].*?so tien gd:\s*(?<sign>[+-])\s*$AMT\s*vnd""" +
                """(?:.*?noi dung (?:giao dich|gd):\s*(?:giao dich chi tieu tai\s+)?(?<merchant>[^\n|]+?)(?=\s+https?:|\s*[\n|]|\s*$))?""",
            null,
        ),
        // Techcombank: "Thẻ 4 .... .... 1744" (trong app có dấu ":")\nSố tiền: - VND 17,338,000\nHạn mức...\nThanh toán tại MANULIFE VIETNAM"
        Format(
            """\bthe:?\s*\d[\d\s.*x]*?(?<last4>\d{4})(?!\d).*?so tien(?: gd)?:\s*(?<sign>[+-])\s*vnd\s*$AMT""" +
                """(?:.*?thanh toan tai\s+(?<merchant>[^\n|]+?)(?=\s*[\n|]|\s*$))?""",
            null,
        ),
        // VPBank: "- 335,412 ₫ - Thẻ: 5243 **** **** 1499\nSố dư: 110,322,026 ₫\nchi tieu Shopee" (số tiền đứng trước thẻ)
        Format(
            """^\s*(?<sign>[+\-−])\s*$AMT\s*(?:₫|d|vnd)?\s*-?\s*the:\s*\d[\d\s*x.]*?(?<last4>\d{4})(?!\d)""" +
                """(?:.*?so\s+du:[^\n|]*[\n|]\s*(?:chi\s+tieu\s+)?(?<merchant>[^\n|]+?)(?=\s*[\n|]|\s*$))?""",
            null,
        ),
        // HSBC
        Format("""credit card x(?<last4>\d{4}) has been charged vnd\s*$AMT at (?<merchant>.+?) on $DATE""", TxType.EXPENSE),
        Format("""credit card x(?<last4>\d{4}) has received a payment amount of vnd\s*$AMT""", TxType.PAYMENT),
        Format("""credit card x(?<last4>\d{4}) with amount vnd\s*$AMT at (?<merchant>.+?) on $DATE has been reversed""", TxType.REFUND),
        // UOB (qua email, bản tiếng Việt và tiếng Anh)
        Format("""the cua quy khach voi so cuoi (?<last4>\d{4}) da thuc hien giao dich $AMT\s*vnd""", TxType.EXPENSE),
        Format("""card ending in (?<last4>\d{4}) was used for a transaction of vnd\s*$AMT""", TxType.EXPENSE),
        Format("""thanh toan the tin dung so duoi ket thuc (?<last4>\d{4}) voi so tien $AMT\s*vnd""", TxType.PAYMENT),
        Format("""received a payment of $AMT\s*vnd for your credit card ending with (?<last4>\d{4})""", TxType.PAYMENT),
    )

    /** Thông báo trùng với một giao dịch đã có ở thông báo khác, bỏ qua. */
    private val IGNORE = listOf(
        // UOB gửi kèm email "bill payment" từ tài khoản cho cùng khoản trả thẻ đã có "Payment Received Alert"
        Regex("""made/scheduled bill payment"""),
    )

    /**
     * Có số tài khoản ("Tài khoản: 1902...", "TK 00xxx677"). Khi trả thẻ từ tài khoản, ngân hàng gửi
     * thêm thông báo trừ tiền tài khoản có chữ "thẻ tín dụng" nhưng không có 4 số cuối thẻ.
     */
    private val ACCOUNT = Regex("""\btai khoan\s*:?\s*\d|\btk\s*:?\s*\d""")

    /** MB: "Giao dịch 2,332,800 VND tại DMARIS SMART CITY với thẻ VISA 472615....4327 đủ điều kiện trả góp 0%..." */
    private val INSTALLMENT_OFFER = Regex(
        """giao dich\s+$AMT\s*vnd\s+tai\s+(?<merchant>.+?)\s+voi the\b.*?du dieu kien tra gop""",
    )

    fun parse(text: String): ParsedTx? {
        val f = fold(text)
        if (OTP.containsMatchIn(f)) return null
        if (IGNORE.any { it.containsMatchIn(f) }) return null
        INSTALLMENT_OFFER.find(f)?.let { m ->
            val amount = m.groups["amount"]?.value?.let(::toAmount) ?: return null
            val merchant = m.groups["merchant"]?.range?.let { text.substring(it).trim() }
            val last4 = MASKED_LAST4.find(f)?.groupValues?.get(1)
            return ParsedTx(amount, TxType.EXPENSE, last4, merchant, isCreditCard = true, secondary = true)
        }
        parseKnown(text, f)?.let { return it }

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

        val last4 = (MASKED_LAST4.find(f) ?: KEYWORD_LAST4.find(f))?.groupValues?.get(1)
        if (last4 == null && ACCOUNT.containsMatchIn(f)) return null

        val type = when {
            sign == '-' -> TxType.EXPENSE
            REFUND.containsMatchIn(f) -> TxType.REFUND
            sign == '+' || PAYMENT.containsMatchIn(f) -> TxType.PAYMENT
            else -> TxType.EXPENSE
        }

        val merchant = MERCHANT.find(f)?.groups?.get(1)?.range
            ?.let { text.substring(it).trim().take(60) }
            ?.takeIf { it.isNotBlank() }

        return ParsedTx(amount, type, last4, merchant, CREDIT.containsMatchIn(f))
    }

    /**
     * Vị trí số tiền / 4 số cuối / nơi giao dịch trong thông báo (cùng chỉ số với bản gốc),
     * dùng để tô sẵn khi người dùng tạo mẫu mới. Null nếu không thấy số tiền.
     */
    fun locate(text: String): CustomRules.Fields? {
        val f = fold(text)
        for (format in FORMATS) {
            val m = format.regex.find(f) ?: continue
            val amount = m.group("amount")?.range ?: continue
            return CustomRules.Fields(amount, m.group("last4")?.range, m.group("merchant")?.range?.let { trim(text, it) })
        }
        val amount = AMOUNT.findAll(f).firstOrNull { m ->
            val hasCurrency = m.groups[1] != null || m.groups[4] != null
            val before = f.substring(maxOf(0, m.range.first - 20), m.range.first)
            hasCurrency && !NOT_AMOUNT_CONTEXT.containsMatchIn(before) && (toAmount(m.groupValues[3]) ?: 0) > 0
        }?.groups?.get(3)?.range ?: return null
        val last4 = (MASKED_LAST4.find(f) ?: KEYWORD_LAST4.find(f))?.groups?.get(1)?.range
        val merchant = MERCHANT.find(f)?.groups?.get(1)?.range?.let { trim(text, it) }
            ?.takeIf { m -> listOfNotNull(amount, last4).none { it.first <= m.last && m.first <= it.last } }
        return CustomRules.Fields(amount, last4, merchant)
    }

    /** Bỏ khoảng trắng hai đầu một vùng. */
    private fun trim(text: String, r: IntRange): IntRange? {
        var a = r.first
        var b = r.last
        while (a <= b && text[a].isWhitespace()) a++
        while (b >= a && text[b].isWhitespace()) b--
        return if (a <= b) a..b else null
    }

    private fun parseKnown(text: String, f: String): ParsedTx? {
        for (format in FORMATS) {
            val m = format.regex.find(f) ?: continue
            val amount = m.group("amount")?.value?.let(::toAmount)?.takeIf { it > 0 } ?: continue
            val type = format.type ?: when {
                m.group("sign")?.value == "-" -> TxType.EXPENSE
                REFUND.containsMatchIn(f) -> TxType.REFUND
                else -> TxType.PAYMENT
            }
            val merchant = m.group("merchant")?.range
                ?.let { text.substring(it).trim().take(60) }
                ?.takeIf { it.isNotBlank() }
            return ParsedTx(amount, type, m.group("last4")?.value, merchant, isCreditCard = true)
        }
        return null
    }

    /** Nhóm có tên, null nếu mẫu không có nhóm đó hoặc nhóm không khớp. */
    private fun MatchResult.group(name: String): MatchGroup? = runCatching { groups[name] }.getOrNull()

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
