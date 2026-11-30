package dev.icarv27.dash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val EnergyTabs = listOf(CabinMode.Ready, CabinMode.Drive)

@Composable
fun EnergyScreen(model: DashViewModel) {
    val state = model.state
    var picked by remember { mutableStateOf<CabinMode?>(null) }
    LaunchedEffect(state.mode) { picked = null }
    val shown = when (val mode = picked ?: state.mode) {
        CabinMode.Charge, null -> CabinMode.Drive
        else -> mode
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle(
                "Энергия",
                when (shown) {
                    CabinMode.Ready -> "Готовность"
                    else -> "Езда"
                },
            )
            Spacer(Modifier.weight(1f))
            ChoiceRow(
                options = EnergyTabs.map { it.label },
                selected = shown.label,
                accent = ICarColors.BatteryGreen,
                onSelect = { label -> picked = EnergyTabs.first { it.label == label } },
            )
        }
        DriveEnergy(model, state, Modifier.weight(1f))
    }
}

@Composable
private fun ChargePane(model: DashViewModel, state: DashState, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.weight(1.05f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ChargeHero(model, state, Modifier.weight(1.15f))
            ChargeCar(state, Modifier.weight(1f))
        }
        ChargeControls(model, state, Modifier.height(84.dp).fillMaxWidth())
        Row(Modifier.weight(0.62f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ChargePlan(state, Modifier.weight(1f))
            ChargeSession(model, state, Modifier.weight(1f))
        }
        ChargeChartCard(model, state, Modifier.weight(0.82f))
    }
}

