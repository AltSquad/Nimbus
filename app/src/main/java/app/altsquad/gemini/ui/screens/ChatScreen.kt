package app.altsquad.gemini.ui.screens

import android.annotation.SuppressLint
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.animation.animateContentSize
import app.altsquad.gemini.network.GeminiWebClient
import app.altsquad.gemini.network.GeminiWebMediaBridge
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImageContent
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okio.Buffer
import java.io.File
import java.io.FileOutputStream
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.ui.draw.rotate
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FormatQuote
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.withTimeoutOrNull
import app.altsquad.gemini.data.AvatarLimitRingMode
import app.altsquad.gemini.data.CanvasArtifact
import app.altsquad.gemini.data.RealUsageLimits
import app.altsquad.gemini.data.ChatMessage
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import app.altsquad.gemini.data.ChatSession
import app.altsquad.gemini.data.ElicitationGroup
import app.altsquad.gemini.data.GeminiNotebook
import app.altsquad.gemini.data.LibraryDocument
import app.altsquad.gemini.data.LibraryMediaItem
import app.altsquad.gemini.data.GeneratedImage
import app.altsquad.gemini.data.GeneratedVideo
import app.altsquad.gemini.data.SavedAccount
import app.altsquad.gemini.data.TaskStep
import app.altsquad.gemini.network.DiscoveredModel
import app.altsquad.gemini.ui.components.CanvasPreviewCard
import app.altsquad.gemini.ui.components.CanvasViewerSheet
import app.altsquad.gemini.ui.components.GeminiComposer
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.font.FontFamily
import app.altsquad.gemini.ui.components.MapPlacePickerDialog
import app.altsquad.gemini.ui.components.MusicMiniPlayerCard
import app.altsquad.gemini.ui.components.LibraryWebViewExtractor
import app.altsquad.gemini.ui.components.GeminiOfficialSparkle
import app.altsquad.gemini.ui.components.Hero3DBadge
import app.altsquad.gemini.ui.components.NimbusHaptics
import app.altsquad.gemini.ui.components.MarkdownRenderer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.draw.drawWithContent
import app.altsquad.gemini.ui.components.ChatHeaderContainer
import androidx.compose.foundation.layout.wrapContentWidth
import app.altsquad.gemini.ui.components.ChatBottomBackdropContainer
import app.altsquad.gemini.ui.components.ChatHeaderStyle
import app.altsquad.gemini.ui.components.ThinkingCard
import app.altsquad.gemini.ui.components.resolveReasoningActionIcon
import app.altsquad.gemini.ui.theme.expressiveEffectsSpring
import app.altsquad.gemini.ui.theme.expressiveFastSpatialSpring
import app.altsquad.gemini.viewmodel.GeminiUiState
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.StopCircle

@Composable
private fun NimbusCleanDragHandle() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
        )
    }
}

private fun stripGeminiPrefix(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    val stripped = trimmed.replace(Regex("(?i)^gemini\\s*[-—:]?\\s*"), "").trim()
    return stripped.ifEmpty { trimmed }
}

private fun thinkingLevelCycle(model: DiscoveredModel?): List<Int?> {
    val isAuto = model != null && (
        model.modelNumber == 6 ||
            model.displayName.equals("Auto", ignoreCase = true) ||
            model.displayName.equals("Авто", ignoreCase = true)
        )
    if (isAuto) return listOf(null)
    val codes = model?.supportedThinkingLevels
        ?.map { it.code }
        ?.filter { it != 0 }
        .orEmpty()
        .ifEmpty { listOf(1, 4, 2) }
    return listOf(null) + codes
}

private fun nextThinkingLevel(current: Int?, model: DiscoveredModel?): Int? {
    val cycle = thinkingLevelCycle(model)
    val normalized = current?.takeIf { it != 0 }
    val idx = cycle.indexOf(normalized)
    return cycle[(idx + 1) % cycle.size]
}

private fun thinkingLevelLabel(level: Int?, model: DiscoveredModel?): String {
    if (level == null || level == 0) return "Авто"
    model?.supportedThinkingLevels?.firstOrNull { it.code == level }?.let { return it.label }
    return when (level) {
        1 -> "Низкий"
        4 -> "Средний"
        2 -> "Высокий"
        3 -> "Deep Think"
        else -> "Авто"
    }
}

private fun thinkingLevelShortLabel(level: Int?, model: DiscoveredModel?): String {
    if (level == null || level == 0) return "Авто"
    val full = model?.supportedThinkingLevels?.firstOrNull { it.code == level }?.label
    if (full != null) {
        return when {
            full.equals("Стандартный", ignoreCase = true) -> "Станд."
            full.equals("Deep Think", ignoreCase = true) -> "Deep"
            else -> full
        }
    }
    return when (level) {
        1 -> "Низкий"
        4 -> "Средний"
        2 -> "Высокий"
        3 -> "Deep"
        else -> "Авто"
    }
}

private fun activeToolLabel(toolCode: Int?): String? = when (toolCode) {
    14 -> "Изображения"
    11 -> "Видео"
    21 -> "Музыка"
    2 -> "Canvas"
    1 -> "Deep Research"
    24 -> "Обучение"
    40 -> "Задача"
    else -> null
}

