package app.altsquad.gemini.ui.components

import android.Manifest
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AddToDrive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PersonOutline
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
import androidx.compose.material.icons.rounded.AddToDrive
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
        icon = Icons.Outlined.AutoAwesome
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
        icon = Icons.Outlined.LibraryAdd
    ),
    ComposerToolOption(
        code = 24,
        title = "Обучение",
        shortTitle = "Обучение",
        subtitle = "Получайте пошаговые инструкции",
        icon = Icons.Outlined.AutoStories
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
    onPickPhotos: () -> Unit,
    onAddQuickMediaUri: (Uri) -> Unit = {},
    onPickFiles: () -> Unit,
    onPickDrive: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onAttachCode: () -> Unit = {},
    onOpenNotebooks: () -> Unit = {},
    onOpenMaps: () -> Unit = {},
    mapsEnabled: Boolean = false,
    personalIntelligenceEnabled: Boolean = true,
    onTogglePersonalIntelligence: (Boolean) -> Unit = {},
    hasProSubscription: Boolean = false,
    isTaskMode: Boolean,
    onSetTaskMode: (Boolean) -> Unit,
    isTemporaryChat: Boolean,
    isGuestMode: Boolean = false,
    selectedToolMode: Int?,
    onSelectToolMode: (Int?) -> Unit,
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
    var showQuickMediaFan by remember { mutableStateOf(false) }
    var quickMediaUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var isLoadingQuickMedia by remember { mutableStateOf(false) }
    val mediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_IMAGES
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var pendingOpenFanAfterPerm by remember { mutableStateOf(false) }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && pendingOpenFanAfterPerm) {
            pendingOpenFanAfterPerm = false
            showQuickMediaFan = true
        } else if (!granted && pendingOpenFanAfterPerm) {
            pendingOpenFanAfterPerm = false
            onPickPhotos()
        }
    }
    LaunchedEffect(showQuickMediaFan) {
        if (showQuickMediaFan) {
            isLoadingQuickMedia = true
            quickMediaUris = withContext(Dispatchers.IO) {
                val list = mutableListOf<Uri>()
                runCatching {
                    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                    } else {
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    }
                    val proj = arrayOf(MediaStore.Images.Media._ID)
                    context.contentResolver.query(
                        collection,
                        proj,
                        null,
                        null,
                        "${MediaStore.Images.Media.DATE_ADDED} DESC"
                    )?.use { cursor ->
                        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                        var count = 0
                        while (cursor.moveToNext() && count < 6) {
                            val id = cursor.getLong(idCol)
                            list.add(ContentUris.withAppendedId(collection, id))
                            count++
                        }
                    }
                }
                list
            }
            isLoadingQuickMedia = false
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
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(attachments, key = { it.id }) { attachment ->
                            AttachmentThumbnail(
                                attachment = attachment,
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
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    onClick = {
                                        NimbusHaptics.tap(context)
                                        showAttachSheet = true
                                    },
                                    onLongClick = {
                                        NimbusHaptics.confirm(context)
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            mediaPermission
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            showQuickMediaFan = true
                                        } else {
                                            pendingOpenFanAfterPerm = true
                                            mediaPermissionLauncher.launch(mediaPermission)
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Прикрепить или выбрать инструмент",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        if (showQuickMediaFan) {
                            Popup(
                                alignment = Alignment.BottomStart,
                                offset = IntOffset(0, -148),
                                onDismissRequest = { showQuickMediaFan = false },
                                properties = PopupProperties(focusable = true)
                            ) {
                                QuickMediaFanPopup(
                                    uris = quickMediaUris,
                                    isLoading = isLoadingQuickMedia,
                                    onSelectUri = { uri ->
                                        NimbusHaptics.confirm(context)
                                        showQuickMediaFan = false
                                        onAddQuickMediaUri(uri)
                                    },
                                    onOpenAllMedia = {
                                        NimbusHaptics.tap(context)
                                        showQuickMediaFan = false
                                        onPickPhotos()
                                    }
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
                        BasicTextField(
                            value = text,
                            onValueChange = onTextChange,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 6,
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
    onPickPhotos: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickFiles: () -> Unit,
    onPickDrive: () -> Unit,
    onOpenNotebooks: () -> Unit = {},
    mapsEnabled: Boolean = false,
    onOpenMaps: () -> Unit = {},
    onAttachCode: () -> Unit = {},
    onSelectTool: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                AttachSquircleTile(
                    icon = Icons.Outlined.AddPhotoAlternate,
                    label = "Фото",
                    onClick = onPickPhotos,
                    modifier = Modifier.width(108.dp).height(104.dp)
                )
            }
            item {
                AttachSquircleTile(
                    icon = Icons.Outlined.PhotoCamera,
                    label = "Открыть\nкамеру",
                    onClick = onTakePhoto,
                    modifier = Modifier.width(108.dp).height(104.dp)
                )
            }
            item {
                AttachSquircleTile(
                    icon = Icons.Rounded.AttachFile,
                    label = "Файлы",
                    onClick = onPickFiles,
                    modifier = Modifier.width(108.dp).height(104.dp)
                )
            }
            item {
                AttachSquircleTile(
                    icon = Icons.Outlined.AddToDrive,
                    label = "Диск",
                    onClick = onPickDrive,
                    modifier = Modifier.width(108.dp).height(104.dp)
                )
            }
            if (mapsEnabled) {
                item {
                    AttachSquircleTile(
                        icon = Icons.Outlined.Map,
                        label = "Карта",
                        onClick = onOpenMaps,
                        modifier = Modifier.width(108.dp).height(104.dp)
                    )
                }
            }
            item {
                AttachSquircleTile(
                    icon = Icons.Rounded.Code,
                    label = "Код",
                    onClick = onAttachCode,
                    modifier = Modifier.width(108.dp).height(104.dp)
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
    val shape = RoundedCornerShape(28.dp)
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
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f))
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Удалить вложение",
                tint = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}


@Composable
private fun QuickMediaFanPopup(
    uris: List<Uri>,
    isLoading: Boolean,
    onSelectUri: (Uri) -> Unit,
    onOpenAllMedia: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
    ) {
        // «Все медиа» pill button above the fan (matches Telegram/MoltenGram video)
        Surface(
            onClick = onOpenAllMedia,
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shadowElevation = 6.dp,
            border = androidx.compose.foundation.BorderStroke(
                width = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Все медиа",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shadowElevation = 10.dp,
            border = androidx.compose.foundation.BorderStroke(
                width = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)
            )
        ) {
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .size(width = 160.dp, height = 84.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                }
            } else if (uris.isEmpty()) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Нет недавних фото",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                // Fanned-out recent photo thumbnails with playful tilt angles
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy((-14).dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    val mid = (uris.size - 1) / 2f
                    uris.forEachIndexed { idx, uri ->
                        val offsetFromMid = idx - mid
                        val tilt = (offsetFromMid * 5.5f).coerceIn(-14f, 14f)
                        val liftDp = (kotlin.math.abs(offsetFromMid) * 4f).dp
                        Surface(
                            onClick = { onSelectUri(uri) },
                            shape = RoundedCornerShape(16.dp),
                            shadowElevation = 6.dp,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .size(66.dp)
                                .offset(y = liftDp)
                                .graphicsLayer { rotationZ = tilt }
                        ) {
                            coil.compose.AsyncImage(
                                model = uri,
                                contentDescription = "Недавнее фото",
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}
