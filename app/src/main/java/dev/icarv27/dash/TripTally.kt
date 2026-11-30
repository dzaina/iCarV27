package dev.icarv27.dash

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Одна зарядка внутри нашего замера. disconnectedAt == null — кабель ещё подключён. */
internal data class ChargeMark(
    val connectedAt: Long,
    val disconnectedAt: Long?,
    val socStart: Float?,
    val socEnd: Float?,
    val addedPercent: Float?,
    val addedKwh: Float?,
)

/** Долив бензина, подтверждённый люком 0xA427 открыт → закрыт. */
internal data class RefuelMark(
    val at: Long,
    val addedL: Float,
)

/**
 * Сводка нашего замера. Пока [active], цифры живые.
 * Киловатт-часы батареи — процент на 34,2. Доли круга — отдельные поля.
 */
internal data class TripSnap(
    val active: Boolean = false,
    val startedAt: Long = 0L,
    val endedAt: Long = 0L,
    val km: Float = 0f,
    val driveMs: Long = 0L,
    val idleMs: Long = 0L,
    val socStart: Float? = null,
    val socNow: Float? = null,
    val fuelStartL: Float? = null,
    val fuelNowL: Float? = null,
    val fuelUsedL: Float = 0f,
    val batterySpentKwh: Float = 0f,
    val regenKwh: Float = 0f,
    val driveKwh: Float = 0f,
    val airKwh: Float = 0f,
    val otherKwh: Float = 0f,
    val avgOutdoorC: Float? = null,
    val avgCabinC: Float? = null,
    val maxAccel: Float? = null,
    val accelFromSpeed: Boolean = false,
    val driveModeCode: Int? = null,
    /** FUNCTION_ENGERY_MODE 0xA1F7 — как «Тип работы» на Состоянии. */
    val energyModeCode: Int? = null,
    val recoveryLevel: Int? = null,
    val startLat: Double? = null,
    val startLon: Double? = null,
    val endLat: Double? = null,
    val endLon: Double? = null,
    val fileName: String? = null,
    val charges: List<ChargeMark> = emptyList(),
    val refuels: List<RefuelMark> = emptyList(),
) {
    val totalMs: Long get() = driveMs + idleMs

    /** Километры на всё время замера, включая простой. */
    val avgKmh: Float?
        get() {
            if (totalMs < 30_000L || km < 0.05f) return null
            val speed = km / (totalMs / 3_600_000f)
            return speed.takeIf { it in 0f..200f }
        }

    val kwhStart: Float? get() = socStart?.let { it / 100f * DashState.PackKwhFallback }
    val kwhNow: Float? get() = socNow?.let { it / 100f * DashState.PackKwhFallback }

    fun toJson(): JSONObject = JSONObject()
        .put("active", active)
        .put("startedAt", startedAt)
        .put("endedAt", endedAt)
        .put("km", km.toDouble())
        .put("driveMs", driveMs)
        .put("idleMs", idleMs)
        .put("socStart", socStart.num())
        .put("socNow", socNow.num())
        .put("fuelStartL", fuelStartL.num())
        .put("fuelNowL", fuelNowL.num())
        .put("fuelUsedL", fuelUsedL.toDouble())
        .put("batterySpentKwh", batterySpentKwh.toDouble())
        .put("regenKwh", regenKwh.toDouble())
        .put("driveKwh", driveKwh.toDouble())
        .put("airKwh", airKwh.toDouble())
        .put("otherKwh", otherKwh.toDouble())
        .put("avgOutdoorC", avgOutdoorC.num())
        .put("avgCabinC", avgCabinC.num())
        .put("maxAccel", maxAccel.num())
        .put("accelFromSpeed", accelFromSpeed)
        .put("driveModeCode", driveModeCode ?: JSONObject.NULL)
        .put("energyModeCode", energyModeCode ?: JSONObject.NULL)
        .put("recoveryLevel", recoveryLevel ?: JSONObject.NULL)
        .put("startLat", startLat.dnum())
        .put("startLon", startLon.dnum())
        .put("endLat", endLat.dnum())
        .put("endLon", endLon.dnum())
        .put("fileName", fileName ?: JSONObject.NULL)
        .put("charges", JSONArray().apply { charges.forEach { put(it.toJson()) } })
        .put("refuels", JSONArray().apply { refuels.forEach { put(it.toJson()) } })

    companion object {
        fun fromJson(o: JSONObject): TripSnap = TripSnap(
            active = o.optBoolean("active"),
            startedAt = o.optLong("startedAt"),
            endedAt = o.optLong("endedAt"),
            km = o.optDouble("km").toFloat(),
            driveMs = o.optLong("driveMs"),
            idleMs = o.optLong("idleMs"),
            socStart = o.optFloat("socStart"),
            socNow = o.optFloat("socNow"),
            fuelStartL = o.optFloat("fuelStartL"),
            fuelNowL = o.optFloat("fuelNowL"),
            fuelUsedL = o.optDouble("fuelUsedL").toFloat(),
            batterySpentKwh = o.optDouble("batterySpentKwh").toFloat(),
            regenKwh = o.optDouble("regenKwh").toFloat(),
            driveKwh = o.optDouble("driveKwh").toFloat(),
            airKwh = o.optDouble("airKwh").toFloat(),
            otherKwh = o.optDouble("otherKwh").toFloat(),
            avgOutdoorC = o.optFloat("avgOutdoorC"),
            avgCabinC = o.optFloat("avgCabinC"),
            maxAccel = o.optFloat("maxAccel"),
            accelFromSpeed = o.optBoolean("accelFromSpeed"),
            driveModeCode = if (o.has("driveModeCode") && !o.isNull("driveModeCode")) o.optInt("driveModeCode") else null,
            energyModeCode = if (o.has("energyModeCode") && !o.isNull("energyModeCode")) o.optInt("energyModeCode") else null,
            recoveryLevel = if (o.has("recoveryLevel") && !o.isNull("recoveryLevel")) o.optInt("recoveryLevel") else null,
            startLat = o.optDoubleOrNull("startLat"),
            startLon = o.optDoubleOrNull("startLon"),
            endLat = o.optDoubleOrNull("endLat"),
            endLon = o.optDoubleOrNull("endLon"),
            fileName = o.optString("fileName").takeIf { it.isNotBlank() && !o.isNull("fileName") },
            charges = o.optJSONArray("charges").toItems { chargeFromJson(it) },
            refuels = o.optJSONArray("refuels").toItems { refuelFromJson(it) },
        )
    }
}

