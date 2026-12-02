package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.example.data.CampusGroup
import com.example.ui.components.rememberBase64ImageBitmap
import kotlinx.coroutines.launch
import com.example.data.DirectoryProfile
import com.example.data.GroupJoinPolicy
import com.example.data.GroupMessage
import com.example.data.GroupPrivacy
import com.example.data.MediaUtils
import com.example.data.MessageType
import com.example.data.UserAccount
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.components.formatRelativeTime
import com.example.viewmodel.UiState

@Composable
fun GroupsTabScreen(
    me: UserAccount,
    groupsState: UiState<List<CampusGroup>>,
    activeGroupId: String?,
    activeGroupMessagesState: UiState<List<GroupMessage>>,
    directory: List<DirectoryProfile>,
    onSelectGroup: (String?) -> Unit,
    onCreateGroup: (String, String, String, String, String, String, String, GroupPrivacy, GroupJoinPolicy) -> Unit,
    onJoinPublicGroup: (CampusGroup) -> Unit,
    onRequestJoinGroup: (CampusGroup, Boolean) -> Unit,
    onReviewRequest: (CampusGroup, String, Boolean) -> Unit,
    onUpdateMembership: (CampusGroup, String, Boolean, Boolean) -> Unit,
    onSendGroupMessage: (CampusGroup, String, MessageType, String?, String?, GroupMessage?) -> Unit,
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
                            showBackButton = false,
                            onBack = { onSelectGroup(null) },
                            onReviewRequest = onReviewRequest,
                            onUpdateMembership = onUpdateMembership,
                            onSendMessage = onSendGroupMessage,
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
                    showBackButton = true,
                    onBack = { onSelectGroup(null) },
                    onReviewRequest = onReviewRequest,
                    onUpdateMembership = onUpdateMembership,
                    onSendMessage = onSendGroupMessage,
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
            onDismiss = { showCreateGroup = false },
            onCreate = { name, desc, cat, branch, dept, sem, subj, priv, policy ->
                onCreateGroup(name, desc, cat, branch, dept, sem, subj, priv, policy)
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
                                        Box(
                                            modifier = Modifier
                                                .size(46.dp)
                                                .clip(MaterialTheme.shapes.medium)
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (group.privacy == GroupPrivacy.PRIVATE.name) Icons.Default.Lock else Icons.Default.Public,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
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

@Composable
private fun GroupChatPane(
    me: UserAccount,
    group: CampusGroup,
    messagesState: UiState<List<GroupMessage>>,
    directory: List<DirectoryProfile>,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onReviewRequest: (CampusGroup, String, Boolean) -> Unit,
    onUpdateMembership: (CampusGroup, String, Boolean, Boolean) -> Unit,
    onSendMessage: (CampusGroup, String, MessageType, String?, String?, GroupMessage?) -> Unit,
    onToggleReaction: (String, GroupMessage, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var composerText by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<GroupMessage?>(null) }
    var showManageMembers by remember { mutableStateOf(false) }
    var showAttachMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(group.id, messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                scope.launch {
                    val base64 = MediaUtils.uriToCompressedBase64Async(context, uri)
                    if (base64 != null) {
                        onSendMessage(group, composerText, MessageType.IMAGE, "image.jpg", base64, replyTarget)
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
                scope.launch {
                    val info = MediaUtils.readDocumentMetadataAsync(context, uri)
                    onSendMessage(group, composerText.ifBlank { "Shared file: ${info.name}" }, MessageType.DOCUMENT, info.name, info.base64Content, replyTarget)
                    composerText = ""
                    replyTarget = null
                }
            }
        }
    )

    Column(
        modifier = Modifier.fillMaxSize()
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
                Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                    Text(group.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${group.memberCount} members • ${group.category}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { showManageMembers = true }, modifier = Modifier.testTag("group_manage_button")) {
                    Icon(Icons.Default.Settings, contentDescription = "Manage group members")
                }
            }
        }

        when (messagesState) {
            is UiState.Loading -> com.example.ui.components.LoadingSkeletonList(
                modifier = Modifier.weight(1f)
            )
            is UiState.Error -> Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                com.example.ui.components.ErrorStateCard(message = messagesState.message)
            }
            is UiState.Success -> LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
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
                        if (msg.messageType == MessageType.IMAGE.name && !msg.mediaBase64.isNullOrBlank()) {
                            val bmp = rememberBase64ImageBitmap(msg.mediaBase64)
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "Group photo",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(170.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                        }
                        if (msg.messageType == MessageType.DOCUMENT.name && !msg.attachmentName.isNullOrBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.12f))
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Description, contentDescription = null, tint = textColor)
                                Text(msg.attachmentName, style = MaterialTheme.typography.bodySmall, color = textColor)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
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
            item { Spacer(modifier = Modifier.height(8.dp)) }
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
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    IconButton(onClick = { showAttachMenu = true }) {
                        Icon(Icons.Default.AttachFile, contentDescription = "Attach to group")
                    }
                    DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Photo") },
                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                            onClick = {
                                showAttachMenu = false
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Document") },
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
                    placeholder = { Text("Message ${group.name}") },
                    maxLines = 4,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("group_message_input"),
                    shape = RoundedCornerShape(24.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(
                    onClick = {
                        if (composerText.isNotBlank()) {
                            onSendMessage(group, composerText, MessageType.TEXT, null, null, replyTarget)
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

    if (showManageMembers) {
        val isAdmin = me.userId in group.adminUids
        AlertDialog(
            onDismissRequest = { showManageMembers = false },
            title = { Text("${group.name} (${group.memberCount})") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (group.description.isNotBlank()) {
                        item {
                            Text(group.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (isAdmin && group.pendingRequestUids.isNotEmpty()) {
                        item { Text("Pending Requests", style = MaterialTheme.typography.titleSmall) }
                        items(group.pendingRequestUids) { reqUid ->
                            val prof = directory.firstOrNull { it.userId == reqUid }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("@${prof?.username ?: reqUid.take(8)}", modifier = Modifier.weight(1f))
                                IconButton(onClick = { onReviewRequest(group, reqUid, true) }) {
                                    Icon(Icons.Default.Check, contentDescription = "Approve")
                                }
                                IconButton(onClick = { onReviewRequest(group, reqUid, false) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Reject")
                                }
                            }
                        }
                    }
                    item { Text("Members", style = MaterialTheme.typography.titleSmall) }
                    items(group.memberUids) { mUid ->
                        val prof = directory.firstOrNull { it.userId == mUid }
                        val memberIsAdmin = mUid in group.adminUids
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "@${prof?.username ?: if (mUid == me.userId) me.username else mUid.take(8)}" + if (memberIsAdmin) " (Admin)" else "",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (isAdmin && mUid != me.userId) {
                                IconButton(onClick = { onUpdateMembership(group, mUid, false, true) }) {
                                    Icon(Icons.Default.AdminPanelSettings, contentDescription = "Toggle admin")
                                }
                                if (mUid != group.creatorUid) {
                                    IconButton(onClick = { onUpdateMembership(group, mUid, true, false) }) {
                                        Icon(Icons.Default.Close, contentDescription = "Remove member")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showManageMembers = false }) { Text("Done") }
            },
            dismissButton = {
                if (group.creatorUid != me.userId) {
                    TextButton(onClick = {
                        onUpdateMembership(group, me.userId, true, false)
                        showManageMembers = false
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Leave Group", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        )
    }
}

@Composable
private fun CreateGroupDialog(
    me: UserAccount,
    onDismiss: () -> Unit,
    onCreate: (String, String, String, String, String, String, String, GroupPrivacy, GroupJoinPolicy) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Academic") }
    var branchRestriction by remember { mutableStateOf(me.branch) }
    var semesterRestriction by remember { mutableStateOf(me.semester) }
    var subject by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf(GroupPrivacy.PUBLIC) }
    var joinPolicy by remember { mutableStateOf(GroupJoinPolicy.OPEN) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Campus Group") },
        text = {
            LazyColumn(
                modifier = Modifier.height(400.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(80) },
                        label = { Text("Group Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_group_name_input")
                    )
                }
                item {
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it.take(400) },
                        label = { Text("Description") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Text("Category", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("Academic", "Branch", "Club", "Community", "Faculty")) { c ->
                            FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) })
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = branchRestriction,
                        onValueChange = { branchRestriction = it.take(80) },
                        label = { Text("Branch / Dept Restriction (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = semesterRestriction,
                            onValueChange = { semesterRestriction = it.take(30) },
                            label = { Text("Semester") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = subject,
                            onValueChange = { subject = it.take(80) },
                            label = { Text("Subject") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Text("Privacy & Join Policy", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = privacy == GroupPrivacy.PUBLIC,
                            onClick = { privacy = GroupPrivacy.PUBLIC; joinPolicy = GroupJoinPolicy.OPEN },
                            label = { Text("Public") }
                        )
                        FilterChip(
                            selected = privacy == GroupPrivacy.PRIVATE,
                            onClick = { privacy = GroupPrivacy.PRIVATE; joinPolicy = GroupJoinPolicy.APPROVAL_REQUIRED },
                            label = { Text("Private (Approval)") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(name, description, category, branchRestriction, me.department, semesterRestriction, subject, privacy, joinPolicy)
                },
                enabled = name.trim().length >= 2,
                modifier = Modifier.testTag("confirm_create_group_button")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
