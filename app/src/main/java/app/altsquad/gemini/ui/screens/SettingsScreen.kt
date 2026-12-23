package app.altsquad.gemini.ui.screens

import android.content.Intent
import app.altsquad.gemini.voice.LocalTtsController
import android.net.Uri
import android.os.Build
import android.annotation.SuppressLint
import android.provider.Settings
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.view.ViewGroup
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.toArgb
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Assistant
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import kotlin.math.roundToInt
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import app.altsquad.gemini.ui.components.ChatHeaderStyle
import app.altsquad.gemini.ui.components.NimbusHaptics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import app.altsquad.gemini.BuildConfig
import app.altsquad.gemini.data.ApiKeyPoolStore
import app.altsquad.gemini.data.ApiProvider
import app.altsquad.gemini.notifications.NimbusMessageNotifier
import app.altsquad.gemini.data.AppSettings
import app.altsquad.gemini.data.AvatarLimitRingMode
import app.altsquad.gemini.data.NetworkDebugLog
import app.altsquad.gemini.data.LimitsAnalyticsStore
import app.altsquad.gemini.data.RealUsageLimits
import app.altsquad.gemini.data.UsageWindow
import app.altsquad.gemini.ui.theme.ThemeMode
import app.altsquad.gemini.ui.theme.expressiveEffectsSpring
import app.altsquad.gemini.ui.theme.expressiveFastSpatialSpring
import app.altsquad.gemini.ui.theme.expressiveSpatialSpring
import app.altsquad.gemini.viewmodel.AppScreen
import app.altsquad.gemini.viewmodel.GeminiUiState
import app.altsquad.gemini.viewmodel.GeminiViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.rounded.Terminal
import app.altsquad.gemini.shizuku.ShizukuBridge
import app.altsquad.gemini.shizuku.ShizukuStatus
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

private enum class SettingsPage(val title: String) {
    MAIN("Настройки"),
    ACCOUNT("Аккаунт Google"),
    USAGE_LIMITS("Лимиты на использование"),
    APPEARANCE("Внешний вид"),
    MODELS_REASONING("Модели и рассуждения"),
    PERSONALIZATION("Персонализация и инструкции"),
    SAVED_INFO("Информация о вас"),
    GEMINI_ACTIVITY("История действий Gemini"),
    VOICE_ASSISTANT("Голосовой ввод и ассистент"),
    HISTORY_BACKUP("История и резервные копии"),
    SHIZUKU("Shizuku (ADB)"),
    NETWORK_DIAGNOSTICS("Сеть и диагностика")
}

internal enum class SegmentedPosition {
    SINGLE,
    FIRST,
    MIDDLE,
    LAST
}

internal fun segmentedCardShape(position: SegmentedPosition): RoundedCornerShape = when (position) {
    SegmentedPosition.SINGLE -> RoundedCornerShape(24.dp)
    SegmentedPosition.FIRST -> RoundedCornerShape(
        topStart = 24.dp,
        topEnd = 24.dp,
        bottomStart = 6.dp,
        bottomEnd = 6.dp
    )
    SegmentedPosition.MIDDLE -> RoundedCornerShape(6.dp)
    SegmentedPosition.LAST -> RoundedCornerShape(
        topStart = 6.dp,
        topEnd = 6.dp,
        bottomStart = 24.dp,
        bottomEnd = 24.dp
    )
}

private object PastelBadges {
    val AccountBg = Color(0xFFB3D9FF)
    val AccountFg = Color(0xFF003355)

    val UsageBg = Color(0xFFF7DDA4)
    val UsageFg = Color(0xFF4A3500)

    val AppearanceBg = Color(0xFFC6C4F7)
    val AppearanceFg = Color(0xFF1F1B5A)

    val ModelsBg = Color(0xFFF6C8A0)
    val ModelsFg = Color(0xFF4D2700)

    val InstructionsGemsBg = Color(0xFFE2BDF2)
    val InstructionsGemsFg = Color(0xFF411557)

    val VoiceBg = Color(0xFFB6EAB8)
    val VoiceFg = Color(0xFF0B3D14)

    val HistoryBackupBg = Color(0xFFA8E4E0)
    val HistoryBackupFg = Color(0xFF003835)

    val NetworkBg = Color(0xFFEDD6A8)
    val NetworkFg = Color(0xFF4A3408)
}

