"""Читаемый разбор jsonl, который голова прислала на сервер."""

from __future__ import annotations

import json
from pathlib import Path
from urllib.parse import quote, urlencode

# Имена, которые приложение уже умеет читать. Если их нет в файле — это дырка записи.
APP_SIGNALS = (
    "FUNCTION_SOC",
    "FUNCTION_EBS_SOC",
    "FUNCTION_VCU_DST_EV",
    "FUNCTION_STANDARD_ENDURANCE",
    "FUNCTION_DYNA_ENDURANCE",
    "FUNCTION_DRVRANGEBSNEDC_EV",
    "FUNCTION_DRVRANGEBSNEDC_OIL",
    "FUNCTION_DRVRANGEBSNEDC_SUM",
    "FUNCTION_DRVRANGEBSCLTC_EV",
    "FUNCTION_DRVRANGEBSWLTC_EV",
    "FUNCTION_DRVRANGEBSWLTC_OIL",
    "FUNCTION_DRVRANGEBSWLTC_SUM",
    "FUNCTION_REMAIN_OIL",
    "FUNCTION_REMAIN_OIL_L",
    "FUNCTION_FUEL_CHARGE",
    "FUNCTION_MCU_FUEL_PERCENT",
    "FUNCTION_CURRENT_GEAR",
    "FUNCTION_N_DISPLAY_GEAR",
    "FUNCTION_DISP_TOTDST",
    "FUNCTION_REMAIN_MILEAGE_SUM",
    "FUNCTION_REMAIN_MILEAGE_OIL",
    "FUNCTION_SINCE_START_ODOMETER_ELEC",
    "FUNCTION_TRIP_A_ODOMETER_ELEC",
    "FUNCTION_OUT_TEMP",
    "FUNCTION_HVAC_MAIN_TEMP",
    "FUNCTION_ENGINE_COOLANT_TEMPERTURE",
    "FUNCTION_BMS4_N_CMA_TEMP_MAX",
    "FUNCTION_ENGINE_SPEED",
    "FUNCTION_INSTANT_POWER_DISPLAY",
    "FUNCTION_FMCU2_F_BDERNTEMP",
    "FUNCTION_RMCU2_F_BDERNTEMP",
    "FUNCTION_FMCU2_F_BDERNMOTTEMP",
    "FUNCTION_RMCU2_F_BDERNMOTTEMP",
    "FUNCTION_CHARGE_POWER_CONSUMPTION",
    "FUNCTION_CHARGE_STATUS",
    "FUNCTION_AC_CHARGER_CONNECT_STATUS",
    "FUNCTION_DC_CHARGER_CONNECT_STATUS",
    "FUNCTION_AC_VOLTAGE_INPUT_VALUE",
    "FUNCTION_CHARGE_ELECTRICITY_SLOW",
    "FUNCTION_TPMS_FL_PRESSURE",
    "FUNCTION_TPMS_FR_PRESSURE",
    "FUNCTION_TPMS_RL_PRESSURE",
    "FUNCTION_TPMS_RR_PRESSURE",
    "FUNCTION_TPMS_FL_TEMP",
    "FUNCTION_TPMS_FR_TEMP",
    "FUNCTION_TPMS_RL_TEMP",
    "FUNCTION_TPMS_RR_TEMP",
)

