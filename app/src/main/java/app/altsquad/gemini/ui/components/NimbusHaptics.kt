package app.altsquad.gemini.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong

/**
 * Expressive Material 3 / Pixel-style tactile haptic engine for Nimbus.
 * Uses hardware VibrationEffect.Composition primitives on Android 11+ (API 30+)
 * with crisp fallbacks for older devices, and respects the in-app toggle.
 */
object NimbusHaptics {

    @Volatile
    var enabled: Boolean = true

    private val lastStreamTickMs = AtomicLong(0L)
    private val lastSpinTickMs = AtomicLong(0L)
    private val lastStretchTickMs = AtomicLong(0L)

    @Volatile
    private var cachedVibrator: Vibrator? = null

    private fun getVibrator(context: Context): Vibrator? {
        if (!enabled) return null
        cachedVibrator?.let { return if (it.hasVibrator()) it else null }
        val appCtx = context.applicationContext
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        cachedVibrator = vib
        return if (vib != null && vib.hasVibrator()) vib else null
    }

    private fun play(context: Context, effect: VibrationEffect?) {
        if (!enabled || effect == null) return
        val vib = getVibrator(context) ?: return
        try {
            vib.vibrate(effect)
        } catch (_: Throwable) {
            // Ignore devices that disallow vibration in restricted power modes
        }
    }

