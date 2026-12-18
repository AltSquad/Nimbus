package app.altsquad.gemini.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.view.MotionEvent
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.BufferedInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.locks.ReentrantLock
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface
import kotlin.concurrent.withLock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

@Suppress("UNUSED_PARAMETER")
@Composable
fun Hero3DBadge(
    modifier: Modifier = Modifier,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.tertiary,
    surfaceColor: Color = MaterialTheme.colorScheme.surface,
    isMonochrome: Boolean = false,
    badgeAlpha: Float = 1f,
    showDashedOutline: Boolean = false,
    outlineColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    modelAssetPath: String = "models/nimbus_logo.binobj",
    isActiveSpin: Boolean = false,
    starState: Int = 0, // 0=IDLE, 1=LISTENING, 2=THINKING, 3=SPEAKING
    voiceLevel: Float = 0f,
    enableSquishPhysics: Boolean = modelAssetPath.contains("gemini_star"),
    canvasScale: Float = 1f,
    onTap: (() -> Unit)? = null,
    onDoubleTap: (() -> Unit)? = null,
    onDragMove: ((dx: Float, dy: Float) -> Unit)? = null,
    onDragStateChanged: ((isDragging: Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val effectiveAlpha = if (showDashedOutline) 0.80f else badgeAlpha.coerceIn(0f, 1f)
    val effectivePrimary = when {
        showDashedOutline -> Color(0xFF93A1B0)
        isMonochrome -> Color(0xFF9A9A9A)
        else -> primaryColor
    }
    val effectiveSecondary = when {
        showDashedOutline -> Color(0xFF6B7785)
        isMonochrome -> Color(0xFF686868)
        else -> secondaryColor
    }
    val effectiveSurface = when {
        showDashedOutline -> Color(0xFF47515C)
        isMonochrome -> Color(0xFF4A4A4A)
        else -> surfaceColor
    }

    val badgeView = remember(context, modelAssetPath, enableSquishPhysics, canvasScale) {
        Hero3DTextureView(context, modelAssetPath, enableSquishPhysics, canvasScale).apply {
            setColors(
                effectivePrimary,
                effectiveSecondary,
                effectiveSurface,
                effectiveAlpha
            )
            setActiveSpin(isActiveSpin)
            setStarVoiceState(starState, voiceLevel)
            setOnTapListener(onTap)
            setOnDoubleTapListener(onDoubleTap)
            setOnDragMoveListener(onDragMove)
            setOnDragStateChangedListener(onDragStateChanged)
        }
    }

    DisposableEffect(lifecycleOwner, badgeView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> badgeView.startInteractiveSession()
                Lifecycle.Event.ON_PAUSE -> badgeView.pauseInteractiveSession()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            badgeView.startInteractiveSession()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            badgeView.pauseInteractiveSession()
            badgeView.releaseResources()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { badgeView },
            modifier = Modifier.fillMaxSize(),
            update = { view ->
                view.setColors(
                    effectivePrimary,
                    effectiveSecondary,
                    effectiveSurface,
                    effectiveAlpha
                )
                view.setActiveSpin(isActiveSpin)
                view.setStarVoiceState(starState, voiceLevel)
                view.setOnTapListener(onTap)
                view.setOnDoubleTapListener(onDoubleTap)
                view.setOnDragMoveListener(onDragMove)
                view.setOnDragStateChangedListener(onDragStateChanged)
            }
        )
    }
}

@SuppressLint("ViewConstructor")
private class Hero3DTextureView(
    context: Context,
    modelAssetPath: String = "models/nimbus_logo.binobj",
    private val squishPhysicsEnabled: Boolean = false,
    private val canvasScale: Float = 1f
) :
    TextureView(context),
    TextureView.SurfaceTextureListener,
    SensorEventListener {

    private enum class DragMode { NONE, PENDING, SPIN, GRAB }

    private val renderer = Nimbus3DRenderer(
        context = context.applicationContext,
        modelAssetPath = modelAssetPath,
        squishEnabled = squishPhysicsEnabled,
        canvasScale = canvasScale
    )
    private var onTapCallback: (() -> Unit)? = null
    private var onDoubleTapCallback: (() -> Unit)? = null
    private var onDragMoveCallback: ((dx: Float, dy: Float) -> Unit)? = null
    private var onDragStateChangedCallback: ((isDragging: Boolean) -> Unit)? = null
    private var dragNotifiedActive = false
    private var downX = 0f
    private var downY = 0f
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var dragPullX = 0f
    private var dragPullY = 0f
    private var downTimeNs = 0L
    private var maxMoveSq = 0f
    private var dragMode = DragMode.NONE
    private var lastStretchTension = 0f
    private var spinAccumDeg = 0f
    private var lastTapTimeNs = 0L
    private var lastTapRawX = 0f
    private var lastTapRawY = 0f
    private var pendingSingleTapRunnable: Runnable? = null

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val tiltSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var renderThread: GLRenderThread? = null
    private var isSensorRegistered = false
    private var isSessionActive = false
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var lastTouchTimeNs = 0L
    private var velocityX = 0f
    private var velocityY = 0f
    private var isDragging = false

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun setColors(
        primary: Color,
        secondary: Color,
        surface: Color,
        alpha: Float = 1f
    ) {
        renderer.updateColors(primary, secondary, surface, alpha)
    }

    fun setActiveSpin(active: Boolean) {
        renderer.setActiveSpin(active)
    }

    fun setStarVoiceState(state: Int, level: Float) {
        renderer.setStarVoiceState(state, level)
    }

    fun setOnTapListener(callback: (() -> Unit)?) {
        onTapCallback = callback
    }

    fun setOnDoubleTapListener(callback: (() -> Unit)?) {
        onDoubleTapCallback = callback
    }

    fun setOnDragMoveListener(callback: ((dx: Float, dy: Float) -> Unit)?) {
        onDragMoveCallback = callback
    }

    fun setOnDragStateChangedListener(callback: ((isDragging: Boolean) -> Unit)?) {
        onDragStateChangedCallback = callback
    }

    fun startInteractiveSession() {
        isSessionActive = true
        val activeThread = renderThread
        if (activeThread != null) {
            activeThread.setPaused(false)
        } else {
            val st = surfaceTexture
            if (isAvailable && st != null && width > 0 && height > 0) {
                startRenderThread(st, width, height)
            }
        }
        registerTiltSensor()
    }

    fun pauseInteractiveSession() {
        pendingSingleTapRunnable?.let { removeCallbacks(it) }
        pendingSingleTapRunnable = null
        unregisterTiltSensor()
        isSessionActive = false
        renderThread?.setPaused(true)
    }

    fun releaseResources() {
        pendingSingleTapRunnable?.let { removeCallbacks(it) }
        pendingSingleTapRunnable = null
        unregisterTiltSensor()
        stopRenderThread()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        startRenderThread(surface, width, height)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        renderThread?.onSurfaceResized(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stopRenderThread()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun startRenderThread(surface: SurfaceTexture, width: Int, height: Int) {
        stopRenderThread()
        val thread = GLRenderThread(
            surfaceTexture = surface,
            initialWidth = width,
            initialHeight = height,
            renderer = renderer,
            initiallyPaused = !isSessionActive
        )
        renderThread = thread
        thread.start()
    }

    private fun stopRenderThread() {
        val thread = renderThread ?: return
        renderThread = null
        thread.requestExitAndWait()
    }

    private fun registerTiltSensor() {
        val manager = sensorManager ?: return
        val sensor = tiltSensor ?: return
        if (!isSensorRegistered) {
            isSensorRegistered = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    private fun unregisterTiltSensor() {
        if (isSensorRegistered) {
            sensorManager?.unregisterListener(this)
            isSensorRegistered = false
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.values.size < 3) return
        val gx = event.values[0]
        val gy = event.values[1]
        // Center pitch around typical handheld viewing tilt (~4.2 m/s^2 on Y axis)
        val normX = (gx / 9.81f).coerceIn(-1f, 1f)
        val normY = ((gy - 4.2f) / 9.81f).coerceIn(-1f, 1f)
        renderer.setSensorTarget(
            yawDeg = -normX * 26f,
            pitchDeg = normY * 22f
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (canvasScale > 1.05f && width > 0 && height > 0) {
                    val cx = width * 0.5f
                    val cy = height * 0.5f
                    val hitRadius = (min(width, height) * 0.5f / canvasScale) * 1.28f
                    val dist = hypot(event.x - cx, event.y - cy)
                    if (dist > hitRadius) {
                        return false
                    }
                }
                parent?.requestDisallowInterceptTouchEvent(true)
                isDragging = true
                dragNotifiedActive = false
                dragMode = if (squishPhysicsEnabled) DragMode.PENDING else DragMode.SPIN
                lastStretchTension = 0f
                spinAccumDeg = 0f
                downX = event.x
                downY = event.y
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                dragPullX = 0f
                dragPullY = 0f
                downTimeNs = System.nanoTime()
                maxMoveSq = 0f
                lastTouchX = event.x
                lastTouchY = event.y
                lastTouchTimeNs = downTimeNs
                velocityX = 0f
                velocityY = 0f
                renderer.setTouchDragging(true)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (isDragging) {
                    val now = System.nanoTime()
                    val dtSec = ((now - lastTouchTimeNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                    val dragMove = onDragMoveCallback
                    val rawDx = event.rawX - lastRawX
                    val rawDy = event.rawY - lastRawY
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    val dx = if (dragMove != null) rawDx else (event.x - lastTouchX)
                    val dy = if (dragMove != null) rawDy else (event.y - lastTouchY)
                    val totalDx = if (dragMove != null) (event.rawX - downRawX) else (event.x - downX)
                    val totalDy = if (dragMove != null) (event.rawY - downRawY) else (event.y - downY)
                    val moveSq = totalDx * totalDx + totalDy * totalDy
                    if (moveSq > maxMoveSq) maxMoveSq = moveSq
                    lastTouchX = event.x
                    lastTouchY = event.y
                    lastTouchTimeNs = now

                    if (dragMode == DragMode.PENDING) {
                        val slopPx = (6f * resources.displayMetrics.density).coerceAtLeast(8f)
                        if (moveSq >= slopPx * slopPx) {
                            val heldMs = (now - downTimeNs) / 1_000_000L
                            dragMode = if (heldMs >= 115L) {
                                renderer.beginSquishGrab()
                                NimbusHaptics.squishGrab(context)
                                DragMode.GRAB
                            } else {
                                DragMode.SPIN
                            }
                        }
                    }

                    if (dragMode != DragMode.PENDING && dragMove != null && !dragNotifiedActive) {
                        dragNotifiedActive = true
                        onDragStateChangedCallback?.invoke(true)
                    }

                    if (dragMode == DragMode.GRAB) {
                        if (dragMove != null) {
                            dragMove.invoke(rawDx, rawDy)
                            val velScale = (260f * resources.displayMetrics.density).coerceAtLeast(180f)
                            val targetPullX = ((rawDx / dtSec) / velScale).coerceIn(-1.25f, 1.25f)
                            val targetPullY = (-(rawDy / dtSec) / velScale).coerceIn(-1.25f, 1.25f)
                            dragPullX += (targetPullX - dragPullX) * 0.35f
                            dragPullY += (targetPullY - dragPullY) * 0.35f
                            renderer.updateSquishGrab(dragPullX, dragPullY)
                            val tension = (hypot(dragPullX, dragPullY) / 1.25f).coerceIn(0f, 1f)
                            if (abs(tension - lastStretchTension) >= 0.14f) {
                                lastStretchTension = tension
                                NimbusHaptics.squishStretchTick(context, tension)
                            }
                        } else {
                            val bodyRadius = (min(width, height) * 0.42f / canvasScale.coerceAtLeast(1f)).coerceAtLeast(24f)
                            val cx = width * 0.5f
                            val cy = height * 0.5f
                            val normPullX = (event.x - cx) / bodyRadius
                            val normPullY = -(event.y - cy) / bodyRadius
                            renderer.updateSquishGrab(normPullX, normPullY)
                            val tension = (hypot(normPullX, normPullY) / 1.45f).coerceIn(0f, 1f)
                            if (abs(tension - lastStretchTension) >= 0.14f) {
                                lastStretchTension = tension
                                NimbusHaptics.squishStretchTick(context, tension)
                            }
                        }
                    } else if (dragMode == DragMode.SPIN) {
                        dragMove?.invoke(rawDx, rawDy)
                        val scale = 0.44f
                        val dYaw = dx * scale
                        val dPitch = dy * scale
                        velocityX = dYaw / dtSec
                        velocityY = dPitch / dtSec
                        renderer.addTouchDrag(dYaw, dPitch)
                        spinAccumDeg += abs(dYaw) + abs(dPitch) * 0.5f
                        if (spinAccumDeg >= 52f) {
                            spinAccumDeg = 0f
                            val spd = (abs(velocityX) / 420f).coerceIn(0f, 1f)
                            NimbusHaptics.squishSpinTick(context, spd)
                        }
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (isDragging) {
                    isDragging = false
                    if (dragNotifiedActive) {
                        dragNotifiedActive = false
                        onDragStateChangedCallback?.invoke(false)
                    }
                    val finishedMode = dragMode
                    dragMode = DragMode.NONE
                    val elapsedMs = (System.nanoTime() - downTimeNs) / 1_000_000L
                    val isTap = event.actionMasked == MotionEvent.ACTION_UP &&
                        maxMoveSq < 400f && elapsedMs < 260L
                    if (finishedMode == DragMode.GRAB) {
                        renderer.endSquishGrab()
                        NimbusHaptics.squishSnapBack(context, lastStretchTension.coerceAtLeast(0.45f))
                    }
                    if (isTap) {
                        if (squishPhysicsEnabled) {
                            renderer.triggerSquishHop()
                            NimbusHaptics.squishHop(context)
                        } else {
                            renderer.releaseTouchDrag(flingYawVel = 180f, flingPitchVel = 0f)
                            NimbusHaptics.tap(context)
                        }
                        val doubleTap = onDoubleTapCallback
                        if (doubleTap != null) {
                            val nowNs = System.nanoTime()
                            val tapGapMs = (nowNs - lastTapTimeNs) / 1_000_000L
                            val tapDistPx = hypot(event.rawX - lastTapRawX, event.rawY - lastTapRawY)
                            val doubleTapSlopPx = 56f * resources.displayMetrics.density
                            if (lastTapTimeNs != 0L && tapGapMs <= 300L && tapDistPx <= doubleTapSlopPx) {
                                pendingSingleTapRunnable?.let { removeCallbacks(it) }
                                pendingSingleTapRunnable = null
                                lastTapTimeNs = 0L
                                doubleTap.invoke()
                            } else {
                                lastTapTimeNs = nowNs
                                lastTapRawX = event.rawX
                                lastTapRawY = event.rawY
                                pendingSingleTapRunnable?.let { removeCallbacks(it) }
                                val singleTap = onTapCallback
                                if (singleTap != null) {
                                    val r = Runnable {
                                        pendingSingleTapRunnable = null
                                        singleTap.invoke()
                                    }
                                    pendingSingleTapRunnable = r
                                    postDelayed(r, 270L)
                                }
                            }
                        } else {
                            onTapCallback?.invoke()
                        }
                    } else if (finishedMode == DragMode.GRAB) {
                        renderer.releaseTouchDrag(flingYawVel = 0f, flingPitchVel = 0f)
                    } else {
                        renderer.releaseTouchDrag(
                            flingYawVel = velocityX.coerceIn(-460f, 460f),
                            flingPitchVel = velocityY.coerceIn(-280f, 280f)
                        )
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private class GLRenderThread(
        private val surfaceTexture: SurfaceTexture,
        initialWidth: Int,
        initialHeight: Int,
        private val renderer: Nimbus3DRenderer,
        initiallyPaused: Boolean
    ) : Thread("Hero3DBadgeGL") {

        private val lock = ReentrantLock()
        private val condition = lock.newCondition()

        @Volatile
        private var running = true
        private var paused = initiallyPaused
        private var surfaceWidth = initialWidth
        private var surfaceHeight = initialHeight
        private var sizeChanged = true

        private var egl: EGL10? = null
        private var eglDisplay: EGLDisplay = EGL10.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL10.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL10.EGL_NO_SURFACE

        fun setPaused(pause: Boolean) {
            lock.withLock {
                if (paused != pause) {
                    paused = pause
                    if (!pause) {
                        renderer.resetFrameTimer()
                    }
                    condition.signalAll()
                }
            }
        }

        fun onSurfaceResized(width: Int, height: Int) {
            lock.withLock {
                surfaceWidth = width
                surfaceHeight = height
                sizeChanged = true
                condition.signalAll()
            }
        }

        fun requestExitAndWait() {
            lock.withLock {
                running = false
                paused = false
                condition.signalAll()
            }
            try {
                join(1000L)
            } catch (_: InterruptedException) {
                currentThread().interrupt()
            }
        }

        override fun run() {
            if (!initEgl()) {
                destroyEgl()
                return
            }

            try {
                renderer.onSurfaceCreated()

                while (running) {
                    var pendingResize = false
                    var w = 0
                    var h = 0

                    lock.withLock {
                        while (running && paused) {
                            try {
                                condition.await()
                            } catch (_: InterruptedException) {
                                running = false
                            }
                        }
                        if (!running) return@withLock
                        if (sizeChanged) {
                            pendingResize = true
                            w = surfaceWidth
                            h = surfaceHeight
                            sizeChanged = false
                        }
                    }

                    if (!running) break

                    if (pendingResize && w > 0 && h > 0) {
                        renderer.onSurfaceChanged(w, h)
                    }

                    val frameStartNs = System.nanoTime()
                    renderer.onDrawFrame()

                    val eglInstance = egl ?: break
                    if (!eglInstance.eglSwapBuffers(eglDisplay, eglSurface)) {
                        val err = eglInstance.eglGetError()
                        if (err == EGL10.EGL_BAD_SURFACE || err == EGL10.EGL_BAD_NATIVE_WINDOW) {
                            break
                        }
                    }

                    val elapsedNs = System.nanoTime() - frameStartNs
                    val remainingNs = TARGET_FRAME_NS - elapsedNs
                    if (remainingNs > 0L) {
                        lock.withLock {
                            if (running && !paused && !sizeChanged) {
                                try {
                                    condition.awaitNanos(remainingNs)
                                } catch (_: InterruptedException) {
                                    running = false
                                }
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
                // Exit cleanly if GL context or surface is invalidated during teardown
            } finally {
                try {
                    renderer.destroy()
                } catch (_: Throwable) {
                    // Ignore teardown errors
                }
                destroyEgl()
            }
        }

        private fun initEgl(): Boolean {
            val eglInstance = EGLContext.getEGL() as? EGL10 ?: return false
            egl = eglInstance

            val display = eglInstance.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
            if (display == null || display == EGL10.EGL_NO_DISPLAY) {
                return false
            }
            eglDisplay = display

            val version = IntArray(2)
            if (!eglInstance.eglInitialize(display, version)) {
                return false
            }

            val configAttribs = intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_NONE
            )

            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!eglInstance.eglChooseConfig(display, configAttribs, configs, 1, numConfigs) ||
                numConfigs[0] <= 0
            ) {
                return false
            }
            val config = configs[0] ?: return false

            val contextAttribs = intArrayOf(
                EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL10.EGL_NONE
            )
            val context = eglInstance.eglCreateContext(
                display,
                config,
                EGL10.EGL_NO_CONTEXT,
                contextAttribs
            )
            if (context == null || context == EGL10.EGL_NO_CONTEXT) {
                return false
            }
            eglContext = context

            val surface = eglInstance.eglCreateWindowSurface(display, config, surfaceTexture, null)
            if (surface == null || surface == EGL10.EGL_NO_SURFACE) {
                return false
            }
            eglSurface = surface

            return eglInstance.eglMakeCurrent(display, surface, surface, context)
        }

        private fun destroyEgl() {
            val eglInstance = egl ?: return
            if (eglDisplay != EGL10.EGL_NO_DISPLAY) {
                eglInstance.eglMakeCurrent(
                    eglDisplay,
                    EGL10.EGL_NO_SURFACE,
                    EGL10.EGL_NO_SURFACE,
                    EGL10.EGL_NO_CONTEXT
                )
                if (eglSurface != EGL10.EGL_NO_SURFACE) {
                    eglInstance.eglDestroySurface(eglDisplay, eglSurface)
                    eglSurface = EGL10.EGL_NO_SURFACE
                }
                if (eglContext != EGL10.EGL_NO_CONTEXT) {
                    eglInstance.eglDestroyContext(eglDisplay, eglContext)
                    eglContext = EGL10.EGL_NO_CONTEXT
                }
                eglInstance.eglTerminate(eglDisplay)
                eglDisplay = EGL10.EGL_NO_DISPLAY
            }
            egl = null
        }

        companion object {
            private const val EGL_CONTEXT_CLIENT_VERSION = 0x3098
            private const val EGL_OPENGL_ES2_BIT = 4
            private const val TARGET_FRAME_NS = 16_666_667L
        }
    }
}

private class Nimbus3DRenderer(
    private val context: Context,
    private val modelAssetPath: String = MODEL_ASSET_PATH,
    private val squishEnabled: Boolean = false,
    private val canvasScale: Float = 1f
) {
    @Volatile
    private var activeSpinEnabled = false
    @Volatile
    private var starVoiceState = 0 // 0=IDLE, 1=LISTENING, 2=THINKING, 3=SPEAKING
    @Volatile
    private var voiceLevelTarget = 0f
    private var smoothedVoiceLevel = 0f
    private var stateBlendListen = 0f
    private var stateBlendSpeak = 0f
    private var activeSpinSpeed = 0f
    private var activeSpinAngle = 0f

    fun setActiveSpin(active: Boolean) {
        activeSpinEnabled = active
    }

    fun setStarVoiceState(state: Int, level: Float) {
        starVoiceState = state
        voiceLevelTarget = level.coerceIn(0f, 1f)
    }

    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val worldMatrix = FloatArray(16)

    private var program = 0
    private var vboId = 0
    private var flecksTexId = 0
    private var vertexCount = 0

    // Shader attribute & uniform locations
    private var aPositionLoc = -1
    private var aNormalLoc = -1
    private var aTexCoordLoc = -1
    private var uVpMatrixLoc = -1
    private var uWorldMatrixLoc = -1
    private var uWhipLocalLoc = -1
    private var uWhipBendLoc = -1
    private var uPullStretchLoc = -1
    private var uSpinStretchLoc = -1
    private var uThinkWaveLoc = -1
    private var uNormalMapLoc = -1
    private var uColor1Loc = -1
    private var uColor2Loc = -1
    private var uSurfaceColorLoc = -1
    private var uXOffsetLoc = -1
    private var uParallaxLoc = -1
    private var uAlphaLoc = -1
    private var uSpec1Loc = -1
    private var uSpec2Loc = -1
    private var uNormalSpecLoc = -1

    // Volatile theme colors updated from Compose thread
    @Volatile private var primaryR = 0.56f
    @Volatile private var primaryG = 0.72f
    @Volatile private var primaryB = 1.0f

    @Volatile private var secondaryR = 0.80f
    @Volatile private var secondaryG = 0.62f
    @Volatile private var secondaryB = 0.98f

    @Volatile private var surfaceR = 0.08f
    @Volatile private var surfaceG = 0.08f
    @Volatile private var surfaceB = 0.10f
    @Volatile private var badgeAlpha = 1f

    // Physical tilt spring state
    @Volatile private var sensorTargetYaw = 0f
    @Volatile private var sensorTargetPitch = 0f
    private var sensorYaw = 0f
    private var sensorPitch = 0f
    private var sensorYawVel = 0f
    private var sensorPitchVel = 0f

    // Interactive touch-drag & Google Squish physics state
    private val touchLock = Any()
    private var touchDragging = false
    private var touchYaw = 0f
    private var touchPitch = 0f
    private var touchYawVel = 0f
    private var touchPitchVel = 0f

    // Squish Grab-Pull spring (ported from Google squishCore Kn class)
    private var grabHeld = false
    private var grabTargetPullX = 0f
    private var grabTargetPullY = 0f
    private var grabTargetYaw = 0f
    private var grabTargetPitch = 0f
    private var pullX = 0f
    private var pullY = 0f
    private var velPullX = 0f
    private var velPullY = 0f
    private var pullAxisX = 1f
    private var pullAxisY = 0f

    // Squish Soft-Body Rotational Lag & Limb Whip (ported from squishCore ci.step)
    private var jPrevYawRad = 0f
    private var jLag = 0f
    private var jLagVel = 0f
    private var jSq = 0f
    private var jSqVel = 0f
    private var jBendC2 = 0f
    private var jBendC2Vel = 0f
    private var jBendC3 = 0f
    private var jBendC3Vel = 0f

    // Squish Tap-Hop gesture (ported from squishCore actPop / single_hop)
    private var hopActive = false
    private var hopTime = 0f

    // Squish Thinking Surge Wave (ported from squishCore applyThinkingPulseBend)
    private var thinkWaveW = 0f
    private var thinkWavePhi = 0f

    // Animation timing
    @Volatile private var lastFrameNs = 0L
    private var elapsedSec = 0f
    private var enterAlpha = 0f
    private var xOffset = 0f
    private var cameraZ = 3.55f

    fun updateColors(
        primary: Color,
        secondary: Color,
        surface: Color,
        alpha: Float = 1f
    ) {
        primaryR = primary.red
        primaryG = primary.green
        primaryB = primary.blue

        secondaryR = secondary.red
        secondaryG = secondary.green
        secondaryB = secondary.blue

        surfaceR = surface.red
        surfaceG = surface.green
        surfaceB = surface.blue

        badgeAlpha = alpha.coerceIn(0f, 1f)
    }

    fun setSensorTarget(yawDeg: Float, pitchDeg: Float) {
        sensorTargetYaw = yawDeg
        sensorTargetPitch = pitchDeg
    }

    fun setTouchDragging(dragging: Boolean) {
        synchronized(touchLock) {
            touchDragging = dragging
            if (dragging) {
                touchYawVel = 0f
                touchPitchVel = 0f
            }
        }
    }

    fun addTouchDrag(deltaYaw: Float, deltaPitch: Float) {
        synchronized(touchLock) {
            touchYaw = (touchYaw + deltaYaw).coerceIn(-180f, 180f)
            touchPitch = (touchPitch + deltaPitch).coerceIn(-65f, 65f)
        }
    }

    fun beginSquishGrab() {
        synchronized(touchLock) {
            grabHeld = true
            grabTargetPullX = 0f
            grabTargetPullY = 0f
            grabTargetYaw = touchYaw
            grabTargetPitch = touchPitch
        }
    }

    fun updateSquishGrab(normX: Float, normY: Float) {
        synchronized(touchLock) {
            val mag = hypot(normX, normY)
            // Exact Google Kn.updateHeld tanh saturation
            val sat = if (mag > 1e-5f) {
                min(min(0.88f, mag * 0.72f), 1.35f * tanh(mag * 0.68f))
            } else {
                0f
            }
            grabTargetPullX = if (mag > 1e-5f) (normX / mag) * sat else 0f
            grabTargetPullY = if (mag > 1e-5f) (normY / mag) * sat else 0f
            grabTargetYaw = 34f * tanh(normX * 0.75f)
            grabTargetPitch = -22f * tanh(normY * 0.65f)
        }
    }

    fun endSquishGrab() {
        synchronized(touchLock) {
            grabHeld = false
            grabTargetPullX = 0f
            grabTargetPullY = 0f
            velPullX = velPullX.coerceIn(-14f, 14f)
            velPullY = velPullY.coerceIn(-14f, 14f)
        }
    }

    fun triggerSquishHop() {
        synchronized(touchLock) {
            touchDragging = false
            grabHeld = false
            hopActive = true
            hopTime = 0f
            touchYawVel = 240f
            touchPitchVel = -36f
        }
    }

    fun releaseTouchDrag(flingYawVel: Float, flingPitchVel: Float) {
        synchronized(touchLock) {
            touchDragging = false
            touchYawVel = flingYawVel * 0.48f
            touchPitchVel = flingPitchVel * 0.35f
        }
    }

    fun resetFrameTimer() {
        lastFrameNs = System.nanoTime()
    }

    fun onSurfaceCreated() {
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        destroy()
        initProgram()
        loadMeshFromAssets()
        loadFlecksTexture()

        lastFrameNs = System.nanoTime()
        enterAlpha = 0f
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.toFloat()
        val baseCamZ = (if (squishEnabled) 3.72f else 3.55f) * canvasScale.coerceAtLeast(1f)
        cameraZ = if (aspect < 1f) baseCamZ / aspect else baseCamZ
        Matrix.perspectiveM(projectionMatrix, 0, 38f, aspect, 0.5f, 36f)
    }

    fun onDrawFrame() {
        val now = System.nanoTime()
        val dt = if (lastFrameNs == 0L) {
            0.016f
        } else {
            ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        }
        lastFrameNs = now
        elapsedSec += dt

        if (enterAlpha < 1f) {
            enterAlpha = (enterAlpha + dt / 0.28f).coerceAtMost(1f)
        }

        // Smooth voice-state blends & voice level envelope
        val isListeningState = starVoiceState == 1
        val isThinkingState = activeSpinEnabled || starVoiceState == 2
        val isSpeakingState = starVoiceState == 3
        val vTarget = if (isListeningState) voiceLevelTarget else 0f
        val vRate = if (vTarget > smoothedVoiceLevel) 16f else 6.5f
        smoothedVoiceLevel += (vTarget - smoothedVoiceLevel) * (1f - exp(-vRate * dt))
        stateBlendListen += ((if (isListeningState) 1f else 0f) - stateBlendListen) * (1f - exp(-7f * dt))
        stateBlendSpeak += ((if (isSpeakingState) 1f else 0f) - stateBlendSpeak) * (1f - exp(-7f * dt))

        val vocalCadence = if (stateBlendSpeak > 0.01f) {
            (0.5f + 0.5f * sin(elapsedSec * 9.2f) * cos(elapsedSec * 3.8f)).coerceIn(0f, 1f) * stateBlendSpeak
        } else 0f

        // State-driven flecks (sparkles) drift speed inside the 3D star
        val flecksSpeed = when {
            isThinkingState -> 0.21f
            stateBlendListen > 0.05f -> 0.085f + smoothedVoiceLevel * 0.24f
            stateBlendSpeak > 0.05f -> 0.12f + vocalCadence * 0.18f
            else -> 0.032f
        }
        xOffset = (xOffset + dt * flecksSpeed) % 1f

        // Spring-damped physical tilt (critically damped feel)
        run {
            val stiffness = 58f
            val damping = 13.5f
            val ay = (sensorTargetYaw - sensorYaw) * stiffness - sensorYawVel * damping
            val ap = (sensorTargetPitch - sensorPitch) * stiffness - sensorPitchVel * damping
            sensorYawVel += ay * dt
            sensorPitchVel += ap * dt
            sensorYaw += sensorYawVel * dt
            sensorPitch += sensorPitchVel * dt
        }

        // Interactive touch drag + Google Squish grab-pull spring
        val currentTouchYaw: Float
        val currentTouchPitch: Float
        val currentTouchYawVel: Float
        var hopLiftY = 0f
        var hopSquash = 0f
        var hopRoll = 0f
        var hopBendC2Y = 0f

        synchronized(touchLock) {
            if (grabHeld) {
                val follow = 1f - exp(-28f * dt)
                val prevPx = pullX
                val prevPy = pullY
                pullX += (grabTargetPullX - pullX) * follow
                pullY += (grabTargetPullY - pullY) * follow
                velPullX = velPullX * 0.65f + ((pullX - prevPx) / dt) * 0.35f
                velPullY = velPullY * 0.65f + ((pullY - prevPy) / dt) * 0.35f
                touchYaw += (grabTargetYaw - touchYaw) * follow
                touchPitch += (grabTargetPitch - touchPitch) * follow
            } else {
                // Elastic gummy snap-back spring (Google squishCore Bn=13.8, Vn=0.56)
                val pullOmega = 13.8f
                val pullZeta = 0.56f
                val axP = pullOmega * pullOmega * (-pullX) - 2f * pullZeta * pullOmega * velPullX
                val ayP = pullOmega * pullOmega * (-pullY) - 2f * pullZeta * pullOmega * velPullY
                velPullX += axP * dt
                velPullY += ayP * dt
                pullX = (pullX + velPullX * dt).coerceIn(-1.25f, 1.25f)
                pullY = (pullY + velPullY * dt).coerceIn(-1.25f, 1.25f)
                if (abs(pullX) < 1e-4f && abs(velPullX) < 1e-3f) {
                    pullX = 0f
                    velPullX = 0f
                }
                if (abs(pullY) < 1e-4f && abs(velPullY) < 1e-3f) {
                    pullY = 0f
                    velPullY = 0f
                }

                if (!touchDragging) {
                    val stiffness = if (squishEnabled) 42f else 36f
                    val damping = if (squishEnabled) 7.4f else 8.2f
                    val ay = (-touchYaw) * stiffness - touchYawVel * damping
                    val ap = (-touchPitch) * stiffness - touchPitchVel * damping
                    touchYawVel += ay * dt
                    touchPitchVel += ap * dt
                    touchYaw += touchYawVel * dt
                    touchPitch += touchPitchVel * dt
                    if (abs(touchYaw) < 0.02f && abs(touchYawVel) < 0.05f) {
                        touchYaw = 0f
                        touchYawVel = 0f
                    }
                    if (abs(touchPitch) < 0.02f && abs(touchPitchVel) < 0.05f) {
                        touchPitch = 0f
                        touchPitchVel = 0f
                    }
                }
            }

            val pullMag = hypot(pullX, pullY)
            if (pullMag > 1e-4f) {
                pullAxisX = pullX / pullMag
                pullAxisY = pullY / pullMag
            }

            if (hopActive) {
                hopTime += dt
                val dur = 0.68f
                if (hopTime >= dur) {
                    hopActive = false
                    hopTime = 0f
                } else {
                    val u = hopTime / dur
                    if (u < 0.16f) {
                        val c = sin((u / 0.16f) * PI.toFloat())
                        hopLiftY = -0.05f * c
                        hopSquash = -0.11f * c
                        hopBendC2Y = 0.12f * c
                    } else if (u < 0.62f) {
                        val h = (u - 0.16f) / 0.46f
                        val arc = sin(h * PI.toFloat())
                        hopLiftY = 0.18f * arc
                        hopSquash = 0.12f * sin(h * PI.toFloat() * 2f)
                        hopRoll = 7.5f * sin(h * PI.toFloat())
                        hopBendC2Y = -0.14f * cos(h * PI.toFloat())
                    } else {
                        val l = (u - 0.62f) / 0.38f
                        val damp = exp(-4.8f * l) * cos(l * PI.toFloat() * 2.5f)
                        hopSquash = -0.09f * damp
                        hopBendC2Y = 0.08f * damp
                    }
                }
            }

            currentTouchYaw = touchYaw
            currentTouchPitch = touchPitch
            currentTouchYawVel = touchYawVel
        }

        // Gentle idle floating sway (matching Google idleBob harmonics)
        val idleYaw = if (squishEnabled) {
            sin(elapsedSec * 0.62f) * 8.5f + sin(elapsedSec * 1.21f + 1.0f) * 2.5f
        } else {
            sin(elapsedSec * 1.15f) * 6.5f
        }
        val idlePitch = if (squishEnabled) {
            sin(elapsedSec * 0.51f + 0.7f) * 5.8f + sin(elapsedSec * 1.05f + 2.1f) * 1.6f
        } else {
            cos(elapsedSec * 0.85f) * 3.8f
        }
        val idleRoll = if (squishEnabled) {
            sin(elapsedSec * 0.44f + 1.9f) * 2.8f + hopRoll
        } else {
            0f
        }
        val idleBobY = if (squishEnabled) {
            (sin(elapsedSec * 1.9f) * 0.036f + sin(elapsedSec * 0.73f + 1.3f) * 0.015f) + hopLiftY
        } else {
            sin(elapsedSec * 1.45f) * 0.045f
        }

        val targetSpinSpeed = if (isThinkingState) 205f else 0f
        activeSpinSpeed += (targetSpinSpeed - activeSpinSpeed) * (dt * 4.5f).coerceAtMost(1f)
        if (activeSpinSpeed > 0.5f) {
            activeSpinAngle = (activeSpinAngle + activeSpinSpeed * dt) % 360f
        } else if (activeSpinAngle > 0.5f) {
            val shortest = if (activeSpinAngle > 180f) activeSpinAngle - 360f else activeSpinAngle
            activeSpinAngle = (activeSpinAngle - shortest * (dt * 6f).coerceAtMost(1f) + 360f) % 360f
            if (activeSpinAngle < 0.5f || activeSpinAngle > 359.5f) activeSpinAngle = 0f
        }

        val totalYaw = sensorYaw + currentTouchYaw + idleYaw + activeSpinAngle
        val totalPitch = (sensorPitch + currentTouchPitch + idlePitch).coerceIn(-75f, 75f)

        // Compute Google Squish soft-body deformation uniforms
        var whipSx = 1f
        var whipSy = 1f
        var whipTwistY = 0f
        var whipZCup = 0f
        var whipC2 = 0f
        var whipC3 = 0f
        var whipC2Y = 0f
        var pullLen = 0f
        var spinSx = 1f
        var spinSy = 1f
        var spinSz = 1f
        var thinkBendAmp = 0f
        var thinkZShift = 0f
        var thinkCurl = 0f

        if (squishEnabled) {
            val yawRad = totalYaw * (PI.toFloat() / 180f)
            var dYaw = yawRad - jPrevYawRad
            if (abs(dYaw) > 1.35f) {
                jLag += Math.round(dYaw / PI.toFloat()) * PI.toFloat()
            }
            jPrevYawRad = yawRad

            // Soft-body rotational lag & limb whip springs
            val lagOmega = 11.5f
            val lagZeta = 0.44f
            val aLag = lagOmega * lagOmega * (yawRad - jLag) - 2f * lagZeta * lagOmega * jLagVel
            jLagVel += aLag * dt
            jLag += jLagVel * dt

            val targetSq = (hopSquash + (abs(jLagVel) * 0.012f).coerceAtMost(0.05f)).coerceIn(-0.14f, 0.14f)
            val sqOmega = 12.5f
            val sqZeta = 0.48f
            val aSq = sqOmega * sqOmega * (targetSq - jSq) - 2f * sqZeta * sqOmega * jSqVel
            jSqVel += aSq * dt
            jSq += jSqVel * dt

            val targetC2 = (-0.12f * tanh(jLagVel * 0.16f)).coerceIn(-0.18f, 0.18f)
            val targetC3 = (0.14f * tanh((yawRad - jLag) * 0.85f)).coerceIn(-0.16f, 0.16f)
            val bOmega = 10.5f
            val bZeta = 0.46f
            jBendC2Vel += (bOmega * bOmega * (targetC2 - jBendC2) - 2f * bZeta * bOmega * jBendC2Vel) * dt
            jBendC2 += jBendC2Vel * dt
            jBendC3Vel += (bOmega * bOmega * (targetC3 - jBendC3) - 2f * bZeta * bOmega * jBendC3Vel) * dt
            jBendC3 += jBendC3Vel * dt

            whipSy = (1f + jSq).coerceIn(0.84f, 1.18f)
            whipSx = (1f / sqrt(max(whipSy, 0.5f))).coerceIn(0.84f, 1.18f)
            whipTwistY = (0.34f * tanh((jLag - yawRad) * 0.65f))
            whipZCup = (-0.16f * tanh(abs(jLagVel) * 0.14f))
            whipC2 = jBendC2
            whipC3 = jBendC3
            whipC2Y = hopBendC2Y

            pullLen = (pullX * pullAxisX + pullY * pullAxisY).coerceIn(-1.25f, 1.25f)

            val spinRateRad = abs(currentTouchYawVel + activeSpinSpeed) * (PI.toFloat() / 180f)
            val stretchAmt = (0.09f * tanh(spinRateRad * 0.18f)).coerceIn(0f, 0.11f)
            spinSx = 1f + stretchAmt
            spinSy = 1f + stretchAmt * 0.25f
            spinSz = 1f / (1f + stretchAmt * 0.72f)

            // Subtle live voice / speaking squish directly on the 3D star mesh
            if (stateBlendListen > 0.01f) {
                val listenPulse = (sin(elapsedSec * 4.2f) * 0.035f + smoothedVoiceLevel * 0.14f) * stateBlendListen
                whipSy = (whipSy + listenPulse).coerceIn(0.84f, 1.24f)
                whipSx = (whipSx + listenPulse * 0.85f).coerceIn(0.84f, 1.22f)
            }
            if (stateBlendSpeak > 0.01f) {
                val speakPulseY = (vocalCadence - 0.35f) * 0.16f
                val speakPulseX = (0.35f - vocalCadence) * 0.07f + vocalCadence * 0.09f
                whipSy = (whipSy + speakPulseY).coerceIn(0.84f, 1.22f)
                whipSx = (whipSx + speakPulseX).coerceIn(0.84f, 1.20f)
            }

            // Thinking pulse wave fade-in/out
            val targetWave = if (isThinkingState) 1f else 0f
            thinkWaveW += (targetWave - thinkWaveW) * (1f - exp(-dt * if (targetWave > thinkWaveW) 4.8f else 8.5f))
            if (thinkWaveW < 1e-4f && targetWave == 0f) thinkWaveW = 0f
            if (thinkWaveW > 1e-4f) {
                thinkWavePhi = (thinkWavePhi + dt * 3.8f) % (2f * PI.toFloat())
                thinkBendAmp = 0.13f * thinkWaveW
                thinkZShift = 0.035f * sin(thinkWavePhi) * thinkWaveW
                thinkCurl = 0.16f * thinkWaveW
            }
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        if (program == 0 || vboId == 0 || vertexCount <= 0) return

        Matrix.setLookAtM(viewMatrix, 0, 0f, 0f, cameraZ, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        val stateBobY = (sin(elapsedSec * 6.4f) * 0.032f * stateBlendSpeak) + (smoothedVoiceLevel * 0.045f * stateBlendListen)
        val stateRoll = (sin(elapsedSec * 4.4f) * 6.5f * stateBlendSpeak) + (sin(elapsedSec * 3.1f) * 4.0f * stateBlendListen)
        val statePitchExtra = (sin(elapsedSec * 5.6f) * 7.5f * stateBlendSpeak) - (smoothedVoiceLevel * 9.0f * stateBlendListen)
        val stateScale = 1f + (smoothedVoiceLevel * 0.11f * stateBlendListen) + (vocalCadence * 0.085f)

        Matrix.setIdentityM(worldMatrix, 0)
        Matrix.translateM(worldMatrix, 0, 0f, idleBobY + stateBobY, 0f)
        if (stateScale != 1f) {
            Matrix.scaleM(worldMatrix, 0, stateScale, stateScale, stateScale)
        }
        val combinedRoll = idleRoll + stateRoll
        if (combinedRoll != 0f) {
            Matrix.rotateM(worldMatrix, 0, combinedRoll, 0f, 0f, 1f)
        }
        Matrix.rotateM(worldMatrix, 0, (totalPitch + statePitchExtra).coerceIn(-75f, 75f), 1f, 0f, 0f)
        Matrix.rotateM(worldMatrix, 0, totalYaw, 0f, 1f, 0f)

        val stride = 8 * 4 // 3 pos + 3 normal + 2 uv floats
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)

        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glUseProgram(program)

        GLES20.glUniformMatrix4fv(uVpMatrixLoc, 1, false, vpMatrix, 0)
        GLES20.glUniformMatrix4fv(uWorldMatrixLoc, 1, false, worldMatrix, 0)
        GLES20.glUniform4f(uWhipLocalLoc, whipSx, whipSy, whipTwistY, whipZCup)
        GLES20.glUniform3f(uWhipBendLoc, whipC2, whipC3, whipC2Y)
        GLES20.glUniform4f(uPullStretchLoc, pullLen, 0f, pullAxisX, pullAxisY)
        GLES20.glUniform3f(uSpinStretchLoc, spinSx, spinSy, spinSz)
        GLES20.glUniform4f(uThinkWaveLoc, thinkBendAmp, thinkZShift, thinkWavePhi, thinkCurl)

        GLES20.glUniform3f(uColor1Loc, primaryR, primaryG, primaryB)
        GLES20.glUniform3f(uColor2Loc, secondaryR, secondaryG, secondaryB)
        GLES20.glUniform3f(uSurfaceColorLoc, surfaceR, surfaceG, surfaceB)
        GLES20.glUniform1f(uXOffsetLoc, xOffset)
        GLES20.glUniform2f(
            uParallaxLoc,
            (totalYaw * (PI.toFloat() / 180f)) * 0.22f,
            (totalPitch * (PI.toFloat() / 180f)) * 0.22f
        )
        GLES20.glUniform1f(uAlphaLoc, enterAlpha * badgeAlpha)
        val dynamicSpec1 = 1.35f + (smoothedVoiceLevel * 0.48f * stateBlendListen) + (vocalCadence * 0.35f) + (if (isThinkingState) 0.28f else 0f)
        val dynamicNormalSpec = when {
            isThinkingState -> 1.15f + 0.35f * sin(elapsedSec * 6.2f)
            stateBlendListen > 0.05f -> 0.85f + smoothedVoiceLevel * 1.15f
            stateBlendSpeak > 0.05f -> 0.90f + vocalCadence * 0.95f
            else -> 0.58f
        }
        GLES20.glUniform1f(uSpec1Loc, dynamicSpec1)
        GLES20.glUniform1f(uSpec2Loc, 0.28f)
        GLES20.glUniform1f(uNormalSpecLoc, dynamicNormalSpec)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, flecksTexId)
        GLES20.glUniform1i(uNormalMapLoc, 0)

        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 3, GLES20.GL_FLOAT, false, stride, 0)

        GLES20.glEnableVertexAttribArray(aNormalLoc)
        GLES20.glVertexAttribPointer(aNormalLoc, 3, GLES20.GL_FLOAT, false, stride, 3 * 4)

        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, stride, 6 * 4)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)

        GLES20.glDisableVertexAttribArray(aPositionLoc)
        GLES20.glDisableVertexAttribArray(aNormalLoc)
        GLES20.glDisableVertexAttribArray(aTexCoordLoc)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    fun destroy() {
        if (vboId != 0) {
            GLES20.glDeleteBuffers(1, intArrayOf(vboId), 0)
            vboId = 0
        }
        if (flecksTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(flecksTexId), 0)
            flecksTexId = 0
        }
        if (program != 0) {
            GLES20.glDeleteProgram(program)
            program = 0
        }
        vertexCount = 0
    }

    private fun initProgram() {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)

        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(prog)
            GLES20.glDeleteProgram(prog)
            throw RuntimeException("Hero3DBadge shader link failed: $log")
        }

        program = prog
        aPositionLoc = GLES20.glGetAttribLocation(prog, "a_Position")
        aNormalLoc = GLES20.glGetAttribLocation(prog, "a_Normal")
        aTexCoordLoc = GLES20.glGetAttribLocation(prog, "a_TexCoord")
        uVpMatrixLoc = GLES20.glGetUniformLocation(prog, "u_VPMatrix")
        uWorldMatrixLoc = GLES20.glGetUniformLocation(prog, "u_WorldMatrix")
        uWhipLocalLoc = GLES20.glGetUniformLocation(prog, "u_WhipLocal")
        uWhipBendLoc = GLES20.glGetUniformLocation(prog, "u_WhipBend")
        uPullStretchLoc = GLES20.glGetUniformLocation(prog, "u_PullStretch")
        uSpinStretchLoc = GLES20.glGetUniformLocation(prog, "u_SpinStretch")
        uThinkWaveLoc = GLES20.glGetUniformLocation(prog, "u_ThinkWave")
        uNormalMapLoc = GLES20.glGetUniformLocation(prog, "u_NormalMap")
        uColor1Loc = GLES20.glGetUniformLocation(prog, "u_GradientColor1")
        uColor2Loc = GLES20.glGetUniformLocation(prog, "u_GradientColor2")
        uSurfaceColorLoc = GLES20.glGetUniformLocation(prog, "u_SurfaceColor")
        uXOffsetLoc = GLES20.glGetUniformLocation(prog, "u_XOffset")
        uParallaxLoc = GLES20.glGetUniformLocation(prog, "u_Parallax")
        uAlphaLoc = GLES20.glGetUniformLocation(prog, "u_Alpha")
        uSpec1Loc = GLES20.glGetUniformLocation(prog, "u_Spec1")
        uSpec2Loc = GLES20.glGetUniformLocation(prog, "u_Spec2")
        uNormalSpecLoc = GLES20.glGetUniformLocation(prog, "u_NormalSpec")
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("Hero3DBadge shader compile failed: $log")
        }
        return shader
    }

    private fun loadMeshFromAssets() {
        val bytes = context.assets.open(modelAssetPath).use { raw ->
            BufferedInputStream(raw, 16384).readBytes()
        }
        if (bytes.size < 4) return

        val headerBuf = ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN)
        val count = headerBuf.int
        val expectedDataBytes = count * 8 * 4
        if (count <= 0 || bytes.size < 4 + expectedDataBytes) return

        val vertexBuffer = ByteBuffer.allocateDirect(expectedDataBytes)
            .order(ByteOrder.nativeOrder())
        val floatView = ByteBuffer.wrap(bytes, 4, expectedDataBytes)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asFloatBuffer()
        vertexBuffer.asFloatBuffer().put(floatView)
        vertexBuffer.position(0)

        val buffers = IntArray(1)
        GLES20.glGenBuffers(1, buffers, 0)
        vboId = buffers[0]
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, expectedDataBytes, vertexBuffer, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        vertexCount = count
    }

    private fun loadFlecksTexture() {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        flecksTexId = textures[0]

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, flecksTexId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)

        context.assets.open(FLECKS_ASSET_PATH).use { stream ->
            val bitmap = BitmapFactory.decodeStream(stream)
            if (bitmap != null) {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
                bitmap.recycle()
            }
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    companion object {
        private const val MODEL_ASSET_PATH = "models/nimbus_logo.binobj"
        private const val FLECKS_ASSET_PATH = "flecks.png"

        private const val VERTEX_SHADER = """
            uniform mat4 u_VPMatrix;
            uniform mat4 u_WorldMatrix;
            uniform vec4 u_WhipLocal;   // (sx, sy, twistY, zCup)
            uniform vec3 u_WhipBend;    // (c2, c3, c2y)
            uniform vec4 u_PullStretch; // (sLong, 0, pU.x, pU.y)
            uniform vec3 u_SpinStretch; // (sx, sy, sz)
            uniform vec4 u_ThinkWave;   // (bendAmp, zShift, phi, curlContract)

            attribute vec3 a_Position;
            attribute vec3 a_Normal;
            attribute vec2 a_TexCoord;

            varying vec3 v_WorldNormal;
            varying vec2 v_UV;

            void main() {
                vec3 objPos = a_Position;
                vec3 objNrm = a_Normal;

                // 1. Google Squish thinking surge wave (object space)
                float bendAmp = u_ThinkWave.x;
                if (abs(bendAmp) > 0.0001) {
                    vec2 pXY = objPos.xy;
                    float r2 = dot(pXY, pXY);
                    float rS = sqrt(r2 + 0.0016);
                    float r = max(rS - 0.04, 0.0);
                    vec2 gradR = pXY / rS;
                    float rSafe = max(r, 0.0001);
                    float wFall = rSafe * rSafe;
                    float dwFallDr = 2.0 * rSafe;
                    float bendLag = 1.65;
                    float tau = bendLag * (0.35 * r + 0.65 * wFall);
                    float dTauDr = bendLag * (0.35 + 0.65 * dwFallDr);
                    float phi = u_ThinkWave.z;
                    float P0 = sin(phi);
                    float theta = phi - tau;
                    float deltaP = sin(theta) - P0;
                    float dzBend = bendAmp * wFall * deltaP;
                    float dDzDr = bendAmp * (dwFallDr * deltaP - wFall * cos(theta) * dTauDr);
                    float bend2 = dzBend * dzBend;
                    float curl = clamp(u_ThinkWave.w * (bend2 / (0.14 + bend2)), 0.0, 0.24);
                    float xyScale = 1.0 - curl * (0.30 + 0.70 * min(wFall, 1.25));
                    objPos.xy = pXY * xyScale;
                    objPos.z += dzBend;
                    vec2 gradZ = gradR * dDzDr;
                    vec2 nXY = (objNrm.xy / max(xyScale, 0.65)) - gradZ * objNrm.z;
                    objNrm = normalize(vec3(nXY, objNrm.z));
                }

                // 2. Google Squish local squash/stretch + Y-twist (object space)
                float sx = max(u_WhipLocal.x, 0.25);
                float sy = max(u_WhipLocal.y, 0.25);
                float sz = 0.5 * (sx + sy);
                objPos = vec3(objPos.x * sx, objPos.y * sy, objPos.z * sz);
                objNrm = normalize(vec3(objNrm.x / sx, objNrm.y / sy, objNrm.z / sz));

                float twistK = u_WhipLocal.z;
                if (abs(twistK) > 0.0001) {
                    float a = twistK * objPos.y;
                    float cA = cos(a);
                    float sA = sin(a);
                    vec3 q = vec3(cA * objPos.x + sA * objPos.z, objPos.y, -sA * objPos.x + cA * objPos.z);
                    float nrx = cA * objNrm.x + sA * objNrm.z;
                    float nrz = -sA * objNrm.x + cA * objNrm.z;
                    float nry = objNrm.y - twistK * (q.z * nrx - q.x * nrz);
                    objPos = q;
                    objNrm = normalize(vec3(nrx, nry, nrz));
                }

                // Transform to world/view space
                vec3 p = vec3(u_WorldMatrix * vec4(objPos, 1.0));
                vec3 n = normalize(vec3(u_WorldMatrix * vec4(objNrm, 0.0)));

                // 3. Google Squish spine whip-bend + Z-cupping (world space)
                float c2 = u_WhipBend.x;
                float c3 = u_WhipBend.y;
                if (abs(c2) > 0.0001 || abs(c3) > 0.0001) {
                    float y = p.y;
                    float y2 = y * y;
                    p.x += c2 * y2 + c3 * (y2 * y);
                    float dfdy = y * (2.0 * c2 + 3.0 * c3 * y);
                    n.y -= dfdy * n.x;
                    n = normalize(n);
                }
                float c2y = u_WhipBend.z;
                if (abs(c2y) > 0.0001) {
                    float x = p.x;
                    p.y += c2y * x * x;
                    n.x -= (2.0 * c2y * x) * n.y;
                    n = normalize(n);
                }
                float zCup = u_WhipLocal.w;
                if (abs(zCup) > 0.0001) {
                    float r2 = dot(p.xy, p.xy);
                    p.z += zCup * r2;
                    n = normalize(vec3(n.xy - (2.0 * zCup * n.z) * p.xy, n.z));
                }

                // 4. Google Squish elastic grab pull-stretch (verbatim from squishCore)
                float sLong = u_PullStretch.x;
                if (abs(sLong) > 0.0001) {
                    vec2 pU = u_PullStretch.zw;
                    vec2 pV = vec2(-pU.y, pU.x);
                    float pullAlong = dot(p.xy, pU);
                    float pullAcross = dot(p.xy, pV);
                    float uBack = max(-pullAlong, 0.0);
                    float invB = 1.0 / (0.55 + uBack);
                    float gBack = (uBack * uBack) * invB;
                    float dgDuBack = uBack * (1.10 + uBack) * (invB * invB);
                    float alongNew = pullAlong + sLong * (0.62 - 0.56 * gBack);
                    float duPrimeDu = 1.0 + (0.56 * sLong) * dgDuBack;
                    float kT = exp(-0.22 * sLong * gBack);
                    float kZ = exp(-0.15 * sLong * (0.30 + 0.70 * gBack));
                    float dkTDu = (0.22 * sLong) * kT * dgDuBack;
                    p.xy = pU * alongNew + pV * (pullAcross * kT);
                    p.z *= kZ;
                    float nU = dot(n.xy, pU);
                    float nV = dot(n.xy, pV);
                    float nUp = kT * nU - (pullAcross * dkTDu) * nV;
                    float nVp = duPrimeDu * nV;
                    float nZp = (duPrimeDu * kT / max(kZ, 0.40)) * n.z;
                    n = normalize(vec3(pU * nUp + pV * nVp, nZp));
                }

                // 5. Centrifugal spin-stretch + thinking pulse Z-shift
                p *= u_SpinStretch;
                n = normalize(n * (u_SpinStretch.yzx * u_SpinStretch.zxy));
                p.z += u_ThinkWave.y;

                v_WorldNormal = n;
                v_UV = a_TexCoord;
                gl_Position = u_VPMatrix * vec4(p, 1.0);
            }
        """

        private const val FRAGMENT_SHADER = """
            precision highp float;

            uniform sampler2D u_NormalMap;
            uniform vec3 u_GradientColor1;
            uniform vec3 u_GradientColor2;
            uniform vec3 u_SurfaceColor;
            uniform float u_XOffset;
            uniform vec2 u_Parallax;
            uniform float u_Alpha;
            uniform float u_Spec1;
            uniform float u_Spec2;
            uniform float u_NormalSpec;

            varying vec3 v_WorldNormal;
            varying vec2 v_UV;

            void main() {
                vec3 viewDir = vec3(0.0, 0.0, 1.0);
                vec3 lightDirKey = normalize(vec3(-0.62, 0.65, 0.78));
                vec3 lightDirFill = normalize(vec3(0.15, -0.10, 1.0));
                vec3 lightDirFleck = normalize(vec3(0.28, -0.48, 0.86));

                vec3 vNormalW = normalize(v_WorldNormal);

                // Parallax animated flecks normal map (MoltenGram / Nimbus Monet style)
                vec2 fleckUV = (v_UV + vec2(-u_XOffset, u_XOffset) + u_Parallax) * 2.4;
                vec3 vTextureNormal = normalize(texture2D(u_NormalMap, fleckUV).xyz * 2.0 - 1.0);
                vec3 finalNormal = normalize(vNormalW + vTextureNormal * 0.65);

                // Monet metallic gradient across the badge
                float mixValue = clamp(distance(v_UV, vec2(1.0, 0.0)) * 0.85, 0.0, 1.0);
                vec3 baseGradient = mix(u_GradientColor1, u_GradientColor2, mixValue);

                // Soft directional diffuse + subtle surface depth shading on sides
                float ndv = max(dot(vNormalW, viewDir), 0.0);
                float ndl = max(dot(vNormalW, lightDirKey), 0.0);
                float diffuse = mix(0.42, 1.0, 0.55 * ndv + 0.45 * ndl);
                vec3 shadedBase = mix(u_SurfaceColor * 0.35 + baseGradient * 0.35, baseGradient, diffuse);

                // Dual directional specular highlights
                vec3 halfKey = normalize(viewDir + lightDirKey);
                float specKey = pow(max(dot(vNormalW, halfKey), 0.0), 96.0) * u_Spec1;

                vec3 halfFill = normalize(viewDir + lightDirFill);
                float specFill = pow(max(dot(vNormalW, halfFill), 0.0), 24.0) * u_Spec2;

                // Animated micro-flecks glitter specular
                vec3 halfFleck1 = normalize(viewDir + lightDirFleck);
                float fleckSpec1 = pow(max(dot(finalNormal, halfFleck1), 0.0), 128.0) * u_NormalSpec;

                vec3 halfFleck2 = normalize(viewDir + lightDirKey);
                float fleckSpec2 = pow(max(dot(finalNormal, halfFleck2), 0.0), 128.0) * u_NormalSpec;

                // Fresnel metallic rim glow along rounded bevels
                float fresnel = pow(1.0 - ndv, 2.8);
                vec3 rimTint = mix(u_GradientColor1, vec3(1.0), 0.55);
                vec3 rimGlow = rimTint * (fresnel * 0.48);

                vec3 specColor = mix(baseGradient, vec3(1.0), 0.78);
                vec3 fleckColor = mix(u_GradientColor2, vec3(1.0), 0.85);

                float frontMask = smoothstep(0.05, 0.35, dot(vNormalW, viewDir));
                vec3 finalRgb = shadedBase
                    + specColor * (specKey + specFill)
                    + fleckColor * (fleckSpec1 + fleckSpec2) * frontMask
                    + rimGlow;

                gl_FragColor = vec4(clamp(finalRgb, 0.0, 1.0), u_Alpha);
            }
        """
    }
}
