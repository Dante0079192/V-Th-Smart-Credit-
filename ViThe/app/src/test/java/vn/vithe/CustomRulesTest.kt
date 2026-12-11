package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.CustomRuleEntity
import vn.vithe.data.RuleSource
import vn.vithe.data.TxType
import vn.vithe.parser.CustomRules
import vn.vithe.parser.NotificationParser

class CustomRulesTest {

    /** Tạo mẫu bằng cách đánh dấu đúng các đoạn chữ trong mẫu, như người dùng bôi chọn. */
    private fun rule(
        sample: String,
        amount: String,
        last4: String? = null,
        merchant: String? = null,
        defaultType: TxType = TxType.EXPENSE,
        paymentKeywords: String = "",
    ): CustomRuleEntity {
        fun span(s: String) = sample.indexOf(s).also { require(it >= 0) { "không thấy '$s'" } }.let { it until it + s.length }
        val a = span(amount)
        val l = last4?.let(::span)
        val m = merchant?.let(::span)
        return CustomRuleEntity(
            bank = Bank.VPBANK, name = "test", sourceType = RuleSource.EMAIL, sourceValue = "vpbank.com.vn", sample = sample,
            amountStart = a.first, amountEnd = a.last + 1,
            last4Start = l?.first, last4End = l?.let { it.last + 1 },
            merchantStart = m?.first, merchantEnd = m?.let { it.last + 1 },
            defaultType = defaultType, paymentKeywords = paymentKeywords,
        )
    }

    @Test fun emailRuleLearnsFromOneSample() {
        // Mẫu email giả lập cho ngân hàng chưa hỗ trợ
        val r = rule(
            "VPBank thong bao: The tin dung so cuoi 5678 vua thanh toan 1.250.000 VND tai CIRCLE K luc 10:20 30/10/2026.",
            amount = "1.250.000", last4 = "5678", merchant = "CIRCLE K",
        )
        val self = CustomRules.parse(r, r.sample)!!
        assertEquals(1_250_000L, self.amount)

        val p = CustomRules.parse(r, "VPBank thông báo: Thẻ tín dụng số cuối 5678 vừa thanh toán 89.000 VND tại HIGHLANDS COFFEE lúc 08:01 01/11/2026.")!!
        assertEquals(89_000L, p.amount)
        assertEquals("5678", p.last4)
        assertEquals("HIGHLANDS COFFEE", p.merchant)
        assertEquals(TxType.EXPENSE, p.type)
    }

    @Test fun signBeforeCurrencyDecidesDirection() {
        val r = rule(
            "Thẻ: 4 .... .... 1744\nSố tiền: - VND 17,338,000\nHạn mức khả dụng tạm tính: VND 52,421,100\nThanh toán tại MANULIFE VIETNAM",
            amount = "17,338,000", last4 = "1744", merchant = "MANULIFE VIETNAM",
        )
        val spend = CustomRules.parse(r, "Thẻ: 4 .... .... 1744\nSố tiền: - VND 231,000\nHạn mức khả dụng tạm tính: VND 69,769,000\nThanh toán tại NETFLIX.COM")!!
        assertEquals(231_000L, spend.amount)
        assertEquals(TxType.EXPENSE, spend.type)
        assertEquals("NETFLIX.COM", spend.merchant)

        val refund = CustomRules.parse(r, "Thẻ: 4 .... .... 1744\nSố tiền: + VND 66,667\nHạn mức khả dụng tạm tính: VND 1,169,713,248\nThanh toán tại Google YouTube")!!
        assertEquals(TxType.PAYMENT, refund.type)
        assertEquals(66_667L, refund.amount)
    }

    @Test fun defaultTypeAndKeywordsWithoutSign() {
        val r = rule(
            "UOB Vietnam has received a payment of 519,168 VND for your Credit Card ending with 8843 on 30/10/2026.",
            amount = "519,168", last4 = "8843", defaultType = TxType.PAYMENT,
        )
        val p = CustomRules.parse(r, "UOB Vietnam has received a payment of 2,000,000 VND for your Credit Card ending with 8843 on 01/12/2026.")!!
        assertEquals(TxType.PAYMENT, p.type)
        assertEquals(2_000_000L, p.amount)

        val kw = rule("GD the 1234: 150,000 VND. ND: hoan tien don hang", amount = "150,000", last4 = "1234", paymentKeywords = "hoan tien")
        assertEquals(TxType.PAYMENT, CustomRules.parse(kw, kw.sample)!!.type)
    }

    @Test fun longVariablePartBetweenFieldsIsWildcarded() {
        val r = rule(
            "Kinh gui Quy khach, the ket thuc 9999 da phat sinh giao dich. Chi tiet: day la mot doan gioi thieu rat dai thay doi theo tung email cua ngan hang. So tien: 300,000 VND.",
            amount = "300,000", last4 = "9999",
        )
        val p = CustomRules.parse(r, "Kinh gui Quy khach, the ket thuc 9999 da phat sinh giao dich. Noi dung khac hoan toan o giua. So tien: 75,500 VND.")!!
        assertEquals(75_500L, p.amount)
    }

    @Test fun unrelatedTextDoesNotMatch() {
        val r = rule("The tin dung so cuoi 5678 vua thanh toan 1.250.000 VND tai CIRCLE K luc 10:20", amount = "1.250.000", last4 = "5678", merchant = "CIRCLE K")
        assertNull(CustomRules.parse(r, "Shopee: Don hang 250.000 VND da giao thanh cong"))
    }

    @Test fun validateCatchesBadMarks() {
        val sample = "The 1234 thanh toan 50,000 VND"
        assertNull(CustomRules.validate(sample, CustomRules.Fields(amount = 19..24, last4 = 4..7)))
        assertEquals("4 số cuối phải đúng 4 chữ số", CustomRules.validate(sample, CustomRules.Fields(amount = 19..24, last4 = 4..6)))
        assertEquals("Vùng số tiền phải có chữ số", CustomRules.validate(sample, CustomRules.Fields(amount = 9..18)))
        assertEquals("Các vùng đánh dấu bị chồng lên nhau", CustomRules.validate(sample, CustomRules.Fields(amount = 19..24, merchant = 15..20)))
    }

    @Test fun guessHighlightsFieldsOfPastedSample() {
        val text = "Your Credit card X1349 has been charged VND35,000 at PAYOO-REVICOFFEEHCM03B on 14/10/2026."
        val g = NotificationParser.locate(text)!!
        assertEquals("35,000", text.substring(g.amount))
        assertEquals("1349", text.substring(g.last4!!))
        assertEquals("PAYOO-REVICOFFEEHCM03B", text.substring(g.merchant!!))

        val generic = "Thẻ tín dụng ****5678 vừa thanh toán 350.000 VNĐ tại GRAB lúc 09:15 28/10"
        val gg = NotificationParser.locate(generic)!!
        assertEquals("350.000", generic.substring(gg.amount))
        assertEquals("5678", generic.substring(gg.last4!!))
        assertNotNull(gg.merchant)
    }
}
