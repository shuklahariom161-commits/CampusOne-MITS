package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AccountType
import com.example.data.CollegeCatalog
import com.example.data.CollegeInfo
import com.example.data.GoogleSignInButton
import com.example.ui.components.CampusLogoMark
import com.example.ui.components.ErrorStateCard
import com.example.ui.theme.CampusCyan
import com.example.ui.theme.CampusNavy
import com.example.ui.theme.CampusNavyDeep
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@Composable
fun AuthScreen(onAuthSuccess: () -> Unit) {
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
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
                            .height(210.dp)
                            .clip(MaterialTheme.shapes.extraLarge)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_campus_hero),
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
                                            CampusNavyDeep.copy(alpha = 0.88f)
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
                            CampusLogoMark(size = 48.dp)
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "CampusOne",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White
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
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Connect with verified students and faculty by branch, join academic groups, and share 24-hour campus updates while keeping your real name private by default.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    FeatureRow(
                        icon = Icons.Default.VerifiedUser,
                        title = "Privacy-First Identity",
                        subtitle = "Username-first profiles; real names & enrollment numbers stay hidden unless you opt in."
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    FeatureRow(
                        icon = Icons.Default.Groups,
                        title = "Branches, Faculty & Clubs",
                        subtitle = "Dedicated feeds for Faculty Updates, Branch Updates, Central Announcements & Study Groups."
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    FeatureRow(
                        icon = Icons.Default.Lock,
                        title = "Verified Campus Access",
                        subtitle = "Institutional domain validation, block lists, and linked session management."
                    )
                }

                Column(modifier = Modifier.padding(top = 24.dp)) {
                    errorMessage?.let {
                        ErrorStateCard(message = it)
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    GoogleSignInButton(
                        onAuthSuccess = {
                            errorMessage = null
                            onAuthSuccess()
                        },
                        onAuthError = { errorMessage = it }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Sign in securely with Google, then complete your Student or Faculty college verification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, subtitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), MaterialTheme.shapes.medium)
            .padding(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    colleges: List<CollegeInfo>,
    onSubmit: (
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
        facultyDesignation: String,
        onDone: (Result<Unit>) -> Unit
    ) -> Unit,
    onSignOut: () -> Unit
) {
    val authUser = Firebase.auth.currentUser
    val availableColleges = colleges.ifEmpty { CollegeCatalog.defaultColleges }
    var selectedCollege by remember(availableColleges) { mutableStateOf(availableColleges.first()) }
    var collegeMenuExpanded by remember { mutableStateOf(false) }

    var username by remember {
        mutableStateOf(
            authUser?.email?.substringBefore("@")?.replace(Regex("[^a-zA-Z0-9._]"), "_")?.take(24) ?: ""
        )
    }
    var realName by remember { mutableStateOf(authUser?.displayName ?: "") }
    var collegeEmail by remember { mutableStateOf(authUser?.email ?: "") }
    var accountType by remember { mutableStateOf(AccountType.STUDENT) }

    var branch by remember(selectedCollege) { mutableStateOf(selectedCollege.branches.firstOrNull() ?: "Computer Science") }
    var branchExpanded by remember { mutableStateOf(false) }
    var department by remember(selectedCollege) { mutableStateOf(selectedCollege.departments.firstOrNull() ?: "CSE") }
    var semester by remember { mutableStateOf("Sem 6") }
    var enrollmentNumber by remember { mutableStateOf("") }
    var facultyDesignation by remember { mutableStateOf("Assistant Professor") }

    var errorText by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    val domainApproved = remember(collegeEmail, selectedCollege) {
        CollegeCatalog.isApprovedDomain(collegeEmail, selectedCollege)
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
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
                            Text("Campus Verification", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Complete your verified identity",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(onClick = onSignOut) {
                        Text("Switch Account")
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = CampusNavy)
                        Text(
                            "Your real name is hidden by default. Your @username is your primary CampusOne identity.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                // Account Type Selector (Only Student or Faculty; Admin cannot be self-assigned)
                Text("Account Type", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = accountType == AccountType.STUDENT,
                        onClick = { accountType = AccountType.STUDENT },
                        label = { Text("Student") },
                        leadingIcon = { Icon(Icons.Default.School, contentDescription = null) },
                        modifier = Modifier.testTag("account_type_student")
                    )
                    FilterChip(
                        selected = accountType == AccountType.FACULTY,
                        onClick = { accountType = AccountType.FACULTY },
                        label = { Text("Faculty") },
                        leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) },
                        modifier = Modifier.testTag("account_type_faculty")
                    )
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
                    value = realName,
                    onValueChange = { realName = it.take(80) },
                    label = { Text("Real Name (private by default)") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_realname_input")
                )

                // College Picker
                ExposedDropdownMenuBox(
                    expanded = collegeMenuExpanded,
                    onExpandedChange = { collegeMenuExpanded = !collegeMenuExpanded }
                ) {
                    OutlinedTextField(
                        value = "${selectedCollege.shortName} — ${selectedCollege.name}",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Approved College") },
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

                OutlinedTextField(
                    value = collegeEmail,
                    onValueChange = { collegeEmail = it.trim().take(120) },
                    label = { Text("College Email ID") },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    supportingText = {
                        val domainsText = selectedCollege.domains.joinToString(", ") { "@$it" }
                        Text(
                            if (domainApproved) "Approved institutional domain matched ($domainsText)"
                            else "Approved domains for ${selectedCollege.shortName}: $domainsText. Other emails enter Pending Verification."
                        )
                    },
                    trailingIcon = {
                        if (domainApproved) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Approved domain", tint = CampusCyan)
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_email_input")
                )

                // Branch Dropdown
                ExposedDropdownMenuBox(
                    expanded = branchExpanded,
                    onExpandedChange = { branchExpanded = !branchExpanded }
                ) {
                    OutlinedTextField(
                        value = branch,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(if (accountType == AccountType.STUDENT) "Branch" else "Department") },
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

                if (accountType == AccountType.STUDENT) {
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
                            label = { Text("Semester / Year") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = facultyDesignation,
                        onValueChange = { facultyDesignation = it.take(60) },
                        label = { Text("Faculty Designation") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                errorText?.let { ErrorStateCard(message = it) }

                Button(
                    onClick = {
                        when {
                            username.length < 3 -> errorText = "Username must be at least 3 characters."
                            realName.isBlank() -> errorText = "Please enter your real name for verification."
                            !collegeEmail.contains("@") -> errorText = "Enter a valid college email ID."
                            accountType == AccountType.STUDENT && enrollmentNumber.isBlank() ->
                                errorText = "Enrollment number is required for student verification."
                            else -> {
                                errorText = null
                                isSubmitting = true
                                val googleMatches = authUser?.email.equals(collegeEmail, ignoreCase = true)
                                onSubmit(
                                    username,
                                    realName,
                                    collegeEmail,
                                    domainApproved && (googleMatches || authUser?.isEmailVerified == true),
                                    accountType,
                                    selectedCollege,
                                    branch,
                                    department,
                                    semester,
                                    enrollmentNumber,
                                    facultyDesignation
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
}
