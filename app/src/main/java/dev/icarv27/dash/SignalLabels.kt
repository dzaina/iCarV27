package dev.icarv27.dash

/**
 * Подписи только для кодов, которые водитель подтвердил на машине 18 ноября 2026.
 * Неизвестный код остаётся «код N», без догадки.
 */
object SignalLabels {
    /** Справочник для выбора на Состоянии. */
    val energyModeChoices: List<Pair<Int, String>> = listOf(
        0 to "Электро",
        1 to "Гибрид",
        2 to "Топливо",
    )

    fun energyMode(code: Int?): String = when (code) {
        null -> EmptyMark
        0 -> "Электро"
        1 -> "Гибрид"
        2 -> "Топливо"
        else -> "код $code"
    }

    /**
     * FUNCTION_ENERGY_RECOVERY_LEVEL 0xA02B.
     * Подтверждено на голове 20.11.2026. Ручная: ползунок 0…100 — FUNCTION_VCU_RGN_LEV_FB 0xA029.
     */
    val recoveryLevelChoices: List<Pair<Int, String>> = listOf(
        3 to "Сильная",
        1 to "Слабая",
        2 to "Стандарт",
        0 to "Ручная",
    )

    fun recoveryLevel(code: Int?, manualPercent: Int? = null): String = when (code) {
        null -> EmptyMark
        0 -> manualPercent?.let { "Ручная · $it %" } ?: "Ручная"
        1 -> "Слабая"
        2 -> "Стандарт"
        3 -> "Сильная"
        else -> "код $code"
    }

    /** FUNCTION_CHARGE_STATUS 0xA078. */
    fun chargeStatus(code: Int?): String = when (code) {
        null -> EmptyMark
        0 -> "нет"
        2 -> "подготовка"
        3 -> "идёт"
        4 -> "завершена"
        else -> "код $code"
    }

    fun onOff(code: Int?): String = when (code) {
        null -> EmptyMark
        0 -> "выкл"
        1 -> "вкл"
        else -> "код $code"
    }

    /** FUNCTION_HVAC_LOOP 0xA056. */
    fun hvacLoop(code: Int?): String = when (code) {
        null -> EmptyMark
        1 -> "салон"
        2 -> "улица"
        3 -> "авто"
        else -> "код $code"
    }

    /** FUNCTION_HVAC_AIR_MODE 0xA052. */
    fun hvacAir(code: Int?): String = when (code) {
        null -> EmptyMark
        0 -> "без ног"
        1 -> "лицо"
        2 -> "ноги"
        4 -> "стекло"
        6 -> "ветер"
        else -> "код $code"
    }

    /** Подогрев и вентиляция: 0 выкл, 1–3 интенсивность. */
    fun level(code: Int?): String = when (code) {
        null -> EmptyMark
        0 -> "выкл"
        in 1..3 -> code.toString()
        else -> "код $code"
    }
}
