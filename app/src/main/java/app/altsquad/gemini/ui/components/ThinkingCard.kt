package app.altsquad.gemini.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.altsquad.gemini.data.TaskStep
import app.altsquad.gemini.ui.theme.ExpressiveSpatialSpring
import app.altsquad.gemini.ui.theme.expressiveSpatialSpring

fun resolveReasoningActionIcon(text: String, url: String? = null): ImageVector {
    val hay = "${text.lowercase()} ${url.orEmpty().lowercase()}"
    return when {
        hay.contains("search") || hay.contains("поиск") || hay.contains("ищу") ||
            hay.contains("запрос") || hay.contains("google") || hay.contains("найти") -> Icons.Rounded.Search
        hay.contains("gmail") || hay.contains("mail") || hay.contains("почт") ||
            hay.contains("письм") || hay.contains("email") -> Icons.Rounded.Email
        hay.contains("calendar") || hay.contains("календар") || hay.contains("встреч") ||
            hay.contains("событ") || hay.contains("расписан") -> Icons.Rounded.Event
        hay.contains("bash") || hay.contains("terminal") || hay.contains("shell") ||
            hay.contains("команд") || hay.contains("выполн") || hay.contains("консол") -> Icons.Rounded.Terminal
        hay.contains("code") || hay.contains("python") || hay.contains("kotlin") ||
            hay.contains("script") || hay.contains("скрипт") || hay.contains("код") ||
            hay.contains("github") || hay.contains("git") -> Icons.Rounded.Code
        hay.contains("image") || hay.contains("photo") || hay.contains("фото") ||
            hay.contains("изображ") || hay.contains("картин") || hay.contains("рису") -> Icons.Rounded.Image
        hay.contains("video") || hay.contains("youtube") || hay.contains("видео") ||
            hay.contains("ролик") -> Icons.Rounded.PlayCircle
        hay.contains("music") || hay.contains("audio") || hay.contains("музык") ||
            hay.contains("аудио") || hay.contains("трек") -> Icons.Rounded.MusicNote
        hay.contains("drive") || hay.contains("file") || hay.contains("файл") ||
            hay.contains("документ") || hay.contains("pdf") || hay.contains("таблиц") ||
            hay.contains("заметк") -> Icons.Rounded.Description
        !url.isNullOrBlank() || hay.contains("http") || hay.contains("browser") ||
            hay.contains("браузер") || hay.contains("сайт") || hay.contains("страниц") ||
            hay.contains("откры") -> Icons.Rounded.Language
        hay.contains("tool") || hay.contains("инструмент") || hay.contains("настрой") ||
            hay.contains("провер") || hay.contains("анализ") -> Icons.Rounded.Build
        else -> Icons.Rounded.AutoAwesome
    }
}

private data class ThoughtSection(
    val heading: String?,
    val body: String
)

private val HEADING_ONLY_REGEX = Regex("^\\*\\*(.+?)\\*\\*:?$")
private val INLINE_BOLD_OR_CODE_REGEX = Regex("(\\*\\*.+?\\*\\*|`[^`]+`)")

private fun parseThoughtSections(raw: String): List<ThoughtSection> {
    val lines = raw.trim().lines()
    val sections = mutableListOf<ThoughtSection>()
    var currentHeading: String? = null
    val bodyBuf = StringBuilder()

    fun flush() {
        val body = bodyBuf.toString().trim()
        if (!currentHeading.isNullOrBlank() || body.isNotBlank()) {
            sections.add(ThoughtSection(currentHeading, body))
        }
        currentHeading = null
        bodyBuf.clear()
    }

    for (line in lines) {
        val trimmed = line.trim()
        val match = HEADING_ONLY_REGEX.matchEntire(trimmed)
        if (match != null) {
            flush()
            currentHeading = match.groupValues[1].trim()
        } else {
            if (bodyBuf.isNotEmpty()) bodyBuf.append('\n')
            bodyBuf.append(line)
        }
    }
    flush()
    return sections
}

@Composable
fun ThinkingCard(
    thoughts: String,
    isStreaming: Boolean,
    defaultExpanded: Boolean = false,
    taskSteps: List<TaskStep> = emptyList(),
    taskStatus: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var expanded by rememberSaveable(defaultExpanded) { mutableStateOf(defaultExpanded) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = ExpressiveSpatialSpring,
        label = "thinking_chevron_rotation"
    )

    val sections = remember(thoughts) { parseThoughtSections(thoughts) }
    val actionCount = taskSteps.size + sections.count { !it.heading.isNullOrBlank() }
    val headerLabel = when {
        isStreaming && !taskStatus.isNullOrBlank() -> taskStatus
        isStreaming -> "Думаю..."
        actionCount > 0 -> "Размышления · $actionCount"
        else -> "Размышления"
    }

    val shape = RoundedCornerShape(20.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .animateContentSize(animationSpec = expressiveSpatialSpring<IntSize>()),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        NimbusHaptics.tick(context)
                        expanded = !expanded
                    }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isStreaming) {
                    GeminiOfficialSparkle(
                        size = 18.dp,
                        isAnimating = true
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Свернуть" else "Развернуть",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation)
                )
            }

            if (expanded && (thoughts.isNotBlank() || taskSteps.isNotEmpty())) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (taskSteps.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            taskSteps.forEach { step ->
                                val actionIcon = resolveReasoningActionIcon(
                                    text = "${step.status} ${step.title}",
                                    url = step.url
                                )
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = actionIcon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            if (step.status.isNotBlank() && !step.status.equals(step.title, ignoreCase = true)) {
                                                Text(
                                                    text = step.status,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = step.title.ifBlank { step.url ?: "Действие" },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    sections.forEach { section ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!section.heading.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = resolveReasoningActionIcon(section.heading),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = section.heading,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            if (section.body.isNotBlank()) {
                                val formatted = remember(section.body) {
                                    buildAnnotatedString {
                                        var lastIdx = 0
                                        for (m in INLINE_BOLD_OR_CODE_REGEX.findAll(section.body)) {
                                            if (m.range.first > lastIdx) {
                                                append(section.body.substring(lastIdx, m.range.first))
                                            }
                                            val token = m.value
                                            if (token.startsWith("**") && token.endsWith("**") && token.length > 4) {
                                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                                                    append(token.substring(2, token.length - 2))
                                                }
                                            } else if (token.startsWith("`") && token.endsWith("`") && token.length > 2) {
                                                withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) {
                                                    append(token.substring(1, token.length - 1))
                                                }
                                            } else {
                                                append(token)
                                            }
                                            lastIdx = m.range.last + 1
                                        }
                                        if (lastIdx < section.body.length) {
                                            append(section.body.substring(lastIdx))
                                        }
                                    }
                                }
                                Text(
                                    text = formatted,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
