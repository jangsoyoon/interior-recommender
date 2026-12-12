#!/bin/sh
# PostgreSQL 컨테이너가 빈 볼륨으로 처음 켜질 때 한 번만 실행된다 (/docker-entrypoint-initdb.d).
# interior-api/data/interior-db.dump 가 있으면 복원하고, 없으면 빈 DB 로 둔다 (서버가 켜질 때 Flyway 가 스키마를 만든다).
set -e
DUMP=/seed/interior-db.dump
if [ -f "$DUMP" ]; then
  echo "[db-init] $DUMP 복원 중…"
  pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --no-owner "$DUMP"
  echo "[db-init] 복원 완료"
else
  echo "[db-init] 덤프가 없어 빈 DB 로 시작합니다 (data/interior-db.dump 를 두면 처음 켤 때 복원)"
fi
