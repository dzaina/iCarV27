package dev.icarv27.dash

import kotlin.math.roundToInt

/**
 * Сборка [DashState] из кэша Landmark AdapterApi.
 * Живой мост и проигрыватель jsonl вызывают одну и ту же функцию.
 *
 * Соответствие сигналов по записям 2026-11-12 (session-122145 и session-123951):
 * живые ненулевые значения пришли из Landmark, не из VHAL 0x1160….
 * VHAL ENGINE_RPM 0x11600305, ENGINE_COOLANT_TEMP 0x11600301, ENGINE_OIL_TEMP 0x11600304,
 * HVAC_TEMPERATURE_CURRENT 0x15600502, ENGINE_OIL_LEVEL 0x11400303, PERF_ODOMETER 0x11600204
 * в этих jsonl нет. Давления масла (ENGINE_OIL_PRESSURE и vendor-аналогов) в записях нет.
 */
internal object LandmarkSignals {
    const val FN_DYNA_ENDURANCE = 0xA044
    const val FN_STANDARD_ENDURANCE = 0xA045
    const val FN_DRVRANGE_NEDC_OIL = 0xA446
    const val FN_DRVRANGE_NEDC_SUM = 0xA447
    const val FN_DRVRANGE_NEDC_EV = 0xA448
    /** FUNCTION_OUT_TEMP. 0xA04B — это лимит заряда, не температура. */
    const val FN_OUT_TEMP = 0xA06B
    const val FN_TAMB_VALID = 0xA291
    const val FN_STEER_ANGLE = 0xA148
    const val FN_ENGERY_MODE = 0xA1F7
    const val FN_FORCE_ELEC = 0xA1F6
    const val FN_FORCE_GEN = 0xA1F8
    const val FN_RECOVERY = 0xA02B
    /** Обратная связь ползунка ручной рекуперации, 0…100. */
    const val FN_RECOVERY_MANUAL = 0xA029
    const val FN_DRIVESTYLE = 0xA504
    const val FN_HVAC_MAIN_TEMP = 0xA05A
    const val FN_HVAC_PASSENGER = 0xA1C6
    const val FN_HVAC_POWER = 0xA04E
    const val FN_HVAC_AC = 0xA04F
    const val FN_HVAC_PTC = 0xA050
    const val FN_HVAC_STRONG_VEN = 0xA051
    const val FN_HVAC_AIR_MODE = 0xA052
    const val FN_HVAC_BLOW = 0xA053
    const val FN_HVAC_DEMIST = 0xA054
    const val FN_MIRROR_HEAT = 0xA055
    const val FN_HVAC_LOOP = 0xA056
    /**
     * ICM_LIVEACOUSTICSSWSTS. В Car property access=WRITE, чтение часто пустое —
     * запись идёт forced Integer. Не громкость и не сигнал парковки.
     */
    const val FN_LIVE_ACOUSTICS = 0xA250
    const val FN_HVAC_AUTO = 0xA057
    const val FN_HVAC_AUTO_DEFROST = 0xA05B
    const val FN_HVAC_ECO = 0xA066
    const val FN_HVAC_SYNC = 0xA1C7
    const val FN_CABIN_SENSE = 0xA062
    const val FN_SEAT_DRIVER = 0xA05F
    const val FN_SEAT_PASSENGER = 0xA060
    const val FN_SEAT_RL = 0xA230
    const val FN_SEAT_RR = 0xA231
    const val FN_VENT_DRIVER = 0xA1C2
    const val FN_VENT_PASSENGER = 0xA1C3
    const val FN_VENT_RL = 0xA228
    const val FN_VENT_RR = 0xA229
    const val FN_STEER_HEAT = 0xA1CB
    const val FN_CHARGE_LOCK = 0xA041
    const val FN_CHARGE_AUTOUNLOCK = 0xA042
    const val FN_CHARGE_CURRENT_SET = 0xA043
    const val FN_BOOK_CHARGE = 0xA046
    const val FN_CHARGE_SOC_LIMIT = 0xA047
    const val FN_DC_CHARGER_CONN = 0xA073
    const val FN_REMAIN_TIME = 0xA074
    const val FN_CHARGE_STATUS = 0xA078
    const val FN_AC_CHARGER_CONN = 0xA079
    /** Поток батареи. Плюс — расход, минус — энергия в батарею. Единица в записи не подписана; на кластере это кВт. */
    const val FN_CHARGE_POWER = 0xA07C
    const val FN_BMS_PREHEAT = 0xA07E
    const val FN_BMS_PREHEAT_WORK = 0xA07F
    const val FN_AC_VOLTAGE = 0xA082
    const val FN_CHARGE_CURRENT_SLOW = 0xA083
    const val FN_CHARGE_POWER_FAST = 0xA1F3
    const val FN_BOOK_START_H = 0xA15C
    const val FN_BOOK_START_M = 0xA15D
    const val FN_BOOK_STOP_H = 0xA15F
    const val FN_BOOK_STOP_M = 0xA160
    const val FN_TPMS_FL_P = 0xA08F
    const val FN_TPMS_FR_P = 0xA090
    const val FN_TPMS_RL_P = 0xA091
    const val FN_TPMS_RR_P = 0xA092
    const val FN_TPMS_FL_T = 0xA093
    const val FN_TPMS_FR_T = 0xA094
    const val FN_TPMS_RL_T = 0xA095
    const val FN_TPMS_RR_T = 0xA096
    const val FN_TPMS_SYS_FAULT = 0xA097
    const val FN_TPMS_LAMP = 0xA099
    const val FN_N_DISPLAY_GEAR = 0xA0D7
    const val FN_SOC = 0xA10E
    const val FN_REMAIN_MILEAGE_OIL = 0xA114
    const val FN_REMAIN_MILEAGE_SUM = 0xA115
    const val FN_CURRENT_GEAR = 0xA156
    const val FN_EBS_SOC = 0xA186
    const val FN_EBS_VOLT = 0xA470
    const val FN_ACCEL_PEDAL = 0xA11E
    const val FN_TOTAL_POWER = 0xA12C
    const val FN_AVG_SPEED_START = 0xA19C
    const val FN_DRIVE_ELEC_PCT = 0xA20C
    const val FN_AIR_ELEC_PCT = 0xA20B
    const val FN_OTHER_ELEC_PCT = 0xA20D
    const val FN_DRIVE_OIL_PCT = 0xA210
    const val FN_AIR_OIL_PCT = 0xA20F
    const val FN_OTHER_OIL_PCT = 0xA211
    const val FN_VCU_DST_EV = 0xA19A
    const val FN_RMCU_TEMP = 0xA1BB
    const val FN_FMCU_TEMP = 0xA1BC
    const val FN_RMCU_MOT_TEMP = 0xA1BD
    const val FN_FMCU_MOT_TEMP = 0xA1BE
    /** Одометр, км. В поездке 591→598. VHAL PERF_ODOMETER 0x11600204 в jsonl не было. */
    const val FN_DISP_TOTDST = 0xA1C1
    const val FN_SINCE_START_ODO_ELEC = 0xA1FD
    const val FN_SINCE_START_ODO_OIL = 0xA1FE
    const val FN_SINCE_CHARGE_ODO = 0xA1FF
    const val FN_SINCE_REFUEL_ODO = 0xA200
    const val FN_TRIP_A_ODO_ELEC = 0xA201
    const val FN_TRIP_A_ODO_OIL = 0xA202
    const val FN_HMI_RESET_TRIP_A = 0xA18F
    const val FN_TRIP_A_RESET = 0xA203
    /** FCE_HMI_RESET_TRIPA — R/W сброс поездки A в VHAL. */
    const val FN_FCE_HMI_RESET_TRIPA = 0xA481
    const val FN_FUEL_CAP = 0xA427
    const val FN_LGT_ACCE = 0xA293
    /** ОЖ ДВС, °C. Живой ряд 6→55.5. Это тот же смысл, что VHAL ENGINE_COOLANT_TEMP 0x11600301, которого в jsonl нет. */
    const val FN_ENGINE_COOLANT = 0xA295
    const val FN_BMS4_TEMP_MAX = 0xA162
    /** Обороты ДВС. В длинных поездках ключа не было; в коротких стоянках значение 0. */
    const val FN_ENGINE_SPEED = 0xA530
    /** Мгновенная мощность. Минус — в батарею. В поездке не приходил (в коротких сессиях был 0). */
    const val FN_INSTANT_POWER = 0xA12D
    const val FN_REMAIN_OIL = 0xA335
    const val FN_DRVRANGE_CLTC_EV = 0xA336
    const val FN_DRVRANGE_WLTC_EV = 0xA339
    const val FN_DRVRANGE_WLTC_OIL = 0xA340
    const val FN_DRVRANGE_WLTC_SUM = 0xA341
    const val FN_REMAIN_OIL_L = 0xA342
    const val FN_FUEL_CHARGE = 0xA368
    const val FN_MCU_FUEL_PERCENT = 0xA482
    /** Текущий режим движения (HMI). */
    const val FN_DRIVE_MODE = 0xA028
    /** Подтверждение режима от VCU. */
    const val FN_DRIVE_MODE_VCU = 0xA02A

