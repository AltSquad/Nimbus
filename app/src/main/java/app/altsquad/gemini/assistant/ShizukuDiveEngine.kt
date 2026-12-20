package app.altsquad.gemini.assistant

import android.content.Context
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import androidx.compose.ui.geometry.Offset
import app.altsquad.gemini.network.GeminiDecisionClient
import app.altsquad.gemini.shizuku.ShizukuBridge
import app.altsquad.gemini.shizuku.ShizukuStatus
import app.altsquad.gemini.shizuku.UiNode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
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
    private val onHideOverlayForCapture: suspend (Boolean) -> Unit,
    private val conversationContextProvider: () -> String = { "" },
    private val activeUserGoalProvider: () -> String = { "" }
) {
    private val recentSteps = ArrayDeque<String>(8)
    @Volatile
    private var lastNodes: List<UiNode> = emptyList()
    @Volatile
    private var lastNodesUpdatedMs: Long = 0L
    @Volatile
    private var lastNodesFg: String = ""
    @Volatile
    private var lastTrackedGoal: String = ""
    @Volatile
    private var consecutiveNoChangeCount: Int = 0
    @Volatile
    private var lastTapCoordSignature: String = ""
    @Volatile
    private var sameTapRepeatCount: Int = 0

    fun updateCachedNodes(nodes: List<UiNode>) {
        if (nodes.isNotEmpty()) {
            lastNodes = nodes
            lastNodesUpdatedMs = System.currentTimeMillis()
        }
    }
    private var lastScreenSignature: String = ""
    @Volatile
    private var torchEnabledState: Boolean = false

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
            "tap_point" -> handleTapPoint(args)
            "swipe_gesture" -> handleSwipeGesture(args)
            "drag_path" -> handleDragPath(args)
            "type_text" -> handleTypeText(args)
            "tap_target" -> handleTapTarget(args)
            "batch_actions" -> handleBatchActions(args)
            "observe_screen" -> handleObserveScreen(args)
            "finish_task" -> DiveStepOutcome(
                toolResponse = buildJsonObject {
                    put("ok", true)
                    put("finished", true)
                },
                statusLabel = "Готово"
            )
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
        val a11ySvc = NimbusAccessibilityService.instance
        if (a11ySvc != null) {
            a11ySvc.awaitUiChange(sinceMs = System.currentTimeMillis(), timeoutMs = 850L, settleMs = 80L)
        } else {
            delay(480)
        }
        GeminiVoiceInteractionService.requestSilentAssistRefresh()
        return verifiedScreenOutcome(
            actionSummary = if (res.isSuccess) "Открыто: $appName" else "Ошибка запуска: $appName",
            shellOk = res.isSuccess
        )
    }

    private suspend fun handleDeviceControl(args: JsonObject): DiveStepOutcome {
        val setting = args["setting"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val value = args["value"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()

        // 1. Native Android Flashlight via CameraManager (0 ms, works reliably without Shizuku)
        if (setting in setOf("flashlight", "torch", "фонарик")) {
            return handleFlashlightControl(value)
        }

        // 2. Native Android AudioManager Volume (exact %, up/down/max/mute/unmute)
        if (setting in setOf("volume", "media_volume", "громкость", "volume_up", "volume_down", "mute")) {
            return handleVolumeControl(setting, value)
        }

        val cmd = when (setting) {
            "wifi", "wi-fi", "вайфай" -> when (value) {
                "on", "enable", "true", "1" -> "svc wifi enable"
                "off", "disable", "false", "0" -> "svc wifi disable"
                else -> "am start -a android.settings.WIFI_SETTINGS"
            }
            "bluetooth", "bt", "блютуз" -> when (value) {
                "on", "enable", "true", "1" -> "svc bluetooth enable 2>/dev/null || cmd bluetooth_manager enable"
                "off", "disable", "false", "0" -> "svc bluetooth disable 2>/dev/null || cmd bluetooth_manager disable"
                else -> "am start -a android.settings.BLUETOOTH_SETTINGS"
            }
            "mobile_data", "data", "интернет", "мобильный интернет" -> when (value) {
                "on", "enable", "true", "1" -> "svc data enable"
                "off", "disable", "false", "0" -> "svc data disable"
                else -> "am start -a android.settings.DATA_ROAMING_SETTINGS"
            }
            "airplane", "airplane_mode", "авиарежим" -> when (value) {
                "on", "enable", "true", "1" -> "cmd connectivity airplane-mode enable"
                "off", "disable", "false", "0" -> "cmd connectivity airplane-mode disable"
                else -> "am start -a android.settings.AIRPLANE_MODE_SETTINGS"
            }
            "brightness", "яркость" -> {
                if (value == "auto" || value == "auto_on") {
                    "settings put system screen_brightness_mode 1"
                } else {
                    val currentRaw = shizukuBridge.runShell("settings get system screen_brightness", timeoutSeconds = 3L)
                        .getOrNull()?.trim()?.toIntOrNull() ?: 128
                    val currentPct = ((currentRaw.coerceIn(0, 255) * 100) / 255).coerceIn(5, 100)
                    val targetPct = when (value) {
                        "max", "full", "high" -> 100
                        "min", "low" -> 8
                        "up", "higher", "increase", "+" -> (currentPct + 22).coerceAtMost(100)
                        "down", "lower", "decrease", "-" -> (currentPct - 22).coerceAtLeast(5)
                        else -> value.replace("%", "").toIntOrNull()?.coerceIn(5, 100) ?: 60
                    }
                    val raw = ((targetPct * 255) / 100).coerceIn(1, 255)
                    val floatVal = String.format(java.util.Locale.US, "%.2f", targetPct / 100f)
                    "settings put system screen_brightness_mode 0 && settings put system screen_brightness $raw && (cmd display set-brightness $floatVal 2>/dev/null || true)"
                }
            }
            "dnd", "не беспокоить" -> when (value) {
                "on", "enable", "true", "1" -> "cmd notification set_dnd priority"
                else -> "cmd notification set_dnd off"
            }
            "auto_rotate", "rotation", "автоповорот" -> when (value) {
                "on", "enable", "true", "1" -> "settings put system accelerometer_rotation 1"
                "off", "disable", "false", "0" -> "settings put system accelerometer_rotation 0"
                else -> "settings put system accelerometer_rotation 1"
            }
            "dark_mode", "night_mode", "тёмная тема" -> when (value) {
                "on", "enable", "true", "1", "yes" -> "cmd uimode night yes"
                "off", "disable", "false", "0", "no" -> "cmd uimode night no"
                else -> "cmd uimode night auto"
            }
            "battery_saver", "power_save", "энергосбережение" -> when (value) {
                "on", "enable", "true", "1" -> "settings put global low_power 1"
                else -> "settings put global low_power 0"
            }
            "location", "gps", "геолокация" -> when (value) {
                "on", "enable", "true", "1" -> "settings put secure location_mode 3"
                else -> "settings put secure location_mode 0"
            }
            "nfc" -> when (value) {
                "on", "enable", "true", "1" -> "svc nfc enable"
                else -> "svc nfc disable"
            }
            "notifications" -> if (value == "collapse" || value == "close" || value == "off") {
                "cmd statusbar collapse"
            } else {
                "cmd statusbar expand-notifications"
            }
            "quick_settings" -> if (value == "collapse" || value == "close" || value == "off") {
                "cmd statusbar collapse"
            } else {
                "cmd statusbar expand-settings"
            }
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

    private fun handleFlashlightControl(value: String): DiveStepOutcome {
        return runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val rearFlashId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return errorOutcome("Фонарик не найден на устройстве")

            val enable = when (value) {
                "on", "enable", "true", "1" -> true
                "off", "disable", "false", "0" -> false
                else -> !torchEnabledState
            }
            cm.setTorchMode(rearFlashId, enable)
            torchEnabledState = enable
            val label = if (enable) "Фонарик включён" else "Фонарик выключен"
            DiveStepOutcome(
                toolResponse = buildJsonObject {
                    put("ok", true)
                    put("action", label)
                    put("flashlight_on", enable)
                },
                statusLabel = label
            )
        }.getOrElse { err ->
            errorOutcome("Не удалось переключить фонарик: ${err.message ?: err.javaClass.simpleName}")
        }
    }

    private suspend fun handleVolumeControl(setting: String, value: String): DiveStepOutcome {
        return runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val stream = AudioManager.STREAM_MUSIC
            val maxVol = am.getStreamMaxVolume(stream).coerceAtLeast(1)
            val curVol = am.getStreamVolume(stream)
            val step = (maxVol / 7).coerceAtLeast(1)

            val label = when {
                setting == "mute" || value == "mute" || value == "off" || value == "0" -> {
                    am.setStreamVolume(stream, 0, AudioManager.FLAG_SHOW_UI)
                    "Звук выключен"
                }
                value == "unmute" || value == "on" -> {
                    val next = if (curVol == 0) (maxVol / 2).coerceAtLeast(1) else curVol
                    am.setStreamVolume(stream, next, AudioManager.FLAG_SHOW_UI)
                    "Звук включён"
                }
                setting == "volume_up" || value in setOf("up", "higher", "increase", "+") -> {
                    val next = (curVol + step).coerceAtMost(maxVol)
                    am.setStreamVolume(stream, next, AudioManager.FLAG_SHOW_UI)
                    "Громкость ${(next * 100) / maxVol}%"
                }
                setting == "volume_down" || value in setOf("down", "lower", "decrease", "-") -> {
                    val next = (curVol - step).coerceAtLeast(0)
                    am.setStreamVolume(stream, next, AudioManager.FLAG_SHOW_UI)
                    "Громкость ${(next * 100) / maxVol}%"
                }
                value in setOf("max", "full", "100") -> {
                    am.setStreamVolume(stream, maxVol, AudioManager.FLAG_SHOW_UI)
                    "Громкость 100%"
                }
                else -> {
                    val pct = value.replace("%", "").toIntOrNull()?.coerceIn(0, 100)
                    if (pct != null) {
                        val target = ((pct * maxVol) / 100f).toInt().coerceIn(0, maxVol)
                        am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
                        "Громкость $pct%"
                    } else {
                        am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                        "Громкость изменена"
                    }
                }
            }
            val finalVol = am.getStreamVolume(stream)
            DiveStepOutcome(
                toolResponse = buildJsonObject {
                    put("ok", true)
                    put("action", label)
                    put("volume_percent", (finalVol * 100) / maxVol)
                },
                statusLabel = label
            )
        }.getOrElse {
            // Fallback via Shizuku keyevent
            val code = if (setting == "volume_down" || value == "down") 25 else if (setting == "mute") 164 else 24
            val res = shizukuBridge.runShell("input keyevent $code", timeoutSeconds = 4L)
            DiveStepOutcome(
                toolResponse = buildJsonObject {
                    put("ok", res.isSuccess)
                    put("action", "$setting=$value")
                },
                statusLabel = "Громкость"
            )
        }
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
        val a11ySvc = NimbusAccessibilityService.instance
        val nativeOk = a11ySvc?.performGlobalKey(key) == true
        val startMs = System.currentTimeMillis()
        if (!nativeOk) {
            shizukuBridge.runShell("input keyevent $code", timeoutSeconds = 4L)
        }
        if (a11ySvc != null) {
            a11ySvc.awaitUiChange(sinceMs = startMs, timeoutMs = 380L, settleMs = 55L)
        } else {
            delay(260)
        }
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
        val a11ySvc = NimbusAccessibilityService.instance
        val startMs = System.currentTimeMillis()
        AiCursorController.showSwipe(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat())
        val nativeScrollOk = a11ySvc?.scrollNative(dir) == true
        if (!nativeScrollOk) {
            shizukuBridge.runShell("input swipe $x1 $y1 $x2 $y2 210", timeoutSeconds = 5L)
        }
        if (a11ySvc != null) {
            a11ySvc.awaitUiChange(sinceMs = startMs, timeoutMs = 420L, settleMs = 60L)
        } else {
            delay(280)
        }
        return verifiedScreenOutcome("Прокрутка $dir")
    }

    private suspend fun handleTapPoint(args: JsonObject): DiveStepOutcome {
        val nx = args["x"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 1000)
            ?: return errorOutcome("Не указана координата x (0..1000)")
        val ny = args["y"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 1000)
            ?: return errorOutcome("Не указана координата y (0..1000)")
        val longPress = args["long_press"]?.jsonPrimitive?.booleanOrNull == true
        val doubleTap = args["double_tap"]?.jsonPrimitive?.booleanOrNull == true
        val durationMs = (args["duration_ms"]?.jsonPrimitive?.intOrNull ?: 700).coerceIn(300, 2500)

        val (w, h) = shizukuBridge.getScreenResolution() ?: (1080 to 2400)
        var px = ((nx / 1000f) * w).toInt().coerceIn(1, w - 1)
        var py = ((ny / 1000f) * h).toInt().coerceIn(1, h - 1)

        // Magnetic UI-tree snapping: if (px, py) is inside or within ~95px of a real clickable button,
        // snap to its exact center to eliminate VLM coordinate misses.
        val nodes = shizukuBridge.dumpUiNodes(maxItems = 60).ifEmpty { lastNodes }
        if (nodes.isNotEmpty()) lastNodes = nodes
        val snappedNode = findNearestClickableNode(nodes, px, py, w, h)
        if (snappedNode != null) {
            px = snappedNode.centerX.coerceIn(1, w - 1)
            py = snappedNode.centerY.coerceIn(1, h - 1)
        }

        val res = when {
            longPress -> {
                AiCursorController.showHold(px.toFloat(), py.toFloat(), durationMs.toLong())
                shizukuBridge.runShell("input swipe $px $py $px $py $durationMs", timeoutSeconds = 6L)
            }
            doubleTap -> {
                AiCursorController.showTap(px.toFloat(), py.toFloat())
                shizukuBridge.runShell("input tap $px $py && sleep 0.09 && input tap $px $py", timeoutSeconds = 5L)
            }
            else -> {
                AiCursorController.showTap(px.toFloat(), py.toFloat())
                shizukuBridge.runShell("input tap $px $py", timeoutSeconds = 4L)
            }
        }
        delay(260)
        val snapSuffix = snappedNode?.let { " -> ${it.displayTag()}" }.orEmpty()
        val kind = when {
            longPress -> "Удержание ($nx, $ny)$snapSuffix"
            doubleTap -> "Двойной тап ($nx, $ny)$snapSuffix"
            else -> "Нажатие ($nx, $ny)$snapSuffix"
        }
        return verifiedScreenOutcome(kind, shellOk = res.isSuccess)
    }

    private suspend fun handleSwipeGesture(args: JsonObject): DiveStepOutcome {
        val sx = args["start_x"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 1000)
            ?: return errorOutcome("Не указана start_x (0..1000)")
        val sy = args["start_y"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 1000)
            ?: return errorOutcome("Не указана start_y (0..1000)")
        val ex = args["end_x"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 1000)
            ?: return errorOutcome("Не указана end_x (0..1000)")
        val ey = args["end_y"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 1000)
            ?: return errorOutcome("Не указана end_y (0..1000)")
        val durationMs = (args["duration_ms"]?.jsonPrimitive?.intOrNull ?: 280).coerceIn(80, 2500)

        val (w, h) = shizukuBridge.getScreenResolution() ?: (1080 to 2400)
        val x1 = ((sx / 1000f) * w).toInt().coerceIn(1, w - 1)
        val y1 = ((sy / 1000f) * h).toInt().coerceIn(1, h - 1)
        val x2 = ((ex / 1000f) * w).toInt().coerceIn(1, w - 1)
        val y2 = ((ey / 1000f) * h).toInt().coerceIn(1, h - 1)

        AiCursorController.showSwipe(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat())
        val res = shizukuBridge.runShell("input swipe $x1 $y1 $x2 $y2 $durationMs", timeoutSeconds = 6L)
        delay(300)
        return verifiedScreenOutcome("Свайп ($sx,$sy -> $ex,$ey)", shellOk = res.isSuccess)
    }

    private suspend fun handleDragPath(args: JsonObject): DiveStepOutcome {
        val arr = args["points"] as? JsonArray ?: return errorOutcome("Не указан массив points")
        if (arr.size < 2) return errorOutcome("Нужно минимум 2 точки в points")
        val durationMs = (args["duration_ms"]?.jsonPrimitive?.intOrNull ?: 650).coerceIn(200, 3000)
        val (w, h) = shizukuBridge.getScreenResolution() ?: (1080 to 2400)

        val pixelPoints = arr.take(12).mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val nx = obj["x"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 1000) ?: return@mapNotNull null
            val ny = obj["y"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 1000) ?: return@mapNotNull null
            val px = ((nx / 1000f) * w).toInt().coerceIn(1, w - 1)
            val py = ((ny / 1000f) * h).toInt().coerceIn(1, h - 1)
            px to py
        }
        if (pixelPoints.size < 2) return errorOutcome("Некорректные точки в points")

        AiCursorController.showPath(
            pixelPoints.map { (x, y) -> Offset(x.toFloat(), y.toFloat()) },
            durationMs = durationMs.toLong()
        )

        val stepSec = String.format(
            java.util.Locale.US,
            "%.3f",
            (durationMs.toFloat() / (pixelPoints.size - 1).coerceAtLeast(1) / 1000f).coerceIn(0.03f, 0.6f)
        )
        val cmd = buildString {
            val first = pixelPoints.first()
            append("input touchscreen motionevent DOWN ${first.first} ${first.second}")
            for (i in 1 until pixelPoints.size) {
                val pt = pixelPoints[i]
                append(" && sleep $stepSec && input touchscreen motionevent MOVE ${pt.first} ${pt.second}")
            }
            val last = pixelPoints.last()
            append(" && input touchscreen motionevent UP ${last.first} ${last.second}")
        }
        val res = shizukuBridge.runShell(cmd, timeoutSeconds = 8L)
        delay(300)
        return verifiedScreenOutcome("Жест по ${pixelPoints.size} точкам", shellOk = res.isSuccess)
    }

    private suspend fun handleTypeText(args: JsonObject): DiveStepOutcome {
        val text = args["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val submit = args["submit"]?.jsonPrimitive?.booleanOrNull ?: false
        val targetField = args["target_field"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (text.isEmpty()) return errorOutcome("Пустой текст для ввода")

        // Reuse fresh UI tree when available to avoid redundant IPC dump before typing
        val nowMs = System.currentTimeMillis()
        val nodes = if (lastNodes.isNotEmpty() && (nowMs - lastNodesUpdatedMs) <= 1500L) {
            lastNodes
        } else {
            shizukuBridge.dumpUiNodes(maxItems = 50).also {
                lastNodes = it
                lastNodesUpdatedMs = System.currentTimeMillis()
            }
        }
        val editableNodes = nodes.filter { it.editable }
        val fieldNode = if (targetField.isNotEmpty()) {
            findBestTreeMatch(editableNodes, targetField)
                ?: editableNodes.firstOrNull()
                ?: findBestTreeMatch(nodes, targetField)
        } else {
            editableNodes.firstOrNull { it.focused } ?: editableNodes.firstOrNull()
        }
        // Fast native Unicode text input via NimbusAccessibilityService FIRST (focuses & clicks natively)
        val nativeTyped = NimbusAccessibilityService.instance?.setTextNative(text, targetField.ifBlank { null }) == true
        if (!nativeTyped) {
            if (fieldNode != null && !fieldNode.focused) {
                AiCursorController.showTap(fieldNode.centerX.toFloat(), fieldNode.centerY.toFloat())
                shizukuBridge.runShell("input tap ${fieldNode.centerX} ${fieldNode.centerY}", timeoutSeconds = 4L)
                delay(180)
            }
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

        // 0. If mark_id came directly from the live 5 FPS SoM video badges, match only if cached frame is fresh (<= 2200 ms)
        val markCacheFresh = lastNodes.isNotEmpty() && (System.currentTimeMillis() - lastNodesUpdatedMs) <= 2200L
        if (markId != null && markCacheFresh) {
            val cachedNode = lastNodes.firstOrNull { it.markId == markId }
            if (cachedNode != null) {
                if (!confirmed) {
                    val sensitiveHit = detectSensitiveScreen(lastNodes, cachedNode.label.ifEmpty { target })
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
                return executeTapAndVerify(cachedNode, "Live SoM [$markId]")
            }
        }

        var nodes = shizukuBridge.dumpUiNodes(maxItems = 60)
        if (nodes.size < 3) {
            if (GeminiVoiceInteractionService.requestSilentAssistRefresh()) {
                delay(180)
            }
            val assistNodes = AssistContextStore.getFreshClickableNodes()
            if (assistNodes.size > nodes.size) {
                nodes = assistNodes
            }
        }
        lastNodes = nodes
        lastNodesUpdatedMs = System.currentTimeMillis()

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

        val apiKey = apiKeyProvider().trim()
        val ctxSummary = buildDecisionContext()

        // 2. Tier 1: 0 ms UNAMBIGUOUS UI-tree match (if multiple similar buttons exist, let Decision 2 disambiguate!)
        if (target.isNotEmpty()) {
            val (sw, sh) = shizukuBridge.getScreenResolution() ?: (1080 to 2400)
            val directMatch = findUnambiguousTreeMatch(nodes, target, sw, sh)
            if (directMatch != null) {
                return executeTapAndVerify(directMatch, "L1 tree: ${directMatch.label.ifEmpty { directMatch.resourceId }}")
            }
        }

        currentCoroutineContext().ensureActive()
        // 3. Tier 2: Crisp 720px Set-of-Mark + Gemini Decision 2 WITH full conversation & action context
        var shouldTryVisualGrid = nodes.isEmpty()
        var tier2SomBytes: ByteArray? = null
        if (apiKey.isNotEmpty() && nodes.isNotEmpty()) {
            val fg = shizukuBridge.getForegroundActivity()
            val (swRes, shRes) = shizukuBridge.getScreenResolution() ?: (1080 to 2400)
            // Clean unannotated screenshot + structured semantic node table (NO SoM badges drawn)
            tier2SomBytes = shizukuBridge.captureFastScreenJpeg(maxWidth = 720, quality = 72, overlayNodes = emptyList())
            val decision = decisionClient.decideSemanticStep(
                apiKey = apiKey,
                goal = target.ifEmpty { "Tap target element" },
                cleanJpegBytes = tier2SomBytes,
                nodes = nodes.take(55),
                screenWidth = swRes,
                screenHeight = shRes,
                foregroundActivity = fg,
                contextSummary = ctxSummary
            ).getOrNull()

            if (decision != null) {
                if (decision.stepDone) {
                    return DiveStepOutcome(
                        toolResponse = buildJsonObject {
                            put("ok", true)
                            put("step_done", true)
                            put("action", "Decision 2 (${decision.latencyMs} мс): шаг уже выполнен")
                            put("elements", formatCompactNodes(nodes, 30))
                        },
                        statusLabel = "Шаг уже выполнен"
                    )
                }
                when (decision.nextAction) {
                    "tap_mark" -> {
                        val picked = decision.targetMarkId?.let { id -> nodes.firstOrNull { it.markId == id } }
                        if (picked != null && decision.targetMarkConfidence >= 0.45 && decision.nextActionConfidence >= 0.40) {
                            val (sw, sh) = shizukuBridge.getScreenResolution() ?: (1080 to 2400)
                            val screenArea = (sw.toLong() * sh.toLong()).coerceAtLeast(1L)
                            val nodeArea = (picked.x2 - picked.x1).toLong().coerceAtLeast(0L) *
                                (picked.y2 - picked.y1).toLong().coerceAtLeast(0L)
                            val areaRatio = nodeArea.toFloat() / screenArea.toFloat()
                            if (areaRatio >= 0.40f) {
                                shouldTryVisualGrid = true
                            } else {
                                return executeTapAndVerify(
                                    picked,
                                    "Decision 2 (${decision.latencyMs} мс) -> [${picked.markId}]"
                                )
                            }
                        } else {
                            shouldTryVisualGrid = true
                        }
                    }
                    "tap_visual" -> shouldTryVisualGrid = true
                    "scroll_down" -> return handleScroll(buildJsonObject { put("direction", "DOWN") })
                    "scroll_up" -> return handleScroll(buildJsonObject { put("direction", "UP") })
                    "back" -> return handlePressKey(buildJsonObject { put("key", "BACK") })
                    "stuck" -> {
                        return DiveStepOutcome(
                            toolResponse = buildJsonObject {
                                put("ok", false)
                                put("needs_user_confirmation", false)
                                put("drift_warning", "На текущем экране элемент не найден напрямую. Попробуй scroll DOWN/UP, BACK или другое описание элемента.")
                                put("can_abort", false)
                                put("elements", formatCompactNodes(nodes, 30))
                            },
                            statusLabel = "Пробую другой путь"
                        )
                    }
                }
            }
        }

        currentCoroutineContext().ensureActive()
        // 4. Tier 3: 2-stage coarse-to-fine Decision 2 Visual Grid (4x4 -> crop -> 3x3) for icons, games, maps, WebView
        if (shouldTryVisualGrid && apiKey.isNotEmpty() && target.isNotEmpty()) {
            val gridOutcome = executeTwoStageDecisionGridTap(apiKey, target, ctxSummary)
            if (gridOutcome != null) return gridOutcome
        }

        // Fallback: return compact numbered list + SoM frame so Live can inspect if needed
        val somBytes = tier2SomBytes ?: captureSoMWithSelfExclusion(nodes)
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

    private suspend fun handleBatchActions(args: JsonObject): DiveStepOutcome {
        val steps = args["steps"] as? JsonArray ?: return errorOutcome("Не указан массив steps")
        if (steps.isEmpty()) return errorOutcome("Пустой список шагов")
        val summaries = mutableListOf<String>()
        var allOk = true
        for (el in steps.take(8)) {
            currentCoroutineContext().ensureActive()
            val stepObj = el as? JsonObject ?: continue
            val toolName = stepObj["tool"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (toolName.isEmpty() || toolName == "batch_actions" || toolName == "finish_task") continue
            val stepArgs = stepObj["args"] as? JsonObject ?: buildJsonObject {}
            val outcome = executeToolCall(toolName, stepArgs)
            summaries.add("$toolName: ${outcome.statusLabel.ifEmpty { "ok" }}")
            val stepOk = outcome.toolResponse["ok"]?.jsonPrimitive?.booleanOrNull ?: true
            val needsConfirm = outcome.toolResponse["needs_user_confirmation"]?.jsonPrimitive?.booleanOrNull == true
            if (!stepOk || needsConfirm) {
                allOk = false
                if (needsConfirm) return outcome
                break
            }
            delay(if (toolName == "open_app") 380L else 120L)
        }
        return verifiedScreenOutcome(
            actionSummary = "Цепочка (${summaries.size}): ${summaries.joinToString(" -> ").take(120)}",
            shellOk = allOk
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
        val coordSig = "${node.centerX / 24}_${node.centerY / 24}"
        if (coordSig == lastTapCoordSignature) {
            sameTapRepeatCount += 1
        } else {
            lastTapCoordSignature = coordSig
            sameTapRepeatCount = 1
        }
        val a11ySvc = NimbusAccessibilityService.instance
        val startMs = System.currentTimeMillis()
        AiCursorController.showTap(node.centerX.toFloat(), node.centerY.toFloat())
        val nativeClickOk = a11ySvc?.clickNodeAtBounds(node.x1, node.y1, node.x2, node.y2) == true
        val ok = if (nativeClickOk) {
            true
        } else {
            shizukuBridge.runShell("input tap ${node.centerX} ${node.centerY}", timeoutSeconds = 4L).isSuccess
        }
        if (a11ySvc != null) {
            a11ySvc.awaitUiChange(sinceMs = startMs, timeoutMs = 400L, settleMs = 60L)
        } else {
            delay(250)
        }
        return verifiedScreenOutcome(
            actionSummary = if (ok) "Нажато ${node.displayTag()} ($reason)" else "Ошибка нажатия ${node.displayTag()}",
            shellOk = ok
        )
    }

    private suspend fun verifiedScreenOutcome(actionSummary: String, shellOk: Boolean = true): DiveStepOutcome {
        val (fg, nodes) = coroutineScope {
            val fgD = async { shizukuBridge.getForegroundActivity().orEmpty() }
            val nodesD = async { shizukuBridge.dumpUiNodes(maxItems = 45) }
            fgD.await() to nodesD.await()
        }
        lastNodes = nodes
        lastNodesUpdatedMs = System.currentTimeMillis()
        lastNodesFg = fg
        val compact = formatCompactNodes(nodes, 35)
        val currentGoal = runCatching { activeUserGoalProvider().trim() }.getOrDefault("")
        if (currentGoal.isNotEmpty() && currentGoal != lastTrackedGoal) {
            lastTrackedGoal = currentGoal
            consecutiveNoChangeCount = 0
            sameTapRepeatCount = 0
            lastTapCoordSignature = ""
            lastScreenSignature = ""
            recentSteps.clear()
        }
        val fullHash = nodes.joinToString("|") { "${it.label}:${it.resourceId}:${it.checked}:${it.focused}:${it.x1},${it.y1},${it.x2},${it.y2}" }.hashCode()
        val newSig = "$fg|${nodes.size}|$fullHash"
        val screenChanged = lastScreenSignature.isEmpty() || (newSig != lastScreenSignature)
        lastScreenSignature = newSig
        if (screenChanged) {
            consecutiveNoChangeCount = 0
            sameTapRepeatCount = 0
            GeminiVoiceInteractionService.requestSilentAssistRefresh()
        } else {
            consecutiveNoChangeCount += 1
        }
        val canAbort = consecutiveNoChangeCount >= 5
        val driftWarning = when {
            !screenChanged && sameTapRepeatCount >= 2 ->
                "Повторный клик в ту же точку не изменил экран. НЕ повторяй его — попробуй scroll DOWN/UP, BACK или другой элемент."
            consecutiveNoChangeCount >= 5 ->
                "Экран не меняется $consecutiveNoChangeCount шагов подряд. Сообщи пользователю о блокировке или уточни следующий шаг."
            consecutiveNoChangeCount >= 3 ->
                "Экран не меняется $consecutiveNoChangeCount шага подряд. Переключись на другую стратегию (scroll DOWN/UP, BACK или open_app)."
            else -> null
        }
        recordStep("$actionSummary (screen_changed=$screenChanged, fg=${fg.substringAfterLast('/')})")
        val freshFrame = if (screenChanged || driftWarning != null) {
            shizukuBridge.captureFastScreenJpeg(maxWidth = 512, quality = 56, overlayNodes = nodes.take(35))
        } else {
            null
        }
        return DiveStepOutcome(
            toolResponse = buildJsonObject {
                put("ok", shellOk)
                put("action", actionSummary)
                if (currentGoal.isNotEmpty()) put("user_goal", currentGoal.take(140))
                put("foreground_activity", fg)
                put("screen_changed", screenChanged)
                put("fresh_frame_sent", freshFrame != null)
                if (driftWarning != null) {
                    put("drift_warning", driftWarning)
                    put("can_abort", canAbort)
                }
                put("elements", compact)
            },
            somFrameToStream = freshFrame,
            statusLabel = actionSummary
        )
    }

    private suspend fun captureSoMWithSelfExclusion(nodes: List<UiNode>): ByteArray? {
        // Capture directly without hiding the 3D star so the floating badge never flickers
        return shizukuBridge.captureSetOfMarkJpeg(nodes = nodes, maxWidth = 540, quality = 62)
    }

    private fun findNearestClickableNode(
        nodes: List<UiNode>,
        px: Int,
        py: Int,
        screenW: Int,
        screenH: Int
    ): UiNode? {
        val screenArea = (screenW.toLong() * screenH.toLong()).coerceAtLeast(1L)
        val maxSnapDistPx = (maxOf(screenW, screenH) * 0.045f).coerceIn(64f, 115f)

        val candidates = nodes.filter { n ->
            val bw = (n.x2 - n.x1).coerceAtLeast(0)
            val bh = (n.y2 - n.y1).coerceAtLeast(0)
            val area = bw.toLong() * bh.toLong()
            (n.clickable || n.editable) && bw >= 16 && bh >= 16 && area < (screenArea * 35L) / 100L
        }
        if (candidates.isEmpty()) return null

        // 1. Prefer smallest clickable node whose bounding box directly contains (px, py)
        val containing = candidates.filter { px in it.x1..it.x2 && py in it.y1..it.y2 }
        if (containing.isNotEmpty()) {
            return containing.minByOrNull { (it.x2 - it.x1).toLong() * (it.y2 - it.y1).toLong() }
        }

        // 2. Otherwise snap to closest clickable node within maxSnapDistPx of its box edge
        var best: UiNode? = null
        var bestDist = Float.MAX_VALUE
        for (n in candidates) {
            val dx = when {
                px < n.x1 -> (n.x1 - px).toFloat()
                px > n.x2 -> (px - n.x2).toFloat()
                else -> 0f
            }
            val dy = when {
                py < n.y1 -> (n.y1 - py).toFloat()
                py > n.y2 -> (py - n.y2).toFloat()
                else -> 0f
            }
            val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist <= maxSnapDistPx && dist < bestDist) {
                bestDist = dist
                best = n
            }
        }
        return best
    }

    private fun findBestTreeMatch(nodes: List<UiNode>, query: String): UiNode? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null

        val synonymGroups = listOf(
            setOf("поиск", "искать", "найти", "search", "find", "лупа"),
            setOf("назад", "back", "вернуться", "navigate up"),
            setOf("отправить", "send", "послать"),
            setOf("настройки", "settings", "параметры"),
            setOf("закрыть", "close", "крестик", "dismiss"),
            setOf("меню", "menu", "more options", "ещё", "еще"),
            setOf("удалить", "delete", "remove", "корзина"),
            setOf("добавить", "add", "плюс", "создать", "new", "create"),
            setOf("готово", "done", "ок", "ok", "подтвердить", "confirm", "сохранить", "save"),
            setOf("играть", "воспроизвести", "play", "пауза", "pause")
        )
        val expandedQueries = buildSet {
            add(q)
            for (group in synonymGroups) {
                if (group.any { q.contains(it) || it.contains(q) }) {
                    addAll(group)
                }
            }
        }

        // 1. Exact clickable/editable label match
        nodes.firstOrNull { (it.clickable || it.editable) && it.label.equals(q, ignoreCase = true) }?.let { return it }
        // 2. Exact any label match
        nodes.firstOrNull { it.label.equals(q, ignoreCase = true) }?.let { return it }

        // 3. Score candidates by substring / synonym / token match, preferring smaller clickable targets
        var bestNode: UiNode? = null
        var bestScore = 0
        for (n in nodes) {
            val lbl = n.label.lowercase()
            val rid = n.resourceId.lowercase()
            if (lbl.isEmpty() && rid.isEmpty()) continue
            var score = 0
            if (lbl.startsWith(q)) score += 90
            else if (lbl.contains(q)) score += 70
            else if (rid.contains(q)) score += 55
            else if (expandedQueries.any { eq -> lbl == eq }) score += 80
            else if (expandedQueries.any { eq -> lbl.contains(eq) || rid.contains(eq) }) score += 50

            if (score > 0) {
                if (n.clickable || n.editable) score += 25
                // Prefer more specific (smaller) controls over huge wrapper containers
                val area = (n.x2 - n.x1).coerceAtLeast(1).toLong() * (n.y2 - n.y1).coerceAtLeast(1).toLong()
                if (area < 250_000L) score += 10
                if (score > bestScore) {
                    bestScore = score
                    bestNode = n
                }
            }
        }
        return if (bestScore >= 65) bestNode else null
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

    private suspend fun formatCompactNodes(nodes: List<UiNode>, limit: Int): String {
        val (w, h) = shizukuBridge.getScreenResolution() ?: (1080 to 2400)
        return nodes.take(limit).joinToString("; ") { n ->
            val nx = ((n.centerX * 1000) / w.coerceAtLeast(1)).coerceIn(0, 1000)
            val ny = ((n.centerY * 1000) / h.coerceAtLeast(1)).coerceIn(0, 1000)
            "[${n.markId}] ${n.displayTag()}@($nx,$ny)"
        }
    }

    private fun recordStep(entry: String) {
        synchronized(recentSteps) {
            if (recentSteps.size >= 6) recentSteps.removeFirst()
            recentSteps.addLast(entry)
        }
    }

    private fun buildDecisionContext(): String {
        val goal = runCatching { activeUserGoalProvider().trim() }.getOrDefault("")
        val assistCtx = AssistContextStore.buildCompactContext()
        val convo = runCatching { conversationContextProvider().trim() }.getOrDefault("")
        val steps = synchronized(recentSteps) { recentSteps.toList() }
        return buildString {
            if (goal.isNotEmpty()) {
                appendLine("Primary user goal (stay strictly on this goal, never tap unrelated UI): $goal")
            }
            if (assistCtx.isNotEmpty()) {
                appendLine(assistCtx)
            }
            if (convo.isNotEmpty()) {
                appendLine(convo.takeLast(600))
            }
            if (steps.isNotEmpty()) {
                appendLine("Already executed steps:")
                steps.forEachIndexed { idx, s -> appendLine("${idx + 1}. $s") }
            }
        }.trim()
    }

    private fun findUnambiguousTreeMatch(
        nodes: List<UiNode>,
        query: String,
        screenW: Int,
        screenH: Int
    ): UiNode? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        val maxCompactArea = (screenW.toLong() * screenH.toLong() * 28L) / 100L
        val compactInteractive = nodes.filter { n ->
            if (!n.clickable && !n.editable) return@filter false
            val area = (n.x2 - n.x1).coerceAtLeast(1).toLong() * (n.y2 - n.y1).coerceAtLeast(1).toLong()
            area <= maxCompactArea
        }

        // 1. Exact label match on a single compact clickable/editable control (never static TextViews!)
        val exactClickable = compactInteractive.filter { it.label.equals(q, ignoreCase = true) }
        if (exactClickable.size == 1) return exactClickable.first()
        if (exactClickable.size > 1) return null // Ambiguous -> Decision 2 disambiguates visually

        // 2. Single clear match on a compact non-container control (skip aggregated 'A · B' rows -> Decision 2!)
        val partialClickable = if (q.length >= 3) {
            compactInteractive.filter { n ->
                !n.label.contains(" · ") &&
                    (n.label.lowercase().contains(q) || n.resourceId.lowercase().contains(q))
            }
        } else {
            emptyList()
        }
        if (partialClickable.size == 1) return partialClickable.first()
        return null
    }

    private suspend fun executeTwoStageDecisionGridTap(
        apiKey: String,
        target: String,
        contextSummary: String
    ): DiveStepOutcome? {
        val captured = shizukuBridge.captureFastBitmap(maxWidth = 720) ?: return null
        val bmp = captured.first
        val (origW, origH) = captured.second
        try {
            // Stage 1: 4x4 coarse grid (A1..D4)
            val cols1 = 4
            val rows1 = 4
            val labels1 = listOf(
                "A1", "A2", "A3", "A4",
                "B1", "B2", "B3", "B4",
                "C1", "C2", "C3", "C4",
                "D1", "D2", "D3", "D4"
            )
            val fullRect = Rect(0, 0, bmp.width, bmp.height)
            val grid1Jpeg = shizukuBridge.renderGridCropJpeg(bmp, fullRect, cols1, rows1, labels1, maxWidth = 640, quality = 70)
                ?: return null
            val d1 = decisionClient.decideGridCell(
                apiKey = apiKey,
                goal = target,
                contextSummary = contextSummary,
                gridJpegBytes = grid1Jpeg,
                cellLabels = labels1,
                stageDescription = "Stage 1 coarse 4x4 full screen (A1 top-left to D4 bottom-right)"
            ).getOrNull() ?: return null
            val idx1 = d1.cellLabel?.let { labels1.indexOf(it) } ?: -1
            if (idx1 < 0 || d1.confidence < 0.25) return null

            val r1 = idx1 / cols1
            val c1 = idx1 % cols1
            // Expand crop slightly (+15%) so targets near cell borders aren't clipped
            val cellW1 = bmp.width.toFloat() / cols1
            val cellH1 = bmp.height.toFloat() / rows1
            val padX = (cellW1 * 0.15f).toInt()
            val padY = (cellH1 * 0.15f).toInt()
            val cropLeft = (c1 * cellW1 - padX).toInt().coerceIn(0, bmp.width - 4)
            val cropTop = (r1 * cellH1 - padY).toInt().coerceIn(0, bmp.height - 4)
            val cropRight = ((c1 + 1) * cellW1 + padX).toInt().coerceIn(cropLeft + 4, bmp.width)
            val cropBottom = ((r1 + 1) * cellH1 + padY).toInt().coerceIn(cropTop + 4, bmp.height)
            val cropRect = Rect(cropLeft, cropTop, cropRight, cropBottom)

            // Stage 2: 3x3 fine grid (1..9) on zoomed cell
            val cols2 = 3
            val rows2 = 3
            val labels2 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9")
            val grid2Jpeg = shizukuBridge.renderGridCropJpeg(bmp, cropRect, cols2, rows2, labels2, maxWidth = 540, quality = 75)
                ?: return null
            val d2 = decisionClient.decideGridCell(
                apiKey = apiKey,
                goal = target,
                contextSummary = contextSummary,
                gridJpegBytes = grid2Jpeg,
                cellLabels = labels2,
                stageDescription = "Stage 2 zoomed 3x3 fine grid inside cell ${d1.cellLabel}"
            ).getOrNull() ?: return null
            val idx2 = d2.cellLabel?.let { labels2.indexOf(it) } ?: -1
            if (idx2 < 0) return null

            val r2 = idx2 / cols2
            val c2 = idx2 % cols2
            val bmpX = cropRect.left + (c2 + 0.5f) * (cropRect.width().toFloat() / cols2)
            val bmpY = cropRect.top + (r2 + 0.5f) * (cropRect.height().toFloat() / rows2)
            val px = ((bmpX / bmp.width.toFloat()) * origW).toInt().coerceIn(1, origW - 1)
            val py = ((bmpY / bmp.height.toFloat()) * origH).toInt().coerceIn(1, origH - 1)

            AiCursorController.showTap(px.toFloat(), py.toFloat())
            val res = shizukuBridge.runShell("input tap $px $py", timeoutSeconds = 4L)
            delay(260)
            val totalMs = d1.latencyMs + d2.latencyMs
            return verifiedScreenOutcome(
                actionSummary = "Decision Grid (${totalMs} мс, ${d1.cellLabel}->${d2.cellLabel}): $target",
                shellOk = res.isSuccess
            )
        } finally {
            bmp.recycle()
        }
    }

    private fun errorOutcome(msg: String): DiveStepOutcome = DiveStepOutcome(
        toolResponse = buildJsonObject {
            put("ok", false)
            put("error", msg)
        },
        statusLabel = msg
    )
}
