package dev.icarv27.dash

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Планы маршрутов с телефона. Живут вне APK в `plans/planned-<vin>.json`,
 * чтобы обновление приложения и смена машины не смешивали поездки владельцев.
 */
internal data class StoredPlan(
    val id: String,
    val receivedAt: Long,
    val route: PlannedRoute,
    val payload: String,
)

internal object PlannedRoutesStore {
    private const val DIR = "plans"
    private const val FALLBACK = "planned-default.json"
    private const val LEGACY = "planned-route.json"

    fun load(context: Context, vin: String?): List<StoredPlan> {
        val file = fileFor(context, vin)
        if (file.isFile) {
            runCatching { return fromJson(file.readText()) }.getOrNull()?.let { return it }
        }
        if (vin != null) {
            val legacyVin = fileFor(context, null)
            if (legacyVin.isFile) {
                runCatching {
                    val migrated = fromJson(legacyVin.readText())
                    save(context, vin, migrated)
                    return migrated
                }
            }
        }
        val legacyRoot = File(context.filesDir, LEGACY)
        if (legacyRoot.isFile) {
            runCatching {
                val payload = legacyRoot.readText()
                val route = parsePlanned(payload)
                val one = listOf(
                    StoredPlan(
                        id = slugId(route.name),
                        receivedAt = legacyRoot.lastModified().coerceAtLeast(1L),
                        route = route,
                        payload = payload,
                    ),
                )
                save(context, vin, one)
                return one
            }
        }
        return emptyList()
    }

    fun save(context: Context, vin: String?, plans: List<StoredPlan>) {
        val file = fileFor(context, vin)
        file.parentFile?.mkdirs()
        file.writeText(toJson(plans))
    }

    /** Добавляет или заменяет план с тем же именем. Новые сверху. */
    fun upsert(context: Context, vin: String?, payload: String, route: PlannedRoute): List<StoredPlan> {
        val now = System.currentTimeMillis()
        val id = slugId(route.name)
        val current = load(context, vin).filterNot { it.id.equals(id, ignoreCase = true) ||
            it.route.name.equals(route.name, ignoreCase = true) }
        val next = listOf(
            StoredPlan(id = id, receivedAt = now, route = route, payload = payload),
        ) + current
        save(context, vin, next.take(20))
        return load(context, vin)
    }

    fun latestPayload(context: Context, vin: String?): String? =
        load(context, vin).firstOrNull()?.payload

    private fun fileFor(context: Context, vin: String?): File {
        val slug = VehicleIdentity.fileSlug(vin)
        val name = if (slug.isNullOrBlank()) FALLBACK else "planned-$slug.json"
        return File(context.filesDir, "$DIR/$name")
    }

    private fun slugId(name: String): String =
        name.trim().lowercase()
            .replace(Regex("[^a-z0-9а-яё]+"), "-")
            .trim('-')
            .ifBlank { "plan-${System.currentTimeMillis()}" }
            .take(48)

    private fun fromJson(raw: String): List<StoredPlan> {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("routes") ?: return emptyList()
        val out = ArrayList<StoredPlan>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val payload = when {
                item.has("payload") && item.get("payload") is JSONObject ->
                    item.getJSONObject("payload").toString()
                item.has("payload") -> item.optString("payload")
                else -> item.toString()
            }
            if (payload.isBlank()) continue
            val route = runCatching { parsePlanned(payload) }.getOrNull() ?: continue
            out += StoredPlan(
                id = item.optString("id").ifBlank { slugId(route.name) },
                receivedAt = item.optLong("receivedAt").takeIf { it > 0L }
                    ?: System.currentTimeMillis(),
                route = route,
                payload = payload,
            )
        }
        return out
    }

    private fun toJson(plans: List<StoredPlan>): String {
        val arr = JSONArray()
        plans.forEach { plan ->
            val payloadJson = runCatching { JSONObject(plan.payload) }.getOrNull()
            arr.put(
                JSONObject()
                    .put("id", plan.id)
                    .put("receivedAt", plan.receivedAt)
                    .put("name", plan.route.name)
                    .put("payload", payloadJson ?: plan.payload),
            )
        }
        return JSONObject().put("routes", arr).toString(2)
    }
}
