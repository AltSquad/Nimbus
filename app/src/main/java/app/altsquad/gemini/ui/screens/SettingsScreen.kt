package app.altsquad.gemini.ui.screens

import android.content.Intent
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Assistant
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.altsquad.gemini.BuildConfig
import app.altsquad.gemini.data.AppSettings
import app.altsquad.gemini.data.GemBot
import app.altsquad.gemini.data.NetworkDebugLog
import app.altsquad.gemini.data.UsageStats
import app.altsquad.gemini.ui.theme.ThemeMode
import app.altsquad.gemini.ui.theme.expressiveEffectsSpring
import app.altsquad.gemini.ui.theme.expressiveFastSpatialSpring
import app.altsquad.gemini.ui.theme.expressiveSpatialSpring
import app.altsquad.gemini.viewmodel.AppScreen
import app.altsquad.gemini.viewmodel.GeminiUiState
import app.altsquad.gemini.viewmodel.GeminiViewModel

private enum class SettingsPage(val title: String) {
    MAIN("Настройки"),
    ACCOUNT("Настройки аккаунта"),
    USAGE_LIMITS("Лимиты на использование"),
    PERSONALIZATION("Персонализированный интеллект"),
    APPEARANCE("Тема и оформление"),
    GEMS("Менеджер Gem-ботов"),
    TASKS_REASONING("Задачи и рассуждения"),
    VOICE_ASSISTANT("Голосовой ввод и ассистент"),
    NOTIFICATIONS("Уведомления"),
    MEDIA_BROWSER("Мультимедиа и браузер"),
    HISTORY("История Gemini"),
    MEMORY_IMPORT("Импорт и экспорт памяти"),
    PRIVACY_NETWORK("Центр конфиденциальности"),
    ABOUT("О Nimbus")
}

private enum class SegmentedPosition {
    SINGLE,
    FIRST,
    MIDDLE,
    LAST
}

