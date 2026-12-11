package space.moltenstar.nimbus.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import space.moltenstar.nimbus.data.AppSettings
import space.moltenstar.nimbus.data.GitDiffResponse
import space.moltenstar.nimbus.data.ProviderInfo
import space.moltenstar.nimbus.data.SessionDto
import space.moltenstar.nimbus.runtime.LocalDaemonStatus
import space.moltenstar.nimbus.ui.theme.CodeFontFamily

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ServerSettingsSheet(
    settings: AppSettings,
    localStatus: LocalDaemonStatus,
    daemonInfo: String?,
    onSave: (AppSettings, Boolean) -> Unit,
    onRestartLocal: () -> Unit,
    onDismiss: () -> Unit,
) {
    var useLocal by remember { mutableStateOf(settings.useLocalDaemon) }
    var url by remember { mutableStateOf(settings.serverUrl) }
    var token by remember { mutableStateOf(settings.authToken) }
    var useMonet by remember { mutableStateOf(settings.useMonet) }
    var amoled by remember { mutableStateOf(settings.amoledBlack) }
    var haptics by remember { mutableStateOf(settings.hapticsEnabled) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Nimbus Runtime & Theme", style = MaterialTheme.typography.headlineSmall)
            if (daemonInfo != null) {
                Text(
                    text = daemonInfo,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Text("Execution Mode", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = useLocal,
                    onClick = { useLocal = true },
                    label = { Text("On-Device (Alpine Linux)") },
                )
                FilterChip(
                    selected = !useLocal,
                    onClick = { useLocal = false },
                    label = { Text("Remote Server (VPS)") },
                )
            }

            if (useLocal) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val daemonState = when {
                            localStatus.running -> "Running on 127.0.0.1:8787"
                            localStatus.starting -> "Starting..."
                            !localStatus.binaryPresent -> "Embedded binary missing in this APK"
                            else -> "Stopped"
                        }
                        val alpineState = when {
                            localStatus.alpineReady -> "Ready (proot + Alpine 3.21)"
                            localStatus.prootPresent -> "Initializing on start"
                            else -> "Fallback (/system/bin/sh)"
                        }
                        Text(
                            text = "Daemon: $daemonState",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Shell: $alpineState",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (localStatus.workspacePath.isNotBlank()) {
                            Text(
                                text = "Workspace: ${localStatus.workspacePath}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = CodeFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = {
                                onRestartLocal()
                                onDismiss()
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Restart Local Runtime")
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Daemon URL (VPS / Tailscale)") },
                    placeholder = { Text("http://100.x.x.x:8787") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Bearer Token (optional)") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            HorizontalDivider()
            SettingSwitchRow("Monet Dynamic Color (Android 12+)", useMonet) { useMonet = it }
            SettingSwitchRow("AMOLED Pure Black", amoled) { amoled = it }
            SettingSwitchRow("Tactile Haptics", haptics) { haptics = it }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    onSave(
                        AppSettings(
                            useLocalDaemon = useLocal,
                            serverUrl = url,
                            authToken = token,
                            useMonet = useMonet,
                            amoledBlack = amoled,
                            hapticsEnabled = haptics,
                        ),
                        true,
                    )
                    onDismiss()
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
            ) {
                Text(if (useLocal) "Save & Use Local Runtime" else "Save & Connect")
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SettingSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ModelPickerSheet(
    providers: List<ProviderInfo>,
    activeSession: SessionDto?,
    onApply: (provider: String, model: String, approvalMode: String) -> Unit,
    onSaveKey: (provider: String, apiKey: String, baseUrl: String?, setDefault: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedProvider by remember { mutableStateOf(activeSession?.provider ?: "gemini") }
    var selectedModel by remember { mutableStateOf(activeSession?.model ?: "gemini-2.5-pro") }
    var selectedMode by remember { mutableStateOf(activeSession?.approvalMode ?: "suggest") }
    var apiKeyInput by remember { mutableStateOf("") }
    var baseUrlInput by remember { mutableStateOf("") }

    val providerObj = providers.firstOrNull { it.name == selectedProvider }
    val showBaseUrl = selectedProvider in setOf("custom", "ollama", "lmstudio")

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Provider, API Key & Model", style = MaterialTheme.typography.headlineSmall)

            Text("Provider (${providers.size} built-in)", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                providers.forEach { p ->
                    FilterChip(
                        selected = p.name == selectedProvider,
                        onClick = {
                            selectedProvider = p.name
                            selectedModel = p.defaultModel
                            apiKeyInput = ""
                        },
                        label = {
                            val marker = if (p.hasKey) " [ok]" else ""
                            Text("${p.name}$marker")
                        },
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val keyState = if (providerObj?.hasKey == true) "Configured" else "Not set"
                    Text(
                        text = "API Key for $selectedProvider ($keyState)",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("Paste API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (showBaseUrl) {
                        OutlinedTextField(
                            value = baseUrlInput,
                            onValueChange = { baseUrlInput = it },
                            label = { Text("Base URL (optional)") },
                            placeholder = { Text("http://127.0.0.1:11434/v1") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            if (apiKeyInput.isNotBlank()) {
                                onSaveKey(
                                    selectedProvider,
                                    apiKeyInput,
                                    baseUrlInput.takeIf { it.isNotBlank() },
                                    true,
                                )
                                apiKeyInput = ""
                            }
                        },
                        enabled = apiKeyInput.isNotBlank(),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save API Key")
                    }
                }
            }

            if (providerObj != null && providerObj.models.isNotEmpty()) {
                Text("Model", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    providerObj.models.forEach { m ->
                        FilterChip(
                            selected = m == selectedModel,
                            onClick = { selectedModel = m },
                            label = { Text(m) },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = selectedModel,
                onValueChange = { selectedModel = it },
                label = { Text("Custom model ID") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Approval Policy", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("suggest", "auto-edit", "full-auto").forEach { mode ->
                    FilterChip(
                        selected = selectedMode == mode,
                        onClick = { selectedMode = mode },
                        label = { Text(mode) },
                    )
                }
            }

            Button(
                onClick = {
                    onApply(selectedProvider, selectedModel, selectedMode)
                    onDismiss()
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
            ) {
                Text("Apply to Session")
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceInspectorSheet(
    files: List<String>,
    gitDiff: GitDiffResponse?,
    onDismiss: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Git Diff") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Files (${files.size})") })
            }
            if (tab == 0) {
                Column(modifier = Modifier.padding(16.dp)) {
                    val status = gitDiff?.status.orEmpty().trim()
                    if (status.isNotEmpty()) {
                        Text("Status", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(status, fontFamily = CodeFontFamily, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                    }
                    val diff = gitDiff?.diff.orEmpty()
                    if (diff.isBlank()) {
                        Text("No unstaged changes.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        ColoredDiffBlock(diff = diff)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(files) { file ->
                        Text(
                            text = file,
                            fontFamily = CodeFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}
