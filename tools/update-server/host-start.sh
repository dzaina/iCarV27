#!/bin/bash
# Поднимает сервер обновлений и телеметрии.
# Docker Desktop стоит на стенде и стартует вместе с пользователем.
set -euo pipefail

export PATH="/Applications/Docker.app/Contents/Resources/bin:$HOME/bin:/usr/local/bin:$PATH"
ROOT="$(cd "$(dirname "$0")" && pwd)"

if ! docker info >/dev/null 2>&1; then
  if [[ -d /Applications/Docker.app ]]; then
    open -a Docker
    echo "Жду, пока Docker Desktop поднимет демон..." >&2
    for _ in $(seq 1 90); do
      if docker info >/dev/null 2>&1; then
        break
      fi
      sleep 2
    done
  fi
fi

if ! docker info >/dev/null 2>&1; then
  echo "Docker не запущен. Откройте Docker Desktop на стенде." >&2
  exit 1
fi

cd "$ROOT"
docker compose up -d --build
docker compose ps