TITLES = {
    "FUNCTION_SOC": "Заряд тяговой батареи, %",
    "FUNCTION_EBS_SOC": "АКБ 12 В, %",
    "FUNCTION_VCU_DST_EV": "Счётчик VCU, км",
    "FUNCTION_STANDARD_ENDURANCE": "Запас хода STANDARD, км",
    "FUNCTION_DYNA_ENDURANCE": "Динамический запас хода, км",
    "FUNCTION_DRVRANGEBSNEDC_EV": "Запас хода NEDC, электро, км",
    "FUNCTION_DRVRANGEBSNEDC_OIL": "Запас хода NEDC, бензин, км",
    "FUNCTION_DRVRANGEBSNEDC_SUM": "Запас хода NEDC, сумма, км",
    "FUNCTION_DRVRANGEBSCLTC_EV": "Запас хода CLTC, электро, км",
    "FUNCTION_DRVRANGEBSWLTC_EV": "Запас хода WLTC, электро, км",
    "FUNCTION_DRVRANGEBSWLTC_OIL": "Запас хода WLTC, бензин, км",
    "FUNCTION_DRVRANGEBSWLTC_SUM": "Запас хода WLTC, сумма, км",
    "FUNCTION_REMAIN_OIL": "Бензин, %",
    "FUNCTION_REMAIN_OIL_L": "Бензин, л",
    "FUNCTION_FUEL_CHARGE": "Заправка",
    "FUNCTION_MCU_FUEL_PERCENT": "Бензин с MCU, %",
    "FUNCTION_CURRENT_GEAR": "Передача, код",
    "FUNCTION_N_DISPLAY_GEAR": "Передача на экране",
    "FUNCTION_DISP_TOTDST": "Одометр, км",
    "FUNCTION_REMAIN_MILEAGE_SUM": "Остаток хода, сумма",
    "FUNCTION_REMAIN_MILEAGE_OIL": "Остаток хода, бензин",
    "FUNCTION_SINCE_START_ODOMETER_ELEC": "Пробег с запуска, км",
    "FUNCTION_TRIP_A_ODOMETER_ELEC": "Счётчик Trip A, км",
    "FUNCTION_OUT_TEMP": "Температура за бортом, °C",
    "FUNCTION_HVAC_MAIN_TEMP": "Установка климата, °C",
    "FUNCTION_ENGINE_COOLANT_TEMPERTURE": "Охлаждающая жидкость ДВС, °C",
    "FUNCTION_BMS4_N_CMA_TEMP_MAX": "Макс. температура батареи, °C",
    "FUNCTION_ENGINE_SPEED": "Обороты ДВС",
    "FUNCTION_INSTANT_POWER_DISPLAY": "Мгновенная мощность",
    "FUNCTION_FMCU2_F_BDERNTEMP": "Инвертор передний, °C",
    "FUNCTION_RMCU2_F_BDERNTEMP": "Инвертор задний, °C",
    "FUNCTION_FMCU2_F_BDERNMOTTEMP": "Мотор передний, °C",
    "FUNCTION_RMCU2_F_BDERNMOTTEMP": "Мотор задний, °C",
    "FUNCTION_CHARGE_POWER_CONSUMPTION": "Поток батареи",
    "FUNCTION_CHARGE_STATUS": "Статус зарядки",
    "FUNCTION_AC_CHARGER_CONNECT_STATUS": "Кабель AC",
    "FUNCTION_DC_CHARGER_CONNECT_STATUS": "Кабель DC",
    "FUNCTION_AC_VOLTAGE_INPUT_VALUE": "Напряжение AC, В",
    "FUNCTION_CHARGE_ELECTRICITY_SLOW": "Ток медленной зарядки, А",
    "FUNCTION_TPMS_FL_PRESSURE": "Давление переднее левое",
    "FUNCTION_TPMS_FR_PRESSURE": "Давление переднее правое",
    "FUNCTION_TPMS_RL_PRESSURE": "Давление заднее левое",
    "FUNCTION_TPMS_RR_PRESSURE": "Давление заднее правое",
    "FUNCTION_TPMS_FL_TEMP": "Температура шины передней левой, °C",
    "FUNCTION_TPMS_FR_TEMP": "Температура шины передней правой, °C",
    "FUNCTION_TPMS_RL_TEMP": "Температура шины задней левой, °C",
    "FUNCTION_TPMS_RR_TEMP": "Температура шины задней правой, °C",
    "PERF_VEHICLE_SPEED": "Скорость",
    "GEAR_SELECTION": "Выбранная передача",
    "CURRENT_GEAR": "Текущая передача VHAL",
    "PARKING_BRAKE_ON": "Стояночный тормоз",
    "IGNITION_STATE": "Зажигание",
    "FUEL_LEVEL": "Уровень бензина VHAL",
    "RANGE_REMAINING": "Запас хода VHAL",
    "EV_BATTERY_LEVEL": "Заряд батареи VHAL",
    "ENGINE_RPM": "Обороты ДВС VHAL",
    "ENGINE_COOLANT_TEMP": "ОЖ ДВС VHAL",
    "PERF_ODOMETER": "Одометр VHAL",
    "ENV_OUTSIDE_TEMPERATURE": "Температура за бортом VHAL",
    "HVAC_TEMPERATURE_CURRENT": "Температура в салоне VHAL",
}

