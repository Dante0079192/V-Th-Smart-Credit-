package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.vithe.data.Bank
import vn.vithe.data.TxType
import vn.vithe.parser.NotificationParser
import vn.vithe.parser.ParsedTx

/** Mẫu thật chép từ ảnh chụp trong thư mục Transaction (29-30/10/2026). */
class RealBankSamplesTest {

    private fun check(text: String, amount: Long, type: TxType, last4: String, merchant: String? = null): ParsedTx {
        val p = NotificationParser.parse(text)!!
        assertEquals(amount, p.amount)
        assertEquals(type, p.type)
        assertEquals(last4, p.last4)
        assertEquals(merchant, p.merchant)
        return p
    }

    // MB Bank

    @Test fun mbJcbExpense() = check(
        """Thông báo biến động số dư
MB JCB: SD THE [356419....6849]
Ngày GD: [2026-10-29 13:06:14]
Số tiền GD: - 44,402 VND
Hạn mức còn lại: 37,395,008 VND
Nội dung giao dịch: Giao dịch chi tiêu tại Grab* KVLRMCBE5KLA-G-7""",
        44_402, TxType.EXPENSE, "6849", "Grab* KVLRMCBE5KLA-G-7",
    ).let {}

    @Test fun mbJcbIncoming() = check(
        """Thông báo biến động số dư
MB JCB: SD THE [356419....6849]
Ngày GD: [2026-10-29 13:07:40]
Số tiền GD: +44,402 VND
Phí: +0 VND
TKTT:
Nội dung GD: Giao dịch cộng tiền vào thẻ qua EMB
http://bit.ly/Khuyen_mai_the;""",
        44_402, TxType.PAYMENT, "6849", "Giao dịch cộng tiền vào thẻ qua EMB",
    ).let {}

    @Test fun mbVisaExpense() = check(
        """Thông báo biến động số dư
MB VISA: SD THE [472615....4327]
Ngày GD: [2026-10-29 09:40:41]
Số tiền GD: - 10,080,000 VND
Hạn mức còn lại: 37,439,410 VND
Nội dung giao dịch: Giao dịch chi tiêu tại Shopee""",
        10_080_000, TxType.EXPENSE, "4327", "Shopee",
    ).let {}

    @Test fun mbVisaIncoming() = check(
        """Thông báo biến động số dư
MB VISA: SD THE [472615....4327]
Ngày GD: [2026-10-29 21:52:41]
Số tiền GD: +2,000,790 VND
Phí: +0 VND
TKTT:
Nội dung GD: Giao dịch cộng tiền vào thẻ qua EMB
http://bit.ly/Khuyen_mai_the;""",
        2_000_790, TxType.PAYMENT, "4327", "Giao dịch cộng tiền vào thẻ qua EMB",
    ).let {}

    // Techcombank

    @Test fun tcbExpense() = check(
        """Thẻ: 4 .... .... 1744
Số tiền: - VND 17,338,000
Hạn mức khả dụng tạm tính: VND 52,421,100
Thanh toán tại MANULIFE VIETNAM""",
        17_338_000, TxType.EXPENSE, "1744", "MANULIFE VIETNAM",
    ).let {}

    @Test fun tcbPayment() = check(
        """Thẻ: 4 .... .... 1744
Số tiền GD: + VND 292,252
Hạn mức khả dụng: VND 70,000,000
Thanh toán dư nợ thẻ tín dụng ngày 23/10/2026""",
        292_252, TxType.PAYMENT, "1744",
    ).let {}

    // VPBank (nội dung thật trong nhật ký trên máy, 30/10/2026)

    @Test fun vpbankCardExpense() = check(
        "- 335,412 ₫ - Thẻ: 5243 **** **** 1499\nSố dư: 110,322,026 ₫\nchi tieu Shopee",
        335_412, TxType.EXPENSE, "1499", "Shopee",
    ).let {}

    @Test fun vpbankCardIncoming() = check(
        "+ 1,000,000 ₫ - Thẻ: 5243 **** **** 1499\nSố dư: 111,322,026 ₫\nthanh toan the tin dung",
        1_000_000, TxType.PAYMENT, "1499", "thanh toan the tin dung",
    ).let {}

    @Test fun vpbankOtherNotificationsAreNotTransactions() {
        assertNull(NotificationParser.parse("Thông báo VPBank - Quý khách có thông báo biến động số dư mới"))
        assertNull(NotificationParser.parse("- 50,000 ₫ - Tài khoản: 123456789\nSố dư: 1,000,000 ₫\nchuyen tien"))
    }

    // HSBC

    @Test fun hsbcCharge() = check(
        "Credit card transaction - Your Credit card X1349 has been charged VND35,000 at PAYOO-REVICOFFEEHCM03B on 14/10/2026. " +
            "Your current balance is VND750,562 and available limit is VND167,249,438.",
        35_000, TxType.EXPENSE, "1349", "PAYOO-REVICOFFEEHCM03B",
    ).let {}

    @Test fun hsbcChargeMultiWordMerchant() = check(
        "Your Credit card X1349 has been charged VND637,200 at NHA HANG PHO 100 on 14/10/2026. " +
            "Your current balance is VND603,062 and available limit is VND167,396,938.",
        637_200, TxType.EXPENSE, "1349", "NHA HANG PHO 100",
    ).let {}

