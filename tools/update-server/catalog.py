"""Человекочитаемый разбор каталога свойств с головы. Не в приложении."""

from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / "samples" / "head-unit"

FILES = [
    ("extracts/car-properties-dash.json", "Дашборд", "24 свойства, которые нужны экрану энергии"),
    ("extracts/car-properties-interesting.json", "Интересные", "444 свойства: энергия, климат, кузов, ход"),
    ("extracts/car-properties-vendor.json", "Вендор", "1702 свойства прошивки Chery / Landmark"),
    ("extracts/car-properties-all.json", "Все свойства", "1925 конфигов CarProperty с головы"),
    ("extracts/car-property-ids.json", "Кто читает", "682 свойства, на которые уже подписаны штатные приложения"),
    ("extracts/getprop-curated.json", "Свойства Android", "getprop без VIN"),
    ("extracts/packages-vehicle.json", "Пакеты", "Приложения головы, связанные с автомобилем"),
    ("manifest.json", "Паспорт снимка", "Сборка, экран, дата съёма"),
]

SIGNAL_RU = {
    "PERF_VEHICLE_SPEED": "Скорость",
    "GEAR_SELECTION": "Выбранная передача",
    "CURRENT_GEAR": "Текущая передача",
    "PARKING_BRAKE_ON": "Стояночный тормоз",
    "IGNITION_STATE": "Зажигание",
    "FUEL_LEVEL": "Уровень бензина",
    "FUEL_LEVEL_LOW": "Бензин на резерве",
    "RANGE_REMAINING": "Запас хода",
    "EV_BATTERY_LEVEL": "Заряд батареи",
    "EV_BATTERY_INSTANTANEOUS_CHARGE_RATE": "Мгновенная мощность батареи",
    "EV_CHARGE_PORT_CONNECTED": "Кабель зарядки подключён",
    "EV_CHARGE_PORT_OPEN": "Лючок зарядки открыт",
    "EV_CHARGE_STATE": "Состояние зарядки",
    "ENGINE_RPM": "Обороты ДВС",
    "ENGINE_COOLANT_TEMP": "Температура охлаждающей жидкости ДВС",
    "ENGINE_OIL_TEMP": "Температура масла ДВС",
    "ENGINE_OIL_LEVEL": "Уровень масла ДВС",
    "TIRE_PRESSURE": "Давление в шинах",
    "HVAC_TEMPERATURE_CURRENT": "Температура в салоне",
    "NIGHT_MODE": "Ночной режим",
    "INFO_MAKE": "Марка",
    "INFO_MODEL": "Модель",
    "INFO_MODEL_YEAR": "Год",
    "INFO_VIN": "VIN",
    "EV_BRAKE_REGENERATION_LEVEL": "Ступень рекуперации",
    "EV_REGENERATIVE_BRAKING_STATE": "Рекуперация",
    "FUEL_DOOR_OPEN": "Лючок бака открыт",
    "PERF_ODOMETER": "Одометр",
    "ENV_OUTSIDE_TEMPERATURE": "Температура за бортом",
}

GEAR_NAMES = {1: "N", 2: "R", 4: "P", 8: "D", 16: "1", 32: "2", 64: "3", 128: "4", 256: "5"}

MANIFEST_RU = {
    "captured_at": "Когда снято",
    "serial": "Серийный номер ADB",
    "model": "Модель устройства",
    "manufacturer": "Производитель платы",
    "platform": "Платформа",
    "android": "Android",
    "build_type": "Тип сборки",
    "fingerprint": "Отпечаток прошивки",
    "display.w": "Ширина экрана, px",
    "display.h": "Высота экрана, px",
    "display.density": "Плотность, dpi",
    "property_configs": "Конфигов свойств",
    "interesting_properties": "Интересных свойств",
    "dash_properties": "Свойств дашборда",
    "registered_live": "Свойств с подписчиками",
    "source_session": "Папка сессии",
    "notes": "Заметка",
}

_names: dict[str, str] | None = None


def esc(value: str) -> str:
    return (
        value.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace('"', "&quot;")
    )


def _load(rel: str):
    path = (ROOT / rel).resolve()
    if ROOT.resolve() not in path.parents and path != ROOT.resolve():
        raise ValueError("path")
    return json.loads(path.read_text(encoding="utf-8"))


