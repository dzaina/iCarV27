#!/usr/bin/env bash
# Копирует тему, пакет и Lovelace YAML на Home Assistant по SSH.
#
#   HA_HOST=192.168.68.104 HA_USER=root HA_PASS=... ./install_to_ha.sh
#   # или с ключом: HA_SSH_KEY=~/.ssh/ha ./install_to_ha.sh
#
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"

HA_HOST="${HA_HOST:-192.168.68.104}"
HA_USER="${HA_USER:-root}"
HA_PORT="${HA_PORT:-22}"
HA_PASS="${HA_PASS:-}"
HA_SSH_KEY="${HA_SSH_KEY:-}"
REMOTE_CONFIG="${REMOTE_CONFIG:-/config}"

ssh_opts=(-o StrictHostKeyChecking=accept-new -p "$HA_PORT")
scp_opts=(-o StrictHostKeyChecking=accept-new -P "$HA_PORT")

run_ssh() {
  if [[ -n "$HA_SSH_KEY" ]]; then
    ssh "${ssh_opts[@]}" -i "$HA_SSH_KEY" "$HA_USER@$HA_HOST" "$@"
  elif [[ -n "$HA_PASS" ]]; then
    command -v sshpass >/dev/null || { echo "нужен sshpass или HA_SSH_KEY" >&2; exit 1; }
    SSHPASS="$HA_PASS" sshpass -e ssh "${ssh_opts[@]}" \
      -o PreferredAuthentications=password -o PubkeyAuthentication=no \
      "$HA_USER@$HA_HOST" "$@"
  else
    ssh "${ssh_opts[@]}" "$HA_USER@$HA_HOST" "$@"
  fi
}

run_scp() {
  local src="$1" dest="$2"
  if [[ -n "$HA_SSH_KEY" ]]; then
    scp "${scp_opts[@]}" -i "$HA_SSH_KEY" "$src" "$HA_USER@$HA_HOST:$dest"
  elif [[ -n "$HA_PASS" ]]; then
    SSHPASS="$HA_PASS" sshpass -e scp "${scp_opts[@]}" \
      -o PreferredAuthentications=password -o PubkeyAuthentication=no \
      "$src" "$HA_USER@$HA_HOST:$dest"
  else
    scp "${scp_opts[@]}" "$src" "$HA_USER@$HA_HOST:$dest"
  fi
}

echo "→ $HA_USER@$HA_HOST:$REMOTE_CONFIG"
run_ssh "mkdir -p '$REMOTE_CONFIG/themes' '$REMOTE_CONFIG/packages' '$REMOTE_CONFIG/lovelace/dashboards'"

run_scp "$ROOT/themes/icar_v27.yaml" "$REMOTE_CONFIG/themes/icar_v27.yaml"
run_scp "$ROOT/packages/icar_v27.yaml" "$REMOTE_CONFIG/packages/icar_v27.yaml"
run_scp "$ROOT/lovelace/dashboards/home.yaml" "$REMOTE_CONFIG/lovelace/dashboards/home.yaml"
run_scp "$ROOT/lovelace/dashboards/car.yaml" "$REMOTE_CONFIG/lovelace/dashboards/car.yaml"
run_scp "$ROOT/configuration.snippet.yaml" "$REMOTE_CONFIG/icar_v27_configuration.snippet.yaml"
run_scp "$ROOT/ENTITY_MAP.md" "$REMOTE_CONFIG/ENTITY_MAP.md"

echo
echo "Файлы залиты. Дальше на HA:"
echo "  1) смержить $REMOTE_CONFIG/icar_v27_configuration.snippet.yaml в configuration.yaml"
echo "  2) перезапустить Home Assistant"
echo "  3) тема профиля → icar_v27"
echo "  4) подставить entity_id из ENTITY_MAP.md в home.yaml"
