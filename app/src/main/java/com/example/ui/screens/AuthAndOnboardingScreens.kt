package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.AccountType
import com.example.data.ChatFileManager
import com.example.data.CollegeCatalog
import com.example.data.CollegeInfo
import com.example.data.DomainRolePolicy
import com.example.data.EmailOtpAuthClient
import com.example.data.OtpBackendException
import com.example.ui.components.CampusAvatar
import com.example.ui.components.CampusLogoMark
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.GroupAvatarCropDialog
import com.example.ui.theme.CampusBlue
import com.example.ui.theme.CampusCyan
import com.example.ui.theme.CampusNavyDeep
import com.example.ui.theme.CampusNavySurfaceDark
import com.example.ui.theme.CampusOutlineDark
import com.example.ui.theme.CampusTextPrimaryDark
import com.example.ui.theme.CampusTextSecondaryDark
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private enum class EmailOtpStep {
    ENTER_EMAIL,
    VERIFY_OTP
}

@Composable
fun AuthScreen(onAuthSuccess: () -> Unit) {
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    var step by remember { mutableStateOf(EmailOtpStep.ENTER_EMAIL) }
    var emailInput by remember { mutableStateOf("") }
    var activeTargetEmail by remember { mutableStateOf("") }
    var detectedRole by remember { mutableStateOf<AccountType?>(null) }
    val otpDigits = remember { mutableStateListOf("", "", "", "", "", "") }
    val focusRequesters = remember { List(6) { FocusRequester() } }

    var isSendingOtp by remember { mutableStateOf(false) }
    var isVerifyingOtp by remember { mutableStateOf(false) }
    var resendCooldownSeconds by remember { mutableIntStateOf(0) }
    var otpExpiresRemainingSeconds by remember { mutableIntStateOf(300) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }

    val liveDomainInfo = remember(emailInput) { DomainRolePolicy.resolveForEmail(emailInput) }

    LaunchedEffect(step, resendCooldownSeconds) {
        if (step == EmailOtpStep.VERIFY_OTP && resendCooldownSeconds > 0) {
            delay(1000L)
            resendCooldownSeconds = (resendCooldownSeconds - 1).coerceAtLeast(0)
        }
    }

    LaunchedEffect(step, otpExpiresRemainingSeconds) {
        if (step == EmailOtpStep.VERIFY_OTP && otpExpiresRemainingSeconds > 0) {
            delay(1000L)
            otpExpiresRemainingSeconds = (otpExpiresRemainingSeconds - 1).coerceAtLeast(0)
        }
    }

    fun clearOtpDigits() {
        for (i in 0 until 6) otpDigits[i] = ""
    }

    fun triggerSendOtp(isResend: Boolean = false) {
        val target = DomainRolePolicy.normalizeEmail(if (isResend) activeTargetEmail else emailInput)
        if (!DomainRolePolicy.isValidEmailFormat(target)) {
            errorMessage = "Please enter a valid college email address."
            return
        }
        val domainInfo = DomainRolePolicy.resolveForEmail(target)
        if (domainInfo == null) {
            errorMessage = "Please enter an authorized MITS college email address."
            return
        }
        keyboardController?.hide()
        errorMessage = null
        infoMessage = null
        isSendingOtp = true

        scope.launch {
            val res = EmailOtpAuthClient.sendEmailOtp(target)
            isSendingOtp = false
            res.fold(
                onSuccess = { resp ->
                    activeTargetEmail = resp.email
                    detectedRole = resp.role
                    resendCooldownSeconds = resp.cooldownSeconds
                    otpExpiresRemainingSeconds = resp.expiresInSeconds
                    clearOtpDigits()
                    step = EmailOtpStep.VERIFY_OTP
                    infoMessage = if (isResend) {
                        "A fresh 6-digit verification code was sent to ${resp.email}."
                    } else {
                        resp.message
                    }
                },
                onFailure = { err ->
                    val otpErr = err as? OtpBackendException
                    if (otpErr?.retryAfterSeconds != null && otpErr.retryAfterSeconds > 0) {
                        resendCooldownSeconds = otpErr.retryAfterSeconds
                    }
                    errorMessage = err.message ?: "Failed to send verification code."
                }
            )
        }
    }

    fun triggerVerifyOtp() {
        val code = otpDigits.joinToString("")
        if (otpExpiresRemainingSeconds <= 0) {
            errorMessage = "This verification code has expired. Tap Resend OTP to get a new code."
            return
        }
        if (code.length != 6 || !code.all { it.isDigit() }) {
            errorMessage = "Please enter the complete 6-digit verification code."
            return
        }
        keyboardController?.hide()
        errorMessage = null
        isVerifyingOtp = true

        scope.launch {
            val res = EmailOtpAuthClient.verifyEmailOtp(activeTargetEmail, code)
            isVerifyingOtp = false
            res.fold(
                onSuccess = { resp ->
                    errorMessage = null
                    infoMessage = "Verified ${resp.email} (${DomainRolePolicy.roleLabel(resp.role)}). Signing you in..."
                    onAuthSuccess()
                },
                onFailure = { err ->
                    errorMessage = err.message ?: "Verification failed. Check your OTP and try again."
                }
            )
        }
    }

    BackHandler(enabled = step == EmailOtpStep.VERIFY_OTP && !isVerifyingOtp && !isSendingOtp) {
        step = EmailOtpStep.ENTER_EMAIL
        errorMessage = null
        infoMessage = null
        clearOtpDigits()
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        containerColor = CampusNavyDeep
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            CampusNavyDeep,
                            Color(0xFF0A1D3D),
                            CampusNavyDeep
                        )
                    )
                )
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(196.dp)
                            .clip(MaterialTheme.shapes.extraLarge)
                            .background(CampusNavyDeep)
                    ) {
                        AsyncImage(
                            model = R.drawable.img_campus_hero,
                            contentDescription = "CampusOne network illustration",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            CampusNavyDeep.copy(alpha = 0.92f)
                                        )
                                    )
                                )
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CampusLogoMark(size = 50.dp)
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "CampusOne",
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                    color = CampusTextPrimaryDark
                                )
                                Text(
                                    text = "One Campus. One Community.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CampusCyan
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Text(
                        text = "Private messaging built for your college.",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = CampusTextPrimaryDark
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (step == EmailOtpStep.ENTER_EMAIL) {
                            "Sign in with your verified institutional college email."
                        } else {
                            "Enter the 6-digit verification code sent to $activeTargetEmail."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = CampusTextSecondaryDark
                    )

                    Spacer(modifier = Modifier.height(22.dp))

                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = CampusNavySurfaceDark,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, CampusOutlineDark, RoundedCornerShape(22.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (step == EmailOtpStep.ENTER_EMAIL) {
                                OutlinedTextField(
                                    value = emailInput,
                                    onValueChange = {
                                        emailInput = it.take(120)
                                        errorMessage = null
                                    },
                                    label = { Text("Enter Your College Email") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Email, contentDescription = null, tint = CampusCyan)
                                    },
                                    trailingIcon = {
                                        if (liveDomainInfo != null) {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = "Authorized college domain",
                                                tint = CampusCyan
                                            )
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Email,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(onDone = { triggerSendOtp(isResend = false) }),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = CampusCyan,
                                        unfocusedBorderColor = CampusOutlineDark,
                                        focusedLabelColor = CampusCyan,
                                        unfocusedLabelColor = CampusTextSecondaryDark,
                                        focusedTextColor = CampusTextPrimaryDark,
                                        unfocusedTextColor = CampusTextPrimaryDark
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("email_input")
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (liveDomainInfo?.accountType == AccountType.FACULTY) Icons.Default.Badge else Icons.Default.School,
                                        contentDescription = null,
                                        tint = CampusCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = when (liveDomainInfo?.accountType) {
                                            AccountType.STUDENT -> "MITS Student account recognized"
                                            AccountType.FACULTY -> "MITS Faculty account recognized"
                                            null -> "Verified institutional email required"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (liveDomainInfo != null) CampusCyan else CampusTextSecondaryDark
                                    )
                                }

                                errorMessage?.let { ErrorStateCard(message = it) }

                                Button(
                                    onClick = { triggerSendOtp(isResend = false) },
                                    enabled = !isSendingOtp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .testTag("send_otp_button"),
                                    shape = MaterialTheme.shapes.medium,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CampusBlue,
                                        contentColor = Color.White
                                    )
                                ) {
                                    if (isSendingOtp) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            color = Color.White,
                                            strokeWidth = 2.5.dp
                                        )
                                    } else {
                                        Text("Send OTP", style = MaterialTheme.typography.titleSmall)
                                    }
                                }

                                Text(
                                    text = "Securely verify your college email to join CampusOne.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CampusTextSecondaryDark,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Verification Code",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = CampusTextPrimaryDark
                                        )
                                        Text(
                                            text = "${activeTargetEmail} (${DomainRolePolicy.roleLabel(detectedRole ?: AccountType.STUDENT)})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = CampusCyan
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            if (!isVerifyingOtp && !isSendingOtp) {
                                                step = EmailOtpStep.ENTER_EMAIL
                                                errorMessage = null
                                                infoMessage = null
                                                clearOtpDigits()
                                            }
                                        }
                                    ) {
                                        Text("Change Email", color = CampusCyan)
                                    }
                                }

                                infoMessage?.let { msg ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = CampusCyan.copy(alpha = 0.14f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = msg,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = CampusTextPrimaryDark,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    for (i in 0 until 6) {
                                        OutlinedTextField(
                                            value = otpDigits[i],
                                            onValueChange = { raw ->
                                                errorMessage = null
                                                val digits = raw.filter { it.isDigit() }
                                                when {
                                                    digits.length >= 6 -> {
                                                        val clip = digits.take(6)
                                                        for (idx in 0 until 6) {
                                                            otpDigits[idx] = clip[idx].toString()
                                                        }
                                                        focusRequesters[5].requestFocus()
                                                    }
                                                    digits.isNotEmpty() -> {
                                                        otpDigits[i] = digits.last().toString()
                                                        if (i < 5) focusRequesters[i + 1].requestFocus()
                                                    }
                                                    else -> {
                                                        otpDigits[i] = ""
                                                    }
                                                }
                                            },
                                            singleLine = true,
                                            textStyle = LocalTextStyle.current.copy(
                                                textAlign = TextAlign.Center,
                                                fontWeight = FontWeight.Bold,
                                                color = CampusTextPrimaryDark
                                            ),
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Number,
                                                imeAction = if (i == 5) ImeAction.Done else ImeAction.Next
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onDone = { if (i == 5) triggerVerifyOtp() }
                                            ),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = CampusCyan,
                                                unfocusedBorderColor = CampusOutlineDark,
                                                focusedTextColor = CampusTextPrimaryDark,
                                                unfocusedTextColor = CampusTextPrimaryDark
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .focusRequester(focusRequesters[i])
                                                .onPreviewKeyEvent { keyEvent ->
                                                    if (keyEvent.type == KeyEventType.KeyDown &&
                                                        keyEvent.key == Key.Backspace &&
                                                        otpDigits[i].isEmpty() &&
                                                        i > 0
                                                    ) {
                                                        otpDigits[i - 1] = ""
                                                        focusRequesters[i - 1].requestFocus()
                                                        true
                                                    } else false
                                                }
                                                .testTag("otp_digit_$i")
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val mins = otpExpiresRemainingSeconds / 60
                                    val secs = otpExpiresRemainingSeconds % 60
                                    Text(
                                        text = if (otpExpiresRemainingSeconds > 0) {
                                            "Expires in $mins:${secs.toString().padStart(2, '0')}"
                                        } else {
                                            "Code expired — request a new OTP"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CampusTextSecondaryDark
                                    )
                                    TextButton(
                                        onClick = { triggerSendOtp(isResend = true) },
                                        enabled = resendCooldownSeconds == 0 && !isSendingOtp && !isVerifyingOtp,
                                        modifier = Modifier.testTag("resend_otp_button")
                                    ) {
                                        Text(
                                            text = if (resendCooldownSeconds > 0) {
                                                "Resend in ${resendCooldownSeconds}s"
                                            } else {
                                                "Resend OTP"
                                            },
                                            color = if (resendCooldownSeconds == 0) CampusCyan else CampusTextSecondaryDark
                                        )
                                    }
                                }

                                errorMessage?.let { ErrorStateCard(message = it) }

                                Button(
                                    onClick = { triggerVerifyOtp() },
                                    enabled = !isVerifyingOtp && !isSendingOtp && otpExpiresRemainingSeconds > 0,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .testTag("verify_otp_button"),
                                    shape = MaterialTheme.shapes.medium,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CampusCyan,
                                        contentColor = CampusNavyDeep
                                    )
                                ) {
                                    if (isVerifyingOtp) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            color = CampusNavyDeep,
                                            strokeWidth = 2.5.dp
                                        )
                                    } else {
                                        Text(
                                            "Verify & Continue",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = CampusCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "MITS Gwalior Verified Campus Access",
                        style = MaterialTheme.typography.labelMedium,
                        color = CampusTextSecondaryDark
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    colleges: List<CollegeInfo>,
    onSubmit: (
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
        croppedProfileFile: File?,
        onDone: (Result<Unit>) -> Unit
    ) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val authUser = Firebase.auth.currentUser
    val availableColleges = colleges.ifEmpty { CollegeCatalog.defaultColleges }
    var selectedCollege by remember(availableColleges) { mutableStateOf(availableColleges.first()) }
    var collegeMenuExpanded by remember { mutableStateOf(false) }

    var verifiedCollegeEmail by remember {
        mutableStateOf(
            authUser?.email?.takeIf { it.isNotBlank() }
                ?: EmailOtpAuthClient.lastVerifiedEmail.orEmpty()
        )
    }

    LaunchedEffect(authUser?.uid) {
        val resolved = EmailOtpAuthClient.resolveAuthenticatedCollegeEmail(authUser)
        if (resolved.isNotBlank()) {
            verifiedCollegeEmail = resolved
        }
    }

    val resolvedRole = remember(verifiedCollegeEmail) {
        DomainRolePolicy.resolveForEmail(verifiedCollegeEmail)
    }
    val accountType = resolvedRole?.accountType
        ?: EmailOtpAuthClient.lastVerifiedRole
        ?: AccountType.STUDENT

    var username by remember {
        mutableStateOf(
            verifiedCollegeEmail.substringBefore("@").replace(Regex("[^a-zA-Z0-9._]"), "_").take(24)
        )
    }
    var fullName by remember { mutableStateOf("") }
    var branch by remember(selectedCollege) { mutableStateOf(selectedCollege.branches.firstOrNull() ?: "Computer Science") }
    var branchExpanded by remember { mutableStateOf(false) }
    var department by remember(selectedCollege) { mutableStateOf(selectedCollege.departments.firstOrNull() ?: "CSE") }
    var departmentExpanded by remember { mutableStateOf(false) }
    var semester by remember { mutableStateOf("Sem 1") }
    var enrollmentNumber by remember { mutableStateOf("") }
    var facultyId by remember { mutableStateOf("") }
    var designation by remember { mutableStateOf("Assistant Professor") }

    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    var croppedProfileFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraCapture by remember { mutableStateOf<Pair<Uri, File>?>(null) }

    var errorText by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(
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

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 580.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CampusLogoMark(size = 38.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Complete Profile", style = MaterialTheme.typography.titleLarge)
                            Text(
                                if (accountType == AccountType.FACULTY) "MITS Faculty Verification" else "MITS Student Verification",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(onClick = onSignOut) {
                        Text("Switch Account")
                    }
                }

                // Verified email & domain-locked role summary
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (accountType == AccountType.FACULTY) Icons.Default.Badge else Icons.Default.School,
                            contentDescription = null,
                            tint = CampusCyan
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = verifiedCollegeEmail.ifBlank { "Verified College Email" },
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Role: ${DomainRolePolicy.roleLabel(accountType)} • Real name is private by default",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.Default.Lock, contentDescription = "Locked by verified domain", tint = CampusCyan)
                    }
                }

                // Optional Profile Photo Upload
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(modifier = Modifier.size(72.dp)) {
                        val dpFile = croppedProfileFile
                        if (dpFile != null && dpFile.exists()) {
                            AsyncImage(
                                model = dpFile,
                                contentDescription = "Selected profile picture",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                            IconButton(
                                onClick = {
                                    runCatching { dpFile.delete() }
                                    croppedProfileFile = null
                                },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Remove photo", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        } else {
                            CampusAvatar(
                                username = username.ifBlank { "C1" },
                                size = 72.dp,
                                isFaculty = accountType == AccountType.FACULTY
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Profile Picture (Optional)", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    galleryLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Gallery")
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val capture = ChatFileManager.createCameraPhotoCapture(context)
                                        pendingCameraCapture = capture
                                        cameraLauncher.launch(capture.first)
                                    }.onFailure { err ->
                                        pendingCameraCapture = null
                                        errorText = if (err is ActivityNotFoundException) {
                                            "No camera app available on this device."
                                        } else {
                                            err.message ?: "Unable to open camera."
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Camera")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.filter { ch -> ch.isLetterOrDigit() || ch == '.' || ch == '_' }.take(30) },
                    label = { Text("Username (public handle)") },
                    prefix = { Text("@") },
                    leadingIcon = { Icon(Icons.Default.AlternateEmail, contentDescription = null) },
                    supportingText = { Text("3-30 chars: letters, numbers, '.' or '_'") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_username_input")
                )

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it.take(80) },
                    label = { Text("Full Name (private by default)") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_full_name_input")
                )

                ExposedDropdownMenuBox(
                    expanded = collegeMenuExpanded,
                    onExpandedChange = { collegeMenuExpanded = !collegeMenuExpanded }
                ) {
                    OutlinedTextField(
                        value = "${selectedCollege.shortName} — ${selectedCollege.name}",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Institution") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = collegeMenuExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = collegeMenuExpanded,
                        onDismissRequest = { collegeMenuExpanded = false }
                    ) {
                        availableColleges.forEach { college ->
                            DropdownMenuItem(
                                text = { Text("${college.shortName} — ${college.name}") },
                                onClick = {
                                    selectedCollege = college
                                    branch = college.branches.firstOrNull() ?: branch
                                    department = college.departments.firstOrNull() ?: department
                                    collegeMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                if (accountType == AccountType.STUDENT) {
                    ExposedDropdownMenuBox(
                        expanded = branchExpanded,
                        onExpandedChange = { branchExpanded = !branchExpanded }
                    ) {
                        OutlinedTextField(
                            value = branch,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Branch") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = branchExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = branchExpanded,
                            onDismissRequest = { branchExpanded = false }
                        ) {
                            selectedCollege.branches.forEachIndexed { idx, b ->
                                DropdownMenuItem(
                                    text = { Text(b) },
                                    onClick = {
                                        branch = b
                                        department = selectedCollege.departments.getOrElse(idx) { b }
                                        branchExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = enrollmentNumber,
                            onValueChange = { enrollmentNumber = it.uppercase().take(40) },
                            label = { Text("Enrollment No.") },
                            supportingText = { Text("Never shown publicly") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("onboarding_enrollment_input")
                        )
                        OutlinedTextField(
                            value = semester,
                            onValueChange = { semester = it.take(30) },
                            label = { Text("Year / Semester") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    ExposedDropdownMenuBox(
                        expanded = departmentExpanded,
                        onExpandedChange = { departmentExpanded = !departmentExpanded }
                    ) {
                        OutlinedTextField(
                            value = department,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Department") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = departmentExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = departmentExpanded,
                            onDismissRequest = { departmentExpanded = false }
                        ) {
                            selectedCollege.departments.forEachIndexed { idx, dept ->
                                DropdownMenuItem(
                                    text = { Text(dept) },
                                    onClick = {
                                        department = dept
                                        branch = selectedCollege.branches.getOrElse(idx) { dept }
                                        departmentExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = facultyId,
                        onValueChange = { facultyId = it.uppercase().take(40) },
                        label = { Text("Faculty ID") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_faculty_id_input")
                    )

                    OutlinedTextField(
                        value = designation,
                        onValueChange = { designation = it.take(60) },
                        label = { Text("Designation") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_designation_input")
                    )
                }

                errorText?.let { ErrorStateCard(message = it) }

                Button(
                    onClick = {
                        when {
                            verifiedCollegeEmail.isBlank() || resolvedRole == null ->
                                errorText = "Verified college email missing. Switch account and sign in again."
                            username.length < 3 ->
                                errorText = "Username must be at least 3 characters."
                            fullName.isBlank() ->
                                errorText = "Please enter your full name for campus verification."
                            accountType == AccountType.STUDENT && enrollmentNumber.isBlank() ->
                                errorText = "Enrollment number is required for student accounts."
                            accountType == AccountType.STUDENT && semester.isBlank() ->
                                errorText = "Year / Semester is required for student accounts."
                            accountType == AccountType.FACULTY && facultyId.isBlank() ->
                                errorText = "Faculty ID is required for faculty accounts."
                            accountType == AccountType.FACULTY && designation.isBlank() ->
                                errorText = "Designation is required for faculty accounts."
                            else -> {
                                errorText = null
                                isSubmitting = true
                                onSubmit(
                                    username,
                                    fullName,
                                    verifiedCollegeEmail,
                                    selectedCollege,
                                    branch,
                                    department,
                                    semester,
                                    enrollmentNumber,
                                    facultyId,
                                    designation,
                                    croppedProfileFile
                                ) { res ->
                                    isSubmitting = false
                                    res.onFailure { e -> errorText = e.localizedMessage ?: "Registration failed" }
                                }
                            }
                        }
                    },
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("complete_onboarding_button"),
                    shape = MaterialTheme.shapes.medium
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Text("Enter CampusOne", style = MaterialTheme.typography.titleSmall)
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    pendingCropUri?.let { uri ->
        GroupAvatarCropDialog(
            sourceUri = uri,
            onCancel = { pendingCropUri = null },
            onSaved = { file ->
                croppedProfileFile?.let { prev -> runCatching { prev.delete() } }
                croppedProfileFile = file
                pendingCropUri = null
            },
            onError = { msg ->
                errorText = msg
                pendingCropUri = null
            }
        )
    }
}