/**
 * Копит наш замер между «Замерить пробег» и «Стоп замер».
 * В пути — скорость больше 5 км/ч и пауза короче двух минут.
 * Всё остальное время, включая сон головы, идёт в простой.
 */
internal class TripTally {
    var driveMs = 0L
    var idleMs = 0L
    var regenKwh = 0.0
    var fuelUsedL = 0f
    var batterySpentKwh = 0f
    var fileName: String? = null
    var startLat: Double? = null
    var startLon: Double? = null
    var endLat: Double? = null
    var endLon: Double? = null

    private var lastMs = 0L
    private var lastSpeed: Float? = null
    private var lastFuel: Float? = null
    private var lastSoc: Float? = null
    private var sawLongAccel = false
    private var maxAccel: Float? = null
    private var accelFromSpeed = false
    private var outdoorSum = 0.0
    private var outdoorN = 0
    private var cabinSum = 0.0
    private var cabinN = 0
    private var capOpen = false
    private var fuelAtCapOpen: Float? = null
    private var plugged = false
    private var openCharge: ChargeMark? = null
    private val charges = mutableListOf<ChargeMark>()
    private val refuels = mutableListOf<RefuelMark>()
    /** Доминирующий FUNCTION_ENGERY_MODE за замер. */
    private val energyModeMs = HashMap<Int, Long>()
    /** Доминирующий FUNCTION_DRIVE_MODE за замер. */
    private val driveModeMs = HashMap<Int, Long>()
    private val recoveryMs = HashMap<Int, Long>()

    fun reset() {
        driveMs = 0L
        idleMs = 0L
        regenKwh = 0.0
        fuelUsedL = 0f
        batterySpentKwh = 0f
        fileName = null
        startLat = null
        startLon = null
        endLat = null
        endLon = null
        lastMs = 0L
        lastSpeed = null
        lastFuel = null
        lastSoc = null
        sawLongAccel = false
        maxAccel = null
        accelFromSpeed = false
        outdoorSum = 0.0
        outdoorN = 0
        cabinSum = 0.0
        cabinN = 0
        capOpen = false
        fuelAtCapOpen = null
        plugged = false
        openCharge = null
        charges.clear()
        refuels.clear()
        energyModeMs.clear()
        driveModeMs.clear()
        recoveryMs.clear()
    }

