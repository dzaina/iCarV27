package dev.icarv27.dash

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ScreenBg = Color(0xFF0E1216)
private val Card = Color(0xFF171D24)
private val Elevated = Color(0xFF1E262F)
private val Hairline = Color.White.copy(alpha = 0.10f)
private val Ink = Color(0xFFF4F7FB)
private val Muted = Color(0xFF93A0B0)
private val Green = Color(0xFF2EE59D)
private val Gold = Color(0xFFE6B422)
private val OnInk = Color(0xFF0E1216)

private val SeatHeatLevels = intArrayOf(
    R.drawable.ic_lvl_seat_heat_0,
    R.drawable.ic_lvl_seat_heat_1,
    R.drawable.ic_lvl_seat_heat_2,
    R.drawable.ic_lvl_seat_heat_3,
)
private val SeatVentLevels = intArrayOf(
    R.drawable.ic_lvl_seat_vent_0,
    R.drawable.ic_lvl_seat_vent_1,
    R.drawable.ic_lvl_seat_vent_2,
    R.drawable.ic_lvl_seat_vent_3,
)
private val WheelHeatLevels = intArrayOf(
    R.drawable.ic_lvl_wheel_heat_0,
    R.drawable.ic_lvl_wheel_heat_1,
    R.drawable.ic_lvl_wheel_heat_2,
    R.drawable.ic_lvl_wheel_heat_3,
)

private val StepStyle = TextStyle(
    fontFeatureSettings = "tnum",
    fontSize = 22.sp,
    fontWeight = FontWeight.SemiBold,
)
private val TempStyle = TextStyle(
    fontFeatureSettings = "tnum",
    fontSize = 56.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = (-0.8).sp,
)

private data class AirMode(val code: Int, val icon: Int, val label: String)

private val AirModes = listOf(
    AirMode(1, R.drawable.ic_dir_face, "лицо"),
    AirMode(0, R.drawable.ic_dir_face, "без ног"),
    AirMode(2, R.drawable.ic_dir_feet, "ноги"),
    AirMode(4, R.drawable.ic_dir_glass, "стекло"),
    AirMode(6, R.drawable.ic_max_defrost, "ветер"),
)

