/**
 * SPORTS ATHLETIC LAMBAYEQUE — Pure Notification Policy & Payload Helpers
 * Shared by Cloud Functions (backend-functions/index.js) and Node unit tests.
 * Zero Firebase Admin side effects on import.
 */

const CATEGORY_TO_CHANNEL = Object.freeze({
  FINANCIAL: "fees_privacy_channel",
  REMINDER: "fees_privacy_channel",
  PAYMENT_CONFIRMATION: "fees_privacy_channel",
  CALL_UPS: "call_ups_channel",
  LINEUP: "call_ups_channel",
  TOURNAMENTS: "tournaments_channel",
  COMPETITION: "tournaments_channel",
  MATCH_RESULT: "tournaments_channel",
  TRAININGS: "trainings_channel",
  SCHEDULE_CHANGE: "trainings_channel",
  CALENDAR: "trainings_channel",
  VIDEOS: "sports_tv_channel",
  SPORTS_TV: "sports_tv_channel",
  ANNOUNCEMENTS: "announcements_channel",
  NOTICE: "announcements_channel",
  EVENT: "announcements_channel",
  ADMINISTRATIVE: "administrative_channel",
  ADMIN: "administrative_channel",
  EVALUATIONS: "sports_privacy_channel",
  ATTENDANCE: "sports_privacy_channel",
  ACHIEVEMENTS: "sports_privacy_channel",
  SPORTS: "sports_privacy_channel",
});

const INVALID_TOKEN_CODES = new Set([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token",
]);

function normalizeRole(role) {
  return String(role || "").trim().toUpperCase();
}

function isAdminRole(role) {
  const r = normalizeRole(role);
  return r === "ADMIN" || r === "SUPER_ADMIN";
}

function resolveChannelId(category, isSensitiveFee = false) {
  if (isSensitiveFee) return "fees_privacy_channel";
  const key = String(category || "").trim().toUpperCase();
  return CATEGORY_TO_CHANNEL[key] || "general_channel";
}

function sanitizeLockscreenCopy(category, isSensitiveFee = false) {
  const key = String(category || "").trim().toUpperCase();
  if (isSensitiveFee || ["FINANCIAL", "REMINDER", "PAYMENT_CONFIRMATION"].includes(key)) {
    return "Tienes una actualización en tus mensualidades. Abre la app para ver los detalles.";
  }
  if (["CALL_UPS", "LINEUP"].includes(key)) {
    return "Tienes una nueva convocatoria disponible. Abre la app para ver los detalles.";
  }
  if (["TOURNAMENTS", "COMPETITION", "MATCH_RESULT"].includes(key)) {
    return "Nueva actualización de torneos y competencias. Abre la app para revisar.";
  }
  if (["TRAININGS", "SCHEDULE_CHANGE", "CALENDAR"].includes(key)) {
    return "Actualización en tu agenda de entrenamientos. Abre la app para revisar.";
  }
  if (["VIDEOS", "SPORTS_TV"].includes(key)) {
    return "Nuevo contenido disponible en SPORTS TV.";
  }
  return "Tienes una nueva notificación de Sports Athletic Lambayeque.";
}

/**
 * Determines whether a user account is eligible to receive an institutional push notification.
 * Enforces:
 * - ACTIVE status (blocks SUSPENDED, INACTIVE, DELETED)
 * - Firebase Auth emailVerified === true (when authRecord provided or user.emailVerified field set)
 * - Excludes GUEST accounts on ALL broadcasts
 * - Excludes PARENT unless parentPortalEnabled === true
 * - ALWAYS includes publishing ADMIN/SUPER_ADMIN (creatorUid) and peer active verified admins
 *   on institutional broadcasts so publishers confirm receipt on all their devices.
 */
function isEligibleRecipient(user, options = {}) {
  if (!user || !user.uid) return false;
  const status = String(user.status || "").trim().toUpperCase();
  if (status !== "ACTIVE") return false;
  if (user.deleted === true) return false;

  const role = normalizeRole(user.role);
  if (role === "GUEST" || !role) return false;

  if (options.emailVerified === false || user.emailVerified === false) return false;

  if (role === "PARENT" && options.parentPortalEnabled !== true) return false;

  const creatorUid = String(options.creatorUid || "").trim();
  const includeAdmins = options.includeAdmins !== false;
  const isCreator = Boolean(creatorUid) && user.uid === creatorUid;
  const isInstitutionalAdmin = includeAdmins && isAdminRole(role);

  if (isCreator) return true;

  const audience = String(options.targetAudience || "ALL").trim().toUpperCase();
  switch (audience) {
    case "ALL":
      return true;
    case "STUDENTS":
      return role === "STUDENT" || isInstitutionalAdmin;
    case "TEACHERS":
      return role === "TEACHER" || isInstitutionalAdmin;
    case "GROUP":
      return (Boolean(options.groupId) && user.groupId === options.groupId) || isInstitutionalAdmin;
    case "CATEGORY":
      return (Boolean(options.categoryId) && user.categoryId === options.categoryId) || isInstitutionalAdmin;
    case "DISCIPLINE":
      return (Boolean(options.disciplineId) && user.disciplineId === options.disciplineId) || isInstitutionalAdmin;
    default:
      return false;
  }
}

