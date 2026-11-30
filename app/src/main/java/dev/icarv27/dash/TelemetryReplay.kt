package dev.icarv27.dash

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream

internal sealed class ReplayEvent(val t: Long, val seq: Int) {
    class LandmarkPut(t: Long, seq: Int, val id: Int, val value: Any?) : ReplayEvent(t, seq)
    class LandmarkReplace(t: Long, seq: Int, val values: Map<Int, Any?>) : ReplayEvent(t, seq)
    class CarPut(t: Long, seq: Int, val id: Int, val area: Int, val value: Any?) : ReplayEvent(t, seq)
}

internal class ParsedReplay(
    val name: String,
    val events: List<ReplayEvent>,
    val t0: Long,
    val t1: Long,
)

/**
 * Читает jsonl, который пишет [TelemetryRecorder]: prop, adapter_snapshot.
 * Снимок dash_snapshot — уже посчитанный старый экран, его не подмешиваем:
 * цифры заново собирает [LandmarkSignals.build].
 */
internal object TelemetryReplay {
    fun parse(file: File): ParsedReplay = file.inputStream().use { parse(it, file.name) }

    fun parse(input: InputStream, name: String): ParsedReplay {
        val events = ArrayList<ReplayEvent>(2048)
        input.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed[0] != '{') return@forEach
                val obj = try {
                    JSONObject(trimmed)
                } catch (_: Throwable) {
                    return@forEach
                }
                val t = obj.optLong("ts", -1L)
                if (t < 0L) return@forEach
                val seq = obj.optInt("seq", events.size)
                when (obj.optString("type")) {
                    "prop" -> {
                        val id = (obj.opt("id") as? Number)?.toInt() ?: return@forEach
                        val area = obj.optInt("area", 0)
                        val value = jsonAny(obj, "value")
                        when (obj.optString("source")) {
                            "adapter" -> events += ReplayEvent.LandmarkPut(t, seq, id, value)
                            "car_property" -> events += ReplayEvent.CarPut(t, seq, id, area, value)
                        }
                    }
                    "adapter_snapshot" -> {
                        val values = snapshotValues(obj)
                        if (values.isNotEmpty()) events += ReplayEvent.LandmarkReplace(t, seq, values)
                    }
                }
            }
        }
        events.sortWith(compareBy({ it.t }, { it.seq }))
        val t0 = events.firstOrNull()?.t ?: 0L
        val t1 = events.lastOrNull()?.t ?: t0
        return ParsedReplay(name, events, t0, t1)
    }

    private fun snapshotValues(obj: JSONObject): Map<Int, Any?> {
        val values = obj.optJSONObject("values") ?: return emptyMap()
        val out = HashMap<Int, Any?>()
        val meta = obj.optJSONObject("meta")
        if (meta != null) {
            val keys = meta.keys()
            while (keys.hasNext()) {
                val entry = meta.optJSONObject(keys.next()) ?: continue
                val name = entry.optString("name")
                val id = entry.optInt("id", 0)
                if (name.isNotEmpty() && id != 0 && values.has(name)) {
                    out[id] = jsonAny(values, name)
                }
            }
        }
        val names = values.keys()
        while (names.hasNext()) {
            val name = names.next()
            val id = LandmarkSignals.nameToId[name] ?: continue
            if (id !in out && values.has(name)) out[id] = jsonAny(values, name)
        }
        return out
    }

    private fun jsonAny(obj: JSONObject, key: String): Any? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return unwrap(obj.get(key))
    }

    private fun unwrap(value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> null
        is JSONArray -> List(value.length()) { index -> unwrap(value.get(index)) }
        else -> value
    }
}
