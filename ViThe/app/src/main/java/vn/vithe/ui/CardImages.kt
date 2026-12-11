package vn.vithe.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Ảnh thẻ thật: lưu trong bộ nhớ riêng của app (filesDir/cards), không vào thư viện ảnh,
 * không sao lưu (allowBackup=false). Thu nhỏ còn tối đa 1200px để nhẹ.
 */
object CardImages {
    private const val MAX_SIDE = 1200

    private fun dir(context: Context) = File(context.filesDir, "cards").apply { mkdirs() }

    /** Chép ảnh người dùng chọn / chụp vào bộ nhớ app. Trả về đường dẫn, null nếu không đọc được. */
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
            val bitmap = if (rotation != 0) {
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
            } else decoded
            val file = File(dir(context), "card_${UUID.randomUUID()}.jpg")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            file.absolutePath
        }.getOrNull()
    }

    /** Uri tạm cho máy ảnh ghi vào (qua FileProvider). */
    fun newCameraUri(context: Context): Uri {
        val file = File(File(context.cacheDir, "camera").apply { mkdirs() }, "shot.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    fun delete(path: String?) {
        if (path != null) runCatching { File(path).delete() }
    }
}

@Composable
fun rememberCardBitmap(path: String?): State<ImageBitmap?> = produceState<ImageBitmap?>(null, path) {
    value = if (path == null) null else withContext(Dispatchers.IO) {
        runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
    }
}
