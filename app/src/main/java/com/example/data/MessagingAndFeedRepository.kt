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

    private suspend fun isAcceptedConnection(uid: String, peerUid: String): Boolean {
        val connReqId = CampusCrypto.deterministicPairId("conn", uid, peerUid)
        val connSnap = db.collection("connection_requests").document(connReqId).get().await()
        if (connSnap.exists() && connSnap.getString("status") == ConnectionStatus.ACCEPTED.name) {
            return true
        }
        val myConn = db.collection("connections").document(uid).get().await()
        val peerConn = db.collection("connections").document(peerUid).get().await()
        val myList = (myConn.get("connectedUserIds") as? List<*>)?.filterIsInstance<String>().orEmpty()
        val peerList = (peerConn.get("connectedUserIds") as? List<*>)?.filterIsInstance<String>().orEmpty()
        return peerUid in myList && uid in peerList
    }

    private suspend fun isBlockedByMe(uid: String, peerUid: String): Boolean =
        db.collection("users").document(uid).collection("blocked_users").document(peerUid).get().await().exists()

    suspend fun openOrCreateConversation(me: UserAccount, peer: DirectoryProfile): Result<String> = try {
        val uid = requireUserId()
        require(uid != peer.userId) { "Cannot start a private chat with yourself." }
        require(!isBlockedByMe(uid, peer.userId)) {
            "You blocked @${peer.username}. Unblock them in Privacy & Blocked Users to chat."
        }
        require(isAcceptedConnection(uid, peer.userId)) {
            "Connect with @${peer.username} and wait for acceptance before starting a private chat."
        }
        val convId = CampusCrypto.deterministicPairId("dm", uid, peer.userId)
        val ref = db.collection("conversations").document(convId)
        val snap = ref.get().await()
        val expectedParticipants = listOf(uid, peer.userId).sorted()
        if (!snap.exists()) {
            ref.set(
                mapOf(
                    "participantUids" to expectedParticipants,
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
            val repairs = mutableMapOf<String, Any>()
            if (uid in existingDeleted) {
                repairs["deletedBy"] = existingDeleted - uid
            }
            if (snap.getString("collegeId").isNullOrBlank()) {
                repairs["collegeId"] = me.collegeId
            }
            if (snap.getTimestamp("createdAt") == null) {
                repairs["createdAt"] = FieldValue.serverTimestamp()
            }
            val existingNames = (snap.get("participantNames") as? Map<*, *>)
                ?.entries?.associate { it.key.toString() to it.value.toString() }
                ?.toMutableMap() ?: mutableMapOf()
            if (existingNames[uid] != me.username || existingNames[peer.userId] != peer.username) {
                existingNames[uid] = me.username
                existingNames[peer.userId] = peer.username
                repairs["participantNames"] = existingNames
            }
            val existingTypes = (snap.get("participantTypes") as? Map<*, *>)
                ?.entries?.associate { it.key.toString() to it.value.toString() }
                ?.toMutableMap() ?: mutableMapOf()
            if (existingTypes[uid] != me.accountType || existingTypes[peer.userId] != peer.accountType) {
                existingTypes[uid] = me.accountType
                existingTypes[peer.userId] = peer.accountType
                repairs["participantTypes"] = existingTypes
            }
            if (repairs.isNotEmpty()) {
                repairs["updatedAt"] = FieldValue.serverTimestamp()
                ref.update(repairs).await()
            }
        }
        Result.success(convId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "conversations")
        val fsEx = generateSequence(e as Throwable) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        val mapped = if (fsEx?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            IllegalStateException("Unable to open chat with @${peer.username}. Check that you are still connected and neither user has blocked the other.", e)
        } else e
        Result.failure(mapped)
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
        require(conversation.id.isNotBlank() && conversation.participantUids.size == 2 && uid in conversation.participantUids) {
            "Invalid conversation participants."
        }
        val peerUid = conversation.peerUid(uid)
        val peerUsername = conversation.peerUsername(uid)
        require(peerUid.isNotBlank() && peerUid != uid) { "Invalid conversation recipient." }
        if (isBlockedByMe(uid, peerUid)) {
            throw IllegalStateException("You blocked @$peerUsername. Unblock them in Privacy & Blocked Users to send messages.")
        }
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
        val prev = (currentUnread[peerUid] as? Number)?.toLong() ?: 0L
        currentUnread[peerUid] = prev + 1L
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

        if (peerUid !in conversation.mutedBy) {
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
        val fsEx = generateSequence(e as Throwable) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        val mapped = if (fsEx?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            val peerName = conversation.peerUsername(auth.currentUser?.uid.orEmpty())
            val stillConnected = runCatching {
                val uid = auth.currentUser?.uid.orEmpty()
                val peerUid = conversation.peerUid(uid)
                uid.isNotBlank() && peerUid.isNotBlank() && isAcceptedConnection(uid, peerUid)
            }.getOrDefault(false)
            if (!stillConnected) {
                IllegalStateException("Cannot send message: your connection with @$peerName is no longer active.", e)
            } else {
                IllegalStateException("Message could not be delivered — @$peerName may have blocked messages or restricted access.", e)
            }
        } else e
        Result.failure(mapped)
    }

    suspend fun markConversationDelivered(conversationId: String) {
        val uid = auth.currentUser?.uid ?: return
        if (conversationId.isBlank()) return
        try {
            val snap = db.collection("conversations").document(conversationId).collection("messages")
                .whereArrayContains("participantUids", uid)
                .get()
                .await()
            val pending = snap.toObjects(ChatMessage::class.java)
                .filter { it.senderUid != uid && uid !in it.deliveredTo }
                .takeLast(20)
            if (pending.isEmpty()) return
            val batch = db.batch()
            pending.forEach { msg ->
                val nextDelivered = (msg.deliveredTo + uid).filter { it in msg.participantUids }.distinct()
                batch.update(
                    db.collection("conversations").document(conversationId).collection("messages").document(msg.id),
                    mapOf("deliveredTo" to nextDelivered, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            batch.commit().await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Delivery receipts are best-effort
        }
    }

    suspend fun markConversationRead(
        conversation: Conversation,
        messages: List<ChatMessage>,
        readReceiptsEnabled: Boolean = true
    ): Result<Unit> = try {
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

        val toUpdate = messages.filter { msg ->
            msg.senderUid != uid && (uid !in msg.deliveredTo || (readReceiptsEnabled && uid !in msg.readBy))
        }.takeLast(20)

        toUpdate.forEach { msg ->
            val ref = db.collection("conversations").document(conversation.id).collection("messages").document(msg.id)
            val nextDelivered = (msg.deliveredTo + uid).filter { it in msg.participantUids }.distinct()
            val updates = mutableMapOf<String, Any>(
                "deliveredTo" to nextDelivered,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (readReceiptsEnabled && uid !in msg.readBy) {
                updates["readBy"] = (msg.readBy + uid).filter { it in msg.participantUids }.distinct()
            }
            batch.update(ref, updates)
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
                    "mediaBase64" to null,
                    "attachmentName" to null,
                    "attachmentMime" to null,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            ref.update(
                mapOf(
                    "deletedForUids" to (message.deletedForUids + uid).filter { it in message.participantUids }.distinct(),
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

    fun observeOwnerStatusViews(uid: String): Flow<List<StatusView>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "status_views"
        emitAll(
            db.collection(path)
                .whereEqualTo("authorUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(StatusView::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.viewedAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeOwnerStatusReactions(uid: String): Flow<List<StatusReaction>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "status_reactions"
        emitAll(
            db.collection(path)
                .whereEqualTo("authorUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(StatusReaction::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeMyStatusReactions(uid: String): Flow<Map<String, StatusReaction>> = flow {
        if (uid.isBlank()) {
            emit(emptyMap())
            return@flow
        }
        val path = "status_reactions"
        emitAll(
            db.collection(path)
                .whereEqualTo("userId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(StatusReaction::class.java, ServerTimestampBehavior.ESTIMATE)
                        .associateBy { it.statusId }
                }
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
        mediaBase64: String? = null,
        mediaUrl: String? = null
    ): Result<Unit> = try {
        val uid = requireUserId()
        val cleanText = text.trim()
        val cleanUrl = mediaUrl?.trim()?.takeIf { it.isNotBlank() }
        require(cleanText.isNotEmpty() || !mediaBase64.isNullOrBlank() || cleanUrl != null) {
            "Add status text, an image, or a video."
        }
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
            "text" to cleanText.take(1000),
            "backgroundColorHex" to backgroundColorHex,
            "mediaBase64" to mediaBase64,
            "mediaUrl" to cleanUrl,
            "viewerCount" to 0L,
            "reactionCount" to 0L,
            "clapCount" to 0L,
            "fireCount" to 0L,
            "heartCount" to 0L,
            "graduationCount" to 0L,
            "expiresAt" to expiresAt,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>

        db.collection("statuses").document(statusId).set(payload).await()

        // Best-effort status notifications for accepted connections and eligible branch members
        try {
            val recipientUids = linkedSetOf<String>()
            val blockedSnap = db.collection("users").document(uid).collection("blocked_users").get().await()
            val myBlocked = blockedSnap.documents.map { it.id }.toSet()

            if (audience == StatusAudience.CONNECTIONS || audience == StatusAudience.CONNECTIONS_AND_BRANCH || audience == StatusAudience.CENTRAL) {
                val connSnap = db.collection("connections").document(uid).get().await()
                val connected = (connSnap.get("connectedUserIds") as? List<*>)?.filterIsInstance<String>().orEmpty()
                recipientUids.addAll(connected)
            }

            if (audience == StatusAudience.BRANCH || audience == StatusAudience.CONNECTIONS_AND_BRANCH || audience == StatusAudience.CENTRAL) {
                val dirSnap = db.collection("directory_profiles")
                    .whereEqualTo("collegeId", me.collegeId)
                    .whereEqualTo("accountSuspended", false)
                    .get()
                    .await()
                dirSnap.toObjects(DirectoryProfile::class.java).forEach { profile ->
                    if (profile.userId != uid &&
                        profile.branch == me.branch &&
                        (audience != StatusAudience.BRANCH || profile.accountType == AccountType.STUDENT.name)
                    ) {
                        recipientUids.add(profile.userId)
                    }
                }
            }

            val preview = when (mediaType) {
                StatusMediaType.IMAGE -> if (cleanText.isNotBlank()) "📷 $cleanText" else "Shared a photo status"
                StatusMediaType.VIDEO, StatusMediaType.VIDEO_LINK -> if (cleanText.isNotBlank()) "🎬 $cleanText" else "Shared a video status"
                StatusMediaType.TEXT -> cleanText.take(120)
            }

            recipientUids
                .filter { it != uid && it !in myBlocked }
                .take(25)
                .forEach { targetUid ->
                    campusRepository.createNotification(
                        targetUid = targetUid,
                        type = "STATUS_POST",
                        title = "@${me.username} posted a status",
                        body = preview,
                        actorUid = uid,
                        actorUsername = me.username,
                        targetId = statusId
                    )
                }
        } catch (_: Exception) {
            // Non-blocking notification fan-out
        }

        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "statuses")
        Result.failure(e)
    }

    suspend fun recordStatusView(status: CampusStatus, me: UserAccount): Result<Unit> = try {
        val uid = requireUserId()
        if (uid == status.authorUid) {
            return Result.success(Unit)
        }
        val viewDocId = "${status.id}_$uid"
        val viewRef = db.collection("status_views").document(viewDocId)
        val statusRef = db.collection("statuses").document(status.id)

        db.runTransaction { tx ->
            val existingView = tx.get(viewRef)
            val statusSnap = tx.get(statusRef)
            if (!statusSnap.exists() || existingView.exists()) {
                return@runTransaction
            }
            val currentViewerCount = (statusSnap.get("viewerCount") as? Number)?.toLong() ?: 0L
            val viewPayload = mapOf(
                "statusId" to status.id,
                "authorUid" to status.authorUid,
                "viewerId" to uid,
                "viewerUsername" to me.username,
                "viewerAccountType" to me.accountType,
                "viewerDepartment" to me.department,
                "viewerBranch" to me.branch,
                "viewedAt" to FieldValue.serverTimestamp()
            )
            tx.set(viewRef, viewPayload)
            tx.update(
                statusRef,
                mapOf(
                    "viewerCount" to currentViewerCount + 1L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }.await()

        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "status_views/${status.id}_${auth.currentUser?.uid}")
        Result.failure(e)
    }

    suspend fun toggleStatusReaction(
        status: CampusStatus,
        me: UserAccount,
        reactionType: StatusReactionType
    ): Result<String> = try {
        val uid = requireUserId()
        require(uid != status.authorUid) { "Status owners cannot react to their own status." }
        val reactionDocId = "${status.id}_$uid"
        val reactRef = db.collection("status_reactions").document(reactionDocId)
        val statusRef = db.collection("statuses").document(status.id)

        val outcome = db.runTransaction { tx ->
            val reactSnap = tx.get(reactRef)
            val statusSnap = tx.get(statusRef)
            if (!statusSnap.exists()) {
                throw IllegalStateException("Status is no longer available.")
            }

            var totalReactions = (statusSnap.get("reactionCount") as? Number)?.toLong() ?: 0L
            var clapCount = (statusSnap.get("clapCount") as? Number)?.toLong() ?: 0L
            var fireCount = (statusSnap.get("fireCount") as? Number)?.toLong() ?: 0L
            var heartCount = (statusSnap.get("heartCount") as? Number)?.toLong() ?: 0L
            var graduationCount = (statusSnap.get("graduationCount") as? Number)?.toLong() ?: 0L

            fun adjust(type: StatusReactionType, delta: Long) {
                when (type) {
                    StatusReactionType.CLAP -> clapCount = (clapCount + delta).coerceAtLeast(0L)
                    StatusReactionType.FIRE -> fireCount = (fireCount + delta).coerceAtLeast(0L)
                    StatusReactionType.HEART -> heartCount = (heartCount + delta).coerceAtLeast(0L)
                    StatusReactionType.GRADUATION -> graduationCount = (graduationCount + delta).coerceAtLeast(0L)
                }
            }

            val oldType = if (reactSnap.exists()) {
                StatusReactionType.fromRaw(reactSnap.getString("reactionType"))
            } else null

            val action = when {
                oldType == reactionType -> {
                    tx.delete(reactRef)
                    totalReactions = (totalReactions - 1L).coerceAtLeast(0L)
                    adjust(reactionType, -1L)
                    "REMOVED"
                }
                oldType != null -> {
                    tx.update(
                        reactRef,
                        mapOf(
                            "reactionType" to reactionType.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    adjust(oldType, -1L)
                    adjust(reactionType, 1L)
                    "CHANGED"
                }
                else -> {
                    tx.set(
                        reactRef,
                        mapOf(
                            "statusId" to status.id,
                            "authorUid" to status.authorUid,
                            "userId" to uid,
                            "username" to me.username,
                            "reactionType" to reactionType.name,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    totalReactions += 1L
                    adjust(reactionType, 1L)
                    "ADDED"
                }
            }

            tx.update(
                statusRef,
                mapOf(
                    "reactionCount" to totalReactions,
                    "clapCount" to clapCount,
                    "fireCount" to fireCount,
                    "heartCount" to heartCount,
                    "graduationCount" to graduationCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            action
        }.await()

        if (outcome == "ADDED" || outcome == "CHANGED") {
            try {
                campusRepository.createNotification(
                    targetUid = status.authorUid,
                    type = "STATUS_REACTION",
                    title = "@${me.username} reacted to your status",
                    body = "${reactionType.emoji} ${reactionType.label} on your status update.",
                    actorUid = uid,
                    actorUsername = me.username,
                    targetId = status.id
                )
            } catch (_: Exception) {
                // Non-blocking notification
            }
        }

        Result.success(outcome)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "status_reactions/${status.id}_${auth.currentUser?.uid}")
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
