package dev.icarv27.dash

import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

private val ConsumptionColor = Color(0xFFEF4444)
private val RegenColor = Color(0xFF2EE59D)
private val GenerationColor = Color(0xFFF59E0B)
private val BatteryColor = Color(0xFF3B82F6)

@Composable
fun EnergyChart(
    history: List<PowerSample>,
    spanMinutes: Int,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val labelPx = with(density) { 11.sp.toPx() }
    val gutter = with(density) { 40.dp.toPx() }
    val top = with(density) { 12.dp.toPx() }
    val bottom = with(density) { 8.dp.toPx() }
    val strokePx = with(density) { 2.8.dp.toPx() }
    val font = remember {
        runCatching { context.resources.getFont(R.font.manrope_medium) }.getOrNull()
    }
    val labelPaint = remember(font, labelPx) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = ICarColors.TextMuted.toArgb()
            textSize = labelPx
            textAlign = android.graphics.Paint.Align.RIGHT
            typeface = font ?: Typeface.DEFAULT
        }
    }
    val axis = remember(history) { powerAxis(history) }

    Canvas(modifier.fillMaxSize()) {
        val minY = axis.minKw
        val maxY = axis.maxKw
        val span = (maxY - minY).coerceAtLeast(1f)
        val plotLeft = gutter
        val plotRight = size.width - 4f
        val plotTop = top
        val plotBottom = size.height - bottom
        val plotW = (plotRight - plotLeft).coerceAtLeast(1f)
        val plotH = (plotBottom - plotTop).coerceAtLeast(1f)

        fun yOf(value: Float): Float {
            val frac = ((value - minY) / span).coerceIn(0f, 1f)
            return plotBottom - frac * plotH
        }

        val ticks = axisTicks(minY, maxY)
        for (mark in ticks) {
            val y = yOf(mark)
            val zero = abs(mark) < 0.01f
            drawLine(
                color = if (zero) ICarColors.TextMuted.copy(alpha = 0.45f) else ICarColors.CardBorder.copy(alpha = 0.55f),
                start = Offset(plotLeft, y),
                end = Offset(plotRight, y),
                strokeWidth = if (zero) 1.4f else 1f,
            )
            drawContext.canvas.nativeCanvas.drawText(
                tickLabel(mark),
                plotLeft - 8f,
                y + labelPx * 0.32f,
                labelPaint,
            )
        }
        for (part in 1..3) {
            val x = plotLeft + plotW * part / 4f
            drawLine(
                ICarColors.CardBorder.copy(alpha = 0.45f),
                Offset(x, plotTop),
                Offset(x, plotBottom),
                strokeWidth = 1f,
            )
        }

        // Ось — выбранные минуты, правый край «сейчас». Раньше отрезок
        // растягивался на всю ширину, и 3 / 10 / 30 мин выглядели одинаково.
        val end = history.lastOrNull()?.tMillis?.takeIf { it > 0L } ?: return@Canvas
        val spanMs = spanMinutes.coerceAtLeast(1) * 60_000L
        val start = end - spanMs
        if (history.size < 2) return@Canvas

        fun xOf(index: Int, sample: PowerSample): Float {
            val frac = if (sample.tMillis > 0L) {
                (sample.tMillis - start).toFloat() / spanMs.toFloat()
            } else {
                index.toFloat() / history.lastIndex.coerceAtLeast(1)
            }
            return plotLeft + plotW * frac
        }

        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val zeroY = yOf(0f)

        // Нулевые участки мощности не соединяем. Линия баланса — заряд 0–100 %, не киловатты.
        fun drawSeries(select: (PowerSample) -> Float?, color: Color, signed: Boolean) {
            val runs = ArrayList<List<Offset>>()
            val current = ArrayList<Offset>()
            fun flush() {
                if (current.isNotEmpty()) {
                    runs.add(current.toList())
                    current.clear()
                }
            }
            history.forEachIndexed { index, sample ->
                val raw = select(sample)
                val live = when {
                    raw == null -> false
                    signed -> abs(raw) > 0.05f
                    else -> raw > 0.05f
                }
                if (!live) {
                    flush()
                } else {
                    current.add(Offset(xOf(index, sample), yOf(raw!!)))
                }
            }
            flush()
            for (pts in runs) {
                if (pts.size == 1) {
                    drawCircle(color, radius = strokePx * 1.5f, center = pts[0])
                    continue
                }
                val path = smoothPath(pts)
                val area = Path().apply {
                    addPath(path)
                    lineTo(pts.last().x, zeroY)
                    lineTo(pts.first().x, zeroY)
                    close()
                }
                drawPath(area, color.copy(alpha = 0.16f))
                drawPath(path, color, style = stroke)
            }
        }

        clipRect(plotLeft, plotTop, plotRight, plotBottom) {
            val socPts = ArrayList<Offset>()
            history.forEachIndexed { index, sample ->
                val soc = sample.soc ?: return@forEachIndexed
                val frac = (soc / 100f).coerceIn(0f, 1f)
                socPts.add(Offset(xOf(index, sample), plotBottom - frac * plotH))
            }
            if (socPts.size >= 2) {
                drawPath(smoothPath(socPts), BatteryColor, style = stroke)
            } else if (socPts.size == 1) {
                drawCircle(BatteryColor, radius = strokePx * 1.5f, center = socPts[0])
            }
            drawSeries({ it.regenKw }, RegenColor, signed = false)
            drawSeries({ it.generationKw }, GenerationColor, signed = false)
            drawSeries({ it.consumptionKw }, ConsumptionColor, signed = false)
        }
    }
}

