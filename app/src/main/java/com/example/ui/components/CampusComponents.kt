package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.AccountType
import com.example.data.MediaUtils
import com.example.data.VerificationStatus
import com.example.ui.theme.CampusBlue
import com.example.ui.theme.CampusCyan
import com.example.ui.theme.CampusMagenta
import com.example.ui.theme.CampusNavy
import com.example.ui.theme.CampusSuccess
import com.example.ui.theme.CampusViolet
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val CampusBrandGradient = Brush.linearGradient(
    colors = listOf(CampusBlue, CampusViolet, CampusMagenta)
)

val CampusCoolGradient = Brush.linearGradient(
    colors = listOf(CampusNavy, CampusBlue, CampusCyan)
)

@Composable
fun CampusLogoMark(modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(CampusBrandGradient),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "C1",
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        )
    }
}

@Composable
fun rememberBase64ImageBitmap(base64: String?): ImageBitmap? {
    val cached = remember(base64) { MediaUtils.getCachedImageBitmap(base64) }
    val bitmap by produceState(initialValue = cached, key1 = base64) {
        value = if (base64.isNullOrBlank()) null else {
            cached ?: MediaUtils.decodeBase64ToImageBitmapAsync(base64)
        }
    }
    return bitmap
}

@Composable
fun CampusAvatar(
    username: String,
    avatarBase64: String? = null,
    profilePictureUrl: String? = null,
    size: Dp = 46.dp,
    showOnlineDot: Boolean = false,
    hasStatusRing: Boolean = false,
    isFaculty: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cleanUrl = profilePictureUrl?.takeIf { it.isNotBlank() }
    val bitmap = rememberBase64ImageBitmap(if (cleanUrl == null) avatarBase64 else null)
    val initials = remember(username) {
        username.trim().removePrefix("@").take(2).uppercase().ifBlank { "C1" }
    }
    val ringModifier = if (hasStatusRing) {
        Modifier
            .border(2.5.dp, CampusBrandGradient, CircleShape)
            .padding(3.dp)
    } else Modifier

    Box(modifier = modifier.size(size + if (hasStatusRing) 6.dp else 0.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(ringModifier)
                .clip(CircleShape)
                .background(
                    if (isFaculty) Brush.linearGradient(listOf(CampusNavy, CampusViolet))
                    else Brush.linearGradient(listOf(CampusBlue, CampusCyan))
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initials,
                style = MaterialTheme.typography.titleSmall.copy(
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            )
            if (cleanUrl != null) {
                AsyncImage(
                    model = cleanUrl,
                    contentDescription = "$username avatar",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = "$username avatar",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }
        if (showOnlineDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(CampusSuccess)
            )
        }
    }
}

@Composable
fun RoleAndVerificationBadge(
    accountType: String,
    verificationStatus: String,
    modifier: Modifier = Modifier
) {
    val isFaculty = accountType == AccountType.FACULTY.name
    val isVerified = verificationStatus == VerificationStatus.VERIFIED.name ||
        verificationStatus == VerificationStatus.ADMIN_VERIFIED.name

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = if (isFaculty) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.School,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = if (isFaculty) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = if (isFaculty) "Faculty" else "Student",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isFaculty) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        if (isVerified) {
            Icon(
                imageVector = Icons.Default.Verified,
                contentDescription = "Verified campus member",
                tint = CampusCyan,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun OfficialAnnouncementPill(isOfficial: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (isOfficial) CampusBlue.copy(alpha = 0.14f) else MaterialTheme.colorScheme.tertiaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (isOfficial) Icons.Default.Campaign else Icons.Default.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = if (isOfficial) CampusBlue else MaterialTheme.colorScheme.onTertiaryContainer
            )
            Text(
                text = if (isOfficial) "Official Announcement" else "Faculty Personal",
                style = MaterialTheme.typography.labelSmall,
                color = if (isOfficial) CampusBlue else MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(30.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onAction, modifier = Modifier.testTag("empty_state_action")) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun LoadingSkeletonList(count: Int = 5, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(count) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                    )
                }
            }
        }
    }
}

@Composable
fun ErrorStateCard(message: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.1f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = "Error",
                tint = MaterialTheme.colorScheme.error
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ReportSheetDialog(
    targetLabel: String,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, details: String) -> Unit
) {
    val reasons = listOf("Harassment or bullying", "Spam or scam", "Impersonation", "Inappropriate content")
    var selectedReason by remember { mutableStateOf(reasons.first()) }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report $targetLabel") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Select a reason for CampusOne safety review:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                reasons.forEach { reason ->
                    OutlinedButton(
                        onClick = { selectedReason = reason },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (selectedReason == reason) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                        )
                    ) {
                        Text(reason, modifier = Modifier.fillMaxWidth())
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it.take(400) },
                    label = { Text("Additional context (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedReason, details) },
                modifier = Modifier.testTag("submit_report_button")
            ) {
                Text("Submit Report")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

fun formatRelativeTime(ts: Timestamp?): String {
    if (ts == null) return "Just now"
    val diffMs = System.currentTimeMillis() - ts.toDate().time
    val mins = diffMs / 60_000L
    return when {
        mins < 1 -> "Now"
        mins < 60 -> "${mins}m"
        mins < 1440 -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(ts.toDate())
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(ts.toDate())
    }
}

fun formatStatusTimeAgo(ts: Timestamp?): String {
    if (ts == null) return "Just now"
    val diffMs = (System.currentTimeMillis() - ts.toDate().time).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = mins / 60L
    return when {
        mins < 1 -> "Just now"
        mins < 60 -> "${mins}m ago"
        hours < 24 -> "${hours}h ago"
        else -> SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(ts.toDate())
    }
}

fun formatRemainingExpiry(expiresAt: Timestamp?, nowMs: Long = System.currentTimeMillis()): String {
    if (expiresAt == null) return "24h left"
    val remainingMs = expiresAt.toDate().time - nowMs
    if (remainingMs <= 0L) return "Expired"
    val totalMins = remainingMs / 60_000L
    val hours = totalMins / 60L
    val mins = totalMins % 60L
    return when {
        hours > 0 -> "${hours}h ${mins}m left"
        mins > 0 -> "${mins}m left"
        else -> "<1m left"
    }
}

fun formatDateTime(ts: Timestamp?): String {
    val date: Date = ts?.toDate() ?: Date()
    return SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(date)
}
