package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.CreditKind
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Billing
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Category
import vn.vithe.domain.CategoryReward
import vn.vithe.domain.Efficiency
import vn.vithe.domain.Refunds
import vn.vithe.domain.RewardPeriod
import vn.vithe.domain.RewardPolicy
import vn.vithe.domain.Rewards
import java.time.LocalDate
import java.time.ZoneOffset

class RefundsTest {
    private val zone = ZoneOffset.UTC
    private fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(zone).toEpochMilli()
    private val of = { t: TransactionEntity -> Categorizer.of(t, emptyMap()) }
    private val online5 = RewardPolicy(categories = listOf(CategoryReward(Category.ONLINE.name, 5.0)), period = RewardPeriod.MONTH)
    private val card = CardEntity(
        id = 1, bank = Bank.TECHCOMBANK, name = "TCB", last4 = "1111", creditLimit = 100_000_000, statementDay = 20, dueDays = 15,
        createdAt = at("2026-01-01"), rewardPolicy = RewardPolicy.encode(online5),
    )

    private fun spend(id: Long, amount: Long, date: String, merchant: String = "Shopee", cardId: Long = 1) =
        TransactionEntity(id = id, cardId = cardId, amount = amount, type = TxType.EXPENSE, merchant = merchant, time = at(date))

    private fun credit(id: Long, amount: Long, date: String, merchant: String = "", kind: CreditKind? = null, refundOf: Long? = null) =
        TransactionEntity(
            id = id, cardId = 1, amount = amount, type = TxType.REFUND, merchant = merchant, time = at(date),
            creditKind = kind?.name, refundOf = refundOf,
        )

    private fun earned(txs: List<TransactionEntity>, day: String): Long {
        val d = LocalDate.parse(day)
        return Rewards.estimate(online5, Billing.status(card, txs, d, zone), txs, of, d, zone).earned
    }

    @Test fun exactAmountMatchAsksTheUser() {
        val txs = listOf(spend(1, 500_000, "2026-10-20"), spend(2, 300_000, "2026-10-25"), credit(3, 500_000, "2026-11-02"))
        assertEquals(listOf(1L), Refunds.exactMatches(txs[2], txs).map { it.tx.id })
        assertTrue(Refunds.needsAnswer(txs[2], txs))
        // Đã trả lời thì không hỏi nữa
        assertFalse(Refunds.needsAnswer(txs[2].copy(creditKind = CreditKind.OTHER.name), txs))
        // Không khớp số tiền đơn nào thì không hỏi
        assertFalse(Refunds.needsAnswer(credit(4, 123_000, "2026-11-02"), txs))
    }

    @Test fun candidatesPreferExactAmountThenSameMerchant() {
        val txs = listOf(
            spend(1, 900_000, "2026-10-28", "Lazada"), spend(2, 400_000, "2026-10-20", "Shopee"),
            spend(3, 400_000, "2026-10-10", "Tiki"), spend(4, 50_000, "2026-06-01", "Shopee"), // quá 90 ngày
        )
        val refund = credit(5, 400_000, "2026-11-01", "Shopee")
        assertEquals(listOf(2L, 3L, 1L), Refunds.candidates(refund, txs + refund).map { it.tx.id })
    }

    @Test fun linkedRefundReducesTheOriginalPurchasesMonth() {
        val buy = spend(1, 1_000_000, "2026-10-20")
        val refund = credit(2, 1_000_000, "2026-11-03", kind = CreditKind.MERCHANT_REFUND, refundOf = 1)
        val unclassified = refund.copy(creditKind = null, refundOf = null)
        // Chưa phân loại: tháng 10 vẫn 50k, khoản hoàn bị trừ vào tháng 11
        assertEquals(50_000L, earned(listOf(buy, unclassified), "2026-10-31"))
        // Đã ghép: tháng 10 về 0, tháng 11 không bị trừ
        assertEquals(0L, earned(listOf(buy, refund), "2026-10-31"))
        assertEquals(10_000L, earned(listOf(buy, refund, spend(3, 200_000, "2026-11-04")), "2026-11-05"))
        // Dư nợ vẫn theo số tiền gốc
        assertEquals(0L, Billing.status(card, listOf(buy, refund), LocalDate.parse("2026-11-05"), zone).currentDebt)
    }

