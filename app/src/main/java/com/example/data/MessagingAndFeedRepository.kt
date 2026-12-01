package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID

class MessagingAndFeedRepository(
    private val db: FirebaseFirestore,
    private val campusRepository: CampusRepository,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google.")

    private fun <T> Flow<T>.logFirestoreErrors(op: OperationType, path: String, expectedUid: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val ex = firestoreError ?: (error as? Exception)
            if (ex != null && auth.currentUser?.uid == expectedUid) {
                handleFirestoreError(ex, op, path)
            }
            throw error
        }

    // --- PRIVATE CONVERSATIONS & MESSAGES ---

    fun observeConversations(uid: String): Flow<List<Conversation>> = flow {
        if (uid.isBlank()) return@flow
        val path = "conversations"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Conversation::class.java, ServerTimestampBehavior.ESTIMATE)
                        .filterNot { uid in it.deletedBy }
                        .sortedWith(
                            compareByDescending<Conversation> { uid in it.pinnedBy }
                                .thenByDescending { (it.lastMessageAt ?: it.updatedAt)?.seconds ?: 0L }
                        )
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeMessages(uid: String, conversationId: String): Flow<List<ChatMessage>> = flow {
        if (uid.isBlank() || conversationId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "conversations/$conversationId/messages"
        emitAll(
            db.collection("conversations").document(conversationId).collection("messages")
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, ServerTimestampBehavior.ESTIMATE)
                        .filterNot { uid in it.deletedForUids }
                        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun openOrCreateConversation(me: UserAccount, peer: DirectoryProfile): Result<String> = try {
        val uid = requireUserId()
        require(uid != peer.userId) { "Cannot start a private chat with yourself." }
        val convId = CampusCrypto.deterministicPairId("dm", uid, peer.userId)
        val ref = db.collection("conversations").document(convId)
        val snap = ref.get().await()
        if (!snap.exists()) {
            val participants = listOf(uid, peer.userId).sorted()
            ref.set(
                mapOf(
                    "participantUids" to participants,
                    "participantNames" to mapOf(uid to me.username, peer.userId to peer.username),
                    "participantTypes" to mapOf(uid to me.accountType, peer.userId to peer.accountType),
                    "collegeId" to me.collegeId,
                    "lastMessageText" to "",
                    "lastMessageSenderUid" to uid,
                    "lastMessageType" to MessageType.TEXT.name,
                    "pinnedBy" to emptyList<String>(),
                    "archivedBy" to emptyList<String>(),
                    "mutedBy" to emptyList<String>(),
                    "deletedBy" to emptyList<String>(),
                    "typingUids" to emptyList<String>(),
                    "unreadCounts" to mapOf(uid to 0L, peer.userId to 0L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            val existingDeleted = (snap.get("deletedBy") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            if (uid in existingDeleted) {
                ref.update(
                    mapOf(
                        "deletedBy" to (existingDeleted - uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }
        Result.success(convId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "conversations")
        Result.failure(e)
    }

    suspend fun sendMessage(
        conversation: Conversation,
        me: UserAccount,
        text: String,
        messageType: MessageType = MessageType.TEXT,
        attachmentName: String? = null,
        attachmentMime: String? = null,
        mediaBase64: String? = null,
        replyTo: ChatMessage? = null
    ): Result<Unit> = try {
        val uid = requireUserId()
        val peerUid = conversation.peerUid(uid)
        val trimmed = text.trim()
        require(trimmed.isNotEmpty() || mediaBase64 != null || attachmentName != null) {
            "Message cannot be empty."
        }
        val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val msgRef = db.collection("conversations").document(conversation.id)
            .collection("messages").document(msgId)

        val msgPayload = mapOf(
            "conversationId" to conversation.id,
            "senderUid" to uid,
            "senderUsername" to me.username,
            "participantUids" to conversation.participantUids,
            "text" to trimmed.take(4000),
            "messageType" to messageType.name,
            "attachmentName" to attachmentName?.take(160),
            "attachmentMime" to attachmentMime?.take(80),
            "mediaBase64" to mediaBase64,
            "replyToMessageId" to replyTo?.id,
            "replyToPreview" to replyTo?.let { "@${it.senderUsername}: ${it.text.ifBlank { it.messageType }.take(80)}" },
            "reactions" to emptyMap<String, String>(),
            "readBy" to listOf(uid),
            "deliveredTo" to listOf(uid),
            "editedFlag" to false,
            "deletedFlag" to false,
            "deletedForUids" to emptyList<String>(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>

        val previewText = when (messageType) {
            MessageType.IMAGE -> if (trimmed.isNotBlank()) "📷 $trimmed" else "📷 Photo"
            MessageType.DOCUMENT -> "📎 ${attachmentName ?: "Document"}"
            MessageType.TEXT -> trimmed
        }.take(400)

        val currentUnread = conversation.unreadCounts.toMutableMap()
        if (peerUid.isNotBlank()) {
            val prev = (currentUnread[peerUid] as? Number)?.toLong() ?: 0L
            currentUnread[peerUid] = prev + 1L
        }
        currentUnread[uid] = 0L

        val batch = db.batch()
        batch.set(msgRef, msgPayload)
        batch.update(
            db.collection("conversations").document(conversation.id),
            mapOf(
                "lastMessageText" to previewText,
                "lastMessageSenderUid" to uid,
                "lastMessageType" to messageType.name,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "deletedBy" to emptyList<String>(),
                "typingUids" to (conversation.typingUids - uid),
                "unreadCounts" to currentUnread,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()

        if (peerUid.isNotBlank() && peerUid !in conversation.mutedBy) {
            campusRepository.createNotification(
                targetUid = peerUid,
                type = "MESSAGE",
                title = "@${me.username}",
                body = previewText.take(140),
                actorUid = uid,
                actorUsername = me.username,
                targetId = conversation.id
            )
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "conversations/${conversation.id}/messages")
        Result.failure(e)
    }

    suspend fun markConversationRead(conversation: Conversation, messages: List<ChatMessage>): Result<Unit> = try {
        val uid = requireUserId()
        val batch = db.batch()
        var hasUpdates = false

        val unreadCount = conversation.unreadFor(uid)
        if (unreadCount > 0) {
            val updatedCounts = conversation.unreadCounts.toMutableMap()
            updatedCounts[uid] = 0L
            batch.update(
                db.collection("conversations").document(conversation.id),
                mapOf("unreadCounts" to updatedCounts, "updatedAt" to FieldValue.serverTimestamp())
            )
            hasUpdates = true
        }

        messages.filter { it.senderUid != uid && uid !in it.readBy }.takeLast(20).forEach { msg ->
            val ref = db.collection("conversations").document(conversation.id).collection("messages").document(msg.id)
            batch.update(
                ref,
                mapOf(
                    "readBy" to (msg.readBy + uid).distinct(),
                    "deliveredTo" to (msg.deliveredTo + uid).distinct(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            hasUpdates = true
        }

        if (hasUpdates) batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "conversations/${conversation.id}")
        Result.failure(e)
    }

    suspend fun setTyping(conversation: Conversation, isTyping: Boolean): Result<Unit> = try {
        val uid = requireUserId()
        val next = if (isTyping) (conversation.typingUids + uid).distinct() else (conversation.typingUids - uid)
        if (next != conversation.typingUids) {
            db.collection("conversations").document(conversation.id).update(
                mapOf("typingUids" to next, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "conversations/${conversation.id}")
        Result.failure(e)
    }

    suspend fun toggleMessageReaction(conversationId: String, message: ChatMessage, emoji: String): Result<Unit> = try {
        val uid = requireUserId()
        val next = message.reactions.toMutableMap()
        if (next[uid] == emoji) next.remove(uid) else next[uid] = emoji
        db.collection("conversations").document(conversationId).collection("messages").document(message.id)
            .update(mapOf("reactions" to next, "updatedAt" to FieldValue.serverTimestamp()))
            .await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "conversations/$conversationId/messages/${message.id}")
        Result.failure(e)
    }

    suspend fun editMessage(conversationId: String, message: ChatMessage, newText: String): Result<Unit> = try {
        val uid = requireUserId()
        check(message.senderUid == uid) { "Only the sender can edit their message." }
        db.collection("conversations").document(conversationId).collection("messages").document(message.id)
            .update(
                mapOf(
                    "text" to newText.trim().take(4000),
                    "editedFlag" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "conversations/$conversationId/messages/${message.id}")
        Result.failure(e)
    }

    suspend fun deleteMessage(conversationId: String, message: ChatMessage, forEveryone: Boolean): Result<Unit> = try {
        val uid = requireUserId()
        val ref = db.collection("conversations").document(conversationId).collection("messages").document(message.id)
        if (forEveryone && message.senderUid == uid) {
            ref.update(
                mapOf(
                    "text" to "This message was deleted",
                    "deletedFlag" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            ref.update(
                mapOf(
                    "deletedForUids" to (message.deletedForUids + uid).distinct(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "conversations/$conversationId/messages/${message.id}")
        Result.failure(e)
    }

    suspend fun updateConversationPreference(
        conversation: Conversation,
        togglePin: Boolean = false,
        toggleArchive: Boolean = false,
        toggleMute: Boolean = false,
        deleteForMe: Boolean = false
    ): Result<Unit> = try {
        val uid = requireUserId()
        val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
        if (togglePin) {
            updates["pinnedBy"] = if (uid in conversation.pinnedBy) conversation.pinnedBy - uid else (conversation.pinnedBy + uid).distinct()
        }
        if (toggleArchive) {
            updates["archivedBy"] = if (uid in conversation.archivedBy) conversation.archivedBy - uid else (conversation.archivedBy + uid).distinct()
        }
        if (toggleMute) {
            updates["mutedBy"] = if (uid in conversation.mutedBy) conversation.mutedBy - uid else (conversation.mutedBy + uid).distinct()
        }
        if (deleteForMe) {
            updates["deletedBy"] = (conversation.deletedBy + uid).distinct()
        }
        db.collection("conversations").document(conversation.id).update(updates).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "conversations/${conversation.id}")
        Result.failure(e)
    }

    // --- 24H CAMPUS STATUSES & ANNOUNCEMENTS ---

    fun observeStatuses(uid: String, collegeId: String): Flow<List<CampusStatus>> = flow {
        if (uid.isBlank() || collegeId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "statuses"
        emitAll(
            db.collection(path)
                .whereEqualTo("collegeId", collegeId)
                .snapshots()
                .map { snap ->
                    val nowMs = System.currentTimeMillis()
                    snap.toObjects(CampusStatus::class.java, ServerTimestampBehavior.ESTIMATE)
                        .filter { status ->
                            val expMs = status.expiresAt?.toDate()?.time ?: Long.MAX_VALUE
                            expMs > nowMs
                        }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeStatusViews(uid: String, statusId: String): Flow<List<StatusView>> = flow {
        if (uid.isBlank() || statusId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "statuses/$statusId/views"
        emitAll(
            db.collection("statuses").document(statusId).collection("views")
                .whereEqualTo("authorUid", uid)
                .snapshots()
                .map { snap -> snap.toObjects(StatusView::class.java, ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun postStatus(
        me: UserAccount,
        text: String,
        audience: StatusAudience,
        announcementKind: AnnouncementKind,
        mediaType: StatusMediaType,
        backgroundColorHex: String,
        mediaBase64: String?
    ): Result<Unit> = try {
        val uid = requireUserId()
        require(text.trim().isNotEmpty() || mediaBase64 != null) { "Add status text or an image." }
        val statusId = "st_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val expiresAt = Timestamp(Date(System.currentTimeMillis() + 24L * 60 * 60 * 1000))
        val effectiveKind = if (announcementKind == AnnouncementKind.OFFICIAL_ANNOUNCEMENT && me.accountType != AccountType.FACULTY.name && me.role != "ADMIN") {
            AnnouncementKind.PERSONAL
        } else announcementKind

        val payload = mapOf(
            "authorUid" to uid,
            "authorUsername" to me.username,
            "authorAccountType" to me.accountType,
            "collegeId" to me.collegeId,
            "branch" to me.branch,
            "audience" to audience.name,
            "announcementKind" to effectiveKind.name,
            "mediaType" to mediaType.name,
            "text" to text.trim().take(1000),
            "backgroundColorHex" to backgroundColorHex,
            "mediaBase64" to mediaBase64,
            "viewerCount" to 0L,
            "expiresAt" to expiresAt,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>

        db.collection("statuses").document(statusId).set(payload).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "statuses")
        Result.failure(e)
    }

    suspend fun recordStatusView(status: CampusStatus, me: UserAccount, reactionEmoji: String? = null): Result<Unit> = try {
        val uid = requireUserId()
        val viewRef = db.collection("statuses").document(status.id).collection("views").document(uid)
        val snap = viewRef.get().await()
        val viewPayload = mapOf(
            "statusId" to status.id,
            "authorUid" to status.authorUid,
            "viewerUid" to uid,
            "viewerUsername" to me.username,
            "reactionEmoji" to reactionEmoji,
            "viewedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>

        val batch = db.batch()
        batch.set(viewRef, viewPayload)
        if (!snap.exists() && status.authorUid != uid) {
            batch.update(
                db.collection("statuses").document(status.id),
                mapOf("viewerCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())
            )
        }
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "statuses/${status.id}/views")
        Result.failure(e)
    }

    suspend fun deleteStatus(statusId: String): Result<Unit> = try {
        requireUserId()
        db.collection("statuses").document(statusId).delete().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "statuses/$statusId")
        Result.failure(e)
    }

    // --- CAMPUS GROUPS & GROUP CHAT ---

    fun observeGroups(uid: String, collegeId: String): Flow<List<CampusGroup>> = flow {
        if (uid.isBlank() || collegeId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "groups"
        emitAll(
            db.collection(path)
                .whereEqualTo("collegeId", collegeId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CampusGroup::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { (it.lastMessageAt ?: it.createdAt)?.seconds ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeGroupMessages(uid: String, groupId: String): Flow<List<GroupMessage>> = flow {
        if (uid.isBlank() || groupId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "groups/$groupId/messages"
        emitAll(
            db.collection("groups").document(groupId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GroupMessage::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun createGroup(
        me: UserAccount,
        name: String,
        description: String,
        category: String,
        branchRestriction: String,
        departmentRestriction: String,
        semesterRestriction: String,
        subject: String,
        privacy: GroupPrivacy,
        joinPolicy: GroupJoinPolicy
    ): Result<String> = try {
        val uid = requireUserId()
        require(name.trim().length >= 2) { "Group name must be at least 2 characters." }
        val groupId = "grp_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        db.collection("groups").document(groupId).set(
            mapOf(
                "name" to name.trim().take(80),
                "description" to description.trim().take(400),
                "category" to category.trim().take(40),
                "collegeId" to me.collegeId,
                "branchRestriction" to branchRestriction.trim().take(80),
                "departmentRestriction" to departmentRestriction.trim().take(80),
                "semesterRestriction" to semesterRestriction.trim().take(30),
                "subject" to subject.trim().take(80),
                "privacy" to privacy.name,
                "joinPolicy" to joinPolicy.name,
                "creatorUid" to uid,
                "adminUids" to listOf(uid),
                "memberUids" to listOf(uid),
                "pendingRequestUids" to emptyList<String>(),
                "invitedUids" to emptyList<String>(),
                "memberCount" to 1L,
                "lastMessageText" to "Group created by @${me.username}",
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(groupId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "groups")
        Result.failure(e)
    }

    suspend fun joinPublicGroup(group: CampusGroup): Result<Unit> = try {
        val uid = requireUserId()
        val nextMembers = (group.memberUids + uid).distinct()
        db.collection("groups").document(group.id).update(
            mapOf(
                "memberUids" to nextMembers,
                "memberCount" to nextMembers.size.toLong(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "groups/${group.id}")
        Result.failure(e)
    }

    suspend fun requestJoinGroup(group: CampusGroup, me: UserAccount, cancel: Boolean = false): Result<Unit> = try {
        val uid = requireUserId()
        val next = if (cancel) group.pendingRequestUids - uid else (group.pendingRequestUids + uid).distinct()
        db.collection("groups").document(group.id).update(
            mapOf("pendingRequestUids" to next, "updatedAt" to FieldValue.serverTimestamp())
        ).await()
        if (!cancel) {
            group.adminUids.take(3).forEach { adminUid ->
                campusRepository.createNotification(
                    targetUid = adminUid,
                    type = "GROUP_REQUEST",
                    title = "Group Join Request",
                    body = "@${me.username} requested to join ${group.name}.",
                    actorUid = uid,
                    actorUsername = me.username,
                    targetId = group.id
                )
            }
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "groups/${group.id}")
        Result.failure(e)
    }

    suspend fun reviewGroupJoinRequest(group: CampusGroup, applicantUid: String, approve: Boolean, me: UserAccount): Result<Unit> = try {
        val uid = requireUserId()
        val nextPending = group.pendingRequestUids - applicantUid
        val nextMembers = if (approve) (group.memberUids + applicantUid).distinct() else group.memberUids
        db.collection("groups").document(group.id).update(
            mapOf(
                "pendingRequestUids" to nextPending,
                "memberUids" to nextMembers,
                "memberCount" to nextMembers.size.toLong(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        if (approve) {
            campusRepository.createNotification(
                targetUid = applicantUid,
                type = "GROUP_APPROVED",
                title = "Joined ${group.name}",
                body = "@${me.username} approved your request to join ${group.name}.",
                actorUid = uid,
                actorUsername = me.username,
                targetId = group.id
            )
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "groups/${group.id}")
        Result.failure(e)
    }

    suspend fun updateGroupMembership(group: CampusGroup, targetUid: String, remove: Boolean = false, toggleAdmin: Boolean = false): Result<Unit> = try {
        requireUserId()
        val nextMembers = if (remove) group.memberUids - targetUid else (group.memberUids + targetUid).distinct()
        val nextAdmins = when {
            remove -> (group.adminUids - targetUid).ifEmpty { listOf(group.creatorUid) }
            toggleAdmin && targetUid in group.adminUids -> (group.adminUids - targetUid).ifEmpty { listOf(group.creatorUid) }
            toggleAdmin -> (group.adminUids + targetUid).distinct()
            else -> group.adminUids
        }
        db.collection("groups").document(group.id).update(
            mapOf(
                "memberUids" to nextMembers,
                "adminUids" to nextAdmins,
                "memberCount" to nextMembers.size.toLong(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "groups/${group.id}")
        Result.failure(e)
    }

    suspend fun sendGroupMessage(
        group: CampusGroup,
        me: UserAccount,
        text: String,
        messageType: MessageType = MessageType.TEXT,
        attachmentName: String? = null,
        mediaBase64: String? = null,
        replyTo: GroupMessage? = null
    ): Result<Unit> = try {
        val uid = requireUserId()
        val trimmed = text.trim()
        require(trimmed.isNotEmpty() || mediaBase64 != null || attachmentName != null) { "Message cannot be empty." }
        val msgId = "gmsg_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val previewText = when (messageType) {
            MessageType.IMAGE -> if (trimmed.isNotBlank()) "📷 $trimmed" else "📷 Photo"
            MessageType.DOCUMENT -> "📎 ${attachmentName ?: "Document"}"
            MessageType.TEXT -> trimmed
        }.take(400)

        val msgPayload = mapOf(
            "groupId" to group.id,
            "senderUid" to uid,
            "senderUsername" to me.username,
            "memberUids" to group.memberUids,
            "text" to trimmed.take(4000),
            "messageType" to messageType.name,
            "attachmentName" to attachmentName?.take(160),
            "mediaBase64" to mediaBase64,
            "replyToMessageId" to replyTo?.id,
            "replyToPreview" to replyTo?.let { "@${it.senderUsername}: ${it.text.ifBlank { it.messageType }.take(80)}" },
            "reactions" to emptyMap<String, String>(),
            "readBy" to listOf(uid),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>

        val batch = db.batch()
        batch.set(db.collection("groups").document(group.id).collection("messages").document(msgId), msgPayload)
        batch.update(
            db.collection("groups").document(group.id),
            mapOf(
                "lastMessageText" to "@${me.username}: $previewText".take(400),
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "groups/${group.id}/messages")
        Result.failure(e)
    }

    suspend fun toggleGroupReaction(groupId: String, message: GroupMessage, emoji: String): Result<Unit> = try {
        val uid = requireUserId()
        val next = message.reactions.toMutableMap()
        if (next[uid] == emoji) next.remove(uid) else next[uid] = emoji
        db.collection("groups").document(groupId).collection("messages").document(message.id)
            .update(mapOf("reactions" to next, "updatedAt" to FieldValue.serverTimestamp()))
            .await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "groups/$groupId/messages/${message.id}")
        Result.failure(e)
    }
}
