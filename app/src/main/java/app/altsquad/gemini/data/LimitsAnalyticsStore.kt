package app.altsquad.gemini.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.max
import kotlin.math.roundToInt

@Serializable
data class LimitBurnSample(
    val timestampMs: Long,
    val percentUsed: Int,
    val resetEpochSeconds: Long? = null
)

data class BurnRateForecast(
    val percentPerHour: Double,
    val estimatedHoursLeft: Double?,
    val summaryText: String,
    val isEstimatedFromWindow: Boolean = false
)

@Serializable
data class AiStudioDailyCounters(
    val dayUtc: String = "",
    val liveSessions: Int = 0,
    val liveSeconds: Long = 0L,
    val decisionCalls: Int = 0,
    val lastStatus: String = "Готов",
    val lastDecisionLatencyMs: Long = 0L,
    val lastUpdatedMs: Long = 0L
)

@Serializable
data class WidgetLimitsSnapshot(
    val accountEmail: String = "",
    val planLabel: String = "Free",
    val currentPercentUsed: Int = -1,
    val currentResetEpoch: Long = 0L,
    val currentBurnText: String = "",
    val weeklyPercentUsed: Int = -1,
    val weeklyResetEpoch: Long = 0L,
    val weeklyBurnText: String = "",
    val hasAiStudioKey: Boolean = false,
    val aiStudioLiveSessions: Int = 0,
    val aiStudioLiveMinutes: Int = 0,
    val aiStudioDecisionCalls: Int = 0,
    val aiStudioStatus: String = "Готов",
    val updatedAtMs: Long = 0L
)

object LimitsAnalyticsStore {
    private const val PREFS_NAME = "nimbus_limits_analytics"
    private const val KEY_BURN_PREFIX = "burn_samples_"
    private const val KEY_AISTUDIO_PREFIX = "aistudio_daily_"
    private const val KEY_WIDGET_SNAPSHOT = "widget_snapshot_json"
    private val lock = Any()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun scopeKey(accountId: String?): String =
        accountId?.trim()?.takeIf { it.isNotEmpty() } ?: "guest"

    private fun todayUtc(): String = LocalDate.now(ZoneOffset.UTC).toString()

    fun recordGeminiLimits(
        context: Context,
        accountId: String?,
        accountEmail: String?,
        limits: RealUsageLimits,
        hasAiStudioKey: Boolean
    ) {
        val now = System.currentTimeMillis()
        val scope = scopeKey(accountId)

        val currentForecast = limits.currentWindow?.let { win ->
            appendSampleAndCompute(
                context = context,
                key = "${KEY_BURN_PREFIX}${scope}_current",
                nowMs = now,
                window = win,
                defaultWindowHours = 5.0
            )
        }
        val weeklyForecast = limits.weeklyWindow?.let { win ->
            appendSampleAndCompute(
                context = context,
                key = "${KEY_BURN_PREFIX}${scope}_weekly",
                nowMs = now,
                window = win,
                defaultWindowHours = 168.0
            )
        }

        val aiStudio = getAiStudioCounters(context, accountId)
        val snapshot = WidgetLimitsSnapshot(
            accountEmail = accountEmail?.trim().orEmpty(),
            planLabel = limits.planLabel?.takeIf { it.isNotBlank() } ?: "Free",
            currentPercentUsed = limits.currentWindow?.percentUsed ?: -1,
            currentResetEpoch = limits.currentWindow?.resetEpochSeconds ?: 0L,
            currentBurnText = currentForecast?.summaryText.orEmpty(),
            weeklyPercentUsed = limits.weeklyWindow?.percentUsed ?: -1,
            weeklyResetEpoch = limits.weeklyWindow?.resetEpochSeconds ?: 0L,
            weeklyBurnText = weeklyForecast?.summaryText.orEmpty(),
            hasAiStudioKey = hasAiStudioKey,
            aiStudioLiveSessions = aiStudio.liveSessions,
            aiStudioLiveMinutes = ((aiStudio.liveSeconds + 30L) / 60L).toInt(),
            aiStudioDecisionCalls = aiStudio.decisionCalls,
            aiStudioStatus = aiStudio.lastStatus,
            updatedAtMs = now
        )
        saveWidgetSnapshot(context, snapshot)
    }

    fun getBurnForecast(
        context: Context,
        accountId: String?,
        window: UsageWindow?,
        isWeekly: Boolean
    ): BurnRateForecast? {
        if (window == null) return null
        val scope = scopeKey(accountId)
        val key = "${KEY_BURN_PREFIX}${scope}_${if (isWeekly) "weekly" else "current"}"
        val samples = loadSamples(context, key)
        return computeForecast(
            samples = samples,
            window = window,
            nowMs = System.currentTimeMillis(),
            defaultWindowHours = if (isWeekly) 168.0 else 5.0
        )
    }

