package space.moltenstar.nimbus.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.WebSocket
import space.moltenstar.nimbus.data.AgentEventDto
import space.moltenstar.nimbus.data.AppSettings
import space.moltenstar.nimbus.data.GitDiffResponse
import space.moltenstar.nimbus.data.HealthResponse
import space.moltenstar.nimbus.data.NimbusClient
import space.moltenstar.nimbus.data.NimbusPrefs
import space.moltenstar.nimbus.data.ProviderInfo
import space.moltenstar.nimbus.data.SessionDto
import space.moltenstar.nimbus.data.TimelineItem
import space.moltenstar.nimbus.data.ToolStatus
import java.util.UUID

data class NimbusUiState(
    val settings: AppSettings = AppSettings(),
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val health: HealthResponse? = null,
    val providers: List<ProviderInfo> = emptyList(),
    val sessions: List<SessionDto> = emptyList(),
    val activeSession: SessionDto? = null,
    val timeline: List<TimelineItem> = emptyList(),
    val workspaceFiles: List<String> = emptyList(),
    val gitDiff: GitDiffResponse? = null,
    val isBusy: Boolean = false,
    val statusBanner: String? = null,
)

class NimbusViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = NimbusPrefs(app)
    private val client = NimbusClient()

    private val _state = MutableStateFlow(NimbusUiState(settings = prefs.load()))
    val state: StateFlow<NimbusUiState> = _state.asStateFlow()

    private var activeWs: WebSocket? = null
    private var streamingAssistantId: String? = null

    init {
        connectAndRefresh()
    }

    fun updateSettings(newSettings: AppSettings, reconnect: Boolean = false) {
        prefs.save(newSettings)
        _state.update { it.copy(settings = newSettings) }
        if (reconnect) {
            connectAndRefresh()
        }
    }

    fun connectAndRefresh() {
        val cfg = _state.value.settings
        _state.update { it.copy(connecting = true, statusBanner = null) }
        viewModelScope.launch {
            val healthRes = client.health(cfg.serverUrl, cfg.authToken)
            healthRes.onFailure { err ->
                _state.update {
                    it.copy(
                        connecting = false,
                        connected = false,
                        statusBanner = "Cannot reach daemon: ${err.message}",
                    )
                }
                return@launch
            }
            val health = healthRes.getOrThrow()
            val providers = client.providers(cfg.serverUrl, cfg.authToken).getOrDefault(emptyList())
            val sessions = client.sessions(cfg.serverUrl, cfg.authToken).getOrDefault(emptyList())

            val targetSession = sessions.firstOrNull()
                ?: client.createSession(cfg.serverUrl, cfg.authToken).getOrNull()

            _state.update {
                it.copy(
                    connecting = false,
                    connected = true,
                    health = health,
                    providers = providers,
                    sessions = if (sessions.isEmpty() && targetSession != null) listOf(targetSession) else sessions,
                    activeSession = targetSession,
                    statusBanner = null,
                )
            }

            if (targetSession != null) {
                attachWebSocket(targetSession.id)
            }
        }
    }

    fun selectSession(session: SessionDto) {
        _state.update {
            it.copy(
                activeSession = session,
                timeline = emptyList(),
                isBusy = false,
            )
        }
        attachWebSocket(session.id)
    }

    fun newSession() {
        val cfg = _state.value.settings
        val cur = _state.value.activeSession
        viewModelScope.launch {
            client.createSession(
                serverUrl = cfg.serverUrl,
                token = cfg.authToken,
                provider = cur?.provider,
                model = cur?.model,
                approvalMode = cur?.approvalMode,
            ).onSuccess { created ->
                _state.update {
                    it.copy(
                        sessions = listOf(created) + it.sessions,
                        activeSession = created,
                        timeline = emptyList(),
                        isBusy = false,
                    )
                }
                attachWebSocket(created.id)
            }.onFailure { err ->
                pushNotice("Failed to create session: ${err.message}", isError = true)
            }
        }
    }

    fun updateActiveSessionConfig(provider: String?, model: String?, approvalMode: String?) {
        val cfg = _state.value.settings
        val sid = _state.value.activeSession?.id ?: return
        viewModelScope.launch {
            client.updateSessionConfig(cfg.serverUrl, cfg.authToken, sid, provider, model, approvalMode)
                .onSuccess { updated ->
                    _state.update { st ->
                        st.copy(
                            activeSession = updated,
                            sessions = st.sessions.map { if (it.id == updated.id) updated else it },
                        )
                    }
                }
                .onFailure { err ->
                    pushNotice("Config update failed: ${err.message}", isError = true)
                }
        }
    }

    fun sendPrompt(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val ws = activeWs
        if (ws == null) {
            pushNotice("Not connected to Nimbus daemon. Open Server Settings.", isError = true)
            return
        }
        streamingAssistantId = null
        _state.update {
            it.copy(
                isBusy = true,
                timeline = it.timeline + TimelineItem.UserMessage(
                    id = UUID.randomUUID().toString(),
                    text = trimmed,
                ),
            )
        }
        client.sendPrompt(ws, trimmed)
    }

    fun respondApproval(toolCallId: String, approved: Boolean) {
        val ws = activeWs ?: return
        client.sendApproval(ws, toolCallId, approved)
        _state.update { st ->
            st.copy(
                timeline = st.timeline.map { item ->
                    if (item is TimelineItem.ToolCard && item.toolCallId == toolCallId) {
                        item.copy(status = if (approved) ToolStatus.Running else ToolStatus.Denied)
                    } else item
                }
            )
        }
    }

    fun undoLastEdit() {
        val cfg = _state.value.settings
        val sid = _state.value.activeSession?.id ?: return
        viewModelScope.launch {
            client.undo(cfg.serverUrl, cfg.authToken, sid)
                .onSuccess { res ->
                    pushNotice(res.action, isError = false, diff = res.diff)
                }
                .onFailure { err ->
                    pushNotice(err.message ?: "Nothing to undo", isError = true)
                }
        }
    }

    fun loadWorkspaceInspector() {
        val cfg = _state.value.settings
        viewModelScope.launch {
            val files = client.files(cfg.serverUrl, cfg.authToken).getOrDefault(emptyList())
            val diff = client.gitDiff(cfg.serverUrl, cfg.authToken).getOrNull()
            _state.update { it.copy(workspaceFiles = files, gitDiff = diff) }
        }
    }

    private fun attachWebSocket(sessionId: String) {
        activeWs?.close(1000, "Switching session")
        val cfg = _state.value.settings
        activeWs = client.connectSessionWs(
            serverUrl = cfg.serverUrl,
            token = cfg.authToken,
            sessionId = sessionId,
            onOpen = {
                _state.update { it.copy(connected = true, statusBanner = null) }
            },
            onEvent = { evt -> handleAgentEvent(evt) },
            onClosed = { reason ->
                _state.update {
                    it.copy(
                        connected = false,
                        isBusy = false,
                        statusBanner = reason,
                    )
                }
            },
        )
    }

    private fun handleAgentEvent(evt: AgentEventDto) {
        when (evt.type) {
            "thinking_delta" -> {
                val delta = evt.delta.orEmpty()
                if (delta.isEmpty()) return
                appendToStreamingAssistant(thinkingDelta = delta, textDelta = null)
            }
            "text_delta" -> {
                val delta = evt.delta.orEmpty()
                if (delta.isEmpty()) return
                appendToStreamingAssistant(thinkingDelta = null, textDelta = delta)
            }
            "assistant_message_end" -> {
                val id = streamingAssistantId
                if (id != null) {
                    _state.update { st ->
                        st.copy(
                            timeline = st.timeline.map { item ->
                                if (item is TimelineItem.AssistantMessage && item.id == id) {
                                    item.copy(usage = evt.usage, isStreaming = false)
                                } else item
                            }
                        )
                    }
                }
                streamingAssistantId = null
            }
            "approval_required" -> {
                streamingAssistantId = null
                val callId = evt.toolCallId ?: UUID.randomUUID().toString()
                val card = TimelineItem.ToolCard(
                    id = "tool-$callId",
                    toolCallId = callId,
                    toolName = evt.toolName ?: "tool",
                    argsPreview = evt.arguments?.toString().orEmpty(),
                    diffOrPreview = evt.preview,
                    status = ToolStatus.AwaitingApproval,
                )
                _state.update { it.copy(timeline = it.timeline + card) }
            }
            "tool_started" -> {
                streamingAssistantId = null
                val callId = evt.toolCallId ?: UUID.randomUUID().toString()
                _state.update { st ->
                    val exists = st.timeline.any { it is TimelineItem.ToolCard && it.toolCallId == callId }
                    if (exists) {
                        st.copy(
                            timeline = st.timeline.map { item ->
                                if (item is TimelineItem.ToolCard && item.toolCallId == callId) {
                                    item.copy(status = ToolStatus.Running)
                                } else item
                            }
                        )
                    } else {
                        st.copy(
                            timeline = st.timeline + TimelineItem.ToolCard(
                                id = "tool-$callId",
                                toolCallId = callId,
                                toolName = evt.toolName ?: "tool",
                                argsPreview = evt.arguments?.toString().orEmpty(),
                                status = ToolStatus.Running,
                            )
                        )
                    }
                }
            }
            "tool_finished" -> {
                val callId = evt.toolCallId ?: return
                val outcome = evt.outcome
                _state.update { st ->
                    st.copy(
                        timeline = st.timeline.map { item ->
                            if (item is TimelineItem.ToolCard && item.toolCallId == callId) {
                                val nextStatus = when {
                                    item.status == ToolStatus.Denied -> ToolStatus.Denied
                                    outcome?.ok == true -> ToolStatus.Success
                                    else -> ToolStatus.Failed
                                }
                                item.copy(
                                    status = nextStatus,
                                    diffOrPreview = outcome?.diff ?: item.diffOrPreview,
                                    output = outcome?.output,
                                )
                            } else item
                        }
                    )
                }
            }
            "turn_complete" -> {
                streamingAssistantId = null
                _state.update { it.copy(isBusy = false) }
            }
            "error" -> {
                streamingAssistantId = null
                _state.update { it.copy(isBusy = false) }
                pushNotice(evt.message ?: "Unknown daemon error", isError = true)
            }
        }
    }

    private fun appendToStreamingAssistant(thinkingDelta: String?, textDelta: String?) {
        val currentId = streamingAssistantId
        if (currentId == null) {
            val newId = UUID.randomUUID().toString()
            streamingAssistantId = newId
            val msg = TimelineItem.AssistantMessage(
                id = newId,
                thinking = thinkingDelta.orEmpty(),
                text = textDelta.orEmpty(),
                isStreaming = true,
            )
            _state.update { it.copy(timeline = it.timeline + msg) }
        } else {
            _state.update { st ->
                st.copy(
                    timeline = st.timeline.map { item ->
                        if (item is TimelineItem.AssistantMessage && item.id == currentId) {
                            item.copy(
                                thinking = item.thinking + thinkingDelta.orEmpty(),
                                text = item.text + textDelta.orEmpty(),
                                isStreaming = true,
                            )
                        } else item
                    }
                )
            }
        }
    }

    private fun pushNotice(text: String, isError: Boolean, diff: String? = null) {
        _state.update {
            it.copy(
                timeline = it.timeline + TimelineItem.SystemNotice(
                    id = UUID.randomUUID().toString(),
                    text = text,
                    isError = isError,
                    diff = diff,
                )
            )
        }
    }

    override fun onCleared() {
        activeWs?.close(1000, "ViewModel cleared")
        super.onCleared()
    }
}
