package app.altsquad.gemini.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import android.content.ClipData
import android.content.Context
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import android.net.Uri
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import kotlin.math.ceil
import kotlinx.coroutines.delay

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class BulletItem(val text: String, val indentLevel: Int) : MarkdownBlock
    data class NumberedItem(val number: String, val text: String, val indentLevel: Int) : MarkdownBlock
    data class Blockquote(val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

private fun applyStreamingTailFade(
    annotated: AnnotatedString,
    baseColor: Color,
    tailChars: Int = 12
): AnnotatedString {
    val len = annotated.length
    if (len == 0) return annotated
    val start = (len - tailChars).coerceAtLeast(0)
    return buildAnnotatedString {
        append(annotated)
        for (i in start until len) {
            val frac = (len - i).toFloat() / (tailChars + 1).toFloat()
            val alpha = (0.18f + 0.82f * frac).coerceIn(0.18f, 1f)
            addStyle(SpanStyle(color = baseColor.copy(alpha = alpha)), i, i + 1)
        }
    }
}

@Composable
fun MarkdownRenderer(
    content: String,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    onQuoteSelected: ((String) -> Unit)? = null
) {
    var everStreamed by remember { mutableStateOf(isStreaming) }
    if (isStreaming && !everStreamed) everStreamed = true

    var revealedLen by remember { mutableIntStateOf(if (isStreaming) 0 else content.length) }

    LaunchedEffect(content, isStreaming, everStreamed) {
        if (!everStreamed) {
            revealedLen = content.length
            return@LaunchedEffect
        }
        if (content.length < revealedLen) {
            revealedLen = content.length
        }
        while (revealedLen < content.length) {
            val remaining = content.length - revealedLen
            val step = when {
                !isStreaming -> ceil(remaining * 0.35f).toInt().coerceAtLeast(3)
                remaining > 140 -> ceil(remaining * 0.24f).toInt().coerceAtLeast(6)
                remaining > 50 -> ceil(remaining * 0.16f).toInt().coerceAtLeast(3)
                remaining > 16 -> 2
                else -> 1
            }
            revealedLen = (revealedLen + step).coerceAtMost(content.length)
            withFrameNanos { }
        }
    }

    val isActivelyRevealing = everStreamed && (isStreaming || revealedLen < content.length)
    val effectiveContent = remember(content, revealedLen, everStreamed) {
        if (!everStreamed || revealedLen >= content.length) content else content.take(revealedLen)
    }
    val blocks = remember(effectiveContent) { parseMarkdownBlocks(effectiveContent) }
    val codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest
    val codeForeground = MaterialTheme.colorScheme.onSurface
    val linkColor = MaterialTheme.colorScheme.primary
    val textBaseColor = MaterialTheme.colorScheme.onSurface
    val view = LocalView.current
    val defaultToolbar = LocalTextToolbar.current
    val customToolbar = remember(view, onQuoteSelected) {
        if (onQuoteSelected != null) {
            QuoteSelectionTextToolbar(view = view, onQuoteSelected = onQuoteSelected)
        } else {
            defaultToolbar
        }
    }

    CompositionLocalProvider(LocalTextToolbar provides customToolbar) {
    SelectionContainer(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            blocks.forEachIndexed { blockIdx, block ->
                val fadeTail = isActivelyRevealing && blockIdx == blocks.lastIndex
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val style = when (block.level) {
                            1 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                            2 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            else -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = parseInlineMarkdown(
                                rawText = block.text,
                                codeBg = codeBackground,
                                codeFg = codeForeground,
                                linkColor = linkColor
                            ),
                            style = style,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    is MarkdownBlock.CodeBlock -> {
                        CodeBlockCard(
                            language = block.language,
                            code = block.code
                        )
                    }

                    is MarkdownBlock.BulletItem -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 14).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "\u2022",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 10.dp)
                            )
                            Text(
                                text = parseInlineMarkdown(
                                    rawText = block.text,
                                    codeBg = codeBackground,
                                    codeFg = codeForeground,
                                    linkColor = linkColor
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MarkdownBlock.NumberedItem -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 14).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "${block.number}.",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text(
                                text = parseInlineMarkdown(
                                    rawText = block.text,
                                    codeBg = codeBackground,
                                    codeFg = codeForeground,
                                    linkColor = linkColor
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MarkdownBlock.Blockquote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(end = 12.dp, top = 8.dp, bottom = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.5.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = parseInlineMarkdown(
                                    rawText = block.text,
                                    codeBg = codeBackground,
                                    codeFg = codeForeground,
                                    linkColor = linkColor
                                ),
                                style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MarkdownBlock.Paragraph -> {
                        val parsed = parseInlineMarkdown(
                            rawText = block.text,
                            codeBg = codeBackground,
                            codeFg = codeForeground,
                            linkColor = linkColor
                        )
                        Text(
                            text = if (fadeTail) applyStreamingTailFade(parsed, textBaseColor) else parsed,
                            style = MaterialTheme.typography.bodyLarge,
                            color = textBaseColor
                        )
                    }
                }
            }
        }
    }
    }
}

private class QuoteSelectionTextToolbar(
    private val view: View,
    private val onQuoteSelected: (String) -> Unit
) : TextToolbar {
    private var actionMode: ActionMode? = null
    override var status: TextToolbarStatus = TextToolbarStatus.Hidden
        private set

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        actionMode?.finish()
        val callback = object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                if (onCopyRequested != null) {
                    menu.add(0, MENU_QUOTE_NIMBUS, 0, "Цитировать в Nimbus")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                    menu.add(0, MENU_COPY, 1, android.R.string.copy)
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                if (onSelectAllRequested != null) {
                    menu.add(0, MENU_SELECT_ALL, 2, android.R.string.selectAll)
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                return when (item.itemId) {
                    MENU_QUOTE_NIMBUS -> {
                        val cm = view.context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val previousClip: ClipData? = runCatching { cm?.primaryClip }.getOrNull()
                        onCopyRequested?.invoke()
                        val selectedText = runCatching {
                            cm?.primaryClip?.getItemAt(0)?.coerceToText(view.context)?.toString()
                        }.getOrNull()?.trim().orEmpty()
                        if (previousClip != null && cm != null) {
                            runCatching { cm.setPrimaryClip(previousClip) }
                        }
                        if (selectedText.isNotEmpty()) {
                            onQuoteSelected(selectedText)
                        }
                        mode.finish()
                        true
                    }
                    MENU_COPY -> {
                        onCopyRequested?.invoke()
                        mode.finish()
                        true
                    }
                    MENU_SELECT_ALL -> {
                        onSelectAllRequested?.invoke()
                        true
                    }
                    else -> false
                }
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                if (actionMode === mode) {
                    actionMode = null
                    status = TextToolbarStatus.Hidden
                }
            }

            override fun onGetContentRect(mode: ActionMode, view: View, outRect: android.graphics.Rect) {
                outRect.set(
                    rect.left.toInt(),
                    rect.top.toInt(),
                    rect.right.toInt(),
                    rect.bottom.toInt()
                )
            }
        }
        status = TextToolbarStatus.Shown
        actionMode = view.startActionMode(callback, ActionMode.TYPE_FLOATING)
    }

    override fun hide() {
        status = TextToolbarStatus.Hidden
        actionMode?.finish()
        actionMode = null
    }

    companion object {
        private const val MENU_QUOTE_NIMBUS = 1001
        private const val MENU_COPY = 1002
        private const val MENU_SELECT_ALL = 1003
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String
) {
    val clipboardManager = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = language.ifBlank { "Код" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(code))
                        copied = true
                    }
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = "Копировать код",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (copied) "Скопировано" else "Копировать",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Text(
                    text = code,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

private val NUMBERED_LIST_REGEX = Regex("^(\\s*)(\\d+)\\.\\s+(.*)$")
private val BULLET_LIST_REGEX = Regex("^(\\s*)[-*+]\\s+(.*)$")
private val HEADING_REGEX = Regex("^(#{1,6})\\s+(.*)$")

private fun parseMarkdownBlocks(input: String): List<MarkdownBlock> {
    if (input.isBlank()) return emptyList()
    val lines = input.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraphBuffer = mutableListOf<String>()
    val quoteBuffer = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(paragraphBuffer.joinToString("\n")))
            paragraphBuffer.clear()
        }
    }

    fun flushQuote() {
        if (quoteBuffer.isNotEmpty()) {
            blocks.add(MarkdownBlock.Blockquote(quoteBuffer.joinToString("\n")))
            quoteBuffer.clear()
        }
    }

    var i = 0
    while (i < lines.size) {
        val rawLine = lines[i]
        val trimmed = rawLine.trim()

        if (trimmed.startsWith("```")) {
            flushParagraph()
            flushQuote()
            val language = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            blocks.add(
                MarkdownBlock.CodeBlock(
                    language = language,
                    code = codeLines.joinToString("\n")
                )
            )
            i++
            continue
        }

        if (trimmed.isEmpty()) {
            flushParagraph()
            flushQuote()
            i++
            continue
        }

        if (trimmed.startsWith(">")) {
            flushParagraph()
            quoteBuffer.add(trimmed.removePrefix(">").trimStart())
            i++
            continue
        } else {
            flushQuote()
        }

        val headingMatch = HEADING_REGEX.matchEntire(trimmed)
        if (headingMatch != null) {
            flushParagraph()
            val level = headingMatch.groupValues[1].length
            val text = headingMatch.groupValues[2].trim()
            blocks.add(MarkdownBlock.Heading(level = level, text = text))
            i++
            continue
        }

        val bulletMatch = BULLET_LIST_REGEX.matchEntire(rawLine)
        if (bulletMatch != null) {
            flushParagraph()
            val indent = (bulletMatch.groupValues[1].length / 2).coerceAtMost(3)
            blocks.add(MarkdownBlock.BulletItem(text = bulletMatch.groupValues[2], indentLevel = indent))
            i++
            continue
        }

        val numberedMatch = NUMBERED_LIST_REGEX.matchEntire(rawLine)
        if (numberedMatch != null) {
            flushParagraph()
            val indent = (numberedMatch.groupValues[1].length / 2).coerceAtMost(3)
            blocks.add(
                MarkdownBlock.NumberedItem(
                    number = numberedMatch.groupValues[2],
                    text = numberedMatch.groupValues[3],
                    indentLevel = indent
                )
            )
            i++
            continue
        }

        paragraphBuffer.add(rawLine)
        i++
    }

    flushParagraph()
    flushQuote()
    return blocks
}

