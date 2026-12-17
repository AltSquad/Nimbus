package app.altsquad.gemini.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

data class LocalTtsVoiceOption(
    val name: String,
    val displayName: String,
    val localeTag: String,
    val isOffline: Boolean,
    val quality: Int
)

/**
 * Lightweight on-device TTS controller that prefers local offline neural voices
 * (zero cloud latency, zero API keys, works completely offline).
 */
class LocalTtsController(context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var isReady = false
    private var pendingSpeak: Pair<String, String>? = null
    private var pendingVoiceName: String = ""

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<LocalTtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<LocalTtsVoiceOption>> = _availableVoices.asStateFlow()

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isReady = true
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _isSpeaking.value = false
                        }
                    })
                    refreshVoices()
                    pendingSpeak?.let { (text, voiceName) ->
                        pendingSpeak = null
                        speak(text = text, preferredVoiceName = voiceName.ifBlank { pendingVoiceName })
                    }
                }
            }
        }
    }

    fun refreshVoices(languageTag: String = "ru") {
        val engine = tts ?: return
        val rawVoices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        val langPrefix = languageTag.take(2).lowercase(Locale.ROOT).ifBlank { "ru" }

        val mapped = rawVoices
            .filter { v ->
                val l = v.locale?.language?.lowercase(Locale.ROOT).orEmpty()
                l == langPrefix || l == "ru" || l == "en"
            }
            .sortedWith(
                compareByDescending<Voice> { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.locale?.language?.lowercase(Locale.ROOT) == langPrefix }
                    .thenByDescending { it.quality }
                    .thenBy { it.name }
            )
            .take(18)
            .map { v -> formatVoiceOption(v) }

        _availableVoices.value = mapped
    }

    fun speak(text: String, preferredVoiceName: String = "", languageTag: String = "ru-RU") {
        val cleaned = cleanMarkdownForSpeech(text)
        if (cleaned.isBlank()) return
        pendingVoiceName = preferredVoiceName

        val engine = tts
        if (engine == null || !isReady) {
            pendingSpeak = cleaned to preferredVoiceName
            return
        }

        val voice = pickBestLocalVoice(engine, preferredVoiceName, languageTag)
        if (voice != null) {
            runCatching { engine.voice = voice }
        } else {
            val locale = parseLocale(languageTag)
            runCatching { engine.language = locale }
        }

        val utteranceId = "nimbus_${UUID.randomUUID()}"
        runCatching {
            engine.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    fun stop() {
        _isSpeaking.value = false
        runCatching { tts?.stop() }
    }

    fun destroy() {
        _isSpeaking.value = false
        pendingSpeak = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isReady = false
    }

    private fun pickBestLocalVoice(
        engine: TextToSpeech,
        preferredVoiceName: String,
        languageTag: String
    ): Voice? {
        val voices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        if (voices.isEmpty()) return null

        if (preferredVoiceName.isNotBlank()) {
            voices.firstOrNull { it.name == preferredVoiceName }?.let { return it }
        }

        val langPrefix = languageTag.take(2).lowercase(Locale.ROOT).ifBlank { "ru" }
        return voices
            .filter { it.locale?.language?.lowercase(Locale.ROOT) == langPrefix }
            .sortedWith(
                compareByDescending<Voice> { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
            )
            .firstOrNull()
            ?: voices
                .filter { !it.isNetworkConnectionRequired }
                .maxByOrNull { it.quality }
    }

    private fun formatVoiceOption(voice: Voice): LocalTtsVoiceOption {
        val loc = voice.locale
        val langLabel = when (loc?.language?.lowercase(Locale.ROOT)) {
            "ru" -> "RU"
            "en" -> "EN"
            else -> loc?.language?.uppercase(Locale.ROOT).orEmpty()
        }
        val qualityLabel = when {
            voice.quality >= Voice.QUALITY_VERY_HIGH -> "HD"
            voice.quality >= Voice.QUALITY_HIGH -> "HQ"
            else -> "Lite"
        }
        val shortCode = voice.name
            .substringAfterLast("-")
            .substringAfterLast("#")
            .replace("_", " ")
            .replaceFirstChar { it.uppercase(Locale.ROOT) }
        val modeLabel = if (!voice.isNetworkConnectionRequired) "Локальный" else "Сеть"
        return LocalTtsVoiceOption(
            name = voice.name,
            displayName = "$shortCode ($langLabel, $qualityLabel, $modeLabel)",
            localeTag = loc?.toLanguageTag().orEmpty(),
            isOffline = !voice.isNetworkConnectionRequired,
            quality = voice.quality
        )
    }

    private fun parseLocale(tag: String): Locale {
        if (tag.isBlank() || tag.equals("auto", ignoreCase = true)) {
            return Locale.getDefault()
        }
        val loc = Locale.forLanguageTag(tag)
        return if (loc.language.isNullOrBlank()) Locale("ru", "RU") else loc
    }

    private fun cleanMarkdownForSpeech(raw: String): String {
        return raw
            .replace(Regex("```[\\s\\S]*?```"), " Код опущен. ")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*_~#>]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1800)
    }
}
