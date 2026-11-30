package dev.icarv27.dash

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Публикация снимка машины в Home Assistant через REST services
 * (helpers input_number / input_text / input_boolean).
 */
object HaPublisher {
    data class Snapshot(
        val atHome: Boolean,
        val publish: Boolean,
        val homeSsid: String,
        val batterySoc: Float?,
        val batteryRangeKm: Int?,
        val fuelLiters: Float?,
        val fuelPercent: Float?,
        val fuelRangeKm: Int?,
        val totalRangeKm: Int?,
        val batteryTempC: Float?,
        val cabinTempC: Float?,
        val gear: String?,
        val chargeStatus: String?,
        val chargeKw: Float?,
        val chargeCurrentA: Float?,
        val chargeVoltageV: Float?,
        val cabinHeat: Boolean,
    )

    sealed class Result {
        data object Ok : Result()
        data class Error(val message: String) : Result()
    }

    suspend fun probe(baseUrl: String, token: String, onTraffic: TrafficSink? = null): Result =
        withContext(Dispatchers.IO) {
            if (baseUrl.isBlank()) return@withContext Result.Error("URL пуст")
            if (token.isBlank()) return@withContext Result.Error("Нет токена")
            try {
                val root = baseUrl.trimEnd('/')
                val conn = (URL("$root/api/").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4_000
                    readTimeout = 4_000
                    requestMethod = "GET"
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Content-Type", "application/json")
                }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.readBytes() ?: ByteArray(0)
                onTraffic?.invoke(0L, body.size.toLong())
                conn.disconnect()
                if (code in 200..299) Result.Ok
                else Result.Error("HTTP $code")
            } catch (t: Throwable) {
                Result.Error(t.message ?: t.javaClass.simpleName)
            }
        }

    suspend fun publish(
        baseUrl: String,
        token: String,
        snap: Snapshot,
        onTraffic: TrafficSink? = null,
    ): Result = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext Result.Error("URL пуст")
        if (token.isBlank()) return@withContext Result.Error("Нет токена")
        val root = baseUrl.trimEnd('/')
        try {
            fun bool(entity: String, on: Boolean) {
                runCatching {
                    service(
                        root, token,
                        if (on) "input_boolean/turn_on" else "input_boolean/turn_off",
                        JSONObject().put("entity_id", entity),
                        onTraffic,
                    )
                }.getOrElse { throw it }
            }
            fun number(entity: String, value: Double?) {
                if (value == null) return
                // Неизвестные helpers не рвут весь снимок (новые сущности могут ещё не существовать).
                runCatching {
                    service(
                        root, token, "input_number/set_value",
                        JSONObject().put("entity_id", entity).put("value", value),
                        onTraffic,
                    )
                }
            }
            fun text(entity: String, value: String?) {
                if (value == null) return
                runCatching {
                    service(
                        root, token, "input_text/set_value",
                        JSONObject().put("entity_id", entity).put("value", value.take(255)),
                        onTraffic,
                    )
                }.getOrElse { throw it }
            }

            bool("input_boolean.icar_at_home", snap.atHome)
            bool("input_boolean.icar_ha_publish", snap.publish)
            bool("input_boolean.icar_cabin_heat", snap.cabinHeat)
            text("input_text.icar_home_ssid", snap.homeSsid.ifBlank { "—" })
            number("input_number.icar_battery_soc", snap.batterySoc?.toDouble())
            number("input_number.icar_fuel_liters", snap.fuelLiters?.toDouble())
            number("input_number.icar_fuel_percent", snap.fuelPercent?.toDouble())
            number("input_number.icar_battery_temp", snap.batteryTempC?.toDouble())
            number("input_number.icar_range_total", snap.totalRangeKm?.toDouble())
            number("input_number.icar_range_ev", snap.batteryRangeKm?.toDouble())
            number("input_number.icar_range_fuel", snap.fuelRangeKm?.toDouble())
            number("input_number.icar_cabin_temp", snap.cabinTempC?.toDouble())
            number("input_number.icar_charge_kw", snap.chargeKw?.toDouble())
            number("input_number.icar_charge_a", snap.chargeCurrentA?.toDouble())
            number("input_number.icar_charge_v", snap.chargeVoltageV?.toDouble())
            text("input_text.icar_gear", snap.gear ?: "—")
            text("input_text.icar_charge_status", snap.chargeStatus ?: "—")
            Result.Ok
        } catch (t: Throwable) {
            Result.Error(t.message ?: t.javaClass.simpleName)
        }
    }

    private fun service(
        root: String,
        token: String,
        path: String,
        body: JSONObject,
        onTraffic: TrafficSink?,
    ) {
        val payload = body.toString().toByteArray(Charsets.UTF_8)
        val conn = (URL("$root/api/services/$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 4_000
            readTimeout = 6_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Content-Length", payload.size.toString())
        }
        conn.outputStream.use { it.write(payload) }
        val code = conn.responseCode
        val resp = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.readBytes() ?: ByteArray(0)
        onTraffic?.invoke(payload.size.toLong(), resp.size.toLong())
        conn.disconnect()
        if (code !in 200..299) {
            throw IllegalStateException("$path → HTTP $code ${resp.toString(Charsets.UTF_8).take(120)}")
        }
    }
}
