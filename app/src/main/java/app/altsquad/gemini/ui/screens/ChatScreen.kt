package app.altsquad.gemini.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.altsquad.gemini.data.CanvasArtifact
import app.altsquad.gemini.data.ChatMessage
import app.altsquad.gemini.data.ChatSession
import app.altsquad.gemini.data.GeneratedImage
import app.altsquad.gemini.network.DiscoveredModel
import app.altsquad.gemini.ui.components.CanvasPreviewCard
import app.altsquad.gemini.ui.components.CanvasViewerSheet
import app.altsquad.gemini.ui.components.GeminiComposer
import app.altsquad.gemini.ui.components.GeminiOfficialSparkle
import app.altsquad.gemini.ui.components.Hero3DBadge
import app.altsquad.gemini.ui.components.MarkdownRenderer
import app.altsquad.gemini.ui.components.ThinkingCard
import app.altsquad.gemini.ui.theme.expressiveEffectsSpring
import app.altsquad.gemini.ui.theme.expressiveFastSpatialSpring
import app.altsquad.gemini.ui.theme.expressiveSpatialSpring
import androidx.lifecycle.viewmodel.compose.viewModel
import app.altsquad.gemini.viewmodel.GeminiUiState
import app.altsquad.gemini.viewmodel.GeminiViewModel
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

