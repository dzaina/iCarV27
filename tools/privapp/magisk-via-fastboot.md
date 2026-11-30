# Magisk на голове без in-app patch

## Почему Magisk «не даёт пропатчить»

На голове нет root → `dd`/`Magisk` **не могут читать** `/dev/block/by-name/boot_a`  
(`Permission denied`). Это классический тупик: патч boot нужен для root, а root нужен чтобы прочитать boot.

`vbmeta` уже **unlocked**, `flash.locked=0` — прошивка через **fastboot** возможна.

Слот сейчас: **`_a`**.

## Путь: снять boot на ПК → пропатчить → прошить

### 0. Подготовка на Mac

```bash
# в терминале
export PATH="$HOME/Library/Android/sdk/platform-tools:$PATH"
mkdir -p ~/icar-magisk && cd ~/icar-magisk
```

Держите кабель в Type‑C головы. Магнитола на время уйдёт в bootloader (чёрный экран / лого).

### 1. Уйти в fastboot и снять образ

```bash
adb -s fa15e2b0 reboot bootloader
# подождать 5–15 сек
fastboot devices
# должен появиться serial

# узнать слот
fastboot getvar current-slot

# снять boot (AAOS / msmnile обычно boot, не init_boot)
fastboot fetch boot_a boot_a.img
# если fetch нет / ошибка — попробуйте:
#   fastboot getvar partition-size:boot_a
#   и OEM-тул / EDL; либо:
#   fastboot boot  … (не для dump)

# также полезно сохранить оригинал:
cp boot_a.img boot_a.img.stock
```

Если `fetch` не поддерживается вашей версией fastboot/головы — нужен дамп через **EDL / Qualcomm firehose** или инженерный кабель. Тогда без OEM-образа дальше не пройти.

### 2. Пропатчить образ Magisk’ом

Удобнее всего на **телефоне с уже рабочим Magisk**:

1. Скопировать `boot_a.img` на телефон  
2. Magisk → **Install** → **Select and Patch a File** → выбрать `boot_a.img`  
3. Получите `magisk_patched_….img` → скопировать обратно на Mac как `magisk_patched.img`

На ПК «чистого» GUI Magisk нет — только `magiskboot` из исходников (сложнее).

### 3. Прошить и перезагрузить

```bash
fastboot flash boot_a magisk_patched.img
# при необходимости (редко на unlocked):
#   fastboot flash vbmeta_a --disable-verity --disable-verification vbmeta_a.img
fastboot reboot
```

### 4. После загрузки

1. Открыть Magisk — должен быть **Installed** / root  
2. `adb uninstall dev.icarv27.dash`  
3. Magisk → Modules → `/sdcard/Download/icar-v27-dash-privapp.zip` → Reboot  
4. Проверка:

```bash
adb shell dumpsys package dev.icarv27.dash | grep -E 'codePath|CAR_VENDOR|GET_CAR_VENDOR'
```

Ожидаем `system_ext/priv-app/iCarDash` и `granted=true` на vendor-права.

## Риски

- Неверный flash boot → голова не загрузится (нужен stock `boot_a.img.stock` + fastboot).  
- Делайте только на заглушенном авто / сервисном режиме, не за рулём.  
- Это обход защиты OEM — на свой страх и риск.

## Чего НЕ хватит

- Повторно жать Patch в Magisk на голове — снова Permission denied.  
- Engineering Mode USB APK install — ставит user-APK, **не** даёт root.  
- `adb root` на production-сборке — запрещён.
