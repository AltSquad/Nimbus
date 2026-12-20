package app.altsquad.gemini.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
enum class ApiProvider {
    GEMINI,
    OPENROUTER
}

@Serializable
data class ApiKeyEntry(
    val id: String = UUID.randomUUID().toString(),
    val provider: ApiProvider = ApiProvider.GEMINI,
    val key: String,
    val label: String = "",
    val enabled: Boolean = true,
    val failureCount: Int = 0,
    val cooldownUntilMs: Long = 0L,
    val lastError: String = ""
) {
    fun masked(): String {
        val k = key.trim()
        return if (k.length > 14) "${k.take(8)}...${k.takeLast(4)}" else "••••••••"
    }

    fun isOnCooldown(nowMs: Long = System.currentTimeMillis()): Boolean = cooldownUntilMs > nowMs
}

@Serializable
data class ApiKeyPoolState(
    val keys: List<ApiKeyEntry> = emptyList(),
    val openRouterModel: String = "google/gemini-2.5-flash"
)

object ApiKeyPoolStore {
    private const val FILE_NAME = "api_key_pool.json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val _state = MutableStateFlow(ApiKeyPoolState())
    val state: StateFlow<ApiKeyPoolState> = _state.asStateFlow()

    @Volatile
    private var loadedOnce = false

    @Synchronized
    fun load(context: Context): ApiKeyPoolState {
        if (loadedOnce) return _state.value
        val appCtx = context.applicationContext
        val file = File(appCtx.filesDir, FILE_NAME)
        var parsed = if (file.exists()) {
            runCatching {
                json.decodeFromString<ApiKeyPoolState>(file.readText(Charsets.UTF_8))
            }.getOrNull()
        } else null

        if (parsed == null) parsed = ApiKeyPoolState()

        // Auto-migrate legacy single CookieVault Live API key if not in pool yet
        val legacyKey = runCatching { CookieVault(appCtx).getLiveApiKey()?.trim() }.getOrNull().orEmpty()
        if (legacyKey.length >= 20 && parsed.keys.none { it.key == legacyKey }) {
            parsed = parsed.copy(
                keys = listOf(
                    ApiKeyEntry(
                        provider = ApiProvider.GEMINI,
                        key = legacyKey,
                        label = "Основной Gemini"
                    )
                ) + parsed.keys
            )
            saveInternal(appCtx, parsed)
        }

        _state.value = parsed
        loadedOnce = true
        return parsed
    }

    @Synchronized
    private fun saveInternal(appCtx: Context, next: ApiKeyPoolState) {
        _state.value = next
        loadedOnce = true
        runCatching {
            val file = File(appCtx.filesDir, FILE_NAME)
            val tmp = File(appCtx.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(next), Charsets.UTF_8)
            tmp.renameTo(file)
        }
        // Keep legacy CookieVault synced with the primary enabled Gemini key
        runCatching {
            val bestGemini = next.keys.firstOrNull { it.provider == ApiProvider.GEMINI && it.enabled }?.key
            val vault = CookieVault(appCtx)
            if (bestGemini != null) {
                vault.saveLiveApiKey(bestGemini)
            } else {
                vault.clearLiveApiKey()
            }
        }
    }

    @Synchronized
    fun addKeysBulk(context: Context, defaultProvider: ApiProvider, rawText: String): Int {
        val appCtx = context.applicationContext
        val cur = load(appCtx)
        val tokens = rawText
            .split(Regex("""[\s,;]+"""))
            .map { it.trim().trim('"', '\'') }
            .filter { it.length >= 18 }
            .distinct()
        if (tokens.isEmpty()) return 0

        val existing = cur.keys.map { it.key }.toMutableSet()
        val added = ArrayList<ApiKeyEntry>()
        for (tok in tokens) {
            if (!existing.add(tok)) continue
            val detected = when {
                tok.startsWith("sk-or-", ignoreCase = true) -> ApiProvider.OPENROUTER
                tok.startsWith("AIza") -> ApiProvider.GEMINI
                else -> defaultProvider
            }
            val idx = cur.keys.count { it.provider == detected } + added.count { it.provider == detected } + 1
            val lbl = if (detected == ApiProvider.OPENROUTER) "OpenRouter #$idx" else "Gemini #$idx"
            added.add(ApiKeyEntry(provider = detected, key = tok, label = lbl))
        }
        if (added.isEmpty()) return 0
        saveInternal(appCtx, cur.copy(keys = cur.keys + added))
        return added.size
    }

