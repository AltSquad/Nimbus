package app.altsquad.gemini.shizuku

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.view.KeyEvent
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
 * Bridge to Shizuku for executing on-device ADB shell commands (input tap/swipe/text/keyevent,
 * screencap, uiautomator dump, custom shell commands) without root.
 */
class ShizukuBridge(private val context: Context) {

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
            if (!Shizuku.pingBinder()) {
                ShizukuStatus.BINDER_DEAD
            } else if (Shizuku.isPreV11()) {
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
            if (!Shizuku.shouldShowRequestPermissionRationale()) {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            } else {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            }
            true
        }.getOrDefault(false)
    }

    private fun spawnShizukuProcess(cmd: Array<String>): Process {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        method.isAccessible = true
        return method.invoke(null, cmd, null, null) as Process
    }

    suspend fun runShell(command: String, timeoutSeconds: Long = 10L): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (refreshStatus() != ShizukuStatus.READY) {
                throw IllegalStateException("Shizuku не подключён или не выдано разрешение")
            }
            val proc = spawnShizukuProcess(arrayOf("sh", "-c", command))
            val stdout = proc.inputStream.bufferedReader().use { it.readText() }
            val stderr = proc.errorStream.bufferedReader().use { it.readText() }
            proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            runCatching { proc.destroy() }
            if (stderr.isNotBlank() && stdout.isBlank()) stderr.trim() else stdout.trim()
        }
    }

    suspend fun tap(x: Int, y: Int): Result<String> {
        return runShell("input tap $x $y")
    }

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 280): Result<String> {
        val safeDur = durationMs.coerceIn(60, 2000)
        return runShell("input swipe $x1 $y1 $x2 $y2 $safeDur")
    }

    suspend fun keyEvent(keyCode: Int): Result<String> {
        return runShell("input keyevent $keyCode")
    }

    suspend fun typeText(text: String): Result<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return Result.success("")
        val isPureAscii = clean.all { it.code in 32..126 && it != '\'' && it != '"' && it != '\\' }
        return if (isPureAscii) {
            val escaped = clean.replace(" ", "%s")
            runShell("input text '$escaped'")
        } else {
            // Copy Unicode/Cyrillic text to clipboard on main thread and paste via KEYCODE_PASTE (279)
            withContext(Dispatchers.Main) {
                runCatching {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("NimbusCursor", clean))
                }
            }
            runShell("input keyevent ${KeyEvent.KEYCODE_PASTE}")
        }
    }

    suspend fun getScreenSize(): Pair<Int, Int> {
        val res = runShell("wm size").getOrNull().orEmpty()
        val match = Regex("(\\d+)x(\\d+)").findAll(res).lastOrNull()
        if (match != null) {
            val w = match.groupValues[1].toIntOrNull()
            val h = match.groupValues[2].toIntOrNull()
            if (w != null && h != null && w > 100 && h > 100) {
                return w to h
            }
        }
        val dm = context.resources.displayMetrics
        return dm.widthPixels.coerceAtLeast(720) to dm.heightPixels.coerceAtLeast(1280)
    }

    /**
     * Captures the current screen directly from `screencap -p` stdout into a PNG file.
     */
    suspend fun captureScreenPng(outFile: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (refreshStatus() != ShizukuStatus.READY) {
                throw IllegalStateException("Shizuku не готов для захвата экрана")
            }
            val proc = spawnShizukuProcess(arrayOf("screencap", "-p"))
            val buffer = ByteArrayOutputStream()
            proc.inputStream.use { input ->
                val chunk = ByteArray(16384)
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    buffer.write(chunk, 0, read)
                }
            }
            proc.waitFor(8L, TimeUnit.SECONDS)
            runCatching { proc.destroy() }
            val bytes = buffer.toByteArray()
            if (bytes.size < 1024) {
                throw IllegalStateException("Пустой скриншот от screencap")
            }
            outFile.parentFile?.mkdirs()
            outFile.writeBytes(bytes)
            outFile
        }
    }

    /**
     * Captures a compact, token-efficient UI hierarchy list of clickable/text elements with screen bounds
     * so the Coordinator/Cursor agent can navigate without sending full video/images every step.
     */
    suspend fun dumpUiHierarchyCompact(maxNodes: Int = 45): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = runShell("uiautomator dump /dev/tty 2>/dev/null", timeoutSeconds = 8L).getOrThrow()
            val nodeRegex = Regex("<node\\s+([^>]+)>")
            val textRegex = Regex("""text="([^"]*)"""")
            val descRegex = Regex("""content-desc="([^"]*)"""")
            val clickRegex = Regex("""clickable="(true|false)"""")
            val boundsRegex = Regex("""bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"""")

            val lines = mutableListOf<String>()
            for (m in nodeRegex.findAll(raw)) {
                val attrs = m.groupValues[1]
                val text = textRegex.find(attrs)?.groupValues?.get(1).orEmpty().trim()
                val desc = descRegex.find(attrs)?.groupValues?.get(1).orEmpty().trim()
                val clickable = clickRegex.find(attrs)?.groupValues?.get(1) == "true"
                val label = text.ifBlank { desc }
                if (label.isBlank() && !clickable) continue
                val b = boundsRegex.find(attrs) ?: continue
                val x1 = b.groupValues[1].toIntOrNull() ?: continue
                val y1 = b.groupValues[2].toIntOrNull() ?: continue
                val x2 = b.groupValues[3].toIntOrNull() ?: continue
                val y2 = b.groupValues[4].toIntOrNull() ?: continue
                val cx = (x1 + x2) / 2
                val cy = (y1 + y2) / 2
                val tag = if (clickable) "BTN" else "TXT"
                val shortLabel = label.take(48).replace('\n', ' ')
                lines += "[$tag] \"$shortLabel\" @ ($cx,$cy)"
                if (lines.size >= maxNodes) break
            }
            lines.joinToString("\n").ifBlank { "(UI-дерево пусто)" }
        }
    }

    companion object {
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 1713
    }
}
