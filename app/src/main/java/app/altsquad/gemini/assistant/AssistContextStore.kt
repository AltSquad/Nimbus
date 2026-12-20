package app.altsquad.gemini.assistant

import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import app.altsquad.gemini.shizuku.UiNode

data class AssistScreenSnapshot(
    val webUri: String = "",
    val structuredData: String = "",
    val activityName: String = "",
    val screenSummary: String = "",
    val clickableNodes: List<UiNode> = emptyList(),
    val updatedAtMs: Long = 0L
)

/**
 * Holds the latest Android system Screen Context (AssistStructure + AssistContent)
 * received via VoiceInteractionSession.onHandleAssist (both on startup and silent refresh).
 */
object AssistContextStore {
    @Volatile
    var latest: AssistScreenSnapshot = AssistScreenSnapshot()
        private set

    private val INTERACTIVE_HTML_TAGS = setOf(
        "button", "a", "input", "textarea", "select", "option", "summary"
    )

    fun updateFromAssist(
        context: Context,
        structure: AssistStructure?,
        content: AssistContent?
    ) {
        val (screenW, screenH) = resolvePhysicalScreen(context)
        val webUri = content?.webUri?.toString()?.trim().orEmpty()
        val structuredData = content?.structuredData?.trim()?.take(360).orEmpty()
        val activityName = structure?.activityComponent?.flattenToShortString().orEmpty()

        val collectedNodes = ArrayList<UiNode>(64)
        val summaryParts = LinkedHashSet<String>()

        if (structure != null) {
            val winCount = structure.windowNodeCount.coerceAtMost(4)
            for (w in 0 until winCount) {
                val winNode = runCatching { structure.getWindowNodeAt(w) }.getOrNull() ?: continue
                val root = winNode.rootViewNode ?: continue
                walkViewNode(
                    node = root,
                    parentX = winNode.left,
                    parentY = winNode.top,
                    depth = 0,
                    screenW = screenW,
                    screenH = screenH,
                    outNodes = collectedNodes,
                    summaryParts = summaryParts
                )
            }
        }

        // Deduplicate & number clickable nodes
        val dedup = LinkedHashMap<String, UiNode>()
        for (n in collectedNodes) {
            val key = "${n.x1 / 16}_${n.y1 / 16}_${n.x2 / 16}_${n.y2 / 16}_${n.label}"
            if (!dedup.containsKey(key)) dedup[key] = n
        }
        val finalNodes = dedup.values.take(45).mapIndexed { idx, n -> n.copy(markId = idx + 1) }

        val summary = summaryParts.joinToString(" | ").take(320)
        latest = AssistScreenSnapshot(
            webUri = webUri,
            structuredData = structuredData,
            activityName = activityName,
            screenSummary = summary,
            clickableNodes = finalNodes,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun invalidate() {
        latest = AssistScreenSnapshot()
    }

    fun getFreshClickableNodes(maxAgeMs: Long = 8_000L): List<UiNode> {
        val snap = latest
        if (snap.updatedAtMs <= 0L) return emptyList()
        if ((System.currentTimeMillis() - snap.updatedAtMs) > maxAgeMs) return emptyList()
        return snap.clickableNodes
    }

    fun buildCompactContext(maxAgeMs: Long = 20_000L): String {
        val snap = latest
        if (snap.updatedAtMs <= 0L) return ""
        if ((System.currentTimeMillis() - snap.updatedAtMs) > maxAgeMs) return ""
        return buildString {
            if (snap.activityName.isNotEmpty()) {
                appendLine("Foreground activity: ${snap.activityName}")
            }
            if (snap.webUri.isNotEmpty()) {
                appendLine("Active URL (AssistContent): ${snap.webUri.take(180)}")
            }
            if (snap.structuredData.isNotEmpty()) {
                appendLine("Page structured data: ${snap.structuredData.take(200)}")
            }
            if (snap.screenSummary.isNotEmpty()) {
                appendLine("AssistStructure summary: ${snap.screenSummary.take(260)}")
            }
        }.trim()
    }

    private fun collectChildText(node: AssistStructure.ViewNode, maxDepth: Int = 3): String {
        val parts = LinkedHashSet<String>()
        fun dfs(n: AssistStructure.ViewNode, d: Int) {
            if (d > maxDepth || parts.size >= 3) return
            val t = n.text?.toString()?.trim().orEmpty()
            val cd = n.contentDescription?.toString()?.trim().orEmpty()
            val hint = n.hint?.trim().orEmpty()
            val v = when {
                t.isNotEmpty() -> t
                cd.isNotEmpty() -> cd
                hint.isNotEmpty() -> hint
                else -> ""
            }.replace(Regex("\\s+"), " ")
            if (v.isNotEmpty()) parts.add(v.take(28))
            val count = n.childCount.coerceAtMost(20)
            for (i in 0 until count) {
                if (parts.size >= 3) break
                runCatching { n.getChildAt(i) }.getOrNull()?.let { dfs(it, d + 1) }
            }
        }
        val count = node.childCount.coerceAtMost(20)
        for (i in 0 until count) {
            if (parts.size >= 3) break
            runCatching { node.getChildAt(i) }.getOrNull()?.let { dfs(it, 1) }
        }
        return parts.joinToString(" · ").take(56)
    }

    private fun walkViewNode(
        node: AssistStructure.ViewNode,
        parentX: Int,
        parentY: Int,
        depth: Int,
        screenW: Int,
        screenH: Int,
        outNodes: MutableList<UiNode>,
        summaryParts: MutableSet<String>
    ) {
        if (depth > 26 || outNodes.size >= 140) return
        if (node.visibility != android.view.View.VISIBLE) return

        val x1 = parentX + node.left
        val y1 = parentY + node.top
        val x2 = x1 + node.width
        val y2 = y1 + node.height
        val bw = node.width
        val bh = node.height
        val inside = x2 > 0 && y2 > 0 && x1 < screenW && y1 < screenH

        val htmlTag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.htmlInfo?.tag?.lowercase().orEmpty()
        } else ""
        val ariaLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.htmlInfo?.attributes?.firstOrNull { pair ->
                pair.first.equals("aria-label", ignoreCase = true) ||
                    pair.first.equals("placeholder", ignoreCase = true) ||
                    pair.first.equals("title", ignoreCase = true)
            }?.second?.trim().orEmpty()
        } else ""

        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val hint = node.hint?.trim().orEmpty()
        var label = when {
            text.isNotEmpty() -> text
            desc.isNotEmpty() -> desc
            ariaLabel.isNotEmpty() -> ariaLabel
            hint.isNotEmpty() -> hint
            else -> ""
        }.replace(Regex("\\s+"), " ").take(56)

        if (inside && label.isNotEmpty() && summaryParts.size < 10) {
            summaryParts.add(label.take(40))
        }

        val cls = node.className?.substringAfterLast('.')?.trim().orEmpty()
        val resId = node.idEntry?.trim().orEmpty()
        val isHtmlInteractive = htmlTag in INTERACTIVE_HTML_TAGS
        val clickable = node.isClickable || node.isLongClickable || node.isCheckable || isHtmlInteractive
        val editable = node.inputType != 0 || cls.contains("EditText", ignoreCase = true) ||
            htmlTag == "input" || htmlTag == "textarea"

        if (label.isEmpty() && (clickable || editable) && node.childCount > 0) {
            label = collectChildText(node)
        }

        if (inside && bw >= 12 && bh >= 12 && (clickable || editable)) {
            val isGiantWrapper = bw >= (screenW * 92) / 100 && bh >= (screenH * 85) / 100 && !editable
            if (!isGiantWrapper) {
                outNodes.add(
                    UiNode(
                        markId = 0,
                        label = label,
                        resourceId = resId.ifEmpty { htmlTag },
                        className = cls.ifEmpty { htmlTag },
                        x1 = x1.coerceIn(0, screenW),
                        y1 = y1.coerceIn(0, screenH),
                        x2 = x2.coerceIn(0, screenW),
                        y2 = y2.coerceIn(0, screenH),
                        clickable = clickable,
                        editable = editable,
                        checked = node.isChecked,
                        focused = node.isFocused
                    )
                )
            }
        }

        val childOffsetX = x1 - node.scrollX
        val childOffsetY = y1 - node.scrollY
        val count = node.childCount.coerceAtMost(40)
        for (i in 0 until count) {
            val child = runCatching { node.getChildAt(i) }.getOrNull() ?: continue
            walkViewNode(child, childOffsetX, childOffsetY, depth + 1, screenW, screenH, outNodes, summaryParts)
        }
    }

    private fun resolvePhysicalScreen(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            if (b.width() >= 240 && b.height() >= 240) return b.width() to b.height()
        }
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getRealMetrics(dm)
        return if (dm.widthPixels >= 240 && dm.heightPixels >= 240) {
            dm.widthPixels to dm.heightPixels
        } else {
            context.resources.displayMetrics.widthPixels.coerceAtLeast(240) to
                context.resources.displayMetrics.heightPixels.coerceAtLeast(240)
        }
    }
}
