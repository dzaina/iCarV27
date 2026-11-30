#!/usr/bin/env bash
# Установка iCAR Dash как privileged system app на голову Chery/Landmark.
# Требует remount RW /system_ext (adb root или Magisk).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
PRIV="$(cd "$(dirname "$0")" && pwd)"
ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
APK="${APK:-$ROOT/app/build/outputs/apk/debug/app-debug.apk}"
PKG=dev.icarv27.dash
PERM_XML="$PRIV/privapp-permissions-dev.icarv27.dash.xml"
SERIAL="${1:-}"

die() { echo "ERROR: $*" >&2; exit 1; }
need() { [[ -f "$1" ]] || die "нет файла: $1"; }

need "$APK"
need "$PERM_XML"
need "$ADB"

if [[ -z "$SERIAL" ]]; then
  SERIAL=$("$ADB" devices | awk 'NR>1 && $2=="device" && $1 !~ /^emulator-/ {print $1; exit}')
fi
[[ -n "$SERIAL" ]] || die "голова не в adb (передайте serial: $0 fa15e2b0)"

echo "== device $SERIAL =="
"$ADB" -s "$SERIAL" get-state

echo "== пробуем adb root / remount =="
"$ADB" -s "$SERIAL" root || true
sleep 1
"$ADB" -s "$SERIAL" wait-for-device
if ! "$ADB" -s "$SERIAL" shell "id" | grep -q 'uid=0'; then
  echo "Нет adb root. Соберите Magisk-модуль: $PRIV/build-magisk-module.sh"
  echo "Или включите remount в Engineering Mode и повторите."
  exit 2
fi

"$ADB" -s "$SERIAL" shell "mount -o remount,rw /system_ext" \
  || "$ADB" -s "$SERIAL" remount \
  || die "не удалось remount /system_ext"

echo "== снимаем user-установку (если есть) =="
"$ADB" -s "$SERIAL" uninstall "$PKG" >/dev/null 2>&1 || true

echo "== копируем priv-app + permissions =="
"$ADB" -s "$SERIAL" shell "mkdir -p /system_ext/priv-app/iCarDash /system_ext/etc/permissions"
"$ADB" -s "$SERIAL" push "$APK" /system_ext/priv-app/iCarDash/iCarDash.apk
"$ADB" -s "$SERIAL" push "$PERM_XML" /system_ext/etc/permissions/privapp-permissions-dev.icarv27.dash.xml
"$ADB" -s "$SERIAL" shell "chmod 644 /system_ext/priv-app/iCarDash/iCarDash.apk /system_ext/etc/permissions/privapp-permissions-dev.icarv27.dash.xml"
"$ADB" -s "$SERIAL" shell "chown root:root /system_ext/priv-app/iCarDash/iCarDash.apk /system_ext/etc/permissions/privapp-permissions-dev.icarv27.dash.xml"
"$ADB" -s "$SERIAL" shell "restorecon -RF /system_ext/priv-app/iCarDash /system_ext/etc/permissions/privapp-permissions-dev.icarv27.dash.xml" || true

echo "== reboot =="
"$ADB" -s "$SERIAL" reboot
echo "После загрузки проверьте:"
echo "  adb -s $SERIAL shell dumpsys package $PKG | grep -E 'CAR_VENDOR|GET_CAR_VENDOR|priv'"
echo "  в приложении не должно быть Toy Vehicle"
