#!/usr/bin/env bash
# Снимает boot_a через fastboot (голова уйдёт в bootloader).
# Использование: ./dump-boot-fastboot.sh [serial]
set -euo pipefail

ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
FASTBOOT="${FASTBOOT:-$HOME/Library/Android/sdk/platform-tools/fastboot}"
SERIAL="${1:-fa15e2b0}"
OUT="${OUT:-$HOME/icar-magisk}"
mkdir -p "$OUT"

echo "Будет: adb reboot bootloader → fastboot fetch boot_a"
echo "Serial=$SERIAL  Out=$OUT"
echo "Ctrl+C если не готовы. Через 3 сек продолжаем…"
sleep 3

"$ADB" -s "$SERIAL" get-state
"$ADB" -s "$SERIAL" reboot bootloader

echo "Жду fastboot…"
for i in $(seq 1 60); do
  if "$FASTBOOT" devices | grep -q "$SERIAL\|fastboot"; then
    break
  fi
  # иногда serial другой в fastboot
  if "$FASTBOOT" devices | awk 'NF==2 {exit 0} END {exit 1}'; then
    break
  fi
  sleep 1
done
"$FASTBOOT" devices

SLOT=$("$FASTBOOT" getvar current-slot 2>&1 | awk -F': ' '/current-slot/ {print $2}' | tr -d '\r')
echo "slot=${SLOT:-unknown}"

PART="boot_a"
[[ "$SLOT" == "b" ]] && PART="boot_b"

echo "fetch $PART…"
if "$FASTBOOT" fetch "$PART" "$OUT/${PART}.img"; then
  cp "$OUT/${PART}.img" "$OUT/${PART}.img.stock"
  ls -lh "$OUT/${PART}.img"*
  echo "OK. Дальше пропатчите ${PART}.img в Magisk на телефоне → flash:"
  echo "  fastboot flash $PART magisk_patched.img && fastboot reboot"
else
  echo "fetch не удался. Список партиций:"
  "$FASTBOOT" getvar all 2>&1 | grep -iE 'boot|init_boot|slot' | head -40 || true
  echo "Выйдите: fastboot reboot"
  exit 1
fi
