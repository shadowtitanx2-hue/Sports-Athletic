/**
 * SPORTS ATHLETIC LAMBAYEQUE — Backend Firebase Admin SDK & Cloud Functions
 *
 * Provee:
 * 1. Asignación verificada de Custom Claims SUPER_ADMIN exclusivamente para eltails9000@gmail.com.
 * 2. Creación de cuentas de usuario sin contraseñas predeterminadas ni almacenamiento en texto plano.
 * 3. Revocación de tokens y bloqueo en Firebase Auth al suspender o desactivar cuentas.
 * 4. Protección estricta de SUPER_ADMIN contra modificación, degradación o eliminación.
 * 5. Registro automático en auditLogs ante operaciones críticas o intentos bloqueados.
 *
 * Despliegue requerido desde un entorno con Firebase CLI y plan Blaze:
 *   cd backend-functions && npm install && firebase deploy --only functions
 */

const crypto = require("node:crypto");
const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { onDocumentWritten } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const {
  isEligibleRecipient,
  resolveAllowedByPreferences,
  buildStableDedupeKey,
  buildPushMessagePayload,
  summarizeDispatchResults,
  buildEventCopy,
} = require("./notifications-policy");

initializeApp();

const SUPER_ADMIN_EMAIL = "eltails9000@gmail.com";
const SUPER_ADMIN_NOMBRES = "Administrador";
const SUPER_ADMIN_APELLIDOS = "principal";
const DATABASE_ID = "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854";

const db = getFirestore(DATABASE_ID);
const auth = getAuth();
const messaging = getMessaging();

function sha256Hex(value) {
  return crypto.createHash("sha256").update(value, "utf8").digest("hex");
}

function generateSecureCode(byteLength = 24) {
  return crypto.randomBytes(byteLength).toString("base64url");
}

async function resolveCallerPrivilege(requestAuth) {
  if (!requestAuth || !requestAuth.uid) {
    throw new HttpsError("unauthenticated", "Autenticación requerida.");
  }
  const uid = requestAuth.uid;
  const token = requestAuth.token || {};
  const email = String(token.email || "").trim().toLowerCase();
  const emailVerified = token.email_verified === true;

  const isSuperAdmin =
    (emailVerified && email === SUPER_ADMIN_EMAIL) ||
    token.role === "SUPER_ADMIN" ||
    (await db.collection("superAdmins").doc(uid).get()).exists;

  if (isSuperAdmin) {
    return { uid, email, isSuperAdmin: true, isAdmin: true };
  }

  const isAdmin =
    token.role === "ADMIN" ||
    (await db.collection("admins").doc(uid).get()).exists;

  if (!isAdmin) {
    throw new HttpsError("permission-denied", "Se requieren privilegios administrativos.");
  }

  return { uid, email, isSuperAdmin: false, isAdmin: true };
}

const QUOTA_LIMIT_STANDARD = 3;
const QUOTA_UNLIMITED = -1;

async function isParentPortalEnabledServer() {
  const settingsSnap = await db.collection("appSettings").doc("main").get();
  return settingsSnap.exists && settingsSnap.data().parentPortalEnabled === true;
}

async function resolveCreatorQuotaPrivilege(requestAuth) {
  if (!requestAuth || !requestAuth.uid) {
    throw new HttpsError("unauthenticated", "Autenticación requerida.");
  }
  const uid = requestAuth.uid;
  const token = requestAuth.token || {};
  const email = String(token.email || "").trim().toLowerCase();
  const emailVerified = token.email_verified === true;

  const isSuperAdmin =
    (emailVerified && email === SUPER_ADMIN_EMAIL) ||
    token.role === "SUPER_ADMIN" ||
    (await db.collection("superAdmins").doc(uid).get()).exists;
  if (isSuperAdmin) {
    return { uid, email, role: "SUPER_ADMIN", isSuperAdmin: true, isAdmin: true, isUnlimited: true, maxUsers: QUOTA_UNLIMITED };
  }

  const isAdmin =
    token.role === "ADMIN" ||
    (await db.collection("admins").doc(uid).get()).exists;
  if (isAdmin) {
    return { uid, email, role: "ADMIN", isSuperAdmin: false, isAdmin: true, isUnlimited: true, maxUsers: QUOTA_UNLIMITED };
  }

  const userSnap = await db.collection("users").doc(uid).get();
  if (!userSnap.exists) {
    throw new HttpsError("permission-denied", "No se encontró un perfil institucional activo.");
  }
  const userData = userSnap.data() || {};
  const role = String(userData.role || "").trim().toUpperCase();
  if (userData.status !== "ACTIVE" || !["TEACHER", "STUDENT", "PARENT"].includes(role)) {
    throw new HttpsError("permission-denied", "Tu cuenta no tiene permisos para crear usuarios.");
  }
  return {
    uid,
    email: String(userData.email || email).trim().toLowerCase(),
    role,
    isSuperAdmin: false,
    isAdmin: false,
    isUnlimited: false,
    maxUsers: QUOTA_LIMIT_STANDARD,
  };
}

function isAllowedTargetRoleForCreator(creator, targetRole, parentPortalEnabled) {
  if (targetRole === "SUPER_ADMIN") return false;
  if (creator.isSuperAdmin) return ["ADMIN", "TEACHER", "STUDENT", "PARENT"].includes(targetRole);
  if (creator.isAdmin) return ["TEACHER", "STUDENT", "PARENT"].includes(targetRole);
  if (creator.role === "TEACHER" || creator.role === "STUDENT") {
    return targetRole === "STUDENT" || (targetRole === "PARENT" && parentPortalEnabled);
  }
  if (creator.role === "PARENT") {
    return parentPortalEnabled && ["STUDENT", "PARENT"].includes(targetRole);
  }
  return false;
}

async function reserveQuotaInTransaction(tx, creator, inviteId) {
  if (creator.isUnlimited) return null;
  const quotaRef = db.collection("userCreationQuotas").doc(creator.uid);
  const quotaSnap = await tx.get(quotaRef);
  const currentUsers = quotaSnap.exists ? Number(quotaSnap.data().currentUsers || 0) : 0;
  if (currentUsers >= creator.maxUsers) {
    throw new HttpsError(
      "resource-exhausted",
      `Alcanzaste el límite global de ${creator.maxUsers}/${creator.maxUsers} usuarios creados para tu cuenta.`
    );
  }
  const nextCurrent = currentUsers + 1;
  const nextRemaining = Math.max(0, creator.maxUsers - nextCurrent);
  const payload = {
    creatorUid: creator.uid,
    creatorRole: creator.role,
    maximumUsers: creator.maxUsers,
    currentUsers: nextCurrent,
    remainingUsers: nextRemaining,
    lastInviteId: inviteId,
    lastOperation: "RESERVE",
    updatedAt: FieldValue.serverTimestamp(),
  };
  if (!quotaSnap.exists) {
    payload.createdAt = FieldValue.serverTimestamp();
  }
  tx.set(quotaRef, payload, { merge: true });
  return { currentUsers: nextCurrent, remainingUsers: nextRemaining, maximumUsers: creator.maxUsers };
}

async function releaseQuotaInTransaction(tx, creatorUid, inviteId) {
  const quotaRef = db.collection("userCreationQuotas").doc(creatorUid);
  const quotaSnap = await tx.get(quotaRef);
  if (!quotaSnap.exists) return null;
  const data = quotaSnap.data() || {};
  const maxUsers = Number(data.maximumUsers || QUOTA_LIMIT_STANDARD);
  const currentUsers = Number(data.currentUsers || 0);
  if (currentUsers <= 0) return { currentUsers: 0, remainingUsers: maxUsers, maximumUsers: maxUsers };
  const nextCurrent = currentUsers - 1;
  const nextRemaining = Math.max(0, maxUsers - nextCurrent);
  tx.update(quotaRef, {
    currentUsers: nextCurrent,
    remainingUsers: nextRemaining,
    lastInviteId: inviteId,
    lastOperation: "RELEASE",
    updatedAt: FieldValue.serverTimestamp(),
  });
  return { currentUsers: nextCurrent, remainingUsers: nextRemaining, maximumUsers: maxUsers };
}

async function writeAudit(actorUid, actorEmail, action, entityType, entityId, newSummary, outcome = "SUCCESS", previousSummary = "") {
  const logId = `log_${crypto.randomUUID().replace(/-/g, "").slice(0, 16)}`;
  await db.collection("auditLogs").doc(logId).set({
    actorUid,
    actorEmail: actorEmail || "",
    action,
    entityType,
    entityId,
    previousSummary,
    newSummary,
    outcome,
    createdAt: FieldValue.serverTimestamp(),
  });
}

/**
 * Verifica que el correo autenticado sea exactamente eltails9000@gmail.com
 * con correo verificado, asigna el custom claim SUPER_ADMIN mediante Admin SDK,
 * y sincroniza /superAdmins/{uid} y /users/{uid}.
 */
exports.assignSuperAdminClaim = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Debes iniciar sesión con Google.");
  }

  const uid = request.auth.uid;
  const userRecord = await auth.getUser(uid);
  const verifiedEmail = String(userRecord.email || "").trim().toLowerCase();

  if (!userRecord.emailVerified || verifiedEmail !== SUPER_ADMIN_EMAIL) {
    await writeAudit(
      uid,
      verifiedEmail,
      "SUPER_ADMIN_CLAIM_DENIED",
      "superAdmins",
      uid,
      `Intento denegado para ${verifiedEmail || "sin-correo"}`,
      "DENIED"
    );
    throw new HttpsError(
      "permission-denied",
      "Solo la cuenta verificada eltails9000@gmail.com puede recibir el rol SUPER_ADMIN."
    );
  }

  const existingClaims = userRecord.customClaims || {};
  await auth.setCustomUserClaims(uid, {
    ...existingClaims,
    role: "SUPER_ADMIN",
    superAdmin: true,
  });

  const batch = db.batch();
  batch.set(
    db.collection("superAdmins").doc(uid),
    {
      email: SUPER_ADMIN_EMAIL,
      grantedByUid: uid,
      createdAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );
  batch.set(
    db.collection("users").doc(uid),
    {
      userId: uid,
      email: SUPER_ADMIN_EMAIL,
      nombres: SUPER_ADMIN_NOMBRES,
      apellidos: SUPER_ADMIN_APELLIDOS,
      role: "SUPER_ADMIN",
      status: "ACTIVE",
      activationStatus: "ACTIVATED",
      mustResetAccessCode: false,
      lastLoginAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
      createdAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );
  await batch.commit();

  await writeAudit(
    uid,
    SUPER_ADMIN_EMAIL,
    "ASSIGN_SUPER_ADMIN_CLAIM",
    "superAdmins",
    uid,
    "Custom claim SUPER_ADMIN verificado y asignado a Administrador principal",
    "SUCCESS"
  );

  return {
    uid,
    email: SUPER_ADMIN_EMAIL,
    role: "SUPER_ADMIN",
    displayName: `${SUPER_ADMIN_NOMBRES} ${SUPER_ADMIN_APELLIDOS}`,
    claimAssigned: true,
  };
});