@Composable
fun ClimateScreen(model: DashViewModel) {
    val state = model.state
    val live = state.online
    val powered = state.hvacPower != 0
    val link = if (live) "iCAR V27 · онлайн" else (state.vehicleLinkNote ?: "нет сигнала")
    val dim = Modifier.graphicsLayer { alpha = if (powered) 1f else 0.4f }
    Box(Modifier.fillMaxSize().background(ScreenBg)) {
        Image(
            painter = painterResource(R.drawable.img_climate_cabin),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenTitle("Климат", link)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ModeChip(
                    R.drawable.ic_climate_power,
                    null,
                    state.hvacPower == 1,
                    model.climateAwaiting(LandmarkSignals.FN_HVAC_POWER),
                    live,
                    "Климат",
                    Modifier.weight(0.7f),
                ) { model.toggleClimate(LandmarkSignals.FN_HVAC_POWER) }
                ModeChip(
                    R.drawable.ic_ac, "A/C", state.hvacAc == 1,
                    model.climateAwaiting(LandmarkSignals.FN_HVAC_AC), live, "A/C", Modifier.weight(1f),
                ) { model.toggleClimate(LandmarkSignals.FN_HVAC_AC) }
                ModeChip(
                    R.drawable.ic_auto, "Авто", state.hvacAuto == 1,
                    model.climateAwaiting(LandmarkSignals.FN_HVAC_AUTO), live, "Авто", Modifier.weight(1f),
                ) { model.toggleClimate(LandmarkSignals.FN_HVAC_AUTO) }
                ModeChip(
                    R.drawable.ic_eco, "Эко", state.hvacEco == 1,
                    model.climateAwaiting(LandmarkSignals.FN_HVAC_ECO), live, "Эко", Modifier.weight(1f),
                ) { model.toggleClimate(LandmarkSignals.FN_HVAC_ECO) }
                ModeChip(
                    R.drawable.ic_sync, "Sync", state.hvacSync == 1,
                    model.climateAwaiting(LandmarkSignals.FN_HVAC_SYNC), live, "Sync", Modifier.weight(1f),
                ) { model.toggleClimate(LandmarkSignals.FN_HVAC_SYNC) }
                ModeChip(
                    if (state.hvacLoop == 2) R.drawable.ic_fresh_air else R.drawable.ic_recirc,
                    null,
                    state.hvacLoop == 1,
                    model.climateAwaiting(LandmarkSignals.FN_HVAC_LOOP),
                    live,
                    "Циркуляция",
                    Modifier.weight(0.7f),
                ) { model.cycleClimateLoop() }
                ModeChip(
                    R.drawable.ic_windshield, null, state.frontDemist == 1,
                    model.climateAwaiting(LandmarkSignals.FN_HVAC_DEMIST), live, "Лобовое", Modifier.weight(0.7f),
                ) { model.toggleClimate(LandmarkSignals.FN_HVAC_DEMIST) }
                ModeChip(
                    R.drawable.ic_mirror_heat, null, state.mirrorHeat == 1,
                    model.climateAwaiting(LandmarkSignals.FN_MIRROR_HEAT), live, "Зеркала", Modifier.weight(0.7f),
                ) { model.toggleClimate(LandmarkSignals.FN_MIRROR_HEAT) }
                ModeChip(
                    R.drawable.ic_snow_off, null, state.hvacAutoDefrost == 1,
                    model.climateAwaiting(LandmarkSignals.FN_HVAC_AUTO_DEFROST), live, "Автооттаивание",
                    Modifier.weight(0.7f),
                ) { model.toggleClimate(LandmarkSignals.FN_HVAC_AUTO_DEFROST) }
            }
            Row(Modifier.weight(1.2f).fillMaxWidth().then(dim), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SetpointCard(
                    "Водитель", state.cabinTempC, live, Modifier.weight(1f),
                    minusPending = model.setpointAwaiting(true, false),
                    plusPending = model.setpointAwaiting(true, true),
                    onMinus = { model.stepCabinTemp(true, -0.5f) },
                ) { model.stepCabinTemp(true, 0.5f) }
                Box(Modifier.weight(1.7f))
                SetpointCard(
                    "Пассажир", state.passengerTempC, live, Modifier.weight(1f),
                    minusPending = model.setpointAwaiting(false, false),
                    plusPending = model.setpointAwaiting(false, true),
                    onMinus = { model.stepCabinTemp(false, -0.5f) },
                ) { model.stepCabinTemp(false, 0.5f) }
            }
            Row(Modifier.weight(0.62f).fillMaxWidth().then(dim), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BlowCard(
                    state.hvacBlowLevel,
                    model.climateAwaiting(LandmarkSignals.FN_HVAC_BLOW),
                    live,
                    Modifier.weight(1.35f),
                ) { model.setClimateInt(LandmarkSignals.FN_HVAC_BLOW, it) }
                AirCard(
                    state.hvacAirMode,
                    model.climateAwaiting(LandmarkSignals.FN_HVAC_AIR_MODE),
                    live,
                    Modifier.weight(1f),
                ) { model.setClimateInt(LandmarkSignals.FN_HVAC_AIR_MODE, it) }
            }
            Row(Modifier.weight(0.95f).fillMaxWidth().then(dim), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SeatCard(
                    "Руль", WheelHeatLevels, state.steerHeat,
                    model.climateAwaiting(LandmarkSignals.FN_STEER_HEAT),
                    ventLevels = null, vent = null, ventPending = false, live, Modifier.weight(1f),
                    onHeat = { model.setClimateInt(LandmarkSignals.FN_STEER_HEAT, nextLevel(state.steerHeat)) },
                    onVent = {},
                )
                SeatCard(
                    "Сиденье водителя", SeatHeatLevels, state.driverSeatHeat,
                    model.climateAwaiting(LandmarkSignals.FN_SEAT_DRIVER),
                    SeatVentLevels, state.driverSeatVent,
                    model.climateAwaiting(LandmarkSignals.FN_VENT_DRIVER),
                    live, Modifier.weight(1f),
                    onHeat = { model.setClimateInt(LandmarkSignals.FN_SEAT_DRIVER, nextLevel(state.driverSeatHeat)) },
                    onVent = { model.setClimateInt(LandmarkSignals.FN_VENT_DRIVER, nextLevel(state.driverSeatVent)) },
                )
                SeatCard(
                    "Сиденье пассажира", SeatHeatLevels, state.passengerSeatHeat,
                    model.climateAwaiting(LandmarkSignals.FN_SEAT_PASSENGER),
                    SeatVentLevels, state.passengerSeatVent,
                    model.climateAwaiting(LandmarkSignals.FN_VENT_PASSENGER),
                    live, Modifier.weight(1f),
                    onHeat = { model.setClimateInt(LandmarkSignals.FN_SEAT_PASSENGER, nextLevel(state.passengerSeatHeat)) },
                    onVent = { model.setClimateInt(LandmarkSignals.FN_VENT_PASSENGER, nextLevel(state.passengerSeatVent)) },
                )
                SeatCard(
                    "Заднее левое", SeatHeatLevels, state.rearLeftSeatHeat,
                    model.climateAwaiting(LandmarkSignals.FN_SEAT_RL),
                    ventLevels = null, vent = null, ventPending = false, live, Modifier.weight(1f),
                    onHeat = { model.setClimateInt(LandmarkSignals.FN_SEAT_RL, nextLevel(state.rearLeftSeatHeat)) },
                    onVent = {},
                )
                SeatCard(
                    "Заднее правое", SeatHeatLevels, state.rearRightSeatHeat,
                    model.climateAwaiting(LandmarkSignals.FN_SEAT_RR),
                    ventLevels = null, vent = null, ventPending = false, live, Modifier.weight(1f),
                    onHeat = { model.setClimateInt(LandmarkSignals.FN_SEAT_RR, nextLevel(state.rearRightSeatHeat)) },
                    onVent = {},
                )
            }
        }
    }
}

