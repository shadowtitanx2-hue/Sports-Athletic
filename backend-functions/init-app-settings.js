/**
 * Script administrativo offline/CLI para inicializar de forma segura `appSettings/main`
 * cuando el documento aún NO existe en Firestore.
 *
 * - NO sobrescribe configuraciones existentes (usa transaction.create / verifica existencia).
 * - NO inventa números de WhatsApp (whatsappNumber queda vacío hasta que administración lo configure).
 * - Mantiene deshabilitados parentPortalEnabled e izipayEnabled.
 * - Registra un evento en auditLogs con outcome = SUCCESS.
 *
 * Uso (requiere GOOGLE_APPLICATION_CREDENTIALS apuntando a una cuenta de servicio autorizada
 * y la variable SUPER_ADMIN_UID del propietario verificado):
 *
 *   SUPER_ADMIN_UID=<uid> GOOGLE_APPLICATION_CREDENTIALS=./serviceAccountKey.json node init-app-settings.js
 */

const { initializeApp, applicationDefault } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

const DATABASE_ID = "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854";
const DEFAULT_MAINTENANCE_MESSAGE =
  "Estamos realizando mejoras en nuestra plataforma para brindarte una mejor experiencia deportiva.";
const DEFAULT_WHATSAPP_MESSAGE =
  "Hola, quisiera obtener información sobre las inscripciones de SPORTS ATHLETIC LAMBAYEQUE.";

async function main() {
  const actorUid = (process.env.SUPER_ADMIN_UID || "").trim();
  const actorEmail = (process.env.SUPER_ADMIN_EMAIL || "").trim().toLowerCase();
  if (!actorUid) {
    throw new Error("Define SUPER_ADMIN_UID con el UID verificado de administración antes de ejecutar este script.");
  }

  initializeApp({ credential: applicationDefault() });
  const db = getFirestore(DATABASE_ID);
  const settingsRef = db.collection("appSettings").doc("main");
  const auditRef = db.collection("auditLogs").doc(`log_init_${Date.now()}`);

  const result = await db.runTransaction(async (tx) => {
    const existing = await tx.get(settingsRef);
    if (existing.exists) {
      return { created: false, maintenanceEnabled: Boolean(existing.data()?.maintenanceEnabled) };
    }

    tx.create(settingsRef, {
      timezone: "America/Lima",
      academyName: "Sports Athletic Lambayeque",
      primaryPhone: "",
      pushConfigured: false,
      emailConfigured: false,
      maintenanceEnabled: false,
      maintenanceMessage: DEFAULT_MAINTENANCE_MESSAGE,
      maintenanceEstimatedReturn: "",
      maintenanceUpdatedByUid: actorUid,
      maintenanceUpdatedByName: "Administración",
      maintenanceUpdatedAt: FieldValue.serverTimestamp(),
      whatsappNumber: "",
      whatsappInitialMessage: DEFAULT_WHATSAPP_MESSAGE,
      officialContactInfo: "",
      defaultMonthlyFeePen: 70.0,
      defaultFeeDueDay: 10,
      sportsTopsVisibleToStudents: true,
      sportsTopsVisibleToTeachers: true,
      izipayEnabled: false,
      izipayEnvironment: "PRODUCTION",
      izipayMerchantId: "",
      izipayPublicKey: "",
      izipayEndpoint: "https://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment",
      feeRemindersEnabled: true,
      reminderDaysBeforeDue: 3,
      overdueRemindersEnabled: true,
      announcementPushDefaultEnabled: true,
      parentPortalEnabled: false,
      parentConsentVersion: "2026.1",
      parentConsentSummary:
        "Acceso de solo lectura exclusivamente a la información deportiva y de mensualidades del menor expresamente vinculado y verificado por administración.",
      updatedByUid: actorUid,
      updatedAt: FieldValue.serverTimestamp(),
    });

    tx.create(auditRef, {
      actorUid,
      actorEmail,
      action: "INIT_APP_SETTINGS",
      entityType: "appSettings",
      entityId: "main",
      previousSummary: "Documento inexistente",
      newSummary: "Inicialización segura: maintenanceEnabled=false, parentPortalEnabled=false, izipayEnabled=false, whatsappNumber=sin configurar",
      outcome: "SUCCESS",
      createdAt: FieldValue.serverTimestamp(),
    });

    return { created: true, maintenanceEnabled: false };
  });

  if (result.created) {
    console.log("appSettings/main inicializado correctamente con valores seguros.");
  } else {
    console.log(
      `appSettings/main ya existía (maintenanceEnabled=${result.maintenanceEnabled}). No se modificó ningún campo.`
    );
  }
}

main().catch((err) => {
  console.error("Error inicializando appSettings/main:", err.message || err);
  process.exit(1);
});
