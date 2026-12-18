package app.altsquad.gemini.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

enum class ShizukuStatus {
    BINDER_DEAD,
    PERMISSION_REQUIRED,
    READY
}

/**
 * Minimal Shizuku bridge for checking permission and executing ADB shell commands on-device.
 */
data class ShizukuRecordedResult(
    val output: String,
    val mediaBytes: ByteArray?,
    val mediaFileName: String?,
    val mediaMimeType: String?
)

class ShizukuBridge(context: Context) {

    private val appContext: Context = context.applicationContext

    private val _status = MutableStateFlow(ShizukuStatus.BINDER_DEAD)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        _status.value = ShizukuStatus.BINDER_DEAD
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
            _status.value = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                ShizukuStatus.READY
            } else {
                ShizukuStatus.PERMISSION_REQUIRED
            }
        }
    }

    private var listenersRegistered = false

    fun attach() {
        if (!listenersRegistered) {
            runCatching {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
                listenersRegistered = true
            }
        }
        refreshStatus()
    }

    fun detach() {
        if (listenersRegistered) {
            runCatching {
                Shizuku.removeBinderReceivedListener(binderReceivedListener)
                Shizuku.removeBinderDeadListener(binderDeadListener)
                Shizuku.removeRequestPermissionResultListener(permissionResultListener)
            }
            listenersRegistered = false
        }
    }

    fun refreshStatus(): ShizukuStatus {
        val next = runCatching {
            if (!Shizuku.pingBinder() || Shizuku.isPreV11()) {
                ShizukuStatus.BINDER_DEAD
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                ShizukuStatus.READY
            } else {
                ShizukuStatus.PERMISSION_REQUIRED
            }
        }.getOrDefault(ShizukuStatus.BINDER_DEAD)
        _status.value = next
        return next
    }

    fun requestPermission(): Boolean {
        val st = refreshStatus()
        if (st == ShizukuStatus.READY) return true
        if (st == ShizukuStatus.BINDER_DEAD) return false
        return runCatching {
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            true
        }.getOrDefault(false)
    }

    suspend fun runShell(command: String, timeoutSeconds: Long = 15L): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (refreshStatus() != ShizukuStatus.READY) {
                throw IllegalStateException("Shizuku не подключён или не выдано разрешение")
            }
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val proc = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val stdout = proc.inputStream.bufferedReader().use { it.readText() }
            val stderr = proc.errorStream.bufferedReader().use { it.readText() }
            proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            runCatching { proc.destroy() }
            when {
                stdout.isNotBlank() && stderr.isNotBlank() -> "${stdout.trim()}\n\n[stderr]\n${stderr.trim()}"
                stderr.isNotBlank() -> stderr.trim()
                stdout.isNotBlank() -> stdout.trim()
                else -> "(пустой вывод)"
            }
        }
    }

    private fun sharedShellCacheDir(): File {
        val dir = File(appContext.externalCacheDir ?: appContext.cacheDir, "shizuku_media")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun captureScreenJpeg(maxWidth: Int = 720, quality: Int = 82): ByteArray? = withContext(Dispatchers.IO) {
        if (refreshStatus() != ShizukuStatus.READY) return@withContext null
        val pngFile = File(sharedShellCacheDir(), "screen_${System.currentTimeMillis()}.png")
        try {
            val escapedPath = pngFile.absolutePath.replace("'", "'\\''")
            val res = runShell("screencap -p '$escapedPath'", timeoutSeconds = 8L)
            if (res.isFailure || !pngFile.exists() || pngFile.length() <= 0L) return@withContext null
            val bmp = BitmapFactory.decodeFile(pngFile.absolutePath) ?: return@withContext null
            try {
                val scaled = if (bmp.width > maxWidth && maxWidth > 0) {
                    val targetH = ((bmp.height.toFloat() / bmp.width.toFloat()) * maxWidth).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(bmp, maxWidth, targetH, true)
                } else {
                    bmp
                }
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                if (scaled !== bmp) scaled.recycle()
                out.toByteArray().takeIf { it.isNotEmpty() }
            } finally {
                bmp.recycle()
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { pngFile.delete() }
        }
    }

    suspend fun runShellWithScreenRecord(
        command: String,
        timeoutSeconds: Long = 26L,
        postSettleMs: Long = 1200L
    ): ShizukuRecordedResult = withContext(Dispatchers.IO) {
        if (refreshStatus() != ShizukuStatus.READY) {
            return@withContext ShizukuRecordedResult(
                output = "Ошибка выполнения: Shizuku не подключён или не выдано разрешение",
                mediaBytes = null,
                mediaFileName = null,
                mediaMimeType = null
            )
        }
        val stamp = System.currentTimeMillis()
        val dir = sharedShellCacheDir()
        val mp4File = File(dir, "action_$stamp.mp4")
        val outFile = File(dir, "action_$stamp.txt")
        val mp4Path = mp4File.absolutePath.replace("'", "'\\''")
        val outPath = outFile.absolutePath.replace("'", "'\\''")
        val settleSec = (postSettleMs.coerceIn(400L, 3000L) / 1000.0)
        val wrapped = buildString {
            append("screenrecord --bit-rate 1500000 --time-limit 12 '$mp4Path' >/dev/null 2>&1 & ")
            append("REC_PID=$!; ")
            append("sleep 0.25; ")
            append("( $command ) >'$outPath' 2>&1; ")
            append("sleep $settleSec; ")
            append("kill -INT \$REC_PID 2>/dev/null; ")
            append("wait \$REC_PID 2>/dev/null; ")
            append("cat '$outPath' 2>/dev/null")
        }
        try {
            val res = runShell(wrapped, timeoutSeconds = timeoutSeconds)
            val textOut = when {
                outFile.exists() && outFile.length() > 0L ->
                    runCatching { outFile.readText() }.getOrDefault("").ifBlank { "(пустой вывод)" }
                else ->
                    res.getOrElse { err -> "Ошибка выполнения: ${err.message ?: "нет доступа Shizuku"}" }
            }
            val mp4Bytes = if (mp4File.exists() && mp4File.length() in 2048L..(14L * 1024L * 1024L)) {
                runCatching { mp4File.readBytes() }.getOrNull()
            } else {
                null
            }
            if (mp4Bytes != null && mp4Bytes.isNotEmpty()) {
                ShizukuRecordedResult(
                    output = textOut,
                    mediaBytes = mp4Bytes,
                    mediaFileName = "shizuku_action.mp4",
                    mediaMimeType = "video/mp4"
                )
            } else {
                val fallbackShot = captureScreenJpeg()
                ShizukuRecordedResult(
                    output = textOut,
                    mediaBytes = fallbackShot,
                    mediaFileName = if (fallbackShot != null) "shizuku_after.jpg" else null,
                    mediaMimeType = if (fallbackShot != null) "image/jpeg" else null
                )
            }
        } finally {
            runCatching { mp4File.delete() }
            runCatching { outFile.delete() }
        }
    }

    companion object {
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 1715
    }
}
