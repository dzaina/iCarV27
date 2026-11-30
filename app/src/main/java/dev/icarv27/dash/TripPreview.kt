package dev.icarv27.dash

import android.os.Build

/**
 * Временные цифры для эмулятора: раскладка «Поездок» с числами из записей
 * 12.11 и 18.11. На голову не влияет.
 */
internal object TripPreview {
    val enabled: Boolean
        get() {
            val finger = Build.FINGERPRINT.lowercase()
            val model = Build.MODEL.lowercase()
            val product = Build.PRODUCT.lowercase()
            return finger.contains("generic") ||
                finger.contains("emulator") ||
                model.contains("sdk") ||
                product.contains("sdk") ||
                product.contains("emulator")
        }

    /** После пробуждения / поездка A / с зарядки / с заправки — как в dash_snapshot и плане 18.11. */
    const val tripKm = 2.1f
    const val tripOilKm = 0f
    const val tripAKm = 439.1f
    const val tripAOilKm = 748.8f
    const val sinceChargeKm = 17f
    const val sinceRefuelKm = 118.4f

    val live: TripSnap = TripSnap(
        active = true,
        startedAt = System.currentTimeMillis() - 95 * 60_000L,
        endedAt = 0L,
        km = 19.0f,
        driveMs = 62 * 60_000L,
        idleMs = 28 * 60_000L,
        socStart = 57.2f,
        socNow = 35.2f,
        fuelStartL = 60f,
        fuelNowL = 58.2f,
        fuelUsedL = 1.8f,
        batterySpentKwh = 7.5f,
        regenKwh = 1.4f,
        driveKwh = 5.1f,
        airKwh = 1.6f,
        otherKwh = 0.8f,
        avgOutdoorC = 1.5f,
        avgCabinC = 22.5f,
        maxAccel = 2.4f,
        accelFromSpeed = true,
        energyModeCode = 0,
        driveModeCode = 2,
        recoveryLevel = 3,
        startLat = 55.751244,
        startLon = 37.618423,
        // Пока active — это «Сейчас», не финиш.
        endLat = 55.758900,
        endLon = 37.632100,
        fileName = "demo-live.jsonl",
        charges = listOf(
            ChargeMark(
                connectedAt = System.currentTimeMillis() - 50 * 60_000L,
                disconnectedAt = System.currentTimeMillis() - 35 * 60_000L,
                socStart = 40.0f,
                socEnd = 48.5f,
                addedPercent = 8.5f,
                addedKwh = 2.9f,
            ),
        ),
        refuels = listOf(
            RefuelMark(at = System.currentTimeMillis() - 70 * 60_000L, addedL = 12.0f),
        ),
    )

    val history: List<MeasureRecord> = listOf(
        MeasureRecord(
            id = 1L,
            name = "тест3",
            startedAt = System.currentTimeMillis() - 5 * 3600_000L,
            endedAt = System.currentTimeMillis() - 3 * 3600_000L - 30 * 60_000L,
            km = 19f,
            batteryKwh = 7.524f,
            fuelL = 0f,
            charging = false,
            refueled = false,
            detail = live.copy(
                active = false,
                endedAt = System.currentTimeMillis() - 3 * 3600_000L - 30 * 60_000L,
                charges = emptyList(),
                refuels = emptyList(),
                endLat = 55.760100,
                endLon = 37.640200,
                fileName = "demo-test3.jsonl",
            ),
        ),
        MeasureRecord(
            id = 2L,
            name = "дом-РДЦ",
            startedAt = System.currentTimeMillis() - 26 * 3600_000L,
            endedAt = System.currentTimeMillis() - 25 * 3600_000L - 40 * 60_000L,
            km = 2f,
            batteryKwh = 0.65f,
            fuelL = 0f,
            charging = false,
            refueled = false,
            detail = TripSnap(
                active = false,
                startedAt = System.currentTimeMillis() - 26 * 3600_000L,
                endedAt = System.currentTimeMillis() - 25 * 3600_000L - 40 * 60_000L,
                km = 2f,
                driveMs = 26 * 3600_000L + 12 * 60_000L,
                idleMs = 3 * 60_000L,
                socStart = 52f,
                socNow = 50.1f,
                fuelStartL = 60f,
                fuelNowL = 60f,
                fuelUsedL = 0f,
                batterySpentKwh = 0.65f,
                regenKwh = 0.2f,
                driveKwh = 0.5f,
                airKwh = 0.1f,
                otherKwh = 0.05f,
                avgOutdoorC = 2f,
                avgCabinC = 21.5f,
                maxAccel = 1.6f,
                accelFromSpeed = true,
                energyModeCode = 1,
                driveModeCode = 1,
                recoveryLevel = 1,
                startLat = 55.750000,
                startLon = 37.610000,
                endLat = 55.755000,
                endLon = 37.625000,
                fileName = "demo-home.jsonl",
            ),
        ),
    )

    /** 30 минут разного расхода, только для эмулятора без сигнала машины. */
    fun powerHistory(now: Long = System.currentTimeMillis()): List<PowerSample> {
        val start = now - 30 * 60_000L
        return (0..360).map { step ->
            val t = start + step * 5_000L
            val minute = step / 12f
            val consumption = when {
                minute < 6f -> 8f + minute * 2f
                minute < 14f -> 35f + (minute - 6f) * 1.5f
                minute < 22f -> 18f
                else -> 6f
            }
            val regen = if (minute in 9f..13f) 12f + (minute - 9f) else 0f
            val generation = if (minute > 20f) 16f else 0f
            PowerSample(
                generationKw = generation,
                regenKw = regen,
                consumptionKw = consumption,
                soc = 72f - minute * 0.5f,
                tMillis = t,
            )
        }
    }

    fun track(name: String?): List<Pair<Double, Double>> {
        if (name.isNullOrBlank() || !name.startsWith("demo-")) return emptyList()
        return listOf(
            55.751244 to 37.618423,
            55.752800 to 37.622100,
            55.754200 to 37.627400,
            55.756100 to 37.631900,
            55.757800 to 37.635500,
            55.760100 to 37.640200,
        )
    }
}
