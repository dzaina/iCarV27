package dev.icarv27.dash

/**
 * VIN головы: сначала Android getprop (на V27 уже есть), иначе строка из адаптера / CarProp.
 */
object VehicleIdentity {
    private val PROP_KEYS = arrayOf(
        "persist.sys.vehicle.vin",
        "sys.vehicle.hardware.vin.code",
    )

    @Volatile
    private var cached: String? = null

    /** Нормализованный VIN или null. */
    fun vin(): String? {
        cached?.let { return it }
        for (key in PROP_KEYS) {
            val v = normalize(getprop(key))
            if (v != null) {
                cached = v
                return v
            }
        }
        return null
    }

    /** Обновляет кэш, если пришла более полная строка (адаптер / CarProp). */
    fun remember(raw: String?): String? {
        val v = normalize(raw) ?: return cached
        cached = v
        return v
    }

    fun normalize(raw: String?): String? {
        val s = raw?.trim()?.uppercase() ?: return null
        if (s.length !in 11..20) return null
        if (!s.all { it.isLetterOrDigit() }) return null
        return s
    }

    /** Для имени файла на сервере: только безопасные символы. */
    fun fileSlug(raw: String? = vin()): String? =
        normalize(raw)?.replace(Regex("[^A-Za-z0-9]"), "")?.takeIf { it.isNotEmpty() }

    private fun getprop(key: String): String? {
        return try {
            val cl = Class.forName("android.os.SystemProperties")
            val get = cl.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String)?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }
}
