package app.altsquad.gemini.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

@Serializable
private data class StoredAccountRecord(
    val id: String,
    val email: String = "",
    val cookies: Map<String, String> = emptyMap(),
    val addedAt: Long = System.currentTimeMillis(),
    val avatarUrl: String = ""
)

class CookieVault(context: Context) {

    private val appContext = context.applicationContext
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val prefs: SharedPreferences = createPreferences(appContext)

    init {
        synchronized(lock) {
            migrateLegacySingleAccountIfNeededLocked()
        }
    }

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

    private fun migrateLegacySingleAccountIfNeededLocked() {
        val existingRecords = loadAccountRecordsLocked()
        if (existingRecords.isNotEmpty()) return
        val legacyMap = loadActiveCookiesLocked()
        if (!legacyMap[PRIMARY_SESSION_COOKIE].isNullOrBlank()) {
            val id = UUID.randomUUID().toString()
            val record = StoredAccountRecord(
                id = id,
                email = "",
                cookies = legacyMap,
                addedAt = System.currentTimeMillis()
            )
            persistAccountRecordsLocked(listOf(record))
            prefs.edit()
                .putString(KEY_ACTIVE_ACCOUNT_ID, id)
                .putBoolean(KEY_GUEST_MODE, false)
                .apply()
        }
    }

    fun isGuestMode(): Boolean = synchronized(lock) {
        prefs.getBoolean(KEY_GUEST_MODE, false) || getActiveAccountIdLocked() == null
    }

    fun getActiveAccountId(): String? = synchronized(lock) {
        if (prefs.getBoolean(KEY_GUEST_MODE, false)) return@synchronized null
        getActiveAccountIdLocked()
    }

    fun getSavedAccounts(): List<SavedAccount> = synchronized(lock) {
        loadAccountRecordsLocked().map {
            SavedAccount(id = it.id, email = it.email, addedAt = it.addedAt, avatarUrl = it.avatarUrl)
        }
    }

    fun hasAnySavedAccounts(): Boolean = synchronized(lock) {
        loadAccountRecordsLocked().isNotEmpty()
    }

    fun hasSession(): Boolean = synchronized(lock) {
        if (prefs.getBoolean(KEY_GUEST_MODE, false)) return@synchronized false
        !loadActiveCookiesLocked()[PRIMARY_SESSION_COOKIE].isNullOrBlank()
    }

    fun getCookieHeader(): String = synchronized(lock) {
        if (prefs.getBoolean(KEY_GUEST_MODE, false)) return@synchronized ""
        val storedHeader = prefs.getString(KEY_RAW_HEADER, null)
        if (!storedHeader.isNullOrBlank()) {
            return storedHeader
        }
        val map = loadActiveCookiesLocked()
        buildHeaderString(map)
    }

    fun getCookie(name: String): String? = synchronized(lock) {
        if (prefs.getBoolean(KEY_GUEST_MODE, false)) return@synchronized null
        loadActiveCookiesLocked()[name]
    }

    fun getAllCookies(): Map<String, String> = synchronized(lock) {
        if (prefs.getBoolean(KEY_GUEST_MODE, false)) return@synchronized emptyMap()
        loadActiveCookiesLocked().toMap()
    }

    fun updateCookie(name: String, value: String) = synchronized(lock) {
        if (prefs.getBoolean(KEY_GUEST_MODE, false)) return
        val trimmedName = name.trim()
        val trimmedValue = value.trim()
        if (trimmedName.isEmpty()) return

        val updated = loadActiveCookiesLocked().toMutableMap()
        if (trimmedValue.isEmpty()) {
            updated.remove(trimmedName)
        } else {
            updated[trimmedName] = trimmedValue
        }
        persistActiveCookiesLocked(updated)

        val activeId = getActiveAccountIdLocked()
        if (activeId != null) {
            val records = loadAccountRecordsLocked().map { rec ->
                if (rec.id == activeId) rec.copy(cookies = updated) else rec
            }
            persistAccountRecordsLocked(records)
        }
    }

