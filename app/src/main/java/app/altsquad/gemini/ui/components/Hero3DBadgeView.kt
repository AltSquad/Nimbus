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
import kotlin.math.sin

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
    onTap: (() -> Unit)? = null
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

    val badgeView = remember(context, modelAssetPath) {
        Hero3DTextureView(context, modelAssetPath).apply {
            setColors(
                effectivePrimary,
                effectiveSecondary,
                effectiveSurface,
                effectiveAlpha
            )
            setActiveSpin(isActiveSpin)
            setOnTapListener(onTap)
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
                view.setOnTapListener(onTap)
            }
        )
    }
}

@SuppressLint("ViewConstructor")
private class Hero3DTextureView(
    context: Context,
    modelAssetPath: String = "models/nimbus_logo.binobj"
) :
    TextureView(context),
    TextureView.SurfaceTextureListener,
    SensorEventListener {

    private val renderer = Nimbus3DRenderer(context.applicationContext, modelAssetPath)
    private var onTapCallback: (() -> Unit)? = null
    private var downX = 0f
    private var downY = 0f
    private var downTimeNs = 0L
    private var maxMoveSq = 0f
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

    fun setOnTapListener(callback: (() -> Unit)?) {
        onTapCallback = callback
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
        unregisterTiltSensor()
        isSessionActive = false
        renderThread?.setPaused(true)
    }

    fun releaseResources() {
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
                parent?.requestDisallowInterceptTouchEvent(true)
                isDragging = true
                downX = event.x
                downY = event.y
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
                    val dx = event.x - lastTouchX
                    val dy = event.y - lastTouchY
                    val totalDx = event.x - downX
                    val totalDy = event.y - downY
                    val moveSq = totalDx * totalDx + totalDy * totalDy
                    if (moveSq > maxMoveSq) maxMoveSq = moveSq
                    lastTouchX = event.x
                    lastTouchY = event.y
                    lastTouchTimeNs = now

                    val scale = 0.42f
                    val dYaw = dx * scale
                    val dPitch = dy * scale
                    velocityX = dYaw / dtSec
                    velocityY = dPitch / dtSec
                    renderer.addTouchDrag(dYaw, dPitch)
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (isDragging) {
                    isDragging = false
                    val elapsedMs = (System.nanoTime() - downTimeNs) / 1_000_000L
                    val isTap = event.actionMasked == MotionEvent.ACTION_UP &&
                        maxMoveSq < 400f && elapsedMs < 260L
                    if (isTap) {
                        renderer.releaseTouchDrag(flingYawVel = 180f, flingPitchVel = 0f)
                        onTapCallback?.invoke()
                    } else {
                        renderer.releaseTouchDrag(
                            flingYawVel = velocityX.coerceIn(-420f, 420f),
                            flingPitchVel = velocityY.coerceIn(-260f, 260f)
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
    private val modelAssetPath: String = MODEL_ASSET_PATH
) {
    @Volatile
    private var activeSpinEnabled = false
    private var activeSpinSpeed = 0f
    private var activeSpinAngle = 0f

    fun setActiveSpin(active: Boolean) {
        activeSpinEnabled = active
    }

    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val worldMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var program = 0
    private var vboId = 0
    private var flecksTexId = 0
    private var vertexCount = 0

    // Shader attribute & uniform locations
    private var aPositionLoc = -1
    private var aNormalLoc = -1
    private var aTexCoordLoc = -1
    private var uMvpMatrixLoc = -1
    private var uWorldMatrixLoc = -1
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

    // Interactive touch-drag spring state
    private val touchLock = Any()
    private var touchDragging = false
    private var touchYaw = 0f
    private var touchPitch = 0f
    private var touchYawVel = 0f
    private var touchPitchVel = 0f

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

    fun releaseTouchDrag(flingYawVel: Float, flingPitchVel: Float) {
        synchronized(touchLock) {
            touchDragging = false
            touchYawVel = flingYawVel * 0.45f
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
        cameraZ = if (aspect < 1f) 3.55f / aspect else 3.55f
        Matrix.perspectiveM(projectionMatrix, 0, 38f, aspect, 0.5f, 20f)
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

        // Smooth flecks drift
        xOffset = (xOffset + dt * 0.032f) % 1f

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

        // Spring return on interactive touch drag
        val currentTouchYaw: Float
        val currentTouchPitch: Float
        synchronized(touchLock) {
            if (!touchDragging) {
                val stiffness = 36f
                val damping = 8.2f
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
            currentTouchYaw = touchYaw
            currentTouchPitch = touchPitch
        }

        // Gentle idle floating sway
        val idleYaw = sin(elapsedSec * 1.15f) * 6.5f
        val idlePitch = cos(elapsedSec * 0.85f) * 3.8f
        val idleBobY = sin(elapsedSec * 1.45f) * 0.045f

        val targetSpinSpeed = if (activeSpinEnabled) 210f else 0f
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

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        if (program == 0 || vboId == 0 || vertexCount <= 0) return

        Matrix.setLookAtM(viewMatrix, 0, 0f, 0f, cameraZ, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.setIdentityM(worldMatrix, 0)
        Matrix.translateM(worldMatrix, 0, 0f, idleBobY, 0f)
        Matrix.rotateM(worldMatrix, 0, totalPitch, 1f, 0f, 0f)
        Matrix.rotateM(worldMatrix, 0, totalYaw, 0f, 1f, 0f)

        Matrix.multiplyMM(mvpMatrix, 0, viewMatrix, 0, worldMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, mvpMatrix, 0)

        val stride = 8 * 4 // 3 pos + 3 normal + 2 uv floats
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)

        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glUseProgram(program)

        GLES20.glUniformMatrix4fv(uMvpMatrixLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uWorldMatrixLoc, 1, false, worldMatrix, 0)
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
        GLES20.glUniform1f(uSpec1Loc, 1.35f)
        GLES20.glUniform1f(uSpec2Loc, 0.28f)
        GLES20.glUniform1f(uNormalSpecLoc, 0.58f)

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
        uMvpMatrixLoc = GLES20.glGetUniformLocation(prog, "u_MVPMatrix")
        uWorldMatrixLoc = GLES20.glGetUniformLocation(prog, "u_WorldMatrix")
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
            uniform mat4 u_MVPMatrix;
            attribute vec3 a_Position;
            attribute vec3 a_Normal;
            attribute vec2 a_TexCoord;

            varying vec3 v_Normal;
            varying vec2 v_UV;

            void main() {
                v_Normal = a_Normal;
                v_UV = a_TexCoord;
                gl_Position = u_MVPMatrix * vec4(a_Position, 1.0);
            }
        """

        private const val FRAGMENT_SHADER = """
            precision highp float;

            uniform sampler2D u_NormalMap;
            uniform mat4 u_WorldMatrix;
            uniform vec3 u_GradientColor1;
            uniform vec3 u_GradientColor2;
            uniform vec3 u_SurfaceColor;
            uniform float u_XOffset;
            uniform vec2 u_Parallax;
            uniform float u_Alpha;
            uniform float u_Spec1;
            uniform float u_Spec2;
            uniform float u_NormalSpec;

            varying vec3 v_Normal;
            varying vec2 v_UV;

            void main() {
                vec3 viewDir = vec3(0.0, 0.0, 1.0);
                vec3 lightDirKey = normalize(vec3(-0.62, 0.65, 0.78));
                vec3 lightDirFill = normalize(vec3(0.15, -0.10, 1.0));
                vec3 lightDirFleck = normalize(vec3(0.28, -0.48, 0.86));

                vec3 vNormalW = normalize(vec3(u_WorldMatrix * vec4(v_Normal, 0.0)));

                // Parallax animated flecks normal map (MoltenGram style)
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
