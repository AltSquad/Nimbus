package app.altsquad.gemini.assistant

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.altsquad.gemini.MainActivity
import app.altsquad.gemini.data.AppSettings
import app.altsquad.gemini.data.LocalChatStore
import app.altsquad.gemini.data.TaskStep
import app.altsquad.gemini.data.CookieVault
import app.altsquad.gemini.network.GeminiWebClient
import app.altsquad.gemini.ui.components.GeminiOfficialSparkle
import app.altsquad.gemini.ui.components.MarkdownRenderer
import app.altsquad.gemini.ui.components.NimbusAttachSheetContent
import app.altsquad.gemini.ui.components.NimbusHaptics
import app.altsquad.gemini.ui.components.ThinkingCard
import app.altsquad.gemini.ui.theme.GeminiTheme
import app.altsquad.gemini.ui.theme.ThemeMode
import app.altsquad.gemini.voice.VoiceInputController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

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

private data class OverlayTurn(
    val id: Long,
    val userPrompt: String,
    val attachedScreen: Boolean,
    val responseText: String = "",
    val thoughts: String = "",
    val taskStatus: String? = null,
    val taskSteps: List<TaskStep> = emptyList(),
    val isStreaming: Boolean = true,
    val errorMessage: String? = null
)

/**
 * Fallback Activity when launched directly via shortcut/intent.
 * When invoked by holding the power button (Digital Assistant), [GeminiVoiceInteractionSession]
 * renders [AssistantOverlayContent] directly inside its own system window without an Activity transition.
 */
class AssistantOverlayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val context = LocalContext.current
            var settings by remember { mutableStateOf(AppSettings()) }
            LaunchedEffect(Unit) {
                val loaded = withContext(Dispatchers.IO) {
                    runCatching { LocalChatStore(applicationContext).loadSettings() }.getOrNull()
                }
                if (loaded != null) settings = loaded
            }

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
                    screenshotVersion = 0,
                    voiceLanguage = settings.voiceLanguage,
                    initialPersonalAi = settings.personalIntelligenceEnabled,
                    onRequestMicPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    externalMicGrantPulse = pendingMicStart,
                    onConsumeMicGrantPulse = { pendingMicStart = false },
                    onDismiss = {
                        finish()
                        @Suppress("DEPRECATION")
                        overridePendingTransition(0, 0)
                    },
                    onLaunchMain = { prompt, toolMode, action, attachScreenshot ->
                        launchMainFromAssistant(context, prompt, toolMode, action, attachScreenshot)
                        finish()
                        @Suppress("DEPRECATION")
                        overridePendingTransition(0, 0)
                    }
                )
            }
        }
    }
}

