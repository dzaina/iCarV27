# Sample data: iCAR V27 head unit

Снимок с живой головы по ADB (2026-11-12), чтобы разрабатывать без машины.

| Путь | Что внутри |
|------|------------|
| `manifest.json` | Идентичность сборки / экрана |
| `extracts/` | Каталоги CarProperty, getprop (VIN вырезан), пакеты |
| `raw/2026-11-12-fa15e2b0/` | Полные dumpsys / getprop / logcat сессии |
| `screens/` | Скриншоты IVI |
| `binaries/` | `ICARAdapterService.apk`, `ICARHardKeyService.apk`, `android.car.jar` |
| `INVENTORY.txt` | Список файлов и размеры |

Сырой сеанс целиком (включая тяжёлые APK лаунчера/приборки):

`recon/2026-11-12/session-000837-fa15e2b0/`

## Быстрый старт для кода

1. `extracts/car-properties-dash.json` — короткий список свойств под дашборд (скорость, передача, SOC, бензин, шины, RPM…).
2. `extracts/car-properties-interesting.md` — расширенная таблица.
3. `extracts/car-properties-all.json` — все ~1900 configs с головы.
4. `binaries/ICARAdapterService.apk` — системный `com.landmark.adapter.service` (Binder API).

## Факты с этой сессии

- Android 14, `user`, платформа **msmnile** (SA8155), экран **2560×1600**
- Car API живой: тысячи property configs, сотни зарегистрированы клиентами
- Есть `PERF_VEHICLE_SPEED`, `GEAR_SELECTION`, `FUEL_LEVEL`, `EV_BATTERY_LEVEL`, `RANGE_REMAINING`, `TIRE_PRESSURE`, `ENGINE_RPM`…
- `cmd car_service …` на `user`-сборке закрыт (`SecurityException`)
- VHAL `IVehicle/default` dumpsys → `FAILED_TRANSACTION`
- Адаптер Landmark: `com.landmark.adapter.service/.AdapterApiService`

VIN в curated extract вырезан. В сыром `getprop` / dumpsys может остаться — не выкладывать публично без чистки.
