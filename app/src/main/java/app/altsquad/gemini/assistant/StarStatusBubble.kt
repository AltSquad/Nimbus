package app.altsquad.gemini.assistant

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.altsquad.gemini.ui.components.GeminiOfficialSparkle
import app.altsquad.gemini.ui.theme.expressiveEffectsSpring
import app.altsquad.gemini.ui.theme.expressiveFastSpatialSpring
import app.altsquad.gemini.ui.theme.expressiveSpatialSpring
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

sealed interface StarBubbleMode {
    data object Hidden : StarBubbleMode
    data class Listening(val amplitude: Float) : StarBubbleMode
    data object Thinking : StarBubbleMode
    data class ExecutingAction(val label: String?) : StarBubbleMode
    data class Speaking(val text: String) : StarBubbleMode
}

enum class BubblePlacement { LEFT, RIGHT, ABOVE, BELOW }

private fun StarBubbleMode.kindKey(): Int = when (this) {
    StarBubbleMode.Hidden -> 0
    is StarBubbleMode.Listening -> 1
    StarBubbleMode.Thinking -> 2
    is StarBubbleMode.ExecutingAction -> 3
    is StarBubbleMode.Speaking -> 4
}

/**
 * Opaque Material 3 Expressive message/status bubble attached dynamically to the 3D star overlay.
 * Pass-through for touch events so it never blocks the underlying app.
 */
