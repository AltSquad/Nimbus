package app.altsquad.gemini.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.altsquad.gemini.ui.components.NimbusHaptics
import app.altsquad.gemini.voice.EnrollmentCaptureResult
import app.altsquad.gemini.voice.VoiceMatchEnrollmentRecorder
import app.altsquad.gemini.voice.VoiceMatchService
import app.altsquad.gemini.voice.VoiceMatchStore
import app.altsquad.gemini.voice.WakePhraseConfig
import app.altsquad.gemini.voice.WakePhraseSample
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun VoiceMatchSettingsSection() {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        VoiceMatchStore.load(context)
    }
    val config by VoiceMatchStore.config.collectAsState()
    val runtimeStatus by VoiceMatchService.runtimeStatus.collectAsState()
    var trainingPhrase by remember { mutableStateOf<WakePhraseConfig?>(null) }
    var editingPhrase by remember { mutableStateOf<WakePhraseConfig?>(null) }
    var pendingEnableAfterPerm by remember { mutableStateOf(false) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && pendingEnableAfterPerm) {
            pendingEnableAfterPerm = false
            VoiceMatchStore.update(context) { it.copy(enabled = true) }
            VoiceMatchService.syncWithConfig(context)
        } else {
            pendingEnableAfterPerm = false
        }
    }

    val trainedCount = config.phrases.count { it.isTrained }

    SettingsGroup(title = "Голосовая активация (Voice Match)") {
        SettingsToggleCard(
            position = SegmentedPosition.FIRST,
            icon = Icons.Rounded.GraphicEq,
            title = "Запуск по фразе (аналог Hey Google)",
            subtitle = if (config.enabled) {
                "Статус: $runtimeStatus · обучено $trainedCount/${config.phrases.size}"
            } else {
                "Офлайн-детектор голоса с низким расходом батареи"
            },
            checked = config.enabled,
            onCheckedChange = { enable ->
                NimbusHaptics.tick(context)
                if (enable) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        VoiceMatchStore.update(context) { it.copy(enabled = true) }
                        VoiceMatchService.syncWithConfig(context)
                    } else {
                        pendingEnableAfterPerm = true
                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                } else {
                    VoiceMatchStore.update(context) { it.copy(enabled = false) }
                    VoiceMatchService.syncWithConfig(context)
                }
            }
        )

        SettingsToggleCard(
            position = SegmentedPosition.MIDDLE,
            icon = Icons.Rounded.BatterySaver,
            title = "Только при включённом экране",
            subtitle = "Полностью отключает микрофон при погашенном экране (0% расхода в фоне)",
            checked = config.onlyWhenScreenOn,
            onCheckedChange = { on ->
                NimbusHaptics.tick(context)
                VoiceMatchStore.update(context) { it.copy(onlyWhenScreenOn = on) }
                VoiceMatchService.syncWithConfig(context)
            }
        )

        SettingsToggleCard(
            position = SegmentedPosition.MIDDLE,
            icon = Icons.Rounded.VerifiedUser,
            title = "Узнавать только мой голос",
            subtitle = "Проверка голосового отпечатка (отсекает чужие голоса и видео)",
            checked = config.speakerLockEnabled,
            onCheckedChange = { on ->
                NimbusHaptics.tick(context)
                VoiceMatchStore.update(context) { it.copy(speakerLockEnabled = on) }
            }
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = segmentedShape(SegmentedPosition.LAST),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                val sensLabel = when {
                    config.sensitivity < 0.35f -> "Строгая (меньше ложных)"
                    config.sensitivity > 0.72f -> "Высокая (легче срабатывает)"
                    else -> "Сбалансированная"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Чувствительность",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = sensLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = config.sensitivity,
                    onValueChange = { v ->
                        VoiceMatchStore.update(context) { it.copy(sensitivity = v) }
                    },
                    valueRange = 0f..1f
                )
            }
        }
    }

    SettingsGroup(title = "Фразы активации и обучение голоса") {
        config.phrases.forEachIndexed { idx, phraseCfg ->
            val pos = when {
                config.phrases.size == 1 -> SegmentedPosition.SINGLE
                idx == 0 -> SegmentedPosition.FIRST
                idx == config.phrases.lastIndex -> SegmentedPosition.LAST
                else -> SegmentedPosition.MIDDLE
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = segmentedShape(pos),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    if (phraseCfg.isTrained) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (phraseCfg.isTrained) Icons.Rounded.Check else Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = if (phraseCfg.isTrained) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "«${phraseCfg.phrase}»",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (phraseCfg.isTrained) {
                                    "Голос запомнен (${phraseCfg.samples.size}/${VoiceMatchStore.REQUIRED_SAMPLES})"
                                } else {
                                    "Не обучено (${phraseCfg.samples.size}/${VoiceMatchStore.REQUIRED_SAMPLES})"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (phraseCfg.isTrained) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        IconButton(onClick = { editingPhrase = phraseCfg }) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Изменить фразу",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Switch(
                            checked = phraseCfg.enabled,
                            onCheckedChange = { checked ->
                                NimbusHaptics.tick(context)
                                VoiceMatchStore.update(context) { c ->
                                    c.copy(phrases = c.phrases.map {
                                        if (it.id == phraseCfg.id) it.copy(enabled = checked) else it
                                    })
                                }
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    trainingPhrase = phraseCfg
                                } else {
                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (phraseCfg.isTrained) "Переобучить голос" else "Обучить голос (3 раза)")
                        }
                        if (phraseCfg.samples.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    NimbusHaptics.tick(context)
                                    VoiceMatchStore.updatePhraseSamples(context, phraseCfg.id, emptyList())
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Сбросить голос",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    trainingPhrase?.let { target ->
        VoiceMatchTrainingDialog(
            phraseConfig = target,
            onDismiss = { trainingPhrase = null },
            onCompleted = { samples ->
                VoiceMatchStore.updatePhraseSamples(context, target.id, samples)
                VoiceMatchService.syncWithConfig(context)
                trainingPhrase = null
            }
        )
    }

    editingPhrase?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.phrase) }
        AlertDialog(
            onDismissRequest = { editingPhrase = null },
            title = { Text("Изменить фразу") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Фраза активации") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = text.trim()
                        if (clean.isNotEmpty()) {
                            VoiceMatchStore.update(context) { c ->
                                c.copy(phrases = c.phrases.map {
                                    if (it.id == target.id) {
                                        if (it.phrase == clean) it else it.copy(phrase = clean, samples = emptyList())
                                    } else it
                                })
                            }
                        }
                        editingPhrase = null
                    }
                ) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { editingPhrase = null }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun VoiceMatchTrainingDialog(
    phraseConfig: WakePhraseConfig,
    onDismiss: () -> Unit,
    onCompleted: (List<WakePhraseSample>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var recorded by remember { mutableStateOf<List<WakePhraseSample>>(emptyList()) }
    var voiceLevel by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf("Произнеси фразу обычным голосом") }
    var isRecording by remember { mutableStateOf(false) }

    // Pause background VoiceMatchService while recording enrollment samples
    DisposableEffect(Unit) {
        VoiceMatchService.setTemporarilyPaused(true)
        onDispose {
            VoiceMatchService.setTemporarilyPaused(false)
        }
    }

    val animatedScale by animateFloatAsState(
        targetValue = 1f + voiceLevel * 0.35f,
        animationSpec = tween(durationMillis = 80),
        label = "voiceMatchMicPulse"
    )

    LaunchedEffect(recorded.size) {
        if (recorded.size >= VoiceMatchStore.REQUIRED_SAMPLES) {
            NimbusHaptics.confirm(context)
            statusText = "Готово! Голос запомнен"
            delay(450L)
            onCompleted(recorded)
            return@LaunchedEffect
        }
        isRecording = true
        val stepNum = recorded.size + 1
        statusText = "Шаг $stepNum из ${VoiceMatchStore.REQUIRED_SAMPLES}: скажи «${phraseConfig.phrase}»"
        while (recorded.size < VoiceMatchStore.REQUIRED_SAMPLES) {
            val res = VoiceMatchEnrollmentRecorder.captureSingleUtterance(
                onLevel = { lvl -> voiceLevel = lvl },
                onSpeechDetected = { statusText = "Слушаю..." }
            )
            when (res) {
                is EnrollmentCaptureResult.Success -> {
                    NimbusHaptics.tick(context)
                    recorded = recorded + res.sample
                    break
                }
                is EnrollmentCaptureResult.Retry -> {
                    statusText = res.reason
                    delay(750L)
                    statusText = "Шаг $stepNum из ${VoiceMatchStore.REQUIRED_SAMPLES}: скажи «${phraseConfig.phrase}»"
                }
            }
        }
        isRecording = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Обучение Voice Match",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "«${phraseConfig.phrase}»",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                Box(
                    modifier = Modifier.size(92.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .scale(animatedScale)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                    )
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (recorded.size >= VoiceMatchStore.REQUIRED_SAMPLES) {
                                Icons.Rounded.Check
                            } else {
                                Icons.Rounded.Mic
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(VoiceMatchStore.REQUIRED_SAMPLES) { idx ->
                        val done = idx < recorded.size
                        Box(
                            modifier = Modifier
                                .size(width = if (done) 28.dp else 14.dp, height = 10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(
                                    if (done) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    }
                                )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}