private fun segmentedCardShape(position: SegmentedPosition): RoundedCornerShape = when (position) {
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

    val PersonalizationBg = Color(0xFFE2BDF2)
    val PersonalizationFg = Color(0xFF411557)

    val ThemeBg = Color(0xFFC6C4F7)
    val ThemeFg = Color(0xFF1F1B5A)

    val GemsBg = Color(0xFFF2B8B5)
    val GemsFg = Color(0xFF601410)

    val TasksBg = Color(0xFFF6C8A0)
    val TasksFg = Color(0xFF4D2700)

    val VoiceBg = Color(0xFFB6EAB8)
    val VoiceFg = Color(0xFF0B3D14)

    val NotificationsBg = Color(0xFFF5B8C4)
    val NotificationsFg = Color(0xFF5C1124)

    val MediaBg = Color(0xFFA8E4E0)
    val MediaFg = Color(0xFF003835)

    val HistoryBg = Color(0xFFB8D4F8)
    val HistoryFg = Color(0xFF0B2E59)

    val MemoryBg = Color(0xFFB5E6C8)
    val MemoryFg = Color(0xFF0D3B23)

    val PrivacyBg = Color(0xFFEDD6A8)
    val PrivacyFg = Color(0xFF4A3408)

    val AboutBg = Color(0xFFC9CEFA)
    val AboutFg = Color(0xFF1D2366)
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
        currentPage = SettingsPage.MAIN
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
                            if (currentPage == SettingsPage.MAIN) {
                                onBack()
                            } else {
                                currentPage = SettingsPage.MAIN
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад"
                        )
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
                    onNavigate = { currentPage = it }
                )

                SettingsPage.ACCOUNT -> AccountSubPage(
                    uiState = uiState,
                    onRotateCookies = { viewModel.rotateCookiesNow() },
                    onSwitchAccount = { viewModel.openAuthForAccountSwitch() },
                    onSignOut = { viewModel.signOut() }
                )

                SettingsPage.USAGE_LIMITS -> UsageLimitsSubPage(
                    hasProSubscription = uiState.hasProSubscription,
                    usageStats = uiState.usageStats,
                    onResetToday = { viewModel.resetTodayUsageStats() }
                )

                SettingsPage.PERSONALIZATION -> PersonalizationSubPage(
                    settings = uiState.settings,
                    onTogglePersonalization = { enabled ->
                        viewModel.updateSettings { it.copy(personalizationEnabled = enabled) }
                    },
                    onSaveInstructions = { text ->
                        viewModel.updateSettings { it.copy(customInstructions = text) }
                    }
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
                    }
                )

                SettingsPage.GEMS -> GemsSubPage(
                    builtInGems = uiState.builtInGems,
                    customGems = uiState.settings.customGems,
                    activeGemId = uiState.settings.activeGemId,
                    onSelectGem = { viewModel.selectActiveGem(it) },
                    onAddGem = { name, desc, instructions ->
                        viewModel.addCustomGem(name, desc, instructions)
                    },
                    onDeleteGem = { viewModel.deleteCustomGem(it) }
                )

                SettingsPage.TASKS_REASONING -> TasksReasoningSubPage(
                    hasProSubscription = uiState.hasProSubscription,
                    settings = uiState.settings,
                    onShowThoughtsChange = { enabled ->
                        viewModel.updateSettings { it.copy(showThoughtsByDefault = enabled) }
                    },
                    onDefaultThinkingLevelChange = { level ->
                        viewModel.updateSettings { it.copy(defaultThinkingLevel = level) }
                    }
                )

                SettingsPage.VOICE_ASSISTANT -> VoiceAssistantSubPage(
                    settings = uiState.settings,
                    onVoiceLanguageChange = { lang ->
                        viewModel.updateSettings { it.copy(voiceLanguage = lang) }
                    },
                    onVoiceAutoSendChange = { enabled ->
                        viewModel.updateSettings { it.copy(voiceAutoSend = enabled) }
                    }
                )

                SettingsPage.NOTIFICATIONS -> NotificationsSubPage(
                    settings = uiState.settings,
                    onNotificationsChange = { enabled ->
                        viewModel.updateSettings { it.copy(notificationsEnabled = enabled) }
                    },
                    onLimitResetNotifyChange = { enabled ->
                        viewModel.updateSettings { it.copy(notifyOnLimitReset = enabled) }
                    }
                )

                SettingsPage.MEDIA_BROWSER -> MediaBrowserSubPage(
                    settings = uiState.settings,
                    onMediaHighQualityChange = { enabled ->
                        viewModel.updateSettings { it.copy(mediaHighQuality = enabled) }
                    },
                    onAutoLoadImagesChange = { enabled ->
                        viewModel.updateSettings { it.copy(autoLoadImages = enabled) }
                    },
                    onExternalBrowserChange = { enabled ->
                        viewModel.updateSettings { it.copy(openLinksInExternalBrowser = enabled) }
                    },
                    onNotebookSyncChange = { enabled ->
                        viewModel.updateSettings { it.copy(notebookAutoSync = enabled) }
                    },
                    onDeviceControlChange = { enabled ->
                        viewModel.updateSettings { it.copy(deviceControlEnabled = enabled) }
                    }
                )

                SettingsPage.HISTORY -> HistorySubPage(
                    settings = uiState.settings,
                    savedChatsCount = uiState.sessions.size,
                    onSaveHistoryChange = { enabled ->
                        viewModel.updateSettings { it.copy(saveHistory = enabled) }
                    },
                    onDefaultTempChatChange = { enabled ->
                        viewModel.updateSettings { it.copy(defaultTemporaryChat = enabled) }
                    },
                    onClearAllChats = { viewModel.clearAllChats() }
                )

                SettingsPage.MEMORY_IMPORT -> MemoryImportSubPage(
                    onExportJson = { viewModel.exportMemoryAndChatsJson() },
                    onImportJson = { raw -> viewModel.importMemoryJson(raw) }
                )

                SettingsPage.PRIVACY_NETWORK -> PrivacyNetworkSubPage(
                    settings = uiState.settings,
                    debugEntryCount = debugEntries.size,
                    onAutoRotateChange = { enabled ->
                        viewModel.updateSettings { it.copy(autoRotateCookies = enabled) }
                    },
                    onContactsAccessChange = { enabled ->
                        viewModel.updateSettings { it.copy(contactsAccessEnabled = enabled) }
                    },
                    onOpenNetworkLog = { viewModel.navigateTo(AppScreen.DEBUG) }
                )

                SettingsPage.ABOUT -> AboutSubPage(
                    modelsCount = uiState.availableModels.size,
                    chatsCount = uiState.sessions.size,
                    debugEntryCount = debugEntries.size
                )
            }
        }
    }
}

