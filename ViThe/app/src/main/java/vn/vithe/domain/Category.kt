package vn.vithe.domain

import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.parser.NotificationParser

/**
 * Danh mục chi tiêu, theo cách ngân hàng Việt Nam thường chia ưu đãi hoàn tiền.
 * Tên enum được lưu trong database, không đổi tên các mục đã có.
 */
enum class Category(val label: String, val color: Long) {
    FOOD("Ăn uống", 0xFFE65100),
    GROCERY("Siêu thị", 0xFF2E7D32),
    ONLINE("Mua sắm online", 0xFFD84315),
    SHOPPING("Mua sắm", 0xFFAD1457),
    TRANSPORT("Di chuyển", 0xFF00838F),
    TRAVEL("Du lịch", 0xFF1565C0),
    ENTERTAINMENT("Giải trí", 0xFF6A1B9A),
    DIGITAL("Dịch vụ số", 0xFF00897B),
    BILLS("Hoá đơn", 0xFF4E342E),
    HEALTH("Sức khoẻ", 0xFFC62828),
    EDUCATION("Giáo dục", 0xFF283593),
    INSURANCE("Bảo hiểm", 0xFF37474F),
    WALLET("Nạp ví", 0xFF558B2F),
    OTHER("Khác", 0xFF757575);

    companion object {
        fun of(name: String?): Category? = entries.firstOrNull { it.name == name }
    }
}

/**
 * Gán danh mục theo tên nơi giao dịch. Thứ tự ưu tiên:
 *  1. danh mục người dùng chọn riêng cho giao dịch đó
 *  2. danh mục người dùng đã chọn cho nơi giao dịch này (app "nhớ")
 *  3. từ điển thương hiệu phổ biến ở Việt Nam
 */
object Categorizer {

    /**
     * Từ khoá trên tên nơi giao dịch đã bỏ dấu, chữ thường. Mục cụ thể đặt trước mục chung
     * (grabfood trước grab, shopee food trước shopee).
     */
    private val RULES: List<Pair<Category, List<String>>> = listOf(
        Category.FOOD to listOf(
            "grabfood", "grab food", "shopeefood", "shopee food", "baemin", "befood", "be food", "gofood",
            "highlands", "phuc long", "starbucks", "the coffee house", "katinat", "cong caphe", "trung nguyen",
            "kfc", "lotteria", "mcdonald", "jollibee", "pizza", "domino", "burger king", "texas chicken", "popeyes",
            "haidilao", "manwah", "gogi", "kichi",
        ),
        Category.GROCERY to listOf(
            "winmart", "vinmart", "coopmart", "co.op", "coop food", "bach hoa xanh", "bachhoaxanh", "lotte mart",
            "aeon", "go! ", "big c", "emart", "mm mega", "circle k", "circlek", "7-eleven", "7 eleven", "familymart",
            "family mart", "ministop", "gs25", "kingfood", "satrafoods",
        ),
        Category.ONLINE to listOf("shopee", "lazada", "tiki", "tiktok", "sendo", "amazon", "aliexpress", "temu", "taobao"),
        Category.TRANSPORT to listOf(
            "grab", "gojek", "be group", "xanh sm", "xanhsm", "taxi", "mai linh", "vinasun", "petrolimex", "xang dau",
            "pvoil", "gas station", "vetc", "epass", "parking", "gui xe",
        ),
        Category.TRAVEL to listOf(
            "vietnam airlines", "vietnamairlines", "vietjet", "bamboo airways", "vietravel", "agoda", "booking.com",
            "traveloka", "airbnb", "expedia", "klook", "trip.com",
        ),
        // Gói đăng ký, dịch vụ trả online định kỳ. Ngân hàng thường tính là chi tiêu online.
        Category.DIGITAL to listOf(
            "netflix", "spotify", "youtube", "google", "apple.com", "applecom", "itunes", "icloud", "microsoft", "msft",
            "xbox", "openai", "chatgpt", "anthropic", "claude.ai", "adobe", "canva", "dropbox", "notion.so", "zoom.us",
            "github", "linkedin", "grammarly", "duolingo", "disney", "fpt play", "fptplay", "vieon", "galaxy play",
            "tv360", "steampowered", "steam games", "playstation network", "nintendo eshop",
        ),
        Category.ENTERTAINMENT to listOf(
            "playstation", "nintendo", "cgv", "lotte cinema", "galaxy cinema", "bhd", "beta cinema", "cinema",
            "rap phim", "ticketbox", "karaoke", "bowling", "timezone",
        ),
        Category.BILLS to listOf(
            "evn", "dien luc", "tien dien", "cap nuoc", "tien nuoc", "viettel", "vnpt", "fpt telecom", "mobifone",
            "vinaphone", "vietnamobile", "internet", "cuoc dien thoai",
        ),
        Category.HEALTH to listOf(
            "pharmacity", "long chau", "longchau", "an khang", "ankhang", "nha thuoc", "pharmacy", "benh vien", "benhvien",
            "bvien", "hospital", "phong kham",
            "clinic", "vinmec", "nha khoa", "dental",
        ),
        Category.EDUCATION to listOf("hoc phi", "truong ", "school", "university", "coursera", "udemy", "ielts", "edu"),
        Category.INSURANCE to listOf("manulife", "prudential", "aia ", "bao viet", "baoviet", "fwd", "dai-ichi", "chubb", "bao hiem", "insurance"),
        Category.WALLET to listOf("momo", "zalopay", "vnpay", "shopeepay", "viettel money", "vimo", "nap tien", "top up", "topup"),
        Category.SHOPPING to listOf(
            "uniqlo", "zara", "h&m", "muji", "decathlon", "ikea", "thegioididong", "the gioi di dong", "dien may xanh",
            "fpt shop", "cellphones", "hoang ha", "nguyen kim", "apple store", "watsons", "guardian", "hasaki",
        ),
    )

