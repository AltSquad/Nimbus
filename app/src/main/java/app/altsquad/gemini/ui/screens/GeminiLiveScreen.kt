package app.altsquad.gemini.ui.screens

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.altsquad.gemini.data.ApiKeyPoolStore
import app.altsquad.gemini.data.ApiProvider
import app.altsquad.gemini.network.GeminiLiveClient
import app.altsquad.gemini.network.LiveConnectionState
import app.altsquad.gemini.network.LiveTranscriptItem
import app.altsquad.gemini.ui.components.NimbusHaptics
import app.altsquad.gemini.ui.theme.expressiveEffectsSpring
import app.altsquad.gemini.ui.theme.expressiveSpatialSpring
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiLiveScreen(
    apiKey: String?,
    accountEmail: String?,
    isGuestMode: Boolean,
    initialVoiceName: String = GeminiLiveClient.DEFAULT_VOICE,
    onVoiceNameChange: (String) -> Unit = {},
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onPoolChanged: () -> Unit = {},
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val poolState by ApiKeyPoolStore.state.collectAsState()
    LaunchedEffect(Unit) {
        ApiKeyPoolStore.load(context.applicationContext)
    }

    val effectiveGeminiKey = remember(poolState, apiKey) {
        ApiKeyPoolStore.pickBestKey(context.applicationContext, ApiProvider.GEMINI, fallbackKey = apiKey)
    }

    var showSetup by remember(effectiveGeminiKey) { mutableStateOf(effectiveGeminiKey.isNullOrBlank()) }
    var selectedVoice by remember(initialVoiceName) {
        mutableStateOf(initialVoiceName.ifBlank { GeminiLiveClient.DEFAULT_VOICE })
    }

    val liveClient = remember { GeminiLiveClient(appContext = context.applicationContext) }

    DisposableEffect(liveClient) {
        onDispose {
            liveClient.release()
        }
    }

    if (showSetup || effectiveGeminiKey.isNullOrBlank()) {
        ApiKeyPoolSetupScreen(
            accountEmail = accountEmail,
            isGuestMode = isGuestMode,
            hasActiveGeminiKey = !effectiveGeminiKey.isNullOrBlank(),
            onPoolChanged = {
                onPoolChanged()
                val nextKey = ApiKeyPoolStore.pickBestKey(context.applicationContext, ApiProvider.GEMINI)
                if (nextKey != null) onSaveApiKey(nextKey) else onClearApiKey()
            },
            onLaunchLive = if (!effectiveGeminiKey.isNullOrBlank()) {
                { showSetup = false }
            } else null,
            onNavigateBack = onNavigateBack
        )
        return
    }

    LiveVoiceSessionContent(
        liveClient = liveClient,
        apiKey = effectiveGeminiKey,
        selectedVoice = selectedVoice,
        onSelectVoice = { voice ->
            selectedVoice = voice
            onVoiceNameChange(voice)
            liveClient.setVoiceAndReconnect(voice)
        },
        onOpenKeySetup = {
            liveClient.disconnect()
            showSetup = true
        },
        onNavigateBack = {
            liveClient.disconnect()
            onNavigateBack()
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApiKeyPoolSetupScreen(
    accountEmail: String?,
    isGuestMode: Boolean,
    hasActiveGeminiKey: Boolean,
    onPoolChanged: () -> Unit,
    onLaunchLive: (() -> Unit)?,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val poolState by ApiKeyPoolStore.state.collectAsState()
    var selectedProvider by remember { mutableStateOf(ApiProvider.GEMINI) }
    var bulkInput by remember { mutableStateOf("") }
    var openRouterModel by remember(poolState.openRouterModel) { mutableStateOf(poolState.openRouterModel) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    val geminiKeys = remember(poolState) { poolState.keys.filter { it.provider == ApiProvider.GEMINI } }
    val openRouterKeys = remember(poolState) { poolState.keys.filter { it.provider == ApiProvider.OPENROUTER } }
    val activeList = if (selectedProvider == ApiProvider.GEMINI) geminiKeys else openRouterKeys
    val anyCooldown = remember(poolState) { poolState.keys.any { it.isOnCooldown() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Пул API-ключей",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Gemini Live / Decision 2 и резерв OpenRouter",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    if (onLaunchLive != null) {
                        FilledTonalButton(
                            onClick = {
                                NimbusHaptics.confirm(context)
                                onLaunchLive()
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Live")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Автопереключение при сбоях и лимитах",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "Привяжите сколько угодно ключей Gemini AI Studio (AIza...) и OpenRouter (sk-or-...). Если ключ получил 429, 403 или перестал отвечать, Nimbus автоматически уводит его в кулдаун и мгновенно переключается на следующий здоровый ключ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f)
                    )
                    val accountLabel = when {
                        isGuestMode -> "Гостевой режим"
                        !accountEmail.isNullOrBlank() -> "Профиль: $accountEmail"
                        else -> "Локальный пул устройства"
                    }
                    Text(
                        text = "$accountLabel · Gemini: ${geminiKeys.count { it.enabled }} · OpenRouter: ${openRouterKeys.count { it.enabled }}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = selectedProvider == ApiProvider.GEMINI,
                    onClick = {
                        NimbusHaptics.tick(context)
                        selectedProvider = ApiProvider.GEMINI
                    },
                    label = { Text("Gemini (${geminiKeys.size})") },
                    leadingIcon = {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = selectedProvider == ApiProvider.OPENROUTER,
                    onClick = {
                        NimbusHaptics.tick(context)
                        selectedProvider = ApiProvider.OPENROUTER
                    },
                    label = { Text("OpenRouter (${openRouterKeys.size})") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (selectedProvider == ApiProvider.GEMINI) {
                            "Добавить ключи Gemini (по одному в строке)"
                        } else {
                            "Добавить ключи OpenRouter (по одному в строке)"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = bulkInput,
                        onValueChange = { bulkInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 5,
                        shape = RoundedCornerShape(16.dp),
                        placeholder = {
                            Text(
                                if (selectedProvider == ApiProvider.GEMINI) {
                                    "AIzaSy...\nAIzaSy..."
                                } else {
                                    "sk-or-v1-...\nsk-or-v1-..."
                                }
                            )
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                if (clip.isNotBlank()) {
                                    bulkInput = if (bulkInput.isBlank()) clip else "$bulkInput\n$clip"
                                    NimbusHaptics.tick(context)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Вставить")
                        }
                        Button(
                            onClick = {
                                val added = ApiKeyPoolStore.addKeysBulk(
                                    context = context.applicationContext,
                                    defaultProvider = selectedProvider,
                                    rawText = bulkInput
                                )
                                if (added > 0) {
                                    NimbusHaptics.confirm(context)
                                    bulkInput = ""
                                    statusBanner = "Добавлено ключей: $added"
                                    onPoolChanged()
                                } else {
                                    NimbusHaptics.warning(context)
                                    statusBanner = "Новые валидные ключи не найдены (минимум 18 символов, без дублей)"
                                }
                            },
                            enabled = bulkInput.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Добавить")
                        }
                    }
                }
            }

            if (selectedProvider == ApiProvider.OPENROUTER) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Резервная модель OpenRouter",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Используется автоматически в чате, если веб-сессия Gemini временно не отвечает.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = openRouterModel,
                            onValueChange = { openRouterModel = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            placeholder = { Text("google/gemini-2.5-flash") }
                        )
                        FilledTonalButton(
                            onClick = {
                                ApiKeyPoolStore.setOpenRouterModel(context.applicationContext, openRouterModel)
                                NimbusHaptics.confirm(context)
                                statusBanner = "Модель OpenRouter обновлена"
                            },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Сохранить модель")
                        }
                    }
                }
            }

            if (!statusBanner.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusBanner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (selectedProvider == ApiProvider.GEMINI) {
                        "Ключи Gemini (${geminiKeys.size})"
                    } else {
                        "Ключи OpenRouter (${openRouterKeys.size})"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (anyCooldown) {
                    TextButton(
                        onClick = {
                            ApiKeyPoolStore.clearCooldowns(context.applicationContext)
                            NimbusHaptics.tick(context)
                            statusBanner = "Кулдауны всех ключей сброшены"
                        }
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Сбросить кулдауны")
                    }
                }
            }

            AnimatedContent(
                targetState = Pair(selectedProvider, activeList),
                transitionSpec = {
                    fadeIn(expressiveEffectsSpring()) togetherWith fadeOut(expressiveEffectsSpring())
                },
                label = "api_key_pool_list"
            ) { (_, list) ->
                if (list.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Пока нет привязанных ключей. Вставьте один или несколько ключей выше.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        list.forEach { entry ->
                            val now = System.currentTimeMillis()
                            val cooldownSec = ((entry.cooldownUntilMs - now) / 1000L).coerceAtLeast(0L)
                            val statusText = when {
                                !entry.enabled -> "Отключён"
                                cooldownSec > 0L -> "Кулдаун ${cooldownSec}с"
                                !entry.lastError.isNullOrBlank() -> "Сбой: ${entry.lastError.take(28)}"
                                else -> "Готов"
                            }
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.masked(),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = statusText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = when {
                                                !entry.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                                                cooldownSec > 0L -> MaterialTheme.colorScheme.error
                                                else -> MaterialTheme.colorScheme.primary
                                            }
                                        )
                                    }
                                    Switch(
                                        checked = entry.enabled,
                                        onCheckedChange = { checked ->
                                            NimbusHaptics.tick(context)
                                            ApiKeyPoolStore.toggleKey(context.applicationContext, entry.id, checked)
                                            onPoolChanged()
                                        }
                                    )
                                    IconButton(
                                        onClick = {
                                            NimbusHaptics.warning(context)
                                            ApiKeyPoolStore.removeKey(context.applicationContext, entry.id)
                                            onPoolChanged()
                                        }
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Удалить",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (hasActiveGeminiKey && onLaunchLive != null) {
                Button(
                    onClick = {
                        NimbusHaptics.confirm(context)
                        onLaunchLive()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Запустить Gemini Live")
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveVoiceSessionContent(
    liveClient: GeminiLiveClient,
    apiKey: String,
    selectedVoice: String,
    onSelectVoice: (String) -> Unit,
    onOpenKeySetup: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val connectionState by liveClient.connectionState.collectAsState()
    val statusText by liveClient.statusText.collectAsState()
    val errorMessage by liveClient.errorMessage.collectAsState()
    val activeModel by liveClient.activeModel.collectAsState()
    val isMuted by liveClient.isMuted.collectAsState()
    val isModelSpeaking by liveClient.isModelSpeaking.collectAsState()
    val inputLevel by liveClient.inputLevel.collectAsState()
    val outputLevel by liveClient.outputLevel.collectAsState()
    val transcript by liveClient.transcript.collectAsState()

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
    }

    var voiceMenuExpanded by remember { mutableStateOf(false) }
    var showTextComposer by remember { mutableStateOf(false) }
    var textInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(hasAudioPermission, apiKey) {
        if (hasAudioPermission) {
            liveClient.connect(apiKey = apiKey, voiceName = selectedVoice)
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(transcript.size, transcript.lastOrNull()?.text) {
        if (transcript.isNotEmpty()) {
            listState.animateScrollToItem(transcript.lastIndex)
        }
    }

    val shortModelLabel = remember(activeModel) {
        activeModel.removePrefix("models/")
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Gemini Live", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = shortModelLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    Box {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { voiceMenuExpanded = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.RecordVoiceOver,
                                    contentDescription = "Голос",
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = selectedVoice,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = voiceMenuExpanded,
                            onDismissRequest = { voiceMenuExpanded = false }
                        ) {
                            GeminiLiveClient.AVAILABLE_VOICES.forEach { voice ->
                                DropdownMenuItem(
                                    text = { Text(voice) },
                                    trailingIcon = if (voice == selectedVoice) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                    } else null,
                                    onClick = {
                                        voiceMenuExpanded = false
                                        NimbusHaptics.tick(context)
                                        onSelectVoice(voice)
                                    }
                                )
                            }
                        }
                    }
                    IconButton(onClick = onOpenKeySetup) {
                        Icon(Icons.Rounded.Key, contentDescription = "Настроить API-ключ")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!hasAudioPermission) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "Нужен доступ к микрофону",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Для живого голосового диалога с Gemini Live разрешите запись аудио.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text("Разрешить микрофон")
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(12.dp))

                LiveVoiceOrb(
                    connectionState = connectionState,
                    isModelSpeaking = isModelSpeaking,
                    isMuted = isMuted,
                    inputLevel = inputLevel,
                    outputLevel = outputLevel,
                    modifier = Modifier.size(210.dp)
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (connectionState == LiveConnectionState.ERROR) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { liveClient.connect(apiKey, selectedVoice) }) {
                                    Text("Повторить")
                                }
                                TextButton(onClick = onOpenKeySetup) {
                                    Text("Сменить ключ")
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (transcript.isEmpty() && connectionState == LiveConnectionState.CONNECTED) {
                        item {
                            Text(
                                text = "Говорите естественно — можно перебивать Gemini в любой момент.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 16.dp)
                            )
                        }
                    }
                    items(transcript, key = { it.id }) { item ->
                        LiveTranscriptBubble(item = item)
                    }
                }

                AnimatedVisibility(visible = showTextComposer) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                            placeholder = { Text("Написать в Live...") }
                        )
                        FilledTonalIconButton(
                            onClick = {
                                if (textInput.isNotBlank()) {
                                    liveClient.sendTextPrompt(textInput)
                                    textInput = ""
                                }
                            },
                            enabled = textInput.isNotBlank() && connectionState == LiveConnectionState.CONNECTED
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Отправить")
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 2.dp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                NimbusHaptics.tick(context)
                                showTextComposer = !showTextComposer
                            },
                            modifier = Modifier.size(52.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (showTextComposer) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                }
                            )
                        ) {
                            Icon(Icons.Rounded.Keyboard, contentDescription = "Текстовый ввод")
                        }

                        FilledTonalIconButton(
                            onClick = {
                                NimbusHaptics.tick(context)
                                liveClient.toggleMute()
                            },
                            modifier = Modifier.size(56.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (isMuted) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                                contentColor = if (isMuted) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                }
                            )
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                contentDescription = if (isMuted) "Включить микрофон" else "Выключить микрофон",
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        FilledTonalIconButton(
                            onClick = {
                                NimbusHaptics.tick(context)
                                liveClient.connect(apiKey, selectedVoice)
                            },
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Переподключить")
                        }

                        FilledTonalIconButton(
                            onClick = {
                                NimbusHaptics.warning(context)
                                onNavigateBack()
                            },
                            modifier = Modifier.size(56.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        ) {
                            Icon(
                                Icons.Rounded.CallEnd,
                                contentDescription = "Завершить Live",
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveTranscriptBubble(item: LiveTranscriptItem) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (item.isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (item.isUser) 20.dp else 6.dp,
                bottomEnd = if (item.isUser) 6.dp else 20.dp
            ),
            color = if (item.isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Text(
                text = item.text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (item.isUser) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun LiveVoiceOrb(
    connectionState: LiveConnectionState,
    isModelSpeaking: Boolean,
    isMuted: Boolean,
    inputLevel: Float,
    outputLevel: Float,
    modifier: Modifier = Modifier
) {
    val activeLevel = when {
        isModelSpeaking -> outputLevel.coerceAtLeast(0.22f)
        !isMuted && connectionState == LiveConnectionState.CONNECTED -> inputLevel
        else -> 0f
    }

    val smoothLevel by animateFloatAsState(
        targetValue = activeLevel,
        animationSpec = expressiveSpatialSpring(),
        label = "live_orb_level"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "live_orb_pulse")
    val idleBreath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idle_breath"
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val surfaceVariant = MaterialTheme.colorScheme.surfaceContainerHighest

    val coreStart: Color
    val coreEnd: Color
    when {
        connectionState == LiveConnectionState.ERROR -> {
            coreStart = errorColor
            coreEnd = errorColor.copy(alpha = 0.65f)
        }
        isModelSpeaking -> {
            coreStart = primaryColor
            coreEnd = tertiaryColor
        }
        isMuted -> {
            coreStart = surfaceVariant
            coreEnd = secondaryColor.copy(alpha = 0.55f)
        }
        connectionState == LiveConnectionState.CONNECTED -> {
            coreStart = secondaryColor
            coreEnd = primaryColor
        }
        else -> {
            coreStart = primaryColor.copy(alpha = 0.55f)
            coreEnd = secondaryColor.copy(alpha = 0.45f)
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.28f
            val breathOffset = idleBreath * size.minDimension * 0.025f
            val voiceOffset = smoothLevel * size.minDimension * 0.14f
            val coreRadius = baseRadius + breathOffset + voiceOffset

            val outerHaloRadius = coreRadius * (1.35f + smoothLevel * 0.35f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreStart.copy(alpha = 0.24f + smoothLevel * 0.18f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = outerHaloRadius
                ),
                radius = outerHaloRadius,
                center = center
            )

            drawCircle(
                color = coreEnd.copy(alpha = 0.22f + smoothLevel * 0.28f),
                radius = coreRadius * 1.15f,
                center = center,
                style = Stroke(width = 3.dp.toPx())
            )

            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(coreStart, coreEnd),
                    start = Offset(center.x - coreRadius, center.y - coreRadius),
                    end = Offset(center.x + coreRadius, center.y + coreRadius)
                ),
                radius = coreRadius,
                center = center
            )
        }

        Icon(
            imageVector = when {
                isMuted -> Icons.Rounded.MicOff
                else -> Icons.Rounded.GraphicEq
            },
            contentDescription = null,
            tint = if (isMuted && connectionState == LiveConnectionState.CONNECTED) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onPrimary
            },
            modifier = Modifier.size(34.dp)
        )
    }
}
