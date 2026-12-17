package app.altsquad.gemini.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.altsquad.gemini.data.AppSettings
import app.altsquad.gemini.data.LocalChatStore
import app.altsquad.gemini.ui.theme.GeminiTheme
import app.altsquad.gemini.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object AssistantConstants {
    const val EXTRA_START_ASSISTANT = "app.altsquad.gemini.START_ASSISTANT"
}

class GeminiVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }
}

class GeminiVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return GeminiVoiceInteractionSession(this)
    }
}

private class SessionComposeOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val viewModelStore: ViewModelStore = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    fun onCreate() {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun onResume() {
        if (lifecycleRegistry.currentState < Lifecycle.State.STARTED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }
        if (lifecycleRegistry.currentState < Lifecycle.State.RESUMED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
    }

    fun onPause() {
        if (lifecycleRegistry.currentState == Lifecycle.State.RESUMED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        if (lifecycleRegistry.currentState == Lifecycle.State.STARTED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        viewModelStore.clear()
    }
}

class GeminiVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    private val composeOwner = SessionComposeOwner()
    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var showTrigger by mutableIntStateOf(0)
    private var screenshotVersion by mutableIntStateOf(0)
    private var cachedSettings by mutableStateOf(AppSettings())

    override fun onCreate() {
        super.onCreate()
        composeOwner.onCreate()
        refreshSettingsAsync()
    }

    private fun refreshSettingsAsync() {
        sessionScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { LocalChatStore(context.applicationContext).loadSettings() }.getOrNull()
            }
            if (loaded != null) {
                cachedSettings = loaded
            }
        }
    }

    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        window?.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            win.setWindowAnimations(0)
            win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            win.addFlags(
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            )
            @Suppress("DEPRECATION")
            win.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            win.navigationBarColor = Color.TRANSPARENT
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            WindowCompat.setDecorFitsSystemWindows(win, false)
            win.decorView.setViewTreeLifecycleOwner(composeOwner)
            win.decorView.setViewTreeSavedStateRegistryOwner(composeOwner)
            win.decorView.setViewTreeViewModelStoreOwner(composeOwner)
        }
    }

    override fun onCreateContentView(): View {
        return ComposeView(context).apply {
            // Keep Compose warm across hide/show cycles so re-opening has zero cold-start jank
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(composeOwner))
            setViewTreeLifecycleOwner(composeOwner)
            setViewTreeSavedStateRegistryOwner(composeOwner)
            setViewTreeViewModelStoreOwner(composeOwner)
            setContent {
                val settings = cachedSettings
                GeminiTheme(
                    themeMode = ThemeMode.fromString(settings.themeMode),
                    useDynamicColor = settings.useDynamicColor,
                    amoledBlack = settings.amoledBlack
                ) {
                    AssistantOverlayContent(
                        showTrigger = showTrigger,
                        screenshotVersion = screenshotVersion,
                        voiceLanguage = settings.voiceLanguage,
                        useImePadding = false,
                        initialPersonalAi = settings.personalIntelligenceEnabled,
                        onDismiss = { hide() },
                        onLaunchMain = { prompt, toolMode, action, attachScreenshot ->
                            launchMainFromAssistant(context, prompt, toolMode, action, attachScreenshot)
                            hide()
                        }
                    )
                }
            }
        }
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        if (screenshot == null) return
        val safeBitmap = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                screenshot.config == Bitmap.Config.HARDWARE
            ) {
                screenshot.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                screenshot
            }
        }.getOrNull() ?: return

        AssistantOverlayHolder.pendingScreenshot = safeBitmap
        screenshotVersion += 1

        sessionScope.launch(Dispatchers.IO) {
            runCatching {
                val outDir = File(context.applicationContext.cacheDir, "assistant_shots").apply { mkdirs() }
                val outFile = File(outDir, "latest_screen.jpg")
                FileOutputStream(outFile).use { out ->
                    safeBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                AssistantOverlayHolder.pendingScreenshotPath = outFile.absolutePath
            }
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        // Never block UI thread on disk I/O during reveal
        refreshSettingsAsync()
        composeOwner.onResume()
        showTrigger += 1
    }

    override fun onHide() {
        super.onHide()
        composeOwner.onPause()
    }

    override fun onDestroy() {
        sessionScope.cancel()
        composeOwner.onDestroy()
        super.onDestroy()
    }
}

class GeminiRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        runCatching {
            listener?.readyForSpeech(Bundle.EMPTY)
            listener?.error(SpeechRecognizer.ERROR_NO_MATCH)
        }
    }

    override fun onStopListening(listener: Callback?) {
        runCatching {
            listener?.endOfSpeech()
        }
    }

    override fun onCancel(listener: Callback?) = Unit
}
