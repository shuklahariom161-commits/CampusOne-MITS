package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AccountType
import com.example.data.CampusGroup
import com.example.data.ChatFileManager
import com.example.data.DirectoryProfile
import com.example.data.GroupJoinPolicy
import com.example.data.GroupPrivacy
import com.example.data.UserAccount
import com.example.ui.components.CampusAvatar
import com.example.ui.components.GroupAvatar
import com.example.ui.components.GroupAvatarCropDialog
import com.example.ui.components.GroupPhotoLightboxDialog
import java.io.File

@Composable
fun CreateGroupDialog(
    me: UserAccount,
    groupPhotoBusy: Boolean,
    onMediaError: (String) -> Unit,
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        description: String,
        category: String,
        branchRestriction: String,
        departmentRestriction: String,
        semesterRestriction: String,
        subject: String,
        privacy: GroupPrivacy,
        joinPolicy: GroupJoinPolicy,
        allowMembersEditInfo: Boolean,
        croppedPhotoFile: File?
    ) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Academic") }
    var branchRestriction by remember { mutableStateOf(me.branch) }
    var semesterRestriction by remember { mutableStateOf(me.semester) }
    var subject by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf(GroupPrivacy.PUBLIC) }
    var joinPolicy by remember { mutableStateOf(GroupJoinPolicy.OPEN) }
    var allowMembersEditInfo by remember { mutableStateOf(false) }

    var croppedAvatarFile by remember { mutableStateOf<File?>(null) }
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraCapture by remember { mutableStateOf<Pair<Uri, File>?>(null) }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                pendingCropUri = uri
            }
        }
    )

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { captured ->
            val capture = pendingCameraCapture
            pendingCameraCapture = null
            if (captured && capture != null) {
                pendingCropUri = capture.first
            } else {
                capture?.second?.let { runCatching { it.delete() } }
            }
        }
    )

    fun launchCamera() {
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

    AlertDialog(
        onDismissRequest = {
            if (!groupPhotoBusy) {
                croppedAvatarFile?.let { runCatching { it.delete() } }
                onDismiss()
            }
        },
        title = { Text("Create Campus Group") },
        text = {
            LazyColumn(
                modifier = Modifier.height(450.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GroupAvatar(
                            groupName = name.ifBlank { "New Group" },
                            localFile = croppedAvatarFile,
                            isPrivate = privacy == GroupPrivacy.PRIVATE,
                            size = 84.dp,
                            showEditBadge = true,
                            onClick = {
                                galleryPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("create_group_avatar_preview")
                        )
                        Text(
                            text = if (croppedAvatarFile != null) "Group DP ready • Tap to change" else "Add Group Profile Picture (optional)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    galleryPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.testTag("create_group_gallery_button")
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Gallery")
                            }
                            OutlinedButton(
                                onClick = { launchCamera() },
                                modifier = Modifier.testTag("create_group_camera_button")
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Camera")
                            }
                            if (croppedAvatarFile != null) {
                                IconButton(
                                    onClick = {
                                        croppedAvatarFile?.let { runCatching { it.delete() } }
                                        croppedAvatarFile = null
                                    },
                                    modifier = Modifier.size(48.dp).testTag("create_group_remove_photo_button")
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Remove selected group photo",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_group_desc_input")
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
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Members can edit group info & DP", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (allowMembersEditInfo) "All members can change name, bio & DP" else "Only Group Admins can change name, bio & DP",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = allowMembersEditInfo,
                                onCheckedChange = { allowMembersEditInfo = it },
                                modifier = Modifier.testTag("create_group_allow_members_edit_switch")
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val fileToUpload = croppedAvatarFile
                    croppedAvatarFile = null
                    onCreate(
                        name,
                        description,
                        category,
                        branchRestriction,
                        me.department,
                        semesterRestriction,
                        subject,
                        privacy,
                        joinPolicy,
                        allowMembersEditInfo,
                        fileToUpload
                    )
                },
                enabled = name.trim().length >= 2 && !groupPhotoBusy,
                modifier = Modifier.testTag("confirm_create_group_button")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    croppedAvatarFile?.let { runCatching { it.delete() } }
                    onDismiss()
                },
                modifier = Modifier.testTag("cancel_create_group_button")
            ) {
                Text("Cancel")
            }
        }
    )

    pendingCropUri?.let { cropSource ->
        GroupAvatarCropDialog(
            sourceUri = cropSource,
            onCancel = { pendingCropUri = null },
            onSaved = { nextCropped ->
                croppedAvatarFile?.let { old ->
                    if (old.absolutePath != nextCropped.absolutePath) {
                        runCatching { old.delete() }
                    }
                }
                croppedAvatarFile = nextCropped
                pendingCropUri = null
            },
            onError = { msg ->
                pendingCropUri = null
                onMediaError(msg)
            }
        )
    }
}

@Composable
fun GroupInfoDialog(
    me: UserAccount,
    group: CampusGroup,
    directory: List<DirectoryProfile>,
    groupPhotoBusy: Boolean,
    onUpdateGroupPhoto: (CampusGroup, File) -> Unit,
    onRemoveGroupPhoto: (CampusGroup) -> Unit,
    onUpdateGroupDetails: (CampusGroup, String, String, Boolean?, (Boolean) -> Unit) -> Unit,
    onReviewRequest: (CampusGroup, String, Boolean) -> Unit,
    onUpdateMembership: (CampusGroup, String, Boolean, Boolean) -> Unit,
    onMediaError: (String) -> Unit,
    onLeaveGroup: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isAdmin = group.isGroupAdmin(me.userId)
    val canEditInfo = group.canEditGroupInfo(me.userId)

    var editingInfo by remember(group.id) { mutableStateOf(false) }
    var draftName by remember(group.id, group.name) { mutableStateOf(group.name) }
    var draftDesc by remember(group.id, group.description) { mutableStateOf(group.description) }
    var showPhotoLightbox by remember { mutableStateOf(false) }
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraCapture by remember { mutableStateOf<Pair<Uri, File>?>(null) }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                pendingCropUri = uri
            }
        }
    )

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { captured ->
            val capture = pendingCameraCapture
            pendingCameraCapture = null
            if (captured && capture != null) {
                pendingCropUri = capture.first
            } else {
                capture?.second?.let { runCatching { it.delete() } }
            }
        }
    )

    fun launchCamera() {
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

    val creatorName = remember(group.creatorUid, directory, me.userId) {
        if (group.creatorUid == me.userId) me.username
        else directory.firstOrNull { it.userId == group.creatorUid }?.username ?: group.creatorUid.take(8)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxSize()
                ) {
                    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(48.dp).testTag("group_info_close_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close group info")
                            }
                            Text(
                                text = "Group Info",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.weight(1f).padding(start = 6.dp)
                            )
                            if (canEditInfo && !editingInfo) {
                                IconButton(
                                    onClick = {
                                        draftName = group.name
                                        draftDesc = group.description
                                        editingInfo = true
                                    },
                                    modifier = Modifier.size(48.dp).testTag("group_info_edit_button")
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit group name and description")
                                }
                            }
                        }
                    }

                    if (groupPhotoBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item { Spacer(modifier = Modifier.height(4.dp)) }

                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    GroupAvatar(
                                        groupName = group.name,
                                        photoUrl = group.photoUrl,
                                        photoBase64 = group.photoBase64,
                                        isPrivate = group.privacy == GroupPrivacy.PRIVATE.name,
                                        size = 96.dp,
                                        showEditBadge = canEditInfo,
                                        onClick = { showPhotoLightbox = true },
                                        modifier = Modifier.testTag("group_info_avatar")
                                    )

                                    if (canEditInfo) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedButton(
                                                enabled = !groupPhotoBusy,
                                                onClick = {
                                                    galleryPicker.launch(
                                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                    )
                                                },
                                                modifier = Modifier.testTag("group_info_gallery_button")
                                            ) {
                                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Gallery")
                                            }
                                            OutlinedButton(
                                                enabled = !groupPhotoBusy,
                                                onClick = { launchCamera() },
                                                modifier = Modifier.testTag("group_info_camera_button")
                                            ) {
                                                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Camera")
                                            }
                                            if (!group.photoUrl.isNullOrBlank()) {
                                                IconButton(
                                                    enabled = !groupPhotoBusy,
                                                    onClick = { onRemoveGroupPhoto(group) },
                                                    modifier = Modifier.size(48.dp).testTag("group_info_remove_photo_button")
                                                ) {
                                                    Icon(
                                                        Icons.Default.Delete,
                                                        contentDescription = "Remove group photo",
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Text(
                                                    "Only Group Admins can edit group DP & info",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }

                                    if (editingInfo) {
                                        OutlinedTextField(
                                            value = draftName,
                                            onValueChange = { draftName = it.take(80) },
                                            label = { Text("Group Name") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth().testTag("group_info_name_input")
                                        )
                                        OutlinedTextField(
                                            value = draftDesc,
                                            onValueChange = { draftDesc = it.take(400) },
                                            label = { Text("Group Description") },
                                            maxLines = 4,
                                            modifier = Modifier.fillMaxWidth().testTag("group_info_desc_input")
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { editingInfo = false },
                                                modifier = Modifier.weight(1f).testTag("group_info_cancel_edit_button")
                                            ) {
                                                Text("Cancel")
                                            }
                                            Button(
                                                enabled = draftName.trim().length >= 2,
                                                onClick = {
                                                    onUpdateGroupDetails(group, draftName, draftDesc, null) { saved ->
                                                        if (saved) editingInfo = false
                                                    }
                                                },
                                                modifier = Modifier.weight(1f).testTag("group_info_save_button")
                                            ) {
                                                Text("Save")
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = group.name,
                                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                group.category,
                                                group.branchRestriction.takeIf { it.isNotBlank() },
                                                "${group.memberCount} members",
                                                if (group.privacy == GroupPrivacy.PRIVATE.name) "Private" else "Public"
                                            ).joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                        if (group.description.isNotBlank()) {
                                            Text(
                                                text = group.description,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                        Text(
                                            text = "Created by @$creatorName",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            }
                        }

                        if (isAdmin) {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "Allow members to edit info & DP",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                if (group.allowMembersEditInfo) "All group members can change group DP, name & description"
                                                else "Restricted to Group Admins and Creator only",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Switch(
                                            checked = group.allowMembersEditInfo,
                                            onCheckedChange = { allowed ->
                                                onUpdateGroupDetails(group, group.name, group.description, allowed) {}
                                            },
                                            modifier = Modifier.testTag("group_allow_members_edit_switch")
                                        )
                                    }
                                }
                            }
                        }

                        if (isAdmin && group.pendingRequestUids.isNotEmpty()) {
                            item {
                                Text(
                                    "Pending Requests (${group.pendingRequestUids.size})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                            items(group.pendingRequestUids, key = { "req_$it" }) { reqUid ->
                                val prof = directory.firstOrNull { it.userId == reqUid }
                                val uname = prof?.username ?: reqUid.take(8)
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CampusAvatar(
                                            username = uname,
                                            avatarBase64 = prof?.avatarBase64,
                                            size = 38.dp,
                                            isFaculty = prof?.accountType == AccountType.FACULTY.name
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text("@$uname", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                        IconButton(onClick = { onReviewRequest(group, reqUid, true) }) {
                                            Icon(Icons.Default.Check, contentDescription = "Approve $uname")
                                        }
                                        IconButton(onClick = { onReviewRequest(group, reqUid, false) }) {
                                            Icon(Icons.Default.Close, contentDescription = "Reject $uname")
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Text(
                                "${group.memberCount} Members",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                        items(group.memberUids, key = { "mem_$it" }) { mUid ->
                            val prof = directory.firstOrNull { it.userId == mUid }
                            val uname = prof?.username ?: if (mUid == me.userId) me.username else mUid.take(8)
                            val memberIsCreator = mUid == group.creatorUid
                            val memberIsAdmin = group.isGroupAdmin(mUid)
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CampusAvatar(
                                        username = uname,
                                        avatarBase64 = prof?.avatarBase64 ?: if (mUid == me.userId) me.avatarBase64 else null,
                                        size = 40.dp,
                                        isFaculty = (prof?.accountType ?: if (mUid == me.userId) me.accountType else "") == AccountType.FACULTY.name
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (mUid == me.userId) "@$uname (You)" else "@$uname",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                                        )
                                        val roleLabel = when {
                                            memberIsCreator -> "Creator • Group Admin"
                                            memberIsAdmin -> "Group Admin"
                                            else -> prof?.branch?.takeIf { it.isNotBlank() } ?: "Member"
                                        }
                                        Text(
                                            text = roleLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (memberIsAdmin) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isAdmin && mUid != me.userId) {
                                        IconButton(
                                            onClick = { onUpdateMembership(group, mUid, false, true) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.AdminPanelSettings,
                                                contentDescription = if (memberIsAdmin) "Dismiss admin" else "Make admin",
                                                tint = if (memberIsAdmin) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (!memberIsCreator) {
                                            IconButton(
                                                onClick = { onUpdateMembership(group, mUid, true, false) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = "Remove member",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (group.creatorUid != me.userId) {
                            item {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                OutlinedButton(
                                    onClick = onLeaveGroup,
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("leave_group_button")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ExitToApp,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Leave Group", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }

                        item { Spacer(modifier = Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }

    if (showPhotoLightbox) {
        GroupPhotoLightboxDialog(
            groupName = group.name,
            photoUrl = group.photoUrl,
            photoBase64 = group.photoBase64,
            isPrivate = group.privacy == GroupPrivacy.PRIVATE.name,
            canEdit = canEditInfo,
            onEditPhoto = {
                galleryPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onDismiss = { showPhotoLightbox = false }
        )
    }

    pendingCropUri?.let { cropSource ->
        GroupAvatarCropDialog(
            sourceUri = cropSource,
            onCancel = { pendingCropUri = null },
            onSaved = { croppedFile ->
                pendingCropUri = null
                onUpdateGroupPhoto(group, croppedFile)
            },
            onError = { msg ->
                pendingCropUri = null
                onMediaError(msg)
            }
        )
    }
}
