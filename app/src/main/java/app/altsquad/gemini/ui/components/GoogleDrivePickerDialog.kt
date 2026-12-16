package app.altsquad.gemini.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private const val DESKTOP_WEBVIEW_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

data class DetectedDriveFile(
    val fileId: String,
    val driveKind: String,
    val title: String
)

private val DRIVE_PATTERNS = listOf(
    "document" to Regex("docs\\.google\\.com/document/d/([a-zA-Z0-9_-]{15,})"),
    "spreadsheets" to Regex("docs\\.google\\.com/spreadsheets/d/([a-zA-Z0-9_-]{15,})"),
    "presentation" to Regex("docs\\.google\\.com/presentation/d/([a-zA-Z0-9_-]{15,})"),
    "file" to Regex("drive\\.google\\.com/file/d/([a-zA-Z0-9_-]{15,})"),
    "file" to Regex("drive\\.google\\.com/open\\?[^#]*\\bid=([a-zA-Z0-9_-]{15,})")
)

private fun detectDriveFile(url: String?, title: String?): DetectedDriveFile? {
    if (url.isNullOrBlank()) return null
    for ((kind, rx) in DRIVE_PATTERNS) {
        val hit = rx.find(url) ?: continue
        val clean = title
            ?.replace(" - Google Диск", "", ignoreCase = true)
            ?.replace(" - Google Drive", "", ignoreCase = true)
            ?.replace(" - Google Документы", "", ignoreCase = true)
            ?.replace(" - Google Docs", "", ignoreCase = true)
            ?.replace(" - Google Таблицы", "", ignoreCase = true)
            ?.replace(" - Google Sheets", "", ignoreCase = true)
            ?.replace(" - Google Презентации", "", ignoreCase = true)
            ?.replace(" - Google Slides", "", ignoreCase = true)
            ?.trim()
            ?.takeIf { it.isNotBlank() && !it.startsWith("http") }
            ?: "Файл Google Диска"
        return DetectedDriveFile(fileId = hit.groupValues[1], driveKind = kind, title = clean)
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleDrivePickerDialog(
    onDismiss: () -> Unit,
    onAttachDriveFile: (fileId: String, driveKind: String, title: String) -> Unit,
    onOpenLocalFilesFallback: () -> Unit
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var canGoBack by remember { mutableStateOf(false) }
    var pageTitle by remember { mutableStateOf("Выбор файла") }
    var selectedFile by remember { mutableStateOf<DetectedDriveFile?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Выбор файла",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = selectedFile?.title ?: "Google Диск",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            val wv = webViewRef
                            if (wv != null && wv.canGoBack()) wv.goBack() else onDismiss()
                        }) {
                            Icon(
                                imageVector = if (canGoBack) Icons.Rounded.ArrowBack else Icons.Rounded.Close,
                                contentDescription = if (canGoBack) "Назад" else "Закрыть"
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "Обновить")
                        }
                        IconButton(onClick = {
                            onDismiss()
                            onOpenLocalFilesFallback()
                        }) {
                            Icon(imageVector = Icons.Rounded.FolderOpen, contentDescription = "Локальные файлы")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = onDismiss) {
                                Text("Отмена")
                            }
                            Button(
                                enabled = selectedFile != null,
                                onClick = {
                                    val f = selectedFile ?: return@Button
                                    onAttachDriveFile(f.fileId, f.driveKind, f.title)
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.padding(start = 8.dp)
                            ) {
                                Text("Выбрать")
                            }
                        }
                    }
                }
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
                        WebView(ctx).apply {
                            webViewRef = this
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                            cm.flush()

                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.userAgentString = DESKTOP_WEBVIEW_UA
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            settings.setSupportMultipleWindows(false)

                            webChromeClient = object : WebChromeClient() {
                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (!title.isNullOrBlank()) {
                                        pageTitle = title
                                        detectDriveFile(view?.url, title)?.let { selectedFile = it }
                                    }
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url?.toString().orEmpty()
                                    val lower = url.lowercase()
                                    // Never bounce to native Google Drive app or Play Store
                                    if (lower.startsWith("intent:") ||
                                        lower.startsWith("market:") ||
                                        lower.startsWith("vnd.") ||
                                        lower.contains("play.google.com/store") ||
                                        lower.contains("drive.google.com/drive/download")
                                    ) {
                                        return true
                                    }
                                    detectDriveFile(url, view?.title)?.let {
                                        selectedFile = it
                                    }
                                    return false
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isLoading = true
                                    canGoBack = view?.canGoBack() == true
                                    selectedFile = detectDriveFile(url, view?.title)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                    canGoBack = view?.canGoBack() == true
                                    selectedFile = detectDriveFile(url, view?.title ?: pageTitle)
                                }
                            }
                            loadUrl("https://drive.google.com/drive/my-drive")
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
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { webViewRef?.destroy() }
            webViewRef = null
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun LibraryWebViewExtractor(
    enabled: Boolean,
    onLibraryCaptured: (rawResponse: String, innerPayload: String?) -> Unit
) {
    if (!enabled) return
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val observerScript = remember {
        """
        (function(){
          if(window.__nLibReady) return;
          window.__nLibReady = true;
          function readReqInner(raw){
            try{
              if(typeof raw!=='string') return '';
              var p=new URLSearchParams(raw).get('f.req');
              if(!p) return '';
              var a=JSON.parse(p);
              return (a&&a[0]&&a[0][0]&&a[0][0][1])?String(a[0][0][1]):'';
            }catch(e){return '';}
          }
          var xo=XMLHttpRequest.prototype.open;
          var xs=XMLHttpRequest.prototype.send;
          XMLHttpRequest.prototype.open=function(m,u){this.__u=String(u||'');return xo.apply(this,arguments);};
          XMLHttpRequest.prototype.send=function(b){
            var u=this.__u||'';
            if(u.indexOf('jGArJ')!==-1){
              var inner=readReqInner(b);
              this.addEventListener('load',function(){
                if(window.NimbusBridge&&this.responseText){
                  window.NimbusBridge.deliver(this.responseText,inner);
                }
              });
            }
            return xs.apply(this,arguments);
          };
        })();
        """.trimIndent()
    }

    AndroidView(
        modifier = Modifier
            .size(1.dp)
            .alpha(0f),
        factory = { ctx ->
            WebView(ctx).apply {
                webViewRef = this
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(this, true)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString = DESKTOP_WEBVIEW_UA
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun deliver(raw: String, inner: String) {
                            if (raw.isNotBlank()) {
                                onLibraryCaptured(raw, inner.takeIf { it.isNotBlank() })
                            }
                        }
                    },
                    "NimbusBridge"
                )
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        view?.evaluateJavascript(observerScript, null)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        view?.evaluateJavascript(observerScript, null)
                    }
                }
                loadUrl("https://gemini.google.com/library")
            }
        }
    )

    DisposableEffect(Unit) {
        onDispose {
            runCatching { webViewRef?.destroy() }
            webViewRef = null
        }
    }
}
