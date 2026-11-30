package dev.icarv27.dash

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Живая карта 18.11.2026: FUNCTION_CHARGE_CURRENT_SET_STATUS 0→8, 1→10, 2→16, 3→32. */
private val AcAmpSteps = listOf(8, 10, 16, 32)

private val LimitMarks = listOf(50, 60, 70, 80, 90, 100)
private val LimitQuickPresets = listOf(50, 80, 100)

@Composable
fun ChargeScreen(model: DashViewModel) {
    val state = model.state
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChargeHeader(model, state)
        Box(Modifier.weight(1.15f).fillMaxWidth()) {
            ChargeHeroStage(state, Modifier.fillMaxSize())
            ChargeStatsCard(
                state,
                Modifier
                    .align(Alignment.TopEnd)
                    .width(360.dp)
                    .padding(top = 8.dp, end = 4.dp),
            )
        }
        ChargeControlGrid(model, state, Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun ChargeHeader(model: DashViewModel, state: DashState) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScreenTitle("Зарядка", chargeHeadline(state))
        Spacer(Modifier.weight(1f))
        FuelCapOpenButton(model, state)
    }
}

private fun chargeHeadline(state: DashState): String = when {
    state.dcChargerConnected == true -> "Зарядка батареи от сети постоянного тока (DC)"
    state.acChargerConnected == true -> "Зарядка батареи от сети переменного тока (AC)"
    state.acChargerConnected == false && state.dcChargerConnected == false ->
        "Кабель не подключён"
    else -> "Нет сигнала зарядки"
}

@Composable
private fun FuelCapOpenButton(model: DashViewModel, state: DashState) {
    val inPark = state.gear == "P"
    Column(horizontalAlignment = Alignment.End) {
        Text(
            "Открыть лючок бензобака",
            color = if (inPark) ICarColors.BgPrimary else ICarColors.TextMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (inPark) ICarColors.FuelOrange else ICarColors.CardSurfaceElevated)
                .then(
                    if (inPark) {
                        Modifier.clickable { model.openFuelCap { } }
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
        Text(
            when {
                inPark -> "доступно в P"
                state.gear != null -> "только в режиме парковки P · сейчас ${state.gear}"
                else -> "только в режиме парковки P"
            },
            color = ICarColors.TextMuted,
            fontSize = 11.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ChargeHeroStage(state: DashState, modifier: Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(ICarColors.CardSurface),
    ) {
        Image(
            painterResource(R.drawable.charge_v27),
            contentDescription = "iCAR V27 у зарядной станции",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 0.35f),
                        0.45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.55f),
                    ),
                ),
        )
    }
}

