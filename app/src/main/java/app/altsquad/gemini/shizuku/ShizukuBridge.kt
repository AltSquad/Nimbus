package app.altsquad.gemini.shizuku

import app.altsquad.gemini.assistant.AssistContextStore
import app.altsquad.gemini.assistant.NimbusAccessibilityService

import android.content.Context
import android.view.WindowManager
import android.util.DisplayMetrics
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import android.os.Build
import android.content.pm.PackageManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

enum class ShizukuStatus {
    BINDER_DEAD,
    PERMISSION_REQUIRED,
    READY
}

/**
 * Minimal Shizuku bridge for checking permission and executing ADB shell commands on-device.
 */
data class UiNode(
    val markId: Int,
    val label: String,
    val resourceId: String,
    val className: String,
    val x1: Int,
    val y1: Int,
    val x2: Int,
    val y2: Int,
    val clickable: Boolean,
    val editable: Boolean,
    val checked: Boolean,
    val focused: Boolean
) {
    val centerX: Int get() = (x1 + x2) / 2
    val centerY: Int get() = (y1 + y2) / 2

    fun displayTag(): String = buildString {
        if (label.isNotEmpty()) append("\"$label\"")
        else if (resourceId.isNotEmpty()) append("#$resourceId")
        else append(className.ifEmpty { "btn" })
        if (editable) append("[input]")
        else if (clickable) append("[click]")
        if (checked) append("[on]")
        if (focused) append("[focus]")
    }
}

data class ShizukuRecordedResult(
    val output: String,
    val mediaBytes: ByteArray?,
    val mediaFileName: String?,
    val mediaMimeType: String?,
    val uiSummary: String? = null,
    val foregroundActivity: String? = null
)

class ShizukuBridge(context: Context) {

    private val appContext: Context = context.applicationContext

