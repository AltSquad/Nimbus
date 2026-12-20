package app.altsquad.gemini.voice

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class UtteranceFeatures(
    val frames: List<List<Float>>,
    val voiceprint: List<Float>,
    val durationMs: Int,
    val peakRms: Float
)

data class WakeMatchResult(
    val matched: Boolean,
    val dtwScore: Float,
    val speakerSimilarity: Float
)

/**
 * Pure on-device DSP for Voice Match wake-word & speaker verification (16 kHz mono PCM):
 *  - Zero-allocation energy + ZCR VAD gate (~0.1% CPU during silence)
 *  - 13-dim MFCC + 13-dim Delta MFCC (CMVN-normalized)
 *  - 28-dim Speaker Voiceprint (raw MFCC timbre mean/std + autocorrelation F0 pitch mean/std)
 *  - Sakoe-Chiba Banded DTW (~5-10 ms on Android CPU)
 */
object VoiceMatchDsp {
    const val SAMPLE_RATE = 16_000
    const val FRAME_SAMPLES = 400       // 25 ms window
    const val HOP_SAMPLES = 160         // 10 ms hop
    private const val FFT_SIZE = 512
    private const val NUM_MEL_FILTERS = 26
    private const val NUM_MFCC = 13
    private const val MAX_FRAMES = 92   // ~1.8s at 20 ms subsampled stride

    private val hammingWindow = FloatArray(FRAME_SAMPLES) { i ->
        (0.54 - 0.46 * cos(2.0 * PI * i / (FRAME_SAMPLES - 1))).toFloat()
    }

    private val melFilterBank: Array<FloatArray> by lazy { buildMelFilterBank() }
    private val dctMatrix: Array<FloatArray> by lazy { buildDctMatrix() }

    fun computeRms(pcm: ShortArray, offset: Int = 0, length: Int = pcm.size): Float {
        if (length <= 0) return 0f
        val end = (offset + length).coerceAtMost(pcm.size)
        var sumSq = 0.0
        for (i in offset until end) {
            val s = pcm[i] / 32768.0
            sumSq += s * s
        }
        return sqrt(sumSq / (end - offset).coerceAtLeast(1)).toFloat()
    }

    fun computeZcr(pcm: ShortArray, offset: Int = 0, length: Int = pcm.size): Float {
        if (length <= 1) return 0f
        val end = (offset + length).coerceAtMost(pcm.size)
        var crossings = 0
        var prev = pcm[offset].toInt()
        for (i in (offset + 1) until end) {
            val cur = pcm[i].toInt()
            if ((cur >= 0 && prev < 0) || (cur < 0 && prev >= 0)) crossings++
            prev = cur
        }
        return crossings.toFloat() / (end - offset - 1).coerceAtLeast(1)
    }

    fun isSpeechFrame(pcm: ShortArray, offset: Int, length: Int, noiseFloorRms: Float): Boolean {
        val rms = computeRms(pcm, offset, length)
        val threshold = max(0.013f, noiseFloorRms * 2.5f).coerceAtMost(0.085f)
        if (rms < threshold) return false
        val zcr = computeZcr(pcm, offset, length)
        return zcr in 0.012f..0.44f
    }

    /**
     * Trims leading and trailing silence using frame-level RMS with 90 ms padding.
     */
    fun trimSilence(pcm: ShortArray): ShortArray? {
        val step = 160 // 10 ms
        val numFrames = pcm.size / step
        if (numFrames < 10) return null

        val frameRms = FloatArray(numFrames) { f -> computeRms(pcm, f * step, step) }
        var maxRms = 0f
        for (r in frameRms) if (r > maxRms) maxRms = r
        if (maxRms < 0.016f) return null

        val gate = max(0.010f, maxRms * 0.14f)
        var startFrame = -1
        var endFrame = -1
        for (f in 0 until numFrames) {
            if (frameRms[f] >= gate) {
                if (startFrame == -1) startFrame = f
                endFrame = f
            }
        }
        if (startFrame == -1 || endFrame <= startFrame) return null

        val pad = 9 // 90 ms
        val sIdx = ((startFrame - pad).coerceAtLeast(0)) * step
        val eIdx = ((endFrame + pad + 1).coerceAtMost(numFrames)) * step
        if (eIdx - sIdx < SAMPLE_RATE * 28 / 100) return null // < 280 ms too short
        return pcm.copyOfRange(sIdx, eIdx)
    }

