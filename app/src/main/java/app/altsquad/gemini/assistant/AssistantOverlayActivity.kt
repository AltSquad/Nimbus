package app.altsquad.gemini.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.altsquad.gemini.MainActivity
import app.altsquad.gemini.data.LocalChatStore
import app.altsquad.gemini.ui.components.NimbusAttachSheetContent
import app.altsquad.gemini.ui.theme.GeminiTheme
import app.altsquad.gemini.ui.theme.ThemeMode
import app.altsquad.gemini.voice.VoiceInputController
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

object AssistantOverlayHolder {
    @Volatile
    var pendingScreenshot: Bitmap? = null

    @Volatile
    var pendingScreenshotPath: String? = null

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

/**
 * Fallback Activity when launched directly via shortcut/intent.
 * When invoked by holding the power button (Digital Assistant), [GeminiVoiceInteractionSession]
 * renders [AssistantOverlayContent] directly inside its own system window without an Activity transition.
 */
class AssistantOverlayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = runBlocking { LocalChatStore(applicationContext).loadSettings() }

        setContent {
            val context = LocalContext.current
            var pendingMicStart by remember { mutableStateOf(false) }
            val micLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                pendingMicStart = granted
            }

            GeminiTheme(
                themeMode = ThemeMode.fromString(settings.themeMode),
                useDynamicColor = settings.useDynamicColor,
                amoledBlack = settings.amoledBlack
            ) {
                AssistantOverlayContent(
                    showTrigger = 1,
                    voiceLanguage = settings.voiceLanguage,
                    initialPersonalAi = settings.personalIntelligenceEnabled,
                    onRequestMicPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    externalMicGrantPulse = pendingMicStart,
                    onConsumeMicGrantPulse = { pendingMicStart = false },
                    onDismiss = {
                        finish()
                        overridePendingTransition(0, 0)
                    },
                    onLaunchMain = { prompt, toolMode, action, attachScreenshot ->
                        launchMainFromAssistant(context, prompt, toolMode, action, attachScreenshot)
                        finish()
                        overridePendingTransition(0, 0)
                    }
                )
            }
        }
    }
}

internal fun launchMainFromAssistant(
    context: android.content.Context,
    prompt: String?,
    toolMode: Int?,
    action: String?,
    attachScreenshot: Boolean
) {
    if (!attachScreenshot) {
        AssistantOverlayHolder.pendingScreenshot = null
        AssistantOverlayHolder.pendingScreenshotPath = null
    }
    AssistantOverlayHolder.pendingPrompt = prompt?.trim()?.takeIf { it.isNotEmpty() }
    AssistantOverlayHolder.pendingToolMode = toolMode
    AssistantOverlayHolder.pendingAction = action
    val mainIntent = Intent(context, MainActivity::class.java).apply {
        this.action = Intent.ACTION_ASSIST
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_SINGLE_TOP or
            Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(AssistantConstants.EXTRA_START_ASSISTANT, true)
    }
    context.startActivity(mainIntent)
}

