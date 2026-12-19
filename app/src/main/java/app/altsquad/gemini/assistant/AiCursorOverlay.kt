package app.altsquad.gemini.assistant

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

sealed class AiCursorEvent(val timestampMs: Long = System.currentTimeMillis()) {
    data class Tap(val x: Float, val y: Float) : AiCursorEvent()
    data class Swipe(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : AiCursorEvent()
    data class Hold(val x: Float, val y: Float, val durationMs: Long = 700L) : AiCursorEvent()
    data class PathGesture(val points: List<Offset>, val durationMs: Long = 650L) : AiCursorEvent()
    data object Hide : AiCursorEvent()
}

/**
 * Global one-shot event controller driving the AOSP-CURSORS AI pointer overlay.
 * Uses replay = 0 SharedFlow so newly opened sessions or overlay mode switches
 * NEVER replay ghost cursors from earlier sessions.
 */
object AiCursorController {
    private val _events = MutableSharedFlow<AiCursorEvent>(
        replay = 0,
        extraBufferCapacity = 16
    )
    val events: SharedFlow<AiCursorEvent> = _events.asSharedFlow()

    private val tapRegex = Regex("""\binput\s+(?:touchscreen\s+)?tap\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val swipeRegex = Regex("""\binput\s+(?:touchscreen\s+)?swipe\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)

    fun showTap(x: Float, y: Float) {
        _events.tryEmit(AiCursorEvent.Tap(x, y))
    }

    fun showSwipe(x1: Float, y1: Float, x2: Float, y2: Float) {
        _events.tryEmit(AiCursorEvent.Swipe(x1, y1, x2, y2))
    }

    fun showHold(x: Float, y: Float, durationMs: Long = 700L) {
        _events.tryEmit(AiCursorEvent.Hold(x, y, durationMs))
    }

    fun showPath(points: List<Offset>, durationMs: Long = 650L) {
        if (points.size >= 2) {
            _events.tryEmit(AiCursorEvent.PathGesture(points, durationMs))
        }
    }

    fun hide() {
        _events.tryEmit(AiCursorEvent.Hide)
    }

    fun triggerFromShellCommand(command: String) {
        val swipeMatch = swipeRegex.find(command)
        if (swipeMatch != null) {
            val x1 = swipeMatch.groupValues[1].toFloatOrNull()
            val y1 = swipeMatch.groupValues[2].toFloatOrNull()
            val x2 = swipeMatch.groupValues[3].toFloatOrNull()
            val y2 = swipeMatch.groupValues[4].toFloatOrNull()
            if (x1 != null && y1 != null && x2 != null && y2 != null) {
                showSwipe(x1, y1, x2, y2)
                return
            }
        }
        val tapMatch = tapRegex.find(command)
        if (tapMatch != null) {
            val x = tapMatch.groupValues[1].toFloatOrNull()
            val y = tapMatch.groupValues[2].toFloatOrNull()
            if (x != null && y != null) {
                showTap(x, y)
            }
        }
    }

