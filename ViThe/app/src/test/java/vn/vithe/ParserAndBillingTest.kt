package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Billing
import vn.vithe.parser.NotificationParser
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Mẫu thông báo dưới đây là giả lập theo dạng phổ biến; mẫu thật của từng ngân hàng ở RealBankSamplesTest.
 * Khi có mẫu thật (tab Cài đặt > Nhật ký), thêm vào đây để giữ bộ đọc luôn đúng.
 */
class ParserAndBillingTest {

    @Test fun expenseWithMinusSign() {
        val p = NotificationParser.parse("TK the tin dung 4221xxxx1234|GD: -1,250,000VND 28/10/26 10:20|SD: 15,000,000VND|ND: SHOPEE")!!
        assertEquals(1_250_000L, p.amount)
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals("1234", p.last4)
        assertTrue(p.isCreditCard)
    }

    @Test fun vietnameseWithDiacritics() {
        val p = NotificationParser.parse("Thẻ tín dụng ****5678 vừa thanh toán 350.000 VNĐ tại GRAB lúc 09:15 28/10")!!
        assertEquals(350_000L, p.amount)
        assertEquals("5678", p.last4)
        assertEquals("GRAB", p.merchant)
    }

    @Test fun englishWithDecimals() {
        val p = NotificationParser.parse("Your credit card ending 9012 was charged VND 2,000,000.00 at HIGHLANDS COFFEE on 28/10")!!
        assertEquals(2_000_000L, p.amount)
        assertEquals("9012", p.last4)
        assertEquals("HIGHLANDS COFFEE", p.merchant)
    }

    @Test fun refundAndPayment() {
        val refund = NotificationParser.parse("Hoàn tiền 50,000 VND vào thẻ tín dụng *1234")!!
        assertEquals(TxType.REFUND, refund.type)
        assertEquals("1234", refund.last4)
        assertEquals(TxType.PAYMENT, NotificationParser.parse("Thẻ tín dụng *1234 +5,000,000 VND. Thanh toan du no")!!.type)
    }

    @Test fun skipsBalanceAndOtp() {
        assertEquals(200_000L, NotificationParser.parse("So du: 9,000,000 VND. GD -200,000 VND")!!.amount)
        assertNull(NotificationParser.parse("Ma OTP cua ban la 123456 cho giao dich 500,000 VND"))
    }

    @Test fun statementAndDueDate() {
        val card = CardEntity(bank = Bank.MB, name = "Test", last4 = "1234", creditLimit = 50_000_000, statementDay = 20, dueDays = 15)
        fun at(date: String) = LocalDate.parse(date).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val txs = listOf(
            TransactionEntity(cardId = 0, amount = 1_000_000, type = TxType.EXPENSE, time = at("2026-10-10")), // kỳ đã chốt 20/10
            TransactionEntity(cardId = 0, amount = 300_000, type = TxType.EXPENSE, time = at("2026-10-25")),   // kỳ hiện tại
        )
        val s = Billing.status(card, txs, LocalDate.parse("2026-10-28"), ZoneOffset.UTC)
        assertEquals(LocalDate.parse("2026-10-20"), s.lastStatementDate)
        assertEquals(LocalDate.parse("2026-11-04"), s.dueDate)
        assertEquals(1_000_000L, s.amountDue)
        assertEquals(300_000L, s.cycleSpending)
        assertEquals(1_300_000L, s.currentDebt)

        val paid = Billing.status(
            card,
            txs + TransactionEntity(cardId = 0, amount = 1_000_000, type = TxType.PAYMENT, time = at("2026-10-27")),
            LocalDate.parse("2026-10-28"), ZoneOffset.UTC,
        )
        assertTrue(paid.isPaid)
    }

    @Test fun shortMonthStatementDay() {
        assertEquals(LocalDate.parse("2026-02-28"), Billing.statementOnOrBefore(31, LocalDate.parse("2026-03-15")))
    }
}
