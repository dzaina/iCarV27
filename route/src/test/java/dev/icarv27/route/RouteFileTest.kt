package dev.icarv27.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class RouteFileTest {
    private val zone: ZoneId = ZoneOffset.ofHours(4)

    @Test
    fun parsesClockTimesAndRussianType() {
        val sheet = RouteFile.parse(
            """
            {
              "name": "Дом — море",
              "date": "2026-11-26",
              "points": [
                {"name": "Выезд", "type": "контроль", "at": "08:00", "battery": 90, "fuel": 40},
                {"name": "АЗС", "type": "заправка", "at": "09:40", "battery": "55", "fuel": "12,5", "note": "До полного"}
              ]
            }
            """.trimIndent(),
            zone,
        )
        assertEquals("Дом — море", sheet.name)
        assertEquals(StopKind.Check, sheet.points[0].kind)
        assertEquals(StopKind.Fuel, sheet.points[1].kind)
        assertEquals(Instant.parse("2026-11-26T04:00:00Z"), sheet.points[0].at)
        assertEquals(12.5, sheet.points[1].fuelLiters!!, 0.001)
        assertEquals("До полного", sheet.points[1].note)
    }

    @Test
    fun rollsClockPastMidnight() {
        val sheet = RouteFile.parse(
            """
            {
              "date": "2026-11-26",
              "points": [
                {"name": "Ночь", "type": "rest", "at": "23:50"},
                {"name": "Утро", "type": "check", "at": "01:10"}
              ]
            }
            """.trimIndent(),
            zone,
        )
        assertEquals(Instant.parse("2026-11-26T19:50:00Z"), sheet.points[0].at)
        assertEquals(Instant.parse("2026-11-26T21:10:00Z"), sheet.points[1].at)
    }

    @Test
    fun keepsExplicitDate() {
        val sheet = RouteFile.parse(
            """
            {
              "points": [
                {"name": "A", "type": "check", "at": "23:00", "date": "2026-11-26"},
                {"name": "B", "type": "check", "at": "01:00", "date": "2026-11-26"}
              ]
            }
            """.trimIndent(),
            zone,
        )
        assertEquals(Instant.parse("2026-11-26T19:00:00Z"), sheet.points[0].at)
        assertEquals(Instant.parse("2026-11-25T21:00:00Z"), sheet.points[1].at)
    }

    @Test
    fun roundTripKeepsInstants() {
        val sheet = sampleRoute(Instant.parse("2026-11-26T06:00:00Z"))
        val again = RouteFile.parse(RouteFile.write(sheet, zone), zone)
        assertEquals(sheet.name, again.name)
        assertEquals(sheet.points.size, again.points.size)
        sheet.points.zip(again.points).forEach { (origin, copy) ->
            assertEquals(origin.at, copy.at)
            assertEquals(origin.kind, copy.kind)
            assertEquals(origin.batteryPct!!, copy.batteryPct!!, 0.001)
            assertEquals(origin.note, copy.note)
        }
        assertEquals(RouteFile.write(sheet, zone), RouteFile.write(again, zone))
    }

    @Test(expected = RouteFormatException::class)
    fun rejectsUnknownType() {
        RouteFile.parse("""{"points":[{"name":"A","type":"кофе","at":"08:00"}]}""", zone)
    }

    @Test
    fun tripSheetsStayInOrderAndKeepMoscowClock() {
        val there = RouteFile.parse(sheetFile("samara-kursk.json").readText())
        val back = RouteFile.parse(sheetFile("kursk-samara.json").readText())
        assertEquals(ZoneId.of("Europe/Moscow"), there.zone)
        assertEquals(ZoneId.of("Europe/Moscow"), back.zone)
        assertEquals(20, there.points.size)
        assertEquals(20, back.points.size)
        assertEquals("05:30", clockLabel(there.points.first().at, there.zone))
        assertEquals("01:36", clockLabel(there.points.last().at, there.zone))
        assertEquals("06:00", clockLabel(back.points.first().at, back.zone))
        assertEquals("01:52", clockLabel(back.points.last().at, back.zone))
        assertIncreasing(there)
        assertIncreasing(back)
        assertTrue(there.points.any { it.kind == StopKind.Charge && it.name.contains("Пенза") })
        assertTrue(there.points.any { it.kind == StopKind.Fuel && it.name.contains("Кузнецк") })
        assertTrue(back.points.any { it.kind == StopKind.Charge && it.name.contains("Пенза") })
        assertTrue(back.points.any { it.kind == StopKind.Fuel && it.name.contains("Тамбов") })
        listOf(there, back).forEach { sheet ->
            sheet.points.forEach { point ->
                assertNotNull("${point.name} без широты", point.lat)
                assertNotNull("${point.name} без долготы", point.lon)
            }
        }
        assertEquals(53.202753, there.points.first().lat!!, 0.000001)
        assertEquals(50.207512, there.points.first().lon!!, 0.000001)
        val penza = there.points.first { it.name == "Punkt E Пенза" }
        val penzaLat = requireNotNull(penza.lat)
        val penzaLon = requireNotNull(penza.lon)
        assertEquals(53.235322, penzaLat, 0.000001)
        assertEquals(44.926328, penzaLon, 0.000001)
        val again = RouteFile.parse(RouteFile.write(there)).points.first { it.name == "Punkt E Пенза" }
        assertEquals(penzaLat, requireNotNull(again.lat), 0.000001)
        assertEquals(penzaLon, requireNotNull(again.lon), 0.000001)
    }

    private fun assertIncreasing(sheet: RouteSheet) {
        sheet.points.zipWithNext().forEach { (a, b) ->
            assertTrue("${b.name} раньше ${a.name}", b.at.isAfter(a.at))
        }
    }

    private fun sheetFile(name: String): File {
        val candidates = listOf(
            File("sheets/$name"),
            File("route/sheets/$name"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: throw IllegalStateException("нет $name в ${candidates.map { it.absolutePath }}")
    }
}

class RoutePaceTest {
    @Test
    fun waitingBeforeFirstPoint() {
        val start = Instant.parse("2026-11-26T08:00:00Z")
        val sheet = sheet(start)
        val now = start.minusSeconds(10 * 60).toEpochMilli()
        val pace = paceOf(sheet, listOf(null, null), now)
        assertEquals(Pace.Waiting, pace.pace)
        assertEquals(10, pace.minutes)
    }

    @Test
    fun lateBeforeAnyMark() {
        val start = Instant.parse("2026-11-26T08:00:00Z")
        val sheet = sheet(start)
        val now = start.plusSeconds(5 * 60).toEpochMilli()
        val pace = paceOf(sheet, listOf(null, null), now)
        assertEquals(Pace.Late, pace.pace)
        assertEquals(5, pace.minutes)
    }

    @Test
    fun slipComesFromLastArrival() {
        val start = Instant.parse("2026-11-26T08:00:00Z")
        val sheet = sheet(start)
        val arrived = start.minusSeconds(6 * 60).toEpochMilli()
        val now = start.plusSeconds(20 * 60).toEpochMilli()
        val pace = paceOf(sheet, listOf(arrived, null), now)
        assertEquals(Pace.Early, pace.pace)
        assertEquals(6, pace.minutes)
        assertTrue(pace.detail.contains("следующая через"))
    }

    @Test
    fun closedSheetUsesLastSlip() {
        val start = Instant.parse("2026-11-26T08:00:00Z")
        val sheet = sheet(start)
        val second = start.plusSeconds(60 * 60)
        val arrivals = listOf(
            start.toEpochMilli(),
            second.plusSeconds(12 * 60).toEpochMilli(),
        )
        val pace = paceOf(sheet, arrivals, second.plusSeconds(20 * 60).toEpochMilli())
        assertEquals(Pace.Late, pace.pace)
        assertEquals(12, pace.minutes)
        assertEquals("все точки отмечены", pace.detail)
    }

    @Test
    fun skippedPointIsNotTheNextTarget() {
        val start = Instant.parse("2026-11-26T08:00:00Z")
        val sheet = sheet(start)
        val now = start.plusSeconds(5 * 60).toEpochMilli()
        val pace = paceOf(sheet, listOf(MarkSkipped, null), now)
        assertEquals(Pace.Waiting, pace.pace)
        assertEquals(55, pace.minutes)
        assertTrue(pace.detail.contains("B"))
    }

    @Test
    fun skipDoesNotBecomeTheSlip() {
        val start = Instant.parse("2026-11-26T08:00:00Z")
        val sheet = sheet(start)
        val pace = paceOf(sheet, listOf(start.toEpochMilli(), MarkSkipped), start.toEpochMilli())
        assertEquals(Pace.Even, pace.pace)
        assertEquals("все точки отмечены", pace.detail)
    }

    @Test
    fun shiftKeepsGapsFromTheNewStart() {
        val start = Instant.parse("2026-12-01T02:30:00Z")
        val sheet = RouteSheet(
            name = "t",
            points = listOf(
                RoutePoint("A", StopKind.Check, start, null, null, ""),
                RoutePoint("B", StopKind.Fuel, start.plusSeconds(69 * 60), null, null, ""),
            ),
            zone = ZoneId.of("Europe/Moscow"),
        )
        val moved = shiftRoute(sheet, Instant.parse("2026-12-04T03:30:00Z"))
        assertEquals(Instant.parse("2026-12-04T03:30:00Z"), moved.points[0].at)
        assertEquals(Instant.parse("2026-12-04T04:39:00Z"), moved.points[1].at)
    }

    @Test
    fun startInputAcceptsSheetAndLocalForms() {
        val zone = ZoneId.of("Europe/Moscow")
        assertEquals(
            Instant.parse("2026-12-04T03:30:00Z"),
            parseStartDateTime("4.12.2026", "6:30", zone),
        )
        assertEquals(
            Instant.parse("2026-12-01T02:30:00Z"),
            parseStartDateTime("2026-12-01", "05:30", zone),
        )
    }

    @Test
    fun formatSpanBreaksHours() {
        assertEquals("5 мин", formatSpan(5))
        assertEquals("1 ч", formatSpan(60))
        assertEquals("1 ч 15 мин", formatSpan(-75))
    }

    private fun sheet(start: Instant) = RouteSheet(
        name = "t",
        points = listOf(
            RoutePoint("A", StopKind.Check, start, 90.0, 40.0, ""),
            RoutePoint("B", StopKind.Fuel, start.plusSeconds(3600), 50.0, 10.0, ""),
        ),
    )
}
