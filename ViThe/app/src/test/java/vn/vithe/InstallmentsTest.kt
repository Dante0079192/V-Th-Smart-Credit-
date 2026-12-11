package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Billing
import vn.vithe.domain.Categorizer
import vn.vithe.domain.InstallmentFeeMode
import vn.vithe.domain.InstallmentPlan
import vn.vithe.domain.Installments
import vn.vithe.domain.RewardPeriod
import vn.vithe.domain.RewardPolicy
import vn.vithe.domain.Rewards
import java.time.LocalDate
import java.time.ZoneOffset

class InstallmentsTest {
    private val zone = ZoneOffset.UTC
    private fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(zone).toEpochMilli()
    private val card = CardEntity(id = 1, bank = Bank.TECHCOMBANK, name = "TCB", last4 = "1744", creditLimit = 50_000_000, statementDay = 20, dueDays = 15)
    private fun buy(plan: InstallmentPlan?) = TransactionEntity(
        id = 1, cardId = 1, amount = 12_000_000, type = TxType.EXPENSE, merchant = "Bệnh viện", time = at("2026-10-05"),
        installment = plan?.let(InstallmentPlan::encode),
    )
    private fun status(txs: List<TransactionEntity>, day: String) = Billing.status(card, txs, LocalDate.parse(day), zone)

    @Test fun upfrontFeeChargedInFirstInstalment() {
        val tx = buy(InstallmentPlan(6, InstallmentFeeMode.UPFRONT, 600_000, "2026-10-20"))
        val s = status(listOf(tx), "2026-10-25")
        assertEquals(12_600_000L, s.currentDebt)            // gốc chiếm hạn mức + phí đã lên sao kê
        assertEquals(2_600_000L, s.amountDue)               // kỳ 1: 2tr gốc + 600k phí
        // Đã trả kỳ 1, sang kỳ 2: chỉ phải trả 2tr gốc
        val paid = listOf(tx, TransactionEntity(id = 2, cardId = 1, amount = 2_600_000, type = TxType.PAYMENT, time = at("2026-10-30")))
        assertEquals(2_000_000L, status(paid, "2026-11-22").amountDue)
    }

    @Test fun monthlyFeeSpreadAcrossInstalments() {
        val tx = buy(InstallmentPlan(6, InstallmentFeeMode.MONTHLY, 600_000, "2026-10-20"))
        assertEquals(2_100_000L, status(listOf(tx), "2026-10-25").amountDue)
        val p = Installments.progress(tx, card, LocalDate.parse("2026-12-25"))!!
        assertEquals(3, p.billed)
        assertEquals(6_000_000L, p.remainingPrincipal)
        assertEquals(LocalDate.parse("2027-01-20"), p.next!!.statement)
        assertEquals(600_000L, p.totalFee)
    }

    @Test fun earlySettlementBillsRemainingPrincipal() {
        val tx = buy(InstallmentPlan(6, InstallmentFeeMode.MONTHLY, 600_000, "2026-10-20", settledOn = "2026-11-05", settleFee = 100_000))
        val portions = Installments.schedule(tx, Installments.plan(tx)!!, card)
        assertEquals(2, portions.size)
        assertEquals(10_000_000L, portions[1].principal)
        assertEquals(100_000L, portions[1].fee)             // phí các kỳ sau không thu, chỉ phí tất toán
        assertEquals(12_200_000L, status(listOf(tx), "2026-11-25").amountDue)
    }

    @Test fun lastInstalmentAbsorbsRounding() {
        val tx = buy(InstallmentPlan(7, InstallmentFeeMode.MONTHLY, 100_000, "2026-10-20"))
        val p = Installments.schedule(tx, Installments.plan(tx)!!, card)
        assertEquals(12_000_000L, p.sumOf { it.principal })
        assertEquals(100_000L, p.sumOf { it.fee })
    }