private fun cleanLinkDisplayLabel(
    label: String,
    resolvedUrl: String,
    preserveTrailingSlash: Boolean = false
): String {
    val trimmed = label.trim()
    val isRawUrlLabel = trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("http://", ignoreCase = true)
    if (!isRawUrlLabel) return trimmed
    val hadTrailingSlash = trimmed.endsWith("/")
    return runCatching {
        val uri = Uri.parse(if (trimmed.contains("google.com/url") || trimmed.contains("google.com/search")) resolvedUrl else trimmed)
        val host = uri.host?.removePrefix("www.").orEmpty()
        val rawPath = uri.encodedPath.orEmpty()
        val path = if (preserveTrailingSlash && hadTrailingSlash) rawPath else rawPath.trimEnd('/')
        if (host.isNotBlank()) {
            val combined = if (path.isNotBlank() && path != "/") "$host$path" else if (preserveTrailingSlash && hadTrailingSlash) "$host/" else host
            if (combined.length > 56) combined.take(53) + "…" else combined
        } else {
            val stripped = trimmed.removePrefix("https://").removePrefix("http://")
            if (preserveTrailingSlash && hadTrailingSlash) stripped else stripped.trimEnd('/')
        }
    }.getOrDefault(
        trimmed.removePrefix("https://").removePrefix("http://").let {
            if (preserveTrailingSlash && hadTrailingSlash) it else it.trimEnd('/')
        }
    )
}

