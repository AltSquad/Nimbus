package app.altsquad.gemini.notifications

import android.app.job.JobParameters
import android.app.job.JobService
import app.altsquad.gemini.NimbusApp
import app.altsquad.gemini.data.CookieVault
import app.altsquad.gemini.network.GeminiWebClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Pure Android JobService (no Google Play Services, no Firebase) that periodically checks
 * the user's latest Gemini conversation for new server-side replies (e.g. scheduled actions / Deep Research).
 */
class NimbusMessagePollJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        if (NimbusApp.isInForeground || !NimbusMessageNotifier.canPostNotifications(applicationContext)) {
            return false
        }
        val vault = CookieVault(applicationContext)
        if (!vault.hasSession()) return false

        pollJob?.cancel()
        pollJob = scope.launch {
            try {
                val client = GeminiWebClient(vault)
                val convs = client.listChats(limit = 3).getOrDefault(emptyList())
                val latest = convs.firstOrNull()
                if (latest != null) {
                    val sig = "${latest.cid}|${latest.title}|${latest.updatedAtMs}|${latest.hasUnreadUpdate}"
                    val prev = NimbusMessageNotifier.getLastPolledHash(applicationContext)
                    if (prev.isNotEmpty() && prev != sig) {
                        val msgs = client.loadChatMessages(latest.cid, limit = 6).getOrDefault(emptyList())
                        val lastReply = msgs.lastOrNull { !it.isUser && it.text.isNotBlank() }?.text?.trim().orEmpty()
                        if (lastReply.isNotEmpty()) {
                            NimbusMessageNotifier.notifyNewGeminiMessage(
                                context = applicationContext,
                                sessionId = latest.cid,
                                chatTitle = latest.title.ifBlank { "Новый ответ Gemini" },
                                messageText = lastReply
                            )
                        }
                    }
                    NimbusMessageNotifier.setLastPolledHash(applicationContext, sig)
                }
            } catch (_: Throwable) {
                // Silent background retry on next JobScheduler window
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        pollJob?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
