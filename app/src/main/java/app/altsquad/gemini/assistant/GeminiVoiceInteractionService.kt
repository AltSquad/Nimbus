package app.altsquad.gemini.assistant

import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.view.ContextThemeWrapper
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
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
    const val EXTRA_SILENT_ASSIST_REFRESH = "app.altsquad.gemini.SILENT_ASSIST_REFRESH"
}

class GeminiVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: GeminiVoiceInteractionService? = null
            private set

        @Volatile
        private var lastSilentRefreshMs: Long = 0L

        fun requestSilentAssistRefresh(force: Boolean = false): Boolean {
            val svc = instance ?: return false
            val now = System.currentTimeMillis()
            if (!force && (now - lastSilentRefreshMs) < 1400L) return false
            lastSilentRefreshMs = now
            return runCatching {
                val args = Bundle().apply {
                    putBoolean(AssistantConstants.EXTRA_SILENT_ASSIST_REFRESH, true)
                }
                svc.showSession(args, VoiceInteractionSession.SHOW_WITH_ASSIST)
                true
            }.getOrDefault(false)
        }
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
        if (lifecycleRegistry.currentState == Lifecycle.State.INITIALIZED) {
            runCatching {
                savedStateController.performAttach()
                savedStateController.performRestore(null)
            }
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }
    }

    fun onResume() {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        if (lifecycleRegistry.currentState == Lifecycle.State.INITIALIZED) {
            onCreate()
        }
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
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED &&
            lifecycleRegistry.currentState != Lifecycle.State.INITIALIZED
        ) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        viewModelStore.clear()
    }
}

class GeminiVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    private val composeOwner = SessionComposeOwner()
    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var showTrigger by mutableIntStateOf(0)
    private var screenshotVersion by mutableIntStateOf(0)
    @Volatile
    private var minimizedTouchRect: Rect? = null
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

    override fun onBackPressed() {
        if (minimizedTouchRect != null) {
            // Keep the floating 3D star alive on Back gesture; user drags it onto the X target to dismiss
            return
        }
        super.onBackPressed()
    }

    override fun onCloseSystemDialogs() {
        if (minimizedTouchRect != null) {
            // Keep the floating 3D star alive when exiting apps via Home/Recents swipe
            return
        }
        super.onCloseSystemDialogs()
    }

    private fun updateMinimizedWindowFocusability(isMinimized: Boolean) {
        val win = window?.window ?: return
        runCatching {
            if (isMinimized) {
                win.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            } else {
                win.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            }
        }
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val rect = minimizedTouchRect
        if (rect != null && !rect.isEmpty) {
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
            outInsets.touchableRegion.set(rect)
        } else {
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME
        }
    }

    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        if (args?.getBoolean(AssistantConstants.EXTRA_SILENT_ASSIST_REFRESH, false) == true &&
            minimizedTouchRect != null
        ) {
            return
        }
        window?.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            win.setWindowAnimations(0)
            // Never set FLAG_LAYOUT_NO_LIMITS: it blocks live WindowInsets.Type.ime() dispatch
            @Suppress("DEPRECATION")
            win.clearFlags(
                WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION or
                    WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
            )
            win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            win.setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                win.attributes = win.attributes.apply {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                win.attributes = win.attributes.apply {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            win.decorView.setBackgroundColor(Color.TRANSPARENT)
            @Suppress("DEPRECATION")
            win.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            win.navigationBarColor = Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                win.isNavigationBarContrastEnforced = false
                win.isStatusBarContrastEnforced = false
            }
            enforceNoSoftInputPan(win)
            WindowCompat.setDecorFitsSystemWindows(win, false)
            attachViewTreeOwners()
        }
    }

    private fun enforceNoSoftInputPan(win: android.view.Window) {
        val mode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
        runCatching { win.setSoftInputMode(mode) }
        runCatching {
            val attrs = win.attributes
            if (attrs != null && attrs.softInputMode != mode) {
                attrs.softInputMode = mode
                win.attributes = attrs
            }
        }
    }

    private fun attachViewTreeOwners() {
        val win = window?.window ?: return
        val decor = win.decorView
        decor.setViewTreeLifecycleOwner(composeOwner)
        decor.setViewTreeSavedStateRegistryOwner(composeOwner)
        decor.setViewTreeViewModelStoreOwner(composeOwner)
        decor.findViewById<View>(android.R.id.content)?.let { contentRoot ->
            contentRoot.setViewTreeLifecycleOwner(composeOwner)
            contentRoot.setViewTreeSavedStateRegistryOwner(composeOwner)
            contentRoot.setViewTreeViewModelStoreOwner(composeOwner)
        }
    }

    override fun onCreateContentView(): View {
        // Attach ViewTree owners to decorView + android.R.id.content BEFORE ComposeView attaches
        attachViewTreeOwners()
        val themedContext = ContextThemeWrapper(context, app.altsquad.gemini.R.style.Theme_Nimbus_Overlay)
        return ComposeView(themedContext).apply {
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
                        ttsVoiceName = settings.ttsVoiceName,
                        liveVoiceName = settings.liveVoiceName,
                        initialPersonalAi = settings.personalIntelligenceEnabled,
                        initialShizukuAi = settings.shizukuAiEnabled,
                        mapsEnabled = settings.mapsEnabled,
                        applyImePadding = true,
                        onMinimizedTouchBoundsChanged = { rect ->
                            val wasMinimized = minimizedTouchRect != null
                            minimizedTouchRect = rect
                            val nowMinimized = rect != null
                            if (wasMinimized != nowMinimized) {
                                updateMinimizedWindowFocusability(nowMinimized)
                            }
                            window?.window?.decorView?.requestApplyInsets()
                        },
                        onDismiss = { hide() },
                        onLaunchMain = { prompt, toolMode, action, attachScreenshot, cid, title ->
                            val mainIntent = buildMainAssistantIntent(
                                context = context,
                                prompt = prompt,
                                toolMode = toolMode,
                                action = action,
                                attachScreenshot = attachScreenshot,
                                conversationCid = cid,
                                conversationTitle = title
                            )
                            val started = runCatching {
                                startAssistantActivity(mainIntent)
                                true
                            }.getOrDefault(false)
                            if (!started) {
                                runCatching { context.startActivity(mainIntent) }
                            }
                            hide()
                        }
                    )
                }
            }
        }
    }

    override fun onHandleAssist(state: AssistState) {
        super.onHandleAssist(state)
        val structure = state.assistStructure
        val content = state.assistContent
        sessionScope.launch(Dispatchers.Default) {
            runCatching {
                AssistContextStore.updateFromAssist(context.applicationContext, structure, content)
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onHandleAssist(data: Bundle?, structure: AssistStructure?, content: AssistContent?) {
        super.onHandleAssist(data, structure, content)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            sessionScope.launch(Dispatchers.Default) {
                runCatching {
                    AssistContextStore.updateFromAssist(context.applicationContext, structure, content)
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
        if (args?.getBoolean(AssistantConstants.EXTRA_SILENT_ASSIST_REFRESH, false) == true &&
            minimizedTouchRect != null
        ) {
            return
        }
        minimizedTouchRect = null
        updateMinimizedWindowFocusability(false)
        refreshSettingsAsync()
        composeOwner.onResume()
        window?.window?.let { win ->
            enforceNoSoftInputPan(win)
            WindowCompat.setDecorFitsSystemWindows(win, false)
            win.decorView.post {
                enforceNoSoftInputPan(win)
                ViewCompat.requestApplyInsets(win.decorView)
            }
            ViewCompat.requestApplyInsets(win.decorView)
        }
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
