package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.security.MessageDigest

enum class AccountType { STUDENT, FACULTY }
enum class VerificationStatus { PENDING, VERIFIED, ADMIN_VERIFIED, REJECTED }
enum class OnlineVisibility { EVERYONE, CONNECTIONS, NOBODY }
enum class ProfileVisibility { CAMPUS, CONNECTIONS, PRIVATE }
enum class ConnectionPrivacy { EVERYONE, SAME_BRANCH, NOBODY }
enum class StatusAudience { CONNECTIONS, BRANCH, CONNECTIONS_AND_BRANCH, CENTRAL }
enum class AnnouncementKind { PERSONAL, FACULTY_PERSONAL, OFFICIAL_ANNOUNCEMENT }

object StatusPrivacyPolicy {
    fun allowedCreateAudiences(account: UserAccount): List<StatusAudience> =
        if (account.isFacultyAccount()) {
            listOf(
                StatusAudience.CONNECTIONS,
                StatusAudience.CONNECTIONS_AND_BRANCH,
                StatusAudience.CENTRAL
            )
        } else {
            listOf(
                StatusAudience.CONNECTIONS,
                StatusAudience.CONNECTIONS_AND_BRANCH
            )
        }

    fun canPublishCentralStatus(account: UserAccount): Boolean =
        account.isVerifiedFacultyAccount()

    fun defaultCreateAudience(account: UserAccount): StatusAudience {
        val allowed = allowedCreateAudiences(account)
        val preferred = safeEnumValue(account.statusPrivacy, StatusAudience.CONNECTIONS_AND_BRANCH)
        return when {
            preferred == StatusAudience.CENTRAL && !canPublishCentralStatus(account) ->
                StatusAudience.CONNECTIONS_AND_BRANCH
            preferred in allowed -> preferred
            else -> StatusAudience.CONNECTIONS_AND_BRANCH
        }
    }

    fun sanitizeAudienceForAccount(requested: StatusAudience, account: UserAccount): StatusAudience =
        when {
            requested == StatusAudience.CENTRAL && canPublishCentralStatus(account) -> StatusAudience.CENTRAL
            requested == StatusAudience.BRANCH && !account.isFacultyAccount() -> StatusAudience.CONNECTIONS_AND_BRANCH
            requested in allowedCreateAudiences(account) && requested != StatusAudience.CENTRAL -> requested
            else -> StatusAudience.CONNECTIONS_AND_BRANCH
        }
}
enum class StatusMediaType { TEXT, IMAGE, VIDEO, VIDEO_LINK }
enum class StatusReactionType(val emoji: String, val label: String) {
    CLAP("👏", "Clap"),
    FIRE("🔥", "Fire"),
    HEART("❤️", "Heart"),
    GRADUATION("🎓", "Graduation");

    companion object {
        fun fromRaw(raw: String?): StatusReactionType? =
            entries.firstOrNull { it.name == raw || it.emoji == raw }
    }
}
enum class MessageType { TEXT, IMAGE, DOCUMENT }
enum class GroupPrivacy { PUBLIC, PRIVATE }
enum class GroupJoinPolicy { OPEN, APPROVAL_REQUIRED }
enum class ConnectionStatus { PENDING, ACCEPTED, IGNORED, REJECTED, CANCELLED }
enum class ReportStatus { OPEN, REVIEWED, DISMISSED }

inline fun <reified T : Enum<T>> safeEnumValue(raw: String?, default: T): T {
    if (raw.isNullOrBlank()) return default
    return enumValues<T>().firstOrNull { it.name == raw } ?: default
}

