package app.altsquad.gemini.network

import android.content.Context
import android.util.Base64
import app.altsquad.gemini.data.ApiKeyPoolStore
import app.altsquad.gemini.data.ApiProvider
import app.altsquad.gemini.data.LimitsAnalyticsStore
import app.altsquad.gemini.shizuku.UiNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class DiveDecisionResult(
    val stepDone: Boolean,
    val stepDoneProb: Double,
    val nextAction: String,
    val nextActionConfidence: Double,
    val targetMarkId: Int?,
    val targetMarkConfidence: Double,
    val latencyMs: Long
)

data class GridCellDecision(
    val cellLabel: String?,
    val confidence: Double,
    val latencyMs: Long
)

/**
 * Ultra-fast client for Google AI Studio Decisions API (gemini-decision-2).
 * Evaluates Set-of-Mark screenshots + UI nodes in ~120-170 ms with 0 output tokens.
 */
class GeminiDecisionClient(
    private val appContext: Context? = null,
    private val accountIdProvider: () -> String? = { null }
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .connectionPool(ConnectionPool(4, 3, TimeUnit.MINUTES))
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private fun resolveCandidateKeys(fallbackKey: String): List<String> {
        val ctx = appContext
        if (ctx != null) {
            val poolKeys = ApiKeyPoolStore.getOrderedCandidates(ctx, ApiProvider.GEMINI, fallbackKey = fallbackKey)
            if (poolKeys.isNotEmpty()) return poolKeys
        }
        return listOf(fallbackKey.trim()).filter { it.isNotEmpty() }
    }

    suspend fun decideSoMStep(
        apiKey: String,
        goal: String,
        somJpegBytes: ByteArray?,
        nodes: List<UiNode>,
        foregroundActivity: String?,
        contextSummary: String = ""
    ): Result<DiveDecisionResult> = withContext(Dispatchers.IO) {
        val candidateKeys = resolveCandidateKeys(apiKey)
        if (candidateKeys.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API key is empty"))
        }

        val cappedNodes = nodes.take(60)
        val nodesText = buildString {
            if (contextSummary.isNotBlank()) {
                appendLine("Conversation & recent action context:")
                appendLine(contextSummary.trim())
                appendLine()
            }
            appendLine("Current target to tap: $goal")
            if (!foregroundActivity.isNullOrBlank()) {
                appendLine("Foreground activity: $foregroundActivity")
            }
            if (cappedNodes.isNotEmpty()) {
                appendLine("Numbered UI elements on screen:")
                for (n in cappedNodes) {
                    val tag = n.displayTag()
                    appendLine("[${n.markId}] $tag")
                }
            }
        }

        val inputArray = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", nodesText)
            })
            if (somJpegBytes != null && somJpegBytes.isNotEmpty()) {
                val b64 = Base64.encodeToString(somJpegBytes, Base64.NO_WRAP)
                add(buildJsonObject {
                    put("type", "image")
                    put("data", b64)
                    put("mime_type", "image/jpeg")
                    put("resolution", "medium")
                })
            }
        }

        val questionsObj = buildJsonObject {
            put("step_done", buildJsonObject {
                put("type", "noul")
                put("instructions", "Is the user's goal already visibly achieved on this screen without needing another tap?")
            })
            put("next_action", buildJsonObject {
                put("type", "choice")
                put("instructions", "Choose the best single next action to achieve the goal.")
                put("criteria", buildJsonObject {
                    put("tap_mark", "Tap one of the numbered [1]..[N] UI elements visible on the screen.")
                    put("tap_visual", "The target is visually visible on screen (icon, game button, map, video control, custom widget) but NONE of the numbered [1]..[N] marks cover it.")
                    put("scroll_down", "The target element is likely further down; scroll down.")
                    put("scroll_up", "The target element is likely further up; scroll up.")
                    put("back", "Current screen is wrong or a popup blocks the goal; press Back.")
                    put("done", "The goal is already completed on this screen.")
                    put("stuck", "Cannot proceed safely or requires user confirmation (e.g. payment, password, delete).")
                })
            })
            if (cappedNodes.size >= 2) {
                put("target_mark", buildJsonObject {
                    put("type", "choice")
                    put("instructions", "Which numbered mark [1]..[N] should be tapped to advance the goal?")
                    put("criteria", buildJsonObject {
                        for (n in cappedNodes) {
                            put(n.markId.toString(), n.displayTag())
                        }
                    })
                })
            }
        }

        val bodyObj = buildJsonObject {
            put("model", MODEL_ID)
            put("input", inputArray)
            put("questions", questionsObj)
        }

        val payloadStr = bodyObj.toString()
        var lastError: Throwable? = null
        for (candidateKey in candidateKeys) {
            val startMs = System.currentTimeMillis()
            val request = Request.Builder()
                .url(DECISIONS_ENDPOINT)
                .header("x-goog-api-key", candidateKey)
                .header("Content-Type", "application/json")
                .post(payloadStr.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val attempt = runCatching {
                okHttp.newCall(request).execute().use { resp ->
                    val latency = System.currentTimeMillis() - startMs
                    val rawBody = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val statusLabel = when (resp.code) {
                            429 -> "Лимит 429"
                            400, 401, 403 -> "Ошибка ключа"
                            else -> "Ошибка HTTP ${resp.code}"
                        }
                        appContext?.let { ctx ->
                            ApiKeyPoolStore.markKeyFailed(ctx, candidateKey, reason = rawBody.take(120), httpCode = resp.code)
                            LimitsAnalyticsStore.recordAiStudioStatus(ctx, accountIdProvider(), statusLabel)
                        }
                        throw IllegalStateException("Decisions API HTTP ${resp.code}: ${rawBody.take(180)}")
                    }

                    appContext?.let { ctx ->
                        ApiKeyPoolStore.markKeySuccess(ctx, candidateKey)
                        LimitsAnalyticsStore.recordAiStudioDecisionCall(
                            context = ctx,
                            accountId = accountIdProvider(),
                            latencyMs = latency,
                            statusLabel = "Активен"
                        )
                    }

                val root = json.parseToJsonElement(rawBody).jsonObject
                val answers = root["answers"]?.jsonObject ?: root

                val doneObj = answers["step_done"]?.jsonObject
                val doneProb = doneObj?.get("noul")?.jsonPrimitive?.doubleOrNull ?: 0.0

                val actionObj = answers["next_action"]?.jsonObject
                val nextAction = actionObj?.get("choice")?.jsonPrimitive?.contentOrNull ?: "stuck"
                val actionConf = actionObj?.get("confidence")?.jsonPrimitive?.doubleOrNull ?: 0.0

                val markObj = answers["target_mark"]?.jsonObject
                val markChoice = markObj?.get("choice")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    ?: if (cappedNodes.size == 1 && nextAction == "tap_mark") cappedNodes.first().markId else null
                val markConf = markObj?.get("confidence")?.jsonPrimitive?.doubleOrNull
                    ?: if (cappedNodes.size == 1) actionConf else 0.0

                    DiveDecisionResult(
                        stepDone = doneProb >= 0.72 || (nextAction == "done" && actionConf >= 0.60),
                        stepDoneProb = doneProb,
                        nextAction = nextAction,
                        nextActionConfidence = actionConf,
                        targetMarkId = markChoice,
                        targetMarkConfidence = markConf,
                        latencyMs = latency
                    )
                }
            }
            if (attempt.isSuccess) return@withContext attempt
            val err = attempt.exceptionOrNull()
            lastError = err
            if (err !is IllegalStateException) {
                appContext?.let { ctx ->
                    ApiKeyPoolStore.markKeyFailed(ctx, candidateKey, reason = err?.message ?: "network error", httpCode = null)
                }
            }
        }
        Result.failure(lastError ?: IllegalStateException("All Gemini API keys failed"))
    }

    suspend fun decideGridCell(
        apiKey: String,
        goal: String,
        contextSummary: String,
        gridJpegBytes: ByteArray,
        cellLabels: List<String>,
        stageDescription: String
    ): Result<GridCellDecision> = withContext(Dispatchers.IO) {
        val candidateKeys = resolveCandidateKeys(apiKey)
        if (candidateKeys.isEmpty() || gridJpegBytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API key or image is empty"))
        }

        val promptText = buildString {
            if (contextSummary.isNotBlank()) {
                appendLine("Conversation & recent action context:")
                appendLine(contextSummary.trim())
                appendLine()
            }
            appendLine("Target to tap: $goal")
            appendLine("Grid stage: $stageDescription")
            appendLine("Choose the single labeled grid cell whose region contains the center of the target element.")
        }

        val inputArray = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", promptText)
            })
            add(buildJsonObject {
                put("type", "image")
                put("data", Base64.encodeToString(gridJpegBytes, Base64.NO_WRAP))
                put("mime_type", "image/jpeg")
                put("resolution", "medium")
            })
        }

        val questionsObj = buildJsonObject {
            put("grid_cell", buildJsonObject {
                put("type", "choice")
                put("instructions", "Which labeled yellow grid cell contains the center of the target element?")
                put("criteria", buildJsonObject {
                    for (lbl in cellLabels) {
                        put(lbl, "The target element center is inside cell $lbl.")
                    }
                    put("none", "The target element is not visible in this image.")
                })
            })
        }

        val bodyObj = buildJsonObject {
            put("model", MODEL_ID)
            put("input", inputArray)
            put("questions", questionsObj)
        }

        val payloadStr = bodyObj.toString()
        var lastError: Throwable? = null
        for (candidateKey in candidateKeys) {
            val startMs = System.currentTimeMillis()
            val request = Request.Builder()
                .url(DECISIONS_ENDPOINT)
                .header("x-goog-api-key", candidateKey)
                .header("Content-Type", "application/json")
                .post(payloadStr.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val attempt = runCatching {
                okHttp.newCall(request).execute().use { resp ->
                    val latency = System.currentTimeMillis() - startMs
                    val rawBody = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        appContext?.let { ctx ->
                            ApiKeyPoolStore.markKeyFailed(ctx, candidateKey, reason = rawBody.take(120), httpCode = resp.code)
                        }
                        throw IllegalStateException("Decisions Grid HTTP ${resp.code}: ${rawBody.take(160)}")
                    }
                    appContext?.let { ctx ->
                        ApiKeyPoolStore.markKeySuccess(ctx, candidateKey)
                        LimitsAnalyticsStore.recordAiStudioDecisionCall(
                            context = ctx,
                            accountId = accountIdProvider(),
                            latencyMs = latency,
                            statusLabel = "Активен"
                        )
                    }
                    val root = json.parseToJsonElement(rawBody).jsonObject
                    val answers = root["answers"]?.jsonObject ?: root
                    val cellObj = answers["grid_cell"]?.jsonObject
                    val chosen = cellObj?.get("choice")?.jsonPrimitive?.contentOrNull?.takeIf { it != "none" }
                    val conf = cellObj?.get("confidence")?.jsonPrimitive?.doubleOrNull ?: 0.0
                    GridCellDecision(cellLabel = chosen, confidence = conf, latencyMs = latency)
                }
            }
            if (attempt.isSuccess) return@withContext attempt
            val err = attempt.exceptionOrNull()
            lastError = err
            if (err !is IllegalStateException) {
                appContext?.let { ctx ->
                    ApiKeyPoolStore.markKeyFailed(ctx, candidateKey, reason = err?.message ?: "network error", httpCode = null)
                }
            }
        }
        Result.failure(lastError ?: IllegalStateException("All Gemini API keys failed"))
    }

    /**
     * Non-SoM semantic targeting: sends a CLEAN (unannotated) screenshot plus a structured table
     * of UI nodes with normalized [0..1000] bounds, centers, roles, and states.
     */
    suspend fun decideSemanticStep(
        apiKey: String,
        goal: String,
        cleanJpegBytes: ByteArray?,
        nodes: List<UiNode>,
        screenWidth: Int,
        screenHeight: Int,
        foregroundActivity: String?,
        contextSummary: String = ""
    ): Result<DiveDecisionResult> = withContext(Dispatchers.IO) {
        val candidateKeys = resolveCandidateKeys(apiKey)
        if (candidateKeys.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API key is empty"))
        }
        val sw = screenWidth.coerceAtLeast(1)
        val sh = screenHeight.coerceAtLeast(1)
        val cappedNodes = nodes.take(55)

        fun fmtNode(n: UiNode): String {
            val nx1 = ((n.x1 * 1000L) / sw).toInt().coerceIn(0, 1000)
            val ny1 = ((n.y1 * 1000L) / sh).toInt().coerceIn(0, 1000)
            val nx2 = ((n.x2 * 1000L) / sw).toInt().coerceIn(0, 1000)
            val ny2 = ((n.y2 * 1000L) / sh).toInt().coerceIn(0, 1000)
            val cx = (nx1 + nx2) / 2
            val cy = (ny1 + ny2) / 2
            val flags = buildList {
                if (n.clickable) add("click")
                if (n.editable) add("edit")
                if (n.checked) add("checked")
                if (n.focused) add("focus")
            }.joinToString(",")
            val role = n.className.ifBlank { "View" }
            val lbl = n.displayTag()
            return "n${n.markId} | $role | $lbl | [$flags] | b=[$nx1,$ny1,$nx2,$ny2] | c=($cx,$cy)"
        }

        val promptText = buildString {
            if (contextSummary.isNotBlank()) {
                appendLine("Context & recent steps:")
                appendLine(contextSummary.trim())
                appendLine()
            }
            appendLine("GOAL: $goal")
            if (!foregroundActivity.isNullOrBlank()) {
                appendLine("ACTIVITY: $foregroundActivity")
            }
            appendLine("NODES (normalized 0..1000 coords, NO badges drawn on image):")
            for (n in cappedNodes) {
                appendLine(fmtNode(n))
            }
        }

        val inputArray = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", promptText)
            })
            if (cleanJpegBytes != null && cleanJpegBytes.isNotEmpty()) {
                add(buildJsonObject {
                    put("type", "image")
                    put("data", Base64.encodeToString(cleanJpegBytes, Base64.NO_WRAP))
                    put("mime_type", "image/jpeg")
                    put("resolution", "medium")
                })
            }
        }

        val questionsObj = buildJsonObject {
            put("step_done", buildJsonObject {
                put("type", "noul")
                put("instructions", "Is the GOAL already visibly achieved on this clean screen without another tap?")
            })
            put("next_action", buildJsonObject {
                put("type", "choice")
                put("instructions", "Pick the best next action using the clean screenshot + NODES table.")
                put("criteria", buildJsonObject {
                    put("tap_mark", "Tap one of the semantic nodes listed in NODES.")
                    put("tap_visual", "Target is visible on the image (icon, Canvas, WebView, map, game) but not reliably covered by any node in NODES.")
                    put("scroll_down", "Target is likely below the visible viewport.")
                    put("scroll_up", "Target is likely above the visible viewport.")
                    put("back", "Wrong screen or popup blocks the goal; press Back.")
                    put("done", "GOAL is already completed on this screen.")
                    put("stuck", "Blocked or needs user confirmation (payment, password, irreversible delete).")
                })
            })
            if (cappedNodes.size >= 2) {
                put("target_mark", buildJsonObject {
                    put("type", "choice")
                    put("instructions", "Which node id from NODES should be tapped?")
                    put("criteria", buildJsonObject {
                        for (n in cappedNodes) {
                            val nx = (((n.x1 + n.x2) / 2L) * 1000L / sw).toInt().coerceIn(0, 1000)
                            val ny = (((n.y1 + n.y2) / 2L) * 1000L / sh).toInt().coerceIn(0, 1000)
                            put(n.markId.toString(), "${n.className} ${n.displayTag()} @($nx,$ny)")
                        }
                    })
                })
            }
        }

        val payloadStr = buildJsonObject {
            put("model", MODEL_ID)
            put("input", inputArray)
            put("questions", questionsObj)
        }.toString()

        var lastError: Throwable? = null
        for (candidateKey in candidateKeys) {
            val startMs = System.currentTimeMillis()
            val request = Request.Builder()
                .url(DECISIONS_ENDPOINT)
                .header("x-goog-api-key", candidateKey)
                .header("Content-Type", "application/json")
                .post(payloadStr.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            val attempt = runCatching {
                okHttp.newCall(request).execute().use { resp ->
                    val latency = System.currentTimeMillis() - startMs
                    val rawBody = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val statusLabel = when (resp.code) {
                            429 -> "Лимит 429"
                            400, 401, 403 -> "Ошибка ключа"
                            else -> "HTTP ${resp.code}"
                        }
                        appContext?.let { ctx ->
                            ApiKeyPoolStore.markKeyFailed(ctx, candidateKey, reason = statusLabel, httpCode = resp.code)
                        }
                        throw IllegalStateException("Decision API HTTP ${resp.code}: ${rawBody.take(180)}")
                    }
                    appContext?.let { ctx ->
                        ApiKeyPoolStore.markKeySuccess(ctx, candidateKey)
                        LimitsAnalyticsStore.recordAiStudioDecisionCall(
                            context = ctx,
                            accountId = accountIdProvider(),
                            latencyMs = latency,
                            statusLabel = "Активен"
                        )
                    }
                    val root = json.parseToJsonElement(rawBody).jsonObject
                    val answers = root["answers"]?.jsonObject ?: root
                    val stepDoneProb = answers["step_done"]?.jsonObject?.get("noul")?.jsonPrimitive?.doubleOrNull ?: 0.0
                    val nextObj = answers["next_action"]?.jsonObject
                    val nextAction = nextObj?.get("choice")?.jsonPrimitive?.contentOrNull ?: "tap_mark"
                    val actionConf = nextObj?.get("confidence")?.jsonPrimitive?.doubleOrNull ?: 0.0
                    val targetObj = answers["target_mark"]?.jsonObject
                    val targetMarkId = if (cappedNodes.size == 1 && nextAction == "tap_mark") {
                        cappedNodes.first().markId
                    } else {
                        targetObj?.get("choice")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    }
                    val targetConf = if (cappedNodes.size == 1 && nextAction == "tap_mark") {
                        actionConf
                    } else {
                        targetObj?.get("confidence")?.jsonPrimitive?.doubleOrNull ?: 0.0
                    }
                    DiveDecisionResult(
                        stepDone = stepDoneProb >= 0.72 || (nextAction == "done" && actionConf >= 0.60),
                        stepDoneProb = stepDoneProb,
                        nextAction = nextAction,
                        nextActionConfidence = actionConf,
                        targetMarkId = targetMarkId,
                        targetMarkConfidence = targetConf,
                        latencyMs = latency
                    )
                }
            }
            if (attempt.isSuccess) return@withContext attempt
            val err = attempt.exceptionOrNull()
            lastError = err
            if (err !is IllegalStateException) {
                appContext?.let { ctx ->
                    ApiKeyPoolStore.markKeyFailed(ctx, candidateKey, reason = err?.message ?: "network error", httpCode = null)
                }
            }
        }
        Result.failure(lastError ?: IllegalStateException("All Gemini API keys failed"))
    }

    companion object {
        private const val DECISIONS_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/decisions"
        private const val MODEL_ID = "gemini-decision-2"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
