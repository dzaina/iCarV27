package dev.icarv27.dash

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class TelemetrySessionFile(
    val name: String,
    val bytes: Long,
    val mtimeMs: Long,
    val active: Boolean,
) {
    fun sizeLabel(): String {
        val n = bytes.toDouble()
        return when {
            n < 1024 -> "${n.toInt()} Б"
            n < 1024 * 1024 -> String.format(Locale.US, "%.1f КБ", n / 1024.0)
            else -> String.format(Locale.US, "%.2f МБ", n / (1024.0 * 1024.0))
        }
    }
}

/**
 * JSONL-лог телеметрии: одна строка = одно событие со временем.
 *
 * Поля времени на каждой записи:
 * - `ts` — unix ms
 * - `time` — локальное ISO `yyyy-MM-dd'T'HH:mm:ss.SSS`
 * - `timeUtc` — то же в UTC с суффиксом Z
 * - `elapsedMs` — мс от session_start
 * - `seq` — порядковый номер в файле
 * - `msg` — короткая человекочитаемая строка для глаза
 *
 * Когда файл достигает [MAX_FILE_BYTES], он закрывается (`session_end`, reason `rotate`)
 * и запись без остановки продолжается в новом jsonl. У каждого куска свой `session_start`.
 */
class TelemetryRecorder(private val context: Context) {
    private val lock = Any()
    private val active = AtomicBoolean(false)
    private val lines = AtomicLong(0)
    private var file: File? = null
    private var stream: FileOutputStream? = null
    private var sessionStartMs: Long = 0L
    private var sessionReason: String = "manual"
    private var part: Int = 1
    private val lastProp = HashMap<String, String>()
    private var lastDashFingerprint: String? = null
    /** VIN машины — в session_start / session_resume и при появлении во время записи. */
    private var vehicleVin: String? = null

    fun currentVin(): String? = synchronized(lock) { vehicleVin }

    fun setVehicleVin(raw: String?) {
        synchronized(lock) {
            val next = VehicleIdentity.remember(raw) ?: return
            if (next == vehicleVin) return
            vehicleVin = next
            if (active.get()) {
                writeEvent(
                    JSONObject().put("type", "vehicle_vin").put("vin", next),
                    msg = "vin $next",
                )
            }
        }
    }

