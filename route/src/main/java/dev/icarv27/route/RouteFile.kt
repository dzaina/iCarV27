package dev.icarv27.route

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class RouteFormatException(message: String) : IllegalArgumentException(message)

object RouteFile {
    fun parse(text: String, zone: ZoneId = ZoneId.systemDefault()): RouteSheet {
        val raw = text.trim().removePrefix("\uFEFF")
        if (raw.isEmpty()) throw RouteFormatException("Файл пуст")
        if (raw.length > 1_000_000) throw RouteFormatException("Файл больше 1 МБ")
        val root = try {
            JSONObject(raw)
        } catch (e: Exception) {
            throw RouteFormatException("Это не JSON маршрута")
        }
        val name = root.optString("name").ifBlank { root.optString("title") }.ifBlank { "Маршрут" }
        val fileZone = root.optString("zone").takeIf { it.isNotBlank() }?.let { parseZone(it) } ?: zone
        val pointsJson = root.optJSONArray("points")
            ?: throw RouteFormatException("В файле нет списка points")
        if (pointsJson.length() == 0) throw RouteFormatException("В листе нет точек")
        val routeDate = root.optString("date").takeIf { it.isNotBlank() }?.let { parseDate(it) }
        val points = ArrayList<RoutePoint>(pointsJson.length())
        var previous: Instant? = null
        for (i in 0 until pointsJson.length()) {
            val item = pointsJson.optJSONObject(i)
                ?: throw RouteFormatException("Точка ${i + 1} не объект")
            val point = parsePoint(item, i, routeDate, previous, fileZone)
            points += point
            previous = point.at
        }
        return RouteSheet(name, points, fileZone)
    }

    fun write(sheet: RouteSheet, zone: ZoneId = sheet.zone): String {
        val root = JSONObject()
        root.put("name", sheet.name)
        root.put("zone", zone.id)
        val points = JSONArray()
        for (point in sheet.points) {
            val item = JSONObject()
            item.put("name", point.name)
            item.put("type", point.kind.code)
            item.put("at", OffsetDateTime.ofInstant(point.at, zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            point.batteryPct?.let { item.put("battery", jsonNumber(it)) }
            point.fuelLiters?.let { item.put("fuel", jsonNumber(it)) }
            if (point.note.isNotBlank()) item.put("note", point.note)
            point.lat?.let { item.put("lat", jsonCoord(it)) }
            point.lon?.let { item.put("lon", jsonCoord(it)) }
            points.put(item)
        }
        root.put("points", points)
        return root.toString(2)
    }

    private fun parsePoint(
        item: JSONObject,
        index: Int,
        routeDate: LocalDate?,
        previous: Instant?,
        zone: ZoneId,
    ): RoutePoint {
        val n = index + 1
        val name = item.optString("name").trim().ifBlank { "Точка $n" }
        val typeRaw = item.optString("type").ifBlank { item.optString("kind") }
        if (typeRaw.isBlank()) throw RouteFormatException("Точка $n «$name»: нет type")
        val kind = parseKind(typeRaw, n, name)
        val atRaw = item.optString("at").ifBlank { item.optString("eta") }
        if (atRaw.isBlank()) throw RouteFormatException("Точка $n «$name»: нет at")
        val ownDate = item.optString("date").takeIf { it.isNotBlank() }?.let { parseDate(it) }
        val at = parseWhen(
            atRaw,
            ownDate ?: routeDate,
            previous,
            zone,
            explicitDate = ownDate != null || absolute(atRaw, zone) != null,
        )
        return RoutePoint(
            name = name,
            kind = kind,
            at = at,
            batteryPct = number(item, "battery", "soc", "батарея"),
            fuelLiters = number(item, "fuel", "fuelLiters", "бензин"),
            note = item.optString("note").trim(),
            lat = number(item, "lat", "latitude"),
            lon = number(item, "lon", "lng", "longitude"),
        )
    }

    private fun parseKind(raw: String, index: Int, name: String): StopKind {
        return when (raw.trim().lowercase()) {
            "fuel", "заправка", "азс" -> StopKind.Fuel
            "charge", "charging", "зарядка", "заряд" -> StopKind.Charge
            "rest", "отдых", "привал" -> StopKind.Rest
            "check", "control", "контроль", "контроль маршрута" -> StopKind.Check
            else -> throw RouteFormatException(
                "Точка $index «$name»: тип «$raw». Нужен fuel, charge, rest или check",
            )
        }
    }

    private fun parseWhen(
        raw: String,
        dateHint: LocalDate?,
        previous: Instant?,
        zone: ZoneId,
        explicitDate: Boolean,
    ): Instant {
        val text = raw.trim()
        absolute(text, zone)?.let { return it }
        val time = try {
            LocalTime.parse(text)
        } catch (e: Exception) {
            throw RouteFormatException("Время «$text» не разобрано. Нужен ISO или HH:mm")
        }
        val date = dateHint ?: LocalDate.now(zone)
        var instant = date.atTime(time).atZone(zone).toInstant()
        if (!explicitDate && previous != null && instant.isBefore(previous)) {
            instant = instant.plus(1, ChronoUnit.DAYS)
        }
        return instant
    }

    private fun absolute(text: String, zone: ZoneId): Instant? =
        runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
            ?: runCatching { Instant.parse(text) }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text).atZone(zone).toInstant() }.getOrNull()

    private fun parseZone(raw: String): ZoneId =
        try {
            ZoneId.of(raw.trim())
        } catch (e: Exception) {
            throw RouteFormatException("Часовой пояс «$raw» не разобран")
        }

    private fun parseDate(raw: String): LocalDate =
        try {
            LocalDate.parse(raw.trim())
        } catch (e: Exception) {
            throw RouteFormatException("Дата «$raw» не разобрана. Нужен ГГГГ-ММ-ДД")
        }

    private fun number(item: JSONObject, vararg keys: String): Double? {
        for (key in keys) {
            if (!item.has(key) || item.isNull(key)) continue
            val value = item.get(key)
            val number = when (value) {
                is Number -> value.toDouble()
                is String -> value.trim().replace(',', '.').toDoubleOrNull()
                else -> null
            } ?: throw RouteFormatException("Поле $key не число")
            return number
        }
        return null
    }

    private fun jsonCoord(value: Double): Double =
        Math.round(value * 1_000_000.0) / 1_000_000.0

    private fun jsonNumber(value: Double): Number =
        if (value % 1.0 == 0.0 && value in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) {
            value.toInt()
        } else {
            value
        }
}
