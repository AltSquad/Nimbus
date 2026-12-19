package app.altsquad.gemini.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import app.altsquad.gemini.MainActivity
import app.altsquad.gemini.R
import app.altsquad.gemini.data.CookieVault
import app.altsquad.gemini.data.LimitsAnalyticsStore
import app.altsquad.gemini.network.GeminiWebClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NimbusLimitsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            renderWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_LIMITS) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val vault = CookieVault(context.applicationContext)
                    val activeId = vault.getActiveAccountId()
                    val activeAcc = vault.getSavedAccounts().firstOrNull { it.id == activeId }
                    val hasAiStudioKey = !vault.getLiveApiKey(activeId).isNullOrBlank()
                    if (vault.hasSession() && !vault.isGuestMode()) {
                        val client = GeminiWebClient(vault)
                        runCatching { client.initSession(allowGuest = false) }
                        client.fetchUsageLimits().onSuccess { limits ->
                            LimitsAnalyticsStore.recordGeminiLimits(
                                context = context.applicationContext,
                                accountId = activeId,
                                accountEmail = activeAcc?.email,
                                limits = limits,
                                hasAiStudioKey = hasAiStudioKey
                            )
                        }
                    } else {
                        LimitsAnalyticsStore.syncAiStudioToWidgetSnapshot(
                            context = context.applicationContext,
                            accountId = activeId,
                            accountEmail = activeAcc?.email,
                            hasAiStudioKey = hasAiStudioKey
                        )
                    }
                    requestUpdate(context.applicationContext)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_LIMITS = "app.altsquad.gemini.widget.ACTION_REFRESH_LIMITS"

        fun requestUpdate(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val mgr = AppWidgetManager.getInstance(appCtx)
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, NimbusLimitsWidgetProvider::class.java))
                for (id in ids) {
                    renderWidget(appCtx, mgr, id)
                }
            }
        }

        private fun renderWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_nimbus_limits)
            val snap = LimitsAnalyticsStore.loadWidgetSnapshot(context)

            val titleAccount = snap.accountEmail.ifBlank { "Активный аккаунт" }
            views.setTextViewText(R.id.widget_account_label, "$titleAccount · ${snap.planLabel}")

            if (snap.currentPercentUsed >= 0) {
                val pct = snap.currentPercentUsed.coerceIn(0, 100)
                views.setTextViewText(R.id.widget_current_percent, "$pct%")
                views.setProgressBar(R.id.widget_current_progress, 100, pct, false)
                val burnOrReset = when {
                    snap.currentBurnText.isNotBlank() -> snap.currentBurnText
                    snap.currentResetEpoch > 0L -> "Сброс в ${formatTime(snap.currentResetEpoch * 1000L)}"
                    else -> "Текущее окно Gemini"
                }
                views.setTextViewText(R.id.widget_current_meta, burnOrReset)
            } else {
                views.setTextViewText(R.id.widget_current_percent, "—")
                views.setProgressBar(R.id.widget_current_progress, 100, 0, false)
                views.setTextViewText(R.id.widget_current_meta, "Нажмите для обновления лимитов")
            }

            if (snap.weeklyPercentUsed >= 0) {
                val wpct = snap.weeklyPercentUsed.coerceIn(0, 100)
                views.setViewVisibility(R.id.widget_weekly_row, View.VISIBLE)
                views.setTextViewText(R.id.widget_weekly_percent, "$wpct%")
                views.setProgressBar(R.id.widget_weekly_progress, 100, wpct, false)
            } else {
                views.setViewVisibility(R.id.widget_weekly_row, View.GONE)
            }

            if (snap.hasAiStudioKey) {
                views.setViewVisibility(R.id.widget_aistudio_container, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_aistudio_status,
                    "AI Studio · ${snap.aiStudioStatus}"
                )
                views.setTextViewText(
                    R.id.widget_aistudio_metrics,
                    "Live: ${snap.aiStudioLiveMinutes} мин (${snap.aiStudioLiveSessions}) · Decision 2: ${snap.aiStudioDecisionCalls} запр."
                )
            } else {
                views.setViewVisibility(R.id.widget_aistudio_container, View.GONE)
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                1001,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPending)

            val refreshIntent = Intent(context, NimbusLimitsWidgetProvider::class.java).apply {
                action = ACTION_REFRESH_LIMITS
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                1002,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun formatTime(epochMs: Long): String {
            return runCatching {
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))
            }.getOrDefault("")
        }
    }
}
