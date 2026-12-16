package app.altsquad.gemini.ui.theme

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

/**
 * Material 3 Expressive spring physics tokens.
 *
 * Spatial springs allow subtle, organic overshoot for position, size, and container transforms.
 * Effects springs are critically damped (no overshoot) for color, alpha, and elevation changes.
 */
object GeminiMotion {
    const val SpatialDampingRatio: Float = 0.72f
    const val SpatialStiffness: Float = 380f

    const val FastSpatialDampingRatio: Float = 0.76f
    const val FastSpatialStiffness: Float = 600f

    const val SlowSpatialDampingRatio: Float = 0.75f
    const val SlowSpatialStiffness: Float = 200f

    const val EffectsDampingRatio: Float = 1.0f
    const val EffectsStiffness: Float = 520f

    const val FastEffectsStiffness: Float = 900f
}

val ExpressiveSpatialSpring: SpringSpec<Float> = spring(
    dampingRatio = GeminiMotion.SpatialDampingRatio,
    stiffness = GeminiMotion.SpatialStiffness
)

val ExpressiveEffectsSpring: SpringSpec<Float> = spring(
    dampingRatio = GeminiMotion.EffectsDampingRatio,
    stiffness = GeminiMotion.EffectsStiffness
)

fun <T> expressiveSpatialSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
    dampingRatio = GeminiMotion.SpatialDampingRatio,
    stiffness = GeminiMotion.SpatialStiffness,
    visibilityThreshold = visibilityThreshold
)

fun <T> expressiveFastSpatialSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
    dampingRatio = GeminiMotion.FastSpatialDampingRatio,
    stiffness = GeminiMotion.FastSpatialStiffness,
    visibilityThreshold = visibilityThreshold
)

fun <T> expressiveSlowSpatialSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
    dampingRatio = GeminiMotion.SlowSpatialDampingRatio,
    stiffness = GeminiMotion.SlowSpatialStiffness,
    visibilityThreshold = visibilityThreshold
)

fun <T> expressiveEffectsSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
    dampingRatio = GeminiMotion.EffectsDampingRatio,
    stiffness = GeminiMotion.EffectsStiffness,
    visibilityThreshold = visibilityThreshold
)
