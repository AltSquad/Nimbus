package app.altsquad.gemini.shizuku

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

enum class ShizukuStatus {
    BINDER_DEAD,
    PERMISSION_REQUIRED,
    READY
}

/**
 * Minimal Shizuku bridge for checking permission and executing ADB shell commands on-device.
 */
class ShizukuBridge(@Suppress("UNUSED_PARAMETER") context: Context) {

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

    companion object {
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 1715
    }
}
