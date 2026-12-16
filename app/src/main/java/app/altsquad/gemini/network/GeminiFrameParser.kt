package app.altsquad.gemini.network

import app.altsquad.gemini.data.GeneratedImage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.BufferedReader
import java.io.StringReader

internal sealed interface ParsedEnvelope {
    data class WrbFrame(
        val rpcId: String?,
        val payloadJson: String
    ) : ParsedEnvelope

    data class ErrorFrame(
        val code: Int?,
        val message: String
    ) : ParsedEnvelope

    data object EndOfStream : ParsedEnvelope
}

internal class FrameReaderState {
    var strippedPrefix: Boolean = false
}

internal object GeminiFrameParser {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val CARD_CONTENT_REGEX = Regex("^https?://googleusercontent\\.com/card_content/\\d+")
    private val PLACEHOLDER_URL_REGEX = Regex("https?://googleusercontent\\.com/(?:\\w+/)+\\d+\\n*")
    private const val XSSI_PREFIX = ")]}'"
    private const val MAX_MULTILINE_BUFFER_CHARS = 2 * 1024 * 1024

    /**
     * Reads the next Google `rt=c` JSON array frame from [reader] line-by-line.
     * Avoids fixed-char reads against byte/codepoint length prefixes that misalign on Cyrillic/UTF-8.
     * Returns null when EOF is reached.
     */
    fun readNextFrame(
        reader: BufferedReader,
        state: FrameReaderState,
        onRawLine: ((String) -> Unit)? = null
    ): JsonArray? {
        val multilineBuffer = StringBuilder()

        while (true) {
            val line = reader.readLine() ?: return null
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            if (!state.strippedPrefix && trimmed == XSSI_PREFIX) {
                state.strippedPrefix = true
                continue
            }
            state.strippedPrefix = true

            if (multilineBuffer.isEmpty()) {
                // Skip pure numeric length-prefix lines (e.g. "284", "1412")
                if (trimmed.all { it.isDigit() }) {
                    continue
                }

                onRawLine?.invoke(trimmed)

                if (trimmed.startsWith("[")) {
                    val parsed = parseFrameArray(trimmed)
                    if (parsed != null) return parsed

                    // Rare case: frame split across multiple lines
                    multilineBuffer.append(trimmed)
                }
            } else {
                multilineBuffer.append('\n').append(trimmed)
                val candidate = multilineBuffer.toString()
                val parsed = parseFrameArray(candidate)
                if (parsed != null) {
                    multilineBuffer.setLength(0)
                    return parsed
                }
                if (multilineBuffer.length > MAX_MULTILINE_BUFFER_CHARS) {
                    multilineBuffer.setLength(0)
                }
            }
        }
    }

    suspend fun readFramesSuspending(
        reader: BufferedReader,
        onRawLine: ((String) -> Unit)? = null,
        onFrame: suspend (JsonArray) -> Boolean
    ) {
        val state = FrameReaderState()
        while (true) {
            val frame = readNextFrame(reader, state, onRawLine) ?: break
            if (!onFrame(frame)) break
        }
    }

    fun parseAllEnvelopes(rawBody: String): List<ParsedEnvelope> {
        val result = mutableListOf<ParsedEnvelope>()
        val state = FrameReaderState()
        BufferedReader(StringReader(rawBody)).use { reader ->
            while (true) {
                val frameArray = readNextFrame(reader, state) ?: break
                val envelopes = extractEnvelopes(frameArray)
                result.addAll(envelopes)
                if (envelopes.any { it is ParsedEnvelope.EndOfStream }) break
            }
        }
        return result
    }

    fun extractEnvelopes(frameArray: JsonArray): List<ParsedEnvelope> {
        val envelopes = mutableListOf<ParsedEnvelope>()
        for (element in frameArray) {
            val part = element as? JsonArray ?: continue
            val type = part.strAt(0) ?: continue
            when (type) {
                "wrb.fr" -> {
                    val rpcId = part.strAt(1)
                    val payloadStr = part.strAt(2)
                    if (!payloadStr.isNullOrEmpty()) {
                        envelopes.add(ParsedEnvelope.WrbFrame(rpcId = rpcId, payloadJson = payloadStr))
                    } else {
                        val errorContainer = part.getOrNull(5)
                        val errorCode = extractWrbErrorCode(part)
                        if (errorCode != null) {
                            envelopes.add(
                                ParsedEnvelope.ErrorFrame(
                                    code = errorCode,
                                    message = errorMessageForCode(errorCode)
                                )
                            )
                        } else if (errorContainer != null && errorContainer !is JsonNull) {
                            envelopes.add(
                                ParsedEnvelope.ErrorFrame(
                                    code = null,
                                    message = "Сервер Gemini отклонил запрос: ${errorContainer.toString().take(160)}"
                                )
                            )
                        }
                    }
                }
                "er" -> {
                    val code = part.arrAt(5)
                        ?.arrAt(2)
                        ?.arrAt(0)
                        ?.arrAt(1)
                        ?.intAt(0)
                        ?: part.intAt(5)
                        ?: findFirstInt(part.getOrNull(5))
                    envelopes.add(
                        ParsedEnvelope.ErrorFrame(
                            code = code,
                            message = errorMessageForCode(code)
                        )
                    )
                }
                "e" -> {
                    envelopes.add(ParsedEnvelope.EndOfStream)
                }
            }
        }
        return envelopes
    }

