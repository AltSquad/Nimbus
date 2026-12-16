package app.altsquad.gemini.network

import app.altsquad.gemini.data.CanvasArtifact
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
    private val IMMERSIVE_CHIP_REGEX = Regex(
        "https?://googleusercontent\\.com/immersive_entry_chip/\\d+\\n*",
        RegexOption.IGNORE_CASE
    )
    private val IMAGE_TAG_REGEX = Regex(
        "<Image\\b[^>]*?/?>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val IMMERSIVE_TAG_REGEX = Regex(
        "<Immersive\\b[^>]*?/?>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val EXCESS_NEWLINES_REGEX = Regex("\\n{3,}")
    private val CODE_FENCE_REGEX = Regex(
        "```([a-zA-Z0-9_+\\-#.]*)\\s*\\n([\\s\\S]*?)\\n```"
    )
    private val LEADING_CODE_FENCE_REGEX = Regex("^```[a-zA-Z0-9_+\\-#.]*\\s*\\r?\\n")
    private val TRAILING_CODE_FENCE_REGEX = Regex("\\r?\\n```\\s*$")
    private val HTML_TITLE_REGEX = Regex(
        "<title>(.*?)</title>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val MARKDOWN_HEADING_REGEX = Regex("(?m)^#{1,3}\\s+\\S+")
    private val LH3_SQUARE_CROP_REGEX = Regex(
        "=(?:w\\d+-h\\d+|s\\d+)(?:-[a-zA-Z0-9]+)*-c(?:-[a-zA-Z0-9]+)*$"
    )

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
        val asyncStatusNode = payload.arrAt(6)?.arrAt(12)?.arrAt(4)
        val isAsyncTaskRunning = asyncStatusNode?.intAt(0) == 4
        val asyncCid = asyncStatusNode?.strAt(1)?.takeIf { it.isNotBlank() }

        val cid = meta?.strAt(0)?.takeIf { it.isNotBlank() } ?: asyncCid
        val rid = meta?.strAt(1)?.takeIf { it.isNotBlank() }
        val contextToken = payload.strAt(25)?.takeIf { it.isNotBlank() }
        val controlToken = payload.arrAt(20)?.strAt(0)?.takeIf { it.isNotBlank() }

        val candidates = payload.arrAt(4)
        val firstCandidate = candidates?.arrAt(0)
        val parsedCandidate = firstCandidate?.let { parseCandidate(it) }

        if (parsedCandidate == null &&
            cid == null &&
            rid == null &&
            contextToken == null &&
            controlToken == null &&
            !isAsyncTaskRunning
        ) {
            return null
        }

        return StreamChunk(
            text = parsedCandidate?.text.orEmpty(),
            thoughts = parsedCandidate?.thoughts,
            cid = cid,
            rid = rid,
            rcid = parsedCandidate?.rcid,
            contextToken = contextToken,
            controlToken = controlToken,
            isAsyncTaskRunning = isAsyncTaskRunning,
            generatedImages = parsedCandidate?.generatedImages.orEmpty(),
            canvasArtifact = parsedCandidate?.canvasArtifact,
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

        val cleanedText = cleanMessageText(rawText)
        val thoughts = candidate.arrAt(37)?.arrAt(0)?.strAt(0)?.takeIf { it.isNotBlank() }
        val isComplete = candidate.arrAt(8)?.intAt(0) == 2

        val richContent = candidate.getOrNull(12)
        val images = extractImages(richContent)
        val canvasArtifact = extractCanvasArtifact(
            richContent = richContent,
            candidate = candidate,
            rawText = rawText,
            cleanedText = cleanedText,
            thoughts = thoughts
        )

        return ParsedCandidate(
            rcid = rcid,
            text = cleanedText,
            thoughts = thoughts,
            generatedImages = images,
            canvasArtifact = canvasArtifact,
            isComplete = isComplete
        )
    }

    private fun cleanMessageText(rawText: String): String {
        if (rawText.isEmpty()) return ""
        var text = IMAGE_TAG_REGEX.replace(rawText, "")
        text = IMMERSIVE_TAG_REGEX.replace(text, "")
        text = IMMERSIVE_CHIP_REGEX.replace(text, "")
        text = PLACEHOLDER_URL_REGEX.replace(text, "")
        text = EXCESS_NEWLINES_REGEX.replace(text, "\n\n")
        return text.trim()
    }

    fun extractImages(richContent: JsonElement?): List<GeneratedImage> {
        if (richContent == null || richContent is JsonNull) return emptyList()

        val images = mutableListOf<GeneratedImage>()
        val seenKeys = linkedSetOf<String>()

        // Web images: sparse field 1 (array index 1 or JSPB sparse object key "2")
        val webField = sparseField(richContent, arrayIndex = 1, objectKey = "2")
        parseWebImages(webField, images, seenKeys)

        // Generated images: sparse field 7 (array index 7 or JSPB sparse object key "8")
        val generatedField = sparseField(richContent, arrayIndex = 7, objectKey = "8")
        parseGeneratedImages(generatedField, images, seenKeys)

        // Recursive fallback scan over candidate[12] only when structured fields found no images
        if (images.isEmpty()) {
            collectGoogleUserContentImages(richContent, images, seenKeys)
        }

        return images
    }

    private fun parseWebImages(
        field: JsonElement?,
        out: MutableList<GeneratedImage>,
        seenKeys: MutableSet<String>
    ) {
        val list = field as? JsonArray ?: return
        for (entryEl in list) {
            val entry = entryEl as? JsonArray ?: continue
            val inner = entry.arrAt(0)
            val rawUrl = inner?.strAt(0) ?: entry.strAt(0) ?: continue
            val url = normalizeImageUrl(rawUrl)
            if (!isDownloadableImageUrl(url)) continue
            val dedupKey = imageDeduplicationKey(url)
            if (!seenKeys.add(dedupKey)) continue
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
        seenKeys: MutableSet<String>
    ) {
        val root = field as? JsonArray ?: return
        val items = root.arrAt(0) ?: root
        for (entryEl in items) {
            val entry = entryEl as? JsonArray ?: continue
            val node0 = entry.arrAt(0)
            val candidateUrls = listOfNotNull(
                node0?.arrAt(3)?.strAt(3),
                node0?.arrAt(3)?.strAt(0),
                entry.arrAt(3)?.strAt(3),
                findFirstGoogleImageUrl(entry),
                findFirstImageUrl(entry)
            ).map { normalizeImageUrl(it) }
            val url = candidateUrls.firstOrNull { isGoogleUserContentImageUrl(it) }
                ?: candidateUrls.firstOrNull { isDownloadableImageUrl(it) }
                ?: continue
            val dedupKey = imageDeduplicationKey(url)
            if (!seenKeys.add(dedupKey)) continue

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

    private fun collectGoogleUserContentImages(
        element: JsonElement,
        out: MutableList<GeneratedImage>,
        seenKeys: MutableSet<String>
    ) {
        when (element) {
            is JsonPrimitive -> {
                val rawUrl = element.contentOrNull ?: return
                val url = normalizeImageUrl(rawUrl)
                if (isGoogleUserContentImageUrl(url) && seenKeys.add(imageDeduplicationKey(url))) {
                    out.add(GeneratedImage(url = url, title = "", alt = ""))
                }
            }
            is JsonArray -> {
                for (child in element) {
                    collectGoogleUserContentImages(child, out, seenKeys)
                }
            }
            is JsonObject -> {
                for (child in element.values) {
                    collectGoogleUserContentImages(child, out, seenKeys)
                }
            }
        }
    }

    private fun extractCanvasArtifact(
        richContent: JsonElement?,
        candidate: JsonArray?,
        rawText: String,
        cleanedText: String,
        thoughts: String?
    ): CanvasArtifact? {
        val hasImmersiveHint = IMMERSIVE_TAG_REGEX.containsMatchIn(rawText) ||
            IMMERSIVE_CHIP_REGEX.containsMatchIn(rawText)

        val excludedTexts = buildSet {
            if (!hasImmersiveHint) {
                rawText.trim().takeIf { it.isNotEmpty() }?.let(::add)
                cleanedText.trim().takeIf { it.isNotEmpty() }?.let(::add)
            }
            thoughts?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        }

        if (richContent != null && richContent !is JsonNull) {
            findImmersiveArtifactInJson(
                element = richContent,
                excludedTexts = excludedTexts,
                allowMarkdownDocument = true
            )?.let { return it }
        }

        if (candidate != null) {
            val candidate23 = candidate.getOrNull(23)
            if (candidate23 != null && candidate23 !is JsonNull) {
                findImmersiveArtifactInJson(
                    element = candidate23,
                    excludedTexts = excludedTexts,
                    allowMarkdownDocument = true
                )?.let { return it }
            }

            for (index in candidate.indices) {
                if (index == 0 || index == 1 || index == 12 || index == 22 || index == 23 || index == 37) {
                    continue
                }
                val slot = candidate.getOrNull(index) ?: continue
                if (slot is JsonNull) continue
                findImmersiveArtifactInJson(
                    element = slot,
                    excludedTexts = excludedTexts,
                    allowMarkdownDocument = hasImmersiveHint
                )?.let { return it }
            }
        }

        var bestBlock: Pair<String, String>? = null
        for (match in CODE_FENCE_REGEX.findAll(cleanedText)) {
            val lang = match.groupValues.getOrNull(1)?.trim().orEmpty()
            val code = match.groupValues.getOrNull(2)?.trim().orEmpty()
            val minLen = if (hasImmersiveHint) 80 else 200
            if (code.length > minLen) {
                val isWebOrRichCode = lang.equals("html", ignoreCase = true) ||
                    lang.equals("htm", ignoreCase = true) ||
                    lang.equals("svg", ignoreCase = true) ||
                    lang.equals("css", ignoreCase = true) ||
                    lang.equals("js", ignoreCase = true) ||
                    lang.equals("javascript", ignoreCase = true) ||
                    lang.equals("tsx", ignoreCase = true) ||
                    lang.equals("jsx", ignoreCase = true) ||
                    code.contains("<!doctype", ignoreCase = true) ||
                    code.contains("<html", ignoreCase = true) ||
                    code.contains("<svg", ignoreCase = true)

                if (hasImmersiveHint || isWebOrRichCode) {
                    if (bestBlock == null || code.length > bestBlock.second.length) {
                        bestBlock = lang to code
                    }
                }
            }
        }

        if (bestBlock != null) {
            val (rawLang, code) = bestBlock
            val cleanCode = stripOuterCodeFences(code)
            val normalizedLang = normalizeLanguage(rawLang, cleanCode)
            val title = inferCanvasTitle(cleanCode, normalizedLang)
            return CanvasArtifact(
                title = title,
                language = normalizedLang,
                content = cleanCode
            )
        }

        return null
    }

    private fun findImmersiveArtifactInJson(
        element: JsonElement,
        excludedTexts: Set<String>,
        allowMarkdownDocument: Boolean
    ): CanvasArtifact? {
        when (element) {
            is JsonArray -> {
                val arrayHasImmersiveHint = allowMarkdownDocument || hasImmersiveNodeMarker(element)
                var bestCode: String? = null
                var candidateTitle: String? = null
                var candidateLang: String? = null

                for (child in element) {
                    val str = (child as? JsonPrimitive)?.contentOrNull ?: continue
                    val trimmed = str.trim()
                    if (trimmed.isEmpty() || trimmed in excludedTexts) continue

                    if (looksLikeCanvasPayload(trimmed, allowMarkdownDocument = arrayHasImmersiveHint)) {
                        if (bestCode == null || trimmed.length > bestCode.length) {
                            bestCode = trimmed
                        }
                    } else if (candidateLang == null && isKnownLanguageTag(trimmed)) {
                        candidateLang = normalizeMimeOrLanguageTag(trimmed)
                    } else if (candidateTitle == null && looksLikeArtifactTitle(trimmed)) {
                        candidateTitle = trimmed
                    }
                }

                if (bestCode != null) {
                    val fenceLang = if (candidateLang == null) {
                        LEADING_CODE_FENCE_REGEX.find(bestCode.trim())?.value
                            ?.removePrefix("```")
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                    } else {
                        null
                    }
                    val cleanCode = stripOuterCodeFences(bestCode)
                    val lang = normalizeLanguage(candidateLang ?: fenceLang.orEmpty(), cleanCode)
                    val title = candidateTitle ?: inferCanvasTitle(cleanCode, lang)
                    return CanvasArtifact(
                        title = title,
                        language = lang,
                        content = cleanCode
                    )
                }

                for (child in element) {
                    val nested = findImmersiveArtifactInJson(
                        element = child,
                        excludedTexts = excludedTexts,
                        allowMarkdownDocument = arrayHasImmersiveHint
                    )
                    if (nested != null) return nested
                }
            }
            is JsonObject -> {
                val objectHasImmersiveHint = allowMarkdownDocument ||
                    element.keys.any { key ->
                        val lowerKey = key.lowercase()
                        lowerKey.contains("immersive") ||
                            lowerKey.contains("canvas") ||
                            lowerKey.contains("artifact") ||
                            lowerKey.contains("document")
                    }
                for (child in element.values) {
                    val nested = findImmersiveArtifactInJson(
                        element = child,
                        excludedTexts = excludedTexts,
                        allowMarkdownDocument = objectHasImmersiveHint
                    )
                    if (nested != null) return nested
                }
            }
            else -> Unit
        }
        return null
    }

    fun stripOuterCodeFences(raw: String): String {
        var text = raw.trim()
        if (!text.startsWith("```")) return text
        val strippedStart = LEADING_CODE_FENCE_REGEX.replaceFirst(text, "")
        text = if (strippedStart != text) {
            strippedStart
        } else {
            text.removePrefix("```").trimStart()
        }
        val strippedEnd = TRAILING_CODE_FENCE_REGEX.replaceFirst(text, "")
        text = if (strippedEnd != text) {
            strippedEnd
        } else if (text.endsWith("```")) {
            text.removeSuffix("```").trimEnd()
        } else {
            text
        }
        return text.trim()
    }

    private fun hasImmersiveNodeMarker(array: JsonArray): Boolean {
        for (child in array) {
            val str = (child as? JsonPrimitive)?.contentOrNull?.trim() ?: continue
            val lower = str.lowercase()
            if (isKnownLanguageTag(lower) || lower.contains("immersive_entry_chip")) {
                return true
            }
        }
        return false
    }

    private fun normalizeMimeOrLanguageTag(raw: String): String {
        return when (raw.trim().lowercase()) {
            "text/html" -> "html"
            "text/markdown" -> "markdown"
            "text/css" -> "css"
            "text/javascript", "application/javascript" -> "javascript"
            "image/svg+xml" -> "svg"
            "text/x-python" -> "python"
            else -> raw.trim().lowercase()
        }
    }

    private fun looksLikeCanvasPayload(
        text: String,
        allowMarkdownDocument: Boolean = false
    ): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 100) return false
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return false

        if (trimmed.contains("<svg", ignoreCase = true) &&
            trimmed.contains("</svg>", ignoreCase = true)
        ) {
            return true
        }

        if (trimmed.length >= 120 && (
                trimmed.contains("<!doctype", ignoreCase = true) ||
                    trimmed.contains("<html", ignoreCase = true) ||
                    (trimmed.contains("<div", ignoreCase = true) && trimmed.contains("</div>", ignoreCase = true)) ||
                    (trimmed.contains("<style", ignoreCase = true) && trimmed.contains("</style>", ignoreCase = true)) ||
                    (trimmed.contains("<script", ignoreCase = true) && trimmed.contains("</script>", ignoreCase = true))
                )
        ) {
            return true
        }

        val lineCount = trimmed.count { it == '\n' } + 1

        val hasReactMarkers = trimmed.contains("export default") ||
            trimmed.contains("import React") ||
            trimmed.contains("function App")
        if (trimmed.length >= 120 && lineCount >= 5 && hasReactMarkers) {
            return true
        }

        val hasCssMarkers = trimmed.contains('{') &&
            trimmed.contains('}') &&
            (trimmed.contains("@media") ||
                trimmed.contains(":root") ||
                trimmed.contains("display:") ||
                trimmed.contains("background:") ||
                trimmed.contains("background-color:") ||
                trimmed.contains("font-family:") ||
                trimmed.contains("margin:") ||
                trimmed.contains("padding:"))
        if (trimmed.length >= 150 && lineCount >= 6 && hasCssMarkers) {
            return true
        }

        val hasCodeMarkers = trimmed.contains("function ") ||
            trimmed.contains("const ") ||
            trimmed.contains("let ") ||
            trimmed.contains("class ") ||
            trimmed.contains("import ") ||
            trimmed.contains("def ") ||
            trimmed.contains("if __name__") ||
            trimmed.contains("fun ")
        if (trimmed.length >= 150 && lineCount >= 6 && hasCodeMarkers) {
            return true
        }

        if (allowMarkdownDocument &&
            trimmed.length >= 250 &&
            lineCount >= 5 &&
            MARKDOWN_HEADING_REGEX.containsMatchIn(trimmed)
        ) {
            return true
        }

        return false
    }

    private fun isKnownLanguageTag(raw: String): Boolean {
        val lower = raw.trim().lowercase()
        return lower in setOf(
            "html", "htm", "svg", "css", "js", "javascript", "ts", "typescript",
            "jsx", "tsx", "python", "py", "kotlin", "kt", "java", "json", "xml",
            "markdown", "md", "sql", "bash", "sh", "cpp", "c", "rust", "go",
            "text/html", "text/markdown", "text/css", "text/javascript",
            "application/javascript", "image/svg+xml", "text/x-python"
        )
    }

    private fun looksLikeArtifactTitle(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.length !in 3..100) return false
        if (trimmed.contains('\n')) return false
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return false
        if (trimmed.startsWith("rc_") || trimmed.startsWith("c_") || trimmed.startsWith("r_")) return false
        if (trimmed.all { it.isLetterOrDigit() || it == '_' || it == '-' } && !trimmed.contains(' ') && trimmed.length > 24) {
            return false
        }
        return true
    }

    private fun normalizeLanguage(rawLang: String, content: String): String {
        val lower = normalizeMimeOrLanguageTag(rawLang)
        if (lower.isNotEmpty()) {
            return when (lower) {
                "htm" -> "html"
                "js" -> "javascript"
                "ts" -> "typescript"
                "py" -> "python"
                "kt" -> "kotlin"
                "md" -> "markdown"
                else -> lower
            }
        }
        val trimmed = content.trim()
        return when {
            trimmed.contains("<!doctype", ignoreCase = true) ||
                trimmed.contains("<html", ignoreCase = true) ||
                (trimmed.contains("<div", ignoreCase = true) && trimmed.contains("</div>", ignoreCase = true)) ||
                (trimmed.contains("<style", ignoreCase = true) && trimmed.contains("</style>", ignoreCase = true)) ||
                (trimmed.contains("<script", ignoreCase = true) && trimmed.contains("</script>", ignoreCase = true)) -> "html"
            trimmed.contains("<svg", ignoreCase = true) &&
                trimmed.contains("</svg>", ignoreCase = true) -> "svg"
            trimmed.contains("import React") ||
                trimmed.contains("function App") ||
                (trimmed.contains("export default") && trimmed.contains("return (")) -> {
                if (trimmed.contains(": React.") || trimmed.contains("interface ")) "tsx" else "jsx"
            }
            trimmed.contains("def ") || trimmed.contains("if __name__") -> "python"
            trimmed.contains("function ") || trimmed.contains("const ") || trimmed.contains("let ") -> "javascript"
            trimmed.contains('{') && trimmed.contains('}') &&
                (trimmed.contains("@media") || trimmed.contains(":root") || trimmed.contains("display:")) -> "css"
            MARKDOWN_HEADING_REGEX.containsMatchIn(trimmed) -> "markdown"
            else -> "html"
        }
    }

    private fun inferCanvasTitle(content: String, language: String): String {
        val htmlTitle = HTML_TITLE_REGEX.find(content)?.groupValues?.getOrNull(1)?.trim()
        if (!htmlTitle.isNullOrBlank()) {
            return htmlTitle.take(80)
        }
        if (language == "markdown") {
            val mdHeading = content.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("# ") || it.startsWith("## ") }
                ?.trimStart('#')
                ?.trim()
            if (!mdHeading.isNullOrBlank()) {
                return mdHeading.take(80)
            }
        }
        return when (language) {
            "html" -> "Веб-страница Canvas"
            "svg" -> "Векторная графика SVG"
            "javascript", "typescript", "jsx", "tsx" -> "Скрипт Canvas"
            "css" -> "Стили CSS"
            "markdown" -> "Документ Canvas"
            else -> "Фрагмент кода (${language.uppercase()})"
        }
    }

    private fun findFirstGoogleImageUrl(element: JsonElement): String? {
        return when (element) {
            is JsonPrimitive -> element.contentOrNull?.takeIf { isGoogleUserContentImageUrl(it) }
            is JsonArray -> {
                for (child in element) {
                    val found = findFirstGoogleImageUrl(child)
                    if (found != null) return found
                }
                null
            }
            is JsonObject -> {
                for (child in element.values) {
                    val found = findFirstGoogleImageUrl(child)
                    if (found != null) return found
                }
                null
            }
        }
    }

    private fun findFirstImageUrl(element: JsonElement): String? {
        return when (element) {
            is JsonPrimitive -> element.contentOrNull?.takeIf { isDownloadableImageUrl(it) }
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

    private fun normalizeImageUrl(raw: String): String {
        val cleaned = raw.trim()
            .replace("\\u003d", "=", ignoreCase = true)
            .replace("\\u0026", "&", ignoreCase = true)
            .replace("\\u002f", "/", ignoreCase = true)
            .replace("\\/", "/")
            .replace("&amp;", "&")

        val lower = cleaned.lowercase()
        if ((lower.startsWith("https://lh3.googleusercontent.com/") ||
                lower.startsWith("http://lh3.googleusercontent.com/")) &&
            !cleaned.contains('?')
        ) {
            val lastSlash = cleaned.lastIndexOf('/')
            val eqIndex = if (lastSlash != -1) cleaned.indexOf('=', startIndex = lastSlash) else -1
            if (eqIndex != -1) {
                val params = cleaned.substring(eqIndex)
                if (LH3_SQUARE_CROP_REGEX.containsMatchIn(params)) {
                    return cleaned.substring(0, eqIndex) + "=s2048"
                }
            }
        }
        return cleaned
    }

    private fun imageDeduplicationKey(url: String): String {
        val normalized = normalizeImageUrl(url)
        val withoutQuery = normalized.substringBefore('?')
        val lastSlash = withoutQuery.lastIndexOf('/')
        val basePath = if (lastSlash != -1) {
            val eqAfterSlash = withoutQuery.indexOf('=', startIndex = lastSlash)
            if (eqAfterSlash != -1) withoutQuery.substring(0, eqAfterSlash) else withoutQuery
        } else {
            withoutQuery
        }
        return basePath
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("lh3.")
    }

    private fun isPlaceholderUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("/image_generation_content/") ||
            lower.contains("/card_content/") ||
            lower.contains("/immersive_entry_chip/") ||
            lower.startsWith("image_generation_content/") ||
            lower.startsWith("card_content/")
    }

    private fun isDownloadableImageUrl(url: String): Boolean {
        val normalized = normalizeImageUrl(url)
        if (!normalized.startsWith("https://") && !normalized.startsWith("http://")) return false
        if (isPlaceholderUrl(normalized)) return false
        val lower = normalized.lowercase()
        if (lower.contains("googleusercontent.com/")) {
            return isGoogleUserContentImageUrl(normalized)
        }
        return true
    }

    private fun isGoogleUserContentImageUrl(url: String): Boolean {
        val normalized = normalizeImageUrl(url)
        if (!normalized.startsWith("https://") && !normalized.startsWith("http://")) return false
        if (isPlaceholderUrl(normalized)) return false
        val lower = normalized.lowercase()
        return lower.startsWith("https://lh3.googleusercontent.com/") ||
            lower.startsWith("http://lh3.googleusercontent.com/") ||
            lower.contains("googleusercontent.com/gg-dl/") ||
            lower.contains("googleusercontent.com/rd-gg-dl/")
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
