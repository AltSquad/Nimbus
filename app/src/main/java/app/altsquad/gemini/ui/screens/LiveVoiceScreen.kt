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
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
    val darkBackdrop = Color(0xFF060B14)
    val dockSurface = Color(0xFF0E1726)
    val dockButtonSurface = Color(0xFF162032)
    val primaryAccent = colorScheme.primary
    val capsuleGlowBlue = Color(0xFF4C8DFF)
    val micActiveCyan = Color(0xFF19B5FE)

    val activeAccent by animateColorAsState(
        targetValue = when (phase) {
            LiveVoicePhase.LISTENING -> primaryAccent
            LiveVoicePhase.THINKING -> Color(0xFF7AA7FF)
            LiveVoicePhase.SPEAKING -> capsuleGlowBlue
            LiveVoicePhase.PAUSED -> Color(0xFF6B7B96)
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
            .background(darkBackdrop)
    ) {
        // Subtle bottom-rising Monet radial glow
        Canvas(modifier = Modifier.fillMaxSize()) {
            val glowCenter = Offset(size.width / 2f, size.height * 0.94f)
            val glowRadius = size.maxDimension * 0.65f
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = 0.25f),
                        capsuleGlowBlue.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = glowCenter,
                    radius = glowRadius
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Gemini Live + model shortName, RU/EN toggle chip, subtle status pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gemini Live",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color(0xFFF2F5FA),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = selectedModel?.shortName ?: "Auto",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF8C9BB5),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                        color = dockSurface,
                        border = BorderStroke(1.dp, Color(0xFF1F2D45))
                    ) {
                        Text(
                            text = selectedLanguage.code,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = micActiveCyan,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = dockSurface,
                        border = BorderStroke(1.dp, Color(0xFF1F2D45))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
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
                                    color = Color(0xFFE2ECFF)
                                )
                            }
                        }
                    }
                }
            }

            // Center area: Live transcript / subtitles or permission prompt
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (!hasAudioPermission && !isKeyboardOpen) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(horizontal = 20.dp)
                    ) {
                        Text(
                            text = "Нужен доступ к микрофону",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFFF2F5FA),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Разрешите запись аудио для голосового общения или нажмите плюс внизу, чтобы написать.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF8C9BB5),
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = micActiveCyan,
                                contentColor = Color(0xFF061320)
                            )
                        ) {
                            Text(text = "Разрешить микрофон", fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(subtitleScrollState)
                            .padding(horizontal = 12.dp),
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
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        val liveUserLine = when {
                            partialText.isNotBlank() -> partialText
                            phase == LiveVoicePhase.THINKING && lastUserText.isNotBlank() -> lastUserText
                            else -> ""
                        }

                        AnimatedVisibility(
                            visible = liveUserLine.isNotBlank(),
                            enter = fadeIn(expressiveEffectsSpring()),
                            exit = fadeOut(expressiveEffectsSpring())
                        ) {
                            Text(
                                text = liveUserLine,
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color(0xFFF2F5FA),
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        }

                        AnimatedVisibility(
                            visible = assistantText.isNotBlank() && phase != LiveVoicePhase.LISTENING,
                            enter = fadeIn(expressiveEffectsSpring()),
                            exit = fadeOut(expressiveEffectsSpring())
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                if (liveUserLine.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                }
                                Text(
                                    text = assistantText,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color(0xFFC5D5F0),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        if (liveUserLine.isBlank() &&
                            (assistantText.isBlank() || phase == LiveVoicePhase.LISTENING) &&
                            statusNotice == null
                        ) {
                            val idlePrompt = when {
                                isKeyboardOpen -> "Введите сообщение ниже"
                                isMuted -> "Микрофон выключен"
                                phase == LiveVoicePhase.PAUSED -> "Нажмите на капсулу, чтобы продолжить"
                                phase == LiveVoicePhase.THINKING -> "Думаю над ответом..."
                                phase == LiveVoicePhase.SPEAKING -> "Говорю..."
                                else -> "Говорите, я слушаю"
                            }
                            Text(
                                text = idlePrompt,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color(0xFF7D8DA8),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // Gentle ambient Monet wave/aura above the bottom dock
            AmbientMonetWave(
                phase = phase,
                rmsLevel = rmsLevel,
                primaryColor = primaryAccent,
                glowColor = capsuleGlowBlue,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            )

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
                    color = dockSurface,
                    border = BorderStroke(1.dp, Color(0xFF1F2D45)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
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
                                    color = Color(0xFF7D8DA8)
                                )
                            }
                            BasicTextField(
                                value = typedPrompt,
                                onValueChange = { typedPrompt = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = Color(0xFFF2F5FA)
                                ),
                                cursorBrush = SolidColor(micActiveCyan),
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
                            color = if (canSendTyped) micActiveCyan else dockButtonSurface,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Отправить",
                                    tint = if (canSendTyped) Color(0xFF061320) else Color(0xFF7D8DA8),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Bottom Floating Capsule Dock (matching 2026 Gemini Live UI)
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = dockSurface,
                border = BorderStroke(1.dp, Color(0xFF1B283E)),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 1. '+' button (toggles inline keyboard input bar)
                    val plusContainerColor by animateColorAsState(
                        targetValue = if (isKeyboardOpen) micActiveCyan else dockButtonSurface,
                        animationSpec = expressiveEffectsSpring(),
                        label = "plus_bg"
                    )
                    val plusIconColor by animateColorAsState(
                        targetValue = if (isKeyboardOpen) Color(0xFF061320) else Color(0xFFD6E4FF),
                        animationSpec = expressiveEffectsSpring(),
                        label = "plus_fg"
                    )

                    DockCircleButton(
                        containerColor = plusContainerColor,
                        contentColor = plusIconColor,
                        icon = Icons.Rounded.Add,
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

                    // 2. Pause / Resume button
                    val pauseContainerColor by animateColorAsState(
                        targetValue = if (isPaused) Color(0xFF203352) else dockButtonSurface,
                        animationSpec = expressiveEffectsSpring(),
                        label = "pause_bg"
                    )

                    DockCircleButton(
                        containerColor = pauseContainerColor,
                        contentColor = Color(0xFFD6E4FF),
                        icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (isPaused) "Продолжить" else "Пауза",
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (!hasAudioPermission) {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                return@DockCircleButton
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

                    // 3. Center Glowing Voice Capsule (88.dp x 52.dp)
                    CenterVoiceCapsule(
                        phase = phase,
                        rmsLevel = rmsLevel,
                        primaryColor = primaryAccent,
                        glowColor = capsuleGlowBlue,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            when (phase) {
                                LiveVoicePhase.SPEAKING, LiveVoicePhase.THINKING -> {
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
                                    voiceController.forceFinishAndDeliver()
                                }
                            }
                        }
                    )

                    // 4. Mic Button (48.dp circle)
                    val micContainerColor by animateColorAsState(
                        targetValue = if (!isMuted) micActiveCyan else dockButtonSurface,
                        animationSpec = expressiveEffectsSpring(),
                        label = "mic_bg"
                    )
                    val micIconColor by animateColorAsState(
                        targetValue = if (!isMuted) Color(0xFF061320) else Color(0xFF8C9BB5),
                        animationSpec = expressiveEffectsSpring(),
                        label = "mic_fg"
                    )

                    DockCircleButton(
                        containerColor = micContainerColor,
                        contentColor = micIconColor,
                        icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = if (isMuted) "Включить микрофон" else "Выключить микрофон",
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (!hasAudioPermission) {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                return@DockCircleButton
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

                    // 5. Close Button (48.dp circle)
                    DockCircleButton(
                        containerColor = dockButtonSurface,
                        contentColor = Color(0xFFE2ECFF),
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
}

@Composable
private fun DockCircleButton(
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
        modifier = Modifier.size(48.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun CenterVoiceCapsule(
    phase: LiveVoicePhase,
    rmsLevel: Float,
    primaryColor: Color,
    glowColor: Color,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "capsule_pulse")
    val breath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "capsule_breath"
    )

    val targetScale = when (phase) {
        LiveVoicePhase.LISTENING -> 1f + (rmsLevel * 0.14f) + (breath * 0.03f)
        LiveVoicePhase.SPEAKING -> 1.03f + (breath * 0.08f)
        LiveVoicePhase.THINKING -> 0.98f + (breath * 0.05f)
        LiveVoicePhase.PAUSED -> 0.96f
    }

    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = expressiveSpatialSpring(),
        label = "capsule_scale"
    )

    val glowIntensity = when (phase) {
        LiveVoicePhase.LISTENING -> (0.78f + rmsLevel * 0.22f).coerceIn(0f, 1f)
        LiveVoicePhase.SPEAKING -> 0.88f + breath * 0.12f
        LiveVoicePhase.THINKING -> 0.65f + breath * 0.2f
        LiveVoicePhase.PAUSED -> 0.35f
    }

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .size(width = 88.dp, height = 52.dp)
            .graphicsLayer {
                scaleX = animatedScale
                scaleY = animatedScale
            }
            .clip(RoundedCornerShape(999.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF060B14),
                        Color(0xFF0A162D),
                        primaryColor.copy(alpha = 0.72f * glowIntensity),
                        glowColor.copy(alpha = 0.96f * glowIntensity)
                    )
                )
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    )
}

@Composable
private fun AmbientMonetWave(
    phase: LiveVoicePhase,
    rmsLevel: Float,
    primaryColor: Color,
    glowColor: Color,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "ambient_wave")
    val waveShift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_shift"
    )

    val amplitudeFactor = when (phase) {
        LiveVoicePhase.LISTENING -> 0.35f + rmsLevel * 0.65f
        LiveVoicePhase.SPEAKING -> 0.65f
        LiveVoicePhase.THINKING -> 0.4f
        LiveVoicePhase.PAUSED -> 0.12f
    }

    val animatedAmplitude by animateFloatAsState(
        targetValue = amplitudeFactor,
        animationSpec = expressiveSpatialSpring(),
        label = "wave_amp"
    )

    Canvas(modifier = modifier) {
        val midY = size.height * 0.55f
        val maxAmp = size.height * 0.34f * animatedAmplitude
        val steps = 48
        val path = Path()

        for (i in 0..steps) {
            val fraction = i / steps.toFloat()
            val x = fraction * size.width
            val envelope = sin(fraction * PI).toFloat()
            val y = midY + sin(fraction * 4f * PI.toFloat() + waveShift) * maxAmp * envelope
            if (i == 0) {
                path.moveTo(x, y)
            } else {
                path.lineTo(x, y)
            }
        }

        drawPath(
            path = path,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    primaryColor.copy(alpha = 0.42f * animatedAmplitude + 0.12f),
                    glowColor.copy(alpha = 0.68f * animatedAmplitude + 0.15f),
                    primaryColor.copy(alpha = 0.42f * animatedAmplitude + 0.12f),
                    Color.Transparent
                )
            ),
            style = Stroke(width = 2.5.dp.toPx())
        )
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
