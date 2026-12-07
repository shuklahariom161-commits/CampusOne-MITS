package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AccountType
import com.example.data.AnnouncementKind
import com.example.data.AppNotification
import com.example.data.AttachmentDownloadState
import com.example.data.BlockedUser
import com.example.data.CampusGroup
import com.example.data.CampusRepository
import com.example.data.CampusStatus
import com.example.data.ChatAttachmentPayload
import com.example.data.ChatFileManager
import com.example.data.ChatMessage
import com.example.data.CollegeCatalog
import com.example.data.CollegeInfo
import com.example.data.ConnectionPrivacy
import com.example.data.ConnectionRequest
import com.example.data.ConnectionStatus
import com.example.data.Conversation
import com.example.data.DirectoryProfile
import com.example.data.GroupJoinPolicy
import com.example.data.GroupMessage
import com.example.data.GroupPrivacy
import com.example.data.LinkedDevice
import com.example.data.MessageType
import com.example.data.MessagingAndFeedRepository
import com.example.data.ModerationReport
import com.example.data.OnlineVisibility
import com.example.data.PendingAttachmentUpload
import com.example.data.ProfileVisibility
import com.example.data.ReportStatus
import com.example.data.StatusAudience
import com.example.data.StatusMediaType
import com.example.data.StatusReaction
import com.example.data.StatusReactionType
import com.example.data.StatusView
import com.example.data.TransferStatus
import com.example.data.UserAccount
import com.example.data.UserConnections
import com.example.data.VerificationStatus
import com.example.data.AuditLog
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class CampusViewModel(
    private val campusRepo: CampusRepository,
    private val feedRepo: MessagingAndFeedRepository,
    val currentUserId: String
) : ViewModel() {

    private fun <T> Flow<T>.toUiStateFlow(initial: UiState<T> = UiState.Loading): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Stream error", rootError)
                emit(UiState.Error(rootError.message ?: "Unable to sync data"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = initial
            )

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessage = _toastMessage.asSharedFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _activeGroupId = MutableStateFlow<String?>(null)
    val activeGroupId: StateFlow<String?> = _activeGroupId.asStateFlow()

    private val _activeStatusId = MutableStateFlow<String?>(null)
    val activeStatusId: StateFlow<String?> = _activeStatusId.asStateFlow()

    private val _darkThemeOverride = MutableStateFlow<Boolean?>(null)
    val darkThemeOverride: StateFlow<Boolean?> = _darkThemeOverride.asStateFlow()

    private val _pendingUploads = MutableStateFlow<List<PendingAttachmentUpload>>(emptyList())
    val pendingUploads: StateFlow<List<PendingAttachmentUpload>> = _pendingUploads.asStateFlow()

    private val _attachmentDownloads = MutableStateFlow<Map<String, AttachmentDownloadState>>(emptyMap())
    val attachmentDownloads: StateFlow<Map<String, AttachmentDownloadState>> = _attachmentDownloads.asStateFlow()

    private val _groupPhotoBusy = MutableStateFlow(false)
    val groupPhotoBusy: StateFlow<Boolean> = _groupPhotoBusy.asStateFlow()

    val myAccountState: StateFlow<UiState<UserAccount?>> =
        campusRepo.observeMyAccount(currentUserId).toUiStateFlow()

    val collegesState: StateFlow<UiState<List<CollegeInfo>>> =
        campusRepo.observeColleges(currentUserId)
            .toUiStateFlow(UiState.Success(CollegeCatalog.defaultColleges))

    private val myCollegeIdFlow: Flow<String> = myAccountState
        .map { (it as? UiState.Success)?.data?.collegeId.orEmpty() }
        .distinctUntilChanged()

    val directoryState: StateFlow<UiState<List<DirectoryProfile>>> =
        myCollegeIdFlow
            .flatMapLatest { collegeId ->
                if (collegeId.isBlank()) flowOf(emptyList())
                else campusRepo.observeDirectoryProfiles(currentUserId, collegeId)
            }
            .toUiStateFlow(UiState.Success(emptyList()))

    val connectionsState: StateFlow<UiState<List<ConnectionRequest>>> =
        campusRepo.observeConnectionsAndRequests(currentUserId)
            .toUiStateFlow(UiState.Success(emptyList()))

    val userConnectionsState: StateFlow<UiState<UserConnections?>> =
        campusRepo.observeUserConnections(currentUserId)
            .toUiStateFlow(UiState.Success(null))

    val blockedUsersState: StateFlow<UiState<List<BlockedUser>>> =
        campusRepo.observeBlockedUsers(currentUserId)
            .toUiStateFlow(UiState.Success(emptyList()))

    val devicesState: StateFlow<UiState<List<LinkedDevice>>> =
        campusRepo.observeDevices(currentUserId)
            .toUiStateFlow(UiState.Success(emptyList()))

    val notificationsState: StateFlow<UiState<List<AppNotification>>> =
        campusRepo.observeNotifications(currentUserId)
            .toUiStateFlow(UiState.Success(emptyList()))

    val conversationsState: StateFlow<UiState<List<Conversation>>> =
        feedRepo.observeConversations(currentUserId)
            .toUiStateFlow(UiState.Success(emptyList()))

    val activeMessagesState: StateFlow<UiState<List<ChatMessage>>> =
        _activeConversationId
            .flatMapLatest { convId ->
                if (convId.isNullOrBlank()) flowOf(emptyList())
                else feedRepo.observeMessages(currentUserId, convId)
            }
            .toUiStateFlow(UiState.Success(emptyList()))

    val statusesState: StateFlow<UiState<List<CampusStatus>>> =
        myCollegeIdFlow
            .flatMapLatest { collegeId ->
                if (collegeId.isBlank()) flowOf(emptyList())
                else feedRepo.observeStatuses(currentUserId, collegeId)
            }
            .toUiStateFlow(UiState.Success(emptyList()))

    val ownerStatusViewsState: StateFlow<UiState<List<StatusView>>> =
        feedRepo.observeOwnerStatusViews(currentUserId)
            .toUiStateFlow(UiState.Success(emptyList()))

    val ownerStatusReactionsState: StateFlow<UiState<List<StatusReaction>>> =
        feedRepo.observeOwnerStatusReactions(currentUserId)
            .toUiStateFlow(UiState.Success(emptyList()))

    val myStatusReactionsState: StateFlow<UiState<Map<String, StatusReaction>>> =
        feedRepo.observeMyStatusReactions(currentUserId)
            .toUiStateFlow(UiState.Success(emptyMap()))

    val activeStatusViewsState: StateFlow<UiState<List<StatusView>>> =
        _activeStatusId
            .flatMapLatest { statusId ->
                if (statusId.isNullOrBlank()) flowOf(emptyList())
                else ownerStatusViewsState.map { state ->
                    (state as? UiState.Success)?.data.orEmpty().filter { it.statusId == statusId }
                }
            }
            .toUiStateFlow(UiState.Success(emptyList()))

    val groupsState: StateFlow<UiState<List<CampusGroup>>> =
        myCollegeIdFlow
            .flatMapLatest { collegeId ->
                if (collegeId.isBlank()) flowOf(emptyList())
                else feedRepo.observeGroups(currentUserId, collegeId)
            }
            .toUiStateFlow(UiState.Success(emptyList()))

    val activeGroupMessagesState: StateFlow<UiState<List<GroupMessage>>> =
        _activeGroupId
            .flatMapLatest { groupId ->
                if (groupId.isNullOrBlank()) flowOf(emptyList())
                else feedRepo.observeGroupMessages(currentUserId, groupId)
            }
            .toUiStateFlow(UiState.Success(emptyList()))

    val isCurrentUserAdmin: Boolean
        get() {
            val email = Firebase.auth.currentUser?.email ?: ""
            val accountRole = (myAccountState.value as? UiState.Success)?.data?.role
            return email.equals("livewithhariom@gmail.com", ignoreCase = true) || accountRole == "ADMIN"
        }

    val adminUsersState: StateFlow<UiState<List<UserAccount>>> =
        myAccountState
            .flatMapLatest { accState ->
                val acc = (accState as? UiState.Success)?.data
                if (acc != null && isCurrentUserAdmin) campusRepo.observeAllUsersForAdmin(currentUserId)
                else flowOf(emptyList())
            }
            .toUiStateFlow(UiState.Success(emptyList()))

    val adminReportsState: StateFlow<UiState<List<ModerationReport>>> =
        myAccountState
            .flatMapLatest { accState ->
                val acc = (accState as? UiState.Success)?.data
                if (acc != null && isCurrentUserAdmin) campusRepo.observeAdminReports(currentUserId)
                else campusRepo.observeMyReports(currentUserId)
            }
            .toUiStateFlow(UiState.Success(emptyList()))

    val auditLogsState: StateFlow<UiState<List<AuditLog>>> =
        myAccountState
            .flatMapLatest { accState ->
                val acc = (accState as? UiState.Success)?.data
                if (acc != null && isCurrentUserAdmin) campusRepo.observeAuditLogs(currentUserId)
                else flowOf(emptyList())
            }
            .toUiStateFlow(UiState.Success(emptyList()))

    private val lastDeliveredCheckSeconds = mutableMapOf<String, Long>()

    private var lastEnsuredAccountKey: String? = null

    init {
        viewModelScope.launch {
            myAccountState.collect { state ->
                val acc = (state as? UiState.Success)?.data
                if (acc != null) {
                    val key = "${acc.userId}:${acc.collegeEmail}"
                    if (lastEnsuredAccountKey != key) {
                        lastEnsuredAccountKey = key
                        campusRepo.ensureConnectionsAndProfileHashes(acc)
                    }
                }
            }
        }
        viewModelScope.launch {
            conversationsState.collect { state ->
                val list = (state as? UiState.Success)?.data.orEmpty()
                list.forEach { conv ->
                    val unread = conv.unreadFor(currentUserId)
                    val stamp = (conv.lastMessageAt ?: conv.updatedAt)?.seconds ?: 0L
                    if (unread > 0 && lastDeliveredCheckSeconds[conv.id] != stamp) {
                        lastDeliveredCheckSeconds[conv.id] = stamp
                        feedRepo.markConversationDelivered(conv.id)
                    }
                }
            }
        }
    }

    fun toggleDarkTheme(isCurrentlyDark: Boolean) {
        _darkThemeOverride.value = !isCurrentlyDark
    }

    fun setPresence(online: Boolean) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        val visibility = com.example.data.safeEnumValue(acc.onlineVisibility, OnlineVisibility.EVERYONE)
        viewModelScope.launch {
            campusRepo.updatePresence(online, visibility)
        }
    }

    fun selectConversation(conversationId: String?) {
        _activeConversationId.value = conversationId
    }

    fun selectGroup(groupId: String?) {
        _activeGroupId.value = groupId
    }

    fun selectStatusForViewers(statusId: String?) {
        _activeStatusId.value = statusId
    }

    private fun emitResultToast(result: Result<*>, successMessage: String? = null) {
        result.fold(
            onSuccess = {
                if (!successMessage.isNullOrBlank()) _toastMessage.tryEmit(successMessage)
            },
            onFailure = { e ->
                _toastMessage.tryEmit(e.localizedMessage ?: "Action failed")
            }
        )
    }

    fun showMessage(msg: String) {
        _toastMessage.tryEmit(msg)
    }

    fun completeOnboarding(
        username: String,
        fullName: String,
        verifiedCollegeEmail: String,
        college: CollegeInfo,
        branch: String,
        department: String,
        semester: String,
        enrollmentNumber: String,
        facultyId: String,
        designation: String,
        croppedProfileFile: File? = null,
        onDone: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            val res = campusRepo.completeRegistration(
                username = username,
                fullName = fullName,
                verifiedCollegeEmail = verifiedCollegeEmail,
                college = college,
                branch = branch,
                department = department,
                semester = semester,
                enrollmentNumber = enrollmentNumber,
                facultyId = facultyId,
                designation = designation,
                croppedProfileFile = croppedProfileFile
            )
            emitResultToast(res, "Welcome to CampusOne!")
            onDone(res)
        }
    }

    fun updateProfile(newUsername: String, bio: String, showRealName: Boolean, avatarBase64: String?) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            emitResultToast(
                campusRepo.updateProfile(acc, newUsername, bio, showRealName, avatarBase64),
                "Profile updated"
            )
        }
    }

    fun updatePrivacyAndNotifications(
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
    ) {
        viewModelScope.launch {
            emitResultToast(
                campusRepo.updatePrivacyAndNotifications(
                    onlineVisibility, readReceiptsEnabled, profileVisibility,
                    connectionPrivacy, statusPrivacy, notifyDm, notifyGroups,
                    notifyStatuses, notifyConnections, notifyAnnouncements, notifyPreviews
                ),
                "Preferences saved"
            )
        }
    }

    private val inFlightConnectionOps = mutableSetOf<String>()

    fun sendConnectionRequest(target: DirectoryProfile) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        val opKey = "send:${target.userId}"
        if (!inFlightConnectionOps.add(opKey)) return
        viewModelScope.launch {
            try {
                emitResultToast(
                    campusRepo.sendConnectionRequest(acc, target),
                    "Request sent to @${target.username}"
                )
            } finally {
                inFlightConnectionOps.remove(opKey)
            }
        }
    }

    fun respondConnectionRequest(request: ConnectionRequest, status: ConnectionStatus) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        val opKey = "respond:${request.id}"
        if (!inFlightConnectionOps.add(opKey)) return
        viewModelScope.launch {
            try {
                val msg = when (status) {
                    ConnectionStatus.ACCEPTED -> "Connected with @${request.fromUsername}"
                    ConnectionStatus.IGNORED -> "Request ignored"
                    ConnectionStatus.REJECTED -> "Request declined"
                    ConnectionStatus.CANCELLED -> "Request cancelled"
                    ConnectionStatus.PENDING -> null
                }
                emitResultToast(campusRepo.respondToConnectionRequest(request, status, acc), msg)
            } finally {
                inFlightConnectionOps.remove(opKey)
            }
        }
    }

    fun removeConnection(requestId: String) {
        val opKey = "remove:$requestId"
        if (!inFlightConnectionOps.add(opKey)) return
        viewModelScope.launch {
            try {
                emitResultToast(campusRepo.removeConnection(requestId), "Connection removed")
            } finally {
                inFlightConnectionOps.remove(opKey)
            }
        }
    }

    fun blockUser(targetUid: String, targetUsername: String) {
        viewModelScope.launch {
            emitResultToast(campusRepo.blockUser(targetUid, targetUsername), "Blocked @$targetUsername")
        }
    }

    fun unblockUser(blockedUid: String) {
        viewModelScope.launch {
            emitResultToast(campusRepo.unblockUser(blockedUid), "User unblocked")
        }
    }

    fun startChatWith(peer: DirectoryProfile, onOpened: (String) -> Unit = {}) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            val res = feedRepo.openOrCreateConversation(acc, peer)
            res.fold(
                onSuccess = { convId ->
                    _activeConversationId.value = convId
                    onOpened(convId)
                },
                onFailure = { emitResultToast(res) }
            )
        }
    }

    fun sendChatMessage(
        conversation: Conversation,
        text: String,
        messageType: MessageType = MessageType.TEXT,
        attachmentName: String? = null,
        attachmentMime: String? = null,
        mediaBase64: String? = null,
        replyTo: ChatMessage? = null,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            val res = feedRepo.sendMessage(conversation, acc, text, messageType, attachmentName, attachmentMime, mediaBase64, replyTo)
            emitResultToast(res)
            onResult(res)
        }
    }

    fun sendChatAttachment(
        context: Context,
        conversation: Conversation,
        uri: Uri,
        forcedType: MessageType? = null,
        caption: String = "",
        replyTo: ChatMessage? = null,
        onQueued: (Boolean) -> Unit = {}
    ) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        val appContext = context.applicationContext
        viewModelScope.launch {
            val stagedRes = ChatFileManager.stageUriForUpload(appContext, uri, forcedType)
            stagedRes.fold(
                onSuccess = { staged ->
                    onQueued(true)
                    val transferId = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                    val item = PendingAttachmentUpload(
                        transferId = transferId,
                        targetKind = "DM",
                        targetId = conversation.id,
                        conversation = conversation,
                        stagedFilePath = staged.file.absolutePath,
                        fileName = staged.fileName,
                        mimeType = staged.mimeType,
                        sizeBytes = staged.sizeBytes,
                        messageType = staged.messageType,
                        caption = caption.trim(),
                        replyToMessageId = replyTo?.id,
                        replyToPreview = replyTo?.let { "@${it.senderUsername}: ${it.text.ifBlank { it.messageType }.take(80)}" },
                        progress = 0.02f,
                        status = TransferStatus.UPLOADING
                    )
                    _pendingUploads.value = _pendingUploads.value + item
                    executePendingUpload(acc, item)
                },
                onFailure = { err ->
                    onQueued(false)
                    _toastMessage.tryEmit(err.message ?: "Unable to attach file.")
                }
            )
        }
    }

    fun sendGroupAttachment(
        context: Context,
        group: CampusGroup,
        uri: Uri,
        forcedType: MessageType? = null,
        caption: String = "",
        replyTo: GroupMessage? = null,
        onQueued: (Boolean) -> Unit = {}
    ) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        val appContext = context.applicationContext
        viewModelScope.launch {
            val stagedRes = ChatFileManager.stageUriForUpload(appContext, uri, forcedType)
            stagedRes.fold(
                onSuccess = { staged ->
                    onQueued(true)
                    val transferId = "gmsg_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                    val item = PendingAttachmentUpload(
                        transferId = transferId,
                        targetKind = "GROUP",
                        targetId = group.id,
                        group = group,
                        stagedFilePath = staged.file.absolutePath,
                        fileName = staged.fileName,
                        mimeType = staged.mimeType,
                        sizeBytes = staged.sizeBytes,
                        messageType = staged.messageType,
                        caption = caption.trim(),
                        replyToMessageId = replyTo?.id,
                        replyToPreview = replyTo?.let { "@${it.senderUsername}: ${it.text.ifBlank { it.messageType }.take(80)}" },
                        progress = 0.02f,
                        status = TransferStatus.UPLOADING
                    )
                    _pendingUploads.value = _pendingUploads.value + item
                    executePendingUpload(acc, item)
                },
                onFailure = { err ->
                    onQueued(false)
                    _toastMessage.tryEmit(err.message ?: "Unable to attach file.")
                }
            )
        }
    }

    fun retryAttachmentUpload(transferId: String) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        val item = _pendingUploads.value.firstOrNull { it.transferId == transferId } ?: return
        if (item.status == TransferStatus.UPLOADING) return
        val resetItem = item.copy(status = TransferStatus.UPLOADING, progress = 0.02f, errorMessage = null)
        updatePendingUpload(resetItem)
        viewModelScope.launch {
            executePendingUpload(acc, resetItem)
        }
    }

    fun dismissPendingUpload(transferId: String) {
        val item = _pendingUploads.value.firstOrNull { it.transferId == transferId }
        _pendingUploads.value = _pendingUploads.value.filterNot { it.transferId == transferId }
        if (item != null) {
            runCatching { File(item.stagedFilePath).delete() }
        }
    }

    private fun updatePendingUpload(updated: PendingAttachmentUpload) {
        _pendingUploads.value = _pendingUploads.value.map { if (it.transferId == updated.transferId) updated else it }
    }

    private suspend fun executePendingUpload(acc: UserAccount, item: PendingAttachmentUpload) {
        val stagedFile = File(item.stagedFilePath)
        val storagePath = if (item.targetKind == "DM") {
            "chat_files/${item.targetId}/${item.transferId}/${item.fileName}"
        } else {
            "group_files/${item.targetId}/${item.transferId}/${item.fileName}"
        }
        val targetField = if (item.targetKind == "DM") "conversationId" else "groupId"

        val uploadRes = ChatFileManager.uploadToFirebaseStorage(
            stagedFile = stagedFile,
            storagePath = storagePath,
            mimeType = item.mimeType,
            senderUid = acc.userId,
            targetField = targetField,
            targetId = item.targetId,
            fileName = item.fileName,
            onProgress = { pct ->
                val current = _pendingUploads.value.firstOrNull { it.transferId == item.transferId }
                if (current != null && current.status == TransferStatus.UPLOADING) {
                    updatePendingUpload(current.copy(progress = pct))
                }
            }
        )

        var uploadDownloadUrl: String? = null
        var resolvedStoragePath: String? = storagePath
        var fallbackBase64: String? = null
        var uploadFailureMsg: String? = null

        uploadRes.fold(
            onSuccess = { downloadUrl ->
                uploadDownloadUrl = downloadUrl
            },
            onFailure = { err ->
                if (ChatFileManager.isStorageUnprovisionedError(err)) {
                    val encoded = ChatFileManager.encodeAttachmentFallbackBase64(stagedFile, item.messageType)
                    if (encoded != null) {
                        fallbackBase64 = encoded
                        resolvedStoragePath = null
                    } else {
                        uploadFailureMsg = "Files over 240 KB require Firebase Storage to be enabled in the Firebase Console for this project."
                    }
                } else {
                    uploadFailureMsg = err.message ?: "File upload failed."
                }
            }
        )

        if (uploadFailureMsg != null) {
            val current = _pendingUploads.value.firstOrNull { it.transferId == item.transferId } ?: item
            updatePendingUpload(current.copy(status = TransferStatus.FAILED, errorMessage = uploadFailureMsg))
            _toastMessage.tryEmit(uploadFailureMsg!!)
            return
        }

        val sendRes = if (item.targetKind == "DM" && item.conversation != null) {
            feedRepo.sendMessage(
                conversation = item.conversation,
                me = acc,
                text = item.caption,
                messageType = item.messageType,
                attachmentName = item.fileName,
                attachmentMime = item.mimeType,
                mediaBase64 = fallbackBase64,
                replyTo = null,
                messageIdOverride = item.transferId,
                fileUrl = uploadDownloadUrl,
                storagePath = resolvedStoragePath,
                fileSizeBytes = item.sizeBytes,
                replyToMessageIdOverride = item.replyToMessageId,
                replyToPreviewOverride = item.replyToPreview
            )
        } else if (item.targetKind == "GROUP" && item.group != null) {
            feedRepo.sendGroupMessage(
                group = item.group,
                me = acc,
                text = item.caption,
                messageType = item.messageType,
                attachmentName = item.fileName,
                attachmentMime = item.mimeType,
                mediaBase64 = fallbackBase64,
                replyTo = null,
                messageIdOverride = item.transferId,
                fileUrl = uploadDownloadUrl,
                storagePath = resolvedStoragePath,
                fileSizeBytes = item.sizeBytes,
                replyToMessageIdOverride = item.replyToMessageId,
                replyToPreviewOverride = item.replyToPreview
            )
        } else {
            Result.failure(IllegalStateException("Missing target chat for attachment."))
        }

        sendRes.fold(
            onSuccess = {
                _pendingUploads.value = _pendingUploads.value.filterNot { it.transferId == item.transferId }
                runCatching { stagedFile.delete() }
            },
            onFailure = { err ->
                val msg = err.message ?: "Failed to deliver file message."
                val current = _pendingUploads.value.firstOrNull { it.transferId == item.transferId } ?: item
                updatePendingUpload(current.copy(status = TransferStatus.FAILED, errorMessage = msg))
                _toastMessage.tryEmit(msg)
            }
        )
    }

    fun downloadAttachment(
        context: Context,
        payload: ChatAttachmentPayload,
        onReady: (File) -> Unit = {}
    ) {
        val appContext = context.applicationContext
        val current = _attachmentDownloads.value[payload.messageId]
        if (current?.status == TransferStatus.DOWNLOADING) return

        val existing = ChatFileManager.getCachedAttachmentFile(appContext, payload)
        if (existing != null) {
            _attachmentDownloads.value = _attachmentDownloads.value + (
                payload.messageId to AttachmentDownloadState(
                    messageId = payload.messageId,
                    status = TransferStatus.COMPLETED,
                    progress = 1f,
                    localFilePath = existing.absolutePath
                )
            )
            onReady(existing)
            return
        }

        viewModelScope.launch {
            _attachmentDownloads.value = _attachmentDownloads.value + (
                payload.messageId to AttachmentDownloadState(
                    messageId = payload.messageId,
                    status = TransferStatus.DOWNLOADING,
                    progress = 0.02f
                )
            )
            val res = ChatFileManager.ensureLocalAttachmentFile(appContext, payload) { pct ->
                _attachmentDownloads.value = _attachmentDownloads.value + (
                    payload.messageId to AttachmentDownloadState(
                        messageId = payload.messageId,
                        status = TransferStatus.DOWNLOADING,
                        progress = pct
                    )
                )
            }
            res.fold(
                onSuccess = { file ->
                    _attachmentDownloads.value = _attachmentDownloads.value + (
                        payload.messageId to AttachmentDownloadState(
                            messageId = payload.messageId,
                            status = TransferStatus.COMPLETED,
                            progress = 1f,
                            localFilePath = file.absolutePath
                        )
                    )
                    onReady(file)
                },
                onFailure = { err ->
                    val msg = err.message ?: "Download failed."
                    _attachmentDownloads.value = _attachmentDownloads.value + (
                        payload.messageId to AttachmentDownloadState(
                            messageId = payload.messageId,
                            status = TransferStatus.FAILED,
                            progress = 0f,
                            errorMessage = msg
                        )
                    )
                    _toastMessage.tryEmit(msg)
                }
            )
        }
    }

    fun saveAttachmentToDownloads(context: Context, payload: ChatAttachmentPayload) {
        val appContext = context.applicationContext
        downloadAttachment(appContext, payload) { file ->
            viewModelScope.launch {
                val res = ChatFileManager.saveFileToDeviceDownloads(appContext, file, payload.fileName, payload.mimeType)
                emitResultToast(res.map {}, res.getOrNull())
            }
        }
    }

    fun openAttachmentExternally(context: Context, payload: ChatAttachmentPayload) {
        val appContext = context.applicationContext
        downloadAttachment(appContext, payload) { file ->
            val res = ChatFileManager.openFileWithExternalApp(appContext, file, payload.mimeType, payload.fileName)
            if (res.isFailure) {
                emitResultToast(res)
            }
        }
    }

    fun shareAttachment(context: Context, payload: ChatAttachmentPayload) {
        val appContext = context.applicationContext
        downloadAttachment(appContext, payload) { file ->
            val res = ChatFileManager.shareLocalFile(appContext, file, payload.mimeType, payload.fileName)
            if (res.isFailure) {
                emitResultToast(res)
            }
        }
    }

    fun notifyMessage(text: String) {
        _toastMessage.tryEmit(text)
    }

    fun markConversationRead(conversation: Conversation, messages: List<ChatMessage>) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            feedRepo.markConversationRead(conversation, messages, acc.readReceiptsEnabled)
        }
    }

    fun setTyping(conversation: Conversation, isTyping: Boolean) {
        viewModelScope.launch {
            feedRepo.setTyping(conversation, isTyping)
        }
    }

    fun toggleMessageReaction(conversationId: String, message: ChatMessage, emoji: String) {
        viewModelScope.launch {
            emitResultToast(feedRepo.toggleMessageReaction(conversationId, message, emoji))
        }
    }

    fun editMessage(conversationId: String, message: ChatMessage, newText: String) {
        viewModelScope.launch {
            emitResultToast(feedRepo.editMessage(conversationId, message, newText), "Message edited")
        }
    }

    fun deleteMessage(conversationId: String, message: ChatMessage, forEveryone: Boolean) {
        viewModelScope.launch {
            emitResultToast(feedRepo.deleteMessage(conversationId, message, forEveryone), "Message deleted")
        }
    }

    fun updateConversationPreference(
        conversation: Conversation,
        togglePin: Boolean = false,
        toggleArchive: Boolean = false,
        toggleMute: Boolean = false,
        deleteForMe: Boolean = false
    ) {
        viewModelScope.launch {
            val res = feedRepo.updateConversationPreference(conversation, togglePin, toggleArchive, toggleMute, deleteForMe)
            if (deleteForMe && _activeConversationId.value == conversation.id) {
                _activeConversationId.value = null
            }
            emitResultToast(res)
        }
    }

    private val inFlightStatusOps = mutableSetOf<String>()

    fun postStatus(
        text: String,
        audience: StatusAudience,
        announcementKind: AnnouncementKind,
        mediaType: StatusMediaType,
        backgroundColorHex: String,
        mediaBase64: String? = null,
        mediaUrl: String? = null
    ) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            emitResultToast(
                feedRepo.postStatus(acc, text, audience, announcementKind, mediaType, backgroundColorHex, mediaBase64, mediaUrl),
                "Status posted (visible 24h)"
            )
        }
    }

    fun recordStatusView(status: CampusStatus) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        if (status.authorUid == acc.userId) return
        val opKey = "view:${status.id}"
        if (!inFlightStatusOps.add(opKey)) return
        viewModelScope.launch {
            try {
                feedRepo.recordStatusView(status, acc)
            } finally {
                inFlightStatusOps.remove(opKey)
            }
        }
    }

    fun toggleStatusReaction(status: CampusStatus, reactionType: StatusReactionType) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        val opKey = "react:${status.id}"
        if (!inFlightStatusOps.add(opKey)) return
        viewModelScope.launch {
            try {
                val res = feedRepo.toggleStatusReaction(status, acc, reactionType)
                if (res.isFailure) {
                    emitResultToast(res)
                }
            } finally {
                inFlightStatusOps.remove(opKey)
            }
        }
    }

    fun deleteStatus(statusId: String) {
        viewModelScope.launch {
            emitResultToast(feedRepo.deleteStatus(statusId), "Status deleted")
        }
    }

    fun createGroup(
        name: String,
        description: String,
        category: String,
        branchRestriction: String,
        departmentRestriction: String,
        semesterRestriction: String,
        subject: String,
        privacy: GroupPrivacy,
        joinPolicy: GroupJoinPolicy,
        allowMembersEditInfo: Boolean = false,
        croppedPhotoFile: File? = null,
        onCreated: (String) -> Unit = {}
    ) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _groupPhotoBusy.value = true
            try {
                var photoWarning: String? = null
                val res = feedRepo.createGroup(
                    me = acc,
                    name = name,
                    description = description,
                    category = category,
                    branchRestriction = branchRestriction,
                    departmentRestriction = departmentRestriction,
                    semesterRestriction = semesterRestriction,
                    subject = subject,
                    privacy = privacy,
                    joinPolicy = joinPolicy,
                    allowMembersEditInfo = allowMembersEditInfo,
                    croppedPhotoFile = croppedPhotoFile,
                    onPhotoWarning = { photoWarning = it }
                )
                res.fold(
                    onSuccess = { gid ->
                        _toastMessage.tryEmit(photoWarning ?: "Group \"$name\" created")
                        onCreated(gid)
                    },
                    onFailure = { emitResultToast(res) }
                )
            } finally {
                _groupPhotoBusy.value = false
            }
        }
    }

    fun updateGroupPhoto(group: CampusGroup, croppedPhotoFile: File) {
        viewModelScope.launch {
            _groupPhotoBusy.value = true
            try {
                emitResultToast(
                    feedRepo.updateGroupProfilePicture(group, croppedPhotoFile),
                    "Group profile picture updated"
                )
            } finally {
                _groupPhotoBusy.value = false
            }
        }
    }

    fun removeGroupPhoto(group: CampusGroup) {
        viewModelScope.launch {
            _groupPhotoBusy.value = true
            try {
                emitResultToast(
                    feedRepo.removeGroupProfilePicture(group),
                    "Group profile picture removed"
                )
            } finally {
                _groupPhotoBusy.value = false
            }
        }
    }

    fun updateGroupDetails(
        group: CampusGroup,
        name: String,
        description: String,
        allowMembersEditInfo: Boolean? = null,
        onDone: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = feedRepo.updateGroupDetails(group, name, description, allowMembersEditInfo)
            emitResultToast(res, "Group info updated")
            onDone(res.isSuccess)
        }
    }

    fun joinPublicGroup(group: CampusGroup) {
        viewModelScope.launch {
            emitResultToast(feedRepo.joinPublicGroup(group), "Joined ${group.name}")
        }
    }

    fun requestJoinGroup(group: CampusGroup, cancel: Boolean = false) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            emitResultToast(
                feedRepo.requestJoinGroup(group, acc, cancel),
                if (cancel) "Request cancelled" else "Join request sent"
            )
        }
    }

    fun reviewGroupJoinRequest(group: CampusGroup, applicantUid: String, approve: Boolean) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            emitResultToast(
                feedRepo.reviewGroupJoinRequest(group, applicantUid, approve, acc),
                if (approve) "Member approved" else "Request declined"
            )
        }
    }

    fun updateGroupMembership(group: CampusGroup, targetUid: String, remove: Boolean = false, toggleAdmin: Boolean = false) {
        viewModelScope.launch {
            emitResultToast(feedRepo.updateGroupMembership(group, targetUid, remove, toggleAdmin))
        }
    }

    fun sendGroupMessage(
        group: CampusGroup,
        text: String,
        messageType: MessageType = MessageType.TEXT,
        attachmentName: String? = null,
        attachmentMime: String? = null,
        mediaBase64: String? = null,
        replyTo: GroupMessage? = null
    ) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            emitResultToast(feedRepo.sendGroupMessage(group, acc, text, messageType, attachmentName, attachmentMime, mediaBase64, replyTo))
        }
    }

    fun toggleGroupReaction(groupId: String, message: GroupMessage, emoji: String) {
        viewModelScope.launch {
            emitResultToast(feedRepo.toggleGroupReaction(groupId, message, emoji))
        }
    }

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            emitResultToast(campusRepo.revokeDevice(deviceId), "Device session revoked")
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            campusRepo.markNotificationRead(notificationId)
        }
    }

    fun markAllNotificationsRead(list: List<AppNotification>) {
        viewModelScope.launch {
            emitResultToast(campusRepo.markAllNotificationsRead(list), "All notifications marked read")
        }
    }

    fun submitReport(targetType: String, targetId: String, targetLabel: String, reason: String, details: String) {
        val acc = (myAccountState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            emitResultToast(
                campusRepo.submitReport(acc.username, targetType, targetId, targetLabel, reason, details),
                "Report submitted for moderation"
            )
        }
    }

    fun adminVerifyUser(targetUid: String, status: VerificationStatus, suspended: Boolean) {
        viewModelScope.launch {
            emitResultToast(
                campusRepo.adminUpdateUserVerificationOrSuspension(targetUid, status, suspended),
                "Account updated"
            )
        }
    }

    fun adminResolveReport(reportId: String, status: ReportStatus) {
        viewModelScope.launch {
            emitResultToast(campusRepo.adminResolveReport(reportId, status), "Report ${status.name.lowercase()}")
        }
    }

    fun adminAddCollege(name: String, shortName: String, domain: String, branch: String) {
        viewModelScope.launch {
            emitResultToast(campusRepo.adminAddCollege(name, shortName, domain, branch), "College added")
        }
    }

    fun deleteAccount(onDeleted: () -> Unit) {
        viewModelScope.launch {
            val res = campusRepo.deleteMyAccountData()
            emitResultToast(res, "Account data removed")
            if (res.isSuccess) onDeleted()
        }
    }

    private companion object {
        const val TAG = "CampusViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
