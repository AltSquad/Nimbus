package app.altsquad.gemini.network

import app.altsquad.gemini.data.ChatMessage
import app.altsquad.gemini.data.GeminiNotebook
import app.altsquad.gemini.data.ManagedSkill
import app.altsquad.gemini.data.NotebookSource
import app.altsquad.gemini.data.RecommendedSchedule
import app.altsquad.gemini.data.AgentTurn
import app.altsquad.gemini.data.GeminiConnector
import app.altsquad.gemini.data.RecommendedSkill
import java.net.URLEncoder
import app.altsquad.gemini.data.ScheduledAction
import java.util.TimeZone
import app.altsquad.gemini.data.LibraryDocument
import app.altsquad.gemini.data.LibraryMediaItem
import app.altsquad.gemini.data.ServerLibraryData
import app.altsquad.gemini.data.CookieVault
import app.altsquad.gemini.data.NetworkDebugLog
import app.altsquad.gemini.data.RealUsageLimits
import app.altsquad.gemini.data.UsageWindow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.time.Instant
import kotlin.math.roundToInt
import kotlin.random.Random

class GeminiWebClient(private val cookieVault: CookieVault) {

    private val cookieJar = VaultCookieJar(cookieVault)

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val imageHostCookies = ConcurrentHashMap<String, ConcurrentHashMap<String, Cookie>>()

    private val imageCookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val host = url.host.lowercase(Locale.US)
            if (host == "google.com" || host.endsWith(".google.com")) {
                cookieJar.saveFromResponse(url, cookies)
            } else if (host == "googleusercontent.com" || host.endsWith(".googleusercontent.com")) {
                val bucket = imageHostCookies.getOrPut(host) { ConcurrentHashMap() }
                for (c in cookies) {
                    if (c.value.isNotEmpty()) bucket[c.name] = c
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val host = url.host.lowercase(Locale.US)
            // Keep .google.com session cookies isolated from googleusercontent.com,
            // but preserve any cookies explicitly issued by googleusercontent.com during redirect hops.
            if (host == "googleusercontent.com" || host.endsWith(".googleusercontent.com")) {
                val mergedUc = LinkedHashMap<String, Cookie>()
                imageHostCookies[host]?.values?.forEach { mergedUc[it.name] = it }
                val cmRaw = runCatching { CookieManager.getInstance().getCookie(url.toString()) }.getOrNull()
                if (!cmRaw.isNullOrBlank()) {
                    for (pair in cmRaw.split(';')) {
                        val eqIdx = pair.indexOf('=')
                        if (eqIdx > 0) {
                            val name = pair.substring(0, eqIdx).trim()
                            val value = pair.substring(eqIdx + 1).trim()
                            if (name.isNotEmpty() && value.isNotEmpty() && !mergedUc.containsKey(name)) {
                                runCatching {
                                    Cookie.Builder().name(name).value(value).domain(host).path("/").secure().build()
                                }.getOrNull()?.let { mergedUc[name] = it }
                            }
                        }
                    }
                }
                return mergedUc.values.toList()
            }
            val baseCookies = cookieJar.loadForRequest(url)
            if (host != "google.com" && !host.endsWith(".google.com")) {
                return baseCookies
            }
            val merged = LinkedHashMap<String, Cookie>()
            for (cookie in baseCookies) {
                merged[cookie.name] = cookie
            }
            val isGoogleDotCom = host == "google.com" || host.endsWith(".google.com")
            if (isGoogleDotCom) {
                for ((rawName, rawValue) in cookieVault.getAllCookies()) {
                    val name = rawName.trim()
                    val value = rawValue.trim()
                    val isHostSpecific = name.startsWith("__Host-", ignoreCase = true) ||
                        name.equals("OSID", ignoreCase = true) ||
                        name.equals("__Secure-OSID", ignoreCase = true)
                    if (isHostSpecific && host != "gemini.google.com") continue
                    if (name.isNotEmpty() && value.isNotEmpty() && !merged.containsKey(name)) {
                        runCatching {
                            Cookie.Builder()
                                .name(name)
                                .value(value)
                                .domain(host)
                                .path("/")
                                .secure()
                                .build()
                        }.getOrNull()?.let { merged[name] = it }
                    }
                }
            }
            // Only fall back to WebView CookieManager when vault has no active account cookies,
            // preventing stale cookies from a previously signed-in account from leaking into requests.
            val webViewCookieStr = if (cookieVault.getAllCookies().isEmpty()) {
                runCatching { CookieManager.getInstance().getCookie(url.toString()) }.getOrNull()
            } else {
                null
            }
            if (!webViewCookieStr.isNullOrBlank()) {
                for (pair in webViewCookieStr.split(';')) {
                    val eqIdx = pair.indexOf('=')
                    if (eqIdx > 0) {
                        val name = pair.substring(0, eqIdx).trim()
                        val value = pair.substring(eqIdx + 1).trim()
                        if (name.isNotEmpty() && value.isNotEmpty() && !merged.containsKey(name)) {
                            runCatching {
                                Cookie.Builder()
                                    .name(name)
                                    .value(value)
                                    .domain(host)
                                    .path("/")
                                    .secure()
                                    .build()
                            }.getOrNull()?.let { merged[name] = it }
                        }
                    }
                }
            }
            return merged.values.toList()
        }
    }

    private fun prepareGeminiMediaUrl(rawUrl: HttpUrl): HttpUrl {
        val host = rawUrl.host.lowercase(Locale.US)
        val path = rawUrl.encodedPath
        if (host != "lh3.googleusercontent.com") return rawUrl
        val isGeminiGenerated = (path.startsWith("/gg/") || path.startsWith("/gg-dl/")) && !rawUrl.toString().contains("=m140", ignoreCase = true)
        if (!isGeminiGenerated) return rawUrl

        var urlStr = rawUrl.toString()
        val queryIdx = urlStr.indexOf('?')
        val basePart = if (queryIdx >= 0) urlStr.substring(0, queryIdx) else urlStr
        val lastSlash = basePart.lastIndexOf('/')
        val hasSizeSuffix = lastSlash >= 0 && basePart.indexOf('=', lastSlash) > lastSlash
        val normalizedBase = if (hasSizeSuffix) basePart else "$basePart=s1024-rj"
        val rebuilt = runCatching {
            val parsed = (if (queryIdx >= 0) normalizedBase + urlStr.substring(queryIdx) else normalizedBase).toHttpUrl()
            if (parsed.queryParameter("alr") == null) {
                parsed.newBuilder().addQueryParameter("alr", "yes").build()
            } else {
                parsed
            }
        }.getOrNull()
        return rebuilt ?: rawUrl
    }

    private fun buildImageHopRequest(template: Request, targetUrl: HttpUrl): Request {
        val host = targetUrl.host.lowercase(Locale.US)
        val path = targetUrl.encodedPath
        val isGoogleDomain = host == "google.com" || host.endsWith(".google.com")
        val isGoogleUserContent = host == "googleusercontent.com" || host.endsWith(".googleusercontent.com")
        val isUserContentDownload = host.contains("usercontent.google.com")
        val isRdSignedUserContent = isGoogleUserContent && (path.startsWith("/rd-gg/") || path.startsWith("/rd-gg-dl/"))
        val cleanTarget = if (isRdSignedUserContent && targetUrl.queryParameter("alr") != null) {
            targetUrl.newBuilder().removeAllQueryParameters("alr").build()
        } else {
            targetUrl
        }
        val builder = template.newBuilder()
            .url(cleanTarget)
            .removeHeader("X-Same-Domain")
            .removeHeader("X-Requested-With")
            .removeHeader("Authorization")
            .header("User-Agent", CHROME_ANDROID_UA)
            .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
            .header("Referer", GEMINI_REFERER)
        if (isRdSignedUserContent || (isGoogleUserContent && (path.startsWith("/gg/") || path.startsWith("/gg-dl/")))) {
            builder
                .removeHeader("Origin")
                .removeHeader("Sec-Fetch-Storage-Access")
                .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                .header("Sec-Fetch-Mode", "no-cors")
                .header("Sec-Fetch-Dest", "image")
                .header("Sec-Fetch-Site", "cross-site")
        } else if (isUserContentDownload) {
            builder
                .removeHeader("Origin")
                .removeHeader("Sec-Fetch-Storage-Access")
                .header("Accept", "*/*")
                .header("Sec-Fetch-Mode", "no-cors")
                .header("Sec-Fetch-Dest", "empty")
                .header("Sec-Fetch-Site", "same-site")
        } else if (isGoogleDomain) {
            builder
                .removeHeader("Origin")
                .removeHeader("Sec-Fetch-Storage-Access")
                .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                .header("Sec-Fetch-Mode", "no-cors")
                .header("Sec-Fetch-Dest", "image")
                .header("Sec-Fetch-Site", "same-site")
        } else if (isGoogleUserContent) {
            builder
                .removeHeader("Origin")
                .removeHeader("Sec-Fetch-Storage-Access")
                .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                .header("Sec-Fetch-Mode", "no-cors")
                .header("Sec-Fetch-Dest", "image")
                .header("Sec-Fetch-Site", "cross-site")
        } else {
            builder
                .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                .removeHeader("Origin")
                .header("Sec-Fetch-Mode", "no-cors")
                .header("Sec-Fetch-Dest", "image")
                .header("Sec-Fetch-Site", "cross-site")
                .removeHeader("Sec-Fetch-Storage-Access")
        }
        return builder.build()
    }

    fun createAuthenticatedImageClient(): OkHttpClient {
        return httpClient.newBuilder()
            .cookieJar(imageCookieJar)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor { chain ->
                val original = chain.request()
                var currentUrl = prepareGeminiMediaUrl(original.url)
                var lastResponse: Response? = null
                try {
                    for (hop in 0..5) {
                        val hopReq = buildImageHopRequest(original, currentUrl)
                        val resp = chain.proceed(hopReq)
                        val code = resp.code
                        if (code in 301..308) {
                            val location = resp.header("Location")?.trim()
                            val nextUrl = location?.let { currentUrl.resolve(it) }
                            if (nextUrl != null && hop < 5) {
                                resp.close()
                                currentUrl = nextUrl
                                continue
                            }
                        }
                        val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                        if (resp.isSuccessful && contentType.startsWith("text/plain") && hop < 5) {
                            val nextText = resp.body?.string()?.trim().orEmpty()
                            resp.close()
                            val nextUrl = runCatching {
                                if (nextText.startsWith("https://") || nextText.startsWith("http://")) {
                                    nextText.toHttpUrl()
                                } else {
                                    null
                                }
                            }.getOrNull()
                            if (nextUrl != null) {
                                currentUrl = nextUrl
                                continue
                            }
                            throw IOException("Unexpected text/plain image relay response: ${nextText.take(120)}")
                        }
                        lastResponse = resp
                        if (!resp.isSuccessful || contentType.startsWith("text/html")) {
                            resolvedMediaUrls[original.url.toString()] = hopReq.url.toString()
                            NetworkDebugLog.log(
                                tag = "ImageLoad",
                                method = hopReq.method,
                                url = hopReq.url.toString(),
                                statusCode = resp.code,
                                requestSummary = "orig=${original.url} hop=$hop",
                                responseSnippet = "contentType=${resp.header("Content-Type") ?: "none"}",
                                error = if (!resp.isSuccessful) "HTTP ${resp.code}" else "HTML instead of image"
                            )
                        }
                        return@addInterceptor resp
                    }
                    lastResponse ?: throw IOException("Too many image relay hops for ${original.url}")
                } catch (e: IOException) {
                    lastResponse?.close()
                    NetworkDebugLog.log(
                        tag = "ImageLoad",
                        method = original.method,
                        url = currentUrl.toString(),
                        statusCode = null,
                        requestSummary = "orig=${original.url}",
                        error = e.message ?: e::class.java.simpleName
                    )
                    throw e
                }
            }
            .build()
    }

    private val json = GeminiFrameParser.json

    private val _accountEmail = MutableStateFlow<String?>(null)
    val accountEmail: StateFlow<String?> = _accountEmail.asStateFlow()

    private val _accountAvatarUrl = MutableStateFlow<String?>(null)
    val accountAvatarUrl: StateFlow<String?> = _accountAvatarUrl.asStateFlow()

    private val _isSessionReady = MutableStateFlow(false)
    val isSessionReady: StateFlow<Boolean> = _isSessionReady.asStateFlow()

    private val _isGuestSession = MutableStateFlow(false)
    val isGuestSession: StateFlow<Boolean> = _isGuestSession.asStateFlow()

    @Volatile
    private var modelsDiscovered = false
    private val _availableModels = MutableStateFlow<List<DiscoveredModel>>(DEFAULT_FALLBACK_MODELS)
    val availableModels: StateFlow<List<DiscoveredModel>> = _availableModels.asStateFlow()

    private val _hasProSubscription = MutableStateFlow(false)
    val hasProSubscription: StateFlow<Boolean> = _hasProSubscription.asStateFlow()

    private val _supportsPersonalIntelligence = MutableStateFlow(false)
    val supportsPersonalIntelligence: StateFlow<Boolean> = _supportsPersonalIntelligence.asStateFlow()

    private val _toolOptionGroups = MutableStateFlow<Map<Int, List<ToolOptionGroup>>>(DEFAULT_TOOL_OPTION_GROUPS)
    val toolOptionGroups: StateFlow<Map<Int, List<ToolOptionGroup>>> = _toolOptionGroups.asStateFlow()

    private val _imageStyles = MutableStateFlow<List<ImageStyleItem>>(emptyList())
    val imageStyles: StateFlow<List<ImageStyleItem>> = _imageStyles.asStateFlow()

    @Volatile
    private var snlm0e: String? = null

    @Volatile
    private var bl: String? = null

    @Volatile
    private var fSid: String? = null

    @Volatile
    private var hl: String = DEFAULT_HL

    @Volatile
    private var pushId: String = DEFAULT_PUSH_ID
    private var clientPctx: String? = null

    @Volatile
    private var thykhd: String = ""

    @Volatile
    private var taskModeOnboarded: Boolean = false

    @Volatile
    private var clientUuid: String = generateClientUuid()

    private val reqIdCounter = AtomicInteger(Random.nextInt(1000, 9999))
    private val lastCookieRotationMs = AtomicLong(0L)
    private val contextTokens = ConcurrentHashMap<String, String>()
    @Volatile
    private var cachedLibraryInnerPayload: String? = null

    suspend fun initSession(allowGuest: Boolean = true): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val guestRequested = cookieVault.isGuestMode() || cookieVault.getAllCookies().isEmpty() || !cookieVault.hasSession()
            if (guestRequested && !allowGuest) {
                _isSessionReady.value = false
                _isGuestSession.value = false
                throw GeminiAuthException("Куки сессии отсутствуют. Выполните вход в аккаунт Google.")
            }
            if (guestRequested) {
                cookieJar.clear()
        imageHostCookies.clear()
            }

            val request = Request.Builder()
                .url(GEMINI_APP_URL)
                .get()
                .header("Origin", GEMINI_ORIGIN)
                .header("Referer", GEMINI_REFERER)
                .header("User-Agent", CHROME_ANDROID_UA)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                .build()

            val initClient = httpClient.newBuilder()
                .followRedirects(true)
                .followSslRedirects(true)
                .build()

            initClient.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                val redirectChain = buildRedirectChainSummary(response)
                val body = response.body?.string().orEmpty()

                val isSigninRedirect = finalUrl.contains("accounts.google.com/v3/signin", ignoreCase = true) ||
                    finalUrl.contains("accounts.google.com/ServiceLogin", ignoreCase = true) ||
                    response.request.url.host.contains("accounts.google.com", ignoreCase = true)

                if (isSigninRedirect || response.code == 401 || response.code == 403) {
                    _isSessionReady.value = false
                    NetworkDebugLog.log(
                        tag = "InitSession",
                        method = "GET",
                        url = finalUrl,
                        statusCode = response.code,
                        requestSummary = "redirects: $redirectChain",
                        responseSnippet = body.take(512),
                        error = "Redirected to auth or unauthorized (HTTP ${response.code})"
                    )
                    throw GeminiAuthException("Сессия истекла или не хватает кук. Войдите заново через Google.")
                }

                if (!response.isSuccessful) {
                    _isSessionReady.value = false
                    NetworkDebugLog.log(
                        tag = "InitSession",
                        method = "GET",
                        url = finalUrl,
                        statusCode = response.code,
                        requestSummary = "redirects: $redirectChain",
                        responseSnippet = body.take(512),
                        error = "HTTP ${response.code}"
                    )
                    throw GeminiApiException("Ошибка загрузки Gemini (HTTP ${response.code})", response.code)
                }

                val extractedAt = extractRegexGroup(REGEX_SNLM0E, body)
                if (extractedAt.isNullOrBlank() && !guestRequested) {
                    _isSessionReady.value = false
                    _isGuestSession.value = false
                    NetworkDebugLog.log(
                        tag = "InitSession",
                        method = "GET",
                        url = finalUrl,
                        statusCode = response.code,
                        requestSummary = "redirects: $redirectChain",
                        responseSnippet = body.take(512),
                        error = "SNlM0e token missing"
                    )
                    throw GeminiAuthException("Не удалось получить токен SNlM0e. Возможно, сессия устарела.")
                }

                val extractedBl = extractRegexGroup(REGEX_CFB2H, body)
                val extractedFSid = extractRegexGroup(REGEX_FDRFJE, body)
                    ?: extractRegexGroup(REGEX_FSID_FALLBACK, body)
                val extractedHl = extractRegexGroup(REGEX_TUX5CC, body)?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_HL
                val extractedPushId = extractRegexGroup(REGEX_QKIAYE, body)?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_PUSH_ID
                val extractedThykhd = extractRegexGroup(REGEX_THYKHD, body).orEmpty()
                val extractedEmail = if (guestRequested) {
                    null
                } else {
                    extractRegexGroup(REGEX_OPEP7C, body)?.takeIf { it.isNotBlank() }
                }
                val extractedAvatar = if (guestRequested) {
                    null
                } else {
                    REGEX_AVATAR_URL.find(body)?.value
                        ?.replace("\\u003d", "=")
                        ?.replace("\\u0026", "&")
                        ?.replace("\\/", "/")
                        ?.takeIf { it.startsWith("https://") }
                }

                snlm0e = if (guestRequested) null else extractedAt
                bl = extractedBl
                fSid = extractedFSid
                hl = extractedHl
                pushId = extractedPushId
                clientPctx = extractRegexGroup(REGEX_YLRO7B, body)?.takeIf { it.isNotBlank() }
                thykhd = extractedThykhd
                taskModeOnboarded = false
                _isGuestSession.value = guestRequested
                _accountEmail.value = extractedEmail
                _accountAvatarUrl.value = extractedAvatar
                if (guestRequested) {
                    _hasProSubscription.value = false
                    _supportsPersonalIntelligence.value = false
                    _availableModels.value = listOf(GUEST_MODEL)
                }
                _isSessionReady.value = true

                NetworkDebugLog.log(
                    tag = "InitSession",
                    method = "GET",
                    url = finalUrl,
                    statusCode = response.code,
                    requestSummary = "hl=$extractedHl bl=${extractedBl.orEmpty().take(32)} | redirects: $redirectChain",
                    responseSnippet = "email=${extractedEmail ?: "unknown"}, f.sid=${extractedFSid != null}"
                )

