package app.altsquad.gemini.assistant

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.Spring
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.altsquad.gemini.MainActivity
import app.altsquad.gemini.data.AppSettings
import app.altsquad.gemini.data.ApiKeyPoolStore
import app.altsquad.gemini.data.ApiProvider
import app.altsquad.gemini.data.CookieVault
import app.altsquad.gemini.data.LocalChatStore
import app.altsquad.gemini.data.TaskStep
import app.altsquad.gemini.network.GeminiDecisionClient
import app.altsquad.gemini.network.GeminiLiveClient
import app.altsquad.gemini.network.GeminiWebClient
import app.altsquad.gemini.network.LiveConnectionState
import app.altsquad.gemini.network.LiveToolCallResult
import app.altsquad.gemini.ui.components.GeminiOfficialSparkle
import app.altsquad.gemini.ui.components.MarkdownRenderer
import app.altsquad.gemini.ui.components.NimbusAttachSheetContent
import app.altsquad.gemini.ui.components.NimbusHaptics
import app.altsquad.gemini.ui.components.QuickMediaEntry
import app.altsquad.gemini.ui.components.QuickMediaHoldRowOverlay
import app.altsquad.gemini.ui.components.ThinkingCard
import app.altsquad.gemini.ui.components.loadRecentQuickMedia
import app.altsquad.gemini.ui.theme.GeminiTheme
import app.altsquad.gemini.ui.theme.ThemeMode
import app.altsquad.gemini.ui.components.Hero3DBadge
import app.altsquad.gemini.voice.LocalTtsController
import app.altsquad.gemini.shizuku.ShizukuBridge
import app.altsquad.gemini.voice.VoiceInputController
import coil.compose.AsyncImage
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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

    @Volatile
    var pendingConversationCid: String? = null

    @Volatile
    var pendingConversationTitle: String? = null

    @Volatile
    var pendingAutoStartLive: Boolean = false

    @Volatile
    var isLiveSessionOpen: Boolean = false

    fun clearPendingLaunch() {
        pendingPrompt = null
        pendingToolMode = null
        pendingAction = null
        pendingConversationCid = null
        pendingConversationTitle = null
    }
}

private data class OverlayTurn(
    val id: Long,
    val userPrompt: String,
    val attachedScreen: Boolean,
    val attachedMediaCount: Int = 0,
    val responseText: String = "",
    val thoughts: String = "",
    val taskStatus: String? = null,
    val taskSteps: List<TaskStep> = emptyList(),
    val isStreaming: Boolean = true,
    val errorMessage: String? = null
)

private val EmphasizedDecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val EmphasizedAccelerateEasing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

class AssistantOverlayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        @Suppress("DEPRECATION")
        window.clearFlags(
            android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION or
                android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
        )
        window.decorView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }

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

            var mediaReloadToken by remember { mutableStateOf(0) }
            val mediaPermLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { result ->
                if (result.values.any { it }) {
                    mediaReloadToken += 1
                }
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
                    ttsVoiceName = settings.ttsVoiceName,
                    liveVoiceName = settings.liveVoiceName,
                    initialPersonalAi = settings.personalIntelligenceEnabled,
                    initialShizukuAi = settings.shizukuAiEnabled,
                    mapsEnabled = settings.mapsEnabled,
                    onRequestMicPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    onRequestMediaPermission = {
                        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
                        } else {
                            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                        mediaPermLauncher.launch(perms)
                    },
                    mediaReloadToken = mediaReloadToken,
                    externalMicGrantPulse = pendingMicStart,
                    onConsumeMicGrantPulse = { pendingMicStart = false },
                    onDismiss = {
                        finish()
                        @Suppress("DEPRECATION")
                        overridePendingTransition(0, 0)
                    },
                    onLaunchMain = { prompt, toolMode, action, attachScreenshot, cid, title ->
                        launchMainFromAssistant(
                            context = context,
                            prompt = prompt,
                            toolMode = toolMode,
                            action = action,
                            attachScreenshot = attachScreenshot,
                            conversationCid = cid,
                            conversationTitle = title
                        )
                        finish()
                        @Suppress("DEPRECATION")
                        overridePendingTransition(0, 0)
                    }
                )
            }
        }
    }
}

internal fun buildMainAssistantIntent(
    context: Context,
    prompt: String?,
    toolMode: Int?,
    action: String?,
    attachScreenshot: Boolean,
    conversationCid: String? = null,
    conversationTitle: String? = null
): Intent {
    if (!attachScreenshot) {
        AssistantOverlayHolder.pendingScreenshot = null
        AssistantOverlayHolder.pendingScreenshotPath = null
    }
    AssistantOverlayHolder.pendingPrompt = prompt?.trim()?.takeIf { it.isNotEmpty() }
    AssistantOverlayHolder.pendingToolMode = toolMode
    AssistantOverlayHolder.pendingAction = action
    AssistantOverlayHolder.pendingConversationCid = conversationCid?.trim()?.takeIf { it.isNotEmpty() }
    AssistantOverlayHolder.pendingConversationTitle = conversationTitle?.trim()?.takeIf { it.isNotEmpty() }
    return Intent(context, MainActivity::class.java).apply {
        this.action = Intent.ACTION_ASSIST
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_SINGLE_TOP or
            Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(AssistantConstants.EXTRA_START_ASSISTANT, true)
    }
}

internal fun launchMainFromAssistant(
    context: Context,
    prompt: String?,
    toolMode: Int?,
    action: String?,
    attachScreenshot: Boolean,
    conversationCid: String? = null,
    conversationTitle: String? = null
) {
    val mainIntent = buildMainAssistantIntent(
        context = context,
        prompt = prompt,
        toolMode = toolMode,
        action = action,
        attachScreenshot = attachScreenshot,
        conversationCid = conversationCid,
        conversationTitle = conversationTitle
    )
    runCatching { context.startActivity(mainIntent) }
}

/**
 * Entrance-only & voice-active subtle edge + bottom pill halo (matches 8625.mp4):
 * sweeps cleanly on reveal (0..270ms) and decays to 0% over ~680ms so idle screen stays completely clean.
 */
private const val ENTRANCE_AURORA_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iSweep;
uniform float iBottomHalo;
uniform float iRipple;
uniform float3 iColorA;
uniform float3 iColorB;
uniform float3 iColorC;

float hash21(float2 p) {
    p = fract(p * float2(127.1, 311.7));
    p += dot(p, p + 34.5);
    return fract(p.x * p.y);
}

half4 main(float2 fragCoord) {
    float2 res = max(iResolution, float2(1.0, 1.0));
    float2 uv = fragCoord / res;
    float minDim = min(res.x, res.y);
    float aspect = res.x / res.y;

    float dLeft = fragCoord.x / minDim;
    float dRight = (res.x - fragCoord.x) / minDim;
    float dTop = fragCoord.y / minDim;
    float dBottom = (res.y - fragCoord.y) / minDim;

    // Warm/pastel Monet gradient cycling smoothly around the perimeter
    float2 centered = uv - float2(0.5, 0.5);
    float angle = atan(centered.y, centered.x);
    float t = iTime * 1.85;

    float w1 = 0.5 + 0.5 * sin(angle * 2.0 + t + uv.x * 2.8);
    float w2 = 0.5 + 0.5 * cos(angle * 3.0 - t * 1.1 + uv.y * 2.4);
    float3 col = mix(iColorA, iColorB, smoothstep(0.10, 0.90, w1));
    col = mix(col, iColorC, smoothstep(0.18, 0.88, w2) * 0.45);
    // Lift perimeter tint slightly toward luminous pastel like 8651.mp4
    float3 luminousCol = mix(col, float3(1.0, 0.95, 0.92), 0.34);

    // Crisp 4-edge Monet aurora border sweep on entrance
    float sideGlow = (exp(-dLeft / 0.028) + exp(-dRight / 0.028)) * 0.92;
    float topGlow = exp(-dTop / 0.055) * 0.62;
    float bottomEdge = exp(-dBottom / 0.115) * 0.72;
    float perimeter = clamp(sideGlow + topGlow + bottomEdge * 0.70, 0.0, 1.0) * iSweep;

    // Soft localized bottom glow behind pill
    float2 pillOrigin = float2(0.5, 0.955);
    float2 delta = float2((uv.x - pillOrigin.x) * aspect, uv.y - pillOrigin.y);
    float distFromPill = length(delta);
    float bottomBloom = exp(-distFromPill * 3.6) * 0.78 * iBottomHalo;

    // Exact 8651.mp4 fine micro-dot radial expanding ripple (~6px pinpoint grid!)
    float cellSize = max(5.5, minDim * 0.0062);
    float2 cellId = floor(fragCoord / cellSize);
    float2 cellUv = fract(fragCoord / cellSize) - 0.5;
    float dotShape = smoothstep(0.29, 0.10, length(cellUv));

    float r = clamp(iRipple, 0.0, 1.0);
    float waveRadius = 0.04 + r * 0.62;
    float ringBand = exp(-pow((distFromPill - waveRadius) / 0.115, 2.0));
    float innerTrail = smoothstep(waveRadius + 0.04, max(0.0, waveRadius - 0.22), distFromPill) * (1.0 - r * 0.85) * 0.65;
    float rippleFade = smoothstep(0.0, 0.12, r) * (1.0 - smoothstep(0.58, 1.0, r));

    float rnd = hash21(cellId);
    float shimmer = 0.42 + 0.58 * (0.5 + 0.5 * sin(distFromPill * 28.0 - iTime * 9.0 + rnd * 6.28318));
    float microDots = dotShape * shimmer * clamp(ringBand + innerTrail, 0.0, 1.0) * rippleFade;

    float3 finalCol = mix(luminousCol, float3(1.0, 0.98, 0.96), clamp(microDots * 0.82, 0.0, 0.85));
    float alpha = clamp(perimeter * 0.72 + bottomBloom * 0.68 + microDots * 0.88, 0.0, 0.92);
    return half4(half3(finalCol * alpha), half(alpha));
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun EntranceAuroraShader(
    sweepAlpha: Float,
    bottomHaloAlpha: Float,
    rippleProgress: Float,
    colorA: Color,
    colorB: Color,
    colorC: Color,
    modifier: Modifier = Modifier
) {
    val activeRipple = rippleProgress > 0.004f && rippleProgress < 0.996f
    if (sweepAlpha <= 0.004f && bottomHaloAlpha <= 0.004f && !activeRipple) return
    val shader = remember { runCatching { RuntimeShader(ENTRANCE_AURORA_AGSL) }.getOrNull() }
    if (shader == null) {
        EntranceAuroraFallback(
            sweepAlpha = sweepAlpha,
            bottomHaloAlpha = bottomHaloAlpha,
            rippleProgress = rippleProgress,
            colorA = colorA,
            colorB = colorB,
            modifier = modifier
        )
        return
    }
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
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        runCatching {
            shader.setFloatUniform("iResolution", size.width, size.height)
            shader.setFloatUniform("iTime", timeSec)
            shader.setFloatUniform("iSweep", sweepAlpha.coerceIn(0f, 1f))
            shader.setFloatUniform("iBottomHalo", bottomHaloAlpha.coerceIn(0f, 1f))
            shader.setFloatUniform("iRipple", rippleProgress.coerceIn(0f, 1f))
            shader.setFloatUniform("iColorA", colorA.red, colorA.green, colorA.blue)
            shader.setFloatUniform("iColorB", colorB.red, colorB.green, colorB.blue)
            shader.setFloatUniform("iColorC", colorC.red, colorC.green, colorC.blue)
            drawRect(brush = ShaderBrush(shader))
        }
    }
}

@Composable
private fun EntranceAuroraFallback(
    sweepAlpha: Float,
    bottomHaloAlpha: Float,
    rippleProgress: Float,
    colorA: Color,
    colorB: Color,
    modifier: Modifier = Modifier
) {
    val activeRipple = rippleProgress > 0.004f && rippleProgress < 0.996f
    if (sweepAlpha <= 0.004f && bottomHaloAlpha <= 0.004f && !activeRipple) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val origin = Offset(size.width * 0.5f, size.height * 0.955f)
        if (bottomHaloAlpha > 0.004f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colorA.copy(alpha = 0.48f * bottomHaloAlpha),
                        colorB.copy(alpha = 0.22f * bottomHaloAlpha),
                        Color.Transparent
                    ),
                    center = origin,
                    radius = size.width * 0.72f
                ),
                radius = size.width * 0.72f,
                center = origin
            )
        }
        if (sweepAlpha > 0.004f) {
            val edgeW = 14.dp.toPx()
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(colorA.copy(alpha = 0.44f * sweepAlpha), Color.Transparent),
                    startX = 0f,
                    endX = edgeW
                )
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, colorB.copy(alpha = 0.44f * sweepAlpha)),
                    startX = size.width - edgeW,
                    endX = size.width
                )
            )
        }
        if (activeRipple) {
            val r = rippleProgress.coerceIn(0f, 1f)
            val fade = (if (r < 0.15f) r / 0.15f else 1f - ((r - 0.55f).coerceAtLeast(0f) / 0.45f)).coerceIn(0f, 1f)
            val waveR = size.minDimension * (0.08f + r * 0.78f)
            val bandW = size.minDimension * 0.15f
            val stepPx = 5.5.dp.toPx()
            val dotR = 0.9.dp.toPx()
            val minY = (origin.y - waveR - bandW).coerceAtLeast(size.height * 0.55f)
            var y = minY
            while (y < size.height) {
                var x = 0f
                while (x < size.width) {
                    val dist = kotlin.math.hypot((x - origin.x).toDouble(), (y - origin.y).toDouble()).toFloat()
                    val diff = kotlin.math.abs(dist - waveR)
                    if (diff < bandW) {
                        val a = ((1f - diff / bandW) * fade * 0.75f).coerceIn(0f, 0.8f)
                        if (a > 0.05f) {
                            drawCircle(color = Color.White.copy(alpha = a), radius = dotR, center = Offset(x, y))
                        }
                    }
                    x += stepPx
                }
                y += stepPx
            }
        }
    }
}

