package dev.icarv27.dash

import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Подложка поездки. OSRM маршруты не рисует, только считает путь.
 * Картинка земли — тайлы OpenStreetMap, и только если голова в Wi‑Fi.
 */
internal data class OsmTile(val x: Int, val y: Int, val z: Int, val png: ByteArray)

@Composable
internal fun TripMap(
    points: List<Pair<Double, Double>>,
    online: Boolean,
    modifier: Modifier = Modifier,
) {
    var tiles by remember(points, online) { mutableStateOf<List<OsmTile>>(emptyList()) }
    var zoom by remember(points, online) { mutableStateOf(0) }
    var ready by remember(points, online) { mutableStateOf(false) }
    LaunchedEffect(points, online) {
        ready = false
        if (!online || points.size < 2) {
            tiles = emptyList()
            zoom = 0
            ready = true
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) { OsmBasemap.load(points) }
        zoom = loaded.first
        tiles = loaded.second
        ready = true
    }
    Column(modifier) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .weight(1f)
            .clip(RoundedCornerShape(12.dp)),
    ) {
        drawRect(ICarColors.CardSurfaceElevated)
        if (tiles.isEmpty() || zoom == 0) {
            drawSchematic(points)
            return@Canvas
        }
        val n = 1 shl zoom
        val minWx = points.minOf { mercX(it.second) } * n
        val maxWx = points.maxOf { mercX(it.second) } * n
        val minWy = points.minOf { mercY(it.first) } * n
        val maxWy = points.maxOf { mercY(it.first) } * n
        val spanX = (maxWx - minWx).toFloat().coerceAtLeast(0.02f)
        val spanY = (maxWy - minWy).toFloat().coerceAtLeast(0.02f)
        val scale = minOf(size.width / (spanX * 256f), size.height / (spanY * 256f)) * 0.82f
        val ox = (size.width - spanX * 256f * scale) / 2f
        val oy = (size.height - spanY * 256f * scale) / 2f
        fun screen(wx: Double, wy: Double) = Offset(
            ox + ((wx - minWx) * 256.0 * scale).toFloat(),
            oy + ((wy - minWy) * 256.0 * scale).toFloat(),
        )
        tiles.forEach { tile ->
            val bmp = BitmapFactory.decodeByteArray(tile.png, 0, tile.png.size) ?: return@forEach
            val at = screen(tile.x.toDouble(), tile.y.toDouble())
            val side = (256f * scale).roundToInt().coerceAtLeast(1)
            drawImage(
                bmp.asImageBitmap(),
                dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()),
                dstSize = IntSize(side, side),
                filterQuality = FilterQuality.Low,
            )
        }
        val path = Path()
        points.forEachIndexed { index, point ->
            val at = screen(mercX(point.second) * n, mercY(point.first) * n)
            if (index == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
        }
        drawPath(path, ICarColors.ConsumptionBlue, style = Stroke(width = 5f, cap = StrokeCap.Round))
        val start = screen(mercX(points.first().second) * n, mercY(points.first().first) * n)
        val end = screen(mercX(points.last().second) * n, mercY(points.last().first) * n)
        drawCircle(ICarColors.BatteryGreen, 8f, start)
        drawCircle(ICarColors.FuelOrange, 8f, end)
    }
        Text(
            when {
                points.size < 2 -> "Точек маршрута меньше двух"
                !online -> "Карта появится, когда голова в Wi‑Fi"
                !ready -> "Открываю карту…"
                tiles.isNotEmpty() -> "© OpenStreetMap"
                else -> "Подложка не открылась"
            },
            color = ICarColors.TextMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSchematic(points: List<Pair<Double, Double>>) {
    if (points.size < 2) return
    val minLat = points.minOf { it.first }
    val maxLat = points.maxOf { it.first }
    val minLon = points.minOf { it.second }
    val maxLon = points.maxOf { it.second }
    val latSpan = (maxLat - minLat).takeIf { it > 1e-6 } ?: 1e-6
    val lonSpan = (maxLon - minLon).takeIf { it > 1e-6 } ?: 1e-6
    fun xy(lat: Double, lon: Double) = Offset(
        ((lon - minLon) / lonSpan).toFloat() * size.width,
        (1f - ((lat - minLat) / latSpan).toFloat()) * size.height,
    )
    val path = Path()
    points.forEachIndexed { index, point ->
        val at = xy(point.first, point.second)
        if (index == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
    }
    drawPath(path, ICarColors.ConsumptionBlue, style = Stroke(width = 4f, cap = StrokeCap.Round))
    drawCircle(ICarColors.BatteryGreen, 8f, xy(points.first().first, points.first().second))
    drawCircle(ICarColors.FuelOrange, 8f, xy(points.last().first, points.last().second))
}

private object OsmBasemap {
    private const val AGENT = "icarv27-dash/1.3 (head unit)"
    private val cache = LinkedHashMap<String, ByteArray>()

    fun load(points: List<Pair<Double, Double>>): Pair<Int, List<OsmTile>> {
        val z = chooseZoom(points)
        val n = 1 shl z
        val xs = points.map { floor(mercX(it.second) * n).toInt() }
        val ys = points.map { floor(mercY(it.first) * n).toInt() }
        val tiles = mutableListOf<OsmTile>()
        for (x in xs.min()..xs.max()) {
            for (y in ys.min()..ys.max()) {
                if (tiles.size >= 12) return z to tiles
                val png = fetch(z, x, y) ?: continue
                tiles += OsmTile(x, y, z, png)
            }
        }
        return z to tiles
    }

    private fun chooseZoom(points: List<Pair<Double, Double>>): Int {
        val lonSpan = mercX(points.maxOf { it.second }) - mercX(points.minOf { it.second })
        val latSpan = mercY(points.minOf { it.first }) - mercY(points.maxOf { it.first })
        var z = 16
        while (z > 4) {
            val n = 1 shl z
            if (lonSpan * n <= 2.4 && latSpan * n <= 2.4) break
            z--
        }
        return z
    }

    private fun fetch(z: Int, x: Int, y: Int): ByteArray? {
        val key = "$z/$x/$y"
        cache[key]?.let { return it }
        val url = URL("https://tile.openstreetmap.org/$key.png")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 7000
            setRequestProperty("User-Agent", AGENT)
        }
        return try {
            val code = connection.responseCode
            if (code != 200) {
                Log.w("TripMap", "tile $key → $code")
                return null
            }
            val bytes = connection.inputStream.use { it.readBytes() }
            if (bytes.size < 32) return null
            synchronized(cache) {
                if (cache.size > 40) cache.remove(cache.keys.first())
                cache[key] = bytes
            }
            bytes
        } catch (error: Throwable) {
            Log.w("TripMap", "tile $key: ${error.javaClass.simpleName}")
            null
        } finally {
            connection.disconnect()
        }
    }
}

internal fun mercX(lon: Double): Double = (lon + 180.0) / 360.0

internal fun mercY(lat: Double): Double {
    val clamped = lat.coerceIn(-85.0, 85.0)
    val s = sin(clamped * PI / 180.0)
    return 0.5 - ln((1.0 + s) / (1.0 - s)) / (4.0 * PI)
}