    fun upsertAccount(
        map: Map<String, String>,
        email: String? = null
    ): SavedAccount = synchronized(lock) {
        val sanitized = sanitizeCookies(map)
        val cleanEmail = email?.trim().orEmpty()
        val psid = sanitized[PRIMARY_SESSION_COOKIE].orEmpty()
        val records = loadAccountRecordsLocked().toMutableList()

        val matchIndex = records.indexOfFirst { rec ->
            (cleanEmail.isNotEmpty() && rec.email.equals(cleanEmail, ignoreCase = true)) ||
                (psid.isNotEmpty() && rec.cookies[PRIMARY_SESSION_COOKIE] == psid)
        }

        val targetRecord = if (matchIndex >= 0) {
            val existing = records[matchIndex]
            val updated = existing.copy(
                email = cleanEmail.ifBlank { existing.email },
                cookies = sanitized
            )
            records[matchIndex] = updated
            updated
        } else {
            val created = StoredAccountRecord(
                id = UUID.randomUUID().toString(),
                email = cleanEmail,
                cookies = sanitized,
                addedAt = System.currentTimeMillis()
            )
            records.add(created)
            created
        }

        persistAccountRecordsLocked(records)
        persistActiveCookiesLocked(sanitized)
        prefs.edit()
            .putString(KEY_ACTIVE_ACCOUNT_ID, targetRecord.id)
            .putBoolean(KEY_GUEST_MODE, false)
            .apply()

        SavedAccount(id = targetRecord.id, email = targetRecord.email, addedAt = targetRecord.addedAt, avatarUrl = targetRecord.avatarUrl)
    }

    fun updateActiveAccountEmail(email: String) = synchronized(lock) {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty()) return
        val activeId = getActiveAccountIdLocked() ?: return
        val records = loadAccountRecordsLocked().toMutableList()
        val activeIdx = records.indexOfFirst { it.id == activeId }
        if (activeIdx < 0) return

        val updatedActive = records[activeIdx].copy(email = cleanEmail)
        records[activeIdx] = updatedActive

