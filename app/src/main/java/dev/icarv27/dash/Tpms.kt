package dev.icarv27.dash

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Нос вправо: передняя ось — большая x, верх картинки — левый борт.
 * Доли сняты с tpms_car_top.png и считаются от всего кадра машины.
 * Линия приходит к внешнему краю шины, со стороны своей плашки.
 */
internal object TpmsAnchors {
    data class Norm(val x: Float, val y: Float)

    val wheel = mapOf(
        TpmsWheel.Fl to Norm(0.811f, 0.146f),
        TpmsWheel.Fr to Norm(0.811f, 0.876f),
        TpmsWheel.Rl to Norm(0.190f, 0.147f),
        TpmsWheel.Rr to Norm(0.186f, 0.876f),
    )
    val leader = mapOf(
        TpmsWheel.Fl to Norm(0.900f, 0.146f),
        TpmsWheel.Fr to Norm(0.900f, 0.876f),
        TpmsWheel.Rl to Norm(0.100f, 0.147f),
        TpmsWheel.Rr to Norm(0.100f, 0.876f),
    )
}

enum class TpmsWheel(val code: String, val spoken: String, val front: Boolean) {
    Fl("ПЛ", "Переднее левое", true),
    Fr("ПП", "Переднее правое", true),
    Rl("ЗЛ", "Заднее левое", false),
    Rr("ЗП", "Заднее правое", false),
}

internal enum class TyreStatus(val label: String, val rank: Int) {
    Ok("Норма", 0),
    SensorOff("Нет данных", 1),
    Warn("Проверить", 2),
    Crit("Критично", 3),
}

data class TyreFlags(
    val flat: Boolean = false,
    val low: Boolean = false,
    val high: Boolean = false,
    val tempHigh: Boolean = false,
    val sensorBatteryLow: Boolean = false,
    val sensorFail: Boolean = false,
) {
    val any: Boolean get() = flat || low || high || tempHigh || sensorBatteryLow || sensorFail
}

data class TyreReading(
    val pressureBar: Float?,
    val tempC: Int?,
    val updatedAtMillis: Long,
    /** CRITICALLY_LOW_TIRE_PRESSURE 0x1760030a. В записях сигнала не было. */
    val criticalLow: Boolean = false,
    val flags: TyreFlags = TyreFlags(),
)

/** Нормальное давление шин iCAR V27: 2.3–2.6 бар. Вне полосы — предупреждение. */
internal object TpmsPressureBand {
    const val OkLow = 2.3f
    const val OkHigh = 2.6f
    const val CritLow = 1.8f
    const val CritHigh = 3.0f
}

data class TpmsSnapshot(
    val wheels: Map<TpmsWheel, TyreReading>,
    val recommendedFrontBar: Float = TpmsPressureBand.OkHigh,
    val recommendedRearBar: Float = TpmsPressureBand.OkHigh,
    val systemFault: Boolean = false,
    val warningLamp: Boolean = false,
) {
    fun recommended(wheel: TpmsWheel): Float =
        if (wheel.front) recommendedFrontBar else recommendedRearBar

    internal fun resolve(nowMillis: Long): List<ResolvedWheel> {
        return TpmsWheel.entries.map { wheel ->
            val reading = wheels.getValue(wheel)
            ResolvedWheel(
                wheel = wheel,
                reading = reading,
                status = reading.status(nowMillis),
                axleNote = false,
            )
        }
    }

    companion object {
        fun empty(): TpmsSnapshot = TpmsSnapshot(
            wheels = TpmsWheel.entries.associateWith {
                TyreReading(pressureBar = null, tempC = null, updatedAtMillis = 0L)
            },
        )

        fun preview(): TpmsSnapshot = TpmsSnapshot(
            wheels = mapOf(
                TpmsWheel.Fl to TyreReading(2.5f, 32, updatedAtMillis = 0L),
                TpmsWheel.Fr to TyreReading(2.5f, 31, updatedAtMillis = 0L),
                TpmsWheel.Rl to TyreReading(2.4f, 29, updatedAtMillis = 0L),
                TpmsWheel.Rr to TyreReading(2.5f, 30, updatedAtMillis = 0L),
            ),
        )
    }
}

internal data class ResolvedWheel(
    val wheel: TpmsWheel,
    val reading: TyreReading,
    val status: TyreStatus,
    val axleNote: Boolean,
)

@Suppress("UNUSED_PARAMETER")
internal fun TyreReading.status(nowMillis: Long): TyreStatus {
    if (criticalLow || flags.sensorFail || flags.flat) return TyreStatus.Crit
    if (flags.high || flags.low || flags.tempHigh || flags.sensorBatteryLow) return TyreStatus.Warn
    if (pressureBar == null && tempC == null) return TyreStatus.SensorOff
    return TyreStatus.Ok
}