private val ESCAPED_MD_LINK_REGEX = Regex("""\\\[([^\]]+)\\\]\s*\\?\((https?://(?:[^\s()]+|\([^\s()]*\))+)\\?\)""")

private data class ParsedMdLink(
    val label: String,
    val rawUrl: String,
    val resolvedUrl: String,
    val endIdx: Int
)

private fun extractLinkDestination(rawInsideParens: String): String? {
    val trimmed = rawInsideParens.trim()
    if (trimmed.isEmpty()) return null
    val candidate = if (trimmed.startsWith("<")) {
        val closeAngle = trimmed.indexOf('>')
        if (closeAngle > 1) trimmed.substring(1, closeAngle).trim() else trimmed.removePrefix("<").removeSuffix(">").trim()
    } else {
        // Strip optional title after whitespace: (https://example.com "Title")
        val wsIdx = trimmed.indexOfFirst { it.isWhitespace() }
        if (wsIdx > 0) trimmed.substring(0, wsIdx).trim() else trimmed
    }
    if (candidate.startsWith("https://", ignoreCase = true) ||
        candidate.startsWith("http://", ignoreCase = true) ||
        candidate.startsWith("mailto:", ignoreCase = true) ||
        candidate.startsWith("tel:", ignoreCase = true)
    ) {
        return candidate
    }
    return null
}

