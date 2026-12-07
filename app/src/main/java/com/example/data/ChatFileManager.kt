package com.example.data

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.google.firebase.Firebase
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.storage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class StagedChatFile(
    val file: File,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val messageType: MessageType
)

data class UploadedChatFile(
    val storagePath: String,
    val downloadUrl: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val messageType: MessageType
)

object ChatFileManager {
    private fun sanitizeFileName(raw: String): String {
        val trimmed = raw.trim().ifBlank { "campus_file" }
        val clean = trimmed.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return clean.take(120)
    }

    fun createCameraPhotoCapture(context: Context): Pair<Uri, File> {
        val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val file = File(dir, "IMG_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return uri to file
    }

    suspend fun stageUriForUpload(
        context: Context,
        uri: Uri,
        forcedMessageType: MessageType? = null
    ): Result<StagedChatFile> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            var displayName = ""
            var reportedSize = 0L

            if (uri.scheme == "file") {
                val f = File(uri.path.orEmpty())
                displayName = f.name
                reportedSize = f.length()
            } else {
                resolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst()) {
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx).orEmpty()
                        if (sizeIdx >= 0) reportedSize = cursor.getLong(sizeIdx)
                    }
                }
            }

            if (displayName.isBlank()) {
                displayName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
                    ?: if (forcedMessageType == MessageType.IMAGE) "photo_${System.currentTimeMillis()}.jpg" else "document_${System.currentTimeMillis()}"
            }

            val rawMime = resolver.getType(uri)
            val extFromMime = rawMime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            if (ChatAttachmentSpecs.extensionOf(displayName).isBlank() && !extFromMime.isNullOrBlank()) {
                displayName = "$displayName.$extFromMime"
            } else if (ChatAttachmentSpecs.extensionOf(displayName).isBlank() && forcedMessageType == MessageType.IMAGE) {
                displayName = "$displayName.jpg"
            }

            val safeName = sanitizeFileName(displayName)
            val effectiveMime = rawMime?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?: ChatAttachmentSpecs.inferMimeType(safeName, forcedMessageType?.name)

            if (reportedSize > ChatAttachmentSpecs.MAX_FILE_SIZE_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException("File exceeds the 25 MB upload limit (${ChatAttachmentSpecs.formatSize(reportedSize)}).")
                )
            }

            if (forcedMessageType != MessageType.IMAGE && !ChatAttachmentSpecs.isSupportedFile(safeName, effectiveMime)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Unsupported format \"$safeName\". Supported: JPG, PNG, WEBP, PDF, DOC/DOCX, XLS/XLSX, PPT/PPTX, TXT, CSV, ZIP.")
                )
            }

            val resolvedType = if (
                forcedMessageType == MessageType.IMAGE ||
                ChatAttachmentSpecs.categorize(safeName, effectiveMime) == ChatFileCategory.IMAGE
            ) {
                if (ChatAttachmentSpecs.extensionOf(safeName) !in ChatAttachmentSpecs.IMAGE_EXTENSIONS &&
                    !effectiveMime.startsWith("image/")
                ) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Unsupported image format. Supported: JPG, JPEG, PNG, WEBP.")
                    )
                }
                MessageType.IMAGE
            } else {
                MessageType.DOCUMENT
            }

            val stageDir = File(context.cacheDir, "chat_uploads").apply { mkdirs() }
            val stagedFile = File(stageDir, "${UUID.randomUUID().toString().take(8)}_$safeName")

            val inputStream = if (uri.scheme == "file") {
                File(uri.path.orEmpty()).inputStream()
            } else {
                resolver.openInputStream(uri)
                    ?: return@withContext Result.failure(IllegalStateException("Unable to open the selected file."))
            }

            var copiedBytes = 0L
            inputStream.use { input ->
                FileOutputStream(stagedFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        copiedBytes += read
                        if (copiedBytes > ChatAttachmentSpecs.MAX_FILE_SIZE_BYTES) {
                            stagedFile.delete()
                            return@withContext Result.failure(
                                IllegalArgumentException("File exceeds the 25 MB upload limit.")
                            )
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }

            if (copiedBytes <= 0L) {
                stagedFile.delete()
                return@withContext Result.failure(IllegalArgumentException("Selected file is empty (0 bytes)."))
            }

            Result.success(
                StagedChatFile(
                    file = stagedFile,
                    fileName = safeName,
                    mimeType = effectiveMime,
                    sizeBytes = copiedBytes,
                    messageType = resolvedType
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Failed to prepare selected file.", e))
        }
    }

    suspend fun uploadToFirebaseStorage(
        stagedFile: File,
        storagePath: String,
        mimeType: String,
        senderUid: String,
        targetField: String,
        targetId: String,
        fileName: String,
        onProgress: (Float) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (!stagedFile.exists() || stagedFile.length() <= 0L) {
                return@withContext Result.failure(IllegalStateException("Local file is missing. Please select the file again."))
            }
            val storageRef = Firebase.storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType(mimeType)
                .setCustomMetadata("senderUid", senderUid)
                .setCustomMetadata(targetField, targetId)
                .setCustomMetadata("originalName", fileName.take(120))
                .build()

            val task = storageRef.putFile(Uri.fromFile(stagedFile), metadata)
            task.addOnProgressListener { snap ->
                val total = snap.totalByteCount
                if (total > 0L) {
                    val pct = (snap.bytesTransferred.toFloat() / total.toFloat()).coerceIn(0f, 0.99f)
                    onProgress(pct)
                }
            }
            task.await()
            val url = storageRef.downloadUrl.await().toString()
            onProgress(1f)
            Result.success(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(mapStorageError(e, isUpload = true))
        }
    }

    suspend fun uploadGroupAvatarToStorage(
        stagedFile: File,
        storagePath: String,
        uploaderUid: String,
        groupId: String,
        onProgress: (Float) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (!stagedFile.exists() || stagedFile.length() <= 0L) {
                return@withContext Result.failure(IllegalStateException("Cropped group photo is missing. Please select an image again."))
            }
            if (stagedFile.length() > 5L * 1024L * 1024L) {
                return@withContext Result.failure(IllegalArgumentException("Group profile picture exceeds the 5 MB upload limit."))
            }
            val storageRef = Firebase.storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType("image/jpeg")
                .setCustomMetadata("uploadedByUid", uploaderUid)
                .setCustomMetadata("groupId", groupId)
                .build()

            val task = storageRef.putFile(Uri.fromFile(stagedFile), metadata)
            task.addOnProgressListener { snap ->
                val total = snap.totalByteCount
                if (total > 0L) {
                    val pct = (snap.bytesTransferred.toFloat() / total.toFloat()).coerceIn(0f, 0.99f)
                    onProgress(pct)
                }
            }
            task.await()
            val url = storageRef.downloadUrl.await().toString()
            onProgress(1f)
            Result.success(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(mapStorageError(e, isUpload = true))
        }
    }

    suspend fun uploadProfilePictureToStorage(
        stagedFile: File,
        storagePath: String,
        uploaderUid: String,
        onProgress: (Float) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (!stagedFile.exists() || stagedFile.length() <= 0L) {
                return@withContext Result.failure(IllegalStateException("Cropped profile picture is missing. Please select an image again."))
            }
            if (stagedFile.length() > 5L * 1024L * 1024L) {
                return@withContext Result.failure(IllegalArgumentException("Profile picture exceeds the 5 MB upload limit."))
            }
            val storageRef = Firebase.storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType("image/jpeg")
                .setCustomMetadata("uploadedByUid", uploaderUid)
                .build()

            val task = storageRef.putFile(Uri.fromFile(stagedFile), metadata)
            task.addOnProgressListener { snap ->
                val total = snap.totalByteCount
                if (total > 0L) {
                    val pct = (snap.bytesTransferred.toFloat() / total.toFloat()).coerceIn(0f, 0.99f)
                    onProgress(pct)
                }
            }
            task.await()
            val url = storageRef.downloadUrl.await().toString()
            onProgress(1f)
            Result.success(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(mapStorageError(e, isUpload = true))
        }
    }

    fun getCachedAttachmentFile(context: Context, payload: ChatAttachmentPayload): File? {
        val dir = File(context.cacheDir, "chat_files")
        val target = cachedFileFor(dir, payload)
        return if (target.exists() && target.length() > 0L) target else null
    }

    private fun cachedFileFor(dir: File, payload: ChatAttachmentPayload): File {
        val safeId = payload.messageId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "msg" }
        val safeName = sanitizeFileName(payload.fileName)
        return File(dir, "${safeId}_$safeName")
    }

    suspend fun ensureLocalAttachmentFile(
        context: Context,
        payload: ChatAttachmentPayload,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "chat_files").apply { mkdirs() }
        val destFile = cachedFileFor(dir, payload)
        if (destFile.exists() && destFile.length() > 0L) {
            onProgress(1f)
            return@withContext Result.success(destFile)
        }

        val tmpFile = File(dir, "${destFile.name}.part")
        try {
            // 1. Legacy inline Base64 fallback
            if (!payload.mediaBase64.isNullOrBlank() && payload.storagePath.isNullOrBlank() && payload.fileUrl.isNullOrBlank()) {
                val clean = payload.mediaBase64.substringAfter("base64,", payload.mediaBase64)
                val bytes = Base64.decode(clean, Base64.DEFAULT)
                FileOutputStream(tmpFile).use { it.write(bytes) }
                if (tmpFile.renameTo(destFile) || tmpFile.copyTo(destFile, overwrite = true).exists()) {
                    tmpFile.delete()
                    onProgress(1f)
                    return@withContext Result.success(destFile)
                }
            }

            // 2. Primary: Firebase Storage SDK via storagePath
            if (!payload.storagePath.isNullOrBlank()) {
                val storageResult = runCatching {
                    val ref = Firebase.storage.reference.child(payload.storagePath)
                    val task = ref.getFile(tmpFile)
                    task.addOnProgressListener { snap ->
                        if (snap.totalByteCount > 0L) {
                            onProgress((snap.bytesTransferred.toFloat() / snap.totalByteCount.toFloat()).coerceIn(0f, 0.99f))
                        }
                    }
                    task.await()
                }
                if (storageResult.isSuccess && tmpFile.exists() && tmpFile.length() > 0L) {
                    if (destFile.exists()) destFile.delete()
                    if (!tmpFile.renameTo(destFile)) {
                        tmpFile.copyTo(destFile, overwrite = true)
                        tmpFile.delete()
                    }
                    onProgress(1f)
                    return@withContext Result.success(destFile)
                } else if (payload.fileUrl.isNullOrBlank()) {
                    tmpFile.delete()
                    val ex = storageResult.exceptionOrNull()
                    if (ex is CancellationException) throw ex
                    // Fallback to mediaBase64 if somehow present alongside broken storagePath
                    if (!payload.mediaBase64.isNullOrBlank()) {
                        val clean = payload.mediaBase64.substringAfter("base64,", payload.mediaBase64)
                        val bytes = Base64.decode(clean, Base64.DEFAULT)
                        FileOutputStream(destFile).use { it.write(bytes) }
                        onProgress(1f)
                        return@withContext Result.success(destFile)
                    }
                    return@withContext Result.failure(mapStorageError(ex ?: IllegalStateException("Download failed"), isUpload = false))
                }
            }

            // 3. Fallback: HTTPS download URL
            val urlStr = payload.fileUrl?.trim()
            if (!urlStr.isNullOrBlank() && (urlStr.startsWith("https://") || urlStr.startsWith("http://"))) {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        tmpFile.delete()
                        return@withContext Result.failure(
                            IllegalStateException(
                                when (code) {
                                    401, 403 -> "Permission denied while downloading file (HTTP $code)."
                                    404 -> "File no longer exists on the server (HTTP 404)."
                                    else -> "Download failed (HTTP $code). Check connection and retry."
                                }
                            )
                        )
                    }
                    val total = conn.contentLengthLong.takeIf { it > 0L } ?: payload.sizeBytes
                    var downloaded = 0L
                    conn.inputStream.use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                downloaded += n
                                if (total > 0L) {
                                    onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 0.99f))
                                }
                            }
                        }
                    }
                    if (destFile.exists()) destFile.delete()
                    if (!tmpFile.renameTo(destFile)) {
                        tmpFile.copyTo(destFile, overwrite = true)
                        tmpFile.delete()
                    }
                    onProgress(1f)
                    return@withContext Result.success(destFile)
                } finally {
                    conn.disconnect()
                }
            }

            // 4. Inline base64 final check
            if (!payload.mediaBase64.isNullOrBlank()) {
                val clean = payload.mediaBase64.substringAfter("base64,", payload.mediaBase64)
                val bytes = Base64.decode(clean, Base64.DEFAULT)
                FileOutputStream(destFile).use { it.write(bytes) }
                onProgress(1f)
                return@withContext Result.success(destFile)
            }

            Result.failure(
                IllegalStateException("Original file was not stored in cloud storage for this older message. Ask the sender to resend it.")
            )
        } catch (e: CancellationException) {
            tmpFile.delete()
            throw e
        } catch (e: Exception) {
            tmpFile.delete()
            Result.failure(mapStorageError(e, isUpload = false))
        }
    }

    suspend fun saveFileToDeviceDownloads(
        context: Context,
        localFile: File,
        fileName: String,
        mimeType: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (!localFile.exists() || localFile.length() <= 0L) {
                return@withContext Result.failure(IllegalStateException("File is not downloaded yet."))
            }
            val safeName = sanitizeFileName(fileName)
            val isImage = ChatAttachmentSpecs.categorize(safeName, mimeType) == ChatFileCategory.IMAGE

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection = if (isImage) {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                } else {
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        if (isImage) "${Environment.DIRECTORY_PICTURES}/CampusOne"
                        else "${Environment.DIRECTORY_DOWNLOADS}/CampusOne"
                    )
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val itemUri = resolver.insert(collection, values)
                    ?: return@withContext Result.failure(IllegalStateException("Unable to create destination file in Downloads."))
                resolver.openOutputStream(itemUri)?.use { out ->
                    localFile.inputStream().use { input -> input.copyTo(out) }
                } ?: return@withContext Result.failure(IllegalStateException("Unable to write to Downloads."))
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                val folderLabel = if (isImage) "Pictures/CampusOne" else "Downloads/CampusOne"
                Result.success("Saved to $folderLabel/$safeName")
            } else {
                val appDownloads = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "downloads")
                val targetDir = File(appDownloads, "CampusOne").apply { mkdirs() }
                val dest = File(targetDir, safeName)
                localFile.copyTo(dest, overwrite = true)
                Result.success("Saved to ${dest.name}")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Failed to save file to device.", e))
        }
    }

    fun openFileWithExternalApp(context: Context, localFile: File, mimeType: String, fileName: String): Result<Unit> {
        return try {
            if (!localFile.exists() || localFile.length() <= 0L) {
                return Result.failure(IllegalStateException("File must be downloaded before opening."))
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", localFile)
            val resolvedMime = mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?: ChatAttachmentSpecs.inferMimeType(fileName)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, resolvedMime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open $fileName"))
            Result.success(Unit)
        } catch (_: ActivityNotFoundException) {
            Result.failure(IllegalStateException("No installed app can open \"$fileName\" ($mimeType)."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Unable to open file.", e))
        }
    }

    fun shareLocalFile(context: Context, localFile: File, mimeType: String, fileName: String): Result<Unit> {
        return try {
            if (!localFile.exists() || localFile.length() <= 0L) {
                return Result.failure(IllegalStateException("File must be downloaded before sharing."))
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", localFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Share $fileName").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Unable to share file.", e))
        }
    }

    suspend fun readTextPreview(localFile: File, maxChars: Int = 80_000): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (!localFile.exists() || localFile.length() <= 0L) {
                return@withContext Result.failure(IllegalStateException("File is missing from cache."))
            }
            val content = localFile.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(maxChars)
                val count = reader.read(buf)
                if (count <= 0) "" else {
                    val body = String(buf, 0, count)
                    if (reader.read() != -1) "$body\n\n... (preview truncated for large file)" else body
                }
            }
            Result.success(content)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Could not decode text file.", e))
        }
    }

    suspend fun encodeImageFileToBase64(
        file: File,
        maxBase64Chars: Int = 220_000,
        maxSidePx: Int = 1024
    ): String? = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 0L) return@withContext null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxSidePx || bounds.outHeight / sampleSize > maxSidePx) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            var working = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return@withContext null

            val longest = max(working.width, working.height)
            if (longest > maxSidePx) {
                val ratio = maxSidePx.toFloat() / longest.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    working,
                    (working.width * ratio).roundToInt().coerceAtLeast(1),
                    (working.height * ratio).roundToInt().coerceAtLeast(1),
                    true
                )
                if (scaled != working) working.recycle()
                working = scaled
            }

            try {
                for (attempt in 0..2) {
                    for (quality in listOf(84, 70, 56, 44)) {
                        val baos = ByteArrayOutputStream()
                        working.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                        val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                        if (encoded.length <= maxBase64Chars) {
                            return@withContext encoded
                        }
                    }
                    if (attempt < 2) {
                        val nextW = (working.width * 0.72f).roundToInt().coerceAtLeast(128)
                        val nextH = (working.height * 0.72f).roundToInt().coerceAtLeast(128)
                        val smaller = Bitmap.createScaledBitmap(working, nextW, nextH, true)
                        if (smaller != working) working.recycle()
                        working = smaller
                    }
                }
                null
            } finally {
                working.recycle()
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun encodeAttachmentFallbackBase64(
        stagedFile: File,
        messageType: MessageType
    ): String? = withContext(Dispatchers.IO) {
        if (!stagedFile.exists() || stagedFile.length() <= 0L) return@withContext null
        when (messageType) {
            MessageType.IMAGE -> encodeImageFileToBase64(stagedFile, maxBase64Chars = 320_000, maxSidePx = 1280)
            MessageType.DOCUMENT -> {
                if (stagedFile.length() > 240_000L) null
                else runCatching {
                    val encoded = Base64.encodeToString(stagedFile.readBytes(), Base64.NO_WRAP)
                    encoded.takeIf { it.length <= 340_000 }
                }.getOrNull()
            }
            else -> null
        }
    }

    fun isStorageUnprovisionedError(error: Throwable?): Boolean {
        val storageEx = generateSequence(error) { it.cause }
            .filterIsInstance<StorageException>()
            .firstOrNull() ?: return false
        return storageEx.errorCode == StorageException.ERROR_BUCKET_NOT_FOUND ||
            storageEx.errorCode == StorageException.ERROR_OBJECT_NOT_FOUND ||
            storageEx.httpResultCode == 404
    }

    suspend fun deleteRemoteStorageObjectBestEffort(storagePath: String?) {
        if (storagePath.isNullOrBlank()) return
        withContext(Dispatchers.IO) {
            runCatching {
                Firebase.storage.reference.child(storagePath).delete().await()
            }
        }
    }

    private fun mapStorageError(error: Throwable, isUpload: Boolean): Throwable {
        val storageEx = generateSequence(error) { it.cause }
            .filterIsInstance<StorageException>()
            .firstOrNull()
        val verb = if (isUpload) "upload" else "download"
        return when (storageEx?.errorCode) {
            StorageException.ERROR_NOT_AUTHENTICATED ->
                IllegalStateException("Sign in to CampusOne to $verb files.", error)
            StorageException.ERROR_NOT_AUTHORIZED ->
                IllegalStateException("Permission denied by Firebase Storage rules for this $verb.", error)
            StorageException.ERROR_BUCKET_NOT_FOUND ->
                IllegalStateException("Firebase Storage is not enabled in the Firebase Console for this project yet.", error)
            StorageException.ERROR_OBJECT_NOT_FOUND ->
                if (isUpload) {
                    IllegalStateException("Firebase Storage is not enabled in the Firebase Console for this project yet.", error)
                } else {
                    IllegalStateException("Attachment was deleted or is no longer available in Storage.", error)
                }
            StorageException.ERROR_QUOTA_EXCEEDED ->
                IllegalStateException("Firebase Storage quota exceeded.", error)
            StorageException.ERROR_RETRY_LIMIT_EXCEEDED ->
                IllegalStateException("Network timeout during $verb. Tap Retry.", error)
            StorageException.ERROR_CANCELED ->
                IllegalStateException("File $verb was cancelled.", error)
            else -> {
                if (isUpload && storageEx?.httpResultCode == 404) {
                    IllegalStateException("Firebase Storage is not enabled in the Firebase Console for this project yet.", error)
                } else {
                    val msg = error.message?.takeIf { it.isNotBlank() } ?: "File $verb failed due to a network or server error."
                    IllegalStateException(msg, error)
                }
            }
        }
    }
}
