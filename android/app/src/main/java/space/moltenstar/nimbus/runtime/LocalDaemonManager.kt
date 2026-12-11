package space.moltenstar.nimbus.runtime

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class LocalDaemonStatus(
    val running: Boolean = false,
    val starting: Boolean = false,
    val alpineReady: Boolean = false,
    val binaryPresent: Boolean = false,
    val prootPresent: Boolean = false,
    val workspacePath: String = "",
    val message: String? = null,
)

object LocalDaemonManager {
    const val LOCAL_PORT = 8787
    const val LOCAL_URL = "http://127.0.0.1:$LOCAL_PORT"

    private val mutex = Mutex()
    private var process: Process? = null

    private val _status = MutableStateFlow(LocalDaemonStatus())
    val status: StateFlow<LocalDaemonStatus> = _status.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    fun isBinaryBundled(context: Context): Boolean {
        val libDir = File(context.applicationInfo.nativeLibraryDir)
        return File(libDir, "libnimbus.so").exists()
    }

    fun workspaceDir(context: Context): File {
        val dir = File(context.filesDir, "workspace")
        if (!dir.exists()) {
            dir.mkdirs()
            File(dir, "README.md").writeText(
                "# Nimbus Local Workspace\n\n" +
                    "This folder is mounted at `/workspace` inside the embedded Alpine Linux environment.\n" +
                    "You can ask Nimbus to create projects, edit code, and run shell commands (including `apk add git python3 nodejs`) right on your device.\n"
            )
        }
        return dir
    }

    suspend fun ensureStarted(
        context: Context,
        onStep: (String) -> Unit = {},
    ): Result<LocalDaemonStatus> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val libDir = File(context.applicationInfo.nativeLibraryDir)
            val nimbusBin = File(libDir, "libnimbus.so")
            val prootBin = File(libDir, "libproot.so")
            val prootLoader = File(libDir, "libproot-loader.so")
            val workspace = workspaceDir(context)

            if (!nimbusBin.exists()) {
                val st = LocalDaemonStatus(
                    running = false,
                    starting = false,
                    binaryPresent = false,
                    prootPresent = prootBin.exists(),
                    workspacePath = workspace.absolutePath,
                    message = "Embedded libnimbus.so not bundled in this APK build",
                )
                _status.value = st
                return@withContext Result.failure(IllegalStateException(st.message))
            }

            if (process?.isAlive == true && pingLocalHealth()) {
                val st = _status.value.copy(
                    running = true,
                    starting = false,
                    binaryPresent = true,
                    prootPresent = prootBin.exists(),
                    alpineReady = AlpineBootstrap.isReady(context) && prootBin.exists(),
                    workspacePath = workspace.absolutePath,
                    message = null,
                )
                _status.value = st
                return@withContext Result.success(st)
            }

            _status.value = _status.value.copy(
                starting = true,
                binaryPresent = true,
                prootPresent = prootBin.exists(),
                workspacePath = workspace.absolutePath,
                message = "Preparing Alpine Linux environment...",
            )

            var alpineReady = false
            if (prootBin.exists()) {
                onStep("Preparing Alpine Linux rootfs...")
                alpineReady = runCatching {
                    AlpineBootstrap.ensureExtracted(context, onStep)
                }.getOrDefault(false)
            }

            onStep("Starting local Nimbus daemon...")
            val homeDir = File(context.filesDir, "home").apply { mkdirs() }
            val configDir = File(homeDir, ".config").apply { mkdirs() }
            val dataDir = File(homeDir, ".local/share").apply { mkdirs() }
            val tmpDir = File(context.cacheDir, "tmp").apply { mkdirs() }
            val prootTmpDir = File(context.cacheDir, "proot-tmp").apply { mkdirs() }

            stopLocked()

            val pb = ProcessBuilder(
                nimbusBin.absolutePath,
                "-C",
                workspace.absolutePath,
                "serve",
                "--host",
                "127.0.0.1",
                "--port",
                LOCAL_PORT.toString(),
            )
            pb.directory(workspace)
            pb.redirectErrorStream(true)