    fun extractFeatures(rawPcm: ShortArray): UtteranceFeatures? {
        val trimmed = trimSilence(rawPcm) ?: return null
        val durationMs = (trimmed.size * 1000) / SAMPLE_RATE
        if (durationMs < 280 || durationMs > 3000) return null

        val peakRms = computeRms(trimmed)
        if (peakRms < 0.014f) return null

        // Pre-emphasis filter (0.97)
        val pre = FloatArray(trimmed.size)
        pre[0] = trimmed[0] / 32768f
        for (i in 1 until trimmed.size) {
            pre[i] = (trimmed[i] - 0.97f * trimmed[i - 1]) / 32768f
        }

        val numRawFrames = ((pre.size - FRAME_SAMPLES) / HOP_SAMPLES) + 1
        if (numRawFrames < 10) return null

        val rawMfcc = Array(numRawFrames) { FloatArray(NUM_MFCC) }
        val pitchValues = ArrayList<Float>(numRawFrames)
        val real = FloatArray(FFT_SIZE)
        val imag = FloatArray(FFT_SIZE)
        val power = FloatArray(FFT_SIZE / 2 + 1)
        val melLog = FloatArray(NUM_MEL_FILTERS)

        for (f in 0 until numRawFrames) {
            val start = f * HOP_SAMPLES
            real.fill(0f)
            imag.fill(0f)
            var frameEnergy = 0f
            for (i in 0 until FRAME_SAMPLES) {
                val sample = pre[start + i]
                frameEnergy += sample * sample
                real[i] = sample * hammingWindow[i]
            }

            fft512(real, imag)
            for (k in 0..FFT_SIZE / 2) {
                power[k] = (real[k] * real[k] + imag[k] * imag[k]) / FFT_SIZE
            }

            for (m in 0 until NUM_MEL_FILTERS) {
                var sum = 1e-10f
                val bank = melFilterBank[m]
                for (k in bank.indices) {
                    if (bank[k] > 0f) sum += power[k] * bank[k]
                }
                melLog[m] = ln(sum)
            }

            val coeffs = rawMfcc[f]
            for (c in 0 until NUM_MFCC) {
                var acc = 0f
                val dctRow = dctMatrix[c]
                for (m in 0 until NUM_MEL_FILTERS) {
                    acc += melLog[m] * dctRow[m]
                }
                coeffs[c] = acc
            }

            // Estimate pitch F0 on voiced frames for speaker voiceprint
            if (frameEnergy > 0.08f && (f % 2 == 0)) {
                estimatePitchHz(trimmed, start, FRAME_SAMPLES)?.let { pitchValues.add(it) }
            }
        }

        // Speaker Voiceprint (28 dims: 13 raw MFCC means + 13 raw MFCC stds + normalized F0 mean/std)
        val voiceprint = computeVoiceprint(rawMfcc, pitchValues)

        // CMVN (per-utterance mean & variance normalization on MFCCs)
        val normMfcc = Array(numRawFrames) { FloatArray(NUM_MFCC) }
        for (c in 0 until NUM_MFCC) {
            var mean = 0f
            for (f in 0 until numRawFrames) mean += rawMfcc[f][c]
            mean /= numRawFrames
            var variance = 0f
            for (f in 0 until numRawFrames) {
                val d = rawMfcc[f][c] - mean
                variance += d * d
            }
            val std = sqrt((variance / numRawFrames).toDouble()).toFloat().coerceAtLeast(1e-4f)
            for (f in 0 until numRawFrames) {
                normMfcc[f][c] = (rawMfcc[f][c] - mean) / std
            }
        }

        // Compute Delta MFCCs (±2 frames) and subsample to <= MAX_FRAMES for fast DTW
        val stride = ((numRawFrames + MAX_FRAMES - 1) / MAX_FRAMES).coerceAtLeast(2)
        val outFrames = ArrayList<List<Float>>(numRawFrames / stride + 1)
        var f = 0
        while (f < numRawFrames) {
            val vec = ArrayList<Float>(NUM_MFCC * 2)
            val cur = normMfcc[f]
            for (c in 0 until NUM_MFCC) vec.add(cur[c])
            val prev1 = normMfcc[(f - 1).coerceAtLeast(0)]
            val next1 = normMfcc[(f + 1).coerceAtMost(numRawFrames - 1)]
            val prev2 = normMfcc[(f - 2).coerceAtLeast(0)]
            val next2 = normMfcc[(f + 2).coerceAtMost(numRawFrames - 1)]
            for (c in 0 until NUM_MFCC) {
                val delta = ((next1[c] - prev1[c]) + 2f * (next2[c] - prev2[c])) / 10f
                vec.add(delta)
            }
            outFrames.add(vec)
            f += stride
        }
        if (outFrames.size < 6) return null

        return UtteranceFeatures(
            frames = outFrames,
            voiceprint = voiceprint,
            durationMs = durationMs,
            peakRms = peakRms
        )
    }

