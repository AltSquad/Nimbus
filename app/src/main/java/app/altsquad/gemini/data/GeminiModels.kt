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
data class AppSettings(
    val themeMode: String = "SYSTEM",
    val useDynamicColor: Boolean = true,
    val amoledBlack: Boolean = false,
    val selectedModelId: String = "default",
    val showThoughtsByDefault: Boolean = false,
    val autoRotateCookies: Boolean = true
)
