package app.altsquad.gemini.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.altsquad.gemini.MainActivity
import app.altsquad.gemini.data.LocalChatStore
import app.altsquad.gemini.ui.components.NimbusAttachSheetContent
import kotlinx.coroutines.runBlocking
import app.altsquad.gemini.ui.theme.GeminiTheme
import app.altsquad.gemini.ui.theme.ThemeMode
import app.altsquad.gemini.voice.VoiceInputController

object AssistantOverlayHolder {
    @Volatile
    var pendingScreenshot: Bitmap? = null

    @Volatile
    var pendingPrompt: String? = null

    @Volatile
    var pendingToolMode: Int? = null

    @Volatile
    var pendingAction: String? = null

    fun clearPendingLaunch() {
        pendingPrompt = null
        pendingToolMode = null
        pendingAction = null
    }
}

class AssistantOverlayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = runBlocking { LocalChatStore(applicationContext).loadSettings() }

        setContent {
            GeminiTheme(
                themeMode = ThemeMode.fromString(settings.themeMode),
                useDynamicColor = settings.useDynamicColor,
                amoledBlack = settings.amoledBlack
            ) {
                AssistantOverlayScreen(
                    voiceLanguage = settings.voiceLanguage,
                    initialPersonalAi = settings.personalIntelligenceEnabled,
                    onDismiss = { finishAndRemoveTaskCompat() },
                    onLaunchMain = { prompt, toolMode, action, attachScreenshot ->
                        if (!attachScreenshot) {
                            AssistantOverlayHolder.pendingScreenshot = null
                        }
                        AssistantOverlayHolder.pendingPrompt = prompt?.trim()?.takeIf { it.isNotEmpty() }
                        AssistantOverlayHolder.pendingToolMode = toolMode
                        AssistantOverlayHolder.pendingAction = action
                        val mainIntent = Intent(this, MainActivity::class.java).apply {
                            this.action = Intent.ACTION_ASSIST
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(AssistantConstants.EXTRA_START_ASSISTANT, true)
                        }
                        startActivity(mainIntent)
                        finishAndRemoveTaskCompat()
                    }
                )
            }
        }
    }

    private fun finishAndRemoveTaskCompat() {
        finish()
        overridePendingTransition(0, 0)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssistantOverlayScreen(
    voiceLanguage: String,
    initialPersonalAi: Boolean,
    onDismiss: () -> Unit,
    onLaunchMain: (prompt: String?, toolMode: Int?, action: String?, attachScreenshot: Boolean) -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var inputText by remember { mutableStateOf("") }
    var selectedToolMode by remember { mutableStateOf<Int?>(null) }
    var personalAiEnabled by remember { mutableStateOf(initialPersonalAi) }
    var showAttachSheet by remember { mutableStateOf(false) }

    val voiceController = remember(context) { VoiceInputController(context) }
    val isListening by voiceController.isListening.collectAsState()
    val partialText by voiceController.partialText.collectAsState()

    DisposableEffect(voiceController) {
        onDispose { voiceController.destroy() }
    }

    LaunchedEffect(partialText) {
        if (partialText.isNotBlank()) {
            inputText = partialText
        }
    }

    val startVoiceCapture: () -> Unit = {
        voiceController.startListening(
            onFinalResult = { spoken ->
                val trimmed = spoken.trim()
                if (trimmed.isNotEmpty()) {
                    inputText = trimmed
                    onLaunchMain(trimmed, selectedToolMode, null, false)
                }
            },
            onError = { _ -> },
            languageTag = voiceLanguage
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceCapture()
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "assistant_monet_glow")
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_pulse"
    )

    val primaryGlow = MaterialTheme.colorScheme.primary
    val secondaryGlow = MaterialTheme.colorScheme.secondary
    val tertiaryGlow = MaterialTheme.colorScheme.tertiary

    if (showAttachSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 6.dp)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f))
                )
            }
        ) {
            NimbusAttachSheetContent(
                selectedToolMode = selectedToolMode,
                personalIntelligenceEnabled = personalAiEnabled,
                onTogglePersonalIntelligence = { personalAiEnabled = it },
                onPickPhotos = {
                    showAttachSheet = false
                    onLaunchMain(inputText, selectedToolMode, "pick_photos", false)
                },
                onTakePhoto = {
                    showAttachSheet = false
                    onLaunchMain(inputText, selectedToolMode, "take_photo", false)
                },
                onPickFiles = {
                    showAttachSheet = false
                    onLaunchMain(inputText, selectedToolMode, "pick_files", false)
                },
                onPickDrive = {
                    showAttachSheet = false
                    onLaunchMain(inputText, selectedToolMode, "pick_drive", false)
                },
                onOpenNotebooks = {
                    showAttachSheet = false
                    onLaunchMain(inputText, selectedToolMode, "open_notebooks", false)
                },
                onOpenMaps = {
                    showAttachSheet = false
                    onLaunchMain(inputText, selectedToolMode, "open_maps", false)
                },
                onAttachCode = {
                    showAttachSheet = false
                    onLaunchMain(inputText, selectedToolMode, "attach_code", false)
                },
                onSelectTool = { code ->
                    selectedToolMode = if (selectedToolMode == code) null else code
                    showAttachSheet = false
                }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        // Bottom Monet radial glow matching official Android Digital Assistant overlay
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .align(Alignment.BottomCenter)
        ) {
            val w = size.width
            val h = size.height
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.28f),
                        Color.Black.copy(alpha = 0.56f)
                    )
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = 0.34f),
                        secondaryGlow.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.32f, h * 0.96f),
                    radius = w * 0.65f * glowPulse
                ),
                radius = w * 0.65f * glowPulse,
                center = Offset(w * 0.32f, h * 0.96f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tertiaryGlow.copy(alpha = 0.28f),
                        primaryGlow.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.74f, h * 0.98f),
                    radius = w * 0.58f * glowPulse
                ),
                radius = w * 0.58f * glowPulse,
                center = Offset(w * 0.74f, h * 0.98f)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.Start
        ) {
            // Left-aligned floating Screen Share / Ask about screen pill (1-to-1 with 8471.png)
            Surface(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onLaunchMain(
                        inputText.ifBlank { "Посмотри на мой экран и помоги разобраться" },
                        selectedToolMode,
                        "share_screen",
                        true
                    )
                },
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ScreenShare,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Поделиться экраном в\nLive-чате",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Normal,
                            lineHeight = 19.sp
                        ),
                        maxLines = 2
                    )
                }
            }

            // Bottom floating Assistant pill bar (1-to-1 with 8471.png)
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                ),
                shadowElevation = 10.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(30.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showAttachSheet = true
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Прикрепить или выбрать инструмент",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = if (isListening) "Слушаю..." else "Спросить\nNimbus",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 18.sp,
                                        lineHeight = 22.sp,
                                        fontWeight = FontWeight.Normal
                                    ),
                                    color = if (isListening) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                textStyle = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Send
                                ),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (inputText.isNotBlank()) {
                                            onLaunchMain(inputText, selectedToolMode, null, false)
                                        }
                                    }
                                ),
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (inputText.isNotBlank()) {
                            Surface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onLaunchMain(inputText, selectedToolMode, null, false)
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = "Отправить",
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        } else {
                            // Circular tonal Microphone button (1-to-1 with 8471.png)
                            Surface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (isListening) {
                                        voiceController.stopListening()
                                    } else {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            startVoiceCapture()
                                        } else {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                shape = CircleShape,
                                color = if (isListening) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                contentColor = if (isListening) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = "Голосовой ввод",
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        // Live waveform icon (4 vertical rounded bars matching 8471.png)
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onLaunchMain(null, selectedToolMode, "live_voice", false)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            LiveWaveformGlyph(
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveWaveformGlyph(color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        val heights = listOf(8.dp, 18.dp, 13.dp, 7.dp)
        heights.forEach { barHeight ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(barHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(color)
            )
        }
    }
}
