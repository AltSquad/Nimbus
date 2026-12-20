package app.altsquad.gemini.viewmodel

import android.app.Application
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.altsquad.gemini.assistant.AssistantOverlayHolder
import app.altsquad.gemini.data.AppSettings
import app.altsquad.gemini.data.TaskStep
import app.altsquad.gemini.data.AvatarLimitRingMode
import app.altsquad.gemini.data.ChatAttachment
import app.altsquad.gemini.data.ChatDraft
import app.altsquad.gemini.data.ChatMessage
import app.altsquad.gemini.data.ChatSession
import app.altsquad.gemini.data.GeminiNotebook
import app.altsquad.gemini.data.ManagedSkill
import app.altsquad.gemini.data.RecommendedSchedule
import app.altsquad.gemini.data.AgentTurn
import app.altsquad.gemini.data.GeminiConnector
import app.altsquad.gemini.data.RecommendedSkill
import app.altsquad.gemini.data.ScheduledAction
import app.altsquad.gemini.data.LibraryDocument
import app.altsquad.gemini.data.LibraryMediaItem
import app.altsquad.gemini.NimbusApp
import app.altsquad.gemini.data.ApiKeyPoolStore
import app.altsquad.gemini.data.ApiProvider
import app.altsquad.gemini.data.CookieVault
import app.altsquad.gemini.network.OpenRouterClient
import app.altsquad.gemini.notifications.NimbusMessageNotifier
import app.altsquad.gemini.data.LimitsAnalyticsStore
import app.altsquad.gemini.widget.NimbusLimitsWidgetProvider
import app.altsquad.gemini.data.LocalChatStore
import app.altsquad.gemini.data.MemoryExportBundle
import android.webkit.CookieManager
import android.webkit.WebStorage
import app.altsquad.gemini.data.RealUsageLimits
import app.altsquad.gemini.data.SavedAccount
import app.altsquad.gemini.data.UsageStats
import app.altsquad.gemini.network.DiscoveredModel
import app.altsquad.gemini.network.GeminiApiException
import app.altsquad.gemini.network.GeminiAuthException
import app.altsquad.gemini.network.GeminiActivitySummary
import app.altsquad.gemini.network.GeminiWebClient
import app.altsquad.gemini.network.ImageStyleItem
import app.altsquad.gemini.network.ToolOptionGroup
import app.altsquad.gemini.network.SavedInfoItem
import app.altsquad.gemini.network.RemoteChatSummary
import app.altsquad.gemini.ui.theme.ThemeMode
import app.altsquad.gemini.shizuku.ShizukuBridge
import app.altsquad.gemini.shizuku.ShizukuStatus
import app.altsquad.gemini.voice.LocalTtsController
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
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.OkHttpClient
import java.util.UUID

enum class AppScreen {
    AUTH,
    CHAT,
    LIVE,
    AGENT,
    SCHEDULED,
    NOTEBOOKS,
    SKILLS,
    SETTINGS,
    DEBUG
}