    @Synchronized
    fun removeKey(context: Context, keyId: String) {
        val appCtx = context.applicationContext
        val cur = load(appCtx)
        saveInternal(appCtx, cur.copy(keys = cur.keys.filterNot { it.id == keyId }))
    }

    @Synchronized
    fun toggleKey(context: Context, keyId: String, enabled: Boolean) {
        val appCtx = context.applicationContext
        val cur = load(appCtx)
        saveInternal(appCtx, cur.copy(keys = cur.keys.map {
            if (it.id == keyId) it.copy(enabled = enabled, cooldownUntilMs = 0L) else it
        }))
    }

    @Synchronized
    fun setOpenRouterModel(context: Context, model: String) {
        val appCtx = context.applicationContext
        val clean = model.trim().ifEmpty { "google/gemini-2.5-flash" }
        val cur = load(appCtx)
        saveInternal(appCtx, cur.copy(openRouterModel = clean))
    }

    @Synchronized
    fun clearCooldowns(context: Context) {
        val appCtx = context.applicationContext
        val cur = load(appCtx)
        saveInternal(appCtx, cur.copy(keys = cur.keys.map {
            it.copy(failureCount = 0, cooldownUntilMs = 0L, lastError = "")
        }))
    }

    fun getOrderedCandidates(
        context: Context,
        provider: ApiProvider,
        excludeKeys: Set<String> = emptySet(),
        fallbackKey: String? = null
    ): List<String> {
        val now = System.currentTimeMillis()
        val enabled = load(context).keys.filter {
            it.provider == provider && it.enabled && it.key !in excludeKeys
        }
        val healthy = enabled.filter { !it.isOnCooldown(now) }.sortedBy { it.failureCount }
        val cooling = enabled.filter { it.isOnCooldown(now) }.sortedBy { it.cooldownUntilMs }
        val ordered = (healthy + cooling).map { it.key }.toMutableList()
        val cleanFallback = fallbackKey?.trim().orEmpty()
        if (cleanFallback.isNotEmpty() && cleanFallback !in excludeKeys && cleanFallback !in ordered) {
            ordered.add(cleanFallback)
        }
        return ordered
    }

    fun pickBestKey(
        context: Context,
        provider: ApiProvider,
        excludeKeys: Set<String> = emptySet(),
        fallbackKey: String? = null
    ): String? = getOrderedCandidates(context, provider, excludeKeys, fallbackKey).firstOrNull()

    fun markKeyFailed(
        context: Context,
        rawKey: String,
        httpCode: Int?,
        reason: String
    ) = markKeyFailed(context = context, rawKey = rawKey, reason = reason, httpCode = httpCode)

    @Synchronized
    fun markKeyFailed(
        context: Context,
        rawKey: String,
        reason: String,
        httpCode: Int? = null
    ) {
        val appCtx = context.applicationContext
        val cur = load(appCtx)
        val cooldownMs = when {
            httpCode == 429 || reason.contains("429") || reason.contains("quota", ignoreCase = true) ||
                reason.contains("RESOURCE_EXHAUSTED", ignoreCase = true) -> 90_000L
            httpCode == 401 || httpCode == 403 || httpCode == 400 ||
                reason.contains("API key", ignoreCase = true) -> 600_000L
            else -> 30_000L
        }
        val until = System.currentTimeMillis() + cooldownMs
        val nextKeys = cur.keys.map { entry ->
            if (entry.key == rawKey) {
                entry.copy(
                    failureCount = entry.failureCount + 1,
                    cooldownUntilMs = until,
                    lastError = reason.take(64)
                )
            } else entry
        }
        saveInternal(appCtx, cur.copy(keys = nextKeys))
    }

    @Synchronized
    fun markKeySuccess(context: Context, rawKey: String) {
        val appCtx = context.applicationContext
        val cur = load(appCtx)
        val target = cur.keys.firstOrNull { it.key == rawKey } ?: return
        if (target.failureCount == 0 && target.cooldownUntilMs == 0L && target.lastError.isEmpty()) return
        val nextKeys = cur.keys.map { entry ->
            if (entry.key == rawKey) {
                entry.copy(failureCount = 0, cooldownUntilMs = 0L, lastError = "")
            } else entry
        }
        saveInternal(appCtx, cur.copy(keys = nextKeys))
    }
}
