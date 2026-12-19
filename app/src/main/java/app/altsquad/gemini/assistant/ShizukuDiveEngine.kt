package app.altsquad.gemini.assistant

import android.content.Context
import app.altsquad.gemini.network.GeminiDecisionClient
import app.altsquad.gemini.shizuku.ShizukuBridge
import app.altsquad.gemini.shizuku.ShizukuStatus
import app.altsquad.gemini.shizuku.UiNode
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class DiveStepOutcome(
    val toolResponse: JsonObject,
    val somFrameToStream: ByteArray? = null,
    val statusLabel: String = ""
)

/**
 * Dive Makeup-inspired 4-tier Android/Shizuku execution engine:
 *  - Tier 1 (L1 Router, 0 ms): direct PackageManager app launch, hardware/system toggles, key events, scrolls, and exact UI-tree label matching.
 *  - Tier 2 (L2 Grounding, ~150 ms): Set-of-Mark (SoM) 540px screenshot + Gemini Decision 2 calibrated mark selection (0 output tokens).
 *  - Tier 3 (Self-Exclusion): hides the floating 3D star & cursor during screencap so the agent never sees itself.
 *  - Tier 4 (Step Verification + Sensitive Guard): waits for UI stabilization, dumps fresh UI tree, and flags sensitive payment/delete/password dialogs.
 */
