#!/bin/bash
# Read-only capture of the head unit. Ignores the local emulator.
# Waits until a real adb device is authorized, then records until it disappears.
set -u

ADB="/Users/ilia/Library/Android/sdk/platform-tools/adb"
ROOT="/Users/ilia/Developer/iCarV27/recon/2026-11-09"
STATUS="$ROOT/status.txt"
LOG="$ROOT/watcher.log"
mkdir -p "$ROOT"

log() {
  printf '%s %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*" >> "$LOG"
}

write_status() {
  printf '%s\n' "$*" > "$STATUS"
}

# First non-emulator serial and its state: "SERIAL STATE" or empty.
foreign_device() {
  "$ADB" devices | awk 'NR>1 && $1 !~ /^emulator-/ && $1 != "" { print $1, $2; exit }'
}

dump_cmd() {
  local serial="$1" file="$2"
  shift 2
  "$ADB" -s "$serial" "$@" > "$file" 2>&1 || true
}

stop_pids() {
  local pid
  for pid in "$@"; do
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
      wait "$pid" 2>/dev/null || true
    fi
  done
}

log "watcher started"
write_status "waiting: голова не видна по ADB"

while true; do
  line="$(foreign_device || true)"
  serial="${line%% *}"
  state="${line#* }"

  if [[ -z "${line}" ]]; then
    write_status "waiting: USB-устройство головы не видно. $(date '+%H:%M:%S')"
    sleep 2
    continue
  fi

  if [[ "$state" != "device" ]]; then
    write_status "head unit $serial is $state. Подтвердите отладку на экране головы. $(date '+%H:%M:%S')"
    log "seen $serial state=$state"
    sleep 2
    continue
  fi

  session="$ROOT/session-$(date '+%H%M%S')-$serial"
  mkdir -p "$session/polls"
  write_status "recording $serial -> $session"
  log "recording $serial -> $session"
  printf '%s\n' "serial=$serial" "started=$(date '+%Y-%m-%d %H:%M:%S')" > "$session/meta.txt"

  dump_cmd "$serial" "$session/getprop.txt" shell getprop
  dump_cmd "$serial" "$session/packages.txt" shell pm list packages -f
  dump_cmd "$serial" "$session/services.txt" shell service list
  dump_cmd "$serial" "$session/dumpsys-activity-services.txt" shell dumpsys activity services
  dump_cmd "$serial" "$session/permissions.txt" shell pm list permissions -g
  dump_cmd "$serial" "$session/settings-global.txt" shell settings list global
  dump_cmd "$serial" "$session/network.txt" shell "ip addr; echo '---'; ip route"
  dump_cmd "$serial" "$session/car-service.txt" shell dumpsys car_service
  dump_cmd "$serial" "$session/battery.txt" shell dumpsys battery
  dump_cmd "$serial" "$session/vehicle-hal.txt" shell dumpsys android.hardware.automotive.vehicle.IVehicle/default

  "$ADB" -s "$serial" logcat -b all -v threadtime > "$session/logcat-full.txt" 2>&1 &
  pid_full=$!
  "$ADB" -s "$serial" logcat -v threadtime -e 'vehicle|canbus|can_|vhal|carproperty|carservice|bms|soc|hvac|tpms|charg|battery|gear|odometer|range|fuel' \
    > "$session/logcat-vehicle.txt" 2>&1 &
  pid_filt=$!

  while true; do
    line="$(foreign_device || true)"
    now="${line%% *}"
    now_state="${line#* }"
    if [[ "$now" != "$serial" || "$now_state" != "device" ]]; then
      log "lost $serial (now='${line:-none}')"
      echo "ended=$(date '+%Y-%m-%d %H:%M:%S')" >> "$session/meta.txt"
      stop_pids "$pid_full" "$pid_filt"
      write_status "waiting: запись $session остановлена, голова пропала. $(date '+%H:%M:%S')"
      break
    fi

    stamp="$(date '+%H%M%S')"
    dump_cmd "$serial" "$session/polls/car-service-$stamp.txt" shell dumpsys car_service
    dump_cmd "$serial" "$session/polls/battery-$stamp.txt" shell dumpsys battery

    full_size="$(wc -c < "$session/logcat-full.txt" | tr -d ' ')"
    if [[ "$full_size" -gt 8589934592 ]]; then
      log "logcat-full reached 8GB, stopping full buffer, vehicle log continues"
      stop_pids "$pid_full"
      pid_full=""
    fi
    sleep 20
  done
done
