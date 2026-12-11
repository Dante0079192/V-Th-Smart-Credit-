package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Billing
import vn.vithe.domain.Direction
import vn.vithe.domain.Insights
import vn.vithe.domain.Period
import vn.vithe.domain.TxFilter
import vn.vithe.ui.CardNetwork
import vn.vithe.ui.CardStyle
import java.time.LocalDate
import java.time.ZoneOffset

class InsightsAndFilterTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.parse("2026-10-30")

    private fun at(date: String) = LocalDate.parse(date).atTime(12, 0).toInstant(zone).toEpochMilli()
    private fun card(id: Long, statementDay: Int, dueDays: Int = 15, limit: Long = 50_000_000) =
        CardEntity(id = id, bank = Bank.MB, name = "Thẻ $id", last4 = "000$id", creditLimit = limit, statementDay = statementDay, dueDays = dueDays)

    @Test fun swipeAdvicePrefersCardThatJustClosed() {
        // Hôm nay 30/10: thẻ chốt ngày 29 vừa chốt hôm qua -> giao dịch hôm nay vào sao kê 29/11, hạn 14/12
        val justClosed = Billing.status(card(1, 29), emptyList(), today, zone)
        val closingSoon = Billing.status(card(2, 31), emptyList(), today, zone)
        val advice = Insights.swipeAdvice(listOf(closingSoon, justClosed), today)
        assertEquals(1L, advice.first().status.card.id)
        assertEquals(LocalDate.parse("2026-11-29"), advice.first().statementDate)
        assertEquals(LocalDate.parse("2026-12-14"), advice.first().dueDate)
        assertEquals(45L, advice.first().freeDays)
        // Thẻ chốt 31/10: giao dịch hôm nay lên sao kê ngay ngày mai
        assertEquals(LocalDate.parse("2026-10-31"), advice.last().statementDate)
        assertEquals(16L, advice.last().freeDays)
    }

    @Test fun statementOnOrAfterIncludesToday() {
        assertEquals(today, Billing.statementOnOrAfter(30, today))
        assertEquals(LocalDate.parse("2026-11-30"), Billing.statementOnOrAfter(31, LocalDate.parse("2026-11-15")))
    }

    @Test fun monthSpendingNetsRefundsAndComparesSamePeriod() {
        val txs = listOf(
            TransactionEntity(cardId = 1, amount = 1_000_000, type = TxType.EXPENSE, time = at("2026-10-05")),
            TransactionEntity(cardId = 2, amount = 500_000, type = TxType.EXPENSE, time = at("2026-10-20")),
            TransactionEntity(cardId = 1, amount = 100_000, type = TxType.REFUND, time = at("2026-10-21")),
            TransactionEntity(cardId = 1, amount = 9_000_000, type = TxType.PAYMENT, time = at("2026-10-22")), // không tính
            TransactionEntity(cardId = null, amount = 7_000_000, type = TxType.EXPENSE, time = at("2026-10-22")), // chưa gán thẻ
            TransactionEntity(cardId = 1, amount = 700_000, type = TxType.EXPENSE, time = at("2026-09-10")),
            TransactionEntity(cardId = 1, amount = 300_000, type = TxType.EXPENSE, time = at("2026-09-30")), // vẫn trong 1→30
        )
        val s = Insights.monthSpending(txs, today, zone)
        assertEquals(1_400_000L, s.total)
        assertEquals(1_000_000L, s.lastMonthSamePeriod)
        assertEquals(40, s.changePercent)
        assertEquals(listOf(1L to 900_000L, 2L to 500_000L), s.byCard)
    }

    @Test fun topMerchantsGroupsVariants() {
        val txs = listOf(
            TransactionEntity(cardId = 1, amount = 44_402, type = TxType.EXPENSE, merchant = "Grab* KVLRMCBE5KLA-G-7", time = at("2026-10-29")),
            TransactionEntity(cardId = 1, amount = 30_000, type = TxType.EXPENSE, merchant = "GRAB", time = at("2026-10-28")),
            TransactionEntity(cardId = 1, amount = 10_080_000, type = TxType.EXPENSE, merchant = "Shopee", time = at("2026-10-29")),
            TransactionEntity(cardId = 1, amount = 1, type = TxType.EXPENSE, merchant = "Old", time = at("2026-09-29")),
        )
        val top = Insights.topMerchants(txs, today, zone)
        assertEquals(listOf("Shopee", "Grab"), top.map { it.name }.let { listOf(it[0], it[1].let { n -> if (n.equals("GRAB", true)) "Grab" else n }) })
        assertEquals(74_402L, top[1].total)
        assertEquals(2, top[1].count)
    }

    @Test fun filterBySearchCardDirectionAndPeriod() {
        val txs = listOf(
            TransactionEntity(id = 1, cardId = 1, amount = 44_402, type = TxType.EXPENSE, merchant = "Grab", time = at("2026-10-30")),
            TransactionEntity(id = 2, cardId = 2, amount = 1_000, type = TxType.PAYMENT, merchant = "Thanh toán dư nợ", time = at("2026-10-29")),
            TransactionEntity(id = 3, cardId = 1, amount = 5_000, type = TxType.REFUND, note = "hoàn tiền phở", time = at("2026-10-10")),
            TransactionEntity(id = 4, cardId = 2, amount = 9_000, type = TxType.EXPENSE, merchant = "Shopee", time = at("2026-09-30")),
        )
        fun ids(f: TxFilter, cycles: Map<Long, LocalDate> = emptyMap()) = f.apply(txs, today, zone, cycles).map { it.id }

        assertEquals(listOf(1L, 2L, 3L, 4L), ids(TxFilter()))
        assertEquals(listOf(3L), ids(TxFilter(query = "pho")))               // tìm không dấu trong ghi chú
        assertEquals(listOf(2L), ids(TxFilter(query = "THANH TOAN")))
        assertEquals(listOf(1L, 3L), ids(TxFilter(cardIds = setOf(1))))
        assertEquals(listOf(1L, 4L), ids(TxFilter(direction = Direction.OUT)))
        assertEquals(listOf(2L, 3L), ids(TxFilter(direction = Direction.IN)))
        assertEquals(listOf(1L), ids(TxFilter(period = Period.TODAY)))
        assertEquals(listOf(1L, 2L), ids(TxFilter(period = Period.LAST_7_DAYS)))
        assertEquals(listOf(1L, 2L, 3L), ids(TxFilter(period = Period.THIS_MONTH)))
        assertEquals(
            listOf(3L, 4L),
            ids(TxFilter(period = Period.CUSTOM, customFrom = LocalDate.parse("2026-09-30"), customTo = LocalDate.parse("2026-10-10"))),
        )
        // Kỳ sao kê: thẻ 1 bắt đầu kỳ 21/10, thẻ 2 bắt đầu kỳ 30/10
        assertEquals(
            listOf(1L),
            ids(TxFilter(period = Period.CURRENT_CYCLE), mapOf(1L to LocalDate.parse("2026-10-21"), 2L to LocalDate.parse("2026-10-30"))),
        )
        assertFalse(TxFilter().isActive)
        assertTrue(TxFilter(query = "x").isActive)
    }

    @Test fun cardStyleAndNetworkHints() {
        assertEquals(CardStyle.BLACK, CardStyle.suggest("UOB PRVI Miles"))
        assertEquals(CardStyle.BLACK, CardStyle.suggest("Visa Infinite"))
        assertEquals(CardStyle.SILVER, CardStyle.suggest("Techcombank Visa Platinum"))
        assertEquals(CardStyle.GOLD, CardStyle.suggest("MB JCB Gold"))
        assertNull(CardStyle.suggest("Thẻ của mẹ"))
        assertEquals(CardNetwork.VISA, CardNetwork.suggest("MB Visa"))
        assertEquals(CardNetwork.JCB, CardNetwork.suggest("MB JCB"))
        assertEquals(CardNetwork.MASTERCARD, CardNetwork.suggest("World Mastercard"))
        assertNull(CardNetwork.suggest("PRVI Miles"))
    }

    @Test fun renewalAndFeeReminders() {
        val c = card(1, 20).copy(expiryMonth = 11, expiryYear = 2026, annualFee = 1_499_000, feeMonth = 12)
        assertEquals(LocalDate.parse("2026-11-30"), Insights.expiryDate(c))
        assertEquals(LocalDate.parse("2026-12-01"), Insights.nextFeeDate(c, today))
        assertEquals(LocalDate.parse("2027-01-01"), Insights.nextFeeDate(c.copy(feeMonth = 1), today))
        assertEquals(LocalDate.parse("2026-10-01"), Insights.nextFeeDate(c.copy(feeMonth = 10), today))

        // Còn đúng 31 ngày đến hết hạn, 32 ngày đến tháng thu phí: chưa nhắc với mốc 30
        assertTrue(Insights.renewalMessages(c, today, 30) { "$it" }.isEmpty())
        // 31/10: còn 30 ngày đến hết hạn
        val oct31 = Insights.renewalMessages(c, LocalDate.parse("2026-10-31"), 30) { "$it" }
        assertEquals(1, oct31.size)
        assertTrue(oct31[0].contains("30 ngày"))
        // 24/11: còn 7 ngày đến tháng thu phí và 6 ngày đến hết hạn -> chỉ nhắc phí
        val nov24 = Insights.renewalMessages(c, LocalDate.parse("2026-11-24"), 30) { "$it" }
        assertEquals(listOf(true), nov24.map { it.contains("phí thường niên 1499000") })
        // Chọn nhắc trước 7 ngày thì không nhắc ở mốc 30
        assertTrue(Insights.renewalMessages(c, LocalDate.parse("2026-10-31"), 7) { "$it" }.isEmpty())
    }

    @Test fun bankCatalogOnlyAutoReadsSupportedBanks() {
        assertTrue(Bank.entries.size > 30)
        assertEquals(setOf(Bank.MB, Bank.TECHCOMBANK, Bank.UOB, Bank.VPBANK, Bank.HSBC), Bank.entries.filter { it.autoRead }.toSet())
        assertNull(Bank.detect("com.vietcombank", "Vietcombank"))
        assertNull(Bank.detect("mobile.acb.com.vn", "ACB ONE"))
        assertEquals(Bank.MB, Bank.detect("com.mbmobile", "MB Bank"))
    }
}
