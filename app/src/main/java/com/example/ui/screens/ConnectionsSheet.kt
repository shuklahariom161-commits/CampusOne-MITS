package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountType
import com.example.data.BlockedUser
import com.example.data.CampusCrypto
import com.example.data.ConnectionPrivacy
import com.example.data.ConnectionRequest
import com.example.data.ConnectionStatus
import com.example.data.DirectoryProfile
import com.example.data.OnlineVisibility
import com.example.data.ProfileVisibility
import com.example.data.UserAccount
import com.example.data.UserConnections
import com.example.data.VerificationStatus
import com.example.ui.components.CampusAvatar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.components.ReportSheetDialog
import com.example.ui.components.RoleAndVerificationBadge
import com.example.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionsSheet(
    me: UserAccount,
    directoryState: UiState<List<DirectoryProfile>>,
    connectionsState: UiState<List<ConnectionRequest>>,
    userConnections: UserConnections?,
    blockedUsers: List<BlockedUser>,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onSendRequest: (DirectoryProfile) -> Unit,
    onRespondRequest: (ConnectionRequest, ConnectionStatus) -> Unit,
    onRemoveConnection: (String) -> Unit,
    onStartChat: (DirectoryProfile) -> Unit,
    onBlockUser: (uid: String, username: String) -> Unit,
    onReportUser: (uid: String, username: String, reason: String, details: String) -> Unit
) {
    val directory = (directoryState as? UiState.Success)?.data.orEmpty()
    val connections = (connectionsState as? UiState.Success)?.data.orEmpty()

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var discoverQuery by remember { mutableStateOf("") }
    var discoverRoleFilter by remember { mutableStateOf("ALL") }
    var connectionsQuery by remember { mutableStateOf("") }
    var connectionsRoleFilter by remember { mutableStateOf("ALL") }

    var inspectedProfile by remember { mutableStateOf<DirectoryProfile?>(null) }
    var reportTarget by remember { mutableStateOf<DirectoryProfile?>(null) }
    var confirmRemove by remember { mutableStateOf<Pair<String, String>?>(null) }
    var confirmBlock by remember { mutableStateOf<DirectoryProfile?>(null) }

    val blockedIds = remember(blockedUsers) { blockedUsers.map { it.blockedUid }.toSet() }
    val acceptedMap = remember(connections, me.userId) {
        connections.filter { it.status == ConnectionStatus.ACCEPTED.name }
            .associateBy { if (it.fromUid == me.userId) it.toUid else it.fromUid }
    }
    val connectedUidSet = remember(acceptedMap, userConnections) {
        (acceptedMap.keys + userConnections?.connectedUserIds.orEmpty()).toSet()
    }
    val incomingPending = remember(connections, me.userId, blockedIds) {
        connections.filter {
            it.status == ConnectionStatus.PENDING.name &&
                it.toUid == me.userId &&
                it.fromUid !in blockedIds
        }
    }
    val outgoingPending = remember(connections, me.userId, blockedIds) {
        connections.filter {
            it.status == ConnectionStatus.PENDING.name &&
                it.fromUid == me.userId &&
                it.toUid !in blockedIds
        }
    }

    val filteredDirectory = remember(directory, discoverQuery, discoverRoleFilter, blockedIds, me, connectedUidSet) {
        val q = discoverQuery.trim()
        val enrollmentHash = if (q.length >= 3) CampusCrypto.enrollmentLookupHash(me.collegeId, q) else ""
        val emailHash = if (q.contains("@") && q.length >= 5) CampusCrypto.emailLookupHash(me.collegeId, q) else ""

        directory.filter { p ->
            val isSameCollege = p.collegeId == me.collegeId
            val isBlocked = p.userId in blockedIds
            val allowBlockedInSearch = !isBlocked || q.isNotBlank()
            val visibleByPrivacy = p.profileVisibility != ProfileVisibility.PRIVATE.name || p.userId in connectedUidSet
            val matchesRole = discoverRoleFilter == "ALL" || p.accountType == discoverRoleFilter
            val matchesQuery = q.isBlank() ||
                p.username.contains(q, ignoreCase = true) ||
                p.branch.contains(q, ignoreCase = true) ||
                p.department.contains(q, ignoreCase = true) ||
                (p.showRealName && p.visibleName.contains(q, ignoreCase = true)) ||
                (enrollmentHash.isNotEmpty() && p.enrollmentLookupHash == enrollmentHash) ||
                (emailHash.isNotEmpty() && p.emailLookupHash == emailHash)

            p.userId != me.userId &&
                isSameCollege &&
                allowBlockedInSearch &&
                visibleByPrivacy &&
                matchesRole &&
                matchesQuery
        }
    }

    val connectedProfiles = remember(directory, connectedUidSet, blockedIds, connectionsQuery, connectionsRoleFilter) {
        val q = connectionsQuery.trim()
        directory.filter { p ->
            p.userId in connectedUidSet &&
                p.userId !in blockedIds &&
                (connectionsRoleFilter == "ALL" || p.accountType == connectionsRoleFilter) &&
                (q.isBlank() ||
                    p.username.contains(q, ignoreCase = true) ||
                    p.branch.contains(q, ignoreCase = true) ||
                    p.department.contains(q, ignoreCase = true) ||
                    (p.showRealName && p.visibleName.contains(q, ignoreCase = true)))
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BackHandler(onBack = onDismiss)

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Find Connections", style = MaterialTheme.typography.titleLarge)
                            Text(
                                me.collegeName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_connections_screen_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Chat")
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxSize()
                        .imePadding()
                ) {
                    TabRow(selectedTabIndex = selectedTab) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Find") },
                            modifier = Modifier.testTag("connections_tab_find")
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Connections (${connectedUidSet.count { it !in blockedIds }})") },
                            modifier = Modifier.testTag("connections_tab_connected")
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = { Text("Requests (${incomingPending.size + outgoingPending.size})") },
                            modifier = Modifier.testTag("connections_tab_requests")
                        )
                    }

                    AnimatedContent(
                        targetState = selectedTab,
                        label = "connections_tab_transition",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) { tab ->
                        when (tab) {
                            0 -> FindConnectionsTab(
                                me = me,
                                directoryState = directoryState,
                                filteredDirectory = filteredDirectory,
                                searchQuery = discoverQuery,
                                onSearchQueryChange = { discoverQuery = it },
                                roleFilter = discoverRoleFilter,
                                onRoleFilterChange = { discoverRoleFilter = it },
                                blockedIds = blockedIds,
                                connectedUidSet = connectedUidSet,
                                incomingPending = incomingPending,
                                outgoingPending = outgoingPending,
                                onInspect = { inspectedProfile = it },
                                onSendRequest = onSendRequest,
                                onRespondRequest = onRespondRequest,
                                onStartChat = onStartChat
                            )

                            1 -> AcceptedConnectionsTab(
                                connectionsState = connectionsState,
                                connectedProfiles = connectedProfiles,
                                acceptedMap = acceptedMap,
                                me = me,
                                searchQuery = connectionsQuery,
                                onSearchQueryChange = { connectionsQuery = it },
                                roleFilter = connectionsRoleFilter,
                                onRoleFilterChange = { connectionsRoleFilter = it },
                                onInspect = { inspectedProfile = it },
                                onStartChat = onStartChat,
                                onConfirmRemove = { reqId, username -> confirmRemove = reqId to username },
                                onConfirmBlock = { confirmBlock = it },
                                onGoDiscover = { selectedTab = 0 }
                            )

                            else -> RequestsTab(
                                connectionsState = connectionsState,
                                directory = directory,
                                incomingPending = incomingPending,
                                outgoingPending = outgoingPending,
                                onRespondRequest = onRespondRequest,
                                onInspect = { inspectedProfile = it }
                            )
                        }
                    }
                }
            }
        }
    }

    inspectedProfile?.let { profile ->
        val isBlocked = profile.userId in blockedIds
        val isConnected = profile.userId in connectedUidSet
        val incoming = incomingPending.firstOrNull { it.fromUid == profile.userId }
        val outgoing = outgoingPending.firstOrNull { it.toUid == profile.userId }
        val canConnect = profile.connectionPrivacy != ConnectionPrivacy.NOBODY.name &&
            (profile.connectionPrivacy != ConnectionPrivacy.SAME_BRANCH.name || profile.branch == me.branch)

        AlertDialog(
            onDismissRequest = { inspectedProfile = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CampusAvatar(
                        username = profile.username,
                        avatarBase64 = profile.avatarBase64,
                        isFaculty = profile.accountType == AccountType.FACULTY.name
                    )
                    Column {
                        Text("@${profile.username}", style = MaterialTheme.typography.titleMedium)
                        profile.secondaryRealNameOrNull()?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RoleAndVerificationBadge(profile.accountType, profile.verificationStatus)
                    Text(
                        listOf(profile.department, profile.branch).filter { it.isNotBlank() }.distinct().joinToString(" • "),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (profile.bio.isNotBlank()) {
                        Text(profile.bio, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!isBlocked) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                            OutlinedButton(onClick = {
                                confirmBlock = profile
                                inspectedProfile = null
                            }) {
                                Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Block")
                            }
                            TextButton(onClick = {
                                reportTarget = profile
                                inspectedProfile = null
                            }) {
                                Text("Report")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                when {
                    isBlocked -> Text("Blocked", color = MaterialTheme.colorScheme.error)
                    isConnected -> Button(onClick = {
                        onStartChat(profile)
                        inspectedProfile = null
                    }) { Text("Message") }
                    incoming != null -> Button(onClick = {
                        onRespondRequest(incoming, ConnectionStatus.ACCEPTED)
                        inspectedProfile = null
                    }) { Text("Accept") }
                    outgoing != null -> OutlinedButton(onClick = {}, enabled = false) { Text("Request Sent") }
                    canConnect -> Button(onClick = {
                        onSendRequest(profile)
                        inspectedProfile = null
                    }) { Text("Connect") }
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedProfile = null }) { Text("Close") }
            }
        )
    }

    confirmRemove?.let { (reqId, username) ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove Connection?") },
            text = { Text("Remove @$username from your CampusOne connections?") },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveConnection(reqId)
                        confirmRemove = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_remove_connection_button")
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text("Cancel") }
            }
        )
    }

    confirmBlock?.let { profile ->
        AlertDialog(
            onDismissRequest = { confirmBlock = null },
            title = { Text("Block @${profile.username}?") },
            text = { Text("Blocking removes any active connection and prevents private messages or connection requests.") },
            confirmButton = {
                Button(
                    onClick = {
                        onBlockUser(profile.userId, profile.username)
                        confirmBlock = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_block_user_button")
                ) { Text("Block") }
            },
            dismissButton = {
                TextButton(onClick = { confirmBlock = null }) { Text("Cancel") }
            }
        )
    }

    reportTarget?.let { target ->
        ReportSheetDialog(
            targetLabel = "@${target.username}",
            onDismiss = { reportTarget = null },
            onSubmit = { reason, details ->
                onReportUser(target.userId, target.username, reason, details)
                reportTarget = null
            }
        )
    }
}