    private val localFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US).apply {
        timeZone = TimeZone.getDefault()
    }
    private val utcFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    val isRecording: Boolean get() = active.get()
    val fileSizeBytes: Long get() = synchronized(lock) { file?.length() ?: 0L }
    val lineCount: Long get() = lines.get()
    val currentFile: File? get() = synchronized(lock) { file }

    private fun telemetryDir(): File = File(context.filesDir, "telemetry").apply { mkdirs() }

    fun listSessions(): List<TelemetrySessionFile> {
        synchronized(lock) {
            val activeName = file?.name
            return telemetryDir().listFiles()
                ?.filter { it.isFile && it.name.endsWith(".jsonl") }
                ?.sortedByDescending { it.lastModified() }
                ?.map {
                    TelemetrySessionFile(
                        name = it.name,
                        bytes = it.length(),
                        mtimeMs = it.lastModified(),
                        active = it.name == activeName && active.get(),
                    )
                }
                .orEmpty()
        }
    }

    fun totalBytes(): Long = listSessions().sumOf { it.bytes }

    /** Файл сессии для проигрывания. Активный поток сначала сбрасывается на диск. */
    fun sessionFile(name: String): File? = prepareUpload(name)?.first

    /**
     * Файл и его длина на момент отправки. Активный поток сначала сбрасывается на диск.
     * Длина фиксируется: растущая запись не дописывается в уже начатый POST.
     */
    fun prepareUpload(name: String): Pair<File, Long>? {
        synchronized(lock) {
            val safe = File(name).name
            if (safe.isEmpty() || safe != name || !safe.endsWith(".jsonl")) return null
            val target = File(telemetryDir(), safe)
            if (!target.isFile) return null
            if (active.get() && file?.absolutePath == target.absolutePath) {
                try {
                    stream?.flush()
                } catch (_: Throwable) {
                }
            }
            return target to target.length()
        }
    }

    /**
     * Удаляет файл. Активную запись можно удалить только с [allowActive]=true —
     * тогда запись останавливается и файл стирается.
     */
    fun deleteSession(name: String, allowActive: Boolean = false): Boolean {
        synchronized(lock) {
            val safe = File(name).name
            val target = File(telemetryDir(), safe)
            if (!target.exists() || !target.isFile) return false
            val isActiveFile = active.get() && file?.absolutePath == target.absolutePath
            if (isActiveFile) {
                if (!allowActive) return false
                writeEvent(
                    JSONObject()
                        .put("type", "session_end")
                        .put("reason", "deleted")
                        .put("lines", lines.get())
                        .put("bytes", file?.length() ?: 0L),
                    msg = "session end (deleted)",
                )
                try {
                    stream?.flush()
                    stream?.close()
                } catch (_: Throwable) {
                }
                stream = null
                file = null
                active.set(false)
            }
            return target.delete()
        }
    }

    /** Удаляет все jsonl, кроме текущего активного (если запись идёт). */
    fun deleteInactiveSessions(): Int {
        synchronized(lock) {
            val activePath = if (active.get()) file?.absolutePath else null
            var deleted = 0
            telemetryDir().listFiles()
                ?.filter { it.isFile && it.name.endsWith(".jsonl") }
                ?.forEach { f ->
                    if (activePath != null && f.absolutePath == activePath) return@forEach
                    if (f.delete()) deleted++
                }
            return deleted
        }
    }

    fun start(reason: String = "manual"): File {
        synchronized(lock) {
            if (active.get()) return file!!
            sessionReason = reason
            part = 1
            return openFile(reason = reason, rotatedFrom = null)
        }
    }

    /** Новый jsonl. Вызывается только под [lock]. */
    private fun openFile(reason: String, rotatedFrom: String?): File {
        val f = uniqueSessionFile(telemetryDir())
        val out = FileOutputStream(f, true)
        file = f
        stream = out
        lines.set(0)
        lastProp.clear()
        lastDashFingerprint = null
        sessionStartMs = System.currentTimeMillis()
        active.set(true)
        val (code, name) = AppUpdater.currentVersion(context)
        if (vehicleVin == null) vehicleVin = VehicleIdentity.vin()
        val event = JSONObject()
            .put("type", "session_start")
            .put("reason", reason)
            .put("appVersion", name)
            .put("appCode", code)
            .put("device", Build.DEVICE)
            .put("model", Build.MODEL)
            .put("manufacturer", Build.MANUFACTURER)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("tz", TimeZone.getDefault().id)
        vehicleVin?.let { event.put("vin", it) }
        if (rotatedFrom != null) {
            event.put("rotatedFrom", rotatedFrom)
            event.put("part", part)
            event.put("originReason", sessionReason)
        }
        val vinBit = vehicleVin?.let { " vin=$it" }.orEmpty()
        val msg = if (rotatedFrom == null) {
            "session start ($reason) app=$name ($code) device=${Build.DEVICE}$vinBit"
        } else {
            "session rotate part=$part from=$rotatedFrom app=$name ($code)$vinBit"
        }
        writeEvent(event, msg = msg)
        return f
    }

    private fun uniqueSessionFile(dir: File): File {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        var candidate = File(dir, "session-$stamp.jsonl")
        var n = 2
        while (candidate.exists()) {
            candidate = File(dir, "session-$stamp-$n.jsonl")
            n++
        }
        return candidate
    }

    /**
     * Если текущий файл уже достиг [MAX_FILE_BYTES], закрывает его и открывает следующий.
     * Запись при этом не останавливается. Вызывается только под [lock].
     */
    private fun rotateIfNeeded(upcomingBytes: Long) {
        val current = file ?: return
        if (!active.get() || stream == null) return
        val len = current.length()
        val alreadyFull = len >= MAX_FILE_BYTES
        // Строка крупнее лимита остаётся целиком: jsonl нельзя резать посередине.
        val wouldFill = upcomingBytes < MAX_FILE_BYTES &&
            len > 0L &&
            len + upcomingBytes >= MAX_FILE_BYTES
        if (!alreadyFull && !wouldFill) return
        val previousName = current.name
        val closedLines = lines.get()
        val closedBytes = current.length()
        writeEvent(
            JSONObject()
                .put("type", "session_end")
                .put("reason", "rotate")
                .put("lines", closedLines)
                .put("bytes", closedBytes),
            msg = "session rotate lines=$closedLines bytes=$closedBytes",
        )
        try {
            stream?.flush()
            stream?.close()
        } catch (_: Throwable) {
        }
        stream = null
        file = null
        active.set(false)
        part += 1
        openFile(reason = "rotate", rotatedFrom = previousName)
    }

    /** Продолжает уже существующий jsonl после перезапуска головы в середине замера. */
    fun continueSession(name: String): File? {
        synchronized(lock) {
            if (active.get()) return file
            val safe = File(name).name
            if (safe.isEmpty() || safe != name || !safe.endsWith(".jsonl")) return null
            val target = File(telemetryDir(), safe)
            if (!target.isFile) return null
            file = target
            stream = FileOutputStream(target, true)
            active.set(true)
            sessionReason = "resume"
            sessionStartMs = System.currentTimeMillis()
            lines.set(0)
            lastProp.clear()
            lastDashFingerprint = null
            if (vehicleVin == null) vehicleVin = VehicleIdentity.vin()
            val resume = JSONObject().put("type", "session_resume")
            vehicleVin?.let { resume.put("vin", it) }
            val vinBit = vehicleVin?.let { " vin=$it" }.orEmpty()
            writeEvent(resume, msg = "session resume$vinBit")
            return target
        }
    }

    /** Точки GPS файла в порядке записи. */
    fun readTrack(name: String): List<Pair<Double, Double>> {
        val target = sessionFile(name) ?: return emptyList()
        val points = ArrayList<Pair<Double, Double>>()
        target.bufferedReader().useLines { rows ->
            rows.forEach { line ->
                val o = runCatching { JSONObject(line) }.getOrNull() ?: return@forEach
                if (o.optString("type") != "gps") return@forEach
                if (!o.has("lat") || !o.has("lon") || o.isNull("lat") || o.isNull("lon")) return@forEach
                points.add(o.getDouble("lat") to o.getDouble("lon"))
            }
        }
        return points
    }

    fun stop(reason: String = "manual") {
        synchronized(lock) {
            if (!active.get()) return
            writeEvent(
                JSONObject()
                    .put("type", "session_end")
                    .put("reason", reason)
                    .put("lines", lines.get())
                    .put("bytes", file?.length() ?: 0L),
                msg = "session end ($reason) lines=${lines.get()} bytes=${file?.length() ?: 0L}",
            )
            try {
                stream?.flush()
                stream?.close()
            } catch (_: Throwable) {
            }
            stream = null
            active.set(false)
        }
    }

    fun append(event: JSONObject, msg: String? = null) {
        synchronized(lock) {
            if (!active.get()) return
            writeEvent(event, msg)
        }
    }

    fun appendProp(
        id: Int,
        name: String?,
        area: Int,
        value: Any?,
        status: Int? = null,
        source: String = "car_property",
        onlyIfChanged: Boolean = true,
    ) {
        synchronized(lock) {
            if (!active.get()) return
            val key = "$source:$id:$area"
            val rendered = renderValue(value)
            val prev = lastProp[key]
            if (onlyIfChanged && prev != null && prev == rendered) return
            val label = name ?: ("0x" + Integer.toHexString(id))
            val o = JSONObject()
                .put("type", "prop")
                .put("source", source)
                .put("id", id)
                .put("idHex", "0x" + Integer.toHexString(id))
                .put("area", area)
                .put("name", label)
                .put("value", toJsonValue(value))
            if (status != null) o.put("status", status)
            if (prev != null) o.put("prev", tryParseJsonish(prev))
            val change = if (prev == null) "first" else "$prev → $rendered"
            writeEvent(
                o,
                msg = "prop $label area=$area $change",
            )
            lastProp[key] = rendered
        }
    }

    fun appendProbe(ok: Boolean, message: String, extra: JSONObject? = null) {
        val o = JSONObject()
            .put("type", "probe")
            .put("ok", ok)
            .put("message", message)
        if (extra != null) {
            val keys = extra.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                o.put(k, extra.get(k))
            }
        }
        append(o, msg = "probe ${if (ok) "ok" else "fail"}: $message")
    }

    fun appendDashSnapshot(state: DashState, reason: String = "poll") {
        synchronized(lock) {
            if (!active.get()) return
            val tpmsFp = TpmsWheel.entries.joinToString(",") { w ->
                val r = state.tpms.wheels[w]
                "${w.name}:${r?.pressureBar}:${r?.tempC}"
            }
            val fp = listOf(
                state.mode?.name,
                state.batterySoc,
                state.batteryKwh,
                state.batteryRangeKm,
                state.fuelLiters,
                state.fuelPercent,
                state.fuelRangeKm,
                state.totalRangeKm,
                state.chargeKw,
                state.chargeCurrentA,
                state.chargeVoltageV,
                state.chargeMinutesLeft,
                state.chargeLimitPercent,
                state.generationKw,
                state.regenKw,
                state.consumptionKw,
                state.batteryKw,
                state.batteryTempMin,
                state.batteryTempAvg,
                state.batteryTempMax,
                state.iceTempC,
                state.motorFrontTempC,
                state.motorRearTempC,
                state.generatorTempC,
                state.iceRpm,
                state.motorFrontRpm,
                state.motorRearRpm,
                state.online,
                state.gear,
                state.cabinTempC,
                state.outdoorTempC,
                state.steerWheelAngle,
                state.energyModeCode,
                state.recoveryLevel,
                state.driveStyleCode,
                state.driveModeCode,
                state.chargeStatus,
                state.cabinHeatOn,
                state.odometerKm,
                state.tripKm,
                state.vehicleMake,
                state.vehicleModel,
                state.sandboxVhal,
                state.vehicleLinkNote,
                tpmsFp,
            ).joinToString("|")
            if (fp == lastDashFingerprint) return
            val o = JSONObject()
                .put("type", "dash_snapshot")
                .put("reason", reason)
                .put("online", state.online)
                .put("sandboxVhal", state.sandboxVhal)
            putNullable(o, "mode", state.mode?.name)
            putNullable(o, "batterySoc", state.batterySoc)
            putNullable(o, "batteryKwh", state.batteryKwh)
            putNullable(o, "batteryRangeKm", state.batteryRangeKm)
            putNullable(o, "fuelLiters", state.fuelLiters)
            putNullable(o, "fuelPercent", state.fuelPercent)
            putNullable(o, "fuelRangeKm", state.fuelRangeKm)
            putNullable(o, "totalRangeKm", state.totalRangeKm)
            putNullable(o, "chargeKw", state.chargeKw)
            putNullable(o, "chargeCurrentA", state.chargeCurrentA)
            putNullable(o, "chargeVoltageV", state.chargeVoltageV)
            putNullable(o, "chargeMinutesLeft", state.chargeMinutesLeft)
            putNullable(o, "chargeLimitPercent", state.chargeLimitPercent)
            putNullable(o, "chargeStatus", state.chargeStatus)
            putNullable(o, "gear", state.gear)
            putNullable(o, "cabinTempC", state.cabinTempC)
            putNullable(o, "outdoorTempC", state.outdoorTempC)
            putNullable(o, "steerWheelAngle", state.steerWheelAngle)
            putNullable(o, "energyModeCode", state.energyModeCode)
            putNullable(o, "recoveryLevel", state.recoveryLevel)
            putNullable(o, "driveStyleCode", state.driveStyleCode)
            putNullable(o, "driveModeCode", state.driveModeCode)
            putNullable(o, "cabinHeatOn", state.cabinHeatOn)
            putNullable(o, "odometerKm", state.odometerKm)
            putNullable(o, "tripKm", state.tripKm)
            putNullable(o, "generationKw", state.generationKw)
            putNullable(o, "regenKw", state.regenKw)
            putNullable(o, "consumptionKw", state.consumptionKw)
            putNullable(o, "batteryKw", state.batteryKw)
            putNullable(o, "batteryTempMin", state.batteryTempMin)
            putNullable(o, "batteryTempAvg", state.batteryTempAvg)
            putNullable(o, "batteryTempMax", state.batteryTempMax)
            putNullable(o, "iceTempC", state.iceTempC)
            putNullable(o, "motorFrontTempC", state.motorFrontTempC)
            putNullable(o, "motorRearTempC", state.motorRearTempC)
            putNullable(o, "generatorTempC", state.generatorTempC)
            putNullable(o, "iceRpm", state.iceRpm)
            putNullable(o, "motorFrontRpm", state.motorFrontRpm)
            putNullable(o, "motorRearRpm", state.motorRearRpm)
            putNullable(o, "vehicleMake", state.vehicleMake)
            putNullable(o, "vehicleModel", state.vehicleModel)
            putNullable(o, "vehicleLinkNote", state.vehicleLinkNote)
            o.put("tpms", tpmsToJson(state.tpms))
            writeEvent(
                o,
                msg = "dash[$reason] gear=${state.gear ?: "—"} soc=${state.batterySoc ?: "—"} " +
                    "ev=${state.batteryRangeKm ?: "—"} fuelKm=${state.fuelRangeKm ?: "—"} " +
                    "odo=${state.odometerKm ?: "—"} cabin=${state.cabinTempC ?: "—"} " +
                    "out=${state.outdoorTempC ?: "—"} charge=${state.chargeStatus ?: "—"}",
            )
            lastDashFingerprint = fp
        }
    }

    /**
     * Полный снимок сырых functionId→value от Landmark Adapter (один JSON-объект).
     * Пишется при любом изменении набора значений.
     */
    fun appendAdapterSnapshot(
        functions: Map<Int, Any?>,
        statuses: Map<Int, Int> = emptyMap(),
        names: Map<Int, String> = emptyMap(),
    ) {
        synchronized(lock) {
            if (!active.get()) return
            val sortedIds = functions.keys.sorted()
            val fp = sortedIds.joinToString(";") { id ->
                "$id=${renderValue(functions[id])}|${statuses[id] ?: ""}"
            }
            val key = "adapter_snapshot"
            val prev = lastProp[key]
            if (prev != null && prev == fp) return
            val values = JSONObject()
            val meta = JSONObject()
            for (id in sortedIds) {
                val hex = "0x" + Integer.toHexString(id)
                val label = names[id] ?: hex
                values.put(label, toJsonValue(functions[id]))
                val m = JSONObject()
                    .put("id", id)
                    .put("idHex", hex)
                statuses[id]?.let { m.put("status", it) }
                names[id]?.let { m.put("name", it) }
                meta.put(hex, m)
            }
            writeEvent(
                JSONObject()
                    .put("type", "adapter_snapshot")
                    .put("count", sortedIds.size)
                    .put("values", values)
                    .put("meta", meta),
                msg = "adapter_snapshot count=${sortedIds.size}",
            )
            lastProp[key] = fp
        }
    }

    fun formatSize(): String {
        val n = fileSizeBytes.toDouble()
        return when {
            n < 1024 -> "${n.toInt()} Б"
            n < 1024 * 1024 -> String.format(Locale.US, "%.1f КБ", n / 1024.0)
            else -> String.format(Locale.US, "%.2f МБ", n / (1024.0 * 1024.0))
        }
    }

    private fun writeEvent(obj: JSONObject, msg: String?) {
        val type = obj.optString("type")
        if (type != "session_end" && type != "session_start") {
            val upcoming = (obj.toString() + (msg ?: "")).toByteArray(Charsets.UTF_8).size + 256L
            rotateIfNeeded(upcoming)
        }
        val now = System.currentTimeMillis()
        val seq = lines.incrementAndGet()
        if (!obj.has("ts")) obj.put("ts", now)
        val eventTs = obj.optLong("ts", now)
        obj.put("time", localFmt.format(Date(eventTs)))
        obj.put("timeUtc", utcFmt.format(Date(eventTs)))
        obj.put("elapsedMs", (eventTs - sessionStartMs).coerceAtLeast(0L))
        obj.put("seq", seq)
        if (msg != null) obj.put("msg", msg)
        else if (!obj.has("msg")) {
            obj.put("msg", obj.optString("type", "event"))
        }
        val out = stream ?: return
        out.write((obj.toString() + "\n").toByteArray(Charsets.UTF_8))
        out.flush()
    }

    private fun renderValue(value: Any?): String = when (value) {
        null -> "null"
        is Float, is Double -> String.format(Locale.US, "%.4f", (value as Number).toDouble())
        is FloatArray -> value.joinToString(",", "[", "]") { String.format(Locale.US, "%.4f", it) }
        is IntArray -> value.joinToString(",", "[", "]")
        is Array<*> -> value.joinToString(",", "[", "]") { renderValue(it) }
        is List<*> -> value.joinToString(",", "[", "]") { renderValue(it) }
        else -> value.toString()
    }

    private fun tryParseJsonish(raw: String): Any {
        if (raw == "null") return JSONObject.NULL
        raw.toLongOrNull()?.let { return it }
        raw.toDoubleOrNull()?.let { return it }
        if (raw == "true" || raw == "false") return raw.toBoolean()
        return raw
    }

    private fun toJsonValue(value: Any?): Any {
        return when (value) {
            null -> JSONObject.NULL
            is Float, is Double, is Int, is Long, is Boolean, is String -> value
            is FloatArray -> JSONArray(value.toList())
            is IntArray -> JSONArray(value.toList())
            is Array<*> -> JSONArray(value.map { toJsonValue(it) })
            is List<*> -> JSONArray(value.map { toJsonValue(it) })
            else -> value.toString()
        }
    }

    private fun putNullable(o: JSONObject, key: String, value: Any?) {
        o.put(key, value ?: JSONObject.NULL)
    }

    private fun tpmsToJson(tpms: TpmsSnapshot): JSONObject {
        val wheels = JSONObject()
        for (w in TpmsWheel.entries) {
            val r = tpms.wheels[w]
            wheels.put(
                w.name.lowercase(Locale.US),
                JSONObject()
                    .put("pressure", r?.pressureBar ?: JSONObject.NULL)
                    .put("tempC", r?.tempC ?: JSONObject.NULL)
                    .put("updatedAtMillis", r?.updatedAtMillis ?: 0L),
            )
        }
        return JSONObject()
            .put("wheels", wheels)
            .put("recommendedFrontBar", tpms.recommendedFrontBar)
            .put("recommendedRearBar", tpms.recommendedRearBar)
    }

    companion object {
        /** Порог ротации: 10 МиБ. Следующее событие уходит уже в новый файл. */
        const val MAX_FILE_BYTES = 10L * 1024L * 1024L
    }
}
