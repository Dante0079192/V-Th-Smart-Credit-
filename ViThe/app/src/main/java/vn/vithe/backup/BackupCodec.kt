package vn.vithe.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import vn.vithe.data.CardEntity
import vn.vithe.data.CustomRuleEntity
import vn.vithe.data.LoungeVisitEntity
import vn.vithe.data.MerchantCategoryEntity
import vn.vithe.data.TransactionEntity
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Nội dung một bản sao lưu. Không gồm nhật ký thông báo (chỉ dùng để gỡ lỗi bộ đọc). */
@Serializable
data class BackupData(
    val version: Int = 1,
    val createdAt: Long,
    val cards: List<CardEntity>,
    val transactions: List<TransactionEntity>,
    val rules: List<CustomRuleEntity> = emptyList(),
    val merchantCategories: List<MerchantCategoryEntity> = emptyList(),
    val loungeVisits: List<LoungeVisitEntity> = emptyList(),
    val debtEntries: List<vn.vithe.data.DebtEntryEntity> = emptyList(),
    val debtAllocations: List<vn.vithe.data.DebtAllocationEntity> = emptyList(),
    /** Ảnh thẻ theo id thẻ, mã hoá base64. */
    val cardImages: Map<Long, String> = emptyMap(),
    val settings: Map<String, String> = emptyMap(),
)

class WrongPasswordException : Exception("Sai mật khẩu")
class InvalidBackupException(message: String) : Exception(message)

/**
 * Định dạng file .vithe:
 *  - "VITHE0" + gzip(JSON): không mã hoá (bản cũ, chỉ đọc)
 *  - "VITHE1" + salt(16) + iv(12) + AES-256-GCM(gzip(JSON)) (bản cũ, chỉ đọc)
 *  - "VITHE2" + gzip(nội dung): không mã hoá
 *  - "VITHE3" + salt(16) + tiền tố iv(8) + các khối [độ dài][AES-256-GCM(phần nội dung)], khối cuối đánh dấu bằng AAD
 * Nội dung bản 2/3: [độ dài JSON][JSON] rồi từng ảnh hoá đơn [id giao dịch][độ dài][byte ảnh], kết thúc bằng id -1.
 * Ghi và đọc dần từng phần nên ảnh nhiều cũng không phải giữ cả file trong bộ nhớ.
 */
object BackupCodec {
    private const val PLAIN = "VITHE0"
    private const val ENCRYPTED = "VITHE1"
    private const val PLAIN2 = "VITHE2"
    private const val ENCRYPTED2 = "VITHE3"
    private const val CHUNK = 256 * 1024
    private const val ITERATIONS = 120_000
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(data: BackupData, password: String?): ByteArray {
        val payload = gzip(json.encodeToString(BackupData.serializer(), data).toByteArray())
        if (password.isNullOrEmpty()) return PLAIN.toByteArray() + payload
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        return ENCRYPTED.toByteArray() + salt + iv + cipher.doFinal(payload)
    }

    fun isEncrypted(bytes: ByteArray): Boolean = header(bytes) == ENCRYPTED || header(bytes) == ENCRYPTED2

    /** Ghi bản sao lưu kèm ảnh hoá đơn (id giao dịch → file ảnh). */
    fun write(out: java.io.OutputStream, data: BackupData, images: List<Pair<Long, java.io.File>>, password: String?) {
        val body: java.io.OutputStream = if (password.isNullOrEmpty()) {
            out.write(PLAIN2.toByteArray())
            NonClosing(out)
        } else {
            val random = SecureRandom()
            val salt = ByteArray(16).also(random::nextBytes)
            val prefix = ByteArray(8).also(random::nextBytes)
            out.write(ENCRYPTED2.toByteArray()); out.write(salt); out.write(prefix)
            ChunkEncryptStream(out, key(password, salt), prefix)
        }
        java.io.DataOutputStream(java.io.BufferedOutputStream(GZIPOutputStream(body), CHUNK)).use { d ->
            val jsonBytes = json.encodeToString(BackupData.serializer(), data).toByteArray()
            d.writeInt(jsonBytes.size); d.write(jsonBytes)
            images.forEach { (id, file) ->
                if (!file.exists()) return@forEach
                d.writeLong(id); d.writeInt(file.length().toInt())
                file.inputStream().use { it.copyTo(d) }
            }
            d.writeLong(-1)
        }
        out.flush()
    }

    /**
     * Đọc bản sao lưu (mọi phiên bản). [onImage] nhận từng ảnh hoá đơn; null = bỏ qua ảnh (chỉ xem trước).
     */
    fun read(input: java.io.InputStream, password: String?, onImage: ((Long, ByteArray) -> Unit)?): BackupData {
        val head = ByteArray(6)
        if (input.readNBytesCompat(head) < 6) throw InvalidBackupException("Không phải file sao lưu của Ví Thẻ")
        val body: java.io.InputStream = when (String(head)) {
            PLAIN, ENCRYPTED -> return decode(head + input.readBytes(), password)
            PLAIN2 -> input
            ENCRYPTED2 -> {
                if (password.isNullOrEmpty()) throw WrongPasswordException()
                val salt = ByteArray(16); val prefix = ByteArray(8)
                if (input.readNBytesCompat(salt) < 16 || input.readNBytesCompat(prefix) < 8) throw InvalidBackupException("File sao lưu bị hỏng")
                ChunkDecryptStream(input, key(password, salt), prefix)
            }
            else -> throw InvalidBackupException("Không phải file sao lưu của Ví Thẻ")
        }
        try {
            java.io.DataInputStream(java.io.BufferedInputStream(GZIPInputStream(body), CHUNK)).use { d ->
                val jsonBytes = ByteArray(d.readInt()).also { d.readFully(it) }
                val data = json.decodeFromString(BackupData.serializer(), String(jsonBytes))
                while (true) {
                    val id = d.readLong()
                    if (id == -1L) break
                    val bytes = ByteArray(d.readInt()).also { d.readFully(it) }
                    onImage?.invoke(id, bytes)
                }
                return data
            }
        } catch (e: WrongPasswordException) {
            throw e
        } catch (e: InvalidBackupException) {
            throw e
        } catch (e: Exception) {
            throw InvalidBackupException("File sao lưu bị hỏng hoặc từ phiên bản không hỗ trợ")
        }
    }

