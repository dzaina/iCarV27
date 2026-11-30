package dev.icarv27.route

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.time.Instant

class RouteModel(app: Application) : AndroidViewModel(app) {
    var sheet by mutableStateOf<RouteSheet?>(null)
        private set
    var arrivals by mutableStateOf<List<Long?>>(emptyList())
        private set
    var now by mutableStateOf(System.currentTimeMillis())
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var externalLoads by mutableStateOf(0)
        private set
    var pendingHead by mutableStateOf<String?>(null)

    private var routeHash: String = ""

    val nextIndex: Int
        get() = arrivals.indexOfFirst { it == null }

    init {
        restore()
        viewModelScope.launch {
            while (isActive) {
                now = System.currentTimeMillis()
                delay(1_000)
            }
        }
    }

    fun loadUri(uri: Uri) {
        try {
            val text = readUri(uri)
            applyText(text)
            externalLoads += 1
        } catch (e: RouteFormatException) {
            error = e.message
        } catch (e: Exception) {
            error = e.message ?: "Не удалось прочитать файл"
        }
    }

    fun openPlanned(assetPath: String) {
        try {
            val bundled = RouteFile.parse(readAsset(assetPath))
            val current = sheet
            if (current != null && sameStops(current, bundled)) {
                val merged = current.copy(
                    points = current.points.zip(bundled.points).map { (live, source) ->
                        if (live.lat != null && live.lon != null) live
                        else live.copy(lat = source.lat, lon = source.lon)
                    },
                )
                if (merged != current) persist(merged, keepMarks = true)
                error = null
                return
            }
            applyText(RouteFile.write(bundled))
        } catch (e: RouteFormatException) {
            error = e.message
        } catch (e: Exception) {
            error = e.message ?: "Маршрут не открылся"
        }
    }

    fun arrive() {
        val index = nextIndex
        val current = sheet ?: return
        if (index !in current.points.indices) return
        val updated = arrivals.toMutableList()
        updated[index] = System.currentTimeMillis()
        arrivals = updated
        saveProgress()
    }

    fun skip(index: Int) {
        val current = sheet ?: return
        if (index !in current.points.indices || index >= arrivals.size) return
        if (arrivals[index] != null) return
        val updated = arrivals.toMutableList()
        updated[index] = MarkSkipped
        arrivals = updated
        saveProgress()
    }

    fun rescheduleStart(newStart: Instant) {
        val current = sheet ?: return
        val shifted = shiftRoute(current, newStart)
        val canonical = RouteFile.write(shifted)
        sheet = shifted
        routeHash = hash(canonical)
        File(filesDir(), "route.json").writeText(canonical)
        saveProgress()
        error = null
    }

    fun undo() {
        val index = arrivals.indexOfLast { it != null }
        if (index < 0) return
        val updated = arrivals.toMutableList()
        updated[index] = null
        arrivals = updated
        saveProgress()
    }

    fun resetMarks() {
        val current = sheet ?: return
        arrivals = List(current.points.size) { null }
        saveProgress()
    }

    private fun applyText(text: String) {
        val parsed = RouteFile.parse(text)
        val canonical = RouteFile.write(parsed)
        val hash = hash(canonical)
        val keep = hash == routeHash && arrivals.size == parsed.points.size
        sheet = parsed
        routeHash = hash
        if (!keep) arrivals = List(parsed.points.size) { null }
        File(filesDir(), "route.json").writeText(canonical)
        saveProgress()
        error = null
    }

    private fun restore() {
        val file = File(filesDir(), "route.json")
        if (!file.exists()) return
        val text = file.readText()
        val parsed = try {
            RouteFile.parse(text)
        } catch (e: Exception) {
            error = e.message ?: "Сохранённый лист не открылся"
            return
        }
        val hash = hash(text)
        val saved = readProgress()
        sheet = parsed
        routeHash = hash
        arrivals = if (saved != null && saved.first == hash && saved.second.size == parsed.points.size) {
            saved.second
        } else {
            List(parsed.points.size) { null }
        }
    }

    private fun saveProgress() {
        val root = JSONObject()
        root.put("hash", routeHash)
        val marks = JSONArray()
        for (mark in arrivals) {
            if (mark == null) marks.put(JSONObject.NULL) else marks.put(mark)
        }
        root.put("arrivals", marks)
        File(filesDir(), "progress.json").writeText(root.toString())
    }

    private fun readProgress(): Pair<String, List<Long?>>? {
        val file = File(filesDir(), "progress.json")
        if (!file.exists()) return null
        return try {
            val root = JSONObject(file.readText())
            val marks = root.optJSONArray("arrivals") ?: return null
            val list = ArrayList<Long?>(marks.length())
            for (i in 0 until marks.length()) {
                list += if (marks.isNull(i)) null else marks.getLong(i)
            }
            root.optString("hash") to list
        } catch (e: Exception) {
            null
        }
    }

    private fun readUri(uri: Uri): String {
        val stream = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: throw RouteFormatException("Файл не открылся")
        val bytes = stream.use { input ->
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                total += n
                if (total > 1_000_000) throw RouteFormatException("Файл больше 1 МБ")
                out.write(chunk, 0, n)
            }
            out.toByteArray()
        }
        if (bytes.isEmpty()) throw RouteFormatException("Файл пуст")
        return bytes.toString(Charsets.UTF_8)
    }

    private fun persist(updated: RouteSheet, keepMarks: Boolean) {
        val canonical = RouteFile.write(updated)
        sheet = updated
        routeHash = hash(canonical)
        if (!keepMarks || arrivals.size != updated.points.size) {
            arrivals = List(updated.points.size) { null }
        }
        File(filesDir(), "route.json").writeText(canonical)
        saveProgress()
        error = null
    }

    private fun sameStops(current: RouteSheet, bundled: RouteSheet): Boolean =
        current.name == bundled.name &&
            current.points.size == bundled.points.size &&
            current.points.zip(bundled.points).all { (live, source) ->
                live.name == source.name && live.kind == source.kind
            }

    private fun readAsset(assetPath: String): String =
        getApplication<Application>().assets.open(assetPath)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

    private fun filesDir(): File = getApplication<Application>().filesDir

    private fun hash(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
