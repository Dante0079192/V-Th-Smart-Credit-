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
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Category
import vn.vithe.domain.CategoryReward
import vn.vithe.domain.RewardKind
import vn.vithe.domain.RewardPeriod
import vn.vithe.domain.RewardPolicy
import vn.vithe.domain.RewardTier
import vn.vithe.domain.Rewards
import vn.vithe.domain.SpendMilestone
import java.time.LocalDate
import java.time.ZoneOffset

class RewardsTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.parse("2026-10-30")
    private fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(zone).toEpochMilli()
    private val of = { tx: TransactionEntity -> Categorizer.of(tx, emptyMap()) }

    /** Thẻ chốt sao kê ngày 20: kỳ hiện tại 21/10 → 20/11. */
    private fun card(id: Long, policy: RewardPolicy?, limit: Long = 50_000_000) = CardEntity(
        id = id, bank = Bank.HSBC, name = "Thẻ $id", last4 = "000$id", creditLimit = limit, statementDay = 20, dueDays = 15,
        rewardPolicy = policy?.let(RewardPolicy::encode),
    )
    private fun status(c: CardEntity, txs: List<TransactionEntity>) = Billing.status(c, txs.filter { it.cardId == c.id }, today, zone)
    private fun spend(card: Long, amount: Long, merchant: String, date: String = "2026-10-25", type: TxType = TxType.EXPENSE) =
        TransactionEntity(cardId = card, amount = amount, type = type, merchant = merchant, time = at(date))

    @Test fun categoryRatesCapsExclusionsAndRefunds() {
        val policy = RewardPolicy(
            baseRate = 0.5,
            categories = listOf(CategoryReward(Category.FOOD.name, 5.0, cap = 100_000)),
            excluded = setOf(Category.INSURANCE.name),
            cap = 600_000,
        )
        val c = card(1, policy)
        val txs = listOf(
            spend(1, 3_000_000, "Highlands Coffee"),            // 5% = 150.000 -> trần danh mục 100.000
            spend(1, 200_000, "Highlands Coffee", type = TxType.REFUND),
            spend(1, 2_000_000, "Shopee"),                      // 0,5% = 10.000
            spend(1, 17_000_000, "MANULIFE VIETNAM"),           // bảo hiểm: không tính
            spend(1, 9_000_000, "Shopee", date = "2026-10-15"), // kỳ trước: không tính
            spend(1, 5_000_000, "", type = TxType.PAYMENT),
        )
        val e = Rewards.estimate(policy, status(c, txs), txs, of, today, zone)
        assertEquals(LocalDate.parse("2026-10-21"), e.periodStart)
        assertEquals(LocalDate.parse("2026-11-20"), e.periodEnd)
        assertEquals(4_800_000L, e.eligibleSpend)
        assertEquals(110_000L, e.earned)
        assertEquals(490_000L, e.capRemaining)
    }

    @Test fun tiersMinSpendAndCycleCap() {
        val policy = RewardPolicy(
            baseRate = 0.3, tiers = listOf(RewardTier(5_000_000, 1.0), RewardTier(15_000_000, 2.0)),
            cap = 150_000, minSpend = 3_000_000,
        )
        val c = card(1, policy)
        val small = listOf(spend(1, 2_000_000, "Shopee"))
        val e1 = Rewards.estimate(policy, status(c, small), small, of, today, zone)
        assertEquals(0L, e1.earned)                      // chưa đủ chi tối thiểu
        assertEquals(1_000_000L, e1.minSpendRemaining)
        assertEquals(3_000_000L to 1.0, e1.nextTier)

        val mid = listOf(spend(1, 8_000_000, "Shopee"))
        val e2 = Rewards.estimate(policy, status(c, mid), mid, of, today, zone)
        assertEquals(80_000L, e2.earned)                 // bậc 1% cho cả 8tr
        assertEquals(7_000_000L to 2.0, e2.nextTier)

        val big = listOf(spend(1, 20_000_000, "Shopee"))
        val e3 = Rewards.estimate(policy, status(c, big), big, of, today, zone)
        assertEquals(150_000L, e3.earned)                // 2% = 400.000 nhưng trần 150.000
        assertTrue(e3.capReached)
        assertNull(e3.nextTier)
    }

    @Test fun milesWithValueAndMonthPeriod() {
        val policy = RewardPolicy(
            kind = RewardKind.POINTS, baseRate = 1.0, unitSpend = 20_000, pointValue = 300.0,
            categories = listOf(CategoryReward(Category.TRAVEL.name, 3.0)), period = RewardPeriod.MONTH,
        )
        val c = card(1, policy)
        val txs = listOf(
            spend(1, 1_000_000, "Shopee", date = "2026-10-02"),     // 50 dặm (tháng này, dù khác kỳ sao kê)
            spend(1, 2_000_000, "Vietnam Airlines"),                // 300 dặm
        )
        val e = Rewards.estimate(policy, status(c, txs), txs, of, today, zone)
        assertEquals(LocalDate.parse("2026-10-01"), e.periodStart)
        assertEquals(350L, e.earned)
        assertEquals(105_000L, e.valueVnd)
    }

    @Test fun recommendRanksByExtraRewardThenFreeDays() {
        val food5 = card(1, RewardPolicy(baseRate = 0.5, categories = listOf(CategoryReward(Category.FOOD.name, 5.0, cap = 100_000))))
        val flat1 = card(2, RewardPolicy(baseRate = 1.0)).copy(statementDay = 28)   // chốt 28/11 -> miễn lãi lâu hơn thẻ 1
        val none = card(3, null)
        val tiny = card(4, RewardPolicy(baseRate = 10.0), limit = 500_000)   // không đủ hạn mức
        val txs = listOf(spend(1, 1_600_000, "Highlands"))  // thẻ 1 đã hoàn 80.000, chỉ còn 20.000 đến trần ăn uống
        val statuses = listOf(food5, flat1, none, tiny).map { status(it, txs) }

        val food = Rewards.recommend(statuses, txs, of, Category.FOOD, 2_000_000, today, zone)
        assertEquals(listOf(2L, 1L, 3L), food.map { it.status.card.id })   // cùng +20.000, thẻ 2 miễn lãi 44 ngày > 36 ngày
        assertEquals(20_000L, food[0].extraVnd)
        assertEquals(20_000L, food[1].extraVnd)
        assertTrue(food[0].freeDays > food[1].freeDays)
        assertEquals("Chưa thiết lập ưu đãi", food[2].note)

        val online = Rewards.recommend(statuses, txs, of, Category.ONLINE, 2_000_000, today, zone)
        assertEquals(2L, online.first().status.card.id)
        assertEquals(20_000L, online.first().extraVnd)
    }

    @Test fun feeWaiverProgress() {
        val policy = RewardPolicy(baseRate = 0.5, feeWaiverSpend = 50_000_000)
        val c = card(1, policy).copy(feeMonth = 12)
        val txs = listOf(spend(1, 20_000_000, "Shopee", date = "2026-03-01"), spend(1, 5_000_000, "Shopee", date = "2025-11-30"))
        val w = Rewards.feeWaiver(c, policy, txs, today, zone)!!
        assertEquals(LocalDate.parse("2026-12-01"), w.deadline)
        assertEquals(20_000_000L, w.spent)          // 30/11/2025 nằm ngoài 12 tháng
        assertEquals(30_000_000L, w.remaining)
    }

    @Test fun feeWaiverOpeningReplacesEarlierTransactions() {
        val policy = RewardPolicy(feeWaiverSpend = 100_000_000, feeWaiverOpening = 60_000_000, feeWaiverOpeningDate = "2026-10-15")
        val c = card(1, policy).copy(feeMonth = 12)
        val txs = listOf(
            spend(1, 20_000_000, "Bệnh viện", date = "2026-10-10"),   // đã nằm trong số nhập tay
            spend(1, 5_000_000, "Shopee", date = "2026-10-20"),
        )
        val w = Rewards.feeWaiver(c, policy, txs, today, zone)!!
        assertEquals(65_000_000L, w.spent)
        assertEquals(60_000_000L, w.opening)
        // Sang năm phí mới thì số nhập tay hết hiệu lực
        val next = Rewards.feeWaiver(c, policy, txs, LocalDate.parse("2027-01-05"), zone)!!
        assertEquals(0L, next.opening)
        assertEquals(0L, next.spent)                 // năm phí 12/2026–11/2027 chưa có giao dịch
    }

    @Test fun swipeThatCompletesFeeWaiverRanksFirst() {
        val mb = card(1, RewardPolicy(feeWaiverSpend = 100_000_000, feeWaiverOpening = 90_000_000, feeWaiverOpeningDate = "2026-10-29"))
            .copy(feeMonth = 12, annualFee = 1_500_000)
        val uob = card(2, RewardPolicy(baseRate = 1.0))
        val statuses = listOf(mb, uob).map { status(it, emptyList()) }
        val big = Rewards.recommend(statuses, emptyList(), of, Category.HEALTH, 12_000_000, today, zone)
        assertEquals(1L, big.first().status.card.id)
        assertTrue(big.first().waivesFee)
        // Chưa đủ: vẫn xếp theo tiền hoàn, MB chỉ được nhắc
        val small = Rewards.recommend(statuses, emptyList(), of, Category.HEALTH, 2_000_000, today, zone)
        assertEquals(2L, small.first().status.card.id)
        val hint = Rewards.feeWaiverHint(statuses, emptyList(), 2L, today, zone)!!
        assertEquals(10_000_000L, hint.remaining)
    }

    @Test fun quickQuestionParsing() {
        assertEquals(Rewards.Question(Category.FOOD, 2_000_000), Rewards.parseQuestion("2tr ăn uống"))
        assertEquals(Rewards.Question(Category.TRANSPORT, 500_000), Rewards.parseQuestion("500k Grab"))
        assertEquals(Rewards.Question(Category.ONLINE, 1_200_000), Rewards.parseQuestion("Shopee 1.200.000"))
        assertEquals(Rewards.Question(Category.TRAVEL, 2_500_000), Rewards.parseQuestion("2,5 triệu đặt vé Vietnam Airlines"))
        assertEquals(Rewards.Question(Category.SHOPPING, 300_000), Rewards.parseQuestion("300k mua sắm"))
        assertEquals(Rewards.Question(null, null), Rewards.parseQuestion(""))
    }

    @Test fun groupCapSharedAcrossCategories() {
        // Ăn uống + Mua sắm online hoàn 2%, tối đa 400.000 cho cả hai; còn lại 0,5%
        val policy = RewardPolicy(
            baseRate = 0.5,
            categories = listOf(CategoryReward(listOf(Category.FOOD.name, Category.ONLINE.name), 2.0, 400_000)),
        )
        val c = card(1, policy)
        val txs = listOf(
            spend(1, 15_000_000, "Highlands Coffee"),  // 300.000
            spend(1, 10_000_000, "Shopee"),            // 200.000 -> nhóm 500.000, trần 400.000
            spend(1, 4_000_000, "Grab"),               // di chuyển 0,5% = 20.000
        )
        val e = Rewards.estimate(policy, status(c, txs), txs, of, today, zone)
        assertEquals(420_000L, e.earned)
        val g = e.groups.single()
        assertEquals(25_000_000L, g.spend)
        assertEquals(400_000L, g.earned)
        assertEquals(500_000L, g.earnedBeforeCap)
        assertTrue(g.capReached)
        // Trần chia lại theo tỷ lệ cho từng danh mục: 300/500 và 200/500 của 400.000
        assertEquals(240_000L, e.byCategory.first { it.first == Category.FOOD }.second)
        assertEquals(160_000L, e.byCategory.first { it.first == Category.ONLINE }.second)

        // Gợi ý: nhóm đã chạm trần thì quẹt thêm ăn uống không được thêm gì
        val rec = Rewards.recommend(listOf(status(c, txs)), txs, of, Category.FOOD, 1_000_000, today, zone).single()
        assertEquals(0L, rec.extra)
        assertEquals("Nhóm Ăn uống đã chạm trần", rec.note)
    }

    @Test fun readsOldSingleCategoryFormat() {
        val old = """{"baseRate":0.5,"categories":[{"category":"FOOD","rate":5.0,"cap":100000}]}"""
        val p = RewardPolicy.decode(old)!!
        assertEquals(listOf(Category.FOOD.name), p.categories.single().allCategories)
        assertEquals(5.0, p.categories.single().rate, 0.0)
        assertEquals(100_000L, p.categories.single().cap)
    }

    @Test fun bestByCategoryUsesRemainingCapAndSpendOrder() {
        val tcb = card(1, RewardPolicy(categories = listOf(CategoryReward(Category.ONLINE.name, 5.0, 100_000))))
        val mb = card(2, RewardPolicy(categories = listOf(CategoryReward(Category.ONLINE.name, 2.0, 400_000), CategoryReward(Category.FOOD.name, 10.0))))
        val miles = card(3, RewardPolicy(kind = RewardKind.POINTS, baseRate = 1.0, unitSpend = 25_000, pointValue = 150.0))
        val txs = listOf(spend(1, 1_000_000, "Shopee"))
        val st = listOf(tcb, mb, miles).map { status(it, txs) }
        val picks = Rewards.bestByCategory(st, txs, of, today, zone)
        assertEquals(Category.ONLINE, picks.first().category)        // danh mục đã chi lên đầu
        assertEquals(1L, picks.first().recommendation!!.status.card.id)
        assertEquals(5.0, picks.first().ratePercent, 0.001)
        assertEquals(50_000L, picks.first().capLeft)
        assertEquals(Category.OTHER, picks.last().category)
        assertEquals(3L, picks.last().recommendation!!.status.card.id)
        assertEquals(0.6, picks.last().ratePercent, 0.001)           // 1 dặm / 25.000₫ × 150₫
        assertNull(picks.last().capLeft)

        // Hết trần thì nhường thẻ kế tiếp
        val full = listOf(spend(1, 3_000_000, "Shopee"))
        val next = Rewards.bestByCategory(listOf(tcb, mb, miles).map { status(it, full) }, full, of, today, zone).first()
        assertEquals(2L, next.recommendation!!.status.card.id)
    }

    @Test fun categoryWithNoRewardHasNoPick() {
        val only = card(1, RewardPolicy(categories = listOf(CategoryReward(Category.FOOD.name, 5.0))))
        val picks = Rewards.bestByCategory(listOf(status(only, emptyList())), emptyList(), of, today, zone)
        assertEquals(listOf(Category.FOOD, Category.OTHER), picks.map { it.category })
        assertNull(picks.last().recommendation)
    }

    @Test fun milestoneHintShowsNextBonusOnOtherCard() {
        val tcb = card(1, RewardPolicy(milestones = listOf(SpendMilestone(15_000_000, 30_000_000, 500_000), SpendMilestone(30_000_000, null, 700_000))))
        val uob = card(2, RewardPolicy(kind = RewardKind.POINTS, baseRate = 1.0, unitSpend = 25_000, pointValue = 150.0))
        val txs = listOf(spend(1, 19_800_000, "Shopee"))
        val st = listOf(tcb, uob).map { status(it, txs) }
        val pick = Rewards.bestByCategory(st, txs, of, today, zone).first { it.category == Category.OTHER }
        assertEquals(2L, pick.recommendation!!.status.card.id)     // thứ hạng không đổi: UOB vẫn đứng đầu với khoản 1tr
        assertEquals(1L, pick.milestone!!.card.id)
        assertEquals(10_200_000L, pick.milestone!!.need)
        assertEquals(200_000L, pick.milestone!!.bonus)             // phần thêm so với 500k đang có

        // Thẻ đang được gợi ý thì không tự nhắc chính nó; danh mục bị loại trừ thì không nhắc
        assertNull(Rewards.milestoneHint(st, txs, of, null, 1L, today, zone))
        val excluded = card(1, RewardPolicy(excluded = setOf(Category.INSURANCE.name), milestones = listOf(SpendMilestone(30_000_000, null, 700_000))))
        assertNull(Rewards.milestoneHint(listOf(status(excluded, txs)), txs, of, Category.INSURANCE, null, today, zone))
    }

    @Test fun policyJsonRoundTrip() {
        val p = RewardPolicy(
            kind = RewardKind.POINTS, baseRate = 1.0, tiers = listOf(RewardTier(5_000_000, 2.0)),
            categories = listOf(CategoryReward(listOf(Category.FOOD.name, Category.ONLINE.name), 2.0, 400_000)),
            excluded = setOf(Category.WALLET.name), cap = 100, period = RewardPeriod.MONTH,
        )
        assertEquals(p, RewardPolicy.decode(RewardPolicy.encode(p)))
        assertNull(RewardPolicy.decode("not json"))
        assertNull(RewardPolicy.decode(null))
    }
}
