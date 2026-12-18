package app.altsquad.gemini.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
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

/**
 * Pure Gemini server-side TTS controller.
 * Synthesizes neural speech via BardFrontendService.GetTts (rpcid: XqA3Ic -> MP3)
 * and plays it through MediaPlayer. No local Android TextToSpeech voices are used.
 */
class LocalTtsController(context: Context) {
    private val appContext = context.applicationContext
    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var activeSpeakJob: Job? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    fun speakWithGeminiOrLocal(
        text: String,
        preferredVoiceName: String = "",
        languageTag: String = "ru-RU",
        webClient: GeminiWebClient? = null
    ) {
        val cleaned = cleanMarkdownForSpeech(text)
        if (cleaned.isBlank() || webClient == null) return
        stop()

        val serverVoice = preferredVoiceName
            .removePrefix("local:")
            .trim()
            .takeIf { it.isNotBlank() && !preferredVoiceName.startsWith("local:") }
        val resolvedLocale = if (languageTag.isBlank() || languageTag.equals("auto", ignoreCase = true)) {
            "ru-RU"
        } else {
            languageTag
        }

        _isSpeaking.value = true
        activeSpeakJob = controllerScope.launch {
            var mp3Bytes = runCatching {
                webClient.synthesizeTtsAudio(
                    text = cleaned,
                    voiceName = serverVoice,
                    locale = resolvedLocale
                )
            }.getOrNull()

            if ((mp3Bytes == null || mp3Bytes.isEmpty()) && serverVoice != null) {
                mp3Bytes = runCatching {
                    webClient.synthesizeTtsAudio(
                        text = cleaned,
                        voiceName = null,
                        locale = resolvedLocale
                    )
                }.getOrNull()
            }

            if (mp3Bytes != null && mp3Bytes.isNotEmpty()) {
                playMp3Bytes(mp3Bytes)
            } else {
                _isSpeaking.value = false
            }
        }
    }

    private suspend fun playMp3Bytes(bytes: ByteArray): Boolean {
        val tempFile = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(appContext.cacheDir, "tts_audio").apply { mkdirs() }
                val file = File(dir, "gemini_tts_${System.currentTimeMillis()}.mp3")
                file.writeBytes(bytes)
                dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach {
                    runCatching { it.delete() }
                }
                file
            }.getOrNull()
        } ?: run {
            _isSpeaking.value = false
            return false
        }

        return runCatching {
            releaseMediaPlayer()
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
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

    private fun releaseMediaPlayer() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
    }

    fun stop() {
        activeSpeakJob?.cancel()
        activeSpeakJob = null
        _isSpeaking.value = false
        releaseMediaPlayer()
    }

    fun destroy() {
        stop()
        controllerScope.cancel()
    }

    private fun cleanMarkdownForSpeech(raw: String): String {
        val shellTokenRegex = Regex(
            "(?:^|\\s)(?:adb\\s+shell|settings\\s+|monkey\\s+|am\\s+|pm\\s+|cmd\\s+|svc\\s+|dumpsys\\s+|input\\s+|getprop|setprop|wm\\s+|su\\s+)|[;|&$]|--[a-zA-Z]|/[a-z]+/",
            RegexOption.IGNORE_CASE
        )
        return raw
            .replace(Regex("<<<NIMBUS_SHIZUKU>>>[\\s\\S]*?<<<END_NIMBUS_SHIZUKU>>>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("[ \\t]*\\[\\s*cite(?:_start|_end|\\s*:\\s*[^\\]]+)\\s*]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\[\\[SHIZUKU:[\\s\\S]*?]]", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\[Вывод Shizuku ADB][\\s\\S]*", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("`([^`]+)`")) { m ->
                val inner = m.groupValues[1].trim()
                if (shellTokenRegex.containsMatchIn(inner) || inner.length > 36) " " else inner
            }
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*_~#>]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1800)
    }
}
