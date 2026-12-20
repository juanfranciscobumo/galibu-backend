#!/usr/bin/env bash
# Respaldo de la BD local (contenedor galibu-db) en la misma VM.
#
# Uso (dentro de la VM):  bash ~/galibu-backend/scripts/backup-db.sh
# Los archivos quedan en ~/galibu-backups/ y se conservan los últimos 14.
#
# Si existe /tmp/galibu_dump.sql (volcado de la migración desde Aiven) se
# conserva una copia comprimida como galibu-premigracion.sql.gz.
set -euo pipefail

APP_DIR="${HOME}/galibu-backend"
cd "$APP_DIR" 2>/dev/null || true

BACKUP_DIR="${HOME}/galibu-backups"
KEEP=14
LOCAL_DB="${LOCAL_DB_NAME:-galibu}"
MYSQL_IMAGE=docker.io/library/mysql:8.4

# Credenciales de la app desde .env (nunca en argv). La contraseña root del
# contenedor se generó aleatoriamente al crearlo y no se conserva, por lo que
# el respaldo usa el usuario de la aplicación, que tiene permisos sobre su BD.
env_value() {
  if [ ! -f .env ]; then return 0; fi
  grep -E "^$1=" .env 2>/dev/null | head -n1 | cut -d= -f2- || true
}

LOCAL_USER="${LOCAL_DB_USER:-$(env_value DB_USER)}"
LOCAL_USER="${LOCAL_USER:-galibu}"
LOCAL_PASS="${LOCAL_DB_PASSWORD:-$(env_value DB_PASSWORD)}"
if [ -z "$LOCAL_PASS" ]; then
  echo "ERROR: falta DB_PASSWORD en .env; no se puede respaldar." >&2
  exit 1
fi

mkdir -p "$BACKUP_DIR"
DATE=$(date +%Y%m%d-%H%M%S)
OUT="$BACKUP_DIR/galibu-$DATE.sql.gz"

# Archivo temporal 600 para pasar MYSQL_PWD al contenedor sin exponerlo en ps.
ENV_FILE="$(mktemp)"
chmod 600 "$ENV_FILE"
trap 'rm -f "$ENV_FILE"' EXIT
printf 'MYSQL_PWD=%s\n' "$LOCAL_PASS" > "$ENV_FILE"

echo "Respaldando $LOCAL_DB en $OUT..."
if ! sudo podman exec --env-file "$ENV_FILE" galibu-db mysqldump -u"$LOCAL_USER" \
  --single-transaction --quick --routines --triggers --no-tablespaces \
  --set-gtid-purged=OFF "$LOCAL_DB" | gzip -9 > "$OUT"; then
  echo "ERROR: mysqldump falló" >&2
  rm -f "$OUT"
  exit 1
fi

if [ ! -s "$OUT" ]; then
  echo "ERROR: el respaldo quedó vacío"
  rm -f "$OUT"
  exit 1
fi
echo "Respaldo: $(du -h "$OUT" | cut -f1)"

# Conservar el volcado original de la migración (si aún está en /tmp).
PRE="$BACKUP_DIR/galibu-premigracion.sql.gz"
if [ -s /tmp/galibu_dump.sql ] && [ ! -s "$PRE" ]; then
  gzip -9 -c /tmp/galibu_dump.sql > "$PRE"
  echo "Volcado de migración conservado en $PRE"
fi

echo "Rotación (máx. $KEEP respaldos)..."
ls -1t "$BACKUP_DIR"/galibu-2*.sql.gz 2>/dev/null | tail -n +$((KEEP + 1)) | while read -r old; do
  rm -f "$old"
  echo "Eliminado: $old"
done

ls -lh "$BACKUP_DIR"
