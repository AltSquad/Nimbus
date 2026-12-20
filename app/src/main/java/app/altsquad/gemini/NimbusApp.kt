package app.altsquad.gemini

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import app.altsquad.gemini.data.ApiKeyPoolStore
import app.altsquad.gemini.notifications.NimbusMessageNotifier
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

class NimbusApp : Application() {

    private val startedActivities = AtomicInteger(0)

    override fun onCreate() {
        super.onCreate()
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                saveCrashReport(applicationContext, thread.name, throwable)
            }
            prevHandler?.uncaughtException(thread, throwable)
        }

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                isInForeground = startedActivities.incrementAndGet() > 0
            }

            override fun onActivityStopped(activity: Activity) {
                isInForeground = startedActivities.decrementAndGet().coerceAtLeast(0) > 0
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        runCatching {
            ApiKeyPoolStore.load(applicationContext)
        }
        runCatching {
            NimbusMessageNotifier.ensureChannel(applicationContext)
            NimbusMessageNotifier.syncBackgroundPolling(applicationContext)
        }
        runCatching {
            app.altsquad.gemini.voice.VoiceMatchService.syncWithConfig(applicationContext)
        }
    }

    companion object {
        private const val CRASH_FILE = "last_crash.txt"

        @Volatile
        var isInForeground: Boolean = false
            private set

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
