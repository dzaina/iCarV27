package dev.icarv27.dash

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Настройки умного дома. Живут в файле, при известном VIN —
 * в `settings/ha-<vin>.json`, чтобы обновление APK их не сбрасывало.
 */
internal data class HaSettings(
    val smartHome: Boolean = false,
    val url: String = "http://homeassistant.local:8123",
    val token: String = "",
    val publish: Boolean = true,
    val pollSeconds: Int = 5,
    val trustedSsid: String = "",
    val cards: List<String> = emptyList(),
)

internal object HaSettingsStore {
    private const val DIR = "settings"
    private const val FALLBACK = "ha-default.json"

    fun load(context: Context, prefs: SharedPreferences, vin: String?): HaSettings {
        val file = fileFor(context, vin)
        if (file.isFile) {
            runCatching { return fromJson(file.readText()) }
        }
        if (vin != null) {
            val legacy = fileFor(context, null)
            if (legacy.isFile) {
                runCatching {
                    val migrated = fromJson(legacy.readText())
                    save(context, vin, migrated)
                    return migrated
                }
            }
        }
        val fromPrefs = fromPrefs(prefs)
        save(context, vin, fromPrefs)
        return fromPrefs
    }

    fun save(context: Context, vin: String?, settings: HaSettings) {
        val file = fileFor(context, vin)
        file.parentFile?.mkdirs()
        file.writeText(toJson(settings))
    }

    private fun fileFor(context: Context, vin: String?): File {
        val slug = VehicleIdentity.fileSlug(vin)
        val name = if (slug.isNullOrBlank()) FALLBACK else "ha-$slug.json"
        return File(context.filesDir, "$DIR/$name")
    }

    private fun fromPrefs(prefs: SharedPreferences): HaSettings = HaSettings(
        smartHome = prefs.getBoolean("smart_home", false) ||
            prefs.getBoolean("ha_publish", false) && !prefs.getString("ha_token", "").isNullOrBlank(),
        url = prefs.getString("ha_url", "http://homeassistant.local:8123") ?: "http://homeassistant.local:8123",
        token = prefs.getString("ha_token", "") ?: "",
        publish = prefs.getBoolean("ha_publish", true),
        pollSeconds = prefs.getInt("poll_seconds", 5).coerceIn(5, 30),
        trustedSsid = prefs.getString("trusted_ssid", null)
            ?: prefs.getString("home_ssid", "")
            ?: "",
        cards = prefs.getString("home_ha_cards", "")
            .orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(6),
    )

    private fun fromJson(raw: String): HaSettings {
        val o = JSONObject(raw)
        val cards = ArrayList<String>()
        val arr = o.optJSONArray("cards")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val id = arr.optString(i).trim()
                if (id.isNotBlank()) cards += id
            }
        }
        return HaSettings(
            smartHome = o.optBoolean("smartHome", false),
            url = o.optString("url", "http://homeassistant.local:8123"),
            token = o.optString("token", ""),
            publish = o.optBoolean("publish", true),
            pollSeconds = o.optInt("pollSeconds", 5).coerceIn(5, 30),
            trustedSsid = o.optString("trustedSsid").ifBlank { o.optString("homeSsid") },
            cards = cards.distinct().take(6),
        )
    }

    private fun toJson(settings: HaSettings): String {
        val o = JSONObject()
            .put("smartHome", settings.smartHome)
            .put("url", settings.url)
            .put("token", settings.token)
            .put("publish", settings.publish)
            .put("pollSeconds", settings.pollSeconds)
            .put("trustedSsid", settings.trustedSsid)
            .put("cards", JSONArray(settings.cards))
        return o.toString(2)
    }
}