/**
 * Crea una cuenta o invitación gestionada sin contraseñas predeterminadas.
 * Genera un código temporal criptográfico (almacenado solo como hash SHA-256)
 * y un enlace oficial de restablecimiento/activación de Firebase Auth si aplica.
 */
exports.createManagedUser = onCall(async (request) => {
  const actor = await resolveCreatorQuotaPrivilege(request.auth);
  const parentPortalEnabled = await isParentPortalEnabledServer();
  const data = request.data || {};
  const email = String(data.email || "").trim().toLowerCase();
  const nombres = String(data.nombres || "").trim();
  const apellidos = String(data.apellidos || "").trim();
  const role = String(data.role || "STUDENT").trim().toUpperCase();
  const groupId = String(data.groupId || "").trim();
  const disciplineId = String(data.disciplineId || "").trim();
  const categoryId = String(data.categoryId || "").trim();

  if (!email || !email.includes("@")) {
    throw new HttpsError("invalid-argument", "Correo electrónico inválido.");
  }
  if (!nombres || !apellidos) {
    throw new HttpsError("invalid-argument", "Nombres y apellidos son obligatorios.");
  }
  if (role === "SUPER_ADMIN" || email === SUPER_ADMIN_EMAIL) {
    throw new HttpsError("permission-denied", "El rol SUPER_ADMIN está reservado al Administrador principal.");
  }
  if (!["ADMIN", "TEACHER", "STUDENT", "PARENT"].includes(role)) {
    throw new HttpsError("invalid-argument", "Rol inválido.");
  }
  if (role === "ADMIN" && !actor.isSuperAdmin) {
    throw new HttpsError("permission-denied", "Solo el SUPER_ADMIN puede crear administradores adicionales.");
  }
  if (!isAllowedTargetRoleForCreator(actor, role, parentPortalEnabled)) {
    throw new HttpsError(
      "permission-denied",
      role === "PARENT" && !parentPortalEnabled
        ? "El portal de padres/apoderados está deshabilitado actualmente."
        : `No tienes permisos para crear usuarios con el rol ${role}.`
    );
  }

  const duplicatePendingSnap = await db
    .collection("invites")
    .where("createdByUid", "==", actor.uid)
    .where("email", "==", email)
    .where("status", "==", "PENDING")
    .limit(1)
    .get();
  if (!duplicatePendingSnap.empty) {
    throw new HttpsError("already-exists", "Ya tienes una invitación pendiente para este correo electrónico.");
  }

  const oneTimeCode = generateSecureCode(20);
  const codeHash = sha256Hex(oneTimeCode);
  const inviteId = `inv_${crypto.randomUUID().replace(/-/g, "").slice(0, 16)}`;

  let authUser = null;
  let quotaSummary = null;

  await db.runTransaction(async (tx) => {
    quotaSummary = await reserveQuotaInTransaction(tx, actor, inviteId);
    tx.set(db.collection("invites").doc(inviteId), {
      email,
      nombres,
      apellidos,
      role,
      groupId,
      disciplineId,
      categoryId,
      codeHash,
      status: "PENDING",
      createdByUid: actor.uid,
      expiresAt: new Date(Date.now() + 7 * 24 * 3600 * 1000),
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
  });

  if (actor.isAdmin) {
    try {
      authUser = await auth.getUserByEmail(email);
    } catch (err) {
      if (err.code === "auth/user-not-found") {
        authUser = await auth.createUser({
          email,
          emailVerified: false,
          displayName: `${nombres} ${apellidos}`.trim(),
          disabled: false,
        });
      } else {
        throw new HttpsError("internal", err.message);
      }
    }
    await auth.setCustomUserClaims(authUser.uid, { role });
    const batch = db.batch();
    batch.set(
      db.collection("users").doc(authUser.uid),
      {
        userId: authUser.uid,
        email,
        nombres,
        apellidos,
        role,
        status: "ACTIVE",
        activationStatus: "PENDING_ACTIVATION",
        groupId,
        disciplineId,
        categoryId,
        inviteId,
        invitedByUid: actor.uid,
        accessCodeHash: codeHash,
        mustResetAccessCode: true,
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    if (role === "ADMIN") {
      batch.set(db.collection("admins").doc(authUser.uid), {
        email,
        grantedByUid: actor.uid,
        createdAt: FieldValue.serverTimestamp(),
      });
    }
    await batch.commit();
  }

  let passwordSetupLink = null;
  if (authUser) {
    try {
      passwordSetupLink = await auth.generatePasswordResetLink(email);
    } catch (_) {
      // Optional if Email/Password provider is not enabled alongside Google Sign-In
    }
  }

  await writeAudit(
    actor.uid,
    actor.email,
    actor.isAdmin ? "CREATE_MANAGED_USER" : "CREATE_INVITE",
    actor.isAdmin && authUser ? "users" : "invites",
    actor.isAdmin && authUser ? authUser.uid : inviteId,
    `Cuenta/invitación ${role} creada para ${email} por ${actor.role}`
  );

  return {
    uid: authUser ? authUser.uid : null,
    inviteId,
    email,
    role,
    oneTimeCode,
    passwordSetupLink,
    quota: quotaSummary || {
      creatorUid: actor.uid,
      creatorRole: actor.role,
      maximumUsers: QUOTA_UNLIMITED,
      currentUsers: 0,
      remainingUsers: QUOTA_UNLIMITED,
    },
  };
});

/**
 * Revoca una invitación pendiente y libera exactamente 1 plaza global si el creador tiene límite.
 */
exports.revokeManagedInvite = onCall(async (request) => {
  const actor = await resolveCreatorQuotaPrivilege(request.auth);
  const inviteId = String((request.data && request.data.inviteId) || "").trim();
  if (!inviteId) {
    throw new HttpsError("invalid-argument", "inviteId es obligatorio.");
  }

  const inviteRef = db.collection("invites").doc(inviteId);
  let releasedQuota = null;
  let ownerUid = "";

  await db.runTransaction(async (tx) => {
    const snap = await tx.get(inviteRef);
    if (!snap.exists) {
      throw new HttpsError("not-found", "Invitación no encontrada.");
    }
    const invite = snap.data() || {};
    ownerUid = String(invite.createdByUid || "");
    if (!actor.isAdmin && ownerUid !== actor.uid) {
      throw new HttpsError("permission-denied", "No puedes revocar invitaciones creadas por otro usuario.");
    }
    if (invite.role === "ADMIN" && !actor.isSuperAdmin) {
      throw new HttpsError("permission-denied", "Solo el SUPER_ADMIN puede revocar invitaciones ADMIN.");
    }
    if (invite.status !== "PENDING") {
      throw new HttpsError("failed-precondition", "Solo se pueden revocar invitaciones en estado PENDING.");
    }
    tx.update(inviteRef, {
      status: "REVOKED",
      updatedAt: FieldValue.serverTimestamp(),
    });
    if (ownerUid) {
      releasedQuota = await releaseQuotaInTransaction(tx, ownerUid, inviteId);
    }
  });

  await writeAudit(
    actor.uid,
    actor.email,
    "REVOKE_INVITE",
    "invites",
    inviteId,
    `Invitación revocada por ${actor.role}`
  );

  return { ok: true, inviteId, quota: releasedQuota };
});

/**
 * Devuelve la cuota global de creación de usuarios del usuario autenticado.
 */
exports.getUserCreationQuota = onCall(async (request) => {
  const actor = await resolveCreatorQuotaPrivilege(request.auth);
  if (actor.isUnlimited) {
    return {
      creatorUid: actor.uid,
      creatorRole: actor.role,
      maximumUsers: QUOTA_UNLIMITED,
      currentUsers: 0,
      remainingUsers: QUOTA_UNLIMITED,
      isUnlimited: true,
    };
  }
  const snap = await db.collection("userCreationQuotas").doc(actor.uid).get();
  const currentUsers = snap.exists ? Number(snap.data().currentUsers || 0) : 0;
  return {
    creatorUid: actor.uid,
    creatorRole: actor.role,
    maximumUsers: actor.maxUsers,
    currentUsers,
    remainingUsers: Math.max(0, actor.maxUsers - currentUsers),
    isUnlimited: false,
  };
});

/**
 * Activa, suspende o desactiva una cuenta y revoca sus tokens de sesión.
 * Protege estrictamente al SUPER_ADMIN contra cambios por administradores normales.
 */
exports.updateUserAccessStatus = onCall(async (request) => {
  const actor = await resolveCallerPrivilege(request.auth);
  const data = request.data || {};
  const targetUid = String(data.targetUid || "").trim();
  const status = String(data.status || "").trim().toUpperCase();
  const reason = String(data.reason || "").trim().slice(0, 300);

  if (!targetUid || !["ACTIVE", "SUSPENDED", "INACTIVE"].includes(status)) {
    throw new HttpsError("invalid-argument", "Parámetros inválidos.");
  }

  const targetRef = db.collection("users").doc(targetUid);
  const targetSnap = await targetRef.get();
  const targetData = targetSnap.data() || {};
  const targetEmail = String(targetData.email || "").toLowerCase();
  const isTargetSuper =
    targetData.role === "SUPER_ADMIN" ||
    targetEmail === SUPER_ADMIN_EMAIL ||
    (await db.collection("superAdmins").doc(targetUid).get()).exists;

  if (isTargetSuper) {
    await writeAudit(
      actor.uid,
      actor.email,
      "BLOCKED_SUPER_ADMIN_STATUS_CHANGE",
      "users",
      targetUid,
      `Intento bloqueado de cambiar estado del SUPER_ADMIN a ${status}`,
      "DENIED",
      targetData.status || "ACTIVE"
    );
    throw new HttpsError("permission-denied", "El Administrador principal (SUPER_ADMIN) no puede ser suspendido ni desactivado.");
  }

  if (targetData.role === "ADMIN" && !actor.isSuperAdmin) {
    throw new HttpsError("permission-denied", "Solo el SUPER_ADMIN puede suspender o desactivar otros administradores.");
  }

  const disabled = status !== "ACTIVE";
  await auth.updateUser(targetUid, { disabled });
  if (disabled) {
    await auth.revokeRefreshTokens(targetUid);
  }

  await targetRef.update({
    status,
    suspendedReason: disabled ? reason : "",
    updatedAt: FieldValue.serverTimestamp(),
  });

  await writeAudit(
    actor.uid,
    actor.email,
    "UPDATE_USER_STATUS",
    "users",
    targetUid,
    `Estado -> ${status}${reason ? ` (${reason})` : ""}`,
    "SUCCESS",
    targetData.status || ""
  );

  return { targetUid, status, tokensRevoked: disabled };
});

/**
 * Trigger de respaldo en Firestore para auditar y revertir cualquier alteración indebida
 * sobre el documento del SUPER_ADMIN.
 */
exports.protectSuperAdminDocument = onDocumentWritten(
  { document: "users/{uid}", database: DATABASE_ID },
  async (event) => {
    const after = event.data && event.data.after ? event.data.after.data() : null;
    const before = event.data && event.data.before ? event.data.before.data() : null;
    if (!before) return;

    const wasSuperAdmin =
      before.role === "SUPER_ADMIN" ||
      String(before.email || "").toLowerCase() === SUPER_ADMIN_EMAIL;

    if (!wasSuperAdmin) return;

    const tampered =
      !after ||
      after.role !== "SUPER_ADMIN" ||
      after.status !== "ACTIVE" ||
      String(after.email || "").toLowerCase() !== SUPER_ADMIN_EMAIL;

    if (tampered) {
      await db.collection("users").doc(event.params.uid).set(
        {
          ...before,
          role: "SUPER_ADMIN",
          status: "ACTIVE",
          email: SUPER_ADMIN_EMAIL,
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
      await writeAudit(
        "SYSTEM_GUARD",
        SUPER_ADMIN_EMAIL,
        "RESTORE_PROTECTED_SUPER_ADMIN",
        "users",
        event.params.uid,
        "Se revirtió modificación no autorizada al perfil SUPER_ADMIN.",
        "PROTECTED"
      );
    }
  }
);

function timingSafeHexEquals(a, b) {
  const bufA = Buffer.from(String(a || ""), "utf8");
  const bufB = Buffer.from(String(b || ""), "utf8");
  if (bufA.length === 0 || bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

/**
 * Valida en backend un código de acceso administrativo sin exponer codeHash al cliente.
 */
exports.verifyAdminAccessCode = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Autenticación requerida.");
  }
  const uid = request.auth.uid;
  const userRecord = await auth.getUser(uid);
  const email = String(userRecord.email || "").trim().toLowerCase();
  if (!userRecord.emailVerified || !email) {
    throw new HttpsError("failed-precondition", "Debes verificar tu correo electrónico antes de validar códigos administrativos.");
  }

  const rawCode = String((request.data && request.data.accessCode) || "").trim();
  const docId = email === SUPER_ADMIN_EMAIL
    ? "principal_super_admin"
    : `admin_${sha256Hex(email).slice(0, 24)}`;

  const snap = await db.collection("adminAccessCodes").doc(docId).get();
  if (!snap.exists) {
    return { required: false, verified: true, codeId: docId };
  }

  const data = snap.data() || {};
  if (!data.requireOnLogin && !rawCode) {
    return { required: false, verified: true, codeId: docId };
  }

  if (rawCode.length < 8) {
    throw new HttpsError("invalid-argument", "El código de acceso debe tener al menos 8 caracteres.");
  }

  const incomingHash = sha256Hex(rawCode);
  if (!timingSafeHexEquals(incomingHash, data.codeHash)) {
    await writeAudit(
      uid,
      email,
      "FAILED_ADMIN_ACCESS_CODE",
      "adminAccessCodes",
      docId,
      `Intento fallido de verificación en backend para ${email}`,
      "DENIED"
    );
    throw new HttpsError("permission-denied", "Código de acceso administrativo incorrecto.");
  }

  await writeAudit(
    uid,
    email,
    "VERIFY_ADMIN_ACCESS_CODE",
    "adminAccessCodes",
    docId,
    `Acceso administrativo validado en backend para ${email}`,
    "SUCCESS"
  );

  return { required: Boolean(data.requireOnLogin), verified: true, codeId: docId };
});

/**
 * Canjea una invitación institucional (incluidas invitaciones ADMIN autorizadas por SUPER_ADMIN)
 * validando correo verificado, expiración y codeHash en backend antes de conceder privilegios.
 */
exports.claimPrivilegedInviteWithCode = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Autenticación requerida.");
  }
  const uid = request.auth.uid;
  const userRecord = await auth.getUser(uid);
  const email = String(userRecord.email || "").trim().toLowerCase();
  if (!userRecord.emailVerified || !email) {
    throw new HttpsError("failed-precondition", "Debes verificar tu correo electrónico antes de reclamar una invitación.");
  }

  const rawCode = String((request.data && request.data.inviteCode) || "").trim();
  if (rawCode.length < 20) {
    throw new HttpsError("invalid-argument", "El código de invitación debe tener al menos 20 caracteres.");
  }

  const expectedHash = sha256Hex(rawCode);
  const invitesSnap = await db.collection("invites").where("email", "==", email).get();
  const nowMs = Date.now();
  const matchedDoc = invitesSnap.docs.find((doc) => {
    const d = doc.data() || {};
    const expiresMs = d.expiresAt && typeof d.expiresAt.toMillis === "function" ? d.expiresAt.toMillis() : 0;
    return (
      d.status === "PENDING" &&
      ["ADMIN", "TEACHER", "STUDENT", "PARENT"].includes(d.role) &&
      expiresMs > nowMs &&
      timingSafeHexEquals(expectedHash, d.codeHash)
    );
  });

  if (!matchedDoc) {
    throw new HttpsError("permission-denied", "Código inválido, expirado o no corresponde a tu correo verificado.");
  }

  const invite = matchedDoc.data();
  const existingClaims = userRecord.customClaims || {};
  await auth.setCustomUserClaims(uid, { ...existingClaims, role: invite.role });

  const batch = db.batch();
  batch.set(
    db.collection("users").doc(uid),
    {
      userId: uid,
      email,
      nombres: invite.nombres,
      apellidos: invite.apellidos,
      role: invite.role,
      status: "ACTIVE",
      activationStatus: "PENDING_ACTIVATION",
      groupId: invite.groupId || "",
      disciplineId: invite.disciplineId || "",
      categoryId: invite.categoryId || "",
      inviteId: matchedDoc.id,
      invitedByUid: invite.createdByUid || "",
      accessCodeHash: invite.codeHash,
      mustResetAccessCode: true,
      lastLoginAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
      createdAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );
  batch.update(matchedDoc.ref, {
    status: "CLAIMED",
    claimedByUid: uid,
    updatedAt: FieldValue.serverTimestamp(),
  });
  if (invite.role === "ADMIN") {
    batch.set(db.collection("admins").doc(uid), {
      email,
      grantedByUid: invite.createdByUid || uid,
      createdAt: FieldValue.serverTimestamp(),
    });
  }
  await batch.commit();

  await writeAudit(
    uid,
    email,
    "CLAIM_PRIVILEGED_INVITE",
    "invites",
    matchedDoc.id,
    `Invitación ${invite.role} validada y activada en backend para ${email}`,
    "SUCCESS"
  );

  return { uid, email, role: invite.role, inviteId: matchedDoc.id };
});

// ============================================================================
// IZIPAY BACK OFFICE VENDEDOR (MiCuentaWeb REST V4) — SERVER-SIDE ONLY
// ============================================================================

const DEFAULT_IZIPAY_API_ENDPOINT = "https://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment";
const DEFAULT_IZIPAY_CHECKOUT_URL = "https://static.micuentaweb.pe/static/js/krypton-client/V4.0/stable/kr-payment-form.min.js";
const REAUTH_MAX_AGE_SECONDS = 300; // 5 minutes for critical credential updates

function isAllowedMicuentawebUrl(rawUrl) {
  try {
    const parsed = new URL(String(rawUrl || "").trim());
    const host = parsed.hostname.toLowerCase();
    return (
      parsed.protocol === "https:" &&
      !parsed.username &&
      !parsed.password &&
      (host === "api.micuentaweb.pe" ||
        host === "static.micuentaweb.pe" ||
        host.endsWith(".micuentaweb.pe"))
    );
  } catch (_) {
    return false;
  }
}

function getServerMasterKey() {
  const raw = String(process.env.IZIPAY_MASTER_ENCRYPTION_KEY || "").trim();
  if (raw.length < 32) {
    throw new HttpsError(
      "failed-precondition",
      "IZIPAY_MASTER_ENCRYPTION_KEY no está configurada con entropía suficiente (>= 32 caracteres)."
    );
  }
  return crypto.createHash("sha256").update(raw, "utf8").digest();
}

function encryptSecretValue(plaintext) {
  const clean = String(plaintext || "").trim();
  if (!clean) return "";
  const iv = crypto.randomBytes(12);
  const key = getServerMasterKey();
  const cipher = crypto.createCipheriv("aes-256-gcm", key, iv);
  const encrypted = Buffer.concat([cipher.update(clean, "utf8"), cipher.final()]);
  const tag = cipher.getAuthTag();
  return `${iv.toString("base64")}:${tag.toString("base64")}:${encrypted.toString("base64")}`;
}

function decryptSecretValue(payload) {
  const raw = String(payload || "").trim();
  if (!raw) return "";
  const parts = raw.split(":");
  if (parts.length !== 3) return "";
  const iv = Buffer.from(parts[0], "base64");
  const tag = Buffer.from(parts[1], "base64");
  const encrypted = Buffer.from(parts[2], "base64");
  const key = getServerMasterKey();
  const decipher = crypto.createDecipheriv("aes-256-gcm", key, iv);
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(encrypted), decipher.final()]).toString("utf8");
}

function maskSecretValue(plaintext) {
  const clean = String(plaintext || "").trim();
  if (!clean) return "";
  if (clean.length <= 4) return "••••";
  return `••••••••••••${clean.slice(-4)}`;
}

function normalizeIzipayEnvironment(raw) {
  const upper = String(raw || "TEST").trim().toUpperCase();
  if (upper === "SANDBOX" || upper === "TEST") return "TEST";
  if (upper === "PRODUCTION" || upper === "PROD") return "PRODUCTION";
  return "";
}

function computeEnvCredentialStatus(shopId, publicKey, hasPassword, hasHmac) {
  const anyPresent = Boolean(publicKey || hasPassword || hasHmac);
  if (!shopId && !anyPresent) return "PENDIENTE";
  if (shopId && publicKey && hasPassword && hasHmac) return "CONFIGURADO";
  return "INCOMPLETO";
}

function validateIzipayCredentialsPayload(input, existingSecrets = {}, existingStatus = {}) {
  const shopId = String(input.shopId ?? existingStatus.shopId ?? "").trim();
  const activeEnvironment = normalizeIzipayEnvironment(
    input.activeEnvironment ?? existingStatus.activeEnvironment ?? "TEST"
  );
  const enabled = typeof input.enabled === "boolean" ? input.enabled : Boolean(existingStatus.enabled);

  const apiEndpoint = String(
    input.apiEndpoint ?? existingStatus.apiEndpoint ?? DEFAULT_IZIPAY_API_ENDPOINT
  ).trim() || DEFAULT_IZIPAY_API_ENDPOINT;
  const checkoutUrl = String(
    input.checkoutUrl ?? existingStatus.checkoutUrl ?? DEFAULT_IZIPAY_CHECKOUT_URL
  ).trim() || DEFAULT_IZIPAY_CHECKOUT_URL;

  const testPublicKey = String(input.testPublicKey ?? existingStatus.testPublicKey ?? "").trim();
  const prodPublicKey = String(input.prodPublicKey ?? existingStatus.prodPublicKey ?? "").trim();

  const clearTestSecrets = input.clearTestSecrets === true;
  const clearProdSecrets = input.clearProdSecrets === true;

  const newTestPassword = String(input.testPassword || "").trim();
  const newTestHmacKey = String(input.testHmacKey || "").trim();
  const newProdPassword = String(input.prodPassword || "").trim();
  const newProdHmacKey = String(input.prodHmacKey || "").trim();

  const resolvedTestPassword = clearTestSecrets
    ? ""
    : newTestPassword || decryptSecretValue(existingSecrets.testPasswordEnc);
  const resolvedTestHmacKey = clearTestSecrets
    ? ""
    : newTestHmacKey || decryptSecretValue(existingSecrets.testHmacKeyEnc);
  const resolvedProdPassword = clearProdSecrets
    ? ""
    : newProdPassword || decryptSecretValue(existingSecrets.prodPasswordEnc);
  const resolvedProdHmacKey = clearProdSecrets
    ? ""
    : newProdHmacKey || decryptSecretValue(existingSecrets.prodHmacKeyEnc);

  if (!activeEnvironment) {
    throw new HttpsError("invalid-argument", "El entorno Izipay debe ser TEST o PRODUCTION.");
  }
  if (!/^\d{6,12}$/.test(shopId)) {
    throw new HttpsError("invalid-argument", "El Identificador de tienda (Shop ID) debe tener entre 6 y 12 dígitos.");
  }
  if (!isAllowedMicuentawebUrl(apiEndpoint)) {
    throw new HttpsError("invalid-argument", "El Endpoint REST API V4 debe usar HTTPS oficial de *.micuentaweb.pe.");
  }
  if (!isAllowedMicuentawebUrl(checkoutUrl)) {
    throw new HttpsError("invalid-argument", "La URL del formulario JS Krypton debe usar HTTPS oficial de *.micuentaweb.pe.");
  }

  if (testPublicKey && !testPublicKey.startsWith(`${shopId}:testpublickey_`)) {
    throw new HttpsError(
      "invalid-argument",
      `La Clave pública de pruebas debe iniciar con "${shopId}:testpublickey_".`
    );
  }
  if (prodPublicKey && !prodPublicKey.startsWith(`${shopId}:prodpublickey_`)) {
    throw new HttpsError(
      "invalid-argument",
      `La Clave pública de producción debe iniciar con "${shopId}:prodpublickey_".`
    );
  }
  if (newTestPassword && (!newTestPassword.startsWith("testpassword_") || newTestPassword.length < 20)) {
    throw new HttpsError(
      "invalid-argument",
      'La Contraseña REST de pruebas debe iniciar con "testpassword_" y tener al menos 20 caracteres.'
    );
  }
  if (newProdPassword && (!newProdPassword.startsWith("prodpassword_") || newProdPassword.length < 20)) {
    throw new HttpsError(
      "invalid-argument",
      'La Contraseña REST de producción debe iniciar con "prodpassword_" y tener al menos 20 caracteres.'
    );
  }
  if (newTestHmacKey && (newTestHmacKey.length < 16 || /\s/.test(newTestHmacKey))) {
    throw new HttpsError(
      "invalid-argument",
      "La Clave HMAC-SHA-256 de pruebas debe tener al menos 16 caracteres sin espacios."
    );
  }
  if (newProdHmacKey && (newProdHmacKey.length < 16 || /\s/.test(newProdHmacKey))) {
    throw new HttpsError(
      "invalid-argument",
      "La Clave HMAC-SHA-256 de producción debe tener al menos 16 caracteres sin espacios."
    );
  }

  const testStatus = computeEnvCredentialStatus(
    shopId,
    testPublicKey,
    Boolean(resolvedTestPassword),
    Boolean(resolvedTestHmacKey)
  );
  const prodStatus = computeEnvCredentialStatus(
    shopId,
    prodPublicKey,
    Boolean(resolvedProdPassword),
    Boolean(resolvedProdHmacKey)
  );
  const activeEnvStatus = activeEnvironment === "PRODUCTION" ? prodStatus : testStatus;

  if (enabled && activeEnvStatus !== "CONFIGURADO") {
    throw new HttpsError(
      "failed-precondition",
      `No se puede activar Izipay en modo ${activeEnvironment} mientras sus credenciales estén en estado ${activeEnvStatus}.`
    );
  }

  let overallStatus = "PENDIENTE";
  if (activeEnvStatus === "CONFIGURADO") {
    overallStatus = "CONFIGURADO";
  } else if (testStatus !== "PENDIENTE" || prodStatus !== "PENDIENTE" || Boolean(shopId)) {
    overallStatus = "INCOMPLETO";
  }

  return {
    shopId,
    activeEnvironment,
    enabled,
    apiEndpoint,
    checkoutUrl,
    testPublicKey,
    prodPublicKey,
    resolvedTestPassword,
    resolvedTestHmacKey,
    resolvedProdPassword,
    resolvedProdHmacKey,
    testStatus,
    prodStatus,
    overallStatus,
  };
}

function buildSanitizedIzipayStatusResponse(statusDoc = {}) {
  return {
    shopId: String(statusDoc.shopId || ""),
    activeEnvironment: normalizeIzipayEnvironment(statusDoc.activeEnvironment) || "TEST",
    enabled: Boolean(statusDoc.enabled),
    apiEndpoint: String(statusDoc.apiEndpoint || DEFAULT_IZIPAY_API_ENDPOINT),
    checkoutUrl: String(statusDoc.checkoutUrl || DEFAULT_IZIPAY_CHECKOUT_URL),
    testPublicKey: String(statusDoc.testPublicKey || ""),
    prodPublicKey: String(statusDoc.prodPublicKey || ""),
    testPasswordConfigured: Boolean(statusDoc.testPasswordConfigured),
    testPasswordMask: String(statusDoc.testPasswordMask || ""),
    testHmacConfigured: Boolean(statusDoc.testHmacConfigured),
    testHmacMask: String(statusDoc.testHmacMask || ""),
    prodPasswordConfigured: Boolean(statusDoc.prodPasswordConfigured),
    prodPasswordMask: String(statusDoc.prodPasswordMask || ""),
    prodHmacConfigured: Boolean(statusDoc.prodHmacConfigured),
    prodHmacMask: String(statusDoc.prodHmacMask || ""),
    testStatus: String(statusDoc.testStatus || "PENDIENTE"),
    prodStatus: String(statusDoc.prodStatus || "PENDIENTE"),
    overallStatus: String(statusDoc.overallStatus || "PENDIENTE"),
    updatedByUid: String(statusDoc.updatedByUid || ""),
    updatedByEmail: String(statusDoc.updatedByEmail || ""),
    updatedByName: String(statusDoc.updatedByName || ""),
    updatedAtIso: String(statusDoc.updatedAtIso || ""),
  };
}

async function resolveIzipayRuntimeConfig() {
  const [statusSnap, secretsSnap] = await Promise.all([
    db.collection("izipayConfigStatus").doc("main").get(),
    db.collection("izipayServerSecrets").doc("main").get(),
  ]);

  if (statusSnap.exists && secretsSnap.exists) {
    const statusDoc = statusSnap.data() || {};
    const secretsDoc = secretsSnap.data() || {};
    const environment = normalizeIzipayEnvironment(statusDoc.activeEnvironment) || "TEST";
    const isProd = environment === "PRODUCTION";
    const shopId = String(statusDoc.shopId || "").trim();
    const publicKey = String(isProd ? statusDoc.prodPublicKey : statusDoc.testPublicKey).trim();
    const apiPassword = decryptSecretValue(isProd ? secretsDoc.prodPasswordEnc : secretsDoc.testPasswordEnc);
    const hmacKey = decryptSecretValue(isProd ? secretsDoc.prodHmacKeyEnc : secretsDoc.testHmacKeyEnc);
    const apiEndpoint = String(statusDoc.apiEndpoint || DEFAULT_IZIPAY_API_ENDPOINT).trim();
    const checkoutUrl = String(statusDoc.checkoutUrl || DEFAULT_IZIPAY_CHECKOUT_URL).trim();

    if (shopId && apiPassword && publicKey && hmacKey) {
      return { shopId, apiPassword, publicKey, hmacKey, environment, apiEndpoint, checkoutUrl };
    }
  }

  // Fallback to backend environment variables / Secret Manager if dynamic doc not configured yet
  const envMode = normalizeIzipayEnvironment(process.env.IZIPAY_ENV || "PRODUCTION") || "PRODUCTION";
  const isProdEnv = envMode === "PRODUCTION";
  const shopId = String(process.env.IZIPAY_SHOP_ID || "").trim();
  const apiPassword = String(
    (isProdEnv ? process.env.IZIPAY_PROD_API_PASSWORD : process.env.IZIPAY_TEST_API_PASSWORD) ||
      process.env.IZIPAY_API_PASSWORD ||
      ""
  ).trim();
  const publicKey = String(
    (isProdEnv ? process.env.IZIPAY_PROD_PUBLIC_KEY : process.env.IZIPAY_TEST_PUBLIC_KEY) ||
      process.env.IZIPAY_PUBLIC_KEY ||
      ""
  ).trim();
  const hmacKey = String(
    (isProdEnv ? process.env.IZIPAY_PROD_HMAC_KEY : process.env.IZIPAY_TEST_HMAC_KEY) ||
      process.env.IZIPAY_HMAC_KEY ||
      ""
  ).trim();
  const apiEndpoint = String(process.env.IZIPAY_API_ENDPOINT || DEFAULT_IZIPAY_API_ENDPOINT).trim();
  const checkoutUrl = String(process.env.IZIPAY_CHECKOUT_URL || DEFAULT_IZIPAY_CHECKOUT_URL).trim();
  return { shopId, apiPassword, publicKey, hmacKey, environment: envMode, apiEndpoint, checkoutUrl };
}

function verifyIzipayHmacSha256(krAnswer, krHash, hmacKey) {
  if (!krAnswer || !krHash || !hmacKey) return false;
  const expected = crypto.createHmac("sha256", hmacKey).update(String(krAnswer), "utf8").digest("hex");
  return timingSafeHexEquals(expected.toLowerCase(), String(krHash).trim().toLowerCase());
}

/**
 * Devuelve EXCLUSIVAMENTE el estado y resumen enmascarado de la configuración Izipay
 * para SUPER_ADMIN y ADMIN autorizados. Nunca retorna claves secretas ni HMAC en claro.
 */
exports.getIzipayConfigStatus = onCall(async (request) => {
  await resolveCallerPrivilege(request.auth);
  const statusSnap = await db.collection("izipayConfigStatus").doc("main").get();
  if (statusSnap.exists) {
    return buildSanitizedIzipayStatusResponse(statusSnap.data());
  }
  const envCfg = await resolveIzipayRuntimeConfig();
  const hasSecretEnv = Boolean(envCfg.shopId && envCfg.apiPassword && envCfg.publicKey && envCfg.hmacKey);
  return buildSanitizedIzipayStatusResponse({
    shopId: envCfg.shopId,
    activeEnvironment: envCfg.environment,
    enabled: false,
    apiEndpoint: envCfg.apiEndpoint,
    checkoutUrl: envCfg.checkoutUrl,
    testPublicKey: envCfg.environment === "TEST" ? envCfg.publicKey : "",
    prodPublicKey: envCfg.environment === "PRODUCTION" ? envCfg.publicKey : "",
    testPasswordConfigured: envCfg.environment === "TEST" && Boolean(envCfg.apiPassword),
    testPasswordMask: envCfg.environment === "TEST" ? maskSecretValue(envCfg.apiPassword) : "",
    testHmacConfigured: envCfg.environment === "TEST" && Boolean(envCfg.hmacKey),
    testHmacMask: envCfg.environment === "TEST" ? maskSecretValue(envCfg.hmacKey) : "",
    prodPasswordConfigured: envCfg.environment === "PRODUCTION" && Boolean(envCfg.apiPassword),
    prodPasswordMask: envCfg.environment === "PRODUCTION" ? maskSecretValue(envCfg.apiPassword) : "",
    prodHmacConfigured: envCfg.environment === "PRODUCTION" && Boolean(envCfg.hmacKey),
    prodHmacMask: envCfg.environment === "PRODUCTION" ? maskSecretValue(envCfg.hmacKey) : "",
    testStatus: envCfg.environment === "TEST" && hasSecretEnv ? "CONFIGURADO" : "PENDIENTE",
    prodStatus: envCfg.environment === "PRODUCTION" && hasSecretEnv ? "CONFIGURADO" : "PENDIENTE",
    overallStatus: hasSecretEnv ? "CONFIGURADO" : "PENDIENTE",
  });
});

/**
 * Actualiza credenciales oficiales Izipay Back Office Vendedor (TEST y PRODUCCIÓN)
 * exigiendo rol SUPER_ADMIN / ADMIN verificado y reautenticación reciente (<= 5 min).
 * Cifra los secretos en almacenamiento exclusivo de servidor y nunca retorna claves completas.
 */
exports.saveIzipayCredentials = onCall(async (request) => {
  const actor = await resolveCallerPrivilege(request.auth);
  const token = request.auth.token || {};
  if (token.email_verified !== true) {
    throw new HttpsError("failed-precondition", "El administrador debe tener correo verificado.");
  }

  const authTimeSec = Number(token.auth_time || 0);
  const nowSec = Math.floor(Date.now() / 1000);
  if (!authTimeSec || nowSec - authTimeSec > REAUTH_MAX_AGE_SECONDS) {
    throw new HttpsError(
      "failed-precondition",
      "Se requiere reautenticación reciente para modificar credenciales de pasarela de pagos."
    );
  }

  const [existingSecretsSnap, existingStatusSnap, actorUserSnap] = await Promise.all([
    db.collection("izipayServerSecrets").doc("main").get(),
    db.collection("izipayConfigStatus").doc("main").get(),
    db.collection("users").doc(actor.uid).get(),
  ]);

  const actorUserData = actorUserSnap.data() || {};
  if (actorUserData.status && actorUserData.status !== "ACTIVE") {
    throw new HttpsError("permission-denied", "Tu cuenta administrativa no está activa.");
  }
  const actorName = `${actorUserData.nombres || ""} ${actorUserData.apellidos || ""}`.trim() || actor.email;

  const validated = validateIzipayCredentialsPayload(
    request.data || {},
    existingSecretsSnap.data() || {},
    existingStatusSnap.data() || {}
  );

  const nowIso = new Date().toISOString();
  const statusDocPayload = {
    shopId: validated.shopId,
    activeEnvironment: validated.activeEnvironment,
    enabled: validated.enabled,
    apiEndpoint: validated.apiEndpoint,
    checkoutUrl: validated.checkoutUrl,
    testPublicKey: validated.testPublicKey,
    prodPublicKey: validated.prodPublicKey,
    testPasswordConfigured: Boolean(validated.resolvedTestPassword),
    testPasswordMask: maskSecretValue(validated.resolvedTestPassword),
    testHmacConfigured: Boolean(validated.resolvedTestHmacKey),
    testHmacMask: maskSecretValue(validated.resolvedTestHmacKey),
    prodPasswordConfigured: Boolean(validated.resolvedProdPassword),
    prodPasswordMask: maskSecretValue(validated.resolvedProdPassword),
    prodHmacConfigured: Boolean(validated.resolvedProdHmacKey),
    prodHmacMask: maskSecretValue(validated.resolvedProdHmacKey),
    testStatus: validated.testStatus,
    prodStatus: validated.prodStatus,
    overallStatus: validated.overallStatus,
    updatedByUid: actor.uid,
    updatedByEmail: actor.email,
    updatedByName: actorName,
    updatedAtIso: nowIso,
    updatedAt: FieldValue.serverTimestamp(),
  };

  const secretsDocPayload = {
    shopId: validated.shopId,
    testPasswordEnc: encryptSecretValue(validated.resolvedTestPassword),
    testHmacKeyEnc: encryptSecretValue(validated.resolvedTestHmacKey),
    prodPasswordEnc: encryptSecretValue(validated.resolvedProdPassword),
    prodHmacKeyEnc: encryptSecretValue(validated.resolvedProdHmacKey),
    encryptionAlgorithm: "AES-256-GCM",
    updatedByUid: actor.uid,
    updatedByEmail: actor.email,
    updatedAt: FieldValue.serverTimestamp(),
  };

  const activePublicKey = validated.activeEnvironment === "PRODUCTION"
    ? validated.prodPublicKey
    : validated.testPublicKey;

  const batch = db.batch();
  batch.set(db.collection("izipayServerSecrets").doc("main"), secretsDocPayload);
  batch.set(db.collection("izipayConfigStatus").doc("main"), statusDocPayload);
  batch.set(
    db.collection("appSettings").doc("main"),
    {
      izipayEnabled: validated.enabled,
      izipayEnvironment: validated.activeEnvironment,
      izipayMerchantId: validated.shopId,
      izipayPublicKey: activePublicKey,
      izipayEndpoint: validated.apiEndpoint,
      updatedByUid: actor.uid,
      updatedAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );
  await batch.commit();

  // Audit log strictly WITHOUT any secret values or masks
  await writeAudit(
    actor.uid,
    actor.email,
    "UPDATE_IZIPAY_CREDENTIALS",
    "izipayConfigStatus",
    "main",
    `Entorno=${validated.activeEnvironment}, Habilitado=${validated.enabled}, Estado=${validated.overallStatus} (TEST=${validated.testStatus}, PROD=${validated.prodStatus})`,
    "SUCCESS",
    existingStatusSnap.exists
      ? `Estado previo=${existingStatusSnap.data().overallStatus || "PENDIENTE"}`
      : "Sin configuración previa"
  );

  return buildSanitizedIzipayStatusResponse(statusDocPayload);
});

/**
 * Crea una sesión de pago Izipay (formToken V4) usando HTTP Basic Auth (ShopId:ApiPassword).
 * Valida propiedad de la cuota, monto real desde Firestore y estado no pagado.
 */
exports.createIzipayPaymentSession = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Debes iniciar sesión para realizar un pago.");
  }
  const uid = request.auth.uid;
  const feeId = String((request.data && request.data.feeId) || "").trim();
  if (!feeId) {
    throw new HttpsError("invalid-argument", "Identificador de cuota obligatorio.");
  }

  const feeRef = db.collection("studentFees").doc(feeId);
  const feeSnap = await feeRef.get();
  if (!feeSnap.exists) {
    throw new HttpsError("not-found", "Cuota no encontrada.");
  }
  const fee = feeSnap.data() || {};
  const callerIsAdmin =
    (await db.collection("admins").doc(uid).get()).exists ||
    (await db.collection("superAdmins").doc(uid).get()).exists;

  if (fee.studentUid !== uid && !callerIsAdmin) {
    throw new HttpsError("permission-denied", "No tienes permiso para pagar esta cuota.");
  }
  if (fee.status === "PAGADO") {
    throw new HttpsError("failed-precondition", "Esta cuota ya figura como PAGADA.");
  }
  const amountPen = Number(fee.finalAmountPen || 0);
  if (!Number.isFinite(amountPen) || amountPen <= 0) {
    throw new HttpsError("failed-precondition", "La cuota no tiene un saldo válido por cobrar.");
  }

  const cfg = await resolveIzipayRuntimeConfig();
  if (!cfg.shopId || !cfg.apiPassword || !cfg.publicKey || !cfg.hmacKey) {
    throw new HttpsError(
      "failed-precondition",
      "Pasarela Izipay pendiente de configuración segura en el servidor para el entorno activo."
    );
  }

  const orderId = `SAL-${feeId}-${Date.now().toString(36).toUpperCase()}`;
  const amountCents = Math.round(amountPen * 100);
  const authHeader = Buffer.from(`${cfg.shopId}:${cfg.apiPassword}`).toString("base64");
  const userSnap = await db.collection("users").doc(fee.studentUid).get();
  const userEmail = String((userSnap.data() && userSnap.data().email) || request.auth.token.email || "pagos@sportsathletic.local");

  const apiResponse = await fetch(cfg.apiEndpoint, {
    method: "POST",
    headers: {
      Authorization: `Basic ${authHeader}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      amount: amountCents,
      currency: "PEN",
      orderId,
      customer: {
        email: userEmail,
        reference: fee.studentUid,
      },
      metadata: {
        feeId,
        studentUid: fee.studentUid,
        month: String(fee.month || ""),
        year: String(fee.year || ""),
      },
    }),
  });

  const json = await apiResponse.json().catch(() => ({}));
  const formToken = json && json.answer && json.answer.formToken ? String(json.answer.formToken) : "";
  if (!apiResponse.ok || json.status !== "SUCCESS" || !formToken) {
    const errMsg = (json && json.answer && json.answer.errorMessage) || "No se pudo inicializar el formToken de Izipay.";
    throw new HttpsError("internal", errMsg);
  }

  const txId = `tx_${orderId}`;
  await db.collection("izipayTransactions").doc(txId).set({
    feeId,
    studentUid: fee.studentUid,
    studentName: fee.studentName || "",
    orderId,
    merchantId: cfg.shopId,
    amountPen,
    currency: "PEN",
    status: "INITIATED",
    paymentMethodLabel: "IZIPAY",
    externalTransactionId: "",
    krHashVerified: false,
    confirmationSource: "CREATE_SESSION",
    errorDetail: "",
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
  });

  return {
    orderId,
    feeId,
    formToken,
    publicKey: cfg.publicKey,
    checkoutUrl: cfg.checkoutUrl,
    amountPen,
    currency: "PEN",
    merchantId: cfg.shopId,
    environment: cfg.environment,
  };
});

async function finalizeVerifiedIzipayPayment({ feeId, orderId, krAnswer, krHash, source }) {
  const cfg = await resolveIzipayRuntimeConfig();
  if (!cfg.hmacKey) {
    throw new HttpsError("failed-precondition", "Clave HMAC-SHA-256 de Izipay no configurada en el servidor.");
  }
  if (!verifyIzipayHmacSha256(krAnswer, krHash, cfg.hmacKey)) {
    throw new HttpsError("permission-denied", "Firma HMAC kr-hash de Izipay inválida.");
  }

  const parsed = JSON.parse(String(krAnswer));
  const orderDetails = parsed.orderDetails || {};
  const shopId = String(parsed.shopId || "");
  const parsedOrderId = String(orderDetails.orderId || "");
  const orderStatus = String(parsed.orderStatus || "").toUpperCase();
  const currency = String(orderDetails.orderCurrency || "").toUpperCase();
  const totalAmountCents = Number(orderDetails.orderTotalAmount || 0);
  const firstTx = Array.isArray(parsed.transactions) && parsed.transactions.length > 0 ? parsed.transactions[0] : {};
  const externalTransactionId = String(firstTx.uuid || "");

  if (cfg.shopId && shopId && shopId !== cfg.shopId) {
    throw new HttpsError("permission-denied", "El merchantId de la respuesta no coincide.");
  }
  if (orderId && parsedOrderId !== orderId) {
    throw new HttpsError("invalid-argument", "orderId no coincide con kr-answer.");
  }

  const resolvedFeeId = feeId || (firstTx.metadata && firstTx.metadata.feeId) || "";
  if (!resolvedFeeId) {
    throw new HttpsError("invalid-argument", "feeId ausente en la confirmación de Izipay.");
  }

  const feeRef = db.collection("studentFees").doc(resolvedFeeId);
  const feeSnap = await feeRef.get();
  if (!feeSnap.exists) {
    throw new HttpsError("not-found", "Cuota no encontrada.");
  }
  const fee = feeSnap.data() || {};
  const expectedCents = Math.round(Number(fee.finalAmountPen || 0) * 100);
  if (currency !== "PEN" || totalAmountCents !== expectedCents) {
    throw new HttpsError("failed-precondition", "Monto o moneda no coincide con la cuota esperada.");
  }

  const txId = `tx_${parsedOrderId}`;
  const txRef = db.collection("izipayTransactions").doc(txId);

  if (orderStatus !== "PAID") {
    await txRef.set(
      {
        feeId: resolvedFeeId,
        studentUid: fee.studentUid,
        studentName: fee.studentName || "",
        orderId: parsedOrderId,
        merchantId: shopId || cfg.shopId,
        amountPen: expectedCents / 100,
        currency,
        status: orderStatus === "UNPAID" ? "UNPAID" : "FAILED",
        externalTransactionId,
        krHashVerified: true,
        confirmationSource: source,
        errorDetail: `Estado reportado por Izipay: ${orderStatus}`,
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    return {
      verified: true,
      orderStatus,
      feeId: resolvedFeeId,
      transactionId: txId,
      amountPen: expectedCents / 100,
      currency,
      message: `Operación Izipay en estado ${orderStatus}.`,
    };
  }

  // Idempotency guard inside transaction
  await db.runTransaction(async (t) => {
    const currentFee = await t.get(feeRef);
    if (currentFee.data() && currentFee.data().status === "PAGADO") {
      return;
    }
    const todayIso = new Date().toISOString().slice(0, 10);
    t.update(feeRef, {
      status: "PAGADO",
      paymentMethod: "IZIPAY",
      transactionRef: externalTransactionId || parsedOrderId,
      paidAtLabel: todayIso,
      confirmedByUid: "IZIPAY_GATEWAY",
      confirmedByName: `Izipay (${source})`,
      rejectionReason: "",
      updatedAt: FieldValue.serverTimestamp(),
    });
    t.set(
      txRef,
      {
        feeId: resolvedFeeId,
        studentUid: fee.studentUid,
        studentName: fee.studentName || "",
        orderId: parsedOrderId,
        merchantId: shopId || cfg.shopId,
        amountPen: expectedCents / 100,
        currency,
        status: "PAID",
        paymentMethodLabel: "IZIPAY",
        externalTransactionId,
        krHashVerified: true,
        confirmationSource: source,
        errorDetail: "",
        updatedAt: FieldValue.serverTimestamp(),
        createdAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    const notifId = `notif_${crypto.randomUUID().replace(/-/g, "").slice(0, 14)}`;
    t.set(db.collection("userNotifications").doc(notifId), {
      recipientUid: fee.studentUid,
      title: "Pago Izipay confirmado",
      message: `Tu pago de cuota ${fee.month}/${fee.year} por S/ ${(expectedCents / 100).toFixed(2)} fue confirmado por Izipay.`,
      category: "PAYMENT_CONFIRMATION",
      isRead: false,
      relatedEntityType: "studentFees",
      relatedEntityId: resolvedFeeId,
      eventDateLabel: todayIso,
      createdAt: FieldValue.serverTimestamp(),
    });
  });

  await writeAudit(
    fee.studentUid,
    "",
    "IZIPAY_PAYMENT_CONFIRMED",
    "studentFees",
    resolvedFeeId,
    `Orden ${parsedOrderId} verificada por HMAC (${source}) por S/ ${(expectedCents / 100).toFixed(2)}`
  );

  return {
    verified: true,
    orderStatus: "PAID",
    feeId: resolvedFeeId,
    transactionId: txId,
    amountPen: expectedCents / 100,
    currency,
    message: "Pago verificado y cuota marcada como PAGADA.",
  };
}

exports.verifyIzipayPayment = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Autenticación requerida.");
  }
  const uid = request.auth.uid;
  const data = request.data || {};
  const feeId = String(data.feeId || "").trim();
  if (!feeId) {
    throw new HttpsError("invalid-argument", "feeId obligatorio.");
  }
  const feeSnap = await db.collection("studentFees").doc(feeId).get();
  if (!feeSnap.exists) {
    throw new HttpsError("not-found", "Cuota no encontrada.");
  }
  const fee = feeSnap.data() || {};
  const callerIsAdmin =
    (await db.collection("admins").doc(uid).get()).exists ||
    (await db.collection("superAdmins").doc(uid).get()).exists;
  if (fee.studentUid !== uid && !callerIsAdmin) {
    throw new HttpsError("permission-denied", "No tienes permiso para verificar esta cuota.");
  }
  return finalizeVerifiedIzipayPayment({
    feeId,
    orderId: String(data.orderId || "").trim(),
    krAnswer: String(data.krAnswer || ""),
    krHash: String(data.krHash || "").trim(),
    source: "CLIENT_RETURN",
  });
});

exports.izipayIpnWebhook = onRequest(async (req, res) => {
  if (req.method !== "POST") {
    res.status(405).send("Method Not Allowed");
    return;
  }
  try {
    const body = req.body || {};
    const krAnswer = body["kr-answer"];
    const krHash = body["kr-hash"];
    if (!krAnswer || !krHash) {
      res.status(400).json({ error: "Missing kr-answer or kr-hash" });
      return;
    }
    const result = await finalizeVerifiedIzipayPayment({
      feeId: "",
      orderId: "",
      krAnswer: typeof krAnswer === "string" ? krAnswer : JSON.stringify(krAnswer),
      krHash: String(krHash),
      source: "IPN_WEBHOOK",
    });
    res.status(200).json({ ok: true, result });
  } catch (err) {
    console.warn("izipayIpnWebhook rejected:", err && err.code ? err.code : "ERROR");
    res.status(403).json({ ok: false, error: "Invalid IPN signature or payload" });
  }
});

// ============================================================================
// FCM PUSH NOTIFICATIONS, TOKEN BINDING, & SCHEDULED REMINDERS
// ============================================================================

function fcmTokenDocId(token) {
  return sha256Hex(String(token || "").trim()).slice(0, 32);
}

function limaTodayIso() {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: "America/Lima",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(new Date());
  const byType = Object.fromEntries(parts.map((p) => [p.type, p.value]));
  return `${byType.year}-${byType.month}-${byType.day}`;
}

function diffDaysYmd(fromYmd, toYmd) {
  const a = Date.parse(`${fromYmd}T00:00:00Z`);
  const b = Date.parse(`${toYmd}T00:00:00Z`);
  if (!Number.isFinite(a) || !Number.isFinite(b)) return null;
  return Math.round((b - a) / 86400000);
}

async function loadParentPortalEnabled() {
  const snap = await db.collection("appSettings").doc("main").get();
  return snap.exists && snap.data() && snap.data().parentPortalEnabled === true;
}

async function isAuthEmailVerified(uid) {
  try {
    const authUser = await auth.getUser(uid);
    return authUser.disabled !== true && authUser.emailVerified === true;
  } catch {
    return false;
  }
}

async function sendFcmToUserWithDedupe({
  targetUid,
  dedupeKey,
  triggerType,
  entityId,
  title,
  body,
  category,
  targetTab,
  isSensitiveFee = false,
  isMandatory = false,
  publisherUid = "",
  publisherIncluded = false,
}) {
  if (!targetUid || !dedupeKey) return { skipped: true, acceptedByFcm: 0 };
  const logRef = db.collection("notificationDispatchLogs").doc(dedupeKey);

  // Atomic idempotency reservation prevents concurrent retries from dispatching duplicates
  const reserved = await db.runTransaction(async (tx) => {
    const existing = await tx.get(logRef);
    if (existing.exists) return false;
    tx.create(logRef, {
      dedupeKey,
      triggerType,
      eventType: triggerType,
      entityId: String(entityId || ""),
      targetUid,
      publisherUid: String(publisherUid || ""),
      publisherIncluded: publisherIncluded === true,
      category: String(category || "ADMINISTRATIVE"),
      sentCount: 0,
      acceptedByFcm: 0,
      totalTokens: 0,
      failedCount: 0,
      invalidTokenCount: 0,
      status: "DISPATCHING",
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
    return true;
  }).catch(() => false);

  if (!reserved) {
    return { skipped: true, acceptedByFcm: 0 };
  }

  const emailVerified = await isAuthEmailVerified(targetUid);
  if (!emailVerified) {
    await logRef.update({
      status: "SKIPPED_UNVERIFIED_OR_DISABLED",
      updatedAt: FieldValue.serverTimestamp(),
    });
    return { skipped: true, acceptedByFcm: 0 };
  }

  const prefSnap = await db
    .collection("users")
    .doc(targetUid)
    .collection("preferences")
    .doc("channels")
    .get();
  const prefData = prefSnap.exists ? prefSnap.data() || {} : null;
  if (!resolveAllowedByPreferences(prefData, category, isMandatory)) {
    await logRef.update({
      status: "OPTED_OUT",
      updatedAt: FieldValue.serverTimestamp(),
    });
    return { skipped: true, acceptedByFcm: 0 };
  }

  const tokensSnap = await db
    .collection("users")
    .doc(targetUid)
    .collection("fcmTokens")
    .where("activeUid", "==", targetUid)
    .get();

  const tokens = tokensSnap.docs
    .filter((d) => {
      const data = d.data() || {};
      return data.tokenStatus !== "INVALID" && data.tokenStatus !== "UNBOUND";
    })
    .map((d) => ({ ref: d.ref, token: String((d.data() || {}).token || "").trim() }))
    .filter((entry) => entry.token.length >= 16);

  if (tokens.length === 0) {
    await logRef.update({
      status: "NO_TOKENS",
      totalTokens: 0,
      updatedAt: FieldValue.serverTimestamp(),
    });
    return { skipped: false, acceptedByFcm: 0 };
  }

  // Data-only payload ensures Android SportsMessagingService applies lockscreen VISIBILITY_PRIVATE and activeUid isolation
  const payload = buildPushMessagePayload({
    targetUid,
    dedupeKey,
    eventType: triggerType,
    entityId,
    title,
    body,
    category,
    targetTab,
    isSensitiveFee,
    isMandatory,
  });

  let summary;
  try {
    const response = await messaging.sendEachForMulticast({
      tokens: tokens.map((t) => t.token),
      data: payload.data,
      android: payload.android,
    });
    summary = summarizeDispatchResults(tokens, response);
  } catch (err) {
    await logRef.update({
      status: "FAILED",
      errorSummary: String(err && err.code ? err.code : "fcm_send_error").slice(0, 80),
      updatedAt: FieldValue.serverTimestamp(),
    });
    return { skipped: false, acceptedByFcm: 0 };
  }

  if (summary.invalidTokenDocs.length > 0) {
    await Promise.allSettled(summary.invalidTokenDocs.map((entry) => entry.ref.delete()));
  }

  await logRef.update({
    sentCount: summary.acceptedByFcm,
    acceptedByFcm: summary.acceptedByFcm,
    totalTokens: summary.totalTokens,
    failedCount: summary.failedCount,
    invalidTokenCount: summary.invalidTokenCount,
    errorCodes: summary.errorCodes,
    status: summary.status,
    deliveryNote: summary.deliveryNote,
    updatedAt: FieldValue.serverTimestamp(),
  });

  return { skipped: false, sentCount: summary.acceptedByFcm, acceptedByFcm: summary.acceptedByFcm };
}

async function resolveEligibleAudienceUids({
  targetAudience = "ALL",
  groupId = "",
  categoryId = "",
  disciplineId = "",
  creatorUid = "",
  includeAdmins = true,
}) {
  const parentPortalEnabled = await loadParentPortalEnabled();
  const usersSnap = await db.collection("users").where("status", "==", "ACTIVE").get();
  return usersSnap.docs
    .map((d) => ({ uid: d.id, ...(d.data() || {}) }))
    .filter((user) =>
      isEligibleRecipient(user, {
        targetAudience,
        groupId,
        categoryId,
        disciplineId,
        creatorUid,
        includeAdmins,
        parentPortalEnabled,
      })
    )
    .map((u) => u.uid)
    .slice(0, 200);
}

async function fanOutInstitutionalPush({
  eventType,
  entityId,
  versionOrDate,
  title,
  body,
  category,
  targetTab,
  targetAudience = "ALL",
  groupId = "",
  categoryId = "",
  disciplineId = "",
  creatorUid = "",
  isMandatory = false,
}) {
  const recipientUids = await resolveEligibleAudienceUids({
    targetAudience,
    groupId,
    categoryId,
    disciplineId,
    creatorUid,
    includeAdmins: true,
  });
  // Explicitly preserve creator admin/super_admin inclusion even if not returned by query filter
  const finalUids = creatorUid
    ? Array.from(new Set([creatorUid, ...recipientUids]))
    : recipientUids;

  await Promise.allSettled(
    finalUids.map((uid) =>
      sendFcmToUserWithDedupe({
        targetUid: uid,
        dedupeKey: buildStableDedupeKey(eventType, entityId, versionOrDate, uid),
        triggerType: eventType,
        entityId,
        title,
        body,
        category,
        targetTab,
        isSensitiveFee: false,
        isMandatory,
        publisherUid: creatorUid,
        publisherIncluded: Boolean(creatorUid) && finalUids.includes(creatorUid),
      })
    )
  );
  return finalUids.length;
}

exports.registerFcmToken = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Autenticación requerida.");
  }
  if (request.auth.token && request.auth.token.email_verified !== true) {
    throw new HttpsError("permission-denied", "Debes verificar tu correo antes de activar notificaciones.");
  }
  const uid = request.auth.uid;
  const token = String((request.data && request.data.token) || "").trim();
  const installationId = String((request.data && request.data.installationId) || "").trim().slice(0, 64);
  const appVersion = String((request.data && request.data.appVersion) || "").trim().slice(0, 32);
  if (token.length < 16 || token.length > 512) {
    throw new HttpsError("invalid-argument", "Token FCM inválido.");
  }
  const docId = fcmTokenDocId(token);
  const ref = db.collection("users").doc(uid).collection("fcmTokens").doc(docId);
  const existing = await ref.get();
  await ref.set({
    userId: uid,
    token,
    platform: "ANDROID",
    activeUid: uid,
    installationId,
    appVersion,
    tokenStatus: "ACTIVE",
    registeredAt: existing.exists && existing.data().registeredAt
      ? existing.data().registeredAt
      : FieldValue.serverTimestamp(),
    lastActiveAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
  });
  return { registered: true, tokenId: docId };
});

exports.unregisterFcmToken = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Autenticación requerida.");
  }
  const uid = request.auth.uid;
  const token = String((request.data && request.data.token) || "").trim();
  if (!token) return { removed: false };
  const docId = fcmTokenDocId(token);
  await db.collection("users").doc(uid).collection("fcmTokens").doc(docId).delete();
  return { removed: true, tokenId: docId };
});

exports.onStudentFeeWriteSendNotifications = onDocumentWritten(
  { document: "studentFees/{feeId}", database: DATABASE_ID },
  async (event) => {
    const after = event.data && event.data.after ? event.data.after.data() : null;
    const before = event.data && event.data.before ? event.data.before.data() : null;
    if (!after || !after.studentUid) return;

    const feeId = event.params.feeId;
    const prevStatus = before ? before.status : "";
    const nextStatus = after.status || "";
    if (prevStatus === nextStatus) return;

    if (nextStatus === "PAGADO") {
      await sendFcmToUserWithDedupe({
        targetUid: after.studentUid,
        dedupeKey: buildStableDedupeKey("FEE_PAID", feeId, "v1", after.studentUid),
        triggerType: "FEE_PAID",
        entityId: feeId,
        title: "Mensualidad confirmada",
        body: `Tu mensualidad de ${after.month}/${after.year} ha sido marcada como PAGADA.`,
        category: "PAYMENT_CONFIRMATION",
        targetTab: "PAYMENTS",
        isSensitiveFee: true,
      });
    } else if (nextStatus === "RECHAZADO") {
      const versionKey = String(after.rejectionCount || after.updatedAtIso || limaTodayIso());
      await sendFcmToUserWithDedupe({
        targetUid: after.studentUid,
        dedupeKey: buildStableDedupeKey("FEE_REJECTED", feeId, versionKey, after.studentUid),
        triggerType: "FEE_REJECTED",
        entityId: feeId,
        title: "Actualización de mensualidad",
        body: "Revisa tu comprobante en la sección Mis mensualidades.",
        category: "FINANCIAL",
        targetTab: "PAYMENTS",
        isSensitiveFee: true,
      });
    }
  }
);

exports.onAnnouncementWriteSendPush = onDocumentWritten(
  { document: "announcements/{annId}", database: DATABASE_ID },
  async (event) => {
    const after = event.data && event.data.after ? event.data.after.data() : null;
    if (!after || after.active !== true || after.sendPushNotification !== true) return;
    if (after.publishStatus === "SCHEDULED") return;

    const annId = event.params.annId;
    const version = Number(after.version || 1);
    const today = limaTodayIso();
    if (after.expiresAtIso && String(after.expiresAtIso).slice(0, 10) < today) return;

    const creatorUid = String(after.createdByUid || after.senderUid || "").trim();
    const isMandatory = after.priority === "MANDATORY" || after.requiresAck === true;
    await fanOutInstitutionalPush({
      eventType: "ANNOUNCEMENT",
      entityId: annId,
      versionOrDate: `v${version}`,
      title: String(after.title || "Nuevo comunicado"),
      body: String(after.body || "").slice(0, 220),
      category: "ANNOUNCEMENTS",
      targetTab: "ANNOUNCEMENTS",
      targetAudience: String(after.targetAudience || "ALL"),
      groupId: String(after.targetGroupId || ""),
      categoryId: String(after.targetCategoryId || ""),
      disciplineId: String(after.targetDisciplineId || ""),
      creatorUid,
      isMandatory,
    });
  }
);

// Prepared institutional & sports push triggers (NOT deployed — requires Blaze)
exports.onTournamentWriteSendPush = onDocumentWritten(
  { document: "tournaments/{tournamentId}", database: DATABASE_ID },
  async (event) => {
    const before = event.data && event.data.before ? event.data.before.data() : null;
    const after = event.data && event.data.after ? event.data.after.data() : null;
    if (!after || after.active === false) return;
    const isNewPublish = !before || (before.status !== after.status && after.status === "OPEN");
    if (!isNewPublish) return;
    const copy = buildEventCopy("TOURNAMENT_PUBLISHED", after.name || after.title || "");
    await fanOutInstitutionalPush({
      eventType: "TOURNAMENT_PUBLISHED",
      entityId: event.params.tournamentId,
      versionOrDate: String(after.status || "v1"),
      title: copy.title,
      body: copy.body,
      category: "TOURNAMENTS",
      targetTab: "TOURNAMENTS",
      targetAudience: "ALL",
      creatorUid: String(after.createdByUid || ""),
    });
  }
);

exports.onClassSessionWriteSendPush = onDocumentWritten(
  { document: "classSessions/{sessionId}", database: DATABASE_ID },
  async (event) => {
    const before = event.data && event.data.before ? event.data.before.data() : null;
    const after = event.data && event.data.after ? event.data.after.data() : null;
    if (!after) return;
    const statusChangedToCancelled = after.status === "CANCELLED" && (!before || before.status !== "CANCELLED");
    const scheduleChanged = before && (
      before.date !== after.date ||
      before.startTime !== after.startTime ||
      before.location !== after.location
    );
    if (!statusChangedToCancelled && !scheduleChanged) return;
    const eventType = statusChangedToCancelled ? "TRAINING_CANCELLED" : "TRAINING_UPDATED";
    const copy = buildEventCopy(eventType, after.title || after.groupName || "");
    await fanOutInstitutionalPush({
      eventType,
      entityId: event.params.sessionId,
      versionOrDate: `${after.date || ""}_${after.startTime || ""}_${after.status || ""}`,
      title: copy.title,
      body: copy.body,
      category: "TRAININGS",
      targetTab: "AGENDA",
      targetAudience: after.groupId ? "GROUP" : "ALL",
      groupId: String(after.groupId || ""),
      creatorUid: String(after.updatedByUid || after.coachUid || ""),
    });
  }
);

exports.onTeamCallUpWriteSendPush = onDocumentWritten(
  { document: "teamCallUps/{callUpId}", database: DATABASE_ID },
  async (event) => {
    const before = event.data && event.data.before ? event.data.before.data() : null;
    const after = event.data && event.data.after ? event.data.after.data() : null;
    if (!after || after.active === false) return;
    if (before && before.status === after.status) return;
    const copy = buildEventCopy("CALL_UP_PUBLISHED", after.title || after.matchTitle || "");
    await fanOutInstitutionalPush({
      eventType: "CALL_UP_PUBLISHED",
      entityId: event.params.callUpId,
      versionOrDate: String(after.status || "v1"),
      title: copy.title,
      body: copy.body,
      category: "CALL_UPS",
      targetTab: "CALL_UPS",
      targetAudience: after.groupId ? "GROUP" : "ALL",
      groupId: String(after.groupId || ""),
      creatorUid: String(after.createdByUid || ""),
    });
  }
);

exports.onSportsTvWriteSendPush = onDocumentWritten(
  { document: "sportsTvItems/{itemId}", database: DATABASE_ID },
  async (event) => {
    const before = event.data && event.data.before ? event.data.before.data() : null;
    const after = event.data && event.data.after ? event.data.after.data() : null;
    if (!after || after.active === false || after.status !== "PUBLISHED") return;
    if (before && before.status === "PUBLISHED") return;
    const copy = buildEventCopy("SPORTS_TV_PUBLISHED", after.title || "");
    await fanOutInstitutionalPush({
      eventType: "SPORTS_TV_PUBLISHED",
      entityId: event.params.itemId,
      versionOrDate: "published_v1",
      title: copy.title,
      body: copy.body,
      category: "SPORTS_TV",
      targetTab: "SPORTS_TV",
      targetAudience: "ALL",
      creatorUid: String(after.createdByUid || after.authorUid || ""),
    });
  }
);

exports.onAchievementWriteSendPush = onDocumentWritten(
  { document: "studentAchievements/{achId}", database: DATABASE_ID },
  async (event) => {
    const before = event.data && event.data.before ? event.data.before.data() : null;
    const after = event.data && event.data.after ? event.data.after.data() : null;
    if (!after || after.approvalStatus !== "APPROVED") return;
    if (before && before.approvalStatus === "APPROVED") return;
    const copy = buildEventCopy("ACHIEVEMENT_APPROVED", after.title || "");
    const recipients = Array.from(new Set([after.studentUid, after.approvedByUid].filter(Boolean)));
    await Promise.allSettled(
      recipients.map((uid) =>
        sendFcmToUserWithDedupe({
          targetUid: uid,
          dedupeKey: buildStableDedupeKey("ACHIEVEMENT_APPROVED", event.params.achId, "approved", uid),
          triggerType: "ACHIEVEMENT_APPROVED",
          entityId: event.params.achId,
          title: copy.title,
          body: copy.body,
          category: "TOURNAMENTS",
          targetTab: "ACHIEVEMENTS",
          publisherUid: String(after.approvedByUid || ""),
          publisherIncluded: recipients.includes(String(after.approvedByUid || "")),
        })
      )
    );
  }
);

exports.onAcademyEventWriteSendPush = onDocumentWritten(
  { document: "academyEvents/{eventId}", database: DATABASE_ID },
  async (event) => {
    const before = event.data && event.data.before ? event.data.before.data() : null;
    const after = event.data && event.data.after ? event.data.after.data() : null;
    if (!after || after.active === false) return;
    if (before) return;
    await fanOutInstitutionalPush({
      eventType: "ACADEMY_EVENT_CREATED",
      entityId: event.params.eventId,
      versionOrDate: "v1",
      title: String(after.title || "Nuevo evento institucional"),
      body: String(after.description || "Revisa los detalles en el calendario de la academia.").slice(0, 220),
      category: "ANNOUNCEMENTS",
      targetTab: "AGENDA",
      targetAudience: after.groupId ? "GROUP" : "ALL",
      groupId: String(after.groupId || ""),
      creatorUid: String(after.createdByUid || ""),
    });
  }
);

exports.processScheduledFeeRemindersAndAnnouncements = onSchedule(
  { schedule: "0 9 * * *", timeZone: "America/Lima" },
  async () => {
    const today = limaTodayIso();
    const nowIso = new Date().toISOString().slice(0, 16);

    // 1. Publish due scheduled announcements
    const scheduledAnns = await db
      .collection("announcements")
      .where("publishStatus", "==", "SCHEDULED")
      .where("active", "==", true)
      .get();

    for (const docSnap of scheduledAnns.docs) {
      const ann = docSnap.data() || {};
      if (ann.scheduledAtIso && String(ann.scheduledAtIso).slice(0, 16) <= nowIso) {
        await docSnap.ref.update({
          publishStatus: "PUBLISHED",
          updatedAt: FieldValue.serverTimestamp(),
        });
      }
    }

    // 2. Evaluate fee reminders based on appSettings/main
    const settingsSnap = await db.collection("appSettings").doc("main").get();
    const settings = settingsSnap.exists ? settingsSnap.data() || {} : {};
    const feeRemindersEnabled = settings.feeRemindersEnabled !== false;
    const overdueRemindersEnabled = settings.overdueRemindersEnabled !== false;
    const daysBefore = Number(settings.reminderDaysBeforeDue || 3);

    if (!feeRemindersEnabled && !overdueRemindersEnabled) return;

    const feesSnap = await db
      .collection("studentFees")
      .where("status", "in", ["PENDIENTE", "VENCIDO", "RECHAZADO"])
      .get();

    for (const feeDoc of feesSnap.docs) {
      const fee = feeDoc.data() || {};
      if (!fee.studentUid || fee.isScholarshipExempt === true || fee.status === "PAGADO") continue;
      const diff = diffDaysYmd(today, String(fee.dueDate || "").slice(0, 10));
      if (diff === null) continue;

      let triggerType = null;
      let title = "";
      let body = "";
      if (feeRemindersEnabled && diff >= 0 && diff <= daysBefore) {
        triggerType = "FEE_UPCOMING";
        title = "Recordatorio de mensualidad";
        body = `Tu mensualidad de ${fee.month}/${fee.year} vence el ${fee.dueDate}.`;
      } else if (overdueRemindersEnabled && diff < 0) {
        triggerType = "FEE_OVERDUE";
        title = "Mensualidad pendiente";
        body = `Tienes una mensualidad pendiente de ${fee.month}/${fee.year}. Regularízala en la app.`;
      }
      if (!triggerType) continue;

      const dedupeKey = `${triggerType.toLowerCase()}_${feeDoc.id}_${today}`;
      const existingDispatch = await db.collection("notificationDispatchLogs").doc(dedupeKey).get();
      if (existingDispatch.exists) continue;

      const notifId = `notif_${dedupeKey}`.slice(0, 64);
      await db.collection("userNotifications").doc(notifId).set({
        recipientUid: fee.studentUid,
        title,
        message: body,
        category: "REMINDER",
        isRead: false,
        relatedEntityType: "studentFees",
        relatedEntityId: feeDoc.id,
        eventDateLabel: fee.dueDate,
        dedupeKey,
        targetTab: "PAYMENTS",
        deepLinkEntityId: feeDoc.id,
        createdAt: FieldValue.serverTimestamp(),
      });

      await sendFcmToUserWithDedupe({
        targetUid: fee.studentUid,
        dedupeKey,
        triggerType,
        entityId: feeDoc.id,
        title,
        body,
        category: "REMINDER",
        targetTab: "PAYMENTS",
        isSensitiveFee: true,
      });
    }
  }
);

// ============================================================================
// PHASE 12 — QR ATTENDANCE HMAC VERIFICATION HOOK (PREPARED, NOT DEPLOYED)
// Requires Firebase Blaze plan + Secret Manager variable `QR_HMAC_SECRET`.
// While on Spark plan, the app enforces short-lived `expiresAt` and group
// membership in `firestore.rules` with deterministic `att_{sessionId}_{uid}`.
// ============================================================================
exports.validateQrAttendanceHmac = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Autenticación requerida.");
  }
  const secret = String(process.env.QR_HMAC_SECRET || "").trim();
  if (!secret) {
    throw new HttpsError(
      "failed-precondition",
      "QR_HMAC_SECRET no está configurado en el servidor (requiere despliegue en Blaze)."
    );
  }
  const { sessionId, tokenId, expiresAtMs, signatureHex } = request.data || {};
  if (!sessionId || !tokenId || !expiresAtMs || !signatureHex) {
    throw new HttpsError("invalid-argument", "Faltan parámetros del token QR firmado.");
  }
  if (Date.now() > Number(expiresAtMs)) {
    throw new HttpsError("deadline-exceeded", "El código QR firmado ha expirado.");
  }
  const payload = `SALQR|v1|${String(sessionId).trim()}|${String(tokenId).trim()}|${Number(expiresAtMs)}`;
  const expected = crypto.createHmac("sha256", secret).update(payload, "utf8").digest("hex");
  if (!timingSafeHexEquals(expected.toLowerCase(), String(signatureHex).trim().toLowerCase())) {
    throw new HttpsError("permission-denied", "Firma HMAC del código QR inválida.");
  }
  const studentUid = request.auth.uid;
  const attId = `att_${String(sessionId).trim()}_${studentUid}`;
  const attRef = db.collection("attendance").doc(attId);
  await db.runTransaction(async (tx) => {
    const existing = await tx.get(attRef);
    if (existing.exists) {
      throw new HttpsError("already-exists", "La asistencia ya fue registrada para esta sesión.");
    }
    const tokenSnap = await tx.get(db.collection("attendanceQrTokens").doc(String(tokenId).trim()));
    if (!tokenSnap.exists || tokenSnap.data().revoked === true) {
      throw new HttpsError("permission-denied", "El token QR fue revocado o no existe.");
    }
    const tok = tokenSnap.data();
    const grpSnap = await tx.get(db.collection("groups").doc(String(tok.groupId || "")));
    const members = (grpSnap.exists && Array.isArray(grpSnap.data().studentUids)) ? grpSnap.data().studentUids : [];
    if (!members.includes(studentUid)) {
      throw new HttpsError("permission-denied", "No perteneces al grupo de esta sesión.");
    }
    tx.create(attRef, {
      sessionId: tok.sessionId,
      sessionDate: tok.sessionDate,
      groupId: tok.groupId,
      studentUid,
      studentName: String(request.auth.token.name || "Deportista").slice(0, 120),
      coachUid: tok.coachUid,
      status: "PRESENT",
      sportObservation: "",
      recordedByUid: studentUid,
      correctionReason: "",
      checkInSource: "QR",
      qrTokenId: tok.tokenId,
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
  });
  return { ok: true, attendanceId: attId };
});



