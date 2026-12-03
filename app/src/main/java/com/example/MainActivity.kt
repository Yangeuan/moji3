package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.ai.AiDistillationService
import com.example.data.ai.AiEngineConfigState
import com.example.data.ai.AiProviderConfigStore
import com.example.data.ai.AiProviderProfile
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.configureAppCheck
import com.example.data.firebase.signOutUser
import com.example.data.local.LocalRoomLearningRepository
import com.example.data.local.MoWuLocalDatabase
import com.example.data.model.ConversationSource
import com.example.data.model.DistillationTemplate
import com.example.data.model.UiState
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.UserPreferencesStore
import com.example.data.repository.LearningRepository
import com.example.data.repository.LearningRepositoryContract
import com.example.notifications.ReviewReminderManager
import com.example.share.IncomingSharePayload
import com.example.share.ShareIntentParser
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ImportScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.PracticeHubScreen
import com.example.ui.screens.PracticeMode
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SessionDetailScreen
import com.example.ui.screens.SocraticCoachScreen
import com.example.ui.screens.StudioHomeScreen
import com.example.ui.theme.MoWuTheme
import com.example.ui.theme.warmPaperCanvas
import com.example.viewmodel.ImportChannel
import com.example.viewmodel.MoWuViewModel
import com.example.widget.MoWuWidgetSnapshotStore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val ROUTE_STUDIO = "studio"
private const val ROUTE_LIBRARY = "library"
private const val ROUTE_PRACTICE = "practice"
private const val ROUTE_PROFILE = "profile"
private const val ROUTE_IMPORT = "import"
private const val ROUTE_SESSION_DETAIL = "session_detail"
private const val ROUTE_SOCRATIC = "socratic_coach"

private data class TopNavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val TOP_DESTINATIONS = listOf(
    TopNavDestination(ROUTE_STUDIO, R.string.nav_studio, Icons.Filled.AutoStories, Icons.Outlined.AutoStories),
    TopNavDestination(ROUTE_LIBRARY, R.string.nav_library, Icons.Filled.MenuBook, Icons.Outlined.MenuBook),
    TopNavDestination(ROUTE_PRACTICE, R.string.nav_practice, Icons.Filled.Psychology, Icons.Outlined.Psychology),
    TopNavDestination(ROUTE_PROFILE, R.string.nav_profile, Icons.Filled.Person, Icons.Outlined.Person),
)

class MainActivity : ComponentActivity() {

    private val _pendingSharePayload = MutableStateFlow<IncomingSharePayload?>(null)
    private val pendingSharePayload = _pendingSharePayload.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1 (MANDATORY): Configure App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        // Ensure notification channel exists for optional daily review reminders
        ReviewReminderManager.ensureChannel(this)

        // Parse incoming system share intent (forwarded from ShareReceiverActivity or direct share)
        extractIncomingShare(intent)

        enableEdgeToEdge()

