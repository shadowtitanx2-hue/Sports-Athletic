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
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { onDocumentWritten } = require("firebase-functions/v2/firestore");

initializeApp();

const SUPER_ADMIN_EMAIL = "eltails9000@gmail.com";
const SUPER_ADMIN_NOMBRES = "Administrador";
const SUPER_ADMIN_APELLIDOS = "principal";
const DATABASE_ID = "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854";

const db = getFirestore(DATABASE_ID);
const auth = getAuth();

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
  const actor = await resolveCallerPrivilege(request.auth);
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
  if (!["ADMIN", "TEACHER", "STUDENT"].includes(role)) {
    throw new HttpsError("invalid-argument", "Rol inválido.");
  }
  if (role === "ADMIN" && !actor.isSuperAdmin) {
    throw new HttpsError("permission-denied", "Solo el SUPER_ADMIN puede crear administradores adicionales.");
  }

  let authUser;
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

  const oneTimeCode = generateSecureCode(20);
  const codeHash = sha256Hex(oneTimeCode);
  const inviteId = `inv_${crypto.randomUUID().replace(/-/g, "").slice(0, 16)}`;

  const batch = db.batch();
  batch.set(db.collection("invites").doc(inviteId), {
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

  let passwordSetupLink = null;
  try {
    passwordSetupLink = await auth.generatePasswordResetLink(email);
  } catch (_) {
    // Optional if Email/Password provider is not enabled alongside Google Sign-In
  }

  await writeAudit(
    actor.uid,
    actor.email,
    "CREATE_MANAGED_USER",
    "users",
    authUser.uid,
    `Cuenta ${role} creada para ${email} (activación pendiente)`
  );

  return {
    uid: authUser.uid,
    inviteId,
    email,
    role,
    oneTimeCode,
    passwordSetupLink,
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
      ["ADMIN", "TEACHER", "STUDENT"].includes(d.role) &&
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