    fun parseStreamPayload(payloadJson: String): StreamChunk? {
        val payload = runCatching { json.parseToJsonElement(payloadJson) as? JsonArray }.getOrNull()
            ?: return null

        val meta = payload.arrAt(1)
        val cid = meta?.strAt(0)?.takeIf { it.isNotBlank() }
        val rid = meta?.strAt(1)?.takeIf { it.isNotBlank() }
        val contextToken = payload.strAt(25)?.takeIf { it.isNotBlank() }

        val candidates = payload.arrAt(4)
        val firstCandidate = candidates?.arrAt(0)
        val parsedCandidate = firstCandidate?.let { parseCandidate(it) }

        if (parsedCandidate == null && cid == null && rid == null && contextToken == null) {
            return null
        }

        return StreamChunk(
            text = parsedCandidate?.text.orEmpty(),
            thoughts = parsedCandidate?.thoughts,
            cid = cid,
            rid = rid,
            rcid = parsedCandidate?.rcid,
            contextToken = contextToken,
            generatedImages = parsedCandidate?.generatedImages.orEmpty(),
            isComplete = parsedCandidate?.isComplete == true
        )
    }

    fun parseCandidate(candidate: JsonArray): ParsedCandidate {
        val rcid = candidate.strAt(0)?.takeIf { it.isNotBlank() }

        var rawText = candidate.arrAt(1)?.strAt(0).orEmpty()
        if (CARD_CONTENT_REGEX.containsMatchIn(rawText)) {
            val fallback = candidate.arrAt(22)?.strAt(0)
            if (!fallback.isNullOrEmpty()) {
                rawText = fallback
            }
        }
        val cleanedText = PLACEHOLDER_URL_REGEX.replace(rawText, "")

        val thoughts = candidate.arrAt(37)?.arrAt(0)?.strAt(0)?.takeIf { it.isNotBlank() }
        val isComplete = candidate.arrAt(8)?.intAt(0) == 2

        val images = extractImages(candidate.getOrNull(12))

        return ParsedCandidate(
            rcid = rcid,
            text = cleanedText,
            thoughts = thoughts,
            generatedImages = images,
            isComplete = isComplete
        )
    }

    fun extractImages(richContent: JsonElement?): List<GeneratedImage> {
        if (richContent == null || richContent is JsonNull) return emptyList()

        val images = mutableListOf<GeneratedImage>()
        val seenUrls = linkedSetOf<String>()

        // Web images: sparse field 1 (array index 1 or JSPB sparse object key "2")
        val webField = sparseField(richContent, arrayIndex = 1, objectKey = "2")
        parseWebImages(webField, images, seenUrls)

        // Generated images: sparse field 7 (array index 7 or JSPB sparse object key "8")
        val generatedField = sparseField(richContent, arrayIndex = 7, objectKey = "8")
        parseGeneratedImages(generatedField, images, seenUrls)

        return images
    }

    private fun parseWebImages(
        field: JsonElement?,
        out: MutableList<GeneratedImage>,
        seenUrls: MutableSet<String>
    ) {
        val list = field as? JsonArray ?: return
        for (entryEl in list) {
            val entry = entryEl as? JsonArray ?: continue
            val inner = entry.arrAt(0)
            val url = inner?.strAt(0) ?: entry.strAt(0) ?: continue
            if (!isValidImageUrl(url) || !seenUrls.add(url)) continue
            val title = entry.arrAt(7)?.strAt(0)
                ?: entry.strAt(1)
                ?: ""
            val alt = inner?.strAt(4)
                ?: entry.strAt(2)
                ?: title
            out.add(GeneratedImage(url = url, title = title, alt = alt))
        }
    }

