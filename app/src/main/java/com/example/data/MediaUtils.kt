package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SelectedDocumentInfo(
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val base64Content: String?
)

object MediaUtils {
    private const val MAX_IMAGE_DIM = 720
    private const val MAX_BASE64_LENGTH = 220_000

    private val decodedBitmapCache = LruCache<String, ImageBitmap>(48)

    private fun cacheKey(base64: String): String =
        "${base64.length}:${base64.hashCode()}:${base64.take(24)}"

    fun getCachedImageBitmap(base64: String?): ImageBitmap? {
        if (base64.isNullOrBlank()) return null
        return decodedBitmapCache.get(cacheKey(base64))
    }

    suspend fun uriToCompressedBase64Async(context: Context, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            uriToCompressedBase64(context, uri)
        }

    fun uriToCompressedBase64(context: Context, uri: Uri): String? {
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            val original = input.use { BitmapFactory.decodeStream(it) } ?: return null
            val scale = minOf(
                MAX_IMAGE_DIM.toFloat() / original.width.coerceAtLeast(1),
                MAX_IMAGE_DIM.toFloat() / original.height.coerceAtLeast(1),
                1f
            )
            val targetW = (original.width * scale).toInt().coerceAtLeast(1)
            val targetH = (original.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(original, targetW, targetH, true) else original

            var quality = 78
            var encoded = ""
            while (quality >= 25) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                if (encoded.length <= MAX_BASE64_LENGTH) break
                quality -= 15
            }
            if (encoded.length <= MAX_BASE64_LENGTH) encoded else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun decodeBase64ToImageBitmapAsync(base64: String?): ImageBitmap? {
        if (base64.isNullOrBlank()) return null
        getCachedImageBitmap(base64)?.let { return it }
        return withContext(Dispatchers.Default) {
            decodeBase64ToImageBitmap(base64)
        }
    }

    fun decodeBase64ToImageBitmap(base64: String?): ImageBitmap? {
        if (base64.isNullOrBlank()) return null
        val key = cacheKey(base64)
        decodedBitmapCache.get(key)?.let { return it }
        return try {
            val clean = base64.substringAfter("base64,", base64)
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()?.also { bmp ->
                decodedBitmapCache.put(key, bmp)
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun readDocumentMetadataAsync(context: Context, uri: Uri): SelectedDocumentInfo =
        withContext(Dispatchers.IO) {
            readDocumentMetadata(context, uri)
        }

    fun readDocumentMetadata(context: Context, uri: Uri): SelectedDocumentInfo {
        var name = "campus_document"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        val inlineBase64 = if (size in 1..200_000) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bytes = stream.readBytes()
                    if (bytes.size <= 200_000) Base64.encodeToString(bytes, Base64.NO_WRAP) else null
                }
            } catch (_: Exception) {
                null
            }
        } else null
        return SelectedDocumentInfo(name = name, mimeType = mime, sizeBytes = size, base64Content = inlineBase64)
    }

    suspend fun readVideoToBase64Async(context: Context, uri: Uri, maxBytes: Int = 320_000): String? =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bytes = stream.readBytes()
                    if (bytes.isNotEmpty() && bytes.size <= maxBytes) {
                        Base64.encodeToString(bytes, Base64.NO_WRAP)
                    } else null
                }
            } catch (_: Exception) {
                null
            }
        }

    suspend fun materializeBase64VideoFileAsync(context: Context, statusId: String, base64: String): File? =
        withContext(Dispatchers.IO) {
            try {
                val dir = File(context.cacheDir, "status_videos").apply { mkdirs() }
                val safeName = statusId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "status_video" }
                val outFile = File(dir, "$safeName.mp4")
                if (!outFile.exists() || outFile.length() == 0L) {
                    val clean = base64.substringAfter("base64,", base64)
                    val bytes = Base64.decode(clean, Base64.DEFAULT)
                    FileOutputStream(outFile).use { it.write(bytes) }
                }
                outFile
            } catch (_: Exception) {
                null
            }
        }
}
