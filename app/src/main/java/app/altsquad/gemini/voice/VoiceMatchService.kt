package app.altsquad.gemini.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.service.voice.VoiceInteractionSession
import android.util.Log
import androidx.core.content.ContextCompat
import app.altsquad.gemini.MainActivity
import app.altsquad.gemini.R
import app.altsquad.gemini.assistant.AssistantOverlayActivity
import app.altsquad.gemini.assistant.AssistantOverlayHolder
import app.altsquad.gemini.assistant.GeminiVoiceInteractionService
import app.altsquad.gemini.ui.components.NimbusHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Low-battery background Voice Match wake-word service:
 *  - Completely releases AudioRecord when screen turns off (if onlyWhenScreenOn=true) -> 0% screen-off drain.
 *  - Automatically yields microphone while Nimbus Live or enrollment is active.
 *  - Zero per-frame allocations during silence; MFCC+DTW+Voiceprint only runs on speech endpoints.
 */
class VoiceMatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listenJob: Job? = null
    @Volatile
    private var isScreenOn: Boolean = true
    @Volatile
    private var lastTriggerMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    updateRuntimeStatus()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    isScreenOn = true
                    updateRuntimeStatus()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        VoiceMatchStore.load(applicationContext)
        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        isScreenOn = pm?.isInteractive ?: true

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }

        startForegroundCompat()
        _isRunning.value = true
        startListeningLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val cfg = VoiceMatchStore.load(applicationContext)
        if (!cfg.enabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        updateRuntimeStatus()
        return START_STICKY
    }

    override fun onDestroy() {
        _isRunning.value = false
        _runtimeStatus.value = "Отключено"
        runCatching { unregisterReceiver(screenReceiver) }
        listenJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Голосовая активация Nimbus",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(ch)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Nimbus Voice Match")
            .setContentText("Ждёт голосовую фразу активации")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateRuntimeStatus() {
        val cfg = VoiceMatchStore.config.value
        val trainedCount = cfg.phrases.count { it.enabled && it.isTrained }
        _runtimeStatus.value = when {
            !cfg.enabled -> "Отключено"
            trainedCount == 0 -> "Нет обученных фраз"
            temporarilyPaused -> "Пауза (микрофон занят)"
            cfg.onlyWhenScreenOn && !isScreenOn -> "Сон (экран выключен · 0% батареи)"
            else -> "Слушает ($trainedCount фр.)"
        }
    }

    @SuppressLint("MissingPermission")
    private fun startListeningLoop() {
        listenJob?.cancel()
        listenJob = scope.launch {
            val chunk = ShortArray(480) // 30 ms @ 16 kHz
            val ringCapacity = VoiceMatchDsp.SAMPLE_RATE * 25 / 10 // 2.5s circular buffer
            val ring = ShortArray(ringCapacity)

            while (isActive) {
                val cfg = VoiceMatchStore.config.value
                val activePhrases = cfg.phrases.filter { it.enabled && it.isTrained }
                val shouldPause = !cfg.enabled ||
                    activePhrases.isEmpty() ||
                    temporarilyPaused ||
                    (cfg.onlyWhenScreenOn && !isScreenOn) ||
                    ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.RECORD_AUDIO) !=
                        PackageManager.PERMISSION_GRANTED

                if (shouldPause) {
                    updateRuntimeStatus()
                    delay(350L)
                    continue
                }

                val minBuf = AudioRecord.getMinBufferSize(
                    VoiceMatchDsp.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(chunk.size * 4)

                val record = runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        VoiceMatchDsp.SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2
                    )
                }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }

                if (record == null) {
                    delay(1200L)
                    continue
                }

                var ringWrite = 0
                var ringFilled = 0
                var noiseFloor = 0.012f
                var inSpeech = false
                var speechFrames = 0
                var silenceFrames = 0

                try {
                    record.startRecording()
                    updateRuntimeStatus()
                    while (isActive) {
                        val liveCfg = VoiceMatchStore.config.value
                        if (!liveCfg.enabled ||
                            temporarilyPaused ||
                            (liveCfg.onlyWhenScreenOn && !isScreenOn)
                        ) {
                            break
                        }

                        val read = record.read(chunk, 0, chunk.size)
                        if (read <= 0) {
                            delay(20L)
                            continue
                        }

                        for (i in 0 until read) {
                            ring[ringWrite] = chunk[i]
                            ringWrite = (ringWrite + 1) % ringCapacity
                        }
                        ringFilled = (ringFilled + read).coerceAtMost(ringCapacity)

                        val rms = VoiceMatchDsp.computeRms(chunk, 0, read)
                        val speech = VoiceMatchDsp.isSpeechFrame(chunk, 0, read, noiseFloor)

                        if (!inSpeech) {
                            if (!speech) {
                                noiseFloor = noiseFloor * 0.96f + rms * 0.04f
                            } else {
                                speechFrames++
                                if (speechFrames >= 3) {
                                    inSpeech = true
                                    silenceFrames = 0
                                }
                            }
                        } else {
                            if (speech) {
                                speechFrames++
                                silenceFrames = 0
                            } else {
                                silenceFrames++
                            }

                            // Evaluate once utterance ends (~240 ms pause) or hits 1.9s continuous speech
                            val readyToCheck = (silenceFrames >= 8 && speechFrames >= 8) || speechFrames >= 64
                            if (readyToCheck) {
                                val now = System.currentTimeMillis()
                                if (now - lastTriggerMs >= 2600L) {
                                    val captureLen = minOf(ringFilled, (speechFrames + silenceFrames + 12) * 480)
                                    val utterance = extractRingTail(ring, ringWrite, ringCapacity, captureLen)
                                    val matchedPhrase = matchAgainstEnrolled(utterance, liveCfg)
                                    if (matchedPhrase != null) {
                                        lastTriggerMs = now
                                        Log.i(TAG, "Wake phrase matched: $matchedPhrase")
                                        onWakePhraseDetected(matchedPhrase)
                                        break // yield mic cleanly to Assistant/Live
                                    }
                                }
                                inSpeech = false
                                speechFrames = 0
                                silenceFrames = 0
                            }
                        }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "VoiceMatch listen error: ${t.message}")
                    delay(800L)
                } finally {
                    runCatching { record.stop() }
                    runCatching { record.release() }
                }
            }
        }
    }

    private fun extractRingTail(ring: ShortArray, writePos: Int, cap: Int, len: Int): ShortArray {
        val actual = len.coerceIn(1, cap)
        val out = ShortArray(actual)
        var idx = (writePos - actual + cap) % cap
        for (i in 0 until actual) {
            out[i] = ring[idx]
            idx = (idx + 1) % cap
        }
        return out
    }

    private fun matchAgainstEnrolled(pcm: ShortArray, cfg: VoiceMatchConfig): String? {
        val features = VoiceMatchDsp.extractFeatures(pcm) ?: return null
        var bestPhrase: String? = null
        var bestScore = Float.MAX_VALUE
        for (p in cfg.phrases) {
            if (!p.enabled || !p.isTrained) continue
            val res = VoiceMatchDsp.evaluateMatch(
                live = features,
                samples = p.samples,
                calibratedThreshold = p.calibratedThreshold,
                speakerVoiceprint = p.speakerVoiceprint,
                speakerMinSim = p.speakerMinSim,
                speakerLockEnabled = cfg.speakerLockEnabled,
                sensitivity = cfg.sensitivity
            )
            if (res.matched && res.dtwScore < bestScore) {
                bestScore = res.dtwScore
                bestPhrase = p.phrase
            }
        }
        return bestPhrase
    }

    private fun onWakePhraseDetected(phrase: String) {
        _lastMatchedPhrase.value = phrase
        setTemporarilyPaused(true)
        NimbusHaptics.confirm(applicationContext)
        AssistantOverlayHolder.pendingAutoStartLive = true

        // Prefer native VoiceInteractionSession overlay if Nimbus is the system assistant
        val vis = GeminiVoiceInteractionService.instance
        val launchedViaVis = if (vis != null) {
            runCatching {
                vis.showSession(Bundle.EMPTY, VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT)
                true
            }.getOrDefault(false)
        } else false

        if (!launchedViaVis) {
            runCatching {
                val intent = Intent(applicationContext, AssistantOverlayActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(intent)
            }
        }

        // Safety auto-resume if overlay doesn't take over within 6s
        scope.launch {
            delay(6000L)
            if (!AssistantOverlayHolder.isLiveSessionOpen) {
                setTemporarilyPaused(false)
            }
        }
    }

    companion object {
        private const val TAG = "VoiceMatchService"
        private const val CHANNEL_ID = "nimbus_voice_match_channel"
        private const val NOTIFICATION_ID = 4107

        @Volatile
        private var temporarilyPaused: Boolean = false

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _runtimeStatus = MutableStateFlow("Отключено")
        val runtimeStatus: StateFlow<String> = _runtimeStatus.asStateFlow()

        private val _lastMatchedPhrase = MutableStateFlow<String?>(null)
        val lastMatchedPhrase: StateFlow<String?> = _lastMatchedPhrase.asStateFlow()

        fun setTemporarilyPaused(paused: Boolean) {
            temporarilyPaused = paused
        }

        fun syncWithConfig(context: Context) {
            val appCtx = context.applicationContext
            val cfg = VoiceMatchStore.load(appCtx)
            val hasMic = ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (cfg.enabled && hasMic) {
                val intent = Intent(appCtx, VoiceMatchService::class.java)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        appCtx.startForegroundService(intent)
                    } else {
                        appCtx.startService(intent)
                    }
                }
            } else {
                runCatching { appCtx.stopService(Intent(appCtx, VoiceMatchService::class.java)) }
            }
        }
    }
}
