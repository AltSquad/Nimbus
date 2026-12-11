package space.moltenstar.nimbus.ui

import android.view.HapticFeedbackConstants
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import space.moltenstar.nimbus.data.TimelineItem
import space.moltenstar.nimbus.ui.components.ColoredDiffBlock
import space.moltenstar.nimbus.ui.components.ModelPickerSheet
import space.moltenstar.nimbus.ui.components.ServerSettingsSheet
import space.moltenstar.nimbus.ui.components.ThinkingCard
import space.moltenstar.nimbus.ui.components.ToolExecutionCard
import space.moltenstar.nimbus.ui.components.WorkspaceInspectorSheet
import space.moltenstar.nimbus.ui.theme.NimbusTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NimbusApp(vm: NimbusViewModel) {
    val state by vm.state.collectAsState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    var showServerSheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showInspectorSheet by remember { mutableStateOf(false) }
    var promptText by remember { mutableStateOf("") }

    fun haptic(constant: Int = HapticFeedbackConstants.CLOCK_TICK) {
        if (state.settings.hapticsEnabled) {
            view.performHapticFeedback(constant)
        }
    }

    NimbusTheme(
        useMonet = state.settings.useMonet,
        amoledBlack = state.settings.amoledBlack,
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Nimbus", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                        FilledIconButton(
                            onClick = {
                                haptic()
                                vm.newSession()
                                scope.launch { drawerState.close() }
                            },
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "New session")
                        }
                    }
                    state.sessions.forEach { session ->
                        NavigationDrawerItem(
                            label = {
                                Column {
                                    Text(session.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${session.provider}:${session.model}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            selected = session.id == state.activeSession?.id,
                            onClick = {
                                haptic()
                                vm.selectSession(session)
                                scope.launch { drawerState.close() }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                        )
                    }
                }
            },
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Rounded.Menu, contentDescription = "Sessions")
                            }
                        },
                        title = {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (state.connected) Color(0xFF4CAF50) else MaterialTheme.colorScheme.error)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = state.activeSession?.title ?: "Nimbus",
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                state.activeSession?.let { s ->
                                    Text(
                                        text = "${s.provider} • ${s.model} • ${s.approvalMode}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.clickable {
                                            haptic()
                                            showModelSheet = true
                                        },
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(onClick = {
                                haptic()
                                vm.undoLastEdit()
                            }) {
                                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo edit")
                            }
                            IconButton(onClick = {
                                haptic()
                                vm.loadWorkspaceInspector()
                                showInspectorSheet = true
                            }) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = "Workspace & Git Diff")
                            }
                            IconButton(onClick = {
                                haptic()
                                showServerSheet = true
                            }) {
                                Icon(Icons.Rounded.Settings, contentDescription = "Server Settings")
                            }
                        },
                    )
                },
                bottomBar = {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .navigationBarsPadding(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            IconButton(onClick = {
                                haptic()
                                showModelSheet = true
                            }) {
                                Icon(Icons.Rounded.Tune, contentDescription = "Model & Mode")
                            }
                            TextField(
                                value = promptText,
                                onValueChange = { promptText = it },
                                placeholder = { Text("Ask Nimbus to edit, search, or run…") },
                                maxLines = 5,
                                shape = RoundedCornerShape(28.dp),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            FilledIconButton(
                                onClick = {
                                    if (promptText.isNotBlank()) {
                                        haptic(HapticFeedbackConstants.CONFIRM)
                                        vm.sendPrompt(promptText)
                                        promptText = ""
                                    }
                                },
                                enabled = promptText.isNotBlank() && state.connected && !state.isBusy,
                                modifier = Modifier.size(50.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
                            }
                        }
                    }
                },
            ) { innerPadding ->
                val listState = rememberLazyListState()
                LaunchedEffect(state.timeline.size) {
                    if (state.timeline.isNotEmpty()) {
                        listState.animateScrollToItem(state.timeline.lastIndex)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    state.statusBanner?.let { banner ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showServerSheet = true },
                        ) {
                            Text(
                                text = "$banner  •  Tap to configure",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }

                    if (state.timeline.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Nimbus",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.height(8.dp))
                                val modeTag = when {
                                    state.health?.alpineReady == true -> "On-device Alpine Linux"
                                    state.settings.useLocalDaemon && state.connected -> "On-device Local Daemon"
                                    state.connected -> "Remote Daemon"
                                    else -> "Starting local runtime..."
                                }
                                Text(
                                    text = modeTag,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = state.health?.workspace?.ifBlank { null }
                                        ?: "Local workspace ready on your device",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val activeHasKey = state.providers.firstOrNull {
                                    it.name == state.activeSession?.provider
                                }?.hasKey ?: false
                                if (state.connected && !activeHasKey) {
                                    Spacer(Modifier.height(16.dp))
                                    FilledTonalButton(
                                        onClick = {
                                            haptic()
                                            showModelSheet = true
                                        },
                                        shape = RoundedCornerShape(50),
                                    ) {
                                        Text("Add API Key & Choose Model")
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.timeline, key = { it.id }) { item ->
                                when (item) {
                                    is TimelineItem.UserMessage -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                            ) {
                                                Text(
                                                    text = item.text,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                                )
                                            }
                                        }
                                    }
                                    is TimelineItem.AssistantMessage -> {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (item.thinking.isNotBlank()) {
                                                ThinkingCard(
                                                    thinking = item.thinking,
                                                    isStreaming = item.isStreaming && item.text.isBlank(),
                                                )
                                            }
                                            if (item.text.isNotBlank()) {
                                                Surface(
                                                    shape = RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                ) {
                                                    Column(modifier = Modifier.padding(16.dp)) {
                                                        Text(
                                                            text = item.text,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                        )
                                                        item.usage?.let { u ->
                                                            Spacer(Modifier.height(6.dp))
                                                            Text(
                                                                text = "${u.inputTokens} in • ${u.outputTokens} out",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    is TimelineItem.ToolCard -> {
                                        ToolExecutionCard(
                                            card = item,
                                            onApprove = {
                                                haptic(HapticFeedbackConstants.CONFIRM)
                                                vm.respondApproval(item.toolCallId, true)
                                            },
                                            onDeny = {
                                                haptic(HapticFeedbackConstants.REJECT)
                                                vm.respondApproval(item.toolCallId, false)
                                            },
                                        )
                                    }
                                    is TimelineItem.SystemNotice -> {
                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = if (item.isError) {
                                                MaterialTheme.colorScheme.errorContainer
                                            } else {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Text(
                                                    text = item.text,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (item.isError) {
                                                        MaterialTheme.colorScheme.onErrorContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSecondaryContainer
                                                    },
                                                )
                                                item.diff?.takeIf { it.isNotBlank() }?.let { d ->
                                                    Spacer(Modifier.height(8.dp))
                                                    ColoredDiffBlock(diff = d)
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

        if (showServerSheet) {
            ServerSettingsSheet(
                settings = state.settings,
                localStatus = state.localStatus,
                daemonInfo = state.health?.let {
                    val envTag = if (it.alpineReady) "Alpine Linux" else "Shell"
                    "Connected: nimbus v${it.version} • $envTag"
                },
                onSave = { updated, reconnect -> vm.updateSettings(updated, reconnect) },
                onRestartLocal = { vm.restartLocalDaemon() },
                onDismiss = { showServerSheet = false },
            )
        }
        if (showModelSheet) {
            ModelPickerSheet(
                providers = state.providers,
                activeSession = state.activeSession,
                onApply = { p, m, mode -> vm.updateActiveSessionConfig(p, m, mode) },
                onSaveKey = { p, key, baseUrl, setDef -> vm.saveProviderKey(p, key, baseUrl, setDef) },
                onDismiss = { showModelSheet = false },
            )
        }
        if (showInspectorSheet) {
            WorkspaceInspectorSheet(
                files = state.workspaceFiles,
                gitDiff = state.gitDiff,
                onDismiss = { showInspectorSheet = false },
            )
        }
    }
}
