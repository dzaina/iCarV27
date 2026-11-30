package dev.icarv27.route

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Отметка «точка пропущена». Не время прибытия. */
const val MarkSkipped = -1L

enum class StopKind {
    Fuel,
    Charge,
    Rest,
    Check,
    ;

    val label: String
        get() = when (this) {
            Fuel -> "Заправка"
            Charge -> "Зарядка"
            Rest -> "Отдых"
            Check -> "Контроль"
        }

    val action: String
        get() = when (this) {
            Fuel -> "Заправить бак"
            Charge -> "Поставить на зарядку"
            Rest -> "Остановка на отдых"
            Check -> "Сверить маршрут"
        }

    val code: String
        get() = when (this) {
            Fuel -> "fuel"
            Charge -> "charge"
            Rest -> "rest"
            Check -> "check"
        }
}

data class RoutePoint(
    val name: String,
    val kind: StopKind,
    val at: Instant,
    val batteryPct: Double?,
    val fuelLiters: Double?,
    val note: String,
    val lat: Double? = null,
    val lon: Double? = null,
)

data class RouteSheet(
    val name: String,
    val points: List<RoutePoint>,
    val zone: ZoneId = ZoneId.systemDefault(),
)

enum class Pace {
    Early,
    Late,
    Even,
    Waiting,
}

data class PaceMark(
    val pace: Pace,
    val minutes: Int,
    val title: String,
    val detail: String,
)

fun sampleRoute(now: Instant = Instant.now()): RouteSheet {
    val start = now.plusSeconds(15 * 60)
    fun point(
        name: String,
        kind: StopKind,
        plusMin: Long,
        battery: Double,
        fuel: Double,
        note: String,
    ) = RoutePoint(
        name = name,
        kind = kind,
        at = start.plusSeconds(plusMin * 60),
        batteryPct = battery,
        fuelLiters = fuel,
        note = note,
    )
    return RouteSheet(
        name = "Пример · сегодня",
        points = listOf(
            point("Выезд", StopKind.Check, 0, 90.0, 40.0, "Сверить запас и время"),
            point("АЗС 120 км", StopKind.Fuel, 70, 55.0, 12.0, "До полного"),
            point("Зарядка Гори", StopKind.Charge, 150, 28.0, 48.0, "Быстрая, около 25 мин"),
            point("Привал", StopKind.Rest, 230, 70.0, 48.0, "Обед"),
            point("Финиш участка", StopKind.Check, 340, 35.0, 30.0, "Закрыть лист"),
        ),
    )
}

/** Минуты от [from] до [to]. Положительное — [to] позже. */
fun minutesBetween(fromMillis: Long, toMillis: Long): Int =
    Math.round((toMillis - fromMillis) / 60_000.0).toInt()

fun slipMinutes(scheduled: Instant, actualMillis: Long): Int =
    minutesBetween(scheduled.toEpochMilli(), actualMillis)

fun formatSpan(minutes: Int): String {
    val abs = kotlin.math.abs(minutes)
    val hours = abs / 60
    val rest = abs % 60
    return when {
        hours > 0 && rest > 0 -> "$hours ч $rest мин"
        hours > 0 -> "$hours ч"
        else -> "$abs мин"
    }
}

fun shiftRoute(sheet: RouteSheet, newStart: Instant): RouteSheet {
    val first = sheet.points.firstOrNull() ?: return sheet
    val delta = newStart.toEpochMilli() - first.at.toEpochMilli()
    if (delta == 0L) return sheet
    return sheet.copy(points = sheet.points.map { it.copy(at = it.at.plusMillis(delta)) })
}

fun parseStartDateTime(dateRaw: String, timeRaw: String, zone: ZoneId): Instant {
    val date = parseFlexibleDate(dateRaw)
    val time = parseClock(timeRaw)
    return date.atTime(time).atZone(zone).toInstant()
}

private fun parseFlexibleDate(raw: String): LocalDate {
    val text = raw.trim()
    if (text.isEmpty()) throw IllegalArgumentException("Введите дату")
    runCatching { return LocalDate.parse(text) }
    val parts = text.split('.', '/', '-')
    if (parts.size == 3) {
        val day = parts[0].toIntOrNull()
        val month = parts[1].toIntOrNull()
        val yearRaw = parts[2].toIntOrNull()
        if (day != null && month != null && yearRaw != null && day in 1..31) {
            val year = if (yearRaw < 100) 2000 + yearRaw else yearRaw
            return try {
                LocalDate.of(year, month, day)
            } catch (e: Exception) {
                throw IllegalArgumentException("Дата не разобрана. Нужна ГГГГ-ММ-ДД или ДД.ММ.ГГГГ")
            }
        }
    }
    throw IllegalArgumentException("Дата не разобрана. Нужна ГГГГ-ММ-ДД или ДД.ММ.ГГГГ")
}

private fun parseClock(raw: String): LocalTime {
    val text = raw.trim()
    if (text.isEmpty()) throw IllegalArgumentException("Введите время")
    val parts = text.split(':')
    if (parts.size !in 2..3) throw IllegalArgumentException("Время не разобрано. Нужно ЧЧ:ММ")
    val hour = parts[0].toIntOrNull()
    val minute = parts[1].toIntOrNull()
    if (hour == null || minute == null || hour !in 0..23 || minute !in 0..59) {
        throw IllegalArgumentException("Время не разобрано. Нужно ЧЧ:ММ")
    }
    return LocalTime.of(hour, minute)
}

fun paceOf(sheet: RouteSheet, arrivals: List<Long?>, nowMillis: Long): PaceMark {
    val points = sheet.points
    if (points.isEmpty()) {
        return PaceMark(Pace.Even, 0, "Пустой лист", "В файле нет точек")
    }
    val next = arrivals.indexOfFirst { it == null }
    val last = arrivals.indexOfLast { (it ?: 0L) > 0L }
    if (last >= 0) {
        val slip = slipMinutes(points[last].at, arrivals[last]!!)
        val pace = when {
            slip > 0 -> Pace.Late
            slip < 0 -> Pace.Early
            else -> Pace.Even
        }
        val title = when (pace) {
            Pace.Late -> "Отстаём"
            Pace.Early -> "Опережаем"
            else -> "По графику"
        }
        val detail = if (next >= 0) {
            val left = minutesBetween(nowMillis, points[next].at.toEpochMilli())
            val tail = if (left >= 0) {
                "следующая через ${formatSpan(left)}"
            } else {
                "следующая, опоздание ${formatSpan(left)}"
            }
            "после «${points[last].name}» · $tail"
        } else {
            "все точки отмечены"
        }
        return PaceMark(pace, kotlin.math.abs(slip), title, detail)
    }
    if (next < 0) {
        return PaceMark(Pace.Even, 0, "Лист закрыт", "все точки пропущены")
    }
    val target = points[next]
    val left = minutesBetween(nowMillis, target.at.toEpochMilli())
    return if (left >= 0) {
        PaceMark(Pace.Waiting, left, "До точки", "«${target.name}» ещё ${formatSpan(left)}")
    } else {
        PaceMark(
            Pace.Late,
            -left,
            "Отстаём",
            "«${target.name}» ещё не отмечена",
        )
    }
}

fun clockLabel(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    CLOCK.format(instant.atZone(zone))

fun dayLabel(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    DAY.format(instant.atZone(zone))

private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DAY: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ru"))
