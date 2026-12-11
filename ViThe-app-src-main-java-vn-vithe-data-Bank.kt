package vn.vithe.data

/**
 * Ngân hàng được hỗ trợ đọc thông báo.
 * `packages` là tên gói app ngân hàng (chưa xác minh hết, xem tab Cài đặt > Nhật ký
 * để biết tên gói thật). Nếu không khớp gói thì nhận diện theo tên app.
 */
enum class Bank(
    val label: String,
    val color: Long,
    val packages: List<String>,
    val labelKeywords: List<String>,
) {
    MB("MB Bank", 0xFF1A3D8F, listOf("com.mbmobile"), listOf("mb bank", "mbbank")),
    TECHCOMBANK(
        "Techcombank", 0xFFD71920,
        listOf("vn.com.techcombank.bb.app", "com.fastacash.tcb"),
        listOf("techcombank"),
    ),
    UOB("UOB", 0xFF0B2D71, listOf("com.uob.mighty.vn"), listOf("uob", "tmrw")),
    VPBANK("VPBank", 0xFF00954C, listOf("com.vnpay.vpbankonline", "com.vpbank.neo"), listOf("vpbank")),
    HSBC("HSBC", 0xFFDB0011, listOf("com.hsbc.hsbcvietnam"), listOf("hsbc")),
    OTHER("Khác", 0xFF455A64, emptyList(), emptyList());

    companion object {
        fun detect(packageName: String, appLabel: String): Bank? {
            val label = appLabel.lowercase()
            return entries.firstOrNull { bank ->
                bank != OTHER && (packageName in bank.packages ||
                    bank.labelKeywords.any { label.contains(it) } ||
                    (bank == MB && label.trim() == "mb"))
            }
        }
    }
}
