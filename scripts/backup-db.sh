#!/usr/bin/env bash
set -euo pipefail
umask 077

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
chmod 700 "$BACKUP_DIR"

docker exec financialfamily-db pg_dump \
  -U "$DB_USERNAME" \
  -d "$DB_NAME" \
  --no-owner \
  --no-privileges \
  --clean \
  --if-exists | gzip > "$OUT_FILE"

gzip -t "$OUT_FILE"
chmod 600 "$OUT_FILE"

if [[ -n "${BACKUP_ENCRYPTION_KEY:-}" ]] && command -v openssl >/dev/null 2>&1; then
  ENC_FILE="${OUT_FILE}.enc"
  openssl enc -aes-256-cbc -pbkdf2 -salt -in "$OUT_FILE" -out "$ENC_FILE" -pass env:BACKUP_ENCRYPTION_KEY
  rm -f "$OUT_FILE"
  chmod 600 "$ENC_FILE"
  OUT_FILE="$ENC_FILE"
fi

find "$BACKUP_DIR" -maxdepth 1 -type f \( -name 'financialfamily_*.sql.gz' -o -name 'financialfamily_*.sql.gz.enc' \) -mtime +"$RETENTION_DAYS" -delete

echo "[$(date -Iseconds)] Backup OK: $OUT_FILE ($(du -h "$OUT_FILE" | cut -f1))"
