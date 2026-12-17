package app.altsquad.gemini.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DesktopWindows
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
            hay.contains("команд") || hay.contains("консол") || hay.contains("выполн") -> Icons.Rounded.Terminal
        hay.contains("провер") || hay.contains("изуч") || hay.contains("читаю") ||
            hay.contains("нахож") || hay.contains("обновл") || hay.contains("удален") ||
            hay.contains("добавлен") || hay.contains("увелич") || hay.contains(".kt") ||
            hay.contains(".xml") || hay.contains(".json") || hay.contains("screen") -> Icons.Rounded.DesktopWindows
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
            hay.contains("анализ") -> Icons.Rounded.Build
        else -> Icons.Rounded.AutoAwesome
    }
}

private data class TimelineEntry(
    val text: String,
    val subtitle: String? = null,
    val icon: ImageVector? = null
)

private val HEADING_ONLY_REGEX = Regex("^\\*\\*(.+?)\\*\\*:?$")

private fun looksLikeToolAction(line: String): Boolean {
    val l = line.lowercase()
    return l.contains("провер") || l.contains("ищу") || l.contains("нахож") ||
        l.contains("читаю") || l.contains("изуч") || l.contains("обновл") ||
        l.contains("удален") || l.contains("добавл") || l.contains("поиск") ||
        l.contains("выполн") || l.contains("откры") || l.contains("созда") ||
        l.contains("анализ") || l.contains("почт") || l.contains("календар") ||
        l.contains("файлов") || l.contains("файл") || l.contains(".kt") ||
        l.contains(".xml") || l.contains("search") || l.contains("read") ||
        l.contains("check") || l.contains("update") || l.contains("fetch")
}

private fun buildTimelineEntries(
    thoughts: String,
    taskSteps: List<TaskStep>
): List<TimelineEntry> {
    val out = mutableListOf<TimelineEntry>()
    val seen = LinkedHashSet<String>()

    fun addUnique(entry: TimelineEntry) {
        val norm = entry.text.trim().lowercase()
        if (norm.isEmpty()) return
        if (seen.add(norm)) {
            out.add(entry)
        }
    }

    for (step in taskSteps) {
        val title = step.title.ifBlank { step.url ?: "Действие" }.trim()
        val status = step.status.trim().takeIf { it.isNotBlank() && !it.equals(title, ignoreCase = true) }
        addUnique(
            TimelineEntry(
                text = title,
                subtitle = status,
                icon = resolveReasoningActionIcon("${step.status} ${step.title}", step.url)
            )
        )
    }

    val rawLines = thoughts.trim().lines()
    for (rawLine in rawLines) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) continue
        val headingMatch = HEADING_ONLY_REGEX.matchEntire(trimmed)
        if (headingMatch != null) {
            val heading = headingMatch.groupValues[1].trim()
            addUnique(
                TimelineEntry(
                    text = heading,
                    icon = resolveReasoningActionIcon(heading)
                )
            )
        } else {
            val cleaned = trimmed
                .removePrefix("- ")
                .removePrefix("* ")
                .replace("**", "")
                .trim()
            if (cleaned.isEmpty()) continue
            val isAction = looksLikeToolAction(cleaned)
            addUnique(
                TimelineEntry(
                    text = cleaned,
                    icon = if (isAction) resolveReasoningActionIcon(cleaned) else null
                )
            )
        }
    }
    return out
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

    val entries = remember(thoughts, taskSteps) { buildTimelineEntries(thoughts, taskSteps) }
    val headerLabel = when {
        isStreaming && !taskStatus.isNullOrBlank() -> taskStatus
        isStreaming -> "Думаю над вашим запросом..."
        entries.isNotEmpty() -> "Размышления · ${entries.size}"
        else -> "Размышления"
    }

    // Show live 3-step preview even when collapsed during streaming (matches official Gemini, borderless & no background)
    val isCompactPreview = !expanded && isStreaming && entries.isNotEmpty()
    val visibleEntries = when {
        expanded -> entries
        isCompactPreview -> entries.takeLast(3)
        else -> emptyList()
    }

    val shape = RoundedCornerShape(20.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .animateContentSize(animationSpec = expressiveSpatialSpring<IntSize>()),
        shape = shape,
        color = if (isCompactPreview) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (isCompactPreview) {
            null
        } else {
            BorderStroke(
                width = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    NimbusHaptics.tick(context)
                    expanded = !expanded
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isCompactPreview) 2.dp else 14.dp,
                        vertical = if (isCompactPreview) 8.dp else 11.dp
                    ),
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
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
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

            if (visibleEntries.isNotEmpty()) {
                val railColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (isCompactPreview) 0.dp else 12.dp,
                            end = if (isCompactPreview) 2.dp else 14.dp,
                            bottom = if (isCompactPreview) 4.dp else 12.dp
                        )
                ) {
                    visibleEntries.forEachIndexed { idx, entry ->
                        val isLast = idx == visibleEntries.lastIndex
                        val isHighlighted = isStreaming && isLast
                        val textColor = if (isHighlighted) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        }
                        val iconTint = if (isHighlighted) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            // Vertical timeline rail + contextual action icon (official Gemini style)
                            Box(
                                modifier = Modifier
                                    .width(22.dp)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                // Continuous vertical rail connecting steps
                                if (!isLast || entry.icon == null) {
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .fillMaxHeight()
                                            .padding(
                                                top = if (entry.icon != null) 20.dp else 0.dp
                                            )
                                            .background(railColor)
                                    )
                                }
                                if (entry.icon != null) {
                                    Icon(
                                        imageVector = entry.icon,
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(16.dp)
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = if (isLast) 2.dp else 10.dp)
                            ) {
                                if (!entry.subtitle.isNullOrBlank()) {
                                    Text(
                                        text = entry.subtitle,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = entry.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = textColor,
                                    maxLines = if (expanded) 4 else 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (!expanded && entries.size > visibleEntries.size) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Ещё ${entries.size - visibleEntries.size} шагов — нажмите, чтобы раскрыть",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 32.dp)
                        )
                    }
                }
            }
        }
    }
}
