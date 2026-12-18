package app.altsquad.gemini.ui.components

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.altsquad.gemini.data.CanvasArtifact
import kotlinx.coroutines.delay

private fun cleanCanvasCode(raw: String): String {
    var result = raw.trim()
    val leadingFence = Regex("""^```[a-zA-Z0-9_+-]*[ \t]*\r?\n""")
    result = leadingFence.replaceFirst(result, "")
    val trailingFence = Regex("""\r?\n```[ \t]*$""")
    result = trailingFence.replaceFirst(result, "")
    if (result.startsWith("```")) {
        result = result.removePrefix("```").trimStart('\r', '\n')
    }
    if (result.endsWith("```")) {
        result = result.removeSuffix("```").trimEnd('\r', '\n')
    }
    return result.trimEnd()
}

@Composable
fun CanvasPreviewCard(
    artifact: CanvasArtifact,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(20.dp)
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .clickable(onClick = onOpen)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = artifact.title.ifBlank { "Документ Canvas" },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ) {
                        Text(
                            text = artifact.language.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            FilledTonalButton(
                onClick = onOpen,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Открыть Canvas",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CanvasViewerSheet(
    artifact: CanvasArtifact,
    onDismiss: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    val cleanCode = remember(artifact.content) { cleanCanvasCode(artifact.content) }
    val lang = artifact.language.trim().lowercase()
    val trimmedClean = cleanCode.trim()
    val isWebRenderable = lang == "html" ||
        lang == "htm" ||
        lang == "svg" ||
        trimmedClean.startsWith("<!DOCTYPE", ignoreCase = true) ||
        trimmedClean.startsWith("<html", ignoreCase = true) ||
        trimmedClean.startsWith("<svg", ignoreCase = true)
    val hasPreview = isWebRenderable || lang == "markdown" || lang == "md" || lang == "txt" || lang == "text" || lang == "plaintext"

    var selectedTab by remember(artifact) { mutableIntStateOf(0) }
    var reloadNonce by remember(artifact) { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800L)
            copied = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = artifact.title.ifBlank { "Canvas" },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = artifact.language.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (hasPreview) {
                        IconButton(
                            onClick = {
                                selectedTab = 0
                                reloadNonce++
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Перезагрузить Canvas",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Закрыть Canvas",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (hasPreview) {
                    val tabs = listOf(
                        "Предпросмотр" to Icons.Rounded.Visibility,
                        "Код" to Icons.Rounded.Code
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        tabs.forEachIndexed { index, (label, icon) ->
                            SegmentedButton(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                                icon = {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (hasPreview && selectedTab == 0) {
                        CanvasPreviewTab(
                            content = cleanCode,
                            lang = lang,
                            isWebRenderable = isWebRenderable,
                            reloadNonce = reloadNonce,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        CanvasCodeTab(
                            content = cleanCode,
                            copied = copied,
                            onCopy = {
                                clipboardManager.setText(AnnotatedString(cleanCode))
                                copied = true
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

private fun buildResponsiveCanvasHtml(raw: String, lang: String): String {
    val trimmed = raw.trim()
    val viewportMeta = """<meta name="viewport" content="width=device-width, initial-scale=1.0">"""

    if (lang == "svg" || (trimmed.startsWith("<svg", ignoreCase = true) && !trimmed.contains("<html", ignoreCase = true))) {
        return """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8">
            $viewportMeta
            <style>
              :root { color-scheme: light dark; }
              html, body {
                margin: 0;
                padding: 16px;
                width: 100%;
                min-height: 100vh;
                box-sizing: border-box;
                display: flex;
                align-items: center;
                justify-content: center;
                background: transparent;
              }
              svg { max-width: 100%; height: auto; }
            </style>
            </head>
            <body>$trimmed</body>
            </html>
        """.trimIndent()
    }

    val hasHtmlRoot = trimmed.contains("<!DOCTYPE", ignoreCase = true) ||
        trimmed.contains("<html", ignoreCase = true)

    if (!hasHtmlRoot) {
        return """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8">
            $viewportMeta
            <style>
              :root { color-scheme: light dark; }
              html, body {
                margin: 0;
                padding: 16px;
                width: 100%;
                min-height: 100vh;
                box-sizing: border-box;
                font-family: system-ui, -apple-system, Roboto, sans-serif;
              }
            </style>
            </head>
            <body>$trimmed</body>
            </html>
        """.trimIndent()
    }

    val hasViewport = Regex(
        """<meta\s+[^>]*name\s*=\s*["']viewport["']""",
        RegexOption.IGNORE_CASE
    ).containsMatchIn(trimmed)

    if (hasViewport) {
        return trimmed
    }

    val headRegex = Regex("""<head[^>]*>""", RegexOption.IGNORE_CASE)
    val headMatch = headRegex.find(trimmed)
    if (headMatch != null) {
        val insertIndex = headMatch.range.last + 1
        return trimmed.substring(0, insertIndex) + "\n$viewportMeta" + trimmed.substring(insertIndex)
    }

    val htmlRegex = Regex("""<html[^>]*>""", RegexOption.IGNORE_CASE)
    val htmlMatch = htmlRegex.find(trimmed)
    if (htmlMatch != null) {
        val insertIndex = htmlMatch.range.last + 1
        return trimmed.substring(0, insertIndex) + "\n<head>$viewportMeta</head>" + trimmed.substring(insertIndex)
    }

    return "$viewportMeta\n$trimmed"
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CanvasPreviewTab(
    content: String,
    lang: String,
    isWebRenderable: Boolean,
    reloadNonce: Int,
    modifier: Modifier = Modifier
) {
    val containerShape = RoundedCornerShape(20.dp)
    Surface(
        shape = containerShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.clip(containerShape)
    ) {
        if (isWebRenderable) {
            val htmlData = remember(content, lang) {
                buildResponsiveCanvasHtml(content, lang)
            }
            val loadKey = "$reloadNonce:${htmlData.hashCode()}:${htmlData.length}"

            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(AndroidColor.TRANSPARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        webViewClient = WebViewClient()
                        webChromeClient = WebChromeClient()
                        tag = loadKey
                        loadDataWithBaseURL("https://gemini.google.com/", htmlData, "text/html", "UTF-8", null)
                    }
                },
                update = { webView ->
                    val currentTag = webView.tag as? String
                    if (currentTag != loadKey) {
                        webView.tag = loadKey
                        webView.loadDataWithBaseURL("https://gemini.google.com/", htmlData, "text/html", "UTF-8", null)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else if (lang == "markdown" || lang == "md") {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                MarkdownRenderer(content = content)
            }
        } else if (lang == "txt" || lang == "text" || lang == "plaintext") {
            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    Text(
                        text = content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun CanvasCodeTab(
    content: String,
    copied: Boolean,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            SelectionContainer {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(14.dp)
                ) {
                    Text(
                        text = content,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        FilledTonalButton(
            onClick = onCopy,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (copied) "Скопировано" else "Копировать код",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}