@Composable
private fun MainSettingsList(
    uiState: GeminiUiState,
    onNavigate: (SettingsPage) -> Unit
) {
    val settings = uiState.settings
    val planLabel = if (uiState.hasProSubscription) "Gemini Pro" else "Gemini Free"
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
    val activeGemName = remember(settings.activeGemId, uiState.builtInGems, settings.customGems) {
        val activeId = settings.activeGemId ?: return@remember null
        (uiState.builtInGems + settings.customGems).firstOrNull { it.id == activeId }?.name
    }

    SettingsScrollColumn {
        SettingsGroup(title = null) {
            PastelSettingsRow(
                position = SegmentedPosition.FIRST,
                icon = Icons.Rounded.Person,
                badgeBg = PastelBadges.AccountBg,
                badgeFg = PastelBadges.AccountFg,
                title = "Настройки аккаунта",
                subtitle = uiState.accountEmail ?: "Не выполнен вход",
                onClick = { onNavigate(SettingsPage.ACCOUNT) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.DataUsage,
                badgeBg = PastelBadges.UsageBg,
                badgeFg = PastelBadges.UsageFg,
                title = "Лимиты на использование",
                subtitle = "Запросов сегодня: ${uiState.usageStats.totalMessagesToday} · $planLabel",
                onClick = { onNavigate(SettingsPage.USAGE_LIMITS) }
            )
        }

        SettingsGroup(title = "Настройки") {
            PastelSettingsRow(
                position = SegmentedPosition.FIRST,
                icon = Icons.Rounded.AutoAwesome,
                badgeBg = PastelBadges.PersonalizationBg,
                badgeFg = PastelBadges.PersonalizationFg,
                title = "Персонализированный интеллект",
                subtitle = "Память и инструкции для ответов",
                onClick = { onNavigate(SettingsPage.PERSONALIZATION) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.Palette,
                badgeBg = PastelBadges.ThemeBg,
                badgeFg = PastelBadges.ThemeFg,
                title = "Тема и оформление",
                subtitle = themeSubtitle,
                onClick = { onNavigate(SettingsPage.APPEARANCE) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.Diamond,
                badgeBg = PastelBadges.GemsBg,
                badgeFg = PastelBadges.GemsFg,
                title = "Менеджер Gem-ботов",
                subtitle = activeGemName ?: "Создавайте своих ботов",
                onClick = { onNavigate(SettingsPage.GEMS) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.Psychology,
                badgeBg = PastelBadges.TasksBg,
                badgeFg = PastelBadges.TasksFg,
                title = "Настройки задач и рассуждений",
                subtitle = "Уровень мышления и задачи",
                onClick = { onNavigate(SettingsPage.TASKS_REASONING) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.Mic,
                badgeBg = PastelBadges.VoiceBg,
                badgeFg = PastelBadges.VoiceFg,
                title = "Голосовой ввод и ассистент",
                subtitle = "Диктовка и ИИ-помощник системы",
                onClick = { onNavigate(SettingsPage.VOICE_ASSISTANT) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.Notifications,
                badgeBg = PastelBadges.NotificationsBg,
                badgeFg = PastelBadges.NotificationsFg,
                title = "Уведомления",
                subtitle = "Оповещения генерации и лимитов",
                onClick = { onNavigate(SettingsPage.NOTIFICATIONS) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.Devices,
                badgeBg = PastelBadges.MediaBg,
                badgeFg = PastelBadges.MediaFg,
                title = "Мультимедиа и браузер",
                subtitle = "Изображения, Notebook, устройства",
                onClick = { onNavigate(SettingsPage.MEDIA_BROWSER) }
            )
        }

        SettingsGroup(title = "Данные и конфиденциальность") {
            PastelSettingsRow(
                position = SegmentedPosition.FIRST,
                icon = Icons.Rounded.History,
                badgeBg = PastelBadges.HistoryBg,
                badgeFg = PastelBadges.HistoryFg,
                title = "История Gemini",
                subtitle = "Чаты, временный режим и очистка",
                onClick = { onNavigate(SettingsPage.HISTORY) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.ImportExport,
                badgeBg = PastelBadges.MemoryBg,
                badgeFg = PastelBadges.MemoryFg,
                title = "Импорт и экспорт памяти",
                subtitle = "Перенос инструкций и резервных копий",
                onClick = { onNavigate(SettingsPage.MEMORY_IMPORT) }
            )
            PastelSettingsRow(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.Shield,
                badgeBg = PastelBadges.PrivacyBg,
                badgeFg = PastelBadges.PrivacyFg,
                title = "Центр конфиденциальности",
                subtitle = "Куки, контакты и сетевой лог",
                onClick = { onNavigate(SettingsPage.PRIVACY_NETWORK) }
            )
        }

        SettingsGroup(title = "О приложении") {
            PastelSettingsRow(
                position = SegmentedPosition.SINGLE,
                icon = Icons.Rounded.Info,
                badgeBg = PastelBadges.AboutBg,
                badgeFg = PastelBadges.AboutFg,
                title = "О Nimbus",
                subtitle = "Версия, диагностика и сведения",
                onClick = { onNavigate(SettingsPage.ABOUT) }
            )
        }
    }
}

@Composable
private fun AccountSubPage(
    uiState: GeminiUiState,
    onRotateCookies: () -> Unit,
    onSwitchAccount: () -> Unit,
    onSignOut: () -> Unit
) {
    var showSignOutDialog by remember { mutableStateOf(false) }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text("Выйти из аккаунта?") },
            text = {
                Text("Сохранённые куки Google будут удалены с устройства. Локальная история чатов останется.")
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
        SettingsGroup(title = "Профиль") {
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
                            val initial = uiState.accountEmail?.trim()?.firstOrNull()?.uppercaseChar()
                            if (initial != null) {
                                Text(
                                    text = initial.toString(),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = PastelBadges.AccountFg
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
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
                            text = uiState.accountEmail ?: "Не выполнен вход",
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
                                color = if (uiState.hasProSubscription) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                }
                            ) {
                                Text(
                                    text = if (uiState.hasProSubscription) "Gemini Pro" else "Gemini Free",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (uiState.hasProSubscription) {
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

        SettingsGroup(title = "Управление сессией") {
            SettingsActionCard(
                position = SegmentedPosition.FIRST,
                icon = Icons.Rounded.Refresh,
                title = "Обновить сессию (RotateCookies)",
                subtitle = "Продлить токен авторизации вручную",
                onClick = onRotateCookies
            )
            SettingsActionCard(
                position = SegmentedPosition.MIDDLE,
                icon = Icons.Rounded.SwitchAccount,
                title = "Сменить аккаунт",
                subtitle = "Переключиться на другой аккаунт Google",
                onClick = onSwitchAccount
            )
            SettingsActionCard(
                position = SegmentedPosition.LAST,
                icon = Icons.AutoMirrored.Rounded.Logout,
                title = "Выйти из аккаунта",
                subtitle = "Удалить сохранённые куки с устройства",
                tint = MaterialTheme.colorScheme.error,
                onClick = { showSignOutDialog = true }
            )
        }
    }
}

@Composable
private fun UsageLimitsSubPage(
    hasProSubscription: Boolean,
    usageStats: UsageStats,
    onResetToday: () -> Unit
) {
    val totalLimit = if (hasProSubscription) 500 else 50
    val proLimit = if (hasProSubscription) 100 else 5
    val imageLimit = if (hasProSubscription) 100 else 10
    val researchLimit = if (hasProSubscription) 20 else 3
    val canvasLimit = if (hasProSubscription) 150 else 15

    SettingsScrollColumn {
        SettingsGroup(title = "Тариф и сброс") {
            SegmentedCard(position = SegmentedPosition.SINGLE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PastelCircleBadge(
                        icon = Icons.Rounded.DataUsage,
                        bgColor = PastelBadges.UsageBg,
                        fgColor = PastelBadges.UsageFg
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (hasProSubscription) "План Gemini Pro" else "План Gemini Free",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Сброс суточных лимитов в 00:00",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = if (hasProSubscription) "Pro" else "Free",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        SettingsGroup(title = "Дневные квоты") {
            UsageQuotaRow(
                position = SegmentedPosition.FIRST,
                label = "Всего запросов за день",
                used = usageStats.totalMessagesToday,
                limit = totalLimit
            )
            UsageQuotaRow(
                position = SegmentedPosition.MIDDLE,
                label = "Модели Pro / Thinking",
                used = usageStats.proMessagesToday,
                limit = proLimit
            )
            UsageQuotaRow(
                position = SegmentedPosition.MIDDLE,
                label = "Генерация изображений",
                used = usageStats.imageGenToday,
                limit = imageLimit
            )
            UsageQuotaRow(
                position = SegmentedPosition.MIDDLE,
                label = "Deep Research",
                used = usageStats.deepResearchToday,
                limit = researchLimit
            )
            UsageQuotaRow(
                position = SegmentedPosition.LAST,
                label = "Canvas",
                used = usageStats.canvasToday,
                limit = canvasLimit
            )
        }

        SettingsGroup(title = "Общая статистика") {
            SegmentedCard(position = SegmentedPosition.FIRST) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Всего запросов за всё время",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Локальный подсчёт отправленных сообщений",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = usageStats.totalMessagesAllTime.toString(),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            SettingsActionCard(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.Refresh,
                title = "Сбросить локальный счётчик за сегодня",
                subtitle = "Обнулит дневную статистику на этом устройстве",
                onClick = onResetToday
            )
        }
    }
}

@Composable
private fun UsageQuotaRow(
    position: SegmentedPosition,
    label: String,
    used: Int,
    limit: Int
) {
    val safeLimit = limit.coerceAtLeast(1)
    val rawRatio = (used.toFloat() / safeLimit.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawRatio,
        animationSpec = expressiveSpatialSpring(),
        label = "quota_progress_$label"
    )
    val percent = (rawRatio * 100f).toInt()
    val barColor = when {
        rawRatio >= 0.9f -> MaterialTheme.colorScheme.error
        rawRatio >= 0.7f -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    SegmentedCard(position = position) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "$used / $limit ($percent%)",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = barColor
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
                strokeCap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun PersonalizationSubPage(
    settings: AppSettings,
    onTogglePersonalization: (Boolean) -> Unit,
    onSaveInstructions: (String) -> Unit
) {
    var draftInstructions by remember(settings.customInstructions) {
        mutableStateOf(settings.customInstructions)
    }
    var savedBannerVisible by remember { mutableStateOf(false) }

    SettingsScrollColumn {
        SettingsGroup(title = "Персонализация") {
            SettingsToggleCard(
                position = SegmentedPosition.SINGLE,
                title = "Персонализировать ответы",
                subtitle = "Учитывать ваши постоянные инструкции и стиль в новых чатах",
                checked = settings.personalizationEnabled,
                onCheckedChange = onTogglePersonalization
            )
        }

        SettingsGroup(title = "Пользовательские инструкции и память") {
            SegmentedCard(position = SegmentedPosition.SINGLE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Расскажите Gemini о себе, предпочитаемом формате ответов или ограничениях.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = draftInstructions,
                        onValueChange = {
                            draftInstructions = it
                            savedBannerVisible = false
                        },
                        placeholder = { Text("Например: отвечай кратко, на русском языке, с примерами кода...") },
                        shape = RoundedCornerShape(18.dp),
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AnimatedVisibility(
                            visible = savedBannerVisible,
                            enter = fadeIn(expressiveEffectsSpring()),
                            exit = fadeOut(expressiveEffectsSpring())
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Сохранено",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Button(
                            onClick = {
                                onSaveInstructions(draftInstructions.trim())
                                savedBannerVisible = true
                            },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("Сохранить")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSubPage(
    settings: AppSettings,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAmoledBlackChange: (Boolean) -> Unit,
    onEnhancedAnimationsChange: (Boolean) -> Unit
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
                position = SegmentedPosition.LAST,
                title = "Плавные расширенные анимации",
                subtitle = "Пружинная физика Material 3 Expressive",
                checked = settings.enhancedAnimations,
                onCheckedChange = onEnhancedAnimationsChange
            )
        }
    }
}

@Composable
private fun GemsSubPage(
    builtInGems: List<GemBot>,
    customGems: List<GemBot>,
    activeGemId: String?,
    onSelectGem: (String?) -> Unit,
    onAddGem: (String, String, String) -> Unit,
    onDeleteGem: (String) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    if (showCreateDialog) {
        CreateGemDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, desc, instructions ->
                onAddGem(name, desc, instructions)
                showCreateDialog = false
            }
        )
    }

    SettingsScrollColumn {
        SettingsGroup(title = "Активный режим") {
            GemSelectionCard(
                position = SegmentedPosition.SINGLE,
                title = "Без Gem-бота (обычный Gemini)",
                subtitle = "Стандартный ассистент без системной роли",
                selected = activeGemId == null,
                onClick = { onSelectGem(null) }
            )
        }

        if (builtInGems.isNotEmpty()) {
            SettingsGroup(title = "Встроенные Gem-боты") {
                builtInGems.forEachIndexed { index, gem ->
                    GemSelectionCard(
                        position = positionForIndex(index, builtInGems.size),
                        title = gem.name,
                        subtitle = gem.description.ifBlank { gem.instructions },
                        selected = activeGemId == gem.id,
                        onClick = { onSelectGem(gem.id) }
                    )
                }
            }
        }

        SettingsGroup(title = "Пользовательские Gem-боты") {
            if (customGems.isEmpty()) {
                SegmentedCard(position = SegmentedPosition.FIRST) {
                    Text(
                        text = "У вас пока нет собственных Gem-ботов. Создайте бота со своими правилами и ролью.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            } else {
                customGems.forEachIndexed { index, gem ->
                    val pos = if (index == 0) SegmentedPosition.FIRST else SegmentedPosition.MIDDLE
                    GemSelectionCard(
                        position = pos,
                        title = gem.name,
                        subtitle = gem.description.ifBlank { gem.instructions },
                        selected = activeGemId == gem.id,
                        onClick = { onSelectGem(gem.id) },
                        onDelete = { onDeleteGem(gem.id) }
                    )
                }
            }
            SettingsActionCard(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.Add,
                title = "Создать Gem-бота",
                subtitle = "Задать название, описание и системные инструкции",
                onClick = { showCreateDialog = true }
            )
        }
    }
}

@Composable
private fun GemSelectionCard(
    position: SegmentedPosition,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    SegmentedCard(
        position = position,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Удалить Gem-бота",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateGemDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    val canSubmit = name.trim().isNotEmpty() && instructions.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый Gem-бот") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Краткое описание") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Инструкции для бота") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSubmit,
                onClick = {
                    onCreate(name.trim(), description.trim(), instructions.trim())
                }
            ) {
                Text("Создать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}

@Composable
private fun TasksReasoningSubPage(
    hasProSubscription: Boolean,
    settings: AppSettings,
    onShowThoughtsChange: (Boolean) -> Unit,
    onDefaultThinkingLevelChange: (Int?) -> Unit
) {
    val thinkingOptions = listOf<Pair<Int?, String>>(
        null to "Авто",
        1 to "Низкий",
        4 to "Средний",
        2 to "Высокий"
    )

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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Уровень мышления по умолчанию",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        thinkingOptions.forEachIndexed { index, (levelCode, label) ->
                            SegmentedButton(
                                selected = settings.defaultThinkingLevel == levelCode,
                                onClick = { onDefaultThinkingLevelChange(levelCode) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = thinkingOptions.size
                                )
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        SettingsGroup(title = "Режим задач (Pro)") {
            SegmentedCard(position = SegmentedPosition.SINGLE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PastelCircleBadge(
                        icon = Icons.Rounded.TaskAlt,
                        bgColor = PastelBadges.TasksBg,
                        fgColor = PastelBadges.TasksFg
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasProSubscription) "Режим задач доступен" else "Требуется подписка Gemini Pro",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (hasProSubscription) {
                                "Переключатель «Чат / Задача» отображается над полем ввода"
                            } else {
                                "Войдите в аккаунт с подпиской Pro для многошаговых задач"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceAssistantSubPage(
    settings: AppSettings,
    onVoiceLanguageChange: (String) -> Unit,
    onVoiceAutoSendChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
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
                        text = "Язык распознавания речи",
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
private fun NotificationsSubPage(
    settings: AppSettings,
    onNotificationsChange: (Boolean) -> Unit,
    onLimitResetNotifyChange: (Boolean) -> Unit
) {
    SettingsScrollColumn {
        SettingsGroup(title = "Оповещения") {
            SettingsToggleCard(
                position = SegmentedPosition.FIRST,
                title = "Уведомления о завершении ответа",
                subtitle = "Сообщать, когда длинная генерация готова в фоне",
                checked = settings.notificationsEnabled,
                onCheckedChange = onNotificationsChange
            )
            SettingsToggleCard(
                position = SegmentedPosition.LAST,
                title = "Напоминание о сбросе лимитов",
                subtitle = "Уведомлять о возобновлении суточной квоты",
                checked = settings.notifyOnLimitReset,
                onCheckedChange = onLimitResetNotifyChange
            )
        }
    }
}

@Composable
private fun MediaBrowserSubPage(
    settings: AppSettings,
    onMediaHighQualityChange: (Boolean) -> Unit,
    onAutoLoadImagesChange: (Boolean) -> Unit,
    onExternalBrowserChange: (Boolean) -> Unit,
    onNotebookSyncChange: (Boolean) -> Unit,
    onDeviceControlChange: (Boolean) -> Unit
) {
    SettingsScrollColumn {
        SettingsGroup(title = "Мультимедиа и браузер") {
            SettingsToggleCard(
                position = SegmentedPosition.FIRST,
                title = "Высокое качество изображений",
                subtitle = "Загружать сгенерированные изображения без сжатия",
                checked = settings.mediaHighQuality,
                onCheckedChange = onMediaHighQualityChange
            )
            SettingsToggleCard(
                position = SegmentedPosition.MIDDLE,
                title = "Автозагрузка картинок",
                subtitle = "Сразу отображать изображения в ответах",
                checked = settings.autoLoadImages,
                onCheckedChange = onAutoLoadImagesChange
            )
            SettingsToggleCard(
                position = SegmentedPosition.LAST,
                title = "Открывать ссылки в системном браузере",
                subtitle = "Использовать внешний браузер вместо встроенного окна",
                checked = settings.openLinksInExternalBrowser,
                onCheckedChange = onExternalBrowserChange
            )
        }

        SettingsGroup(title = "Интеграции и устройства") {
            SettingsToggleCard(
                position = SegmentedPosition.FIRST,
                title = "Синхронизация Gemini Notebook",
                subtitle = "Автоматически связывать заметки и документы сессии",
                checked = settings.notebookAutoSync,
                onCheckedChange = onNotebookSyncChange
            )
            SettingsToggleCard(
                position = SegmentedPosition.LAST,
                title = "Управление устройствами",
                subtitle = "Разрешить команды управления системными функциями",
                checked = settings.deviceControlEnabled,
                onCheckedChange = onDeviceControlChange
            )
        }
    }
}

@Composable
private fun HistorySubPage(
    settings: AppSettings,
    savedChatsCount: Int,
    onSaveHistoryChange: (Boolean) -> Unit,
    onDefaultTempChatChange: (Boolean) -> Unit,
    onClearAllChats: () -> Unit
) {
    var showClearDialog by remember { mutableStateOf(false) }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Удалить все локальные чаты?") },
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

    SettingsScrollColumn {
        SettingsGroup(title = "Поведение истории") {
            SettingsToggleCard(
                position = SegmentedPosition.FIRST,
                title = "Сохранять историю чатов",
                subtitle = "Локальное хранение диалогов на устройстве",
                checked = settings.saveHistory,
                onCheckedChange = onSaveHistoryChange
            )
            SettingsToggleCard(
                position = SegmentedPosition.LAST,
                title = "Открывать временный чат по умолчанию",
                subtitle = "Новые сессии запускаются без сохранения в истории",
                checked = settings.defaultTemporaryChat,
                onCheckedChange = onDefaultTempChatChange
            )
        }

        SettingsGroup(title = "Хранилище") {
            SegmentedCard(position = SegmentedPosition.FIRST) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Сохранённых чатов",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = savedChatsCount.toString(),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            SettingsActionCard(
                position = SegmentedPosition.LAST,
                icon = Icons.Rounded.DeleteOutline,
                title = "Удалить все локальные чаты",
                subtitle = "Очистить локальную историю переписок",
                tint = MaterialTheme.colorScheme.error,
                onClick = { showClearDialog = true }
            )
        }
    }
}

@Composable
private fun MemoryImportSubPage(
    onExportJson: () -> String,
    onImportJson: (String) -> Boolean
) {
    val clipboardManager = LocalClipboardManager.current
    var showImportDialog by remember { mutableStateOf(false) }
    var importInput by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Импорт из JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Вставьте ранее скопированный JSON резервной копии памяти и чатов.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = importInput,
                        onValueChange = { importInput = it },
                        placeholder = { Text("{\"customInstructions\": ...}") },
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
        SettingsGroup(title = "Резервное копирование") {
            SettingsActionCard(
                position = SegmentedPosition.FIRST,
                icon = Icons.Rounded.ContentCopy,
                title = "Скопировать резервную копию (JSON)",
                subtitle = "Экспортирует инструкции, Gem-ботов и чаты в буфер обмена",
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
                title = "Импортировать память (JSON)",
                subtitle = "Восстановить инструкции, Gem-ботов и историю из JSON",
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
    }
}

@Composable
private fun PrivacyNetworkSubPage(
    settings: AppSettings,
    debugEntryCount: Int,
    onAutoRotateChange: (Boolean) -> Unit,
    onContactsAccessChange: (Boolean) -> Unit,
    onOpenNetworkLog: () -> Unit
) {
    SettingsScrollColumn {
        SettingsGroup(title = "Сессия и разрешения") {
            SettingsToggleCard(
                position = SegmentedPosition.FIRST,
                title = "Автообновление кук сессии",
                subtitle = "Периодически продлевать авторизацию каждые 10 минут",
                checked = settings.autoRotateCookies,
                onCheckedChange = onAutoRotateChange
            )
            SettingsToggleCard(
                position = SegmentedPosition.LAST,
                title = "Доступ к контактам устройств",
                subtitle = "Использовать имена контактов для персонализации запросов",
                checked = settings.contactsAccessEnabled,
                onCheckedChange = onContactsAccessChange
            )
        }

        SettingsGroup(title = "Диагностика сети") {
            SettingsActionCard(
                position = SegmentedPosition.SINGLE,
                icon = Icons.Rounded.BugReport,
                title = "Открыть сетевой лог",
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
    }
}

@Composable
private fun AboutSubPage(
    modelsCount: Int,
    chatsCount: Int,
    debugEntryCount: Int
) {
    SettingsScrollColumn {
        SettingsGroup(title = null) {
            SegmentedCard(position = SegmentedPosition.SINGLE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = PastelBadges.AboutBg,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = PastelBadges.AboutFg,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Nimbus",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Нативный клиент Gemini без WebView-настроек",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        SettingsGroup(title = "Сведения") {
            InfoRowCard(
                position = SegmentedPosition.FIRST,
                label = "Версия приложения",
                value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            )
            InfoRowCard(
                position = SegmentedPosition.MIDDLE,
                label = "Доступных моделей",
                value = modelsCount.toString()
            )
            InfoRowCard(
                position = SegmentedPosition.MIDDLE,
                label = "Локальных чатов",
                value = chatsCount.toString()
            )
            InfoRowCard(
                position = SegmentedPosition.LAST,
                label = "Событий в сетевом логе",
                value = debugEntryCount.toString()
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
private fun SettingsGroup(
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
    SegmentedCard(position = position, onClick = onClick) {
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
private fun SettingsToggleCard(
    position: SegmentedPosition,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    SegmentedCard(
        position = position,
        enabled = enabled,
        onClick = { onCheckedChange(!checked) }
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
                onCheckedChange = onCheckedChange,
                thumbContent = {
                    Icon(
                        imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize)
                    )
                }
            )
        }
    }
}

private fun positionForIndex(index: Int, count: Int): SegmentedPosition = when {
    count <= 1 -> SegmentedPosition.SINGLE
    index == 0 -> SegmentedPosition.FIRST
    index == count - 1 -> SegmentedPosition.LAST
    else -> SegmentedPosition.MIDDLE
}
