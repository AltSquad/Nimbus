package app.altsquad.gemini.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import app.altsquad.gemini.live.AgentModelConfig
import app.altsquad.gemini.live.BetaLiveEngine
import app.altsquad.gemini.live.HighlightRegion
import app.altsquad.gemini.live.LiveCaptureMode
import app.altsquad.gemini.network.DiscoveredModel
import app.altsquad.gemini.network.GeminiWebClient
import app.altsquad.gemini.shizuku.ShizukuBridge
import app.altsquad.gemini.shizuku.ShizukuStatus
import app.altsquad.gemini.ui.components.NimbusHaptics
import app.altsquad.gemini.voice.LocalTtsController
import app.altsquad.gemini.voice.VoiceInputController
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BetaLiveScreen(
    webClient: GeminiWebClient,
    ttsController: LocalTtsController,
    availableModels: List<DiscoveredModel>,
    selectedModel: DiscoveredModel?,
    ttsVoiceName: String,
    voiceLanguage: String,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current

    val shizukuBridge = remember(context) { ShizukuBridge(context) }
    val liveEngine = remember(context, webClient, ttsController, shizukuBridge) {
        BetaLiveEngine(context, webClient, ttsController, shizukuBridge)
    }
    val voiceController = remember(context) { VoiceInputController(context) }

    val liveState by liveEngine.state.collectAsState()
    val shizukuStatus by shizukuBridge.status.collectAsState()
    val realMouseActive by shizukuBridge.realMouseActive.collectAsState()
    val isListening by voiceController.isListening.collectAsState()

    var hasCameraPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var hasMicPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var useFrontCamera by remember { mutableStateOf(false) }
    var promptInput by remember { mutableStateOf("") }
    var showLogPanel by remember { mutableStateOf(false) }
    var showModelsPanel by remember { mutableStateOf(false) }

    val cameraRecorderHolder = remember { RollingCameraRecorder(context) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPerm = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasMicPerm = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(availableModels, selectedModel) {
        liveEngine.syncAvailableModels(availableModels, selectedModel)
    }

    LaunchedEffect(Unit) {
        shizukuBridge.attach()
        if (!hasCameraPerm || !hasMicPerm) {
            permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    LaunchedEffect(liveState.mode, hasCameraPerm) {
        if (liveState.mode == LiveCaptureMode.CAMERA && hasCameraPerm) {
            while (true) {
                liveEngine.updateBufferSeconds(cameraRecorderHolder.elapsedSeconds())
                delay(1000L)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraRecorderHolder.release()
            voiceController.destroy()
            liveEngine.destroy()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        NimbusHaptics.tap(context)
                        onNavigateBack()
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Live Beta",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = liveState.activeAgent.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        NimbusHaptics.tick(context)
                        showModelsPanel = !showModelsPanel
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Модели агентов",
                            tint = if (showModelsPanel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        onClick = {
                            NimbusHaptics.tick(context)
                            if (shizukuStatus != ShizukuStatus.READY) {
                                shizukuBridge.requestPermission()
                            } else {
                                shizukuBridge.refreshStatus()
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = when (shizukuStatus) {
                            ShizukuStatus.READY -> MaterialTheme.colorScheme.primaryContainer
                            ShizukuStatus.PERMISSION_REQUIRED -> MaterialTheme.colorScheme.tertiaryContainer
                            ShizukuStatus.BINDER_DEAD -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = "Shizuku",
                                modifier = Modifier.size(15.dp),
                                tint = if (shizukuStatus == ShizukuStatus.READY) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Text(
                                text = when (shizukuStatus) {
                                    ShizukuStatus.READY -> if (realMouseActive) "Мышь OS" else "Shizuku"
                                    ShizukuStatus.PERMISSION_REQUIRED -> "Выдать Shizuku"
                                    ShizukuStatus.BINDER_DEAD -> "Нет Shizuku"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (shizukuStatus == ShizukuStatus.READY) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                },
                modifier = Modifier.statusBarsPadding()
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Mode & rolling buffer bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = liveState.mode == LiveCaptureMode.CAMERA,
                    onClick = {
                        NimbusHaptics.tick(context)
                        liveEngine.setMode(LiveCaptureMode.CAMERA)
                    },
                    label = { Text("Камера") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                )
                FilterChip(
                    selected = liveState.mode == LiveCaptureMode.SCREEN_SHARE,
                    onClick = {
                        NimbusHaptics.tick(context)
                        liveEngine.setMode(LiveCaptureMode.SCREEN_SHARE)
                    },
                    label = { Text("Экран") },
                    leadingIcon = {
                        Icon(Icons.Rounded.ScreenShare, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                )
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = "Буфер ${liveState.bufferSeconds}с / 60с",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            // Per-agent model & thinking level selector panel
            AnimatedVisibility(visible = showModelsPanel) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AgentModelRow(
                            roleTitle = "Диспетчер (Агент 3)",
                            config = liveState.coordinatorConfig,
                            models = availableModels,
                            onCycleModel = { next ->
                                liveEngine.updateCoordinatorConfig(next, liveState.coordinatorConfig.thinkingLevel)
                            },
                            onCycleThinking = { nextLvl ->
                                liveEngine.updateCoordinatorConfig(liveState.coordinatorConfig.model, nextLvl)
                            }
                        )
                        AgentModelRow(
                            roleTitle = "Видео (Агент 1)",
                            config = liveState.visionConfig,
                            models = availableModels,
                            onCycleModel = { next ->
                                liveEngine.updateVisionConfig(next, liveState.visionConfig.thinkingLevel)
                            },
                            onCycleThinking = { nextLvl ->
                                liveEngine.updateVisionConfig(liveState.visionConfig.model, nextLvl)
                            }
                        )
                        AgentModelRow(
                            roleTitle = "Курсор (Агент 2)",
                            config = liveState.cursorConfig,
                            models = availableModels,
                            onCycleModel = { next ->
                                liveEngine.updateCursorConfig(next, liveState.cursorConfig.thinkingLevel)
                            },
                            onCycleThinking = { nextLvl ->
                                liveEngine.updateCursorConfig(liveState.cursorConfig.model, nextLvl)
                            }
                        )
                    }
                }
            }

            // Live Stage (Camera2 or Screen Share) + Highlight Boxes + Preview Cursor
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (liveState.mode == LiveCaptureMode.CAMERA) {
                        if (hasCameraPerm) {
                            AndroidView(
                                factory = { ctx ->
                                    TextureView(ctx).apply {
                                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                                cameraRecorderHolder.startPreviewAndBuffer(st, useFrontCamera, hasMicPerm)
                                            }
                                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
                                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                                cameraRecorderHolder.release()
                                                return true
                                            }
                                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                                        }
                                    }
                                },
                                update = { tv ->
                                    if (tv.isAvailable && cameraRecorderHolder.isFrontCamera != useFrontCamera) {
                                        cameraRecorderHolder.startPreviewAndBuffer(tv.surfaceTexture!!, useFrontCamera, hasMicPerm)
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                            IconButton(
                                onClick = {
                                    NimbusHaptics.tick(context)
                                    useFrontCamera = !useFrontCamera
                                },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .background(Color.Black.copy(alpha = 0.48f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cameraswitch,
                                    contentDescription = "Переключить камеру",
                                    tint = Color.White
                                )
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Нужен доступ к камере для Live-режима",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        val bmp = liveState.latestScreenBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Трансляция экрана",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (shizukuStatus == ShizukuStatus.READY) {
                                        "Захват экрана через Shizuku..."
                                    } else {
                                        "Выдай разрешение Shizuku для захвата экрана и системной мыши"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    LiveStageOverlayCanvas(
                        highlights = liveState.highlights,
                        cursorVisible = liveState.cursorVisible,
                        cursorNormX = liveState.cursorNormX,
                        cursorNormY = liveState.cursorNormY,
                        cursorClicking = liveState.cursorClicking,
                        modifier = Modifier.fillMaxSize()
                    )

                    liveState.highlights.forEach { region ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 10.dp, top = 10.dp)
                        ) {
                            Text(
                                text = region.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.62f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "${liveState.statusText} · Шаг ${liveState.stepCount} · Запросов ${liveState.requestsCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 3-Agent Real OS Mouse Control Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mouse,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Реальная мышь и 3 агента (Shizuku)",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = "Исполнитель: ${liveState.cursorConfig.model?.shortName ?: "Hydrogen"} · ${liveState.cursorConfig.thinkingLabel()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = liveState.cursorAgentEnabled,
                        onCheckedChange = { enabled ->
                            NimbusHaptics.toggle(context, enabled)
                            if (enabled && shizukuStatus != ShizukuStatus.READY) {
                                shizukuBridge.requestPermission()
                            }
                            liveEngine.setCursorAgentEnabled(enabled)
                        }
                    )
                }
            }

            if (liveState.lastReply.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = liveState.lastReply,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            if (showLogPanel && liveState.actionLog.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 110.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        items(liveState.actionLog.reversed()) { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Bottom composer + Live Voice / Stop controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = { showLogPanel = !showLogPanel },
                    modifier = Modifier
                        .size(44.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = "Лог агентов",
                        tint = if (showLogPanel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = promptInput,
                    onValueChange = { promptInput = it },
                    placeholder = { Text("Спросить или дать команду...") },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f)
                )

                if (liveState.isRunning) {
                    IconButton(
                        onClick = {
                            NimbusHaptics.warning(context)
                            liveEngine.stopAll()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .background(MaterialTheme.colorScheme.errorContainer, CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Остановить",
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                } else {
                    if (promptInput.isNotBlank()) {
                        IconButton(
                            onClick = {
                                val text = promptInput.trim()
                                promptInput = ""
                                NimbusHaptics.send(context)
                                val clip = if (liveState.mode == LiveCaptureMode.CAMERA) {
                                    cameraRecorderHolder.snapshotCurrentClipAndRestart()
                                } else null
                                liveEngine.submitLiveTurn(
                                    userPrompt = text,
                                    cameraVideoFile = clip,
                                    ttsVoiceName = ttsVoiceName,
                                    voiceLanguage = voiceLanguage
                                )
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Отправить",
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                if (isListening) {
                                    NimbusHaptics.confirm(context)
                                    voiceController.stopListening()
                                } else {
                                    NimbusHaptics.tap(context)
                                    voiceController.startListening(
                                        onFinalResult = { spoken ->
                                            val clip = if (liveState.mode == LiveCaptureMode.CAMERA) {
                                                cameraRecorderHolder.snapshotCurrentClipAndRestart()
                                            } else null
                                            liveEngine.submitLiveTurn(
                                                userPrompt = spoken,
                                                cameraVideoFile = clip,
                                                ttsVoiceName = ttsVoiceName,
                                                voiceLanguage = voiceLanguage
                                            )
                                        },
                                        onError = {},
                                        languageTag = voiceLanguage,
                                        onAudioCaptured = { audioFile ->
                                            val clip = if (liveState.mode == LiveCaptureMode.CAMERA) {
                                                cameraRecorderHolder.snapshotCurrentClipAndRestart()
                                            } else null
                                            liveEngine.submitLiveTurn(
                                                audioFile = audioFile,
                                                cameraVideoFile = clip,
                                                ttsVoiceName = ttsVoiceName,
                                                voiceLanguage = voiceLanguage
                                            )
                                        },
                                        preferDirectAudio = true
                                    )
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = if (isListening) "Отправить голос" else "Говорить в Live",
                                tint = if (isListening) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentModelRow(
    roleTitle: String,
    config: AgentModelConfig,
    models: List<DiscoveredModel>,
    onCycleModel: (DiscoveredModel?) -> Unit,
    onCycleThinking: (Int?) -> Unit
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = roleTitle,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Surface(
            onClick = {
                NimbusHaptics.tick(context)
                if (models.isNotEmpty()) {
                    val idx = models.indexOfFirst { it.id == config.model?.id }
                    val next = models[(idx + 1) % models.size]
                    onCycleModel(next)
                }
            },
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Text(
                text = config.model?.shortName ?: "Авто",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                maxLines = 1
            )
        }
        Surface(
            onClick = {
                NimbusHaptics.tick(context)
                val nextLvl = when (config.thinkingLevel) {
                    0 -> 1
                    1 -> 4
                    4 -> 2
                    2 -> null
                    else -> 0
                }
                onCycleThinking(nextLvl)
            },
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Text(
                text = config.thinkingLabel(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LiveStageOverlayCanvas(
    highlights: List<HighlightRegion>,
    cursorVisible: Boolean,
    cursorNormX: Float,
    cursorNormY: Float,
    cursorClicking: Boolean,
    modifier: Modifier = Modifier
) {
    val animX by animateFloatAsState(
        targetValue = cursorNormX,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 260f),
        label = "cursor_x"
    )
    val animY by animateFloatAsState(
        targetValue = cursorNormY,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 260f),
        label = "cursor_y"
    )
    val rippleScale by animateFloatAsState(
        targetValue = if (cursorClicking) 1.55f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 300f),
        label = "cursor_click"
    )
    val highlightColor = MaterialTheme.colorScheme.primary
    val cursorFill = MaterialTheme.colorScheme.tertiary

    Canvas(modifier = modifier) {
        for (region in highlights) {
            val left = region.x1 * size.width
            val top = region.y1 * size.height
            val width = ((region.x2 - region.x1) * size.width).coerceAtLeast(24f)
            val height = ((region.y2 - region.y1) * size.height).coerceAtLeast(24f)
            drawRoundRect(
                color = highlightColor.copy(alpha = 0.18f),
                topLeft = Offset(left, top),
                size = Size(width, height),
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
            )
            drawRoundRect(
                color = highlightColor,
                topLeft = Offset(left, top),
                size = Size(width, height),
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                style = Stroke(width = 2.5.dp.toPx())
            )
        }

        if (cursorVisible) {
            val cx = animX * size.width
            val cy = animY * size.height
            if (rippleScale > 0.05f) {
                drawCircle(
                    color = cursorFill.copy(alpha = 0.35f),
                    radius = 18.dp.toPx() * rippleScale,
                    center = Offset(cx, cy)
                )
            }
            val pointer = Path().apply {
                moveTo(cx, cy)
                lineTo(cx, cy + 20.dp.toPx())
                lineTo(cx + 6.dp.toPx(), cy + 15.dp.toPx())
                lineTo(cx + 13.dp.toPx(), cy + 15.dp.toPx())
                close()
            }
            drawPath(pointer, color = Color.White)
            drawPath(pointer, color = cursorFill, style = Stroke(width = 2.dp.toPx()))
        }
    }
}

private class RollingCameraRecorder(private val context: Context) {
    private var bgThread: HandlerThread? = null
    private var bgHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var mediaRecorder: MediaRecorder? = null
    private var currentClipFile: File? = null
    private var clipStartMs: Long = 0L
    private var lastSurfaceTexture: SurfaceTexture? = null
    private var lastRecordAudio: Boolean = false
    var isFrontCamera: Boolean = false
        private set

    fun elapsedSeconds(): Int {
        if (clipStartMs == 0L) return 0
        return (((System.currentTimeMillis() - clipStartMs) / 1000L).toInt()).coerceIn(0, 60)
    }

    @SuppressLint("MissingPermission")
    fun startPreviewAndBuffer(surfaceTexture: SurfaceTexture, front: Boolean, withAudio: Boolean) {
        release()
        isFrontCamera = front
        lastSurfaceTexture = surfaceTexture
        lastRecordAudio = withAudio

        val thread = HandlerThread("NimbusLiveCam").apply { start() }
        bgThread = thread
        val handler = Handler(thread.looper)
        bgHandler = handler

        val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val targetFacing = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val cameraId = runCatching {
            camMgr.cameraIdList.firstOrNull { id ->
                camMgr.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == targetFacing
            } ?: camMgr.cameraIdList.firstOrNull()
        }.getOrNull() ?: return

        runCatching {
            camMgr.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    startRecordingSession(camera, surfaceTexture, withAudio, handler)
                }
                override fun onDisconnected(camera: CameraDevice) {
                    runCatching { camera.close() }
                }
                override fun onError(camera: CameraDevice, error: Int) {
                    runCatching { camera.close() }
                }
            }, handler)
        }
    }

    private fun startRecordingSession(
        camera: CameraDevice,
        surfaceTexture: SurfaceTexture,
        withAudio: Boolean,
        handler: Handler
    ) {
        surfaceTexture.setDefaultBufferSize(640, 480)
        val previewSurface = Surface(surfaceTexture)
        val dir = File(context.cacheDir, "live_cam_buffer").apply { mkdirs() }
        val clipFile = File(dir, "rolling_${System.currentTimeMillis()}.mp4")
        currentClipFile = clipFile

        val rec = runCatching {
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            if (withAudio) r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setOutputFile(clipFile.absolutePath)
            r.setVideoEncodingBitRate(680_000)
            r.setVideoFrameRate(15)
            r.setVideoSize(640, 480)
            r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            if (withAudio) {
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioSamplingRate(16000)
                r.setAudioEncodingBitRate(48000)
            }
            r.setMaxDuration(60_000)
            r.prepare()
            r
        }.getOrNull()

        mediaRecorder = rec
        val surfaces = if (rec != null) listOf(previewSurface, rec.surface) else listOf(previewSurface)

        runCatching {
            @Suppress("DEPRECATION")
            camera.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    captureSession = session
                    runCatching {
                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                            addTarget(previewSurface)
                            rec?.surface?.let { addTarget(it) }
                        }
                        session.setRepeatingRequest(req.build(), null, handler)
                        rec?.start()
                        clipStartMs = System.currentTimeMillis()
                    }
                }
                override fun onConfigureFailed(session: CameraCaptureSession) = Unit
            }, handler)
        }
    }

    fun snapshotCurrentClipAndRestart(): File? {
        val finished = currentClipFile
        runCatching { mediaRecorder?.stop() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        clipStartMs = 0L

        val st = lastSurfaceTexture
        val front = isFrontCamera
        val audio = lastRecordAudio
        if (st != null) {
            startPreviewAndBuffer(st, front, audio)
        }
        return finished?.takeIf { it.exists() && it.length() > 4096L }
    }

    fun release() {
        clipStartMs = 0L
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { mediaRecorder?.stop() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { bgThread?.quitSafely() }
        bgThread = null
        bgHandler = null
    }
}
