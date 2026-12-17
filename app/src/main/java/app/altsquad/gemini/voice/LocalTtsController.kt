package app.altsquad.gemini.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import app.altsquad.gemini.network.GeminiWebClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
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
 * Hybrid TTS controller:
 * 1) Primary: Official Gemini Web Server TTS (BardFrontendService.GetTts / XqA3Ic -> MP3 via MediaPlayer).
 * 2) Automatic fallback (or explicit "local:<voice>" selection): on-device offline Android TextToSpeech.
 */
class LocalTtsController(context: Context) {
    private val appContext = context.applicationContext
    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeSpeakJob: Job? = null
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
                        speakLocal(cleaned = text, preferredVoiceName = voiceName.ifBlank { pendingVoiceName })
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
            .take(12)
            .map { v -> formatVoiceOption(v) }

        _availableVoices.value = mapped
    }

    /**
     * Speaks using real Gemini server TTS (XqA3Ic) when [webClient] is provided and [preferredVoiceName]
     * does not start with "local:". Automatically falls back to on-device TTS if offline or on error.
     */
    fun speakWithGeminiOrLocal(
        text: String,
        preferredVoiceName: String = "",
        languageTag: String = "ru-RU",
        webClient: GeminiWebClient? = null
    ) {
        val cleaned = cleanMarkdownForSpeech(text)
        if (cleaned.isBlank()) return
        stop()

        val forceLocal = preferredVoiceName.startsWith(LOCAL_VOICE_PREFIX)
        val localVoiceId = preferredVoiceName.removePrefix(LOCAL_VOICE_PREFIX)
        if (forceLocal || webClient == null) {
            speakLocal(cleaned, preferredVoiceName = if (forceLocal) localVoiceId else "", languageTag = languageTag)
            return
        }

        val serverVoice = preferredVoiceName.trim().takeIf { it.isNotBlank() }
        val resolvedLocale = if (languageTag.isBlank() || languageTag.equals("auto", ignoreCase = true)) {
            "ru-RU"
        } else {
            languageTag
        }

        _isSpeaking.value = true
        activeSpeakJob = controllerScope.launch {
            val mp3Bytes = runCatching {
                webClient.synthesizeTtsAudio(
                    text = cleaned,
                    voiceName = serverVoice,
                    locale = resolvedLocale
                )
            }.getOrNull()

            if (mp3Bytes != null && mp3Bytes.isNotEmpty()) {
                val played = playMp3Bytes(mp3Bytes)
                if (!played) {
                    speakLocal(cleaned, preferredVoiceName = "", languageTag = languageTag)
                }
            } else {
                speakLocal(cleaned, preferredVoiceName = "", languageTag = languageTag)
            }
        }
    }

    fun speak(text: String, preferredVoiceName: String = "", languageTag: String = "ru-RU") {
        val cleaned = cleanMarkdownForSpeech(text)
        if (cleaned.isBlank()) return
        stop()
        val localVoice = preferredVoiceName.removePrefix(LOCAL_VOICE_PREFIX)
        speakLocal(cleaned, preferredVoiceName = localVoice, languageTag = languageTag)
    }

    private suspend fun playMp3Bytes(bytes: ByteArray): Boolean {
        val tempFile = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(appContext.cacheDir, "tts_audio").apply { mkdirs() }
                val file = File(dir, "gemini_tts_${System.currentTimeMillis()}.mp3")
                file.writeBytes(bytes)
                // Clean up older cached clips
                dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach {
                    runCatching { it.delete() }
                }
                file
            }.getOrNull()
        } ?: return false

        return runCatching {
            releaseMediaPlayer()
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(tempFile.absolutePath)
                setOnCompletionListener {
                    _isSpeaking.value = false
                    releaseMediaPlayer()
                }
                setOnErrorListener { _, _, _ ->
                    _isSpeaking.value = false
                    releaseMediaPlayer()
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = mp
            _isSpeaking.value = true
            true
        }.getOrElse {
            _isSpeaking.value = false
            releaseMediaPlayer()
            false
        }
    }

    private fun speakLocal(cleaned: String, preferredVoiceName: String = "", languageTag: String = "ru-RU") {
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

    private fun releaseMediaPlayer() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    fun stop() {
        activeSpeakJob?.cancel()
        activeSpeakJob = null
        _isSpeaking.value = false
        releaseMediaPlayer()
        runCatching { tts?.stop() }
    }

    fun destroy() {
        stop()
        pendingSpeak = null
        controllerScope.cancel()
        runCatching {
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
            name = "$LOCAL_VOICE_PREFIX${voice.name}",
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

    companion object {
        const val LOCAL_VOICE_PREFIX = "local:"
    }
}