    /** Từ chung, chỉ xét khi không khớp thương hiệu nào ở RULES. */
    private val GENERIC: List<Pair<Category, List<String>>> = listOf(
        // " mart" đứng riêng: tránh "SMART CITY", "SMARTPHONE"...
        Category.GROCERY to listOf("sieu thi", "supermarket", " mart"),
        Category.TRAVEL to listOf("hotel", "resort", "khach san", "airline", "airways"),
        Category.HEALTH to listOf("thuoc", "duoc", "kham benh", "y te", "clinic"),
        Category.DIGITAL to listOf("subscription", "premium", "dang ky goi", "goi cuoc", "app store", "play store"),
        Category.FOOD to listOf(
            "sushi", "bbq", "lau ", "nha hang", "restaurant", "quan an", "do uong", "pho ", "pho-", "com tam", "bun ",
            "banh mi", "cafe", "caphe", "ca phe", "coffee", "tra sua", "milk tea", "bakery", "food",
        ),
    )

    /** Khoá nơi giao dịch để app nhớ danh mục ("Grab* ABC" và "GRAB" là một). */
    fun merchantKey(merchant: String): String = Insights.merchantKey(merchant)

    fun guess(merchant: String): Category {
        if (merchant.isBlank()) return Category.OTHER
        val m = " " + NotificationParser.fold(merchant) + " "
        return (RULES.firstOrNull { (_, words) -> words.any { m.contains(it) } }
            ?: GENERIC.firstOrNull { (_, words) -> words.any { m.contains(it) } })?.first ?: Category.OTHER
    }

    /** Danh mục thực tế của giao dịch. Thanh toán thẻ không có danh mục. */
    fun of(tx: TransactionEntity, learned: Map<String, String>): Category? {
        if (tx.type == TxType.PAYMENT) return null
        Category.of(tx.category)?.let { return it }
        if (tx.merchant.isNotBlank()) Category.of(learned[merchantKey(tx.merchant)])?.let { return it }
        return guess(tx.merchant)
    }
}
