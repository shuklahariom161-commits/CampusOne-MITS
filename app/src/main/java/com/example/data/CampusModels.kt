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

object CollegeCatalog {
    val defaultColleges: List<CollegeInfo> = listOf(
        CollegeInfo(
            id = "mits_gwalior",
            name = "Madhav Institute of Technology and Science",
            shortName = "MITS",
            domains = listOf("mitsgwalior.in", "mits.ac.in", "mitsgwl.ac.in"),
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
        ),
        CollegeInfo(
            id = "campusone_partner",
            name = "CampusOne Partner Institute",
            shortName = "CPI",
            domains = listOf("edu.in", "ac.in", "edu"),
            branches = listOf(
                "Computer Science",
                "Data Science",
                "Electronics",
                "Mechanical",
                "Biotechnology"
            ),
            departments = listOf("CSE", "DS", "ECE", "ME", "BT")
        )
    )

    fun isApprovedDomain(email: String, college: CollegeInfo): Boolean {
        val domain = email.trim().substringAfterLast("@", "").lowercase()
        if (domain.isBlank()) return false
        return college.domains.any { approved ->
            val clean = approved.lowercase()
            domain == clean || domain.endsWith(".$clean")
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val realName: String = "",
    val email: String = "",
    val collegeEmail: String = "",
    val collegeEmailVerified: Boolean = false,
    val accountType: String = AccountType.STUDENT.name,
    val collegeId: String = "",
    val collegeName: String = "",
    val branch: String = "",
    val department: String = "",
    val semester: String = "",
    val enrollmentNumber: String = "",
    val facultyDesignation: String = "",
    val verificationStatus: String = VerificationStatus.PENDING.name,
    val showRealName: Boolean = false,
    val bio: String = "",
    val avatarBase64: String? = null,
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
    val enrollmentLookupHash: String = "",
    val emailLookupHash: String = "",
    val verificationStatus: String = VerificationStatus.PENDING.name,
    val bio: String = "",
    val avatarBase64: String? = null,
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
)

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
    val lastMessageText: String = "",
    val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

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
    val mediaBase64: String? = null,
    val replyToMessageId: String? = null,
    val replyToPreview: String? = null,
    val reactions: Map<String, String> = emptyMap(),
    val readBy: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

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