function resolveAllowedByPreferences(pref, category, isMandatory = false) {
  if (!pref || pref.allowPush !== true) return false;
  if (isMandatory) return true;
  const muted = Array.isArray(pref.mutedCategories)
    ? pref.mutedCategories.map((c) => String(c || "").trim().toUpperCase())
    : [];
  const normalizedCat = String(category || "").trim().toUpperCase();
  return !muted.includes(normalizedCat);
}

function buildStableDedupeKey(eventType, entityId, versionOrDate, recipientUid) {
  const safe = (v) => String(v || "").trim().replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 64);
  return `${safe(eventType)}_${safe(entityId)}_${safe(versionOrDate)}_${safe(recipientUid)}`.slice(0, 180);
}

function buildPushMessagePayload({
  targetUid,
  dedupeKey,
  eventType,
  entityId,
  title,
  body,
  category,
  targetTab,
  isSensitiveFee = false,
  isMandatory = false,
}) {
  return {
    data: {
      targetUid: String(targetUid || ""),
      dedupeKey: String(dedupeKey || ""),
      eventType: String(eventType || ""),
      title: String(title || "Sports Athletic Lambayeque").slice(0, 140),
      body: String(body || "").slice(0, 260),
      category: String(category || "ADMINISTRATIVE").trim().toUpperCase(),
      targetTab: String(targetTab || "NOTIFICATIONS").trim().toUpperCase(),
      entityId: String(entityId || ""),
      sensitiveFee: isSensitiveFee ? "true" : "false",
      mandatory: isMandatory ? "true" : "false",
      channelId: resolveChannelId(category, isSensitiveFee),
      publicSummary: sanitizeLockscreenCopy(category, isSensitiveFee),
    },
    android: {
      priority: "high",
    },
  };
}

/**
 * Summarizes FCM multicast response honestly:
 * distinguishes FCM-accepted count vs failed/invalid tokens.
 * Never claims a notification was received or displayed on a physical device.
 */
function summarizeDispatchResults(tokens, response) {
  const responses = Array.isArray(response && response.responses) ? response.responses : [];
  const invalidTokenDocs = [];
  let acceptedByFcm = 0;
  let failedCount = 0;
  const errorCodes = {};

  responses.forEach((r, idx) => {
    if (r && r.success) {
      acceptedByFcm += 1;
    } else {
      failedCount += 1;
      const code = String((r && r.error && r.error.code) || "unknown");
      errorCodes[code] = (errorCodes[code] || 0) + 1;
      if (INVALID_TOKEN_CODES.has(code) && tokens[idx]) {
        invalidTokenDocs.push(tokens[idx]);
      }
    }
  });

  return {
    totalTokens: tokens.length,
    acceptedByFcm,
    failedCount,
    invalidTokenCount: invalidTokenDocs.length,
    invalidTokenDocs,
    errorCodes,
    status: acceptedByFcm > 0
      ? (failedCount > 0 ? "PARTIAL_FCM_ACCEPTED" : "FCM_ACCEPTED")
      : (tokens.length === 0 ? "NO_TOKENS" : "FAILED"),
    deliveryNote: "FCM_ACCEPTED indica aceptación por Firebase Cloud Messaging; no confirma recepción física en el dispositivo.",
  };
}

function buildEventCopy(eventType, entityTitle = "") {
  const clean = String(entityTitle || "").trim();
  switch (String(eventType || "").trim().toUpperCase()) {
    case "TOURNAMENT_PUBLISHED":
      return {
        title: "Nuevo torneo publicado",
        body: clean ? `${clean}. Revisa fechas e inscripciones en la app.` : "Revisa fechas e inscripciones en la app.",
      };
    case "TRAINING_UPDATED":
      return {
        title: "Entrenamiento actualizado",
        body: clean ? `${clean}. Verifica horario o sede en tu agenda.` : "Se actualizó una sesión. Verifica tu agenda.",
      };
    case "TRAINING_CANCELLED":
      return {
        title: "Entrenamiento cancelado",
        body: clean ? `${clean} fue cancelado. Revisa tu agenda.` : "Una sesión de entrenamiento fue cancelada.",
      };
    case "CALL_UP_PUBLISHED":
      return {
        title: "Nueva convocatoria disponible",
        body: clean ? `${clean}. Abre la app para ver los detalles.` : "Se publicó una convocatoria oficial.",
      };
    case "SPORTS_TV_PUBLISHED":
      return {
        title: "Nuevo vídeo en SPORTS TV",
        body: clean ? `${clean}. Ya puedes verlo en SPORTS TV.` : "Nuevo contenido deportivo disponible en SPORTS TV.",
      };
    case "ACHIEVEMENT_APPROVED":
      return {
        title: "Nuevo logro deportivo",
        body: clean ? `${clean}. Reconocimiento oficial en la academia.` : "Se aprobó un reconocimiento deportivo.",
      };
    default:
      return {
        title: clean || "Sports Athletic Lambayeque",
        body: "Tienes una nueva actualización oficial en la app.",
      };
  }
}

module.exports = {
  CATEGORY_TO_CHANNEL,
  INVALID_TOKEN_CODES,
  normalizeRole,
  isAdminRole,
  resolveChannelId,
  sanitizeLockscreenCopy,
  isEligibleRecipient,
  resolveAllowedByPreferences,
  buildStableDedupeKey,
  buildPushMessagePayload,
  summarizeDispatchResults,
  buildEventCopy,
};
