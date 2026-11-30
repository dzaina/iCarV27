# iCAR Dash — privileged install (Chery VHAL)

Обычный APK видит только демо‑VHAL `Toy Vehicle`.  
Реальные `BMS2_N_SOC`, HCU range, ICM fuel требуют **signature|privileged** прав → приложение должно стоять как **priv-app** + whitelist XML.

## Что в комплекте

| Файл | Назначение |
|------|------------|
| `privapp-permissions-dev.icarv27.dash.xml` | whitelist car/vendor permissions |
| `build-magisk-module.sh` | собирает Magisk zip |
| `install-privapp.sh` | ставит в `/system_ext` при `adb root` |
| `out/icar-v27-dash-privapp.zip` | готовый модуль (после build) |

## Вариант A — Magisk (рекомендуется)

На голове `ro.boot.vbmeta.device_state=unlocked`, но `adbd` без root.  
Если установлен Magisk:

```bash
cd /Users/ilia/Developer/iCarV27
./gradlew :app:assembleDebug
./tools/privapp/build-magisk-module.sh

adb -s fa15e2b0 uninstall dev.icarv27.dash   # важно: убрать user-копию
adb -s fa15e2b0 push tools/privapp/out/icar-v27-dash-privapp.zip /sdcard/Download/
```

Дальше в Magisk: **Modules → Install from storage** → zip → **Reboot**.

Проверка после reboot:

```bash
adb shell dumpsys package dev.icarv27.dash | grep -E 'CAR_VENDOR|GET_CAR_VENDOR|privileged|codePath'
# codePath должен быть .../system_ext/priv-app/iCarDash/...
# CAR_VENDOR_EXTENSION / GET_CAR_VENDOR_* → granted=true
```

В приложении: **не** `Toy Vehicle`, SoC/бензин/запас с реальных сигналов.

## Вариант B — remount + adb root

Если Engineering Mode / другой способ дал `adb root`:

```bash
./tools/privapp/install-privapp.sh fa15e2b0
# скрипт: remount RW → push APK + XML → reboot
```

## Вариант C — вручную после remount

```bash
adb root && adb remount   # или: mount -o remount,rw /system_ext
adb uninstall dev.icarv27.dash
adb shell mkdir -p /system_ext/priv-app/iCarDash /system_ext/etc/permissions
adb push app/build/outputs/apk/debug/app-debug.apk \
  /system_ext/priv-app/iCarDash/iCarDash.apk
adb push tools/privapp/privapp-permissions-dev.icarv27.dash.xml \
  /system_ext/etc/permissions/
adb shell chmod 644 /system_ext/priv-app/iCarDash/iCarDash.apk \
  /system_ext/etc/permissions/privapp-permissions-dev.icarv27.dash.xml
adb reboot
```

## Обновление

1. Собрать новый APK / Magisk zip  
2. Для Magisk — переустановить модуль и reboot  
3. Для system_ext — снова `push` apk (XML можно не трогать) и reboot  

## Почему иначе нельзя

Права `android.car.permission.CAR_VENDOR_EXTENSION` и `GET_CAR_VENDOR_CATEGORY_*` имеют protection `signature|privileged`.  
`pm grant` их не выдаёт стороннему APK из `/data/app`.

## Magisk не патчит на голове

См. [magisk-via-fastboot.md](./magisk-via-fastboot.md) — нужен dump `boot_a` через fastboot на ПК.
Скрипт: `./dump-boot-fastboot.sh fa15e2b0` (перезагрузит голову в bootloader).
