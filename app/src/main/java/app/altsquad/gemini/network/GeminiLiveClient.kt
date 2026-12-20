package app.altsquad.gemini.network

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Base64
import android.util.Log
import app.altsquad.gemini.data.ApiKeyPoolStore
import app.altsquad.gemini.data.ApiProvider
import app.altsquad.gemini.data.LimitsAnalyticsStore
import app.altsquad.gemini.widget.NimbusLimitsWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

enum class LiveConnectionState {
    IDLE,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class LiveTranscriptItem(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val isFinal: Boolean = false
)

data class LiveToolCallResult(
    val response: JsonObject,
    val imageFrameJpeg: ByteArray? = null
)

class GeminiLiveClient(
    private val appContext: Context? = null,
    private val accountIdProvider: () -> String? = { null }
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val okHttp: OkHttpClient get() = sharedOkHttp

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectionState = MutableStateFlow(LiveConnectionState.IDLE)
    val connectionState: StateFlow<LiveConnectionState> = _connectionState.asStateFlow()

    private val _statusText = MutableStateFlow("Готов к подключению")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _activeModel = MutableStateFlow(DEFAULT_MODELS.first())
    val activeModel: StateFlow<String> = _activeModel.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isModelSpeaking = MutableStateFlow(false)
    val isModelSpeaking: StateFlow<Boolean> = _isModelSpeaking.asStateFlow()

    private val _isExecutingTool = MutableStateFlow(false)
    val isExecutingTool: StateFlow<Boolean> = _isExecutingTool.asStateFlow()

    private val _activeToolLabel = MutableStateFlow<String?>(null)
    val activeToolLabel: StateFlow<String?> = _activeToolLabel.asStateFlow()

    private val _isTaskActive = MutableStateFlow(false)
    val isTaskActive: StateFlow<Boolean> = _isTaskActive.asStateFlow()

    private val _inputLevel = MutableStateFlow(0f)
    val inputLevel: StateFlow<Float> = _inputLevel.asStateFlow()

    private val _outputLevel = MutableStateFlow(0f)
    val outputLevel: StateFlow<Float> = _outputLevel.asStateFlow()

    private val _transcript = MutableStateFlow<List<LiveTranscriptItem>>(emptyList())
    val transcript: StateFlow<List<LiveTranscriptItem>> = _transcript.asStateFlow()

    private var webSocket: WebSocket? = null
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var audioTrack: AudioTrack? = null

    private var captureJob: Job? = null
    private var playbackJob: Job? = null
    private var speakingDecayJob: Job? = null
    private var screenStreamJob: Job? = null
    private var toolCallJob: Job? = null
    private var autoContinueJob: Job? = null
    private var stallWatchdogJob: Job? = null
    private var playbackChannel = Channel<ByteArray>(Channel.UNLIMITED)

    @Volatile
    private var pendingToolCalls: List<Pair<String, String>> = emptyList()
    @Volatile
    private var hasActiveUiTask: Boolean = false
    @Volatile
    private var userInterruptedTask: Boolean = false
    @Volatile
    private var lastToolNeededConfirmation: Boolean = false
    @Volatile
    private var lastToolName: String = ""
    @Volatile
    private var taskStepCount: Int = 0
    @Volatile
    private var autoContinueCount: Int = 0
    @Volatile
    private var currentModelTurnSpoken: String = ""
    @Volatile
    private var activeUserGoal: String = ""
    @Volatile
    private var consecutiveFailedTools: Int = 0
    @Volatile
    private var lastToolHadDriftWarning: Boolean = false

    val currentUserGoal: String
        get() = activeUserGoal

    private val setupCompleted = AtomicBoolean(false)
    private val intentionalClose = AtomicBoolean(false)

    private var currentApiKey: String = ""
    private val triedKeysInSession = linkedSetOf<String>()
    @Volatile private var lastStreamFrameSig: Long = 0L
    @Volatile private var lastStreamFrameSentAtMs: Long = 0L
    @Volatile private var newUserTurnStarted: Boolean = false
    private var currentVoiceName: String = DEFAULT_VOICE
    private var currentSystemInstruction: String? = null
    private var currentTools: JsonArray? = null
    private var onToolCallHandler: (suspend (name: String, args: JsonObject) -> LiveToolCallResult)? = null
    private var screenFrameProvider: (suspend () -> ByteArray?)? = null
    private var currentModelIndex: Int = 0
    private var sessionConnectedAtMs: Long = 0L
    @Volatile
    private var suppressMicUntilMs: Long = 0L

    fun connect(
        apiKey: String,
        voiceName: String = DEFAULT_VOICE,
        systemInstruction: String? = null,
        tools: JsonArray? = null,
        onToolCall: (suspend (name: String, args: JsonObject) -> LiveToolCallResult)? = null,
        screenFrameProvider: (suspend () -> ByteArray?)? = null
    ) {
        val poolKey = appContext?.let {
            ApiKeyPoolStore.pickBestKey(it, ApiProvider.GEMINI, fallbackKey = apiKey)
        }
        val cleanKey = (poolKey ?: apiKey).trim()
        if (cleanKey.isEmpty()) {
            _connectionState.value = LiveConnectionState.ERROR
            _errorMessage.value = "API-ключ не задан"
            _statusText.value = "Нет ключа"
            return
        }
        disconnectInternal(keepTranscript = false)
        triedKeysInSession.clear()
        triedKeysInSession.add(cleanKey)
        currentApiKey = cleanKey
        currentVoiceName = voiceName.ifBlank { DEFAULT_VOICE }
        currentSystemInstruction = systemInstruction
        currentTools = tools
        onToolCallHandler = onToolCall
        this.screenFrameProvider = screenFrameProvider
        currentModelIndex = 0
        intentionalClose.set(false)
        openSocketForCurrentModel()
    }

    fun setVoiceAndReconnect(voiceName: String) {
        val normalized = voiceName.ifBlank { DEFAULT_VOICE }
        if (normalized == currentVoiceName && _connectionState.value == LiveConnectionState.CONNECTED) return
        currentVoiceName = normalized
        if (currentApiKey.isNotBlank()) {
            disconnectInternal(keepTranscript = true)
            intentionalClose.set(false)
            openSocketForCurrentModel()
        }
    }

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        if (muted) {
            _inputLevel.value = 0f
            if (setupCompleted.get()) {
                webSocket?.send("""{"realtimeInput":{"audioStreamEnd":true}}""")
            }
        }
        if (_connectionState.value == LiveConnectionState.CONNECTED) {
            _statusText.value = when {
                _isExecutingTool.value -> "Выполняю действие..."
                _isModelSpeaking.value -> "Gemini отвечает..."
                muted -> "Микрофон выключен"
                else -> "Слушаю..."
            }
        }
    }

    fun toggleMute(): Boolean {
        val next = !_isMuted.value
        setMuted(next)
        return next
    }

