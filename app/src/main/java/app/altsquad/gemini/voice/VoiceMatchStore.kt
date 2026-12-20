package app.altsquad.gemini.voice

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class WakePhraseSample(
    val frames: List<List<Float>>,
    val voiceprint: List<Float>,
    val durationMs: Int
)

@Serializable
data class WakePhraseConfig(
    val id: String,
    val phrase: String,
    val enabled: Boolean = true,
    val samples: List<WakePhraseSample> = emptyList(),
    val calibratedThreshold: Float = 4.1f,
    val speakerVoiceprint: List<Float> = emptyList(),
    val speakerMinSim: Float = 0.78f
) {
    val isTrained: Boolean get() = samples.size >= VoiceMatchStore.REQUIRED_SAMPLES
}

@Serializable
data class VoiceMatchConfig(
    val enabled: Boolean = false,
    val onlyWhenScreenOn: Boolean = true,
    val speakerLockEnabled: Boolean = true,
    val sensitivity: Float = 0.55f,
    val phrases: List<WakePhraseConfig> = VoiceMatchStore.defaultPhrases()
)

object VoiceMatchStore {
    const val REQUIRED_SAMPLES = 3
    private const val FILE_NAME = "voice_match_profile.json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val _config = MutableStateFlow(VoiceMatchConfig())
    val config: StateFlow<VoiceMatchConfig> = _config.asStateFlow()

    @Volatile
    private var loadedOnce = false

    fun defaultPhrases(): List<WakePhraseConfig> = listOf(
        WakePhraseConfig(id = "hey_nimbus", phrase = "Hey Nimbus", enabled = true),
        WakePhraseConfig(id = "hey_gemini", phrase = "Hey Gemini", enabled = true),
        WakePhraseConfig(id = "custom_3", phrase = "Сынище бляди", enabled = true)
    )

    @Synchronized
    fun load(context: Context): VoiceMatchConfig {
        if (loadedOnce) return _config.value
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        val parsed = if (file.exists()) {
            runCatching {
                json.decodeFromString<VoiceMatchConfig>(file.readText(Charsets.UTF_8))
            }.getOrNull()
        } else null
        val normalized = if (parsed != null && parsed.phrases.isNotEmpty()) {
            parsed
        } else {
            VoiceMatchConfig(phrases = defaultPhrases())
        }
        _config.value = normalized
        loadedOnce = true
        return normalized
    }

    @Synchronized
    fun save(context: Context, updated: VoiceMatchConfig) {
        _config.value = updated
        loadedOnce = true
        runCatching {
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            val tmp = File(context.applicationContext.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(updated), Charsets.UTF_8)
            tmp.renameTo(file)
        }
    }

    fun update(context: Context, transform: (VoiceMatchConfig) -> VoiceMatchConfig): VoiceMatchConfig {
        val current = load(context)
        val next = transform(current)
        save(context, next)
        return next
    }

    fun updatePhraseSamples(
        context: Context,
        phraseId: String,
        newSamples: List<WakePhraseSample>
    ): VoiceMatchConfig {
        return update(context) { cfg ->
            val updatedPhrases = cfg.phrases.map { p ->
                if (p.id != phraseId) {
                    p
                } else {
                    val trimmed = newSamples.take(REQUIRED_SAMPLES)
                    if (trimmed.isEmpty()) {
                        p.copy(
                            samples = emptyList(),
                            calibratedThreshold = 4.1f,
                            speakerVoiceprint = emptyList(),
                            speakerMinSim = 0.78f
                        )
                    } else {
                        // Self-calibrate DTW threshold & speaker similarity from pairwise user samples
                        val pairwise = ArrayList<Float>()
                        for (i in trimmed.indices) {
                            for (j in (i + 1) until trimmed.size) {
                                val d = VoiceMatchDsp.dtwDistance(trimmed[i].frames, trimmed[j].frames)
                                if (d.isFinite()) pairwise.add(d)
                            }
                        }
                        val avgDist = if (pairwise.isNotEmpty()) pairwise.average().toFloat() else 3.1f
                        val calibrated = (avgDist * 1.32f).coerceIn(3.1f, 5.2f)

                        val avgPrint = VoiceMatchDsp.averageVoiceprints(trimmed.map { it.voiceprint })
                        val sims = trimmed.map { VoiceMatchDsp.voiceprintSimilarity(it.voiceprint, avgPrint) }
                        val minUserSim = sims.minOrNull() ?: 0.86f
                        val speakerMin = (minUserSim - 0.11f).coerceIn(0.72f, 0.88f)

                        p.copy(
                            samples = trimmed,
                            calibratedThreshold = calibrated,
                            speakerVoiceprint = avgPrint,
                            speakerMinSim = speakerMin
                        )
                    }
                }
            }
            cfg.copy(phrases = updatedPhrases)
        }
    }
}
