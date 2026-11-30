package dev.icarv27.dash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
@Composable
fun StateScreen(model: DashViewModel) {
    val state = model.state
    val link = when {
        state.sandboxVhal -> state.vehicleLinkNote ?: "Демо‑VHAL · нет доступа к Chery"
        state.online -> "Онлайн" + state.vehicleMake?.let { " · $it" }.orEmpty()
        else -> state.vehicleLinkNote ?: "нет сигнала"
    }
    val generation = state.generationKw
    val regen = state.regenKw
    val consumption = state.consumptionKw
    var climateOpen by remember { mutableStateOf(false) }
    val speedBit = state.speedKmh?.let { "${fmt0(it)} км/ч" }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ScreenTitle(
                    "Состояние автомобиля",
                    listOfNotNull(link, speedBit).joinToString(" · "),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                MeasureChip(model)
                if (model.measureActive && model.measureNote.isNotBlank()) {
                    Text(
                        model.measureNote,
                        color = ICarColors.StatusWarning,
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        Row(Modifier.weight(1.55f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Бензобак слева у машины — карточка бензина слева; зарядка справа.
            ReserveCard(
                title = "Бензин",
                hint = "Топливная система",
                icon = R.drawable.ic_w_fuel,
                accent = ICarColors.FuelOrange,
                absolute = fmt0OrEmpty(state.fuelLiters),
                unit = "л",
                percent = state.fuelPercent?.let { "${fmt0(it)}%" } ?: EmptyMark,
                range = state.fuelRangeKm?.let { "$it км" } ?: EmptyMark,
                fraction = state.fuelPercent?.div(100f),
                gapHint = fuelGapHint(state.fuelLiters),
                modifier = Modifier.weight(1f),
                side = {
                    SharePie(
                        listOf(
                            "тяга" to state.driveOilPercent,
                            "климат" to state.airOilPercent,
                            "прочее" to state.otherOilPercent,
                        ),
                        listOf(ICarColors.FuelOrange, Color(0xFFFBBF24), ICarColors.TextSecondary),
                    )
                },
                extra = {
                    Column(horizontalAlignment = Alignment.End) {
                        val rate = model.iceFuelPer100
                        Text(
                            "расход ${rate?.let { "${fmt1(it)} л/100 км" } ?: EmptyMark}",
                            color = if (rate == null) ICarColors.TextMuted else ICarColors.FuelOrange,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                        val rpm = state.iceRpm
                        Text(
                            "обороты ${rpm?.let { "${fmtRpm(it)} об/мин" } ?: EmptyMark}",
                            color = if (rpm == null) ICarColors.TextMuted else ICarColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                },
            )
            CarHeroCard(
                state = state,
                measuring = model.measureActive,
                measureKm = model.measureKm,
                bodyColor = model.bodyColor,
                driveMode = model.driveModeOrDefault,
                pedestrianOn = state.pedestrianSound == 1,
                pedestrianEnabled = state.online,
                onPedestrian = { model.togglePedestrianSound() },
                modifier = Modifier.weight(1.15f).fillMaxHeight(),
            )
            ReserveCard(
                title = "Батарея",
                hint = "Высоковольтная система",
                icon = R.drawable.ic_w_battery,
                accent = ICarColors.BatteryGreen,
                absolute = fmt1OrEmpty(state.batteryKwh ?: derivedBatteryKwh(state.batterySoc)),
                unit = "кВт·ч",
                percent = state.batterySoc?.let { "${fmt0(it)}%" } ?: EmptyMark,
                range = state.batteryRangeKm?.let { "$it км" } ?: EmptyMark,
                fraction = state.batterySoc?.div(100f),
                gapHint = batteryGapHint(state.batterySoc),
                modifier = Modifier.weight(1f),
                side = {
                    SharePie(
                        listOf(
                            "тяга" to state.driveElecPercent,
                            "климат" to state.airElecPercent,
                            "прочее" to state.otherElecPercent,
                        ),
                        listOf(ICarColors.BatteryGreen, ICarColors.ConsumptionBlue, ICarColors.TextSecondary),
                    )
                },
                extra = {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "расход ${state.consumptionKw?.let { "${fmt1(it)} кВт" } ?: EmptyMark}",
                            color = if (state.consumptionKw == null) ICarColors.TextMuted else ICarColors.StatusDanger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "рекуперация ${state.regenKw?.let { "${fmt1(it)} кВт" } ?: EmptyMark}",
                            color = if (state.regenKw == null) ICarColors.TextMuted else ICarColors.BatteryGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        state.chargeKw?.let {
                            Text(
                                "зарядка ${fmt1(it)} кВт",
                                color = ICarColors.ConsumptionBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                },
            )
        }
        Row(Modifier.weight(1.34f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ClimateCard(
                state,
                Modifier.weight(1f),
                onOpen = { climateOpen = true },
                onRecovery = { model.setRecoveryLevel(it) },
                onEnergyMode = { model.setEnergyMode(it) },
            )
            TpmsCard(
                state.tpms,
                Modifier.weight(1f),
                plaqueWidth = 48.dp,
                plaqueHeight = 36.dp,
                compact = true,
            )
            DriveCard(state, Modifier.weight(1f))
        }
        Row(Modifier.weight(1.22f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ChartCard(model, state, generation, regen, consumption, Modifier.weight(1.45f))
            EfficiencyCard(model, Modifier.weight(1f))
        }
    }
    if (climateOpen) {
        ClimateSheet(state, onDismiss = { climateOpen = false })
    }
    model.measureSaveDraft?.let { draft ->
        MeasureSaveDialog(
            draft,
            onSave = { model.commitMeasure(it) },
            onDismiss = { model.discardMeasureDraft() },
        )
    }
    }
}

@Composable
private fun MeasureSaveDialog(
    draft: MeasureRecord,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(draft.id) { mutableStateOf("") }
    val summary = buildList {
        add("${fmt1(draft.km)} км")
        draft.batteryKwh?.let { add(if (draft.charging) "шла зарядка" else "${fmt1(it)} кВт·ч") }
        draft.fuelL?.let { add(if (draft.refueled) "была заправка" else "${fmt1(it)} л") }
    }.joinToString(" · ")
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(ICarColors.CardSurface)
                .padding(20.dp),
        ) {
            Text("Сохранить замер", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(summary, color = ICarColors.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            BasicTextField(
                value = name,
                onValueChange = { name = it },
                textStyle = TextStyle(color = ICarColors.TextPrimary, fontSize = 18.sp, fontFamily = ICarFont),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ICarColors.CardSurfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                decorationBox = { inner ->
                    Box {
                        if (name.isEmpty()) {
                            Text("Название, например дом — работа", color = ICarColors.TextMuted, fontSize = 16.sp)
                        }
                        inner()
                    }
                },
            )
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Не сохранять",
                    color = ICarColors.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
                Text(
                    "Сохранить",
                    color = ICarColors.BgPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(ICarColors.BatteryGreen)
                        .clickable { onSave(name) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun MeasureChip(model: DashViewModel) {
    val active = model.measureActive
    Text(
        if (active) "Стоп замер" else "Замерить пробег",
        color = ICarColors.BgPrimary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) ICarColors.StatusWarning else ICarColors.ConsumptionBlue)
            .clickable { model.toggleMeasureTrip() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun CarHeroCard(
    state: DashState,
    measuring: Boolean,
    measureKm: Float?,
    bodyColor: BodyColor,
    driveMode: DriveMode,
    pedestrianOn: Boolean,
    pedestrianEnabled: Boolean,
    onPedestrian: () -> Unit,
    modifier: Modifier,
) {
    Box(modifier.clip(RoundedCornerShape(16.dp))) {
        CarStage(
            mode = driveMode,
            color = bodyColor,
            modifier = Modifier.fillMaxSize(),
        )
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeroPill(driveMode.title)
            HeroPill(state.odometerKm?.let { "${fmt0(it)} км" } ?: EmptyMark)
            HeroPill(state.gear ?: EmptyMark)
        }
        MileageBadge(
            "Поездка A",
            state.tripAKm?.let { "${fmt1(it)} км" } ?: EmptyMark,
            Modifier.align(Alignment.BottomStart).padding(10.dp),
        )
        MileageBadge(
            if (measuring) "Замер" else "После сброса",
            if (measuring) {
                measureKm?.let { "${fmt1(it)} км" } ?: EmptyMark
            } else {
                state.tripKm?.let { "${fmt1(it)} км" } ?: EmptyMark
            },
            Modifier.align(Alignment.BottomEnd).padding(10.dp),
        )
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
                .size(52.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(enabled = pedestrianEnabled, onClick = onPedestrian)
                .semantics {
                    contentDescription = if (pedestrianOn) {
                        "Звук для пешеходов включён"
                    } else {
                        "Звук для пешеходов выключен"
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(
                    if (pedestrianOn) R.drawable.ic_speaker else R.drawable.ic_speaker_off,
                ),
                contentDescription = null,
                // Выкл — оранжевый mute; вкл — серый динамик со звуком.
                tint = if (pedestrianOn) {
                    Color.White.copy(alpha = 0.45f)
                } else {
                    ICarColors.FuelOrange
                },
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun HeroPill(text: String) {
    Text(
        text,
        color = if (text == EmptyMark) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.9f),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun MileageBadge(label: String, value: String, modifier: Modifier, note: String? = null) {
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.5f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
        Text(
            value,
            color = if (value == EmptyMark) ICarColors.TextMuted else Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
        )
        if (note != null) {
            Text(note, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun ReserveCard(
    title: String,
    hint: String,
    icon: Int,
    accent: Color,
    absolute: String,
    unit: String,
    percent: String,
    range: String,
    fraction: Float?,
    gapHint: String,
    modifier: Modifier,
    side: @Composable (() -> Unit)? = null,
    extra: @Composable (() -> Unit)? = null,
) {
    ICarCard(modifier, padding = 16.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CardTitle(title, icon, accent)
            Spacer(Modifier.weight(1f))
            extra?.invoke()
        }
        Row(Modifier.weight(1f).fillMaxWidth().padding(top = 2.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Text(hint, color = ICarColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        absolute,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (absolute == EmptyMark) ICarColors.TextMuted else ICarColors.TextPrimary,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        "  $unit",
                        color = ICarColors.TextSecondary,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        percent,
                        color = if (percent == EmptyMark) ICarColors.TextMuted else accent,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Text(
                        "   $range",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (range == EmptyMark) ICarColors.TextMuted else ICarColors.TextPrimary,
                        maxLines = 1,
                    )
                }
                Text(
                    gapHint,
                    color = if (gapHint.endsWith(EmptyMark)) ICarColors.TextMuted else ICarColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                )
                Spacer(Modifier.weight(1f))
            }
            if (side != null) {
                Box(
                    Modifier.fillMaxHeight().padding(start = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    side()
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        MarkedMeter(fraction, accent)
    }
}

@Composable
private fun ClimateCard(
    state: DashState,
    modifier: Modifier,
    onOpen: () -> Unit,
    onRecovery: (Int) -> Unit,
    onEnergyMode: (Int) -> Unit,
) {
    val setpoint = joinPair(
        state.cabinTempC?.let { fmt1(it) },
        state.passengerTempC?.let { fmt1(it) },
    )
    val batt12 = when {
        state.ebsVoltage != null && state.ebsSocPercent != null ->
            "${fmt1(state.ebsVoltage)} В (${fmt0(state.ebsSocPercent)}%)"
        state.ebsVoltage != null -> "${fmt1(state.ebsVoltage)} В"
        state.ebsSocPercent != null -> "${fmt0(state.ebsSocPercent)}%"
        else -> EmptyMark
    }
    ICarCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(ICarColors.TextSecondary.copy(alpha = 0.16f))
                    .clickable(onClick = onOpen),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_w_temp),
                    contentDescription = "Климат",
                    tint = ICarColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text("  Прочее", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(6.dp))
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            Row(Modifier.fillMaxWidth()) {
                ClimateCell("ОЖ ДВС", state.coolantIceC?.let { "${fmt0(it)}°" } ?: EmptyMark, Modifier.weight(1f))
                ClimateCell("За бортом", state.outdoorTempC?.let { "${fmt0(it)}°" } ?: EmptyMark, Modifier.weight(1f))
                ClimateCell("Установка салона", setpoint, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth()) {
                ClimateCell("АКБ 12 В", batt12, Modifier.weight(1f))
                SelectCell(
                    label = "Рекуперация",
                    value = SignalLabels.recoveryLevel(state.recoveryLevel, state.recoveryManualPercent),
                    options = SignalLabels.recoveryLevelChoices,
                    selectedCode = state.recoveryLevel,
                    onSelect = onRecovery,
                    modifier = Modifier.weight(1f),
                )
                SelectCell(
                    label = "Тип работы",
                    value = SignalLabels.energyMode(state.energyModeCode),
                    options = SignalLabels.energyModeChoices,
                    selectedCode = state.energyModeCode,
                    onSelect = onEnergyMode,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun joinPair(left: String?, right: String?): String = when {
    left != null && right != null -> "$left | $right"
    left != null -> left
    right != null -> right
    else -> EmptyMark
}

@Composable
private fun ClimateCell(label: String, value: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (value == EmptyMark) ICarColors.TextMuted else ICarColors.TextPrimary,
            maxLines = 1,
            softWrap = false,
        )
        Text(label, color = ICarColors.TextMuted, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
private fun SelectCell(
    label: String,
    value: String,
    options: List<Pair<Int, String>>,
    selectedCode: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Text(
                if (value == EmptyMark) "— ▾" else "$value ▾",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (value == EmptyMark) ICarColors.TextMuted else ICarColors.ConsumptionBlue,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { expanded = true }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = ICarColors.CardSurfaceElevated,
                modifier = Modifier.width(220.dp),
            ) {
                options.forEach { (code, title) ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                title,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (code == selectedCode) {
                                    ICarColors.ConsumptionBlue
                                } else {
                                    ICarColors.TextPrimary
                                },
                            )
                        },
                        onClick = {
                            expanded = false
                            onSelect(code)
                        },
                        colors = MenuDefaults.itemColors(
                            textColor = ICarColors.TextPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .padding(horizontal = 12.dp),
                    )
                }
            }
        }
        Text(label, color = ICarColors.TextMuted, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
private fun ClimateSheet(state: DashState, onDismiss: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(ICarColors.CardSurface)
                .clickable(onClick = {})
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Климат", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            ClimateLine("Подогрев водителя", heatLabel(state.driverSeatHeat))
            ClimateLine("Подогрев пассажира", heatLabel(state.passengerSeatHeat))
            ClimateLine("Подогрев задний левый", heatLabel(state.rearLeftSeatHeat))
            ClimateLine("Подогрев задний правый", heatLabel(state.rearRightSeatHeat))
            ClimateLine("Лобовое", heatLabel(state.frontDemist))
            ClimateLine("Направление воздуха", state.hvacAirMode?.let { "код $it" } ?: EmptyMark)
            ClimateLine("Интенсивность", state.hvacBlowLevel?.let { "$it" } ?: EmptyMark)
            Text(
                "Запись в машину не отправляется: метод адаптера не подтверждён.",
                color = ICarColors.TextMuted,
                fontSize = 12.sp,
            )
        }
    }
}

private fun heatLabel(value: Int?): String = when (value) {
    null -> EmptyMark
    0 -> "выкл"
    else -> "вкл $value"
}

@Composable
private fun ClimateLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = ICarColors.TextSecondary, fontSize = 14.sp)
        Text(
            value,
            color = if (value == EmptyMark) ICarColors.TextMuted else ICarColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DriveCard(state: DashState, modifier: Modifier) {
    ICarCard(modifier) {
        CardTitle("Управление", R.drawable.ic_nav_state, ICarColors.TextSecondary)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DriveReading("Положение руля", state.steerWheelAngle?.let { fmt0(it) } ?: EmptyMark)
                DriveReading("Тапка в полу", state.accelPedal?.let { "${fmt0(it)}%" } ?: EmptyMark)
            }
            DriveReading(
                "Текущая скорость",
                state.speedKmh?.let { "${fmt0(it)} км/ч" } ?: EmptyMark,
                Modifier.weight(1f),
            )
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Полная шкала мощности", color = ICarColors.TextMuted, fontSize = 11.sp, maxLines = 1)
            Text(
                state.totalPowerDisplay?.let { fmt0(it) } ?: EmptyMark,
                color = if (state.totalPowerDisplay == null) ICarColors.TextMuted else ICarColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        PowerScale(state.totalPowerDisplay)
    }
}

@Composable
private fun DriveReading(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (value == EmptyMark) ICarColors.TextMuted else ICarColors.TextPrimary,
            maxLines = 1,
            softWrap = false,
        )
        Text(label, color = ICarColors.TextMuted, fontSize = 11.sp, maxLines = 1, softWrap = false)
    }
}

/** FUNCTION_TOTAL_POWER_DISPLAY в поездке 18 ноября: 0…178, отрицательных не было. */
private const val TotalPowerMax = 178f

@Composable
private fun PowerScale(value: Float?) {
    val fraction = value?.let { (it / TotalPowerMax).coerceIn(0f, 1f) }
    Column {
        Canvas(Modifier.fillMaxWidth().height(34.dp)) {
            val barHeight = 14.dp.toPx()
            val radius = CornerRadius(barHeight / 2f, barHeight / 2f)
            drawRoundRect(ICarColors.BgPrimary, size = Size(size.width, barHeight), cornerRadius = radius)
            drawRoundRect(
                ICarColors.CardBorder,
                size = Size(size.width, barHeight),
                cornerRadius = radius,
                style = Stroke(width = 1.5f),
            )
            if (fraction != null && fraction > 0f) {
                drawRoundRect(
                    ICarColors.ConsumptionBlue,
                    size = Size(size.width * fraction, barHeight),
                    cornerRadius = radius,
                )
            }
            val labelPaint = android.graphics.Paint().apply {
                color = ICarColors.TextSecondary.toArgb()
                textSize = 11.sp.toPx()
                isAntiAlias = true
            }
            val labelY = barHeight + 14.dp.toPx()
            labelPaint.textAlign = android.graphics.Paint.Align.LEFT
            drawContext.canvas.nativeCanvas.drawText("0", 0f, labelY, labelPaint)
            labelPaint.textAlign = android.graphics.Paint.Align.RIGHT
            drawContext.canvas.nativeCanvas.drawText("178", size.width, labelY, labelPaint)
        }
    }
}

@Composable
private fun ChartCard(
    model: DashViewModel,
    state: DashState,
    generation: Float?,
    regen: Float?,
    consumption: Float?,
    modifier: Modifier,
) {
    ICarCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardTitle("Генерация и затрата энергии", R.drawable.ic_nav_energy, ICarColors.ConsumptionBlue)
            Spacer(Modifier.weight(1f))
            ChoiceRow(
                options = listOf("3 мин", "10 мин", "30 мин"),
                selected = "${model.chartMinutes} мин",
                accent = ICarColors.TextPrimary,
                onSelect = { model.chartMinutes = it.substringBefore(" ").toInt() },
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SeriesChip("Расход", consumption?.let { "${fmt1(it)} кВт" }, consumption != null, Color(0xFFEF4444), Modifier.weight(1f))
            SeriesChip("Рекуперация", regen?.let { "${fmt1(it)} кВт" }, regen != null, Color(0xFF2EE59D), Modifier.weight(1f))
            SeriesChip("Генерация", generation?.let { "${fmt1(it)} кВт" }, generation != null, Color(0xFFF59E0B), Modifier.weight(1f))
            SeriesChip(
                "Баланс",
                state.batterySoc?.let { "${fmt0(it)}%" },
                state.batterySoc != null,
                Color(0xFF3B82F6),
                Modifier.weight(1f),
            )
        }
        val liveHistory = model.state.history
        val history = if (TripPreview.enabled && liveHistory.count { it.tMillis > 0L } < 2) {
            TripPreview.powerHistory()
        } else {
            liveHistory
        }
        val window = windowByTime(history, model.chartMinutes)
        val captions = when (model.chartMinutes) {
            10 -> listOf("10 мин назад", "7 мин", "3 мин", "сейчас")
            30 -> listOf("30 мин назад", "20 мин", "10 мин", "сейчас")
            else -> listOf("3 мин назад", "2 мин", "1 мин", "сейчас")
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp)) {
            EnergyChart(window, model.chartMinutes, modifier = Modifier.weight(1f).fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                captions.forEachIndexed { index, caption ->
                    Text(
                        caption,
                        modifier = Modifier.weight(1f),
                        color = ICarColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = when (index) {
                            0 -> TextAlign.Start
                            captions.lastIndex -> TextAlign.End
                            else -> TextAlign.Center
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SharePie(
    slices: List<Pair<String, Float?>>,
    colors: List<Color>,
) {
    val total = slices.sumOf { (it.second ?: 0f).toDouble() }.toFloat()
    Column(Modifier.width(118.dp), horizontalAlignment = Alignment.Start) {
        Canvas(Modifier.size(72.dp).align(Alignment.CenterHorizontally)) {
            val stroke = Stroke(width = 10.dp.toPx())
            val inset = 6.dp.toPx()
            val arc = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            if (total <= 0f) {
                drawArc(
                    ICarColors.TextMuted.copy(alpha = 0.35f),
                    0f,
                    360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arc,
                    style = stroke,
                )
            } else {
                var start = -90f
                slices.forEachIndexed { index, slice ->
                    val sweep = (slice.second ?: 0f) / total * 360f
                    if (sweep > 0f) {
                        drawArc(
                            colors[index],
                            start,
                            sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arc,
                            style = stroke,
                        )
                    }
                    start += sweep
                }
            }
        }
        slices.forEachIndexed { index, slice ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(colors[index]),
                )
                Text(
                    "  ${slice.first}  ${slice.second?.let { "${fmt0(it)}%" } ?: EmptyMark}",
                    color = ICarColors.TextPrimary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun SeriesChip(
    name: String,
    value: String?,
    active: Boolean,
    color: Color,
    modifier: Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) color.copy(alpha = 0.14f) else ICarColors.CardSurfaceElevated.copy(alpha = 0.35f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (active) color else color.copy(alpha = 0.28f)),
            )
            Text(
                "  $name",
                color = if (active) ICarColors.TextSecondary else ICarColors.TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f),
            )
            Text(
                value ?: EmptyMark,
                color = if (active) color else ICarColors.TextMuted,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun EfficiencyCard(model: DashViewModel, modifier: Modifier) {
    val state = model.state
    val ledger = model.tripLedger
    val measuring = model.measureActive
    val socNow = if (measuring) state.batterySoc ?: model.measureSocNow else state.batterySoc
    val fuelNow = if (measuring) state.fuelPercent ?: model.measureFuelPctNow else state.fuelPercent
    val totalKm = if (measuring) ledger.distanceKm else ledger.observedKm
    ICarCard(modifier, padding = 12.dp) {
        CardTitle("Эффективность поездки", R.drawable.ic_nav_trips, ICarColors.BatteryGreen)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconValue(
                R.drawable.ic_w_battery,
                ICarColors.BatteryGreen,
                spanPercent(ledger.socStart, socNow),
                "%",
                Modifier.weight(1f),
            )
            IconValue(
                R.drawable.ic_w_fuel,
                ICarColors.FuelOrange,
                spanPercent(ledger.fuelPctStart, fuelNow),
                "%",
                Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconValue(
                R.drawable.ic_w_speed,
                ICarColors.TextSecondary,
                ledger.avgKmh?.let { fmt0(it) } ?: EmptyMark,
                "км/ч",
                Modifier.weight(1f),
            )
            IconValue(
                R.drawable.ic_w_clock,
                ICarColors.TextSecondary,
                formatDrive(ledger.driveMs),
                "ч:мм",
                Modifier.weight(1f),
            )
            IconValue(
                R.drawable.ic_w_battery,
                ICarColors.BatteryGreen,
                ledger.kwhPer100?.let { fmt1(it) } ?: EmptyMark,
                "кВт·ч/100 км",
                Modifier.weight(1.25f),
            )
            IconValue(
                R.drawable.ic_w_fuel,
                ICarColors.FuelOrange,
                ledger.litersPer100?.let { fmt1(it) } ?: EmptyMark,
                "л/100 км",
                Modifier.weight(1.05f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconValue(
                R.drawable.ic_w_battery,
                ICarColors.BatteryGreen,
                kmText(ledger.electricKm),
                "км",
                Modifier.weight(1f),
            )
            IconValue(
                R.drawable.ic_w_fuel,
                ICarColors.FuelOrange,
                kmText(ledger.iceKm),
                "км",
                Modifier.weight(1f),
            )
            IconValue(
                R.drawable.ic_w_route,
                ICarColors.TextPrimary,
                kmText(totalKm),
                "км",
                Modifier.weight(1f),
            )
        }
    }
}

private fun spanPercent(start: Float?, now: Float?): String {
    if (start == null && now == null) return EmptyMark
    val left = start?.let { fmt0(it) } ?: EmptyMark
    val right = now?.let { fmt0(it) } ?: EmptyMark
    return "$left → $right"
}

private fun kmText(km: Float?): String = km?.let { fmt1(it) } ?: EmptyMark

private fun formatDrive(ms: Long?): String {
    if (ms == null) return EmptyMark
    val minutes = ms / 60_000L
    return "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"
}

@Composable
private fun IconValue(icon: Int, tint: Color, value: String, unit: String, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Column(Modifier.padding(start = 6.dp)) {
            Text(
                value,
                color = if (value == EmptyMark) ICarColors.TextMuted else ICarColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                unit,
                color = ICarColors.TextMuted,
                fontSize = 10.sp,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun batteryGapHint(soc: Float?): String {
    if (soc == null) return "до 100% $EmptyMark"
    val left = (100f - soc).coerceIn(0f, 100f)
    val kwh = left / 100f * DashState.PackKwhFallback
    return "до 100% ещё ${fmt1(kwh)} кВт·ч · ${fmt0(left)}%"
}

private fun fuelGapHint(liters: Float?): String {
    if (liters == null) return "до полного $EmptyMark"
    val left = (DashState.FuelTankLiters - liters).coerceAtLeast(0f)
    return "до полного ${fmt0(left)} л"
}

private val MeterMarks = listOf(0.80f, 0.50f, 0.40f, 0.20f, 0.10f)

@Composable
private fun MarkedMeter(fraction: Float?, color: Color) {
    Canvas(Modifier.fillMaxWidth().height(36.dp)) {
        val barHeight = 16.dp.toPx()
        val radius = CornerRadius(barHeight / 2f, barHeight / 2f)
        val bar = Size(size.width, barHeight)
        drawRoundRect(ICarColors.BgPrimary, size = bar, cornerRadius = radius)
        drawRoundRect(
            ICarColors.CardBorder,
            size = bar,
            cornerRadius = radius,
            style = Stroke(width = 1.5f),
        )
        val fill = fraction?.coerceIn(0f, 1f)
        if (fill != null && fill > 0f) {
            drawRoundRect(
                color,
                size = Size(size.width * fill, barHeight),
                cornerRadius = radius,
            )
        }
        val labelPaint = android.graphics.Paint().apply {
            this.color = ICarColors.TextSecondary.toArgb()
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = 11.sp.toPx()
            isAntiAlias = true
        }
        val labelY = barHeight + 15.dp.toPx()
        MeterMarks.forEach { mark ->
            val x = size.width * mark
            drawLine(
                Color.White.copy(alpha = 0.92f),
                start = Offset(x, 0f),
                end = Offset(x, barHeight),
                strokeWidth = 2.5f,
            )
            drawContext.canvas.nativeCanvas.drawText(
                "${(mark * 100).toInt()}%",
                x,
                labelY,
                labelPaint,
            )
        }
    }
}


