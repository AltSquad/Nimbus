package app.altsquad.gemini.assistant

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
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
 * Global controller driving the AOSP-CURSORS-inspired AI pointer overlay.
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

    /**
     * Parses `input tap x y` or `input swipe x1 y1 x2 y2` from a Shizuku shell command
     * and triggers the visual cursor animation.
     */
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

private fun DrawScope.drawFourPointStar(
    center: Offset,
    radius: Float,
    color: Color,
    rotationDeg: Float = 0f
) {
    val inner = radius * 0.28f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x + inner * 0.45f, center.y - inner * 0.45f, center.x + radius, center.y)
        quadraticTo(center.x + inner * 0.45f, center.y + inner * 0.45f, center.x, center.y + radius)
        quadraticTo(center.x - inner * 0.45f, center.y + inner * 0.45f, center.x - radius, center.y)
        quadraticTo(center.x - inner * 0.45f, center.y - inner * 0.45f, center.x, center.y - radius)
        close()
    }
    withTransform({
        rotate(degrees = rotationDeg, pivot = center)
    }) {
        drawPath(path = path, color = color)
    }
}

/**
 * AOSP-CURSORS left-pointer silhouette tinted with the app's accent gradient,
 * glossy specular highlight, and animated Gemini 3D-star sparkles.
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

    val infinite = rememberInfiniteTransition(label = "aiCursorSparkles")
    val shimmerPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerPhase"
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
            pressScale.animateTo(0.86f, tween(90))
            rippleProgress.snapTo(0f)
            launch { rippleProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
            launch { cursorX.animateTo(state.targetX, tween(340, easing = FastOutSlowInEasing)) }
            cursorY.animateTo(state.targetY, tween(340, easing = FastOutSlowInEasing))
            pressScale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 560f))
        } else {
            if (isFirstAppear) {
                cursorX.snapTo(state.targetX - 36f)
                cursorY.snapTo(state.targetY - 48f)
            }
            launch { visibilityAlpha.animateTo(1f, tween(130)) }
            launch {
                cursorX.animateTo(state.targetX, spring(dampingRatio = 0.76f, stiffness = 480f))
            }
            cursorY.animateTo(state.targetY, spring(dampingRatio = 0.76f, stiffness = 480f))
            pressScale.animateTo(0.82f, tween(75))
            rippleProgress.snapTo(0f)
            launch { rippleProgress.animateTo(1f, tween(540, easing = FastOutSlowInEasing)) }
            delay(65)
            pressScale.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 540f))
        }
        // Fade gently after sitting briefly so the screen stays clean
        delay(2100)
        visibilityAlpha.animateTo(0f, tween(320))
    }

    if (!state.visible && visibilityAlpha.value <= 0.01f) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val alpha = visibilityAlpha.value.coerceIn(0f, 1f)
        if (alpha <= 0.01f) return@Canvas

        val tip = Offset(cursorX.value, cursorY.value)
        val rp = rippleProgress.value
        if (rp in 0.005f..0.995f) {
            val fade = (1f - rp) * alpha
            val r = (8.dp + 36.dp * rp).toPx()
            drawCircle(
                color = primaryColor.copy(alpha = 0.55f * fade),
                radius = r,
                center = tip,
                style = Stroke(width = (2.6.dp * (1f - rp * 0.55f)).toPx())
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f * fade),
                        secondaryColor.copy(alpha = 0.30f * fade),
                        Color.Transparent
                    ),
                    center = tip,
                    radius = r * 0.9f
                ),
                radius = r * 0.9f,
                center = tip
            )
            // Burst of 5 tiny 4-point Gemini sparkles radiating from the click hotspot
            for (i in 0 until 5) {
                val angle = (i * (2.0 * PI / 5.0)) + rp * 0.8 + shimmerPhase * 0.15
                val dist = (10.dp + 34.dp * rp).toPx()
                val sp = Offset(
                    tip.x + (cos(angle) * dist).toFloat(),
                    tip.y + (sin(angle) * dist).toFloat()
                )
                val starR = ((3.4f - (i % 2) * 0.9f) * (1f - rp * 0.45f)).dp.toPx()
                drawFourPointStar(
                    center = sp,
                    radius = starR,
                    color = (if (i % 2 == 0) Color.White else secondaryColor).copy(alpha = 0.9f * fade),
                    rotationDeg = (rp * 90f) + i * 24f
                )
            }
        }

        // Classic AOSP-CURSORS left_ptr silhouette scaled to crisp 30dp height
        val s = (30.dp.toPx() / 24f) * pressScale.value
        val arrowPath = Path().apply {
            // Tip at (0, 0) hotspot
            moveTo(1.2f * s, 0.8f * s)
            lineTo(1.2f * s, 19.6f * s)
            lineTo(5.9f * s, 15.1f * s)
            lineTo(8.9f * s, 21.8f * s)
            quadraticTo(9.4f * s, 22.9f * s, 10.6f * s, 22.4f * s)
            lineTo(12.2f * s, 21.7f * s)
            quadraticTo(13.3f * s, 21.2f * s, 12.8f * s, 20.1f * s)
            lineTo(9.9f * s, 13.5f * s)
            lineTo(16.2f * s, 13.5f * s)
            close()
        }

        withTransform({
            translate(left = tip.x - 1.2f * s, top = tip.y - 0.8f * s)
        }) {
            // Soft outer glow halo matching the 3D Gemini star
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.36f * alpha),
                        secondaryColor.copy(alpha = 0.16f * alpha),
                        Color.Transparent
                    ),
                    center = Offset(7.5f * s, 9.5f * s),
                    radius = 18f * s
                ),
                radius = 18f * s,
                center = Offset(7.5f * s, 9.5f * s)
            )

            // Crisp dark shadow stroke so cursor pops on both white and black apps
            drawPath(
                path = arrowPath,
                color = Color.Black.copy(alpha = 0.45f * alpha),
                style = Stroke(
                    width = 3.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Glossy accent gradient fill (matches Hero3DBadge palette)
            val gradBrush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.96f * alpha),
                    primaryColor.copy(alpha = 0.96f * alpha),
                    secondaryColor.copy(alpha = 0.96f * alpha)
                ),
                start = Offset(0f, 0f),
                end = Offset(16f * s, 22f * s)
            )
            drawPath(path = arrowPath, brush = gradBrush)

            // Specular rim stroke (AOSP white border feel with subtle shimmer)
            drawPath(
                path = arrowPath,
                color = Color.White.copy(alpha = 0.92f * alpha),
                style = Stroke(
                    width = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Orbiting micro-sparkles around the cursor body
            val orb1 = Offset(
                (14.8f + sin(shimmerPhase) * 2.2f) * s,
                (5.2f + cos(shimmerPhase) * 1.8f) * s
            )
            val orb2 = Offset(
                (16.5f + cos(shimmerPhase * 1.3f) * 2.0f) * s,
                (15.5f + sin(shimmerPhase * 1.3f) * 2.0f) * s
            )
            val twinkle1 = 0.55f + 0.45f * sin(shimmerPhase * 2f)
            val twinkle2 = 0.55f + 0.45f * cos(shimmerPhase * 2.3f)
            drawFourPointStar(
                center = orb1,
                radius = 3.8f * s * twinkle1,
                color = Color.White.copy(alpha = 0.92f * alpha * twinkle1),
                rotationDeg = shimmerPhase * 28f
            )
            drawFourPointStar(
                center = orb2,
                radius = 2.6f * s * twinkle2,
                color = primaryColor.copy(alpha = 0.90f * alpha * twinkle2),
                rotationDeg = -shimmerPhase * 22f
            )
        }
    }
}
