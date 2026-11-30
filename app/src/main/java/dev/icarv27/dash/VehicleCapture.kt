package dev.icarv27.dash

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Читает CarProperty через reflection (android.car), пишет всё в TelemetryRecorder.
 * На эмуляторе без Car API остаётся probe-ошибка — на голове V27 должен подняться.
 */
class VehicleCapture(
    private val context: Context,
    private val recorder: TelemetryRecorder,
    private val onDash: (DashState) -> Unit,
    private val onSignal: (id: Int, area: Int, value: Any?) -> Unit = { _, _, _ -> },
) {
    private val running = AtomicBoolean(false)
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var car: Any? = null
    private var propMgr: Any? = null
    private var callbackProxy: Any? = null

    // Последние известные значения для сборки DashState
    private val latest = LinkedHashMap<Int, Any?>()
    private val areasById = HashMap<Int, IntArray>()

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val t = HandlerThread("icar-vehicle-capture").also { it.start() }
        thread = t
        handler = Handler(t.looper)
        handler?.post { boot() }
        handler?.postDelayed(object : Runnable {
            override fun run() {
                if (!running.get()) return
                pollSnapshot()
                handler?.postDelayed(this, POLL_MS)
            }
        }, POLL_MS)
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        handler?.post {
            tryUnregister()
            try {
                car?.javaClass?.getMethod("disconnect")?.invoke(car)
            } catch (_: Throwable) {
            }
            car = null
            propMgr = null
        }
        thread?.quitSafely()
        thread = null
        handler = null
    }

    /**
     * Пишет Integer в CarProperty (area 0 или первый известный).
     * Нужен для write-only ICM: AVAS 0x21400138, прогрев батареи 0x21400415.
     */
    fun setIntProperty(propertyId: Int, value: Int, label: String, onDone: (Boolean) -> Unit) {
        val h = handler
        if (h == null) {
            onDone(false)
            return
        }
        h.post {
            val mgr = propMgr
            if (mgr == null) {
                recorder.appendProbe(false, "$label: no CarPropertyManager")
                onDone(false)
                return@post
            }
            val areas = areasById[propertyId] ?: intArrayOf(0)
            val area = areas.firstOrNull() ?: 0
            try {
                val setInt = mgr.javaClass.methods.firstOrNull {
                    it.name == "setIntProperty" && it.parameterTypes.size == 3
                }
                if (setInt != null) {
                    setInt.invoke(mgr, propertyId, area, value)
                } else {
                    val setProp = mgr.javaClass.methods.firstOrNull {
                        it.name == "setProperty" && it.parameterTypes.size == 4
                    } ?: error("setProperty missing")
                    setProp.invoke(mgr, Integer::class.java, propertyId, area, value)
                }
                val okMsg = "$label CarProp 0x${Integer.toHexString(propertyId)} area=$area → $value"
                Log.i(TAG, okMsg)
                recorder.appendProbe(true, okMsg)
                onDone(true)
            } catch (t: Throwable) {
                val root = (t as? java.lang.reflect.InvocationTargetException)?.cause ?: t
                val err = "$label CarProp: ${root.javaClass.simpleName}: ${root.message}"
                Log.e(TAG, err, root)
                recorder.appendProbe(false, err)
                onDone(false)
            }
        }
    }

    private fun boot() {
        try {
            val carClass = Class.forName("android.car.Car")
            val create = carClass.getMethod("createCar", Context::class.java)
            val carObj = create.invoke(null, context)
                ?: run {
                    recorder.appendProbe(false, "Car.createCar вернул null")
                    return
                }
            car = carObj
            // createCar() на AAOS уже начинает connect; повторный connect() → IllegalStateException
            try {
                carClass.getMethod("connect").invoke(carObj)
            } catch (t: Throwable) {
                val root = (t as? java.lang.reflect.InvocationTargetException)?.cause ?: t
                if (root !is IllegalStateException) throw t
                Log.i(TAG, "Car already connecting/connected: ${root.message}")
            }

            if (!waitUntilConnected(carClass, carObj)) {
                recorder.appendProbe(false, "Car.createCar: таймаут ожидания isConnected")
                return
            }

            val propMgrObj = carClass.getMethod("getCarManager", String::class.java)
                .invoke(carObj, "property")
            if (propMgrObj == null) {
                recorder.appendProbe(false, "CarPropertyManager недоступен")
                return
            }
            propMgr = propMgrObj
            recorder.appendProbe(true, "CarPropertyManager подключён")

            dumpConfigs(propMgrObj)
            registerKnown(propMgrObj)
            pollAllKnown(propMgrObj)
            publishDash()
        } catch (t: Throwable) {
            Log.w(TAG, "vehicle capture boot failed", t)
            val root = (t as? java.lang.reflect.InvocationTargetException)?.cause ?: t
            recorder.appendProbe(
                false,
                "Car API недоступен: ${root.javaClass.simpleName}: ${root.message}",
            )
        }
    }

    private fun waitUntilConnected(carClass: Class<*>, carObj: Any): Boolean {
        val isConnected = runCatching { carClass.getMethod("isConnected") }.getOrNull()
            ?: return true
        repeat(40) {
            val ok = runCatching { isConnected.invoke(carObj) as Boolean }.getOrDefault(false)
            if (ok) return true
            try {
                Thread.sleep(100)
            } catch (_: InterruptedException) {
                return false
            }
        }
        return runCatching { isConnected.invoke(carObj) as Boolean }.getOrDefault(false)
    }

    private fun dumpConfigs(propMgrObj: Any) {
        try {
            val list = propMgrObj.javaClass.getMethod("getPropertyList").invoke(propMgrObj) as? List<*>
                ?: return
            val arr = JSONArray()
            for (cfg in list) {
                if (cfg == null) continue
                val id = cfg.javaClass.getMethod("getPropertyId").invoke(cfg) as Int
                val name = tryFindName(id)
                val access = runCatching { cfg.javaClass.getMethod("getAccess").invoke(cfg) as Int }.getOrNull()
                val change = runCatching { cfg.javaClass.getMethod("getChangeMode").invoke(cfg) as Int }.getOrNull()
                val areaIds = runCatching {
                    cfg.javaClass.getMethod("getAreaIds").invoke(cfg) as IntArray
                }.getOrDefault(intArrayOf(0))
                areasById[id] = areaIds
                val areas = JSONArray(areaIds.toList())
                arr.put(
                    JSONObject()
                        .put("id", id)
                        .put("idHex", "0x" + Integer.toHexString(id))
                        .put("name", name)
                        .put("access", access)
                        .put("changeMode", change)
                        .put("areas", areas),
                )
                KNOWN_IDS.add(id)
            }
            recorder.append(
                JSONObject()
                    .put("type", "property_list")
                    .put("count", arr.length())
                    .put("properties", arr),
                msg = "property_list count=${arr.length()}",
            )
        } catch (t: Throwable) {
            recorder.appendProbe(false, "getPropertyList: ${t.message}")
        }
    }

    private fun registerKnown(propMgrObj: Any) {
        try {
            val cbClass = Class.forName("android.car.hardware.property.CarPropertyManager\$CarPropertyEventCallback")
            callbackProxy = Proxy.newProxyInstance(
                cbClass.classLoader,
                arrayOf(cbClass),
            ) { _, method, args ->
                if (method.name == "onChangeEvent" && args != null && args.isNotEmpty()) {
                    handleValue(args[0])
                } else if (method.name == "onErrorEvent" && args != null && args.size >= 2) {
                    recorder.append(
                        JSONObject()
                            .put("type", "prop_error")
                            .put("id", args[0])
                            .put("area", args[1]),
                        msg = "prop_error id=${args[0]} area=${args[1]}",
                    )
                }
                null
            }
            val register = propMgrObj.javaClass.methods.firstOrNull {
                it.name == "registerCallback" && it.parameterTypes.size >= 3
            } ?: return
            for (id in KNOWN_IDS) {
                try {
                    register.invoke(propMgrObj, callbackProxy, id, 1f)
                } catch (_: Throwable) {
                }
            }
            recorder.append(
                JSONObject()
                    .put("type", "register")
                    .put("count", KNOWN_IDS.size),
                msg = "registerCallback count=${KNOWN_IDS.size}",
            )
        } catch (t: Throwable) {
            recorder.appendProbe(false, "registerCallback: ${t.message}")
        }
    }

    private fun tryUnregister() {
        val mgr = propMgr ?: return
        val cb = callbackProxy ?: return
        try {
            mgr.javaClass.methods.firstOrNull { it.name == "unregisterCallback" }
                ?.invoke(mgr, cb)
        } catch (_: Throwable) {
        }
    }

    private fun handleValue(valueObj: Any?) {
        if (valueObj == null) return
        try {
            val id = valueObj.javaClass.getMethod("getPropertyId").invoke(valueObj) as Int
            val area = runCatching {
                valueObj.javaClass.getMethod("getAreaId").invoke(valueObj) as Int
            }.getOrDefault(0)
            val status = runCatching {
                valueObj.javaClass.getMethod("getStatus").invoke(valueObj) as Int
            }.getOrNull()
            val value = runCatching {
                valueObj.javaClass.getMethod("getValue").invoke(valueObj)
            }.getOrNull()
            latest[id] = value
            recorder.appendProp(id, tryFindName(id), area, value, status)
            if (VhalOverlay.handles(id)) onSignal(id, area, value)
            publishDash()
        } catch (t: Throwable) {
            recorder.appendProbe(false, "onChangeEvent parse: ${t.message}")
        }
    }

    private fun pollAllKnown(propMgrObj: Any) {
        val getProperty = propMgrObj.javaClass.methods.firstOrNull {
            it.name == "getProperty" && it.parameterTypes.size == 2
        } ?: return
        for (id in KNOWN_IDS) {
            val areas = areasById[id] ?: intArrayOf(0)
            var got = false
            for (area in areas) {
                try {
                    val valueObj = getProperty.invoke(propMgrObj, id, area)
                    handleValue(valueObj)
                    got = true
                } catch (_: Throwable) {
                }
            }
            if (got || areas.size > 1) continue
            for (area in intArrayOf(1, 2, 4, 8, 16, 32, 64, 128)) {
                try {
                    val valueObj = getProperty.invoke(propMgrObj, id, area)
                    handleValue(valueObj)
                    break
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun pollSnapshot() {
        val mgr = propMgr ?: return
        pollAllKnown(mgr)
        val dash = buildDash()
        // Toy Vehicle / sandbox цифры в JSONL не пишем — реальная телеметрия идёт через Adapter.
        if (!dash.sandboxVhal) {
            recorder.appendDashSnapshot(dash, reason = "poll")
        }
        onDash(dash)
    }

    private fun publishDash() {
        val dash = buildDash()
        if (!dash.sandboxVhal) {
            recorder.appendDashSnapshot(dash, reason = "event")
        }
        onDash(dash)
    }

    private fun buildDash(): DashState {
        fun f(id: Int): Float? = (latest[id] as? Number)?.toFloat()
        fun i(id: Int): Int? = (latest[id] as? Number)?.toInt()
        fun b(id: Int): Boolean? = when (val v = latest[id]) {
            is Boolean -> v
            is Number -> v.toInt() != 0
            else -> null
        }

        // AAOS: EV_BATTERY_LEVEL = Wh, FUEL_LEVEL = мл, RANGE_REMAINING = м
        // ICM_REMAINOIL = % бака; ICM_REMAINOIL_L = литры (если живой).
        val evWh = f(ID_EV_BATTERY_LEVEL)
        val evCapWh = f(ID_EV_BATTERY_CAPACITY) ?: f(ID_EV_CURRENT_CAPACITY)
        val vendorSoc = f(ID_BMS2_SOC)
        val soc = when {
            vendorSoc != null && vendorSoc in 0f..100f -> vendorSoc
            evWh != null && evCapWh != null && evCapWh > 0f ->
                ((evWh / evCapWh) * 100f).coerceIn(0f, 100f)
            evWh != null && evWh in 0f..100f -> evWh
            else -> null
        }
        val batteryKwh = when {
            evWh != null && evWh > 100f -> (evWh / 1000f * 10f).toInt() / 10f
            else -> derivedBatteryKwh(soc)
        }

        val fuelMl = f(ID_FUEL_LEVEL)
        val fuelCapMl = f(ID_FUEL_CAPACITY)
        // На голове FUEL_LEVEL==CAPACITY==15000 — заглушка HAL, не уровень.
        val stubFuel = fuelMl != null && fuelCapMl != null && fuelMl == fuelCapMl && fuelMl >= 1000f
        val remainOilPct = f(ID_ICM_REMAINOIL)?.takeIf { it in 0f..100f }
        val remainOilL = f(ID_ICM_REMAINOIL_L)?.takeIf { it in 0f..DashState.FuelTankLiters }
        val fuelPct = when {
            remainOilPct != null -> remainOilPct
            remainOilL != null -> (remainOilL / DashState.FuelTankLiters) * 100f
            !stubFuel && fuelMl != null && fuelCapMl != null && fuelCapMl > 0f ->
                ((fuelMl / fuelCapMl) * 100f).coerceIn(0f, 100f)
            !stubFuel && fuelMl != null && fuelMl in 0f..100f -> fuelMl
            else -> null
        }
        val fuelL = when {
            remainOilL != null -> remainOilL
            fuelPct != null -> (fuelPct / 100f) * DashState.FuelTankLiters
            !stubFuel && fuelMl != null && fuelMl > 100f -> fuelMl / 1000f
            else -> null
        }

        fun metersOrKmToKm(raw: Float?): Int? {
            if (raw == null) return null
            return if (raw >= 1000f) (raw / 1000f).toInt() else raw.toInt()
        }
        val rangeEv = i(ID_HCU_RANGE_EV) ?: metersOrKmToKm(f(ID_RANGE_REMAINING))
        val rangeSum = i(ID_HCU_RANGE_SUM) ?: rangeEv
        val rangeOil = i(ID_HCU_RANGE_OIL)
        val chargeRate = f(ID_CHARGE_RATE)
        val acA = f(ID_OBC_AC_A)
        val acV = f(ID_OBC_AC_V)
        val chargeKw = when {
            chargeRate != null -> chargeRate
            acA != null && acV != null -> acA * acV / 1000f
            else -> null
        }
        val ignition = i(ID_IGNITION)
        val chargeConn = b(ID_CHARGE_PORT)
        val chargeState = i(ID_EV_CHARGE_STATE) ?: i(ID_BMS3_CHGSTS)
        val mode = when {
            chargeConn == true || (chargeKw != null && chargeKw > 0.3f) -> CabinMode.Charge
            ignition != null && ignition >= 2 -> CabinMode.Drive
            ignition != null -> CabinMode.Ready
            else -> null
        }
        val chargeStatus = when {
            chargeKw != null && chargeKw > 0.2f -> "зарядка"
            chargeConn == true -> "подключено"
            chargeState != null && chargeState > 0 -> "статус $chargeState"
            chargeConn == false -> "не заряжается"
            else -> null
        }
        val gearRaw = i(ID_GEAR_SELECTION) ?: i(ID_CURRENT_GEAR)
        val gear = decodeGear(gearRaw)
        val cabinTemp = f(ID_HVAC_TEMP)
        val outdoorTemp = f(ID_ENV_OUTSIDE)
        val odometer = f(ID_PERF_ODOMETER) ?: f(ID_ICM_ODOMETER_BAK)
        val trip = f(ID_ICM_TRIP_RESET) ?: f(ID_VCU_MILEAGE_AFT_START)
        val make = latest[ID_INFO_MAKE]?.toString()?.trim()?.ifBlank { null }
        val modelName = latest[ID_INFO_MODEL]?.toString()?.trim()?.ifBlank { null }
        val hasVendor = latest.containsKey(ID_BMS2_SOC) ||
            latest.containsKey(ID_HCU_RANGE_EV) ||
            latest.containsKey(ID_ICM_REMAINOIL) ||
            latest.containsKey(ID_ICM_REMAINOIL_L)
        // Без Chery vendor‑props CarProperty не источник истины (Toy Vehicle или урезанный список).
        val sandbox = !hasVendor
        val online = hasVendor
        val linkNote = when {
            sandbox ->
                "CarProperty без Chery vendor ($make $modelName) — телеметрия через Landmark Adapter"
            else -> null
        }

        // TPMS: standard TIRE_PRESSURE is zoned; vendor wheels if present
        val tpms = buildTpms()

        // В sandbox не подсовываем Toy Vehicle цифры как реальные.
        if (sandbox) {
            return DashState(
                online = false,
                sandboxVhal = true,
                vehicleMake = make,
                vehicleModel = modelName,
                vehicleLinkNote = linkNote,
                gear = null,
            )
        }

        return DashState(
            mode = mode,
            batterySoc = soc,
            batteryKwh = batteryKwh,
            batteryRangeKm = rangeEv,
            fuelLiters = fuelL,
            fuelPercent = fuelPct,
            fuelRangeKm = rangeOil,
            totalRangeKm = rangeSum,
            chargeKw = chargeKw,
            chargeCurrentA = acA?.takeIf { it > 0.2f },
            chargeVoltageV = acV?.takeIf { it > 50f },
            chargeMinutesLeft = i(ID_CHARGE_REMAIN_MIN),
            batteryTempMax = f(ID_BMS_TEMP_MAX),
            iceTempC = f(ID_ENGINE_COOLANT),
            iceRpm = i(ID_ENGINE_RPM) ?: f(ID_ENGINE_RPM)?.toInt(),
            generationKw = f(ID_VCU_INST_POWER),
            tpms = tpms,
            online = online,
            gear = gear,
            cabinTempC = cabinTemp,
            outdoorTempC = outdoorTemp,
            chargeStatus = chargeStatus,
            odometerKm = odometer,
            tripKm = trip,
            vehicleMake = make,
            vehicleModel = modelName,
            sandboxVhal = false,
            vehicleLinkNote = linkNote,
        )
    }

    private fun decodeGear(raw: Int?): String? {
        if (raw == null) return null
        // VehicleProperty GEAR_* bit values
        return when {
            raw and 0x4 != 0 || raw == 4 -> "P"
            raw and 0x2 != 0 || raw == 2 -> "R"
            raw and 0x1 != 0 || raw == 1 -> "N"
            raw and 0x8 != 0 || raw == 8 -> "D"
            raw in 16..256 -> "D"
            else -> raw.toString()
        }
    }

    private fun buildTpms(): TpmsSnapshot {
        val now = System.currentTimeMillis()
        fun wheel(pId: Int?, tId: Int?): TyreReading {
            val p = pId?.let { (latest[it] as? Number)?.toFloat() }
            val t = tId?.let { (latest[it] as? Number)?.toInt() }
            return TyreReading(p, t, if (p != null || t != null) now else 0L)
        }
        // Standard TIRE_PRESSURE areas unknown — leave empty if vendor not present
        return TpmsSnapshot(
            wheels = mapOf(
                TpmsWheel.Fl to wheel(ID_TPMS_FL_P, ID_TPMS_FL_T),
                TpmsWheel.Fr to wheel(ID_TPMS_FR_P, ID_TPMS_FR_T),
                TpmsWheel.Rl to wheel(ID_TPMS_RL_P, ID_TPMS_RL_T),
                TpmsWheel.Rr to wheel(ID_TPMS_RR_P, ID_TPMS_RR_T),
            ),
        )
    }

    companion object {
        private const val TAG = "VehicleCapture"
        private const val POLL_MS = 2000L

        private val KNOWN_IDS = linkedSetOf(
            // standard
            0x11600207, 0x11600204, 0x11600703, 0x11400400, 0x11400401, 0x11200402, 0x11400409,
            0x11600307, 0x11200405, 0x11600308, 0x11600309, 0x1160030c,
            0x1120030b, 0x11400f41, 0x11600305, 0x11600301, 0x11600304,
            0x11400303, 0x1760030a,
            0x17600309, 0x15600502, 0x11200407, 0x11100101, 0x11100102,
            0x11400103, 0x1140040c, 0x11400f44, 0x11200308, 0x11400f45,
            // vendor from live logcat / dumpsys
            0x21600094, 0x21400422, 0x21400421, 0x21400122, 0x216003c2,
            0x214001f5, 0x21600097, 0x2160025c, 0x214001ec, 0x21400099,
            0x214004e2, 0x21600210, 0x2160020f, 0x21400551, 0x2160019d,
            0x216000a6, 0x216000bc, 0x21400243,
            // AVAS: write ICM, read AMP
            0x21400138, 0x2140015a,
            // ручной прогрев батареи: write ICM REQ, read BMS STS
            0x21400415, 0x2140046f, 0x21400470,
        )

        private const val ID_INFO_MAKE = 0x11100101
        private const val ID_INFO_MODEL = 0x11100102
        private const val ID_EV_BATTERY_LEVEL = 0x11600309
        private const val ID_EV_BATTERY_CAPACITY = 0x11600106
        private const val ID_EV_CURRENT_CAPACITY = 0x1160030d
        private const val ID_BMS2_SOC = 0x21600094
        private const val ID_FUEL_LEVEL = 0x11600307
        private const val ID_FUEL_CAPACITY = 0x11600104
        private const val ID_ICM_REMAINOIL = 0x21400122
        private const val ID_ICM_REMAINOIL_L = 0x216003c2
        private const val ID_RANGE_REMAINING = 0x11600308
        private const val ID_HCU_RANGE_EV = 0x21400422
        private const val ID_HCU_RANGE_SUM = 0x21400421
        private const val ID_HCU_RANGE_OIL = 0x214001f5
        private const val ID_CHARGE_RATE = 0x1160030c
        private const val ID_OBC_AC_A = 0x21600097
        private const val ID_OBC_AC_V = 0x2160025c
        private const val ID_CHARGE_REMAIN_MIN = 0x21400099
        private const val ID_IGNITION = 0x11400409
        private const val ID_CHARGE_PORT = 0x1120030b
        private const val ID_EV_CHARGE_STATE = 0x11400f41
        private const val ID_BMS3_CHGSTS = 0x214001ec
        private const val ID_GEAR_SELECTION = 0x11400400
        private const val ID_CURRENT_GEAR = 0x11400401
        private const val ID_HVAC_TEMP = 0x15600502
        private const val ID_ENV_OUTSIDE = 0x11600703
        private const val ID_PERF_ODOMETER = 0x11600204
        private const val ID_ICM_ODOMETER_BAK = 0x216000bc
        private const val ID_ICM_TRIP_RESET = 0x216000a6
        private const val ID_VCU_MILEAGE_AFT_START = 0x21400243
        private const val ID_ENGINE_RPM = 0x11600305
        private const val ID_ENGINE_COOLANT = 0x11600301
        private const val ID_BMS_TEMP_MAX = 0x214004e2
        private const val ID_VCU_INST_POWER = 0x21600210

        // Placeholder vendor TPMS ids — filled if property_list discovers matching names later
        private var ID_TPMS_FL_P: Int? = null
        private var ID_TPMS_FR_P: Int? = null
        private var ID_TPMS_RL_P: Int? = null
        private var ID_TPMS_RR_P: Int? = null
        private var ID_TPMS_FL_T: Int? = null
        private var ID_TPMS_FR_T: Int? = null
        private var ID_TPMS_RL_T: Int? = null
        private var ID_TPMS_RR_T: Int? = null

        private val NAME_BY_ID = mapOf(
            0x11600207 to "PERF_VEHICLE_SPEED",
            0x11600204 to "PERF_ODOMETER",
            0x11600703 to "ENV_OUTSIDE_TEMPERATURE",
            0x11400400 to "GEAR_SELECTION",
            0x11400401 to "CURRENT_GEAR",
            0x11200402 to "PARKING_BRAKE_ON",
            0x11400409 to "IGNITION_STATE",
            0x11600307 to "FUEL_LEVEL",
            0x11600308 to "RANGE_REMAINING",
            0x11600309 to "EV_BATTERY_LEVEL",
            0x1160030c to "EV_BATTERY_INSTANTANEOUS_CHARGE_RATE",
            0x11600305 to "ENGINE_RPM",
            0x11600301 to "ENGINE_COOLANT_TEMP",
            0x11600304 to "ENGINE_OIL_TEMP",
            0x11400303 to "ENGINE_OIL_LEVEL",
            0x11400f41 to "EV_CHARGE_STATE",
            0x1760030a to "CRITICALLY_LOW_TIRE_PRESSURE",
            0x17600309 to "TIRE_PRESSURE",
            0x15600502 to "HVAC_TEMPERATURE_CURRENT",
            0x21600094 to "BMS2_N_SOC",
            0x21400422 to "HCU_N_DRVRANGEBSWLTC_EV",
            0x21400421 to "HCU_N_DRVRANGEBSWLTC_SUM",
            0x21400122 to "ICM_REMAINOIL",
            0x216003c2 to "ICM_REMAINOIL_L",
            0x214001f5 to "HCU_REMAINMILEAGE_OIL",
            0x21600097 to "OBC1_N_ACCURRENT",
            0x2160025c to "OBC1_N_ACVOLTAGE",
            0x21400099 to "BMS3_N_CHARGINGREMAINTIME",
            0x214004e2 to "BMS2_N_CMATEMPMAX",
            0x21600210 to "VCU_INSTPOWERDISP",
            0x216000a6 to "ICM_SUBTOTALODOMETER_RESET",
            0x216000bc to "ICM_ODOMETER_BAK",
            0x21400243 to "VCU_MILEAGEAFTSTRT",
            0x21400138 to "ICM_LIVEACOUSTICSSWSTS",
            0x2140015a to "AMP_LIVEACOUSTICSSWSTS",
            0x21400415 to "ICM_CHARGEPREHEATINGREQ",
            0x2140046f to "BMS3_CHARGEPREHEATINGSTS",
            0x21400470 to "BMS3_CHARGEPREHEATINGWORKSTS",
        )

        private fun tryFindName(id: Int): String? = NAME_BY_ID[id]
    }
}
