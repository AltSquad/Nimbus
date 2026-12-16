package app.altsquad.gemini.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.altsquad.gemini.network.DiscoveredModel
import app.altsquad.gemini.network.GeminiWebClient
import app.altsquad.gemini.ui.theme.expressiveEffectsSpring
import app.altsquad.gemini.ui.theme.expressiveSpatialSpring
import app.altsquad.gemini.voice.VoiceInputController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class LiveVoicePhase(val label: String) {
    LISTENING("Слушаю"),
    THINKING("Думаю"),
    SPEAKING("Говорю"),
    PAUSED("Пауза")
}

private enum class LiveLanguage(
    val code: String,
    val locale: Locale,
    val tag: String
) {
    RU("RU", Locale("ru", "RU"), "ru-RU"),
    EN("EN", Locale.US, "en-US")
}

@Composable
fun LiveVoiceScreen(
    webClient: GeminiWebClient,
    selectedModel: DiscoveredModel?,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val voiceController = remember(context) { VoiceInputController(context) }
    val partialText by voiceController.partialText.collectAsState()
    val rmsLevel by voiceController.rmsLevel.collectAsState()

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    var selectedLanguage by remember {
        mutableStateOf(
            if (Locale.getDefault().language.equals("en", ignoreCase = true)) {
                LiveLanguage.EN
            } else {
                LiveLanguage.RU
            }
        )
    }

    var phase by remember { mutableStateOf(LiveVoicePhase.PAUSED) }
    var isMuted by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var isKeyboardOpen by remember { mutableStateOf(false) }
    var typedPrompt by remember { mutableStateOf("") }
    var isTtsReady by remember { mutableStateOf(false) }

    var lastUserText by remember { mutableStateOf("") }
    var assistantText by remember { mutableStateOf("") }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    var conversationCid by remember { mutableStateOf<String?>(null) }
    var conversationRid by remember { mutableStateOf<String?>(null) }
    var conversationRcid by remember { mutableStateOf<String?>(null) }

    var isDisposed by remember { mutableStateOf(false) }
    var generationJob by remember { mutableStateOf<Job?>(null) }
    var restartListeningJob by remember { mutableStateOf<Job?>(null) }
    var activeFinalUtteranceId by remember { mutableStateOf<String?>(null) }
    var ttsInstance by remember { mutableStateOf<TextToSpeech?>(null) }

    val startListeningLoopRef = remember { mutableStateOf<() -> Unit>({}) }

    fun applyTtsLanguage(engine: TextToSpeech?, language: LiveLanguage) {
        val tts = engine ?: return
        val primaryResult = runCatching { tts.setLanguage(language.locale) }
            .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (primaryResult == TextToSpeech.LANG_MISSING_DATA ||
            primaryResult == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            val fallbackLocale = if (language == LiveLanguage.RU) Locale.US else Locale("ru", "RU")
            runCatching { tts.setLanguage(fallbackLocale) }
        }
    }

    fun stopSpeakingInternal() {
        activeFinalUtteranceId = null
        runCatching { ttsInstance?.stop() }
    }

    fun resumeListeningAfterTurn() {
        if (isDisposed) return
        if (!isPaused && !isMuted && !isKeyboardOpen && hasAudioPermission) {
            startListeningLoopRef.value()
        } else {
            phase = LiveVoicePhase.PAUSED
        }
    }

    fun speakResponse(rawText: String) {
        val cleanText = stripMarkdownForSpeech(rawText)
        if (cleanText.isBlank()) {
            resumeListeningAfterTurn()
            return
        }

        val engine = ttsInstance
        if (!isTtsReady || engine == null) {
            phase = LiveVoicePhase.SPEAKING
            restartListeningJob?.cancel()
            restartListeningJob = coroutineScope.launch {
                delay(1800L)
                resumeListeningAfterTurn()
            }
            return
        }

        phase = LiveVoicePhase.SPEAKING
        val chunks = splitSpeechChunks(cleanText)
        if (chunks.isEmpty()) {
            resumeListeningAfterTurn()
            return
        }

        val finalId = "gemini_live_${UUID.randomUUID()}"
        activeFinalUtteranceId = finalId

        chunks.forEachIndexed { index, chunk ->
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val utteranceId = if (index == chunks.lastIndex) finalId else "${finalId}_$index"
            val result = runCatching {
                engine.speak(chunk, queueMode, null, utteranceId)
            }.getOrDefault(TextToSpeech.ERROR)

            if (result == TextToSpeech.ERROR && index == chunks.lastIndex) {
                activeFinalUtteranceId = null
                resumeListeningAfterTurn()
            }
        }
    }

    fun submitVoicePrompt(prompt: String, fromKeyboard: Boolean = false) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty() || isDisposed) return
        if (!fromKeyboard && isPaused) return

        if (fromKeyboard) {
            isPaused = false
            voiceController.stopListening()
        }

        generationJob?.cancel()
        restartListeningJob?.cancel()
        stopSpeakingInternal()

        lastUserText = trimmed
        assistantText = ""
        statusNotice = null
        phase = LiveVoicePhase.THINKING

        generationJob = coroutineScope.launch {
            var latestText = ""
            try {
                webClient.streamGenerate(
                    prompt = trimmed,
                    cid = conversationCid,
                    rid = conversationRid,
                    rcid = conversationRcid,
                    model = selectedModel
                ).collect { chunk ->
                    chunk.cid?.let { conversationCid = it }
                    chunk.rid?.let { conversationRid = it }
                    chunk.rcid?.let { conversationRcid = it }
                    if (chunk.text.isNotBlank()) {
                        latestText = chunk.text
                        assistantText = stripMarkdownForDisplay(chunk.text)
                    }
                }

                if (isDisposed || isPaused) return@launch

                if (latestText.isBlank()) {
                    statusNotice = "Ответ не получен"
                    if (!isMuted && !isKeyboardOpen && hasAudioPermission) {
                        restartListeningJob?.cancel()
                        restartListeningJob = coroutineScope.launch {
                            delay(900L)
                            resumeListeningAfterTurn()
                        }
                    } else {
                        phase = LiveVoicePhase.PAUSED
                    }
                } else {
                    speakResponse(latestText)
                }
            } catch (_: CancellationException) {
                // Generation intentionally cancelled by barge-in, pause, or close.
            } catch (e: Exception) {
                if (isDisposed) return@launch
                statusNotice = e.message?.takeIf { it.isNotBlank() } ?: "Ошибка соединения с Gemini"
                phase = LiveVoicePhase.PAUSED
                isPaused = true
            }
        }
    }

    fun beginListening() {
        if (isDisposed || !hasAudioPermission || isPaused || isMuted || isKeyboardOpen) {
            if (!isDisposed && phase != LiveVoicePhase.SPEAKING && phase != LiveVoicePhase.THINKING) {
                phase = LiveVoicePhase.PAUSED
            }
            return
        }

        restartListeningJob?.cancel()
        stopSpeakingInternal()
        statusNotice = null
        phase = LiveVoicePhase.LISTENING

        voiceController.startListening(
            languageTag = selectedLanguage.tag,
            onFinalResult = { spoken ->
                if (!isDisposed && !isPaused) {
                    submitVoicePrompt(spoken, fromKeyboard = false)
                }
            },
            onError = { errorMessage ->
                if (isDisposed || isPaused || isMuted || isKeyboardOpen) return@startListening
                val isTransient = errorMessage == "Речь не распознана" ||
                    errorMessage == "Время ожидания речи истекло" ||
                    errorMessage == "Распознавание речи занято"
                if (isTransient) {
                    restartListeningJob?.cancel()
                    restartListeningJob = coroutineScope.launch {
                        delay(450L)
                        if (!isDisposed && !isPaused && !isMuted && !isKeyboardOpen &&
                            phase == LiveVoicePhase.LISTENING
                        ) {
                            beginListening()
                        }
                    }
                } else {
                    statusNotice = errorMessage
                    phase = LiveVoicePhase.PAUSED
                    isPaused = true
                }
            }
        )
    }

    startListeningLoopRef.value = { beginListening() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        if (granted) {
            statusNotice = null
            isPaused = false
            isMuted = false
            if (!isKeyboardOpen) {
                beginListening()
            }
        } else {
            statusNotice = "Нет доступа к микрофону. Можно общаться через клавиатуру ниже."
            phase = LiveVoicePhase.PAUSED
        }
    }

    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (isDisposed) {
                runCatching { engine?.shutdown() }
                return@TextToSpeech
            }
            if (status == TextToSpeech.SUCCESS) {
                val tts = engine ?: return@TextToSpeech
                applyTtsLanguage(tts, selectedLanguage)
                tts.setSpeechRate(1.04f)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId != null && utteranceId == activeFinalUtteranceId) {
                            activeFinalUtteranceId = null
                            mainHandler.post {
                                resumeListeningAfterTurn()
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId != null && utteranceId == activeFinalUtteranceId) {
                            activeFinalUtteranceId = null
                            mainHandler.post {
                                resumeListeningAfterTurn()
                            }
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (utteranceId != null && utteranceId == activeFinalUtteranceId) {
                            activeFinalUtteranceId = null
                            mainHandler.post {
                                resumeListeningAfterTurn()
                            }
                        }
                    }
                })
                ttsInstance = tts
                isTtsReady = true
            }
        }

        onDispose {
            isDisposed = true
            generationJob?.cancel()
            restartListeningJob?.cancel()
            activeFinalUtteranceId = null
            voiceController.destroy()
            runCatching {
                ttsInstance?.stop()
                ttsInstance?.shutdown()
            }
            runCatching {
                engine?.stop()
                engine?.shutdown()
            }
            ttsInstance = null
        }
    }

    LaunchedEffect(Unit) {
        if (hasAudioPermission) {
            beginListening()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    BackHandler {
        if (isKeyboardOpen) {
            isKeyboardOpen = false
            if (!isPaused && !isMuted && hasAudioPermission && phase == LiveVoicePhase.PAUSED) {
                beginListening()
            }
        } else {
            onClose()
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val darkBackdrop = Color(0xFF0A0B10)
    val darkSurfacePill = Color(0xFF1A1C26)
    val primaryAccent = colorScheme.primary
    val tertiaryAccent = colorScheme.tertiary
    val secondaryAccent = colorScheme.secondary

    val activeAccent by animateColorAsState(
        targetValue = when (phase) {
            LiveVoicePhase.LISTENING -> primaryAccent
            LiveVoicePhase.THINKING -> tertiaryAccent
            LiveVoicePhase.SPEAKING -> Color(0xFF8AB4F8)
            LiveVoicePhase.PAUSED -> secondaryAccent.copy(alpha = 0.7f)
        },
        animationSpec = expressiveEffectsSpring(),
        label = "live_voice_accent"
    )

    val subtitleScrollState = rememberScrollState()
    LaunchedEffect(partialText, assistantText, lastUserText) {
        subtitleScrollState.animateScrollTo(subtitleScrollState.maxValue)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        darkBackdrop,
                        Color(0xFF0E1019),
                        darkBackdrop
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Gemini Live + model shortName + language chip + status pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gemini Live",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color(0xFFF2F3F8),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = selectedModel?.shortName ?: "Auto",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9EA2B3),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Language toggle chip (RU / EN)
                    Surface(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val nextLang = if (selectedLanguage == LiveLanguage.RU) {
                                LiveLanguage.EN
                            } else {
                                LiveLanguage.RU
                            }
                            selectedLanguage = nextLang
                            applyTtsLanguage(ttsInstance, nextLang)
                            if (phase == LiveVoicePhase.LISTENING && !isPaused && !isMuted && !isKeyboardOpen) {
                                beginListening()
                            }
                        },
                        shape = RoundedCornerShape(50),
                        color = darkSurfacePill
                    ) {
                        Text(
                            text = selectedLanguage.code,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryAccent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }

                    // Status pill
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = darkSurfacePill
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(activeAccent)
                            )
                            AnimatedContent(
                                targetState = phase.label,
                                transitionSpec = {
                                    fadeIn(expressiveEffectsSpring())
                                        .togetherWith(fadeOut(expressiveEffectsSpring()))
                                },
                                label = "live_status_pill"
                            ) { label ->
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFE6E8F0)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Center orb area
            Box(
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (!hasAudioPermission && !isKeyboardOpen) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = "Нужен доступ к микрофону",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFFF2F3F8),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Разрешите запись аудио для голосового общения или нажмите кнопку клавиатуры внизу.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF9EA2B3),
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primaryAccent,
                                contentColor = colorScheme.onPrimary
                            )
                        ) {
                            Text(text = "Разрешить микрофон")
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        AudioReactiveOrb(
                            phase = phase,
                            rmsLevel = rmsLevel,
                            primaryColor = primaryAccent,
                            tertiaryColor = tertiaryAccent,
                            activeAccent = activeAccent,
                            onTap = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                when (phase) {
                                    LiveVoicePhase.SPEAKING, LiveVoicePhase.THINKING -> {
                                        // Barge-in: interrupt Gemini and start listening immediately
                                        generationJob?.cancel()
                                        restartListeningJob?.cancel()
                                        stopSpeakingInternal()
                                        isPaused = false
                                        isMuted = false
                                        if (!isKeyboardOpen && hasAudioPermission) {
                                            beginListening()
                                        } else {
                                            phase = LiveVoicePhase.PAUSED
                                        }
                                    }
                                    LiveVoicePhase.PAUSED -> {
                                        isKeyboardOpen = false
                                        isPaused = false
                                        isMuted = false
                                        statusNotice = null
                                        if (hasAudioPermission) {
                                            beginListening()
                                        } else {
                                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                    LiveVoicePhase.LISTENING -> {
                                        // Force finish speech capture and deliver results early
                                        voiceController.forceFinishAndDeliver()
                                    }
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        val orbHint = when {
                            phase == LiveVoicePhase.SPEAKING -> "Нажмите на сферу, чтобы перебить"
                            phase == LiveVoicePhase.THINKING -> "Нажмите на сферу, чтобы отменить"
                            isKeyboardOpen -> "Введите текст ниже — Gemini ответит голосом"
                            isMuted -> "Микрофон выключен"
                            phase == LiveVoicePhase.PAUSED -> "Нажмите на сферу, чтобы продолжить"
                            else -> "Говорите, я слушаю • Нажмите, чтобы отправить"
                        }

                        Text(
                            text = orbHint,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF8C90A1),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Live subtitle area
            Column(
                modifier = Modifier
                    .weight(0.65f)
                    .fillMaxWidth()
                    .verticalScroll(subtitleScrollState)
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (statusNotice != null) {
                    Text(
                        text = statusNotice.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                val liveUserLine = when {
                    partialText.isNotBlank() -> partialText
                    phase == LiveVoicePhase.THINKING && lastUserText.isNotBlank() -> lastUserText
                    else -> ""
                }

                if (liveUserLine.isNotBlank()) {
                    Text(
                        text = liveUserLine,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFFF2F3F8),
                        textAlign = TextAlign.Center
                    )
                }

                if (assistantText.isNotBlank() && phase != LiveVoicePhase.LISTENING) {
                    if (liveUserLine.isNotBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    Text(
                        text = assistantText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color(0xFFD0D4E4),
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Inline keyboard fallback input bar
            AnimatedVisibility(
                visible = isKeyboardOpen,
                enter = fadeIn(expressiveEffectsSpring()) + expandVertically(expressiveSpatialSpring()),
                exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically(expressiveSpatialSpring())
            ) {
                val canSendTyped = typedPrompt.isNotBlank() && phase != LiveVoicePhase.THINKING
                val sendTyped = {
                    val textToSend = typedPrompt.trim()
                    if (textToSend.isNotEmpty() && phase != LiveVoicePhase.THINKING) {
                        typedPrompt = ""
                        submitVoicePrompt(textToSend, fromKeyboard = true)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = darkSurfacePill,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (typedPrompt.isEmpty()) {
                                Text(
                                    text = "Написать Gemini...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFF7D8296)
                                )
                            }
                            BasicTextField(
                                value = typedPrompt,
                                onValueChange = { typedPrompt = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = Color(0xFFF2F3F8)
                                ),
                                cursorBrush = SolidColor(primaryAccent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { sendTyped() }),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Surface(
                            onClick = {
                                if (canSendTyped) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    sendTyped()
                                }
                            },
                            shape = CircleShape,
                            color = if (canSendTyped) primaryAccent else Color(0xFF282B38),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Отправить",
                                    tint = if (canSendTyped) colorScheme.onPrimary else Color(0xFF7D8296),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Bottom controls: Keyboard, Mute/Unmute, Pause/Resume, End Call
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Keyboard text fallback toggle
                val keyboardContainerColor by animateColorAsState(
                    targetValue = if (isKeyboardOpen) primaryAccent else darkSurfacePill,
                    animationSpec = expressiveEffectsSpring(),
                    label = "keyboard_bg"
                )
                val keyboardIconColor by animateColorAsState(
                    targetValue = if (isKeyboardOpen) colorScheme.onPrimary else Color(0xFFE6E8F0),
                    animationSpec = expressiveEffectsSpring(),
                    label = "keyboard_fg"
                )

                LiveControlButton(
                    containerColor = keyboardContainerColor,
                    contentColor = keyboardIconColor,
                    icon = Icons.Rounded.Keyboard,
                    contentDescription = if (isKeyboardOpen) "Скрыть клавиатуру" else "Ввести текст",
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val nextOpen = !isKeyboardOpen
                        isKeyboardOpen = nextOpen
                        if (nextOpen) {
                            restartListeningJob?.cancel()
                            voiceController.stopListening()
                            if (phase == LiveVoicePhase.LISTENING) {
                                phase = LiveVoicePhase.PAUSED
                            }
                        } else if (!isPaused && !isMuted && hasAudioPermission && phase == LiveVoicePhase.PAUSED) {
                            beginListening()
                        }
                    }
                )

                // Mute / Unmute Mic
                val muteContainerColor by animateColorAsState(
                    targetValue = if (isMuted) Color(0xFF3A2429) else darkSurfacePill,
                    animationSpec = expressiveEffectsSpring(),
                    label = "mute_bg"
                )
                val muteIconColor by animateColorAsState(
                    targetValue = if (isMuted) Color(0xFFFFB4AB) else Color(0xFFE6E8F0),
                    animationSpec = expressiveEffectsSpring(),
                    label = "mute_fg"
                )

                LiveControlButton(
                    containerColor = muteContainerColor,
                    contentColor = muteIconColor,
                    icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = if (isMuted) "Включить микрофон" else "Выключить микрофон",
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (!hasAudioPermission) {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            return@LiveControlButton
                        }
                        val nextMuted = !isMuted
                        isMuted = nextMuted
                        if (nextMuted) {
                            restartListeningJob?.cancel()
                            voiceController.stopListening()
                            if (phase == LiveVoicePhase.LISTENING) {
                                phase = LiveVoicePhase.PAUSED
                            }
                        } else {
                            isKeyboardOpen = false
                            if (!isPaused && phase == LiveVoicePhase.PAUSED) {
                                beginListening()
                            }
                        }
                    }
                )

                // Pause / Resume
                val pauseContainerColor by animateColorAsState(
                    targetValue = if (isPaused) primaryAccent else darkSurfacePill,
                    animationSpec = expressiveEffectsSpring(),
                    label = "pause_bg"
                )
                val pauseIconColor by animateColorAsState(
                    targetValue = if (isPaused) colorScheme.onPrimary else Color(0xFFE6E8F0),
                    animationSpec = expressiveEffectsSpring(),
                    label = "pause_fg"
                )

                LiveControlButton(
                    containerColor = pauseContainerColor,
                    contentColor = pauseIconColor,
                    icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = if (isPaused) "Продолжить" else "Пауза",
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (!hasAudioPermission) {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            return@LiveControlButton
                        }
                        val nextPaused = !isPaused
                        isPaused = nextPaused
                        if (nextPaused) {
                            generationJob?.cancel()
                            restartListeningJob?.cancel()
                            voiceController.stopListening()
                            stopSpeakingInternal()
                            phase = LiveVoicePhase.PAUSED
                        } else {
                            isMuted = false
                            isKeyboardOpen = false
                            statusNotice = null
                            beginListening()
                        }
                    }
                )

                // End Call
                LiveControlButton(
                    containerColor = Color(0xFFD93025),
                    contentColor = Color.White,
                    icon = Icons.Rounded.Close,
                    contentDescription = "Завершить разговор",
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        generationJob?.cancel()
                        restartListeningJob?.cancel()
                        voiceController.stopListening()
                        stopSpeakingInternal()
                        onClose()
                    }
                )
            }
        }
    }
}

@Composable
private fun LiveControlButton(
    containerColor: Color,
    contentColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier.size(58.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun AudioReactiveOrb(
    phase: LiveVoicePhase,
    rmsLevel: Float,
    primaryColor: Color,
    tertiaryColor: Color,
    activeAccent: Color,
    onTap: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "live_orb_motion")

    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_breath"
    )

    val rippleProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_ripple"
    )

    val speechPulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_speech_pulse"
    )

    val targetScale = when (phase) {
        LiveVoicePhase.LISTENING -> 1f + rmsLevel * 0.28f
        LiveVoicePhase.THINKING -> 0.94f + 0.06f * sin(breathPhase)
        LiveVoicePhase.SPEAKING -> 1.04f + speechPulse * 0.14f
        LiveVoicePhase.PAUSED -> 0.86f
    }

    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = expressiveSpatialSpring(),
        label = "orb_spring_scale"
    )

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .size(260.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onTap
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.24f * animatedScale
            val isActive = phase != LiveVoicePhase.PAUSED

            // Concentric ripple rings
            if (isActive) {
                val ringCount = 3
                val energyBoost = when (phase) {
                    LiveVoicePhase.LISTENING -> 0.35f + rmsLevel * 0.65f
                    LiveVoicePhase.SPEAKING -> 0.55f + speechPulse * 0.35f
                    LiveVoicePhase.THINKING -> 0.45f
                    LiveVoicePhase.PAUSED -> 0f
                }

                for (i in 0 until ringCount) {
                    val shifted = (rippleProgress + i / ringCount.toFloat()) % 1f
                    val ringRadius = baseRadius * (1.05f + shifted * (1.15f + rmsLevel * 0.3f))
                    val alpha = ((1f - shifted) * 0.42f * energyBoost).coerceIn(0f, 0.5f)
                    drawCircle(
                        color = activeAccent.copy(alpha = alpha),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = (3.5f - shifted * 2f).dp.toPx())
                    )
                }
            }

            // Ambient outer glow
            val glowRadius = baseRadius * 1.95f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        activeAccent.copy(alpha = if (isActive) 0.34f else 0.12f),
                        tertiaryColor.copy(alpha = if (isActive) 0.14f else 0.04f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = center
            )

            // Orbital highlight shift for fluid Monet look
            val orbitOffset = Offset(
                x = center.x + cos(breathPhase) * baseRadius * 0.28f,
                y = center.y + sin(breathPhase) * baseRadius * 0.28f
            )

            // Core Monet orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isActive) 0.92f else 0.45f),
                        activeAccent.copy(alpha = if (isActive) 0.95f else 0.55f),
                        primaryColor.copy(alpha = if (isActive) 0.85f else 0.40f),
                        tertiaryColor.copy(alpha = if (isActive) 0.68f else 0.30f)
                    ),
                    center = orbitOffset,
                    radius = baseRadius * 1.35f
                ),
                radius = baseRadius,
                center = center
            )
        }
    }
}

