package app.altsquad.gemini.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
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
import java.security.MessageDigest

enum class LiveCaptureMode {
    CAMERA,
    SCREEN_SHARE
}

enum class LiveAgentRole(val label: String) {
    IDLE("Ожидание"),
    COORDINATOR("Агент 3 · Диспетчер"),
    VISION("Агент 1 · Видео и зрение"),
    CURSOR("Агент 2 · Курсор и ADB")
}

data class HighlightRegion(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val label: String
)

sealed interface CursorAction {
    data class Tap(val normX: Float, val normY: Float) : CursorAction
    data class Swipe(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val durationMs: Int = 300) : CursorAction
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
    val requestsCount: Int = 0,
    val maxAutoSteps: Int = 5,
    val actionLog: List<String> = emptyList()
)

/**
 * 3-Agent Rate-Limit-Conscious Live Engine:
 * - Agent 3 (Coordinator): Decides whether Vision needs a video/screen upload or if compact
 *   Shizuku UI hierarchy suffices, enforces cooldowns & step caps, and batches cursor actions.
 * - Agent 1 (Vision): Sends up to 60s rolling video/screen buffer + audio/prompt to Gemini,
 *   extracts [[HIGHLIGHT:...]] regions, and speaks replies via Gemini neural TTS.
 * - Agent 2 (Cursor/Keyboard Actuator): Animates the virtual cursor and executes batched
 *   ADB tap/swipe/type/key/shell actions through ShizukuBridge.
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

    private var liveCid: String? = null
    private var liveRid: String? = null
    private var liveRcid: String? = null

    private var activeTaskJob: Job? = null
    private var screenCaptureJob: Job? = null
    private var lastApiCallAtMs: Long = 0L
    private var lastScreenHash: String = ""

    // Rolling 60s screen frame ring buffer (up to 30 frames captured every ~2s)
    private val screenRingBuffer = ArrayDeque<Pair<Long, ByteArray>>()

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
                    "Режим трансляции экрана (через Shizuku)"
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
        appendLog(if (enabled) "Курсор-агент включён (3-агентный режим)" else "Курсор-агент выключен")
    }

    fun setMaxAutoSteps(steps: Int) {
        _state.update { it.copy(maxAutoSteps = steps.coerceIn(1, 8)) }
    }

    fun updateBufferSeconds(seconds: Int) {
        _state.update { it.copy(bufferSeconds = seconds.coerceIn(0, 60)) }
    }

    fun clearHighlights() {
        _state.update { it.copy(highlights = emptyList()) }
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
                        compressScreenToJpeg(file, maxWidth = 720, quality = 72)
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
                delay(2000L)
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
        appendLog("Сессия остановлена пользователем")
    }

    /**
     * Entry point handled by Agent 3 (Coordinator):
     * Accepts a text prompt and/or recorded audio file + optional rolling camera MP4 clip.
     */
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
                        activeAgent = LiveAgentRole.COORDINATOR,
                        statusText = "Диспетчер анализирует задачу..."
                    )
                }

                val st = _state.value
                val useCursorLoop = st.cursorAgentEnabled && shizukuBridge.refreshStatus() == ShizukuStatus.READY

                if (useCursorLoop) {
                    runThreeAgentCursorLoop(
                        initialGoal = userPrompt,
                        audioFile = audioFile,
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

    private suspend fun enforceRateLimitCooldown() {
        val elapsed = System.currentTimeMillis() - lastApiCallAtMs
        if (elapsed < MIN_COOLDOWN_MS) {
            val waitMs = MIN_COOLDOWN_MS - elapsed
            _state.update { it.copy(statusText = "Защита лимитов: пауза ${waitMs / 1000f}с...") }
            delay(waitMs)
        }
        lastApiCallAtMs = System.currentTimeMillis()
    }

    private suspend fun runSingleVisionTurn(
        userPrompt: String,
        audioFile: File?,
        cameraVideoFile: File?,
        ttsVoiceName: String,
        voiceLanguage: String
    ) {
        enforceRateLimitCooldown()
        _state.update {
            it.copy(
                activeAgent = LiveAgentRole.VISION,
                statusText = "Видео-агент загружает буфер..."
            )
        }

        val attachments = mutableListOf<Pair<String, String>>()

        // 1. Attach camera rolling video (up to 60s) or screen storyboard + latest frame
        if (_state.value.mode == LiveCaptureMode.CAMERA && cameraVideoFile != null && cameraVideoFile.exists() && cameraVideoFile.length() > 2048L) {
            val bytes = withContext(Dispatchers.IO) { cameraVideoFile.readBytes() }
            val uploaded = withContext(Dispatchers.IO) {
                webClient.uploadFile(bytes, "live_camera_60s.mp4", "video/mp4")
            }
            uploaded.onSuccess { url ->
                attachments += (url to "live_camera_60s.mp4")
                appendLog("Видео-агент: отправлен ролик камеры (${bytes.size / 1024} КБ)")
            }.onFailure { err ->
                appendLog("Не удалось загрузить видео: ${err.message}")
            }
        } else if (_state.value.mode == LiveCaptureMode.SCREEN_SHARE) {
            val screenBytes = buildLatestOrStoryboardJpeg()
            if (screenBytes != null) {
                val uploaded = withContext(Dispatchers.IO) {
                    webClient.uploadFile(screenBytes, "live_screen.jpg", "image/jpeg")
                }
                uploaded.onSuccess { url ->
                    attachments += (url to "live_screen.jpg")
                    appendLog("Видео-агент: отправлен кадр экрана (${screenBytes.size / 1024} КБ)")
                }
            }
        }

        // 2. Attach user voice audio if recorded
        if (audioFile != null && audioFile.exists() && audioFile.length() > 1024L) {
            val audioBytes = withContext(Dispatchers.IO) { audioFile.readBytes() }
            val uploaded = withContext(Dispatchers.IO) {
                webClient.uploadFile(audioBytes, audioFile.name, "audio/mp4")
            }
            uploaded.onSuccess { url ->
                attachments += (url to audioFile.name)
                appendLog("Отправлен голос пользователя (${audioBytes.size / 1024} КБ)")
            }
        }

        val modeDesc = if (_state.value.mode == LiveCaptureMode.CAMERA) {
            "видео с камеры пользователя (последняя минута)"
        } else {
            "экран устройства пользователя"
        }

        val fullPrompt = buildString {
            appendLine("Ты работаешь в Live-режиме Nimbus. Перед тобой $modeDesc.")
            appendLine("Отвечай кратко, живо и понятно (для озвучки голосом).")
            appendLine("Если нужно выделить объект на камере или элемент на экране, добавь в конце ответа теги в формате:")
            appendLine("[[HIGHLIGHT:x1,y1,x2,y2|Подпись]] (координаты от 0 до 1000).")
            if (userPrompt.isNotBlank()) {
                appendLine("Запрос пользователя: $userPrompt")
            } else {
                appendLine("Прослушай прикреплённое аудио пользователя и ответь на него, опираясь на видео/экран.")
            }
        }

        _state.update {
            it.copy(
                statusText = "Gemini анализирует видео...",
                requestsCount = it.requestsCount + 1
            )
        }

        var fullReply = ""
        webClient.streamGenerate(
            prompt = fullPrompt,
            cid = liveCid,
            rid = liveRid,
            rcid = liveRcid,
            model = null,
            uploadedAttachments = attachments,
            isTemporaryChat = true
        ).collect { chunk ->
            if (!chunk.cid.isNullOrBlank()) liveCid = chunk.cid
            if (!chunk.rid.isNullOrBlank()) liveRid = chunk.rid
            if (!chunk.rcid.isNullOrBlank()) liveRcid = chunk.rcid
            if (chunk.text.isNotEmpty()) {
                fullReply = chunk.text
            }
        }

        val parsedHighlights = parseHighlights(fullReply)
        val cleanSpoken = stripControlTags(fullReply)

        _state.update {
            it.copy(
                isRunning = false,
                activeAgent = LiveAgentRole.IDLE,
                highlights = parsedHighlights,
                lastReply = cleanSpoken,
                statusText = if (parsedHighlights.isNotEmpty()) {
                    "Выделено объектов: ${parsedHighlights.size}"
                } else {
                    "Готово"
                }
            )
        }

        if (parsedHighlights.isNotEmpty()) {
            appendLog("Выделены области: ${parsedHighlights.joinToString { it.label }}")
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
     * 3-Agent Rate-Limit-Conscious Autonomous Cursor Loop:
     * - Coordinator checks UI tree + screen diff hash first (avoids re-uploading unchanged frames).
     * - Requests a BATCH of cursor/keyboard/ADB actions per single Gemini call (cuts requests by 3-5x).
     * - Agent 2 animates virtual cursor & executes actions via Shizuku.
     * - Hard capped at maxAutoSteps + 3.5s cooldown between LLM calls.
     */
    private suspend fun runThreeAgentCursorLoop(
        initialGoal: String,
        audioFile: File?,
        ttsVoiceName: String,
        voiceLanguage: String
    ) {
        val (screenW, screenH) = shizukuBridge.getScreenSize()
        val maxSteps = _state.value.maxAutoSteps
        var audioAttachment: Pair<String, String>? = null

        if (audioFile != null && audioFile.exists() && audioFile.length() > 1024L) {
            val audioBytes = withContext(Dispatchers.IO) { audioFile.readBytes() }
            withContext(Dispatchers.IO) {
                webClient.uploadFile(audioBytes, audioFile.name, "audio/mp4")
            }.onSuccess { url ->
                audioAttachment = url to audioFile.name
            }
        }

        val goalText = initialGoal.ifBlank { "Выполни голосовую команду пользователя из прикреплённого аудио" }
        appendLog("Диспетчер: цель принята (макс. $maxSteps шагов)")

        for (step in 1..maxSteps) {
            enforceRateLimitCooldown()

            // Step A: Agent 3 (Coordinator) inspects UI tree + checks if screen visually changed
            _state.update {
                it.copy(
                    activeAgent = LiveAgentRole.COORDINATOR,
                    statusText = "Шаг $step/$maxSteps: Диспетчер читает экран и UI..."
                )
            }

            val uiDump = shizukuBridge.dumpUiHierarchyCompact(maxNodes = 40).getOrDefault("(UI недоступен)")
            val latestJpeg = buildLatestOrStoryboardJpeg()
            val currentHash = latestJpeg?.let { md5Short(it) }.orEmpty()
            val screenChanged = currentHash.isNotEmpty() && currentHash != lastScreenHash

            val stepAttachments = mutableListOf<Pair<String, String>>()
            if (step == 1 && audioAttachment != null) {
                stepAttachments += audioAttachment!!
            }

            // Only invoke Agent 1 (Vision upload) when screen changed or on step 1 -> saves rate limits!
            if (latestJpeg != null && (step == 1 || screenChanged)) {
                _state.update {
                    it.copy(
                        activeAgent = LiveAgentRole.VISION,
                        statusText = "Шаг $step/$maxSteps: Видео-агент отправляет кадр..."
                    )
                }
                withContext(Dispatchers.IO) {
                    webClient.uploadFile(latestJpeg, "screen_step_$step.jpg", "image/jpeg")
                }.onSuccess { url ->
                    stepAttachments += (url to "screen_step_$step.jpg")
                    lastScreenHash = currentHash
                }
            } else {
                appendLog("Диспетчер: экран не менялся, пропуск загрузки кадра (экономия лимитов)")
            }

            val prompt = buildString {
                appendLine("Ты — Диспетчер 3-агентной системы управления Android через Shizuku (экран ${screenW}x${screenH}).")
                appendLine("Цель: $goalText (шаг $step из $maxSteps).")
                appendLine("Компактное UI-дерево элементов экрана:")
                appendLine(uiDump)
                appendLine()
                appendLine("Верни короткий комментарий для пользователя и СПИСОК ПАКЕТНЫХ ДЕЙСТВИЙ (можно 1-4 действия за один ответ для экономии лимитов) в формате:")
                appendLine("[[HIGHLIGHT:x1,y1,x2,y2|Подпись]] (0..1000)")
                appendLine("[[CURSOR:TAP:x,y]] (0..1000)")
                appendLine("[[CURSOR:SWIPE:x1,y1,x2,y2]] (0..1000)")
                appendLine("[[CURSOR:TYPE:текст]]")
                appendLine("[[CURSOR:KEY:код]] (Back=4, Home=3, Enter=66)")
                appendLine("[[ADB:команда]] (безопасная shell-команда)")
                appendLine("Если цель выполнена, обязательно добавь [[DONE]].")
            }

            _state.update {
                it.copy(
                    activeAgent = LiveAgentRole.COORDINATOR,
                    statusText = "Шаг $step/$maxSteps: ожидание плана действий...",
                    requestsCount = it.requestsCount + 1
                )
            }

            var replyText = ""
            webClient.streamGenerate(
                prompt = prompt,
                cid = liveCid,
                rid = liveRid,
                rcid = liveRcid,
                model = null,
                uploadedAttachments = stepAttachments,
                isTemporaryChat = true
            ).collect { chunk ->
                if (!chunk.cid.isNullOrBlank()) liveCid = chunk.cid
                if (!chunk.rid.isNullOrBlank()) liveRid = chunk.rid
                if (!chunk.rcid.isNullOrBlank()) liveRcid = chunk.rcid
                if (chunk.text.isNotEmpty()) replyText = chunk.text
            }

            val highlights = parseHighlights(replyText)
            val actions = parseCursorActions(replyText)
            val isDone = replyText.contains("[[DONE]]", ignoreCase = true) || actions.isEmpty()
            val cleanReply = stripControlTags(replyText)

            _state.update {
                it.copy(
                    highlights = highlights,
                    lastReply = cleanReply
                )
            }

            // Step B: Agent 2 (Cursor & Keyboard Actuator) executes the batch via Shizuku
            if (actions.isNotEmpty()) {
                _state.update {
                    it.copy(
                        activeAgent = LiveAgentRole.CURSOR,
                        cursorVisible = true,
                        statusText = "Курсор-агент выполняет действий: ${actions.size}..."
                    )
                }
                executeCursorBatch(actions, screenW, screenH)
            }

            if (isDone) {
                appendLog("Диспетчер: цель завершена на шаге $step")
                _state.update {
                    it.copy(
                        isRunning = false,
                        activeAgent = LiveAgentRole.IDLE,
                        cursorClicking = false,
                        statusText = "Выполнено"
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

            delay(900L)
        }

        _state.update {
            it.copy(
                isRunning = false,
                activeAgent = LiveAgentRole.IDLE,
                cursorClicking = false,
                statusText = "Достигнут лимит шагов ($maxSteps)"
            )
        }
        appendLog("Остановлено по лимиту шагов ($maxSteps) для защиты квоты Gemini")
    }

    private suspend fun executeCursorBatch(actions: List<CursorAction>, screenW: Int, screenH: Int) {
        for (act in actions) {
            when (act) {
                is CursorAction.Tap -> {
                    val px = (act.normX * screenW).toInt().coerceIn(0, screenW)
                    val py = (act.normY * screenH).toInt().coerceIn(0, screenH)
                    _state.update {
                        it.copy(cursorNormX = act.normX, cursorNormY = act.normY, cursorClicking = true)
                    }
                    delay(260L)
                    shizukuBridge.tap(px, py)
                    appendLog("Курсор: tap ($px, $py)")
                    delay(180L)
                    _state.update { it.copy(cursorClicking = false) }
                }
                is CursorAction.Swipe -> {
                    val x1 = (act.x1 * screenW).toInt().coerceIn(0, screenW)
                    val y1 = (act.y1 * screenH).toInt().coerceIn(0, screenH)
                    val x2 = (act.x2 * screenW).toInt().coerceIn(0, screenW)
                    val y2 = (act.y2 * screenH).toInt().coerceIn(0, screenH)
                    _state.update { it.copy(cursorNormX = act.x1, cursorNormY = act.y1, cursorClicking = true) }
                    delay(180L)
                    _state.update { it.copy(cursorNormX = act.x2, cursorNormY = act.y2) }
                    shizukuBridge.swipe(x1, y1, x2, y2, act.durationMs)
                    appendLog("Курсор: swipe ($x1,$y1)->($x2,$y2)")
                    delay(260L)
                    _state.update { it.copy(cursorClicking = false) }
                }
                is CursorAction.Type -> {
                    shizukuBridge.typeText(act.text)
                    appendLog("Клавиатура: «${act.text.take(32)}»")
                    delay(240L)
                }
                is CursorAction.Key -> {
                    shizukuBridge.keyEvent(act.keyCode)
                    appendLog("Клавиша: keyevent ${act.keyCode}")
                    delay(220L)
                }
                is CursorAction.Adb -> {
                    val res = shizukuBridge.runShell(act.command).getOrElse { it.message ?: "err" }
                    appendLog("ADB: ${act.command.take(40)} -> ${res.take(48)}")
                    delay(260L)
                }
                is CursorAction.Wait -> {
                    delay(act.ms.coerceIn(100L, 4000L))
                }
            }
        }
    }

    private fun buildLatestOrStoryboardJpeg(): ByteArray? {
        val frames = synchronized(screenRingBuffer) { screenRingBuffer.toList() }
        if (frames.isEmpty()) return null
        // Return the latest full frame (compact ~720px JPEG) to keep upload fast & crisp
        return frames.last().second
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

    private fun md5Short(bytes: ByteArray): String {
        return runCatching {
            val digest = MessageDigest.getInstance("MD5").digest(bytes)
            digest.take(8).joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }

    private fun appendLog(entry: String) {
        _state.update { st ->
            st.copy(actionLog = (st.actionLog + entry).takeLast(30))
        }
    }

    fun destroy() {
        stopScreenRingCapture()
        activeTaskJob?.cancel()
        shizukuBridge.detach()
        scope.cancel()
    }

    companion object {
        private const val MIN_COOLDOWN_MS = 3500L

        private val HIGHLIGHT_REGEX = Regex("""\[\[HIGHLIGHT:(\d+),(\d+),(\d+),(\d+)\|([^\]]+)]]""")
        private val TAP_REGEX = Regex("""\[\[CURSOR:TAP:(\d+),(\d+)]]""", RegexOption.IGNORE_CASE)
        private val SWIPE_REGEX = Regex("""\[\[CURSOR:SWIPE:(\d+),(\d+),(\d+),(\d+)]]""", RegexOption.IGNORE_CASE)
        private val TYPE_REGEX = Regex("""\[\[CURSOR:TYPE:([^\]]+)]]""", RegexOption.IGNORE_CASE)
        private val KEY_REGEX = Regex("""\[\[CURSOR:KEY:(\d+)]]""", RegexOption.IGNORE_CASE)
        private val ADB_REGEX = Regex("""\[\[ADB:([^\]]+)]]""", RegexOption.IGNORE_CASE)
        private val ALL_CONTROL_TAGS = Regex("""\[\[(?:HIGHLIGHT|CURSOR|ADB|DONE)[^\]]*]]""", RegexOption.IGNORE_CASE)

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
                    x1.coerceIn(0f, 1f),
                    y1.coerceIn(0f, 1f),
                    x2.coerceIn(0f, 1f),
                    y2.coerceIn(0f, 1f)
                )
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
            return indexed.sortedBy { it.first }.map { it.second }
        }

        fun stripControlTags(text: String): String {
            return text.replace(ALL_CONTROL_TAGS, "").replace(Regex("\n{3,}"), "\n\n").trim()
        }
    }
}
