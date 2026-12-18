package app.altsquad.gemini.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.altsquad.gemini.network.DiscoveredModel
import app.altsquad.gemini.network.GeminiWebClient
import app.altsquad.gemini.shizuku.ShizukuBridge
import app.altsquad.gemini.shizuku.ShizukuStatus
import app.altsquad.gemini.voice.LocalTtsController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

enum class LiveCaptureMode {
    CAMERA,
    SCREEN_SHARE
}

enum class LiveAgentRole(val label: String) {
    IDLE("Ожидание"),
    COORDINATOR("Агент 3 · Диспетчер"),
    VISION("Агент 1 · Видео и зрение"),
    CURSOR("Агент 2 · Курсор (Hydrogen)")
}

data class AgentModelConfig(
    val model: DiscoveredModel? = null,
    val thinkingLevel: Int? = null // 0 = без раздумий, 1 = низкий, 4 = средний, 2 = высокий, null = авто
) {
    fun thinkingLabel(): String = when (thinkingLevel) {
        0 -> "Без раздумий"
        1 -> "Низкий"
        4 -> "Средний"
        2 -> "Высокий"
        else -> "Авто"
    }
}

data class HighlightRegion(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val label: String
)

sealed interface CursorAction {
    data class Move(val normX: Float, val normY: Float) : CursorAction
    data class Tap(val normX: Float, val normY: Float) : CursorAction
    data class Swipe(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val durationMs: Int = 300) : CursorAction
    data class Scroll(val normX: Float, val normY: Float, val vscroll: Float) : CursorAction
    data class Type(val text: String) : CursorAction
    data class Key(val keyCode: Int) : CursorAction
    data class Adb(val command: String) : CursorAction
    data class Wait(val ms: Long) : CursorAction
}

data class BetaLiveUiState(
    val mode: LiveCaptureMode = LiveCaptureMode.CAMERA,
    val cursorAgentEnabled: Boolean = false,
    val isRunning: Boolean = false,
    val activeAgent: LiveAgentRole = LiveAgentRole.IDLE,
    val statusText: String = "Готов к Live-сессии",
    val bufferSeconds: Int = 0,
    val latestScreenBitmap: Bitmap? = null,
    val highlights: List<HighlightRegion> = emptyList(),
    val cursorNormX: Float = 0.5f,
    val cursorNormY: Float = 0.5f,
    val cursorVisible: Boolean = false,
    val cursorClicking: Boolean = false,
    val lastReply: String = "",
    val stepCount: Int = 0,
    val requestsCount: Int = 0,
    val coordinatorConfig: AgentModelConfig = AgentModelConfig(thinkingLevel = 4),
    val visionConfig: AgentModelConfig = AgentModelConfig(thinkingLevel = 1),
    val cursorConfig: AgentModelConfig = AgentModelConfig(thinkingLevel = 0),
    val actionLog: List<String> = emptyList()
)

/**
 * Autonomous 3-Agent Live Engine with role-specific models & thinking levels:
 * - Agent 3 (Coordinator): Smart model (Pro / Neon, medium thinking) — decides autonomously
 *   when to inspect video/screen, when to delegate to Cursor, how long to wait, and when to stop.
 * - Agent 1 (Vision): Multimodal model (Neon / Pro, low thinking) — analyzes rolling 60s video
 *   or screen captures and returns [[HIGHLIGHT:...]] bounding boxes + visual findings.
 * - Agent 2 (Cursor/Keyboard Executor): Hydrogen (or fastest model) with NO thinking (level 0) —
 *   rapidly translates Coordinator instructions into real Android OS mouse (SOURCE_MOUSE) & keyboard actions.
 */