@Composable
fun AssistantOverlayContent(
    showTrigger: Int,
    voiceLanguage: String,
    useImePadding: Boolean = true,
    initialPersonalAi: Boolean,
    onRequestMicPermission: (() -> Unit)? = null,
    externalMicGrantPulse: Boolean = false,
    onConsumeMicGrantPulse: () -> Unit = {},
    onDismiss: () -> Unit,
    onLaunchMain: (prompt: String?, toolMode: Int?, action: String?, attachScreenshot: Boolean) -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var inputText by remember(showTrigger) { mutableStateOf("") }
    var selectedToolMode by remember(showTrigger) { mutableStateOf<Int?>(null) }
    var personalAiEnabled by remember(showTrigger) { mutableStateOf(initialPersonalAi) }
    var showAttachSheet by remember(showTrigger) { mutableStateOf(false) }
    var dragOffsetPx by remember(showTrigger) { mutableFloatStateOf(0f) }

    val enterProgress = remember { Animatable(0f) }
    val chipProgress = remember { Animatable(0f) }
    val glowAlpha = remember { Animatable(0f) }

    LaunchedEffect(showTrigger) {
        enterProgress.snapTo(0f)
        chipProgress.snapTo(0f)
        glowAlpha.snapTo(0f)
        launch {
            glowAlpha.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
        }
        launch {
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = 420f
                )
            )
        }
        launch {
            kotlinx.coroutines.delay(55)
            chipProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.84f,
                    stiffness = 380f
                )
            )
        }
    }

    fun dismissSmoothly() {
        scope.launch {
            showAttachSheet = false
            launch { chipProgress.animateTo(0f, tween(130, easing = FastOutLinearInEasing)) }
            launch { glowAlpha.animateTo(0f, tween(170, easing = FastOutLinearInEasing)) }
            enterProgress.animateTo(0f, tween(170, easing = FastOutLinearInEasing))
            onDismiss()
        }
    }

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

    LaunchedEffect(externalMicGrantPulse) {
        if (externalMicGrantPulse) {
            onConsumeMicGrantPulse()
            startVoiceCapture()
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "assistant_edge_glow")
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_pulse"
    )

    val primaryGlow = MaterialTheme.colorScheme.primary
    val secondaryGlow = MaterialTheme.colorScheme.secondary
    val tertiaryGlow = MaterialTheme.colorScheme.tertiary

    val slideOffsetPx = with(density) { 88.dp.toPx() }
    val chipOffsetPx = with(density) { 36.dp.toPx() }
    val dismissThresholdPx = with(density) { 72.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (showAttachSheet) {
                        showAttachSheet = false
                    } else {
                        dismissSmoothly()
                    }
                }
            )
    ) {
        // Subtle dim scrim when + attach sheet is expanded
        AnimatedVisibility(
            visible = showAttachSheet,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(160))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
            )
        }

        // Smooth Monet ambient edge glow (bottom bezel + subtle upper-left edge like 8482.mp4)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = glowAlpha.value }
        ) {
            val w = size.width
            val h = size.height
            val bottomRadius = w * 0.88f * glowPulse
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = 0.34f),
                        secondaryGlow.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h + 16f),
                    radius = bottomRadius
                ),
                radius = bottomRadius,
                center = Offset(w * 0.5f, h + 16f)
            )
            val cornerRadius = w * 0.62f * glowPulse
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tertiaryGlow.copy(alpha = 0.18f),
                        primaryGlow.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.18f, 0f),
                    radius = cornerRadius
                ),
                radius = cornerRadius,
                center = Offset(w * 0.18f, 0f)
            )
        }

        // Inline expanding + attach sheet (morphs smoothly in the same window without a separate modal jump)
        AnimatedVisibility(
            visible = showAttachSheet,
            enter = slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f)
            ) + fadeIn(tween(180)),
            exit = slideOutVertically(
                targetOffsetY = { it / 2 },
                animationSpec = tween(160, easing = FastOutLinearInEasing)
            ) + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 6.dp,
                shadowElevation = 18.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 12.dp, bottom = 10.dp)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f))
                            .clickable { showAttachSheet = false }
                    )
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
                        }
                    )
                }
            }
        }

        // Main floating assistant bar + "Ask about this screen" chip
        AnimatedVisibility(
            visible = !showAttachSheet,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .then(if (useImePadding) Modifier.imePadding() else Modifier)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = enterProgress.value
                        translationY = (1f - p) * slideOffsetPx + dragOffsetPx.coerceAtLeast(0f)
                        alpha = p.coerceIn(0f, 1f)
                        val s = 0.94f + 0.06f * p
                        scaleX = s
                        scaleY = s
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragOffsetPx > dismissThresholdPx) {
                                    dismissSmoothly()
                                } else {
                                    dragOffsetPx = 0f
                                }
                            },
                            onDragCancel = { dragOffsetPx = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtLeast(0f)
                            }
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.Start
            ) {
                // Honest screen-context chip using real VoiceInteractionSession.onHandleScreenshot
                val chipShape = RoundedCornerShape(22.dp)
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val hasShot = AssistantOverlayHolder.pendingScreenshotPath != null ||
                            AssistantOverlayHolder.pendingScreenshot != null
                        if (!hasShot) {
                            Toast.makeText(
                                context,
                                "Снимок экрана недоступен — включите «Снимки экрана» в настройках цифрового помощника Android",
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            val prompt = inputText.trim().takeIf { it.isNotEmpty() }
                            onLaunchMain(prompt, selectedToolMode, null, true)
                        }
                    },
                    shape = chipShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.94f),
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .graphicsLayer {
                            val cp = chipProgress.value
                            translationY = (1f - cp) * chipOffsetPx
                            alpha = cp.coerceIn(0f, 1f)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Screenshot,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Спросить об этом экране",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium,
                                lineHeight = 19.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Bottom floating pill bar
                val pillShape = RoundedCornerShape(32.dp)
                Surface(
                    shape = pillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.96f),
                    shadowElevation = 18.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 7.dp, bottom = 10.dp, start = 10.dp, end = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .width(32.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f))
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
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
                                    contentDescription = "Прикрепить и инструменты",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(25.dp)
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
                                        text = if (isListening) "Слушаю..." else "Спросить Nimbus",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Normal,
                                            fontSize = 18.sp
                                        ),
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
                                    value = inputText,
                                    onValueChange = { inputText = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.titleMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 17.sp
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(
                                        onSend = {
                                            if (inputText.isNotBlank()) {
                                                onLaunchMain(inputText, selectedToolMode, null, false)
                                            }
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            AnimatedContent(
                                targetState = inputText.isNotBlank(),
                                transitionSpec = {
                                    (fadeIn(tween(150)) + scaleIn(initialScale = 0.82f, animationSpec = tween(150)))
                                        .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.82f, animationSpec = tween(120)))
                                },
                                label = "overlay_action_btn"
                            ) { hasText ->
                                if (hasText) {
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
                                                } else if (onRequestMicPermission != null) {
                                                    onRequestMicPermission()
                                                } else {
                                                    onLaunchMain(null, selectedToolMode, null, false)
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
                                                imageVector = Icons.Outlined.Mic,
                                                contentDescription = "Голосовой ввод",
                                                modifier = Modifier.size(22.dp)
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
}
