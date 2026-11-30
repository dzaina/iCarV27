# Lovelace дашборды iCAR V27 для Home Assistant

Сервер: `http://homeassistant.local:8123` (`192.168.68.104`)

## Что внутри

| Путь | Назначение |
|------|------------|
| `themes/icar_v27.yaml` | Тёмная тема в цветах головы |
| `packages/icar_v27.yaml` | Helpers + sensor канала / батареи |
| `lovelace/dashboards/home.yaml` | Дашборд **Дом** |
| `lovelace/dashboards/car.yaml` | Дашборд **iCAR V27** |
| `configuration.snippet.yaml` | Кусок для `configuration.yaml` |
| `ENTITY_MAP.md` | Таблица замены домашних entity_id |

## Установка (через Samba / File Editor / SSH)

### 1. Скопировать файлы в `/config`

```
/config/
  themes/icar_v27.yaml
  packages/icar_v27.yaml
  lovelace/dashboards/home.yaml
  lovelace/dashboards/car.yaml
```

С Mac (если включён addon **Samba** и шара `config`):

```bash
cd /Users/ilia/Developer/iCarV27/homeassistant
cp themes/icar_v27.yaml /Volumes/config/themes/
cp packages/icar_v27.yaml /Volumes/config/packages/
mkdir -p /Volumes/config/lovelace/dashboards
cp lovelace/dashboards/*.yaml /Volumes/config/lovelace/dashboards/
```

Или скрипт (SSH addon, ключ/пароль):

```bash
./install_to_ha.sh
```

### 2. Дописать `configuration.yaml`

Добавьте блоки из `configuration.snippet.yaml` (packages / themes / lovelace dashboards).  
Если `homeassistant:` или `frontend:` / `lovelace:` уже есть — **смержите**, не дублируйте ключи.

### 3. Перезагрузить

**Настройки → Система → Перезапустить**  
или минимум: «Перезагрузить YAML» + «Темы» + «Дашборды».

### 4. Тема

Профиль пользователя (слева внизу) → **Тема → icar_v27**.

### 5. Подставить свои сущности дома

Откройте `ENTITY_MAP.md` и правьте `lovelace/dashboards/home.yaml`.  
Дашборд **iCAR V27** заработает сразу на helpers из пакета.

## Быстрый тест канала

1. Откройте сайдбар → **iCAR V27**
2. Включите «В домашней сети» и «Отдавать снимок»
3. Крутите «заряд батареи» — gauge и tile обновятся

## Токен для API / агента

**Настройки → Пользователи → Long-Lived Access Tokens → Create Token**  
Сохраните и пришлите (или положите в `.env` как `HA_TOKEN`), если нужно автоматически подтянуть реальные entity_id и допилить YAML под ваш дом.
