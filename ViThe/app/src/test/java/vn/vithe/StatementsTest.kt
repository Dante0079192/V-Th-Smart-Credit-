package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Statements
import java.time.LocalDate
import java.time.ZoneOffset

class StatementsTest {
    private val today = LocalDate.parse("2026-11-17")

    @Test fun parsesStatementRowsWithDifferentFormats() {
        val rows = listOf(
            "SAO KÊ THẺ TÍN DỤNG kỳ 19/10/2026 - 18/11/2026",
            "Ngày GD | Ngày ghi sổ | Mô tả | Số tiền",
            "05/11/2026 | 06/11/2026 | SHOPEE HCM | 832,300",
            "06/11 | 07/11 | BENH VIEN HONG NGOC HN | 1.540.000",
            "07/11/2026 THANH TOAN THE TU TK 0123 5.000.000 CR",
            "08/11/2026 HOAN TIEN GD SHOPEE 161,600",
            "09/11/2026 NETFLIX.COM USD 9.99 231,000.00",
            "Tổng chi tiêu trong kỳ 7.764.900",
        )
        val lines = Statements.parseStatement(rows, today)
        assertEquals(5, lines.size)
        assertEquals(LocalDate.parse("2026-11-05"), lines[0].date)
        assertEquals("SHOPEE HCM", lines[0].description)
        assertEquals(832_300L, lines[0].amount)
        assertEquals(TxType.EXPENSE, lines[0].type)
        assertEquals(LocalDate.parse("2026-11-06"), lines[1].date)     // năm suy ra từ tài liệu
        assertEquals(1_540_000L, lines[1].amount)
        assertEquals(TxType.PAYMENT, lines[2].type)
        assertEquals(5_000_000L, lines[2].amount)
        assertEquals(TxType.REFUND, lines[3].type)
        assertEquals(231_000L, lines[4].amount)                          // bỏ phần thập phân, lấy cột VND cuối
    }

    @Test fun matchesExistingTransactionsOnce() {
        val zone = ZoneOffset.UTC
        fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(zone).toEpochMilli()
        val existing = listOf(TransactionEntity(id = 9, cardId = 1, amount = 832_300, type = TxType.EXPENSE, merchant = "Shopee", time = at("2026-11-04")))
        val lines = listOf(
            Statements.Line(LocalDate.parse("2026-11-05"), "SHOPEE", 832_300, TxType.EXPENSE),
            Statements.Line(LocalDate.parse("2026-11-06"), "SHOPEE", 832_300, TxType.EXPENSE),
        )
        val m = Statements.match(lines, existing, 1, zone)
        assertEquals(9L, m[0].matchedTxId)
        assertNull(m[1].matchedTxId)                                     // một giao dịch chỉ khớp một dòng
    }

    @Test fun guessesCardByLast4() {
        val card = CardEntity(id = 3, bank = Bank.UOB, name = "UOB", last4 = "8843", creditLimit = 1, statementDay = 1, dueDays = 15)
        assertEquals(3L, Statements.guessCard(listOf("Số thẻ: 5xxx xxxx xxxx 8843"), listOf(card))?.id)
    }

    @Test fun readsReceiptTotalDateAndMerchant() {
        val lines = listOf(
            "HIGHLANDS COFFEE",
            "Địa chỉ: 12 Lý Thường Kiệt, Hà Nội",
            "HOÁ ĐƠN BÁN HÀNG",
            "Ngày: 15/11/2026 08:21",
            "Phin sữa đá x2 78.000",
            "Bánh mì 35.000",
            "Tổng cộng: 113.000",
            "Tiền khách đưa 200.000",
        )
        val r = Statements.parseReceipt(lines, today)
        assertEquals("HIGHLANDS COFFEE", r.merchant)
        assertEquals(113_000L, r.amount)
        assertEquals(LocalDate.parse("2026-11-15"), r.date)
    }

    @Test fun bankAlertScreenshotUsesSignedAmountNotBalance() {
        val lines = listOf(
            "Nội dung thông báo",
            "Thông báo biến động số dư",
            "MB VISA: SD THE [472615....4327]",
            "Ngày GD: [2026-11-20 10:54:41]",
            "Số tiền GD: - 4,212,000 VND",
            "Số dư khả dụng: 45,788,000 VND",
            "Nội dung: VNVC THANH TOAN",
        )
        val r = Statements.parseReceipt(lines, today.plusDays(5))
        assertEquals(4_212_000L, r.amount)
        assertEquals(false, r.credit)
        assertEquals(LocalDate.parse("2026-11-20"), r.date)
        assertEquals("4327", r.cardLast4)
        assertEquals("VNVC THANH TOAN", r.merchant)
    }

    @Test fun creditAlertIsMarkedAsMoneyIn() {
        val r = Statements.parseReceipt(listOf("TK 1234: +9,702,000 VND", "SD: 12,500,000 VND", "ND: Thanh toan the"), today)
        assertEquals(9_702_000L, r.amount)
        assertEquals(true, r.credit)
    }
}
