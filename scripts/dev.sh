#!/usr/bin/env bash
# 로컬 개발: DB·Redis → 서버 → 사진 분석 워커 → 웹 을 한 번에 띄운다. Ctrl+C 한 번이면 모두 끈다.
#
#   ./scripts/dev.sh              모두
#   ./scripts/dev.sh --no-web     웹 없이 (서버 + 워커)
#   ./scripts/dev.sh --no-worker  워커 없이
#   ./scripts/dev.sh --qwen       워커를 로컬 Qwen 으로 (Claude API 키 없이)
#
# 폴더 구조: interior-api, interior-data, interior-web 이 같은 상위 폴더에 있다고 본다.
# 사진 폴더는 서버와 워커가 같은 곳을 보게 맞춘다 (INTERIOR_PHOTO_DIR, 없으면 interior-api/data/photos).
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DATA="$(cd "$ROOT/../interior-data" 2>/dev/null && pwd || true)"
WEB="$(cd "$ROOT/../interior-web" 2>/dev/null && pwd || true)"

WITH_WEB=1; WITH_WORKER=1; WORKER_BACKEND=claude
for arg in "$@"; do
  case "$arg" in
    --no-web) WITH_WEB=0 ;;
    --no-worker) WITH_WORKER=0 ;;
    --qwen) WORKER_BACKEND=qwen ;;
    *) echo "모르는 옵션: $arg"; exit 1 ;;
  esac
done

# 줄마다 [이름] 을 붙여서 한 터미널에 섞여도 구분되게
prefix() { awk -v tag="$1" '{ print tag " " $0; fflush() }'; }

cleanup() {
  trap - INT TERM EXIT
  echo; echo "[dev] 끄는 중…"
  # bootRun 은 Gradle 데몬이 띄운 별도 JVM 이라 포트로 먼저 정리
  lsof -ti tcp:8080 -sTCP:LISTEN 2>/dev/null | xargs kill 2>/dev/null
  lsof -ti tcp:3000 -sTCP:LISTEN 2>/dev/null | xargs kill 2>/dev/null
  echo "[dev] 모두 껐어요 (DB·Redis 컨테이너는 그대로: docker compose stop)"
  kill 0 2>/dev/null  # 이 스크립트가 띄운 나머지(워커, 로그 붙이기)와 스크립트 자신
}
trap cleanup INT TERM EXIT

cd "$ROOT"

# 1) DB·Redis
if ! docker info >/dev/null 2>&1; then
  echo "[dev] Docker 가 꺼져 있어요. Docker Desktop 을 켜는 중…"
  open -a Docker 2>/dev/null
  for _ in $(seq 1 60); do docker info >/dev/null 2>&1 && break; sleep 2; done
  docker info >/dev/null 2>&1 || { echo "[dev] Docker 를 켜지 못했어요"; exit 1; }
fi
docker compose up -d postgres redis >/dev/null || exit 1   # 서버·웹 컨테이너는 띄우지 않는다 (여기서 로컬로 띄움)
echo "[dev] DB·Redis 기다리는 중…"
for _ in $(seq 1 60); do
  docker compose exec -T postgres pg_isready -U interior >/dev/null 2>&1 && break; sleep 1
done

# 2) 서버 (.env 를 읽어서)
set -a; [ -f .env ] && . ./.env; set +a
export INTERIOR_PHOTO_DIR="${INTERIOR_PHOTO_DIR:-$ROOT/data/photos}"
mkdir -p "$INTERIOR_PHOTO_DIR"
( ./gradlew -q :bootstrap:bootRun --args='--spring.profiles.active=devlogin' 2>&1 | tee bootrun.log | prefix "[server]" ) &

echo "[dev] 서버가 뜰 때까지 기다리는 중…"
for i in $(seq 1 180); do
  curl -sf localhost:8080/actuator/health >/dev/null 2>&1 && break
  [ "$i" = 180 ] && { echo "[dev] 서버가 3분 안에 뜨지 않았어요. bootrun.log 를 확인해 주세요"; exit 1; }
  sleep 1
done
echo "[dev] 서버 준비됨 → http://localhost:8080"

# 3) 사진 분석 워커
if [ "$WITH_WORKER" = 1 ]; then
  if [ -z "$DATA" ] || [ ! -x "$DATA/.venv/bin/python" ]; then
    echo "[dev] interior-data/.venv 가 없어 워커는 건너뜀"
  else
    ( cd "$DATA" && .venv/bin/python -u scripts/room_worker.py --backend "$WORKER_BACKEND" --photo-dir "$INTERIOR_PHOTO_DIR" 2>&1 | prefix "[worker]" ) &
  fi
fi

# 4) 웹
if [ "$WITH_WEB" = 1 ]; then
  if [ -z "$WEB" ]; then
    echo "[dev] interior-web 폴더가 없어 웹은 건너뜀"
  else
    [ -d "$WEB/node_modules" ] || ( cd "$WEB" && npm install --silent )
    ( cd "$WEB" && npm run dev 2>&1 | prefix "[web]" ) &
    echo "[dev] 웹 → http://localhost:3000"
  fi
fi

echo "[dev] 모두 켰어요. 끄려면 Ctrl+C"
wait