DASH_RU = {
    "mode": "Режим экрана",
    "gear": "Передача на экране",
    "batterySoc": "Заряд на экране, %",
    "batteryKwh": "Энергия на экране, кВт·ч",
    "batteryRangeKm": "Запас хода электро, км",
    "fuelLiters": "Бензин, л",
    "fuelPercent": "Бензин, %",
    "fuelRangeKm": "Запас хода бензин, км",
    "totalRangeKm": "Запас хода сумма, км",
    "chargeKw": "Мощность зарядки, кВт",
    "chargeCurrentA": "Ток зарядки, А",
    "chargeVoltageV": "Напряжение зарядки, В",
    "chargeMinutesLeft": "Минуты до конца зарядки",
    "chargeLimitPercent": "Лимит заряда, %",
    "chargeStatus": "Статус зарядки",
    "outdoorTempC": "Температура за бортом, °C",
    "cabinTempC": "Климат на экране, °C",
    "cabinHeatOn": "Обогрев салона",
    "generationKw": "Генерация ДВС, кВт",
    "consumptionKw": "Расход, кВт",
    "regenKw": "Рекуперация, кВт",
    "batteryKw": "Мощность батареи, кВт",
    "batteryTempMin": "Мин. температура батареи",
    "batteryTempAvg": "Средняя температура батареи",
    "batteryTempMax": "Макс. температура батареи",
    "iceTempC": "ОЖ ДВС на экране, °C",
    "iceRpm": "Обороты ДВС",
    "motorFrontTempC": "Мотор передний, °C",
    "motorRearTempC": "Мотор задний, °C",
    "motorFrontRpm": "Обороты переднего мотора",
    "motorRearRpm": "Обороты заднего мотора",
    "generatorTempC": "Температура генератора",
    "odometerKm": "Одометр, км",
    "tripKm": "Пробег с запуска, км",
    "online": "Связь с адаптером",
}

GROUP_ORDER = ("Ход", "Энергия", "Климат", "Шины", "Моторы", "VHAL", "Адаптер", "Прочее")

SKIP_DASH = {"type", "ts", "time", "timeUtc", "elapsedMs", "seq", "msg", "reason", "tpms", "vehicleMake", "vehicleModel", "vehicleLinkNote", "sandboxVhal"}


def esc(value: str) -> str:
    return (
        value.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace('"', "&quot;")
    )


def _num(value):
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return None
    return float(value)


def _trim(value: float) -> str:
    if value.is_integer():
        return str(int(value))
    return f"{value:.3f}".rstrip("0").rstrip(".")


def _gear(value) -> str | None:
    number = _num(value)
    if number is None:
        return None
    raw = int(number)
    if raw in (0, 1):
        return "P"
    if raw == 2:
        return "R"
    if raw == 3:
        return "N"
    if raw == 4:
        return "D"
    if raw & 0x4:
        return "P"
    if raw & 0x2:
        return "R"
    if raw & 0x1:
        return "N"
    if raw & 0x8:
        return "D"
    return None


def format_value(name: str, value) -> str:
    if value is None:
        return "—"
    if isinstance(value, bool):
        return "да" if value else "нет"
    upper = name.upper()
    number = _num(value)
    if number is not None and "TPMS" in upper and "PRESSURE" in upper:
        if number >= 65535 or number < 0:
            return "нет датчика"
        if number > 20:
            return f"{number / 100:.2f} бар"
    if "GEAR" in upper:
        gear = _gear(value)
        if gear and number is not None:
            return f"{gear} · код {_trim(number)}"
    if number is not None:
        return _trim(number)
    if isinstance(value, (dict, list)):
        return json.dumps(value, ensure_ascii=False)[:160]
    return str(value)


def group_of(name: str, source: str) -> str:
    upper = name.upper()
    if "TPMS" in upper or "TIRE" in upper:
        return "Шины"
    if "MCU" in upper or "MOT" in upper:
        return "Моторы"
    if "ENGINE" in upper or "COOLANT" in upper or "RPM" in upper:
        return "Ход"
    if "HVAC" in upper or "OUT_TEMP" in upper or "TEMPERATURE" in upper or upper.endswith("_TEMP"):
        return "Климат"
    if any(token in upper for token in ("SOC", "CHARGE", "ENDURANCE", "RANGE", "FUEL", "OIL", "BMS", "POWER", "BATTERY")):
        return "Энергия"
    if any(token in upper for token in ("GEAR", "SPEED", "ODO", "DRV", "DST")):
        return "Ход"
    if source == "car_property":
        return "VHAL"
    if source == "adapter":
        return "Адаптер"
    return "Прочее"


def title_of(name: str) -> str:
    return TITLES.get(name) or name or "без имени"


