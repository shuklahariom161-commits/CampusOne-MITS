package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AccountType
import com.example.data.AnnouncementKind
import com.example.data.BlockedUser
import com.example.data.CampusStatus
import com.example.data.ConnectionRequest
import com.example.data.ConnectionStatus
import com.example.data.MediaUtils
import com.example.data.StatusAudience
import com.example.data.StatusMediaType
import com.example.data.StatusView
import com.example.data.UserAccount
import com.example.ui.components.CampusAvatar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.components.OfficialAnnouncementPill
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.CampusBlue
import com.example.ui.theme.CampusCyan
import com.example.ui.theme.CampusMagenta
import com.example.ui.theme.CampusNavy
import com.example.ui.theme.CampusViolet
import com.example.viewmodel.UiState
import kotlinx.coroutines.delay

@Composable
fun UpdatesTabScreen(
    me: UserAccount,
    statusesState: UiState<List<CampusStatus>>,
    connections: List<ConnectionRequest>,
    blockedUsers: List<BlockedUser>,
    activeStatusViewsState: UiState<List<StatusView>>,
    onPostStatus: (String, StatusAudience, AnnouncementKind, StatusMediaType, String, String?) -> Unit,
    onDeleteStatus: (String) -> Unit,
    onOpenStatusForViewers: (String?) -> Unit,
    onRecordView: (CampusStatus, String?) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var viewingGroup by remember { mutableStateOf<List<CampusStatus>?>(null) }

    val blockedIds = remember(blockedUsers) { blockedUsers.map { it.blockedUid }.toSet() }
    val connectedIds = remember(connections, me.userId) {
        connections.filter { it.status == ConnectionStatus.ACCEPTED.name }
            .map { if (it.fromUid == me.userId) it.toUid else it.fromUid }
            .toSet()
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
                val visibleStatuses = remember(statusesState.data, me, connectedIds, blockedIds) {
                    statusesState.data.filter { st ->
                        if (st.authorUid in blockedIds) return@filter false
                        if (st.authorUid == me.userId) return@filter true
                        when (st.audience) {
                            StatusAudience.CONNECTIONS.name -> st.authorUid in connectedIds
                            StatusAudience.BRANCH.name -> st.branch == me.branch
                            StatusAudience.CONNECTIONS_AND_BRANCH.name -> st.authorUid in connectedIds || st.branch == me.branch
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
                val branchStatuses = remember(visibleStatuses, me) {
                    visibleStatuses.filter {
                        it.authorUid != me.userId &&
                            it.branch == me.branch &&
                            it.audience != StatusAudience.CENTRAL.name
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
                        Text("Updates", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "24-hour campus statuses & official notices",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // 1. My Status
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (myStatuses.isNotEmpty()) {
                                        onOpenStatusForViewers(myStatuses.first().id)
                                        viewingGroup = myStatuses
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
                                        text = if (myStatuses.isEmpty()) "Tap to share a 24-hour campus update"
                                        else "${myStatuses.size} active update(s) • ${myStatuses.sumOf { it.viewerCount }} views",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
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
                                isFacultySection = true,
                                onClick = { viewingGroup = listOf(status) }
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
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(78.dp)
                                            .clickable { viewingGroup = authorList }
                                    ) {
                                        CampusAvatar(
                                            username = first.authorUsername,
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
                                isFacultySection = status.authorAccountType == AccountType.FACULTY.name,
                                onClick = { viewingGroup = listOf(status) }
                            )
                        }
                    }

                    item { Spacer(modifier = Modifier.height(72.dp)) }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateStatusDialog(
            me = me,
            onDismiss = { showCreateDialog = false },
            onPost = { text, audience, kind, mediaType, bgHex, imgBase64 ->
                onPostStatus(text, audience, kind, mediaType, bgHex, imgBase64)
                showCreateDialog = false
            }
        )
    }

    viewingGroup?.let { statuses ->
        StatusViewerDialog(
            me = me,
            statuses = statuses,
            activeStatusViewsState = activeStatusViewsState,
            onLoadViewers = { onOpenStatusForViewers(it) },
            onRecordView = onRecordView,
            onDelete = { statusId ->
                onDeleteStatus(statusId)
                viewingGroup = null
            },
            onDismiss = {
                onOpenStatusForViewers(null)
                viewingGroup = null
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
                    size = 40.dp,
                    hasStatusRing = true,
                    isFaculty = status.authorAccountType == AccountType.FACULTY.name
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("@${status.authorUsername}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${status.branch} • ${formatRelativeTime(status.createdAt)}",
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
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateStatusDialog(
    me: UserAccount,
    onDismiss: () -> Unit,
    onPost: (String, StatusAudience, AnnouncementKind, StatusMediaType, String, String?) -> Unit
) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var audience by remember { mutableStateOf(StatusAudience.CONNECTIONS_AND_BRANCH) }
    var isOfficialAnnouncement by remember { mutableStateOf(false) }
    var selectedColorHex by remember { mutableStateOf("#1D63ED") }
    var imageBase64 by remember { mutableStateOf<String?>(null) }

    val colorChoices = listOf("#0B2545", "#1D63ED", "#7C3AED", "#DB2777", "#06B6D4")
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                imageBase64 = MediaUtils.uriToCompressedBase64(context, uri)
            }
        }
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New 24-Hour Status") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(1000) },
                    label = { Text("Share an update with campus...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("status_text_input")
                )

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (imageBase64 == null) "Attach Photo" else "Photo Attached ✓")
                    }
                    if (imageBase64 != null) {
                        TextButton(onClick = { imageBase64 = null }) { Text("Remove") }
                    }
                }

                Text("Background Theme", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    colorChoices.forEach { hex ->
                        val color = parseHexColor(hex)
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

                Text("Who can view this status?", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(StatusAudience.entries) { aud ->
                        val label = when (aud) {
                            StatusAudience.CONNECTIONS -> "Connections"
                            StatusAudience.BRANCH -> "Branch"
                            StatusAudience.CONNECTIONS_AND_BRANCH -> "Connections + Branch"
                            StatusAudience.CENTRAL -> "Central"
                        }
                        FilterChip(
                            selected = audience == aud,
                            onClick = { audience = aud },
                            label = { Text(label) }
                        )
                    }
                }

                if (me.accountType == AccountType.FACULTY.name || me.role == "ADMIN") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { isOfficialAnnouncement = !isOfficialAnnouncement }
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
            Button(
                onClick = {
                    val kind = when {
                        isOfficialAnnouncement -> AnnouncementKind.OFFICIAL_ANNOUNCEMENT
                        me.accountType == AccountType.FACULTY.name -> AnnouncementKind.FACULTY_PERSONAL
                        else -> AnnouncementKind.PERSONAL
                    }
                    val mediaType = if (imageBase64 != null) StatusMediaType.IMAGE else StatusMediaType.TEXT
                    onPost(text, audience, kind, mediaType, selectedColorHex, imageBase64)
                },
                enabled = text.isNotBlank() || imageBase64 != null,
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

@Composable
private fun StatusViewerDialog(
    me: UserAccount,
    statuses: List<CampusStatus>,
    activeStatusViewsState: UiState<List<StatusView>>,
    onLoadViewers: (String?) -> Unit,
    onRecordView: (CampusStatus, String?) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var index by remember { mutableIntStateOf(0) }
    var progress by remember(index) { mutableStateOf(0f) }
    var showViewersSheet by remember { mutableStateOf(false) }

    val current = statuses.getOrNull(index) ?: return
    val isMine = current.authorUid == me.userId

    LaunchedEffect(current.id) {
        onRecordView(current, null)
        if (isMine) onLoadViewers(current.id)
        progress = 0f
        while (progress < 1f) {
            delay(60L)
            progress += 0.012f
        }
        if (index < statuses.lastIndex) {
            index++
        } else {
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(parseHexColor(current.backgroundColorHex))
                .padding(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Progress Bars
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    statuses.forEachIndexed { idx, _ ->
                        LinearProgressIndicator(
                            progress = {
                                when {
                                    idx < index -> 1f
                                    idx == index -> progress.coerceIn(0f, 1f)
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

                Spacer(modifier = Modifier.height(14.dp))

                // Author Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CampusAvatar(username = current.authorUsername, size = 38.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("@${current.authorUsername}", style = MaterialTheme.typography.titleSmall, color = Color.White)
                        Text(
                            "${formatRelativeTime(current.createdAt)} • ${current.audience.replace("_", " ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                    if (isMine) {
                        IconButton(onClick = { showViewersSheet = true }) {
                            Icon(Icons.Default.Visibility, contentDescription = "Viewers", tint = Color.White)
                        }
                        IconButton(onClick = { onDelete(current.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete status", tint = Color.White)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close viewer", tint = Color.White)
                    }
                }

                // Body (tap left/right to navigate)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clickable { if (index > 0) index-- }
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clickable {
                                    if (index < statuses.lastIndex) index++ else onDismiss()
                                }
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        val bmp = remember(current.mediaBase64) { MediaUtils.decodeBase64ToImageBitmap(current.mediaBase64) }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp,
                                contentDescription = "Status media",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(340.dp)
                                    .clip(MaterialTheme.shapes.large),
                                contentScale = ContentScale.Fit
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                        if (current.text.isNotBlank()) {
                            Text(
                                text = current.text,
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium),
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // Reaction bar
                if (!isMine) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        listOf("👏", "🔥", "❤️", "🎓").forEach { emoji ->
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.2f),
                                modifier = Modifier
                                    .padding(horizontal = 6.dp)
                                    .clickable { onRecordView(current, emoji) }
                            ) {
                                Text(emoji, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showViewersSheet) {
        val viewers = (activeStatusViewsState as? UiState.Success)?.data.orEmpty()
        AlertDialog(
            onDismissRequest = { showViewersSheet = false },
            title = { Text("Status Viewers (${viewers.size})") },
            text = {
                if (viewers.isEmpty()) {
                    Text("No views recorded yet.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        viewers.forEach { v ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("@${v.viewerUsername}", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    v.reactionEmoji ?: formatRelativeTime(v.viewedAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showViewersSheet = false }) { Text("Done") }
            }
        )
    }
}

private fun parseHexColor(hex: String): Color = when (hex.uppercase()) {
    "#0B2545" -> CampusNavy
    "#1D63ED" -> CampusBlue
    "#7C3AED" -> CampusViolet
    "#DB2777" -> CampusMagenta
    "#06B6D4" -> CampusCyan
    else -> CampusNavy
}