    private fun java.io.InputStream.readNBytesCompat(buf: ByteArray): Int {
        var n = 0
        while (n < buf.size) { val r = read(buf, n, buf.size - n); if (r < 0) break; n += r }
        return n
    }

    private fun iv(prefix: ByteArray, counter: Int) = prefix + java.nio.ByteBuffer.allocate(4).putInt(counter).array()

    /** Mã hoá theo khối 256 KB, mỗi khối một IV riêng (tiền tố + số thứ tự); khối cuối có AAD = 1 để phát hiện file bị cắt. */
    private class ChunkEncryptStream(private val out: java.io.OutputStream, private val key: SecretKeySpec, private val prefix: ByteArray) : java.io.OutputStream() {
        private val buf = ByteArrayOutputStream(CHUNK)
        private var counter = 0
        private var closed = false
        override fun write(b: Int) { buf.write(b); if (buf.size() >= CHUNK) emit(false) }
        override fun write(b: ByteArray, off: Int, len: Int) {
            var o = off; var l = len
            while (l > 0) {
                val n = minOf(l, CHUNK - buf.size())
                buf.write(b, o, n); o += n; l -= n
                if (buf.size() >= CHUNK) emit(false)
            }
        }
        private fun emit(last: Boolean) {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv(prefix, counter++)))
            c.updateAAD(byteArrayOf(if (last) 1 else 0))
            val enc = c.doFinal(buf.toByteArray())
            buf.reset()
            java.io.DataOutputStream(NonClosing(out)).apply { writeInt(enc.size); write(enc); flush() }
        }
        override fun close() { if (!closed) { closed = true; emit(true) } }
    }

    private class ChunkDecryptStream(private val input: java.io.InputStream, private val key: SecretKeySpec, private val prefix: ByteArray) : java.io.InputStream() {
        private var current = ByteArray(0)
        private var pos = 0
        private var counter = 0
        private var done = false
        private fun next(): Boolean {
            if (done) return false
            val d = java.io.DataInputStream(input)
            val len = try { d.readInt() } catch (e: java.io.EOFException) { throw InvalidBackupException("File sao lưu bị cắt dở") }
            if (len < 16 || len > CHUNK + 64) throw InvalidBackupException("File sao lưu bị hỏng")
            val enc = ByteArray(len).also { d.readFully(it) }
            // Thử khối thường rồi khối cuối: AAD khác nhau nên chỉ một cách giải mã được
            for (last in listOf(false, true)) {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv(prefix, counter)))
                c.updateAAD(byteArrayOf(if (last) 1 else 0))
                val plain = try { c.doFinal(enc) } catch (e: AEADBadTagException) { null } ?: continue
                counter++; current = plain; pos = 0; done = last
                return true
            }
            throw if (counter == 0) WrongPasswordException() else InvalidBackupException("File sao lưu bị hỏng")
        }
        override fun read(): Int {
            while (pos >= current.size) if (!next()) return -1
            return current[pos++].toInt() and 0xFF
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos >= current.size) if (!next()) return -1
            val n = minOf(len, current.size - pos)
            System.arraycopy(current, pos, b, off, n); pos += n
            return n
        }
    }

    /** Đóng luồng gzip không được đóng luồng file của người gọi. */
    private class NonClosing(private val out: java.io.OutputStream) : java.io.FilterOutputStream(out) {
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        override fun close() = out.flush()
    }

    fun decode(bytes: ByteArray, password: String?): BackupData {
        val payload = when (header(bytes)) {
            PLAIN -> bytes.copyOfRange(6, bytes.size)
            ENCRYPTED -> {
                if (password.isNullOrEmpty()) throw WrongPasswordException()
                if (bytes.size < 6 + 16 + 12 + 16) throw InvalidBackupException("File sao lưu bị hỏng")
                val salt = bytes.copyOfRange(6, 22)
                val iv = bytes.copyOfRange(22, 34)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
                try {
                    cipher.doFinal(bytes, 34, bytes.size - 34)
                } catch (e: AEADBadTagException) {
                    throw WrongPasswordException()
                }
            }
            else -> throw InvalidBackupException("Không phải file sao lưu của Ví Thẻ")
        }
        return try {
            json.decodeFromString(BackupData.serializer(), String(gunzip(payload)))
        } catch (e: Exception) {
            throw InvalidBackupException("File sao lưu bị hỏng hoặc từ phiên bản không hỗ trợ")
        }
    }

    private fun header(bytes: ByteArray) = if (bytes.size >= 6) String(bytes, 0, 6) else ""

    private fun key(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }

    private fun gzip(data: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(data) } }.toByteArray()

    private fun gunzip(data: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes() }
}
