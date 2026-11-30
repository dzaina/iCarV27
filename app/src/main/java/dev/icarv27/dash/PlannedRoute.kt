package dev.icarv27.dash

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Точка из файла маршрута телефона: fuel, charge, rest, check. */
internal data class PlannedStop(
    val name: String,
    val kind: String,
    val atMillis: Long,
    val batteryPct: Double?,
    val fuelLiters: Double?,
    val note: String,
    val lat: Double?,
    val lon: Double?,
)

internal data class PlannedRoute(
    val name: String,
    val stops: List<PlannedStop>,
)

internal fun parsePlanned(text: String): PlannedRoute {
    val root = JSONObject(text)
    val points = root.optJSONArray("points") ?: throw IllegalArgumentException("В файле нет точек")
    if (points.length() == 0) throw IllegalArgumentException("В листе нет точек")
    val zone = ZoneId.systemDefault()
    val stops = ArrayList<PlannedStop>(points.length())
    for (i in 0 until points.length()) {
        val item = points.optJSONObject(i) ?: continue
        val kind = item.optString("type").ifBlank { item.optString("kind") }.lowercase()
        stops += PlannedStop(
            name = item.optString("name").ifBlank { "Точка ${i + 1}" },
            kind = kind,
            atMillis = parsePlannedAt(item.optString("at").ifBlank { item.optString("eta") }, zone),
            batteryPct = item.optDoubleOrNull("battery"),
            fuelLiters = item.optDoubleOrNull("fuel"),
            note = item.optString("note"),
            lat = item.optDoubleOrNull("lat"),
            lon = item.optDoubleOrNull("lon"),
        )
    }
    if (stops.isEmpty()) throw IllegalArgumentException("В листе нет точек")
    return PlannedRoute(root.optString("name").ifBlank { "Маршрут" }, stops)
}

internal fun PlannedStop.kindLabel(): String = when (kind) {
    "fuel", "заправка", "азс" -> "Заправка"
    "charge", "charging", "зарядка", "заряд" -> "Зарядка"
    "rest", "отдых", "привал" -> "Отдых"
    "check", "control", "контроль" -> "Контроль"
    else -> kind.ifBlank { "Точка" }
}

internal fun PlannedStop.clockLabel(): String {
    if (atMillis <= 0L) return ""
    val time = Instant.ofEpochMilli(atMillis).atZone(ZoneId.systemDefault())
    return time.format(DateTimeFormatter.ofPattern("d MMM HH:mm"))
}

private fun parsePlannedAt(raw: String, zone: ZoneId): Long {
    val text = raw.trim()
    if (text.isEmpty()) return 0L
    runCatching { return OffsetDateTime.parse(text).toInstant().toEpochMilli() }
    runCatching { return Instant.parse(text).toEpochMilli() }
    runCatching { return LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli() }
    return 0L
}

private fun JSONObject.optDoubleOrNull(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    return when (val value = get(key)) {
        is Number -> value.toDouble()
        is String -> value.replace(',', '.').toDoubleOrNull()
        else -> null
    }
}