    val NAMES: Map<Int, String> = mapOf(
        FN_DRIVE_MODE to "FUNCTION_DRIVE_MODE",
        FN_DRIVE_MODE_VCU to "FUNCTION_DRIVE_MODE_VCU",
        FN_SOC to "FUNCTION_SOC",
        FN_EBS_SOC to "FUNCTION_EBS_SOC",
        FN_VCU_DST_EV to "FUNCTION_VCU_DST_EV",
        FN_STANDARD_ENDURANCE to "FUNCTION_STANDARD_ENDURANCE",
        FN_DYNA_ENDURANCE to "FUNCTION_DYNA_ENDURANCE",
        FN_DRVRANGE_NEDC_EV to "FUNCTION_DRVRANGEBSNEDC_EV",
        FN_DRVRANGE_NEDC_OIL to "FUNCTION_DRVRANGEBSNEDC_OIL",
        FN_DRVRANGE_NEDC_SUM to "FUNCTION_DRVRANGEBSNEDC_SUM",
        FN_DRVRANGE_CLTC_EV to "FUNCTION_DRVRANGEBSCLTC_EV",
        FN_DRVRANGE_WLTC_EV to "FUNCTION_DRVRANGEBSWLTC_EV",
        FN_DRVRANGE_WLTC_OIL to "FUNCTION_DRVRANGEBSWLTC_OIL",
        FN_DRVRANGE_WLTC_SUM to "FUNCTION_DRVRANGEBSWLTC_SUM",
        FN_REMAIN_OIL to "FUNCTION_REMAIN_OIL",
        FN_REMAIN_OIL_L to "FUNCTION_REMAIN_OIL_L",
        FN_FUEL_CHARGE to "FUNCTION_FUEL_CHARGE",
        FN_MCU_FUEL_PERCENT to "FUNCTION_MCU_FUEL_PERCENT",
        FN_CURRENT_GEAR to "FUNCTION_CURRENT_GEAR",
        FN_N_DISPLAY_GEAR to "FUNCTION_N_DISPLAY_GEAR",
        FN_DISP_TOTDST to "FUNCTION_DISP_TOTDST",
        FN_REMAIN_MILEAGE_SUM to "FUNCTION_REMAIN_MILEAGE_SUM",
        FN_REMAIN_MILEAGE_OIL to "FUNCTION_REMAIN_MILEAGE_OIL",
        FN_SINCE_START_ODO_ELEC to "FUNCTION_SINCE_START_ODOMETER_ELEC",
        FN_TRIP_A_ODO_ELEC to "FUNCTION_TRIP_A_ODOMETER_ELEC",
        FN_OUT_TEMP to "FUNCTION_OUT_TEMP",
        FN_TAMB_VALID to "FUNCTION_TAMB_VALID",
        FN_STEER_ANGLE to "FUNCTION_STEER_WHEEL_ANGLE",
        FN_ENGERY_MODE to "FUNCTION_ENGERY_MODE",
        FN_FORCE_ELEC to "FUNCTION_FORCE_ELEC_MODE",
        FN_FORCE_GEN to "FUNCTION_FORCE_GEN_MODE",
        FN_RECOVERY to "FUNCTION_ENERGY_RECOVERY_LEVEL",
        FN_RECOVERY_MANUAL to "FUNCTION_VCU_RGN_LEV_FB",
        FN_DRIVESTYLE to "FUNCTION_DRIVESTYLE",
        FN_HVAC_MAIN_TEMP to "FUNCTION_HVAC_MAIN_TEMP",
        FN_ENGINE_COOLANT to "FUNCTION_ENGINE_COOLANT_TEMPERTURE",
        FN_BMS4_TEMP_MAX to "FUNCTION_BMS4_N_CMA_TEMP_MAX",
        FN_ENGINE_SPEED to "FUNCTION_ENGINE_SPEED",
        FN_INSTANT_POWER to "FUNCTION_INSTANT_POWER_DISPLAY",
        FN_FMCU_TEMP to "FUNCTION_FMCU2_F_BDERNTEMP",
        FN_RMCU_TEMP to "FUNCTION_RMCU2_F_BDERNTEMP",
        FN_FMCU_MOT_TEMP to "FUNCTION_FMCU2_F_BDERNMOTTEMP",
        FN_RMCU_MOT_TEMP to "FUNCTION_RMCU2_F_BDERNMOTTEMP",
        FN_CHARGE_POWER to "FUNCTION_CHARGE_POWER_CONSUMPTION",
        FN_CHARGE_STATUS to "FUNCTION_CHARGE_STATUS",
        FN_AC_CHARGER_CONN to "FUNCTION_AC_CHARGER_CONNECT_STATUS",
        FN_DC_CHARGER_CONN to "FUNCTION_DC_CHARGER_CONNECT_STATUS",
        FN_AC_VOLTAGE to "FUNCTION_AC_VOLTAGE_INPUT_VALUE",
        FN_CHARGE_CURRENT_SLOW to "FUNCTION_CHARGE_ELECTRICITY_SLOW",
        FN_TPMS_FL_P to "FUNCTION_TPMS_FL_PRESSURE",
        FN_TPMS_FR_P to "FUNCTION_TPMS_FR_PRESSURE",
        FN_TPMS_RL_P to "FUNCTION_TPMS_RL_PRESSURE",
        FN_TPMS_RR_P to "FUNCTION_TPMS_RR_PRESSURE",
        FN_TPMS_FL_T to "FUNCTION_TPMS_FL_TEMP",
        FN_TPMS_FR_T to "FUNCTION_TPMS_FR_TEMP",
        FN_TPMS_RL_T to "FUNCTION_TPMS_RL_TEMP",
        FN_TPMS_RR_T to "FUNCTION_TPMS_RR_TEMP",
    )