@Composable
fun StarStatusBubble(
    mode: StarBubbleMode,
    starCenterInWindow: Offset,
    containerSize: IntSize,
    modifier: Modifier = Modifier
) {
    val visible = mode != StarBubbleMode.Hidden &&
        starCenterInWindow != Offset.Zero &&
        containerSize.width > 0 &&
        containerSize.height > 0

    val density = LocalDensity.current
    val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val imeBottomPx = WindowInsets.ime.getBottom(density).toFloat()

    val marginPx = with(density) { 12.dp.toPx() }
    val gapPx = with(density) { 10.dp.toPx() }
    val visualRadiusPx = with(density) { 44.dp.toPx() }
    val hysteresisPx = with(density) { 24.dp.toPx() }

    var bubbleSize by remember { mutableStateOf(IntSize.Zero) }
    var lastPlacement by remember { mutableStateOf(BubblePlacement.LEFT) }
    var lastNonHiddenMode by remember { mutableStateOf<StarBubbleMode>(StarBubbleMode.Thinking) }

    if (mode != StarBubbleMode.Hidden) {
        lastNonHiddenMode = mode
    }
    val renderMode = if (mode != StarBubbleMode.Hidden) mode else lastNonHiddenMode
    val isWideMode = renderMode is StarBubbleMode.Speaking ||
        (renderMode is StarBubbleMode.ExecutingAction && !renderMode.label.isNullOrBlank())

    val safeLeft = marginPx
    val safeRight = (containerSize.width - marginPx).coerceAtLeast(safeLeft + 1f)
    val safeTop = statusTopPx + marginPx
    val safeBottom = (containerSize.height - maxOf(navBottomPx, imeBottomPx) - marginPx).coerceAtLeast(safeTop + 1f)

    val spaceLeft = (starCenterInWindow.x - visualRadiusPx - gapPx) - safeLeft
    val spaceRight = safeRight - (starCenterInWindow.x + visualRadiusPx + gapPx)
    val spaceAbove = (starCenterInWindow.y - visualRadiusPx - gapPx) - safeTop
    val spaceBelow = safeBottom - (starCenterInWindow.y + visualRadiusPx + gapPx)

    val estW = if (bubbleSize.width > 0) bubbleSize.width.toFloat() else with(density) { (if (isWideMode) 200.dp else 72.dp).toPx() }
    val estH = if (bubbleSize.height > 0) bubbleSize.height.toFloat() else with(density) { 44.dp.toPx() }

    val preferredHorizontal = if (spaceLeft >= spaceRight) BubblePlacement.LEFT else BubblePlacement.RIGHT
    val candidatePlacement = when {
        isWideMode && spaceLeft >= estW -> BubblePlacement.LEFT
        isWideMode && spaceRight >= estW -> BubblePlacement.RIGHT
        isWideMode && spaceAbove >= estH -> BubblePlacement.ABOVE
        isWideMode && spaceBelow >= estH -> BubblePlacement.BELOW
        !isWideMode && maxOf(spaceLeft, spaceRight) >= estW -> preferredHorizontal
        spaceAbove >= spaceBelow -> BubblePlacement.ABOVE
        else -> BubblePlacement.BELOW
    }

    val currentSpace = when (lastPlacement) {
        BubblePlacement.LEFT -> spaceLeft
        BubblePlacement.RIGHT -> spaceRight
        BubblePlacement.ABOVE -> spaceAbove
        BubblePlacement.BELOW -> spaceBelow
    }
    val candidateSpace = when (candidatePlacement) {
        BubblePlacement.LEFT -> spaceLeft
        BubblePlacement.RIGHT -> spaceRight
        BubblePlacement.ABOVE -> spaceAbove
        BubblePlacement.BELOW -> spaceBelow
    }
    val currentNeeded = if (lastPlacement == BubblePlacement.LEFT || lastPlacement == BubblePlacement.RIGHT) estW else estH
    val placement = if (candidatePlacement != lastPlacement && (currentSpace < currentNeeded || candidateSpace > currentSpace + hysteresisPx)) {
        candidatePlacement.also { lastPlacement = it }
    } else {
        lastPlacement
    }

    val targetX = when (placement) {
        BubblePlacement.LEFT -> starCenterInWindow.x - visualRadiusPx - gapPx - estW
        BubblePlacement.RIGHT -> starCenterInWindow.x + visualRadiusPx + gapPx
        BubblePlacement.ABOVE, BubblePlacement.BELOW -> starCenterInWindow.x - estW * 0.5f
    }.coerceIn(safeLeft, (safeRight - estW).coerceAtLeast(safeLeft))

    val targetY = when (placement) {
        BubblePlacement.LEFT, BubblePlacement.RIGHT -> starCenterInWindow.y - estH * 0.5f
        BubblePlacement.ABOVE -> starCenterInWindow.y - visualRadiusPx - gapPx - estH
        BubblePlacement.BELOW -> starCenterInWindow.y + visualRadiusPx + gapPx
    }.coerceIn(safeTop, (safeBottom - estH).coerceAtLeast(safeTop))

    val transformOrigin = when (placement) {
        BubblePlacement.LEFT -> TransformOrigin(1f, 0.5f)
        BubblePlacement.RIGHT -> TransformOrigin(0f, 0.5f)
        BubblePlacement.ABOVE -> TransformOrigin(0.5f, 1f)
        BubblePlacement.BELOW -> TransformOrigin(0.5f, 0f)
    }

    val bubbleShape = when (placement) {
        BubblePlacement.LEFT -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)
        BubblePlacement.RIGHT -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)
        BubblePlacement.ABOVE -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)
        BubblePlacement.BELOW -> RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 20.dp)
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(150)) + scaleIn(
                initialScale = 0.78f,
                transformOrigin = transformOrigin,
                animationSpec = expressiveFastSpatialSpring()
            ),
            exit = fadeOut(tween(110)) + scaleOut(
                targetScale = 0.82f,
                transformOrigin = transformOrigin,
                animationSpec = expressiveEffectsSpring()
            ),
            modifier = Modifier
                .offset { IntOffset(targetX.roundToInt(), targetY.roundToInt()) }
                .onSizeChanged { bubbleSize = it }
        ) {
            // Strictly opaque MD3 Expressive surface (no alpha/blur glass)
            Surface(
                shape = bubbleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .widthIn(min = 58.dp, max = 256.dp)
                    .heightIn(min = 40.dp, max = 128.dp)
                    .animateContentSize(animationSpec = expressiveSpatialSpring())
            ) {
                AnimatedContent(
                    targetState = renderMode.kindKey(),
                    transitionSpec = {
                        (fadeIn(tween(140)) + scaleIn(
                            initialScale = 0.88f,
                            animationSpec = expressiveFastSpatialSpring()
                        )) togetherWith (fadeOut(tween(90)) + scaleOut(targetScale = 0.90f))
                    },
                    label = "starBubbleMode"
                ) { kind ->
                    when (kind) {
                        1 -> {
                            val amp = (renderMode as? StarBubbleMode.Listening)?.amplitude ?: 0f
                            ListeningEqualizerBars(
                                amplitude = amp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            )
                        }
                        2 -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                GeminiOfficialSparkle(
                                    size = 22.dp,
                                    isAnimating = true
                                )
                                Text(
                                    text = "Думаю...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                        3 -> {
                            val label = (renderMode as? StarBubbleMode.ExecutingAction)?.label?.takeIf { it.isNotBlank() }
                                ?: "Выполняю..."
                            AnimatedWrenchAction(
                                label = label,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            )
                        }
                        4 -> {
                            val caption = (renderMode as? StarBubbleMode.Speaking)?.text.orEmpty()
                            LiveCaptionBubbleText(
                                text = caption,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun ListeningEqualizerBars(
    amplitude: Float,
    modifier: Modifier = Modifier
) {
    val barColor = MaterialTheme.colorScheme.primary
    val infinite = rememberInfiniteTransition(label = "listenEq")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "listenEqPhase"
    )
    val clampedAmp = amplitude.coerceIn(0f, 1f)
    val weights = remember { floatArrayOf(0.62f, 1.0f, 0.84f, 0.56f) }

    Canvas(
        modifier = modifier
            .width(28.dp)
            .height(22.dp)
    ) {
        val barCount = 4
        val barW = 3.5.dp.toPx()
        val totalBarsW = barW * barCount
        val spacing = ((size.width - totalBarsW) / (barCount - 1)).coerceAtLeast(2.dp.toPx())
        val minH = 5.5.dp.toPx()
        val maxH = size.height

        for (i in 0 until barCount) {
            val idleWave = 0.22f + 0.14f * ((sin(phase + i * 0.95f) + 1f) * 0.5f)
            val voiceLift = clampedAmp * weights[i] * 0.82f
            val level = maxOf(idleWave, idleWave * 0.45f + voiceLift).coerceIn(0.18f, 1f)
            val barH = minH + (maxH - minH) * level
            val x = i * (barW + spacing)
            val y = (size.height - barH) * 0.5f
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, y),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f)
            )
        }
    }
}

@Composable
private fun AnimatedWrenchAction(
    label: String,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "wrenchTurn")
    val angle by infinite.animateFloat(
        initialValue = -18f,
        targetValue = 22f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wrenchAngle"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        Icon(
            imageVector = Icons.Rounded.Build,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = angle }
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LiveCaptionBubbleText(
    text: String,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(text.length) {
        if (scrollState.maxValue > 0) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }
    Text(
        text = text.ifBlank { "..." },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.verticalScroll(scrollState)
    )
}
