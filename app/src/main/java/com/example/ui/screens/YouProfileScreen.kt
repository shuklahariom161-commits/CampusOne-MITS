package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AccountType
import com.example.data.BlockedUser
import com.example.data.ConnectionPrivacy
import com.example.data.LinkedDevice
import com.example.data.MediaUtils
import com.example.data.OnlineVisibility
import com.example.data.ProfileVisibility
import com.example.data.StatusAudience
import com.example.data.UserAccount
import com.example.data.safeEnumValue
import com.example.ui.components.CampusAvatar
import com.example.ui.components.CampusBrandGradient
import com.example.ui.components.RoleAndVerificationBadge
import com.example.ui.components.formatDateTime
import com.example.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouProfileScreen(
    me: UserAccount,
    blockedUsers: List<BlockedUser>,
    devicesState: UiState<List<LinkedDevice>>,
    unreadNotificationCount: Int,
    isAdmin: Boolean,
    darkThemeOverride: Boolean?,
    onToggleTheme: (isCurrentlyDark: Boolean) -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onUpdateProfile: (username: String, bio: String, showRealName: Boolean, avatarBase64: String?) -> Unit,
    onSavePreferences: (
        onlineVisibility: OnlineVisibility,
        readReceiptsEnabled: Boolean,
        profileVisibility: ProfileVisibility,
        connectionPrivacy: ConnectionPrivacy,
        statusPrivacy: StatusAudience,
        notifyDm: Boolean,
        notifyGroups: Boolean,
        notifyStatuses: Boolean,
        notifyConnections: Boolean,
        notifyAnnouncements: Boolean,
        notifyPreviews: Boolean
    ) -> Unit,
    onUnblockUser: (String) -> Unit,
    onRevokeDevice: (String) -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isCurrentlyDark = darkThemeOverride ?: systemDark

    var showEditProfile by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showNotificationsPrefs by remember { mutableStateOf(false) }
    var showDevicesDialog by remember { mutableStateOf(false) }
    var showLegalDialog by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("You") },
                actions = {
                    IconButton(
                        onClick = { onToggleTheme(isCurrentlyDark) },
                        modifier = Modifier.testTag("theme_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isCurrentlyDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = "Toggle theme"
                        )
                    }
                    IconButton(
                        onClick = onOpenNotifications,
                        modifier = Modifier.testTag("you_notifications_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (unreadNotificationCount > 0) {
                                    Badge { Text("$unreadNotificationCount") }
                                }
                            }
                        ) {
                            Icon(Icons.Default.Notifications, contentDescription = "Open notifications")
                        }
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
                    .widthIn(max = 620.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Identity Hero Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CampusAvatar(
                                username = me.username,
                                avatarBase64 = me.avatarBase64,
                                size = 66.dp,
                                showOnlineDot = true,
                                isFaculty = me.accountType == AccountType.FACULTY.name
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "@${me.username}",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                if (me.showRealName && me.realName.isNotBlank()) {
                                    Text(
                                        text = me.realName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text(
                                        text = "Real name hidden (privacy default)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                RoleAndVerificationBadge(me.accountType, me.verificationStatus)
                            }
                        }

                        if (me.bio.isNotBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(text = me.bio, style = MaterialTheme.typography.bodyMedium)
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = me.collegeName,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                val academicLine = if (me.accountType == AccountType.FACULTY.name) {
                                    "${me.facultyDesignation.ifBlank { "Faculty" }} • ${me.department.ifBlank { me.branch }}"
                                } else {
                                    "${me.branch} • ${me.semester}"
                                }
                                Text(
                                    text = academicLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Verified ID: ${me.collegeEmail}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = { showEditProfile = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("edit_profile_button")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Edit Profile & Photo")
                        }
                    }
                }

                if (isAdmin) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenAdminPanel)
                            .testTag("open_admin_panel_card"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(CampusBrandGradient),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.AdminPanelSettings,
                                    contentDescription = null,
                                    tint = Color.White
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Admin & Campus Moderation", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Verify accounts, review safety reports, approve colleges, inspect audit logs",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                Text(
                    "Privacy, Devices & Alerts",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                SettingsActionRow(
                    icon = Icons.Default.Lock,
                    title = "Privacy & Blocked Users",
                    subtitle = "Online status, read receipts, who can connect, ${blockedUsers.size} blocked",
                    testTag = "open_privacy_settings",
                    onClick = { showPrivacyDialog = true }
                )
                SettingsActionRow(
                    icon = Icons.Default.NotificationsActive,
                    title = "Notification Preferences",
                    subtitle = "Control alerts for DMs, groups, statuses & official announcements",
                    testTag = "open_notification_prefs",
                    onClick = { showNotificationsPrefs = true }
                )
                SettingsActionRow(
                    icon = Icons.Default.Devices,
                    title = "Linked Devices",
                    subtitle = "View active CampusOne sessions and revoke device access",
                    testTag = "open_linked_devices",
                    onClick = { showDevicesDialog = true }
                )

                Text(
                    "Account & Safety",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                SettingsActionRow(
                    icon = Icons.Default.Key,
                    title = "Account Recovery",
                    subtitle = "Protected by Google Sign-In (${me.email})",
                    testTag = "open_recovery_info",
                    onClick = { showLegalDialog = "RECOVERY" }
                )
                SettingsActionRow(
                    icon = Icons.Default.PrivacyTip,
                    title = "Privacy Policy",
                    subtitle = "How CampusOne protects real names & enrollment IDs",
                    testTag = "open_privacy_policy",
                    onClick = { showLegalDialog = "PRIVACY" }
                )
                SettingsActionRow(
                    icon = Icons.Default.Gavel,
                    title = "Terms of Service",
                    subtitle = "Verified campus conduct & safety guidelines",
                    testTag = "open_terms",
                    onClick = { showLegalDialog = "TERMS" }
                )

                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sign Out")
                }

                TextButton(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("delete_account_button")
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Delete CampusOne Account")
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showEditProfile) {
        EditProfileDialog(
            me = me,
            onDismiss = { showEditProfile = false },
            onSave = { username, bio, showRealName, avatar ->
                onUpdateProfile(username, bio, showRealName, avatar)
                showEditProfile = false
            }
        )
    }

    if (showPrivacyDialog) {
        PrivacyAndBlockedDialog(
            me = me,
            blockedUsers = blockedUsers,
            onUnblock = onUnblockUser,
            onDismiss = { showPrivacyDialog = false },
            onSave = { onlineVis, readReceipts, profileVis, connPrivacy, statusAud ->
                onSavePreferences(
                    onlineVis, readReceipts, profileVis, connPrivacy, statusAud,
                    me.notifyDm, me.notifyGroups, me.notifyStatuses,
                    me.notifyConnections, me.notifyAnnouncements, me.notifyPreviews
                )
                showPrivacyDialog = false
            }
        )
    }

    if (showNotificationsPrefs) {
        NotificationPrefsDialog(
            me = me,
            onDismiss = { showNotificationsPrefs = false },
            onSave = { dm, groups, statuses, connections, announcements, previews ->
                onSavePreferences(
                    safeEnumValue(me.onlineVisibility, OnlineVisibility.EVERYONE),
                    me.readReceiptsEnabled,
                    safeEnumValue(me.profileVisibility, ProfileVisibility.CAMPUS),
                    safeEnumValue(me.connectionPrivacy, ConnectionPrivacy.EVERYONE),
                    safeEnumValue(me.statusPrivacy, StatusAudience.CONNECTIONS_AND_BRANCH),
                    dm, groups, statuses, connections, announcements, previews
                )
                showNotificationsPrefs = false
            }
        )
    }

    if (showDevicesDialog) {
        LinkedDevicesDialog(
            devicesState = devicesState,
            onRevoke = onRevokeDevice,
            onDismiss = { showDevicesDialog = false }
        )
    }

    showLegalDialog?.let { kind ->
        val (title, body) = when (kind) {
            "RECOVERY" -> "Account Recovery" to "Your CampusOne identity is linked to your Google Account (${me.email}) and institutional verification email (${me.collegeEmail}). Sign in with the same Google Account on any Android device to restore your chats, groups, and campus connections."
            "PRIVACY" -> "CampusOne Privacy Policy" to "CampusOne defaults to @username visibility. Your real name is hidden unless you toggle 'Show Real Name' in Edit Profile. Student enrollment numbers are hashed with SHA-256 for exact-match directory lookup and are never exposed on public profiles. Direct messages, statuses, and group membership are enforced via zero-trust Firestore security rules."
            else -> "CampusOne Terms of Service" to "CampusOne is exclusively for verified college students and faculty. Harassment, impersonation, spam, or posting unauthorized official announcements is prohibited and subject to moderation review and account suspension."
        }
        AlertDialog(
            onDismissRequest = { showLegalDialog = null },
            title = { Text(title) },
            text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(onClick = { showLegalDialog = null }) { Text("Close") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Account?") },
            text = {
                Text("This permanently removes your CampusOne profile, public directory listing, and linked device records, then signs you out.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_account_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EditProfileDialog(
    me: UserAccount,
    onDismiss: () -> Unit,
    onSave: (username: String, bio: String, showRealName: Boolean, avatarBase64: String?) -> Unit
) {
    val context = LocalContext.current
    var username by remember { mutableStateOf(me.username) }
    var bio by remember { mutableStateOf(me.bio) }
    var showRealName by remember { mutableStateOf(me.showRealName) }
    var avatarBase64 by remember { mutableStateOf(me.avatarBase64) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            MediaUtils.uriToCompressedBase64(context, uri)?.let { encoded ->
                avatarBase64 = encoded
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Profile") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CampusAvatar(
                        username = username,
                        avatarBase64 = avatarBase64,
                        size = 56.dp,
                        isFaculty = me.accountType == AccountType.FACULTY.name
                    )
                    Column {
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.testTag("pick_avatar_button")
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Choose Photo")
                        }
                        if (avatarBase64 != null) {
                            TextButton(onClick = { avatarBase64 = null }) {
                                Text("Remove Photo")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.filter { ch -> ch.isLetterOrDigit() || ch == '.' || ch == '_' }.take(30) },
                    label = { Text("Username") },
                    prefix = { Text("@") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(200) },
                    label = { Text("Bio") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Show Real Name", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Opt in to display '${me.realName}' beneath @$username",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = showRealName,
                        onCheckedChange = { showRealName = it },
                        modifier = Modifier.testTag("show_real_name_switch")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(username, bio, showRealName, avatarBase64) },
                enabled = username.length >= 3,
                modifier = Modifier.testTag("save_profile_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun PrivacyAndBlockedDialog(
    me: UserAccount,
    blockedUsers: List<BlockedUser>,
    onUnblock: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (OnlineVisibility, Boolean, ProfileVisibility, ConnectionPrivacy, StatusAudience) -> Unit
) {
    var onlineVis by remember { mutableStateOf(safeEnumValue(me.onlineVisibility, OnlineVisibility.EVERYONE)) }
    var readReceipts by remember { mutableStateOf(me.readReceiptsEnabled) }
    var profileVis by remember { mutableStateOf(safeEnumValue(me.profileVisibility, ProfileVisibility.CAMPUS)) }
    var connPrivacy by remember { mutableStateOf(safeEnumValue(me.connectionPrivacy, ConnectionPrivacy.EVERYONE)) }
    var statusAud by remember { mutableStateOf(safeEnumValue(me.statusPrivacy, StatusAudience.CONNECTIONS_AND_BRANCH)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Privacy & Blocked Users") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Online Visibility", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OnlineVisibility.entries.forEach { vis ->
                        FilterChip(
                            selected = onlineVis == vis,
                            onClick = { onlineVis = vis },
                            label = { Text(vis.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }

                Text("Profile Visibility", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProfileVisibility.entries.forEach { vis ->
                        FilterChip(
                            selected = profileVis == vis,
                            onClick = { profileVis = vis },
                            label = { Text(vis.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }

                Text("Who Can Send Connection Requests", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConnectionPrivacy.entries.forEach { cp ->
                        FilterChip(
                            selected = connPrivacy == cp,
                            onClick = { connPrivacy = cp },
                            label = { Text(cp.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }

                Text("Default Status Audience", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        StatusAudience.CONNECTIONS to "Connections",
                        StatusAudience.BRANCH to "Branch",
                        StatusAudience.CONNECTIONS_AND_BRANCH to "Both"
                    ).forEach { (aud, label) ->
                        FilterChip(
                            selected = statusAud == aud,
                            onClick = { statusAud = aud },
                            label = { Text(label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Read Receipts", style = MaterialTheme.typography.titleSmall)
                    Switch(checked = readReceipts, onCheckedChange = { readReceipts = it })
                }

                HorizontalDivider()
                Text("Blocked Users (${blockedUsers.size})", style = MaterialTheme.typography.labelLarge)
                if (blockedUsers.isEmpty()) {
                    Text(
                        "No blocked users.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    blockedUsers.forEach { blocked ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("@${blocked.blockedUsername}", style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { onUnblock(blocked.blockedUid) }) {
                                Text("Unblock")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(onlineVis, readReceipts, profileVis, connPrivacy, statusAud) },
                modifier = Modifier.testTag("save_privacy_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun NotificationPrefsDialog(
    me: UserAccount,
    onDismiss: () -> Unit,
    onSave: (Boolean, Boolean, Boolean, Boolean, Boolean, Boolean) -> Unit
) {
    var dm by remember { mutableStateOf(me.notifyDm) }
    var groups by remember { mutableStateOf(me.notifyGroups) }
    var statuses by remember { mutableStateOf(me.notifyStatuses) }
    var connections by remember { mutableStateOf(me.notifyConnections) }
    var announcements by remember { mutableStateOf(me.notifyAnnouncements) }
    var previews by remember { mutableStateOf(me.notifyPreviews) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Notification Preferences") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleRow("Direct Messages", dm) { dm = it }
                ToggleRow("Group Messages", groups) { groups = it }
                ToggleRow("Status Updates", statuses) { statuses = it }
                ToggleRow("Connection Requests", connections) { connections = it }
                ToggleRow("Official Announcements", announcements) { announcements = it }
                ToggleRow("Show Message Previews", previews) { previews = it }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(dm, groups, statuses, connections, announcements, previews) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LinkedDevicesDialog(
    devicesState: UiState<List<LinkedDevice>>,
    onRevoke: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val devices = (devicesState as? UiState.Success)?.data.orEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Linked Devices") },
        text = {
            if (devices.isEmpty()) {
                Text("No active device sessions registered.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    devices.forEach { device ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(device.deviceName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${device.platform} • ${formatDateTime(device.lastActiveAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { onRevoke(device.id) }) {
                                    Text("Revoke", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        }
    )
}