        setContent {
            val context = LocalContext.current
            val prefsStore = remember(context) { UserPreferencesStore(context.applicationContext) }
            val aiConfigStore = remember(context) { AiProviderConfigStore(context.applicationContext) }
            val preferences by prefsStore.preferencesFlow.collectAsStateWithLifecycle(
                initialValue = UserPreferences()
            )
            val aiConfig by aiConfigStore.configFlow.collectAsStateWithLifecycle(
                initialValue = AiEngineConfigState()
            )
            val appScope = rememberCoroutineScope()

            MoWuTheme(darkTheme = preferences.isDarkTheme) {
                MoWuAppRoot(
                    preferences = preferences,
                    aiConfigStore = aiConfigStore,
                    aiConfig = aiConfig,
                    onToggleDarkTheme = { enabled ->
                        appScope.launch { prefsStore.setDarkTheme(enabled) }
                    },
                    onSetLocalMode = { enabled ->
                        appScope.launch { prefsStore.setLocalMode(enabled) }
                    },
                    onSelectDefaultSource = { src ->
                        appScope.launch { prefsStore.setDefaultSource(src) }
                    },
                    onSelectDefaultTemplate = { tpl ->
                        appScope.launch { prefsStore.setDefaultTemplate(tpl) }
                    },
                    onUpdateCustomPromptNote = { note ->
                        appScope.launch { prefsStore.setCustomPromptNote(note) }
                    },
                    onSelectDailyGoal = { goal ->
                        appScope.launch { prefsStore.setDailyGoalCards(goal) }
                    },
                    onToggleReminder = { enabled, hour ->
                        appScope.launch {
                            prefsStore.setReminderSettings(enabled, hour)
                            if (enabled) {
                                ReviewReminderManager.scheduleDailyReminder(context.applicationContext, hour)
                            } else {
                                ReviewReminderManager.cancelDailyReminder(context.applicationContext)
                            }
                        }
                    },
                    pendingSharePayloadFlow = pendingSharePayload,
                    onConsumeSharePayload = { _pendingSharePayload.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingShare(intent)
    }

    private fun extractIncomingShare(intent: Intent?) {
        val payload = ShareIntentParser.parse(intent, referrer?.toString())
        if (payload != null && payload.hasContent) {
            _pendingSharePayload.value = payload
        }
    }
}

@Composable
private fun MoWuAppRoot(
    preferences: UserPreferences,
    aiConfigStore: AiProviderConfigStore,
    aiConfig: AiEngineConfigState,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSetLocalMode: (Boolean) -> Unit,
    onSelectDefaultSource: (ConversationSource) -> Unit,
    onSelectDefaultTemplate: (DistillationTemplate) -> Unit,
    onUpdateCustomPromptNote: (String) -> Unit,
    onSelectDailyGoal: (Int) -> Unit,
    onToggleReminder: (Boolean, Int) -> Unit,
    pendingSharePayloadFlow: kotlinx.coroutines.flow.StateFlow<IncomingSharePayload?>,
    onConsumeSharePayload: () -> Unit
) {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val pendingShare by pendingSharePayloadFlow.collectAsStateWithLifecycle()
    val user = currentUser

    val activeLocalMode = preferences.isLocalMode

    if (!activeLocalMode && user == null) {
        AuthScreen(
            hasPendingShare = pendingShare?.hasContent == true,
            onAuthSuccess = { onSetLocalMode(false) },
            onEnterLocalMode = { onSetLocalMode(true) }
        )
    } else {
        val sessionKey = if (activeLocalMode) "local_device_user" else user!!.uid
        key(sessionKey, activeLocalMode) {
            MoWuAuthenticatedShell(
                currentUserId = sessionKey,
                isLocalMode = activeLocalMode,
                isSignedInToGoogle = user != null,
                displayName = if (activeLocalMode) "免登录本地研习者" else user?.displayName.orEmpty(),
                email = if (activeLocalMode) "本机 Room 离线数据库 · 无需账号" else user?.email.orEmpty(),
                preferences = preferences,
                aiConfigStore = aiConfigStore,
                aiConfig = aiConfig,
                onToggleDarkTheme = onToggleDarkTheme,
                onSetLocalMode = onSetLocalMode,
                onSelectDefaultSource = onSelectDefaultSource,
                onSelectDefaultTemplate = onSelectDefaultTemplate,
                onUpdateCustomPromptNote = onUpdateCustomPromptNote,
                onSelectDailyGoal = onSelectDailyGoal,
                onToggleReminder = onToggleReminder,
                pendingSharePayloadFlow = pendingSharePayloadFlow,
                onConsumeSharePayload = onConsumeSharePayload
            )
        }
    }
}

@Composable
private fun MoWuAuthenticatedShell(
    currentUserId: String,
    isLocalMode: Boolean,
    isSignedInToGoogle: Boolean,
    displayName: String,
    email: String,
    preferences: UserPreferences,
    aiConfigStore: AiProviderConfigStore,
    aiConfig: AiEngineConfigState,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSetLocalMode: (Boolean) -> Unit,
    onSelectDefaultSource: (ConversationSource) -> Unit,
    onSelectDefaultTemplate: (DistillationTemplate) -> Unit,
    onUpdateCustomPromptNote: (String) -> Unit,
    onSelectDailyGoal: (Int) -> Unit,
    onToggleReminder: (Boolean, Int) -> Unit,
    pendingSharePayloadFlow: kotlinx.coroutines.flow.StateFlow<IncomingSharePayload?>,
    onConsumeSharePayload: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModelKey = if (isLocalMode) "mowu_local_vm" else "mowu_cloud_$currentUserId"
    val viewModel: MoWuViewModel = viewModel(
        key = viewModelKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val repo: LearningRepositoryContract = if (isLocalMode) {
                    LocalRoomLearningRepository(MoWuLocalDatabase.getInstance(app).dao())
                } else {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    LearningRepository(db)
                }
                MoWuViewModel(
                    repository = repo,
                    aiService = AiDistillationService(providerConfigStore = aiConfigStore),
                    currentUserId = currentUserId,
                    isLocalMode = isLocalMode
                )
            }
        }
    )

    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val flashcardsState by viewModel.flashcardsState.collectAsStateWithLifecycle()
    val quizzesState by viewModel.quizzesState.collectAsStateWithLifecycle()
    val misconceptionsState by viewModel.misconceptionsState.collectAsStateWithLifecycle()
    val feynmanAttemptsState by viewModel.feynmanAttemptsState.collectAsStateWithLifecycle()
    val dailyLogsState by viewModel.dailyLogsState.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val feynmanLabState by viewModel.feynmanState.collectAsStateWithLifecycle()
    val socraticState by viewModel.socraticState.collectAsStateWithLifecycle()
    val isGeneratingBonusQuiz by viewModel.isGeneratingBonusQuiz.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val incomingSharePayload by pendingSharePayloadFlow.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    var activePracticeMode by rememberSaveable { mutableStateOf(PracticeMode.FLASHCARDS) }
    var practiceSessionFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var practiceTopicFilter by rememberSaveable { mutableStateOf<String?>(null) }

    // Keep default import source & distillation template synced with persisted user preferences
    LaunchedEffect(preferences.defaultSource) {
        viewModel.applyDefaultSource(preferences.defaultSource)
    }
    LaunchedEffect(preferences.defaultTemplate, preferences.customPromptNote) {
        viewModel.applyDefaultTemplatePreferences(
            template = preferences.defaultTemplate,
            customNote = preferences.customPromptNote
        )
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Route incoming system share payload straight into ImportScreen and auto-trigger engine analysis
    LaunchedEffect(incomingSharePayload?.id) {
        val payload = incomingSharePayload
        if (payload != null && payload.hasContent) {
            onConsumeSharePayload()
            viewModel.receiveSharedPayloadAndAnalyze(payload, context.contentResolver)
            navController.navigate(ROUTE_IMPORT) {
                launchSingleTop = true
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showTopLevelNav = currentRoute in TOP_DESTINATIONS.map { it.route }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val sessionsList = (sessionsState as? UiState.Success)?.data.orEmpty()
    val flashcardsList = (flashcardsState as? UiState.Success)?.data.orEmpty()
    val quizzesList = (quizzesState as? UiState.Success)?.data.orEmpty()
    val misconceptionsList = (misconceptionsState as? UiState.Success)?.data.orEmpty()
    val feynmanList = (feynmanAttemptsState as? UiState.Success)?.data.orEmpty()
    val dailyLogsList = (dailyLogsState as? UiState.Success)?.data.orEmpty()

    // Keep Home Screen Review Widget synced with live flashcards & study streak
    LaunchedEffect(flashcardsList, dailyLogsList) {
        MoWuWidgetSnapshotStore.updateFromData(
            context = context,
            flashcards = flashcardsList,
            dailyLogs = dailyLogsList
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .warmPaperCanvas()
    ) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showTopLevelNav && !useNavRail) {
                    Column {
                        HorizontalDivider(
                            color = MoWuTheme.colors.hairlineBorder.copy(alpha = 0.8f),
                            thickness = 0.8.dp
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            tonalElevation = 0.dp
                        ) {
                            TOP_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        TOP_DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_STUDIO,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                    ) {
                        composable(ROUTE_STUDIO) {
                            Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent) { pad ->
                                Box(Modifier.padding(top = pad.calculateTopPadding())) {
                                    StudioHomeScreen(
                                        sessionsState = sessionsState,
                                        flashcardsState = flashcardsState,
                                        quizzesState = quizzesState,
                                        misconceptionsState = misconceptionsState,
                                        feynmanState = feynmanAttemptsState,
                                        dailyLogs = dailyLogsList,
                                        dailyGoalCards = preferences.dailyGoalCards,
                                        onOpenImport = { navController.navigate(ROUTE_IMPORT) },
                                        onOpenImportChannel = { channel ->
                                            viewModel.selectImportChannel(channel)
                                            navController.navigate(ROUTE_IMPORT)
                                        },
                                        onStartFlashcardReview = {
                                            practiceSessionFilter = null
                                            practiceTopicFilter = null
                                            activePracticeMode = PracticeMode.FLASHCARDS
                                            navigateTopLevel(ROUTE_PRACTICE)
                                        },
                                        onStartQuizPractice = {
                                            practiceSessionFilter = null
                                            practiceTopicFilter = null
                                            activePracticeMode = PracticeMode.QUIZ
                                            navigateTopLevel(ROUTE_PRACTICE)
                                        },
                                        onOpenFeynmanLab = {
                                            activePracticeMode = PracticeMode.FEYNMAN
                                            navigateTopLevel(ROUTE_PRACTICE)
                                        },
                                        onOpenSession = { id ->
                                            navController.navigate("$ROUTE_SESSION_DETAIL/$id")
                                        },
                                        onToggleMisconception = viewModel::toggleMisconceptionResolved,
                                        onOpenLibrary = { navigateTopLevel(ROUTE_LIBRARY) }
                                    )
                                }
                            }
                        }

                        composable(ROUTE_LIBRARY) {
                            Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent) { pad ->
                                Box(Modifier.padding(top = pad.calculateTopPadding())) {
                                    LibraryScreen(
                                        sessionsState = sessionsState,
                                        flashcards = flashcardsList,
                                        misconceptions = misconceptionsList,
                                        feynmanAttempts = feynmanList,
                                        onOpenImport = { navController.navigate(ROUTE_IMPORT) },
                                        onOpenSession = { id ->
                                            navController.navigate("$ROUTE_SESSION_DETAIL/$id")
                                        },
                                        onPracticeTopicCards = { topic ->
                                            practiceSessionFilter = null
                                            practiceTopicFilter = topic
                                            activePracticeMode = PracticeMode.FLASHCARDS
                                            navigateTopLevel(ROUTE_PRACTICE)
                                        }
                                    )
                                }
                            }
                        }

                        composable(ROUTE_PRACTICE) {
                            Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent) { pad ->
                                Box(Modifier.padding(top = pad.calculateTopPadding())) {
                                    PracticeHubScreen(
                                        initialMode = activePracticeMode,
                                        filterSessionId = practiceSessionFilter,
                                        filterTopic = practiceTopicFilter,
                                        sessions = sessionsList,
                                        flashcardsState = flashcardsState,
                                        quizzesState = quizzesState,
                                        feynmanAttemptsState = feynmanAttemptsState,
                                        feynmanLabState = feynmanLabState,
                                        isGeneratingBonusQuiz = isGeneratingBonusQuiz,
                                        onModeChanged = { activePracticeMode = it },
                                        onClearFilter = {
                                            practiceSessionFilter = null
                                            practiceTopicFilter = null
                                        },
                                        onReviewCard = viewModel::reviewCard,
                                        onSubmitQuiz = viewModel::submitQuizChoice,
                                        onGenerateMoreQuiz = viewModel::generateMoreQuizForSession,
                                        onSelectFeynmanConcept = { sid, title, ctx ->
                                            viewModel.prepareFeynmanConcept(sid, title, ctx)
                                        },
                                        onSelectFeynmanRubric = viewModel::selectActiveFeynmanRubric,
                                        onFeynmanConceptChanged = viewModel::updateFeynmanConceptTitle,
                                        onFeynmanExplanationChanged = viewModel::updateFeynmanExplanation,
                                        onAppendVoiceFeynman = viewModel::appendVoiceToFeynman,
                                        onEvaluateFeynman = viewModel::evaluateFeynmanExplanation,
                                        onShowMessage = viewModel::showMessage,
                                        onOpenImport = { navController.navigate(ROUTE_IMPORT) }
                                    )
                                }
                            }
                        }

                        composable(ROUTE_PROFILE) {
                            Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent) { pad ->
                                Box(Modifier.padding(top = pad.calculateTopPadding())) {
                                    ProfileScreen(
                                        currentUserId = currentUserId,
                                        displayName = displayName,
                                        email = email,
                                        isLocalMode = isLocalMode,
                                        isSignedInToGoogle = isSignedInToGoogle,
                                        aiConfig = aiConfig,
                                        sessions = sessionsList,
                                        flashcards = flashcardsList,
                                        quizzes = quizzesList,
                                        misconceptions = misconceptionsList,
                                        feynmanAttempts = feynmanList,
                                        dailyLogs = dailyLogsList,
                                        preferences = preferences,
                                        onToggleDarkTheme = onToggleDarkTheme,
                                        onSwitchToLocalMode = { onSetLocalMode(true) },
                                        onSwitchToCloudMode = { onSetLocalMode(false) },
                                        onSelectAiProfileId = { id ->
                                            scope.launch { aiConfigStore.setActiveProfile(id) }
                                        },
                                        onUpsertAiProfile = { profile: AiProviderProfile ->
                                            scope.launch { aiConfigStore.upsertProfile(profile, activateImmediately = true) }
                                        },
                                        onImportAiProfiles = { list: List<AiProviderProfile> ->
                                            scope.launch { aiConfigStore.importProfiles(list, activateFirst = true) }
                                        },
                                        onSelectAiModel = { pid, model, fetched ->
                                            scope.launch { aiConfigStore.selectModelForProfile(pid, model, fetched) }
                                        },
                                        onUpdateAiFastRouting = { fastPid, fastModel ->
                                            scope.launch { aiConfigStore.setFastRouting(fastPid, fastModel) }
                                        },
                                        onDeleteAiProfile = { pid ->
                                            scope.launch { aiConfigStore.deleteProfile(pid) }
                                        },
                                        onSelectDefaultSource = onSelectDefaultSource,
                                        onSelectDefaultTemplate = onSelectDefaultTemplate,
                                        onSelectDailyGoal = onSelectDailyGoal,
                                        onToggleReminder = onToggleReminder,
                                        onSendTestReminder = {
                                            val sent = ReviewReminderManager.showReviewNotification(
                                                context = context,
                                                title = "墨悟 · 复习提醒测试",
                                                body = "你的每日间隔复习提醒已就绪，点击即可回到研习台复习知识卡。"
                                            )
                                            viewModel.showMessage(
                                                if (sent) "已发送测试通知，请下拉状态栏查看"
                                                else "未授予通知权限，请在系统设置中允许通知"
                                            )
                                        },
                                        onShowMessage = viewModel::showMessage,
                                        onSignOut = {
                                            signOutUser(
                                                credentialManager = credentialManager,
                                                scope = scope
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        composable(ROUTE_IMPORT) {
                            ImportScreen(
                                state = importState,
                                existingSessionTitles = sessionsList.map { it.title },
                                isLocalMode = isLocalMode,
                                aiConfig = aiConfig,
                                onSelectAiProfileId = { id ->
                                    scope.launch { aiConfigStore.setActiveProfile(id) }
                                },
                                onSelectAiModel = { pid, model ->
                                    scope.launch { aiConfigStore.selectModelForProfile(pid, model, null) }
                                },
                                onOpenEngineSettings = {
                                    navigateTopLevel(ROUTE_PROFILE)
                                },
                                onBack = { navController.popBackStack() },
                                onSelectChannel = viewModel::selectImportChannel,
                                onTextChanged = viewModel::updateImportText,
                                onCleanNoise = viewModel::cleanImportDraftNoise,
                                onParsePastedJson = viewModel::parsePastedJsonDraft,
                                onClearDraft = viewModel::clearImportDraft,
                                onUrlChanged = viewModel::updateImportUrl,
                                onImportUrl = {
                                    viewModel.importFromUrl(context.contentResolver)
                                },
                                onSourceSelected = viewModel::selectImportSource,
                                onTemplateSelected = viewModel::selectDistillationTemplate,
                                onCustomPromptChanged = { note ->
                                    viewModel.updateCustomPromptNote(note)
                                    onUpdateCustomPromptNote(note)
                                },
                                onImportFileUri = { uri ->
                                    viewModel.importFileFromUri(context.contentResolver, uri)
                                },
                                onAddScreenshots = viewModel::addScreenshotUris,
                                onRemoveScreenshot = viewModel::removeScreenshotUri,
                                onMoveScreenshot = viewModel::moveScreenshotUri,
                                onSelectCandidate = viewModel::pickCandidateConversation,
                                onBatchImportCandidates = viewModel::batchImportCandidates,
                                onDismissCandidates = viewModel::dismissCandidatePicker,
                                onAnalyzeForPreview = {
                                    viewModel.analyzeForPreview(context.contentResolver)
                                },
                                onCancelAnalysis = viewModel::cancelImportAnalysis,
                                onUpdatePreviewMetadata = viewModel::updatePreviewMetadata,
                                onTogglePreviewCard = viewModel::togglePreviewFlashcard,
                                onSelectAllPreviewCards = viewModel::setAllPreviewCardsSelected,
                                onCommitPreview = viewModel::commitPreviewToCloud,
                                onDiscardPreview = viewModel::discardAnalysisPreview,
                                onStartDistillation = {
                                    viewModel.startDistillation(context.contentResolver)
                                },
                                onSessionCreated = { newSessionId ->
                                    viewModel.clearImportCompleted()
                                    navController.navigate("$ROUTE_SESSION_DETAIL/$newSessionId") {
                                        popUpTo(ROUTE_IMPORT) { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable(
                            route = "$ROUTE_SESSION_DETAIL/{sessionId}",
                            arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val sessionId = backStackEntry.arguments?.getString("sessionId").orEmpty()
                            val session = sessionsList.firstOrNull { it.id == sessionId }
                            val sessionCards = flashcardsList.filter { it.sessionId == sessionId }
                            val sessionMisconceptions = misconceptionsList.filter { it.sessionId == sessionId }

                            SessionDetailScreen(
                                session = session,
                                flashcards = sessionCards,
                                misconceptions = sessionMisconceptions,
                                onBack = { navController.popBackStack() },
                                onDeleteSession = viewModel::deleteSession,
                                onUpdateNoteSection = viewModel::updateNoteSection,
                                onAddFlashcard = viewModel::addManualFlashcard,
                                onEditFlashcard = viewModel::editFlashcard,
                                onDeleteFlashcard = viewModel::deleteFlashcard,
                                onToggleMisconception = viewModel::toggleMisconceptionResolved,
                                onEditMisconception = viewModel::editMisconception,
                                onPracticeSessionCards = { sid ->
                                    practiceTopicFilter = null
                                    practiceSessionFilter = sid
                                    activePracticeMode = PracticeMode.FLASHCARDS
                                    navigateTopLevel(ROUTE_PRACTICE)
                                },
                                onLaunchFeynman = { sid, concept, ctx ->
                                    viewModel.prepareFeynmanConcept(sid, concept, ctx)
                                    activePracticeMode = PracticeMode.FEYNMAN
                                    navigateTopLevel(ROUTE_PRACTICE)
                                },
                                onLaunchFeynmanWithRubric = { targetSession, rubric ->
                                    viewModel.prepareFeynmanConcept(
                                        sessionId = targetSession.id,
                                        conceptTitle = rubric.conceptName,
                                        referenceContext = targetSession.summary,
                                        rubrics = targetSession.feynmanRubrics,
                                        selectedRubric = rubric
                                    )
                                    activePracticeMode = PracticeMode.FEYNMAN
                                    navigateTopLevel(ROUTE_PRACTICE)
                                },
                                onOpenSocraticCoach = { targetSession, starterPrompt ->
                                    viewModel.startSocraticCoach(targetSession, starterPrompt)
                                    navController.navigate("$ROUTE_SOCRATIC/${targetSession.id}")
                                },
                                onShowMessage = viewModel::showMessage
                            )
                        }

                        composable(
                            route = "$ROUTE_SOCRATIC/{sessionId}",
                            arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val sessionId = backStackEntry.arguments?.getString("sessionId").orEmpty()
                            val session = sessionsList.firstOrNull { it.id == sessionId }

                            SocraticCoachScreen(
                                session = session,
                                state = socraticState,
                                onBack = { navController.popBackStack() },
                                onDraftChanged = viewModel::updateSocraticDraft,
                                onSendMessage = viewModel::sendSocraticMessage,
                                onAppendInsightToNotes = viewModel::appendSocraticInsightToSession
                            )
                        }
                    }
                }
            }
        }
    }
}
