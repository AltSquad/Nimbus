package app.altsquad.gemini.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

/**
 * Dual-mode voice input controller:
 * 1. Tries external Android RecognitionService backends (skipping Nimbus's own stub) with a 2.2s
 *    readiness watchdog so silent Android 17 VoiceInteractionSession hangs never spin forever.
 * 2. If SpeechRecognizer fails, is unavailable, or hangs without becoming ready, seamlessly falls
 *    back to direct MediaRecorder (.m4a AAC) audio capture so Gemini natively hears the voice clip.
 */
class VoiceInputController(context: Context) {

    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null
    private var mediaRecorder: MediaRecorder? = null
    private var directAudioFile: File? = null
    private var isDirectRecording: Boolean = false
    private var directStartTimestampMs: Long = 0L
    private var speechDetectedInDirect: Boolean = false
    private var lastSpeechTimestampMs: Long = 0L
    private var ambientNoiseFloor: Float = 900f

    private var isDestroyed: Boolean = false
    private var sessionHandled: Boolean = false
    private var readyReceived: Boolean = false

    private var activeOnFinalResult: ((String) -> Unit)? = null
    private var activeOnAudioCaptured: ((File) -> Unit)? = null
    private var activeOnError: ((String) -> Unit)? = null
    private var activeLanguageTag: String = Locale.getDefault().toLanguageTag()

    private var candidateBackends: List<ComponentName?> = emptyList()
    private var currentBackendIndex: Int = 0

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isDirectAudioMode = MutableStateFlow(false)
    val isDirectAudioMode: StateFlow<Boolean> = _isDirectAudioMode.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val readinessWatchdog = Runnable {
        if (isDestroyed || sessionHandled || readyReceived || isDirectRecording) return@Runnable
        // Current SpeechRecognizer hung without firing onReadyForSpeech/onError -> try next backend or direct audio
        tryNextBackendOrFallback("Сервис распознавания не ответил")
    }

