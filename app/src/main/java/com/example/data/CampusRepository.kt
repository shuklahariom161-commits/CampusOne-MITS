package com.example.data

import android.content.Context
import android.os.Build
import com.example.R
import com.google.firebase.Firebase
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
import java.util.UUID

class CampusRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing CampusOne.")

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

    fun observeMyAccount(uid: String): Flow<UserAccount?> = flow {
        if (uid.isBlank()) return@flow
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid).snapshots()
                .map { snap ->
                    if (snap.exists()) snap.toObject(UserAccount::class.java, ServerTimestampBehavior.ESTIMATE)
                    else null
                }
                .logFirestoreErrors(OperationType.GET, path, uid)
        )
    }

    fun observeColleges(uid: String): Flow<List<CollegeInfo>> = flow {
        if (uid.isBlank()) return@flow
        emitAll(
            db.collection("colleges").snapshots()
                .map { snap ->
                    val remote = snap.toObjects(CollegeInfo::class.java, ServerTimestampBehavior.ESTIMATE)
                    if (remote.isEmpty()) CollegeCatalog.defaultColleges else remote
                }
                .logFirestoreErrors(OperationType.LIST, "colleges", uid)
        )
    }

    fun observeDirectoryProfiles(uid: String, collegeId: String): Flow<List<DirectoryProfile>> = flow {
        if (uid.isBlank() || collegeId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "directory_profiles"
        emitAll(
            db.collection(path)
                .whereEqualTo("collegeId", collegeId)
                .whereEqualTo("accountSuspended", false)
                .snapshots()
                .map { snap ->
                    snap.toObjects(DirectoryProfile::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.usernameLower }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeConnectionsAndRequests(uid: String): Flow<List<ConnectionRequest>> = flow {
        if (uid.isBlank()) return@flow
        val path = "connection_requests"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ConnectionRequest::class.java, ServerTimestampBehavior.ESTIMATE)
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeUserConnections(uid: String): Flow<UserConnections?> = flow {
        if (uid.isBlank()) return@flow
        val path = "connections/$uid"
        emitAll(
            db.collection("connections").document(uid).snapshots()
                .map { snap ->
                    if (snap.exists()) snap.toObject(UserConnections::class.java, ServerTimestampBehavior.ESTIMATE)
                    else null
                }
                .logFirestoreErrors(OperationType.GET, path, uid)
        )
    }

    fun observeBlockedUsers(uid: String): Flow<List<BlockedUser>> = flow {
        if (uid.isBlank()) return@flow
        val path = "users/$uid/blocked_users"
        emitAll(
            db.collection("users").document(uid).collection("blocked_users").snapshots()
                .map { snap -> snap.toObjects(BlockedUser::class.java, ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeDevices(uid: String): Flow<List<LinkedDevice>> = flow {
        if (uid.isBlank()) return@flow
        val path = "users/$uid/devices"
        emitAll(
            db.collection("users").document(uid).collection("devices").snapshots()
                .map { snap -> snap.toObjects(LinkedDevice::class.java, ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeNotifications(uid: String): Flow<List<AppNotification>> = flow {
        if (uid.isBlank()) return@flow
        val path = "users/$uid/notifications"
        emitAll(
            db.collection("users").document(uid).collection("notifications").snapshots()
                .map { snap ->
                    snap.toObjects(AppNotification::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeMyReports(uid: String): Flow<List<ModerationReport>> = flow {
        if (uid.isBlank()) return@flow
        val path = "reports"
        emitAll(
            db.collection(path)
                .whereEqualTo("reporterUid", uid)
                .snapshots()
                .map { snap -> snap.toObjects(ModerationReport::class.java, ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeAdminReports(uid: String): Flow<List<ModerationReport>> = flow {
        if (uid.isBlank()) return@flow
        emitAll(
            db.collection("reports").snapshots()
                .map { snap ->
                    snap.toObjects(ModerationReport::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "reports", uid)
        )
    }

    fun observeAllUsersForAdmin(uid: String): Flow<List<UserAccount>> = flow {
        if (uid.isBlank()) return@flow
        emitAll(
            db.collection("users").snapshots()
                .map { snap ->
                    snap.toObjects(UserAccount::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "users", uid)
        )
    }

    fun observeAuditLogs(uid: String): Flow<List<AuditLog>> = flow {
        if (uid.isBlank()) return@flow
        emitAll(
            db.collection("audit_logs").snapshots()
                .map { snap ->
                    snap.toObjects(AuditLog::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "audit_logs", uid)
        )
    }

    suspend fun completeRegistration(
        username: String,
        realName: String,
        collegeEmail: String,
        collegeEmailVerified: Boolean,
        accountType: AccountType,
        college: CollegeInfo,
        branch: String,
        department: String,
        semester: String,
        enrollmentNumber: String,
        facultyDesignation: String
    ): Result<Unit> = try {
        val uid = requireUserId()
        val authEmail = auth.currentUser?.email ?: collegeEmail
        val cleanUsername = username.trim()
        require(cleanUsername.matches(Regex("^[a-zA-Z0-9._]{3,30}$"))) {
            "Username must be 3-30 characters using letters, numbers, '.' or '_'."
        }
        require(realName.trim().isNotEmpty()) { "Real name is required for campus verification." }

        val existing = db.collection("directory_profiles")
            .whereEqualTo("collegeId", college.id)
            .whereEqualTo("accountSuspended", false)
            .whereEqualTo("usernameLower", cleanUsername.lowercase())
            .get()
            .await()
        val conflict = existing.documents.any { it.id != uid }
        require(!conflict) { "Username @$cleanUsername is already taken at ${college.shortName}." }

        val isDomainApproved = CollegeCatalog.isApprovedDomain(collegeEmail, college)
        val verification = if (isDomainApproved && collegeEmailVerified) {
            VerificationStatus.VERIFIED.name
        } else {
            VerificationStatus.PENDING.name
        }

        val enrollmentHash = if (accountType == AccountType.STUDENT) {
            CampusCrypto.enrollmentLookupHash(college.id, enrollmentNumber)
        } else ""
        val emailHash = CampusCrypto.emailLookupHash(college.id, collegeEmail)

        val userPayload = mapOf(
            "userId" to uid,
            "username" to cleanUsername,
            "realName" to realName.trim().take(80),
            "email" to authEmail.take(120),
            "collegeEmail" to collegeEmail.trim().take(120),
            "collegeEmailVerified" to collegeEmailVerified,
            "accountType" to accountType.name,
            "collegeId" to college.id,
            "collegeName" to college.name.take(120),
            "branch" to branch.trim().take(80),
            "department" to department.trim().take(80),
            "semester" to semester.trim().take(30),
            "enrollmentNumber" to enrollmentNumber.trim().take(40),
            "facultyDesignation" to facultyDesignation.trim().take(60),
            "verificationStatus" to verification,
            "showRealName" to false,
            "bio" to "",
            "onlineVisibility" to OnlineVisibility.EVERYONE.name,
            "readReceiptsEnabled" to true,
            "profileVisibility" to ProfileVisibility.CAMPUS.name,
            "connectionPrivacy" to ConnectionPrivacy.EVERYONE.name,
            "statusPrivacy" to StatusAudience.CONNECTIONS_AND_BRANCH.name,
            "notifyDm" to true,
            "notifyGroups" to true,
            "notifyStatuses" to true,
            "notifyConnections" to true,
            "notifyAnnouncements" to true,
            "notifyPreviews" to true,
            "role" to "USER",
            "accountSuspended" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        val directoryPayload = mapOf(
            "userId" to uid,
            "username" to cleanUsername,
            "usernameLower" to cleanUsername.lowercase(),
            "visibleName" to "",
            "showRealName" to false,
            "accountType" to accountType.name,
            "collegeId" to college.id,
            "collegeName" to college.name.take(120),
            "branch" to branch.trim().take(80),
            "department" to department.trim().take(80),
            "semester" to semester.trim().take(30),
            "facultyDesignation" to facultyDesignation.trim().take(60),
            "enrollmentLookupHash" to enrollmentHash,
            "emailLookupHash" to emailHash,
            "verificationStatus" to verification,
            "bio" to "",
            "onlineNow" to true,
            "lastSeenAt" to FieldValue.serverTimestamp(),
            "onlineVisibility" to OnlineVisibility.EVERYONE.name,
            "readReceiptsEnabled" to true,
            "profileVisibility" to ProfileVisibility.CAMPUS.name,
            "connectionPrivacy" to ConnectionPrivacy.EVERYONE.name,
            "accountSuspended" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        val connectionsPayload = mapOf(
            "userId" to uid,
            "connectedUserIds" to emptyList<String>(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        val batch = db.batch()
        batch.set(db.collection("users").document(uid), userPayload)
        batch.set(db.collection("directory_profiles").document(uid), directoryPayload)
        batch.set(db.collection("connections").document(uid), connectionsPayload)
        batch.commit().await()
        registerCurrentDevice(uid)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "users/${auth.currentUser?.uid}")
        Result.failure(e)
    }

    suspend fun registerCurrentDevice(uidParam: String? = null): Result<Unit> = try {
        val uid = uidParam ?: requireUserId()
        val deviceId = "android_${Build.MODEL.replace(Regex("[^a-zA-Z0-9]"), "_").take(24)}"
        val ref = db.collection("users").document(uid).collection("devices").document(deviceId)
        val snap = ref.get().await()
        if (snap.exists()) {
            ref.update(
                mapOf(
                    "sessionActive" to true,
                    "lastActiveAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "deviceName" to "${Build.MANUFACTURER} ${Build.MODEL}".take(80),
                    "deviceType" to "Mobile",
                    "platform" to "Android ${Build.VERSION.RELEASE}",
                    "sessionActive" to true,
                    "lastActiveAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "users/${auth.currentUser?.uid}/devices")
        Result.failure(e)
    }

    suspend fun revokeDevice(deviceId: String): Result<Unit> = try {
        val uid = requireUserId()
        db.collection("users").document(uid).collection("devices").document(deviceId).delete().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "users/${auth.currentUser?.uid}/devices/$deviceId")
        Result.failure(e)
    }

    suspend fun updateProfile(
        current: UserAccount,
        newUsername: String,
        bio: String,
        showRealName: Boolean,
        avatarBase64: String?
    ): Result<Unit> = try {
        val uid = requireUserId()
        check(uid == current.userId)
        val cleanUsername = newUsername.trim()
        require(cleanUsername.matches(Regex("^[a-zA-Z0-9._]{3,30}$"))) {
            "Username must be 3-30 characters (letters, numbers, '.', '_')."
        }
        if (cleanUsername.lowercase() != current.username.lowercase()) {
            val dup = db.collection("directory_profiles")
                .whereEqualTo("collegeId", current.collegeId)
                .whereEqualTo("accountSuspended", false)
                .whereEqualTo("usernameLower", cleanUsername.lowercase())
                .get()
                .await()
            require(dup.documents.none { it.id != uid }) { "Username @$cleanUsername is already taken." }
        }

        val visibleName = if (showRealName) current.realName else ""
        val userUpdate = mapOf<String, Any?>(
            "username" to cleanUsername,
            "bio" to bio.trim().take(200),
            "showRealName" to showRealName,
            "avatarBase64" to avatarBase64,
            "updatedAt" to FieldValue.serverTimestamp()
        )

        val dirUpdate = mapOf<String, Any?>(
            "username" to cleanUsername,
            "usernameLower" to cleanUsername.lowercase(),
            "visibleName" to visibleName,
            "showRealName" to showRealName,
            "bio" to bio.trim().take(200),
            "avatarBase64" to avatarBase64,
            "updatedAt" to FieldValue.serverTimestamp()
        )

        val batch = db.batch()
        batch.update(db.collection("users").document(uid), userUpdate)
        batch.update(db.collection("directory_profiles").document(uid), dirUpdate)
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
        Result.failure(e)
    }

    suspend fun updatePrivacyAndNotifications(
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
    ): Result<Unit> = try {
        val uid = requireUserId()
        val batch = db.batch()
        batch.update(
            db.collection("users").document(uid),
            mapOf(
                "onlineVisibility" to onlineVisibility.name,
                "readReceiptsEnabled" to readReceiptsEnabled,
                "profileVisibility" to profileVisibility.name,
                "connectionPrivacy" to connectionPrivacy.name,
                "statusPrivacy" to statusPrivacy.name,
                "notifyDm" to notifyDm,
                "notifyGroups" to notifyGroups,
                "notifyStatuses" to notifyStatuses,
                "notifyConnections" to notifyConnections,
                "notifyAnnouncements" to notifyAnnouncements,
                "notifyPreviews" to notifyPreviews,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.update(
            db.collection("directory_profiles").document(uid),
            mapOf(
                "onlineVisibility" to onlineVisibility.name,
                "readReceiptsEnabled" to readReceiptsEnabled,
                "profileVisibility" to profileVisibility.name,
                "connectionPrivacy" to connectionPrivacy.name,
                "onlineNow" to (onlineVisibility != OnlineVisibility.NOBODY),
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
        Result.failure(e)
    }

    suspend fun updatePresence(online: Boolean, onlineVisibility: OnlineVisibility) {
        val uid = auth.currentUser?.uid ?: return
        try {
            val effectiveOnline = online && onlineVisibility != OnlineVisibility.NOBODY
            db.collection("directory_profiles").document(uid).update(
                mapOf(
                    "onlineNow" to effectiveOnline,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Presence update is best-effort
        }
    }

    suspend fun ensureConnectionsAndProfileHashes(account: UserAccount) {
        val uid = auth.currentUser?.uid ?: return
        if (uid != account.userId) return
        try {
            val connRef = db.collection("connections").document(uid)
            val connSnap = connRef.get().await()
            if (!connSnap.exists()) {
                connRef.set(
                    mapOf(
                        "userId" to uid,
                        "connectedUserIds" to emptyList<String>(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val dirRef = db.collection("directory_profiles").document(uid)
            val dirSnap = dirRef.get().await()
            if (dirSnap.exists() && dirSnap.getString("emailLookupHash").isNullOrBlank() && account.collegeEmail.isNotBlank()) {
                dirRef.update(
                    mapOf(
                        "emailLookupHash" to CampusCrypto.emailLookupHash(account.collegeId, account.collegeEmail),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Non-blocking background sync
        }
    }

    suspend fun sendConnectionRequest(me: UserAccount, target: DirectoryProfile): Result<Unit> = try {
        val uid = requireUserId()
        require(uid != target.userId) { "You cannot connect with yourself." }
        require(me.collegeId == target.collegeId) { "You can only connect with members of ${me.collegeName}." }
        require(!me.accountSuspended && !target.accountSuspended) { "Account is suspended." }
        val reqId = CampusCrypto.deterministicPairId("conn", uid, target.userId)
        val participants = listOf(uid, target.userId).sorted()
        val ref = db.collection("connection_requests").document(reqId)
        val snap = ref.get().await()
        if (snap.exists()) {
            val currentStatus = snap.getString("status")
            if (currentStatus == ConnectionStatus.PENDING.name || currentStatus == ConnectionStatus.ACCEPTED.name) {
                return Result.success(Unit)
            }
            ref.update(
                mapOf(
                    "fromUid" to uid,
                    "fromUsername" to me.username,
                    "fromAccountType" to me.accountType,
                    "fromDepartment" to me.department,
                    "fromBranch" to me.branch,
                    "toUid" to target.userId,
                    "toUsername" to target.username,
                    "toAccountType" to target.accountType,
                    "toDepartment" to target.department,
                    "toBranch" to target.branch,
                    "status" to ConnectionStatus.PENDING.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            ref.set(
                mapOf(
                    "fromUid" to uid,
                    "fromUsername" to me.username,
                    "fromAccountType" to me.accountType,
                    "fromDepartment" to me.department,
                    "fromBranch" to me.branch,
                    "toUid" to target.userId,
                    "toUsername" to target.username,
                    "toAccountType" to target.accountType,
                    "toDepartment" to target.department,
                    "toBranch" to target.branch,
                    "collegeId" to me.collegeId,
                    "participantUids" to participants,
                    "status" to ConnectionStatus.PENDING.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
        createNotification(
            targetUid = target.userId,
            type = "CONNECTION_REQUEST",
            title = "New Connection Request",
            body = "@${me.username} sent you a connection request.",
            actorUid = uid,
            actorUsername = me.username,
            targetId = reqId
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "connection_requests")
        Result.failure(e)
    }

    suspend fun respondToConnectionRequest(
        request: ConnectionRequest,
        newStatus: ConnectionStatus,
        me: UserAccount
    ): Result<Unit> = try {
        val uid = requireUserId()
        val reqRef = db.collection("connection_requests").document(request.id)

        if (newStatus == ConnectionStatus.ACCEPTED) {
            val peerUid = request.fromUid
            val myConnRef = db.collection("connections").document(uid)
            val peerConnRef = db.collection("connections").document(peerUid)

            val newlyAccepted = db.runTransaction { tx ->
                // All reads must occur before writes inside a Firestore transaction
                val reqSnap = tx.get(reqRef)
                val myConnSnap = tx.get(myConnRef)
                val peerConnSnap = tx.get(peerConnRef)

                if (!reqSnap.exists()) {
                    throw IllegalStateException("Connection request no longer exists.")
                }
                if (reqSnap.getString("toUid") != uid) {
                    throw IllegalStateException("Only the receiver can accept this request.")
                }

                val currentStatus = reqSnap.getString("status")
                val myExisting = (myConnSnap.get("connectedUserIds") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                val peerExisting = (peerConnSnap.get("connectedUserIds") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()

                when (currentStatus) {
                    ConnectionStatus.ACCEPTED.name -> {
                        if (peerUid !in myExisting) {
                            tx.set(
                                myConnRef,
                                mapOf(
                                    "userId" to uid,
                                    "connectedUserIds" to (myExisting + peerUid).distinct(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                        if (uid !in peerExisting) {
                            tx.set(
                                peerConnRef,
                                mapOf(
                                    "userId" to peerUid,
                                    "connectedUserIds" to (peerExisting + uid).distinct(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                        false
                    }
                    ConnectionStatus.PENDING.name -> {
                        tx.update(
                            reqRef,
                            mapOf(
                                "status" to ConnectionStatus.ACCEPTED.name,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        tx.set(
                            myConnRef,
                            mapOf(
                                "userId" to uid,
                                "connectedUserIds" to (myExisting + peerUid).distinct(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        tx.set(
                            peerConnRef,
                            mapOf(
                                "userId" to peerUid,
                                "connectedUserIds" to (peerExisting + uid).distinct(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        true
                    }
                    else -> throw IllegalStateException("This request was already ${currentStatus?.lowercase() ?: "updated"}.")
                }
            }.await()

            if (newlyAccepted) {
                createNotification(
                    targetUid = request.fromUid,
                    type = "CONNECTION_ACCEPTED",
                    title = "Connection Request Accepted",
                    body = "@${me.username} accepted your request — you are now connected on CampusOne!",
                    actorUid = uid,
                    actorUsername = me.username,
                    targetId = request.id
                )
                createNotification(
                    targetUid = request.fromUid,
                    type = "CONNECTION_ESTABLISHED",
                    title = "New Connection Established",
                    body = "You and @${me.username} can now chat privately.",
                    actorUid = uid,
                    actorUsername = me.username,
                    targetId = request.id
                )
            }
        } else {
            db.runTransaction { tx ->
                val reqSnap = tx.get(reqRef)
                if (!reqSnap.exists()) return@runTransaction null
                val currentStatus = reqSnap.getString("status")
                if (currentStatus == newStatus.name) return@runTransaction null
                if (currentStatus != ConnectionStatus.PENDING.name) {
                    throw IllegalStateException("This request was already ${currentStatus?.lowercase() ?: "updated"}.")
                }
                tx.update(
                    reqRef,
                    mapOf(
                        "status" to newStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                null
            }.await()
            // Intentionally do NOT notify sender when a request is ignored, rejected, or cancelled
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val isFirestoreEx = generateSequence(e as Throwable) { it.cause }
            .any { it is FirebaseFirestoreException }
        if (isFirestoreEx || (e !is IllegalArgumentException && e !is IllegalStateException)) {
            handleFirestoreError(e, OperationType.UPDATE, "connection_requests/${request.id}")
        }
        Result.failure(e)
    }

    suspend fun removeConnection(requestId: String): Result<Unit> = try {
        val uid = requireUserId()
        val reqRef = db.collection("connection_requests").document(requestId)
        db.runTransaction { tx ->
            val reqSnap = tx.get(reqRef)
            val participants = (reqSnap.get("participantUids") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty()
            val peerUid = participants.firstOrNull { it != uid }
            val myConnRef = db.collection("connections").document(uid)
            val myConnSnap = tx.get(myConnRef)
            val peerConnRef = peerUid?.let { db.collection("connections").document(it) }
            val peerConnSnap = peerConnRef?.let { tx.get(it) }

            tx.delete(reqRef)
            if (myConnSnap.exists() && peerUid != null) {
                val myIds = (myConnSnap.get("connectedUserIds") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                tx.update(
                    myConnRef,
                    mapOf(
                        "connectedUserIds" to (myIds - peerUid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            if (peerConnSnap != null && peerConnSnap.exists()) {
                val peerIds = (peerConnSnap.get("connectedUserIds") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                tx.update(
                    peerConnRef,
                    mapOf(
                        "connectedUserIds" to (peerIds - uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            null
        }.await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "connection_requests/$requestId")
        Result.failure(e)
    }

    suspend fun blockUser(targetUid: String, targetUsername: String, reason: String = "Blocked by user"): Result<Unit> = try {
        val uid = requireUserId()
        val reqId = CampusCrypto.deterministicPairId("conn", uid, targetUid)
        val blockRef = db.collection("users").document(uid).collection("blocked_users").document(targetUid)
        val reqRef = db.collection("connection_requests").document(reqId)
        val myConnRef = db.collection("connections").document(uid)
        val peerConnRef = db.collection("connections").document(targetUid)

        db.runTransaction { tx ->
            val reqSnap = tx.get(reqRef)
            val myConnSnap = tx.get(myConnRef)
            val peerConnSnap = tx.get(peerConnRef)

            tx.set(
                blockRef,
                mapOf(
                    "userId" to uid,
                    "blockedUid" to targetUid,
                    "blockedUsername" to targetUsername.take(40),
                    "reason" to reason.take(200),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            if (reqSnap.exists()) {
                tx.delete(reqRef)
            }
            if (myConnSnap.exists()) {
                val myIds = (myConnSnap.get("connectedUserIds") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                if (targetUid in myIds) {
                    tx.update(
                        myConnRef,
                        mapOf(
                            "connectedUserIds" to (myIds - targetUid),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            if (peerConnSnap.exists()) {
                val peerIds = (peerConnSnap.get("connectedUserIds") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                if (uid in peerIds) {
                    tx.update(
                        peerConnRef,
                        mapOf(
                            "connectedUserIds" to (peerIds - uid),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            null
        }.await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "users/${auth.currentUser?.uid}/blocked_users/$targetUid")
        Result.failure(e)
    }

    suspend fun unblockUser(blockedUid: String): Result<Unit> = try {
        val uid = requireUserId()
        db.collection("users").document(uid).collection("blocked_users").document(blockedUid).delete().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "users/${auth.currentUser?.uid}/blocked_users/$blockedUid")
        Result.failure(e)
    }

    suspend fun createNotification(
        targetUid: String,
        type: String,
        title: String,
        body: String,
        actorUid: String,
        actorUsername: String,
        targetId: String = ""
    ) {
        if (targetUid.isBlank() || targetUid == actorUid) return
        try {
            val notifId = "notif_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            db.collection("users").document(targetUid).collection("notifications").document(notifId).set(
                mapOf(
                    "userId" to targetUid,
                    "type" to type.take(40),
                    "title" to title.take(120),
                    "body" to body.take(300),
                    "actorUid" to actorUid,
                    "actorUsername" to actorUsername.take(40),
                    "targetId" to targetId.take(128),
                    "readFlag" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$targetUid/notifications")
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> = try {
        val uid = requireUserId()
        db.collection("users").document(uid).collection("notifications").document(notificationId)
            .update(mapOf("readFlag" to true, "updatedAt" to FieldValue.serverTimestamp()))
            .await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}/notifications/$notificationId")
        Result.failure(e)
    }

    suspend fun markAllNotificationsRead(notifications: List<AppNotification>): Result<Unit> = try {
        val uid = requireUserId()
        val unread = notifications.filter { !it.readFlag && it.id.isNotBlank() }
        if (unread.isNotEmpty()) {
            val batch = db.batch()
            unread.forEach { n ->
                val ref = db.collection("users").document(uid).collection("notifications").document(n.id)
                batch.update(ref, mapOf("readFlag" to true, "updatedAt" to FieldValue.serverTimestamp()))
            }
            batch.commit().await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}/notifications")
        Result.failure(e)
    }

    suspend fun submitReport(
        reporterUsername: String,
        targetType: String,
        targetId: String,
        targetLabel: String,
        reason: String,
        details: String
    ): Result<Unit> = try {
        val uid = requireUserId()
        val reportId = "rep_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        db.collection("reports").document(reportId).set(
            mapOf(
                "reporterUid" to uid,
                "reporterUsername" to reporterUsername.take(40),
                "targetType" to targetType.take(30),
                "targetId" to targetId.take(128),
                "targetLabel" to targetLabel.take(120),
                "reason" to reason.trim().take(120),
                "details" to details.trim().take(500),
                "status" to ReportStatus.OPEN.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "reports")
        Result.failure(e)
    }

    suspend fun adminUpdateUserVerificationOrSuspension(
        targetUid: String,
        verificationStatus: VerificationStatus,
        suspended: Boolean
    ): Result<Unit> = try {
        val adminUid = requireUserId()
        val adminEmail = auth.currentUser?.email ?: "admin"
        val batch = db.batch()
        batch.update(
            db.collection("users").document(targetUid),
            mapOf(
                "verificationStatus" to verificationStatus.name,
                "accountSuspended" to suspended,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.update(
            db.collection("directory_profiles").document(targetUid),
            mapOf(
                "verificationStatus" to verificationStatus.name,
                "accountSuspended" to suspended,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        batch.set(
            db.collection("audit_logs").document(logId),
            mapOf(
                "adminUid" to adminUid,
                "adminEmail" to adminEmail,
                "action" to if (suspended) "SUSPEND_ACCOUNT" else "VERIFY_ACCOUNT_${verificationStatus.name}",
                "targetId" to targetUid,
                "details" to "Set status=${verificationStatus.name}, suspended=$suspended",
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/$targetUid")
        Result.failure(e)
    }

    suspend fun adminResolveReport(reportId: String, status: ReportStatus): Result<Unit> = try {
        val adminUid = requireUserId()
        val adminEmail = auth.currentUser?.email ?: "admin"
        val batch = db.batch()
        batch.update(
            db.collection("reports").document(reportId),
            mapOf("status" to status.name, "updatedAt" to FieldValue.serverTimestamp())
        )
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        batch.set(
            db.collection("audit_logs").document(logId),
            mapOf(
                "adminUid" to adminUid,
                "adminEmail" to adminEmail,
                "action" to "RESOLVE_REPORT_${status.name}",
                "targetId" to reportId,
                "details" to "Report marked ${status.name}",
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "reports/$reportId")
        Result.failure(e)
    }

    suspend fun adminAddCollege(name: String, shortName: String, domain: String, branch: String): Result<Unit> = try {
        val adminUid = requireUserId()
        val adminEmail = auth.currentUser?.email ?: "admin"
        val collegeId = shortName.lowercase().replace(Regex("[^a-z0-9]"), "_") + "_" + UUID.randomUUID().toString().take(4)
        val batch = db.batch()
        batch.set(
            db.collection("colleges").document(collegeId),
            mapOf(
                "name" to name.trim().take(120),
                "shortName" to shortName.trim().uppercase().take(20),
                "domains" to listOf(domain.trim().lowercase()),
                "branches" to listOf(branch.trim()),
                "departments" to listOf(branch.trim()),
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        batch.set(
            db.collection("audit_logs").document(logId),
            mapOf(
                "adminUid" to adminUid,
                "adminEmail" to adminEmail,
                "action" to "ADD_COLLEGE",
                "targetId" to collegeId,
                "details" to "Added $name ($domain)",
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "colleges")
        Result.failure(e)
    }

    suspend fun deleteMyAccountData(): Result<Unit> = try {
        val uid = requireUserId()
        val batch = db.batch()
        batch.delete(db.collection("directory_profiles").document(uid))
        batch.delete(db.collection("connections").document(uid))
        batch.delete(db.collection("users").document(uid))
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "users/${auth.currentUser?.uid}")
        Result.failure(e)
    }
}