    fun recordAiStudioLiveSessionStart(context: Context, accountId: String?) {
        updateAiStudioCounters(context, accountId) { cur ->
            cur.copy(
                liveSessions = cur.liveSessions + 1,
                lastStatus = "Активен",
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    fun recordAiStudioLiveDuration(context: Context, accountId: String?, durationSeconds: Long) {
        if (durationSeconds <= 0L) return
        updateAiStudioCounters(context, accountId) { cur ->
            cur.copy(
                liveSeconds = cur.liveSeconds + durationSeconds,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    fun recordAiStudioDecisionCall(
        context: Context,
        accountId: String?,
        latencyMs: Long,
        statusLabel: String = "Активен"
    ) {
        updateAiStudioCounters(context, accountId) { cur ->
            cur.copy(
                decisionCalls = cur.decisionCalls + 1,
                lastDecisionLatencyMs = latencyMs.coerceAtLeast(0L),
                lastStatus = statusLabel,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    fun recordAiStudioStatus(context: Context, accountId: String?, statusLabel: String) {
        updateAiStudioCounters(context, accountId) { cur ->
            cur.copy(
                lastStatus = statusLabel,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    fun getAiStudioCounters(context: Context, accountId: String?): AiStudioDailyCounters = synchronized(lock) {
        val key = KEY_AISTUDIO_PREFIX + scopeKey(accountId)
        val raw = prefs(context).getString(key, null)
        val today = todayUtc()
        val parsed = raw?.let {
            runCatching { json.decodeFromString<AiStudioDailyCounters>(it) }.getOrNull()
        }
        if (parsed == null || parsed.dayUtc != today) {
            AiStudioDailyCounters(dayUtc = today)
        } else {
            parsed
        }
    }

    fun syncAiStudioToWidgetSnapshot(
        context: Context,
        accountId: String?,
        accountEmail: String?,
        hasAiStudioKey: Boolean
    ) {
        val cur = loadWidgetSnapshot(context)
        val aiStudio = getAiStudioCounters(context, accountId)
        saveWidgetSnapshot(
            context,
            cur.copy(
                accountEmail = accountEmail?.trim()?.ifEmpty { cur.accountEmail } ?: cur.accountEmail,
                hasAiStudioKey = hasAiStudioKey,
                aiStudioLiveSessions = aiStudio.liveSessions,
                aiStudioLiveMinutes = ((aiStudio.liveSeconds + 30L) / 60L).toInt(),
                aiStudioDecisionCalls = aiStudio.decisionCalls,
                aiStudioStatus = aiStudio.lastStatus,
                updatedAtMs = max(cur.updatedAtMs, System.currentTimeMillis())
            )
        )
    }

    fun loadWidgetSnapshot(context: Context): WidgetLimitsSnapshot = synchronized(lock) {
        val raw = prefs(context).getString(KEY_WIDGET_SNAPSHOT, null) ?: return WidgetLimitsSnapshot()
        runCatching { json.decodeFromString<WidgetLimitsSnapshot>(raw) }.getOrDefault(WidgetLimitsSnapshot())
    }

    private fun saveWidgetSnapshot(context: Context, snapshot: WidgetLimitsSnapshot) = synchronized(lock) {
        prefs(context).edit()
            .putString(KEY_WIDGET_SNAPSHOT, json.encodeToString(snapshot))
            .apply()
    }

    private fun updateAiStudioCounters(
        context: Context,
        accountId: String?,
        transform: (AiStudioDailyCounters) -> AiStudioDailyCounters
    ) {
        synchronized(lock) {
            val current = getAiStudioCounters(context, accountId)
            val updated = transform(current).copy(dayUtc = todayUtc())
            val key = KEY_AISTUDIO_PREFIX + scopeKey(accountId)
            prefs(context).edit().putString(key, json.encodeToString(updated)).apply()
        }
        val curSnap = loadWidgetSnapshot(context)
        val updatedCounters = getAiStudioCounters(context, accountId)
        saveWidgetSnapshot(
            context,
            curSnap.copy(
                hasAiStudioKey = true,
                aiStudioLiveSessions = updatedCounters.liveSessions,
                aiStudioLiveMinutes = ((updatedCounters.liveSeconds + 30L) / 60L).toInt(),
                aiStudioDecisionCalls = updatedCounters.decisionCalls,
                aiStudioStatus = updatedCounters.lastStatus
            )
        )
    }

    private fun appendSampleAndCompute(
        context: Context,
        key: String,
        nowMs: Long,
        window: UsageWindow,
        defaultWindowHours: Double
    ): BurnRateForecast? = synchronized(lock) {
        val existing = loadSamples(context, key).toMutableList()
        val last = existing.lastOrNull()
        // If window reset occurred (percent dropped significantly or resetEpoch moved forward), start fresh
        val resetChanged = last != null && (
            window.percentUsed + 10 < last.percentUsed ||
                (last.resetEpochSeconds != null && window.resetEpochSeconds != null &&
                    window.resetEpochSeconds > last.resetEpochSeconds + 600L)
            )
        if (resetChanged) {
            existing.clear()
        }

        if (last == null || resetChanged || last.percentUsed != window.percentUsed || nowMs - last.timestampMs >= 120_000L) {
            existing.add(
                LimitBurnSample(
                    timestampMs = nowMs,
                    percentUsed = window.percentUsed.coerceIn(0, 100),
                    resetEpochSeconds = window.resetEpochSeconds
                )
            )
        }
        val trimmed = existing.takeLast(24)
        prefs(context).edit().putString(key, json.encodeToString(trimmed)).apply()
        computeForecast(trimmed, window, nowMs, defaultWindowHours)
    }

    private fun loadSamples(context: Context, key: String): List<LimitBurnSample> {
        val raw = prefs(context).getString(key, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<LimitBurnSample>>(raw) }.getOrDefault(emptyList())
    }

    private fun computeForecast(
        samples: List<LimitBurnSample>,
        window: UsageWindow,
        nowMs: Long,
        defaultWindowHours: Double
    ): BurnRateForecast? {
        val used = window.percentUsed.coerceIn(0, 100)
        val remaining = (100 - used).coerceAtLeast(0)

        if (remaining == 0) {
            return BurnRateForecast(
                percentPerHour = 0.0,
                estimatedHoursLeft = 0.0,
                summaryText = "Лимит исчерпан до сброса"
            )
        }
        if (used == 0) {
            return BurnRateForecast(
                percentPerHour = 0.0,
                estimatedHoursLeft = null,
                summaryText = "Расход ещё не начался"
            )
        }

        // Try real observed burn rate from >= 2 samples with positive delta over >= 2 minutes
        var ratePerHour: Double? = null
        var estimatedFromWindow = false

        if (samples.size >= 2) {
            val first = samples.first()
            val last = samples.last()
            val deltaPct = (last.percentUsed - first.percentUsed).toDouble()
            val deltaHours = (last.timestampMs - first.timestampMs).toDouble() / 3_600_000.0
            if (deltaPct >= 1.0 && deltaHours >= (2.0 / 60.0)) {
                ratePerHour = deltaPct / deltaHours
            }
        }

        // Fallback: estimate average burn rate across elapsed portion of the current window
        if (ratePerHour == null && window.resetEpochSeconds != null) {
            val hoursUntilReset = (window.resetEpochSeconds * 1000L - nowMs).toDouble() / 3_600_000.0
            if (hoursUntilReset in 0.05..defaultWindowHours) {
                val elapsedHours = (defaultWindowHours - hoursUntilReset).coerceAtLeast(0.15)
                ratePerHour = used.toDouble() / elapsedHours
                estimatedFromWindow = true
            }
        }

        val rate = ratePerHour?.takeIf { it > 0.05 } ?: return null
        val hoursLeft = remaining.toDouble() / rate
        val hoursUntilReset = window.resetEpochSeconds?.let {
            ((it * 1000L) - nowMs).toDouble() / 3_600_000.0
        }

        val rateText = formatRate(rate)
        val forecastPart = when {
            hoursUntilReset != null && hoursUntilReset > 0.0 && hoursLeft >= hoursUntilReset ->
                "хватит до сброса"
            else ->
                "хватит на ~${formatDurationHours(hoursLeft)}"
        }

        val prefix = if (estimatedFromWindow) "Средний темп" else "Темп расхода"
        return BurnRateForecast(
            percentPerHour = rate,
            estimatedHoursLeft = hoursLeft,
            summaryText = "$prefix: $rateText · $forecastPart",
            isEstimatedFromWindow = estimatedFromWindow
        )
    }

    private fun formatRate(ratePerHour: Double): String {
        return if (ratePerHour >= 10.0) {
            "${ratePerHour.roundToInt()}%/ч"
        } else {
            val rounded = (ratePerHour * 10.0).roundToInt() / 10.0
            "${rounded}%/ч"
        }
    }

    private fun formatDurationHours(hours: Double): String {
        val totalMinutes = (hours * 60.0).roundToInt().coerceAtLeast(1)
        return when {
            totalMinutes < 60 -> "$totalMinutes мин"
            totalMinutes < 24 * 60 -> {
                val h = totalMinutes / 60
                val m = totalMinutes % 60
                if (m == 0) "$h ч" else "$h ч $m мин"
            }
            else -> {
                val d = totalMinutes / (24 * 60)
                val h = (totalMinutes % (24 * 60)) / 60
                if (h == 0) "$d дн" else "$d дн $h ч"
            }
        }
    }
}
