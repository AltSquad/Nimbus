package app.altsquad.gemini.shizuku

import android.hardware.input.InputManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Method
import kotlin.math.roundToInt

/**
 * Standalone shell helper launched via Shizuku (`app_process`) with shell UID 2000 (INJECT_EVENTS).
 * Injects real InputDevice.SOURCE_MOUSE + TOOL_TYPE_MOUSE MotionEvents into InputFlinger so
 * Android WindowManager renders and moves the REAL system mouse pointer across all apps,
 * identical to plugging in a physical USB/Bluetooth mouse.
 *
 * Protocol over stdin (one command per line):
 *   MOVE <x> <y> [durationMs]
 *   CLICK <x> <y>
 *   DRAG <x1> <y1> <x2> <y2> [durationMs]
 *   SCROLL <x> <y> <vscroll>
 *   QUIT
 */
object ShizukuMouseInjector {

    private var injectorTarget: Any? = null
    private var injectMethod: Method? = null
    private var currentX: Float = 540f
    private var currentY: Float = 1200f

    @JvmStatic
    fun main(args: Array<String>) {
        if (!initInputInjector()) {
            println("ERR:INJECT_INIT_FAILED")
            System.out.flush()
            return
        }
        println("READY")
        System.out.flush()

        val reader = BufferedReader(InputStreamReader(System.`in`))
        while (true) {
            val line = reader.readLine() ?: break
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.isEmpty() || parts[0].isBlank()) continue
            val cmd = parts[0].uppercase()
            try {
                when (cmd) {
                    "MOVE" -> {
                        val tx = parts.getOrNull(1)?.toFloatOrNull() ?: currentX
                        val ty = parts.getOrNull(2)?.toFloatOrNull() ?: currentY
                        val dur = parts.getOrNull(3)?.toLongOrNull()?.coerceIn(40L, 1200L) ?: 220L
                        smoothHoverTo(tx, ty, dur)
                        println("OK")
                    }
                    "CLICK" -> {
                        val tx = parts.getOrNull(1)?.toFloatOrNull() ?: currentX
                        val ty = parts.getOrNull(2)?.toFloatOrNull() ?: currentY
                        smoothHoverTo(tx, ty, 200L)
                        performMouseClick(tx, ty)
                        println("OK")
                    }
                    "DRAG" -> {
                        val x1 = parts.getOrNull(1)?.toFloatOrNull() ?: currentX
                        val y1 = parts.getOrNull(2)?.toFloatOrNull() ?: currentY
                        val x2 = parts.getOrNull(3)?.toFloatOrNull() ?: x1
                        val y2 = parts.getOrNull(4)?.toFloatOrNull() ?: y1
                        val dur = parts.getOrNull(5)?.toLongOrNull()?.coerceIn(80L, 2000L) ?: 320L
                        smoothHoverTo(x1, y1, 160L)
                        performMouseDrag(x1, y1, x2, y2, dur)
                        println("OK")
                    }
                    "SCROLL" -> {
                        val tx = parts.getOrNull(1)?.toFloatOrNull() ?: currentX
                        val ty = parts.getOrNull(2)?.toFloatOrNull() ?: currentY
                        val vscroll = parts.getOrNull(3)?.toFloatOrNull() ?: -3f
                        smoothHoverTo(tx, ty, 120L)
                        performMouseScroll(tx, ty, vscroll)
                        println("OK")
                    }
                    "QUIT", "EXIT" -> {
                        println("BYE")
                        System.out.flush()
                        break
                    }
                    else -> println("ERR:UNKNOWN_CMD")
                }
            } catch (t: Throwable) {
                println("ERR:${t.javaClass.simpleName}:${t.message}")
            }
            System.out.flush()
        }
    }

    private fun initInputInjector(): Boolean {
        // Android 14+ uses android.hardware.input.InputManagerGlobal; older Android uses InputManager.getInstance()
        val classNames = listOf(
            "android.hardware.input.InputManagerGlobal",
            "android.hardware.input.InputManager"
        )
        for (name in classNames) {
            try {
                val cls = Class.forName(name)
                val getInstance = cls.getMethod("getInstance")
                val instance = getInstance.invoke(null) ?: continue
                val method = cls.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
                injectorTarget = instance
                injectMethod = method
                return true
            } catch (_: Throwable) {
                // Try next class
            }
        }
        return false
    }

    private fun inject(event: MotionEvent) {
        try {
            injectMethod?.invoke(injectorTarget, event, 0 /* INJECT_INPUT_EVENT_MODE_ASYNC */)
        } finally {
            event.recycle()
        }
    }

    private fun buildMouseEvent(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float,
        buttonState: Int = 0,
        vScroll: Float = 0f
    ): MotionEvent {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_MOUSE
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                pressure = if (buttonState != 0) 1.0f else 0.0f
                size = 1.0f
                if (vScroll != 0f) {
                    setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll)
                }
            }
        )
        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            1,
            props,
            coords,
            0,
            buttonState,
            1.0f,
            1.0f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
    }

    private fun smoothHoverTo(targetX: Float, targetY: Float, durationMs: Long) {
        val startX = currentX
        val startY = currentY
        val steps = (durationMs / 16L).toInt().coerceIn(4, 36)
        val stepDelay = (durationMs / steps).coerceAtLeast(8L)
        for (i in 1..steps) {
            val t = i.toFloat() / steps.toFloat()
            // Ease-out cubic for natural mouse glide
            val eased = 1f - (1f - t) * (1f - t) * (1f - t)
            val nx = startX + (targetX - startX) * eased
            val ny = startY + (targetY - startY) * eased
            val now = SystemClock.uptimeMillis()
            inject(buildMouseEvent(now, now, MotionEvent.ACTION_HOVER_MOVE, nx, ny, 0))
            currentX = nx
            currentY = ny
            if (i < steps) Thread.sleep(stepDelay)
        }
    }

    private fun performMouseClick(x: Float, y: Float) {
        val downTime = SystemClock.uptimeMillis()
        inject(buildMouseEvent(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, MotionEvent.BUTTON_PRIMARY))
        inject(buildMouseEvent(downTime, downTime, MotionEvent.ACTION_BUTTON_PRESS, x, y, MotionEvent.BUTTON_PRIMARY))
        Thread.sleep(45L)
        val upTime = SystemClock.uptimeMillis()
        inject(buildMouseEvent(downTime, upTime, MotionEvent.ACTION_BUTTON_RELEASE, x, y, 0))
        inject(buildMouseEvent(downTime, upTime, MotionEvent.ACTION_UP, x, y, 0))
        inject(buildMouseEvent(upTime, upTime, MotionEvent.ACTION_HOVER_MOVE, x, y, 0))
        currentX = x
        currentY = y
    }

    private fun performMouseDrag(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {
        val downTime = SystemClock.uptimeMillis()
        inject(buildMouseEvent(downTime, downTime, MotionEvent.ACTION_DOWN, x1, y1, MotionEvent.BUTTON_PRIMARY))
        inject(buildMouseEvent(downTime, downTime, MotionEvent.ACTION_BUTTON_PRESS, x1, y1, MotionEvent.BUTTON_PRIMARY))
        val steps = (durationMs / 16L).toInt().coerceIn(6, 45)
        val stepDelay = (durationMs / steps).coerceAtLeast(8L)
        for (i in 1..steps) {
            val t = i.toFloat() / steps.toFloat()
            val nx = x1 + (x2 - x1) * t
            val ny = y1 + (y2 - y1) * t
            val now = SystemClock.uptimeMillis()
            inject(buildMouseEvent(downTime, now, MotionEvent.ACTION_MOVE, nx, ny, MotionEvent.BUTTON_PRIMARY))
            currentX = nx
            currentY = ny
            Thread.sleep(stepDelay)
        }
        val upTime = SystemClock.uptimeMillis()
        inject(buildMouseEvent(downTime, upTime, MotionEvent.ACTION_BUTTON_RELEASE, x2, y2, 0))
        inject(buildMouseEvent(downTime, upTime, MotionEvent.ACTION_UP, x2, y2, 0))
        inject(buildMouseEvent(upTime, upTime, MotionEvent.ACTION_HOVER_MOVE, x2, y2, 0))
    }

    private fun performMouseScroll(x: Float, y: Float, vscroll: Float) {
        val now = SystemClock.uptimeMillis()
        inject(buildMouseEvent(now, now, MotionEvent.ACTION_SCROLL, x, y, 0, vScroll = vscroll))
    }
}
