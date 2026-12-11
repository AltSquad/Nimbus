package space.moltenstar.nimbus.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class NimbusClient {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Required for long-lived WebSockets
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun baseUrl(raw: String): String = raw.trim().trimEnd('/')

    private fun Request.Builder.withAuth(token: String): Request.Builder {
        if (token.isNotBlank()) {
            header("Authorization", "Bearer ${token.trim()}")
        }
        return this
    }

    suspend fun health(serverUrl: String, token: String): Result<HealthResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl(serverUrl)}/api/health")
                    .withAuth(token)
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    json.decodeFromString<HealthResponse>(resp.body?.string().orEmpty())
                }
            }
        }

    suspend fun providers(serverUrl: String, token: String): Result<List<ProviderInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl(serverUrl)}/api/providers")
                    .withAuth(token)
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    json.decodeFromString<List<ProviderInfo>>(resp.body?.string().orEmpty())
                }
            }
        }

    suspend fun setProviderKey(
        serverUrl: String,
        token: String,
        provider: String,
        apiKey: String,
        baseUrl: String? = null,
        setDefault: Boolean = false,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("provider", provider)
                put("api_key", apiKey.trim())
                if (!baseUrl.isNullOrBlank()) {
                    put("base_url", baseUrl.trim())
                }
                put("set_default", setDefault)
            }
            val req = Request.Builder()
                .url("${baseUrl(serverUrl)}/api/providers/key")
                .withAuth(token)
                .post(json.encodeToString(payload).toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error(resp.body?.string()?.ifBlank { "HTTP ${resp.code}" } ?: "HTTP ${resp.code}")
                }
            }
        }
    }

    suspend fun sessions(serverUrl: String, token: String): Result<List<SessionDto>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl(serverUrl)}/api/sessions")
                    .withAuth(token)
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    json.decodeFromString<List<SessionDto>>(resp.body?.string().orEmpty())
                }
            }
        }

    suspend fun createSession(
        serverUrl: String,
        token: String,
        provider: String? = null,
        model: String? = null,
        approvalMode: String? = null,
    ): Result<SessionDto> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                provider?.let { put("provider", it) }
                model?.let { put("model", it) }
                approvalMode?.let { put("approval_mode", it) }
            }
            val req = Request.Builder()
                .url("${baseUrl(serverUrl)}/api/sessions")
                .withAuth(token)
                .post(json.encodeToString(payload).toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()}")
                json.decodeFromString<SessionDto>(resp.body?.string().orEmpty())
            }
        }
    }

    suspend fun updateSessionConfig(
        serverUrl: String,
        token: String,
        sessionId: String,
        provider: String? = null,
        model: String? = null,
        approvalMode: String? = null,
    ): Result<SessionDto> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                provider?.let { put("provider", it) }
                model?.let { put("model", it) }
                approvalMode?.let { put("approval_mode", it) }
            }
            val req = Request.Builder()
                .url("${baseUrl(serverUrl)}/api/sessions/$sessionId/config")
                .withAuth(token)
                .post(json.encodeToString(payload).toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                json.decodeFromString<SessionDto>(resp.body?.string().orEmpty())
            }
        }
    }

    suspend fun undo(serverUrl: String, token: String, sessionId: String): Result<UndoResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl(serverUrl)}/api/sessions/$sessionId/undo")
                    .withAuth(token)
                    .post("{}".toRequestBody(jsonMedia))
                    .build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error(body.ifBlank { "HTTP ${resp.code}" })
                    json.decodeFromString<UndoResponse>(body)
                }
            }
        }

    suspend fun files(serverUrl: String, token: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl(serverUrl)}/api/files")
                    .withAuth(token)
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    json.decodeFromString<List<String>>(resp.body?.string().orEmpty())
                }
            }
        }

    suspend fun gitDiff(serverUrl: String, token: String): Result<GitDiffResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl(serverUrl)}/api/git/diff")
                    .withAuth(token)
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    json.decodeFromString<GitDiffResponse>(resp.body?.string().orEmpty())
                }
            }
        }

    fun connectSessionWs(
        serverUrl: String,
        token: String,
        sessionId: String,
        onOpen: () -> Unit,
        onEvent: (AgentEventDto) -> Unit,
        onClosed: (String?) -> Unit,
    ): WebSocket {
        val base = baseUrl(serverUrl)
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
        val query = if (token.isNotBlank()) {
            "?token=${URLEncoder.encode(token.trim(), "UTF-8")}"
        } else ""
        val req = Request.Builder()
            .url("$base/ws/sessions/$sessionId$query")
            .withAuth(token)
            .build()

        return http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onOpen()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    json.decodeFromString<AgentEventDto>(text)
                }.onSuccess(onEvent)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                onClosed(reason.ifBlank { null })
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onClosed(t.message ?: "Connection lost")
            }
        })
    }

    fun sendPrompt(ws: WebSocket, text: String) {
        val payload = buildJsonObject {
            put("type", "prompt")
            put("text", text)
        }
        ws.send(json.encodeToString(payload))
    }

    fun sendApproval(ws: WebSocket, toolCallId: String, approved: Boolean) {
        val payload = buildJsonObject {
            put("type", "approve")
            put("tool_call_id", toolCallId)
            put("approved", approved)
        }
        ws.send(json.encodeToString(payload))
    }
}