    val nameToId: Map<String, Int> = NAMES.entries.associate { (id, name) -> name to id }

    /**
     * @param vhalRpm обороты VHAL ENGINE_RPM 0x11600305, если Landmark 0xA530 не пришёл.
     * В записях 12.11 обоих каналов во время поездки не было.
     */
    fun build(latest: Map<Int, Any?>, vhalRpm: Float? = null): DashState {
        fun num(id: Int): Float? = when (val v = latest[id]) {
            is Number -> v.toFloat()
            is String -> v.toFloatOrNull()
            else -> null
        }
        fun int(id: Int): Int? = num(id)?.roundToInt()
        fun percent(id: Int): Float? = num(id)?.takeIf { it in 0f..100f }

        // 0xA186 — АКБ 12 В, не тяговая батарея. В запас хода её не подставляем.
        val soc = num(FN_SOC)?.takeIf { it in 0f..100f }
        val ebsSoc = num(FN_EBS_SOC)?.takeIf { it in 0f..100f }
        // На карточках подписано WLTC, поэтому только 0xA339 / 0xA340 / 0xA341.
        // NEDC, STANDARD, CLTC и 0xA114/0xA115 сюда не подмешиваем.
        val rangeEv = int(FN_DRVRANGE_WLTC_EV)?.takeIf { it in 0..2000 }
        val rangeOil = int(FN_DRVRANGE_WLTC_OIL)?.takeIf { it in 0..2000 }
        val rangeSum = int(FN_DRVRANGE_WLTC_SUM)?.takeIf { it in 0..4000 }
        val dynaRange = int(FN_DYNA_ENDURANCE)?.takeIf { it in 0..2000 }
        val fuelPctRaw = num(FN_MCU_FUEL_PERCENT)?.takeIf { it in 0f..100f }
            ?: num(FN_REMAIN_OIL)?.takeIf { it in 0f..100f }
        val fuelLRaw = num(FN_REMAIN_OIL_L)?.takeIf { it in 0f..DashState.FuelTankLiters }
        val fuelPct = when {
            fuelPctRaw != null -> fuelPctRaw
            fuelLRaw != null -> (fuelLRaw / DashState.FuelTankLiters) * 100f
            else -> null
        }
        val fuelL = when {
            fuelLRaw != null -> fuelLRaw
            fuelPct != null -> (fuelPct / 100f) * DashState.FuelTankLiters
            else -> null
        }
        val gear = decodeGear(int(FN_N_DISPLAY_GEAR) ?: int(FN_CURRENT_GEAR))
        val odo = num(FN_DISP_TOTDST)
        val trip = num(FN_SINCE_START_ODO_ELEC)?.takeIf { it in 0f..100_000f }
        val tripOil = num(FN_SINCE_START_ODO_OIL)?.takeIf { it in 0f..100_000f }
        val tripA = num(FN_TRIP_A_ODO_ELEC)?.takeIf { it in 0f..100_000f }
        val tripAOil = num(FN_TRIP_A_ODO_OIL)?.takeIf { it in 0f..100_000f }
        val sinceCharge = num(FN_SINCE_CHARGE_ODO)?.takeIf { it in 0f..100_000f }
        val sinceRefuel = num(FN_SINCE_REFUEL_ODO)?.takeIf { it in 0f..100_000f }
        val cap = int(FN_FUEL_CAP)
        val vcuCounter = num(FN_VCU_DST_EV)?.takeIf { it in 0f..100_000f }
        // 0xA05A всю запись был 20 — это установка климата, не датчик салона.
        val cabin = num(FN_HVAC_MAIN_TEMP)?.takeIf { it in 0f..40f }
        val passenger = num(FN_HVAC_PASSENGER)?.takeIf { it in 0f..40f }
        // 0xA06B. VHAL 0x11600703 дописывает VhalOverlay, и только не из Toy Vehicle.
        val outdoor = num(FN_OUT_TEMP)?.takeIf { it in -40f..60f }
        val steer = num(FN_STEER_ANGLE)
        val energyMode = int(FN_ENGERY_MODE)
        val recovery = int(FN_RECOVERY)
        val recoveryManual = int(FN_RECOVERY_MANUAL)?.takeIf { it in 0..100 }
        val driveStyle = int(FN_DRIVESTYLE)
        val iceTemp = tempC(num(FN_ENGINE_COOLANT))
        // Моторы с головы часто приходят ровно 0 при живой ОЖ — это не температура.
        val motorFront = motorTemp(num(FN_FMCU_MOT_TEMP) ?: num(FN_FMCU_TEMP))
        val motorRear = motorTemp(num(FN_RMCU_MOT_TEMP) ?: num(FN_RMCU_TEMP))
        val batteryMax = tempC(num(FN_BMS4_TEMP_MAX))
        val landmarkRpm = num(FN_ENGINE_SPEED)?.takeIf { it in 0f..8000f }
        val engineRpm = landmarkRpm ?: vhalRpm?.takeIf { it in 0f..8000f }
        val instantKw = num(FN_INSTANT_POWER)
        val flow = num(FN_CHARGE_POWER)
        // Генерация: ДВС крутится (обороты живые и больше 500) И мощность идёт в батарею.
        // Знак «в батарею» — отрицательный 0xA12D, а если его нет — отрицательный 0xA07C.
        // Положительный 0xA07C — расход, его в генерацию не подставляем.
        // Отрицательный 0xA07C — рекуперация только на ходу. На P и на зарядке это не она.
        val iceRunning = engineRpm != null && engineRpm > 500f
        val flowDeadband = 0.15f
        val intoFromInstant = instantKw?.takeIf { it < -0.4f }?.unaryMinus()
        val intoFromFlow = flow?.takeIf { it < -flowDeadband }?.unaryMinus()
        val dischargeKw = flow?.takeIf { it > flowDeadband }
        val generationKw = if (iceRunning) intoFromInstant ?: intoFromFlow else null
        val chargeConnAc = int(FN_AC_CHARGER_CONN)
        val acConnected = when (chargeConnAc) {
            1 -> true
            0 -> false
            else -> null
        }
        val chargeConnDc = int(FN_DC_CHARGER_CONN)
        val dcConnected = when (chargeConnDc) {
            1 -> true
            0 -> false
            else -> null
        }
        val chargeSt = int(FN_CHARGE_STATUS)
        val chargeA = num(FN_CHARGE_CURRENT_SLOW)?.takeIf { it > 0.2f }
        val chargeV = num(FN_AC_VOLTAGE)?.takeIf { it > 50f }
        val plugged = chargeConnAc == 1 || chargeConnDc == 1
        val fromAv = if (chargeA != null && chargeV != null) chargeA * chargeV / 1000f else null
        val fastKw = num(FN_CHARGE_POWER_FAST)?.takeIf { it > 0.2f }
        val chargeKw = when {
            chargeConnAc == 1 && fromAv != null -> fromAv
            chargeConnDc == 1 && fastKw != null -> fastKw
            else -> null
        }
        // Отрицательный 0xA07C на парковке и на кабеле — это заряд в батарею, не рекуперация.
        val recuperationKw = when {
            generationKw != null -> null
            gear == "P" || plugged || chargeKw != null -> null
            else -> intoFromFlow
        }
        val mode = when {
            plugged || chargeKw != null -> CabinMode.Charge
            gear != null && gear != "P" -> CabinMode.Drive
            gear == "P" -> CabinMode.Ready
            else -> null
        }
        val chargeStatus = when {
            chargeSt == 4 -> "завершена"
            chargeSt == 2 && plugged -> "подготовка"
            chargeKw != null || (plugged && chargeA != null) || chargeSt == 3 -> "зарядка"
            plugged -> "подключено"
            chargeSt != null && chargeSt > 0 -> "статус $chargeSt"
            else -> null
        }
        val driveModeCode = int(FN_DRIVE_MODE) ?: int(FN_DRIVE_MODE_VCU)
        val driveMode = driveModeCode?.let { DriveMode.fromAdapter(it) }
        val tpms = TpmsSnapshot(
            wheels = mapOf(
                TpmsWheel.Fl to tyre(latest, FN_TPMS_FL_P, FN_TPMS_FL_T, 0xA09A, 0xA09B, 0xA09C, 0xA09D, 0xA09E, 0xA09F),
                TpmsWheel.Fr to tyre(latest, FN_TPMS_FR_P, FN_TPMS_FR_T, 0xA0A0, 0xA0A1, 0xA0A2, 0xA0A3, 0xA0A4, 0xA0A5),
                TpmsWheel.Rl to tyre(latest, FN_TPMS_RL_P, FN_TPMS_RL_T, 0xA0A6, 0xA0A7, 0xA0A8, 0xA0A9, 0xA0AA, 0xA0AB),
                TpmsWheel.Rr to tyre(latest, FN_TPMS_RR_P, FN_TPMS_RR_T, 0xA0AC, 0xA0AD, 0xA0AE, 0xA0AF, 0xA0B0, 0xA0B1),
            ),
            systemFault = flag(latest, FN_TPMS_SYS_FAULT),
            warningLamp = flag(latest, FN_TPMS_LAMP),
        )
        val hasCore = soc != null || rangeEv != null || fuelPct != null || gear != null || odo != null
        return DashState(
            mode = mode,
            batterySoc = soc,
            batteryKwh = derivedBatteryKwh(soc),
            batteryRangeKm = rangeEv,
            fuelLiters = fuelL,
            fuelPercent = fuelPct,
            fuelRangeKm = rangeOil,
            totalRangeKm = rangeSum,
            chargeKw = chargeKw,
            chargeCurrentA = chargeA,
            chargeVoltageV = chargeV,
            chargeLimitPercent = int(FN_CHARGE_SOC_LIMIT)?.takeIf { it in 0..100 },
            remainChargeMin = int(FN_REMAIN_TIME)?.takeIf { it in 0..3000 },
            chargePortLock = int(FN_CHARGE_LOCK),
            chargeAutoUnlock = int(FN_CHARGE_AUTOUNLOCK),
            chargeCurrentLimitCode = int(FN_CHARGE_CURRENT_SET),
            bookChargeStatus = int(FN_BOOK_CHARGE),
            bookStartHour = int(FN_BOOK_START_H)?.takeIf { it in 0..23 },
            bookStartMinute = int(FN_BOOK_START_M)?.takeIf { it in 0..59 },
            bookStopHour = int(FN_BOOK_STOP_H)?.takeIf { it in 0..23 },
            bookStopMinute = int(FN_BOOK_STOP_M)?.takeIf { it in 0..59 },
            batteryTempMax = batteryMax,
            iceTempC = iceTemp,
            motorFrontTempC = motorFront,
            motorRearTempC = motorRear,
            coolantIceC = iceTemp,
            iceRpm = engineRpm?.roundToInt(),
            generationKw = generationKw,
            consumptionKw = dischargeKw,
            regenKw = recuperationKw,
            tpms = tpms,
            online = hasCore,
            gear = gear,
            cabinTempC = cabin,
            passengerTempC = passenger,
            outdoorTempC = outdoor,
            ebsVoltage = num(FN_EBS_VOLT)?.takeIf { it in 6f..20f },
            accelPedal = num(FN_ACCEL_PEDAL)?.takeIf { it in 0f..100f },
            totalPowerDisplay = num(FN_TOTAL_POWER),
            avgSpeedSinceStart = num(FN_AVG_SPEED_START)?.takeIf { it in 0f..300f },
            driveElecPercent = percent(FN_DRIVE_ELEC_PCT),
            airElecPercent = percent(FN_AIR_ELEC_PCT),
            otherElecPercent = percent(FN_OTHER_ELEC_PCT),
            driveOilPercent = percent(FN_DRIVE_OIL_PCT),
            airOilPercent = percent(FN_AIR_OIL_PCT),
            otherOilPercent = percent(FN_OTHER_OIL_PCT),
            driverSeatHeat = int(FN_SEAT_DRIVER),
            passengerSeatHeat = int(FN_SEAT_PASSENGER),
            rearLeftSeatHeat = int(FN_SEAT_RL),
            rearRightSeatHeat = int(FN_SEAT_RR),
            driverSeatVent = int(FN_VENT_DRIVER),
            passengerSeatVent = int(FN_VENT_PASSENGER),
            rearLeftSeatVent = int(FN_VENT_RL),
            rearRightSeatVent = int(FN_VENT_RR),
            frontDemist = int(FN_HVAC_DEMIST),
            hvacAirMode = int(FN_HVAC_AIR_MODE),
            hvacBlowLevel = int(FN_HVAC_BLOW),
            hvacPower = int(FN_HVAC_POWER),
            hvacAc = int(FN_HVAC_AC),
            hvacAuto = int(FN_HVAC_AUTO),
            hvacEco = int(FN_HVAC_ECO),
            hvacSync = int(FN_HVAC_SYNC),
            hvacLoop = int(FN_HVAC_LOOP),
            hvacPtc = int(FN_HVAC_PTC),
            hvacStrongVent = int(FN_HVAC_STRONG_VEN),
            hvacAutoDefrost = int(FN_HVAC_AUTO_DEFROST),
            mirrorHeat = int(FN_MIRROR_HEAT),
            steerHeat = int(FN_STEER_HEAT),
            pedestrianSound = int(FN_LIVE_ACOUSTICS),
            cabinSense = int(FN_CABIN_SENSE),
            steerWheelAngle = steer,
            energyModeCode = energyMode,
            recoveryLevel = recovery,
            recoveryManualPercent = recoveryManual,
            driveStyleCode = driveStyle,
            chargeStatus = chargeStatus,
            odometerKm = odo,
            tripKm = trip,
            tripOilKm = tripOil,
            tripAKm = tripA,
            tripAOilKm = tripAOil,
            sinceChargeKm = sinceCharge,
            sinceRefuelKm = sinceRefuel,
            fuelCapOpen = when (cap) {
                1 -> true
                0 -> false
                else -> null
            },
            longAccel = num(FN_LGT_ACCE),
            vcuCounterKm = vcuCounter,
            dynaRangeKm = dynaRange,
            ebsSocPercent = ebsSoc,
            acChargerConnected = acConnected,
            dcChargerConnected = dcConnected,
            chargeStatusCode = chargeSt,
            chargePreheatCode = invertChargePreheat(int(FN_BMS_PREHEAT)),
            sandboxVhal = false,
            vehicleLinkNote = if (hasCore) "Landmark AdapterApi / IVehicle" else "AdapterApi без ключевых сигналов",
            vehicleMake = "Chery",
            vehicleModel = "iCAR V27",
            driveMode = driveMode,
            driveModeCode = driveModeCode,
        )
    }