private fun stripMarkdownForSpeech(text: String): String {
    return text
        .replace(Regex("<Image[^>]*/>", RegexOption.IGNORE_CASE), "")
        .replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("`([^`]*)`"), "$1")
        .replace(Regex("!\\[([^\\]]*)]\\([^)]*\\)"), "$1")
        .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
        .replace(Regex("(?m)^\\s*[-*+]\\s+"), "")
        .replace(Regex("(?m)^\\s*>\\s?"), "")
        .replace(Regex("\\*\\*|__|~~"), "")
        .replace(Regex("(?<=\\s|^)[*_]([^*_]+)[*_](?=\\s|$|[.,!?;:])"), "$1")
        .replace(Regex("\\s+"), " ")
        .trim()
}

private fun stripMarkdownForDisplay(text: String): String {
    return text
        .replace(Regex("<Image[^>]*/>", RegexOption.IGNORE_CASE), "")
        .replace(Regex("```[a-zA-Z0-9_-]*\\n?"), "")
        .replace("```", "")
        .replace(Regex("`([^`]*)`"), "$1")
        .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
        .replace(Regex("\\*\\*|__|~~"), "")
        .trim()
}

private fun splitSpeechChunks(text: String, maxChunkLength: Int = 3200): List<String> {
    if (text.length <= maxChunkLength) return listOf(text)

    val chunks = mutableListOf<String>()
    val current = StringBuilder()
    val sentences = text.split(Regex("(?<=[.!?])\\s+"))

    for (sentence in sentences) {
        if (sentence.length > maxChunkLength) {
            if (current.isNotEmpty()) {
                chunks.add(current.toString().trim())
                current.clear()
            }
            var start = 0
            while (start < sentence.length) {
                val end = (start + maxChunkLength).coerceAtMost(sentence.length)
                chunks.add(sentence.substring(start, end).trim())
                start = end
            }
        } else if (current.length + sentence.length + 1 > maxChunkLength) {
            chunks.add(current.toString().trim())
            current.clear()
            current.append(sentence)
        } else {
            if (current.isNotEmpty()) current.append(' ')
            current.append(sentence)
        }
    }

    if (current.isNotEmpty()) {
        chunks.add(current.toString().trim())
    }
    return chunks.filter { it.isNotBlank() }
}