def names_from_all() -> dict[str, str]:
    global _names
    if _names is None:
        mapping = {}
        for item in _load("extracts/car-properties-all.json"):
            prop_id = str(item.get("id") or "").lower()
            name = str(item.get("name") or "")
            if prop_id and name:
                mapping[prop_id] = name
        _names = mapping
    return _names


def parse(rel: str) -> tuple[str, str, list[dict]]:
    meta = next(item for item in FILES if item[0] == rel)
    root = _load(rel)
    if rel.endswith("manifest.json") and not rel.startswith("extracts/"):
        rows = manifest_rows(root)
    elif rel.endswith("getprop-curated.json"):
        rows = prop_rows(root)
    elif rel.endswith("packages-vehicle.json"):
        rows = package_rows(root)
    elif rel.endswith("car-property-ids.json"):
        rows = id_rows(root, names_from_all())
    else:
        rows = property_rows(root)
    headline = f"{len(rows)} строк · снимок головы 12 ноября 2026 · живых значений нет, только каталог"
    return meta[1], headline, rows


def property_rows(items: list) -> list[dict]:
    rows = []
    for item in items:
        name = str(item.get("name") or "")
        prop_id = str(item.get("id") or "")
        title = SIGNAL_RU.get(name) or name or prop_id
        code = f"{name} · {prop_id}" if name in SIGNAL_RU else prop_id
        area, kind = decode_id(prop_id)
        parts = [
            access_label(str(item.get("access") or "")),
            change_label(str(item.get("changeMode") or "")),
            area,
            kind,
        ]
        span = range_label(str(item.get("fs_min") or ""), str(item.get("fs_max") or ""))
        if span:
            parts.append(span)
        gears = gear_label(name, str(item.get("config") or ""))
        if gears:
            parts.append(gears)
        if "registered_clients" in item:
            parts.append(f"клиентов {item.get('registered_clients')}")
        rows.append({"title": title, "code": code, "group": group_of(name, prop_id), "line": " · ".join(parts)})
    return rows


def id_rows(root: dict, names: dict[str, str]) -> list[dict]:
    rows = []
    for item in root.get("registered") or []:
        prop_id = str(item.get("propId") or "")
        name = names.get(prop_id.lower(), "")
        title = SIGNAL_RU.get(name) or name or prop_id
        rows.append(
            {
                "title": title,
                "code": prop_id if not name else f"{name} · {prop_id}",
                "group": "Без имени" if not name else group_of(name, prop_id),
                "line": f"штатные приложения подписаны: {item.get('clients', 0)}",
            }
        )
    return rows


def prop_rows(items: list) -> list[dict]:
    rows = []
    for item in items:
        key = str(item.get("key") or "")
        group = key.split(".", 1)[0] or "прочее"
        hidden = "vin" in key.lower()
        rows.append(
            {
                "title": key,
                "code": group,
                "group": group,
                "line": "значение скрыто" if hidden else str(item.get("value") or ""),
            }
        )
    return rows


def package_rows(items: list) -> list[dict]:
    rows = []
    for raw in items:
        text = str(raw)
        path, _, pkg = text.partition("=")
        apk = path.rsplit("/", 1)[-1]
        if any(token in pkg for token in ("landmark", "icar", "chery")):
            group = "Голова"
        elif pkg.startswith("com.android.car") or pkg.startswith("android.car"):
            group = "Android Car"
        else:
            group = "Прочее"
        rows.append({"title": pkg or apk, "code": apk, "group": group, "line": path})
    return rows


def manifest_rows(root: dict) -> list[dict]:
    flat: list[tuple[str, str]] = []
    flatten("", root, flat)
    rows = []
    for key, value in flat:
        rows.append(
            {
                "title": MANIFEST_RU.get(key, key),
                "code": key,
                "group": key.split(".", 1)[0] or "снимок",
                "line": value,
            }
        )
    return rows


def flatten(prefix: str, value, out: list[tuple[str, str]]) -> None:
    if value is None:
        out.append((prefix, "—"))
    elif isinstance(value, dict):
        if not value and prefix:
            out.append((prefix, "—"))
        for key, child in value.items():
            nxt = key if not prefix else f"{prefix}.{key}"
            flatten(nxt, child, out)
    elif isinstance(value, list):
        if not value:
            out.append((prefix, "—"))
        for index, child in enumerate(value):
            flatten(f"{prefix}[{index}]", child, out)
    else:
        out.append((prefix, str(value)))