    @Test fun partialRefundsAddUp() {
        val txs = listOf(
            spend(1, 1_000_000, "2026-10-05"),
            credit(2, 300_000, "2026-10-10", kind = CreditKind.MERCHANT_REFUND, refundOf = 1),
            credit(3, 200_000, "2026-10-12", kind = CreditKind.MERCHANT_REFUND, refundOf = 1),
        )
        assertEquals(500_000L, Refunds.refundedById(txs)[1])
        assertEquals(25_000L, earned(txs, "2026-10-31"))
        assertEquals(mapOf(1L to 25_000L), Efficiency.rewardsByTx(listOf(card), txs, txs, of, zone))
        // Còn 500k chưa hoàn: khoản hoàn 500k tiếp theo khớp đúng số còn lại
        assertEquals(listOf(1L), Refunds.exactMatches(credit(4, 500_000, "2026-10-20"), txs).map { it.tx.id })
    }

    @Test fun fullyRefundedOrderEarnsNothing() {
        val txs = listOf(spend(1, 400_000, "2026-10-05"), credit(2, 400_000, "2026-10-06", kind = CreditKind.MERCHANT_REFUND, refundOf = 1))
        assertEquals(mapOf(1L to 0L), Efficiency.rewardsByTx(listOf(card), txs, txs, of, zone))
    }

    @Test fun cashbackAndOtherCreditsDoNotReduceSpend() {
        val buy = spend(1, 1_000_000, "2026-10-05")
        assertEquals(50_000L, earned(listOf(buy, credit(2, 50_000, "2026-10-20", kind = CreditKind.CASHBACK)), "2026-10-31"))
        assertEquals(50_000L, earned(listOf(buy, credit(2, 50_000, "2026-10-20", kind = CreditKind.OTHER)), "2026-10-31"))
    }

    @Test fun paymentWithExactAmountIsAlsoAsked() {
        // MB ghi "Hoàn hạn mức thẻ" cho cả trả nợ và hoàn đơn
        val buy = spend(1, 18_000, "2026-11-03")
        val credit = TransactionEntity(id = 2, cardId = 1, amount = 18_000, type = TxType.PAYMENT, merchant = "Hoàn hạn mức thẻ", time = at("2026-11-05"))
        assertTrue(Refunds.needsAnswer(credit, listOf(buy, credit)))
        assertFalse(Refunds.needsAnswer(credit.copy(creditKind = CreditKind.OTHER.name), listOf(buy, credit)))
    }

    @Test fun rewardsGroupedByCategory() {
        val txs = listOf(spend(1, 1_000_000, "2026-10-05"), spend(2, 500_000, "2026-10-06", "Highlands"), spend(3, 200_000, "2026-09-30"))
        val oct = vn.vithe.domain.Reports.range(vn.vithe.domain.ReportUnit.MONTH, LocalDate.parse("2026-10-15"))
        val r = Efficiency.rewardsByCategory(listOf(card), txs, oct, of, zone)
        assertEquals(50_000L, r[Category.ONLINE])
        assertEquals(0L, r[Category.FOOD])
    }

    @Test fun recognisesCashbackText() {
        assertTrue(Refunds.looksLikeCashback("TCB: +50,000 VND Hoàn tiền ưu đãi thẻ Visa Everyday"))
        assertTrue(Refunds.looksLikeCashback("CASHBACK 1234"))
        assertFalse(Refunds.looksLikeCashback("Hoàn tiền giao dịch SHOPEE"))
    }
}