    private fun parseGeneratedImages(
        field: JsonElement?,
        out: MutableList<GeneratedImage>,
        seenUrls: MutableSet<String>
    ) {
        val root = field as? JsonArray ?: return
        val items = root.arrAt(0) ?: root
        for (entryEl in items) {
            val entry = entryEl as? JsonArray ?: continue
            val node0 = entry.arrAt(0)
            val url = node0?.arrAt(3)?.strAt(3)
                ?: node0?.arrAt(3)?.strAt(0)
                ?: entry.arrAt(3)?.strAt(3)
                ?: findFirstImageUrl(entry)
                ?: continue
            if (!isValidImageUrl(url) || !seenUrls.add(url)) continue

            val alt = node0?.strAt(6)
                ?: entry.arrAt(3)?.strAt(5)
                ?: entry.strAt(1)
                ?: ""
            val title = entry.arrAt(3)?.strAt(5)
                ?: node0?.arrAt(3)?.strAt(6)
                ?: alt
            out.add(GeneratedImage(url = url, title = title, alt = alt))
        }
    }

    private fun findFirstImageUrl(element: JsonElement): String? {
        return when (element) {
            is JsonPrimitive -> element.contentOrNull?.takeIf { isValidImageUrl(it) }
            is JsonArray -> {
                for (child in element) {
                    val found = findFirstImageUrl(child)
                    if (found != null) return found
                }
                null
            }
            is JsonObject -> {
                for (child in element.values) {
                    val found = findFirstImageUrl(child)
                    if (found != null) return found
                }
                null
            }
        }
    }

    private fun findFirstInt(element: JsonElement?): Int? {
        return when (element) {
            is JsonPrimitive -> element.intOrNull
            is JsonArray -> {
                for (child in element) {
                    val found = findFirstInt(child)
                    if (found != null) return found
                }
                null
            }
            is JsonObject -> {
                for (child in element.values) {
                    val found = findFirstInt(child)
                    if (found != null) return found
                }
                null
            }
            else -> null
        }
    }

    private fun isValidImageUrl(url: String): Boolean {
        return url.startsWith("https://") || url.startsWith("http://")
    }

    private fun sparseField(container: JsonElement, arrayIndex: Int, objectKey: String): JsonElement? {
        return when (container) {
            is JsonArray -> container.getOrNull(arrayIndex)
            is JsonObject -> container[objectKey]
            else -> null
        }
    }

    private fun extractWrbErrorCode(part: JsonArray): Int? {
        val errorContainer = part.arrAt(5) ?: return part.intAt(5)
        return errorContainer.arrAt(2)?.arrAt(0)?.arrAt(1)?.intAt(0)
            ?: errorContainer.intAt(0)
            ?: findFirstInt(errorContainer)
    }

    private fun parseFrameArray(raw: String): JsonArray? {
        return runCatching {
            json.parseToJsonElement(raw) as? JsonArray
        }.getOrNull()
    }

    fun errorMessageForCode(code: Int?): String {
        return when (code) {
            1037 -> "Превышен лимит запросов для выбранной модели. Попробуйте позже или переключите модель."
            1050 -> "Ошибка при формировании ответа модели. Повторите запрос."
            1052 -> "Выбранная модель недоступна для текущего аккаунта."
            1060 -> "Доступ к Gemini ограничен для этого аккаунта или региона."
            1013, 1016 -> "Некорректные параметры запроса."
            16, 401, 403 -> "Сессия истекла или недействительна. Выполните вход заново."
            null -> "Неизвестная ошибка API Gemini."
            else -> "Ошибка API Gemini (код $code). Попробуйте повторить запрос."
        }
    }
}

internal fun JsonArray.arrAt(index: Int): JsonArray? {
    if (index < 0 || index >= size) return null
    return this[index] as? JsonArray
}

internal fun JsonArray.strAt(index: Int): String? {
    if (index < 0 || index >= size) return null
    val el = this[index]
    if (el is JsonNull) return null
    return (el as? JsonPrimitive)?.contentOrNull
}

internal fun JsonArray.intAt(index: Int): Int? {
    if (index < 0 || index >= size) return null
    val el = this[index]
    if (el is JsonNull) return null
    return (el as? JsonPrimitive)?.intOrNull
}

internal fun JsonArray.longAt(index: Int): Long? {
    if (index < 0 || index >= size) return null
    val el = this[index]
    if (el is JsonNull) return null
    return (el as? JsonPrimitive)?.longOrNull
}

internal fun JsonArray.flagAt(index: Int): Boolean? {
    if (index < 0 || index >= size) return null
    val prim = this[index] as? JsonPrimitive ?: return null
    if (prim is JsonNull) return null
    prim.booleanOrNull?.let { return it }
    prim.intOrNull?.let { return it != 0 }
    return null
}

internal fun JsonArray.timestampMsAt(index: Int): Long? {
    val pair = arrAt(index) ?: return null
    val seconds = pair.longAt(0) ?: return null
    val nanos = pair.longAt(1) ?: 0L
    if (seconds <= 0L) return null
    return seconds * 1000L + nanos / 1_000_000L
}
