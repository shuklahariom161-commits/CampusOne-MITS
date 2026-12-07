package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeNestedScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AttachmentDownloadState
import com.example.data.CampusGroup
import com.example.data.ChatAttachmentPayload
import com.example.data.ChatFileManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import com.example.data.DirectoryProfile
import com.example.data.GroupJoinPolicy
import com.example.data.GroupMessage
import com.example.data.GroupPrivacy
import com.example.data.MessageType
import com.example.data.PendingAttachmentUpload
import com.example.data.UserAccount
import com.example.ui.components.ChatAttachmentViewerHost
import com.example.ui.components.ChatMessageAttachmentContent
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GroupAvatar
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.components.PendingAttachmentBubble
import com.example.ui.components.formatRelativeTime
import com.example.viewmodel.UiState
import java.io.File

@Composable
fun GroupsTabScreen(
    me: UserAccount,
    groupsState: UiState<List<CampusGroup>>,
    activeGroupId: String?,
    activeGroupMessagesState: UiState<List<GroupMessage>>,
    directory: List<DirectoryProfile>,
    groupPhotoBusy: Boolean,
    onSelectGroup: (String?) -> Unit,
    onCreateGroup: (String, String, String, String, String, String, String, GroupPrivacy, GroupJoinPolicy, Boolean, File?) -> Unit,
    onUpdateGroupPhoto: (CampusGroup, File) -> Unit,
    onRemoveGroupPhoto: (CampusGroup) -> Unit,
    onUpdateGroupDetails: (CampusGroup, String, String, Boolean?, (Boolean) -> Unit) -> Unit,
    onJoinPublicGroup: (CampusGroup) -> Unit,
    onRequestJoinGroup: (CampusGroup, Boolean) -> Unit,
    onReviewRequest: (CampusGroup, String, Boolean) -> Unit,
    onUpdateMembership: (CampusGroup, String, Boolean, Boolean) -> Unit,
    onSendGroupMessage: (CampusGroup, String, MessageType, String?, String?, String?, GroupMessage?) -> Unit,
    pendingUploads: List<PendingAttachmentUpload>,
    attachmentDownloads: Map<String, AttachmentDownloadState>,
    onSendGroupAttachment: (CampusGroup, Uri, MessageType?, String, GroupMessage?, (Boolean) -> Unit) -> Unit,
    onRetryUpload: (String) -> Unit,
    onDismissUpload: (String) -> Unit,
    onDownloadAttachment: (ChatAttachmentPayload) -> Unit,
    onSaveAttachment: (ChatAttachmentPayload) -> Unit,
    onOpenAttachmentExternal: (ChatAttachmentPayload) -> Unit,
    onShareAttachment: (ChatAttachmentPayload) -> Unit,
    onMediaError: (String) -> Unit,
    onToggleGroupReaction: (String, GroupMessage, String) -> Unit
) {
    var showCreateGroup by remember { mutableStateOf(false) }
    val allGroups = (groupsState as? UiState.Success)?.data.orEmpty()
    val activeGroup = allGroups.firstOrNull { it.id == activeGroupId && me.userId in it.memberUids }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 720.dp

        if (isWide) {
            Row(modifier = Modifier.fillMaxSize()) {
                GroupsListPane(
                    me = me,
                    groupsState = groupsState,
                    activeGroupId = activeGroupId,
                    onSelectGroup = onSelectGroup,
                    onOpenCreate = { showCreateGroup = true },
                    onJoinPublicGroup = onJoinPublicGroup,
                    onRequestJoinGroup = onRequestJoinGroup,
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                )
                HorizontalDivider(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                )
                Box(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                ) {
                    if (activeGroup != null) {
                        GroupChatPane(
                            me = me,
                            group = activeGroup,
                            messagesState = activeGroupMessagesState,
                            directory = directory,
                            groupPhotoBusy = groupPhotoBusy,
                            showBackButton = false,
                            onBack = { onSelectGroup(null) },
                            onUpdateGroupPhoto = onUpdateGroupPhoto,
                            onRemoveGroupPhoto = onRemoveGroupPhoto,
                            onUpdateGroupDetails = onUpdateGroupDetails,
                            onReviewRequest = onReviewRequest,
                            onUpdateMembership = onUpdateMembership,
                            onSendMessage = onSendGroupMessage,
                            pendingUploads = pendingUploads,
                            attachmentDownloads = attachmentDownloads,
                            onSendAttachment = onSendGroupAttachment,
                            onRetryUpload = onRetryUpload,
                            onDismissUpload = onDismissUpload,
                            onDownloadAttachment = onDownloadAttachment,
                            onSaveAttachment = onSaveAttachment,
                            onOpenAttachmentExternal = onOpenAttachmentExternal,
                            onShareAttachment = onShareAttachment,
                            onMediaError = onMediaError,
                            onToggleReaction = onToggleGroupReaction
                        )
                    } else {
                        EmptyStateView(
                            icon = Icons.Default.Group,
                            title = "Select a campus group",
                            subtitle = "Open one of your joined groups or discover branch, club, and academic communities.",
                            actionLabel = "Create Group",
                            onAction = { showCreateGroup = true },
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
            }
        } else {
            if (activeGroup != null) {
                BackHandler { onSelectGroup(null) }
                GroupChatPane(
                    me = me,
                    group = activeGroup,
                    messagesState = activeGroupMessagesState,
                    directory = directory,
                    groupPhotoBusy = groupPhotoBusy,
                    showBackButton = true,
                    onBack = { onSelectGroup(null) },
                    onUpdateGroupPhoto = onUpdateGroupPhoto,
                    onRemoveGroupPhoto = onRemoveGroupPhoto,
                    onUpdateGroupDetails = onUpdateGroupDetails,
                    onReviewRequest = onReviewRequest,
                    onUpdateMembership = onUpdateMembership,
                    onSendMessage = onSendGroupMessage,
                    pendingUploads = pendingUploads,
                    attachmentDownloads = attachmentDownloads,
                    onSendAttachment = onSendGroupAttachment,
                    onRetryUpload = onRetryUpload,
                    onDismissUpload = onDismissUpload,
                    onDownloadAttachment = onDownloadAttachment,
                    onSaveAttachment = onSaveAttachment,
                    onOpenAttachmentExternal = onOpenAttachmentExternal,
                    onShareAttachment = onShareAttachment,
                    onMediaError = onMediaError,
                    onToggleReaction = onToggleGroupReaction
                )
            } else {
                GroupsListPane(
                    me = me,
                    groupsState = groupsState,
                    activeGroupId = activeGroupId,
                    onSelectGroup = onSelectGroup,
                    onOpenCreate = { showCreateGroup = true },
                    onJoinPublicGroup = onJoinPublicGroup,
                    onRequestJoinGroup = onRequestJoinGroup,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    if (showCreateGroup) {
        CreateGroupDialog(
            me = me,
            groupPhotoBusy = groupPhotoBusy,
            onMediaError = onMediaError,
            onDismiss = { showCreateGroup = false },
            onCreate = { name, desc, cat, branch, dept, sem, subj, priv, policy, allowMembersEdit, croppedFile ->
                onCreateGroup(name, desc, cat, branch, dept, sem, subj, priv, policy, allowMembersEdit, croppedFile)
                showCreateGroup = false
            }
        )
    }
}

@Composable
private fun GroupsListPane(
    me: UserAccount,
    groupsState: UiState<List<CampusGroup>>,
    activeGroupId: String?,
    onSelectGroup: (String?) -> Unit,
    onOpenCreate: () -> Unit,
    onJoinPublicGroup: (CampusGroup) -> Unit,
    onRequestJoinGroup: (CampusGroup, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf("ALL") }

    Scaffold(
        modifier = modifier,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onOpenCreate,
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.testTag("create_group_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create Group")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text("Groups", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Academic, branch, club & faculty spaces",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("My Groups") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Requested") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Discover") })
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search name, branch, subject, semester...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("group_search_input"),
                shape = MaterialTheme.shapes.large
            )

            if (selectedTab == 2) {
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ALL", "Academic", "Branch", "Club", "Community", "Faculty")) { cat ->
                        FilterChip(
                            selected = categoryFilter == cat,
                            onClick = { categoryFilter = cat },
                            label = { Text(if (cat == "ALL") "All" else cat) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            when (groupsState) {
                is UiState.Loading -> LoadingSkeletonList()
                is UiState.Error -> EmptyStateView(
                    icon = Icons.Default.Group,
                    title = "Unable to load groups",
                    subtitle = groupsState.message
                )
                is UiState.Success -> {
                    val q = search.trim()
                    val filtered = remember(groupsState.data, selectedTab, q, categoryFilter, me.userId) {
                        groupsState.data.filter { g ->
                            val isMember = me.userId in g.memberUids
                            val isRequested = me.userId in g.pendingRequestUids
                            val matchesTab = when (selectedTab) {
                                0 -> isMember
                                1 -> !isMember && isRequested
                                else -> !isMember
                            }
                            val matchesCat = selectedTab != 2 || categoryFilter == "ALL" || g.category.equals(categoryFilter, ignoreCase = true)
                            val matchesQuery = q.isBlank() ||
                                g.name.contains(q, ignoreCase = true) ||
                                g.branchRestriction.contains(q, ignoreCase = true) ||
                                g.departmentRestriction.contains(q, ignoreCase = true) ||
                                g.semesterRestriction.contains(q, ignoreCase = true) ||
                                g.subject.contains(q, ignoreCase = true) ||
                                g.category.contains(q, ignoreCase = true)
                            matchesTab && matchesCat && matchesQuery
                        }
                    }

                    if (filtered.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Default.Group,
                            title = when (selectedTab) {
                                0 -> "No joined groups yet"
                                1 -> "No pending group requests"
                                else -> "No matching groups found"
                            },
                            subtitle = "Create a study group, club, or branch channel for ${me.collegeName}.",
                            actionLabel = "Create Group",
                            onAction = onOpenCreate
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(filtered, key = { it.id }) { group ->
                                val isMember = me.userId in group.memberUids
                                val isPending = me.userId in group.pendingRequestUids
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { if (isMember) onSelectGroup(group.id) }
                                        .testTag("group_card_${group.id}"),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (group.id == activeGroupId) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        else MaterialTheme.colorScheme.surface
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        GroupAvatar(
                                            groupName = group.name,
                                            photoUrl = group.photoUrl,
                                            photoBase64 = group.photoBase64,
                                            isPrivate = group.privacy == GroupPrivacy.PRIVATE.name,
                                            size = 48.dp
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(group.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (me.userId in group.adminUids && group.pendingRequestUids.isNotEmpty()) {
                                                    Badge { Text("${group.pendingRequestUids.size}") }
                                                }
                                            }
                                            Text(
                                                text = listOfNotNull(
                                                    group.category,
                                                    group.branchRestriction.takeIf { it.isNotBlank() },
                                                    "${group.memberCount} members"
                                                ).joinToString(" • "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (isMember && group.lastMessageText.isNotBlank()) {
                                                Text(
                                                    text = group.lastMessageText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (!isMember) {
                                            when {
                                                isPending -> OutlinedButton(onClick = { onRequestJoinGroup(group, true) }) {
                                                    Text("Cancel")
                                                }
                                                group.privacy == GroupPrivacy.PUBLIC.name && group.joinPolicy == GroupJoinPolicy.OPEN.name ->
                                                    Button(onClick = { onJoinPublicGroup(group) }) { Text("Join") }
                                                else -> Button(onClick = { onRequestJoinGroup(group, false) }) { Text("Request") }
                                            }
                                        }
                                    }
                                }
                            }
                            item { Spacer(modifier = Modifier.height(72.dp)) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupChatPane(
    me: UserAccount,
    group: CampusGroup,
    messagesState: UiState<List<GroupMessage>>,
    directory: List<DirectoryProfile>,
    groupPhotoBusy: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onUpdateGroupPhoto: (CampusGroup, File) -> Unit,
    onRemoveGroupPhoto: (CampusGroup) -> Unit,
    onUpdateGroupDetails: (CampusGroup, String, String, Boolean?, (Boolean) -> Unit) -> Unit,
    onReviewRequest: (CampusGroup, String, Boolean) -> Unit,
    onUpdateMembership: (CampusGroup, String, Boolean, Boolean) -> Unit,
    onSendMessage: (CampusGroup, String, MessageType, String?, String?, String?, GroupMessage?) -> Unit,
    pendingUploads: List<PendingAttachmentUpload>,
    attachmentDownloads: Map<String, AttachmentDownloadState>,
    onSendAttachment: (CampusGroup, Uri, MessageType?, String, GroupMessage?, (Boolean) -> Unit) -> Unit,
    onRetryUpload: (String) -> Unit,
    onDismissUpload: (String) -> Unit,
    onDownloadAttachment: (ChatAttachmentPayload) -> Unit,
    onSaveAttachment: (ChatAttachmentPayload) -> Unit,
    onOpenAttachmentExternal: (ChatAttachmentPayload) -> Unit,
    onShareAttachment: (ChatAttachmentPayload) -> Unit,
    onMediaError: (String) -> Unit,
    onToggleReaction: (String, GroupMessage, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var composerText by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<GroupMessage?>(null) }
    var activeAttachmentViewer by remember { mutableStateOf<ChatAttachmentPayload?>(null) }
    var pendingCameraCapture by remember { mutableStateOf<Pair<Uri, java.io.File>?>(null) }
    var showManageMembers by remember { mutableStateOf(false) }
    var showAttachMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    val groupPendingUploads = remember(pendingUploads, group.id) {
        pendingUploads.filter { it.targetKind == "GROUP" && it.targetId == group.id }
    }

    val isAtBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            if (total == 0) true
            else {
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 2
            }
        }
    }
    var stickToBottom by remember(group.id) { mutableStateOf(true) }
    var listViewportHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(isAtBottom, listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            stickToBottom = isAtBottom
        } else if (isAtBottom) {
            stickToBottom = true
        }
    }

    LaunchedEffect(group.id, messages.size, groupPendingUploads.size) {
        val totalScrollable = messages.size + groupPendingUploads.size
        if (totalScrollable > 0 &&
            (stickToBottom || messages.lastOrNull()?.senderUid == me.userId || groupPendingUploads.isNotEmpty())
        ) {
            stickToBottom = true
            listState.animateScrollToItem((totalScrollable + 1).coerceAtLeast(0))
        }
    }

    val latestTotalScrollable by rememberUpdatedState(messages.size + groupPendingUploads.size)
    val latestStickToBottom by rememberUpdatedState(stickToBottom)

    LaunchedEffect(group.id) {
        var previousHeight = 0
        snapshotFlow { listViewportHeightPx }
            .distinctUntilChanged()
            .collectLatest { height ->
                val shouldScroll = height > 0 && (previousHeight == 0 || height < previousHeight)
                previousHeight = height
                val totalScrollable = latestTotalScrollable
                if (shouldScroll && totalScrollable > 0 && latestStickToBottom) {
                    delay(32L)
                    listState.scrollToItem((totalScrollable + 1).coerceAtLeast(0))
                }
            }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { captured ->
            val capture = pendingCameraCapture
            pendingCameraCapture = null
            if (captured && capture != null) {
                stickToBottom = true
                onSendAttachment(group, capture.first, MessageType.IMAGE, composerText, replyTarget) { queued ->
                    if (queued) {
                        composerText = ""
                        replyTarget = null
                    }
                    runCatching { capture.second.delete() }
                }
            } else {
                capture?.second?.let { runCatching { it.delete() } }
            }
        }
    )

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                stickToBottom = true
                onSendAttachment(group, uri, MessageType.IMAGE, composerText, replyTarget) { queued ->
                    if (queued) {
                        composerText = ""
                        replyTarget = null
                    }
                }
            }
        }
    )

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                stickToBottom = true
                onSendAttachment(group, uri, null, composerText, replyTarget) { queued ->
                    if (queued) {
                        composerText = ""
                        replyTarget = null
                    }
                }
            }
        }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showBackButton) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("group_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to groups")
                    }
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showManageMembers = true }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("group_header_info_trigger"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GroupAvatar(
                        groupName = group.name,
                        photoUrl = group.photoUrl,
                        photoBase64 = group.photoBase64,
                        isPrivate = group.privacy == GroupPrivacy.PRIVATE.name,
                        size = 40.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(group.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${group.memberCount} members • ${group.category}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = { showManageMembers = true }, modifier = Modifier.testTag("group_manage_button")) {
                    Icon(Icons.Default.Settings, contentDescription = "Group info and members")
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { size -> listViewportHeightPx = size.height }
        ) {
        when (messagesState) {
            is UiState.Loading -> com.example.ui.components.LoadingSkeletonList(
                modifier = Modifier.fillMaxSize()
            )
            is UiState.Error -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                com.example.ui.components.ErrorStateCard(message = messagesState.message)
            }
            is UiState.Success -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .imeNestedScroll()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { Spacer(modifier = Modifier.height(6.dp)) }
            items(messages, key = { it.id }) { msg ->
                val isMine = msg.senderUid == me.userId
                val bubbleColor = if (isMine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                val textColor = if (isMine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 310.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(bubbleColor)
                            .clickable { replyTarget = msg }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        if (!isMine) {
                            Text(
                                "@${msg.senderUsername}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                        if (!msg.replyToPreview.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.14f))
                                    .padding(8.dp)
                            ) {
                                Text(msg.replyToPreview, style = MaterialTheme.typography.bodySmall, color = textColor)
                            }
                        }
                        val hasAttachment = msg.messageType != MessageType.TEXT.name ||
                            !msg.attachmentName.isNullOrBlank() ||
                            !msg.fileUrl.isNullOrBlank() ||
                            !msg.storagePath.isNullOrBlank() ||
                            !msg.mediaBase64.isNullOrBlank()
                        if (hasAttachment) {
                            val payload = msg.toAttachmentPayload()
                            ChatMessageAttachmentContent(
                                payload = payload,
                                downloadState = attachmentDownloads[msg.id],
                                textColor = textColor,
                                onOpenAttachment = {
                                    activeAttachmentViewer = payload
                                    if (payload.hasDownloadableSource) {
                                        onDownloadAttachment(payload)
                                    }
                                },
                                onRetryDownload = { onDownloadAttachment(payload) }
                            )
                        }
                        if (msg.text.isNotBlank()) {
                            Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = textColor)
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(formatRelativeTime(msg.createdAt), style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.75f))
                            Text(
                                "👍",
                                modifier = Modifier.clickable { onToggleReaction(group.id, msg, "👍") },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    if (msg.reactions.isNotEmpty()) {
                        Surface(shape = RoundedCornerShape(50), tonalElevation = 2.dp) {
                            Text(
                                text = msg.reactions.values.groupingBy { it }.eachCount().entries.joinToString(" ") { "${it.key} ${it.value}" },
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
            items(groupPendingUploads, key = { "group_pending_${it.transferId}" }) { upload ->
                PendingAttachmentBubble(
                    upload = upload,
                    onRetry = onRetryUpload,
                    onDismiss = onDismissUpload
                )
            }
            item { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
        }

        replyTarget?.let { reply ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Replying to @${reply.senderUsername}: ${reply.text.take(60)}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(onClick = { replyTarget = null }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel reply", modifier = Modifier.size(16.dp))
                }
            }
        }

        Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Box {
                    IconButton(
                        onClick = { showAttachMenu = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.AttachFile, contentDescription = "Attach to group")
                    }
                    DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Camera") },
                            leadingIcon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                            onClick = {
                                showAttachMenu = false
                                runCatching {
                                    val capture = ChatFileManager.createCameraPhotoCapture(context)
                                    pendingCameraCapture = capture
                                    cameraLauncher.launch(capture.first)
                                }.onFailure { err ->
                                    pendingCameraCapture = null
                                    val msg = if (err is ActivityNotFoundException) {
                                        "No camera app available on this device."
                                    } else {
                                        err.message ?: "Unable to launch camera."
                                    }
                                    onMediaError(msg)
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Photo (Gallery)") },
                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                            onClick = {
                                showAttachMenu = false
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Document / PDF") },
                            leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                            onClick = {
                                showAttachMenu = false
                                docPicker.launch(arrayOf("*/*"))
                            }
                        )
                    }
                }
                OutlinedTextField(
                    value = composerText,
                    onValueChange = { composerText = it },
                    placeholder = {
                        Text(
                            text = "Message ${group.name}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    minLines = 1,
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused && messages.isNotEmpty() && stickToBottom) {
                                scope.launch {
                                    listState.animateScrollToItem((messages.size + 1).coerceAtLeast(0))
                                }
                            }
                        }
                        .testTag("group_message_input"),
                    shape = RoundedCornerShape(24.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(
                    onClick = {
                        if (composerText.isNotBlank()) {
                            stickToBottom = true
                            onSendMessage(group, composerText, MessageType.TEXT, null, null, null, replyTarget)
                            composerText = ""
                            replyTarget = null
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondary)
                        .testTag("group_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send group message", tint = MaterialTheme.colorScheme.onSecondary)
                }
            }
        }
    }

    ChatAttachmentViewerHost(
        activeAttachment = activeAttachmentViewer,
        downloadStates = attachmentDownloads,
        onRetryDownload = onDownloadAttachment,
        onSaveToDownloads = onSaveAttachment,
        onOpenExternal = onOpenAttachmentExternal,
        onShare = onShareAttachment,
        onDismiss = { activeAttachmentViewer = null }
    )

    if (showManageMembers) {
        GroupInfoDialog(
            me = me,
            group = group,
            directory = directory,
            groupPhotoBusy = groupPhotoBusy,
            onUpdateGroupPhoto = onUpdateGroupPhoto,
            onRemoveGroupPhoto = onRemoveGroupPhoto,
            onUpdateGroupDetails = onUpdateGroupDetails,
            onReviewRequest = onReviewRequest,
            onUpdateMembership = onUpdateMembership,
            onMediaError = onMediaError,
            onLeaveGroup = {
                onUpdateMembership(group, me.userId, true, false)
                showManageMembers = false
                onBack()
            },
            onDismiss = { showManageMembers = false }
        )
    }
}