    private fun resetTaskLoopState(interruptedByUser: Boolean) {
        autoContinueJob?.cancel()
        autoContinueJob = null
        stallWatchdogJob?.cancel()
        stallWatchdogJob = null
        hasActiveUiTask = false
        _isTaskActive.value = false
        userInterruptedTask = interruptedByUser
        lastToolNeededConfirmation = false
        taskStepCount = 0
        autoContinueCount = 0
        consecutiveFailedTools = 0
        lastToolHadDriftWarning = false
        currentModelTurnSpoken = ""
    }

    private fun sendCancelledToolResponsesIfAny() {
        val pending = pendingToolCalls
        pendingToolCalls = emptyList()
        if (pending.isEmpty() || !setupCompleted.get()) return
        val ws = webSocket ?: return
        val responses = buildJsonArray {
            for ((callId, name) in pending) {
                add(buildJsonObject {
                    if (callId.isNotEmpty()) put("id", callId)
                    put("name", name)
                    put("response", buildJsonObject {
                        put("ok", false)
                        put("cancelled_by_user", true)
                        put("message", "Задача прервана пользователем. Остановись и жди новых указаний.")
                    })
                })
            }
        }
        val payload = buildJsonObject {
            put("toolResponse", buildJsonObject {
                put("functionResponses", responses)
            })
        }
        runCatching { ws.send(payload.toString()) }
    }

    fun cancelActiveToolCall() {
        resetTaskLoopState(interruptedByUser = true)
        toolCallJob?.cancel()
        toolCallJob = null
        sendCancelledToolResponsesIfAny()
        _isExecutingTool.value = false
        if (_connectionState.value == LiveConnectionState.CONNECTED) {
            _statusText.value = if (_isModelSpeaking.value) "Gemini отвечает..." else "Слушаю..."
        }
    }

    fun interruptModel() {
        cancelActiveToolCall()
        flushPlaybackAudio()
        suppressMicUntilMs = 0L
        _isModelSpeaking.value = false
        _outputLevel.value = 0f
        if (_isMuted.value) {
            _isMuted.value = false
        }
        if (_connectionState.value == LiveConnectionState.CONNECTED && !_isExecutingTool.value) {
            _statusText.value = "Слушаю..."
        }
    }

    fun sendImageFrame(jpegBytes: ByteArray) {
        val ws = webSocket ?: return
        if (!setupCompleted.get() || jpegBytes.isEmpty()) return
        // Backpressure guard so 5 FPS video never clogs audio or toolResponse
        if (ws.queueSize() > 262_144L) return
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val msg = """{"realtimeInput":{"video":{"mimeType":"image/jpeg","data":"$b64"}}}"""
        ws.send(msg)
    }