    fun onGps(lat: Double, lon: Double) {
        if (startLat == null) {
            startLat = lat
            startLon = lon
        }
        endLat = lat
        endLon = lon
    }

    fun onSample(dash: DashState, now: Long) {
        val dt = if (lastMs > 0L) now - lastMs else 0L
        if (dt in 1L..WEEK_MS) {
            val speed = dash.speedKmh
            val moving = speed != null && speed > 5f && dt <= GAP_MS
            if (moving) driveMs += dt else idleMs += dt
            val regen = dash.regenKw
            if (regen != null && regen > 0.05f && dt <= GAP_MS) {
                regenKwh += regen * (dt / 3_600_000.0)
            }
            if (dt <= GAP_MS) {
                dash.energyModeCode?.let { energyModeMs[it] = (energyModeMs[it] ?: 0L) + dt }
                dash.driveModeCode?.let { driveModeMs[it] = (driveModeMs[it] ?: 0L) + dt }
                dash.recoveryLevel?.let { recoveryMs[it] = (recoveryMs[it] ?: 0L) + dt }
            }
            noteAccel(dash.longAccel, speed, dt)
            lastSpeed = speed ?: lastSpeed
        }
        dash.outdoorTempC?.let {
            outdoorSum += it
            outdoorN++
        }
        dash.cabinTempC?.let {
            cabinSum += it
            cabinN++
        }
        noteFuel(dash, now)
        noteCharge(dash, now)
        lastMs = now
    }

    fun snapshot(
        active: Boolean,
        startedAt: Long,
        endedAt: Long,
        km: Float,
        socStart: Float?,
        socNow: Float?,
        fuelStart: Float?,
        driveKwh: Float,
        airKwh: Float,
        otherKwh: Float,
    ): TripSnap {
        val open = openCharge
        val allCharges = if (open == null) charges.toList() else charges + open
        return TripSnap(
            active = active,
            startedAt = startedAt,
            endedAt = endedAt,
            km = km,
            driveMs = driveMs,
            idleMs = idleMs,
            socStart = socStart,
            socNow = socNow ?: lastSoc,
            fuelStartL = fuelStart,
            fuelNowL = lastFuel,
            fuelUsedL = fuelUsedL,
            batterySpentKwh = batterySpentKwh,
            regenKwh = regenKwh.toFloat(),
            driveKwh = driveKwh,
            airKwh = airKwh,
            otherKwh = otherKwh,
            avgOutdoorC = if (outdoorN > 0) (outdoorSum / outdoorN).toFloat() else null,
            avgCabinC = if (cabinN > 0) (cabinSum / cabinN).toFloat() else null,
            maxAccel = maxAccel,
            accelFromSpeed = accelFromSpeed && !sawLongAccel,
            driveModeCode = driveModeMs.maxByOrNull { it.value }?.key,
            energyModeCode = energyModeMs.maxByOrNull { it.value }?.key,
            recoveryLevel = recoveryMs.maxByOrNull { it.value }?.key,
            startLat = startLat,
            startLon = startLon,
            endLat = endLat,
            endLon = endLon,
            fileName = fileName,
            charges = allCharges,
            refuels = refuels.toList(),
        )
    }

    fun toJson(): JSONObject = JSONObject()
        .put("driveMs", driveMs)
        .put("idleMs", idleMs)
        .put("regenKwh", regenKwh)
        .put("fuelUsedL", fuelUsedL.toDouble())
        .put("batterySpentKwh", batterySpentKwh.toDouble())
        .put("fileName", fileName ?: JSONObject.NULL)
        .put("startLat", startLat.dnum())
        .put("startLon", startLon.dnum())
        .put("endLat", endLat.dnum())
        .put("endLon", endLon.dnum())
        .put("lastMs", lastMs)
        .put("lastSpeed", lastSpeed.num())
        .put("lastFuel", lastFuel.num())
        .put("lastSoc", lastSoc.num())
        .put("sawLongAccel", sawLongAccel)
        .put("maxAccel", maxAccel.num())
        .put("accelFromSpeed", accelFromSpeed)
        .put("outdoorSum", outdoorSum)
        .put("outdoorN", outdoorN)
        .put("cabinSum", cabinSum)
        .put("cabinN", cabinN)
        .put("capOpen", capOpen)
        .put("fuelAtCapOpen", fuelAtCapOpen.num())
        .put("plugged", plugged)
        .put("openCharge", openCharge?.toJson() ?: JSONObject.NULL)
        .put("charges", JSONArray().apply { charges.forEach { put(it.toJson()) } })
        .put("refuels", JSONArray().apply { refuels.forEach { put(it.toJson()) } })
        .put("energyModeMs", JSONObject().apply { energyModeMs.forEach { (k, v) -> put(k.toString(), v) } })
        // Старый ключ modeMs = энергорежим; читаем при restore для совместимости.
        .put("modeMs", JSONObject().apply { energyModeMs.forEach { (k, v) -> put(k.toString(), v) } })
        .put("driveModeMs", JSONObject().apply { driveModeMs.forEach { (k, v) -> put(k.toString(), v) } })
        .put("recoveryMs", JSONObject().apply { recoveryMs.forEach { (k, v) -> put(k.toString(), v) } })

