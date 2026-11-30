package dev.icarv27.dash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val tabs = listOf("План", "Обзор поездки", "История")
private val ValueCol = 78.dp

private data class ViewedTrack(
    val item: MeasureRecord,
    val points: List<Pair<Double, Double>>,
)

@Composable
fun TripsScreen(model: DashViewModel) {
    val state = model.state
    val preview = TripPreview.enabled
    // Пока идёт замер — живой snap; после «Стоп замер» держим до следующего старта.
    val live = when {
        model.measureActive -> model.tripSnap
        model.tripSnap.startedAt > 0L -> model.tripSnap
        preview -> TripPreview.live
        else -> null
    }
    val history = if (model.savedMeasures.isEmpty() && preview) TripPreview.history else model.savedMeasures
    val tripKm = state.tripKm ?: if (preview) TripPreview.tripKm else null
    val tripOilKm = state.tripOilKm ?: if (preview) TripPreview.tripOilKm else null
    val tripAKm = state.tripAKm ?: if (preview) TripPreview.tripAKm else null
    val tripAOilKm = state.tripAOilKm ?: if (preview) TripPreview.tripAOilKm else null
    val sinceChargeKm = state.sinceChargeKm ?: if (preview) TripPreview.sinceChargeKm else null
    val sinceRefuelKm = state.sinceRefuelKm ?: if (preview) TripPreview.sinceRefuelKm else null
    var tab by remember { mutableStateOf("Обзор поездки") }
    var confirmReset by remember { mutableStateOf(false) }
    var viewed by remember { mutableStateOf<ViewedTrack?>(null) }
    var viewingId by remember { mutableStateOf<Long?>(null) }
    var planOpen by remember { mutableStateOf<StoredPlan?>(null) }
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ScreenTitle(
                "Поездки",
                if (preview && !model.measureActive) {
                    "Демо на эмуляторе · цифры из записей 12–18.11"
                } else {
                    "Текущая поездка — наш замер. Справа счётчики машины"
                },
            )
            Row(Modifier.weight(1.18f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CurrentTripCard(
                    live = live,
                    measuring = model.measureActive || (preview && live?.active == true),
                    preview = preview && !model.measureActive,
                    modifier = Modifier.weight(1.45f).fillMaxHeight(),
                )
                CountersCard(
                    tripKm = tripKm,
                    tripOilKm = tripOilKm,
                    tripAKm = tripAKm,
                    tripAOilKm = tripAOilKm,
                    sinceChargeKm = sinceChargeKm,
                    sinceRefuelKm = sinceRefuelKm,
                    resetBusy = model.tripResetBusy,
                    resetNote = model.tripResetNote,
                    onReset = { confirmReset = true },
                    modifier = Modifier.weight(0.85f).fillMaxHeight(),
                )
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ChoiceRow(tabs, tab, Color.White) { tab = it }
            }
            ICarCard(Modifier.weight(1.05f), padding = 12.dp) {
                when (tab) {
                    "План" -> PlanTab(
                        plans = model.plannedRoutes,
                        onOpen = { planOpen = it },
                        onDelete = { model.deletePlanned(it.id) },
                    )
                    "История" -> HistoryTable(
                        items = history,
                        uploading = model.telemetryUploadingName,
                        busy = model.telemetryBusy,
                        viewingId = viewingId,
                        status = model.telemetryStatus,
                        onDelete = { if (!preview || model.savedMeasures.isNotEmpty()) model.deleteMeasure(it.id) },
                        onUpload = { model.uploadMeasure(it) },
                        onView = { item ->
                            if (viewingId != null) return@HistoryTable
                            viewingId = item.id
                            scope.launch {
                                val points = withContext(Dispatchers.IO) {
                                    model.trackOf(item.detail?.fileName)
                                }
                                viewed = ViewedTrack(item, points)
                                viewingId = null
                            }
                        },
                    )
                    else -> Overview(live)
                }
            }
        }
        if (confirmReset) {
            ConfirmReset(
                onDismiss = { confirmReset = false },
                onConfirm = {
                    confirmReset = false
                    model.resetTripA()
                },
            )
        }
        viewed?.let { pack ->
            TrackDialog(model, pack.item, pack.points) { viewed = null }
        }
        planOpen?.let { plan ->
            PlanDialog(plan.route) { planOpen = null }
        }
    }
}

