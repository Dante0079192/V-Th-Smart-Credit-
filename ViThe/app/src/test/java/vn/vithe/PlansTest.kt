package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Category
import vn.vithe.domain.CategoryReward
import vn.vithe.domain.Plans
import vn.vithe.domain.RewardPeriod
import vn.vithe.domain.RewardPolicy
import java.time.LocalDate
import java.time.ZoneOffset

class PlansTest {
    private val zone = ZoneOffset.UTC
    private fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(zone).toEpochMilli()
    private val of = { t: TransactionEntity -> Categorizer.of(t, emptyMap()) }
    private fun card(id: Long, policy: RewardPolicy, fee: Long = 0, feeMonth: Int? = null) = CardEntity(
        id = id, bank = Bank.TECHCOMBANK, name = "C$id", last4 = "000$id", creditLimit = 200_000_000, statementDay = 20, dueDays = 15,
        createdAt = at("2026-01-01"), rewardPolicy = RewardPolicy.encode(policy), annualFee = fee, feeMonth = feeMonth,
    )
    private val online5 = card(1, RewardPolicy(categories = listOf(CategoryReward(Category.ONLINE.name, 5.0, 100_000)), period = RewardPeriod.MONTH))
    private val flat1 = card(2, RewardPolicy(baseRate = 1.0, period = RewardPeriod.MONTH))
    private fun spend(id: Long, cardId: Long, amount: Long, merchant: String, date: String) =
        TransactionEntity(id = id, cardId = cardId, amount = amount, type = TxType.EXPENSE, merchant = merchant, time = at(date))

    @Test fun nudgesBetterCardAfterSwipe() {
        val tx = spend(1, 2, 1_000_000, "Shopee", "2026-11-10")
        val n = Plans.afterSwipe(tx, listOf(online5, flat1), listOf(tx), of, zone)
        assertNotNull(n)
        assertEquals(1L, n!!.better.id)
        assertEquals(40_000L, n.extra)             // 50k ở thẻ 1 so với 10k ở thẻ 2
        // Đã quẹt đúng thẻ tốt nhất: không nhắc
        val right = tx.copy(cardId = 1)
        assertNull(Plans.afterSwipe(right, listOf(online5, flat1), listOf(right), of, zone))
    }

    @Test fun noNudgeWhenSwipedCardIsBuildingFeeWaiver() {
        val waiver = card(2, RewardPolicy(baseRate = 1.0, period = RewardPeriod.MONTH, feeWaiverSpend = 100_000_000), fee = 1_500_000, feeMonth = 10)
        val tx = spend(1, 2, 1_000_000, "Shopee", "2026-11-10")
        assertNull(Plans.afterSwipe(tx, listOf(online5, waiver), listOf(tx), of, zone))
    }

    @Test fun planSendsOverflowToNextCardAfterCap() {
        // 4tr Shopee mỗi tháng: thẻ 1 hoàn 5% trần 100k (đủ cho 2tr), phần còn lại sang thẻ 2
        val txs = (0 until 3).map { m -> spend(10L + m, 2, 4_000_000, "Shopee", LocalDate.parse("2026-08-20").plusMonths(m.toLong()).toString()) }
        val plan = Plans.build(listOf(online5, flat1), txs, of, LocalDate.parse("2026-11-01"), zone)
        val online = plan.allocations.filter { it.category == Category.ONLINE }
        assertEquals(1L, online.first().card!!.id)
        assertTrue(online.any { it.card?.id == 2L })
        assertTrue(plan.expectedReward > 0)
    }

    @Test fun goalsListMilestoneAndFeeWaiver() {
        val c = card(3, RewardPolicy(baseRate = 1.0, period = RewardPeriod.MONTH, feeWaiverSpend = 50_000_000), fee = 1_000_000, feeMonth = 12)
        val goals = Plans.goals(listOf(c), listOf(spend(1, 3, 10_000_000, "Shopee", "2026-11-05")), of, LocalDate.parse("2026-11-10"), zone)
        val fee = goals.single { it.kind == Plans.GoalKind.FEE_WAIVER }
        assertEquals(40_000_000L, fee.need)
        assertEquals(40_000_000L, fee.perMonth)    // còn 1 tháng tới tháng thu phí 12
    }
}
