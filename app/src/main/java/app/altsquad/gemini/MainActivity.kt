package app.altsquad.gemini

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import app.altsquad.gemini.assistant.AssistantConstants
import app.altsquad.gemini.data.NetworkDebugLog
import app.altsquad.gemini.notifications.NimbusMessageNotifier
import app.altsquad.gemini.ui.components.NimbusHaptics
import app.altsquad.gemini.ui.screens.AuthWebViewScreen
import app.altsquad.gemini.ui.screens.ChatScreen
import app.altsquad.gemini.ui.screens.DebugLogScreen
import app.altsquad.gemini.ui.screens.GeminiLiveScreen
import app.altsquad.gemini.ui.screens.NotebooksScreen
import app.altsquad.gemini.ui.screens.ScheduledActionsScreen
import app.altsquad.gemini.ui.screens.SettingsScreen
import app.altsquad.gemini.ui.screens.AgentScreen
import app.altsquad.gemini.ui.screens.CustomizeChatsScreen
import app.altsquad.gemini.ui.theme.GeminiTheme
import app.altsquad.gemini.ui.theme.ThemeMode
import app.altsquad.gemini.ui.theme.expressiveEffectsSpring
import app.altsquad.gemini.ui.theme.expressiveSpatialSpring
import app.altsquad.gemini.viewmodel.AppScreen
import app.altsquad.gemini.viewmodel.GeminiViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: GeminiViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleAssistantIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            val debugEntries by NetworkDebugLog.entries.collectAsState()
            val authenticatedImageClient = remember { viewModel.getAuthenticatedImageClient() }

            val canHandleBack = when (uiState.screen) {
                AppScreen.LIVE, AppScreen.AGENT, AppScreen.SETTINGS, AppScreen.DEBUG, AppScreen.SCHEDULED, AppScreen.NOTEBOOKS, AppScreen.SKILLS -> true
                AppScreen.AUTH -> uiState.canNavigateBackFromAuth
                AppScreen.CHAT -> false
            }

            BackHandler(enabled = canHandleBack) {
                viewModel.navigateBack()
            }

            LaunchedEffect(uiState.settings.hapticsEnabled) {
                NimbusHaptics.enabled = uiState.settings.hapticsEnabled
            }

            GeminiTheme(
                themeMode = ThemeMode.fromString(uiState.settings.themeMode),
                useDynamicColor = uiState.settings.useDynamicColor,
                amoledBlack = uiState.settings.amoledBlack,
                useNdotHeadings = uiState.settings.useNdotHeadings
            ) {
                var crashLog by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) {
                    crashLog = NimbusApp.consumeCrashReport(applicationContext)
                }
                crashLog?.let { report ->
                    AlertDialog(
                        onDismissRequest = {
                            NimbusApp.clearCrashReport(applicationContext)
                            crashLog = null
                        },
                        title = { Text("Лог последнего вылета") },
                        text = {
                            Text(
                                text = report,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier
                                    .heightIn(max = 320.dp)
                                    .verticalScroll(rememberScrollState())
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Nimbus Crash", report))
                                    Toast.makeText(applicationContext, "Лог скопирован", Toast.LENGTH_SHORT).show()
                                    NimbusApp.clearCrashReport(applicationContext)
                                    crashLog = null
                                }
                            ) {
                                Text("Копировать")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    NimbusApp.clearCrashReport(applicationContext)
                                    crashLog = null
                                }
                            ) {
                                Text("Закрыть")
                            }
                        }
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AnimatedContent(
                        targetState = uiState.screen,
                        transitionSpec = {
                            if (!uiState.settings.enhancedAnimations) {
                                fadeIn(expressiveEffectsSpring())
                                    .togetherWith(fadeOut(expressiveEffectsSpring()))
                            } else {
                                val initialDepth = screenDepth(initialState)
                                val targetDepth = screenDepth(targetState)
                                val spatialOffsetSpec = expressiveSpatialSpring<IntOffset>()
                                val spatialScaleSpec = expressiveSpatialSpring<Float>()
                                val effectsSpec = expressiveEffectsSpring<Float>()

                                when {
                                    targetDepth > initialDepth && initialState != AppScreen.AUTH -> {
                                        (slideInHorizontally(animationSpec = spatialOffsetSpec) { width ->
                                            (width * 0.18f).toInt()
                                        } + fadeIn(animationSpec = effectsSpec) + scaleIn(
                                            initialScale = 0.96f,
                                            animationSpec = spatialScaleSpec
                                        )).togetherWith(
                                            slideOutHorizontally(animationSpec = spatialOffsetSpec) { width ->
                                                -(width * 0.12f).toInt()
                                            } + fadeOut(animationSpec = effectsSpec) + scaleOut(
                                                targetScale = 0.96f,
                                                animationSpec = spatialScaleSpec
                                            )
                                        )
                                    }

                                    targetDepth < initialDepth && targetState != AppScreen.AUTH -> {
                                        (slideInHorizontally(animationSpec = spatialOffsetSpec) { width ->
                                            -(width * 0.18f).toInt()
                                        } + fadeIn(animationSpec = effectsSpec) + scaleIn(
                                            initialScale = 0.96f,
                                            animationSpec = spatialScaleSpec
                                        )).togetherWith(
                                            slideOutHorizontally(animationSpec = spatialOffsetSpec) { width ->
                                                (width * 0.18f).toInt()
                                            } + fadeOut(animationSpec = effectsSpec) + scaleOut(
                                                targetScale = 0.96f,
                                                animationSpec = spatialScaleSpec
                                            )
                                        )
                                    }

                                    else -> {
                                        (fadeIn(animationSpec = effectsSpec) + scaleIn(
                                            initialScale = 0.96f,
                                            animationSpec = spatialScaleSpec
                                        )).togetherWith(
                                            fadeOut(animationSpec = effectsSpec)
                                        )
                                    }
                                }
                            }
                        },
                        label = "main_screen_transition"
                    ) { screen ->
                        when (screen) {
                            AppScreen.AUTH -> {
                                AuthWebViewScreen(
                                    canNavigateBack = uiState.canNavigateBackFromAuth,
                                    onNavigateBack = viewModel::navigateBack,
                                    onCookiesCaptured = viewModel::onCookiesCaptured,
                                    onImportRawCookies = viewModel::importRawCookies,
                                    onContinueAsGuest = viewModel::enterGuestMode
                                )
                            }

                            AppScreen.CHAT -> {
                                ChatScreen(
                                    uiState = uiState,
                                    authenticatedImageClient = authenticatedImageClient,
                                    onCreateNewChat = viewModel::createNewChat,
                                    onSelectChat = viewModel::selectChat,
                                    onDeleteChat = viewModel::deleteChat,
                                    onSyncChats = viewModel::syncChats,
                                    onSelectModel = viewModel::selectModel,
                                    onSetTaskMode = viewModel::setTaskMode,
                                    onToggleTemporaryChat = viewModel::toggleTemporaryChat,
                                    onSetToolMode = viewModel::setToolMode,
                                    onSelectToolSubOption = viewModel::setToolSubOption,
                                    onSetThinkingLevel = viewModel::setThinkingLevel,
                                    onAddAttachments = viewModel::addAttachments,
                                    onRemoveAttachment = viewModel::removeAttachment,
                                    onSendMessage = viewModel::sendMessage,
                                    onUpdateDraftText = viewModel::updateDraftText,
                                    onEnsureMentionsLoaded = viewModel::ensureMentionsLoaded,
                                    onStopGeneration = viewModel::stopGeneration,
                                    onRegenerateLast = viewModel::regenerateLast,
                                    onOpenSettings = { viewModel.navigateTo(AppScreen.SETTINGS) },
                                    onOpenDebugLog = { viewModel.navigateTo(AppScreen.DEBUG) },
                                    onOpenScheduled = { viewModel.navigateTo(AppScreen.SCHEDULED) },
                                    onOpenNotebooks = { viewModel.navigateTo(AppScreen.NOTEBOOKS) },
                                    onOpenSkills = { viewModel.navigateTo(AppScreen.SKILLS) },
                                    onOpenAgent = viewModel::openAgentChat,
                                    onOpenLive = viewModel::openLiveScreen,
                                    onToggleSpeakMessage = viewModel::toggleSpeakMessage,
                                    onExecuteShizukuCommand = viewModel::executeShizukuCommandForAi,
                                    onSnackbarShown = viewModel::clearSnackbar,
                                    onTogglePinChat = viewModel::togglePinChat,
                                    onRenameChat = viewModel::renameChat,
                                    onReplyToMessage = viewModel::startReplyTo,
                                    onCancelReply = viewModel::cancelReply,
                                    onEditUserMessage = viewModel::startEditUserMessage,
                                    onCancelEditUserMessage = viewModel::cancelEditUserMessage,
                                    onQuoteText = viewModel::startReplyWithQuote,
                                    onSwitchAccount = viewModel::switchToAccount,
                                    onAddAccount = viewModel::openAuthForAccountSwitch,
                                    onRemoveAccount = viewModel::removeAccount,
                                    onEnterGuestMode = viewModel::enterGuestMode,
                                    onTakePhotoBitmap = viewModel::addCameraBitmapAttachment,
                                    onAttachCodeSnippet = viewModel::addCodeSnippetAttachment,
                                    onRefreshNotebooks = viewModel::refreshNotebooks,
                                    onCreateNotebook = viewModel::createNotebook,
                                    onRefreshLibrary = { viewModel.refreshLibrary(silent = false) },
                                    onAttachDriveFile = viewModel::attachGoogleDriveFile,
                                    onWebViewLibraryCaptured = viewModel::onWebViewLibraryCaptured,
                                    onTogglePersonalIntelligence = viewModel::setPersonalIntelligenceEnabled,
                                    onToggleShizukuAi = viewModel::setShizukuAiEnabled
                                )
                            }

                            AppScreen.LIVE -> {
                                GeminiLiveScreen(
                                    apiKey = uiState.liveApiKey,
                                    accountEmail = uiState.accountEmail,
                                    isGuestMode = uiState.isGuestMode,
                                    initialVoiceName = uiState.settings.liveVoiceName,
                                    onVoiceNameChange = { voice ->
                                        viewModel.updateSettings { it.copy(liveVoiceName = voice) }
                                    },
                                    onSaveApiKey = viewModel::saveLiveApiKey,
                                    onClearApiKey = viewModel::clearLiveApiKey,
                                    onPoolChanged = viewModel::syncLiveKeyFromPool,
                                    onNavigateBack = viewModel::navigateBack
                                )
                            }

                            AppScreen.SCHEDULED -> {
                                ScheduledActionsScreen(
                                    actions = uiState.scheduledActions,
                                    recommended = uiState.recommendedSchedules,
                                    isLoading = uiState.isLoadingSchedules,
                                    isGuestMode = uiState.isGuestMode,
                                    onNavigateBack = viewModel::navigateBack,
                                    onRefresh = viewModel::refreshSchedules,
                                    onCreate = viewModel::createScheduledAction,
                                    onToggle = viewModel::toggleScheduledAction,
                                    onDelete = viewModel::deleteScheduledAction,
                                    onOpenConversation = viewModel::openRemoteConversationByCid,
                                    onSignIn = viewModel::openAuthForAccountSwitch
                                )
                            }

                            AppScreen.NOTEBOOKS -> {
                                NotebooksScreen(
                                    notebooks = uiState.notebooks,
                                    selectedNotebook = uiState.selectedNotebook,
                                    isLoading = uiState.isLoadingNotebooks,
                                    isLoadingDetail = uiState.isLoadingNotebookDetail,
                                    isGuestMode = uiState.isGuestMode,
                                    onNavigateBack = viewModel::navigateBack,
                                    onRefresh = viewModel::refreshNotebooks,
                                    onCreateNotebook = viewModel::createNotebook,
                                    onOpenNotebook = viewModel::openNotebook,
                                    onCloseNotebookDetail = viewModel::closeNotebookDetail,
                                    onDeleteNotebook = viewModel::deleteNotebook,
                                    onDeleteSource = viewModel::deleteNotebookSource,
                                    onSignIn = viewModel::openAuthForAccountSwitch
                                )
                            }

                            AppScreen.AGENT -> {
                                AgentScreen(
                                chatHeaderStyle = uiState.settings.chatHeaderStyle,
                                    turns = uiState.agentTurns,
                                    recommendedTasks = uiState.recommendedSchedules,
                                    isLoading = uiState.isLoadingAgent,
                                    isStreaming = uiState.isAgentStreaming,
                                    streamingStatus = uiState.agentStreamingStatus,
                                    replyQuote = uiState.agentReplyQuote,
                                    onBack = viewModel::navigateBack,
                                    onRefresh = viewModel::refreshAgentHistory,
                                    onOpenScheduled = { viewModel.navigateTo(AppScreen.SCHEDULED) },
                                    onSetReplyQuote = viewModel::setAgentReplyQuote,
                                    onSendMessage = viewModel::sendAgentMessage
                                )
                            }

                            AppScreen.SKILLS -> {
                                CustomizeChatsScreen(
                                    skills = uiState.managedSkills,
                                    recommendedSkills = uiState.recommendedSkills,
                                    connectors = uiState.connectors,
                                    isLoadingSkills = uiState.isLoadingSkills,
                                    isLoadingConnectors = uiState.isLoadingConnectors,
                                    isGuestMode = uiState.isGuestMode,
                                    onBack = viewModel::navigateBack,
                                    onRefresh = viewModel::refreshSkills,
                                    onToggleSkill = viewModel::toggleManagedSkill,
                                    onAddRecommendedSkill = viewModel::addRecommendedSkill,
                                    onDeleteSkill = viewModel::deleteManagedSkill,
                                    onToggleConnector = viewModel::toggleConnector,
                                    onUseConnector = viewModel::useConnectorInChat,
                                    onSignIn = viewModel::openAuthForAccountSwitch
                                )
                            }

                            AppScreen.SETTINGS -> {
                                SettingsScreen(
                                    accountEmail = uiState.accountEmail,
                                    isSessionReady = uiState.isSessionReady,
                                    settings = uiState.settings,
                                    debugEntryCount = debugEntries.size,
                                    onNavigateBack = viewModel::navigateBack,
                                    onRotateCookies = viewModel::rotateCookiesNow,
                                    onSwitchAccount = viewModel::openAuthForAccountSwitch,
                                    onSignOut = viewModel::signOut,
                                    onThemeModeChange = viewModel::updateThemeMode,
                                    onDynamicColorChange = viewModel::updateDynamicColor,
                                    onAmoledBlackChange = viewModel::updateAmoledBlack,
                                    onShowThoughtsChange = viewModel::updateShowThoughtsByDefault,
                                    onAutoRotateChange = viewModel::updateAutoRotateCookies,
                                    onOpenDebugLog = { viewModel.navigateTo(AppScreen.DEBUG) }
                                )
                            }

                            AppScreen.DEBUG -> {
                                DebugLogScreen(
                                    onNavigateBack = viewModel::navigateBack
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAssistantIntent(intent)
    }

    private fun handleAssistantIntent(intent: Intent?) {
        if (intent == null) return
        val openSessionId = intent.getStringExtra(NimbusMessageNotifier.EXTRA_OPEN_SESSION_ID)?.trim().orEmpty()
        if (openSessionId.isNotEmpty()) {
            intent.removeExtra(NimbusMessageNotifier.EXTRA_OPEN_SESSION_ID)
            viewModel.openSessionByIdOrCid(openSessionId)
            return
        }
        if (intent.action == Intent.ACTION_PROCESS_TEXT) {
            val selected = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim().orEmpty()
            if (selected.isNotEmpty()) {
                viewModel.startReplyWithQuote(selected)
                return
            }
        }
        val isAssist = intent.action == Intent.ACTION_ASSIST ||
            intent.action == "android.intent.action.VOICE_ASSIST" ||
            intent.getBooleanExtra(AssistantConstants.EXTRA_START_ASSISTANT, false)
        if (isAssist) {
            viewModel.handleAssistantLaunch()
        }
    }

    private fun screenDepth(screen: AppScreen): Int = when (screen) {
        AppScreen.AUTH -> 0
        AppScreen.CHAT -> 1
        AppScreen.LIVE, AppScreen.AGENT, AppScreen.SCHEDULED, AppScreen.NOTEBOOKS, AppScreen.SKILLS, AppScreen.SETTINGS -> 2
        AppScreen.DEBUG -> 3
    }
}
