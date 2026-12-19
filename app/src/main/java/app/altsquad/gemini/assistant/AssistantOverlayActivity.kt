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
import app.altsquad.gemini.data.CookieVault
import app.altsquad.gemini.data.LocalChatStore
import app.altsquad.gemini.data.TaskStep
import app.altsquad.gemini.network.GeminiWebClient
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

    val webClient = remember(context) { GeminiWebClient(CookieVault(context.applicationContext)) }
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
                animationSpec = tween(durationMillis = 620, easing = EmphasizedDecelerateEasing)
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
    }

    fun smoothDismiss() {
        if (isDismissing) return
        isDismissing = true
        AiCursorController.hide()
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

    fun buildShizukuRulesBlock(
        hasScreenAttachment: Boolean,
        screenRes: Pair<Int, Int>?,
        foregroundActivity: String?,
        uiSummary: String?
    ): String {
        val resLine = screenRes?.let { (w, h) ->
            " Физическое разрешение экрана: ${w}x${h} (координаты input tap/swipe ТОЛЬКО в физических пикселях ${w}x${h}, НЕ в масштабе сжатого скриншота!)."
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
            appendLine("На клиенте Nimbus работает Shizuku (ADB shell). $visionLine$resLine$fgLine$uiLine")
            appendLine("Правила агента:")
            appendLine("1) Если нужно действие на телефоне — выведи на отдельной строке [[SHIZUKU:команда]] без префикса adb shell.")
            appendLine("2) Выполняй ПО ОДНОМУ UI-шагу за раз (НЕ объединяй monkey/am start с input tap через && — дождись свежего скриншота и новых координат после открытия экрана!). Объединять через && можно только не-UI команды чтения (wm size && dumpsys).")
            appendLine("3) Для нажатий ВСЕГДА бери точные физические координаты (X,Y) из списка элементов выше. Если нужной кнопки нет — прокрути экран (input swipe) или нажми Back (input keyevent 4).")
            appendLine("4) Поиск пакетов: pm list packages -3 | grep -i <имя>. Запуск: monkey -p <package> -c android.intent.category.LAUNCHER 1 или am start -a android.intent.action.VIEW -d <url>.")
            appendLine("5) input text работает только с ASCII (пробелы заменяй на %s). Для настроек предпочитай прямые команды settings put / cmd.")
            appendLine("6) ЗАПРЕЩЕНО выдумывать успех: сообщай «готово» только если свежий скриншот и активное окно реально подтверждают результат. Без тегов [cite: ...].")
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
        previousUiHash: Int? = null
    ) {
        val prompt = rawPrompt.trim().ifEmpty {
            when {
                includeScreenshot -> "Кратко объясни, что на этом экране."
                mediaUrisSnapshot.isNotEmpty() -> "Что на этом изображении?"
                else -> return
            }
        }

        activeStreamJob?.cancel()
        inputText = ""
        showAttachSheet = false
        attachScreenToNext = false
        attachedMediaUris = emptyList()
        val shouldSpeak = speakReply
        speakNextReply = shouldSpeak
        ttsController.stop()
        NimbusHaptics.send(context)

        val turnId = System.currentTimeMillis()
        turns = turns + OverlayTurn(
            id = turnId,
            userPrompt = prompt,
            attachedScreen = includeScreenshot,
            attachedMediaCount = mediaUrisSnapshot.size,
            isStreaming = true
        )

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

                var effectivePrompt = prompt
                var initialUiHash = previousUiHash
                if (shizukuStepCount == 0 && shizukuAiEnabled &&
                    shizukuBridge.refreshStatus() == app.altsquad.gemini.shizuku.ShizukuStatus.READY
                ) {
                    var hasScreenAttachment = uploadedAttachments.any {
                        it.second.endsWith(".jpg", true) || it.second.endsWith(".png", true)
                    }
                    val liveScreenBytes = if (!hasScreenAttachment) {
                        shizukuBridge.captureScreenJpeg(maxWidth = 720, quality = 72)
                    } else null
                    val screenRes = shizukuBridge.getScreenResolution()
                    val fgActivity = shizukuBridge.getForegroundActivity()
                    val uiSummary = shizukuBridge.dumpUiElementsSummary()
                    initialUiHash = (fgActivity.orEmpty() + "|" + uiSummary.orEmpty()).hashCode()
                    if (liveScreenBytes != null) {
                        val uploadedScreen = withContext(Dispatchers.IO) {
                            webClient.uploadFile(liveScreenBytes, "screen_now.jpg", "image/jpeg")
                        }.getOrNull()
                        if (uploadedScreen != null) {
                            uploadedAttachments += (uploadedScreen to "screen_now.jpg")
                            hasScreenAttachment = true
                        }
                    }
                    effectivePrompt = buildString {
                        append(buildShizukuRulesBlock(hasScreenAttachment, screenRes, fgActivity, uiSummary))
                        appendLine()
                        append(prompt)
                    }
                }

                var receivedText = false
                var finalResponseText = ""
                webClient.streamGenerate(
                    prompt = effectivePrompt,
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
                    if (shizukuCmds.isNotEmpty() && shizukuStepCount < 12) {
                        val combinedCmd = shizukuCmds.joinToString(" && ")
                            .replace(Regex("""^adb\s+shell\s+""", RegexOption.IGNORE_CASE), "")
                            .trim()
                        val repeatedStreak = previousCommands.takeLast(2).count { it == combinedCmd }
                        if (repeatedStreak >= 2) {
                            val cleanReply = finalResponseText.replace(shizukuRegex, "").trim()
                            turns = turns.map { t ->
                                if (t.id == turnId) {
                                    t.copy(
                                        responseText = cleanReply.ifBlank {
                                            "Остановил цикл: команда `$combinedCmd` повторялась без изменения экрана."
                                        },
                                        isStreaming = false
                                    )
                                } else t
                            }
                        } else {
                            val cleanReply = finalResponseText.replace(shizukuRegex, "").trim()
                            turns = turns.map { t ->
                                if (t.id == turnId) t.copy(responseText = cleanReply.ifBlank { "Выполняю через Shizuku: $combinedCmd" }, isStreaming = false) else t
                            }
                            scope.launch {
                                val needsUiPassThrough = isUiInteractionCommand(combinedCmd)
                                if (needsUiPassThrough && !isMinimizedToStar) {
                                    isMinimizedToStar = true
                                    delay(240)
                                }
                                AiCursorController.triggerFromShellCommand(combinedCmd)
                                val recorded = shizukuBridge.runShellWithScreenRecord(combinedCmd, timeoutSeconds = 14L)
                                val outText = recorded.output.take(3000)
                                val newUiHash = (recorded.foregroundActivity.orEmpty() + "|" + recorded.uiSummary.orEmpty()).hashCode()
                                val uiUnchanged = needsUiPassThrough && initialUiHash != null && newUiHash == initialUiHash
                                val sameAsPrev = previousCommands.lastOrNull() == combinedCmd
                                val screenRes = shizukuBridge.getScreenResolution()
                                val mediaPair = if (recorded.mediaBytes != null && recorded.mediaFileName != null && recorded.mediaMimeType != null) {
                                    withContext(Dispatchers.IO) {
                                        webClient.uploadFile(recorded.mediaBytes, recorded.mediaFileName, recorded.mediaMimeType)
                                    }.getOrNull()?.let { url -> url to recorded.mediaFileName }
                                } else null
                                submitInlinePrompt(
                                    rawPrompt = buildString {
                                        appendLine("[Вывод Shizuku ADB — шаг ${shizukuStepCount + 1}/12]")
                                        appendLine("Команда: `$combinedCmd`")
                                        if (!recorded.foregroundActivity.isNullOrBlank()) {
                                            appendLine("Активное окно: ${recorded.foregroundActivity}")
                                        }
                                        screenRes?.let { (w, h) ->
                                            appendLine("Физическое разрешение: ${w}x${h} (используй только эти физические X,Y)")
                                        }
                                        appendLine("Результат:")
                                        appendLine("```")
                                        appendLine(outText)
                                        appendLine("```")
                                        if (!recorded.uiSummary.isNullOrBlank()) {
                                            appendLine("Элементы экрана (точные физические X,Y): ${recorded.uiSummary}")
                                        }
                                        if (uiUnchanged || sameAsPrev) {
                                            appendLine("[ВНИМАНИЕ: Экран/UI не изменился после прошлой команды! НЕ повторяй ту же команду. Выбери другой элемент по координатам выше, прокрути экран (input swipe), нажми Back (input keyevent 4) или честно скажи пользователю, что застрял.]")
                                        }
                                        if (mediaPair != null) {
                                            append("К сообщению прикреплён свежий скриншот после команды. Делай ПО ОДНОМУ UI-шагу за раз через [[SHIZUKU:...]] (точные X,Y из списка выше). Если задача реально подтверждена на скриншоте — ответь кратко, без команд и тегов [cite: ...].")
                                        } else {
                                            append("Ответь кратко по реальному результату, без выдумок, команд и тегов [cite: ...].")
                                        }
                                    },
                                    includeScreenshot = false,
                                    mediaUrisSnapshot = emptyList(),
                                    speakReply = shouldSpeak,
                                    extraUploadedAttachments = listOfNotNull(mediaPair),
                                    shizukuStepCount = shizukuStepCount + 1,
                                    previousCommands = (previousCommands + combinedCmd).takeLast(6),
                                    previousUiHash = newUiHash
                                )
                            }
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
                        append(buildShizukuRulesBlock(hasScreenAttachment, screenRes, fgActivity, uiSummary))
                        appendLine()
                        append("Прослушай голосовое сообщение и ответь кратко, естественно и по делу на том же языке.")
                    }
                } else {
                    "Прослушай голосовое сообщение пользователя и ответь кратко, естественно и по делу на том же языке (без тегов [cite: ...])."
                }
                var receivedText = false
                var finalResponseText = ""
                webClient.streamGenerate(
                    prompt = audioPromptText,
                    cid = sessionCid,
                    rid = sessionRid,
                    rcid = sessionRcid,
                    model = null,
                    uploadedAttachments = baseAttachments,
                    isTemporaryChat = false,
                    featureMode = selectedToolMode,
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
                    if (shizukuCmds.isNotEmpty()) {
                        val combinedCmd = shizukuCmds.joinToString(" && ")
                            .replace(Regex("""^adb\s+shell\s+""", RegexOption.IGNORE_CASE), "")
                            .trim()
                        val cleanReply = finalResponseText.replace(shizukuRegex, "").trim()
                        turns = turns.map { t ->
                            if (t.id == turnId) t.copy(responseText = cleanReply.ifBlank { "Выполняю через Shizuku: $combinedCmd" }, isStreaming = false) else t
                        }
                        scope.launch {
                            val needsUiPassThrough = isUiInteractionCommand(combinedCmd)
                            if (needsUiPassThrough && !isMinimizedToStar) {
                                isMinimizedToStar = true
                                delay(240)
                            }
                            AiCursorController.triggerFromShellCommand(combinedCmd)
                            val recorded = shizukuBridge.runShellWithScreenRecord(combinedCmd, timeoutSeconds = 14L)
                            val outText = recorded.output.take(3000)
                            val newUiHash = (recorded.foregroundActivity.orEmpty() + "|" + recorded.uiSummary.orEmpty()).hashCode()
                            val uiUnchanged = needsUiPassThrough && initialAudioUiHash != null && newUiHash == initialAudioUiHash
                            val curRes = shizukuBridge.getScreenResolution()
                            val mediaPair = if (recorded.mediaBytes != null && recorded.mediaFileName != null && recorded.mediaMimeType != null) {
                                withContext(Dispatchers.IO) {
                                    webClient.uploadFile(recorded.mediaBytes, recorded.mediaFileName, recorded.mediaMimeType)
                                }.getOrNull()?.let { url -> url to recorded.mediaFileName }
                            } else null
                            submitInlinePrompt(
                                rawPrompt = buildString {
                                    appendLine("[Вывод Shizuku ADB — шаг 1/12]")
                                    appendLine("Команда: `$combinedCmd`")
                                    if (!recorded.foregroundActivity.isNullOrBlank()) {
                                        appendLine("Активное окно: ${recorded.foregroundActivity}")
                                    }
                                    curRes?.let { (w, h) ->
                                        appendLine("Физическое разрешение: ${w}x${h} (используй только эти физические X,Y)")
                                    }
                                    appendLine("Результат:")
                                    appendLine("```")
                                    appendLine(outText)
                                    appendLine("```")
                                    if (!recorded.uiSummary.isNullOrBlank()) {
                                        appendLine("Элементы экрана (точные физические X,Y): ${recorded.uiSummary}")
                                    }
                                    if (uiUnchanged) {
                                        appendLine("[ВНИМАНИЕ: Экран/UI не изменился после прошлой команды! НЕ повторяй ту же команду. Попробуй другой элемент, прокрути экран или сообщи пользователю.]")
                                    }
                                    if (mediaPair != null) {
                                        append("К сообщению прикреплён свежий скриншот после команды. Делай ПО ОДНОМУ UI-шагу за раз через [[SHIZUKU:...]] (точные X,Y из списка выше). Если задача реально подтверждена на скриншоте — ответь кратко, без команд и тегов [cite: ...].")
                                    } else {
                                        append("Ответь кратко по реальному результату, без выдумок, команд и тегов [cite: ...].")
                                    }
                                },
                                includeScreenshot = false,
                                mediaUrisSnapshot = emptyList(),
                                speakReply = shouldSpeak,
                                extraUploadedAttachments = listOfNotNull(mediaPair),
                                shizukuStepCount = 1,
                                previousCommands = listOf(combinedCmd),
                                previousUiHash = newUiHash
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
            startOverlayVoice(speakReply = isMinimizedToStar, forceDirectAudio = isMinimizedToStar)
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
        if (LocalOnBackPressedDispatcherOwner.current != null) {
            BackHandler(enabled = true) {
                // Do not close the floating 3D star on Back gesture; drag it onto the bottom X to dismiss
            }
        }

        val touchInsetPx = with(density) { 10.dp.toPx() }
        val dismissRadiusPx = with(density) { 82.dp.toPx() }
        val starStateCode = when {
            isListening -> 1
            isAnyStreaming -> 2
            isSpeaking -> 3
            else -> 0
        }

        var isDraggingStar by remember { mutableStateOf(false) }
        var isOverDismissTarget by remember { mutableStateOf(false) }
        var starCenterInWindow by remember { mutableStateOf(Offset.Zero) }
        var dismissCenterInWindow by remember { mutableStateOf(Offset.Zero) }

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

        Box(modifier = Modifier.fillMaxSize()) {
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
                    voiceLevel = rmsLevel,
                    canvasScale = 1.90f,
                    onTap = {
                        when {
                            isListening -> voiceController.stopListening()
                            isSpeaking -> ttsController.stop()
                            else -> {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    startOverlayVoice(speakReply = true, forceDirectAudio = true)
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
                    },
                    onDoubleTap = {
                        NimbusHaptics.confirm(context)
                        onMinimizedTouchBoundsChanged(null)
                        isMinimizedToStar = false
                    },
                    onDragMove = { dx, dy ->
                        starOffsetX += dx
                        starOffsetY += dy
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
                        }
                    }
                )
            }
            AiCursorOverlay(
                primaryColor = colorPrimary,
                secondaryColor = colorTertiary
            )
        }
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
                    // Silky crossfade as the assembling dots settle into the panel (0.24..0.74)
                    val panelReveal = ((p - 0.24f) / 0.50f).coerceIn(0f, 1f)
                    val easedReveal = panelReveal * panelReveal * (3f - 2f * panelReveal)
                    translationY = (1f - easedReveal) * (slideDistancePx * 0.22f) + dragDownPx
                    alpha = easedReveal
                    val s = 0.955f + 0.045f * easedReveal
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
                        startOverlayVoice(speakReply = true, forceDirectAudio = true)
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

        OverlayDotAssemblyField(
            enterProgress = enterProgress.value,
            pillBounds = pillBounds,
            chipBounds = if (turns.isEmpty() && !showAttachSheet && !isHoldingQuickMedia && (hasScreenshot || attachScreenToNext) && dragUpProgress < 0.08f) chipBounds else null,
            colorPrimary = colorPrimary,
            colorSecondary = colorSecondary,
            colorTertiary = colorTertiary,
            modifier = Modifier.fillMaxSize()
        )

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
private data class AssemblyDot(
    val u: Float,
    val v: Float,
    val scatterAngle: Float,
    val scatterDistFactor: Float,
    val stagger: Float,
    val radiusDp: Float,
    val toneIdx: Int
)

/**
 * Smooth one-shot dot-matrix entrance animation: crisp micro-dots converge into the exact
 * rounded-pill & screen-chip silhouettes, then dissolve completely into the appearing panel.
 * Zero particles remain once the panel has appeared (enterProgress >= 0.86f).
 */
@Composable
private fun OverlayDotAssemblyField(
    enterProgress: Float,
    pillBounds: Rect?,
    chipBounds: Rect?,
    colorPrimary: Color,
    colorSecondary: Color,
    colorTertiary: Color,
    modifier: Modifier = Modifier
) {
    val p = enterProgress.coerceIn(0f, 1f)
    // Completely hide & stop drawing once entrance finishes — zero idle particles after appearance
    if (p <= 0.005f || p >= 0.86f) return

    val pillDots = remember {
        val list = ArrayList<AssemblyDot>(110)
        val cols = 18
        val rows = 5
        var idx = 0
        for (r in 0 until rows) {
            val v = -0.80f + (r.toFloat() / (rows - 1)) * 1.60f
            for (c in 0 until cols) {
                val u = -0.94f + (c.toFloat() / (cols - 1)) * 1.88f
                val cornerX = (kotlin.math.abs(u) - 0.72f).coerceAtLeast(0f) / 0.28f
                val cornerY = kotlin.math.abs(v)
                if (cornerX * cornerX + cornerY * cornerY > 1.06f) continue

                val h1 = ((idx * 2654435761L + 17L) and 0xFFFFL).toFloat() / 65535f
                val h2 = ((idx * 1597334677L + 1013L) and 0xFFFFL).toFloat() / 65535f
                val h3 = ((idx * 3812015801L + 7919L) and 0xFFFFL).toFloat() / 65535f
                val radial = kotlin.math.abs(u) * 0.65f + kotlin.math.abs(v) * 0.35f
                list.add(
                    AssemblyDot(
                        u = u,
                        v = v,
                        scatterAngle = (h1 * 2.0 * Math.PI).toFloat(),
                        scatterDistFactor = 0.35f + h2 * 0.75f,
                        stagger = (radial * 0.22f + h3 * 0.08f).coerceIn(0f, 0.28f),
                        radiusDp = 1.15f + h2 * 0.65f,
                        toneIdx = idx % 4
                    )
                )
                idx++
            }
        }
        list
    }

    val chipDots = remember {
        val list = ArrayList<AssemblyDot>(30)
        val cols = 10
        val rows = 3
        var idx = 0
        for (r in 0 until rows) {
            val v = -0.68f + (r.toFloat() / (rows - 1)) * 1.36f
            for (c in 0 until cols) {
                val u = -0.90f + (c.toFloat() / (cols - 1)) * 1.80f
                val h1 = (((idx + 500) * 2654435761L) and 0xFFFFL).toFloat() / 65535f
                val h2 = (((idx + 500) * 1597334677L + 701L) and 0xFFFFL).toFloat() / 65535f
                list.add(
                    AssemblyDot(
                        u = u,
                        v = v,
                        scatterAngle = (h1 * 2.0 * Math.PI).toFloat(),
                        scatterDistFactor = 0.32f + h2 * 0.65f,
                        stagger = (kotlin.math.abs(u) * 0.18f + h2 * 0.08f).coerceIn(0f, 0.24f),
                        radiusDp = 1.05f + h2 * 0.50f,
                        toneIdx = idx % 3
                    )
                )
                idx++
            }
        }
        list
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        val pRect = pillBounds ?: Rect(
            left = 16.dp.toPx(),
            top = h - 98.dp.toPx(),
            right = w - 16.dp.toPx(),
            bottom = h - 34.dp.toPx()
        )
        val pCx = (pRect.left + pRect.right) * 0.5f
        val pCy = (pRect.top + pRect.bottom) * 0.5f
        val pHalfW = (pRect.width * 0.5f).coerceAtLeast(80.dp.toPx())
        val pHalfH = (pRect.height * 0.5f).coerceAtLeast(24.dp.toPx())
        val maxScatterPx = 68.dp.toPx()

        for (dot in pillDots) {
            val localP = ((p - dot.stagger * 0.48f) / (0.58f - dot.stagger * 0.28f)).coerceIn(0f, 1f)
            val inv = 1f - localP
            // Quartic ease-out for ultra-smooth deceleration into the pill shape
            val scatter = inv * inv * inv * inv

            val fadeIn = (localP * 1.6f).coerceIn(0f, 1f)
            val dissolveRaw = ((p - 0.44f) / 0.38f).coerceIn(0f, 1f)
            val dissolve = dissolveRaw * dissolveRaw * (3f - 2f * dissolveRaw)
            val dotAlpha = fadeIn * (1f - dissolve)
            if (dotAlpha <= 0.015f) continue

            val targetX = pCx + dot.u * pHalfW
            val targetY = pCy + dot.v * pHalfH

            val swirlAngle = dot.scatterAngle + scatter * 0.55f
            val dist = maxScatterPx * dot.scatterDistFactor * scatter
            val cx = targetX + kotlin.math.cos(swirlAngle).toFloat() * dist
            val cy = targetY + kotlin.math.sin(swirlAngle).toFloat() * dist + scatter * 32.dp.toPx()

            val dotColor = when (dot.toneIdx) {
                0 -> Color.White
                1 -> colorPrimary
                2 -> colorTertiary
                else -> colorSecondary
            }
            val r = dot.radiusDp.dp.toPx() * (0.72f + 0.28f * localP) * (1f - dissolve * 0.48f)
            drawCircle(
                color = dotColor.copy(alpha = (dotAlpha * 0.82f).coerceIn(0f, 1f)),
                radius = r,
                center = Offset(cx, cy)
            )
        }

        if (chipBounds != null) {
            val cCx = (chipBounds.left + chipBounds.right) * 0.5f
            val cCy = (chipBounds.top + chipBounds.bottom) * 0.5f
            val cHalfW = (chipBounds.width * 0.5f).coerceAtLeast(48.dp.toPx())
            val cHalfH = (chipBounds.height * 0.5f).coerceAtLeast(14.dp.toPx())
            val chipScatterPx = 46.dp.toPx()

            for (dot in chipDots) {
                val localP = ((p - 0.06f - dot.stagger * 0.42f) / 0.52f).coerceIn(0f, 1f)
                val inv = 1f - localP
                val scatter = inv * inv * inv * inv
                val fadeIn = (localP * 1.5f).coerceIn(0f, 1f)
                val dissolveRaw = ((p - 0.46f) / 0.36f).coerceIn(0f, 1f)
                val dissolve = dissolveRaw * dissolveRaw * (3f - 2f * dissolveRaw)
                val dotAlpha = fadeIn * (1f - dissolve)
                if (dotAlpha <= 0.015f) continue

                val targetX = cCx + dot.u * cHalfW
                val targetY = cCy + dot.v * cHalfH
                val dist = chipScatterPx * dot.scatterDistFactor * scatter
                val cx = targetX + kotlin.math.cos(dot.scatterAngle).toFloat() * dist
                val cy = targetY + kotlin.math.sin(dot.scatterAngle).toFloat() * dist + scatter * 18.dp.toPx()

                val dotColor = when (dot.toneIdx) {
                    0 -> Color.White
                    1 -> colorPrimary
                    else -> colorTertiary
                }
                drawCircle(
                    color = dotColor.copy(alpha = (dotAlpha * 0.78f).coerceIn(0f, 1f)),
                    radius = dot.radiusDp.dp.toPx() * (1f - dissolve * 0.45f),
                    center = Offset(cx, cy)
                )
            }
        }
    }
}
