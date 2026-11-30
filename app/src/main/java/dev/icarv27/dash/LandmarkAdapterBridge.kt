package dev.icarv27.dash

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Parcel
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Клиент к exported [AdapterApiService] (com.landmark.adapter.service).
 *
 * Цепочка: bind → IAdapterApi.getManager("vehicle_service") → IVehicle.getFunctionValue(id).
 * Без Magisk/priv-app: сервис уже system uid и читает Chery VHAL сам.
 */
class LandmarkAdapterBridge(
    private val context: Context,
    private val recorder: TelemetryRecorder,
    private val onDash: (DashState) -> Unit,
) {
    private val running = AtomicBoolean(false)
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var adapterBinder: IBinder? = null
    private var vehicleBinder: IBinder? = null
    private var bound = false

    private val latest = LinkedHashMap<Int, Any?>()
    private val latestStatus = LinkedHashMap<Int, Int>()
    private val reportedMiss = HashSet<Int>()
    /** Функции, которые адаптер уже отдал хотя бы раз. Их опрашиваем каждый цикл. */
    private val activeIds = LinkedHashSet<Int>()
    private var sweepCursor = 0
    private var sweepLoops = 0
    private var presentReported = -1

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            adapterBinder = service
            handler?.post {
                try {
                    vehicleBinder = getManager(service ?: return@post, SERVICE_VEHICLE)
                    if (vehicleBinder == null) {
                        recorder.appendProbe(false, "AdapterApi getManager(vehicle_service)=null")
                        return@post
                    }
                    recorder.appendProbe(true, "Landmark IVehicle binder OK")
                    pollOnce()
                } catch (t: Throwable) {
                    Log.w(TAG, "onServiceConnected failed", t)
                    recorder.appendProbe(false, "AdapterApi connect: ${t.javaClass.simpleName}: ${t.message}")
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            adapterBinder = null
            vehicleBinder = null
            recorder.appendProbe(false, "AdapterApi disconnected")
        }
    }

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val t = HandlerThread("icar-landmark-adapter").also { it.start() }
        thread = t
        handler = Handler(t.looper)
        handler?.post { bind() }
        handler?.postDelayed(object : Runnable {
            override fun run() {
                if (!running.get()) return
                pollOnce()
                handler?.postDelayed(this, FAST_MS)
            }
        }, FAST_MS)
    }

    /**
     * Проверка записи лимита заряда: прочитать, записать то же число, прочитать снова.
     * Чужое число пишется только если повторное чтение совпало.
     */
    /**
     * Стоп зарядки: импульсы 0xA11F / 0xA04A часто write-only (чтение пустое) —
     * [writeFirstAvailable] тогда врал «no readable signal». Пишем оба без readback.
     */
    fun stopCharging(onDone: (Boolean) -> Unit) {
        setAdapterValue(FN_CHARGING_STOP_REQUEST, 1, "charging stop request", confirmReadback = false) { ok1 ->
            setAdapterValue(FN_CHARGE_STOP_REQ, 1, "charge stop req", confirmReadback = false) { ok2 ->
                onDone(ok1 || ok2)
            }
        }
    }

    fun setChargePortLocked(locked: Boolean, onDone: (Boolean) -> Unit) {
        writeChargeInt(FN_CHARGE_LOCK, if (locked) 1 else 0, "charge lock", onDone)
    }

    fun setChargeAutoUnlock(on: Boolean, onDone: (Boolean) -> Unit) {
        writeChargeInt(FN_CHARGE_AUTOUNLOCK, if (on) 1 else 2, "charge autounlock", onDone)
    }

    fun setChargeCurrentLimit(code: Int, onDone: (Boolean) -> Unit) {
        writeChargeInt(FN_CHARGE_CURRENT_SET, code, "charge current set", onDone)
    }

    fun setBookCharge(on: Boolean, onDone: (Boolean) -> Unit) {
        writeChargeInt(FN_BOOK_CHARGE, if (on) 3 else 1, "book charge", onDone)
    }

    fun setChargePreheat(on: Boolean, onDone: (Boolean) -> Unit) {
        // 0xA07E — STS (часто только чтение). На шине 0=вкл, 1=выкл.
        setAdapterValue(FN_BMS_PREHEAT, LandmarkSignals.chargePreheatToBus(on), "charge preheat", onDone)
    }

    /**
     * FUNCTION_GASCAP_OPEN_REQ 0xA1F4 — импульс «открыть лючок».
     * Часто write-only (чтение пустое), как ICM_GASCAPOPENREQ 0x2140011e у штатного.
     */
    fun openFuelCap(onDone: (Boolean) -> Unit) {
        setAdapterValue(FN_GASCAP_OPEN_REQ, 1, "fuel cap open", confirmReadback = false, onDone)
    }

    private fun writeFirstAvailable(ids: IntArray, value: Int, label: String, onDone: (Boolean) -> Unit) {
        withVehicle(label, onDone) { vehicle ->
            var id = 0
            var before: FnValue? = null
            for (candidate in ids) {
                val read = getFunctionValue(vehicle, candidate) ?: continue
                id = candidate
                before = read
                break
            }
            val current = before
            if (current == null) {
                recorder.appendProbe(false, "$label: no readable signal")
                onDone(false)
                return@withVehicle
            }
            setFunctionValue(vehicle, current.copy(value = boxLike(current.value, value)))
            recorder.appendProbe(true, "$label ${AdapterFunctions.name(id)} ${current.value} → $value")
            onDone(true)
        }
    }

    /**
     * Запись числа в сигнал адаптера.
     * Если чтение пустое (write-only вроде AVAS / pulse reset) — пишем Integer напрямую.
     * [confirmReadback]=false: успех = запись без исключения (климат / импульсы, где readback врёт).
     */
    fun setAdapterValue(
        id: Int,
        value: Number,
        label: String,
        onDone: (Boolean) -> Unit,
    ) {
        setAdapterValue(id, value, label, confirmReadback = true, onDone)
    }

    fun setAdapterValue(
        id: Int,
        value: Number,
        label: String,
        confirmReadback: Boolean,
        onDone: (Boolean) -> Unit,
    ) {
        withVehicle(label, onDone) { vehicle ->
            val before = getFunctionValue(vehicle, id)
            val fv = if (before != null) {
                before.copy(value = boxLikeNumber(before.value, value))
            } else {
                FnValue(id, areaId = 0, status = 0, value = value.toInt())
            }
            setFunctionValue(vehicle, fv)
            if (!confirmReadback) {
                val from = before?.value?.toString() ?: "∅"
                val mode = if (before == null) " forced" else ""
                val msg = "$label $from → ${fv.value}$mode (no readback)"
                Log.i(TAG, msg)
                recorder.appendProbe(true, msg)
                onDone(true)
                return@withVehicle
            }
            // Сразу читаем обратно: binder может сказать ok, а VehicleImpl — тихо no-op.
            // Рекуперация 0xA029 доезжает до VCU медленнее обычных флагов.
            Thread.sleep(if (id == FN_RECOVERY_MANUAL) 450 else 150)
            val after = getFunctionValue(vehicle, id)
            val want = (fv.value as? Number)?.toInt()
            val got = (after?.value as? Number)?.toInt()
            val from = before?.value?.toString() ?: "∅"
            val mode = if (before == null) " forced" else ""
            val stuck = want != null && got != null && want == got
            val msg = "$label $from → ${fv.value}$mode readback=${after?.value}"
            Log.i(TAG, msg)
            recorder.appendProbe(stuck, msg)
            onDone(stuck)
        }
    }

    private fun writeChargeInt(id: Int, value: Int, label: String, onDone: (Boolean) -> Unit) {
        withVehicle(label, onDone) { vehicle ->
            val before = getFunctionValue(vehicle, id)
            if (before == null) {
                recorder.appendProbe(false, "$label: read empty ${AdapterFunctions.name(id)}")
                onDone(false)
                return@withVehicle
            }
            setFunctionValue(vehicle, before.copy(value = boxLike(before.value, value)))
            recorder.appendProbe(true, "$label ${before.value} → $value")
            onDone(true)
        }
    }

    private fun withVehicle(label: String, onDone: (Boolean) -> Unit, block: (IBinder) -> Unit) {
        val h = handler
        if (h == null) {
            onDone(false)
            return
        }
        h.post(object : Runnable {
            var tries = 0
            override fun run() {
                val vehicle = vehicleBinder
                if (vehicle == null && tries++ < 20) {
                    h.postDelayed(this, 500)
                    return
                }
                if (vehicle == null) {
                    recorder.appendProbe(false, "$label: no binder")
                    onDone(false)
                    return
                }
                try {
                    block(vehicle)
                } catch (t: Throwable) {
                    recorder.appendProbe(false, "$label: ${t.javaClass.simpleName}: ${t.message}")
                    onDone(false)
                }
            }
        })
    }

    fun setChargeLimit(percent: Int, onDone: (Boolean) -> Unit) {
        val h = handler
        if (h == null) {
            onDone(false)
            return
        }
        val target = percent.coerceIn(50, 100)
        h.post(object : Runnable {
            var tries = 0
            override fun run() {
                val vehicle = vehicleBinder
                if (vehicle == null && tries++ < 20) {
                    h.postDelayed(this, 500)
                    return
                }
                if (vehicle == null) {
                    recorder.appendProbe(false, "charge limit set: no binder")
                    onDone(false)
                    return
                }
                try {
                    val before = getFunctionValue(vehicle, FN_CHARGE_SOC_LIMIT)
                    if (before == null) {
                        recorder.appendProbe(false, "charge limit set: read empty")
                        onDone(false)
                        return
                    }
                    setFunctionValue(vehicle, before.copy(value = boxLike(before.value, target)))
                    recorder.appendProbe(true, "charge limit set ${before.value} → $target")
                    onDone(true)
                } catch (t: Throwable) {
                    recorder.appendProbe(false, "charge limit set: ${t.javaClass.simpleName}: ${t.message}")
                    onDone(false)
                }
            }
        })
    }

    fun probeChargeLimit() {
        val h = handler ?: run {
            recorder.appendProbe(false, "charge limit probe: adapter thread not started")
            return
        }
        h.post(object : Runnable {
            var tries = 0
            override fun run() {
                val vehicle = vehicleBinder
                if (vehicle == null && tries++ < 20) {
                    h.postDelayed(this, 500)
                    return
                }
                if (vehicle == null) {
                    recorder.appendProbe(false, "charge limit probe: no IVehicle binder")
                    return
                }
                try {
                    runChargeLimitProbe(vehicle)
                } catch (t: Throwable) {
                    recorder.appendProbe(false, "charge limit probe: ${t.javaClass.simpleName}: ${t.message}")
                }
            }
        })
    }

    private fun runChargeLimitProbe(vehicle: IBinder) {
        val before = getFunctionValue(vehicle, FN_CHARGE_SOC_LIMIT)
        if (before == null) {
            recorder.appendProbe(false, "charge limit probe: read empty")
            return
        }
        val original = (before.value as? Number)?.toInt()
        recorder.appendProbe(
            true,
            "charge limit read ${before.value} area=${before.areaId} status=${before.status} class=${before.value?.javaClass?.name}",
        )
        setFunctionValue(vehicle, before)
        val echoed = getFunctionValue(vehicle, FN_CHARGE_SOC_LIMIT)
        val echoInt = (echoed?.value as? Number)?.toInt()
        val echoOk = echoed != null && echoInt == original
        recorder.appendProbe(
            echoOk,
            "charge limit echo wrote ${before.value} read ${echoed?.value}",
        )
        if (!echoOk || original == null) return
        val next = (original - 5).coerceIn(50, 100)
        val written = before.copy(value = boxLike(before.value, next))
        setFunctionValue(vehicle, written)
        val after = getFunctionValue(vehicle, FN_CHARGE_SOC_LIMIT)
        val afterInt = (after?.value as? Number)?.toInt()
        recorder.appendProbe(
            afterInt == next,
            "charge limit set $original → $next read ${after?.value}",
        )
    }

    private fun boxLike(sample: Any?, number: Int): Any = boxLikeNumber(sample, number)

    private fun boxLikeNumber(sample: Any?, number: Number): Any = when (sample) {
        is Float -> number.toFloat()
        is Double -> number.toDouble()
        is Long -> number.toLong()
        else -> if (number.toDouble() % 1.0 == 0.0) number.toInt() else number.toFloat()
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        handler?.post {
            try {
                if (bound) context.unbindService(connection)
            } catch (_: Throwable) {
            }
            bound = false
            adapterBinder = null
            vehicleBinder = null
        }
        thread?.quitSafely()
        thread = null
        handler = null
    }

    private fun bind() {
        val intent = Intent().setComponent(
            ComponentName(ADAPTER_PKG, ADAPTER_SERVICE),
        )
        val ok = try {
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (t: Throwable) {
            recorder.appendProbe(false, "bindService AdapterApi: ${t.message}")
            false
        }
        bound = ok
        if (!ok) {
            recorder.appendProbe(false, "bindService AdapterApi returned false")
        } else {
            recorder.appendProbe(true, "bindService AdapterApi requested")
        }
    }

    private var slowOrder = IntArray(0)
    private var slowPos = 0

    private fun pollOnce() {
        val vehicle = vehicleBinder ?: return
        // Мощность и рекуперация не ждут обход сотен id: их читаем и рисуем сразу.
        for (id in FAST_IDS) readFunction(vehicle, id)
        if (latest.isNotEmpty()) onDash(buildDash())
        if (slowOrder.isEmpty() || slowPos >= slowOrder.size) rebuildSlowOrder()
        var left = SLOW_PER_TICK
        while (left > 0 && slowPos < slowOrder.size) {
            readFunction(vehicle, slowOrder[slowPos])
            slowPos++
            left--
        }
        if (slowPos < slowOrder.size) return
        if (sweepLoops > 0 && presentReported != activeIds.size) {
            presentReported = activeIds.size
            recorder.appendProbe(
                true,
                "adapter sweep present=${activeIds.size} catalog=${AdapterFunctions.IDS.size} loop=$sweepLoops",
            )
        }
        if (latest.isNotEmpty()) {
            val watched = LinkedHashMap<Int, Any?>()
            val watchedStatus = LinkedHashMap<Int, Int>()
            val watchedNames = HashMap<Int, String>()
            for (id in WATCHED_IDS) {
                if (!latest.containsKey(id)) continue
                watched[id] = latest[id]
                latestStatus[id]?.let { watchedStatus[id] = it }
                AdapterFunctions.name(id)?.let { watchedNames[id] = it }
            }
            recorder.appendAdapterSnapshot(
                functions = watched,
                statuses = watchedStatus,
                names = watchedNames,
            )
            val dash = buildDash()
            recorder.appendDashSnapshot(dash, reason = "adapter")
            onDash(dash)
        }
    }

    private fun rebuildSlowOrder() {
        val fast = HashSet<Int>(FAST_IDS.size)
        for (id in FAST_IDS) fast.add(id)
        val batch = LinkedHashSet<Int>(WATCHED_IDS.size + activeIds.size + DISCOVER_CHUNK)
        for (id in WATCHED_IDS) if (id !in fast) batch.add(id)
        for (id in activeIds) if (id !in fast) batch.add(id)
        val catalog = AdapterFunctions.IDS
        if (catalog.isNotEmpty()) {
            val n = catalog.size
            repeat(DISCOVER_CHUNK) {
                val id = catalog[sweepCursor % n]
                if (id !in fast) batch.add(id)
                sweepCursor++
                if (sweepCursor % n == 0) sweepLoops++
            }
        }
        slowOrder = batch.toIntArray()
        slowPos = 0
    }

    private fun readFunction(vehicle: IBinder, id: Int) {
        val label = AdapterFunctions.name(id) ?: Integer.toHexString(id)
        try {
            val fv = getFunctionValue(vehicle, id)
            if (fv == null) {
                if (reportedMiss.add(id)) {
                    recorder.appendProbe(false, "adapter absent $label")
                }
                return
            }
            activeIds.add(id)
            latest[id] = fv.value
            latestStatus[id] = fv.status
            if (id == FN_INFO_VIN) {
                val raw = when (val v = fv.value) {
                    is String -> v
                    is ByteArray -> v.toString(Charsets.UTF_8)
                    else -> v?.toString()
                }
                recorder.setVehicleVin(raw)
            }
            recorder.appendProp(
                id = id,
                name = AdapterFunctions.name(id),
                area = fv.areaId,
                value = fv.value,
                status = fv.status,
                source = "adapter",
            )
        } catch (t: Throwable) {
            Log.d(TAG, "getFunctionValue 0x${Integer.toHexString(id)}: ${t.message}")
            if (reportedMiss.add(id)) {
                recorder.appendProbe(false, "adapter error $label: ${t.message}")
            }
        }
    }

    private fun buildDash(): DashState = LandmarkSignals.build(latest)

    // ---- Binder helpers (no vendor AAR on classpath) ----

    private fun getManager(adapter: IBinder, name: String): IBinder? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(IADAPTER_DESCRIPTOR)
            data.writeString(name)
            adapter.transact(TRANSACTION_GET_MANAGER, data, reply, 0)
            reply.readException()
            reply.readStrongBinder()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun getFunctionValue(vehicle: IBinder, functionId: Int): FnValue? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(IVEHICLE_DESCRIPTOR)
            data.writeInt(functionId)
            vehicle.transact(TRANSACTION_GET_FUNCTION_VALUE, data, reply, 0)
            reply.readException()
            val present = reply.readInt()
            if (present == 0) null else readFunctionValue(reply)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun setFunctionValue(vehicle: IBinder, fv: FnValue) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(IVEHICLE_DESCRIPTOR)
            data.writeInt(1)
            data.writeInt(fv.functionId)
            data.writeInt(fv.areaId)
            data.writeInt(fv.status)
            val value = fv.value
            if (value == null) {
                data.writeString(null)
            } else {
                data.writeString(value.javaClass.name)
                when (value) {
                    is String -> writeBytes(data, value.toByteArray(Charsets.UTF_8))
                    is ByteArray -> writeBytes(data, value)
                    else -> data.writeValue(value)
                }
            }
            if (!vehicle.transact(TRANSACTION_SET_FUNCTION_VALUE, data, reply, 0)) {
                throw IllegalStateException("transact setFunctionValue returned false")
            }
            reply.readException()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun writeBytes(parcel: Parcel, bytes: ByteArray) {
        if (android.os.Build.VERSION.SDK_INT >= 33) parcel.writeBlob(bytes) else parcel.writeByteArray(bytes)
    }

    private fun readFunctionValue(parcel: Parcel): FnValue {
        val functionId = parcel.readInt()
        val areaId = parcel.readInt()
        val status = parcel.readInt()
        val className = parcel.readString()
        val value: Any? = when (className) {
            null -> null
            "java.lang.String" -> {
                val bytes = if (android.os.Build.VERSION.SDK_INT >= 33) {
                    parcel.readBlob()
                } else {
                    parcel.createByteArray()
                }
                bytes?.toString(Charsets.UTF_8)
            }
            "[B" -> {
                if (android.os.Build.VERSION.SDK_INT >= 33) parcel.readBlob() else parcel.createByteArray()
            }
            else -> {
                // Integer / Float / Boolean / arrays via Parcel.writeValue
                @Suppress("DEPRECATION")
                parcel.readValue(java.lang.ClassLoader.getSystemClassLoader())
            }
        }
        return FnValue(functionId, areaId, status, value)
    }

    private data class FnValue(
        val functionId: Int,
        val areaId: Int,
        val status: Int,
        val value: Any?,
    )

    companion object {
        private const val TAG = "LandmarkAdapter"
        /** Быстрый опрос мощности. Полный каталог идёт мелкими кусками и экран не ждёт. */
        private const val FAST_MS = 250L
        private const val SLOW_PER_TICK = 24
        /** Сколько ещё не виденных id брать за один проход медленной очереди. */
        private const val DISCOVER_CHUNK = 80
        private val FAST_IDS = intArrayOf(
            0xA12D, // FUNCTION_INSTANT_POWER_DISPLAY
            0xA07C, // FUNCTION_CHARGE_POWER_CONSUMPTION
            0xA530, // FUNCTION_ENGINE_SPEED
            0xA0D7, // FUNCTION_N_DISPLAY_GEAR
            0xA156, // FUNCTION_CURRENT_GEAR
            0xA079, // AC connect
            0xA073, // DC connect
            0xA078, // charge status
            0xA082, // AC voltage
            0xA083, // slow current
        )

        private const val ADAPTER_PKG = "com.landmark.adapter.service"
        private const val ADAPTER_SERVICE = "com.landmark.adapter.service.AdapterApiService"
        private const val SERVICE_VEHICLE = "vehicle_service"
        private const val IADAPTER_DESCRIPTOR = "com.landmark.adapter.lib.IAdapterApi"
        private const val IVEHICLE_DESCRIPTOR = "com.landmark.adapter.lib.vehicle.IVehicle"
        private const val TRANSACTION_GET_MANAGER = 1
        private const val TRANSACTION_GET_FUNCTION_VALUE = 3
        private const val TRANSACTION_SET_FUNCTION_VALUE = 7
        private const val FN_CHARGE_SOC_LIMIT = 0xA047
        private const val FN_CHARGE_LOCK = 0xA041
        private const val FN_CHARGE_AUTOUNLOCK = 0xA042
        private const val FN_CHARGE_CURRENT_SET = 0xA043
        private const val FN_BOOK_CHARGE = 0xA046
        private const val FN_BMS_PREHEAT = 0xA07E
        private const val FN_BMS_PREHEAT_WORK = 0xA07F
        private const val FN_GASCAP_OPEN_REQ = 0xA1F4
        private const val FN_CHARGE_STOP_REQ = 0xA04A
        private const val FN_CHARGING_STOP_REQUEST = 0xA11F
        /** FUNCTION_INFO_VIN — строка VIN с адаптера. */
        private const val FN_INFO_VIN = 0xA154

        // From dumpsys activity service … AdapterApiService (VehicleImpl Callback Dump)
        private const val FN_DYNA_ENDURANCE = 0xA044
        private const val FN_STANDARD_ENDURANCE = 0xA045
        private const val FN_DRVRANGE_NEDC_OIL = 0xA446
        private const val FN_DRVRANGE_NEDC_SUM = 0xA447
        private const val FN_DRVRANGE_NEDC_EV = 0xA448
        private const val FN_OUT_TEMP = 0xA06B
        private const val FN_TAMB_VALID = 0xA291
        private const val FN_STEER_ANGLE = 0xA148
        private const val FN_ENGERY_MODE = 0xA1F7
        private const val FN_FORCE_ELEC = 0xA1F6
        private const val FN_FORCE_GEN = 0xA1F8
        private const val FN_RECOVERY = 0xA02B
        private const val FN_RECOVERY_MANUAL = 0xA029
        private const val FN_DRIVESTYLE = 0xA504
        private const val FN_DRIVE_COMBO = 0xA507
        private const val FN_HVAC_POWER = 0xA04E
        private const val FN_HVAC_AC = 0xA04F
        private const val FN_HVAC_AUTO = 0xA057
        private const val FN_HVAC_BLOW = 0xA053
        private const val FN_HVAC_LOOP = 0xA056
        private const val FN_HVAC_DEMIST = 0xA054
        private const val FN_HVAC_AIR = 0xA052
        private const val FN_HVAC_PASSENGER = 0xA1C6
        private const val FN_STEER_HEAT = 0xA1CB
        private const val FN_SEAT_HEAT = 0xA05F
        private const val FN_SINCE_START_OIL = 0xA1FE
        private const val FN_TRIP_A_OIL = 0xA202
        private const val FN_AVG_TRIP_OIL = 0xA20A
        private const val FN_AVG_TRIP_ELEC = 0xA209
        private const val FN_SYSTEM_POWER = 0xA0F3
        private const val FN_HVAC_MAIN_TEMP = 0xA05A
        private const val FN_DC_CHARGER_CONN = 0xA073
        private const val FN_CHARGE_STATUS = 0xA078
        private const val FN_AC_CHARGER_CONN = 0xA079
        private const val FN_CHARGE_POWER = 0xA07C
        private const val FN_AC_VOLTAGE = 0xA082 // FUNCTION_AC_VOLTAGE_INPUT_VALUE
        private const val FN_CHARGE_CURRENT_SLOW = 0xA083 // FUNCTION_CHARGE_ELECTRICITY_SLOW
        private const val FN_TPMS_FL_P = 0xA08F
        private const val FN_TPMS_FR_P = 0xA090
        private const val FN_TPMS_RL_P = 0xA091
        private const val FN_TPMS_RR_P = 0xA092
        private const val FN_TPMS_FL_T = 0xA093
        private const val FN_TPMS_FR_T = 0xA094
        private const val FN_TPMS_RL_T = 0xA095
        private const val FN_TPMS_RR_T = 0xA096
        private const val FN_N_DISPLAY_GEAR = 0xA0D7
        private const val FN_SOC = 0xA10E
        private const val FN_REMAIN_MILEAGE_OIL = 0xA114
        private const val FN_REMAIN_MILEAGE_SUM = 0xA115
        private const val FN_CURRENT_GEAR = 0xA156
        private const val FN_EBS_SOC = 0xA186
        private const val FN_VCU_DST_EV = 0xA19A
        private const val FN_RMCU_TEMP = 0xA1BB
        private const val FN_FMCU_TEMP = 0xA1BC
        private const val FN_RMCU_MOT_TEMP = 0xA1BD
        private const val FN_FMCU_MOT_TEMP = 0xA1BE
        private const val FN_DISP_TOTDST = 0xA1C1
        private const val FN_SINCE_START_ODO_ELEC = 0xA1FD
        private const val FN_TRIP_A_ODO_ELEC = 0xA201
        private const val FN_ENGINE_COOLANT = 0xA295
        /** FUNCTION_BMS4_N_CMA_TEMP_MAX, максимум температуры ячеек. Минимума и среднего в адаптере нет. */
        private const val FN_BMS4_TEMP_MAX = 0xA162
        /** FUNCTION_ENGINE_SPEED, об/мин. */
        private const val FN_ENGINE_SPEED = 0xA530
        /** FUNCTION_INSTANT_POWER_DISPLAY = VCU_INSTPOWERDISP. */
        private const val FN_INSTANT_POWER = 0xA12D
        private const val FN_REMAIN_OIL = 0xA335 // 41781
        private const val FN_DRVRANGE_CLTC_EV = 0xA336 // 41782
        private const val FN_DRVRANGE_WLTC_EV = 0xA339
        private const val FN_DRVRANGE_WLTC_OIL = 0xA340
        private const val FN_DRVRANGE_WLTC_SUM = 0xA341
        private const val FN_REMAIN_OIL_L = 0xA342 // 41794
        private const val FN_FUEL_CHARGE = 0xA368
        private const val FN_MCU_FUEL_PERCENT = 0xA482 // 42114
        private const val FN_DRIVE_MODE = 0xA028
        private const val FN_DRIVE_MODE_VCU = 0xA02A
        private const val FN_LIVE_ACOUSTICS = 0xA250

        private val WATCHED_IDS = intArrayOf(
            FN_INFO_VIN,
            FN_DRIVE_MODE, FN_DRIVE_MODE_VCU, FN_DRIVESTYLE, FN_DRIVE_COMBO,
            FN_ENGERY_MODE, FN_FORCE_ELEC, FN_FORCE_GEN, FN_RECOVERY, FN_RECOVERY_MANUAL,
            FN_STEER_ANGLE, FN_TAMB_VALID,
            FN_SOC, FN_EBS_SOC,
            FN_VCU_DST_EV, FN_STANDARD_ENDURANCE, FN_DYNA_ENDURANCE,
            FN_DRVRANGE_NEDC_EV, FN_DRVRANGE_NEDC_OIL, FN_DRVRANGE_NEDC_SUM,
            FN_DRVRANGE_CLTC_EV,
            FN_DRVRANGE_WLTC_EV, FN_DRVRANGE_WLTC_OIL, FN_DRVRANGE_WLTC_SUM,
            FN_REMAIN_MILEAGE_OIL, FN_REMAIN_MILEAGE_SUM,
            FN_REMAIN_OIL, FN_REMAIN_OIL_L,
            FN_FUEL_CHARGE, FN_MCU_FUEL_PERCENT, FN_CURRENT_GEAR, FN_N_DISPLAY_GEAR,
            FN_DISP_TOTDST, FN_SINCE_START_ODO_ELEC, FN_TRIP_A_ODO_ELEC,
            FN_SINCE_START_OIL, FN_TRIP_A_OIL, FN_AVG_TRIP_OIL, FN_AVG_TRIP_ELEC,
            0xA1FF, 0xA200, 0xA427, 0xA293,
            0xA20B, 0xA20C, 0xA20D, 0xA20F, 0xA210, 0xA211,
            FN_OUT_TEMP, FN_HVAC_MAIN_TEMP, FN_HVAC_PASSENGER,
            FN_HVAC_POWER, FN_HVAC_AC, FN_HVAC_AUTO, FN_HVAC_BLOW, FN_HVAC_LOOP, FN_HVAC_DEMIST, FN_HVAC_AIR,
            0xA050, 0xA051, 0xA055, 0xA05B, 0xA05C, 0xA05D, 0xA05E, 0xA058, 0xA059,
            0xA060, 0xA061, 0xA062, 0xA066, 0xA068, 0xA069, 0xA06A,
            FN_STEER_HEAT, FN_SEAT_HEAT, FN_LIVE_ACOUSTICS,
            0xA1C2, 0xA1C3, 0xA1C7, 0xA225, 0xA228, 0xA229, 0xA230, 0xA231,
            FN_ENGINE_COOLANT, FN_BMS4_TEMP_MAX, FN_SYSTEM_POWER,
            FN_ENGINE_SPEED, FN_INSTANT_POWER,
            FN_FMCU_TEMP, FN_RMCU_TEMP, FN_FMCU_MOT_TEMP, FN_RMCU_MOT_TEMP,
            FN_CHARGE_POWER, FN_CHARGE_STATUS, FN_AC_CHARGER_CONN, FN_DC_CHARGER_CONN,
            FN_AC_VOLTAGE, FN_CHARGE_CURRENT_SLOW,
            FN_CHARGE_SOC_LIMIT, FN_CHARGE_LOCK, FN_CHARGE_AUTOUNLOCK,
            FN_CHARGE_STOP_REQ, FN_CHARGING_STOP_REQUEST,
            FN_BMS_PREHEAT, FN_BMS_PREHEAT_WORK,
            FN_TPMS_FL_P, FN_TPMS_FR_P, FN_TPMS_RL_P, FN_TPMS_RR_P,
            FN_TPMS_FL_T, FN_TPMS_FR_T, FN_TPMS_RL_T, FN_TPMS_RR_T,
        )
    }
}
