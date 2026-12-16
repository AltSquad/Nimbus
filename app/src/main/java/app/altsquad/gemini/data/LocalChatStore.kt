package app.altsquad.gemini.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class LocalChatStore(context: Context) {

    private val filesDir: File = context.applicationContext.filesDir
    private val sessionsFile: File = File(filesDir, SESSIONS_FILE_NAME)
    private val settingsFile: File = File(filesDir, SETTINGS_FILE_NAME)

    private val sessionsMutex = Mutex()
    private val settingsMutex = Mutex()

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
    }
}
