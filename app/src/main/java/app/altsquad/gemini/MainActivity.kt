package app.altsquad.gemini

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import app.altsquad.gemini.data.NetworkDebugLog
import app.altsquad.gemini.ui.screens.AuthWebViewScreen
import app.altsquad.gemini.ui.screens.ChatScreen
import app.altsquad.gemini.ui.screens.DebugLogScreen
import app.altsquad.gemini.ui.screens.SettingsScreen
import app.altsquad.gemini.ui.theme.GeminiTheme
import app.altsquad.gemini.ui.theme.ThemeMode
import app.altsquad.gemini.ui.theme.expressiveEffectsSpring
import app.altsquad.gemini.viewmodel.AppScreen
import app.altsquad.gemini.viewmodel.GeminiViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: GeminiViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsState()
            val debugEntries by NetworkDebugLog.entries.collectAsState()

            val canHandleBack = when (uiState.screen) {
                AppScreen.SETTINGS, AppScreen.DEBUG -> true
                AppScreen.AUTH -> uiState.canNavigateBackFromAuth
                AppScreen.CHAT -> false
            }

            BackHandler(enabled = canHandleBack) {
                viewModel.navigateBack()
            }

            GeminiTheme(
                themeMode = ThemeMode.fromString(uiState.settings.themeMode),
                useDynamicColor = uiState.settings.useDynamicColor,
                amoledBlack = uiState.settings.amoledBlack
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AnimatedContent(
                        targetState = uiState.screen,
                        transitionSpec = {
                            fadeIn(expressiveEffectsSpring())
                                .togetherWith(fadeOut(expressiveEffectsSpring()))
                        },
                        label = "main_screen_transition"
                    ) { screen ->
                        when (screen) {
                            AppScreen.AUTH -> {
                                AuthWebViewScreen(
                                    canNavigateBack = uiState.canNavigateBackFromAuth,
                                    onNavigateBack = viewModel::navigateBack,
                                    onCookiesCaptured = viewModel::onCookiesCaptured,
                                    onImportRawCookies = viewModel::importRawCookies
                                )
                            }

                            AppScreen.CHAT -> {
                                ChatScreen(
                                    uiState = uiState,
                                    cookieHeaderProvider = viewModel::getCookieHeader,
                                    onCreateNewChat = viewModel::createNewChat,
                                    onSelectChat = viewModel::selectChat,
                                    onDeleteChat = viewModel::deleteChat,
                                    onSyncChats = viewModel::syncChats,
                                    onSelectModel = viewModel::selectModel,
                                    onSetTaskMode = viewModel::setTaskMode,
                                    onToggleTemporaryChat = viewModel::toggleTemporaryChat,
                                    onSetToolMode = viewModel::setToolMode,
                                    onSetThinkingLevel = viewModel::setThinkingLevel,
                                    onAddAttachments = viewModel::addAttachments,
                                    onRemoveAttachment = viewModel::removeAttachment,
                                    onSendMessage = viewModel::sendMessage,
                                    onStopGeneration = viewModel::stopGeneration,
                                    onRegenerateLast = viewModel::regenerateLast,
                                    onOpenSettings = { viewModel.navigateTo(AppScreen.SETTINGS) },
                                    onOpenDebugLog = { viewModel.navigateTo(AppScreen.DEBUG) },
                                    onSnackbarShown = viewModel::clearSnackbar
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
}
