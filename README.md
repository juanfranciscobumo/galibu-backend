# Galibu-BE — Backend de Bues App

API Spring Boot 3 + MySQL + Flyway que es la **fuente de verdad** de Bues App
junto con Room en las apps Android. No hay Firestore para datos de negocio:
Firebase se usa solo para FCM (push) y Storage (fotos/documentos). El correo de
recuperación de contraseña sale por Resend/SMTP, Google Sign-In se verifica con
`GOOGLE_CLIENT_IDS` y los pagos pasan por Bold.

## Requisitos

- JDK 21
- MySQL 8 (en producción, contenedor `galibu-db` en OCI)
- Variables de entorno (nunca commitear secretos; ver `.env` en el servidor)

## Configuración

| Variable | Default / uso |
|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/galibu?...` |
| `DB_USER` / `DB_PASSWORD` | Usuario y clave MySQL (`DB_PASSWORD` obligatoria) |
| `JWT_SECRET` | Firma JWT, mínimo 256 bits |
| `GOOGLE_CLIENT_IDS` | IDs de cliente OAuth separados por coma |
| `MONITOR_USER` / `MONITOR_PASSWORD` | Acceso al monitor (`/monitor`) |
| `BOLD_ENABLED`, `BOLD_API_KEY`, `BOLD_SECRET_KEY`, `BOLD_API_URL`, `BOLD_CALLBACK_URL`, `BOLD_TEST_MODE` | Pasarela Bold |
| `RESEND_API_KEY`, `RESEND_FROM` | Correo de recuperación de contraseña |
| `SESSION_COOKIE_SECURE` | `true` detrás de HTTPS |
| `ACCOUNT_DELETION_GRACE_DAYS`, `ACCOUNT_PURGE_CRON` | Purga diferida de cuentas eliminadas |

`application.yml` importa opcionalmente `application-local.yml` (llaves locales
de Bold) y no contiene secretos reales. `application-local.yml` no se versiona.

## Base de datos y migraciones

Flyway ejecuta `src/main/resources/db/migration` al arrancar. Esquema actual
hasta `V35__support_suggestion_kind.sql`; incluye:

- `V1`–`V8`: usuarios, jobs, categorías, calificaciones, geo, precio sugerido, origen.
- `V9`–`V22`: billetera, Bold, fotos, chat, recuperación de contraseña, suscripciones.
- `V23`–`V31`: métricas/alertas, configuración y auditoría, **`V25` elimina `bids`**,
  postulaciones (`parent_job_id`), fotos `LONGTEXT`, **`V28` código de verificación**,
  soporte, seguridad/revocación.
- `V32`–`V35`: eliminación de cuenta, rotación de refresh tokens, bloqueos/ajuste de
  precios y tipo de sugerencia de soporte.

No existen tablas ni flujos de ofertas/contraofertas (`bids` fue eliminada). Los
campos `counter_offer_*` / `final_price` de `jobs` son residuales y no se usan.

## Flujo de solicitudes (resumen)

- **Publicada/indirecta:** el cliente crea `OPEN`; cada profesional se postula
  con `POST /api/jobs/{id}/apply` (hijo `app_*` en `NEGOTIATING`). Precio y
  detalles se acuerdan **por chat**. El cliente acepta una postulación con
  `POST /api/jobs/{id}/client-accept` (hijo `ACCEPTED`, padre `ASSIGNED` con el
  profesional elegido, hermanas `CANCELLED`).
- **Directa:** el cliente crea con `professionalId` (`NEGOTIATING`). El
  profesional acepta con `POST /api/jobs/{id}/professional-accept` (`ACCEPTED`).
- **Inicio:** `POST /api/jobs/{id}/start` con el código de 6 dígitos del cliente
  (`IN_PROGRESS`). El código solo se expone al cliente con profesional asignado
  y contratación `ACCEPTED`/`ASSIGNED`; es de un solo uso y se consume al iniciar
  (hijo y padre).
- **Fin:** `POST /api/jobs/{id}/finish` (`COMPLETED`, padre `CLOSED`), con
  calificación opcional. Calificaciones recíprocas independientes con
  `POST /api/jobs/{id}/ratings`.
- **Cancelación:** cancelar una solicitud padre cancela todas sus postulaciones
  hijas activas (`NEGOTIATING`, `ACCEPTED` e `IN_PROGRESS`), cierra sus chats y
  notifica a cada profesional. Cancelar una postulación `ACCEPTED` devuelve el
  padre a `OPEN` sin profesional asignado.
- Las transiciones mutadoras usan bloqueo pesimista (`findByIdForUpdate`) para
  evitar dobles aceptaciones, postulaciones duplicadas, doble uso del código y
  promedios de calificación perdidos por concurrencia.

## Endpoints principales

Autenticación (`/api/auth`): `POST /register`, `/login`, `/google`,
`/reactivate`, `/reactivate-google`, `/logout`, `/refresh`, `/forgot-password`,
`/reset-password`.

Jobs (`/api/jobs`):

```bash
GET    /api/jobs/open                          # marketplace OPEN
GET    /api/jobs?clientId=...&professionalId=...
GET    /api/jobs/{id}
POST   /api/jobs                               # crear solicitud / consulta directa
PATCH  /api/jobs/{id}/cancel                   # cancelar (participante)
DELETE /api/jobs/{id}                          # borrar solicitud sin postulaciones
POST   /api/jobs/{id}/accept                   # compat: equivale a apply
POST   /api/jobs/{id}/apply                    # profesional se postula
POST   /api/jobs/{id}/client-accept            # cliente acepta postulación
POST   /api/jobs/{id}/professional-accept      # profesional acepta consulta directa
POST   /api/jobs/{id}/reject                   # cliente rechaza postulación
POST   /api/jobs/{id}/start                    # { verificationCode }
POST   /api/jobs/{id}/finish                   # { stars?, comment? }
```

Otros grupos:

- `/api/jobs/{id}/ratings` (POST, GET), `/api/users/{id}/ratings` (GET)
- `/api/jobs/{id}/chats` (GET, POST), `/api/jobs/{id}/chats/read`,
  `/api/chats/unread`, `/api/jobs/{id}/typing`
- `/api/users/me`, `/api/users/professionals`, `/api/users/{id}`
- `/api/geo/*`, `/api/storage/upload`, `/api/storage/upload-multiple`
- `/api/devices/token`, `/api/presence/*`, `/api/sync/state`,
  `/api/subscription/*`, `/api/wallet/bold/*`, `/api/support/*`
- `/api/config/public`, `/api/monitor/*` (monitor y admin), `/actuator/health`

## Desarrollo y pruebas

```bash
./gradlew test --console=plain
./gradlew bootRun
```

Tests: JUnit 5 + Mockito (JobService, RatingService, etc.). El backend escucha
en `http://localhost:8080`; en producción va detrás de Caddy con HTTPS en OCI
VM + Podman (`/home/opc/galibu-backend`, `scripts/deploy.sh`). El deploy se
dispara con el workflow `deploy-oci.yml` al hacer push a `main`.

## Relacionados

- Frontend Bues App: repo `galibu-frontend` (`:client-app`, `:professional-app`, `:core`).
- Documento de arquitectura, diagramas y pendientes:
  `galibu-frontend/docs/refactor/arquitectura-y-flujos.md`.
- Mockups de referencia: `galibu-frontend/docs/mockups/index.html`.