private fun nextLevel(current: Int?): Int = when (current) {
    null, 0 -> 3
    3 -> 2
    2 -> 1
    else -> 0
}

@Composable
private fun ModeChip(
    icon: Int,
    title: String?,
    on: Boolean,
    pending: Boolean,
    enabled: Boolean,
    description: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val fill = when {
        pending -> Gold
        on -> Green
        else -> Elevated
    }
    val tint = if (pending || on) OnInk else Muted
    Row(
        modifier
            .height(44.dp)
            .clip(shape)
            .background(fill)
            .border(1.dp, if (pending || on) fill else Hairline, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp)
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(22.dp), tint = tint)
        if (title != null) {
            Text(
                title,
                modifier = Modifier.padding(start = 6.dp),
                color = tint,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ClimateCard(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(20.dp))
            .background(Card)
            .border(1.dp, Hairline, RoundedCornerShape(20.dp))
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun SetpointCard(
    title: String,
    celsius: Float?,
    enabled: Boolean,
    modifier: Modifier,
    minusPending: Boolean,
    plusPending: Boolean,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    ClimateCard(modifier) {
        Text(
            title,
            modifier = Modifier.fillMaxWidth(),
            color = Muted,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1f))
        Text(
            celsius?.let { "${fmt1(it)}°" } ?: EmptyMark,
            modifier = Modifier.fillMaxWidth(),
            color = if (celsius == null) Muted else Ink,
            style = TempStyle,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StepButton("−", enabled, minusPending, onMinus)
            StepButton("+", enabled, plusPending, onPlus)
        }
    }
}

@Composable
private fun StepButton(label: String, enabled: Boolean, pending: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .width(96.dp)
            .height(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (pending) Gold else Elevated)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (pending) OnInk else Ink, fontSize = 26.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun BlowCard(level: Int?, pending: Boolean, enabled: Boolean, modifier: Modifier, onPick: (Int) -> Unit) {
    ClimateCard(modifier) {
        Text(
            "Сила обдува",
            modifier = Modifier.fillMaxWidth(),
            color = Muted,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..7).forEach { step ->
                val selected = level == step
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected && pending) Gold else if (selected) Green else Elevated)
                        .clickable(enabled = enabled) { onPick(step) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$step",
                        color = if (selected) OnInk else Ink,
                        style = StepStyle,
                    )
                }
            }
        }
    }
}

@Composable
private fun AirCard(mode: Int?, pending: Boolean, enabled: Boolean, modifier: Modifier, onPick: (Int) -> Unit) {
    ClimateCard(modifier) {
        Text(
            "Направление обдува",
            modifier = Modifier.fillMaxWidth(),
            color = Muted,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AirModes.forEach { item ->
                val selected = mode == item.code
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 72.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            when {
                                selected && pending -> Gold
                                selected -> Green
                                else -> Color.Transparent
                            },
                        )
                        .border(1.dp, if (selected && pending) Gold else if (selected) Green else Hairline, RoundedCornerShape(14.dp))
                        .clickable(enabled = enabled) { onPick(item.code) }
                        .padding(vertical = 8.dp)
                        .semantics { contentDescription = item.label },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painterResource(item.icon),
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = if (selected && pending) OnInk else if (selected) OnInk else Muted,
                    )
                    Text(
                        item.label,
                        color = if (selected && pending) OnInk else if (selected) OnInk else Muted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeatCard(
    title: String,
    heatLevels: IntArray,
    heat: Int?,
    heatPending: Boolean,
    ventLevels: IntArray?,
    vent: Int?,
    ventPending: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onHeat: () -> Unit,
    onVent: () -> Unit,
) {
    ClimateCard(modifier) {
        Text(
            title,
            modifier = Modifier.fillMaxWidth(),
            color = Muted,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Row(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LevelGlyph(heatLevels, heat, heatPending, "подогрев", enabled, Modifier.weight(1f), onHeat)
            if (ventLevels != null) {
                LevelGlyph(ventLevels, vent, ventPending, "вентиляция", enabled, Modifier.weight(1f), onVent)
            }
        }
    }
}

@Composable
private fun LevelGlyph(
    levels: IntArray,
    level: Int?,
    pending: Boolean,
    name: String,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shown = (level ?: 0).coerceIn(0, levels.lastIndex)
    val context = LocalContext.current
    val image = remember(levels[shown]) { cutBlack(context, levels[shown]).asImageBitmap() }
    Box(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(12.dp))
            .background(if (pending) Gold.copy(alpha = 0.35f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = "$name $shown" }
            .graphicsLayer { clip = true },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.65f
                    scaleY = 1.65f
                },
        )
    }
}

private fun cutBlack(context: android.content.Context, res: Int): Bitmap {
    val src = BitmapFactory.decodeResource(context.resources, res)
        ?: return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    val w = src.width
    val h = src.height
    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    for (i in pixels.indices) {
        val color = pixels[i]
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        val max = maxOf(r, g, b)
        val alpha = when {
            max <= 14 -> 0
            max >= 42 -> 255
            else -> ((max - 14) * 255) / 28
        }
        pixels[i] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(pixels, 0, w, 0, 0, w, h)
    src.recycle()
    return out
}
