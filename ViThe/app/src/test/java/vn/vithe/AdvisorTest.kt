package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.LoungeVisitEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.AdviceKind
import vn.vithe.domain.Advisor
import vn.vithe.domain.Billing
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Forecasts
import vn.vithe.domain.LoungePolicy
import vn.vithe.domain.LoungeRefresh
import vn.vithe.domain.Recurrings
import vn.vithe.domain.ReportFilter
import vn.vithe.domain.RewardPeriod
import vn.vithe.domain.RewardPolicy
import vn.vithe.domain.SpendMilestone
import java.time.LocalDate
import java.time.ZoneOffset

class AdvisorTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.parse("2026-10-15")
    private fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(zone).toEpochMilli()
    private val of = { t: TransactionEntity -> Categorizer.of(t, emptyMap()) }
    private fun tx(amount: Long, date: String, merchant: String = "Shopee", card: Long = 1) =
        TransactionEntity(cardId = card, amount = amount, type = TxType.EXPENSE, merchant = merchant, time = at(date))
    private fun card(id: Long, policy: RewardPolicy? = null, limit: Long = 100_000_000, feeMonth: Int? = null) = CardEntity(
        id = id, bank = Bank.MB, name = "Thẻ $id", last4 = "000$id", creditLimit = limit, statementDay = 20, dueDays = 15,
        createdAt = at("2026-01-01"), feeMonth = feeMonth, rewardPolicy = policy?.let(RewardPolicy::encode),
    )
    private fun advise(cards: List<CardEntity>, txs: List<TransactionEntity>, visits: List<LoungeVisitEntity> = emptyList()) =
        Advisor.advise(cards.map { c -> Billing.status(c, txs.filter { it.cardId == c.id }, today, zone) }, txs, visits, of, today, zone, { "$it" })

    @Test fun detectsMonthlyAndYearly() {
        val r = Recurrings.detect(
            listOf(
                tx(260_000, "2026-08-24", "Netflix.com"), tx(260_000, "2026-09-24", "NETFLIX.COM"),
                tx(12_000_000, "2024-10-20", "MANULIFE"), tx(12_000_000, "2025-10-18", "MANULIFE"),
                tx(50_000, "2026-09-01", "Highlands"), tx(70_000, "2026-09-03", "Highlands"),
            ),
            today, zone,
        )
        assertEquals(setOf("MANULIFE", "NETFLIX.COM"), r.map { it.name }.toSet())
        val nf = r.first { it.months == 1 }
        assertEquals(LocalDate.parse("2026-10-24"), nf.next)
        assertTrue(nf.confirmed)
        assertEquals(1_000_000L, r.first { it.months == 12 }.monthlyCost)
    }

    @Test fun singleChargeOnlyGuessedForKnownSubscriptions() {
        val r = Recurrings.detect(listOf(tx(66_667, "2026-10-01", "Google YouTube"), tx(100_000, "2026-10-01", "Circle K")), today, zone)
        assertEquals(1, r.size)
        assertFalse(r.single().confirmed)
    }

    @Test fun ignoresCancelledAndDifferentAmounts() {
        assertTrue(Recurrings.detect(listOf(tx(100_000, "2026-01-05", "Spotify"), tx(100_000, "2026-02-05", "Spotify")), today, zone).isEmpty())
        assertTrue(Recurrings.detect(listOf(tx(100_000, "2026-08-20", "ABC"), tx(500_000, "2026-09-20", "ABC")), today, zone).isEmpty())
    }

    @Test fun forecastKeepsUnusualOnce() {
        val txs = listOf(tx(100_000, "2026-10-01"), tx(100_000, "2026-10-05"), tx(100_000, "2026-10-10"), tx(17_000_000, "2026-10-12", "MANULIFE"))
        val f = Forecasts.project(txs, ReportFilter(anchor = today), today, zone)!!
        assertEquals(17_300_000L, f.spent)
        assertEquals(17_620_000L, f.projected)                // 20k/ngày × 31 + 17tr
        assertEquals(16L, f.daysLeft)
    }

    @Test fun noForecastWithoutEnoughDataOrWhenPeriodEnded() {
        val few = listOf(tx(100_000, "2026-10-01"))
        assertNull(Forecasts.project(few, ReportFilter(anchor = today), today, zone))
        val early = LocalDate.parse("2026-10-03")
        val three = List(3) { tx(100_000, "2026-10-01") }
        assertNull(Forecasts.project(three, ReportFilter(anchor = early), early, zone))
        assertNull(Forecasts.project(three, ReportFilter(anchor = LocalDate.parse("2026-09-15")), today, zone))
    }

    @Test fun adviceNearMilestoneOnly() {
        val p = RewardPolicy(milestones = listOf(SpendMilestone(15_000_000, null, 500_000)), milestonePeriod = RewardPeriod.MONTH)
        val near = advise(listOf(card(1, p)), listOf(tx(14_000_000, "2026-10-05")))
        assertEquals(AdviceKind.EARN, near.single().kind)
        assertTrue(near.single().text.contains("chi thêm 1000000"))
        assertTrue(advise(listOf(card(1, p)), listOf(tx(1_000_000, "2026-10-05"))).isEmpty())
    }

    @Test fun riskFirstAndLimited() {
        val capped = RewardPolicy(baseRate = 1.0, cap = 10_000, period = RewardPeriod.MONTH)
        val cards = listOf(card(1, capped), card(2, RewardPolicy(baseRate = 1.0)), card(3, limit = 1_000_000))
        val txs = listOf(tx(5_000_000, "2026-10-05"), tx(900_000, "2026-10-06", card = 3))
        val a = advise(cards, txs)
        assertEquals(AdviceKind.RISK, a.first().kind)
        assertEquals(3L, a.first().cardId)
        assertTrue(a.any { it.text.contains("chạm trần") && it.text.contains("Thẻ 2") })
    }

    @Test fun recurringPriceIncreaseAndCategorySpike() {
        val a = advise(listOf(card(1)), listOf(tx(231_000, "2026-08-24", "NETFLIX.COM"), tx(260_000, "2026-09-24", "NETFLIX.COM")))
        assertTrue(a.single().text.contains("tăng từ 231000 lên 260000"))

        val spike = advise(listOf(card(1)), listOf(tx(500_000, "2026-09-05", "Highlands"), tx(1_500_000, "2026-10-05", "Highlands")))
        assertTrue(spike.single().text.startsWith("Ăn uống tăng 1000000"))
    }

    @Test fun minSpendShortfall() {
        val p = RewardPolicy(baseRate = 0.5, minSpend = 10_000_000, period = RewardPeriod.MONTH)
        val a = advise(listOf(card(1, p)), listOf(tx(335_412, "2026-10-05")))
        assertTrue(a.single().text.contains("còn thiếu 9664588 chi tối thiểu"))
        assertTrue(advise(listOf(card(1, p)), emptyList()).isEmpty())     // chưa chi gì thì không nhắc
    }

    @Test fun missedRewardsOverThreshold() {
        val cards = listOf(card(1, RewardPolicy(baseRate = 5.0, period = RewardPeriod.MONTH)), card(2, RewardPolicy(baseRate = 1.0, period = RewardPeriod.MONTH)))
        val a = advise(cards, listOf(tx(2_000_000, "2026-10-05", card = 2)))
        assertTrue(a.single().text.contains("bỏ lỡ khoảng 80000"))
        assertTrue(advise(cards, listOf(tx(100_000, "2026-10-05", card = 2))).isEmpty())   // 4.000đ: không đáng nhắc
    }

    @Test fun loungeExpiryReminder() {
        val l = LoungePolicy(startAny = 2, refresh = LoungeRefresh.QUARTER)
        val c = card(1, RewardPolicy(lounge = l))
        val endOfQuarter = LocalDate.parse("2026-12-25")
        val s = listOf(Billing.status(c, emptyList(), endOfQuarter, zone))
        val a = Advisor.advise(s, emptyList(), emptyList(), of, endOfQuarter, zone, { "$it" })
        assertTrue(a.single().text.contains("2 lượt phòng chờ hết hạn ngày 31/12"))
        assertTrue(advise(listOf(c), emptyList()).isEmpty())
    }

    @Test fun feeWaiverNearDeadline() {
        val c = card(1, RewardPolicy(feeWaiverSpend = 10_000_000), feeMonth = 12)
        val a = advise(listOf(c), listOf(tx(8_000_000, "2026-03-05")))
        assertTrue(a.single().text.contains("chi thêm 2000000 trước tháng 12"))
    }
}