class BetaLiveEngine(
    private val context: Context,
    private val webClient: GeminiWebClient,
    private val ttsController: LocalTtsController,
    val shizukuBridge: ShizukuBridge
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(BetaLiveUiState())
    val state: StateFlow<BetaLiveUiState> = _state.asStateFlow()

    private var coordCid: String? = null
    private var coordRid: String? = null
    private var coordRcid: String? = null

    private var visionCid: String? = null
    private var visionRid: String? = null
    private var visionRcid: String? = null

    private var cursorCid: String? = null
    private var cursorRid: String? = null
    private var cursorRcid: String? = null

    private var activeTaskJob: Job? = null
    private var screenCaptureJob: Job? = null

    private val screenRingBuffer = ArrayDeque<Pair<Long, ByteArray>>()
    private var modelsInitialized = false

    fun syncAvailableModels(models: List<DiscoveredModel>, fallbackSelected: DiscoveredModel?) {
        if (models.isEmpty() || modelsInitialized) return
        modelsInitialized = true

        val hydrogen = models.firstOrNull {
            it.displayName.contains("hydrogen", ignoreCase = true) ||
                it.shortName.contains("hydrogen", ignoreCase = true) ||
                it.id.contains("hydrogen", ignoreCase = true)
        } ?: models.firstOrNull {
            it.displayName.contains("flash", ignoreCase = true) ||
                it.shortName.contains("flash", ignoreCase = true)
        } ?: models.minByOrNull { it.tierCode } ?: fallbackSelected

        val neonOrPro = models.firstOrNull {
            it.displayName.contains("pro", ignoreCase = true) ||
                it.displayName.contains("neon", ignoreCase = true) ||
                it.shortName.contains("neon", ignoreCase = true)
        } ?: fallbackSelected ?: models.firstOrNull()

        val visionModel = models.firstOrNull {
            it.displayName.contains("neon", ignoreCase = true) ||
                it.displayName.contains("flash", ignoreCase = true)
        } ?: neonOrPro

        _state.update {
            it.copy(
                coordinatorConfig = AgentModelConfig(model = neonOrPro, thinkingLevel = 4),
                visionConfig = AgentModelConfig(model = visionModel, thinkingLevel = 1),
                cursorConfig = AgentModelConfig(model = hydrogen, thinkingLevel = 0)
            )
        }
    }

    fun updateCoordinatorConfig(model: DiscoveredModel?, thinkingLevel: Int?) {
        _state.update { it.copy(coordinatorConfig = AgentModelConfig(model, thinkingLevel)) }
    }

    fun updateVisionConfig(model: DiscoveredModel?, thinkingLevel: Int?) {
        _state.update { it.copy(visionConfig = AgentModelConfig(model, thinkingLevel)) }
    }

    fun updateCursorConfig(model: DiscoveredModel?, thinkingLevel: Int?) {
        _state.update { it.copy(cursorConfig = AgentModelConfig(model, thinkingLevel)) }
    }

    fun setMode(mode: LiveCaptureMode) {
        if (_state.value.mode == mode) return
        stopScreenRingCapture()
        _state.update {
            it.copy(
                mode = mode,
                highlights = emptyList(),
                bufferSeconds = 0,
                statusText = if (mode == LiveCaptureMode.CAMERA) {
                    "Режим камеры (буфер до 60 сек)"
                } else {
                    "Режим трансляции экрана (Shizuku)"
                }
            )
        }
        if (mode == LiveCaptureMode.SCREEN_SHARE) {
            startScreenRingCapture()
        }
    }

    fun setCursorAgentEnabled(enabled: Boolean) {
        _state.update {
            it.copy(
                cursorAgentEnabled = enabled,
                cursorVisible = enabled && it.mode == LiveCaptureMode.SCREEN_SHARE
            )
        }
        appendLog(if (enabled) "Курсор-агент включён (системная мышь Android)" else "Курсор-агент выключен")
    }

    fun updateBufferSeconds(seconds: Int) {
        _state.update { it.copy(bufferSeconds = seconds.coerceIn(0, 60)) }
    }

    fun startScreenRingCapture() {
        stopScreenRingCapture()
        if (shizukuBridge.refreshStatus() != ShizukuStatus.READY) {
            _state.update { it.copy(statusText = "Подключи Shizuku для захвата экрана") }
            return
        }
        screenCaptureJob = scope.launch {
            val cacheDir = File(context.cacheDir, "live_screen").apply { mkdirs() }
            val tempPng = File(cacheDir, "frame.png")
            while (isActive && _state.value.mode == LiveCaptureMode.SCREEN_SHARE) {
                val res = shizukuBridge.captureScreenPng(tempPng)
                res.onSuccess { file ->
                    val scaledJpeg = withContext(Dispatchers.IO) {
                        compressScreenToJpeg(file, maxWidth = 720, quality = 74)
                    }
                    if (scaledJpeg != null) {
                        val (bmp, jpegBytes) = scaledJpeg
                        val now = System.currentTimeMillis()
                        synchronized(screenRingBuffer) {
                            screenRingBuffer.addLast(now to jpegBytes)
                            while (screenRingBuffer.size > 30 ||
                                (screenRingBuffer.isNotEmpty() && now - screenRingBuffer.first().first > 60_000L)
                            ) {
                                screenRingBuffer.removeFirst()
                            }
                        }
                        val spanSec = synchronized(screenRingBuffer) {
                            if (screenRingBuffer.size < 2) 2
                            else ((screenRingBuffer.last().first - screenRingBuffer.first().first) / 1000L).toInt().coerceIn(1, 60)
                        }
                        _state.update {
                            it.copy(
                                latestScreenBitmap = bmp,
                                bufferSeconds = spanSec
                            )
                        }
                    }
                }
                delay(1800L)
            }
        }
    }

    fun stopScreenRingCapture() {
        screenCaptureJob?.cancel()
        screenCaptureJob = null
    }

    fun stopAll() {
        activeTaskJob?.cancel()
        activeTaskJob = null
        ttsController.stop()
        _state.update {
            it.copy(
                isRunning = false,
                activeAgent = LiveAgentRole.IDLE,
                cursorClicking = false,
                statusText = "Остановлено"
            )
        }
        appendLog("Остановлено пользователем")
    }

    fun submitLiveTurn(
        userPrompt: String = "",
        audioFile: File? = null,
        cameraVideoFile: File? = null,
        ttsVoiceName: String = "",
        voiceLanguage: String = "ru-RU"
    ) {
        activeTaskJob?.cancel()
        ttsController.stop()

        activeTaskJob = scope.launch {
            try {
                _state.update {
                    it.copy(
                        isRunning = true,
                        stepCount = 0,
                        activeAgent = LiveAgentRole.COORDINATOR,
                        statusText = "Диспетчер принимает задачу..."
                    )
                }

                val st = _state.value
                val useCursorLoop = st.cursorAgentEnabled && shizukuBridge.refreshStatus() == ShizukuStatus.READY

                if (useCursorLoop) {
                    runAutonomousThreeAgentLoop(
                        initialGoal = userPrompt,
                        audioFile = audioFile,
                        cameraVideoFile = cameraVideoFile,
                        ttsVoiceName = ttsVoiceName,
                        voiceLanguage = voiceLanguage
                    )
                } else {
                    runSingleVisionTurn(
                        userPrompt = userPrompt,
                        audioFile = audioFile,
                        cameraVideoFile = cameraVideoFile,
                        ttsVoiceName = ttsVoiceName,
                        voiceLanguage = voiceLanguage
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                val msg = e.message ?: "Ошибка Live-сессии"
                appendLog("Ошибка: $msg")
                _state.update {
                    it.copy(
                        isRunning = false,
                        activeAgent = LiveAgentRole.IDLE,
                        statusText = msg
                    )
                }
            } finally {
                withContext(Dispatchers.IO) {
                    runCatching { audioFile?.delete() }
                    runCatching { cameraVideoFile?.delete() }
                }
            }
        }
    }

    private suspend fun callAgentModel(
        role: LiveAgentRole,
        config: AgentModelConfig,
        prompt: String,
        attachments: List<Pair<String, String>> = emptyList()
    ): String {
        _state.update {
            it.copy(
                activeAgent = role,
                requestsCount = it.requestsCount + 1
            )
        }
        val (cid, rid, rcid) = when (role) {
            LiveAgentRole.COORDINATOR -> Triple(coordCid, coordRid, coordRcid)
            LiveAgentRole.VISION -> Triple(visionCid, visionRid, visionRcid)
            LiveAgentRole.CURSOR -> Triple(cursorCid, cursorRid, cursorRcid)
            LiveAgentRole.IDLE -> Triple(null, null, null)
        }

        var fullReply = ""
        webClient.streamGenerate(
            prompt = prompt,
            cid = cid,
            rid = rid,
            rcid = rcid,
            model = config.model,
            uploadedAttachments = attachments,
            isTemporaryChat = true,
            thinkingLevelOverride = config.thinkingLevel
        ).collect { chunk ->
            when (role) {
                LiveAgentRole.COORDINATOR -> {
                    if (!chunk.cid.isNullOrBlank()) coordCid = chunk.cid
                    if (!chunk.rid.isNullOrBlank()) coordRid = chunk.rid
                    if (!chunk.rcid.isNullOrBlank()) coordRcid = chunk.rcid
                }
                LiveAgentRole.VISION -> {
                    if (!chunk.cid.isNullOrBlank()) visionCid = chunk.cid
                    if (!chunk.rid.isNullOrBlank()) visionRid = chunk.rid
                    if (!chunk.rcid.isNullOrBlank()) visionRcid = chunk.rcid
                }
                LiveAgentRole.CURSOR -> {
                    if (!chunk.cid.isNullOrBlank()) cursorCid = chunk.cid
                    if (!chunk.rid.isNullOrBlank()) cursorRid = chunk.rid
                    if (!chunk.rcid.isNullOrBlank()) cursorRcid = chunk.rcid
                }
                LiveAgentRole.IDLE -> Unit
            }
            if (chunk.text.isNotEmpty()) fullReply = chunk.text
        }
        return fullReply
    }

    private suspend fun runSingleVisionTurn(
        userPrompt: String,
        audioFile: File?,
        cameraVideoFile: File?,
        ttsVoiceName: String,
        voiceLanguage: String
    ) {
        val visionCfg = _state.value.visionConfig
        _state.update {
            it.copy(
                activeAgent = LiveAgentRole.VISION,
                statusText = "Видео-агент (${visionCfg.model?.shortName ?: "Авто"}) загружает буфер..."
            )
        }

        val attachments = mutableListOf<Pair<String, String>>()
        if (_state.value.mode == LiveCaptureMode.CAMERA && cameraVideoFile != null && cameraVideoFile.exists() && cameraVideoFile.length() > 2048L) {
            val bytes = withContext(Dispatchers.IO) { cameraVideoFile.readBytes() }
            withContext(Dispatchers.IO) {
                webClient.uploadFile(bytes, "live_camera_60s.mp4", "video/mp4")
            }.onSuccess { url ->
                attachments += (url to "live_camera_60s.mp4")
                appendLog("Видео-агент: ролик камеры (${bytes.size / 1024} КБ)")
            }
        } else if (_state.value.mode == LiveCaptureMode.SCREEN_SHARE) {
            val screenBytes = buildLatestScreenJpeg()
            if (screenBytes != null) {
                withContext(Dispatchers.IO) {
                    webClient.uploadFile(screenBytes, "live_screen.jpg", "image/jpeg")
                }.onSuccess { url ->
                    attachments += (url to "live_screen.jpg")
                    appendLog("Видео-агент: кадр экрана (${screenBytes.size / 1024} КБ)")
                }
            }
        }

        if (audioFile != null && audioFile.exists() && audioFile.length() > 1024L) {
            val audioBytes = withContext(Dispatchers.IO) { audioFile.readBytes() }
            withContext(Dispatchers.IO) {
                webClient.uploadFile(audioBytes, audioFile.name, "audio/mp4")
            }.onSuccess { url ->
                attachments += (url to audioFile.name)
            }
        }

        val modeDesc = if (_state.value.mode == LiveCaptureMode.CAMERA) {
            "видео с камеры пользователя (последняя минута)"
        } else {
            "экран устройства пользователя"
        }

        val fullPrompt = buildString {
            appendLine("Ты — Видео-агент в Live-режиме Nimbus. Перед тобой $modeDesc.")
            appendLine("Отвечай кратко и живо (ответ будет озвучен голосом).")
            appendLine("Если нужно выделить объект или элемент экрана, добавь в конце теги:")
            appendLine("[[HIGHLIGHT:x1,y1,x2,y2|Подпись]] (координаты 0..1000).")
            if (userPrompt.isNotBlank()) {
                appendLine("Запрос пользователя: $userPrompt")
            } else {
                appendLine("Прослушай прикреплённое аудио пользователя и ответь на него по видео/экрану.")
            }
        }

        _state.update { it.copy(statusText = "Видео-агент анализирует...") }
        val fullReply = callAgentModel(
            role = LiveAgentRole.VISION,
            config = visionCfg,
            prompt = fullPrompt,
            attachments = attachments
        )

        val parsedHighlights = parseHighlights(fullReply)
        val cleanSpoken = stripControlTags(fullReply)

        _state.update {
            it.copy(
                isRunning = false,
                activeAgent = LiveAgentRole.IDLE,
                highlights = parsedHighlights,
                lastReply = cleanSpoken,
                statusText = if (parsedHighlights.isNotEmpty()) "Выделено: ${parsedHighlights.size}" else "Готово"
            )
        }

        if (cleanSpoken.isNotBlank()) {
            ttsController.speakWithGeminiOrLocal(
                text = cleanSpoken,
                preferredVoiceName = ttsVoiceName,
                languageTag = voiceLanguage,
                webClient = webClient
            )
        }
    }

    /**
     * Fully autonomous 3-Agent Loop — NO hardcoded cooldowns and NO hardcoded 5-step limit!
     * Coordinator decides itself when to call Vision, when to delegate to Cursor (Hydrogen, no thinking),
     * when to [[WAIT:ms]], and when to finish with [[DONE]]. Stops immediately on user Stop.
     */
    private suspend fun runAutonomousThreeAgentLoop(
        initialGoal: String,
        audioFile: File?,
        cameraVideoFile: File?,
        ttsVoiceName: String,
        voiceLanguage: String
    ) {
        val (screenW, screenH) = shizukuBridge.getScreenSize()
        var audioAttachment: Pair<String, String>? = null
        if (audioFile != null && audioFile.exists() && audioFile.length() > 1024L) {
            val audioBytes = withContext(Dispatchers.IO) { audioFile.readBytes() }
            withContext(Dispatchers.IO) {
                webClient.uploadFile(audioBytes, audioFile.name, "audio/mp4")
            }.onSuccess { url -> audioAttachment = url to audioFile.name }
        }

        val goalText = initialGoal.ifBlank { "Выполни голосовую команду пользователя из аудио" }
        var lastVisionReport = ""
        var lastCursorResult = ""
        var step = 0

        appendLog("Диспетчер: старт автономной задачи (реальная мышь Android)")

        while (scope.isActive) {
            step += 1
            val st = _state.value
            val coordCfg = st.coordinatorConfig
            val visionCfg = st.visionConfig
            val cursorCfg = st.cursorConfig

            _state.update {
                it.copy(
                    stepCount = step,
                    activeAgent = LiveAgentRole.COORDINATOR,
                    statusText = "Шаг $step · Диспетчер (${coordCfg.model?.shortName ?: "Авто"}) решает..."
                )
            }

            val uiDump = shizukuBridge.dumpUiHierarchyCompact(maxNodes = 48).getOrDefault("(UI недоступен)")
            val coordAttachments = mutableListOf<Pair<String, String>>()
            if (step == 1 && audioAttachment != null) {
                coordAttachments += audioAttachment!!
            }

            val coordPrompt = buildString {
                appendLine("Ты — Агент 3 (Диспетчер) 3-агентной системы управления Android через реальную системную мышь и клавиатуру Shizuku (экран ${screenW}x${screenH}).")
                appendLine("Цель пользователя: $goalText (шаг $step).")
                appendLine("Текущее UI-дерево экрана:")
                appendLine(uiDump)
                if (lastVisionReport.isNotBlank()) {
                    appendLine("Отчёт Агента 1 (Видео/Зрение): $lastVisionReport")
                }
                if (lastCursorResult.isNotBlank()) {
                    appendLine("Результат Агента 2 (Курсор): $lastCursorResult")
                }
                appendLine()
                appendLine("Ты САМ управляешь темпом, паузами и лимитами. Выбери нужные команды:")
                appendLine("- [[CALL_VISION:что проверить на экране/видео]] — вызвать Агента 1 (только если UI-дерева недостаточно и нужно реально увидеть экран/видео).")
                appendLine("- [[CALL_CURSOR:точные инструкции что нажать/ввести/проскроллить]] — передать задачу Агенту 2 (Hydrogen без раздумий, исполняет мгновенно реальной мышью).")
                appendLine("- Или можешь сразу выдать [[CURSOR:TAP:x,y]], [[CURSOR:MOVE:x,y]], [[CURSOR:SWIPE:x1,y1,x2,y2]], [[CURSOR:SCROLL:x,y,dy]], [[CURSOR:TYPE:текст]], [[CURSOR:KEY:код]], [[ADB:команда]], [[HIGHLIGHT:x1,y1,x2,y2|Подпись]].")
                appendLine("- [[WAIT:мс]] — если нужно подождать загрузку интерфейса (решай сам).")
                appendLine("- [[DONE]] — когда цель выполнена (напиши краткий голосовой итог пользователю).")
            }

            val coordReply = callAgentModel(
                role = LiveAgentRole.COORDINATOR,
                config = coordCfg,
                prompt = coordPrompt,
                attachments = coordAttachments
            )

            val coordHighlights = parseHighlights(coordReply)
            if (coordHighlights.isNotEmpty()) {
                _state.update { it.copy(highlights = coordHighlights) }
            }

            val visionCallQuery = CALL_VISION_REGEX.find(coordReply)?.groupValues?.get(1)?.trim()
            val cursorCallTask = CALL_CURSOR_REGEX.find(coordReply)?.groupValues?.get(1)?.trim()
            val directActions = parseCursorActions(coordReply)
            val isDone = coordReply.contains("[[DONE]]", ignoreCase = true)
            val cleanReply = stripControlTags(coordReply)

            if (cleanReply.isNotBlank()) {
                _state.update { it.copy(lastReply = cleanReply) }
            }

            // 1. If Coordinator requested Vision Agent (Agent 1)
            if (!visionCallQuery.isNullOrBlank()) {
                _state.update {
                    it.copy(
                        activeAgent = LiveAgentRole.VISION,
                        statusText = "Шаг $step · Видео-агент (${visionCfg.model?.shortName ?: "Авто"}) смотрит..."
                    )
                }
                val visionAttachments = mutableListOf<Pair<String, String>>()
                val latestJpeg = buildLatestScreenJpeg()
                if (latestJpeg != null) {
                    withContext(Dispatchers.IO) {
                        webClient.uploadFile(latestJpeg, "vision_step_$step.jpg", "image/jpeg")
                    }.onSuccess { url -> visionAttachments += (url to "vision_step_$step.jpg") }
                } else if (cameraVideoFile != null && cameraVideoFile.exists()) {
                    val bytes = withContext(Dispatchers.IO) { cameraVideoFile.readBytes() }
                    withContext(Dispatchers.IO) {
                        webClient.uploadFile(bytes, "vision_cam.mp4", "video/mp4")
                    }.onSuccess { url -> visionAttachments += (url to "vision_cam.mp4") }
                }

                val visionPrompt = buildString {
                    appendLine("Ты — Агент 1 (Видео и зрение). Диспетчер просит проверить:")
                    appendLine(visionCallQuery)
                    appendLine("Ответь максимально кратко и точно с координатами (0..1000) и при необходимости добавь [[HIGHLIGHT:x1,y1,x2,y2|Подпись]].")
                }
                val visionReply = callAgentModel(
                    role = LiveAgentRole.VISION,
                    config = visionCfg,
                    prompt = visionPrompt,
                    attachments = visionAttachments
                )
                val vHighlights = parseHighlights(visionReply)
                if (vHighlights.isNotEmpty()) {
                    _state.update { it.copy(highlights = vHighlights) }
                }
                lastVisionReport = stripControlTags(visionReply)
                appendLog("Видео-агент: ${lastVisionReport.take(72)}")
            } else {
                lastVisionReport = ""
            }

            // 2. If Coordinator delegated to Cursor Executor (Agent 2 — Hydrogen, NO thinking)
            val actionsToExecute = mutableListOf<CursorAction>()
            actionsToExecute += directActions

            if (!cursorCallTask.isNullOrBlank()) {
                _state.update {
                    it.copy(
                        activeAgent = LiveAgentRole.CURSOR,
                        statusText = "Шаг $step · Курсор (${cursorCfg.model?.shortName ?: "Hydrogen"}, ${cursorCfg.thinkingLabel()})..."
                    )
                }
                val cursorPrompt = buildString {
                    appendLine("Ты — Агент 2 (быстрый исполнитель курсора и клавиатуры Android, экран ${screenW}x${screenH}).")
                    appendLine("UI-элементы:\n$uiDump")
                    appendLine("Приказ Диспетчера: $cursorCallTask")
                    appendLine("Выдай ТОЛЬКО последовательность тегов действий без лишнего текста:")
                    appendLine("[[CURSOR:MOVE:x,y]] [[CURSOR:TAP:x,y]] [[CURSOR:SWIPE:x1,y1,x2,y2]] [[CURSOR:SCROLL:x,y,dy]] [[CURSOR:TYPE:текст]] [[CURSOR:KEY:код]] [[ADB:команда]] [[WAIT:мс]]")
                    appendLine("Координаты от 0 до 1000.")
                }
                val cursorReply = callAgentModel(
                    role = LiveAgentRole.CURSOR,
                    config = cursorCfg,
                    prompt = cursorPrompt
                )
                actionsToExecute += parseCursorActions(cursorReply)
            }

            // 3. Execute real OS mouse & keyboard actions via ShizukuBridge
            if (actionsToExecute.isNotEmpty()) {
                _state.update {
                    it.copy(
                        activeAgent = LiveAgentRole.CURSOR,
                        cursorVisible = true,
                        statusText = "Шаг $step · Мышь выполняет действий: ${actionsToExecute.size}"
                    )
                }
                lastCursorResult = executeCursorBatch(actionsToExecute, screenW, screenH)
            } else {
                lastCursorResult = "Действий курсора не требовалось"
            }

            if (isDone || (visionCallQuery.isNullOrBlank() && cursorCallTask.isNullOrBlank() && actionsToExecute.isEmpty())) {
                appendLog("Диспетчер завершил задачу на шаге $step")
                _state.update {
                    it.copy(
                        isRunning = false,
                        activeAgent = LiveAgentRole.IDLE,
                        cursorClicking = false,
                        statusText = "Готово (шагов: $step)"
                    )
                }
                if (cleanReply.isNotBlank()) {
                    ttsController.speakWithGeminiOrLocal(
                        text = cleanReply,
                        preferredVoiceName = ttsVoiceName,
                        languageTag = voiceLanguage,
                        webClient = webClient
                    )
                }
                return
            }
        }
    }

    private suspend fun executeCursorBatch(actions: List<CursorAction>, screenW: Int, screenH: Int): String {
        val summary = mutableListOf<String>()
        for (act in actions) {
            when (act) {
                is CursorAction.Move -> {
                    val px = (act.normX * screenW).toInt().coerceIn(0, screenW)
                    val py = (act.normY * screenH).toInt().coerceIn(0, screenH)
                    _state.update { it.copy(cursorNormX = act.normX, cursorNormY = act.normY) }
                    shizukuBridge.moveMouse(px, py)
                    summary += "move($px,$py)"
                    appendLog("Мышь: move ($px, $py)")
                }
                is CursorAction.Tap -> {
                    val px = (act.normX * screenW).toInt().coerceIn(0, screenW)
                    val py = (act.normY * screenH).toInt().coerceIn(0, screenH)
                    _state.update { it.copy(cursorNormX = act.normX, cursorNormY = act.normY, cursorClicking = true) }
                    shizukuBridge.tap(px, py)
                    summary += "click($px,$py)"
                    appendLog("Мышь: click ($px, $py)")
                    delay(120L)
                    _state.update { it.copy(cursorClicking = false) }
                }
                is CursorAction.Swipe -> {
                    val x1 = (act.x1 * screenW).toInt().coerceIn(0, screenW)
                    val y1 = (act.y1 * screenH).toInt().coerceIn(0, screenH)
                    val x2 = (act.x2 * screenW).toInt().coerceIn(0, screenW)
                    val y2 = (act.y2 * screenH).toInt().coerceIn(0, screenH)
                    _state.update { it.copy(cursorNormX = act.x2, cursorNormY = act.y2, cursorClicking = true) }
                    shizukuBridge.swipe(x1, y1, x2, y2, act.durationMs)
                    summary += "drag($x1,$y1->$x2,$y2)"
                    appendLog("Мышь: drag ($x1,$y1)->($x2,$y2)")
                    delay(120L)
                    _state.update { it.copy(cursorClicking = false) }
                }
                is CursorAction.Scroll -> {
                    val px = (act.normX * screenW).toInt().coerceIn(0, screenW)
                    val py = (act.normY * screenH).toInt().coerceIn(0, screenH)
                    _state.update { it.copy(cursorNormX = act.normX, cursorNormY = act.normY) }
                    shizukuBridge.scroll(px, py, act.vscroll)
                    summary += "scroll(${act.vscroll})"
                    appendLog("Мышь: scroll ${act.vscroll} @ ($px,$py)")
                }
                is CursorAction.Type -> {
                    shizukuBridge.typeText(act.text)
                    summary += "type(${act.text.take(20)})"
                    appendLog("Клавиатура: «${act.text.take(32)}»")
                }
                is CursorAction.Key -> {
                    shizukuBridge.keyEvent(act.keyCode)
                    summary += "key(${act.keyCode})"
                    appendLog("Клавиша: keyevent ${act.keyCode}")
                }
                is CursorAction.Adb -> {
                    val res = shizukuBridge.runShell(act.command).getOrElse { it.message ?: "err" }
                    summary += "adb(${act.command.take(24)})"
                    appendLog("ADB: ${act.command.take(36)} -> ${res.take(40)}")
                }
                is CursorAction.Wait -> {
                    val ms = act.ms.coerceIn(50L, 15000L)
                    appendLog("Пауза по решению агента: ${ms} мс")
                    delay(ms)
                    summary += "wait(${ms}ms)"
                }
            }
        }
        return summary.joinToString(", ")
    }

    private fun buildLatestScreenJpeg(): ByteArray? {
        val frames = synchronized(screenRingBuffer) { screenRingBuffer.toList() }
        return frames.lastOrNull()?.second
    }

    private fun compressScreenToJpeg(pngFile: File, maxWidth: Int, quality: Int): Pair<Bitmap, ByteArray>? {
        return runCatching {
            val src = BitmapFactory.decodeFile(pngFile.absolutePath) ?: return null
            val scale = if (src.width > maxWidth) maxWidth.toFloat() / src.width.toFloat() else 1f
            val targetW = (src.width * scale).toInt().coerceAtLeast(1)
            val targetH = (src.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 0.99f) {
                Bitmap.createScaledBitmap(src, targetW, targetH, true).also { src.recycle() }
            } else {
                src
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            scaled to out.toByteArray()
        }.getOrNull()
    }

    private fun appendLog(entry: String) {
        _state.update { st ->
            st.copy(actionLog = (st.actionLog + entry).takeLast(40))
        }
    }

    fun destroy() {
        stopScreenRingCapture()
        activeTaskJob?.cancel()
        shizukuBridge.detach()
        scope.cancel()
    }

    companion object {
        private val HIGHLIGHT_REGEX = Regex("""\[\[HIGHLIGHT:(\d+),(\d+),(\d+),(\d+)\|([^\]]+)]]""")
        private val CALL_VISION_REGEX = Regex("""\[\[CALL_VISION:([^\]]+)]]""", RegexOption.IGNORE_CASE)
        private val CALL_CURSOR_REGEX = Regex("""\[\[CALL_CURSOR:([^\]]+)]]""", RegexOption.IGNORE_CASE)
        private val MOVE_REGEX = Regex("""\[\[CURSOR:MOVE:(\d+),(\d+)]]""", RegexOption.IGNORE_CASE)
        private val TAP_REGEX = Regex("""\[\[CURSOR:TAP:(\d+),(\d+)]]""", RegexOption.IGNORE_CASE)
        private val SWIPE_REGEX = Regex("""\[\[CURSOR:SWIPE:(\d+),(\d+),(\d+),(\d+)]]""", RegexOption.IGNORE_CASE)
        private val SCROLL_REGEX = Regex("""\[\[CURSOR:SCROLL:(\d+),(\d+),(-?\d+(?:\.\d+)?)]]""", RegexOption.IGNORE_CASE)
        private val TYPE_REGEX = Regex("""\[\[CURSOR:TYPE:([^\]]+)]]""", RegexOption.IGNORE_CASE)
        private val KEY_REGEX = Regex("""\[\[CURSOR:KEY:(\d+)]]""", RegexOption.IGNORE_CASE)
        private val ADB_REGEX = Regex("""\[\[ADB:([^\]]+)]]""", RegexOption.IGNORE_CASE)
        private val WAIT_REGEX = Regex("""\[\[WAIT:(\d+)]]""", RegexOption.IGNORE_CASE)
        private val ALL_CONTROL_TAGS = Regex("""\[\[(?:HIGHLIGHT|CURSOR|ADB|DONE|WAIT|CALL_VISION|CALL_CURSOR)[^\]]*]]""", RegexOption.IGNORE_CASE)

        fun parseHighlights(text: String): List<HighlightRegion> {
            return HIGHLIGHT_REGEX.findAll(text).mapNotNull { m ->
                val x1 = (m.groupValues[1].toFloatOrNull() ?: return@mapNotNull null) / 1000f
                val y1 = (m.groupValues[2].toFloatOrNull() ?: return@mapNotNull null) / 1000f
                val x2 = (m.groupValues[3].toFloatOrNull() ?: return@mapNotNull null) / 1000f
                val y2 = (m.groupValues[4].toFloatOrNull() ?: return@mapNotNull null) / 1000f
                val label = m.groupValues[5].trim()
                HighlightRegion(
                    x1 = minOf(x1, x2).coerceIn(0f, 1f),
                    y1 = minOf(y1, y2).coerceIn(0f, 1f),
                    x2 = maxOf(x1, x2).coerceIn(0f, 1f),
                    y2 = maxOf(y1, y2).coerceIn(0f, 1f),
                    label = label
                )
            }.toList()
        }

        fun parseCursorActions(text: String): List<CursorAction> {
            val indexed = mutableListOf<Pair<Int, CursorAction>>()
            MOVE_REGEX.findAll(text).forEach { m ->
                val x = (m.groupValues[1].toFloatOrNull() ?: 500f) / 1000f
                val y = (m.groupValues[2].toFloatOrNull() ?: 500f) / 1000f
                indexed += m.range.first to CursorAction.Move(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
            }
            TAP_REGEX.findAll(text).forEach { m ->
                val x = (m.groupValues[1].toFloatOrNull() ?: 500f) / 1000f
                val y = (m.groupValues[2].toFloatOrNull() ?: 500f) / 1000f
                indexed += m.range.first to CursorAction.Tap(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
            }
            SWIPE_REGEX.findAll(text).forEach { m ->
                val x1 = (m.groupValues[1].toFloatOrNull() ?: 500f) / 1000f
                val y1 = (m.groupValues[2].toFloatOrNull() ?: 700f) / 1000f
                val x2 = (m.groupValues[3].toFloatOrNull() ?: 500f) / 1000f
                val y2 = (m.groupValues[4].toFloatOrNull() ?: 300f) / 1000f
                indexed += m.range.first to CursorAction.Swipe(
                    x1.coerceIn(0f, 1f), y1.coerceIn(0f, 1f),
                    x2.coerceIn(0f, 1f), y2.coerceIn(0f, 1f)
                )
            }
            SCROLL_REGEX.findAll(text).forEach { m ->
                val x = (m.groupValues[1].toFloatOrNull() ?: 500f) / 1000f
                val y = (m.groupValues[2].toFloatOrNull() ?: 500f) / 1000f
                val dy = m.groupValues[3].toFloatOrNull() ?: -3f
                indexed += m.range.first to CursorAction.Scroll(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), dy)
            }
            TYPE_REGEX.findAll(text).forEach { m ->
                indexed += m.range.first to CursorAction.Type(m.groupValues[1].trim())
            }
            KEY_REGEX.findAll(text).forEach { m ->
                val code = m.groupValues[1].toIntOrNull() ?: return@forEach
                indexed += m.range.first to CursorAction.Key(code)
            }
            ADB_REGEX.findAll(text).forEach { m ->
                indexed += m.range.first to CursorAction.Adb(m.groupValues[1].trim())
            }
            WAIT_REGEX.findAll(text).forEach { m ->
                val ms = m.groupValues[1].toLongOrNull() ?: return@forEach
                indexed += m.range.first to CursorAction.Wait(ms)
            }
            return indexed.sortedBy { it.first }.map { it.second }
        }

        fun stripControlTags(text: String): String {
            return text.replace(ALL_CONTROL_TAGS, "").replace(Regex("\n{3,}"), "\n\n").trim()
        }
    }
}