private enum class ChatHistoryFilter(val label: String) {
    ALL("Все"),
    PINNED("Закреплённые"),
    TASKS("Задачи"),
    MEDIA("Медиа"),
    CANVAS("Canvas")
}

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
    onSelectToolSubOption: (Int, Int, Int) -> Unit = { _, _, _ -> },
    onSetThinkingLevel: (Int?) -> Unit,
    onAddAttachments: (List<Uri>) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSendMessage: (String) -> Unit,
    onUpdateDraftText: (String) -> Unit = {},
    onEnsureMentionsLoaded: () -> Unit = {},
    onStopGeneration: () -> Unit,
    onRegenerateLast: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDebugLog: () -> Unit,
    onOpenScheduled: () -> Unit = {},
    onOpenNotebooks: () -> Unit = {},
    onOpenSkills: () -> Unit = {},
    onOpenAgent: () -> Unit = {},
    onOpenLive: () -> Unit = {},
    onToggleSpeakMessage: (String, String) -> Unit = { _, _ -> },
    onExecuteShizukuCommand: (String) -> Unit = {},
    onToggleShizukuAi: (Boolean) -> Unit = {},
    onSnackbarShown: () -> Unit,
    onTogglePinChat: (String) -> Unit = {},
    onRenameChat: (String, String) -> Unit = { _, _ -> },
    onReplyToMessage: (ChatMessage) -> Unit = {},
    onCancelReply: () -> Unit = {},
    onEditUserMessage: (ChatMessage) -> Unit = {},
    onCancelEditUserMessage: () -> Unit = {},
    onQuoteText: (String) -> Unit = {},
    onSwitchAccount: (String) -> Unit = {},
    onAddAccount: () -> Unit = {},
    onRemoveAccount: (String) -> Unit = {},
    onEnterGuestMode: () -> Unit = {},
    onTakePhotoBitmap: (Bitmap) -> Unit = {},
    onAttachCodeSnippet: (String, String) -> Unit = { _, _ -> },
    onRefreshNotebooks: () -> Unit = {},
    onCreateNotebook: (String) -> Unit = {},
    onRefreshLibrary: () -> Unit = {},
    onAttachDriveFile: (String, String, String) -> Unit = { _, _, _ -> },
    onWebViewLibraryCaptured: (String, String?) -> Unit = { _, _ -> },
    onTogglePersonalIntelligence: (Boolean) -> Unit = {}
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val context = LocalContext.current
    var wasStreaming by remember { mutableStateOf(false) }
    var pendingDeleteAccount by remember { mutableStateOf<app.altsquad.gemini.data.SavedAccount?>(null) }
    val activeStreamLen = uiState.activeSession?.messages?.lastOrNull()?.let { it.text.length + (it.thoughts?.length ?: 0) } ?: 0
    LaunchedEffect(uiState.isStreaming, activeStreamLen) {
        if (uiState.isStreaming && activeStreamLen > 0) {
            NimbusHaptics.streamTick(context)
        }
        if (wasStreaming && !uiState.isStreaming && activeStreamLen > 0) {
            NimbusHaptics.responseComplete(context)
        }
        wasStreaming = uiState.isStreaming
    }

    val autoHandledMessageIds = remember { mutableSetOf<String>() }
    pendingDeleteAccount?.let { accToDelete ->
        var secondsLeft by remember(accToDelete.id) { mutableIntStateOf(5) }
        LaunchedEffect(accToDelete.id) {
            while (secondsLeft > 0) {
                kotlinx.coroutines.delay(1000)
                secondsLeft -= 1
            }
        }
        AlertDialog(
            onDismissRequest = { pendingDeleteAccount = null },
            title = { Text("Удалить аккаунт?") },
            text = {
                Text("Аккаунт ${accToDelete.label} будет удалён из списка сохранённых аккаунтов Nimbus. Чтобы войти снова, потребуется повторная авторизация.")
            },
            confirmButton = {
                TextButton(
                    enabled = secondsLeft == 0,
                    onClick = {
                        NimbusHaptics.warning(context)
                        val targetId = accToDelete.id
                        pendingDeleteAccount = null
                        onRemoveAccount(targetId)
                    }
                ) {
                    Text(
                        text = if (secondsLeft > 0) "Удалить (${secondsLeft}с)" else "Удалить",
                        color = if (secondsLeft == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAccount = null }) {
                    Text("Отмена")
                }
            }
        )
    }

    val latestAssistantMsg = uiState.activeSession?.messages?.lastOrNull()
    LaunchedEffect(
        uiState.isStreaming,
        latestAssistantMsg?.id,
        latestAssistantMsg?.isStreaming,
        latestAssistantMsg?.approvalCommand,
        latestAssistantMsg?.elicitationGroup,
        uiState.settings.autoApproveCommands,
        uiState.settings.autoSelectOptimalOption
    ) {
        val msg = latestAssistantMsg ?: return@LaunchedEffect
        if (uiState.isStreaming || msg.isUser || msg.isStreaming || msg.isError) return@LaunchedEffect
        if (uiState.settings.autoApproveCommands && !msg.approvalCommand.isNullOrBlank()) {
            if (autoHandledMessageIds.add("approve:${msg.id}")) {
                NimbusHaptics.confirm(context)
                val cmd = msg.approvalCommand
                if (cmd.startsWith("SHIZUKU: ")) {
                    onExecuteShizukuCommand(cmd.removePrefix("SHIZUKU: "))
                } else {
                    onSendMessage("Разрешить")
                }
            }
        } else if (uiState.settings.autoSelectOptimalOption &&
            msg.elicitationGroup != null &&
            msg.elicitationGroup.options.isNotEmpty()
        ) {
            if (autoHandledMessageIds.add("elicit:${msg.id}")) {
                val optimal = msg.elicitationGroup.options.firstOrNull { opt ->
                    val lbl = opt.label.lowercase()
                    lbl.contains("рекоменд") || lbl.contains("оптим") ||
                        lbl.contains("recommended") || lbl.contains("optimal") || lbl.contains("best")
                } ?: msg.elicitationGroup.options.first()
                NimbusHaptics.confirm(context)
                onSendMessage(optimal.query)
            }
        }
    }
    val authenticatedImageLoader = remember(context, authenticatedImageClient) {
        GeminiWebMediaBridge.init(context.applicationContext)
        ImageLoader.Builder(context)
            .okHttpClient { authenticatedImageClient }
            .components {
                add(GeminiGoogleImageFetcherFactory(authenticatedImageClient))
            }
            .crossfade(true)
            .build()
    }

    val inputText = uiState.draftText
    val setInputText: (String) -> Unit = { onUpdateDraftText(it) }
    var drawerSearch by rememberSaveable { mutableStateOf("") }
    var showModelMenu by remember { mutableStateOf(false) }
    var isHoldingModelMenu by remember { mutableStateOf(false) }
    var hoveredModelIndex by remember { mutableStateOf<Int?>(null) }
    var showAccountSheet by remember { mutableStateOf(false) }
    var isHoldingAccountMenu by remember { mutableStateOf(false) }
    var hoveredAccountItemIndex by remember { mutableStateOf<Int?>(null) }
    val density = LocalDensity.current
    var showLibrarySheet by remember { mutableStateOf(false) }
    var showMapPickerDialog by remember { mutableStateOf(false) }
    var showVideosSheet by remember { mutableStateOf(false) }
    var showAttachCodeDialog by remember { mutableStateOf(false) }
    var showDrivePickerDialog by remember { mutableStateOf(false) }
    var activeBrowserUrl by remember { mutableStateOf<String?>(null) }
    var showTaskOverviewSheet by remember { mutableStateOf(false) }
    var contextMenuSession by remember { mutableStateOf<ChatSession?>(null) }
    var chatPendingRename by remember { mutableStateOf<ChatSession?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var chatPendingDelete by remember { mutableStateOf<ChatSession?>(null) }
    var activeCanvasArtifact by remember { mutableStateOf<CanvasArtifact?>(null) }
    var previewImage by remember { mutableStateOf<GeneratedImage?>(null) }
    var previewVideo by remember { mutableStateOf<GeneratedVideo?>(null) }

    LaunchedEffect(uiState.editingMessage?.id) {
        val editing = uiState.editingMessage
        if (editing != null) {
            setInputText(editing.text)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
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

    val drivePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        val collected = mutableListOf<Uri>()
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { collected.add(it) }
            }
        }
        data.data?.let { if (it !in collected) collected.add(it) }
        if (collected.isNotEmpty()) {
            onAddAttachments(collected)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bmp ->
        if (bmp != null) {
            onTakePhotoBitmap(bmp)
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
    val lastMessage = activeMessages.lastOrNull()
    val lastMessageTextLen = lastMessage?.text?.length ?: 0
    val autoScrollOnReply = uiState.settings.autoScrollOnReply
    var lastObservedMessageCount by remember { mutableStateOf(activeMessages.size) }

    // Scroll to bottom smoothly when a new message is added (always for user messages,
    // and for AI messages when autoScrollOnReply is enabled).
    LaunchedEffect(activeMessages.size) {
        val count = activeMessages.size
        val isNewMessage = count > lastObservedMessageCount
        lastObservedMessageCount = count
        if (count > 0 && isNewMessage) {
            val isUserMessage = activeMessages.lastOrNull()?.isUser == true
            if (isUserMessage || autoScrollOnReply) {
                runCatching {
                    val info = listState.layoutInfo
                    val targetIndex = (info.totalItemsCount - 1).coerceAtLeast(0)
                    if (targetIndex - listState.firstVisibleItemIndex > 6) {
                        listState.scrollToItem((targetIndex - 2).coerceAtLeast(0))
                    }
                    listState.animateScrollToItem(targetIndex)
                    val updatedInfo = listState.layoutInfo
                    val lastVisible = updatedInfo.visibleItemsInfo.lastOrNull()
                    if (lastVisible != null) {
                        val remaining = (lastVisible.offset + lastVisible.size) -
                            updatedInfo.viewportEndOffset + updatedInfo.afterContentPadding
                        if (remaining > 0) {
                            listState.animateScrollBy(
                                remaining.toFloat(),
                                tween(160, easing = FastOutSlowInEasing)
                            )
                        }
                    }
                }
            }
        }
    }

    // While AI is streaming text, follow the bottom directly (no cancelled/restarted animations)
    // only when autoScrollOnReply is enabled and the user has not scrolled up.
    LaunchedEffect(lastMessageTextLen, autoScrollOnReply) {
        if (!autoScrollOnReply || activeMessages.isEmpty() || lastMessage?.isUser == true) {
            return@LaunchedEffect
        }
        if (listState.isScrollInProgress) return@LaunchedEffect
        val info = listState.layoutInfo
        val lastVisible = info.visibleItemsInfo.lastOrNull() ?: return@LaunchedEffect
        val total = info.totalItemsCount
        val remaining = (lastVisible.offset + lastVisible.size) - info.viewportEndOffset + info.afterContentPadding
        val nearBottom = lastVisible.index >= total - 2 && remaining < 480
        if (nearBottom && remaining > 0) {
            runCatching {
                listState.scrollBy(remaining.toFloat())
            }
        }
    }

    if (contextMenuSession != null) {
        val target = contextMenuSession!!
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { contextMenuSession = null },
            sheetState = sheetState,
        dragHandle = { NimbusCleanDragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                DrawerContextMenuRow(
                    icon = Icons.Rounded.Share,
                    label = "Поделиться чатом",
                    onClick = {
                        contextMenuSession = null
                        val formatted = if (target.messages.isNotEmpty()) {
                            buildString {
                                appendLine(target.title.ifBlank { "Чат Gemini" })
                                appendLine()
                                target.messages.forEach { msg ->
                                    if (msg.text.isNotBlank()) {
                                        val author = if (msg.isUser) "Вы" else "Gemini"
                                        appendLine("$author:")
                                        appendLine(msg.text.trim())
                                        appendLine()
                                    }
                                }
                            }.trim()
                        } else {
                            target.title.ifBlank { "Чат Gemini" }
                        }
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, target.title.ifBlank { "Чат Gemini" })
                            putExtra(Intent.EXTRA_TEXT, formatted)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Поделиться чатом"))
                    }
                )
                DrawerContextMenuRow(
                    icon = Icons.Rounded.PushPin,
                    label = if (target.isPinned) "Открепить" else "Закрепить",
                    onClick = {
                        NimbusHaptics.toggle(context, !target.isPinned)
                        contextMenuSession = null
                        onTogglePinChat(target.id)
                    }
                )
                DrawerContextMenuRow(
                    icon = Icons.Rounded.Edit,
                    label = "Переименовать",
                    onClick = {
                        contextMenuSession = null
                        renameDraft = target.title
                        chatPendingRename = target
                    }
                )
                DrawerContextMenuRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Удалить",
                    tint = MaterialTheme.colorScheme.error,
                    onClick = {
                        contextMenuSession = null
                        chatPendingDelete = target
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (chatPendingRename != null) {
        val target = chatPendingRename!!
        AlertDialog(
            onDismissRequest = { chatPendingRename = null },
            title = { Text("Переименовать чат") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    placeholder = { Text("Название чата") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameDraft.trim().isNotEmpty(),
                    onClick = {
                        val nextTitle = renameDraft.trim()
                        chatPendingRename = null
                        if (nextTitle.isNotEmpty()) {
                            NimbusHaptics.confirm(context)
                            onRenameChat(target.id, nextTitle)
                        }
                    }
                ) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                TextButton(onClick = { chatPendingRename = null }) {
                    Text("Отмена")
                }
            }
        )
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

    previewVideo?.let { vid ->
        VideoPlayerDialog(
            video = vid,
            httpClient = authenticatedImageClient,
            onDismiss = { previewVideo = null }
        )
    }

    if (previewImage != null) {
        FullscreenImageDialog(
            image = previewImage!!,
            imageLoader = authenticatedImageLoader,
            onDismiss = { previewImage = null }
        )
    }

    if (activeBrowserUrl != null) {
        TaskBrowserDialog(
            initialUrl = activeBrowserUrl!!,
            onDismiss = { activeBrowserUrl = null }
        )
    }

    if (showTaskOverviewSheet) {
        val allTaskSteps = remember(activeMessages) {
            activeMessages.flatMap { it.taskSteps }
        }
        val anyStreaming = remember(activeMessages) {
            activeMessages.any { it.isStreaming }
        }
        TaskOverviewSheet(
            steps = allTaskSteps,
            isStreaming = anyStreaming,
            onOpenBrowser = { url ->
                showTaskOverviewSheet = false
                activeBrowserUrl = url
            },
            onDismiss = { showTaskOverviewSheet = false }
        )
    }

    LibraryWebViewExtractor(
        enabled = uiState.isLibraryWebViewSyncNeeded && !uiState.isGuestMode,
        onLibraryCaptured = onWebViewLibraryCaptured
    )



    if (showAttachCodeDialog) {
        AttachCodeSnippetDialog(
            onDismiss = { showAttachCodeDialog = false },
            onConfirm = { fileName, code ->
                showAttachCodeDialog = false
                onAttachCodeSnippet(fileName, code)
            }
        )
    }

    if (showMapPickerDialog && uiState.settings.mapsEnabled) {
        MapPlacePickerDialog(
            onDismiss = { showMapPickerDialog = false },
            onConfirmPlace = { place ->
                showMapPickerDialog = false
                val coords = String.format(java.util.Locale.US, "%.4f, %.4f", place.latitude, place.longitude)
                val placeSnippet = "${place.label} ($coords)"
                setInputText(
                    if (inputText.isBlank()) {
                        "Расскажи об этой области: $placeSnippet"
                    } else {
                        "$inputText — $placeSnippet"
                    }
                )
            }
        )
    }

    if (showLibrarySheet) {
        MediaLibrarySheet(
            sessions = uiState.sessions,
            serverDocuments = uiState.libraryDocuments,
            serverMedia = uiState.libraryMedia,
            isLoading = uiState.isLoadingLibrary,
            imageLoader = authenticatedImageLoader,
            httpClient = authenticatedImageClient,
            videosOnly = false,
            onDismiss = { showLibrarySheet = false },
            onRefresh = onRefreshLibrary,
            onOpenConversation = { cid ->
                showLibrarySheet = false
                val target = uiState.sessions.firstOrNull { it.cid == cid }
                if (target != null) {
                    onSelectChat(target.id)
                }
            },
            onImageClick = { img ->
                showLibrarySheet = false
                previewImage = img
            },
            onVideoClick = { video ->
                showLibrarySheet = false
                previewVideo = video
            },
            onStartCreateVideo = {
                showLibrarySheet = false
                onCreateNewChat()
                onSetToolMode(11)
            }
        )
    }

    if (showVideosSheet) {
        MediaLibrarySheet(
            sessions = uiState.sessions,
            serverDocuments = uiState.libraryDocuments,
            serverMedia = uiState.libraryMedia,
            isLoading = uiState.isLoadingLibrary,
            imageLoader = authenticatedImageLoader,
            httpClient = authenticatedImageClient,
            videosOnly = true,
            onDismiss = { showVideosSheet = false },
            onRefresh = onRefreshLibrary,
            onOpenConversation = { cid ->
                showVideosSheet = false
                val target = uiState.sessions.firstOrNull { it.cid == cid }
                if (target != null) {
                    onSelectChat(target.id)
                }
            },
            onImageClick = { img ->
                showVideosSheet = false
                previewImage = img
            },
            onVideoClick = { video ->
                showVideosSheet = false
                previewVideo = video
            },
            onStartCreateVideo = {
                showVideosSheet = false
                onCreateNewChat()
                onSetToolMode(11)
            }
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
                onLongClickChat = { session ->
                    contextMenuSession = session
                },
                isGuestMode = uiState.isGuestMode,
                onAddAccount = {
                    scope.launch { drawerState.close() }
                    onAddAccount()
                },
                onOpenLibrary = {
                    scope.launch { drawerState.close() }
                    showLibrarySheet = true
                            onRefreshLibrary()
                },
                onOpenVideos = {
                    scope.launch { drawerState.close() }
                    showVideosSheet = true
                            onRefreshLibrary()
                },
                onOpenAgent = {
                    scope.launch { drawerState.close() }
                    onOpenAgent()
                },
                onOpenScheduled = {
                    scope.launch { drawerState.close() }
                    onOpenScheduled()
                },
                onOpenNotebooks = {
                    scope.launch { drawerState.close() }
                    onOpenNotebooks()
                },
                onOpenSkills = {
                    scope.launch { drawerState.close() }
                    onOpenSkills()
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                }
            )
        }
    ) {
        val effectiveTaskMode = if (activeMessages.isNotEmpty()) {
            uiState.activeSession?.isTaskMode == true
        } else {
            uiState.isTaskMode
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            val resolvedHeaderStyle = ChatHeaderStyle.fromString(uiState.settings.chatHeaderStyle)
            if (activeMessages.isEmpty() && resolvedHeaderStyle != ChatHeaderStyle.HUG) {
                AmbientBottomGlow(
                    isTaskMode = effectiveTaskMode,
                    isTemporaryChat = uiState.isTemporaryChat,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Scaffold(
                containerColor = Color.Transparent
            ) { _ ->
                var headerHeightPx by remember { mutableIntStateOf(0) }
                var bottomBarHeightPx by remember { mutableIntStateOf(0) }
                var backdropHeightPx by remember { mutableIntStateOf(0) }
                val chatBackdropLayer = rememberGraphicsLayer()
                val density = LocalDensity.current
                val headerClearanceDp = remember(headerHeightPx, density) {
                    val measured = with(density) { headerHeightPx.toDp() }
                    if (headerHeightPx > 0) (measured - 24.dp).coerceAtLeast(80.dp) else 96.dp
                }
                val bottomBarClearanceDp = remember(bottomBarHeightPx, density) {
                    val measured = with(density) { bottomBarHeightPx.toDp() }
                    if (bottomBarHeightPx > 0) measured else 104.dp
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { backdropHeightPx = it.height }
                ) {
                    val isProgressiveBlur = resolvedHeaderStyle == ChatHeaderStyle.PROGRESSIVE_BLUR
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                if (isProgressiveBlur && !chatBackdropLayer.isReleased) {
                                    chatBackdropLayer.record {
                                        this@drawWithContent.drawContent()
                                    }
                                    drawLayer(chatBackdropLayer)
                                } else {
                                    drawContent()
                                }
                            }
                    ) {
                    if (activeMessages.isEmpty()) {
                        EmptyChatGreeting(
                            isTaskMode = effectiveTaskMode,
                            isTemporaryChat = uiState.isTemporaryChat,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = headerClearanceDp, bottom = bottomBarClearanceDp)
                        )
                    } else {
                        var visibleMessageCount by remember(uiState.activeSessionId, uiState.isTemporaryChat) {
                            mutableIntStateOf(16)
                        }
                        val displayedMessages = remember(activeMessages, visibleMessageCount) {
                            if (activeMessages.size <= visibleMessageCount) {
                                activeMessages
                            } else {
                                activeMessages.takeLast(visibleMessageCount)
                            }
                        }
                        val hasOlderMessages = activeMessages.size > displayedMessages.size
                        LaunchedEffect(listState, activeMessages.size, visibleMessageCount) {
                            snapshotFlow { listState.firstVisibleItemIndex }
                                .collect { firstIdx ->
                                    if (firstIdx <= 1 && visibleMessageCount < activeMessages.size) {
                                        val prevCount = displayedMessages.size
                                        val nextCount = (visibleMessageCount + 20).coerceAtMost(activeMessages.size)
                                        val added = nextCount - prevCount
                                        if (added > 0) {
                                            val curOffset = listState.firstVisibleItemScrollOffset
                                            visibleMessageCount = nextCount
                                            runCatching {
                                                listState.scrollToItem(firstIdx + added, curOffset)
                                            }
                                        }
                                    }
                                }
                        }

                        val lastAssistantId = activeMessages.lastOrNull { !it.isUser }?.id
                        val activeSessionCid = uiState.activeSession?.cid
                        key(uiState.activeSessionId, uiState.isTemporaryChat) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = headerClearanceDp + 10.dp,
                                bottom = bottomBarClearanceDp + 12.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            if (hasOlderMessages) {
                                item(key = "load_older_messages_hint") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        TextButton(
                                            onClick = {
                                                visibleMessageCount = (visibleMessageCount + 20).coerceAtMost(activeMessages.size)
                                            }
                                        ) {
                                            Text(
                                                text = "Загрузить предыдущие сообщения (${activeMessages.size - displayedMessages.size})",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    }
                                }
                            }
                            itemsIndexed(displayedMessages, key = { _, it -> it.id }) { index, message ->
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    if (message.isUser) {
                                        val shizukuOutput = remember(message.text) { parseShizukuOutputMessage(message.text) }
                                        if (shizukuOutput != null) {
                                            ShizukuExecutionCard(
                                                result = shizukuOutput,
                                                onCopied = {
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar("Вывод Shizuku скопирован")
                                                    }
                                                }
                                            )
                                        } else {
                                            UserMessageBubble(
                                                message = message,
                                                onEdit = { onEditUserMessage(message) },
                                                onImageClick = { previewImage = it }
                                            )
                                        }
                                    } else {
                                        val nextMessage = displayedMessages.getOrNull(index + 1)
                                        val hideExecutedShizukuApproval =
                                            message.approvalCommand?.startsWith("SHIZUKU: ") == true &&
                                                nextMessage != null &&
                                                nextMessage.isUser &&
                                                parseShizukuOutputMessage(nextMessage.text) != null
                                        val displayMessage = if (hideExecutedShizukuApproval) {
                                            message.copy(approvalCommand = null)
                                        } else {
                                            message
                                        }
                                        AssistantMessageBlock(
                                            message = displayMessage,
                                            sessionCid = activeSessionCid,
                                            isLastAssistant = message.id == lastAssistantId,
                                            showThoughtsByDefault = uiState.settings.showThoughtsByDefault,
                                            imageLoader = authenticatedImageLoader,
                                            httpClient = authenticatedImageClient,
                                            onImageClick = { previewImage = it },
                                            onOpenCanvas = { activeCanvasArtifact = it },
                                            onOpenBrowser = { url -> activeBrowserUrl = url },
                                            onApprovalDecision = { allow ->
                                                if (allow) NimbusHaptics.confirm(context) else NimbusHaptics.warning(context)
                                                val cmd = message.approvalCommand
                                                val isShizukuCmd = cmd != null && (
                                                    cmd.startsWith("SHIZUKU: ") ||
                                                        (uiState.settings.shizukuAiEnabled && cmd.trim().startsWith("adb shell ", ignoreCase = true))
                                                    )
                                                if (isShizukuCmd && cmd != null) {
                                                    if (allow) {
                                                        onExecuteShizukuCommand(cmd)
                                                    } else {
                                                        onSendMessage("Не разрешать выполнение команды Shizuku")
                                                    }
                                                } else {
                                                    onSendMessage(if (allow) "Разрешить" else "Не разрешать")
                                                }
                                            },
                                            onSelectElicitation = { query ->
                                                NimbusHaptics.confirm(context)
                                                onSendMessage(query)
                                            },
                                            onQuoteText = onQuoteText,
                                            onRegenerate = onRegenerateLast,
                                            isSpeakingMessage = uiState.speakingMessageId == message.id,
                                            onToggleSpeak = { onToggleSpeakMessage(message.id, message.text) },
                                            onReplyToMessage = onReplyToMessage,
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

                    // Full-bleed overlaid header so messages scroll behind HUG / PROGRESSIVE_BLUR / GRADIENT
                    val haptics = LocalHapticFeedback.current
                    val headerToolLabel = activeToolLabel(uiState.selectedToolMode)
                        ?: if (effectiveTaskMode && activeMessages.isNotEmpty()) "Задача" else null
                    val modelDisplayTitle = stripGeminiPrefix(
                        uiState.selectedModel?.displayName?.ifBlank { uiState.selectedModel?.shortName }
                    ).ifEmpty { "Модель" }

                    val headerStyle = ChatHeaderStyle.fromString(uiState.settings.chatHeaderStyle)
                    val useHeaderIconPills = headerStyle == ChatHeaderStyle.PROGRESSIVE_BLUR ||
                        headerStyle == ChatHeaderStyle.GRADIENT
                    val headerPillColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    val headerPillBorder: BorderStroke? = null

                    ChatHeaderContainer(
                        style = headerStyle,
                        backdropLayer = chatBackdropLayer,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .zIndex(10f)
                            .onSizeChanged { headerHeightPx = it.height }
                    ) {
                        var isScrubbingThinking by remember { mutableStateOf(false) }
                        var scrubThinkingPreview by remember { mutableStateOf<Int?>(null) }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            TopAppBar(
                                navigationIcon = {
                                    val menuBtn: @Composable () -> Unit = {
                                        IconButton(
                                            onClick = {
                                                NimbusHaptics.tap(context)
                                                scope.launch { drawerState.open() }
                                            },
                                            modifier = if (useHeaderIconPills) Modifier.size(40.dp) else Modifier
                                        ) {
                                            TwoLineMenuIcon(
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    if (useHeaderIconPills) {
                                        Surface(
                                            shape = CircleShape,
                                            color = headerPillColor,
                                            border = headerPillBorder,
                                            modifier = Modifier.padding(start = 8.dp).size(40.dp)
                                        ) { menuBtn() }
                                    } else {
                                        menuBtn()
                                    }
                                },
                                title = {
                                    val latestModels by rememberUpdatedState(uiState.availableModels)
                                    val latestShowModelMenu by rememberUpdatedState(showModelMenu)
                                    val latestOnSelectModel by rememberUpdatedState(onSelectModel)
                                    Box {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (showModelMenu) {
                                                MaterialTheme.colorScheme.surfaceContainerHighest
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .pointerInput(Unit) {
                                                    val rowHeightPx = with(density) { 48.dp.toPx() }
                                                    val topOffsetPx = with(density) { 52.dp.toPx() }
                                                    awaitEachGesture {
                                                        val down = awaitFirstDown(requireUnconsumed = false)
                                                        down.consume()
                                                        val quickUp = withTimeoutOrNull(200L) {
                                                            while (true) {
                                                                val event = awaitPointerEvent()
                                                                val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                                                                if (!change.pressed) {
                                                                    change.consume()
                                                                    return@withTimeoutOrNull true
                                                                }
                                                            }
                                                            @Suppress("UNREACHABLE_CODE")
                                                            false
                                                        }
                                                        if (quickUp == true) {
                                                            NimbusHaptics.tick(context)
                                                            isHoldingModelMenu = false
                                                            hoveredModelIndex = null
                                                            showModelMenu = !latestShowModelMenu
                                                            return@awaitEachGesture
                                                        }
                                                        // Single-hold gesture -> open anchored menu; keep open on release in place,
                                                        // close only if an item is selected or finger dragged outside all items.
                                                        val triggerSlopPx = with(density) { 28.dp.toPx() }
                                                        val menuMinXPx = with(density) { -24.dp.toPx() }
                                                        val menuMaxXPx = with(density) { 260.dp.toPx() }
                                                        NimbusHaptics.confirm(context)
                                                        isHoldingModelMenu = true
                                                        showModelMenu = true
                                                        hoveredModelIndex = null
                                                        var lastHover: Int? = null
                                                        var draggedOutside = false
                                                        var shouldClose = false
                                                        try {
                                                            while (true) {
                                                                val event = awaitPointerEvent()
                                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                                change.consume()
                                                                if (!change.pressed) break
                                                                val models = latestModels
                                                                val relY = change.position.y - topOffsetPx
                                                                val inHorizontalMenu = change.position.x in menuMinXPx..menuMaxXPx
                                                                val nextIdx = if (relY >= 0f && inHorizontalMenu && models.isNotEmpty()) {
                                                                    val idx = (relY / rowHeightPx).toInt()
                                                                    if (idx in models.indices) idx else null
                                                                } else {
                                                                    null
                                                                }
                                                                val inTrigger = change.position.y >= -triggerSlopPx &&
                                                                    change.position.y < topOffsetPx &&
                                                                    kotlin.math.abs(change.position.x - down.position.x) <= triggerSlopPx * 2.6f
                                                                draggedOutside = !inTrigger && nextIdx == null
                                                                if (nextIdx != lastHover) {
                                                                    lastHover = nextIdx
                                                                    hoveredModelIndex = nextIdx
                                                                    if (nextIdx != null) {
                                                                        NimbusHaptics.tick(context)
                                                                    }
                                                                }
                                                            }
                                                            val chosenIdx = lastHover
                                                            val models = latestModels
                                                            if (chosenIdx != null && chosenIdx in models.indices) {
                                                                NimbusHaptics.confirm(context)
                                                                latestOnSelectModel(models[chosenIdx])
                                                                shouldClose = true
                                                            } else if (draggedOutside) {
                                                                shouldClose = true
                                                            }
                                                        } finally {
                                                            hoveredModelIndex = null
                                                            if (shouldClose) {
                                                                showModelMenu = false
                                                            } else {
                                                                isHoldingModelMenu = false
                                                            }
                                                        }
                                                    }
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = modelDisplayTitle,
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.widthIn(max = 152.dp)
                                                )
                                                Icon(
                                                    imageVector = if (showModelMenu) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                                    contentDescription = "Выбрать модель",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        val modelMenuTransition = remember { MutableTransitionState(false) }
                                        modelMenuTransition.targetState = showModelMenu
                                        if (!modelMenuTransition.currentState && !modelMenuTransition.targetState && isHoldingModelMenu) {
                                            isHoldingModelMenu = false
                                        }
                                        if (modelMenuTransition.currentState || modelMenuTransition.targetState) {
                                            val popupY = with(density) { 46.dp.roundToPx() }
                                            Popup(
                                                alignment = Alignment.TopStart,
                                                offset = IntOffset(0, popupY),
                                                onDismissRequest = {
                                                    showModelMenu = false
                                                    isHoldingModelMenu = false
                                                    hoveredModelIndex = null
                                                },
                                                properties = PopupProperties(
                                                    focusable = !isHoldingModelMenu,
                                                    dismissOnBackPress = true,
                                                    dismissOnClickOutside = !isHoldingModelMenu
                                                )
                                            ) {
                                                androidx.compose.animation.AnimatedVisibility(
                                                    visibleState = modelMenuTransition,
                                                    enter = fadeIn(expressiveEffectsSpring()) +
                                                        scaleIn(
                                                            animationSpec = expressiveFastSpatialSpring(),
                                                            initialScale = 0.86f,
                                                            transformOrigin = TransformOrigin(0.15f, 0f)
                                                        ),
                                                    exit = fadeOut(expressiveEffectsSpring()) +
                                                        scaleOut(
                                                            animationSpec = expressiveFastSpatialSpring(),
                                                            targetScale = 0.88f,
                                                            transformOrigin = TransformOrigin(0.15f, 0f)
                                                        )
                                                ) {
                                                    ModelSelectorPopover(
                                                        models = uiState.availableModels,
                                                        selectedModel = uiState.selectedModel,
                                                        hoveredIndex = hoveredModelIndex,
                                                        onSelectModel = { model ->
                                                            NimbusHaptics.confirm(context)
                                                            onSelectModel(model)
                                                            showModelMenu = false
                                                            isHoldingModelMenu = false
                                                            hoveredModelIndex = null
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                },
                                actions = {
                                    val hasActiveTaskOrSubagent = remember(activeMessages) {
                                        activeMessages.any { msg -> msg.taskSteps.isNotEmpty() }
                                    }
                                    AnimatedVisibility(
                                        visible = !isScrubbingThinking && hasActiveTaskOrSubagent,
                                        enter = fadeIn(expressiveEffectsSpring()) + expandHorizontally(expressiveFastSpatialSpring()),
                                        exit = fadeOut(expressiveEffectsSpring()) + shrinkHorizontally(expressiveFastSpatialSpring())
                                    ) {
                                        val taskBtn: @Composable () -> Unit = {
                                            IconButton(
                                                onClick = {
                                                    NimbusHaptics.tick(context)
                                                    showTaskOverviewSheet = true
                                                },
                                                modifier = if (useHeaderIconPills) Modifier.size(40.dp) else Modifier
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Checklist,
                                                    contentDescription = "Задачи и субагенты",
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                        if (useHeaderIconPills) {
                                            Surface(
                                                shape = CircleShape,
                                                color = headerPillColor,
                                                border = headerPillBorder,
                                                modifier = Modifier.padding(end = 4.dp).size(40.dp)
                                            ) { taskBtn() }
                                        } else {
                                            taskBtn()
                                        }
                                    }
                                    val activeToolCode = uiState.selectedToolMode
                                    AnimatedVisibility(
                                        visible = !isScrubbingThinking && activeToolCode != null,
                                        enter = fadeIn(expressiveEffectsSpring()) + expandHorizontally(expressiveFastSpatialSpring()),
                                        exit = fadeOut(expressiveEffectsSpring()) + shrinkHorizontally(expressiveFastSpatialSpring())
                                    ) {
                                        val toolIcon = when (activeToolCode) {
                                            14 -> Icons.Rounded.Image
                                            11 -> Icons.Rounded.Movie
                                            21 -> Icons.Rounded.MusicNote
                                            2 -> Icons.Rounded.DashboardCustomize
                                            1 -> Icons.Rounded.TravelExplore
                                            24 -> Icons.Rounded.School
                                            40 -> Icons.Rounded.TaskAlt
                                            else -> Icons.Rounded.AutoAwesome
                                        }
                                        val pillLabel = headerToolLabel ?: "Режим"
                                        Surface(
                                            onClick = {
                                                NimbusHaptics.tick(context)
                                                onSetToolMode(null)
                                                scope.launch {
                                                    snackbarHostState.currentSnackbarData?.dismiss()
                                                    snackbarHostState.showSnackbar("Режим отключён")
                                                }
                                            },
                                            shape = RoundedCornerShape(999.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier
                                                .padding(end = 4.dp)
                                                .height(30.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(start = 9.dp, end = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = toolIcon,
                                                    contentDescription = pillLabel,
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Text(
                                                    text = pillLabel,
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Отключить режим",
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.72f),
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }

                                    val latestThinkingLevel by rememberUpdatedState(uiState.thinkingLevelOverride?.takeIf { it != 0 })
                                    val latestSelectedModel by rememberUpdatedState(uiState.selectedModel)
                                    val latestOnSetThinking by rememberUpdatedState(onSetThinkingLevel)
                                    val thinkingSteps = remember(uiState.selectedModel) {
                                        thinkingLevelCycle(uiState.selectedModel)
                                    }
                                    val scrubWidthDp by animateDpAsState(
                                        targetValue = if (isScrubbingThinking) 216.dp else 40.dp,
                                        animationSpec = expressiveFastSpatialSpring(),
                                        label = "thinking_scrub_width"
                                    )
                                    val activeDisplayLevel = if (isScrubbingThinking) scrubThinkingPreview else latestThinkingLevel

                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (isScrubbingThinking) {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        } else if (useHeaderIconPills) {
                                            headerPillColor
                                        } else {
                                            Color.Transparent
                                        },
                                        border = if (isScrubbingThinking) null else headerPillBorder,
                                        modifier = Modifier
                                            .padding(end = if (isScrubbingThinking) 8.dp else 4.dp)
                                            .width(scrubWidthDp)
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .pointerInput(Unit) {
                                                val dragSlopPx = with(density) { 8.dp.toPx() }
                                                val scrubFullWidthPx = with(density) { 216.dp.toPx() }
                                                val trackLeftPadPx = with(density) { 18.dp.toPx() }
                                                val trackRightPadPx = with(density) { 64.dp.toPx() }
                                                awaitEachGesture {
                                                    val down = awaitFirstDown(requireUnconsumed = false)
                                                    down.consume()
                                                    var enteredScrub = false
                                                    val quickUp = withTimeoutOrNull(180L) {
                                                        while (true) {
                                                            val event = awaitPointerEvent()
                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                                                            if (!change.pressed) {
                                                                change.consume()
                                                                return@withTimeoutOrNull true
                                                            }
                                                            if (kotlin.math.abs(change.position.x - down.position.x) > dragSlopPx) {
                                                                change.consume()
                                                                enteredScrub = true
                                                                return@withTimeoutOrNull false
                                                            }
                                                        }
                                                        @Suppress("UNREACHABLE_CODE")
                                                        false
                                                    }
                                                    if (quickUp == true) {
                                                        val cycle = thinkingLevelCycle(latestSelectedModel)
                                                        if (cycle.size <= 1) {
                                                            NimbusHaptics.tick(context)
                                                            scope.launch {
                                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                                snackbarHostState.showSnackbar("Для этой модели уровень выбирается автоматически")
                                                            }
                                                        } else {
                                                            NimbusHaptics.tick(context)
                                                            val next = nextThinkingLevel(latestThinkingLevel, latestSelectedModel)
                                                            latestOnSetThinking(next)
                                                            scope.launch {
                                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                                snackbarHostState.showSnackbar("Рассуждения: ${thinkingLevelLabel(next, latestSelectedModel)}")
                                                            }
                                                        }
                                                        return@awaitEachGesture
                                                    }

                                                    val cycle = thinkingLevelCycle(latestSelectedModel)
                                                    if (cycle.size <= 1) {
                                                        NimbusHaptics.tick(context)
                                                        scope.launch {
                                                            snackbarHostState.currentSnackbarData?.dismiss()
                                                            snackbarHostState.showSnackbar("Для этой модели уровень выбирается автоматически")
                                                        }
                                                        // Drain until release
                                                        while (true) {
                                                            val event = awaitPointerEvent()
                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                            change.consume()
                                                            if (!change.pressed) break
                                                        }
                                                        return@awaitEachGesture
                                                    }

                                                    // Hold-to-scrub mode: hide neighboring buttons and expand inline stepped slider
                                                    NimbusHaptics.confirm(context)
                                                    isScrubbingThinking = true
                                                    var currentPreview: Int? = latestThinkingLevel.takeIf { it in cycle }
                                                    scrubThinkingPreview = currentPreview
                                                    var hasDragged = enteredScrub
                                                    var initialAnchorX: Float? = null
                                                    try {
                                                        while (true) {
                                                            val event = awaitPointerEvent()
                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                            change.consume()
                                                            if (!change.pressed) break

                                                            val currentWidth = size.width.toFloat().coerceAtLeast(scrubFullWidthPx * 0.65f)
                                                            if (initialAnchorX == null && size.width >= (scrubFullWidthPx * 0.85f)) {
                                                                initialAnchorX = change.position.x
                                                            }
                                                            if (!hasDragged) {
                                                                val anchor = initialAnchorX ?: down.position.x
                                                                if (kotlin.math.abs(change.position.x - anchor) > dragSlopPx) {
                                                                    hasDragged = true
                                                                }
                                                            }
                                                            if (hasDragged) {
                                                                val usable = (currentWidth - trackLeftPadPx - trackRightPadPx).coerceAtLeast(1f)
                                                                val fraction = ((change.position.x - trackLeftPadPx) / usable).coerceIn(0f, 1f)
                                                                val idx = (fraction * (cycle.size - 1)).roundToInt().coerceIn(0, cycle.lastIndex)
                                                                val nextLevel = cycle[idx]
                                                                if (nextLevel != currentPreview) {
                                                                    currentPreview = nextLevel
                                                                    scrubThinkingPreview = nextLevel
                                                                    NimbusHaptics.tick(context)
                                                                }
                                                            }
                                                        }
                                                        if (currentPreview != latestThinkingLevel) {
                                                            NimbusHaptics.confirm(context)
                                                            latestOnSetThinking(currentPreview)
                                                            scope.launch {
                                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                                snackbarHostState.showSnackbar("Рассуждения: ${thinkingLevelLabel(currentPreview, latestSelectedModel)}")
                                                            }
                                                        }
                                                    } finally {
                                                        isScrubbingThinking = false
                                                        scrubThinkingPreview = null
                                                    }
                                                }
                                            }
                                    ) {
                                        if (isScrubbingThinking) {
                                            ThinkingInlineScrubTrack(
                                                steps = thinkingSteps,
                                                selectedLevel = activeDisplayLevel,
                                                model = uiState.selectedModel,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                                ThinkingSpeedometerGraphic(
                                                    thinkingLevel = latestThinkingLevel,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        }
                                    }

                                    AnimatedVisibility(
                                        visible = !isScrubbingThinking && !uiState.isGuestMode,
                                        enter = fadeIn(expressiveEffectsSpring()) + expandHorizontally(expressiveFastSpatialSpring()),
                                        exit = fadeOut(expressiveEffectsSpring()) + shrinkHorizontally(expressiveFastSpatialSpring())
                                    ) {
                                        val ghostBtn: @Composable () -> Unit = {
                                            IconButton(
                                                onClick = {
                                                    NimbusHaptics.toggle(context, !uiState.isTemporaryChat)
                                                    onToggleTemporaryChat()
                                                },
                                                modifier = if (useHeaderIconPills) Modifier.size(40.dp) else Modifier
                                            ) {
                                                if (uiState.isTemporaryChat) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Close,
                                                        contentDescription = "Закрыть временный чат",
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                } else {
                                                    GhostIcon(
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                        if (useHeaderIconPills) {
                                            Surface(
                                                shape = CircleShape,
                                                color = headerPillColor,
                                                border = headerPillBorder,
                                                modifier = Modifier.padding(end = 4.dp).size(40.dp)
                                            ) { ghostBtn() }
                                        } else {
                                            ghostBtn()
                                        }
                                    }

                                    if (!isScrubbingThinking) {
                                        Spacer(modifier = Modifier.width(2.dp))
                                    }

                                    val latestSavedAccounts by rememberUpdatedState(uiState.savedAccounts)
                                    val latestIsGuest by rememberUpdatedState(uiState.isGuestMode)
                                    val latestActiveAccId by rememberUpdatedState(uiState.activeAccountId)
                                    val latestShowAccSheet by rememberUpdatedState(showAccountSheet)
                                    val latestOnSwitchAcc by rememberUpdatedState(onSwitchAccount)
                                    val latestOnAddAcc by rememberUpdatedState(onAddAccount)
                                    val latestOnEnterGuest by rememberUpdatedState(onEnterGuestMode)
                                    val latestOnOpenSettings by rememberUpdatedState(onOpenSettings)
                                    AnimatedVisibility(
                                        visible = !isScrubbingThinking,
                                        enter = fadeIn(expressiveEffectsSpring()) + expandHorizontally(expressiveFastSpatialSpring()),
                                        exit = fadeOut(expressiveEffectsSpring()) + shrinkHorizontally(expressiveFastSpatialSpring())
                                    ) {
                                        Box(modifier = Modifier.padding(end = 8.dp)) {
                                        WavyAvatarLimitRing(
                                            ringMode = if (uiState.isGuestMode) {
                                                AvatarLimitRingMode.HIDDEN
                                            } else {
                                                uiState.settings.avatarLimitRingMode
                                            },
                                            usageLimits = uiState.realUsageLimits
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .pointerInput(Unit) {
                                                        val accountRowPx = with(density) { 52.dp.toPx() }
                                                        val actionRowPx = with(density) { 46.dp.toPx() }
                                                        val dividerPx = with(density) { 10.dp.toPx() }
                                                        val topOffsetPx = with(density) { 52.dp.toPx() }
                                                        awaitEachGesture {
                                                            val down = awaitFirstDown(requireUnconsumed = false)
                                                            down.consume()
                                                            val quickUp = withTimeoutOrNull(200L) {
                                                                while (true) {
                                                                    val event = awaitPointerEvent()
                                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                                                                    if (!change.pressed) {
                                                                        change.consume()
                                                                        return@withTimeoutOrNull true
                                                                    }
                                                                }
                                                                @Suppress("UNREACHABLE_CODE")
                                                                false
                                                            }
                                                            if (quickUp == true) {
                                                                NimbusHaptics.tick(context)
                                                                isHoldingAccountMenu = false
                                                                hoveredAccountItemIndex = null
                                                                showAccountSheet = !latestShowAccSheet
                                                                return@awaitEachGesture
                                                            }
                                                            val triggerSlopPx = with(density) { 28.dp.toPx() }
                                                            val menuMinXPx = with(density) { -248.dp.toPx() }
                                                            val menuMaxXPx = with(density) { 48.dp.toPx() }
                                                            NimbusHaptics.confirm(context)
                                                            isHoldingAccountMenu = true
                                                            showAccountSheet = true
                                                            hoveredAccountItemIndex = null
                                                            var lastHover: Int? = null
                                                            var draggedOutside = false
                                                            var shouldClose = false
                                                            try {
                                                                while (true) {
                                                                    val event = awaitPointerEvent()
                                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                                    change.consume()
                                                                    if (!change.pressed) break
                                                                    val accs = latestSavedAccounts
                                                                    val isGuest = latestIsGuest
                                                                    val actionCount = if (isGuest) 2 else 3
                                                                    val accountsBlockPx = accs.size * accountRowPx
                                                                    val relY = change.position.y - topOffsetPx
                                                                    val inHorizontalMenu = change.position.x in menuMinXPx..menuMaxXPx
                                                                    val nextIdx = if (relY >= 0f && inHorizontalMenu) {
                                                                        if (accs.isNotEmpty() && relY < accountsBlockPx) {
                                                                            (relY / accountRowPx).toInt().coerceIn(0, accs.lastIndex)
                                                                        } else {
                                                                            val afterAccounts = if (accs.isNotEmpty()) {
                                                                                relY - accountsBlockPx - dividerPx
                                                                            } else {
                                                                                relY
                                                                            }
                                                                            if (afterAccounts >= 0f) {
                                                                                val aIdx = (afterAccounts / actionRowPx).toInt()
                                                                                if (aIdx in 0 until actionCount) accs.size + aIdx else null
                                                                            } else null
                                                                        }
                                                                    } else null
                                                                    val inTrigger = change.position.y >= -triggerSlopPx &&
                                                                        change.position.y < topOffsetPx &&
                                                                        kotlin.math.abs(change.position.x - down.position.x) <= triggerSlopPx * 2.2f
                                                                    draggedOutside = !inTrigger && nextIdx == null
                                                                    if (nextIdx != lastHover) {
                                                                        lastHover = nextIdx
                                                                        hoveredAccountItemIndex = nextIdx
                                                                        if (nextIdx != null) {
                                                                            NimbusHaptics.tick(context)
                                                                        }
                                                                    }
                                                                }
                                                                val accs = latestSavedAccounts
                                                                val isGuest = latestIsGuest
                                                                val actionCount = if (isGuest) 2 else 3
                                                                val totalItems = accs.size + actionCount
                                                                val chosen = lastHover
                                                                if (chosen != null && chosen in 0 until totalItems) {
                                                                    NimbusHaptics.confirm(context)
                                                                    if (chosen < accs.size) {
                                                                        val targetAcc = accs[chosen]
                                                                        if (isGuest || targetAcc.id != latestActiveAccId) {
                                                                            latestOnSwitchAcc(targetAcc.id)
                                                                        }
                                                                    } else {
                                                                        val actionOffset = chosen - accs.size
                                                                        when {
                                                                            actionOffset == 0 -> latestOnAddAcc()
                                                                            !isGuest && actionOffset == 1 -> latestOnEnterGuest()
                                                                            else -> latestOnOpenSettings()
                                                                        }
                                                                    }
                                                                    shouldClose = true
                                                                } else if (draggedOutside) {
                                                                    shouldClose = true
                                                                }
                                                            } finally {
                                                                hoveredAccountItemIndex = null
                                                                if (shouldClose) {
                                                                    showAccountSheet = false
                                                                } else {
                                                                    isHoldingAccountMenu = false
                                                                }
                                                            }
                                                        }
                                                    }
                                            ) {
                                                AccountAvatarButton(
                                                    accountEmail = if (uiState.isGuestMode) null else uiState.accountEmail,
                                                    avatarUrl = if (uiState.isGuestMode) null else uiState.accountAvatarUrl,
                                                    imageLoader = authenticatedImageLoader,
                                                    isGuestMode = uiState.isGuestMode,
                                                    enableClick = false
                                                )
                                            }
                                        }

                                        val accMenuTransition = remember { MutableTransitionState(false) }
                                        accMenuTransition.targetState = showAccountSheet
                                        if (!accMenuTransition.currentState && !accMenuTransition.targetState && isHoldingAccountMenu) {
                                            isHoldingAccountMenu = false
                                        }
                                        if (accMenuTransition.currentState || accMenuTransition.targetState) {
                                            val popupY = with(density) { 46.dp.roundToPx() }
                                            Popup(
                                                alignment = Alignment.TopEnd,
                                                offset = IntOffset(0, popupY),
                                                onDismissRequest = {
                                                    showAccountSheet = false
                                                    isHoldingAccountMenu = false
                                                    hoveredAccountItemIndex = null
                                                },
                                                properties = PopupProperties(
                                                    focusable = !isHoldingAccountMenu,
                                                    dismissOnBackPress = true,
                                                    dismissOnClickOutside = !isHoldingAccountMenu
                                                )
                                            ) {
                                                androidx.compose.animation.AnimatedVisibility(
                                                    visibleState = accMenuTransition,
                                                    enter = fadeIn(expressiveEffectsSpring()) +
                                                        scaleIn(
                                                            animationSpec = expressiveFastSpatialSpring(),
                                                            initialScale = 0.86f,
                                                            transformOrigin = TransformOrigin(0.88f, 0f)
                                                        ),
                                                    exit = fadeOut(expressiveEffectsSpring()) +
                                                        scaleOut(
                                                            animationSpec = expressiveFastSpatialSpring(),
                                                            targetScale = 0.88f,
                                                            transformOrigin = TransformOrigin(0.88f, 0f)
                                                        )
                                                ) {
                                                    QuickAccountSwitcherPopover(
                                                        isGuestMode = uiState.isGuestMode,
                                                        savedAccounts = uiState.savedAccounts,
                                                        activeAccountId = uiState.activeAccountId,
                                                        activeAvatarUrl = uiState.accountAvatarUrl,
                                                        imageLoader = authenticatedImageLoader,
                                                        hoveredItemIndex = hoveredAccountItemIndex,
                                                        onSwitchAccount = { accountId ->
                                                            NimbusHaptics.confirm(context)
                                                            showAccountSheet = false
                                                            isHoldingAccountMenu = false
                                                            hoveredAccountItemIndex = null
                                                            onSwitchAccount(accountId)
                                                        },
                                                        onRemoveAccount = { accountId ->
                                                            showAccountSheet = false
                                                            isHoldingAccountMenu = false
                                                            hoveredAccountItemIndex = null
                                                            pendingDeleteAccount = uiState.savedAccounts.firstOrNull { it.id == accountId }
                                                        },
                                                        onAddAccount = {
                                                            NimbusHaptics.confirm(context)
                                                            showAccountSheet = false
                                                            isHoldingAccountMenu = false
                                                            hoveredAccountItemIndex = null
                                                            onAddAccount()
                                                        },
                                                        onEnterGuestMode = {
                                                            NimbusHaptics.confirm(context)
                                                            showAccountSheet = false
                                                            isHoldingAccountMenu = false
                                                            hoveredAccountItemIndex = null
                                                            onEnterGuestMode()
                                                        },
                                                        onOpenSettings = {
                                                            NimbusHaptics.confirm(context)
                                                            showAccountSheet = false
                                                            isHoldingAccountMenu = false
                                                            hoveredAccountItemIndex = null
                                                            onOpenSettings()
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = Color.Transparent
                                )
                            )
                        }
                    }

                    if (uiState.isInitializing) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .padding(top = headerClearanceDp)
                                .zIndex(11f)
                        )
                    }

                    val showScrollToBottom by remember(listState, activeMessages.size) {
                        derivedStateOf {
                            if (activeMessages.isEmpty() || !listState.canScrollForward) {
                                false
                            } else {
                                val layoutInfo = listState.layoutInfo
                                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()
                                if (lastVisible == null) {
                                    false
                                } else {
                                    val total = layoutInfo.totalItemsCount
                                    val farFromLastItem = lastVisible.index < total - 1
                                    val hiddenTailPx = (lastVisible.offset + lastVisible.size) - layoutInfo.viewportEndOffset
                                    farFromLastItem || hiddenTailPx > 140
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showScrollToBottom && snackbarHostState.currentSnackbarData == null,
                        enter = fadeIn(tween(150)) + scaleIn(tween(180), initialScale = 0.85f),
                        exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.85f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .zIndex(11f)
                            .padding(bottom = bottomBarClearanceDp + 12.dp)
                    ) {
                        Surface(
                            onClick = {
                                NimbusHaptics.tap(context)
                                scope.launch {
                                    val total = listState.layoutInfo.totalItemsCount
                                    if (total <= 0) return@launch
                                    val targetIdx = total - 1
                                    // Jump close to the bottom first so LazyColumn doesn't compose
                                    // dozens of intermediate messages during scroll animation.
                                    if (targetIdx - listState.firstVisibleItemIndex > 6) {
                                        listState.scrollToItem((targetIdx - 3).coerceAtLeast(0))
                                    }
                                    listState.animateScrollToItem(targetIdx)
                                    val info = listState.layoutInfo
                                    val lastVisible = info.visibleItemsInfo.lastOrNull()
                                    if (lastVisible != null) {
                                        val remaining = (lastVisible.offset + lastVisible.size) -
                                            info.viewportEndOffset + info.afterContentPadding
                                        if (remaining > 0) {
                                            listState.animateScrollBy(
                                                remaining.toFloat(),
                                                tween(180, easing = FastOutSlowInEasing)
                                            )
                                        }
                                    }
                                }
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            shadowElevation = 4.dp,
                            modifier = Modifier.size(52.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = "Вниз чата",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }

                    // Centered, clean, non-overlapping swipeable toast right above the composer
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .zIndex(12f)
                            .fillMaxWidth()
                            .padding(bottom = bottomBarClearanceDp + 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val currentSnackbar = snackbarHostState.currentSnackbarData
                        AnimatedContent(
                            targetState = currentSnackbar,
                            contentAlignment = Alignment.Center,
                            transitionSpec = {
                                (fadeIn(tween(160)) +
                                    slideInVertically(tween(220)) { it / 2 } +
                                    scaleIn(
                                        spring(dampingRatio = 0.72f, stiffness = 460f),
                                        initialScale = 0.90f
                                    )) togetherWith
                                    (fadeOut(tween(130)) + scaleOut(tween(130), targetScale = 0.94f))
                            },
                            label = "nimbus_snackbar_anim"
                        ) { data ->
                            if (data != null) {
                                val offsetX = remember(data) { androidx.compose.animation.core.Animatable(0f) }
                                var isDraggingToast by remember(data) { mutableStateOf(false) }
                                var crossedThreshold by remember(data) { mutableStateOf(false) }
                                var lastDragVelocity by remember(data) { mutableFloatStateOf(0f) }
                                val thresholdPx = with(density) { 84.dp.toPx() }
                                val exitDistancePx = with(density) { 440.dp.toPx() }

                                // Auto-dismiss after 3.2s (paused while user is dragging)
                                LaunchedEffect(data, isDraggingToast) {
                                    if (!isDraggingToast) {
                                        kotlinx.coroutines.delay(3200L)
                                        data.dismiss()
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val progress = (kotlin.math.abs(offsetX.value) / thresholdPx).coerceIn(0f, 1.8f)
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        shadowElevation = 6.dp,
                                        modifier = Modifier
                                            .graphicsLayer {
                                                translationX = offsetX.value
                                                rotationZ = (offsetX.value / 42f).coerceIn(-6f, 6f)
                                                val scale = (1f - (progress * 0.04f)).coerceIn(0.92f, 1f)
                                                scaleX = scale
                                                scaleY = scale
                                                alpha = (1f - (kotlin.math.abs(offsetX.value) / (exitDistancePx * 0.85f))).coerceIn(0f, 1f)
                                            }
                                            .pointerInput(data) {
                                                detectHorizontalDragGestures(
                                                    onDragStart = {
                                                        isDraggingToast = true
                                                        crossedThreshold = false
                                                        lastDragVelocity = 0f
                                                        NimbusHaptics.tick(context)
                                                    },
                                                    onHorizontalDrag = { change, dragAmount ->
                                                        change.consume()
                                                        lastDragVelocity = dragAmount
                                                        val next = offsetX.value + dragAmount
                                                        scope.launch { offsetX.snapTo(next) }
                                                        val nowCrossed = kotlin.math.abs(next) >= thresholdPx
                                                        if (nowCrossed != crossedThreshold) {
                                                            crossedThreshold = nowCrossed
                                                            NimbusHaptics.tick(context)
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        isDraggingToast = false
                                                        val current = offsetX.value
                                                        val shouldDismiss = kotlin.math.abs(current) >= thresholdPx ||
                                                            kotlin.math.abs(lastDragVelocity) >= 24f
                                                        if (shouldDismiss) {
                                                            NimbusHaptics.confirm(context)
                                                            val dir = if (current >= 0f) 1f else -1f
                                                            scope.launch {
                                                                offsetX.animateTo(
                                                                    targetValue = dir * exitDistancePx,
                                                                    animationSpec = tween(durationMillis = 190)
                                                                )
                                                                data.dismiss()
                                                            }
                                                        } else {
                                                            scope.launch {
                                                                offsetX.animateTo(
                                                                    targetValue = 0f,
                                                                    animationSpec = spring(
                                                                        dampingRatio = 0.58f,
                                                                        stiffness = 460f
                                                                    )
                                                                )
                                                            }
                                                        }
                                                    },
                                                    onDragCancel = {
                                                        isDraggingToast = false
                                                        scope.launch {
                                                            offsetX.animateTo(
                                                                targetValue = 0f,
                                                                animationSpec = spring(
                                                                    dampingRatio = 0.58f,
                                                                    stiffness = 460f
                                                                )
                                                            )
                                                        }
                                                    }
                                                )
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = data.visuals.message,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = FontWeight.Medium
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (data.visuals.actionLabel != null) {
                                                TextButton(
                                                    onClick = { data.performAction() },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                                ) {
                                                    Text(
                                                        text = data.visuals.actionLabel.orEmpty(),
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Full-bleed bottom backdrop behind composer (mirrors header: BLUR / GRADIENT / transparent for HUG)
                    ChatBottomBackdropContainer(
                        style = resolvedHeaderStyle,
                        backdropLayer = chatBackdropLayer,
                        backdropHeightPx = backdropHeightPx,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .zIndex(10f)
                            .onSizeChanged { bottomBarHeightPx = it.height }
                    ) {
                        GeminiComposer(
                        text = inputText,
                        onTextChange = setInputText,
                        attachments = uiState.pendingAttachments,
                        onRemoveAttachment = onRemoveAttachment,
                        onPreviewAttachment = { att ->
                            if (att.mimeType.startsWith("image/", ignoreCase = true)) {
                                previewImage = GeneratedImage(url = att.localUri, title = att.fileName)
                            }
                        },
                        onAddQuickMediaUri = { uri -> onAddAttachments(listOf(uri)) },
                        managedSkills = uiState.managedSkills,
                        recommendedSkills = uiState.recommendedSkills,
                        connectors = uiState.connectors,
                        onEnsureMentionsLoaded = onEnsureMentionsLoaded,
                        onPickPhotos = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        onPickFiles = {
                            filePickerLauncher.launch(arrayOf("*/*"))
                        },
                        onPickDrive = {
                            val driveIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                                type = "*/*"
                                addCategory(Intent.CATEGORY_OPENABLE)
                                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                setPackage("com.google.android.apps.docs")
                            }
                            runCatching {
                                drivePickerLauncher.launch(driveIntent)
                            }.onFailure {
                                runCatching { filePickerLauncher.launch(arrayOf("*/*")) }
                            }
                        },
                        onTakePhoto = {
                            runCatching { cameraLauncher.launch(null) }
                        },
                        onAttachCode = {
                            showAttachCodeDialog = true
                        },
                        mapsEnabled = uiState.settings.mapsEnabled,
                        onOpenMaps = {
                            showMapPickerDialog = true
                        },
                        onOpenLive = onOpenLive,
                        personalIntelligenceEnabled = uiState.settings.personalIntelligenceEnabled,
                        onTogglePersonalIntelligence = onTogglePersonalIntelligence,
                        shizukuAiEnabled = uiState.settings.shizukuAiEnabled,
                        onToggleShizukuAi = onToggleShizukuAi,
                        hasProSubscription = uiState.hasProSubscription,
                        isTaskMode = effectiveTaskMode,
                        onSetTaskMode = onSetTaskMode,
                        isTemporaryChat = uiState.isTemporaryChat,
                        selectedToolMode = uiState.selectedToolMode,
                        onSelectToolMode = onSetToolMode,
                        activeToolOptionGroups = uiState.selectedToolMode?.let { uiState.toolOptionGroups[it] }.orEmpty(),
                        selectedToolSubOptions = uiState.selectedToolMode?.let { uiState.selectedToolOptions[it] }.orEmpty(),
                        onSelectToolSubOption = { groupId, optionId ->
                            uiState.selectedToolMode?.let { mode ->
                                onSelectToolSubOption(mode, groupId, optionId)
                            }
                        },
                        imageStyles = uiState.imageStyles,
                        isLoadingImageStyles = uiState.isLoadingImageStyles,
                        imageLoader = authenticatedImageLoader,
                        isStreaming = uiState.isStreaming,
                        onSend = {
                            val toSend = inputText
                            setInputText("")
                            onSendMessage(toSend)
                        },
                        onStop = onStopGeneration,
                        voiceLanguage = uiState.settings.voiceLanguage,
                        voiceAutoSend = uiState.settings.voiceAutoSend,
                        showModeSwitcher = activeMessages.isEmpty(),
                        isGuestMode = uiState.isGuestMode,
                        replyingToSnippet = uiState.replyingToQuote ?: uiState.replyingToMessage?.text,
                        onCancelReply = onCancelReply,
                        editingOriginalText = uiState.editingMessage?.text,
                        onCancelEdit = {
                            onCancelEditUserMessage()
                            setInputText("")
                        }
                    )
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
private fun WavyAvatarLimitRing(
    ringMode: AvatarLimitRingMode,
    usageLimits: RealUsageLimits?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val percentUsed = when (ringMode) {
        AvatarLimitRingMode.CURRENT -> usageLimits?.currentWindow?.percentUsed
        AvatarLimitRingMode.WEEKLY -> usageLimits?.weeklyWindow?.percentUsed
        AvatarLimitRingMode.HIDDEN -> null
    }?.coerceIn(0, 100)

    val showRing = ringMode != AvatarLimitRingMode.HIDDEN && percentUsed != null
    val targetProgress = if (showRing) (percentUsed!! / 100f) else 0f

    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = expressiveEffectsSpring(),
        label = "wavy_avatar_limit_progress"
    )

    val ringColor = when {
        (percentUsed ?: 0) >= 90 -> MaterialTheme.colorScheme.error
        (percentUsed ?: 0) >= 75 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)

    var wavePhase = 0f
    if (showRing && animatedProgress > 0.005f) {
        val infiniteTransition = rememberInfiniteTransition(label = "wavy_avatar_limit_phase")
        val animatedPhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavy_avatar_phase_rad"
        )
        wavePhase = animatedPhase
    }

    val wavePath = remember { Path() }

    Box(
        modifier = modifier.size(44.dp),
        contentAlignment = Alignment.Center
    ) {
        if (showRing) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val trackStrokePx = 2.2.dp.toPx()
                val activeStrokePx = 2.5.dp.toPx()
                val waveAmpPx = 1.15.dp.toPx()
                val baseRadius = (minOf(size.width, size.height) / 2f) -
                    activeStrokePx / 2f - waveAmpPx - 0.5.dp.toPx()

                if (baseRadius > 0f) {
                    drawCircle(
                        color = trackColor,
                        radius = baseRadius,
                        center = center,
                        style = Stroke(width = trackStrokePx)
                    )

                    if (animatedProgress > 0.005f) {
                        wavePath.reset()
                        val sweepRad = animatedProgress.toDouble() * 2.0 * PI
                        val steps = (180 * animatedProgress).toInt().coerceAtLeast(18)
                        for (i in 0..steps) {
                            val frac = i.toDouble() / steps.toDouble()
                            val theta = -PI / 2.0 + frac * sweepRad
                            val r = baseRadius + waveAmpPx * sin(12.0 * theta - wavePhase.toDouble()).toFloat()
                            val x = center.x + r * cos(theta).toFloat()
                            val y = center.y + r * sin(theta).toFloat()
                            if (i == 0) {
                                wavePath.moveTo(x, y)
                            } else {
                                wavePath.lineTo(x, y)
                            }
                        }
                        drawPath(
                            path = wavePath,
                            color = ringColor,
                            style = Stroke(
                                width = activeStrokePx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }
            }
        }

        content()
    }
}

@Composable
private fun GhostIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.9.dp.toPx()
        val bodyPath = Path().apply {
            moveTo(w * 0.18f, h * 0.84f)
            lineTo(w * 0.18f, h * 0.44f)
            cubicTo(w * 0.18f, h * 0.14f, w * 0.82f, h * 0.14f, w * 0.82f, h * 0.44f)
            lineTo(w * 0.82f, h * 0.84f)
            lineTo(w * 0.69f, h * 0.74f)
            lineTo(w * 0.57f, h * 0.84f)
            lineTo(w * 0.50f, h * 0.75f)
            lineTo(w * 0.43f, h * 0.84f)
            lineTo(w * 0.31f, h * 0.74f)
            close()
        }
        drawPath(
            path = bodyPath,
            color = color,
            style = Stroke(
                width = stroke,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
        val eyeRadius = 1.35.dp.toPx()
        drawCircle(
            color = color,
            radius = eyeRadius,
            center = Offset(w * 0.39f, h * 0.45f)
        )
        drawCircle(
            color = color,
            radius = eyeRadius,
            center = Offset(w * 0.61f, h * 0.45f)
        )
    }
}

@Composable
private fun ThinkingSpeedometerGraphic(
    thinkingLevel: Int?,
    modifier: Modifier = Modifier
) {
    val normalized = thinkingLevel?.takeIf { it != 0 }
    val targetAngle = when (normalized) {
        1 -> -55f
        4 -> 0f
        2 -> 55f
        3 -> 78f
        else -> -30f
    }
    val animatedAngle by animateFloatAsState(
        targetValue = targetAngle,
        animationSpec = expressiveFastSpatialSpring(),
        label = "speedometer_needle_angle"
    )
    val isCustom = normalized != null
    val accentColor = if (isCustom) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val trackColor = accentColor.copy(alpha = if (isCustom) 0.32f else 0.25f)

    Canvas(modifier = modifier) {
        val stroke = 2.dp.toPx()
        val arcSize = Size(size.width - stroke * 2f, size.height - stroke * 2f)
        val topLeft = Offset(stroke, stroke + 2.dp.toPx())
        drawArc(
            color = trackColor,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        val activeSweep = when (normalized) {
            1 -> 48f
            4 -> 105f
            2 -> 155f
            3 -> 180f
            else -> 64f
        }
        drawArc(
            color = accentColor,
            startAngle = 180f,
            sweepAngle = activeSweep,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        val pivot = Offset(size.width / 2f, size.height * 0.68f)
        val needleLen = size.width * 0.34f
        val rad = Math.toRadians((animatedAngle - 90f).toDouble())
        val tip = Offset(
            x = pivot.x + (needleLen * cos(rad)).toFloat(),
            y = pivot.y + (needleLen * sin(rad)).toFloat()
        )
        drawLine(
            color = accentColor,
            start = pivot,
            end = tip,
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(
            color = accentColor,
            radius = 2.dp.toPx(),
            center = pivot
        )
    }
}

@Composable
private fun ThinkingInlineScrubTrack(
    steps: List<Int?>,
    selectedLevel: Int?,
    model: DiscoveredModel?,
    modifier: Modifier = Modifier
) {
    val activeIdx = steps.indexOf(selectedLevel?.takeIf { it != 0 }).coerceAtLeast(0)
    val targetFraction = if (steps.size > 1) activeIdx.toFloat() / (steps.size - 1).toFloat() else 0f
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = expressiveFastSpatialSpring(),
        label = "thinking_scrub_fraction"
    )
    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
    val inactiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
    val inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val labelText = thinkingLevelShortLabel(selectedLevel, model)

    Row(
        modifier = modifier.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
        ) {
            val pad = 7.dp.toPx()
            val trackLeft = pad
            val trackRight = (size.width - pad).coerceAtLeast(trackLeft + 1f)
            val trackLen = trackRight - trackLeft
            val centerY = size.height / 2f
            val trackStroke = 6.dp.toPx()
            val thumbX = trackLeft + trackLen * animatedFraction

            drawLine(
                color = inactiveTrackColor,
                start = Offset(trackLeft, centerY),
                end = Offset(trackRight, centerY),
                strokeWidth = trackStroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = primaryColor,
                start = Offset(trackLeft, centerY),
                end = Offset(thumbX, centerY),
                strokeWidth = trackStroke,
                cap = StrokeCap.Round
            )
            if (steps.size > 1) {
                for (i in steps.indices) {
                    val x = trackLeft + trackLen * (i.toFloat() / (steps.size - 1).toFloat())
                    val isCovered = x <= thumbX + 1f
                    drawCircle(
                        color = if (isCovered) onPrimaryColor.copy(alpha = 0.78f) else inactiveTickColor,
                        radius = 2.dp.toPx(),
                        center = Offset(x, centerY)
                    )
                }
            }
            drawCircle(
                color = primaryColor,
                radius = 7.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
            drawCircle(
                color = onPrimaryColor,
                radius = 2.8.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
        }
        Text(
            text = labelText,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = primaryColor,
            maxLines = 1
        )
    }
}

@Composable
private fun AccountAvatarButton(
    accountEmail: String?,
    avatarUrl: String? = null,
    imageLoader: ImageLoader? = null,
    isGuestMode: Boolean = false,
    enableClick: Boolean = true,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val initial = if (isGuestMode) null else accountEmail?.trim()?.firstOrNull()?.uppercaseChar()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = expressiveFastSpatialSpring(),
        label = "avatar_press_scale"
    )
    Surface(
        shape = CircleShape,
        color = if (isGuestMode) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        modifier = modifier
            .size(32.dp)
            .scale(scale)
            .clip(CircleShape)
            .then(
                if (enableClick) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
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
                    imageVector = if (isGuestMode) Icons.Rounded.PersonOff else Icons.Rounded.Person,
                    contentDescription = "Аккаунты",
                    tint = if (isGuestMode) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    modifier = Modifier.size(18.dp)
                )
            }
            if (!isGuestMode && !avatarUrl.isNullOrBlank() && imageLoader != null) {
                AsyncImage(
                    model = avatarUrl,
                    imageLoader = imageLoader,
                    contentDescription = "Аккаунты",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }
        }
    }
}

@Composable
private fun ModelSelectorPopover(
    models: List<DiscoveredModel>,
    selectedModel: DiscoveredModel?,
    hoveredIndex: Int? = null,
    onSelectModel: (DiscoveredModel) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 10.dp,
        tonalElevation = 3.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
        modifier = Modifier
            .widthIn(min = 216.dp, max = 276.dp)
            .padding(top = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (models.isEmpty()) {
                Text(
                    text = "Загрузка моделей...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            } else {
                models.forEachIndexed { idx, model ->
                    val isSelected = model.id == selectedModel?.id
                    val isHovered = hoveredIndex == idx
                    val cleanName = stripGeminiPrefix(model.displayName.ifBlank { model.shortName })
                        .ifEmpty { model.id }
                    val rowColor by animateColorAsState(
                        targetValue = when {
                            isHovered -> MaterialTheme.colorScheme.secondaryContainer
                            isSelected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                            else -> Color.Transparent
                        },
                        animationSpec = expressiveEffectsSpring(),
                        label = "model_row_bg_$idx"
                    )
                    val rowScale by animateFloatAsState(
                        targetValue = if (isHovered) 1.025f else 1f,
                        animationSpec = expressiveFastSpatialSpring(),
                        label = "model_row_scale_$idx"
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = rowColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .scale(rowScale)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectModel(model) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = cleanName,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (isSelected || isHovered) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (isSelected || isHovered) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(8.dp))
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
        }
    }
}

@Composable
private fun QuickAccountSwitcherPopover(
    isGuestMode: Boolean,
    savedAccounts: List<SavedAccount>,
    activeAccountId: String?,
    activeAvatarUrl: String? = null,
    imageLoader: ImageLoader? = null,
    hoveredItemIndex: Int? = null,
    onSwitchAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onAddAccount: () -> Unit,
    onEnterGuestMode: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 10.dp,
        tonalElevation = 3.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
        modifier = Modifier
            .width(268.dp)
            .padding(top = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (savedAccounts.isNotEmpty()) {
                savedAccounts.forEachIndexed { idx, acc ->
                    val isActive = !isGuestMode && acc.id == activeAccountId
                    val isHovered = hoveredItemIndex == idx
                    val rowBg by animateColorAsState(
                        targetValue = when {
                            isHovered -> MaterialTheme.colorScheme.secondaryContainer
                            isActive -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                            else -> Color.Transparent
                        },
                        animationSpec = expressiveEffectsSpring(),
                        label = "acc_row_bg_$idx"
                    )
                    val rowScale by animateFloatAsState(
                        targetValue = if (isHovered) 1.025f else 1f,
                        animationSpec = expressiveFastSpatialSpring(),
                        label = "acc_row_scale_$idx"
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = rowBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .scale(rowScale)
                            .clip(RoundedCornerShape(16.dp))
                            .combinedClickable(
                                onClick = {
                                    if (!isActive) onSwitchAccount(acc.id)
                                },
                                onLongClick = {
                                    onRemoveAccount(acc.id)
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 10.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isActive || isHovered) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                val accContext = LocalContext.current
                                val resolvedAvatarUrl = acc.avatarUrl.ifBlank {
                                    if (isActive) activeAvatarUrl.orEmpty() else ""
                                }
                                Box(contentAlignment = Alignment.Center) {
                                    val letter = acc.label.trim().firstOrNull()?.uppercaseChar()
                                    if (letter != null) {
                                        Text(
                                            text = letter.toString(),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (isActive || isHovered) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    if (resolvedAvatarUrl.isNotBlank() && imageLoader != null) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(accContext)
                                                .data(resolvedAvatarUrl)
                                                .crossfade(true)
                                                .build(),
                                            imageLoader = imageLoader,
                                            contentDescription = acc.label,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = acc.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isActive || isHovered) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isActive) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Активный",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                        }
                    }
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            val baseIdx = savedAccounts.size
            PopoverActionRow(
                icon = Icons.Rounded.PersonAdd,
                label = "Добавить аккаунт Google",
                isHovered = hoveredItemIndex == baseIdx,
                onClick = onAddAccount
            )
            if (!isGuestMode) {
                PopoverActionRow(
                    icon = Icons.Rounded.PersonOff,
                    label = "Без аккаунта (Гость)",
                    isHovered = hoveredItemIndex == baseIdx + 1,
                    onClick = onEnterGuestMode
                )
            }
            val settingsIdx = if (isGuestMode) baseIdx + 1 else baseIdx + 2
            PopoverActionRow(
                icon = Icons.Rounded.Settings,
                label = "Настройки",
                isHovered = hoveredItemIndex == settingsIdx,
                onClick = onOpenSettings
            )
        }
    }
}

@Composable
private fun PopoverActionRow(
    icon: ImageVector,
    label: String,
    isHovered: Boolean,
    onClick: () -> Unit
) {
    val rowBg by animateColorAsState(
        targetValue = if (isHovered) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        animationSpec = expressiveEffectsSpring(),
        label = "popover_action_bg"
    )
    val rowScale by animateFloatAsState(
        targetValue = if (isHovered) 1.025f else 1f,
        animationSpec = expressiveFastSpatialSpring(),
        label = "popover_action_scale"
    )
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = rowBg,
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .scale(rowScale)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isHovered) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isHovered) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (isHovered) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun TaskBrowserDialog(
    initialUrl: String,
    onDismiss: () -> Unit
) {
    val activityContext = LocalContext.current
    var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var isLoading by remember(initialUrl) { mutableStateOf(true) }
    var loadError by remember(initialUrl) { mutableStateOf<String?>(null) }
    var webViewRef by remember(initialUrl) { mutableStateOf<WebView?>(null) }
    var reloadToken by remember(initialUrl) { mutableIntStateOf(0) }

    DisposableEffect(initialUrl, reloadToken) {
        onDispose {
            runCatching {
                webViewRef?.apply {
                    stopLoading()
                    webChromeClient = null
                    webViewClient = WebViewClient()
                    loadUrl("about:blank")
                    (parent as? ViewGroup)?.removeView(this)
                    destroy()
                }
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Закрыть браузер"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Браузер задачи",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1
                        )
                        Text(
                            text = currentUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            if (loadError != null) {
                                loadError = null
                                isLoading = true
                                reloadToken++
                            } else {
                                runCatching { webViewRef?.reload() }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Обновить"
                        )
                    }
                    IconButton(
                        onClick = {
                            runCatching {
                                activityContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)))
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInNew,
                            contentDescription = "Открыть во внешнем браузере"
                        )
                    }
                }

                if (isLoading && loadError == null) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (loadError != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = loadError ?: "Не удалось открыть браузер",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilledTonalButton(
                                        onClick = {
                                            loadError = null
                                            isLoading = true
                                            reloadToken++
                                        }
                                    ) {
                                        Text("Повторить")
                                    }
                                    Button(
                                        onClick = {
                                            runCatching {
                                                activityContext.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl))
                                                )
                                            }
                                        }
                                    ) {
                                        Text("В браузере")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    key(initialUrl, reloadToken) {
                        AndroidView(
                            factory = {
                                runCatching {
                                    WebView(activityContext).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        runCatching {
                                            val cm = CookieManager.getInstance()
                                            cm.setAcceptCookie(true)
                                            cm.setAcceptThirdPartyCookies(this, true)
                                            cm.flush()
                                        }
                                        settings.apply {
                                            javaScriptEnabled = true
                                            domStorageEnabled = true
                                            databaseEnabled = true
                                            loadWithOverviewMode = true
                                            useWideViewPort = true
                                            builtInZoomControls = false
                                            displayZoomControls = false
                                            javaScriptCanOpenWindowsAutomatically = true
                                            setSupportMultipleWindows(false)
                                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                            userAgentString = userAgentString
                                                .replace("; wv", "")
                                                .replace("Version/4.0 ", "")
                                        }
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                                isLoading = newProgress < 100
                                            }
                                        }
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?
                                            ): Boolean {
                                                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                                return scheme != "http" && scheme != "https"
                                            }

                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                isLoading = false
                                                if (!url.isNullOrBlank()) {
                                                    currentUrl = url
                                                }
                                            }

                                            override fun onReceivedError(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                                error: WebResourceError?
                                            ) {
                                                if (request?.isForMainFrame == true) {
                                                    isLoading = false
                                                    loadError = error?.description?.toString()
                                                        ?.takeIf { it.isNotBlank() }
                                                        ?: "Ошибка загрузки страницы"
                                                }
                                            }

                                            override fun onRenderProcessGone(
                                                view: WebView?,
                                                detail: RenderProcessGoneDetail?
                                            ): Boolean {
                                                runCatching {
                                                    (view?.parent as? ViewGroup)?.removeView(view)
                                                    view?.destroy()
                                                }
                                                webViewRef = null
                                                isLoading = false
                                                loadError = "Процесс браузера был перезапущен системой"
                                                return true
                                            }
                                        }
                                        post { webViewRef = this }
                                        loadUrl(initialUrl)
                                    }
                                }.getOrElse { err ->
                                    isLoading = false
                                    loadError = err.message ?: "WebView недоступен на устройстве"
                                    android.view.View(activityContext)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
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
        targetValue = if (isTemporaryChat) 0.86f else 1f,
        animationSpec = expressiveEffectsSpring(),
        label = "empty_greeting_badge_alpha"
    )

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
            Hero3DBadge(
                modifier = Modifier.size(152.dp),
                primaryColor = MaterialTheme.colorScheme.primary,
                secondaryColor = MaterialTheme.colorScheme.tertiary,
                isMonochrome = isTemporaryChat,
                badgeAlpha = badgeAlpha,
                showDashedOutline = isTemporaryChat
            )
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

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun UserMessageBubble(
    message: ChatMessage,
    onEdit: () -> Unit,
    onImageClick: (GeneratedImage) -> Unit = {}
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (message.attachments.isNotEmpty()) {
            val atts = message.attachments
            if (atts.size == 1) {
                val att = atts.first()
                if (att.mimeType.startsWith("image/", ignoreCase = true)) {
                    AsyncImage(
                        model = att.localUri,
                        contentDescription = att.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(204.dp)
                            .height(152.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable {
                                onImageClick(GeneratedImage(url = att.localUri, title = att.fileName))
                            }
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.widthIn(min = 160.dp, max = 260.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (att.mimeType.startsWith("video/", ignoreCase = true)) Icons.Rounded.Movie else Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = att.fileName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                // Material 3 Expressive Multi-Browse Media & Files Carousel
                HorizontalMultiBrowseCarousel(
                    state = rememberCarouselState { atts.size },
                    preferredItemWidth = 186.dp,
                    itemSpacing = 8.dp,
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .fillMaxWidth()
                        .height(152.dp)
                ) { idx ->
                    val att = atts[idx]
                    val isImage = att.mimeType.startsWith("image/", ignoreCase = true)
                    val isVideo = att.mimeType.startsWith("video/", ignoreCase = true)
                    if (isImage) {
                        AsyncImage(
                            model = att.localUri,
                            contentDescription = att.fileName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .maskClip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable {
                                    onImageClick(GeneratedImage(url = att.localUri, title = att.fileName))
                                }
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .maskClip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(14.dp),
                            contentAlignment = Alignment.BottomStart
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isVideo) Icons.Rounded.Movie else Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = att.fileName,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = att.mimeType.substringAfter('/').uppercase().take(12).ifBlank { "FILE" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        if (message.toolMode != null || message.toolOptionLabels.isNotEmpty()) {
            val modeCode = message.toolMode
            val modeLabel = activeToolLabel(modeCode)
            val modeIcon = when (modeCode) {
                14 -> Icons.Rounded.Image
                11 -> Icons.Rounded.Movie
                21 -> Icons.Rounded.MusicNote
                2 -> Icons.Rounded.DashboardCustomize
                1 -> Icons.Rounded.TravelExplore
                24 -> Icons.Rounded.School
                40 -> Icons.Rounded.TaskAlt
                else -> Icons.Rounded.AutoAwesome
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!modeLabel.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = modeIcon,
                                contentDescription = modeLabel,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = modeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1
                            )
                        }
                    }
                }
                message.toolOptionLabels.forEach { paramLabel ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ) {
                        Text(
                            text = paramLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        val cleanedUserText = remember(message.text) { stripNimbusSystemPrefix(message.text) }
        if (cleanedUserText.isNotBlank()) {
            val bubbleShape = RoundedCornerShape(
                topStart = 24.dp,
                topEnd = 24.dp,
                bottomEnd = 6.dp,
                bottomStart = 24.dp
            )
            Surface(
                shape = bubbleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(bubbleShape)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onEdit()
                        }
                    )
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val quoted = message.quotedText?.trim().orEmpty()
                    if (quoted.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.24f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Text(
                                    text = quoted,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    var isExpanded by remember(message.id) { mutableStateOf(false) }
                    var canCollapse by remember(message.id) { mutableStateOf(false) }
                    Text(
                        text = cleanedUserText,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = if (isExpanded) Int.MAX_VALUE else 5,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { layoutResult ->
                            if (layoutResult.hasVisualOverflow) {
                                canCollapse = true
                            }
                        },
                        modifier = Modifier.animateContentSize()
                    )
                    if (canCollapse) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { isExpanded = !isExpanded }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isExpanded) "Свернуть" else "Показать полностью",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            val clipboard = LocalClipboardManager.current
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(message.text))
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Копировать сообщение",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Редактировать сообщение",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantMessageBlock(
    message: ChatMessage,
    sessionCid: String?,
    isLastAssistant: Boolean,
    showThoughtsByDefault: Boolean,
    imageLoader: ImageLoader,
    httpClient: okhttp3.OkHttpClient,
    onImageClick: (GeneratedImage) -> Unit,
    onOpenCanvas: (CanvasArtifact) -> Unit,
    onOpenBrowser: (String) -> Unit,
    onApprovalDecision: (Boolean) -> Unit,
    onSelectElicitation: (String) -> Unit,
    onQuoteText: (String) -> Unit,
    onRegenerate: () -> Unit,
    isSpeakingMessage: Boolean = false,
    onToggleSpeak: () -> Unit = {},
    onReplyToMessage: (ChatMessage) -> Unit,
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
            if (message.isStreaming) {
                val streamTransition = rememberInfiniteTransition(label = "ai_typing_wave")
                Text(
                    text = "Gemini печатает",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(3) { idx ->
                        val pulse by streamTransition.animateFloat(
                            initialValue = 0.35f,
                            targetValue = 1.0f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 520, delayMillis = idx * 140),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "dot_pulse_$idx"
                        )
                        val bounce by streamTransition.animateFloat(
                            initialValue = 0f,
                            targetValue = -3.5f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 520, delayMillis = idx * 140),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "dot_bounce_$idx"
                        )
                        Box(
                            modifier = Modifier
                                .offset(y = bounce.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = pulse))
                        )
                    }
                }
            } else {
                Text(
                    text = "Gemini",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val subagentSteps = remember(message.taskSteps) {
            message.taskSteps.filter { it.isSubagent }
        }
        val regularTaskSteps = remember(message.taskSteps) {
            message.taskSteps.filterNot { it.isSubagent }
        }

        if (!message.thoughts.isNullOrBlank()) {
            val hasDedicatedTaskCard = message.taskStatus != null || regularTaskSteps.isNotEmpty()
            ThinkingCard(
                thoughts = message.thoughts,
                isStreaming = message.isStreaming && message.text.isBlank(),
                defaultExpanded = showThoughtsByDefault,
                taskSteps = if (hasDedicatedTaskCard) emptyList() else regularTaskSteps,
                taskStatus = if (hasDedicatedTaskCard) null else message.taskStatus
            )
        }

        if (message.taskStatus != null || regularTaskSteps.isNotEmpty()) {
            TaskProgressCard(
                status = message.taskStatus,
                steps = regularTaskSteps,
                browserUrl = message.browserUrl,
                isStreaming = message.isStreaming,
                onOpenBrowser = onOpenBrowser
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
            val displayText = remember(message.text) {
                message.text
                    .replace(Regex("https?://googleusercontent\\.com/(?:action_card_content|immersive_entry_chip)/[^\\s)]*\\n*", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("(?m)^[0-9a-fA-F]{4,8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}[ \\t]*\\r?\\n?"), "")
                    .replace(Regex("""\[\[SHIZUKU:([\s\S]*?)]]""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""\[\[SHIZUKU:[\s\S]*$""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""\n{3,}"""), "\n\n")
                    .trim()
            }
            if (displayText.isNotBlank()) {
                MarkdownRenderer(
                    content = displayText,
                    isStreaming = message.isStreaming,
                    onQuoteSelected = onQuoteText
                )
            }
        }

        if (message.canvasArtifact != null) {
            CanvasPreviewCard(
                artifact = message.canvasArtifact,
                onOpen = { onOpenCanvas(message.canvasArtifact) }
            )
        }

        if (message.elicitationGroup != null && message.elicitationGroup.options.isNotEmpty()) {
            ElicitationGroupCard(
                group = message.elicitationGroup,
                enabled = !message.isStreaming,
                onSelect = onSelectElicitation
            )
        }

        if (!message.approvalCommand.isNullOrBlank()) {
            var approvalDecisionSubmitted by rememberSaveable(message.id, message.approvalCommand) {
                mutableStateOf(false)
            }
            CommandApprovalCard(
                command = message.approvalCommand,
                enabled = !message.isStreaming && isLastAssistant && !approvalDecisionSubmitted,
                onDeny = {
                    approvalDecisionSubmitted = true
                    onApprovalDecision(false)
                },
                onAllow = {
                    approvalDecisionSubmitted = true
                    onApprovalDecision(true)
                }
            )
        }

        if (!message.browserScreenshotUrl.isNullOrBlank() || (!message.browserUrl.isNullOrBlank() && message.taskSteps.any { it.status == "Браузер" })) {
            val liveSessionUrl = sessionCid?.takeIf { it.isNotBlank() }?.let {
                "https://gemini.google.com/app/${it.removePrefix("c_")}"
            } ?: message.browserUrl ?: "https://gemini.google.com/app"
            TaskBrowserViewportCard(
                screenshotUrl = message.browserScreenshotUrl,
                visitedUrl = message.browserUrl,
                takeoverUrl = liveSessionUrl,
                isLive = message.isStreaming,
                imageLoader = imageLoader,
                onControlClick = { url -> onOpenBrowser(url) },
                onOpenSiteClick = { url -> onOpenBrowser(url) },
                onPreviewScreenshot = { url ->
                    onImageClick(GeneratedImage(url = url, title = "Экран облачного браузера"))
                }
            )
        }

        if (message.generatedImages.isNotEmpty()) {
            GeneratedImagesGrid(
                images = message.generatedImages,
                imageLoader = imageLoader,
                onImageClick = onImageClick
            )
        }

        if (message.generatedVideos.isNotEmpty()) {
            GeneratedVideosList(
                videos = message.generatedVideos,
                imageLoader = imageLoader,
                httpClient = httpClient,
                onOpenExternal = onOpenBrowser
            )
        }

        if (subagentSteps.isNotEmpty()) {
            SubagentsLiveStatusSection(
                subagents = subagentSteps,
                isStreaming = message.isStreaming,
                onOpenBrowser = onOpenBrowser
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

                IconButton(
                    onClick = { onReplyToMessage(message) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FormatQuote,
                        contentDescription = "Ответить",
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
                        NimbusHaptics.tick(context)
                        onToggleSpeak()
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (isSpeakingMessage) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = if (isSpeakingMessage) "Остановить озвучку" else "Озвучить",
                        tint = if (isSpeakingMessage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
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
private fun ElicitationGroupCard(
    group: ElicitationGroup,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (group.message.isNotBlank()) {
            Text(
                text = group.message,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }
        group.options.forEach { option ->
            Surface(
                onClick = { if (enabled) onSelect(option.query) },
                enabled = enabled,
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Icon(
                        imageVector = Icons.Rounded.SubdirectoryArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CommandApprovalCard(
    command: String,
    enabled: Boolean,
    onDeny: () -> Unit,
    onAllow: () -> Unit
) {
    val isShizuku = command.startsWith("SHIZUKU: ")
    val displayCommand = if (isShizuku) command.removePrefix("SHIZUKU: ").trim() else command
    val isGenericPlaceholder = displayCommand.isBlank() ||
        displayCommand.equals("Подтвердите выполнение команды в терминале", ignoreCase = true)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isShizuku) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Text(
                    text = if (isShizuku) "Запрос Shizuku ADB" else "Выполнить команду",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = if (isShizuku) {
                    "Gemini запрашивает выполнение ADB-команды на вашем устройстве."
                } else {
                    "Это действие помечено как потенциально небезопасное."
                },
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!isGenericPlaceholder) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isShizuku) "ADB / Shell" else "Команда",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = displayCommand,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 19.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Text(
                text = "Проверьте действия и сведения, которые вы можете считать конфиденциальными.",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onDeny,
                    enabled = enabled,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        text = "Не разрешать",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)
                    )
                }
                Button(
                    onClick = onAllow,
                    enabled = enabled,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        text = "Разрешить",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskProgressCard(
    status: String?,
    steps: List<TaskStep>,
    browserUrl: String?,
    isStreaming: Boolean,
    onOpenBrowser: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isStreaming) {
                    GeminiOfficialSparkle(size = 18.dp, isAnimating = true)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = status?.takeIf { it.isNotBlank() }
                        ?: if (isStreaming) "Выполнение задачи..." else "Задача выполнена",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }

            val regularSteps = remember(steps) { steps.filterNot { it.isSubagent } }

            if (regularSteps.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    regularSteps.forEach { step ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .then(
                                    if (!step.url.isNullOrBlank()) {
                                        Modifier.clickable { onOpenBrowser(step.url) }
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = resolveReasoningActionIcon(
                                    text = "${step.status} ${step.title}",
                                    url = step.url
                                ),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                if (step.status.isNotBlank() && !step.status.equals(step.title, ignoreCase = true)) {
                                    Text(
                                        text = step.status,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = step.title.ifBlank { step.status.ifBlank { step.url ?: "Действие" } },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!step.url.isNullOrBlank()) {
                                    Text(
                                        text = step.url,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val showBrowserAction = !browserUrl.isNullOrBlank() &&
                !browserUrl.contains("googleusercontent.com", ignoreCase = true) &&
                !browserUrl.contains("usercontent.google.com", ignoreCase = true) &&
                steps.none { it.url == browserUrl }
            if (showBrowserAction && browserUrl != null) {
                val hostLabel = remember(browserUrl) {
                    runCatching { android.net.Uri.parse(browserUrl).host?.removePrefix("www.") }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: "ссылку"
                }
                FilledTonalButton(
                    onClick = { onOpenBrowser(browserUrl) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Открыть $hostLabel", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun TaskBrowserViewportCard(
    screenshotUrl: String?,
    visitedUrl: String?,
    takeoverUrl: String,
    isLive: Boolean,
    imageLoader: ImageLoader,
    onControlClick: (String) -> Unit,
    onOpenSiteClick: (String) -> Unit,
    onPreviewScreenshot: (String) -> Unit
) {
    val context = LocalContext.current
    var retryKey by remember(screenshotUrl) { mutableIntStateOf(0) }
    var naturalRatio by remember(screenshotUrl) { mutableFloatStateOf(16f / 10f) }
    val hostLabel = remember(visitedUrl) {
        visitedUrl?.let { runCatching { Uri.parse(it).host?.removePrefix("www.") }.getOrNull() }
            ?.takeIf { it.isNotBlank() } ?: "Облачный браузер"
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Browser chrome header with live indicator & active domain
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (isLive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                )
                Text(
                    text = if (isLive) "LIVE · $hostLabel" else hostLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }

            if (!screenshotUrl.isNullOrBlank()) {
                val request = remember(screenshotUrl, retryKey) {
                    ImageRequest.Builder(context)
                        .data(screenshotUrl)
                        .setParameter("retry", retryKey)
                        .crossfade(true)
                        .build()
                }
                SubcomposeAsyncImage(
                    model = request,
                    imageLoader = imageLoader,
                    contentDescription = "Экран облачного браузера",
                    contentScale = ContentScale.Fit,
                    onSuccess = { state ->
                        val drawable = state.result.drawable
                        val w = drawable.intrinsicWidth
                        val h = drawable.intrinsicHeight
                        if (w > 0 && h > 0) {
                            naturalRatio = (w.toFloat() / h.toFloat()).coerceIn(0.6f, 2.2f)
                        }
                    },
                    loading = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 10f)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            GeminiOfficialSparkle(size = 24.dp, isAnimating = true)
                        }
                    },
                    error = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 10f)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable { retryKey++ },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Повторить загрузку",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "Повторить загрузку экрана",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(naturalRatio)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onPreviewScreenshot(screenshotUrl) }
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GeminiOfficialSparkle(size = 22.dp, isAnimating = isLive)
                        Text(
                            text = if (isLive) "Агент работает в браузере ($hostLabel)..." else "Сессия браузера ($hostLabel)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { onControlClick(takeoverUrl) },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Взять управление",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)
                    )
                }
                if (!visitedUrl.isNullOrBlank() &&
                    !visitedUrl.contains("gemini.google.com", ignoreCase = true) &&
                    !visitedUrl.contains("googleusercontent.com", ignoreCase = true)
                ) {
                    FilledTonalButton(
                        onClick = { onOpenSiteClick(visitedUrl) },
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInNew,
                            contentDescription = "Открыть сайт",
                            modifier = Modifier.size(16.dp)
                        )
                    }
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
    if (images.size == 1) {
        val img = images.first()
        var retryKey by remember(img.url) { mutableIntStateOf(0) }
        var naturalRatio by remember(img.url) { mutableFloatStateOf(1f) }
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
            contentScale = ContentScale.Fit,
            onSuccess = { state ->
                val sz = state.painter.intrinsicSize
                if (sz.width > 0f && sz.height > 0f) {
                    naturalRatio = (sz.width / sz.height).coerceIn(0.45f, 2.4f)
                }
            },
            loading = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center
                ) {
                    GeminiOfficialSparkle(
                        size = 28.dp,
                        isAnimating = true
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
                .fillMaxWidth()
                .heightIn(min = 140.dp, max = 440.dp)
                .aspectRatio(naturalRatio, matchHeightConstraintsFirst = false)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable { onImageClick(img) }
        )
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            images.chunked(2).forEach { rowImages ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowImages.forEach { img ->
                        var retryKey by remember(img.url) { mutableIntStateOf(0) }
                        var naturalRatio by remember(img.url) { mutableFloatStateOf(1f) }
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
                            contentScale = ContentScale.Fit,
                            onSuccess = { state ->
                                val sz = state.painter.intrinsicSize
                                if (sz.width > 0f && sz.height > 0f) {
                                    naturalRatio = (sz.width / sz.height).coerceIn(0.45f, 2.4f)
                                }
                            },
                            loading = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center
                                ) {
                                    GeminiOfficialSparkle(
                                        size = 28.dp,
                                        isAnimating = true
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
                                .aspectRatio(naturalRatio.coerceIn(0.65f, 1.85f))
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable { onImageClick(img) }
                        )
                    }
                    if (rowImages.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun buildContainedImageHtml(url: String): String {
    val escapedUrl = url
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
    return """
        <!DOCTYPE html>
        <html>
        <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <style>
          html, body {
            margin: 0;
            padding: 0;
            width: 100%;
            height: 100%;
            background: transparent;
            display: flex;
            align-items: center;
            justify-content: center;
            overflow: hidden;
          }
          img {
            width: 100%;
            height: 100%;
            object-fit: contain;
            display: block;
          }
        </style>
        </head>
        <body><img src="$escapedUrl" alt="" /></body>
        </html>
    """.trimIndent()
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
    val containedHtml = remember(url) { buildContainedImageHtml(url) }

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
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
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
                        tag = url
                        loadDataWithBaseURL("https://gemini.google.com/", containedHtml, "text/html", "UTF-8", null)
                    }
                },
                update = { wv ->
                    if (wv.tag != url) {
                        wv.tag = url
                        isLoading = true
                        hasWebError = false
                        wv.loadDataWithBaseURL("https://gemini.google.com/", containedHtml, "text/html", "UTF-8", null)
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
                GeminiOfficialSparkle(
                    size = 28.dp,
                    isAnimating = true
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
    var zoomScale by remember(image.url) { mutableFloatStateOf(1f) }
    var panOffset by remember(image.url) { mutableStateOf(Offset.Zero) }

    val request = remember(image.url, retryKey) {
        ImageRequest.Builder(context)
            .data(image.url)
            .setParameter("retry", retryKey)
            .crossfade(true)
            .build()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 56.dp)
                    .pointerInput(image.url) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (zoomScale > 1.05f) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                } else {
                                    zoomScale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(image.url) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (zoomScale * zoom).coerceIn(1f, 5f)
                            zoomScale = newScale
                            panOffset = if (newScale <= 1.01f) {
                                Offset.Zero
                            } else {
                                Offset(
                                    x = panOffset.x + pan.x,
                                    y = panOffset.y + pan.y
                                )
                            }
                        }
                    },
                contentAlignment = Alignment.Center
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
                            GeminiOfficialSparkle(
                                size = 32.dp,
                                isAnimating = true
                            )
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
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        }
                )
            }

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
    onLongClickChat: (ChatSession) -> Unit,
    isGuestMode: Boolean,
    onAddAccount: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenVideos: () -> Unit,
    onOpenAgent: () -> Unit = {},
    onOpenScheduled: () -> Unit = {},
    onOpenNotebooks: () -> Unit = {},
    onOpenSkills: () -> Unit = {},
    onOpenSettings: () -> Unit
) {
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var filterBarVisible by rememberSaveable { mutableStateOf(false) }
    var selectedFilter by rememberSaveable { mutableStateOf(ChatHistoryFilter.ALL) }

    val filtered = remember(sessions, searchQuery, selectedFilter) {
        val q = searchQuery.trim()
        val byQuery = if (q.isEmpty()) {
            sessions
        } else {
            sessions.filter { it.title.contains(q, ignoreCase = true) }
        }
        val byFilter = when (selectedFilter) {
            ChatHistoryFilter.ALL -> byQuery
            ChatHistoryFilter.PINNED -> byQuery.filter { it.isPinned }
            ChatHistoryFilter.TASKS -> byQuery.filter { it.isTaskMode }
            ChatHistoryFilter.MEDIA -> byQuery.filter { s ->
                s.hasServerMedia || s.messages.any { it.generatedImages.isNotEmpty() || it.generatedVideos.isNotEmpty() }
            }
            ChatHistoryFilter.CANVAS -> byQuery.filter { s ->
                s.hasServerCanvas || s.messages.any { it.canvasArtifact != null }
            }
        }
        byFilter.sortedByDescending { it.isPinned }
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
                        text = "Nimbus",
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
                    icon = Icons.Rounded.SmartToy,
                    label = "Agent",
                    onClick = onOpenAgent
                )
                DrawerMenuItem(
                    icon = Icons.Rounded.Apps,
                    label = "Библиотека",
                    onClick = onOpenLibrary
                )
                DrawerMenuItem(
                    icon = Icons.Rounded.Book,
                    label = "Блокноты",
                    onClick = onOpenNotebooks
                )
                DrawerMenuItem(
                    icon = Icons.Rounded.Settings,
                    label = "Настройки",
                    onClick = onOpenSettings
                )


                if (isGuestMode) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = onAddAccount)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PersonAdd,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Гостевой режим",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "Войти в аккаунт Google",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 2.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (selectedFilter == ChatHistoryFilter.ALL) "Все" else selectedFilter.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { filterBarVisible = !filterBarVisible },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FilterList,
                                contentDescription = "Фильтр истории",
                                tint = if (selectedFilter != ChatHistoryFilter.ALL || filterBarVisible) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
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
                }

                AnimatedVisibility(
                    visible = filterBarVisible,
                    enter = fadeIn(expressiveEffectsSpring()) + expandVertically(),
                    exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically()
                ) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(ChatHistoryFilter.entries) { filter ->
                            val isSelected = selectedFilter == filter
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { selectedFilter = filter }
                            ) {
                                Text(
                                    text = filter.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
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
                                text = when {
                                    searchQuery.isNotBlank() -> "Ничего не найдено"
                                    selectedFilter != ChatHistoryFilter.ALL -> "Нет чатов в категории «${selectedFilter.label}»"
                                    else -> "Нет сохранённых чатов"
                                },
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
                                onLongClick = { onLongClickChat(session) }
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
private fun DrawerContextMenuRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerChatRow(
    session: ChatSession,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onLongClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(24.dp)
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
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onSelect,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
            if (session.isPinned) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = "Закреплён",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
            if (session.isTaskMode) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Режим задачи",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
            if (session.hasUnreadUpdate) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GeneratedVideosList(
    videos: List<GeneratedVideo>,
    imageLoader: ImageLoader,
    httpClient: okhttp3.OkHttpClient,
    onOpenExternal: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        videos.forEach { video ->
            if (video.isAudio) {
                MusicMiniPlayerCard(
                    track = video,
                    imageLoader = imageLoader,
                    httpClient = httpClient
                )
                return@forEach
            }
            val escapedUrl = video.url
                .replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
            val posterAttr = video.coverUrl
                ?.takeIf { it.isNotBlank() }
                ?.replace("&", "&amp;")
                ?.replace("\"", "&quot;")
                ?.replace("<", "&lt;")
                ?.replace(">", "&gt;")
                ?.let { " poster=\"$it\"" }
                .orEmpty()
            val html = remember(video.url, video.coverUrl) {
                """
                <!DOCTYPE html>
                <html>
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <style>
                  html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; display: flex; align-items: center; justify-content: center; overflow: hidden; }
                  video { width: 100%; height: 100%; object-fit: contain; }
                </style>
                </head>
                <body>
                  <video controls playsinline preload="metadata"$posterAttr src="$escapedUrl"></video>
                </body>
                </html>
                """.trimIndent()
            }
            val metaText = buildList {
                video.durationSeconds?.let { add("${it} сек") }
                if (video.width != null && video.height != null) {
                    add("${video.width}x${video.height}")
                }
            }.joinToString(" · ")

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                            .background(Color.Black)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    CookieManager.getInstance().setAcceptCookie(true)
                                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                    settings.apply {
                                        javaScriptEnabled = true
                                        mediaPlaybackRequiresUserGesture = true
                                        domStorageEnabled = true
                                    }
                                    loadDataWithBaseURL("https://gemini.google.com/", html, "text/html", "UTF-8", null)
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Movie,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = video.fileName.ifBlank { "Видео Veo" },
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (metaText.isNotBlank()) {
                                    Text(
                                        text = metaText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        FilledTonalButton(
                            onClick = { onOpenExternal(video.url) },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Открыть")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachCodeSnippetDialog(
    onDismiss: () -> Unit,
    onConfirm: (fileName: String, content: String) -> Unit
) {
    var fileName by remember { mutableStateOf("snippet.txt") }
    var codeText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Прикрепить код или текст") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("Имя файла") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = codeText,
                    onValueChange = { codeText = it },
                    label = { Text("Содержимое") },
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = codeText.trim().isNotEmpty(),
                onClick = { onConfirm(fileName, codeText) }
            ) {
                Text("Прикрепить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotebooksSheet(
    notebooks: List<GeminiNotebook>,
    isLoading: Boolean,
    isGuestMode: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onCreateNotebook: (String) -> Unit,
    onOpenNotebook: (GeminiNotebook) -> Unit,
    onSignIn: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var selectedNotebookId by remember { mutableStateOf<String?>(null) }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Новый блокнот") },
            text = {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    placeholder = { Text("Название блокнота") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newTitle.trim().isNotEmpty(),
                    onClick = {
                        val t = newTitle.trim()
                        newTitle = ""
                        showCreateDialog = false
                        onCreateNotebook(t)
                    }
                ) {
                    Text("Создать")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = "Добавить блокнот",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Назад"
                            )
                        }
                    },
                    actions = {
                        if (!isGuestMode) {
                            IconButton(onClick = { showCreateDialog = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Создать блокнот"
                                )
                            }
                            IconButton(onClick = onRefresh, enabled = !isLoading) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Обновить блокноты"
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!isGuestMode) {
                    Surface(
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (selectedNotebookId != null) "Выбрано: 1" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                enabled = selectedNotebookId != null,
                                onClick = {
                                    val chosen = notebooks.firstOrNull { it.id == selectedNotebookId }
                                    if (chosen != null) {
                                        onOpenNotebook(chosen)
                                    }
                                },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text("Добавить")
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when {
                    isGuestMode -> {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Блокноты Google (NotebookLM) синхронизируются с вашим аккаунтом Google.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FilledTonalButton(onClick = onSignIn, shape = RoundedCornerShape(14.dp)) {
                                    Text("Войти в аккаунт")
                                }
                            }
                        }
                    }
                    isLoading && notebooks.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(strokeWidth = 3.dp)
                        }
                    }
                    notebooks.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Блокнотов пока нет. Нажмите +, чтобы создать первый блокнот в NotebookLM.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            item {
                                Text(
                                    text = "Недавние",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                                )
                            }
                            items(notebooks.size) { idx ->
                                val nb = notebooks[idx]
                                val isSelected = selectedNotebookId == nb.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            selectedNotebookId = if (isSelected) null else nb.id
                                        }
                                        .padding(horizontal = 20.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f)
                                                else MaterialTheme.colorScheme.surfaceContainerHigh
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Book,
                                            contentDescription = null,
                                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = nb.title,
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${nb.sourceCount} источников",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Выбрано",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaLibrarySheet(
    sessions: List<ChatSession>,
    serverDocuments: List<LibraryDocument>,
    serverMedia: List<LibraryMediaItem>,
    isLoading: Boolean,
    imageLoader: ImageLoader,
    httpClient: OkHttpClient,
    videosOnly: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onImageClick: (GeneratedImage) -> Unit,
    onVideoClick: (GeneratedVideo) -> Unit,
    onStartCreateVideo: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember(videosOnly) { mutableStateOf(if (videosOnly) "videos" else "all") }

    val mergedDocs = remember(sessions, serverDocuments, videosOnly) {
        if (videosOnly) {
            emptyList()
        } else {
            val result = mutableListOf<LibraryDocument>()
            val seen = linkedSetOf<String>()
            for (doc in serverDocuments) {
                val key = (doc.conversationId ?: doc.title).lowercase()
                if (seen.add(key)) result.add(doc)
            }
            for (s in sessions) {
                for (m in s.messages) {
                    val art = m.canvasArtifact ?: continue
                    val key = (s.cid ?: art.title).lowercase()
                    if (seen.add(key)) {
                        result.add(
                            LibraryDocument(
                                id = s.cid ?: m.id,
                                title = art.title.ifBlank { s.title },
                                updatedAtLabel = "",
                                conversationId = s.cid
                            )
                        )
                    }
                }
            }
            result
        }
    }

    val allMediaTracks = remember(sessions, serverMedia) {
        val result = mutableListOf<GeneratedVideo>()
        val seen = linkedSetOf<String>()
        for (item in serverMedia.filter { it.isVideo }) {
            if (seen.add(item.url.substringBefore('?'))) {
                result.add(
                    GeneratedVideo(
                        url = item.url,
                        mimeType = item.mimeType,
                        fileName = item.title.ifBlank { "Видео Veo" }
                    )
                )
            }
        }
        for (s in sessions) {
            for (m in s.messages) {
                for (v in m.generatedVideos) {
                    if (seen.add(v.url.substringBefore('?'))) result.add(v)
                }
            }
        }
        result
    }
    val mergedAudio = remember(allMediaTracks, videosOnly) {
        if (videosOnly) emptyList() else allMediaTracks.filter { it.isAudio }
    }
    val mergedVideos = remember(allMediaTracks) {
        allMediaTracks.filterNot { it.isAudio }
    }

    val mergedImages = remember(sessions, serverMedia, videosOnly) {
        if (videosOnly) {
            emptyList()
        } else {
            val result = mutableListOf<GeneratedImage>()
            val seen = linkedSetOf<String>()
            for (item in serverMedia.filterNot { it.isVideo }) {
                val key = item.url.substringBefore('?').substringBefore('=')
                if (seen.add(key)) {
                    result.add(GeneratedImage(url = item.url, title = item.title, alt = item.title))
                }
            }
            for (s in sessions) {
                for (m in s.messages) {
                    for (img in m.generatedImages) {
                        val key = img.url.substringBefore('?').substringBefore('=')
                        if (seen.add(key)) result.add(img)
                    }
                }
            }
            result
        }
    }

    val query = searchQuery.trim().lowercase()
    val filteredDocs = remember(mergedDocs, query) {
        if (query.isEmpty()) mergedDocs else mergedDocs.filter {
            it.title.lowercase().contains(query) || it.updatedAtLabel.lowercase().contains(query)
        }
    }
    val filteredAudio = remember(mergedAudio, query) {
        if (query.isEmpty()) mergedAudio else mergedAudio.filter {
            it.fileName.lowercase().contains(query) || it.url.lowercase().contains(query)
        }
    }
    val filteredVideos = remember(mergedVideos, query) {
        if (query.isEmpty()) mergedVideos else mergedVideos.filter {
            it.fileName.lowercase().contains(query) || it.mimeType.lowercase().contains(query)
        }
    }
    val filteredImages = remember(mergedImages, query) {
        if (query.isEmpty()) mergedImages else mergedImages.filter {
            it.title.lowercase().contains(query) || it.alt.lowercase().contains(query) || it.url.lowercase().contains(query)
        }
    }

    val totalCount = filteredDocs.size + filteredAudio.size + filteredVideos.size + filteredImages.size

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (videosOnly) "Видео (Veo)" else "Библиотека",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Назад"
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = onRefresh) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Обновить библиотеку"
                            )
                        }
                        FilledTonalButton(
                            onClick = onStartCreateVideo,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.padding(end = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Movie,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Veo", maxLines = 1)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // File-manager search bar
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        TextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    text = "Поиск по файлам, фото и документам...",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Очистить поиск",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Category filter chips
                if (!videosOnly) {
                    val categories = listOf(
                        Triple("all", "Все", totalCount),
                        Triple("images", "Фото", filteredImages.size),
                        Triple("videos", "Видео", filteredVideos.size),
                        Triple("audio", "Музыка", filteredAudio.size),
                        Triple("docs", "Документы", filteredDocs.size)
                    )
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(categories, key = { it.first }) { (key, label, count) ->
                            FilterChip(
                                selected = selectedCategory == key,
                                onClick = { selectedCategory = key },
                                label = { Text("$label ($count)") },
                                shape = RoundedCornerShape(18.dp)
                            )
                        }
                    }
                }

                val showDocs = (selectedCategory == "all" || selectedCategory == "docs") && filteredDocs.isNotEmpty()
                val showAudio = (selectedCategory == "all" || selectedCategory == "audio") && filteredAudio.isNotEmpty()
                val showVideos = (selectedCategory == "all" || selectedCategory == "videos") && filteredVideos.isNotEmpty()
                val showImages = (selectedCategory == "all" || selectedCategory == "images") && filteredImages.isNotEmpty()

                if (isLoading && totalCount == 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        GeminiOfficialSparkle(size = 36.dp, isAnimating = true)
                    }
                } else if (!showDocs && !showAudio && !showVideos && !showImages) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (query.isNotEmpty()) {
                                "По запросу «$searchQuery» ничего не найдено."
                            } else if (videosOnly) {
                                "Сгенерированных видео пока нет. Нажмите «Veo», чтобы создать видео."
                            } else {
                                "В этом разделе пока пусто."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (showDocs) {
                            val docsSlice = if (selectedCategory == "all" && query.isEmpty()) filteredDocs.take(6) else filteredDocs
                            item(key = "lib_docs_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Документы и код (${filteredDocs.size})",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (selectedCategory == "all" && filteredDocs.size > 6) {
                                        TextButton(onClick = { selectedCategory = "docs" }) {
                                            Text("Показать все")
                                        }
                                    }
                                }
                            }
                            items(docsSlice, key = { "doc_${it.id}" }) { doc ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable(enabled = !doc.conversationId.isNullOrBlank()) {
                                            doc.conversationId?.let { onOpenConversation(it) }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Code,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = doc.title,
                                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (doc.updatedAtLabel.isNotBlank()) {
                                                Text(
                                                    text = doc.updatedAtLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (showAudio) {
                            val audioSlice = if (selectedCategory == "all" && query.isEmpty()) filteredAudio.take(5) else filteredAudio
                            item(key = "lib_audio_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Музыка и аудио (${filteredAudio.size})",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (selectedCategory == "all" && filteredAudio.size > 5) {
                                        TextButton(onClick = { selectedCategory = "audio" }) {
                                            Text("Показать все")
                                        }
                                    }
                                }
                            }
                            items(audioSlice, key = { "aud_${it.url}" }) { track ->
                                MusicMiniPlayerCard(
                                    track = track,
                                    imageLoader = imageLoader,
                                    httpClient = httpClient
                                )
                            }
                        }

                        if (showVideos) {
                            val videoSlice = if (selectedCategory == "all" && query.isEmpty()) filteredVideos.take(5) else filteredVideos
                            item(key = "lib_videos_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Видео (${filteredVideos.size})",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (selectedCategory == "all" && filteredVideos.size > 5) {
                                        TextButton(onClick = { selectedCategory = "videos" }) {
                                            Text("Показать все")
                                        }
                                    }
                                }
                            }
                            items(videoSlice, key = { "vid_${it.url}" }) { video ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { onVideoClick(video) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Movie,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = video.fileName.ifBlank { "Видео Veo" },
                                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = video.mimeType,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.OpenInNew,
                                            contentDescription = "Открыть видео",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (showImages) {
                            val imageSlice = if (selectedCategory == "all" && query.isEmpty()) filteredImages.take(9) else filteredImages
                            item(key = "lib_media_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Изображения (${filteredImages.size})",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (selectedCategory == "all" && filteredImages.size > 9) {
                                        TextButton(onClick = { selectedCategory = "images" }) {
                                            Text("Показать все")
                                        }
                                    }
                                }
                            }
                            items(imageSlice.chunked(3)) { rowImgs ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowImgs.forEach { img ->
                                        var retryNonce by remember(img.url) { mutableIntStateOf(0) }
                                        SubcomposeAsyncImage(
                                            model = ImageRequest.Builder(LocalContext.current)
                                                .data(img.url)
                                                .setParameter("retry", retryNonce, memoryCacheKey = null)
                                                .crossfade(true)
                                                .build(),
                                            imageLoader = imageLoader,
                                            contentDescription = img.alt,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        ) {
                                            when (painter.state) {
                                                is AsyncImagePainter.State.Loading -> {
                                                    Box(
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier.size(22.dp),
                                                            strokeWidth = 2.dp
                                                        )
                                                    }
                                                }
                                                is AsyncImagePainter.State.Error -> {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .clickable { retryNonce++ },
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Refresh,
                                                            contentDescription = "Повторить загрузку",
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(24.dp)
                                                        )
                                                    }
                                                }
                                                else -> {
                                                    SubcomposeAsyncImageContent(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .clickable { onImageClick(img) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    repeat(3 - rowImgs.size) {
                                        Spacer(modifier = Modifier.weight(1f))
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

private class GeminiGoogleImageFetcherFactory(
    private val httpClient: okhttp3.OkHttpClient
) : Fetcher.Factory<Uri> {
    override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
        val scheme = data.scheme?.lowercase() ?: return null
        val host = data.host?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        if (!host.contains("googleusercontent.com") && !host.contains("google.com")) return null
        return Fetcher {
            val url = data.toString()
            val okBytes: Pair<ByteArray, String?>? = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .get()
                        .header("Referer", "https://gemini.google.com/")
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        val ct = resp.header("Content-Type")
                        if (resp.isSuccessful && ct?.startsWith("text/html", ignoreCase = true) != true) {
                            val bytes = resp.body?.bytes()
                            if (bytes != null && bytes.isNotEmpty()) bytes to ct else null
                        } else {
                            null
                        }
                    }
                }.getOrNull()
            }
            val resolved = okBytes
                ?: GeminiWebMediaBridge.fetchImageViaNavigation(url)
                ?: GeminiWebMediaBridge.fetchBytes(url)
                ?: throw IllegalStateException("Failed to fetch authenticated media: $url")
            SourceResult(
                source = ImageSource(Buffer().write(resolved.first), options.context),
                mimeType = resolved.second,
                dataSource = DataSource.NETWORK
            )
        }
    }
}

@Composable
private fun VideoPlayerDialog(
    video: GeneratedVideo,
    httpClient: okhttp3.OkHttpClient,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var localVideoFile by remember(video.url) { mutableStateOf<File?>(null) }
    var errorMsg by remember(video.url) { mutableStateOf<String?>(null) }

    LaunchedEffect(video.url) {
        errorMsg = null
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "video_cache").apply { mkdirs() }
            val out = File(dir, "vid_${video.url.hashCode()}.mp4")
            if (out.exists() && out.length() > 4096L) return@withContext out
            val ok = runCatching {
                val req = Request.Builder()
                    .url(video.url)
                    .get()
                    .header("Referer", "https://gemini.google.com/")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    val ct = resp.header("Content-Type").orEmpty()
                    if (ct.startsWith("text/html", ignoreCase = true)) return@use false
                    val body = resp.body ?: return@use false
                    body.byteStream().use { inp ->
                        FileOutputStream(out).use { fos -> inp.copyTo(fos) }
                    }
                    out.length() > 4096L
                }
            }.getOrDefault(false)
            if (ok) return@withContext out
            if (GeminiWebMediaBridge.downloadToFile(video.url, out) && out.length() > 4096L) {
                return@withContext out
            }
            null
        }
        if (file != null) {
            localVideoFile = file
        } else {
            errorMsg = "Не удалось загрузить видео"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val readyFile = localVideoFile
            if (readyFile != null) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoPath(readyFile.absolutePath)
                            setOnPreparedListener { mp ->
                                mp.isLooping = false
                                start()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (errorMsg != null) {
                Text(
                    text = errorMsg ?: "",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge
                )
            } else {
                CircularProgressIndicator(color = Color.White)
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Закрыть",
                    tint = Color.White
                )
            }
        }
    }
}


private fun formatSubagentsStatusLabel(count: Int, isActive: Boolean): String {
    val mod100 = count % 100
    val mod10 = count % 10
    val noun = when {
        mod100 in 11..14 -> "субагентов"
        mod10 == 1 -> "субагент"
        mod10 in 2..4 -> "субагента"
        else -> "субагентов"
    }
    return if (isActive) {
        if (count == 1) "Работает 1 субагент" else "Работает $count $noun"
    } else {
        if (count == 1) "Субагент завершил работу" else "Все субагенты завершили работу"
    }
}

@Composable
private fun SubagentClusterIcon(
    isActive: Boolean,
    color: Color,
    modifier: Modifier = Modifier.size(16.dp)
) {
    val transition = rememberInfiniteTransition(label = "subagent_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "subagent_dot_phase"
    )
    Canvas(modifier = modifier) {
        val r = size.minDimension * 0.145f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val dx = size.minDimension * 0.25f
        val dy = size.minDimension * 0.22f
        val centers = listOf(
            Offset(cx - dx, cy - dy),
            Offset(cx + dx, cy),
            Offset(cx - dx, cy + dy)
        )
        centers.forEachIndexed { idx, pt ->
            val alpha = if (isActive) {
                val dist = kotlin.math.abs(((phase - idx + 3f) % 3f) - 1.5f) / 1.5f
                0.38f + 0.62f * (1f - dist)
            } else {
                0.85f
            }
            drawCircle(
                color = color.copy(alpha = alpha.coerceIn(0.3f, 1f)),
                radius = r,
                center = pt
            )
        }
    }
}

@Composable
private fun SubagentsLiveStatusSection(
    subagents: List<TaskStep>,
    isStreaming: Boolean,
    onOpenBrowser: (String) -> Unit
) {
    if (subagents.isEmpty()) return
    val runningCount = remember(subagents, isStreaming) {
        subagents.count { it.isRunning || isStreaming }
    }
    val hasActive = runningCount > 0
    val headerCount = if (hasActive) runningCount else subagents.size
    var expanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "subagents_chevron"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (hasActive) {
                SubagentClusterIcon(
                    isActive = true,
                    color = MaterialTheme.colorScheme.onSurface
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.CheckCircleOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = formatSubagentsStatusLabel(headerCount, hasActive),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Свернуть субагентов" else "Показать субагентов",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(chevronRotation)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                subagents.forEachIndexed { index, agent ->
                    val active = agent.isRunning || isStreaming
                    val shape = when {
                        subagents.size == 1 -> RoundedCornerShape(18.dp)
                        index == 0 -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
                        index == subagents.lastIndex -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
                        else -> RoundedCornerShape(6.dp)
                    }
                    Surface(
                        shape = shape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SubagentClusterIcon(
                                    isActive = active,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = agent.title,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = if (active) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    }
                                ) {
                                    Text(
                                        text = if (active) "Работает" else "Готово",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (!agent.details.isNullOrBlank()) {
                                Text(
                                    text = agent.details,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!agent.url.isNullOrBlank()) {
                                Text(
                                    text = agent.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { onOpenBrowser(agent.url) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskOverviewSheet(
    steps: List<TaskStep>,
    isStreaming: Boolean,
    onOpenBrowser: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    val subagents = remember(steps) { steps.filter { it.isSubagent } }
    val scripts = remember(steps) {
        steps.filter {
            !it.isSubagent && (
                it.status.equals("Скрипт", ignoreCase = true) ||
                    it.status.equals("Код", ignoreCase = true) ||
                    it.status.contains("python", ignoreCase = true)
                )
        }
    }
    val regular = remember(steps) {
        steps.filterNot { step ->
            step.isSubagent ||
                step.status.equals("Скрипт", ignoreCase = true) ||
                step.status.equals("Код", ignoreCase = true) ||
                step.status.contains("python", ignoreCase = true)
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Задачи и субагенты",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subagents.isNotEmpty()) {
                Text(
                    text = "Субагенты (${subagents.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    subagents.forEachIndexed { idx, agent ->
                        val active = agent.isRunning || isStreaming
                        val shape = when {
                            subagents.size == 1 -> RoundedCornerShape(18.dp)
                            idx == 0 -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
                            idx == subagents.lastIndex -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
                            else -> RoundedCornerShape(6.dp)
                        }
                        Surface(
                            shape = shape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SubagentClusterIcon(
                                    isActive = active,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = agent.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (!agent.details.isNullOrBlank()) {
                                        Text(
                                            text = agent.details,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = if (active) "Работает" else "Готово",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            if (scripts.isNotEmpty()) {
                Text(
                    text = "Выполненные скрипты (${scripts.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val sheetContext = LocalContext.current
                    scripts.forEachIndexed { idx, scriptStep ->
                        var expanded by remember(scriptStep.title, idx) { mutableStateOf(false) }
                        val hasDetails = !scriptStep.details.isNullOrBlank()
                        val shape = when {
                            scripts.size == 1 -> RoundedCornerShape(18.dp)
                            idx == 0 -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
                            idx == scripts.lastIndex -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
                            else -> RoundedCornerShape(6.dp)
                        }
                        Surface(
                            shape = shape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .then(
                                    if (hasDetails) {
                                        Modifier.clickable {
                                            NimbusHaptics.tick(sheetContext)
                                            expanded = !expanded
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Terminal,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = scriptStep.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = if (expanded) Int.MAX_VALUE else 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (hasDetails) {
                                        if (expanded) {
                                            IconButton(
                                                onClick = {
                                                    NimbusHaptics.tick(sheetContext)
                                                    clipboardManager.setText(AnnotatedString(scriptStep.details.orEmpty()))
                                                },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ContentCopy,
                                                    contentDescription = "Копировать вывод",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                        Icon(
                                            imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = if (expanded) "Свернуть" else "Развернуть",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                AnimatedVisibility(visible = expanded && hasDetails) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = scriptStep.details.orEmpty(),
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (regular.isNotEmpty()) {
                Text(
                    text = "Шаги (${regular.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    regular.forEachIndexed { idx, step ->
                        val shape = when {
                            regular.size == 1 -> RoundedCornerShape(18.dp)
                            idx == 0 -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
                            idx == regular.lastIndex -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
                            else -> RoundedCornerShape(6.dp)
                        }
                        Surface(
                            shape = shape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (!step.url.isNullOrBlank()) {
                                        Modifier.clickable { onOpenBrowser(step.url) }
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = step.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (!step.details.isNullOrBlank()) {
                                        Text(
                                            text = step.details,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis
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


private data class ShizukuOutputParsed(
    val command: String,
    val output: String,
    val isError: Boolean
)

private val nimbusSystemPrefixRegex = Regex(
    """^\s*\[Система Nimbus:[\s\S]*?(?:продолжить ответ\.\]|(?<!\])\]\s*\n\s*\n)\s*""",
    setOf(RegexOption.IGNORE_CASE)
)

private val nimbusShizukuMarkerRegex = Regex(
    """<<<NIMBUS_SHIZUKU>>>[\s\S]*?<<<END_NIMBUS_SHIZUKU>>>\s*""",
    setOf(RegexOption.IGNORE_CASE)
)

private fun stripNimbusSystemPrefix(raw: String): String {
    var out = raw
    if (out.contains("<<<NIMBUS_SHIZUKU>>>", ignoreCase = true)) {
        out = out.replace(nimbusShizukuMarkerRegex, "").trimStart()
    }
    if (out.contains("[Система Nimbus:")) {
        out = out.replace(nimbusSystemPrefixRegex, "").trimStart()
    }
    if (out.trim().startsWith("Прослушай голосовое сообщение пользователя и ответь")) {
        return "Голосовое сообщение"
    }
    return out
}

private fun parseShizukuOutputMessage(raw: String): ShizukuOutputParsed? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("[Вывод Shizuku ADB]")) return null

    val cmdMatch = Regex("""Команда:\s*`([^`]+)`""").find(trimmed)
        ?: Regex("""Команда:\s*(.+)""").find(trimmed)
    val command = cmdMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()

    val codeBlockMatch = Regex("""```\s*\n?([\s\S]*?)\n?```""").find(trimmed)
    val output = if (codeBlockMatch != null) {
        codeBlockMatch.groupValues[1].trim()
    } else {
        trimmed
            .substringAfter("Результат:", "")
            .substringBefore("Продолжи ответ пользователю")
            .trim()
    }

    val isError = output.startsWith("Ошибка выполнения:", ignoreCase = true) ||
        output.contains("нет доступа Shizuku", ignoreCase = true) ||
        output.contains("exit code", ignoreCase = true)

    return ShizukuOutputParsed(
        command = command.ifBlank { "ADB shell" },
        output = output,
        isError = isError
    )
}

@Composable
private fun ShizukuExecutionCard(
    result: ShizukuOutputParsed,
    onCopied: () -> Unit = {}
) {
    val context = LocalContext.current
    var expanded by remember(result.command, result.output) { mutableStateOf(false) }

    val badgeContainer = if (result.isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val badgeContent = if (result.isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    val statusLabel = if (result.isError) "Ошибка" else "Выполнено"

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable {
                NimbusHaptics.tap(context)
                expanded = !expanded
            }
            .animateContentSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = badgeContainer,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (result.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = badgeContent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Shizuku ADB",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = badgeContainer.copy(alpha = 0.72f)
                        ) {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = badgeContent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = result.command,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Свернуть" else "Развернуть",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (expanded) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Команда",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Копировать",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        NimbusHaptics.tap(context)
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val textToCopy = if (result.output.isNotBlank()) {
                                            "$ ${result.command}\n${result.output}"
                                        } else {
                                            result.command
                                        }
                                        cm?.setPrimaryClip(ClipData.newPlainText("Shizuku ADB", textToCopy))
                                        onCopied()
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = result.command,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 18.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (result.output.isNotBlank()) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                            Text(
                                text = "Вывод",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = result.output,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 18.sp
                                    ),
                                    color = if (result.isError) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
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