private val THINKING_LEVEL_OPTIONS = listOf(
    1 to "Низкий",
    4 to "Средний",
    2 to "Высокий"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    uiState: GeminiUiState,
    authenticatedImageClient: OkHttpClient,
    onCreateNewChat: () -> Unit,
    onSelectChat: (String) -> Unit,
    onDeleteChat: (String) -> Unit,
    onSyncChats: () -> Unit,
    onSelectModel: (DiscoveredModel) -> Unit,
    onSetTaskMode: (Boolean) -> Unit,
    onToggleTemporaryChat: () -> Unit,
    onSetToolMode: (Int?) -> Unit,
    onSetThinkingLevel: (Int?) -> Unit,
    onAddAttachments: (List<Uri>) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSendMessage: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onRegenerateLast: () -> Unit,
    onClearActiveGem: (() -> Unit)? = null,
    onOpenSettings: () -> Unit,
    onOpenDebugLog: () -> Unit,
    onSnackbarShown: () -> Unit
) {
    val sharedViewModel: GeminiViewModel = viewModel()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val context = LocalContext.current
    val authenticatedImageLoader = remember(context, authenticatedImageClient) {
        ImageLoader.Builder(context)
            .okHttpClient { authenticatedImageClient }
            .crossfade(true)
            .build()
    }

    var inputText by rememberSaveable { mutableStateOf("") }
    var drawerSearch by rememberSaveable { mutableStateOf("") }
    var showModelMenu by remember { mutableStateOf(false) }
    var chatPendingDelete by remember { mutableStateOf<ChatSession?>(null) }
    var activeCanvasArtifact by remember { mutableStateOf<CanvasArtifact?>(null) }
    var previewImage by remember { mutableStateOf<GeneratedImage?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddAttachments(uris)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddAttachments(uris)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            onSnackbarShown()
        }
    }

    val activeMessages = uiState.activeSession?.messages.orEmpty()
    val lastMessageTextLen = activeMessages.lastOrNull()?.text?.length ?: 0

    LaunchedEffect(activeMessages.size, lastMessageTextLen) {
        if (activeMessages.isNotEmpty()) {
            val targetIndex = activeMessages.lastIndex
            runCatching {
                listState.animateScrollToItem(targetIndex)
            }
        }
    }

    if (chatPendingDelete != null) {
        val target = chatPendingDelete!!
        AlertDialog(
            onDismissRequest = { chatPendingDelete = null },
            title = { Text("Удалить чат?") },
            text = {
                Text("Чат \"${target.title}\" будет удалён без возможности восстановления.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        chatPendingDelete = null
                        onDeleteChat(target.id)
                    }
                ) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { chatPendingDelete = null }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (activeCanvasArtifact != null) {
        CanvasViewerSheet(
            artifact = activeCanvasArtifact!!,
            onDismiss = { activeCanvasArtifact = null }
        )
    }

    if (previewImage != null) {
        FullscreenImageDialog(
            image = previewImage!!,
            imageLoader = authenticatedImageLoader,
            onDismiss = { previewImage = null }
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatNavigationDrawerContent(
                sessions = uiState.sessions,
                activeSessionId = if (uiState.isTemporaryChat) null else uiState.activeSessionId,
                searchQuery = drawerSearch,
                onSearchChange = { drawerSearch = it },
                isSyncing = uiState.isSyncingChats,
                onCloseDrawer = { scope.launch { drawerState.close() } },
                onCreateNewChat = {
                    onCreateNewChat()
                    scope.launch { drawerState.close() }
                },
                onSyncChats = onSyncChats,
                onSelectChat = { id ->
                    onSelectChat(id)
                    scope.launch { drawerState.close() }
                },
                onRequestDeleteChat = { session ->
                    chatPendingDelete = session
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                },
                onOpenDebugLog = {
                    scope.launch { drawerState.close() }
                    onOpenDebugLog()
                }
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            if (activeMessages.isEmpty()) {
                AmbientBottomGlow(
                    isTaskMode = uiState.isTaskMode,
                    isTemporaryChat = uiState.isTemporaryChat,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                TwoLineMenuIcon(
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        },
                        title = {
                            Box {
                                val shortName = uiState.selectedModel?.shortName?.trim().orEmpty()
                                val showModelSuffix = shortName.isNotEmpty() &&
                                    !shortName.equals("Gemini", ignoreCase = true)

                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { showModelMenu = true }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Gemini",
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                    if (showModelSuffix) {
                                        Text(
                                            text = " $shortName",
                                            style = MaterialTheme.typography.titleLarge.copy(
                                                fontSize = 20.sp,
                                                fontWeight = FontWeight.Normal
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 140.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Выбрать модель",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                ModelSelectorDropdownMenu(
                                    expanded = showModelMenu,
                                    onDismissRequest = { showModelMenu = false },
                                    models = uiState.availableModels,
                                    selectedModel = uiState.selectedModel,
                                    thinkingLevelOverride = uiState.thinkingLevelOverride,
                                    onSelectModel = { model ->
                                        onSelectModel(model)
                                        showModelMenu = false
                                    },
                                    onSelectThinkingLevel = { level ->
                                        onSetThinkingLevel(level)
                                    }
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = onToggleTemporaryChat) {
                                Icon(
                                    imageVector = if (uiState.isTemporaryChat) {
                                        Icons.Rounded.Close
                                    } else {
                                        Icons.Rounded.EditOff
                                    },
                                    contentDescription = if (uiState.isTemporaryChat) {
                                        "Закрыть временный чат"
                                    } else {
                                        "Временный чат"
                                    },
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Spacer(modifier = Modifier.width(2.dp))

                            AccountAvatarButton(
                                accountEmail = uiState.accountEmail,
                                onClick = onOpenSettings,
                                modifier = Modifier.padding(end = 12.dp)
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent
                        )
                    )
                },
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    GeminiComposer(
                        text = inputText,
                        onTextChange = { inputText = it },
                        attachments = uiState.pendingAttachments,
                        onRemoveAttachment = onRemoveAttachment,
                        onPickPhotos = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onPickFiles = {
                            filePickerLauncher.launch(arrayOf("*/*"))
                        },
                        hasProSubscription = uiState.hasProSubscription,
                        isTaskMode = uiState.isTaskMode,
                        onSetTaskMode = onSetTaskMode,
                        isTemporaryChat = uiState.isTemporaryChat,
                        selectedToolMode = uiState.selectedToolMode,
                        onSelectToolMode = onSetToolMode,
                        isStreaming = uiState.isStreaming,
                        onSend = {
                            val toSend = inputText
                            inputText = ""
                            onSendMessage(toSend)
                        },
                        onStop = onStopGeneration,
                        activeGemName = remember(
                            uiState.settings.activeGemId,
                            uiState.builtInGems,
                            uiState.settings.customGems
                        ) {
                            val activeId = uiState.settings.activeGemId
                            if (activeId == null) null
                            else (uiState.builtInGems + uiState.settings.customGems)
                                .firstOrNull { it.id == activeId }?.name
                        },
                        onClearActiveGem = { onClearActiveGem?.invoke() ?: sharedViewModel.selectActiveGem(null) },
                        voiceLanguage = uiState.settings.voiceLanguage,
                        voiceAutoSend = uiState.settings.voiceAutoSend
                    )
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (uiState.isInitializing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    if (activeMessages.isEmpty()) {
                        EmptyChatGreeting(
                            isTaskMode = uiState.isTaskMode,
                            isTemporaryChat = uiState.isTemporaryChat,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        val lastAssistantId = activeMessages.lastOrNull { !it.isUser }?.id
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            items(activeMessages, key = { it.id }) { message ->
                                Box(modifier = Modifier.animateItem()) {
                                    if (message.isUser) {
                                        UserMessageBubble(message = message)
                                    } else {
                                        AssistantMessageBlock(
                                            message = message,
                                            isLastAssistant = message.id == lastAssistantId,
                                            showThoughtsByDefault = uiState.settings.showThoughtsByDefault,
                                            imageLoader = authenticatedImageLoader,
                                            onImageClick = { previewImage = it },
                                            onOpenCanvas = { activeCanvasArtifact = it },
                                            onRegenerate = onRegenerateLast,
                                            onCopied = {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Ответ скопирован")
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TwoLineMenuIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(22.dp)) {
        val strokeWidth = 2.dp.toPx()
        val insetX = 2.dp.toPx()
        val y1 = size.height * 0.36f
        val y2 = size.height * 0.64f
        drawLine(
            color = color,
            start = Offset(insetX, y1),
            end = Offset(size.width - insetX, y1),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(insetX, y2),
            end = Offset(size.width - insetX, y2),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun AccountAvatarButton(
    accountEmail: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initial = accountEmail?.trim()?.firstOrNull()?.uppercaseChar()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = expressiveFastSpatialSpring(),
        label = "avatar_press_scale"
    )
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier
            .size(34.dp)
            .scale(scale)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (initial != null) {
                Text(
                    text = initial.toString(),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = "Настройки аккаунта",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ModelSelectorDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    models: List<DiscoveredModel>,
    selectedModel: DiscoveredModel?,
    thinkingLevelOverride: Int?,
    onSelectModel: (DiscoveredModel) -> Unit,
    onSelectThinkingLevel: (Int?) -> Unit
) {
    var thinkingExpanded by remember(expanded) { mutableStateOf(thinkingLevelOverride != null) }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.widthIn(min = 256.dp, max = 304.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (models.isEmpty()) {
                Text(
                    text = "Список моделей загружается...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            } else {
                models.forEach { model ->
                    val isSelected = model.id == selectedModel?.id
                    val itemShape = RoundedCornerShape(16.dp)
                    Surface(
                        shape = itemShape,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                        } else {
                            Color.Transparent
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(itemShape)
                            .clickable { onSelectModel(model) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = model.displayName,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (model.description.isNotBlank()) {
                                    Text(
                                        text = model.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Выбрано",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { thinkingExpanded = !thinkingExpanded }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Уровень рассуждений",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val activeLabel = THINKING_LEVEL_OPTIONS
                                .firstOrNull { it.first == thinkingLevelOverride }
                                ?.second ?: "Авто"
                            Text(
                                text = activeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (thinkingExpanded) {
                                Icons.Rounded.KeyboardArrowUp
                            } else {
                                Icons.Rounded.KeyboardArrowDown
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = thinkingExpanded,
                        enter = fadeIn(expressiveEffectsSpring()) + expandVertically(),
                        exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            THINKING_LEVEL_OPTIONS.forEach { (code, label) ->
                                val selected = thinkingLevelOverride == code
                                val pillInteraction = remember { MutableInteractionSource() }
                                val isPillPressed by pillInteraction.collectIsPressedAsState()
                                val pillScale by animateFloatAsState(
                                    targetValue = if (isPillPressed) 0.94f else 1f,
                                    animationSpec = expressiveFastSpatialSpring(),
                                    label = "thinking_pill_scale"
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .scale(pillScale)
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable(
                                            interactionSource = pillInteraction,
                                            indication = null
                                        ) {
                                            onSelectThinkingLevel(if (selected) null else code)
                                        }
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                            ),
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AmbientBottomGlow(
    isTaskMode: Boolean,
    isTemporaryChat: Boolean,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary

    val primaryAlpha by animateFloatAsState(
        targetValue = when {
            isTemporaryChat -> 0.06f
            isTaskMode -> 0.32f
            else -> 0.24f
        },
        animationSpec = expressiveEffectsSpring(),
        label = "ambient_glow_primary_alpha"
    )
    val tertiaryAlpha by animateFloatAsState(
        targetValue = when {
            isTemporaryChat -> 0.02f
            isTaskMode -> 0.18f
            else -> 0.10f
        },
        animationSpec = expressiveEffectsSpring(),
        label = "ambient_glow_tertiary_alpha"
    )

    Canvas(modifier = modifier) {
        val center = Offset(x = size.width * 0.5f, y = size.height * 1.02f)
        val radius = maxOf(size.width, size.height) * 0.72f
        val glowBrush = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to primaryColor.copy(alpha = primaryAlpha),
                0.45f to tertiaryColor.copy(alpha = tertiaryAlpha),
                1.0f to Color.Transparent
            ),
            center = center,
            radius = radius
        )
        drawRect(brush = glowBrush)
    }
}

@Composable
private fun EmptyChatGreeting(
    isTaskMode: Boolean,
    isTemporaryChat: Boolean,
    modifier: Modifier = Modifier
) {
    val badgeAlpha by animateFloatAsState(
        targetValue = if (isTemporaryChat) 0.45f else 1f,
        animationSpec = expressiveEffectsSpring(),
        label = "empty_greeting_badge_alpha"
    )
    val ringAlpha by animateFloatAsState(
        targetValue = if (isTemporaryChat) 1f else 0f,
        animationSpec = expressiveEffectsSpring(),
        label = "temp_chat_ring_alpha"
    )
    val ringScale by animateFloatAsState(
        targetValue = if (isTemporaryChat) 1f else 0.86f,
        animationSpec = expressiveSpatialSpring(),
        label = "temp_chat_ring_scale"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "temp_chat_ring_transition")
    val dashPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 32f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "temp_chat_dash_phase"
    )
    val ringColor = MaterialTheme.colorScheme.outline

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(184.dp),
                contentAlignment = Alignment.Center
            ) {
                if (ringAlpha > 0.01f) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .scale(ringScale)
                    ) {
                        val strokeWidth = 2.5.dp.toPx()
                        drawCircle(
                            color = ringColor.copy(alpha = 0.65f * ringAlpha),
                            radius = (size.minDimension / 2f) - strokeWidth,
                            style = Stroke(
                                width = strokeWidth,
                                cap = StrokeCap.Round,
                                pathEffect = PathEffect.dashPathEffect(
                                    intervals = floatArrayOf(18f, 14f),
                                    phase = dashPhase
                                )
                            )
                        )
                    }
                }
                Hero3DBadge(
                    modifier = Modifier.size(152.dp),
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.tertiary,
                    isMonochrome = isTemporaryChat,
                    badgeAlpha = badgeAlpha
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "С чем я могу вам помочь?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                AnimatedVisibility(
                    visible = isTemporaryChat,
                    enter = fadeIn(expressiveEffectsSpring()) + expandVertically(),
                    exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically()
                ) {
                    Text(
                        text = "Временные чаты не сохраняются в истории.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun UserMessageBubble(message: ChatMessage) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (message.attachments.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                reverseLayout = true
            ) {
                items(message.attachments, key = { it.id }) { att ->
                    if (att.mimeType.startsWith("image/", ignoreCase = true)) {
                        AsyncImage(
                            model = att.localUri,
                            contentDescription = att.fileName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(120.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = att.fileName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 180.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (message.text.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 24.dp,
                    topEnd = 24.dp,
                    bottomEnd = 6.dp,
                    bottomStart = 24.dp
                ),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.widthIn(max = 310.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun AssistantMessageBlock(
    message: ChatMessage,
    isLastAssistant: Boolean,
    showThoughtsByDefault: Boolean,
    imageLoader: ImageLoader,
    onImageClick: (GeneratedImage) -> Unit,
    onOpenCanvas: (CanvasArtifact) -> Unit,
    onRegenerate: () -> Unit,
    onCopied: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GeminiOfficialSparkle(
                size = 20.dp,
                isAnimating = message.isStreaming
            )
            Text(
                text = if (message.isStreaming) "Gemini отвечает..." else "Gemini",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!message.thoughts.isNullOrBlank()) {
            ThinkingCard(
                thoughts = message.thoughts,
                isStreaming = message.isStreaming && message.text.isBlank(),
                defaultExpanded = showThoughtsByDefault
            )
        }

        if (message.isError) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Ошибка генерации",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (isLastAssistant) {
                        FilledTonalButton(
                            onClick = onRegenerate,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Повторить")
                        }
                    }
                }
            }
        } else if (message.text.isNotBlank()) {
            MarkdownRenderer(content = message.text)
        }

        if (message.canvasArtifact != null) {
            CanvasPreviewCard(
                artifact = message.canvasArtifact,
                onOpen = { onOpenCanvas(message.canvasArtifact) }
            )
        }

        if (message.generatedImages.isNotEmpty()) {
            GeneratedImagesGrid(
                images = message.generatedImages,
                imageLoader = imageLoader,
                onImageClick = onImageClick
            )
        }

        if (!message.isStreaming && !message.isError && message.text.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(message.text))
                        onCopied()
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Копировать",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (isLastAssistant) {
                    IconButton(
                        onClick = onRegenerate,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Сгенерировать заново",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                IconButton(
                    onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, message.text)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Поделиться ответом"))
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Поделиться",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GeneratedImagesGrid(
    images: List<GeneratedImage>,
    imageLoader: ImageLoader,
    onImageClick: (GeneratedImage) -> Unit
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        images.chunked(2).forEach { rowImages ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowImages.forEach { img ->
                    var retryKey by remember(img.url) { mutableIntStateOf(0) }
                    val request = remember(img.url, retryKey) {
                        ImageRequest.Builder(context)
                            .data(img.url)
                            .setParameter("retry", retryKey)
                            .crossfade(true)
                            .build()
                    }
                    SubcomposeAsyncImage(
                        model = request,
                        imageLoader = imageLoader,
                        contentDescription = img.alt.ifBlank { img.title.ifBlank { "Изображение Gemini" } },
                        contentScale = ContentScale.Crop,
                        loading = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp
                                )
                            }
                        },
                        error = {
                            AuthenticatedWebImageFallback(
                                url = img.url,
                                onRetryCoil = { retryKey++ },
                                onClick = { onImageClick(img) },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(18.dp))
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable { onImageClick(img) }
                    )
                }
                if (rowImages.size == 1 && images.size > 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun AuthenticatedWebImageFallback(
    url: String,
    onRetryCoil: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isLoading by remember(url) { mutableStateOf(true) }
    var hasWebError by remember(url) { mutableStateOf(false) }

    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        if (hasWebError) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Ошибка загрузки",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                TextButton(
                    onClick = {
                        hasWebError = false
                        isLoading = true
                        onRetryCoil()
                    }
                ) {
                    Text("Повторить")
                }
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        isVerticalScrollBarEnabled = false
                        isHorizontalScrollBarEnabled = false
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.apply {
                            javaScriptEnabled = false
                            loadsImagesAutomatically = true
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            builtInZoomControls = false
                            displayZoomControls = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                                isLoading = false
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    isLoading = false
                                    hasWebError = true
                                }
                            }

                            override fun onReceivedHttpError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                errorResponse: android.webkit.WebResourceResponse?
                            ) {
                                if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
                                    isLoading = false
                                    hasWebError = true
                                }
                            }
                        }
                        loadUrl(url)
                    }
                },
                update = { wv ->
                    if (wv.url != url) {
                        isLoading = true
                        hasWebError = false
                        wv.loadUrl(url)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = onClick)
            )

            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.5.dp
                )
            }
        }
    }
}

@Composable
private fun FullscreenImageDialog(
    image: GeneratedImage,
    imageLoader: ImageLoader,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var retryKey by remember(image.url) { mutableIntStateOf(0) }
    val request = remember(image.url, retryKey) {
        ImageRequest.Builder(context)
            .data(image.url)
            .setParameter("retry", retryKey)
            .crossfade(true)
            .build()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            SubcomposeAsyncImage(
                model = request,
                imageLoader = imageLoader,
                contentDescription = image.alt.ifBlank { image.title.ifBlank { "Изображение Gemini" } },
                contentScale = ContentScale.Fit,
                loading = {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color.White)
                    }
                },
                error = {
                    AuthenticatedWebImageFallback(
                        url = image.url,
                        onRetryCoil = { retryKey++ },
                        onClick = {},
                        modifier = Modifier.fillMaxSize()
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 64.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Закрыть",
                        tint = Color.White
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = {
                            runCatching {
                                val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse(image.url))
                                context.startActivity(openIntent)
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInNew,
                            contentDescription = "Открыть ссылку",
                            tint = Color.White
                        )
                    }

                    IconButton(
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, image.url)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Поделиться ссылкой"))
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Поделиться",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatNavigationDrawerContent(
    sessions: List<ChatSession>,
    activeSessionId: String?,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    isSyncing: Boolean,
    onCloseDrawer: () -> Unit,
    onCreateNewChat: () -> Unit,
    onSyncChats: () -> Unit,
    onSelectChat: (String) -> Unit,
    onRequestDeleteChat: (ChatSession) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDebugLog: () -> Unit
) {
    var searchVisible by rememberSaveable { mutableStateOf(false) }

    val filtered = remember(sessions, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) sessions else sessions.filter { it.title.contains(q, ignoreCase = true) }
    }

    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        drawerShape = RoundedCornerShape(0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Gemini",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 6.dp)
                    )
                    IconButton(
                        onClick = {
                            if (searchVisible) {
                                onSearchChange("")
                            }
                            searchVisible = !searchVisible
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Поиск чатов",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onCloseDrawer) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Закрыть меню",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                AnimatedVisibility(
                    visible = searchVisible,
                    enter = fadeIn(expressiveEffectsSpring()) + expandVertically(),
                    exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically()
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Поиск по чатам") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Очистить поиск",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    )
                }

                DrawerMenuItem(
                    icon = Icons.Rounded.Settings,
                    label = "Настройки",
                    onClick = onOpenSettings
                )
                DrawerMenuItem(
                    icon = Icons.Rounded.BugReport,
                    label = "Сетевой лог",
                    onClick = onOpenDebugLog
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 2.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Все",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    IconButton(
                        onClick = onSyncChats,
                        enabled = !isSyncing,
                        modifier = Modifier.size(36.dp)
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Синхронизировать чаты",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                text = if (searchQuery.isBlank()) "Нет сохранённых чатов" else "Ничего не найдено",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 18.dp)
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { session ->
                            DrawerChatRow(
                                session = session,
                                isSelected = session.id == activeSessionId,
                                onSelect = { onSelectChat(session.id) },
                                onDelete = { onRequestDeleteChat(session) }
                            )
                        }
                    }
                }
            }

            ExtendedFloatingActionButton(
                onClick = onCreateNewChat,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(20.dp),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                text = {
                    Text(
                        text = "Чат",
                        style = MaterialTheme.typography.labelLarge
                    )
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 20.dp)
            )
        }
    }
}

@Composable
private fun DrawerMenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DrawerChatRow(
    session: ChatSession,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = expressiveFastSpatialSpring(),
        label = "drawer_row_scale"
    )
    Surface(
        shape = shape,
        color = if (isSelected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onSelect
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (session.isPinned) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = session.title.ifBlank { "Новый чат" },
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Удалить чат",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