/**
 * Draws the reference Gemini dark core + soft inward-feathered Monet tonal sheen (zero hard stroke border).
 */
private fun Modifier.geminiSoftContainer(
    coreColor: Color,
    sheenColor: Color,
    cornerRadiusDp: Float
): Modifier = this.drawBehind {
    val r = cornerRadiusDp.dp.toPx()
    drawRoundRect(
        color = coreColor,
        cornerRadius = CornerRadius(r, r)
    )
    // Soft inward-feathered bottom-to-top tonal sheen matching 8625.mp4
    drawRoundRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to sheenColor.copy(alpha = 0.14f),
                0.35f to Color.Transparent,
                0.72f to sheenColor.copy(alpha = 0.12f),
                1.0f to sheenColor.copy(alpha = 0.30f)
            )
        ),
        cornerRadius = CornerRadius(r, r)
    )
}


private suspend fun uploadOverlayAttachments(
    context: Context,
    webClient: GeminiWebClient,
    includeScreenshot: Boolean,
    mediaUrisSnapshot: List<Uri>
): Result<List<Pair<String, String>>> {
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
            val url = uploadRes.getOrElse { err ->
                return Result.failure(
                    IllegalStateException("Не удалось загрузить скриншот: ${err.message ?: "ошибка сети"}", err)
                )
            }
            uploadedAttachments += (url to "screen.jpg")
        }
    }

    for (uri in mediaUrisSnapshot) {
        val payload = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@runCatching null
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                var name = "media_${System.currentTimeMillis()}.jpg"
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    }
                }
                Triple(bytes, name, mime)
            }.getOrNull()
        }
        if (payload != null) {
            val (bytes, name, mime) = payload
            val res = withContext(Dispatchers.IO) { webClient.uploadFile(bytes, name, mime) }
            res.onSuccess { url -> uploadedAttachments += (url to name) }
        }
    }

    return Result.success(uploadedAttachments)
}

private fun hasAnyOverlayMediaPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
}

