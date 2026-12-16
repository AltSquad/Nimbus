package app.altsquad.gemini.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DebugLogEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val tag: String,
    val method: String,
    val url: String,
    val statusCode: Int? = null,
    val requestSummary: String = "",
    val responseSnippet: String = "",
    val error: String? = null
)

object NetworkDebugLog {

    private const val MAX_ENTRIES = 50
    private const val MAX_SNIPPET_LENGTH = 4096

    private val lock = Any()
    private val buffer = ArrayDeque<DebugLogEntry>(MAX_ENTRIES)
    private val _entries = MutableStateFlow<List<DebugLogEntry>>(emptyList())
    val entries: StateFlow<List<DebugLogEntry>> = _entries.asStateFlow()

    fun log(
        tag: String,
        method: String,
        url: String,
        statusCode: Int? = null,
        requestSummary: String = "",
        responseSnippet: String = "",
        error: String? = null
    ) {
        val clippedSnippet = if (responseSnippet.length > MAX_SNIPPET_LENGTH) {
            responseSnippet.take(MAX_SNIPPET_LENGTH) + "... [truncated]"
        } else {
            responseSnippet
        }
        val entry = DebugLogEntry(
            timestamp = System.currentTimeMillis(),
            tag = tag,
            method = method,
            url = url,
            statusCode = statusCode,
            requestSummary = requestSummary,
            responseSnippet = clippedSnippet,
            error = error
        )
        synchronized(lock) {
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
            _entries.value = buffer.toList().asReversed()
        }
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _entries.value = emptyList()
        }
    }

    fun formatAllForCopy(): String {
        val snapshot = entries.value
        if (snapshot.isEmpty()) return "No network log entries recorded."
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        return buildString {
            for (entry in snapshot) {
                append('[').append(formatter.format(Date(entry.timestamp))).append("] ")
                append('[').append(entry.tag).append("] ")
                append(entry.method).append(' ').append(entry.url)
                if (entry.statusCode != null) {
                    append(" -> HTTP ").append(entry.statusCode)
                }
                append('\n')
                if (entry.requestSummary.isNotBlank()) {
                    append("Request: ").append(entry.requestSummary).append('\n')
                }
                if (entry.responseSnippet.isNotBlank()) {
                    append("Response: ").append(entry.responseSnippet).append('\n')
                }
                if (!entry.error.isNullOrBlank()) {
                    append("Error: ").append(entry.error).append('\n')
                }
                append('\n')
            }
        }.trimEnd()
    }
}
