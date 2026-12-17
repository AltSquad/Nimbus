package app.altsquad.gemini.network

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import app.altsquad.gemini.data.NetworkDebugLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object GeminiWebMediaBridge {

    private const val TAG = "GeminiWebMediaBridge"
    private const val GEMINI_APP_URL = "https://gemini.google.com/app"
    private const val JS_BRIDGE_NAME = "NimbusMediaBridge"
    private const val JS_CHUNK_SIZE = 32768

    private val mainHandler = Handler(Looper.getMainLooper())
    private val bridgeMutex = Mutex()
    private val activeRequests = ConcurrentHashMap<String, RequestCompleter>()
    private val pageReadyWaiters = mutableListOf<CompletableDeferred<Boolean>>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var webView: WebView? = null

    @Volatile
    private var lastUrl: String? = null

    @Volatile
    private var pageReady: Boolean = false

    @Volatile
    private var isLoadingGeminiPage: Boolean = false

    @Volatile
    private var activeNavWaiter: CompletableDeferred<String?>? = null

    private class RequestCompleter(
        private val outputStream: OutputStream,
        val deferred: CompletableDeferred<FetchOutcome>
    ) : Closeable {
        @Volatile
        var mimeType: String? = null

        @Volatile
        var totalSize: Long = -1L

        @Volatile
        private var closed: Boolean = false

        @Synchronized
        fun writeChunk(base64Chunk: String) {
            if (closed) return
            val bytes = Base64.decode(base64Chunk, Base64.DEFAULT)
            if (bytes.isNotEmpty()) {
                outputStream.write(bytes)
            }
        }

        @Synchronized
        fun finishSuccess() {
            if (closed) return
            runCatching { outputStream.flush() }
            close()
            deferred.complete(FetchOutcome.Success(mimeType))
        }

        @Synchronized
        fun finishError(error: String) {
            if (closed) return
            close()
            deferred.complete(FetchOutcome.Error(error))
        }

        @Synchronized
        override fun close() {
            if (closed) return
            closed = true
            runCatching { outputStream.close() }
        }
    }

    private sealed interface FetchOutcome {
        data class Success(val mimeType: String?) : FetchOutcome
        data class Error(val message: String) : FetchOutcome
    }

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
    }

    private fun resolveAppContext(): Context? {
        appContext?.let { return it }
        val resolved = runCatching {
            val atClass = Class.forName("android.app.ActivityThread")
            val method = atClass.getMethod("currentApplication")
            (method.invoke(null) as? Application)?.applicationContext
        }.getOrNull()
        if (resolved != null) {
            appContext = resolved
        }
        return resolved
    }

    suspend fun fetchImageViaNavigation(url: String, timeoutMs: Long = 25_000L): Pair<ByteArray, String?>? {
        if (url.isBlank()) return null
        val ctx = resolveAppContext() ?: return null
        val baos = ByteArrayOutputStream()
        val outcome = withTimeoutOrNull(timeoutMs) {
            bridgeMutex.withLock {
                val wvDeferred = CompletableDeferred<WebView?>()
                mainHandler.post {
                    wvDeferred.complete(runCatching { getOrCreateWebViewOnMain(ctx) }.getOrNull())
                }
                val view = wvDeferred.await() ?: return@withLock FetchOutcome.Error("WebView unavailable")

                val navDeferred = CompletableDeferred<String?>()
                activeNavWaiter = navDeferred
                mainHandler.post {
                    pageReady = false
                    isLoadingGeminiPage = false
                    view.loadUrl(url)
                }

                val finalUrl = withTimeoutOrNull(timeoutMs - 4_000L) { navDeferred.await() }
                activeNavWaiter = null
                if (finalUrl.isNullOrBlank()) {
                    return@withLock FetchOutcome.Error("Navigation timed out")
                }

                val requestId = UUID.randomUUID().toString()
                val deferred = CompletableDeferred<FetchOutcome>()
                val completer = RequestCompleter(baos, deferred)
                activeRequests[requestId] = completer
                try {
                    val quotedId = JSONObject.quote(requestId)
                    val extractJs = """
                        (function(reqId) {
                            function sendBase64(dataUrl, mime) {
                                var comma = dataUrl.indexOf(',');
                                if (comma < 0) {
                                    $JS_BRIDGE_NAME.onError(reqId, 'Invalid canvas dataUrl');
                                    return;
                                }
                                var b64 = dataUrl.substring(comma + 1);
                                $JS_BRIDGE_NAME.onMeta(reqId, mime, -1);
                                var step = 32768;
                                for (var i = 0; i < b64.length; i += step) {
                                    $JS_BRIDGE_NAME.onChunk(reqId, b64.substring(i, Math.min(i + step, b64.length)));
                                }
                                $JS_BRIDGE_NAME.onDone(reqId);
                            }
                            function tryExtract(attempt) {
                                try {
                                    var img = document.querySelector('img');
                                    if (img && img.complete && img.naturalWidth > 0 && img.naturalHeight > 0) {
                                        var c = document.createElement('canvas');
                                        c.width = img.naturalWidth;
                                        c.height = img.naturalHeight;
                                        var ctx2d = c.getContext('2d');
                                        ctx2d.drawImage(img, 0, 0);
                                        var dataUrl = c.toDataURL('image/png');
                                        sendBase64(dataUrl, 'image/png');
                                        return;
                                    }
                                    if (attempt < 15) {
                                        setTimeout(function() { tryExtract(attempt + 1); }, 150);
                                        return;
                                    }
                                    $JS_BRIDGE_NAME.onError(reqId, 'No decoded img at ' + window.location.href + ' (title=' + document.title + ')');
                                } catch (e) {
                                    $JS_BRIDGE_NAME.onError(reqId, 'Canvas extract error: ' + (e && e.message ? e.message : String(e)));
                                }
                            }
                            tryExtract(0);
                        })($quotedId);
                    """.trimIndent()
                    mainHandler.post {
                        runCatching { view.evaluateJavascript(extractJs, null) }.onFailure { err ->
                            activeRequests.remove(requestId)?.finishError(err.message ?: "JS eval failed")
                        }
                    }
                    deferred.await()
                } finally {
                    activeRequests.remove(requestId)?.close()
                }
            }
        } ?: FetchOutcome.Error("Timed out after ${timeoutMs}ms")

        return when (outcome) {
            is FetchOutcome.Success -> {
                val bytes = baos.toByteArray()
                if (bytes.isEmpty()) null else (bytes to (outcome.mimeType ?: "image/png"))
            }
            is FetchOutcome.Error -> {
                Log.w(TAG, "fetchImageViaNavigation failed for $url: ${outcome.message}")
                NetworkDebugLog.log(tag = "MediaBridge", method = "NAV", url = url, statusCode = null, error = outcome.message)
                null
            }
        }
    }

    suspend fun fetchBytes(url: String, timeoutMs: Long = 25_000L): Pair<ByteArray, String?>? {
        if (url.isBlank()) return null
        val baos = ByteArrayOutputStream()
        val outcome = executeFetch(url = url, outputStream = baos, timeoutMs = timeoutMs)
        return when (outcome) {
            is FetchOutcome.Success -> {
                val bytes = baos.toByteArray()
                if (bytes.isEmpty()) null else (bytes to outcome.mimeType)
            }
            is FetchOutcome.Error -> {
                Log.w(TAG, "fetchBytes failed for $url: ${outcome.message}")
                NetworkDebugLog.log(tag = "MediaBridge", method = "GET", url = url, statusCode = null, error = outcome.message)
                null
            }
        }
    }

    suspend fun downloadToFile(url: String, targetFile: File, timeoutMs: Long = 45_000L): Boolean {
        if (url.isBlank()) return false
        targetFile.parentFile?.mkdirs()
        val stream = withContext(Dispatchers.IO) {
            BufferedOutputStream(FileOutputStream(targetFile))
        }
        val outcome = try {
            executeFetch(url = url, outputStream = stream, timeoutMs = timeoutMs)
        } catch (t: Throwable) {
            runCatching { stream.close() }
            runCatching { targetFile.delete() }
            throw t
        }
        return when (outcome) {
            is FetchOutcome.Success -> {
                if (targetFile.exists() && targetFile.length() > 0L) {
                    true
                } else {
                    runCatching { targetFile.delete() }
                    false
                }
            }
            is FetchOutcome.Error -> {
                Log.w(TAG, "downloadToFile failed for $url: ${outcome.message}")
                NetworkDebugLog.log(tag = "MediaBridge", method = "GET", url = url, statusCode = null, error = outcome.message)
                runCatching { targetFile.delete() }
                false
            }
        }
    }

    private suspend fun executeFetch(
        url: String,
        outputStream: OutputStream,
        timeoutMs: Long
    ): FetchOutcome {
        val result = withTimeoutOrNull(timeoutMs) {
            bridgeMutex.withLock {
                val ctx = resolveAppContext()
                    ?: return@withLock FetchOutcome.Error("Application context unavailable")
                val parsedUri = runCatching { Uri.parse(url) }.getOrNull()
                val targetHost = parsedUri?.host?.lowercase(Locale.US).orEmpty()
                val targetScheme = parsedUri?.scheme?.lowercase(Locale.US) ?: "https"
                val sameOriginBase = if (targetHost.isNotEmpty()) {
                    "$targetScheme://$targetHost/"
                } else {
                    null
                }

                val view = if (sameOriginBase == null) {
                    ensureWebViewReady(timeoutMs)
                        ?: return@withLock FetchOutcome.Error("WebView unavailable or Gemini page not ready")
                } else {
                    val wvDeferred = CompletableDeferred<WebView?>()
                    mainHandler.post {
                        wvDeferred.complete(runCatching { getOrCreateWebViewOnMain(ctx) }.getOrNull())
                    }
                    wvDeferred.await() ?: return@withLock FetchOutcome.Error("WebView unavailable")
                }

                val requestId = UUID.randomUUID().toString()
                val deferred = CompletableDeferred<FetchOutcome>()
                val completer = RequestCompleter(outputStream, deferred)
                activeRequests[requestId] = completer

                try {
                    val js = buildFetchScript(requestId, url, sameOrigin = sameOriginBase != null)
                    mainHandler.post {
                        runCatching {
                            if (sameOriginBase != null) {
                                pageReady = false
                                isLoadingGeminiPage = false
                                lastUrl = sameOriginBase
                                val html = "<!DOCTYPE html><html><head><meta charset='utf-8'></head><body><script>$js</script></body></html>"
                                view.loadDataWithBaseURL(sameOriginBase, html, "text/html", "UTF-8", null)
                            } else {
                                view.evaluateJavascript(js, null)
                            }
                        }.onFailure { err ->
                            activeRequests.remove(requestId)?.finishError(
                                err.message ?: "evaluateJavascript failed"
                            )
                        }
                    }
                    deferred.await()
                } finally {
                    activeRequests.remove(requestId)?.close()
                }
            }
        }
        if (result == null) {
            runCatching { outputStream.close() }
            return FetchOutcome.Error("Timed out after ${timeoutMs}ms")
        }
        return result
    }

    private fun isGeminiHost(host: String): Boolean {
        return host == "gemini.google.com" || host.endsWith(".gemini.google.com")
    }

    suspend fun warmUpAndFetchHtml(url: String, timeoutMs: Long = 20_000L): Pair<String?, String>? {
        val ctx = resolveAppContext() ?: return null
        return withTimeoutOrNull(timeoutMs) {
            bridgeMutex.withLock {
                val wvDeferred = CompletableDeferred<WebView?>()
                mainHandler.post {
                    wvDeferred.complete(runCatching { getOrCreateWebViewOnMain(ctx) }.getOrNull())
                }
                val view = wvDeferred.await() ?: return@withLock null

                val finishDeferred = CompletableDeferred<String>()
                mainHandler.post {
                    pageReady = false
                    isLoadingGeminiPage = false
                    view.loadUrl(url)
                }

                val pollStart = System.currentTimeMillis()
                while (System.currentTimeMillis() - pollStart < timeoutMs - 2000L) {
                    kotlinx.coroutines.delay(350L)
                    if (pageReady) break
                }

                mainHandler.post {
                    runCatching { CookieManager.getInstance().flush() }
                    view.evaluateJavascript(
                        "(function(){return JSON.stringify({url:window.location.href,html:document.documentElement?document.documentElement.outerHTML:''});})();"
                    ) { raw ->
                        finishDeferred.complete(raw ?: "")
                    }
                }
                val rawJson = finishDeferred.await()
                val parsed = runCatching {
                    val unquoted = org.json.JSONTokener(rawJson).nextValue() as? String ?: ""
                    JSONObject(unquoted)
                }.getOrNull()
                val finalUrl = parsed?.optString("url") ?: lastUrl
                val html = parsed?.optString("html").orEmpty()
                if (html.isEmpty()) null else (finalUrl to html)
            }
        }
    }

    private suspend fun ensureWebViewReady(timeoutMs: Long): WebView? {
        val ctx = resolveAppContext() ?: run {
            Log.e(TAG, "No applicationContext available for GeminiWebMediaBridge")
            return null
        }

        val readyDeferred = CompletableDeferred<Boolean>()
        val viewDeferred = CompletableDeferred<WebView?>()

        mainHandler.post {
            try {
                val wv = getOrCreateWebViewOnMain(ctx)
                val currentUrl = lastUrl ?: wv.url
                if (pageReady && isGeminiUrl(currentUrl)) {
                    readyDeferred.complete(true)
                    viewDeferred.complete(wv)
                    return@post
                }

                synchronized(pageReadyWaiters) {
                    pageReadyWaiters.add(readyDeferred)
                }

                if (!isLoadingGeminiPage || !isGeminiUrl(currentUrl)) {
                    isLoadingGeminiPage = true
                    pageReady = false
                    wv.loadUrl(GEMINI_APP_URL)
                }
                viewDeferred.complete(wv)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize headless WebView", t)
                synchronized(pageReadyWaiters) {
                    pageReadyWaiters.remove(readyDeferred)
                }
                readyDeferred.complete(false)
                viewDeferred.complete(null)
            }
        }

        val wv = viewDeferred.await() ?: return null
        val isReady = withTimeoutOrNull(timeoutMs) {
            readyDeferred.await()
        } ?: false

        if (!isReady) {
            synchronized(pageReadyWaiters) {
                pageReadyWaiters.remove(readyDeferred)
            }
            return null
        }
        return wv
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateWebViewOnMain(ctx: Context): WebView {
        webView?.let { return it }

        val wv = WebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(1, 1)
            measure(
                View.MeasureSpec.makeMeasureSpec(1, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1, View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, 1, 1)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = true
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = true
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            addJavascriptInterface(BridgeJsInterface(), JS_BRIDGE_NAME)

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    lastUrl = url
                    if (!isGeminiUrl(url)) {
                        pageReady = false
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    lastUrl = url
                    runCatching { cookieManager.flush() }
                    if (!url.isNullOrBlank() && url != "about:blank") {
                        pageReady = true
                        isLoadingGeminiPage = false
                        activeNavWaiter?.complete(url)
                        if (isGeminiUrl(url)) {
                            notifyPageWaiters(true)
                        }
                    } else {
                        isLoadingGeminiPage = false
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        isLoadingGeminiPage = false
                        pageReady = false
                        activeNavWaiter?.complete(null)
                        notifyPageWaiters(false)
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: android.webkit.RenderProcessGoneDetail?
                ): Boolean {
                    runCatching { view?.destroy() }
                    if (webView === view) webView = null
                    pageReady = false
                    isLoadingGeminiPage = false
                    activeNavWaiter?.complete(null)
                    notifyPageWaiters(false)
                    return true
                }
            }
        }

        webView = wv
        return wv
    }

    private fun notifyPageWaiters(success: Boolean) {
        val waiters: List<CompletableDeferred<Boolean>>
        synchronized(pageReadyWaiters) {
            waiters = pageReadyWaiters.toList()
            pageReadyWaiters.clear()
        }
        for (waiter in waiters) {
            waiter.complete(success)
        }
    }

    private fun isGeminiUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = runCatching { Uri.parse(url).host?.lowercase(Locale.US) }.getOrNull() ?: return false
        return host == "gemini.google.com" || host.endsWith(".gemini.google.com")
    }

    private fun buildFetchScript(requestId: String, url: String, sameOrigin: Boolean = false): String {
        val quotedId = JSONObject.quote(requestId)
        val quotedUrl = JSONObject.quote(url)
        return """
            (function(reqId, targetUrl) {
                try {
                    fetch(targetUrl, {
                        credentials: 'include',
                        redirect: 'follow'
                    }).then(function(response) {
                        var ct = (response.headers.get('content-type') || '').trim();
                        if (!response.ok) {
                            $JS_BRIDGE_NAME.onError(reqId, 'HTTP ' + response.status);
                            return null;
                        }
                        if (ct.toLowerCase().indexOf('text/html') === 0) {
                            $JS_BRIDGE_NAME.onError(reqId, 'Blocked text/html response');
                            return null;
                        }
                        var lenHeader = response.headers.get('content-length');
                        var totalSize = lenHeader ? parseInt(lenHeader, 10) : -1;
                        if (isNaN(totalSize)) totalSize = -1;
                        $JS_BRIDGE_NAME.onMeta(reqId, ct, totalSize);
                        return response.arrayBuffer();
                    }).then(function(buffer) {
                        if (!buffer) return;
                        var bytes = new Uint8Array(buffer);
                        var chunkSize = $JS_CHUNK_SIZE;
                        for (var offset = 0; offset < bytes.length; offset += chunkSize) {
                            var end = Math.min(offset + chunkSize, bytes.length);
                            var bin = '';
                            for (var i = offset; i < end; i += 2048) {
                                var sliceEnd = Math.min(i + 2048, end);
                                bin += String.fromCharCode.apply(null, bytes.subarray(i, sliceEnd));
                            }
                            $JS_BRIDGE_NAME.onChunk(reqId, btoa(bin));
                        }
                        $JS_BRIDGE_NAME.onDone(reqId);
                    }).catch(function(err) {
                        var msg = (err && err.message) ? String(err.message) : String(err);
                        $JS_BRIDGE_NAME.onError(reqId, msg);
                    });
                } catch (e) {
                    var msg = (e && e.message) ? String(e.message) : String(e);
                    $JS_BRIDGE_NAME.onError(reqId, msg);
                }
            })($quotedId, $quotedUrl);
        """.trimIndent()
    }

    private class BridgeJsInterface {
        @JavascriptInterface
        fun onMeta(requestId: String, mimeType: String?, totalSize: Long) {
            val req = activeRequests[requestId] ?: return
            req.mimeType = mimeType?.takeIf { it.isNotBlank() }
            req.totalSize = totalSize
        }

        @JavascriptInterface
        fun onChunk(requestId: String, b64: String) {
            val req = activeRequests[requestId] ?: return
            try {
                req.writeChunk(b64)
            } catch (t: Throwable) {
                activeRequests.remove(requestId)?.finishError(
                    t.message ?: "Base64 chunk decode error"
                )
            }
        }

        @JavascriptInterface
        fun onDone(requestId: String) {
            activeRequests.remove(requestId)?.finishSuccess()
        }

        @JavascriptInterface
        fun onError(requestId: String, err: String?) {
            activeRequests.remove(requestId)?.finishError(err ?: "Unknown JS fetch error")
        }
    }
}