    fun restore(raw: String?) {
        reset()
        val o = raw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
        driveMs = o.optLong("driveMs")
        idleMs = o.optLong("idleMs")
        regenKwh = o.optDouble("regenKwh")
        fuelUsedL = o.optDouble("fuelUsedL").toFloat()
        batterySpentKwh = o.optDouble("batterySpentKwh").toFloat()
        fileName = o.optString("fileName").takeIf { it.isNotBlank() && !o.isNull("fileName") }
        startLat = o.optDoubleOrNull("startLat")
        startLon = o.optDoubleOrNull("startLon")
        endLat = o.optDoubleOrNull("endLat")
        endLon = o.optDoubleOrNull("endLon")
        lastMs = o.optLong("lastMs")
        lastSpeed = o.optFloat("lastSpeed")
        lastFuel = o.optFloat("lastFuel")
        lastSoc = o.optFloat("lastSoc")
        sawLongAccel = o.optBoolean("sawLongAccel")
        maxAccel = o.optFloat("maxAccel")
        accelFromSpeed = o.optBoolean("accelFromSpeed")
        outdoorSum = o.optDouble("outdoorSum")
        outdoorN = o.optInt("outdoorN")
        cabinSum = o.optDouble("cabinSum")
        cabinN = o.optInt("cabinN")
        capOpen = o.optBoolean("capOpen")
        fuelAtCapOpen = o.optFloat("fuelAtCapOpen")
        plugged = o.optBoolean("plugged")
        if (o.has("openCharge") && !o.isNull("openCharge")) {
            openCharge = chargeFromJson(o.getJSONObject("openCharge"))
        }
        o.optJSONArray("charges")?.let { array ->
            for (i in 0 until array.length()) charges.add(chargeFromJson(array.getJSONObject(i)))
        }
        o.optJSONArray("refuels")?.let { array ->
            for (i in 0 until array.length()) refuels.add(refuelFromJson(array.getJSONObject(i)))
        }
        val energyBlob = o.optJSONObject("energyModeMs") ?: o.optJSONObject("modeMs")
        energyBlob?.let { obj ->
            obj.keys().forEach { key -> energyModeMs[key.toInt()] = obj.optLong(key) }
        }
        o.optJSONObject("driveModeMs")?.let { obj ->
            obj.keys().forEach { key -> driveModeMs[key.toInt()] = obj.optLong(key) }
        }
        o.optJSONObject("recoveryMs")?.let { obj ->
            obj.keys().forEach { key -> recoveryMs[key.toInt()] = obj.optLong(key) }
        }
    }

    private fun noteAccel(longAccel: Float?, speed: Float?, dt: Long) {
        if (longAccel != null && longAccel > 0.05f) {
            sawLongAccel = true
            accelFromSpeed = false
            if (maxAccel == null || longAccel > maxAccel!!) maxAccel = longAccel
            return
        }
        if (sawLongAccel || speed == null || lastSpeed == null || dt !in 400L..2_000L) return
        val gained = (speed - lastSpeed!!) / 3.6f / (dt / 1000f)
        if (gained > 0.3f && (maxAccel == null || gained > maxAccel!!)) {
            maxAccel = gained
            accelFromSpeed = true
        }
    }