internal fun launchMainFromAssistant(
    context: Context,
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

private const val AURORA_EDGE_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iProgress;
uniform float iEnergy;
uniform float3 iColorA;
uniform float3 iColorB;
uniform float3 iColorC;

half4 main(float2 fragCoord) {
    float2 res = max(iResolution, float2(1.0, 1.0));
    float2 uv = fragCoord / res;
    float minDim = min(res.x, res.y);

    float dLeft = fragCoord.x / minDim;
    float dRight = (res.x - fragCoord.x) / minDim;
    float dTop = fragCoord.y / minDim;
    float dBottom = (res.y - fragCoord.y) / minDim;

    float2 centered = uv - float2(0.5, 0.5);
    float angle = atan(centered.y, centered.x);
    float speed = 1.0 + iEnergy * 1.15;
    float t = iTime * speed;

    float w1 = 0.5 + 0.5 * sin(angle * 2.0 + t * 1.35 + uv.x * 2.8);
    float w2 = 0.5 + 0.5 * cos(angle * 3.0 - t * 1.05 + uv.y * 2.4);

    float3 col = mix(iColorA, iColorB, smoothstep(0.15, 0.85, w1));
    col = mix(col, iColorC, smoothstep(0.25, 0.90, w2) * 0.58);

    float edgeThin = 0.042 + iEnergy * 0.022;
    float sideGlow = exp(-dLeft / edgeThin) + exp(-dRight / edgeThin);
    float topGlow = exp(-dTop / (edgeThin * 0.85)) * 0.72;

    float bottomReach = 0.24 + iEnergy * 0.09;
    float bottomEdge = exp(-dBottom / bottomReach);
    float bottomBloom = exp(-length(float2((uv.x - 0.5) * 1.25, (1.0 - uv.y) * 2.7)) * (2.6 - iEnergy * 0.5));

    float perimeter = clamp(sideGlow * 0.62 + topGlow * 0.55 + bottomEdge * 0.88 + bottomBloom * 0.72, 0.0, 1.0);

    float ripple = 0.86 + 0.14 * sin(t * 2.6 + uv.x * 7.0 - uv.y * 4.5);
    float intensity = (0.58 + iEnergy * 0.30) * iProgress * ripple;
    float alpha = clamp(perimeter * intensity, 0.0, 0.82);

    return half4(col * alpha, alpha);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AuroraShaderBackdrop(
    progress: Float,
    energy: Float,
    colorA: Color,
    colorB: Color,
    colorC: Color,
    modifier: Modifier = Modifier
) {
    val shader = remember { RuntimeShader(AURORA_EDGE_AGSL) }
    var timeSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var startNanos = -1L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                timeSec = ((frameNanos - startNanos) / 1_000_000_000.0).toFloat() % 1000f
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        if (progress <= 0.005f || size.width <= 0f || size.height <= 0f) return@Canvas
        shader.setFloatUniform("iResolution", size.width, size.height)
        shader.setFloatUniform("iTime", timeSec)
        shader.setFloatUniform("iProgress", progress.coerceIn(0f, 1f))
        shader.setFloatUniform("iEnergy", energy.coerceIn(0f, 1f))
        shader.setFloatUniform("iColorA", colorA.red, colorA.green, colorA.blue)
        shader.setFloatUniform("iColorB", colorB.red, colorB.green, colorB.blue)
        shader.setFloatUniform("iColorC", colorC.red, colorC.green, colorC.blue)
        drawRect(brush = ShaderBrush(shader))
    }
}

@Composable
private fun AuroraFallbackBackdrop(
    progress: Float,
    energy: Float,
    colorA: Color,
    colorB: Color,
    colorC: Color,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "assistant_fallback_aurora")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "aurora_drift"
    )
    Canvas(modifier = modifier.fillMaxSize()) {
        if (progress <= 0.005f) return@Canvas
        val boost = (0.65f + energy * 0.35f) * progress
        val leftX = size.width * (0.20f + 0.16f * drift)
        val rightX = size.width * (0.80f - 0.16f * drift)
        val bottomY = size.height * 0.99f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colorA.copy(alpha = 0.56f * boost), Color.Transparent),
                center = Offset(leftX, bottomY),
                radius = size.width * 0.78f
            ),
            radius = size.width * 0.78f,
            center = Offset(leftX, bottomY)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colorB.copy(alpha = 0.50f * boost), Color.Transparent),
                center = Offset(rightX, bottomY),
                radius = size.width * 0.74f
            ),
            radius = size.width * 0.74f,
            center = Offset(rightX, bottomY)
        )
        val edgeWidth = 22.dp.toPx() * (1f + energy * 0.35f)
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(colorC.copy(alpha = 0.34f * boost), Color.Transparent),
                startX = 0f,
                endX = edgeWidth
            )
        )
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, colorA.copy(alpha = 0.34f * boost)),
                startX = size.width - edgeWidth,
                endX = size.width
            )
        )
    }
}

