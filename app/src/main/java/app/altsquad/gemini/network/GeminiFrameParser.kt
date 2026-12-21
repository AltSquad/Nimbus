package app.altsquad.gemini.network

import app.altsquad.gemini.data.CanvasArtifact
import app.altsquad.gemini.data.ElicitationGroup
import app.altsquad.gemini.data.ElicitationOption
import app.altsquad.gemini.data.GeneratedImage
import app.altsquad.gemini.data.GeneratedVideo
import app.altsquad.gemini.data.TaskStep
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
    private val GENERATED_MEDIA_PLACEHOLDER_REGEX = Regex(
        "https?://googleusercontent\\.com/(?:generated_video_content|image_generation_content|music_generation_content)/[^\\s)]*\\n*",
        RegexOption.IGNORE_CASE
    )
    private val IMMERSIVE_CHIP_REGEX = Regex(
        "https?://googleusercontent\\.com/(?:action_card_content|immersive_entry_chip)/[^\\s)]*\\n*",
        RegexOption.IGNORE_CASE
    )
    private val STANDALONE_UUID_LINE_REGEX = Regex(
        "(?m)^[0-9a-fA-F]{4,8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}[ \\t]*\\r?\\n?"
    )
    private val IMAGE_TAG_REGEX = Regex(
        "<Image\\b[^>]*?(?:/>|>\\s*</Image>|>)",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val IMMERSIVE_TAG_REGEX = Regex(
        "<Immersive\\b[^>]*?/?>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val CITE_TAG_REGEX = Regex(
        "[ \\t]*\\[\\s*cite(?:_start|_end|\\s*:\\s*[^\\]]+)\\s*]",
        RegexOption.IGNORE_CASE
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
    private val MARKDOWN_HEADING_REGEX = Regex("(?m)^#{1,6}\\s+\\S+")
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
        val progressNode = payload.arrAt(6)
        val asyncStatusNode = progressNode?.arrAt(12)?.arrAt(4)
        val isVideoGenProgress = progressNode?.arrAt(1)?.strAt(0).equals("video_generation", ignoreCase = true)
        val isAsyncTaskRunning = asyncStatusNode?.intAt(0) == 4 || isVideoGenProgress
        val asyncCid = asyncStatusNode?.strAt(1)?.takeIf { it.isNotBlank() }
        val streamTaskStatus = extractStreamTaskStatus(progressNode)

        val cid = meta?.strAt(0)?.takeIf { it.isNotBlank() } ?: asyncCid
        val rid = meta?.strAt(1)?.takeIf { it.isNotBlank() }
        val contextToken = payload.strAt(25)?.takeIf { it.isNotBlank() }
        val controlToken = payload.arrAt(20)?.strAt(0)?.takeIf { it.isNotBlank() }

        val candidates = payload.arrAt(4)
        val firstCandidate = candidates?.arrAt(0)
        val parsedCandidate = firstCandidate?.let { parseCandidate(it, parentCid = cid) }

        if (parsedCandidate == null &&
            cid == null &&
            rid == null &&
            contextToken == null &&
            controlToken == null &&
            !isAsyncTaskRunning &&
            streamTaskStatus == null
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
            generatedVideos = parsedCandidate?.generatedVideos.orEmpty(),
            canvasArtifact = parsedCandidate?.canvasArtifact,
            taskStatus = streamTaskStatus ?: parsedCandidate?.taskStatus,
            taskSteps = parsedCandidate?.taskSteps.orEmpty(),
            browserUrl = parsedCandidate?.browserUrl,
            browserScreenshotUrl = parsedCandidate?.browserScreenshotUrl,
            approvalCommand = parsedCandidate?.approvalCommand,
            elicitationGroup = parsedCandidate?.elicitationGroup,
            isComplete = parsedCandidate?.isComplete == true
        )
    }

    fun parseCandidate(candidate: JsonArray, parentCid: String? = null, extraTurnContext: JsonElement? = null): ParsedCandidate {
        val rcid = candidate.strAt(0)?.takeIf { it.isNotBlank() }

        var rawText = candidate.arrAt(1)?.strAt(0).orEmpty()
        if (CARD_CONTENT_REGEX.containsMatchIn(rawText)) {
            val fallback = candidate.arrAt(22)?.strAt(0)
            if (!fallback.isNullOrEmpty()) {
                rawText = fallback
            }
        }

        val cleanedText = cleanMessageText(rawText)
        val thoughts = extractThoughts(candidate.arrAt(37))
        val isComplete = candidate.arrAt(8)?.intAt(0) == 2

        val richContent = candidate.getOrNull(12)
        val browserScreenshotUrl = extractBrowserScreenshotUrl(richContent)
        val images = extractImages(richContent).filterNot { img ->
            browserScreenshotUrl != null &&
                img.url.substringBefore('?').substringBefore('=') ==
                browserScreenshotUrl.substringBefore('?').substringBefore('=')
        }
        val videos = extractVideos(richContent)
        val taskExtraction = extractTaskStepsAndBrowser(candidate, richContent, cleanedText, parentCid, extraTurnContext)
        var resolvedText = cleanedText
        if (resolvedText.length < 120) {
            val docReport = extractCandidateDocumentMarkdown(candidate)
            if (!docReport.isNullOrBlank() && docReport.length > resolvedText.length) {
                resolvedText = if (resolvedText.isBlank()) docReport else "$resolvedText\n\n$docReport"
            }
        }
        val (textWithoutElicitations, elicitationGroup) = extractElicitationGroup(resolvedText)
        resolvedText = textWithoutElicitations

        val approvalCommand = extractApprovalCommand(candidate, richContent, resolvedText)
        if (approvalCommand != null) {
            resolvedText = resolvedText
                .replace(Regex("[0-9a-fA-F]{7,8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"), "")
                .replace(Regex("terminal_[a-zA-Z0-9_]+"), "")
                .replace(EXCESS_NEWLINES_REGEX, "\n\n")
                .trim()
        }

        val hasImmersiveMarker = IMMERSIVE_TAG_REGEX.containsMatchIn(rawText) ||
            IMMERSIVE_CHIP_REGEX.containsMatchIn(rawText)
        val rawCanvasArtifact = if (approvalCommand != null || ((videos.isNotEmpty() || images.isNotEmpty()) && !hasImmersiveMarker)) {
            null
        } else {
            extractCanvasArtifact(
                richContent = richContent,
                candidate = candidate,
                extraTurnContext = extraTurnContext,
                rawText = rawText,
                cleanedText = resolvedText,
                thoughts = thoughts
            )
        }
        val scriptLangs = setOf("python", "py", "bash", "sh", "shell", "zsh")
        val isExecutedScriptArtifact = rawCanvasArtifact != null &&
            !hasImmersiveMarker &&
            rawCanvasArtifact.language.lowercase() in scriptLangs

        val mergedTaskSteps = if (isExecutedScriptArtifact && rawCanvasArtifact != null) {
            val scriptDetail = rawCanvasArtifact.content.trim()
            val alreadyInTasks = taskExtraction.steps.any { step ->
                val d = step.details.orEmpty().trim()
                d == scriptDetail ||
                    (scriptDetail.length >= 32 && d.contains(scriptDetail.take(48)))
            }
            if (alreadyInTasks) {
                taskExtraction.steps
            } else {
                taskExtraction.steps + TaskStep(
                    title = rawCanvasArtifact.title.ifBlank { "Скрипт ${rawCanvasArtifact.language.uppercase()}" },
                    status = "Скрипт",
                    details = scriptDetail
                )
            }
        } else {
            taskExtraction.steps
        }

        val canvasArtifact = if (isExecutedScriptArtifact) {
            null
        } else {
            rawCanvasArtifact?.takeUnless { art ->
                val lowLang = art.language.lowercase()
                val trimmedContent = art.content.trim()
                val looksLikeShellOrToolLog = !hasImmersiveMarker && (
                    trimmedContent.startsWith("set -e") ||
                        trimmedContent.startsWith("#!/") ||
                        trimmedContent.contains("git push ") ||
                        trimmedContent.contains("curl -s") ||
                        trimmedContent.contains("python3 - <<") ||
                        (taskExtraction.steps.isNotEmpty() && lowLang in setOf("txt", "text", "plaintext", "md", "markdown"))
                    )
                art.title.startsWith("terminal_", ignoreCase = true) ||
                    looksLikeShellOrToolLog ||
                    trimmedContent.matches(Regex("^[0-9a-fA-F]{7,8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"))
            }
        }

        val audioCovers = videos.filter { it.isAudio }.mapNotNull { it.coverUrl }.toSet()
        val filteredImages = if (audioCovers.isEmpty()) {
            images
        } else {
            images.filterNot { img -> audioCovers.any { cov -> img.url.startsWith(cov.substringBefore('=')) } }
        }
        return ParsedCandidate(
            rcid = rcid,
            text = resolvedText,
            thoughts = thoughts,
            generatedImages = filteredImages,
            generatedVideos = videos,
            canvasArtifact = canvasArtifact,
            taskStatus = taskExtraction.status,
            taskSteps = mergedTaskSteps,
            browserUrl = taskExtraction.browserUrl,
            browserScreenshotUrl = browserScreenshotUrl,
            approvalCommand = approvalCommand,
            elicitationGroup = elicitationGroup,
            isComplete = isComplete
        )
    }


    private fun extractThoughts(slot37: JsonArray?): String? {
        if (slot37 == null || slot37.isEmpty()) return null
        val parts = mutableListOf<String>()
        val seen = linkedSetOf<String>()
        fun collect(el: JsonElement, depth: Int) {
            if (depth > 5) return
            when (el) {
                is JsonPrimitive -> {
                    val str = el.contentOrNull?.trim()
                    if (!str.isNullOrBlank() && str.length >= 2 && !str.startsWith("http") && seen.add(str)) {
                        parts.add(str)
                    }
                }
                is JsonArray -> {
                    for (child in el) collect(child, depth + 1)
                }
                else -> Unit
            }
        }
        collect(slot37, 0)
        if (parts.isEmpty()) return null
        return parts.joinToString("\n\n")
            .replace(EXCESS_NEWLINES_REGEX, "\n\n")
            .trim()
            .takeIf { it.isNotBlank() }
    }

    private fun extractVideos(richContent: JsonElement?): List<GeneratedVideo> {
        if (richContent == null || richContent is JsonNull) return emptyList()
        val found = mutableListOf<GeneratedVideo>()
        val seenUrls = linkedSetOf<String>()

        fun addVideo(
            url: String?,
            mimeType: String? = null,
            fileName: String? = null,
            durationSeconds: Int? = null,
            width: Int? = null,
            height: Int? = null,
            coverUrl: String? = null
        ) {
            val clean = url?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return
            if (!seenUrls.add(clean)) return
            found.add(
                GeneratedVideo(
                    url = clean,
                    mimeType = mimeType?.takeIf { it.isNotBlank() } ?: "video/mp4",
                    fileName = fileName?.takeIf { it.isNotBlank() } ?: "video.mp4",
                    durationSeconds = durationSeconds,
                    width = width,
                    height = height,
                    coverUrl = coverUrl?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                )
            )
        }

        // Official Veo video payload: candidate[12] sparse key "60" -> [0][0][0][0]
        // [2] = fileName, [7][0] = previewThumbnailUrl, [7][1] = downloadUrl, [11] = mimeType, [17] = [[seconds], width, height]
        val card60 = sparseField(richContent, arrayIndex = 59, objectKey = "60")
        val videoRoot = (card60 as? JsonArray)?.arrAt(0)?.arrAt(0)?.arrAt(0)
        if (videoRoot != null) {
            for (itemEl in videoRoot) {
                val item = itemEl as? JsonArray ?: continue
                val fileName = item.strAt(2)
                val media7 = item.arrAt(7)
                val previewUrl = media7?.strAt(0)
                val downloadUrl = media7?.strAt(1) ?: previewUrl
                val coverUrl = previewUrl?.takeIf { it != downloadUrl }
                val mime = item.strAt(11)
                val meta17 = item.arrAt(17)
                val duration = meta17?.arrAt(0)?.intAt(0) ?: meta17?.intAt(0)
                val width = meta17?.intAt(1)
                val height = meta17?.intAt(2)
                if (!downloadUrl.isNullOrBlank()) {
                    addVideo(
                        url = downloadUrl,
                        mimeType = mime,
                        fileName = fileName,
                        durationSeconds = duration,
                        width = width,
                        height = height,
                        coverUrl = coverUrl
                    )
                }
            }
        }

        fun titleFromUrl(rawUrl: String): Pair<String, String?> {
            val fname = Regex("[?&]filename=([^&]+)", RegexOption.IGNORE_CASE)
                .find(rawUrl)?.groupValues?.getOrNull(1)
                ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "music.mp3"
            val nice = fname.substringBeforeLast('.')
                .replace('_', ' ')
                .replace('-', ' ')
                .trim()
                .split(Regex("\\s+"))
                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                .takeIf { it.isNotBlank() }
            return fname to nice
        }

        var detectedCoverUrl: String? = null
        var detectedMp3Url: String? = null
        var detectedM140Url: String? = null
        fun scanMusicAssets(el: JsonElement, depth: Int) {
            if (depth > 16) return
            when (el) {
                is JsonPrimitive -> {
                    val s = el.contentOrNull?.trim().orEmpty()
                    if (!s.startsWith("https://")) return
                    if (s.contains("usercontent.google.com/download", ignoreCase = true) &&
                        (s.contains(".mp3", ignoreCase = true) || s.contains("audio", ignoreCase = true))
                    ) {
                        if (detectedMp3Url == null) detectedMp3Url = s
                    } else if (s.contains("lh3.googleusercontent.com/gg/", ignoreCase = true)) {
                        if (s.contains("=m140", ignoreCase = true)) {
                            if (detectedM140Url == null) detectedM140Url = s
                        } else if (detectedCoverUrl == null) {
                            detectedCoverUrl = s
                        }
                    }
                }
                is JsonArray -> el.forEach { scanMusicAssets(it, depth + 1) }
                is JsonObject -> el.values.forEach { scanMusicAssets(it, depth + 1) }
            }
        }
        scanMusicAssets(richContent, 0)

        val card87 = sparseField(richContent, arrayIndex = 86, objectKey = "87") as? JsonArray
        val musicUrl = card87?.arrAt(0)?.strAt(1)?.takeIf { it.isNotBlank() }
            ?: detectedMp3Url
            ?: card87?.arrAt(1)?.strAt(1)?.takeIf { it.isNotBlank() }
            ?: detectedM140Url
        if (!musicUrl.isNullOrBlank()) {
            val (fname, niceTitle) = titleFromUrl(musicUrl)
            if (seenUrls.add(musicUrl)) {
                found.add(
                    GeneratedVideo(
                        url = musicUrl,
                        mimeType = if (musicUrl.contains(".mp4", ignoreCase = true)) "video/mp4" else "audio/mpeg",
                        fileName = fname,
                        coverUrl = detectedCoverUrl,
                        title = niceTitle
                    )
                )
            }
        }

        if (found.isEmpty()) {
            fun scanElement(el: JsonElement, depth: Int) {
                if (depth > 16 || found.size >= 4) return
                when (el) {
                    is JsonPrimitive -> {
                        val s = el.contentOrNull?.trim().orEmpty()
                        if (s.startsWith("https://") &&
                            s.contains("usercontent.google.com/download", ignoreCase = true) &&
                            (s.contains("video", ignoreCase = true) || s.contains(".mp4", ignoreCase = true))
                        ) {
                            addVideo(url = s)
                        }
                    }
                    is JsonArray -> el.forEach { scanElement(it, depth + 1) }
                    is JsonObject -> el.values.forEach { scanElement(it, depth + 1) }
                }
            }
            scanElement(richContent, 0)
        }

        return found
    }

    private data class TaskExtractionResult(
        val status: String? = null,
        val steps: List<TaskStep> = emptyList(),
        val browserUrl: String? = null
    )

    private fun extractStreamTaskStatus(progressNode: JsonArray?): String? {
        if (progressNode == null) return null
        val direct = progressNode.strAt(0)?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("http") }
        if (direct != null) return direct
        val toolNode = progressNode.arrAt(1)
        val toolLabel = toolNode?.arrAt(1)?.strAt(2)?.trim()?.takeIf { it.isNotEmpty() }
            ?: toolNode?.strAt(0)?.trim()?.takeIf { it.isNotEmpty() }
        if (toolLabel != null) return toolLabel
        return null
    }

    private fun extractCandidateDocumentMarkdown(candidate: JsonArray): String? {
        val docs = candidate.arrAt(30) ?: return null
        for (docEl in docs) {
            val doc = docEl as? JsonArray ?: continue
            val content = doc.strAt(4)?.trim()
            if (!content.isNullOrEmpty() && content.length > 100 && !content.startsWith("```")) {
                return content
            }
        }
        return null
    }

    private fun extractBrowserScreenshotUrl(richContent: JsonElement?): String? {
        if (richContent == null || richContent is JsonNull) return null
        val card62 = sparseField(richContent, arrayIndex = 61, objectKey = "62") ?: return null
        var found: String? = null
        fun walk(el: JsonElement, depth: Int) {
            if (found != null || depth > 10) return
            when (el) {
                is JsonPrimitive -> {
                    val str = el.contentOrNull?.trim().orEmpty()
                    if (str.startsWith("https://lh3.googleusercontent.com/") ||
                        str.startsWith("https://lh3.google.com/") ||
                        str.startsWith("https://work.fife.usercontent.google.com/")
                    ) {
                        found = str
                    }
                }
                is JsonArray -> el.forEach { walk(it, depth + 1) }
                is JsonObject -> el.values.forEach { walk(it, depth + 1) }
            }
        }
        walk(card62, 0)
        return found
    }

    private fun extractTaskStepsAndBrowser(
        candidate: JsonArray,
        richContent: JsonElement?,
        cleanedText: String = "",
        parentCid: String? = null,
        extraTurnContext: JsonElement? = null
    ): TaskExtractionResult {
        val steps = mutableListOf<TaskStep>()
        val seenKeys = linkedSetOf<String>()
        var detectedStatus: String? = null
        var detectedBrowserUrl: String? = null

        fun looksLikeSubagent(text: String): Boolean {
            val low = text.lowercase()
            return low.contains("субагент") || low.contains("subagent") || low.contains("sub-agent") ||
                low.contains("агент") || low.contains("agent") || low.contains("фоновая задача")
        }

        fun addStep(
            title: String,
            url: String? = null,
            status: String = "",
            isSubagent: Boolean = false,
            subagentId: String? = null,
            isRunning: Boolean = false,
            details: String? = null
        ) {
            val rawUrlTrim = url?.trim().orEmpty()
            val isInternalMediaUrl = rawUrlTrim.contains("googleusercontent.com", ignoreCase = true) ||
                rawUrlTrim.contains("usercontent.google.com", ignoreCase = true) ||
                rawUrlTrim.contains("generated_music_content", ignoreCase = true) ||
                rawUrlTrim.contains("generated_video_content", ignoreCase = true)
            if (isInternalMediaUrl) return
            val cleanTitle = title.trim()
            if (cleanTitle.contains("googleusercontent.com", ignoreCase = true) ||
                cleanTitle.contains("usercontent.google.com", ignoreCase = true) ||
                cleanTitle.contains("generated_music_content", ignoreCase = true) ||
                cleanTitle.contains("generated_video_content", ignoreCase = true)
            ) return
            val cleanUrl = rawUrlTrim.takeIf {
                it.startsWith("https://") || it.startsWith("http://")
            }
            if (cleanTitle.isEmpty() && cleanUrl == null) return
            val key = "${cleanTitle.lowercase()}|${cleanUrl.orEmpty()}|${subagentId.orEmpty()}"
            if (!seenKeys.add(key)) return
            if (cleanUrl != null && detectedBrowserUrl == null) {
                detectedBrowserUrl = cleanUrl
            }
            val subFlag = isSubagent || !subagentId.isNullOrBlank() || looksLikeSubagent("$status $cleanTitle")
            steps.add(
                TaskStep(
                    title = cleanTitle.ifEmpty { cleanUrl ?: "Шаг задачи" },
                    url = cleanUrl,
                    status = status.trim(),
                    isSubagent = subFlag,
                    subagentId = subagentId,
                    isRunning = isRunning,
                    details = details?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
        }

        // 0. Real hNvQHb task-mode event stream (turn[3][4], each event payload at ev[12])
        val turnEvents = (extraTurnContext as? JsonArray)?.arrAt(3)?.arrAt(4)
        if (turnEvents != null && turnEvents.isNotEmpty()) {
            val planByTitle = linkedMapOf<String, TaskStep>()
            val subagentsById = linkedMapOf<String, TaskStep>()
            val isCandidateComplete = candidate.arrAt(8)?.intAt(0) == 2

            for (evEl in turnEvents) {
                val ev = evEl as? JsonArray ?: continue
                val payload = ev.arrAt(12) ?: continue

                // 0a. Summary / current status text at payload[9]
                val statusSummary = payload.strAt(9)?.trim()?.takeIf { it.isNotEmpty() }
                if (statusSummary != null) {
                    detectedStatus = statusSummary
                }

                // 0b. Plan tasks at payload[2]: [[details, statusCode, title], ...]
                // statusCode: 2 = completed, 3 = in-progress, 1 = pending
                val planArr = payload.arrAt(2)
                if (planArr != null && planArr.isNotEmpty()) {
                    for (itemEl in planArr) {
                        val item = itemEl as? JsonArray ?: continue
                        val title = item.strAt(2)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                        val details = item.strAt(0)?.trim()?.takeIf { it.isNotEmpty() }
                        val code = item.intAt(1) ?: 0
                        val running = !isCandidateComplete && code == 3
                        val statusLabel = when {
                            code == 2 -> "Готово"
                            running -> "Выполняется"
                            code == 1 -> "Ожидает"
                            else -> "Этап"
                        }
                        val prev = planByTitle[title.lowercase()]
                        planByTitle[title.lowercase()] = TaskStep(
                            title = title,
                            status = statusLabel,
                            isSubagent = false,
                            isRunning = running,
                            details = details ?: prev?.details
                        )
                    }
                }

                // 0c. Subagent cards at payload[10]: [[title, subagentId, [.., [[null, statusCode, title]], ..., summary, ..., isDone], ...]]
                val subArr = payload.arrAt(10)
                if (subArr != null && subArr.isNotEmpty()) {
                    for (saEl in subArr) {
                        val sa = saEl as? JsonArray ?: continue
                        val saTitle = sa.strAt(0)?.trim()?.takeIf { it.isNotEmpty() }
                        val saId = sa.strAt(1)?.trim()?.takeIf { it.startsWith("c_") } ?: continue
                        val meta = sa.arrAt(2)
                        val saCode = meta?.arrAt(2)?.arrAt(0)?.intAt(1)
                        val saSummary = meta?.strAt(9)?.trim()?.takeIf { it.isNotEmpty() }
                        val saDoneFlag = (meta?.getOrNull(13) as? JsonPrimitive)?.booleanOrNull
                        val saRunning = !isCandidateComplete && saDoneFlag != true && saCode != 2
                        val prev = subagentsById[saId]
                        subagentsById[saId] = TaskStep(
                            title = saTitle ?: prev?.title ?: "Субагент",
                            status = if (saRunning) "Выполняется" else "Субагент",
                            isSubagent = true,
                            subagentId = saId,
                            isRunning = saRunning,
                            details = saSummary ?: prev?.details
                        )
                    }
                }
            }

            for (step in planByTitle.values) {
                addStep(
                    title = step.title,
                    status = step.status,
                    isSubagent = false,
                    isRunning = step.isRunning,
                    details = step.details
                )
            }
            for (agent in subagentsById.values) {
                addStep(
                    title = agent.title,
                    status = agent.status,
                    isSubagent = true,
                    subagentId = agent.subagentId,
                    isRunning = agent.isRunning,
                    details = agent.details
                )
            }
        }

        // 1. Structured Deep Research / Task step cards (sparse keys "58" and "56")
        if (richContent != null && richContent !is JsonNull) {
            val card58 = sparseField(richContent, arrayIndex = 57, objectKey = "58")
            val stepList58 = (card58 as? JsonArray)?.arrAt(1)?.arrAt(4)?.arrAt(2)
            if (stepList58 != null) {
                for (stepEl in stepList58) {
                    val stepArr = stepEl as? JsonArray ?: continue
                    val info = stepArr.arrAt(4) ?: continue
                    val stepLabel = info.strAt(1).orEmpty()
                    if (stepLabel.isNotBlank() && detectedStatus == null) {
                        detectedStatus = stepLabel
                    }
                    val sources = info.arrAt(2)
                    if (sources != null && sources.isNotEmpty()) {
                        for (srcEl in sources) {
                            val src = srcEl as? JsonArray ?: continue
                            val url = src.strAt(1)
                            val title = src.strAt(2) ?: stepLabel
                            addStep(title = title, url = url, status = stepLabel)
                        }
                    } else if (stepLabel.isNotBlank()) {
                        addStep(title = stepLabel)
                    }
                }
            }

            val card56 = sparseField(richContent, arrayIndex = 55, objectKey = "56") as? JsonArray
            if (card56 != null) {
                val planTitle = card56.strAt(0)
                if (!planTitle.isNullOrBlank() && detectedStatus == null) {
                    detectedStatus = planTitle
                }
                val planItems = card56.arrAt(1)
                if (planItems != null) {
                    for (itemEl in planItems) {
                        val item = itemEl as? JsonArray ?: continue
                        val label = item.strAt(1) ?: continue
                        addStep(title = label)
                    }
                }
            }

            // 2. Citations / browser visited pages in candidate[2][1]
            val citationGroups = candidate.arrAt(2)?.arrAt(1)
            if (citationGroups != null) {
                for (groupEl in citationGroups) {
                    val group = groupEl as? JsonArray ?: continue
                    val entries = group.arrAt(2) ?: continue
                    for (entryEl in entries) {
                        val entry = entryEl as? JsonArray ?: continue
                        val url = entry.strAt(0) ?: continue
                        val title = entry.strAt(1) ?: entry.strAt(6) ?: url
                        addStep(title = title, url = url, status = "Браузер")
                    }
                }
            }

            // 2b. Cloud Browser card62 metadata (live browser URL + action label)
            val card62 = sparseField(richContent, arrayIndex = 61, objectKey = "62")
            if (card62 != null && card62 !is JsonNull) {
                var browserActionLabel: String? = null
                var browserActionUrl: String? = null
                fun walkCard62(el: JsonElement, depth: Int) {
                    if (depth > 8) return
                    when (el) {
                        is JsonPrimitive -> {
                            val v = el.contentOrNull?.trim().orEmpty()
                            if (v.isEmpty()) return
                            if ((v.startsWith("https://") || v.startsWith("http://")) &&
                                !v.contains("googleusercontent.com", ignoreCase = true) &&
                                !v.contains("usercontent.google.com", ignoreCase = true) &&
                                browserActionUrl == null
                            ) {
                                browserActionUrl = v
                            } else if (v.length in 6..140 && !v.startsWith("http") && !v.startsWith("c_") &&
                                !v.all { it.isDigit() || it == '-' || it == '_' } && browserActionLabel == null
                            ) {
                                browserActionLabel = v
                            }
                        }
                        is JsonArray -> el.forEach { walkCard62(it, depth + 1) }
                        is JsonObject -> el.values.forEach { walkCard62(it, depth + 1) }
                    }
                }
                walkCard62(card62, 0)
                if (browserActionUrl != null && detectedBrowserUrl == null) {
                    detectedBrowserUrl = browserActionUrl
                }
                if (browserActionLabel != null || browserActionUrl != null) {
                    addStep(
                        title = browserActionLabel ?: browserActionUrl ?: "Облачный браузер",
                        url = browserActionUrl,
                        status = "Браузер"
                    )
                }
            }

            // 2c. Subagent node scanner across candidate & richContent (detects c_<hex> subagent conversations & role/status cards)
            val subagentIdRegex = Regex("^c_[0-9a-fA-F]{12,}$")
            val seenSubagentIds = linkedSetOf<String>()
            val normalizedParentCid = parentCid?.trim()

            val ignoredSubagentTokens = setOf("true", "false", "null", "none", "unknown", "default", "active", "completed")
            val isCandidateComplete = candidate.arrAt(8)?.intAt(0) == 2

            fun collectReadableStrings(node: JsonElement, maxDepth: Int): List<String> {
                val out = mutableListOf<String>()
                fun visit(cur: JsonElement, d: Int) {
                    if (d > maxDepth || out.size >= 6) return
                    when (cur) {
                        is JsonPrimitive -> {
                            if (!cur.isString) return
                            val v = cur.contentOrNull?.trim().orEmpty()
                            val low = v.lowercase()
                            if (v.length in 3..180 &&
                                low !in ignoredSubagentTokens &&
                                !subagentIdRegex.matches(v) &&
                                !v.startsWith("http", ignoreCase = true) &&
                                !v.startsWith("r_") &&
                                !v.startsWith("rc_") &&
                                !v.startsWith("CONVERSATION_", ignoreCase = true) &&
                                !v.all { it.isDigit() || it == '-' || it == '_' || it == '.' }
                            ) {
                                out.add(v)
                            }
                        }
                        is JsonArray -> cur.forEach { visit(it, d + 1) }
                        is JsonObject -> cur.values.forEach { visit(it, d + 1) }
                    }
                }
                visit(node, 0)
                return out.distinct()
            }

            fun walkSubagents(el: JsonElement, depth: Int) {
                if (depth > 10) return
                when (el) {
                    is JsonArray -> {
                        val directStrings = el.mapNotNull { item ->
                            val prim = item as? JsonPrimitive ?: return@mapNotNull null
                            if (!prim.isString) return@mapNotNull null
                            prim.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }
                        }
                        val foundId = directStrings.firstOrNull { id ->
                            subagentIdRegex.matches(id) && id != normalizedParentCid
                        }
                        if (foundId != null && seenSubagentIds.add(foundId)) {
                            val readable = collectReadableStrings(el, maxDepth = 3)
                            val title = readable.firstOrNull() ?: "Субагент"
                            val details = readable.getOrNull(1)
                            addStep(
                                title = title,
                                status = "Субагент",
                                isSubagent = true,
                                subagentId = foundId,
                                isRunning = !isCandidateComplete,
                                details = details
                            )
                        }
                        el.forEach { walkSubagents(it, depth + 1) }
                    }
                    is JsonObject -> el.values.forEach { walkSubagents(it, depth + 1) }
                    else -> Unit
                }
            }
            walkSubagents(richContent, 0)
            for (cIdx in candidate.indices) {
                if (cIdx == 0 || cIdx == 1 || cIdx == 12 || cIdx == 37) continue
                walkSubagents(candidate[cIdx], 0)
            }

            // 3. Generic scan of richContent for browser/agent visited URLs (max 12)
            if (steps.isEmpty()) {
                collectBrowserSteps(richContent, maxItems = 12) { title, url ->
                    addStep(title = title, url = url, status = "Браузер")
                }
            }
        }

        // 4. Executed scripts & code-execution outputs (shown in "Задачи и субагенты")
        fun extractExecutedScriptsFromNode(node: JsonElement?, depth: Int) {
            if (node == null || node is JsonNull || depth > 9) return
            when (node) {
                is JsonArray -> {
                    var foundCode: String? = null
                    var foundOutput: String? = null
                    var foundLang: String? = null
                    for (child in node) {
                        val str = (child as? JsonPrimitive)?.contentOrNull?.trim() ?: continue
                        val low = str.lowercase()
                        if (foundLang == null && low in setOf("python", "py", "bash", "sh", "javascript", "js", "sql", "text/x-python")) {
                            foundLang = normalizeMimeOrLanguageTag(low)
                        } else if (foundCode == null && str.length >= 20 && (
                                str.contains("import ") || str.contains("def ") || str.contains("print(") ||
                                    str.startsWith("#!") || str.contains("for ") && str.contains(" in ")
                                )
                        ) {
                            foundCode = str
                        } else if (foundOutput == null && foundCode != null && str != foundCode &&
                            str.length in 1..4000 &&
                            !str.startsWith("http://") && !str.startsWith("https://") &&
                            !str.startsWith("rc_") && !str.startsWith("c_") && !str.startsWith("r_")
                        ) {
                            foundOutput = str
                        }
                    }
                    if (foundCode != null && foundOutput != null) {
                        val langLabel = (foundLang ?: "python").uppercase()
                        val combined = buildString {
                            append(foundOutput.trim().take(2400))
                        }
                        addStep(
                            title = "Выполнен скрипт ($langLabel)",
                            status = "Скрипт",
                            isRunning = false,
                            details = combined
                        )
                    } else {
                        node.forEach { extractExecutedScriptsFromNode(it, depth + 1) }
                    }
                }
                is JsonObject -> {
                    val codeVal = node.entries.firstOrNull { (k, _) ->
                        val lk = k.lowercase()
                        lk.contains("executable_code") || lk == "code" || lk == "script"
                    }?.value?.let { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                    val outVal = node.entries.firstOrNull { (k, _) ->
                        val lk = k.lowercase()
                        lk.contains("execution_result") || lk.contains("stdout") || lk == "output" || lk == "result"
                    }?.value?.let { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                    if (!outVal.isNullOrBlank() && !codeVal.isNullOrBlank()) {
                        addStep(
                            title = "Выполнен скрипт",
                            status = "Скрипт",
                            isRunning = false,
                            details = outVal.take(2400)
                        )
                    }
                    node.values.forEach { extractExecutedScriptsFromNode(it, depth + 1) }
                }
                else -> Unit
            }
        }
        extractExecutedScriptsFromNode(richContent, 0)
        for (cIdx in candidate.indices) {
            if (cIdx == 0 || cIdx == 1 || cIdx == 12 || cIdx == 37) continue
            extractExecutedScriptsFromNode(candidate[cIdx], 0)
        }
        // Also capture explicit fenced ```output / ```stdout / ```console / ```result blocks paired with code in response text
        if (cleanedText.contains("```")) {
            val fenceMatches = CODE_FENCE_REGEX.findAll(cleanedText).toList()
            for (i in fenceMatches.indices) {
                val lang = fenceMatches[i].groupValues.getOrNull(1)?.trim()?.lowercase().orEmpty()
                val body = fenceMatches[i].groupValues.getOrNull(2)?.trim().orEmpty()
                if (body.isNotEmpty() && lang in setOf("output", "stdout", "stderr", "console", "result", "terminal")) {
                    val prevLang = if (i > 0) fenceMatches[i - 1].groupValues.getOrNull(1)?.trim()?.uppercase().orEmpty() else ""
                    val title = if (prevLang.isNotEmpty()) "Вывод скрипта ($prevLang)" else "Вывод скрипта"
                    addStep(
                        title = title,
                        status = "Скрипт",
                        isRunning = false,
                        details = body.take(2400)
                    )
                }
            }
        }

        return TaskExtractionResult(
            status = detectedStatus,
            steps = steps.take(24),
            browserUrl = detectedBrowserUrl
        )
    }

    private fun collectBrowserSteps(
        element: JsonElement,
        maxItems: Int,
        onFound: (String, String) -> Unit
    ) {
        var count = 0
        fun walk(el: JsonElement) {
            if (count >= maxItems) return
            when (el) {
                is JsonArray -> {
                    var url: String? = null
                    var title: String? = null
                    for (child in el) {
                        val s = (child as? JsonPrimitive)?.contentOrNull?.trim() ?: continue
                        if (url == null && (s.startsWith("https://") || s.startsWith("http://")) &&
                            !s.contains("googleusercontent.com", ignoreCase = true) &&
                            !s.contains("gstatic.com", ignoreCase = true) &&
                            !s.endsWith(".png", ignoreCase = true) &&
                            !s.endsWith(".jpg", ignoreCase = true) &&
                            !s.endsWith(".webp", ignoreCase = true)
                        ) {
                            url = s
                        } else if (title == null && s.length in 3..140 && !s.startsWith("http")) {
                            title = s
                        }
                    }
                    if (url != null) {
                        onFound(title ?: url, url)
                        count++
                    }
                    for (child in el) {
                        if (count >= maxItems) break
                        walk(child)
                    }
                }
                is JsonObject -> {
                    for (v in el.values) {
                        if (count >= maxItems) break
                        walk(v)
                    }
                }
                else -> Unit
            }
        }
        walk(element)
    }

    private fun cleanMessageText(rawText: String): String {
        if (rawText.isEmpty()) return ""
        var text = IMAGE_TAG_REGEX.replace(rawText, "")
        text = IMMERSIVE_TAG_REGEX.replace(text, "")
        text = STANDALONE_UUID_LINE_REGEX.replace(IMMERSIVE_CHIP_REGEX.replace(text, ""), "")
        text = GENERATED_MEDIA_PLACEHOLDER_REGEX.replace(text, "")
        text = PLACEHOLDER_URL_REGEX.replace(text, "")
        text = Regex("https?://googleusercontent\\.com/generated_music_content/[^\\s)]*\\n*", RegexOption.IGNORE_CASE).replace(text, "")
        text = text
            .replace("\\[", "[")
            .replace("\\]", "]")
            .replace("\\(", "(")
            .replace("\\)", ")")
        text = CITE_TAG_REGEX.replace(text, "")
        text = collapseDuplicateLinks(text)
        text = EXCESS_NEWLINES_REGEX.replace(text, "\n\n")
        return text.trim()
    }

    private fun findBalancedParenEnd(text: String, openParenIdx: Int): Int {
        var depth = 1
        var p = openParenIdx + 1
        while (p < text.length) {
            when (text[p]) {
                '\n', '\r' -> return -1
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return p
                }
            }
            p++
        }
        return -1
    }

    private fun collapseDuplicateLinks(text: String): String {
        if (!text.contains('[')) return text
        val out = StringBuilder(text.length)
        var i = 0
        val n = text.length
        while (i < n) {
            if (text[i] == '[') {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket != -1 && closeBracket + 1 < n) {
                    val label = text.substring(i + 1, closeBracket)
                    var afterBracket = closeBracket + 1
                    while (afterBracket < n && (text[afterBracket] == ' ' || text[afterBracket] == '\t')) {
                        afterBracket++
                    }
                    var matchedUrl: String? = null
                    var endIdx = -1

                    if (afterBracket < n && text[afterBracket] == '(') {
                        val closeParen = findBalancedParenEnd(text, afterBracket)
                        if (closeParen != -1) {
                            val candidate = text.substring(afterBracket + 1, closeParen).trim()
                            if (candidate.startsWith("http://", ignoreCase = true) ||
                                candidate.startsWith("https://", ignoreCase = true)
                            ) {
                                matchedUrl = candidate
                                endIdx = closeParen + 1
                            }
                        }
                    } else if (afterBracket < n && text[afterBracket] == '[') {
                        val closeBracket2 = text.indexOf(']', afterBracket + 1)
                        if (closeBracket2 != -1) {
                            val candidate = text.substring(afterBracket + 1, closeBracket2).trim()
                            if (candidate.startsWith("http://", ignoreCase = true) ||
                                candidate.startsWith("https://", ignoreCase = true)
                            ) {
                                matchedUrl = candidate
                                endIdx = closeBracket2 + 1
                            }
                        }
                    }

                    if (matchedUrl != null && endIdx != -1) {
                        var nextIdx = endIdx
                        while (true) {
                            var look = nextIdx
                            while (look < n && (text[look] == ' ' || text[look] == '\t')) {
                                look++
                            }
                            if (look < n && text[look] == '(') {
                                val dupEnd = findBalancedParenEnd(text, look)
                                if (dupEnd != -1 && text.substring(look + 1, dupEnd).trim() == matchedUrl) {
                                    nextIdx = dupEnd + 1
                                    continue
                                }
                            } else if (look < n && text[look] == '[') {
                                val dupEnd = text.indexOf(']', look + 1)
                                if (dupEnd != -1 && text.substring(look + 1, dupEnd).trim() == matchedUrl) {
                                    nextIdx = dupEnd + 1
                                    continue
                                }
                            }
                            break
                        }
                        out.append('[').append(label).append("](").append(matchedUrl).append(')')
                        i = nextIdx
                        continue
                    }
                }
            }
            out.append(text[i])
            i++
        }
        return out.toString()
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
                val isAudioStream = url.contains("=m140", ignoreCase = true) || url.contains("=m18", ignoreCase = true) || url.contains("=m22", ignoreCase = true)
                if (!isAudioStream && isGoogleUserContentImageUrl(url) && seenKeys.add(imageDeduplicationKey(url))) {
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

    private val ELICITATION_GROUP_REGEX = Regex(
        "<ElicitationsGroup\\b((?:[^>\"']|\"[^\"]*\"|'[^']*')*)>([\\s\\S]*?)</ElicitationsGroup>",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val ELICITATION_UNCLOSED_REGEX = Regex(
        "<ElicitationsGroup[\\s\\S]*$",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val ELICITATION_ITEM_REGEX = Regex(
        "<Elicitation\\b((?:[^>\"']|\"[^\"]*\"|'[^']*')*)/?>",
        setOf(RegexOption.IGNORE_CASE)
    )

    private fun decodeElicitationEscapes(text: String): String {
        return text
            .replace("\\u003c", "<", ignoreCase = true)
            .replace("\\u003e", ">", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&#39;", "'")
            .replace("&apos;", "'", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
    }

    private fun extractXmlAttribute(attrs: String, vararg names: String): String? {
        for (name in names) {
            val regex = Regex(
                "\\b${Regex.escape(name)}\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')",
                RegexOption.IGNORE_CASE
            )
            val match = regex.find(attrs) ?: continue
            val value = (match.groups[1]?.value ?: match.groups[2]?.value)?.trim()
            if (!value.isNullOrEmpty()) return value
        }
        return null
    }

    private fun extractElicitationGroup(text: String): Pair<String, ElicitationGroup?> {
        if (!text.contains("ElicitationsGroup", ignoreCase = true)) {
            return text to null
        }
        val decoded = decodeElicitationEscapes(text)
        val match = ELICITATION_GROUP_REGEX.find(decoded)
        val group = if (match != null) {
            val groupAttrs = match.groupValues.getOrNull(1).orEmpty()
            val innerBody = match.groupValues.getOrNull(2).orEmpty()
            val message = extractXmlAttribute(groupAttrs, "message").orEmpty()
            val options = ELICITATION_ITEM_REGEX.findAll(innerBody).mapNotNull { itemMatch ->
                val attrs = itemMatch.groupValues.getOrNull(1).orEmpty()
                val label = extractXmlAttribute(attrs, "label").orEmpty()
                val query = extractXmlAttribute(attrs, "query", "prompt", "text", "value")
                    ?.takeIf { it.isNotEmpty() }
                    ?: label
                if (label.isNotEmpty() && query.isNotEmpty()) {
                    ElicitationOption(label = label, query = query)
                } else {
                    null
                }
            }.toList()
            if (options.isNotEmpty()) ElicitationGroup(message = message, options = options) else null
        } else {
            null
        }

        val cleaned = ELICITATION_GROUP_REGEX.replace(decoded, "")
            .let { ELICITATION_UNCLOSED_REGEX.replace(it, "") }
            .replace(EXCESS_NEWLINES_REGEX, "\n\n")
            .trim()
        return cleaned to group
    }

    private val PRIMARY_COMMAND_KEYS = setOf(
        "command", "cmd", "shell_command", "bash", "shell", "exec"
    )
    private val SECONDARY_COMMAND_KEYS = setOf(
        "script", "code", "input", "args"
    )
    private val SHELL_OPERATOR_TOKENS = listOf(
        "&&", "||", " | ", " > ", " >> ", "$(", " --", "./", "/usr/", "/bin/"
    )

    private val SHELL_ASSIGN_REGEX = Regex("^[A-Za-z_][A-Za-z0-9_]*=")
    private val SHELL_START_PREFIXES = listOf(
        "#!", "set ", "git ", "python", "curl ", "wget ", "bash ", "sh ",
        "cd ", "ls ", "rm ", "cp ", "mv ", "mkdir ", "cat ", "echo ",
        "grep ", "find ", "chmod ", "npm ", "pip ", "adb ", "./"
    )

    private fun looksLikeShellCommand(s: String): Boolean {
        val trimmed = s.trim()
        if (trimmed.length !in 2..24_000) return false
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("c_") ||
            trimmed.startsWith("r_") ||
            trimmed.startsWith("rc_") ||
            trimmed.startsWith("{") ||
            trimmed.startsWith("[") ||
            trimmed.contains("<ElicitationsGroup", ignoreCase = true) ||
            trimmed.matches(Regex("^[0-9a-fA-F-]{20,}$"))
        ) {
            return false
        }
        val firstLine = trimmed.lineSequence().firstOrNull()?.trim().orEmpty()
        if (SHELL_ASSIGN_REGEX.containsMatchIn(firstLine) ||
            SHELL_START_PREFIXES.any { firstLine.startsWith(it, ignoreCase = false) }
        ) {
            return true
        }
        if (SHELL_OPERATOR_TOKENS.any { trimmed.contains(it) } || trimmed.contains("<<")) {
            return true
        }
        if (trimmed.contains('\n')) {
            if (firstLine.contains(' ') && firstLine.all { it.code < 128 }) {
                return true
            }
        }
        return false
    }

    private fun extractApprovalCommand(
        candidate: JsonArray,
        richContent: JsonElement?,
        cleanedText: String
    ): String? {
        var foundTerminalMarker = false
        val commandCandidates = mutableListOf<String>()

        fun walk(el: JsonElement, depth: Int, skipCandidateTextSlots: Boolean = false) {
            if (depth > 20) return
            when (el) {
                is JsonPrimitive -> {
                    if (!el.isString) return
                    val s = el.content.trim()
                    if (s.startsWith("terminal_", ignoreCase = true) ||
                        s.equals("execute_bash", ignoreCase = true) ||
                        s.equals("run_command", ignoreCase = true) ||
                        s.contains("Выполнить команду", ignoreCase = true) ||
                        s.contains("Run command", ignoreCase = true)
                    ) {
                        foundTerminalMarker = true
                    }
                    if ((s.startsWith("{") && s.endsWith("}")) ||
                        (s.startsWith("[") && s.endsWith("]"))
                    ) {
                        val nested = runCatching { json.parseToJsonElement(s) }.getOrNull()
                        if (nested != null) {
                            walk(nested, depth + 1)
                            return
                        }
                    }
                    if (looksLikeShellCommand(s)) {
                        commandCandidates.add(s)
                    }
                }
                is JsonArray -> {
                    el.forEachIndexed { idx, child ->
                        if (skipCandidateTextSlots && (idx == 1 || idx == 37)) {
                            return@forEachIndexed
                        }
                        walk(child, depth + 1)
                    }
                }
                is JsonObject -> {
                    for ((k, v) in el) {
                        val lk = k.lowercase()
                        if (lk in PRIMARY_COMMAND_KEYS || lk in SECONDARY_COMMAND_KEYS) {
                            when (v) {
                                is JsonPrimitive -> if (v.isString) {
                                    val raw = v.content.trim()
                                    if ((raw.startsWith("{") && raw.endsWith("}")) ||
                                        (raw.startsWith("[") && raw.endsWith("]"))
                                    ) {
                                        val nested = runCatching { json.parseToJsonElement(raw) }.getOrNull()
                                        if (nested != null) {
                                            walk(nested, depth + 1)
                                            continue
                                        }
                                    }
                                    if (raw.isNotBlank() &&
                                        !raw.startsWith("http://", ignoreCase = true) &&
                                        !raw.startsWith("https://", ignoreCase = true)
                                    ) {
                                        if (lk in PRIMARY_COMMAND_KEYS) {
                                            foundTerminalMarker = true
                                            commandCandidates.add(0, raw)
                                        } else {
                                            commandCandidates.add(raw)
                                        }
                                    }
                                }
                                is JsonArray -> {
                                    if (lk == "args") {
                                        val joined = v.mapNotNull { item ->
                                            (item as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                                                ?.takeIf { it.isNotEmpty() }
                                        }.joinToString(" ")
                                        if (joined.isNotBlank()) {
                                            commandCandidates.add(joined)
                                        }
                                    }
                                    walk(v, depth + 1)
                                }
                                is JsonObject -> walk(v, depth + 1)
                            }
                        } else {
                            walk(v, depth + 1)
                        }
                    }
                }
            }
        }

        if (richContent != null && richContent !is JsonNull) {
            walk(richContent, 0)
        }
        walk(candidate, 0, skipCandidateTextSlots = true)

        val lowerText = cleanedText.lowercase()
        val hasConfirmPrompt = lowerText.contains("хотите продолжить это действие") ||
            lowerText.contains("выполнить команду") ||
            (lowerText.contains("confirm") && lowerText.contains("command"))

        if (!foundTerminalMarker && !hasConfirmPrompt) {
            return null
        }

        val structured = commandCandidates
            .filter { it.isNotBlank() && !it.equals("execute_bash", ignoreCase = true) && !it.equals("run_command", ignoreCase = true) }
            .maxByOrNull { it.length }
        if (structured != null) {
            return structured
        }

        val fencedMatch = CODE_FENCE_REGEX.findAll(cleanedText).firstOrNull { match ->
            val lang = match.groupValues.getOrNull(1)?.trim()?.lowercase().orEmpty()
            lang.isEmpty() || lang == "bash" || lang == "sh" || lang == "shell" || lang == "zsh"
        } ?: CODE_FENCE_REGEX.find(cleanedText)

        val fencedCommand = fencedMatch?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotBlank() }
        if (fencedCommand != null) {
            return fencedCommand
        }

        return if (hasConfirmPrompt) "Подтвердите выполнение команды в терминале" else null
    }

    private fun extractCanvasArtifact(
        richContent: JsonElement?,
        candidate: JsonArray?,
        extraTurnContext: JsonElement? = null,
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
                allowMarkdownDocument = hasImmersiveHint
            )?.takeIf { hasImmersiveHint || it.language.lowercase() !in setOf("markdown", "md", "txt", "text", "plaintext") }
                ?.let { return it }
        }

        if (candidate != null) {
            val candidate23 = candidate.getOrNull(23)
            if (candidate23 != null && candidate23 !is JsonNull) {
                findImmersiveArtifactInJson(
                    element = candidate23,
                    excludedTexts = excludedTexts,
                    allowMarkdownDocument = hasImmersiveHint
                )?.takeIf { hasImmersiveHint || it.language.lowercase() !in setOf("markdown", "md", "txt", "text", "plaintext") }
                    ?.let { return it }
            }

            if (hasImmersiveHint) {
                for (index in candidate.indices) {
                    if (index == 0 || index == 1 || index == 12 || index == 23 || index == 37) {
                        continue
                    }
                    val slot = candidate.getOrNull(index) ?: continue
                    if (slot is JsonNull) continue
                    findImmersiveArtifactInJson(
                        element = slot,
                        excludedTexts = excludedTexts,
                        allowMarkdownDocument = true
                    )?.let { return it }
                }
            }
        }

        if (extraTurnContext != null && extraTurnContext !is JsonNull) {
            findImmersiveArtifactInJson(
                element = extraTurnContext,
                excludedTexts = excludedTexts,
                allowMarkdownDocument = hasImmersiveHint
            )?.let { return it }
        }

        if (!hasImmersiveHint) {
            return null
        }

        var bestBlock: Pair<String, String>? = null
        for (match in CODE_FENCE_REGEX.findAll(cleanedText)) {
            val lang = match.groupValues.getOrNull(1)?.trim().orEmpty()
            val code = match.groupValues.getOrNull(2)?.trim().orEmpty()
            val lowLang = lang.lowercase()
            if (lowLang in setOf("output", "stdout", "stderr", "console", "result", "terminal")) {
                continue
            }
            val isExplicitFileOrDocLang = lowLang in setOf(
                "html", "htm", "svg", "css", "js", "javascript", "ts", "typescript",
                "tsx", "jsx", "markdown", "md", "txt", "text", "plaintext",
                "json", "csv", "yaml", "yml", "xml", "toml", "ini", "log"
            )
            val isWebOrRichCode = isExplicitFileOrDocLang ||
                code.contains("<!doctype", ignoreCase = true) ||
                code.contains("<html", ignoreCase = true) ||
                code.contains("<svg", ignoreCase = true)
            val minLen = when {
                hasImmersiveHint -> 32
                lowLang in setOf("txt", "text", "plaintext", "md", "markdown", "csv", "json", "yaml", "yml", "xml") -> 60
                else -> 120
            }
            if (code.length >= minLen) {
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
                val isInternalModelNode = element.any { child ->
                    val s = (child as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    s.startsWith("bard/llm/", ignoreCase = true) ||
                        s.contains("lyria_", ignoreCase = true) ||
                        s.contains("veo_", ignoreCase = true) ||
                        s.contains("imagen_", ignoreCase = true) ||
                        s.contains("generated_music_content", ignoreCase = true) ||
                        s.contains("generated_video_content", ignoreCase = true)
                }
                if (isInternalModelNode) return null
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
                    if (title.startsWith("bard/", ignoreCase = true) ||
                        title.contains("lyria_", ignoreCase = true) ||
                        title.contains("veo_", ignoreCase = true) ||
                        title.contains("imagen_", ignoreCase = true)
                    ) return null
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
                val ignoredRichKeys = setOf("7", "56", "58", "60", "62")
                for ((k, child) in element) {
                    if (k in ignoredRichKeys) continue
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
            "text/markdown", "text/x-markdown", "md" -> "markdown"
            "text/plain", "text", "plaintext" -> "txt"
            "text/css" -> "css"
            "text/javascript", "application/javascript" -> "javascript"
            "image/svg+xml" -> "svg"
            "text/x-python" -> "python"
            "application/json", "text/json" -> "json"
            "text/csv", "application/csv" -> "csv"
            "text/xml", "application/xml" -> "xml"
            "application/x-yaml", "text/yaml", "yml" -> "yaml"
            else -> raw.trim().lowercase()
        }
    }

    private fun looksLikeCanvasPayload(
        text: String,
        allowMarkdownDocument: Boolean = false
    ): Boolean {
        val trimmed = text.trim()
        val minRequired = if (allowMarkdownDocument) 40 else 100
        if (trimmed.length < minRequired) return false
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

        if (allowMarkdownDocument && trimmed.length >= 40) {
            if (MARKDOWN_HEADING_REGEX.containsMatchIn(trimmed)) {
                return true
            }
            val looksJson = (trimmed.startsWith("{") && trimmed.endsWith("}")) ||
                (trimmed.startsWith("[") && trimmed.endsWith("]"))
            val looksCsv = lineCount >= 2 && trimmed.lineSequence().take(3).all { it.contains(',') || it.contains(';') }
            val looksStructuredText = lineCount >= 3 && trimmed.length >= 60 &&
                !trimmed.startsWith("rc_") && !trimmed.startsWith("c_") && !trimmed.startsWith("r_")
            if (looksJson || looksCsv || looksStructuredText) {
                return true
            }
        }

        return false
    }

    private fun isKnownLanguageTag(raw: String): Boolean {
        val lower = raw.trim().lowercase()
        return lower in setOf(
            "html", "htm", "svg", "css", "js", "javascript", "ts", "typescript",
            "jsx", "tsx", "python", "py", "kotlin", "kt", "java", "json", "xml",
            "markdown", "md", "txt", "text", "plaintext", "csv", "yaml", "yml",
            "toml", "ini", "log", "sql", "bash", "sh", "cpp", "c", "rust", "go",
            "text/html", "text/markdown", "text/x-markdown", "text/plain",
            "text/css", "text/javascript", "application/javascript",
            "image/svg+xml", "text/x-python", "application/json", "text/json",
            "text/csv", "application/csv", "text/xml", "application/xml",
            "application/x-yaml", "text/yaml"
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
            (trimmed.startsWith("{") && trimmed.endsWith("}")) || (trimmed.startsWith("[") && trimmed.endsWith("]")) -> "json"
            else -> "txt"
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
            "python" -> "Скрипт Python"
            "css" -> "Стили CSS"
            "markdown" -> "Документ Markdown"
            "txt", "text", "plaintext" -> "Текстовый файл TXT"
            "json" -> "Файл JSON"
            "csv" -> "Таблица CSV"
            "yaml" -> "Конфигурация YAML"
            "xml" -> "Файл XML"
            else -> "Файл (${language.uppercase()})"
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