    private val amplitudePoller = object : Runnable {
        override fun run() {
            if (isDestroyed || !isDirectRecording) return
            val amp = runCatching { mediaRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
            val normalized = (amp / 18000f).coerceIn(0f, 1f)
            _rmsLevel.value = normalized

            val now = System.currentTimeMillis()
            val elapsed = now - directStartTimestampMs

            // Calibrate ambient room noise during the initial 450ms window
            if (elapsed < 450L && amp > 0) {
                ambientNoiseFloor = (ambientNoiseFloor * 0.72f + amp * 0.28f).coerceIn(420f, 2200f)
            }
            val speechThreshold = (ambientNoiseFloor * 1.85f).coerceIn(950f, 3600f)
            if (amp >= speechThreshold) {
                speechDetectedInDirect = true
                lastSpeechTimestampMs = now
            }

            when {
                elapsed >= MAX_DIRECT_AUDIO_MS -> {
                    finishDirectAudioCapture()
                    return
                }
                speechDetectedInDirect && elapsed >= 1200L && (now - lastSpeechTimestampMs) >= SILENCE_AUTO_STOP_MS -> {
                    finishDirectAudioCapture()
                    return
                }
                !speechDetectedInDirect && elapsed >= NO_SPEECH_TIMEOUT_MS -> {
                    stopListening()
                    return
                }
            }
            mainHandler.postDelayed(this, 85L)
        }
    }

    private fun resolveExternalRecognitionComponents(): List<ComponentName> {
        val intent = Intent(RecognitionService.SERVICE_INTERFACE)
        val services = runCatching {
            appContext.packageManager.queryIntentServices(intent, 0)
        }.getOrDefault(emptyList())
        val external = services
            .mapNotNull { it.serviceInfo }
            .filter { it.packageName != appContext.packageName }
        if (external.isEmpty()) return emptyList()
        val preferredOrder = listOf(
            "com.google.android.tts",
            "com.google.android.as",
            "com.google.android.googlequicksearchbox",
            "com.samsung.android.bixby.agent"
        )
        val sorted = external.sortedBy { info ->
            val idx = preferredOrder.indexOf(info.packageName)
            if (idx >= 0) idx else preferredOrder.size
        }
        return sorted.map { ComponentName(it.packageName, it.name) }
    }

    fun isRecognitionAvailable(): Boolean {
        if (resolveExternalRecognitionComponents().isNotEmpty()) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) }.getOrDefault(false)) {
                return true
            }
        }
        return runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false)
    }

    fun startListening(
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
        languageTag: String = Locale.getDefault().toLanguageTag(),
        onAudioCaptured: ((File) -> Unit)? = null,
        preferDirectAudio: Boolean = false
    ) {
        runOnMain {
            if (isDestroyed) return@runOnMain

            cancelTimers()
            releaseRecognizerInternal()
            releaseDirectRecorderInternal(deleteFile = true)

            sessionHandled = false
            readyReceived = false
            activeOnFinalResult = onFinalResult
            activeOnAudioCaptured = onAudioCaptured
            activeOnError = onError
            activeLanguageTag = languageTag.ifBlank { Locale.getDefault().toLanguageTag() }
            _partialText.value = ""
            _rmsLevel.value = 0f
            _isDirectAudioMode.value = false

            if (preferDirectAudio && onAudioCaptured != null) {
                startDirectAudioCaptureInternal()
                return@runOnMain
            }

            val externalList = resolveExternalRecognitionComponents()
            val backends = mutableListOf<ComponentName?>()
            backends.addAll(externalList)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) }.getOrDefault(false)
            ) {
                backends.add(null) // sentinel for on-device recognizer
            }
            if (backends.isEmpty() && onAudioCaptured != null) {
                startDirectAudioCaptureInternal()
                return@runOnMain
            }
            if (backends.isEmpty()) {
                sessionHandled = true
                _isListening.value = false
                onError("Распознавание речи недоступно на этом устройстве. Используйте ввод с клавиатуры.")
                return@runOnMain
            }

            candidateBackends = backends
            currentBackendIndex = 0
            startCurrentSpeechBackend()
        }
    }

    private fun startCurrentSpeechBackend() {
        if (isDestroyed || sessionHandled) return
        cancelTimers()
        releaseRecognizerInternal()
        readyReceived = false

        val component = candidateBackends.getOrNull(currentBackendIndex)
        val recognizer = runCatching {
            when {
                component != null ->
                    SpeechRecognizer.createSpeechRecognizer(appContext, component)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) ->
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                else ->
                    SpeechRecognizer.createSpeechRecognizer(appContext)
            }
        }.getOrNull()

        if (recognizer == null) {
            tryNextBackendOrFallback("Не удалось запустить сервис распознавания речи")
            return
        }

        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (isDestroyed || sessionHandled) return
                readyReceived = true
                mainHandler.removeCallbacks(readinessWatchdog)
                _isListening.value = true
            }

            override fun onBeginningOfSpeech() {
                if (isDestroyed || sessionHandled) return
                readyReceived = true
                mainHandler.removeCallbacks(readinessWatchdog)
                _isListening.value = true
            }

            override fun onRmsChanged(rmsdB: Float) {
                if (isDestroyed || sessionHandled) return
                readyReceived = true
                mainHandler.removeCallbacks(readinessWatchdog)
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                _rmsLevel.value = normalized
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (isDestroyed || sessionHandled) return
                _rmsLevel.value = 0f
            }

            override fun onError(error: Int) {
                if (isDestroyed || sessionHandled) return
                mainHandler.removeCallbacks(readinessWatchdog)

                val partialFallback = _partialText.value.trim()
                if ((error == SpeechRecognizer.ERROR_NO_MATCH ||
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                    partialFallback.isNotBlank()
                ) {
                    sessionHandled = true
                    _isListening.value = false
                    _rmsLevel.value = 0f
                    _partialText.value = ""
                    activeOnFinalResult?.invoke(partialFallback)
                    return
                }

                // If recognizer failed before speech was actually recognized, try next backend or direct audio capture
                val recoverableErrors = setOf(
                    SpeechRecognizer.ERROR_CLIENT,
                    SpeechRecognizer.ERROR_SERVER,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    SpeechRecognizer.ERROR_AUDIO,
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    ERROR_LANGUAGE_NOT_SUPPORTED,
                    ERROR_LANGUAGE_UNAVAILABLE
                )
                if (!readyReceived || error in recoverableErrors) {
                    tryNextBackendOrFallback(mapErrorMessage(error))
                    return
                }

                sessionHandled = true
                _isListening.value = false
                _rmsLevel.value = 0f
                _partialText.value = ""
                activeOnError?.invoke(mapErrorMessage(error))
            }

            override fun onResults(results: Bundle?) {
                if (isDestroyed || sessionHandled) return
                mainHandler.removeCallbacks(readinessWatchdog)
                sessionHandled = true
                _isListening.value = false
                _rmsLevel.value = 0f

                val recognized = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                    .ifBlank { _partialText.value.trim() }

                _partialText.value = ""
                if (recognized.isNotBlank()) {
                    activeOnFinalResult?.invoke(recognized)
                } else {
                    activeOnError?.invoke("Речь не распознана")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (isDestroyed || sessionHandled) return
                readyReceived = true
                mainHandler.removeCallbacks(readinessWatchdog)
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _partialText.value = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLanguageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeLanguageTag)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_AUTO_STOP_MS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2600L)
        }

        val started = runCatching {
            _isListening.value = true
            recognizer.startListening(intent)
        }.isSuccess

        if (!started) {
            tryNextBackendOrFallback("Не удалось начать запись голоса")
        } else {
            mainHandler.postDelayed(readinessWatchdog, READINESS_TIMEOUT_MS)
        }
    }

    private fun tryNextBackendOrFallback(lastError: String) {
        if (isDestroyed || sessionHandled) return
        currentBackendIndex += 1
        if (currentBackendIndex < candidateBackends.size) {
            startCurrentSpeechBackend()
            return
        }
        releaseRecognizerInternal()
        if (activeOnAudioCaptured != null) {
            startDirectAudioCaptureInternal()
        } else {
            sessionHandled = true
            _isListening.value = false
            _rmsLevel.value = 0f
            _partialText.value = ""
            activeOnError?.invoke(lastError)
        }
    }

    private fun startDirectAudioCaptureInternal() {
        if (isDestroyed || sessionHandled) return
        val dir = File(appContext.cacheDir, "voice_capture").apply { mkdirs() }
        val outFile = File(dir, "nimbus_voice_${System.currentTimeMillis()}.m4a")
        val recorder = runCatching {
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(appContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(16000)
            r.setAudioEncodingBitRate(48000)
            r.setAudioChannels(1)
            r.setOutputFile(outFile.absolutePath)
            r.prepare()
            r.start()
            r
        }.getOrNull()

        if (recorder == null) {
            runCatching { outFile.delete() }
            sessionHandled = true
            _isListening.value = false
            _isDirectAudioMode.value = false
            _rmsLevel.value = 0f
            activeOnError?.invoke("Не удалось открыть микрофон")
            return
        }

        mediaRecorder = recorder
        directAudioFile = outFile
        isDirectRecording = true
        directStartTimestampMs = System.currentTimeMillis()
        speechDetectedInDirect = false
        lastSpeechTimestampMs = directStartTimestampMs
        ambientNoiseFloor = 900f
        _isListening.value = true
        _isDirectAudioMode.value = true
        mainHandler.postDelayed(amplitudePoller, 85L)
    }

    private fun finishDirectAudioCapture() {
        if (!isDirectRecording) return
        cancelTimers()
        val elapsed = System.currentTimeMillis() - directStartTimestampMs
        val file = directAudioFile
        isDirectRecording = false
        _isDirectAudioMode.value = false
        _isListening.value = false
        _rmsLevel.value = 0f

        val stoppedOk = runCatching {
            mediaRecorder?.stop()
        }.isSuccess
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        directAudioFile = null

        sessionHandled = true
        val cb = activeOnAudioCaptured
        val errCb = activeOnError
        activeOnFinalResult = null
        activeOnAudioCaptured = null
        activeOnError = null

        if (stoppedOk && elapsed >= 350L && file != null && file.exists() && file.length() > 1024L && cb != null) {
            cb(file)
        } else {
            runCatching { file?.delete() }
            errCb?.invoke("Запись слишком короткая")
        }
    }

    /**
     * Signals the recognizer (or direct audio recorder) to finish capturing and deliver final results.
     */
    fun forceFinishAndDeliver() {
        runOnMain {
            if (isDestroyed || sessionHandled) return@runOnMain
            if (isDirectRecording) {
                finishDirectAudioCapture()
                return@runOnMain
            }
            _rmsLevel.value = 0f
            val recognizer = speechRecognizer
            if (recognizer != null) {
                val stopped = runCatching { recognizer.stopListening() }.isSuccess
                if (!stopped) {
                    deliverPartialFallbackIfAny()
                }
            } else {
                deliverPartialFallbackIfAny()
            }
        }
    }

    fun stopListening() {
        runOnMain {
            cancelTimers()
            if (isDirectRecording) {
                finishDirectAudioCapture()
                return@runOnMain
            }
            sessionHandled = true
            _isListening.value = false
            _isDirectAudioMode.value = false
            _rmsLevel.value = 0f
            _partialText.value = ""
            activeOnFinalResult = null
            activeOnAudioCaptured = null
            activeOnError = null
            runCatching {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            }
        }
    }

    fun destroy() {
        runOnMain {
            isDestroyed = true
            sessionHandled = true
            cancelTimers()
            _isListening.value = false
            _isDirectAudioMode.value = false
            _rmsLevel.value = 0f
            _partialText.value = ""
            activeOnFinalResult = null
            activeOnAudioCaptured = null
            activeOnError = null
            releaseRecognizerInternal()
            releaseDirectRecorderInternal(deleteFile = true)
        }
    }

    private fun cancelTimers() {
        mainHandler.removeCallbacks(readinessWatchdog)
        mainHandler.removeCallbacks(amplitudePoller)
    }

    private fun deliverPartialFallbackIfAny() {
        val fallback = _partialText.value.trim()
        if (fallback.isNotBlank()) {
            sessionHandled = true
            _isListening.value = false
            _rmsLevel.value = 0f
            _partialText.value = ""
            val cb = activeOnFinalResult
            activeOnFinalResult = null
            activeOnAudioCaptured = null
            activeOnError = null
            cb?.invoke(fallback)
        }
    }

    private fun releaseRecognizerInternal() {
        val current = speechRecognizer
        speechRecognizer = null
        if (current != null) {
            runCatching { current.cancel() }
            runCatching { current.destroy() }
        }
    }

    private fun releaseDirectRecorderInternal(deleteFile: Boolean) {
        isDirectRecording = false
        val rec = mediaRecorder
        mediaRecorder = null
        if (rec != null) {
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
        val f = directAudioFile
        directAudioFile = null
        if (deleteFile && f != null) {
            runCatching { f.delete() }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun mapErrorMessage(errorCode: Int): String {
        return when (errorCode) {
            SpeechRecognizer.ERROR_NO_MATCH -> "Речь не распознана"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Время ожидания речи истекло"
            SpeechRecognizer.ERROR_AUDIO -> "Ошибка записи аудио"
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Нет соединения с сервисом распознавания"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет доступа к микрофону"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Распознавание речи занято"
            SpeechRecognizer.ERROR_SERVER -> "Ошибка сервера распознавания речи"
            SpeechRecognizer.ERROR_CLIENT ->
                "Сервис распознавания речи недоступен. Используйте ввод с клавиатуры."
            ERROR_LANGUAGE_NOT_SUPPORTED ->
                "Выбранный язык распознавания не поддерживается."
            ERROR_LANGUAGE_UNAVAILABLE ->
                "Языковой пакет распознавания не загружен."
            else -> "Не удалось распознать речь (код $errorCode)"
        }
    }

    companion object {
        private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        private const val ERROR_LANGUAGE_UNAVAILABLE = 13
        private const val READINESS_TIMEOUT_MS = 2200L
        private const val SILENCE_AUTO_STOP_MS = 3_000L
        private const val NO_SPEECH_TIMEOUT_MS = 6_500L
        private const val MAX_DIRECT_AUDIO_MS = 25000L
    }
}
