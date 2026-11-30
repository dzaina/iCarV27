package dev.icarv27.dash

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings

data class WifiNetworkInfo(
    val ssid: String,
    val security: String = "",
    val current: Boolean = false,
    val saved: Boolean = true,
    val signal: Int = 0,
)

object WifiInventory {
    @SuppressLint("MissingPermission")
    fun load(context: Context): List<WifiNetworkInfo> {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return emptyList()
        val current = currentSsid(context, wifi)
        val seen = LinkedHashMap<String, WifiNetworkInfo>()

        if (current.isNotBlank()) {
            seen[current] = WifiNetworkInfo(ssid = current, security = "сейчас", current = true, saved = true, signal = 100)
        }

        try {
            @Suppress("DEPRECATION")
            val configured = wifi.configuredNetworks
            configured?.forEach { cfg ->
                val ssid = cfg.SSID?.trim('"').orEmpty()
                if (ssid.isBlank() || ssid == "<unknown ssid>") return@forEach
                val security = when {
                    cfg.allowedKeyManagement.get(WifiConfiguration.KeyMgmt.WPA_PSK) -> "WPA"
                    cfg.allowedKeyManagement.get(WifiConfiguration.KeyMgmt.NONE) -> "открытая"
                    else -> "сохранённая"
                }
                val prev = seen[ssid]
                seen[ssid] = WifiNetworkInfo(
                    ssid = ssid,
                    security = security,
                    current = prev?.current == true || ssid == current,
                    saved = true,
                    signal = prev?.signal ?: 0,
                )
            }
        } catch (_: SecurityException) {
        } catch (_: Throwable) {
        }

        try {
            @Suppress("DEPRECATION")
            val scans = wifi.scanResults.orEmpty()
            scans.forEach { result ->
                val ssid = result.SSID?.trim()?.trim('"').orEmpty()
                if (ssid.isBlank() || ssid == "<unknown ssid>") return@forEach
                val level = WifiManager.calculateSignalLevel(result.level, 5)
                val security = scanSecurity(result)
                val prev = seen[ssid]
                seen[ssid] = WifiNetworkInfo(
                    ssid = ssid,
                    security = prev?.security?.takeIf { it.isNotBlank() && it != "сейчас" } ?: security,
                    current = prev?.current == true || ssid == current,
                    saved = prev?.saved == true,
                    signal = maxOf(prev?.signal ?: 0, level * 20),
                )
            }
        } catch (_: SecurityException) {
        } catch (_: Throwable) {
        }

        return seen.values.sortedWith(
            compareByDescending<WifiNetworkInfo> { it.current }
                .thenByDescending { it.signal }
                .thenByDescending { it.saved }
                .thenBy { it.ssid.lowercase() },
        )
    }

