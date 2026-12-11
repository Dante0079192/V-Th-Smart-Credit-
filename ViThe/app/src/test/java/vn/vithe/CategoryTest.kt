package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Category
import vn.vithe.domain.Insights
import vn.vithe.domain.Rewards
import vn.vithe.domain.TxFilter
import java.time.LocalDate
import java.time.ZoneOffset

class CategoryTest {

    @Test fun guessesRealMerchants() {
        // Nơi giao dịch thật trong ảnh chụp / nhật ký
        assertEquals(Category.TRANSPORT, Categorizer.guess("Grab* KVLRMCBE5KLA-G-7"))
        assertEquals(Category.ONLINE, Categorizer.guess("Shopee"))
        assertEquals(Category.INSURANCE, Categorizer.guess("MANULIFE VIETNAM"))
        assertEquals(Category.DIGITAL, Categorizer.guess("NETFLIX.COM"))
        assertEquals(Category.DIGITAL, Categorizer.guess("Google YouTube"))
        assertEquals(Category.FOOD, Categorizer.guess("PAYOO-REVICOFFEEHCM03B"))
        assertEquals(Category.FOOD, Categorizer.guess("CUA HANG DO UONG QUAFE"))
        assertEquals(Category.FOOD, Categorizer.guess("NHA HANG PHO 100"))
        assertEquals(Category.TRANSPORT, Categorizer.guess("GRAB"))
    }

    @Test fun digitalSubscriptions() {
        assertEquals(Category.DIGITAL, Categorizer.guess("GOOGLE*GOOGLE ONE"))
        assertEquals(Category.DIGITAL, Categorizer.guess("GOOGLE *PLAY"))
        assertEquals(Category.DIGITAL, Categorizer.guess("APPLE.COM/BILL"))
        assertEquals(Category.DIGITAL, Categorizer.guess("OPENAI *CHATGPT SUBSCR"))
        assertEquals(Category.DIGITAL, Categorizer.guess("SPOTIFY P2F3A"))
        assertEquals(Category.SHOPPING, Categorizer.guess("APPLE STORE NGUYEN HUE"))
        assertEquals(Category.ENTERTAINMENT, Categorizer.guess("CGV VINCOM"))
        assertEquals(Category.OTHER, Categorizer.guess("PROMOTION CENTER"))
        assertEquals(Category.DIGITAL, Rewards.parseQuestion("netflix 260k").category)
        assertEquals(Category.DIGITAL, Rewards.parseQuestion("260k dịch vụ số").category)
    }

    @Test fun groupWithEveryOldCategoryIncludesDigital() {
        val old = Category.entries.filter { it != Category.DIGITAL }.joinToString(",") { "\"${it.name}\"" }
        val all = vn.vithe.domain.RewardPolicy.decode("""{"categories":[{"categories":[$old],"rate":1.0}]}""")!!
        assertEquals(true, Category.DIGITAL.name in all.categories.single().allCategories)
        val some = vn.vithe.domain.RewardPolicy.decode("""{"categories":[{"categories":["ONLINE"],"rate":5.0}]}""")!!
        assertEquals(listOf("ONLINE"), some.categories.single().allCategories)
    }

    @Test fun healthMerchantsAndWords() {
        assertEquals(Category.HEALTH, Categorizer.guess("PAYOO FPTLONGCHAU81828"))
        assertEquals(Category.HEALTH, Categorizer.guess("MPOS*BVIENNHITW"))
        assertEquals(Category.HEALTH, Categorizer.guess("mua thuốc 98k"))
        assertEquals(Category.HEALTH, vn.vithe.domain.Rewards.parseQuestion("mua thuốc 98k").category)
        assertEquals(98_000L, vn.vithe.domain.Rewards.parseQuestion("mua thuốc 98k").amount)
    }

    @Test fun specificBrandsBeatGenericWords() {
        assertEquals(Category.FOOD, Categorizer.guess("GrabFood"))
        assertEquals(Category.FOOD, Categorizer.guess("ShopeeFood - Com tam"))
        assertEquals(Category.GROCERY, Categorizer.guess("Co.op Food Q3"))
        assertEquals(Category.GROCERY, Categorizer.guess("CIRCLE K VN"))
        assertEquals(Category.TRAVEL, Categorizer.guess("Agoda hotel"))
        assertEquals(Category.FOOD, Categorizer.guess("Cà phê Muối"))   // có dấu vẫn nhận
        assertEquals(Category.OTHER, Categorizer.guess("ABC XYZ 123"))
        assertEquals(Category.OTHER, Categorizer.guess(""))
    }

    @Test fun explicitThenLearnedThenGuess() {
        val tx = TransactionEntity(cardId = 1, amount = 50_000, type = TxType.EXPENSE, merchant = "Grab* ABC123")
        assertEquals(Category.TRANSPORT, Categorizer.of(tx, emptyMap()))
        // Người dùng nhớ "Grab" là Ăn uống -> áp cho mọi biến thể "Grab* ..."
        val learned = mapOf(Categorizer.merchantKey("GRAB") to Category.FOOD.name)
        assertEquals(Category.FOOD, Categorizer.of(tx, learned))
        // Danh mục riêng của giao dịch thắng tất cả
        assertEquals(Category.TRAVEL, Categorizer.of(tx.copy(category = Category.TRAVEL.name), learned))
        // Thanh toán thẻ không có danh mục
        assertNull(Categorizer.of(tx.copy(type = TxType.PAYMENT), learned))
    }

    @Test fun byCategoryAndFilter() {
        val zone = ZoneOffset.UTC
        val today = LocalDate.parse("2026-10-30")
        fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(zone).toEpochMilli()
        val txs = listOf(
            TransactionEntity(id = 1, cardId = 1, amount = 100_000, type = TxType.EXPENSE, merchant = "Highlands", time = at("2026-10-05")),
            TransactionEntity(id = 2, cardId = 1, amount = 20_000, type = TxType.REFUND, merchant = "Highlands", time = at("2026-10-06")),
            TransactionEntity(id = 3, cardId = 2, amount = 500_000, type = TxType.EXPENSE, merchant = "Shopee", time = at("2026-10-07")),
            TransactionEntity(id = 4, cardId = 2, amount = 900_000, type = TxType.PAYMENT, merchant = "Thanh toán", time = at("2026-10-08")),
            TransactionEntity(id = 5, cardId = 2, amount = 70_000, type = TxType.EXPENSE, merchant = "Shopee", time = at("2026-09-30")),
        )
        val of = { tx: TransactionEntity -> Categorizer.of(tx, emptyMap()) }
        assertEquals(listOf(Category.ONLINE to 500_000L, Category.FOOD to 80_000L), Insights.byCategory(txs, today, zone, of))
        assertEquals(
            listOf(1L, 2L),
            TxFilter(categories = setOf(Category.FOOD.name)).apply(txs, today, zone, categoryOf = of).map { it.id },
        )
    }
}
