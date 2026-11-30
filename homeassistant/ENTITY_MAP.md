# Карта сущностей дашборда «Дом»

Замените entity_id в `lovelace/dashboards/home.yaml` на реальные из вашего HA  
(**Настройки → Устройства и службы → Сущности**).

| Плитка на дашборде | Сейчас в YAML | Ваш entity_id |
|--------------------|---------------|---------------|
| Гостиная °C | `sensor.living_room_temperature` | |
| Свет гостиная | `light.living_room` | |
| Кухня | `light.kitchen` | |
| Климат | `climate.living_room` | |
| Кто дома | `person.ilia` | |
| Ворота | `cover.gate` | |
| Охрана | `alarm_control_panel.home` | |
| Розетка EV | `switch.ev_charger` | |
| Сцена «Я дома» | `scene.im_home` | |
| Сцена «Ухожу» | `scene.leaving` | |
| Сцена «Ночь» | `scene.night` | |
| Сцена «Кино» | `scene.movie` | |
| ТВ | `media_player.living_room_tv` | |
| Гараж | `binary_sensor.garage_door` | |
| Улица °C | `sensor.outdoor_temperature` | |

## Телеметрия iCAR (уже на HA)

Helpers созданы через API (не через package). Вкладка Castle → **iCAR** использует только их:

- `input_boolean.icar_at_home`
- `input_boolean.icar_ha_publish`
- `input_boolean.icar_cabin_heat`
- `input_number.icar_battery_soc`
- `input_number.icar_fuel_liters` (бак 60 л; литры = % × 60 / 100)
- `input_number.icar_fuel_percent` (из Adapter `0xA335` REMAIN_OIL = %)
- `input_number.icar_battery_temp`
- `input_number.icar_range_total`
- `input_number.icar_range_ev`
- `input_number.icar_range_fuel`
- `input_number.icar_cabin_temp`
- `input_number.icar_charge_kw` (из `0xA07C` |P| при зарядке)
- `input_number.icar_charge_a` (`0xA083`)
- `input_number.icar_charge_v` (`0xA082`)
- `input_text.icar_home_ssid`
- `input_text.icar_gear`
- `input_text.icar_charge_status`

Опционально из `packages/icar_v27.yaml` (если подключите package):  
`sensor.icar_battery_kwh`, `sensor.icar_channel_status`, `binary_sensor.icar_channel_open`
