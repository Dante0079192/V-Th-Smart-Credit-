package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Category
import vn.vithe.domain.CategoryReward
import vn.vithe.domain.Efficiency
import vn.vithe.domain.MissedOrder
import vn.vithe.domain.sortedBy
import vn.vithe.domain.ReportFilter
import vn.vithe.domain.RewardTier
import vn.vithe.domain.ReportUnit
import vn.vithe.domain.Reports
import vn.vithe.domain.RewardKind
import vn.vithe.domain.RewardPeriod
import vn.vithe.domain.RewardPolicy
import vn.vithe.domain.SpendMilestone
import java.time.LocalDate
import java.time.ZoneOffset

class EfficiencyTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.parse("2026-10-30")
    private val month = Reports.range(ReportUnit.MONTH, today)
    private fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(zone).toEpochMilli()
    private val of = { t: TransactionEntity -> Categorizer.of(t, emptyMap()) }
    private fun card(id: Long, policy: RewardPolicy?, fee: Long = 0, statementDay: Int = 20, dueDays: Int = 15, opened: String = "2026-01-01", debt: Long = 0) = CardEntity(
        id = id, bank = Bank.MB, name = "Thẻ $id", last4 = "000$id", creditLimit = 100_000_000, statementDay = statementDay, dueDays = dueDays,
        annualFee = fee, createdAt = at(opened), initialDebt = debt, rewardPolicy = policy?.let(RewardPolicy::encode),
    )
    private fun tx(id: Long, card: Long, amount: Long, merchant: String, date: String = "2026-10-05", type: TxType = TxType.EXPENSE) =
        TransactionEntity(id = id, cardId = card, amount = amount, type = type, merchant = merchant, time = at(date))

    private val food5 = RewardPolicy(baseRate = 0.5, categories = listOf(CategoryReward(Category.FOOD.name, 5.0, 100_000)), period = RewardPeriod.MONTH)
    private val flat1 = RewardPolicy(baseRate = 1.0, period = RewardPeriod.MONTH)

    @Test fun missedFindsBetterCard() {
        val cards = listOf(card(1, food5), card(2, flat1))
        val r = Efficiency.missed(cards, listOf(tx(1, 2, 1_000_000, "Highlands")), month, of, zone)
        assertEquals(40_000L, r.total)                      // 5% = 50.000 so với 1% = 10.000
        assertEquals(2L, r.items.single().actualCard.id)
        assertEquals(1L, r.items.single().bestCard.id)
    }

    @Test fun missedRespectsSharedCapAcrossTransactions() {
        // Hai khoản ăn uống cùng quẹt thẻ 2: trần 100.000 của thẻ 1 chỉ đủ cho một lần rưỡi
        val cards = listOf(card(1, food5), card(2, flat1))
        val txs = listOf(tx(1, 2, 2_000_000, "Highlands", "2026-10-05"), tx(2, 2, 2_000_000, "Highlands", "2026-10-06"))
        val r = Efficiency.missed(cards, txs, month, of, zone)
        assertEquals(80_000L, r.total)                      // khoản đầu 100k - 20k; khoản sau hết trần thì giữ nguyên thẻ 2
        assertEquals(1, r.items.size)
    }

    @Test fun crossingMinSpendIsNotChargedToOneTransaction() {
        // Thẻ 1: 2%, chi tối thiểu 10tr, đã chi 9,8tr nên chưa được hoàn đồng nào. Khoản 335.412₫ giúp vượt ngưỡng
        val strict = RewardPolicy(baseRate = 2.0, minSpend = 10_000_000, period = RewardPeriod.MONTH)
        val cards = listOf(card(1, strict), card(2, RewardPolicy(baseRate = 0.0, period = RewardPeriod.MONTH)))
        val txs = listOf(tx(1, 1, 9_800_000, "Shopee", "2026-10-04"), tx(2, 2, 335_412, "Shopee", "2026-10-05"))
        val item = Efficiency.missed(cards, txs, month, of, zone).items.single()
        assertEquals(6_708L, item.missed)                  // chỉ 2% của chính khoản đó, không phải ưu đãi cả kỳ
        assertEquals(196_000L, item.unlock)                // 2% của 9,8tr ghi riêng
        assertEquals(6_708L, Efficiency.missed(cards, txs, month, of, zone).total)
    }

    @Test fun cardStillBelowMinSpendGivesNothing() {
        val strict = RewardPolicy(baseRate = 5.0, minSpend = 10_000_000, period = RewardPeriod.MONTH)
        val cards = listOf(card(1, strict), card(2, flat1))
        assertEquals(0L, Efficiency.missed(cards, listOf(tx(1, 2, 1_000_000, "Shopee")), month, of, zone).total)
    }

    @Test fun tierJumpNotChargedToOneTransaction() {
        val tier = RewardPolicy(baseRate = 0.2, tiers = listOf(RewardTier(5_000_000, 1.0)), period = RewardPeriod.MONTH)
        val cards = listOf(card(1, tier), card(2, RewardPolicy(baseRate = 0.2, period = RewardPeriod.MONTH)))
        val txs = listOf(tx(1, 1, 4_900_000, "Shopee", "2026-10-04"), tx(2, 2, 200_000, "Shopee", "2026-10-05"))
        val item = Efficiency.missed(cards, txs, month, of, zone).items.single()
        assertEquals(1_600L, item.missed)                  // 1% của 200k so với 0,2%
        assertEquals(39_200L, item.unlock)                 // bậc 1% cho cả kỳ 51.000 - 9.800 đang có - 2.000 của chính khoản này
    }

    /** Tình huống thật: khoản lớn chuyển sang thẻ 5% không được làm các khoản đã quẹt đúng thẻ đó bị coi là hết trần. */
    @Test fun simulatedMovesDoNotConsumeCapOfRealTransactions() {
        val online5 = RewardPolicy(categories = listOf(CategoryReward(Category.ONLINE.name, 5.0, 500_000)), period = RewardPeriod.MONTH)
        val miles = RewardPolicy(kind = RewardKind.POINTS, baseRate = 1.0, unitSpend = 25_000, pointValue = 150.0, period = RewardPeriod.MONTH)
        val cards = listOf(card(1, online5), card(2, miles))
        val txs = listOf(tx(1, 2, 12_000_000, "Shopee", "2026-10-01"), tx(2, 1, 800_000, "Shopee", "2026-10-02"))
        val r = Efficiency.missed(cards, txs, month, of, zone)
        assertEquals(listOf(1L), r.items.map { it.tx.id })     // khoản đã quẹt thẻ 5% không bị khuyên chuyển
    }

    /** Khoản Manulife giúp TCB đạt mốc 500k: không khuyên chuyển sang thẻ dặm chỉ được 104k. */
    @Test fun keepsTransactionThatEarnsMilestoneOnItsCard() {
        val milestone = RewardPolicy(milestones = listOf(SpendMilestone(15_000_000, null, 500_000)), milestonePeriod = RewardPeriod.MONTH, period = RewardPeriod.MONTH)
        val miles = RewardPolicy(kind = RewardKind.POINTS, baseRate = 1.0, unitSpend = 25_000, pointValue = 150.0, period = RewardPeriod.MONTH)
        val cards = listOf(card(1, milestone), card(2, miles))
        val r = Efficiency.missed(cards, listOf(tx(1, 1, 17_338_000, "MANULIFE")), month, of, zone)
        assertEquals(0L, r.total)
    }

    /** Kỳ 21/10-20/11 vắt qua hai tháng: khoản tháng 11 phải biết trần đã dùng ở tháng 10. */
    @Test fun capIsSharedAcrossMonthsOfOneCycle() {
        val online = RewardPolicy(categories = listOf(CategoryReward(Category.ONLINE.name, 5.0, 500_000)))
        val cards = listOf(card(1, online), card(2, RewardPolicy(baseRate = 0.5)))
        val txs = listOf(tx(1, 2, 8_000_000, "Shopee", "2026-10-25"), tx(2, 2, 8_000_000, "Shopee", "2026-11-05"))
        fun range(unit: ReportUnit, date: String) = Reports.range(unit, LocalDate.parse(date))
        val oct = Efficiency.missed(cards, txs, range(ReportUnit.MONTH, "2026-10-15"), of, zone)
        val nov = Efficiency.missed(cards, txs, range(ReportUnit.MONTH, "2026-11-15"), of, zone)
        val quarter = Efficiency.missed(cards, txs, range(ReportUnit.QUARTER, "2026-10-15"), of, zone)
        assertEquals(360_000L, oct.total)                  // 400k - 40k
        assertEquals(60_000L, nov.total)                   // chỉ còn 100k trần - 40k
        assertEquals(oct.total + nov.total, quarter.total)
    }

    @Test fun rewardPerTransactionOnItsOwnCard() {
        val cards = listOf(card(1, food5), card(2, flat1))
        val txs = listOf(tx(1, 1, 1_000_000, "Highlands"), tx(2, 1, 3_000_000, "Highlands", "2026-10-06"), tx(3, 2, 500_000, "Shopee"))
        val r = Efficiency.rewardsByTx(cards, txs, txs, of, zone)
        assertEquals(50_000L, r[1L])                       // 5% ăn uống
        assertEquals(50_000L, r[2L])                       // trần 100k: phần còn lại sau khoản 1
        assertEquals(5_000L, r[3L])                        // 1%
    }

    @Test fun noMissedWhenBestCardUsed() {
        val cards = listOf(card(1, food5), card(2, flat1))
        assertEquals(0L, Efficiency.missed(cards, listOf(tx(1, 1, 1_000_000, "Highlands")), month, of, zone).total)
        // Giao dịch ngoài kỳ không tính
        assertEquals(0L, Efficiency.missed(cards, listOf(tx(1, 2, 1_000_000, "Highlands", "2026-08-05")), month, of, zone).total)
    }

    /** Duyệt theo thời gian nên không đoán trước được mốc: kết quả dè dặt, không thổi phồng. */
    @Test fun missedIsConservativeAboutMilestones() {
        val bonus = RewardPolicy(milestones = listOf(SpendMilestone(15_000_000, null, 500_000)), milestonePeriod = RewardPeriod.MONTH, period = RewardPeriod.MONTH)
        val cards = listOf(card(1, bonus), card(2, flat1))
        val txs = listOf(tx(1, 1, 14_000_000, "Shopee"), tx(2, 2, 2_000_000, "Shopee", "2026-10-06"))
        assertEquals(140_000L, Efficiency.missed(cards, txs, month, of, zone).total)   // khoản 14tr sang thẻ 1%
    }

    @Test fun cardValueNetOfProratedFee() {
        val cards = listOf(card(1, flat1, fee = 1_200_000), card(2, null, fee = 600_000))
        val txs = listOf(tx(1, 1, 20_000_000, "Shopee"))
        val v = Efficiency.cardValues(cards, txs, ReportFilter(ReportUnit.MONTH, today), of, today, zone)
        val c1 = v.first { it.card.id == 1L }
        assertEquals(200_000L, c1.earned)
        assertEquals(100_000L, c1.fee)                      // phí năm chia 12
        assertEquals(100_000L, c1.net)
        assertEquals(1.0, c1.effectiveRate!!, 0.001)
        assertEquals(-50_000L, v.first { it.card.id == 2L }.net)

        val year = Efficiency.cardValues(cards, txs, ReportFilter(ReportUnit.YEAR, today), of, today, zone).first { it.card.id == 1L }
        assertEquals(1_200_000L, year.fee)
        assertEquals(200_000L, year.earned)
    }

    @Test fun feeWaivedAndMilesWithoutValue() {
        val waived = RewardPolicy(baseRate = 1.0, period = RewardPeriod.MONTH, feeWaiverSpend = 10_000_000)
        val miles = RewardPolicy(kind = RewardKind.POINTS, baseRate = 1.0, unitSpend = 25_000, period = RewardPeriod.MONTH)
        val cards = listOf(card(1, waived, fee = 1_200_000), card(2, miles))
        val txs = listOf(tx(1, 1, 20_000_000, "Shopee"), tx(2, 2, 2_500_000, "Shopee"))
        val v = Efficiency.cardValues(cards, txs, ReportFilter(ReportUnit.MONTH, today), of, today, zone)
        assertEquals(0L, v.first { it.card.id == 1L }.fee)
        val m = v.first { it.card.id == 2L }
        assertEquals(100L, m.points)
        assertEquals(0L, m.earned)
    }

    @Test fun earnedAcrossCyclesInQuarterCountsEachPeriod() {
        val p = RewardPolicy(baseRate = 1.0)   // theo kỳ sao kê
        val cards = listOf(card(1, p))
        val txs = listOf(tx(1, 1, 1_000_000, "Shopee", "2026-10-05"), tx(2, 1, 1_000_000, "Shopee", "2026-10-25"))
        val v = Efficiency.cardValues(cards, txs, ReportFilter(ReportUnit.QUARTER, today), of, today, zone).single()
        assertEquals(20_000L, v.earned)
    }

    @Test fun cycleSpanningTwoMonthsIsSplitNotDoubled() {
        // Kỳ 21/10-20/11: chi 3tr tháng 10 và 1tr tháng 11, hoàn 1% = 40.000 cho cả kỳ
        val cards = listOf(card(1, RewardPolicy(baseRate = 1.0)))
        val txs = listOf(tx(1, 1, 3_000_000, "Shopee", "2026-10-25"), tx(2, 1, 1_000_000, "Shopee", "2026-11-02"))
        val now = LocalDate.parse("2026-11-05")
        fun earned(month: String) = Efficiency.cardValues(cards, txs, ReportFilter(ReportUnit.MONTH, LocalDate.parse(month)), of, now, zone).single().earned
        assertEquals(30_000L, earned("2026-10-15"))
        assertEquals(10_000L, earned("2026-11-15"))
    }

    @Test fun capAndMilestoneAreSplitTooAndMonthWithoutSpendEarnsNothing() {
        val p = RewardPolicy(baseRate = 1.0, cap = 420_000, milestones = listOf(SpendMilestone(4_000_000, null, 400_000)))
        val cards = listOf(card(1, p))
        val txs = listOf(tx(1, 1, 3_000_000, "Shopee", "2026-10-25"), tx(2, 1, 1_000_000, "Shopee", "2026-11-02"))
        val now = LocalDate.parse("2026-12-05")
        fun earned(month: String) = Efficiency.cardValues(cards, txs, ReportFilter(ReportUnit.MONTH, LocalDate.parse(month)), of, now, zone).single().earned
        assertEquals(315_000L, earned("2026-10-15"))           // 3/4 của trần cả kỳ 420k (gồm 400k mốc)
        assertEquals(105_000L, earned("2026-11-15"))
        assertEquals(0L, earned("2026-12-02"))
    }

    @Test fun missedOrdering() {
        val cards = listOf(card(1, flat1), card(2, RewardPolicy(baseRate = 5.0, period = RewardPeriod.MONTH)))
        val txs = listOf(tx(1, 1, 5_000_000, "A", "2026-10-02"), tx(2, 1, 1_000_000, "B", "2026-10-20"))
        val items = Efficiency.missed(cards, txs, month, of, zone).items
        assertEquals(listOf("B", "A"), items.sortedBy(MissedOrder.RECENT).map { it.tx.merchant })
        assertEquals(listOf("A", "B"), items.sortedBy(MissedOrder.AMOUNT).map { it.tx.merchant })
    }

    @Test fun disciplineCountsDueStatementsOnly() {
        val cards = listOf(card(1, null, statementDay = 10, dueDays = 10))
        val txs = listOf(
            tx(1, 1, 1_000_000, "Shopee", "2026-08-05"),
            tx(2, 1, 1_000_000, "", "2026-08-15", TxType.PAYMENT),     // trả đủ sao kê 10/8
            tx(3, 1, 2_000_000, "Shopee", "2026-09-05"),
            tx(4, 1, 500_000, "", "2026-09-15", TxType.PAYMENT),       // sao kê 10/9 trả thiếu
            tx(5, 1, 100_000, "Shopee", "2026-10-25"),                 // sao kê 10/11 chưa đến hạn
        )
        val q = Reports.range(ReportUnit.QUARTER, LocalDate.parse("2026-08-15"))
        val d = Efficiency.discipline(cards, txs, q, today, zone)
        assertEquals(2, d.statements)
        assertEquals(1, d.paidOnTime)
        assertTrue(d.averageFreeDays!! in 10..15)
    }

    @Test fun summaryLines() {
        val cards = listOf(card(1, flat1))
        val v = Efficiency.cardValues(cards, listOf(tx(1, 1, 1_000_000, "Shopee")), ReportFilter(ReportUnit.MONTH, today), of, today, zone)
        assertEquals("Quẹt đúng thẻ có thể nhận thêm 5 trong kỳ này.", Efficiency.summary(5, v) { "$it" })
        assertEquals("Bạn đã chọn thẻ tốt nhất cho mọi giao dịch trong kỳ này.", Efficiency.summary(0, v) { "$it" })
        assertEquals("Chưa có thẻ nào thiết lập ưu đãi, vào Thẻ › Ưu đãi để bắt đầu.", Efficiency.summary(0, emptyList()) { "$it" })
    }

    @Test fun feeFreeYearsThenChargedUnlessWaived() {
        // Thu phí tháng 10, miễn phí đến hết 10/2026: năm phí 10/2026–9/2027 miễn, từ 10/2027 bị thu
        val c = card(1, RewardPolicy(baseRate = 1.0, period = RewardPeriod.MONTH), fee = 1_200_000).copy(feeMonth = 10, feeFreeUntil = "2026-10")
        val oct26 = Efficiency.cardValues(listOf(c), emptyList(), ReportFilter(ReportUnit.MONTH, today), of, today, zone).single()
        assertEquals(0L, oct26.fee)
        val nov27 = LocalDate.parse("2027-11-15")
        val later = Efficiency.cardValues(listOf(c), emptyList(), ReportFilter(ReportUnit.MONTH, nov27), of, nov27, zone).single()
        assertEquals(100_000L, later.fee)
        assertTrue(vn.vithe.domain.Insights.isFeeFree(c, LocalDate.parse("2026-10-01")))
        assertTrue(!vn.vithe.domain.Insights.isFeeFree(c, LocalDate.parse("2027-10-01")))
    }

    @Test fun feeWaiverProgressDoneDuringFreeYears() {
        val p = RewardPolicy(feeWaiverSpend = 100_000_000)
        val c = card(1, p, fee = 1_500_000).copy(feeMonth = 12, feeFreeUntil = "2026-12")
        val w = vn.vithe.domain.Rewards.feeWaiver(c, p, emptyList(), today, zone)!!
        assertTrue(w.done)
        assertEquals(0L, w.remaining)
        // Năm sau hết miễn phí: phải chi đủ
        val next = vn.vithe.domain.Rewards.feeWaiver(c, p, emptyList(), LocalDate.parse("2027-01-10"), zone)!!
        assertEquals(100_000_000L, next.remaining)
    }
}
