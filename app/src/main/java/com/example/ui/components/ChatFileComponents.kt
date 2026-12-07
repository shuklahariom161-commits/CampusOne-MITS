package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.AttachmentDownloadState
import com.example.data.ChatAttachmentPayload
import com.example.data.ChatAttachmentSpecs
import com.example.data.ChatFileCategory
import com.example.data.ChatFileManager
import com.example.data.MessageType
import com.example.data.PendingAttachmentUpload
import com.example.data.TransferStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Composable
fun AttachmentFormatBadge(
    category: ChatFileCategory,
    fileName: String,
    modifier: Modifier = Modifier
) {
    val (bgColor, icon, label) = when (category) {
        ChatFileCategory.PDF -> Triple(Color(0xFFDC2626), Icons.Default.PictureAsPdf, "PDF")
        ChatFileCategory.WORD -> Triple(Color(0xFF2563EB), Icons.Default.Description, ChatAttachmentSpecs.extensionOf(fileName).uppercase().ifBlank { "DOC" })
        ChatFileCategory.EXCEL -> Triple(Color(0xFF16A34A), Icons.Default.TableChart, ChatAttachmentSpecs.extensionOf(fileName).uppercase().ifBlank { "XLS" })
        ChatFileCategory.POWERPOINT -> Triple(Color(0xFFEA580C), Icons.Default.Slideshow, ChatAttachmentSpecs.extensionOf(fileName).uppercase().ifBlank { "PPT" })
        ChatFileCategory.CSV -> Triple(Color(0xFF0D9488), Icons.Default.TableChart, "CSV")
        ChatFileCategory.TEXT -> Triple(Color(0xFF475569), Icons.Default.Description, "TXT")
        ChatFileCategory.ZIP -> Triple(Color(0xFF9333EA), Icons.Default.Archive, "ZIP")
        ChatFileCategory.IMAGE -> Triple(Color(0xFF0284C7), Icons.Default.Image, "IMG")
        ChatFileCategory.OTHER -> Triple(Color(0xFF64748B), Icons.Default.Description, ChatAttachmentSpecs.extensionOf(fileName).uppercase().ifBlank { "FILE" })
    }

    Surface(
        color = bgColor.copy(alpha = 0.92f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.size(44.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label.take(4),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

@Composable
fun ChatMessageAttachmentContent(
    payload: ChatAttachmentPayload,
    downloadState: AttachmentDownloadState?,
    textColor: Color,
    onOpenAttachment: () -> Unit,
    onRetryDownload: () -> Unit
) {
    val context = LocalContext.current
    val cachedFile by produceState<File?>(
        initialValue = null,
        key1 = payload.messageId,
        key2 = downloadState?.localFilePath,
        key3 = downloadState?.status
    ) {
        value = withContext(Dispatchers.IO) {
            downloadState?.localFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
                ?: ChatFileManager.getCachedAttachmentFile(context, payload)
        }
    }

    if (payload.messageType == MessageType.IMAGE) {
        val legacyBitmap = rememberBase64ImageBitmap(payload.mediaBase64)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.22f))
                .clickable(onClick = onOpenAttachment)
                .testTag("chat_image_attachment"),
            contentAlignment = Alignment.Center
        ) {
            when {
                cachedFile != null -> AsyncImage(
                    model = cachedFile,
                    contentDescription = payload.fileName,
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                    contentScale = ContentScale.Crop
                )
                !payload.fileUrl.isNullOrBlank() -> AsyncImage(
                    model = payload.fileUrl,
                    contentDescription = payload.fileName,
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                    contentScale = ContentScale.Crop
                )
                legacyBitmap != null -> Image(
                    bitmap = legacyBitmap,
                    contentDescription = payload.fileName,
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                    contentScale = ContentScale.Crop
                )
                else -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, tint = textColor.copy(alpha = 0.85f), modifier = Modifier.size(32.dp))
                    Text(
                        text = payload.fileName,
                        style = MaterialTheme.typography.bodySmall,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (payload.hasDownloadableSource) "Tap to load photo" else "Unavailable",
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.7f)
                    )
                }
            }

            if (downloadState?.status == TransferStatus.DOWNLOADING) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { downloadState.progress.coerceIn(0.08f, 1f) },
                            color = Color.White,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            } else if (downloadState?.status == TransferStatus.FAILED) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .clickable(onClick = onRetryDownload)
                        .padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Retry image", tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(16.dp))
                        Text("Retry", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }

            if (payload.sizeBytes > 0L) {
                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                ) {
                    Text(
                        text = ChatAttachmentSpecs.formatSize(payload.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.16f))
                .clickable(onClick = onOpenAttachment)
                .padding(10.dp)
                .testTag("chat_document_attachment"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AttachmentFormatBadge(category = payload.category, fileName = payload.fileName)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = payload.fileName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = textColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val extLabel = ChatAttachmentSpecs.extensionOf(payload.fileName).uppercase().ifBlank { "FILE" }
                    val sizeLabel = ChatAttachmentSpecs.formatSize(payload.sizeBytes)
                    val statusText = when {
                        downloadState?.status == TransferStatus.DOWNLOADING ->
                            "Downloading ${(downloadState.progress * 100).roundToInt()}%"
                        downloadState?.status == TransferStatus.FAILED ->
                            "Download failed • Tap to retry"
                        cachedFile != null ->
                            listOfNotNull(sizeLabel.takeIf { it.isNotBlank() }, extLabel, "Downloaded").joinToString(" • ")
                        !payload.hasDownloadableSource ->
                            "$extLabel • File unavailable"
                        else ->
                            listOfNotNull(sizeLabel.takeIf { it.isNotBlank() }, extLabel, "Tap to open").joinToString(" • ")
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (downloadState?.status == TransferStatus.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            textColor.copy(alpha = 0.78f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                when {
                    downloadState?.status == TransferStatus.DOWNLOADING -> {
                        CircularProgressIndicator(
                            progress = { downloadState.progress.coerceIn(0.08f, 1f) },
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = textColor
                        )
                    }
                    downloadState?.status == TransferStatus.FAILED -> {
                        IconButton(onClick = onRetryDownload, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Retry download", tint = textColor)
                        }
                    }
                    cachedFile == null && payload.hasDownloadableSource -> {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = "Download file",
                            tint = textColor.copy(alpha = 0.85f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            if (downloadState?.status == TransferStatus.DOWNLOADING) {
                LinearProgressIndicator(
                    progress = { downloadState.progress.coerceIn(0.05f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = textColor
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
fun PendingAttachmentBubble(
    upload: PendingAttachmentUpload,
    onRetry: (String) -> Unit,
    onDismiss: (String) -> Unit
) {
    val isFailed = upload.status == TransferStatus.FAILED
    val bubbleColor = if (isFailed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primary
    val textColor = if (isFailed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimary

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = 18.dp,
                        bottomEnd = 4.dp
                    )
                )
                .background(bubbleColor)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (upload.messageType == MessageType.IMAGE) {
                    AsyncImage(
                        model = File(upload.stagedFilePath),
                        contentDescription = upload.fileName,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    AttachmentFormatBadge(
                        category = ChatAttachmentSpecs.categorize(upload.fileName, upload.mimeType),
                        fileName = upload.fileName
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = upload.fileName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sizeText = ChatAttachmentSpecs.formatSize(upload.sizeBytes)
                    Text(
                        text = if (isFailed) {
                            upload.errorMessage ?: "Upload failed"
                        } else {
                            "Uploading ${(upload.progress * 100).roundToInt()}% • $sizeText"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isFailed) {
                    IconButton(onClick = { onDismiss(upload.transferId) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss failed upload", tint = textColor, modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (isFailed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = textColor, modifier = Modifier.size(16.dp))
                        Text("Not sent", style = MaterialTheme.typography.labelSmall, color = textColor)
                    }
                    TextButton(onClick = { onRetry(upload.transferId) }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = textColor, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Retry", color = textColor, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                LinearProgressIndicator(
                    progress = { upload.progress.coerceIn(0.05f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = textColor
                )
            }
        }
    }
}
