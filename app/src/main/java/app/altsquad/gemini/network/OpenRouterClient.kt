package app.altsquad.gemini.network

import android.content.Context
import app.altsquad.gemini.data.ApiKeyPoolStore
import app.altsquad.gemini.data.ApiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * OpenAI-compatible OpenRouter client with automatic multi-key failover via ApiKeyPoolStore.
 */
object OpenRouterClient {
    private const val ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun chatCompletionWithFailover(
        context: Context,
        prompt: String,
        history: List<Pair<String, String>> = emptyList(),
        modelOverride: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val state = ApiKeyPoolStore.load(context)
        val candidates = ApiKeyPoolStore.getOrderedCandidates(context, ApiProvider.OPENROUTER)
        if (candidates.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Нет добавленных ключей OpenRouter"))
        }
        val model = modelOverride?.trim()?.takeIf { it.isNotEmpty() } ?: state.openRouterModel

        val bodyJson = buildJsonObject {
            put("model", model)
            put("messages", buildJsonArray {
                for ((role, text) in history.takeLast(10)) {
                    if (text.isBlank()) continue
                    add(buildJsonObject {
                        put("role", role)
                        put("content", text.take(4000))
                    })
                }
                add(buildJsonObject {
                    put("role", "user")
                    put("content", prompt)
                })
            })
        }.toString()

        var lastError: Throwable = IllegalStateException("Все ключи OpenRouter не ответили")
        for (apiKey in candidates) {
            val req = Request.Builder()
                .url(ENDPOINT)
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .header("HTTP-Referer", "https://github.com/AltSquad/Nimbus")
                .header("X-Title", "Nimbus Android")
                .post(bodyJson.toRequestBody(JSON_MEDIA))
                .build()

            val attempt = runCatching {
                okHttp.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        ApiKeyPoolStore.markKeyFailed(context, apiKey, "HTTP ${resp.code}", resp.code)
                        throw IllegalStateException("OpenRouter HTTP ${resp.code}: ${raw.take(160)}")
                    }
                    val root = json.parseToJsonElement(raw).jsonObject
                    val content = root["choices"]?.jsonArray
                        ?.firstOrNull()?.jsonObject
                        ?.get("message")?.jsonObject
                        ?.get("content")?.jsonPrimitive?.contentOrNull
                        ?.trim()
                        .orEmpty()
                    if (content.isEmpty()) {
                        ApiKeyPoolStore.markKeyFailed(context, apiKey, "Пустой ответ")
                        throw IllegalStateException("OpenRouter вернул пустой ответ")
                    }
                    ApiKeyPoolStore.markKeySuccess(context, apiKey)
                    content
                }
            }
            if (attempt.isSuccess) return@withContext attempt
            val err = attempt.exceptionOrNull()
            if (err != null) {
                lastError = err
                if (err !is IllegalStateException) {
                    ApiKeyPoolStore.markKeyFailed(context, apiKey, err.message ?: "Ошибка сети")
                }
            }
        }
        Result.failure(lastError)
    }
}
