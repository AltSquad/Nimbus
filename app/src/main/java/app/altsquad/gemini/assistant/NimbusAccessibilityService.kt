package app.altsquad.gemini.assistant

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.altsquad.gemini.shizuku.ShizukuBridge
import app.altsquad.gemini.shizuku.ShizukuStatus
import app.altsquad.gemini.shizuku.UiNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Lightweight on-device AccessibilityService for ultra-fast (5-15 ms) UI tree reading
 * and native Unicode text input (ACTION_SET_TEXT) without uiautomator dump delays.
 * Can be enabled manually in Android Accessibility Settings or automatically via Shizuku.
 */
class NimbusAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    @Volatile
    var lastWindowEventAtMs: Long = 0L
        private set

    @Volatile
    private var uiChangeWaiter: CompletableDeferred<Boolean>? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                lastWindowEventAtMs = System.currentTimeMillis()
                uiChangeWaiter?.complete(true)
                if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                    AssistContextStore.invalidate()
                }
            }
        }
    }

    suspend fun awaitUiChange(sinceMs: Long, timeoutMs: Long = 450L, settleMs: Long = 60L): Boolean {
        if (lastWindowEventAtMs > sinceMs) {
            if (settleMs > 0L) delay(settleMs)
            return true
        }
        val waiter = CompletableDeferred<Boolean>()
        uiChangeWaiter = waiter
        val changed = try {
            withTimeoutOrNull(timeoutMs) { waiter.await() } == true
        } finally {
            if (uiChangeWaiter === waiter) uiChangeWaiter = null
        }
        if (changed && settleMs > 0L) delay(settleMs)
        return changed
    }

    fun performGlobalKey(key: String): Boolean {
        val action = when (key.uppercase()) {
            "BACK" -> GLOBAL_ACTION_BACK
            "HOME" -> GLOBAL_ACTION_HOME
            "RECENTS" -> GLOBAL_ACTION_RECENTS
            else -> return false
        }
        return runCatching { performGlobalAction(action) }.getOrDefault(false)
    }

    fun scrollNative(direction: String): Boolean {
        val dir = direction.uppercase()
        val action = when (dir) {
            "DOWN", "RIGHT" -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            "UP", "LEFT" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> return false
        }
        return runCatching {
            val root = rootInActiveWindow ?: return false
            var best: AccessibilityNodeInfo? = null
            var bestArea = 0L
            val r = Rect()
            fun findScrollable(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 20) return
                if (node.isVisibleToUser && node.isScrollable) {
                    node.getBoundsInScreen(r)
                    val area = r.width().toLong().coerceAtLeast(0L) * r.height().toLong().coerceAtLeast(0L)
                    if (area > bestArea) {
                        bestArea = area
                        best = node
                    }
                }
                for (i in 0 until node.childCount) {
                    val c = runCatching { node.getChild(i) }.getOrNull()
                    if (c != null) findScrollable(c, depth + 1)
                }
            }
            findScrollable(root, 0)
            best?.performAction(action) == true
        }.getOrDefault(false)
    }

    fun clickNodeAtBounds(x1: Int, y1: Int, x2: Int, y2: Int): Boolean {
        val cx = (x1 + x2) / 2
        val cy = (y1 + y2) / 2
        return runCatching {
            val root = rootInActiveWindow ?: return false
            var best: AccessibilityNodeInfo? = null
            var bestScore = Long.MAX_VALUE
            val r = Rect()
            fun findMatch(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 28) return
                if (!node.isVisibleToUser) return
                node.getBoundsInScreen(r)
                val contains = cx in (r.left - 20)..(r.right + 20) && cy in (r.top - 20)..(r.bottom + 20)
                if (contains && node.isClickable) {
                    val dx = kotlin.math.abs(r.centerX() - cx).toLong()
                    val dy = kotlin.math.abs(r.centerY() - cy).toLong()
                    val area = r.width().toLong().coerceAtLeast(1L) * r.height().toLong().coerceAtLeast(1L)
                    val score = (dx + dy) * 1000L + (area / 500L)
                    if (score < bestScore) {
                        bestScore = score
                        best = node
                    }
                }
                for (i in 0 until node.childCount) {
                    val c = runCatching { node.getChild(i) }.getOrNull()
                    if (c != null) findMatch(c, depth + 1)
                }
            }
            findMatch(root, 0)
            best?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }.getOrDefault(false)
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun getForegroundPackage(): String? {
        return runCatching {
            val root = rootInActiveWindow ?: return null
            val pkg = root.packageName?.toString()?.takeIf { it.isNotBlank() && it != packageName }
            pkg
        }.getOrNull()
    }

    fun getActiveUiNodes(maxItems: Int = 55): List<UiNode> {
        return runCatching {
            val root = rootInActiveWindow ?: return emptyList()
            runCatching { root.refresh() }
            val (screenW, screenH) = run {
                val wm = getSystemService(WINDOW_SERVICE) as? WindowManager
                if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val b = wm.maximumWindowMetrics.bounds
                    b.width().coerceAtLeast(240) to b.height().coerceAtLeast(240)
                } else {
                    val dm = DisplayMetrics()
                    @Suppress("DEPRECATION")
                    wm?.defaultDisplay?.getRealMetrics(dm)
                    if (dm.widthPixels >= 240 && dm.heightPixels >= 240) {
                        dm.widthPixels to dm.heightPixels
                    } else {
                        resources.displayMetrics.widthPixels.coerceAtLeast(240) to
                            resources.displayMetrics.heightPixels.coerceAtLeast(240)
                    }
                }
            }
            val raw = ArrayList<UiNode>(80)
            val rect = Rect()

            fun collectDescendantLabel(parent: AccessibilityNodeInfo, maxDepth: Int = 4): String {
                val parts = LinkedHashSet<String>()
                fun dfs(n: AccessibilityNodeInfo?, d: Int) {
                    if (n == null || d > maxDepth || parts.size >= 3) return
                    val t = n.text?.toString()?.trim().orEmpty()
                    val cd = n.contentDescription?.toString()?.trim().orEmpty()
                    val v = (if (t.isNotEmpty()) t else cd).replace(WS_REGEX, " ")
                    if (v.isNotEmpty()) parts.add(v.take(28))
                    for (i in 0 until n.childCount) {
                        if (parts.size >= 3) break
                        val c = runCatching { n.getChild(i) }.getOrNull()
                        if (c != null) dfs(c, d + 1)
                    }
                }
                for (i in 0 until parent.childCount) {
                    if (parts.size >= 3) break
                    val c = runCatching { parent.getChild(i) }.getOrNull()
                    if (c != null) dfs(c, 1)
                }
                return parts.joinToString(" · ").take(56)
            }

            fun walk(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 28 || raw.size >= 180) return
                val pkg = node.packageName?.toString().orEmpty()
                if (pkg == packageName) return
                if (!node.isVisibleToUser) return

                node.getBoundsInScreen(rect)
                val bw = rect.width()
                val bh = rect.height()
                val inside = rect.right > 0 && rect.bottom > 0 && rect.left < screenW && rect.top < screenH

                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                var label = (if (text.isNotEmpty()) text else desc).replace(Regex("\\s+"), " ").take(56)
                val isClickableHere = node.isClickable || node.isLongClickable || node.isCheckable
                if (label.isEmpty() && isClickableHere && node.childCount > 0) {
                    label = collectDescendantLabel(node)
                }
                val resId = node.viewIdResourceName?.substringAfterLast('/')?.trim().orEmpty()
                val cls = node.className?.toString()?.substringAfterLast('.')?.trim().orEmpty()
                val clickable = node.isClickable || node.isLongClickable || node.isCheckable
                val editable = node.isEditable || cls.contains("EditText", ignoreCase = true)

                if (inside && bw >= 12 && bh >= 12 && (clickable || editable)) {
                    val isGiantWrapper = bw >= (screenW * 92) / 100 && bh >= (screenH * 85) / 100 && !editable
                    if (!isGiantWrapper) {
                        raw.add(
                            UiNode(
                                markId = 0,
                                label = label,
                                resourceId = resId,
                                className = cls,
                                x1 = rect.left.coerceIn(0, screenW),
                                y1 = rect.top.coerceIn(0, screenH),
                                x2 = rect.right.coerceIn(0, screenW),
                                y2 = rect.bottom.coerceIn(0, screenH),
                                clickable = clickable,
                                editable = editable,
                                checked = node.isChecked,
                                focused = node.isFocused
                            )
                        )
                    }
                }

                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull()
                    if (child != null) {
                        walk(child, depth + 1)
                    }
                }
            }

            walk(root, 0)
            val dedup = LinkedHashMap<String, UiNode>()
            for (n in raw) {
                val key = "${n.x1 / 16}_${n.y1 / 16}_${n.x2 / 16}_${n.y2 / 16}_${n.label}"
                if (!dedup.containsKey(key)) dedup[key] = n
            }
            // Only genuinely clickable or editable UI controls receive SoM [1]..[N] marks (never static TextViews)
            dedup.values
                .filter { it.clickable || it.editable }
                .take(maxItems)
                .mapIndexed { idx, n -> n.copy(markId = idx + 1) }
        }.getOrDefault(emptyList())
    }

    fun setTextNative(text: String, targetLabel: String? = null): Boolean {
        return runCatching {
            val root = rootInActiveWindow ?: return false
            val q = targetLabel?.trim()?.lowercase().orEmpty()
            var focusedEditable: AccessibilityNodeInfo? = null
            var matchingEditable: AccessibilityNodeInfo? = null
            var firstEditable: AccessibilityNodeInfo? = null

            fun findEditable(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 28) return
                val cls = node.className?.toString().orEmpty()
                val editable = node.isEditable || cls.contains("EditText", ignoreCase = true)
                if (editable && node.isVisibleToUser) {
                    if (firstEditable == null) firstEditable = node
                    if (node.isFocused) focusedEditable = node
                    if (q.isNotEmpty()) {
                        val txt = node.text?.toString()?.lowercase().orEmpty()
                        val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
                        val hint = node.hintText?.toString()?.lowercase().orEmpty()
                        if (txt.contains(q) || desc.contains(q) || hint.contains(q)) {
                            matchingEditable = node
                        }
                    }
                }
                for (i in 0 until node.childCount) {
                    val c = runCatching { node.getChild(i) }.getOrNull()
                    if (c != null) findEditable(c, depth + 1)
                }
            }

            findEditable(root, 0)
            val target = matchingEditable ?: focusedEditable ?: firstEditable ?: return false
            if (!target.isFocused) {
                target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }.getOrDefault(false)
    }

    companion object {
        private val WS_REGEX = Regex("""\s+""")
        @Volatile
        var instance: NimbusAccessibilityService? = null
            private set

        @Volatile
        private var autoEnableAttempted = false

        private const val COMPONENT_NAME =
            "app.altsquad.gemini/app.altsquad.gemini.assistant.NimbusAccessibilityService"

        suspend fun ensureEnabledViaShizuku(shizukuBridge: ShizukuBridge) = withContext(Dispatchers.IO) {
            if (instance != null || autoEnableAttempted) return@withContext
            if (shizukuBridge.refreshStatus() != ShizukuStatus.READY) return@withContext
            autoEnableAttempted = true
            runCatching {
                val existing = shizukuBridge.runShell(
                    "settings get secure enabled_accessibility_services",
                    timeoutSeconds = 3L
                ).getOrNull()?.trim().orEmpty()
                val clean = if (existing == "null" || existing.isBlank()) "" else existing
                val services = clean.split(':').map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
                if (!services.contains(COMPONENT_NAME)) {
                    services.add(COMPONENT_NAME)
                    val joined = services.joinToString(":")
                    shizukuBridge.runShell(
                        "settings put secure enabled_accessibility_services '$joined' && settings put secure accessibility_enabled 1",
                        timeoutSeconds = 4L
                    )
                } else {
                    shizukuBridge.runShell("settings put secure accessibility_enabled 1", timeoutSeconds = 3L)
                }
            }
        }
    }
}