@Composable
fun AssistantOverlayContent(
    showTrigger: Int,
    screenshotVersion: Int = 0,
    voiceLanguage: String,
    ttsVoiceName: String = "",
    liveVoiceName: String = GeminiLiveClient.DEFAULT_VOICE,
    initialPersonalAi: Boolean,
    initialShizukuAi: Boolean = false,
    mapsEnabled: Boolean = false,
    applyImePadding: Boolean = true,
    onMinimizedTouchBoundsChanged: (android.graphics.Rect?) -> Unit = {},
    onRequestMicPermission: (() -> Unit)? = null,
    onRequestMediaPermission: (() -> Unit)? = null,
    mediaReloadToken: Int = 0,
    externalMicGrantPulse: Boolean = false,
    onConsumeMicGrantPulse: () -> Unit = {},
    onDismiss: () -> Unit,
    onLaunchMain: (
        prompt: String?,
        toolMode: Int?,
        action: String?,
        attachScreenshot: Boolean,
        conversationCid: String?,
        conversationTitle: String?
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val cookieVault = remember(context) { CookieVault(context.applicationContext) }
    val webClient = remember(context) { GeminiWebClient(cookieVault) }
    val liveClient = remember(context) {
        GeminiLiveClient(context.applicationContext) { cookieVault.getActiveAccountId() }
    }
    val decisionClient = remember(context) {
        GeminiDecisionClient(context.applicationContext) { cookieVault.getActiveAccountId() }
    }
    var hideOverlayForCapture by remember { mutableStateOf(false) }
    var isLiveDiveActive by remember(showTrigger) { mutableStateOf(false) }
    DisposableEffect(liveClient) {
        onDispose { liveClient.release() }
    }
    LaunchedEffect(webClient, showTrigger) {
        withContext(Dispatchers.IO) {
            runCatching { webClient.initSession(allowGuest = true) }
            if (!webClient.isGuestSession.value) {
                runCatching { webClient.discoverModels() }
            }
        }
    }

    var inputText by remember(showTrigger) { mutableStateOf("") }
    var selectedToolMode by remember(showTrigger) { mutableStateOf<Int?>(null) }
    var personalAiEnabled by remember(showTrigger) { mutableStateOf(initialPersonalAi) }
    var shizukuAiEnabled by remember(showTrigger) { mutableStateOf(initialShizukuAi) }
    val shizukuBridge = remember(context) { ShizukuBridge(context.applicationContext) }
    DisposableEffect(shizukuBridge) {
        shizukuBridge.attach()
        onDispose { shizukuBridge.detach() }
    }
    val diveEngine = remember(context, shizukuBridge, decisionClient) {
        ShizukuDiveEngine(
            context = context.applicationContext,
            shizukuBridge = shizukuBridge,
            decisionClient = decisionClient,
            apiKeyProvider = { ApiKeyPoolStore.pickBestKey(context.applicationContext, ApiProvider.GEMINI, fallbackKey = cookieVault.getLiveApiKey()).orEmpty() },
            onHideOverlayForCapture = { hidden ->
                withContext(Dispatchers.Main) {
                    hideOverlayForCapture = hidden
                }
            },
            conversationContextProvider = {
                liveClient.transcript.value.takeLast(6).joinToString("\n") { item ->
                    val role = if (item.isUser) "Пользователь" else "Ассистент"
                    "$role: ${item.text}"
                }
            },
            activeUserGoalProvider = { liveClient.currentUserGoal }
        )
    }
    fun startLiveDiveAgent(): Boolean {
        return runCatching {
            val key = ApiKeyPoolStore.pickBestKey(context.applicationContext, ApiProvider.GEMINI, fallbackKey = cookieVault.getLiveApiKey())?.trim().orEmpty()
            if (key.isEmpty()) return false
            isLiveDiveActive = true
            liveClient.connect(
                apiKey = key,
                voiceName = liveVoiceName.ifBlank { GeminiLiveClient.DEFAULT_VOICE },
                systemInstruction = GeminiLiveClient.buildDiveShizukuSystemInstruction(),
                tools = GeminiLiveClient.buildDiveShizukuTools(),
                onToolCall = { name, args ->
                    val outcome = diveEngine.executeToolCall(name, args)
                    LiveToolCallResult(
                        response = outcome.toolResponse,
                        imageFrameJpeg = outcome.somFrameToStream
                    )
                },
                screenFrameProvider = {
                    val a11y = NimbusAccessibilityService.instance
                        ?: run {
                            NimbusAccessibilityService.ensureEnabledViaShizuku(shizukuBridge)
                            NimbusAccessibilityService.instance
                        }
                    val liveNodes = a11y?.getActiveUiNodes(maxItems = 35).orEmpty()
                    if (liveNodes.isNotEmpty()) diveEngine.updateCachedNodes(liveNodes)
                    shizukuBridge.captureFastScreenJpeg(
                        maxWidth = 480,
                        quality = 52,
                        overlayNodes = liveNodes
                    )
                }
            )
            true
        }.onFailure { err ->
            isLiveDiveActive = false
            runCatching {
                Toast.makeText(
                    context.applicationContext,
                    "Ошибка запуска Live: ${err.message ?: err.javaClass.simpleName}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.getOrDefault(false)
    }
    var showAttachSheet by remember(showTrigger) { mutableStateOf(false) }
    var attachScreenToNext by remember(showTrigger) { mutableStateOf(false) }
    var attachedMediaUris by remember(showTrigger) { mutableStateOf<List<Uri>>(emptyList()) }
    var turns by remember(showTrigger) { mutableStateOf<List<OverlayTurn>>(emptyList()) }
    var sessionCid by remember(showTrigger) { mutableStateOf<String?>(null) }
    var sessionRid by remember(showTrigger) { mutableStateOf<String?>(null) }
    var sessionRcid by remember(showTrigger) { mutableStateOf<String?>(null) }
    var activeStreamJob by remember(showTrigger) { mutableStateOf<Job?>(null) }
    var copiedTurnId by remember(showTrigger) { mutableStateOf<Long?>(null) }
    var isDismissing by remember(showTrigger) { mutableStateOf(false) }
    var isMinimizedToStar by remember(showTrigger) { mutableStateOf(false) }
    var speakNextReply by remember(showTrigger) { mutableStateOf(false) }
    var starOffsetX by remember { mutableFloatStateOf(0f) }
    var starOffsetY by remember { mutableFloatStateOf(0f) }
    val ttsController = remember(context) { LocalTtsController(context) }
    val isSpeaking by ttsController.isSpeaking.collectAsState()
    DisposableEffect(ttsController) {
        onDispose {
            AiCursorController.hide()
            onMinimizedTouchBoundsChanged(null)
            ttsController.destroy()
        }
    }
    LaunchedEffect(isMinimizedToStar) {
        if (!isMinimizedToStar) {
            onMinimizedTouchBoundsChanged(null)
        }
    }

    // Quick media hold-drag gesture state (reused from GeminiComposer)
    var isHoldingQuickMedia by remember(showTrigger) { mutableStateOf(false) }
    var hoveredMediaIndex by remember(showTrigger) { mutableStateOf<Int?>(null) }
    var isHoveringAllMedia by remember(showTrigger) { mutableStateOf(false) }
    var quickMediaItems by remember(showTrigger) { mutableStateOf<List<QuickMediaEntry>>(emptyList()) }

    LaunchedEffect(showTrigger, mediaReloadToken, isHoldingQuickMedia) {
        if (hasAnyOverlayMediaPermission(context)) {
            val loaded = withContext(Dispatchers.IO) { loadRecentQuickMedia(context, limit = 5) }
            quickMediaItems = loaded
        }
    }

    // Entrance, sweep glow, and drag-morph animatables
    val enterProgress = remember { Animatable(0f) }
    val chipProgress = remember { Animatable(0f) }
    val entranceSweepAlpha = remember { Animatable(0f) }
    val entranceBottomHalo = remember { Animatable(0f) }
    val entranceRipple = remember { Animatable(0f) }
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

    // Exact 8625.mp4 entrance choreography: 0..270ms EmphasizedDecelerate pill + sweep, +100ms chip stagger, 680ms glow decay to 0%
    LaunchedEffect(showTrigger) {
        AiCursorController.hide()
        isDismissing = false
        dragOffsetPx.snapTo(0f)
        enterProgress.snapTo(0f)
        chipProgress.snapTo(0f)
        entranceSweepAlpha.snapTo(0f)
        entranceBottomHalo.snapTo(0f)
        entranceRipple.snapTo(0f)
        NimbusHaptics.confirm(context)

        launch {
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = EmphasizedDecelerateEasing)
            )
        }
        launch {
            delay(100)
            chipProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 170, easing = EmphasizedDecelerateEasing)
            )
        }
        launch {
            entranceSweepAlpha.animateTo(1f, tween(durationMillis = 280, easing = EmphasizedDecelerateEasing))
            delay(150)
            entranceSweepAlpha.animateTo(0f, tween(durationMillis = 760, easing = FastOutSlowInEasing))
        }
        launch {
            entranceBottomHalo.animateTo(1f, tween(durationMillis = 280, easing = EmphasizedDecelerateEasing))
            delay(160)
            entranceBottomHalo.animateTo(0f, tween(durationMillis = 780, easing = FastOutSlowInEasing))
        }
        launch {
            entranceRipple.animateTo(1f, tween(durationMillis = 980, easing = FastOutSlowInEasing))
        }
        if (AssistantOverlayHolder.pendingAutoStartLive) {
            AssistantOverlayHolder.pendingAutoStartLive = false
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                isMinimizedToStar = true
                if (!startLiveDiveAgent()) {
                    isMinimizedToStar = false
                }
            }
        }
    }

    fun smoothDismiss() {
        if (isDismissing) return
        isDismissing = true
        AiCursorController.hide()
        if (isLiveDiveActive) {
            liveClient.disconnect()
            isLiveDiveActive = false
        }
        activeStreamJob?.cancel()
        activeStreamJob = null
        scope.launch {
            launch { entranceSweepAlpha.animateTo(0f, tween(140)) }
            launch { entranceBottomHalo.animateTo(0f, tween(140)) }
            launch { chipProgress.animateTo(0f, tween(120, easing = EmphasizedAccelerateEasing)) }
            enterProgress.animateTo(0f, tween(175, easing = EmphasizedAccelerateEasing))
            onDismiss()
        }
    }

    fun isUiInteractionCommand(cmd: String): Boolean {
        val lower = cmd.lowercase()
        return lower.contains("input ") ||
            lower.contains("monkey ") ||
            lower.contains("am start")
    }

    fun parseGestureSpecs(textNoCode: String): List<String> {
        val gestureRegex = Regex("""\[\[GESTURE:([\s\S]*?)]]""", RegexOption.IGNORE_CASE)
        return gestureRegex.findAll(textNoCode)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }

    fun parsePlanSteps(text: String): List<String> {
        val planRegex = Regex("""\[\[PLAN:([\s\S]*?)]]""", RegexOption.IGNORE_CASE)
        val raw = planRegex.find(text)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split("|", "\n")
            .map { it.trim().replace(Regex("""^\d+[.)]\s*"""), "") }
            .filter { it.isNotBlank() }
    }

    fun stripAgentTags(text: String): String {
        return text
            .replace(Regex("""\[\[SHIZUKU:[\s\S]*?]]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[\[GESTURE:[\s\S]*?]]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[\[PLAN:[\s\S]*?]]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[\[REPLAN:[\s\S]*?]]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[\[STEP_DONE]]""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    fun buildShizukuRulesBlock(
        hasScreenAttachment: Boolean,
        screenRes: Pair<Int, Int>?,
        foregroundActivity: String?,
        uiSummary: String?,
        isExecutorRole: Boolean = false,
        currentSubStep: String? = null,
        remainingPlan: List<String> = emptyList()
    ): String {
        val resLine = screenRes?.let { (w, h) ->
            " Физическое разрешение экрана: ${w}x${h} (координаты ТОЛЬКО в физических пикселях ${w}x${h}, НЕ в масштабе сжатого скриншота!)."
        }.orEmpty()
        val fgLine = foregroundActivity?.let { " Активное окно: $it." }.orEmpty()
        val visionLine = if (hasScreenAttachment) {
            "К сообщению прикреплён актуальный скриншот экрана."
        } else {
            "Скриншот экрана сейчас не прикреплён, ориентируйся на список элементов ниже."
        }
        val uiLine = if (!uiSummary.isNullOrBlank()) {
            "\nЭлементы экрана (точные физические X,Y): $uiSummary"
        } else ""
        return buildString {
            appendLine("<<<NIMBUS_SHIZUKU>>>")
            if (isExecutorRole && !currentSubStep.isNullOrBlank()) {
                appendLine("РОЛЬ: БЫСТРЫЙ ИСПОЛНИТЕЛЬ (без раздумий). $visionLine$resLine$fgLine$uiLine")
                appendLine("ТЕКУЩИЙ ПОДШАГ: $currentSubStep")
                if (remainingPlan.isNotEmpty()) {
                    appendLine("Следующие шаги плана: ${remainingPlan.joinToString(" -> ")}")
                }
                appendLine("Правила исполнителя:")
                appendLine("1) Выведи РОВНО ОДНУ команду действия на отдельной строке: [[SHIZUKU:команда]] ИЛИ сложный жест [[GESTURE:PATH x1,y1;x2,y2;x3,y3 ms]] / [[GESTURE:HOLD x,y ms]] / [[GESTURE:DRAG x1,y1->x2,y2 ms]].")
                appendLine("2) Если текущий подшаг уже выполнен на экране — выведи только [[STEP_DONE]].")
                appendLine("3) Если экран не соответствует плану или нужного элемента нет — выведи [[REPLAN: кратко причина]].")
                appendLine("4) Без объяснений, без воды, без [cite: ...].")
            } else {
                appendLine("КОНТЕКСТ ЭКРАНА Shizuku (ADB shell). $visionLine$resLine$fgLine$uiLine")
                appendLine("Используй скилл nimbus-shizuku-adb: выведи [[SHIZUKU:команда]] или [[GESTURE:...]] (для сложной задачи [[PLAN: шаг 1 | шаг 2 ...]]). На одном экране можно объединять безопасные действия через && (например tap поля && sleep 0.25 && input text ... && input keyevent 66), но после запуска приложения делай паузу. Точные физические X,Y, без [cite: ...].")
            }
            appendLine("<<<END_NIMBUS_SHIZUKU>>>")
        }
    }

    fun submitInlinePrompt(
        rawPrompt: String,
        includeScreenshot: Boolean,
        mediaUrisSnapshot: List<Uri> = attachedMediaUris,
        speakReply: Boolean = false,
        extraUploadedAttachments: List<Pair<String, String>> = emptyList(),
        shizukuStepCount: Int = 0,
        previousCommands: List<String> = emptyList(),
        previousUiHash: Int? = null,
        unchangedStreak: Int = 0,
        activePlanSteps: List<String> = emptyList(),
        originalUserGoal: String? = null
    ) {
        val prompt = rawPrompt.trim().ifEmpty {
            when {
                includeScreenshot -> "Кратко объясни, что на этом экране."
                mediaUrisSnapshot.isNotEmpty() -> "Что на этом изображении?"
                else -> return
            }
        }
        val trackedGoal = originalUserGoal ?: prompt

        activeStreamJob?.cancel()
        inputText = ""
        showAttachSheet = false
        attachScreenToNext = false
        attachedMediaUris = emptyList()
        val shouldSpeak = speakReply
        speakNextReply = shouldSpeak
        ttsController.stop()
        if (shizukuStepCount == 0) {
            NimbusHaptics.send(context)
        }

        val isExecutorTurn = shizukuAiEnabled && shizukuStepCount > 0 && activePlanSteps.isNotEmpty()
        val turnId = System.currentTimeMillis()
        if (!isExecutorTurn) {
            turns = turns + OverlayTurn(
                id = turnId,
                userPrompt = prompt,
                attachedScreen = includeScreenshot,
                attachedMediaCount = mediaUrisSnapshot.size,
                isStreaming = true
            )
        } else {
            val stepLabel = activePlanSteps.first()
            turns = turns + OverlayTurn(
                id = turnId,
                userPrompt = "Шаг ${shizukuStepCount + 1}: $stepLabel",
                attachedScreen = false,
                attachedMediaCount = extraUploadedAttachments.size,
                isStreaming = true
            )
        }

        activeStreamJob = scope.launch {
            try {
                val uploadedAttachments = (uploadOverlayAttachments(
                    context = context,
                    webClient = webClient,
                    includeScreenshot = includeScreenshot,
                    mediaUrisSnapshot = mediaUrisSnapshot
                ).getOrElse { err ->
                    turns = turns.map { t ->
                        if (t.id == turnId) {
                            t.copy(isStreaming = false, errorMessage = err.message ?: "Ошибка загрузки вложения")
                        } else t
                    }
                    return@launch
                } + extraUploadedAttachments).toMutableList()

                withContext(Dispatchers.IO) {
                    runCatching { webClient.ensureModelsDiscovered() }
                }
                val shizukuReady = shizukuAiEnabled &&
                    shizukuBridge.refreshStatus() == app.altsquad.gemini.shizuku.ShizukuStatus.READY
                val (analyzerModel, executorModel) = if (shizukuReady) {
                    webClient.resolveShizukuAgentModels()
                } else {
                    null to null
                }

                var effectivePrompt = prompt
                var initialUiHash = previousUiHash
                if (shizukuStepCount == 0 && shizukuReady) {
                    var hasScreenAttachment = uploadedAttachments.any {
                        it.second.endsWith(".jpg", true) || it.second.endsWith(".png", true)
                    }
                    var liveScreenBytes: ByteArray? = null
                    var screenRes: Pair<Int, Int>? = null
                    var fgActivity: String? = null
                    var uiSummary: String? = null
                    coroutineScope {
                        val shotDef = async {
                            if (!hasScreenAttachment) shizukuBridge.captureScreenJpeg(maxWidth = 540, quality = 60) else null
                        }
                        val resDef = async { shizukuBridge.getScreenResolution() }
                        val fgDef = async { shizukuBridge.getForegroundActivity() }
                        val uiDef = async { shizukuBridge.dumpUiElementsSummary() }
                        liveScreenBytes = shotDef.await()
                        screenRes = resDef.await()
                        fgActivity = fgDef.await()
                        uiSummary = uiDef.await()
                    }
                    initialUiHash = (fgActivity.orEmpty() + "|" + uiSummary.orEmpty()).hashCode()
                    val shotBytes = liveScreenBytes
                    if (shotBytes != null) {
                        val uploadedScreen = withContext(Dispatchers.IO) {
                            webClient.uploadFile(shotBytes, "screen_now.jpg", "image/jpeg")
                        }.getOrNull()
                        if (uploadedScreen != null) {
                            uploadedAttachments += (uploadedScreen to "screen_now.jpg")
                            hasScreenAttachment = true
                        }
                    }
                    effectivePrompt = buildString {
                        append(prompt)
                        appendLine()
                        appendLine()
                        append(
                            buildShizukuRulesBlock(
                                hasScreenAttachment = hasScreenAttachment,
                                screenRes = screenRes,
                                foregroundActivity = fgActivity,
                                uiSummary = uiSummary,
                                isExecutorRole = false
                            )
                        )
                    }
                }

                // Fast Flash/Helium by default for responsive overlay; escalate to Pro/Neon only if stuck
                val useProEscalation = unchangedStreak >= 2
                val selectedAgentModel = when {
                    !shizukuReady -> null
                    useProEscalation -> analyzerModel
                    else -> executorModel
                }
                val useTempChatForStep = isExecutorTurn
                val effectiveThinkingOverride = if (shizukuReady) webClient.resolveFastestThinkingLevel(selectedAgentModel) else null

                var receivedText = false
                var finalResponseText = ""
                suspend fun executeStream(freshChat: Boolean) {
                    webClient.streamGenerate(
                        prompt = effectivePrompt,
                        cid = if (useTempChatForStep || freshChat) null else sessionCid,
                        rid = if (useTempChatForStep || freshChat) null else sessionRid,
                        rcid = if (useTempChatForStep || freshChat) null else sessionRcid,
                        model = selectedAgentModel,
                        uploadedAttachments = uploadedAttachments,
                        isTemporaryChat = useTempChatForStep,
                        featureMode = selectedToolMode,
                        thinkingLevelOverride = effectiveThinkingOverride,
                        personalIntelligenceEnabled = personalAiEnabled
                    ).collect { chunk ->
                        if (!useTempChatForStep) {
                            if (!chunk.cid.isNullOrBlank()) sessionCid = chunk.cid
                            if (!chunk.rid.isNullOrBlank()) sessionRid = chunk.rid
                            if (!chunk.rcid.isNullOrBlank()) sessionRcid = chunk.rcid
                        }

                        if (chunk.text.isNotEmpty()) {
                            finalResponseText = chunk.text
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
                    }
                }

                try {
                    executeStream(freshChat = false)
                } catch (e: app.altsquad.gemini.network.GeminiApiException) {
                    if ((e.code == 1167 || e.code == 400) && sessionCid != null && !useTempChatForStep) {
                        sessionCid = null
                        sessionRid = null
                        sessionRcid = null
                        executeStream(freshChat = true)
                    } else {
                        throw e
                    }
                }

                turns = turns.map { t ->
                    if (t.id == turnId) {
                        if (finalResponseText.isBlank() && t.errorMessage == null) {
                            t.copy(
                                isStreaming = false,
                                errorMessage = "Пустой ответ от Gemini. Попробуйте повторить запрос."
                            )
                        } else if (t.isStreaming) {
                            t.copy(isStreaming = false)
                        } else t
                    } else t
                }

                if (finalResponseText.isNotBlank()) {
                    NimbusHaptics.responseComplete(context)
                    val shizukuRegex = Regex("""\[\[SHIZUKU:([\s\S]*?)]]""", RegexOption.IGNORE_CASE)
                    val replanRegex = Regex("""\[\[REPLAN:([\s\S]*?)]]""", RegexOption.IGNORE_CASE)
                    val stepDoneRegex = Regex("""\[\[STEP_DONE]]""", RegexOption.IGNORE_CASE)
                    val textNoCode = finalResponseText
                        .replace(Regex("""```[\s\S]*?```"""), "")
                        .replace(Regex("""`[^`\n]+`"""), "")

                    val newPlanFromAnalyzer = if (!isExecutorTurn) parsePlanSteps(textNoCode) else emptyList()
                    var nextPlanQueue = when {
                        newPlanFromAnalyzer.isNotEmpty() -> newPlanFromAnalyzer
                        isExecutorTurn && activePlanSteps.isNotEmpty() -> activePlanSteps.drop(1)
                        else -> activePlanSteps
                    }

                    val gestureSpecs = if (shizukuAiEnabled) parseGestureSpecs(textNoCode) else emptyList()
                    val shizukuCmds = if (shizukuAiEnabled) {
                        shizukuRegex.findAll(textNoCode)
                            .map { it.groupValues[1].trim() }
                            .filter { cmd ->
                                cmd.isNotEmpty() &&
                                    cmd != "..." &&
                                    !cmd.equals("команда", ignoreCase = true) &&
                                    !cmd.equals("command", ignoreCase = true)
                            }
                            .toList()
                    } else emptyList()

                    val replanReason = replanRegex.find(textNoCode)?.groupValues?.getOrNull(1)?.trim()
                    val isStepDone = stepDoneRegex.containsMatchIn(textNoCode)

                    // Build executable shell command (either from [[GESTURE:...]] or [[SHIZUKU:...]])
                    val gestureSpec = gestureSpecs.firstOrNull()
                    val gestureShell = gestureSpec?.let { shizukuBridge.buildGestureShellCommand(it) }
                    val combinedCmd = when {
                        !gestureShell.isNullOrBlank() -> gestureShell
                        shizukuCmds.isNotEmpty() -> shizukuCmds.joinToString(" && ")
                            .replace(Regex("""^adb\s+shell\s+""", RegexOption.IGNORE_CASE), "")
                            .trim()
                        else -> ""
                    }
                    val displayAction = gestureSpec?.let { "GESTURE:$it" } ?: combinedCmd

                    if (isExecutorTurn && isStepDone && combinedCmd.isEmpty()) {
                        // Fast executor confirmed sub-step is already satisfied -> advance immediately!
                        val nextScreen = shizukuBridge.captureScreenJpeg(maxWidth = 720, quality = 72)
                        val uiSummary = shizukuBridge.dumpUiElementsSummary()
                        val fg = shizukuBridge.getForegroundActivity()
                        val res = shizukuBridge.getScreenResolution()
                        val mediaPair = nextScreen?.let { bytes ->
                            withContext(Dispatchers.IO) {
                                webClient.uploadFile(bytes, "screen_after.jpg", "image/jpeg")
                            }.getOrNull()?.let { url -> url to "screen_after.jpg" }
                        }
                        if (nextPlanQueue.isNotEmpty()) {
                            submitInlinePrompt(
                                rawPrompt = buildShizukuRulesBlock(
                                    hasScreenAttachment = mediaPair != null,
                                    screenRes = res,
                                    foregroundActivity = fg,
                                    uiSummary = uiSummary,
                                    isExecutorRole = true,
                                    currentSubStep = nextPlanQueue.first(),
                                    remainingPlan = nextPlanQueue.drop(1)
                                ),
                                includeScreenshot = false,
                                mediaUrisSnapshot = emptyList(),
                                speakReply = shouldSpeak,
                                extraUploadedAttachments = listOfNotNull(mediaPair),
                                shizukuStepCount = shizukuStepCount + 1,
                                previousCommands = previousCommands,
                                previousUiHash = (fg.orEmpty() + "|" + uiSummary.orEmpty()).hashCode(),
                                unchangedStreak = unchangedStreak,
                                activePlanSteps = nextPlanQueue,
                                originalUserGoal = trackedGoal
                            )
                        } else {
                            // Mini-plan completed -> hand back to Analyzer (Neon) to verify goal or emit next plan
                            submitInlinePrompt(
                                rawPrompt = buildString {
                                    appendLine("[Проверка Анализатора после выполнения плана — цель: $trackedGoal]")
                                    if (!fg.isNullOrBlank()) appendLine("Активное окно: $fg")
                                    res?.let { (w, h) -> appendLine("Физическое разрешение: ${w}x${h}") }
                                    if (!uiSummary.isNullOrBlank()) appendLine("Элементы экрана (X,Y): $uiSummary")
                                    append("Проверь свежий скриншот. Если цель пользователя реально достигнута — ответь кратко, без команд. Если нужны ещё действия — выведи новый [[PLAN:...]] и следующую команду [[SHIZUKU:...]] или [[GESTURE:...]].")
                                },
                                includeScreenshot = false,
                                mediaUrisSnapshot = emptyList(),
                                speakReply = shouldSpeak,
                                extraUploadedAttachments = listOfNotNull(mediaPair),
                                shizukuStepCount = shizukuStepCount + 1,
                                previousCommands = previousCommands,
                                previousUiHash = (fg.orEmpty() + "|" + uiSummary.orEmpty()).hashCode(),
                                unchangedStreak = 0,
                                activePlanSteps = emptyList(),
                                originalUserGoal = trackedGoal
                            )
                        }
                    } else if (isExecutorTurn && !replanReason.isNullOrBlank()) {
                        // Fast executor noticed mismatch -> escalate immediately to Analyzer (Neon) to replan!
                        val nextScreen = shizukuBridge.captureScreenJpeg(maxWidth = 720, quality = 72)
                        val uiSummary = shizukuBridge.dumpUiElementsSummary()
                        val fg = shizukuBridge.getForegroundActivity()
                        val res = shizukuBridge.getScreenResolution()
                        val mediaPair = nextScreen?.let { bytes ->
                            withContext(Dispatchers.IO) {
                                webClient.uploadFile(bytes, "screen_after.jpg", "image/jpeg")
                            }.getOrNull()?.let { url -> url to "screen_after.jpg" }
                        }
                        submitInlinePrompt(
                            rawPrompt = buildString {
                                appendLine("[Исполнитель запросил перепланирование: $replanReason]")
                                appendLine("Исходная цель: $trackedGoal")
                                if (!fg.isNullOrBlank()) appendLine("Активное окно: $fg")
                                res?.let { (w, h) -> appendLine("Физическое разрешение: ${w}x${h}") }
                                if (!uiSummary.isNullOrBlank()) appendLine("Элементы экрана (X,Y): $uiSummary")
                                append("Скорректируй план через [[PLAN:...]] и выведи следующую команду, либо честно скажи пользователю, если действие невозможно.")
                            },
                            includeScreenshot = false,
                            mediaUrisSnapshot = emptyList(),
                            speakReply = shouldSpeak,
                            extraUploadedAttachments = listOfNotNull(mediaPair),
                            shizukuStepCount = shizukuStepCount + 1,
                            previousCommands = previousCommands,
                            previousUiHash = (fg.orEmpty() + "|" + uiSummary.orEmpty()).hashCode(),
                            unchangedStreak = unchangedStreak,
                            activePlanSteps = emptyList(),
                            originalUserGoal = trackedGoal
                        )
                    } else if (combinedCmd.isNotEmpty()) {
                        // If analyzer emitted [[PLAN: s1 | s2 | ...]] AND also executed s1 right now, consume s1 from queue
                        if (!isExecutorTurn && newPlanFromAnalyzer.isNotEmpty()) {
                            nextPlanQueue = newPlanFromAnalyzer.drop(1)
                        }

                        val repeatedStreak = previousCommands.takeLast(3).count { it == displayAction }
                        if (repeatedStreak >= 3 || unchangedStreak >= 4) {
                            val cleanReply = stripAgentTags(finalResponseText)
                            turns = turns.map { t ->
                                if (t.id == turnId) {
                                    t.copy(
                                        responseText = cleanReply.ifBlank {
                                            "Остановился: экран перестал меняться после повторных попыток ($displayAction)."
                                        },
                                        isStreaming = false
                                    )
                                } else t
                            }
                        } else {
                            val cleanReply = stripAgentTags(finalResponseText)
                            val roleBadge = if (isExecutorTurn) {
                                executorModel?.shortName ?: "Executor"
                            } else {
                                analyzerModel?.shortName ?: "Analyzer"
                            }
                            turns = turns.map { t ->
                                if (t.id == turnId) {
                                    t.copy(
                                        responseText = cleanReply.ifBlank { "[$roleBadge] $displayAction" },
                                        isStreaming = false
                                    )
                                } else t
                            }
                            scope.launch {
                                val needsUiPassThrough = gestureSpec != null || isUiInteractionCommand(combinedCmd)
                                if (needsUiPassThrough && !isMinimizedToStar) {
                                    isMinimizedToStar = true
                                    delay(240)
                                }
                                if (gestureSpec != null) {
                                    AiCursorController.triggerFromGestureSpec(gestureSpec)
                                } else {
                                    AiCursorController.triggerFromShellCommand(combinedCmd)
                                }
                                val recorded = shizukuBridge.runShellWithScreenRecord(combinedCmd, timeoutSeconds = 15L, captureVisualAfter = needsUiPassThrough)
                                val outText = recorded.output.take(3000)
                                val newUiHash = (recorded.foregroundActivity.orEmpty() + "|" + recorded.uiSummary.orEmpty()).hashCode()
                                val uiUnchanged = needsUiPassThrough && initialUiHash != null && newUiHash == initialUiHash
                                val nextUnchangedStreak = if (uiUnchanged) unchangedStreak + 1 else 0
                                val screenRes = shizukuBridge.getScreenResolution()
                                val mediaPair = if (recorded.mediaBytes != null && recorded.mediaFileName != null && recorded.mediaMimeType != null) {
                                    withContext(Dispatchers.IO) {
                                        webClient.uploadFile(recorded.mediaBytes, recorded.mediaFileName, recorded.mediaMimeType)
                                    }.getOrNull()?.let { url -> url to recorded.mediaFileName }
                                } else null

                                // If stuck 2 times in a row -> drop remaining mini-plan and escalate to Analyzer (Neon)
                                val escalateToAnalyzer = nextUnchangedStreak >= 2 || nextPlanQueue.isEmpty()
                                val nextPrompt = if (!escalateToAnalyzer) {
                                    // Fast pipelined Executor turn (Helium / Flash, thinking=0)
                                    buildShizukuRulesBlock(
                                        hasScreenAttachment = mediaPair != null,
                                        screenRes = screenRes,
                                        foregroundActivity = recorded.foregroundActivity,
                                        uiSummary = recorded.uiSummary,
                                        isExecutorRole = true,
                                        currentSubStep = nextPlanQueue.first(),
                                        remainingPlan = nextPlanQueue.drop(1)
                                    )
                                } else {
                                    // Analyzer checkpoint / replan turn (Neon / Pro, thinking=0)
                                    buildString {
                                        appendLine("[Вывод Shizuku ADB — шаг ${shizukuStepCount + 1}, цель: $trackedGoal]")
                                        appendLine("Команда: `$displayAction`")
                                        if (!recorded.foregroundActivity.isNullOrBlank()) {
                                            appendLine("Активное окно: ${recorded.foregroundActivity}")
                                        }
                                        screenRes?.let { (w, h) ->
                                            appendLine("Физическое разрешение: ${w}x${h} (используй только физические X,Y)")
                                        }
                                        appendLine("Результат:")
                                        appendLine("```")
                                        appendLine(outText)
                                        appendLine("```")
                                        if (!recorded.uiSummary.isNullOrBlank()) {
                                            appendLine("Элементы экрана (точные физические X,Y): ${recorded.uiSummary}")
                                        }
                                        if (uiUnchanged) {
                                            appendLine("[ВНИМАНИЕ: Экран/UI не изменился! НЕ повторяй ту же команду — выбери другой элемент, прокрути экран или используй GESTURE.]")
                                        }
                                        if (mediaPair != null) {
                                            append("Проверь свежий скриншот. Если нужен следующий блок шагов — выведи [[PLAN:...]] и следующую команду [[SHIZUKU:...]] или [[GESTURE:...]]. Если цель реально подтверждена на скриншоте — ответь кратко, без команд и тегов [cite: ...].")
                                        } else {
                                            append("Ответь кратко по реальному результату, без выдумок, команд и тегов [cite: ...].")
                                        }
                                    }
                                }

                                submitInlinePrompt(
                                    rawPrompt = nextPrompt,
                                    includeScreenshot = false,
                                    mediaUrisSnapshot = emptyList(),
                                    speakReply = shouldSpeak,
                                    extraUploadedAttachments = listOfNotNull(mediaPair),
                                    shizukuStepCount = shizukuStepCount + 1,
                                    previousCommands = (previousCommands + displayAction).takeLast(8),
                                    previousUiHash = newUiHash,
                                    unchangedStreak = nextUnchangedStreak,
                                    activePlanSteps = if (escalateToAnalyzer) emptyList() else nextPlanQueue,
                                    originalUserGoal = trackedGoal
                                )
                            }
                        }
                    } else if (shouldSpeak) {
                        speakNextReply = false
                        val speakable = stripAgentTags(finalResponseText)
                        if (speakable.isNotBlank()) {
                            ttsController.speakWithGeminiOrLocal(
                                speakable,
                                preferredVoiceName = ttsVoiceName,
                                languageTag = voiceLanguage,
                                webClient = webClient
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                turns = turns.map { t ->
                    if (t.id == turnId && t.isStreaming) t.copy(isStreaming = false) else t
                }
                throw ce
            } catch (e: Throwable) {
                NimbusHaptics.warning(context)
                val errText = e.message?.takeIf { it.isNotBlank() }
                    ?: "Не удалось получить ответ. Проверь авторизацию в Nimbus."
                if (isMinimizedToStar) {
                    Toast.makeText(context, errText, Toast.LENGTH_SHORT).show()
                }
                turns = turns.map { t ->
                    if (t.id == turnId) {
                        t.copy(
                            isStreaming = false,
                            errorMessage = errText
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

    fun submitAudioPrompt(audioFile: File, includeScreenshot: Boolean, speakReply: Boolean = true) {
        activeStreamJob?.cancel()
        showAttachSheet = false
        attachScreenToNext = false
        val shouldSpeak = speakReply
        speakNextReply = shouldSpeak
        ttsController.stop()
        NimbusHaptics.send(context)

        val turnId = System.currentTimeMillis()
        turns = turns + OverlayTurn(
            id = turnId,
            userPrompt = "Голосовое сообщение",
            attachedScreen = includeScreenshot,
            attachedMediaCount = 1,
            isStreaming = true
        )

        activeStreamJob = scope.launch {
            try {
                val baseAttachments = uploadOverlayAttachments(
                    context = context,
                    webClient = webClient,
                    includeScreenshot = includeScreenshot,
                    mediaUrisSnapshot = emptyList()
                ).getOrDefault(emptyList()).toMutableList()

                val audioBytes = withContext(Dispatchers.IO) {
                    runCatching { audioFile.readBytes() }.getOrNull()
                }
                withContext(Dispatchers.IO) { runCatching { audioFile.delete() } }

                if (audioBytes == null || audioBytes.isEmpty()) {
                    turns = turns.map { t ->
                        if (t.id == turnId) t.copy(isStreaming = false, errorMessage = "Пустая аудиозапись") else t
                    }
                    return@launch
                }

                val uploadedAudioUrl = withContext(Dispatchers.IO) {
                    webClient.uploadFile(audioBytes, audioFile.name, "audio/mp4")
                }.getOrElse { err ->
                    val msg = err.message ?: "Не удалось отправить голос"
                    if (isMinimizedToStar) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    turns = turns.map { t ->
                        if (t.id == turnId) t.copy(isStreaming = false, errorMessage = msg) else t
                    }
                    return@launch
                }

                baseAttachments += (uploadedAudioUrl to audioFile.name)

                val shizukuReady = shizukuAiEnabled &&
                    shizukuBridge.refreshStatus() == app.altsquad.gemini.shizuku.ShizukuStatus.READY
                var hasScreenAttachment = baseAttachments.any {
                    it.second.endsWith(".jpg", true) || it.second.endsWith(".png", true)
                }
                var screenRes: Pair<Int, Int>? = null
                var fgActivity: String? = null
                var uiSummary: String? = null
                var initialAudioUiHash: Int? = null
                if (shizukuReady) {
                    val liveScreenBytes = if (!hasScreenAttachment) {
                        shizukuBridge.captureScreenJpeg(maxWidth = 720, quality = 72)
                    } else null
                    screenRes = shizukuBridge.getScreenResolution()
                    fgActivity = shizukuBridge.getForegroundActivity()
                    uiSummary = shizukuBridge.dumpUiElementsSummary()
                    initialAudioUiHash = (fgActivity.orEmpty() + "|" + uiSummary.orEmpty()).hashCode()
                    if (liveScreenBytes != null) {
                        val uploadedScreen = withContext(Dispatchers.IO) {
                            webClient.uploadFile(liveScreenBytes, "screen_now.jpg", "image/jpeg")
                        }.getOrNull()
                        if (uploadedScreen != null) {
                            baseAttachments += (uploadedScreen to "screen_now.jpg")
                            hasScreenAttachment = true
                        }
                    }
                }

                val audioPromptText = if (shizukuReady) {
                    buildString {
                        append("Прослушай голосовое сообщение и ответь кратко, естественно и по делу на том же языке.")
                        appendLine()
                        appendLine()
                        append(buildShizukuRulesBlock(hasScreenAttachment, screenRes, fgActivity, uiSummary))
                    }
                } else {
                    "Прослушай голосовое сообщение пользователя и ответь кратко, естественно и по делу на том же языке (без тегов [cite: ...])."
                }
                var receivedText = false
                var finalResponseText = ""
                val audioAnalyzerModel = if (shizukuReady) { withContext(Dispatchers.IO) { runCatching { webClient.ensureModelsDiscovered() } }; webClient.resolveShizukuAgentModels().second } else null
                webClient.streamGenerate(
                    prompt = audioPromptText,
                    cid = sessionCid,
                    rid = sessionRid,
                    rcid = sessionRcid,
                    model = audioAnalyzerModel,
                    uploadedAttachments = baseAttachments,
                    isTemporaryChat = false,
                    featureMode = selectedToolMode,
                    thinkingLevelOverride = if (shizukuReady) webClient.resolveFastestThinkingLevel(audioAnalyzerModel) else null,
                    personalIntelligenceEnabled = personalAiEnabled
                ).collect { chunk ->
                    if (!chunk.cid.isNullOrBlank()) sessionCid = chunk.cid
                    if (!chunk.rid.isNullOrBlank()) sessionRid = chunk.rid
                    if (!chunk.rcid.isNullOrBlank()) sessionRcid = chunk.rcid

                    if (chunk.text.isNotEmpty()) {
                        finalResponseText = chunk.text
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
                }

                turns = turns.map { t ->
                    if (t.id == turnId && t.isStreaming) t.copy(isStreaming = false) else t
                }

                if (finalResponseText.isNotBlank()) {
                    NimbusHaptics.responseComplete(context)
                    val shizukuRegex = Regex("""\[\[SHIZUKU:([\s\S]*?)]]""", RegexOption.IGNORE_CASE)
                    val textNoCode = finalResponseText
                        .replace(Regex("""```[\s\S]*?```"""), "")
                        .replace(Regex("""`[^`\n]+`"""), "")
                    val shizukuCmds = if (shizukuAiEnabled) {
                        shizukuRegex.findAll(textNoCode)
                            .map { it.groupValues[1].trim() }
                            .filter { cmd ->
                                cmd.isNotEmpty() &&
                                    cmd != "..." &&
                                    !cmd.equals("команда", ignoreCase = true) &&
                                    !cmd.equals("command", ignoreCase = true)
                            }
                            .toList()
                    } else emptyList()
                    val audioPlan = parsePlanSteps(textNoCode)
                    val audioGestureSpec = if (shizukuAiEnabled) parseGestureSpecs(textNoCode).firstOrNull() else null
                    val audioGestureShell = audioGestureSpec?.let { shizukuBridge.buildGestureShellCommand(it) }
                    val combinedCmd = when {
                        !audioGestureShell.isNullOrBlank() -> audioGestureShell
                        shizukuCmds.isNotEmpty() -> shizukuCmds.joinToString(" && ")
                            .replace(Regex("""^adb\s+shell\s+""", RegexOption.IGNORE_CASE), "")
                            .trim()
                        else -> ""
                    }
                    if (combinedCmd.isNotEmpty()) {
                        val displayAction = audioGestureSpec?.let { "GESTURE:$it" } ?: combinedCmd
                        val remainingPlan = audioPlan.drop(1)
                        val cleanReply = stripAgentTags(finalResponseText)
                        turns = turns.map { t ->
                            if (t.id == turnId) t.copy(responseText = cleanReply.ifBlank { "Выполняю через Shizuku: $displayAction" }, isStreaming = false) else t
                        }
                        scope.launch {
                            val needsUiPassThrough = audioGestureSpec != null || isUiInteractionCommand(combinedCmd)
                            if (needsUiPassThrough && !isMinimizedToStar) {
                                isMinimizedToStar = true
                                delay(240)
                            }
                            if (audioGestureSpec != null) {
                                AiCursorController.triggerFromGestureSpec(audioGestureSpec)
                            } else {
                                AiCursorController.triggerFromShellCommand(combinedCmd)
                            }
                            val recorded = shizukuBridge.runShellWithScreenRecord(combinedCmd, timeoutSeconds = 15L, captureVisualAfter = needsUiPassThrough)
                            val outText = recorded.output.take(3000)
                            val newUiHash = (recorded.foregroundActivity.orEmpty() + "|" + recorded.uiSummary.orEmpty()).hashCode()
                            val uiUnchanged = needsUiPassThrough && initialAudioUiHash != null && newUiHash == initialAudioUiHash
                            val curRes = shizukuBridge.getScreenResolution()
                            val mediaPair = if (recorded.mediaBytes != null && recorded.mediaFileName != null && recorded.mediaMimeType != null) {
                                withContext(Dispatchers.IO) {
                                    webClient.uploadFile(recorded.mediaBytes, recorded.mediaFileName, recorded.mediaMimeType)
                                }.getOrNull()?.let { url -> url to recorded.mediaFileName }
                            } else null
                            val nextPrompt = if (remainingPlan.isNotEmpty() && !uiUnchanged) {
                                buildShizukuRulesBlock(
                                    hasScreenAttachment = mediaPair != null,
                                    screenRes = curRes,
                                    foregroundActivity = recorded.foregroundActivity,
                                    uiSummary = recorded.uiSummary,
                                    isExecutorRole = true,
                                    currentSubStep = remainingPlan.first(),
                                    remainingPlan = remainingPlan.drop(1)
                                )
                            } else {
                                buildString {
                                    appendLine("[Вывод Shizuku ADB — шаг 1]")
                                    appendLine("Команда: `$displayAction`")
                                    if (!recorded.foregroundActivity.isNullOrBlank()) {
                                        appendLine("Активное окно: ${recorded.foregroundActivity}")
                                    }
                                    curRes?.let { (w, h) ->
                                        appendLine("Физическое разрешение: ${w}x${h} (используй только физические X,Y)")
                                    }
                                    appendLine("Результат:")
                                    appendLine("```")
                                    appendLine(outText)
                                    appendLine("```")
                                    if (!recorded.uiSummary.isNullOrBlank()) {
                                        appendLine("Элементы экрана (точные физические X,Y): ${recorded.uiSummary}")
                                    }
                                    if (uiUnchanged) {
                                        appendLine("[ВНИМАНИЕ: Экран/UI не изменился! НЕ повторяй ту же команду.]")
                                    }
                                    if (mediaPair != null) {
                                        append("Проверь свежий скриншот. Если нужны ещё шаги — выведи [[PLAN:...]] и следующую команду [[SHIZUKU:...]] или [[GESTURE:...]]. Если готово — ответь кратко, без команд и тегов [cite: ...].")
                                    } else {
                                        append("Ответь кратко по реальному результату, без выдумок, команд и тегов [cite: ...].")
                                    }
                                }
                            }
                            submitInlinePrompt(
                                rawPrompt = nextPrompt,
                                includeScreenshot = false,
                                mediaUrisSnapshot = emptyList(),
                                speakReply = shouldSpeak,
                                extraUploadedAttachments = listOfNotNull(mediaPair),
                                shizukuStepCount = 1,
                                previousCommands = listOf(displayAction),
                                previousUiHash = newUiHash,
                                unchangedStreak = if (uiUnchanged) 1 else 0,
                                activePlanSteps = if (uiUnchanged) emptyList() else remainingPlan,
                                originalUserGoal = "Голосовая команда пользователя"
                            )
                        }
                    } else if (shouldSpeak) {
                        speakNextReply = false
                        val speakable = finalResponseText.replace(shizukuRegex, "").trim()
                        if (speakable.isNotBlank()) {
                            ttsController.speakWithGeminiOrLocal(
                                speakable,
                                preferredVoiceName = ttsVoiceName,
                                languageTag = voiceLanguage,
                                webClient = webClient
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                turns = turns.map { t ->
                    if (t.id == turnId && t.isStreaming) t.copy(isStreaming = false) else t
                }
                throw ce
            } catch (e: Throwable) {
                NimbusHaptics.warning(context)
                val errText = e.message?.takeIf { it.isNotBlank() }
                    ?: "Не удалось обработать голос."
                if (isMinimizedToStar) {
                    Toast.makeText(context, errText, Toast.LENGTH_SHORT).show()
                }
                turns = turns.map { t ->
                    if (t.id == turnId) t.copy(isStreaming = false, errorMessage = errText) else t
                }
            }
        }
    }

    fun startOverlayVoice(speakReply: Boolean = false, forceDirectAudio: Boolean = false) {
        ttsController.stop()
        voiceController.startListening(
            onFinalResult = { spoken ->
                val trimmed = spoken.trim()
                if (trimmed.isNotEmpty()) {
                    NimbusHaptics.confirm(context)
                    submitInlinePrompt(trimmed, attachScreenToNext, speakReply = speakReply)
                }
            },
            onError = { err ->
                if (err.isNotBlank()) {
                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                }
            },
            languageTag = voiceLanguage,
            onAudioCaptured = { audioFile ->
                NimbusHaptics.confirm(context)
                submitAudioPrompt(audioFile, includeScreenshot = attachScreenToNext, speakReply = speakReply)
            },
            preferDirectAudio = forceDirectAudio || isMinimizedToStar
        )
    }

    DisposableEffect(voiceController) {
        onDispose { voiceController.destroy() }
    }

    LaunchedEffect(externalMicGrantPulse) {
        if (externalMicGrantPulse) {
            onConsumeMicGrantPulse()
            if (isMinimizedToStar) {
                if (!startLiveDiveAgent()) {
                    startOverlayVoice(speakReply = true, forceDirectAudio = true)
                }
            } else {
                startOverlayVoice(speakReply = false, forceDirectAudio = false)
            }
        }
    }

    val voiceHaloTarget = if (isListening) (0.55f + (rmsLevel / 14f).coerceIn(0f, 0.30f)) else 0f
    val voiceHaloAlpha by animateFloatAsState(
        targetValue = voiceHaloTarget,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "voice_halo"
    )
    val effectiveBottomHalo = maxOf(entranceBottomHalo.value, voiceHaloAlpha)

    val attachScrimAlpha by animateFloatAsState(
        targetValue = if (showAttachSheet) 0.32f else 0f,
        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
        label = "attach_scrim"
    )

    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val coreSurfaceColor = if (isDarkTheme) Color(0xFF000403) else MaterialTheme.colorScheme.surfaceContainerLowest
    val sheenColor = MaterialTheme.colorScheme.primaryContainer
    val colorPrimary = MaterialTheme.colorScheme.primary
    val colorTertiary = MaterialTheme.colorScheme.tertiary
    val colorSecondary = MaterialTheme.colorScheme.secondary

    val dismissThresholdPx = with(density) { 88.dp.toPx() }
    val expandHandoffThresholdPx = with(density) { 210.dp.toPx() }
    val slideDistancePx = with(density) { 110.dp.toPx() }

    val dragUpPx = (-dragOffsetPx.value).coerceAtLeast(0f)
    val dragUpProgress = (dragUpPx / expandHandoffThresholdPx).coerceIn(0f, 1.35f)
    val dragDownPx = dragOffsetPx.value.coerceAtLeast(0f)

    val baseHorizontalMarginDp = if (turns.isNotEmpty()) 16f else 32f
    val morphHorizontalMarginDp = (baseHorizontalMarginDp * (1f - (dragUpProgress - 0.55f).coerceIn(0f, 0.8f) * 0.7f)).coerceAtLeast(12f)
    val morphExtraHeightDp = with(density) { (dragUpPx * 0.92f).toDp() }
    val morphCornerRadiusDp = (40f - 12f * dragUpProgress.coerceIn(0f, 1f)).coerceAtLeast(24f)
    val morphInteriorAlpha = (1f - (dragUpProgress * 3.8f)).coerceIn(0f, 1f)

    if (isMinimizedToStar) {
        OverlayMinimizedStarView(
            liveClient = liveClient,
            isLiveDiveActive = isLiveDiveActive,
            isListening = isListening,
            isAnyStreaming = isAnyStreaming,
            isSpeaking = isSpeaking,
            rmsLevel = rmsLevel,
            hideOverlayForCapture = hideOverlayForCapture,
            starOffsetX = starOffsetX,
            starOffsetY = starOffsetY,
            colorPrimary = colorPrimary,
            colorTertiary = colorTertiary,
            onStarOffsetDelta = { dx, dy ->
                starOffsetX += dx
                starOffsetY += dy
            },
            onMinimizedTouchBoundsChanged = onMinimizedTouchBoundsChanged,
            onStartLiveDiveAgent = { startLiveDiveAgent() },
            onStopListening = { voiceController.stopListening() },
            onStopSpeaking = { ttsController.stop() },
            onStartOverlayVoice = { startOverlayVoice(speakReply = true, forceDirectAudio = true) },
            onRequestMicPermission = onRequestMicPermission,
            onExpandFromStar = {
                if (isLiveDiveActive) {
                    liveClient.disconnect()
                    isLiveDiveActive = false
                }
                onMinimizedTouchBoundsChanged(null)
                isMinimizedToStar = false
            },
            onDismissFromStar = {
                if (isLiveDiveActive) {
                    liveClient.disconnect()
                    isLiveDiveActive = false
                }
                voiceController.stopListening()
                ttsController.stop()
                activeStreamJob?.cancel()
                activeStreamJob = null
                onMinimizedTouchBoundsChanged(null)
                isMinimizedToStar = false
                starOffsetX = 0f
                starOffsetY = 0f
                AiCursorController.hide()
                onDismiss()
            }
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = attachScrimAlpha))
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            EntranceAuroraShader(
                sweepAlpha = entranceSweepAlpha.value,
                bottomHaloAlpha = effectiveBottomHalo,
                rippleProgress = entranceRipple.value,
                colorA = colorPrimary,
                colorB = colorTertiary,
                colorC = colorSecondary
            )
        } else {
            EntranceAuroraFallback(
                sweepAlpha = entranceSweepAlpha.value,
                bottomHaloAlpha = effectiveBottomHalo,
                rippleProgress = entranceRipple.value,
                colorA = colorPrimary,
                colorB = colorTertiary
            )
        }

        var pillBounds by remember { mutableStateOf<Rect?>(null) }
        var chipBounds by remember { mutableStateOf<Rect?>(null) }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .windowInsetsPadding(if (applyImePadding) WindowInsets.navigationBars.union(WindowInsets.ime) else WindowInsets.navigationBars)
                .padding(bottom = 14.dp)
                .graphicsLayer {
                    val p = enterProgress.value.coerceIn(0f, 1f)
                    val inv = 1f - p
                    translationY = inv * (slideDistancePx * 0.55f) + dragDownPx
                    alpha = p
                    val s = 0.94f + 0.06f * p
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 1f)
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val lastTurn = turns.lastOrNull()
            val isWaitingFirstToken = isAnyStreaming &&
                lastTurn != null &&
                lastTurn.responseText.isBlank() &&
                lastTurn.thoughts.isBlank() &&
                lastTurn.taskSteps.isEmpty() &&
                lastTurn.errorMessage == null
            val hasVisibleResponse = turns.isNotEmpty() && !isWaitingFirstToken

            // Floating collapse chip centered above pill while waiting for first token (matches 8651.mp4 00:11-00:12)
            AnimatedVisibility(
                visible = isWaitingFirstToken && dragUpProgress < 0.15f,
                enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut(tween(120))
            ) {
                OverlayFloatingActionChip(
                    label = "Свернуть",
                    icon = Icons.Rounded.KeyboardArrowDown,
                    alignment = Alignment.Center,
                    horizontalPaddingDp = 16f,
                    coreSurfaceColor = coreSurfaceColor,
                    sheenColor = sheenColor,
                    onClick = {
                        NimbusHaptics.tap(context)
                        isMinimizedToStar = true
                    }
                )
            }

            // Sleek response card with top-right "Закрыть" pill chip (matches 8651.mp4 00:01-00:04, 00:13-00:15)
            AnimatedVisibility(
                visible = hasVisibleResponse && dragUpProgress < 0.15f,
                enter = expandVertically(
                    expandFrom = Alignment.Bottom,
                    animationSpec = tween(durationMillis = 260, easing = EmphasizedDecelerateEasing)
                ) + fadeIn(tween(200)),
                exit = shrinkVertically(
                    shrinkTowards = Alignment.Bottom,
                    animationSpec = tween(durationMillis = 170, easing = EmphasizedAccelerateEasing)
                ) + fadeOut(tween(140))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    OverlayFloatingActionChip(
                        label = "Закрыть",
                        icon = Icons.Rounded.Close,
                        alignment = Alignment.CenterEnd,
                        horizontalPaddingDp = 16f,
                        coreSurfaceColor = coreSurfaceColor,
                        sheenColor = sheenColor,
                        onClick = {
                            NimbusHaptics.tap(context)
                            smoothDismiss()
                        }
                    )
                    OverlayResponseCard(
                        turns = turns,
                        isAnyStreaming = isAnyStreaming,
                        copiedTurnId = copiedTurnId,
                        coreSurfaceColor = coreSurfaceColor,
                        sheenColor = sheenColor,
                        colorPrimary = colorPrimary,
                        onCopy = { turn ->
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Nimbus", turn.responseText))
                            NimbusHaptics.confirm(context)
                            copiedTurnId = turn.id
                            scope.launch {
                                delay(1600)
                                if (copiedTurnId == turn.id) copiedTurnId = null
                            }
                        },
                        onShare = { turn ->
                            NimbusHaptics.tap(context)
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, turn.responseText)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, "Поделиться").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        },
                        onReset = {
                            NimbusHaptics.tap(context)
                            activeStreamJob?.cancel()
                            activeStreamJob = null
                            turns = emptyList()
                            sessionCid = null
                            sessionRid = null
                            sessionRcid = null
                        },
                        onMinimize = {
                            NimbusHaptics.tap(context)
                            isMinimizedToStar = true
                        },
                        onOpenInChat = {
                            NimbusHaptics.tap(context)
                            onLaunchMain(
                                null,
                                selectedToolMode,
                                null,
                                false,
                                sessionCid,
                                turns.firstOrNull()?.userPrompt?.take(48)
                            )
                        },
                        onRetry = { turn ->
                            submitInlinePrompt(turn.userPrompt, turn.attachedScreen)
                        }
                    )
                }
            }

            AnimatedVisibility(
                visible = isHoldingQuickMedia && quickMediaItems.isNotEmpty(),
                enter = fadeIn(tween(130)) + scaleIn(
                    initialScale = 0.88f,
                    transformOrigin = TransformOrigin(0.15f, 1f),
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f)
                ),
                exit = fadeOut(tween(110)) + scaleOut(targetScale = 0.90f, animationSpec = tween(110))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    QuickMediaHoldRowOverlay(
                        items = quickMediaItems,
                        hoveredIndex = hoveredMediaIndex,
                        showAllMediaPill = isHoveringAllMedia,
                        attachedUris = attachedMediaUris.map { it.toString() }.toSet()
                    )
                }
            }

            // Hide screen context chip once a response is active (matches 8651.mp4)
            AnimatedVisibility(
                visible = turns.isEmpty() && !showAttachSheet && !isHoldingQuickMedia && (hasScreenshot || attachScreenToNext) && dragUpProgress < 0.08f,
                enter = fadeIn(tween(170, easing = EmphasizedDecelerateEasing)) + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut(tween(120, easing = EmphasizedAccelerateEasing))
            ) {
                Box(
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val b = coords.boundsInRoot()
                        if (b.width > 10f && b.height > 10f) chipBounds = b
                    }
                ) {
                OverlayScreenContextChip(
                    attachScreenToNext = attachScreenToNext,
                    baseHorizontalMarginDp = baseHorizontalMarginDp,
                    chipProgress = chipProgress.value,
                    morphInteriorAlpha = morphInteriorAlpha,
                    coreSurfaceColor = coreSurfaceColor,
                    sheenColor = sheenColor,
                    onClick = {
                        NimbusHaptics.tap(context)
                        if (inputText.isNotBlank()) {
                            submitInlinePrompt(inputText, includeScreenshot = true)
                        } else {
                            attachScreenToNext = !attachScreenToNext
                        }
                    }
                )
                }
            }

            Box(
                modifier = Modifier.onGloballyPositioned { coords ->
                    val b = coords.boundsInRoot()
                    if (b.width > 10f && b.height > 10f) pillBounds = b
                }
            ) {
            OverlayComposerPill(
                inputText = inputText,
                onInputTextChange = { inputText = it },
                hasTurns = turns.isNotEmpty(),
                isWaitingFirstToken = isWaitingFirstToken,
                isAnyStreaming = isAnyStreaming,
                attachedMediaUris = attachedMediaUris,
                onRemoveAttachedMedia = { uri -> attachedMediaUris = attachedMediaUris.filterNot { it == uri } },
                onAddAttachedMedia = { uri ->
                    if (uri !in attachedMediaUris) {
                        attachedMediaUris = attachedMediaUris + uri
                        NimbusHaptics.confirm(context)
                    }
                },
                quickMediaItems = quickMediaItems,
                onToggleAttachSheet = { showAttachSheet = !showAttachSheet },
                onHoldingQuickMediaChange = { isHoldingQuickMedia = it },
                onHoveredMediaIndexChange = { hoveredMediaIndex = it },
                onHoveringAllMediaChange = { isHoveringAllMedia = it },
                isListening = isListening,
                partialTranscript = partialTranscript,
                rmsLevel = rmsLevel,
                attachScreenToNext = attachScreenToNext,
                morphHorizontalMarginDp = morphHorizontalMarginDp,
                morphExtraHeightDp = morphExtraHeightDp,
                morphCornerRadiusDp = morphCornerRadiusDp,
                morphInteriorAlpha = morphInteriorAlpha,
                coreSurfaceColor = coreSurfaceColor,
                sheenColor = sheenColor,
                colorPrimary = colorPrimary,
                dragOffsetPx = dragOffsetPx,
                dismissThresholdPx = dismissThresholdPx,
                expandHandoffThresholdPx = expandHandoffThresholdPx,
                onSmoothDismiss = ::smoothDismiss,
                onExpandToChat = {
                    NimbusHaptics.confirm(context)
                    onLaunchMain(
                        inputText.takeIf { it.isNotBlank() },
                        selectedToolMode,
                        null,
                        attachScreenToNext,
                        sessionCid,
                        turns.firstOrNull()?.userPrompt?.take(48)
                    )
                },
                onPickPhotosFallback = {
                    onLaunchMain(inputText, selectedToolMode, "pick_photos", false, sessionCid, null)
                },
                onRequestMediaPermission = onRequestMediaPermission,
                onSubmit = { submitInlinePrompt(inputText, attachScreenToNext) },
                onStopStreaming = {
                    NimbusHaptics.tap(context)
                    activeStreamJob?.cancel()
                    activeStreamJob = null
                },
                onMicClick = {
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
                onVoiceControlClick = {
                    NimbusHaptics.confirm(context)
                    showAttachSheet = false
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        isMinimizedToStar = true
                        if (!startLiveDiveAgent()) {
                            startOverlayVoice(speakReply = true, forceDirectAudio = true)
                        }
                    } else if (onRequestMicPermission != null) {
                        isMinimizedToStar = true
                        onRequestMicPermission()
                    } else {
                        Toast.makeText(
                            context,
                            "Разреши доступ к микрофону в настройках Nimbus",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )
            }
        }

        AiCursorOverlay(
            primaryColor = colorPrimary,
            secondaryColor = colorTertiary
        )

        OverlayAttachSheet(
            visible = showAttachSheet,
            selectedToolMode = selectedToolMode,
            personalAiEnabled = personalAiEnabled,
            shizukuAiEnabled = shizukuAiEnabled,
            mapsEnabled = mapsEnabled,
            modifier = Modifier.align(Alignment.BottomCenter),
            onTogglePersonalIntelligence = { enabled ->
                personalAiEnabled = enabled
                NimbusHaptics.toggle(context, enabled)
            },
            onToggleShizukuAi = { enabled ->
                shizukuAiEnabled = enabled
                NimbusHaptics.toggle(context, enabled)
                scope.launch {
                    val store = app.altsquad.gemini.data.LocalChatStore(context.applicationContext)
                    val cur = store.loadSettings()
                    store.saveSettings(cur.copy(shizukuAiEnabled = enabled))
                    val skills = webClient.listManagedSkills().getOrNull() ?: return@launch
                    val existing = skills.firstOrNull {
                        it.name.equals(app.altsquad.gemini.viewmodel.GeminiViewModel.SHIZUKU_SKILL_NAME, ignoreCase = true)
                    }
                    if (enabled) {
                        if (existing != null) {
                            if (!existing.enabled) webClient.setManagedSkillEnabled(existing.id, true)
                        } else {
                            runCatching {
                                webClient.streamGenerate(
                                    prompt = app.altsquad.gemini.viewmodel.GeminiViewModel.SHIZUKU_SKILL_CREATION_PROMPT,
                                    cid = null,
                                    rid = null,
                                    rcid = null,
                                    model = null,
                                    uploadedAttachments = emptyList(),
                                    isTemporaryChat = true,
                                    featureMode = 40
                                ).collect { }
                            }
                        }
                    } else if (existing != null && existing.enabled) {
                        webClient.setManagedSkillEnabled(existing.id, false)
                    }
                }
            },
            onLaunchAction = { action ->
                showAttachSheet = false
                onLaunchMain(inputText, selectedToolMode, action, false, sessionCid, null)
            },
            onSelectTool = { mode ->
                selectedToolMode = if (selectedToolMode == mode) null else mode
                NimbusHaptics.tap(context)
                showAttachSheet = false
            }
        )
    }
}


@Composable
private fun OverlayMinimizedStarView(
    liveClient: GeminiLiveClient,
    isLiveDiveActive: Boolean,
    isListening: Boolean,
    isAnyStreaming: Boolean,
    isSpeaking: Boolean,
    rmsLevel: Float,
    hideOverlayForCapture: Boolean,
    starOffsetX: Float,
    starOffsetY: Float,
    colorPrimary: Color,
    colorTertiary: Color,
    onStarOffsetDelta: (Float, Float) -> Unit,
    onMinimizedTouchBoundsChanged: (android.graphics.Rect?) -> Unit,
    onStartLiveDiveAgent: () -> Boolean,
    onStopListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onStartOverlayVoice: () -> Unit,
    onRequestMicPermission: (() -> Unit)?,
    onExpandFromStar: () -> Unit,
    onDismissFromStar: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    if (LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler(enabled = true) {
            // Do not close the floating 3D star on Back gesture; drag it onto the bottom X to dismiss
        }
    }

    val touchInsetPx = with(density) { 10.dp.toPx() }
    val dismissRadiusPx = with(density) { 82.dp.toPx() }
    val liveConnState by liveClient.connectionState.collectAsState()
    val liveInputLvl by liveClient.inputLevel.collectAsState()
    val liveOutputLvl by liveClient.outputLevel.collectAsState()
    val liveMuted by liveClient.isMuted.collectAsState()
    val liveSpeaking by liveClient.isModelSpeaking.collectAsState()
    val liveExecTool by liveClient.isExecutingTool.collectAsState()
    val liveTaskActive by liveClient.isTaskActive.collectAsState()
    val liveStatusText by liveClient.statusText.collectAsState()
    val liveErrorMsg by liveClient.errorMessage.collectAsState()
    val liveToolLabel by liveClient.activeToolLabel.collectAsState()
    val liveTranscript by liveClient.transcript.collectAsState()

    LaunchedEffect(liveErrorMsg) {
        val err = liveErrorMsg?.trim().orEmpty()
        if (err.isNotEmpty() && isLiveDiveActive) {
            runCatching { Toast.makeText(context.applicationContext, err, Toast.LENGTH_LONG).show() }
        }
    }

    val starStateCode = if (isLiveDiveActive) {
        when {
            liveExecTool || liveTaskActive -> 2
            liveSpeaking -> 3
            liveConnState == LiveConnectionState.CONNECTED && !liveMuted -> 1
            liveConnState == LiveConnectionState.CONNECTING -> 2
            else -> 0
        }
    } else {
        when {
            isListening -> 1
            isAnyStreaming -> 2
            isSpeaking -> 3
            else -> 0
        }
    }
    val effectiveVoiceLevel = if (isLiveDiveActive) {
        maxOf(liveInputLvl, liveOutputLvl).coerceIn(0f, 1f)
    } else {
        rmsLevel.coerceIn(0f, 1f)
    }

    var isDraggingStar by remember { mutableStateOf(false) }
    var isOverDismissTarget by remember { mutableStateOf(false) }
    var starCenterInWindow by remember { mutableStateOf(Offset.Zero) }
    var dismissCenterInWindow by remember { mutableStateOf(Offset.Zero) }
    var overlayContainerSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }

    val bubbleMode = when {
        isDraggingStar || hideOverlayForCapture -> StarBubbleMode.Hidden
        isLiveDiveActive && liveExecTool -> StarBubbleMode.ExecutingAction(liveToolLabel ?: liveStatusText.takeIf { it.isNotBlank() })
        isLiveDiveActive && liveSpeaking -> {
            val latestModelLine = liveTranscript.lastOrNull { !it.isUser }?.text.orEmpty()
            if (latestModelLine.isNotBlank()) StarBubbleMode.Speaking(latestModelLine) else StarBubbleMode.Thinking
        }
        isLiveDiveActive && (liveConnState == LiveConnectionState.CONNECTING || (liveTaskActive && !liveExecTool)) ->
            StarBubbleMode.Thinking
        isLiveDiveActive && liveConnState == LiveConnectionState.CONNECTED && !liveMuted ->
            StarBubbleMode.Listening(liveInputLvl.coerceIn(0f, 1f))
        !isLiveDiveActive && isListening -> StarBubbleMode.Listening(rmsLevel.coerceIn(0f, 1f))
        !isLiveDiveActive && isAnyStreaming -> StarBubbleMode.Thinking
        !isLiveDiveActive && isSpeaking -> StarBubbleMode.Speaking("Отвечаю...")
        else -> StarBubbleMode.Hidden
    }

    val dismissScale by animateFloatAsState(
        targetValue = if (isOverDismissTarget) 1.22f else 1.0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "dismissTargetScale"
    )
    val dismissBgColor by animateColorAsState(
        targetValue = if (isOverDismissTarget) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.96f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "dismissTargetBg"
    )
    val dismissIconColor by animateColorAsState(
        targetValue = if (isOverDismissTarget) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 160),
        label = "dismissTargetFg"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { overlayContainerSize = it }
            .graphicsLayer { alpha = if (hideOverlayForCapture) 0f else 1f }
    ) {
        AnimatedVisibility(
            visible = isDraggingStar,
            enter = fadeIn(tween(150)) + scaleIn(
                initialScale = 0.7f,
                animationSpec = spring(dampingRatio = 0.76f, stiffness = 460f)
            ) + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.7f) + slideOutVertically(targetOffsetY = { it / 2 }),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 28.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = dismissBgColor,
                shadowElevation = if (isOverDismissTarget) 10.dp else 6.dp,
                modifier = Modifier
                    .size(64.dp)
                    .graphicsLayer {
                        scaleX = dismissScale
                        scaleY = dismissScale
                    }
                    .onGloballyPositioned { coords ->
                        val b = coords.boundsInWindow()
                        dismissCenterInWindow = Offset(
                            (b.left + b.right) * 0.5f,
                            (b.top + b.bottom) * 0.5f
                        )
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Закрыть",
                        tint = dismissIconColor,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = 92.dp)
                .offset { IntOffset(starOffsetX.roundToInt(), starOffsetY.roundToInt()) }
                .size(144.dp)
                .onGloballyPositioned { coords ->
                    val b = coords.boundsInWindow()
                    val center = Offset((b.left + b.right) * 0.5f, (b.top + b.bottom) * 0.5f)
                    starCenterInWindow = center
                    if (isDraggingStar && dismissCenterInWindow != Offset.Zero) {
                        val dist = hypot(
                            center.x - dismissCenterInWindow.x,
                            center.y - dismissCenterInWindow.y
                        )
                        val nowOver = dist <= dismissRadiusPx
                        if (nowOver != isOverDismissTarget) {
                            isOverDismissTarget = nowOver
                            if (nowOver) NimbusHaptics.confirm(context)
                        }
                    }
                    onMinimizedTouchBoundsChanged(
                        android.graphics.Rect(
                            (b.left + touchInsetPx).roundToInt().coerceAtLeast(0),
                            (b.top + touchInsetPx).roundToInt().coerceAtLeast(0),
                            (b.right - touchInsetPx).roundToInt().coerceAtLeast(1),
                            (b.bottom - touchInsetPx).roundToInt().coerceAtLeast(1)
                        )
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Hero3DBadge(
                modifier = Modifier.fillMaxSize(),
                modelAssetPath = "models/gemini_star.binobj",
                isActiveSpin = starStateCode == 2,
                starState = starStateCode,
                voiceLevel = effectiveVoiceLevel,
                canvasScale = 1.90f,
                onTap = {
                    if (isLiveDiveActive) {
                        NimbusHaptics.tick(context)
                        when {
                            liveSpeaking || liveExecTool || liveTaskActive -> liveClient.interruptModel()
                            liveConnState != LiveConnectionState.CONNECTED &&
                                liveConnState != LiveConnectionState.CONNECTING -> onStartLiveDiveAgent()
                            else -> {
                                // Keep microphone active natively — no accidental mute on tap
                                liveClient.setMuted(false)
                            }
                        }
                    } else {
                        when {
                            isListening -> onStopListening()
                            isSpeaking -> onStopSpeaking()
                            else -> {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    if (!onStartLiveDiveAgent()) {
                                        onStartOverlayVoice()
                                    }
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
                        }
                    }
                },
                onDoubleTap = {
                    NimbusHaptics.confirm(context)
                    onExpandFromStar()
                },
                onDragMove = { dx, dy ->
                    onStarOffsetDelta(dx, dy)
                },
                onDragStateChanged = { dragging ->
                    if (dragging) {
                        isDraggingStar = true
                    } else {
                        val shouldDismiss = isOverDismissTarget
                        isDraggingStar = false
                        isOverDismissTarget = false
                        if (shouldDismiss) {
                            NimbusHaptics.send(context)
                            onDismissFromStar()
                        }
                    }
                }
            )

        }
        StarStatusBubble(
            mode = bubbleMode,
            starCenterInWindow = starCenterInWindow,
            containerSize = overlayContainerSize
        )
        AiCursorOverlay(
            primaryColor = colorPrimary,
            secondaryColor = colorTertiary
        )
    }
}

@Composable
private fun OverlayFloatingActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    alignment: Alignment,
    horizontalPaddingDp: Float,
    coreSurfaceColor: Color,
    sheenColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPaddingDp.dp)
            .padding(bottom = 8.dp),
        contentAlignment = alignment
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .geminiSoftContainer(
                    coreColor = coreSurfaceColor,
                    sheenColor = sheenColor,
                    cornerRadiusDp = 999f
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 9.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun OverlayResponseCard(
    turns: List<OverlayTurn>,
    isAnyStreaming: Boolean,
    copiedTurnId: Long?,
    coreSurfaceColor: Color,
    sheenColor: Color,
    colorPrimary: Color,
    onCopy: (OverlayTurn) -> Unit,
    onShare: (OverlayTurn) -> Unit,
    onReset: () -> Unit,
    onMinimize: () -> Unit,
    onOpenInChat: () -> Unit,
    onRetry: (OverlayTurn) -> Unit
) {
    val scrollState = rememberScrollState()
    val lastTurn = turns.lastOrNull()

    LaunchedEffect(lastTurn?.responseText?.length, lastTurn?.thoughts?.length, turns.size) {
        if (isAnyStreaming) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(28.dp))
            .geminiSoftContainer(
                coreColor = coreSurfaceColor,
                sheenColor = sheenColor,
                cornerRadiusDp = 28f
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                turns.forEachIndexed { idx, turn ->
                    OverlayTurnItem(
                        turn = turn,
                        showPromptHeader = turns.size > 1 && idx > 0,
                        onRetry = { onRetry(turn) }
                    )
                }
            }

            // Sleek bottom action bar matching 8651.mp4 (00:01-00:04, 00:14-00:15)
            AnimatedVisibility(
                visible = !isAnyStreaming && lastTurn != null && lastTurn.responseText.isNotBlank(),
                enter = fadeIn(tween(180)) + expandVertically(expandFrom = Alignment.Top),
                exit = fadeOut(tween(100))
            ) {
                val turn = lastTurn ?: return@AnimatedVisibility
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onCopy(turn) }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (copiedTurnId == turn.id) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Копировать",
                            tint = if (copiedTurnId == turn.id) colorPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = { onShare(turn) }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Поделиться",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onReset, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Новый запрос",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onMinimize, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Свернуть в 3D-звезду",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Surface(
                        onClick = onOpenInChat,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "В чат",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayTurnItem(
    turn: OverlayTurn,
    showPromptHeader: Boolean,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showPromptHeader) {
            Text(
                text = turn.userPrompt,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (turn.thoughts.isNotBlank() || turn.taskSteps.isNotEmpty()) {
            ThinkingCard(
                thoughts = turn.thoughts,
                isStreaming = turn.isStreaming,
                taskSteps = turn.taskSteps,
                taskStatus = turn.taskStatus,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (turn.responseText.isNotBlank()) {
            MarkdownRenderer(
                content = turn.responseText,
                isStreaming = turn.isStreaming,
                modifier = Modifier.fillMaxWidth()
            )
        }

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
                        onClick = onRetry,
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

@Composable
private fun OverlayScreenContextChip(
    attachScreenToNext: Boolean,
    baseHorizontalMarginDp: Float,
    chipProgress: Float,
    morphInteriorAlpha: Float,
    coreSurfaceColor: Color,
    sheenColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = baseHorizontalMarginDp.dp)
            .padding(bottom = 12.dp)
            .graphicsLayer {
                alpha = chipProgress.coerceIn(0f, 1f) * morphInteriorAlpha
                translationY = (1f - chipProgress) * 16f
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(24.dp))
                .geminiSoftContainer(
                    coreColor = if (attachScreenToNext) MaterialTheme.colorScheme.primaryContainer else coreSurfaceColor,
                    sheenColor = sheenColor,
                    cornerRadiusDp = 24f
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (attachScreenToNext) Icons.Rounded.Check else Icons.Outlined.Screenshot,
                    contentDescription = null,
                    tint = if (attachScreenToNext) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(19.dp)
                )
                Text(
                    text = if (attachScreenToNext) "Экран прикреплён" else "Спросить об этом экране",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = if (attachScreenToNext) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun OverlayComposerPill(
    inputText: String,
    onInputTextChange: (String) -> Unit,
    hasTurns: Boolean,
    isWaitingFirstToken: Boolean,
    isAnyStreaming: Boolean,
    attachedMediaUris: List<Uri>,
    onRemoveAttachedMedia: (Uri) -> Unit,
    onAddAttachedMedia: (Uri) -> Unit,
    quickMediaItems: List<QuickMediaEntry>,
    onToggleAttachSheet: () -> Unit,
    onHoldingQuickMediaChange: (Boolean) -> Unit,
    onHoveredMediaIndexChange: (Int?) -> Unit,
    onHoveringAllMediaChange: (Boolean) -> Unit,
    isListening: Boolean,
    partialTranscript: String,
    rmsLevel: Float,
    attachScreenToNext: Boolean,
    morphHorizontalMarginDp: Float,
    morphExtraHeightDp: Dp,
    morphCornerRadiusDp: Float,
    morphInteriorAlpha: Float,
    coreSurfaceColor: Color,
    sheenColor: Color,
    colorPrimary: Color,
    dragOffsetPx: Animatable<Float, *>,
    dismissThresholdPx: Float,
    expandHandoffThresholdPx: Float,
    onSmoothDismiss: () -> Unit,
    onExpandToChat: () -> Unit,
    onPickPhotosFallback: () -> Unit,
    onRequestMediaPermission: (() -> Unit)?,
    onSubmit: () -> Unit,
    onStopStreaming: () -> Unit,
    onMicClick: () -> Unit,
    onVoiceControlClick: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestQuickMediaItems by rememberUpdatedState(quickMediaItems)
    val latestHasAttachments by rememberUpdatedState(attachedMediaUris.isNotEmpty())
    val latestOnToggleAttach by rememberUpdatedState(onToggleAttachSheet)
    val latestOnExpandToChat by rememberUpdatedState(onExpandToChat)
    val latestOnPickPhotosFallback by rememberUpdatedState(onPickPhotosFallback)
    val latestOnAddAttachedMedia by rememberUpdatedState(onAddAttachedMedia)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = morphHorizontalMarginDp.dp)
            .heightIn(min = 74.dp + morphExtraHeightDp)
            .clip(RoundedCornerShape(morphCornerRadiusDp.dp))
            .geminiSoftContainer(
                coreColor = coreSurfaceColor,
                sheenColor = sheenColor,
                cornerRadiusDp = morphCornerRadiusDp
            )
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        val current = dragOffsetPx.value
                        when {
                            current > dismissThresholdPx -> onSmoothDismiss()
                            current < -expandHandoffThresholdPx -> latestOnExpandToChat()
                            else -> {
                                scope.launch {
                                    dragOffsetPx.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.76f, stiffness = 440f)
                                    )
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            dragOffsetPx.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(dampingRatio = 0.76f, stiffness = 440f)
                            )
                        }
                    },
                    onVerticalDrag = { _, dragAmount ->
                        val next = (dragOffsetPx.value + dragAmount).coerceIn(
                            -expandHandoffThresholdPx * 1.45f,
                            dismissThresholdPx * 2.2f
                        )
                        scope.launch { dragOffsetPx.snapTo(next) }
                    }
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 12.dp, start = 14.dp, end = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .width(32.dp)
                    .height(2.5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f))
            )

            Spacer(modifier = Modifier.height(8.dp))

            AnimatedVisibility(visible = attachedMediaUris.isNotEmpty() && morphInteriorAlpha > 0.2f) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(attachedMediaUris, key = { it.toString() }) { uri ->
                        Box(modifier = Modifier.size(54.dp)) {
                            AsyncImage(
                                model = uri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .clickable { onRemoveAttachedMedia(uri) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Удалить",
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = morphInteriorAlpha },
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isWaitingFirstToken) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    val quickUp = withTimeoutOrNull(220L) {
                                        waitForUpOrCancellation()
                                    }
                                    if (quickUp != null) {
                                        NimbusHaptics.tap(context)
                                        latestOnToggleAttach()
                                        return@awaitEachGesture
                                    }

                                    if (!hasAnyOverlayMediaPermission(context)) {
                                        if (onRequestMediaPermission != null) {
                                            onRequestMediaPermission()
                                        } else {
                                            latestOnPickPhotosFallback()
                                        }
                                        return@awaitEachGesture
                                    }

                                    onHoldingQuickMediaChange(true)
                                    onHoveredMediaIndexChange(null)
                                    onHoveringAllMediaChange(false)
                                    NimbusHaptics.confirm(context)

                                    var lastHovered: Int? = null
                                    var lastAll = false

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull() ?: break
                                        change.consume()

                                        val dxDp = change.position.x.toDp().value
                                        val dyDp = change.position.y.toDp().value + (if (latestHasAttachments) 64f else 0f)
                                        val curItems = latestQuickMediaItems

                                        val nowAll = dyDp < -104f
                                        val nowIdx = if (!nowAll && dyDp in -104f..-8f && dxDp >= -14f && curItems.isNotEmpty()) {
                                            ((dxDp + 8f) / 72f).toInt().coerceIn(0, curItems.lastIndex)
                                        } else {
                                            null
                                        }

                                        if (nowIdx != lastHovered || nowAll != lastAll) {
                                            if (nowIdx != null || nowAll) NimbusHaptics.tick(context)
                                            lastHovered = nowIdx
                                            lastAll = nowAll
                                            onHoveredMediaIndexChange(nowIdx)
                                            onHoveringAllMediaChange(nowAll)
                                        }

                                        if (!change.pressed) {
                                            onHoldingQuickMediaChange(false)
                                            onHoveredMediaIndexChange(null)
                                            onHoveringAllMediaChange(false)
                                            if (lastAll) {
                                                latestOnPickPhotosFallback()
                                            } else if (lastHovered != null && lastHovered in curItems.indices) {
                                                latestOnAddAttachedMedia(curItems[lastHovered].uri)
                                            }
                                            break
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Вложения и инструменты",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))
                } else {
                    Spacer(modifier = Modifier.width(10.dp))
                }

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    when {
                        isWaitingFirstToken -> {
                            Text(
                                text = "Подождите...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                            )
                        }
                        isListening -> {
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
                        }
                        else -> {
                            BasicTextField(
                                value = inputText,
                                onValueChange = onInputTextChange,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(colorPrimary),
                                maxLines = 4,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (inputText.isNotBlank() || attachedMediaUris.isNotEmpty() || attachScreenToNext) {
                                            onSubmit()
                                        }
                                    }
                                ),
                                decorationBox = { innerTextField ->
                                    if (inputText.isEmpty()) {
                                        Text(
                                            text = if (!hasTurns) "Спросить Nimbus" else "Спросить Nimbus",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f)
                                        )
                                    }
                                    innerTextField()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                OverlayTrailingActionButton(
                    isAnyStreaming = isAnyStreaming,
                    canSend = inputText.isNotBlank() || attachedMediaUris.isNotEmpty(),
                    isListening = isListening,
                    rmsLevel = rmsLevel,
                    colorPrimary = colorPrimary,
                    onSubmit = onSubmit,
                    onStopStreaming = onStopStreaming,
                    onMicClick = onMicClick,
                    onVoiceControlClick = onVoiceControlClick
                )
            }
        }
    }
}

private val OverlayVoiceControlIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "OverlayVoiceControl",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        // Speaking profile silhouette matching Gemini overlay voice-control icon
        path(
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(9.2f, 5.2f)
            curveTo(10.8f, 6.2f, 11.4f, 7.6f, 11.1f, 9.1f)
            lineTo(12.2f, 10.9f)
            curveTo(12.5f, 11.4f, 12.2f, 12.0f, 11.6f, 12.1f)
            lineTo(10.8f, 12.2f)
            lineTo(10.8f, 13.7f)
            curveTo(10.8f, 14.5f, 10.2f, 15.1f, 9.4f, 15.2f)
            lineTo(8.3f, 15.3f)
            lineTo(8.3f, 17.0f)
            curveTo(8.3f, 18.2f, 7.2f, 19.0f, 5.8f, 18.8f)
            lineTo(4.2f, 18.4f)
        }
        // Inner voice wave arc
        path(
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(15.2f, 9.2f)
            curveTo(16.6f, 10.4f, 16.6f, 13.4f, 15.2f, 14.8f)
        }
        // Outer voice wave arc
        path(
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(18.0f, 7.0f)
            curveTo(20.4f, 9.4f, 20.4f, 14.6f, 18.0f, 17.0f)
        }
    }.build()
}

@Composable
private fun OverlayTrailingActionButton(
    isAnyStreaming: Boolean,
    canSend: Boolean,
    isListening: Boolean,
    rmsLevel: Float,
    colorPrimary: Color,
    onSubmit: () -> Unit,
    onStopStreaming: () -> Unit,
    onMicClick: () -> Unit,
    onVoiceControlClick: () -> Unit
) {
    val mode = when {
        isAnyStreaming -> 2
        canSend -> 1
        else -> 0
    }
    AnimatedContent(
        targetState = mode,
        transitionSpec = {
            (scaleIn(spring(dampingRatio = 0.78f, stiffness = 500f)) + fadeIn(tween(120))) togetherWith
                (scaleOut(tween(90)) + fadeOut(tween(90)))
        },
        label = "overlay_trailing_btn"
    ) { target ->
        when (target) {
            2 -> {
                Surface(
                    onClick = onStopStreaming,
                    shape = CircleShape,
                    color = colorPrimary,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Остановить",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            1 -> {
                Surface(
                    onClick = onSubmit,
                    shape = CircleShape,
                    color = colorPrimary,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = "Отправить",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
            else -> {
                val micScale by animateFloatAsState(
                    targetValue = if (isListening) (1.0f + (rmsLevel / 120f).coerceIn(0f, 0.08f)) else 1.0f,
                    animationSpec = tween(durationMillis = 90),
                    label = "mic_pulse"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .graphicsLayer {
                                scaleX = micScale
                                scaleY = micScale
                            }
                            .clip(CircleShape)
                            .background(if (isListening) colorPrimary else Color.Transparent)
                            .clickable(onClick = onMicClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = if (isListening) "Остановить запись" else "Голосовой ввод",
                            tint = if (isListening) MaterialTheme.colorScheme.onPrimary else Color.White.copy(alpha = 0.90f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onVoiceControlClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = OverlayVoiceControlIcon,
                            contentDescription = "Голосовое управление",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayAttachSheet(
    visible: Boolean,
    selectedToolMode: Int?,
    personalAiEnabled: Boolean,
    shizukuAiEnabled: Boolean = false,
    mapsEnabled: Boolean,
    modifier: Modifier = Modifier,
    onTogglePersonalIntelligence: (Boolean) -> Unit,
    onToggleShizukuAi: (Boolean) -> Unit = {},
    onLaunchAction: (String) -> Unit,
    onSelectTool: (Int) -> Unit
) {
    val attachRowState = rememberLazyListState()
    LaunchedEffect(visible) {
        if (visible) {
            attachRowState.scrollToItem(0)
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { it },
            animationSpec = tween(durationMillis = 280, easing = EmphasizedDecelerateEasing)
        ) + fadeIn(tween(180)),
        exit = slideOutVertically(
            targetOffsetY = { it },
            animationSpec = tween(durationMillis = 180, easing = EmphasizedAccelerateEasing)
        ) + fadeOut(tween(150)),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 42.dp, topEnd = 42.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 10.dp)
                        .width(54.dp)
                        .height(4.5.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
                )
                NimbusAttachSheetContent(
                    selectedToolMode = selectedToolMode,
                    personalIntelligenceEnabled = personalAiEnabled,
                    onTogglePersonalIntelligence = onTogglePersonalIntelligence,
                    shizukuAiEnabled = shizukuAiEnabled,
                    onToggleShizukuAi = onToggleShizukuAi,
                    onPickPhotos = { onLaunchAction("pick_photos") },
                    onTakePhoto = { onLaunchAction("take_photo") },
                    onPickFiles = { onLaunchAction("pick_files") },
                    onPickDrive = { onLaunchAction("pick_drive") },
                    mapsEnabled = mapsEnabled,
                    applyNavigationBarsPadding = true,
                    tileRowState = attachRowState,
                    onSelectTool = onSelectTool
                )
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


/**
 * Lively dot-assembly & ambient floating particle field around the overlay input pill:
 * particles converge inward as the panel reveals, then softly orbit/drift around its perimeter.
 */
/**
 * Direct GPU AGSL materialization shader applied to the overlay panel itself via RenderEffect:
 * disperses the panel's own pixels into fine shimmering micro-grain at uProgress = 0 and
 * smoothly condenses them into the crisp frosted surface as uProgress -> 1.
 */
private const val PANEL_MATERIALIZE_AGSL = """
uniform shader composable;
uniform float2 uResolution;
uniform float uProgress;

float hash21(float2 p) {
    p = fract(p * float2(127.1, 311.7));
    p += dot(p, p + 34.5);
    return fract(p.x * p.y);
}

half4 main(float2 fragCoord) {
    float p = clamp(uProgress, 0.0, 1.0);
    float inv = 1.0 - p;
    float disperse = inv * inv;

    // Fine 3.5px micro-grain cells that condense inward into the actual panel surface
    float2 cell = floor(fragCoord / 3.5);
    float h1 = hash21(cell);
    float h2 = hash21(cell + 19.37);
    float angle = h1 * 6.28318;
    float mag = (6.0 + h2 * 26.0) * disperse;
    float2 offset = float2(cos(angle) * mag * 0.72, sin(angle) * mag * 0.55 + disperse * 18.0);

    float2 sampleCoord = clamp(fragCoord + offset, float2(0.0), uResolution - float2(1.0));
    half4 col = composable.eval(sampleCoord);

    // Soft per-grain condensation threshold so pixels smoothly materialize without harsh pop
    float grainReveal = smoothstep(h2 * 0.42, h2 * 0.42 + 0.52, p);
    float shimmer = 1.0 + disperse * 0.22 * h1;
    half a = half(float(col.a) * grainReveal);
    return half4(col.rgb * half(shimmer * grainReveal), a);
}
"""
