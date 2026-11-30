package dev.icarv27.dash

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed class TelemetryUploadResult {
    data class Ok(val saved: String, val size: Long) : TelemetryUploadResult()
    data class Error(val message: String) : TelemetryUploadResult()
}

object TelemetryUploader {
    /**
     * Один файл, потоком. [bytes] — снимок длины: в кучу не читается весь jsonl.
     * Без [HttpURLConnection.setFixedLengthStreamingMode] стек буферизует тело POST целиком и на большом файле роняет процесс.
     */
    suspend fun upload(
        context: Context,
        baseUrl: String,
        file: File,
        bytes: Long = file.length(),
        tripName: String? = null,
        vin: String? = null,
        onTraffic: TrafficSink? = null,
    ): TelemetryUploadResult =
        withContext(Dispatchers.IO) {
            val root = baseUrl.trim().trimEnd('/')
            if (root.isEmpty()) return@withContext TelemetryUploadResult.Error("Сервер не задан")
            if (!file.isFile) return@withContext TelemetryUploadResult.Error("Файл не найден")
            if (bytes < 0L) return@withContext TelemetryUploadResult.Error("Некорректный размер файла")
            val vinHeader = VehicleIdentity.fileSlug(vin) ?: VehicleIdentity.fileSlug()
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$root/api/telemetry")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 180_000
                    requestMethod = "POST"
                    doOutput = true
                    useCaches = false
                    instanceFollowRedirects = false
                    setFixedLengthStreamingMode(bytes)
                    setRequestProperty("Content-Type", "application/octet-stream")
                    setRequestProperty("X-Filename", file.name)
                    setRequestProperty("X-Device", Build.DEVICE.replace(Regex("[^A-Za-z0-9._-]"), "_"))
                    setRequestProperty("X-App-Version", AppUpdater.currentVersion(context).second)
                    vinHeader?.let { setRequestProperty("X-Vin", it) }
                    tripName?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        setRequestProperty("X-Trip-Name", it)
                    }
                }
                conn.outputStream.use { output -> writeExact(file, output, bytes) }
                val code = conn.responseCode
                val bodyBytes = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.readLimited(MAX_RESPONSE_BYTES)
                    ?: ByteArray(0)
                onTraffic?.invoke(bytes, bodyBytes.size.toLong())
                val body = bodyBytes.toString(Charsets.UTF_8).trim()
                if (code !in 200..299) {
                    return@withContext TelemetryUploadResult.Error("HTTP $code ${body.take(300)}")
                }
                val json = JSONObject(body.ifBlank { "{}" })
                TelemetryUploadResult.Ok(
                    saved = json.optString("saved", file.name),
                    size = json.optLong("size", bytes),
                )
            } catch (t: Throwable) {
                val detail = t.message?.take(300) ?: t.javaClass.simpleName
                TelemetryUploadResult.Error(detail)
            } finally {
                conn?.disconnect()
            }
        }

    private fun writeExact(file: File, output: OutputStream, bytes: Long) {
        file.inputStream().use { input ->
            val buf = ByteArray(STREAM_BUFFER)
            var remaining = bytes
            while (remaining > 0L) {
                val want = minOf(buf.size.toLong(), remaining).toInt()
                val n = input.read(buf, 0, want)
                if (n < 0) break
                output.write(buf, 0, n)
                remaining -= n
            }
            output.flush()
            if (remaining != 0L) {
                throw IOException("Файл короче снимка, отправка прервана")
            }
        }
    }

    private fun InputStream.readLimited(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (total < max) {
            val n = read(buf, 0, minOf(buf.size, max - total))
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }

    private const val STREAM_BUFFER = 64 * 1024
    private const val MAX_RESPONSE_BYTES = 256 * 1024
}
