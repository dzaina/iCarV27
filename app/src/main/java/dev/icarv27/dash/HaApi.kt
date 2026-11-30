package dev.icarv27.dash

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class HaEntity(
    val entityId: String,
    val name: String,
    val state: String,
    val domain: String = entityId.substringBefore('.', missingDelimiterValue = ""),
    val icon: String? = null,
) {
    val on: Boolean
        get() = state.equals("on", true) || state.equals("open", true) || state.equals("unlocked", true)

    val actionable: Boolean
        get() = domain in ACTIONABLE_DOMAINS

    val stateLabel: String
        get() = when {
            domain in setOf("script", "scene", "button") -> "запуск"
            state.equals("unavailable", true) -> "нет связи"
            state.equals("unknown", true) -> "—"
            on -> "вкл"
            state.equals("off", true) || state.equals("closed", true) -> "выкл"
            else -> state.take(18)
        }

    companion object {
        val ACTIONABLE_DOMAINS = setOf(
            "light", "switch", "script", "scene", "button",
            "input_boolean", "fan", "cover", "lock",
        )
    }
}

/**
 * REST-клиент Home Assistant: каталог сущностей и вызов действий.
 */
object HaApi {
    sealed class Result<out T> {
        data class Ok<T>(val value: T) : Result<T>()
        data class Error(val message: String) : Result<Nothing>()
    }

    suspend fun listActionable(
        baseUrl: String,
        token: String,
        onTraffic: TrafficSink? = null,
    ): Result<List<HaEntity>> = withContext(Dispatchers.IO) {
        when (val raw = getStates(baseUrl, token, onTraffic)) {
            is Result.Error -> raw
            is Result.Ok -> {
                val list = raw.value
                    .filter { it.actionable && !isNoise(it) }
                    .sortedWith(
                        compareBy<HaEntity> { it.state.equals("unavailable", true) }
                            .thenBy { it.domain }
                            .thenBy { it.name.lowercase() },
                    )
                Result.Ok(list)
            }
        }
    }

    suspend fun statesFor(
        baseUrl: String,
        token: String,
        entityIds: Collection<String>,
        onTraffic: TrafficSink? = null,
    ): Result<Map<String, HaEntity>> = withContext(Dispatchers.IO) {
        if (entityIds.isEmpty()) return@withContext Result.Ok(emptyMap())
        when (val raw = getStates(baseUrl, token, onTraffic)) {
            is Result.Error -> raw
            is Result.Ok -> {
                val want = entityIds.toSet()
                Result.Ok(raw.value.filter { it.entityId in want }.associateBy { it.entityId })
            }
        }
    }

    /**
     * Нажатие карточки: toggle для on/off сущностей, turn_on/press для script/scene/button.
     */
    suspend fun activate(
        baseUrl: String,
        token: String,
        entity: HaEntity,
        onTraffic: TrafficSink? = null,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank() || token.isBlank()) {
            return@withContext Result.Error("Нет URL/токена HA")
        }
        val root = baseUrl.trimEnd('/')
        try {
            val (path, body) = when (entity.domain) {
                "light", "switch", "fan", "input_boolean" ->
                    "${entity.domain}/toggle" to JSONObject().put("entity_id", entity.entityId)
                "cover" ->
                    "cover/toggle" to JSONObject().put("entity_id", entity.entityId)
                "lock" ->
                    (if (entity.on) "lock/lock" else "lock/unlock") to
                        JSONObject().put("entity_id", entity.entityId)
                "script" ->
                    "script/turn_on" to JSONObject().put("entity_id", entity.entityId)
                "scene" ->
                    "scene/turn_on" to JSONObject().put("entity_id", entity.entityId)
                "button" ->
                    "button/press" to JSONObject().put("entity_id", entity.entityId)
                else -> return@withContext Result.Error("Домен ${entity.domain} не поддерживается")
            }
            postService(root, token, path, body, onTraffic)
            Result.Ok(Unit)
        } catch (t: Throwable) {
            Result.Error(t.message ?: t.javaClass.simpleName)
        }
    }

    private fun getStates(
        baseUrl: String,
        token: String,
        onTraffic: TrafficSink?,
    ): Result<List<HaEntity>> {
        if (baseUrl.isBlank()) return Result.Error("URL пуст")
        if (token.isBlank()) return Result.Error("Нет токена")
        return try {
            val root = baseUrl.trimEnd('/')
            val conn = (URL("$root/api/states").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 10_000
                requestMethod = "GET"
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
            }
            val code = conn.responseCode
            val bytes = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.readBytes() ?: ByteArray(0)
            onTraffic?.invoke(0L, bytes.size.toLong())
            conn.disconnect()
            if (code !in 200..299) {
                return Result.Error("HTTP $code")
            }
            val arr = JSONArray(bytes.toString(Charsets.UTF_8))
            val out = ArrayList<HaEntity>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("entity_id")
                if (id.isBlank()) continue
                val attrs = o.optJSONObject("attributes") ?: JSONObject()
                val name = attrs.optString("friendly_name").ifBlank { id.substringAfter('.') }
                out += HaEntity(
                    entityId = id,
                    name = name,
                    state = o.optString("state", "unknown"),
                    icon = attrs.optString("icon").ifBlank { null },
                )
            }
            Result.Ok(out)
        } catch (t: Throwable) {
            Result.Error(t.message ?: t.javaClass.simpleName)
        }
    }

    private fun postService(
        root: String,
        token: String,
        path: String,
        body: JSONObject,
        onTraffic: TrafficSink?,
    ) {
        val payload = body.toString().toByteArray(Charsets.UTF_8)
        val conn = (URL("$root/api/services/$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 4_000
            readTimeout = 8_000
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

    private fun isNoise(e: HaEntity): Boolean {
        val id = e.entityId.lowercase()
        val name = e.name.lowercase()
        if (e.domain == "button" && ("identify" in id || "идентификац" in name)) return true
        if (id.startsWith("switch.x40_ultra_complete_")) return true
        if (id.startsWith("button.x40_ultra_complete_")) return true
        return false
    }
}
