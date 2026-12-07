package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountType
import com.example.data.AnnouncementKind
import com.example.data.BlockedUser
import com.example.data.CampusStatus
import com.example.data.ConnectionRequest
import com.example.data.ConnectionStatus
import com.example.data.DirectoryProfile
import com.example.data.MediaUtils
import com.example.data.StatusAudience
import com.example.data.StatusMediaType
import com.example.data.StatusPrivacyPolicy
import com.example.data.StatusReaction
import com.example.data.StatusReactionType
import com.example.data.StatusView
import com.example.data.UserAccount
import com.example.data.UserConnections
import com.example.data.isFacultyAccount
import com.example.ui.components.CampusAvatar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.components.OfficialAnnouncementPill
import com.example.ui.components.formatRemainingExpiry
import com.example.ui.components.formatStatusTimeAgo
import com.example.ui.theme.CampusBlue
import com.example.ui.theme.CampusCyan
import com.example.viewmodel.UiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun UpdatesTabScreen(
    me: UserAccount,
    statusesState: UiState<List<CampusStatus>>,
    directory: List<DirectoryProfile>,
    connections: List<ConnectionRequest>,
    userConnections: UserConnections? = null,
    blockedUsers: List<BlockedUser>,
    ownerStatusViews: List<StatusView>,
    ownerStatusReactions: List<StatusReaction>,
    myStatusReactions: Map<String, StatusReaction>,
    onPostStatus: (String, StatusAudience, AnnouncementKind, StatusMediaType, String, String?, String?) -> Unit,
    onDeleteStatus: (String) -> Unit,
    onRecordView: (CampusStatus) -> Unit,
    onToggleReaction: (CampusStatus, StatusReactionType) -> Unit,
    onOpenAiAssistant: () -> Unit = {}
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var viewingStatusIds by remember { mutableStateOf<List<String>?>(null) }
    var showOwnerAnalytics by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Keep expiry countdown & 24h auto-expiry filter accurate in real time
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val blockedIds = remember(blockedUsers) { blockedUsers.map { it.blockedUid }.toSet() }
    val directoryByUid = remember(directory) { directory.associateBy { it.userId } }
    val connectedIds = remember(connections, userConnections, me.userId) {
        val fromRequests = connections.filter { it.status == ConnectionStatus.ACCEPTED.name }
            .map { if (it.fromUid == me.userId) it.toUid else it.fromUid }
        (fromRequests + userConnections?.connectedUserIds.orEmpty()).toSet()
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.testTag("create_status_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Post Status Update")
            }
        }
    ) { innerPadding ->
        when (statusesState) {
            is UiState.Loading -> LoadingSkeletonList(modifier = Modifier.padding(innerPadding))
            is UiState.Error -> EmptyStateView(
                icon = Icons.Default.NotificationsActive,
                title = "Unable to load updates",
                subtitle = statusesState.message,
                modifier = Modifier.padding(innerPadding)
            )
            is UiState.Success -> {
                val visibleStatuses = remember(statusesState.data, me, connectedIds, blockedIds, nowMs) {
                    statusesState.data.filter { st ->
                        if (st.authorUid in blockedIds) return@filter false
                        val expMs = st.expiresAt?.toDate()?.time ?: Long.MAX_VALUE
                        if (expMs <= nowMs) return@filter false
                        if (st.authorUid == me.userId) return@filter true
                        val sameBranch = me.branch.isNotBlank() && st.branch == me.branch
                        when (st.audience) {
                            StatusAudience.CONNECTIONS.name -> st.authorUid in connectedIds
                            StatusAudience.BRANCH.name ->
                                me.accountType == AccountType.STUDENT.name && sameBranch
                            StatusAudience.CONNECTIONS_AND_BRANCH.name ->
                                st.authorUid in connectedIds || sameBranch
                            StatusAudience.CENTRAL.name -> true
                            else -> false
                        }
                    }
                }

                val myStatuses = remember(visibleStatuses, me.userId) {
                    visibleStatuses.filter { it.authorUid == me.userId }
                }
                val facultyStatuses = remember(visibleStatuses, me.userId) {
                    visibleStatuses.filter { it.authorUid != me.userId && it.authorAccountType == AccountType.FACULTY.name }
                }
                val branchStatuses = remember(visibleStatuses, me, connectedIds) {
                    visibleStatuses.filter {
                        it.authorUid != me.userId &&
                            it.audience != StatusAudience.CENTRAL.name &&
                            (it.branch == me.branch || it.authorUid in connectedIds)
                    }
                }
                val centralStatuses = remember(visibleStatuses, me.userId) {
                    visibleStatuses.filter {
                        it.authorUid != me.userId &&
                            (it.audience == StatusAudience.CENTRAL.name || it.announcementKind == AnnouncementKind.OFFICIAL_ANNOUNCEMENT.name)
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Updates", style = MaterialTheme.typography.headlineMedium)
                                Text(
                                    "24-hour campus statuses & official notices",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onOpenAiAssistant,
                                modifier = Modifier.testTag("updates_open_campus_ai_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = "CampusOne AI",
                                    tint = CampusCyan
                                )
                            }
                        }
                    }

                    // 1. My Status Card
                    item {
                        val totalViews = myStatuses.sumOf { it.viewerCount }
                        val totalReactions = myStatuses.sumOf { it.reactionCount }
                        val latestExpiry = myStatuses.maxByOrNull { it.expiresAt?.toDate()?.time ?: 0L }?.expiresAt

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (myStatuses.isNotEmpty()) {
                                        viewingStatusIds = myStatuses.map { it.id }
                                    } else {
                                        showCreateDialog = true
                                    }
                                }
                                .testTag("my_status_card"),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CampusAvatar(
                                    username = me.username,
                                    avatarBase64 = me.avatarBase64,
                                    hasStatusRing = myStatuses.isNotEmpty(),
                                    isFaculty = me.accountType == AccountType.FACULTY.name
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("My Status", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = if (myStatuses.isEmpty()) {
                                            "Tap to share a 24-hour campus update"
                                        } else {
                                            "${myStatuses.size} active • $totalViews views • $totalReactions reactions"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (myStatuses.isNotEmpty()) {
                                        Text(
                                            text = "Expires in ${formatRemainingExpiry(latestExpiry, nowMs)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (myStatuses.isNotEmpty()) {
                                    IconButton(
                                        onClick = { showOwnerAnalytics = true },
                                        modifier = Modifier.testTag("my_status_analytics_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.BarChart,
                                            contentDescription = "Who viewed my status",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                OutlinedButton(onClick = { showCreateDialog = true }) {
                                    Text("Add")
                                }
                            }
                        }
                    }

                    // 2. Faculty Updates
                    item {
                        SectionHeader(
                            title = "Faculty Updates",
                            subtitle = "Distinguishes personal faculty statuses from official announcements"
                        )
                    }
                    if (facultyStatuses.isEmpty()) {
                        item {
                            EmptySectionNote("No active faculty updates right now.")
                        }
                    } else {
                        items(facultyStatuses, key = { "fac_${it.id}" }) { status ->
                            StatusUpdateCard(
                                status = status,
                                authorAvatarBase64 = directoryByUid[status.authorUid]?.avatarBase64,
                                isFacultySection = true,
                                onClick = { viewingStatusIds = listOf(status.id) }
                            )
                        }
                    }

                    // 3. Your Branch Updates
                    item {
                        SectionHeader(
                            title = "Your Branch Updates",
                            subtitle = "${me.branch} & Connections"
                        )
                    }
                    if (branchStatuses.isEmpty()) {
                        item {
                            EmptySectionNote("No recent updates from ${me.branch}.")
                        }
                    } else {
                        item {
                            val groupedByAuthor = remember(branchStatuses) { branchStatuses.groupBy { it.authorUid } }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(groupedByAuthor.entries.toList(), key = { it.key }) { (_, authorList) ->
                                    val first = authorList.first()
                                    val avatar = directoryByUid[first.authorUid]?.avatarBase64
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(78.dp)
                                            .clickable { viewingStatusIds = authorList.map { it.id } }
                                    ) {
                                        CampusAvatar(
                                            username = first.authorUsername,
                                            avatarBase64 = avatar,
                                            size = 54.dp,
                                            hasStatusRing = true,
                                            isFaculty = first.authorAccountType == AccountType.FACULTY.name
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "@${first.authorUsername}",
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4. Central Updates
                    item {
                        SectionHeader(
                            title = "Central Updates",
                            subtitle = "College-wide updates at ${me.collegeName}"
                        )
                    }
                    if (centralStatuses.isEmpty()) {
                        item {
                            EmptySectionNote("No central college updates in the last 24 hours.")
                        }
                    } else {
                        items(centralStatuses, key = { "cen_${it.id}" }) { status ->
                            StatusUpdateCard(
                                status = status,
                                authorAvatarBase64 = directoryByUid[status.authorUid]?.avatarBase64,
                                isFacultySection = status.authorAccountType == AccountType.FACULTY.name,
                                onClick = { viewingStatusIds = listOf(status.id) }
                            )
                        }
                    }

                    item { Spacer(modifier = Modifier.height(72.dp)) }
                }

                viewingStatusIds?.let { ids ->
                    StatusViewerDialog(
                        me = me,
                        statusIds = ids,
                        allVisibleStatuses = visibleStatuses,
                        directoryByUid = directoryByUid,
                        myReactions = myStatusReactions,
                        ownerStatusViews = ownerStatusViews,
                        ownerStatusReactions = ownerStatusReactions,
                        onRecordView = onRecordView,
                        onToggleReaction = onToggleReaction,
                        onDelete = { statusId ->
                            onDeleteStatus(statusId)
                            viewingStatusIds = ids.filterNot { it == statusId }.takeIf { it.isNotEmpty() }
                        },
                        onDismiss = { viewingStatusIds = null }
                    )
                }

                if (showOwnerAnalytics && myStatuses.isNotEmpty()) {
                    OwnerStatusAnalyticsSheet(
                        ownerStatuses = myStatuses,
                        directoryByUid = directoryByUid,
                        ownerStatusViews = ownerStatusViews,
                        ownerStatusReactions = ownerStatusReactions,
                        onDeleteStatus = onDeleteStatus,
                        onDismiss = { showOwnerAnalytics = false }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateStatusDialog(
            me = me,
            onDismiss = { showCreateDialog = false },
            onPost = { text, audience, kind, mediaType, bgHex, mediaBase64, mediaUrl ->
                onPostStatus(text, audience, kind, mediaType, bgHex, mediaBase64, mediaUrl)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptySectionNote(text: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(14.dp)
        )
    }
}

@Composable
private fun StatusUpdateCard(
    status: CampusStatus,
    authorAvatarBase64: String?,
    isFacultySection: Boolean,
    onClick: () -> Unit
) {
    val isOfficial = status.announcementKind == AnnouncementKind.OFFICIAL_ANNOUNCEMENT.name
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CampusAvatar(
                    username = status.authorUsername,
                    avatarBase64 = authorAvatarBase64,
                    size = 40.dp,
                    hasStatusRing = true,
                    isFaculty = status.authorAccountType == AccountType.FACULTY.name
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("@${status.authorUsername}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${status.branch} • ${formatStatusTimeAgo(status.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isFacultySection || isOfficial) {
                    OfficialAnnouncementPill(isOfficial = isOfficial)
                }
            }
            if (status.text.isNotBlank()) {
                Text(status.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (status.mediaType == StatusMediaType.IMAGE.name) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "📷 Photo",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                } else if (status.mediaType == StatusMediaType.VIDEO.name || status.mediaType == StatusMediaType.VIDEO_LINK.name) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "🎬 Video",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${status.viewerCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (status.reactionCount > 0) {
                    Text(
                        text = "${status.reactionCount} reactions",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateStatusDialog(
    me: UserAccount,
    onDismiss: () -> Unit,
    onPost: (String, StatusAudience, AnnouncementKind, StatusMediaType, String, String?, String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isFaculty = me.isFacultyAccount()
    val canPublishCentral = StatusPrivacyPolicy.canPublishCentralStatus(me)
    val defaultAudience = remember(me.userId, me.accountType, me.verificationStatus, me.statusPrivacy) {
        StatusPrivacyPolicy.defaultCreateAudience(me)
    }
    var text by remember { mutableStateOf("") }
    var audience by remember(defaultAudience) { mutableStateOf(defaultAudience) }
    var isOfficialAnnouncement by remember { mutableStateOf(false) }
    var selectedColorHex by remember { mutableStateOf("#1D63ED") }
    var selectedMode by remember { mutableStateOf("TEXT") }
    var imageBase64 by remember { mutableStateOf<String?>(null) }
    var videoBase64 by remember { mutableStateOf<String?>(null) }
    var videoUrl by remember { mutableStateOf("") }
    var mediaHint by remember { mutableStateOf<String?>(null) }

    val colorChoices = listOf("#0B2545", "#1D63ED", "#7C3AED", "#DB2777", "#06B6D4", "#0F766E")
    val audienceOptions = remember(isFaculty) {
        StatusPrivacyPolicy.allowedCreateAudiences(me).map { aud ->
            val label = when (aud) {
                StatusAudience.CONNECTIONS -> "Connections"
                StatusAudience.CONNECTIONS_AND_BRANCH -> "Connections + Branch"
                StatusAudience.CENTRAL -> "Central Status"
                StatusAudience.BRANCH -> "Your Branch"
            }
            aud to label
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                scope.launch {
                    val encoded = MediaUtils.uriToCompressedBase64Async(context, uri)
                    if (encoded != null) {
                        imageBase64 = encoded
                        videoBase64 = null
                        videoUrl = ""
                        selectedMode = "IMAGE"
                        mediaHint = null
                    } else {
                        mediaHint = "Unable to compress this image."
                    }
                }
            }
        }
    )

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                scope.launch {
                    val encoded = MediaUtils.readVideoToBase64Async(context, uri)
                    if (encoded != null) {
                        videoBase64 = encoded
                        imageBase64 = null
                        selectedMode = "VIDEO"
                        mediaHint = "Short video clip attached ✓"
                    } else {
                        mediaHint = "Short clip exceeds 320 KB inline limit — paste a hosted MP4 video URL below instead."
                    }
                }
            }
        }
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New 24-Hour Status") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = selectedMode == "TEXT",
                        onClick = {
                            selectedMode = "TEXT"
                            imageBase64 = null
                            videoBase64 = null
                            videoUrl = ""
                            mediaHint = null
                        },
                        label = { Text("Text") }
                    )
                    FilterChip(
                        selected = selectedMode == "IMAGE",
                        onClick = {
                            selectedMode = "IMAGE"
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (imageBase64 != null) "Photo ✓" else "Photo") }
                    )
                    FilterChip(
                        selected = selectedMode == "VIDEO",
                        onClick = {
                            selectedMode = "VIDEO"
                            mediaHint = null
                        },
                        leadingIcon = { Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (videoBase64 != null || videoUrl.isNotBlank()) "Video ✓" else "Video") }
                    )
                }

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(1000) },
                    label = { Text(if (selectedMode == "TEXT") "Share an update with campus..." else "Caption (optional)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("status_text_input")
                )

                if (selectedMode == "IMAGE") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) {
                            Text(if (imageBase64 == null) "Choose Photo" else "Change Photo")
                        }
                        if (imageBase64 != null) {
                            TextButton(onClick = { imageBase64 = null }) { Text("Remove") }
                        }
                    }
                }

                if (selectedMode == "VIDEO") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        }) {
                            Text(if (videoBase64 == null) "Pick Short Video" else "Video Attached ✓")
                        }
                        if (videoBase64 != null) {
                            TextButton(onClick = { videoBase64 = null }) { Text("Remove") }
                        }
                    }
                    OutlinedTextField(
                        value = videoUrl,
                        onValueChange = {
                            videoUrl = it.take(900)
                            if (it.isNotBlank()) videoBase64 = null
                        },
                        label = { Text("Or paste direct MP4 / video URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!mediaHint.isNullOrBlank()) {
                    Text(
                        text = mediaHint!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                Text("Background Theme", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    colorChoices.forEach { hex ->
                        val color = parseStatusHexColor(hex)
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(color)
                                .clickable { selectedColorHex = hex }
                                .padding(4.dp)
                        ) {
                            if (selectedColorHex == hex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.45f))
                                )
                            }
                        }
                    }
                }

                Text("Status Privacy", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    audienceOptions.forEach { (aud, label) ->
                        val chipEnabled = aud != StatusAudience.CENTRAL || canPublishCentral
                        FilterChip(
                            selected = audience == aud,
                            enabled = chipEnabled,
                            onClick = { if (chipEnabled) audience = aud },
                            label = { Text(label) },
                            modifier = Modifier.testTag("status_privacy_${aud.name.lowercase()}")
                        )
                    }
                }
                if (isFaculty && !canPublishCentral) {
                    Text(
                        text = "Central Status unlocks once your Faculty profile is verified.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (canPublishCentral) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clickable { isOfficialAnnouncement = !isOfficialAnnouncement }
                            .testTag("official_announcement_toggle")
                    ) {
                        Checkbox(checked = isOfficialAnnouncement, onCheckedChange = { isOfficialAnnouncement = it })
                        Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(18.dp), tint = CampusBlue)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Mark as Official College Announcement", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            val cleanUrl = videoUrl.trim().takeIf { it.isNotBlank() }
            val canPost = text.isNotBlank() || imageBase64 != null || videoBase64 != null || cleanUrl != null
            Button(
                onClick = {
                    val safeAudience = StatusPrivacyPolicy.sanitizeAudienceForAccount(audience, me)
                    val kind = when {
                        isOfficialAnnouncement && canPublishCentral -> AnnouncementKind.OFFICIAL_ANNOUNCEMENT
                        isFaculty -> AnnouncementKind.FACULTY_PERSONAL
                        else -> AnnouncementKind.PERSONAL
                    }
                    val (mediaType, encodedMedia, finalUrl) = when {
                        videoBase64 != null -> Triple(StatusMediaType.VIDEO, videoBase64, null)
                        cleanUrl != null -> Triple(StatusMediaType.VIDEO_LINK, null, cleanUrl)
                        imageBase64 != null -> Triple(StatusMediaType.IMAGE, imageBase64, null)
                        else -> Triple(StatusMediaType.TEXT, null, null)
                    }
                    onPost(text, safeAudience, kind, mediaType, selectedColorHex, encodedMedia, finalUrl)
                },
                enabled = canPost,
                modifier = Modifier.testTag("post_status_button")
            ) {
                Text("Post")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
