package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AppNotification
import com.example.data.AuditLog
import com.example.data.CollegeInfo
import com.example.data.ModerationReport
import com.example.data.ReportStatus
import com.example.data.UserAccount
import com.example.data.VerificationStatus
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.components.RoleAndVerificationBadge
import com.example.ui.components.formatDateTime
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.CampusCyan
import com.example.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsSheet(
    notificationsState: UiState<List<AppNotification>>,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: (List<AppNotification>) -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BackHandler(onBack = onDismiss)
        val notifications = (notificationsState as? UiState.Success)?.data.orEmpty()
        val unreadCount = notifications.count { !it.readFlag }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Notifications") },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_notifications_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close notifications")
                        }
                    },
                    actions = {
                        if (unreadCount > 0) {
                            TextButton(
                                onClick = { onMarkAllRead(notifications) },
                                modifier = Modifier.testTag("mark_all_read_button")
                            ) {
                                Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Mark all read")
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            when (notificationsState) {
                is UiState.Loading -> LoadingSkeletonList(modifier = Modifier.padding(innerPadding))
                is UiState.Error -> ErrorStateCard(
                    message = notificationsState.message,
                    modifier = Modifier.padding(innerPadding)
                )
                is UiState.Success -> {
                    if (notifications.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Default.NotificationsNone,
                            title = "All caught up",
                            subtitle = "Connection requests, announcements, and mentions appear here.",
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(notifications, key = { it.id }) { item ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { if (!item.readFlag) onMarkRead(item.id) }
                                        .testTag("notification_item_${item.id}"),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (item.readFlag) {
                                            MaterialTheme.colorScheme.surface
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                        }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.secondaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Notifications,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = item.title.ifBlank { "CampusOne Alert" },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = if (item.readFlag) FontWeight.Medium else FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = formatRelativeTime(item.createdAt),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = item.body,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (!item.readFlag) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .padding(top = 4.dp)
                                                    .size(9.dp)
                                                    .clip(CircleShape)
                                                    .background(CampusCyan)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminModerationSheet(
    usersState: UiState<List<UserAccount>>,
    reportsState: UiState<List<ModerationReport>>,
    collegesState: UiState<List<CollegeInfo>>,
    auditLogsState: UiState<List<AuditLog>>,
    onVerifyUser: (targetUid: String, status: VerificationStatus, suspended: Boolean) -> Unit,
    onResolveReport: (reportId: String, status: ReportStatus) -> Unit,
    onAddCollege: (name: String, shortName: String, domain: String, branch: String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)
        var selectedTab by remember { mutableIntStateOf(0) }
        var showAddCollegeDialog by remember { mutableStateOf(false) }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.AdminPanelSettings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Campus Admin & Safety")
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_admin_panel_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close admin panel")
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Users") },
                        icon = { Icon(Icons.Default.VerifiedUser, contentDescription = null) },
                        modifier = Modifier.testTag("admin_tab_users")
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Reports") },
                        icon = { Icon(Icons.Default.Flag, contentDescription = null) },
                        modifier = Modifier.testTag("admin_tab_reports")
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Colleges") },
                        icon = { Icon(Icons.Default.School, contentDescription = null) },
                        modifier = Modifier.testTag("admin_tab_colleges")
                    )
                    Tab(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        text = { Text("Audit") },
                        icon = { Icon(Icons.Default.History, contentDescription = null) },
                        modifier = Modifier.testTag("admin_tab_audit")
                    )
                }

                when (selectedTab) {
                    0 -> AdminUsersTab(usersState, onVerifyUser)
                    1 -> AdminReportsTab(reportsState, onResolveReport)
                    2 -> AdminCollegesTab(collegesState, onOpenAdd = { showAddCollegeDialog = true })
                    3 -> AdminAuditTab(auditLogsState)
                }
            }
        }

        if (showAddCollegeDialog) {
            AddCollegeDialog(
                onDismiss = { showAddCollegeDialog = false },
                onSubmit = { name, shortName, domain, branch ->
                    onAddCollege(name, shortName, domain, branch)
                    showAddCollegeDialog = false
                }
            )
        }
    }
}

@Composable
private fun AdminUsersTab(
    usersState: UiState<List<UserAccount>>,
    onVerifyUser: (String, VerificationStatus, Boolean) -> Unit
) {
    when (usersState) {
        is UiState.Loading -> LoadingSkeletonList()
        is UiState.Error -> ErrorStateCard(usersState.message)
        is UiState.Success -> {
            val users = usersState.data
            if (users.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Default.VerifiedUser,
                    title = "No campus accounts yet",
                    subtitle = "Newly registered students and faculty will appear here."
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(users, key = { it.userId.ifBlank { it.id } }) { user ->
                        val uid = user.userId.ifBlank { user.id }
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("@${user.username}", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${user.realName} • ${user.collegeEmail}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    RoleAndVerificationBadge(user.accountType, user.verificationStatus)
                                }

                                Text(
                                    text = "${user.collegeName} • ${user.branch} • Status: ${user.verificationStatus}" +
                                        if (user.accountSuspended) " (SUSPENDED)" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (user.accountSuspended) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onVerifyUser(uid, VerificationStatus.ADMIN_VERIFIED, false) },
                                        modifier = Modifier.testTag("admin_verify_$uid")
                                    ) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Verify")
                                    }
                                    if (user.accountSuspended) {
                                        OutlinedButton(
                                            onClick = { onVerifyUser(uid, VerificationStatus.ADMIN_VERIFIED, false) }
                                        ) {
                                            Text("Reactivate")
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = { onVerifyUser(uid, VerificationStatus.REJECTED, true) },
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error
                                            ),
                                            modifier = Modifier.testTag("admin_suspend_$uid")
                                        ) {
                                            Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Suspend")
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
private fun AdminReportsTab(
    reportsState: UiState<List<ModerationReport>>,
    onResolveReport: (String, ReportStatus) -> Unit
) {
    when (reportsState) {
        is UiState.Loading -> LoadingSkeletonList()
        is UiState.Error -> ErrorStateCard(reportsState.message)
        is UiState.Success -> {
            val reports = reportsState.data
            if (reports.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Default.Flag,
                    title = "No safety reports",
                    subtitle = "Submitted user, group, and message moderation reports appear here."
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(reports, key = { it.id }) { report ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "${report.targetType}: ${report.targetLabel}",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = report.status,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(
                                    "Reason: ${report.reason}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (report.details.isNotBlank()) {
                                    Text(
                                        report.details,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    "Reported by @${report.reporterUsername} • ${formatDateTime(report.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (report.status == ReportStatus.OPEN.name) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { onResolveReport(report.id, ReportStatus.REVIEWED) },
                                            modifier = Modifier.testTag("review_report_${report.id}")
                                        ) {
                                            Text("Mark Reviewed")
                                        }
                                        OutlinedButton(
                                            onClick = { onResolveReport(report.id, ReportStatus.DISMISSED) }
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Dismiss")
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
private fun AdminCollegesTab(
    collegesState: UiState<List<CollegeInfo>>,
    onOpenAdd: () -> Unit
) {
    val colleges = (collegesState as? UiState.Success)?.data.orEmpty()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(
            onClick = onOpenAdd,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_college_button")
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Approve New College Domain")
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(colleges, key = { it.id }) { college ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("${college.shortName} — ${college.name}", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Domains: ${college.domains.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "Branches: ${college.branches.joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminAuditTab(auditLogsState: UiState<List<AuditLog>>) {
    when (auditLogsState) {
        is UiState.Loading -> LoadingSkeletonList()
        is UiState.Error -> ErrorStateCard(auditLogsState.message)
        is UiState.Success -> {
            val logs = auditLogsState.data
            if (logs.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Default.History,
                    title = "No audit logs yet",
                    subtitle = "Administrative verifications, suspensions, and college approvals are recorded here."
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(logs, key = { it.id }) { log ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(log.action, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        formatDateTime(log.createdAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(log.details, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "By ${log.adminEmail} • Target ${log.targetId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddCollegeDialog(
    onDismiss: () -> Unit,
    onSubmit: (name: String, shortName: String, domain: String, branch: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var shortName by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }
    var branch by remember { mutableStateOf("Computer Science") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Approved College") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(100) },
                    label = { Text("College Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = shortName,
                    onValueChange = { shortName = it.uppercase().take(16) },
                    label = { Text("Short Code (e.g. IITD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = domain,
                    onValueChange = { domain = it.trim().lowercase().take(60) },
                    label = { Text("Email Domain (e.g. iitd.ac.in)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = branch,
                    onValueChange = { branch = it.take(60) },
                    label = { Text("Primary Branch") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(name, shortName, domain, branch) },
                enabled = name.isNotBlank() && shortName.isNotBlank() && domain.contains(".")
            ) {
                Text("Approve College")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
