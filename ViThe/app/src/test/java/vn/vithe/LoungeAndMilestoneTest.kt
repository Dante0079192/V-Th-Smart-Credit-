package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.LoungeVisitEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Billing
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Category
import vn.vithe.domain.CategoryReward
import vn.vithe.domain.Lounge
import vn.vithe.domain.LoungePolicy
import vn.vithe.domain.LoungePool
import vn.vithe.domain.LoungeRefresh
import vn.vithe.domain.PartnerReward
import vn.vithe.domain.RewardPeriod
import vn.vithe.domain.RewardPolicy
import vn.vithe.domain.Rewards
import vn.vithe.domain.SpendMilestone
import java.time.LocalDate
import java.time.ZoneOffset

class LoungeAndMilestoneTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.parse("2026-10-31")
    private fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(zone).toEpochMilli()
    private val of = { tx: TransactionEntity -> Categorizer.of(tx, emptyMap()) }
    private val opened = at("2026-01-10")

    private fun card(policy: RewardPolicy) = CardEntity(
        id = 1, bank = Bank.HSBC, name = "Test", last4 = "0001", creditLimit = 500_000_000, statementDay = 20, dueDays = 15,
        createdAt = opened, rewardPolicy = RewardPolicy.encode(policy),
    )
    private fun spend(amount: Long, date: String, merchant: String = "Shopee", type: TxType = TxType.EXPENSE) =
        TransactionEntity(cardId = 1, amount = amount, type = type, merchant = merchant, time = at(date))
    private fun visit(date: String, international: Boolean = false) = LoungeVisitEntity(cardId = 1, date = date, international = international)
    private fun summary(l: LoungePolicy, txs: List<TransactionEntity>, visits: List<LoungeVisitEntity>, excluded: Set<String> = emptySet()) =
        RewardPolicy(lounge = l, excluded = excluded).let { p -> Lounge.summary(card(p), p, l, txs, visits, of, today, zone) }

    // Kiểu LPBank: 2 lượt mỗi quý, cứ 50tr trong quý thêm 1 lượt, tối đa 2, hết quý là hết

    private val quarterly = LoungePolicy(
        startAny = 2, refresh = LoungeRefresh.QUARTER, stepSpend = 50_000_000, stepPeriod = RewardPeriod.QUARTER, stepMax = 2,
    )

    @Test fun quarterlyVisitsPlusSpendSteps() {
        val s = summary(quarterly, listOf(spend(60_000_000, "2026-10-05")), listOf(visit("2026-10-10")))
        assertEquals(2, s.remaining.getValue(LoungePool.ANY))     // 2 có sẵn + 1 thưởng - 1 đã dùng
        assertEquals(40_000_000L, s.nextStepNeed)
        assertEquals(LocalDate.parse("2026-12-31"), s.nextExpiry!!.second)
    }

    @Test fun unusedVisitsExpireAtQuarterEndAndStepCapStops() {
        val s = summary(
            quarterly,
            listOf(spend(200_000_000, "2026-08-01"), spend(120_000_000, "2026-10-05")),
            listOf(visit("2026-08-02"), visit("2026-08-03"), visit("2026-08-04")),
        )
        assertEquals(4, s.remaining.getValue(LoungePool.ANY))     // quý 3 hết hạn, quý 4 có 2 + 2 thưởng
        assertNull(s.nextStepNeed)                                // đã đủ tối đa 2 lượt thưởng
        assertEquals(0, s.overdrawn)
    }

    @Test fun twoDomesticConvertToOneInternational() {
        val l = LoungePolicy(startDomestic = 4, startInternational = 1, refresh = LoungeRefresh.YEAR, domesticPerInternational = 2)
        val s0 = summary(l, emptyList(), emptyList())
        assertEquals(4, s0.domesticAvailable)
        assertEquals(3, s0.internationalAvailable)                 // 1 quốc tế + 4 nội đổi được 2

        val s = summary(l, emptyList(), listOf(visit("2026-03-01", true), visit("2026-04-01", true)))
        assertEquals(0, s.remaining.getValue(LoungePool.INTERNATIONAL))
        assertEquals(2, s.remaining.getValue(LoungePool.DOMESTIC)) // lượt quốc tế thứ 2 trừ 2 lượt nội
    }

    @Test fun separatePoolsDoNotMixWithoutConversion() {
        val l = LoungePolicy(startDomestic = 2, refresh = LoungeRefresh.YEAR)
        val s = summary(l, emptyList(), listOf(visit("2026-03-01", true)))
        assertEquals(1, s.overdrawn)                               // không có lượt quốc tế
        assertEquals(2, s.domesticAvailable)
    }

    @Test fun yearlyVisitsFollowChosenRenewalDate() {
        val l = LoungePolicy(startAny = 8, refresh = LoungeRefresh.YEAR, resetDay = 15, resetMonth = 3)
        val s = summary(l, emptyList(), listOf(visit("2026-02-01"), visit("2026-04-01")))
        // Năm lượt 15/3/2026 - 14/3/2027: chỉ khoản tháng 4 tính vào năm lượt hiện tại
        assertEquals(7, s.remaining.getValue(LoungePool.ANY))
        assertEquals(LocalDate.parse("2027-03-14"), s.nextExpiry!!.second)
    }

    @Test fun defaultYearStaysCalendar() {
        val s = summary(LoungePolicy(startAny = 8, refresh = LoungeRefresh.YEAR), emptyList(), emptyList())
        assertEquals(LocalDate.parse("2026-12-31"), s.nextExpiry!!.second)
    }

    @Test fun renewalOn29FebFallsBackInShortYears() {
        val s = summary(LoungePolicy(startAny = 1, refresh = LoungeRefresh.YEAR, resetDay = 29, resetMonth = 2), emptyList(), emptyList())
        assertEquals(LocalDate.parse("2027-02-27"), s.nextExpiry!!.second)
    }

    @Test fun onceVisitsCanExpireOrLast() {
        val forever = summary(LoungePolicy(startAny = 3, refresh = LoungeRefresh.ONCE), emptyList(), emptyList())
        assertNull(forever.nextExpiry)
        assertEquals(3, forever.remaining.getValue(LoungePool.ANY))
        val until = summary(LoungePolicy(startAny = 3, refresh = LoungeRefresh.ONCE, onceExpiry = "2027-06-30"), emptyList(), emptyList())
        assertEquals(LocalDate.parse("2027-06-30"), until.nextExpiry!!.second)
        val expired = summary(LoungePolicy(startAny = 3, refresh = LoungeRefresh.ONCE, onceExpiry = "2026-06-30"), emptyList(), emptyList())
        assertEquals(0, expired.remaining.getValue(LoungePool.ANY))
    }

    @Test fun quarterLimitTracksUse() {
        val l = LoungePolicy(startAny = 8, refresh = LoungeRefresh.YEAR, quarterLimit = 2)
        val s = summary(l, emptyList(), listOf(visit("2026-02-01"), visit("2026-10-01")))
        assertEquals(1, s.quarterUsed)
        assertEquals(1, s.quarterRemaining)
        assertEquals(6, s.remaining.getValue(LoungePool.ANY))
    }

    @Test fun stepGrantWithExtraValidityAndExcludedSpend() {
        val l = LoungePolicy(stepSpend = 20_000_000, stepPeriod = RewardPeriod.QUARTER, stepValidityMonths = 3, stepPool = LoungePool.INTERNATIONAL)
        val txs = listOf(spend(20_000_000, "2026-08-01"), spend(99_000_000, "2026-08-02", "MANULIFE VIETNAM"))
        val s = summary(l, txs, emptyList(), excluded = setOf(Category.INSURANCE.name))
        // Quý 3 được 1 lượt (bảo hiểm không tính), dùng tiếp 3 tháng sau khi hết quý
        assertEquals(1, s.remaining.getValue(LoungePool.INTERNATIONAL))
        assertEquals(LocalDate.parse("2026-12-30"), s.nextExpiry!!.second)
    }

    // Kiểu Techcombank: chi 15-30tr nhận 500k, từ 30tr nhận 1tr

    private val bands = RewardPolicy(
        baseRate = 0.5,
        categories = listOf(CategoryReward(Category.ONLINE.name, 0.5, 100_000)),
        milestones = listOf(SpendMilestone(15_000_000, 30_000_000, 500_000), SpendMilestone(30_000_000, null, 1_000_000)),
        milestonePeriod = RewardPeriod.MONTH,
    )

    private fun estimate(p: RewardPolicy, txs: List<TransactionEntity>) =
        card(p).let { c -> Rewards.estimate(p, Billing.status(c, txs, today, zone), txs, of, today, zone) }

    @Test fun fixedMilestoneBands() {
        val low = estimate(bands, listOf(spend(14_000_000, "2026-10-25")))
        assertEquals(0L, low.milestoneBonus)
        assertEquals(1_000_000L to 500_000L, low.nextMilestone)

        val mid = estimate(bands, listOf(spend(20_000_000, "2026-10-25")))
        assertEquals(500_000L, mid.milestoneBonus)
        assertEquals(600_000L, mid.earned)                         // % chạm trần nhóm 100k + thưởng cố định 500k
        assertEquals(10_000_000L to 1_000_000L, mid.nextMilestone)

        val high = estimate(bands, listOf(spend(40_000_000, "2026-10-25")))
        assertEquals(1_000_000L, high.milestoneBonus)              // không cộng dồn với mốc dưới
        assertNull(high.nextMilestone)
    }

    @Test fun milestoneUsesItsOwnPeriodAndCampaignDates() {
        // Đầu tháng thuộc kỳ sao kê trước nhưng vẫn tính cho mốc theo tháng
        val p = estimate(bands, listOf(spend(16_000_000, "2026-10-02")))
        assertEquals(500_000L, p.milestoneBonus)

        val campaign = bands.copy(milestoneStart = "2026-10-10", milestoneEnd = "2026-10-20")
        assertEquals(0L, estimate(campaign, listOf(spend(16_000_000, "2026-10-02"))).milestoneBonus)
        assertEquals(500_000L, estimate(campaign, listOf(spend(16_000_000, "2026-10-12"))).milestoneBonus)

        val ended = bands.copy(milestoneStart = "2026-01-01", milestoneEnd = "2026-02-01")
        assertEquals(0L, estimate(ended, listOf(spend(16_000_000, "2026-10-12"))).milestoneBonus)
    }

    @Test fun recommendCountsMilestoneJump() {
        val p = RewardPolicy(milestones = listOf(SpendMilestone(15_000_000, null, 500_000)), milestonePeriod = RewardPeriod.MONTH)
        val c = card(p)
        val txs = listOf(spend(14_500_000, "2026-10-25"))
        val rec = Rewards.recommend(listOf(Billing.status(c, txs, today, zone)), txs, of, Category.ONLINE, 1_000_000, today, zone).single()
        assertEquals(500_000L, rec.extraVnd)                       // khoản chi này giúp chạm mốc
    }

    // Trần năm: kiểu Sacombank Amex hoàn 0,5%, tối đa theo năm

    @Test fun yearCapCountsEarlierPeriods() {
        val p = RewardPolicy(baseRate = 1.0, period = RewardPeriod.MONTH, yearCap = 500_000)
        val past = listOf(spend(30_000_000, "2026-02-10"), spend(15_000_000, "2026-05-10"))   // 450.000
        val e = estimate(p, past + spend(20_000_000, "2026-10-10"))                           // tháng này 200.000
        assertEquals(450_000L, e.yearEarnedBefore)
        assertEquals(50_000L, e.earned)                                                       // chỉ còn 50.000
        assertEquals(0L, e.yearCapRemaining)
        // Năm trước không tính
        val lastYear = estimate(p, listOf(spend(60_000_000, "2025-12-10"), spend(10_000_000, "2026-10-10")))
        assertEquals(100_000L, lastYear.earned)
    }

    @Test fun yearCapStopsRecommendation() {
        val p = RewardPolicy(baseRate = 1.0, period = RewardPeriod.MONTH, yearCap = 100_000)
        val c = card(p)
        val txs = listOf(spend(20_000_000, "2026-03-10"))
        val rec = Rewards.recommend(listOf(Billing.status(c, txs, today, zone)), txs, of, Category.ONLINE, 5_000_000, today, zone).single()
        assertEquals(0L, rec.extra)
        assertEquals("Đã hết trần ưu đãi năm nay", rec.note)
    }

    // Đối tác: kiểu thẻ đồng thương hiệu hãng bay

    private val partner = RewardPolicy(
        baseRate = 0.3, excluded = setOf(Category.TRAVEL.name),
        partners = listOf(PartnerReward(listOf("vietjet", "vjc"), 5.0, 500_000)),
    )

    @Test fun partnerBeatsCategoryAndExclusion() {
        val e = estimate(partner, listOf(spend(4_000_000, "2026-10-25", "VIETJET AIR"), spend(1_000_000, "2026-10-25")))
        assertEquals(200_000L, e.partners.single().earned)
        assertEquals(203_000L, e.earned)                           // Shopee 0,3%
        assertEquals(5_000_000L, e.eligibleSpend)

        val capped = estimate(partner, listOf(spend(20_000_000, "2026-10-25", "Vietjet Air")))
        assertEquals(500_000L, capped.earned)

        val outsideDates = partner.copy(partners = listOf(PartnerReward(listOf("vietjet"), 5.0, null, "2026-01-01", "2026-02-01")))
        assertEquals(0L, estimate(outsideDates, listOf(spend(4_000_000, "2026-10-25", "VIETJET AIR"))).earned) // du lịch bị loại trừ
    }

    @Test fun recommendUsesMerchantInQuestion() {
        val c = card(partner)
        val rec = Rewards.recommend(listOf(Billing.status(c, emptyList(), today, zone)), emptyList(), of, Category.TRAVEL, 2_000_000, today, zone, merchant = "2tr vé Vietjet").single()
        assertEquals(100_000L, rec.extraVnd)
        assertEquals("Ưu đãi đối tác vietjet", rec.note)
    }

    // Nước ngoài: tỷ lệ riêng và phí đổi tiền

    @Test fun overseasRateAndFee() {
        val p = RewardPolicy(baseRate = 0.5, overseasRate = 3.0, overseasCap = 200_000, overseasFeePercent = 2.0)
        val txs = listOf(spend(5_000_000, "2026-10-25", "AGODA").copy(overseas = true), spend(2_000_000, "2026-10-25"))
        val e = estimate(p, txs)
        assertEquals(150_000L, e.overseasEarned)
        assertEquals(160_000L, e.earned)                           // + 0,5% của 2tr
        assertEquals(100_000L, e.overseasFee)
        assertEquals(7_000_000L, e.eligibleSpend)

        val c = card(p)
        val rec = Rewards.recommend(listOf(Billing.status(c, emptyList(), today, zone)), emptyList(), of, null, 1_000_000, today, zone, overseas = true).single()
        assertEquals(30_000L, rec.extra)
        assertEquals(10_000L, rec.extraVnd)                        // đã trừ phí 20.000

        val feeOnly = RewardPolicy(baseRate = 1.0, overseasFeePercent = 2.0)
        assertEquals(50_000L, estimate(feeOnly, txs.take(1)).earned)   // không có tỷ lệ riêng thì tính như thường
        assertEquals(100_000L, estimate(feeOnly, txs.take(1)).overseasFee)
    }

    @Test fun questionDetectsOverseas() {
        assertEquals(true, Rewards.parseQuestion("3tr ăn uống nước ngoài").overseas)
        assertEquals(true, Rewards.parseQuestion("500 usd khách sạn").overseas)
        assertEquals(false, Rewards.parseQuestion("2tr ăn uống").overseas)
    }

    /** Tình huống TCB thật: trần cả kỳ 700k gồm thưởng mốc 500k và hoàn 111k, chỉ còn 88.705₫. */
    @Test fun periodCapIncludesMilestoneBonus() {
        val p = RewardPolicy(
            categories = listOf(CategoryReward(Category.ONLINE.name, 5.0, 500_000)), cap = 700_000, period = RewardPeriod.MONTH,
            milestones = listOf(SpendMilestone(15_000_000, 30_000_000, 500_000), SpendMilestone(30_000_000, null, 700_000)), milestonePeriod = RewardPeriod.MONTH,
        )
        val txs = listOf(spend(17_569_000, "2026-10-05", "MANULIFE"), spend(2_225_900, "2026-10-06"))
        val e = estimate(p, txs)
        assertEquals(611_295L, e.earned)
        assertEquals(88_705L, e.capRemaining)
        val c = card(p)
        val rec = Rewards.recommend(listOf(Billing.status(c, txs, today, zone)), txs, of, Category.ONLINE, 5_000_000, today, zone).single()
        assertEquals(88_705L, rec.extraVnd)                        // không phải 250.000
        // Thưởng mốc tiếp theo chỉ còn phần trong trần
        assertEquals(88_705L, Rewards.milestoneHint(listOf(Billing.status(c, txs, today, zone)), txs, of, null, null, today, zone)!!.bonus)
        assertEquals(700_000L, estimate(p, txs + spend(40_000_000, "2026-10-07")).earned)
    }

    @Test fun capSmallerThanBonusLimitsBonus() {
        val p = bands.copy(categories = emptyList(), cap = 300_000)
        val e = estimate(p, listOf(spend(20_000_000, "2026-10-25")))
        assertEquals(300_000L, e.earned)
        assertEquals(300_000L, e.milestoneBonus)
    }

    @Test fun quarterPeriod() {
        val p = bands.copy(milestones = emptyList(), period = RewardPeriod.QUARTER, cap = null)
        val e = estimate(p, listOf(spend(10_000_000, "2026-10-01"), spend(10_000_000, "2026-09-30")))
        assertEquals(LocalDate.parse("2026-10-01"), e.periodStart)
        assertEquals(LocalDate.parse("2026-12-31"), e.periodEnd)
        assertEquals(50_000L, e.earned)
    }
}
