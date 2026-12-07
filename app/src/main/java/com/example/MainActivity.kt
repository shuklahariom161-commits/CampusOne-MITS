package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.CampusRepository
import com.example.data.MessagingAndFeedRepository
import com.example.data.UserAccount
import com.example.data.authStateFlow
import com.example.data.configureAppCheck
import com.example.data.signOutUser
import com.example.ui.components.CampusLogoMark
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CampusAiAssistantSheet
import com.example.ui.screens.ChatTabScreen
import com.example.ui.screens.GroupsTabScreen
import com.example.ui.screens.NotificationsSheet
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.UpdatesTabScreen
import com.example.ui.screens.YouProfileScreen
import com.example.ui.theme.CampusOneTheme
import com.example.viewmodel.CampusViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class CampusTab(val label: String, val icon: ImageVector, val testTag: String) {
    CHAT("Chat", Icons.AutoMirrored.Filled.Chat, "nav_tab_chat"),
    UPDATES("Updates", Icons.Default.NotificationsActive, "nav_tab_updates"),
    GROUPS("Groups", Icons.Default.Groups, "nav_tab_groups"),
    YOU("You", Icons.Default.Person, "nav_tab_you")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val appContext = remember(context) { context.applicationContext }
            val scope = rememberCoroutineScope()

            val authInstance by produceState<FirebaseAuth?>(initialValue = null) {
                value = withContext(Dispatchers.IO) { Firebase.auth }
            }

            val auth = authInstance
            if (auth == null) {
                CampusOneTheme(darkTheme = true) {
                    StartupLoadingScaffold("Starting CampusOne...")
                }
                return@setContent
            }

            val currentUser by remember(auth) { auth.authStateFlow() }
                .collectAsStateWithLifecycle(initialValue = auth.currentUser)

            val user: FirebaseUser? = currentUser
            if (user == null) {
                CampusOneTheme(darkTheme = true) {
                    AuthScreen(onAuthSuccess = {})
                }
            } else {
                val firestore by produceState<FirebaseFirestore?>(initialValue = null, user.uid, appContext) {
                    value = withContext(Dispatchers.IO) {
                        FirebaseFirestore.getInstance(
                            appContext.getString(R.string.firestore_database_id)
                        )
                    }
                }
                val db = firestore
                if (db == null) {
                    CampusOneTheme(darkTheme = true) {
                        StartupLoadingScaffold("Syncing CampusOne...")
                    }
                } else {
                    key(user.uid) {
                        val vm: CampusViewModel = viewModel(
                            key = user.uid,
                            factory = viewModelFactory {
                                initializer {
                                    val campusRepo = CampusRepository(db, auth)
                                    val feedRepo = MessagingAndFeedRepository(db, campusRepo, auth)
                                    CampusViewModel(campusRepo, feedRepo, user.uid)
                                }
                            }
                        )
                        val darkThemeOverride by vm.darkThemeOverride.collectAsStateWithLifecycle()
                        val useDark = darkThemeOverride ?: isSystemInDarkTheme()

                        CampusOneTheme(darkTheme = useDark) {
                            AuthenticatedRoot(
                                vm = vm,
                                onSignOut = {
                                    signOutUser(scope = scope)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StartupLoadingScaffold(statusText: String) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CampusLogoMark(size = 56.dp)
            Spacer(modifier = Modifier.height(16.dp))
            Text(statusText, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(16.dp))
            LoadingSkeletonList(count = 3)
        }
    }
}

@Composable
private fun AuthenticatedRoot(
    vm: CampusViewModel,
    onSignOut: () -> Unit
) {
    val myAccountState by vm.myAccountState.collectAsStateWithLifecycle()
    val collegesState by vm.collegesState.collectAsStateWithLifecycle()

    when (val accountState = myAccountState) {
        is UiState.Loading -> {
            Scaffold { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CampusLogoMark(size = 56.dp)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Syncing CampusOne...", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(16.dp))
                    LoadingSkeletonList(count = 3)
                }
            }
        }

        is UiState.Error -> {
            Scaffold { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ErrorStateCard(message = accountState.message)
                        OutlinedButton(onClick = onSignOut) {
                            Text("Sign Out")
                        }
                    }
                }
            }
        }

        is UiState.Success -> {
            val account = accountState.data
            if (account == null || !account.profileCompleted) {
                val colleges = (collegesState as? UiState.Success)?.data.orEmpty()
                OnboardingScreen(
                    colleges = colleges,
                    onSubmit = { username, fullName, verifiedCollegeEmail, college, branch, department, semester, enrollment, facultyId, designation, croppedProfileFile, onDone ->
                        vm.completeOnboarding(
                            username = username,
                            fullName = fullName,
                            verifiedCollegeEmail = verifiedCollegeEmail,
                            college = college,
                            branch = branch,
                            department = department,
                            semester = semester,
                            enrollmentNumber = enrollment,
                            facultyId = facultyId,
                            designation = designation,
                            croppedProfileFile = croppedProfileFile,
                            onDone = onDone
                        )
                    },
                    onSignOut = onSignOut
                )
            } else if (account.accountSuspended) {
                Scaffold { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 460.dp)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            EmptyStateView(
                                icon = Icons.Default.Block,
                                title = "Account Suspended",
                                subtitle = "Your CampusOne access has been paused by campus administration.",
                                actionLabel = "Sign Out",
                                onAction = onSignOut
                            )
                        }
                    }
                }
            } else {
                MainAppShell(
                    me = account,
                    vm = vm,
                    onSignOut = onSignOut
                )
            }
        }
    }
}