            val env = pb.environment()
            env["HOME"] = homeDir.absolutePath
            env["XDG_CONFIG_HOME"] = configDir.absolutePath
            env["XDG_DATA_HOME"] = dataDir.absolutePath
            env["TMPDIR"] = tmpDir.absolutePath
            env["TERM"] = "xterm-256color"

            if (alpineReady && prootBin.exists()) {
                env["NIMBUS_PROOT_BIN"] = prootBin.absolutePath
                env["NIMBUS_ALPINE_ROOTFS"] = AlpineBootstrap.rootfsDir(context).absolutePath
                env["NIMBUS_PROOT_TMP"] = prootTmpDir.absolutePath
                if (prootLoader.exists()) {
                    env["NIMBUS_PROOT_LOADER"] = prootLoader.absolutePath
                }
            }

            val proc = runCatching { pb.start() }.getOrElse { err ->
                val st = LocalDaemonStatus(
                    running = false,
                    starting = false,
                    alpineReady = alpineReady,
                    binaryPresent = true,
                    prootPresent = prootBin.exists(),
                    workspacePath = workspace.absolutePath,
                    message = "Failed to spawn local daemon: ${err.message}",
                )
                _status.value = st
                return@withContext Result.failure(err)
            }
            process = proc

            // Drain process stdout/stderr on a background thread
            Thread({
                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            val current = _logs.value
                            _logs.value = (current + line).takeLast(80)
                            line = reader.readLine()
                        }
                    }
                }
            }, "nimbus-daemon-log").apply {
                isDaemon = true
                start()
            }

            // Wait for 127.0.0.1:8787/api/health to respond
            repeat(40) {
                if (!proc.isAlive) {
                    val lastLog = _logs.value.lastOrNull() ?: "exit code ${proc.exitValue()}"
                    val st = LocalDaemonStatus(
                        running = false,
                        starting = false,
                        alpineReady = alpineReady,
                        binaryPresent = true,
                        prootPresent = prootBin.exists(),
                        workspacePath = workspace.absolutePath,
                        message = "Local daemon exited: $lastLog",
                    )
                    _status.value = st
                    return@withContext Result.failure(IllegalStateException(st.message))
                }
                if (pingLocalHealth()) {
                    val st = LocalDaemonStatus(
                        running = true,
                        starting = false,
                        alpineReady = alpineReady,
                        binaryPresent = true,
                        prootPresent = prootBin.exists(),
                        workspacePath = workspace.absolutePath,
                        message = null,
                    )
                    _status.value = st
                    return@withContext Result.success(st)
                }
                delay(200)
            }

            val st = LocalDaemonStatus(
                running = false,
                starting = false,
                alpineReady = alpineReady,
                binaryPresent = true,
                prootPresent = prootBin.exists(),
                workspacePath = workspace.absolutePath,
                message = "Timed out waiting for local daemon on 127.0.0.1:$LOCAL_PORT",
            )
            _status.value = st
            Result.failure(IllegalStateException(st.message))
        }
    }

    suspend fun restart(context: Context, onStep: (String) -> Unit = {}): Result<LocalDaemonStatus> {
        stop()
        return ensureStarted(context, onStep)
    }

    suspend fun stop() = mutex.withLock {
        stopLocked()
    }

    fun stopSync() {
        stopLocked()
    }

    private fun stopLocked() {
        process?.let { p ->
            runCatching { p.destroy() }
            runCatching { p.destroyForcibly() }
        }
        process = null
        _status.value = _status.value.copy(running = false, starting = false)
    }

    private fun pingLocalHealth(): Boolean {
        return runCatching {
            val conn = (URL("$LOCAL_URL/api/health").openConnection() as HttpURLConnection).apply {
                connectTimeout = 500
                readTimeout = 500
                requestMethod = "GET"
            }
            try {
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }
}