    /**
     * Sakoe-Chiba banded DTW returning mean per-frame Euclidean distance.
     */
    fun dtwDistance(a: List<List<Float>>, b: List<List<Float>>): Float {
        val n = a.size
        val m = b.size
        if (n < 4 || m < 4) return Float.MAX_VALUE
        val ratio = min(n, m).toFloat() / max(n, m).toFloat()
        if (ratio < 0.50f) return Float.MAX_VALUE

        val band = max(10, abs(n - m) + max(n, m) / 4)
        var prev = FloatArray(m + 1) { Float.POSITIVE_INFINITY }
        var curr = FloatArray(m + 1) { Float.POSITIVE_INFINITY }
        prev[0] = 0f

        for (i in 1..n) {
            curr.fill(Float.POSITIVE_INFINITY)
            val ai = a[i - 1]
            val jStart = max(1, i - band)
            val jEnd = min(m, i + band)
            for (j in jStart..jEnd) {
                val bj = b[j - 1]
                var distSq = 0f
                val dims = min(ai.size, bj.size)
                for (k in 0 until dims) {
                    val d = ai[k] - bj[k]
                    distSq += d * d
                }
                val cost = sqrt(distSq.toDouble()).toFloat()
                val bestPrev = min(prev[j], min(curr[j - 1], prev[j - 1]))
                curr[j] = cost + bestPrev
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        val total = prev[m]
        if (!total.isFinite()) return Float.MAX_VALUE
        return total / (n + m).toFloat() * 2f
    }

    fun voiceprintSimilarity(a: List<Float>, b: List<Float>): Float {
        val dims = min(a.size, b.size)
        if (dims < 8) return 1f
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in 0 until dims) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        val denom = sqrt((na * nb).toDouble()).toFloat()
        return if (denom > 1e-6f) (dot / denom).coerceIn(-1f, 1f) else 0f
    }

    fun averageVoiceprints(prints: List<List<Float>>): List<Float> {
        if (prints.isEmpty()) return emptyList()
        val dims = prints.first().size
        val out = FloatArray(dims)
        for (p in prints) {
            if (p.size != dims) continue
            for (i in 0 until dims) out[i] += p[i]
        }
        var norm = 0f
        for (i in 0 until dims) {
            out[i] /= prints.size.toFloat()
            norm += out[i] * out[i]
        }
        val denom = sqrt(norm.toDouble()).toFloat().coerceAtLeast(1e-6f)
        return List(dims) { i -> out[i] / denom }
    }

    fun evaluateMatch(
        live: UtteranceFeatures,
        samples: List<WakePhraseSample>,
        calibratedThreshold: Float,
        speakerVoiceprint: List<Float>,
        speakerMinSim: Float,
        speakerLockEnabled: Boolean,
        sensitivity: Float
    ): WakeMatchResult {
        if (samples.isEmpty()) return WakeMatchResult(false, Float.MAX_VALUE, 0f)

        val distances = samples.map { s -> dtwDistance(live.frames, s.frames) }.sorted()
        val score = if (distances.size >= 2) {
            (distances[0] + distances[1]) * 0.5f
        } else {
            distances[0]
        }

        // sensitivity: 0.0 = very strict (0.84x), 0.55 = balanced (1.0x), 1.0 = loose (1.18x)
        val sensFactor = 0.84f + sensitivity.coerceIn(0f, 1f) * 0.34f
        val effectiveThreshold = (calibratedThreshold * sensFactor).coerceIn(2.6f, 6.2f)

        val sim = if (speakerVoiceprint.isNotEmpty()) {
            voiceprintSimilarity(live.voiceprint, speakerVoiceprint)
        } else 1f
        val effectiveMinSim = if (speakerLockEnabled) {
            (speakerMinSim - (sensitivity - 0.5f) * 0.08f).coerceIn(0.68f, 0.90f)
        } else {
            -1f
        }

        val ok = score <= effectiveThreshold && sim >= effectiveMinSim
        return WakeMatchResult(ok, score, sim)
    }

    private fun computeVoiceprint(rawMfcc: Array<FloatArray>, pitchValues: List<Float>): List<Float> {
        val n = rawMfcc.size
        val out = FloatArray(NUM_MFCC * 2 + 2)
        for (c in 0 until NUM_MFCC) {
            var mean = 0f
            for (f in 0 until n) mean += rawMfcc[f][c]
            mean /= n
            var v = 0f
            for (f in 0 until n) {
                val d = rawMfcc[f][c] - mean
                v += d * d
            }
            out[c] = mean
            out[NUM_MFCC + c] = sqrt((v / n).toDouble()).toFloat()
        }
        if (pitchValues.isNotEmpty()) {
            val pMean = pitchValues.average().toFloat()
            var pVar = 0f
            for (p in pitchValues) pVar += (p - pMean) * (p - pMean)
            val pStd = sqrt((pVar / pitchValues.size).toDouble()).toFloat()
            // Scale pitch to match MFCC range
            out[NUM_MFCC * 2] = (pMean / 100f).coerceIn(0.5f, 4.0f)
            out[NUM_MFCC * 2 + 1] = (pStd / 50f).coerceIn(0f, 2.5f)
        }
        // L2 normalize
        var norm = 0f
        for (x in out) norm += x * x
        val denom = sqrt(norm.toDouble()).toFloat().coerceAtLeast(1e-6f)
        return List(out.size) { i -> out[i] / denom }
    }

    private fun estimatePitchHz(pcm: ShortArray, start: Int, len: Int): Float? {
        val minLag = SAMPLE_RATE / 360 // ~44 samples
        val maxLag = min(len / 2, SAMPLE_RATE / 75) // ~200 samples
        if (maxLag <= minLag) return null
        var energy0 = 0.0
        for (i in 0 until len) {
            val s = pcm[start + i].toDouble()
            energy0 += s * s
        }
        if (energy0 < 1e5) return null
        var bestLag = -1
        var bestCorr = 0.35
        for (lag in minLag..maxLag) {
            var corr = 0.0
            val count = len - lag
            for (i in 0 until count) {
                corr += pcm[start + i].toDouble() * pcm[start + i + lag].toDouble()
            }
            val normCorr = corr / energy0
            if (normCorr > bestCorr) {
                bestCorr = normCorr
                bestLag = lag
            }
        }
        return if (bestLag > 0) SAMPLE_RATE.toFloat() / bestLag else null
    }

    private fun hzToMel(hz: Double): Double = 2595.0 * ln(1.0 + hz / 700.0) / ln(10.0)
    private fun melToHz(mel: Double): Double = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)

