package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Billing
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Category
import vn.vithe.domain.CategoryReward
import vn.vithe.domain.RewardPeriod
import vn.vithe.domain.RewardPolicy
import vn.vithe.domain.Rewards
import vn.vithe.domain.SpendMilestone
import java.time.LocalDate
import java.time.ZoneOffset

/** Thể lệ Techcombank Everyday 2026: online nội địa 5%, online quốc tế 8%, từ 200k; chi 15tr nhân đôi tối đa 500k, 30tr tối đa 700k. */
class TcbEverydayTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.parse("2026-11-28")
    private fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(zone).toEpochMilli()
    private val of = { tx: TransactionEntity -> Categorizer.of(tx, emptyMap()) }

    private val policy = RewardPolicy(
        categories = listOf(CategoryReward(Category.ONLINE.name, 5.0)),
        overseasRate = 8.0,
        cap = 500_000,
        period = RewardPeriod.MONTH,
        milestones = listOf(
            SpendMilestone(15_000_000, 30_000_000, 500_000, matchBase = true),
            SpendMilestone(30_000_000, null, 700_000, matchBase = true),
        ),
        milestonePeriod = RewardPeriod.MONTH,
        minTxAmount = 200_000,
        onlineByChannel = true,
        installmentEarns = true,
    )
    private val card = CardEntity(
        id = 1, bank = Bank.TECHCOMBANK, name = "Everyday", last4 = "1744", creditLimit = 200_000_000, statementDay = 20, dueDays = 15,
        createdAt = at("2026-01-01"), rewardPolicy = RewardPolicy.encode(policy),
    )
    private fun tx(amount: Long, merchant: String, date: String = "2026-11-10", overseas: Boolean = false, online: Boolean? = null) =
        TransactionEntity(cardId = 1, amount = amount, type = TxType.EXPENSE, merchant = merchant, time = at(date), overseas = overseas, online = online)

    private fun estimate(txs: List<TransactionEntity>) = Rewards.estimate(policy, Billing.status(card, txs, today, zone), txs, of, today, zone)

    @Test fun bankExampleReachesSevenHundredThousand() {
        // Ví dụ trong thể lệ: online nội địa 2tr (100k), online quốc tế 4tr (320k), chi khác 26tr, tổng 32tr
        val e = estimate(listOf(tx(2_000_000, "Shopee"), tx(4_000_000, "AMAZON", overseas = true), tx(26_000_000, "Dien May Xanh")))
        assertEquals(700_000L, e.earned)
        assertEquals(280_000L, e.milestoneBonus)
    }

    @Test fun fifteenMillionDoublesUpToFiveHundredThousand() {
        val small = estimate(listOf(tx(2_000_000, "Shopee"), tx(14_000_000, "Dien May Xanh")))
        assertEquals(200_000L, small.earned)                    // 100k cơ bản, nhân đôi
        val big = estimate(listOf(tx(8_000_000, "Shopee"), tx(10_000_000, "Dien May Xanh")))
        assertEquals(500_000L, big.earned)                      // 400k nhân đôi = 800k, trần 500k
    }

    @Test fun belowFifteenMillionNoBonusAndSmallTxNotEarning() {
        val e = estimate(listOf(tx(2_000_000, "Shopee"), tx(150_000, "Shopee")))
        assertEquals(100_000L, e.earned)                        // khoản 150k dưới 200k không được tích
        assertEquals(13_000_000L - 150_000L, e.nextMilestone!!.first)
        assertEquals(100_000L, e.nextMilestone!!.second)        // đạt 15tr thì được thêm bằng số đã tích
    }

    @Test fun onlineInsuranceEarnsLikeOnlineShopping() {
        // Bảo hiểm 22.182.000 trả qua web: 5% = 1.109.100, trần cơ bản 500k; đã qua mốc 15tr, tổng tối đa 500k
        assertEquals(500_000L, estimate(listOf(tx(22_182_000, "Bao hiem Manulife", online = true))).earned)
        // Trả tại quầy (không online) thì không được tích
        assertEquals(0L, estimate(listOf(tx(22_182_000, "Bao hiem Manulife"))).earned)
        // Shopee đánh dấu không online (VD quẹt tại quầy) thì không được tích
        assertEquals(0L, estimate(listOf(tx(2_000_000, "Shopee", online = false))).earned)
    }
}
