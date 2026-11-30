package dev.icarv27.dash

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Наборы сцен по цвету кузова.
 * В APK лежат все цвета (`assets/cards`). Пользователь может скрыть ненужные.
 * Скачанные с сервера перекрывают ассеты в `files/cards`.
 */
object CardPacks {
    fun ready(context: Context, color: BodyColor): Boolean =
        sceneCount(context, color) > 0

    fun sceneCount(context: Context, color: BodyColor): Int =
        DriveMode.entries.count { openScene(context, color, it) != null }

    fun localBytes(context: Context, color: BodyColor): Long =
        DriveMode.entries.sumOf { openScene(context, color, it)?.length() ?: 0L }

    /** Цвета, которые сейчас видны в настройках (не скрыты пользователем). */
    fun visibleColors(context: Context): List<BodyColor> {
        val hidden = hiddenSlugs(context)
        return BodyColor.entries.filter { it.slug !in hidden }
    }

    fun unusedCount(context: Context, keep: BodyColor): Int =
        visibleColors(context).count { it != keep }

    /** Скрывает остальные цвета и чистит их локальный кэш. Ассеты в APK остаются. */
    fun deleteUnused(context: Context, keep: BodyColor): Int {
        val hidden = hiddenSlugs(context).toMutableSet()
        var removed = 0
        for (color in BodyColor.entries) {
            if (color == keep) continue
            if (hidden.add(color.slug)) removed++
            val folder = dir(context, color)
            if (folder.isDirectory) folder.deleteRecursively()
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_HIDDEN, hidden)
            .apply()
        return removed
    }

    fun restoreHidden(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_HIDDEN)
            .apply()
    }

    fun sceneFile(context: Context, color: BodyColor, mode: DriveMode): File? {
        val cached = dir(context, color).resolve("${mode.fileKey}.jpg")
        if (cached.isFile && cached.length() > 0L) return cached
        ensureAsset(context, color, mode)
        return cached.takeIf { it.isFile && it.length() > 0L }
    }

    /** null — набора на сервере нет или индекс не прочитался. */
    fun remoteBytes(baseUrl: String, color: BodyColor, onTraffic: (Long) -> Unit): Long? {
        val pack = readIndex(baseUrl, onTraffic) ?: return null
        val files = pack.optJSONObject(color.slug)?.optJSONObject("files") ?: return null
        var total = 0L
        var any = false
        for (mode in DriveMode.entries) {
            if (!files.has(mode.fileKey)) continue
            val size = files.optLong(mode.fileKey, 0L)
            if (size <= 0L) continue
            total += size
            any = true
        }
        return total.takeIf { any }
    }

    /** Качает только те режимы, которые есть в индексе. Неполный набор тоже считается успехом. */
    fun download(context: Context, baseUrl: String, color: BodyColor, onTraffic: (Long) -> Unit): Boolean {
        val root = baseUrl.trimEnd('/')
        val files = readIndex(baseUrl, onTraffic)?.optJSONObject(color.slug)?.optJSONObject("files") ?: return false
        val folder = dir(context, color)
        folder.mkdirs()
        marker(context, color).delete()
        var got = 0
        for (mode in DriveMode.entries) {
            if (!files.has(mode.fileKey)) continue
            val dest = folder.resolve("${mode.fileKey}.jpg")
            val tmp = folder.resolve("${mode.fileKey}.jpg.part")
            if (!httpToFile("$root/cards/${color.slug}/${mode.fileKey}.jpg", tmp, onTraffic)) {
                tmp.delete()
                return false
            }
            if (tmp.length() <= 0L) {
                tmp.delete()
                return false
            }
            dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.delete()
                return false
            }
            got++
        }
        if (got == 0) return false
        marker(context, color).writeText(got.toString())
        return true
    }

    /** Распаковывает все цвета из APK в files — один раз при старте, без сети. */
    fun materializeBundled(context: Context) {
        for (color in BodyColor.entries) {
            for (mode in DriveMode.entries) {
                ensureAsset(context, color, mode)
            }
            if (sceneCount(context, color) > 0) {
                marker(context, color).writeText(sceneCount(context, color).toString())
            }
        }
    }

    private fun openScene(context: Context, color: BodyColor, mode: DriveMode): File? =
        sceneFile(context, color, mode)

    private fun ensureAsset(context: Context, color: BodyColor, mode: DriveMode) {
        val dest = dir(context, color).resolve("${mode.fileKey}.jpg")
        if (dest.isFile && dest.length() > 0L) return
        val assetPath = "cards/${color.slug}/${mode.fileKey}.jpg"
        try {
            context.assets.open(assetPath).use { input ->
                dest.parentFile?.mkdirs()
                val tmp = File(dest.absolutePath + ".part")
                tmp.outputStream().use { output -> input.copyTo(output) }
                if (tmp.length() <= 0L) {
                    tmp.delete()
                    return
                }
                dest.delete()
                tmp.renameTo(dest)
            }
        } catch (_: Exception) {
        }
    }

    private fun hiddenSlugs(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_HIDDEN, emptySet())
            ?.toSet()
            .orEmpty()

    private fun readIndex(baseUrl: String, onTraffic: (Long) -> Unit): JSONObject? {
        val root = baseUrl.trimEnd('/')
        if (root.isBlank()) return null
        val raw = httpText("$root/cards/index.json", onTraffic) ?: return null
        return try {
            JSONObject(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun httpText(url: String, onTraffic: (Long) -> Unit): String? {
        val conn = open(url) ?: return null
        return try {
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.readBytes()
            onTraffic(bytes.size.toLong())
            bytes.toString(Charsets.UTF_8)
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun httpToFile(url: String, dest: File, onTraffic: (Long) -> Unit): Boolean {
        val conn = open(url) ?: return false
        return try {
            if (conn.responseCode !in 200..299) return false
            dest.outputStream().use { out ->
                val buf = ByteArray(16 * 1024)
                var n = conn.inputStream.read(buf)
                var got = 0L
                while (n >= 0) {
                    if (n > 0) {
                        out.write(buf, 0, n)
                        got += n
                    }
                    n = conn.inputStream.read(buf)
                }
                onTraffic(got)
            }
            true
        } catch (_: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection? = try {
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }
    } catch (_: Exception) {
        null
    }

    private fun dir(context: Context, color: BodyColor): File =
        File(context.filesDir, "cards/${color.slug}")

    private fun marker(context: Context, color: BodyColor): File =
        dir(context, color).resolve(".ready")

    private const val PREFS = "icar_card_packs"
    private const val KEY_HIDDEN = "hidden_colors"
}
