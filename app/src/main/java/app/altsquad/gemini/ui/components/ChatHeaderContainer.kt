package app.altsquad.gemini.ui.components

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.dp

enum class ChatHeaderStyle(val label: String) {
    HUG("Hug"),
    PROGRESSIVE_BLUR("Размытие"),
    GRADIENT("Градиент");

    companion object {
        fun fromString(value: String?): ChatHeaderStyle {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: GRADIENT
        }
    }
}

/**
 * Full-bleed overlay header container for chat and agent screens.
 * Place at Alignment.TopCenter above a full-bleed LazyColumn so messages scroll behind it.
 *
 * - HUG: Solid surfaceContainer bar with concave 28dp upward-curving corner fillets (MoltenGram style).
 * - PROGRESSIVE_BLUR: Real multi-band GPU progressive Gaussian blur over the recorded backdropLayer
 *   (strongest blur at top, fading smoothly to unblurred content at bottom).
 * - GRADIENT: Smooth multi-stop surface-color scrim gradient.
 */
@Composable
fun ChatHeaderContainer(
    style: ChatHeaderStyle,
    modifier: Modifier = Modifier,
    backdropLayer: GraphicsLayer? = null,
    content: @Composable () -> Unit
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val containerColor = MaterialTheme.colorScheme.surfaceContainer

    when (style) {
        ChatHeaderStyle.HUG -> {
            val filletRadiusDp = 28.dp
            Column(modifier = modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(containerColor)
                ) {
                    content()
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(filletRadiusDp)
                ) {
                    val r = size.height.coerceAtMost(size.width / 2f)
                    val w = size.width

                    val leftFillet = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(r, 0f)
                        arcTo(
                            rect = Rect(0f, 0f, 2f * r, 2f * r),
                            startAngleDegrees = 270f,
                            sweepAngleDegrees = -90f,
                            forceMoveTo = false
                        )
                        close()
                    }
                    drawPath(path = leftFillet, color = containerColor)

                    val rightFillet = Path().apply {
                        moveTo(w, 0f)
                        lineTo(w - r, 0f)
                        arcTo(
                            rect = Rect(w - 2f * r, 0f, w, 2f * r),
                            startAngleDegrees = 270f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                        close()
                    }
                    drawPath(path = rightFillet, color = containerColor)
                }
            }
        }

        ChatHeaderStyle.PROGRESSIVE_BLUR -> {
            Box(modifier = modifier.fillMaxWidth().clipToBounds()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backdropLayer != null && !backdropLayer.isReleased) {
                    // True 4-stage graduated GPU progressive blur (light -> medium -> heavy -> deep)
                    // Uses TileMode.Decal + overlapping DstIn feathering so scrolling text never clamps or jitters at edges.
                    val blurStages = listOf(
                        Triple(6.dp, 0.72f, 0.98f),
                        Triple(14.dp, 0.50f, 0.84f),
                        Triple(24.dp, 0.28f, 0.66f),
                        Triple(36.dp, 0.00f, 0.46f)
                    )
                    blurStages.forEach { (radiusDp, solidStop, fadeEnd) ->
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                    val rPx = radiusDp.toPx().coerceAtLeast(1f)
                                    renderEffect = BlurEffect(rPx, rPx, TileMode.Decal)
                                }
                                .drawWithContent {
                                    if (!backdropLayer.isReleased &&
                                        size.width > 1f && size.height > 1f &&
                                        backdropLayer.size.width > 0 && backdropLayer.size.height > 0
                                    ) {
                                        runCatching { drawLayer(backdropLayer) }
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                0.0f to Color.White,
                                                solidStop to Color.White,
                                                fadeEnd to Color.Transparent,
                                                1.0f to Color.Transparent
                                            ),
                                            blendMode = BlendMode.DstIn
                                        )
                                    }
                                }
                        )
                    }
                    // Minimal translucent edge veil so status bar & header icons stay readable without masking the blur
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to surfaceColor.copy(alpha = 0.34f),
                                    0.42f to surfaceColor.copy(alpha = 0.14f),
                                    0.78f to Color.Transparent,
                                    1.0f to Color.Transparent
                                )
                            )
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to surfaceColor.copy(alpha = 0.92f),
                                    0.65f to surfaceColor.copy(alpha = 0.62f),
                                    1.0f to Color.Transparent
                                )
                            )
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 28.dp)
                ) {
                    content()
                }
            }
        }

        ChatHeaderStyle.GRADIENT -> {
            val gradientBrush = Brush.verticalGradient(
                0.0f to surfaceColor,
                0.32f to surfaceColor.copy(alpha = 0.96f),
                0.56f to surfaceColor.copy(alpha = 0.80f),
                0.74f to surfaceColor.copy(alpha = 0.48f),
                0.88f to surfaceColor.copy(alpha = 0.16f),
                1.0f to Color.Transparent
            )
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .background(gradientBrush)
                    .padding(bottom = 28.dp)
            ) {
                content()
            }
        }
    }
}