private fun tryParseMarkdownLink(text: String, startIdx: Int): ParsedMdLink? {
    val n = text.length
    if (startIdx >= n || text[startIdx] != '[') return null
    val closeBracket = findBalancedBracketEnd(text, startIdx)
    if (closeBracket == -1 || closeBracket + 1 >= n) return null
    val label = text.substring(startIdx + 1, closeBracket)
    var afterBracket = closeBracket + 1
    while (afterBracket < n && (text[afterBracket] == ' ' || text[afterBracket] == '\t' || text[afterBracket] == '\n' || text[afterBracket] == '\r')) {
        afterBracket++
    }
    var rawUrl: String? = null
    var endIdx = -1
    if (afterBracket < n && text[afterBracket] == '(') {
        val closeParen = findBalancedParenEnd(text, afterBracket)
        if (closeParen != -1) {
            val dest = extractLinkDestination(text.substring(afterBracket + 1, closeParen))
            if (dest != null) {
                rawUrl = dest
                endIdx = closeParen + 1
            }
        }
    } else if (afterBracket < n && text[afterBracket] == '[') {
        val closeBracket2 = text.indexOf(']', afterBracket + 1)
        if (closeBracket2 != -1) {
            val dest = extractLinkDestination(text.substring(afterBracket + 1, closeBracket2))
            if (dest != null) {
                rawUrl = dest
                endIdx = closeBracket2 + 1
            }
        }
    }
    if (rawUrl == null || endIdx == -1) return null
    return ParsedMdLink(
        label = label,
        rawUrl = rawUrl,
        resolvedUrl = unwrapGoogleRedirectUrl(rawUrl),
        endIdx = endIdx
    )
}

private fun AnnotatedString.Builder.appendInlineCodeSpan(
    codeContent: String,
    codeBg: Color,
    codeFg: Color,
    linkColor: Color
) {
    val baseStyle = SpanStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.5.sp,
        background = codeBg,
        color = codeFg
    )
    val linkStyle = SpanStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.5.sp,
        background = codeBg,
        color = linkColor,
        textDecoration = TextDecoration.Underline
    )
    withStyle(baseStyle) {
        append(" ")
        var i = 0
        val len = codeContent.length
        while (i < len) {
            if (codeContent[i] == '[') {
                val parsed = tryParseMarkdownLink(codeContent, i)
                if (parsed != null) {
                    val followedByNonWs = parsed.endIdx < len && !codeContent[parsed.endIdx].isWhitespace()
                    withLink(
                        LinkAnnotation.Url(
                            url = parsed.resolvedUrl,
                            styles = TextLinkStyles(style = linkStyle)
                        )
                    ) {
                        append(
                            cleanLinkDisplayLabel(
                                label = parsed.label,
                                resolvedUrl = parsed.resolvedUrl,
                                preserveTrailingSlash = followedByNonWs
                            )
                        )
                    }
                    i = parsed.endIdx
                    continue
                }
            }
            append(codeContent[i])
            i++
        }
        append(" ")
    }
}