def decode_id(hex_id: str) -> tuple[str, str]:
    raw_hex = hex_id[2:] if hex_id.lower().startswith("0x") else hex_id
    try:
        raw = int(raw_hex, 16)
    except ValueError:
        return "зона ?", "тип ?"
    area = {
        0x01000000: "глобально",
        0x03000000: "по окнам",
        0x04000000: "по зеркалам",
        0x05000000: "по сиденьям",
        0x06000000: "по дверям",
        0x07000000: "по колёсам",
    }.get(raw & 0x0F000000, "зона своя")
    kind = {
        0x00100000: "строка",
        0x00200000: "да/нет",
        0x00400000: "целое",
        0x00410000: "список целых",
        0x00500000: "длинное целое",
        0x00510000: "список длинных",
        0x00600000: "дробное",
        0x00610000: "список дробных",
        0x00700000: "байты",
        0x00E00000: "смешанное",
    }.get(raw & 0x00FF0000, "тип свой")
    return area, kind


def access_label(raw: str) -> str:
    return {
        "0x0": "доступа нет",
        "0": "доступа нет",
        "0x1": "только чтение",
        "1": "только чтение",
        "0x2": "только запись",
        "2": "только запись",
        "0x3": "чтение и запись",
        "3": "чтение и запись",
    }.get(raw.strip().lower(), f"доступ {raw}")


def change_label(raw: str) -> str:
    return {
        "0x0": "не меняется",
        "0": "не меняется",
        "0x1": "по изменению",
        "1": "по изменению",
        "0x2": "непрерывный поток",
        "2": "непрерывный поток",
    }.get(raw.strip().lower(), f"обновление {raw}")


def range_label(min_raw: str, max_raw: str) -> str | None:
    try:
        low = float(min_raw.replace(",", "."))
        high = float(max_raw.replace(",", "."))
    except ValueError:
        return None
    if low == 0 and high == 0:
        return None
    return f"диапазон {trim_num(low)}…{trim_num(high)}"


def trim_num(value: float) -> str:
    if value == int(value):
        return str(int(value))
    return f"{value:.2f}"


def gear_label(name: str, config: str) -> str | None:
    if "GEAR" not in name or not config.strip():
        return None
    present = set()
    for token in config.split(","):
        token = token.strip()
        if token.isdigit() or (token.startswith("-") and token[1:].isdigit()):
            present.add(int(token))
    labels = [GEAR_NAMES[bit] for bit in (4, 2, 1, 8, 16, 32, 64, 128, 256) if bit in present]
    if not labels:
        return None
    return "передачи " + " ".join(labels)


def group_of(name: str, prop_id: str) -> str:
    vendor = prop_id.lower().startswith("0x2") or prop_id.lower().startswith("0x3")
    if name.startswith("INFO_"):
        return "Паспорт"
    if "TIRE" in name:
        return "Шины"
    if name.startswith("HVAC_"):
        return "Климат"
    if name.startswith(("EV_", "FUEL_", "RANGE_")) or "BATTERY" in name or "CHARGE" in name:
        return "Энергия"
    if name.startswith(("ENGINE_", "PERF_", "IGNITION_")) or any(token in name for token in ("GEAR", "RPM", "BRAKE")):
        return "Ход"
    if name.startswith(("DOOR_", "WINDOW_", "SEAT_", "MIRROR_")):
        return "Кузов"
    if vendor:
        return "Вендор"
    return "Прочее"


