package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.ui.components.CampusAvatar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ReportSheetDialog
import com.example.ui.components.RoleAndVerificationBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionsSheet(
    me: UserAccount,
    directory: List<DirectoryProfile>,
    connections: List<ConnectionRequest>,
    blockedUsers: List<BlockedUser>,
    onDismiss: () -> Unit,
    onSendRequest: (DirectoryProfile) -> Unit,
    onRespondRequest: (ConnectionRequest, ConnectionStatus) -> Unit,
    onRemoveConnection: (String) -> Unit,
    onStartChat: (DirectoryProfile) -> Unit,
    onBlockUser: (uid: String, username: String) -> Unit,
    onReportUser: (uid: String, username: String, reason: String, details: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var roleFilter by remember { mutableStateOf("ALL") }
    var inspectedProfile by remember { mutableStateOf<DirectoryProfile?>(null) }
    var reportTarget by remember { mutableStateOf<DirectoryProfile?>(null) }

    val blockedIds = remember(blockedUsers) { blockedUsers.map { it.blockedUid }.toSet() }
    val acceptedMap = remember(connections, me.userId) {
        connections.filter { it.status == ConnectionStatus.ACCEPTED.name }
            .associateBy { if (it.fromUid == me.userId) it.toUid else it.fromUid }
    }
    val incomingPending = remember(connections, me.userId) {
        connections.filter { it.status == ConnectionStatus.PENDING.name && it.toUid == me.userId && it.fromUid !in blockedIds }
    }
    val outgoingPending = remember(connections, me.userId) {
        connections.filter { it.status == ConnectionStatus.PENDING.name && it.fromUid == me.userId }
    }

    val filteredDirectory = remember(directory, searchQuery, roleFilter, blockedIds, me, acceptedMap) {
        val q = searchQuery.trim()
        val enrollmentHash = if (q.length >= 4) CampusCrypto.enrollmentLookupHash(me.collegeId, q) else ""
        directory.filter { p ->
            p.userId != me.userId &&
                p.userId !in blockedIds &&
                (p.profileVisibility != ProfileVisibility.PRIVATE.name || p.userId in acceptedMap) &&
                (roleFilter == "ALL" || p.accountType == roleFilter) &&
                (q.isBlank() ||
                    p.username.contains(q, ignoreCase = true) ||
                    p.branch.contains(q, ignoreCase = true) ||
                    p.department.contains(q, ignoreCase = true) ||
                    (p.showRealName && p.visibleName.contains(q, ignoreCase = true)) ||
                    (enrollmentHash.isNotEmpty() && p.enrollmentLookupHash == enrollmentHash))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 420.dp, max = 660.dp)
                .padding(horizontal = 16.dp)
        ) {
            Text("Campus Connections", style = MaterialTheme.typography.headlineSmall)
            Text(
                "${me.collegeName} directory",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Discover") })
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Connected (${acceptedMap.size})") }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Requests (${incomingPending.size + outgoingPending.size})") }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (selectedTab) {
                0 -> {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search @username, branch, dept, or enrollment no.") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connections_search_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = roleFilter == "ALL",
                            onClick = { roleFilter = "ALL" },
                            label = { Text("All") }
                        )
                        FilterChip(
                            selected = roleFilter == AccountType.STUDENT.name,
                            onClick = { roleFilter = AccountType.STUDENT.name },
                            label = { Text("Students") }
                        )
                        FilterChip(
                            selected = roleFilter == AccountType.FACULTY.name,
                            onClick = { roleFilter = AccountType.FACULTY.name },
                            label = { Text("Faculty") }
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    if (filteredDirectory.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Default.People,
                            title = "No campus matches",
                            subtitle = "Try searching by @username, branch, department, or exact enrollment number."
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(filteredDirectory, key = { it.userId }) { profile ->
                                val accepted = acceptedMap[profile.userId]
                                val incoming = incomingPending.firstOrNull { it.fromUid == profile.userId }
                                val outgoing = outgoingPending.firstOrNull { it.toUid == profile.userId }
                                val canConnect = profile.connectionPrivacy != ConnectionPrivacy.NOBODY.name &&
                                    (profile.connectionPrivacy != ConnectionPrivacy.SAME_BRANCH.name || profile.branch == me.branch)

                                DirectoryUserCard(
                                    profile = profile,
                                    isConnected = accepted != null,
                                    isPendingIncoming = incoming != null,
                                    isPendingOutgoing = outgoing != null,
                                    canConnect = canConnect,
                                    onCardClick = { inspectedProfile = profile },
                                    onConnect = { onSendRequest(profile) },
                                    onAccept = { incoming?.let { onRespondRequest(it, ConnectionStatus.ACCEPTED) } },
                                    onCancel = { outgoing?.let { onRespondRequest(it, ConnectionStatus.CANCELLED) } },
                                    onChat = { onStartChat(profile) }
                                )
                            }
                            item { Spacer(modifier = Modifier.height(24.dp)) }
                        }
                    }
                }

                1 -> {
                    val connectedProfiles = acceptedMap.keys.mapNotNull { uid ->
                        directory.firstOrNull { it.userId == uid }
                    }.filter { it.userId !in blockedIds }

                    if (connectedProfiles.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Default.People,
                            title = "No connections yet",
                            subtitle = "Discover classmates and faculty in your college to connect and message privately."
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(connectedProfiles, key = { it.userId }) { profile ->
                                val req = acceptedMap[profile.userId]
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { inspectedProfile = profile }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CampusAvatar(
                                            username = profile.username,
                                            avatarBase64 = profile.avatarBase64,
                                            showOnlineDot = profile.onlineNow && profile.onlineVisibility == OnlineVisibility.EVERYONE.name,
                                            isFaculty = profile.accountType == AccountType.FACULTY.name
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("@${profile.username}", style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${profile.branch} • ${profile.collegeName}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { onStartChat(profile) }) {
                                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Message")
                                        }
                                        if (req != null) {
                                            IconButton(onClick = { onRemoveConnection(req.id) }) {
                                                Icon(Icons.Default.Close, contentDescription = "Remove connection")
                                            }
                                        }
                                    }
                                }
                            }
                            item { Spacer(modifier = Modifier.height(24.dp)) }
                        }
                    }
                }

                2 -> {
                    if (incomingPending.isEmpty() && outgoingPending.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Default.PersonAdd,
                            title = "No pending requests",
                            subtitle = "Incoming and sent campus connection requests appear here."
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (incomingPending.isNotEmpty()) {
                                item { Text("Incoming Requests", style = MaterialTheme.typography.titleSmall) }
                                items(incomingPending, key = { it.id }) { req ->
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CampusAvatar(
                                                username = req.fromUsername,
                                                isFaculty = req.fromAccountType == AccountType.FACULTY.name
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("@${req.fromUsername}", style = MaterialTheme.typography.titleSmall)
                                                Text(req.fromBranch, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            IconButton(
                                                onClick = { onRespondRequest(req, ConnectionStatus.ACCEPTED) },
                                                modifier = Modifier.testTag("accept_connection_${req.id}")
                                            ) {
                                                Icon(Icons.Default.Check, contentDescription = "Accept")
                                            }
                                            IconButton(
                                                onClick = { onRespondRequest(req, ConnectionStatus.REJECTED) },
                                                modifier = Modifier.testTag("reject_connection_${req.id}")
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Reject")
                                            }
                                        }
                                    }
                                }
                            }
                            if (outgoingPending.isNotEmpty()) {
                                item { Text("Sent Requests", style = MaterialTheme.typography.titleSmall) }
                                items(outgoingPending, key = { it.id }) { req ->
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CampusAvatar(username = req.toUsername)
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("@${req.toUsername}", style = MaterialTheme.typography.titleSmall)
                                                Text("Pending response", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            TextButton(onClick = { onRespondRequest(req, ConnectionStatus.CANCELLED) }) {
                                                Text("Cancel")
                                            }
                                        }
                                    }
                                }
                            }
                            item { Spacer(modifier = Modifier.height(24.dp)) }
                        }
                    }
                }
            }
        }
    }

    inspectedProfile?.let { profile ->
        val accepted = acceptedMap[profile.userId]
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
                    Text("${profile.branch} • ${profile.department}", style = MaterialTheme.typography.bodyMedium)
                    if (profile.bio.isNotBlank()) {
                        Text(profile.bio, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        OutlinedButton(onClick = {
                            onBlockUser(profile.userId, profile.username)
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
            },
            confirmButton = {
                if (accepted != null) {
                    Button(onClick = {
                        onStartChat(profile)
                        inspectedProfile = null
                    }) { Text("Message") }
                } else {
                    Button(onClick = {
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
private fun DirectoryUserCard(
    profile: DirectoryProfile,
    isConnected: Boolean,
    isPendingIncoming: Boolean,
    isPendingOutgoing: Boolean,
    canConnect: Boolean,
    onCardClick: () -> Unit,
    onConnect: () -> Unit,
    onAccept: () -> Unit,
    onCancel: () -> Unit,
    onChat: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCardClick)
            .testTag("directory_user_${profile.username}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(modifier = Modifier.height(3.dp))
                RoleAndVerificationBadge(profile.accountType, profile.verificationStatus)
                if (profile.branch.isNotBlank()) {
                    Text(
                        text = profile.branch,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            when {
                isConnected -> OutlinedButton(onClick = onChat) { Text("Chat") }
                isPendingIncoming -> Button(onClick = onAccept) { Text("Accept") }
                isPendingOutgoing -> TextButton(onClick = onCancel) { Text("Pending") }
                canConnect -> Button(onClick = onConnect) { Text("Connect") }
                else -> Text(
                    "Private",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
