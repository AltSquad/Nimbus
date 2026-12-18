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
        var text = raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            // Internal tags, citations, Shizuku blocks
            .replace(Regex("<<<NIMBUS_SHIZUKU>>>[\\s\\S]*?<<<END_NIMBUS_SHIZUKU>>>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("[ \\t]*\\[\\s*cite(?:_start|_end|\\s*:\\s*[^\\]]+)\\s*]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\[\\[SHIZUKU:[\\s\\S]*?]]", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\[Вывод Shizuku ADB][\\s\\S]*", RegexOption.IGNORE_CASE), " ")
            // Fenced code blocks and display math
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("\\$\\$[\\s\\S]*?\\$\\$"), " ")
            // Inline code: keep short readable words, drop shell commands/long snippets
            .replace(Regex("`([^`\\n]+)`")) { m ->
                val inner = m.groupValues[1].trim()
                if (shellTokenRegex.containsMatchIn(inner) || inner.length > 36) " " else inner
            }
            // Markdown images and links
            .replace(Regex("!\\[([^\\]]*)]\\([^)]+\\)"), " ")
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("\\[([^\\]]+)]\\[[^\\]]*]"), "$1")
            .replace(Regex("(?m)^\\s*\\[[^\\]]+]:\\s*\\S+.*$"), " ")
            .replace(Regex("https?://\\S+"), " ")
            // HTML tags and entities
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", " и ")
            .replace("&quot;", " ")
            .replace("&lt;", " ")
            .replace("&gt;", " ")
            // Markdown tables and horizontal rules
            .replace(Regex("(?m)^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$"), " ")
            .replace(Regex("(?m)^\\s*([-*_]\\s*){3,}$"), " ")
            .replace("|", ", ")
            // Headings & blockquotes -> add natural pause
            .replace(Regex("(?m)^\\s*#{1,6}\\s+(.+?)\\s*#*$")) { m ->
                val h = m.groupValues[1].trim()
                if (h.isEmpty()) "" else if (h.last() in ".!?…:") "$h\n" else "$h.\n"
            }
            .replace(Regex("(?m)^\\s*>+\\s*"), "")
            // Bullet and task list prefixes
            .replace(Regex("(?m)^\\s*[-*•+]\\s+\\[[ xX]]\\s+"), "")
            .replace(Regex("(?m)^\\s*[-*•+]\\s+"), "")
            // Bold / italic / strikethrough wrappers & escaped markdown chars
            .replace(Regex("\\*\\*([^*\\n]+)\\*\\*"), "$1")
            .replace(Regex("__([^_\\n]+)__"), "$1")
            .replace(Regex("~~([^~\\n]+)~~"), "$1")
            .replace(Regex("\\*([^*\\n]+)\\*"), "$1")
            .replace(Regex("(?<!\\w)_([^_\\n]+)_(?!\\w)"), "$1")
            .replace(Regex("\\\\([\\*_~#\\[\\]()>`|\\-])"), "$1")
            // Text emoticons like :3, :<, :), :(, :D, :P, ;), ^_^, >_<
            .replace(Regex("(^|\\s)(?:[:;=8][-^]?[)D(\\/\\[\\]<>3pP*]|\\^_\\^|>_<|T_T|xD|XD)(?=$|\\s|[.,!?])"), "$1")
            // Stray markdown/formatting symbols
            .replace(Regex("[*_~#`\\[\\]{}<>\\\\]+"), " ")

        // Turn line breaks into natural speech pauses so paragraphs and list items don't glue together
        text = text
            .replace(Regex("([^.!?…:,;\n])\\n+"), "$1. ")
            .replace(Regex("\\n+"), " ")
            .replace(Regex("\\s+([.,!?;:])"), "$1")
            .replace(Regex("([.,!?;:])\\s*\\."), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1800)

        return text
    }
}
