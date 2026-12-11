package vn.vithe.domain

import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.parser.NotificationParser
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * Đọc chữ đã nhận dạng (OCR) từ sao kê và hoá đơn. Không phụ thuộc mẫu của từng ngân hàng:
 * mỗi dòng có ngày và số tiền là một giao dịch; người dùng xem lại trước khi nhập.
 */
object Statements {
    private val DATE = Regex("""(?<!\d)(\d{1,2})[/\-.](\d{1,2})(?:[/\-.](\d{2,4}))?(?!\d)""")
    /** 1.234.567 | 1,234,567 | 1,234,567.00 | 123456 (từ 4 chữ số). */
    private val AMOUNT = Regex("""(?<![\d.,])([-+]?)\s?(\d{1,3}(?:[.,]\d{3})+|\d{4,})(?:[.,](\d{1,2}))?(?![\d])""")
    private val SKIP = listOf(
        "tong", "so du", "du no", "balance", "total", "han muc", "toi thieu", "minimum", "ky sao ke", "ngay sao ke",
        "han thanh toan", "due date", "statement", "lai suat", "credit limit", "opening", "closing",
    )
    private val PAYMENT_WORDS = listOf("thanh toan the", "thanh toan du no", "tra no", "payment", "nop tien", "ck thanh toan", "hoan han muc")
    private val REFUND_WORDS = listOf("hoan tien", "hoan tra", "refund", "reversal", "huy giao dich", "cashback")

    data class Line(
        val date: LocalDate,
        val description: String,
        val amount: Long,
        val type: TxType,
        /** Giao dịch đã có trong app khớp với dòng này (cùng thẻ, cùng số tiền, lệch tối đa vài ngày). */
        val matchedTxId: Long? = null,
    )

    private data class Amount(val value: Long, val negative: Boolean, val start: Int)

    private fun amountMatches(text: String): List<Amount> = AMOUNT.findAll(text).mapNotNull { m ->
        val v = m.groupValues[2].filter(Char::isDigit).toLongOrNull() ?: return@mapNotNull null
        val after = text.substring(m.range.last + 1).trimStart().take(2).uppercase()
        Amount(v, m.groupValues[1] == "-" || after == "CR", m.range.first).takeIf { v >= 1_000 }
    }.toList()

    /** Các số tiền (từ 1.000) trong một đoạn chữ, kèm có phải số âm / ghi có (CR) không. */
    fun amounts(text: String): List<Pair<Long, Boolean>> = amountMatches(text).map { it.value to it.negative }

