# Sports Athletic Lambayeque — Arquitectura y Guía Operativa

Aplicación Android nativa (Kotlin + Jetpack Compose + Material 3 + Firebase Firestore + Credential Manager Google Sign-In + Firebase AI Logic) para la **Escuela de Básquetbol Sports Athletic Lambayeque**.

## 1. Estructura del Proyecto

- `app/src/main/java/com/example/model/`
  - `SportsModels.kt`: Modelos de dominio Firestore (`UserAccount`, `MemberInvite`, `Discipline`, `Category`, `TrainingGroup`, `Facility`, `ScheduleTemplate`, `ClassSession`, `ScheduleChangeRequest`, `AttendanceRecord`, `Announcement`, `AnnouncementVersion`, `NotificationDelivery`, `NotificationAcknowledgement`, `NotificationPreference`, `AcademyEvent`, `EnrollmentRequest`, `WebsiteContent`, `AcademySettings`, `AuditLogEntry`).
  - `PublicCatalog.kt`: Datos institucionales verificados desde el escudo oficial, flyers y fotografías reales de jugadores (WhatsApp `934 349 867`, sede `Coliseo Deportivo I.E. N° 10104 Juan Fanning García`, categorías `Baby-Basket`, `Mini-Basket`, `Infantiles`, `Cadetes`, `U21-U23`, auspiciadores y torneo Trilce 2024).
- `app/src/main/java/com/example/security/`
  - `AppCheckConfig.kt`: Inicialización obligatoria de Firebase App Check antes de llamadas de red/Firebase.
  - `AuthManager.kt`: Flujo Google Sign-In vía Jetpack Credential Manager (`GetSignInWithGoogleOption` / `GetGoogleIdOption`), reautenticación obligatoria para operaciones críticas (`reauthenticateWithGoogle`) y cierre de sesión con `NonCancellable`.
  - `AuthSecurityHelpers.kt`: Validación de correo de referencia (`validateOptionalEmailHint`) y enrutamiento estricto por rol/estado autorizado desde servidor (`resolveAuthorizedDestination`).
  - `CryptoAccessGenerator.kt`: Generador criptográfico (`SecureRandom`, mínimo 20 caracteres, 4 clases de caracteres) + hash `SHA-256` para códigos temporales de invitación y restablecimiento (nunca en texto plano).
- `app/src/main/java/com/example/data/`
  - `AuthProfileRepository.kt`, `ScheduleRepository.kt`, `NoticeRepository.kt`, `AcademyOperationsRepository.kt`, `AiAssistantRepository.kt`, `LocalPreferencesStore.kt`.
- `app/src/main/java/com/example/ui/`
  - `publicsite/PublicPortalScreens.kt` & `PublicPortalComponents.kt`: Sitio público sin login requerido con acceso separado entre **Inscribirme** y **Iniciar sesión** / **Portal**, galería oficial de jugadores (`PhotoLightboxDialog`), categorías, auspiciadores, FAQ y contacto WhatsApp.
  - `auth/AuthSignInScreen.kt` & `AuthScreens.kt`: Pantalla de acceso con identidad deportiva (modos separados *Iniciar sesión* vs *Inscribirme*, validación de correo, diálogo de ayuda/recuperación Google, Google Sign-In + "Recordar correo" en DataStore), portal de Invitado/Inscripciones, bloqueo de cuentas `INACTIVE`/`SUSPENDED` y modal obligatorio de activación en primer acceso (`FirstAccessSetupModal`).
  - `components/MandatoryNoticeModal.kt`: Modal bloqueante no cerrable con temporizador de lectura de 5 segundos respaldado en servidor (`openedAt + 5s <= request.time` en `firestore.rules`) y verificación de desplazamiento hasta el final.
  - `admin/`: `AdminShell.kt`, `AdminAgendaAndScheduleScreen.kt`, `AdminCatalogAndAttendanceScreen.kt`, `AdminCommsAndCmsScreen.kt`, `AdminReportsAndUsersScreen.kt`, `AdminUsersScreen.kt`, `AdminUserCards.kt`, `AdminUserDialogs.kt`.
  - `teacher/TeacherPortalScreens.kt` y `student/StudentPortalScreens.kt`.
- `backend-functions/`: Módulo Node.js con **Firebase Admin SDK** (`assignSuperAdminClaim`, `createManagedUser`, `updateUserAccessStatus`, `protectSuperAdminDocument` y script `bootstrap-super-admin.js`).

## 2. Administrador Principal (`SUPER_ADMIN`), Reglas y Firebase Admin SDK

- Base de datos Firestore nombrada en `app/src/main/res/values/firebase_applet_config.xml` (`firestore_database_id = ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854`).
- **Administrador principal (`eltails9000@gmail.com`)**:
  - Protegido en `firestore.rules` mediante `isSuperAdmin()` (`email_verified == true && email == 'eltails9000@gmail.com'`, custom claim `role == 'SUPER_ADMIN'` o `/superAdmins/{uid}`).
  - Los administradores normales (`ADMIN`) no pueden crear otros `ADMIN`, ni editar, suspender, desactivar, degradar o eliminar al `SUPER_ADMIN`.
  - Operaciones sensibles (crear `ADMIN`, suspender/desactivar cuentas, cambiar roles administrativos, restablecer accesos, regenerar/revocar invitaciones) exigen **reautenticación con Google** y generan registros en `auditLogs`.
- **Despliegue externo de Cloud Functions (Firebase CLI / proyecto Blaze)**:
  1. `cd backend-functions && npm install`
  2. `firebase deploy --only functions`
  3. Una vez que el titular inicie sesión con Google (`eltails9000@gmail.com`) o tenga cuenta verificada en Firebase Auth, ejecutar con credenciales de servicio:
     `FIREBASE_DATABASE_ID=ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854 node backend-functions/bootstrap-super-admin.js`
- **Inicialización del Catálogo**: Desde **Panel Admin -> Agenda** o **Catálogo**, el botón **"Inicializar Catálogo Oficial"** crea en Firestore la disciplina Básquetbol, las 5 categorías oficiales, la sede Juan Fanning García y la configuración base en `America/Lima`.

## 3. Notificaciones Externas (Estado Real)

- Las notificaciones internas en tiempo real, auditoría de seguridad y bloqueo obligatorio de 5 segundos operan al 100% con Firestore.
- Los envíos de invitación/restablecimiento por correo desde la app abren el cliente de correo del dispositivo (`ACTION_SENDTO`) con código temporal seguro sin almacenar contraseñas en texto plano; el envío automático sin intervención del operador requiere desplegar `backend-functions` con proveedor SMTP/Cloud Functions.

## 4. Pruebas

- Pruebas de reglas Firestore: `FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js`
- Pruebas unitarias JVM: `./gradlew :app:testDebugUnitTest --tests "com.example.SportsCoreUnitTest" --tests "com.example.ExampleUnitTest"`
