package app.altsquad.gemini.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

sealed class EnrollmentCaptureResult {
    data class Success(val sample: WakePhraseSample) : EnrollmentCaptureResult()
    data class Retry(val reason: String) : EnrollmentCaptureResult()
}

/**
 * Records a single Voice Match enrollment utterance with automatic start/end detection
 * (just like Google's "Hey Google" setup) and validates audio quality.
 */
object VoiceMatchEnrollmentRecorder {
    private const val SAMPLE_RATE = VoiceMatchDsp.SAMPLE_RATE
    private const val CHUNK_SAMPLES = 480 // 30 ms

    @SuppressLint("MissingPermission")
    suspend fun captureSingleUtterance(
        onLevel: (Float) -> Unit,
        onSpeechDetected: () -> Unit
    ): EnrollmentCaptureResult = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_SAMPLES * 4)

        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            ?: runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
            }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            ?: return@withContext EnrollmentCaptureResult.Retry("Не удалось открыть микрофон")

        val collected = ArrayList<Short>(SAMPLE_RATE * 3)
        val chunk = ShortArray(CHUNK_SAMPLES)
        var noiseFloor = 0.012f
        var speechStarted = false
        var speechFrames = 0
        var silenceAfterSpeechFrames = 0
        var totalFrames = 0

        try {
            record.startRecording()
            while (currentCoroutineContext().isActive && totalFrames < 200) { // max 6s wait
                val read = record.read(chunk, 0, chunk.size)
                if (read <= 0) continue
                totalFrames++

                val rms = VoiceMatchDsp.computeRms(chunk, 0, read)
                onLevel((rms * 7.5f).coerceIn(0f, 1f))

                val isSpeech = VoiceMatchDsp.isSpeechFrame(chunk, 0, read, noiseFloor)
                if (!speechStarted) {
                    if (!isSpeech && totalFrames <= 15) {
                        noiseFloor = noiseFloor * 0.85f + rms * 0.15f
                    }
                    if (isSpeech) {
                        speechFrames++
                        for (i in 0 until read) collected.add(chunk[i])
                        if (speechFrames >= 3) {
                            speechStarted = true
                            onSpeechDetected()
                        }
                    } else {
                        speechFrames = 0
                        if (collected.size > CHUNK_SAMPLES * 4) {
                            collected.clear()
                        }
                    }
                } else {
                    for (i in 0 until read) collected.add(chunk[i])
                    if (isSpeech) {
                        silenceAfterSpeechFrames = 0
                        speechFrames++
                    } else {
                        silenceAfterSpeechFrames++
                    }
                    // Auto-stop 420 ms after speech ends, or max 2.8s of speech
                    if (silenceAfterSpeechFrames >= 14 || collected.size >= SAMPLE_RATE * 28 / 10) {
                        break
                    }
                }
            }
        } finally {
            runCatching { record.stop() }
            runCatching { record.release() }
            onLevel(0f)
        }

        if (!speechStarted || collected.size < SAMPLE_RATE * 30 / 100) {
            return@withContext EnrollmentCaptureResult.Retry("Не расслышал фразу — произнеси чуть чётче и громче")
        }

        val pcm = ShortArray(collected.size) { i -> collected[i] }
        val features = VoiceMatchDsp.extractFeatures(pcm)
            ?: return@withContext EnrollmentCaptureResult.Retry("Слишком тихо или коротко — повтори фразу целиком")

        EnrollmentCaptureResult.Success(
            WakePhraseSample(
                frames = features.frames,
                voiceprint = features.voiceprint,
                durationMs = features.durationMs
            )
        )
    }
}
