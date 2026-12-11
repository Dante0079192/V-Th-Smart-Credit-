package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Category
import vn.vithe.domain.CompareWith
import vn.vithe.domain.ReportFilter
import vn.vithe.domain.ReportUnit
import vn.vithe.domain.Reports
import vn.vithe.ui.shortMoney
import java.time.LocalDate
import java.time.ZoneOffset

class ReportsTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.parse("2026-10-20")
    private fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(zone).toEpochMilli()
    private val of = { t: TransactionEntity -> Categorizer.of(t, emptyMap()) }
    private fun tx(amount: Long, date: String, card: Long = 1, merchant: String = "Shopee", type: TxType = TxType.EXPENSE) =
        TransactionEntity(cardId = card, amount = amount, type = type, merchant = merchant, time = at(date))
    private fun card(id: Long, name: String = "Thẻ $id", opened: String = "2026-01-01", debt: Long = 0) = CardEntity(
        id = id, bank = Bank.MB, name = name, last4 = "000$id", creditLimit = 100_000_000, statementDay = 20, dueDays = 15,
        createdAt = at(opened), initialDebt = debt,
    )
    private fun filter(unit: ReportUnit = ReportUnit.MONTH, compare: CompareWith = CompareWith.PREVIOUS, anchor: LocalDate = today) =
        ReportFilter(unit, anchor, compare)

    @Test fun weeksRunMondayToSunday() {
        // 08/11/2026 là Chủ nhật
        val w = Reports.range(ReportUnit.WEEK, LocalDate.parse("2026-11-08"))
        assertEquals(LocalDate.parse("2026-11-02"), w.start)
        assertEquals(LocalDate.parse("2026-11-08"), w.end)
        assertEquals("Tuần 02/11 – 08/11/2026", w.label)
        assertEquals(LocalDate.parse("2026-10-26"), Reports.range(ReportUnit.WEEK, Reports.shift(ReportUnit.WEEK, w.start, -1)).start)
        assertEquals(12, Reports.series(ReportUnit.WEEK, w.start, 12).map { it.start }.distinct().size)
        // Tuần đang chạy dở (thứ Tư) so với đúng 3 ngày đầu tuần trước
        val txs = listOf(tx(100_000, "2026-10-26"), tx(200_000, "2026-10-29"), tx(50_000, "2026-11-03"))
        val c = Reports.compare(txs, filter(ReportUnit.WEEK, anchor = LocalDate.parse("2026-11-04")), LocalDate.parse("2026-11-04"), zone)
        assertEquals(50_000L, c.current)
        assertEquals(100_000L, c.previous)
    }

    @Test fun rangesAndLabels() {
        val m = Reports.range(ReportUnit.MONTH, today)
        assertEquals(LocalDate.parse("2026-10-01"), m.start)
        assertEquals(LocalDate.parse("2026-10-31"), m.end)
        assertEquals("Tháng 10/2026", m.label)
        val q = Reports.range(ReportUnit.QUARTER, today)
        assertEquals("Quý 4/2026", q.label)
        assertEquals(LocalDate.parse("2026-12-31"), q.end)
        assertEquals("Năm 2026", Reports.range(ReportUnit.YEAR, today).label)
        val s = Reports.series(ReportUnit.QUARTER, today, 8)
        assertEquals(8, s.size)
        assertEquals("Q1/25", s.first().shortLabel)
        assertEquals("Q4/26", s.last().shortLabel)
    }

    @Test fun inProgressPeriodComparesSameNumberOfDays() {
        val txs = listOf(
            tx(1_200_000, "2026-10-10"),
            tx(1_000_000, "2026-09-10"),     // cùng khoảng ngày 1→20
            tx(9_000_000, "2026-09-28"),     // sau ngày 20: không so
        )
        val c = Reports.compare(txs, filter(), today, zone)
        assertEquals(1_200_000L, c.current)
        assertEquals(1_000_000L, c.previous)
        assertEquals(20, c.percent)
        assertTrue(c.partial)

        // Kỳ đã kết thúc thì so toàn bộ
        val past = Reports.compare(txs, filter(anchor = LocalDate.parse("2026-09-15")), today, zone)
        assertEquals(false, past.partial)
        assertEquals(10_000_000L, past.current)
    }

    @Test fun compareWithSamePeriodLastYear() {
        val txs = listOf(tx(2_000_000, "2026-10-05"), tx(1_000_000, "2025-10-05"), tx(5_000_000, "2026-09-05"))
        val c = Reports.compare(txs, filter(compare = CompareWith.YEAR_AGO), today, zone)
        assertEquals(1_000_000L, c.previous)
        assertEquals("Tháng 10/2025", c.previousLabel)
        assertEquals(100, c.percent)
        assertNull(Reports.compare(listOf(tx(1, "2026-10-05")), filter(), today, zone).percent)
    }

    @Test fun spendTxsFiltersAndUnusual() {
        val txs = listOf(
            tx(100_000, "2026-10-01"), tx(200_000, "2026-10-02"), tx(300_000, "2026-10-03"),
            tx(17_338_000, "2026-10-04", merchant = "MANULIFE"),
            tx(5_000_000, "2026-10-05", type = TxType.PAYMENT),
            TransactionEntity(cardId = null, amount = 1, type = TxType.EXPENSE),
            tx(500, "2026-10-06").copy(needsReview = true),
        )
        assertEquals(4, Reports.spendTxs(txs, false).size)
        assertEquals(listOf(100_000L, 200_000L, 300_000L), Reports.spendTxs(txs, true).map { it.amount })
        // Khoản hơi lớn nhưng dưới 5tr không bị coi là bất thường
        assertEquals(2, Reports.spendTxs(listOf(tx(100_000, "2026-10-01"), tx(4_000_000, "2026-10-02")), true).size)
    }

    @Test fun categoryChangesAndFoldIntoOther() {
        val txs = listOf(
            tx(500_000, "2026-10-01", merchant = "Highlands"), tx(100_000, "2026-09-01", merchant = "Highlands"),
            tx(300_000, "2026-09-02", merchant = "Shopee"),
            tx(50_000, "2026-10-02", merchant = "Shopee"),
            tx(10_000, "2026-10-03", merchant = "Netflix"),
        )
        val changes = Reports.categoryChanges(txs, filter(), of, today, zone)
        assertEquals(Category.FOOD, changes.first().category)
        assertEquals(400_000L, changes.first().delta)
        assertEquals(-250_000L, changes.first { it.category == Category.ONLINE }.delta)

        val ranges = Reports.series(ReportUnit.MONTH, today, 2)
        val top = Reports.topCategories(txs, ranges, of, zone, limit = 2)
        assertEquals(listOf(Category.FOOD, Category.ONLINE), top)
        val series = Reports.categorySeries(txs, ranges, top, of, zone)
        assertEquals(10_000L, series[1][Category.OTHER])       // Netflix gộp vào Khác
        assertNull(series[1][Category.DIGITAL])
    }

    @Test fun cardReportsDebtAndIdle() {
        val cards = listOf(card(1, "A", debt = 1_000_000), card(2, "B"), card(3, "C", opened = "2026-10-01"))
        val txs = listOf(
            tx(3_000_000, "2026-10-05", 1), tx(1_000_000, "2026-10-06", 2), tx(1_000_000, "2026-10-07", 2),
            tx(2_000_000, "2026-09-05", 1), tx(1_000_000, "2026-10-08", 1, type = TxType.PAYMENT),
        )
        val spend = Reports.spendTxs(txs, false)
        val r = Reports.cardReports(cards, spend, filter(), today, zone)
        assertEquals(listOf("A", "B", "C"), r.map { it.card.name })
        assertEquals(60, r[0].share)
        assertEquals(1_000_000L, r[1].average)
        assertEquals(2_000_000L, r[0].previous)

        // Cuối T9: A = 1tr + 2tr. T10 (đến hôm nay): A = 1 + 2 + 3 - 1, B = 2
        assertEquals(listOf(3_000_000L, 7_000_000L), Reports.debtSeries(cards, txs, Reports.series(ReportUnit.MONTH, today, 2), today, zone))

        val idle = Reports.idleCards(cards + card(4, "D"), txs + tx(1, "2026-03-01", 4), today, zone)
        assertEquals(listOf("D"), idle.map { it.first.name })   // C mới mở dưới 60 ngày nên chưa tính
        assertTrue(idle.single().second!! > 60)
    }

    @Test fun summaries() {
        val txs = listOf(tx(2_000_000, "2026-10-01", merchant = "Highlands"), tx(1_000_000, "2026-09-01", merchant = "Highlands"))
        val c = Reports.compare(txs, filter(), today, zone)
        val text = Reports.spendingSummary(c, Reports.categoryChanges(txs, filter(), of, today, zone)) { "$it" }
        assertEquals("Chi cao hơn tháng 9/2026 100%, chủ yếu do Ăn uống.", text)
        assertEquals("Kỳ này chưa có chi tiêu nào.", Reports.spendingSummary(Reports.compare(emptyList(), filter(), today, zone), emptyList()) { "$it" })
        assertEquals("Kỳ này chưa có thẻ nào phát sinh chi tiêu.", Reports.cardSummary(emptyList()))
    }

    @Test fun shortMoneyFormat() {
        assertEquals("28,5tr", shortMoney(28_500_000))
        assertEquals("17tr", shortMoney(17_000_000))
        assertEquals("850k", shortMoney(850_000))
        assertEquals("0", shortMoney(0))
    }
}