    private fun playCompositionOrFallback(
        context: Context,
        requiredPrimitives: IntArray,
        compose: (VibrationEffect.Composition) -> Unit,
        fallbackEffectId: Int,
        fallbackDurationMs: Long,
        fallbackAmplitude: Int
    ) {
        if (!enabled) return
        val vib = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                vib.areAllPrimitivesSupported(*requiredPrimitives)
            ) {
                val comp = VibrationEffect.startComposition()
                compose(comp)
                vib.vibrate(comp.compose())
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vib.vibrate(VibrationEffect.createPredefined(fallbackEffectId))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(fallbackDurationMs, fallbackAmplitude.coerceIn(1, 255)))
            }
        } catch (_: Throwable) {
            // Safe no-op
        }
    }

    /** Crisp micro-click for standard buttons, cards, and navigation rows. */
    fun tap(context: Context) {
        playCompositionOrFallback(
            context = context,
            requiredPrimitives = intArrayOf(VibrationEffect.Composition.PRIMITIVE_CLICK),
            compose = {
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.48f)
            },
            fallbackEffectId = VibrationEffect.EFFECT_CLICK,
            fallbackDurationMs = 10L,
            fallbackAmplitude = 72
        )
    }

    /** Ultra-light detent tick for tabs, chips, model pills, and drawer items. */
    fun tick(context: Context) {
        if (!enabled) return
        val vib = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.42f)
                    .compose()
                vib.vibrate(comp)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.36f)
                    .compose()
                vib.vibrate(comp)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(7L, 48))
            }
        } catch (_: Throwable) {
        }
    }

    /** Expressive 2-stage Material 3 switch feel: crisp click-in for ON, soft release for OFF. */
    fun toggle(context: Context, checked: Boolean) {
        if (checked) {
            playCompositionOrFallback(
                context = context,
                requiredPrimitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                compose = {
                    it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.38f)
                    it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.72f, 18)
                },
                fallbackEffectId = VibrationEffect.EFFECT_CLICK,
                fallbackDurationMs = 14L,
                fallbackAmplitude = 110
            )
        } else {
            playCompositionOrFallback(
                context = context,
                requiredPrimitives = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ),
                compose = {
                    it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.42f)
                    it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.28f, 16)
                },
                fallbackEffectId = VibrationEffect.EFFECT_TICK,
                fallbackDurationMs = 9L,
                fallbackAmplitude = 62
            )
        }
    }

    /** Upward launch tactile pulse when sending a message to Gemini or Agent. */
    fun send(context: Context) {
        playCompositionOrFallback(
            context = context,
            requiredPrimitives = intArrayOf(
                VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                VibrationEffect.Composition.PRIMITIVE_CLICK
            ),
            compose = {
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.56f)
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.78f, 20)
            },
            fallbackEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
            fallbackDurationMs = 16L,
            fallbackAmplitude = 135
        )
    }

    /** Delicate rate-limited micro-pulse while streaming tokens arrive. */
    fun streamTick(context: Context) {
        if (!enabled) return
        val now = SystemClock.uptimeMillis()
        val prev = lastStreamTickMs.get()
        if (now - prev < 92L || !lastStreamTickMs.compareAndSet(prev, now)) return

        val vib = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.17f)
                    .compose()
                vib.vibrate(comp)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.14f)
                    .compose()
                vib.vibrate(comp)
            } else {
                vib.vibrate(VibrationEffect.createOneShot(5L, 26))
            }
        } catch (_: Throwable) {
        }
    }

    /** Soft celebratory double-pulse when Gemini finishes generating a response. */
    fun responseComplete(context: Context) {
        playCompositionOrFallback(
            context = context,
            requiredPrimitives = intArrayOf(
                VibrationEffect.Composition.PRIMITIVE_TICK,
                VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
            ),
            compose = {
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.42f)
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.54f, 36)
            },
            fallbackEffectId = VibrationEffect.EFFECT_DOUBLE_CLICK,
            fallbackDurationMs = 14L,
            fallbackAmplitude = 95
        )
    }

    /** Crisp double-click confirmation for copy, save, create, or quote. */
    fun confirm(context: Context) {
        playCompositionOrFallback(
            context = context,
            requiredPrimitives = intArrayOf(VibrationEffect.Composition.PRIMITIVE_CLICK),
            compose = {
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.55f)
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.82f, 42)
            },
            fallbackEffectId = VibrationEffect.EFFECT_DOUBLE_CLICK,
            fallbackDurationMs = 15L,
            fallbackAmplitude = 120
        )
    }

    /** Firm double-thud for destructive actions, stop generation, or errors. */
    fun warning(context: Context) {
        if (!enabled) return
        val vib = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_THUD)
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.72f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.52f, 52)
                    .compose()
                vib.vibrate(comp)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(22L, 160))
            }
        } catch (_: Throwable) {
        }
    }

    // -------------------------------------------------------------------------
    // 3D Badge / Google Squish Interactive Haptics
    // -------------------------------------------------------------------------

    /** Tactile latch when holding & grabbing the 3D Gemini star to stretch it. */
    fun squishGrab(context: Context) {
        if (!enabled) return
        val vib = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                vib.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                )
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.44f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.48f, 16)
                    .compose()
                vib.vibrate(comp)
            } else {
                tap(context)
            }
        } catch (_: Throwable) {
        }
    }

    /** Progressive rubber-band tension tick while stretching the 3D star. */
    fun squishStretchTick(context: Context, tension01: Float) {
        if (!enabled) return
        val now = SystemClock.uptimeMillis()
        val prev = lastStretchTickMs.get()
        if (now - prev < 48L || !lastStretchTickMs.compareAndSet(prev, now)) return

        val scale = (0.22f + tension01.coerceIn(0f, 1f) * 0.52f).coerceIn(0.2f, 0.78f)
        val vib = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale)
                    .compose()
                vib.vibrate(comp)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale)
                    .compose()
                vib.vibrate(comp)
            } else {
                vib.vibrate(VibrationEffect.createOneShot(6L, (scale * 130).toInt().coerceIn(24, 140)))
            }
        } catch (_: Throwable) {
        }
    }

    /** Elastic snap-back thud + bounce when releasing a stretched 3D star. */
    fun squishSnapBack(context: Context, intensity01: Float) {
        val k = intensity01.coerceIn(0.35f, 1f)
        playCompositionOrFallback(
            context = context,
            requiredPrimitives = intArrayOf(
                VibrationEffect.Composition.PRIMITIVE_QUICK_FALL,
                VibrationEffect.Composition.PRIMITIVE_TICK
            ),
            compose = {
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.72f * k)
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.36f * k, 28)
            },
            fallbackEffectId = VibrationEffect.EFFECT_CLICK,
            fallbackDurationMs = 14L,
            fallbackAmplitude = (120 * k).toInt().coerceIn(40, 160)
        )
    }

    /** Playful 3-beat crouch -> lift -> land tactile rhythm on tapping the 3D star. */
    fun squishHop(context: Context) {
        if (!enabled) return
        val vib = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                vib.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_THUD
                )
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.60f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.54f, 38)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.38f, 64)
                    .compose()
                vib.vibrate(comp)
            } else {
                playCompositionOrFallback(
                    context = context,
                    requiredPrimitives = intArrayOf(
                        VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                        VibrationEffect.Composition.PRIMITIVE_CLICK
                    ),
                    compose = {
                        it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.58f)
                        it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.52f, 40)
                    },
                    fallbackEffectId = VibrationEffect.EFFECT_CLICK,
                    fallbackDurationMs = 14L,
                    fallbackAmplitude = 105
                )
            }
        } catch (_: Throwable) {
        }
    }

    /** Crisp rotational detent tick while spinning the 3D badge/star. */
    fun squishSpinTick(context: Context, speedNorm01: Float) {
        if (!enabled) return
        val now = SystemClock.uptimeMillis()
        val prev = lastSpinTickMs.get()
        if (now - prev < 54L || !lastSpinTickMs.compareAndSet(prev, now)) return

        val scale = (0.18f + speedNorm01.coerceIn(0f, 1f) * 0.42f).coerceIn(0.18f, 0.65f)
        val vib = getVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale)
                    .compose()
                vib.vibrate(comp)
            } else {
                vib.vibrate(VibrationEffect.createOneShot(5L, (scale * 110).toInt().coerceIn(20, 120)))
            }
        } catch (_: Throwable) {
        }
    }
}
