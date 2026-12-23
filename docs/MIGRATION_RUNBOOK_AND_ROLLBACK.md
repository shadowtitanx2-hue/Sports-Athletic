# Runbook de Migración y Rollback — SPORTS ATHLETIC LAMBAYEQUE

## 1. Arquitectura Objetivo
- **Identidad y Autenticación**: Firebase Authentication (Google Sign-In / Email+Password + `emailVerified` + ID Token Bearer JWT).
- **Lógica de Negocio, Autorización y Datos**: Backend propio Node.js 20 + TypeScript (`/backend-api`, API REST v1) respaldado por PostgreSQL (`001_init_schema.sql`).
- **Cliente Android**: Jetpack Compose + MVVM + Retrofit + OkHttp (`FirebaseAuthInterceptor`, `RealtimeSyncBus`), sin consultas directas a Firestore ni Cloud Functions para operaciones operativas.
- **Preservados sin cambio**:
  - `Firebase.ai` (`AiAssistantRepository`)
  - `AppCheckConfig`
  - `LocalPreferencesStore` (DataStore local de preferencias del dispositivo)
  - `IZIPAY_LIVE_ENABLED=false` hasta contar con credenciales comerciales configuradas en servidor.

---

## 2. Variables de Entorno y Secretos

### Backend (`/backend-api`)
Configurar en el entorno del servidor (nunca versionar secretos reales en Git):
- `NODE_ENV=production`
- `PORT=8080`
- `DATABASE_URL=postgres://<usuario>:<password>@<host>:5432/<db>`
- `PG_SSL=true`
- `FIREBASE_PROJECT_ID=gen-lang-client-0793346512`
- `QR_SIGNING_SECRET=<secreto HMAC aleatorio mínimo 32 caracteres>`
- `IZIPAY_LIVE_ENABLED=false`
- `ALLOWED_ORIGINS=https://sportsathleticlambayeque.example`
- `RATE_LIMIT_WINDOW_MS=60000`
- `RATE_LIMIT_MAX_REQUESTS=120`

### Cliente Android (`Secrets` panel / `.env`)
- `BACKEND_API_BASE_URL=https://<tu-dominio-o-tunel-staging>/` (terminado en `/`, por defecto `http://10.0.2.2:8080/` para emulador local).

---

## 3. Procedimiento de Despliegue en Staging / Cutover

1. **Provisionar PostgreSQL y aplicar migraciones de esquema**:
   ```bash
   npm --prefix backend-api ci
   npm --prefix backend-api run typecheck
   npm --prefix backend-api run migrate
   ```

2. **Exportar datos existentes de Firestore (lectura segura desde entorno autorizado)** a un archivo JSON compatible con `FirestoreExportBundle` (`/backend-api/src/migrators/firestoreToPostgresMigrator.ts`).

3. **Ejecutar migrador idempotente y verificar paridad**:
   ```bash
   npm --prefix backend-api run migrate:firestore -- --file ./export_firestore.json
   ```
   - El migrador opera dentro de una única transacción (`ON CONFLICT ... DO UPDATE`) por lo que puede re-ejecutarse sin duplicar registros.
   - Verifica `PARITY_REPORT.ok === true` y `PARITY_REPORT.feesSumMatches === true`.
   - Para solo auditar paridad sin escribir: agregar `--verify-only`.

4. **Levantar servicio backend y validar Smoke Checks**:
   ```bash
   npm --prefix backend-api run build
   npm --prefix backend-api start
   ```
   Verificar:
   - `GET /api/v1/health` → `200 OK` (`status: "ok"`, `database: "connected"`).
   - `GET /api/v1/public/app-status` → `200 OK` (sin campos privados como `izipayMerchantId`).
   - `GET /api/v1/academy/settings` sin token → `401 UNAUTHENTICATED`.

5. **Compilar y distribuir APK conectado al Backend**:
   - Configurar `BACKEND_API_BASE_URL` en el panel de Secrets de AI Studio / CI.
   - Ejecutar `./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon`.

---

## 4. Plan de Contingencia y Rollback Controlado

1. **Antes del cutover de tráfico**:
   - El proyecto Firestore (`ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854`) y `firestore.rules` se mantienen intactos sin modificaciones destructivas durante la ventana de estabilización.
2. **Rollback ante incidente severo en backend/PostgreSQL**:
   - Detener el servicio Node.js o drenar el tráfico en el balanceador manteniendo un snapshot lógico `pg_dump` de cualquier escritura generada durante la ventana.
   - Si existe base previa congelada, restaurar el artefacto APK previo etiquetado (`git tag` anterior a la migración) mientras se corrige el incidente en staging.
   - Re-sincronizar deltas capturados en PostgreSQL una vez restaurado el servicio.
3. **Verificación de seguridad post-incidente**:
   - Confirmar que `audit_logs` permanece intacto (`trg_audit_logs_immutable`).
   - Confirmar que `IZIPAY_LIVE_ENABLED` sigue en `false` hasta validación manual de firmas HMAC-SHA256.
