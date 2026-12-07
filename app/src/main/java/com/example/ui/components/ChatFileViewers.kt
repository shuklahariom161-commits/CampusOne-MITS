package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.AttachmentDownloadState
import com.example.data.ChatAttachmentPayload
import com.example.data.ChatAttachmentSpecs
import com.example.data.ChatFileCategory
import com.example.data.ChatFileManager
import com.example.data.TransferStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Composable
fun ChatAttachmentViewerHost(
    activeAttachment: ChatAttachmentPayload?,
    downloadStates: Map<String, AttachmentDownloadState>,
    onRetryDownload: (ChatAttachmentPayload) -> Unit,
    onSaveToDownloads: (ChatAttachmentPayload) -> Unit,
    onOpenExternal: (ChatAttachmentPayload) -> Unit,
    onShare: (ChatAttachmentPayload) -> Unit,
    onDismiss: () -> Unit
) {
    val payload = activeAttachment ?: return
    val context = LocalContext.current
    val downloadState = downloadStates[payload.messageId]
    val cachedFile = remember(payload.messageId, downloadState?.localFilePath, downloadState?.status) {
        downloadState?.localFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
            ?: ChatFileManager.getCachedAttachmentFile(context, payload)
    }

    LaunchedEffect(payload.messageId, cachedFile) {
        if (cachedFile == null &&
            downloadState?.status != TransferStatus.DOWNLOADING &&
            downloadState?.status != TransferStatus.FAILED
        ) {
            onRetryDownload(payload)
        }
    }

    when (payload.category) {
        ChatFileCategory.IMAGE -> {
            FullScreenZoomableImageDialog(
                payload = payload,
                localFile = cachedFile,
                downloadState = downloadState,
                onRetryDownload = { onRetryDownload(payload) },
                onSaveToDownloads = { onSaveToDownloads(payload) },
                onShare = { onShare(payload) },
                onDismiss = onDismiss
            )
        }

        ChatFileCategory.PDF -> {
            BuiltInPdfViewerDialog(
                payload = payload,
                localFile = cachedFile,
                downloadState = downloadState,
                onRetryDownload = { onRetryDownload(payload) },
                onSaveToDownloads = { onSaveToDownloads(payload) },
                onOpenExternal = { onOpenExternal(payload) },
                onShare = { onShare(payload) },
                onDismiss = onDismiss
            )
        }

        else -> {
            DocumentInspectorDialog(
                payload = payload,
                localFile = cachedFile,
                downloadState = downloadState,
                onRetryDownload = { onRetryDownload(payload) },
                onSaveToDownloads = { onSaveToDownloads(payload) },
                onOpenExternal = { onOpenExternal(payload) },
                onShare = { onShare(payload) },
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun FullScreenZoomableImageDialog(
    payload: ChatAttachmentPayload,
    localFile: File?,
    downloadState: AttachmentDownloadState?,
    onRetryDownload: () -> Unit,
    onSaveToDownloads: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    var scale by remember(payload.messageId) { mutableFloatStateOf(1f) }
    var offset by remember(payload.messageId) { mutableStateOf(Offset.Zero) }
    val legacyBitmap = rememberBase64ImageBitmap(payload.mediaBase64)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            // Zoomable image canvas
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(payload.messageId) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = nextScale
                            offset = if (nextScale <= 1.01f) {
                                Offset.Zero
                            } else {
                                Offset(offset.x + pan.x, offset.y + pan.y)
                            }
                        }
                    }
                    .pointerInput(payload.messageId) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                val imageModifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
                when {
                    localFile != null -> AsyncImage(
                        model = localFile,
                        contentDescription = payload.fileName,
                        modifier = imageModifier,
                        contentScale = ContentScale.Fit
                    )
                    !payload.fileUrl.isNullOrBlank() -> AsyncImage(
                        model = payload.fileUrl,
                        contentDescription = payload.fileName,
                        modifier = imageModifier,
                        contentScale = ContentScale.Fit
                    )
                    legacyBitmap != null -> Image(
                        bitmap = legacyBitmap,
                        contentDescription = payload.fileName,
                        modifier = imageModifier,
                        contentScale = ContentScale.Fit
                    )
                    downloadState?.status == TransferStatus.FAILED -> ViewerErrorCard(
                        title = "Image Unavailable",
                        message = downloadState.errorMessage ?: "Could not load image.",
                        onRetry = onRetryDownload
                    )
                    else -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = Color.White)
                        Text(
                            "Loading image...",
                            color = Color.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            // Top bar
            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("image_viewer_close")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close image viewer", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = payload.fileName,
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = buildList {
                            ChatAttachmentSpecs.formatSize(payload.sizeBytes).takeIf { it.isNotBlank() }?.let { add(it) }
                            add("${(scale * 100).roundToInt()}%")
                        }.joinToString(" • ")
                        Text(
                            text = meta,
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    IconButton(
                        onClick = onSaveToDownloads,
                        enabled = payload.hasDownloadableSource,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("image_viewer_download")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = "Save image", tint = Color.White)
                    }
                    IconButton(
                        onClick = onShare,
                        enabled = payload.hasDownloadableSource,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("image_viewer_share")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share image", tint = Color.White)
                    }
                }
            }

            // Bottom zoom controls
            Surface(
                color = Color.Black.copy(alpha = 0.68f),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            scale = (scale - 0.5f).coerceAtLeast(1f)
                            if (scale <= 1.01f) offset = Offset.Zero
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out", tint = Color.White)
                    }
                    TextButton(
                        onClick = {
                            scale = 1f
                            offset = Offset.Zero
                        }
                    ) {
                        Text("${(scale * 100).roundToInt()}%", color = Color.White)
                    }
                    IconButton(
                        onClick = { scale = (scale + 0.5f).coerceAtMost(5f) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun BuiltInPdfViewerDialog(
    payload: ChatAttachmentPayload,
    localFile: File?,
    downloadState: AttachmentDownloadState?,
    onRetryDownload: () -> Unit,
    onSaveToDownloads: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var zoomScale by remember(payload.messageId) { mutableFloatStateOf(1f) }
    var openError by remember(payload.messageId, localFile?.absolutePath) { mutableStateOf<String?>(null) }

    val pdfHandle = remember(localFile?.absolutePath) {
        if (localFile == null || !localFile.exists() || localFile.length() == 0L) {
            null
        } else {
            try {
                val pfd = ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                if (renderer.pageCount <= 0) {
                    renderer.close()
                    pfd.close()
                    openError = "This PDF document contains 0 pages."
                    null
                } else {
                    openError = null
                    pfd to renderer
                }
            } catch (e: SecurityException) {
                openError = "This PDF is password-protected and cannot be previewed inline. Use Open With."
                null
            } catch (e: Exception) {
                openError = e.message ?: "Could not render this PDF file."
                null
            }
        }
    }

    DisposableEffect(pdfHandle) {
        onDispose {
            runCatching { pdfHandle?.second?.close() }
            runCatching { pdfHandle?.first?.close() }
        }
    }

    val pageCount = pdfHandle?.second?.pageCount ?: 0
    val currentPageIndex = listState.firstVisibleItemIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Header
                Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("pdf_viewer_close")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close PDF viewer")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = payload.fileName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = buildList {
                                if (pageCount > 0) add("Page ${currentPageIndex + 1} of $pageCount")
                                ChatAttachmentSpecs.formatSize(payload.sizeBytes).takeIf { it.isNotBlank() }?.let { add(it) }
                            }.joinToString(" • ").ifBlank { "PDF Document" }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onSaveToDownloads,
                            enabled = payload.hasDownloadableSource,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("pdf_viewer_download")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = "Download PDF")
                        }
                        IconButton(
                            onClick = onShare,
                            enabled = payload.hasDownloadableSource,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("pdf_viewer_share")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share PDF")
                        }
                        IconButton(
                            onClick = onOpenExternal,
                            enabled = localFile != null,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open in another app")
                        }
                    }
                }

                // Body
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        downloadState?.status == TransferStatus.DOWNLOADING -> {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator()
                                Text("Downloading PDF (${(downloadState.progress * 100).roundToInt()}%)...")
                                LinearProgressIndicator(
                                    progress = { downloadState.progress.coerceIn(0.05f, 1f) },
                                    modifier = Modifier.width(220.dp)
                                )
                            }
                        }

                        downloadState?.status == TransferStatus.FAILED -> {
                            ViewerErrorCard(
                                title = "Failed to Load PDF",
                                message = downloadState.errorMessage ?: "Unable to download PDF.",
                                onRetry = onRetryDownload
                            )
                        }

                        openError != null -> {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(openError!!, style = MaterialTheme.typography.bodyMedium)
                                if (localFile != null) {
                                    Button(onClick = onOpenExternal) {
                                        Text("Open With System App")
                                    }
                                }
                            }
                        }

                        pdfHandle != null -> {
                            val renderer = pdfHandle.second
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(payload.messageId) {
                                        detectTransformGestures { _, _, zoom, _ ->
                                            zoomScale = (zoomScale * zoom).coerceIn(1f, 3f)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(pageCount, key = { idx -> "${payload.messageId}_page_$idx" }) { pageIndex ->
                                    PdfPageCard(
                                        renderer = renderer,
                                        pageIndex = pageIndex,
                                        zoomScale = zoomScale
                                    )
                                }
                            }
                        }

                        else -> {
                            CircularProgressIndicator()
                        }
                    }
                }

                // Bottom Page Navigation & Zoom Bar
                if (pageCount > 0) {
                    Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    enabled = currentPageIndex > 0,
                                    onClick = {
                                        scope.launch {
                                            listState.animateScrollToItem((currentPageIndex - 1).coerceAtLeast(0))
                                        }
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
                                }
                                Text(
                                    text = "${currentPageIndex + 1} / $pageCount",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                IconButton(
                                    enabled = currentPageIndex < pageCount - 1,
                                    onClick = {
                                        scope.launch {
                                            listState.animateScrollToItem((currentPageIndex + 1).coerceAtMost(pageCount - 1))
                                        }
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page")
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    enabled = zoomScale > 1f,
                                    onClick = { zoomScale = (zoomScale - 0.25f).coerceAtLeast(1f) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out PDF")
                                }
                                Text(
                                    text = "${(zoomScale * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                IconButton(
                                    enabled = zoomScale < 3f,
                                    onClick = { zoomScale = (zoomScale + 0.25f).coerceAtMost(3f) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in PDF")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    renderer: PdfRenderer,
    pageIndex: Int,
    zoomScale: Float
) {
    val pageBitmap by produceState<ImageBitmap?>(initialValue = null, renderer, pageIndex, zoomScale) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                synchronized(renderer) {
                    renderer.openPage(pageIndex).use { page ->
                        val baseWidth = 1080
                        val targetW = (baseWidth * zoomScale.coerceIn(1f, 2.5f)).toInt().coerceIn(480, 2400)
                        val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val targetH = (targetW * ratio).toInt().coerceAtLeast(100)
                        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp.asImageBitmap()
                    }
                }
            }.getOrNull()
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
        color = Color.White,
        modifier = Modifier.fillMaxWidth()
    ) {
        val bmp = pageBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = "PDF page ${pageIndex + 1}",
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()),
                contentScale = ContentScale.FillWidth
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun DocumentInspectorDialog(
    payload: ChatAttachmentPayload,
    localFile: File?,
    downloadState: AttachmentDownloadState?,
    onRetryDownload: () -> Unit,
    onSaveToDownloads: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    val canPreviewText = localFile != null &&
        (payload.category == ChatFileCategory.TEXT || payload.category == ChatFileCategory.CSV)

    val textPreview by produceState<String?>(initialValue = null, localFile?.absolutePath, canPreviewText) {
        value = if (canPreviewText && localFile != null) {
            ChatFileManager.readTextPreview(localFile).getOrNull()
        } else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AttachmentFormatBadge(category = payload.category, fileName = payload.fileName)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = payload.fileName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildList {
                        ChatAttachmentSpecs.formatSize(payload.sizeBytes).takeIf { it.isNotBlank() }?.let { add(it) }
                        add(payload.mimeType)
                    }.joinToString(" • ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    !payload.hasDownloadableSource -> {
                        Text(
                            "This older message only saved filename metadata before cloud file storage was enabled. Ask the sender to resend the file.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    downloadState?.status == TransferStatus.DOWNLOADING -> {
                        Text(
                            "Downloading file (${(downloadState.progress * 100).roundToInt()}%)...",
                            style = MaterialTheme.typography.bodySmall
                        )
                        LinearProgressIndicator(
                            progress = { downloadState.progress.coerceIn(0.05f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    downloadState?.status == TransferStatus.FAILED -> {
                        Text(
                            downloadState.errorMessage ?: "Download failed. Please retry.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        FilledTonalButton(onClick = onRetryDownload) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry Download")
                        }
                    }

                    textPreview != null -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                        ) {
                            Text(
                                text = textPreview.orEmpty().ifBlank { "(Empty file)" },
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    }

                    localFile != null -> {
                        Text(
                            "File downloaded (${ChatAttachmentSpecs.formatSize(localFile.length())}). Open with a compatible app on your device, save it to Downloads, or share it.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Preparing file...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                if (payload.hasDownloadableSource) {
                    HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOpenExternal,
                            enabled = localFile != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("doc_viewer_open_with")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open With System App")
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onSaveToDownloads,
                                enabled = localFile != null,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("doc_viewer_download")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save")
                            }
                            OutlinedButton(
                                onClick = onShare,
                                enabled = localFile != null,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("doc_viewer_share")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun ViewerErrorCard(
    title: String,
    message: String,
    onRetry: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 3.dp,
        modifier = Modifier.padding(24.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(40.dp)
            )
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onRetry) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Retry Download")
            }
        }
    }
}
