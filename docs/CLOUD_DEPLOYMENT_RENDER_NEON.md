# Despliegue Gratuito en la Nube — Render + Neon PostgreSQL 17

Esta guía elimina la dependencia de tu computadora Windows como servidor temporal usando una arquitectura **sin tarjeta de crédito**, **sin vencimiento de 30 días en base de datos** y con **HTTPS público**.

## Arquitectura seleccionada

| Componente | Proveedor | Plan | Límites principales |
|---|---|---|---|
| Backend REST (`backend-api/`) | **Render** (Docker Web Service) | Free | 750 h/mes (1 servicio), 0.1 CPU, 512 MB RAM, HTTPS `*.onrender.com`, se duerme tras 15 min inactivo (arranque en frío ~30–60 s). |
| PostgreSQL 17 persistente | **Neon** | Free | 1 GB persistente por proyecto, 100 CU-h/mes, 5 GB egress/mes, **sin expiración de 30 días**, TLS obligatorio, scale-to-zero tras 5 min. |
| Rate limiting distribuido (opcional) | **Upstash Redis** | Free | 250 MB, 500,000 comandos/mes, 10 GB/mes, TLS (`rediss://`). En instancia única de Render Free puedes usar `RATE_LIMIT_STORE=memory`. |

> **Importante:** **NO** uses PostgreSQL Free de Render. Expira estrictamente a los 30 días (+14 días de gracia) y elimina todos los datos permanentemente.

---

## Paso 1. Crear base de datos persistente en Neon (gratis, sin tarjeta)

1. Crea una cuenta en https://neon.tech con GitHub o Google.
2. Crea un proyecto nuevo con **PostgreSQL 17** (región cercana, ej. US East / Ohio).
3. Copia la cadena de conexión **Connection string** (con `sslmode=require`).
4. **Respaldo:** El plan gratuito no sustituye respaldos propios. Programa exportaciones periódicas con `pg_dump` desde tu máquina local (solo lectura) o usa ramas de Neon antes de aplicar migraciones.

## Paso 2. Ejecutar migraciones versionadas de forma segura (solo cuando lo autorices)

Las migraciones en `backend-api/src/db/migrations/` son **aditivas y no destructivas**:
1. `001_init_schema.sql` (esquema inicial)
2. `002_access_recovery.sql` (columna `must_reset_access_code` + índice)
3. `003_super_admin_recovery.sql` (índice único `SUPER_ADMIN` + tabla aislada `super_admin_recovery_challenges`)

Desde tu computadora con la URL de Neon en variables de entorno temporales (nunca en Git):

```bash
cd backend-api
export NODE_ENV=production
export DATABASE_URL="postgres://<USER>:<PASSWORD>@<HOST>.neon.tech/<DB>?sslmode=require"
export PG_SSL=true
export PG_SSL_REJECT_UNAUTHORIZED=true
npm run migrate
```

O en Windows PowerShell:

```powershell
cd backend-api
$env:NODE_ENV="production"
$env:DATABASE_URL="postgres://<USER>:<PASSWORD>@<HOST>.neon.tech/<DB>?sslmode=require"
$env:PG_SSL="true"
$env:PG_SSL_REJECT_UNAUTHORIZED="true"
npm run migrate
```

*(También puedes ejecutar `node dist/db/migrateCli.js` desde una shell dentro del contenedor Docker porque el `Dockerfile` ya incluye `/app/dist/db/migrations`.)*

## Paso 3. Crear clave de cuenta de servicio Firebase Admin (NUNCA subir a Git)

1. En Firebase Console → *Project Settings* → *Service accounts* → *Generate new private key*.
2. Mantén ese archivo JSON fuera del repositorio.
3. Pégalo como variable secreta **`FIREBASE_SERVICE_ACCOUNT_JSON`** en el panel de Render (o codificado en base64 en `FIREBASE_SERVICE_ACCOUNT_BASE64`).

## Paso 4. Desplegar `backend-api/` en Render con `render.yaml`

