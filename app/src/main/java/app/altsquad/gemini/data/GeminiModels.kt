package app.altsquad.gemini.data

import kotlinx.serialization.Serializable

@Serializable
enum class GeminiModel(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val headerValue: String
) {
    DEFAULT(
        id = "default",
        displayName = "Gemini Default",
        subtitle = "Balanced everyday assistant",
        headerValue = ""
    ),
    FLASH(
        id = "flash",
        displayName = "Gemini Flash",
        subtitle = "Fast responses for everyday tasks",
        headerValue = ""
    ),
    PRO(
        id = "pro",
        displayName = "Gemini Pro",
        subtitle = "Advanced reasoning and coding",
        headerValue = ""
    ),
    THINKING(
        id = "thinking",
        displayName = "Gemini Thinking",
        subtitle = "Step-by-step deep reasoning",
        headerValue = ""
    );

    companion object {
        fun fromId(id: String?): GeminiModel {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: DEFAULT
        }
    }
}

@Serializable
data class ChatAttachment(
    val id: String,
    val localUri: String,
    val fileName: String,
    val mimeType: String,
    val remotePath: String? = null
)

@Serializable
data class GeneratedImage(
    val url: String,
    val title: String = "",
    val alt: String = ""
)

@Serializable
data class CanvasArtifact(
    val title: String,
    val language: String = "html",
    val content: String
)

@Serializable
data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val thoughts: String? = null,
    val attachments: List<ChatAttachment> = emptyList(),
    val generatedImages: List<GeneratedImage> = emptyList(),
    val canvasArtifact: CanvasArtifact? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
    val rcid: String? = null
)

@Serializable
data class ChatSession(
    val id: String,
    val title: String,
    val cid: String? = null,
    val rid: String? = null,
    val rcid: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val messages: List<ChatMessage> = emptyList(),
    val isPinned: Boolean = false
)

@Serializable
data class GemBot(
    val id: String,
    val name: String,
    val description: String,
    val instructions: String,
    val isBuiltIn: Boolean = false
)

@Serializable
data class UsageStats(
    val dateKey: String = "",
    val totalMessagesToday: Int = 0,
    val proMessagesToday: Int = 0,
    val imageGenToday: Int = 0,
    val deepResearchToday: Int = 0,
    val canvasToday: Int = 0,
    val totalMessagesAllTime: Int = 0
)

@Serializable
data class UsageWindow(
    val percentUsed: Int,
    val resetEpochSeconds: Long? = null
)

@Serializable
data class RealUsageLimits(
    val planLabel: String? = null,
    val currentWindow: UsageWindow? = null,
    val weeklyWindow: UsageWindow? = null,
    val fetchedAtMs: Long = 0L,
    val errorMessage: String? = null
)

@Serializable
data class MemoryExportBundle(
    val customInstructions: String = "",
    val personalizationEnabled: Boolean = true,
    val activeGemId: String? = null,
    val customGems: List<GemBot> = emptyList(),
    val usageStats: UsageStats = UsageStats(),
    val sessions: List<ChatSession> = emptyList()
)

@Serializable
data class AppSettings(
    val themeMode: String = "SYSTEM",
    val useDynamicColor: Boolean = true,
    val amoledBlack: Boolean = false,
    val selectedModelId: String = "default",
    val showThoughtsByDefault: Boolean = false,
    val autoRotateCookies: Boolean = true,
    val customInstructions: String = "",
    val personalizationEnabled: Boolean = true,
    val activeGemId: String? = null,
    val customGems: List<GemBot> = emptyList(),
    val voiceLanguage: String = "auto",
    val voiceAutoSend: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val notifyOnLimitReset: Boolean = false,
    val mediaHighQuality: Boolean = true,
    val autoLoadImages: Boolean = true,
    val openLinksInExternalBrowser: Boolean = true,
    val saveHistory: Boolean = true,
    val defaultTemporaryChat: Boolean = false,
    val enhancedAnimations: Boolean = true,
    val defaultThinkingLevel: Int? = null,
    val notebookAutoSync: Boolean = false,
    val deviceControlEnabled: Boolean = false,
    val contactsAccessEnabled: Boolean = false
)