data class GeminiUiState(
    val screen: AppScreen = AppScreen.AUTH,
    val isInitializing: Boolean = false,
    val isSyncingChats: Boolean = false,
    val isSessionReady: Boolean = false,
    val isGuestMode: Boolean = false,
    val accountEmail: String? = null,
    val accountAvatarUrl: String? = null,
    val savedAccounts: List<SavedAccount> = emptyList(),
    val activeAccountId: String? = null,
    val sessions: List<ChatSession> = emptyList(),
    val activeSessionId: String? = null,
    val temporarySession: ChatSession? = null,
    val availableModels: List<DiscoveredModel> = emptyList(),
    val selectedModel: DiscoveredModel? = null,
    val pendingAttachments: List<ChatAttachment> = emptyList(),
    val draftText: String = "",
    val isStreaming: Boolean = false,
    val speakingMessageId: String? = null,
    val hasProSubscription: Boolean = false,
    val isTaskMode: Boolean = false,
    val isTemporaryChat: Boolean = false,
    val selectedToolMode: Int? = null,
    val toolOptionGroups: Map<Int, List<ToolOptionGroup>> = emptyMap(),
    val selectedToolOptions: Map<Int, Map<Int, Int>> = emptyMap(),
    val imageStyles: List<ImageStyleItem> = emptyList(),
    val isLoadingImageStyles: Boolean = false,
    val thinkingLevelOverride: Int? = null,
    val settings: AppSettings = AppSettings(),
    val usageStats: UsageStats = UsageStats(),
    val realUsageLimits: RealUsageLimits? = null,
    val isLoadingUsageLimits: Boolean = false,
    val supportsPersonalIntelligence: Boolean = true,
    val replyingToMessage: ChatMessage? = null,
    val replyingToQuote: String? = null,
    val notebooks: List<GeminiNotebook> = emptyList(),
    val isLoadingNotebooks: Boolean = false,
    val selectedNotebook: GeminiNotebook? = null,
    val isLoadingNotebookDetail: Boolean = false,
    val scheduledActions: List<ScheduledAction> = emptyList(),
    val recommendedSchedules: List<RecommendedSchedule> = emptyList(),
    val isLoadingSchedules: Boolean = false,
    val isLoadingAgent: Boolean = false,
    val agentConversationId: String? = null,
    val agentTurns: List<AgentTurn> = emptyList(),
    val isAgentStreaming: Boolean = false,
    val agentStreamingStatus: String? = null,
    val agentReplyQuote: String? = null,
    val proactivityEnabled: Boolean? = null,
    val managedSkills: List<ManagedSkill> = emptyList(),
    val recommendedSkills: List<RecommendedSkill> = emptyList(),
    val isLoadingSkills: Boolean = false,
    val connectors: List<GeminiConnector> = emptyList(),
    val isLoadingConnectors: Boolean = false,
    val libraryDocuments: List<LibraryDocument> = emptyList(),
    val libraryMedia: List<LibraryMediaItem> = emptyList(),
    val isLoadingLibrary: Boolean = false,
    val isLibraryWebViewSyncNeeded: Boolean = false,
    val editingMessage: ChatMessage? = null,
    val snackbarMessage: String? = null,
    val savedInfoItems: List<SavedInfoItem> = emptyList(),
    val savedInfoEnabled: Boolean = true,
    val isLoadingSavedInfo: Boolean = false,
    val savedInfoError: String? = null,
    val geminiActivitySummary: GeminiActivitySummary? = null,
    val isLoadingGeminiActivity: Boolean = false,
    val isLoadingMoreGeminiActivity: Boolean = false,
    val geminiActivityError: String? = null,
    val liveApiKey: String? = null,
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
    private val ttsController = LocalTtsController(appContext)
    private val shizukuBridge = ShizukuBridge(appContext).also { it.attach() }

    private val exportJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        isLenient = true
    }

    private val _uiState = MutableStateFlow(
        run {
            val hasSession = cookieVault.hasSession()
            val isGuest = cookieVault.isGuestMode()
            GeminiUiState(
                screen = if (hasSession || isGuest) AppScreen.CHAT else AppScreen.AUTH,
                isGuestMode = isGuest,
                savedAccounts = cookieVault.getSavedAccounts(),
                activeAccountId = cookieVault.getActiveAccountId(),
                liveApiKey = cookieVault.getLiveApiKey()
            )
        }
    )
    val uiState: StateFlow<GeminiUiState> = _uiState.asStateFlow()

    private var streamingJob: Job? = null
    private var taskPollJob: Job? = null
    private var initSessionJob: Job? = null
    private var usageLimitsJob: Job? = null
    private var shizukuSyncJob: Job? = null
    private val accountGeneration = java.util.concurrent.atomic.AtomicInteger(0)
    private var activeControlToken: String? = null
    private var activeStreamCid: String? = null
    private var activeStreamRid: String? = null
    private var cookieRotationJob: Job? = null
    private var pendingAssistantNewChat: Boolean = false
    private var isBootstrapped: Boolean = false
    private val draftsCache = mutableMapOf<String, ChatDraft>()
    private var draftSaveJob: Job? = null

    private fun draftKeyFor(isTemporary: Boolean, sessionId: String?): String {
        return if (isTemporary) "__temp__" else sessionId ?: "__new__"
    }

    private fun persistDraftsAsync() {
        val snapshot = draftsCache.toMap()
        draftSaveJob?.cancel()
        draftSaveJob = viewModelScope.launch {
            kotlinx.coroutines.delay(120)
            localChatStore.saveDrafts(snapshot)
        }
    }

    private fun stashCurrentDraft(state: GeminiUiState) {
        val key = draftKeyFor(state.isTemporaryChat, state.activeSessionId)
        if (state.draftText.isEmpty() && state.pendingAttachments.isEmpty()) {
            draftsCache.remove(key)
        } else {
            draftsCache[key] = ChatDraft(text = state.draftText, attachments = state.pendingAttachments)
        }
        persistDraftsAsync()
    }

    fun updateDraftText(text: String) {
        val state = _uiState.value
        val key = draftKeyFor(state.isTemporaryChat, state.activeSessionId)
        if (text.isEmpty() && state.pendingAttachments.isEmpty()) {
            draftsCache.remove(key)
        } else {
            draftsCache[key] = ChatDraft(text = text, attachments = state.pendingAttachments)
        }
        _uiState.update { it.copy(draftText = text) }
        persistDraftsAsync()
    }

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
                if (!email.isNullOrBlank() && !cookieVault.isGuestMode()) {
                    cookieVault.updateActiveAccountEmail(email)
                }
                _uiState.update {
                    it.copy(
                        accountEmail = email,
                        savedAccounts = cookieVault.getSavedAccounts(),
                        activeAccountId = cookieVault.getActiveAccountId()
                    )
                }
            }
        }
        viewModelScope.launch {
            webClient.accountAvatarUrl.collect { avatarUrl ->
                if (!avatarUrl.isNullOrBlank() && !cookieVault.isGuestMode()) {
                    cookieVault.updateActiveAccountAvatar(avatarUrl)
                }
                _uiState.update {
                    it.copy(
                        accountAvatarUrl = avatarUrl,
                        savedAccounts = cookieVault.getSavedAccounts()
                    )
                }
            }
        }
        viewModelScope.launch {
            ttsController.isSpeaking.collect { speaking ->
                if (!speaking) {
                    _uiState.update { state ->
                        if (state.speakingMessageId != null) state.copy(speakingMessageId = null) else state
                    }
                }
            }
        }
        viewModelScope.launch {
            webClient.isSessionReady.collect { ready ->
                _uiState.update { it.copy(isSessionReady = ready) }
            }
        }
        viewModelScope.launch {
            webClient.isGuestSession.collect { guest ->
                _uiState.update { it.copy(isGuestMode = guest) }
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
            webClient.supportsPersonalIntelligence.collect { supported ->
                _uiState.update { it.copy(supportsPersonalIntelligence = supported) }
            }
        }
        viewModelScope.launch {
            webClient.toolOptionGroups.collect { groupsMap ->
                _uiState.update { state ->
                    val updatedSelected = state.selectedToolOptions.toMutableMap()
                    for ((mode, groups) in groupsMap) {
                        val existing = updatedSelected[mode].orEmpty().toMutableMap()
                        for (g in groups) {
                            val currentId = existing[g.groupId]
                            if (currentId == null || g.options.none { it.id == currentId }) {
                                val defOpt = g.options.firstOrNull { it.isDefault } ?: g.options.firstOrNull()
                                if (defOpt != null) existing[g.groupId] = defOpt.id
                            }
                        }
                        updatedSelected[mode] = existing
                    }
                    state.copy(
                        toolOptionGroups = groupsMap,
                        selectedToolOptions = updatedSelected
                    )
                }
            }
        }
        viewModelScope.launch {
            webClient.imageStyles.collect { styles ->
                _uiState.update { it.copy(imageStyles = styles) }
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
            val loadedDrafts = localChatStore.loadDrafts()
            draftsCache.clear()
            draftsCache.putAll(loadedDrafts)

            val hasSession = cookieVault.hasSession()
            val isGuest = cookieVault.isGuestMode()
            val savedAccounts = cookieVault.getSavedAccounts()
            val activeAccountId = cookieVault.getActiveAccountId()
            val initialSessionId = loadedSessions.firstOrNull()?.id

            val targetScreen = if (hasSession || isGuest) AppScreen.CHAT else AppScreen.AUTH
            val shouldStartNewChat = (hasSession || isGuest) && pendingAssistantNewChat
            pendingAssistantNewChat = false
            isBootstrapped = true

            val initialIsTemp = if (isGuest) false else loadedSettings.defaultTemporaryChat
            val initialDraft = draftsCache[draftKeyFor(initialIsTemp, initialSessionId)] ?: ChatDraft()
            _uiState.update {
                it.copy(
                    settings = loadedSettings,
                    usageStats = loadedUsageStats,
                    sessions = loadedSessions,
                    activeSessionId = initialSessionId,
                    isGuestMode = isGuest,
                    savedAccounts = savedAccounts,
                    activeAccountId = activeAccountId,
                    isTemporaryChat = initialIsTemp,
                    thinkingLevelOverride = loadedSettings.defaultThinkingLevel,
                    draftText = initialDraft.text,
                    pendingAttachments = initialDraft.attachments,
                    screen = targetScreen,
                    canNavigateBackFromAuth = false
                )
            }
            if (shouldStartNewChat) {
                handleAssistantLaunch()
            }

            if (hasSession) {
                syncWebViewCookiesFromVault()
                initializeRemoteSession(allowGuest = false)
                startAutoCookieRotationIfNeeded()
            } else if (isGuest) {
                initializeRemoteSession(allowGuest = true)
            }
        }
    }

    private fun initializeRemoteSession(allowGuest: Boolean = true) {
        val gen = accountGeneration.get()
        initSessionJob?.cancel()
        initSessionJob = viewModelScope.launch {
            _uiState.update { it.copy(isInitializing = true) }

            val initResult = webClient.initSession(allowGuest = allowGuest)
            if (gen != accountGeneration.get()) return@launch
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

            val isGuest = webClient.isGuestSession.value
            val modelsResult = webClient.discoverModels()
            if (gen != accountGeneration.get()) return@launch
            if (modelsResult.isSuccess) {
                val discovered = modelsResult.getOrDefault(emptyList())
                _uiState.update { state ->
                    val resolved = discovered.firstOrNull { it.id == state.settings.selectedModelId }
                        ?: discovered.firstOrNull()
                    state.copy(
                        availableModels = discovered,
                        selectedModel = resolved,
                        isGuestMode = isGuest,
                        savedAccounts = cookieVault.getSavedAccounts(),
                        activeAccountId = cookieVault.getActiveAccountId()
                    )
                }
            }

            if (!isGuest) {
                refreshUsageLimits()
                syncChatsInternal()
                if (gen != accountGeneration.get()) return@launch
                if (_uiState.value.sessions.isEmpty() && cookieVault.hasSession()) {
                    delay(900)
                    if (gen != accountGeneration.get()) return@launch
                    syncChatsInternal()
                }
                if (_uiState.value.settings.shizukuAiEnabled) {
                    syncShizukuSkill(enabled = true)
                }
            } else {
                _uiState.update {
                    it.copy(
                        realUsageLimits = null,
                        hasProSubscription = false,
                        isTaskMode = false,
                        isTemporaryChat = false
                    )
                }
            }
            if (gen == accountGeneration.get()) {
                _uiState.update { it.copy(isInitializing = false) }
            }
        }
    }

    fun refreshUsageLimits() {
        val gen = accountGeneration.get()
        usageLimitsJob?.cancel()
        usageLimitsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingUsageLimits = true) }
            val result = webClient.fetchUsageLimits()
            if (gen != accountGeneration.get()) return@launch
            result.onSuccess { limits ->
                val curState = _uiState.value
                LimitsAnalyticsStore.recordGeminiLimits(
                    context = appContext,
                    accountId = curState.activeAccountId,
                    accountEmail = curState.accountEmail,
                    limits = limits,
                    hasAiStudioKey = !cookieVault.getLiveApiKey(curState.activeAccountId).isNullOrBlank()
                )
                NimbusLimitsWidgetProvider.requestUpdate(appContext)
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
        stopGeneration()
        val account = cookieVault.upsertAccount(cookies, email = null)
        syncWebViewCookiesFromVault()
        webClient.resetSession()
        _uiState.update {
            it.copy(
                screen = AppScreen.CHAT,
                canNavigateBackFromAuth = false,
                isGuestMode = false,
                savedAccounts = cookieVault.getSavedAccounts(),
                activeAccountId = account.id,
                sessions = emptyList(),
                activeSessionId = null,
                temporarySession = null,
                realUsageLimits = null,
                snackbarMessage = "Аккаунт добавлен, загружаем сессию..."
            )
        }
        initializeRemoteSession(allowGuest = false)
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
        stopGeneration()
        val account = cookieVault.upsertAccount(parsed, email = null)
        syncWebViewCookiesFromVault()
        webClient.resetSession()
        _uiState.update {
            it.copy(
                screen = AppScreen.CHAT,
                canNavigateBackFromAuth = false,
                isGuestMode = false,
                savedAccounts = cookieVault.getSavedAccounts(),
                activeAccountId = account.id,
                sessions = emptyList(),
                activeSessionId = null,
                temporarySession = null,
                realUsageLimits = null,
                snackbarMessage = "Импортировано кук: ${parsed.size}"
            )
        }
        initializeRemoteSession(allowGuest = false)
        startAutoCookieRotationIfNeeded()
        return null
    }

    fun switchToAccount(accountId: String) {
        if (accountId == cookieVault.getActiveAccountId() && !_uiState.value.isGuestMode) {
            return
        }
        accountGeneration.incrementAndGet()
        stopGeneration()
        initSessionJob?.cancel()
        usageLimitsJob?.cancel()
        shizukuSyncJob?.cancel()
        cookieRotationJob?.cancel()
        shizukuInstructionSynced = false
        shizukuSkillActiveOnServer = false

        if (!cookieVault.switchToAccount(accountId)) {
            showSnackbar("Не удалось переключиться на выбранный аккаунт")
            return
        }
        webClient.resetSession()
        val target = cookieVault.getSavedAccounts().firstOrNull { it.id == accountId }
        _uiState.update {
            it.copy(
                screen = AppScreen.CHAT,
                isGuestMode = false,
                isSessionReady = false,
                isInitializing = true,
                isSyncingChats = false,
                isLoadingUsageLimits = false,
                accountEmail = target?.email?.takeIf { e -> e.isNotBlank() },
                accountAvatarUrl = target?.avatarUrl?.takeIf { u -> u.isNotBlank() },
                savedAccounts = cookieVault.getSavedAccounts(),
                activeAccountId = accountId,
                liveApiKey = cookieVault.getLiveApiKey(accountId),
                sessions = emptyList(),
                activeSessionId = null,
                temporarySession = null,
                pendingAttachments = emptyList(),
                selectedToolMode = null,
                realUsageLimits = null,
                hasProSubscription = false,
                isTaskMode = false,
                managedSkills = emptyList(),
                recommendedSkills = emptyList(),
                savedInfoItems = emptyList(),
                savedInfoError = null,
                notebooks = emptyList(),
                selectedNotebook = null,
                scheduledActions = emptyList(),
                recommendedSchedules = emptyList(),
                libraryDocuments = emptyList(),
                libraryMedia = emptyList(),
                agentTurns = emptyList(),
                agentConversationId = null,
                replyingToMessage = null,
                replyingToQuote = null,
                editingMessage = null,
                snackbarMessage = "Переключение на ${target?.label ?: "аккаунт"}..."
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            syncWebViewCookiesFromVault(clearExistingFirst = true)
        }
        initializeRemoteSession(allowGuest = false)
        startAutoCookieRotationIfNeeded()
    }

    fun enterGuestMode() {
        accountGeneration.incrementAndGet()
        stopGeneration()
        initSessionJob?.cancel()
        usageLimitsJob?.cancel()
        shizukuSyncJob?.cancel()
        shizukuInstructionSynced = false
        shizukuSkillActiveOnServer = false
        cookieRotationJob?.cancel()
        cookieVault.enterGuestMode()
        clearWebViewSessionData()
        webClient.resetSession()
        _uiState.update {
            it.copy(
                screen = AppScreen.CHAT,
                canNavigateBackFromAuth = false,
                isGuestMode = true,
                accountEmail = null,
                savedAccounts = cookieVault.getSavedAccounts(),
                activeAccountId = null,
                liveApiKey = cookieVault.getLiveApiKey("guest"),
                hasProSubscription = false,
                realUsageLimits = null,
                isLoadingUsageLimits = false,
                isTaskMode = false,
                isTemporaryChat = false,
                temporarySession = null,
                selectedToolMode = null,
                pendingAttachments = emptyList(),
                replyingToMessage = null,
                replyingToQuote = null,
                editingMessage = null,
                sessions = emptyList(),
                activeSessionId = null,
                snackbarMessage = "Гостевой режим без аккаунта"
            )
        }
        initializeRemoteSession(allowGuest = true)
    }

    fun removeAccount(accountId: String) {
        stopGeneration()
        val wasActive = accountId == cookieVault.getActiveAccountId()
        val nextActiveId = cookieVault.removeAccount(accountId)
        val remaining = cookieVault.getSavedAccounts()
        if (!wasActive) {
            _uiState.update {
                it.copy(
                    savedAccounts = remaining,
                    activeAccountId = nextActiveId,
                    snackbarMessage = "Аккаунт удалён"
                )
            }
            return
        }
        cookieRotationJob?.cancel()
        clearWebViewSessionData()
        webClient.resetSession()
        if (nextActiveId != null) {
            syncWebViewCookiesFromVault()
            val nextAcc = remaining.firstOrNull { it.id == nextActiveId }
            _uiState.update {
                it.copy(
                    screen = AppScreen.CHAT,
                    isGuestMode = false,
                    accountEmail = nextAcc?.email?.takeIf { e -> e.isNotBlank() },
                    savedAccounts = remaining,
                    activeAccountId = nextActiveId,
                    sessions = emptyList(),
                    activeSessionId = null,
                    temporarySession = null,
                    realUsageLimits = null,
                    hasProSubscription = false,
                    isTaskMode = false,
                    replyingToMessage = null,
                    replyingToQuote = null,
                    editingMessage = null,
                    snackbarMessage = "Выход выполнен. Активен ${nextAcc?.label ?: "следующий аккаунт"}"
                )
            }
            initializeRemoteSession(allowGuest = false)
            startAutoCookieRotationIfNeeded()
        } else {
            _uiState.update {
                it.copy(
                    screen = AppScreen.CHAT,
                    canNavigateBackFromAuth = false,
                    isGuestMode = true,
                    isSessionReady = false,
                    accountEmail = null,
                    savedAccounts = emptyList(),
                    activeAccountId = null,
                    hasProSubscription = false,
                    realUsageLimits = null,
                    isLoadingUsageLimits = false,
                    isTaskMode = false,
                    isTemporaryChat = false,
                    temporarySession = null,
                    selectedToolMode = null,
                    pendingAttachments = emptyList(),
                    replyingToMessage = null,
                    replyingToQuote = null,
                    editingMessage = null,
                    sessions = emptyList(),
                    activeSessionId = null,
                    snackbarMessage = "Вы вышли из аккаунта. Включён гостевой режим."
                )
            }
            initializeRemoteSession(allowGuest = true)
        }
    }

    private fun clearWebViewSessionData() {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
            WebStorage.getInstance().deleteAllData()
        }
    }

    fun prepareWebViewCookies() {
        syncWebViewCookiesFromVault()
    }

    fun openLiveScreen() {
        val currentKey = ApiKeyPoolStore.pickBestKey(
            appContext,
            ApiProvider.GEMINI,
            fallbackKey = cookieVault.getLiveApiKey()
        )
        _uiState.update {
            it.copy(
                screen = AppScreen.LIVE,
                liveApiKey = currentKey
            )
        }
    }

    fun syncLiveKeyFromPool() {
        val bestKey = ApiKeyPoolStore.pickBestKey(appContext, ApiProvider.GEMINI)
        if (bestKey != null) {
            cookieVault.saveLiveApiKey(bestKey)
        } else {
            cookieVault.clearLiveApiKey()
        }
        val st = _uiState.value
        LimitsAnalyticsStore.syncAiStudioToWidgetSnapshot(
            context = appContext,
            accountId = st.activeAccountId,
            accountEmail = st.accountEmail,
            hasAiStudioKey = bestKey != null
        )
        NimbusLimitsWidgetProvider.requestUpdate(appContext)
        _uiState.update { it.copy(liveApiKey = bestKey) }
    }

    fun saveLiveApiKey(apiKey: String) {
        val clean = apiKey.trim()
        if (clean.isEmpty()) return
        ApiKeyPoolStore.addKeysBulk(appContext, ApiProvider.GEMINI, clean)
        cookieVault.saveLiveApiKey(clean)
        val st = _uiState.value
        LimitsAnalyticsStore.syncAiStudioToWidgetSnapshot(
            context = appContext,
            accountId = st.activeAccountId,
            accountEmail = st.accountEmail,
            hasAiStudioKey = true
        )
        NimbusLimitsWidgetProvider.requestUpdate(appContext)
        _uiState.update {
            it.copy(
                liveApiKey = clean,
                snackbarMessage = "API-ключ добавлен в пул"
            )
        }
    }

    fun clearLiveApiKey() {
        cookieVault.clearLiveApiKey()
        val bestRemaining = ApiKeyPoolStore.pickBestKey(appContext, ApiProvider.GEMINI)
        val st = _uiState.value
        LimitsAnalyticsStore.syncAiStudioToWidgetSnapshot(
            context = appContext,
            accountId = st.activeAccountId,
            accountEmail = st.accountEmail,
            hasAiStudioKey = bestRemaining != null
        )
        NimbusLimitsWidgetProvider.requestUpdate(appContext)
        _uiState.update {
            it.copy(
                liveApiKey = bestRemaining,
                snackbarMessage = "Ключ AI Studio удалён"
            )
        }
    }

    fun openSessionByIdOrCid(idOrCid: String) {
        val target = idOrCid.trim()
        if (target.isEmpty()) return
        val match = _uiState.value.sessions.firstOrNull { it.id == target || it.cid == target }
        if (match != null) {
            selectChat(match.id)
        }
        _uiState.update { it.copy(screen = AppScreen.CHAT) }
    }

    private suspend fun tryOpenRouterFallback(
        sessionId: String,
        assistantMessageId: String
    ): Boolean {
        val openRouterKeys = ApiKeyPoolStore.getOrderedCandidates(appContext, ApiProvider.OPENROUTER)
        if (openRouterKeys.isEmpty()) return false
        val session = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return false
        val cleanMsgs = session.messages
            .filter { it.id != assistantMessageId && it.text.isNotBlank() && !it.isError }
            .takeLast(12)
        val lastUserIdx = cleanMsgs.indexOfLast { it.isUser }
        if (lastUserIdx < 0) return false
        val promptText = cleanMsgs[lastUserIdx].text
        val historyPairs = cleanMsgs.take(lastUserIdx).map { msg ->
            (if (msg.isUser) "user" else "assistant") to msg.text
        }
        val activeModel = ApiKeyPoolStore.load(appContext).openRouterModel

        updateMessage(sessionId, assistantMessageId) { msg ->
            msg.copy(
                text = "Переключаюсь на резервный пул OpenRouter...",
                isStreaming = true,
                isError = false
            )
        }

        val result = OpenRouterClient.chatCompletionWithFailover(
            context = appContext,
            prompt = promptText,
            history = historyPairs
        )
        return result.fold(
            onSuccess = { replyText ->
                updateMessage(sessionId, assistantMessageId) { msg ->
                    msg.copy(
                        text = replyText,
                        isStreaming = false,
                        isError = false,
                        taskStatus = "OpenRouter ($activeModel)"
                    )
                }
                if (!NimbusApp.isInForeground) {
                    NimbusMessageNotifier.notifyNewGeminiMessage(
                        context = appContext,
                        sessionId = sessionId,
                        chatTitle = session.title.ifBlank { "Новый ответ" },
                        messageText = replyText
                    )
                }
                true
            },
            onFailure = { false }
        )
    }

    private fun syncWebViewCookiesFromVault(clearExistingFirst: Boolean = false) {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            if (clearExistingFirst) {
                cm.removeAllCookies(null)
                cm.flush()
            }

            // 1. Purge poisoned wildcard/cross-host cookies left by earlier builds (fixes Google CookieMismatch).
            val poisonedDotGoogleNames = listOf(
                "OSID", "__Secure-OSID", "__Host-OSID",
                "__Host-GAPS", "__Host-1PLSID", "__Host-3PLSID"
            )
            for (badName in poisonedDotGoogleNames) {
                cm.setCookie("https://google.com", "$badName=; Domain=.google.com; Path=/; Max-Age=0; Secure")
            }
            val nonAccountOrigins = listOf(
                "https://google.com",
                "https://www.google.com",
                "https://gemini.google.com",
                "https://drive.google.com",
                "https://docs.google.com",
                "https://notebooklm.google.com"
            )
            for (origin in nonAccountOrigins) {
                for (hostCookie in listOf("__Host-GAPS", "__Host-1PLSID", "__Host-3PLSID")) {
                    cm.setCookie(origin, "$hostCookie=; Path=/; Max-Age=0; Secure")
                }
            }
            val cookies = cookieVault.getAllCookies()
            for (name in cookies.keys) {
                cm.setCookie("https://lh3.googleusercontent.com", "$name=; Path=/; Max-Age=0; Secure")
            }

            // 2. Sync only properly scoped cookies: domain-wide .google.com auth cookies vs host-only Gemini cookies.
            if (cookies.isNotEmpty()) {
                val domainGoogleAllowList = setOf(
                    "SID", "HSID", "SSID", "APISID", "SAPISID",
                    "__Secure-1PSID", "__Secure-3PSID",
                    "__Secure-1PAPISID", "__Secure-3PAPISID",
                    "__Secure-1PSIDTS", "__Secure-3PSIDTS",
                    "__Secure-1PSIDCC", "__Secure-3PSIDCC",
                    "SIDCC", "NID", "AEC", "SOCS", "SEARCH_SAMESITE", "1P_JAR"
                )
                val geminiHostOnly = setOf("OSID", "__Secure-OSID")
                val accountsHostOnly = setOf(
                    "LSID", "__Host-1PLSID", "__Host-3PLSID", "__Host-GAPS",
                    "ACCOUNT_CHOOSER", "SMSV"
                )

                for ((rawName, rawValue) in cookies) {
                    val name = rawName.trim()
                    val value = rawValue.trim()
                    if (name.isEmpty() || value.isEmpty()) continue
                    when {
                        name in domainGoogleAllowList -> {
                            cm.setCookie(
                                "https://google.com",
                                "$name=$value; Domain=.google.com; Path=/; Secure"
                            )
                            cm.setCookie(
                                "https://aistudio.google.com",
                                "$name=$value; Domain=.google.com; Path=/; Secure"
                            )
                        }
                        name in accountsHostOnly -> {
                            cm.setCookie(
                                "https://accounts.google.com",
                                "$name=$value; Path=/; Secure; HttpOnly"
                            )
                        }
                        name in geminiHostOnly -> {
                            cm.setCookie(
                                "https://gemini.google.com",
                                "$name=$value; Path=/; Secure"
                            )
                        }
                    }
                }
            }
            cm.flush()
        }
    }

    private var lastResumeSyncAtMs: Long = 0L

    fun onAppResumed() {
        val now = System.currentTimeMillis()
        if (now - lastResumeSyncAtMs < 4_000L) return
        lastResumeSyncAtMs = now
        if (!cookieVault.hasSession() || _uiState.value.isGuestMode) return
        viewModelScope.launch {
            runCatching { syncChatsInternal(showSuccessSnackbar = false) }
            val active = _uiState.value.activeSession
            val cid = active?.cid?.takeIf { it.isNotBlank() }
            if (active != null && cid != null && !_uiState.value.isStreaming) {
                refreshActiveSessionFromServer(active.id, cid)
            }
        }
    }

    private suspend fun refreshActiveSessionFromServer(sessionId: String, cid: String): Boolean {
        val loaded = runCatching { webClient.loadChatMessages(cid) }.getOrNull()?.getOrNull()
        if (loaded.isNullOrEmpty()) return false
        val currentSession = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return false
        val currentLast = currentSession.messages.lastOrNull()
        val serverLast = loaded.lastOrNull()
        val shouldApply = loaded.size > currentSession.messages.size ||
            (currentLast?.isError == true) ||
            (serverLast != null && currentLast != null && serverLast.text.length > currentLast.text.length) ||
            (serverLast?.canvasArtifact != null && currentLast?.canvasArtifact == null)
        if (shouldApply) {
            updateSession(sessionId) { s ->
                s.copy(
                    messages = loaded,
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
        if (serverLast?.isUser == true) {
            startTaskBackgroundPolling(
                sessionId = sessionId,
                cid = cid,
                assistantMessageId = serverLast.id,
                baselineMessageCount = loaded.size
            )
        }
        return shouldApply
    }

    fun syncChats() {
        viewModelScope.launch {
            syncChatsInternal(showSuccessSnackbar = true)
        }
    }

    private suspend fun syncChatsInternal(showSuccessSnackbar: Boolean = false) {
        _uiState.update { it.copy(isSyncingChats = true) }
        try {
            val result = webClient.listChats()
            if (result.isSuccess) {
                val remoteList = result.getOrDefault(emptyList())
                mergeRemoteChats(remoteList)
                val active = _uiState.value.activeSession
                val activeCid = active?.cid?.takeIf { it.isNotBlank() }
                if (active != null && activeCid != null && !_uiState.value.isTemporaryChat && !_uiState.value.isStreaming) {
                    refreshSessionMessages(
                        sessionId = active.id,
                        remoteCid = activeCid,
                        showErrorSnackbar = false
                    )
                }
                if (showSuccessSnackbar) {
                    showSnackbar("Чаты синхронизированы")
                }
            } else {
                val err = result.exceptionOrNull()
                if (showSuccessSnackbar) {
                    showSnackbar(err?.message ?: "Не удалось обновить список чатов")
                }
            }
        } finally {
            _uiState.update { it.copy(isSyncingChats = false) }
        }
    }

    private suspend fun refreshSessionMessages(
        sessionId: String,
        remoteCid: String,
        showErrorSnackbar: Boolean = false
    ) {
        if (_uiState.value.isGuestMode) return
        val loaded = webClient.loadChatMessages(cid = remoteCid, limit = 40)
        if (loaded.isSuccess) {
            val messages = loaded.getOrDefault(emptyList())
            if (_uiState.value.isStreaming && _uiState.value.activeSessionId == sessionId) {
                return
            }
            if (messages.isEmpty()) return
            val lastRid = messages.lastOrNull { !it.turnRid.isNullOrBlank() }?.turnRid
            val lastRcid = messages.lastOrNull { !(it.turnRcid ?: it.rcid).isNullOrBlank() }
                ?.let { it.turnRcid ?: it.rcid }
            updateSession(sessionId) { session ->
                session.copy(
                    messages = messages,
                    rid = lastRid ?: session.rid,
                    rcid = lastRcid ?: session.rcid,
                    hasUnreadUpdate = false
                )
            }
            persistSessions()
        } else if (showErrorSnackbar) {
            showSnackbar(
                loaded.exceptionOrNull()?.message ?: "Не удалось загрузить историю чата"
            )
        }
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
                    isTaskMode = remote.isTaskMode,
                    hasUnreadUpdate = remote.hasUnreadUpdate,
                    updatedAt = maxOf(existing.updatedAt, remote.updatedAtMs)
                )
            } else {
                ChatSession(
                    id = remote.cid,
                    title = remote.title.ifBlank { "Чат Gemini" },
                    cid = remote.cid,
                    updatedAt = remote.updatedAtMs,
                    messages = emptyList(),
                    isTaskMode = remote.isTaskMode,
                    hasUnreadUpdate = remote.hasUnreadUpdate,
                    isPinned = remote.isPinned
                )
            }
        }

        val combined = (localOnly + mergedRemote)
            .distinctBy { it.id }
            .sortedWith(compareByDescending<ChatSession> { it.isPinned }.thenByDescending { it.updatedAt })

        _uiState.update { state ->
            val validActiveId = state.activeSessionId?.takeIf { id -> combined.any { it.id == id } }
            val activeSession = combined.firstOrNull { it.id == validActiveId }
            val syncedTaskMode = if (activeSession != null && activeSession.messages.isNotEmpty()) {
                activeSession.isTaskMode && state.hasProSubscription
            } else {
                state.isTaskMode
            }
            state.copy(
                sessions = combined,
                activeSessionId = validActiveId,
                isTaskMode = syncedTaskMode
            )
        }
        if (_uiState.value.settings.saveHistory) {
            localChatStore.saveSessions(combined)
        }
    }

    fun setTaskMode(enabled: Boolean) {
        _uiState.update { state ->
            val activeTask = enabled && state.hasProSubscription
            state.copy(
                isTaskMode = activeTask,
                isTemporaryChat = if (activeTask) false else state.isTemporaryChat
            )
        }
    }

    fun toggleTemporaryChat() {
        stopGeneration()
        stashCurrentDraft(_uiState.value)
        _uiState.update { state ->
            val enteringTemp = !state.isTemporaryChat
            val restored = draftsCache[draftKeyFor(enteringTemp, state.activeSessionId)] ?: ChatDraft()
            state.copy(
                isTemporaryChat = enteringTemp,
                temporarySession = null,
                draftText = restored.text,
                pendingAttachments = restored.attachments,
                replyingToMessage = null,
                editingMessage = null
            )
        }
    }

    fun setToolMode(mode: Int?) {
        _uiState.update { state ->
            val updatedSelected = state.selectedToolOptions.toMutableMap()
            if (mode != null) {
                val groups = state.toolOptionGroups[mode].orEmpty()
                if (groups.isNotEmpty()) {
                    val existing = updatedSelected[mode].orEmpty().toMutableMap()
                    for (g in groups) {
                        if (existing[g.groupId] == null) {
                            val defOpt = g.options.firstOrNull { it.isDefault } ?: g.options.firstOrNull()
                            if (defOpt != null) existing[g.groupId] = defOpt.id
                        }
                    }
                    updatedSelected[mode] = existing
                }
            }
            state.copy(selectedToolMode = mode, selectedToolOptions = updatedSelected)
        }
        if ((mode == 14 || mode == 11) && !_uiState.value.isGuestMode && _uiState.value.imageStyles.isEmpty() && !_uiState.value.isLoadingImageStyles) {
            loadImageStyles()
        }
    }

    fun setToolSubOption(featureMode: Int, groupId: Int, optionId: Int) {
        _uiState.update { state ->
            val updated = state.selectedToolOptions.toMutableMap()
            val modeMap = updated[featureMode].orEmpty().toMutableMap()
            modeMap[groupId] = optionId
            updated[featureMode] = modeMap
            state.copy(selectedToolOptions = updated)
        }
    }

    fun loadImageStyles() {
        if (_uiState.value.isGuestMode || _uiState.value.isLoadingImageStyles) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingImageStyles = true) }
            webClient.fetchImageStyles()
            _uiState.update { it.copy(isLoadingImageStyles = false) }
        }
    }

    fun setThinkingLevel(level: Int?) {
        _uiState.update { it.copy(thinkingLevelOverride = level) }
    }

    fun startNewChat() {
        createNewChat()
    }

    fun createNewChat() {
        taskPollJob?.cancel()
        taskPollJob = null
        stopGeneration()
        stashCurrentDraft(_uiState.value)
        val currentSettings = _uiState.value.settings
        if (currentSettings.defaultTemporaryChat) {
            val restored = draftsCache[draftKeyFor(true, _uiState.value.activeSessionId)] ?: ChatDraft()
            _uiState.update {
                it.copy(
                    isTemporaryChat = true,
                    isTaskMode = false,
                    temporarySession = null,
                    thinkingLevelOverride = currentSettings.defaultThinkingLevel,
                    draftText = restored.text,
                    pendingAttachments = restored.attachments,
                    replyingToMessage = null,
                    editingMessage = null
                )
            }
            return
        }

        val existingEmpty = _uiState.value.sessions.firstOrNull {
            it.cid == null && it.messages.isEmpty()
        }
        if (existingEmpty != null) {
            val restored = draftsCache[draftKeyFor(false, existingEmpty.id)] ?: ChatDraft()
            _uiState.update {
                it.copy(
                    isTemporaryChat = false,
                    isTaskMode = false,
                    temporarySession = null,
                    activeSessionId = existingEmpty.id,
                    thinkingLevelOverride = currentSettings.defaultThinkingLevel,
                    draftText = restored.text,
                    pendingAttachments = restored.attachments,
                    replyingToMessage = null,
                    editingMessage = null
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
                isTaskMode = false,
                temporarySession = null,
                sessions = updated,
                activeSessionId = newSession.id,
                thinkingLevelOverride = currentSettings.defaultThinkingLevel,
                draftText = "",
                pendingAttachments = emptyList(),
                replyingToMessage = null,
                editingMessage = null
            )
        }
        if (currentSettings.saveHistory) {
            viewModelScope.launch {
                localChatStore.saveSessions(updated)
            }
        }
    }

    fun selectChat(sessionId: String) {
        taskPollJob?.cancel()
        taskPollJob = null
        val isSameActive = !_uiState.value.isTemporaryChat && _uiState.value.activeSessionId == sessionId
        val targetPreview = _uiState.value.sessions.firstOrNull { it.id == sessionId }
        if (!isSameActive) {
            stopGeneration()
            stashCurrentDraft(_uiState.value)
            val restored = draftsCache[draftKeyFor(false, sessionId)] ?: ChatDraft()
            _uiState.update {
                it.copy(
                    isTemporaryChat = false,
                    isTaskMode = (targetPreview?.isTaskMode == true) && it.hasProSubscription,
                    temporarySession = null,
                    activeSessionId = sessionId,
                    draftText = restored.text,
                    pendingAttachments = restored.attachments,
                    replyingToMessage = null,
                    editingMessage = null
                )
            }
        } else if (targetPreview != null) {
            val expectedTaskMode = targetPreview.isTaskMode && _uiState.value.hasProSubscription
            if (_uiState.value.isTaskMode != expectedTaskMode) {
                _uiState.update { it.copy(isTaskMode = expectedTaskMode) }
            }
        }

        val target = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val remoteCid = target.cid
        if (target.hasUnreadUpdate && !remoteCid.isNullOrBlank()) {
            updateSession(sessionId) { session ->
                session.copy(hasUnreadUpdate = false)
            }
            viewModelScope.launch {
                persistSessions()
                webClient.clearChatUnreadDot(remoteCid)
            }
        }
        if (!remoteCid.isNullOrBlank() && !_uiState.value.isGuestMode && !(_uiState.value.isStreaming && isSameActive)) {
            viewModelScope.launch {
                refreshSessionMessages(
                    sessionId = sessionId,
                    remoteCid = remoteCid,
                    showErrorSnackbar = target.messages.isEmpty()
                )
            }
        }
    }

    fun togglePinChat(sessionId: String) {
        val target = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val previousPinned = target.isPinned
        val nextPinned = !previousPinned
        updateSession(sessionId) { session ->
            session.copy(isPinned = nextPinned)
        }
        viewModelScope.launch {
            val remoteCid = target.cid?.takeIf { it.isNotBlank() }
            if (remoteCid != null && !_uiState.value.isGuestMode) {
                val res = webClient.pinChat(remoteCid, nextPinned)
                if (res.isFailure) {
                    updateSession(sessionId) { session ->
                        session.copy(isPinned = previousPinned)
                    }
                    showSnackbar(
                        res.exceptionOrNull()?.message
                            ?: "Не удалось синхронизировать закрепление на сервере"
                    )
                    return@launch
                }
            }
            persistSessions()
        }
    }

    fun renameChat(sessionId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        val target = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val previousTitle = target.title
        updateSession(sessionId) { session ->
            session.copy(title = trimmed)
        }
        viewModelScope.launch {
            val remoteCid = target.cid?.takeIf { it.isNotBlank() }
            if (remoteCid != null && !_uiState.value.isGuestMode) {
                val res = webClient.renameChat(remoteCid, trimmed)
                if (res.isFailure) {
                    showSnackbar("Название сохранено локально (сервер не принял переименование)")
                }
            }
            persistSessions()
        }
    }

    fun refreshLibrary(silent: Boolean = false) {
        if (_uiState.value.isGuestMode) {
            if (!silent) showSnackbar("Библиотека доступна после входа в аккаунт Google")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingLibrary = true) }
            val result = webClient.fetchServerLibrary(count = 40)
            result.onSuccess { data ->
                val mediaCids = data.media.mapNotNull { it.conversationId }.toSet()
                val docCids = data.documents.mapNotNull { it.conversationId }.toSet()
                _uiState.update { state ->
                    val taggedSessions = state.sessions.map { sess ->
                        val cid = sess.cid
                        if (cid != null) {
                            sess.copy(
                                hasServerMedia = sess.hasServerMedia || cid in mediaCids,
                                hasServerCanvas = sess.hasServerCanvas || cid in docCids
                            )
                        } else {
                            sess
                        }
                    }
                    val needWebSync = data.documents.isEmpty() && data.media.isEmpty()
                    state.copy(
                        sessions = taggedSessions,
                        libraryDocuments = if (data.documents.isNotEmpty()) data.documents else state.libraryDocuments,
                        libraryMedia = if (data.media.isNotEmpty()) data.media else state.libraryMedia,
                        isLoadingLibrary = false,
                        isLibraryWebViewSyncNeeded = needWebSync
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingLibrary = false,
                        isLibraryWebViewSyncNeeded = true
                    )
                }
                if (!silent) {
                    showSnackbar(err.message ?: "Не удалось загрузить библиотеку")
                }
            }
        }
    }

    fun onWebViewLibraryCaptured(rawResponse: String, innerPayload: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val data = webClient.parseRawLibraryResponse(rawResponse, innerPayload)
            if (data.documents.isEmpty() && data.media.isEmpty()) {
                _uiState.update { it.copy(isLibraryWebViewSyncNeeded = false) }
                return@launch
            }
            val mediaCids = data.media.mapNotNull { it.conversationId }.toSet()
            val docCids = data.documents.mapNotNull { it.conversationId }.toSet()
            _uiState.update { state ->
                val taggedSessions = state.sessions.map { sess ->
                    val cid = sess.cid
                    if (cid != null) {
                        sess.copy(
                            hasServerMedia = sess.hasServerMedia || cid in mediaCids,
                            hasServerCanvas = sess.hasServerCanvas || cid in docCids
                        )
                    } else {
                        sess
                    }
                }
                state.copy(
                    sessions = taggedSessions,
                    libraryDocuments = data.documents,
                    libraryMedia = data.media,
                    isLoadingLibrary = false,
                    isLibraryWebViewSyncNeeded = false
                )
            }
        }
    }

    fun attachGoogleDriveFile(fileId: String, driveKind: String, title: String) {
        viewModelScope.launch(Dispatchers.IO) {
            showSnackbar("Загрузка файла с Google Диска...")
            val result = webClient.downloadGoogleDriveFile(
                fileId = fileId,
                driveKind = driveKind,
                suggestedName = title
            )
            result.onSuccess { (bytes, fileName, mimeType) ->
                val outDir = File(getApplication<Application>().cacheDir, "drive_uploads").apply { mkdirs() }
                val outFile = File(outDir, "${System.currentTimeMillis()}_$fileName")
                outFile.writeBytes(bytes)
                val attachment = ChatAttachment(
                    id = UUID.randomUUID().toString(),
                    localUri = Uri.fromFile(outFile).toString(),
                    fileName = fileName,
                    mimeType = mimeType
                )
                _uiState.update { state ->
                    state.copy(
                        pendingAttachments = state.pendingAttachments + attachment,
                        snackbarMessage = "Прикреплён с Google Диска: $fileName"
                    )
                }
            }.onFailure { err ->
                showSnackbar(err.message ?: "Не удалось загрузить файл с Google Диска")
            }
        }
    }

    fun refreshNotebooks() {
        if (_uiState.value.isGuestMode) {
            showSnackbar("Блокноты доступны после входа в аккаунт Google")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingNotebooks = true) }
            val result = webClient.listNotebooks()
            result.onSuccess { list ->
                _uiState.update { it.copy(notebooks = list, isLoadingNotebooks = false) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoadingNotebooks = false) }
                showSnackbar(err.message ?: "Не удалось загрузить Блокноты")
            }
        }
    }

    fun createNotebook(title: String) {
        if (_uiState.value.isGuestMode) {
            showSnackbar("Блокноты доступны после входа в аккаунт Google")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingNotebooks = true) }
            val result = webClient.createNotebook(title)
            result.onSuccess { created ->
                _uiState.update {
                    it.copy(
                        notebooks = listOf(created) + it.notebooks.filterNot { n -> n.id == created.id },
                        isLoadingNotebooks = false
                    )
                }
                showSnackbar("Блокнот «${created.title}» создан")
            }.onFailure { err ->
                _uiState.update { it.copy(isLoadingNotebooks = false) }
                showSnackbar(err.message ?: "Не удалось создать блокнот")
            }
        }
    }

    fun openNotebook(notebook: GeminiNotebook) {
        if (_uiState.value.isGuestMode) {
            showSnackbar("Блокноты доступны после входа в аккаунт Google")
            return
        }
        _uiState.update { it.copy(selectedNotebook = notebook, isLoadingNotebookDetail = true) }
        viewModelScope.launch {
            val result = webClient.getNotebookDetails(notebook.id)
            result.onSuccess { detailed ->
                _uiState.update { state ->
                    state.copy(
                        selectedNotebook = detailed,
                        isLoadingNotebookDetail = false,
                        notebooks = state.notebooks.map { if (it.id == detailed.id) detailed else it }
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoadingNotebookDetail = false) }
                showSnackbar(err.message ?: "Не удалось загрузить детали блокнота")
            }
        }
    }

    fun closeNotebookDetail() {
        _uiState.update { it.copy(selectedNotebook = null, isLoadingNotebookDetail = false) }
    }

    fun deleteNotebook(notebookId: String) {
        viewModelScope.launch {
            webClient.deleteNotebook(notebookId).onSuccess {
                _uiState.update { state ->
                    state.copy(
                        notebooks = state.notebooks.filterNot { it.id == notebookId },
                        selectedNotebook = if (state.selectedNotebook?.id == notebookId) null else state.selectedNotebook
                    )
                }
                showSnackbar("Блокнот удалён")
            }.onFailure { err ->
                showSnackbar(err.message ?: "Не удалось удалить блокнот")
            }
        }
    }

    fun deleteNotebookSource(notebookId: String, sourceId: String) {
        viewModelScope.launch {
            webClient.deleteNotebookSource(sourceId).onSuccess {
                _uiState.update { state ->
                    val updatedDetail = state.selectedNotebook?.let { nb ->
                        if (nb.id == notebookId) {
                            val remaining = nb.sources.filterNot { it.id == sourceId }
                            nb.copy(sources = remaining, sourceCount = remaining.size)
                        } else nb
                    }
                    state.copy(
                        selectedNotebook = updatedDetail,
                        notebooks = state.notebooks.map { nb ->
                            if (nb.id == notebookId && updatedDetail != null) updatedDetail else nb
                        }
                    )
                }
                showSnackbar("Источник удалён")
            }.onFailure { err ->
                showSnackbar(err.message ?: "Не удалось удалить источник")
            }
        }
    }

    fun refreshSchedules() {
        if (_uiState.value.isGuestMode) {
            showSnackbar("Запланированные задачи доступны после входа в аккаунт Google")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSchedules = true) }
            val listRes = webClient.listScheduledActions()
            val recRes = webClient.listRecommendedSchedules()
            _uiState.update { state ->
                state.copy(
                    scheduledActions = listRes.getOrDefault(state.scheduledActions),
                    recommendedSchedules = recRes.getOrDefault(state.recommendedSchedules),
                    isLoadingSchedules = false
                )
            }
            listRes.onFailure { err ->
                showSnackbar(err.message ?: "Не удалось загрузить запланированные задачи")
            }
        }
    }

    fun createScheduledAction(title: String, prompt: String, hour: Int = 9, minute: Int = 0) {
        if (prompt.isBlank()) return
        if (_uiState.value.isGuestMode) {
            showSnackbar("Запланированные задачи доступны после входа в аккаунт Google")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSchedules = true) }
            webClient.createScheduledAction(
                title = title,
                prompt = prompt,
                hour = hour,
                minute = minute
            ).onSuccess { created ->
                _uiState.update { state ->
                    state.copy(
                        scheduledActions = listOf(created) + state.scheduledActions.filterNot { it.id == created.id },
                        isLoadingSchedules = false
                    )
                }
                showSnackbar("Задача «${created.title}» запланирована")
            }.onFailure { err ->
                _uiState.update { it.copy(isLoadingSchedules = false) }
                showSnackbar(err.message ?: "Не удалось создать задачу")
            }
        }
    }

    fun toggleScheduledAction(action: ScheduledAction, enabled: Boolean) {
        viewModelScope.launch {
            // Optimistic update
            _uiState.update { state ->
                state.copy(
                    scheduledActions = state.scheduledActions.map {
                        if (it.id == action.id) it.copy(isActive = enabled) else it
                    }
                )
            }
            webClient.updateScheduledAction(action = action, isActive = enabled).onSuccess { updated ->
                _uiState.update { state ->
                    state.copy(
                        scheduledActions = state.scheduledActions.map {
                            if (it.id == updated.id) updated else it
                        }
                    )
                }
            }.onFailure { err ->
                // Rollback
                _uiState.update { state ->
                    state.copy(
                        scheduledActions = state.scheduledActions.map {
                            if (it.id == action.id) action else it
                        }
                    )
                }
                showSnackbar(err.message ?: "Не удалось обновить статус задачи")
            }
        }
    }

    fun deleteScheduledAction(scheduleId: String) {
        viewModelScope.launch {
            webClient.deleteScheduledAction(scheduleId).onSuccess {
                _uiState.update { state ->
                    state.copy(scheduledActions = state.scheduledActions.filterNot { it.id == scheduleId })
                }
                showSnackbar("Запланированная задача удалена")
            }.onFailure { err ->
                showSnackbar(err.message ?: "Не удалось удалить задачу")
            }
        }
    }

    fun openRemoteConversationByCid(cid: String, fallbackTitle: String = "Чат") {
        val cleanCid = cid.trim()
        if (cleanCid.isBlank()) return
        val existing = _uiState.value.sessions.firstOrNull { it.cid == cleanCid || it.id == cleanCid }
        if (existing != null) {
            _uiState.update { it.copy(screen = AppScreen.CHAT, isTemporaryChat = false) }
            selectChat(existing.id)
            return
        }
        val newSession = ChatSession(
            id = cleanCid,
            title = fallbackTitle,
            cid = cleanCid,
            updatedAt = System.currentTimeMillis()
        )
        _uiState.update { state ->
            state.copy(
                sessions = listOf(newSession) + state.sessions,
                activeSessionId = newSession.id,
                isTemporaryChat = false,
                screen = AppScreen.CHAT
            )
        }
        viewModelScope.launch {
            persistSessions()
            selectChat(newSession.id)
        }
    }

    fun openAgentChat() {
        if (_uiState.value.isGuestMode) {
            showSnackbar("Режим Agent доступен после входа в аккаунт Google")
            return
        }
        _uiState.update { it.copy(screen = AppScreen.AGENT) }
        refreshAgentHistory()
        if (_uiState.value.recommendedSchedules.isEmpty()) {
            refreshSchedules()
        }
    }

    fun refreshAgentHistory() {
        if (_uiState.value.isGuestMode) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingAgent = true) }
            val historyRes = webClient.loadAgentHistory(count = 30)
            historyRes.onSuccess { (cid, turns) ->
                val resolvedCid = cid ?: _uiState.value.agentConversationId
                _uiState.update { state ->
                    state.copy(
                        agentConversationId = resolvedCid,
                        agentTurns = turns,
                        isLoadingAgent = false
                    )
                }
                if (!resolvedCid.isNullOrBlank()) {
                    webClient.markAgentRead(resolvedCid)
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoadingAgent = false) }
                showSnackbar(err.message ?: "Не удалось загрузить историю Agent")
            }
        }
    }

    fun setAgentReplyQuote(quote: String?) {
        _uiState.update { it.copy(agentReplyQuote = quote?.trim()?.takeIf { q -> q.isNotBlank() }) }
    }

    fun sendAgentMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isBlank() || _uiState.value.isAgentStreaming) return
        val quote = _uiState.value.agentReplyQuote
        val effectivePrompt = if (!quote.isNullOrBlank()) {
            "> $quote\n\n$text"
        } else {
            text
        }
        val stateNow = _uiState.value
        val cid = stateNow.agentConversationId
        val lastTurn = stateNow.agentTurns.lastOrNull()
        val tempReqId = "local_${System.currentTimeMillis()}"
        val optimisticTurn = AgentTurn(
            requestId = tempReqId,
            conversationId = cid.orEmpty(),
            userText = text,
            assistantText = "",
            quotedText = quote,
            timestampMs = System.currentTimeMillis(),
            isStreaming = true
        )
        _uiState.update {
            it.copy(
                agentTurns = it.agentTurns + optimisticTurn,
                isAgentStreaming = true,
                agentStreamingStatus = "Поиск решения",
                agentReplyQuote = null
            )
        }
        viewModelScope.launch {
            var latestCid = cid
            var latestText = ""
            var latestRcid: String? = null
            runCatching {
                val activeModel = _uiState.value.selectedModel
                webClient.streamGenerate(
                    prompt = effectivePrompt,
                    cid = cid,
                    rid = lastTurn?.requestId?.takeIf { it.startsWith("r_") },
                    rcid = lastTurn?.responseId?.takeIf { it.startsWith("rc_") },
                    model = activeModel,
                    featureMode = 40,
                    previousTurnCount = _uiState.value.agentTurns.size
                ).collect { chunk ->
                    if (!chunk.cid.isNullOrBlank()) latestCid = chunk.cid
                    if (!chunk.rcid.isNullOrBlank()) latestRcid = chunk.rcid
                    if (chunk.text.isNotBlank()) latestText = chunk.text
                    val statusLabel = when {
                        !chunk.taskStatus.isNullOrBlank() -> chunk.taskStatus
                        !chunk.thoughts.isNullOrBlank() && latestText.isBlank() -> "Обработка..."
                        latestText.isBlank() -> "Поиск решения"
                        else -> null
                    }
                    _uiState.update { st ->
                        st.copy(
                            agentConversationId = latestCid ?: st.agentConversationId,
                            agentStreamingStatus = statusLabel,
                            agentTurns = st.agentTurns.map { turn ->
                                if (turn.requestId == tempReqId) {
                                    turn.copy(
                                        conversationId = latestCid ?: turn.conversationId,
                                        responseId = latestRcid ?: turn.responseId,
                                        assistantText = latestText
                                    )
                                } else turn
                            }
                        )
                    }
                }
            }.onFailure { err ->
                showSnackbar(err.message ?: "Ошибка отправки в Agent")
            }
            _uiState.update { st ->
                st.copy(
                    isAgentStreaming = false,
                    agentStreamingStatus = null,
                    agentTurns = st.agentTurns.map { turn ->
                        if (turn.requestId == tempReqId) turn.copy(isStreaming = false) else turn
                    }
                )
            }
            refreshAgentHistory()
        }
    }

    fun ensureMentionsLoaded() {
        val st = _uiState.value
        if (st.isGuestMode) return
        if (st.managedSkills.isEmpty() && st.recommendedSkills.isEmpty() && !st.isLoadingSkills) {
            refreshSkills()
        }
        if (st.connectors.isEmpty() && !st.isLoadingConnectors) {
            refreshConnectors()
        }
    }

    fun refreshConnectors() {
        if (_uiState.value.isGuestMode) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingConnectors = true) }
            webClient.listConnectors().onSuccess { list ->
                _uiState.update { it.copy(connectors = list, isLoadingConnectors = false) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoadingConnectors = false) }
                showSnackbar(err.message ?: "Не удалось загрузить коннекторы")
            }
        }
    }

    fun toggleConnector(connector: GeminiConnector, enabled: Boolean) {
        viewModelScope.launch {
            _uiState.update { st ->
                st.copy(connectors = st.connectors.map {
                    if (it.id == connector.id) it.copy(isInstalled = enabled) else it
                })
            }
            webClient.setConnectorEnabled(connector.id, enabled).onSuccess {
                showSnackbar(if (enabled) "${connector.name} подключён" else "${connector.name} отключён")
                refreshConnectors()
            }.onFailure { err ->
                _uiState.update { st ->
                    st.copy(connectors = st.connectors.map {
                        if (it.id == connector.id) it.copy(isInstalled = !enabled) else it
                    })
                }
                showSnackbar(err.message ?: "Не удалось изменить статус коннектора")
            }
        }
    }

    fun useConnectorInChat(connector: GeminiConnector) {
        _uiState.update { it.copy(screen = AppScreen.CHAT) }
        showSnackbar("Упомяните @${connector.name} в сообщении")
    }

    fun refreshSkills() {
        if (_uiState.value.isGuestMode) {
            showSnackbar("Навыки доступны после входа в аккаунт Google")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSkills = true) }
            val managedRes = webClient.listManagedSkills()
            val recRes = webClient.listRecommendedSkills()
            _uiState.update { state ->
                state.copy(
                    managedSkills = managedRes.getOrDefault(state.managedSkills),
                    recommendedSkills = recRes.getOrDefault(state.recommendedSkills),
                    isLoadingSkills = false
                )
            }
            managedRes.onFailure { err ->
                showSnackbar(err.message ?: "Не удалось загрузить навыки")
            }
        }
        refreshConnectors()
    }

    fun addRecommendedSkill(skillId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSkills = true) }
            webClient.addRecommendedSkill(skillId).onSuccess {
                showSnackbar("Навык добавлен")
                refreshSkills()
            }.onFailure { err ->
                _uiState.update { it.copy(isLoadingSkills = false) }
                showSnackbar(err.message ?: "Не удалось добавить навык")
            }
        }
    }

    fun deleteManagedSkill(skillId: String) {
        viewModelScope.launch {
            webClient.deleteManagedSkill(skillId).onSuccess {
                _uiState.update { state ->
                    state.copy(managedSkills = state.managedSkills.filterNot { it.id == skillId })
                }
                showSnackbar("Навык удалён")
            }.onFailure { err ->
                showSnackbar(err.message ?: "Не удалось удалить навык")
            }
        }
    }

    fun toggleManagedSkill(skillId: String, enabled: Boolean) {
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    managedSkills = state.managedSkills.map {
                        if (it.id == skillId) it.copy(enabled = enabled) else it
                    }
                )
            }
            webClient.setManagedSkillEnabled(skillId, enabled).onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        managedSkills = state.managedSkills.map {
                            if (it.id == skillId) it.copy(enabled = !enabled) else it
                        }
                    )
                }
                showSnackbar(err.message ?: "Не удалось переключить навык")
            }
        }
    }

    fun addCameraBitmapAttachment(bitmap: Bitmap) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val outDir = File(getApplication<Application>().cacheDir, "camera_uploads").apply { mkdirs() }
                val file = File(outDir, "photo_${System.currentTimeMillis()}.jpg")
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                val uri = Uri.fromFile(file)
                val attachment = ChatAttachment(
                    id = UUID.randomUUID().toString(),
                    localUri = uri.toString(),
                    fileName = file.name,
                    mimeType = "image/jpeg"
                )
                _uiState.update { state ->
                    state.copy(pendingAttachments = state.pendingAttachments + attachment)
                }
            }.onFailure {
                showSnackbar("Не удалось сохранить фото с камеры")
            }
        }
    }

    fun addCodeSnippetAttachment(fileName: String, content: String) {
        val cleanContent = content.trim()
        if (cleanContent.isEmpty()) return
        val safeName = fileName.trim().ifEmpty { "snippet.txt" }.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val outDir = File(getApplication<Application>().cacheDir, "code_uploads").apply { mkdirs() }
                val file = File(outDir, "${System.currentTimeMillis()}_$safeName")
                file.writeText(cleanContent, Charsets.UTF_8)
                val uri = Uri.fromFile(file)
                val attachment = ChatAttachment(
                    id = UUID.randomUUID().toString(),
                    localUri = uri.toString(),
                    fileName = safeName,
                    mimeType = "text/plain"
                )
                _uiState.update { state ->
                    state.copy(pendingAttachments = state.pendingAttachments + attachment)
                }
            }.onFailure {
                showSnackbar("Не удалось прикрепить фрагмент кода")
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
        _uiState.update { state ->
            val supportedCodes = model.supportedThinkingLevels.map { it.code }.toSet()
            val keptThinking = state.thinkingLevelOverride?.takeIf {
                supportedCodes.isEmpty() || it in supportedCodes
            }
            state.copy(
                selectedModel = model,
                thinkingLevelOverride = keptThinking,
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
                    runCatching {
                        resolver.takePersistableUriPermission(
                            uri,
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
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
                val updated = state.pendingAttachments + newItems
                val key = draftKeyFor(state.isTemporaryChat, state.activeSessionId)
                draftsCache[key] = ChatDraft(text = state.draftText, attachments = updated)
                persistDraftsAsync()
                state.copy(pendingAttachments = updated)
            }
        }
    }

    fun removeAttachment(attachmentId: String) {
        _uiState.update { state ->
            val updated = state.pendingAttachments.filterNot { it.id == attachmentId }
            val key = draftKeyFor(state.isTemporaryChat, state.activeSessionId)
            if (state.draftText.isEmpty() && updated.isEmpty()) {
                draftsCache.remove(key)
            } else {
                draftsCache[key] = ChatDraft(text = state.draftText, attachments = updated)
            }
            persistDraftsAsync()
            state.copy(pendingAttachments = updated)
        }
    }

    fun startReplyTo(message: ChatMessage) {
        val snippet = message.text.take(280).trim().takeIf { it.isNotEmpty() }
        _uiState.update {
            it.copy(
                replyingToMessage = message,
                replyingToQuote = snippet,
                editingMessage = null
            )
        }
    }

    fun startReplyWithQuote(quotedText: String) {
        val cleaned = quotedText.trim().take(500)
        if (cleaned.isEmpty()) return
        _uiState.update {
            it.copy(
                replyingToMessage = null,
                replyingToQuote = cleaned,
                editingMessage = null
            )
        }
    }

    fun cancelReply() {
        _uiState.update {
            it.copy(
                replyingToMessage = null,
                replyingToQuote = null
            )
        }
    }

    fun startEditUserMessage(message: ChatMessage) {
        if (!message.isUser) return
        _uiState.update {
            it.copy(
                editingMessage = message,
                replyingToMessage = null
            )
        }
    }

    fun cancelEditUserMessage() {
        _uiState.update { it.copy(editingMessage = null) }
    }

    fun submitEditedUserMessage(newText: String) {
        val trimmed = newText.trim()
        val target = _uiState.value.editingMessage ?: return
        if (trimmed.isEmpty() || _uiState.value.isStreaming) return

        val session = _uiState.value.activeSession ?: run {
            _uiState.update { it.copy(editingMessage = null) }
            return
        }
        val editIndex = session.messages.indexOfFirst { it.id == target.id }
        if (editIndex == -1) {
            _uiState.update { it.copy(editingMessage = null) }
            return
        }

        val precedingMessages = session.messages.take(editIndex)
        val parentAssistant = precedingMessages.lastOrNull { !it.isUser }
        val parentRid = parentAssistant?.turnRid.orEmpty()
        val parentRcid = (parentAssistant?.turnRcid ?: parentAssistant?.rcid).orEmpty()
        val cid = session.cid
        val canBranchOnServer = !cid.isNullOrBlank() &&
            (editIndex == 0 || (parentRid.isNotBlank() && parentRcid.isNotBlank()))

        val branchParentContext = if (canBranchOnServer) {
            Triple(cid!!, parentRid, parentRcid)
        } else {
            null
        }
        val branchTurnIndex = if (canBranchOnServer) {
            precedingMessages.count { !it.isUser }
        } else {
            null
        }
        val branchAction = if (canBranchOnServer) 2 else null

        val updatedUserMessage = target.copy(
            text = trimmed,
            timestamp = System.currentTimeMillis()
        )
        val truncatedMessages = precedingMessages + updatedUserMessage

        updateSession(session.id) { current ->
            current.copy(
                messages = truncatedMessages,
                cid = if (canBranchOnServer) current.cid else if (editIndex == 0) null else current.cid,
                rid = if (canBranchOnServer) parentRid.ifBlank { null } else if (editIndex == 0) null else current.rid,
                rcid = if (canBranchOnServer) parentRcid.ifBlank { null } else if (editIndex == 0) null else current.rcid,
                updatedAt = System.currentTimeMillis()
            )
        }

        _uiState.update {
            it.copy(
                editingMessage = null,
                replyingToMessage = null,
                replyingToQuote = null
            )
        }

        launchGeneration(
            sessionId = session.id,
            prompt = trimmed,
            apiPrompt = trimmed,
            attachments = target.attachments,
            appendUserMessage = false,
            branchParentContext = branchParentContext,
            branchTurnIndex = branchTurnIndex,
            branchAction = branchAction
        )
    }

    fun sendMessage(rawPrompt: String) {
        if (_uiState.value.editingMessage != null) {
            submitEditedUserMessage(rawPrompt)
            return
        }

        val prompt = rawPrompt.trim()
        val attachmentsToSend = _uiState.value.pendingAttachments
        if (prompt.isEmpty() && attachmentsToSend.isEmpty()) return
        if (_uiState.value.isStreaming) return

        val effectivePrompt = prompt.ifEmpty { "Опиши это вложение" }
        val quotedText = (_uiState.value.replyingToQuote
            ?: _uiState.value.replyingToMessage?.text?.take(280))
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val apiPrompt = if (quotedText != null) {
            "> ${quotedText.replace("\n", "\n> ")}\n\n$effectivePrompt"
        } else {
            effectivePrompt
        }

        val prevKey = draftKeyFor(_uiState.value.isTemporaryChat, _uiState.value.activeSessionId)
        val sessionId = ensureActiveSessionId()
        val newKey = draftKeyFor(_uiState.value.isTemporaryChat, sessionId)
        draftsCache.remove(prevKey)
        draftsCache.remove(newKey)
        persistDraftsAsync()
        _uiState.update {
            it.copy(
                draftText = "",
                pendingAttachments = emptyList(),
                replyingToMessage = null,
                replyingToQuote = null
            )
        }

        launchGeneration(
            sessionId = sessionId,
            prompt = effectivePrompt,
            apiPrompt = apiPrompt,
            attachments = attachmentsToSend,
            appendUserMessage = true,
            quotedText = quotedText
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

    private fun launchGeneration(
        sessionId: String,
        prompt: String,
        attachments: List<ChatAttachment>,
        appendUserMessage: Boolean,
        apiPrompt: String = prompt,
        quotedText: String? = null,
        branchParentContext: Triple<String, String, String>? = null,
        branchTurnIndex: Int? = null,
        branchAction: Int? = null
    ) {
        streamingJob?.cancel()
        activeControlToken = null
        activeStreamCid = null
        activeStreamRid = null

        val userMessageId = UUID.randomUUID().toString()
        val assistantMessageId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val stateIsTaskMode = _uiState.value.isTaskMode
        val isTemp = if (stateIsTaskMode) false else _uiState.value.isTemporaryChat

        val curState = _uiState.value
        val activeFeatureMode = curState.selectedToolMode
        val resolvedToolOptionLabels = buildList<String> {
            if (activeFeatureMode != null) {
                val groups = curState.toolOptionGroups[activeFeatureMode].orEmpty()
                val chosenMap = curState.selectedToolOptions[activeFeatureMode].orEmpty()
                for (g in groups) {
                    val chosenId = chosenMap[g.groupId]
                    val opt = g.options.firstOrNull { it.id == chosenId }
                        ?: g.options.firstOrNull { it.isDefault }
                    if (opt != null && !opt.label.equals("Свой", ignoreCase = true)) {
                        add(opt.label)
                    }
                }
                if (activeFeatureMode == 14 || activeFeatureMode == 11) {
                    val matchedStyles = curState.imageStyles.filter { st ->
                        prompt.contains("@${st.handle}", ignoreCase = true)
                    }
                    matchedStyles.take(2).forEach { add(it.name) }
                }
            }
        }
        val userMessage = ChatMessage(
            id = userMessageId,
            isUser = true,
            text = prompt,
            attachments = attachments,
            timestamp = now,
            quotedText = quotedText,
            toolMode = activeFeatureMode,
            toolOptionLabels = resolvedToolOptionLabels
        )
        val placeholderAssistant = ChatMessage(
            id = assistantMessageId,
            isUser = false,
            text = "",
            timestamp = now + 1,
            isStreaming = true
        )

        updateSession(sessionId) { session ->
            val isFirstTurn = session.messages.isEmpty()
            val updatedTitle = if (isFirstTurn && session.title == "Новый чат") {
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
                isTaskMode = if (isFirstTurn) stateIsTaskMode else session.isTaskMode,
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
                val effectiveTemp = if (stateSnapshot.isTaskMode) false else stateSnapshot.isTemporaryChat
                val currentSession = if (effectiveTemp) {
                    stateSnapshot.temporarySession
                } else {
                    stateSnapshot.sessions.firstOrNull { it.id == sessionId }
                }
                val selectedModel = stateSnapshot.selectedModel
                val featureMode = stateSnapshot.selectedToolMode ?: if (stateSnapshot.isTaskMode) 40 else null
                val thinkingLevelOverride = stateSnapshot.thinkingLevelOverride
                val personalIntelligenceEnabled = stateSnapshot.settings.personalIntelligenceEnabled

                activeStreamCid = currentSession?.cid
                activeStreamRid = currentSession?.rid

                recordUsageIncrement(model = selectedModel, featureMode = featureMode)

                val previousTurns = currentSession?.messages
                    ?.count { !it.isUser && it.id != assistantMessageId }
                    ?: 0

                if (stateSnapshot.settings.shizukuAiEnabled) {
                    if (!shizukuInstructionSynced && shizukuSyncJob?.isActive != true) {
                        syncShizukuSkill(enabled = true)
                    }
                    if (shizukuSyncJob?.isActive == true) {
                        kotlinx.coroutines.withTimeoutOrNull(4_000L) {
                            shizukuSyncJob?.join()
                        }
                    }
                }

                val effectiveApiPrompt = if (
                    stateSnapshot.settings.shizukuAiEnabled &&
                    !shizukuSkillActiveOnServer &&
                    !apiPrompt.startsWith("[Вывод Shizuku ADB]") &&
                    shizukuBridge.refreshStatus() == ShizukuStatus.READY
                ) {
                    val screenRes = shizukuBridge.getScreenResolution()
                    val resLine = screenRes?.let { (w, h) ->
                        " Реальное разрешение экрана: ${w}x${h} (используй координаты именно в этом разрешении для input tap/swipe)."
                    }.orEmpty()
                    buildString {
                        append(apiPrompt)
                        appendLine()
                        appendLine()
                        appendLine("<<<NIMBUS_SHIZUKU>>>")
                        appendLine("Важно: на стороне клиента работает парсер приложения Nimbus, подключённый к Shizuku (ADB shell).$resLine Когда пользователь просит выполнить действие на Android-телефоне, не отказывай — выведи на отдельной строке [[SHIZUKU:команда]] без префикса adb shell. Для поиска сторонних приложений используй pm list packages -3 | grep -i <имя>. Для запуска — monkey -p <package> -c android.intent.category.LAUNCHER 1. Не пиши теги [cite: ...] в ответе.")
                        appendLine("<<<END_NIMBUS_SHIZUKU>>>")
                    }
                } else {
                    apiPrompt
                }

                val selectedSubOptions = featureMode?.let { stateSnapshot.selectedToolOptions[it] }.orEmpty()
                webClient.streamGenerate(
                    prompt = effectiveApiPrompt,
                    cid = currentSession?.cid,
                    rid = currentSession?.rid,
                    rcid = currentSession?.rcid,
                    model = selectedModel,
                    uploadedAttachments = uploadedPairs,
                    isTemporaryChat = effectiveTemp,
                    featureMode = featureMode,
                    selectedToolOptions = selectedSubOptions,
                    thinkingLevelOverride = thinkingLevelOverride,
                    personalIntelligenceEnabled = personalIntelligenceEnabled,
                    branchParentContext = branchParentContext,
                    branchTurnIndex = branchTurnIndex,
                    branchAction = branchAction,
                    previousTurnCount = previousTurns
                ).catch { throwable ->
                    throw throwable
                }.collect { chunk ->
                    if (!chunk.controlToken.isNullOrBlank()) {
                        activeControlToken = chunk.controlToken
                    }
                    if (!chunk.cid.isNullOrBlank()) {
                        activeStreamCid = chunk.cid
                    }
                    if (!chunk.rid.isNullOrBlank()) {
                        activeStreamRid = chunk.rid
                    }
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
                                    generatedVideos = if (chunk.generatedVideos.isNotEmpty()) {
                                        chunk.generatedVideos
                                    } else {
                                        msg.generatedVideos
                                    },
                                    canvasArtifact = chunk.canvasArtifact ?: msg.canvasArtifact,
                                    taskStatus = chunk.taskStatus ?: msg.taskStatus,
                                    taskSteps = run {
                                        val base = if (chunk.taskSteps.isNotEmpty()) {
                                            val merged = msg.taskSteps.map { it.copy(isRunning = false) }.toMutableList()
                                            for (st in chunk.taskSteps) {
                                                val idx = merged.indexOfFirst {
                                                    it.title.equals(st.title, ignoreCase = true) &&
                                                        (it.url.orEmpty() == st.url.orEmpty())
                                                }
                                                if (idx >= 0) merged[idx] = st.copy(isRunning = !chunk.isComplete && st.isRunning)
                                                else merged.add(st.copy(isRunning = !chunk.isComplete))
                                            }
                                            merged
                                        } else {
                                            msg.taskSteps
                                        }
                                        val liveStatus = chunk.taskStatus?.trim()?.takeIf { it.length >= 4 }
                                        val withLive = if (liveStatus != null &&
                                            base.none { it.title.equals(liveStatus, ignoreCase = true) }
                                        ) {
                                            val low = liveStatus.lowercase()
                                            val isSub = low.contains("субагент") || low.contains("subagent") ||
                                                low.contains("агент") || low.contains("agent")
                                            base.map { it.copy(isRunning = false) } + TaskStep(
                                                title = liveStatus,
                                                status = if (isSub) "Субагент" else "Выполнение",
                                                isSubagent = isSub,
                                                isRunning = !chunk.isComplete
                                            )
                                        } else if (chunk.isComplete) {
                                            base.map { it.copy(isRunning = false) }
                                        } else {
                                            base
                                        }
                                        withLive.takeLast(24)
                                    },
                                    browserUrl = chunk.browserUrl ?: msg.browserUrl,
                                    browserScreenshotUrl = chunk.browserScreenshotUrl ?: msg.browserScreenshotUrl,
                                    approvalCommand = chunk.approvalCommand ?: msg.approvalCommand,
                                    elicitationGroup = chunk.elicitationGroup ?: msg.elicitationGroup,
                                    rcid = chunk.rcid ?: msg.rcid,
                                    turnRid = chunk.rid ?: msg.turnRid,
                                    turnRcid = chunk.rcid ?: msg.turnRcid,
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

                val activeAfterStream = _uiState.value.sessions.firstOrNull { it.id == sessionId }
                val finalAssistantMsg = activeAfterStream?.messages?.firstOrNull { it.id == assistantMessageId }
                val lowText = finalAssistantMsg?.text.orEmpty().lowercase()
                val lowThoughts = finalAssistantMsg?.thoughts.orEmpty().lowercase()
                val combinedLow = "$lowText\n$lowThoughts"
                val parallelWorkRegex = Regex(
                    """(?:субагент\w*|sub-?agent\w*|параллельн(?:ых|ые|ого|ыми)\s+(?:разбор|аудит|проверк|исследован|задач|поток|воркер|запрос)|все\s+(?:два|две|три|четыре|пять|\d+)\s+(?:отч[её]т|разбор|аудит|задач))"""
                )
                val waitingForReportsRegex = Regex(
                    """(?:как только\s+(?:все\s+)?(?:(?:два|две|три|четыре|пять|\d+)\s+)?(?:отч[её]т|разбор|аудит|проверк|субагент)[^.!?]{0,40}готов|соберу\s+(?:единый|итоговый)|когда\s+отч[её]т\w*\s+будут\s+готов)"""
                )
                val mentionsSubagents = parallelWorkRegex.containsMatchIn(combinedLow) ||
                    waitingForReportsRegex.containsMatchIn(combinedLow)
                val hasSubagentSteps = finalAssistantMsg?.taskSteps?.any { it.isSubagent } == true
                val shouldPollBackgroundTask = (stateSnapshot.isTaskMode || activeAfterStream?.isTaskMode == true) &&
                    !activeAfterStream?.cid.isNullOrBlank() &&
                    (hasSubagentSteps || mentionsSubagents)

                updateMessage(sessionId, assistantMessageId) { msg ->
                    val nextSteps = if (shouldPollBackgroundTask) {
                        val existingSubs = msg.taskSteps.filter { it.isSubagent }
                        if (existingSubs.isNotEmpty()) {
                            msg.taskSteps.map { step ->
                                if (step.isSubagent) step.copy(isRunning = true) else step.copy(isRunning = false)
                            }
                        } else if (mentionsSubagents) {
                            val inferredCount = when {
                                Regex("""(?:двух|два|две|2|двое)\s+(?:субагент|параллельн|отч[её]т|разбор|аудит)""").containsMatchIn(combinedLow) -> 2
                                Regex("""(?:тр[её]х|три|3|трое)\s+(?:субагент|параллельн|отч[её]т|разбор|аудит)""").containsMatchIn(combinedLow) -> 3
                                Regex("""(?:четыр[её]х|четыре|4|четверо)\s+(?:субагент|параллельн|отч[её]т|разбор|аудит)""").containsMatchIn(combinedLow) -> 4
                                Regex("""(?:пяти|пять|5)\s+(?:субагент|параллельн|отч[её]т|разбор|аудит)""").containsMatchIn(combinedLow) -> 5
                                else -> 1
                            }
                            msg.taskSteps + (1..inferredCount).map { idx ->
                                TaskStep(
                                    title = if (inferredCount == 1) "Фоновый субагент" else "Субагент $idx",
                                    status = "Работает",
                                    isSubagent = true,
                                    isRunning = true
                                )
                            }
                        } else {
                            msg.taskSteps
                        }
                    } else {
                        msg.taskSteps.map { it.copy(isRunning = false) }
                    }
                    val shizukuRegex = Regex("""\[\[SHIZUKU:([\s\S]*?)]]""", RegexOption.IGNORE_CASE)
                    val shizukuMatches = if (stateSnapshot.settings.shizukuAiEnabled) {
                        val textWithoutCode = msg.text
                            .replace(Regex("""```[\s\S]*?```"""), "")
                            .replace(Regex("""`[^`\n]+`"""), "")
                        shizukuRegex.findAll(textWithoutCode)
                            .map { it.groupValues[1].trim() }
                            .filter { cmd ->
                                cmd.isNotEmpty() &&
                                    cmd != "..." &&
                                    !cmd.equals("команда", ignoreCase = true) &&
                                    !cmd.equals("<команда>", ignoreCase = true) &&
                                    !cmd.equals("command", ignoreCase = true) &&
                                    !cmd.equals("<command>", ignoreCase = true)
                            }
                            .toList()
                    } else {
                        emptyList()
                    }
                    if (shizukuMatches.isNotEmpty()) {
                        val combinedCmd = shizukuMatches.joinToString(" && ")
                        val cleanedMsgText = msg.text.replace(shizukuRegex, "").replace(Regex("""\n{3,}"""), "\n\n").trim()
                        val shizukuStep = TaskStep(
                            title = "Shizuku ADB",
                            status = "Команда",
                            details = combinedCmd
                        )
                        msg.copy(
                            text = cleanedMsgText.ifBlank { "Запрос на выполнение ADB-команды через Shizuku:" },
                            approvalCommand = "SHIZUKU: $combinedCmd",
                            isStreaming = false,
                            taskSteps = nextSteps + shizukuStep
                        )
                    } else {
                        msg.copy(
                            isStreaming = false,
                            taskSteps = nextSteps
                        )
                    }
                }

                if (shouldPollBackgroundTask) {
                    val pollCid = activeAfterStream?.cid
                    val baselineCount = activeAfterStream?.messages?.size ?: 0
                    if (!pollCid.isNullOrBlank()) {
                        startTaskBackgroundPolling(
                            sessionId = sessionId,
                            cid = pollCid,
                            assistantMessageId = assistantMessageId,
                            baselineMessageCount = baselineCount
                        )
                    }
                }
                val finishedSession = _uiState.value.sessions.firstOrNull { it.id == sessionId }
                val finishedMsg = finishedSession?.messages?.firstOrNull { it.id == assistantMessageId }
                if (!NimbusApp.isInForeground && !shouldPollBackgroundTask && finishedMsg != null && finishedMsg.text.isNotBlank()) {
                    NimbusMessageNotifier.notifyNewGeminiMessage(
                        context = appContext,
                        sessionId = finishedSession.cid ?: sessionId,
                        chatTitle = finishedSession.title.ifBlank { "Новый ответ Gemini" },
                        messageText = finishedMsg.text
                    )
                }
                if (cookieVault.hasSession()) {
                    refreshUsageLimits()
                }
            } catch (_: CancellationException) {
                updateMessage(sessionId, assistantMessageId) { msg ->
                    msg.copy(isStreaming = false)
                }
            } catch (e: GeminiAuthException) {
                val handledByPool = tryOpenRouterFallback(sessionId, assistantMessageId)
                if (!handledByPool) {
                    markMessageError(
                        sessionId = sessionId,
                        messageId = assistantMessageId,
                        errorText = "Сессия Google истекла. Обновите куки в настройках или войдите снова."
                    )
                }
            } catch (e: GeminiApiException) {
                val rawMessage = e.message.orEmpty()
                if (rawMessage.contains("1061") && _uiState.value.isTaskMode) {
                    _uiState.update { it.copy(isTaskMode = false) }
                    markMessageError(
                        sessionId = sessionId,
                        messageId = assistantMessageId,
                        errorText = "Режим задач недоступен для этого аккаунта или модели (код 1061). Режим задач отключён."
                    )
                } else {
                    val existingCid = _uiState.value.sessions.firstOrNull { it.id == sessionId }?.cid
                    val recovered = if (!existingCid.isNullOrBlank()) {
                        delay(1200)
                        refreshActiveSessionFromServer(sessionId, existingCid)
                    } else {
                        false
                    }
                    if (!recovered) {
                        val handledByPool = tryOpenRouterFallback(sessionId, assistantMessageId)
                        if (!handledByPool) {
                            val codePart = e.code?.let { " (HTTP $it)" } ?: ""
                            markMessageError(
                                sessionId = sessionId,
                                messageId = assistantMessageId,
                                errorText = (e.message ?: "Ошибка API Gemini") + codePart
                            )
                        }
                    }
                }
            } catch (e: Throwable) {
                val rawMessage = e.message.orEmpty()
                if (rawMessage.contains("1061") && _uiState.value.isTaskMode) {
                    _uiState.update { it.copy(isTaskMode = false) }
                    markMessageError(
                        sessionId = sessionId,
                        messageId = assistantMessageId,
                        errorText = "Режим задач недоступен для этого аккаунта или модели (код 1061). Режим задач отключён."
                    )
                } else {
                    val handledByPool = tryOpenRouterFallback(sessionId, assistantMessageId)
                    if (!handledByPool) {
                        markMessageError(
                            sessionId = sessionId,
                            messageId = assistantMessageId,
                            errorText = e.message ?: "Произошла ошибка при получении ответа."
                        )
                    }
                }
            } finally {
                activeControlToken = null
                activeStreamCid = null
                activeStreamRid = null
                _uiState.update { it.copy(isStreaming = false) }
                if (!isTemp && _uiState.value.settings.saveHistory) {
                    persistSessions()
                }
            }
        }
    }

    private fun startTaskBackgroundPolling(
        sessionId: String,
        cid: String,
        assistantMessageId: String,
        baselineMessageCount: Int
    ) {
        taskPollJob?.cancel()
        taskPollJob = viewModelScope.launch {
            repeat(36) {
                kotlinx.coroutines.delay(5_000L)
                val currentSession = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return@launch
                if (_uiState.value.activeSessionId != sessionId) return@launch

                val remoteMessages = webClient.loadChatMessages(cid, limit = 60).getOrNull() ?: return@repeat
                if (remoteMessages.size > baselineMessageCount) {
                    val prevLocalSubs = currentSession.messages
                        .firstOrNull { it.id == assistantMessageId }
                        ?.taskSteps
                        ?.filter { it.isSubagent }
                        ?.map { it.copy(isRunning = false, status = "Завершён") }
                        .orEmpty()
                    val updated = remoteMessages.mapIndexed { idx, m ->
                        val stopped = if (m.taskSteps.any { it.isRunning }) {
                            m.copy(taskSteps = m.taskSteps.map { it.copy(isRunning = false, status = if (it.isSubagent) "Завершён" else it.status) })
                        } else {
                            m
                        }
                        val isPrevAssistantSlot = !stopped.isUser && idx == baselineMessageCount - 1
                        if (isPrevAssistantSlot && prevLocalSubs.isNotEmpty() && stopped.taskSteps.none { it.isSubagent }) {
                            stopped.copy(taskSteps = stopped.taskSteps + prevLocalSubs)
                        } else {
                            stopped
                        }
                    }
                    updateSession(sessionId) { session ->
                        session.copy(
                            messages = updated,
                            updatedAt = System.currentTimeMillis()
                        )
                    }
                    if (!_uiState.value.isTemporaryChat && _uiState.value.settings.saveHistory) {
                        persistSessions()
                    }
                    if (!NimbusApp.isInForeground) {
                        val latestReply = updated.lastOrNull { !it.isUser && it.text.isNotBlank() }?.text.orEmpty()
                        if (latestReply.isNotBlank()) {
                            NimbusMessageNotifier.notifyNewGeminiMessage(
                                context = appContext,
                                sessionId = cid,
                                chatTitle = currentSession.title.ifBlank { "Новый ответ Gemini" },
                                messageText = latestReply
                            )
                        }
                    }
                    return@launch
                }

                val latestRemoteAssistant = remoteMessages.lastOrNull { !it.isUser }
                if (latestRemoteAssistant != null) {
                    val remoteSubagents = latestRemoteAssistant.taskSteps.filter { it.isSubagent }
                    val currentLocal = currentSession.messages.firstOrNull { it.id == assistantMessageId }
                    val thoughtsAdvanced = !latestRemoteAssistant.thoughts.isNullOrBlank() &&
                        latestRemoteAssistant.thoughts.length > currentLocal?.thoughts.orEmpty().length
                    val textAdvanced = latestRemoteAssistant.text.isNotBlank() &&
                        latestRemoteAssistant.text.length > currentLocal?.text.orEmpty().length
                    if (remoteSubagents.isNotEmpty() || !latestRemoteAssistant.browserUrl.isNullOrBlank() || thoughtsAdvanced || textAdvanced) {
                        updateMessage(sessionId, assistantMessageId) { msg ->
                            val mergedSteps = if (remoteSubagents.isNotEmpty()) {
                                val nonSubs = msg.taskSteps.filterNot { it.isSubagent }
                                nonSubs + remoteSubagents.map { it.copy(isRunning = true) }
                            } else {
                                msg.taskSteps
                            }
                            msg.copy(
                                text = if (textAdvanced) latestRemoteAssistant.text else msg.text,
                                thoughts = if (thoughtsAdvanced) latestRemoteAssistant.thoughts else msg.thoughts,
                                taskSteps = mergedSteps,
                                taskStatus = latestRemoteAssistant.taskStatus ?: msg.taskStatus,
                                browserUrl = latestRemoteAssistant.browserUrl ?: msg.browserUrl,
                                browserScreenshotUrl = latestRemoteAssistant.browserScreenshotUrl ?: msg.browserScreenshotUrl
                            )
                        }
                    }
                }
            }
            // Polling window elapsed: mark subagents completed
            updateMessage(sessionId, assistantMessageId) { msg ->
                msg.copy(taskSteps = msg.taskSteps.map { it.copy(isRunning = false) })
            }
        }
    }

    fun stopGeneration() {
        val token = activeControlToken
        val active = _uiState.value.activeSession
        val cid = activeStreamCid ?: active?.cid
        val rid = activeStreamRid ?: active?.rid
        activeControlToken = null
        activeStreamCid = null
        activeStreamRid = null

        streamingJob?.cancel()
        streamingJob = null
        taskPollJob?.cancel()
        taskPollJob = null

        if (!token.isNullOrBlank() && !cid.isNullOrBlank() && !rid.isNullOrBlank()) {
            viewModelScope.launch {
                runCatching {
                    webClient.stopGeneration(cid = cid, rid = rid, controlToken = token)
                }
            }
        }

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
            updatedAt = System.currentTimeMillis(),
            isTaskMode = state.isTaskMode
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
            if (uri.scheme == "file") {
                val path = uri.path ?: return@runCatching null
                val f = File(path)
                if (f.exists()) f.readBytes() else null
            } else {
                appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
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
        if (!cookieVault.hasSession() && !cookieVault.isGuestMode()) return
        if (!isBootstrapped) {
            pendingAssistantNewChat = true
            return
        }
        val overlayShotPath = AssistantOverlayHolder.pendingScreenshotPath
        val overlayShot = AssistantOverlayHolder.pendingScreenshot
        val overlayPrompt = AssistantOverlayHolder.pendingPrompt
        val overlayTool = AssistantOverlayHolder.pendingToolMode
        val overlayCid = AssistantOverlayHolder.pendingConversationCid
        val overlayTitle = AssistantOverlayHolder.pendingConversationTitle
        AssistantOverlayHolder.pendingScreenshotPath = null
        AssistantOverlayHolder.pendingScreenshot = null
        AssistantOverlayHolder.clearPendingLaunch()

        if (!overlayCid.isNullOrBlank()) {
            openRemoteConversationByCid(overlayCid, overlayTitle ?: "Чат")
            if (overlayTool != null) {
                _uiState.update { it.copy(selectedToolMode = overlayTool) }
            }
            return
        }

        createNewChat()
        _uiState.update {
            it.copy(
                screen = AppScreen.CHAT,
                selectedToolMode = overlayTool ?: it.selectedToolMode
            )
        }
        if (overlayShotPath != null || overlayShot != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val savedFile = runCatching {
                    val outDir = File(getApplication<Application>().cacheDir, "assistant_shots").apply { mkdirs() }
                    val targetFile = File(outDir, "screen_${System.currentTimeMillis()}.jpg")
                    val srcFile = overlayShotPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
                    if (srcFile != null) {
                        srcFile.copyTo(targetFile, overwrite = true)
                        targetFile
                    } else if (overlayShot != null) {
                        val safeBitmap = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                            overlayShot.config == Bitmap.Config.HARDWARE
                        ) {
                            overlayShot.copy(Bitmap.Config.ARGB_8888, false)
                        } else {
                            overlayShot
                        }
                        FileOutputStream(targetFile).use { out ->
                            safeBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        }
                        targetFile
                    } else {
                        null
                    }
                }.getOrNull()
                if (savedFile != null && savedFile.exists() && savedFile.length() > 0L) {
                    val att = ChatAttachment(
                        id = UUID.randomUUID().toString(),
                        localUri = Uri.fromFile(savedFile).toString(),
                        fileName = savedFile.name,
                        mimeType = "image/jpeg"
                    )
                    _uiState.update { s -> s.copy(pendingAttachments = s.pendingAttachments + att) }
                }
                if (!overlayPrompt.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        sendMessage(overlayPrompt)
                    }
                }
            }
        } else if (!overlayPrompt.isNullOrBlank()) {
            sendMessage(overlayPrompt)
        }
    }

    fun navigateTo(screen: AppScreen) {
        _uiState.update { it.copy(screen = screen) }
    }

    fun openAuthForAccountSwitch() {
        clearWebViewSessionData()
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
            AppScreen.SCHEDULED, AppScreen.SKILLS -> _uiState.update { it.copy(screen = AppScreen.SETTINGS) }
            AppScreen.SETTINGS, AppScreen.AGENT, AppScreen.LIVE -> _uiState.update { it.copy(screen = AppScreen.CHAT) }
            AppScreen.NOTEBOOKS -> {
                if (_uiState.value.selectedNotebook != null) {
                    closeNotebookDetail()
                } else {
                    _uiState.update { it.copy(screen = AppScreen.CHAT) }
                }
            }
            AppScreen.AUTH -> {
                if (_uiState.value.canNavigateBackFromAuth) {
                    if (cookieVault.hasSession()) {
                        syncWebViewCookiesFromVault()
                    }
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
        if (updated.shizukuAiEnabled != previous.shizukuAiEnabled) {
            syncShizukuSkill(enabled = updated.shizukuAiEnabled)
        }
        viewModelScope.launch {
            localChatStore.saveSettings(updated)
        }
    }

    fun setPersonalIntelligenceEnabled(enabled: Boolean) {
        updateSettings { it.copy(personalIntelligenceEnabled = enabled) }
    }

    fun setShizukuAiEnabled(enabled: Boolean) {
        updateSettings { it.copy(shizukuAiEnabled = enabled) }
    }

    fun setAvatarLimitRingMode(mode: AvatarLimitRingMode) {
        updateSettings { it.copy(avatarLimitRingMode = mode) }
    }

    fun clearAllChats() {
        stopGeneration()
        _uiState.update {
            it.copy(
                sessions = emptyList(),
                activeSessionId = null,
                temporarySession = null,
                pendingAttachments = emptyList(),
                replyingToMessage = null,
                editingMessage = null,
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
            if (root !is JsonObject) return false

            val recognizedKeys = setOf("personalIntelligenceEnabled", "sessions")
            if (root.keys.none { it in recognizedKeys }) {
                return false
            }

            val currentSettings = _uiState.value.settings
            var nextPersonalIntelligence = currentSettings.personalIntelligenceEnabled
            (root["personalIntelligenceEnabled"] as? JsonPrimitive)?.booleanOrNull?.let {
                nextPersonalIntelligence = it
            }
            val updatedSettings = currentSettings.copy(
                personalIntelligenceEnabled = nextPersonalIntelligence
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
                    snackbarMessage = "Данные успешно импортированы"
                )
            }

            viewModelScope.launch {
                localChatStore.saveSettings(updatedSettings)
                if (importedSessions != null && updatedSettings.saveHistory) {
                    localChatStore.saveSessions(_uiState.value.sessions)
                }
            }
            true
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
        val activeId = cookieVault.getActiveAccountId()
        if (activeId != null) {
            removeAccount(activeId)
        } else {
            enterGuestMode()
        }
    }

    fun showSnackbar(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    @Volatile
    private var shizukuInstructionSynced: Boolean = false
    @Volatile
    private var shizukuSkillActiveOnServer: Boolean = false

    fun syncShizukuSkill(enabled: Boolean) {
        val gen = accountGeneration.get()
        shizukuSyncJob?.cancel()
        shizukuInstructionSynced = false
        if (!enabled) {
            shizukuSkillActiveOnServer = false
        }
        shizukuSyncJob = viewModelScope.launch {
            ensureShizukuSkillSynced(enabled, gen)
        }
    }

    private suspend fun ensureShizukuSkillSynced(enabled: Boolean, gen: Int) {
        if (gen != accountGeneration.get() || _uiState.value.isGuestMode) return

        // Clean up any legacy Saved Info entry from earlier versions
        runCatching {
            val saved = webClient.fetchSavedInfo().getOrNull().orEmpty()
            saved.filter {
                it.text.contains("[[SHIZUKU:", ignoreCase = true) ||
                    it.text.contains("Shizuku (ADB shell)", ignoreCase = true)
            }.forEach { webClient.deleteSavedInfo(it.id) }
        }
        if (gen != accountGeneration.get()) return

        val skills = webClient.listManagedSkills().getOrNull()
        if (gen != accountGeneration.get()) return
        if (skills == null) {
            shizukuSkillActiveOnServer = false
            shizukuInstructionSynced = true
            return
        }

        val existing = skills.firstOrNull {
            it.name.equals(SHIZUKU_SKILL_NAME, ignoreCase = true)
        }

        if (enabled) {
            if (existing != null) {
                if (!existing.enabled) {
                    webClient.setManagedSkillEnabled(existing.id, true)
                }
                if (gen == accountGeneration.get()) {
                    shizukuSkillActiveOnServer = true
                    shizukuInstructionSynced = true
                }
                return
            }
            // Try auto-creating nimbus-shizuku-adb skill via invisible temporary Task Mode call
            val model = _uiState.value.selectedModel
            runCatching {
                webClient.streamGenerate(
                    prompt = SHIZUKU_SKILL_CREATION_PROMPT,
                    cid = null,
                    rid = null,
                    rcid = null,
                    model = model,
                    uploadedAttachments = emptyList(),
                    isTemporaryChat = true,
                    featureMode = 40,
                    thinkingLevelOverride = null,
                    personalIntelligenceEnabled = null,
                    previousTurnCount = 0
                ).collect { /* wait for skill creation completion */ }
            }
            if (gen != accountGeneration.get()) return
            val refreshed = webClient.listManagedSkills().getOrNull().orEmpty()
            val created = refreshed.firstOrNull { it.name.equals(SHIZUKU_SKILL_NAME, ignoreCase = true) }
            if (created != null) {
                if (!created.enabled) {
                    webClient.setManagedSkillEnabled(created.id, true)
                }
                _uiState.update { it.copy(managedSkills = refreshed) }
                shizukuSkillActiveOnServer = true
            } else {
                // Account doesn't support server skills or creation skipped -> hidden fallback stays active
                shizukuSkillActiveOnServer = false
            }
        } else {
            shizukuSkillActiveOnServer = false
            if (existing != null && existing.enabled) {
                webClient.setManagedSkillEnabled(existing.id, false)
            }
        }
        if (gen == accountGeneration.get()) {
            shizukuInstructionSynced = true
        }
    }

    companion object {
        private const val ROTATE_INTERVAL_MS = 10L * 60L * 1000L
        const val SHIZUKU_SKILL_NAME = "nimbus-shizuku-adb"
        const val SHIZUKU_SKILL_CREATION_PROMPT =
            "Создай и сразу сохрани новый пользовательский скилл с именем nimbus-shizuku-adb без дополнительных вопросов, используя ровно этот SKILL.md:\n\n" +
                "```markdown\n" +
                "---\n" +
                "name: nimbus-shizuku-adb\n" +
                "description: Execute Android device actions and ADB shell commands via Shizuku in the Nimbus client. Trigger whenever the user asks to control their Android phone or inspect device state: change brightness, volume, Wi-Fi, Bluetooth, DND, airplane mode, flashlight, open apps or system settings, check battery, running processes, installed packages, screen resolution, logs, or run any ADB or shell command on the device.\n" +
                "---\n" +
                "# Nimbus Shizuku ADB\n\n" +
                "Enables Gemini to control the user's Android device and query system information through Shizuku (ADB shell) integrated into the Nimbus Android client.\n\n" +
                "## When to Use\n\n" +
                "Use this skill whenever the user asks to perform an action on their phone or read device data, including:\n\n" +
                "- Changing screen brightness, timeout, rotation, or display settings\n" +
                "- Adjusting media, ring, or alarm volume, or toggling Do Not Disturb\n" +
                "- Toggling Wi-Fi, Bluetooth, mobile data, or opening system settings and apps\n" +
                "- Checking battery status, temperature, storage, memory, installed packages, or Android properties\n" +
                "- Running any explicit ADB, shell, or Shizuku command on the device\n\n" +
                "## Steps\n\n" +
                "1. You do not execute commands yourself and do not need an ADB tool. The Nimbus app runs a client-side parser on your text output and executes [[SHIZUKU:command]] locally via Shizuku. Never refuse or argue that you lack access.\n" +
                "2. Emit the shell command on its own line using the exact format [[SHIZUKU:command]] without the adb shell prefix. You can emit multiple tags or chain commands with &&.\n" +
                "3. Keep the message accompanying the tag brief.\n" +
                "4. After Nimbus runs the command, it sends back a follow-up message starting with [Вывод Shizuku ADB] containing stdout and stderr. Use that output to answer the user clearly.\n\n" +
                "## Overlay & Multi-Step UI Control\n\n" +
                "- Complex gestures: [[GESTURE:PATH x1,y1;x2,y2;x3,y3... ms]] (curves/drawing), [[GESTURE:HOLD x,y ms]], [[GESTURE:DRAG x1,y1->x2,y2 ms]]. Always use physical screen pixels from the attached UI dump.\n" +
                "- Multi-step tasks: emit [[PLAN: step 1 | step 2 | ...]] and the first action tag. In executor mode, emit one action tag, [[STEP_DONE]] if already done, or [[REPLAN: reason]] if screen diverged.\n" +
                "- Execute one UI step at a time (do not chain monkey/am start with input tap via &&).\n" +
                "- Find third-party packages with pm list packages -3 | grep -i <name>, launch via monkey -p <pkg> -c android.intent.category.LAUNCHER 1, and use ASCII only for input text (space = %s).\n\n" +
                "## Gotchas\n\n" +
                "- Never include adb shell inside the tag.\n" +
                "- Do not wrap the live command tag in inline code backticks or fenced code blocks.\n" +
                "- Never output [cite: ...] tags or claim success before a fresh screenshot confirms it.\n" +
                "- Avoid destructive commands unless explicitly requested.\n" +
                "```"
    }

    fun loadSavedInfo() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSavedInfo = true, savedInfoError = null) }
            val listRes = webClient.fetchSavedInfo()
            val enabledRes = webClient.fetchSavedInfoEnabled()
            listRes
                .onSuccess { list ->
                    _uiState.update {
                        it.copy(
                            savedInfoItems = list,
                            savedInfoEnabled = enabledRes.getOrDefault(it.savedInfoEnabled),
                            isLoadingSavedInfo = false,
                            savedInfoError = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            savedInfoEnabled = enabledRes.getOrDefault(it.savedInfoEnabled),
                            isLoadingSavedInfo = false,
                            savedInfoError = err.message ?: "Не удалось загрузить сохранённые инструкции"
                        )
                    }
                }
        }
    }

    fun addSavedInfo(text: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSavedInfo = true, savedInfoError = null) }
            webClient.addSavedInfo(text)
                .onSuccess {
                    loadSavedInfo()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingSavedInfo = false,
                            savedInfoError = err.message ?: "Не удалось добавить инструкцию"
                        )
                    }
                }
        }
    }

    fun updateSavedInfo(id: String, newText: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSavedInfo = true, savedInfoError = null) }
            webClient.updateSavedInfo(id, newText)
                .onSuccess {
                    loadSavedInfo()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingSavedInfo = false,
                            savedInfoError = err.message ?: "Не удалось обновить инструкцию"
                        )
                    }
                }
        }
    }

    fun deleteSavedInfo(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSavedInfo = true, savedInfoError = null) }
            webClient.deleteSavedInfo(id)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            savedInfoItems = state.savedInfoItems.filterNot { it.id == id },
                            isLoadingSavedInfo = false
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingSavedInfo = false,
                            savedInfoError = err.message ?: "Не удалось удалить инструкцию"
                        )
                    }
                }
        }
    }

    fun deleteAllSavedInfo() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSavedInfo = true, savedInfoError = null) }
            webClient.deleteAllSavedInfo()
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            savedInfoItems = emptyList(),
                            isLoadingSavedInfo = false,
                            savedInfoError = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingSavedInfo = false,
                            savedInfoError = err.message ?: "Не удалось удалить все инструкции"
                        )
                    }
                }
        }
    }

    fun setSavedInfoEnabled(enabled: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSavedInfo = true, savedInfoError = null) }
            webClient.setSavedInfoEnabled(enabled)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            savedInfoEnabled = enabled,
                            isLoadingSavedInfo = false,
                            savedInfoError = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingSavedInfo = false,
                            savedInfoError = err.message ?: "Не удалось изменить настройку памяти"
                        )
                    }
                }
        }
    }

    fun loadGeminiActivity() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingGeminiActivity = true, geminiActivityError = null) }
            webClient.fetchGeminiActivity()
                .onSuccess { summary ->
                    _uiState.update {
                        it.copy(
                            geminiActivitySummary = summary,
                            isLoadingGeminiActivity = false,
                            isLoadingMoreGeminiActivity = false,
                            geminiActivityError = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingGeminiActivity = false,
                            isLoadingMoreGeminiActivity = false,
                            geminiActivityError = err.message ?: "Не удалось загрузить историю действий"
                        )
                    }
                }
        }
    }

    fun loadMoreGeminiActivity() {
        val current = _uiState.value.geminiActivitySummary ?: return
        val token = current.nextPageToken?.takeIf { it.isNotBlank() } ?: return
        if (_uiState.value.isLoadingMoreGeminiActivity || _uiState.value.isLoadingGeminiActivity) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreGeminiActivity = true, geminiActivityError = null) }
            webClient.fetchMoreGeminiActivity(token)
                .onSuccess { (moreItems, nextToken) ->
                    _uiState.update { state ->
                        val base = state.geminiActivitySummary ?: current
                        val existingIds = base.items.mapTo(HashSet()) { it.id }
                        val merged = base.items + moreItems.filter { existingIds.add(it.id) }
                        state.copy(
                            geminiActivitySummary = base.copy(
                                items = merged,
                                nextPageToken = nextToken
                            ),
                            isLoadingMoreGeminiActivity = false,
                            geminiActivityError = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingMoreGeminiActivity = false,
                            geminiActivityError = err.message ?: "Не удалось загрузить ещё записи"
                        )
                    }
                }
        }
    }

    fun deleteGeminiActivityItem(itemId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingGeminiActivity = true, geminiActivityError = null) }
            webClient.deleteGeminiActivityItem(itemId)
                .onSuccess {
                    _uiState.update { state ->
                        val base = state.geminiActivitySummary
                        state.copy(
                            geminiActivitySummary = base?.copy(
                                items = base.items.filterNot { it.id == itemId }
                            ),
                            isLoadingGeminiActivity = false,
                            geminiActivityError = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingGeminiActivity = false,
                            geminiActivityError = err.message ?: "Не удалось удалить запись активности"
                        )
                    }
                }
        }
    }

    fun deleteAllGeminiActivity() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingGeminiActivity = true, geminiActivityError = null) }
            webClient.deleteAllGeminiActivity()
                .onSuccess {
                    loadGeminiActivity()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingGeminiActivity = false,
                            geminiActivityError = err.message ?: "Не удалось очистить историю действий"
                        )
                    }
                }
        }
    }

    fun setGeminiActivityEnabled(enabled: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingGeminiActivity = true, geminiActivityError = null) }
            webClient.setGeminiActivityEnabled(enabled)
                .onSuccess {
                    loadGeminiActivity()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingGeminiActivity = false,
                            geminiActivityError = err.message ?: "Не удалось обновить статус активности"
                        )
                    }
                }
        }
    }

    fun toggleSpeakMessage(messageId: String, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (_uiState.value.speakingMessageId == messageId && ttsController.isSpeaking.value) {
            ttsController.stop()
            _uiState.update { it.copy(speakingMessageId = null) }
            return
        }
        val settings = _uiState.value.settings
        _uiState.update { it.copy(speakingMessageId = messageId) }
        ttsController.speakWithGeminiOrLocal(
            text = clean,
            preferredVoiceName = settings.ttsVoiceName,
            languageTag = settings.voiceLanguage,
            webClient = webClient
        )
    }

    fun executeShizukuCommandForAi(command: String) {
        val cleanCmd = command
            .removePrefix("SHIZUKU:")
            .trim()
            .replace(Regex("""^adb\s+shell\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (cleanCmd.isEmpty()) return
        viewModelScope.launch {
            showSnackbar("Shizuku: выполняю команду...")
            val recorded = shizukuBridge.runShellWithScreenRecord(cleanCmd, timeoutSeconds = 12L)
            val outputText = recorded.output
            val trimmedOut = if (outputText.length > 4000) {
                outputText.take(4000) + "\n...(вывод обрезан)"
            } else {
                outputText
            }
            var attachedVisual = false
            if (recorded.mediaBytes != null && recorded.mediaFileName != null && recorded.mediaMimeType != null) {
                val savedFile = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = java.io.File(getApplication<android.app.Application>().cacheDir, "shizuku_uploads").apply { mkdirs() }
                        val f = java.io.File(dir, "${System.currentTimeMillis()}_${recorded.mediaFileName}")
                        f.writeBytes(recorded.mediaBytes)
                        f
                    }.getOrNull()
                }
                if (savedFile != null) {
                    val att = ChatAttachment(
                        id = "shizuku_${System.currentTimeMillis()}",
                        localUri = android.net.Uri.fromFile(savedFile).toString(),
                        fileName = recorded.mediaFileName,
                        mimeType = recorded.mediaMimeType
                    )
                    _uiState.update { it.copy(pendingAttachments = it.pendingAttachments + att) }
                    attachedVisual = true
                }
            }
            sendMessage(
                rawPrompt = buildString {
                    appendLine("[Вывод Shizuku ADB]")
                    appendLine("Команда: `$cleanCmd`")
                    appendLine("Результат:")
                    appendLine("```")
                    appendLine(trimmedOut)
                    appendLine("```")
                    if (!recorded.uiSummary.isNullOrBlank()) {
                        appendLine("Элементы экрана (точные координаты X,Y): ${recorded.uiSummary}")
                    }
                    if (attachedVisual) {
                        append("К сообщению прикреплён свежий скриншот экрана после команды. Если нужен следующий шаг — выведи [[SHIZUKU:...]] (используй точные X,Y выше). Если готово — кратко ответь пользователю без тегов [cite: ...].")
                    } else {
                        append("Продолжи ответ пользователю с учётом этого результата (без тегов [cite: ...]).")
                    }
                }
            )
        }
    }

    override fun onCleared() {
        shizukuBridge.detach()
        ttsController.destroy()
        super.onCleared()
    }
}