class ShizukuDiveEngine(
    private val context: Context,
    private val shizukuBridge: ShizukuBridge,
    private val decisionClient: GeminiDecisionClient,
    private val apiKeyProvider: () -> String,
    private val onHideOverlayForCapture: suspend (Boolean) -> Unit
) {
    @Volatile
    private var lastNodes: List<UiNode> = emptyList()
    private var lastScreenSignature: String = ""

    suspend fun executeToolCall(
        name: String,
        args: JsonObject
    ): DiveStepOutcome {
        if (shizukuBridge.refreshStatus() != ShizukuStatus.READY) {
            return DiveStepOutcome(
                toolResponse = buildJsonObject {
                    put("ok", false)
                    put("error", "Shizuku не подключён или не выдано разрешение.")
                },
                statusLabel = "Shizuku не подключён"
            )
        }

        return when (name) {
            "open_app" -> handleOpenApp(args)
            "device_control" -> handleDeviceControl(args)
            "press_key" -> handlePressKey(args)
            "scroll" -> handleScroll(args)
            "type_text" -> handleTypeText(args)
            "tap_target" -> handleTapTarget(args)
            "observe_screen" -> handleObserveScreen(args)
            "run_shell" -> handleRunShell(args)
            else -> DiveStepOutcome(
                toolResponse = buildJsonObject {
                    put("ok", false)
                    put("error", "Неизвестный инструмент: $name")
                }
            )
        }
    }

    private suspend fun handleOpenApp(args: JsonObject): DiveStepOutcome {
        val appName = args["app_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (appName.isEmpty()) {
            return errorOutcome("Не указано имя приложения")
        }

        val lower = appName.lowercase()
        val cmd = when {
            lower.contains("настрой") || lower == "settings" ->
                "am start -a android.settings.SETTINGS"
            lower.contains("wi-fi") || lower.contains("wifi") || lower.contains("вайфай") ->
                "am start -a android.settings.WIFI_SETTINGS"
            lower.contains("bluetooth") || lower.contains("блютуз") ->
                "am start -a android.settings.BLUETOOTH_SETTINGS"
            lower.contains("камер") || lower == "camera" ->
                "am start -a android.media.action.STILL_IMAGE_CAMERA"
            else -> {
                val pkg = shizukuBridge.findPackageByAppName(appName)
                if (pkg != null) {
                    "monkey -p $pkg -c android.intent.category.LAUNCHER 1"
                } else {
                    null
                }
            }
        }

        if (cmd == null) {
            return DiveStepOutcome(
                toolResponse = buildJsonObject {
                    put("ok", false)
                    put("error", "Приложение '$appName' не найдено среди установленных.")
                },
                statusLabel = "Не найдено: $appName"
            )
        }

        val res = shizukuBridge.runShell(cmd, timeoutSeconds = 6L)
        delay(550)
        return verifiedScreenOutcome(
            actionSummary = if (res.isSuccess) "Открыто: $appName" else "Ошибка запуска: $appName",
            shellOk = res.isSuccess
        )
    }

    private suspend fun handleDeviceControl(args: JsonObject): DiveStepOutcome {
        val setting = args["setting"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val value = args["value"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()

        val cmd = when (setting) {
            "wifi", "wi-fi" -> when (value) {
                "on", "enable", "true", "1" -> "svc wifi enable"
                "off", "disable", "false", "0" -> "svc wifi disable"
                else -> "am start -a android.settings.WIFI_SETTINGS"
            }
            "bluetooth", "bt" -> when (value) {
                "on", "enable", "true", "1" -> "cmd bluetooth_manager enable"
                "off", "disable", "false", "0" -> "cmd bluetooth_manager disable"
                else -> "am start -a android.settings.BLUETOOTH_SETTINGS"
            }
            "brightness" -> {
                val pct = value.replace("%", "").toIntOrNull()?.coerceIn(5, 100) ?: 50
                val raw = (pct * 255) / 100
                "settings put system screen_brightness_mode 0 && settings put system screen_brightness $raw"
            }
            "dnd" -> when (value) {
                "on", "enable", "true" -> "cmd notification set_dnd priority"
                else -> "cmd notification set_dnd off"
            }
            "notifications" -> "cmd statusbar expand-notifications"
            "quick_settings" -> "cmd statusbar expand-settings"
            "volume_up" -> "input keyevent 24"
            "volume_down" -> "input keyevent 25"
            "mute" -> "input keyevent 164"
            else -> null
        }

        if (cmd == null) {
            return errorOutcome("Неподдерживаемая настройка: $setting")
        }

        val res = shizukuBridge.runShell(cmd, timeoutSeconds = 5L)
        delay(220)
        return DiveStepOutcome(
            toolResponse = buildJsonObject {
                put("ok", res.isSuccess)
                put("action", "$setting=$value")
                put("output", res.getOrNull()?.take(180) ?: res.exceptionOrNull()?.message.orEmpty())
            },
            statusLabel = "$setting: $value"
        )
    }

    private suspend fun handlePressKey(args: JsonObject): DiveStepOutcome {
        val key = args["key"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase().orEmpty()
        val code = when (key) {
            "HOME" -> 3
            "BACK" -> 4
            "ENTER" -> 66
            "RECENTS", "APP_SWITCH" -> 187
            "VOLUME_UP" -> 24
            "VOLUME_DOWN" -> 25
            "MEDIA_PLAY_PAUSE" -> 85
            "MEDIA_NEXT" -> 87
            "MEDIA_PREV" -> 88
            else -> return errorOutcome("Неизвестная клавиша: $key")
        }
        shizukuBridge.runShell("input keyevent $code", timeoutSeconds = 4L)
        delay(320)
        return verifiedScreenOutcome("Нажата клавиша $key")
    }

    private suspend fun handleScroll(args: JsonObject): DiveStepOutcome {
        val dir = args["direction"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase() ?: "DOWN"
        val (w, h) = shizukuBridge.getScreenResolution() ?: (1080 to 2400)
        val cx = w / 2
        val (x1, y1, x2, y2) = when (dir) {
            "UP" -> listOf(cx, (h * 0.30f).toInt(), cx, (h * 0.78f).toInt())
            "LEFT" -> listOf((w * 0.80f).toInt(), h / 2, (w * 0.20f).toInt(), h / 2)
            "RIGHT" -> listOf((w * 0.20f).toInt(), h / 2, (w * 0.80f).toInt(), h / 2)
            else -> listOf(cx, (h * 0.76f).toInt(), cx, (h * 0.28f).toInt())
        }
        AiCursorController.showSwipe(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat())
        shizukuBridge.runShell("input swipe $x1 $y1 $x2 $y2 260", timeoutSeconds = 5L)
        delay(350)
        return verifiedScreenOutcome("Прокрутка $dir")
    }

    private suspend fun handleTypeText(args: JsonObject): DiveStepOutcome {
        val text = args["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val submit = args["submit"]?.jsonPrimitive?.booleanOrNull ?: false
        val targetField = args["target_field"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (text.isEmpty()) return errorOutcome("Пустой текст для ввода")

        // If target_field specified or no field focused, tap the best editable node first
        val nodes = shizukuBridge.dumpUiNodes(maxItems = 50)
        lastNodes = nodes
        val fieldNode = if (targetField.isNotEmpty()) {
            findBestTreeMatch(nodes, targetField) ?: nodes.firstOrNull { it.editable }
        } else {
            nodes.firstOrNull { it.editable && it.focused } ?: nodes.firstOrNull { it.editable }
        }
        if (fieldNode != null && !fieldNode.focused) {
            AiCursorController.showTap(fieldNode.centerX.toFloat(), fieldNode.centerY.toFloat())
            shizukuBridge.runShell("input tap ${fieldNode.centerX} ${fieldNode.centerY}", timeoutSeconds = 4L)
            delay(220)
        }

        // Use clipboard + paste for non-ASCII (Cyrillic) or shell-safe input text for ASCII
        val isAsciiSimple = text.all { it.code in 32..126 && it != '"' && it != '\'' && it != '\\' && it != '$' && it != '`' }
        if (isAsciiSimple) {
            val escaped = text.replace(" ", "%s")
            shizukuBridge.runShell("input text \"$escaped\"", timeoutSeconds = 5L)
        } else {
            val safe = text.replace("'", "'\\''")
            shizukuBridge.runShell(
                "cmd clipboard set text '$safe' >/dev/null 2>&1 || am broadcast -a clipper.set -e text '$safe' >/dev/null 2>&1; input keyevent 279",
                timeoutSeconds = 5L
            )
        }

        if (submit) {
            delay(120)
            shizukuBridge.runShell("input keyevent 66", timeoutSeconds = 4L)
        }
        delay(300)
        return verifiedScreenOutcome("Введён текст: ${text.take(32)}")
    }

    private suspend fun handleTapTarget(args: JsonObject): DiveStepOutcome {
        val target = args["target"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val markId = args["mark_id"]?.jsonPrimitive?.intOrNull
        val confirmed = args["user_confirmed"]?.jsonPrimitive?.booleanOrNull ?: false

        val nodes = shizukuBridge.dumpUiNodes(maxItems = 60)
        lastNodes = nodes

        // Sensitive screen guard (Dive Makeup style)
        if (!confirmed) {
            val sensitiveHit = detectSensitiveScreen(nodes, target)
            if (sensitiveHit != null) {
                return DiveStepOutcome(
                    toolResponse = buildJsonObject {
                        put("ok", false)
                        put("needs_user_confirmation", true)
                        put("warning", "Обнаружено чувствительное действие ($sensitiveHit). Спроси подтверждение голосом у пользователя перед нажатием.")
                    },
                    statusLabel = "Нужно подтверждение"
                )
            }
        }

        // 1. Direct mark_id tap (0 ms)
        if (markId != null) {
            val node = nodes.firstOrNull { it.markId == markId }
            if (node != null) {
                return executeTapAndVerify(node, "L1 mark [$markId]")
            }
        }

        // 2. Tier 1: 0 ms exact/fuzzy UI-tree match
        if (target.isNotEmpty()) {
            val directMatch = findBestTreeMatch(nodes, target)
            if (directMatch != null) {
                return executeTapAndVerify(directMatch, "L1 tree: ${directMatch.label.ifEmpty { directMatch.resourceId }}")
            }
        }

        // 3. Tier 2: Set-of-Mark (SoM) 540px screenshot + Gemini Decision 2 (~150 ms, 0 output tokens)
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isNotEmpty() && nodes.isNotEmpty()) {
            val fg = shizukuBridge.getForegroundActivity()
            val somBytes = captureSoMWithSelfExclusion(nodes)
            val decision = decisionClient.decideSoMStep(
                apiKey = apiKey,
                goal = target.ifEmpty { "Tap target element" },
                somJpegBytes = somBytes,
                nodes = nodes,
                foregroundActivity = fg
            ).getOrNull()

            if (decision != null) {
                if (decision.stepDone) {
                    return verifiedScreenOutcome("Decision 2 (${decision.latencyMs} мс): шаг уже выполнен")
                }
                when (decision.nextAction) {
                    "tap_mark" -> {
                        val picked = decision.targetMarkId?.let { id -> nodes.firstOrNull { it.markId == id } }
                        if (picked != null && decision.targetMarkConfidence >= 0.40) {
                            return executeTapAndVerify(
                                picked,
                                "Decision 2 (${decision.latencyMs} мс) -> [${picked.markId}]"
                            )
                        }
                    }
                    "scroll_down" -> return handleScroll(buildJsonObject { put("direction", "DOWN") })
                    "scroll_up" -> return handleScroll(buildJsonObject { put("direction", "UP") })
                    "back" -> return handlePressKey(buildJsonObject { put("key", "BACK") })
                    "stuck" -> {
                        return DiveStepOutcome(
                            toolResponse = buildJsonObject {
                                put("ok", false)
                                put("decision_latency_ms", decision.latencyMs)
                                put("message", "Decision 2 не уверен, куда нажать (confidence=${"%.2f".format(decision.targetMarkConfidence)}). Посмотри SoM-экран или уточни у пользователя.")
                                put("elements", formatCompactNodes(nodes, 30))
                            },
                            somFrameToStream = somBytes,
                            statusLabel = "Уточнение экрана"
                        )
                    }
                }
            }
        }

        // Fallback: return compact numbered list + SoM frame so Live can inspect if needed
        val somBytes = captureSoMWithSelfExclusion(nodes)
        return DiveStepOutcome(
            toolResponse = buildJsonObject {
                put("ok", false)
                put("error", "Элемент '$target' не найден на экране. Выбери mark_id из списка или прокрути экран.")
                put("elements", formatCompactNodes(nodes, 30))
            },
            somFrameToStream = somBytes,
            statusLabel = "Элемент не найден"
        )
    }

    private suspend fun handleObserveScreen(args: JsonObject): DiveStepOutcome {
        val withSom = args["with_som"]?.jsonPrimitive?.booleanOrNull ?: true
        val nodes = shizukuBridge.dumpUiNodes(maxItems = 50)
        lastNodes = nodes
        val fg = shizukuBridge.getForegroundActivity()
        val somBytes = if (withSom) captureSoMWithSelfExclusion(nodes) else null
        return DiveStepOutcome(
            toolResponse = buildJsonObject {
                put("ok", true)
                put("foreground_activity", fg.orEmpty())
                put("elements_count", nodes.size)
                put("elements", formatCompactNodes(nodes, 35))
            },
            somFrameToStream = somBytes,
            statusLabel = "Анализ экрана"
        )
    }

    private suspend fun handleRunShell(args: JsonObject): DiveStepOutcome {
        val cmd = args["command"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (cmd.isEmpty()) return errorOutcome("Пустая shell-команда")
        val lower = cmd.lowercase()
        if (lower.contains("rm -rf") || lower.contains("reboot") || lower.contains("format") || lower.contains("factory")) {
            return errorOutcome("Опасная команда заблокирована")
        }
        val res = shizukuBridge.runShell(cmd, timeoutSeconds = 8L)
        delay(220)
        return DiveStepOutcome(
            toolResponse = buildJsonObject {
                put("ok", res.isSuccess)
                put("output", res.getOrNull()?.take(300) ?: res.exceptionOrNull()?.message.orEmpty())
            },
            statusLabel = "Shell выполнен"
        )
    }

    private suspend fun executeTapAndVerify(node: UiNode, reason: String): DiveStepOutcome {
        AiCursorController.showTap(node.centerX.toFloat(), node.centerY.toFloat())
        val res = shizukuBridge.runShell("input tap ${node.centerX} ${node.centerY}", timeoutSeconds = 4L)
        delay(300)
        return verifiedScreenOutcome(
            actionSummary = if (res.isSuccess) "Нажато ${node.displayTag()} ($reason)" else "Ошибка нажатия ${node.displayTag()}",
            shellOk = res.isSuccess
        )
    }

    private suspend fun verifiedScreenOutcome(actionSummary: String, shellOk: Boolean = true): DiveStepOutcome {
        val fg = shizukuBridge.getForegroundActivity().orEmpty()
        val nodes = shizukuBridge.dumpUiNodes(maxItems = 45)
        lastNodes = nodes
        val compact = formatCompactNodes(nodes, 25)
        val newSig = "$fg|${compact.take(240)}"
        val screenChanged = lastScreenSignature.isEmpty() || (newSig != lastScreenSignature)
        lastScreenSignature = newSig
        val freshFrame = shizukuBridge.captureScreenJpeg(maxWidth = 540, quality = 60)
        return DiveStepOutcome(
            toolResponse = buildJsonObject {
                put("ok", shellOk)
                put("action", actionSummary)
                put("foreground_activity", fg)
                put("screen_changed", screenChanged)
                put("fresh_frame_sent", freshFrame != null)
                put("elements", compact)
            },
            somFrameToStream = freshFrame,
            statusLabel = actionSummary
        )
    }

    private suspend fun captureSoMWithSelfExclusion(nodes: List<UiNode>): ByteArray? {
        return try {
            onHideOverlayForCapture(true)
            delay(55)
            shizukuBridge.captureSetOfMarkJpeg(nodes = nodes, maxWidth = 540, quality = 62)
        } finally {
            onHideOverlayForCapture(false)
        }
    }

    private fun findBestTreeMatch(nodes: List<UiNode>, query: String): UiNode? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null

        // 1. Exact clickable label match
        nodes.firstOrNull { (it.clickable || it.editable) && it.label.equals(q, ignoreCase = true) }?.let { return it }
        // 2. Exact any label match
        nodes.firstOrNull { it.label.equals(q, ignoreCase = true) }?.let { return it }
        // 3. Unique substring match on clickable/editable nodes
        val clickableContains = nodes.filter {
            (it.clickable || it.editable) &&
                (it.label.lowercase().contains(q) || it.resourceId.lowercase().contains(q))
        }
        if (clickableContains.size == 1) return clickableContains.first()
        // 4. Starts-with match on clickable
        clickableContains.firstOrNull { it.label.lowercase().startsWith(q) }?.let { return it }
        return null
    }

    private fun detectSensitiveScreen(nodes: List<UiNode>, target: String): String? {
        val t = target.lowercase()
        val dangerTargetWords = listOf("оплат", "pay", "перевести", "transfer", "удалить аккаунт", "delete account", "сброс", "format")
        dangerTargetWords.firstOrNull { t.contains(it) }?.let { return it }

        val joined = nodes.joinToString(" ") { it.label.lowercase() }
        if ((joined.contains("cvv") || joined.contains("cvc") || joined.contains("номер карты")) &&
            (t.contains("оплат") || t.contains("подтверд") || t.contains("pay") || t.contains("confirm"))
        ) {
            return "оплата картой"
        }
        return null
    }

    private fun formatCompactNodes(nodes: List<UiNode>, limit: Int): String {
        return nodes.take(limit).joinToString("; ") { "[${it.markId}] ${it.displayTag()}" }
    }

    private fun errorOutcome(msg: String): DiveStepOutcome = DiveStepOutcome(
        toolResponse = buildJsonObject {
            put("ok", false)
            put("error", msg)
        },
        statusLabel = msg
    )
}
