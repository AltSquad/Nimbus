package app.altsquad.gemini.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
import java.util.Locale

class VoiceInputController(context: Context) {

    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null
    private var isDestroyed: Boolean = false
    private var sessionHandled: Boolean = false
    private var activeOnFinalResult: ((String) -> Unit)? = null
    private var activeOnError: ((String) -> Unit)? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private fun resolveExternalRecognitionComponent(): ComponentName? {
        val intent = Intent(RecognitionService.SERVICE_INTERFACE)
        val services = runCatching {
            appContext.packageManager.queryIntentServices(intent, 0)
        }.getOrDefault(emptyList())
        val external = services
            .mapNotNull { it.serviceInfo }
            .filter { it.packageName != appContext.packageName }
        if (external.isEmpty()) return null
        val preferredPackages = listOf(
            "com.google.android.tts",
            "com.google.android.as",
            "com.google.android.googlequicksearchbox",
            "com.samsung.android.bixby.agent"
        )
        val chosen = preferredPackages.firstNotNullOfOrNull { pkg ->
            external.firstOrNull { it.packageName == pkg }
        } ?: external.first()
        return ComponentName(chosen.packageName, chosen.name)
    }

    fun isRecognitionAvailable(): Boolean {
        if (resolveExternalRecognitionComponent() != null) return true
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
        languageTag: String = Locale.getDefault().toLanguageTag()
    ) {
        runOnMain {
            if (isDestroyed) return@runOnMain

            if (!isRecognitionAvailable()) {
                _isListening.value = false
                _rmsLevel.value = 0f
                _partialText.value = ""
                onError("Распознавание речи недоступно на этом устройстве. Используйте ввод с клавиатуры.")
                return@runOnMain
            }

            releaseRecognizerInternal()
            sessionHandled = false
            activeOnFinalResult = onFinalResult
            activeOnError = onError
            _partialText.value = ""
            _rmsLevel.value = 0f

            val recognizer = runCatching {
                val externalComponent = resolveExternalRecognitionComponent()
                when {
                    externalComponent != null ->
                        SpeechRecognizer.createSpeechRecognizer(appContext, externalComponent)
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) ->
                        SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                    else ->
                        SpeechRecognizer.createSpeechRecognizer(appContext)
                }
            }.getOrNull()

            if (recognizer == null) {
                sessionHandled = true
                _isListening.value = false
                onError("Не удалось запустить сервис распознавания речи. Используйте ввод с клавиатуры.")
                return@runOnMain
            }

            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (isDestroyed || sessionHandled) return
                    _isListening.value = true
                }

                override fun onBeginningOfSpeech() {
                    if (isDestroyed || sessionHandled) return
                    _isListening.value = true
                }

                override fun onRmsChanged(rmsdB: Float) {
                    if (isDestroyed || sessionHandled) return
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

                    val partialFallback = _partialText.value.trim()
                    if ((error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                        partialFallback.isNotBlank()
                    ) {
                        sessionHandled = true
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        _partialText.value = ""
                        onFinalResult(partialFallback)
                        return
                    }

                    sessionHandled = true
                    _isListening.value = false
                    _rmsLevel.value = 0f
                    _partialText.value = ""
                    onError(mapErrorMessage(error))
                }

                override fun onResults(results: Bundle?) {
                    if (isDestroyed || sessionHandled) return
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
                        onFinalResult(recognized)
                    } else {
                        onError("Речь не распознана")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (isDestroyed || sessionHandled) return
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

            val effectiveLang = languageTag.ifBlank { Locale.getDefault().toLanguageTag() }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, effectiveLang)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, effectiveLang)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }

            val started = runCatching {
                _isListening.value = true
                recognizer.startListening(intent)
            }.isSuccess

            if (!started) {
                sessionHandled = true
                _isListening.value = false
                _rmsLevel.value = 0f
                releaseRecognizerInternal()
                onError("Не удалось начать запись голоса. Используйте ввод с клавиатуры.")
            }
        }
    }

    /**
     * Signals the recognizer to finish capturing and deliver final results
     * without cancelling the session or suppressing onResults.
     */
    fun forceFinishAndDeliver() {
        runOnMain {
            if (isDestroyed || sessionHandled) return@runOnMain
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
            sessionHandled = true
            _isListening.value = false
            _rmsLevel.value = 0f
            _partialText.value = ""
            activeOnFinalResult = null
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
            _isListening.value = false
            _rmsLevel.value = 0f
            _partialText.value = ""
            activeOnFinalResult = null
            activeOnError = null
            releaseRecognizerInternal()
        }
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
                "Выбранный язык распознавания не поддерживается. Переключите язык или используйте клавиатуру."
            ERROR_LANGUAGE_UNAVAILABLE ->
                "Языковой пакет распознавания не загружен. Переключите язык или используйте клавиатуру."
            else -> "Не удалось распознать речь (код $errorCode)"
        }
    }

    companion object {
        private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        private const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}