def catalog_page(selected: str, query: str, group: str) -> bytes:
    known = {item[0] for item in FILES}
    if selected not in known:
        selected = ""
    title = "Снимок головы"
    headline = "Выберите файл и нажмите «Распарсить». В сыром JSON это id и флаги 0x1, здесь они станут словами."
    rows: list[dict] = []
    groups = ["Все"]
    error = ""
    if selected:
        try:
            title, headline, rows = parse(selected)
        except Exception as exc:
            error = str(exc)
    needle = query.strip().lower()
    if group and group != "Все":
        rows = [row for row in rows if row["group"] == group]
    if needle:
        rows = [
            row
            for row in rows
            if needle in row["title"].lower() or needle in row["code"].lower() or needle in row["line"].lower()
        ]
    if selected and not error:
        try:
            groups = ["Все"] + list(dict.fromkeys(row["group"] for row in parse(selected)[2]))
        except Exception:
            groups = ["Все"]

    options = []
    for rel, label, blurb in FILES:
        checked = "checked" if rel == selected else ""
        options.append(
            f"<label class='file'><input type='radio' name='file' value='{esc(rel)}' {checked} required/>"
            f"<span><b>{esc(label)}</b><br/><span class='muted'>{esc(blurb)}</span></span></label>"
        )
    chips = []
    for name in groups:
        active = "chip on" if name == (group or "Все") else "chip"
        chips.append(
            "<a class='"
            + active
            + "' href='/catalog?file="
            + esc(selected)
            + "&group="
            + esc(name)
            + "&q="
            + esc(query)
            + "'>"
            + esc(name)
            + "</a>"
        )
    cards = []
    for row in rows:
        cards.append(
            "<article class='row'><div><b>"
            + esc(row["title"])
            + "</b><div class='mono muted'>"
            + esc(row["code"])
            + "</div><div>"
            + esc(row["line"])
            + "</div></div><span class='acc'>"
            + esc(row["group"])
            + "</span></article>"
        )
    shown = ""
    if selected and not error:
        shown = f"<p class='muted'>Показано {len(rows)}</p>" + "".join(cards)
    body_rows = shown or "<p class='muted'>После разбора строки появятся здесь.</p>"
    if error:
        body_rows = f"<p class='danger'>{esc(error)}</p>"
    page = f"""<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1"/>
<title>Снимок головы</title>
<style>
  :root {{ color-scheme: dark; --bg:#0b0f14; --card:#141c24; --line:#263342; --text:#f8fafc; --muted:#94a3b8; --acc:#2ee59d; }}
  * {{ box-sizing: border-box; }}
  body {{ margin:0; font:15px/1.45 system-ui,sans-serif; background:var(--bg); color:var(--text); }}
  main {{ max-width: 1100px; margin: 0 auto; padding: 28px 20px 60px; }}
  h1 {{ font-size: 28px; margin: 0 0 6px; }}
  a {{ color: var(--acc); }}
  .muted {{ color: var(--muted); }}
  .acc {{ color: var(--acc); }}
  .danger {{ color: #ef4444; }}
  .mono {{ font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 13px; }}
  .layout {{ display:grid; grid-template-columns: 300px 1fr; gap: 16px; margin-top: 18px; }}
  .card {{ background: var(--card); border: 1px solid var(--line); border-radius: 14px; padding: 14px; }}
  .file {{ display:flex; gap:10px; align-items:flex-start; padding: 8px 4px; border-bottom: 1px solid var(--line); }}
  button {{ background: var(--acc); color:#0b0f14; border:0; border-radius: 999px; padding: 10px 16px; font-weight: 700; cursor: pointer; }}
  input[type=search] {{ width:100%; background:#0e141b; border:1px solid var(--line); color:var(--text); border-radius: 10px; padding: 10px 12px; }}
  .chip {{ display:inline-block; margin: 0 6px 6px 0; padding: 4px 10px; border-radius: 999px; background:#1b2530; color:var(--text); text-decoration:none; }}
  .chip.on {{ background: var(--acc); color:#0b0f14; }}
  .row {{ display:flex; justify-content:space-between; gap:12px; border:1px solid var(--line); border-radius: 12px; padding: 10px 12px; margin-bottom: 8px; }}
  @media (max-width: 800px) {{ .layout {{ grid-template-columns: 1fr; }} }}
</style>
</head>
<body>
<main>
  <p><a href="/">← сервер</a></p>
  <h1>Снимок головы</h1>
  <p class="muted">12 ноября · без машины · это каталог, не живые цифры поездки</p>
  <div class="layout">
    <form class="card" method="get" action="/catalog">
      {''.join(options)}
      <button type="submit" style="margin-top:12px">Распарсить</button>
    </form>
    <section>
      <h2 style="margin:0 0 6px">{esc(title if selected else "Файл не выбран")}</h2>
      <p class="muted">{esc(headline)}</p>
      {"" if not selected else "<div style='margin:8px 0'>" + "".join(chips) + "</div>"}
      {"" if not selected else f"<form method='get' action='/catalog' style='margin-bottom:12px'><input type='hidden' name='file' value='{esc(selected)}'/><input type='hidden' name='group' value='{esc(group or 'Все')}'/><input type='search' name='q' value='{esc(query)}' placeholder='Поиск по имени или id'/></form>"}
      {body_rows}
    </section>
  </div>
</main>
</body>
</html>
"""
    return page.encode("utf-8")