    fun triggerFromGestureSpec(spec: String) {
        val trimmed = spec.trim()
        val parts = trimmed.split(Regex("\\s+"))
        if (parts.size < 2) return
        val kind = parts[0].uppercase()
        val coordToken = parts[1]
        val durationMs = parts.getOrNull(2)?.toLongOrNull()?.coerceIn(150L, 4000L) ?: 650L

        when (kind) {
            "HOLD" -> {
                val xy = coordToken.split(",")
                val x = xy.getOrNull(0)?.toFloatOrNull()
                val y = xy.getOrNull(1)?.toFloatOrNull()
                if (x != null && y != null) showHold(x, y, durationMs)
            }
            "DRAG" -> {
                val ends = coordToken.split("->", ";")
                if (ends.size >= 2) {
                    val p1 = ends[0].split(",")
                    val p2 = ends[1].split(",")
                    val x1 = p1.getOrNull(0)?.toFloatOrNull()
                    val y1 = p1.getOrNull(1)?.toFloatOrNull()
                    val x2 = p2.getOrNull(0)?.toFloatOrNull()
                    val y2 = p2.getOrNull(1)?.toFloatOrNull()
                    if (x1 != null && y1 != null && x2 != null && y2 != null) {
                        showPath(listOf(Offset(x1, y1), Offset(x2, y2)), durationMs)
                    }
                }
            }
            "PATH", "DRAW", "CURVE" -> {
                val pts = coordToken.split(";").mapNotNull { pair ->
                    val xy = pair.split(",")
                    val x = xy.getOrNull(0)?.toFloatOrNull()
                    val y = xy.getOrNull(1)?.toFloatOrNull()
                    if (x != null && y != null) Offset(x, y) else null
                }
                if (pts.size >= 2) showPath(pts, durationMs)
            }
        }
    }
}

// Exact AOSP 2024+ / Tech-Tac aosp-cursors `pointer_arrow_vector.xml` (24x24 viewport, hotspot 4.5, 3.5)
private const val AOSP_ARROW_FILL_PATH =
    "M16.34 11.18 6.77 4.02a1.78 1.78 0 0 0-1.88-.17c-.63.31-1 .91-1 1.6l.01 11.96c0 .9.6 1.46 1.15 1.67a1.74 1.74 0 0 0 1.98-.45l2.96-3.19c.3-.32.7-.52 1.13-.56l4.33-.47a1.8 1.8 0 0 0 .89-3.23z"

private const val AOSP_ARROW_STROKE_PATH =
    "M16.94 10.38 7.37 3.22a2.77 2.77 0 0 0-2.93-.27 2.75 2.75 0 0 0-1.55 2.51l.01 11.95a2.78 2.78 0 0 0 2.82 2.8c.77 0 1.5-.32 2.03-.9l2.97-3.19a.8.8 0 0 1 .5-.25l4.34-.46a2.76 2.76 0 0 0 2.4-2.05 2.8 2.8 0 0 0-1.02-2.98zM17 13.1a1.77 1.77 0 0 1-1.55 1.31l-4.33.47a1.8 1.8 0 0 0-1.13.56l-2.97 3.2c-.4.42-.86.57-1.3.57-.24 0-.48-.05-.68-.13a1.77 1.77 0 0 1-1.14-1.67V5.46a1.81 1.81 0 0 1 1.8-1.8c.38 0 .75.11 1.07.36l9.57 7.16c.72.54.81 1.35.66 1.92z"

private const val AOSP_HOTSPOT_X = 4.5f
private const val AOSP_HOTSPOT_Y = 3.5f

// AGSL shader matching Hero3DBadgeView.kt's Monet metallic gradient + animated micro-flecks glitter + specular bevel
private const val AOSP_CURSOR_GLITTER_AGSL = """
uniform float3 uColor1;
uniform float3 uColor2;
uniform float uTime;
uniform float2 uParallax;
uniform float uAlpha;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float2 hash22(float2 p) {
    float n = hash21(p);
    return float2(n, hash21(p + n + 17.13));
}

float microFleckLayer(float2 uv, float scale, float3 lightDir, float3 viewDir, float t) {
    float2 gv = uv * scale;
    float2 id = floor(gv);
    float2 f = fract(gv) - 0.5;
    float2 rnd = hash22(id);
    float2 jitter = (rnd - 0.5) * 0.55;
    float dist = length(f - jitter);
    float mask = smoothstep(0.28, 0.04, dist);

    float angle = rnd.x * 6.28318 + t * (1.1 + rnd.y * 1.4);
    float3 facetN = normalize(float3(cos(angle) * 0.72, sin(angle) * 0.72, 0.68));
    float3 halfV = normalize(viewDir + lightDir);
    float spec = pow(max(dot(facetN, halfV), 0.0), 34.0);
    return spec * mask;
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / 24.0;

    float3 viewDir = float3(0.0, 0.0, 1.0);
    float3 lightKey = normalize(float3(-0.62, 0.65, 0.78));
    float3 lightFill = normalize(float3(0.15, -0.10, 1.0));
    float3 lightFleck = normalize(float3(0.28, -0.48, 0.86));

    float2 d = (uv - float2(0.38, 0.48)) * float2(2.4, 2.1);
    float nz = sqrt(max(0.16, 1.0 - dot(d, d) * 0.52));
    float3 normal = normalize(float3(d.x, -d.y, nz));

    float mixVal = clamp(length(uv - float2(0.82, 0.16)) * 1.12, 0.0, 1.0);
    float3 baseGrad = mix(uColor1, uColor2, mixVal);

    float ndv = max(dot(normal, viewDir), 0.0);
    float ndl = max(dot(normal, lightKey), 0.0);
    float diffuse = mix(0.48, 1.0, 0.55 * ndv + 0.45 * ndl);
    float3 shadedBase = mix(baseGrad * 0.38, baseGrad, diffuse);

    float3 halfKey = normalize(viewDir + lightKey);
    float specKey = pow(max(dot(normal, halfKey), 0.0), 54.0) * 0.62;

    float3 halfFill = normalize(viewDir + lightFill);
    float specFill = pow(max(dot(normal, halfFill), 0.0), 16.0) * 0.24;

    float2 fleckUv = uv + uParallax + float2(-uTime * 0.045, uTime * 0.035);
    float f1 = microFleckLayer(fleckUv, 26.0, lightFleck, viewDir, uTime);
    float f2 = microFleckLayer(fleckUv * 1.35 + float2(3.7, 1.9), 34.0, lightKey, viewDir, uTime * 1.25);
    float fleckGlow = (f1 * 1.15 + f2 * 0.95);

    float fresnel = pow(1.0 - ndv, 2.4);
    float3 rimTint = mix(uColor1, float3(1.0), 0.58);
    float3 rimGlow = rimTint * (fresnel * 0.44);

    float3 specColor = mix(baseGrad, float3(1.0), 0.78);
    float3 fleckColor = mix(uColor2, float3(1.0), 0.88);

    float3 finalRgb = shadedBase
        + specColor * (specKey + specFill)
        + fleckColor * fleckGlow
        + rimGlow;

    finalRgb = clamp(finalRgb, 0.0, 1.0);
    return half4(half3(finalRgb * uAlpha), half(uAlpha));
}
"""

@Composable
fun AiCursorOverlay(
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier
) {
    var isActive by remember { mutableStateOf(false) }
    var activeTrailPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val trailAlpha = remember { Animatable(0f) }
    val cursorX = remember { Animatable(0f) }
    val cursorY = remember { Animatable(0f) }
    val visibilityAlpha = remember { Animatable(0f) }
    val pressScale = remember { Animatable(1f) }
    val rippleProgress = remember { Animatable(1f) }

    val fillPath = remember {
        PathParser().parsePathString(AOSP_ARROW_FILL_PATH).toPath()
    }
    val strokePath = remember {
        PathParser().parsePathString(AOSP_ARROW_STROKE_PATH).toPath().apply {
            fillType = PathFillType.EvenOdd
        }
    }
    val glitterShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(AOSP_CURSOR_GLITTER_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    val fallbackFlecks = remember {
        listOf(
            Triple(6.4f, 6.2f, 0.0f),
            Triple(8.3f, 8.1f, 1.1f),
            Triple(6.0f, 10.6f, 2.3f),
            Triple(10.6f, 10.2f, 3.4f),
            Triple(7.8f, 12.8f, 4.2f),
            Triple(12.9f, 11.7f, 5.1f),
            Triple(5.7f, 14.9f, 0.7f),
            Triple(9.7f, 12.1f, 2.8f),
            Triple(14.5f, 12.4f, 4.9f)
        )
    }

    val infinite = rememberInfiniteTransition(label = "aospCursorGlitter")
    val shimmerTime by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerTime"
    )

    LaunchedEffect(Unit) {
        var animJob: Job? = null
        AiCursorController.events.collect { event ->
            if (event !is AiCursorEvent.Hide && System.currentTimeMillis() - event.timestampMs > 1200L) {
                return@collect
            }
            animJob?.cancel()
            animJob = launch {
                when (event) {
                    is AiCursorEvent.Hide -> {
                        launch { trailAlpha.animateTo(0f, tween(140)) }
                        visibilityAlpha.animateTo(0f, tween(160))
                        activeTrailPoints = emptyList()
                        isActive = false
                    }
                    is AiCursorEvent.Hold -> {
                        val wasHidden = !isActive || visibilityAlpha.value < 0.05f
                        isActive = true
                        activeTrailPoints = emptyList()
                        if (wasHidden) {
                            cursorX.snapTo(event.x - 24f)
                            cursorY.snapTo(event.y - 32f)
                        }
                        launch { visibilityAlpha.animateTo(1f, tween(120)) }
                        launch { cursorX.animateTo(event.x, spring(dampingRatio = 0.76f, stiffness = 480f)) }
                        cursorY.animateTo(event.y, spring(dampingRatio = 0.76f, stiffness = 480f))
                        pressScale.animateTo(0.84f, tween(85))
                        rippleProgress.snapTo(0f)
                        launch { rippleProgress.animateTo(1f, tween(event.durationMs.toInt().coerceIn(300, 1500))) }
                        delay(event.durationMs)
                        pressScale.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 540f))
                        delay(1100)
                        visibilityAlpha.animateTo(0f, tween(260))
                        isActive = false
                    }
                    is AiCursorEvent.PathGesture -> {
                        val pts = event.points
                        val wasHidden = !isActive || visibilityAlpha.value < 0.05f
                        isActive = true
                        activeTrailPoints = pts
                        trailAlpha.snapTo(0.85f)
                        if (wasHidden) {
                            cursorX.snapTo(pts.first().x)
                            cursorY.snapTo(pts.first().y)
                        } else {
                            launch { cursorX.animateTo(pts.first().x, spring(dampingRatio = 0.78f, stiffness = 520f)) }
                            cursorY.animateTo(pts.first().y, spring(dampingRatio = 0.78f, stiffness = 520f))
                        }
                        visibilityAlpha.animateTo(1f, tween(120))
                        pressScale.animateTo(0.88f, tween(70))
                        val segMs = (event.durationMs / (pts.size - 1).coerceAtLeast(1)).coerceIn(30L, 420L).toInt()
                        for (i in 1 until pts.size) {
                            launch { cursorX.animateTo(pts[i].x, tween(segMs, easing = LinearEasing)) }
                            cursorY.animateTo(pts[i].y, tween(segMs, easing = LinearEasing))
                        }
                        pressScale.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 540f))
                        launch { trailAlpha.animateTo(0f, tween(520)) }
                        delay(1100)
                        visibilityAlpha.animateTo(0f, tween(260))
                        activeTrailPoints = emptyList()
                        isActive = false
                    }
                    is AiCursorEvent.Swipe -> {
                        val wasHidden = !isActive || visibilityAlpha.value < 0.05f
                        isActive = true
                        activeTrailPoints = listOf(Offset(event.x1, event.y1), Offset(event.x2, event.y2))
                        trailAlpha.snapTo(0.75f)
                        if (wasHidden) {
                            cursorX.snapTo(event.x1)
                            cursorY.snapTo(event.y1)
                        } else {
                            launch { cursorX.animateTo(event.x1, spring(dampingRatio = 0.78f, stiffness = 520f)) }
                            cursorY.animateTo(event.y1, spring(dampingRatio = 0.78f, stiffness = 520f))
                        }
                        visibilityAlpha.animateTo(1f, tween(130))
                        pressScale.animateTo(0.88f, tween(80))
                        rippleProgress.snapTo(0f)
                        launch { rippleProgress.animateTo(1f, tween(460, easing = FastOutSlowInEasing)) }
                        launch { cursorX.animateTo(event.x2, tween(340, easing = FastOutSlowInEasing)) }
                        cursorY.animateTo(event.y2, tween(340, easing = FastOutSlowInEasing))
                        pressScale.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 560f))
                        launch { trailAlpha.animateTo(0f, tween(450)) }
                        delay(1300)
                        visibilityAlpha.animateTo(0f, tween(280))
                        activeTrailPoints = emptyList()
                        isActive = false
                    }
                    is AiCursorEvent.Tap -> {
                        val wasHidden = !isActive || visibilityAlpha.value < 0.05f
                        isActive = true
                        activeTrailPoints = emptyList()
                        if (wasHidden) {
                            cursorX.snapTo(event.x - 28f)
                            cursorY.snapTo(event.y - 36f)
                        }
                        launch { visibilityAlpha.animateTo(1f, tween(120)) }
                        launch { cursorX.animateTo(event.x, spring(dampingRatio = 0.76f, stiffness = 480f)) }
                        cursorY.animateTo(event.y, spring(dampingRatio = 0.76f, stiffness = 480f))
                        pressScale.animateTo(0.86f, tween(70))
                        rippleProgress.snapTo(0f)
                        launch { rippleProgress.animateTo(1f, tween(460, easing = FastOutSlowInEasing)) }
                        delay(55)
                        pressScale.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 540f))
                        delay(1300)
                        visibilityAlpha.animateTo(0f, tween(280))
                        isActive = false
                    }
                }
            }
        }
    }

    if (!isActive && visibilityAlpha.value <= 0.01f) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val alpha = visibilityAlpha.value.coerceIn(0f, 1f)
        if (alpha <= 0.01f) return@Canvas

        // Subtle accent gesture path preview while drawing or dragging
        val tAlpha = (trailAlpha.value * alpha).coerceIn(0f, 1f)
        if (activeTrailPoints.size >= 2 && tAlpha > 0.02f) {
            val trailPath = Path().apply {
                moveTo(activeTrailPoints[0].x, activeTrailPoints[0].y)
                for (i in 1 until activeTrailPoints.size) {
                    lineTo(activeTrailPoints[i].x, activeTrailPoints[i].y)
                }
            }
            drawPath(
                path = trailPath,
                color = primaryColor.copy(alpha = 0.45f * tAlpha),
                style = Stroke(
                    width = 3.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        val tip = Offset(cursorX.value, cursorY.value)

        val rp = rippleProgress.value
        if (rp in 0.005f..0.995f) {
            val fade = (1f - rp) * alpha
            val r = (5.dp + 24.dp * rp).toPx()
            drawCircle(
                color = primaryColor.copy(alpha = 0.48f * fade),
                radius = r,
                center = tip,
                style = Stroke(width = (1.8.dp * (1f - rp * 0.5f)).toPx())
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.32f * fade),
                radius = r * 0.42f,
                center = tip
            )
        }

        val s = (34.dp.toPx() / 24f) * pressScale.value

        withTransform({
            translate(
                left = tip.x - AOSP_HOTSPOT_X * s,
                top = tip.y - AOSP_HOTSPOT_Y * s
            )
            scale(scaleX = s, scaleY = s, pivot = Offset.Zero)
        }) {
            withTransform({
                translate(left = 0.25f, top = 1.15f)
            }) {
                drawPath(
                    path = fillPath,
                    color = Color.Black.copy(alpha = 0.34f * alpha)
                )
                drawPath(
                    path = strokePath,
                    color = Color.Black.copy(alpha = 0.24f * alpha)
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && glitterShader != null) {
                glitterShader.setFloatUniform("uColor1", primaryColor.red, primaryColor.green, primaryColor.blue)
                glitterShader.setFloatUniform("uColor2", secondaryColor.red, secondaryColor.green, secondaryColor.blue)
                glitterShader.setFloatUniform("uTime", shimmerTime)
                glitterShader.setFloatUniform("uParallax", cursorX.value * 0.00045f, cursorY.value * 0.00045f)
                glitterShader.setFloatUniform("uAlpha", alpha)
                drawPath(
                    path = fillPath,
                    brush = ShaderBrush(glitterShader)
                )
            } else {
                val baseBrush = Brush.linearGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = alpha),
                        secondaryColor.copy(alpha = alpha)
                    ),
                    start = Offset(4f, 4f),
                    end = Offset(17f, 18f)
                )
                drawPath(path = fillPath, brush = baseBrush)
                clipPath(fillPath) {
                    for ((fx, fy, phase) in fallbackFlecks) {
                        val tw = ((sin(shimmerTime * 2f + phase) + 1f) * 0.5f)
                        val sp = tw * tw * tw
                        if (sp > 0.15f) {
                            drawCircle(
                                color = Color.White.copy(alpha = 0.92f * sp * alpha),
                                radius = 0.45f + 0.35f * sp,
                                center = Offset(fx, fy)
                            )
                        }
                    }
                }
            }

            val rimBrush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.96f * alpha),
                    Color.White.copy(alpha = 0.86f * alpha),
                    primaryColor.copy(alpha = 0.72f * alpha)
                ),
                start = Offset(3f, 3f),
                end = Offset(18f, 19f)
            )
            drawPath(
                path = strokePath,
                brush = rimBrush
            )
        }
    }
}