@Composable
fun SettingsScreen(
    accountEmail: String?,
    isSessionReady: Boolean,
    settings: AppSettings,
    debugEntryCount: Int,
    onNavigateBack: () -> Unit,
    onRotateCookies: () -> Unit,
    onSwitchAccount: () -> Unit,
    onSignOut: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAmoledBlackChange: (Boolean) -> Unit,
    onShowThoughtsChange: (Boolean) -> Unit,
    onAutoRotateChange: (Boolean) -> Unit,
    onOpenDebugLog: () -> Unit
) {
    val sharedViewModel: GeminiViewModel = viewModel()
    SettingsScreen(
        viewModel = sharedViewModel,
        onBack = onNavigateBack
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: GeminiViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val debugEntries by NetworkDebugLog.entries.collectAsState()
    var currentPage by rememberSaveable { mutableStateOf(SettingsPage.MAIN) }

    BackHandler(enabled = currentPage != SettingsPage.MAIN) {
        currentPage = when (currentPage) {
            SettingsPage.SAVED_INFO, SettingsPage.GEMINI_ACTIVITY -> SettingsPage.PERSONALIZATION
            else -> SettingsPage.MAIN
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    AnimatedContent(
                        targetState = currentPage.title,
                        transitionSpec = {
                            fadeIn(expressiveEffectsSpring())
                                .togetherWith(fadeOut(expressiveEffectsSpring()))
                        },
                        label = "settings_title_transition"
                    ) { titleText ->
                        Text(
                            text = titleText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            currentPage = when (currentPage) {
                                SettingsPage.MAIN -> {
                                    onBack()
                                    SettingsPage.MAIN
                                }
                                SettingsPage.SAVED_INFO, SettingsPage.GEMINI_ACTIVITY -> SettingsPage.PERSONALIZATION
                                else -> SettingsPage.MAIN
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад"
                        )
                    }
                },
                actions = {
                    val webPageUrl = when (currentPage) {
                        SettingsPage.SAVED_INFO -> "https://gemini.google.com/saved-info"
                        SettingsPage.GEMINI_ACTIVITY -> "https://myactivity.google.com/product/gemini"
                        else -> null
                    }
                    if (webPageUrl != null) {
                        val ctx = LocalContext.current
                        IconButton(
                            onClick = {
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webPageUrl)))
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = "Открыть в браузере"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = currentPage,
            transitionSpec = {
                val enteringSubPage = targetState != SettingsPage.MAIN && initialState == SettingsPage.MAIN
                if (enteringSubPage) {
                    (slideInHorizontally(expressiveSpatialSpring()) { it / 5 } +
                        fadeIn(expressiveEffectsSpring()) +
                        scaleIn(expressiveFastSpatialSpring(), initialScale = 0.96f))
                        .togetherWith(
                            slideOutHorizontally(expressiveSpatialSpring()) { -it / 8 } +
                                fadeOut(expressiveEffectsSpring()) +
                                scaleOut(expressiveFastSpatialSpring(), targetScale = 0.98f)
                        )
                } else {
                    (slideInHorizontally(expressiveSpatialSpring()) { -it / 8 } +
                        fadeIn(expressiveEffectsSpring()) +
                        scaleIn(expressiveFastSpatialSpring(), initialScale = 0.98f))
                        .togetherWith(
                            slideOutHorizontally(expressiveSpatialSpring()) { it / 5 } +
                                fadeOut(expressiveEffectsSpring()) +
                                scaleOut(expressiveFastSpatialSpring(), targetScale = 0.96f)
                        )
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            label = "settings_page_transition"
        ) { page ->
            when (page) {
                SettingsPage.MAIN -> MainSettingsList(
                    uiState = uiState,
                    onNavigate = { currentPage = it },
                    onOpenScheduled = { viewModel.navigateTo(AppScreen.SCHEDULED) },
                    onOpenSkills = { viewModel.navigateTo(AppScreen.SKILLS) }
                )

                SettingsPage.ACCOUNT -> {
                    val settingsContext = LocalContext.current
                    val accountImageLoader = remember(settingsContext) {
                        ImageLoader.Builder(settingsContext)
                            .okHttpClient(viewModel.getAuthenticatedImageClient())
                            .crossfade(true)
                            .build()
                    }
                    AccountSubPage(
                        uiState = uiState,
                        imageLoader = accountImageLoader,
                        onRotateCookies = { viewModel.rotateCookiesNow() },
                        onAddAccount = { viewModel.openAuthForAccountSwitch() },
                        onSwitchToAccount = { accountId -> viewModel.switchToAccount(accountId) },
                        onRemoveAccount = { accountId -> viewModel.removeAccount(accountId) },
                        onEnterGuestMode = { viewModel.enterGuestMode() },
                        onSignOut = { viewModel.signOut() }
                    )
                }

                SettingsPage.USAGE_LIMITS -> UsageLimitsSubPage(
                    activeAccountId = uiState.activeAccountId,
                    accountEmail = uiState.accountEmail,
                    hasProSubscription = uiState.hasProSubscription,
                    realUsageLimits = uiState.realUsageLimits,
                    liveApiKey = uiState.liveApiKey,
                    isLoading = uiState.isLoadingUsageLimits,
                    avatarLimitRingMode = uiState.settings.avatarLimitRingMode,
                    onAvatarLimitRingModeChange = { mode ->
                        viewModel.setAvatarLimitRingMode(mode)
                    },
                    onRefresh = { viewModel.refreshUsageLimits() },
                    onOpenAiStudioKeySetup = { viewModel.openLiveScreen() },
                    onOpenNetworkLog = { viewModel.navigateTo(AppScreen.DEBUG) }
                )

                SettingsPage.APPEARANCE -> AppearanceSubPage(
                    settings = uiState.settings,
                    onThemeModeChange = { mode ->
                        viewModel.updateSettings { it.copy(themeMode = mode.name) }
                    },
                    onDynamicColorChange = { enabled ->
                        viewModel.updateSettings { it.copy(useDynamicColor = enabled) }
                    },
                    onAmoledBlackChange = { enabled ->
                        viewModel.updateSettings { it.copy(amoledBlack = enabled) }
                    },
                    onEnhancedAnimationsChange = { enabled ->
                        viewModel.updateSettings { it.copy(enhancedAnimations = enabled) }
                    },
                    onHapticsEnabledChange = { enabled ->
                        NimbusHaptics.enabled = enabled
                        viewModel.updateSettings { it.copy(hapticsEnabled = enabled) }
                    },
                    onUseNdotHeadingsChange = { enabled ->
                        viewModel.updateSettings { it.copy(useNdotHeadings = enabled) }
                    },
                    onChatHeaderStyleChange = { style ->
                        viewModel.updateSettings { it.copy(chatHeaderStyle = style.name) }
                    },
                    onMapsEnabledChange = { enabled ->
                        viewModel.updateSettings { it.copy(mapsEnabled = enabled) }
                    },
                    onAutoScrollOnReplyChange = { enabled ->
                        viewModel.updateSettings { it.copy(autoScrollOnReply = enabled) }
                    }
                )

                SettingsPage.MODELS_REASONING -> ModelsReasoningSubPage(
                    settings = uiState.settings,
                    onShowThoughtsChange = { enabled ->
                        viewModel.updateSettings { it.copy(showThoughtsByDefault = enabled) }
                    },
                    onDefaultThinkingLevelChange = { level ->
                        viewModel.updateSettings { it.copy(defaultThinkingLevel = level) }
                    },
                    onAutoApproveCommandsChange = { enabled ->
                        viewModel.updateSettings { it.copy(autoApproveCommands = enabled) }
                    },
                    onAutoSelectOptimalOptionChange = { enabled ->
                        viewModel.updateSettings { it.copy(autoSelectOptimalOption = enabled) }
                    }
                )

                SettingsPage.PERSONALIZATION -> PersonalizationSubPage(
                    settings = uiState.settings,
                    onTogglePersonalIntelligence = { enabled ->
                        viewModel.setPersonalIntelligenceEnabled(enabled)
                    },
                    onOpenSavedInfo = {
                        currentPage = SettingsPage.SAVED_INFO
                    },
                    onOpenGeminiActivity = {
                        currentPage = SettingsPage.GEMINI_ACTIVITY
                    }
                )

                SettingsPage.SAVED_INFO -> {
                    LaunchedEffect(Unit) {
                        viewModel.loadSavedInfo()
                    }
                    SavedInfoSubPage(
                        items = uiState.savedInfoItems,
                        isEnabled = uiState.savedInfoEnabled,
                        isLoading = uiState.isLoadingSavedInfo,
                        error = uiState.savedInfoError,
                        onRefresh = { viewModel.loadSavedInfo() },
                        onToggleEnabled = { enabled -> viewModel.setSavedInfoEnabled(enabled) },
                        onAdd = { text -> viewModel.addSavedInfo(text) },
                        onEdit = { id, newText -> viewModel.updateSavedInfo(id, newText) },
                        onDelete = { id -> viewModel.deleteSavedInfo(id) },
                        onDeleteAll = { viewModel.deleteAllSavedInfo() }
                    )
                }

                SettingsPage.GEMINI_ACTIVITY -> {
                    LaunchedEffect(Unit) {
                        viewModel.loadGeminiActivity()
                    }
                    GeminiActivitySubPage(
                        summary = uiState.geminiActivitySummary,
                        isLoading = uiState.isLoadingGeminiActivity,
                        isLoadingMore = uiState.isLoadingMoreGeminiActivity,
                        error = uiState.geminiActivityError,
                        onRefresh = { viewModel.loadGeminiActivity() },
                        onLoadMore = { viewModel.loadMoreGeminiActivity() },
                        onToggleTracking = { enabled -> viewModel.setGeminiActivityEnabled(enabled) },
                        onDeleteItem = { id -> viewModel.deleteGeminiActivityItem(id) },
                        onDeleteAll = { viewModel.deleteAllGeminiActivity() },
                        onReauth = { viewModel.openAuthForAccountSwitch() }
                    )
                }

                SettingsPage.VOICE_ASSISTANT -> VoiceAssistantSubPage(
                    settings = uiState.settings,
                    webClient = viewModel.webClientInstance,
                    onVoiceLanguageChange = { lang ->
                        viewModel.updateSettings { it.copy(voiceLanguage = lang) }
                    },
                    onVoiceAutoSendChange = { enabled ->
                        viewModel.updateSettings { it.copy(voiceAutoSend = enabled) }
                    },
                    onTtsVoiceNameChange = { voiceName ->
                        viewModel.updateSettings { it.copy(ttsVoiceName = voiceName) }
                    },
                    onLiveVoiceNameChange = { voiceName ->
                        viewModel.updateSettings { it.copy(liveVoiceName = voiceName) }
                    }
                )

                SettingsPage.HISTORY_BACKUP -> HistoryAndBackupSubPage(
                    settings = uiState.settings,
                    savedChatsCount = uiState.sessions.size,
                    onSaveHistoryChange = { enabled ->
                        viewModel.updateSettings { it.copy(saveHistory = enabled) }
                    },
                    onDefaultTempChatChange = { enabled ->
                        viewModel.updateSettings { it.copy(defaultTemporaryChat = enabled) }
                    },
                    onExportJson = { viewModel.exportMemoryAndChatsJson() },
                    onImportJson = { raw -> viewModel.importMemoryJson(raw) },
                    onClearAllChats = { viewModel.clearAllChats() }
                )

                SettingsPage.SHIZUKU -> ShizukuSubPage(
                    shizukuAiEnabled = uiState.settings.shizukuAiEnabled,
                    autoApproveCommands = uiState.settings.autoApproveCommands,
                    onShizukuAiEnabledChange = { enabled ->
                        viewModel.updateSettings { it.copy(shizukuAiEnabled = enabled) }
                    },
                    onAutoApproveChange = { enabled ->
                        viewModel.updateSettings { it.copy(autoApproveCommands = enabled) }
                    }
                )

                SettingsPage.NETWORK_DIAGNOSTICS -> NetworkDiagnosticsSubPage(
                    settings = uiState.settings,
                    debugEntryCount = debugEntries.size,
                    modelsCount = uiState.availableModels.size,
                    onAutoRotateChange = { enabled ->
                        viewModel.updateSettings { it.copy(autoRotateCookies = enabled) }
                    },
                    onOpenNetworkLog = { viewModel.navigateTo(AppScreen.DEBUG) }
                )
            }
        }
    }
}

@Composable
private fun MainSettingsList(
    uiState: GeminiUiState,
    onNavigate: (SettingsPage) -> Unit,
    onOpenScheduled: () -> Unit,
    onOpenSkills: () -> Unit
) {
    val settings = uiState.settings
    val themeLabel = when (ThemeMode.fromString(settings.themeMode)) {
        ThemeMode.SYSTEM -> "Системная"
        ThemeMode.LIGHT -> "Светлая"
        ThemeMode.DARK -> "Тёмная"
    }
    val themeSubtitle = buildString {
        append(themeLabel)
        if (settings.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            append(" · Monet")
        }
        if (settings.amoledBlack) {
            append(" · AMOLED")
        }
    }
    val usageSubtitle = remember(uiState.realUsageLimits) {
        val limits = uiState.realUsageLimits
        when {
            limits?.currentWindow != null -> "Текущее использование: ${limits.currentWindow.percentUsed} %"
            limits?.weeklyWindow != null -> "Недельный лимит: ${limits.weeklyWindow.percentUsed} %"
            else -> "Проверить квоты Gemini"
        }
    }

    SettingsScrollColumn {
        SettingsGroup(title = null) {
            PastelSettingsRow(
                position = SegmentedPosition.FIRST,
                icon = Icons.Rounded.Person,
                badgeBg = PastelBadges.AccountBg,
                badgeFg = PastelBadges.AccountFg,
                title = "Аккаунт Google",
                subtitle = when {
                    uiState.isGuestMode -> "Гостевой режим (без аккаунта)"
                    uiState.savedAccounts.size > 1 -> "${uiState.accountEmail ?: "Аккаунт"} · ${uiState.savedAccounts.size} акк."
                    else -> uiState.accountEmail ?: "Не выполнен вход"
                },
                onClick = { onNavigate(SettingsPage.ACCOUNT) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.DataUsage,
                badgeBg = PastelBadges.UsageBg,
                badgeFg = PastelBadges.UsageFg,
                title = "Лимиты на использование",
                subtitle = usageSubtitle,
                onClick = { onNavigate(SettingsPage.USAGE_LIMITS) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.Terminal,
                badgeBg = PastelBadges.AppearanceBg,
                badgeFg = PastelBadges.AppearanceFg,
                title = "Shizuku (ADB)",
                subtitle = "Разрешение Shizuku и выполнение ADB-команд",
                onClick = { onNavigate(SettingsPage.SHIZUKU) }
            )
        }

        SettingsGroup(title = "Настройки") {
            PastelSettingsRow(
                position = SegmentedPosition.FIRST,
                icon = Icons.Rounded.Palette,
                badgeBg = PastelBadges.AppearanceBg,
                badgeFg = PastelBadges.AppearanceFg,
                title = "Внешний вид",
                subtitle = themeSubtitle,
                onClick = { onNavigate(SettingsPage.APPEARANCE) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.Psychology,
                badgeBg = PastelBadges.ModelsBg,
                badgeFg = PastelBadges.ModelsFg,
                title = "Модели и рассуждения",
                subtitle = "Блок размышлений и уровень мышления",
                onClick = { onNavigate(SettingsPage.MODELS_REASONING) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.AutoAwesome,
                badgeBg = PastelBadges.InstructionsGemsBg,
                badgeFg = PastelBadges.InstructionsGemsFg,
                title = "Персонализация и инструкции",
                subtitle = if (settings.personalIntelligenceEnabled) {
                    "Персонализированный интеллект включён"
                } else {
                    "Персонализированный интеллект выключен"
                },
                onClick = { onNavigate(SettingsPage.PERSONALIZATION) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.Schedule,
                badgeBg = PastelBadges.UsageBg,
                badgeFg = PastelBadges.UsageFg,
                title = "Запланировано",
                subtitle = "Регулярные задачи и расписание Gemini",
                onClick = onOpenScheduled
            )
            PastelSettingsRow(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.Extension,
                badgeBg = PastelBadges.InstructionsGemsBg,
                badgeFg = PastelBadges.InstructionsGemsFg,
                title = "Настройка чатов",
                subtitle = "Коннекторы, навыки и поиск инструментов",
                onClick = onOpenSkills
            )
            PastelSettingsRow(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.Mic,
                badgeBg = PastelBadges.VoiceBg,
                badgeFg = PastelBadges.VoiceFg,
                title = "Голосовой ввод и ассистент",
                subtitle = "Диктовка и ИИ-помощник системы",
                onClick = { onNavigate(SettingsPage.VOICE_ASSISTANT) }
            )
        }

        SettingsGroup(title = "Уведомления (без Google Services)") {
            val notifCtx = LocalContext.current
            var notifEnabled by remember { mutableStateOf(NimbusMessageNotifier.isEnabled(notifCtx)) }
            val notifPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                NimbusMessageNotifier.setEnabled(notifCtx, granted)
                notifEnabled = granted
            }
            SettingsToggleCard(
                position = SegmentedPosition.SINGLE,
                title = "Уведомления о новых ответах Gemini",
                subtitle = "Локальные уведомления Android и фоновая проверка JobScheduler без GMS и Firebase",
                checked = notifEnabled,
                onCheckedChange = { enabled ->
                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        NimbusMessageNotifier.setEnabled(notifCtx, enabled)
                        notifEnabled = enabled
                    }
                }
            )
        }

        SettingsGroup(title = "Данные и сеть") {
            PastelSettingsRow(
                position = SegmentedPosition.FIRST,
                icon = Icons.Rounded.History,
                badgeBg = PastelBadges.HistoryBackupBg,
                badgeFg = PastelBadges.HistoryBackupFg,
                title = "История и резервные копии",
                subtitle = "Чаты, временный режим и JSON",
                onClick = { onNavigate(SettingsPage.HISTORY_BACKUP) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.Shield,
                badgeBg = PastelBadges.NetworkBg,
                badgeFg = PastelBadges.NetworkFg,
                title = "Сеть и диагностика",
                subtitle = "Куки, сетевой лог · Nimbus ${BuildConfig.VERSION_NAME}",
                onClick = { onNavigate(SettingsPage.NETWORK_DIAGNOSTICS) }
            )
        }
    }
}

@Composable
private fun AccountSubPage(
    uiState: GeminiUiState,
    imageLoader: ImageLoader? = null,
    onRotateCookies: () -> Unit,
    onAddAccount: () -> Unit,
    onSwitchToAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onEnterGuestMode: () -> Unit,
    onSignOut: () -> Unit
) {
    var pendingDeleteAccount by remember { mutableStateOf<app.altsquad.gemini.data.SavedAccount?>(null) }
    pendingDeleteAccount?.let { accToDelete ->
        var secondsLeft by remember(accToDelete.id) { mutableIntStateOf(5) }
        LaunchedEffect(accToDelete.id) {
            while (secondsLeft > 0) {
                kotlinx.coroutines.delay(1000)
                secondsLeft -= 1
            }
        }
        AlertDialog(
            onDismissRequest = { pendingDeleteAccount = null },
            title = { Text("Удалить аккаунт?") },
            text = { Text("Аккаунт ${accToDelete.label} будет удалён из Nimbus.") },
            confirmButton = {
                TextButton(
                    enabled = secondsLeft == 0,
                    onClick = {
                        val targetId = accToDelete.id
                        pendingDeleteAccount = null
                        onRemoveAccount(targetId)
                    }
                ) {
                    Text(
                        text = if (secondsLeft > 0) "Удалить (${secondsLeft}с)" else "Удалить",
                        color = if (secondsLeft == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAccount = null }) { Text("Отмена") }
            }
        )
    }

    var showSignOutDialog by remember { mutableStateOf(false) }
    val planBadgeText = when {
        uiState.isGuestMode -> "Гость"
        !uiState.realUsageLimits?.planLabel.isNullOrBlank() -> uiState.realUsageLimits!!.planLabel
        uiState.hasProSubscription -> "PRO"
        else -> "Free"
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text("Выйти из аккаунта?") },
            text = {
                Text("Сохранённые куки текущего аккаунта будут удалены с устройства. Остальные аккаунты и локальная история останутся.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        onSignOut()
                    }
                ) {
                    Text("Выйти", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    SettingsScrollColumn {
        SettingsGroup(title = "Текущий профиль") {
            SegmentedCard(position = SegmentedPosition.SINGLE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = PastelBadges.AccountBg,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            val initial = if (uiState.isGuestMode) {
                                null
                            } else {
                                uiState.accountEmail?.trim()?.firstOrNull()?.uppercaseChar()
                            }
                            if (initial != null) {
                                Text(
                                    text = initial.toString(),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = PastelBadges.AccountFg
                                )
                            } else {
                                Icon(
                                    imageVector = if (uiState.isGuestMode) Icons.Rounded.PersonOff else Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = PastelBadges.AccountFg,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (uiState.isGuestMode) {
                                "Без аккаунта (Гость)"
                            } else {
                                uiState.accountEmail ?: "Не выполнен вход"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (uiState.hasProSubscription && !uiState.isGuestMode) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                }
                            ) {
                                Text(
                                    text = planBadgeText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (uiState.hasProSubscription && !uiState.isGuestMode) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                            Text(
                                text = if (uiState.isSessionReady) "Сессия активна" else "Ожидание подключения",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.isSessionReady) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }

        if (uiState.savedAccounts.isNotEmpty()) {
            SettingsGroup(title = "Сохранённые аккаунты (${uiState.savedAccounts.size})") {
                uiState.savedAccounts.forEachIndexed { idx, acc ->
                    val pos = when {
                        uiState.savedAccounts.size == 1 -> SegmentedPosition.SINGLE
                        idx == 0 -> SegmentedPosition.FIRST
                        idx == uiState.savedAccounts.lastIndex -> SegmentedPosition.LAST
                        else -> SegmentedPosition.MIDDLE
                    }
                    val isActive = !uiState.isGuestMode && acc.id == uiState.activeAccountId
                    SegmentedCard(
                        position = pos,
                        onClick = {
                            if (!isActive) {
                                onSwitchToAccount(acc.id)
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                modifier = Modifier.size(38.dp)
                            ) {
                                val accCtx = LocalContext.current
                                val resolvedAvatarUrl = acc.avatarUrl.ifBlank {
                                    if (isActive) uiState.accountAvatarUrl.orEmpty() else ""
                                }
                                Box(contentAlignment = Alignment.Center) {
                                    val letter = acc.label.trim().firstOrNull()?.uppercaseChar()
                                    if (letter != null) {
                                        Text(
                                            text = letter.toString(),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (isActive) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    if (resolvedAvatarUrl.isNotBlank() && imageLoader != null) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(accCtx)
                                                .data(resolvedAvatarUrl)
                                                .crossfade(true)
                                                .build(),
                                            imageLoader = imageLoader,
                                            contentDescription = acc.label,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = acc.label,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isActive) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Активный",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                        }
                    }
                }
            }
        }

        SettingsGroup(title = "Управление аккаунтами") {
            SettingsActionCard(
                position = SegmentedPosition.FIRST,
                icon = Icons.Rounded.PersonAdd,
                title = "Добавить аккаунт Google",
                subtitle = "Войти в дополнительный аккаунт для быстрого переключения",
                onClick = onAddAccount
            )
            if (!uiState.isGuestMode) {
                SettingsActionCard(
                    position = SegmentedPosition.MIDDLE,
                    icon = Icons.Rounded.PersonOff,
                    title = "Использовать без аккаунта",
                    subtitle = "Официальный гостевой режим Gemini",
                    onClick = onEnterGuestMode
                )
                SettingsActionCard(
                    position = SegmentedPosition.MIDDLE,
                    icon = Icons.Rounded.Refresh,
                    title = "Обновить сессию",
                    subtitle = "Продлить токен авторизации вручную",
                    onClick = onRotateCookies
                )
                SettingsActionCard(
                    position = SegmentedPosition.LAST,
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    title = "Выйти из аккаунта",
                    subtitle = "Удалить сохранённые куки текущего аккаунта",
                    tint = MaterialTheme.colorScheme.error,
                    onClick = { showSignOutDialog = true }
                )
            } else {
                SettingsActionCard(
                    position = SegmentedPosition.LAST,
                    icon = Icons.Rounded.Refresh,
                    title = "Обновить гостевую сессию",
                    subtitle = "Переподключиться к gemini.google.com",
                    onClick = onRotateCookies
                )
            }
        }
    }
}

@Composable
private fun UsageLimitsSubPage(
    activeAccountId: String?,
    accountEmail: String?,
    hasProSubscription: Boolean,
    realUsageLimits: RealUsageLimits?,
    liveApiKey: String?,
    isLoading: Boolean,
    avatarLimitRingMode: AvatarLimitRingMode,
    onAvatarLimitRingModeChange: (AvatarLimitRingMode) -> Unit,
    onRefresh: () -> Unit,
    onOpenAiStudioKeySetup: () -> Unit,
    onOpenNetworkLog: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(activeAccountId) {
        onRefresh()
    }

    val planLabel = realUsageLimits?.planLabel?.takeIf { it.isNotBlank() }
        ?: if (hasProSubscription) "PRO" else "Free"

    val statusText = when {
        isLoading -> "Загрузка лимитов..."
        realUsageLimits != null && realUsageLimits.fetchedAtMs > 0L -> {
            "Обновлено в ${formatEpochMillisTime(realUsageLimits.fetchedAtMs)}"
        }
        else -> "Данные ещё не загружены"
    }

    SettingsScrollColumn {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = planLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
                if (!accountEmail.isNullOrBlank()) {
                    Text(
                        text = accountEmail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Text(
                text = "От лимитов тарифного плана зависит, как часто вы можете использовать Gemini за определённый период.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    modifier = Modifier.size(36.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Обновить лимиты",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        val currentWindow = realUsageLimits?.currentWindow
        val weeklyWindow = realUsageLimits?.weeklyWindow
        val errorMessage = realUsageLimits?.errorMessage

        when {
            isLoading && realUsageLimits == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            !errorMessage.isNullOrBlank() && currentWindow == null && weeklyWindow == null -> {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Не удалось загрузить лимиты",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall
                        )
                        FilledTonalButton(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Повторить")
                        }
                    }
                }
            }

            currentWindow != null || weeklyWindow != null -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (currentWindow != null) {
                        val pos = if (weeklyWindow != null) SegmentedPosition.FIRST else SegmentedPosition.SINGLE
                        val currentBurn = remember(activeAccountId, realUsageLimits?.fetchedAtMs, currentWindow) {
                            LimitsAnalyticsStore.getBurnForecast(context, activeAccountId, currentWindow, isWeekly = false)
                        }
                        UsageWindowCard(
                            position = pos,
                            title = "Текущее использование",
                            window = currentWindow,
                            resetText = currentWindow.resetEpochSeconds?.let { epoch ->
                                "Сбрасывается в ${formatEpochSecondsTime(epoch)}"
                            } ?: "Сброс после начала использования",
                            burnText = currentBurn?.summaryText
                        )
                    }
                    if (weeklyWindow != null) {
                        val pos = if (currentWindow != null) SegmentedPosition.LAST else SegmentedPosition.SINGLE
                        val weeklyBurn = remember(activeAccountId, realUsageLimits?.fetchedAtMs, weeklyWindow) {
                            LimitsAnalyticsStore.getBurnForecast(context, activeAccountId, weeklyWindow, isWeekly = true)
                        }
                        UsageWindowCard(
                            position = pos,
                            title = "Недельный лимит",
                            window = weeklyWindow,
                            resetText = weeklyWindow.resetEpochSeconds?.let { epoch ->
                                "Сбрасывается ${formatEpochSecondsDateTime(epoch)}"
                            } ?: "Сброс после начала использования",
                            burnText = weeklyBurn?.summaryText
                        )
                    }
                }
            }

            else -> {
                SegmentedCard(position = SegmentedPosition.SINGLE) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Активные окна не найдены",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Сервер Gemini не вернул активных окон лимитов для этого аккаунта.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onRefresh,
                                enabled = !isLoading,
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text("Обновить")
                            }
                            OutlinedButton(
                                onClick = onOpenNetworkLog,
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text("Сетевой лог (jSf9Qc)")
                            }
                        }
                    }
                }
            }
        }

        SettingsGroup(title = "Пул API-ключей (Gemini + OpenRouter)") {
            val poolState by ApiKeyPoolStore.state.collectAsState()
            LaunchedEffect(Unit) { ApiKeyPoolStore.load(context.applicationContext) }
            val geminiPoolCount = poolState.keys.count { it.provider == ApiProvider.GEMINI && it.enabled }
            val openRouterPoolCount = poolState.keys.count { it.provider == ApiProvider.OPENROUTER && it.enabled }
            val aiCounters = remember(activeAccountId, liveApiKey, realUsageLimits?.fetchedAtMs) {
                LimitsAnalyticsStore.getAiStudioCounters(context, activeAccountId)
            }
            val hasKey = !liveApiKey.isNullOrBlank() || geminiPoolCount > 0
            SegmentedCard(position = SegmentedPosition.SINGLE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (hasKey) "Пул активен · Gemini: $geminiPoolCount · OpenRouter: $openRouterPoolCount" else "API-ключи не привязаны",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (hasKey) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        ) {
                            Text(
                                text = if (hasKey) aiCounters.lastStatus else "Неактивен",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (hasKey) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (hasKey) {
                        val liveMinutes = ((aiCounters.liveSeconds + 30L) / 60L).toInt()
                        val latencyText = if (aiCounters.lastDecisionLatencyMs > 0L) {
                            " (~${aiCounters.lastDecisionLatencyMs} мс)"
                        } else ""
                        Text(
                            text = "Сегодня: Live ${liveMinutes} мин (${aiCounters.liveSessions} сесс.) · Decision 2: ${aiCounters.decisionCalls} запр.$latencyText",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Бесплатный тир Google AI Studio (обновляется раз в сутки). Используется в 3D-оверлее агента.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "Подключите свой бесплатный ключ Google AI Studio для быстрого 3D-агента (Gemini Live + Decision 2) и отображения его статистики здесь и на виджете.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    FilledTonalButton(
                        onClick = onOpenAiStudioKeySetup,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Управлять пулом ключей (Gemini / OpenRouter)")
                    }
                }
            }
        }

        SettingsGroup(title = "Индикатор в верхней панели") {
            SegmentedCard(position = SegmentedPosition.SINGLE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Кольцо лимита вокруг аватара",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Отображает расход выбранного лимита вокруг значка профиля",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val ringOptions = listOf(
                        AvatarLimitRingMode.CURRENT to "Текущий",
                        AvatarLimitRingMode.WEEKLY to "Недельный",
                        AvatarLimitRingMode.HIDDEN to "Скрыть"
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ringOptions.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                selected = avatarLimitRingMode == mode,
                                onClick = { onAvatarLimitRingModeChange(mode) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = ringOptions.size
                                )
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageWindowCard(
    position: SegmentedPosition,
    title: String,
    window: UsageWindow,
    resetText: String?,
    burnText: String? = null
) {
    val clampedPercent = window.percentUsed.coerceIn(0, 100)
    val animatedProgress by animateFloatAsState(
        targetValue = clampedPercent / 100f,
        animationSpec = expressiveSpatialSpring(),
        label = "usage_window_progress_$title"
    )
    val barColor = when {
        clampedPercent >= 90 -> MaterialTheme.colorScheme.error
        clampedPercent >= 75 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    SegmentedCard(position = position) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Израсходовано: $clampedPercent %",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = barColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {}
            )

            if (!burnText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = burnText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (!resetText.isNullOrBlank()) {
                Text(
                    text = resetText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatEpochMillisTime(epochMillis: Long): String {
    val formatter = SimpleDateFormat("HH:mm", Locale("ru"))
    return formatter.format(Date(epochMillis))
}

private fun formatEpochSecondsTime(epochSeconds: Long): String {
    val formatter = SimpleDateFormat("HH:mm", Locale("ru"))
    return formatter.format(Date(epochSeconds * 1000L))
}

private fun formatEpochSecondsDateTime(epochSeconds: Long): String {
    val formatter = SimpleDateFormat("d MMMM 'в' HH:mm", Locale("ru"))
    return formatter.format(Date(epochSeconds * 1000L))
}

@Composable
private fun AppearanceSubPage(
    settings: AppSettings,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAmoledBlackChange: (Boolean) -> Unit,
    onEnhancedAnimationsChange: (Boolean) -> Unit,
    onHapticsEnabledChange: (Boolean) -> Unit,
    onUseNdotHeadingsChange: (Boolean) -> Unit,
    onChatHeaderStyleChange: (ChatHeaderStyle) -> Unit,
    onMapsEnabledChange: (Boolean) -> Unit,
    onAutoScrollOnReplyChange: (Boolean) -> Unit
) {
    val currentTheme = ThemeMode.fromString(settings.themeMode)
    val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    SettingsScrollColumn {
        SettingsGroup(title = "Цветовая тема") {
            SegmentedCard(position = SegmentedPosition.FIRST) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Режим оформления",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val themeOptions = listOf(
                        ThemeMode.SYSTEM to "Системная",
                        ThemeMode.LIGHT to "Светлая",
                        ThemeMode.DARK to "Тёмная"
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        themeOptions.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                selected = currentTheme == mode,
                                onClick = { onThemeModeChange(mode) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = themeOptions.size
                                )
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }

            SettingsToggleCard(
                position = SegmentedPosition.MIDDLE,
                title = "Динамические цвета Monet",
                subtitle = if (supportsDynamicColor) {
                    "Палитра из системных обоев (Android 12+)"
                } else {
                    "Требуется Android 12 или выше"
                },
                checked = settings.useDynamicColor && supportsDynamicColor,
                enabled = supportsDynamicColor,
                onCheckedChange = onDynamicColorChange
            )

            SettingsToggleCard(
                position = SegmentedPosition.MIDDLE,
                title = "AMOLED-чёрный фон",
                subtitle = "Глубокий чёрный фон в тёмной теме",
                checked = settings.amoledBlack,
                onCheckedChange = onAmoledBlackChange
            )

            SettingsToggleCard(
                position = SegmentedPosition.MIDDLE,
                title = "Плавные анимации",
                subtitle = "Пружинная физика Material 3 Expressive",
                checked = settings.enhancedAnimations,
                onCheckedChange = onEnhancedAnimationsChange
            )

            SettingsToggleCard(
                position = SegmentedPosition.MIDDLE,
                title = "Тактильный отклик",
                subtitle = "Виброотклик при нажатиях, ответах и 3D-взаимодействии",
                checked = settings.hapticsEnabled,
                onCheckedChange = onHapticsEnabledChange
            )

            SettingsToggleCard(
                position = SegmentedPosition.MIDDLE,
                title = "Шрифт NDot для заголовков",
                subtitle = "Точечный шрифт Nothing для заголовков экранов и разделов",
                checked = settings.useNdotHeadings,
                onCheckedChange = onUseNdotHeadingsChange
            )

            SegmentedCard(position = SegmentedPosition.LAST) {
                val styleCtx = LocalContext.current
                val currentHeaderStyle = ChatHeaderStyle.fromString(settings.chatHeaderStyle)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Стиль шапки чата",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ChatHeaderStyle.entries.forEachIndexed { index, styleOption ->
                            SegmentedButton(
                                selected = currentHeaderStyle == styleOption,
                                onClick = {
                                    NimbusHaptics.tick(styleCtx)
                                    onChatHeaderStyleChange(styleOption)
                                },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = ChatHeaderStyle.entries.size
                                )
                            ) {
                                Text(
                                    text = styleOption.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        SettingsGroup(title = "Инструменты чата") {
            SettingsToggleCard(
                position = SegmentedPosition.SINGLE,
                title = "Карты (CoMaps / MapLibre)",
                subtitle = "Показывать выбор места на карте в меню вложений",
                checked = settings.mapsEnabled,
                onCheckedChange = onMapsEnabledChange
            )
        }

        SettingsGroup(title = "Прокрутка чата") {
            SettingsToggleCard(
                position = SegmentedPosition.SINGLE,
                title = "Автопрокрутка при ответе ИИ",
                subtitle = "Плавно следовать за текстом во время генерации ответа",
                checked = settings.autoScrollOnReply,
                onCheckedChange = onAutoScrollOnReplyChange
            )
        }
    }
}

@Composable
private fun ModelsReasoningSubPage(
    settings: AppSettings,
    onShowThoughtsChange: (Boolean) -> Unit,
    onDefaultThinkingLevelChange: (Int?) -> Unit,
    onAutoApproveCommandsChange: (Boolean) -> Unit,
    onAutoSelectOptimalOptionChange: (Boolean) -> Unit
) {
    val thinkingOptions = remember(settings.defaultThinkingLevel) {
        buildList<Triple<Int?, String, String>> {
            add(Triple(null, "Авто", "Стандартный уровень выбранной модели"))
            add(Triple(1, "Низкий", "Быстро и экономично (Low / Standard)"))
            add(Triple(4, "Средний", "Сбалансированная глубина (Medium)"))
            add(Triple(2, "Высокий", "Максимально подробно (High)"))
            if (settings.defaultThinkingLevel == 3) {
                add(Triple(3, "Deep Think", "Глубокое рассуждение (если открыто сервером)"))
            }
        }
    }
    val normalizedLevel = settings.defaultThinkingLevel?.takeIf { it != 0 }
    val selectedIndex = thinkingOptions.indexOfFirst { it.first == normalizedLevel }.coerceAtLeast(0)
    val selectedOption = thinkingOptions[selectedIndex]

    SettingsScrollColumn {
        SettingsGroup(title = "Рассуждения модели") {
            SettingsToggleCard(
                position = SegmentedPosition.FIRST,
                title = "Показывать блок размышлений",
                subtitle = "Раскрывать ход мыслей модели по умолчанию",
                checked = settings.showThoughtsByDefault,
                onCheckedChange = onShowThoughtsChange
            )

            SegmentedCard(position = SegmentedPosition.LAST) {
                val thinkCtx = LocalContext.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Уровень размышлений",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = selectedOption.second,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        text = selectedOption.third,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = selectedIndex.toFloat(),
                        onValueChange = { raw ->
                            val nextIdx = raw.roundToInt().coerceIn(0, thinkingOptions.lastIndex)
                            val nextCode = thinkingOptions[nextIdx].first
                            if (nextCode != normalizedLevel) {
                                NimbusHaptics.tick(thinkCtx)
                                onDefaultThinkingLevelChange(nextCode)
                            }
                        },
                        valueRange = 0f..thinkingOptions.lastIndex.toFloat(),
                        steps = (thinkingOptions.size - 2).coerceAtLeast(0),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            activeTickColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f),
                            inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        thinkingOptions.forEachIndexed { idx, (code, label, _) ->
                            val isSelected = idx == selectedIndex
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        if (code != normalizedLevel) {
                                            NimbusHaptics.tick(thinkCtx)
                                            onDefaultThinkingLevelChange(code)
                                        }
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        SettingsGroup(title = "Автоматизация агента и задач") {
            SettingsToggleCard(
                position = SegmentedPosition.FIRST,
                title = "Автоподтверждение команд",
                subtitle = "Автоматически разрешать выполнение команд агента без ручного клика",
                checked = settings.autoApproveCommands,
                onCheckedChange = onAutoApproveCommandsChange
            )

            SettingsToggleCard(
                position = SegmentedPosition.LAST,
                title = "Автовыбор оптимального варианта",
                subtitle = "Автоматически выбирать рекомендуемый вариант (A/B/C) в опросах агента",
                checked = settings.autoSelectOptimalOption,
                onCheckedChange = onAutoSelectOptimalOptionChange
            )
        }
    }
}

@Composable
private fun PersonalizationSubPage(
    settings: AppSettings,
    onTogglePersonalIntelligence: (Boolean) -> Unit,
    onOpenSavedInfo: () -> Unit,
    onOpenGeminiActivity: () -> Unit
) {
    SettingsScrollColumn {
        SettingsGroup(title = "Персонализация") {
            SettingsToggleCard(
                position = SegmentedPosition.SINGLE,
                title = "Персонализированный интеллект",
                subtitle = "Учитывать контекст и сохранённые предпочтения аккаунта Google",
                checked = settings.personalIntelligenceEnabled,
                onCheckedChange = onTogglePersonalIntelligence
            )
        }

        SettingsGroup(title = "Инструкции и данные Google") {
            SettingsActionCard(
                position = SegmentedPosition.FIRST,
                icon = Icons.Rounded.AutoAwesome,
                title = "Информация о вас (Saved Info)",
                subtitle = "Просмотр и редактирование инструкций для Gemini",
                onClick = onOpenSavedInfo
            )
            SettingsActionCard(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.History,
                title = "История действий Gemini",
                subtitle = "Управление записью истории и активностью",
                onClick = onOpenGeminiActivity
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun InAppGoogleWebSubPage(
    url: String,
    onPrepareCookies: () -> Unit
) {
    val context = LocalContext.current
    val surfaceArgb = MaterialTheme.colorScheme.surface.toArgb()
    var progress by remember(url) { mutableStateOf(0) }
    var isLoading by remember(url) { mutableStateOf(true) }
    var loadError by remember(url) { mutableStateOf<String?>(null) }
    var webViewRef by remember(url) { mutableStateOf<WebView?>(null) }

    DisposableEffect(url) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (isLoading) {
            LinearProgressIndicator(
                progress = { (progress / 100f).coerceIn(0.08f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (loadError != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = loadError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            loadError = null
                            isLoading = true
                            onPrepareCookies()
                            webViewRef?.loadUrl(url)
                        }
                    ) {
                        Text("Повторить")
                    }
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }
                    ) {
                        Text("Браузер")
                    }
                }
            }
        }
        key(url) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { ctx ->
                    onPrepareCookies()
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(surfaceArgb)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        settings.setSupportMultipleWindows(false)
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        settings.userAgentString = settings.userAgentString
                            .replace("; wv", "")
                            .replace("Version/4.0 ", "")
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                        cm.flush()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val targetUri = request?.url ?: return false
                                val scheme = targetUri.scheme?.lowercase().orEmpty()
                                if (scheme == "http" || scheme == "https") {
                                    return false
                                }
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, targetUri))
                                }
                                return true
                            }

                            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                isLoading = false
                                progress = 100
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    isLoading = false
                                    loadError = "Не удалось загрузить страницу (${error?.description ?: "ошибка сети"})"
                                }
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                                isLoading = newProgress < 100
                            }
                        }
                        webViewRef = this
                        loadUrl(url)
                    }
                }
            )
        }
    }
}

@Composable
private fun SavedInfoSubPage(
    items: List<app.altsquad.gemini.network.SavedInfoItem>,
    isEnabled: Boolean,
    isLoading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onAdd: (String) -> Unit,
    onEdit: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onDeleteAll: () -> Unit
) {
    var draft by rememberSaveable { mutableStateOf("") }
    var editingItem by remember { mutableStateOf<app.altsquad.gemini.network.SavedInfoItem?>(null) }
    var editDraft by remember { mutableStateOf("") }
    var showDeleteAllDialog by remember { mutableStateOf(false) }

    if (editingItem != null) {
        AlertDialog(
            onDismissRequest = { editingItem = null },
            title = { Text("Изменить инструкцию") },
            text = {
                OutlinedTextField(
                    value = editDraft,
                    onValueChange = { editDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(16.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = editingItem
                        val trimmed = editDraft.trim()
                        if (target != null && trimmed.isNotEmpty()) {
                            onEdit(target.id, trimmed)
                            editingItem = null
                        }
                    },
                    enabled = editDraft.isNotBlank() && !isLoading
                ) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingItem = null }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showDeleteAllDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllDialog = false },
            title = { Text("Удалить все инструкции?") },
            text = { Text("Все сохранённые факты в разделе «О вас» будут удалены из аккаунта Google.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllDialog = false
                        onDeleteAll()
                    }
                ) {
                    Text("Удалить всё")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    SettingsScrollColumn {
        SettingsGroup(title = "Память и контекст") {
            SettingsToggleCard(
                position = SegmentedPosition.SINGLE,
                title = "Использовать сохранённую информацию",
                subtitle = "Gemini будет учитывать ваши инструкции и прошлый контекст в ответах",
                checked = isEnabled,
                onCheckedChange = onToggleEnabled
            )
        }

        SettingsGroup(title = "Новая инструкция") {
            SegmentedCard(position = SegmentedPosition.SINGLE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Что Gemini должен помнить о вас") },
                        placeholder = { Text("Например: Отвечай кратко и на русском языке") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(16.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(onClick = onRefresh, enabled = !isLoading) {
                            Text("Обновить")
                        }
                        Button(
                            onClick = {
                                val trimmed = draft.trim()
                                if (trimmed.isNotEmpty()) {
                                    onAdd(trimmed)
                                    draft = ""
                                }
                            },
                            enabled = !isLoading && draft.isNotBlank()
                        ) {
                            Text("Добавить")
                        }
                    }
                }
            }
        }

        if (isLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }
        }

        if (!error.isNullOrBlank()) {
            SettingsGroup(title = "Статус") {
                SegmentedCard(position = SegmentedPosition.SINGLE) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        SettingsGroup(title = "Сохранённые инструкции (${items.size})") {
            if (items.isEmpty() && !isLoading) {
                SegmentedCard(position = SegmentedPosition.SINGLE) {
                    Text(
                        text = "Сохранённых инструкций пока нет",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                items.forEachIndexed { index, item ->
                    val pos = when {
                        items.size == 1 -> SegmentedPosition.SINGLE
                        index == 0 -> SegmentedPosition.FIRST
                        index == items.lastIndex -> SegmentedPosition.LAST
                        else -> SegmentedPosition.MIDDLE
                    }
                    SegmentedCard(position = pos) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = item.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    editingItem = item
                                    editDraft = item.text
                                },
                                enabled = !isLoading
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Изменить инструкцию",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onDelete(item.id) },
                                enabled = !isLoading
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Удалить инструкцию",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
                if (items.size > 1) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { showDeleteAllDialog = true },
                        enabled = !isLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Удалить все инструкции")
                    }
                }
            }
        }
    }
}

@Composable
private fun GeminiActivitySubPage(
    summary: app.altsquad.gemini.network.GeminiActivitySummary?,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onToggleTracking: (Boolean) -> Unit,
    onDeleteItem: (String) -> Unit,
    onDeleteAll: () -> Unit,
    onReauth: () -> Unit
) {
    var showDeleteAllDialog by remember { mutableStateOf(false) }

    if (showDeleteAllDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllDialog = false },
            title = { Text("Очистить историю Gemini?") },
            text = { Text("Все записи истории приложений Gemini будут удалены из Google Активности.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllDialog = false
                        onDeleteAll()
                    }
                ) {
                    Text("Удалить всё")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    SettingsScrollColumn {
        if (isLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }
        }

        if (summary?.requiresWebAuth == true) {
            SettingsGroup(title = "Требуется авторизация") {
                SegmentedCard(position = SegmentedPosition.SINGLE) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Google запросил повторное подтверждение аккаунта для просмотра истории действий.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Button(onClick = onReauth) {
                            Text("Войти заново")
                        }
                    }
                }
            }
        }

        val items = summary?.items.orEmpty()
        val statusParts = listOfNotNull(
            summary?.sinceLabel?.takeIf { it.isNotBlank() },
            summary?.autoDeleteLabel?.takeIf { it.isNotBlank() }
        )
        val toggleSubtitle = statusParts.joinToString(" · ")
            .ifBlank { "Сохранять историю запросов в аккаунте Google" }

        SettingsGroup(title = "Сохранение истории") {
            SettingsToggleCard(
                position = SegmentedPosition.FIRST,
                title = "История приложений Gemini",
                subtitle = toggleSubtitle,
                checked = summary?.isTrackingEnabled ?: true,
                onCheckedChange = onToggleTracking
            )
            SettingsActionCard(
                position = if (items.isNotEmpty()) SegmentedPosition.MIDDLE else SegmentedPosition.LAST,
                icon = Icons.Rounded.Refresh,
                title = "Обновить список действий",
                subtitle = "Загрузить свежие данные из Google Активности",
                onClick = onRefresh
            )
            if (items.isNotEmpty()) {
                SettingsActionCard(
                    position = SegmentedPosition.LAST,
                    icon = Icons.Rounded.DeleteOutline,
                    title = "Очистить историю Gemini",
                    subtitle = "Удалить все записи из Google Активности",
                    onClick = { showDeleteAllDialog = true }
                )
            }
        }

        if (!error.isNullOrBlank()) {
            SettingsGroup(title = "Ошибка") {
                SegmentedCard(position = SegmentedPosition.SINGLE) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        SettingsGroup(title = "Недавние действия (${items.size})") {
            if (items.isEmpty() && !isLoading) {
                SegmentedCard(position = SegmentedPosition.SINGLE) {
                    Text(
                        text = "Записей активности не найдено",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                items.forEachIndexed { index, item ->
                    val pos = when {
                        items.size == 1 -> SegmentedPosition.SINGLE
                        index == 0 -> SegmentedPosition.FIRST
                        index == items.lastIndex -> SegmentedPosition.LAST
                        else -> SegmentedPosition.MIDDLE
                    }
                    SegmentedCard(position = pos) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.responseSnippet.isNotBlank()) {
                                    Text(
                                        text = item.responseSnippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val meta = listOf(item.subtitle, item.timeLabel)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (!item.id.startsWith("act_")) {
                                IconButton(
                                    onClick = { onDeleteItem(item.id) },
                                    enabled = !isLoading
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Удалить запись",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
                if (!summary?.nextPageToken.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onLoadMore,
                        enabled = !isLoading && !isLoadingMore,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isLoadingMore) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Загрузить ещё")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceAssistantSubPage(
    settings: AppSettings,
    webClient: app.altsquad.gemini.network.GeminiWebClient,
    onVoiceLanguageChange: (String) -> Unit,
    onVoiceAutoSendChange: (Boolean) -> Unit,
    onTtsVoiceNameChange: (String) -> Unit,
    onLiveVoiceNameChange: (String) -> Unit
) {
    val context = LocalContext.current
    val ttsController = remember(context) { LocalTtsController(context) }
    var geminiVoices by remember { mutableStateOf<List<app.altsquad.gemini.network.GeminiWebClient.GeminiTtsVoice>>(emptyList()) }
    LaunchedEffect(settings.voiceLanguage, webClient) {
        val fetched = runCatching {
            webClient.fetchAvailableTtsVoices(settings.voiceLanguage).first
        }.getOrDefault(emptyList())
        geminiVoices = fetched.ifEmpty {
            listOf(
                app.altsquad.gemini.network.GeminiWebClient.GeminiTtsVoice("orbit", "ru-RU", "Orbit", "Энергичный и глубокий"),
                app.altsquad.gemini.network.GeminiWebClient.GeminiTtsVoice("lyra", "ru-RU", "Lyra", "Яркий и чистый"),
                app.altsquad.gemini.network.GeminiWebClient.GeminiTtsVoice("vega", "ru-RU", "Vega", "Спокойный и ровный"),
                app.altsquad.gemini.network.GeminiWebClient.GeminiTtsVoice("orion", "ru-RU", "Orion", "Уверенный и тёплый"),
                app.altsquad.gemini.network.GeminiWebClient.GeminiTtsVoice("capella", "ru-RU", "Capella", "Мягкий и естественный"),
                app.altsquad.gemini.network.GeminiWebClient.GeminiTtsVoice("pegasus", "ru-RU", "Pegasus", "Выразительный и живой")
            )
        }
    }
    DisposableEffect(ttsController) {
        onDispose { ttsController.destroy() }
    }
    val languageOptions = listOf(
        "auto" to "Авто",
        "ru-RU" to "Русский",
        "en-US" to "English"
    )

    SettingsScrollColumn {
        SettingsGroup(title = "Диктовка") {
            SegmentedCard(position = SegmentedPosition.FIRST) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Язык диктовки",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        languageOptions.forEachIndexed { index, (code, label) ->
                            SegmentedButton(
                                selected = settings.voiceLanguage == code,
                                onClick = { onVoiceLanguageChange(code) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = languageOptions.size
                                )
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }

            SettingsToggleCard(
                position = SegmentedPosition.LAST,
                title = "Автоотправка после диктовки",
                subtitle = "Сразу отправлять распознанное сообщение в чат",
                checked = settings.voiceAutoSend,
                onCheckedChange = onVoiceAutoSendChange
            )
        }

        VoiceMatchSettingsSection()

        SettingsGroup(title = "Голос Gemini Live (3D-агент)") {
            val liveVoices = app.altsquad.gemini.network.GeminiLiveClient.AVAILABLE_VOICES
            val activeLiveVoice = settings.liveVoiceName.ifBlank {
                app.altsquad.gemini.network.GeminiLiveClient.DEFAULT_VOICE
            }
            liveVoices.forEachIndexed { idx, voiceId ->
                val pos = when {
                    liveVoices.size == 1 -> SegmentedPosition.SINGLE
                    idx == 0 -> SegmentedPosition.FIRST
                    idx == liveVoices.lastIndex -> SegmentedPosition.LAST
                    else -> SegmentedPosition.MIDDLE
                }
                val selected = activeLiveVoice.equals(voiceId, ignoreCase = true)
                val desc = app.altsquad.gemini.network.GeminiLiveClient.VOICE_DESCRIPTIONS[voiceId]
                    ?: "Голос Gemini Live"
                SettingsActionCard(
                    position = pos,
                    icon = Icons.Rounded.RecordVoiceOver,
                    title = voiceId,
                    subtitle = if (selected) "Активный голос для Live и 3D-звезды · $desc" else desc,
                    trailing = {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Выбрано",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    onClick = {
                        NimbusHaptics.tick(context)
                        onLiveVoiceNameChange(voiceId)
                    }
                )
            }
        }

        SettingsGroup(title = "Голос ответа (Gemini TTS)") {
            val geminiOptions = listOf(Triple("", "Авто (голос Gemini по умолчанию)", "Серверная нейросетевая озвучка Gemini")) +
                geminiVoices.map { v ->
                    Triple(
                        v.name,
                        v.displayName,
                        v.description.ifBlank { "Серверный нейросетевой голос Gemini" }
                    )
                }

            geminiOptions.forEachIndexed { idx, (voiceId, label, desc) ->
                val pos = when {
                    geminiOptions.size == 1 -> SegmentedPosition.SINGLE
                    idx == 0 -> SegmentedPosition.FIRST
                    idx == geminiOptions.lastIndex -> SegmentedPosition.LAST
                    else -> SegmentedPosition.MIDDLE
                }
                val selected = settings.ttsVoiceName == voiceId
                SettingsActionCard(
                    position = pos,
                    icon = Icons.Rounded.RecordVoiceOver,
                    title = label,
                    subtitle = if (selected) "Выбран для озвучки ответов" else desc,
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    onTtsVoiceNameChange(voiceId)
                                    ttsController.speakWithGeminiOrLocal(
                                        text = "Привет! Это проверка голоса озвучки в Nimbus.",
                                        preferredVoiceName = voiceId,
                                        languageTag = settings.voiceLanguage,
                                        webClient = webClient
                                    )
                                }
                            ) {
                                Text("Тест")
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Выбрано",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    onClick = { onTtsVoiceNameChange(voiceId) }
                )
            }
        }

        SettingsGroup(title = "Системный ассистент") {
            SettingsActionCard(
                position = SegmentedPosition.SINGLE,
                icon = Icons.Rounded.Assistant,
                title = "ИИ-помощник по умолчанию",
                subtitle = "Назначить Nimbus помощником системы для быстрого вызова",
                trailing = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                    }.onFailure {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun HistoryAndBackupSubPage(
    settings: AppSettings,
    savedChatsCount: Int,
    onSaveHistoryChange: (Boolean) -> Unit,
    onDefaultTempChatChange: (Boolean) -> Unit,
    onExportJson: () -> String,
    onImportJson: (String) -> Boolean,
    onClearAllChats: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    var showClearDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importInput by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Очистить локальные чаты?") },
            text = {
                Text("Будут удалены все $savedChatsCount сохранённых чатов на устройстве. Это действие нельзя отменить.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearAllChats()
                    }
                ) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Импорт из JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Вставьте ранее скопированный JSON резервной копии настроек и чатов.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = importInput,
                        onValueChange = { importInput = it },
                        placeholder = { Text("{\"sessions\": [...]}") },
                        minLines = 5,
                        maxLines = 8,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = importInput.isNotBlank(),
                    onClick = {
                        val ok = onImportJson(importInput.trim())
                        showImportDialog = false
                        if (ok) {
                            importInput = ""
                            statusIsError = false
                            statusMessage = "Данные памяти и настроек успешно импортированы"
                        } else {
                            statusIsError = true
                            statusMessage = "Не удалось прочитать JSON. Проверьте формат файла."
                        }
                    }
                ) {
                    Text("Импортировать")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    SettingsScrollColumn {
        SettingsGroup(title = "История чатов") {
            SettingsToggleCard(
                position = SegmentedPosition.FIRST,
                title = "Сохранять историю чатов",
                subtitle = "Локальное хранение диалогов на устройстве",
                checked = settings.saveHistory,
                onCheckedChange = onSaveHistoryChange
            )
            SettingsToggleCard(
                position = SegmentedPosition.LAST,
                title = "Временный чат по умолчанию",
                subtitle = "Новые сессии запускаются без сохранения в истории",
                checked = settings.defaultTemporaryChat,
                onCheckedChange = onDefaultTempChatChange
            )
        }

        SettingsGroup(title = "Резервные копии (JSON)") {
            SettingsActionCard(
                position = SegmentedPosition.FIRST,
                icon = Icons.Rounded.ContentCopy,
                title = "Экспорт в JSON",
                subtitle = "Скопировать настройки и локальные чаты в буфер обмена",
                onClick = {
                    val json = onExportJson()
                    clipboardManager.setText(AnnotatedString(json))
                    statusIsError = false
                    statusMessage = "Резервная копия JSON скопирована в буфер обмена"
                }
            )
            SettingsActionCard(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.Upload,
                title = "Импорт из JSON",
                subtitle = "Восстановить настройки и историю чатов из JSON",
                onClick = { showImportDialog = true }
            )
        }

        AnimatedVisibility(
            visible = statusMessage != null,
            enter = fadeIn(expressiveEffectsSpring()) + expandVertically(),
            exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically()
        ) {
            val msg = statusMessage.orEmpty()
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (statusIsError) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (statusIsError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }

        SettingsGroup(title = "Локальное хранилище") {
            InfoRowCard(
                position = SegmentedPosition.FIRST,
                label = "Сохранённых чатов",
                value = savedChatsCount.toString()
            )
            SettingsActionCard(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.DeleteOutline,
                title = "Очистить локальные чаты",
                subtitle = "Удалить локальную историю переписок с устройства",
                tint = MaterialTheme.colorScheme.error,
                onClick = { showClearDialog = true }
            )
        }
    }
}

@Composable
private fun NetworkDiagnosticsSubPage(
    settings: AppSettings,
    debugEntryCount: Int,
    modelsCount: Int,
    onAutoRotateChange: (Boolean) -> Unit,
    onOpenNetworkLog: () -> Unit
) {
    SettingsScrollColumn {
        SettingsGroup(title = "Сессия и сеть") {
            SettingsToggleCard(
                position = SegmentedPosition.FIRST,
                title = "Автообновление кук сессии",
                subtitle = "Периодически продлевать авторизацию каждые 10 минут",
                checked = settings.autoRotateCookies,
                onCheckedChange = onAutoRotateChange
            )
            SettingsActionCard(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.BugReport,
                title = "Сетевой лог",
                subtitle = "Записей в буфере: $debugEntryCount",
                trailing = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = onOpenNetworkLog
            )
        }

        SettingsGroup(title = "О приложении") {
            InfoRowCard(
                position = SegmentedPosition.FIRST,
                label = "Версия Nimbus",
                value = BuildConfig.VERSION_NAME
            )
            InfoRowCard(
                position = SegmentedPosition.LAST,
                label = "Доступных моделей",
                value = modelsCount.toString()
            )
        }
    }
}

@Composable
private fun InfoRowCard(
    position: SegmentedPosition,
    label: String,
    value: String
) {
    SegmentedCard(position = position) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsScrollColumn(
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        content()
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
internal fun SettingsGroup(
    title: String?,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content
        )
    }
}

@Composable
private fun PastelCircleBadge(
    icon: ImageVector,
    bgColor: Color,
    fgColor: Color
) {
    Surface(
        shape = CircleShape,
        color = bgColor,
        modifier = Modifier.size(40.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun PastelSettingsRow(
    position: SegmentedPosition,
    icon: ImageVector,
    badgeBg: Color,
    badgeFg: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    SegmentedCard(position = position, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PastelCircleBadge(
                icon = icon,
                bgColor = badgeBg,
                fgColor = badgeFg
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SegmentedCard(
    position: SegmentedPosition,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val shape = segmentedCardShape(position)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (onClick != null && enabled && isPressed) 0.975f else 1f,
        animationSpec = expressiveFastSpatialSpring(),
        label = "segmented_card_bounce"
    )

    val cardModifier = Modifier
        .fillMaxWidth()
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
        .let { mod ->
            if (onClick != null) {
                mod.clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    enabled = enabled,
                    onClick = onClick
                )
            } else {
                mod
            }
        }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = cardModifier
    ) {
        content()
    }
}

@Composable
private fun SettingsActionCard(
    position: SegmentedPosition,
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val actionCtx = LocalContext.current
    SegmentedCard(position = position, onClick = {
        NimbusHaptics.tap(actionCtx)
        onClick()
    }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (tint == MaterialTheme.colorScheme.error) tint else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = tint
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            trailing?.invoke()
        }
    }
}

@Composable
internal fun SettingsToggleCard(
    position: SegmentedPosition,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val ctx = LocalContext.current
    val handleToggle: (Boolean) -> Unit = { next ->
        onCheckedChange(next)
        NimbusHaptics.toggle(ctx, next)
    }
    SegmentedCard(
        position = position,
        enabled = enabled,
        onClick = { handleToggle(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    }
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = handleToggle
            )
        }
    }
}



@Composable
private fun ShizukuSubPage(
    shizukuAiEnabled: Boolean,
    autoApproveCommands: Boolean,
    onShizukuAiEnabledChange: (Boolean) -> Unit,
    onAutoApproveChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bridge = remember(context) { ShizukuBridge(context) }
    val status by bridge.status.collectAsState()
    var commandText by remember { mutableStateOf("") }
    var outputText by remember { mutableStateOf("") }
    var isRunning by remember { mutableStateOf(false) }

    DisposableEffect(bridge) {
        bridge.attach()
        onDispose { bridge.detach() }
    }

    SettingsScrollColumn {
        SettingsGroup(title = "Подключение Shizuku") {
            val statusTitle = when (status) {
                ShizukuStatus.READY -> "Shizuku подключён"
                ShizukuStatus.PERMISSION_REQUIRED -> "Требуется разрешение Shizuku"
                ShizukuStatus.BINDER_DEAD -> "Shizuku не запущен"
            }
            val statusSubtitle = when (status) {
                ShizukuStatus.READY -> "Можно выполнять ADB/shell-команды на устройстве"
                ShizukuStatus.PERMISSION_REQUIRED -> "Нажми, чтобы выдать Nimbus доступ к Shizuku"
                ShizukuStatus.BINDER_DEAD -> "Запусти сервис Shizuku и нажми для проверки"
            }
            SettingsActionCard(
                position = SegmentedPosition.SINGLE,
                icon = Icons.Rounded.Terminal,
                title = statusTitle,
                subtitle = statusSubtitle,
                onClick = {
                    if (status == ShizukuStatus.PERMISSION_REQUIRED) {
                        bridge.requestPermission()
                    } else {
                        bridge.refreshStatus()
                    }
                }
            )
        }

        SettingsGroup(title = "Доступ для ИИ в чате") {
            SettingsToggleCard(
                position = SegmentedPosition.FIRST,
                title = "Разрешить ИИ команды Shizuku",
                subtitle = "Gemini сможет выполнять ADB/shell-команды на устройстве и получать их вывод прямо в чате",
                checked = shizukuAiEnabled,
                onCheckedChange = { enabled ->
                    if (enabled && status == ShizukuStatus.PERMISSION_REQUIRED) {
                        bridge.requestPermission()
                    }
                    onShizukuAiEnabledChange(enabled)
                }
            )
            SettingsToggleCard(
                position = SegmentedPosition.LAST,
                title = "Выполнять без подтверждения",
                subtitle = "Автоматически запускать предложенные ИИ команды без нажатия «Разрешить»",
                checked = autoApproveCommands,
                onCheckedChange = onAutoApproveChange
            )
        }

        SettingsGroup(title = "Проверка ADB-команды вручную") {
            SegmentedCard(position = SegmentedPosition.SINGLE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = commandText,
                        onValueChange = { commandText = it },
                        label = { Text("Shell / ADB команда") },
                        placeholder = { Text("Например: wm size или dumpsys battery") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        enabled = !isRunning && commandText.isNotBlank() && status == ShizukuStatus.READY,
                        onClick = {
                            val cmd = commandText.trim()
                            isRunning = true
                            outputText = "Выполнение..."
                            scope.launch {
                                val res = bridge.runShell(cmd)
                                outputText = res.getOrElse { "Ошибка: ${it.message}" }
                                isRunning = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isRunning) "Выполняется..." else "Выполнить через Shizuku")
                    }
                    if (outputText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = outputText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
