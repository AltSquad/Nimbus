package app.altsquad.gemini.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

@Composable
fun ChatHeaderContainer(
    style: ChatHeaderStyle,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val containerColor = MaterialTheme.colorScheme.surfaceContainer

    when (style) {
        ChatHeaderStyle.HUG -> {
            Surface(
                modifier = modifier.fillMaxWidth(),
                shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
                color = containerColor.copy(alpha = 0.96f),
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                border = BorderStroke(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
                )
            ) {
                content()
            }
        }

        ChatHeaderStyle.PROGRESSIVE_BLUR -> {
            val blurBrush = Brush.verticalGradient(
                0.0f to surfaceColor.copy(alpha = 0.92f),
                0.45f to surfaceColor.copy(alpha = 0.80f),
                0.78f to surfaceColor.copy(alpha = 0.44f),
                1.0f to Color.Transparent
            )
            Box(modifier = modifier.fillMaxWidth()) {
                // Soft progressive atmospheric frosted backdrop (Android 12+ RenderEffect blur)
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Modifier.blur(radius = 18.dp)
                            } else {
                                Modifier
                            }
                        )
                        .background(blurBrush)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0.0f to containerColor.copy(alpha = 0.56f),
                                0.62f to containerColor.copy(alpha = 0.22f),
                                1.0f to Color.Transparent
                            )
                        )
                ) {
                    content()
                }
            }
        }

        ChatHeaderStyle.GRADIENT -> {
            // MoltenGram-style cubic-eased multi-stop scrim gradient
            val gradientBrush = Brush.verticalGradient(
                0.0f to surfaceColor,
                0.36f to surfaceColor.copy(alpha = 0.95f),
                0.66f to surfaceColor.copy(alpha = 0.76f),
                0.86f to surfaceColor.copy(alpha = 0.34f),
                1.0f to Color.Transparent
            )
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .background(gradientBrush)
            ) {
                content()
            }
        }
    }
}