    @SuppressLint("MissingPermission")
    fun currentSsid(context: Context, wifi: WifiManager? = null): String {
        val wm = wifi
            ?: context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return ""
        try {
            @Suppress("DEPRECATION")
            val info = wm.connectionInfo
            val ssid = info?.ssid?.trim('"').orEmpty()
            if (ssid.isNotBlank() && ssid != "<unknown ssid>") return ssid
        } catch (_: Throwable) {
        }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        val caps = network?.let { cm.getNetworkCapabilities(it) }
        if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true && Build.VERSION.SDK_INT >= 29) {
            return ""
        }
        return ""
    }

    fun onWifi(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun wifiEnabled(context: Context): Boolean {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return false
        @Suppress("DEPRECATION")
        return wifi.isWifiEnabled
    }

    /**
     * Включает/выключает радио Wi‑Fi.
     * На targetSdk ≥ 29 система часто принимает вызов, но ничего не меняет —
     * поэтому проверяем фактическое состояние и при необходимости
     * открываем системный запрос REQUEST_ENABLE / REQUEST_DISABLE.
     */
    @SuppressLint("MissingPermission")
    fun setWifiEnabled(context: Context, enabled: Boolean): WifiToggleResult {
        val app = context.applicationContext
        val wifi = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return WifiToggleResult(ok = false, note = "Wi‑Fi недоступен")
        val before = try {
            @Suppress("DEPRECATION")
            wifi.isWifiEnabled
        } catch (_: Throwable) {
            false
        }
        if (before == enabled) {
            return WifiToggleResult(ok = true, note = if (enabled) "Wi‑Fi уже включён" else "Wi‑Fi уже выключен")
        }
        val accepted = try {
            @Suppress("DEPRECATION")
            wifi.setWifiEnabled(enabled)
        } catch (_: Throwable) {
            false
        }
        // setWifiEnabled на Q+ может вернуть true и ничего не сделать — ждём факт.
        val deadline = System.currentTimeMillis() + 1_800L
        while (System.currentTimeMillis() < deadline) {
            val now = try {
                @Suppress("DEPRECATION")
                wifi.isWifiEnabled
            } catch (_: Throwable) {
                before
            }
            if (now == enabled) {
                return WifiToggleResult(
                    ok = true,
                    note = if (enabled) "Wi‑Fi включён" else "Wi‑Fi выключен",
                )
            }
            try {
                Thread.sleep(120L)
            } catch (_: InterruptedException) {
                break
            }
        }
        // Запасной путь Android Q+: системный диалог «Разрешить».
        val requested = requestWifiToggle(app, enabled)
        return if (requested) {
            WifiToggleResult(
                ok = false,
                pending = true,
                note = if (enabled) {
                    "Система просит подтвердить включение Wi‑Fi"
                } else {
                    "Система просит подтвердить выключение Wi‑Fi"
                },
            )
        } else {
            WifiToggleResult(
                ok = false,
                note = if (accepted) {
                    "Система не дала переключить Wi‑Fi · откройте настройки сети"
                } else {
                    "Нет прав на Wi‑Fi · откройте системные настройки"
                },
            )
        }
    }

    fun requestWifiToggle(context: Context, enabled: Boolean): Boolean {
        // Константы WifiManager.ACTION_REQUEST_* с API 29; на compile с target 28
        // берём строки — на голове Android 14 они есть.
        val action = if (enabled) ACTION_REQUEST_ENABLE else ACTION_REQUEST_DISABLE
        val intents = listOf(
            Intent(action),
            Intent(action).setClassName(
                "com.android.car.settings",
                "com.android.car.settings.wifi.WifiRequestToggleActivity",
            ),
        )
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.applicationContext.startActivity(intent)
                return true
            } catch (_: Throwable) {
            }
        }
        return false
    }

    private const val ACTION_REQUEST_ENABLE = "android.net.wifi.action.REQUEST_ENABLE"
    private const val ACTION_REQUEST_DISABLE = "android.net.wifi.action.REQUEST_DISABLE"

    data class WifiToggleResult(
        val ok: Boolean,
        val pending: Boolean = false,
        val note: String,
    )

    @SuppressLint("MissingPermission")
    fun startScan(context: Context): Boolean {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return false
        return try {
            @Suppress("DEPRECATION")
            wifi.startScan()
        } catch (_: Throwable) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(context: Context, ssid: String, password: String?): String {
        if (ssid.isBlank()) return "Нет имени сети"
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return "Wi‑Fi недоступен"
        return try {
            @Suppress("DEPRECATION")
            if (!wifi.isWifiEnabled) {
                wifi.isWifiEnabled = true
            }
            val config = WifiConfiguration().apply {
                SSID = "\"$ssid\""
                if (password.isNullOrBlank()) {
                    allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
                } else {
                    preSharedKey = "\"$password\""
                    allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK)
                }
            }
            @Suppress("DEPRECATION")
            var netId = wifi.addNetwork(config)
            if (netId < 0) {
                val existing = wifi.configuredNetworks?.firstOrNull { it.SSID?.trim('"') == ssid }
                netId = existing?.networkId ?: -1
            }
            if (netId < 0) return "Не удалось добавить сеть"
            @Suppress("DEPRECATION")
            wifi.disconnect()
            @Suppress("DEPRECATION")
            val ok = wifi.enableNetwork(netId, true)
            @Suppress("DEPRECATION")
            wifi.reconnect()
            if (ok) "Подключаюсь к «$ssid»…" else "Сеть не включилась"
        } catch (e: SecurityException) {
            "Нет прав на Wi‑Fi · откройте системные настройки"
        } catch (e: Throwable) {
            e.message?.take(80) ?: "Ошибка подключения"
        }
    }

    /** Удаляет сохранённую конфигурацию, чтобы можно было подключиться заново с паролем. */
    @SuppressLint("MissingPermission")
    fun forget(context: Context, ssid: String): String {
        if (ssid.isBlank()) return "Нет имени сети"
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return "Wi‑Fi недоступен"
        return try {
            @Suppress("DEPRECATION")
            val configured = wifi.configuredNetworks.orEmpty()
            val matches = configured.filter { it.SSID?.trim('"') == ssid }
            if (matches.isEmpty()) return "Сеть «$ssid» не сохранена в системе"
            val current = currentSsid(context, wifi)
            if (current == ssid) {
                @Suppress("DEPRECATION")
                wifi.disconnect()
            }
            var removed = 0
            matches.forEach { cfg ->
                @Suppress("DEPRECATION")
                if (wifi.removeNetwork(cfg.networkId)) removed++
            }
            @Suppress("DEPRECATION")
            wifi.saveConfiguration()
            if (removed > 0) "Забыл «$ssid» · можно подключить заново" else "Не удалось забыть «$ssid»"
        } catch (e: SecurityException) {
            "Нет прав забыть сеть · откройте системный Wi‑Fi"
        } catch (e: Throwable) {
            e.message?.take(80) ?: "Ошибка удаления сети"
        }
    }

    fun openSystemWifi(context: Context) {
        val intents = listOf(
            Intent(Settings.ACTION_WIFI_SETTINGS),
            Intent(Settings.Panel.ACTION_WIFI).takeIf { Build.VERSION.SDK_INT >= 29 },
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
        )
        for (intent in intents.filterNotNull()) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (_: Throwable) {
            }
        }
    }

    fun linkType(context: Context): NetLink {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetLink.None
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return NetLink.None
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetLink.Wifi
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetLink.Cellular
            else -> NetLink.None
        }
    }

    private fun scanSecurity(result: ScanResult): String {
        val cap = result.capabilities.orEmpty()
        return when {
            "WPA" in cap || "RSN" in cap -> "WPA"
            "WEP" in cap -> "WEP"
            else -> "открытая"
        }
    }
}