@Composable
private fun ChargeStatsCard(state: DashState, modifier: Modifier) {
    val soc = state.batterySoc
    val kwh = derivedBatteryKwh(soc)
    val charging = state.chargeStatus == "зарядка" || state.chargeKw != null
    val border = if (charging) ICarColors.BatteryGreen.copy(alpha = 0.55f) else ICarColors.CardBorder
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xE6141C24))
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_w_charge),
                contentDescription = null,
                tint = ICarColors.BatteryGreen,
                modifier = Modifier.size(18.dp),
            )
            Text(
                "  ${plugKindShort(state)} · ${statusWord(state)}",
                color = ICarColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(
                    soc?.let { "${fmt0(it)}%" } ?: EmptyMark,
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (soc == null) ICarColors.TextMuted else ICarColors.TextPrimary,
                    maxLines = 1,
                )
                Text("заряд", color = ICarColors.TextMuted, fontSize = 12.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    state.batteryRangeKm?.let { "$it км" } ?: EmptyMark,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (state.batteryRangeKm == null) ICarColors.TextMuted else ICarColors.TextPrimary,
                    maxLines = 1,
                )
                Text("WLTC", color = ICarColors.TextMuted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Meter(soc?.div(100f) ?: 0f, ICarColors.BatteryGreen)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(
                    kwh?.let { "${fmt1(it)} кВт·ч" } ?: EmptyMark,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (kwh == null) ICarColors.TextMuted else ICarColors.TextPrimary,
                )
                Text("оценка", color = ICarColors.TextMuted, fontSize = 11.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    remainPretty(state),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (state.remainChargeMin == null || state.remainChargeMin == 0) {
                        ICarColors.TextMuted
                    } else {
                        ICarColors.TextPrimary
                    },
                )
                Text("до цели", color = ICarColors.TextMuted, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatCell("Мощность", state.chargeKw?.let { "${fmt1(it)} кВт" } ?: EmptyMark)
            StatCell("Ток", state.chargeCurrentA?.let { "${fmt1(it)} А" } ?: EmptyMark)
            StatCell("Напряжение", state.chargeVoltageV?.let { "${fmt0(it)} В" } ?: EmptyMark)
            StatCell(
                "Передача",
                state.gear ?: EmptyMark,
                warn = state.gear != null && state.gear != "P",
            )
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, warn: Boolean = false) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(label, color = ICarColors.TextMuted, fontSize = 11.sp, maxLines = 1)
        Text(
            value,
            color = when {
                warn -> ICarColors.StatusWarning
                value == EmptyMark -> ICarColors.TextMuted
                else -> ICarColors.TextPrimary
            },
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun ChargeControlGrid(model: DashViewModel, state: DashState, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LimitCard(model, state, Modifier.weight(1.05f).fillMaxHeight())
        Column(Modifier.weight(1.55f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AmpLimitCard(model, state, Modifier.weight(1.15f).fillMaxHeight())
                StopChargeButton(model, state, Modifier.weight(1f).fillMaxHeight())
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PortLockCard(model, state, Modifier.weight(1.15f).fillMaxHeight())
                AutoOpenCard(model, state, Modifier.weight(1f).fillMaxHeight())
            }
            Row(Modifier.weight(0.95f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ScheduleCard(model, state, Modifier.weight(1.55f).fillMaxHeight())
                PreheatCard(model, state, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

private val LimitGold = Color(0xFFE0B84A)

/** Шаг кнопок ±5% в кВт·ч от паспорта 34,2. */
private val LimitStepKwh = 5f / 100f * DashState.PackKwhFallback

@Composable
private fun LimitCard(model: DashViewModel, state: DashState, modifier: Modifier) {
    var draft by remember { mutableIntStateOf(-1) }
    var pending by remember { mutableStateOf<Int?>(null) }
    val live = state.chargeLimitPercent
    LaunchedEffect(live, pending) {
        if (pending != null && live == pending) {
            pending = null
            draft = -1
        }
    }
    // Показываем выбор пользователя, даже если прошивка временно вернула 50%.
    val shown = when {
        draft in 50..100 -> draft
        model.preferredChargeLimit != null -> model.preferredChargeLimit!!
        live != null -> live
        else -> 80
    }
    val soc = state.batterySoc
    val gain = limitGain(soc, shown, state.batteryRangeKm)
    fun commit(next: Int) {
        val target = next.coerceIn(50, 100)
        draft = target
        pending = target
        model.saveChargeLimit(target) { ok ->
            if (!ok && pending == target) pending = null
        }
    }
    ICarCard(modifier, padding = 12.dp) {
        Text("Заряжать до", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ICarColors.TextSecondary)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LimitStepButton(
                percentLabel = "−5%",
                energyLabel = "−${fmt1(LimitStepKwh)} кВт·ч",
                onClick = { commit(shown - 5) },
            )
            Text(
                "$shown%",
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
                color = ICarColors.TextPrimary,
            )
            LimitStepButton(
                percentLabel = "+5%",
                energyLabel = "+${fmt1(LimitStepKwh)} кВт·ч",
                onClick = { commit(shown + 5) },
            )
        }
        Text(
            when {
                gain == null -> " "
                gain.deltaPct <= 0.5f -> "Установленный лимит ниже или равен уровню текущего заряда"
                else -> "+${fmt1(gain.kwh)} кВт·ч  ·  +${gain.km} км"
            },
            color = when {
                gain != null && gain.deltaPct > 0.5f -> LimitGold
                else -> ICarColors.TextMuted
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LimitQuickPresets.forEach { preset ->
                LimitQuickButton(
                    preset = preset,
                    socPercent = soc,
                    selectedLimit = shown,
                    onClick = { commit(preset) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        LimitFillBar(
            socPercent = soc,
            limitPercent = shown.toFloat(),
            onPick = { commit(it) },
        )
    }
}

/** Оценка добора до лимита: кВт·ч из паспорта 34,2; км — пропорция текущего WLTC к SOC. */
private data class LimitGain(val deltaPct: Float, val kwh: Float, val km: Int)

private fun limitGain(soc: Float?, limitPercent: Int, rangeKm: Int?): LimitGain? {
    if (soc == null) return null
    val delta = (limitPercent - soc).coerceAtLeast(0f)
    val kwh = delta / 100f * DashState.PackKwhFallback
    val km = if (soc > 1f && rangeKm != null && rangeKm > 0) {
        ((rangeKm / soc) * delta).toInt().coerceAtLeast(0)
    } else {
        0
    }
    return LimitGain(delta, kwh, km)
}

@Composable
private fun LimitStepButton(percentLabel: String, energyLabel: String, onClick: () -> Unit) {
    Column(
        Modifier
            .width(92.dp)
            .height(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ICarColors.CardSurfaceElevated)
            .border(1.dp, ICarColors.CardBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(percentLabel, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            energyLabel,
            color = ICarColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun LimitQuickButton(
    preset: Int,
    socPercent: Float?,
    selectedLimit: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = preset == selectedLimit
    val below = socPercent != null && socPercent < preset - 0.5f
    val bg = when {
        selected -> ICarColors.BatteryGreen
        below -> ICarColors.FuelOrange
        else -> ICarColors.CardSurfaceElevated
    }
    val ink = when {
        selected || below -> ICarColors.BgPrimary
        else -> ICarColors.TextMuted
    }
    val subInk = when {
        selected || below -> ICarColors.BgPrimary.copy(alpha = 0.78f)
        else -> ICarColors.TextMuted
    }
    val deltaPct = if (socPercent == null) null else (preset - socPercent).coerceAtLeast(0f)
    val deltaKwh = deltaPct?.let { it / 100f * DashState.PackKwhFallback }
    Column(
        modifier
            .height(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .then(
                if (selected || below) {
                    Modifier
                } else {
                    Modifier.border(1.dp, ICarColors.CardBorder, RoundedCornerShape(14.dp))
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "$preset%",
            color = ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            when {
                deltaPct == null -> " "
                deltaPct <= 0.5f -> "0 кВт·ч · 0%"
                else -> "+${fmt1(deltaKwh!!)} кВт·ч · +${fmt0(deltaPct)}%"
            },
            color = subInk,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LimitFillBar(
    socPercent: Float?,
    limitPercent: Float,
    onPick: (Int) -> Unit,
) {
    val soc = (socPercent ?: 0f).coerceIn(0f, 100f)
    val limit = limitPercent.coerceIn(0f, 100f)
    val beforeGold = soc.coerceAtLeast(0.01f)
    val gold = (limit - soc).coerceAtLeast(0f)
    val after = (100f - maxOf(soc, limit)).coerceAtLeast(0f)
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(ICarColors.BgPrimary),
        ) {
            Row(Modifier.fillMaxSize()) {
                // Текущий заряд — зелёный.
                if (soc > 0.5f) {
                    Box(
                        Modifier
                            .weight(beforeGold)
                            .fillMaxHeight()
                            .background(ICarColors.BatteryGreen),
                    )
                }
                // Добор до лимита — золотой.
                if (gold > 0.5f) {
                    Box(
                        Modifier
                            .weight(gold)
                            .fillMaxHeight()
                            .background(LimitGold),
                    )
                }
                if (after > 0.5f) {
                    Spacer(Modifier.weight(after))
                }
            }
            // Отметки 50…100 на самой шкале.
            LimitMarks.forEach { mark ->
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxWidth((mark / 100f).coerceIn(0f, 1f))
                        .fillMaxHeight(),
                ) {
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .width(1.5.dp)
                            .fillMaxHeight(0.72f)
                            .background(Color.White.copy(alpha = 0.55f)),
                    )
                }
            }
            // Белая риска на лимите.
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth((limit / 100f).coerceIn(0f, 1f))
                    .fillMaxHeight(),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(Color.White.copy(alpha = 0.9f)),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        // Подписи стоят на своих процентах шкалы 0–100. Раньше 50…100
        // были растянуты на всю полосу, и 50% оказывалось у левого края.
        Box(Modifier.fillMaxWidth().height(22.dp)) {
            Text(
                "0%",
                color = ICarColors.TextMuted,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.CenterStart),
            )
            LimitMarks.forEach { mark ->
                val on = mark == limitPercent.toInt()
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxWidth(mark / 100f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        "$mark%",
                        color = when {
                            on -> ICarColors.BatteryGreen
                            socPercent != null && mark <= socPercent -> ICarColors.BatteryGreen.copy(alpha = 0.75f)
                            else -> ICarColors.TextMuted
                        },
                        fontSize = 11.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onPick(mark) }
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AmpLimitCard(model: DashViewModel, state: DashState, modifier: Modifier) {
    var pending by remember { mutableStateOf<Int?>(null) }
    val liveCode = state.chargeCurrentLimitCode
    LaunchedEffect(liveCode, pending) {
        if (pending != null && liveCode == pending) pending = null
    }
    val selectedAmp = acAmpFromCode(pending ?: liveCode)
    val liveA = state.chargeCurrentA
    ICarCard(modifier, padding = 12.dp) {
        Text("Лимит тока AC", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(
            when {
                liveA != null && selectedAmp != null ->
                    "текущий лимит $selectedAmp А · сейчас ${fmt1(liveA)} А"
                liveA != null -> "сейчас ${fmt1(liveA)} А"
                selectedAmp != null -> "текущий лимит $selectedAmp А"
                else -> "нет сигнала"
            },
            color = ICarColors.TextMuted,
            fontSize = 12.sp,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AcAmpSteps.forEach { amp ->
                val on = selectedAmp == amp
                Text(
                    "$amp A",
                    color = if (on) ICarColors.BatteryGreen else ICarColors.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ICarColors.CardSurfaceElevated)
                        .border(
                            1.dp,
                            if (on) ICarColors.BatteryGreen else Color.Transparent,
                            RoundedCornerShape(10.dp),
                        )
                        .clickable {
                            val code = codeFromAcAmp(amp)
                            pending = code
                            model.setChargeCurrentLimit(code) { ok ->
                                if (!ok && pending == code) pending = null
                            }
                        }
                        .padding(vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun StopChargeButton(model: DashViewModel, state: DashState, modifier: Modifier) {
    val active = state.chargeStatusCode in setOf(2, 3) || state.chargeKw != null
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) ICarColors.BatteryGreen else ICarColors.CardSurfaceElevated)
            .clickable(enabled = active) { model.stopCharging { } }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (active) ICarColors.BgPrimary else ICarColors.TextMuted),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Стоп зарядки",
                color = if (active) ICarColors.BgPrimary else ICarColors.TextMuted,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PortLockCard(model: DashViewModel, state: DashState, modifier: Modifier) {
    var pending by remember { mutableStateOf<Int?>(null) }
    val lock = pending ?: state.chargePortLock
    LaunchedEffect(state.chargePortLock, pending) {
        if (pending != null && state.chargePortLock == pending) pending = null
    }
    ICarCard(modifier, padding = 12.dp) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Замок зарядного порта", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                Text(
                    when (lock) {
                        1 -> "Закрыт"
                        0 -> "Открыт"
                        null -> "нет сигнала"
                        else -> "код $lock"
                    },
                    color = ICarColors.TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
            ChargeSwitch(
                checked = lock == 1,
                enabled = lock != null || pending != null,
            ) { on ->
                val next = if (on) 1 else 0
                pending = next
                model.setChargePortLocked(on) { ok ->
                    if (!ok && pending == next) pending = null
                }
            }
        }
    }
}

@Composable
private fun AutoOpenCard(model: DashViewModel, state: DashState, modifier: Modifier) {
    var pending by remember { mutableStateOf<Int?>(null) }
    val auto = pending ?: state.chargeAutoUnlock
    LaunchedEffect(state.chargeAutoUnlock, pending) {
        if (pending != null && state.chargeAutoUnlock == pending) pending = null
    }
    ICarCard(modifier, padding = 12.dp) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Автооткрытие после зарядки", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                Text(
                    when (auto) {
                        1 -> "Вкл"
                        2 -> "Выкл"
                        null -> "нет сигнала"
                        else -> "код $auto"
                    },
                    color = ICarColors.TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
            ChargeSwitch(
                checked = auto == 1,
                enabled = auto != null || pending != null,
            ) { on ->
                val next = if (on) 1 else 2
                pending = next
                model.setChargeAutoUnlock(on) { ok ->
                    if (!ok && pending == next) pending = null
                }
            }
        }
    }
}

@Composable
private fun ScheduleCard(model: DashViewModel, state: DashState, modifier: Modifier) {
    var pending by remember { mutableStateOf<Int?>(null) }
    val status = pending ?: state.bookChargeStatus
    val on = status == 3
    LaunchedEffect(state.bookChargeStatus, pending) {
        if (pending != null && state.bookChargeStatus == pending) pending = null
    }
    val start = clockLabel(state.bookStartHour, state.bookStartMinute)
    val stop = clockLabel(state.bookStopHour, state.bookStopMinute)
    val window = when {
        start != null && stop != null -> "$start – $stop"
        start != null -> "с $start"
        else -> null
    }
    ICarCard(modifier, padding = 12.dp) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_w_clock),
                        contentDescription = null,
                        tint = ICarColors.BatteryGreen,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        "  Отложенный старт",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                Text(
                    when (status) {
                        3 -> "По расписанию · вкл"
                        1 -> "По расписанию · выкл"
                        null -> "нет сигнала"
                        else -> "код $status"
                    },
                    color = ICarColors.TextMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    window ?: "окно —",
                    color = ICarColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            ChargeSwitch(checked = on, enabled = status != null || pending != null) { want ->
                val next = if (want) 3 else 1
                pending = next
                model.setBookCharge(want) { ok ->
                    if (!ok && pending == next) pending = null
                }
            }
        }
    }
}

@Composable
private fun PreheatCard(model: DashViewModel, state: DashState, modifier: Modifier) {
    var pending by remember { mutableStateOf<Int?>(null) }
    val live = pending ?: state.chargePreheatCode
    LaunchedEffect(state.chargePreheatCode, pending) {
        if (pending != null && state.chargePreheatCode == pending) pending = null
    }
    ICarCard(modifier, padding = 12.dp) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_w_temp),
                        contentDescription = null,
                        tint = ICarColors.FuelOrange,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        "  Прогрев батареи",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                Text(
                    when (live) {
                        1 -> "Вкл"
                        0 -> "Выкл"
                        null -> "нет сигнала"
                        else -> "код $live"
                    },
                    color = ICarColors.TextMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            ChargeSwitch(
                checked = live == 1,
                enabled = live != null || pending != null,
            ) { want ->
                val next = if (want) 1 else 0
                pending = next
                model.setChargePreheat(want) { ok ->
                    if (!ok && pending == next) pending = null
                }
            }
        }
    }
}

@Composable
private fun ChargeSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedTrackColor = ICarColors.BatteryGreen,
            uncheckedTrackColor = ICarColors.CardBorder,
            checkedThumbColor = Color.White,
            uncheckedThumbColor = ICarColors.TextSecondary,
            disabledCheckedTrackColor = ICarColors.BatteryGreen.copy(alpha = 0.35f),
            disabledUncheckedTrackColor = ICarColors.CardBorder,
        ),
    )
}

private fun plugKindShort(state: DashState): String = when {
    state.acChargerConnected == true && state.dcChargerConnected == true -> "AC+DC"
    state.acChargerConnected == true -> "AC"
    state.dcChargerConnected == true -> "DC"
    state.acChargerConnected == false && state.dcChargerConnected == false -> "нет"
    else -> "—"
}

private fun statusWord(state: DashState): String = when {
    state.chargeStatusCode == 4 || state.chargeStatus == "завершена" -> "завершена"
    state.chargeStatus == "зарядка" || state.chargeKw != null || state.chargeStatusCode == 3 -> "зарядка"
    state.chargeStatusCode == 2 || state.chargeStatus == "подготовка" -> "подготовка"
    state.acChargerConnected == true || state.dcChargerConnected == true -> "подключено"
    state.acChargerConnected == false && state.dcChargerConnected == false -> "нет кабеля"
    else -> "нет сигнала"
}

private fun remainPretty(state: DashState): String {
    val min = state.remainChargeMin ?: return EmptyMark
    val plugged = state.acChargerConnected == true || state.dcChargerConnected == true
    if (min <= 0 && !plugged) return EmptyMark
    if (min <= 0) return EmptyMark
    return if (min >= 60) "~${min / 60} ч ${min % 60} мин" else "~$min мин"
}

private fun clockLabel(hour: Int?, minute: Int?): String? {
    if (hour == null || minute == null) return null
    return "%02d:%02d".format(hour, minute)
}

/** Живая карта 18.11.2026 (переключения на голове). */
internal fun acAmpFromCode(code: Int?): Int? = when (code) {
    0 -> 8
    1 -> 10
    2 -> 16
    3 -> 32
    else -> null
}

internal fun codeFromAcAmp(amp: Int): Int = when (amp) {
    8 -> 0
    10 -> 1
    16 -> 2
    32 -> 3
    else -> 1
}