@Composable
private fun CurrentTripCard(
    live: TripSnap?,
    measuring: Boolean,
    preview: Boolean,
    modifier: Modifier,
) {
    ICarCard(modifier, padding = 10.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_w_route),
                contentDescription = null,
                tint = ICarColors.BatteryGreen,
                modifier = Modifier.size(16.dp),
            )
            Text(
                "  Текущая поездка",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            StatusPill(
                when {
                    measuring && !preview -> "Идёт замер"
                    preview && live?.active == true -> "Демо-замер"
                    preview && live != null -> "Демо · завершён"
                    live != null && live.active -> "Идёт замер"
                    live != null -> "Замер завершён"
                    else -> "Нет замера"
                },
                active = live != null && (live.active || measuring),
            )
        }
        if (live == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Нажмите «Замерить пробег» на экране «Состояние»",
                    color = ICarColors.TextMuted,
                    fontSize = 14.sp,
                )
            }
            return@ICarCard
        }
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeroMetric(
                    value = live.km.let { "${fmt1(it)} км" },
                    label = "Одометр",
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .padding(horizontal = 10.dp)
                        .width(1.dp)
                        .height(34.dp)
                        .background(ICarColors.CardBorder),
                )
                HeroMetric(
                    value = formatDuration(live.totalMs),
                    label = "Общее время",
                    modifier = Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth()) {
                SubMetric("В пути", formatDuration(live.driveMs), Modifier.weight(1f))
                SubMetric("Простой", formatDuration(live.idleMs), Modifier.weight(1f))
                SubMetric(
                    "Средняя",
                    live.avgKmh?.let { "${fmt1(it)} км/ч" } ?: EmptyMark,
                    Modifier.weight(1f),
                    alignEnd = true,
                )
            }
            Row(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GaugeBlock(
                    title = "Бензин",
                    icon = R.drawable.ic_w_fuel,
                    accent = ICarColors.FuelOrange,
                    left = live.fuelStartL?.let { "${fmt0(it)} л" } ?: EmptyMark,
                    right = live.fuelNowL?.let { "${fmt0(it)} л" } ?: EmptyMark,
                    fraction = (live.fuelNowL ?: 0f) / DashState.FuelTankLiters,
                    events = live.refuels.map { "+${fmt1(it.addedL)} л · ${formatClock(it.at)}" },
                    modifier = Modifier.weight(1f),
                )
                GaugeBlock(
                    title = "Батарея",
                    icon = R.drawable.ic_bolt,
                    accent = ICarColors.BatteryGreen,
                    left = live.socStart?.let { "${fmt0(it)}%" } ?: EmptyMark,
                    right = live.socNow?.let { "${fmt0(it)}%" } ?: EmptyMark,
                    fraction = (live.socNow ?: 0f) / 100f,
                    events = live.charges.map { chargeLine(it) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CoordLine("Старт", formatCoord(live.startLat, live.startLon), Modifier.weight(1f))
                // Финиш известен только после «Стоп замер»; пока идёт — текущая точка.
                if (live.active || measuring) {
                    CoordLine(
                        "Сейчас",
                        formatCoord(live.endLat, live.endLon),
                        Modifier.weight(1f),
                    )
                } else {
                    CoordLine(
                        "Финиш",
                        formatCoord(live.endLat, live.endLon),
                        Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CountersCard(
    tripKm: Float?,
    tripOilKm: Float?,
    tripAKm: Float?,
    tripAOilKm: Float?,
    sinceChargeKm: Float?,
    sinceRefuelKm: Float?,
    resetBusy: Boolean,
    resetNote: String,
    onReset: () -> Unit,
    modifier: Modifier,
) {
    ICarCard(modifier, padding = 12.dp) {
        Text("Счётчики машины", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CarWindow(R.drawable.ic_eco, "После пробуждения", tripKm, tripOilKm)
            CarWindow(R.drawable.ic_w_route, "Поездка А", tripAKm, tripAOilKm)
            CarWindow(R.drawable.ic_bolt, "С зарядки", sinceChargeKm, null, oil = false)
            CarWindow(R.drawable.ic_w_fuel, "С заправки", null, sinceRefuelKm, elec = false)
        }
        if (resetNote.isNotBlank()) {
            Text(resetNote, color = ICarColors.TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Chip(
                if (resetBusy) "…" else "Сброс Поездки А",
                ICarColors.StatusWarning,
                enabled = !resetBusy,
                onClick = onReset,
            )
        }
    }
}

@Composable
private fun Overview(live: TripSnap?) {
    if (live == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "Нет данных замера",
                color = ICarColors.TextMuted,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        return
    }
    val drive = live.driveKwh
    val air = live.airKwh
    val other = live.otherKwh
    val sum = drive + air + other
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier
                .weight(1.05f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(ICarColors.CardSurfaceElevated)
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_bolt),
                    contentDescription = null,
                    tint = ICarColors.BatteryGreen,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    "  Расход ${fmt1(live.batterySpentKwh)} кВт·ч",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
                        EnergyDonut(drive, air, other, Modifier.fillMaxSize())
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                fmt1(live.batterySpentKwh),
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                "кВт·ч",
                                color = ICarColors.TextSecondary,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                Box(
                    Modifier
                        .padding(horizontal = 10.dp)
                        .width(1.dp)
                        .fillMaxHeight(0.72f)
                        .background(ICarColors.CardBorder),
                )
                Column(
                    Modifier
                        .weight(1.05f)
                        .padding(start = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    LegendRow("Тяга", drive, sum, ICarColors.BatteryGreen)
                    LegendRow("Климат", air, sum, ICarColors.FuelOrange)
                    LegendRow("Прочее", other, sum, ICarColors.TextSecondary)
                }
            }
        }
        Column(
            Modifier
                .weight(0.95f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(ICarColors.CardSurfaceElevated)
                .padding(14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_nav_settings),
                    contentDescription = null,
                    tint = ICarColors.TextSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Text("  Параметры", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            TripParamsFacts(live)
        }
    }
}

private fun driveModeLabel(code: Int?): String =
    if (code == null) EmptyMark else DriveMode.fromAdapter(code).title

@Composable
private fun TripParamsFacts(live: TripSnap) {
    Fact("Заряд", "${fmt1(live.batterySpentKwh)} кВт·ч")
    Fact("Бензин", "${fmt1(live.fuelUsedL)} л")
    Fact("Рекуперация", "${fmt1(live.regenKwh)} кВт·ч")
    Fact("Температура за бортом (средняя)", live.avgOutdoorC?.let { "${fmt1(it)}°" } ?: EmptyMark)
    Fact("Температура в Салоне (средняя)", live.avgCabinC?.let { "${fmt1(it)}°" } ?: EmptyMark)
    Fact("Средняя Скорость", live.avgKmh?.let { "${fmt1(it)} км/ч" } ?: EmptyMark)
    Fact(
        "Среднее Ускорение",
        when {
            live.maxAccel == null -> EmptyMark
            live.accelFromSpeed -> "${fmt1(live.maxAccel)} м/с² · оценка"
            else -> "${fmt1(live.maxAccel)} м/с²"
        },
    )
    Fact("Рекуперация, уровень", SignalLabels.recoveryLevel(live.recoveryLevel))
    Fact("Тип работы", SignalLabels.energyMode(live.energyModeCode))
    Fact("Режим езды", driveModeLabel(live.driveModeCode))
}

@Composable
private fun EnergyShareBlock(live: TripSnap, modifier: Modifier = Modifier) {
    val drive = live.driveKwh
    val air = live.airKwh
    val other = live.otherKwh
    val sum = drive + air + other
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_bolt),
                contentDescription = null,
                tint = ICarColors.BatteryGreen,
                modifier = Modifier.size(16.dp),
            )
            Text(
                "  Расход ${fmt1(live.batterySpentKwh)} кВт·ч",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(110.dp), contentAlignment = Alignment.Center) {
                EnergyDonut(drive, air, other, Modifier.fillMaxSize())
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(fmt1(live.batterySpentKwh), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("кВт·ч", color = ICarColors.TextSecondary, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LegendRow("Тяга", drive, sum, ICarColors.BatteryGreen)
                LegendRow("Климат", air, sum, ICarColors.FuelOrange)
                LegendRow("Прочее", other, sum, ICarColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun EnergyDonut(drive: Float, air: Float, other: Float, modifier: Modifier) {
    val sum = drive + air + other
    Canvas(modifier) {
        val stroke = size.minDimension * 0.15f
        val arcSize = Size(size.minDimension - stroke, size.minDimension - stroke)
        val topLeft = Offset(stroke / 2f, stroke / 2f)
        if (sum < 0.05f) {
            drawArc(
                ICarColors.CardBorder,
                -90f,
                360f,
                false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Butt),
            )
            return@Canvas
        }
        var start = -90f
        listOf(
            drive to ICarColors.BatteryGreen,
            air to ICarColors.FuelOrange,
            other to ICarColors.TextSecondary,
        ).forEach { (part, color) ->
            if (part <= 0f) return@forEach
            val sweep = part / sum * 360f
            drawArc(
                color,
                start,
                sweep,
                false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Butt),
            )
            start += sweep
        }
    }
}

@Composable
private fun LegendRow(label: String, value: Float, sum: Float, color: Color) {
    val pct = if (sum > 0.05f) value / sum * 100f else 0f
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text("  $label", color = ICarColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(
            if (sum > 0.05f) "${fmt1(value)} кВт·ч (${fmt0(pct)} %)" else EmptyMark,
            color = ICarColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun HistoryTable(
    items: List<MeasureRecord>,
    uploading: String,
    busy: Boolean,
    viewingId: Long?,
    status: String,
    onDelete: (MeasureRecord) -> Unit,
    onUpload: suspend (MeasureRecord) -> Boolean,
    onView: (MeasureRecord) -> Unit,
) {
    val scope = rememberCoroutineScope()
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Сохранённых поездок нет", color = ICarColors.TextMuted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Text(
            "Хранится ${items.size} из 25 поездок",
            color = ICarColors.TextMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        if (status.isNotBlank()) {
            Text(
                status,
                color = when {
                    status.startsWith("Ошибка") || status.contains("не найден") || status.contains("отложена") ->
                        ICarColors.StatusDanger
                    status.startsWith("Отправлено") -> ICarColors.BatteryGreen
                    else -> ICarColors.TextSecondary
                },
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        if (viewingId != null) {
            Text(
                "Собираю маршрут поездки…",
                color = ICarColors.BatteryGreen,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        HistoryHeader()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            items.forEachIndexed { index, item ->
                val snap = item.detail
                val file = snap?.fileName
                val zebra = if (index % 2 == 0) ICarColors.CardSurfaceElevated else Color.Transparent
                val assembling = viewingId == item.id
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(zebra)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HistoryCell(item.name, Modifier.weight(1.15f), bold = true)
                    HistoryCell(formatClock(item.endedAt), Modifier.weight(0.85f), muted = true)
                    HistoryCell("${fmt1(item.km)} км", Modifier.weight(0.7f))
                    HistoryCell(snap?.let { formatDuration(it.driveMs) } ?: EmptyMark, Modifier.weight(0.9f))
                    HistoryCell(snap?.let { formatDuration(it.idleMs) } ?: EmptyMark, Modifier.weight(0.9f))
                    HistoryCell(snap?.let { formatDuration(it.totalMs) } ?: EmptyMark, Modifier.weight(0.9f))
                    HistoryCell(snap?.avgKmh?.let { fmt0(it) } ?: EmptyMark, Modifier.weight(0.55f))
                    HistoryCell(batteryShort(snap), Modifier.weight(1.0f), color = ICarColors.BatteryGreen)
                    HistoryCell(fuelShort(snap), Modifier.weight(1.0f), color = ICarColors.FuelOrange)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (assembling) {
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ICarColors.BatteryGreen),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = ICarColors.BgPrimary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            IconAction(
                                R.drawable.ic_eye,
                                ICarColors.BatteryGreen,
                                "Посмотреть",
                                !file.isNullOrBlank() && viewingId == null,
                            ) {
                                onView(item)
                            }
                        }
                        IconAction(
                            R.drawable.ic_upload,
                            ICarColors.ConsumptionBlue,
                            if (uploading == file) "Отправка" else "Отправить на сервер",
                            !busy && !file.isNullOrBlank() && viewingId == null,
                        ) {
                            scope.launch { onUpload(item) }
                        }
                        IconAction(R.drawable.ic_trash, ICarColors.StatusDanger, "Удалить", viewingId == null) {
                            onDelete(item)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryHeader() {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(ICarColors.CardBorder.copy(alpha = 0.35f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HistoryCell("Название", Modifier.weight(1.15f), muted = true, bold = true)
        HistoryCell("Когда", Modifier.weight(0.85f), muted = true, bold = true)
        HistoryCell("Км", Modifier.weight(0.7f), muted = true, bold = true)
        HistoryCell("В пути", Modifier.weight(0.9f), muted = true, bold = true)
        HistoryCell("Простой", Modifier.weight(0.9f), muted = true, bold = true)
        HistoryCell("Всего", Modifier.weight(0.9f), muted = true, bold = true)
        HistoryCell("Ср.", Modifier.weight(0.55f), muted = true, bold = true)
        HistoryCell("Батарея", Modifier.weight(1.0f), muted = true, bold = true)
        HistoryCell("Бензин", Modifier.weight(1.0f), muted = true, bold = true)
        Spacer(Modifier.width(120.dp))
    }
}

@Composable
private fun HistoryCell(
    text: String,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
    bold: Boolean = false,
    color: Color? = null,
) {
    Text(
        text,
        modifier = modifier,
        color = when {
            text == EmptyMark -> ICarColors.TextMuted
            color != null && !muted -> color
            muted -> ICarColors.TextSecondary
            else -> ICarColors.TextPrimary
        },
        fontSize = 12.sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun IconAction(
    icon: Int,
    tint: Color,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) tint else ICarColors.CardBorder)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = description,
            tint = if (enabled) ICarColors.BgPrimary else ICarColors.TextMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun PlanTab(
    plans: List<StoredPlan>,
    onOpen: (StoredPlan) -> Unit,
    onDelete: (StoredPlan) -> Unit,
) {
    if (plans.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Планов с телефона пока нет",
                    color = ICarColors.TextMuted,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Отправьте маршрут со страницы телефона (QR в Настройках) по Wi‑Fi",
                    color = ICarColors.TextMuted,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Text(
            "Хранится для этой машины · ${plans.size}",
            color = ICarColors.TextMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            plans.forEach { plan ->
                val route = plan.route
                val first = route.stops.firstOrNull()?.clockLabel().orEmpty()
                val last = route.stops.lastOrNull()?.clockLabel().orEmpty()
                val window = when {
                    first.isNotBlank() && last.isNotBlank() && first != last -> "$first → $last"
                    first.isNotBlank() -> first
                    last.isNotBlank() -> last
                    else -> ""
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ICarColors.CardSurfaceElevated)
                        .clickable { onOpen(plan) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(route.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            buildString {
                                append("${route.stops.size} точек")
                                if (window.isNotBlank()) append(" · $window")
                            },
                            color = ICarColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Text(
                            "принят ${formatClock(plan.receivedAt)}",
                            color = ICarColors.TextMuted,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    IconAction(R.drawable.ic_eye, ICarColors.BatteryGreen, "Открыть") { onOpen(plan) }
                    IconAction(R.drawable.ic_trash, ICarColors.StatusDanger, "Удалить") { onDelete(plan) }
                }
            }
        }
    }
}

@Composable
private fun PlanDialog(plan: PlannedRoute, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .fillMaxWidth(0.72f)
                .fillMaxHeight(0.8f)
                .clip(RoundedCornerShape(16.dp))
                .background(ICarColors.CardSurface)
                .padding(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(plan.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Chip("Закрыть", ICarColors.TextSecondary, onClick = onClose)
            }
            Column(
                Modifier
                    .padding(top = 10.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                plan.stops.forEachIndexed { index, stop ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ICarColors.CardSurfaceElevated)
                            .padding(10.dp),
                    ) {
                        Text(
                            "${index + 1}. ${stop.kindLabel()} · ${stop.name}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val facts = listOfNotNull(
                            stop.clockLabel().takeIf { it.isNotBlank() },
                            stop.batteryPct?.let { "батарея ${it.toInt()}%" },
                            stop.fuelLiters?.let { "бензин ${fmt1(it.toFloat())} л" },
                            stop.note.takeIf { it.isNotBlank() },
                        )
                        if (facts.isNotEmpty()) {
                            Text(
                                facts.joinToString(" · "),
                                color = ICarColors.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackDialog(
    model: DashViewModel,
    item: MeasureRecord,
    points: List<Pair<Double, Double>>,
    onClose: () -> Unit,
) {
    val snap = item.detail
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .fillMaxWidth(0.88f)
                .fillMaxHeight(0.9f)
                .clip(RoundedCornerShape(16.dp)),
        ) {
            ICarCard(Modifier.fillMaxSize(), padding = 16.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(item.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Chip("Закрыть", ICarColors.TextSecondary, onClick = onClose)
                }
                Text(
                    "${fmt1(item.km)} км · ${snap?.let { formatDuration(it.totalMs) } ?: EmptyMark} · батарея ${batteryShort(snap)} · бензин ${fuelShort(snap)}" +
                        if (points.isEmpty()) " · GPS-точек нет" else " · ${points.size} точек GPS",
                    color = ICarColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                )
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1.15f).fillMaxHeight()) {
                        Text(
                            "Маршрут",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                        TripMap(
                            points = points,
                            online = model.mapBasemap,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (snap != null) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ICarColors.CardSurfaceElevated)
                                    .padding(12.dp),
                            ) {
                                EnergyShareBlock(snap)
                            }
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ICarColors.CardSurfaceElevated)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Text("Параметры", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                TripParamsFacts(snap)
                            }
                        } else {
                            Text(
                                "Нет сохранённой статистики по этой поездке",
                                color = ICarColors.TextMuted,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfirmReset(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(ICarColors.CardSurface)
                .padding(20.dp),
        ) {
            Text("Сбросить поездку А?", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                "Обнулится длинный счётчик машины. Наш замер это не трогает.",
                color = ICarColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip("Отмена", ICarColors.TextSecondary, onClick = onDismiss)
                Chip("Сброс", ICarColors.StatusDanger, onClick = onConfirm)
            }
        }
    }
}

@Composable
private fun CarWindow(
    icon: Int,
    title: String,
    elecKm: Float?,
    oilKm: Float?,
    elec: Boolean = true,
    oil: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ICarColors.CardSurfaceElevated)
            .border(1.dp, ICarColors.CardBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = when {
                elec && !oil -> ICarColors.BatteryGreen
                oil && !elec -> ICarColors.FuelOrange
                else -> ICarColors.TextSecondary
            },
            modifier = Modifier.size(16.dp),
        )
        Text(
            title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = ICarColors.TextSecondary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        CounterValue(
            if (elec) elecKm?.let { "${fmt1(it)} км" } else null,
            if (elec && elecKm != null) ICarColors.BatteryGreen else ICarColors.TextMuted,
        )
        CounterValue(
            if (oil) oilKm?.let { "${fmt1(it)} км" } else null,
            if (oil && oilKm != null) ICarColors.FuelOrange else ICarColors.TextMuted,
        )
    }
}

@Composable
private fun CounterValue(text: String?, color: Color) {
    Text(
        text ?: "",
        modifier = Modifier.width(ValueCol),
        color = color,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.End,
        maxLines = 1,
    )
}

@Composable
private fun HeroMetric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = ICarColors.TextPrimary)
        Text(label, color = ICarColors.TextMuted, fontSize = 11.sp)
    }
}

@Composable
private fun SubMetric(label: String, value: String, modifier: Modifier = Modifier, alignEnd: Boolean = false) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start,
    ) {
        Text(label, color = ICarColors.TextMuted, fontSize = 12.sp)
        Text(
            "  $value",
            color = if (value == EmptyMark) ICarColors.TextMuted else ICarColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun GaugeBlock(
    title: String,
    icon: Int,
    accent: Color,
    left: String,
    right: String,
    fraction: Float,
    events: List<String>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ICarColors.CardSurfaceElevated)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
            Text("  $title", color = ICarColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                left,
                color = if (left == EmptyMark) ICarColors.TextMuted else accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                right,
                color = if (right == EmptyMark) ICarColors.TextMuted else accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(3.dp))
        Meter(fraction.coerceIn(0f, 1f), accent)
        if (events.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                events.forEach { line ->
                    Text(
                        line,
                        color = accent,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CoordLine(label: String, value: String, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(
            painterResource(R.drawable.ic_nav_trips),
            contentDescription = null,
            tint = ICarColors.TextSecondary,
            modifier = Modifier.size(14.dp),
        )
        Text("$label  ", color = ICarColors.TextMuted, fontSize = 11.sp)
        Text(
            value,
            color = if (value == EmptyMark || value == "ещё в пути") ICarColors.TextMuted else ICarColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StatusPill(text: String, active: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) ICarColors.BatteryGreen.copy(alpha = 0.16f) else ICarColors.CardSurfaceElevated)
            .border(
                1.dp,
                if (active) ICarColors.BatteryGreen.copy(alpha = 0.55f) else ICarColors.CardBorder,
                RoundedCornerShape(999.dp),
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        if (active) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(ICarColors.BatteryGreen),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            color = if (active) ICarColors.BatteryGreen else ICarColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            color = ICarColors.TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (value == EmptyMark) ICarColors.TextMuted else ICarColors.TextPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun Chip(label: String, accent: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        label,
        color = if (enabled) ICarColors.BgPrimary else ICarColors.TextMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (enabled) accent else ICarColors.CardBorder)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

private fun batteryShort(snap: TripSnap?): String {
    if (snap == null) return EmptyMark
    val start = snap.socStart
    val now = snap.socNow
    if (start == null && now == null) return EmptyMark
    return "${start?.let { "${fmt0(it)}%" } ?: EmptyMark}→${now?.let { "${fmt0(it)}%" } ?: EmptyMark}"
}

private fun fuelShort(snap: TripSnap?): String {
    if (snap == null) return EmptyMark
    val start = snap.fuelStartL
    val now = snap.fuelNowL
    if (start == null && now == null) return EmptyMark
    return "${start?.let { "${fmt0(it)}л" } ?: EmptyMark}→${now?.let { "${fmt0(it)}л" } ?: EmptyMark}"
}

private fun chargeLine(charge: ChargeMark): String {
    val from = formatClock(charge.connectedAt)
    val to = charge.disconnectedAt?.let { formatClock(it) } ?: "кабель подключён"
    val added = charge.addedKwh?.let { "+${fmt1(it)} кВт·ч" }
    val pct = charge.addedPercent?.let { "+${fmt0(it)} %" }
    return listOfNotNull("Зарядка $from — $to", added, pct).joinToString(" · ")
}
