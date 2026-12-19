package app.altsquad.gemini.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import app.altsquad.gemini.network.GeminiLiveClient
import app.altsquad.gemini.network.LiveConnectionState
import app.altsquad.gemini.network.LiveTranscriptItem
import app.altsquad.gemini.ui.components.NimbusHaptics
import app.altsquad.gemini.ui.theme.expressiveSpatialSpring

private val AI_STUDIO_KEY_REGEX = Regex("AIza[0-9A-Za-z_-]{35}")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiLiveScreen(
    apiKey: String?,
    accountEmail: String?,
    isGuestMode: Boolean,
    initialVoiceName: String = GeminiLiveClient.DEFAULT_VOICE,
    onVoiceNameChange: (String) -> Unit = {},
    onPrepareWebViewCookies: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onImportGoogleServicesJson: (String) -> Boolean,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    var showSetup by remember(apiKey) { mutableStateOf(apiKey.isNullOrBlank()) }
    var showAiStudioWebView by remember { mutableStateOf(false) }
    var selectedVoice by remember(initialVoiceName) {
        mutableStateOf(initialVoiceName.ifBlank { GeminiLiveClient.DEFAULT_VOICE })
    }
    var setupStatusMessage by remember { mutableStateOf<String?>(null) }

    val liveClient = remember { GeminiLiveClient() }

    DisposableEffect(liveClient) {
        onDispose {
            liveClient.release()
        }
    }

    val jsonPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (raw.isNullOrBlank()) {
            setupStatusMessage = "Не удалось прочитать выбранный файл"
            return@rememberLauncherForActivityResult
        }
        val ok = onImportGoogleServicesJson(raw)
        if (ok) {
            setupStatusMessage = null
            showSetup = false
        } else {
            setupStatusMessage = "В файле не найден API-ключ (current_key)"
        }
    }

    if (showAiStudioWebView) {
        AiStudioKeyWebViewOverlay(
            onPrepareWebViewCookies = onPrepareWebViewCookies,
            onKeyCaptured = { key ->
                NimbusHaptics.confirm(context)
                onSaveApiKey(key)
                showAiStudioWebView = false
                showSetup = false
                setupStatusMessage = null
            },
            onClose = { showAiStudioWebView = false }
        )
        return
    }

    if (showSetup || apiKey.isNullOrBlank()) {
        LiveKeySetupScreen(
            currentKey = apiKey,
            accountEmail = accountEmail,
            isGuestMode = isGuestMode,
            statusMessage = setupStatusMessage,
            onOpenAiStudio = {
                NimbusHaptics.tick(context)
                onPrepareWebViewCookies()
                showAiStudioWebView = true
            },
            onImportJson = {
                NimbusHaptics.tick(context)
                jsonPickerLauncher.launch(arrayOf("application/json", "*/*"))
            },
            onSaveManualKey = { key ->
                val clean = key.trim()
                if (clean.length < 20) {
                    setupStatusMessage = "Ключ выглядит слишком коротким"
                } else {
                    NimbusHaptics.confirm(context)
                    onSaveApiKey(clean)
                    setupStatusMessage = null
                    showSetup = false
                }
            },
            onClearKey = {
                NimbusHaptics.warning(context)
                liveClient.disconnect()
                onClearApiKey()
                setupStatusMessage = "Ключ удалён для текущего аккаунта"
            },
            onBackToLive = if (!apiKey.isNullOrBlank()) {
                { showSetup = false }
            } else null,
            onNavigateBack = onNavigateBack
        )
        return
    }

    LiveVoiceSessionContent(
        liveClient = liveClient,
        apiKey = apiKey,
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
private fun LiveKeySetupScreen(
    currentKey: String?,
    accountEmail: String?,
    isGuestMode: Boolean,
    statusMessage: String?,
    onOpenAiStudio: () -> Unit,
    onImportJson: () -> Unit,
    onSaveManualKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onBackToLive: (() -> Unit)?,
    onNavigateBack: () -> Unit
) {
    var manualKey by remember { mutableStateOf("") }
    val accountLabel = when {
        !accountEmail.isNullOrBlank() -> accountEmail
        isGuestMode -> "Гостевой режим"
        else -> "Текущий аккаунт"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Подключение Gemini Live") },
                navigationIcon = {
                    IconButton(onClick = { onBackToLive?.invoke() ?: onNavigateBack() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(24.dp))
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Личный бесплатный Live API",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Привязка к аккаунту: $accountLabel. Ключ хранится локально в зашифрованном хранилище и даёт свой бесплатный лимит Google AI Studio.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!currentKey.isNullOrBlank()) {
                val masked = if (currentKey.length > 10) {
                    "${currentKey.take(6)}...${currentKey.takeLast(4)}"
                } else {
                    "****"
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Активный ключ",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = masked,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        IconButton(onClick = onClearKey) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Удалить ключ",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "1. Быстро через Google AI Studio",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Откроется AI Studio с уже подставленными куками текущего аккаунта. Нажмите Create API key — Nimbus сам перехватит ключ и подключит Live.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenAiStudio,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Открыть AI Studio (с куками аккаунта)")
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "2. Импорт google-services.json",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Если у вас уже есть проект Firebase (тариф Spark), выберите файл google-services.json — Nimbus извлечёт API-ключ автоматически.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilledTonalButton(
                        onClick = onImportJson,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Выбрать google-services.json")
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "3. Вставить API-ключ вручную",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = manualKey,
                        onValueChange = { manualKey = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        placeholder = { Text("AIzaSy...") },
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) }
                    )
                    OutlinedButton(
                        onClick = { onSaveManualKey(manualKey) },
                        enabled = manualKey.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Сохранить и запустить Live")
                    }
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiStudioKeyWebViewOverlay(
    onPrepareWebViewCookies: () -> Unit,
    onKeyCaptured: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var detectedKey by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Cookies are synced synchronously inside AndroidView factory before loadUrl

    val bridge = remember {
        object {
            @JavascriptInterface
            fun onKeyDetected(rawKey: String) {
                val match = AI_STUDIO_KEY_REGEX.find(rawKey)?.value ?: return
                detectedKey = match
            }
        }
    }

    val injectObserverJs = remember {
        """
        (function() {
          if (window.__nimbusAiStudioObserver) return;
          window.__nimbusAiStudioObserver = true;
          var keyRegex = /AIza[0-9A-Za-z_-]{35}/g;
          function report(text) {
            if (!text) return;
            var matches = String(text).match(keyRegex);
            if (matches && matches.length > 0 && window.NimbusKeyBridge) {
              window.NimbusKeyBridge.onKeyDetected(matches[matches.length - 1]);
            }
          }
          function scanDom() {
            try {
              if (document.body) report(document.body.innerText);
              var inputs = document.querySelectorAll('input, textarea');
              for (var i = 0; i < inputs.length; i++) {
                report(inputs[i].value);
              }
            } catch (e) {}
          }
          try {
            if (navigator.clipboard && navigator.clipboard.writeText) {
              var origWrite = navigator.clipboard.writeText.bind(navigator.clipboard);
              navigator.clipboard.writeText = function(t) {
                report(t);
                return origWrite(t);
              };
            }
          } catch (e) {}
          var mo = new MutationObserver(function() { scanDom(); });
          if (document.documentElement) {
            mo.observe(document.documentElement, { childList: true, subtree: true, characterData: true });
          }
          setInterval(scanDom, 1500);
          scanDom();
        })();
        """.trimIndent()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Google AI Studio", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Создайте или скопируйте API-ключ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        val found = AI_STUDIO_KEY_REGEX.find(clipText)?.value
                        if (found != null) {
                            onKeyCaptured(found)
                        }
                    }) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = "Вставить ключ из буфера")
                    }
                    IconButton(onClick = { webViewRef?.reload() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Обновить")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    onPrepareWebViewCookies()
                    WebView(ctx).apply {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                        cm.flush()
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            userAgentString = settings.userAgentString.replace("; wv", "")
                        }
                        addJavascriptInterface(bridge, "NimbusKeyBridge")
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean = false

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isLoading = false
                                view?.evaluateJavascript(injectObserverJs, null)
                            }
                        }
                        loadUrl("https://aistudio.google.com/apikey")
                        webViewRef = this
                    }
                }
            )

            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                )
            }

            AnimatedVisibility(
                visible = detectedKey != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                val key = detectedKey.orEmpty()
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Ключ AI Studio обнаружен",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = if (key.length > 10) "${key.take(6)}...${key.takeLast(4)}" else key,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        Button(
                            onClick = { onKeyCaptured(key) },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Подключить")
                        }
                    }
                }
            }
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