    @Test fun installmentPurchasesEarnNothingByDefault() {
        val policy = RewardPolicy(baseRate = 1.0, period = RewardPeriod.MONTH)
        val tx = buy(InstallmentPlan(6, firstStatement = "2026-10-20"))
        val of = { t: TransactionEntity -> Categorizer.of(t, emptyMap()) }
        val day = LocalDate.parse("2026-10-25")
        assertEquals(0L, Rewards.estimate(policy, status(listOf(tx), "2026-10-25"), listOf(tx), of, day, zone).earned)
        assertEquals(120_000L, Rewards.estimate(policy.copy(installmentEarns = true), status(listOf(tx), "2026-10-25"), listOf(tx), of, day, zone).earned)
    }

    @Test fun matchesTechcombankQuote() {
        // Ảnh app Techcombank: 17.338.000 ₫, 3 tháng
        val tx = TransactionEntity(id = 1, cardId = 1, amount = 17_338_000, type = TxType.EXPENSE, time = at("2026-11-10"))
        val upfront = InstallmentPlan(3, InstallmentFeeMode.UPFRONT, Installments.feeFromRate(17_338_000, 2.61, 3, InstallmentFeeMode.UPFRONT), "2026-11-20")
        val a = Installments.schedule(tx, upfront, card)
        assertEquals(6_231_855L, a[0].total)                // kỳ đầu gồm 2,61% phí
        assertEquals(5_779_333L, a[1].total)                // các kỳ sau chỉ gốc
        val monthly = InstallmentPlan(3, InstallmentFeeMode.MONTHLY, Installments.feeFromRate(17_338_000, 1.58, 3, InstallmentFeeMode.MONTHLY), "2026-11-20")
        val b = Installments.schedule(tx, monthly, card)
        assertEquals(6_053_273L, b[0].total)                // mỗi kỳ gồm 1,58% lãi
        assertEquals(6_053_273L, b[1].total)
        assertEquals(17_338_000L, b.sumOf { it.principal })
        assertEquals(2.61, Installments.rateFromFee(17_338_000, upfront.fee, 3, InstallmentFeeMode.UPFRONT), 0.001)
        assertEquals(1.58, Installments.rateFromFee(17_338_000, monthly.fee, 3, InstallmentFeeMode.MONTHLY), 0.001)
    }

    @Test fun markPortionsPaidAndRoundTrip() {
        val plan = InstallmentPlan(3, vn.vithe.domain.InstallmentFeeMode.UPFRONT, 0, "2026-11-20")
            .withPaid(0, 5_779_334).withPaid(1, 3_000_000)
        val tx = buy(plan)
        val decoded = InstallmentPlan.decode(InstallmentPlan.encode(plan))!!
        assertEquals(plan.paid, decoded.paid)
        val p = vn.vithe.domain.Installments.progress(tx.copy(installment = InstallmentPlan.encode(plan)), card, LocalDate.parse("2026-12-25"))!!
        assertEquals(1, p.paidCount)                                  // kỳ 2 mới trả một phần
        assertEquals(listOf(1), p.unpaidBilled.map { it.index })     // kỳ 2 đã lên sao kê 20/12 nhưng chưa trả đủ
        assertEquals(emptyMap<Int, Long>(), plan.withPaid(0, 0).withPaid(1, 0).paid)
    }

    @Test fun filterInstallmentOnly() {
        val plain = buy(null).copy(id = 1)
        val inst = buy(InstallmentPlan(3, firstStatement = "2026-11-20")).copy(id = 2)
        val out = vn.vithe.domain.TxFilter(installmentOnly = true).apply(listOf(plain, inst), LocalDate.parse("2026-12-01"), zone)
        assertEquals(listOf(2L), out.map { it.id })
    }

