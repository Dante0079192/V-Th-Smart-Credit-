package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.vithe.data.CreditKind
import vn.vithe.data.DebtAllocationEntity
import vn.vithe.data.DebtEntryEntity
import vn.vithe.data.DebtKind
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Debts
import java.time.LocalDate
import java.time.ZoneOffset

class DebtsTest {
    private fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun spend(id: Long, amount: Long, date: String, merchant: String = "Shopee") =
        TransactionEntity(id = id, cardId = 1, amount = amount, type = TxType.EXPENSE, merchant = merchant, time = at(date))
    private fun credit(id: Long, amount: Long, date: String, type: TxType = TxType.PAYMENT, kind: CreditKind? = null, refundOf: Long? = null) =
        TransactionEntity(id = id, cardId = 1, amount = amount, type = type, merchant = "", time = at(date), creditKind = kind?.name, refundOf = refundOf)
    private fun charge(id: Long, txId: Long?, amount: Long, date: String = "2026-11-01") =
        DebtEntryEntity(id = id, kind = DebtKind.CHARGE, amount = amount, time = at(date), txId = txId, note = if (txId == null) "Nợ cũ" else "")
    private fun payment(id: Long, amount: Long, txId: Long? = null) = DebtEntryEntity(id = id, kind = DebtKind.PAYMENT, amount = amount, time = at("2026-11-10"), txId = txId)

    @Test fun balanceAndPartialPayments() {
        val txs = listOf(spend(1, 500_000, "2026-11-02"), spend(2, 300_000, "2026-11-03"))
        val entries = listOf(charge(10, 1, 500_000), charge(11, 2, 300_000), charge(12, null, 1_000_000, "2026-09-30"), payment(20, 1_200_000))
        val allocs = listOf(DebtAllocationEntity(1, 20, 12, 1_000_000), DebtAllocationEntity(2, 20, 10, 200_000))
        val l = Debts.ledger(entries, allocs, txs)
        assertEquals(1_800_000L, l.totalCharged)
        assertEquals(600_000L, l.owed)
        assertEquals(listOf(10L, 11L), l.open.map { it.entry.id })
        assertEquals(300_000L, l.chargeOfTx(1)!!.remaining)
        assertEquals(0L, l.unallocated)
    }

    @Test fun cancelledOrderReducesDebtAndDeletedTxDrops() {
        val txs = listOf(spend(1, 500_000, "2026-11-02"), credit(3, 200_000, "2026-11-05", TxType.REFUND, CreditKind.MERCHANT_REFUND, 1))
        val l = Debts.ledger(listOf(charge(10, 1, 500_000), charge(11, 99, 100_000)), emptyList(), txs)
        assertEquals(300_000L, l.chargeOfTx(1)!!.amount)
        assertEquals(1, l.charges.size)            // giao dịch 99 đã xoá
        val full = txs + credit(4, 300_000, "2026-11-06", TxType.REFUND, CreditKind.MERCHANT_REFUND, 1)
        assertEquals(0L, Debts.ledger(listOf(charge(10, 1, 500_000)), emptyList(), full).owed)
    }

    @Test fun allocateInPickedOrderLastOnePartial() {
        val txs = listOf(spend(1, 500_000, "2026-11-02"), spend(2, 300_000, "2026-11-03"))
        val l = Debts.ledger(listOf(charge(10, 1, 500_000), charge(11, 2, 300_000)), emptyList(), txs)
        val byId = l.charges.associateBy { it.entry.id }
        assertEquals(linkedMapOf(11L to 300_000L, 10L to 100_000L), Debts.allocate(400_000, listOf(byId[11]!!, byId[10]!!)))
        assertEquals(mapOf(10L to 500_000L, 11L to 300_000L), Debts.allocate(1_000_000, listOf(byId[10]!!, byId[11]!!)))
    }

    @Test fun asksInAppOnlyForExactMatch() {
        val buy = spend(1, 350_000, "2026-11-02")
        val l = Debts.ledger(listOf(charge(10, 1, 350_000)), emptyList(), listOf(buy))
        val exact = credit(2, 350_000, "2026-11-10", TxType.REFUND)
        assertEquals(listOf(10L), Debts.exactCharges(exact, l).map { it.entry.id })
        assertTrue(Debts.needsAnswer(exact, l))
        // Thanh toán khác số tiền: không vào danh sách, chỉ hỏi qua thông báo khi có nợ trước nó
        val pay = credit(3, 5_000_000, "2026-11-10")
        assertFalse(Debts.needsAnswer(pay, l))
        assertTrue(Debts.shouldAskPayment(pay, l))
        assertFalse(Debts.shouldAskPayment(credit(4, 5_000_000, "2026-10-01"), l))   // trước khoản nợ
        assertFalse(Debts.shouldAskPayment(credit(5, 5_000_000, "2026-11-10", kind = CreditKind.OTHER), l))
        // Đã gắn lần trả thì không hỏi
        val paid = Debts.ledger(listOf(charge(10, 1, 350_000), payment(20, 350_000, txId = 7)), emptyList(), listOf(buy))
        assertFalse(Debts.needsAnswer(credit(7, 350_000, "2026-11-10"), paid))
        // Hết nợ thì không hỏi nữa
        val settled = Debts.ledger(listOf(charge(10, 1, 350_000), payment(20, 350_000)), listOf(DebtAllocationEntity(1, 20, 10, 350_000)), listOf(buy))
        assertFalse(Debts.shouldAskPayment(credit(8, 5_000_000, "2026-11-10"), settled))
    }

