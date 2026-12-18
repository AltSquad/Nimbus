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

    @Volatile
    private var cachedScreenSize: Pair<Int, Int>? = null

    suspend fun getScreenResolution(): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        cachedScreenSize?.let { return@withContext it }
        if (refreshStatus() != ShizukuStatus.READY) return@withContext null
        val out = runShell("wm size", timeoutSeconds = 4L).getOrNull().orEmpty()
        val regex = Regex("""(\d{3,4})x(\d{3,4})""")
        val overrideMatch = Regex("""Override size:\s*(\d{3,4})x(\d{3,4})""", RegexOption.IGNORE_CASE).find(out)
        val match = overrideMatch ?: regex.find(out)
        val w = match?.groupValues?.getOrNull(1)?.toIntOrNull()
        val h = match?.groupValues?.getOrNull(2)?.toIntOrNull()
        if (w != null && h != null && w >= 240 && h >= 240) {
            (w to h).also { cachedScreenSize = it }
        } else {
            null
        }
    }

    private fun buildRecordSizeArg(screenSize: Pair<Int, Int>?): String {
        val (w, h) = screenSize ?: return ""
        val targetW = 540
        if (w <= targetW) return ""
        val rawH = (h.toFloat() * targetW / w.toFloat()).toInt()
        val alignedW = ((targetW + 8) / 16) * 16
        val alignedH = (((rawH + 8) / 16) * 16).coerceAtLeast(256)
        return "--size ${alignedW}x${alignedH} "
    }

    private fun sharedShellCacheDir(): File {
        val dir = File(appContext.externalCacheDir ?: appContext.cacheDir, "shizuku_media")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun captureScreenJpeg(maxWidth: Int = 720, quality: Int = 76): ByteArray? = withContext(Dispatchers.IO) {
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
        timeoutSeconds: Long = 16L,
        postSettleMs: Long = 650L
    ): ShizukuRecordedResult = withContext(Dispatchers.IO) {
        if (refreshStatus() != ShizukuStatus.READY) {
            return@withContext ShizukuRecordedResult(
                output = "Ошибка выполнения: Shizuku не подключён или не выдано разрешение",
                mediaBytes = null,
                mediaFileName = null,
                mediaMimeType = null
            )
        }
        val sizeArg = buildRecordSizeArg(getScreenResolution())
        val stamp = System.currentTimeMillis()
        val dir = sharedShellCacheDir()
        val mp4File = File(dir, "action_$stamp.mp4")
        val mp4Path = mp4File.absolutePath.replace("'", "'\\''")
        val settleSec = (postSettleMs.coerceIn(350L, 2000L) / 1000.0)
        // IMPORTANT: never redirect $command stdout/stderr directly to a FUSE/app_data file!
        // Android cmd services (input, pm, am, package, activity) pass stdout/stderr FDs to
        // system_server over Binder, and SELinux rejects FUSE FDs with Failed transaction.
        // Piping through `| cat` keeps the FD as shell:fifo_file (pipefs), which system_server accepts.
        val wrapped = buildString {
            append("screenrecord ${sizeArg}--bit-rate 500000 --time-limit 4 '$mp4Path' </dev/null >/dev/null 2>&1 & ")
            append("REC_PID=$!; ")
            append("sleep 0.15; ")
            append("( $command ) </dev/null 2>&1 | cat; ")
            append("sleep $settleSec; ")
            append("kill -INT \$REC_PID 2>/dev/null; ")
            append("wait \$REC_PID 2>/dev/null")
        }
        try {
            val res = runShell(wrapped, timeoutSeconds = timeoutSeconds)
            val textOut = res.getOrElse { err ->
                "Ошибка выполнения: ${err.message ?: "нет доступа Shizuku"}"
            }.ifBlank { "(пустой вывод)" }
            val mp4Bytes = if (mp4File.exists() && mp4File.length() in 2048L..(2L * 1024L * 1024L)) {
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
        }
    }

    companion object {
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 1715
    }
}