    private fun buildMelFilterBank(): Array<FloatArray> {
        val lowMel = hzToMel(80.0)
        val highMel = hzToMel(7600.0)
        val points = DoubleArray(NUM_MEL_FILTERS + 2) { i ->
            melToHz(lowMel + (highMel - lowMel) * i / (NUM_MEL_FILTERS + 1))
        }
        val bins = IntArray(points.size) { i ->
            ((FFT_SIZE + 1) * points[i] / SAMPLE_RATE).toInt().coerceIn(0, FFT_SIZE / 2)
        }
        return Array(NUM_MEL_FILTERS) { m ->
            val filter = FloatArray(FFT_SIZE / 2 + 1)
            val left = bins[m]
            val center = bins[m + 1]
            val right = bins[m + 2]
            if (center > left) {
                for (k in left until center) {
                    filter[k] = (k - left).toFloat() / (center - left)
                }
            }
            if (right > center) {
                for (k in center..right) {
                    filter[k] = (right - k).toFloat() / (right - center)
                }
            }
            filter
        }
    }

    private fun buildDctMatrix(): Array<FloatArray> {
        val scale = sqrt(2.0 / NUM_MEL_FILTERS).toFloat()
        // Use c = 1..13 (skip c0 energy coefficient for volume invariance)
        return Array(NUM_MFCC) { c ->
            val k = c + 1
            FloatArray(NUM_MEL_FILTERS) { m ->
                (scale * cos(PI * k * (m + 0.5) / NUM_MEL_FILTERS)).toFloat()
            }
        }
    }

    private fun fft512(real: FloatArray, imag: FloatArray) {
        val n = FFT_SIZE
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wLenR = cos(ang).toFloat()
            val wLenI = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wR = 1f
                var wI = 0f
                val half = len shr 1
                for (k in 0 until half) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + half] * wR - imag[i + k + half] * wI
                    val vI = real[i + k + half] * wI + imag[i + k + half] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + half] = uR - vR
                    imag[i + k + half] = uI - vI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }
    }
}