internal fun TyreStatus.color(): Color = when (this) {
    TyreStatus.Ok -> ICarColors.BatteryGreen
    TyreStatus.Warn -> ICarColors.StatusWarning
    TyreStatus.Crit -> ICarColors.StatusDanger
    TyreStatus.SensorOff -> ICarColors.TextMuted
}

private data class WheelPlace(
    val anchor: Offset,
    val leader: Offset,
    val plaque: Rect,
)

private data class TpmsGeometry(
    val car: Rect,
    val places: Map<TpmsWheel, WheelPlace>,
)

private fun tpmsGeometry(
    stageW: Float,
    stageH: Float,
    plaqueW: Float,
    plaqueH: Float,
    gap: Float,
    aspect: Float,
): TpmsGeometry {
    val leftX = 0f
    val rightX = (stageW - plaqueW).coerceAtLeast(0f)
    val topY = 0f
    val botY = (stageH - plaqueH).coerceAtLeast(0f)
    val midLeft = leftX + plaqueW + gap
    val midW = (rightX - gap - midLeft).coerceAtLeast(stageW * 0.28f)
    var carH = stageH * 0.92f
    var carW = carH * aspect
    if (carW > midW) {
        carW = midW
        carH = carW / aspect
    }
    val carLeft = midLeft + ((rightX - gap - midLeft) - carW) / 2f
    val carTop = (stageH - carH) / 2f
    val car = Rect(carLeft, carTop, carLeft + carW, carTop + carH)
    fun place(wheel: TpmsWheel, plaqueLeft: Float, plaqueTop: Float): WheelPlace {
        val wheelNorm = TpmsAnchors.wheel.getValue(wheel)
        val leaderNorm = TpmsAnchors.leader.getValue(wheel)
        val anchor = Offset(car.left + wheelNorm.x * car.width, car.top + wheelNorm.y * car.height)
        val leader = Offset(car.left + leaderNorm.x * car.width, car.top + leaderNorm.y * car.height)
        return WheelPlace(
            anchor,
            leader,
            Rect(plaqueLeft, plaqueTop, plaqueLeft + plaqueW, plaqueTop + plaqueH),
        )
    }
    // Нос вправо: слева задние ЗЛ/ЗП, справа передние ПЛ/ПП.
    val places = mapOf(
        TpmsWheel.Rl to place(TpmsWheel.Rl, leftX, topY),
        TpmsWheel.Rr to place(TpmsWheel.Rr, leftX, botY),
        TpmsWheel.Fl to place(TpmsWheel.Fl, rightX, topY),
        TpmsWheel.Fr to place(TpmsWheel.Fr, rightX, botY),
    )
    return TpmsGeometry(car, places)
}

@Composable
internal fun TpmsCard(
    snapshot: TpmsSnapshot,
    modifier: Modifier = Modifier,
    plaqueWidth: Dp = 95.dp,
    plaqueHeight: Dp = 73.dp,
    compact: Boolean = false,
) {
    val resolved = snapshot.resolve(System.currentTimeMillis())
    val worst = resolved.maxBy { it.status.rank }.status
    val pulse = rememberInfiniteTransition(label = "tpmsCrit")
    val critAlpha by pulse.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "critAlpha",
    )
    ICarCard(modifier, padding = if (compact) 8.dp else 12.dp) {
        TpmsHeader(worst, snapshot, compact)
        Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val gap = 10.dp
            val plaqueW = plaqueWidth.coerceAtMost((maxWidth - 48.dp) / 2)
            val plaqueH = plaqueHeight.coerceAtMost((maxHeight - gap) / 2)
            val carImage = ImageBitmap.imageResource(R.drawable.tpms_car_top)
            val aspect = carImage.width.toFloat() / carImage.height.toFloat()
            val geometry = with(LocalDensity.current) {
                tpmsGeometry(
                    maxWidth.toPx(),
                    maxHeight.toPx(),
                    plaqueW.toPx(),
                    plaqueH.toPx(),
                    gap.toPx(),
                    aspect,
                )
            }
            Canvas(Modifier.fillMaxSize()) {
                drawCar(carImage, geometry.car)
                resolved.forEach { item ->
                    if (item.status != TyreStatus.Ok) {
                        drawStatusTire(geometry.places.getValue(item.wheel).anchor, item.status.color(), geometry.car)
                    }
                    val place = geometry.places.getValue(item.wheel)
                    drawLeader(place, item.status.color())
                }
            }
            resolved.forEach { item ->
                val place = geometry.places.getValue(item.wheel)
                TyrePlaque(
                    item = item,
                    compact = compact,
                    borderAlpha = if (item.status == TyreStatus.Crit) critAlpha else 1f,
                    modifier = Modifier
                        .offset {
                            IntOffset(place.plaque.left.roundToInt(), place.plaque.top.roundToInt())
                        }
                        .width(plaqueW)
                        .height(plaqueH),
                )
            }
        }
    }
}