                extractedEmail
            }
        }
    }

    suspend fun rotateCookies(force: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            val last = lastCookieRotationMs.get()
            if (!force && last > 0L && (now - last) < COOKIE_ROTATION_MIN_INTERVAL_MS) {
                return@runCatching
            }

            if (cookieVault.getAllCookies().isEmpty()) {
                throw GeminiAuthException("Нет сохраненных куки для обновления.")
            }

            val requestBody = ROTATE_COOKIES_BODY.toRequestBody(MEDIA_TYPE_JSON)
            val request = Request.Builder()
                .url(ROTATE_COOKIES_URL)
                .post(requestBody)
                .header("Content-Type", "application/json")
                .header("Origin", ACCOUNTS_ORIGIN)
                .header("User-Agent", CHROME_ANDROID_UA)
                .build()

            val primarySucceeded = httpClient.newCall(request).execute().use { response ->
                val setCookieCount = countSetCookies(response)
                val body = response.body?.string().orEmpty()

                if (response.code == 200) {
                    lastCookieRotationMs.set(System.currentTimeMillis())
                    NetworkDebugLog.log(
                        tag = "RotateCookies",
                        method = "POST",
                        url = ROTATE_COOKIES_URL,
                        statusCode = response.code,
                        requestSummary = "force=$force",
                        responseSnippet = "received=$setCookieCount Set-Cookie headers"
                    )
                    true
                } else {
                    NetworkDebugLog.log(
                        tag = "RotateCookies",
                        method = "POST",
                        url = ROTATE_COOKIES_URL,
                        statusCode = response.code,
                        requestSummary = "force=$force (falling back to RotateCookiesPage)",
                        responseSnippet = body.take(256),
                        error = "HTTP ${response.code}"
                    )
                    false
                }
            }

            if (primarySucceeded) {
                return@runCatching
            }

            val fallbackRequest = Request.Builder()
                .url(ROTATE_COOKIES_PAGE_URL)
                .get()
                .header("Origin", GEMINI_ORIGIN)
                .header("Referer", GEMINI_REFERER)
                .header("User-Agent", CHROME_ANDROID_UA)
                .build()

            httpClient.newCall(fallbackRequest).execute().use { fallbackResponse ->
                val setCookieCount = countSetCookies(fallbackResponse)
                val finalUrl = fallbackResponse.request.url.toString()
                val body = fallbackResponse.body?.string().orEmpty()
                val isSigninRedirect = finalUrl.contains("accounts.google.com/v3/signin", ignoreCase = true) ||
                    finalUrl.contains("accounts.google.com/ServiceLogin", ignoreCase = true)

                if (fallbackResponse.code == 401 || fallbackResponse.code == 403 || isSigninRedirect) {
                    _isSessionReady.value = false
                    NetworkDebugLog.log(
                        tag = "RotateCookiesPage",
                        method = "GET",
                        url = finalUrl,
                        statusCode = fallbackResponse.code,
                        responseSnippet = body.take(256),
                        error = "Auth failed (HTTP ${fallbackResponse.code})"
                    )
                    throw GeminiAuthException("Сессия истекла при обновлении куки (HTTP ${fallbackResponse.code}).")
                }

                if (!fallbackResponse.isSuccessful) {
                    NetworkDebugLog.log(
                        tag = "RotateCookiesPage",
                        method = "GET",
                        url = finalUrl,
                        statusCode = fallbackResponse.code,
                        responseSnippet = body.take(256),
                        error = "HTTP ${fallbackResponse.code}"
                    )
                    throw GeminiApiException(
                        "Ошибка обновления куки (HTTP ${fallbackResponse.code})",
                        fallbackResponse.code
                    )
                }

                lastCookieRotationMs.set(System.currentTimeMillis())
                NetworkDebugLog.log(
                    tag = "RotateCookiesPage",
                    method = "GET",
                    url = finalUrl,
                    statusCode = fallbackResponse.code,
                    requestSummary = "force=$force (fallback)",
                    responseSnippet = "received=$setCookieCount Set-Cookie headers"
                )
            }
        }
    }

    suspend fun discoverModels(): Result<List<DiscoveredModel>> = withContext(Dispatchers.IO) {
        runCatching {
            if (_isGuestSession.value || snlm0e.isNullOrBlank()) {
                _hasProSubscription.value = false
                _supportsPersonalIntelligence.value = false
                _toolOptionGroups.value = emptyMap()
                _imageStyles.value = emptyList()
                _availableModels.value = listOf(GUEST_MODEL)
                return@runCatching listOf(GUEST_MODEL)
            }
            val payload = executeBatchRpc(RPC_DISCOVER_MODELS, "[1]")
            val root = payload as? JsonArray
            val rows = root?.arrAt(15)
            val rootProFlag = (root?.flagAt(2) == true) || (root?.arrAt(1)?.flagAt(0) == true)
            val personalIntelSlot = root?.getOrNull(21)
            _supportsPersonalIntelligence.value = personalIntelSlot != null && personalIntelSlot !is JsonNull
            val parsedToolGroups = parseToolOptionGroups(root?.arrAt(19))
            if (parsedToolGroups.isNotEmpty()) {
                _toolOptionGroups.value = parsedToolGroups
            }

            val policyThinkingByModelNumber = extractPolicyThinkingConfigs(root)

            if (rows != null && rows.isNotEmpty()) {
                val parsed = mutableListOf<DiscoveredModel>()
                val seenHashes = linkedSetOf<String>()

                for (rowEl in rows) {
                    val row = rowEl as? JsonArray ?: continue
                    val hash = row.strAt(0)?.takeIf { it.isNotBlank() } ?: continue
                    if (!seenHashes.add(hash)) continue

                    val rowNamePrimary = row.strAt(1)?.takeIf { it.isNotBlank() }
                    val rowNameAlt11 = row.strAt(11)?.takeIf { it.isNotBlank() && !isModelTagline(it) }
                    val rowNameAlt19 = row.strAt(19)?.takeIf { it.isNotBlank() && !isModelTagline(it) }
                    val rawDisplayName = rowNamePrimary
                        ?: rowNameAlt11
                        ?: rowNameAlt19
                        ?: continue
                    val displayName = cleanModelTitle(rawDisplayName)
                    val description = row.strAt(2)?.takeIf { it.isNotBlank() }
                        ?: row.strAt(12).orEmpty()
                    val modelNumber = row.intAt(17) ?: continue

                    val known = DEFAULT_FALLBACK_MODELS.firstOrNull { it.hash == hash }
                    val id = known?.id ?: buildModelId(displayName, hash)
                    val tierCode = known?.tierCode ?: 1
                    val shortName = cleanModelTitle(known?.shortName ?: displayName)
                    val policyThinking = policyThinkingByModelNumber[modelNumber]
                    val rowThinking = extractServerThinkingConfig(row)
                    val serverThinking = when {
                        policyThinking != null && policyThinking.options.isNotEmpty() -> policyThinking
                        rowThinking.options.isNotEmpty() -> rowThinking
                        policyThinking != null -> policyThinking
                        else -> rowThinking
                    }
                    val thinkingLevel = serverThinking.defaultLevel
                        ?: known?.thinkingLevel
                        ?: if (modelNumber == 3 || displayName.contains("pro", ignoreCase = true) ||
                            displayName.contains("think", ignoreCase = true) ||
                            displayName.contains("neon", ignoreCase = true)
                        ) {
                            1
                        } else {
                            null
                        }
                    val isAutoModel = modelNumber == 6 ||
                        displayName.equals("Auto", ignoreCase = true) ||
                        displayName.equals("Авто", ignoreCase = true)
                    val supportedLevels = if (isAutoModel) {
                        emptyList()
                    } else {
                        serverThinking.options.ifEmpty {
                            defaultThinkingOptionsForModel(displayName, modelNumber)
                        }
                    }

                    parsed.add(
                        DiscoveredModel(
                            id = id,
                            hash = hash,
                            displayName = displayName,
                            description = description,
                            modelNumber = modelNumber,
                            tierCode = tierCode,
                            thinkingLevel = thinkingLevel,
                            shortName = shortName,
                            supportedThinkingLevels = supportedLevels
                        )
                    )
                }

                if (parsed.isNotEmpty()) {
                    _availableModels.value = parsed
                    modelsDiscovered = true
                }
                val hasPaidModel = parsed.any { model ->
                    model.tierCode == 2 || isProModelIndicator(model.displayName, model.description)
                }
                _hasProSubscription.value = rootProFlag || hasPaidModel
            } else {
                _hasProSubscription.value = rootProFlag
            }

            _availableModels.value
        }
    }

    private data class ServerThinkingConfig(
        val defaultLevel: Int?,
        val options: List<ThinkingLevelOption>
    )

    private fun thinkingCodeToLabel(code: Int, rawServerLabel: String? = null): String {
        val raw = rawServerLabel?.trim().orEmpty()
        return when (code) {
            1 -> if (raw.equals("Standard", ignoreCase = true)) "Стандартный" else "Низкий"
            4 -> "Средний"
            2 -> "Высокий"
            3 -> "Deep Think"
            else -> raw.ifBlank { "Уровень $code" }
        }
    }

    private fun thinkingCodeSortOrder(code: Int): Int = when (code) {
        1 -> 1 // THINKING_LEVEL_STANDARD (Low / Standard)
        4 -> 2 // THINKING_LEVEL_MEDIUM
        2 -> 3 // THINKING_LEVEL_EXTENDED (High)
        3 -> 4 // THINKING_LEVEL_DEEP_THINK
        else -> 10 + code
    }

    private fun defaultThinkingOptionsForModel(displayName: String, modelNumber: Int): List<ThinkingLevelOption> {
        val lower = displayName.lowercase(Locale.US)
        val isAuto = modelNumber == 6 || lower == "авто" || lower == "auto"
        if (isAuto) return emptyList()
        return listOf(
            ThinkingLevelOption(1, "Низкий"),
            ThinkingLevelOption(4, "Средний"),
            ThinkingLevelOption(2, "Высокий")
        )
    }

    /**
     * Parses `otAQ7b` root slot `data[24]` (e.g. `neon_pro_policy`) where Gemini Web returns
     * exact per-model thinking level descriptors:
     * `[[[ "", modelNumber, ... ], [[code, "Low", ...], [4, "Medium", ...], [2, "High", ...]], defaultCode, [contextCode]], ...]`
     */
    suspend fun fetchImageStyles(): Result<List<ImageStyleItem>> = withContext(Dispatchers.IO) {
        runCatching {
            if (_isGuestSession.value || snlm0e.isNullOrBlank()) {
                _imageStyles.value = emptyList()
                return@runCatching emptyList()
            }
            val payload = executeBatchRpc(RPC_IMAGE_STYLES, "[null,null,null,null,null,1,1]")
            val root = payload as? JsonArray
            val items = root?.arrAt(0) ?: return@runCatching emptyList()
            val parsed = mutableListOf<ImageStyleItem>()
            val seenHandles = linkedSetOf<String>()
            for (el in items) {
                val arr = el as? JsonArray ?: continue
                val id = arr.strAt(0)?.takeIf { it.isNotBlank() } ?: continue
                val name = arr.strAt(2)?.trim()?.takeIf { it.isNotBlank() } ?: continue
                val handle = arr.strAt(3)?.trim()?.takeIf {
                    it.isNotBlank() && !it.equals("untitledstyle", ignoreCase = true)
                } ?: continue
                if (!seenHandles.add(handle.lowercase(Locale.US))) continue
                val previewContainer = arr.arrAt(7)?.arrAt(0)?.getOrNull(5) as? JsonObject
                val previewUrl = (previewContainer?.get("102") as? JsonArray)?.strAt(3)?.takeIf { it.startsWith("http") }
                val category = arr.arrAt(13)?.strAt(0)?.trim()?.takeIf { it.isNotBlank() }
                parsed.add(
                    ImageStyleItem(
                        id = id,
                        name = name,
                        handle = handle,
                        previewUrl = previewUrl.orEmpty(),
                        category = category.orEmpty()
                    )
                )
            }
            if (parsed.isNotEmpty()) {
                _imageStyles.value = parsed
            }
            parsed
        }
    }

    private fun localizeToolGroupLabel(groupId: Int, raw: String): String = when (groupId) {
        12, 19 -> "Соотношение"
        16 -> "Длина"
        17 -> "Вокал"
        18 -> "Жанр"
        20, 21 -> "Формат"
        23 -> "Качество"
        else -> raw
    }

    private fun localizeToolOptionLabel(optionId: Int, raw: String): String = when (optionId) {
        16 -> "Альбомная (16:9)"
        17 -> "Портретная (9:16)"
        26 -> "Инструментал"
        27 -> "С вокалом"
        41, 69 -> "Свой"
        42 -> "Короткий"
        43 -> "Стандартный"
        65 -> "Картинка"
        67 -> "Видео"
        else -> raw
    }

    private fun parseToolOptionGroups(slot19: JsonArray?): Map<Int, List<ToolOptionGroup>> {
        if (slot19 == null) return emptyMap()
        val result = linkedMapOf<Int, MutableList<ToolOptionGroup>>()
        for (toolEntryEl in slot19) {
            val toolEntry = toolEntryEl as? JsonArray ?: continue
            val featureMode = toolEntry.intAt(0) ?: continue
            val rawGroups = toolEntry.arrAt(3) ?: continue
            val groups = mutableListOf<ToolOptionGroup>()
            for (groupEl in rawGroups) {
                val g = groupEl as? JsonArray ?: continue
                val groupId = g.intAt(0) ?: continue
                val rawGroupLabel = g.strAt(1)?.takeIf { it.isNotBlank() } ?: continue
                val rawOptions = g.arrAt(2) ?: continue
                val options = mutableListOf<ToolSubOption>()
                for (optEl in rawOptions) {
                    val o = optEl as? JsonArray ?: continue
                    val optId = o.intAt(0) ?: continue
                    val rawOptLabel = o.strAt(1)?.takeIf { it.isNotBlank() } ?: continue
                    val isDefault = o.flagAt(2) == true
                    options.add(
                        ToolSubOption(
                            id = optId,
                            label = localizeToolOptionLabel(optId, rawOptLabel),
                            isDefault = isDefault
                        )
                    )
                }
                if (options.isNotEmpty()) {
                    groups.add(
                        ToolOptionGroup(
                            featureMode = featureMode,
                            groupId = groupId,
                            label = localizeToolGroupLabel(groupId, rawGroupLabel),
                            options = options
                        )
                    )
                }
            }
            if (groups.isNotEmpty()) {
                result[featureMode] = groups
            }
        }
        return result
    }

    private fun extractPolicyThinkingConfigs(root: JsonArray?): Map<Int, ServerThinkingConfig> {
        val policyRoot = root?.arrAt(24) ?: return emptyMap()
        val entries = policyRoot.arrAt(1) ?: return emptyMap()
        val validCodes = setOf(1, 2, 3, 4)
        val result = linkedMapOf<Int, ServerThinkingConfig>()

        for (entryEl in entries) {
            val entry = entryEl as? JsonArray ?: continue
            val meta = entry.arrAt(0) ?: continue
            val modelNumber = meta.intAt(1) ?: continue
            val contextCodes = entry.arrAt(3)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }.orEmpty()
            val isPrimaryContext = contextCodes.isEmpty() || 1 in contextCodes

            val levelsArr = entry.arrAt(1)
            val options = mutableListOf<ThinkingLevelOption>()
            if (levelsArr != null) {
                for (lvlEl in levelsArr) {
                    val lvl = lvlEl as? JsonArray ?: continue
                    val code = lvl.intAt(0) ?: continue
                    if (code !in validCodes) continue
                    val serverLabel = lvl.strAt(1)
                    if (options.none { it.code == code }) {
                        options.add(ThinkingLevelOption(code, thinkingCodeToLabel(code, serverLabel)))
                    }
                }
            }
            val sortedOptions = options.sortedBy { thinkingCodeSortOrder(it.code) }
            val defaultLevel = entry.intAt(2)?.takeIf { it in validCodes }
            val candidate = ServerThinkingConfig(defaultLevel = defaultLevel, options = sortedOptions)

            val existing = result[modelNumber]
            if (existing == null ||
                (isPrimaryContext && candidate.options.size >= existing.options.size) ||
                candidate.options.size > existing.options.size
            ) {
                result[modelNumber] = candidate
            }
        }
        return result
    }

    /**
     * Fallback extractor for server-provided per-model thinking levels inside an `otAQ7b` model row.
     */
    private fun extractServerThinkingConfig(row: JsonArray): ServerThinkingConfig {
        val validCodes = setOf(1, 2, 3, 4)
        val foundOptions = linkedMapOf<Int, ThinkingLevelOption>()
        var defaultLevel: Int? = null

        fun scanNode(el: JsonElement?, depth: Int) {
            if (el == null || depth > 4) return
            val arr = el as? JsonArray ?: return
            if (arr.isEmpty()) return

            val firstInt = (arr.getOrNull(0) as? JsonPrimitive)?.intOrNull
            val secondStr = (arr.getOrNull(1) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            if (firstInt != null && firstInt in validCodes && !secondStr.isNullOrBlank() &&
                secondStr.length in 2..36 && !secondStr.startsWith("http") && !secondStr.contains("/")
            ) {
                val lower = secondStr.lowercase(Locale.US)
                if (lower.contains("think") || lower.contains("fast") || lower.contains("low") ||
                    lower.contains("med") || lower.contains("high") || lower.contains("standard") ||
                    lower.contains("deep") || lower.contains("раздум") || lower.contains("низк") ||
                    lower.contains("сред") || lower.contains("высок") || lower.contains("быстр")
                ) {
                    foundOptions.putIfAbsent(firstInt, ThinkingLevelOption(firstInt, thinkingCodeToLabel(firstInt, secondStr)))
                    return
                }
            }

            if (arr.size in 2..4 && arr.all { (it as? JsonPrimitive)?.intOrNull in validCodes }) {
                val codes = arr.mapNotNull { (it as? JsonPrimitive)?.intOrNull }.distinct()
                if (codes.size >= 2 && codes.any { it == 1 || it == 2 || it == 4 }) {
                    codes.forEach { c ->
                        foundOptions.putIfAbsent(c, ThinkingLevelOption(c, thinkingCodeToLabel(c)))
                    }
                    return
                }
            }

            for (child in arr) {
                scanNode(child, depth + 1)
            }
        }

        for (i in 18 until row.size) {
            val el = row.getOrNull(i)
            val scalar = (el as? JsonPrimitive)?.intOrNull
            if (scalar != null && scalar in validCodes && defaultLevel == null && i in 20..30) {
                defaultLevel = scalar
            } else {
                scanNode(el, 0)
            }
        }

        val ordered = foundOptions.values.sortedBy { thinkingCodeSortOrder(it.code) }
        return ServerThinkingConfig(defaultLevel = defaultLevel, options = ordered)
    }

    /**
     * Resolves the lowest supported real server thinking level for fast Shizuku automation (`1` = Low/Standard).
     */
    fun resolveFastestThinkingLevel(model: DiscoveredModel?): Int? {
        if (model == null) return null
        val supported = model.supportedThinkingLevels.map { it.code }
        return when {
            1 in supported -> 1
            else -> null
        }
    }

    suspend fun ensureModelsDiscovered() {
        ensureSessionReady()
        if (!_isGuestSession.value && !modelsDiscovered) {
            runCatching { discoverModels() }
        }
    }

    fun resolveShizukuAgentModels(): Pair<DiscoveredModel, DiscoveredModel> {
        val models = _availableModels.value.ifEmpty { DEFAULT_FALLBACK_MODELS }
        fun matches(m: DiscoveredModel, vararg keys: String): Boolean {
            val text = "${m.id} ${m.displayName} ${m.shortName} ${m.description}".lowercase(Locale.US)
            return keys.any { text.contains(it) }
        }
        val executor = models.firstOrNull { matches(it, "helium") }
            ?: models.firstOrNull { matches(it, "flash", "hydrogen") }
            ?: models.firstOrNull { it.modelNumber == 1 }
            ?: models.first()
        val analyzer = models.firstOrNull { matches(it, "neon") }
            ?: models.firstOrNull { matches(it, "pro", "argon") }
            ?: models.firstOrNull { it.modelNumber == 3 }
            ?: models.lastOrNull { it.id != executor.id }
            ?: executor
        return analyzer to executor
    }

    private fun isProModelIndicator(displayName: String, description: String): Boolean {
        val combined = "$displayName $description".lowercase(Locale.US)
        return PRO_MODEL_REGEX.containsMatchIn(combined) ||
            combined.contains("gemini 2.5 pro") ||
            combined.contains("gemini 3")
    }

    private fun isModelTagline(text: String): Boolean {
        val norm = text.trim().lowercase(Locale.US)
        if (norm.isEmpty()) return true
        return norm.contains("everyday help") ||
            norm.contains("all-around help") ||
            norm.contains("fastest answers") ||
            norm.contains("advanced reasoning") ||
            norm.contains("complex tasks") ||
            norm.contains("adapts to your") ||
            norm.contains("for everyday") ||
            (norm.length > 26 && norm.split(" ").size >= 3)
    }

    suspend fun fetchUsageLimits(): Result<RealUsageLimits> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSessionReady()
            if (_isGuestSession.value || snlm0e.isNullOrBlank()) {
                return@runCatching RealUsageLimits(
                    planLabel = "Гость",
                    fetchedAtMs = System.currentTimeMillis()
                )
            }
            val payload = executeBatchRpc(
                rpcId = RPC_USAGE_LIMITS,
                payloadJson = "[]",
                sourcePath = "/usage",
                hlOverride = "ru"
            )

            val root = payload as? JsonArray
            val tierCode = (root?.getOrNull(0) as? JsonPrimitive)
                ?.takeIf { !it.isString }
                ?.intOrNull

            val planFromTier = when (tierCode) {
                1 -> "Free"
                2 -> "PRO"
                3, 6 -> "ULTRA"
                4 -> "AI Plus"
                else -> null
            }
            when (tierCode) {
                1 -> _hasProSubscription.value = false
                2, 3, 4, 6 -> _hasProSubscription.value = true
            }
            val resolvedPlan = planFromTier ?: if (_hasProSubscription.value) "PRO" else "Free"

            val rows = root?.arrAt(1)
            var currentWindow: UsageWindow? = null
            var weeklyWindow: UsageWindow? = null

            if (rows != null) {
                for (rowEl in rows) {
                    val row = rowEl as? JsonArray ?: continue
                    if (row.size < 3) continue

                    val periodEnum = (row[2] as? JsonPrimitive)
                        ?.takeIf { !it.isString }
                        ?.intOrNull ?: continue
                    if (periodEnum != 1 && periodEnum != 2) continue

                    val percentUsed = when (val ratioEl = row[1]) {
                        is JsonNull -> 0
                        is JsonPrimitive -> {
                            if (ratioEl.isString) continue
                            val raw = ratioEl.doubleOrNull ?: continue
                            if (!raw.isFinite() || raw < 0.0) continue
                            if (raw <= 1.0) {
                                (raw * 100.0).roundToInt().coerceIn(0, 100)
                            } else {
                                raw.roundToInt().coerceIn(0, 100)
                            }
                        }
                        else -> continue
                    }

                    val resetEpochSec = extractResetEpochSeconds(row.getOrNull(3))
                    val window = UsageWindow(
                        percentUsed = percentUsed,
                        resetEpochSeconds = resetEpochSec
                    )

                    when (periodEnum) {
                        1 -> if (currentWindow == null || window.percentUsed > currentWindow!!.percentUsed) {
                            currentWindow = window
                        }
                        2 -> if (weeklyWindow == null || window.percentUsed > weeklyWindow!!.percentUsed) {
                            weeklyWindow = window
                        }
                    }
                }
            }

            NetworkDebugLog.log(
                tag = "UsageLimits:jSf9Qc",
                method = "PARSE",
                url = BATCH_EXECUTE_URL,
                statusCode = 200,
                requestSummary = "tierCode=$tierCode -> $resolvedPlan, rows=${rows?.size ?: 0}",
                responseSnippet = "current=${currentWindow?.percentUsed}%@${currentWindow?.resetEpochSeconds}, weekly=${weeklyWindow?.percentUsed}%@${weeklyWindow?.resetEpochSeconds} | raw=${payload.toString().take(360)}"
            )

            RealUsageLimits(
                planLabel = resolvedPlan,
                currentWindow = currentWindow,
                weeklyWindow = weeklyWindow,
                fetchedAtMs = System.currentTimeMillis()
            )
        }
    }

    private fun extractResetEpochSeconds(element: JsonElement?): Long? {
        if (element == null || element is JsonNull) return null
        return when (element) {
            is JsonPrimitive -> {
                val rawLong = element.longOrNull
                if (rawLong != null) {
                    return normalizeEpochSeconds(rawLong)
                }
                val text = element.contentOrNull?.trim().orEmpty()
                if (text.isEmpty()) return null
                text.toLongOrNull()?.let { normalizeEpochSeconds(it) }
                    ?: runCatching { Instant.parse(text).epochSecond }
                        .getOrNull()
                        ?.takeIf { it in MIN_VALID_USAGE_EPOCH_SEC..MAX_VALID_USAGE_EPOCH_SEC }
            }

            is JsonArray -> {
                if (element.isEmpty()) return null
                val first = element[0]
                if (first is JsonPrimitive && !first.isString) {
                    val epoch = first.longOrNull?.let { normalizeEpochSeconds(it) }
                    if (epoch != null) {
                        if (element.size == 1) return epoch
                        if (element.size == 2) {
                            val second = element[1]
                            val validSecond = second is JsonNull ||
                                (second is JsonPrimitive && !second.isString && (second.longOrNull ?: -1L) in 0L..1_000_000_000L)
                            if (validSecond) return epoch
                        }
                    }
                }
                if (first is JsonArray) {
                    return extractResetEpochSeconds(first)
                }
                null
            }

            is JsonObject -> {
                val sec = (element["seconds"] as? JsonPrimitive)?.longOrNull
                    ?: (element["epochSeconds"] as? JsonPrimitive)?.longOrNull
                sec?.let { normalizeEpochSeconds(it) }
            }
        }
    }

    private fun normalizeEpochSeconds(raw: Long): Long? {
        val normalized = if (raw in 1_700_000_000_000L..2_500_000_000_000L) raw / 1000L else raw
        return normalized.takeIf { it in MIN_VALID_USAGE_EPOCH_SEC..MAX_VALID_USAGE_EPOCH_SEC }
    }

    suspend fun listChats(limit: Int = 29): Result<List<RemoteChatSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val clampedLimit = limit.coerceIn(1, 100)
            val payload = "[$clampedLimit,null,[null,null,1,null,null,null,null,null,null,1,null,null,null,1]]"
            val parsed = parseChatSummaries(
                executeBatchRpc(RPC_LIST_CHATS, payload),
                defaultPinned = false
            )

            val merged = LinkedHashMap<String, RemoteChatSummary>()
            for (chat in parsed) {
                if (!merged.containsKey(chat.cid)) {
                    merged[chat.cid] = chat
                }
            }

            merged.values.sortedWith(
                compareByDescending<RemoteChatSummary> { it.isPinned }
                    .thenByDescending { it.updatedAtMs }
            )
        }
    }

    suspend fun clearChatUnreadDot(cid: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payloadJson = json.encodeToString(
                buildJsonArray {
                    add(JsonNull)
                    add(buildJsonArray { add(buildJsonArray { add(JsonPrimitive("unread_metadata")) }) })
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(cid))
                            add(JsonNull)
                            add(JsonNull)
                            add(JsonNull)
                            add(JsonNull)
                            add(JsonNull)
                            add(
                                buildJsonArray {
                                    add(
                                        buildJsonArray {
                                            add(JsonPrimitive(cid))
                                            add(JsonPrimitive(""))
                                        }
                                    )
                                    add(JsonPrimitive(0))
                                }
                            )
                        }
                    )
                }
            )
            executeBatchRpc(RPC_CLEAR_UNREAD, payloadJson)
            Unit
        }
    }

    suspend fun loadChatMessages(cid: String, limit: Int = 25): Result<List<ChatMessage>> = withContext(Dispatchers.IO) {
        runCatching {
            val clampedLimit = limit.coerceIn(1, 100)
            val payloadJson = json.encodeToString(
                buildJsonArray {
                    add(JsonPrimitive(cid))
                    add(JsonPrimitive(clampedLimit))
                    add(JsonNull)
                    add(JsonPrimitive(1))
                    add(buildJsonArray { add(JsonPrimitive(1)) })
                    add(buildJsonArray {
                        add(JsonPrimitive(4))
                        add(JsonPrimitive(52))
                        add(JsonPrimitive(12))
                    })
                    add(JsonNull)
                    add(JsonPrimitive(1))
                }
            )

            val responseElement = try {
                executeBatchRpc(RPC_LOAD_CHAT, payloadJson)
            } catch (e: GeminiApiException) {
                if (e.code == 1167) {
                    return@runCatching emptyList()
                }
                throw e
            }
            val root = responseElement as? JsonArray ?: return@runCatching emptyList()
            val turns = root.arrAt(0) ?: return@runCatching emptyList()

            val messages = mutableListOf<ChatMessage>()
            val chronologicalTurns = turns.reversed()

            for ((index, turnEl) in chronologicalTurns.withIndex()) {
                val turn = turnEl as? JsonArray ?: continue
                val rid = turn.arrAt(0)?.strAt(1)?.takeIf { it.isNotBlank() }
                val baseTimestamp = turn.timestampMsAt(5)
                    ?: (System.currentTimeMillis() - (chronologicalTurns.size - index) * 1000L)

                val userPrompt = turn.arrAt(2)?.arrAt(0)?.strAt(0)
                if (!userPrompt.isNullOrEmpty()) {
                    messages.add(
                        ChatMessage(
                            id = "${rid ?: "${cid}_$index"}_user",
                            isUser = true,
                            text = userPrompt,
                            timestamp = baseTimestamp,
                            turnRid = rid
                        )
                    )
                }

                val candidates = turn.arrAt(3)?.arrAt(0)
                val firstCandidate = candidates?.arrAt(0)
                if (firstCandidate != null) {
                    val parsed = GeminiFrameParser.parseCandidate(firstCandidate, parentCid = cid, extraTurnContext = turn)
                    val turnRespBlock = turn.arrAt(3)
                    val candStatusCode = firstCandidate.arrAt(8)?.intAt(0)
                    val turnCompleteFlag = (turnRespBlock?.getOrNull(9) as? JsonPrimitive)?.booleanOrNull
                    val promptPendingCount = turn.arrAt(2)?.arrAt(16)?.size ?: 0
                    val isTurnStillStreaming = !parsed.isComplete && (
                        candStatusCode == 1 ||
                            turnCompleteFlag == false ||
                            promptPendingCount >= 2
                        )
                    if (parsed.text.isNotEmpty() ||
                        parsed.generatedImages.isNotEmpty() ||
                        parsed.generatedVideos.isNotEmpty() ||
                        !parsed.thoughts.isNullOrEmpty() ||
                        parsed.canvasArtifact != null ||
                        parsed.taskSteps.isNotEmpty() ||
                        !parsed.taskStatus.isNullOrBlank() ||
                        !parsed.browserScreenshotUrl.isNullOrBlank() ||
                        !parsed.approvalCommand.isNullOrBlank() ||
                        parsed.elicitationGroup != null
                    ) {
                        messages.add(
                            ChatMessage(
                                id = parsed.rcid ?: "${rid ?: "${cid}_$index"}_model",
                                isUser = false,
                                text = parsed.text,
                                thoughts = parsed.thoughts,
                                generatedImages = parsed.generatedImages,
                                generatedVideos = parsed.generatedVideos,
                                canvasArtifact = parsed.canvasArtifact,
                                timestamp = baseTimestamp + 1L,
                                isStreaming = isTurnStillStreaming,
                                isError = false,
                                rcid = parsed.rcid,
                                turnRid = rid,
                                turnRcid = parsed.rcid,
                                taskStatus = parsed.taskStatus,
                                taskSteps = parsed.taskSteps,
                                browserUrl = parsed.browserUrl,
                                browserScreenshotUrl = parsed.browserScreenshotUrl,
                                approvalCommand = parsed.approvalCommand,
                                elicitationGroup = parsed.elicitationGroup
                            )
                        )
                    }
                }
            }

            messages
        }
    }

    suspend fun deleteChat(cid: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payloadJson = json.encodeToString(
                buildJsonArray {
                    add(JsonPrimitive(cid))
                }
            )
            executeBatchRpc(RPC_DELETE_CHAT, payloadJson)
            contextTokens.remove(cid)
            Unit
        }
    }

    suspend fun pinChat(cid: String, pinned: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payloadJson = json.encodeToString(
                buildJsonArray {
                    add(JsonNull)
                    add(buildJsonArray { add(buildJsonArray { add(JsonPrimitive("pinned")) }) })
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(cid))
                            add(JsonNull)
                            add(JsonPrimitive(pinned))
                        }
                    )
                }
            )
            executeBatchRpc(RPC_UPDATE_CONVERSATION, payloadJson)
            Unit
        }
    }

    suspend fun renameChat(cid: String, newTitle: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = newTitle.trim()
            require(cleanTitle.isNotEmpty()) { "Название чата не может быть пустым" }
            val payloadJson = json.encodeToString(
                buildJsonArray {
                    add(JsonNull)
                    add(buildJsonArray { add(buildJsonArray { add(JsonPrimitive("title")) }) })
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(cid))
                            add(JsonPrimitive(cleanTitle))
                        }
                    )
                }
            )
            executeBatchRpc(RPC_UPDATE_CONVERSATION, payloadJson)
            Unit
        }
    }

    fun parseRawLibraryResponse(
        rawBody: String,
        capturedInnerPayload: String? = null
    ): ServerLibraryData {
        if (!capturedInnerPayload.isNullOrBlank() && capturedInnerPayload.trim().startsWith("[")) {
            cachedLibraryInnerPayload = capturedInnerPayload.trim()
        }
        val docs = mutableListOf<LibraryDocument>()
        val media = mutableListOf<LibraryMediaItem>()
        val seenDocIds = linkedSetOf<String>()
        val seenMediaUrls = linkedSetOf<String>()
        val envelopes = GeminiFrameParser.parseAllEnvelopes(rawBody)
        for (env in envelopes) {
            if (env is ParsedEnvelope.WrbFrame &&
                (env.rpcId == RPC_LIBRARY_LIST || env.rpcId == null)
            ) {
                val root = runCatching { json.parseToJsonElement(env.payloadJson) }.getOrNull()
                if (root != null) {
                    extractLibraryCardsFromJson(root, docs, media, seenDocIds, seenMediaUrls)
                }
            }
        }
        return ServerLibraryData(documents = docs, media = media)
    }

    private fun extractLibraryCardsFromJson(
        root: JsonElement,
        docs: MutableList<LibraryDocument>,
        media: MutableList<LibraryMediaItem>,
        seenDocIds: MutableSet<String>,
        seenMediaUrls: MutableSet<String>
    ) {
        val convRegex = Regex("""c_[0-9a-fA-F]{12,}""")
        val dateFmt = java.text.SimpleDateFormat("d MMM yyyy", Locale("ru"))
        val rootArr = root as? JsonArray ?: return
        val cards = rootArr.arrAt(0) ?: rootArr
        for (cardEl in cards) {
            val cardText = cardEl.toString()
            val cid = convRegex.find(cardText)?.value

            val foundMediaUrls = mutableListOf<String>()
            val foundStrings = mutableListOf<String>()
            var foundEpochSec: Long? = null

            fun walk(el: JsonElement, depth: Int) {
                if (depth > 14) return
                when (el) {
                    is JsonPrimitive -> {
                        if (el.isString) {
                            val s = el.content.trim()
                            if (s.startsWith("https://lh3.googleusercontent.com/") ||
                                s.startsWith("https://contribution.usercontent.google.com/download") ||
                                s.startsWith("https://work.fife.usercontent.google.com/")
                            ) {
                                foundMediaUrls.add(s)
                            } else if (s.length in 2..160 &&
                                !s.startsWith("http") &&
                                !s.startsWith("c_") &&
                                !s.startsWith("r_") &&
                                !s.startsWith("rc_") &&
                                !s.startsWith("$") &&
                                !s.startsWith("/")
                            ) {
                                foundStrings.add(s)
                            }
                        } else {
                            val num = el.longOrNull
                            if (num != null && num in 1_650_000_000L..2_100_000_000L && foundEpochSec == null) {
                                foundEpochSec = num
                            }
                        }
                    }
                    is JsonArray -> el.forEach { walk(it, depth + 1) }
                    is JsonObject -> el.values.forEach { walk(it, depth + 1) }
                }
            }
            walk(cardEl, 0)

            val bestTitle = foundStrings.firstOrNull { str ->
                !str.equals("image/jpeg", true) &&
                    !str.equals("image/png", true) &&
                    !str.equals("image/webp", true) &&
                    !str.equals("video/mp4", true) &&
                    !str.endsWith(".png", true) &&
                    !str.endsWith(".jpg", true) &&
                    !str.endsWith(".jpeg", true)
            }.orEmpty()

            if (foundMediaUrls.isNotEmpty()) {
                for (url in foundMediaUrls) {
                    val normalizedKey = url.substringBefore('?').substringBefore('=')
                    if (!seenMediaUrls.add(normalizedKey)) continue
                    val isAudio = url.contains(".mp3", ignoreCase = true) ||
                        url.contains(".wav", ignoreCase = true) ||
                        url.contains(".m4a", ignoreCase = true) ||
                        url.contains("audio", ignoreCase = true)
                    val isImageHost = url.contains("lh3.googleusercontent.com", ignoreCase = true) ||
                        url.contains("work.fife.usercontent.google.com", ignoreCase = true)
                    val isVid = !isAudio && !isImageHost && (
                        url.contains("video", ignoreCase = true) ||
                            url.contains(".mp4", ignoreCase = true) ||
                            url.contains("usercontent.google.com/download", ignoreCase = true)
                        )
                    val mime = when {
                        isAudio -> "audio/mpeg"
                        isVid -> "video/mp4"
                        else -> "image/jpeg"
                    }
                    media.add(
                        LibraryMediaItem(
                            url = url,
                            title = bestTitle,
                            conversationId = cid,
                            isVideo = isVid,
                            mimeType = mime
                        )
                    )
                }
            } else if (bestTitle.isNotBlank()) {
                val docId = cid ?: "doc_${bestTitle.hashCode()}"
                if (seenDocIds.add(docId)) {
                    val dateLabel = foundEpochSec?.let {
                        runCatching { dateFmt.format(java.util.Date(it * 1000L)) }.getOrNull()
                    }.orEmpty()
                    docs.add(
                        LibraryDocument(
                            id = docId,
                            title = bestTitle,
                            updatedAtLabel = dateLabel,
                            conversationId = cid
                        )
                    )
                }
            }
        }
    }

    suspend fun fetchServerLibrary(count: Int = 40): Result<ServerLibraryData> = withContext(Dispatchers.IO) {
        runCatching {
            val docs = mutableListOf<LibraryDocument>()
            val media = mutableListOf<LibraryMediaItem>()
            val seenDocIds = linkedSetOf<String>()
            val seenMediaUrls = linkedSetOf<String>()

            val payloadsToTry = buildList {
                cachedLibraryInnerPayload?.let { add(it) }
                add("[[1,2,3,4,5],$count,null]")
                add("[[1,2,3,4],$count,null]")
                add("[null,$count,null]")
                add("[[1,2],$count,null]")
                add("[[1],$count,null]")
                add("[[2],$count,null]")
            }.distinct()

            for (payloadStr in payloadsToTry) {
                val res = runCatching {
                    executeBatchRpc(
                        rpcId = RPC_LIBRARY_LIST,
                        payloadJson = payloadStr,
                        sourcePath = "/library",
                        hlOverride = hl
                    )
                }
                res.onSuccess { root ->
                    extractLibraryCardsFromJson(root, docs, media, seenDocIds, seenMediaUrls)
                }
                if (docs.isNotEmpty() || media.isNotEmpty()) {
                    cachedLibraryInnerPayload = payloadStr
                    break
                }
            }

            ServerLibraryData(
                documents = docs,
                media = media
            )
        }
    }

    suspend fun downloadGoogleDriveFile(
        fileId: String,
        driveKind: String,
        suggestedName: String? = null
    ): Result<Triple<ByteArray, String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val (downloadUrl, defaultMime, defaultExt) = when (driveKind.lowercase(Locale.US)) {
                "document" -> Triple(
                    "https://docs.google.com/document/d/$fileId/export?format=pdf",
                    "application/pdf",
                    ".pdf"
                )
                "spreadsheets" -> Triple(
                    "https://docs.google.com/spreadsheets/d/$fileId/export?format=xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    ".xlsx"
                )
                "presentation" -> Triple(
                    "https://docs.google.com/presentation/d/$fileId/export?format=pdf",
                    "application/pdf",
                    ".pdf"
                )
                else -> Triple(
                    "https://drive.google.com/uc?export=download&confirm=t&id=$fileId",
                    "application/octet-stream",
                    ""
                )
            }

            val driveClient = httpClient.newBuilder()
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
            val req = Request.Builder()
                .url(downloadUrl)
                .get()
                .header("User-Agent", DESKTOP_CHROME_UA)
                .header("Referer", "https://drive.google.com/")
                .build()

            driveClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw GeminiApiException("Не удалось скачать файл с Google Диска (HTTP ${resp.code})", resp.code)
                }
                val bytes = resp.body?.bytes()
                    ?: throw GeminiApiException("Пустой ответ от Google Диска")
                val contentType = resp.header("Content-Type")
                    ?.substringBefore(';')
                    ?.trim()
                    ?.takeIf { it.isNotBlank() && !it.equals("text/html", ignoreCase = true) }
                    ?: defaultMime
                if (resp.header("Content-Type")?.contains("text/html", ignoreCase = true) == true &&
                    bytes.size < 120_000 &&
                    String(bytes, StandardCharsets.UTF_8).contains("accounts.google.com", ignoreCase = true)
                ) {
                    throw GeminiAuthException("Нет доступа к файлу Google Диска. Проверьте вход в аккаунт.")
                }
                val cd = resp.header("Content-Disposition").orEmpty()
                val cdName = Regex("""filename\*?=(?:UTF-8''|"?)([^";\r\n]+)""")
                    .find(cd)?.groupValues?.getOrNull(1)
                    ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                    ?.trim()
                val baseName = (cdName?.takeIf { it.isNotBlank() }
                    ?: suggestedName?.trim()?.takeIf { it.isNotBlank() }
                    ?: "drive_$fileId")
                    .replace(Regex("""[\\/:*?"<>|]"""), "_")
                val finalName = if (defaultExt.isNotEmpty() && !baseName.endsWith(defaultExt, ignoreCase = true)) {
                    "$baseName$defaultExt"
                } else {
                    baseName
                }
                Triple(bytes, finalName, contentType)
            }
        }
    }

    suspend fun listNotebooks(): Result<List<GeminiNotebook>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = "[2,[\"en\"],0,null,[2]]"
            val raw = executeBatchRpc(
                rpcId = RPC_LIST_BOTS,
                payloadJson = payload,
                sourcePath = "/notebooks/view"
            )
            val root = raw as? JsonArray ?: return@runCatching emptyList()
            val items = root.arrAt(2) ?: return@runCatching emptyList()
            val parsed = mutableListOf<GeminiNotebook>()
            for (el in items) {
                val entry = el as? JsonArray ?: continue
                val id = entry.strAt(0)?.trim().orEmpty()
                if (id.isBlank()) continue
                val meta = entry.arrAt(1)
                val title = meta?.strAt(0)?.trim().orEmpty().ifEmpty { "Блокнот без названия" }
                val footer = meta?.arrAt(14)
                val updatedSec = footer?.arrAt(1)?.longAt(0)
                val sourceCount = footer?.intAt(2) ?: 0
                val cleanUuid = id.removePrefix("notebooks/")
                parsed.add(
                    GeminiNotebook(
                        id = id,
                        title = title,
                        sourceCount = sourceCount,
                        url = "https://gemini.google.com/notebook/$cleanUuid",
                        updatedAtSeconds = updatedSec
                    )
                )
            }
            parsed
        }
    }

    suspend fun getNotebookDetails(notebookId: String): Result<GeminiNotebook> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedId = if (notebookId.startsWith("notebooks/")) notebookId else "notebooks/$notebookId"
            val payload = json.encodeToString(
                buildJsonArray {
                    add(JsonPrimitive(normalizedId))
                    add(buildJsonArray { add(JsonPrimitive("en")) })
                    add(JsonPrimitive(0))
                }
            )
            val raw = executeBatchRpc(
                rpcId = RPC_GET_BOT,
                payloadJson = payload,
                sourcePath = "/$normalizedId"
            )
            val root = raw as? JsonArray ?: throw GeminiApiException("Пустой ответ блокнота")
            val entry = root.arrAt(0) ?: throw GeminiApiException("Блокнот не найден")
            val id = entry.strAt(0)?.trim().orEmpty().ifEmpty { normalizedId }
            val meta = entry.arrAt(1)
            val title = meta?.strAt(0)?.trim().orEmpty().ifEmpty { "Блокнот без названия" }
            val palette = meta?.arrAt(6)
            val accentHex = palette?.arrAt(3)?.strAt(0) ?: palette?.arrAt(4)?.strAt(0)
            val footer = meta?.arrAt(14)
            val updatedSec = footer?.arrAt(1)?.longAt(0)
            val sourcesContainer = meta?.arrAt(10)
            val sources = mutableListOf<NotebookSource>()
            val seenIds = mutableSetOf<String>()

            // Detailed source list at sourcesContainer[1] or fallback at sourcesContainer[0]
            val detailedList = sourcesContainer?.arrAt(1)
            if (detailedList != null) {
                for (itemEl in detailedList) {
                    val item = itemEl as? JsonArray ?: continue
                    val srcId = item.strAt(0)?.trim().orEmpty()
                    val info = item.arrAt(1)
                    val srcTitle = info?.strAt(1)?.trim().orEmpty()
                    val srcTs = info?.arrAt(2)?.longAt(0)
                    val srcUrl = info?.arrAt(3)?.strAt(0)?.trim().orEmpty()
                        .ifEmpty { info?.strAt(11)?.trim().orEmpty() }
                    val mime = info?.strAt(8)?.trim().orEmpty()
                    if (srcId.isNotBlank() && seenIds.add(srcId)) {
                        sources.add(
                            NotebookSource(
                                id = srcId,
                                title = srcTitle.ifEmpty { srcUrl.ifEmpty { "Источник" } },
                                url = srcUrl,
                                mimeType = mime,
                                updatedAtSeconds = srcTs
                            )
                        )
                    }
                }
            }
            if (sources.isEmpty()) {
                val fallbackList = sourcesContainer?.arrAt(0)
                if (fallbackList != null) {
                    for (itemEl in fallbackList) {
                        val item = itemEl as? JsonArray ?: continue
                        val srcTitle = item.strAt(2)?.trim().orEmpty()
                        val srcId = item.strAt(5)?.trim().orEmpty()
                        val srcTs = item.arrAt(9)?.longAt(0)
                        val mime = item.strAt(11)?.trim().orEmpty()
                        val srcUrl = item.arrAt(0)?.arrAt(13)?.strAt(0)?.trim().orEmpty()
                        if (srcId.isNotBlank() && seenIds.add(srcId)) {
                            sources.add(
                                NotebookSource(
                                    id = srcId,
                                    title = srcTitle.ifEmpty { srcUrl.ifEmpty { "Источник" } },
                                    url = srcUrl,
                                    mimeType = mime,
                                    updatedAtSeconds = srcTs
                                )
                            )
                        }
                    }
                }
            }

            val cleanUuid = id.removePrefix("notebooks/")
            GeminiNotebook(
                id = id,
                title = title,
                sourceCount = maxOf(sources.size, footer?.intAt(2) ?: 0),
                url = "https://gemini.google.com/notebook/$cleanUuid",
                accentHex = accentHex,
                sources = sources,
                updatedAtSeconds = updatedSec
            )
        }
    }

    suspend fun createNotebook(title: String): Result<GeminiNotebook> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = title.trim().ifEmpty { "Новый блокнот" }
            val createBotPayload = json.encodeToString(
                buildJsonArray {
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(cleanTitle))
                            repeat(11) { add(JsonNull) }
                            add(
                                buildJsonArray {
                                    add(JsonPrimitive(2))
                                    add(JsonNull)
                                    add(JsonNull)
                                    add(JsonNull)
                                    add(JsonPrimitive(1))
                                }
                            )
                        }
                    )
                }
            )
            val botAttempt = runCatching {
                executeBatchRpc(
                    rpcId = RPC_CREATE_BOT,
                    payloadJson = createBotPayload,
                    sourcePath = "/notebooks/create"
                )
            }
            val raw = botAttempt.getOrElse {
                val projPayload = json.encodeToString(
                    buildJsonArray {
                        add(JsonPrimitive(cleanTitle))
                    }
                )
                executeBatchRpc(
                    rpcId = RPC_CREATE_PROJECT,
                    payloadJson = projPayload,
                    sourcePath = "/notebooks/create"
                )
            }
            val createdId = findFirstStringMatching(raw) { it.startsWith("notebooks/") }
                ?: (raw as? JsonArray)?.strAt(0)
                ?: (raw as? JsonArray)?.arrAt(0)?.strAt(0)
                ?: throw GeminiApiException("Не удалось создать блокнот")
            val normalizedId = if (createdId.startsWith("notebooks/")) createdId else "notebooks/$createdId"
            val cleanUuid = normalizedId.removePrefix("notebooks/")
            GeminiNotebook(
                id = normalizedId,
                title = cleanTitle,
                sourceCount = 0,
                url = "https://gemini.google.com/notebook/$cleanUuid"
            )
        }
    }

    suspend fun deleteNotebook(notebookId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedId = if (notebookId.startsWith("notebooks/")) notebookId else "notebooks/$notebookId"
            val payload = json.encodeToString(buildJsonArray { add(JsonPrimitive(normalizedId)) })
            executeBatchRpc(
                rpcId = RPC_DELETE_BOT,
                payloadJson = payload,
                sourcePath = "/notebooks/view"
            )
            Unit
        }
    }

    suspend fun deleteNotebookSource(sourceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(buildJsonArray { add(JsonPrimitive(sourceId)) })
            executeBatchRpc(
                rpcId = RPC_DELETE_NOTEBOOK_SOURCE,
                payloadJson = payload,
                sourcePath = "/notebooks/view"
            )
            Unit
        }
    }

    suspend fun listScheduledActions(): Result<List<ScheduledAction>> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = executeBatchRpc(
                rpcId = RPC_LIST_SCHEDULES,
                payloadJson = "[]",
                sourcePath = "/scheduled"
            )
            val root = raw as? JsonArray ?: return@runCatching emptyList()
            val listArr = root.arrAt(0) ?: return@runCatching emptyList()
            listArr.mapNotNull { parseScheduledAction(it as? JsonArray) }
        }
    }

    suspend fun listRecommendedSchedules(): Result<List<RecommendedSchedule>> = withContext(Dispatchers.IO) {
        runCatching {
            val lang = Locale.getDefault().language.ifBlank { "ru" }
            val raw = executeBatchRpc(
                rpcId = RPC_LIST_RECOMMENDED_SCHEDULES,
                payloadJson = "[]",
                sourcePath = "/scheduled",
                hlOverride = lang
            )
            val parsed = mutableListOf<RecommendedSchedule>()
            val seen = mutableSetOf<String>()
            val root = raw as? JsonArray
            val listArr = root?.arrAt(0)
            if (listArr != null) {
                for (el in listArr) {
                    val item = el as? JsonArray ?: continue
                    val schedProto = item.arrAt(0)
                    val title = schedProto?.strAt(1)?.trim().orEmpty()
                        .ifEmpty { item.strAt(1)?.trim().orEmpty() }
                    val subtitle = item.strAt(1)?.trim().orEmpty()
                    val desc = item.strAt(2)?.trim().orEmpty()
                        .ifEmpty { subtitle }
                    val prompt = item.strAt(3)?.trim().orEmpty()
                        .ifEmpty { schedProto?.strAt(7)?.trim().orEmpty() }
                        .ifEmpty { desc }
                    if (title.isNotBlank() && seen.add(title)) {
                        parsed.add(
                            RecommendedSchedule(
                                title = title,
                                description = desc.ifBlank { title },
                                prompt = prompt.ifBlank { title }
                            )
                        )
                    }
                }
            }
            parsed
        }
    }

    suspend fun createScheduledAction(
        title: String,
        prompt: String,
        hour: Int = 9,
        minute: Int = 0,
        timezone: String = TimeZone.getDefault().id
    ): Result<ScheduledAction> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanPrompt = prompt.trim()
            val cleanTitle = title.trim().ifEmpty { cleanPrompt.take(48) }
            val scheduleProto = buildRemyScheduleProto(
                id = null,
                title = cleanTitle,
                prompt = cleanPrompt,
                isActive = true,
                hour = hour,
                minute = minute,
                timezone = timezone.ifBlank { "UTC" },
                conversationId = null
            )
            val payload = json.encodeToString(buildJsonArray { add(scheduleProto) })
            val raw = executeBatchRpc(
                rpcId = RPC_CREATE_SCHEDULE,
                payloadJson = payload,
                sourcePath = "/scheduled"
            )
            val createdArr = (raw as? JsonArray)?.arrAt(0)
            parseScheduledAction(createdArr) ?: ScheduledAction(
                id = UUID.randomUUID().toString(),
                title = cleanTitle,
                prompt = cleanPrompt,
                isActive = true,
                scheduleLabel = String.format(Locale.getDefault(), "Ежедневно около %02d:%02d", hour, minute),
                hour = hour,
                minute = minute,
                timezone = timezone
            )
        }
    }

    suspend fun updateScheduledAction(
        action: ScheduledAction,
        isActive: Boolean = action.isActive,
        title: String = action.title,
        prompt: String = action.prompt,
        hour: Int = action.hour,
        minute: Int = action.minute
    ): Result<ScheduledAction> = withContext(Dispatchers.IO) {
        runCatching {
            val scheduleProto = buildRemyScheduleProto(
                id = action.id,
                title = title.trim().ifEmpty { action.title },
                prompt = prompt.trim().ifEmpty { action.prompt },
                isActive = isActive,
                hour = hour,
                minute = minute,
                timezone = action.timezone.ifBlank { TimeZone.getDefault().id },
                conversationId = action.conversationId
            )
            val payload = json.encodeToString(buildJsonArray { add(scheduleProto) })
            val raw = executeBatchRpc(
                rpcId = RPC_UPDATE_SCHEDULE,
                payloadJson = payload,
                sourcePath = "/scheduled"
            )
            val updatedArr = (raw as? JsonArray)?.arrAt(0)
            parseScheduledAction(updatedArr) ?: action.copy(
                title = title,
                prompt = prompt,
                isActive = isActive,
                hour = hour,
                minute = minute
            )
        }
    }

    suspend fun deleteScheduledAction(scheduleId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(buildJsonArray { add(JsonPrimitive(scheduleId)) })
            executeBatchRpc(
                rpcId = RPC_DELETE_SCHEDULE,
                payloadJson = payload,
                sourcePath = "/scheduled"
            )
            Unit
        }
    }

    suspend fun getAgentMonothreadId(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val attempts = listOf(
                RPC_GET_MONOTHREAD to "[]",
                RPC_GET_MONOTHREAD to "[null,null,null,[1]]",
                RPC_GET_MONOTHREAD_META to "[]"
            )
            var lastPayloadSnippet = ""
            for ((rpc, payload) in attempts) {
                val res = runCatching {
                    executeBatchRpc(
                        rpcId = rpc,
                        payloadJson = payload,
                        sourcePath = "/agent"
                    )
                }.getOrNull() ?: continue
                val snippet = res.toString().take(400)
                lastPayloadSnippet = snippet
                NetworkDebugLog.log(
                    tag = "AgentMonothread:$rpc",
                    method = "POST",
                    url = "$GEMINI_ORIGIN/agent",
                    statusCode = 200,
                    requestSummary = payload,
                    responseSnippet = snippet
                )
                val direct = (res as? JsonArray)?.strAt(0)?.takeIf { it.length > 4 }
                    ?: (res as? JsonArray)?.arrAt(0)?.strAt(0)?.takeIf { it.length > 4 }
                    ?: findFirstStringMatching(res) { str ->
                        (str.startsWith("c_") || str.startsWith("m_") || str.startsWith("h_")) && str.length > 6
                    }
                if (!direct.isNullOrBlank()) {
                    return@runCatching direct
                }
            }
            throw GeminiApiException(
                if (lastPayloadSnippet.isNotBlank()) "Монотред Agent не найден (ответ записан в Debug Log)"
                else "Монотред Agent недоступен на этом аккаунте"
            )
        }
    }

    suspend fun clearAgentHistory(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            executeBatchRpc(
                rpcId = RPC_CLEAR_MONOTHREAD,
                payloadJson = "[]",
                sourcePath = "/agent"
            )
            Unit
        }
    }

    suspend fun getProactivitySettings(): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = executeBatchRpc(
                rpcId = RPC_GET_PROACTIVITY,
                payloadJson = "[]",
                sourcePath = "/agent"
            )
            val status = (raw as? JsonArray)?.intAt(3)
            status == 1
        }
    }

    suspend fun setProactivityEnabled(enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(
                buildJsonArray {
                    add(JsonNull)
                    add(JsonNull)
                    add(JsonNull)
                    add(JsonPrimitive(if (enabled) 1 else 2))
                }
            )
            executeBatchRpc(
                rpcId = RPC_UPDATE_PROACTIVITY,
                payloadJson = payload,
                sourcePath = "/agent"
            )
            Unit
        }
    }

    suspend fun listManagedSkills(): Result<List<ManagedSkill>> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = executeBatchRpc(
                rpcId = RPC_LIST_SKILLS,
                payloadJson = "[]",
                sourcePath = "/agent/skills"
            )
            val root = raw as? JsonArray ?: return@runCatching emptyList()
            val listArr = root.arrAt(0) ?: return@runCatching emptyList()
            val skills = mutableListOf<ManagedSkill>()
            for (el in listArr) {
                val item = el as? JsonArray ?: continue
                val id = item.strAt(0)?.trim().orEmpty()
                val name = item.strAt(1)?.trim().orEmpty()
                if (id.isBlank() || name.isBlank()) continue
                val desc = item.strAt(2)?.trim().orEmpty()
                val instr = item.strAt(3)?.trim().orEmpty().take(300)
                var enabled = true
                for (i in 4 until item.size) {
                    val b = (item[i] as? JsonPrimitive)?.booleanOrNull
                    if (b != null) {
                        enabled = b
                        break
                    }
                }
                skills.add(
                    ManagedSkill(
                        id = id,
                        name = name,
                        description = desc,
                        instructionsPreview = instr,
                        enabled = enabled
                    )
                )
            }
            skills
        }
    }

    suspend fun setManagedSkillEnabled(skillId: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(
                buildJsonArray {
                    add(JsonPrimitive(skillId))
                    add(JsonPrimitive(enabled))
                }
            )
            executeBatchRpc(
                rpcId = RPC_SET_SKILL_ENABLED,
                payloadJson = payload,
                sourcePath = "/agent/skills"
            )
            Unit
        }
    }

    suspend fun listRecommendedSkills(): Result<List<RecommendedSkill>> = withContext(Dispatchers.IO) {
        runCatching {
            val lang = Locale.getDefault().language.ifBlank { "ru" }
            val raw = executeBatchRpc(
                rpcId = RPC_LIST_RECOMMENDED_SKILLS,
                payloadJson = "[]",
                sourcePath = "/agent/skills",
                hlOverride = lang
            )
            val root = raw as? JsonArray ?: return@runCatching emptyList()
            val listArr = root.arrAt(0) ?: return@runCatching emptyList()
            val result = mutableListOf<RecommendedSkill>()
            for (el in listArr) {
                val item = el as? JsonArray ?: continue
                val id = item.strAt(0)?.trim().orEmpty()
                val name = item.strAt(1)?.trim().orEmpty()
                if (id.isBlank() || name.isBlank()) continue
                val desc = item.strAt(2)?.trim().orEmpty()
                val instr = item.strAt(3)?.trim().orEmpty()
                result.add(
                    RecommendedSkill(
                        id = id,
                        name = name,
                        description = desc,
                        instructions = instr
                    )
                )
            }
            result
        }
    }

    suspend fun addRecommendedSkill(skillId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(buildJsonArray { add(JsonPrimitive(skillId)) })
            executeBatchRpc(
                rpcId = RPC_ADD_RECOMMENDED_SKILL,
                payloadJson = payload,
                sourcePath = "/agent/skills"
            )
            Unit
        }
    }

    suspend fun deleteManagedSkill(skillId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(buildJsonArray { add(JsonPrimitive(skillId)) })
            executeBatchRpc(
                rpcId = RPC_DELETE_MANAGED_SKILL,
                payloadJson = payload,
                sourcePath = "/agent/skills"
            )
            Unit
        }
    }

    private suspend fun executeGraphqlGet(
        querySignature: String,
        variablesJson: String? = null
    ): JsonObject {
        ensureSessionReady()
        val encodedSig = URLEncoder.encode(querySignature, "UTF-8")
        val urlBuilder = StringBuilder("https://gemini.google.com/_/BardChatUi/graphql/schemas/GEMINI_WEB_GRAPHQL/executeQuery?query_signature=")
            .append(encodedSig)
        if (!variablesJson.isNullOrBlank()) {
            urlBuilder.append("&variables=").append(URLEncoder.encode(variablesJson, "UTF-8"))
        }
        val url = urlBuilder.toString()
        val request = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", CHROME_ANDROID_UA)
            .header("Accept", "application/json")
            .header("Referer", "https://gemini.google.com/agent")
            .build()
        httpClient.newCall(request).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            NetworkDebugLog.log(
                tag = "GraphQL:GET",
                method = "GET",
                url = url,
                statusCode = resp.code,
                requestSummary = "sig=${querySignature.take(18)}",
                responseSnippet = bodyStr.take(400),
                error = if (!resp.isSuccessful) "HTTP ${resp.code}" else null
            )
            if (!resp.isSuccessful) {
                throw IllegalStateException("GraphQL HTTP ${resp.code}")
            }
            val cleaned = bodyStr.trimStart().removePrefix(")]}'").trim()
            val el = json.parseToJsonElement(cleaned)
            return when (el) {
                is JsonArray -> el.firstOrNull() as? JsonObject ?: JsonObject(emptyMap())
                is JsonObject -> el
                else -> JsonObject(emptyMap())
            }
        }
    }

    private suspend fun executeGraphqlPost(
        querySignature: String,
        variablesJson: String
    ): JsonObject {
        ensureSessionReady()
        val url = "https://gemini.google.com/_/BardChatUi/graphql/schemas/GEMINI_WEB_GRAPHQL/executeQuery"
        val bodyPayload = """{"querySignature":${json.encodeToString(JsonPrimitive(querySignature))},"variables":$variablesJson}"""
        val request = Request.Builder()
            .url(url)
            .post(bodyPayload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", CHROME_ANDROID_UA)
            .header("Accept", "application/json")
            .header("Origin", "https://gemini.google.com")
            .header("Referer", "https://gemini.google.com/agent")
            .build()
        httpClient.newCall(request).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("GraphQL POST HTTP ${resp.code}")
            }
            val cleaned = bodyStr.trimStart().removePrefix(")]}'").trim()
            val el = json.parseToJsonElement(cleaned)
            return when (el) {
                is JsonArray -> el.firstOrNull() as? JsonObject ?: JsonObject(emptyMap())
                is JsonObject -> el
                else -> JsonObject(emptyMap())
            }
        }
    }

    suspend fun loadAgentHistory(count: Int = 25): Result<Pair<String?, List<AgentTurn>>> = withContext(Dispatchers.IO) {
        runCatching {
            val clamped = count.coerceIn(5, 50)
            val rootObj = runCatching {
                executeGraphqlGet(GQL_AGENT_HISTORY_SIG, """{"count":$clamped}""")
            }.getOrElse {
                executeGraphqlGet(GQL_AGENT_HISTORY_FALLBACK_SIG, null)
            }
            val edges = rootObj["data"]
                ?.let { it as? JsonObject }?.get("viewer")
                ?.let { it as? JsonObject }?.get("monothreadConversationTurns")
                ?.let { it as? JsonObject }?.get("edges") as? JsonArray
                ?: JsonArray(emptyList())

            var resolvedCid: String? = null
            val turns = mutableListOf<AgentTurn>()
            for (edgeEl in edges) {
                val node = (edgeEl as? JsonObject)?.get("node") as? JsonObject ?: continue
                val ids = node["currentTurnIdentifiers"] as? JsonObject
                val cid = (ids?.get("conversationId") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val rid = (ids?.get("requestId") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (cid.isNotBlank() && resolvedCid == null) {
                    resolvedCid = cid
                }
                val reqObj = node["request"] as? JsonObject
                val queryObj = reqObj?.get("query") as? JsonObject
                val userText = (queryObj?.get("text") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val highlightObj = reqObj?.get("highlightToAskContext") as? JsonObject
                val quotedText = (highlightObj?.get("highlightedText") as? JsonPrimitive)?.contentOrNull?.trim()
                    ?.takeIf { it.isNotBlank() }

                val respObj = node["response"] as? JsonObject
                val rcid = (respObj?.get("selectedResponseId") as? JsonPrimitive)?.contentOrNull?.trim()
                val modelResponses = respObj?.get("modelResponses") as? JsonArray
                val firstResp = modelResponses?.firstOrNull() as? JsonObject
                val textResp = ((firstResp?.get("textResponse") as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull
                    ?: ((firstResp?.get("markdownResponse") as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull
                    ?: extractAstText(respObj?.get("selectedParsedResponse") as? JsonObject)

                val tsMicros = (node["requestTimestampMicros"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
                    ?: (respObj?.get("responseTimestampMicros") as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
                    ?: 0L
                val tsMs = if (tsMicros > 1_000_000_000_000_000L) tsMicros / 1000L else tsMicros

                if (userText.isNotBlank() || textResp.isNotBlank()) {
                    turns.add(
                        AgentTurn(
                            requestId = rid.ifBlank { "turn_${turns.size}" },
                            conversationId = cid,
                            responseId = rcid,
                            userText = userText,
                            assistantText = textResp.trim(),
                            quotedText = quotedText,
                            timestampMs = tsMs
                        )
                    )
                }
            }
            val chronological = turns.reversed()
            resolvedCid to chronological
        }
    }

    private fun extractAstText(obj: JsonObject?): String {
        if (obj == null) return ""
        val sb = StringBuilder()
        fun walk(el: JsonElement?) {
            when (el) {
                is JsonObject -> {
                    val t = (el["text"] as? JsonPrimitive)?.contentOrNull
                    if (!t.isNullOrBlank()) {
                        if (sb.isNotEmpty()) sb.append("\n")
                        sb.append(t)
                    }
                    el["constrainedChildren"]?.let { walk(it) }
                    el["children"]?.let { walk(it) }
                }
                is JsonArray -> el.forEach { walk(it) }
                else -> Unit
            }
        }
        walk(obj)
        return sb.toString().trim()
    }

    suspend fun markAgentRead(conversationId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val vars = """{"conversationId":${json.encodeToString(JsonPrimitive(conversationId))},"unreadMetadata":{"unreadTurnCount":"0"}}"""
            executeGraphqlPost(GQL_MARK_AGENT_READ_SIG, vars)
            Unit
        }
    }

    suspend fun listConnectors(): Result<List<GeminiConnector>> = withContext(Dispatchers.IO) {
        runCatching {
            val lang = Locale.getDefault().language.ifBlank { "ru" }
            val categoryById = mutableMapOf<String, String>()
            runCatching {
                val catPayload = """[1,null,null,null,null,1,null,${json.encodeToString(JsonPrimitive(lang))},1,0]"""
                val catRaw = executeBatchRpc(
                    rpcId = RPC_LIST_DISCOVER_CATALOG,
                    payloadJson = catPayload,
                    sourcePath = "/customize/connectors",
                    hlOverride = lang
                ) as? JsonArray
                val catList = catRaw?.arrAt(0)
                if (catList != null) {
                    for (el in catList) {
                        val it = el as? JsonArray ?: continue
                        val id = it.strAt(0)?.trim().orEmpty()
                        val cat = it.strAt(5)?.trim().orEmpty()
                        if (id.isNotBlank() && cat.isNotBlank()) {
                            categoryById[id] = cat
                        }
                    }
                }
            }

            val detailPayload = """[${json.encodeToString(JsonPrimitive(lang))},null,null,null,1]"""
            val raw = executeBatchRpc(
                rpcId = RPC_LIST_CONNECTORS_DETAIL,
                payloadJson = detailPayload,
                sourcePath = "/customize/connectors",
                hlOverride = lang
            ) as? JsonArray
            val listArr = raw?.arrAt(0) ?: return@runCatching emptyList()
            val result = mutableListOf<GeminiConnector>()
            val seen = mutableSetOf<String>()
            for (el in listArr) {
                val item = el as? JsonArray ?: continue
                val id = item.strAt(0)?.trim().orEmpty()
                val name = item.strAt(1)?.trim().orEmpty()
                if (id.isBlank() || name.isBlank() || !seen.add(id)) continue
                val desc = item.strAt(2)?.trim().orEmpty()
                val statusCode = item.arrAt(4)?.intAt(0) ?: 1
                val iconUrl = item.strAt(5)?.trim()?.takeIf { it.startsWith("http") }
                    ?: item.firstOrNull { el2 ->
                        (el2 as? JsonPrimitive)?.contentOrNull?.let { u ->
                            u.startsWith("http") && (u.contains("gstatic.com") || u.contains("googleusercontent.com"))
                        } == true
                    }?.let { (it as JsonPrimitive).contentOrNull }
                val darkIconUrl = item.strAt(19)?.trim()?.takeIf { it.startsWith("http") }
                val metaArr = item.arrAt(15)
                val oauthArr = metaArr?.arrAt(4)
                val requiresOAuth = (oauthArr?.getOrNull(0) as? JsonPrimitive)?.booleanOrNull == true
                result.add(
                    GeminiConnector(
                        id = id,
                        name = name,
                        description = desc,
                        iconUrl = iconUrl,
                        darkIconUrl = darkIconUrl,
                        category = categoryById[id].orEmpty(),
                        isInstalled = statusCode == 3,
                        requiresOAuth = requiresOAuth
                    )
                )
            }
            result
        }
    }

    suspend fun setConnectorEnabled(connectorId: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val statusCode = if (enabled) 3 else 2
            val payload = """[[null,null,null,[[$statusCode,null,${json.encodeToString(JsonPrimitive(connectorId))}]]],null,[4]]"""
            executeBatchRpc(
                rpcId = RPC_WRITE_PREFS,
                payloadJson = payload,
                sourcePath = "/customize/connectors"
            )
            Unit
        }
    }

    private fun parseScheduledAction(entry: JsonArray?): ScheduledAction? {
        if (entry == null) return null
        val id = entry.strAt(0)?.trim().orEmpty()
        if (id.isBlank()) return null
        val title = entry.strAt(1)?.trim().orEmpty().ifEmpty { "Запланированная задача" }
        val activeFlag = (entry.getOrNull(2) as? JsonPrimitive)?.booleanOrNull
        val statusCode = entry.intAt(9)
        val isActive = when {
            statusCode == 2 -> false
            statusCode == 1 -> true
            activeFlag != null -> activeFlag
            else -> true
        }
        val dailyTime = entry.arrAt(3)?.arrAt(0)
        val hour = dailyTime?.intAt(0) ?: 9
        val minute = dailyTime?.intAt(1) ?: 0
        val timezone = entry.strAt(6)?.trim().orEmpty()
        val prompt = entry.strAt(7)?.trim().orEmpty()
        val conversationId = entry.strAt(11)?.trim()?.takeIf { it.isNotBlank() }
        val lastRunEpoch = entry.arrAt(21)?.longAt(0)
        val label = entry.strAt(23)?.trim().orEmpty()
            .ifEmpty { String.format(Locale.getDefault(), "Ежедневно около %02d:%02d", hour, minute) }
        return ScheduledAction(
            id = id,
            title = title,
            prompt = prompt,
            isActive = isActive,
            scheduleLabel = label,
            hour = hour,
            minute = minute,
            timezone = timezone,
            conversationId = conversationId,
            lastRunEpochSeconds = lastRunEpoch
        )
    }

    private fun buildRemyScheduleProto(
        id: String?,
        title: String,
        prompt: String,
        isActive: Boolean,
        hour: Int,
        minute: Int,
        timezone: String,
        conversationId: String?
    ): JsonArray = buildJsonArray {
        if (id.isNullOrBlank()) add(JsonNull) else add(JsonPrimitive(id)) // [0] field 1: id
        add(JsonPrimitive(title))                                           // [1] field 2: title
        add(JsonPrimitive(isActive))                                        // [2] field 3: isActive
        add(
            buildJsonArray {
                add(
                    buildJsonArray {
                        add(JsonPrimitive(hour))
                        if (minute > 0) add(JsonPrimitive(minute))
                    }
                )
            }
        )                                                                   // [3] field 4: daily trigger
        add(JsonNull)                                                       // [4] field 5: weekly
        add(JsonNull)                                                       // [5] field 6
        add(JsonPrimitive(timezone))                                        // [6] field 7: timezone
        add(JsonPrimitive(prompt))                                          // [7] field 8: prompt
        add(JsonPrimitive(""))                                              // [8] field 9: description
        add(JsonPrimitive(if (isActive) 1 else 2))                          // [9] field 10: status (1=active, 2=paused)
        add(JsonNull)                                                       // [10] field 11
        if (conversationId.isNullOrBlank()) add(JsonNull) else add(JsonPrimitive(conversationId)) // [11] field 12: conversationId
    }

    private fun findFirstStringMatching(element: JsonElement, predicate: (String) -> Boolean): String? {
        when (element) {
            is JsonPrimitive -> {
                val s = element.contentOrNull
                if (s != null && predicate(s)) return s
            }
            is JsonArray -> {
                for (child in element) {
                    val found = findFirstStringMatching(child, predicate)
                    if (found != null) return found
                }
            }
            is JsonObject -> {
                for (child in element.values) {
                    val found = findFirstStringMatching(child, predicate)
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun fetchNotebookSessionTokens(): Triple<String, String?, String?> {
        val nlmClient = httpClient.newBuilder()
            .cookieJar(imageCookieJar)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        var currentUrl = "https://notebooklm.google.com/".toHttpUrl()
        val visited = linkedSetOf<String>()
        var finalUrl = currentUrl.toString()
        var statusCode = 0
        var body = ""
        var isAuthRedirect = false

        for (hop in 0 until 10) {
            if (!visited.add(currentUrl.toString())) {
                isAuthRedirect = true
                break
            }
            val req = Request.Builder()
                .url(currentUrl)
                .get()
                .header("User-Agent", CHROME_ANDROID_UA)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                .build()
            nlmClient.newCall(req).execute().use { resp ->
                statusCode = resp.code
                finalUrl = resp.request.url.toString()
                if (statusCode in 300..399) {
                    val loc = resp.header("Location")?.trim()
                    val nextUrl = loc?.let { currentUrl.resolve(it) }
                    val nextStr = nextUrl?.toString().orEmpty()
                    val isInteractiveLogin = nextStr.contains("accounts.google.com/v3/signin", true) ||
                        nextStr.contains("accounts.google.com/InteractiveLogin", true) ||
                        nextStr.contains("accounts.google.com/AccountChooser", true) ||
                        (nextStr.contains("accounts.google.com/ServiceLogin", true) && !nextStr.contains("passive=", true))
                    if (isInteractiveLogin || nextUrl == null) {
                        isAuthRedirect = true
                        finalUrl = nextStr.ifBlank { finalUrl }
                        return@use
                    }
                    currentUrl = nextUrl
                    return@use
                }
                body = resp.body?.string().orEmpty()
            }
            if (isAuthRedirect || statusCode !in 300..399) {
                break
            }
        }
        if (finalUrl.contains("accounts.google.com", ignoreCase = true)) {
            isAuthRedirect = true
        }
        val token = REGEX_SNLM0E.find(body)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: Regex("\\\"SNlM0e\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"").find(body)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        val bl = REGEX_CFB2H.find(body)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        val fSid = REGEX_FDRFJE.find(body)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: REGEX_FSID_FALLBACK.find(body)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        NetworkDebugLog.log(
            tag = "NotebookAuth",
            method = "GET",
            url = finalUrl,
            statusCode = statusCode,
            requestSummary = "token=${token != null}, bl=${bl != null}, sid=${fSid != null}",
            responseSnippet = body.take(400),
            error = if (isAuthRedirect) "Redirected to accounts.google.com" else if (token == null) "SNlM0e missing" else null
        )
        if (isAuthRedirect) {
            throw GeminiAuthException("Сессия Google не авторизована в NotebookLM. Перевойдите в аккаунт.")
        }
        if (statusCode !in 200..299 || token == null) {
            throw GeminiAuthException("Не удалось получить токен NotebookLM (HTTP $statusCode)")
        }
        return Triple(token, bl, fSid)
    }

    private fun executeNotebookBatchRpc(
        rpcId: String,
        payloadJson: String,
        snlm0e: String,
        bl: String?,
        fSid: String?
    ): JsonElement {
        val urlBuilder = "https://notebooklm.google.com/_/LabsTailwindUi/data/batchexecute"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("rpcids", rpcId)
            .addQueryParameter("source-path", "/")
            .addQueryParameter("hl", "ru")
            .addQueryParameter("_reqid", nextReqId().toString())
            .addQueryParameter("rt", "c")
        if (!bl.isNullOrBlank()) urlBuilder.addQueryParameter("bl", bl)
        if (!fSid.isNullOrBlank()) urlBuilder.addQueryParameter("f.sid", fSid)

        val fReq = json.encodeToString(
            buildJsonArray {
                add(
                    buildJsonArray {
                        add(
                            buildJsonArray {
                                add(JsonPrimitive(rpcId))
                                add(JsonPrimitive(payloadJson))
                                add(JsonNull)
                                add(JsonPrimitive("generic"))
                            }
                        )
                    }
                )
            }
        )
        val formBody = FormBody.Builder()
            .add("f.req", fReq)
            .add("at", snlm0e)
            .build()
        val request = Request.Builder()
            .url(urlBuilder.build())
            .post(formBody)
            .header("User-Agent", DESKTOP_CHROME_UA)
            .header("Content-Type", CONTENT_TYPE_FORM)
            .header("Origin", "https://notebooklm.google.com")
            .header("Referer", "https://notebooklm.google.com/")
            .header("X-Same-Domain", "1")
            .build()
        val rawBody = httpClient.newCall(request).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            NetworkDebugLog.log(
                tag = "NotebookRPC:$rpcId",
                method = "POST",
                url = request.url.toString(),
                statusCode = resp.code,
                requestSummary = payloadJson.take(180),
                responseSnippet = bodyStr.take(600)
            )
            if (!resp.isSuccessful) {
                throw GeminiApiException("Ошибка Блокнотов (HTTP ${resp.code})", resp.code)
            }
            bodyStr
        }
        val envelopes = GeminiFrameParser.parseAllEnvelopes(rawBody)
        val errEnv = envelopes.filterIsInstance<ParsedEnvelope.ErrorFrame>().firstOrNull()
        if (errEnv != null) {
            throw GeminiApiException("NotebookLM: ${errEnv.message} (код ${errEnv.code})", errEnv.code)
        }
        val wrb = envelopes.filterIsInstance<ParsedEnvelope.WrbFrame>()
            .firstOrNull { it.rpcId == rpcId || it.rpcId == null }
            ?: throw GeminiApiException("Пустой ответ от Блокнотов ($rpcId)")
        return json.parseToJsonElement(wrb.payloadJson)
    }

    suspend fun stopGeneration(
        cid: String,
        rid: String,
        controlToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payloadJson = json.encodeToString(
                buildJsonArray {
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(cid))
                            add(JsonPrimitive(rid))
                        }
                    )
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(controlToken))
                        }
                    )
                }
            )
            executeBatchRpc(RPC_STOP_GENERATION, payloadJson)
            Unit
        }
    }

    suspend fun uploadFile(
        bytes: ByteArray,
        fileName: String,
        mimeType: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSessionReady()

            val safeMime = mimeType.takeIf { it.isNotBlank() } ?: "application/octet-stream"
            val mediaType = safeMime.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()
            val startBody = "File name: $fileName".toRequestBody(CONTENT_TYPE_FORM.toMediaType())

            val startRequestBuilder = Request.Builder()
                .url(UPLOAD_URL)
                .post(startBody)
                .header("Origin", GEMINI_ORIGIN)
                .header("Referer", GEMINI_REFERER)
                .header("User-Agent", CHROME_ANDROID_UA)
                .header("X-Tenant-Id", UPLOAD_TENANT_ID)
                .header("Push-ID", pushId)
                .header("X-Goog-Upload-Protocol", "resumable")
                .header("X-Goog-Upload-Command", "start")
                .header("X-Goog-Upload-Header-Content-Length", bytes.size.toString())
                .header("X-Goog-Upload-Header-Content-Type", safeMime)
            clientPctx?.takeIf { it.isNotBlank() }?.let {
                startRequestBuilder.header("X-Client-Pctx", it)
            }

            var uploadSessionUrl: String? = null
            var directBody: String? = null

            httpClient.newCall(startRequestBuilder.build()).execute().use { startResp ->
                val respBody = startResp.body?.string().orEmpty().trim()
                if (startResp.code == 401 || startResp.code == 403) {
                    NetworkDebugLog.log(
                        tag = "UploadFile",
                        method = "POST",
                        url = UPLOAD_URL,
                        statusCode = startResp.code,
                        requestSummary = "start file=$fileName (${bytes.size} bytes, $safeMime)",
                        responseSnippet = respBody.take(256),
                        error = "HTTP ${startResp.code}"
                    )
                    throw GeminiAuthException("Нет доступа для загрузки файла (HTTP ${startResp.code}).")
                }
                if (startResp.isSuccessful) {
                    uploadSessionUrl = startResp.header("X-Goog-Upload-URL")
                        ?: startResp.header("x-goog-upload-url")
                    if (uploadSessionUrl.isNullOrBlank() && respBody.startsWith("/")) {
                        directBody = respBody
                    }
                } else {
                    NetworkDebugLog.log(
                        tag = "UploadFile",
                        method = "POST",
                        url = UPLOAD_URL,
                        statusCode = startResp.code,
                        requestSummary = "start file=$fileName (${bytes.size} bytes, $safeMime)",
                        responseSnippet = respBody.take(256),
                        error = "Resumable start HTTP ${startResp.code}, trying multipart"
                    )
                }
            }

            if (!directBody.isNullOrBlank()) {
                return@runCatching directBody!!
            }

            if (!uploadSessionUrl.isNullOrBlank()) {
                val finalizeRequest = Request.Builder()
                    .url(uploadSessionUrl!!)
                    .post(bytes.toRequestBody(mediaType))
                    .header("Origin", GEMINI_ORIGIN)
                    .header("Referer", GEMINI_REFERER)
                    .header("User-Agent", CHROME_ANDROID_UA)
                    .header("X-Tenant-Id", UPLOAD_TENANT_ID)
                    .header("Push-ID", pushId)
                    .header("X-Goog-Upload-Protocol", "resumable")
                    .header("X-Goog-Upload-Command", "upload, finalize")
                    .header("X-Goog-Upload-Offset", "0")
                    .build()

                return@runCatching httpClient.newCall(finalizeRequest).execute().use { response ->
                    val body = response.body?.string().orEmpty().trim()
                    if (response.code == 401 || response.code == 403) {
                        NetworkDebugLog.log(
                            tag = "UploadFile",
                            method = "POST",
                            url = uploadSessionUrl!!,
                            statusCode = response.code,
                            requestSummary = "finalize file=$fileName (${bytes.size} bytes, $safeMime)",
                            responseSnippet = body.take(256),
                            error = "HTTP ${response.code}"
                        )
                        throw GeminiAuthException("Нет доступа для загрузки файла (HTTP ${response.code}).")
                    }
                    if (!response.isSuccessful || body.isBlank()) {
                        NetworkDebugLog.log(
                            tag = "UploadFile",
                            method = "POST",
                            url = uploadSessionUrl!!,
                            statusCode = response.code,
                            requestSummary = "finalize file=$fileName (${bytes.size} bytes, $safeMime)",
                            responseSnippet = body.take(256),
                            error = "Upload finalize failed: HTTP ${response.code}"
                        )
                        throw GeminiApiException("Ошибка загрузки файла (HTTP ${response.code})", response.code)
                    }
                    NetworkDebugLog.log(
                        tag = "UploadFile",
                        method = "POST",
                        url = UPLOAD_URL,
                        statusCode = response.code,
                        requestSummary = "resumable file=$fileName (${bytes.size} bytes, $safeMime)",
                        responseSnippet = body.take(256)
                    )
                    body
                }
            }

            // Fallback: direct multipart POST to push.clients6.google.com/upload/
            val multipartBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", fileName, bytes.toRequestBody(mediaType))
                .build()

            val fallbackRequest = Request.Builder()
                .url(UPLOAD_URL)
                .post(multipartBody)
                .header("Origin", GEMINI_ORIGIN)
                .header("Referer", GEMINI_REFERER)
                .header("User-Agent", CHROME_ANDROID_UA)
                .header("X-Tenant-Id", UPLOAD_TENANT_ID)
                .header("Push-ID", pushId)
                .build()

            httpClient.newCall(fallbackRequest).execute().use { response ->
                val body = response.body?.string().orEmpty().trim()
                if (response.code == 401 || response.code == 403) {
                    throw GeminiAuthException("Нет доступа для загрузки файла (HTTP ${response.code}).")
                }
                if (!response.isSuccessful || body.isBlank()) {
                    NetworkDebugLog.log(
                        tag = "UploadFile",
                        method = "POST",
                        url = UPLOAD_URL,
                        statusCode = response.code,
                        requestSummary = "multipart file=$fileName (${bytes.size} bytes, $safeMime)",
                        responseSnippet = body.take(256),
                        error = "Upload failed: HTTP ${response.code}"
                    )
                    throw GeminiApiException("Ошибка загрузки файла (HTTP ${response.code})", response.code)
                }
                NetworkDebugLog.log(
                    tag = "UploadFile",
                    method = "POST",
                    url = UPLOAD_URL,
                    statusCode = response.code,
                    requestSummary = "multipart file=$fileName (${bytes.size} bytes, $safeMime)",
                    responseSnippet = body.take(256)
                )
                body
            }
        }
    }

    fun streamGenerate(
        prompt: String,
        cid: String?,
        rid: String?,
        rcid: String?,
        model: DiscoveredModel?,
        uploadedAttachments: List<Pair<String, String>> = emptyList(),
        isTemporaryChat: Boolean = false,
        featureMode: Int? = null,
        selectedToolOptions: Map<Int, Int> = emptyMap(),
        thinkingLevelOverride: Int? = null,
        personalIntelligenceEnabled: Boolean? = null,
        branchParentContext: Triple<String, String, String>? = null,
        branchTurnIndex: Int? = null,
        branchAction: Int? = null,
        previousTurnCount: Int = 0
    ): Flow<StreamChunk> = flow {
        ensureSessionReady()

        val isGuest = _isGuestSession.value || snlm0e.isNullOrBlank()
        val isTaskMode = !isGuest && featureMode == 40
        val isVideoFeature = !isGuest && featureMode == 11
        val isMusicFeature = !isGuest && featureMode == 21
        if (isTaskMode) {
            ensureTaskModeOnboarding()
        }
        val effectiveTempChat = if (isTaskMode || isVideoFeature || isGuest) false else isTemporaryChat

        val activeAt = snlm0e
        if (!isGuest && activeAt.isNullOrBlank()) {
            throw GeminiAuthException("Токен сессии отсутствует. Выполните вход заново.")
        }
        if (!isGuest && model == null && !modelsDiscovered) {
            runCatching { discoverModels() }
        }
        val activeModel = if (isGuest) {
            GUEST_MODEL
        } else {
            model ?: _availableModels.value.firstOrNull() ?: DEFAULT_FALLBACK_MODELS.first()
        }
        val effectiveThinkingLevel = when {
            isGuest -> null
            isTaskMode -> 1
            thinkingLevelOverride == 0 -> null
            else -> thinkingLevelOverride ?: activeModel.thinkingLevel
        }
        val reqUuidUpper = UUID.randomUUID().toString().uppercase(Locale.US)
        val innerHexUuid = UUID.randomUUID().toString().replace("-", "").lowercase(Locale.US)
        val existingContextToken = cid?.let { contextTokens[it] }

        val inner81 = buildInner81Payload(
            prompt = prompt,
            cid = cid,
            rid = rid,
            rcid = rcid,
            contextToken = existingContextToken,
            innerHexUuid = innerHexUuid,
            reqUuidUpper = reqUuidUpper,
            model = activeModel,
            uploadedAttachments = if (isGuest) emptyList() else uploadedAttachments,
            isTemporaryChat = effectiveTempChat,
            featureMode = if (isGuest) null else featureMode,
            selectedToolOptions = if (isGuest) emptyMap() else selectedToolOptions,
            effectiveThinkingLevel = effectiveThinkingLevel,
            personalIntelligenceEnabled = if (isGuest) null else personalIntelligenceEnabled,
            branchParentContext = branchParentContext,
            branchTurnIndex = branchTurnIndex,
            branchAction = branchAction,
            previousTurnCount = previousTurnCount,
            isGuest = isGuest
        )

        val fReq = json.encodeToString(
            buildJsonArray {
                add(JsonNull)
                add(JsonPrimitive(json.encodeToString(inner81)))
            }
        )

        val url = buildStreamGenerateUrl()
        val formBuilder = FormBody.Builder()
            .add("f.req", fReq)
        if (!activeAt.isNullOrBlank()) {
            formBuilder.add("at", activeAt)
        }
        val formBody = formBuilder.build()

        val modelHeader = buildModelExtHeader(
            model = activeModel,
            isTemporaryChat = effectiveTempChat,
            effectiveThinkingLevel = effectiveThinkingLevel,
            isTaskMode = isTaskMode,
            isGuest = isGuest
        )
        val request = Request.Builder()
            .url(url)
            .post(formBody)
            .header("Content-Type", CONTENT_TYPE_FORM)
            .header("Origin", GEMINI_ORIGIN)
            .header("Referer", GEMINI_REFERER)
            .header("User-Agent", CHROME_ANDROID_UA)
            .header("X-Same-Domain", "1")
            .header("x-goog-ext-525005358-jspb", "[\"$reqUuidUpper\",1]")
            .header("x-goog-ext-73010989-jspb", "[0]")
            .header("x-goog-ext-73010990-jspb", "[0,0,0]")
            .header("x-goog-ext-525001261-jspb", modelHeader)
            .build()

        val call = httpClient.newCall(request)
        val completionHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            call.cancel()
        }

        var lastEmittedChunk: StreamChunk? = null
        var emittedComplete = false
        var emittedAnyContent = false
        var lastAsyncRunning = false
        var lastCid: String? = cid
        var lastRid: String? = rid
        var lastRcid: String? = rcid
        var lastControlToken: String? = null
        var lastText = ""
        var frameCount = 0
        var wrbCount = 0
        var chunkCount = 0
        val rawPreview = StringBuilder()

        try {
            call.execute().use { response ->
                val finalUrl = response.request.url.toString()
                if (response.code == 401 || response.code == 403 ||
                    finalUrl.contains("accounts.google.com", ignoreCase = true)
                ) {
                    _isSessionReady.value = false
                    NetworkDebugLog.log(
                        tag = "StreamGenerate",
                        method = "POST",
                        url = finalUrl,
                        statusCode = response.code,
                        requestSummary = "model=${activeModel.id}, cid=${cid ?: "new"}, temp=$isTemporaryChat",
                        error = "HTTP ${response.code}"
                    )
                    throw GeminiAuthException("Сессия истекла (HTTP ${response.code}). Выполните вход заново.")
                }

                if (!response.isSuccessful) {
                    val errBody = response.body?.string().orEmpty()
                    NetworkDebugLog.log(
                        tag = "StreamGenerate",
                        method = "POST",
                        url = finalUrl,
                        statusCode = response.code,
                        requestSummary = "model=${activeModel.id}, cid=${cid ?: "new"}, temp=$isTemporaryChat",
                        responseSnippet = errBody.take(512),
                        error = "HTTP ${response.code}"
                    )
                    throw GeminiApiException("Ошибка генерации ответа (HTTP ${response.code})", response.code)
                }

                val bodyStream = response.body?.byteStream()
                    ?: throw GeminiApiException("Пустой поток ответа от сервера Gemini.")

                NetworkDebugLog.log(
                    tag = "StreamGenerate",
                    method = "POST",
                    url = finalUrl,
                    statusCode = response.code,
                    requestSummary = "model=${activeModel.id} (${activeModel.modelNumber}), cid=${cid ?: "new"}, files=${uploadedAttachments.size}, temp=$isTemporaryChat, feature=${featureMode ?: "none"}, thinking=${effectiveThinkingLevel ?: "default"}",
                    responseSnippet = "Streaming started"
                )

                BufferedReader(InputStreamReader(bodyStream, StandardCharsets.UTF_8)).use { br ->
                    GeminiFrameParser.readFramesSuspending(
                        reader = br,
                        onRawLine = { line ->
                            if (rawPreview.length < 900) {
                                if (rawPreview.isNotEmpty()) rawPreview.append(" | ")
                                rawPreview.append(line.take(450))
                            }
                        }
                    ) { frameArray ->
                        currentCoroutineContext().ensureActive()
                        frameCount++
                        val envelopes = GeminiFrameParser.extractEnvelopes(frameArray)
                        for (env in envelopes) {
                            currentCoroutineContext().ensureActive()
                            when (env) {
                                is ParsedEnvelope.WrbFrame -> {
                                    wrbCount++
                                    val chunk = GeminiFrameParser.parseStreamPayload(env.payloadJson)
                                    if (chunk != null) {
                                        chunkCount++
                                        val tokenCid = chunk.cid ?: cid
                                        val tokenVal = chunk.contextToken
                                        if (!tokenCid.isNullOrBlank() && !tokenVal.isNullOrBlank()) {
                                            contextTokens[tokenCid] = tokenVal
                                        }
                                        if (chunk.isAsyncTaskRunning) {
                                            lastAsyncRunning = true
                                        }
                                        if (!chunk.cid.isNullOrBlank()) {
                                            lastCid = chunk.cid
                                        }
                                        if (!chunk.rid.isNullOrBlank()) {
                                            lastRid = chunk.rid
                                        }
                                        if (!chunk.rcid.isNullOrBlank()) {
                                            lastRcid = chunk.rcid
                                        }
                                        if (!chunk.controlToken.isNullOrBlank()) {
                                            lastControlToken = chunk.controlToken
                                        }
                                        if (chunk.text.isNotBlank()) {
                                            lastText = chunk.text
                                        }
                                        if (chunk.text.isNotBlank() || chunk.generatedImages.isNotEmpty() || chunk.canvasArtifact != null) {
                                            emittedAnyContent = true
                                        }
                                        lastEmittedChunk = chunk
                                        if (chunk.isComplete) {
                                            emittedComplete = true
                                        }
                                        emit(chunk)
                                    }
                                }
                                is ParsedEnvelope.ErrorFrame -> {
                                    NetworkDebugLog.log(
                                        tag = "StreamGenerate",
                                        method = "POST",
                                        url = finalUrl,
                                        statusCode = response.code,
                                        requestSummary = "model=${activeModel.id}, cid=${cid ?: "new"}",
                                        responseSnippet = rawPreview.toString().take(512),
                                        error = "${env.message} (code=${env.code})"
                                    )
                                    if (env.code == 401 || env.code == 403 || env.code == 16) {
                                        _isSessionReady.value = false
                                        throw GeminiAuthException(env.message)
                                    }
                                    if (env.code == 1061 && featureMode == 40) {
                                        throw GeminiApiException(
                                            "Режим задач недоступен для этого аккаунта Google (код 1061)",
                                            1061
                                        )
                                    }
                                    throw GeminiApiException(env.message, env.code)
                                }
                                ParsedEnvelope.EndOfStream -> {
                                    return@readFramesSuspending false
                                }
                            }
                        }
                        true
                    }
                }

                NetworkDebugLog.log(
                    tag = "StreamGenerate:Done",
                    method = "POST",
                    url = finalUrl,
                    statusCode = response.code,
                    requestSummary = "frames=$frameCount, wrb=$wrbCount, chunks=$chunkCount, textLen=${lastEmittedChunk?.text?.length ?: 0}",
                    responseSnippet = rawPreview.toString().take(800)
                )

                val pollCid = lastCid
                val isVideoMode = isVideoFeature
                if (!isGuest && (isTaskMode || isVideoMode || isMusicFeature || lastAsyncRunning) && !emittedComplete && !pollCid.isNullOrBlank()) {
                    var lastPolledSignature = ""
                    for (attempt in 1..120) {
                        currentCoroutineContext().ensureActive()
                        delay(if (isVideoMode) 5000L else if (isTaskMode) 1800L else 3000L)
                        val history = loadChatMessages(pollCid).getOrNull().orEmpty()
                        val latestAssistant = history.lastOrNull { !it.isUser } ?: continue
                        val done = !latestAssistant.isStreaming || latestAssistant.generatedVideos.isNotEmpty()
                        val stepsSig = latestAssistant.taskSteps.joinToString(";") { s ->
                            "${s.title}|${s.status}|${s.isRunning}|${s.subagentId.orEmpty()}|${s.details?.length ?: 0}"
                        }
                        val signature = "${latestAssistant.text.length}|${latestAssistant.thoughts?.length ?: 0}|$stepsSig|${latestAssistant.generatedVideos.size}|${latestAssistant.taskStatus.orEmpty()}|${latestAssistant.browserUrl.orEmpty()}|$done"
                        if (signature != lastPolledSignature) {
                            lastPolledSignature = signature
                            val polledChunk = StreamChunk(
                                text = latestAssistant.text,
                                thoughts = latestAssistant.thoughts,
                                cid = pollCid,
                                rid = latestAssistant.turnRid ?: lastRid,
                                rcid = latestAssistant.rcid ?: lastRcid,
                                controlToken = lastControlToken,
                                isAsyncTaskRunning = !done,
                                generatedImages = latestAssistant.generatedImages,
                                generatedVideos = latestAssistant.generatedVideos,
                                canvasArtifact = latestAssistant.canvasArtifact,
                                taskStatus = latestAssistant.taskStatus ?: when {
                                    !done && isVideoMode -> "Генерация видео (Veo)..."
                                    !done && isTaskMode -> "Выполнение задачи..."
                                    else -> null
                                },
                                taskSteps = latestAssistant.taskSteps,
                                browserUrl = latestAssistant.browserUrl,
                                isComplete = done
                            )
                            if (latestAssistant.text.isNotBlank()) {
                                lastText = latestAssistant.text
                            }
                            lastEmittedChunk = polledChunk
                            if (latestAssistant.text.isNotBlank() ||
                                latestAssistant.generatedImages.isNotEmpty() ||
                                latestAssistant.generatedVideos.isNotEmpty() ||
                                latestAssistant.canvasArtifact != null ||
                                latestAssistant.taskSteps.isNotEmpty() ||
                                !latestAssistant.thoughts.isNullOrBlank()
                            ) {
                                emittedAnyContent = true
                            }
                            emit(polledChunk)
                            if (done) {
                                emittedComplete = true
                                break
                            }
                        } else if (done) {
                            emittedComplete = true
                            break
                        }
                    }
                }

                if (!emittedAnyContent) {
                    throw GeminiApiException(
                        "Сервер вернул пустой ответ (фреймов: $frameCount, wrb: $wrbCount). Подробности в Сетевом логе."
                    )
                }

                val finalChunk = lastEmittedChunk
                if (finalChunk != null && !emittedComplete) {
                    emit(finalChunk.copy(isComplete = true))
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ioe: IOException) {
            currentCoroutineContext().ensureActive()
            throw ioe
        } finally {
            completionHandle?.dispose()
            call.cancel()
        }
    }.flowOn(Dispatchers.IO)

    fun resetSession() {
        snlm0e = null
        bl = null
        fSid = null
        hl = DEFAULT_HL
        pushId = DEFAULT_PUSH_ID
        clientPctx = null
        thykhd = ""
        taskModeOnboarded = false
        clientUuid = generateClientUuid()
        lastCookieRotationMs.set(0L)
        contextTokens.clear()
        cookieJar.clear()
        _accountEmail.value = null
        _accountAvatarUrl.value = null
        _isSessionReady.value = false
        _isGuestSession.value = false
        _hasProSubscription.value = false
        _supportsPersonalIntelligence.value = false
        modelsDiscovered = false
        _availableModels.value = DEFAULT_FALLBACK_MODELS
    }

    private suspend fun ensureSessionReady() {
        if (!_isSessionReady.value || (!_isGuestSession.value && snlm0e.isNullOrBlank())) {
            initSession(allowGuest = true).getOrThrow()
        }
    }

    private suspend fun ensureTaskModeOnboarding() {
        if (taskModeOnboarded) return
        runCatching {
            val prefPayload = executeBatchRpc(RPC_READ_PREFS, "[null,[222]]")
            if (isTaskModePrefEnabled(prefPayload)) {
                taskModeOnboarded = true
                return
            }

            val writePrefPayload = json.encodeToString(
                buildJsonArray {
                    add(
                        buildJsonArray {
                            repeat(221) { add(JsonNull) }
                            add(JsonPrimitive(1))
                        }
                    )
                    add(JsonNull)
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(222))
                        }
                    )
                }
            )
            executeBatchRpc(RPC_WRITE_PREFS, writePrefPayload)

            val effectiveHl = hl.ifBlank { "ru" }
            val onboardingPayload = json.encodeToString(
                buildJsonArray {
                    add(JsonPrimitive(0))
                    add(JsonPrimitive(effectiveHl))
                    add(JsonPrimitive(thykhd))
                    repeat(10) { add(JsonNull) }
                    add(JsonPrimitive(12))
                    add(JsonNull)
                    add(JsonNull)
                    add(JsonPrimitive(2))
                }
            )
            executeBatchRpc(RPC_TASK_ONBOARDING, onboardingPayload)
            taskModeOnboarded = true
        }.onFailure { err ->
            NetworkDebugLog.log(
                tag = "TaskModeOnboarding",
                method = "POST",
                url = BATCH_EXECUTE_URL,
                statusCode = null,
                requestSummary = "ESY5D/UVb0T/L5adhe",
                error = err.message ?: err::class.java.simpleName
            )
        }
    }

    private fun isTaskModePrefEnabled(element: JsonElement): Boolean {
        val root = element as? JsonArray ?: return false
        val prefsArray = root.arrAt(0)
        if (prefsArray != null) {
            val slot222 = prefsArray.getOrNull(221) as? JsonPrimitive
            if (slot222 != null && !slot222.isString) {
                if (slot222.intOrNull == 1 || slot222.contentOrNull == "true") return true
            }
            if (prefsArray.size >= 2 && prefsArray.intAt(0) == 222 && prefsArray.flagAt(1) == true) {
                return true
            }
            if (prefsArray.size == 1 && prefsArray.flagAt(0) == true) {
                return true
            }
        }
        val direct222 = root.getOrNull(221) as? JsonPrimitive
        if (direct222 != null && !direct222.isString) {
            if (direct222.intOrNull == 1 || direct222.contentOrNull == "true") return true
        }
        return false
    }

    private data class MyActivitySession(
        val at: String,
        val bl: String?,
        val fSid: String?,
        val thykhd: String?,
        val hl: String
    )

    @Volatile
    private var cachedMyActivitySession: MyActivitySession? = null

    suspend fun fetchSavedInfo(): Result<List<SavedInfoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureSessionReady()
            val items = mutableListOf<SavedInfoItem>()
            val seenIds = linkedSetOf<String>()
            var pageToken: String? = null
            var pages = 0

            while (pages < 10) {
                pages++
                val payload = json.encodeToString(
                    buildJsonArray {
                        add(JsonPrimitive(100))
                        if (!pageToken.isNullOrBlank()) {
                            add(JsonPrimitive(pageToken))
                        }
                    }
                )
                val root = executeBatchRpc(RPC_LIST_MEMORIES, payload, sourcePath = "/saved-info")
                val arr = root as? JsonArray ?: break
                val rawItems = arr.getOrNull(0) as? JsonArray
                if (rawItems != null) {
                    for (entry in rawItems) {
                        val mem = entry as? JsonArray ?: continue
                        val id = (mem.getOrNull(0) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                        val text = (mem.getOrNull(1) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                        if (id.isNotEmpty() && text.isNotEmpty() && seenIds.add(id)) {
                            val createdSec = ((mem.getOrNull(2) as? JsonArray)?.getOrNull(0) as? JsonPrimitive)
                                ?.longOrNull
                            items.add(
                                SavedInfoItem(
                                    id = id,
                                    text = text,
                                    isEnabled = true,
                                    createdAtSeconds = createdSec
                                )
                            )
                        }
                    }
                }
                val nextToken = (arr.getOrNull(1) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                if (nextToken == null || nextToken == pageToken) break
                pageToken = nextToken
            }
            items
        }
    }

    suspend fun addSavedInfo(text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = text.trim()
            require(clean.isNotEmpty()) { "Текст инструкции не может быть пустым" }
            val payload = json.encodeToString(
                buildJsonArray {
                    add(
                        buildJsonArray {
                            add(JsonNull)
                            add(JsonPrimitive(clean))
                        }
                    )
                }
            )
            val resp = executeBatchRpc(RPC_CREATE_MEMORY, payload, sourcePath = "/saved-info")
            val arr = resp as? JsonArray
            val errNode = arr?.getOrNull(4)
            if (errNode != null && errNode !is JsonNull) {
                throw GeminiApiException("Сервер отклонил добавление инструкции")
            }
            Unit
        }
    }

    suspend fun updateSavedInfo(id: String, newText: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanId = id.trim()
            val cleanText = newText.trim()
            require(cleanId.isNotEmpty()) { "Некорректный идентификатор инструкции" }
            require(cleanText.isNotEmpty()) { "Текст инструкции не может быть пустым" }
            val payload = json.encodeToString(
                buildJsonArray {
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(cleanId))
                            add(JsonPrimitive(cleanText))
                        }
                    )
                    add(
                        buildJsonArray {
                            add(
                                buildJsonArray {
                                    add(JsonPrimitive("text"))
                                }
                            )
                        }
                    )
                }
            )
            val resp = executeBatchRpc(RPC_UPDATE_MEMORY, payload, sourcePath = "/saved-info")
            val arr = resp as? JsonArray
            val errNode = arr?.getOrNull(4)
            if (errNode != null && errNode !is JsonNull) {
                throw GeminiApiException("Сервер отклонил обновление инструкции")
            }
            Unit
        }
    }

    suspend fun deleteSavedInfo(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanId = id.trim()
            require(cleanId.isNotEmpty()) { "Некорректный идентификатор инструкции" }
            val payload = json.encodeToString(buildJsonArray { add(JsonPrimitive(cleanId)) })
            executeBatchRpc(RPC_DELETE_MEMORY, payload, sourcePath = "/saved-info")
            Unit
        }
    }

    suspend fun deleteAllSavedInfo(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            executeBatchRpc(RPC_DELETE_ALL_MEMORIES, "[]", sourcePath = "/saved-info")
            Unit
        }
    }

    suspend fun fetchSavedInfoEnabled(): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = executeBatchRpc(RPC_READ_PREFS, "[null,[77,78]]", sourcePath = "/saved-info")
            val prefs = (resp as? JsonArray)?.getOrNull(0) as? JsonArray
            (prefs?.getOrNull(77) as? JsonPrimitive)?.booleanOrNull ?: true
        }
    }

    suspend fun setSavedInfoEnabled(enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val prefsPayload = buildJsonArray {
                add(
                    buildJsonArray {
                        repeat(76) { add(JsonNull) }
                        if (enabled) {
                            add(JsonPrimitive(true)) // field 77 (index 76)
                            add(JsonPrimitive(true)) // field 78 (index 77)
                        } else {
                            add(JsonNull)             // field 77 (index 76)
                            add(JsonPrimitive(false)) // field 78 (index 77)
                        }
                    }
                )
                add(JsonNull)
                add(
                    buildJsonArray {
                        if (enabled) {
                            add(JsonPrimitive(77))
                            add(JsonPrimitive(78))
                        } else {
                            add(JsonPrimitive(78))
                        }
                    }
                )
            }
            val resp = executeBatchRpc(
                RPC_WRITE_PREFS,
                json.encodeToString(prefsPayload),
                sourcePath = "/saved-info"
            )
            val status = ((resp as? JsonArray)?.getOrNull(0) as? JsonPrimitive)?.intOrNull
            if (status == 2) {
                throw GeminiApiException("Не удалось изменить настройку памяти. Проверьте, что включена история действий.")
            }
            Unit
        }
    }

    private fun buildMyActivityClient(): OkHttpClient {
        val cm = runCatching { CookieManager.getInstance() }.getOrNull()
        val ephemeral = java.util.concurrent.ConcurrentHashMap<String, Cookie>()
        val activityJar = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                cookieJar.saveFromResponse(url, cookies)
                cookies.forEach { c ->
                    ephemeral["${c.domain}|${c.name}"] = c
                }
            }
            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                val merged = LinkedHashMap<String, Cookie>()
                cookieJar.loadForRequest(url).forEach { merged[it.name] = it }
                for (hostUrl in listOf(url.toString(), "https://myactivity.google.com/", "https://google.com/")) {
                    val raw = runCatching { cm?.getCookie(hostUrl) }.getOrNull().orEmpty()
                    if (raw.isNotBlank()) {
                        for (part in raw.split(";")) {
                            val eq = part.indexOf('=')
                            if (eq > 0) {
                                val n = part.substring(0, eq).trim()
                                val v = part.substring(eq + 1).trim()
                                if (n.isNotEmpty() && v.isNotEmpty() && !merged.containsKey(n)) {
                                    runCatching {
                                        Cookie.Builder().name(n).value(v).domain(url.host).path("/").secure().build()
                                    }.getOrNull()?.let { merged[n] = it }
                                }
                            }
                        }
                    }
                }
                ephemeral.values.filter { it.matches(url) }.forEach { merged[it.name] = it }
                return merged.values.toList()
            }
        }
        return httpClient.newBuilder()
            .cookieJar(activityJar)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private fun extractAfInitDataByKey(html: String, key: String): JsonElement? {
        val keyPattern = Regex("""AF_initDataCallback\(\{\s*key:\s*['"]${Regex.escape(key)}['"]""")
        val match = keyPattern.find(html) ?: return null
        val dataMarkerIdx = html.indexOf("data:", match.range.last)
        if (dataMarkerIdx < 0) return null
        var pos = dataMarkerIdx + 5
        while (pos < html.length && html[pos].isWhitespace()) pos++
        if (pos >= html.length || (html[pos] != '[' && html[pos] != '{')) return null
        val openChar = html[pos]
        val closeChar = if (openChar == '[') ']' else '}'
        var depth = 0
        var inString = false
        var escaped = false
        val start = pos
        while (pos < html.length) {
            val ch = html[pos]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    openChar -> depth++
                    closeChar -> {
                        depth--
                        if (depth == 0) {
                            val rawJson = html.substring(start, pos + 1)
                            return runCatching { json.parseToJsonElement(rawJson) }.getOrNull()
                        }
                    }
                }
            }
            pos++
        }
        return null
    }

    private fun cleanActivityHtml(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</p\\s*>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{2,}"), "\n")
            .trim()
    }

    private fun formatActivityTimestamp(timestampMicros: Long?): String {
        if (timestampMicros == null || timestampMicros <= 0L) return ""
        val millis = timestampMicros / 1000L
        val calNow = java.util.Calendar.getInstance()
        val calItem = java.util.Calendar.getInstance().apply { timeInMillis = millis }
        val sameYear = calNow.get(java.util.Calendar.YEAR) == calItem.get(java.util.Calendar.YEAR)
        val sameDay = sameYear && calNow.get(java.util.Calendar.DAY_OF_YEAR) == calItem.get(java.util.Calendar.DAY_OF_YEAR)
        val yesterday = sameYear && calNow.get(java.util.Calendar.DAY_OF_YEAR) - 1 == calItem.get(java.util.Calendar.DAY_OF_YEAR)
        val localeRu = java.util.Locale("ru")
        val timeFmt = java.text.SimpleDateFormat("HH:mm", localeRu)
        return when {
            sameDay -> "Сегодня, ${timeFmt.format(java.util.Date(millis))}"
            yesterday -> "Вчера, ${timeFmt.format(java.util.Date(millis))}"
            sameYear -> java.text.SimpleDateFormat("d MMM, HH:mm", localeRu).format(java.util.Date(millis))
            else -> java.text.SimpleDateFormat("d MMM yyyy, HH:mm", localeRu).format(java.util.Date(millis))
        }
    }

    private fun parseMyActivityItems(itemsArray: JsonArray?): List<GeminiActivityItem> {
        if (itemsArray == null) return emptyList()
        val out = mutableListOf<GeminiActivityItem>()
        val seen = linkedSetOf<String>()
        for (entry in itemsArray) {
            val arr = entry as? JsonArray ?: continue
            val deleteToken = (arr.getOrNull(5) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val timestampMicros = (arr.getOrNull(4) as? JsonPrimitive)?.longOrNull
            val promptBlock = arr.getOrNull(9) as? JsonArray
            val rawPrompt = (promptBlock?.getOrNull(0) as? JsonPrimitive)?.contentOrNull
            val rawAction = (promptBlock?.getOrNull(2) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val title = cleanActivityHtml(rawPrompt)
            if (title.isBlank()) continue
            val itemId = deleteToken.ifBlank { "act_${timestampMicros ?: title.hashCode()}" }
            if (!seen.add(itemId)) continue

            val chatUrl = ((arr.getOrNull(25) as? JsonArray)?.getOrNull(0) as? JsonArray)
                ?.getOrNull(0)?.let { (it as? JsonPrimitive)?.contentOrNull }
                ?.takeIf { it.startsWith("http") }

            val responseHtml = ((((arr.getOrNull(34) as? JsonArray)
                ?.getOrNull(0) as? JsonArray)
                ?.getOrNull(0) as? JsonArray)
                ?.getOrNull(1) as? JsonPrimitive)?.contentOrNull
            val responseSnippet = cleanActivityHtml(responseHtml).take(220)

            val subtitle = when {
                rawAction.equals("Prompted", ignoreCase = true) -> "Запрос"
                rawAction.isNotBlank() -> rawAction
                else -> "Приложения Gemini"
            }

            out.add(
                GeminiActivityItem(
                    id = itemId,
                    title = title,
                    subtitle = subtitle,
                    timeLabel = formatActivityTimestamp(timestampMicros),
                    responseSnippet = responseSnippet,
                    chatUrl = chatUrl,
                    timestampMicros = timestampMicros
                )
            )
        }
        return out
    }

    private fun fetchMyActivityHtmlAndSession(client: OkHttpClient): Pair<String, MyActivitySession?> {
        val req = Request.Builder()
            .url("https://myactivity.google.com/product/gemini?pli=1&hl=ru")
            .get()
            .header("User-Agent", CHROME_ANDROID_UA)
            .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
            .header("Referer", "https://myactivity.google.com/")
            .build()
        client.newCall(req).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            val html = resp.body?.string().orEmpty()
            if (finalUrl.contains("accounts.google.com/ServiceLogin", ignoreCase = true) ||
                finalUrl.contains("accounts.google.com/v3/signin", ignoreCase = true)
            ) {
                return Pair("", null)
            }
            val at = extractRegexGroup(REGEX_SNLM0E, html)
            val blAct = extractRegexGroup(REGEX_CFB2H, html)
            val fSidAct = extractRegexGroup(REGEX_FDRFJE, html)
            val thykhdAct = extractRegexGroup(REGEX_THYKHD, html)
            val session = if (!at.isNullOrBlank()) {
                MyActivitySession(
                    at = at,
                    bl = blAct,
                    fSid = fSidAct,
                    thykhd = thykhdAct,
                    hl = "ru"
                ).also { cachedMyActivitySession = it }
            } else {
                null
            }
            return Pair(html, session)
        }
    }

    private fun executeMyActivityBatchRpc(
        client: OkHttpClient,
        rpcId: String,
        payloadJson: String,
        forceRefreshSession: Boolean = false
    ): JsonElement {
        val session = if (!forceRefreshSession) {
            cachedMyActivitySession
        } else {
            null
        } ?: fetchMyActivityHtmlAndSession(client).second
            ?: throw GeminiAuthException("Требуется повторная авторизация для работы с историей действий")

        val urlBuilder = "https://myactivity.google.com/_/FootprintsMyactivityUi/data/batchexecute".toHttpUrl().newBuilder()
            .addQueryParameter("rpcids", rpcId)
            .addQueryParameter("source-path", "/product/gemini")
            .addQueryParameter("hl", session.hl)
            .addQueryParameter("soc-app", "1")
            .addQueryParameter("soc-platform", "1")
            .addQueryParameter("_reqid", nextReqId().toString())
            .addQueryParameter("rt", "c")
        session.bl?.takeIf { it.isNotBlank() }?.let { urlBuilder.addQueryParameter("bl", it) }
        session.fSid?.takeIf { it.isNotBlank() }?.let { urlBuilder.addQueryParameter("f.sid", it) }

        val fReq = json.encodeToString(
            buildJsonArray {
                add(buildJsonArray {
                    add(buildJsonArray {
                        add(JsonPrimitive(rpcId))
                        add(JsonPrimitive(payloadJson))
                        add(JsonNull)
                        add(JsonPrimitive("generic"))
                    })
                })
            }
        )
        val form = FormBody.Builder()
            .add("f.req", fReq)
            .add("at", session.at)
            .build()
        val postReq = Request.Builder()
            .url(urlBuilder.build().toString())
            .post(form)
            .header("Content-Type", CONTENT_TYPE_FORM)
            .header("Origin", "https://myactivity.google.com")
            .header("Referer", "https://myactivity.google.com/product/gemini?pli=1")
            .header("User-Agent", CHROME_ANDROID_UA)
            .header("X-Same-Domain", "1")
            .build()

        client.newCall(postReq).execute().use { resp ->
            val rawBody = resp.body?.string().orEmpty()
            if (resp.code == 401 || resp.code == 403) {
                cachedMyActivitySession = null
                throw GeminiAuthException("Требуется повторная авторизация (HTTP ${resp.code})")
            }
            if (!resp.isSuccessful) {
                throw GeminiApiException("Ошибка Google Активности (HTTP ${resp.code})", resp.code)
            }
            val envelopes = GeminiFrameParser.parseAllEnvelopes(rawBody)
            for (env in envelopes) {
                if (env is ParsedEnvelope.ErrorFrame) {
                    if (env.code == 401 || env.code == 403 || env.code == 16) {
                        cachedMyActivitySession = null
                        throw GeminiAuthException(env.message ?: "Требуется повторная авторизация")
                    }
                    throw GeminiApiException(env.message ?: "Ошибка Google Активности (код ${env.code})", env.code)
                }
            }
            val wrb = envelopes.filterIsInstance<ParsedEnvelope.WrbFrame>()
                .firstOrNull { it.rpcId == rpcId }
                ?: envelopes.filterIsInstance<ParsedEnvelope.WrbFrame>().firstOrNull()
            val payload = wrb?.payloadJson
            return if (payload.isNullOrBlank()) {
                JsonNull
            } else {
                runCatching { json.parseToJsonElement(payload) }.getOrDefault(JsonNull)
            }
        }
    }

    suspend fun fetchGeminiActivity(): Result<GeminiActivitySummary> = withContext(Dispatchers.IO) {
        runCatching {
            val client = buildMyActivityClient()
            val (html, session) = fetchMyActivityHtmlAndSession(client)
            if (html.isBlank()) {
                return@runCatching GeminiActivitySummary(requiresWebAuth = true)
            }

            // ds:1 -> [[[57, 1]]] (57 = Gemini Apps Activity; 1 = ON, 0 = OFF)
            val ds1 = extractAfInitDataByKey(html, "ds:1") as? JsonArray
            var trackingStatusInt: Int? = null
            val ds1List = ds1?.getOrNull(0) as? JsonArray
            if (ds1List != null) {
                for (entry in ds1List) {
                    val pair = entry as? JsonArray ?: continue
                    if ((pair.getOrNull(0) as? JsonPrimitive)?.intOrNull == 57) {
                        trackingStatusInt = (pair.getOrNull(1) as? JsonPrimitive)?.intOrNull
                        break
                    }
                }
            }

            // ds:5 -> [[[57, 1, null..null, "On since ..."], ...]]
            val ds5 = extractAfInitDataByKey(html, "ds:5") as? JsonArray
            var sinceLabel = ""
            val ds5List = ds5?.getOrNull(0) as? JsonArray
            if (ds5List != null) {
                for (entry in ds5List) {
                    val row = entry as? JsonArray ?: continue
                    if ((row.getOrNull(0) as? JsonPrimitive)?.intOrNull == 57) {
                        if (trackingStatusInt == null) {
                            trackingStatusInt = (row.getOrNull(1) as? JsonPrimitive)?.intOrNull
                        }
                        sinceLabel = (row.getOrNull(7) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                        break
                    }
                }
            }

            // ds:2 -> [null, null, null, 57, retentionEnum, ...] (2 = 18 months)
            val ds2 = extractAfInitDataByKey(html, "ds:2") as? JsonArray
            val retentionEnum = (ds2?.getOrNull(4) as? JsonPrimitive)?.intOrNull
            val autoDelete = when {
                html.contains("3 мес", ignoreCase = true) || html.contains("3 months", ignoreCase = true) -> "Автоудаление: 3 мес."
                html.contains("18 мес", ignoreCase = true) || html.contains("18 months", ignoreCase = true) || retentionEnum == 2 -> "Автоудаление: 18 мес."
                html.contains("36 мес", ignoreCase = true) || html.contains("36 months", ignoreCase = true) -> "Автоудаление: 36 мес."
                else -> ""
            }

            // ds:4 -> [items[100], nextPageToken]
            val ds4 = extractAfInitDataByKey(html, "ds:4") as? JsonArray
            val items = parseMyActivityItems(ds4?.getOrNull(0) as? JsonArray)
            val nextPageToken = (ds4?.getOrNull(1) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

            val isTrackingEnabled = when (trackingStatusInt) {
                1 -> true
                0 -> false
                else -> !html.contains("Параметр выключен", ignoreCase = true) &&
                    !html.contains("Turned off", ignoreCase = true)
            }

            GeminiActivitySummary(
                isTrackingEnabled = isTrackingEnabled,
                autoDeleteLabel = autoDelete,
                sinceLabel = sinceLabel,
                items = items,
                nextPageToken = nextPageToken,
                requiresWebAuth = session == null && items.isEmpty()
            )
        }
    }

    suspend fun fetchMoreGeminiActivity(pageToken: String): Result<Pair<List<GeminiActivityItem>, String?>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val client = buildMyActivityClient()
                val payload = json.encodeToString(
                    buildJsonArray {
                        add(
                            buildJsonArray {
                                repeat(7) { add(JsonNull) }
                                add(buildJsonArray { add(JsonPrimitive("bard")) })
                            }
                        )
                        add(JsonPrimitive(pageToken))
                        add(JsonPrimitive(100))
                    }
                )
                val root = executeMyActivityBatchRpc(client, RPC_MYACTIVITY_LIST, payload) as? JsonArray
                val items = parseMyActivityItems(root?.getOrNull(0) as? JsonArray)
                val nextToken = (root?.getOrNull(1) as? JsonPrimitive)?.contentOrNull
                    ?.takeIf { it.isNotBlank() && it != pageToken }
                Pair(items, nextToken)
            }
        }

    suspend fun deleteGeminiActivityItem(deleteToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = deleteToken.trim()
            require(clean.isNotEmpty() && !clean.startsWith("act_")) {
                "Эту запись нельзя удалить без токена Google Активности"
            }
            val client = buildMyActivityClient()
            val payload = json.encodeToString(
                buildJsonArray {
                    add(
                        buildJsonArray {
                            repeat(7) { add(JsonNull) }
                            add(buildJsonArray { add(JsonPrimitive("bard")) })
                        }
                    )
                    add(buildJsonArray { add(JsonPrimitive(clean)) })
                }
            )
            executeMyActivityBatchRpc(client, RPC_MYACTIVITY_DELETE, payload)
            Unit
        }
    }

    suspend fun deleteAllGeminiActivity(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val client = buildMyActivityClient()
            val nowSec = (System.currentTimeMillis() / 1000L).toString()
            var continuationToken: String? = null
            var step = 0
            while (step < 15) {
                step++
                val payload = json.encodeToString(
                    buildJsonArray {
                        add(
                            buildJsonArray {
                                repeat(7) { add(JsonNull) }
                                add(buildJsonArray { add(JsonPrimitive("bard")) })
                            }
                        )
                        add(JsonNull)
                        add(
                            buildJsonArray {
                                add(
                                    buildJsonArray {
                                        add(buildJsonArray { add(JsonPrimitive("0")); add(JsonPrimitive(0)) })
                                        add(buildJsonArray { add(JsonPrimitive(nowSec)); add(JsonPrimitive(0)) })
                                    }
                                )
                            }
                        )
                        if (!continuationToken.isNullOrBlank()) {
                            add(JsonPrimitive(continuationToken))
                        }
                    }
                )
                val resp = executeMyActivityBatchRpc(client, RPC_MYACTIVITY_DELETE, payload) as? JsonArray
                val nextCont = (resp?.getOrNull(3) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                if (nextCont == null || nextCont == continuationToken) break
                continuationToken = nextCont
            }
            Unit
        }
    }

    suspend fun setGeminiActivityEnabled(enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val client = buildMyActivityClient()
            val session = cachedMyActivitySession
                ?: fetchMyActivityHtmlAndSession(client).second
                ?: throw GeminiAuthException("Требуется повторная авторизация для изменения настроек активности")
            val activeSession = if (session.thykhd.isNullOrBlank()) {
                fetchMyActivityHtmlAndSession(client).second ?: session
            } else {
                session
            }
            val thykhdToken = activeSession.thykhd
                ?: throw GeminiAuthException("Не удалось получить токен подтверждения (thykhd). Обновите страницу активности.")

            val payload = json.encodeToString(
                buildJsonArray {
                    add(JsonPrimitive(57))
                    add(JsonPrimitive(enabled))
                    add(JsonPrimitive(activeSession.hl))
                    add(JsonPrimitive(activeSession.bl.orEmpty()))
                    add(JsonNull)
                    add(JsonNull)
                    add(JsonNull)
                    add(JsonPrimitive(thykhdToken))
                }
            )
            executeMyActivityBatchRpc(client, RPC_MYACTIVITY_TOGGLE, payload)
            Unit
        }
    }

    private suspend fun executeBatchRpc(
        rpcId: String,
        payloadJson: String,
        sourcePath: String = "/app",
        hlOverride: String? = null
    ): JsonElement {
        ensureSessionReady()
        val isGuest = _isGuestSession.value || snlm0e.isNullOrBlank()
        val activeAt = snlm0e
        if (!isGuest && activeAt.isNullOrBlank()) {
            throw GeminiAuthException("Токен сессии отсутствует. Выполните вход заново.")
        }

        val url = buildBatchExecuteUrl(rpcId, sourcePath = sourcePath, hlOverride = hlOverride)
        val fReq = json.encodeToString(
            buildJsonArray {
                add(
                    buildJsonArray {
                        add(
                            buildJsonArray {
                                add(JsonPrimitive(rpcId))
                                add(JsonPrimitive(payloadJson))
                                add(JsonNull)
                                add(JsonPrimitive("generic"))
                            }
                        )
                    }
                )
            }
        )

        val formBuilder = FormBody.Builder()
            .add("f.req", fReq)
        if (!activeAt.isNullOrBlank()) {
            formBuilder.add("at", activeAt)
        }
        val formBody = formBuilder.build()

        val request = Request.Builder()
            .url(url)
            .post(formBody)
            .header("Content-Type", CONTENT_TYPE_FORM)
            .header("Origin", GEMINI_ORIGIN)
            .header("Referer", GEMINI_REFERER)
            .header("User-Agent", CHROME_ANDROID_UA)
            .header("X-Same-Domain", "1")
            .header("x-goog-ext-525001261-jspb", buildBaseExtHeader())
            .header("x-goog-ext-73010989-jspb", "[0]")
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()

            if (response.code == 401 || response.code == 403) {
                _isSessionReady.value = false
                NetworkDebugLog.log(
                    tag = "BatchExecute:$rpcId",
                    method = "POST",
                    url = url,
                    statusCode = response.code,
                    requestSummary = payloadJson.take(256),
                    responseSnippet = body.take(512),
                    error = "HTTP ${response.code}"
                )
                throw GeminiAuthException("Сессия истекла (HTTP ${response.code}). Выполните вход заново.")
            }

            if (!response.isSuccessful) {
                NetworkDebugLog.log(
                    tag = "BatchExecute:$rpcId",
                    method = "POST",
                    url = url,
                    statusCode = response.code,
                    requestSummary = payloadJson.take(256),
                    responseSnippet = body.take(512),
                    error = "HTTP ${response.code}"
                )
                throw GeminiApiException("Ошибка RPC $rpcId (HTTP ${response.code})", response.code)
            }

            val envelopes = GeminiFrameParser.parseAllEnvelopes(body)
            val errorEnv = envelopes.filterIsInstance<ParsedEnvelope.ErrorFrame>().firstOrNull()
            if (errorEnv != null) {
                NetworkDebugLog.log(
                    tag = "BatchExecute:$rpcId",
                    method = "POST",
                    url = url,
                    statusCode = response.code,
                    requestSummary = payloadJson.take(256),
                    responseSnippet = body.take(512),
                    error = "${errorEnv.message} (code=${errorEnv.code})"
                )
                if (errorEnv.code == 401 || errorEnv.code == 403 || errorEnv.code == 16) {
                    _isSessionReady.value = false
                    throw GeminiAuthException(errorEnv.message)
                }
                throw GeminiApiException(errorEnv.message, errorEnv.code)
            }

            val wrb = envelopes.filterIsInstance<ParsedEnvelope.WrbFrame>()
                .firstOrNull { it.rpcId == rpcId }
                ?: envelopes.filterIsInstance<ParsedEnvelope.WrbFrame>().firstOrNull()

            NetworkDebugLog.log(
                tag = "BatchExecute:$rpcId",
                method = "POST",
                url = url,
                statusCode = response.code,
                requestSummary = payloadJson.take(256),
                responseSnippet = wrb?.payloadJson?.take(512) ?: body.take(512)
            )

            if (wrb == null) {
                return JsonNull
            }

            return runCatching {
                json.parseToJsonElement(wrb.payloadJson)
            }.getOrDefault(JsonNull)
        }
    }

    private fun parseChatSummaries(
        element: JsonElement,
        defaultPinned: Boolean
    ): List<RemoteChatSummary> {
        val root = element as? JsonArray ?: return emptyList()
        val entries = root.arrAt(2) ?: return emptyList()
        val result = mutableListOf<RemoteChatSummary>()

        for (entryEl in entries) {
            val entry = entryEl as? JsonArray ?: continue
            val cid = entry.strAt(0)?.takeIf { it.isNotBlank() } ?: continue
            val title = cleanServerChatTitle(entry.strAt(1))
            val isPinned = entry.flagAt(2) ?: defaultPinned
            val updatedAtMs = entry.timestampMsAt(5) ?: System.currentTimeMillis()
            val hasUnreadUpdate = entry.arrAt(6) != null
            val isTaskMode = entry.flagAt(19) == true
            result.add(
                RemoteChatSummary(
                    cid = cid,
                    title = title,
                    isPinned = isPinned,
                    isTaskMode = isTaskMode,
                    hasUnreadUpdate = hasUnreadUpdate,
                    updatedAtMs = updatedAtMs
                )
            )
        }
        return result
    }

    private fun cleanServerChatTitle(raw: String?): String {
        val base = raw?.trim().orEmpty()
        if (base.isBlank()) return "Новый чат"
        if (!base.contains("<<<NIMBUS_SHIZUKU>>>", ignoreCase = true)) return base
        val stripped = base
            .replace(Regex("""<<<NIMBUS_SHIZUKU>>>[\s\S]*?<<<END_NIMBUS_SHIZUKU>>>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<<<NIMBUS_SHIZUKU>>>[\s\S]*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        return stripped.ifBlank { "Команда Shizuku" }
    }

    private fun buildInner81Payload(
        prompt: String,
        cid: String?,
        rid: String?,
        rcid: String?,
        contextToken: String?,
        innerHexUuid: String,
        reqUuidUpper: String,
        model: DiscoveredModel,
        uploadedAttachments: List<Pair<String, String>>,
        isTemporaryChat: Boolean,
        featureMode: Int?,
        selectedToolOptions: Map<Int, Int> = emptyMap(),
        effectiveThinkingLevel: Int?,
        personalIntelligenceEnabled: Boolean?,
        branchParentContext: Triple<String, String, String>? = null,
        branchTurnIndex: Int? = null,
        branchAction: Int? = null,
        previousTurnCount: Int = 0,
        isGuest: Boolean = false
    ): JsonArray {
        val slots = Array<JsonElement>(99) { JsonNull }
        val isTaskMode = !isGuest && featureMode == 40
        val modelMode = if (isGuest) 6 else (model.modelNumber.takeIf { it > 0 } ?: 1)

        val fileData: JsonElement = if (uploadedAttachments.isNotEmpty()) {
            buildJsonArray {
                for ((path, fileName) in uploadedAttachments) {
                    add(
                        buildJsonArray {
                            add(buildJsonArray { add(JsonPrimitive(path)) })
                            add(JsonPrimitive(fileName))
                        }
                    )
                }
            }
        } else {
            JsonNull
        }

        val isVideoMode = !isGuest && featureMode == 11
        val effectiveToolOptionIds: List<Int> = if (isGuest) {
            emptyList()
        } else {
            val fromMap = selectedToolOptions.values.distinct()
            when (featureMode) {
                11 -> fromMap.ifEmpty { listOf(16, 67) }
                14 -> fromMap
                21 -> fromMap.ifEmpty { listOf(42, 26, 68) }
                else -> emptyList()
            }
        }
        val toolProtoJh: JsonArray? = buildToolOptionsJhArray(featureMode, effectiveToolOptionIds)
        slots[0] = buildJsonArray {
            add(JsonPrimitive(prompt))
            add(JsonPrimitive(0))
            add(JsonNull)
            add(fileData)
            add(JsonNull)
            add(JsonNull)
            add(JsonPrimitive(0))
            if (toolProtoJh != null) {
                add(JsonNull)
                add(JsonNull)
                add(
                    buildJsonArray {
                        repeat(6) { add(JsonNull) }
                        add(toolProtoJh)
                    }
                )
            }
        }
        slots[1] = buildJsonArray { add(JsonPrimitive(hl)) }
        if (branchAction != null && branchParentContext != null) {
            slots[2] = buildJsonArray {
                add(JsonPrimitive(branchParentContext.first))
                add(JsonPrimitive(branchParentContext.second))
                add(JsonPrimitive(branchParentContext.third))
                repeat(6) { add(JsonNull) }
                add(JsonPrimitive(""))
            }
        } else if (!cid.isNullOrBlank()) {
            if (!contextToken.isNullOrBlank()) {
                slots[2] = JsonNull
                slots[71] = buildJsonArray {
                    add(JsonPrimitive(cid))
                    repeat(6) { add(JsonNull) }
                    add(JsonPrimitive(if (isTemporaryChat) "" else contextToken))
                }
            } else {
                slots[2] = buildJsonArray {
                    add(JsonPrimitive(cid))
                    add(JsonPrimitive(rid ?: ""))
                    add(JsonPrimitive(rcid ?: ""))
                    repeat(6) { add(JsonNull) }
                    add(JsonPrimitive(""))
                }
            }
        }
        slots[4] = JsonPrimitive(innerHexUuid)
        slots[6] = buildJsonArray { add(JsonPrimitive(0)) }
        slots[7] = JsonPrimitive(1)
        slots[10] = JsonPrimitive(1)
        slots[11] = JsonPrimitive(0)
        slots[17] = buildJsonArray {
            add(buildJsonArray { add(JsonPrimitive((branchTurnIndex ?: previousTurnCount).coerceAtLeast(0))) })
        }
        slots[18] = JsonPrimitive(0)
        slots[27] = JsonPrimitive(1)
        slots[30] = buildJsonArray {
            add(JsonPrimitive(4))
            add(JsonPrimitive(16))
            add(JsonPrimitive(19))
        }
        slots[41] = buildJsonArray { add(JsonPrimitive(1)) }
        val isMusicMode = !isGuest && featureMode == 21
        slots[45] = if (isGuest || isTaskMode || isVideoMode || isMusicMode) JsonNull else if (isTemporaryChat) JsonPrimitive(1) else JsonNull
        slots[49] = if (isGuest) JsonPrimitive(0) else if (isTaskMode) JsonPrimitive(40) else JsonPrimitive(featureMode ?: 0)
        slots[53] = JsonPrimitive(0)
        slots[54] = if (!isGuest && featureMode == 1) {
            buildJsonArray {
                add(buildJsonArray { add(buildJsonArray { add(buildJsonArray { add(buildJsonArray { add(JsonPrimitive(1)) }) }) }) })
            }
        } else {
            JsonNull
        }
        slots[55] = if (isGuest) {
            JsonNull
        } else {
            when (featureMode) {
                11, 14, 21 -> if (effectiveToolOptionIds.isNotEmpty()) {
                    buildJsonArray {
                        add(
                            buildJsonArray {
                                effectiveToolOptionIds.forEach { add(JsonPrimitive(it)) }
                            }
                        )
                    }
                } else {
                    JsonNull
                }
                1 -> buildJsonArray { add(buildJsonArray { add(JsonPrimitive(1)) }) }
                else -> JsonNull
            }
        }
        slots[59] = JsonPrimitive(reqUuidUpper)
        slots[61] = buildJsonArray {}
        slots[67] = if (!isGuest && !isTemporaryChat && personalIntelligenceEnabled != null) {
            JsonPrimitive(if (personalIntelligenceEnabled) 0 else 1)
        } else {
            JsonNull
        }
        slots[68] = JsonPrimitive(1)
        slots[79] = JsonPrimitive(modelMode)
        slots[80] = when {
            isGuest -> JsonNull
            isTaskMode -> JsonPrimitive(1)
            else -> effectiveThinkingLevel?.let { JsonPrimitive(it) } ?: JsonNull
        }
        if (isTaskMode) {
            slots[83] = JsonPrimitive(1)
        }
        slots[98] = JsonPrimitive(1)

        if (branchAction != null && branchParentContext != null) {
            slots[71] = JsonNull
            slots[72] = JsonPrimitive(branchAction)
            if (branchAction == 5) {
                slots[32] = JsonPrimitive(1)
                slots[63] = buildJsonArray {
                    add(JsonPrimitive(1001))
                    add(JsonNull)
                    add(JsonPrimitive(0))
                }
            }
        }

        return JsonArray(slots.toList())
    }

    private fun buildToolOptionsJhArray(featureMode: Int?, optionIds: List<Int>): JsonArray? {
        if (featureMode == null || optionIds.isEmpty()) return null
        return when (featureMode) {
            11 -> {
                val oee = optionIds.firstNotNullOfOrNull { VIDEO_ASPECT_MAP[it] }
                val pee = optionIds.firstNotNullOfOrNull { VIDEO_FORMAT_MAP[it] }
                if (oee == null && pee == null) return null
                buildJsonArray {
                    add(
                        buildJsonArray {
                            add(JsonNull)
                            add(JsonNull)
                            add(JsonNull)
                            add(oee?.let { JsonPrimitive(it) } ?: JsonNull)
                            if (pee != null) add(JsonPrimitive(pee))
                        }
                    )
                }
            }
            14 -> {
                val see = optionIds.firstNotNullOfOrNull { IMAGE_ASPECT_MAP[it] }
                val ree = optionIds.firstNotNullOfOrNull { IMAGE_FORMAT_MAP[it] }
                val uee = optionIds.firstNotNullOfOrNull { IMAGE_RESOLUTION_MAP[it] }
                if (see == null && ree == null && uee == null) return null
                buildJsonArray {
                    add(JsonNull)
                    add(
                        buildJsonArray {
                            add(JsonNull)
                            add(see?.let { JsonPrimitive(it) } ?: JsonNull)
                            add(ree?.let { JsonPrimitive(it) } ?: JsonNull)
                            add(JsonNull)
                            if (uee != null) add(JsonPrimitive(uee))
                        }
                    )
                }
            }
            21 -> {
                val wee = optionIds.firstNotNullOfOrNull { MUSIC_LENGTH_MAP[it] }
                val xee = optionIds.firstNotNullOfOrNull { MUSIC_VOCALS_MAP[it] }
                val yee = optionIds.firstNotNullOfOrNull { MUSIC_GENRE_MAP[it] }
                if (wee == null && xee == null && yee == null) return null
                buildJsonArray {
                    add(JsonNull)
                    add(JsonNull)
                    add(
                        buildJsonArray {
                            add(wee?.let { JsonPrimitive(it) } ?: JsonNull)
                            add(xee?.let { JsonPrimitive(it) } ?: JsonNull)
                            if (yee != null) add(JsonPrimitive(yee))
                        }
                    )
                }
            }
            else -> null
        }
    }

    private fun buildBaseExtHeader(): String {
        val isGuest = _isGuestSession.value || snlm0e.isNullOrBlank()
        val caps = if (isGuest) listOf(4, 6, 16, 19, 20) else listOf(4, 5, 6, 8, 16, 19, 20)
        return json.encodeToString(
            buildJsonArray {
                add(JsonPrimitive(1))
                repeat(7) { add(JsonNull) }
                add(buildJsonArray { caps.forEach { add(JsonPrimitive(it)) } })
                repeat(7) { add(JsonNull) }
                add(JsonPrimitive(clientUuid))
                bl?.takeIf { it.isNotBlank() }?.let { b ->
                    add(buildJsonArray { add(JsonPrimitive(b)) })
                }
            }
        )
    }

    private fun buildModelExtHeader(
        model: DiscoveredModel,
        isTemporaryChat: Boolean,
        effectiveThinkingLevel: Int?,
        isTaskMode: Boolean = false,
        isGuest: Boolean = false
    ): String {
        val modelMode = model.modelNumber.takeIf { it > 0 } ?: 1
        val caps = if (isGuest) {
            listOf(4, 6, 16, 19, 20)
        } else {
            listOf(4, 5, 6, 8, 16, 19, 20, 4, 5, 6, 8, 16, 19, 20)
        }
        return json.encodeToString(
            buildJsonArray {
                add(JsonPrimitive(1))
                add(JsonNull)
                add(JsonNull)
                add(JsonNull)
                add(if (!isGuest && model.hash.isNotBlank()) JsonPrimitive(model.hash) else JsonNull)
                add(JsonNull)
                add(JsonNull)
                add(JsonPrimitive(if (isTaskMode || isGuest) 0 else if (isTemporaryChat) 1 else 0))
                add(buildJsonArray { caps.forEach { add(JsonPrimitive(it)) } })
                add(JsonNull)
                add(JsonNull)
                add(JsonPrimitive(if (isGuest) 1 else model.tierCode))
                add(JsonNull)
                add(JsonNull)
                add(JsonPrimitive(if (isGuest) 6 else if (isTaskMode) modelMode else model.modelNumber))
                add(if (isGuest) JsonNull else if (isTaskMode) JsonPrimitive(1) else (effectiveThinkingLevel?.let { JsonPrimitive(it) } ?: JsonNull))
                add(JsonPrimitive(clientUuid))
                bl?.takeIf { it.isNotBlank() }?.let { b ->
                    add(buildJsonArray { add(JsonPrimitive(b)) })
                }
            }
        )
    }


    data class GeminiTtsVoice(
        val name: String,
        val language: String,
        val displayName: String,
        val description: String = ""
    )

    /**
     * Fetches real Gemini server TTS voices via /BardFrontendService.GetAvailableVoices (rpcid: ehqUIc).
     * Returns Pair(voices, defaultVoiceName).
     */
    suspend fun fetchAvailableTtsVoices(language: String = "ru-RU"): Pair<List<GeminiTtsVoice>, String?> =
        withContext(Dispatchers.IO) {
            val normalizedLang = if (language.isBlank() || language.equals("auto", ignoreCase = true)) {
                "ru-RU"
            } else {
                language
            }
            val payload = json.encodeToString(
                buildJsonArray {
                    add(JsonPrimitive(normalizedLang))
                    add(JsonNull)
                    add(
                        buildJsonArray {
                            add(JsonNull)
                            add(JsonNull)
                            add(JsonPrimitive(true))
                        }
                    )
                }
            )
            val root = executeBatchRpc(rpcId = "ehqUIc", payloadJson = payload)
            val rootArr = root as? JsonArray ?: return@withContext emptyList<GeminiTtsVoice>() to null
            val voicesArr = rootArr.getOrNull(0) as? JsonArray
            val parsedVoices = buildList {
                voicesArr?.forEach { elem ->
                    val arr = elem as? JsonArray ?: return@forEach
                    val name = (arr.getOrNull(0) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    if (name.isBlank()) return@forEach
                    val lang = (arr.getOrNull(1) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    val display = (arr.getOrNull(2) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                        .ifBlank { name.replaceFirstChar { it.uppercase(Locale.ROOT) } }
                    val desc = (arr.getOrNull(3) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    add(GeminiTtsVoice(name = name, language = lang, displayName = display, description = desc))
                }
            }
            val defaultVoice = (rootArr.getOrNull(1) as? JsonArray)
                ?.getOrNull(0)
                ?.let { (it as? JsonPrimitive)?.contentOrNull }
            parsedVoices to defaultVoice
        }

    /**
     * Synthesizes real Gemini server TTS audio (MP3, encoding=1) via /BardFrontendService.GetTts (rpcid: XqA3Ic).
     */
    suspend fun synthesizeTtsAudio(
        text: String,
        voiceName: String? = null,
        locale: String = "ru-RU"
    ): ByteArray = withContext(Dispatchers.IO) {
        val cleanText = text.trim().take(2000)
        if (cleanText.isBlank()) return@withContext ByteArray(0)
        val normalizedLocale = if (locale.isBlank() || locale.equals("auto", ignoreCase = true)) {
            "ru-RU"
        } else {
            locale
        }
        val payload = json.encodeToString(
            buildJsonArray {
                if (!voiceName.isNullOrBlank()) add(JsonPrimitive(voiceName)) else add(JsonNull)
                add(JsonPrimitive(cleanText))
                add(JsonPrimitive(normalizedLocale))
                add(JsonNull)
                add(JsonPrimitive(1)) // 1 = audio/mpeg (MP3)
            }
        )
        val root = executeBatchRpc(rpcId = "XqA3Ic", payloadJson = payload)
        val rootArr = root as? JsonArray
            ?: throw GeminiApiException("Пустой ответ TTS от сервера Gemini.")
        val b64 = (rootArr.getOrNull(0) as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: throw GeminiApiException("Аудиоданные TTS отсутствуют в ответе Gemini.")
        android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
    }

    private fun cleanModelTitle(raw: String): String {
        val stripped = raw.trim()
            .replace(Regex("^Gemini\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^\\d+(?:\\.\\d+)?\\s+"), "")
            .trim()
        return stripped.ifEmpty { raw.trim() }
    }

    private fun buildBatchExecuteUrl(
        rpcId: String,
        sourcePath: String = "/app",
        hlOverride: String? = null
    ): String {
        val builder = BATCH_EXECUTE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("rpcids", rpcId)
            .addQueryParameter("source-path", sourcePath)
            .addQueryParameter("hl", hlOverride?.takeIf { it.isNotBlank() } ?: hl)
            .addQueryParameter("_reqid", nextReqId().toString())
            .addQueryParameter("rt", "c")
        bl?.takeIf { it.isNotBlank() }?.let { builder.addQueryParameter("bl", it) }
        fSid?.takeIf { it.isNotBlank() }?.let { builder.addQueryParameter("f.sid", it) }
        return builder.build().toString()
    }

    private fun buildStreamGenerateUrl(): String {
        val builder = STREAM_GENERATE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("hl", hl)
            .addQueryParameter("_reqid", nextReqId().toString())
            .addQueryParameter("rt", "c")
        bl?.takeIf { it.isNotBlank() }?.let { builder.addQueryParameter("bl", it) }
        fSid?.takeIf { it.isNotBlank() }?.let { builder.addQueryParameter("f.sid", it) }
        return builder.build().toString()
    }

    private fun nextReqId(): Int {
        return reqIdCounter.addAndGet(100_000)
    }

    private fun countSetCookies(response: Response): Int {
        var count = 0
        var current: Response? = response
        while (current != null) {
            count += current.headers("Set-Cookie").size
            current = current.priorResponse
        }
        return count
    }

    private fun buildRedirectChainSummary(response: Response): String {
        val hops = mutableListOf<String>()
        var current: Response? = response
        while (current != null) {
            hops.add("${current.code} ${current.request.url}")
            current = current.priorResponse
        }
        return hops.asReversed().joinToString(" -> ")
    }

    private fun extractRegexGroup(regex: Regex, input: String): String? {
        val match = regex.find(input) ?: return null
        return match.groupValues.getOrNull(1)
    }

    private fun buildModelId(displayName: String, hash: String): String {
        val slug = displayName.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return slug.ifEmpty { hash.take(8) }
    }

    private fun generateClientUuid(): String {
        return UUID.randomUUID().toString().lowercase(Locale.US)
    }

    companion object {
        private val resolvedMediaUrls = ConcurrentHashMap<String, String>()
        fun peekResolvedMediaUrl(originalUrl: String): String? = resolvedMediaUrls[originalUrl]

        private const val GEMINI_ORIGIN = "https://gemini.google.com"
        private const val GEMINI_REFERER = "https://gemini.google.com/"
        private const val ACCOUNTS_ORIGIN = "https://accounts.google.com"

        private const val GEMINI_APP_URL = "https://gemini.google.com/app"
        private const val ROTATE_COOKIES_URL = "https://accounts.google.com/RotateCookies"
        private const val ROTATE_COOKIES_PAGE_URL =
            "https://accounts.google.com/RotateCookiesPage?og_pid=658&rot=3&origin=https%3A%2F%2Fgemini.google.com&exp_id=0"
        private const val BATCH_EXECUTE_URL = "https://gemini.google.com/_/BardChatUi/data/batchexecute"
        private const val STREAM_GENERATE_URL =
            "https://gemini.google.com/_/BardChatUi/data/assistant.lamda.BardFrontendService/StreamGenerate"
        private const val UPLOAD_URL = "https://push.clients6.google.com/upload/"

        private const val CHROME_ANDROID_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val DESKTOP_CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        val GUEST_MODEL = DiscoveredModel(
            id = "guest_flash_lite",
            hash = "",
            displayName = "Flash-Lite",
            description = "Гостевой режим",
            modelNumber = 6,
            tierCode = 1,
            thinkingLevel = null,
            shortName = "Flash-Lite"
        )

        private const val CONTENT_TYPE_FORM = "application/x-www-form-urlencoded;charset=utf-8"
        private val MEDIA_TYPE_JSON = "application/json; charset=utf-8".toMediaType()
        private const val ROTATE_COOKIES_BODY = "[000,\"-0000000000000000000\"]"
        private const val UPLOAD_TENANT_ID = "bard-storage"

        private val GLOBAL_IMAGE_COOKIE_NAMES = setOf(
            "__Secure-1PSID",
            "__Secure-1PSIDTS",
            "__Secure-1PSIDCC",
            "__Secure-3PSID",
            "__Secure-3PSIDTS",
            "__Secure-3PSIDCC",
            "SID",
            "HSID",
            "SSID",
            "APISID",
            "SAPISID",
            "SIDCC",
            "NID"
        )

        private val PRO_MODEL_REGEX = Regex("\\b(pro|advanced|ultra)\\b")

        private const val DEFAULT_HL = "en"
        private const val DEFAULT_PUSH_ID = "feeds/mcudyrk2a4khkz"
        private const val COOKIE_ROTATION_MIN_INTERVAL_MS = 60_000L

        private const val RPC_DISCOVER_MODELS = "otAQ7b"
        private const val RPC_IMAGE_STYLES = "xsWV3"
        private val VIDEO_ASPECT_MAP = mapOf(16 to 1, 17 to 2)
        private val VIDEO_FORMAT_MAP = mapOf(66 to 1, 67 to 2)
        private val IMAGE_ASPECT_MAP = mapOf(61 to "1:1", 59 to "9:16", 60 to "3:4", 62 to "4:3", 63 to "16:9")
        private val IMAGE_FORMAT_MAP = mapOf(64 to 1, 65 to 2)
        private val IMAGE_RESOLUTION_MAP = mapOf(80 to "1K", 81 to "2K")
        private val MUSIC_LENGTH_MAP = mapOf(23 to 1, 24 to 2, 25 to 3, 42 to 4, 43 to 5)
        private val MUSIC_VOCALS_MAP = mapOf(26 to 1, 27 to 2, 69 to 3)
        private val DEFAULT_TOOL_OPTION_GROUPS: Map<Int, List<ToolOptionGroup>> = mapOf(
            14 to listOf(
                ToolOptionGroup(
                    featureMode = 14, groupId = 19, label = "Соотношение",
                    options = listOf(
                        ToolSubOption(61, "1:1", isDefault = true),
                        ToolSubOption(59, "9:16"),
                        ToolSubOption(60, "3:4"),
                        ToolSubOption(62, "4:3"),
                        ToolSubOption(63, "16:9")
                    )
                ),
                ToolOptionGroup(
                    featureMode = 14, groupId = 20, label = "Формат",
                    options = listOf(
                        ToolSubOption(65, "Картинка", isDefault = true),
                        ToolSubOption(64, "GIF")
                    )
                ),
                ToolOptionGroup(
                    featureMode = 14, groupId = 23, label = "Качество",
                    options = listOf(
                        ToolSubOption(80, "1K", isDefault = true),
                        ToolSubOption(81, "2K")
                    )
                )
            ),
            11 to listOf(
                ToolOptionGroup(
                    featureMode = 11, groupId = 12, label = "Соотношение",
                    options = listOf(
                        ToolSubOption(16, "Альбомная (16:9)", isDefault = true),
                        ToolSubOption(17, "Портретная (9:16)")
                    )
                ),
                ToolOptionGroup(
                    featureMode = 11, groupId = 21, label = "Формат",
                    options = listOf(
                        ToolSubOption(67, "Видео", isDefault = true),
                        ToolSubOption(66, "GIF")
                    )
                )
            ),
            21 to listOf(
                ToolOptionGroup(
                    featureMode = 21, groupId = 16, label = "Длина",
                    options = listOf(
                        ToolSubOption(42, "Короткий", isDefault = true),
                        ToolSubOption(43, "Стандартный")
                    )
                ),
                ToolOptionGroup(
                    featureMode = 21, groupId = 17, label = "Вокал",
                    options = listOf(
                        ToolSubOption(69, "Свой", isDefault = true),
                        ToolSubOption(27, "С вокалом"),
                        ToolSubOption(26, "Инструментал")
                    )
                ),
                ToolOptionGroup(
                    featureMode = 21, groupId = 18, label = "Жанр",
                    options = listOf(
                        ToolSubOption(41, "Свой", isDefault = true),
                        ToolSubOption(44, "Pop"),
                        ToolSubOption(45, "Hip-hop & rap"),
                        ToolSubOption(46, "Rock"),
                        ToolSubOption(40, "K-pop"),
                        ToolSubOption(55, "Latin"),
                        ToolSubOption(47, "Electronic"),
                        ToolSubOption(48, "R&B"),
                        ToolSubOption(49, "Country"),
                        ToolSubOption(56, "Afrobeats"),
                        ToolSubOption(57, "Reggae"),
                        ToolSubOption(50, "Jazz & blues"),
                        ToolSubOption(52, "Classical"),
                        ToolSubOption(54, "Folk"),
                        ToolSubOption(51, "Lo-fi"),
                        ToolSubOption(53, "Acoustic"),
                        ToolSubOption(36, "Cinematic"),
                        ToolSubOption(68, "Ambient")
                    )
                )
            )
        )
        private val MUSIC_GENRE_MAP = mapOf(
            28 to 1, 29 to 2, 30 to 3, 31 to 4, 32 to 5, 33 to 6, 34 to 7,
            35 to 8, 36 to 9, 37 to 10, 38 to 11, 39 to 12, 40 to 13
        )
        private const val RPC_USAGE_LIMITS = "jSf9Qc"
        private const val RPC_LIST_CHATS = "MaZiqc"
        private const val RPC_LOAD_CHAT = "hNvQHb"
        private const val RPC_DELETE_CHAT = "GzXR5e"
        private const val RPC_READ_PREFS = "ESY5D"
        private const val RPC_TASK_ONBOARDING = "UVb0T"
        private const val RPC_WRITE_PREFS = "L5adhe"
        private const val RPC_STOP_GENERATION = "NkpXw"
        private const val RPC_UPDATE_CONVERSATION = "MUAZcd"
        private const val RPC_CLEAR_UNREAD = RPC_UPDATE_CONVERSATION
        private const val RPC_LIBRARY_LIST = "jGArJ"
        private const val RPC_NLM_LIST_NOTEBOOKS = "wXbhsf"
        private const val RPC_NLM_CREATE_NOTEBOOK = "CCqFvf"
        private const val RPC_LIST_BOTS = "CNgdBe"
        private const val RPC_GET_BOT = "HcT8bb"
        private const val RPC_CREATE_BOT = "oMH3Zd"
        private const val RPC_DELETE_BOT = "UXcSJb"
        private const val RPC_CREATE_PROJECT = "z4QlEf"
        private const val RPC_DELETE_NOTEBOOK_SOURCE = "AptDmf"
        private const val RPC_LIST_SCHEDULES = "Ey90Ac"
        private const val RPC_LIST_RECOMMENDED_SCHEDULES = "q2vb0"
        private const val RPC_CREATE_SCHEDULE = "mDJkAd"
        private const val RPC_UPDATE_SCHEDULE = "xrJXie"
        private const val RPC_DELETE_SCHEDULE = "CK9lTc"
        private const val RPC_GET_MONOTHREAD = "mkevAc"
        private const val RPC_GET_MONOTHREAD_META = "dYFAyb"
        private const val RPC_CLEAR_MONOTHREAD = "in97A"
        private const val RPC_GET_PROACTIVITY = "cHyGB"
        private const val RPC_UPDATE_PROACTIVITY = "ErnRvf"
        private const val RPC_LIST_SKILLS = "cCSu7"
        private const val RPC_SET_SKILL_ENABLED = "pdelZc"
        private const val RPC_LIST_RECOMMENDED_SKILLS = "z11P6b"
        private const val RPC_ADD_RECOMMENDED_SKILL = "fqaGEc"
        private const val RPC_DELETE_MANAGED_SKILL = "SL49ud"
        private const val RPC_LIST_CONNECTORS_DETAIL = "uPDUsc"
        private const val RPC_LIST_DISCOVER_CATALOG = "zkZXrc"
        private const val RPC_LIST_MEMORIES = "ZKcapf"
        private const val RPC_CREATE_MEMORY = "xVRQX"
        private const val RPC_UPDATE_MEMORY = "gSnMcd"
        private const val RPC_DELETE_MEMORY = "Ok9j9b"
        private const val RPC_DELETE_ALL_MEMORIES = "YgU2Cc"
        private const val RPC_MYACTIVITY_LIST = "y3VFHd"
        private const val RPC_MYACTIVITY_DELETE = "TmdDAd"
        private const val RPC_MYACTIVITY_TOGGLE = "OYyqye"
        private const val GQL_AGENT_HISTORY_SIG = "2/QMolJZ96XV6jxlahv89nYS8oBR/FI1cyzIJoE3KJyOw="
        private const val GQL_AGENT_HISTORY_FALLBACK_SIG = "2/Y51MFTmp0NkjNFqhUGVifTT8YFwXWzriyE69LJxeDWY="
        private const val GQL_MARK_AGENT_READ_SIG = "2/vQEyuJ/E8fLV1ln/Z9qqL7HEDeUo+FcV1dsCYDJwOEQ="

        private const val MIN_VALID_USAGE_EPOCH_SEC = 1_700_000_000L
        private const val MAX_VALID_USAGE_EPOCH_SEC = 2_500_000_000L

        private val REGEX_SNLM0E = Regex("\"SNlM0e\":\\s*\"(.*?)\"")
        private val REGEX_CFB2H = Regex("\"cfb2h\":\\s*\"(.*?)\"")
        private val REGEX_FDRFJE = Regex("\"FdrFJe\":\\s*\"(.*?)\"")
        private val REGEX_FSID_FALLBACK = Regex("\"f\\.sid\":\\s*\"(.*?)\"")
        private val REGEX_TUX5CC = Regex("\"TuX5cc\":\\s*\"(.*?)\"")
        private val REGEX_QKIAYE = Regex("\"qKIAYe\":\\s*\"(.*?)\"")
        private val REGEX_YLRO7B = Regex("\"Ylro7b\":\\s*\"(.*?)\"")
        private val REGEX_THYKHD = Regex("\"thykhd\":\\s*\"(.*?)\"", RegexOption.IGNORE_CASE)
        private val REGEX_OPEP7C = Regex("\"oPEP7c\":\\s*\"(.*?)\"")
        private val REGEX_AVATAR_URL = Regex("https:(?:/|\\\\/){2}lh3\\.googleusercontent\\.com(?:/|\\\\/)(?:a|ogw)(?:/|\\\\/)[A-Za-z0-9_\\-=%\\\\u]+")

        val DEFAULT_FALLBACK_MODELS: List<DiscoveredModel> = listOf(
            DiscoveredModel(
                id = "auto",
                hash = "8c46e95b1a07cecc",
                displayName = "Авто",
                description = "",
                modelNumber = 2,
                tierCode = 1,
                thinkingLevel = null,
                shortName = "Авто"
            ),
            DiscoveredModel(
                id = "flash",
                hash = "56fdd199312815e2",
                displayName = "3.8 Flash",
                description = "",
                modelNumber = 1,
                tierCode = 1,
                thinkingLevel = null,
                shortName = "3.8 Flash"
            ),
            DiscoveredModel(
                id = "pro",
                hash = "e6fa609c3fa255c0",
                displayName = "3.1 Pro",
                description = "",
                modelNumber = 3,
                tierCode = 2,
                thinkingLevel = 1,
                shortName = "3.1 Pro"
            ),
            DiscoveredModel(
                id = "argon",
                hash = "95a4c0abcba24364",
                displayName = "4 Argon",
                description = "",
                modelNumber = 8,
                tierCode = 2,
                thinkingLevel = 2,
                shortName = "4 Argon"
            )
        )

        val DEFAULT_MODELS: List<DiscoveredModel> = DEFAULT_FALLBACK_MODELS
    }
}