    @Test fun statementListsOpenItems() {
        val txs = listOf(spend(1, 500_000, "2026-11-02", "Con Cưng"))
        val l = Debts.ledger(listOf(charge(10, 1, 500_000), payment(20, 100_000)), listOf(DebtAllocationEntity(1, 20, 10, 100_000)), txs)
        val text = Debts.statement(l, "Vợ", { "${it / 1000}k" }, { "02/11" })
        assertTrue(text.startsWith("Vợ còn nợ 400k"))
        assertTrue(text.contains("Con Cưng: 500k (còn 400k)"))
    }

    @Test fun repaymentOnlyMatchesChargesOnSameCard() {
        val buy = spend(1, 350_000, "2026-11-02")                       // thẻ 1
        val other = buy.copy(id = 2, cardId = 2)
        val l = Debts.ledger(listOf(charge(10, 1, 350_000), charge(11, 2, 350_000)), emptyList(), listOf(buy, other))
        val intoCard2 = credit(3, 350_000, "2026-11-10").copy(cardId = 2)
        assertEquals(listOf(11L), Debts.exactCharges(intoCard2, l).map { it.entry.id })
        // Thẻ 3 không có khoản nợ nào: không hỏi
        assertFalse(Debts.shouldAskPayment(credit(4, 900_000, "2026-11-10").copy(cardId = 3), l))
    }

    @Test fun splitSpendingBetweenPeople() {
        val txs = listOf(spend(1, 1_000_000, "2026-11-02"), spend(2, 400_000, "2026-11-03").copy(cardId = 2), spend(3, 600_000, "2026-11-04"))
        val l = Debts.ledger(listOf(charge(10, 1, 1_000_000), charge(11, 2, 200_000)), emptyList(), txs)
        val (total, byCard) = Debts.split(txs, l)
        assertEquals(2_000_000L, total.total)
        assertEquals(1_200_000L, total.theirs)
        assertEquals(800_000L, total.mine)
        assertEquals(1_000_000L, byCard[1L]!!.theirs)
        assertEquals(200_000L, byCard[2L]!!.mine)
    }

    @Test fun merchantVariantsGroupedForStats() {
        val v = vn.vithe.domain.Insights
        assertEquals(v.displayKey("Shopee"), v.displayKey("Shopee.."))
        assertEquals(v.displayKey("Bệnh viện hồng ngọc"), v.displayKey("Bệnh Viện Hồng Ngọc"))
        assertEquals("Shopee", v.cleanName("Shopee.."))
    }

    @Test fun statementedFilterKeepsOnlyChargesBeforeLastStatement() {
        // Thẻ chốt 18/11: khoản 17/11 đã lên sao kê, khoản 20/11 thuộc kỳ mới
        val old = spend(1, 300_000, "2026-11-17")
        val new = spend(2, 400_000, "2026-11-20")
        val f = vn.vithe.domain.TxFilter(period = vn.vithe.domain.Period.STATEMENTED)
        val kept = f.apply(listOf(old, new), LocalDate.parse("2026-11-20"), ZoneOffset.UTC, mapOf(1L to LocalDate.parse("2026-11-19")))
        assertEquals(listOf(1L), kept.map { it.id })
        val l = Debts.ledger(listOf(charge(10, 1, 300_000), charge(11, 2, 400_000)), emptyList(), listOf(old, new))
        val text = Debts.statement(l, "Vợ", { "${it / 1000}k" }, { "dd" }, only = l.open.filter { it.entry.txId == 1L }, title = "Vợ cần trả theo sao kê: 300k")
        assertTrue(text.startsWith("Vợ cần trả theo sao kê: 300k"))
        assertTrue(!text.contains("400k"))
    }

    @Test fun refundAfterPaymentFreesCreditForOtherCards() {
        // Đã trả đơn 180k (thẻ 1), sau đó đơn bị hoàn hết; khoản nợ mới ở thẻ khác phải tự cấn từ 180k đó
        val txs = listOf(
            spend(1, 180_000, "2026-11-13"),
            credit(2, 180_000, "2026-11-17", TxType.REFUND, CreditKind.MERCHANT_REFUND, 1),
            spend(3, 100_000, "2026-11-20").copy(cardId = 2),
            spend(4, 300_000, "2026-11-21").copy(cardId = 3),
        )
        val entries = listOf(charge(10, 1, 180_000), charge(11, 3, 100_000, "2026-11-20"), charge(12, 4, 300_000, "2026-11-21"), payment(20, 180_000))
        val allocs = listOf(DebtAllocationEntity(1, 20, 10, 180_000))
        val l = Debts.ledger(entries, allocs, txs)
        assertEquals(220_000L, l.owed)
        assertEquals(l.owed, l.open.sumOf { it.remaining })             // tổng khớp với các khoản còn mở
        assertEquals(100_000L, l.chargeOfTx(3)!!.autoPaid)               // khoản cũ hơn được cấn trước
        assertTrue(l.chargeOfTx(3)!!.settled)
        assertEquals(80_000L, l.chargeOfTx(4)!!.autoPaid)
        assertEquals(220_000L, l.chargeOfTx(4)!!.remaining)
        assertEquals(0L, l.unallocated)
    }

    @Test fun prepaymentCoversLaterChargesAndKeepsRest() {
        val txs = listOf(spend(1, 100_000, "2026-11-12"))
        val l = Debts.ledger(listOf(payment(20, 250_000), charge(10, 1, 100_000, "2026-11-12")), emptyList(), txs)
        assertTrue(l.open.isEmpty())
        assertEquals(150_000L, l.unallocated)
        assertEquals(-150_000L, l.owed)
    }
}