/**
 * Full-bleed bottom overlay container behind the chat composer.
 * Mirrors [ChatHeaderStyle]:
 * - PROGRESSIVE_BLUR: Inverted multi-band GPU progressive Gaussian blur (strongest at bottom, feathering to 0 upward).
 * - GRADIENT: Inverted smooth surface-color scrim gradient fading upward.
 * - HUG: Completely transparent (no background at all).
 */
@Composable
fun ChatBottomBackdropContainer(
    style: ChatHeaderStyle,
    modifier: Modifier = Modifier,
    backdropLayer: GraphicsLayer? = null,
    backdropHeightPx: Int = 0,
    content: @Composable () -> Unit
) {
    val surfaceColor = MaterialTheme.colorScheme.surface

    when (style) {
        ChatHeaderStyle.HUG -> {
            // No background at all when HUG header is selected
            Box(modifier = modifier.fillMaxWidth()) {
                content()
            }
        }

        ChatHeaderStyle.PROGRESSIVE_BLUR -> {
            Box(modifier = modifier.fillMaxWidth().clipToBounds()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backdropLayer != null && !backdropLayer.isReleased && backdropHeightPx > 0) {
                    // True 4-stage inverted graduated GPU progressive blur (light at top -> deep at bottom)
                    val blurStages = listOf(
                        Triple(6.dp, 0.02f, 0.28f),
                        Triple(14.dp, 0.16f, 0.50f),
                        Triple(24.dp, 0.34f, 0.72f),
                        Triple(36.dp, 0.54f, 1.00f)
                    )
                    blurStages.forEach { (radiusDp, fadeStart, solidStart) ->
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                    val rPx = radiusDp.toPx().coerceAtLeast(1f)
                                    renderEffect = BlurEffect(rPx, rPx, TileMode.Decal)
                                }
                                .drawWithContent {
                                    if (!backdropLayer.isReleased &&
                                        size.width > 1f && size.height > 1f &&
                                        backdropLayer.size.width > 0 && backdropLayer.size.height > 0
                                    ) {
                                        val shiftY = -(backdropHeightPx.toFloat() - size.height)
                                        runCatching {
                                            withTransform({ translate(top = shiftY) }) {
                                                drawLayer(backdropLayer)
                                            }
                                        }
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                fadeStart to Color.Transparent,
                                                solidStart to Color.White,
                                                1.0f to Color.White
                                            ),
                                            blendMode = BlendMode.DstIn
                                        )
                                    }
                                }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.22f to Color.Transparent,
                                    0.58f to surfaceColor.copy(alpha = 0.14f),
                                    1.0f to surfaceColor.copy(alpha = 0.36f)
                                )
                            )
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.35f to surfaceColor.copy(alpha = 0.62f),
                                    1.0f to surfaceColor.copy(alpha = 0.92f)
                                )
                            )
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp)
                ) {
                    content()
                }
            }
        }

        ChatHeaderStyle.GRADIENT -> {
            val gradientBrush = Brush.verticalGradient(
                0.0f to Color.Transparent,
                0.14f to surfaceColor.copy(alpha = 0.16f),
                0.30f to surfaceColor.copy(alpha = 0.48f),
                0.48f to surfaceColor.copy(alpha = 0.80f),
                0.70f to surfaceColor.copy(alpha = 0.96f),
                1.0f to surfaceColor
            )
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .background(gradientBrush)
                    .padding(top = 24.dp)
            ) {
                content()
            }
        }
    }
}
