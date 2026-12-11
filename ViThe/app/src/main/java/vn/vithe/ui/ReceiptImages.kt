package vn.vithe.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Ảnh hoá đơn: lưu trong bộ nhớ riêng của app (filesDir/receipts), nén còn tối đa 1600px, JPEG 80%
 * (thường 150–300 KB mỗi ảnh). Database chỉ giữ đường dẫn. Có trong file sao lưu.
 */
object ReceiptImages {
    private const val MAX_SIDE = 1600
    private const val QUALITY = 80

    fun dir(context: Context) = File(context.filesDir, "receipts").apply { mkdirs() }

    /** Nén và chép ảnh vào bộ nhớ app. Trả về đường dẫn, null nếu không đọc được. */
    suspend fun import(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching null
            val rotation = resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
            var bitmap = if (rotation != 0) {
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
            } else decoded
            val longest = maxOf(bitmap.width, bitmap.height)
            if (longest > MAX_SIDE) {
                val scale = MAX_SIDE.toFloat() / longest
                bitmap = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
            }
            val file = File(dir(context), "receipt_${UUID.randomUUID()}.jpg")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            file.absolutePath
        }.getOrNull()
    }

    /** Ghi ảnh lấy từ bản sao lưu. */
    fun save(context: Context, bytes: ByteArray): String {
        val file = File(dir(context), "receipt_${UUID.randomUUID()}.jpg")
        file.writeBytes(bytes)
        return file.absolutePath
    }

    fun delete(path: String?) {
        if (path != null) runCatching { File(path).delete() }
    }

    /** Tổng dung lượng và số ảnh đang lưu. */
    fun usage(context: Context): Pair<Long, Int> {
        val files = dir(context).listFiles().orEmpty()
        return files.sumOf { it.length() } to files.size
    }
}
