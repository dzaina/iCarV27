package dev.icarv27.dash

/**
 * Узкий набор Android VHAL, который можно наложить на снимок Landmark.
 * Заглушки Toy Vehicle (топливо 15000, батарея 150000) сюда не входят.
 *
 * По jsonl 2026-11-12:
 * - PERF_VEHICLE_SPEED 0x11600207 живой, 0…74. Средняя по одометру ~14 км/ч,
 *   поэтому значение уже в км/ч, не в м/с из спецификации AOSP.
 * - EV_CHARGE_STATE 0x11400f41 один раз равен 2 и больше не менялся.
 * - ENGINE_RPM / ОЖ / масло / салон VHAL / одометр VHAL / CRITICALLY_LOW_TIRE_PRESSURE
 *   и ENV_OUTSIDE_TEMPERATURE 0x11600703 в jsonl 12.11 отсутствуют.
 *   Живая наружная температура на этой голове — Landmark FUNCTION_OUT_TEMP 0xA06B.
 *   0x11600703 — запасной канал VHAL. Toy Vehicle его не показывает как живую температуру.
 */
internal class VhalOverlay {
    var rpm: Float? = null
        private set

    private var speedSeen = false
    private var speedKmh: Float? = null
    private var odometerKm: Float? = null
    private var chargeCode: Int? = null
    private var coolantC: Float? = null
    private var oilTempC: Float? = null
    private var oilLevel: String? = null
    private var cabinC: Float? = null
    private var outdoorC: Float? = null
    /** AMP_LIVEACOUSTICSSWSTS — фактическое состояние AVAS (чтение). */
    private var pedestrianSound: Int? = null
    /** BMS3_CHARGEPREHEATINGSTS — ручной прогрев батареи. */
    private var chargePreheat: Int? = null
    private val critical = HashMap<TpmsWheel, Boolean>()

    fun update(id: Int, area: Int, value: Any?): Boolean {
        when (id) {
            ID_SPEED -> {
                val n = (value as? Number)?.toFloat() ?: return true
                speedSeen = true
                speedKmh = n
            }
            ID_ODOMETER -> {
                val n = (value as? Number)?.toFloat() ?: return true
                // AOSP PERF_ODOMETER — километры. Сюда попадёт только если Landmark одометра нет.
                odometerKm = n
            }
            ID_EV_CHARGE_STATE -> {
                chargeCode = (value as? Number)?.toInt()
            }
            ID_ENGINE_RPM -> {
                rpm = (value as? Number)?.toFloat()?.takeIf { it in 0f..8000f }
            }
            ID_ENGINE_COOLANT -> {
                coolantC = (value as? Number)?.toFloat()?.takeIf { it in 1f..150f }
            }
            ID_ENGINE_OIL_TEMP -> {
                oilTempC = (value as? Number)?.toFloat()?.takeIf { it in 1f..180f }
            }
            ID_ENGINE_OIL_LEVEL -> {
                oilLevel = oilLevelLabel(value)
            }
            ID_HVAC_TEMP -> {
                cabinC = (value as? Number)?.toFloat()?.takeIf { it in -20f..60f }
            }
            ID_ENV_OUTSIDE -> {
                outdoorC = (value as? Number)?.toFloat()?.takeIf { it in -40f..60f }
            }
            ID_AMP_LIVE_ACOUSTICS -> {
                pedestrianSound = (value as? Number)?.toInt()
            }
            ID_BMS_CHARGE_PREHEAT_STS -> {
                // Сырое BMS: 0 вкл / 1 выкл → UI-полярность.
                chargePreheat = LandmarkSignals.invertChargePreheat((value as? Number)?.toInt())
            }
            ID_TIRE_CRITICAL -> {
                applyCritical(area, value)
            }
            else -> return false
        }
        return true
    }

    fun apply(base: DashState): DashState {
        var s = base
        if (speedSeen) s = s.copy(speedKmh = speedKmh)
        if (s.odometerKm == null && odometerKm != null) s = s.copy(odometerKm = odometerKm)
        chargeCode?.let { code ->
            s = s.copy(evChargeCode = code, evChargeLabel = evChargeStateLabel(code))
        }
        if (s.iceRpm == null && rpm != null) {
            val asInt = rpm!!.toInt()
            s = s.copy(iceRpm = asInt)
            if (asInt > 500 && s.generationKw == null && s.regenKw != null) {
                s = s.copy(generationKw = s.regenKw, regenKw = null)
            }
        }
        if (s.coolantIceC == null && coolantC != null) {
            s = s.copy(coolantIceC = coolantC, iceTempC = s.iceTempC ?: coolantC)
        }
        if (oilTempC != null) s = s.copy(oilTempC = oilTempC)
        if (oilLevel != null) s = s.copy(oilLevelLabel = oilLevel)
        // 0xA05A — установка. Датчик салона VHAL в это поле не подмешиваем.
        // Наружную берём из 0x11600703 только поверх живого Landmark, не из Toy Vehicle.
        if (!s.sandboxVhal && s.outdoorTempC == null && outdoorC != null) {
            s = s.copy(outdoorTempC = outdoorC)
        }
        // Adapter 0xA250 часто пустой (write-only) — фактическое состояние с AMP.
        pedestrianSound?.let { s = s.copy(pedestrianSound = it) }
        // Adapter 0xA07E мог не попасть в poll — подмешиваем BMS3 STS.
        chargePreheat?.let { s = s.copy(chargePreheatCode = it) }
        if (critical.isNotEmpty()) {
            val wheels = s.tpms.wheels.mapValues { (wheel, reading) ->
                reading.copy(criticalLow = critical[wheel] == true)
            }
            s = s.copy(tpms = s.tpms.copy(wheels = wheels))
        }
        return s
    }

