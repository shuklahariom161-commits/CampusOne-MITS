package com.example.ui.screens

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.AccountType
import com.example.data.AnnouncementKind
import com.example.data.CampusStatus
import com.example.data.DirectoryProfile
import com.example.data.MediaUtils
import com.example.data.StatusAudience
import com.example.data.StatusMediaType
import com.example.data.StatusReaction
import com.example.data.StatusReactionType
import com.example.data.StatusView
import com.example.data.UserAccount
import com.example.ui.components.CampusAvatar
import com.example.ui.components.OfficialAnnouncementPill
import com.example.ui.components.formatRemainingExpiry
import com.example.ui.components.formatStatusTimeAgo
import com.example.ui.components.rememberBase64ImageBitmap
import com.example.ui.theme.CampusBlue
import com.example.ui.theme.CampusCyan
import com.example.ui.theme.CampusMagenta
import com.example.ui.theme.CampusNavy
import com.example.ui.theme.CampusViolet
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.roundToInt

internal fun parseStatusHexColor(hex: String): Color = when (hex.uppercase()) {
    "#0B2545" -> CampusNavy
    "#1D63ED" -> CampusBlue
    "#7C3AED" -> CampusViolet
    "#DB2777" -> CampusMagenta
    "#06B6D4" -> CampusCyan
    "#0F766E" -> Color(0xFF0F766E)
    else -> CampusNavy
}

internal fun statusAudienceLabel(raw: String): String = when (raw) {
    StatusAudience.BRANCH.name -> "Your Branch"
    StatusAudience.CONNECTIONS.name -> "Connections"
    StatusAudience.CONNECTIONS_AND_BRANCH.name -> "Connections + Branch"
    StatusAudience.CENTRAL.name -> "Central Status"
    else -> raw.replace("_", " ")
}