@Composable
private fun TpmsHeader(worst: TyreStatus, snapshot: TpmsSnapshot, compact: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val tint = when (worst) {
            TyreStatus.Ok -> ICarColors.BatteryGreen
            TyreStatus.Warn -> ICarColors.StatusWarning
            TyreStatus.Crit -> ICarColors.StatusDanger
            TyreStatus.SensorOff -> ICarColors.TextSecondary
        }
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_w_tire),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                if (compact) "  Шины" else "  Давление и температура в шинах",
                fontSize = if (compact) 14.sp else 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            val note = when {
                snapshot.systemFault && snapshot.warningLamp -> "сбой системы · лампа"
                snapshot.systemFault -> "сбой системы"
                snapshot.warningLamp -> "лампа на панели"
                else -> null
            }
            if (note != null) {
                Text(
                    "  $note",
                    color = ICarColors.StatusWarning,
                    fontSize = 10.sp,
                    maxLines = 1,
                )
            }
        }
        if (worst == TyreStatus.Warn || worst == TyreStatus.Crit) {
            Text(
                worst.label,
                color = worst.color(),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(worst.color().copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Canvas(Modifier.padding(start = 8.dp).size(14.dp)) {
            val path = Path().apply {
                moveTo(size.width * 0.30f, size.height * 0.12f)
                lineTo(size.width * 0.72f, size.height * 0.50f)
                lineTo(size.width * 0.30f, size.height * 0.88f)
            }
            drawPath(
                path,
                color = ICarColors.TextMuted,
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
private fun TyrePlaque(item: ResolvedWheel, compact: Boolean, borderAlpha: Float, modifier: Modifier) {
    val status = item.status
    val tint = when (status) {
        TyreStatus.Ok -> ICarColors.BatteryGreen
        TyreStatus.Warn -> ICarColors.StatusWarning
        TyreStatus.Crit -> ICarColors.StatusDanger
        TyreStatus.SensorOff -> ICarColors.TextMuted
    }
    val live = item.reading.pressureBar != null || item.reading.tempC != null
    val pressure = if (live && item.reading.pressureBar != null) fmt1(item.reading.pressureBar) else "--"
    val temp = if (live && item.reading.tempC != null) item.reading.tempC.toString() else "--"
    val description = buildString {
        append(item.wheel.spoken)
        append(", ")
        append(if (live) "$pressure бар, $temp градусов" else "нет данных")
        append(", ")
        append(status.label)
        if (item.axleNote) append(", разница осей")
    }
    val frame = if (status == TyreStatus.Ok || status == TyreStatus.SensorOff) {
        ICarColors.CardBorder
    } else {
        tint.copy(alpha = borderAlpha)
    }
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ICarColors.CardSurfaceElevated.copy(alpha = 0.92f))
            .border(1.dp, frame, RoundedCornerShape(16.dp))
            .padding(horizontal = if (compact) 4.dp else 8.dp, vertical = if (compact) 2.dp else 6.dp)
            .semantics { contentDescription = description },
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            if (live) "$temp°" else "--",
            color = if (live) ICarColors.BatteryGreen else ICarColors.TextMuted,
            fontSize = if (compact) 11.sp else 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            if (live) "$pressure бар" else "--",
            color = if (live) ICarColors.BatteryGreen else ICarColors.TextMuted,
            fontSize = if (compact) 9.sp else 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun DrawScope.drawLeader(place: WheelPlace, color: Color) {
    val plaque = place.plaque
    val fromX = if (plaque.center.x > place.anchor.x) plaque.left else plaque.right
    val fromY = plaque.center.y
    val path = Path().apply {
        moveTo(fromX, fromY)
        lineTo((fromX + place.leader.x) / 2f, fromY)
        lineTo(place.leader.x, place.leader.y)
    }
    drawPath(path, color, style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))
    drawCircle(color, radius = 4.dp.toPx(), center = place.leader)
}

private fun DrawScope.drawCar(image: ImageBitmap, car: Rect) {
    drawImage(
        image = image,
        dstOffset = IntOffset(car.left.roundToInt(), car.top.roundToInt()),
        dstSize = IntSize(car.width.roundToInt().coerceAtLeast(1), car.height.roundToInt().coerceAtLeast(1)),
        filterQuality = FilterQuality.High,
    )
}

/** Закрывает зелёную шину с картинки, когда статус уже не «норма». */
private fun DrawScope.drawStatusTire(center: Offset, color: Color, car: Rect) {
    val tw = car.width * 0.14f
    val th = car.height * 0.12f
    val origin = Offset(center.x - tw / 2f, center.y - th / 2f)
    val radius = CornerRadius(th / 2f, th / 2f)
    drawRoundRect(color.copy(alpha = 0.35f), origin - Offset(6f, 4f), Size(tw + 12f, th + 8f), radius)
    drawRoundRect(color, origin, Size(tw, th), radius)
}
