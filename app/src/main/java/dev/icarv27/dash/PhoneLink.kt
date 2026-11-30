package dev.icarv27.dash

import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.Charset

/**
 * Локальный HTTP на голове для телефона в той же Wi‑Fi.
 * QR ведёт сюда: страница в браузере + JSON API (поездки, планы, телеметрия).
 */
internal class PhoneLink(
    private val token: String,
    private val pageHtml: () -> String,
    private val live: () -> String,
    private val onRoute: (String) -> String,
    private val routes: () -> String,
    private val deleteRoute: (String) -> Boolean,
    private val trips: () -> String,
    private val trip: (Long) -> String?,
    private val route: () -> String?,
    private val onNote: (String) -> Unit,
) {
    private var server: ServerSocket? = null
    @Volatile private var thread: Thread? = null

    fun start() {
        if (thread != null) return
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(PORT))
        server = socket
        thread = Thread({
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                Thread { serve(client) }.apply { isDaemon = true }.start()
            }
        }, "phone-link").apply {
            isDaemon = true
            start()
        }
        onNote("Слушаю порт $PORT · страница для браузера")
    }

    fun stop() {
        try {
            server?.close()
        } catch (_: Exception) {
        }
        server = null
        thread = null
    }

    private fun serve(client: Socket) {
        client.soTimeout = 12_000
        try {
            client.use { sock ->
                val input = sock.getInputStream()
                val opened = readHeader(input) ?: return
                val (head, leftover) = opened
                val request = head.lineSequence().firstOrNull().orEmpty()
                val parts = request.split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val target = parts[1]
                val path = target.substringBefore("?")
                val key = queryValue(target.substringAfter("?", ""), "k")
                    ?: headerValue(head, "X-Icar-Key")
                if (key != token) {
                    if (wantsHtml(method, path, head)) {
                        write(sock, 401, "text/html; charset=utf-8", HTML_DENY.toByteArray(Charsets.UTF_8))
                    } else {
                        writeJson(sock, 401, """{"error":"ключ"}""")
                    }
                    return
                }
                val length = headerValue(head, "Content-Length")?.toIntOrNull() ?: 0
                val body = readBody(input, leftover, length)
                when {
                    method == "GET" && (path == "/" || path == "/index.html") -> {
                        onNote("Телефон открыл страницу")
                        write(sock, 200, "text/html; charset=utf-8", pageHtml().toByteArray(Charsets.UTF_8))
                    }
                    else -> {
                        val (code, json) = dispatch(method, path, body)
                        writeJson(sock, code, json)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun wantsHtml(method: String, path: String, head: String): Boolean {
        if (method != "GET") return false
        if (path == "/" || path == "/index.html") return true
        val accept = headerValue(head, "Accept").orEmpty()
        return accept.contains("text/html")
    }

    private fun dispatch(method: String, path: String, body: String): Pair<Int, String> {
        return when {
            method == "GET" && path == "/v1/ping" -> {
                onNote("Телефон на связи")
                200 to """{"ok":true}"""
            }
            method == "GET" && path == "/v1/live" -> {
                200 to live()
            }
            method == "GET" && path == "/v1/trips" -> {
                onNote("Телефон смотрит поездки")
                200 to trips()
            }
            method == "GET" && path.startsWith("/v1/trips/") -> {
                val id = path.removePrefix("/v1/trips/").toLongOrNull()
                val found = id?.let { trip(it) }
                if (found == null) 404 to """{"error":"нет поездки"}""" else 200 to found
            }
            method == "GET" && path == "/v1/routes" -> {
                200 to routes()
            }
            method == "DELETE" && path.startsWith("/v1/routes/") -> {
                val id = path.removePrefix("/v1/routes/").trim('/')
                if (id.isBlank()) {
                    404 to """{"error":"нет плана"}"""
                } else if (deleteRoute(id)) {
                    onNote("План удалён с телефона")
                    200 to """{"ok":true}"""
                } else {
                    404 to """{"error":"нет плана"}"""
                }
            }
            method == "GET" && path == "/v1/route" -> {
                val raw = route()
                if (raw == null) 404 to """{"error":"нет плана"}""" else 200 to raw
            }
            method == "PUT" && path == "/v1/route" -> {
                if (body.length > 1_000_000) {
                    413 to """{"error":"большой файл"}"""
                } else {
                    val note = onRoute(body)
                    onNote(note)
                    200 to """{"ok":true,"note":${org.json.JSONObject.quote(note)}}"""
                }
            }
            else -> 404 to """{"error":"нет"}"""
        }
    }

    private fun writeJson(sock: Socket, code: Int, json: String) {
        write(sock, code, "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
    }

    private fun write(sock: Socket, code: Int, contentType: String, bytes: ByteArray) {
        val reason = when (code) {
            200 -> "OK"
            401 -> "Unauthorized"
            404 -> "Not Found"
            413 -> "Payload Too Large"
            else -> "Error"
        }
        val head =
            "HTTP/1.1 $code $reason\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n\r\n"
        val out = sock.getOutputStream()
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    companion object {
        const val PORT = 8766

        private val HTML_DENY = """
            <!DOCTYPE html><html lang="ru"><meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width, initial-scale=1"/>
            <title>iCAR</title>
            <body style="font-family:sans-serif;background:#0b0f14;color:#f8fafc;padding:24px">
            <h1>Нужен ключ</h1>
            <p style="color:#94a3b8">Откройте ссылку из QR в Настройках головы — в той же Wi‑Fi сети.</p>
            </body></html>
        """.trimIndent()

        fun lanIp(): String? {
            val found = ArrayList<String>()
            val faces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (face in faces) {
                if (!face.isUp || face.isLoopback) continue
                for (addr in face.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (host.startsWith("127.")) continue
                        found += host
                    }
                }
            }
            return found.firstOrNull { it.startsWith("192.168.") }
                ?: found.firstOrNull { it.startsWith("10.") }
                ?: found.firstOrNull()
        }
    }
}

private fun readHeader(input: java.io.InputStream): Pair<String, ByteArray>? {
    val buf = ByteArrayOutputStream()
    val one = ByteArray(1)
    while (buf.size() < 16_000) {
        if (input.read(one) < 0) break
        buf.write(one)
        val bytes = buf.toByteArray()
        val end = indexOf(bytes, HEADER_END)
        if (end >= 0) {
            val text = bytes.copyOfRange(0, end).toString(Charsets.ISO_8859_1)
            val rest = bytes.copyOfRange(end + HEADER_END.size, bytes.size)
            return text to rest
        }
    }
    return null
}

private fun readBody(input: java.io.InputStream, leftover: ByteArray, length: Int): String {
    if (length <= 0) return ""
    val all = ByteArray(length)
    var filled = leftover.size.coerceAtMost(length)
    leftover.copyInto(all, endIndex = filled)
    while (filled < length) {
        val n = input.read(all, filled, length - filled)
        if (n < 0) break
        filled += n
    }
    return all.toString(Charset.forName("UTF-8"))
}

private fun headerValue(head: String, name: String): String? {
    val prefix = name.lowercase()
    return head.lineSequence()
        .firstOrNull { it.lowercase().startsWith("$prefix:") }
        ?.substringAfter(":")
        ?.trim()
}

private fun queryValue(query: String, name: String): String? =
    query.split("&").firstOrNull { it.substringBefore("=") == name }?.substringAfter("=", "")

private fun indexOf(data: ByteArray, needle: ByteArray): Int {
    if (needle.isEmpty() || data.size < needle.size) return -1
    for (i in 0..data.size - needle.size) {
        var ok = true
        for (j in needle.indices) {
            if (data[i + j] != needle[j]) {
                ok = false
                break
            }
        }
        if (ok) return i
    }
    return -1
}

private val HEADER_END = byteArrayOf(13, 10, 13, 10)
