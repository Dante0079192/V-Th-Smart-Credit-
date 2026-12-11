package vn.vithe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.vithe.backup.BackupCodec
import vn.vithe.backup.BackupData
import vn.vithe.backup.InvalidBackupException
import vn.vithe.backup.WrongPasswordException
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.data.CustomRuleEntity
import vn.vithe.data.RuleSource
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxSource
import vn.vithe.data.TxType

class BackupCodecTest {
    private val data = BackupData(
        createdAt = 1_793_000_000_000,
        cards = listOf(
            CardEntity(
                id = 4, bank = Bank.UOB, name = "Mastercard PRVIMILES", last4 = "8843", creditLimit = 119_000_000,
                statementDay = 21, dueDays = 15, style = "BLACK", network = "MASTERCARD", expiryMonth = 8, expiryYear = 2029,
                annualFee = 1_499_000, feeMonth = 12,
            ),
        ),
        transactions = listOf(
            TransactionEntity(id = 9, cardId = 4, amount = 287_000, type = TxType.EXPENSE, merchant = "Phở 100", source = TxSource.NOTIFICATION, rawText = "Thẻ… 287,000 VND"),
        ),
        rules = listOf(
            CustomRuleEntity(id = 1, bank = Bank.VPBANK, name = "VPB", sourceType = RuleSource.EMAIL, sourceValue = "vpbank.com.vn", sample = "x 1,000 VND", amountStart = 2, amountEnd = 7),
        ),
        cardImages = mapOf(4L to "aGVsbG8="),
        settings = mapOf("notify_recorded" to "false"),
    )

    @Test fun roundTripEncrypted() {
        val bytes = BackupCodec.encode(data, "matkhau123")
        assertTrue(BackupCodec.isEncrypted(bytes))
        // Không đọc được nội dung khi chưa giải mã
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("PRVIMILES"))
        assertEquals(data, BackupCodec.decode(bytes, "matkhau123"))
    }

    @Test fun roundTripPlain() {
        val bytes = BackupCodec.encode(data, null)
        assertFalse(BackupCodec.isEncrypted(bytes))
        assertEquals(data, BackupCodec.decode(bytes, null))
    }

    @Test fun wrongOrMissingPassword() {
        val bytes = BackupCodec.encode(data, "matkhau123")
        assertThrows(WrongPasswordException::class.java) { BackupCodec.decode(bytes, "sai") }
        assertThrows(WrongPasswordException::class.java) { BackupCodec.decode(bytes, null) }
    }

    @Test fun rejectsForeignOrCorruptFiles() {
        assertThrows(InvalidBackupException::class.java) { BackupCodec.decode("hello world".toByteArray(), null) }
        val bytes = BackupCodec.encode(data, null)
        assertThrows(InvalidBackupException::class.java) { BackupCodec.decode(bytes.copyOf(bytes.size / 2), null) }
        // Sửa một byte trong file mã hoá -> không giải mã được (GCM phát hiện)
        val enc = BackupCodec.encode(data, "matkhau123").also { it[it.size - 5] = (it[it.size - 5] + 1).toByte() }
        assertThrows(WrongPasswordException::class.java) { BackupCodec.decode(enc, "matkhau123") }
    }

    @Test fun newerFieldsAreIgnoredWhenReading() {
        val json = """{"version":2,"createdAt":1,"cards":[],"transactions":[],"futureField":"x"}"""
        val bytes = "VITHE0".toByteArray() + java.io.ByteArrayOutputStream().also { out ->
            java.util.zip.GZIPOutputStream(out).use { it.write(json.toByteArray()) }
        }.toByteArray()
        assertEquals(2, BackupCodec.decode(bytes, null).version)
    }

    @Test fun streamingFormatCarriesReceiptImages() {
        val dir = java.nio.file.Files.createTempDirectory("vithe").toFile()
        val img = java.io.File(dir, "r.jpg").apply { writeBytes(ByteArray(700_000) { (it % 251).toByte() }) }
        for (password in listOf("matkhau123", null)) {
            val out = java.io.ByteArrayOutputStream()
            BackupCodec.write(out, data, listOf(42L to img), password)
            val got = HashMap<Long, ByteArray>()
            val back = BackupCodec.read(java.io.ByteArrayInputStream(out.toByteArray()), password) { id, b -> got[id] = b }
            assertEquals(data, back)
            assertTrue(img.readBytes().contentEquals(got[42L]))
        }
        val enc = java.io.ByteArrayOutputStream().also { BackupCodec.write(it, data, listOf(42L to img), "matkhau123") }.toByteArray()
        assertThrows(WrongPasswordException::class.java) { BackupCodec.read(java.io.ByteArrayInputStream(enc), "sai", null) }
        // File bị cắt (mất khối cuối) thì báo hỏng, không im lặng nhận thiếu dữ liệu
        assertThrows(InvalidBackupException::class.java) { BackupCodec.read(java.io.ByteArrayInputStream(enc.copyOf(enc.size - 100)), "matkhau123", null) }
        // Bản cũ vẫn đọc được
        assertEquals(data, BackupCodec.read(java.io.ByteArrayInputStream(BackupCodec.encode(data, "matkhau123")), "matkhau123", null))
    }
}