class _Signal:
    def __init__(self, name: str, source: str, id_hex: str, area: int):
        self.name = name
        self.source = source
        self.id_hex = id_hex
        self.area = area
        self.updates = 0
        self.first = None
        self.last = None
        self.prev = None
        self.min = None
        self.max = None
        self.invalid = 0
        self.first_time = ""
        self.last_time = ""

    def add(self, value, prev, when: str) -> None:
        self.updates += 1
        if self.updates == 1:
            self.first = value
            self.first_time = when
        self.prev = prev
        self.last = value
        self.last_time = when
        number = _num(value)
        if number is not None and number >= 65535:
            self.invalid += 1
        elif number is not None:
            self.min = number if self.min is None else min(self.min, number)
            self.max = number if self.max is None else max(self.max, number)

    @property
    def group(self) -> str:
        return group_of(self.name, self.source)


def _clock(stamp: str) -> str:
    if "T" in stamp:
        return stamp.split("T", 1)[1][:8]
    return stamp


def _duration(t0, t1) -> str:
    if not isinstance(t0, (int, float)) or not isinstance(t1, (int, float)) or t1 < t0:
        return ""
    seconds = int((t1 - t0) / 1000)
    minutes, sec = divmod(seconds, 60)
    hours, minutes = divmod(minutes, 60)
    if hours:
        return f"{hours} ч {minutes} мин"
    if minutes:
        return f"{minutes} мин {sec} с"
    return f"{sec} с"


def parse_file(path: Path) -> dict:
    signals: dict[tuple, _Signal] = {}
    changes: list[dict] = []
    session = {}
    probes: list[str] = []
    declared: dict[str, dict] = {}
    dash_seen: dict[str, int] = {}
    dash_filled: dict[str, int] = {}
    last_dash: dict | None = None
    first_ts = None
    last_ts = None
    lines = 0
    broken = 0

    def signal_for(name: str, source: str, id_hex: str, area: int) -> _Signal:
        key = (source, name or id_hex, area)
        found = signals.get(key)
        if found is None:
            found = _Signal(name or id_hex or "?", source, id_hex, area)
            signals[key] = found
        elif id_hex and not found.id_hex:
            found.id_hex = id_hex
        return found

    with path.open(encoding="utf-8", errors="replace") as handle:
        for raw in handle:
            raw = raw.strip()
            if not raw:
                continue
            lines += 1
            try:
                item = json.loads(raw)
            except json.JSONDecodeError:
                broken += 1
                continue
            kind = item.get("type")
            when = str(item.get("time") or "")
            ts = item.get("ts")
            if isinstance(ts, (int, float)):
                first_ts = ts if first_ts is None else min(first_ts, ts)
                last_ts = ts if last_ts is None else max(last_ts, ts)
            if kind == "session_start":
                session = item
            elif kind == "probe":
                probes.append(str(item.get("message") or item.get("msg") or ""))
            elif kind == "property_list":
                for prop in item.get("properties") or []:
                    if isinstance(prop, dict):
                        declared[str(prop.get("idHex") or prop.get("id") or "")] = prop
            elif kind == "prop":
                name = str(item.get("name") or "")
                source = str(item.get("source") or "")
                id_hex = str(item.get("idHex") or "")
                area = int(item.get("area") or 0)
                value = item.get("value")
                prev = item.get("prev")
                sig = signal_for(name or id_hex, source, id_hex, area)
                sig.add(value, prev, when)
                changes.append(
                    {
                        "time": _clock(when),
                        "title": title_of(sig.name),
                        "name": sig.name,
                        "id_hex": id_hex,
                        "prev": format_value(sig.name, prev) if "prev" in item else "—",
                        "value": format_value(sig.name, value),
                        "source": "адаптер" if source == "adapter" else "VHAL" if source == "car_property" else source or "?",
                    }
                )
            elif kind == "adapter_snapshot":
                meta = item.get("meta") if isinstance(item.get("meta"), dict) else {}
                values = item.get("values") if isinstance(item.get("values"), dict) else {}
                hex_by_name = {}
                for entry in meta.values():
                    if isinstance(entry, dict) and entry.get("name"):
                        hex_by_name[str(entry["name"])] = str(entry.get("idHex") or "")
                for name, value in values.items():
                    key = ("adapter", str(name), 0)
                    if key in signals:
                        continue
                    sig = signal_for(str(name), "adapter", hex_by_name.get(str(name), ""), 0)
                    sig.add(value, None, when)
            elif kind == "dash_snapshot":
                last_dash = item
                for key, value in item.items():
                    if key in SKIP_DASH:
                        continue
                    dash_seen[key] = dash_seen.get(key, 0) + 1
                    if value is not None:
                        dash_filled[key] = dash_filled.get(key, 0) + 1

    return {
        "signals": list(signals.values()),
        "changes": changes,
        "session": session,
        "probes": probes,
        "declared": declared,
        "dash_seen": dash_seen,
        "dash_filled": dash_filled,
        "last_dash": last_dash,
        "first_ts": first_ts,
        "last_ts": last_ts,
        "lines": lines,
        "broken": broken,
    }


