package app.altsquad.gemini.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebStorage
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.altsquad.gemini.data.CookieVault
import app.altsquad.gemini.ui.components.GeminiSparkle

private const val GOOGLE_LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?continue=https://gemini.google.com/app"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthWebViewScreen(
    canNavigateBack: Boolean,
    onNavigateBack: () -> Unit,
    onCookiesCaptured: (Map<String, String>) -> Unit,
    onImportRawCookies: (String) -> String?,
    onContinueAsGuest: () -> Unit = {}
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("Вход через Google", "Импорт кук")

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GeminiSparkle(size = 20.dp)
                        Text(
                            text = "Вход в Nimbus",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                },
                navigationIcon = {
                    if (canNavigateBack) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Назад"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                tabs.forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = tabs.size
                        )
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            if (selectedTab == 0) {
                GoogleWebViewAuthTab(
                    onCookiesCaptured = onCookiesCaptured,
                    onContinueAsGuest = onContinueAsGuest,
                    modifier = Modifier.weight(1f)
                )
            } else {
                ManualCookieImportTab(
                    onImportRawCookies = onImportRawCookies,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GoogleWebViewAuthTab(
    onCookiesCaptured: (Map<String, String>) -> Unit,
    onContinueAsGuest: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isLoading by remember { mutableStateOf(true) }
    var progress by remember { mutableIntStateOf(0) }
    var statusMessage by remember {
        mutableStateOf("Войдите в аккаунт Google. Сессия сохранится автоматически.")
    }
    var capturedAlready by remember { mutableStateOf(false) }

    fun captureCookiesFromManager(): Map<String, String> {
        val cm = CookieManager.getInstance()
        cm.flush()
        val origins = listOf(
            "https://accounts.google.com",
            "https://www.google.com",
            "https://gemini.google.com"
        )
        val merged = linkedMapOf<String, String>()
        for (origin in origins) {
            val raw = cm.getCookie(origin) ?: continue
            for (segment in raw.split(';')) {
                val trimmed = segment.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    val name = trimmed.substring(0, eq).trim()
                    val value = trimmed.substring(eq + 1).trim()
                    if (name.isNotEmpty() && value.isNotEmpty()) {
                        merged[name] = value
                    }
                }
            }
        }
        return merged
    }

    fun tryAutoCapture(currentUrl: String?) {
        if (capturedAlready) return
        val isGeminiUrl = currentUrl?.contains("gemini.google.com", ignoreCase = true) == true
        if (!isGeminiUrl) return

        val cookies = captureCookiesFromManager()
        if (!cookies[CookieVault.PRIMARY_SESSION_COOKIE].isNullOrBlank()) {
            capturedAlready = true
            onCookiesCaptured(cookies)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (isLoading) {
            LinearProgressIndicator(
                progress = { (progress.coerceIn(5, 100)) / 100f },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Box(modifier = Modifier.weight(1f)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            cacheMode = WebSettings.LOAD_DEFAULT
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            userAgentString = buildCleanChromeUserAgent(userAgentString)
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                                isLoading = newProgress < 100
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val url = request?.url?.toString()
                                tryAutoCapture(url)
                                return false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isLoading = false
                                tryAutoCapture(url)
                            }
                        }

                        clearCache(true)
                        clearHistory()
                        WebStorage.getInstance().deleteAllData()
                        cm.removeAllCookies {
                            cm.flush()
                            post {
                                loadUrl(GOOGLE_LOGIN_URL)
                            }
                        }
                    }
                }
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = {
                        val cookies = captureCookiesFromManager()
                        if (!cookies[CookieVault.PRIMARY_SESSION_COOKIE].isNullOrBlank()) {
                            capturedAlready = true
                            onCookiesCaptured(cookies)
                        } else {
                            statusMessage =
                                "Cookie __Secure-1PSID пока не найден. Завершите вход в Google и откройте gemini.google.com."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Я вошёл, забрать сессию")
                }
                androidx.compose.material3.TextButton(
                    onClick = onContinueAsGuest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Продолжить без аккаунта")
                }
            }
        }
    }
}

@Composable
private fun ManualCookieImportTab(
    onImportRawCookies: (String) -> String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var rawText by rememberSaveable { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { content ->
                if (!content.isNullOrBlank()) {
                    rawText = content
                    errorMessage = null
                } else {
                    errorMessage = "Выбранный файл пуст."
                }
            }.onFailure {
                errorMessage = "Не удалось прочитать выбранный файл."
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cookie,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Поддерживаемые форматы",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Вставьте заголовок Cookie:, JSON из Cookie-Editor или файл Netscape cookies.txt с активным __Secure-1PSID.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        OutlinedTextField(
            value = rawText,
            onValueChange = {
                rawText = it
                errorMessage = null
            },
            label = { Text("Содержимое кук") },
            placeholder = { Text("__Secure-1PSID=...; __Secure-1PSIDTS=...") },
            minLines = 6,
            maxLines = 12,
            isError = errorMessage != null,
            supportingText = errorMessage?.let { msg ->
                { Text(text = msg, color = MaterialTheme.colorScheme.error) }
            },
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        )

        FilledTonalButton(
            onClick = {
                filePickerLauncher.launch(arrayOf("text/plain", "application/json", "*/*"))
            },
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Выбрать файл (.txt / .json)")
        }

        Button(
            onClick = {
                errorMessage = onImportRawCookies(rawText)
            },
            enabled = rawText.isNotBlank(),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Login,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Войти по кукам")
        }
    }
}

private fun buildCleanChromeUserAgent(defaultUa: String): String {
    val cleaned = defaultUa
        .replace("; wv)", ")")
        .replace(Regex("Version/\\d+\\.\\d+\\s+"), "")
        .trim()
    return if (cleaned.isNotBlank() && cleaned.contains("Chrome/")) {
        cleaned
    } else {
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
