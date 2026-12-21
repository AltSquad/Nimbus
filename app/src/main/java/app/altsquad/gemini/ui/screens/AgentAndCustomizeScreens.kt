package app.altsquad.gemini.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.offset
import app.altsquad.gemini.data.AgentTurn
import app.altsquad.gemini.data.GeminiConnector
import app.altsquad.gemini.data.ManagedSkill
import app.altsquad.gemini.data.RecommendedSchedule
import app.altsquad.gemini.data.RecommendedSkill
import app.altsquad.gemini.ui.components.ChatHeaderContainer
import app.altsquad.gemini.ui.components.ChatHeaderStyle
import app.altsquad.gemini.ui.components.Hero3DBadge
import app.altsquad.gemini.ui.components.NimbusHaptics
import app.altsquad.gemini.ui.components.MarkdownRenderer
import app.altsquad.gemini.ui.theme.expressiveEffectsSpring
import androidx.compose.foundation.isSystemInDarkTheme
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AgentScreen(
    chatHeaderStyle: String = "GRADIENT",
    turns: List<AgentTurn>,
    recommendedTasks: List<RecommendedSchedule>,
    isLoading: Boolean,
    isStreaming: Boolean,
    streamingStatus: String?,
    replyQuote: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenScheduled: () -> Unit,
    onSetReplyQuote: (String?) -> Unit,
    onSendMessage: (String) -> Unit
) {
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var inputText by rememberSaveable { mutableStateOf("") }
    var wasAgentStreaming by remember { mutableStateOf(false) }
    val lastAssistantLen = turns.lastOrNull()?.assistantText?.length ?: 0
    LaunchedEffect(isStreaming, lastAssistantLen) {
        if (isStreaming && lastAssistantLen > 0) {
            NimbusHaptics.streamTick(context)
        }
        if (wasAgentStreaming && !isStreaming && lastAssistantLen > 0) {
            NimbusHaptics.responseComplete(context)
        }
        wasAgentStreaming = isStreaming
    }
    var showOverlay by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var selectedMessageForActions by remember { mutableStateOf<String?>(null) }
    val inputFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val triggerReply: (String) -> Unit = { quote ->
        onSetReplyQuote(quote.trim().take(180))
        runCatching { inputFocusRequester.requestFocus() }
        keyboardController?.show()
    }

    LaunchedEffect(turns.size, turns.lastOrNull()?.assistantText?.length) {
        if (turns.isNotEmpty()) {
            val targetIdx = (turns.size * 2).coerceAtLeast(0)
            runCatching { listState.animateScrollToItem(targetIdx) }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "agent_star")
    val starRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "star_rot"
    )
    val starPulse by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "star_pulse"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnimatedVisibility(visible = !replyQuote.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Reply,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = replyQuote.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onSetReplyQuote(null) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Убрать цитату",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = { Text("Спросить Gemini") },
                            shape = RoundedCornerShape(28.dp),
                            maxLines = 4,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(inputFocusRequester)
                        )
                        FilledIconButton(
                            onClick = {
                                val trimmed = inputText.trim()
                                if (trimmed.isNotBlank() && !isStreaming) {
                                    inputText = ""
                                    NimbusHaptics.send(context)
                                    onSendMessage(trimmed)
                                }
                            },
                            enabled = inputText.isNotBlank() && !isStreaming,
                            modifier = Modifier.size(48.dp)
                        ) {
                            if (isStreaming) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Отправить")
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            var agentHeaderHeightPx by remember { mutableIntStateOf(0) }
            val agentBackdropLayer = rememberGraphicsLayer()
            val density = LocalDensity.current
            val agentHeaderClearanceDp = remember(agentHeaderHeightPx, density) {
                val measured = with(density) { agentHeaderHeightPx.toDp() }
                if (agentHeaderHeightPx > 0) (measured - 24.dp).coerceAtLeast(92.dp) else 108.dp
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
            ) {
                val isAgentBlur = ChatHeaderStyle.fromString(chatHeaderStyle) == ChatHeaderStyle.PROGRESSIVE_BLUR
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            if (isAgentBlur && !agentBackdropLayer.isReleased) {
                                agentBackdropLayer.record {
                                    this@drawWithContent.drawContent()
                                }
                                drawLayer(agentBackdropLayer)
                            } else {
                                drawContent()
                            }
                        }
                ) {
                if (isLoading && turns.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = agentHeaderClearanceDp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (turns.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = agentHeaderClearanceDp)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Hero3DBadge(
                                modifier = Modifier.size(116.dp),
                                modelAssetPath = "models/gemini_star.binobj",
                                isActiveSpin = isStreaming || isLoading
                            )
                            Text(
                                text = "Gemini Agent",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Постоянный диалог с агентом: фоновые задачи, почта, календарь и ответы с цитированием.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = agentHeaderClearanceDp + 10.dp,
                            bottom = 12.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(turns, key = { it.requestId }) { turn ->
                            AgentTurnBubbles(
                                turn = turn,
                                onMessageClick = { msg -> selectedMessageForActions = msg },
                                onQuoteSelected = triggerReply,
                                onSwipeReply = triggerReply
                            )
                        }
                    }
                }
                }

                // Full-bleed overlaid header so agent messages scroll behind HUG / PROGRESSIVE_BLUR / GRADIENT
                ChatHeaderContainer(
                    style = ChatHeaderStyle.fromString(chatHeaderStyle),
                    backdropLayer = agentBackdropLayer,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .zIndex(10f)
                        .onSizeChanged { agentHeaderHeightPx = it.height }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(onClick = {
                            NimbusHaptics.tap(context)
                            onBack()
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                        }

                        Spacer(
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                        )

                        Box {
                            FilledTonalIconButton(onClick = {
                                NimbusHaptics.tap(context)
                                showOverflowMenu = true
                            }) {
                                Icon(Icons.Rounded.MoreHoriz, contentDescription = "Меню")
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Обновить историю") },
                                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onRefresh()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Запланированные задачи") },
                                    leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenScheduled()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating interactive 3D Gemini Star above top bar & chat content (zero clipping)
        if (!showOverlay) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .offset(y = (-34).dp)
                    .zIndex(20f),
                contentAlignment = Alignment.Center
            ) {
                Hero3DBadge(
                    modifier = Modifier.size(168.dp),
                    modelAssetPath = "models/gemini_star.binobj",
                    isActiveSpin = isStreaming || isLoading,
                    canvasScale = 1.95f,
                    onTap = { showOverlay = true }
                )
            }
        }

        // Full-screen Status & Recommended Tasks Overlay (tapping top star/status)
        AnimatedVisibility(
            visible = showOverlay,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Floating 3D Gemini Star rendered ABOVE all overlay content (zero clipping on pull/hop)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .offset(y = (-12).dp)
                            .zIndex(25f),
                        contentAlignment = Alignment.Center
                    ) {
                        Hero3DBadge(
                            modifier = Modifier.size(272.dp),
                            modelAssetPath = "models/gemini_star.binobj",
                            isActiveSpin = isStreaming || isLoading,
                            canvasScale = 2.05f
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalIconButton(onClick = {
                                NimbusHaptics.tap(context)
                                showOverlay = false
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Spacer(modifier = Modifier.height(132.dp))
                        Text(
                            text = "Gemini",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isStreaming) streamingStatus ?: "Обработка..." else "Готов к работе",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (recommendedTasks.isNotEmpty()) {
                        Text(
                            text = "Рекомендуемые",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(recommendedTasks, key = { it.title }) { rec ->
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            NimbusHaptics.send(context)
                                            showOverlay = false
                                            onSendMessage(rec.prompt)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Schedule,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = rec.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if (rec.description.isNotBlank()) {
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = rec.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    selectedMessageForActions?.let { msg ->
        AlertDialog(
            onDismissRequest = { selectedMessageForActions = null },
            title = { Text("Сообщение") },
            text = {
                Text(
                    text = msg,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(msg))
                        selectedMessageForActions = null
                    }
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Скопировать")
                }
            }
        )
    }
}

@Composable
private fun SwipeToReplyContainer(
    enabled: Boolean,
    swipeToRight: Boolean = false,
    onReply: () -> Unit,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val triggerThresholdPx = with(density) { 52.dp.toPx() }
    val maxSwipePx = with(density) { 78.dp.toPx() }
    var triggeredHaptic by remember { mutableStateOf(false) }

    val progress = (abs(offsetX.value) / triggerThresholdPx).coerceIn(0f, 1f)
    val badgeScale = 0.65f + (0.35f * progress)
    val reachedThreshold = progress >= 1f

    val showBadge = enabled && if (swipeToRight) offsetX.value > 1f else offsetX.value < -1f

    Box(modifier = Modifier.fillMaxWidth()) {
        if (showBadge) {
            Surface(
                shape = CircleShape,
                color = if (reachedThreshold) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                modifier = Modifier
                    .align(if (swipeToRight) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(
                        start = if (swipeToRight) 6.dp else 0.dp,
                        end = if (swipeToRight) 0.dp else 6.dp
                    )
                    .size(34.dp)
                    .scale(badgeScale)
                    .alpha(progress)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null,
                        tint = if (reachedThreshold) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .then(
                    if (enabled) {
                        Modifier.pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    val shouldReply = abs(offsetX.value) >= triggerThresholdPx
                                    triggeredHaptic = false
                                    scope.launch {
                                        offsetX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        )
                                    }
                                    if (shouldReply) {
                                        onReply()
                                    }
                                },
                                onDragCancel = {
                                    triggeredHaptic = false
                                    scope.launch {
                                        offsetX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        )
                                    }
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    val next = if (swipeToRight) {
                                        (offsetX.value + dragAmount * 0.85f).coerceIn(0f, maxSwipePx)
                                    } else {
                                        (offsetX.value + dragAmount * 0.85f).coerceIn(-maxSwipePx, 0f)
                                    }
                                    val active = if (swipeToRight) {
                                        next > 0f || offsetX.value > 0f
                                    } else {
                                        next < 0f || offsetX.value < 0f
                                    }
                                    if (active) {
                                        change.consume()
                                        if (abs(next) >= triggerThresholdPx && !triggeredHaptic) {
                                            triggeredHaptic = true
                                            NimbusHaptics.tick(context)
                                        } else if (abs(next) < triggerThresholdPx * 0.85f) {
                                            triggeredHaptic = false
                                        }
                                        scope.launch { offsetX.snapTo(next) }
                                    }
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            content()
        }
    }
}

@Composable
private fun AgentTurnBubbles(
    turn: AgentTurn,
    onMessageClick: (String) -> Unit,
    onQuoteSelected: (String) -> Unit,
    onSwipeReply: (String) -> Unit
) {
    val timeText = remember(turn.timestampMs) {
        if (turn.timestampMs > 0L) {
            SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()).format(Date(turn.timestampMs))
        } else ""
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (timeText.isNotBlank()) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (turn.userText.isNotBlank()) {
            SwipeToReplyContainer(
                enabled = true,
                onReply = { onSwipeReply(turn.userText) }
            ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!turn.quotedText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.widthIn(max = 260.dp)
                    ) {
                        Text(
                            text = turn.quotedText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .widthIn(max = 300.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onMessageClick(turn.userText) }
                ) {
                    Text(
                        text = turn.userText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
            }
        }

        if (turn.assistantText.isNotBlank() || turn.isStreaming) {
            SwipeToReplyContainer(
                enabled = turn.assistantText.isNotBlank() && !turn.isStreaming,
                swipeToRight = true,
                onReply = { onSwipeReply(turn.assistantText) }
            ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterStart
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 336.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (turn.assistantText.isBlank() && turn.isStreaming) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = "Думает...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            MarkdownRenderer(
                                content = turn.assistantText,
                                onQuoteSelected = onQuoteSelected,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizeChatsScreen(
    skills: List<ManagedSkill>,
    recommendedSkills: List<RecommendedSkill>,
    connectors: List<GeminiConnector>,
    isLoadingSkills: Boolean,
    isLoadingConnectors: Boolean,
    isGuestMode: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onToggleSkill: (String, Boolean) -> Unit,
    onAddRecommendedSkill: (String) -> Unit,
    onDeleteSkill: (String) -> Unit,
    onToggleConnector: (GeminiConnector, Boolean) -> Unit,
    onUseConnector: (GeminiConnector) -> Unit,
    onSignIn: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(1) } // 0=Поиск, 1=Коннекторы, 2=Навыки
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSearch by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!isGuestMode) {
            onRefresh()
        }
    }

    val isLoading = isLoadingSkills || isLoadingConnectors
    val installedSkillNames = remember(skills) { skills.map { it.name.lowercase() }.toSet() }
    val installedSkillIds = remember(skills) { skills.map { it.id.lowercase() }.toSet() }
    val availableSkills = remember(skills, recommendedSkills) {
        recommendedSkills.filter { rec ->
            rec.id.lowercase() !in installedSkillIds && rec.id.lowercase() !in installedSkillNames
        }
    }

    val filteredConnectors = remember(connectors, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) connectors
        else connectors.filter {
            it.name.lowercase().contains(q) ||
                it.description.lowercase().contains(q) ||
                it.category.lowercase().contains(q)
        }
    }
    val installedConnectors = remember(filteredConnectors) { filteredConnectors.filter { it.isInstalled } }
    val availableConnectors = remember(filteredConnectors) { filteredConnectors.filterNot { it.isInstalled } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Настройка чатов",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    if (!isGuestMode) {
                        IconButton(onClick = { showSearch = !showSearch }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Поиск")
                        }
                        IconButton(onClick = onRefresh, enabled = !isLoading) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Обновить")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        if (isGuestMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = "Войдите в аккаунт Google",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Коннекторы и навыки синхронизируются с вашим аккаунтом Gemini.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onSignIn) { Text("Войти") }
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Segmented Tabs: Поиск / Коннекторы / Навыки
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Поиск", "Коннекторы", "Навыки").forEachIndexed { idx, label ->
                    FilterChip(
                        selected = selectedTab == idx,
                        onClick = { if (selectedTab != idx) NimbusHaptics.tick(context); selectedTab = idx },
                        label = { Text(label, maxLines = 1, softWrap = false) }
                    )
                }
            }

            AnimatedVisibility(visible = showSearch || selectedTab == 0) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Поиск коннекторов и навыков") },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Очистить")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            if (isLoading && connectors.isEmpty() && skills.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                when (selectedTab) {
                    0 -> DiscoverTabContent(
                        connectors = filteredConnectors,
                        availableSkills = availableSkills.filter {
                            val q = searchQuery.trim().lowercase()
                            q.isEmpty() || it.name.lowercase().contains(q) || it.description.lowercase().contains(q)
                        },
                        onAddSkill = onAddRecommendedSkill,
                        onToggleConnector = { conn, enable ->
                            if (enable && conn.requiresOAuth) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://gemini.google.com/customize/connectors"))
                                    )
                                }
                            } else {
                                NimbusHaptics.toggle(context, enable); onToggleConnector(conn, enable)
                            }
                        },
                        onUseConnector = onUseConnector
                    )

                    1 -> ConnectorsTabContent(
                        installed = installedConnectors,
                        available = availableConnectors,
                        onToggleConnector = { conn, enable ->
                            if (enable && conn.requiresOAuth) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://gemini.google.com/customize/connectors"))
                                    )
                                }
                            } else {
                                NimbusHaptics.toggle(context, enable); onToggleConnector(conn, enable)
                            }
                        },
                        onUseConnector = onUseConnector
                    )

                    else -> SkillsTabContent(
                        installed = skills,
                        available = availableSkills,
                        onToggleSkill = onToggleSkill,
                        onAddSkill = onAddRecommendedSkill,
                        onDeleteSkill = onDeleteSkill
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverTabContent(
    connectors: List<GeminiConnector>,
    availableSkills: List<RecommendedSkill>,
    onAddSkill: (String) -> Unit,
    onToggleConnector: (GeminiConnector, Boolean) -> Unit,
    onUseConnector: (GeminiConnector) -> Unit
) {
    val grouped = remember(connectors) {
        connectors.groupBy { it.category.ifBlank { "Другие инструменты" } }
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (availableSkills.isNotEmpty()) {
            item {
                Text(
                    text = "Рекомендуемые навыки",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                )
            }
            items(availableSkills, key = { "disc_skill_${it.id}" }) { skill ->
                AvailableSkillRowCard(skill = skill, onAdd = { onAddSkill(skill.id) })
            }
        }
        grouped.forEach { (category, list) ->
            item {
                Text(
                    text = category,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                )
            }
            items(list, key = { "disc_conn_${it.id}" }) { conn ->
                ConnectorRowCard(
                    connector = conn,
                    onToggle = { onToggleConnector(conn, !conn.isInstalled) },
                    onUse = { onUseConnector(conn) }
                )
            }
        }
    }
}

@Composable
private fun ConnectorsTabContent(
    installed: List<GeminiConnector>,
    available: List<GeminiConnector>,
    onToggleConnector: (GeminiConnector, Boolean) -> Unit,
    onUseConnector: (GeminiConnector) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "Подключите инструменты, чтобы успевать больше.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (installed.isNotEmpty()) {
            item {
                Text(
                    text = "Установлено (${installed.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(installed, key = { "inst_${it.id}" }) { conn ->
                ConnectorRowCard(
                    connector = conn,
                    onToggle = { onToggleConnector(conn, false) },
                    onUse = { onUseConnector(conn) }
                )
            }
        }
        if (available.isNotEmpty()) {
            item {
                Text(
                    text = "Все (${available.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            items(available, key = { "avail_${it.id}" }) { conn ->
                ConnectorRowCard(
                    connector = conn,
                    onToggle = { onToggleConnector(conn, true) },
                    onUse = { onUseConnector(conn) }
                )
            }
        }
    }
}

@Composable
private fun ConnectorRowCard(
    connector: GeminiConnector,
    onToggle: () -> Unit,
    onUse: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val iconContext = LocalContext.current
            val isDarkSurface = MaterialTheme.colorScheme.surface.red * 0.299f +
                MaterialTheme.colorScheme.surface.green * 0.587f +
                MaterialTheme.colorScheme.surface.blue * 0.114f < 0.5f
            val effectiveIconUrl = if (isDarkSurface && !connector.darkIconUrl.isNullOrBlank()) {
                connector.darkIconUrl
            } else {
                connector.iconUrl
            }
            val svgImageLoader = remember(iconContext) {
                ConnectorSvgImageLoader.get(iconContext)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (!effectiveIconUrl.isNullOrBlank()) {
                        SubcomposeAsyncImage(
                            model = ImageRequest.Builder(iconContext)
                                .data(effectiveIconUrl)
                                .crossfade(true)
                                .build(),
                            imageLoader = svgImageLoader,
                            contentDescription = connector.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(26.dp),
                            error = {
                                Icon(
                                    imageVector = Icons.Rounded.Extension,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = connector.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (connector.description.isNotBlank()) {
                    Text(
                        text = connector.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (connector.isInstalled) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreHoriz, contentDescription = "Действия")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Использовать") },
                            onClick = {
                                menuExpanded = false
                                onUse()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Удалить") },
                            onClick = {
                                menuExpanded = false
                                onToggle()
                            }
                        )
                    }
                }
            } else {
                IconButton(onClick = onToggle) {
                    Icon(Icons.Rounded.Add, contentDescription = "Подключить")
                }
            }
        }
    }
}

@Composable
private fun SkillsTabContent(
    installed: List<ManagedSkill>,
    available: List<RecommendedSkill>,
    onToggleSkill: (String, Boolean) -> Unit,
    onAddSkill: (String) -> Unit,
    onDeleteSkill: (String) -> Unit
) {
    val context = LocalContext.current
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "Объясните Gemini, как именно выполнять ваши задачи.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (installed.isNotEmpty()) {
            item {
                Text(
                    text = "Установлено (${installed.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(installed, key = { it.id }) { skill ->
                var expanded by remember(skill.id) { mutableStateOf(false) }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SkillColorfulIconBadge(
                                name = skill.name,
                                description = skill.description
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = skill.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (skill.description.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = skill.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = if (expanded) 12 else 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Switch(
                                checked = skill.enabled,
                                onCheckedChange = { NimbusHaptics.toggle(context, it); onToggleSkill(skill.id, it) }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            if (skill.instructionsPreview.isNotBlank()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { expanded = !expanded }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (expanded) "Скрыть инструкции" else "Инструкции",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.width(1.dp))
                            }
                            IconButton(
                                onClick = { onDeleteSkill(skill.id) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Удалить навык",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = expanded && skill.instructionsPreview.isNotBlank(),
                            enter = expandVertically(expressiveEffectsSpring()) + fadeIn(),
                            exit = shrinkVertically(expressiveEffectsSpring()) + fadeOut()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = skill.instructionsPreview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        if (available.isNotEmpty()) {
            item {
                Text(
                    text = "Все (${available.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            items(available, key = { "avail_skill_${it.id}" }) { rec ->
                AvailableSkillRowCard(skill = rec, onAdd = { onAddSkill(rec.id) })
            }
        }
    }
}

@Composable
private fun AvailableSkillRowCard(
    skill: RecommendedSkill,
    onAdd: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SkillColorfulIconBadge(
                name = skill.name,
                description = skill.description
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = skill.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (skill.description.isNotBlank()) {
                    Text(
                        text = skill.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onAdd) {
                Icon(Icons.Rounded.Add, contentDescription = "Добавить")
            }
        }
    }
}


private data class SkillBadgeStyle(
    val icon: ImageVector,
    val bgColor: Color,
    val fgColor: Color
)

private val SkillPastelPalette: List<Pair<Color, Color>> = listOf(
    Color(0xFFB3D9FF) to Color(0xFF003355), // Sky Blue
    Color(0xFFF7DDA4) to Color(0xFF4A3500), // Warm Amber
    Color(0xFFC6C4F7) to Color(0xFF1F1B5A), // Soft Indigo
    Color(0xFFF6C8A0) to Color(0xFF4D2700), // Peach
    Color(0xFFE2BDF2) to Color(0xFF411557), // Orchid
    Color(0xFFB6EAB8) to Color(0xFF0B3D14), // Mint
    Color(0xFFA8E4E0) to Color(0xFF003835), // Aqua
    Color(0xFFF7BDCB) to Color(0xFF591229)  // Rose
)

private fun resolveSkillBadgeStyle(name: String, description: String): SkillBadgeStyle {
    val combined = "$name $description".lowercase()
    val icon: ImageVector = when {
        combined.contains("write") || combined.contains("writing") || combined.contains("style") ||
            combined.contains("стил") || combined.contains("текст") || combined.contains("пиш") -> Icons.Rounded.EditNote
        combined.contains("code") || combined.contains("dev") || combined.contains("github") ||
            combined.contains("код") || combined.contains("скрипт") -> Icons.Rounded.Code
        combined.contains("terminal") || combined.contains("cli") || combined.contains("bash") ||
            combined.contains("команд") -> Icons.Rounded.Terminal
        combined.contains("mail") || combined.contains("gmail") || combined.contains("inbox") ||
            combined.contains("почт") || combined.contains("пис") -> Icons.Rounded.Email
        combined.contains("calendar") || combined.contains("schedule") || combined.contains("meeting") ||
            combined.contains("календар") || combined.contains("встреч") || combined.contains("распис") -> Icons.Rounded.CalendarMonth
        combined.contains("compare") || combined.contains("review") || combined.contains("diff") ||
            combined.contains("сравн") || combined.contains("анализ") -> Icons.Rounded.CompareArrows
        combined.contains("team") || combined.contains("group") || combined.contains("collab") ||
            combined.contains("команд") || combined.contains("люд") -> Icons.Rounded.Groups
        combined.contains("idea") || combined.contains("brainstorm") || combined.contains("creative") ||
            combined.contains("иде") || combined.contains("креатив") -> Icons.Rounded.Lightbulb
        combined.contains("translate") || combined.contains("lang") ||
            combined.contains("перевод") || combined.contains("язык") -> Icons.Rounded.Translate
        combined.contains("shop") || combined.contains("buy") || combined.contains("price") ||
            combined.contains("покуп") || combined.contains("цен") -> Icons.Rounded.ShoppingBag
        combined.contains("design") || combined.contains("ui") || combined.contains("color") ||
            combined.contains("дизайн") || combined.contains("оформл") -> Icons.Rounded.Palette
        combined.contains("research") || combined.contains("web") || combined.contains("travel") ||
            combined.contains("поиск") || combined.contains("исслед") -> Icons.Rounded.TravelExplore
        combined.contains("doc") || combined.contains("note") || combined.contains("summary") ||
            combined.contains("докум") || combined.contains("заметк") || combined.contains("конспект") -> Icons.Rounded.Description
        combined.contains("think") || combined.contains("reason") || combined.contains("study") ||
            combined.contains("учёб") || combined.contains("рассужд") -> Icons.Rounded.Psychology
        combined.contains("fast") || combined.contains("auto") || combined.contains("workflow") ||
            combined.contains("быстр") || combined.contains("авто") -> Icons.Rounded.Bolt
        else -> {
            val fallbackIcons = listOf(
                Icons.Rounded.AutoAwesome,
                Icons.Rounded.Extension,
                Icons.Rounded.Tune,
                Icons.Rounded.Bolt,
                Icons.Rounded.Lightbulb,
                Icons.Rounded.Description
            )
            fallbackIcons[kotlin.math.abs(name.lowercase().hashCode()) % fallbackIcons.size]
        }
    }
    val paletteIdx = kotlin.math.abs(name.lowercase().hashCode()) % SkillPastelPalette.size
    val (bg, fg) = SkillPastelPalette[paletteIdx]
    return SkillBadgeStyle(icon = icon, bgColor = bg, fgColor = fg)
}

@Composable
private fun SkillColorfulIconBadge(
    name: String,
    description: String
) {
    val style = remember(name, description) { resolveSkillBadgeStyle(name, description) }
    Surface(
        shape = CircleShape,
        color = style.bgColor,
        modifier = Modifier.size(40.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = style.icon,
                contentDescription = null,
                tint = style.fgColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private object ConnectorSvgImageLoader {
    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: android.content.Context): ImageLoader {
        return instance ?: synchronized(this) {
            instance ?: ImageLoader.Builder(context.applicationContext)
                .components {
                    add(SvgDecoder.Factory())
                }
                .crossfade(true)
                .build()
                .also { instance = it }
        }
    }
}