@Composable
fun AssistantOverlayContent(
    showTrigger: Int,
    screenshotVersion: Int = 0,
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
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val webClient = remember(context) { GeminiWebClient(CookieVault(context.applicationContext)) }

    var inputText by remember(showTrigger) { mutableStateOf("") }
    var selectedToolMode by remember(showTrigger) { mutableStateOf<Int?>(null) }
    var personalAiEnabled by remember(showTrigger) { mutableStateOf(initialPersonalAi) }
    var showAttachSheet by remember(showTrigger) { mutableStateOf(false) }
    var attachScreenToNext by remember(showTrigger) { mutableStateOf(false) }
    var turns by remember(showTrigger) { mutableStateOf<List<OverlayTurn>>(emptyList()) }
    var sessionCid by remember(showTrigger) { mutableStateOf<String?>(null) }
    var sessionRid by remember(showTrigger) { mutableStateOf<String?>(null) }
    var sessionRcid by remember(showTrigger) { mutableStateOf<String?>(null) }
    var activeStreamJob by remember(showTrigger) { mutableStateOf<Job?>(null) }
    var copiedTurnId by remember(showTrigger) { mutableStateOf<Long?>(null) }
    var isDismissing by remember(showTrigger) { mutableStateOf(false) }

    val enterProgress = remember { Animatable(0f) }
    val chipProgress = remember { Animatable(0f) }
    val glowAlpha = remember { Animatable(0f) }
    val dragOffsetPx = remember { Animatable(0f) }

    val hasScreenshot = remember(showTrigger, screenshotVersion) {
        AssistantOverlayHolder.pendingScreenshotPath != null ||
            AssistantOverlayHolder.pendingScreenshot != null
    }

    val isAnyStreaming = turns.any { it.isStreaming }

    DisposableEffect(showTrigger) {
        onDispose {
            activeStreamJob?.cancel()
            activeStreamJob = null
        }
    }

    LaunchedEffect(showTrigger) {
        isDismissing = false
        dragOffsetPx.snapTo(0f)
        enterProgress.snapTo(0f)
        chipProgress.snapTo(0f)
        glowAlpha.snapTo(0f)
        NimbusHaptics.confirm(context)
        launch {
            glowAlpha.animateTo(1f, tween(durationMillis = 320, easing = FastOutSlowInEasing))
        }
        launch {
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.80f,
                    stiffness = 440f
                )
            )
        }
        launch {
            delay(45)
            chipProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = 380f
                )
            )
        }
    }

    fun smoothDismiss() {
        if (isDismissing) return
        isDismissing = true
        activeStreamJob?.cancel()
        activeStreamJob = null
        scope.launch {
            launch { glowAlpha.animateTo(0f, tween(170, easing = FastOutLinearInEasing)) }
            launch { chipProgress.animateTo(0f, tween(140, easing = FastOutLinearInEasing)) }
            enterProgress.animateTo(0f, tween(185, easing = FastOutLinearInEasing))
            onDismiss()
        }
    }

    fun submitInlinePrompt(rawPrompt: String, includeScreenshot: Boolean) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return

        activeStreamJob?.cancel()
        inputText = ""
        showAttachSheet = false
        attachScreenToNext = false
        NimbusHaptics.send(context)

        val turnId = System.currentTimeMillis()
        turns = turns + OverlayTurn(
            id = turnId,
            userPrompt = prompt,
            attachedScreen = includeScreenshot,
            isStreaming = true
        )

        activeStreamJob = scope.launch {
            try {
                val uploadedAttachments = mutableListOf<Pair<String, String>>()
                if (includeScreenshot) {
                    val shotBytes = withContext(Dispatchers.IO) {
                        val path = AssistantOverlayHolder.pendingScreenshotPath
                        val file = path?.let { File(it) }
                        if (file != null && file.exists()) {
                            file.readBytes()
                        } else {
                            AssistantOverlayHolder.pendingScreenshot?.let { bmp ->
                                ByteArrayOutputStream().use { out ->
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                                    out.toByteArray()
                                }
                            }
                        }
                    }
                    if (shotBytes != null && shotBytes.isNotEmpty()) {
                        val uploadRes = withContext(Dispatchers.IO) {
                            webClient.uploadFile(shotBytes, "screen.jpg", "image/jpeg")
                        }
                        uploadRes.fold(
                            onSuccess = { url -> uploadedAttachments += (url to "screen.jpg") },
                            onFailure = { err ->
                                turns = turns.map { t ->
                                    if (t.id == turnId) {
                                        t.copy(
                                            isStreaming = false,
                                            errorMessage = "Не удалось загрузить скриншот: ${err.message ?: "ошибка сети"}"
                                        )
                                    } else t
                                }
                                return@launch
                            }
                        )
                    }
                }

                var receivedText = false
                webClient.streamGenerate(
                    prompt = prompt,
                    cid = sessionCid,
                    rid = sessionRid,
                    rcid = sessionRcid,
                    model = null,
                    uploadedAttachments = uploadedAttachments,
                    isTemporaryChat = false,
                    featureMode = selectedToolMode,
                    personalIntelligenceEnabled = personalAiEnabled
                ).collect { chunk ->
                    if (!chunk.cid.isNullOrBlank()) sessionCid = chunk.cid
                    if (!chunk.rid.isNullOrBlank()) sessionRid = chunk.rid
                    if (!chunk.rcid.isNullOrBlank()) sessionRcid = chunk.rcid

                    if (chunk.text.isNotEmpty()) {
                        if (!receivedText) {
                            receivedText = true
                            NimbusHaptics.tap(context)
                        } else if (!chunk.isComplete) {
                            NimbusHaptics.streamTick(context)
                        }
                    }

                    turns = turns.map { t ->
                        if (t.id == turnId) {
                            t.copy(
                                responseText = chunk.text.ifEmpty { t.responseText },
                                thoughts = chunk.thoughts?.takeIf { it.isNotEmpty() } ?: t.thoughts,
                                taskStatus = chunk.taskStatus ?: t.taskStatus,
                                taskSteps = if (chunk.taskSteps.isNotEmpty()) chunk.taskSteps else t.taskSteps,
                                isStreaming = !chunk.isComplete
                            )
                        } else t
                    }

                    if (chunk.isComplete) {
                        NimbusHaptics.responseComplete(context)
                    }
                }

                turns = turns.map { t ->
                    if (t.id == turnId && t.isStreaming) t.copy(isStreaming = false) else t
                }
            } catch (ce: CancellationException) {
                turns = turns.map { t ->
                    if (t.id == turnId && t.isStreaming) t.copy(isStreaming = false) else t
                }
                throw ce
            } catch (e: Throwable) {
                NimbusHaptics.warning(context)
                turns = turns.map { t ->
                    if (t.id == turnId) {
                        t.copy(
                            isStreaming = false,
                            errorMessage = e.message?.takeIf { it.isNotBlank() }
                                ?: "Не удалось получить ответ. Проверь авторизацию в Nimbus."
                        )
                    } else t
                }
            }
        }
    }

    val voiceController = remember(context) { VoiceInputController(context) }
    val isListening by voiceController.isListening.collectAsState()
    val partialTranscript by voiceController.partialText.collectAsState()
    val rmsLevel by voiceController.rmsLevel.collectAsState()

    fun startOverlayVoice() {
        voiceController.startListening(
            onFinalResult = { spoken ->
                val trimmed = spoken.trim()
                if (trimmed.isNotEmpty()) {
                    submitInlinePrompt(trimmed, attachScreenToNext)
                }
            },
            onError = { err ->
                if (err.isNotBlank()) {
                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                }
            },
            languageTag = voiceLanguage
        )
    }

    DisposableEffect(voiceController) {
        onDispose { voiceController.destroy() }
    }

    LaunchedEffect(externalMicGrantPulse) {
        if (externalMicGrantPulse) {
            onConsumeMicGrantPulse()
            startOverlayVoice()
        }
    }

    val targetEnergy = when {
        isListening -> (0.72f + (rmsLevel / 12f).coerceIn(0f, 0.28f))
        isAnyStreaming -> 0.58f
        turns.isNotEmpty() -> 0.30f
        else -> 0.08f
    }
    val smoothEnergy by animateFloatAsState(
        targetValue = targetEnergy,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 220f),
        label = "aurora_energy"
    )

    val colorPrimary = MaterialTheme.colorScheme.primary
    val colorTertiary = MaterialTheme.colorScheme.tertiary
    val colorSecondary = MaterialTheme.colorScheme.secondary
    val scrimColor = Color.Black.copy(alpha = (if (turns.isNotEmpty()) 0.32f else 0.14f) * glowAlpha.value)
    val dismissThresholdPx = with(density) { 96.dp.toPx() }
    val slideDistancePx = with(density) { 120.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scrimColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (showAttachSheet) {
                    showAttachSheet = false
                } else {
                    smoothDismiss()
                }
            }
    ) {
        // Full-bleed perimeter aurora glow: AGSL RuntimeShader on Android 13+, smooth Canvas fallback below
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AuroraShaderBackdrop(
                progress = glowAlpha.value,
                energy = smoothEnergy,
                colorA = colorPrimary,
                colorB = colorTertiary,
                colorC = colorSecondary
            )
        } else {
            AuroraFallbackBackdrop(
                progress = glowAlpha.value,
                energy = smoothEnergy,
                colorA = colorPrimary,
                colorB = colorTertiary,
                colorC = colorSecondary
            )
        }

        // Bottom-anchored floating assistant stack (response card + quick chips + input pill)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .then(if (useImePadding) Modifier.imePadding() else Modifier)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .graphicsLayer {
                    val p = enterProgress.value
                    translationY = (1f - p) * slideDistancePx + dragOffsetPx.value
                    alpha = p.coerceIn(0f, 1f)
                    val s = 0.94f + 0.06f * p
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (dragOffsetPx.value > dismissThresholdPx) {
                                smoothDismiss()
                            } else {
                                scope.launch {
                                    dragOffsetPx.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = 0.72f,
                                            stiffness = 460f
                                        )
                                    )
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                dragOffsetPx.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = 0.72f,
                                        stiffness = 460f
                                    )
                                )
                            }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            val next = (dragOffsetPx.value + dragAmount).coerceAtLeast(0f)
                            scope.launch { dragOffsetPx.snapTo(next) }
                        }
                    )
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Inline streaming response card directly inside the overlay
            AnimatedVisibility(
                visible = turns.isNotEmpty(),
                enter = expandVertically(
                    expandFrom = Alignment.Bottom,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f)
                ) + fadeIn(tween(220)) + scaleIn(
                    initialScale = 0.96f,
                    transformOrigin = TransformOrigin(0.5f, 1f),
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f)
                ),
                exit = shrinkVertically(
                    shrinkTowards = Alignment.Bottom,
                    animationSpec = tween(180)
                ) + fadeOut(tween(150))
            ) {
                val scrollState = rememberScrollState()
                val lastTurn = turns.lastOrNull()

                LaunchedEffect(lastTurn?.responseText?.length, lastTurn?.thoughts?.length, turns.size) {
                    if (isAnyStreaming) {
                        scrollState.animateScrollTo(scrollState.maxValue)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .border(
                            width = 1.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    colorPrimary.copy(alpha = if (isAnyStreaming) 0.55f else 0.24f),
                                    colorTertiary.copy(alpha = if (isAnyStreaming) 0.48f else 0.16f)
                                )
                            ),
                            shape = RoundedCornerShape(28.dp)
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        // Response card header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GeminiOfficialSparkle(
                                size = 20.dp,
                                isAnimating = isAnyStreaming
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    lastTurn?.isStreaming == true && lastTurn.responseText.isEmpty() -> "Думает..."
                                    isAnyStreaming -> "Отвечает..."
                                    else -> "Nimbus"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )

                            if (isAnyStreaming) {
                                IconButton(
                                    onClick = {
                                        NimbusHaptics.tap(context)
                                        activeStreamJob?.cancel()
                                        activeStreamJob = null
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = "Остановить",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else if (lastTurn != null && lastTurn.responseText.isNotBlank()) {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Nimbus", lastTurn.responseText))
                                        NimbusHaptics.confirm(context)
                                        copiedTurnId = lastTurn.id
                                        scope.launch {
                                            delay(1600)
                                            if (copiedTurnId == lastTurn.id) copiedTurnId = null
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = if (copiedTurnId == lastTurn.id) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                        contentDescription = "Копировать",
                                        tint = if (copiedTurnId == lastTurn.id) colorPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    NimbusHaptics.tap(context)
                                    activeStreamJob?.cancel()
                                    activeStreamJob = null
                                    turns = emptyList()
                                    sessionCid = null
                                    sessionRid = null
                                    sessionRcid = null
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Новый запрос",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Surface(
                                onClick = {
                                    NimbusHaptics.tap(context)
                                    onLaunchMain(null, selectedToolMode, null, false)
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "В чат",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Scrollable inline conversation
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp)
                                .verticalScroll(scrollState),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            turns.forEach { turn ->
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // Compact user prompt pill
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(18.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                if (turn.attachedScreen) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.Screenshot,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                        Text(
                                                            text = "Скриншот экрана",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = turn.userPrompt,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }

                                    // Thinking timeline if present
                                    if (turn.thoughts.isNotBlank() || turn.taskSteps.isNotEmpty()) {
                                        ThinkingCard(
                                            thoughts = turn.thoughts,
                                            isStreaming = turn.isStreaming,
                                            taskSteps = turn.taskSteps,
                                            taskStatus = turn.taskStatus,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    // Markdown answer body
                                    if (turn.responseText.isNotBlank()) {
                                        MarkdownRenderer(
                                            content = turn.responseText,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else if (turn.isStreaming && turn.thoughts.isBlank()) {
                                        Text(
                                            text = if (turn.attachedScreen) "Анализирую экран..." else "Формирую ответ...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    // Inline error state
                                    if (turn.errorMessage != null) {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.errorContainer
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = turn.errorMessage,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Surface(
                                                    onClick = { submitInlinePrompt(turn.userPrompt, turn.attachedScreen) },
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.error
                                                ) {
                                                    Text(
                                                        text = "Повторить",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onError,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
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

            // Quick context chips above input pill
            AnimatedVisibility(
                visible = !showAttachSheet && (hasScreenshot || attachScreenToNext),
                enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut(tween(130)) + slideOutVertically(targetOffsetY = { it / 2 })
            ) {
                Row(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .horizontalScroll(rememberScrollState())
                        .graphicsLayer {
                            val p = chipProgress.value
                            alpha = p.coerceIn(0f, 1f)
                            translationY = (1f - p) * 20f
                        },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = {
                            NimbusHaptics.tap(context)
                            if (inputText.isNotBlank()) {
                                submitInlinePrompt(inputText, includeScreenshot = true)
                            } else {
                                attachScreenToNext = !attachScreenToNext
                            }
                        },
                        shape = CircleShape,
                        color = if (attachScreenToNext) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        tonalElevation = 4.dp,
                        shadowElevation = 6.dp,
                        modifier = Modifier.border(
                            width = 1.dp,
                            color = if (attachScreenToNext) {
                                colorPrimary.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            },
                            shape = CircleShape
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = if (attachScreenToNext) Icons.Rounded.Check else Icons.Outlined.Screenshot,
                                contentDescription = null,
                                tint = if (attachScreenToNext) MaterialTheme.colorScheme.onPrimaryContainer else colorPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (attachScreenToNext) "Экран прикреплён" else "Спросить об этом экране",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                color = if (attachScreenToNext) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (hasScreenshot && turns.isEmpty()) {
                        Surface(
                            onClick = {
                                submitInlinePrompt(
                                    "Кратко объясни, что на этом экране, и выдели главное.",
                                    includeScreenshot = true
                                )
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 4.dp,
                            shadowElevation = 6.dp,
                            modifier = Modifier.border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                shape = CircleShape
                            )
                        ) {
                            Text(
                                text = "Что на экране?",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Expandable attach/tools panel
            AnimatedVisibility(
                visible = showAttachSheet,
                enter = expandVertically(
                    expandFrom = Alignment.Bottom,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f)
                ) + fadeIn(tween(180)),
                exit = shrinkVertically(
                    shrinkTowards = Alignment.Bottom,
                    animationSpec = tween(150)
                ) + fadeOut(tween(130))
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                ) {
                    NimbusAttachSheetContent(
                        selectedToolMode = selectedToolMode,
                        personalIntelligenceEnabled = personalAiEnabled,
                        onTogglePersonalIntelligence = { enabled ->
                            personalAiEnabled = enabled
                            NimbusHaptics.toggle(context, enabled)
                        },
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
                        onSelectTool = { mode ->
                            selectedToolMode = if (selectedToolMode == mode) null else mode
                            NimbusHaptics.tap(context)
                            showAttachSheet = false
                        }
                    )
                }
            }

            // Floating Material 3 Expressive input pill
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 8.dp,
                shadowElevation = 16.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isListening || isAnyStreaming) 1.5.dp else 1.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                colorPrimary.copy(alpha = if (isListening || isAnyStreaming) 0.78f else 0.30f),
                                colorTertiary.copy(alpha = if (isListening || isAnyStreaming) 0.65f else 0.20f)
                            )
                        ),
                        shape = RoundedCornerShape(30.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 7.dp, bottom = 10.dp, start = 10.dp, end = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Subtle drag handle
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f))
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                NimbusHaptics.tap(context)
                                showAttachSheet = !showAttachSheet
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (showAttachSheet) Icons.Rounded.Close else Icons.Rounded.Add,
                                contentDescription = "Инструменты",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (isListening) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OverlayVoiceWaveBars(color = colorPrimary)
                                    Text(
                                        text = partialTranscript.ifBlank { "Слушаю..." },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                BasicTextField(
                                    value = inputText,
                                    onValueChange = { inputText = it },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(colorPrimary),
                                    maxLines = 4,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(
                                        onSend = {
                                            if (inputText.isNotBlank()) {
                                                submitInlinePrompt(inputText, attachScreenToNext)
                                            }
                                        }
                                    ),
                                    decorationBox = { innerTextField ->
                                        if (inputText.isEmpty()) {
                                            Text(
                                                text = if (turns.isEmpty()) "Спросить Nimbus..." else "Уточнить...",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                            )
                                        }
                                        innerTextField()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        AnimatedContent(
                            targetState = inputText.isNotBlank(),
                            transitionSpec = {
                                (scaleIn(spring(dampingRatio = 0.75f, stiffness = 500f)) + fadeIn(tween(120))) togetherWith
                                    (scaleOut(tween(100)) + fadeOut(tween(100)))
                            },
                            label = "overlay_action_btn"
                        ) { hasText ->
                            if (hasText) {
                                Surface(
                                    onClick = { submitInlinePrompt(inputText, attachScreenToNext) },
                                    shape = CircleShape,
                                    color = colorPrimary,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowUpward,
                                            contentDescription = "Отправить",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    onClick = {
                                        NimbusHaptics.tap(context)
                                        if (isListening) {
                                            voiceController.stopListening()
                                        } else {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (granted) {
                                                startOverlayVoice()
                                            } else if (onRequestMicPermission != null) {
                                                onRequestMicPermission()
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "Разреши доступ к микрофону в настройках Nimbus",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    },
                                    shape = CircleShape,
                                    color = if (isListening) colorPrimary else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isListening) Icons.Rounded.Stop else Icons.Outlined.Mic,
                                            contentDescription = if (isListening) "Остановить запись" else "Голосовой ввод",
                                            tint = if (isListening) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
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
    }
}

@Composable
private fun OverlayVoiceWaveBars(color: Color) {
    val infinite = rememberInfiniteTransition(label = "voice_wave")
    val b1 by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(340, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bar1"
    )
    val b2 by infinite.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bar2"
    )
    val b3 by infinite.animateFloat(
        initialValue = 0.40f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bar3"
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(b1, b2, b3).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((6f + 14f * frac).dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}
