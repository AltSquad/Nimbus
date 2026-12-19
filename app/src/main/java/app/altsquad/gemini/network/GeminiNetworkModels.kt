package app.altsquad.gemini.network

import app.altsquad.gemini.data.CanvasArtifact
import app.altsquad.gemini.data.ElicitationGroup
import app.altsquad.gemini.data.GeneratedImage
import app.altsquad.gemini.data.GeneratedVideo
import app.altsquad.gemini.data.TaskStep

class GeminiAuthException(message: String) : Exception(message)

class GeminiApiException(message: String, val code: Int? = null) : Exception(message)

data class ThinkingLevelOption(
    val code: Int,
    val label: String
)

data class ToolSubOption(
    val id: Int,
    val label: String,
    val shortLabel: String = label,
    val subtitle: String? = null,
    val isDefault: Boolean = false
)

data class ToolOptionGroup(
    val featureMode: Int,
    val groupId: Int,
    val label: String,
    val options: List<ToolSubOption>
)

data class ImageStyleItem(
    val id: String,
    val name: String,
    val handle: String,
    val previewUrl: String,
    val category: String = ""
)

data class DiscoveredModel(
    val id: String,
    val hash: String,
    val displayName: String,
    val description: String,
    val modelNumber: Int,
    val tierCode: Int = 1,
    val thinkingLevel: Int? = null,
    val shortName: String = displayName,
    val supportedThinkingLevels: List<ThinkingLevelOption> = emptyList()
)

data class RemoteChatSummary(
    val cid: String,
    val title: String,
    val isPinned: Boolean = false,
    val isTaskMode: Boolean = false,
    val hasUnreadUpdate: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class StreamChunk(
    val text: String,
    val thoughts: String? = null,
    val cid: String? = null,
    val rid: String? = null,
    val rcid: String? = null,
    val contextToken: String? = null,
    val controlToken: String? = null,
    val isAsyncTaskRunning: Boolean = false,
    val generatedImages: List<GeneratedImage> = emptyList(),
    val generatedVideos: List<GeneratedVideo> = emptyList(),
    val canvasArtifact: CanvasArtifact? = null,
    val taskStatus: String? = null,
    val taskSteps: List<TaskStep> = emptyList(),
    val browserUrl: String? = null,
    val browserScreenshotUrl: String? = null,
    val approvalCommand: String? = null,
    val elicitationGroup: ElicitationGroup? = null,
    val isComplete: Boolean = false
)

internal data class ParsedCandidate(
    val rcid: String?,
    val text: String,
    val thoughts: String?,
    val generatedImages: List<GeneratedImage>,
    val generatedVideos: List<GeneratedVideo> = emptyList(),
    val canvasArtifact: CanvasArtifact? = null,
    val taskStatus: String? = null,
    val taskSteps: List<TaskStep> = emptyList(),
    val browserUrl: String? = null,
    val browserScreenshotUrl: String? = null,
    val approvalCommand: String? = null,
    val elicitationGroup: ElicitationGroup? = null,
    val isComplete: Boolean,
    val controlToken: String? = null,
    val isAsyncTaskRunning: Boolean = false
)

data class SavedInfoItem(
    val id: String,
    val text: String,
    val isEnabled: Boolean = true,
    val createdAtSeconds: Long? = null
)

data class GeminiActivityItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val timeLabel: String = "",
    val responseSnippet: String = "",
    val chatUrl: String? = null,
    val timestampMicros: Long? = null
)

data class GeminiActivitySummary(
    val isTrackingEnabled: Boolean = true,
    val autoDeleteLabel: String = "",
    val sinceLabel: String = "",
    val items: List<GeminiActivityItem> = emptyList(),
    val nextPageToken: String? = null,
    val requiresWebAuth: Boolean = false
)
