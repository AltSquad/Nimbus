package app.altsquad.gemini.network

import app.altsquad.gemini.data.CookieVault
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class VaultCookieJar(private val cookieVault: CookieVault) : CookieJar {

    private val inMemoryCookies = ConcurrentHashMap<String, String>()
    private val hostCookies = ConcurrentHashMap<String, ConcurrentHashMap<String, Cookie>>()

    init {
        seedFromVault()
    }

    fun clear() {
        inMemoryCookies.clear()
        hostCookies.clear()
    }

    private fun seedFromVault() {
        val stored = cookieVault.getAllCookies()
        for ((name, value) in stored) {
            val trimmedName = name.trim()
            val trimmedValue = value.trim()
            if (trimmedName.isNotEmpty() && trimmedValue.isNotEmpty()) {
                inMemoryCookies[trimmedName] = trimmedValue
            }
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return

        val now = System.currentTimeMillis()
        val requestHost = url.host.lowercase(Locale.US)

        for (cookie in cookies) {
            val name = cookie.name.trim()
            if (name.isEmpty()) continue

            val cookieDomain = cookie.domain.lowercase(Locale.US).trimStart('.')
            val value = cookie.value.trim()
            val isRemoval = cookie.expiresAt <= now ||
                value.isEmpty() ||
                value.equals("deleted", ignoreCase = true)

            if (isRemoval) {
                inMemoryCookies.remove(name)
                hostCookies[cookieDomain]?.remove(name)
                hostCookies[requestHost]?.remove(name)
                continue
            }

            inMemoryCookies[name] = value
            val domainBucket = hostCookies.computeIfAbsent(cookieDomain) { ConcurrentHashMap() }
            domainBucket[name] = cookie
            if (!cookieVault.isGuestMode()) {
                cookieVault.updateCookie(name, value)
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val host = url.host.lowercase(Locale.US)
        val isGoogleTarget = isGoogleHost(host)

        val merged = LinkedHashMap<String, Cookie>()

        if (isGoogleTarget) {
            val vaultSnapshot = cookieVault.getAllCookies()
            for ((rawName, rawValue) in vaultSnapshot) {
                val name = rawName.trim()
                val value = rawValue.trim()
                if (name.isEmpty() || value.isEmpty()) continue

                val previousMemValue = inMemoryCookies[name]
                if (previousMemValue != null && previousMemValue != value) {
                    inMemoryCookies[name] = value
                    removeStaleHostCookie(name)
                } else if (previousMemValue == null) {
                    inMemoryCookies[name] = value
                }

                buildCookieForHost(name, value, host)?.let { merged[name] = it }
            }

            for ((name, value) in inMemoryCookies) {
                if (!merged.containsKey(name) && name.isNotBlank() && value.isNotBlank()) {
                    buildCookieForHost(name, value, host)?.let { merged[name] = it }
                }
            }
        }

        for ((cookieDomain, bucket) in hostCookies) {
            val matchesDomain = domainMatches(host, cookieDomain) ||
                (isGoogleTarget && isGoogleSharedDomain(cookieDomain))
            if (!matchesDomain) continue

            val iterator = bucket.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val cookie = entry.value
                if (cookie.expiresAt <= now) {
                    iterator.remove()
                    continue
                }
                if (cookie.hostOnly && !host.equals(cookieDomain, ignoreCase = true)) {
                    if (!isGoogleTarget) continue
                }
                if (!pathMatches(url.encodedPath, cookie.path)) {
                    continue
                }
                merged[cookie.name] = cookie
            }
        }

        return merged.values.toList()
    }

    private fun removeStaleHostCookie(name: String) {
        for (bucket in hostCookies.values) {
            bucket.remove(name)
        }
    }

    private fun buildCookieForHost(name: String, value: String, host: String): Cookie? {
        return runCatching {
            Cookie.Builder()
                .name(name)
                .value(value)
                .domain(host)
                .path("/")
                .secure()
                .build()
        }.getOrNull()
    }

    private fun isGoogleHost(host: String): Boolean {
        return host == "google.com" ||
            host.endsWith(".google.com") ||
            host == "content-push.googleapis.com" ||
            host.endsWith(".googleapis.com")
    }

    private fun isGoogleSharedDomain(domain: String): Boolean {
        return domain == "google.com" || domain.endsWith(".google.com")
    }

    private fun domainMatches(host: String, domain: String): Boolean {
        if (host == domain) return true
        return host.endsWith(".$domain")
    }

    private fun pathMatches(requestPath: String, cookiePath: String): Boolean {
        if (requestPath == cookiePath) return true
        if (requestPath.startsWith(cookiePath)) {
            if (cookiePath.endsWith("/")) return true
            if (requestPath.length > cookiePath.length && requestPath[cookiePath.length] == '/') {
                return true
            }
        }
        return false
    }
}