@Composable
private fun MainAppShell(
    me: UserAccount,
    vm: CampusViewModel,
    onSignOut: () -> Unit
) {
    var currentTab by rememberSaveable { mutableStateOf(CampusTab.CHAT) }
    var showNotifications by remember { mutableStateOf(false) }
    var showAiAssistant by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm, me.onlineVisibility) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> vm.setPresence(true)
                Lifecycle.Event.ON_STOP -> vm.setPresence(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            vm.setPresence(true)
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(vm) {
        vm.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val conversationsState by vm.conversationsState.collectAsStateWithLifecycle()
    val activeConversationId by vm.activeConversationId.collectAsStateWithLifecycle()
    val activeMessagesState by vm.activeMessagesState.collectAsStateWithLifecycle()
    val directoryState by vm.directoryState.collectAsStateWithLifecycle()
    val connectionsState by vm.connectionsState.collectAsStateWithLifecycle()
    val userConnectionsState by vm.userConnectionsState.collectAsStateWithLifecycle()
    val blockedUsersState by vm.blockedUsersState.collectAsStateWithLifecycle()
    val notificationsState by vm.notificationsState.collectAsStateWithLifecycle()
    val statusesState by vm.statusesState.collectAsStateWithLifecycle()
    val ownerStatusViewsState by vm.ownerStatusViewsState.collectAsStateWithLifecycle()
    val ownerStatusReactionsState by vm.ownerStatusReactionsState.collectAsStateWithLifecycle()
    val myStatusReactionsState by vm.myStatusReactionsState.collectAsStateWithLifecycle()
    val groupsState by vm.groupsState.collectAsStateWithLifecycle()
    val activeGroupId by vm.activeGroupId.collectAsStateWithLifecycle()
    val activeGroupMessagesState by vm.activeGroupMessagesState.collectAsStateWithLifecycle()
    val devicesState by vm.devicesState.collectAsStateWithLifecycle()
    val darkThemeOverride by vm.darkThemeOverride.collectAsStateWithLifecycle()
    val pendingUploads by vm.pendingUploads.collectAsStateWithLifecycle()
    val attachmentDownloads by vm.attachmentDownloads.collectAsStateWithLifecycle()
    val groupPhotoBusy by vm.groupPhotoBusy.collectAsStateWithLifecycle()

    val directory = (directoryState as? UiState.Success)?.data.orEmpty()
    val connections = (connectionsState as? UiState.Success)?.data.orEmpty()
    val userConnections = (userConnectionsState as? UiState.Success)?.data
    val blockedUsers = (blockedUsersState as? UiState.Success)?.data.orEmpty()
    val ownerStatusViews = (ownerStatusViewsState as? UiState.Success)?.data.orEmpty()
    val ownerStatusReactions = (ownerStatusReactionsState as? UiState.Success)?.data.orEmpty()
    val myStatusReactions = (myStatusReactionsState as? UiState.Success)?.data.orEmpty()
    val filteredNotificationsState = remember(notificationsState, me.notifyStatuses) {
        when (val st = notificationsState) {
            is UiState.Success -> UiState.Success(
                if (me.notifyStatuses) st.data
                else st.data.filterNot { it.type == "STATUS_POST" || it.type == "STATUS_REACTION" }
            )
            else -> st
        }
    }
    val notifications = (filteredNotificationsState as? UiState.Success)?.data.orEmpty()
    val unreadNotifCount = remember(notifications) { notifications.count { !it.readFlag } }
    val conversations = (conversationsState as? UiState.Success)?.data.orEmpty()
    val unreadChatsCount = remember(conversations, me.userId) {
        conversations.sumOf { it.unreadFor(me.userId) }
    }

    // Back from secondary top-level tab returns to Chat when no detail pane is active
    BackHandler(
        enabled = currentTab != CampusTab.CHAT &&
            activeConversationId == null &&
            activeGroupId == null &&
            !showNotifications
    ) {
        currentTab = CampusTab.CHAT
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 720.dp

        val hideMobileBottomBar = !isWide && (
            (currentTab == CampusTab.CHAT && activeConversationId != null) ||
                (currentTab == CampusTab.GROUPS && activeGroupId != null)
            )

        Scaffold(
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.imePadding()
                )
            },
            contentWindowInsets = WindowInsets.systemBars,
            bottomBar = {
                if (!isWide && !hideMobileBottomBar) {
                    NavigationBar {
                        CampusTab.entries.forEach { tab ->
                            val badgeCount = if (tab == CampusTab.CHAT) unreadChatsCount else 0
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (badgeCount > 0) Badge { Text("$badgeCount") }
                                        }
                                    ) {
                                        Icon(tab.icon, contentDescription = tab.label)
                                    }
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (isWide) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        header = {
                            Box(modifier = Modifier.padding(vertical = 12.dp)) {
                                CampusLogoMark(size = 38.dp)
                            }
                        }
                    ) {
                        CampusTab.entries.forEach { tab ->
                            val badgeCount = if (tab == CampusTab.CHAT) unreadChatsCount else 0
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (badgeCount > 0) Badge { Text("$badgeCount") }
                                        }
                                    ) {
                                        Icon(tab.icon, contentDescription = tab.label)
                                    }
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        CampusTab.CHAT -> ChatTabScreen(
                            me = me,
                            conversationsState = conversationsState,
                            activeConversationId = activeConversationId,
                            activeMessagesState = activeMessagesState,
                            directoryState = directoryState,
                            connectionsState = connectionsState,
                            userConnections = userConnections,
                            blockedUsers = blockedUsers,
                            unreadNotificationCount = unreadNotifCount,
                            onSelectConversation = vm::selectConversation,
                            onOpenNotifications = { showNotifications = true },
                            onOpenAiAssistant = { showAiAssistant = true },
                            onSendConnectionRequest = vm::sendConnectionRequest,
                            onRespondConnectionRequest = vm::respondConnectionRequest,
                            onRemoveConnection = vm::removeConnection,
                            onStartChatWith = { peer ->
                                vm.startChatWith(peer)
                            },
                            onSendMessage = vm::sendChatMessage,
                            pendingUploads = pendingUploads,
                            attachmentDownloads = attachmentDownloads,
                            onSendAttachment = { conv, uri, forcedType, caption, replyTo, onQueued ->
                                vm.sendChatAttachment(context, conv, uri, forcedType, caption, replyTo, onQueued)
                            },
                            onRetryUpload = vm::retryAttachmentUpload,
                            onDismissUpload = vm::dismissPendingUpload,
                            onDownloadAttachment = { payload -> vm.downloadAttachment(context, payload) },
                            onSaveAttachment = { payload -> vm.saveAttachmentToDownloads(context, payload) },
                            onOpenAttachmentExternal = { payload -> vm.openAttachmentExternally(context, payload) },
                            onShareAttachment = { payload -> vm.shareAttachment(context, payload) },
                            onMediaError = vm::notifyMessage,
                            onMarkRead = vm::markConversationRead,
                            onSetTyping = vm::setTyping,
                            onToggleReaction = vm::toggleMessageReaction,
                            onEditMessage = vm::editMessage,
                            onDeleteMessage = vm::deleteMessage,
                            onUpdateConvPref = vm::updateConversationPreference,
                            onBlockUser = vm::blockUser,
                            onReport = vm::submitReport
                        )

                        CampusTab.UPDATES -> UpdatesTabScreen(
                            me = me,
                            statusesState = statusesState,
                            directory = directory,
                            connections = connections,
                            userConnections = userConnections,
                            blockedUsers = blockedUsers,
                            ownerStatusViews = ownerStatusViews,
                            ownerStatusReactions = ownerStatusReactions,
                            myStatusReactions = myStatusReactions,
                            onPostStatus = vm::postStatus,
                            onDeleteStatus = vm::deleteStatus,
                            onRecordView = vm::recordStatusView,
                            onToggleReaction = vm::toggleStatusReaction,
                            onOpenAiAssistant = { showAiAssistant = true }
                        )

                        CampusTab.GROUPS -> GroupsTabScreen(
                            me = me,
                            groupsState = groupsState,
                            activeGroupId = activeGroupId,
                            activeGroupMessagesState = activeGroupMessagesState,
                            directory = directory,
                            groupPhotoBusy = groupPhotoBusy,
                            onSelectGroup = vm::selectGroup,
                            onCreateGroup = { name, desc, cat, branchR, deptR, semR, subj, priv, joinPol, allowMembersEdit, croppedFile ->
                                vm.createGroup(
                                    name = name,
                                    description = desc,
                                    category = cat,
                                    branchRestriction = branchR,
                                    departmentRestriction = deptR,
                                    semesterRestriction = semR,
                                    subject = subj,
                                    privacy = priv,
                                    joinPolicy = joinPol,
                                    allowMembersEditInfo = allowMembersEdit,
                                    croppedPhotoFile = croppedFile
                                ) { gid ->
                                    vm.selectGroup(gid)
                                }
                            },
                            onUpdateGroupPhoto = vm::updateGroupPhoto,
                            onRemoveGroupPhoto = vm::removeGroupPhoto,
                            onUpdateGroupDetails = vm::updateGroupDetails,
                            onJoinPublicGroup = vm::joinPublicGroup,
                            onRequestJoinGroup = vm::requestJoinGroup,
                            onReviewRequest = vm::reviewGroupJoinRequest,
                            onUpdateMembership = vm::updateGroupMembership,
                            onSendGroupMessage = vm::sendGroupMessage,
                            pendingUploads = pendingUploads,
                            attachmentDownloads = attachmentDownloads,
                            onSendGroupAttachment = { grp, uri, forcedType, caption, replyTo, onQueued ->
                                vm.sendGroupAttachment(context, grp, uri, forcedType, caption, replyTo, onQueued)
                            },
                            onRetryUpload = vm::retryAttachmentUpload,
                            onDismissUpload = vm::dismissPendingUpload,
                            onDownloadAttachment = { payload -> vm.downloadAttachment(context, payload) },
                            onSaveAttachment = { payload -> vm.saveAttachmentToDownloads(context, payload) },
                            onOpenAttachmentExternal = { payload -> vm.openAttachmentExternally(context, payload) },
                            onShareAttachment = { payload -> vm.shareAttachment(context, payload) },
                            onMediaError = vm::notifyMessage,
                            onToggleGroupReaction = vm::toggleGroupReaction
                        )

                        CampusTab.YOU -> YouProfileScreen(
                            me = me,
                            blockedUsers = blockedUsers,
                            devicesState = devicesState,
                            unreadNotificationCount = unreadNotifCount,
                            darkThemeOverride = darkThemeOverride,
                            onToggleTheme = vm::toggleDarkTheme,
                            onOpenNotifications = { showNotifications = true },
                            onUpdateProfile = vm::updateProfile,
                            onSavePreferences = vm::updatePrivacyAndNotifications,
                            onUnblockUser = vm::unblockUser,
                            onRevokeDevice = vm::revokeDevice,
                            onSignOut = onSignOut,
                            onDeleteAccount = {
                                vm.deleteAccount(onDeleted = onSignOut)
                            }
                        )
                    }
                }
            }
        }
        }

        if (showNotifications) {
            NotificationsSheet(
                notificationsState = filteredNotificationsState,
                onMarkRead = vm::markNotificationRead,
                onMarkAllRead = vm::markAllNotificationsRead,
                onDismiss = { showNotifications = false }
            )
        }

        if (showAiAssistant) {
            CampusAiAssistantSheet(
                me = me,
                onDismiss = { showAiAssistant = false },
                onCopiedMessage = vm::showMessage
            )
        }
    }
}