    private fun date(m: MatchResult, defaultYear: Int): LocalDate? {
        val d = m.groupValues[1].toInt()
        val mo = m.groupValues[2].toInt()
        val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it } ?: defaultYear
        return runCatching { LocalDate.of(y, mo, d) }.getOrNull()?.takeIf { y in 2000..2100 }
    }

    /** Năm xuất hiện nhiều nhất trong tài liệu, để điền cho các ngày chỉ có ngày/tháng. */
    fun guessYear(rows: List<String>, fallback: Int): Int =
        rows.flatMap { DATE.findAll(it).mapNotNull { m -> m.groupValues[3].takeIf { y -> y.length == 4 }?.toInt() }.toList() }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: fallback

    /** Mỗi dòng (đã ghép theo hàng ngang) có ngày ở đầu và số tiền là một giao dịch. */
    fun parseStatement(rows: List<String>, today: LocalDate): List<Line> {
        val year = guessYear(rows, today.year)
        return rows.mapNotNull { row ->
            val folded = NotificationParser.fold(row)
            if (SKIP.any { folded.contains(it) }) return@mapNotNull null
            val firstDate = DATE.find(row) ?: return@mapNotNull null
            // Ngày phải nằm ở đầu dòng (cột ngày giao dịch), tránh nhầm ngày trong mô tả
            if (firstDate.range.first > 12) return@mapNotNull null
            val day = date(firstDate, year) ?: return@mapNotNull null
            // Bỏ các ngày ở đầu (ngày giao dịch, ngày ghi sổ) rồi lấy số tiền cuối dòng
            var rest = row.substring(firstDate.range.last + 1)
            DATE.find(rest)?.takeIf { it.range.first < 4 }?.let { rest = rest.substring(it.range.last + 1) }
            val last = amountMatches(rest).lastOrNull() ?: return@mapNotNull null
            val amount = last.value
            val negative = last.negative
            // Mô tả: phần chữ trước số tiền đầu tiên (sau mô tả có thể có nhiều cột số: nguyên tệ, phí...)
            val firstAmount = amountMatches(rest).first().start
            val description = rest.substring(0, firstAmount)
                .replace(Regex("""\s*\|\s*"""), " ").replace(Regex("""\s+"""), " ").trim().trim('-', '|', ' ')
            val f = NotificationParser.fold(description)
            val type = when {
                PAYMENT_WORDS.any { f.contains(it) } -> TxType.PAYMENT
                REFUND_WORDS.any { f.contains(it) } || negative -> TxType.REFUND
                else -> TxType.EXPENSE
            }
            Line(day, description.ifBlank { "Giao dịch sao kê" }, amount, type)
        }
    }

    /** Đánh dấu dòng nào đã có trong app: cùng thẻ, cùng loại tiền ra / vào, cùng số tiền, lệch tối đa 3 ngày. */
    fun match(lines: List<Line>, txs: List<TransactionEntity>, cardId: Long, zone: ZoneId): List<Line> {
        val pool = txs.filter { it.cardId == cardId }.toMutableList()
        return lines.map { line ->
            val hit = pool.filter { (it.type == TxType.EXPENSE) == (line.type == TxType.EXPENSE) && it.amount == line.amount }
                .minByOrNull { abs(Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate().toEpochDay() - line.date.toEpochDay()) }
                ?.takeIf { abs(Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate().toEpochDay() - line.date.toEpochDay()) <= 3 }
            if (hit != null) pool.remove(hit)
            line.copy(matchedTxId = hit?.id)
        }
    }

    /** Thẻ của sao kê: tài liệu có 4 số cuối của thẻ nào. */
    fun guessCard(rows: List<String>, cards: List<CardEntity>): CardEntity? {
        val text = rows.joinToString(" ")
        return cards.firstOrNull { c -> Regex("""(?<!\d)${c.last4}(?!\d)""").containsMatchIn(text) }
    }

    // ---------------- Hoá đơn / ảnh biến động ----------------

    /** [credit]: tiền vào (dấu +), [cardLast4]: 4 số cuối thẻ thấy trong ảnh. */
    data class Receipt(
        val merchant: String?, val amount: Long?, val date: LocalDate?, val credit: Boolean = false, val cardLast4: String? = null,
        val time: java.time.LocalTime? = null,
    )

    private val TOTAL_WORDS = listOf(
        "so tien gd", "so tien giao dich", "so tien thanh toan", "so tien", "tong cong", "tong tien", "tong thanh toan",
        "can thanh toan", "khach phai tra", "phai thanh toan", "thanh tien", "thanh toan", "amount", "total", "tong",
    )
    /** Dòng số dư / dư nợ / hạn mức: không bao giờ là số tiền giao dịch. */
    private val BALANCE_WORDS = listOf(
        "so du", "sd:", "sd ", "du no", "han muc", "kha dung", "balance", "available", "con lai", "tien khach dua", "tien thua",
    )
    private val NOT_MERCHANT = listOf(
        "hoa don", "phieu", "ma so thue", "mst", "dia chi", "dc:", "dt:", "tel", "hotline", "ngay", "gio", "so:", "ban hang",
        "thu ngan", "receipt", "invoice", "www", "http", "thong bao", "bien dong", "so du", "so tien", "noi dung thong bao",
        "the [", "sd the", "visa", "mastercard",
    )
    private val ISO_DATE = Regex("""(?<!\d)(\d{4})-(\d{1,2})-(\d{1,2})(?!\d)""")
    private val CARD_MASK = Regex("""(?:\.{2,}|x{2,}|\*{2,}|•+)\s?(\d{4})(?!\d)""", RegexOption.IGNORE_CASE)
    private val DESCRIPTION = Regex("""^(?:noi dung|nd|mo ta|dien giai|tai|merchant|description)\s*[:\-]\s*""")

    fun parseReceipt(lines: List<String>, today: LocalDate): Receipt {
        val folded = lines.map { NotificationParser.fold(it) }
        fun isBalance(i: Int) = BALANCE_WORDS.any { folded[i].contains(it) }
        val usable = lines.indices.filter { !isBalance(it) }
        // 1. Số có dấu +/− rõ ràng (ảnh biến động số dư ghi "- 4,212,000" hoặc "+500,000")
        val signed = usable.firstNotNullOfOrNull { i ->
            Regex("""(^|[\s:\[(])([-+])\s?(\d{1,3}(?:[.,]\d{3})+|\d{4,})""").find(lines[i])?.let { m ->
                m.groupValues[3].filter(Char::isDigit).toLongOrNull()?.takeIf { it >= 1_000 }?.let { it to (m.groupValues[2] == "+") }
            }
        }
        // 2. Dòng có chữ "số tiền / tổng / thanh toán" (hoặc dòng ngay sau), không phải dòng số dư
        val keyword = TOTAL_WORDS.firstNotNullOfOrNull { word ->
            usable.filter { folded[it].contains(word) }.firstNotNullOfOrNull { i ->
                amounts(lines[i]).maxOfOrNull { it.first }
                    ?: lines.getOrNull(i + 1)?.takeIf { !isBalance(i + 1) }?.let { n -> amounts(n).maxOfOrNull { it.first } }
            }
        }
        // 3. Cuối cùng: số lớn nhất trên các dòng không phải số dư
        val largest = usable.flatMap { i -> amounts(lines[i]).map { it.first } }.filter { it < 1_000_000_000 }.maxOrNull()
        val amount = signed?.first ?: keyword ?: largest
        val credit = signed?.second ?: false

        val date = lines.firstNotNullOfOrNull { l ->
            ISO_DATE.find(l)?.let { m -> runCatching { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull() }
                ?: DATE.find(l)?.let { date(it, today.year) }
        }?.takeIf { !it.isAfter(today.plusDays(1)) }
        val last4 = lines.firstNotNullOfOrNull { CARD_MASK.find(it)?.groupValues?.get(1) }
        // Giờ trên cùng dòng với ngày (VD "2026-11-20 10:54:41")
        val time = lines.firstNotNullOfOrNull { l ->
            if (ISO_DATE.find(l) == null && DATE.find(l) == null) null
            else Regex("""(?<!\d)(\d{1,2}):(\d{2})(?::(\d{2}))?""").find(l)?.let { m ->
                runCatching { java.time.LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.getOrNull()
            }
        }

        // Nơi bán: ưu tiên dòng "Nội dung / Tại / Mô tả", sau đó dòng chữ đầu tiên không phải tiêu đề
        val described = lines.indices.firstNotNullOfOrNull { i ->
            DESCRIPTION.find(folded[i])?.let { m -> lines[i].substring(m.range.last + 1).trim().takeIf { it.length >= 2 } }
        }
        val merchant = described ?: lines.indices.firstOrNull { i ->
            val l = lines[i].trim()
            l.length >= 3 && l.count(Char::isLetter) >= 3 && NOT_MERCHANT.none { folded[i].contains(it) } &&
                amounts(l).isEmpty() && DATE.find(l) == null && ISO_DATE.find(l) == null
        }?.let { lines[it].trim() }
        return Receipt(merchant?.take(60), amount, date, credit, last4, time)
    }
}
