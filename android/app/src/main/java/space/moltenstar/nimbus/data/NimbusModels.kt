package space.moltenstar.nimbus.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class HealthResponse(
    val name: String = "nimbus",
    val version: String = "",
    val workspace: String = "",
    @SerialName("default_provider") val defaultProvider: String = "",
    @SerialName("sessions_count") val sessionsCount: Int = 0,
    @SerialName("alpine_ready") val alpineReady: Boolean = false,
)

@Serializable
data class ProviderInfo(
    val name: String,
    val kind: String = "",
    @SerialName("default_model") val defaultModel: String = "",
    val models: List<String> = emptyList(),
    @SerialName("has_key") val hasKey: Boolean = false,
)

@Serializable
data class TokenUsage(
    @SerialName("input_tokens") val inputTokens: Long = 0,
    @SerialName("output_tokens") val outputTokens: Long = 0,
)

@Serializable
data class SessionDto(
    val id: String,
    val title: String = "New session",
    val workspace: String = "",
    val provider: String = "gemini",
    val model: String = "gemini-2.5-pro",
    @SerialName("approval_mode") val approvalMode: String = "suggest",
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class GitDiffResponse(
    val status: String = "",
    val diff: String = "",
)

@Serializable
data class UndoResponse(
    val path: String = "",
    val action: String = "",
    val diff: String = "",
)

@Serializable
data class ToolOutcomeDto(
    val ok: Boolean = true,
    val output: String = "",
    val diff: String? = null,
)

@Serializable
data class AgentEventDto(
    val type: String,
    val delta: String? = null,
    val usage: TokenUsage? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
    @SerialName("tool_name") val toolName: String? = null,
    val arguments: JsonElement? = null,
    val preview: String? = null,
    val outcome: ToolOutcomeDto? = null,
    @SerialName("session_id") val sessionId: String? = null,
    val steps: Int? = null,
    val message: String? = null,
)

sealed interface TimelineItem {
    val id: String

    data class UserMessage(
        override val id: String,
        val text: String,
    ) : TimelineItem

    data class AssistantMessage(
        override val id: String,
        val thinking: String = "",
        val text: String = "",
        val usage: TokenUsage? = null,
        val isStreaming: Boolean = false,
    ) : TimelineItem

    data class ToolCard(
        override val id: String,
        val toolCallId: String,
        val toolName: String,
        val argsPreview: String,
        val diffOrPreview: String? = null,
        val status: ToolStatus = ToolStatus.Running,
        val output: String? = null,
    ) : TimelineItem

    data class SystemNotice(
        override val id: String,
        val text: String,
        val isError: Boolean = false,
        val diff: String? = null,
    ) : TimelineItem
}

enum class ToolStatus {
    AwaitingApproval,
    Running,
    Success,
    Failed,
    Denied,
}
