#!/usr/bin/env bash
# Собирает Magisk-модуль iCAR Dash (priv-app + permissions whitelist).
set -euo pipefail

PRIV="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$PRIV/../.." && pwd)"
APK="${APK:-$ROOT/app/build/outputs/apk/debug/app-debug.apk}"
OUT_DIR="$PRIV/out"
MOD="$PRIV/magisk"
ZIP="$OUT_DIR/icar-v27-dash-privapp.zip"

[[ -f "$APK" ]] || { echo "Сначала соберите APK: ./gradlew :app:assembleDebug"; exit 1; }

mkdir -p "$OUT_DIR" \
  "$MOD/system_ext/priv-app/iCarDash" \
  "$MOD/system_ext/etc/permissions" \
  "$MOD/META-INF/com/google/android"

cp "$APK" "$MOD/system_ext/priv-app/iCarDash/iCarDash.apk"
cp "$PRIV/privapp-permissions-dev.icarv27.dash.xml" \
  "$MOD/system_ext/etc/permissions/privapp-permissions-dev.icarv27.dash.xml"

# version from apk if aapt available
VER=$(grep -E 'versionName|versionCode' "$MOD/module.prop" | head -2 || true)

rm -f "$ZIP"
(
  cd "$MOD"
  zip -r9 "$ZIP" \
    module.prop \
    META-INF \
    system_ext \
    >/dev/null
)

echo "OK: $ZIP"
ls -lh "$ZIP"
echo
echo "Установка на голову (нужен Magisk):"
echo "  1) adb uninstall dev.icarv27.dash   # убрать user-копию"
echo "  2) скопировать zip на USB/память головы"
echo "  3) Magisk → Modules → Install from storage → reboot"
echo "  4) открыть iCAR Dash — должны появиться Chery vendor props"
