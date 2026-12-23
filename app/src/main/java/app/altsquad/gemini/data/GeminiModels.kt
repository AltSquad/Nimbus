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
        displayName = "Auto",
        subtitle = "Balanced everyday assistant",
        headerValue = ""
    ),
    FLASH(
        id = "flash",
        displayName = "Flash",
        subtitle = "Fast responses for everyday tasks",
        headerValue = ""
    ),
    PRO(
        id = "pro",
        displayName = "Pro",
        subtitle = "Advanced reasoning and coding",
        headerValue = ""
    ),
    THINKING(
        id = "thinking",
        displayName = "Thinking",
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
enum class AvatarLimitRingMode {
    CURRENT,
    WEEKLY,
    HIDDEN
}

@Serializable
data class SavedAccount(
    val id: String,
    val email: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    val avatarUrl: String = ""
) {
    val label: String
        get() = email.ifBlank { "Аккаунт Google" }
}

@Serializable
data class TaskStep(
    val title: String,
    val url: String? = null,
    val status: String = "",
    val isSubagent: Boolean = false,
    val subagentId: String? = null,
    val isRunning: Boolean = false,
    val details: String? = null
)

@Serializable
data class ChatDraft(
    val text: String = "",
    val attachments: List<ChatAttachment> = emptyList()
)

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
data class GeneratedVideo(
    val url: String,
    val mimeType: String = "video/mp4",
    val fileName: String = "video.mp4",
    val durationSeconds: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val coverUrl: String? = null,
    val title: String? = null
) {
    val isAudio: Boolean
        get() = mimeType.startsWith("audio/", ignoreCase = true) ||
            fileName.endsWith(".mp3", ignoreCase = true) ||
            fileName.endsWith(".m4a", ignoreCase = true) ||
            url.contains(".mp3", ignoreCase = true) ||
            url.contains("=m140", ignoreCase = true)
}

@Serializable
data class NotebookSource(
    val id: String,
    val title: String,
    val url: String = "",
    val mimeType: String = "",
    val updatedAtSeconds: Long? = null
)

@Serializable
data class GeminiNotebook(
    val id: String,
    val title: String,
    val sourceCount: Int = 0,
    val url: String = "",
    val accentHex: String? = null,
    val sources: List<NotebookSource> = emptyList(),
    val updatedAtSeconds: Long? = null
)

@Serializable
data class ScheduledAction(
    val id: String,
    val title: String,
    val prompt: String,
    val isActive: Boolean = true,
    val scheduleLabel: String = "",
    val hour: Int = 9,
    val minute: Int = 0,
    val timezone: String = "",
    val conversationId: String? = null,
    val lastRunEpochSeconds: Long? = null
)

@Serializable
data class RecommendedSchedule(
    val title: String,
    val description: String,
    val prompt: String
)

@Serializable
data class ManagedSkill(
    val id: String,
    val name: String,
    val description: String = "",
    val instructionsPreview: String = "",
    val enabled: Boolean = true
)

@Serializable
data class RecommendedSkill(
    val id: String,
    val name: String,
    val description: String = "",
    val instructions: String = ""
)

@Serializable
data class AgentTurn(
    val requestId: String,
    val conversationId: String,
    val responseId: String? = null,
    val userText: String = "",
    val assistantText: String = "",
    val quotedText: String? = null,
    val timestampMs: Long = 0L,
    val isStreaming: Boolean = false
)

@Serializable
data class GeminiConnector(
    val id: String,
    val name: String,
    val description: String = "",
    val iconUrl: String? = null,
    val darkIconUrl: String? = null,
    val category: String = "",
    val isInstalled: Boolean = false,
    val requiresOAuth: Boolean = false
)

@Serializable
data class ElicitationOption(
    val label: String,
    val query: String
)

@Serializable
data class ElicitationGroup(
    val message: String = "",
    val options: List<ElicitationOption> = emptyList()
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
    val generatedVideos: List<GeneratedVideo> = emptyList(),
    val canvasArtifact: CanvasArtifact? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
    val rcid: String? = null,
    val turnRid: String? = null,
    val turnRcid: String? = null,
    val quotedText: String? = null,
    val taskStatus: String? = null,
    val taskSteps: List<TaskStep> = emptyList(),
    val browserUrl: String? = null,
    val browserScreenshotUrl: String? = null,
    val approvalCommand: String? = null,
    val elicitationGroup: ElicitationGroup? = null,
    val toolMode: Int? = null,
    val toolOptionLabels: List<String> = emptyList()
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
    val isTaskMode: Boolean = false,
    val hasUnreadUpdate: Boolean = false,
    val isPinned: Boolean = false,
    val hasServerMedia: Boolean = false,
    val hasServerCanvas: Boolean = false
)

@Serializable
data class LibraryDocument(
    val id: String,
    val title: String,
    val updatedAtLabel: String = "",
    val conversationId: String? = null
)

@Serializable
data class LibraryMediaItem(
    val url: String,
    val title: String = "",
    val conversationId: String? = null,
    val isVideo: Boolean = false,
    val mimeType: String = "image/jpeg"
)

data class ServerLibraryData(
    val documents: List<LibraryDocument> = emptyList(),
    val media: List<LibraryMediaItem> = emptyList()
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
    val personalIntelligenceEnabled: Boolean = true,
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
    val personalIntelligenceEnabled: Boolean = true,
    val voiceLanguage: String = "auto",
    val voiceAutoSend: Boolean = false,
    val ttsVoiceName: String = "",
    val liveVoiceName: String = "Aoede",
    val notificationsEnabled: Boolean = true,
    val notifyOnLimitReset: Boolean = false,
    val mediaHighQuality: Boolean = true,
    val autoLoadImages: Boolean = true,
    val openLinksInExternalBrowser: Boolean = true,
    val saveHistory: Boolean = true,
    val defaultTemporaryChat: Boolean = false,
    val enhancedAnimations: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val useNdotHeadings: Boolean = false,
    val chatHeaderStyle: String = "GRADIENT",
    val autoApproveCommands: Boolean = false,
    val autoSelectOptimalOption: Boolean = false,
    val defaultThinkingLevel: Int? = null,
    val notebookAutoSync: Boolean = false,
    val deviceControlEnabled: Boolean = false,
    val contactsAccessEnabled: Boolean = false,
    val mapsEnabled: Boolean = false,
    val autoScrollOnReply: Boolean = true,
    val shizukuAiEnabled: Boolean = false,
    val avatarLimitRingMode: AvatarLimitRingMode = AvatarLimitRingMode.CURRENT
)