@Composable
private fun FindConnectionsTab(
    me: UserAccount,
    directoryState: UiState<List<DirectoryProfile>>,
    filteredDirectory: List<DirectoryProfile>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    roleFilter: String,
    onRoleFilterChange: (String) -> Unit,
    blockedIds: Set<String>,
    connectedUidSet: Set<String>,
    incomingPending: List<ConnectionRequest>,
    outgoingPending: List<ConnectionRequest>,
    onInspect: (DirectoryProfile) -> Unit,
    onSendRequest: (DirectoryProfile) -> Unit,
    onRespondRequest: (ConnectionRequest, ConnectionStatus) -> Unit,
    onStartChat: (DirectoryProfile) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text("Search username, name, enrollment no., or college email") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("connections_search_input")
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = roleFilter == "ALL",
                onClick = { onRoleFilterChange("ALL") },
                label = { Text("All") }
            )
            FilterChip(
                selected = roleFilter == AccountType.STUDENT.name,
                onClick = { onRoleFilterChange(AccountType.STUDENT.name) },
                label = { Text("Students") }
            )
            FilterChip(
                selected = roleFilter == AccountType.FACULTY.name,
                onClick = { onRoleFilterChange(AccountType.FACULTY.name) },
                label = { Text("Faculty") }
            )
        }
        Spacer(modifier = Modifier.height(10.dp))

        when (directoryState) {
            is UiState.Loading -> LoadingSkeletonList()
            is UiState.Error -> ErrorStateCard(directoryState.message)
            is UiState.Success -> {
                if (filteredDirectory.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Default.People,
                        title = "No campus matches",
                        subtitle = "Search by @username, permitted name, exact enrollment number, or exact college email within ${me.collegeName}."
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(filteredDirectory, key = { it.userId }) { profile ->
                            val isBlocked = profile.userId in blockedIds
                            val isConnected = profile.userId in connectedUidSet
                            val incoming = incomingPending.firstOrNull { it.fromUid == profile.userId }
                            val outgoing = outgoingPending.firstOrNull { it.toUid == profile.userId }
                            val canConnect = profile.connectionPrivacy != ConnectionPrivacy.NOBODY.name &&
                                (profile.connectionPrivacy != ConnectionPrivacy.SAME_BRANCH.name || profile.branch == me.branch)

                            DirectoryUserCard(
                                profile = profile,
                                isBlocked = isBlocked,
                                isConnected = isConnected,
                                isPendingIncoming = incoming != null,
                                isPendingOutgoing = outgoing != null,
                                canConnect = canConnect,
                                onCardClick = { onInspect(profile) },
                                onConnect = { onSendRequest(profile) },
                                onAccept = { incoming?.let { onRespondRequest(it, ConnectionStatus.ACCEPTED) } },
                                onIgnore = { incoming?.let { onRespondRequest(it, ConnectionStatus.IGNORED) } },
                                onChat = { onStartChat(profile) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AcceptedConnectionsTab(
    connectionsState: UiState<List<ConnectionRequest>>,
    connectedProfiles: List<DirectoryProfile>,
    acceptedMap: Map<String, ConnectionRequest>,
    me: UserAccount,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    roleFilter: String,
    onRoleFilterChange: (String) -> Unit,
    onInspect: (DirectoryProfile) -> Unit,
    onStartChat: (DirectoryProfile) -> Unit,
    onConfirmRemove: (reqId: String, username: String) -> Unit,
    onConfirmBlock: (DirectoryProfile) -> Unit,
    onGoDiscover: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text("Search your connections...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("accepted_connections_search_input")
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = roleFilter == "ALL", onClick = { onRoleFilterChange("ALL") }, label = { Text("All") })
            FilterChip(selected = roleFilter == AccountType.STUDENT.name, onClick = { onRoleFilterChange(AccountType.STUDENT.name) }, label = { Text("Students") })
            FilterChip(selected = roleFilter == AccountType.FACULTY.name, onClick = { onRoleFilterChange(AccountType.FACULTY.name) }, label = { Text("Faculty") })
        }
        Spacer(modifier = Modifier.height(10.dp))

        when (connectionsState) {
            is UiState.Loading -> LoadingSkeletonList()
            is UiState.Error -> ErrorStateCard(connectionsState.message)
            is UiState.Success -> {
                if (connectedProfiles.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Default.People,
                        title = if (searchQuery.isBlank()) "No connections yet" else "No matching connections",
                        subtitle = "Find students and faculty in ${me.collegeName} to connect and message privately.",
                        actionLabel = "Find Connections",
                        onAction = onGoDiscover
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(connectedProfiles, key = { it.userId }) { profile ->
                            val reqId = acceptedMap[profile.userId]?.id
                                ?: CampusCrypto.deterministicPairId("conn", me.userId, profile.userId)
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onInspect(profile) }
                                    .testTag("connected_user_${profile.username}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CampusAvatar(
                                            username = profile.username,
                                            avatarBase64 = profile.avatarBase64,
                                            showOnlineDot = profile.isVisibleOnline(isConnectedToViewer = true),
                                            isFaculty = profile.accountType == AccountType.FACULTY.name
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("@${profile.username}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            profile.secondaryRealNameOrNull()?.let {
                                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Spacer(modifier = Modifier.height(3.dp))
                                            RoleAndVerificationBadge(profile.accountType, profile.verificationStatus)
                                            val deptBranch = listOf(profile.department, profile.branch)
                                                .filter { it.isNotBlank() }.distinct().joinToString(" • ")
                                            if (deptBranch.isNotBlank()) {
                                                Text(
                                                    deptBranch,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { onStartChat(profile) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("message_connection_${profile.username}")
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Message")
                                        }
                                        OutlinedButton(
                                            onClick = { onConfirmRemove(reqId, profile.username) },
                                            modifier = Modifier.testTag("remove_connection_${profile.username}")
                                        ) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Remove")
                                        }
                                        OutlinedButton(
                                            onClick = { onConfirmBlock(profile) },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                            modifier = Modifier.testTag("block_connection_${profile.username}")
                                        ) {
                                            Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Block")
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

@Composable
private fun RequestsTab(
    connectionsState: UiState<List<ConnectionRequest>>,
    directory: List<DirectoryProfile>,
    incomingPending: List<ConnectionRequest>,
    outgoingPending: List<ConnectionRequest>,
    onRespondRequest: (ConnectionRequest, ConnectionStatus) -> Unit,
    onInspect: (DirectoryProfile) -> Unit
) {
    when (connectionsState) {
        is UiState.Loading -> LoadingSkeletonList(modifier = Modifier.padding(16.dp))
        is UiState.Error -> ErrorStateCard(connectionsState.message)
        is UiState.Success -> {
            if (incomingPending.isEmpty() && outgoingPending.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Default.PersonAdd,
                    title = "No pending requests",
                    subtitle = "Incoming and sent campus connection requests appear here."
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (incomingPending.isNotEmpty()) {
                        item { Text("Received Requests", style = MaterialTheme.typography.titleSmall) }
                        items(incomingPending, key = { it.id }) { req ->
                            val senderProfile = directory.firstOrNull { it.userId == req.fromUid }
                            val deptBranch = listOf(
                                senderProfile?.department ?: req.fromDepartment,
                                senderProfile?.branch ?: req.fromBranch
                            ).filter { it.isNotBlank() }.distinct().joinToString(" • ")

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = senderProfile != null) {
                                        senderProfile?.let(onInspect)
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CampusAvatar(
                                            username = req.fromUsername,
                                            avatarBase64 = senderProfile?.avatarBase64,
                                            isFaculty = req.fromAccountType == AccountType.FACULTY.name
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("@${req.fromUsername}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            senderProfile?.secondaryRealNameOrNull()?.let {
                                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Spacer(modifier = Modifier.height(3.dp))
                                            RoleAndVerificationBadge(
                                                req.fromAccountType,
                                                senderProfile?.verificationStatus ?: VerificationStatus.VERIFIED.name
                                            )
                                            if (deptBranch.isNotBlank()) {
                                                Text(
                                                    deptBranch,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            onClick = { onRespondRequest(req, ConnectionStatus.ACCEPTED) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("accept_connection_${req.id}")
                                        ) {
                                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Accept")
                                        }
                                        OutlinedButton(
                                            onClick = { onRespondRequest(req, ConnectionStatus.IGNORED) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("ignore_connection_${req.id}")
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Ignore")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (outgoingPending.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Sent Requests", style = MaterialTheme.typography.titleSmall)
                        }
                        items(outgoingPending, key = { it.id }) { req ->
                            val targetProfile = directory.firstOrNull { it.userId == req.toUid }
                            val deptBranch = listOf(
                                targetProfile?.department ?: req.toDepartment,
                                targetProfile?.branch ?: req.toBranch
                            ).filter { it.isNotBlank() }.distinct().joinToString(" • ")

                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CampusAvatar(
                                        username = req.toUsername,
                                        avatarBase64 = targetProfile?.avatarBase64,
                                        isFaculty = req.toAccountType == AccountType.FACULTY.name
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("@${req.toUsername}", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            if (deptBranch.isNotBlank()) "Request Sent • $deptBranch" else "Request Sent",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(
                                        onClick = { onRespondRequest(req, ConnectionStatus.CANCELLED) },
                                        modifier = Modifier.testTag("cancel_sent_${req.id}")
                                    ) {
                                        Text("Cancel")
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

@Composable
private fun DirectoryUserCard(
    profile: DirectoryProfile,
    isBlocked: Boolean,
    isConnected: Boolean,
    isPendingIncoming: Boolean,
    isPendingOutgoing: Boolean,
    canConnect: Boolean,
    onCardClick: () -> Unit,
    onConnect: () -> Unit,
    onAccept: () -> Unit,
    onIgnore: () -> Unit,
    onChat: () -> Unit
) {
    val deptBranch = remember(profile.department, profile.branch) {
        listOf(profile.department, profile.branch).filter { it.isNotBlank() }.distinct().joinToString(" • ")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCardClick)
            .testTag("directory_user_${profile.username}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CampusAvatar(
                    username = profile.username,
                    avatarBase64 = profile.avatarBase64,
                    isFaculty = profile.accountType == AccountType.FACULTY.name
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "@${profile.username}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    profile.secondaryRealNameOrNull()?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    RoleAndVerificationBadge(profile.accountType, profile.verificationStatus)
                    if (deptBranch.isNotBlank()) {
                        Text(
                            text = deptBranch,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                when {
                    isBlocked -> OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.testTag("blocked_button_${profile.username}")
                    ) {
                        Text("Blocked")
                    }
                    isConnected -> FilledTonalButton(
                        onClick = onChat,
                        modifier = Modifier.testTag("message_button_${profile.username}")
                    ) {
                        Text("Message")
                    }
                    isPendingOutgoing -> OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.testTag("request_sent_button_${profile.username}")
                    ) {
                        Icon(Icons.Default.HourglassTop, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Request Sent")
                    }
                    !isPendingIncoming && canConnect -> Button(
                        onClick = onConnect,
                        modifier = Modifier.testTag("connect_button_${profile.username}")
                    ) {
                        Text("Connect")
                    }
                    !isPendingIncoming -> Text(
                        "Private",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isPendingIncoming && !isBlocked && !isConnected) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onAccept,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("directory_accept_${profile.username}")
                    ) {
                        Text("Accept")
                    }
                    OutlinedButton(
                        onClick = onIgnore,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("directory_ignore_${profile.username}")
                    ) {
                        Text("Ignore")
                    }
                }
            }
        }
    }
}
