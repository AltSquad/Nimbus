package app.altsquad.gemini.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class CookieVault(context: Context) {

    private val appContext = context.applicationContext
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val prefs: SharedPreferences = createPreferences(appContext)

    private fun createPreferences(context: Context): SharedPreferences {
        return runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                ENCRYPTED_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            context.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun hasSession(): Boolean = synchronized(lock) {
        !getCookie(PRIMARY_SESSION_COOKIE).isNullOrBlank()
    }

    fun getCookieHeader(): String = synchronized(lock) {
        val storedHeader = prefs.getString(KEY_RAW_HEADER, null)
        if (!storedHeader.isNullOrBlank()) {
            return storedHeader
        }
        val map = loadCookiesLocked()
        buildHeaderString(map)
    }

    fun getCookie(name: String): String? = synchronized(lock) {
        loadCookiesLocked()[name]
    }

    fun getAllCookies(): Map<String, String> = synchronized(lock) {
        loadCookiesLocked().toMap()
    }

    fun updateCookie(name: String, value: String) = synchronized(lock) {
        val trimmedName = name.trim()
        val trimmedValue = value.trim()
        if (trimmedName.isEmpty()) return

        val updated = loadCookiesLocked().toMutableMap()
        if (trimmedValue.isEmpty()) {
            updated.remove(trimmedName)
        } else {
            updated[trimmedName] = trimmedValue
        }
        persistCookiesLocked(updated)
    }

    fun saveCookies(map: Map<String, String>) = synchronized(lock) {
        val sanitized = linkedMapOf<String, String>()
        for ((k, v) in map) {
            val key = k.trim()
            val value = v.trim()
            if (key.isNotEmpty() && value.isNotEmpty()) {
                sanitized[key] = value
            }
        }
        persistCookiesLocked(sanitized)
    }

    fun importFromRawInput(raw: String): Int {
        val parsed = parseCookies(raw)
        if (parsed.isNotEmpty()) {
            saveCookies(parsed)
        }
        return parsed.size
    }

    fun clear() = synchronized(lock) {
        prefs.edit()
            .remove(KEY_COOKIE_MAP)
            .remove(KEY_RAW_HEADER)
            .apply()
    }

    fun parseCookies(raw: String): Map<String, String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyMap()

        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val fromJson = parseJsonCookies(trimmed)
            if (fromJson.isNotEmpty()) return fromJson
        }

        if (looksLikeNetscapeFormat(trimmed)) {
            val fromNetscape = parseNetscapeCookies(trimmed)
            if (fromNetscape.isNotEmpty()) return fromNetscape
        }

        return parseRawCookieHeader(trimmed)
    }

    private fun parseJsonCookies(input: String): Map<String, String> {
        return runCatching {
            val element = json.parseToJsonElement(input)
            val result = linkedMapOf<String, String>()
            val array: JsonArray? = when (element) {
                is JsonArray -> element
                is JsonObject -> element["cookies"]?.jsonArray
                else -> null
            }

            if (array != null) {
                for (item in array) {
                    val obj = item.jsonObject
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim()
                    val value = obj["value"]?.jsonPrimitive?.contentOrNull?.trim()
                    if (!name.isNullOrEmpty() && !value.isNullOrEmpty()) {
                        result[name] = value
                    }
                }
            } else if (element is JsonObject) {
                for ((k, v) in element) {
                    val value = v.jsonPrimitive.contentOrNull?.trim()
                    if (k.isNotBlank() && !value.isNullOrEmpty()) {
                        result[k.trim()] = value
                    }
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun looksLikeNetscapeFormat(input: String): Boolean {
        if (input.contains("Netscape HTTP Cookie File", ignoreCase = true)) return true
        return input.lineSequence().any { line ->
            val cleaned = line.trim()
            cleaned.isNotEmpty() && !cleaned.startsWith("#") && cleaned.count { it == '\t' } >= 6
        }
    }

    private fun parseNetscapeCookies(input: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        for (rawLine in input.lineSequence()) {
            var line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#HttpOnly_", ignoreCase = true)) {
                line = line.removePrefix("#HttpOnly_").removePrefix("#httponly_")
            } else if (line.startsWith("#")) {
                continue
            }

            val parts = line.split('\t')
            if (parts.size >= 7) {
                val name = parts[5].trim()
                val value = parts[6].trim()
                if (name.isNotEmpty() && value.isNotEmpty()) {
                    result[name] = value
                }
            }
        }
        return result
    }

    private fun parseRawCookieHeader(input: String): Map<String, String> {
        val normalized = input
            .removePrefix("Cookie:")
            .removePrefix("cookie:")
            .replace("\r\n", ";")
            .replace("\n", ";")
            .trim()

        val result = linkedMapOf<String, String>()
        for (segment in normalized.split(';')) {
            val pair = segment.trim()
            if (pair.isEmpty()) continue
            val eqIndex = pair.indexOf('=')
            if (eqIndex <= 0) continue
            val name = pair.substring(0, eqIndex).trim()
            val value = pair.substring(eqIndex + 1).trim()
            if (name.isNotEmpty() && value.isNotEmpty()) {
                result[name] = value
            }
        }
        return result
    }

    private fun loadCookiesLocked(): Map<String, String> {
        val serialized = prefs.getString(KEY_COOKIE_MAP, null) ?: return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, String>>(serialized)
        }.getOrDefault(emptyMap())
    }

    private fun persistCookiesLocked(map: Map<String, String>) {
        val serialized = json.encodeToString(map)
        val header = buildHeaderString(map)
        prefs.edit()
            .putString(KEY_COOKIE_MAP, serialized)
            .putString(KEY_RAW_HEADER, header)
            .apply()
    }

    private fun buildHeaderString(map: Map<String, String>): String {
        return map.entries.joinToString(separator = "; ") { (k, v) -> "$k=$v" }
    }

    companion object {
        private const val ENCRYPTED_PREFS_NAME = "gemini_cookie_vault_encrypted"
        private const val FALLBACK_PREFS_NAME = "gemini_cookie_vault_fallback"
        private const val KEY_COOKIE_MAP = "cookie_map_json"
        private const val KEY_RAW_HEADER = "cookie_raw_header"
        const val PRIMARY_SESSION_COOKIE = "__Secure-1PSID"
    }
}