    private fun applyCritical(area: Int, value: Any?) {
        when (value) {
            is Boolean -> {
                val wheel = wheelOfArea(area) ?: return
                critical[wheel] = value
            }
            is Number -> {
                val bits = value.toInt()
                val zoned = wheelOfArea(area)
                if (zoned != null && area != 0) {
                    critical[zoned] = bits != 0
                } else {
                    for (wheel in TpmsWheel.entries) {
                        val mask = areaMask(wheel)
                        critical[wheel] = bits and mask != 0
                    }
                }
            }
            is IntArray -> {
                critical.clear()
                for (item in value) wheelOfArea(item)?.let { critical[it] = true }
            }
            is Array<*> -> markListed(value.asList())
            is List<*> -> markListed(value)
        }
    }

    private fun markListed(items: List<*>) {
        critical.clear()
        for (item in items) {
            val n = (item as? Number)?.toInt() ?: continue
            wheelOfArea(n)?.let { critical[it] = true }
        }
    }

    companion object {
        const val ID_SPEED = 0x11600207
        const val ID_ODOMETER = 0x11600204
        const val ID_EV_CHARGE_STATE = 0x11400f41
        const val ID_ENGINE_RPM = 0x11600305
        const val ID_ENGINE_COOLANT = 0x11600301
        const val ID_ENGINE_OIL_TEMP = 0x11600304
        const val ID_ENGINE_OIL_LEVEL = 0x11400303
        const val ID_HVAC_TEMP = 0x15600502
        /** ENV_OUTSIDE_TEMPERATURE. Живой канал Landmark — 0xA06B, не 0xA04B. */
        const val ID_ENV_OUTSIDE = 0x11600703
        /** В jsonl сигнала не было. Формат — AOSP VehicleAreaWheel: битовая маска или boolean по зоне. */
        const val ID_TIRE_CRITICAL = 0x1760030A
        /** AMP_LIVEACOUSTICSSWSTS — чтение звука для пешеходов. Запись — ICM 0x21400138. */
        const val ID_AMP_LIVE_ACOUSTICS = 0x2140015a
        /** ICM_LIVEACOUSTICSSWSTS — write-only запрос AVAS. */
        const val ID_ICM_LIVE_ACOUSTICS = 0x21400138
        /** BMS3_CHARGEPREHEATINGSTS — статус ручного прогрева. Запись — ICM 0x21400415. */
        const val ID_BMS_CHARGE_PREHEAT_STS = 0x2140046f
        /** ICM_CHARGEPREHEATINGREQ — запрос ручного прогрева батареи. */
        const val ID_ICM_CHARGE_PREHEAT_REQ = 0x21400415
        /** ICM_RGNLEVREQ — запрос уровня рекуперации (адаптер 0xA02B часто только STS). */
        const val ID_ICM_RGN_LEV_REQ = 0x214000b2
        /** ICM_ENERGYMODEREQ — запрос типа работы 0/1/2. */
        const val ID_ICM_ENERGY_MODE_REQ = 0x214000d6
        /** ICM_FORCELECMODEREQ / ICM_FORCGENMODEREQ. */
        const val ID_ICM_FORCE_ELEC_REQ = 0x214000d7
        const val ID_ICM_FORCE_GEN_REQ = 0x214000d8
        /** ICM_GASCAPOPENREQ — write-only запрос открыть лючок бензобака (штатный путь). */
        const val ID_ICM_GASCAP_OPEN_REQ = 0x2140011e
        /** ICM_CHARGESTOPREQ — write-only запрос остановить зарядку (штатный путь). */
        const val ID_ICM_CHARGE_STOP_REQ = 0x21400084

        private val HANDLED = intArrayOf(
            ID_SPEED, ID_ODOMETER, ID_EV_CHARGE_STATE, ID_ENGINE_RPM,
            ID_ENGINE_COOLANT, ID_ENGINE_OIL_TEMP, ID_ENGINE_OIL_LEVEL,
            ID_HVAC_TEMP, ID_ENV_OUTSIDE, ID_TIRE_CRITICAL,
            ID_AMP_LIVE_ACOUSTICS, ID_BMS_CHARGE_PREHEAT_STS,
        )

        fun handles(id: Int): Boolean = id in HANDLED

        /**
         * android.hardware.automotive.vehicle.EvChargeState / EvChargingState:
         * 0 UNKNOWN, 1 CHARGING, 2 FULLY_CHARGED, 3 NOT_CHARGING, 4 ERROR.
         */
        fun evChargeStateLabel(code: Int): String = when (code) {
            0 -> "Неизвестно"
            1 -> "Заряжается"
            2 -> "Полностью заряжена"
            3 -> "Не заряжается"
            4 -> "Ошибка"
            else -> "код $code"
        }

        /** AOSP VehicleOilLevel: 0 критично, 1 низкий, 2 норма, 3 высокий, 4 ошибка. */
        fun oilLevelLabel(value: Any?): String? {
            val code = (value as? Number)?.toInt() ?: return null
            return when (code) {
                0 -> "Критично мало"
                1 -> "Низкий"
                2 -> "Норма"
                3 -> "Высокий"
                4 -> "Ошибка"
                else -> "код $code"
            }
        }

        private fun areaMask(wheel: TpmsWheel): Int = when (wheel) {
            TpmsWheel.Fl -> 0x1
            TpmsWheel.Fr -> 0x2
            TpmsWheel.Rl -> 0x4
            TpmsWheel.Rr -> 0x8
        }

        private fun wheelOfArea(area: Int): TpmsWheel? = when (area) {
            0x1 -> TpmsWheel.Fl
            0x2 -> TpmsWheel.Fr
            0x4 -> TpmsWheel.Rl
            0x8 -> TpmsWheel.Rr
            else -> null
        }
    }
}