def _range_text(sig: _Signal) -> str:
    if sig.min is None or sig.max is None or sig.min == sig.max:
        return ""
    return f"от {format_value(sig.name, sig.min)} до {format_value(sig.name, sig.max)}"


def telemetry_page(path: Path, name: str, query: str, group: str, show_changes: bool) -> bytes:
    parsed = parse_file(path)
    signals: list[_Signal] = parsed["signals"]
    names = {sig.name for sig in signals}
    missing = [item for item in APP_SIGNALS if item not in names]
    empty_dash = [
        key
        for key, count in parsed["dash_seen"].items()
        if parsed["dash_filled"].get(key, 0) == 0
    ]
    groups = ["Все"]
    for item in GROUP_ORDER:
        if any(sig.group == item for sig in signals):
            groups.append(item)
    needle = query.strip().lower()
    shown = signals
    if group and group != "Все":
        shown = [sig for sig in shown if sig.group == group]
    if needle:
        shown = [
            sig
            for sig in shown
            if needle in sig.name.lower()
            or needle in title_of(sig.name).lower()
            or needle in sig.id_hex.lower()
            or needle in format_value(sig.name, sig.last).lower()
        ]
    shown.sort(key=lambda sig: (GROUP_ORDER.index(sig.group) if sig.group in GROUP_ORDER else 99, title_of(sig.name)))

    session = parsed["session"]
    start = _clock(str(session.get("time") or ""))
    end = _clock(str(signals and max((sig.last_time for sig in signals), default="") or ""))
    span = _duration(parsed["first_ts"], parsed["last_ts"])
    device = " · ".join(
        part
        for part in (
            str(session.get("model") or ""),
            f"приложение {session['appVersion']}" if session.get("appVersion") else "",
            str(session.get("tz") or ""),
        )
        if part
    )
    meta_bits = [
        f"{parsed['lines']} строк",
        f"{len(signals)} сигналов",
        f"{len(parsed['changes'])} изменений",
    ]
    if span:
        meta_bits.insert(0, span)
    if start or end:
        meta_bits.insert(0, f"{start}–{end}".strip("–"))
    if parsed["broken"]:
        meta_bits.append(f"битых строк {parsed['broken']}")

    def link(next_group: str, changes: bool) -> str:
        params = {"view": "1", "group": next_group, "q": query}
        if changes:
            params["changes"] = "1"
        return "/telemetry/" + quote(name) + "?" + urlencode(params)

    chips = []
    for item in groups:
        kind = "chip on" if item == (group or "Все") else "chip"
        chips.append(f"<a class='{kind}' href='{esc(link(item, show_changes))}'>{esc(item)}</a>")

    cards = []
    for sig in shown:
        source = "адаптер" if sig.source == "adapter" else "VHAL" if sig.source == "car_property" else sig.source or "?"
        code = " · ".join(part for part in (sig.name, sig.id_hex, source, f"зона {sig.area}" if sig.area else "") if part)
        span_txt = _range_text(sig)
        times = f"{_clock(sig.first_time)}–{_clock(sig.last_time)}".strip("–")
        line = " · ".join(
            part
            for part in (
                f"последнее {format_value(sig.name, sig.last)}",
                span_txt,
                f"{sig.updates} раз",
                "был обрыв датчика" if sig.invalid else "",
                times,
            )
            if part
        )
        cards.append(
            "<article class='row'><div><b>"
            + esc(title_of(sig.name))
            + "</b><div class='mono muted'>"
            + esc(code)
            + "</div><div>"
            + esc(line)
            + "</div></div><span class='acc'>"
            + esc(sig.group)
            + "</span></article>"
        )

    missing_html = ""
    if missing:
        pills = "".join(f"<span class='miss'>{esc(title_of(item))}<br/><span class='mono'>{esc(item)}</span></span>" for item in missing)
        missing_html = f"<h2>Программа это уже читает, в файле не было</h2><div class='misses'>{pills}</div>"

    empty_html = ""
    if empty_dash:
        pills = "".join(
            f"<span class='miss'>{esc(DASH_RU.get(key, key))}</span>" for key in empty_dash
        )
        empty_html = (
            "<h2>Поля экрана так и остались пустыми</h2>"
            "<p class='muted'>Это уже посчитанный снимок приложения внутри файла, не сырой сигнал.</p>"
            f"<div class='misses'>{pills}</div>"
        )

    change_html = ""
    if show_changes:
        recent = parsed["changes"][-400:]
        rows = []
        for item in reversed(recent):
            rows.append(
                "<article class='row'><div><b>"
                + esc(item["time"] + " · " + item["title"])
                + "</b><div class='mono muted'>"
                + esc(item["name"] + (" · " + item["id_hex"] if item["id_hex"] else ""))
                + "</div><div>"
                + esc(item["prev"] + " → " + item["value"])
                + "</div></div><span class='acc'>"
                + esc(item["source"])
                + "</span></article>"
            )
        note = ""
        if len(parsed["changes"]) > len(recent):
            note = f"<p class='muted'>Показаны последние {len(recent)} из {len(parsed['changes'])}.</p>"
        change_html = "<h2>Лента изменений</h2>" + note + "".join(rows)
    else:
        change_html = f"<p style='margin-top:18px'><a href='{esc(link(group or 'Все', True))}'>Лента изменений</a></p>"

    body = "".join(cards) or "<p class='muted'>В этом файле нет сигналов.</p>"
    page = f"""<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1"/>
<title>Телеметрия · {esc(name)}</title>
<style>
  :root {{ color-scheme: dark; --bg:#0b0f14; --card:#141c24; --line:#263342; --text:#f8fafc; --muted:#94a3b8; --acc:#2ee59d; }}
  * {{ box-sizing: border-box; }}
  body {{ margin:0; font:15px/1.45 system-ui,sans-serif; background:var(--bg); color:var(--text); }}
  main {{ max-width: 980px; margin: 0 auto; padding: 28px 20px 60px; }}
  h1 {{ font-size: 22px; margin: 0 0 6px; word-break: break-all; }}
  h2 {{ font-size: 18px; margin: 26px 0 10px; }}
  a {{ color: var(--acc); }}
  .muted {{ color: var(--muted); }}
  .acc {{ color: var(--acc); white-space: nowrap; }}
  .mono {{ font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; }}
  input[type=search] {{ width:100%; background:#0e141b; border:1px solid var(--line); color:var(--text); border-radius: 10px; padding: 10px 12px; }}
  .chip {{ display:inline-block; margin: 0 6px 6px 0; padding: 4px 10px; border-radius: 999px; background:#1b2530; color:var(--text); text-decoration:none; }}
  .chip.on {{ background: var(--acc); color:#0b0f14; }}
  .row {{ display:flex; justify-content:space-between; gap:12px; border:1px solid var(--line); border-radius: 12px; padding: 10px 12px; margin-bottom: 8px; background: var(--card); }}
  .misses {{ display:flex; flex-wrap:wrap; gap:8px; }}
  .miss {{ background:#1b2530; border:1px solid var(--line); border-radius: 12px; padding: 8px 10px; font-size: 13px; }}
</style>
</head>
<body>
<main>
  <p><a href="/">← сервер</a> · <a href="/telemetry/{esc(quote(name))}?raw=1">сырой jsonl</a></p>
  <h1>{esc(name)}</h1>
  <p class="muted">{esc(device)}</p>
  <p class="muted">{esc(" · ".join(meta_bits))}</p>
  <p class="muted">Значения как пришли с головы, без пересчёта в экране. Давление шин переведено из сырого числа в бар.</p>
  <form method="get" action="/telemetry/{esc(quote(name))}" style="margin:14px 0">
    <input type="hidden" name="view" value="1"/>
    <input type="hidden" name="group" value="{esc(group or "Все")}"/>
    {"<input type='hidden' name='changes' value='1'/>" if show_changes else ""}
    <input type="search" name="q" value="{esc(query)}" placeholder="Поиск: SOC, давление, 0xa10e"/>
  </form>
  <div>{"".join(chips)}</div>
  <p class="muted">Показано {len(shown)} из {len(signals)}</p>
  {body}
  {missing_html}
  {empty_html}
  {change_html}
</main>
</body>
</html>
"""
    return page.encode("utf-8")
