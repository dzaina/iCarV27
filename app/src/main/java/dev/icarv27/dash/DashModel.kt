package dev.icarv27.dash

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

enum class AppScreen(val label: String, val icon: Int) {
    Status("Состояние", R.drawable.ic_nav_state),
    Climate("Климат", R.drawable.ic_w_temp),
    Charge("Зарядка", R.drawable.ic_w_charge),
    Trips("Поездки", R.drawable.ic_nav_trips),
    Service("Сервис", R.drawable.ic_nav_service),
    Home("Дом", R.drawable.ic_w_home),
    Settings("Настройки", R.drawable.ic_nav_settings),
}

enum class CabinMode(val label: String) {
    Drive("Езда"),
    Charge("Зарядка"),
    Ready("Готовность"),
}

enum class Powertrain(val label: String, val detail: String) {
    Hybrid("Гибрид", "ДВС крутит генератор, колёса на электромоторах"),
    Electric("Электро", "Генератор заглушен, едем от батареи"),
    Fuel("Бензин", "ДВС держит заряд, тяга всё равно электрическая"),
}

data class PowerSample(
    val generationKw: Float? = null,
    val regenKw: Float? = null,
    val consumptionKw: Float? = null,
    /** Производная SOC, кВт. На графике баланса больше не рисуется. */
    val batteryKw: Float? = null,
    /** FUNCTION_SOC на этом кадре, %. Линия баланса. */
    val soc: Float? = null,
    /** Мощность с кабеля, кВт. Только когда кабель подключён и есть напряжение с током. */
    val chargeInKw: Float? = null,
    val tMillis: Long = 0L,
)

/**
 * Телеметрия первой версии. Null = сигнала ещё нет: карточка остаётся, цифра «—».
 */
data class DashState(
    val mode: CabinMode? = null,
    val batterySoc: Float? = null,
    val batteryKwh: Float? = null,
    val batteryRangeKm: Int? = null,
    val fuelLiters: Float? = null,
    val fuelPercent: Float? = null,
    val fuelRangeKm: Int? = null,
    val totalRangeKm: Int? = null,
    val chargeKw: Float? = null,
    /** Ток зарядки (AC slow / OBC), А. */
    val chargeCurrentA: Float? = null,
    /** Напряжение AC на входе OBC, В. */
    val chargeVoltageV: Float? = null,
    val chargeLimitPercent: Int? = null,
    val chargeMinutesLeft: Int? = null,
    val batteryTempMin: Float? = null,
    val batteryTempAvg: Float? = null,
    val batteryTempMax: Float? = null,
    val iceTempC: Float? = null,
    val motorFrontTempC: Float? = null,
    val motorRearTempC: Float? = null,
    val generatorTempC: Float? = null,
    val coolantBatteryC: Float? = null,
    val coolantDriveC: Float? = null,
    val coolantIceC: Float? = null,
    val iceRpm: Int? = null,
    val motorFrontRpm: Int? = null,
    val motorRearRpm: Int? = null,
    val generationKw: Float? = null,
    val regenKw: Float? = null,
    val consumptionKw: Float? = null,
    val batteryKw: Float? = null,
    val tripEfficiencyKwhPer100: Float? = null,
    val washerPercent: Float? = null,
    val padWearPercent: Float? = null,
    val oilPressureBar: Float? = null,
    /** ENGINE_OIL_TEMP 0x11600304. В записях сигнала не было. */
    val oilTempC: Float? = null,
    /** ENGINE_OIL_LEVEL 0x11400303, текст enum. В записях сигнала не было. */
    val oilLevelLabel: String? = null,
    /** PERF_VEHICLE_SPEED 0x11600207, км/ч на этой голове. */
    val speedKmh: Float? = null,
    /** EV_CHARGE_STATE 0x11400f41, подпись AOSP EvChargeState. */
    val evChargeLabel: String? = null,
    val evChargeCode: Int? = null,
    val serviceNextKm: Int? = null,
    val serviceLastKm: Int? = null,
    val serviceLastDate: String? = null,
    val history: List<PowerSample> = emptyList(),
    val tpms: TpmsSnapshot = TpmsSnapshot.empty(),
    val online: Boolean = false,
    /** P / R / N / D */
    val gear: String? = null,
    val cabinTempC: Float? = null,
    val outdoorTempC: Float? = null,
    /** FUNCTION_STEER_WHEEL_ANGLE 0xA148, сырой угол. Единицу подтвердим поворотом руля. */
    val steerWheelAngle: Float? = null,
    /** FUNCTION_ENGERY_MODE 0xA1F7, сырой код энергоустановки. */
    val energyModeCode: Int? = null,
    /** FUNCTION_ENERGY_RECOVERY_LEVEL 0xA02B. 0 Ручная, 1 Слабая, 2 Стандарт, 3 Сильная. */
    val recoveryLevel: Int? = null,
    /** FUNCTION_VCU_RGN_LEV_FB 0xA029 — % при ручной рекуперации (0…100). */
    val recoveryManualPercent: Int? = null,
    /** FUNCTION_DRIVESTYLE 0xA504. */
    val driveStyleCode: Int? = null,
    /** charging / connected / idle / unknown */
    val chargeStatus: String? = null,
    val cabinHeatOn: Boolean? = null,
    /** Полный одометр, км */
    val odometerKm: Float? = null,
    /** Пробег после пробуждения, электричество, км. 0xA1FD. */
    val tripKm: Float? = null,
    /** Пробег после пробуждения, бензин, км. 0xA1FE. */
    val tripOilKm: Float? = null,
    /** FUNCTION_TRIP_A_ODOMETER_ELEC 0xA201. Сброс короткого окна его не обнуляет. */
    val tripAKm: Float? = null,
    /** Поездка A, бензин, км. 0xA202. */
    val tripAOilKm: Float? = null,
    /** С зарядки, электричество, км. 0xA1FF. */
    val sinceChargeKm: Float? = null,
    /** С заправки, бензин, км. 0xA200. */
    val sinceRefuelKm: Float? = null,
    /** FUNCTION_FUEL_CAP_STS 0xA427. true — открыт, false — закрыт. */
    val fuelCapOpen: Boolean? = null,
    /** FUNCTION_LGT_ACCE 0xA293. Сырое продольное ускорение. */
    val longAccel: Float? = null,
    /** FUNCTION_VCU_DST_EV 0xA19A. Сырой счётчик, не «км на электротяге». */
    val vcuCounterKm: Float? = null,
    /** FUNCTION_DYNA_ENDURANCE 0xA044, км. */
    val dynaRangeKm: Int? = null,
    /** FUNCTION_EBS_SOC 0xA186, заряд АКБ 12 В, %. */
    val ebsSocPercent: Float? = null,
    /** FUNCTION_EBS_U_BATT 0xA470, напряжение АКБ 12 В. */
    val ebsVoltage: Float? = null,
    /** FUNCTION_HVAC_PASSENGER_TEMP 0xA1C6, установка, не датчик. */
    val passengerTempC: Float? = null,
    /** FUNCTION_ACC_PEDAL_POSITION 0xA11E. */
    val accelPedal: Float? = null,
    /** FUNCTION_TOTAL_POWER_DISPLAY 0xA12C. Единица не подписана. */
    val totalPowerDisplay: Float? = null,
    /** FUNCTION_AVERAGE_SPEED_SINCE_START 0xA19C. По величине км/ч. */
    val avgSpeedSinceStart: Float? = null,
    val driveElecPercent: Float? = null,
    val airElecPercent: Float? = null,
    val otherElecPercent: Float? = null,
    val driveOilPercent: Float? = null,
    val airOilPercent: Float? = null,
    val otherOilPercent: Float? = null,
    /** 0 — выкл, больше нуля — включено. null — сигнала нет. */
    val driverSeatHeat: Int? = null,
    val passengerSeatHeat: Int? = null,
    val rearLeftSeatHeat: Int? = null,
    val rearRightSeatHeat: Int? = null,
    val frontDemist: Int? = null,
    val hvacAirMode: Int? = null,
    val hvacBlowLevel: Int? = null,
    /** Сырые коды климата. Словарь значений снимем на голове, пока не подписан. */
    val hvacPower: Int? = null,
    val hvacAc: Int? = null,
    val hvacAuto: Int? = null,
    val hvacEco: Int? = null,
    val hvacSync: Int? = null,
    val hvacLoop: Int? = null,
    val hvacPtc: Int? = null,
    val hvacStrongVent: Int? = null,
    val hvacAutoDefrost: Int? = null,
    val mirrorHeat: Int? = null,
    val steerHeat: Int? = null,
    /** FUNCTION_LIVE_ACOUSTICS 0xA250. 1 — звук для пешеходов включён, 0 — выключен. */
    val pedestrianSound: Int? = null,
    val driverSeatVent: Int? = null,
    val passengerSeatVent: Int? = null,
    val rearLeftSeatVent: Int? = null,
    val rearRightSeatVent: Int? = null,
    val cabinSense: Int? = null,
    /** FUNCTION_AC_CHARGER_CONNECT_STATUS 0xA079. true = 1, false = 0. */
    val acChargerConnected: Boolean? = null,
    /** FUNCTION_DC_CHARGER_CONNECT_STATUS 0xA073. */
    val dcChargerConnected: Boolean? = null,
    /** FUNCTION_REMAIN_TIME 0xA074. В поездке был 0. Единица в имени — время, показываем как минуты. */
    val remainChargeMin: Int? = null,
    /** FUNCTION_CHARGE_ELECTRIC_LOCK_STATUS 0xA041. 1 — закрыт, 0 — открыт. */
    val chargePortLock: Int? = null,
    /** FUNCTION_CHARGE_AUTOUNLOCK_SETTING 0xA042. 1 — открыть порт после зарядки, 2 — не открывать. */
    val chargeAutoUnlock: Int? = null,
    /** FUNCTION_CHARGE_CURRENT_SET_STATUS 0xA043. Живая карта 18.11: 0→8 А, 1→10 А, 2→16 А, 3→32 А. */
    val chargeCurrentLimitCode: Int? = null,
    /** FUNCTION_BOOK_CHARGE_SET_STATUS 0xA046. */
    val bookChargeStatus: Int? = null,
    val bookStartHour: Int? = null,
    val bookStartMinute: Int? = null,
    val bookStopHour: Int? = null,
    val bookStopMinute: Int? = null,
    /** FUNCTION_CHARGE_STATUS 0xA078, сырой код без расшифровки. */
    val chargeStatusCode: Int? = null,
    /**
     * Ручной прогрев батареи в UI-полярности: 1 — вкл, 0 — выкл.
     * На шине (0xA07E / BMS3_CHARGEPREHEATINGSTS) наоборот: 0 вкл, 1 выкл.
     */
    val chargePreheatCode: Int? = null,
    /** INFO_MAKE / INFO_MODEL с VHAL */
    val vehicleMake: String? = null,
    val vehicleModel: String? = null,
    /** Режим движения (FUNCTION_DRIVE_MODE / VCU). null — сигнала ещё нет. */
    val driveMode: DriveMode? = null,
    /** Сырой код 0xA028 / 0xA02A для отладки маппинга. */
    val driveModeCode: Int? = null,
    /**
     * true = AAOS отдаёт демо‑VHAL (Toy Vehicle), без Chery vendor‑свойств.
     * В этом режиме цифры энергии/пробега показывать нельзя.
     */
    val sandboxVhal: Boolean = false,
    val vehicleLinkNote: String? = null,
) {
    companion object {
        const val PackKwhFallback = 34.2f
        /** Заводской бак iCAR V27, литры. */
        const val FuelTankLiters = 60f
        fun empty(): DashState = DashState()
    }
}

enum class NetLink { Wifi, Cellular, None }

/**
 * Итоги текущей поездки. На воспроизведении якорь — первый кадр файла
 * или кадр, где счётчик «после сброса» уменьшился. Между сессиями не копится.
 */
internal data class TripLedger(
    val distanceKm: Float? = null,
    val batteryUsedKwh: Float? = null,
    val batteryCharging: Boolean = false,
    val fuelUsedL: Float? = null,
    val fuelRefilled: Boolean = false,
    val electricKm: Float? = null,
    /** Километры этого же отрезка с оборотами ДВС выше 500. */
    val iceKm: Float? = null,
    val kwhPer100: Float? = null,
    val litersPer100: Float? = null,
    val observedKm: Float? = null,
    val fromReplay: Boolean = false,
    val socStart: Float? = null,
    val fuelPctStart: Float? = null,
    /** Км/ч за время в движении. */
    val avgKmh: Float? = null,
    /** Время в движении, мс. null — поездка ещё не началась. */
    val driveMs: Long? = null,
)

/** Подтверждение скачивания карточек цвета, когда Wi‑Fi нет. */
data class CardPrompt(val index: Int, val title: String, val sizeLabel: String)

/** Сохранённый замер пробега. Живёт в настройках, не сбрасывается парковкой. */
internal data class MeasureRecord(
    val id: Long,
    val name: String,
    val startedAt: Long,
    val endedAt: Long,
    val km: Float,
    val batteryKwh: Float?,
    val fuelL: Float?,
    val charging: Boolean,
    val refueled: Boolean,
    val detail: TripSnap? = null,
)

class DashViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val recorder = TelemetryRecorder(application)
    private val gps = GpsTrace(application, recorder)
    private val traffic = TrafficMeter(application)
    private var capture: VehicleCapture? = null
    private var adapterBridge: LandmarkAdapterBridge? = null
    /** AdapterApi (Chery) имеет приоритет над Toy Vehicle / sandbox VHAL. */
    private var adapterOnline: Boolean = false
    private var sizeJob: Job? = null
    private var wifiJob: Job? = null
    private var haJob: Job? = null

    var state by mutableStateOf(DashState.empty())
        private set
    var screen by mutableStateOf(AppScreen.Status)
    var powertrain by mutableStateOf<Powertrain?>(null)
    var chartMinutes by mutableIntStateOf(10)
    /** Принято с кабеля в текущем подключении. Считается из прироста SOC, не из датчика кВт·ч. */
    var chargeAddedKwh by mutableStateOf<Float?>(null)
        private set
    var chargeAddedKm by mutableStateOf<Int?>(null)
        private set
    var chargeDayOffset by mutableIntStateOf(0)
    val chargeDayKwh: Float
        get() = chargeKwhOn(java.time.LocalDate.now().plusDays(chargeDayOffset.toLong()))
    var bodyIndex by mutableIntStateOf(prefs.getInt(KEY_BODY_INDEX, 0).coerceIn(0, BodyColor.entries.lastIndex))
        private set
    var interiorIndex by mutableIntStateOf(prefs.getInt(KEY_INTERIOR_INDEX, 0))
    var plate by mutableStateOf(prefs.getString(KEY_PLATE, "") ?: "")

    var cardNote by mutableStateOf("")
        private set
    var cardStamp by mutableIntStateOf(0)
        private set
    var cardPrompt by mutableStateOf<CardPrompt?>(null)
        private set
    private var cardJob: Job? = null

    fun selectBodyColor(index: Int) {
        val next = index.coerceIn(0, BodyColor.entries.lastIndex)
        val color = BodyColor.fromIndex(next)
        cardPrompt = null
        cardJob?.cancel()
        val have = CardPacks.sceneCount(getApplication(), color)
        if (have > 0) {
            commitBody(next)
            cardNote = missingModesNote(have)
            return
        }
        // В сборке все цвета уже в assets; если файла нет — пробуем сервер.
        cardJob = viewModelScope.launch {
            if (netLink == NetLink.None) {
                commitBody(next)
                cardNote = "Нет картинок «${color.title}»"
                return@launch
            }
            val bytes = withContext(Dispatchers.IO) {
                CardPacks.remoteBytes(updateBaseUrl, color) { rx -> noteTraffic(rx = rx) }
            }
            if (bytes == null) {
                commitBody(next)
                cardNote = "Набора «${color.title}» нет"
                return@launch
            }
            if (netLink == NetLink.Wifi) {
                commitBody(next)
                fetchCardPack(next, color, bytes)
            } else {
                cardNote = ""
                cardPrompt = CardPrompt(next, color.title, bytesLabel(bytes))
            }
        }
    }

    fun confirmCardDownload() {
        val prompt = cardPrompt ?: return
        cardPrompt = null
        val color = BodyColor.fromIndex(prompt.index)
        cardJob?.cancel()
        cardJob = viewModelScope.launch { fetchCardPack(prompt.index, color, 0L) }
    }

    fun dismissCardDownload() {
        cardPrompt = null
        cardNote = "Цвет не сменился"
    }

    fun deleteUnusedCardPacks() {
        val removed = CardPacks.deleteUnused(getApplication(), bodyColor)
        cardStamp++
        cardNote = if (removed == 0) {
            "Неиспользуемых наборов нет"
        } else {
            "Скрыто наборов: $removed · выбранный цвет оставлен"
        }
    }

    fun restoreHiddenCardPacks() {
        CardPacks.restoreHidden(getApplication())
        viewModelScope.launch(Dispatchers.IO) {
            CardPacks.materializeBundled(getApplication())
        }
        cardStamp++
        cardNote = "Все цвета снова в списке"
    }

    val visibleBodyColors: List<BodyColor>
        get() {
            cardStamp
            return CardPacks.visibleColors(getApplication())
        }

    private suspend fun fetchCardPack(index: Int, color: BodyColor, bytes: Long) {
        cardNote = if (bytes > 0L) {
            "Качаю «${color.title}» · ${bytesLabel(bytes)}"
        } else {
            "Качаю «${color.title}»…"
        }
        val ok = withContext(Dispatchers.IO) {
            CardPacks.download(getApplication(), updateBaseUrl, color) { rx -> noteTraffic(rx = rx) }
        }
        val got = CardPacks.sceneCount(getApplication(), color)
        if (ok && got > 0) {
            commitBody(index)
            cardStamp++
            cardNote = missingModesNote(got)
        } else {
            cardNote = "Не удалось скачать «${color.title}»"
        }
    }

    private fun missingModesNote(got: Int): String =
        if (got < DriveMode.entries.size) {
            "Скачано $got из ${DriveMode.entries.size}. Остальные режимы пока без карточки"
        } else {
            ""
        }

    private fun commitBody(index: Int) {
        bodyIndex = index
        prefs.edit().putInt(KEY_BODY_INDEX, index).apply()
    }

    fun selectInterior(index: Int) {
        interiorIndex = index
        prefs.edit().putInt(KEY_INTERIOR_INDEX, index).apply()
    }

    fun updatePlate(value: String) {
        plate = value.take(14)
        prefs.edit().putString(KEY_PLATE, plate).apply()
    }

    val bodyColor: BodyColor
        get() = BodyColor.fromIndex(bodyIndex)

    val driveModeOrDefault: DriveMode
        get() = state.driveMode ?: DriveMode.Comfort
    private var haVin: String? = VehicleIdentity.vin()
    private var haSettings = HaSettingsStore.load(getApplication(), prefs, haVin)
    var smartHome by mutableStateOf(haSettings.smartHome)
        private set
    var haUrl by mutableStateOf(haSettings.url)
    var haToken by mutableStateOf(haSettings.token)
    var pollSeconds by mutableIntStateOf(haSettings.pollSeconds)
    var haNote by mutableStateOf("Сервер ещё не опрашивали")
    var settingsSection by mutableStateOf("Подключения")
    var currentSsid by mutableStateOf("")
    /** Доверенная Wi‑Fi: на ней открывается канал Home Assistant. */
    var homeSsid by mutableStateOf(haSettings.trustedSsid)
    var haPublish by mutableStateOf(haSettings.publish)
    var wifiEnabled by mutableStateOf(false)
        private set
    var wifiNote by mutableStateOf("")
        private set
    var wifiNetworks by mutableStateOf<List<WifiNetworkInfo>>(emptyList())
        private set
    var allowedWifiSsids by mutableStateOf(loadAllowedSsids(prefs))
        private set
    var cabinHeatRequested by mutableStateOf(false)
    var trafficLabel by mutableStateOf(traffic.detailLabel())
        private set
    var netLink by mutableStateOf(NetLink.None)
        private set
    var clockLabel by mutableStateOf(currentClock())
        private set

    /** Замер пробега от кнопки «Замерить пробег». Якорь пишется на диск и живёт, пока кнопку не нажмут снова. */
    var measureActive by mutableStateOf(false)
        private set
    private var measureStartOdo: Float? = null
    private var measureStartFuelL: Float? = null
    private var measureStartSoc: Float? = null
    private var measureStartedAt: Long = 0L
    var measureKm by mutableStateOf<Float?>(null)
        private set
    var measureEvKm by mutableStateOf(0f)
        private set
    var measureIceKm by mutableStateOf(0f)
        private set
    private var measureSplitOdo: Float? = null
    var measureBatteryKwh by mutableStateOf<Float?>(null)
        private set
    var measureCharging by mutableStateOf(false)
        private set
    var measureFuelL by mutableStateOf<Float?>(null)
        private set
    var measureRefueled by mutableStateOf(false)
        private set
    /** Последние живые процент батареи и бензина замера. Не стираются, когда голова замолкает. */
    var measureSocNow by mutableStateOf<Float?>(null)
        private set
    var measureFuelPctNow by mutableStateOf<Float?>(null)
        private set
    var measureNote by mutableStateOf("")
        private set
    internal var savedMeasures by mutableStateOf<List<MeasureRecord>>(emptyList())
        private set
    internal var measureSaveDraft by mutableStateOf<MeasureRecord?>(null)
        private set
    internal var tripSnap by mutableStateOf(TripSnap())
        private set
    var tripResetNote by mutableStateOf("")
        private set
    var tripResetBusy by mutableStateOf(false)
        private set
    private val tally = TripTally()
    private var lastMeasurePersistMs = 0L

    /** Расход батареи и бензина от якоря поездки. Считается здесь, парсер не меняется. */
    internal var tripLedger by mutableStateOf(TripLedger())
        private set
    private var ledgerKey: String? = null
    private var anchorSoc: Float? = null
    private var anchorFuelL: Float? = null
    private var anchorFuelPct: Float? = null
    private var anchorTripKm: Float? = null
    private var electricKm: Float? = null
    private var sessionIceKm: Float? = null
    private var sessionMoveMs = 0L
    private var sessionMoveTick = 0L
    private var sessionMoveOdo: Float? = null
    private var measureMoveMs = 0L
    private var measureMoveTick = 0L
    private var measureMoveOdo: Float? = null
    private var sawEngineRpm: Boolean = false
    private var lastTripForElectric: Float? = null

    /** До 6 entity_id для карточек на вкладке Дом. */
    var homeCardIds by mutableStateOf(haSettings.cards)
        private set
    var haCatalog by mutableStateOf<List<HaEntity>>(emptyList())
        private set
    var homeCardStates by mutableStateOf<Map<String, HaEntity>>(emptyMap())
        private set
    var haCatalogNote by mutableStateOf("Список сущностей ещё не загружали")
    var haCatalogBusy by mutableStateOf(false)
        private set
    var homeActionNote by mutableStateOf("")
    var homeActionBusyId by mutableStateOf<String?>(null)
        private set

    val homeCards: List<HaEntity>
        get() = homeCardIds.map { id ->
            homeCardStates[id]
                ?: haCatalog.firstOrNull { it.entityId == id }
                ?: HaEntity(entityId = id, name = id.substringAfter('.'), state = "unknown")
        }

    /** Уличный прожектор HA (`switch.light`, на дашборде «Улица»). */
    val parkingLight: HaEntity
        get() = homeCardStates[PARKING_LIGHT_ID]
            ?: haCatalog.firstOrNull { it.entityId == PARKING_LIGHT_ID }
            ?: HaEntity(entityId = PARKING_LIGHT_ID, name = "Свет на парковке", state = "unknown")

    var updateBaseUrl by mutableStateOf(
        prefs.getString(KEY_UPDATE_URL, DEFAULT_SERVER) ?: DEFAULT_SERVER,
    )
        private set
    var updateStatus by mutableStateOf(
        if ((prefs.getString(KEY_UPDATE_URL, DEFAULT_SERVER) ?: DEFAULT_SERVER).isBlank()) {
            "Сервер обновлений ещё не задан"
        } else {
            "Сервер: ${prefs.getString(KEY_UPDATE_URL, DEFAULT_SERVER)}"
        },
    )
        private set
    var updateBusy by mutableStateOf(false)
        private set

    var recording by mutableStateOf(false)
        private set
    var recordingSizeLabel by mutableStateOf("0 Б")
        private set
    var recordingLines by mutableLongStateOf(0L)
        private set
    var recordingFileName by mutableStateOf("")
        private set
    private var recStartedMs = 0L
    private var recOdo0: Float? = null
    private var recTrip0: Float? = null
    private var recSoc0: Float? = null
    private var recFuel0: Float? = null
    var telemetryStatus by mutableStateOf("Запись ещё не запускали")
        private set
    var telemetryBusy by mutableStateOf(false)
        private set
    var telemetryUploadingName by mutableStateOf("")
        private set
    var telemetryFiles by mutableStateOf<List<TelemetrySessionFile>>(emptyList())
        private set
    var telemetryTotalLabel by mutableStateOf("0 Б")
        private set

    /** Проигрывание jsonl. Само на голове не стартует и в рекордер не пишет. */
    var replayFileName by mutableStateOf("")
        private set
    var replayStatus by mutableStateOf("Файл не выбран")
        private set
    var replayPosition by mutableStateOf("")
        private set
    var replayPlaying by mutableStateOf(false)
        private set
    var replayPaused by mutableStateOf(false)
        private set
    var replayActive by mutableStateOf(false)
        private set
    var replayBusy by mutableStateOf(false)
        private set
    var replaySpeed by mutableStateOf(1f)
        private set
    private var loadedReplay: ParsedReplay? = null
    private var replayJob: Job? = null
    private var speedAnchor = false
    private var pickReplayFile: (() -> Unit)? = null
    private val liveVhal = VhalOverlay()
    private var lastLandmark = DashState.empty()
    private var stagedDash = DashState.empty()
    private val socWindow = ArrayDeque<Pair<Long, Float>>()

    /** Сейчас в доверенной сети (раньше «дома»). */
    val atHome: Boolean
        get() = homeSsid.isNotBlank() && currentSsid.isNotBlank() && currentSsid == homeSsid
    val haOpen: Boolean
        get() = smartHome && atHome && haPublish
    /** Планы с телефона для текущего VIN (файлы вне APK). */
    internal var plannedRoutes by mutableStateOf<List<StoredPlan>>(emptyList())
        private set
    /** Последний принятый план — для совместимости с GET /v1/route. */
    internal val plannedRoute: PlannedRoute?
        get() = plannedRoutes.firstOrNull()?.route
    var phoneLinkUrl by mutableStateOf("")
        private set
    var phoneLinkNote by mutableStateOf("Ждёт Wi‑Fi")
        private set
    private var phoneLink: PhoneLink? = null
    private var plansVin: String? = VehicleIdentity.vin()

    /** Подложка карты поездки. На машине только Wi‑Fi, чтобы не жечь мобильный трафик. */
    val mapBasemap: Boolean
        get() {
            val app = getApplication<Application>()
            if (WifiInventory.onWifi(app)) return true
            if (!TripPreview.enabled) return false
            val cm = app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
                as? android.net.ConnectivityManager ?: return false
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

    /** Сети, где можно ходить на сервер обновлений/телеметрии (экономия мобильного трафика). */
    val canUseServerTraffic: Boolean
        get() {
            if (!WifiInventory.onWifi(getApplication())) return false
            if (allowedWifiSsids.isEmpty()) return currentSsid.isNotBlank() || WifiInventory.onWifi(getApplication())
            return currentSsid.isNotBlank() && currentSsid in allowedWifiSsids
        }

    init {
        refreshFileList()
        reloadPlannedRoutes()
        refreshWifi()
        refreshPhoneLink()
        viewModelScope.launch(Dispatchers.IO) {
            CardPacks.materializeBundled(getApplication())
            withContext(Dispatchers.Main) { cardStamp++ }
        }
        wifiJob = viewModelScope.launch {
            while (isActive) {
                refreshWifi()
                refreshPhoneLink()
                syncHaVin()
                syncPlansVin()
                clockLabel = currentClock()
                delay(1_000)
            }
        }
        haJob = viewModelScope.launch {
            while (isActive) {
                if (smartHome) {
                    maybePublishHa()
                    refreshHomeCardStates()
                }
                delay((pollSeconds.coerceIn(5, 120) * 1000L))
            }
        }
        gps.onFix = { lat, lon ->
            if (measureActive) {
                tally.onGps(lat, lon)
                publishTripSnap()
            }
        }
        restoreMeasure()
        savedMeasures = loadMeasures().take(MAX_MEASURES)
        startVehicleCapture()
        startLandmarkAdapter()
        // Старый флаг auto_record сам включал JSONL при каждом запуске.
        // Запись начинается только с кнопки и не возобновляется после перезапуска.
        prefs.edit().remove(KEY_AUTO_RECORD).apply()
        if (!CardPacks.ready(getApplication(), bodyColor)) {
            cardNote = "Готовлю картинки «${bodyColor.title}»…"
        }
        if (!smartHome && screen == AppScreen.Home) screen = AppScreen.Status
        if (!smartHome && settingsSection == "Home Assistant") settingsSection = "Подключения"
    }

    private val powerTrace = ArrayDeque<PowerSample>()

    /**
     * Баланс батареи, кВт, по окну ~20 с, не по одному тику.
     * dE = dSOC/100 * 34.2 кВт·ч, P = dE / dt.
     * Рост SOC — плюс. Один шаг 0,1% туда-сюда — шум, линия не рисуется.
     */
    private fun updateBalance(soc: Float?, t: Long): Float? {
        if (soc == null || t <= 0L) return null
        val last = socWindow.lastOrNull()
        if (last == null || t > last.first && (t - last.first >= 400L || abs(soc - last.second) >= 0.05f)) {
            socWindow.addLast(t to soc)
        }
        while (socWindow.size > 2 && t - socWindow.first().first > 22_000L) {
            socWindow.removeFirst()
        }
        val first = socWindow.firstOrNull() ?: return null
        val span = t - first.first
        if (span < 12_000L) return null
        val ds = soc - first.second
        // Меньше двух квантов 0,1% за окно — не отличить от шума записи.
        if (abs(ds) < 0.2f) return null
        val kw = (ds / 100f) * DashState.PackKwhFallback * 3600f / (span / 1000f)
        return if (abs(kw) > 80f) null else kw
    }

    private fun clearTrace() {
        powerTrace.clear()
        socWindow.clear()
        stagedDash = DashState.empty()
        clearLedger()
    }

    private fun clearLedger() {
        ledgerKey = null
        anchorSoc = null
        anchorFuelL = null
        anchorFuelPct = null
        anchorTripKm = null
        electricKm = null
        sawEngineRpm = false
        lastTripForElectric = null
        tripLedger = TripLedger()
        clearIceFuel()
    }

    /**
     * Мгновенного расхода бензина в записях нет (нет FUEL_RATE, 0xA205 в jsonl не приходил).
     * л/100 км = падение литров / км одометра × 100, только пока обороты > 500.
     * Окно — последние ~5 км на ДВС. Между файлами воспроизведения сбрасывается.
     */
    private data class IceFuelStep(val km: Float, val liters: Float)

    private val iceFuelSteps = ArrayDeque<IceFuelStep>()
    private var iceFuelKey: String? = null
    private var iceAnchorOdo: Float? = null
    private var iceAnchorFuel: Float? = null
    internal var iceFuelPer100 by mutableStateOf<Float?>(null)
        private set

    private fun clearIceFuel() {
        iceFuelSteps.clear()
        iceFuelKey = null
        iceAnchorOdo = null
        iceAnchorFuel = null
        iceFuelPer100 = null
    }

    private fun noteIceFuel(dash: DashState) {
        val key = ledgerSessionKey()
        if (iceFuelKey != key) {
            iceFuelSteps.clear()
            iceAnchorOdo = null
            iceAnchorFuel = null
            iceFuelKey = key
            iceFuelPer100 = null
        }
        val rpm = dash.iceRpm
        val iceOn = rpm != null && rpm > 500
        val odo = dash.odometerKm
        val fuel = dash.fuelLiters
        if (!iceOn || odo == null || fuel == null) {
            // Простой и выключенный ДВС в окно не входят. ОЖ вместо оборотов не используем.
            iceAnchorOdo = null
            iceAnchorFuel = null
            if (iceFuelPer100 != null) iceFuelPer100 = null
            return
        }
        val anchorOdo = iceAnchorOdo
        val anchorFuel = iceAnchorFuel
        if (anchorOdo == null || anchorFuel == null) {
            iceAnchorOdo = odo
            iceAnchorFuel = fuel
            return
        }
        if (fuel > anchorFuel + 0.4f) {
            iceFuelSteps.clear()
            iceAnchorOdo = odo
            iceAnchorFuel = fuel
            iceFuelPer100 = null
            return
        }
        val dKm = odo - anchorOdo
        if (dKm >= 0.02f && dKm <= 5f) {
            val drop = (anchorFuel - fuel).coerceAtLeast(0f)
            iceFuelSteps.addLast(IceFuelStep(dKm, drop))
            var sumKm = iceFuelSteps.sumOf { it.km.toDouble() }.toFloat()
            while (iceFuelSteps.size > 1 && sumKm > 5f) {
                sumKm -= iceFuelSteps.removeFirst().km
            }
            iceAnchorOdo = odo
            iceAnchorFuel = fuel
        } else if (dKm > 5f) {
            iceAnchorOdo = odo
            iceAnchorFuel = fuel
        }
        val km = iceFuelSteps.sumOf { it.km.toDouble() }.toFloat()
        val liters = iceFuelSteps.sumOf { it.liters.toDouble() }.toFloat()
        val ready = liters >= 0.5f || km >= 1f
        val rate = if (ready && km >= 0.2f) liters / km * 100f else null
        val sane = rate?.takeIf { it in 0f..80f }
        if (iceFuelPer100 != sane) iceFuelPer100 = sane
    }

    private fun ledgerSessionKey(): String =
        if (replayActive) "replay:$replayFileName" else "live"

    /**
     * Якорь ставится на первый живой кадр сессии и заново, если 0xA1FD упал — это сброс поездки.
     * Километры на электро копим только пока в кадре есть обороты и ДВС не крутится.
     */
    private fun noteTripAnchor(dash: DashState) {
        val key = ledgerSessionKey()
        val trip = dash.tripKm
        // Пока идёт замер, падение 0xA1FD (парковка, выключение) замер не обнуляет.
        val reset = !measureActive && anchorTripKm != null && trip != null && trip + 0.05f < anchorTripKm!!
        if (ledgerKey != key || reset) {
            ledgerKey = key
            anchorSoc = dash.batterySoc
            anchorFuelL = dash.fuelLiters
            anchorFuelPct = dash.fuelPercent
            anchorTripKm = trip
            electricKm = null
            sessionIceKm = null
            sawEngineRpm = false
            lastTripForElectric = trip
            sessionMoveMs = 0L
            sessionMoveTick = 0L
            sessionMoveOdo = dash.odometerKm
            return
        }
        if (anchorSoc == null && dash.batterySoc != null) anchorSoc = dash.batterySoc
        if (anchorFuelL == null && dash.fuelLiters != null) anchorFuelL = dash.fuelLiters
        if (anchorFuelPct == null && dash.fuelPercent != null) anchorFuelPct = dash.fuelPercent
        if (anchorTripKm == null && trip != null) anchorTripKm = trip
        val rpm = dash.iceRpm
        if (rpm != null) {
            if (!sawEngineRpm) {
                sawEngineRpm = true
                electricKm = 0f
                sessionIceKm = 0f
            }
            val prev = lastTripForElectric
            if (prev != null && trip != null) {
                val delta = trip - prev
                if (delta > 0.001f && delta < 5f) {
                    if (rpm > 500) sessionIceKm = (sessionIceKm ?: 0f) + delta
                    else electricKm = (electricKm ?: 0f) + delta
                }
            }
        }
        if (trip != null) lastTripForElectric = trip
    }

    private fun refreshMeasureLedger() {
        val km = measureKm
        val batteryUsed = measureBatteryKwh
        val charging = measureCharging
        val fuelUsed = measureFuelL
        val refilled = measureRefueled
        val rateKm = km?.takeIf { it >= 0.2f }
        val moveH = measureMoveMs / 3_600_000f
        val avg = if (km != null && measureMoveMs >= 30_000L) (km / moveH).takeIf { it in 0f..200f } else null
        tripLedger = TripLedger(
            distanceKm = km,
            batteryUsedKwh = batteryUsed,
            batteryCharging = charging,
            fuelUsedL = fuelUsed,
            fuelRefilled = refilled,
            electricKm = measureEvKm,
            iceKm = measureIceKm,
            kwhPer100 = if (rateKm != null && batteryUsed != null && !charging) batteryUsed / rateKm * 100f else null,
            litersPer100 = if (rateKm != null && fuelUsed != null && !refilled) fuelUsed / rateKm * 100f else null,
            observedKm = km,
            fromReplay = false,
            socStart = measureStartSoc,
            fuelPctStart = measureStartFuelL?.let { it / DashState.FuelTankLiters * 100f },
            avgKmh = avg,
            driveMs = measureMoveMs,
        )
    }

    private fun refreshLedger(dash: DashState) {
        if (measureActive) {
            refreshMeasureLedger()
            return
        }
        val soc = dash.batterySoc
        val fuel = dash.fuelLiters
        val trip = dash.tripKm
        val batteryUsed: Float?
        val charging: Boolean
        if (soc == null || anchorSoc == null) {
            batteryUsed = null
            charging = false
        } else {
            val delta = (anchorSoc!! - soc) / 100f * DashState.PackKwhFallback
            if (delta < -0.05f) {
                batteryUsed = 0f
                charging = true
            } else {
                batteryUsed = delta.coerceAtLeast(0f)
                charging = false
            }
        }
        val fuelUsed: Float?
        val refilled: Boolean
        if (fuel == null || anchorFuelL == null) {
            fuelUsed = null
            refilled = false
        } else {
            val delta = anchorFuelL!! - fuel
            if (delta < -0.05f) {
                fuelUsed = 0f
                refilled = true
            } else {
                fuelUsed = delta.coerceAtLeast(0f)
                refilled = false
            }
        }
        val observed = if (trip != null && anchorTripKm != null) {
            (trip - anchorTripKm!!).coerceAtLeast(0f)
        } else {
            null
        }
        val rateKm = observed?.takeIf { it >= 0.2f }
        val sessionH = sessionMoveMs / 3_600_000f
        val sessionAvg = if (observed != null && sessionMoveMs >= 30_000L) {
            (observed / sessionH).takeIf { it in 0f..200f }
        } else {
            null
        }
        tripLedger = TripLedger(
            distanceKm = trip,
            batteryUsedKwh = batteryUsed,
            batteryCharging = charging,
            fuelUsedL = fuelUsed,
            fuelRefilled = refilled,
            electricKm = if (sawEngineRpm) electricKm ?: 0f else null,
            iceKm = if (sawEngineRpm) sessionIceKm ?: 0f else null,
            kwhPer100 = if (rateKm != null && batteryUsed != null && !charging) {
                batteryUsed / rateKm * 100f
            } else {
                null
            },
            litersPer100 = if (rateKm != null && fuelUsed != null && !refilled) {
                fuelUsed / rateKm * 100f
            } else {
                null
            },
            observedKm = observed,
            fromReplay = replayActive,
            socStart = anchorSoc,
            fuelPctStart = anchorFuelPct,
            avgKmh = sessionAvg,
            driveMs = if (anchorTripKm != null) sessionMoveMs else null,
        )
    }

    private fun stageSample(dash: DashState, t: Long) {
        val battery = updateBalance(dash.batterySoc, t)
        val full = dash.copy(batteryKw = battery, cabinHeatOn = cabinHeatRequested)
        val sample = PowerSample(
            generationKw = full.generationKw,
            regenKw = full.regenKw,
            consumptionKw = full.consumptionKw,
            batteryKw = battery,
            soc = full.batterySoc,
            chargeInKw = full.chargeKw,
            tMillis = t,
        )
        val last = powerTrace.lastOrNull()
        val keep = sample.soc != null || sample.generationKw != null ||
            sample.regenKw != null || sample.consumptionKw != null ||
            sample.batteryKw != null || sample.chargeInKw != null
        val changed = last == null ||
            last.generationKw != sample.generationKw ||
            last.regenKw != sample.regenKw ||
            last.consumptionKw != sample.consumptionKw ||
            last.batteryKw != sample.batteryKw ||
            last.soc != sample.soc ||
            last.chargeInKw != sample.chargeInKw ||
            t - last.tMillis >= 500L
        if (keep && changed) {
            powerTrace.addLast(sample)
            while (powerTrace.size > 6000) powerTrace.removeFirst()
        }
        stagedDash = full
        noteTripAnchor(full)
        noteIceFuel(full)
        noteCharge(full)
    }

    private var plugOpen = false
    private var plugSoc: Float? = null
    private var plugRange: Int? = null

    private fun noteCharge(dash: DashState) {
        val plugged = dash.acChargerConnected == true || dash.dcChargerConnected == true
        if (plugged) {
            if (!plugOpen) {
                plugOpen = true
                plugSoc = dash.batterySoc
                plugRange = dash.batteryRangeKm
            }
            val start = plugSoc
            val soc = dash.batterySoc
            chargeAddedKwh = if (start != null && soc != null) {
                ((soc - start) / 100f * DashState.PackKwhFallback).coerceAtLeast(0f)
            } else {
                null
            }
            val range0 = plugRange
            val range = dash.batteryRangeKm
            chargeAddedKm = if (range0 != null && range != null) (range - range0).coerceAtLeast(0) else null
        } else if (plugOpen) {
            val gained = chargeAddedKwh
            if (gained != null && gained >= 0.05f) appendChargeDay(java.time.LocalDate.now(), gained)
            plugOpen = false
            plugSoc = null
            plugRange = null
            chargeAddedKwh = null
            chargeAddedKm = null
        }
    }

    private fun appendChargeDay(day: java.time.LocalDate, kwh: Float) {
        val key = day.toString()
        val lines = prefs.getString(KEY_CHARGE_DAYS, "").orEmpty().lineSequence().filter { it.isNotBlank() }.toMutableList()
        val idx = lines.indexOfFirst { it.substringBefore(',') == key }
        val prev = if (idx >= 0) lines[idx].substringAfter(',').toFloatOrNull() ?: 0f else 0f
        val row = "$key,${"%.2f".format(java.util.Locale.US, prev + kwh)}"
        if (idx >= 0) lines[idx] = row else lines.add(row)
        prefs.edit().putString(KEY_CHARGE_DAYS, lines.takeLast(400).joinToString("\n")).apply()
    }

    private fun chargeKwhOn(day: java.time.LocalDate): Float {
        val key = day.toString()
        val stored = prefs.getString(KEY_CHARGE_DAYS, "").orEmpty().lineSequence()
            .firstOrNull { it.substringBefore(',') == key }
            ?.substringAfter(',')
            ?.toFloatOrNull() ?: 0f
        val open = if (day == java.time.LocalDate.now()) chargeAddedKwh ?: 0f else 0f
        return stored + open
    }

    private fun stagedWithHistory(): DashState = stagedDash.copy(history = powerTrace.toList())

    private val climatePending = mutableMapOf<Int, Number>()
    private val tempNudges = mutableMapOf<Int, Boolean>()

    fun climateAwaiting(id: Int): Boolean = climatePending.containsKey(id)

    fun setpointAwaiting(driver: Boolean, plus: Boolean): Boolean {
        val id = if (driver) LandmarkSignals.FN_HVAC_MAIN_TEMP else LandmarkSignals.FN_HVAC_PASSENGER
        return climatePending.containsKey(id) && tempNudges[id] == plus
    }

    private fun publishLive(dash: DashState, t: Long) {
        settleClimatePending(dash)
        stageSample(dash, t)
        val recorded = stagedWithHistory()
        state = withClimatePending(recorded)
        updateMeasureFromState(recorded)
        noteTripMotion(recorded)
        noteMeasureShares(recorded)
        refreshLedger(recorded)
        applyMeasureShares()
        enforcePreferredChargeLimit(recorded)
        if (measureActive) publishTripSnap()
    }

    private fun startVehicleCapture() {
        if (capture != null) return
        capture = VehicleCapture(
            getApplication(),
            recorder,
            onDash = { dash ->
                viewModelScope.launch(Dispatchers.Main) {
                    if (replayActive || adapterOnline) return@launch
                    if (dash.sandboxVhal) {
                        state = liveVhal.apply(dash).copy(history = state.history, cabinHeatOn = cabinHeatRequested)
                        return@launch
                    }
                    lastLandmark = dash
                    publishLive(liveVhal.apply(dash), System.currentTimeMillis())
                }
            },
            onSignal = { id, area, value ->
                viewModelScope.launch(Dispatchers.Main) {
                    if (!liveVhal.update(id, area, value) || replayActive) return@launch
                    val base = if (adapterOnline) {
                        lastLandmark
                    } else {
                        DashState(sandboxVhal = true, online = false, vehicleLinkNote = "VHAL без Landmark")
                    }
                    val merged = liveVhal.apply(base)
                    if (adapterOnline) publishLive(merged, System.currentTimeMillis())
                    else state = merged.copy(history = state.history, cabinHeatOn = cabinHeatRequested)
                }
            },
        ).also { it.start() }
    }

    private fun startLandmarkAdapter() {
        if (adapterBridge != null) return
        adapterBridge = LandmarkAdapterBridge(getApplication(), recorder) { dash ->
            viewModelScope.launch(Dispatchers.Main) {
                if (replayActive) return@launch
                adapterOnline = dash.online
                if (!dash.online) return@launch
                lastLandmark = dash
                publishLive(liveVhal.apply(dash), System.currentTimeMillis())
            }
        }.also { it.start() }
    }

    fun bindReplayPicker(open: () -> Unit) {
        pickReplayFile = open
    }

    fun requestReplayFile() {
        pickReplayFile?.invoke() ?: run { replayStatus = "Выбор файла недоступен" }
    }

    fun loadReplay(uri: Uri) {
        val app = getApplication<Application>()
        val name = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "session.jsonl"
        viewModelScope.launch {
            replayBusy = true
            replayStatus = "Читаю $name"
            try {
                val parsed = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { TelemetryReplay.parse(it, name) }
                }
                if (parsed == null) replayStatus = "Файл не открылся"
                else armReplay(parsed)
            } catch (t: Throwable) {
                replayStatus = "Ошибка чтения: ${t.message?.take(160) ?: t.javaClass.simpleName}"
            } finally {
                replayBusy = false
            }
        }
    }

    fun playTelemetryFile(name: String) {
        viewModelScope.launch {
            replayBusy = true
            replayStatus = "Читаю $name"
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val file = recorder.sessionFile(name) ?: return@withContext null
                    TelemetryReplay.parse(file)
                }
                if (parsed == null) {
                    replayStatus = "Файл не найден"
                } else {
                    armReplay(parsed)
                    startOrResumeReplay()
                }
            } catch (t: Throwable) {
                replayStatus = "Ошибка чтения: ${t.message?.take(160) ?: t.javaClass.simpleName}"
            } finally {
                replayBusy = false
            }
        }
    }

    private fun armReplay(parsed: ParsedReplay) {
        stopReplayLoop()
        loadedReplay = parsed
        replayFileName = parsed.name
        replayActive = false
        replayPlaying = false
        replayPaused = false
        replayPosition = "0:00 / ${formatClock(parsed.t1 - parsed.t0)}"
        replayStatus = if (parsed.events.isEmpty()) {
            "В файле нет prop/adapter_snapshot"
        } else {
            "Готово · ${parsed.events.size} событий · ${formatClock(parsed.t1 - parsed.t0)}. Пуск не пишет json."
        }
    }

    fun chooseReplaySpeed(speed: Float) {
        replaySpeed = if (speed >= 5f) 10f else 1f
        speedAnchor = true
    }

    fun startOrResumeReplay() {
        if (replayPlaying && replayPaused) {
            replayPaused = false
            speedAnchor = true
            replayStatus = "Идёт ${replaySpeed.toInt()}×"
            return
        }
        if (replayPlaying) return
        startReplay()
    }

    fun pauseOrResumeReplay() {
        if (!replayPlaying) {
            startOrResumeReplay()
            return
        }
        replayPaused = !replayPaused
        speedAnchor = true
        replayStatus = if (replayPaused) "Пауза" else "Идёт ${replaySpeed.toInt()}×"
    }

    fun stopReplay() {
        stopReplayLoop()
        replayActive = false
        replayPlaying = false
        replayPaused = false
        clearTrace()
        lastLandmark = DashState.empty()
        state = liveVhal.apply(
            DashState(sandboxVhal = true, online = false, vehicleLinkNote = "нет сигнала"),
        ).copy(history = emptyList())
        replayPosition = ""
        replayStatus = "Остановлено. Экран снова от живой головы."
    }

    private fun stopReplayLoop() {
        replayJob?.cancel()
        replayJob = null
    }

    private fun startReplay() {
        val parsed = loadedReplay ?: run {
            replayStatus = "Сначала выберите файл"
            return
        }
        if (parsed.events.isEmpty()) {
            replayStatus = "В файле нет prop/adapter_snapshot"
            return
        }
        stopReplayLoop()
        replayJob = viewModelScope.launch {
            replayActive = true
            replayPlaying = true
            replayPaused = false
            clearTrace()
            val landmark = HashMap<Int, Any?>()
            val overlay = VhalOverlay()
            val events = parsed.events
            var index = 0
            var anchorWall = System.nanoTime()
            var anchorT = events.first().t
            var lastPaint = 0L
            speedAnchor = true
            replayStatus = "Идёт ${replaySpeed.toInt()}×"
            while (index < events.size && isActive && replayActive) {
                while (replayPaused && isActive && replayActive) {
                    delay(40)
                    anchorWall = System.nanoTime()
                    anchorT = events[index].t
                }
                if (!replayActive || !isActive) break
                if (speedAnchor) {
                    anchorWall = System.nanoTime()
                    anchorT = events[index].t
                    speedAnchor = false
                }
                val event = events[index]
                val speed = replaySpeed.coerceAtLeast(1f)
                var remaining = ((event.t - anchorT) / speed) - (System.nanoTime() - anchorWall) / 1_000_000f
                while (remaining > 20f && isActive && replayActive && !replayPaused && !speedAnchor) {
                    delay(minOf(40L, remaining.toLong()))
                    remaining = ((event.t - anchorT) / speed) - (System.nanoTime() - anchorWall) / 1_000_000f
                }
                if (replayPaused || speedAnchor) continue
                when (event) {
                    is ReplayEvent.LandmarkPut -> landmark[event.id] = event.value
                    is ReplayEvent.LandmarkReplace -> {
                        landmark.clear()
                        landmark.putAll(event.values)
                    }
                    is ReplayEvent.CarPut -> overlay.update(event.id, event.area, event.value)
                }
                val dash = overlay.apply(LandmarkSignals.build(landmark, overlay.rpm))
                stageSample(dash, event.t)
                val now = android.os.SystemClock.uptimeMillis()
                if (index == events.lastIndex || now - lastPaint >= 50L) {
                    state = stagedWithHistory()
                    refreshLedger(state)
                    updateMeasureFromState(state)
                    lastPaint = now
                    replayPosition = "${formatClock(event.t - parsed.t0)} / ${formatClock(parsed.t1 - parsed.t0)}"
                }
                index++
            }
            if (replayActive) {
                state = stagedWithHistory()
                refreshLedger(state)
                replayPlaying = false
                replayPaused = false
                replayStatus = "Конец записи. «Стоп» вернёт живой источник."
            }
        }
    }

    private fun formatClock(ms: Long): String {
        val sec = (ms.coerceAtLeast(0L) / 1000L)
        return "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
    }

    private suspend fun maybePublishHa() {
        if (!haOpen) {
            if (haNote.startsWith("Отправлено") || haNote.startsWith("Ошибка")) {
                haNote = when {
                    !smartHome -> "Умный дом выключен"
                    !atHome -> "Канал закрыт · не в доверенной сети"
                    else -> "Публикация на паузе"
                }
            }
            return
        }
        val snap = HaPublisher.Snapshot(
            atHome = atHome,
            publish = haPublish,
            homeSsid = homeSsid,
            batterySoc = state.batterySoc,
            batteryRangeKm = state.batteryRangeKm,
            fuelLiters = state.fuelLiters,
            fuelPercent = state.fuelPercent,
            fuelRangeKm = state.fuelRangeKm,
            totalRangeKm = state.totalRangeKm,
            batteryTempC = state.batteryTempMax ?: state.batteryTempAvg,
            cabinTempC = state.cabinTempC,
            gear = state.gear,
            chargeStatus = state.chargeStatus,
            chargeKw = state.chargeKw,
            chargeCurrentA = state.chargeCurrentA,
            chargeVoltageV = state.chargeVoltageV,
            cabinHeat = cabinHeatRequested,
        )
        when (
            val result = HaPublisher.publish(haUrl, haToken, snap) { tx, rx -> noteTraffic(tx, rx) }
        ) {
            is HaPublisher.Result.Ok ->
                haNote = "Отправлено в HA · ${state.gear ?: "—"} · SoC ${state.batterySoc?.toInt() ?: "—"}%"
            is HaPublisher.Result.Error ->
                haNote = "Ошибка HA: ${result.message}"
        }
    }

    fun probeHa() {
        viewModelScope.launch {
            haNote = "Проверяю HA…"
            when (val result = HaPublisher.probe(haUrl, haToken) { tx, rx -> noteTraffic(tx, rx) }) {
                is HaPublisher.Result.Ok -> {
                    haNote = "HA отвечает · канал ${if (haOpen) "открыт" else "закрыт"}"
                    refreshHaCatalog()
                }
                is HaPublisher.Result.Error -> haNote = "HA недоступен: ${result.message}"
            }
        }
    }

    fun refreshHaCatalog() {
        viewModelScope.launch {
            haCatalogBusy = true
            haCatalogNote = "Загружаю сущности…"
            try {
                when (
                    val result = HaApi.listActionable(haUrl, haToken) { tx, rx -> noteTraffic(tx, rx) }
                ) {
                    is HaApi.Result.Ok -> {
                        haCatalog = result.value
                        haCatalogNote = "Сущностей: ${result.value.size} · выбрано ${homeCardIds.size}/$MAX_HOME_CARDS"
                        refreshHomeCardStates()
                    }
                    is HaApi.Result.Error -> {
                        haCatalogNote = "Не удалось загрузить: ${result.message}"
                    }
                }
            } finally {
                haCatalogBusy = false
            }
        }
    }

    fun toggleHomeCardSelection(entityId: String) {
        val cur = homeCardIds.toMutableList()
        if (entityId in cur) {
            cur.remove(entityId)
        } else {
            if (cur.size >= MAX_HOME_CARDS) {
                haCatalogNote = "Максимум $MAX_HOME_CARDS карточек — снимите лишнюю"
                return
            }
            cur.add(entityId)
        }
        homeCardIds = cur
        persistHaSettings()
        haCatalogNote = "Сущностей: ${haCatalog.size} · выбрано ${cur.size}/$MAX_HOME_CARDS"
        viewModelScope.launch { refreshHomeCardStates() }
    }

    fun activateHomeCard(entityId: String) {
        if (!smartHome || !atHome) {
            homeActionNote = "Нужна доверенная Wi‑Fi и включённый умный дом"
            return
        }
        val entity = homeCardStates[entityId]
            ?: haCatalog.firstOrNull { it.entityId == entityId }
            ?: homeCards.firstOrNull { it.entityId == entityId }
            ?: HaEntity(entityId = entityId, name = entityId, state = "unknown")
        viewModelScope.launch {
            homeActionBusyId = entityId
            homeActionNote = "→ ${entity.name}…"
            when (
                val result = HaApi.activate(haUrl, haToken, entity) { tx, rx -> noteTraffic(tx, rx) }
            ) {
                is HaApi.Result.Ok -> {
                    // Оптимистично для toggle-доменов
                    if (entity.domain in setOf("light", "switch", "fan", "input_boolean", "cover", "lock")) {
                        val flipped = entity.copy(state = if (entity.on) "off" else "on")
                        homeCardStates = homeCardStates + (entityId to flipped)
                    }
                    homeActionNote = "Ок · ${entity.name}"
                    delay(400)
                    refreshHomeCardStates()
                }
                is HaApi.Result.Error -> {
                    homeActionNote = "Ошибка: ${result.message}"
                }
            }
            homeActionBusyId = null
        }
    }

    private suspend fun refreshHomeCardStates() {
        val ids = (homeCardIds + PARKING_LIGHT_ID).distinct()
        if (haUrl.isBlank() || haToken.isBlank()) return
        if (!atHome && !WifiInventory.onWifi(getApplication())) return
        when (
            val result = HaApi.statesFor(haUrl, haToken, ids) { tx, rx -> noteTraffic(tx, rx) }
        ) {
            is HaApi.Result.Ok -> homeCardStates = result.value
            is HaApi.Result.Error -> { /* тихо — канал мог быть закрыт */ }
        }
    }

    fun refreshPhoneLink() {
        val app = getApplication<Application>()
        val up = WifiInventory.onWifi(app) || (TripPreview.enabled && phoneLanOk(app))
        if (!up) {
            phoneLink?.stop()
            phoneLink = null
            phoneLinkUrl = ""
            phoneLinkNote = "Только по Wi‑Fi"
            return
        }
        if (phoneLink == null) {
            val link = PhoneLink(
                token = phoneToken(),
                pageHtml = { phonePageHtml() },
                live = { phoneLiveJson() },
                onRoute = { acceptPlanned(it) },
                routes = { phoneRoutesJson() },
                deleteRoute = { id ->
                    val vin = plansVin ?: VehicleIdentity.vin()
                    val current = PlannedRoutesStore.load(getApplication(), vin)
                    val next = current.filterNot { it.id == id }
                    if (next.size == current.size) return@PhoneLink false
                    PlannedRoutesStore.save(getApplication(), vin, next)
                    viewModelScope.launch(Dispatchers.Main) { plannedRoutes = next }
                    true
                },
                trips = { phoneTripsJson() },
                trip = { phoneTripJson(it) },
                route = { plannedRouteJson() },
                onNote = { text ->
                    viewModelScope.launch(Dispatchers.Main) { phoneLinkNote = text }
                },
            )
            try {
                link.start()
                phoneLink = link
            } catch (e: Exception) {
                link.stop()
                phoneLinkNote = e.message ?: "Порт занят"
            }
        }
        val ip = PhoneLink.lanIp()
        phoneLinkUrl = if (ip.isNullOrBlank()) "" else "http://$ip:${PhoneLink.PORT}/?k=${phoneToken()}"
        if (phoneLinkUrl.isBlank() && phoneLinkNote == "Ждёт Wi‑Fi") {
            phoneLinkNote = "Нет адреса Wi‑Fi"
        }
    }

    private fun phoneLanOk(app: Application): Boolean {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun phoneToken(): String {
        val saved = prefs.getString(KEY_PHONE_KEY, null)
        if (!saved.isNullOrBlank()) return saved
        val fresh = java.util.UUID.randomUUID().toString().replace("-", "").take(12)
        prefs.edit().putString(KEY_PHONE_KEY, fresh).apply()
        return fresh
    }

    private fun acceptPlanned(json: String): String {
        val parsed = try {
            parsePlanned(json)
        } catch (e: Exception) {
            return e.message ?: "Маршрут не разобран"
        }
        val vin = plansVin ?: VehicleIdentity.vin()
        val next = PlannedRoutesStore.upsert(getApplication(), vin, json, parsed)
        viewModelScope.launch(Dispatchers.Main) { plannedRoutes = next }
        return "План «${parsed.name}», ${parsed.stops.size} точек"
    }

    private fun reloadPlannedRoutes() {
        val vin = plansVin ?: VehicleIdentity.vin()
        plannedRoutes = PlannedRoutesStore.load(getApplication(), vin)
    }

    private fun syncPlansVin() {
        val vin = VehicleIdentity.vin() ?: return
        if (vin == plansVin) return
        plansVin = vin
        reloadPlannedRoutes()
    }

    private fun plannedRouteJson(): String? =
        PlannedRoutesStore.latestPayload(getApplication(), plansVin ?: VehicleIdentity.vin())

    fun deletePlanned(id: String) {
        val vin = plansVin ?: VehicleIdentity.vin()
        val next = plannedRoutes.filterNot { it.id == id }
        PlannedRoutesStore.save(getApplication(), vin, next)
        plannedRoutes = next
    }

    private fun phonePageHtml(): String = try {
        getApplication<Application>().assets.open("phone/index.html").bufferedReader().use { it.readText() }
    } catch (_: Exception) {
        "<!DOCTYPE html><html><body style='font-family:sans-serif;background:#0b0f14;color:#fff;padding:24px'>Страница телефона недоступна</body></html>"
    }

    private fun phoneLiveJson(): String {
        val s = state
        return JSONObject()
            .put("soc", s.batterySoc?.toDouble() ?: JSONObject.NULL)
            .put("fuelL", s.fuelLiters?.toDouble() ?: JSONObject.NULL)
            .put("fuelPct", s.fuelPercent?.toDouble() ?: JSONObject.NULL)
            .put("rangeKm", s.totalRangeKm ?: JSONObject.NULL)
            .put("batteryRangeKm", s.batteryRangeKm ?: JSONObject.NULL)
            .put("fuelRangeKm", s.fuelRangeKm ?: JSONObject.NULL)
            .put("speedKmh", s.speedKmh?.toDouble() ?: JSONObject.NULL)
            .put("gear", s.gear ?: JSONObject.NULL)
            .put("odoKm", s.odometerKm?.toDouble() ?: JSONObject.NULL)
            .put("chargeKw", s.chargeKw?.toDouble() ?: JSONObject.NULL)
            .put("outdoorC", s.outdoorTempC?.toDouble() ?: JSONObject.NULL)
            .put("ssid", if (currentSsid.isBlank()) JSONObject.NULL else currentSsid)
            .put("measuring", measureActive)
            .put("tripAKm", s.tripAKm?.toDouble() ?: JSONObject.NULL)
            .toString()
    }

    private fun phoneRoutesJson(): String {
        val arr = JSONArray()
        plannedRoutes.forEach { plan ->
            val stops = JSONArray()
            plan.route.stops.forEach { stop ->
                stops.put(
                    JSONObject()
                        .put("name", stop.name)
                        .put("kind", stop.kind)
                        .put("type", stop.kind)
                        .put("atMillis", stop.atMillis)
                        .put("battery", stop.batteryPct ?: JSONObject.NULL)
                        .put("fuel", stop.fuelLiters ?: JSONObject.NULL)
                        .put("note", stop.note)
                        .put("lat", stop.lat ?: JSONObject.NULL)
                        .put("lon", stop.lon ?: JSONObject.NULL),
                )
            }
            arr.put(
                JSONObject()
                    .put("id", plan.id)
                    .put("name", plan.route.name)
                    .put("receivedAt", plan.receivedAt)
                    .put("stops", stops),
            )
        }
        return JSONObject().put("routes", arr).toString()
    }

    private fun phoneMeasures(): List<MeasureRecord> =
        if (savedMeasures.isEmpty() && TripPreview.enabled) TripPreview.history else savedMeasures

    private fun phoneTripsJson(): String {
        val arr = JSONArray()
        phoneMeasures().forEach { item ->
            val snap = item.detail
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("name", item.name)
                    .put("startedAt", item.startedAt)
                    .put("endedAt", item.endedAt)
                    .put("km", item.km.toDouble())
                    .put("batteryKwh", item.batteryKwh?.toDouble() ?: JSONObject.NULL)
                    .put("fuelL", item.fuelL?.toDouble() ?: JSONObject.NULL)
                    .put("socStart", snap?.socStart?.toDouble() ?: JSONObject.NULL)
                    .put("socNow", snap?.socNow?.toDouble() ?: JSONObject.NULL)
                    .put("driveMs", snap?.driveMs ?: 0L)
                    .put("idleMs", snap?.idleMs ?: 0L),
            )
        }
        return JSONObject().put("trips", arr).toString()
    }

    private fun phoneTripJson(id: Long): String? {
        val item = phoneMeasures().find { it.id == id } ?: return null
        val points = trackOf(item.detail?.fileName)
        val step = (points.size / 500).coerceAtLeast(1)
        val track = JSONArray()
        points.forEachIndexed { index, point ->
            if (index % step != 0 && index != points.lastIndex) return@forEachIndexed
            track.put(JSONObject().put("lat", point.first).put("lon", point.second))
        }
        return JSONObject()
            .put("id", item.id)
            .put("name", item.name)
            .put("km", item.km.toDouble())
            .put("snap", item.detail?.toJson() ?: JSONObject.NULL)
            .put("track", track)
            .toString()
    }

    fun refreshWifi() {
        val list = WifiInventory.load(getApplication())
        wifiNetworks = list
        currentSsid = list.firstOrNull { it.current }?.ssid
            ?: WifiInventory.currentSsid(getApplication())
        wifiEnabled = WifiInventory.wifiEnabled(getApplication())
        netLink = WifiInventory.linkType(getApplication())
        trafficLabel = traffic.detailLabel()
        updateMeasureFromState(state)
    }

    fun startMeasureTrip() {
        if (replayActive) return
        measureSaveDraft = null
        measureActive = true
        measureStartedAt = System.currentTimeMillis()
        measureStartOdo = state.odometerKm?.takeIf { it > 0.5f }
        measureStartFuelL = state.fuelLiters?.takeIf { it > 0.5f }
        measureStartSoc = state.batterySoc?.takeIf { it > 0.5f }
        measureKm = 0f
        measureEvKm = 0f
        measureIceKm = 0f
        measureSplitOdo = state.odometerKm?.takeIf { it > 0.5f }
        measureMoveMs = 0L
        measureMoveTick = 0L
        measureMoveOdo = state.odometerKm
        measureBatteryKwh = null
        measureCharging = false
        measureFuelL = null
        measureRefueled = false
        measureSocNow = state.batterySoc
        measureFuelPctNow = state.fuelPercent
        resetMeasureShares()
        tally.reset()
        measureNote = if (measureStartOdo == null) {
            "Нет одометра — замер начнётся, когда появится сигнал"
        } else {
            "Замер · 0 км"
        }
        if (!recording) startRecording("measure")
        tally.fileName = recordingFileName.takeIf { it.isNotBlank() }
        publishTripSnap()
        persistMeasure(force = true)
    }

    fun stopMeasureTrip() {
        if (!measureActive) return
        updateMeasureFromState(state)
        noteMeasureShares(state)
        val file = tally.fileName ?: recordingFileName.takeIf { it.isNotBlank() }
        if (recording) stopRecording("measure")
        measureActive = false
        tally.fileName = file
        val ended = System.currentTimeMillis()
        publishTripSnap()
        val snap = tripSnap.copy(active = false, endedAt = ended, fileName = file)
        tripSnap = snap
        val km = snap.km
        val record = MeasureRecord(
            id = ended,
            name = defaultMeasureName(ended),
            startedAt = measureStartedAt.takeIf { it > 0L } ?: ended,
            endedAt = ended,
            km = km,
            batteryKwh = snap.batterySpentKwh.takeIf { it > 0.01f } ?: measureBatteryKwh,
            fuelL = snap.fuelUsedL.takeIf { it > 0.01f } ?: measureFuelL,
            charging = snap.charges.isNotEmpty(),
            refueled = snap.refuels.isNotEmpty(),
            detail = snap,
        )
        rememberMeasure(record)
        measureSaveDraft = record
        measureNote = "Замер: ${fmt1(km)} км"
        persistMeasure(force = true)
    }

    fun toggleMeasureTrip() {
        if (measureActive) stopMeasureTrip() else startMeasureTrip()
    }

    fun commitMeasure(name: String) {
        val draft = measureSaveDraft ?: return
        val title = name.trim().ifBlank { draft.name.ifBlank { defaultMeasureName(draft.endedAt) } }
        savedMeasures = savedMeasures.map { if (it.id == draft.id) it.copy(name = title) else it }
        if (savedMeasures.none { it.id == draft.id }) rememberMeasure(draft.copy(name = title))
        else storeMeasures(savedMeasures)
        measureSaveDraft = null
    }

    fun discardMeasureDraft() {
        val draft = measureSaveDraft
        measureSaveDraft = null
        if (draft != null) deleteMeasure(draft.id)
    }

    fun deleteMeasure(id: Long) {
        val item = savedMeasures.find { it.id == id } ?: return
        item.detail?.fileName?.let { recorder.deleteSession(it) }
        savedMeasures = savedMeasures.filter { it.id != id }
        storeMeasures(savedMeasures)
    }

    fun trackOf(name: String?): List<Pair<Double, Double>> {
        if (name.isNullOrBlank()) return emptyList()
        val demo = TripPreview.track(name)
        if (demo.isNotEmpty()) return demo
        return recorder.readTrack(name)
    }

    fun resetTripA() {
        val bridge = adapterBridge
        if (bridge == null) {
            tripResetNote = "Адаптер не подключён"
            beginVehicleWrite("Поездка А", "сброс")
            finishVehicleWrite(ok = false, "Поездка А", "сброс", "нет адаптера")
            return
        }
        if (tripResetBusy) return
        tripResetBusy = true
        tripResetNote = "Сбрасываю поездку А…"
        beginVehicleWrite("Поездка А", "сброс")
        val beforeElec = state.tripAKm
        val beforeOil = state.tripAOilKm
        val steps = listOf(
            LandmarkSignals.FN_HMI_RESET_TRIP_A to "trip A HMI",
            LandmarkSignals.FN_TRIP_A_RESET to "trip A reset",
            LandmarkSignals.FN_FCE_HMI_RESET_TRIPA to "trip A FCE",
        )
        fun attempt(index: Int) {
            if (index >= steps.size) {
                val ok = tripCounterFell(beforeElec, beforeOil)
                tripResetNote = if (ok) {
                    "Поездка А сброшена"
                } else {
                    "Команды ушли, счётчик пока на месте"
                }
                finishVehicleWrite(ok, "Поездка А", "сброс", if (ok) null else "счётчик на месте")
                tripResetBusy = false
                return
            }
            val (id, label) = steps[index]
            bridge.setAdapterValue(id, 1, label) {
                viewModelScope.launch(Dispatchers.Main) {
                    delay(1_800)
                    if (tripCounterFell(beforeElec, beforeOil)) {
                        tripResetNote = "Поездка А сброшена"
                        finishVehicleWrite(ok = true, "Поездка А", "сброс")
                        tripResetBusy = false
                    } else {
                        attempt(index + 1)
                    }
                }
            }
        }
        attempt(0)
    }

    private fun tripCounterFell(beforeElec: Float?, beforeOil: Float?): Boolean {
        val elec = state.tripAKm
        val oil = state.tripAOilKm
        val elecFell = beforeElec != null && elec != null && elec + 0.5f < beforeElec
        val oilFell = beforeOil != null && oil != null && oil + 0.5f < beforeOil
        return elecFell || oilFell
    }

    private fun rememberMeasure(record: MeasureRecord) {
        val next = listOf(record) + savedMeasures.filter { it.id != record.id }
        val kept = next.take(MAX_MEASURES)
        next.drop(MAX_MEASURES).forEach { dropped ->
            dropped.detail?.fileName?.let { recorder.deleteSession(it) }
        }
        savedMeasures = kept
        storeMeasures(kept)
    }

    private var accDriveKwh = 0f
    private var accAirKwh = 0f
    private var accOtherKwh = 0f
    private var accDriveL = 0f
    private var accAirL = 0f
    private var accOtherL = 0f
    private var shareTrip: Float? = null
    private var shareSoc: Float? = null
    private var shareFuel: Float? = null
    private var lastElecDrive: Float? = null
    private var lastElecAir: Float? = null
    private var lastElecOther: Float? = null
    private var lastOilDrive: Float? = null
    private var lastOilAir: Float? = null
    private var lastOilOther: Float? = null
    private var shownDrive: Float? = null
    private var shownAir: Float? = null
    private var shownOther: Float? = null
    private var shownOilDrive: Float? = null
    private var shownOilAir: Float? = null
    private var shownOilOther: Float? = null

    private fun resetMeasureShares() {
        accDriveKwh = 0f
        accAirKwh = 0f
        accOtherKwh = 0f
        accDriveL = 0f
        accAirL = 0f
        accOtherL = 0f
        shareTrip = state.tripKm
        shareSoc = state.batterySoc
        shareFuel = state.fuelLiters
        lastElecDrive = state.driveElecPercent
        lastElecAir = state.airElecPercent
        lastElecOther = state.otherElecPercent
        lastOilDrive = state.driveOilPercent
        lastOilAir = state.airOilPercent
        lastOilOther = state.otherOilPercent
        shownDrive = lastElecDrive
        shownAir = lastElecAir
        shownOther = lastElecOther
        shownOilDrive = lastOilDrive
        shownOilAir = lastOilAir
        shownOilOther = lastOilOther
    }

    /** Доли с начала замера. Сброс поездки головы закрывает отрезок и не обнуляет сумму. */
    private fun noteMeasureShares(dash: DashState) {
        if (!measureActive || replayActive) return
        val trip = dash.tripKm
        val reset = shareTrip != null && trip != null && trip + 0.05f < shareTrip!!
        if (reset) {
            commitShareSegment(dash.batterySoc, dash.fuelLiters)
            shareTrip = trip
            shareSoc = dash.batterySoc
            shareFuel = dash.fuelLiters
        } else {
            if (shareTrip == null && trip != null) shareTrip = trip
            if (shareSoc == null && dash.batterySoc != null) shareSoc = dash.batterySoc
            if (shareFuel == null && dash.fuelLiters != null) shareFuel = dash.fuelLiters
        }
        val elecCleared = reset &&
            (dash.driveElecPercent ?: 0f) < 1f &&
            (dash.airElecPercent ?: 0f) < 1f &&
            (dash.otherElecPercent ?: 0f) < 1f
        if (!elecCleared) {
            dash.driveElecPercent?.let { lastElecDrive = it }
            dash.airElecPercent?.let { lastElecAir = it }
            dash.otherElecPercent?.let { lastElecOther = it }
        }
        val oilCleared = reset &&
            (dash.driveOilPercent ?: 0f) < 1f &&
            (dash.airOilPercent ?: 0f) < 1f &&
            (dash.otherOilPercent ?: 0f) < 1f
        if (!oilCleared) {
            dash.driveOilPercent?.let { lastOilDrive = it }
            dash.airOilPercent?.let { lastOilAir = it }
            dash.otherOilPercent?.let { lastOilOther = it }
        }
        val liveKwh = shareSlice(shareSoc, dash.batterySoc, DashState.PackKwhFallback / 100f)
        val liveL = shareSlice(shareFuel, dash.fuelLiters, 1f)
        shownDrive = mixShare(accDriveKwh, liveKwh, lastElecDrive, accAirKwh, accOtherKwh, lastElecAir, lastElecOther)
        shownAir = mixShare(accAirKwh, liveKwh, lastElecAir, accDriveKwh, accOtherKwh, lastElecDrive, lastElecOther)
        shownOther = mixShare(accOtherKwh, liveKwh, lastElecOther, accDriveKwh, accAirKwh, lastElecDrive, lastElecAir)
        shownOilDrive = mixShare(accDriveL, liveL, lastOilDrive, accAirL, accOtherL, lastOilAir, lastOilOther)
        shownOilAir = mixShare(accAirL, liveL, lastOilAir, accDriveL, accOtherL, lastOilDrive, lastOilOther)
        shownOilOther = mixShare(accOtherL, liveL, lastOilOther, accDriveL, accAirL, lastOilDrive, lastOilAir)
        if (reset) persistMeasure(force = true)
    }

    private fun shareSlice(start: Float?, now: Float?, perUnit: Float): Float {
        if (start == null || now == null) return 0f
        return ((start - now) * perUnit).coerceAtLeast(0f)
    }

    private fun mixShare(
        own: Float,
        live: Float,
        ownPct: Float?,
        otherA: Float,
        otherB: Float,
        pctA: Float?,
        pctB: Float?,
    ): Float? {
        val mine = own + live * (ownPct ?: 0f) / 100f
        val sum = mine + otherA + live * (pctA ?: 0f) / 100f + otherB + live * (pctB ?: 0f) / 100f
        if (sum >= 0.05f) return mine / sum * 100f
        return ownPct
    }

    private fun commitShareSegment(endSoc: Float?, endFuel: Float?) {
        val soc0 = shareSoc
        val drive = lastElecDrive
        val air = lastElecAir
        val other = lastElecOther
        if (soc0 != null && endSoc != null && drive != null && air != null && other != null) {
            val used = (soc0 - endSoc) / 100f * DashState.PackKwhFallback
            if (used > 0.02f) {
                accDriveKwh += used * drive / 100f
                accAirKwh += used * air / 100f
                accOtherKwh += used * other / 100f
            }
        }
        val fuel0 = shareFuel
        val oilDrive = lastOilDrive
        val oilAir = lastOilAir
        val oilOther = lastOilOther
        if (fuel0 != null && endFuel != null && oilDrive != null && oilAir != null && oilOther != null) {
            val used = fuel0 - endFuel
            if (used > 0.05f) {
                accDriveL += used * oilDrive / 100f
                accAirL += used * oilAir / 100f
                accOtherL += used * oilOther / 100f
            }
        }
    }

    private fun applyMeasureShares() {
        if (!measureActive) return
        val drive = shownDrive ?: lastElecDrive ?: return
        state = state.copy(
            driveElecPercent = drive,
            airElecPercent = shownAir ?: lastElecAir,
            otherElecPercent = shownOther ?: lastElecOther,
            driveOilPercent = shownOilDrive ?: lastOilDrive ?: state.driveOilPercent,
            airOilPercent = shownOilAir ?: lastOilAir ?: state.airOilPercent,
            otherOilPercent = shownOilOther ?: lastOilOther ?: state.otherOilPercent,
        )
    }

    private fun shareBlob(): String = listOf(
        accDriveKwh, accAirKwh, accOtherKwh, accDriveL, accAirL, accOtherL,
        shareTrip, shareSoc, shareFuel,
        lastElecDrive, lastElecAir, lastElecOther,
        lastOilDrive, lastOilAir, lastOilOther,
    ).joinToString(",") { it?.toString() ?: "" }

    private fun restoreShares(raw: String?) {
        val parts = raw?.split(",") ?: return
        if (parts.size < 15) return
        fun num(index: Int) = parts[index].toFloatOrNull()
        accDriveKwh = num(0) ?: 0f
        accAirKwh = num(1) ?: 0f
        accOtherKwh = num(2) ?: 0f
        accDriveL = num(3) ?: 0f
        accAirL = num(4) ?: 0f
        accOtherL = num(5) ?: 0f
        shareTrip = num(6)
        shareSoc = num(7)
        shareFuel = num(8)
        lastElecDrive = num(9)
        lastElecAir = num(10)
        lastElecOther = num(11)
        lastOilDrive = num(12)
        lastOilAir = num(13)
        lastOilOther = num(14)
        shownDrive = lastElecDrive
        shownAir = lastElecAir
        shownOther = lastElecOther
        shownOilDrive = lastOilDrive
        shownOilAir = lastOilAir
        shownOilOther = lastOilOther
    }

    /**
     * Время в пути — только пока машина едет. Пауза дольше двух минут не прибавляется,
     * поэтому парковка и выключение замер не раздувают.
     */
    private fun noteTripMotion(dash: DashState) {
        val now = System.currentTimeMillis()
        val speed = dash.speedKmh
        val odo = dash.odometerKm
        fun advance(tick: Long, prevOdo: Float?, add: (Long) -> Unit): Pair<Long, Float?> {
            val moved = prevOdo != null && odo != null && odo - prevOdo > 0.001f
            val moving = (speed != null && speed > 1f) || moved
            if (tick > 0L && moving) {
                val dt = now - tick
                if (dt in 1L..120_000L) add(dt)
            }
            return now to (odo ?: prevOdo)
        }
        val session = advance(sessionMoveTick, sessionMoveOdo) { sessionMoveMs += it }
        sessionMoveTick = session.first
        sessionMoveOdo = session.second
        if (!measureActive) return
        val measured = advance(measureMoveTick, measureMoveOdo) { measureMoveMs += it }
        measureMoveTick = measured.first
        measureMoveOdo = measured.second
    }

    /** Дельта одометра замера: обороты ДВС выше 500 — с двигателем, иначе EV. */
    private fun noteMeasureSplit(odo: Float?, rpm: Int?) {
        if (odo == null) return
        val prev = measureSplitOdo
        if (prev == null) {
            measureSplitOdo = odo
            return
        }
        val delta = odo - prev
        if (delta <= 0.001f) return
        if (delta > 20f) {
            measureSplitOdo = odo
            return
        }
        if (rpm != null && rpm > 500) measureIceKm += delta else measureEvKm += delta
        measureSplitOdo = odo
    }

    private fun updateMeasureFromState(dash: DashState) {
        if (!measureActive || replayActive) return
        dash.batterySoc?.takeIf { it > 0.5f }?.let { measureSocNow = it }
        dash.fuelPercent?.let { measureFuelPctNow = it }
        val odo = dash.odometerKm?.takeIf { it > 0.5f }
        val start = measureStartOdo
        if (start != null && odo != null && odo + 0.5f >= start) {
            measureKm = (odo - start).coerceAtLeast(0f)
        } else if (start == null && odo != null) {
            measureStartOdo = odo
            measureKm = 0f
            measureSplitOdo = odo
        }
        noteMeasureSplit(odo, dash.iceRpm)
        val fuelNow = dash.fuelLiters?.takeIf { it > 0.5f }
        val fuelStart = measureStartFuelL
        if (fuelStart == null && fuelNow != null) measureStartFuelL = fuelNow
        if (fuelStart != null && fuelNow != null) {
            val delta = fuelStart - fuelNow
            if (delta < -0.3f) {
                measureFuelL = 0f
                measureRefueled = true
            } else {
                measureFuelL = delta.coerceAtLeast(0f)
                measureRefueled = false
            }
        }
        val socNow = dash.batterySoc?.takeIf { it > 0.5f }
        val socStart = measureStartSoc
        if (socStart == null && socNow != null) measureStartSoc = socNow
        if (socStart != null && socNow != null) {
            val delta = (socStart - socNow) / 100f * DashState.PackKwhFallback
            if (delta < -0.05f) {
                measureBatteryKwh = 0f
                measureCharging = true
            } else {
                measureBatteryKwh = delta.coerceAtLeast(0f)
                measureCharging = false
            }
        }
        measureNote = buildString {
            append("Замер")
            measureKm?.let { append(" · ${fmt1(it)} км") }
            measureFuelL?.let { if (!measureRefueled) append(" · −${fmt1(it)} л") }
            measureBatteryKwh?.let { if (!measureCharging) append(" · −${fmt1(it)} кВт·ч") }
        }
        if (recordingFileName.isNotBlank()) tally.fileName = recordingFileName
        tally.onSample(dash, System.currentTimeMillis())
        publishTripSnap()
        persistMeasure(force = false)
    }

    private fun publishTripSnap() {
        val now = System.currentTimeMillis()
        // acc* копятся только при сбросе Trip A головы; между сбросами — живой срез как на Состоянии.
        val liveKwh = shareSlice(shareSoc, measureSocNow ?: state.batterySoc, DashState.PackKwhFallback / 100f)
        val drivePct = lastElecDrive ?: state.driveElecPercent
        val airPct = lastElecAir ?: state.airElecPercent
        val otherPct = lastElecOther ?: state.otherElecPercent
        val driveKwh = accDriveKwh + liveKwh * (drivePct ?: 0f) / 100f
        val airKwh = accAirKwh + liveKwh * (airPct ?: 0f) / 100f
        val otherKwh = accOtherKwh + liveKwh * (otherPct ?: 0f) / 100f
        // Если замер только начался и кВт·ч ещё ~0 — показываем доли в тех же пропорциях (условные единицы).
        val (dShow, aShow, oShow) = if (driveKwh + airKwh + otherKwh < 0.02f &&
            (drivePct != null || airPct != null || otherPct != null)
        ) {
            Triple(drivePct ?: 0f, airPct ?: 0f, otherPct ?: 0f)
        } else {
            Triple(driveKwh, airKwh, otherKwh)
        }
        tripSnap = tally.snapshot(
            active = measureActive,
            startedAt = measureStartedAt,
            endedAt = if (measureActive) now else now,
            km = measureKm ?: 0f,
            socStart = measureStartSoc,
            socNow = measureSocNow ?: state.batterySoc,
            fuelStart = measureStartFuelL,
            driveKwh = dShow,
            airKwh = aShow,
            otherKwh = oShow,
        )
    }

    private fun persistMeasure(force: Boolean) {
        val km = measureKm
        val now = System.currentTimeMillis()
        val last = prefs.getString(KEY_MEASURE_KM, null)?.toFloatOrNull()
        val kmSame = km != null && last != null && abs(km - last) < 0.05f
        if (!force && kmSame && now - lastMeasurePersistMs < 15_000L) return
        lastMeasurePersistMs = now
        prefs.edit()
            .putBoolean(KEY_MEASURE_ON, measureActive)
            .putString(KEY_MEASURE_ODO, measureStartOdo?.toString())
            .putString(KEY_MEASURE_FUEL, measureStartFuelL?.toString())
            .putString(KEY_MEASURE_SOC, measureStartSoc?.toString())
            .putLong(KEY_MEASURE_AT, measureStartedAt)
            .putString(KEY_MEASURE_KM, km?.toString())
            .putString(KEY_MEASURE_EV_KM, measureEvKm.toString())
            .putString(KEY_MEASURE_ICE_KM, measureIceKm.toString())
            .putString(KEY_MEASURE_SPLIT_ODO, measureSplitOdo?.toString())
            .putLong(KEY_MEASURE_MOVE_MS, measureMoveMs)
            .putString(KEY_MEASURE_BATTERY, measureBatteryKwh?.toString())
            .putString(KEY_MEASURE_FUEL_USED, measureFuelL?.toString())
            .putBoolean(KEY_MEASURE_CHARGING, measureCharging)
            .putBoolean(KEY_MEASURE_REFUELED, measureRefueled)
            .putString(KEY_MEASURE_SHARES, shareBlob())
            .putString(KEY_TRIP_TALLY, tally.toJson().toString())
            .putString(KEY_MEASURE_FILE, tally.fileName)
            .commit()
    }

    private fun restoreMeasure() {
        measureActive = prefs.getBoolean(KEY_MEASURE_ON, false)
        if (!measureActive && prefs.getString(KEY_MEASURE_KM, null) == null) return
        measureStartOdo = prefs.getString(KEY_MEASURE_ODO, null)?.toFloatOrNull()
        measureStartFuelL = prefs.getString(KEY_MEASURE_FUEL, null)?.toFloatOrNull()
        measureStartSoc = prefs.getString(KEY_MEASURE_SOC, null)?.toFloatOrNull()
        measureStartedAt = prefs.getLong(KEY_MEASURE_AT, 0L)
        measureKm = prefs.getString(KEY_MEASURE_KM, null)?.toFloatOrNull()
        measureEvKm = prefs.getString(KEY_MEASURE_EV_KM, null)?.toFloatOrNull() ?: 0f
        measureIceKm = prefs.getString(KEY_MEASURE_ICE_KM, null)?.toFloatOrNull() ?: 0f
        measureSplitOdo = prefs.getString(KEY_MEASURE_SPLIT_ODO, null)?.toFloatOrNull()
        measureMoveMs = prefs.getLong(KEY_MEASURE_MOVE_MS, 0L)
        measureMoveTick = 0L
        measureMoveOdo = measureSplitOdo
        measureBatteryKwh = prefs.getString(KEY_MEASURE_BATTERY, null)?.toFloatOrNull()
        measureFuelL = prefs.getString(KEY_MEASURE_FUEL_USED, null)?.toFloatOrNull()
        measureCharging = prefs.getBoolean(KEY_MEASURE_CHARGING, false)
        measureRefueled = prefs.getBoolean(KEY_MEASURE_REFUELED, false)
        measureSocNow = measureStartSoc
        measureFuelPctNow = measureStartFuelL?.let { it / DashState.FuelTankLiters * 100f }
        restoreShares(prefs.getString(KEY_MEASURE_SHARES, null))
        tally.restore(prefs.getString(KEY_TRIP_TALLY, null))
        if (measureActive) resumeMeasureRecording()
        publishTripSnap()
        measureNote = if (measureActive) {
            buildString {
                append("Замер")
                measureKm?.let { append(" · ${fmt1(it)} км") }
            }
        } else {
            measureKm?.let { "Замер: ${fmt1(it)} км" }.orEmpty()
        }
    }

    private fun resumeMeasureRecording() {
        recorder.setVehicleVin(VehicleIdentity.vin())
        val name = tally.fileName ?: prefs.getString(KEY_MEASURE_FILE, null)
        val resumed = name?.let { recorder.continueSession(it) }
        if (resumed != null) {
            recording = true
            recordingFileName = resumed.name
            tally.fileName = resumed.name
            gps.start()
            refreshRecordingStats()
            telemetryStatus = "Запись замера продолжена · ${resumed.name}"
        } else {
            startRecording("measure")
            tally.fileName = recordingFileName.takeIf { it.isNotBlank() }
        }
    }

    private fun loadMeasures(): List<MeasureRecord> {
        val raw = prefs.getString(KEY_MEASURES, null) ?: return emptyList()
        return runCatching {
            val array = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    add(
                        MeasureRecord(
                            id = o.getLong("id"),
                            name = o.getString("name"),
                            startedAt = o.getLong("startedAt"),
                            endedAt = o.getLong("endedAt"),
                            km = o.getDouble("km").toFloat(),
                            batteryKwh = o.optDouble("batteryKwh").takeIf { !it.isNaN() && o.has("batteryKwh") && !o.isNull("batteryKwh") }?.toFloat(),
                            fuelL = o.optDouble("fuelL").takeIf { !it.isNaN() && o.has("fuelL") && !o.isNull("fuelL") }?.toFloat(),
                            charging = o.optBoolean("charging"),
                            refueled = o.optBoolean("refueled"),
                            detail = if (o.has("detail") && !o.isNull("detail")) {
                                TripSnap.fromJson(o.getJSONObject("detail"))
                            } else {
                                null
                            },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun storeMeasures(items: List<MeasureRecord>) {
        val array = org.json.JSONArray()
        items.forEach { item ->
            array.put(
                org.json.JSONObject()
                    .put("id", item.id)
                    .put("name", item.name)
                    .put("startedAt", item.startedAt)
                    .put("endedAt", item.endedAt)
                    .put("km", item.km.toDouble())
                    .put("batteryKwh", item.batteryKwh?.toDouble() ?: org.json.JSONObject.NULL)
                    .put("fuelL", item.fuelL?.toDouble() ?: org.json.JSONObject.NULL)
                    .put("charging", item.charging)
                    .put("refueled", item.refueled)
                    .put("detail", item.detail?.toJson() ?: org.json.JSONObject.NULL),
            )
        }
        prefs.edit().putString(KEY_MEASURES, array.toString()).commit()
    }

    private fun defaultMeasureName(at: Long): String {
        val stamp = java.time.Instant.ofEpochMilli(at)
            .atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm"))
        return "Замер $stamp"
    }

    fun persistUpdateBaseUrl(url: String) {
        updateBaseUrl = url.trim()
        prefs.edit().putString(KEY_UPDATE_URL, updateBaseUrl).apply()
        updateStatus = if (updateBaseUrl.isBlank()) {
            "Сервер обновлений ещё не задан"
        } else {
            "Сервер: $updateBaseUrl"
        }
    }

    fun persistHomeSsid(value: String) {
        homeSsid = value
        prefs.edit().putString(KEY_HOME_SSID, value).putString(KEY_TRUSTED_SSID, value).apply()
        if (value.isNotBlank()) setWifiAllowed(value, true)
        persistHaSettings()
    }

    fun setWifiAllowed(ssid: String, allowed: Boolean) {
        if (ssid.isBlank()) return
        val next = allowedWifiSsids.toMutableSet()
        if (allowed) next.add(ssid) else next.remove(ssid)
        allowedWifiSsids = next
        prefs.edit().putStringSet(KEY_ALLOWED_WIFI, next).apply()
    }

    fun persistSmartHome(value: Boolean) {
        smartHome = value
        prefs.edit().putBoolean(KEY_SMART_HOME, value).apply()
        persistHaSettings()
        if (!value) {
            if (screen == AppScreen.Home) screen = AppScreen.Status
            if (settingsSection == "Home Assistant") settingsSection = "Подключения"
        }
    }

    fun persistHaUrl(value: String) {
        haUrl = value
        prefs.edit().putString(KEY_HA_URL, value).apply()
        persistHaSettings()
    }

    fun persistHaToken(value: String) {
        haToken = value
        prefs.edit().putString(KEY_HA_TOKEN, value).apply()
        persistHaSettings()
    }

    fun persistHaPublish(value: Boolean) {
        haPublish = value
        prefs.edit().putBoolean(KEY_HA_PUBLISH, value).apply()
        persistHaSettings()
    }

    fun persistPollSeconds(value: Int) {
        pollSeconds = value
        prefs.edit().putInt(KEY_POLL, value).apply()
        persistHaSettings()
    }

    fun setWifiModule(enabled: Boolean) {
        wifiNote = if (enabled) "Wi‑Fi включаю…" else "Wi‑Fi выключаю…"
        // Блокирующий опрос WifiManager — в IO, чтобы UI не подвис.
        viewModelScope.launch(Dispatchers.IO) {
            val result = WifiInventory.setWifiEnabled(getApplication(), enabled)
            withContext(Dispatchers.Main) {
                wifiNote = result.note
                refreshWifi()
            }
            if (result.pending) {
                // Ждём ответ пользователя в системном диалоге.
                repeat(20) {
                    delay(250)
                    val now = WifiInventory.wifiEnabled(getApplication())
                    if (now == enabled) {
                        withContext(Dispatchers.Main) {
                            wifiNote = if (enabled) "Wi‑Fi включён" else "Wi‑Fi выключен"
                            refreshWifi()
                        }
                        return@launch
                    }
                }
                withContext(Dispatchers.Main) {
                    wifiNote = "Подтверждение Wi‑Fi не получено"
                    refreshWifi()
                }
            }
        }
    }

    fun scanWifi() {
        val started = WifiInventory.startScan(getApplication())
        wifiNote = if (started) "Ищу сети…" else "Скан не стартовал"
        refreshWifi()
    }

    fun connectWifi(ssid: String, password: String?) {
        wifiNote = WifiInventory.connect(getApplication(), ssid, password)
        refreshWifi()
    }

    fun forgetWifi(ssid: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val note = WifiInventory.forget(getApplication(), ssid)
            withContext(Dispatchers.Main) {
                wifiNote = note
                refreshWifi()
            }
        }
    }

    fun openSystemWifi() {
        WifiInventory.openSystemWifi(getApplication())
    }

    private fun persistHaSettings() {
        HaSettingsStore.save(
            getApplication(),
            haVin ?: VehicleIdentity.vin(),
            HaSettings(
                smartHome = smartHome,
                url = haUrl,
                token = haToken,
                publish = haPublish,
                pollSeconds = pollSeconds,
                trustedSsid = homeSsid,
                cards = homeCardIds,
            ),
        )
    }

    private fun syncHaVin() {
        val vin = VehicleIdentity.vin() ?: return
        if (vin == haVin) return
        haVin = vin
        val loaded = HaSettingsStore.load(getApplication(), prefs, vin)
        haSettings = loaded
        smartHome = loaded.smartHome
        haUrl = loaded.url
        haToken = loaded.token
        haPublish = loaded.publish
        pollSeconds = loaded.pollSeconds
        homeSsid = loaded.trustedSsid
        homeCardIds = loaded.cards
        if (!smartHome && screen == AppScreen.Home) screen = AppScreen.Status
    }

    fun setCabinHeat(on: Boolean) {
        cabinHeatRequested = on
        state = state.copy(cabinHeatOn = on)
        if (recording) {
            recorder.append(
                org.json.JSONObject()
                    .put("type", "cabin_heat")
                    .put("on", on),
                msg = "cabin heat ${if (on) "ON" else "OFF"} (request)",
            )
        }
    }

    fun resetTraffic() {
        traffic.reset()
        trafficLabel = traffic.detailLabel()
    }

    fun noteTraffic(tx: Long = 0L, rx: Long = 0L) {
        traffic.add(tx, rx)
        trafficLabel = traffic.detailLabel()
    }

    fun applyTelemetry(next: DashState) {
        state = next.copy(cabinHeatOn = cabinHeatRequested)
        updateMeasureFromState(state)
        if (recording) recorder.appendDashSnapshot(state, reason = "ui")
    }

    fun toggleClimate(id: Int) {
        val next = if (climateInt(id) == 1) 0 else 1
        armClimate(id, next)
    }

    fun cycleClimateLoop() {
        val next = when (state.hvacLoop) {
            1 -> 2
            2 -> 3
            else -> 1
        }
        armClimate(LandmarkSignals.FN_HVAC_LOOP, next)
    }

    fun setClimateInt(id: Int, value: Int) {
        armClimate(id, value)
    }

    fun togglePedestrianSound() {
        val next = if (state.pedestrianSound == 1) 0 else 1
        val valueLabel = if (next == 1) "вкл" else "выкл"
        beginVehicleWrite("AVAS", valueLabel)
        // Прямой ICM CarProp нам запрещён (CAR_VENDOR_EXTENSION). Пишем только через Landmark 0xA250.
        adapterBridge?.setAdapterValue(LandmarkSignals.FN_LIVE_ACOUSTICS, next, "AVAS") { ok ->
            viewModelScope.launch(Dispatchers.Main) {
                if (ok) {
                    state = state.copy(pedestrianSound = next)
                    finishVehicleWrite(ok = true, "AVAS", valueLabel)
                } else {
                    // запасной climate-путь сам покажет статус в строке
                    armClimate(LandmarkSignals.FN_LIVE_ACOUSTICS, next)
                }
            }
        } ?: run {
            armClimate(LandmarkSignals.FN_LIVE_ACOUSTICS, next)
        }
    }

    fun stepCabinTemp(driver: Boolean, delta: Float) {
        val both = state.hvacSync == 1
        val base = if (driver) state.cabinTempC else state.passengerTempC
        val next = stepHalfDegree(base, delta)
        val plus = delta > 0f
        if (both) {
            armClimate(LandmarkSignals.FN_HVAC_MAIN_TEMP, next, plus)
            armClimate(LandmarkSignals.FN_HVAC_PASSENGER, next, plus)
        } else if (driver) {
            armClimate(LandmarkSignals.FN_HVAC_MAIN_TEMP, next, plus)
        } else {
            armClimate(LandmarkSignals.FN_HVAC_PASSENGER, next, plus)
        }
    }

    private fun armClimate(id: Int, value: Number, plus: Boolean? = null) {
        climatePending[id] = value
        if (plus != null) tempNudges[id] = plus
        state = paintClimate(state, id, value)
        sendClimate(id, value)
    }

    private fun settleClimatePending(fromCar: DashState) {
        val done = climatePending.filter { (id, want) ->
            val have = readClimate(fromCar, id) ?: return@filter false
            kotlin.math.abs(have.toDouble() - want.toDouble()) < 0.26
        }.keys.toList()
        done.forEach {
            climatePending.remove(it)
            tempNudges.remove(it)
        }
    }

    private fun withClimatePending(dash: DashState): DashState {
        var out = dash
        climatePending.forEach { (id, value) -> out = paintClimate(out, id, value) }
        return out
    }

    private fun readClimate(dash: DashState, id: Int): Number? = when (id) {
        LandmarkSignals.FN_HVAC_MAIN_TEMP -> dash.cabinTempC
        LandmarkSignals.FN_HVAC_PASSENGER -> dash.passengerTempC
        LandmarkSignals.FN_HVAC_POWER -> dash.hvacPower
        LandmarkSignals.FN_HVAC_AC -> dash.hvacAc
        LandmarkSignals.FN_HVAC_AUTO -> dash.hvacAuto
        LandmarkSignals.FN_HVAC_ECO -> dash.hvacEco
        LandmarkSignals.FN_HVAC_SYNC -> dash.hvacSync
        LandmarkSignals.FN_HVAC_LOOP -> dash.hvacLoop
        LandmarkSignals.FN_HVAC_DEMIST -> dash.frontDemist
        LandmarkSignals.FN_MIRROR_HEAT -> dash.mirrorHeat
        LandmarkSignals.FN_HVAC_STRONG_VEN -> dash.hvacStrongVent
        LandmarkSignals.FN_HVAC_PTC -> dash.hvacPtc
        LandmarkSignals.FN_HVAC_AUTO_DEFROST -> dash.hvacAutoDefrost
        LandmarkSignals.FN_HVAC_BLOW -> dash.hvacBlowLevel
        LandmarkSignals.FN_HVAC_AIR_MODE -> dash.hvacAirMode
        LandmarkSignals.FN_SEAT_DRIVER -> dash.driverSeatHeat
        LandmarkSignals.FN_SEAT_PASSENGER -> dash.passengerSeatHeat
        LandmarkSignals.FN_SEAT_RL -> dash.rearLeftSeatHeat
        LandmarkSignals.FN_SEAT_RR -> dash.rearRightSeatHeat
        LandmarkSignals.FN_VENT_DRIVER -> dash.driverSeatVent
        LandmarkSignals.FN_VENT_PASSENGER -> dash.passengerSeatVent
        LandmarkSignals.FN_STEER_HEAT -> dash.steerHeat
        LandmarkSignals.FN_LIVE_ACOUSTICS -> dash.pedestrianSound
        else -> null
    }

    private fun paintClimate(dash: DashState, id: Int, value: Number): DashState {
        val n = value.toInt()
        val f = value.toFloat()
        return when (id) {
            LandmarkSignals.FN_HVAC_POWER -> dash.copy(hvacPower = n)
            LandmarkSignals.FN_HVAC_AC -> dash.copy(hvacAc = n)
            LandmarkSignals.FN_HVAC_AUTO -> dash.copy(hvacAuto = n)
            LandmarkSignals.FN_HVAC_ECO -> dash.copy(hvacEco = n)
            LandmarkSignals.FN_HVAC_SYNC -> dash.copy(hvacSync = n)
            LandmarkSignals.FN_HVAC_LOOP -> dash.copy(hvacLoop = n)
            LandmarkSignals.FN_HVAC_DEMIST -> dash.copy(frontDemist = n)
            LandmarkSignals.FN_MIRROR_HEAT -> dash.copy(mirrorHeat = n)
            LandmarkSignals.FN_HVAC_STRONG_VEN -> dash.copy(hvacStrongVent = n)
            LandmarkSignals.FN_HVAC_PTC -> dash.copy(hvacPtc = n)
            LandmarkSignals.FN_HVAC_AUTO_DEFROST -> dash.copy(hvacAutoDefrost = n)
            LandmarkSignals.FN_HVAC_BLOW -> dash.copy(hvacBlowLevel = n)
            LandmarkSignals.FN_HVAC_AIR_MODE -> dash.copy(hvacAirMode = n)
            LandmarkSignals.FN_SEAT_DRIVER -> dash.copy(driverSeatHeat = n)
            LandmarkSignals.FN_SEAT_PASSENGER -> dash.copy(passengerSeatHeat = n)
            LandmarkSignals.FN_SEAT_RL -> dash.copy(rearLeftSeatHeat = n)
            LandmarkSignals.FN_SEAT_RR -> dash.copy(rearRightSeatHeat = n)
            LandmarkSignals.FN_VENT_DRIVER -> dash.copy(driverSeatVent = n)
            LandmarkSignals.FN_VENT_PASSENGER -> dash.copy(passengerSeatVent = n)
            LandmarkSignals.FN_STEER_HEAT -> dash.copy(steerHeat = n)
            LandmarkSignals.FN_LIVE_ACOUSTICS -> dash.copy(pedestrianSound = n)
            LandmarkSignals.FN_HVAC_MAIN_TEMP -> dash.copy(cabinTempC = f)
            LandmarkSignals.FN_HVAC_PASSENGER -> dash.copy(passengerTempC = f)
            else -> dash
        }
    }

    private fun stepHalfDegree(current: Float?, delta: Float): Float {
        val base = current ?: 22f
        val stepped = kotlin.math.round((base + delta) * 2f) / 2f
        return stepped.coerceIn(16f, 30f)
    }

    private fun climateInt(id: Int): Int? = when (id) {
        LandmarkSignals.FN_HVAC_POWER -> state.hvacPower
        LandmarkSignals.FN_HVAC_AC -> state.hvacAc
        LandmarkSignals.FN_HVAC_AUTO -> state.hvacAuto
        LandmarkSignals.FN_HVAC_ECO -> state.hvacEco
        LandmarkSignals.FN_HVAC_SYNC -> state.hvacSync
        LandmarkSignals.FN_HVAC_LOOP -> state.hvacLoop
        LandmarkSignals.FN_HVAC_DEMIST -> state.frontDemist
        LandmarkSignals.FN_MIRROR_HEAT -> state.mirrorHeat
        LandmarkSignals.FN_HVAC_STRONG_VEN -> state.hvacStrongVent
        LandmarkSignals.FN_HVAC_PTC -> state.hvacPtc
        LandmarkSignals.FN_HVAC_AUTO_DEFROST -> state.hvacAutoDefrost
        LandmarkSignals.FN_HVAC_BLOW -> state.hvacBlowLevel
        LandmarkSignals.FN_HVAC_AIR_MODE -> state.hvacAirMode
        LandmarkSignals.FN_SEAT_DRIVER -> state.driverSeatHeat
        LandmarkSignals.FN_SEAT_PASSENGER -> state.passengerSeatHeat
        LandmarkSignals.FN_SEAT_RL -> state.rearLeftSeatHeat
        LandmarkSignals.FN_SEAT_RR -> state.rearRightSeatHeat
        LandmarkSignals.FN_VENT_DRIVER -> state.driverSeatVent
        LandmarkSignals.FN_VENT_PASSENGER -> state.passengerSeatVent
        LandmarkSignals.FN_STEER_HEAT -> state.steerHeat
        else -> null
    }

    private fun sendClimate(id: Int, value: Number) {
        val param = climateParamLabel(id)
        val valueLabel = climateValueLabel(id, value)
        beginVehicleWrite(param, valueLabel)
        val bridge = adapterBridge
        if (bridge == null) {
            climatePending.remove(id)
            tempNudges.remove(id)
            state = state.copy()
            finishVehicleWrite(ok = false, param, valueLabel, "нет адаптера")
            return
        }
        val label = "climate ${AdapterFunctions.name(id)}"
        // Климат часто отрабатывает, а readback врёт/отстаёт — не требуем совпадения.
        bridge.setAdapterValue(id, value, label, confirmReadback = false) { ok ->
            viewModelScope.launch(Dispatchers.Main) {
                if (!ok) {
                    climatePending.remove(id)
                    tempNudges.remove(id)
                    state = state.copy()
                }
                finishVehicleWrite(ok, param, valueLabel)
            }
        }
    }

    private fun climateParamLabel(id: Int): String = when (id) {
        LandmarkSignals.FN_HVAC_POWER -> "Климат"
        LandmarkSignals.FN_HVAC_AC -> "AC"
        LandmarkSignals.FN_HVAC_AUTO -> "Авто"
        LandmarkSignals.FN_HVAC_ECO -> "Эко"
        LandmarkSignals.FN_HVAC_SYNC -> "Синхрон"
        LandmarkSignals.FN_HVAC_LOOP -> "Рециркуляция"
        LandmarkSignals.FN_HVAC_DEMIST -> "Обдув стекла"
        LandmarkSignals.FN_MIRROR_HEAT -> "Зеркала"
        LandmarkSignals.FN_HVAC_STRONG_VEN -> "Сильный обдув"
        LandmarkSignals.FN_HVAC_PTC -> "PTC"
        LandmarkSignals.FN_HVAC_AUTO_DEFROST -> "Авто-разморозка"
        LandmarkSignals.FN_HVAC_BLOW -> "Обдув"
        LandmarkSignals.FN_HVAC_AIR_MODE -> "Направление"
        LandmarkSignals.FN_HVAC_MAIN_TEMP -> "Темп. водитель"
        LandmarkSignals.FN_HVAC_PASSENGER -> "Темп. пассажир"
        LandmarkSignals.FN_SEAT_DRIVER -> "Сиденье вод."
        LandmarkSignals.FN_SEAT_PASSENGER -> "Сиденье пасс."
        LandmarkSignals.FN_SEAT_RL -> "Сиденье зл."
        LandmarkSignals.FN_SEAT_RR -> "Сиденье зп."
        LandmarkSignals.FN_VENT_DRIVER -> "Вент. вод."
        LandmarkSignals.FN_VENT_PASSENGER -> "Вент. пасс."
        LandmarkSignals.FN_STEER_HEAT -> "Руль"
        LandmarkSignals.FN_LIVE_ACOUSTICS -> "AVAS"
        else -> AdapterFunctions.name(id)?.removePrefix("FUNCTION_") ?: "0x${id.toString(16)}"
    }

    private fun climateValueLabel(id: Int, value: Number): String = when (id) {
        LandmarkSignals.FN_HVAC_MAIN_TEMP, LandmarkSignals.FN_HVAC_PASSENGER ->
            "${"%.1f".format(value.toFloat())}°"
        LandmarkSignals.FN_HVAC_BLOW, LandmarkSignals.FN_HVAC_AIR_MODE,
        LandmarkSignals.FN_SEAT_DRIVER, LandmarkSignals.FN_SEAT_PASSENGER,
        LandmarkSignals.FN_SEAT_RL, LandmarkSignals.FN_SEAT_RR,
        LandmarkSignals.FN_VENT_DRIVER, LandmarkSignals.FN_VENT_PASSENGER,
        LandmarkSignals.FN_STEER_HEAT, LandmarkSignals.FN_HVAC_LOOP ->
            value.toInt().toString()
        else -> if (value.toInt() == 0) "выкл" else "вкл"
    }

    /**
     * Стоп зарядки: штатный пишет ICM_CHARGESTOPREQ 0x21400084 (write-only).
     * Параллельно — адаптер 0xA11F / 0xA04A без требования readback.
     */
    fun stopCharging(onDone: (Boolean) -> Unit) {
        val param = "Стоп зарядки"
        val valueLabel = "стоп"
        beginVehicleWrite(param, valueLabel)
        val bridge = adapterBridge
        val cap = capture
        if (bridge == null && cap == null) {
            finishVehicleWrite(ok = false, param, valueLabel, "нет адаптера")
            onDone(false)
            return
        }
        var adapterOk = false
        var carOk = false
        var left = listOfNotNull(bridge, cap).size
        fun finish() {
            if (--left > 0) return
            viewModelScope.launch(Dispatchers.Main) {
                val ok = adapterOk || carOk
                finishVehicleWrite(ok, param, valueLabel)
                onDone(ok)
            }
        }
        bridge?.stopCharging { ok ->
            adapterOk = ok
            finish()
        }
        cap?.setIntProperty(
            VhalOverlay.ID_ICM_CHARGE_STOP_REQ,
            1,
            "charge stop ICM",
        ) { ok ->
            carOk = ok
            finish()
        }
    }

    fun setChargePortLocked(locked: Boolean, onDone: (Boolean) -> Unit) {
        dispatchChargeWrite(
            "Лючок",
            if (locked) "закрыт" else "открыт",
            { bridge, done -> bridge.setChargePortLocked(locked, done) },
            onDone,
        )
    }

    fun setChargeAutoUnlock(on: Boolean, onDone: (Boolean) -> Unit) {
        dispatchChargeWrite(
            "Автооткрытие",
            if (on) "вкл" else "выкл",
            { bridge, done -> bridge.setChargeAutoUnlock(on, done) },
            onDone,
        )
    }

    fun setChargeCurrentLimit(code: Int, onDone: (Boolean) -> Unit) {
        val amps = acAmpFromCode(code)?.let { "$it А" } ?: "код $code"
        dispatchChargeWrite(
            "Лимит тока",
            amps,
            { bridge, done -> bridge.setChargeCurrentLimit(code, done) },
            onDone,
        )
    }

    fun setBookCharge(on: Boolean, onDone: (Boolean) -> Unit) {
        dispatchChargeWrite(
            "Отложенный заряд",
            if (on) "вкл" else "выкл",
            { bridge, done -> bridge.setBookCharge(on, done) },
            onDone,
        )
    }

    fun setChargePreheat(on: Boolean, onDone: (Boolean) -> Unit) {
        val ui = if (on) 1 else 0
        val bus = LandmarkSignals.chargePreheatToBus(on)
        val valueLabel = if (on) "вкл" else "выкл"
        beginVehicleWrite("Прогрев батареи", valueLabel)
        // Оптимистично в UI-полярности; на шину — инверсия (0 вкл / 1 выкл).
        state = state.copy(chargePreheatCode = ui)
        val bridge = adapterBridge
        val cap = capture
        if (bridge == null && cap == null) {
            finishVehicleWrite(ok = false, "Прогрев батареи", valueLabel, "нет адаптера")
            onDone(false)
            return
        }
        var adapterOk = false
        var carOk = false
        var left = listOfNotNull(bridge, cap).size
        fun finish() {
            if (--left > 0) return
            viewModelScope.launch(Dispatchers.Main) {
                val ok = adapterOk || carOk
                finishVehicleWrite(ok, "Прогрев батареи", valueLabel)
                onDone(ok)
            }
        }
        bridge?.setChargePreheat(on) { ok ->
            adapterOk = ok
            finish()
        }
        cap?.setIntProperty(
            VhalOverlay.ID_ICM_CHARGE_PREHEAT_REQ,
            bus,
            "charge preheat ICM",
        ) { ok ->
            carOk = ok
            finish()
        }
    }

    /**
     * Лючок бензобака: штатный пишет ICM_GASCAPOPENREQ 0x2140011e (write-only).
     * Параллельно — адаптер FUNCTION_GASCAP_OPEN_REQ 0xA1F4.
     */
    fun openFuelCap(onDone: (Boolean) -> Unit) {
        val param = "Лючок бензобака"
        val valueLabel = "открыть"
        beginVehicleWrite(param, valueLabel)
        val bridge = adapterBridge
        val cap = capture
        if (bridge == null && cap == null) {
            finishVehicleWrite(ok = false, param, valueLabel, "нет адаптера")
            onDone(false)
            return
        }
        var adapterOk = false
        var carOk = false
        var left = listOfNotNull(bridge, cap).size
        fun finish() {
            if (--left > 0) return
            viewModelScope.launch(Dispatchers.Main) {
                val ok = adapterOk || carOk
                finishVehicleWrite(ok, param, valueLabel)
                onDone(ok)
            }
        }
        bridge?.openFuelCap { ok ->
            adapterOk = ok
            finish()
        }
        cap?.setIntProperty(
            VhalOverlay.ID_ICM_GASCAP_OPEN_REQ,
            1,
            "fuel cap ICM",
        ) { ok ->
            carOk = ok
            finish()
        }
    }

    /**
     * Статус записи в машину — по центру верхней строки (часы / сеть / °C).
     * null = отправка, true = принято (зелёный, ~2.5 с), false = отказ.
     */
    var vehicleWriteNote by mutableStateOf("")
        private set
    var vehicleWriteOk by mutableStateOf<Boolean?>(null)
        private set
    private var vehicleWriteClearJob: Job? = null

    private fun beginVehicleWrite(param: String, value: String) {
        vehicleWriteClearJob?.cancel()
        vehicleWriteOk = null
        vehicleWriteNote = "$param → $value"
    }

    private fun finishVehicleWrite(
        ok: Boolean,
        param: String,
        value: String,
        failDetail: String? = null,
    ) {
        vehicleWriteClearJob?.cancel()
        vehicleWriteOk = ok
        vehicleWriteNote = if (ok) {
            "$param → $value"
        } else {
            "$param → $value · ${failDetail ?: "не приняла"}"
        }
        val hideAfter = if (ok) 2_500L else 4_000L
        vehicleWriteClearJob = viewModelScope.launch {
            delay(hideAfter)
            vehicleWriteNote = ""
            vehicleWriteOk = null
        }
    }

    /**
     * Рекуперация: штатный DriveMode пишет не 0xA02B, а FUNCTION_VCU_RGN_LEV_FB 0xA029
     * процентом: Слабая=20, Стандарт=50, Сильная=80, Ручная=сохранённый %.
     */
    fun setRecoveryLevel(code: Int) {
        if (code !in 0..3) return
        val intensity = when (code) {
            1 -> 20
            2 -> 50
            3 -> 80
            else -> state.recoveryManualPercent?.coerceIn(0, 100) ?: 50
        }
        val valueLabel = "${SignalLabels.recoveryLevel(code)} ($intensity%)"
        beginVehicleWrite("Рекуперация", valueLabel)
        val bridge = adapterBridge
        if (bridge == null) {
            finishVehicleWrite(ok = false, "Рекуперация", valueLabel, "нет адаптера")
            return
        }
        bridge.setAdapterValue(LandmarkSignals.FN_RECOVERY_MANUAL, intensity, "recovery intensity") { ok ->
            viewModelScope.launch(Dispatchers.Main) {
                if (ok) {
                    state = state.copy(
                        recoveryLevel = code,
                        recoveryManualPercent = intensity,
                    )
                }
                finishVehicleWrite(ok, "Рекуперация", valueLabel)
            }
        }
    }

    /**
     * Тип работы через FORCE_ELEC / FORCE_GEN (+ ENGERY_MODE).
     * 0 Электро → elec 1, gen 0; 1 Гибрид → оба 0; 2 Топливо → gen 1, elec 0.
     */
    fun setEnergyMode(code: Int) {
        if (code !in 0..2) return
        val valueLabel = SignalLabels.energyMode(code)
        beginVehicleWrite("Тип работы", valueLabel)
        val (elec, gen) = when (code) {
            0 -> 1 to 0
            2 -> 0 to 1
            else -> 0 to 0
        }
        val bridge = adapterBridge
        if (bridge == null) {
            finishVehicleWrite(ok = false, "Тип работы", valueLabel, "нет адаптера")
            return
        }
        bridge.setAdapterValue(LandmarkSignals.FN_FORCE_ELEC, elec, "force elec") {
            bridge.setAdapterValue(LandmarkSignals.FN_FORCE_GEN, gen, "force gen") { genOk ->
                bridge.setAdapterValue(LandmarkSignals.FN_ENGERY_MODE, code, "energy mode") { modeOk ->
                    viewModelScope.launch(Dispatchers.Main) {
                        val ok = genOk || modeOk || (code == 1 && elec == 0 && gen == 0)
                        if (ok) state = state.copy(energyModeCode = code)
                        finishVehicleWrite(ok, "Тип работы", valueLabel)
                    }
                }
            }
        }
    }

    private fun dispatchChargeWrite(
        param: String,
        value: String,
        call: (LandmarkAdapterBridge, (Boolean) -> Unit) -> Unit,
        onDone: (Boolean) -> Unit,
    ) {
        beginVehicleWrite(param, value)
        val bridge = adapterBridge
        if (bridge == null) {
            finishVehicleWrite(ok = false, param, value, "нет адаптера")
            onDone(false)
            return
        }
        call(bridge) { ok ->
            viewModelScope.launch(Dispatchers.Main) {
                finishVehicleWrite(ok, param, value)
                onDone(ok)
            }
        }
    }

    /** Последний лимит, который выставил пользователь. Прошивка иногда сбрасывает на 50%. */
    var preferredChargeLimit by mutableStateOf(
        prefs.getInt(KEY_PREFERRED_CHARGE_LIMIT, -1).takeIf { it in 50..100 },
    )
        private set
    private var lastForceLimitMs = 0L

    fun saveChargeLimit(percent: Int, onDone: (Boolean) -> Unit) {
        val target = percent.coerceIn(50, 100)
        preferredChargeLimit = target
        prefs.edit().putInt(KEY_PREFERRED_CHARGE_LIMIT, target).apply()
        val valueLabel = "$target%"
        beginVehicleWrite("Лимит заряда", valueLabel)
        val bridge = adapterBridge
        if (bridge == null) {
            finishVehicleWrite(ok = false, "Лимит заряда", valueLabel, "нет адаптера")
            onDone(false)
            return
        }
        lastForceLimitMs = System.currentTimeMillis()
        bridge.setChargeLimit(target) { ok ->
            viewModelScope.launch(Dispatchers.Main) {
                finishVehicleWrite(ok, "Лимит заряда", valueLabel)
                onDone(ok)
            }
        }
    }

    /** Если машина сбросила лимит (часто на 50%) — пишем обратно выбранный. */
    private fun enforcePreferredChargeLimit(dash: DashState) {
        val preferred = preferredChargeLimit ?: return
        val live = dash.chargeLimitPercent ?: return
        if (live == preferred) return
        val now = System.currentTimeMillis()
        if (now - lastForceLimitMs < 12_000L) return
        val bridge = adapterBridge ?: return
        lastForceLimitMs = now
        bridge.setChargeLimit(preferred) { ok ->
            viewModelScope.launch(Dispatchers.Main) {
                if (ok) {
                    telemetryStatus = "Лимит заряда вернул $preferred% (машина дала $live%)"
                }
            }
        }
    }

    fun probeChargeLimit() {
        adapterBridge?.probeChargeLimit()
            ?: run { telemetryStatus = "проверка лимита: адаптер ещё не запущен" }
    }

    fun startRecording(reason: String = "manual") {
        if (recording) return
        startVehicleCapture()
        recorder.setVehicleVin(VehicleIdentity.vin())
        val file = recorder.start(reason)
        recording = true
        recordingFileName = file.name
        refreshRecordingStats()
        telemetryStatus = "Запись идёт · ${file.name}"
        recStartedMs = System.currentTimeMillis()
        recOdo0 = state.odometerKm
        recTrip0 = state.tripKm
        recSoc0 = state.batterySoc
        recFuel0 = state.fuelLiters
        gps.start()

        sizeJob?.cancel()
        sizeJob = viewModelScope.launch {
            while (isActive && recording) {
                refreshRecordingStats()
                delay(1000)
            }
        }
    }

    private fun appendTripSummary() {
        val end = state
        val elapsed = (System.currentTimeMillis() - recStartedMs).coerceAtLeast(0L)
        val distance = when {
            recOdo0 != null && end.odometerKm != null -> (end.odometerKm - recOdo0!!).coerceAtLeast(0f)
            recTrip0 != null && end.tripKm != null -> (end.tripKm - recTrip0!!).coerceAtLeast(0f)
            else -> null
        }
        val hours = elapsed / 3_600_000f
        val avg = if (distance != null && hours > 0.01f) distance / hours else null
        val event = JSONObject()
            .put("type", "trip_summary")
            .put("elapsedMs", elapsed)
        fun put(key: String, value: Number?) {
            if (value != null) event.put(key, value)
        }
        put("distanceKm", distance)
        put("avgSpeedKmh", avg)
        put("odoStartKm", recOdo0)
        put("odoEndKm", end.odometerKm)
        put("tripStartKm", recTrip0)
        put("tripEndKm", end.tripKm)
        put("socStart", recSoc0)
        put("socEnd", end.batterySoc)
        put("fuelStartL", recFuel0)
        put("fuelEndL", end.fuelLiters)
        put("outdoorC", end.outdoorTempC)
        put("driveModeCode", end.driveModeCode)
        put("energyModeCode", end.energyModeCode)
        put("recoveryLevel", end.recoveryLevel)
        recorder.append(event, msg = "trip ${distance ?: "—"} км · ${avg ?: "—"} км/ч")
    }

    fun stopRecording(reason: String = "manual") {
        if (!recording) return
        appendTripSummary()
        gps.stop()
        recorder.stop(reason)
        recording = false
        refreshRecordingStats()
        telemetryStatus = "Запись остановлена · $recordingFileName · $recordingSizeLabel"
        sizeJob?.cancel()
        sizeJob = null
    }

    fun refreshRecordingStats() {
        val name = recorder.currentFile?.name.orEmpty()
        recordingSizeLabel = recorder.formatSize()
        recordingLines = recorder.lineCount
        if (recording && name.isNotBlank() && name != recordingFileName) {
            telemetryStatus = "Запись идёт · $name"
        }
        recordingFileName = name
        refreshFileList()
    }

    fun refreshFileList() {
        val files = recorder.listSessions()
        telemetryFiles = files
        val total = files.sumOf { it.bytes }.toDouble()
        telemetryTotalLabel = when {
            total < 1024 -> "${total.toInt()} Б"
            total < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f КБ", total / 1024.0)
            else -> String.format(java.util.Locale.US, "%.2f МБ", total / (1024.0 * 1024.0))
        }
    }

    fun deleteTelemetryFile(name: String) {
        val wasActive = recording && recordingFileName == name
        if (wasActive) {
            capture?.stop()
            capture = null
            sizeJob?.cancel()
            sizeJob = null
        }
        val ok = recorder.deleteSession(name, allowActive = wasActive)
        if (wasActive) {
            recording = false
            recordingFileName = ""
            recordingSizeLabel = "0 Б"
            recordingLines = 0L
        }
        refreshFileList()
        telemetryStatus = if (ok) {
            "Удалён $name · занято $telemetryTotalLabel"
        } else {
            "Не удалось удалить $name"
        }
    }

    fun deleteInactiveTelemetry() {
        val n = recorder.deleteInactiveSessions()
        refreshFileList()
        telemetryStatus = "Удалено старых файлов: $n · занято $telemetryTotalLabel"
    }

    fun deleteAllTelemetry() {
        if (recording) {
            capture?.stop()
            capture = null
            sizeJob?.cancel()
            sizeJob = null
            recording = false
        }
        val names = recorder.listSessions().map { it.name }
        var deleted = 0
        names.forEach { if (recorder.deleteSession(it, allowActive = true)) deleted++ }
        recordingFileName = ""
        recordingSizeLabel = "0 Б"
        recordingLines = 0L
        refreshFileList()
        telemetryStatus = "Удалено файлов: $deleted · занято $telemetryTotalLabel"
    }

    /** Отправляет jsonl сохранённого замера. В имя на сервере попадает название поездки. */
    internal suspend fun uploadMeasure(item: MeasureRecord): Boolean {
        val fileName = item.detail?.fileName
        if (fileName.isNullOrBlank()) {
            telemetryStatus = "У «${item.name}» нет файла записи"
            return false
        }
        return uploadTelemetryFile(fileName, tripName = item.name)
    }

    /** Отправляет один jsonl. Несколько файлов подряд сами не стартуют. */
    suspend fun uploadTelemetryFile(name: String, tripName: String? = null): Boolean {
        if (telemetryBusy) return false
        if (updateBaseUrl.isBlank()) {
            telemetryStatus = "Укажите URL сервера"
            return false
        }
        if (!canUseServerTraffic) {
            telemetryStatus = "Сеть не в списке разрешённых Wi‑Fi — отправка отложена"
            return false
        }
        val snapshot = recorder.prepareUpload(name)
        if (snapshot == null) {
            telemetryStatus = "Файл не найден: $name"
            return false
        }
        val (file, bytes) = snapshot
        telemetryBusy = true
        telemetryUploadingName = file.name
        val label = tripName?.takeIf { it.isNotBlank() } ?: file.name
        telemetryStatus = "Отправляю $label (${bytesLabel(bytes)})…"
        return try {
            when (
                val result = TelemetryUploader.upload(
                    getApplication(),
                    updateBaseUrl,
                    file,
                    bytes,
                    tripName = tripName,
                    vin = recorder.currentVin() ?: VehicleIdentity.vin() ?: vinFromSessionFile(file),
                    onTraffic = { tx, rx -> noteTraffic(tx, rx) },
                )
            ) {
                is TelemetryUploadResult.Ok -> {
                    telemetryStatus = "Отправлено: ${result.saved} (${result.size} байт)"
                    true
                }
                is TelemetryUploadResult.Error -> {
                    telemetryStatus = "Ошибка отправки: ${result.message}"
                    false
                }
            }
        } finally {
            telemetryBusy = false
            telemetryUploadingName = ""
            refreshRecordingStats()
        }
    }

    /** VIN из первой строки session_start / vehicle_vin уже записанного jsonl. */
    private fun vinFromSessionFile(file: java.io.File): String? {
        return runCatching {
            file.bufferedReader().useLines { lines ->
                lines.take(40).forEach { line ->
                    val o = org.json.JSONObject(line)
                    when (o.optString("type")) {
                        "session_start", "session_resume", "vehicle_vin" -> {
                            val v = VehicleIdentity.normalize(o.optString("vin").ifBlank { null })
                            if (v != null) return@runCatching v
                        }
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun bytesLabel(bytes: Long): String {
        val n = bytes.toDouble()
        return when {
            n < 1024 -> "${n.toInt()} Б"
            n < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f КБ", n / 1024.0)
            else -> String.format(java.util.Locale.US, "%.2f МБ", n / (1024.0 * 1024.0))
        }
    }

    suspend fun checkForUpdate(): AppUpdateResult {
        val base = updateBaseUrl
        if (base.isBlank()) {
            updateStatus = "Укажите адрес сервера обновлений"
            return AppUpdateResult.NoServer
        }
        if (!canUseServerTraffic) {
            updateStatus = "Сеть не разрешена для трафика обновлений"
            return AppUpdateResult.Error("Wi‑Fi не в списке разрешённых")
        }
        updateBusy = true
        updateStatus = "Проверяю обновления…"
        return try {
            val result = withContext(Dispatchers.IO) {
                AppUpdater.check(getApplication(), base) { tx, rx -> noteTraffic(tx, rx) }
            }
            updateStatus = when (result) {
                is AppUpdateResult.UpToDate -> "Установлена актуальная версия ${result.currentName}"
                is AppUpdateResult.Available -> "Доступна ${result.manifest.versionName}"
                is AppUpdateResult.NoServer -> "Укажите адрес сервера обновлений"
                is AppUpdateResult.Error -> "Ошибка: ${result.message}"
            }
            result
        } finally {
            updateBusy = false
        }
    }

    suspend fun downloadAndInstall(manifest: UpdateManifest): AppUpdateResult {
        if (!canUseServerTraffic) {
            updateStatus = "Сеть не разрешена для скачивания"
            return AppUpdateResult.Error("Wi‑Fi не в списке разрешённых")
        }
        updateBusy = true
        updateStatus = "Скачиваю ${manifest.versionName}…"
        return try {
            val result = AppUpdater.downloadAndInstall(getApplication(), manifest) { tx, rx ->
                noteTraffic(tx, rx)
            }
            updateStatus = when (result) {
                is AppUpdateResult.Available -> "Готово к установке ${manifest.versionName}"
                is AppUpdateResult.Error -> "Ошибка: ${result.message}"
                else -> updateStatus
            }
            result
        } finally {
            updateBusy = false
        }
    }

    override fun onCleared() {
        haJob?.cancel()
        wifiJob?.cancel()
        stopRecording("viewmodel_cleared")
        stopReplayLoop()
        phoneLink?.stop()
        phoneLink = null
        capture?.stop()
        capture = null
        adapterBridge?.stop()
        adapterBridge = null
        adapterOnline = false
        super.onCleared()
    }

    companion object {
        private const val PREFS = "icar_dash"
        private const val KEY_UPDATE_URL = "update_base_url"
        private const val KEY_HA_URL = "ha_url"
        private const val KEY_HA_TOKEN = "ha_token"
        private const val KEY_HOME_SSID = "home_ssid"
        private const val KEY_TRUSTED_SSID = "trusted_ssid"
        private const val KEY_SMART_HOME = "smart_home"
        private const val KEY_HA_PUBLISH = "ha_publish"
        private const val KEY_POLL = "poll_seconds"
        private const val KEY_AUTO_RECORD = "auto_record"
        private const val KEY_ALLOWED_WIFI = "allowed_wifi"
        private const val KEY_HOME_CARDS = "home_ha_cards"
        private const val KEY_MEASURE_ON = "measure_on"
        private const val KEY_MEASURE_ODO = "measure_odo"
        private const val KEY_MEASURE_FUEL = "measure_fuel"
        private const val KEY_MEASURE_SOC = "measure_soc"
        private const val KEY_MEASURE_AT = "measure_at"
        private const val KEY_MEASURE_KM = "measure_km"
        private const val KEY_MEASURE_EV_KM = "measure_ev_km"
        private const val KEY_MEASURE_ICE_KM = "measure_ice_km"
        private const val KEY_MEASURE_SPLIT_ODO = "measure_split_odo"
        private const val KEY_MEASURE_MOVE_MS = "measure_move_ms"
        private const val KEY_MEASURE_BATTERY = "measure_battery"
        private const val KEY_MEASURE_FUEL_USED = "measure_fuel_used"
        private const val KEY_MEASURE_CHARGING = "measure_charging"
        private const val KEY_MEASURE_REFUELED = "measure_refueled"
        private const val KEY_MEASURE_SHARES = "measure_shares"
        private const val KEY_MEASURES = "saved_measures"
        private const val KEY_TRIP_TALLY = "trip_tally"
        private const val KEY_MEASURE_FILE = "measure_file"
        private const val MAX_MEASURES = 25
        private const val KEY_BODY_INDEX = "body_index"
        private const val KEY_CHARGE_DAYS = "charge_days"
        private const val KEY_PREFERRED_CHARGE_LIMIT = "preferred_charge_limit"
        private const val KEY_INTERIOR_INDEX = "interior_index"
        private const val KEY_PLATE = "plate"
        private const val KEY_PHONE_KEY = "phone_link_key"
        const val MAX_HOME_CARDS = 6
        /** switch.light — прожектор «Улица» на дашборде HA, свет над парковкой. */
        const val PARKING_LIGHT_ID = "switch.light"
        /** Подставьте свой IP при смене сети; в UI можно изменить. */
        const val DEFAULT_SERVER = "http://192.168.68.108:8765"

        private fun loadAllowedSsids(prefs: android.content.SharedPreferences): Set<String> =
            prefs.getStringSet(KEY_ALLOWED_WIFI, emptySet())?.toSet().orEmpty()

        private fun loadHomeCards(prefs: android.content.SharedPreferences): List<String> =
            prefs.getString(KEY_HOME_CARDS, "")
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                ?.take(MAX_HOME_CARDS)
                .orEmpty()

        private fun currentClock(): String =
            java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    }
}

internal fun derivedBatteryKwh(soc: Float?, packKwh: Float = DashState.PackKwhFallback): Float? =
    soc?.let { (packKwh * it / 100f).let { v -> (v * 10f).roundToInt() / 10f } }
