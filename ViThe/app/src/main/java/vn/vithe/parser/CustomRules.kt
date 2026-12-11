package vn.vithe.parser

import vn.vithe.data.CustomRuleEntity
import vn.vithe.data.TxType

/**
 * Dựng khuôn so khớp từ một mẫu thông báo người dùng dán vào và các trường đã đánh dấu.
 *
 * Phần chữ quanh các trường được giữ làm "neo" (bỏ dấu, không phân biệt hoa thường), còn những thứ
 * thay đổi giữa các thông báo được nới ra: mọi con số (ngày giờ, số dư) khớp số bất kỳ, khoảng trắng
 * khớp khoảng trắng bất kỳ, đoạn chữ dài giữa hai trường thành ký tự đại diện.
 */
object CustomRules {

    data class Fields(val amount: IntRange, val last4: IntRange? = null, val merchant: IntRange? = null)

    /** Số chữ tối đa giữ làm neo trước trường đầu tiên. */
    private const val PREFIX_CHARS = 40
    /** Đoạn giữa hai trường dài hơn mức này thì thay bằng ký tự đại diện. */
    private const val MAX_LITERAL_GAP = 60
    private const val SUFFIX_CHARS = 15

    private const val AMOUNT = """(?<amount>\d{1,3}(?:[.,]\d{3})+(?:[.,]\d{1,2})?|\d+)"""
    private val NUMBER = Regex("""\d+(?:[.,:/-]\d+)*""")
    private val SIGN_BEFORE_AMOUNT = Regex("""[+\-−](?=\s*(?:vnd|d)?\s*$)""")

    private class Field(val name: String, val range: IntRange)

    fun fields(rule: CustomRuleEntity) = Fields(
        amount = rule.amountStart until rule.amountEnd,
        last4 = range(rule.last4Start, rule.last4End),
        merchant = range(rule.merchantStart, rule.merchantEnd),
    )

    private fun range(start: Int?, end: Int?) = if (start != null && end != null && end > start) start until end else null

    /** Kiểm tra vị trí các trường hợp lệ với mẫu. Trả về lỗi để hiện cho người dùng, null nếu ổn. */
    fun validate(sample: String, fields: Fields): String? {
        val all = listOfNotNull(fields.amount, fields.last4, fields.merchant)
        if (all.any { it.first < 0 || it.last >= sample.length || it.isEmpty() }) return "Vùng đánh dấu nằm ngoài mẫu"
        if (sample.substring(fields.amount).none(Char::isDigit)) return "Vùng số tiền phải có chữ số"
        fields.last4?.let { if (!Regex("""\d{4}""").matches(sample.substring(it))) return "4 số cuối phải đúng 4 chữ số" }
        val sorted = all.sortedBy { it.first }
        if (sorted.zipWithNext().any { (a, b) -> a.last >= b.first }) return "Các vùng đánh dấu bị chồng lên nhau"
        return null
    }

