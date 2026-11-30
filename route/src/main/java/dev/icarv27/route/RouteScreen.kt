package dev.icarv27.route

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

private data class PlannedRoute(
    val asset: String,
    val title: String,
    val summary: String,
)

private val PlannedRoutes = listOf(
    PlannedRoute("samara-kursk.json", "Самара — Курск", "1 декабря · 05:30 МСК · 20 точек"),
    PlannedRoute("kursk-samara.json", "Курск — Самара", "5 декабря · 06:00 МСК · 20 точек"),
)

@Composable
fun RouteApp(model: RouteModel) {
    var routeOpen by rememberSaveable { mutableStateOf(false) }
    var headOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(model.externalLoads) {
        if (model.externalLoads > 0) routeOpen = true
    }
    LaunchedEffect(model.pendingHead) {
        if (!model.pendingHead.isNullOrBlank()) headOpen = true
    }
    when {
        headOpen -> HeadScreen(model, onBack = { headOpen = false })
        !routeOpen || model.sheet == null -> RouteList(model, onHead = { headOpen = true }) { asset, title ->
            model.openPlanned(asset)
            if (model.sheet?.name == title) routeOpen = true
        }
        else -> RouteDetail(model, onBack = { routeOpen = false })
    }
}

@Composable
private fun RouteList(
    model: RouteModel,
    onHead: () -> Unit,
    onOpen: (asset: String, title: String) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(RouteColors.BgPrimary)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Text("Маршруты", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            "Запланированные поездки",
            color = RouteColors.TextSecondary,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 2.dp, bottom = 16.dp),
        )
        model.error?.let { message ->
            Text(message, color = RouteColors.StatusDanger, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(RouteColors.CardSurface)
                    .clickable(onClick = onHead)
                    .padding(16.dp),
            ) {
                Text("Голова машины", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "QR с головы: отправить план и забрать поездки",
                    color = RouteColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            PlannedRoutes.forEach { route ->
                RouteListCard(route, model) { onOpen(route.asset, route.title) }
            }
        }
    }
}