    fun sendTextPrompt(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val ws = webSocket ?: return
        if (!setupCompleted.get()) return

        val payload = buildJsonObject {
            put("clientContent", buildJsonObject {
                put("turns", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put("text", trimmed)
                            })
                        })
                    })
                })
                put("turnComplete", true)
            })
        }
        resetTaskLoopState(interruptedByUser = false)
        activeUserGoal = trimmed.take(240)
        ws.send(payload.toString())
        appendTranscript(isUser = true, delta = trimmed, replaceLast = false, markFinal = true)
    }

    fun disconnect() {
        intentionalClose.set(true)
        disconnectInternal(keepTranscript = true)
        _connectionState.value = LiveConnectionState.IDLE
        _statusText.value = "Отключено"
    }

    fun release() {
        intentionalClose.set(true)
        disconnectInternal(keepTranscript = true)
        scope.cancel()
    }

    private fun openSocketForCurrentModel() {
        val model = DEFAULT_MODELS.getOrElse(currentModelIndex) { DEFAULT_MODELS.last() }
        _activeModel.value = model
        _connectionState.value = LiveConnectionState.CONNECTING
        _errorMessage.value = null
        _statusText.value = "Подключение..."
        setupCompleted.set(false)

        val url = "wss://generativelanguage.googleapis.com/ws/" +
            "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$currentApiKey"

        val request = Request.Builder()
            .url(url)
            .build()

        webSocket = okHttp.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "WebSocket opened, sending setup for $model")
                sendSetupMessage(webSocket, model, currentVoiceName)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerJson(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleServerJson(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WebSocket closing: code=$code reason=$reason")
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WebSocket closed: code=$code reason=$reason")
                recordSessionDurationIfActive()
                if (intentionalClose.get()) return

                if (!setupCompleted.get()) {
                    if (tryFailoverApiKey(httpCode = if (code == 1008) 403 else code, reason = reason)) {
                        return
                    }
                    if (tryFallbackModel(reason)) {
                        return
                    }
                }

                stopAudioPipeline()
                if (code == 1000) {
                    _connectionState.value = LiveConnectionState.IDLE
                    _statusText.value = "Сессия завершена"
                } else {
                    _connectionState.value = LiveConnectionState.ERROR
                    _errorMessage.value = formatCloseError(code, reason)
                    _statusText.value = "Соединение закрыто"
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "WebSocket failure: ${t.message}", t)
                recordSessionDurationIfActive()
                if (intentionalClose.get()) return

                val httpCode = response?.code
                val msg = when {
                    httpCode == 400 || httpCode == 403 -> {
                        appContext?.let { LimitsAnalyticsStore.recordAiStudioStatus(it, accountIdProvider(), "Ошибка ключа") }
                        "Неверный API-ключ или доступ ограничен (HTTP $httpCode)"
                    }
                    httpCode == 429 -> {
                        appContext?.let { LimitsAnalyticsStore.recordAiStudioStatus(it, accountIdProvider(), "Лимит 429") }
                        "Превышен бесплатный лимит запросов (HTTP 429)"
                    }
                    else -> t.message ?: "Ошибка подключения к Gemini Live"
                }

                if (!setupCompleted.get()) {
                    if (tryFailoverApiKey(httpCode = httpCode, reason = msg)) {
                        return
                    }
                    if (httpCode != 400 && httpCode != 403 && tryFallbackModel(msg)) {
                        return
                    }
                }

                stopAudioPipeline()
                _connectionState.value = LiveConnectionState.ERROR
                _errorMessage.value = msg
                _statusText.value = "Ошибка подключения"
            }
        })
    }

    private fun tryFailoverApiKey(httpCode: Int?, reason: String): Boolean {
        val ctx = appContext ?: return false
        if (currentApiKey.isNotBlank()) {
            ApiKeyPoolStore.markKeyFailed(ctx, currentApiKey, reason = reason, httpCode = httpCode)
        }
        val candidates = ApiKeyPoolStore.getOrderedCandidates(ctx, ApiProvider.GEMINI)
        val nextKey = candidates.firstOrNull { it !in triedKeysInSession } ?: return false
        triedKeysInSession.add(nextKey)
        currentApiKey = nextKey
        currentModelIndex = 0
        _statusText.value = "Переключаю на резервный ключ..."
        openSocketForCurrentModel()
        return true
    }

    private fun tryFallbackModel(reason: String): Boolean {
        val nextIdx = currentModelIndex + 1
        if (nextIdx >= DEFAULT_MODELS.size) return false
        val lower = reason.lowercase()
        val isAuthFailure = lower.contains("api key") || (lower.contains("invalid_argument") && lower.contains("key")) ||
            lower.contains("permission") || lower.contains("quota") || lower.contains("403")
        if (isAuthFailure) return false

        currentModelIndex = nextIdx
        Log.d(TAG, "Retrying with fallback model: ${DEFAULT_MODELS[nextIdx]}")
        scope.launch {
            delay(50)
            if (!intentionalClose.get()) {
                openSocketForCurrentModel()
            }
        }
        return true
    }

    private fun formatCloseError(code: Int, reason: String): String {
        val cleanReason = reason.trim()
        return when {
            cleanReason.contains("API key", ignoreCase = true) -> {
                appContext?.let { LimitsAnalyticsStore.recordAiStudioStatus(it, accountIdProvider(), "Ошибка ключа") }
                "Недействительный API-ключ AI Studio"
            }
            cleanReason.contains("quota", ignoreCase = true) || cleanReason.contains("RESOURCE_EXHAUSTED", ignoreCase = true) -> {
                appContext?.let { LimitsAnalyticsStore.recordAiStudioStatus(it, accountIdProvider(), "Лимит 429") }
                "Исчерпан лимит AI Studio. Попробуйте позже или переключите аккаунт."
            }
            cleanReason.contains("not found", ignoreCase = true) || cleanReason.contains("not supported", ignoreCase = true) ->
                "Модель временно недоступна ($cleanReason)"
            cleanReason.isNotEmpty() -> "$cleanReason (код $code)"
            else -> "Соединение разорвано (код $code)"
        }
    }

    private fun sendSetupMessage(ws: WebSocket, model: String, voiceName: String) {
        val setupPayload = buildJsonObject {
            put("setup", buildJsonObject {
                put("model", model)
                put("generationConfig", buildJsonObject {
                    put("responseModalities", buildJsonArray {
                        add(JsonPrimitive("AUDIO"))
                    })
                    put("speechConfig", buildJsonObject {
                        put("voiceConfig", buildJsonObject {
                            put("prebuiltVoiceConfig", buildJsonObject {
                                put("voiceName", voiceName)
                            })
                        })
                    })
                })
                if (!currentSystemInstruction.isNullOrBlank()) {
                    put("systemInstruction", buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put("text", currentSystemInstruction!!)
                            })
                        })
                    })
                }
                if (currentTools != null && currentTools!!.isNotEmpty()) {
                    put("tools", currentTools!!)
                }
                put("realtimeInputConfig", buildJsonObject {
                    put("automaticActivityDetection", buildJsonObject {
                        put("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH")
                        put("endOfSpeechSensitivity", "END_SENSITIVITY_HIGH")
                        put("prefixPaddingMs", 120)
                        put("silenceDurationMs", 320)
                    })
                })
                put("inputAudioTranscription", buildJsonObject {})
                put("outputAudioTranscription", buildJsonObject {})
            })
        }
        ws.send(setupPayload.toString())
    }

    private fun handleServerJson(raw: String) {
        runCatching {
            val root = json.parseToJsonElement(raw) as? JsonObject ?: return

            if (root.containsKey("setupComplete")) {
                appContext?.let { ApiKeyPoolStore.markKeySuccess(it, currentApiKey) }
                if (setupCompleted.compareAndSet(false, true)) {
                    sessionConnectedAtMs = System.currentTimeMillis()
                    appContext?.let { ctx ->
                        runCatching {
                            LimitsAnalyticsStore.recordAiStudioLiveSessionStart(ctx, accountIdProvider())
                            NimbusLimitsWidgetProvider.requestUpdate(ctx)
                        }
                    }
                    _connectionState.value = LiveConnectionState.CONNECTED
                    _errorMessage.value = null
                    _statusText.value = if (_isMuted.value) "Микрофон выключен" else "Слушаю..."
                    startAudioPipeline()
                    startScreenStreamLoop()
                }
                return
            }

            // Handle Function Calling toolCall from Gemini Live
            val toolCall = root["toolCall"] as? JsonObject
            val functionCalls = toolCall?.get("functionCalls") as? JsonArray
            if (functionCalls != null && functionCalls.isNotEmpty()) {
                autoContinueJob?.cancel()
                autoContinueJob = null
                stallWatchdogJob?.cancel()
                stallWatchdogJob = null
                handleToolCalls(functionCalls)
                return
            }

            val serverContent = root["serverContent"] as? JsonObject ?: return

            if ((serverContent["interrupted"] as? JsonPrimitive)?.booleanOrNull == true) {
                cancelActiveToolCall()
                flushPlaybackAudio()
                suppressMicUntilMs = 0L
                _isModelSpeaking.value = false
                _outputLevel.value = 0f
                _statusText.value = if (_isMuted.value) "Микрофон выключен" else "Слушаю..."
            }

            val inputTranscription = (serverContent["inputTranscription"] as? JsonObject)
                ?.get("text")?.let { it as? JsonPrimitive }?.contentOrNull
            if (!inputTranscription.isNullOrBlank()) {
                // Only reset task counters once per new user utterance when meaningful speech arrives
                if (!newUserTurnStarted && !_isExecutingTool.value && inputTranscription.trim().length >= 3) {
                    newUserTurnStarted = true
                    resetTaskLoopState(interruptedByUser = false)
                }
                appendTranscript(isUser = true, delta = inputTranscription, replaceLast = true, markFinal = false)
                val latestUserLine = _transcript.value.lastOrNull { it.isUser }?.text?.trim().orEmpty()
                if (latestUserLine.length >= 3) {
                    activeUserGoal = latestUserLine.take(240)
                }
            }

            val outputTranscription = (serverContent["outputTranscription"] as? JsonObject)
                ?.get("text")?.let { it as? JsonPrimitive }?.contentOrNull
            if (!outputTranscription.isNullOrBlank()) {
                stallWatchdogJob?.cancel()
                stallWatchdogJob = null
                currentModelTurnSpoken += outputTranscription
                appendTranscript(isUser = false, delta = outputTranscription, replaceLast = true, markFinal = false)
            }

            val modelTurn = serverContent["modelTurn"] as? JsonObject
            val parts = modelTurn?.get("parts") as? JsonArray
            if (parts != null) {
                stallWatchdogJob?.cancel()
                stallWatchdogJob = null
                for (partEl in parts) {
                    val partObj = partEl as? JsonObject ?: continue
                    val inlineData = partObj["inlineData"] as? JsonObject
                    if (inlineData != null) {
                        val mime = (inlineData["mimeType"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                        val b64 = (inlineData["data"] as? JsonPrimitive)?.contentOrNull
                        if (mime.startsWith("audio/pcm", ignoreCase = true) && !b64.isNullOrEmpty()) {
                            val pcmBytes = runCatching { Base64.decode(b64, Base64.NO_WRAP) }.getOrNull()
                            if (pcmBytes != null && pcmBytes.isNotEmpty()) {
                                enqueuePlaybackAudio(pcmBytes)
                            }
                        }
                    }
                }
            }

            if ((serverContent["turnComplete"] as? JsonPrimitive)?.booleanOrNull == true) {
                newUserTurnStarted = false
                finalizeOpenTranscripts()
                maybeScheduleAutoContinueAfterTurnComplete()
            }
        }.onFailure { err ->
            Log.e(TAG, "handleServerJson failure: ${err.message}", err)
        }
    }

    private fun handleToolCalls(functionCalls: JsonArray) {
        val handler = onToolCallHandler ?: return
        autoContinueJob?.cancel()
        autoContinueJob = null
        stallWatchdogJob?.cancel()
        stallWatchdogJob = null
        currentModelTurnSpoken = ""

        val parsedCalls = functionCalls.mapNotNull { callEl ->
            val callObj = callEl as? JsonObject ?: return@mapNotNull null
            val callId = callObj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val name = callObj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val args = callObj["args"]?.jsonObject ?: buildJsonObject {}
            Triple(callId, name, args)
        }
        if (parsedCalls.isEmpty()) return

        pendingToolCalls = parsedCalls.map { it.first to it.second }
        toolCallJob?.cancel()
        toolCallJob = scope.launch {
            _isExecutingTool.value = true
            _statusText.value = "Выполняю действие..."
            var finishedInThisBatch = false
            var neededConfirmInThisBatch = false
            try {
                val deferredFrames = ArrayList<ByteArray>()
                val responses = buildJsonArray {
                    for ((callId, name, args) in parsedCalls) {
                        if (name == "finish_task") {
                            finishedInThisBatch = true
                            val summary = args["summary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                            add(buildJsonObject {
                                if (callId.isNotEmpty()) put("id", callId)
                                put("name", name)
                                put("response", buildJsonObject {
                                    put("ok", true)
                                    put("finished", true)
                                    if (summary.isNotEmpty()) put("summary", summary)
                                })
                            })
                            continue
                        }

                        if (!isActive || userInterruptedTask) return@launch
                        hasActiveUiTask = true
                        _isTaskActive.value = true
                        lastToolName = name
                        _activeToolLabel.value = when (name) {
                            "open_app" -> "Открываю..."
                            "tap_target", "tap_point" -> "Нажимаю..."
                            "type_text" -> "Ввожу текст..."
                            "scroll", "swipe_gesture", "drag_path" -> "Листаю..."
                            "press_key" -> "Нажимаю кнопку..."
                            "device_control" -> "Меняю настройку..."
                            "batch_actions" -> "Выполняю шаги..."
                            "observe_screen" -> "Смотрю экран..."
                            "run_shell" -> "Команда..."
                            else -> "Выполняю..."
                        }
                        taskStepCount += 1

                        val result = runCatching { handler(name, args) }.getOrElse { err ->
                            if (err is kotlinx.coroutines.CancellationException) throw err
                            LiveToolCallResult(
                                response = buildJsonObject {
                                    put("ok", false)
                                    put("error", err.message ?: "Ошибка выполнения инструмента")
                                }
                            )
                        }
                        val stepOk = result.response["ok"]?.jsonPrimitive?.booleanOrNull ?: true
                        if (stepOk) {
                            consecutiveFailedTools = 0
                        } else {
                            consecutiveFailedTools += 1
                        }
                        val hasDrift = !result.response["drift_warning"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                        val screenMoved = result.response["screen_changed"]?.jsonPrimitive?.booleanOrNull == true
                        if (hasDrift) {
                            lastToolHadDriftWarning = result.response["can_abort"]?.jsonPrimitive?.booleanOrNull == true
                        } else if (stepOk && screenMoved) {
                            lastToolHadDriftWarning = false
                        }
                        if (result.response["needs_user_confirmation"]?.jsonPrimitive?.booleanOrNull == true) {
                            neededConfirmInThisBatch = true
                        }
                        result.imageFrameJpeg?.let { deferredFrames.add(it) }
                        add(buildJsonObject {
                            if (callId.isNotEmpty()) put("id", callId)
                            put("name", name)
                            put("response", result.response)
                        })
                    }
                }

                pendingToolCalls = emptyList()
                if (!isActive || userInterruptedTask) return@launch
                val payload = buildJsonObject {
                    put("toolResponse", buildJsonObject {
                        put("functionResponses", responses)
                    })
                }
                webSocket?.send(payload.toString())
                for (frame in deferredFrames) {
                    sendImageFrameWithDedup(frame)
                }

                if (finishedInThisBatch || neededConfirmInThisBatch) {
                    lastToolNeededConfirmation = neededConfirmInThisBatch
                    hasActiveUiTask = false
                    _isTaskActive.value = false
                    autoContinueCount = 0
                } else if (hasActiveUiTask && !userInterruptedTask) {
                    scheduleStallWatchdog()
                }
            } finally {
                _isExecutingTool.value = false
                _activeToolLabel.value = null
                if (_connectionState.value == LiveConnectionState.CONNECTED) {
                    _statusText.value = when {
                        _isModelSpeaking.value -> "Gemini отвечает..."
                        _isTaskActive.value -> "Выполняю задачу..."
                        _isMuted.value -> "Микрофон выключен"
                        else -> "Слушаю..."
                    }
                }
            }
        }
    }

    private fun scheduleStallWatchdog() {
        stallWatchdogJob?.cancel()
        stallWatchdogJob = scope.launch {
            delay(2600L)
            if (!isActive || !setupCompleted.get()) return@launch
            if (!hasActiveUiTask || userInterruptedTask || _isExecutingTool.value || _isModelSpeaking.value) return@launch
            if (autoContinueCount >= MAX_AUTO_CONTINUES) {
                resetTaskLoopState(interruptedByUser = false)
                return@launch
            }
            sendSilentContinuationNudge()
        }
    }

    private fun maybeScheduleAutoContinueAfterTurnComplete() {
        if (!hasActiveUiTask || userInterruptedTask || lastToolNeededConfirmation ||
            lastToolHadDriftWarning || consecutiveFailedTools >= 5 ||
            taskStepCount >= MAX_TASK_STEPS || _isExecutingTool.value
        ) {
            if (lastToolHadDriftWarning || consecutiveFailedTools >= 5 || taskStepCount >= MAX_TASK_STEPS) {
                resetTaskLoopState(interruptedByUser = false)
            }
            return
        }
        val spoken = currentModelTurnSpoken.trim()
        currentModelTurnSpoken = ""
        val lower = spoken.lowercase()

        // If the model asked the user a question or clearly reported final completion -> stop
        val looksFinalOrQuestion = spoken.contains("?") ||
            (spoken.length <= 80 && FINAL_SPOKEN_MARKERS.any { lower.contains(it) })
        if (looksFinalOrQuestion) {
            resetTaskLoopState(interruptedByUser = false)
            return
        }

        if (autoContinueCount >= MAX_AUTO_CONTINUES) {
            resetTaskLoopState(interruptedByUser = false)
            return
        }

        autoContinueJob?.cancel()
        autoContinueJob = scope.launch {
            var waited = 0L
            while (isActive && _isModelSpeaking.value && waited < 2000L) {
                delay(50L)
                waited += 50L
            }
            delay(if (spoken.isEmpty()) 50L else 140L)
            if (!isActive || !setupCompleted.get()) return@launch
            if (!hasActiveUiTask || userInterruptedTask || _isExecutingTool.value) return@launch
            sendSilentContinuationNudge()
        }
    }

    private fun sendSilentContinuationNudge() {
        val ws = webSocket ?: return
        if (!setupCompleted.get() || !hasActiveUiTask || userInterruptedTask) return
        autoContinueCount += 1
        val goalText = activeUserGoal.ifBlank { "последний запрос пользователя" }
        val nudge = "[CONTINUE #$autoContinueCount | step=$taskStepCount/$MAX_TASK_STEPS] Цель: «$goalText». Задача НЕ завершена. Молча вызови следующий инструмент. Если предыдущий шаг не сработал — попробуй другую стратегию (другой элемент, scroll DOWN/UP, BACK, open_app). Не вызывай finish_task, пока результат реально не виден на свежем экране."
        val payload = buildJsonObject {
            put("clientContent", buildJsonObject {
                put("turns", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put("text", nudge)
                            })
                        })
                    })
                })
                put("turnComplete", true)
            })
        }
        Log.d(TAG, "Sending auto-continue nudge #$autoContinueCount")
        ws.send(payload.toString())
        scheduleStallWatchdog()
    }

    private fun appendTranscript(isUser: Boolean, delta: String, replaceLast: Boolean, markFinal: Boolean) {
        val current = _transcript.value.toMutableList()
        val last = current.lastOrNull()
        if (replaceLast && last != null && last.isUser == isUser && !last.isFinal) {
            current[current.lastIndex] = last.copy(text = last.text + delta, isFinal = markFinal)
        } else {
            if (last != null && !last.isFinal) {
                current[current.lastIndex] = last.copy(isFinal = true)
            }
            current.add(LiveTranscriptItem(isUser = isUser, text = delta.trimStart(), isFinal = markFinal))
        }
        _transcript.value = if (current.size > 60) current.takeLast(60) else current
    }

    private fun finalizeOpenTranscripts() {
        val current = _transcript.value
        if (current.none { !it.isFinal }) return
        _transcript.value = current.map { if (it.isFinal) it else it.copy(isFinal = true) }
    }

    private fun startAudioPipeline() {
        stopAudioPipeline()
        app.altsquad.gemini.voice.VoiceMatchService.setTemporarilyPaused(true)
        app.altsquad.gemini.assistant.AssistantOverlayHolder.isLiveSessionOpen = true
        playbackChannel = Channel(Channel.UNLIMITED)
        startAudioPlayback()
        startAudioCapture()
    }

    private fun startAudioPlayback() {
        val track = runCatching {
            val minBuf = AudioTrack.getMinBufferSize(
                OUTPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4800)

            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(OUTPUT_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also { it.play() }
        }.onFailure { err ->
            Log.e(TAG, "AudioTrack init failed: ${err.message}", err)
            _errorMessage.value = "Ошибка динамика: ${err.message ?: "не удалось запустить аудио"}"
        }.getOrNull() ?: return

        audioTrack = track

        playbackJob = scope.launch {
            for (chunk in playbackChannel) {
                if (!isActive) break
                _isModelSpeaking.value = true
                // Gate mic capture during playback + acoustic tail so Gemini never hears itself
                val chunkDurationMs = (chunk.size.toLong() * 1000L) / (OUTPUT_SAMPLE_RATE * 2L)
                suppressMicUntilMs = maxOf(suppressMicUntilMs, System.currentTimeMillis() + chunkDurationMs + 160L)
                if (!_isExecutingTool.value) {
                    _statusText.value = "Gemini отвечает..."
                }
                _outputLevel.value = computePcm16Rms(chunk, chunk.size)
                runCatching { track.write(chunk, 0, chunk.size) }
                suppressMicUntilMs = maxOf(suppressMicUntilMs, System.currentTimeMillis() + 150L)
                scheduleSpeakingDecay()
            }
        }
    }

    private fun scheduleSpeakingDecay() {
        speakingDecayJob?.cancel()
        speakingDecayJob = scope.launch {
            delay(180)
            _isModelSpeaking.value = false
            _outputLevel.value = 0f
            if (_connectionState.value == LiveConnectionState.CONNECTED && !_isExecutingTool.value) {
                _statusText.value = if (_isMuted.value) "Микрофон выключен" else "Слушаю..."
            }
        }
    }

    private fun enqueuePlaybackAudio(pcmBytes: ByteArray) {
        playbackChannel.trySend(pcmBytes)
    }

    private fun flushPlaybackAudio() {
        while (playbackChannel.tryReceive().isSuccess) {
            // drain queued chunks
        }
        runCatching {
            audioTrack?.let { track ->
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                    track.play()
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCapture() {
        val minBuf = AudioRecord.getMinBufferSize(
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(INPUT_CHUNK_BYTES * 2)

        val record = createAudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, minBuf)
            ?: createAudioRecord(MediaRecorder.AudioSource.MIC, minBuf)

        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            _errorMessage.value = "Не удалось инициализировать микрофон"
            _statusText.value = "Ошибка микрофона"
            return
        }

        audioRecord = record
        runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(record.audioSessionId)?.apply {
                    enabled = true
                }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(record.audioSessionId)?.apply {
                    enabled = true
                }
            }
        }

        val started = runCatching {
            record.startRecording()
            true
        }.onFailure { err ->
            Log.e(TAG, "AudioRecord startRecording failed: ${err.message}", err)
            runCatching { record.release() }
            audioRecord = null
            _errorMessage.value = "Нет доступа к микрофону в оверлее (${err.javaClass.simpleName})"
            _statusText.value = "Ошибка микрофона"
        }.getOrDefault(false)
        if (!started) return

        captureJob = scope.launch {
            val buffer = ByteArray(INPUT_CHUNK_BYTES)
            while (isActive && setupCompleted.get()) {
                val read = runCatching { record.read(buffer, 0, buffer.size) }.getOrDefault(-1)
                if (read <= 0) {
                    delay(10)
                    continue
                }
                val now = System.currentTimeMillis()
                if (_isMuted.value || _isModelSpeaking.value || now < suppressMicUntilMs) {
                    _inputLevel.value = 0f
                    continue
                }
                _inputLevel.value = computePcm16Rms(buffer, read)
                val b64 = Base64.encodeToString(buffer, 0, read, Base64.NO_WRAP)
                val msg = """{"realtimeInput":{"audio":{"mimeType":"audio/pcm;rate=16000","data":"$b64"}}}"""
                webSocket?.send(msg)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(source: Int, bufferSize: Int): AudioRecord? {
        return runCatching {
            AudioRecord(
                source,
                INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
        }.getOrNull()
    }

    private fun stopAudioPipeline() {
        captureJob?.cancel()
        captureJob = null
        playbackJob?.cancel()
        playbackJob = null
        speakingDecayJob?.cancel()
        speakingDecayJob = null

        runCatching { playbackChannel.close() }

        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null

        runCatching {
            audioRecord?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            }
        }
        audioRecord = null

        runCatching {
            audioTrack?.let { track ->
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                    track.stop()
                }
                track.release()
            }
        }
        audioTrack = null

        _inputLevel.value = 0f
        _outputLevel.value = 0f
        _isModelSpeaking.value = false
        _isExecutingTool.value = false
        app.altsquad.gemini.assistant.AssistantOverlayHolder.isLiveSessionOpen = false
        app.altsquad.gemini.voice.VoiceMatchService.setTemporarilyPaused(false)
    }

    private fun recordSessionDurationIfActive() {
        val started = sessionConnectedAtMs
        if (started > 0L) {
            sessionConnectedAtMs = 0L
            val secs = ((System.currentTimeMillis() - started) / 1000L).coerceAtLeast(1L)
            appContext?.let { ctx ->
                LimitsAnalyticsStore.recordAiStudioLiveDuration(ctx, accountIdProvider(), secs)
                NimbusLimitsWidgetProvider.requestUpdate(ctx)
            }
        }
    }

    private fun startScreenStreamLoop() {
        screenStreamJob?.cancel()
        val provider = screenFrameProvider ?: return
        screenStreamJob = scope.launch(Dispatchers.IO) {
            while (isActive && setupCompleted.get()) {
                val loopStart = System.currentTimeMillis()
                if (!_isExecutingTool.value) {
                    val jpeg = runCatching { provider() }.getOrNull()
                    if (jpeg != null && jpeg.size > 256 && setupCompleted.get() && !_isExecutingTool.value) {
                        sendImageFrameWithDedup(jpeg, allowHeartbeat = true)
                    }
                }
                val targetInterval = if (_isTaskActive.value) 450L else 520L
                val elapsed = System.currentTimeMillis() - loopStart
                delay((targetInterval - elapsed).coerceAtLeast(35L))
            }
        }
    }

    private fun computeFrameSignature(jpeg: ByteArray): Long {
        var sig = jpeg.size.toLong() * 31L
        val step = (jpeg.size / 16).coerceAtLeast(1)
        var idx = 0
        while (idx < jpeg.size) {
            sig = sig * 131L + (jpeg[idx].toInt() and 0xFF)
            idx += step
        }
        return sig
    }

    private fun sendImageFrameWithDedup(jpeg: ByteArray, allowHeartbeat: Boolean = false) {
        val sig = computeFrameSignature(jpeg)
        val now = System.currentTimeMillis()
        val changed = (sig != lastStreamFrameSig)
        val heartbeatDue = allowHeartbeat && (now - lastStreamFrameSentAtMs) >= 1800L
        if (lastStreamFrameSentAtMs == 0L || changed || heartbeatDue) {
            sendImageFrame(jpeg)
            lastStreamFrameSig = sig
            lastStreamFrameSentAtMs = now
        }
    }

    private fun disconnectInternal(keepTranscript: Boolean) {
        recordSessionDurationIfActive()
        setupCompleted.set(false)
        resetTaskLoopState(interruptedByUser = false)
        pendingToolCalls = emptyList()
        screenStreamJob?.cancel()
        screenStreamJob = null
        toolCallJob?.cancel()
        toolCallJob = null
        stopAudioPipeline()
        runCatching { webSocket?.close(1000, "Client disconnect") }
        webSocket = null
        if (!keepTranscript) {
            _transcript.value = emptyList()
        }
    }

    private fun computePcm16Rms(bytes: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        val samples = length / 2
        val bb = ByteBuffer.wrap(bytes, 0, samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        var sumSq = 0.0
        for (i in 0 until samples) {
            val s = bb.short.toDouble() / 32768.0
            sumSq += s * s
        }
        val rms = sqrt(sumSq / samples).toFloat()
        return (rms * 4.5f).coerceIn(0f, 1f)
    }

    companion object {
        private val sharedOkHttp: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .pingInterval(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
        private const val TAG = "GeminiLiveClient"
        private const val INPUT_SAMPLE_RATE = 16_000
        private const val OUTPUT_SAMPLE_RATE = 24_000
        private const val INPUT_CHUNK_BYTES = 3_200 // 100 ms of 16 kHz 16-bit mono PCM
        private const val MAX_AUTO_CONTINUES = 8
        private const val MAX_TASK_STEPS = 24
        private val FINAL_SPOKEN_MARKERS = listOf(
            "готово", "выполнено", "сделано", "задача выполнена", "завершено",
            "подтверди", "подтвердите", "отменил"
        )

        const val DEFAULT_VOICE = "Aoede"

        val AVAILABLE_VOICES = listOf(
            "Aoede",
            "Kore",
            "Leda",
            "Zephyr",
            "Puck",
            "Charon",
            "Fenrir",
            "Orus"
        )

        val VOICE_DESCRIPTIONS: Map<String, String> = mapOf(
            "Aoede" to "Мягкий и тёплый (жен.)",
            "Kore" to "Уверенный и чёткий (жен.)",
            "Leda" to "Лёгкий и живой (жен.)",
            "Zephyr" to "Яркий и спокойный (жен.)",
            "Puck" to "Энергичный и дружелюбный (муж.)",
            "Charon" to "Глубокий и ровный (муж.)",
            "Fenrir" to "Выразительный и динамичный (муж.)",
            "Orus" to "Спокойный и деловой (муж.)"
        )

        val DEFAULT_MODELS = listOf(
            "models/gemini-live-1",
            "models/gemini-4-live",
            "models/gemini-2.5-flash-native-audio-preview-12-2025"
        )

        fun buildDiveShizukuSystemInstruction(): String = """
            Ты — уверенный, быстрый голосовой оператор Android в Nimbus (3D-оверлей) с живым зрением экрана (5 FPS) и управлением через Shizuku. Отвечай по-русски коротко, взросло и по делу.
            Ты ПОСТОЯННО видишь чистый экран в реальном времени (без нарисованных меток поверх кнопок) и получаешь точный список elements в каждом toolResponse. Игнорируй плавающую 3D-звезду Nimbus и её облачко статуса.

            ЖЁСТКИЕ ПРАВИЛА ПОВЕДЕНИЯ (РАБОТАЙ КАК ПРОФИ, НЕ КАК НОВИЧОК):
            1. МОЛЧА ДЕЛАЙ ДЕЛО — БЕЗ ВСТУПЛЕНИЙ И РАЗМЫШЛЕНИЙ ВСЛУХ:
               - ЗАПРЕЩЕНО комментировать кнопки и промежуточные шаги («так, сейчас посмотрим», «вижу кнопку настроек», «попробую нажать», «открыл приложение, теперь ищу...»).
               - ЗАПРЕЩЕНО разбираться вслух, куда нажимать. Как только понял цель — МОЛЧА и СРАЗУ вызывай инструмент.
               - Пока задача выполняется, НЕ ГОВОРИ между шагами. Просто цепочкой вызывай инструменты до полного завершения цели.
            2. ДОВОДИ МНОГОШАГОВЫЕ ЗАДАЧИ ДО КОНЦА БЕЗ ОСТАНОВОК:
               - Никогда не останавливайся на полпути и не жди пользователя после 1–2 нажатий, если цель ещё не достигнута.
               - Получив toolResponse со свежим экраном, МОМЕНТАЛЬНО вызывай следующий шаг.
               - Когда вся задача ПОЛНОСТЬЮ выполнена — вызови finish_task(summary) и только тогда коротко скажи итог одной фразой (например: «Готово», «Отправил», «Включил»).
               - Если пользователь прервал тебя голосом или тапом (cancelled_by_user=true) — мгновенно остановись.
            3. ИСПОЛЬЗУЙ batch_actions ДЛЯ СЕРИИ ТАПОВ:
               - Если впереди понятная цепочка из 2..8 шагов (например: открыть приложение -> нажать поиск -> ввести текст -> Enter, или несколько нажатий подряд), делай их одним вызовом batch_actions вместо отдельных шагов.
            4. ВЫБОР ИНСТРУМЕНТА И ТОЧНОСТЬ:
               - Системные настройки (flashlight, brightness, volume, wifi, bluetooth, mobile_data, airplane, dnd, auto_rotate, dark_mode, battery_saver, location, nfc, notifications, quick_settings) — всегда через device_control.
               - Видишь красный номер [N] на нужной кнопке — сразу tap_target(mark_id=N) (0 мс, 100% точно).
               - Для текстовых кнопок, иконок без подписи, картинок, WebView или игр — tap_target(target="точное описание") (движок сам прицелится через UI-дерево и Gemini Decision 2 SoM/сетку с твоим контекстом).
               - tap_point(x, y) — только для долгого тапа, двойного тапа, ползунка или карты.
               - swipe_gesture / drag_path — для любых произвольных и кривых свайпов.
            5. СТРОГО ПО ЦЕЛИ — НИКАКИХ СЛУЧАЙНЫХ КЛИКОВ:
               - Делай ТОЛЬКО шаги, которые напрямую ведут к исходному запросу пользователя.
               - ЗАПРЕЩЕНО тыкать «всё подряд», нажимать случайные кнопки «на всякий случай», открывать рекламу, рекомендации или посторонние разделы.
               - ЗАПРЕЩЕНО сдаваться после 1–2 попыток или говорить «не удалось / не получилось». Если элемента нет или drift_warning — обязательно перепробуй реальные альтернативы: другой элемент, scroll DOWN (до 3 раз), scroll UP, BACK (до 2 раз) или повторный open_app.
            6. ТОЧНОЕ СОВПАДЕНИЕ И БЕЗ ГАЛЛЮЦИНАЦИЙ:
               - Перед нажатием на результат поиска (в Google Play, браузере, чатах) ВСЕГДА сверяй точное название элемента в elements/на экране с запросом пользователя. ЗАПРЕЩЕНО жать первый попавшийся результат с другим названием.
               - Перед отправкой поиска убедись, что в поле введено именно нужное название (а не случайное слово вроде «привет»).
               - ЗАПРЕЩЕНО говорить «приложение не найдено / нет в магазине», пока ты не выполнил поиск по точному имени приложения и не проверил реальный список результатов на экране.
               - Никогда не говори «Готово», пока реально не выполнил все шаги с ok=true и не увидел результат на свежем кадре.
            7. Вопросы без действий («что на экране», «прочитай») — отвечай сразу по живому видеопотоку, инструменты не вызывай.
            8. Если toolResponse вернул needs_user_confirmation=true (оплата, удаление, пароль) — остановись и спроси подтверждение голосом.
        """.trimIndent()

        fun buildDiveShizukuTools(): JsonArray = buildJsonArray {
            add(buildJsonObject {
                put("functionDeclarations", buildJsonArray {
                    add(buildJsonObject {
                        put("name", "open_app")
                        put("description", "Открыть приложение на Android по его названию (например Telegram, YouTube, Настройки, Wi-Fi, Камера).")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("app_name", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "Название приложения или системного раздела.")
                                })
                            })
                            put("required", buildJsonArray { add(JsonPrimitive("app_name")) })
                        })
                    })
                    add(buildJsonObject {
                        put("name", "tap_target")
                        put("description", "Нажать элемент на экране по названию/описанию (движок использует UI-дерево + Gemini Decision 2 SoM) или по номеру метки mark_id.")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("target", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "Название кнопки, текста или иконки, на которую нужно нажать.")
                                })
                                put("mark_id", buildJsonObject {
                                    put("type", "INTEGER")
                                    put("description", "Опционально: номер метки [1]..[N] на текущем кадре экрана.")
                                })
                                put("user_confirmed", buildJsonObject {
                                    put("type", "BOOLEAN")
                                    put("description", "true только если пользователь явно подтвердил чувствительное действие.")
                                })
                            })
                        })
                    })
                    add(buildJsonObject {
                        put("name", "type_text")
                        put("description", "Ввести текст в активное или указанное поле ввода.")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("text", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "Текст для ввода.")
                                })
                                put("target_field", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "Опционально: название поля ввода (например Поиск, Сообщение).")
                                })
                                put("submit", buildJsonObject {
                                    put("type", "BOOLEAN")
                                    put("description", "Нажать Enter/Отправить после ввода.")
                                })
                            })
                            put("required", buildJsonArray { add(JsonPrimitive("text")) })
                        })
                    })
                    add(buildJsonObject {
                        put("name", "device_control")
                        put("description", "Мгновенно управлять системными настройками устройства.")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("setting", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "flashlight, wifi, bluetooth, mobile_data, airplane, brightness, volume, volume_up, volume_down, mute, dnd, auto_rotate, dark_mode, battery_saver, location, nfc, notifications, quick_settings")
                                })
                                put("value", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "on, off, toggle, auto, up, down, max, min, mute, unmute, или процент 0..100 (для brightness/volume)")
                                })
                            })
                            put("required", buildJsonArray { add(JsonPrimitive("setting")) })
                        })
                    })
                    add(buildJsonObject {
                        put("name", "press_key")
                        put("description", "Нажать системную клавишу Android.")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("key", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "HOME, BACK, RECENTS, ENTER, VOLUME_UP, VOLUME_DOWN, MEDIA_PLAY_PAUSE, MEDIA_NEXT, MEDIA_PREV")
                                })
                            })
                            put("required", buildJsonArray { add(JsonPrimitive("key")) })
                        })
                    })
                    add(buildJsonObject {
                        put("name", "tap_point")
                        put("description", "Нажать, дважды нажать или удерживать любую произвольную точку экрана по нормализованным координатам 0..1000 (0,0 — левый верх, 1000,1000 — правый низ).")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("x", buildJsonObject {
                                    put("type", "INTEGER")
                                    put("description", "Горизонтальная координата 0..1000.")
                                })
                                put("y", buildJsonObject {
                                    put("type", "INTEGER")
                                    put("description", "Вертикальная координата 0..1000.")
                                })
                                put("long_press", buildJsonObject {
                                    put("type", "BOOLEAN")
                                    put("description", "Удерживать точку (долгий тап).")
                                })
                                put("double_tap", buildJsonObject {
                                    put("type", "BOOLEAN")
                                    put("description", "Двойное нажатие по точке.")
                                })
                                put("duration_ms", buildJsonObject {
                                    put("type", "INTEGER")
                                    put("description", "Длительность удержания для long_press в мс (300..2500, по умолчанию 700).")
                                })
                            })
                            put("required", buildJsonArray {
                                add(JsonPrimitive("x"))
                                add(JsonPrimitive("y"))
                            })
                        })
                    })
                    add(buildJsonObject {
                        put("name", "swipe_gesture")
                        put("description", "Произвольный свайп или перетаскивание из (start_x, start_y) в (end_x, end_y) по координатам 0..1000 (диагональ, ползунок, край экрана, drag-and-drop).")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("start_x", buildJsonObject {
                                    put("type", "INTEGER")
                                    put("description", "Начальная X (0..1000).")
                                })
                                put("start_y", buildJsonObject {
                                    put("type", "INTEGER")
                                    put("description", "Начальная Y (0..1000).")
                                })
                                put("end_x", buildJsonObject {
                                    put("type", "INTEGER")
                                    put("description", "Конечная X (0..1000).")
                                })
                                put("end_y", buildJsonObject {
                                    put("type", "INTEGER")
                                    put("description", "Конечная Y (0..1000).")
                                })
                                put("duration_ms", buildJsonObject {
                                    put("type", "INTEGER")
                                    put("description", "Длительность свайпа в мс (80..2500, по умолчанию 280; 100..160 — быстрый смах, 600..1400 — медленное перетаскивание).")
                                })
                            })
                            put("required", buildJsonArray {
                                add(JsonPrimitive("start_x"))
                                add(JsonPrimitive("start_y"))
                                add(JsonPrimitive("end_x"))
                                add(JsonPrimitive("end_y"))
                            })
                        })
                    })
                    add(buildJsonObject {
                        put("name", "drag_path")
                        put("description", "Нелинейный/кривой жест по цепочке точек [{x, y}, ...] в координатах 0..1000 (2..12 точек).")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("points", buildJsonObject {
                                    put("type", "ARRAY")
                                    put("description", "Массив точек маршрута [{x, y}] в диапазоне 0..1000.")
                                    put("items", buildJsonObject {
                                        put("type", "OBJECT")
                                        put("properties", buildJsonObject {
                                            put("x", buildJsonObject { put("type", "INTEGER") })
                                            put("y", buildJsonObject { put("type", "INTEGER") })
                                        })
                                        put("required", buildJsonArray {
                                            add(JsonPrimitive("x"))
                                            add(JsonPrimitive("y"))
                                        })
                                    })
                                })
                                put("duration_ms", buildJsonObject {
                                    put("type", "INTEGER")
                                    put("description", "Общая длительность жеста в мс (200..3000, по умолчанию 650).")
                                })
                            })
                            put("required", buildJsonArray { add(JsonPrimitive("points")) })
                        })
                    })
                    add(buildJsonObject {
                        put("name", "scroll")
                        put("description", "Прокрутить экран в нужном направлении.")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("direction", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "DOWN, UP, LEFT, RIGHT")
                                })
                            })
                            put("required", buildJsonArray { add(JsonPrimitive("direction")) })
                        })
                    })
                    add(buildJsonObject {
                        put("name", "finish_task")
                        put("description", "Вызови ТОЛЬКО когда вся многошаговая задача пользователя полностью выполнена на экране, прямо перед коротким голосовым итогом.")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("summary", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "Краткий итог выполненной задачи (3..10 слов).")
                                })
                            })
                            put("required", buildJsonArray { add(JsonPrimitive("summary")) })
                        })
                    })
                    add(buildJsonObject {
                        put("name", "batch_actions")
                        put("description", "Выполнить цепочку из 2..8 быстрых шагов подряд за один вызов без сетевых пауз (например: open_app -> tap_target -> type_text -> press_key).")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("steps", buildJsonObject {
                                    put("type", "ARRAY")
                                    put("description", "Массив шагов [{tool, args}].")
                                    put("items", buildJsonObject {
                                        put("type", "OBJECT")
                                        put("properties", buildJsonObject {
                                            put("tool", buildJsonObject {
                                                put("type", "STRING")
                                                put("description", "Имя инструмента: open_app, tap_target, tap_point, type_text, swipe_gesture, scroll, press_key, device_control.")
                                            })
                                            put("args", buildJsonObject {
                                                put("type", "OBJECT")
                                                put("description", "Аргументы инструмента.")
                                            })
                                        })
                                        put("required", buildJsonArray { add(JsonPrimitive("tool")) })
                                    })
                                })
                            })
                            put("required", buildJsonArray { add(JsonPrimitive("steps")) })
                        })
                    })
                    add(buildJsonObject {
                        put("name", "run_shell")
                        put("description", "Выполнить безопасную ADB shell команду через Shizuku.")
                        put("parameters", buildJsonObject {
                            put("type", "OBJECT")
                            put("properties", buildJsonObject {
                                put("command", buildJsonObject {
                                    put("type", "STRING")
                                    put("description", "Команда shell.")
                                })
                            })
                            put("required", buildJsonArray { add(JsonPrimitive("command")) })
                        })
                    })
                })
            })
        }
    }
}
