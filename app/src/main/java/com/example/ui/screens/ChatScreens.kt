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
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.CircularProgressIndicator
import com.example.data.AccountType
import com.example.data.AttachmentDownloadState
import com.example.data.BlockedUser
import com.example.data.ChatAttachmentPayload
import com.example.data.ChatFileManager
import com.example.data.ChatMessage
import com.example.data.ConnectionRequest
import com.example.data.ConnectionStatus
import com.example.data.Conversation
import com.example.data.DirectoryProfile
import com.example.data.MessageType
import com.example.data.PendingAttachmentUpload
import com.example.data.UserAccount
import com.example.data.UserConnections
import com.example.ui.components.CampusAvatar
import com.example.ui.components.ChatAttachmentViewerHost
import com.example.ui.components.ChatMessageAttachmentContent
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.components.PendingAttachmentBubble
import com.example.ui.components.ReportSheetDialog
import com.example.ui.components.formatRelativeTime
import com.example.ui.components.formatStatusTimeAgo
import com.example.ui.theme.CampusCyan
import com.example.viewmodel.UiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun ChatTabScreen(
    me: UserAccount,
    conversationsState: UiState<List<Conversation>>,
    activeConversationId: String?,
    activeMessagesState: UiState<List<ChatMessage>>,
    directoryState: UiState<List<DirectoryProfile>>,
    connectionsState: UiState<List<ConnectionRequest>>,
    userConnections: UserConnections?,
    blockedUsers: List<BlockedUser>,
    unreadNotificationCount: Int,
    onSelectConversation: (String?) -> Unit,
    onOpenNotifications: () -> Unit,
    onSendConnectionRequest: (DirectoryProfile) -> Unit,
    onRespondConnectionRequest: (ConnectionRequest, ConnectionStatus) -> Unit,
    onRemoveConnection: (String) -> Unit,
    onStartChatWith: (DirectoryProfile) -> Unit,
    onSendMessage: (Conversation, String, MessageType, String?, String?, String?, ChatMessage?, (Result<Unit>) -> Unit) -> Unit,
    pendingUploads: List<PendingAttachmentUpload>,
    attachmentDownloads: Map<String, AttachmentDownloadState>,
    onSendAttachment: (Conversation, Uri, MessageType?, String, ChatMessage?, (Boolean) -> Unit) -> Unit,
    onRetryUpload: (String) -> Unit,
    onDismissUpload: (String) -> Unit,
    onDownloadAttachment: (ChatAttachmentPayload) -> Unit,
    onSaveAttachment: (ChatAttachmentPayload) -> Unit,
    onOpenAttachmentExternal: (ChatAttachmentPayload) -> Unit,
    onShareAttachment: (ChatAttachmentPayload) -> Unit,
    onMediaError: (String) -> Unit,
    onMarkRead: (Conversation, List<ChatMessage>) -> Unit,
    onSetTyping: (Conversation, Boolean) -> Unit,
    onToggleReaction: (String, ChatMessage, String) -> Unit,
    onEditMessage: (String, ChatMessage, String) -> Unit,
    onDeleteMessage: (String, ChatMessage, Boolean) -> Unit,
    onUpdateConvPref: (Conversation, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onBlockUser: (String, String) -> Unit,
    onReport: (String, String, String, String, String) -> Unit,
    onOpenAiAssistant: () -> Unit = {}
) {
    val directory = (directoryState as? UiState.Success)?.data.orEmpty()
    val connections = (connectionsState as? UiState.Success)?.data.orEmpty()
    var showConnectionsSheet by remember { mutableStateOf(false) }
    var connectionsInitialTab by remember { mutableIntStateOf(0) }
    val pendingIncomingCount = remember(connections, me.userId) {
        connections.count { it.status == ConnectionStatus.PENDING.name && it.toUid == me.userId }
    }
    val connectedUidSet = remember(connections, userConnections, me.userId) {
        val acceptedFromRequests = connections
            .filter { it.status == ConnectionStatus.ACCEPTED.name }
            .map { if (it.fromUid == me.userId) it.toUid else it.fromUid }
        (acceptedFromRequests + userConnections?.connectedUserIds.orEmpty()).toSet()
    }
    val blockedIds = remember(blockedUsers) { blockedUsers.map { it.blockedUid }.toSet() }
    val allConversations = (conversationsState as? UiState.Success)?.data.orEmpty()
    val activeConversation = allConversations.firstOrNull { it.id == activeConversationId }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 720.dp

        if (isWide) {
            Row(modifier = Modifier.fillMaxSize()) {
                ConversationListPane(
                    me = me,
                    conversationsState = conversationsState,
                    activeConversationId = activeConversationId,
                    directory = directory,
                    connectedUidSet = connectedUidSet,
                    blockedIds = blockedIds,
                    pendingRequestsCount = pendingIncomingCount,
                    unreadNotificationCount = unreadNotificationCount,
                    onSelectConversation = onSelectConversation,
                    onOpenFindConnections = {
                        connectionsInitialTab = 0
                        showConnectionsSheet = true
                    },
                    onOpenConnectionsList = {
                        connectionsInitialTab = if (pendingIncomingCount > 0) 2 else 1
                        showConnectionsSheet = true
                    },
                    onOpenRequests = {
                        connectionsInitialTab = 2
                        showConnectionsSheet = true
                    },
                    onOpenNotifications = onOpenNotifications,
                    onOpenAiAssistant = onOpenAiAssistant,
                    onUpdateConvPref = onUpdateConvPref,
                    onBlockUser = onBlockUser,
                    onReport = onReport,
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
                    if (activeConversation != null) {
                        val activePeerUid = activeConversation.peerUid(me.userId)
                        ChatThreadPane(
                            me = me,
                            conversation = activeConversation,
                            messagesState = activeMessagesState,
                            peerProfile = directory.firstOrNull { it.userId == activePeerUid },
                            isPeerConnected = activePeerUid in connectedUidSet,
                            showBackButton = false,
                            onBack = { onSelectConversation(null) },
                            onSendMessage = onSendMessage,
                            pendingUploads = pendingUploads,
                            attachmentDownloads = attachmentDownloads,
                            onSendAttachment = onSendAttachment,
                            onRetryUpload = onRetryUpload,
                            onDismissUpload = onDismissUpload,
                            onDownloadAttachment = onDownloadAttachment,
                            onSaveAttachment = onSaveAttachment,
                            onOpenAttachmentExternal = onOpenAttachmentExternal,
                            onShareAttachment = onShareAttachment,
                            onMediaError = onMediaError,
                            onMarkRead = onMarkRead,
                            onSetTyping = onSetTyping,
                            onToggleReaction = onToggleReaction,
                            onEditMessage = onEditMessage,
                            onDeleteMessage = onDeleteMessage,
                            onUpdateConvPref = onUpdateConvPref,
                            onBlockUser = onBlockUser,
                            onReport = onReport
                        )
                    } else {
                        EmptyStateView(
                            icon = Icons.AutoMirrored.Filled.Chat,
                            title = "Select a conversation",
                            subtitle = "Pick a chat on the left or open Find Connections to message classmates and faculty.",
                            actionLabel = "Find Connections",
                            onAction = {
                                connectionsInitialTab = 0
                                showConnectionsSheet = true
                            },
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
            }
        } else {
            if (activeConversation != null) {
                BackHandler { onSelectConversation(null) }
                val activePeerUid = activeConversation.peerUid(me.userId)
                ChatThreadPane(
                    me = me,
                    conversation = activeConversation,
                    messagesState = activeMessagesState,
                    peerProfile = directory.firstOrNull { it.userId == activePeerUid },
                    isPeerConnected = activePeerUid in connectedUidSet,
                    showBackButton = true,
                    onBack = { onSelectConversation(null) },
                    onSendMessage = onSendMessage,
                    pendingUploads = pendingUploads,
                    attachmentDownloads = attachmentDownloads,
                    onSendAttachment = onSendAttachment,
                    onRetryUpload = onRetryUpload,
                    onDismissUpload = onDismissUpload,
                    onDownloadAttachment = onDownloadAttachment,
                    onSaveAttachment = onSaveAttachment,
                    onOpenAttachmentExternal = onOpenAttachmentExternal,
                    onShareAttachment = onShareAttachment,
                    onMediaError = onMediaError,
                    onMarkRead = onMarkRead,
                    onSetTyping = onSetTyping,
                    onToggleReaction = onToggleReaction,
                    onEditMessage = onEditMessage,
                    onDeleteMessage = onDeleteMessage,
                    onUpdateConvPref = onUpdateConvPref,
                    onBlockUser = onBlockUser,
                    onReport = onReport
                )
            } else {
                ConversationListPane(
                    me = me,
                    conversationsState = conversationsState,
                    activeConversationId = activeConversationId,
                    directory = directory,
                    connectedUidSet = connectedUidSet,
                    blockedIds = blockedIds,
                    pendingRequestsCount = pendingIncomingCount,
                    unreadNotificationCount = unreadNotificationCount,
                    onSelectConversation = onSelectConversation,
                    onOpenFindConnections = {
                        connectionsInitialTab = 0
                        showConnectionsSheet = true
                    },
                    onOpenConnectionsList = {
                        connectionsInitialTab = if (pendingIncomingCount > 0) 2 else 1
                        showConnectionsSheet = true
                    },
                    onOpenRequests = {
                        connectionsInitialTab = 2
                        showConnectionsSheet = true
                    },
                    onOpenNotifications = onOpenNotifications,
                    onOpenAiAssistant = onOpenAiAssistant,
                    onUpdateConvPref = onUpdateConvPref,
                    onBlockUser = onBlockUser,
                    onReport = onReport,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        }

        if (showConnectionsSheet) {
            ConnectionsSheet(
                me = me,
                directoryState = directoryState,
                connectionsState = connectionsState,
                userConnections = userConnections,
                blockedUsers = blockedUsers,
                initialTab = connectionsInitialTab,
                onDismiss = { showConnectionsSheet = false },
                onSendRequest = onSendConnectionRequest,
                onRespondRequest = onRespondConnectionRequest,
                onRemoveConnection = onRemoveConnection,
                onStartChat = { peer ->
                    showConnectionsSheet = false
                    onStartChatWith(peer)
                },
                onBlockUser = onBlockUser,
                onReportUser = { uid, username, reason, details ->
                    onReport("USER", uid, "@$username", reason, details)
                }
            )
        }
    }
}

@Composable
private fun ConversationListPane(
    me: UserAccount,
    conversationsState: UiState<List<Conversation>>,
    activeConversationId: String?,
    directory: List<DirectoryProfile>,
    connectedUidSet: Set<String>,
    blockedIds: Set<String>,
    pendingRequestsCount: Int,
    unreadNotificationCount: Int,
    onSelectConversation: (String?) -> Unit,
    onOpenFindConnections: () -> Unit,
    onOpenConnectionsList: () -> Unit,
    onOpenRequests: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onUpdateConvPref: (Conversation, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onBlockUser: (String, String) -> Unit,
    onReport: (String, String, String, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var search by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("ALL") } // ALL, UNREAD, ARCHIVED
    var reportPeer by remember { mutableStateOf<Pair<String, String>?>(null) }

    Column(modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("CampusOne", style = MaterialTheme.typography.headlineMedium)
                Text(
                    me.collegeName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = onOpenAiAssistant,
                    modifier = Modifier.testTag("open_campus_ai_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "CampusOne AI",
                        tint = CampusCyan
                    )
                }
                IconButton(
                    onClick = onOpenConnectionsList,
                    modifier = Modifier.testTag("open_connections_button")
                ) {
                    BadgedBox(badge = {
                        if (pendingRequestsCount > 0) Badge { Text("$pendingRequestsCount") }
                    }) {
                        Icon(Icons.Default.People, contentDescription = "Campus Connections")
                    }
                }
                IconButton(
                    onClick = onOpenNotifications,
                    modifier = Modifier.testTag("open_notifications_button")
                ) {
                    BadgedBox(badge = {
                        if (unreadNotificationCount > 0) Badge { Text("$unreadNotificationCount") }
                    }) {
                        Icon(Icons.Default.Notifications, contentDescription = "Notifications")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onOpenFindConnections,
                modifier = Modifier
                    .weight(1f)
                    .testTag("find_connections_button")
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Find Connections")
            }
            if (pendingRequestsCount > 0) {
                FilledTonalButton(
                    onClick = onOpenRequests,
                    modifier = Modifier.testTag("pending_requests_shortcut_button")
                ) {
                    Text("$pendingRequestsCount Requests")
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search chats...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("chat_search_input"),
            shape = MaterialTheme.shapes.large
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = filterMode == "ALL", onClick = { filterMode = "ALL" }, label = { Text("Chats") })
            FilterChip(selected = filterMode == "UNREAD", onClick = { filterMode = "UNREAD" }, label = { Text("Unread") })
            FilterChip(selected = filterMode == "ARCHIVED", onClick = { filterMode = "ARCHIVED" }, label = { Text("Archived") })
        }

        Spacer(modifier = Modifier.height(8.dp))

        when (conversationsState) {
            is UiState.Loading -> LoadingSkeletonList()
            is UiState.Error -> EmptyStateView(
                icon = Icons.AutoMirrored.Filled.Chat,
                title = "Unable to load chats",
                subtitle = conversationsState.message
            )
            is UiState.Success -> {
                val filtered = remember(conversationsState.data, search, filterMode, blockedIds, me.userId) {
                    conversationsState.data.filter { conv ->
                        val peerUid = conv.peerUid(me.userId)
                        val peerName = conv.peerUsername(me.userId)
                        val isArchived = me.userId in conv.archivedBy
                        val matchesMode = when (filterMode) {
                            "ARCHIVED" -> isArchived
                            "UNREAD" -> !isArchived && conv.unreadFor(me.userId) > 0
                            else -> !isArchived
                        }
                        peerUid !in blockedIds &&
                            matchesMode &&
                            (search.isBlank() || peerName.contains(search, ignoreCase = true) || conv.lastMessageText.contains(search, ignoreCase = true))
                    }
                }

                if (filtered.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.AutoMirrored.Filled.Chat,
                        title = if (filterMode == "ARCHIVED") "No archived chats" else "Start a campus conversation",
                        subtitle = "Find students and faculty from ${me.collegeName} via Connections.",
                        actionLabel = "Find Connections",
                        onAction = onOpenFindConnections
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered, key = { it.id }) { conv ->
                            val peerUid = conv.peerUid(me.userId)
                            val peerName = conv.peerUsername(me.userId)
                            val peer = directory.firstOrNull { it.userId == peerUid }
                            val isOnline = peer?.isVisibleOnline(peerUid in connectedUidSet) == true
                            val isPinned = me.userId in conv.pinnedBy
                            val isMuted = me.userId in conv.mutedBy
                            val isArchived = me.userId in conv.archivedBy
                            val unread = conv.unreadFor(me.userId)
                            var menuExpanded by remember { mutableStateOf(false) }

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectConversation(conv.id) }
                                    .testTag("conversation_card_${conv.id}"),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (conv.id == activeConversationId) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CampusAvatar(
                                        username = peerName,
                                        avatarBase64 = peer?.avatarBase64,
                                        showOnlineDot = isOnline,
                                        isFaculty = (peer?.accountType ?: conv.participantTypes[peerUid]) == AccountType.FACULTY.name
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "@$peerName",
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (isPinned) {
                                                Icon(Icons.Default.PushPin, contentDescription = "Pinned", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
                                            }
                                            if (isMuted) {
                                                Icon(Icons.Default.VolumeOff, contentDescription = "Muted", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        val typing = conv.typingUids.any { it != me.userId }
                                        Text(
                                            text = if (typing) "typing..." else conv.lastMessageText.ifBlank { "Tap to say hello" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (typing) CampusCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = formatRelativeTime(conv.lastMessageAt ?: conv.updatedAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (unread > 0) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Badge { Text("$unread") }
                                        }
                                    }
                                    Box {
                                        IconButton(onClick = { menuExpanded = true }) {
                                            Icon(Icons.Default.MoreVert, contentDescription = "Conversation actions")
                                        }
                                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                            DropdownMenuItem(
                                                text = { Text(if (isPinned) "Unpin" else "Pin") },
                                                onClick = { menuExpanded = false; onUpdateConvPref(conv, true, false, false, false) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(if (isArchived) "Unarchive" else "Archive") },
                                                onClick = { menuExpanded = false; onUpdateConvPref(conv, false, true, false, false) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(if (isMuted) "Unmute" else "Mute") },
                                                onClick = { menuExpanded = false; onUpdateConvPref(conv, false, false, true, false) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Delete chat") },
                                                onClick = { menuExpanded = false; onUpdateConvPref(conv, false, false, false, true) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Block @$peerName") },
                                                onClick = { menuExpanded = false; onBlockUser(peerUid, peerName) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Report @$peerName") },
                                                onClick = { menuExpanded = false; reportPeer = peerUid to peerName }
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

    reportPeer?.let { (uid, username) ->
        ReportSheetDialog(
            targetLabel = "@$username",
            onDismiss = { reportPeer = null },
            onSubmit = { reason, details ->
                onReport("USER", uid, "@$username", reason, details)
                reportPeer = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatThreadPane(
    me: UserAccount,
    conversation: Conversation,
    messagesState: UiState<List<ChatMessage>>,
    peerProfile: DirectoryProfile?,
    isPeerConnected: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onSendMessage: (Conversation, String, MessageType, String?, String?, String?, ChatMessage?, (Result<Unit>) -> Unit) -> Unit,
    pendingUploads: List<PendingAttachmentUpload>,
    attachmentDownloads: Map<String, AttachmentDownloadState>,
    onSendAttachment: (Conversation, Uri, MessageType?, String, ChatMessage?, (Boolean) -> Unit) -> Unit,
    onRetryUpload: (String) -> Unit,
    onDismissUpload: (String) -> Unit,
    onDownloadAttachment: (ChatAttachmentPayload) -> Unit,
    onSaveAttachment: (ChatAttachmentPayload) -> Unit,
    onOpenAttachmentExternal: (ChatAttachmentPayload) -> Unit,
    onShareAttachment: (ChatAttachmentPayload) -> Unit,
    onMediaError: (String) -> Unit,
    onMarkRead: (Conversation, List<ChatMessage>) -> Unit,
    onSetTyping: (Conversation, Boolean) -> Unit,
    onToggleReaction: (String, ChatMessage, String) -> Unit,
    onEditMessage: (String, ChatMessage, String) -> Unit,
    onDeleteMessage: (String, ChatMessage, Boolean) -> Unit,
    onUpdateConvPref: (Conversation, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onBlockUser: (String, String) -> Unit,
    onReport: (String, String, String, String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val peerUid = conversation.peerUid(me.userId)
    val peerName = conversation.peerUsername(me.userId)
    val canSeePresence = peerProfile?.canViewerSeePresence(isPeerConnected) == true
    val isPeerOnline = peerProfile?.isVisibleOnline(isPeerConnected) == true
    val isPeerTyping = peerUid in conversation.typingUids

    var composerText by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var selectedMessageForActions by remember { mutableStateOf<ChatMessage?>(null) }
    var activeAttachmentViewer by remember { mutableStateOf<ChatAttachmentPayload?>(null) }
    var pendingCameraCapture by remember { mutableStateOf<Pair<Uri, java.io.File>?>(null) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var showMessageSearch by remember { mutableStateOf(false) }
    var messageSearchQuery by remember { mutableStateOf("") }
    var showHeaderMenu by remember { mutableStateOf(false) }
    var reportTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var isSending by remember { mutableStateOf(false) }
    var mediaStatusNote by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    val displayedMessages = remember(messages, messageSearchQuery) {
        if (messageSearchQuery.isBlank()) messages
        else messages.filter {
            it.text.contains(messageSearchQuery, ignoreCase = true) ||
                (it.attachmentName?.contains(messageSearchQuery, ignoreCase = true) == true)
        }
    }
    val threadPendingUploads = remember(pendingUploads, conversation.id) {
        pendingUploads.filter { it.targetKind == "DM" && it.targetId == conversation.id }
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
    var stickToBottom by remember(conversation.id) { mutableStateOf(true) }
    var listViewportHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(isAtBottom, listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            stickToBottom = isAtBottom
        } else if (isAtBottom) {
            stickToBottom = true
        }
    }

    LaunchedEffect(conversation.id, messages.size, me.readReceiptsEnabled) {
        if (messages.isNotEmpty()) {
            onMarkRead(conversation, messages)
        }
    }

    LaunchedEffect(conversation.id, displayedMessages.size, threadPendingUploads.size) {
        val totalScrollable = displayedMessages.size + threadPendingUploads.size
        if (totalScrollable > 0 &&
            (stickToBottom || displayedMessages.lastOrNull()?.senderUid == me.userId || threadPendingUploads.isNotEmpty())
        ) {
            stickToBottom = true
            listState.animateScrollToItem((totalScrollable + 1).coerceAtLeast(0))
        }
    }

    val latestTotalScrollable by rememberUpdatedState(displayedMessages.size + threadPendingUploads.size)
    val latestStickToBottom by rememberUpdatedState(stickToBottom)

    LaunchedEffect(conversation.id) {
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
                mediaStatusNote = null
                stickToBottom = true
                onSendAttachment(
                    conversation,
                    capture.first,
                    MessageType.IMAGE,
                    composerText,
                    replyTarget
                ) { queued ->
                    if (queued) {
                        composerText = ""
                        replyTarget = null
                        onSetTyping(conversation, false)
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
                mediaStatusNote = null
                stickToBottom = true
                onSendAttachment(
                    conversation,
                    uri,
                    MessageType.IMAGE,
                    composerText,
                    replyTarget
                ) { queued ->
                    if (queued) {
                        composerText = ""
                        replyTarget = null
                        onSetTyping(conversation, false)
                    }
                }
            }
        }
    )

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                mediaStatusNote = null
                stickToBottom = true
                onSendAttachment(
                    conversation,
                    uri,
                    null,
                    composerText,
                    replyTarget
                ) { queued ->
                    if (queued) {
                        composerText = ""
                        replyTarget = null
                        onSetTyping(conversation, false)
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
        // Header
        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showBackButton) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to chats")
                        }
                    }
                    CampusAvatar(
                        username = peerName,
                        avatarBase64 = peerProfile?.avatarBase64,
                        size = 40.dp,
                        showOnlineDot = isPeerOnline,
                        isFaculty = (peerProfile?.accountType ?: conversation.participantTypes[peerUid]) == AccountType.FACULTY.name
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("@$peerName", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = when {
                                isPeerTyping -> "typing..."
                                isPeerOnline -> "Online"
                                canSeePresence && peerProfile?.lastSeenAt != null -> "last seen ${formatStatusTimeAgo(peerProfile.lastSeenAt)}"
                                else -> peerProfile?.branch?.ifBlank { "Campus member" } ?: "Campus member"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isPeerTyping || isPeerOnline) CampusCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { showMessageSearch = !showMessageSearch }) {
                        Icon(Icons.Default.Search, contentDescription = "Search messages")
                    }
                    Box {
                        IconButton(onClick = { showHeaderMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Chat options")
                        }
                        DropdownMenu(expanded = showHeaderMenu, onDismissRequest = { showHeaderMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (me.userId in conversation.pinnedBy) "Unpin" else "Pin") },
                                onClick = { showHeaderMenu = false; onUpdateConvPref(conversation, true, false, false, false) }
                            )
                            DropdownMenuItem(
                                text = { Text(if (me.userId in conversation.mutedBy) "Unmute" else "Mute") },
                                onClick = { showHeaderMenu = false; onUpdateConvPref(conversation, false, false, true, false) }
                            )
                            DropdownMenuItem(
                                text = { Text("Block @$peerName") },
                                onClick = { showHeaderMenu = false; onBlockUser(peerUid, peerName); onBack() }
                            )
                            DropdownMenuItem(
                                text = { Text("Report @$peerName") },
                                onClick = { showHeaderMenu = false; reportTarget = peerUid to peerName }
                            )
                        }
                    }
                }
                if (showMessageSearch) {
                    OutlinedTextField(
                        value = messageSearchQuery,
                        onValueChange = { messageSearchQuery = it },
                        placeholder = { Text("Search in conversation...") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Messages list
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { size -> listViewportHeightPx = size.height }
        ) {
            when (messagesState) {
                is UiState.Loading -> LoadingSkeletonList()
                is UiState.Error -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    ErrorStateCard(message = messagesState.message)
                }
                is UiState.Success -> {
                    if (displayedMessages.isEmpty() && threadPendingUploads.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.AutoMirrored.Filled.Chat,
                            title = if (messageSearchQuery.isNotBlank()) "No matching messages" else "No messages yet",
                            subtitle = if (messageSearchQuery.isNotBlank()) "Try searching with another word." else "Say hello to @$peerName to start chatting.",
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .imeNestedScroll()
                                .padding(horizontal = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item { Spacer(modifier = Modifier.height(6.dp)) }
                            items(displayedMessages, key = { it.id }) { msg ->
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
                                            .clip(
                                                RoundedCornerShape(
                                                    topStart = 18.dp,
                                                    topEnd = 18.dp,
                                                    bottomStart = if (isMine) 18.dp else 4.dp,
                                                    bottomEnd = if (isMine) 4.dp else 18.dp
                                                )
                                            )
                                            .background(bubbleColor)
                                            .clickable { selectedMessageForActions = msg }
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                    ) {
                                        if (!msg.replyToPreview.isNullOrBlank()) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = 6.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color.Black.copy(alpha = 0.14f))
                                                    .padding(8.dp)
                                            ) {
                                                Text(
                                                    text = msg.replyToPreview,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = textColor.copy(alpha = 0.85f),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        val hasAttachment = !msg.deletedFlag && (
                                            msg.messageType != MessageType.TEXT.name ||
                                                !msg.attachmentName.isNullOrBlank() ||
                                                !msg.fileUrl.isNullOrBlank() ||
                                                !msg.storagePath.isNullOrBlank() ||
                                                !msg.mediaBase64.isNullOrBlank()
                                            )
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
                                            Text(
                                                text = msg.text,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontStyle = if (msg.deletedFlag) FontStyle.Italic else FontStyle.Normal
                                                ),
                                                color = textColor
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (msg.editedFlag && !msg.deletedFlag) {
                                                Text("edited", style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.7f))
                                            }
                                            Text(
                                                text = formatRelativeTime(msg.createdAt),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = textColor.copy(alpha = 0.75f)
                                            )
                                            if (isMine) {
                                                val isRead = peerUid in msg.readBy && me.readReceiptsEnabled && (peerProfile?.readReceiptsEnabled != false)
                                                val isDelivered = peerUid in msg.deliveredTo || isRead
                                                Icon(
                                                    imageVector = if (isDelivered) Icons.Default.DoneAll else Icons.Default.Done,
                                                    contentDescription = when {
                                                        isRead -> "Read"
                                                        isDelivered -> "Delivered"
                                                        else -> "Sent"
                                                    },
                                                    modifier = Modifier.size(14.dp),
                                                    tint = if (isRead) CampusCyan else textColor.copy(alpha = 0.75f)
                                                )
                                            }
                                        }
                                    }
                                    if (msg.reactions.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            tonalElevation = 2.dp,
                                            modifier = Modifier.padding(top = 2.dp)
                                        ) {
                                            Text(
                                                text = msg.reactions.values.groupingBy { it }.eachCount().entries.joinToString(" ") { "${it.key} ${it.value}" },
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            items(threadPendingUploads, key = { "pending_${it.transferId}" }) { upload ->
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
            }
        }

        // Reply or Edit preview
        val previewBanner = when {
            editingMessage != null -> "Editing: ${editingMessage!!.text.take(60)}"
            replyTarget != null -> "Replying to @${replyTarget!!.senderUsername}: ${replyTarget!!.text.take(60)}"
            else -> null
        }
        if (previewBanner != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = previewBanner,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(
                    onClick = { replyTarget = null; editingMessage = null; composerText = "" },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel", modifier = Modifier.size(16.dp))
                }
            }
        }

        if (showEmojiBar) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(listOf("👍", "❤️", "🔥", "😂", "🎓", "🙏", "✅", "🚀")) { emoji ->
                    Text(
                        text = emoji,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { composerText += emoji }
                            .padding(4.dp)
                    )
                }
            }
        }

        mediaStatusNote?.let { note ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(note, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    IconButton(onClick = { mediaStatusNote = null }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss note", modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        // Composer
        Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                IconButton(
                    onClick = { showEmojiBar = !showEmojiBar },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.EmojiEmotions, contentDescription = "Toggle emojis")
                }
                Box {
                    IconButton(
                        onClick = { showAttachMenu = true },
                        enabled = !isSending,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.AttachFile, contentDescription = "Attach image or file")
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
                    onValueChange = {
                        composerText = it
                        onSetTyping(conversation, it.isNotBlank())
                    },
                    placeholder = {
                        Text(
                            text = "Message @$peerName",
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
                            if (focusState.isFocused && displayedMessages.isNotEmpty() && stickToBottom) {
                                scope.launch {
                                    listState.animateScrollToItem((displayedMessages.size + 1).coerceAtLeast(0))
                                }
                            }
                        }
                        .testTag("chat_message_input"),
                    shape = RoundedCornerShape(24.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(
                    enabled = !isSending,
                    onClick = {
                        val editing = editingMessage
                        if (editing != null) {
                            if (composerText.isNotBlank()) {
                                onEditMessage(conversation.id, editing, composerText)
                            }
                            editingMessage = null
                            composerText = ""
                            onSetTyping(conversation, false)
                        } else if (composerText.isNotBlank()) {
                            val draft = composerText
                            val draftReply = replyTarget
                            stickToBottom = true
                            isSending = true
                            onSendMessage(conversation, draft, MessageType.TEXT, null, null, null, draftReply) { res ->
                                isSending = false
                                if (res.isSuccess) {
                                    if (composerText == draft) composerText = ""
                                    replyTarget = null
                                    onSetTyping(conversation, false)
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondary)
                        .testTag("chat_send_button")
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSecondary
                        )
                    } else {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send message",
                            tint = MaterialTheme.colorScheme.onSecondary
                        )
                    }
                }
            }
        }
    }

    selectedMessageForActions?.let { msg ->
        val isMine = msg.senderUid == me.userId
        AlertDialog(
            onDismissRequest = { selectedMessageForActions = null },
            title = { Text("Message Options") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("👍", "❤️", "😂", "🔥", "🙏").forEach { emoji ->
                            TextButton(onClick = {
                                onToggleReaction(conversation.id, msg, emoji)
                                selectedMessageForActions = null
                            }) { Text(emoji, style = MaterialTheme.typography.titleLarge) }
                        }
                    }
                    TextButton(onClick = {
                        replyTarget = msg
                        selectedMessageForActions = null
                    }) { Text("Reply") }
                    if (isMine && !msg.deletedFlag && msg.messageType == MessageType.TEXT.name) {
                        TextButton(onClick = {
                            editingMessage = msg
                            composerText = msg.text
                            selectedMessageForActions = null
                        }) { Text("Edit message") }
                    }
                    if (isMine && !msg.deletedFlag) {
                        TextButton(onClick = {
                            onDeleteMessage(conversation.id, msg, true)
                            selectedMessageForActions = null
                        }) { Text("Delete for everyone", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = {
                        onDeleteMessage(conversation.id, msg, false)
                        selectedMessageForActions = null
                    }) { Text("Delete for me") }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedMessageForActions = null }) { Text("Close") }
            }
        )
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

    reportTarget?.let { (uid, username) ->
        ReportSheetDialog(
            targetLabel = "@$username",
            onDismiss = { reportTarget = null },
            onSubmit = { reason, details ->
                onReport("USER", uid, "@$username", reason, details)
                reportTarget = null
            }
        )
    }
}
