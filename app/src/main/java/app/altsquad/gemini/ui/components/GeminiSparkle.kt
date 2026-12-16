package app.altsquad.gemini.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.altsquad.gemini.ui.theme.ExpressiveSpatialSpring

private const val BRAND_LOGO_PATH_DATA = "M59.53,10.65 C56.84,11.18 55.29,12.57 53.94,15.63 C53.05,17.64 52.65,18.98 51.64,23.36 C51.32,24.75 50.98,26.18 50.90,26.53 C50.41,28.56 48.46,36.98 48.21,38.18 C47.14,43.17 47.30,46.42 48.73,49.31 C50.89,53.67 55.36,55.19 62.03,53.84 C62.73,53.69 64.29,53.32 70.94,51.72 C85.20,48.29 84.71,48.43 86.36,47.63 C89.11,46.30 90.62,44.06 90.94,40.85 C91.24,37.60 90.22,35.04 87.54,32.41 C86.14,31.03 85.22,30.36 81.30,27.87 C77.04,25.14 75.92,23.99 72.66,19.03 C70.05,15.06 68.67,13.47 66.73,12.18 C64.96,11.01 63.40,10.53 61.30,10.55 C60.57,10.56 59.77,10.60 59.53,10.65 Z M14.76,42.73 C13.44,43.08 13.05,43.24 12.25,43.74 C11.68,44.10 10.93,44.79 10.53,45.31 C10.31,45.59 10.09,45.87 10.03,45.94 C9.94,46.05 9.71,46.55 9.39,47.28 C8.96,48.30 8.95,48.81 8.99,66.46 C9.03,84.69 9.01,83.94 9.54,85.10 C9.62,85.28 9.70,85.48 9.70,85.54 C9.70,85.61 9.75,85.66 9.80,85.66 C9.87,85.66 9.91,85.70 9.91,85.76 C9.91,86.29 11.68,88.01 12.82,88.57 C14.36,89.35 12.99,89.30 32.49,89.30 C50.05,89.30 50.05,89.30 50.79,89.06 C51.85,88.71 52.79,88.10 53.65,87.22 C54.69,86.16 55.23,85.22 55.55,83.87 C55.71,83.20 55.73,78.33 55.58,77.01 C55.35,75.05 55.09,73.42 54.75,71.94 C54.58,71.23 54.55,71.10 54.33,70.29 C53.49,67.25 51.98,63.76 50.35,61.08 C49.41,59.54 49.43,59.57 49.34,59.45 C49.29,59.39 49.03,59.02 48.76,58.64 C46.71,55.76 43.95,52.84 41.52,50.95 C41.18,50.69 40.85,50.42 40.78,50.37 C40.30,49.94 38.35,48.64 36.86,47.75 C33.92,46.01 29.18,44.14 26.21,43.56 C25.86,43.49 25.39,43.40 25.15,43.34 C22.64,42.78 16.05,42.39 14.76,42.73 Z"

@Composable
fun GeminiSparkle(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    isAnimating: Boolean = false
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val secondaryColor = MaterialTheme.colorScheme.secondary

    val basePath = remember {
        PathParser().parsePathString(BRAND_LOGO_PATH_DATA).toPath()
    }

    val infiniteTransition = rememberInfiniteTransition(label = "brand_logo_infinite")

    val infiniteTilt by infiniteTransition.animateFloat(
        initialValue = -7f,
        targetValue = 7f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "brand_logo_tilt"
    )

    val infinitePulse by infiniteTransition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "brand_logo_pulse"
    )

    val settledScale by animateFloatAsState(
        targetValue = if (isAnimating) infinitePulse else 1f,
        animationSpec = ExpressiveSpatialSpring,
        label = "brand_logo_scale_spring"
    )

    val settledTilt by animateFloatAsState(
        targetValue = if (isAnimating) infiniteTilt else 0f,
        animationSpec = ExpressiveSpatialSpring,
        label = "brand_logo_tilt_spring"
    )

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val scaleFactor = minOf(w, h) / 100f

        val brush = Brush.linearGradient(
            colors = listOf(primaryColor, tertiaryColor, secondaryColor),
            start = Offset(0f, 0f),
            end = Offset(100f, 100f)
        )

        rotate(degrees = settledTilt, pivot = Offset(cx, cy)) {
            scale(scale = settledScale, pivot = Offset(cx, cy)) {
                scale(scale = scaleFactor, pivot = Offset.Zero) {
                    drawPath(path = basePath, brush = brush)
                }
            }
        }
    }
}

@Composable
fun GeminiOfficialSparkle(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    isAnimating: Boolean = false
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val secondaryColor = MaterialTheme.colorScheme.secondary

    val infiniteTransition = rememberInfiniteTransition(label = "gemini_official_sparkle")

    val infinitePulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "gemini_official_sparkle_pulse"
    )

    val infiniteRotation by infiniteTransition.animateFloat(
        initialValue = -18f,
        targetValue = 18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "gemini_official_sparkle_rotation"
    )

    val settledScale by animateFloatAsState(
        targetValue = if (isAnimating) infinitePulse else 1f,
        animationSpec = ExpressiveSpatialSpring,
        label = "gemini_official_sparkle_scale_spring"
    )

    val settledRotation by animateFloatAsState(
        targetValue = if (isAnimating) infiniteRotation else 0f,
        animationSpec = ExpressiveSpatialSpring,
        label = "gemini_official_sparkle_rotation_spring"
    )

    val sparklePath = remember { Path() }

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) / 2f
        // Circular-arc cubic Bezier constant for the official 4-pointed Gemini star
        val k = r * 0.55228475f

        sparklePath.reset()
        sparklePath.moveTo(cx, cy - r)
        sparklePath.cubicTo(cx, cy - r + k, cx + r - k, cy, cx + r, cy)
        sparklePath.cubicTo(cx + r - k, cy, cx, cy + r - k, cx, cy + r)
        sparklePath.cubicTo(cx, cy + r - k, cx - r + k, cy, cx - r, cy)
        sparklePath.cubicTo(cx - r + k, cy, cx, cy - r + k, cx, cy - r)
        sparklePath.close()

        val brush = Brush.linearGradient(
            colors = listOf(primaryColor, tertiaryColor, secondaryColor),
            start = Offset(cx - r, cy - r),
            end = Offset(cx + r, cy + r)
        )

        rotate(degrees = settledRotation, pivot = Offset(cx, cy)) {
            scale(scale = settledScale, pivot = Offset(cx, cy)) {
                drawPath(path = sparklePath, brush = brush)
            }
        }
    }
}