internal fun windowByTime(history: List<PowerSample>, minutes: Int): List<PowerSample> {
    if (history.size < 2) return history
    val end = history.last().tMillis
    if (end <= 0L) return history
    val start = end - minutes * 60_000L
    val sliced = history.filter { it.tMillis >= start }
    return if (sliced.size >= 2) sliced else history.takeLast(2)
}

private data class PowerAxis(val minKw: Float, val maxKw: Float)

/**
 * Ноль остаётся на шкале. Верх и низ считаются отдельно.
 * Редкие пики не раздувают ось: иначе живая полоса сжимается и линии слипаются.
 * Последняя точка всегда входит в шкалу, чтобы текущее значение не обрезалось.
 */
private fun powerAxis(window: List<PowerSample>): PowerAxis {
    val pos = ArrayList<Float>()
    val neg = ArrayList<Float>()
    for (sample in window) {
        sample.consumptionKw?.takeIf { it > 0.2f }?.let { pos.add(it) }
        sample.regenKw?.takeIf { it > 0.2f }?.let { pos.add(it) }
        sample.generationKw?.takeIf { it > 0.2f }?.let { pos.add(it) }
    }
    val last = window.lastOrNull()
    val lastPos = last?.let {
        maxOf(it.consumptionKw ?: 0f, it.regenKw ?: 0f, it.generationKw ?: 0f)
    } ?: 0f
    val lastNeg = 0f
    val posPeak = if (pos.isEmpty()) lastPos else maxOf(percentile(pos, 0.8f), lastPos)
    val negPeak = if (neg.isEmpty()) lastNeg else minOf(percentile(neg, 0.2f), lastNeg)
    val maxKw = if (posPeak <= 0.2f) 0f else niceBound(posPeak)
    val minKw = if (negPeak >= -0.2f) 0f else -niceBound(-negPeak)
    return if (maxKw == 0f && minKw == 0f) PowerAxis(0f, 10f) else PowerAxis(minKw, maxKw)
}

private fun percentile(values: List<Float>, fraction: Float): Float {
    if (values.isEmpty()) return 0f
    val sorted = values.sorted()
    val index = (sorted.lastIndex * fraction).toInt().coerceIn(0, sorted.lastIndex)
    return sorted[index]
}

private fun niceBound(peak: Float): Float {
    val need = peak.coerceAtLeast(0f) * 1.08f
    val steps = floatArrayOf(10f, 20f, 40f, 80f, 160f, 320f)
    return steps.firstOrNull { it + 0.01f >= need } ?: steps.last()
}

private fun axisTicks(minKw: Float, maxKw: Float): List<Float> {
    val span = (maxKw - minKw).coerceAtLeast(1f)
    val step = when {
        span <= 22f -> 5f
        span <= 50f -> 10f
        span <= 110f -> 20f
        span <= 220f -> 40f
        else -> 80f
    }
    val marks = LinkedHashSet<Float>()
    if (minKw <= 0f && maxKw >= 0f) marks.add(0f)
    var up = step
    while (up < maxKw - 0.01f) {
        marks.add(up)
        up += step
    }
    if (maxKw > 0.01f) marks.add(maxKw)
    var down = -step
    while (down > minKw + 0.01f) {
        marks.add(down)
        down -= step
    }
    if (minKw < -0.01f) marks.add(minKw)
    return marks.filter { it in minKw - 0.05f..maxKw + 0.05f }.sorted()
}

private fun tickLabel(mark: Float): String {
    val n = mark.toInt()
    return when {
        n > 0 -> n.toString()
        n < 0 -> "−${-n}"
        else -> "0"
    }
}

private fun smoothPath(pts: List<Offset>): Path {
    val path = Path()
    path.moveTo(pts.first().x, pts.first().y)
    if (pts.size == 2) {
        path.lineTo(pts[1].x, pts[1].y)
        return path
    }
    for (i in 0 until pts.lastIndex) {
        val p0 = pts.getOrElse(i - 1) { pts[i] }
        val p1 = pts[i]
        val p2 = pts[i + 1]
        val p3 = pts.getOrElse(i + 2) { p2 }
        val c1x = p1.x + (p2.x - p0.x) / 6f
        val c1y = p1.y + (p2.y - p0.y) / 6f
        val c2x = p2.x - (p3.x - p1.x) / 6f
        val c2y = p2.y - (p3.y - p1.y) / 6f
        path.cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
    }
    return path
}