    private fun noteFuel(dash: DashState, now: Long) {
        val fuel = dash.fuelLiters ?: return
        val open = dash.fuelCapOpen == true
        if (open && !capOpen) {
            capOpen = true
            fuelAtCapOpen = lastFuel ?: fuel
        }
        if (!open && capOpen) {
            val base = fuelAtCapOpen
            if (base != null && fuel - base > 0.4f) {
                refuels.add(RefuelMark(now, fuel - base))
            }
            capOpen = false
            fuelAtCapOpen = null
        }
        val prev = lastFuel
        if (prev != null && !capOpen && prev - fuel > 0.15f) {
            fuelUsedL += prev - fuel
        }
        lastFuel = fuel
    }

    private fun noteCharge(dash: DashState, now: Long) {
        val plug = dash.acChargerConnected == true || dash.dcChargerConnected == true
        val soc = dash.batterySoc
        if (plug && !plugged) {
            plugged = true
            openCharge = ChargeMark(now, null, soc, soc, null, null)
        } else if (plug) {
            val open = openCharge
            if (open != null) openCharge = open.copy(socEnd = soc ?: open.socEnd)
        } else if (!plug && plugged) {
            val open = openCharge
            if (open != null) charges.add(sealCharge(open, now, soc))
            openCharge = null
            plugged = false
        }
        val prev = lastSoc
        if (prev != null && soc != null && !plug && prev - soc > 0.05f) {
            batterySpentKwh += (prev - soc) / 100f * DashState.PackKwhFallback
        }
        if (soc != null) lastSoc = soc
    }

    private fun sealCharge(open: ChargeMark, now: Long, soc: Float?): ChargeMark {
        val end = soc ?: open.socEnd
        val added = if (open.socStart != null && end != null) (end - open.socStart).coerceAtLeast(0f) else null
        return open.copy(
            disconnectedAt = now,
            socEnd = end,
            addedPercent = added,
            addedKwh = added?.let { it / 100f * DashState.PackKwhFallback },
        )
    }

    private companion object {
        const val GAP_MS = 120_000L
        const val WEEK_MS = 7L * 24 * 3600_000
    }
}

private fun ChargeMark.toJson(): JSONObject = JSONObject()
    .put("connectedAt", connectedAt)
    .put("disconnectedAt", disconnectedAt ?: JSONObject.NULL)
    .put("socStart", socStart.num())
    .put("socEnd", socEnd.num())
    .put("addedPercent", addedPercent.num())
    .put("addedKwh", addedKwh.num())

private fun RefuelMark.toJson(): JSONObject = JSONObject()
    .put("at", at)
    .put("addedL", addedL.toDouble())

private fun chargeFromJson(o: JSONObject) = ChargeMark(
    connectedAt = o.optLong("connectedAt"),
    disconnectedAt = if (o.has("disconnectedAt") && !o.isNull("disconnectedAt")) o.optLong("disconnectedAt") else null,
    socStart = o.optFloat("socStart"),
    socEnd = o.optFloat("socEnd"),
    addedPercent = o.optFloat("addedPercent"),
    addedKwh = o.optFloat("addedKwh"),
)

private fun refuelFromJson(o: JSONObject) = RefuelMark(
    at = o.optLong("at"),
    addedL = o.optDouble("addedL").toFloat(),
)

private fun Float?.num(): Any = this?.toDouble() ?: JSONObject.NULL
private fun Double?.dnum(): Any = this ?: JSONObject.NULL

private fun JSONObject.optFloat(key: String): Float? {
    if (!has(key) || isNull(key)) return null
    return optDouble(key).toFloat()
}

private fun JSONObject.optDoubleOrNull(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    return optDouble(key)
}

private inline fun <T> JSONArray?.toItems(map: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    return buildList {
        for (i in 0 until length()) add(map(getJSONObject(i)))
    }
}

/** Время поездки: «1 ч 02 м». Если часов больше 24 — «2 д 5 ч 12 м». */
internal fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0 ч 0 м"
    val totalMin = ms / 60_000
    val totalH = totalMin / 60
    val m = totalMin % 60
    return if (totalH > 24) {
        val d = totalH / 24
        val h = totalH % 24
        "%d д %d ч %02d м".format(Locale.US, d, h, m)
    } else {
        "%d ч %02d м".format(Locale.US, totalH, m)
    }
}

internal fun formatCoord(lat: Double?, lon: Double?): String {
    if (lat == null || lon == null) return EmptyMark
    return String.format(Locale.US, "%.5f, %.5f", lat, lon)
}

internal fun formatClock(ms: Long): String =
    java.time.Instant.ofEpochMilli(ms)
        .atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm"))