    private fun tempC(raw: Float?): Float? = raw?.takeIf { it in 1f..150f }

    private fun motorTemp(raw: Float?): Float? = raw?.takeIf { it in 1f..200f }

    private fun flag(latest: Map<Int, Any?>, id: Int): Boolean =
        ((latest[id] as? Number)?.toInt() ?: 0) != 0

    private fun tyre(
        latest: Map<Int, Any?>,
        pId: Int,
        tId: Int,
        flatId: Int,
        lowId: Int,
        highId: Int,
        tempId: Int,
        batId: Int,
        failId: Int,
    ): TyreReading {
        val raw = (latest[pId] as? Number)?.toFloat()
        // Сырое ~238 → 2.38 бар. 65535 — обрыв датчика, не давление.
        val bar = raw?.let { if (it > 50f) it / 100f else it }?.takeIf { it in 0.5f..8f }
        val t = (latest[tId] as? Number)?.toInt()?.takeIf { it in -40..150 }
        val now = System.currentTimeMillis()
        return TyreReading(
            pressureBar = bar,
            tempC = t,
            updatedAtMillis = if (bar != null || t != null) now else 0L,
            flags = TyreFlags(
                flat = flag(latest, flatId),
                low = flag(latest, lowId),
                high = flag(latest, highId),
                tempHigh = flag(latest, tempId),
                sensorBatteryLow = flag(latest, batId),
                sensorFail = flag(latest, failId),
            ),
        )
    }

    private fun decodeGear(raw: Int?): String? {
        if (raw == null) return null
        return when (raw) {
            0, 1 -> "P"
            2 -> "R"
            3 -> "N"
            4 -> "D"
            else -> when {
                raw and 0x4 != 0 -> "P"
                raw and 0x2 != 0 -> "R"
                raw and 0x1 != 0 -> "N"
                raw and 0x8 != 0 -> "D"
                raw in 16..256 -> "D"
                else -> raw.toString()
            }
        }
    }

    /**
     * Шина: 0 = прогрев вкл, 1 = выкл. UI/DashState: 1 = вкл, 0 = выкл.
     * Подтверждено на голове 20.11.2026 — без инверсии тумблер был зеркальным.
     */
    fun invertChargePreheat(raw: Int?): Int? = when (raw) {
        null -> null
        0 -> 1
        1 -> 0
        else -> raw
    }

    /** UI wantOn → значение для 0xA07E / ICM_CHARGEPREHEATINGREQ. */
    fun chargePreheatToBus(on: Boolean): Int = if (on) 0 else 1
}