    fun build(sample: String, fields: Fields): Regex {
        val f = NotificationParser.fold(sample)
        val list = listOfNotNull(
            Field("amount", fields.amount),
            fields.last4?.let { Field("last4", it) },
            fields.merchant?.let { Field("merchant", it) },
        ).sortedBy { it.range.first }

        val sb = StringBuilder()
        // Neo phía trước: tối đa PREFIX_CHARS ký tự, bắt đầu ở đầu một từ
        val first = list.first().range.first
        var prefixStart = maxOf(0, first - PREFIX_CHARS)
        while (prefixStart in 1 until first && !f[prefixStart - 1].isWhitespace()) prefixStart++
        var pos = prefixStart

        for ((i, field) in list.withIndex()) {
            val gap = f.substring(pos, field.range.first)
            // Dấu +/− trước số tiền ("- 44,402", "+ VND 1,000"): thành nhóm sign để tự nhận tiền ra / vào
            val sign = if (field.name == "amount") SIGN_BEFORE_AMOUNT.find(gap) else null
            if (sign != null) {
                val s = sign.range.first
                sb.append(literal(gap.substring(0, s)))
                sb.append("""(?<sign>[+\-−])""")
                sb.append(literal(gap.substring(s + 1)))
            } else {
                sb.append(if (i > 0 && gap.length > MAX_LITERAL_GAP) ".*?" else literal(gap))
            }
            sb.append(
                when (field.name) {
                    "amount" -> AMOUNT
                    "last4" -> """(?<last4>\d{4})"""
                    else -> """(?<merchant>.+?)"""
                }
            )
            pos = field.range.last + 1
        }

        // Neo phía sau: cần khi trường cuối là nơi giao dịch (khớp lười) để biết chỗ dừng
        if (list.last().name == "merchant") {
            var suffixEnd = minOf(f.length, pos + SUFFIX_CHARS)
            while (suffixEnd in (pos + 1) until f.length && !f[suffixEnd].isWhitespace()) suffixEnd--
            val suffix = f.substring(pos, suffixEnd).takeWhile { it != '\n' }
            sb.append(if (suffix.isBlank()) """(?=\s*(?:\n|\||$))""" else literal(suffix))
        }
        return Regex(sb.toString(), RegexOption.DOT_MATCHES_ALL)
    }

    /** Chữ thường giữ nguyên (đã thoát ký tự đặc biệt), số thành \d, khoảng trắng thành \s+. */
    private fun literal(segment: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < segment.length) {
            val c = segment[i]
            when {
                c.isWhitespace() -> {
                    while (i < segment.length && segment[i].isWhitespace()) i++
                    sb.append("""\s+""")
                    continue
                }
                c.isDigit() -> {
                    val m = NUMBER.matchAt(segment, i)!!
                    sb.append("""\d+(?:[.,:/-]\d+)*""")
                    i = m.range.last + 1
                    continue
                }
                c in """\^$.|?*+()[]{}/-""" -> sb.append('\\').append(c)
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    private val cache = HashMap<Pair<String, Fields>, Regex>()

    fun parse(rule: CustomRuleEntity, text: String): ParsedTx? {
        val fields = fields(rule)
        if (validate(rule.sample, fields) != null) return null
        val regex = synchronized(cache) { cache.getOrPut(rule.sample to fields) { build(rule.sample, fields) } }
        return parse(regex, rule, text)
    }

    fun parse(regex: Regex, rule: CustomRuleEntity, text: String): ParsedTx? {
        val f = NotificationParser.fold(text)
        val m = regex.find(f) ?: return null
        val amount = m.groupOrNull("amount")?.value?.let(NotificationParser::toAmount)?.takeIf { it > 0 } ?: return null
        val sign = m.groupOrNull("sign")?.value
        val type = when {
            sign == "-" || sign == "−" -> TxType.EXPENSE
            keywords(rule.refundKeywords).any { f.contains(it) } -> TxType.REFUND
            keywords(rule.paymentKeywords).any { f.contains(it) } -> TxType.PAYMENT
            sign == "+" -> TxType.PAYMENT
            else -> rule.defaultType
        }
        val merchant = m.groupOrNull("merchant")?.range?.let { text.substring(it).trim().take(60) }?.takeIf { it.isNotBlank() }
        return ParsedTx(amount, type, m.groupOrNull("last4")?.value, merchant, isCreditCard = true)
    }

    private fun keywords(raw: String) = raw.split(',').map { NotificationParser.fold(it.trim()) }.filter { it.isNotEmpty() }

    private fun MatchResult.groupOrNull(name: String): MatchGroup? = runCatching { groups[name] }.getOrNull()

    /** Đoán sẵn vị trí số tiền / 4 số cuối / nơi giao dịch khi người dùng vừa dán mẫu. */
    fun guess(text: String): Fields? = NotificationParser.locate(text)
}