    @Test fun portionLinkedToPayment() {
        val plan = InstallmentPlan(3, firstStatement = "2026-11-20").withPaid(0, 4_000_000, txId = 96).withPaid(1, 4_000_000)
        val back = InstallmentPlan.decode(InstallmentPlan.encode(plan))!!
        assertEquals(mapOf(0 to 96L), back.paidTx)
        assertEquals(emptyMap<Int, Long>(), back.withPaid(0, 0).paidTx)     // bỏ đánh dấu thì bỏ luôn liên kết
        assertEquals(mapOf(1 to 4_000_000L), back.withPaid(0, 0).paid)
    }

    @Test fun upfrontFeeReducesLimitFromConversionButNotDue() {
        // Như Lazada TCB: chi 17/11 (đã lên sao kê 20/11), chuyển góp 3 kỳ phí 171.846 từ 25/11, kỳ đầu sao kê 20/12
        val lazada = buy(InstallmentPlan(3, InstallmentFeeMode.UPFRONT, 171_846, "2026-12-20", convertedOn = "2026-11-25"))
            .copy(amount = 6_584_150, time = at("2026-11-17"))
        val before = status(listOf(lazada), "2026-11-24")
        assertEquals(6_584_150L, before.currentDebt)                  // chưa chuyển đổi: chưa có phí
        val s = status(listOf(lazada), "2026-12-04")
        assertEquals(6_584_150L + 171_846, s.currentDebt)             // phí trừ hạn mức ngay như ngân hàng
        assertEquals(0L, s.amountDue)                                 // sao kê 20/11 không phải trả gốc góp hay phí
        val after = status(listOf(lazada), "2026-12-21")
        assertEquals(6_584_150L + 171_846, after.currentDebt)         // lên sao kê rồi: không cộng phí hai lần
        assertEquals(2_194_716L + 171_846, after.amountDue)           // kỳ đầu: gốc + phí
    }

    @Test fun upfrontFeeOnStatementRightAfterConversion() {
        // Lazada 17/11, chuyển đổi ngay (trước sao kê 20/11): phí lên sao kê 20/11, gốc góp từ 20/12
        val lazada = buy(InstallmentPlan(3, InstallmentFeeMode.UPFRONT, 171_846, "2026-12-20", convertedOn = "2026-11-17"))
            .copy(amount = 6_584_150, time = at("2026-11-17"))
        val p = vn.vithe.domain.Installments.progress(lazada, card, LocalDate.parse("2026-12-04"))!!
        assertEquals(LocalDate.parse("2026-11-20") to 171_846L, p.separateFee)
        assertEquals(0L, p.portions.first().fee)                       // kỳ 1 chỉ còn gốc
        assertEquals(171_846L, p.totalFee)
        val nov = status(listOf(lazada), "2026-12-04")                   // sao kê 20/11: chỉ phải trả phí
        assertEquals(6_584_150L + 171_846, nov.currentDebt)
        assertEquals(171_846L, nov.amountDue)
        val dec = status(listOf(lazada), "2026-12-21")                   // sao kê 20/12: gốc kỳ 1, phí không tính lại
        assertEquals(6_584_150L + 171_846, dec.currentDebt)
        assertEquals(171_846L + 2_194_716, dec.amountDue)              // chưa trả gì: còn phí kỳ trước + gốc kỳ 1
    }

    @Test fun prepaidFirstPortionCountsBeforeStatement() {
        // Trả trước kỳ 1 (04/12) dù kỳ 1 lên sao kê 20/12: tiến độ theo đánh dấu, kỳ tới là kỳ 2
        val plan = InstallmentPlan(3, InstallmentFeeMode.UPFRONT, 171_846, "2026-12-20", convertedOn = "2026-11-17").withPaid(0, 2_194_716)
        val tx = buy(plan).copy(amount = 6_584_150, time = at("2026-11-17"))
        val p = vn.vithe.domain.Installments.progress(tx, card, LocalDate.parse("2026-12-05"))!!
        assertEquals(0, p.billed)
        assertEquals(1, p.paidCount)
        assertEquals(1, p.nextUnpaid!!.index)
        assertEquals(6_584_150L - 2_194_716, p.principalLeftToPay)
    }
}
