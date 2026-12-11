package space.moltenstar.nimbus.data

import android.content.Context

data class AppSettings(
    val useLocalDaemon: Boolean = true,
    val serverUrl: String = "http://127.0.0.1:8787",
    val authToken: String = "",
    val useMonet: Boolean = true,
    val amoledBlack: Boolean = false,
    val hapticsEnabled: Boolean = true,
)

class NimbusPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("nimbus_prefs", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        useLocalDaemon = prefs.getBoolean("use_local_daemon", true),
        serverUrl = prefs.getString("server_url", "http://127.0.0.1:8787") ?: "http://127.0.0.1:8787",
        authToken = prefs.getString("auth_token", "") ?: "",
        useMonet = prefs.getBoolean("use_monet", true),
        amoledBlack = prefs.getBoolean("amoled_black", false),
        hapticsEnabled = prefs.getBoolean("haptics_enabled", true),
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putBoolean("use_local_daemon", settings.useLocalDaemon)
            .putString("server_url", settings.serverUrl.trim())
            .putString("auth_token", settings.authToken.trim())
            .putBoolean("use_monet", settings.useMonet)
            .putBoolean("amoled_black", settings.amoledBlack)
            .putBoolean("haptics_enabled", settings.hapticsEnabled)
            .apply()
    }
}