@Composable
internal fun StatusViewerDialog(
    me: UserAccount,
    statusIds: List<String>,
    allVisibleStatuses: List<CampusStatus>,
    directoryByUid: Map<String, DirectoryProfile>,
    myReactions: Map<String, StatusReaction>,
    ownerStatusViews: List<StatusView>,
    ownerStatusReactions: List<StatusReaction>,
    onRecordView: (CampusStatus) -> Unit,
    onToggleReaction: (CampusStatus, StatusReactionType) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val statuses = remember(statusIds, allVisibleStatuses) {
        val nowMs = System.currentTimeMillis()
        statusIds.mapNotNull { id ->
            allVisibleStatuses.firstOrNull { st ->
                st.id == id && (st.expiresAt?.toDate()?.time ?: Long.MAX_VALUE) > nowMs
            }
        }
    }
    LaunchedEffect(statuses.isEmpty()) {
        if (statuses.isEmpty()) onDismiss()
    }
    if (statuses.isEmpty()) return

    var index by remember(statusIds) { mutableIntStateOf(0) }
    val safeIndex = index.coerceIn(0, statuses.lastIndex)
    val current = statuses[safeIndex]
    val isMine = current.authorUid == me.userId

    var progress by remember(current.id) { mutableFloatStateOf(0f) }
    var isHoldPaused by remember { mutableStateOf(false) }
    var showAnalyticsSheet by remember { mutableStateOf(false) }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val effectivePaused = isHoldPaused || showAnalyticsSheet || confirmDeleteId != null
    val isVideo = current.mediaType == StatusMediaType.VIDEO.name || current.mediaType == StatusMediaType.VIDEO_LINK.name

    LaunchedEffect(current.id) {
        if (!isMine) {
            onRecordView(current)
        }
    }

    // Auto-advance timer (pauses cleanly when holding or viewing analytics/delete confirmation)
    LaunchedEffect(current.id, effectivePaused, isVideo) {
        val tickStep = if (isVideo) 0.005f else 0.012f
        while (progress < 1f) {
            delay(60L)
            if (!effectivePaused) {
                progress += tickStep
            }
        }
        if (safeIndex < statuses.lastIndex) {
            index = safeIndex + 1
        } else {
            onDismiss()
        }
    }

    val authorAvatar = directoryByUid[current.authorUid]?.avatarBase64
        ?: if (isMine) me.avatarBase64 else null
    val myReactionType = StatusReactionType.fromRaw(myReactions[current.id]?.reactionType)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(0, dragOffsetY.roundToInt()) }
                    .background(parseStatusHexColor(current.backgroundColorHex))
                    .pointerInput(current.id) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragOffsetY > 140f) onDismiss() else dragOffsetY = 0f
                            },
                            onDragCancel = { dragOffsetY = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                if (dragAmount > 0f || dragOffsetY > 0f) {
                                    dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                                }
                            }
                        )
                    }
                    .systemBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Segmented Progress Bars
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        statuses.forEachIndexed { idx, _ ->
                            LinearProgressIndicator(
                                progress = {
                                    when {
                                        idx < safeIndex -> 1f
                                        idx == safeIndex -> progress.coerceIn(0f, 1f)
                                        else -> 0f
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.3f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Header: Profile photo, username, posted time, audience, pause pill, delete & close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CampusAvatar(
                            username = current.authorUsername,
                            avatarBase64 = authorAvatar,
                            size = 40.dp,
                            isFaculty = current.authorAccountType == AccountType.FACULTY.name
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "@${current.authorUsername}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (effectivePaused) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color.Black.copy(alpha = 0.45f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Pause,
                                                contentDescription = "Paused",
                                                tint = Color.White,
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Text(
                                                text = "Paused",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = "${formatStatusTimeAgo(current.createdAt)} • ${statusAudienceLabel(current.audience)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isMine) {
                            IconButton(
                                onClick = { showAnalyticsSheet = true },
                                modifier = Modifier.testTag("viewer_analytics_button")
                            ) {
                                Icon(Icons.Default.BarChart, contentDescription = "Status analytics", tint = Color.White)
                            }
                            IconButton(
                                onClick = { confirmDeleteId = current.id },
                                modifier = Modifier.testTag("viewer_delete_status_button")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete status", tint = Color.White)
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("viewer_close_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close viewer", tint = Color.White)
                        }
                    }

                    if (current.announcementKind == AnnouncementKind.OFFICIAL_ANNOUNCEMENT.name ||
                        current.announcementKind == AnnouncementKind.FACULTY_PERSONAL.name
                    ) {
                        Spacer(modifier = Modifier.height(6.dp))
                        OfficialAnnouncementPill(
                            isOfficial = current.announcementKind == AnnouncementKind.OFFICIAL_ANNOUNCEMENT.name
                        )
                    }

                    // Body: tap left (previous), tap right (next), press & hold (pause)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .pointerInput(current.id, safeIndex, statuses.size) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val quickUp = withTimeoutOrNull(180L) {
                                        waitForUpOrCancellation()
                                    }
                                    if (quickUp != null) {
                                        if (down.position.x < size.width * 0.35f) {
                                            if (safeIndex > 0) {
                                                index = safeIndex - 1
                                            } else {
                                                progress = 0f
                                            }
                                        } else {
                                            if (safeIndex < statuses.lastIndex) {
                                                index = safeIndex + 1
                                            } else {
                                                onDismiss()
                                            }
                                        }
                                    } else {
                                        isHoldPaused = true
                                        try {
                                            waitForUpOrCancellation()
                                        } finally {
                                            isHoldPaused = false
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            if (isVideo) {
                                StatusVideoPlayer(
                                    status = current,
                                    isPaused = effectivePaused,
                                    onVideoCompleted = {
                                        if (safeIndex < statuses.lastIndex) {
                                            index = safeIndex + 1
                                        } else {
                                            onDismiss()
                                        }
                                    }
                                )
                                if (current.text.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                }
                            } else if (!current.mediaBase64.isNullOrBlank()) {
                                val bmp = rememberBase64ImageBitmap(current.mediaBase64)
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = "Status photo",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 380.dp)
                                            .clip(MaterialTheme.shapes.large),
                                        contentScale = ContentScale.Fit
                                    )
                                    if (current.text.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(14.dp))
                                    }
                                }
                            } else if (!current.mediaUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = current.mediaUrl,
                                    contentDescription = "Status image",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 380.dp)
                                        .clip(MaterialTheme.shapes.large),
                                    contentScale = ContentScale.Fit
                                )
                                if (current.text.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                }
                            }

                            if (current.text.isNotBlank()) {
                                Text(
                                    text = current.text,
                                    style = if (isVideo || !current.mediaBase64.isNullOrBlank() || !current.mediaUrl.isNullOrBlank()) {
                                        MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                                    } else {
                                        MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium)
                                    },
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    // Bottom Bar: Live views, live reaction counts, & interactive reactions
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isMine) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.Black.copy(alpha = 0.42f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .clickable { showAnalyticsSheet = true }
                                    .testTag("owner_views_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Visibility,
                                        contentDescription = "Views",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "${current.viewerCount} Views • ${current.reactionCount} Reactions",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White
                                    )
                                }
                            }

                            if (current.reactionCount > 0) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusReactionType.entries.forEach { rType ->
                                        val count = current.countForReaction(rType)
                                        if (count > 0) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = Color.Black.copy(alpha = 0.36f)
                                            ) {
                                                Text(
                                                    text = "${rType.emoji} $count",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            // Non-owner view count + live total reaction counts
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color.Black.copy(alpha = 0.35f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Visibility,
                                            contentDescription = "Total views",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "${current.viewerCount} Views",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White
                                        )
                                    }
                                }
                                if (current.reactionCount > 0) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color.Black.copy(alpha = 0.35f)
                                    ) {
                                        Text(
                                            text = "${current.reactionCount} Reactions",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }

                            // 4 Interactive Reaction Buttons (single active reaction, change or remove)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusReactionType.entries.forEach { rType ->
                                    val isSelected = myReactionType == rType
                                    val count = current.countForReaction(rType)
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (isSelected) Color.White else Color.Black.copy(alpha = 0.35f),
                                        border = BorderStroke(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) CampusCyan else Color.White.copy(alpha = 0.25f)
                                        ),
                                        modifier = Modifier
                                            .padding(horizontal = 5.dp)
                                            .clickable { onToggleReaction(current, rType) }
                                            .testTag("react_${rType.name.lowercase()}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(text = rType.emoji, style = MaterialTheme.typography.titleMedium)
                                            if (count > 0) {
                                                Text(
                                                    text = "$count",
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                    color = if (isSelected) CampusNavy else Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAnalyticsSheet && isMine) {
        OwnerStatusAnalyticsSheet(
            ownerStatuses = listOf(current),
            initialStatusId = current.id,
            directoryByUid = directoryByUid,
            ownerStatusViews = ownerStatusViews,
            ownerStatusReactions = ownerStatusReactions,
            onDeleteStatus = { id ->
                onDelete(id)
                showAnalyticsSheet = false
            },
            onDismiss = { showAnalyticsSheet = false }
        )
    }

    confirmDeleteId?.let { idToDelete ->
        AlertDialog(
            onDismissRequest = { confirmDeleteId = null },
            title = { Text("Delete Status?") },
            text = { Text("This 24-hour status update and its active viewer link will be removed.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteId = null
                        onDelete(idToDelete)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteId = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StatusVideoPlayer(
    status: CampusStatus,
    isPaused: Boolean,
    onVideoCompleted: () -> Unit
) {
    val context = LocalContext.current
    var videoUri by remember(status.id) { mutableStateOf<Uri?>(null) }
    var videoLoadError by remember(status.id) { mutableStateOf(false) }

    LaunchedEffect(status.id, status.mediaBase64, status.mediaUrl) {
        videoLoadError = false
        videoUri = when {
            !status.mediaBase64.isNullOrBlank() -> {
                val file: File? = MediaUtils.materializeBase64VideoFileAsync(context, status.id, status.mediaBase64)
                if (file != null) Uri.fromFile(file) else {
                    videoLoadError = true
                    null
                }
            }
            !status.mediaUrl.isNullOrBlank() -> Uri.parse(status.mediaUrl)
            else -> {
                videoLoadError = true
                null
            }
        }
    }

    val activeUri = videoUri
    if (activeUri != null) {
        var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

        LaunchedEffect(isPaused, videoViewRef) {
            val vv = videoViewRef ?: return@LaunchedEffect
            try {
                if (isPaused && vv.isPlaying) {
                    vv.pause()
                } else if (!isPaused && !vv.isPlaying) {
                    vv.start()
                }
            } catch (_: Exception) {
            }
        }

        DisposableEffect(status.id) {
            onDispose {
                try {
                    videoViewRef?.stopPlayback()
                } catch (_: Exception) {
                }
            }
        }

        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    val controller = MediaController(ctx)
                    controller.setAnchorView(this)
                    setMediaController(controller)
                    setVideoURI(activeUri)
                    setOnPreparedListener { mp ->
                        mp.isLooping = false
                        if (!isPaused) start()
                    }
                    setOnCompletionListener { onVideoCompleted() }
                    setOnErrorListener { _, _, _ ->
                        videoLoadError = true
                        true
                    }
                    videoViewRef = this
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .clip(MaterialTheme.shapes.large)
        )
    } else {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = Color.Black.copy(alpha = 0.35f),
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayCircleOutline,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (videoLoadError) "Unable to play this video clip" else "Loading video status...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
internal fun OwnerStatusAnalyticsSheet(
    ownerStatuses: List<CampusStatus>,
    initialStatusId: String? = null,
    directoryByUid: Map<String, DirectoryProfile>,
    ownerStatusViews: List<StatusView>,
    ownerStatusReactions: List<StatusReaction>,
    onDeleteStatus: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (ownerStatuses.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    var selectedStatusId by remember(ownerStatuses, initialStatusId) {
        mutableStateOf(
            initialStatusId?.takeIf { id -> ownerStatuses.any { it.id == id } } ?: ownerStatuses.first().id
        )
    }
    val selectedStatus = ownerStatuses.firstOrNull { it.id == selectedStatusId } ?: ownerStatuses.first()
    val nowMs = System.currentTimeMillis()

    val viewsForStatus = remember(ownerStatusViews, selectedStatus.id) {
        ownerStatusViews.filter { it.statusId == selectedStatus.id }
    }
    val reactionsForStatus = remember(ownerStatusReactions, selectedStatus.id) {
        ownerStatusReactions.filter { it.statusId == selectedStatus.id }
    }
    val reactionByViewerUid = remember(reactionsForStatus) {
        reactionsForStatus.associateBy { it.userId }
    }

    val totalViews = maxOf(selectedStatus.viewerCount, viewsForStatus.size.toLong())
    val totalReactions = maxOf(selectedStatus.reactionCount, reactionsForStatus.size.toLong())
    val heartCount = maxOf(
        selectedStatus.heartCount,
        reactionsForStatus.count { StatusReactionType.fromRaw(it.reactionType) == StatusReactionType.HEART }.toLong()
    )
    val fireCount = maxOf(
        selectedStatus.fireCount,
        reactionsForStatus.count { StatusReactionType.fromRaw(it.reactionType) == StatusReactionType.FIRE }.toLong()
    )
    val clapCount = maxOf(
        selectedStatus.clapCount,
        reactionsForStatus.count { StatusReactionType.fromRaw(it.reactionType) == StatusReactionType.CLAP }.toLong()
    )
    val gradCount = maxOf(
        selectedStatus.graduationCount,
        reactionsForStatus.count { StatusReactionType.fromRaw(it.reactionType) == StatusReactionType.GRADUATION }.toLong()
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .heightIn(max = 640.dp)
                    .clickable(enabled = false) {}
                    .systemBarsPadding()
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Who Viewed My Status", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "${statusAudienceLabel(selectedStatus.audience)} • ${formatRemainingExpiry(selectedStatus.expiresAt, nowMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteStatus(selectedStatus.id) }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete status",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close analytics")
                        }
                    }

                    if (ownerStatuses.size > 1) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ownerStatuses.indices.toList(), key = { ownerStatuses[it].id }) { idx ->
                                val st = ownerStatuses[idx]
                                val preview = st.text.ifBlank { st.mediaType }.take(18)
                                FilterChip(
                                    selected = st.id == selectedStatus.id,
                                    onClick = { selectedStatusId = st.id },
                                    label = { Text("#${idx + 1} $preview") }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Reaction Analytics Panel
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Total Views: $totalViews",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Text(
                                    text = "Total Reactions: $totalReactions",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AnalyticsCountTile("❤️", heartCount, Modifier.weight(1f))
                                AnalyticsCountTile("🔥", fireCount, Modifier.weight(1f))
                                AnalyticsCountTile("👏", clapCount, Modifier.weight(1f))
                                AnalyticsCountTile("🎓", gradCount, Modifier.weight(1f))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Status Views: $totalViews",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    if (viewsForStatus.isEmpty()) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No one has viewed this status yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f, fill = false),
                            contentPadding = PaddingValues(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(viewsForStatus, key = { it.id.ifBlank { it.viewerId } }) { view ->
                                val profile = directoryByUid[view.viewerId]
                                val displayRealName = if (profile != null && profile.showRealName && profile.visibleName.isNotBlank()) {
                                    profile.visibleName
                                } else null
                                val roleLabel = if ((view.viewerAccountType.ifBlank { profile?.accountType }) == AccountType.FACULTY.name) {
                                    "Faculty"
                                } else {
                                    "Student"
                                }
                                val dept = view.viewerDepartment.ifBlank { profile?.department.orEmpty() }
                                val reactionType = StatusReactionType.fromRaw(reactionByViewerUid[view.viewerId]?.reactionType)

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CampusAvatar(
                                        username = view.viewerUsername,
                                        avatarBase64 = profile?.avatarBase64,
                                        size = 42.dp,
                                        isFaculty = roleLabel == "Faculty"
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "@${view.viewerUsername}",
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = if (roleLabel == "Faculty") MaterialTheme.colorScheme.tertiaryContainer
                                                else MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.School,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(10.dp)
                                                    )
                                                    Text(roleLabel, style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                        }
                                        val details = listOfNotNull(
                                            displayRealName,
                                            dept.takeIf { it.isNotBlank() },
                                            formatStatusTimeAgo(view.viewedAt)
                                        ).joinToString(" • ")
                                        Text(
                                            text = details,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (reactionType != null) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = reactionType.emoji,
                                                style = MaterialTheme.typography.titleMedium,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyticsCountTile(emoji: String, count: Long, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = emoji, style = MaterialTheme.typography.titleMedium)
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}