object CampusCrypto {
    fun enrollmentLookupHash(collegeId: String, enrollmentNumber: String): String {
        val clean = enrollmentNumber.trim().uppercase()
        if (clean.isBlank()) return ""
        val input = "${collegeId.trim().lowercase()}:$clean"
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun emailLookupHash(collegeId: String, email: String): String {
        val clean = email.trim().lowercase()
        if (clean.isBlank()) return ""
        val input = "${collegeId.trim().lowercase()}:$clean"
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun deterministicPairId(prefix: String, uidA: String, uidB: String): String {
        val (first, second) = if (uidA <= uidB) uidA to uidB else uidB to uidA
        return "${prefix}_${first}_${second}"
    }
}

@Keep
@IgnoreExtraProperties
data class CollegeInfo(
    @DocumentId val id: String = "",
    val name: String = "",
    val shortName: String = "",
    val domains: List<String> = emptyList(),
    val branches: List<String> = emptyList(),
    val departments: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class ResolvedCollegeRole(
    val email: String,
    val domain: String,
    val accountType: AccountType,
    val collegeId: String,
    val collegeName: String
)

object DomainRolePolicy {
    const val STUDENT_DOMAIN = "mitsgwl.ac.in"
    const val FACULTY_DOMAIN = "mitsgwalior.in"
    const val MITS_COLLEGE_ID = "mits_gwalior"
    const val MITS_COLLEGE_NAME = "Madhav Institute of Technology and Science"

    private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")

    fun normalizeEmail(raw: String): String = raw.trim().lowercase()

    fun isValidEmailFormat(emailRaw: String): Boolean {
        val email = normalizeEmail(emailRaw)
        return email.length in 6..120 && EMAIL_REGEX.matches(email)
    }

    fun resolveForEmail(emailRaw: String): ResolvedCollegeRole? {
        val email = normalizeEmail(emailRaw)
        if (!isValidEmailFormat(email)) return null
        val domain = email.substringAfterLast('@', "")
        return when (domain) {
            STUDENT_DOMAIN -> ResolvedCollegeRole(
                email = email,
                domain = domain,
                accountType = AccountType.STUDENT,
                collegeId = MITS_COLLEGE_ID,
                collegeName = MITS_COLLEGE_NAME
            )
            FACULTY_DOMAIN -> ResolvedCollegeRole(
                email = email,
                domain = domain,
                accountType = AccountType.FACULTY,
                collegeId = MITS_COLLEGE_ID,
                collegeName = MITS_COLLEGE_NAME
            )
            else -> null
        }
    }

    fun roleLabel(accountType: AccountType): String =
        if (accountType == AccountType.FACULTY) "Faculty" else "Student"
}

object CollegeCatalog {
    val defaultColleges: List<CollegeInfo> = listOf(
        CollegeInfo(
            id = DomainRolePolicy.MITS_COLLEGE_ID,
            name = DomainRolePolicy.MITS_COLLEGE_NAME,
            shortName = "MITS",
            domains = listOf(DomainRolePolicy.STUDENT_DOMAIN, DomainRolePolicy.FACULTY_DOMAIN),
            branches = listOf(
                "Computer Science",
                "Information Technology",
                "Electronics & Communication",
                "Electrical Engineering",
                "Mechanical Engineering",
                "Civil Engineering",
                "Artificial Intelligence & Data Science",
                "Mathematics & Computing"
            ),
            departments = listOf(
                "CSE",
                "IT",
                "ECE",
                "EE",
                "ME",
                "CE",
                "AI & DS",
                "Applied Sciences"
            )
        )
    )

    fun isApprovedDomain(email: String, college: CollegeInfo): Boolean {
        if (college.id == DomainRolePolicy.MITS_COLLEGE_ID) {
            return DomainRolePolicy.resolveForEmail(email) != null
        }
        val domain = email.trim().substringAfterLast("@", "").lowercase()
        if (domain.isBlank()) return false
        return college.domains.any { approved -> domain == approved.lowercase() }
    }
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val realName: String = "",
    val fullName: String = "",
    val email: String = "",
    val collegeEmail: String = "",
    val collegeEmailVerified: Boolean = false,
    val emailVerified: Boolean = false,
    val accountType: String = AccountType.STUDENT.name,
    val collegeId: String = "",
    val collegeName: String = "",
    val branch: String = "",
    val department: String = "",
    val semester: String = "",
    val enrollmentNumber: String = "",
    val facultyId: String = "",
    val facultyDesignation: String = "",
    val designation: String = "",
    val verificationStatus: String = VerificationStatus.PENDING.name,
    val profileCompleted: Boolean = true,
    val showRealName: Boolean = false,
    val bio: String = "",
    val avatarBase64: String? = null,
    val profilePicture: String? = null,
    val profilePictureStoragePath: String? = null,
    val onlineVisibility: String = OnlineVisibility.EVERYONE.name,
    val readReceiptsEnabled: Boolean = true,
    val profileVisibility: String = ProfileVisibility.CAMPUS.name,
    val connectionPrivacy: String = ConnectionPrivacy.EVERYONE.name,
    val statusPrivacy: String = StatusAudience.CONNECTIONS_AND_BRANCH.name,
    val notifyDm: Boolean = true,
    val notifyGroups: Boolean = true,
    val notifyStatuses: Boolean = true,
    val notifyConnections: Boolean = true,
    val notifyAnnouncements: Boolean = true,
    val notifyPreviews: Boolean = true,
    val role: String = "USER",
    val accountSuspended: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun UserAccount.isFacultyAccount(): Boolean =
    accountType == AccountType.FACULTY.name

fun UserAccount.isVerifiedFacultyAccount(): Boolean =
    isFacultyAccount() &&
        !accountSuspended &&
        (verificationStatus == VerificationStatus.VERIFIED.name ||
            verificationStatus == VerificationStatus.ADMIN_VERIFIED.name)

@Keep
@IgnoreExtraProperties
data class DirectoryProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val usernameLower: String = "",
    val visibleName: String = "",
    val showRealName: Boolean = false,
    val accountType: String = AccountType.STUDENT.name,
    val collegeId: String = "",
    val collegeName: String = "",
    val branch: String = "",
    val department: String = "",
    val semester: String = "",
    val facultyDesignation: String = "",
    val designation: String = "",
    val enrollmentLookupHash: String = "",
    val emailLookupHash: String = "",
    val verificationStatus: String = VerificationStatus.PENDING.name,
    val bio: String = "",
    val avatarBase64: String? = null,
    val profilePicture: String? = null,
    val onlineNow: Boolean = false,
    val lastSeenAt: Timestamp? = null,
    val onlineVisibility: String = OnlineVisibility.EVERYONE.name,
    val readReceiptsEnabled: Boolean = true,
    val profileVisibility: String = ProfileVisibility.CAMPUS.name,
    val connectionPrivacy: String = ConnectionPrivacy.EVERYONE.name,
    val accountSuspended: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun primaryDisplayName(): String = "@$username"
    fun secondaryRealNameOrNull(): String? = if (showRealName && visibleName.isNotBlank()) visibleName else null
    fun canViewerSeePresence(isConnectedToViewer: Boolean): Boolean = when (onlineVisibility) {
        OnlineVisibility.EVERYONE.name -> true
        OnlineVisibility.CONNECTIONS.name -> isConnectedToViewer
        else -> false
    }
    fun isVisibleOnline(isConnectedToViewer: Boolean): Boolean =
        onlineNow && canViewerSeePresence(isConnectedToViewer)
}

@Keep
@IgnoreExtraProperties
data class LinkedDevice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceName: String = "",
    val deviceType: String = "Android",
    val platform: String = "Android",
    val sessionActive: Boolean = true,
    @ServerTimestamp val lastActiveAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BlockedUser(
    @DocumentId val id: String = "",
    val userId: String = "",
    val blockedUid: String = "",
    val blockedUsername: String = "",
    val reason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppNotification(
    @DocumentId val id: String = "",
    val userId: String = "",
    val type: String = "MESSAGE",
    val title: String = "",
    val body: String = "",
    val actorUid: String = "",
    val actorUsername: String = "",
    val targetId: String = "",
    val readFlag: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ConnectionRequest(
    @DocumentId val id: String = "",
    val fromUid: String = "",
    val fromUsername: String = "",
    val fromAccountType: String = AccountType.STUDENT.name,
    val fromDepartment: String = "",
    val fromBranch: String = "",
    val toUid: String = "",
    val toUsername: String = "",
    val toAccountType: String = AccountType.STUDENT.name,
    val toDepartment: String = "",
    val toBranch: String = "",
    val collegeId: String = "",
    val participantUids: List<String> = emptyList(),
    val status: String = ConnectionStatus.PENDING.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserConnections(
    @DocumentId val id: String = "",
    val userId: String = "",
    val connectedUserIds: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val participantUids: List<String> = emptyList(),
    val participantNames: Map<String, String> = emptyMap(),
    val participantTypes: Map<String, String> = emptyMap(),
    val collegeId: String = "",
    val lastMessageText: String = "",
    val lastMessageSenderUid: String = "",
    val lastMessageType: String = MessageType.TEXT.name,
    val lastMessageAt: Timestamp? = null,
    val pinnedBy: List<String> = emptyList(),
    val archivedBy: List<String> = emptyList(),
    val mutedBy: List<String> = emptyList(),
    val deletedBy: List<String> = emptyList(),
    val typingUids: List<String> = emptyList(),
    val unreadCounts: Map<String, Long> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun peerUid(myUid: String): String = participantUids.firstOrNull { it != myUid } ?: ""
    fun peerUsername(myUid: String): String = participantNames[peerUid(myUid)] ?: "campus_user"
    fun unreadFor(myUid: String): Int = (unreadCounts[myUid] as? Number)?.toInt() ?: 0
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val senderUid: String = "",
    val senderUsername: String = "",
    val participantUids: List<String> = emptyList(),
    val text: String = "",
    val messageType: String = MessageType.TEXT.name,
    val attachmentName: String? = null,
    val attachmentMime: String? = null,
    val mediaBase64: String? = null,
    val fileUrl: String? = null,
    val storagePath: String? = null,
    val fileSizeBytes: Long = 0L,
    val replyToMessageId: String? = null,
    val replyToPreview: String? = null,
    val reactions: Map<String, String> = emptyMap(),
    val readBy: List<String> = emptyList(),
    val deliveredTo: List<String> = emptyList(),
    val editedFlag: Boolean = false,
    val deletedFlag: Boolean = false,
    val deletedForUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toAttachmentPayload(): ChatAttachmentPayload {
        val inferredName = attachmentName?.takeIf { it.isNotBlank() }
            ?: if (messageType == MessageType.IMAGE.name) "photo.jpg" else "attachment"
        val inferredMime = attachmentMime?.takeIf { it.isNotBlank() }
            ?: ChatAttachmentSpecs.inferMimeType(inferredName, messageType)
        val resolvedType = ChatAttachmentSpecs.resolveMessageType(messageType, inferredName, inferredMime)
        return ChatAttachmentPayload(
            messageId = id,
            fileName = inferredName,
            mimeType = inferredMime,
            sizeBytes = fileSizeBytes,
            messageType = resolvedType,
            mediaBase64 = mediaBase64,
            fileUrl = fileUrl,
            storagePath = storagePath
        )
    }
}

@Keep
@IgnoreExtraProperties
data class CampusStatus(
    @DocumentId val id: String = "",
    val authorUid: String = "",
    val authorUsername: String = "",
    val authorAccountType: String = AccountType.STUDENT.name,
    val collegeId: String = "",
    val branch: String = "",
    val audience: String = StatusAudience.CONNECTIONS_AND_BRANCH.name,
    val announcementKind: String = AnnouncementKind.PERSONAL.name,
    val mediaType: String = StatusMediaType.TEXT.name,
    val text: String = "",
    val backgroundColorHex: String = "#1D63ED",
    val mediaBase64: String? = null,
    val mediaUrl: String? = null,
    val viewerCount: Long = 0L,
    val reactionCount: Long = 0L,
    val clapCount: Long = 0L,
    val fireCount: Long = 0L,
    val heartCount: Long = 0L,
    val graduationCount: Long = 0L,
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun countForReaction(type: StatusReactionType): Long = when (type) {
        StatusReactionType.CLAP -> clapCount
        StatusReactionType.FIRE -> fireCount
        StatusReactionType.HEART -> heartCount
        StatusReactionType.GRADUATION -> graduationCount
    }
}

@Keep
@IgnoreExtraProperties
data class StatusView(
    @DocumentId val id: String = "",
    val statusId: String = "",
    val authorUid: String = "",
    val viewerId: String = "",
    val viewerUsername: String = "",
    val viewerAccountType: String = AccountType.STUDENT.name,
    val viewerDepartment: String = "",
    val viewerBranch: String = "",
    @ServerTimestamp val viewedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatusReaction(
    @DocumentId val id: String = "",
    val statusId: String = "",
    val authorUid: String = "",
    val userId: String = "",
    val username: String = "",
    val reactionType: String = StatusReactionType.HEART.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CampusGroup(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = "Academic",
    val collegeId: String = "",
    val branchRestriction: String = "",
    val departmentRestriction: String = "",
    val semesterRestriction: String = "",
    val subject: String = "",
    val privacy: String = GroupPrivacy.PUBLIC.name,
    val joinPolicy: String = GroupJoinPolicy.OPEN.name,
    val creatorUid: String = "",
    val adminUids: List<String> = emptyList(),
    val memberUids: List<String> = emptyList(),
    val pendingRequestUids: List<String> = emptyList(),
    val invitedUids: List<String> = emptyList(),
    val memberCount: Long = 1L,
    val photoUrl: String? = null,
    val photoStoragePath: String? = null,
    val photoBase64: String? = null,
    val photoUpdatedAt: Timestamp? = null,
    val photoUpdatedByUid: String? = null,
    val allowMembersEditInfo: Boolean = false,
    val lastMessageText: String = "",
    val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isGroupAdmin(uid: String): Boolean = uid.isNotBlank() && (uid in adminUids || uid == creatorUid)
    fun canEditGroupInfo(uid: String): Boolean = uid.isNotBlank() && (isGroupAdmin(uid) || (allowMembersEditInfo && uid in memberUids))
}

@Keep
@IgnoreExtraProperties
data class GroupMessage(
    @DocumentId val id: String = "",
    val groupId: String = "",
    val senderUid: String = "",
    val senderUsername: String = "",
    val memberUids: List<String> = emptyList(),
    val text: String = "",
    val messageType: String = MessageType.TEXT.name,
    val attachmentName: String? = null,
    val attachmentMime: String? = null,
    val mediaBase64: String? = null,
    val fileUrl: String? = null,
    val storagePath: String? = null,
    val fileSizeBytes: Long = 0L,
    val replyToMessageId: String? = null,
    val replyToPreview: String? = null,
    val reactions: Map<String, String> = emptyMap(),
    val readBy: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toAttachmentPayload(): ChatAttachmentPayload {
        val inferredName = attachmentName?.takeIf { it.isNotBlank() }
            ?: if (messageType == MessageType.IMAGE.name) "photo.jpg" else "attachment"
        val inferredMime = attachmentMime?.takeIf { it.isNotBlank() }
            ?: ChatAttachmentSpecs.inferMimeType(inferredName, messageType)
        val resolvedType = ChatAttachmentSpecs.resolveMessageType(messageType, inferredName, inferredMime)
        return ChatAttachmentPayload(
            messageId = id,
            fileName = inferredName,
            mimeType = inferredMime,
            sizeBytes = fileSizeBytes,
            messageType = resolvedType,
            mediaBase64 = mediaBase64,
            fileUrl = fileUrl,
            storagePath = storagePath
        )
    }
}

@Keep
@IgnoreExtraProperties
data class ModerationReport(
    @DocumentId val id: String = "",
    val reporterUid: String = "",
    val reporterUsername: String = "",
    val targetType: String = "USER",
    val targetId: String = "",
    val targetLabel: String = "",
    val reason: String = "",
    val details: String = "",
    val status: String = ReportStatus.OPEN.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val adminUid: String = "",
    val adminEmail: String = "",
    val action: String = "",
    val targetId: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

enum class TransferStatus { UPLOADING, DOWNLOADING, FAILED, COMPLETED }

enum class ChatFileCategory {
    IMAGE, PDF, WORD, EXCEL, POWERPOINT, TEXT, CSV, ZIP, OTHER
}

object ChatAttachmentSpecs {
    const val MAX_FILE_SIZE_BYTES: Long = 25L * 1024L * 1024L

    val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    val DOCUMENT_EXTENSIONS = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "zip")
    val ALL_SUPPORTED_EXTENSIONS = IMAGE_EXTENSIONS + DOCUMENT_EXTENSIONS

    val DOCUMENT_PICKER_MIMES = arrayOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "text/plain",
        "text/csv",
        "application/csv",
        "text/comma-separated-values",
        "application/zip",
        "application/x-zip-compressed",
        "image/jpeg",
        "image/png",
        "image/webp"
    )

    fun extensionOf(fileName: String?): String =
        fileName?.substringAfterLast('.', "")?.trim()?.lowercase().orEmpty()

    fun inferMimeType(fileName: String?, messageTypeRaw: String? = null): String {
        return when (extensionOf(fileName)) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "txt" -> "text/plain"
            "csv" -> "text/csv"
            "zip" -> "application/zip"
            else -> if (messageTypeRaw == MessageType.IMAGE.name) "image/jpeg" else "application/octet-stream"
        }
    }

    fun categorize(fileName: String?, mimeType: String?): ChatFileCategory {
        val ext = extensionOf(fileName)
        val mime = mimeType?.lowercase().orEmpty()
        return when {
            ext in IMAGE_EXTENSIONS || mime.startsWith("image/") -> ChatFileCategory.IMAGE
            ext == "pdf" || mime == "application/pdf" -> ChatFileCategory.PDF
            ext == "doc" || ext == "docx" || mime.contains("word") -> ChatFileCategory.WORD
            ext == "xls" || ext == "xlsx" || mime.contains("spreadsheet") || mime.contains("excel") -> ChatFileCategory.EXCEL
            ext == "ppt" || ext == "pptx" || mime.contains("presentation") || mime.contains("powerpoint") -> ChatFileCategory.POWERPOINT
            ext == "csv" || mime.contains("csv") -> ChatFileCategory.CSV
            ext == "txt" || mime == "text/plain" -> ChatFileCategory.TEXT
            ext == "zip" || mime.contains("zip") -> ChatFileCategory.ZIP
            else -> ChatFileCategory.OTHER
        }
    }

    fun isSupportedFile(fileName: String?, mimeType: String?): Boolean {
        val ext = extensionOf(fileName)
        if (ext in ALL_SUPPORTED_EXTENSIONS) return true
        val mime = mimeType?.lowercase().orEmpty()
        return mime in DOCUMENT_PICKER_MIMES || mime == "image/jpg"
    }

    fun resolveMessageType(rawType: String?, fileName: String?, mimeType: String?): MessageType {
        if (categorize(fileName, mimeType) == ChatFileCategory.IMAGE) return MessageType.IMAGE
        return safeEnumValue(rawType, MessageType.DOCUMENT)
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            bytes < 1024L -> "$bytes B"
            kb < 1024.0 -> String.format(java.util.Locale.US, "%.1f KB", kb)
            else -> String.format(java.util.Locale.US, "%.2f MB", mb)
        }
    }
}

data class ChatAttachmentPayload(
    val messageId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val messageType: MessageType,
    val mediaBase64: String? = null,
    val fileUrl: String? = null,
    val storagePath: String? = null
) {
    val category: ChatFileCategory
        get() = ChatAttachmentSpecs.categorize(fileName, mimeType)

    val hasDownloadableSource: Boolean
        get() = !storagePath.isNullOrBlank() || !fileUrl.isNullOrBlank() || !mediaBase64.isNullOrBlank()
}

data class PendingAttachmentUpload(
    val transferId: String,
    val targetKind: String, // "DM" or "GROUP"
    val targetId: String,
    val conversation: Conversation? = null,
    val group: CampusGroup? = null,
    val stagedFilePath: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val messageType: MessageType,
    val caption: String,
    val replyToMessageId: String? = null,
    val replyToPreview: String? = null,
    val progress: Float = 0f,
    val status: TransferStatus = TransferStatus.UPLOADING,
    val errorMessage: String? = null
)

data class AttachmentDownloadState(
    val messageId: String,
    val status: TransferStatus,
    val progress: Float = 0f,
    val localFilePath: String? = null,
    val errorMessage: String? = null
)

