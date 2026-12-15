#!/usr/bin/env bash
# Despliegue del backend en la VM de OCI.
#
# Uso (dentro de la VM):  bash ~/galibu-backend/scripts/deploy.sh
#
# - La BD (MySQL) corre en el contenedor `galibu-db`, en la misma VM y en la red
#   `galibu`, por lo que la latencia es ~1 ms.
# - Solo se crea el contenedor de BD la primera vez; los datos viven en el
#   volumen `galibu_db_data`.
set -euo pipefail

APP_DIR="${HOME}/galibu-backend"
cd "$APP_DIR"

MYSQL_IMAGE=docker.io/library/mysql:8.4
LOCAL_DB="${LOCAL_DB_NAME:-galibu}"

# Leer credenciales de .env sin incrustarlas en Git. Si se crea una BD nueva
# sin valores, generar secretos aleatorios; el contenedor existente no cambia.
env_value() {
  if [ ! -f .env ]; then return 0; fi
  grep -E "^$1=" .env 2>/dev/null | head -n1 | cut -d= -f2- || true
}

LOCAL_USER="${LOCAL_DB_USER:-$(env_value DB_USER)}"
LOCAL_USER="${LOCAL_USER:-galibu}"
LOCAL_PASS="${LOCAL_DB_PASSWORD:-$(env_value DB_PASSWORD)}"
LOCAL_PASS="${LOCAL_PASS:-$(openssl rand -hex 24)}"
LOCAL_ROOT_PASS="${LOCAL_DB_ROOT_PASSWORD:-$(openssl rand -hex 24)}"

# ---------- 1. Limpieza de espacio (no toca volúmenes ni imágenes en uso) ----------
echo "Limpiando espacio..."
sudo podman image prune -af >/dev/null 2>&1 || true
rm -rf "$HOME"/.gradle/wrapper/dists "$APP_DIR"/build "$APP_DIR"/.gradle 2>/dev/null || true
sudo find /var/log -type f -name "*.log" -size +50M -delete 2>/dev/null || true
sudo journalctl --vacuum-size=100M >/dev/null 2>&1 || true

# ---------- 2. Red compartida backend <-> BD ----------
if ! sudo podman network inspect galibu >/dev/null 2>&1; then
  echo "Creando red galibu..."
  sudo podman network create galibu >/dev/null
fi

# ---------- 3. MySQL local ----------
if ! sudo podman container exists galibu-db 2>/dev/null; then
  echo "Creando contenedor MySQL local..."
  sudo podman volume create galibu_db_data >/dev/null 2>&1 || true
  # Credenciales por archivo temporal 600 (no en argv de podman).
  MYSQL_ENV_FILE="$(mktemp)"
  chmod 600 "$MYSQL_ENV_FILE"
  printf 'MYSQL_DATABASE=%s\nMYSQL_USER=%s\nMYSQL_PASSWORD=%s\nMYSQL_ROOT_PASSWORD=%s\n' \
    "$LOCAL_DB" "$LOCAL_USER" "$LOCAL_PASS" "$LOCAL_ROOT_PASS" > "$MYSQL_ENV_FILE"
  sudo podman run -d --name galibu-db --restart=unless-stopped --network galibu \
    --env-file "$MYSQL_ENV_FILE" \
    -v galibu_db_data:/var/lib/mysql \
    "$MYSQL_IMAGE" >/dev/null
  rm -f "$MYSQL_ENV_FILE"
else
  sudo podman start galibu-db >/dev/null 2>&1 || true
fi

echo "Esperando a MySQL..."
for _ in $(seq 1 60); do
  if sudo podman exec galibu-db mysqladmin ping >/dev/null 2>&1; then
    echo "MySQL listo"
    break
  fi
  sleep 5
done

# ---------- 4. Imagen del backend ----------
echo "Construyendo imagen del backend..."
sudo podman build -t galibu-backend:latest .

# ---------- 4b. Correo de recuperación (Resend) ----------
# Si RESEND_API_KEY llega en el entorno (secret de GitHub exportado por el
# workflow de deploy), se inyecta en .env igual que Firebase. Sin secret se
# conserva el valor manual previo del .env de la VM (si lo hay). Nunca se
# imprime el valor. Ojo: referenciar $RESEND_* en el script del workflow
# rompe la action SSH; por eso la inyección vive aquí.
if [ -n "${RESEND_API_KEY:-}" ]; then
  grep -v '^RESEND_API_KEY=' .env > .env.tmp || true
  mv .env.tmp .env
  printf 'RESEND_API_KEY=%s\n' "$RESEND_API_KEY" >> .env
  echo "Correo (Resend): credenciales inyectadas en .env"
fi
if [ -n "${RESEND_FROM:-}" ]; then
  grep -v '^RESEND_FROM=' .env > .env.tmp || true
  mv .env.tmp .env
  printf 'RESEND_FROM=%s\n' "$RESEND_FROM" >> .env
  echo "Correo (Resend): remitente configurado en .env"
fi

# ---------- 5. Backend ----------
sudo podman rm -f galibu-backend >/dev/null 2>&1 || true
sudo podman run -d --name galibu-backend --restart=unless-stopped \
  --network galibu -p 8080:8080 --env-file .env galibu-backend:latest >/dev/null
sudo podman ps

# ---------- 5b. HTTPS (Caddy) ----------
# Reverse proxy con certificado automático (Let's Encrypt: admite IP y, si
# mañana hay dominio, basta cambiar HTTPS_HOST por el dominio). El 8080 sigue
# publicado durante la transición; se cierra cuando la app ya use HTTPS.
HTTPS_HOST="${HTTPS_HOST:-129.38.111.104}"
# OJO: el Caddyfile va en /tmp (644): bajo $HOME (700) el usuario del
# contenedor no puede leerlo ("permission denied" al arrancar).
printf '{\n\tdefault_sni %s\n}\n%s {\n\ttls force_automate {\n\t\tissuer acme {\n\t\t\tprofile shortlived\n\t\t\tdisable_tlsalpn_challenge\n\t\t}\n\t}\n\treverse_proxy galibu-backend:8080\n\tencode gzip\n}\n' "${HTTPS_HOST}" "${HTTPS_HOST}" > /tmp/Caddyfile.deploy
chmod 644 /tmp/Caddyfile.deploy
sudo podman volume create galibu_caddy_data >/dev/null 2>&1 || true
sudo podman volume create galibu_caddy_config >/dev/null 2>&1 || true
sudo podman rm -f galibu-caddy >/dev/null 2>&1 || true
sudo podman run -d --name galibu-caddy --restart=unless-stopped --network galibu \
  -p 80:80 -p 443:443 \
  -v /tmp/Caddyfile.deploy:/etc/caddy/Caddyfile:ro,z \
  -v galibu_caddy_data:/data:U \
  -v galibu_caddy_config:/config:U \
  docker.io/library/caddy:2 >/dev/null
echo "Caddy iniciado para ${HTTPS_HOST} (revisar certificado en: sudo podman logs galibu-caddy)"
sleep 60
sudo podman logs --tail 80 galibu-caddy 2>&1 | tail -80 || true

# ---------- 6. Health check ----------
for _ in $(seq 1 40); do
  if curl -fsS http://localhost:8080/actuator/health >/dev/null 2>&1; then
    echo "backend UP"
    sudo podman logs --tail 40 galibu-backend 2>&1 | grep -oE "jdbc:mysql://[^/?]+/[^? ]*" | tail -1 || true
    exit 0
  fi
  sleep 5
done

echo "Health check pendiente: revisar 'sudo podman logs galibu-backend'"
exit 1
