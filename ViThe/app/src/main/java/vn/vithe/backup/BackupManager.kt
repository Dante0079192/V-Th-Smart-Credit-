package vn.vithe.backup

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vn.vithe.data.AppDao
import vn.vithe.data.Prefs
import java.io.File
import java.util.Base64
import java.util.UUID

/** Sao lưu ra file người dùng chọn (Drive, Tải xuống...) và khôi phục lại. */
class BackupManager(private val context: Context, private val dao: AppDao, private val prefs: Prefs) {

    data class Summary(val createdAt: Long, val cards: Int, val transactions: Int, val rules: Int)

    suspend fun export(uri: Uri, password: String?): Summary = withContext(Dispatchers.IO) {
        val cards = dao.getCards()
        val images = cards.mapNotNull { card ->
            val file = card.imagePath?.let(::File)?.takeIf { it.exists() } ?: return@mapNotNull null
            card.id to Base64.getEncoder().encodeToString(file.readBytes())
        }.toMap()
        val data = BackupData(
            createdAt = System.currentTimeMillis(),
            cards = cards.map { it.copy(imagePath = null) },
            transactions = dao.getTransactions(),
            rules = dao.getRules(),
            merchantCategories = dao.getMerchantCategories(),
            loungeVisits = dao.getLoungeVisits(),
            debtEntries = dao.getDebtEntries(),
            debtAllocations = dao.getDebtAllocations(),
            cardImages = images,
            settings = prefs.exportSettings(),
        )
        // Ảnh hoá đơn ghi dần vào file, không giữ cả bản sao lưu trong bộ nhớ
        val receipts = data.transactions.mapNotNull { tx -> tx.receiptPath?.let { File(it) }?.takeIf { it.exists() }?.let { tx.id to it } }
        context.contentResolver.openOutputStream(uri, "wt")?.use { BackupCodec.write(it, data, receipts, password) }
            ?: throw InvalidBackupException("Không ghi được file")
        prefs.setLastBackupAt(data.createdAt)
        summary(data)
    }

    /** Đọc nội dung để xem trước (bỏ qua ảnh hoá đơn). */
    suspend fun preview(uri: Uri, password: String?): BackupData = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { BackupCodec.read(it, password, null) }
            ?: throw InvalidBackupException("Không đọc được file")
    }

    fun summary(data: BackupData) = Summary(data.createdAt, data.cards.size, data.transactions.size, data.rules.size)

    /** Thay toàn bộ dữ liệu bằng nội dung bản sao lưu, gồm cả ảnh thẻ và ảnh hoá đơn. */
    suspend fun restore(uri: Uri, password: String?): BackupData = withContext(Dispatchers.IO) {
        val receiptDir = vn.vithe.ui.ReceiptImages.dir(context)
        val oldReceipts = receiptDir.listFiles()?.toList().orEmpty()
        val receiptPaths = HashMap<Long, String>()
        val data = context.contentResolver.openInputStream(uri)?.use { input ->
            BackupCodec.read(input, password) { id, bytes -> receiptPaths[id] = vn.vithe.ui.ReceiptImages.save(context, bytes) }
        } ?: throw InvalidBackupException("Không đọc được file")
        val dir = File(context.filesDir, "cards").apply { mkdirs() }
        val oldImages = dir.listFiles()?.toList().orEmpty()
        val cards = data.cards.map { card ->
            val image = data.cardImages[card.id] ?: return@map card.copy(imagePath = null)
            val file = File(dir, "card_${UUID.randomUUID()}.jpg")
            file.writeBytes(Base64.getDecoder().decode(image))
            card.copy(imagePath = file.absolutePath)
        }
        // Đường dẫn ảnh trong bản sao lưu là của máy cũ: thay bằng file vừa ghi
        val txs = data.transactions.map { it.copy(receiptPath = receiptPaths[it.id]) }
        dao.replaceAll(cards, txs, data.rules, data.merchantCategories, data.loungeVisits, data.debtEntries, data.debtAllocations)
        oldImages.forEach { it.delete() }
        oldReceipts.forEach { it.delete() }
        prefs.importSettings(data.settings)
        data
    }
}
