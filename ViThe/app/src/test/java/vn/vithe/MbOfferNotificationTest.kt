package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.vithe.data.TxType
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Category
import vn.vithe.parser.NotificationParser

class MbOfferNotificationTest {
    private val offer = "ĐẶC QUYỀN - TRẢ GÓP LÃI SUẤT 0% - 🎉 CHÚC MỪNG! Giao dịch 2,332,800 VND tại DMARIS SMART CITY với thẻ VISA 472615....4327 " +
        "đủ điều kiện trả góp🎁 0% lãi suất, kỳ hạn linh hoạt tới 24 tháng. ✨ Chi tiêu dễ dàng 💳 - Trả góp nhẹ nhàng 💸"
    private val balance = "Thông báo biến động số dư - MB VISA: SD THE [472615....4327]|Ngày GD: [2026-12-04 13:30:04]|Số tiền GD: - 2,332,800 VND|" +
        "Hạn mức còn lại: 39,901,668 VND|Nội dung giao dịch: Giao dịch chi tiêu tại DMARIS SMART CITY"

    @Test fun installmentOfferIsSecondaryWithCleanMerchant() {
        val p = NotificationParser.parse(offer)!!
        assertTrue(p.secondary)
        assertEquals(2_332_800L, p.amount)
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals("4327", p.last4)
        assertEquals("DMARIS SMART CITY", p.merchant)
    }

    @Test fun balanceNotificationIsPrimary() {
        val p = NotificationParser.parse(balance)!!
        assertFalse(p.secondary)
        assertEquals(2_332_800L, p.amount)
        assertEquals("4327", p.last4)
    }

    @Test fun smartIsNotSupermarket() {
        assertEquals(Category.OTHER, Categorizer.guess("DMARIS SMART CITY"))
        assertEquals(Category.GROCERY, Categorizer.guess("LOTTE MART Q7"))
        assertEquals(Category.GROCERY, Categorizer.guess("WCM_WINMART 1698"))
    }
}
