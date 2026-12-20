package app.altsquad.gemini

import android.app.Application
import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NimbusApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                saveCrashReport(applicationContext, thread.name, throwable)
            }
            prevHandler?.uncaughtException(thread, throwable)
        }
        runCatching {
            app.altsquad.gemini.voice.VoiceMatchService.syncWithConfig(applicationContext)
        }
    }

    companion object {
        private const val CRASH_FILE = "last_crash.txt"

        fun saveCrashReport(context: Context, threadName: String, throwable: Throwable) {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val report = buildString {
                appendLine("Nimbus v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Time: $ts")
                appendLine("Thread: $threadName")
                appendLine()
                append(sw.toString().take(6000))
            }
            File(context.filesDir, CRASH_FILE).writeText(report)
        }

        fun consumeCrashReport(context: Context): String? {
            val file = File(context.filesDir, CRASH_FILE)
            if (!file.exists()) return null
            val text = runCatching { file.readText() }.getOrNull()
            return text?.takeIf { it.isNotBlank() }
        }

        fun clearCrashReport(context: Context) {
            runCatching { File(context.filesDir, CRASH_FILE).delete() }
        }
    }
}
