package app.altsquad.gemini.ui.components

import android.Manifest
import androidx.compose.foundation.BorderStroke
import coil.decode.SvgDecoder
import coil.ImageLoader
import app.altsquad.gemini.data.RecommendedSkill
import app.altsquad.gemini.data.ManagedSkill
import app.altsquad.gemini.data.GeminiConnector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.Image
import androidx.compose.animation.core.animateDpAsState
import android.util.Size
import android.media.MediaMetadataRetriever
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import android.provider.MediaStore
import android.os.Build
import android.content.ContentUris
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import app.altsquad.gemini.network.ImageStyleItem
import app.altsquad.gemini.network.ToolOptionGroup
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Switch
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.altsquad.gemini.data.ChatAttachment
import app.altsquad.gemini.ui.theme.expressiveEffectsSpring
import app.altsquad.gemini.ui.theme.expressiveFastSpatialSpring
import app.altsquad.gemini.voice.VoiceInputController
import coil.compose.AsyncImage
import java.util.Locale

private enum class ComposerActionMode {
    SEND,
    STOP
}

private data class ComposerToolOption(
    val code: Int,
    val title: String,
    val shortTitle: String,
    val subtitle: String,
    val icon: ImageVector
)

private val COMPOSER_TOOL_OPTIONS = listOf(
    ComposerToolOption(
        code = 14,
        title = "Создавайте изображения",
        shortTitle = "Изображения",
        subtitle = "Генерируйте и редактируйте изображения",
        icon = Icons.Outlined.Image
    ),
    ComposerToolOption(
        code = 11,
        title = "Создание видео",
        shortTitle = "Видео",
        subtitle = "Воплощайте идеи в жизнь",
        icon = Icons.Outlined.Movie
    ),
    ComposerToolOption(
        code = 21,
        title = "Создание музыки",
        shortTitle = "Музыка",
        subtitle = "Создавайте музыку",
        icon = Icons.Outlined.MusicNote
    ),
    ComposerToolOption(
        code = 2,
        title = "Canvas",
        shortTitle = "Canvas",
        subtitle = "Пишите код или текст и создавайте презентации",
        icon = Icons.Outlined.DashboardCustomize
    ),
    ComposerToolOption(
        code = 24,
        title = "Обучение",
        shortTitle = "Обучение",
        subtitle = "Получайте пошаговые инструкции",
        icon = Icons.Outlined.School
    ),
    ComposerToolOption(
        code = 1,
        title = "Deep Research",
        shortTitle = "Deep Research",
        subtitle = "Получайте подробные отчёты",
        icon = Icons.Outlined.TravelExplore
    )
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GeminiComposer(
    text: String,
    onTextChange: (String) -> Unit,
    attachments: List<ChatAttachment>,
    onRemoveAttachment: (String) -> Unit,
    onPreviewAttachment: (ChatAttachment) -> Unit = {},
    onPickPhotos: () -> Unit,
    onAddQuickMediaUri: (Uri) -> Unit = {},
    managedSkills: List<ManagedSkill> = emptyList(),
    recommendedSkills: List<RecommendedSkill> = emptyList(),
    connectors: List<GeminiConnector> = emptyList(),
    onEnsureMentionsLoaded: () -> Unit = {},
    onPickFiles: () -> Unit,
    onPickDrive: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onAttachCode: () -> Unit = {},
    onOpenNotebooks: () -> Unit = {},
    onOpenMaps: () -> Unit = {},
    mapsEnabled: Boolean = false,
    personalIntelligenceEnabled: Boolean = true,
    onTogglePersonalIntelligence: (Boolean) -> Unit = {},
    shizukuAiEnabled: Boolean = false,
    onToggleShizukuAi: (Boolean) -> Unit = {},
    hasProSubscription: Boolean = false,
    isTaskMode: Boolean,
    onSetTaskMode: (Boolean) -> Unit,
    isTemporaryChat: Boolean,
    isGuestMode: Boolean = false,
    selectedToolMode: Int?,
    onSelectToolMode: (Int?) -> Unit,
    activeToolOptionGroups: List<ToolOptionGroup> = emptyList(),
    selectedToolSubOptions: Map<Int, Int> = emptyMap(),
    onSelectToolSubOption: (groupId: Int, optionId: Int) -> Unit = { _, _ -> },
    imageStyles: List<ImageStyleItem> = emptyList(),
    isLoadingImageStyles: Boolean = false,
    imageLoader: ImageLoader? = null,
    isStreaming: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    activeGemName: String? = null,
    onClearActiveGem: () -> Unit = {},
    voiceLanguage: String = "auto",
    voiceAutoSend: Boolean = false,
    showModeSwitcher: Boolean = true,
    replyingToSnippet: String? = null,
    onCancelReply: () -> Unit = {},
    editingOriginalText: String? = null,
    onCancelEdit: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val canSend = text.isNotBlank() || attachments.isNotEmpty()
    var showAttachSheet by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    var isHoldingQuickMedia by remember { mutableStateOf(false) }
    var hoveredMediaIndex by remember { mutableStateOf<Int?>(null) }
    var isHoveringAllMedia by remember { mutableStateOf(false) }
    var quickMediaItems by remember { mutableStateOf<List<QuickMediaEntry>>(emptyList()) }
    var mediaReloadToken by remember { mutableStateOf(0) }
    val mediaPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    fun hasAnyMediaPermission(): Boolean {
        return mediaPermissions.any { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            mediaReloadToken++
        } else {
            onPickPhotos()
        }
    }
    LaunchedEffect(mediaReloadToken, isHoldingQuickMedia) {
        if (hasAnyMediaPermission() && (quickMediaItems.isEmpty() || isHoldingQuickMedia)) {
            quickMediaItems = withContext(Dispatchers.IO) {
                loadRecentQuickMedia(context, limit = 5)
            }
        }
    }

    // Active @ mention query detection (matches official Gemini @skills & @connectors popup)
    val activeMentionRangeAndQuery = remember(text) {
        val atIdx = text.lastIndexOf('@')
        if (atIdx < 0) {
            null
        } else {
            val validPrefix = atIdx == 0 || text[atIdx - 1].isWhitespace()
            val afterAt = text.substring(atIdx + 1)
            if (validPrefix && !afterAt.contains(' ') && !afterAt.contains('\n')) {
                atIdx to afterAt
            } else {
                null
            }
        }
    }
    LaunchedEffect(activeMentionRangeAndQuery != null) {
        if (activeMentionRangeAndQuery != null) {
            onEnsureMentionsLoaded()
        }
    }
    var pendingVoiceAutoSend by remember { mutableStateOf(false) }

    val voiceController = remember(context) { VoiceInputController(context) }
    DisposableEffect(voiceController) {
        onDispose { voiceController.destroy() }
    }

    val isListening by voiceController.isListening.collectAsState()
    val partialText by voiceController.partialText.collectAsState()
    val rmsLevel by voiceController.rmsLevel.collectAsState()
    var textBeforeVoice by remember { mutableStateOf("") }

    LaunchedEffect(isListening, partialText) {
        if (isListening && partialText.isNotBlank()) {
            val combined = if (textBeforeVoice.isBlank()) {
                partialText
            } else {
                "${textBeforeVoice.trimEnd()} $partialText"
            }
            onTextChange(combined)
        }
    }

    LaunchedEffect(text, pendingVoiceAutoSend) {
        if (pendingVoiceAutoSend && text.isNotBlank() && !isStreaming) {
            pendingVoiceAutoSend = false
            onSend()
        }
    }

    val startVoiceRecognition: () -> Unit = {
        textBeforeVoice = text
        val resolvedLang = if (voiceLanguage.isBlank() || voiceLanguage.equals("auto", ignoreCase = true)) {
            Locale.getDefault().toLanguageTag()
        } else {
            voiceLanguage
        }
        voiceController.startListening(
            onFinalResult = { spoken ->
                val cleaned = spoken.trim()
                if (cleaned.isNotEmpty()) {
                    val combined = if (textBeforeVoice.isBlank()) {
                        cleaned
                    } else {
                        "${textBeforeVoice.trimEnd()} $cleaned"
                    }
                    onTextChange(combined)
                    if (voiceAutoSend) {
                        pendingVoiceAutoSend = true
                    }
                }
            },
            onError = { /* VoiceInputController resets listening state */ },
            languageTag = resolvedLang
        )
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceRecognition()
        }
    }

    val activeTool = remember(selectedToolMode) {
        COMPOSER_TOOL_OPTIONS.firstOrNull { it.code == selectedToolMode }
    }
    var showImageStyles by remember(selectedToolMode) { mutableStateOf(false) }

    val actionMode = if (isStreaming) ComposerActionMode.STOP else ComposerActionMode.SEND
    val actionEnabled = isStreaming || canSend

    val actionInteractionSource = remember { MutableInteractionSource() }
    val isActionPressed by actionInteractionSource.collectIsPressedAsState()

    val actionBgColor by animateColorAsState(
        targetValue = when {
            isStreaming -> MaterialTheme.colorScheme.primary
            canSend -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = expressiveEffectsSpring(),
        label = "composer_action_bg"
    )
    val actionContentColor by animateColorAsState(
        targetValue = when {
            isStreaming -> MaterialTheme.colorScheme.onPrimary
            canSend -> MaterialTheme.colorScheme.onPrimary
            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.48f)
        },
        animationSpec = expressiveEffectsSpring(),
        label = "composer_action_fg"
    )
    val actionScale by animateFloatAsState(
        targetValue = when {
            isActionPressed && actionEnabled -> 0.90f
            actionEnabled -> 1.0f
            else -> 0.94f
        },
        animationSpec = expressiveFastSpatialSpring(),
        label = "composer_action_scale"
    )

    val micInteractionSource = remember { MutableInteractionSource() }
    val isMicPressed by micInteractionSource.collectIsPressedAsState()

    val micBgColor by animateColorAsState(
        targetValue = if (isListening) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            Color.Transparent
        },
        animationSpec = expressiveEffectsSpring(),
        label = "composer_mic_bg"
    )
    val micContentColor by animateColorAsState(
        targetValue = if (isListening) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = expressiveEffectsSpring(),
        label = "composer_mic_fg"
    )
    val micScale by animateFloatAsState(
        targetValue = when {
            isMicPressed -> 0.90f
            isListening -> 1.04f + (rmsLevel.coerceIn(0f, 10f) * 0.018f)
            else -> 1f
        },
        animationSpec = expressiveFastSpatialSpring(),
        label = "composer_mic_scale"
    )

    if (showAttachSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            sheetState = sheetState,
            dragHandle = {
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
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            NimbusAttachSheetContent(
                selectedToolMode = selectedToolMode,
                personalIntelligenceEnabled = personalIntelligenceEnabled,
                onTogglePersonalIntelligence = onTogglePersonalIntelligence,
                shizukuAiEnabled = shizukuAiEnabled,
                onToggleShizukuAi = onToggleShizukuAi,
                onPickPhotos = {
                    showAttachSheet = false
                    onPickPhotos()
                },
                onTakePhoto = {
                    showAttachSheet = false
                    onTakePhoto()
                },
                onPickFiles = {
                    showAttachSheet = false
                    onPickFiles()
                },
                onPickDrive = {
                    showAttachSheet = false
                    onPickDrive()
                },
                onOpenNotebooks = {
                    showAttachSheet = false
                    onOpenNotebooks()
                },
                mapsEnabled = mapsEnabled,
                onOpenMaps = {
                    showAttachSheet = false
                    onOpenMaps()
                },
                onAttachCode = {
                    showAttachSheet = false
                    onAttachCode()
                },
                onSelectTool = { code ->
                    val next = if (selectedToolMode == code) null else code
                    onSelectToolMode(next)
                    showAttachSheet = false
                }
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = showModeSwitcher && hasProSubscription && !isTemporaryChat && !isGuestMode,
            enter = fadeIn(expressiveEffectsSpring()) + expandVertically(),
            exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically()
        ) {
            ModeSwitcherRow(
                isTaskMode = isTaskMode,
                onSetTaskMode = { task ->
                    if (task != isTaskMode) {
                        NimbusHaptics.tick(context)
                        onSetTaskMode(task)
                    }
                }
            )
        }

        AnimatedVisibility(
            visible = !activeGemName.isNullOrBlank(),
            enter = fadeIn(expressiveEffectsSpring()) + expandVertically(),
            exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically()
        ) {
            val gemLabel = activeGemName.orEmpty()
            if (gemLabel.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Diamond,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = gemLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .clickable {
                                    NimbusHaptics.tick(context)
                                    onClearActiveGem()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Отключить Gem-бота",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }



        val supportsVisualStyles = selectedToolMode == 14 || selectedToolMode == 11
        val isMusicTool = selectedToolMode == 21
        val showToolOptionsBar = !isGuestMode && selectedToolMode != null &&
            (activeToolOptionGroups.isNotEmpty() || supportsVisualStyles)
        AnimatedVisibility(
            visible = showToolOptionsBar,
            enter = fadeIn(expressiveEffectsSpring()) + expandVertically(),
            exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(activeToolOptionGroups, key = { it.groupId }) { group ->
                        var expanded by remember(group.groupId) { mutableStateOf(false) }
                        val selectedId = selectedToolSubOptions[group.groupId]
                        val currentOpt = group.options.firstOrNull { it.id == selectedId }
                            ?: group.options.firstOrNull { it.isDefault }
                            ?: group.options.firstOrNull()
                        Box {
                            Surface(
                                onClick = {
                                    NimbusHaptics.tick(context)
                                    expanded = true
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = currentOpt?.label ?: group.label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = group.label,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                                shape = RoundedCornerShape(18.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                            ) {
                                group.options.forEach { opt ->
                                    val isChosen = opt.id == currentOpt?.id
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = opt.label,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = if (isChosen) FontWeight.SemiBold else FontWeight.Normal
                                                ),
                                                color = if (isChosen) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                }
                                            )
                                        },
                                        trailingIcon = if (isChosen) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            NimbusHaptics.tick(context)
                                            onSelectToolSubOption(group.groupId, opt.id)
                                            expanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (supportsVisualStyles || isMusicTool) {
                        item(key = "image_styles_toggle") {
                            Surface(
                                onClick = {
                                    NimbusHaptics.tick(context)
                                    showImageStyles = !showImageStyles
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = if (showImageStyles) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                contentColor = if (showImageStyles) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Palette,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (supportsVisualStyles && imageStyles.isNotEmpty()) "Стили (${imageStyles.size})" else "Стили",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = (supportsVisualStyles || isMusicTool) && showImageStyles,
                    enter = fadeIn(expressiveEffectsSpring()) + expandVertically(),
                    exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically()
                ) {
                    if (isMusicTool) {
                        val genreGroup = activeToolOptionGroups.firstOrNull { it.groupId == 18 }
                        val selectedGenreId = genreGroup?.let { selectedToolSubOptions[it.groupId] }
                        val genreOpts = genreGroup?.options.orEmpty()
                        if (genreOpts.isNotEmpty()) {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(genreOpts, key = { it.id }) { opt ->
                                    val isChosen = opt.id == selectedGenreId ||
                                        (selectedGenreId == null && opt.isDefault)
                                    Surface(
                                        onClick = {
                                            NimbusHaptics.tick(context)
                                            if (genreGroup != null) {
                                                onSelectToolSubOption(genreGroup.groupId, opt.id)
                                            }
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (isChosen) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                        contentColor = if (isChosen) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        border = if (isChosen) {
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                        } else null
                                    ) {
                                        Text(
                                            text = opt.label,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (isChosen) FontWeight.SemiBold else FontWeight.Medium
                                            ),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    } else if (isLoadingImageStyles && imageStyles.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    } else if (imageStyles.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(imageStyles, key = { it.id }) { style ->
                                val mentionToken = "@${style.handle}"
                                val isApplied = text.contains(mentionToken, ignoreCase = true)
                                Surface(
                                    onClick = {
                                        NimbusHaptics.tick(context)
                                        val nextText = if (isApplied) {
                                            text.replace(Regex("(?i)${Regex.escape(mentionToken)}\\s*"), "").trimStart()
                                        } else {
                                            val prefix = if (text.isBlank()) "" else if (text.endsWith(" ")) text else "$text "
                                            "$prefix$mentionToken "
                                        }
                                        onTextChange(nextText)
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isApplied) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    border = if (isApplied) {
                                        androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                    } else null,
                                    modifier = Modifier.width(82.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(5.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(58.dp)
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (!style.previewUrl.isNullOrBlank()) {
                                                if (imageLoader != null) {
                                                    AsyncImage(
                                                        model = style.previewUrl,
                                                        imageLoader = imageLoader,
                                                        contentDescription = style.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    AsyncImage(
                                                        model = style.previewUrl,
                                                        contentDescription = style.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.Palette,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = style.name,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = if (isApplied) FontWeight.SemiBold else FontWeight.Medium
                                            ),
                                            color = if (isApplied) {
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = editingOriginalText != null,
            enter = fadeIn(expressiveEffectsSpring()) + expandVertically(),
            exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically()
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Редактирование сообщения",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val snippet = editingOriginalText.orEmpty().trim()
                        if (snippet.isNotEmpty()) {
                            Text(
                                text = snippet,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            NimbusHaptics.tick(context)
                            onCancelEdit()
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Отменить редактирование",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = editingOriginalText == null && !replyingToSnippet.isNullOrBlank(),
            enter = fadeIn(expressiveEffectsSpring()) + expandVertically(),
            exit = fadeOut(expressiveEffectsSpring()) + shrinkVertically()
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Ответ на сообщение",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                        Text(
                            text = replyingToSnippet.orEmpty().trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            NimbusHaptics.tick(context)
                            onCancelReply()
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Отменить ответ",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        val mentionPair = activeMentionRangeAndQuery
        if (mentionPair != null) {
            val (atIndex, query) = mentionPair
            val q = query.trim().lowercase()
            val installedIds = remember(managedSkills) { managedSkills.map { it.id }.toSet() }
            val installedNames = remember(managedSkills) { managedSkills.map { it.name.lowercase() }.toSet() }
            val matchedInstalledSkills = remember(managedSkills, q) {
                managedSkills.filter { s ->
                    q.isEmpty() || s.name.lowercase().contains(q) || s.description.lowercase().contains(q)
                }
            }
            val matchedRecommendedSkills = remember(recommendedSkills, installedIds, installedNames, q) {
                recommendedSkills.filter { s ->
                    s.id !in installedIds && s.name.lowercase() !in installedNames &&
                        (q.isEmpty() || s.name.lowercase().contains(q) || s.description.lowercase().contains(q))
                }
            }
            val matchedConnectors = remember(connectors, q) {
                connectors.filter { c ->
                    q.isEmpty() || c.name.lowercase().contains(q) || c.description.lowercase().contains(q)
                }
            }
            val hasAnyMatches = matchedInstalledSkills.isNotEmpty() ||
                matchedRecommendedSkills.isNotEmpty() ||
                matchedConnectors.isNotEmpty()

            if (hasAnyMatches) {
                MentionSuggestionsCard(
                    installedSkills = matchedInstalledSkills,
                    recommendedSkills = matchedRecommendedSkills,
                    connectors = matchedConnectors,
                    onSelectMention = { label ->
                        NimbusHaptics.tick(context)
                        val prefix = text.substring(0, atIndex)
                        onTextChange("$prefix@$label ")
                    }
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                if (attachments.isNotEmpty()) {
                    val attStripAlpha by animateFloatAsState(
                        targetValue = if (isHoldingQuickMedia) 0.22f else 1f,
                        animationSpec = expressiveEffectsSpring(),
                        label = "att_strip_alpha"
                    )
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(attStripAlpha)
                            .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(attachments, key = { it.id }) { attachment ->
                            AttachmentThumbnail(
                                attachment = attachment,
                                onPreview = { onPreviewAttachment(attachment) },
                                onRemove = { onRemoveAttachment(attachment.id) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val latestQuickMedia by rememberUpdatedState(quickMediaItems)
                    val latestHasAttachments by rememberUpdatedState(attachments.isNotEmpty())
                    val latestOnAddQuickMediaUri by rememberUpdatedState(onAddQuickMediaUri)
                    val attachedUris = remember(attachments) { attachments.map { it.localUri }.toSet() }
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val quickUp = withTimeoutOrNull(220L) {
                                            waitForUpOrCancellation()
                                        }
                                        if (quickUp != null) {
                                            NimbusHaptics.tap(context)
                                            showAttachSheet = true
                                            return@awaitEachGesture
                                        }
                                        if (!hasAnyMediaPermission()) {
                                            NimbusHaptics.tap(context)
                                            mediaPermissionLauncher.launch(mediaPermissions)
                                            return@awaitEachGesture
                                        }
                                        NimbusHaptics.confirm(context)
                                        isHoldingQuickMedia = true
                                        hoveredMediaIndex = null
                                        isHoveringAllMedia = false
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id }
                                                    ?: event.changes.firstOrNull()
                                                    ?: break
                                                if (!change.pressed) {
                                                    val chosenAll = isHoveringAllMedia
                                                    val chosenIdx = hoveredMediaIndex
                                                    isHoldingQuickMedia = false
                                                    hoveredMediaIndex = null
                                                    isHoveringAllMedia = false
                                                    if (chosenAll) {
                                                        NimbusHaptics.confirm(context)
                                                        onPickPhotos()
                                                    } else if (chosenIdx != null) {
                                                        latestQuickMedia.getOrNull(chosenIdx)?.let { entry ->
                                                            NimbusHaptics.confirm(context)
                                                            onAddQuickMediaUri(entry.uri)
                                                        }
                                                    }
                                                    break
                                                }
                                                change.consume()
                                                val dxDp = with(density) { change.position.x.toDp().value }
                                                val dyShift = if (latestHasAttachments) 76f else 0f
                                                val dyDp = with(density) { change.position.y.toDp().value } + dyShift
                                                val nextAll = dyDp < -104f
                                                val curItems = latestQuickMedia
                                                val nextIdx = if (!nextAll && dyDp in -104f..-8f && dxDp >= -14f && curItems.isNotEmpty()) {
                                                    ((dxDp + 8f) / 72f).toInt().coerceIn(0, curItems.lastIndex)
                                                } else {
                                                    null
                                                }
                                                if (nextAll != isHoveringAllMedia || nextIdx != hoveredMediaIndex) {
                                                    NimbusHaptics.tick(context)
                                                    isHoveringAllMedia = nextAll
                                                    hoveredMediaIndex = nextIdx
                                                }
                                            }
                                        } finally {
                                            isHoldingQuickMedia = false
                                            hoveredMediaIndex = null
                                            isHoveringAllMedia = false
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Прикрепить или выбрать инструмент",
                                tint = if (isHoldingQuickMedia) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        if (isHoldingQuickMedia) {
                            val popupOffsetX = with(density) { (-12).dp.roundToPx() }
                            val popupOffsetY = with(density) { (if (attachments.isNotEmpty()) (-134).dp else (-56).dp).roundToPx() }
                            Popup(
                                alignment = Alignment.BottomStart,
                                offset = IntOffset(popupOffsetX, popupOffsetY),
                                onDismissRequest = {
                                    isHoldingQuickMedia = false
                                    hoveredMediaIndex = null
                                    isHoveringAllMedia = false
                                },
                                properties = PopupProperties(
                                    focusable = false,
                                    clippingEnabled = false
                                )
                            ) {
                                QuickMediaHoldRowOverlay(
                                    items = quickMediaItems,
                                    hoveredIndex = hoveredMediaIndex,
                                    showAllMediaPill = isHoveringAllMedia,
                                    attachedUris = attachedUris
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp, max = 140.dp)
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (text.isEmpty()) {
                            Text(
                                text = when {
                                    isListening -> "Слушаю..."
                                    isTaskMode && hasProSubscription && !isTemporaryChat -> "Опишите задачу"
                                    else -> "Спросить Gemini..."
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isListening) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val textFieldState = rememberTextFieldState(initialText = text)
                        val latestText by rememberUpdatedState(text)
                        val latestOnTextChange by rememberUpdatedState(onTextChange)
                        LaunchedEffect(text) {
                            if (textFieldState.text.toString() != text) {
                                textFieldState.edit {
                                    replace(0, length, text)
                                    placeCursorAtEnd()
                                }
                            }
                        }
                        LaunchedEffect(textFieldState) {
                            snapshotFlow { textFieldState.text.toString() }
                                .collect { cur ->
                                    if (cur != latestText) {
                                        latestOnTextChange(cur)
                                    }
                                }
                        }
                        val receiveContentListener = remember {
                            ReceiveContentListener { transferableContent ->
                                if (!transferableContent.hasMediaType(MediaType.Image)) {
                                    return@ReceiveContentListener transferableContent
                                }
                                transferableContent.consume { item ->
                                    val uri = item.uri
                                    if (uri != null) {
                                        NimbusHaptics.confirm(context)
                                        latestOnAddQuickMediaUri(uri)
                                        true
                                    } else {
                                        false
                                    }
                                }
                            }
                        }
                        BasicTextField(
                            state = textFieldState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .contentReceiver(receiveContentListener),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences
                            )
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = micBgColor,
                        contentColor = micContentColor,
                        modifier = Modifier
                            .size(38.dp)
                            .scale(micScale)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = micInteractionSource,
                                indication = null
                            ) {
                                NimbusHaptics.tick(context)
                                if (isListening) {
                                    voiceController.stopListening()
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        startVoiceRecognition()
                                    } else {
                                        recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            }
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = if (isListening) "Остановить голосовой ввод" else "Голосовой ввод",
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = actionBgColor,
                        contentColor = actionContentColor,
                        modifier = Modifier
                            .size(40.dp)
                            .scale(actionScale)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = actionInteractionSource,
                                indication = null,
                                enabled = actionEnabled
                            ) {
                                when (actionMode) {
                                    ComposerActionMode.STOP -> {
                                        NimbusHaptics.warning(context)
                                        onStop()
                                    }
                                    ComposerActionMode.SEND -> {
                                        NimbusHaptics.send(context)
                                        if (isListening) voiceController.stopListening()
                                        onSend()
                                    }
                                }
                            }
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = actionMode,
                                transitionSpec = {
                                    (fadeIn(expressiveEffectsSpring()) + scaleIn(
                                        expressiveFastSpatialSpring(),
                                        initialScale = 0.7f
                                    )).togetherWith(
                                        fadeOut(expressiveEffectsSpring()) + scaleOut(
                                            expressiveFastSpatialSpring(),
                                            targetScale = 0.7f
                                        )
                                    )
                                },
                                label = "composer_action_morph"
                            ) { mode ->
                                val (icon, desc) = when (mode) {
                                    ComposerActionMode.STOP -> Icons.Rounded.Stop to "Остановить генерацию"
                                    ComposerActionMode.SEND -> Icons.Rounded.ArrowUpward to "Отправить"
                                }
                                Icon(
                                    imageVector = icon,
                                    contentDescription = desc,
                                    modifier = Modifier.size(20.dp)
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
private fun ModeSwitcherRow(
    isTaskMode: Boolean,
    onSetTaskMode: (Boolean) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ModePillItem(
            label = "Чат",
            selected = !isTaskMode,
            onClick = { onSetTaskMode(false) }
        )
        ModePillItem(
            label = "Задача",
            selected = isTaskMode,
            onClick = { onSetTaskMode(true) }
        )
    }
}

@Composable
private fun ModePillItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = expressiveFastSpatialSpring(),
        label = "mode_pill_scale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = expressiveEffectsSpring(),
        label = "mode_pill_bg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = expressiveEffectsSpring(),
        label = "mode_pill_fg"
    )

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        modifier = Modifier
            .scale(scale)
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = textColor,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
        )
    }
}

@Composable
fun NimbusAttachSheetContent(
    selectedToolMode: Int?,
    personalIntelligenceEnabled: Boolean = true,
    onTogglePersonalIntelligence: (Boolean) -> Unit = {},
    shizukuAiEnabled: Boolean = false,
    onToggleShizukuAi: (Boolean) -> Unit = {},
    onPickPhotos: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickFiles: () -> Unit,
    onPickDrive: () -> Unit,
    onOpenNotebooks: () -> Unit = {},
    mapsEnabled: Boolean = false,
    onOpenMaps: () -> Unit = {},
    onAttachCode: () -> Unit = {},
    applyNavigationBarsPadding: Boolean = true,
    tileRowState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    onSelectTool: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (applyNavigationBarsPadding) Modifier.navigationBarsPadding() else Modifier)
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        LazyRow(
            state = tileRowState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                AttachSquircleTile(
                    icon = Icons.Outlined.AddPhotoAlternate,
                    label = "Фото",
                    onClick = onPickPhotos,
                    modifier = Modifier.width(112.dp).height(112.dp)
                )
            }
            item {
                AttachSquircleTile(
                    icon = Icons.Outlined.PhotoCamera,
                    label = "Открыть\nкамеру",
                    onClick = onTakePhoto,
                    modifier = Modifier.width(112.dp).height(112.dp)
                )
            }
            item {
                AttachSquircleTile(
                    icon = Icons.Rounded.AttachFile,
                    label = "Файлы",
                    onClick = onPickFiles,
                    modifier = Modifier.width(112.dp).height(112.dp)
                )
            }
            item {
                AttachSquircleTile(
                    icon = DriveExportIcon,
                    label = "Диск",
                    onClick = onPickDrive,
                    modifier = Modifier.width(112.dp).height(112.dp)
                )
            }
            if (mapsEnabled) {
                item {
                    AttachSquircleTile(
                        icon = Icons.Outlined.Map,
                        label = "Карта",
                        onClick = onOpenMaps,
                        modifier = Modifier.width(112.dp).height(112.dp)
                    )
                }
            }
            item {
                AttachSquircleTile(
                    icon = Icons.Rounded.Code,
                    label = "Код",
                    onClick = onAttachCode,
                    modifier = Modifier.width(112.dp).height(112.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            COMPOSER_TOOL_OPTIONS.forEach { tool ->
                val isSelected = selectedToolMode == tool.code
                val rowShape = RoundedCornerShape(18.dp)
                Surface(
                    shape = rowShape,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        Color.Transparent
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(rowShape)
                        .clickable { onSelectTool(tool.code) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Icon(
                            imageVector = tool.icon,
                            contentDescription = null,
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tool.title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                text = tool.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onTogglePersonalIntelligence(!personalIntelligenceEnabled) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.PersonOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Персональный ИИ",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                text = "Labs",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "Персонализировать чат, если это полезно",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = personalIntelligenceEnabled,
                    onCheckedChange = onTogglePersonalIntelligence
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onToggleShizukuAi(!shizukuAiEnabled) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Команды Shizuku",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                text = "ADB",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "Выполнять ADB/shell-команды на устройстве",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = shizukuAiEnabled,
                    onCheckedChange = onToggleShizukuAi
                )
            }
        }
    }
}

@Composable
private fun AttachSquircleTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(36.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AttachmentThumbnail(
    attachment: ChatAttachment,
    onPreview: () -> Unit = {},
    onRemove: () -> Unit
) {
    val isImage = attachment.mimeType.startsWith("image/", ignoreCase = true)
    Box(
        modifier = Modifier.size(64.dp)
    ) {
        if (isImage) {
            AsyncImage(
                model = attachment.localUri,
                contentDescription = attachment.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable(onClick = onPreview)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(6.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = attachment.fileName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(3.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.76f))
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Удалить вложение",
                tint = Color.White,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}


internal data class QuickMediaEntry(
    val uri: Uri,
    val isVideo: Boolean,
    val durationMs: Long,
    val dateAddedSec: Long,
    val videoThumb: Bitmap? = null
)

internal fun loadRecentQuickMedia(context: android.content.Context, limit: Int = 5): List<QuickMediaEntry> {
    val entries = mutableListOf<QuickMediaEntry>()
    val resolver = context.contentResolver

    runCatching {
        val imgCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val imgProj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED)
        resolver.query(
            imgCol,
            imgProj,
            null,
            null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            var count = 0
            while (cursor.moveToNext() && count < limit) {
                val id = cursor.getLong(idCol)
                val dateAdded = cursor.getLong(dateCol)
                entries.add(
                    QuickMediaEntry(
                        uri = ContentUris.withAppendedId(imgCol, id),
                        isVideo = false,
                        durationMs = 0L,
                        dateAddedSec = dateAdded
                    )
                )
                count++
            }
        }
    }

    runCatching {
        val vidCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val vidProj = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DURATION
        )
        resolver.query(
            vidCol,
            vidProj,
            null,
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            var count = 0
            while (cursor.moveToNext() && count < limit) {
                val id = cursor.getLong(idCol)
                val dateAdded = cursor.getLong(dateCol)
                val dur = cursor.getLong(durCol)
                val uri = ContentUris.withAppendedId(vidCol, id)
                entries.add(
                    QuickMediaEntry(
                        uri = uri,
                        isVideo = true,
                        durationMs = dur,
                        dateAddedSec = dateAdded
                    )
                )
                count++
            }
        }
    }

    return entries
        .sortedByDescending { it.dateAddedSec }
        .take(limit)
        .map { item ->
            if (!item.isVideo) {
                item
            } else {
                val thumb = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        resolver.loadThumbnail(item.uri, Size(240, 240), null)
                    } else {
                        val mmr = MediaMetadataRetriever()
                        try {
                            mmr.setDataSource(context, item.uri)
                            mmr.getFrameAtTime(0)
                        } finally {
                            mmr.release()
                        }
                    }
                }.getOrNull()
                item.copy(videoThumb = thumb)
            }
        }
}

private fun formatVideoDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}

@Composable
internal fun QuickMediaHoldRowOverlay(
    items: List<QuickMediaEntry>,
    hoveredIndex: Int?,
    showAllMediaPill: Boolean,
    attachedUris: Set<String> = emptySet()
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(start = 14.dp, end = 18.dp, top = 32.dp, bottom = 10.dp)
    ) {
        // «Все медиа» pill appears when dragging finger UP above the row
        AnimatedVisibility(
            visible = showAllMediaPill,
            enter = fadeIn(expressiveEffectsSpring()) + scaleIn(expressiveFastSpatialSpring(), initialScale = 0.85f),
            exit = fadeOut(expressiveEffectsSpring()) + scaleOut(expressiveFastSpatialSpring(), targetScale = 0.85f)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 8.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Все медиа",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // Borderless, background-free horizontal row of recent photos & videos
        if (items.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                items.forEachIndexed { idx, entry ->
                    val isHovered = hoveredIndex == idx && !showAllMediaPill
                    val itemScale by animateFloatAsState(
                        targetValue = when {
                            isHovered -> 1.24f
                            hoveredIndex != null || showAllMediaPill -> 0.92f
                            else -> 1.0f
                        },
                        animationSpec = expressiveFastSpatialSpring(),
                        label = "qm_scale_$idx"
                    )
                    val itemLift by animateDpAsState(
                        targetValue = if (isHovered) (-14).dp else 0.dp,
                        animationSpec = expressiveFastSpatialSpring(),
                        label = "qm_lift_$idx"
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        shadowElevation = if (isHovered) 12.dp else 6.dp,
                        border = null,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .size(64.dp)
                            .offset(y = itemLift)
                            .scale(itemScale)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (entry.isVideo && entry.videoThumb != null) {
                                Image(
                                    bitmap = entry.videoThumb.asImageBitmap(),
                                    contentDescription = "Недавнее видео",
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                coil.compose.AsyncImage(
                                    model = entry.uri,
                                    contentDescription = if (entry.isVideo) "Недавнее видео" else "Недавнее фото",
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            val alreadyAttached = entry.uri.toString() in attachedUris
                            if (alreadyAttached) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Уже прикреплено",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            if (entry.isVideo) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.Black.copy(alpha = 0.68f),
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Text(
                                            text = formatVideoDuration(entry.durationMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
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
private fun MentionSuggestionsCard(
    installedSkills: List<ManagedSkill>,
    recommendedSkills: List<RecommendedSkill>,
    connectors: List<GeminiConnector>,
    onSelectMention: (String) -> Unit
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val svgLoader = remember(context) {
        ImageLoader.Builder(context)
            .components { add(SvgDecoder.Factory()) }
            .crossfade(true)
            .build()
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        border = BorderStroke(
            width = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .heightIn(max = 260.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (installedSkills.isNotEmpty() || recommendedSkills.isNotEmpty()) {
                Text(
                    text = "Навыки",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                installedSkills.take(5).forEach { skill ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectMention(skill.name) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = skill.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                recommendedSkills.take(5).forEach { skill ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectMention(skill.name) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = skill.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Рекомендуется",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (connectors.isNotEmpty()) {
                if (installedSkills.isNotEmpty() || recommendedSkills.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Text(
                    text = "Коннекторы",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                connectors.take(8).forEach { connector ->
                    val iconUrl = if (isDark && !connector.darkIconUrl.isNullOrBlank()) {
                        connector.darkIconUrl
                    } else {
                        connector.iconUrl
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectMention(connector.name) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!iconUrl.isNullOrBlank()) {
                            coil.compose.AsyncImage(
                                model = iconUrl,
                                imageLoader = svgLoader,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Extension,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = connector.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}


/**
 * Material Symbols Outlined "drive_export" (24x24 viewport) matching 8618.png:
 * rounded Google Drive triangle with diagonal export arrow in bottom-right corner.
 */
private val DriveExportIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "DriveExport",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            stroke = null
        ) {
            // Bottom-right diagonal export arrow (pointing up-right)
            moveTo(16.9f, 22.5f)
            lineTo(15.5f, 21.1f)
            lineTo(18.6f, 18.0f)
            horizontalLineTo(16.0f)
            verticalLineTo(16.0f)
            horizontalLineTo(22.0f)
            verticalLineTo(22.0f)
            horizontalLineTo(20.0f)
            verticalLineTo(19.4f)
            lineTo(16.9f, 22.5f)
            close()

            // Rounded Google Drive triangle body with cut-out for export arrow
            moveTo(6.5f, 20.5f)
            quadTo(5.125f, 20.5f, 4.1f, 19.65f)
            quadTo(3.075f, 18.8f, 2.725f, 17.45f)
            quadTo(2.45f, 16.4f, 2.675f, 15.35f)
            quadTo(2.9f, 14.3f, 3.45f, 13.35f)
            lineTo(8.55f, 4.5f)
            quadTo(9.125f, 3.5f, 10.075f, 2.975f)
            quadTo(11.025f, 2.45f, 12.1f, 2.45f)
            quadTo(13.175f, 2.45f, 14.125f, 2.975f)
            quadTo(15.075f, 3.5f, 15.65f, 4.5f)
            lineTo(20.1f, 12.2f)
            lineTo(18.35f, 13.2f)
            lineTo(16.85f, 10.6f)
            horizontalLineTo(11.35f)
            lineTo(13.5f, 14.35f)
            lineTo(14.0f, 14.0f)
            verticalLineTo(16.3f)
            lineTo(12.2f, 19.4f)
            lineTo(11.55f, 20.5f)
            horizontalLineTo(6.5f)
            close()

            // Upper inner triangle cutout
            moveTo(10.2f, 8.6f)
            horizontalLineTo(15.7f)
            lineTo(13.9f, 5.5f)
            quadTo(13.6f, 4.975f, 13.125f, 4.7125f)
            quadTo(12.65f, 4.45f, 12.1f, 4.45f)
            quadTo(11.55f, 4.45f, 11.075f, 4.7125f)
            quadTo(10.6f, 4.975f, 10.3f, 5.5f)
            lineTo(10.2f, 8.6f)
            close()

            // Lower-left inner triangle cutout
            moveTo(6.5f, 18.5f)
            horizontalLineTo(10.4f)
            lineTo(12.35f, 15.1f)
            lineTo(8.55f, 8.55f)
            lineTo(5.2f, 14.35f)
            quadTo(4.75f, 15.15f, 4.65f, 16.05f)
            quadTo(4.55f, 16.95f, 5.05f, 17.725f)
            quadTo(5.55f, 18.5f, 6.5f, 18.5f)
            close()
        }
    }.build()
}
