package vn.vithe.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

/** PDF có mật khẩu mà chưa nhập hoặc nhập sai. */
class PdfPasswordException : Exception("PDF có mật khẩu")

/**
 * Nhận dạng chữ trên máy bằng ML Kit (không gửi dữ liệu đi đâu). Ghép các mảnh chữ cùng một hàng ngang
 * thành một dòng, vì ML Kit đọc bảng sao kê theo từng cột.
 */
object Ocr {
    private const val MAX_SIDE = 2400
    private const val PDF_SCALE = 2.5f
    private const val MAX_PAGES = 20

    suspend fun rowsFromImage(context: Context, uri: Uri): List<String> = recognize(loadImage(context, uri))

    /** Đọc từng trang PDF. Android 15 trở lên mở được PDF có mật khẩu. */
    suspend fun rowsFromPdf(context: Context, uri: Uri, password: String?): List<String> {
        val pages = withContext(Dispatchers.IO) { renderPdf(context, uri, password) }
        return pages.flatMap { page -> recognize(page).also { page.recycle() } }
    }

    private fun renderPdf(context: Context, uri: Uri, password: String?): List<Bitmap> {
        val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Không mở được file")
        val renderer = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && !password.isNullOrEmpty()) {
                PdfRenderer(fd, android.graphics.pdf.LoadParams.Builder().setPassword(password).build())
            } else PdfRenderer(fd)
        } catch (e: SecurityException) {
            fd.close(); throw PdfPasswordException()
        } catch (e: Exception) {
            fd.close()
            // Một số máy báo lỗi chung khi PDF có mật khẩu
            if (password.isNullOrEmpty() && e.message?.contains("password", ignoreCase = true) == true) throw PdfPasswordException()
            throw e
        }
        return renderer.use { r ->
            (0 until minOf(r.pageCount, MAX_PAGES)).map { i ->
                r.openPage(i).use { page ->
                    val bmp = Bitmap.createBitmap((page.width * PDF_SCALE).toInt(), (page.height * PDF_SCALE).toInt(), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }.also { fd.close() }
    }

    /** Ảnh từ thư viện / máy ảnh: thu nhỏ cho vừa và xoay theo EXIF. */
    private suspend fun loadImage(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Không đọc được ảnh")
        val rotation = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        if (rotation == 0) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
    }

    private suspend fun recognize(bitmap: Bitmap): List<String> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val result = try {
            suspendCancellableCoroutine { cont ->
                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
        } finally {
            recognizer.close()
        }
        // Ghép các dòng có tâm gần cùng độ cao thành một hàng, xếp trái sang phải
        val lines = result.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { it to l.text } }
        if (lines.isEmpty()) return emptyList()
        val height = lines.map { it.first.height() }.sorted()[lines.size / 2].coerceAtLeast(1)
        val rows = mutableListOf<MutableList<Pair<android.graphics.Rect, String>>>()
        for (line in lines.sortedBy { it.first.centerY() }) {
            val row = rows.lastOrNull()
            if (row != null && abs(row.first().first.centerY() - line.first.centerY()) <= height / 2) row += line else rows += mutableListOf(line)
        }
        return rows.map { r -> r.sortedBy { it.first.left }.joinToString(" | ") { it.second } }
    }
}
