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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AiCursorState(
    val visible: Boolean = false,
    val targetX: Float = 0f,
    val targetY: Float = 0f,
    val startX: Float? = null,
    val startY: Float? = null,
    val isSwiping: Boolean = false,
    val clickSeq: Int = 0,
    val actionToken: Long = 0L
)

/**
 * Global controller driving the AOSP-CURSORS AI pointer overlay.
 * Parses coordinates directly from Shizuku `input tap` / `input swipe` commands.
 */
object AiCursorController {
    private val _state = MutableStateFlow(AiCursorState())
    val state: StateFlow<AiCursorState> = _state.asStateFlow()

    private val tapRegex = Regex("""\binput\s+(?:touchscreen\s+)?tap\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val swipeRegex = Regex("""\binput\s+(?:touchscreen\s+)?swipe\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)

    fun showTap(x: Float, y: Float) {
        val prev = _state.value
        _state.value = prev.copy(
            visible = true,
            targetX = x,
            targetY = y,
            startX = null,
            startY = null,
            isSwiping = false,
            clickSeq = prev.clickSeq + 1,
            actionToken = System.nanoTime()
        )
    }

    fun showSwipe(x1: Float, y1: Float, x2: Float, y2: Float) {
        val prev = _state.value
        _state.value = prev.copy(
            visible = true,
            startX = x1,
            startY = y1,
            targetX = x2,
            targetY = y2,
            isSwiping = true,
            clickSeq = prev.clickSeq + 1,
            actionToken = System.nanoTime()
        )
    }

    fun hide() {
        _state.value = _state.value.copy(visible = false, isSwiping = false)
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

    // Domed 3D normal across the AOSP pointer body
    float2 d = (uv - float2(0.38, 0.48)) * float2(2.4, 2.1);
    float nz = sqrt(max(0.16, 1.0 - dot(d, d) * 0.52));
    float3 normal = normalize(float3(d.x, -d.y, nz));

    // Monet metallic gradient matching Hero3DBadgeView
    float mixVal = clamp(length(uv - float2(0.82, 0.16)) * 1.12, 0.0, 1.0);
    float3 baseGrad = mix(uColor1, uColor2, mixVal);

    float ndv = max(dot(normal, viewDir), 0.0);
    float ndl = max(dot(normal, lightKey), 0.0);
    float diffuse = mix(0.48, 1.0, 0.55 * ndv + 0.45 * ndl);
    float3 shadedBase = mix(baseGrad * 0.38, baseGrad, diffuse);

    // Dual directional specular highlights
    float3 halfKey = normalize(viewDir + lightKey);
    float specKey = pow(max(dot(normal, halfKey), 0.0), 54.0) * 0.62;

    float3 halfFill = normalize(viewDir + lightFill);
    float specFill = pow(max(dot(normal, halfFill), 0.0), 16.0) * 0.24;

    // Animated parallax micro-flecks glitter inside the metallic body
    float2 fleckUv = uv + uParallax + float2(-uTime * 0.045, uTime * 0.035);
    float f1 = microFleckLayer(fleckUv, 26.0, lightFleck, viewDir, uTime);
    float f2 = microFleckLayer(fleckUv * 1.35 + float2(3.7, 1.9), 34.0, lightKey, viewDir, uTime * 1.25);
    float fleckGlow = (f1 * 1.15 + f2 * 0.95);

    // Fresnel metallic rim sheen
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

/**
 * Exact AOSP-CURSORS (`pointer_arrow_vector.xml`) pointer tinted with the 3D Gemini star
 * metallic accent + animated micro-flecks glitter material.
 * Completely non-interactive (draws inside Canvas only, never intercepts touches).
 */
@Composable
fun AiCursorOverlay(
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier
) {
    val state by AiCursorController.state.collectAsState()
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

    // Fallback deterministic micro-fleck coordinates inside the 24x24 AOSP arrow body (API < 33)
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

    LaunchedEffect(state.actionToken, state.visible) {
        if (!state.visible) {
            visibilityAlpha.animateTo(0f, tween(220))
            return@LaunchedEffect
        }
        val isFirstAppear = visibilityAlpha.value < 0.05f
        if (state.isSwiping && state.startX != null && state.startY != null) {
            if (isFirstAppear) {
                cursorX.snapTo(state.startX!!)
                cursorY.snapTo(state.startY!!)
            } else {
                launch { cursorX.animateTo(state.startX!!, spring(dampingRatio = 0.78f, stiffness = 520f)) }
                cursorY.animateTo(state.startY!!, spring(dampingRatio = 0.78f, stiffness = 520f))
            }
            visibilityAlpha.animateTo(1f, tween(140))
            pressScale.animateTo(0.88f, tween(85))
            rippleProgress.snapTo(0f)
            launch { rippleProgress.animateTo(1f, tween(480, easing = FastOutSlowInEasing)) }
            launch { cursorX.animateTo(state.targetX, tween(340, easing = FastOutSlowInEasing)) }
            cursorY.animateTo(state.targetY, tween(340, easing = FastOutSlowInEasing))
            pressScale.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 560f))
        } else {
            if (isFirstAppear) {
                cursorX.snapTo(state.targetX - 32f)
                cursorY.snapTo(state.targetY - 42f)
            }
            launch { visibilityAlpha.animateTo(1f, tween(130)) }
            launch {
                cursorX.animateTo(state.targetX, spring(dampingRatio = 0.76f, stiffness = 480f))
            }
            cursorY.animateTo(state.targetY, spring(dampingRatio = 0.76f, stiffness = 480f))
            pressScale.animateTo(0.86f, tween(70))
            rippleProgress.snapTo(0f)
            launch { rippleProgress.animateTo(1f, tween(480, easing = FastOutSlowInEasing)) }
            delay(60)
            pressScale.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 540f))
        }
        delay(2100)
        visibilityAlpha.animateTo(0f, tween(320))
    }

    if (!state.visible && visibilityAlpha.value <= 0.01f) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val alpha = visibilityAlpha.value.coerceIn(0f, 1f)
        if (alpha <= 0.01f) return@Canvas

        val tip = Offset(cursorX.value, cursorY.value)

        // Subtle crisp tap pulse at the exact (4.5, 3.5) AOSP hotspot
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

        // Exact AOSP 24x24 cursor scaled to crisp 34dp nominal size
        val s = (34.dp.toPx() / 24f) * pressScale.value

        withTransform({
            translate(
                left = tip.x - AOSP_HOTSPOT_X * s,
                top = tip.y - AOSP_HOTSPOT_Y * s
            )
            scale(scaleX = s, scaleY = s, pivot = Offset.Zero)
        }) {
            // Soft AOSP-CURSORS drop shadow behind the exact outer contour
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

            // Fill interior with 3D Gemini star metallic accent + micro-flecks glitter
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

            // Exact AOSP-CURSORS white/specular outer border (`pointer_arrow_vector.xml` stroke path)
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