    @Test fun hsbcPayment() = check(
        "Successful Credit card payment - Your Credit card X1349 has received a payment amount of VND750,562 on 15/10/2026. " +
            "The current balance is VND35,000-.",
        750_562, TxType.PAYMENT, "1349",
    ).let {}

    @Test fun hsbcReversal() = check(
        "Credit card transaction reversal - Transaction on Credit card X1349 with amount VND1,000 at GRAB on 12/10/2026 has been reversed. " +
            "Current balance is VND34,138- and available limit is VND168,034,138.",
        1_000, TxType.REFUND, "1349", "GRAB",
    ).let {}

    // UOB (email trong Outlook: người gửi - tiêu đề + phần xem trước)

    @Test fun uobExpenseEmail() {
        val text = "unialerts@uobgroup.com - Thong Bao Giao Dich The/ Card Transaction Alert\n[English below] Kinh gui Quy khach, " +
            "The cua Quy khach voi so cuoi 8843 da thuc hien giao dich 287,000 VND vao ngay 29/10/2026."
        assertEquals(Bank.UOB, Bank.detectEmail(text))
        check(text, 287_000, TxType.EXPENSE, "8843")
    }

    @Test fun uobExpenseEnglishOnly() = check(
        "Dear Valued Customer, Your card ending in 8843 was used for a transaction of VND 287,000 on 29/10/2026.",
        287_000, TxType.EXPENSE, "8843",
    ).let {}

    @Test fun uobPaymentEmail() {
        val text = "unialerts@uobgroup.com - Giao Dich Thanh Toan Du No The/ Payment Received Alert\nKinh gui Quy khach, " +
            "UOB Viet Nam da nhan khoan thanh toan the Tin Dung so duoi ket thuc 8843 voi so tien 519,168 VND vao ngay 30/10/2026."
        assertEquals(Bank.UOB, Bank.detectEmail(text))
        check(text, 519_168, TxType.PAYMENT, "8843")
        check(
            "UOB Vietnam has received a payment of 519,168 VND for your Credit Card ending with 8843 on 30/10/2026.",
            519_168, TxType.PAYMENT, "8843",
        )
    }

    @Test fun uobBillPaymentDuplicateIgnored() {
        val text = "unialerts@uobgroup.com - UOB Personal Internet Banking Notification Alerts\n" +
            "You have made/scheduled bill payment(s) totaling VND 519168 at 10:05AM, 30/10/2026, VN Time."
        assertEquals(Bank.UOB, Bank.detectEmail(text))
        assertNull(NotificationParser.parse(text))
    }

    // Thông báo bắt được trên máy 30/10/2026 (Cài đặt > Nhật ký): trả thẻ từ tài khoản sinh 2 thông báo

    @Test fun tcbLiveCardPayment() = check(
        """+ VND 1,000 - Thẻ 4 .... .... 1744
Số tiền GD: + VND 1,000
Hạn mức khả dụng: VND 52,423,000
Thanh toán dư nợ thẻ tín dụng ngày 30/10/2026""",
        1_000, TxType.PAYMENT, "1744",
    ).let {}

    @Test fun tcbLiveAccountDebitIgnored() {
        assertNull(NotificationParser.parse("""- VND 1,000 - Tài khoản: 19020000000000
Số dư: VND 407,870
Thanh toan no the tin dung _ So tien 1000 VND _ Ngay 30/10/2026
"""))
    }

    @Test fun mbLiveCardPaymentWithPipes() = check(
        "Thông báo biến động số dư - MB VISA: SD THE [472615....4327]|Ngày GD: [2026-10-30 11:14:49]|Số tiền GD: +1,000 VND|TKTT: |" +
            "Nội dung GD: Giao dịch cộng tiền vào thẻ qua EMB http://bit.ly/Khuyen_mai_the;",
        1_000, TxType.PAYMENT, "4327", "Giao dịch cộng tiền vào thẻ qua EMB",
    ).let {}

    @Test fun mbLiveExpenseWithPipesStopsMerchantAtPipe() = check(
        "Thông báo biến động số dư - MB JCB: SD THE [356419....6849]|Ngày GD: [2026-10-29 13:06:14]|Số tiền GD: - 44,402 VND|" +
            "Hạn mức còn lại: 37,395,008 VND|Nội dung giao dịch: Giao dịch chi tiêu tại Grab* KVLRMCBE5KLA-G-7|",
        44_402, TxType.EXPENSE, "6849", "Grab* KVLRMCBE5KLA-G-7",
    ).let {}

    @Test fun mbLiveAccountDebitsIgnored() {
        assertNull(NotificationParser.parse(
            "Thông báo biến động số dư - TK 00xxx677|GD: -1,000VND 30/10/26 11:14|SD:179,406VND|ND: Thanh toan sao ke the tin dung",
        ))
        assertNull(NotificationParser.parse(
            "Thông báo biến động số dư - TK 00xxx677|GD: -193,200VND 30/10/26 11:13 |SD: 180,406VND|ND: WATER CNDTTHANH WATER 1000000000 I5BL00EW9TZB.BP1 ",
        ))
    }

    @Test fun otherEmailsNotTreatedAsBank() {
        assertNull(Bank.detectEmail("Shopee - Đơn hàng của bạn đã được giao, tổng 250,000 VND"))
    }
}
