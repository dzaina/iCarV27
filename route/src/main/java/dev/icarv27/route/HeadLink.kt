package dev.icarv27.route

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal data class HeadTrip(
    val id: Long,
    val name: String,
    val km: Double,
    val startedAt: Long,
    val endedAt: Long,
    val batteryKwh: Double?,
    val fuelL: Double?,
    val socStart: Double?,
    val socNow: Double?,
    val driveMs: Long,
    val idleMs: Long,
)

internal data class HeadTripDetail(
    val name: String,
    val km: Double,
    val snap: JSONObject?,
    val track: List<Pair<Double, Double>>,
)

internal class HeadLink(raw: String) {
    private val root: String
    private val key: String

    init {
        val text = raw.trim()
        root = text.substringBefore("?").trimEnd('/')
        key = text.substringAfter("?", "")
            .split("&")
            .firstOrNull { it.substringBefore("=") == "k" }
            ?.substringAfter("=")
            .orEmpty()
    }

    fun ping() {
        get("/v1/ping")
    }

    fun sendRoute(json: String) {
        exchange("PUT", "/v1/route", json)
    }

    fun trips(): List<HeadTrip> {
        val root = JSONObject(get("/v1/trips"))
        val arr = root.optJSONArray("trips") ?: return emptyList()
        return (0 until arr.length()).map { index ->
            val item = arr.getJSONObject(index)
            HeadTrip(
                id = item.optLong("id"),
                name = item.optString("name"),
                km = item.optDouble("km"),
                startedAt = item.optLong("startedAt"),
                endedAt = item.optLong("endedAt"),
                batteryKwh = item.optNullable("batteryKwh"),
                fuelL = item.optNullable("fuelL"),
                socStart = item.optNullable("socStart"),
                socNow = item.optNullable("socNow"),
                driveMs = item.optLong("driveMs"),
                idleMs = item.optLong("idleMs"),
            )
        }
    }

    fun trip(id: Long): HeadTripDetail {
        val root = JSONObject(get("/v1/trips/$id"))
        val trackJson = root.optJSONArray("track")
        val track = ArrayList<Pair<Double, Double>>()
        if (trackJson != null) {
            for (i in 0 until trackJson.length()) {
                val point = trackJson.optJSONObject(i) ?: continue
                track += point.optDouble("lat") to point.optDouble("lon")
            }
        }
        val snap = if (root.isNull("snap")) null else root.optJSONObject("snap")
        return HeadTripDetail(
            name = root.optString("name"),
            km = root.optDouble("km"),
            snap = snap,
            track = track,
        )
    }

    private fun get(path: String): String = exchange("GET", path, null)

    private fun exchange(method: String, path: String, body: String?): String {
        if (!root.startsWith("http://") && !root.startsWith("https://")) {
            throw IllegalArgumentException("Нужен адрес с головы, он в QR")
        }
        val url = URL("$root$path" + if (key.isBlank()) "" else "?k=$key")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 6000
            readTimeout = 12000
            setRequestProperty("X-Icar-Key", key)
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(text).optString("error") }.getOrNull()
                throw IllegalStateException(message?.ifBlank { null } ?: "Голова ответила $code")
            }
            return text
        } finally {
            connection.disconnect()
        }
    }
}

private fun JSONObject.optNullable(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    return optDouble(key)
}
