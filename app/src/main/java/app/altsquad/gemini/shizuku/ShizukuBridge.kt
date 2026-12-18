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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.TimeUnit

enum class ShizukuStatus {
    BINDER_DEAD,
    PERMISSION_REQUIRED,
    READY
}

/**
 * Bridge to Shizuku for executing on-device ADB shell commands and driving a REAL Android OS
 * mouse pointer (InputDevice.SOURCE_MOUSE via ShizukuMouseInjector + app_process) with
 * automatic fallback to `input tap` / `input swipe`.
 */
class ShizukuBridge(private val context: Context) {

    private val _status = MutableStateFlow(ShizukuStatus.BINDER_DEAD)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val _realMouseActive = MutableStateFlow(false)
    val realMouseActive: StateFlow<Boolean> = _realMouseActive.asStateFlow()

    private val mouseMutex = Mutex()
    private var mouseProc: Process? = null
    private var mouseWriter: BufferedWriter? = null
    private var mouseReader: BufferedReader? = null

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        _status.value = ShizukuStatus.BINDER_DEAD
        stopRealMouseDaemonInternal()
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
        stopRealMouseDaemonInternal()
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
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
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

    /**
     * Ensures the persistent `app_process` real OS mouse daemon (SOURCE_MOUSE) is running.
     */
    private fun ensureRealMouseDaemonLocked(): Boolean {
        val existing = mouseProc
        if (existing != null) {
            val alive = runCatching {
                existing.exitValue()
                false
            }.getOrDefault(true)
            if (alive && mouseWriter != null && mouseReader != null) {
                _realMouseActive.value = true
                return true
            }
            stopRealMouseDaemonInternal()
        }
        if (refreshStatus() != ShizukuStatus.READY) return false

        val pkg = context.packageName
        val launchCmd = "APK=\$(pm path $pkg | head -n1 | cut -d: -f2); " +
            "CLASSPATH=\"\$APK\" app_process / app.altsquad.gemini.shizuku.ShizukuMouseInjector"
        return runCatching {
            val proc = spawnShizukuProcess(arrayOf("sh", "-c", launchCmd))
            val reader = BufferedReader(InputStreamReader(proc.inputStream))
            val writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
            val readyLine = reader.readLine()
            if (readyLine == "READY") {
                mouseProc = proc
                mouseReader = reader
                mouseWriter = writer
                _realMouseActive.value = true
                true
            } else {
                runCatching { proc.destroy() }
                _realMouseActive.value = false
                false
            }
        }.getOrElse {
            _realMouseActive.value = false
            false
        }
    }

    private fun stopRealMouseDaemonInternal() {
        runCatching {
            mouseWriter?.write("QUIT\n")
            mouseWriter?.flush()
        }
        runCatching { mouseWriter?.close() }
        runCatching { mouseReader?.close() }
        runCatching { mouseProc?.destroy() }
        mouseWriter = null
        mouseReader = null
        mouseProc = null
        _realMouseActive.value = false
    }

    private suspend fun sendRealMouseCommand(cmdLine: String): Boolean = withContext(Dispatchers.IO) {
        mouseMutex.withLock {
            if (!ensureRealMouseDaemonLocked()) return@withLock false
            runCatching {
                val w = mouseWriter ?: return@runCatching false
                val r = mouseReader ?: return@runCatching false
                w.write(cmdLine)
                w.newLine()
                w.flush()
                val resp = r.readLine()
                if (resp == "OK") {
                    true
                } else {
                    stopRealMouseDaemonInternal()
                    false
                }
            }.getOrElse {
                stopRealMouseDaemonInternal()
                false
            }
        }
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

    suspend fun moveMouse(x: Int, y: Int, durationMs: Int = 220): Result<String> {
        if (sendRealMouseCommand("MOVE $x $y $durationMs")) {
            return Result.success("real_mouse_move")
        }
        return Result.success("fallback_noop")
    }

    suspend fun tap(x: Int, y: Int): Result<String> {
        if (sendRealMouseCommand("CLICK $x $y")) {
            return Result.success("real_mouse_click")
        }
        return runShell("input mouse tap $x $y 2>/dev/null || input tap $x $y")
    }

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 300): Result<String> {
        val safeDur = durationMs.coerceIn(80, 2000)
        if (sendRealMouseCommand("DRAG $x1 $y1 $x2 $y2 $safeDur")) {
            return Result.success("real_mouse_drag")
        }
        return runShell("input swipe $x1 $y1 $x2 $y2 $safeDur")
    }

    suspend fun scroll(x: Int, y: Int, vscroll: Float): Result<String> {
        if (sendRealMouseCommand("SCROLL $x $y $vscroll")) {
            return Result.success("real_mouse_scroll")
        }
        val dy = if (vscroll < 0f) -480 else 480
        return runShell("input swipe $x $y $x ${(y + dy).coerceAtLeast(100)} 280")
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

    suspend fun dumpUiHierarchyCompact(maxNodes: Int = 50): Result<String> = withContext(Dispatchers.IO) {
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
