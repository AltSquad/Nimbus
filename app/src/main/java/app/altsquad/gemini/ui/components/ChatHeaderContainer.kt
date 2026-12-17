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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
 * - HUG: Solid surfaceContainer bar with concave 28dp upward-curving corner fillets so the chat
 *   sheet hugs the header with rounded top corners.
 * - PROGRESSIVE_BLUR: Translucent frosted glass header that lets scrolling messages softly show
 *   through with a feathered bottom edge.
 * - GRADIENT: Seamless surface-colored cubic-eased scrim gradient (MoltenGram style).
 */
@Composable
fun ChatHeaderContainer(
    style: ChatHeaderStyle,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val containerColor = MaterialTheme.colorScheme.surfaceContainer
    val frostedColor = MaterialTheme.colorScheme.surfaceContainerHigh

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
                // Concave upward-curving corner fillets so the chat content sheet curves UP into the header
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
            val frostedBrush = Brush.verticalGradient(
                0.0f to frostedColor.copy(alpha = 0.86f),
                0.48f to frostedColor.copy(alpha = 0.72f),
                0.76f to containerColor.copy(alpha = 0.42f),
                0.92f to surfaceColor.copy(alpha = 0.14f),
                1.0f to Color.Transparent
            )
            Box(modifier = modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Modifier.blur(radius = 20.dp)
                            } else {
                                Modifier
                            }
                        )
                        .background(frostedBrush)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0.0f to containerColor.copy(alpha = 0.48f),
                                0.65f to containerColor.copy(alpha = 0.18f),
                                1.0f to Color.Transparent
                            )
                        )
                        .padding(bottom = 26.dp)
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
