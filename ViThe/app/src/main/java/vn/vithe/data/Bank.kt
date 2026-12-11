package vn.vithe.data

/**
 * Ngân hàng phát hành thẻ tín dụng tại Việt Nam. Thứ tự khai báo là thứ tự hiện trong danh sách chọn.
 *
 * Chỉ những ngân hàng có `packages` / `labelKeywords` / `emailMarkers` mới được tự đọc thông báo
 * (tên gói đã đối chiếu với máy thật 29/10/2026). Ngân hàng khác vẫn thêm thẻ và ghi giao dịch tay được.
 * Tên enum được lưu trong database, không đổi tên các mục đã có.
 */
enum class Bank(
    val label: String,
    /** Chữ viết tắt hiện trên huy hiệu ngân hàng. */
    val short: String,
    val color: Long,
    val packages: List<String> = emptyList(),
    val labelKeywords: List<String> = emptyList(),
    /** Dấu hiệu nhận ra email biến động của ngân hàng (người gửi, tiêu đề), viết thường. */
    val emailMarkers: List<String> = emptyList(),
) {
    // Đọc thông báo tự động
    MB("MB Bank", "MB", 0xFF1A3D8F, listOf("com.mbmobile"), listOf("mb bank", "mbbank")),
    TECHCOMBANK(
        "Techcombank", "TCB", 0xFFD71920,
        listOf("vn.com.techcombank.bb.app", "com.fastacash.tcb"),
        listOf("techcombank"),
    ),
    // UOB không có thông báo trong app, chỉ gửi email từ unialerts@uobgroup.com
    UOB(
        "UOB", "UOB", 0xFF0B2D71, listOf("com.uob.mightyvn"), listOf("uob", "tmrw"),
        listOf("uobgroup.com", "card transaction alert", "payment received alert"),
    ),
    VPBANK("VPBank", "VPB", 0xFF00954C, listOf("com.vnpay.vpbankonline", "com.vpbank.neo"), listOf("vpbank")),
    HSBC("HSBC", "HSBC", 0xFFDB0011, listOf("vn.hsbc.hsbcvietnam"), listOf("hsbc")),

    // Ghi giao dịch tay
    VIETCOMBANK("Vietcombank", "VCB", 0xFF006B3F),
    VIETINBANK("VietinBank", "CTG", 0xFF005993),
    BIDV("BIDV", "BIDV", 0xFF006B68),
    AGRIBANK("Agribank", "AGR", 0xFFAE1C3F),
    ACB("ACB", "ACB", 0xFF1E4BA0),
    SACOMBANK("Sacombank", "STB", 0xFF0A4DA2),
    TPBANK("TPBank", "TPB", 0xFF5E2E86),
    VIB("VIB", "VIB", 0xFF0B4DA2),
    HDBANK("HDBank", "HDB", 0xFFE3151E),
    SHB("SHB", "SHB", 0xFFF7941D),
    SEABANK("SeABank", "SSB", 0xFFD71E28),
    MSB("MSB", "MSB", 0xFFE4002B),
    OCB("OCB", "OCB", 0xFF00873E),
    EXIMBANK("Eximbank", "EIB", 0xFF0060AF),
    LPBANK("LPBank", "LPB", 0xFFF26F21),
    NAMABANK("Nam A Bank", "NAB", 0xFF0E4C92),
    BACABANK("Bac A Bank", "BAB", 0xFF0B6E4F),
    ABBANK("ABBANK", "ABB", 0xFF00824A),
    KIENLONGBANK("Kienlongbank", "KLB", 0xFF0A3D91),
    PVCOMBANK("PVcomBank", "PVC", 0xFF0F4C81),
    VIETABANK("VietABank", "VAB", 0xFF004C97),
    BVBANK("BVBank", "BVB", 0xFF003D79),
    NCB("NCB", "NCB", 0xFF0E3A8A),
    SAIGONBANK("Saigonbank", "SGB", 0xFF1F5AA6),
    BAOVIETBANK("BAOVIET Bank", "BVB", 0xFF00529B),
    PGBANK("PGBank", "PGB", 0xFF1A5DAB),
    STANDARD_CHARTERED("Standard Chartered", "SC", 0xFF0473EA),
    SHINHAN("Shinhan Bank", "SHN", 0xFF0046FF),
    WOORI("Woori Bank", "WRB", 0xFF0067AC),
    PUBLIC_BANK("Public Bank", "PBV", 0xFFD5121E),
    CAKE("Cake by VPBank", "CAKE", 0xFFF06292),
    TIMO("Timo", "TIMO", 0xFF4A2C82),
    HOME_CREDIT("Home Credit", "HC", 0xFFE21F26),
    FE_CREDIT("FE CREDIT", "FE", 0xFF00A651),
    OTHER("Khác", "•", 0xFF455A64);

    /** App tự đọc được thông báo của ngân hàng này. */
    val autoRead: Boolean get() = packages.isNotEmpty() || emailMarkers.isNotEmpty()

    companion object {
        /** App email: chỉ giữ thông báo khớp emailMarkers của một ngân hàng, mọi email khác bỏ qua ngay. */
        val EMAIL_APPS = setOf(
            "com.microsoft.office.outlook",
            "com.google.android.gm",
            "com.samsung.android.email.provider",
        )

        fun detectEmail(text: String): Bank? {
            val t = text.lowercase()
            return entries.firstOrNull { bank -> bank.emailMarkers.any { t.contains(it) } }
        }

        fun detect(packageName: String, appLabel: String): Bank? {
            val label = appLabel.lowercase()
            return entries.firstOrNull { bank ->
                bank.autoRead && (packageName in bank.packages ||
                    bank.labelKeywords.any { label.contains(it) } ||
                    (bank == MB && label.trim() == "mb"))
            }
        }
    }
}