        // Deduplicate if another saved record had the same email
        val deduplicated = records.filter { rec ->
            rec.id == activeId || !rec.email.equals(cleanEmail, ignoreCase = true)
        }
        persistAccountRecordsLocked(deduplicated)
    }

    fun updateActiveAccountAvatar(avatarUrl: String) = synchronized(lock) {
        val cleanUrl = avatarUrl.trim()
        if (cleanUrl.isEmpty()) return
        val activeId = getActiveAccountIdLocked() ?: return
        val records = loadAccountRecordsLocked().toMutableList()
        val activeIdx = records.indexOfFirst { it.id == activeId }
        if (activeIdx < 0) return
        if (records[activeIdx].avatarUrl == cleanUrl) return
        records[activeIdx] = records[activeIdx].copy(avatarUrl = cleanUrl)
        persistAccountRecordsLocked(records)
    }

    fun switchToAccount(accountId: String): Boolean = synchronized(lock) {
        val record = loadAccountRecordsLocked().firstOrNull { it.id == accountId } ?: return false
        persistActiveCookiesLocked(record.cookies)
        prefs.edit()
            .putString(KEY_ACTIVE_ACCOUNT_ID, record.id)
            .putBoolean(KEY_GUEST_MODE, false)
            .apply()
        true
    }

    /**
     * Removes an account from the vault.
     * Returns the next active account ID if switched to another saved account, or null if now in Guest Mode.
     */
    fun removeAccount(accountId: String): String? = synchronized(lock) {
        val remaining = loadAccountRecordsLocked().filterNot { it.id == accountId }
        persistAccountRecordsLocked(remaining)

        val currentActive = getActiveAccountIdLocked()
        if (currentActive == accountId || currentActive == null) {
            val next = remaining.firstOrNull()
            if (next != null) {
                persistActiveCookiesLocked(next.cookies)
                prefs.edit()
                    .putString(KEY_ACTIVE_ACCOUNT_ID, next.id)
                    .putBoolean(KEY_GUEST_MODE, false)
                    .apply()
                next.id
            } else {
                enterGuestModeLocked()
                null
            }
        } else {
            currentActive
        }
    }

    fun getLiveApiKey(accountId: String? = null): String? = synchronized(lock) {
        val scopeKey = (accountId ?: getActiveAccountIdLocked() ?: "guest").trim().ifEmpty { "guest" }
        prefs.getString(KEY_LIVE_API_PREFIX + scopeKey, null)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun saveLiveApiKey(apiKey: String, accountId: String? = null) = synchronized(lock) {
        val clean = apiKey.trim()
        val scopeKey = (accountId ?: getActiveAccountIdLocked() ?: "guest").trim().ifEmpty { "guest" }
        if (clean.isEmpty()) {
            prefs.edit().remove(KEY_LIVE_API_PREFIX + scopeKey).apply()
        } else {
            prefs.edit().putString(KEY_LIVE_API_PREFIX + scopeKey, clean).apply()
        }
    }

    fun clearLiveApiKey(accountId: String? = null) = synchronized(lock) {
        val scopeKey = (accountId ?: getActiveAccountIdLocked() ?: "guest").trim().ifEmpty { "guest" }
        prefs.edit().remove(KEY_LIVE_API_PREFIX + scopeKey).apply()
    }

    fun extractApiKeyFromGoogleServicesJson(rawJson: String): String? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val clients = root["client"]?.jsonArray ?: return null
            for (clientEl in clients) {
                val apiKeys = clientEl.jsonObject["api_key"]?.jsonArray ?: continue
                for (keyEl in apiKeys) {
                    val key = keyEl.jsonObject["current_key"]?.jsonPrimitive?.contentOrNull?.trim()
                    if (!key.isNullOrBlank()) return key
                }
            }
            null
        }.getOrNull()
    }

    fun enterGuestMode() = synchronized(lock) {
        enterGuestModeLocked()
    }

    private fun enterGuestModeLocked() {
        prefs.edit()
            .remove(KEY_COOKIE_MAP)
            .remove(KEY_RAW_HEADER)
            .remove(KEY_ACTIVE_ACCOUNT_ID)
            .putBoolean(KEY_GUEST_MODE, true)
            .apply()
    }

    fun saveCookies(map: Map<String, String>) {
        upsertAccount(map, email = null)
    }

    fun importFromRawInput(raw: String): Int {
        val parsed = parseCookies(raw)
        if (parsed.isNotEmpty()) {
            upsertAccount(parsed, email = null)
        }
        return parsed.size
    }

    fun clear() = synchronized(lock) {
        val activeId = getActiveAccountIdLocked()
        if (activeId != null) {
            removeAccount(activeId)
        } else {
            enterGuestModeLocked()
        }
    }

    fun clearAllAccounts() = synchronized(lock) {
        prefs.edit()
            .remove(KEY_COOKIE_MAP)
            .remove(KEY_RAW_HEADER)
            .remove(KEY_SAVED_ACCOUNTS)
            .remove(KEY_ACTIVE_ACCOUNT_ID)
            .putBoolean(KEY_GUEST_MODE, true)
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

    private fun sanitizeCookies(map: Map<String, String>): Map<String, String> {
        val sanitized = linkedMapOf<String, String>()
        for ((k, v) in map) {
            val key = k.trim()
            val value = v.trim()
            if (key.isNotEmpty() && value.isNotEmpty()) {
                sanitized[key] = value
            }
        }
        return sanitized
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

    private fun getActiveAccountIdLocked(): String? {
        return prefs.getString(KEY_ACTIVE_ACCOUNT_ID, null)?.takeIf { it.isNotBlank() }
    }

    private fun loadAccountRecordsLocked(): List<StoredAccountRecord> {
        val serialized = prefs.getString(KEY_SAVED_ACCOUNTS, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<StoredAccountRecord>>(serialized)
        }.getOrDefault(emptyList())
    }

    private fun persistAccountRecordsLocked(records: List<StoredAccountRecord>) {
        prefs.edit()
            .putString(KEY_SAVED_ACCOUNTS, json.encodeToString(records))
            .apply()
    }

    private fun loadActiveCookiesLocked(): Map<String, String> {
        val serialized = prefs.getString(KEY_COOKIE_MAP, null) ?: return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, String>>(serialized)
        }.getOrDefault(emptyMap())
    }

    private fun persistActiveCookiesLocked(map: Map<String, String>) {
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
        private const val KEY_SAVED_ACCOUNTS = "saved_accounts_json"
        private const val KEY_ACTIVE_ACCOUNT_ID = "active_account_id"
        private const val KEY_GUEST_MODE = "guest_mode_enabled"
        private const val KEY_LIVE_API_PREFIX = "live_api_key_"
        const val PRIMARY_SESSION_COOKIE = "__Secure-1PSID"
    }
}