@Composable
private fun RouteListCard(route: PlannedRoute, model: RouteModel, onClick: () -> Unit) {
    val live = model.sheet?.takeIf { it.name == route.title && it.points.isNotEmpty() }
    val subtitle = if (live != null) {
        val start = live.points.first().at
        val clock = "${dayLabel(start, live.zone)} · ${clockLabel(start, live.zone)} МСК"
        val next = model.arrivals.indexOfFirst { it == null }
        if (model.arrivals.any { it != null } && next >= 0) {
            "$clock · точка ${next + 1} из ${live.points.size}"
        } else {
            clock
        }
    } else {
        route.summary
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(RouteColors.CardSurfaceElevated)
            .border(1.dp, RouteColors.CardBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Text(route.title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            subtitle,
            color = RouteColors.TextSecondary,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun RouteDetail(model: RouteModel, onBack: () -> Unit) {
    var showStart by rememberSaveable { mutableStateOf(false) }
    val sheet = model.sheet ?: return
    Column(
        Modifier
            .fillMaxSize()
            .background(RouteColors.BgPrimary)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        Text(
            "Маршруты",
            color = RouteColors.BatteryGreen,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onBack)
                .padding(vertical = 8.dp),
        )
        Text(
            sheet.name,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (sheet.points.isNotEmpty()) {
            Text(
                dayLabel(sheet.points.first().at, sheet.zone) +
                    " · " + clockLabel(sheet.points.first().at, sheet.zone) +
                    if (sheet.zone.id == "Europe/Moscow") " МСК" else "",
                color = RouteColors.TextSecondary,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sheet.points.isNotEmpty()) {
                ActionChip("Старт") { showStart = true }
            }
            if (model.arrivals.any { it != null }) {
                ActionChip("Сброс") { model.resetMarks() }
            }
        }
        model.error?.let { message ->
            Spacer(Modifier.height(10.dp))
            Text(message, color = RouteColors.StatusDanger, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        val pace = paceOf(sheet, model.arrivals, model.now)
        PaceCard(pace)
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NextCard(
                sheet = sheet,
                zone = sheet.zone,
                arrivals = model.arrivals,
                nextIndex = model.nextIndex,
                onArrive = model::arrive,
                onSkip = { model.skip(model.nextIndex) },
                onUndo = model::undo,
            )
            Text(
                "Лист",
                color = RouteColors.TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp),
            )
            sheet.points.forEachIndexed { index, point ->
                PointRow(
                    index = index,
                    point = point,
                    previous = sheet.points.getOrNull(index - 1),
                    mark = model.arrivals.getOrNull(index),
                    current = index == model.nextIndex,
                    zone = sheet.zone,
                    onSkip = { model.skip(index) },
                )
            }
            Spacer(Modifier.height(18.dp))
        }
    }
    if (showStart && sheet.points.isNotEmpty()) {
        StartDialog(
            sheet = sheet,
            onDismiss = { showStart = false },
            onApply = {
                model.rescheduleStart(it)
                showStart = false
            },
        )
    }
}

@Composable
private fun PaceCard(pace: PaceMark) {
    val accent = when (pace.pace) {
        Pace.Late -> RouteColors.StatusDanger
        Pace.Early, Pace.Even -> RouteColors.BatteryGreen
        Pace.Waiting -> RouteColors.TextPrimary
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(RouteColors.CardSurface)
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) {
        Text(pace.title, color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(
            formatSpan(pace.minutes),
            color = accent,
            fontSize = 40.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(pace.detail, color = RouteColors.TextSecondary, fontSize = 14.sp)
    }
}

@Composable
private fun NextCard(
    sheet: RouteSheet,
    zone: java.time.ZoneId,
    arrivals: List<Long?>,
    nextIndex: Int,
    onArrive: () -> Unit,
    onSkip: () -> Unit,
    onUndo: () -> Unit,
) {
    val point = sheet.points.getOrNull(nextIndex)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(RouteColors.CardSurfaceElevated)
            .padding(16.dp),
    ) {
        if (point == null) {
            Text("Лист закрыт", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "Все точки отмечены. Сброс возвращает лист к старту.",
                color = RouteColors.TextSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        } else {
            val accent = point.kind.accent()
            Text(
                "${nextIndex + 1} из ${sheet.points.size} · ${point.kind.label}",
                color = accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                point.name,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                "к ${clockLabel(point.at, zone)}",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp),
            )
            Text(
                planLine(point),
                color = RouteColors.TextSecondary,
                fontSize = 15.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            CoordLine(point, Modifier.padding(top = 6.dp))
            Text(
                point.kind.action,
                color = accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (point.note.isNotBlank()) {
                Text(
                    point.note,
                    color = RouteColors.TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onArrive,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RouteColors.BatteryGreen,
                    contentColor = RouteColors.OnGreen,
                ),
            ) {
                Text("Прибыл", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onSkip,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, RouteColors.CardBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RouteColors.TextSecondary),
            ) {
                Text("Пропустить", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (arrivals.any { it != null }) {
            TextButton(onClick = onUndo, modifier = Modifier.align(Alignment.End)) {
                Text("Убрать последнюю отметку", color = RouteColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun PointRow(
    index: Int,
    point: RoutePoint,
    previous: RoutePoint?,
    mark: Long?,
    current: Boolean,
    zone: java.time.ZoneId,
    onSkip: () -> Unit,
) {
    val skipped = mark == MarkSkipped
    val arrivedAt = mark?.takeIf { it > 0L }
    val showDay = previous == null ||
        point.at.atZone(zone).toLocalDate() != previous.at.atZone(zone).toLocalDate()
    val accent = point.kind.accent()
    val border = if (current) accent.copy(alpha = 0.7f) else RouteColors.CardBorder
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (arrivedAt != null) RouteColors.CardSurface else RouteColors.CardSurface)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${index + 1}",
            color = if (current) accent else RouteColors.TextMuted,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(28.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                point.kind.label,
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                point.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (arrivedAt != null || skipped) RouteColors.TextSecondary else RouteColors.TextPrimary,
                textDecoration = if (skipped) TextDecoration.LineThrough else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val whenText = buildString {
                if (showDay) append(dayLabel(point.at, zone)).append(" ")
                append(clockLabel(point.at, zone))
            }
            Text(
                "$whenText · ${planLine(point)}",
                color = RouteColors.TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            CoordLine(point)
            if (skipped) {
                Text(
                    "пропуск",
                    color = RouteColors.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (arrivedAt != null) {
                val slip = slipMinutes(point.at, arrivedAt)
                Text(
                    "факт ${clockLabel(java.time.Instant.ofEpochMilli(arrivedAt), zone)} · ${slipWord(slip)}",
                    color = when {
                        slip > 0 -> RouteColors.StatusDanger
                        slip < 0 -> RouteColors.BatteryGreen
                        else -> RouteColors.TextSecondary
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (mark == null) {
            Text(
                "пропустить",
                color = RouteColors.TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onSkip)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun ActionChip(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = RouteColors.TextPrimary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(RouteColors.CardSurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StartDialog(
    sheet: RouteSheet,
    onDismiss: () -> Unit,
    onApply: (Instant) -> Unit,
) {
    val start = sheet.points.first().at.atZone(sheet.zone)
    var step by rememberSaveable { mutableStateOf(0) }
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = start.toLocalDate()
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli(),
    )
    val timeState = rememberTimePickerState(
        initialHour = start.hour,
        initialMinute = start.minute,
        is24Hour = true,
    )
    val chosen = dateState.selectedDateMillis?.let { millis ->
        Instant.ofEpochMilli(millis)
            .atZone(ZoneOffset.UTC)
            .toLocalDate()
            .atTime(timeState.hour, timeState.minute)
            .atZone(sheet.zone)
            .toInstant()
    }
    val hint = if (chosen == null) {
        "Выберите дату старта"
    } else {
        val delta = minutesBetween(sheet.points.first().at.toEpochMilli(), chosen.toEpochMilli())
        when {
            delta > 0 -> "Весь лист сдвинется на ${formatSpan(delta)} позже"
            delta < 0 -> "Весь лист сдвинется на ${formatSpan(delta)} раньше"
            else -> "Время старта не меняется"
        }
    }
    MaterialTheme(colorScheme = pickerScheme()) {
        if (step == 0) {
            DatePickerDialog(
                onDismissRequest = onDismiss,
                confirmButton = {
                    TextButton(onClick = { if (dateState.selectedDateMillis != null) step = 1 }) {
                        Text("Дальше", color = RouteColors.BatteryGreen)
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Отмена", color = RouteColors.TextSecondary)
                    }
                },
            ) {
                DatePicker(state = dateState)
            }
        } else {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = RouteColors.CardSurface,
                titleContentColor = RouteColors.TextPrimary,
                textContentColor = RouteColors.TextSecondary,
                title = { Text("Время старта", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        TimePicker(state = timeState)
                        Text(hint, color = RouteColors.TextSecondary, fontSize = 13.sp)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { chosen?.let(onApply) }) {
                        Text("Сдвинуть", color = RouteColors.BatteryGreen)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { step = 0 }) {
                        Text("Дата", color = RouteColors.TextSecondary)
                    }
                },
            )
        }
    }
}

@Composable
private fun pickerScheme() = darkColorScheme(
    primary = RouteColors.BatteryGreen,
    onPrimary = RouteColors.OnGreen,
    surface = RouteColors.CardSurface,
    onSurface = RouteColors.TextPrimary,
    onSurfaceVariant = RouteColors.TextSecondary,
    surfaceContainerHigh = RouteColors.CardSurfaceElevated,
    surfaceContainerHighest = RouteColors.CardSurfaceElevated,
    outline = RouteColors.CardBorder,
)

@Composable
private fun CoordLine(point: RoutePoint, modifier: Modifier = Modifier) {
    val lat = point.lat ?: return
    val lon = point.lon ?: return
    val label = String.format(Locale.US, "%.5f, %.5f", lat, lon)
    val context = LocalContext.current
    Text(
        label,
        color = RouteColors.BatteryGreen,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier.clickable {
            val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(point.name)})")
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (_: ActivityNotFoundException) {
            }
        },
    )
}

private fun planLine(point: RoutePoint): String {
    val bits = ArrayList<String>(2)
    point.batteryPct?.let { bits += "батарея ${fmtLevel(it)}%" }
    point.fuelLiters?.let { bits += "бензин ${fmtLevel(it)} л" }
    return if (bits.isEmpty()) "план не задан" else bits.joinToString(" · ")
}

private fun fmtLevel(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

private fun slipWord(minutes: Int): String = when {
    minutes > 0 -> "отставание ${formatSpan(minutes)}"
    minutes < 0 -> "опережение ${formatSpan(minutes)}"
    else -> "по графику"
}