@Composable
private fun ChargeHero(model: DashViewModel, state: DashState, modifier: Modifier) {
    val soc = state.batterySoc
    val nowKwh = derivedBatteryKwh(soc)
    var draft by remember { mutableFloatStateOf(Float.NaN) }
    var pending by remember { mutableStateOf<Int?>(null) }
    val liveLimit = state.chargeLimitPercent
    LaunchedEffect(liveLimit, pending) {
        if (pending != null && liveLimit == pending) {
            pending = null
            draft = Float.NaN
        }
    }
    val shownLimit = if (draft.isNaN()) liveLimit?.toFloat() else draft
    ICarCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardTitle("Зарядка", R.drawable.ic_w_charge, ICarColors.BatteryGreen)
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    state.chargeStatusCode == 4 -> "завершена"
                    state.chargeKw != null || state.chargeStatusCode == 3 -> "идёт зарядка"
                    state.chargeStatusCode == 2 -> "подготовка"
                    state.acChargerConnected == true || state.dcChargerConnected == true -> "подключено"
                    else -> "не подключено"
                },
                color = if (state.chargeKw != null) ICarColors.BatteryGreen else ICarColors.TextMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                soc?.let { "${fmt0(it)}%" } ?: EmptyMark,
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold,
                color = if (soc == null) ICarColors.TextMuted else ICarColors.TextPrimary,
            )
            Column(Modifier.padding(start = 16.dp, bottom = 8.dp)) {
                Text(
                    nowKwh?.let { "${fmt1(it)} кВт·ч" } ?: EmptyMark,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "из ${fmt1(DashState.PackKwhFallback)} · расчёт",
                    color = ICarColors.TextMuted,
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                state.batteryRangeKm?.let { "$it км" } ?: EmptyMark,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (state.batteryRangeKm == null) ICarColors.TextMuted else ICarColors.TextPrimary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        LimitMeter(soc?.div(100f), shownLimit?.div(100f))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            ChargeFact("Тип", plugKind(state))
            ChargeFact("Мощность", state.chargeKw?.let { "${fmt1(it)} кВт" } ?: EmptyMark)
            ChargeFact("До конца", remainLabel(state))
        }
        if (shownLimit != null) {
            Slider(
                value = shownLimit,
                onValueChange = { draft = it },
                valueRange = 50f..100f,
                steps = 9,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "лимит ${fmt0(shownLimit)}%",
                    color = ICarColors.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Сохранить",
                    color = ICarColors.BgPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(ICarColors.BatteryGreen)
                        .clickable {
                            val target = shownLimit.roundToInt().coerceIn(50, 100)
                            pending = target
                            model.saveChargeLimit(target) { ok ->
                                if (!ok && pending == target) pending = null
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

private fun plugKind(state: DashState): String = when {
    state.acChargerConnected == true && state.dcChargerConnected == true -> "AC и DC"
    state.acChargerConnected == true -> "AC"
    state.dcChargerConnected == true -> "DC"
    state.acChargerConnected == false && state.dcChargerConnected == false -> "нет"
    else -> EmptyMark
}

private fun remainLabel(state: DashState): String {
    val min = state.remainChargeMin ?: return EmptyMark
    val plugged = state.acChargerConnected == true || state.dcChargerConnected == true
    if (min == 0 && !plugged) return EmptyMark
    val h = min / 60
    val m = min % 60
    return if (h > 0) "$h ч $m мин" else "$m мин"
}

@Composable
private fun ChargeFact(label: String, value: String) {
    Column {
        Text(label, color = ICarColors.TextMuted, fontSize = 11.sp)
        Text(
            value,
            color = if (value == EmptyMark) ICarColors.TextMuted else ICarColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun LimitMeter(fraction: Float?, limit: Float?) {
    Canvas(Modifier.fillMaxWidth().height(28.dp).padding(top = 4.dp)) {
        val barH = 14.dp.toPx()
        val radius = CornerRadius(barH / 2f, barH / 2f)
        drawRoundRect(ICarColors.BgPrimary, size = Size(size.width, barH), cornerRadius = radius)
        val fill = fraction?.coerceIn(0f, 1f)
        if (fill != null && fill > 0f) {
            drawRoundRect(
                ICarColors.BatteryGreen,
                size = Size(size.width * fill, barH),
                cornerRadius = radius,
            )
        }
        val mark = limit?.coerceIn(0f, 1f)
        if (mark != null) {
            val x = size.width * mark
            drawLine(Color.White, Offset(x, 0f), Offset(x, barH + 6.dp.toPx()), strokeWidth = 2.5f)
        }
    }
}

@Composable
private fun ChargeCar(state: DashState, modifier: Modifier) {
    val kind = plugKind(state)
    ICarCard(modifier, padding = 0.dp) {
        Box(Modifier.fillMaxSize()) {
            Image(
                painterResource(R.drawable.charge_v27),
                contentDescription = "iCAR V27 у зарядки, лючок справа сзади",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            if (kind == "AC" || kind == "DC" || kind == "AC и DC") {
                Text(
                    kind,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ChargeControls(model: DashViewModel, state: DashState, modifier: Modifier) {
    var lockPending by remember { mutableStateOf<Int?>(null) }
    var autoPending by remember { mutableStateOf<Int?>(null) }
    val lock = lockPending ?: state.chargePortLock
    val auto = autoPending ?: state.chargeAutoUnlock
    LaunchedEffect(state.chargePortLock, lockPending) {
        if (lockPending != null && state.chargePortLock == lockPending) lockPending = null
    }
    LaunchedEffect(state.chargeAutoUnlock, autoPending) {
        if (autoPending != null && state.chargeAutoUnlock == autoPending) autoPending = null
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ChargeAction(
            "Завершить зарядку",
            when (state.chargeStatusCode) {
                3, 2 -> "идёт"
                4 -> "завершена"
                else -> if (state.chargeKw != null) "идёт" else null
            },
            Modifier.weight(1f),
        ) {
            model.stopCharging { }
        }
        ChargeAction(
            if (lock == 1) "Разблокировать порт" else "Заблокировать порт",
            when (lock) {
                1 -> "закрыт"
                0 -> "открыт"
                null -> "нет сигнала"
                else -> "код $lock"
            },
            Modifier.weight(1f),
        ) {
            if (lock == null) return@ChargeAction
            val next = if (lock == 1) 0 else 1
            lockPending = next
            model.setChargePortLocked(next == 1) { ok ->
                if (!ok && lockPending == next) lockPending = null
            }
        }
        ICarCard(Modifier.weight(1.3f), padding = 10.dp) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Открыть порт по завершению",
                        color = ICarColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                    )
                    Text(
                        when (auto) {
                            1 -> "вкл"
                            2 -> "выкл"
                            null -> EmptyMark
                            else -> "код $auto"
                        },
                        color = ICarColors.TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
                Switch(
                    checked = auto == 1,
                    onCheckedChange = { on ->
                        val next = if (on) 1 else 2
                        autoPending = next
                        model.setChargeAutoUnlock(on) { ok ->
                            if (!ok && autoPending == next) autoPending = null
                        }
                    },
                    enabled = auto != null || autoPending != null,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = ICarColors.BatteryGreen,
                        uncheckedTrackColor = ICarColors.CardBorder,
                        checkedThumbColor = Color.White,
                        uncheckedThumbColor = ICarColors.TextSecondary,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ChargeAction(title: String, subtitle: String?, modifier: Modifier, onClick: () -> Unit) {
    ICarCard(modifier, padding = 10.dp) {
        Column(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
            Text(
                subtitle.orEmpty(),
                color = if (subtitle == "нет сигнала") ICarColors.StatusWarning else ICarColors.TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ChargePlan(state: DashState, modifier: Modifier) {
    val start = clock(state.bookStartHour, state.bookStartMinute)
    val stop = clock(state.bookStopHour, state.bookStopMinute)
    val times = if (start != null && stop != null) "$start – $stop" else EmptyMark
    val planOn = state.bookChargeStatus == 3
    ICarCard(modifier) {
        Text("Расписание и ограничения", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            times,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (planOn) ICarColors.TextPrimary else ICarColors.TextMuted,
        )
        Text(
            when (state.bookChargeStatus) {
                3 -> "план включён"
                1 -> "план выключен"
                null -> "нет сигнала"
                else -> "код ${state.bookChargeStatus}"
            },
            color = ICarColors.TextMuted,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text("Ток AC", color = ICarColors.TextMuted, fontSize = 12.sp)
        Text(
            acAmpLabel(state.chargeCurrentLimitCode),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private fun acAmpLabel(code: Int?): String =
    acAmpFromCode(code)?.let { "$it А" }
        ?: code?.let { "код $it" }
        ?: EmptyMark

private fun clock(hour: Int?, minute: Int?): String? {
    if (hour == null || minute == null) return null
    return "%02d:%02d".format(hour, minute)
}

@Composable
private fun ChargeSession(model: DashViewModel, state: DashState, modifier: Modifier) {
    val day = LocalDate.now().plusDays(model.chargeDayOffset.toLong())
    val dayLabel = day.format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ru")))
    ICarCard(modifier) {
        Text("Принято", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Эта сессия", color = ICarColors.TextMuted, fontSize = 12.sp)
                Text(
                    model.chargeAddedKwh?.let { "${fmt1(it)} кВт·ч" } ?: EmptyMark,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (model.chargeAddedKwh == null) ICarColors.TextMuted else ICarColors.BatteryGreen,
                )
                Text(
                    model.chargeAddedKm?.let { "+$it км" } ?: "запас $EmptyMark",
                    color = ICarColors.TextSecondary,
                    fontSize = 13.sp,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("За дату", color = ICarColors.TextMuted, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DayStep("−") { model.chargeDayOffset -= 1 }
                    Text(
                        dayLabel,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    DayStep("+") { if (model.chargeDayOffset < 0) model.chargeDayOffset += 1 }
                }
                Text(
                    "${fmt1(model.chargeDayKwh)} кВт·ч",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ICarColors.TextPrimary,
                )
            }
        }
        Text(
            "из прироста заряда, не со станции",
            color = ICarColors.TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun DayStep(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = ICarColors.TextPrimary,
        fontSize = 18.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(ICarColors.CardSurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun ChargeChartCard(model: DashViewModel, state: DashState, modifier: Modifier) {
    var minutes by remember { mutableIntStateOf(180) }
    val window = windowByTime(state.history, minutes)
    ICarCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("График заряда", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            ChoiceRow(
                options = listOf("30 мин", "3 ч", "12 ч"),
                selected = when (minutes) {
                    30 -> "30 мин"
                    720 -> "12 ч"
                    else -> "3 ч"
                },
                accent = ICarColors.TextPrimary,
                onSelect = {
                    minutes = when {
                        it.startsWith("30") -> 30
                        it.startsWith("12") -> 720
                        else -> 180
                    }
                },
            )
        }
        ChargeTrace(window, Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp))
        Text(
            "зелёная линия — заряд, %   ·   синяя — мощность с кабеля, кВт",
            color = ICarColors.TextMuted,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun ChargeTrace(history: List<PowerSample>, modifier: Modifier) {
    Canvas(modifier) {
        if (history.size < 2) return@Canvas
        val t0 = history.first().tMillis
        val t1 = history.last().tMillis
        val span = (t1 - t0).coerceAtLeast(1L).toFloat()
        fun xOf(sample: PowerSample) = size.width * (sample.tMillis - t0) / span
        val soc = history.mapNotNull { sample ->
            sample.soc?.let { Offset(xOf(sample), size.height * (1f - it / 100f)) }
        }
        val powers = history.mapNotNull { it.chargeInKw }
        val peak = (powers.maxOrNull() ?: 0f).coerceAtLeast(1f)
        val kw = history.mapNotNull { sample ->
            sample.chargeInKw?.let { Offset(xOf(sample), size.height * (1f - it / peak)) }
        }
        fun stroke(points: List<Offset>, color: Color) {
            if (points.size < 2) return
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(path, color, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        stroke(soc, ICarColors.BatteryGreen)
        stroke(kw, ICarColors.ConsumptionBlue)
    }
}

@Composable
private fun DriveEnergy(model: DashViewModel, state: DashState, modifier: Modifier) {
    val series = windowByTime(state.history, model.chartMinutes)
    val latest = series.lastOrNull()
    val batteryKw = state.batteryKw
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ICarCard(Modifier.weight(1.4f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Мощность", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                ChoiceRow(
                    options = listOf("3 мин", "10 мин", "30 мин"),
                    selected = "${model.chartMinutes} мин",
                    accent = ICarColors.TextPrimary,
                    onSelect = { model.chartMinutes = it.substringBefore(" ").toInt() },
                )
            }
            EnergyChart(series, model.chartMinutes, modifier = Modifier.weight(1f).fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                PowerStat("Генерация", "${fmt1OrEmpty(state.generationKw ?: latest?.generationKw)} кВт", ICarColors.FuelOrange)
                PowerStat("Рекуперация", "${fmt1OrEmpty(state.regenKw ?: latest?.regenKw)} кВт", ICarColors.BatteryGreen)
                PowerStat("Затрата", "${fmt1OrEmpty(state.consumptionKw ?: latest?.consumptionKw)} кВт", ICarColors.StatusDanger)
                PowerStat("Баланс", "${fmtSignedOrEmpty(batteryKw)} кВт", ICarColors.ConsumptionBlue)
            }
        }
        Row(Modifier.weight(0.7f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowCard(state, latest, batteryKw, Modifier.weight(1.2f))
            RpmCard(state, Modifier.weight(0.8f))
            EvChargeCard(state, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PowerStat(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(label, color = ICarColors.TextSecondary, fontSize = 12.sp)
        Text(
            value,
            color = if (value.startsWith(EmptyMark)) ICarColors.TextMuted else color,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun FlowCard(state: DashState, latest: PowerSample?, batteryKw: Float?, modifier: Modifier) {
    ICarCard(modifier) {
        Text("Поток энергии", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "ДВС  →  генератор  →  батарея  →  передний и задний моторы",
            color = ICarColors.TextSecondary,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "ДВС  ${state.iceRpm?.let { "${fmtRpm(it)} об/мин" } ?: EmptyMark}",
            fontSize = 14.sp,
            color = if (state.iceRpm == null) ICarColors.TextMuted else ICarColors.TextPrimary,
        )
        Text(
            "Генератор  ${fmt1OrEmpty(state.generationKw ?: latest?.generationKw)} кВт",
            color = if (state.generationKw == null && latest?.generationKw == null) ICarColors.TextMuted else ICarColors.FuelOrange,
            fontSize = 14.sp,
        )
        Text(
            "Баланс  ${fmtSignedOrEmpty(batteryKw)} кВт",
            fontSize = 14.sp,
            color = if (batteryKw == null) ICarColors.TextMuted else ICarColors.ConsumptionBlue,
        )
        val flowConsumption = state.consumptionKw ?: latest?.consumptionKw
        val flowRegen = state.regenKw ?: latest?.regenKw
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Расход  ${fmt1OrEmpty(flowConsumption)} кВт",
                color = if (flowConsumption == null) ICarColors.TextMuted else ICarColors.StatusDanger,
                fontSize = 14.sp,
            )
            Text(
                "   ·   рекуп. ${fmt1OrEmpty(flowRegen)}",
                color = if (flowRegen == null) ICarColors.TextMuted else ICarColors.BatteryGreen,
                fontSize = 14.sp,
            )
        }
    }
}

@Composable
private fun RpmCard(state: DashState, modifier: Modifier) {
    ICarCard(modifier) {
        CardTitle("Обороты", R.drawable.ic_w_rpm, ICarColors.TextSecondary)
        Spacer(Modifier.weight(1f))
        RpmLine("ДВС", state.iceRpm)
        RpmLine("передний", state.motorFrontRpm)
        RpmLine("задний", state.motorRearRpm)
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun RpmLine(label: String, rpm: Int?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Bottom) {
        Text(label, color = ICarColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(
            fmtRpmOrEmpty(rpm),
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (rpm == null) ICarColors.TextMuted else ICarColors.TextPrimary,
        )
        Text("  об/мин", color = ICarColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 2.dp))
    }
}

@Composable
private fun EvChargeCard(state: DashState, modifier: Modifier) {
    ICarCard(modifier) {
        CardTitle("Состояние зарядки", R.drawable.ic_w_charge, ICarColors.BatteryGreen)
        Spacer(Modifier.height(8.dp))
        Text(
            state.evChargeLabel ?: EmptyMark,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = if (state.evChargeLabel == null) ICarColors.TextMuted else ICarColors.TextPrimary,
        )
        Text(
            state.evChargeCode?.let { "EV_CHARGE_STATE · код $it" } ?: "EV_CHARGE_STATE",
            color = ICarColors.TextMuted,
            fontSize = 12.sp,
        )
        Text(
            when (state.acChargerConnected) {
                true -> "Кабель AC подключён"
                false -> "Кабель AC не подключён"
                null -> "Кабель AC $EmptyMark"
            },
            color = if (state.acChargerConnected == null) ICarColors.TextMuted else ICarColors.TextPrimary,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            state.chargeStatusCode?.let { "Зарядка · ${SignalLabels.chargeStatus(it)}" } ?: "Зарядка $EmptyMark",
            color = if (state.chargeStatusCode == null) ICarColors.TextMuted else ICarColors.TextSecondary,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            state.chargeKw?.let { "Розетка ${fmt1(it)} кВт" } ?: "Розетка $EmptyMark",
            color = if (state.chargeKw == null) ICarColors.TextMuted else ICarColors.BatteryGreen,
            fontSize = 14.sp,
        )
    }
}
