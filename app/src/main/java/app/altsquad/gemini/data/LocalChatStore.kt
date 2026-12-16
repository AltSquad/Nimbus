package app.altsquad.gemini.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LocalChatStore(context: Context) {

    private val filesDir: File = context.applicationContext.filesDir
    private val sessionsFile: File = File(filesDir, SESSIONS_FILE_NAME)
    private val settingsFile: File = File(filesDir, SETTINGS_FILE_NAME)
    private val usageStatsFile: File = File(filesDir, USAGE_STATS_FILE_NAME)

    private val sessionsMutex = Mutex()
    private val settingsMutex = Mutex()
    private val usageStatsMutex = Mutex()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    suspend fun loadSessions(): List<ChatSession> = withContext(Dispatchers.IO) {
        sessionsMutex.withLock {
            if (!sessionsFile.exists()) return@withLock emptyList()
            runCatching {
                val content = sessionsFile.readText(Charsets.UTF_8)
                if (content.isBlank()) {
                    emptyList()
                } else {
                    json.decodeFromString<List<ChatSession>>(content)
                }
            }.getOrDefault(emptyList())
        }
    }

    suspend fun saveSessions(sessions: List<ChatSession>) = withContext(Dispatchers.IO) {
        sessionsMutex.withLock {
            val payload = json.encodeToString(sessions)
            writeAtomically(sessionsFile, payload)
        }
    }

    suspend fun clearAllSessions() = withContext(Dispatchers.IO) {
        sessionsMutex.withLock {
            if (sessionsFile.exists()) {
                sessionsFile.delete()
            }
        }
    }

    suspend fun loadSettings(): AppSettings = withContext(Dispatchers.IO) {
        settingsMutex.withLock {
            if (!settingsFile.exists()) return@withLock AppSettings()
            runCatching {
                val content = settingsFile.readText(Charsets.UTF_8)
                if (content.isBlank()) {
                    AppSettings()
                } else {
                    json.decodeFromString<AppSettings>(content)
                }
            }.getOrDefault(AppSettings())
        }
    }

    suspend fun saveSettings(settings: AppSettings) = withContext(Dispatchers.IO) {
        settingsMutex.withLock {
            val payload = json.encodeToString(settings)
            writeAtomically(settingsFile, payload)
        }
    }

    suspend fun loadUsageStats(): UsageStats = withContext(Dispatchers.IO) {
        usageStatsMutex.withLock {
            val today = currentDateKey()
            if (!usageStatsFile.exists()) {
                return@withLock UsageStats(dateKey = today)
            }
            val loaded = runCatching {
                val content = usageStatsFile.readText(Charsets.UTF_8)
                if (content.isBlank()) {
                    UsageStats(dateKey = today)
                } else {
                    json.decodeFromString<UsageStats>(content)
                }
            }.getOrDefault(UsageStats(dateKey = today))

            if (loaded.dateKey != today) {
                val rolled = UsageStats(
                    dateKey = today,
                    totalMessagesToday = 0,
                    proMessagesToday = 0,
                    imageGenToday = 0,
                    deepResearchToday = 0,
                    canvasToday = 0,
                    totalMessagesAllTime = loaded.totalMessagesAllTime
                )
                writeAtomically(usageStatsFile, json.encodeToString(rolled))
                rolled
            } else {
                loaded
            }
        }
    }

    suspend fun saveUsageStats(stats: UsageStats) = withContext(Dispatchers.IO) {
        usageStatsMutex.withLock {
            val normalized = if (stats.dateKey.isBlank()) {
                stats.copy(dateKey = currentDateKey())
            } else {
                stats
            }
            val payload = json.encodeToString(normalized)
            writeAtomically(usageStatsFile, payload)
        }
    }

    private fun writeAtomically(target: File, content: String) {
        val parent = target.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tempFile = File(parent, "${target.name}.tmp")
        tempFile.writeText(content, Charsets.UTF_8)
        if (!tempFile.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tempFile.delete()
        }
    }

    companion object {
        private const val SESSIONS_FILE_NAME = "chat_sessions.json"
        private const val SETTINGS_FILE_NAME = "app_settings.json"
        private const val USAGE_STATS_FILE_NAME = "usage_stats.json"

        fun currentDateKey(): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        }

        fun defaultBuiltInGems(): List<GemBot> = listOf(
            GemBot(
                id = "brainstorm",
                name = "Генератор идей",
                description = "Помогает находить нестандартные решения, концепции и планы для проектов.",
                instructions = "Ты креативный партнёр по мозговому штурму. Предлагай разнообразные, практичные и нестандартные идеи, структурируй варианты по подходам и помогай развивать лучшие из них.",
                isBuiltIn = true
            ),
            GemBot(
                id = "coder",
                name = "Помощник по коду",
                description = "Пишет, разбирает и оптимизирует код, находит ошибки и объясняет архитектуру.",
                instructions = "Ты опытный инженер-программист. Пиши чистый, идиоматичный и безопасный код, кратко объясняй ключевые решения, указывай на граничные случаи и предлагай оптимальные исправления.",
                isBuiltIn = true
            ),
            GemBot(
                id = "editor",
                name = "Редактор текстов",
                description = "Улучшает стиль, грамматику, структуру и ясность писем, статей и заметок.",
                instructions = "Ты внимательный литературный и деловой редактор. Исправляй ошибки, убирай канцеляризмы и повторы, улучшай ритм и ясность текста, сохраняя авторский смысл и тон.",
                isBuiltIn = true
            ),
            GemBot(
                id = "tutor",
                name = "Репетитор",
                description = "Объясняет сложные темы простым языком, приводит примеры и помогает закрепить материал.",
                instructions = "Ты терпеливый и понятный преподаватель. Объясняй темы пошагово, от простого к сложному, приводи наглядные примеры и предлагай короткие проверочные вопросы для закрепления.",
                isBuiltIn = true
            )
        )
    }
}