private fun findBalancedBracketEnd(text: String, openIdx: Int): Int {
    var depth = 0
    var i = openIdx
    while (i < text.length) {
        when (text[i]) {
            '\\' -> i += 1
            '[' -> depth++
            ']' -> {
                depth--
                if (depth == 0) return i
            }
        }
        i++
    }
    return -1
}

private fun parseInlineMarkdown(
    rawText: String,
    codeBg: Color,
    codeFg: Color,
    linkColor: Color
): AnnotatedString {
    val text = rawText
        .replace(ESCAPED_MD_LINK_REGEX, "[$1]($2)")
        .replace("\\[", "[")
        .replace("\\]", "]")
    return buildAnnotatedString {
        var idx = 0
        val n = text.length

        while (idx < n) {
            // Inline code: `code` / ``code`` (also unwraps Gemini auto-linked `[label](url)` inside backticks)
            if (text[idx] == '`') {
                var tickCount = 0
                while (idx + tickCount < n && text[idx + tickCount] == '`') {
                    tickCount++
                }
                val delimiter = "`".repeat(tickCount)
                val end = text.indexOf(delimiter, idx + tickCount)
                if (end != -1) {
                    val rawCode = text.substring(idx + tickCount, end)
                    val codeContent = if (tickCount >= 2 && rawCode.length >= 2 &&
                        rawCode.startsWith(' ') && rawCode.endsWith(' ') && rawCode.isNotBlank()
                    ) {
                        rawCode.substring(1, rawCode.length - 1)
                    } else {
                        rawCode
                    }
                    appendInlineCodeSpan(
                        codeContent = codeContent,
                        codeBg = codeBg,
                        codeFg = codeFg,
                        linkColor = linkColor
                    )
                    idx = end + tickCount
                    continue
                }
            }

            // Bold: **text**
            if (idx + 1 < n && text[idx] == '*' && text[idx + 1] == '*') {
                val end = text.indexOf("**", idx + 2)
                if (end != -1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append(
                            parseInlineMarkdown(
                                rawText = text.substring(idx + 2, end),
                                codeBg = codeBg,
                                codeFg = codeFg,
                                linkColor = linkColor
                            )
                        )
                    }
                    idx = end + 2
                    continue
                }
            }

            // Strikethrough: ~~text~~
            if (idx + 1 < n && text[idx] == '~' && text[idx + 1] == '~') {
                val end = text.indexOf("~~", idx + 2)
                if (end != -1) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        append(
                            parseInlineMarkdown(
                                rawText = text.substring(idx + 2, end),
                                codeBg = codeBg,
                                codeFg = codeFg,
                                linkColor = linkColor
                            )
                        )
                    }
                    idx = end + 2
                    continue
                }
            }

            // Italic: *text*
            if (text[idx] == '*' && (idx + 1 >= n || text[idx + 1] != '*')) {
                val end = text.indexOf('*', idx + 1)
                if (end != -1 && end > idx + 1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(
                            parseInlineMarkdown(
                                rawText = text.substring(idx + 1, end),
                                codeBg = codeBg,
                                codeFg = codeFg,
                                linkColor = linkColor
                            )
                        )
                    }
                    idx = end + 1
                    continue
                }
            }

            // Markdown link: [label](url), [label] (url), or [label][url] (supports nested brackets, <url>, and balanced parens)
            if (text[idx] == '[') {
                val parsed = tryParseMarkdownLink(text, idx)
                if (parsed != null) {
                    val followedByNonWs = parsed.endIdx < n && !text[parsed.endIdx].isWhitespace()
                    withLink(
                        LinkAnnotation.Url(
                            url = parsed.resolvedUrl,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline
                                )
                            )
                        )
                    ) {
                        append(
                            cleanLinkDisplayLabel(
                                label = parsed.label,
                                resolvedUrl = parsed.resolvedUrl,
                                preserveTrailingSlash = followedByNonWs
                            )
                        )
                    }

                    var nextIdx = parsed.endIdx
                    while (true) {
                        var look = nextIdx
                        while (look < n && (text[look] == ' ' || text[look] == '\t')) {
                            look++
                        }
                        if (look < n && text[look] == '(') {
                            val dupEnd = findBalancedParenEnd(text, look)
                            if (dupEnd != -1) {
                                val dupUrl = extractLinkDestination(text.substring(look + 1, dupEnd))
                                if (dupUrl != null && (dupUrl == parsed.rawUrl || unwrapGoogleRedirectUrl(dupUrl) == parsed.resolvedUrl)) {
                                    nextIdx = dupEnd + 1
                                    continue
                                }
                            }
                        } else if (look < n && text[look] == '[') {
                            val dupEnd = text.indexOf(']', look + 1)
                            if (dupEnd != -1) {
                                val dupUrl = extractLinkDestination(text.substring(look + 1, dupEnd))
                                if (dupUrl != null && (dupUrl == parsed.rawUrl || unwrapGoogleRedirectUrl(dupUrl) == parsed.resolvedUrl)) {
                                    nextIdx = dupEnd + 1
                                    continue
                                }
                            }
                        }
                        break
                    }

                    idx = nextIdx
                    continue
                }
            }

            // Bare URL: https://... or http://... (preserves balanced parens/brackets inside URLs)
            if (text.startsWith("https://", idx, ignoreCase = true) ||
                text.startsWith("http://", idx, ignoreCase = true)
            ) {
                var end = idx
                while (end < n && !text[end].isWhitespace() &&
                    text[end] !in charArrayOf('<', '>', '"', '\'', '`', '«', '»', '“', '”', '‘', '’')
                ) {
                    end++
                }
                while (end > idx) {
                    val last = text[end - 1]
                    val slice = text.substring(idx, end)
                    val shouldTrim = when (last) {
                        '.', ',', ';', ':', '!', '?' -> true
                        ')' -> slice.count { it == ')' } > slice.count { it == '(' }
                        ']' -> slice.count { it == ']' } > slice.count { it == '[' }
                        '}' -> slice.count { it == '}' } > slice.count { it == '{' }
                        else -> false
                    }
                    if (shouldTrim) end-- else break
                }
                val rawUrl = text.substring(idx, end)
                if (rawUrl.length > 10) {
                    val resolvedUrl = unwrapGoogleRedirectUrl(rawUrl)
                    withLink(
                        LinkAnnotation.Url(
                            url = resolvedUrl,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline
                                )
                            )
                        )
                    ) {
                        append(resolvedUrl)
                    }
                    idx = end
                    continue
                }
            }

            append(text[idx])
            idx++
        }
    }
}

private fun findBalancedParenEnd(text: String, openParenIdx: Int): Int {
    var depth = 1
    var inAngle = false
    var p = openParenIdx + 1
    while (p < text.length) {
        when (val ch = text[p]) {
            '\n', '\r' -> return -1
            '\\' -> p += 1
            '<' -> if (!inAngle) inAngle = true
            '>' -> if (inAngle) inAngle = false
            '(' -> if (!inAngle) depth++
            ')' -> if (!inAngle) {
                depth--
                if (depth == 0) return p
            }
        }
        p++
    }
    return -1
}

fun unwrapGoogleRedirectUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    return runCatching {
        val uri = Uri.parse(trimmed)
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path?.lowercase().orEmpty()
        if ((host == "google.com" || host.endsWith(".google.com")) &&
            (path == "/search" || path == "/url")
        ) {
            val inner = uri.getQueryParameter("q")?.trim()
                ?: uri.getQueryParameter("url")?.trim()
            if (!inner.isNullOrBlank()) {
                when {
                    inner.startsWith("https://", true) || inner.startsWith("http://", true) -> return inner
                    inner.matches(Regex("""^[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}(/.*)?$""")) -> return "https://$inner"
                }
            }
        }
        trimmed
    }.getOrDefault(trimmed)
}