1. Sube tus cambios (incluyendo `render.yaml`, `backend-api/Dockerfile` y los cambios del backend) a tu repositorio de GitHub (sin `.env`, sin `google-services.json`, sin JSON de cuenta de servicio).
2. En https://dashboard.render.com → **New** → **Blueprint** → conecta tu repositorio.
3. Render detectará `render.yaml` en la raíz y creará el servicio **`sports-athletic-api`** (plan `free`, Docker, health check `/api/v1/health`).
4. Configura manualmente las variables marcadas con `sync: false`:
   - `DATABASE_URL`: la URL de Neon con `sslmode=require`.
   - `FIREBASE_SERVICE_ACCOUNT_JSON`: el JSON completo de tu cuenta de servicio Firebase Admin.
   - `ALLOWED_ORIGINS`: orígenes web autorizados (ej. `https://app.sportsathleticlambayeque.pe`). La app Android nativa no envía `Origin`.
5. Verifica que queden desactivados:
   - `APP_CHECK_MODE=off` (cambiar a `monitor` solo tras registrar SHA-256 / Play Integrity).
   - `IZIPAY_LIVE_ENABLED=false`
   - `SUPER_ADMIN_RECOVERY_ENABLED=false`
   - `AUTO_MIGRATE=false`
6. Al finalizar el despliegue, copia tu URL pública HTTPS (formato `https://<tu-servicio>.onrender.com`) y comprueba:
   ```bash
   curl https://<tu-servicio>.onrender.com/api/v1/health
   ```
   Debe responder `{"status":"ok","database":"pg","apiVersion":"v1"}`.

## Paso 5. Conectar la app Android sin IP local

El proyecto mantiene `DEBUG` para pruebas locales y exige HTTPS sin IP privada ni `localhost` en `RELEASE`.

Para compilar un APK/AAB apuntando a tu servicio de Render **sin editar código**:

```bash
./gradlew :app:assembleRelease -PBACKEND_API_BASE_URL_RELEASE=https://<tu-servicio>.onrender.com/api/v1/
```

O en PowerShell (también para probar en debug contra Render):

```powershell
$env:DEBUG_BACKEND_BASE_URL="https://<tu-servicio>.onrender.com/api/v1/"
.\gradlew.bat :app:assembleDebug
```

> El cliente OkHttp de `BackendApiClient.kt` usa `connectTimeout=30s`, `readTimeout=65s`, `writeTimeout=35s`, `callTimeout=75s` para tolerar el arranque en frío de Render Free (30–60 s).

## Diagnóstico rápido de login en la nube

| Síntoma | Causa probable | Solución |
|---|---|---|
| Timeout la primera vez tras >15 min | Render Free despertando de suspensión | Esperar 30–60 s y reintentar; revisar `/api/v1/health`. |
| HTTP `503 AUTH_SERVICE_UNAVAILABLE` | Falta o es inválido `FIREBASE_SERVICE_ACCOUNT_JSON` | Verificar JSON completo en variables de entorno de Render y reiniciar servicio. |
| HTTP `401 TOKEN_EXPIRED` / `TOKEN_INVALID` | Reloj del dispositivo desfasado o proyecto Firebase distinto | Confirmar que `FIREBASE_PROJECT_ID` coincide con `app/google-services.json`. |
| HTTP `403 EMAIL_UNVERIFIED` | Correo no confirmado en Firebase Auth | Confirmar el enlace enviado por correo y reintentar. |
| `needsActivation: true` / `PROFILE_NOT_FOUND` | Usuario existe en Firebase Auth pero aún no en tabla `users` de PostgreSQL | Activar mediante invitación/código o migración autorizada de usuarios. |
| HTTP `403 ACCOUNT_SUSPENDED` | Estado en PostgreSQL distinto de `ACTIVE` | Revisar `status` del usuario en tabla `users`. |
| HTTP `403 APP_CHECK_INVALID` | `APP_CHECK_MODE=enforce` sin token registrado | Mantener `off` o `monitor` hasta configurar Play Integrity / debug token. |