    private val _status = MutableStateFlow(ShizukuStatus.BINDER_DEAD)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        _status.value = ShizukuStatus.BINDER_DEAD
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
            _status.value = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                ShizukuStatus.READY
            } else {
                ShizukuStatus.PERMISSION_REQUIRED
            }
        }
    }

    private var listenersRegistered = false

    fun attach() {
        if (!listenersRegistered) {
            runCatching {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
                listenersRegistered = true
            }
        }
        refreshStatus()
    }

    fun detach() {
        if (listenersRegistered) {
            runCatching {
                Shizuku.removeBinderReceivedListener(binderReceivedListener)
                Shizuku.removeBinderDeadListener(binderDeadListener)
                Shizuku.removeRequestPermissionResultListener(permissionResultListener)
            }
            listenersRegistered = false
        }
    }

    fun refreshStatus(): ShizukuStatus {
        val next = runCatching {
            if (!Shizuku.pingBinder() || Shizuku.isPreV11()) {
                ShizukuStatus.BINDER_DEAD
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                ShizukuStatus.READY
            } else {
                ShizukuStatus.PERMISSION_REQUIRED
            }
        }.getOrDefault(ShizukuStatus.BINDER_DEAD)
        _status.value = next
        return next
    }

    fun requestPermission(): Boolean {
        val st = refreshStatus()
        if (st == ShizukuStatus.READY) return true
        if (st == ShizukuStatus.BINDER_DEAD) return false
        return runCatching {
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            true
        }.getOrDefault(false)
    }

    suspend fun runShell(command: String, timeoutSeconds: Long = 15L): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (refreshStatus() != ShizukuStatus.READY) {
                throw IllegalStateException("Shizuku не подключён или не выдано разрешение")
            }
            val proc = newProcessMethod.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val outBuf = StringBuilder()
            val errBuf = StringBuilder()
            val tOut = Thread {
                runCatching { proc.inputStream.bufferedReader().use { outBuf.append(it.readText()) } }
            }.apply { isDaemon = true; start() }
            val tErr = Thread {
                runCatching { proc.errorStream.bufferedReader().use { errBuf.append(it.readText()) } }
            }.apply { isDaemon = true; start() }
            val finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                runCatching { proc.destroyForcibly() }
            }
            tOut.join(400L)
            tErr.join(400L)
            runCatching { proc.destroy() }
            val stdout = outBuf.toString()
            val stderr = errBuf.toString()
            when {
                stdout.isNotBlank() && stderr.isNotBlank() -> "${stdout.trim()}\n\n[stderr]\n${stderr.trim()}"
                stderr.isNotBlank() -> stderr.trim()
                stdout.isNotBlank() -> stdout.trim()
                else -> "(пустой вывод)"
            }
        }
    }

    @Volatile
    private var cachedScreenSize: Pair<Int, Int>? = null

    suspend fun getScreenResolution(): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        // True physical display bounds WITH status/nav bars AND current rotation (portrait/landscape)
        runCatching {
            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            if (wm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val b = wm.maximumWindowMetrics.bounds
                    if (b.width() >= 240 && b.height() >= 240) {
                        return@withContext (b.width() to b.height())
                    }
                } else {
                    val dm = DisplayMetrics()
                    @Suppress("DEPRECATION")
                    wm.defaultDisplay?.getRealMetrics(dm)
                    if (dm.widthPixels >= 240 && dm.heightPixels >= 240) {
                        return@withContext (dm.widthPixels to dm.heightPixels)
                    }
                }
            }
        }
        cachedScreenSize?.let { return@withContext it }
        if (refreshStatus() != ShizukuStatus.READY) return@withContext null
        val out = runShell("wm size", timeoutSeconds = 4L).getOrNull().orEmpty()
        val regex = Regex("""(\d{3,4})x(\d{3,4})""")
        val overrideMatch = Regex("""Override size:\s*(\d{3,4})x(\d{3,4})""", RegexOption.IGNORE_CASE).find(out)
        val match = overrideMatch ?: regex.find(out)
        val w = match?.groupValues?.getOrNull(1)?.toIntOrNull()
        val h = match?.groupValues?.getOrNull(2)?.toIntOrNull()
        if (w != null && h != null && w >= 240 && h >= 240) {
            (w to h).also { cachedScreenSize = it }
        } else {
            null
        }
    }

    @Volatile
    private var cachedFgActivity: String? = null
    @Volatile
    private var cachedFgAtMs: Long = 0L

    fun invalidateForegroundCache() {
        cachedFgAtMs = 0L
        AssistContextStore.invalidate()
    }

    suspend fun getForegroundActivity(): String? = withContext(Dispatchers.IO) {
        val a11yPkg = NimbusAccessibilityService.instance?.getForegroundPackage()
        val now = System.currentTimeMillis()
        val cached = cachedFgActivity
        if (!cached.isNullOrBlank() && (now - cachedFgAtMs) < 900L) {
            if (a11yPkg.isNullOrBlank() || cached.startsWith("$a11yPkg/")) {
                return@withContext cached
            }
        }
        if (refreshStatus() != ShizukuStatus.READY) return@withContext a11yPkg
        val out = runShell(
            "(dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -n 2) || true; echo '---'; (dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -n 2) || true",
            timeoutSeconds = 3L
        ).getOrNull().orEmpty()
        val found = COMP_REGEX.findAll(out)
            .map { it.groupValues[1] }
            .firstOrNull { !it.startsWith("app.altsquad.gemini/") }
            ?: a11yPkg
        cachedFgActivity = found
        cachedFgAtMs = System.currentTimeMillis()
        found
    }

    private fun sharedShellCacheDir(): File {
        val dir = File(appContext.externalCacheDir ?: appContext.cacheDir, "shizuku_media")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun runShellRawBytes(command: String, timeoutSeconds: Long = 6L): ByteArray? {
        return runCatching {
            val proc = newProcessMethod.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            var bytes: ByteArray = ByteArray(0)
            val reader = Thread {
                runCatching { bytes = proc.inputStream.readBytes() }
            }.apply { isDaemon = true; start() }
            val finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                runCatching { proc.destroyForcibly() }
            }
            reader.join(500L)
            runCatching { proc.destroy() }
            bytes.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /**
     * Ultra-fast screen capture for high-FPS (up to 5 FPS) live video streaming.
     * Uses raw uncompressed `screencap` (skipping heavy CPU PNG compression) and stride-subsamples
     * directly into a compact Bitmap + JPEG in ~60-110 ms. Falls back to `screencap -p` if needed.
     */
    suspend fun captureFastScreenJpeg(
        maxWidth: Int = 480,
        quality: Int = 52,
        overlayNodes: List<UiNode> = emptyList()
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (refreshStatus() != ShizukuStatus.READY) return@withContext null
        val raw = runShellRawBytes("screencap", timeoutSeconds = 2L)
        if (raw != null && raw.size > 64) {
            fun readIntLE(off: Int): Int {
                return (raw[off].toInt() and 0xFF) or
                    ((raw[off + 1].toInt() and 0xFF) shl 8) or
                    ((raw[off + 2].toInt() and 0xFF) shl 16) or
                    ((raw[off + 3].toInt() and 0xFF) shl 24)
            }
            val w = readIntLE(0)
            val h = readIntLE(4)
            val fmt = readIntLE(8)
            if (w in 240..4096 && h in 240..4096 && (fmt == 1 || fmt == 2)) {
                val pixelBytes = w.toLong() * h.toLong() * 4L
                val headerSize = (raw.size.toLong() - pixelBytes).toInt()
                if (headerSize == 12 || headerSize == 16) {
                    val targetW = if (maxWidth > 0 && w > maxWidth) maxWidth else w
                    val targetH = ((h.toLong() * targetW.toLong()) / w.toLong()).toInt().coerceAtLeast(1)
                    val pixels = IntArray(targetW * targetH)
                    var outIdx = 0
                    for (ty in 0 until targetH) {
                        val sy = ((ty.toLong() * h.toLong()) / targetH.toLong()).toInt().coerceIn(0, h - 1)
                        val rowBase = headerSize + sy * w * 4
                        for (tx in 0 until targetW) {
                            val sx = ((tx.toLong() * w.toLong()) / targetW.toLong()).toInt().coerceIn(0, w - 1)
                            val pOff = rowBase + sx * 4
                            val r = raw[pOff].toInt() and 0xFF
                            val g = raw[pOff + 1].toInt() and 0xFF
                            val b = raw[pOff + 2].toInt() and 0xFF
                            pixels[outIdx++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        }
                    }
                    val bmp = Bitmap.createBitmap(pixels, targetW, targetH, Bitmap.Config.ARGB_8888)
                    return@withContext try {
                        if (overlayNodes.isNotEmpty()) {
                            drawLiveSomBadges(bmp, overlayNodes, w, h)
                        }
                        val out = ByteArrayOutputStream(24 * 1024)
                        bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
                        out.toByteArray().takeIf { it.isNotEmpty() }
                    } catch (_: Throwable) {
                        null
                    } finally {
                        bmp.recycle()
                    }
                }
            }
        }
        if (overlayNodes.isNotEmpty()) {
            captureSetOfMarkJpeg(nodes = overlayNodes, maxWidth = maxWidth, quality = quality)
        } else {
            captureScreenJpeg(maxWidth = maxWidth, quality = quality)
        }
    }

    private fun drawLiveSomBadges(bmp: Bitmap, nodes: List<UiNode>, srcW: Int, srcH: Int) {
        val targetW = bmp.width
        val targetH = bmp.height
        val scaleX = targetW.toFloat() / srcW.coerceAtLeast(1).toFloat()
        val scaleY = targetH.toFloat() / srcH.coerceAtLeast(1).toFloat()
        val fontPx = if (targetW >= 640) 22f else 17f
        val badgeH = fontPx + 6f
        val canvas = Canvas(bmp)
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (targetW >= 640) 2.4f else 1.8f
            color = Color.argb(215, 255, 59, 48)
        }
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(245, 210, 24, 24)
        }
        val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = Color.argb(235, 0, 0, 0)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = fontPx
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        for (node in nodes.take(45)) {
            val left = (node.x1 * scaleX).coerceIn(0f, targetW - 2f)
            val top = (node.y1 * scaleY).coerceIn(0f, targetH - 2f)
            val right = (node.x2 * scaleX).coerceIn(left + 2f, targetW.toFloat())
            val bottom = (node.y2 * scaleY).coerceIn(top + 2f, targetH.toFloat())
            canvas.drawRect(left, top, right, bottom, boxPaint)
            val label = node.markId.toString()
            val badgeW = (textPaint.measureText(label) + 10f).coerceAtLeast(badgeH)
            val bx = left.coerceIn(0f, (targetW - badgeW).coerceAtLeast(0f))
            val by = top.coerceIn(0f, (targetH - badgeH).coerceAtLeast(0f))
            val r = RectF(bx, by, bx + badgeW, by + badgeH)
            canvas.drawRoundRect(r, 4.5f, 4.5f, badgeBgPaint)
            canvas.drawRoundRect(r, 4.5f, 4.5f, badgeBorderPaint)
            canvas.drawText(label, bx + badgeW / 2f, by + badgeH - 5f, textPaint)
        }
    }

    /**
     * Captures a fast Bitmap via raw `screencap` (fallback `screencap -p`) for multi-stage grid cropping.
     * Returns Pair(Bitmap, Pair(origW, origH)). Caller must recycle the Bitmap.
     */
    suspend fun captureFastBitmap(maxWidth: Int = 720): Pair<Bitmap, Pair<Int, Int>>? = withContext(Dispatchers.IO) {
        if (refreshStatus() != ShizukuStatus.READY) return@withContext null
        val raw = runShellRawBytes("screencap", timeoutSeconds = 2L)
        if (raw != null && raw.size > 64) {
            fun readIntLE(off: Int): Int {
                return (raw[off].toInt() and 0xFF) or
                    ((raw[off + 1].toInt() and 0xFF) shl 8) or
                    ((raw[off + 2].toInt() and 0xFF) shl 16) or
                    ((raw[off + 3].toInt() and 0xFF) shl 24)
            }
            val w = readIntLE(0)
            val h = readIntLE(4)
            val fmt = readIntLE(8)
            if (w in 240..4096 && h in 240..4096 && (fmt == 1 || fmt == 2)) {
                val pixelBytes = w.toLong() * h.toLong() * 4L
                val headerSize = (raw.size.toLong() - pixelBytes).toInt()
                if (headerSize == 12 || headerSize == 16) {
                    val targetW = if (maxWidth > 0 && w > maxWidth) maxWidth else w
                    val targetH = ((h.toLong() * targetW.toLong()) / w.toLong()).toInt().coerceAtLeast(1)
                    val pixels = IntArray(targetW * targetH)
                    var outIdx = 0
                    for (ty in 0 until targetH) {
                        val sy = ((ty.toLong() * h.toLong()) / targetH.toLong()).toInt().coerceIn(0, h - 1)
                        val rowBase = headerSize + sy * w * 4
                        for (tx in 0 until targetW) {
                            val sx = ((tx.toLong() * w.toLong()) / targetW.toLong()).toInt().coerceIn(0, w - 1)
                            val pOff = rowBase + sx * 4
                            val r = raw[pOff].toInt() and 0xFF
                            val g = raw[pOff + 1].toInt() and 0xFF
                            val b = raw[pOff + 2].toInt() and 0xFF
                            pixels[outIdx++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        }
                    }
                    return@withContext (Bitmap.createBitmap(pixels, targetW, targetH, Bitmap.Config.ARGB_8888) to (w to h))
                }
            }
        }
        val rawPng = runShellRawBytes("screencap -p", timeoutSeconds = 5L) ?: return@withContext null
        val full = BitmapFactory.decodeByteArray(rawPng, 0, rawPng.size) ?: return@withContext null
        val origW = full.width
        val origH = full.height
        val targetW = if (maxWidth > 0 && origW > maxWidth) maxWidth else origW
        val targetH = ((origH.toLong() * targetW.toLong()) / origW.toLong()).toInt().coerceAtLeast(1)
        val scaled = if (targetW != origW) {
            Bitmap.createScaledBitmap(full, targetW, targetH, true).also { full.recycle() }
        } else full
        scaled to (origW to origH)
    }

    /**
     * Crops [cropRect] from [srcBmp], scales to [maxWidth], overlays a high-contrast [cols]x[rows] labeled grid,
     * and encodes to JPEG for 2-stage coarse-to-fine Decision 2 visual grounding.
     */
    fun renderGridCropJpeg(
        srcBmp: Bitmap,
        cropRect: Rect,
        cols: Int,
        rows: Int,
        labels: List<String>,
        maxWidth: Int = 640,
        quality: Int = 72
    ): ByteArray? {
        return runCatching {
            val left = cropRect.left.coerceIn(0, srcBmp.width - 2)
            val top = cropRect.top.coerceIn(0, srcBmp.height - 2)
            val cw = cropRect.width().coerceIn(2, srcBmp.width - left)
            val ch = cropRect.height().coerceIn(2, srcBmp.height - top)
            val cropped = Bitmap.createBitmap(srcBmp, left, top, cw, ch)
            val targetW = maxWidth.coerceAtLeast(320)
            val targetH = ((ch.toLong() * targetW.toLong()) / cw.toLong()).toInt().coerceAtLeast(180)
            val scaled = Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
            if (scaled !== cropped) cropped.recycle()
            val mutable = scaled.copy(Bitmap.Config.ARGB_8888, true)
            scaled.recycle()

            val canvas = Canvas(mutable)
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                color = Color.argb(220, 255, 214, 10)
            }
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.argb(215, 0, 0, 0)
            }
            val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(255, 255, 230, 60)
                textSize = 26f
                isFakeBoldText = true
                textAlign = Paint.Align.CENTER
            }

            val cellW = targetW.toFloat() / cols
            val cellH = targetH.toFloat() / rows
            for (c in 1 until cols) {
                canvas.drawLine(c * cellW, 0f, c * cellW, targetH.toFloat(), linePaint)
            }
            for (r in 1 until rows) {
                canvas.drawLine(0f, r * cellH, targetW.toFloat(), r * cellH, linePaint)
            }
            var idx = 0
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val lbl = labels.getOrNull(idx++) ?: continue
                    val cx = c * cellW + cellW / 2f
                    val cy = r * cellH + cellH / 2f
                    val pillW = (txtPaint.measureText(lbl) + 18f).coerceAtLeast(36f)
                    val pillH = 34f
                    canvas.drawRoundRect(
                        RectF(cx - pillW / 2f, cy - pillH / 2f, cx + pillW / 2f, cy + pillH / 2f),
                        8f,
                        8f,
                        bgPaint
                    )
                    canvas.drawText(lbl, cx, cy + 9f, txtPaint)
                }
            }

            val out = ByteArrayOutputStream(32 * 1024)
            mutable.compress(Bitmap.CompressFormat.JPEG, quality, out)
            mutable.recycle()
            out.toByteArray().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    suspend fun captureScreenJpeg(maxWidth: Int = 720, quality: Int = 72): ByteArray? = withContext(Dispatchers.IO) {
        if (refreshStatus() != ShizukuStatus.READY) return@withContext null
        // Fast path: stream PNG directly over pipe (no FUSE disk I/O, no SELinux denial)
        val rawPng = runShellRawBytes("screencap -p", timeoutSeconds = 6L)
        val bmp = if (rawPng != null && rawPng.size > 512) {
            BitmapFactory.decodeByteArray(rawPng, 0, rawPng.size)
        } else {
            val pngFile = File(sharedShellCacheDir(), "screen_${System.currentTimeMillis()}.png")
            try {
                val escapedPath = pngFile.absolutePath.replace("'", "'\\''")
                val res = runShell("screencap -p '$escapedPath'", timeoutSeconds = 6L)
                if (res.isSuccess && pngFile.exists() && pngFile.length() > 512L) {
                    BitmapFactory.decodeFile(pngFile.absolutePath)
                } else null
            } finally {
                runCatching { pngFile.delete() }
            }
        } ?: return@withContext null

        try {
            val scaled = if (bmp.width > maxWidth && maxWidth > 0) {
                val targetH = ((bmp.height.toFloat() / bmp.width.toFloat()) * maxWidth).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bmp, maxWidth, targetH, true)
            } else {
                bmp
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (scaled !== bmp) scaled.recycle()
            out.toByteArray().takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        } finally {
            bmp.recycle()
        }
    }

    @Volatile
    private var appLabelCache: List<Pair<String, String>> = emptyList()
    @Volatile
    private var appLabelCacheAtMs: Long = 0L

    suspend fun findPackageByAppName(query: String): String? = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return@withContext null
        val now = System.currentTimeMillis()
        val entries = if (appLabelCache.isNotEmpty() && (now - appLabelCacheAtMs) < 300_000L) {
            appLabelCache
        } else {
            val pm = appContext.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
            resolved.map { it.loadLabel(pm).toString().lowercase() to it.activityInfo.packageName }.also {
                appLabelCache = it
                appLabelCacheAtMs = now
            }
        }
        val exact = entries.firstOrNull { (lbl, pkg) -> lbl == q || pkg.equals(q, ignoreCase = true) }
        if (exact != null) return@withContext exact.second

        val contains = entries.firstOrNull { (lbl, pkg) -> lbl.contains(q) || pkg.lowercase().contains(q) }
        if (contains != null) return@withContext contains.second

        // Fallback via pm list packages for common Latin names
        val pmOut = runShell("pm list packages | grep -i '${q.replace("'", "")}' | head -n 1", timeoutSeconds = 3L).getOrNull().orEmpty()
        pmOut.lineSequence().firstOrNull()?.removePrefix("package:")?.trim()?.takeIf { it.isNotEmpty() }
    }

    suspend fun dumpUiNodes(maxItems: Int = 60): List<UiNode> = withContext(Dispatchers.IO) {
        // Ultra-fast 5-15 ms path via NimbusAccessibilityService (works even over animations/video)
        val a11yNodes = NimbusAccessibilityService.instance?.getActiveUiNodes(maxItems = maxItems).orEmpty()
        if (a11yNodes.isNotEmpty()) return@withContext a11yNodes
        if (refreshStatus() != ShizukuStatus.READY) return@withContext emptyList()
        val screen = getScreenResolution()
        val screenW = screen?.first ?: 1080
        val screenH = screen?.second ?: 2400

        val xml = runShell(
            "uiautomator dump /data/local/tmp/nimbus_ui.xml >/dev/null 2>&1 && cat /data/local/tmp/nimbus_ui.xml && rm -f /data/local/tmp/nimbus_ui.xml",
            timeoutSeconds = 5L
        ).getOrNull().orEmpty()
        if (!xml.contains("<node")) return@withContext emptyList()

        val priority = mutableListOf<UiNode>()
        val secondary = mutableListOf<UiNode>()
        val seen = HashSet<String>()
        val statusBarCutoffPx = (screenH * 0.045f).toInt().coerceIn(56, 150)
        val boundsRegex = Regex("\\[(\\d+),(\\d+)]\\[(\\d+),(\\d+)]")

        runCatching {
            val parser = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                setInput(StringReader(xml))
            }
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "node") {
                    val pkg = parser.getAttributeValue(null, "package").orEmpty()
                    if (pkg != "app.altsquad.gemini") {
                        val boundsStr = parser.getAttributeValue(null, "bounds").orEmpty()
                        val b = boundsRegex.find(boundsStr)
                        if (b != null) {
                            val x1 = b.groupValues[1].toIntOrNull() ?: 0
                            val y1 = b.groupValues[2].toIntOrNull() ?: 0
                            val x2 = b.groupValues[3].toIntOrNull() ?: 0
                            val y2 = b.groupValues[4].toIntOrNull() ?: 0
                            val bw = x2 - x1
                            val bh = y2 - y1
                            val isGiant = bw > (screenW * 0.92f).toInt() && bh > (screenH * 0.55f).toInt()
                            val isStatusBar = pkg == "com.android.systemui" && y2 <= statusBarCutoffPx
                            if (bw > 4 && bh > 4 && !isGiant && !isStatusBar) {
                                val text = parser.getAttributeValue(null, "text")?.replace("\n", " ")?.trim()?.take(48).orEmpty()
                                val desc = parser.getAttributeValue(null, "content-desc")?.replace("\n", " ")?.trim()?.take(48).orEmpty()
                                val rawRes = parser.getAttributeValue(null, "resource-id").orEmpty()
                                val resId = rawRes.substringAfterLast('/').take(24)
                                val rawCls = parser.getAttributeValue(null, "class").orEmpty()
                                val kind = rawCls.substringAfterLast('.').take(16)
                                val clickable = parser.getAttributeValue(null, "clickable") == "true"
                                val editable = rawCls.contains("EditText", ignoreCase = true)
                                val checked = parser.getAttributeValue(null, "checked") == "true"
                                val focused = parser.getAttributeValue(null, "focused") == "true"
                                val label = text.ifEmpty { desc }
                                if ((label.isNotEmpty() || clickable || editable) &&
                                    (label.isNotEmpty() || resId.isNotEmpty() || editable)
                                ) {
                                    val dedupKey = "$label|$resId|${(x1 + x2) / 2}|${(y1 + y2) / 2}"
                                    if (seen.add(dedupKey)) {
                                        val item = UiNode(
                                            markId = 0,
                                            label = label,
                                            resourceId = resId,
                                            className = kind,
                                            x1 = x1,
                                            y1 = y1,
                                            x2 = x2,
                                            y2 = y2,
                                            clickable = clickable,
                                            editable = editable,
                                            checked = checked,
                                            focused = focused
                                        )
                                        if (clickable || editable) priority.add(item) else secondary.add(item)
                                    }
                                }
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }

        (priority + secondary).take(maxItems).mapIndexed { idx, n -> n.copy(markId = idx + 1) }
    }

    suspend fun captureSetOfMarkJpeg(
        nodes: List<UiNode>,
        maxWidth: Int = 540,
        quality: Int = 62
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (refreshStatus() != ShizukuStatus.READY) return@withContext null
        val rawPng = runShellRawBytes("screencap -p", timeoutSeconds = 6L) ?: return@withContext null
        if (rawPng.size <= 512) return@withContext null
        val bmp = BitmapFactory.decodeByteArray(rawPng, 0, rawPng.size) ?: return@withContext null
        try {
            val scale = if (bmp.width > maxWidth && maxWidth > 0) {
                maxWidth.toFloat() / bmp.width.toFloat()
            } else 1f
            val targetW = (bmp.width * scale).toInt().coerceAtLeast(1)
            val targetH = (bmp.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
            val mutable = scaled.copy(Bitmap.Config.ARGB_8888, true)
            if (scaled !== bmp) scaled.recycle()

            val canvas = Canvas(mutable)
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = Color.argb(210, 255, 59, 48)
            }
            val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.argb(235, 220, 38, 38)
            }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 15f
                isFakeBoldText = true
                textAlign = Paint.Align.CENTER
            }

            for (node in nodes.take(60)) {
                val left = (node.x1 * scale).coerceIn(0f, targetW - 2f)
                val top = (node.y1 * scale).coerceIn(0f, targetH - 2f)
                val right = (node.x2 * scale).coerceIn(left + 2f, targetW.toFloat())
                val bottom = (node.y2 * scale).coerceIn(top + 2f, targetH.toFloat())
                canvas.drawRect(left, top, right, bottom, boxPaint)

                val label = node.markId.toString()
                val padX = 5f
                val badgeW = textPaint.measureText(label) + padX * 2f
                val badgeH = 19f
                val bx = left.coerceIn(0f, (targetW - badgeW).coerceAtLeast(0f))
                val by = top.coerceIn(0f, (targetH - badgeH).coerceAtLeast(0f))
                canvas.drawRoundRect(RectF(bx, by, bx + badgeW, by + badgeH), 4f, 4f, badgeBgPaint)
                canvas.drawText(label, bx + badgeW / 2f, by + badgeH - 4.5f, textPaint)
            }

            val out = ByteArrayOutputStream()
            mutable.compress(Bitmap.CompressFormat.JPEG, quality, out)
            mutable.recycle()
            out.toByteArray().takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        } finally {
            bmp.recycle()
        }
    }

    suspend fun dumpUiElementsSummary(maxItems: Int = 65): String? = withContext(Dispatchers.IO) {
        if (refreshStatus() != ShizukuStatus.READY) return@withContext null
        val screen = getScreenResolution()
        val screenW = screen?.first ?: 1080
        val screenH = screen?.second ?: 2400

        val xml = runShell(
            "uiautomator dump /data/local/tmp/nimbus_ui.xml >/dev/null 2>&1 && cat /data/local/tmp/nimbus_ui.xml && rm -f /data/local/tmp/nimbus_ui.xml",
            timeoutSeconds = 5L
        ).getOrNull().orEmpty()
        if (!xml.contains("<node")) return@withContext null

        val nodeRegex = Regex("<node\\b[^>]*>")
        val attrPkg = Regex("\\bpackage=\"([^\"]+)\"")
        val attrText = Regex("\\btext=\"([^\"]+)\"")
        val attrDesc = Regex("\\bcontent-desc=\"([^\"]+)\"")
        val attrResId = Regex("\\bresource-id=\"[^\"]*/([^\"/]+)\"")
        val attrClickable = Regex("\\bclickable=\"true\"")
        val attrEditable = Regex("\\bclass=\"[^\"]*EditText[^\"]*\"")
        val attrChecked = Regex("\\bchecked=\"true\"")
        val attrFocused = Regex("\\bfocused=\"true\"")
        val attrBounds = Regex("\\bbounds=\"\\[(\\d+),(\\d+)]\\[(\\d+),(\\d+)]\"")
        val attrClass = Regex("\\bclass=\"[^\"]*\\.([^.\"]+)\"")

        val priorityLines = mutableListOf<String>()
        val secondaryLines = mutableListOf<String>()
        val seen = HashSet<String>()

        for (m in nodeRegex.findAll(xml)) {
            val node = m.value
            val pkg = attrPkg.find(node)?.groupValues?.get(1).orEmpty()
            // Skip Nimbus's own overlay nodes & status/nav chrome noise
            if (pkg == "app.altsquad.gemini") continue

            val b = attrBounds.find(node) ?: continue
            val x1 = b.groupValues[1].toIntOrNull() ?: continue
            val y1 = b.groupValues[2].toIntOrNull() ?: continue
            val x2 = b.groupValues[3].toIntOrNull() ?: continue
            val y2 = b.groupValues[4].toIntOrNull() ?: continue
            val bw = x2 - x1
            val bh = y2 - y1
            if (bw <= 4 || bh <= 4) continue
            // Skip giant full-screen container wrappers so Gemini doesn't tap dead center (540,1200)
            if (bw > (screenW * 0.92f).toInt() && bh > (screenH * 0.55f).toInt()) continue
            // Skip top status bar icons (y2 <= 75) unless systemui is actually expanded (notifications/QS)
            if (pkg == "com.android.systemui" && y2 <= 90) continue

            val text = attrText.find(node)?.groupValues?.get(1)
                ?.replace("&quot;", "\"")
                ?.replace("&amp;", "&")
                ?.replace("\n", " ")
                ?.trim()
                ?.take(44)
                .orEmpty()
            val desc = attrDesc.find(node)?.groupValues?.get(1)
                ?.replace("&quot;", "\"")
                ?.replace("&amp;", "&")
                ?.replace("\n", " ")
                ?.trim()
                ?.take(44)
                .orEmpty()
            val resId = attrResId.find(node)?.groupValues?.get(1)?.take(24).orEmpty()
            val clickable = attrClickable.containsMatchIn(node)
            val editable = attrEditable.containsMatchIn(node)
            val checked = attrChecked.containsMatchIn(node)
            val focused = attrFocused.containsMatchIn(node)

            val label = when {
                text.isNotEmpty() -> text
                desc.isNotEmpty() -> desc
                else -> ""
            }
            if (label.isEmpty() && !clickable && !editable) continue
            // Skip anonymous non-labeled containers that don't even have a resource-id
            if (label.isEmpty() && resId.isEmpty() && !editable) continue

            val cx = (x1 + x2) / 2
            val cy = (y1 + y2) / 2
            val kind = attrClass.find(node)?.groupValues?.get(1)?.take(14).orEmpty()

            val tag = buildString {
                if (label.isNotEmpty()) append("\"$label\"")
                else if (resId.isNotEmpty()) append("#$resId")
                else append(kind.ifEmpty { "btn" })

                if (label.isNotEmpty() && resId.isNotEmpty() && (clickable || editable)) {
                    append("(#$resId)")
                }
                if (editable) append("[input]")
                else if (clickable) append("[click]")
                if (checked) append("[on]")
                if (focused) append("[focus]")
            }

            val entry = "$tag ($cx,$cy)"
            if (!seen.add(entry)) continue
            if (clickable || editable) {
                priorityLines.add(entry)
            } else {
                secondaryLines.add(entry)
            }
        }

        val combined = (priorityLines + secondaryLines).take(maxItems)
        if (combined.isEmpty()) null else combined.joinToString("; ")
    }

    /**
     * Converts a high-level gesture spec (`PATH x1,y1;x2,y2;... ms`, `HOLD x,y ms`, `DRAG x1,y1->x2,y2 ms`)
     * into a single smooth Android `input motionevent DOWN / MOVE / UP` shell sequence.
     */
    fun buildGestureShellCommand(spec: String): String? {
        val parts = spec.trim().split(Regex("\\s+"))
        if (parts.size < 2) return null
        val kind = parts[0].uppercase()
        val coordToken = parts[1]
        val durationMs = parts.getOrNull(2)?.toLongOrNull()?.coerceIn(150L, 4000L) ?: 650L

        fun parsePair(raw: String): Pair<Float, Float>? {
            val xy = raw.split(",")
            val x = xy.getOrNull(0)?.toFloatOrNull() ?: return null
            val y = xy.getOrNull(1)?.toFloatOrNull() ?: return null
            return x to y
        }

        fun interpolate(pts: List<Pair<Float, Float>>, targetSamples: Int): List<Pair<Float, Float>> {
            if (pts.size < 2) return pts
            val out = mutableListOf<Pair<Float, Float>>()
            val segs = pts.size - 1
            val perSeg = (targetSamples / segs).coerceIn(2, 12)
            for (i in 0 until segs) {
                val (x1, y1) = pts[i]
                val (x2, y2) = pts[i + 1]
                val steps = if (i == segs - 1) perSeg else perSeg - 1
                for (s in 0..steps) {
                    val t = s.toFloat() / perSeg.toFloat()
                    out.add((x1 + (x2 - x1) * t) to (y1 + (y2 - y1) * t))
                }
            }
            return out
        }

        return when (kind) {
            "HOLD" -> {
                val (x, y) = parsePair(coordToken) ?: return null
                val sec = String.format(java.util.Locale.US, "%.3f", durationMs / 1000.0)
                "input motionevent DOWN ${x.toInt()} ${y.toInt()} && sleep $sec && input motionevent UP ${x.toInt()} ${y.toInt()}"
            }
            "DRAG" -> {
                val ends = coordToken.split("->", ";")
                if (ends.size < 2) return null
                val p1 = parsePair(ends[0]) ?: return null
                val p2 = parsePair(ends[1]) ?: return null
                val sampled = interpolate(listOf(p1, p2), 14)
                val stepSec = String.format(java.util.Locale.US, "%.3f", (durationMs / sampled.size.coerceAtLeast(1)) / 1000.0)
                buildString {
                    append("input motionevent DOWN ${p1.first.toInt()} ${p1.second.toInt()}; sleep 0.14; ")
                    for (i in 1 until sampled.size) {
                        val (mx, my) = sampled[i]
                        append("input motionevent MOVE ${mx.toInt()} ${my.toInt()}; sleep $stepSec; ")
                    }
                    append("input motionevent UP ${p2.first.toInt()} ${p2.second.toInt()}")
                }
            }
            "PATH", "DRAW", "CURVE" -> {
                val pts = coordToken.split(";").mapNotNull(::parsePair)
                if (pts.size < 2) return null
                val sampled = interpolate(pts, (pts.size * 5).coerceIn(12, 36))
                val stepSec = String.format(java.util.Locale.US, "%.3f", (durationMs / sampled.size.coerceAtLeast(1)) / 1000.0)
                buildString {
                    val first = sampled.first()
                    val last = sampled.last()
                    append("input motionevent DOWN ${first.first.toInt()} ${first.second.toInt()}; ")
                    for (i in 1 until sampled.size) {
                        val (mx, my) = sampled[i]
                        append("input motionevent MOVE ${mx.toInt()} ${my.toInt()}; sleep $stepSec; ")
                    }
                    append("input motionevent UP ${last.first.toInt()} ${last.second.toInt()}")
                }
            }
            else -> null
        }
    }

    suspend fun runShellWithScreenRecord(
        command: String,
        timeoutSeconds: Long = 14L,
        postSettleMs: Long? = null,
        captureVisualAfter: Boolean = true
    ): ShizukuRecordedResult = withContext(Dispatchers.IO) {
        if (refreshStatus() != ShizukuStatus.READY) {
            return@withContext ShizukuRecordedResult(
                output = "Ошибка выполнения: Shizuku не подключён или не выдано разрешение",
                mediaBytes = null,
                mediaFileName = null,
                mediaMimeType = null
            )
        }
        val lower = command.lowercase()
        val isMutating = lower.contains("monkey ") || lower.contains("am start") || lower.contains("input ")
        val effectiveSettleMs = postSettleMs ?: when {
            lower.contains("monkey ") || lower.contains("am start") -> 520L
            lower.contains("input ") -> 220L
            else -> 80L
        }
        // IMPORTANT: never redirect $command stdout/stderr directly to a FUSE/app_data file!
        // Piping through `</dev/null 2>&1 | cat` keeps stdout as shell:fifo_file (pipefs),
        // preventing SELinux Binder Failed transaction errors on input/pm/am/cmd.
        val wrapped = "( $command ) </dev/null 2>&1 | cat"
        val res = runShell(wrapped, timeoutSeconds = timeoutSeconds)
        if (isMutating) invalidateForegroundCache()
        val textOut = res.getOrElse { err ->
            "Ошибка выполнения: ${err.message ?: "нет доступа Shizuku"}"
        }.ifBlank { "(пустой вывод)" }

        if (!captureVisualAfter) {
            return@withContext ShizukuRecordedResult(
                output = textOut,
                mediaBytes = null,
                mediaFileName = null,
                mediaMimeType = null,
                uiSummary = null,
                foregroundActivity = null
            )
        }

        if (effectiveSettleMs >= 80L) {
            delay(effectiveSettleMs.coerceIn(80L, 1200L))
        }

        coroutineScope {
            val shotDeferred = async { captureFastScreenJpeg(maxWidth = 540, quality = 60) }
            val uiDeferred = async {
                val fastNodes = dumpUiNodes(maxItems = 35)
                if (fastNodes.isNotEmpty()) {
                    fastNodes.joinToString("\n") { "[${it.markId}] ${it.displayTag()}" }
                } else {
                    dumpUiElementsSummary()
                }
            }
            val fgDeferred = async { getForegroundActivity() }
            val afterShot = shotDeferred.await()
            val uiSummary = uiDeferred.await()
            val fg = fgDeferred.await()
            ShizukuRecordedResult(
                output = textOut,
                mediaBytes = afterShot,
                mediaFileName = if (afterShot != null) "screen_after.jpg" else null,
                mediaMimeType = if (afterShot != null) "image/jpeg" else null,
                uiSummary = uiSummary,
                foregroundActivity = fg
            )
        }
    }

    companion object {
        private val newProcessMethod by lazy {
            Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
        }
        private val COMP_REGEX = Regex("""([a-zA-Z0-9_.]+/[a-zA-Z0-9_.$]+)""")
        private val WM_SIZE_REGEX = Regex("""(\d{3,4})x(\d{3,4})""")
        private val WM_OVERRIDE_REGEX = Regex("""Override size:\s*(\d{3,4})x(\d{3,4})""", RegexOption.IGNORE_CASE)
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 1715
    }
}
