package app.altsquad.gemini.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.altsquad.gemini.data.AppSettings
import app.altsquad.gemini.data.ChatAttachment
import app.altsquad.gemini.data.ChatMessage
import app.altsquad.gemini.data.ChatSession
import app.altsquad.gemini.data.CookieVault
import app.altsquad.gemini.data.GemBot
import app.altsquad.gemini.data.LocalChatStore
import app.altsquad.gemini.data.MemoryExportBundle
import app.altsquad.gemini.data.RealUsageLimits
import app.altsquad.gemini.data.UsageStats
import app.altsquad.gemini.network.DiscoveredModel
import app.altsquad.gemini.network.GeminiApiException
import app.altsquad.gemini.network.GeminiAuthException
import app.altsquad.gemini.network.GeminiWebClient
import app.altsquad.gemini.network.RemoteChatSummary
import app.altsquad.gemini.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.OkHttpClient
import java.util.UUID

enum class AppScreen {
    AUTH,
    CHAT,
    SETTINGS,
    DEBUG
}

data class GeminiUiState(
    val screen: AppScreen = AppScreen.AUTH,
    val isInitializing: Boolean = false,
    val isSyncingChats: Boolean = false,
    val isSessionReady: Boolean = false,
    val accountEmail: String? = null,
    val sessions: List<ChatSession> = emptyList(),
    val activeSessionId: String? = null,
    val temporarySession: ChatSession? = null,
    val availableModels: List<DiscoveredModel> = emptyList(),
    val selectedModel: DiscoveredModel? = null,
    val pendingAttachments: List<ChatAttachment> = emptyList(),
    val isStreaming: Boolean = false,
    val hasProSubscription: Boolean = false,
    val isTaskMode: Boolean = false,
    val isTemporaryChat: Boolean = false,
    val selectedToolMode: Int? = null,
    val thinkingLevelOverride: Int? = null,
    val settings: AppSettings = AppSettings(),
    val usageStats: UsageStats = UsageStats(),
    val realUsageLimits: RealUsageLimits? = null,
    val isLoadingUsageLimits: Boolean = false,
    val builtInGems: List<GemBot> = LocalChatStore.defaultBuiltInGems(),
    val snackbarMessage: String? = null,
    val canNavigateBackFromAuth: Boolean = false
) {
    val activeSession: ChatSession?
        get() = if (isTemporaryChat) {
            temporarySession
        } else {
            sessions.firstOrNull { it.id == activeSessionId }
        }
}

class GeminiViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val cookieVault = CookieVault(appContext)
    private val localChatStore = LocalChatStore(appContext)
    private val webClient = GeminiWebClient(cookieVault)

    private val exportJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        isLenient = true
    }

    private val _uiState = MutableStateFlow(GeminiUiState())
    val uiState: StateFlow<GeminiUiState> = _uiState.asStateFlow()

    private var streamingJob: Job? = null
    private var cookieRotationJob: Job? = null
    private var pendingAssistantNewChat: Boolean = false
    private var isBootstrapped: Boolean = false

    init {
        observeClientFlows()
        bootstrapApp()
    }

    val webClientInstance: GeminiWebClient get() = webClient

    fun getAuthenticatedImageClient(): OkHttpClient = webClient.createAuthenticatedImageClient()

    fun getCookieHeader(): String = cookieVault.getCookieHeader()

    private fun observeClientFlows() {
        viewModelScope.launch {
            webClient.accountEmail.collect { email ->
                _uiState.update { it.copy(accountEmail = email) }
            }
        }
        viewModelScope.launch {
            webClient.isSessionReady.collect { ready ->
                _uiState.update { it.copy(isSessionReady = ready) }
            }
        }
        viewModelScope.launch {
            webClient.hasProSubscription.collect { hasPro ->
                _uiState.update { state ->
                    state.copy(
                        hasProSubscription = hasPro,
                        isTaskMode = if (hasPro) state.isTaskMode else false
                    )
                }
            }
        }
        viewModelScope.launch {
            webClient.availableModels.collect { models ->
                _uiState.update { state ->
                    val preferredId = state.selectedModel?.id ?: state.settings.selectedModelId
                    val resolved = models.firstOrNull { it.id == preferredId }
                        ?: models.firstOrNull()
                    state.copy(
                        availableModels = models,
                        selectedModel = resolved
                    )
                }
            }
        }
    }

    private fun bootstrapApp() {
        viewModelScope.launch {
            val loadedSettings = localChatStore.loadSettings()
            val loadedSessions = localChatStore.loadSessions()
                .sortedByDescending { it.updatedAt }
            val loadedUsageStats = localChatStore.loadUsageStats()

            val hasSession = cookieVault.hasSession()
            val initialSessionId = loadedSessions.firstOrNull()?.id

            val targetScreen = if (!hasSession) AppScreen.AUTH else AppScreen.CHAT
            val shouldStartNewChat = hasSession && pendingAssistantNewChat
            pendingAssistantNewChat = false
            isBootstrapped = true

            _uiState.update {
                it.copy(
                    settings = loadedSettings,
                    usageStats = loadedUsageStats,
                    sessions = loadedSessions,
                    activeSessionId = initialSessionId,
                    isTemporaryChat = loadedSettings.defaultTemporaryChat,
                    thinkingLevelOverride = loadedSettings.defaultThinkingLevel,
                    screen = targetScreen,
                    canNavigateBackFromAuth = false
                )
            }
            if (shouldStartNewChat) {
                createNewChat()
            }

            if (hasSession) {
                initializeRemoteSession()
                startAutoCookieRotationIfNeeded()
            }
        }
    }

    private fun initializeRemoteSession() {
        viewModelScope.launch {
            _uiState.update { it.copy(isInitializing = true) }

            val initResult = webClient.initSession()
            if (initResult.isFailure) {
                val err = initResult.exceptionOrNull()
                val msg = when (err) {
                    is GeminiAuthException -> "Сессия истекла. Войдите в аккаунт заново."
                    else -> err?.message ?: "Не удалось инициализировать сессию Gemini."
                }
                _uiState.update {
                    it.copy(
                        isInitializing = false,
                        snackbarMessage = msg
                    )
                }
                return@launch
            }

            val modelsResult = webClient.discoverModels()
            if (modelsResult.isSuccess) {
                val discovered = modelsResult.getOrDefault(emptyList())
                _uiState.update { state ->
                    val resolved = discovered.firstOrNull { it.id == state.settings.selectedModelId }
                        ?: discovered.firstOrNull()
                    state.copy(
                        availableModels = discovered,
                        selectedModel = resolved
                    )
                }
            }

            refreshUsageLimits()
            syncChatsInternal()
            _uiState.update { it.copy(isInitializing = false) }
        }
    }

    fun refreshUsageLimits() {
        if (_uiState.value.isLoadingUsageLimits) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingUsageLimits = true) }
            val result = webClient.fetchUsageLimits()
            result.onSuccess { limits ->
                _uiState.update { state ->
                    state.copy(
                        realUsageLimits = limits,
                        isLoadingUsageLimits = false
                    )
                }
            }.onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        realUsageLimits = RealUsageLimits(
                            planLabel = if (state.hasProSubscription) "PRO" else "Free",
                            fetchedAtMs = System.currentTimeMillis(),
                            errorMessage = err.message ?: "Не удалось загрузить лимиты"
                        ),
                        isLoadingUsageLimits = false
                    )
                }
            }
        }
    }

    private fun startAutoCookieRotationIfNeeded() {
        cookieRotationJob?.cancel()
        if (!_uiState.value.settings.autoRotateCookies || !cookieVault.hasSession()) return

        cookieRotationJob = viewModelScope.launch {
            while (isActive) {
                delay(ROTATE_INTERVAL_MS)
                if (_uiState.value.settings.autoRotateCookies && cookieVault.hasSession()) {
                    webClient.rotateCookies(force = false)
                }
            }
        }
    }

    fun onCookiesCaptured(cookies: Map<String, String>) {
        if (!cookies.containsKey(CookieVault.PRIMARY_SESSION_COOKIE)) {
            showSnackbar("Не найден основной cookie сессии (__Secure-1PSID).")
            return
        }
        cookieVault.saveCookies(cookies)
        webClient.resetSession()
        _uiState.update {
            it.copy(
                screen = AppScreen.CHAT,
                canNavigateBackFromAuth = false,
                snackbarMessage = "Вход выполнен, загружаем сессию..."
            )
        }
        initializeRemoteSession()
        startAutoCookieRotationIfNeeded()
    }

    fun importRawCookies(rawInput: String): String? {
        val parsed = cookieVault.parseCookies(rawInput)
        if (parsed.isEmpty()) {
            return "Не удалось распознать куки. Проверьте формат ввода."
        }
        if (parsed[CookieVault.PRIMARY_SESSION_COOKIE].isNullOrBlank()) {
            return "Отсутствует обязательный cookie __Secure-1PSID."
        }
        cookieVault.saveCookies(parsed)
        webClient.resetSession()
        _uiState.update {
            it.copy(
                screen = AppScreen.CHAT,
                canNavigateBackFromAuth = false,
                snackbarMessage = "Импортировано кук: ${parsed.size}"
            )
        }
        initializeRemoteSession()
        startAutoCookieRotationIfNeeded()
        return null
    }

    fun syncChats() {
        viewModelScope.launch {
            syncChatsInternal(showSuccessSnackbar = true)
        }
    }

    private suspend fun syncChatsInternal(showSuccessSnackbar: Boolean = false) {
        _uiState.update { it.copy(isSyncingChats = true) }
        val result = webClient.listChats(limit = 25)
        if (result.isSuccess) {
            val remoteList = result.getOrDefault(emptyList())
            mergeRemoteChats(remoteList)
            if (showSuccessSnackbar) {
                showSnackbar("Чаты синхронизированы")
            }
        } else {
            val err = result.exceptionOrNull()
            if (showSuccessSnackbar) {
                showSnackbar(err?.message ?: "Не удалось обновить список чатов")
            }
        }
        _uiState.update { it.copy(isSyncingChats = false) }
    }

    private suspend fun mergeRemoteChats(remoteChats: List<RemoteChatSummary>) {
        val currentSessions = _uiState.value.sessions
        val byCid = currentSessions.filter { !it.cid.isNullOrBlank() }.associateBy { it.cid!! }
        val localOnly = currentSessions.filter { it.cid.isNullOrBlank() }

        val mergedRemote = remoteChats.map { remote ->
            val existing = byCid[remote.cid]
            if (existing != null) {
                existing.copy(
                    title = remote.title.ifBlank { existing.title },
                    isPinned = remote.isPinned,
                    updatedAt = maxOf(existing.updatedAt, remote.updatedAtMs)
                )
            } else {
                ChatSession(
                    id = remote.cid,
                    title = remote.title.ifBlank { "Чат Gemini" },
                    cid = remote.cid,
                    updatedAt = remote.updatedAtMs,
                    messages = emptyList(),
                    isPinned = remote.isPinned
                )
            }
        }

        val combined = (localOnly + mergedRemote)
            .distinctBy { it.id }
            .sortedWith(compareByDescending<ChatSession> { it.isPinned }.thenByDescending { it.updatedAt })

        _uiState.update { state ->
            val validActiveId = state.activeSessionId?.takeIf { id -> combined.any { it.id == id } }
            state.copy(
                sessions = combined,
                activeSessionId = validActiveId
            )
        }
        if (_uiState.value.settings.saveHistory) {
            localChatStore.saveSessions(combined)
        }
    }

    fun setTaskMode(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(isTaskMode = enabled && state.hasProSubscription)
        }
    }

    fun toggleTemporaryChat() {
        stopGeneration()
        _uiState.update { state ->
            val enteringTemp = !state.isTemporaryChat
            state.copy(
                isTemporaryChat = enteringTemp,
                temporarySession = null,
                pendingAttachments = emptyList()
            )
        }
    }

    fun setToolMode(mode: Int?) {
        _uiState.update { it.copy(selectedToolMode = mode) }
    }

    fun setThinkingLevel(level: Int?) {
        _uiState.update { it.copy(thinkingLevelOverride = level) }
    }

    fun startNewChat() {
        createNewChat()
    }

    fun createNewChat() {
        stopGeneration()
        val currentSettings = _uiState.value.settings
        if (currentSettings.defaultTemporaryChat) {
            _uiState.update {
                it.copy(
                    isTemporaryChat = true,
                    temporarySession = null,
                    thinkingLevelOverride = currentSettings.defaultThinkingLevel,
                    pendingAttachments = emptyList()
                )
            }
            return
        }

        val existingEmpty = _uiState.value.sessions.firstOrNull {
            it.cid == null && it.messages.isEmpty()
        }
        if (existingEmpty != null) {
            _uiState.update {
                it.copy(
                    isTemporaryChat = false,
                    temporarySession = null,
                    activeSessionId = existingEmpty.id,
                    thinkingLevelOverride = currentSettings.defaultThinkingLevel,
                    pendingAttachments = emptyList()
                )
            }
            return
        }

        val newSession = ChatSession(
            id = UUID.randomUUID().toString(),
            title = "Новый чат",
            updatedAt = System.currentTimeMillis()
        )
        val updated = listOf(newSession) + _uiState.value.sessions
        _uiState.update {
            it.copy(
                isTemporaryChat = false,
                temporarySession = null,
                sessions = updated,
                activeSessionId = newSession.id,
                thinkingLevelOverride = currentSettings.defaultThinkingLevel,
                pendingAttachments = emptyList()
            )
        }
        if (currentSettings.saveHistory) {
            viewModelScope.launch {
                localChatStore.saveSessions(updated)
            }
        }
    }

    fun selectChat(sessionId: String) {
        if (!_uiState.value.isTemporaryChat && _uiState.value.activeSessionId == sessionId) return
        stopGeneration()
        _uiState.update {
            it.copy(
                isTemporaryChat = false,
                temporarySession = null,
                activeSessionId = sessionId,
                pendingAttachments = emptyList()
            )
        }

        val target = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val remoteCid = target.cid
        if (!remoteCid.isNullOrBlank() && target.messages.isEmpty()) {
            viewModelScope.launch {
                val loaded = webClient.loadChatMessages(cid = remoteCid, limit = 25)
                if (loaded.isSuccess) {
                    val messages = loaded.getOrDefault(emptyList())
                    val lastRcid = messages.lastOrNull { !it.rcid.isNullOrBlank() }?.rcid
                    updateSession(sessionId) { session ->
                        session.copy(
                            messages = messages,
                            rcid = lastRcid ?: session.rcid
                        )
                    }
                    persistSessions()
                } else {
                    showSnackbar(
                        loaded.exceptionOrNull()?.message ?: "Не удалось загрузить историю чата"
                    )
                }
            }
        }
    }

    fun deleteChat(sessionId: String) {
        val target = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        if (!_uiState.value.isTemporaryChat && _uiState.value.activeSessionId == sessionId) {
            stopGeneration()
        }

        val remaining = _uiState.value.sessions.filterNot { it.id == sessionId }
        val nextActiveId = if (_uiState.value.activeSessionId == sessionId) {
            remaining.firstOrNull()?.id
        } else {
            _uiState.value.activeSessionId
        }

        _uiState.update {
            it.copy(
                sessions = remaining,
                activeSessionId = nextActiveId
            )
        }

        viewModelScope.launch {
            localChatStore.saveSessions(remaining)
            val remoteCid = target.cid
            if (!remoteCid.isNullOrBlank()) {
                val deleteResult = webClient.deleteChat(remoteCid)
                if (deleteResult.isFailure) {
                    showSnackbar("Чат удалён локально, но на сервере возникла ошибка")
                }
            }
        }
    }

    fun selectModel(model: DiscoveredModel) {
        val updatedSettings = _uiState.value.settings.copy(selectedModelId = model.id)
        _uiState.update {
            it.copy(
                selectedModel = model,
                settings = updatedSettings
            )
        }
        viewModelScope.launch {
            localChatStore.saveSettings(updatedSettings)
        }
    }

    fun addAttachments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val newItems = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val resolver = appContext.contentResolver
                    val mimeType = resolver.getType(uri) ?: "application/octet-stream"
                    val fileName = resolveFileName(uri) ?: "file_${System.currentTimeMillis()}"
                    ChatAttachment(
                        id = UUID.randomUUID().toString(),
                        localUri = uri.toString(),
                        fileName = fileName,
                        mimeType = mimeType
                    )
                }
            }
            _uiState.update { state ->
                state.copy(pendingAttachments = state.pendingAttachments + newItems)
            }
        }
    }

    fun removeAttachment(attachmentId: String) {
        _uiState.update { state ->
            state.copy(
                pendingAttachments = state.pendingAttachments.filterNot { it.id == attachmentId }
            )
        }
    }

    fun sendMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        val attachmentsToSend = _uiState.value.pendingAttachments
        if (prompt.isEmpty() && attachmentsToSend.isEmpty()) return
        if (_uiState.value.isStreaming) return

        val effectivePrompt = prompt.ifEmpty { "Опиши это вложение" }
        val sessionId = ensureActiveSessionId()
        _uiState.update { it.copy(pendingAttachments = emptyList()) }

        launchGeneration(
            sessionId = sessionId,
            prompt = effectivePrompt,
            attachments = attachmentsToSend,
            appendUserMessage = true
        )
    }

    fun regenerateLast() {
        if (_uiState.value.isStreaming) return
        val session = _uiState.value.activeSession ?: return
        val lastUserIndex = session.messages.indexOfLast { it.isUser }
        if (lastUserIndex == -1) return

        val lastUserMessage = session.messages[lastUserIndex]
        val trimmedMessages = session.messages.take(lastUserIndex + 1)

        updateSession(session.id) { current ->
            current.copy(messages = trimmedMessages)
        }

        launchGeneration(
            sessionId = session.id,
            prompt = lastUserMessage.text,
            attachments = lastUserMessage.attachments,
            appendUserMessage = false
        )
    }

    private fun isProOrAdvancedModel(model: DiscoveredModel?): Boolean {
        if (model == null) return false
        val combined = "${model.id} ${model.displayName} ${model.shortName}".lowercase()
        return combined.contains("pro") ||
            combined.contains("thinking") ||
            combined.contains("neon") ||
            combined.contains("carbon") ||
            model.tierCode >= 2 ||
            (model.thinkingLevel != null && model.thinkingLevel > 0)
    }

    private fun recordUsageIncrement(model: DiscoveredModel?, featureMode: Int?) {
        val today = LocalChatStore.currentDateKey()
        val current = _uiState.value.usageStats
        val base = if (current.dateKey != today) {
            UsageStats(
                dateKey = today,
                totalMessagesAllTime = current.totalMessagesAllTime
            )
        } else {
            current
        }
        val updated = base.copy(
            dateKey = today,
            totalMessagesToday = base.totalMessagesToday + 1,
            proMessagesToday = base.proMessagesToday + if (isProOrAdvancedModel(model)) 1 else 0,
            imageGenToday = base.imageGenToday + if (featureMode == 14) 1 else 0,
            deepResearchToday = base.deepResearchToday + if (featureMode == 1) 1 else 0,
            canvasToday = base.canvasToday + if (featureMode == 2) 1 else 0,
            totalMessagesAllTime = base.totalMessagesAllTime + 1
        )
        _uiState.update { it.copy(usageStats = updated) }
        viewModelScope.launch {
            localChatStore.saveUsageStats(updated)
        }
    }

    private fun buildApiPrompt(
        prompt: String,
        stateSnapshot: GeminiUiState,
        isFirstConversationTurn: Boolean
    ): String {
        val basePrompt = if (stateSnapshot.isTaskMode) {
            "Выполни запрос в режиме задачи: структурируй ответ как чёткий пошаговый план с конкретными действиями и итоговым результатом.\n\nЗадача:\n$prompt"
        } else {
            prompt
        }

        if (!isFirstConversationTurn) return basePrompt

        val settings = stateSnapshot.settings
        val activeGem = settings.activeGemId?.let { gemId ->
            stateSnapshot.builtInGems.firstOrNull { it.id == gemId }
                ?: settings.customGems.firstOrNull { it.id == gemId }
        }
        val customInstructions = if (settings.personalizationEnabled) {
            settings.customInstructions.trim()
        } else {
            ""
        }

        val contextParts = mutableListOf<String>()
        if (activeGem != null && activeGem.instructions.isNotBlank()) {
            contextParts.add("Роль (${activeGem.name}): ${activeGem.instructions.trim()}")
        }
        if (customInstructions.isNotBlank()) {
            contextParts.add("Персональные инструкции пользователя: $customInstructions")
        }

        if (contextParts.isEmpty()) return basePrompt

        return "[Системный контекст]\n${contextParts.joinToString("\n")}\n\n[Запрос пользователя]\n$basePrompt"
    }

    private fun launchGeneration(
        sessionId: String,
        prompt: String,
        attachments: List<ChatAttachment>,
        appendUserMessage: Boolean
    ) {
        streamingJob?.cancel()

        val userMessageId = UUID.randomUUID().toString()
        val assistantMessageId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val isTemp = _uiState.value.isTemporaryChat

        val userMessage = ChatMessage(
            id = userMessageId,
            isUser = true,
            text = prompt,
            attachments = attachments,
            timestamp = now
        )
        val placeholderAssistant = ChatMessage(
            id = assistantMessageId,
            isUser = false,
            text = "",
            timestamp = now + 1,
            isStreaming = true
        )

        updateSession(sessionId) { session ->
            val updatedTitle = if (session.messages.isEmpty() && session.title == "Новый чат") {
                prompt.replace('\n', ' ').take(48).trim().ifBlank { "Новый чат" }
            } else {
                session.title
            }
            val nextMessages = if (appendUserMessage) {
                session.messages + userMessage + placeholderAssistant
            } else {
                session.messages + placeholderAssistant
            }
            session.copy(
                title = updatedTitle,
                messages = nextMessages,
                updatedAt = now
            )
        }

        _uiState.update { it.copy(isStreaming = true) }

        streamingJob = viewModelScope.launch {
            try {
                if (!webClient.isSessionReady.value) {
                    val initRes = webClient.initSession()
                    if (initRes.isFailure) {
                        throw initRes.exceptionOrNull()
                            ?: GeminiAuthException("Не удалось восстановить сессию")
                    }
                }

                val uploadedPairs = mutableListOf<Pair<String, String>>()
                val updatedAttachments = mutableListOf<ChatAttachment>()

                for (attachment in attachments) {
                    if (!attachment.remotePath.isNullOrBlank()) {
                        uploadedPairs.add(attachment.remotePath to attachment.fileName)
                        updatedAttachments.add(attachment)
                        continue
                    }
                    val bytes = readUriBytes(Uri.parse(attachment.localUri))
                    if (bytes == null) {
                        throw IllegalStateException("Не удалось прочитать файл ${attachment.fileName}")
                    }
                    val uploadResult = webClient.uploadFile(
                        bytes = bytes,
                        fileName = attachment.fileName,
                        mimeType = attachment.mimeType
                    )
                    val remotePath = uploadResult.getOrThrow()
                    uploadedPairs.add(remotePath to attachment.fileName)
                    updatedAttachments.add(attachment.copy(remotePath = remotePath))
                }

                if (updatedAttachments.isNotEmpty() && appendUserMessage) {
                    updateMessage(sessionId, userMessageId) { msg ->
                        msg.copy(attachments = updatedAttachments)
                    }
                }

                val stateSnapshot = _uiState.value
                val currentSession = if (isTemp) {
                    stateSnapshot.temporarySession
                } else {
                    stateSnapshot.sessions.firstOrNull { it.id == sessionId }
                }
                val selectedModel = stateSnapshot.selectedModel
                val featureMode = stateSnapshot.selectedToolMode
                val thinkingLevelOverride = stateSnapshot.thinkingLevelOverride

                val isFirstTurn = currentSession == null ||
                    (currentSession.cid.isNullOrBlank() && currentSession.messages.count { it.isUser } <= 1)

                val apiPrompt = buildApiPrompt(
                    prompt = prompt,
                    stateSnapshot = stateSnapshot,
                    isFirstConversationTurn = isFirstTurn
                )

                recordUsageIncrement(model = selectedModel, featureMode = featureMode)

                webClient.streamGenerate(
                    prompt = apiPrompt,
                    cid = currentSession?.cid,
                    rid = currentSession?.rid,
                    rcid = currentSession?.rcid,
                    model = selectedModel,
                    uploadedAttachments = uploadedPairs,
                    isTemporaryChat = isTemp,
                    featureMode = featureMode,
                    thinkingLevelOverride = thinkingLevelOverride
                ).catch { throwable ->
                    throw throwable
                }.collect { chunk ->
                    updateSession(sessionId) { session ->
                        val nextMessages = session.messages.map { msg ->
                            if (msg.id == assistantMessageId) {
                                msg.copy(
                                    text = if (chunk.text.isNotEmpty()) chunk.text else msg.text,
                                    thoughts = chunk.thoughts ?: msg.thoughts,
                                    generatedImages = if (chunk.generatedImages.isNotEmpty()) {
                                        chunk.generatedImages
                                    } else {
                                        msg.generatedImages
                                    },
                                    canvasArtifact = chunk.canvasArtifact ?: msg.canvasArtifact,
                                    rcid = chunk.rcid ?: msg.rcid,
                                    isStreaming = !chunk.isComplete
                                )
                            } else {
                                msg
                            }
                        }
                        session.copy(
                            cid = chunk.cid ?: session.cid,
                            rid = chunk.rid ?: session.rid,
                            rcid = chunk.rcid ?: session.rcid,
                            updatedAt = System.currentTimeMillis(),
                            messages = nextMessages
                        )
                    }
                }

                updateMessage(sessionId, assistantMessageId) { msg ->
                    msg.copy(isStreaming = false)
                }
            } catch (_: CancellationException) {
                updateMessage(sessionId, assistantMessageId) { msg ->
                    msg.copy(isStreaming = false)
                }
            } catch (e: GeminiAuthException) {
                markMessageError(
                    sessionId = sessionId,
                    messageId = assistantMessageId,
                    errorText = "Сессия Google истекла. Обновите куки в настройках или войдите снова."
                )
            } catch (e: GeminiApiException) {
                val codePart = e.code?.let { " (HTTP $it)" } ?: ""
                markMessageError(
                    sessionId = sessionId,
                    messageId = assistantMessageId,
                    errorText = (e.message ?: "Ошибка API Gemini") + codePart
                )
            } catch (e: Throwable) {
                markMessageError(
                    sessionId = sessionId,
                    messageId = assistantMessageId,
                    errorText = e.message ?: "Произошла ошибка при получении ответа."
                )
            } finally {
                _uiState.update { it.copy(isStreaming = false) }
                if (!isTemp && _uiState.value.settings.saveHistory) {
                    persistSessions()
                }
            }
        }
    }

    fun stopGeneration() {
        streamingJob?.cancel()
        streamingJob = null
        val active = _uiState.value.activeSession
        val isTemp = _uiState.value.isTemporaryChat
        if (active != null) {
            updateSession(active.id) { session ->
                session.copy(
                    messages = session.messages.map { msg ->
                        if (msg.isStreaming) msg.copy(isStreaming = false) else msg
                    }
                )
            }
            if (!isTemp && _uiState.value.settings.saveHistory) {
                viewModelScope.launch { persistSessions() }
            }
        }
        _uiState.update { it.copy(isStreaming = false) }
    }

    private fun markMessageError(sessionId: String, messageId: String, errorText: String) {
        updateMessage(sessionId, messageId) { msg ->
            msg.copy(
                text = if (msg.text.isBlank()) errorText else "${msg.text}\n\n$errorText",
                isStreaming = false,
                isError = true
            )
        }
    }

    private fun ensureActiveSessionId(): String {
        val state = _uiState.value
        if (state.isTemporaryChat) {
            val existingTemp = state.temporarySession
            if (existingTemp != null) return existingTemp.id
            val tempSession = ChatSession(
                id = "temp_${UUID.randomUUID()}",
                title = "Временный чат",
                updatedAt = System.currentTimeMillis()
            )
            _uiState.update { it.copy(temporarySession = tempSession) }
            return tempSession.id
        }

        val existing = state.activeSessionId
        if (existing != null && state.sessions.any { it.id == existing }) {
            return existing
        }
        val newSession = ChatSession(
            id = UUID.randomUUID().toString(),
            title = "Новый чат",
            updatedAt = System.currentTimeMillis()
        )
        _uiState.update { current ->
            current.copy(
                sessions = listOf(newSession) + current.sessions,
                activeSessionId = newSession.id
            )
        }
        return newSession.id
    }

    private fun updateSession(sessionId: String, transform: (ChatSession) -> ChatSession) {
        _uiState.update { state ->
            val temp = state.temporarySession
            if (temp != null && temp.id == sessionId) {
                state.copy(temporarySession = transform(temp))
            } else {
                val updated = state.sessions.map { session ->
                    if (session.id == sessionId) transform(session) else session
                }.sortedWith(compareByDescending<ChatSession> { it.isPinned }.thenByDescending { it.updatedAt })
                state.copy(sessions = updated)
            }
        }
    }

    private fun updateMessage(
        sessionId: String,
        messageId: String,
        transform: (ChatMessage) -> ChatMessage
    ) {
        updateSession(sessionId) { session ->
            session.copy(
                messages = session.messages.map { msg ->
                    if (msg.id == messageId) transform(msg) else msg
                }
            )
        }
    }

    private suspend fun persistSessions() {
        val state = _uiState.value
        if (state.isTemporaryChat || !state.settings.saveHistory) return
        localChatStore.saveSessions(state.sessions)
    }

    private suspend fun readUriBytes(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
    }

    private fun resolveFileName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else {
                        null
                    }
                }
        }.getOrNull()
    }

    // Navigation & Settings

    fun handleAssistantLaunch() {
        if (!cookieVault.hasSession()) return
        if (!isBootstrapped) {
            pendingAssistantNewChat = true
            return
        }
        createNewChat()
        _uiState.update { it.copy(screen = AppScreen.CHAT) }
    }

    fun navigateTo(screen: AppScreen) {
        _uiState.update { it.copy(screen = screen) }
    }

    fun openAuthForAccountSwitch() {
        _uiState.update {
            it.copy(
                screen = AppScreen.AUTH,
                canNavigateBackFromAuth = true
            )
        }
    }

    fun navigateBack() {
        val current = _uiState.value.screen
        when (current) {
            AppScreen.DEBUG -> _uiState.update { it.copy(screen = AppScreen.SETTINGS) }
            AppScreen.SETTINGS -> _uiState.update { it.copy(screen = AppScreen.CHAT) }
            AppScreen.AUTH -> {
                if (_uiState.value.canNavigateBackFromAuth && cookieVault.hasSession()) {
                    _uiState.update {
                        it.copy(
                            screen = AppScreen.CHAT,
                            canNavigateBackFromAuth = false
                        )
                    }
                }
            }
            AppScreen.CHAT -> Unit
        }
    }

    fun updateThemeMode(mode: ThemeMode) {
        updateSettings { it.copy(themeMode = mode.name) }
    }

    fun updateDynamicColor(enabled: Boolean) {
        updateSettings { it.copy(useDynamicColor = enabled) }
    }

    fun updateAmoledBlack(enabled: Boolean) {
        updateSettings { it.copy(amoledBlack = enabled) }
    }

    fun updateShowThoughtsByDefault(enabled: Boolean) {
        updateSettings { it.copy(showThoughtsByDefault = enabled) }
    }

    fun updateAutoRotateCookies(enabled: Boolean) {
        updateSettings { it.copy(autoRotateCookies = enabled) }
        startAutoCookieRotationIfNeeded()
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val previous = _uiState.value.settings
        val updated = transform(previous)
        _uiState.update { state ->
            state.copy(
                settings = updated,
                thinkingLevelOverride = if (updated.defaultThinkingLevel != previous.defaultThinkingLevel) {
                    updated.defaultThinkingLevel
                } else {
                    state.thinkingLevelOverride
                }
            )
        }
        if (updated.autoRotateCookies != previous.autoRotateCookies) {
            startAutoCookieRotationIfNeeded()
        }
        viewModelScope.launch {
            localChatStore.saveSettings(updated)
        }
    }

    fun selectActiveGem(gemId: String?) {
        val validGemId = gemId?.takeIf { id ->
            _uiState.value.builtInGems.any { it.id == id } ||
                _uiState.value.settings.customGems.any { it.id == id }
        }
        updateSettings { it.copy(activeGemId = validGemId) }
    }

    fun addCustomGem(name: String, description: String, instructions: String) {
        val cleanName = name.trim()
        val cleanInstructions = instructions.trim()
        if (cleanName.isBlank() || cleanInstructions.isBlank()) return
        val newGem = GemBot(
            id = "custom_${UUID.randomUUID()}",
            name = cleanName,
            description = description.trim(),
            instructions = cleanInstructions,
            isBuiltIn = false
        )
        updateSettings { it.copy(customGems = it.customGems + newGem) }
        showSnackbar("Gem-бот «$cleanName» создан")
    }

    fun updateCustomGem(gem: GemBot) {
        val cleanName = gem.name.trim()
        val cleanInstructions = gem.instructions.trim()
        if (cleanName.isBlank() || cleanInstructions.isBlank()) return
        val sanitized = gem.copy(
            name = cleanName,
            description = gem.description.trim(),
            instructions = cleanInstructions,
            isBuiltIn = false
        )
        updateSettings { settings ->
            settings.copy(
                customGems = settings.customGems.map { existing ->
                    if (existing.id == sanitized.id) sanitized else existing
                }
            )
        }
        showSnackbar("Gem-бот «$cleanName» обновлён")
    }

    fun deleteCustomGem(gemId: String) {
        updateSettings { settings ->
            val nextActive = if (settings.activeGemId == gemId) null else settings.activeGemId
            settings.copy(
                activeGemId = nextActive,
                customGems = settings.customGems.filterNot { it.id == gemId }
            )
        }
        showSnackbar("Gem-бот удалён")
    }

    fun clearAllChats() {
        stopGeneration()
        _uiState.update {
            it.copy(
                sessions = emptyList(),
                activeSessionId = null,
                temporarySession = null,
                pendingAttachments = emptyList(),
                snackbarMessage = "История чатов очищена"
            )
        }
        viewModelScope.launch {
            localChatStore.clearAllSessions()
        }
    }

    fun resetTodayUsageStats() {
        val current = _uiState.value.usageStats
        val resetStats = UsageStats(
            dateKey = LocalChatStore.currentDateKey(),
            totalMessagesToday = 0,
            proMessagesToday = 0,
            imageGenToday = 0,
            deepResearchToday = 0,
            canvasToday = 0,
            totalMessagesAllTime = current.totalMessagesAllTime
        )
        _uiState.update {
            it.copy(
                usageStats = resetStats,
                snackbarMessage = "Счётчики за сегодня сброшены"
            )
        }
        viewModelScope.launch {
            localChatStore.saveUsageStats(resetStats)
        }
    }

    fun exportMemoryAndChatsJson(): String {
        val state = _uiState.value
        val bundle = MemoryExportBundle(
            customInstructions = state.settings.customInstructions,
            personalizationEnabled = state.settings.personalizationEnabled,
            activeGemId = state.settings.activeGemId,
            customGems = state.settings.customGems,
            usageStats = state.usageStats,
            sessions = state.sessions
        )
        return exportJson.encodeToString(bundle)
    }

    fun importMemoryJson(rawJson: String): Boolean {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank()) return false

        return runCatching {
            val root = exportJson.parseToJsonElement(trimmed)
            when (root) {
                is JsonObject -> {
                    val recognizedKeys = setOf(
                        "customInstructions",
                        "instructions",
                        "memory",
                        "personalizationEnabled",
                        "activeGemId",
                        "customGems",
                        "gems",
                        "sessions"
                    )
                    if (root.keys.none { it in recognizedKeys }) {
                        return false
                    }

                    val currentSettings = _uiState.value.settings
                    var nextInstructions = currentSettings.customInstructions
                    var nextPersonalization = currentSettings.personalizationEnabled
                    var nextActiveGemId = currentSettings.activeGemId
                    var nextCustomGems = currentSettings.customGems

                    val rawInstructionsElement = root["customInstructions"]
                        ?: root["instructions"]
                        ?: root["memory"]
                    if (rawInstructionsElement != null) {
                        nextInstructions = when (rawInstructionsElement) {
                            is JsonPrimitive -> rawInstructionsElement.contentOrNull.orEmpty()
                            is JsonArray -> rawInstructionsElement.mapNotNull {
                                (it as? JsonPrimitive)?.contentOrNull?.trim()
                            }.filter { it.isNotBlank() }.joinToString("\n")
                            else -> nextInstructions
                        }
                    }

                    (root["personalizationEnabled"] as? JsonPrimitive)?.booleanOrNull?.let {
                        nextPersonalization = it
                    }

                    if (root.containsKey("activeGemId")) {
                        nextActiveGemId = (root["activeGemId"] as? JsonPrimitive)?.contentOrNull
                    }

                    val rawGemsElement = root["customGems"] ?: root["gems"]
                    if (rawGemsElement is JsonArray) {
                        val importedGems = exportJson.decodeFromJsonElement<List<GemBot>>(rawGemsElement)
                            .map { it.copy(isBuiltIn = false) }
                        val merged = (nextCustomGems + importedGems).associateBy { it.id }.values.toList()
                        nextCustomGems = merged
                    }

                    val resolvedActiveGem = nextActiveGemId?.takeIf { id ->
                        _uiState.value.builtInGems.any { it.id == id } ||
                            nextCustomGems.any { it.id == id }
                    }

                    val updatedSettings = currentSettings.copy(
                        customInstructions = nextInstructions,
                        personalizationEnabled = nextPersonalization,
                        activeGemId = resolvedActiveGem,
                        customGems = nextCustomGems
                    )

                    val rawSessionsElement = root["sessions"]
                    val importedSessions = if (rawSessionsElement is JsonArray) {
                        runCatching {
                            exportJson.decodeFromJsonElement<List<ChatSession>>(rawSessionsElement)
                        }.getOrNull()
                    } else {
                        null
                    }

                    _uiState.update { state ->
                        val mergedSessions = if (importedSessions != null) {
                            (state.sessions + importedSessions)
                                .distinctBy { it.id }
                                .sortedWith(
                                    compareByDescending<ChatSession> { it.isPinned }
                                        .thenByDescending { it.updatedAt }
                                )
                        } else {
                            state.sessions
                        }
                        state.copy(
                            settings = updatedSettings,
                            sessions = mergedSessions,
                            snackbarMessage = "Память успешно импортирована"
                        )
                    }

                    viewModelScope.launch {
                        localChatStore.saveSettings(updatedSettings)
                        if (importedSessions != null && updatedSettings.saveHistory) {
                            localChatStore.saveSessions(_uiState.value.sessions)
                        }
                    }
                    true
                }

                is JsonArray -> {
                    val lines = root.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                        .filter { it.isNotBlank() }
                    if (lines.isEmpty()) return false
                    val mergedText = buildString {
                        val existing = _uiState.value.settings.customInstructions.trim()
                        if (existing.isNotBlank()) {
                            append(existing)
                            append("\n")
                        }
                        append(lines.joinToString("\n"))
                    }
                    updateSettings { it.copy(customInstructions = mergedText) }
                    showSnackbar("Память успешно импортирована")
                    true
                }

                else -> false
            }
        }.getOrDefault(false)
    }

    fun rotateCookiesNow() {
        viewModelScope.launch {
            val result = webClient.rotateCookies(force = true)
            if (result.isSuccess) {
                showSnackbar("Куки успешно обновлены")
            } else {
                showSnackbar(result.exceptionOrNull()?.message ?: "Не удалось обновить куки")
            }
        }
    }

    fun signOut() {
        stopGeneration()
        cookieRotationJob?.cancel()
        cookieVault.clear()
        webClient.resetSession()
        _uiState.update {
            it.copy(
                screen = AppScreen.AUTH,
                canNavigateBackFromAuth = false,
                isSessionReady = false,
                accountEmail = null,
                hasProSubscription = false,
                realUsageLimits = null,
                isLoadingUsageLimits = false,
                isTaskMode = false,
                isTemporaryChat = false,
                temporarySession = null,
                pendingAttachments = emptyList(),
                snackbarMessage = "Вы вышли из аккаунта"
            )
        }
    }

    fun showSnackbar(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    companion object {
        private const val ROTATE_INTERVAL_MS = 10L * 60L * 1000L
    }
}
