package app.altsquad.gemini.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import app.altsquad.gemini.MainActivity
import app.altsquad.gemini.NimbusApp
import app.altsquad.gemini.R

/**
 * Pure-Android local notification system for new Gemini replies:
 *  - ZERO Google Play Services (GMS), ZERO Firebase/FCM, ZERO external apps.
 *  - Posts native notifications when a Gemini response completes while Nimbus is in background,
 *    or when the periodic native JobScheduler poller detects a newly updated conversation.
 */
object NimbusMessageNotifier {
    const val CHANNEL_ID = "nimbus_gemini_messages"
    const val EXTRA_OPEN_SESSION_ID = "app.altsquad.gemini.OPEN_SESSION_ID"
    private const val PREFS_NAME = "nimbus_notifications_prefs"
    private const val KEY_ENABLED = "notifications_enabled"
    private const val KEY_LAST_KNOWN_CID_HASH = "last_polled_hash"
    private const val POLL_JOB_ID = 4209

    fun isEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ENABLED, true)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
        syncBackgroundPolling(appCtx)
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Новые сообщения Gemini",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Уведомления о готовых ответах Gemini без Google-сервисов"
        }
        nm.createNotificationChannel(channel)
    }

    fun canPostNotifications(context: Context): Boolean {
        if (!isEnabled(context)) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return true
    }

    fun notifyNewGeminiMessage(
        context: Context,
        sessionId: String?,
        chatTitle: String,
        messageText: String,
        forceEvenIfForeground: Boolean = false
    ) {
        val appCtx = context.applicationContext
        if (!forceEvenIfForeground && NimbusApp.isInForeground) return
        if (!canPostNotifications(appCtx)) return
        val cleanText = messageText.trim()
        if (cleanText.isEmpty()) return

        ensureChannel(appCtx)
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val intent = Intent(appCtx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!sessionId.isNullOrBlank()) {
                putExtra(EXTRA_OPEN_SESSION_ID, sessionId)
            }
        }
        val notifId = (sessionId?.hashCode() ?: chatTitle.hashCode()).and(0x7FFFFFFF).coerceAtLeast(5000)
        val pi = PendingIntent.getActivity(
            appCtx,
            notifId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val preview = cleanText
            .replace(Regex("[#*_`>]+"), "")
            .replace(Regex("""\s+"""), " ")
            .take(260)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(appCtx, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(appCtx)
        }

        val notification = builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(chatTitle.ifBlank { "Новый ответ Gemini" })
            .setContentText(preview.take(90))
            .setStyle(Notification.BigTextStyle().bigText(preview))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        runCatching { nm.notify(notifId, notification) }
    }

    fun getLastPolledHash(context: Context): String {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_KNOWN_CID_HASH, "")
            .orEmpty()
    }

    fun setLastPolledHash(context: Context, hash: String) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_KNOWN_CID_HASH, hash)
            .apply()
    }

    fun syncBackgroundPolling(context: Context) {
        val appCtx = context.applicationContext
        val js = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (!isEnabled(appCtx)) {
            runCatching { js.cancel(POLL_JOB_ID) }
            return
        }
        val component = ComponentName(appCtx, NimbusMessagePollJobService::class.java)
        val info = JobInfo.Builder(POLL_JOB_ID, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(15L * 60L * 1000L) // Android native 15-min battery-friendly poll (0 GMS)
            .setPersisted(false)
            .build()
        runCatching { js.schedule(info) }
    }
}
