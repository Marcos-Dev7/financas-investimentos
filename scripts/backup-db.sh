#!/usr/bin/env bash
set -euo pipefail

APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACKUP_DIR="${BACKUP_DIR:-$APP_DIR/backups}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"

if [[ -f "$APP_DIR/.env" ]]; then
  set -a
  # shellcheck disable=SC1091
  source "$APP_DIR/.env"
  set +a
fi

DB_NAME="${DB_NAME:-financialfamily}"
DB_USERNAME="${DB_USERNAME:-financialfamily}"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
OUT_FILE="$BACKUP_DIR/financialfamily_${TIMESTAMP}.sql.gz"

mkdir -p "$BACKUP_DIR"

docker exec financialfamily-db pg_dump \
  -U "$DB_USERNAME" \
  -d "$DB_NAME" \
  --no-owner \
  --no-privileges \
  --clean \
  --if-exists | gzip > "$OUT_FILE"

gzip -t "$OUT_FILE"
find "$BACKUP_DIR" -maxdepth 1 -type f -name 'financialfamily_*.sql.gz' -mtime +"$RETENTION_DAYS" -delete

echo "[$(date -Iseconds)] Backup OK: $OUT_FILE ($(du -h "$OUT_FILE" | cut -f1))"
