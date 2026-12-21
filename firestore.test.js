const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const assert = require("node:assert");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_uid_1";
const ADMIN_EMAIL = "shadowtitanx2@gmail.com";
const TEACHER_UID = "teacher_uid_1";
const STUDENT_A_UID = "student_uid_a";
const STUDENT_B_UID = "student_uid_b";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").get());
  await assertFails(db.collection("students").get());
  await assertFails(db.collection("classSessions").get());
  await assertFails(db.collection("announcements").get());
  await assertFails(
    db.collection("enrollmentRequests").doc("req1").set({
      submittedByUid: "anon",
      nombres: "Test",
      apellidos: "User",
      contactEmail: "a@b.com",
      contactPhone: "934349867",
      disciplineName: "Básquetbol",
      categoryName: "Infantiles",
      minorApplicant: false,
      guardianConsent: false,
      status: "NEW",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("Spoofed admin email without email_verified=true is rejected", async () => {
  const spoofDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: ADMIN_EMAIL,
      email_verified: false,
    })
    .firestore();

  await assertFails(
    spoofDb.collection("admins").doc(ADMIN_UID).set({
      email: ADMIN_EMAIL,
      grantedByUid: ADMIN_UID,
      createdAt: pastDate(),
    })
  );
  await assertFails(spoofDb.collection("auditLogs").get());
});

test("Bootstrapped verified admin can create profile, categories, groups, sessions, and invites", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: ADMIN_EMAIL,
      email_verified: true,
    })
    .firestore();

  await assertSucceeds(
    adminDb.collection("users").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      email: ADMIN_EMAIL,
      nombres: "Admin",
      apellidos: "Principal",
      role: "ADMIN",
      status: "ACTIVE",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  await assertSucceeds(
    adminDb.collection("categories").doc("cat_infantiles").set({
      name: "Infantiles",
      ageRangeLabel: "13 a 14 años",
      description: "Categoría formativa",
      status: "ACTIVE",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  await assertSucceeds(
    adminDb.collection("classSessions").doc("sess_1").set({
      sessionDate: "2026-12-14",
      startMinutes: 1080,
      endMinutes: 1140,
      groupId: "grp_1",
      groupName: "Infantiles A",
      coachUid: TEACHER_UID,
      coachName: "Coach Principal",
      facilityId: "fac_1",
      facilityName: "Coliseo I.E. N° 10104 Juan Fanning García",
      participantUids: [STUDENT_A_UID],
      status: "SCHEDULED",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("Privilege escalation blocked: student cannot self-assign ADMIN/TEACHER or mutate own role", async () => {
  const studentDb = testEnv
    .authenticatedContext(STUDENT_A_UID, {
      email: "studenta@gmail.com",
      email_verified: true,
    })
    .firestore();

  // Direct ADMIN or TEACHER creation without invite fails
  await assertFails(
    studentDb.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "studenta@gmail.com",
      nombres: "Luis",
      apellidos: "Pérez",
      role: "ADMIN",
      status: "ACTIVE",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  await assertFails(
    studentDb.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "studenta@gmail.com",
      nombres: "Luis",
      apellidos: "Pérez",
      role: "TEACHER",
      status: "ACTIVE",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Valid GUEST creation succeeds, then attempting role upgrade fails
  await assertSucceeds(
    studentDb.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "studenta@gmail.com",
      nombres: "Luis",
      apellidos: "Pérez",
      role: "GUEST",
      status: "ACTIVE",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  await assertFails(
    studentDb.collection("users").doc(STUDENT_A_UID).update({
      role: "ADMIN",
      updatedAt: pastDate(500),
    })
  );
});

test("Invite claim flow grants invited role only to matching verified email", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("invites").doc("inv_student_a").set({
      email: "studenta@gmail.com",
      nombres: "Luis",
      apellidos: "Gallardo",
      role: "STUDENT",
      groupId: "grp_inf",
      disciplineId: "disc_basket",
      categoryId: "cat_inf",
      codeHash: "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
      status: "PENDING",
      createdByUid: ADMIN_UID,
      expiresAt: new Date(Date.now() + 86400000),
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
  });

  // Wrong user cannot claim Student A's invite
  const studentBDb = testEnv
    .authenticatedContext(STUDENT_B_UID, {
      email: "studentb@gmail.com",
      email_verified: true,
    })
    .firestore();
  await assertFails(studentBDb.collection("invites").doc("inv_student_a").get());

  // Matching verified email claims invite and creates STUDENT account
  const studentADb = testEnv
    .authenticatedContext(STUDENT_A_UID, {
      email: "studenta@gmail.com",
      email_verified: true,
    })
    .firestore();

  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "studenta@gmail.com",
      nombres: "Luis",
      apellidos: "Gallardo",
      role: "STUDENT",
      status: "ACTIVE",
      groupId: "grp_inf",
      disciplineId: "disc_basket",
      categoryId: "cat_inf",
      inviteId: "inv_student_a",
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  await assertSucceeds(
    studentADb.collection("invites").doc("inv_student_a").update({
      status: "CLAIMED",
      claimedByUid: STUDENT_A_UID,
      updatedAt: pastDate(500),
    })
  );
});

test("Cross-student isolation and filtered queries on attendance and students", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "a@gmail.com",
      nombres: "Student",
      apellidos: "A",
      role: "STUDENT",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(TEACHER_UID).set({
      userId: TEACHER_UID,
      email: "t@gmail.com",
      nombres: "Coach",
      apellidos: "T",
      role: "TEACHER",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("groups").doc("grp_1").set({
      name: "Infantiles A",
      disciplineId: "disc_1",
      categoryId: "cat_1",
      coachUid: TEACHER_UID,
      coachName: "Coach T",
      facilityId: "fac_1",
      facilityName: "Coliseo",
      capacity: 20,
      studentUids: [STUDENT_A_UID, STUDENT_B_UID],
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("attendance").doc("att_b").set({
      sessionId: "sess_1",
      sessionDate: "2026-12-14",
      groupId: "grp_1",
      studentUid: STUDENT_B_UID,
      studentName: "Student B",
      coachUid: TEACHER_UID,
      status: "PRESENT",
      recordedByUid: TEACHER_UID,
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("attendance").doc("att_a").set({
      sessionId: "sess_1",
      sessionDate: "2026-12-14",
      groupId: "grp_1",
      studentUid: STUDENT_A_UID,
      studentName: "Student A",
      coachUid: TEACHER_UID,
      status: "PRESENT",
      recordedByUid: TEACHER_UID,
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
  });

  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "a@gmail.com", email_verified: true }).firestore();
  // Unfiltered list fails
  await assertFails(studentADb.collection("attendance").get());
  // Other student's doc fails
  await assertFails(studentADb.collection("attendance").doc("att_b").get());
  // Own filtered query succeeds
  await assertSucceeds(
    studentADb.collection("attendance").where("studentUid", "==", STUDENT_A_UID).get()
  );
  // Student cannot alter own attendance
  await assertFails(
    studentADb.collection("attendance").doc("att_a").update({
      status: "EXCUSED",
      updatedAt: pastDate(500),
    })
  );

  // Teacher can record/update attendance for own session, cannot edit classSessions directly
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "t@gmail.com", email_verified: true }).firestore();
  await assertSucceeds(
    teacherDb.collection("attendance").where("coachUid", "==", TEACHER_UID).get()
  );
  await assertSucceeds(
    teacherDb.collection("attendance").doc("att_a").update({
      status: "LATE",
      sportObservation: "Llegó 10 minutos tarde",
      recordedByUid: TEACHER_UID,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    teacherDb.collection("classSessions").doc("sess_1").set({
      sessionDate: "2026-12-15",
      startMinutes: 1080,
      endMinutes: 1140,
      groupId: "grp_1",
      groupName: "Infantiles A",
      coachUid: TEACHER_UID,
      coachName: "Coach T",
      facilityId: "fac_1",
      facilityName: "Coliseo",
      status: "SCHEDULED",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("Mandatory 5-second server-bounded read acknowledgement enforces wait time", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "a@gmail.com",
      nombres: "Student",
      apellidos: "A",
      role: "STUDENT",
      status: "ACTIVE",
      createdAt: pastDate(20000),
      updatedAt: pastDate(20000),
    });
    await db.collection("notificationDeliveries").doc("del_fast").set({
      announcementId: "ann_1",
      announcementTitle: "Suspensión de clase",
      version: 1,
      userId: STUDENT_A_UID,
      userName: "Student A",
      userRole: "STUDENT",
      requiresAck: true,
      status: "OPENED",
      openedAt: new Date(Date.now() - 1000), // Only 1 second ago!
      createdAt: pastDate(10000),
      updatedAt: pastDate(1000),
    });
    await db.collection("notificationDeliveries").doc("del_ready").set({
      announcementId: "ann_2",
      announcementTitle: "Suspensión de clase v2",
      version: 2,
      userId: STUDENT_A_UID,
      userName: "Student A",
      userRole: "STUDENT",
      requiresAck: true,
      status: "OPENED",
      openedAt: new Date(Date.now() - 7000), // 7 seconds ago!
      createdAt: pastDate(15000),
      updatedAt: pastDate(7000),
    });
  });

  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "a@gmail.com", email_verified: true }).firestore();

  // Premature confirmation (< 5 seconds) MUST fail
  await assertFails(
    studentADb.collection("notificationDeliveries").doc("del_fast").update({
      status: "CONFIRMED",
      confirmedAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );
  await assertFails(
    studentADb.collection("notificationAcknowledgements").doc("ack_fast").set({
      announcementId: "ann_1",
      version: 1,
      userId: STUDENT_A_UID,
      deliveryId: "del_fast",
      declaredRead: true,
      confirmedAt: pastDate(100),
    })
  );

  // Confirmation after >= 5 seconds MUST succeed
  await assertSucceeds(
    studentADb.collection("notificationAcknowledgements").doc("ack_ready").set({
      announcementId: "ann_2",
      version: 2,
      userId: STUDENT_A_UID,
      deliveryId: "del_ready",
      declaredRead: true,
      confirmedAt: pastDate(100),
    })
  );
  await assertSucceeds(
    studentADb.collection("notificationDeliveries").doc("del_ready").update({
      status: "CONFIRMED",
      confirmedAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );

  // Student B cannot confirm on behalf of Student A
  const studentBDb = testEnv.authenticatedContext(STUDENT_B_UID).firestore();
  await assertFails(
    studentBDb.collection("notificationAcknowledgements").doc("ack_forged").set({
      announcementId: "ann_2",
      version: 2,
      userId: STUDENT_A_UID,
      deliveryId: "del_ready",
      declaredRead: true,
      confirmedAt: pastDate(100),
    })
  );
});

test("Audit logs are append-only and immutable", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: ADMIN_EMAIL,
      email_verified: true,
    })
    .firestore();

  await assertSucceeds(
    adminDb.collection("auditLogs").doc("log_1").set({
      actorUid: ADMIN_UID,
      actorEmail: ADMIN_EMAIL,
      action: "CREATE_SESSION",
      entityType: "classSessions",
      entityId: "sess_1",
      outcome: "SUCCESS",
      createdAt: pastDate(),
    })
  );

  await assertFails(
    adminDb.collection("auditLogs").doc("log_1").update({ outcome: "TAMPERED" })
  );
  await assertFails(adminDb.collection("auditLogs").doc("log_1").delete());
});

test("SUPER_ADMIN (eltails9000@gmail.com or custom claim) has full access and cannot be tampered with by normal ADMIN", async () => {
  const SUPER_UID = "super_admin_uid";
  const SUPER_EMAIL = "eltails9000@gmail.com";
  const SECOND_ADMIN_UID = "second_admin_uid";

  // Spoofed unverified eltails9000@gmail.com MUST fail
  const spoofSuperDb = testEnv
    .authenticatedContext(SUPER_UID, {
      email: SUPER_EMAIL,
      email_verified: false,
    })
    .firestore();
  await assertFails(
    spoofSuperDb.collection("superAdmins").doc(SUPER_UID).set({
      email: SUPER_EMAIL,
      grantedByUid: SUPER_UID,
      createdAt: pastDate(),
    })
  );

  // Verified eltails9000@gmail.com succeeds and creates superAdmins + own SUPER_ADMIN profile + new ADMIN
  const superDb = testEnv
    .authenticatedContext(SUPER_UID, {
      email: SUPER_EMAIL,
      email_verified: true,
    })
    .firestore();

  await assertSucceeds(
    superDb.collection("superAdmins").doc(SUPER_UID).set({
      email: SUPER_EMAIL,
      grantedByUid: SUPER_UID,
      createdAt: pastDate(),
    })
  );
  await assertSucceeds(
    superDb.collection("users").doc(SUPER_UID).set({
      userId: SUPER_UID,
      email: SUPER_EMAIL,
      nombres: "Administrador",
      apellidos: "principal",
      role: "SUPER_ADMIN",
      status: "ACTIVE",
      activationStatus: "ACTIVATED",
      lastLoginAt: pastDate(),
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // SUPER_ADMIN creates an additional ADMIN
  await assertSucceeds(
    superDb.collection("admins").doc(SECOND_ADMIN_UID).set({
      email: "segundo.admin@gmail.com",
      grantedByUid: SUPER_UID,
      createdAt: pastDate(),
    })
  );
  await assertSucceeds(
    superDb.collection("users").doc(SECOND_ADMIN_UID).set({
      userId: SECOND_ADMIN_UID,
      email: "segundo.admin@gmail.com",
      nombres: "Segundo",
      apellidos: "Admin",
      role: "ADMIN",
      status: "ACTIVE",
      activationStatus: "ACTIVATED",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Custom claim role == 'SUPER_ADMIN' is recognized
  const claimSuperDb = testEnv
    .authenticatedContext("claim_super_uid", {
      email: "claim@sports.local",
      email_verified: true,
      role: "SUPER_ADMIN",
    })
    .firestore();
  await assertSucceeds(claimSuperDb.collection("users").get());

  // Normal ADMIN CANNOT demote, suspend, deactivate, or delete SUPER_ADMIN
  const normalAdminDb = testEnv
    .authenticatedContext(SECOND_ADMIN_UID, {
      email: "segundo.admin@gmail.com",
      email_verified: true,
    })
    .firestore();

  await assertFails(
    normalAdminDb.collection("users").doc(SUPER_UID).update({
      role: "STUDENT",
      updatedAt: pastDate(100),
    })
  );
  await assertFails(
    normalAdminDb.collection("users").doc(SUPER_UID).update({
      status: "SUSPENDED",
      suspendedReason: "Intento no autorizado",
      updatedAt: pastDate(100),
    })
  );
  await assertFails(
    normalAdminDb.collection("users").doc(SUPER_UID).update({
      status: "INACTIVE",
      updatedAt: pastDate(100),
    })
  );
  await assertFails(normalAdminDb.collection("users").doc(SUPER_UID).delete());
  await assertFails(normalAdminDb.collection("superAdmins").doc(SUPER_UID).delete());

  // Normal ADMIN CANNOT create additional ADMINs or ADMIN invites
  await assertFails(
    normalAdminDb.collection("admins").doc("another_uid").set({
      email: "otro@gmail.com",
      grantedByUid: SECOND_ADMIN_UID,
      createdAt: pastDate(),
    })
  );
  await assertFails(
    normalAdminDb.collection("invites").doc("inv_admin_forbidden").set({
      email: "otro@gmail.com",
      nombres: "Otro",
      apellidos: "Admin",
      role: "ADMIN",
      codeHash: "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
      status: "PENDING",
      createdByUid: SECOND_ADMIN_UID,
      expiresAt: new Date(Date.now() + 86400000),
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Normal ADMIN CAN create and suspend a STUDENT account
  await assertSucceeds(
    normalAdminDb.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "studenta@gmail.com",
      nombres: "Luis",
      apellidos: "Gallardo",
      role: "STUDENT",
      status: "ACTIVE",
      activationStatus: "PENDING_ACTIVATION",
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );
  await assertSucceeds(
    normalAdminDb.collection("users").doc(STUDENT_A_UID).update({
      status: "SUSPENDED",
      suspendedReason: "Falta de asistencia reiterada",
      updatedAt: pastDate(500),
    })
  );
});

test("AdminAccessCodes permits bootstrapped admin initial code for eltails9000@gmail.com, enforces SUPER_ADMIN lock, and blocks students", async () => {
  const bootstrappedDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: ADMIN_EMAIL,
      email_verified: true,
    })
    .firestore();
  const superDb = testEnv
    .authenticatedContext("super_uid_real", {
      email: "eltails9000@gmail.com",
      email_verified: true,
    })
    .firestore();
  const studentDb = testEnv
    .authenticatedContext(STUDENT_A_UID, {
      email: "studenta@gmail.com",
      email_verified: true,
    })
    .firestore();

  const sampleHash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

  // Student cannot read or write adminAccessCodes
  await assertFails(
    studentDb.collection("adminAccessCodes").doc("principal_super_admin").set({
      email: "eltails9000@gmail.com",
      codeHash: sampleHash,
      requireOnLogin: true,
      lockedBySuperAdmin: false,
      updatedByUid: STUDENT_A_UID,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Bootstrapped admin CAN register initial access code for eltails9000@gmail.com
  await assertSucceeds(
    bootstrappedDb.collection("adminAccessCodes").doc("principal_super_admin").set({
      email: "eltails9000@gmail.com",
      codeHash: sampleHash,
      requireOnLogin: true,
      lockedBySuperAdmin: false,
      updatedByUid: ADMIN_UID,
      createdAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  // Principal super admin reads and locks their own access code
  await assertSucceeds(superDb.collection("adminAccessCodes").doc("principal_super_admin").get());
  await assertSucceeds(
    superDb.collection("adminAccessCodes").doc("principal_super_admin").update({
      codeHash: "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210",
      lockedBySuperAdmin: true,
      updatedByUid: "super_uid_real",
      updatedAt: pastDate(2000),
    })
  );

  // Once locked by SUPER_ADMIN, bootstrapped admin CANNOT overwrite it
  await assertFails(
    bootstrappedDb.collection("adminAccessCodes").doc("principal_super_admin").update({
      codeHash: sampleHash,
      lockedBySuperAdmin: false,
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(1000),
    })
  );
});

test("Maintenance mode: only admin can toggle appSettings/main and enrollmentRequests are blocked while active", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(TEACHER_UID).set({
      userId: TEACHER_UID,
      email: "prof@club.pe",
      nombres: "Carlos",
      apellidos: "Diaz",
      role: "TEACHER",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "alumno@club.pe",
      nombres: "Luis",
      apellidos: "Perez",
      role: "STUDENT",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
  });

  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "prof@club.pe", email_verified: true }).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "alumno@club.pe", email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();

  // Teacher and student CANNOT enable maintenance
  await assertFails(
    teacherDb.collection("appSettings").doc("main").set({
      timezone: "America/Lima",
      academyName: "Sports Athletic Lambayeque",
      pushConfigured: false,
      emailConfigured: false,
      maintenanceEnabled: true,
      updatedByUid: TEACHER_UID,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    studentDb.collection("appSettings").doc("main").set({
      timezone: "America/Lima",
      academyName: "Sports Athletic Lambayeque",
      pushConfigured: false,
      emailConfigured: false,
      maintenanceEnabled: true,
      updatedByUid: STUDENT_A_UID,
      updatedAt: pastDate(500),
    })
  );

  // Admin CAN enable maintenance mode
  await assertSucceeds(
    adminDb.collection("appSettings").doc("main").set({
      timezone: "America/Lima",
      academyName: "Sports Athletic Lambayeque",
      primaryPhone: "",
      pushConfigured: false,
      emailConfigured: false,
      maintenanceEnabled: true,
      maintenanceMessage: "Mantenimiento programado",
      maintenanceEstimatedReturn: "Hoy 8:00 p. m.",
      maintenanceUpdatedByUid: ADMIN_UID,
      maintenanceUpdatedByName: "Admin Principal",
      maintenanceUpdatedAt: pastDate(500),
      whatsappNumber: "934349867",
      whatsappInitialMessage: "Hola, quisiera obtener información sobre las inscripciones de SPORTS ATHLETIC LAMBAYEQUE.",
      officialContactInfo: "Coliseo Juan Fanning García",
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(500),
    })
  );

  // Unauthenticated visitor CAN read appSettings/main to see maintenance status, CANNOT list appSettings
  await assertSucceeds(unauthDb.collection("appSettings").doc("main").get());
  await assertFails(unauthDb.collection("appSettings").get());

  // Enrollment request creation MUST FAIL in backend while maintenanceEnabled == true
  await assertFails(
    studentDb.collection("enrollmentRequests").doc("enr_blocked").set({
      submittedByUid: STUDENT_A_UID,
      nombres: "Luis",
      apellidos: "Perez",
      contactEmail: "alumno@club.pe",
      contactPhone: "934349867",
      disciplineName: "Básquetbol",
      categoryName: "Infantiles",
      minorApplicant: false,
      guardianConsent: false,
      status: "NEW",
      createdAt: pastDate(200),
      updatedAt: pastDate(200),
    })
  );

  // Admin disables maintenance -> enrollment request creation succeeds again
  await assertSucceeds(
    adminDb.collection("appSettings").doc("main").update({
      maintenanceEnabled: false,
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(100),
    })
  );

  await assertSucceeds(
    studentDb.collection("enrollmentRequests").doc("enr_allowed").set({
      submittedByUid: STUDENT_A_UID,
      nombres: "Luis",
      apellidos: "Perez",
      contactEmail: "alumno@club.pe",
      contactPhone: "934349867",
      disciplineName: "Básquetbol",
      categoryName: "Infantiles",
      minorApplicant: false,
      guardianConsent: false,
      status: "NEW",
      createdAt: pastDate(50),
      updatedAt: pastDate(50),
    })
  );
});

test("Phase 1: Unverified accounts cannot read or claim privileged invites and cannot self-elevate to ADMIN", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("invites").doc("inv_teacher").set({
      email: "teacher.new@club.pe",
      nombres: "Elena",
      apellidos: "Vargas",
      role: "TEACHER",
      codeHash: "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
      status: "PENDING",
      createdByUid: ADMIN_UID,
      expiresAt: new Date(Date.now() + 86400000),
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("invites").doc("inv_admin").set({
      email: "admin.candidate@club.pe",
      nombres: "Marco",
      apellidos: "Quispe",
      role: "ADMIN",
      codeHash: "1111111111111111111111111111111111111111111111111111111111111111",
      status: "PENDING",
      createdByUid: "super_uid",
      expiresAt: new Date(Date.now() + 86400000),
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "admin.candidate@club.pe",
      nombres: "Marco",
      apellidos: "Quispe",
      role: "GUEST",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
  });

  // Unverified teacher cannot read or claim invite
  const unverifiedTeacherDb = testEnv
    .authenticatedContext("unverified_teacher_uid", {
      email: "teacher.new@club.pe",
      email_verified: false,
    })
    .firestore();
  await assertFails(unverifiedTeacherDb.collection("invites").doc("inv_teacher").get());
  await assertFails(
    unverifiedTeacherDb.collection("invites").where("email", "==", "teacher.new@club.pe").get()
  );
  await assertFails(
    unverifiedTeacherDb.collection("users").doc("unverified_teacher_uid").set({
      userId: "unverified_teacher_uid",
      email: "teacher.new@club.pe",
      nombres: "Elena",
      apellidos: "Vargas",
      role: "TEACHER",
      status: "ACTIVE",
      inviteId: "inv_teacher",
      accessCodeHash: "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Verified user CANNOT self-claim ADMIN invite from untrusted client
  const adminCandidateDb = testEnv
    .authenticatedContext(STUDENT_A_UID, {
      email: "admin.candidate@club.pe",
      email_verified: true,
    })
    .firestore();
  await assertFails(
    adminCandidateDb.collection("users").doc(STUDENT_A_UID).update({
      role: "ADMIN",
      inviteId: "inv_admin",
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    adminCandidateDb.collection("invites").doc("inv_admin").update({
      status: "CLAIMED",
      claimedByUid: STUDENT_A_UID,
      updatedAt: pastDate(200),
    })
  );
  // GUEST cannot forge auditLogs
  await assertFails(
    adminCandidateDb.collection("auditLogs").doc("log_forged").set({
      actorUid: STUDENT_A_UID,
      actorEmail: "admin.candidate@club.pe",
      action: "CREATE_INVITE",
      entityType: "invites",
      entityId: "inv_admin",
      outcome: "SUCCESS",
      createdAt: pastDate(200),
    })
  );
});

test("Phase 1: Normal ADMIN cannot read SUPER_ADMIN accessCodeHash; suspended teacher loses student PII access; TEACHER GROUP notices and deliveries work", async () => {
  const SUPER_UID = "super_uid_p1";
  const SECOND_ADMIN_UID = "second_admin_p1";
  const SUSPENDED_TEACHER_UID = "suspended_teacher_p1";
  const GUEST_UID = "guest_p1";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("superAdmins").doc(SUPER_UID).set({
      email: "eltails9000@gmail.com",
      grantedByUid: SUPER_UID,
      createdAt: pastDate(10000),
    });
    await db.collection("admins").doc(SECOND_ADMIN_UID).set({
      email: "segundo@club.pe",
      grantedByUid: SUPER_UID,
      createdAt: pastDate(10000),
    });
    await db.collection("users").doc(SECOND_ADMIN_UID).set({
      userId: SECOND_ADMIN_UID,
      email: "segundo@club.pe",
      nombres: "Segundo",
      apellidos: "Admin",
      role: "ADMIN",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("adminAccessCodes").doc("principal_super_admin").set({
      email: "eltails9000@gmail.com",
      codeHash: "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210",
      requireOnLogin: true,
      lockedBySuperAdmin: true,
      updatedByUid: SUPER_UID,
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("adminAccessCodes").doc("admin_second_doc").set({
      email: "segundo@club.pe",
      codeHash: "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
      requireOnLogin: true,
      lockedBySuperAdmin: true,
      updatedByUid: SUPER_UID,
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(TEACHER_UID).set({
      userId: TEACHER_UID,
      email: "coach@club.pe",
      nombres: "Carlos",
      apellidos: "Diaz",
      role: "TEACHER",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(SUSPENDED_TEACHER_UID).set({
      userId: SUSPENDED_TEACHER_UID,
      email: "excoach@club.pe",
      nombres: "Ex",
      apellidos: "Coach",
      role: "TEACHER",
      status: "SUSPENDED",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "alumnoa@club.pe",
      nombres: "Luis",
      apellidos: "Perez",
      role: "STUDENT",
      status: "ACTIVE",
      groupId: "grp_1",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(STUDENT_B_UID).set({
      userId: STUDENT_B_UID,
      email: "alumnob@club.pe",
      nombres: "Ana",
      apellidos: "Lopez",
      role: "STUDENT",
      status: "ACTIVE",
      groupId: "grp_2",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(GUEST_UID).set({
      userId: GUEST_UID,
      email: "guest@club.pe",
      nombres: "Invitado",
      apellidos: "Uno",
      role: "GUEST",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("students").doc("stu_a").set({
      userId: STUDENT_A_UID,
      nombres: "Luis",
      apellidos: "Perez",
      groupId: "grp_1",
      coachUid: SUSPENDED_TEACHER_UID,
      guardianSummary: "Tutor Privado 999888777",
      status: "ACTIVE",
      createdAt: pastDate(9000),
      updatedAt: pastDate(9000),
    });
    await db.collection("teachers").doc("tch_1").set({
      userId: TEACHER_UID,
      nombres: "Carlos",
      apellidos: "Diaz",
      specialty: "Formación",
      status: "ACTIVE",
      createdAt: pastDate(9000),
      updatedAt: pastDate(9000),
    });
    await db.collection("groups").doc("grp_1").set({
      name: "Infantiles A",
      disciplineId: "disc_1",
      categoryId: "cat_1",
      coachUid: TEACHER_UID,
      facilityId: "fac_1",
      capacity: 20,
      studentUids: [STUDENT_A_UID],
      status: "ACTIVE",
      createdAt: pastDate(9000),
      updatedAt: pastDate(9000),
    });
  });

  const normalAdminDb = testEnv
    .authenticatedContext(SECOND_ADMIN_UID, {
      email: "segundo@club.pe",
      email_verified: true,
    })
    .firestore();
  // Normal admin cannot read principal_super_admin or list all codes, but can read own scoped query
  await assertFails(normalAdminDb.collection("adminAccessCodes").doc("principal_super_admin").get());
  await assertFails(normalAdminDb.collection("adminAccessCodes").get());
  await assertSucceeds(
    normalAdminDb.collection("adminAccessCodes").where("email", "==", "segundo@club.pe").get()
  );

  // Suspended teacher CANNOT read student PII even if coachUid matches
  const suspendedTeacherDb = testEnv
    .authenticatedContext(SUSPENDED_TEACHER_UID, { email: "excoach@club.pe", email_verified: true })
    .firestore();
  await assertFails(
    suspendedTeacherDb.collection("students").where("coachUid", "==", SUSPENDED_TEACHER_UID).get()
  );

  // GUEST cannot read teachers list or TEACHERS announcements
  const guestDb = testEnv
    .authenticatedContext(GUEST_UID, { email: "guest@club.pe", email_verified: true })
    .firestore();
  await assertFails(guestDb.collection("teachers").where("status", "==", "ACTIVE").get());
  await assertFails(
    guestDb.collection("announcements")
      .where("active", "==", true)
      .where("targetAudience", "==", "TEACHERS")
      .get()
  );

  // Active Teacher publishes atomic GROUP notice + v1 + delivery for grp_1 student + auditLog
  const teacherDb = testEnv
    .authenticatedContext(TEACHER_UID, { email: "coach@club.pe", email_verified: true })
    .firestore();
  const batch = teacherDb.batch();
  batch.set(teacherDb.collection("announcements").doc("ann_grp_1"), {
    title: "Cambio de balón",
    body: "Traer balón N° 6 hoy.",
    priority: "INFO",
    requiresAck: false,
    targetAudience: "GROUP",
    targetGroupId: "grp_1",
    targetUids: [TEACHER_UID, STUDENT_A_UID],
    version: 1,
    active: true,
    createdByUid: TEACHER_UID,
    createdAt: pastDate(200),
    updatedAt: pastDate(200),
  });
  batch.set(teacherDb.collection("announcements").doc("ann_grp_1").collection("versions").doc("v1"), {
    announcementId: "ann_grp_1",
    version: 1,
    title: "Cambio de balón",
    body: "Traer balón N° 6 hoy.",
    editReason: "Publicación inicial",
    editedByUid: TEACHER_UID,
    createdAt: pastDate(200),
  });
  batch.set(teacherDb.collection("notificationDeliveries").doc(`ann_grp_1_v1_${STUDENT_A_UID}`), {
    announcementId: "ann_grp_1",
    announcementTitle: "Cambio de balón",
    version: 1,
    userId: STUDENT_A_UID,
    userName: "Luis Perez",
    userRole: "STUDENT",
    groupId: "grp_1",
    requiresAck: false,
    status: "DELIVERED",
    createdAt: pastDate(200),
    updatedAt: pastDate(200),
  });
  batch.set(teacherDb.collection("auditLogs").doc("log_teacher_ann"), {
    actorUid: TEACHER_UID,
    actorEmail: "coach@club.pe",
    action: "PUBLISH_ANNOUNCEMENT",
    entityType: "announcements",
    entityId: "ann_grp_1",
    outcome: "SUCCESS",
    createdAt: pastDate(200),
  });
  await assertSucceeds(batch.commit());

  // Authorized Student A receives GROUP notice and delivery; Student B's filtered query does NOT fail
  const studentADb = testEnv
    .authenticatedContext(STUDENT_A_UID, { email: "alumnoa@club.pe", email_verified: true })
    .firestore();
  const studentBDb = testEnv
    .authenticatedContext(STUDENT_B_UID, { email: "alumnob@club.pe", email_verified: true })
    .firestore();

  const aRes = await assertSucceeds(
    studentADb.collection("announcements")
      .where("active", "==", true)
      .where("targetUids", "array-contains", STUDENT_A_UID)
      .get()
  );
  if (aRes.size !== 1) {
    throw new Error(`Expected 1 GROUP announcement for Student A, got ${aRes.size}`);
  }
  await assertSucceeds(
    studentADb.collection("notificationDeliveries").where("userId", "==", STUDENT_A_UID).get()
  );
  const bRes = await assertSucceeds(
    studentBDb.collection("announcements")
      .where("active", "==", true)
      .where("targetUids", "array-contains", STUDENT_B_UID)
      .get()
  );
  if (bRes.size !== 0) {
    throw new Error(`Expected 0 GROUP announcements for Student B, got ${bRes.size}`);
  }
});

test("Phase 2: appSettings/main partial updates preserve existing settings and remain admin-only", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("appSettings").doc("main").set({
      timezone: "America/Lima",
      academyName: "Sports Athletic Lambayeque",
      primaryPhone: "934349867",
      pushConfigured: false,
      emailConfigured: false,
      maintenanceEnabled: true,
      maintenanceMessage: "Mantenimiento inicial",
      maintenanceEstimatedReturn: "Mañana 9:00 a. m.",
      maintenanceUpdatedByUid: ADMIN_UID,
      maintenanceUpdatedByName: "Admin Principal",
      maintenanceUpdatedAt: pastDate(5000),
      whatsappNumber: "+51 934 349 867",
      whatsappInitialMessage: "Hola Sports Athletic",
      officialContactInfo: "Coliseo Juan Fanning García",
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(5000),
    });
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "alumno@club.pe",
      nombres: "Luis",
      apellidos: "Perez",
      role: "STUDENT",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
  });

  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();
  const studentDb = testEnv
    .authenticatedContext(STUDENT_A_UID, { email: "alumno@club.pe", email_verified: true })
    .firestore();

  await assertFails(
    studentDb.collection("appSettings").doc("main").update({
      maintenanceEnabled: false,
      updatedByUid: STUDENT_A_UID,
      updatedAt: pastDate(100),
    })
  );

  // Admin updates message without touching maintenanceEnabled or whatsappInitialMessage
  await assertSucceeds(
    adminDb.collection("appSettings").doc("main").update({
      maintenanceMessage: "Mantenimiento extendido 30 min",
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(100),
    })
  );

  const afterSnap = await assertSucceeds(adminDb.collection("appSettings").doc("main").get());
  const data = afterSnap.data();
  if (data.maintenanceEnabled !== true || data.whatsappNumber !== "+51 934 349 867") {
    throw new Error("Expected maintenanceEnabled and whatsappNumber to be preserved on partial update");
  }
});

test("Phase 2: Admin writes entities with atomic auditLogs; non-admins cannot forge admin auditLogs", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(TEACHER_UID).set({
      userId: TEACHER_UID,
      email: "prof@club.pe",
      nombres: "Carlos",
      apellidos: "Diaz",
      role: "TEACHER",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
  });

  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();
  const batch = adminDb.batch();
  batch.set(adminDb.collection("disciplines").doc("disc_p2"), {
    name: "Básquetbol",
    description: "Formativo",
    status: "ACTIVE",
    createdAt: pastDate(500),
    updatedAt: pastDate(500),
  });
  batch.set(adminDb.collection("auditLogs").doc("log_disc_p2"), {
    actorUid: ADMIN_UID,
    actorEmail: ADMIN_EMAIL,
    action: "CREATE_DISCIPLINE",
    entityType: "disciplines",
    entityId: "disc_p2",
    newSummary: "Básquetbol",
    outcome: "SUCCESS",
    createdAt: pastDate(500),
  });
  batch.set(adminDb.collection("websiteContent").doc("main"), {
    headline: "Sports Athletic Lambayeque",
    motto: "Formamos personas",
    aboutText: "Academia",
    contactPhone: "934 349 867",
    instagramHandle: "@sports.athleticlambayeque",
    venueName: "Coliseo Fanning",
    published: true,
    updatedByUid: ADMIN_UID,
    updatedAt: pastDate(500),
  });
  batch.set(adminDb.collection("auditLogs").doc("log_cms_p2"), {
    actorUid: ADMIN_UID,
    actorEmail: ADMIN_EMAIL,
    action: "UPDATE_WEBSITE_CONTENT",
    entityType: "websiteContent",
    entityId: "main",
    newSummary: "CMS actualizado",
    outcome: "SUCCESS",
    createdAt: pastDate(500),
  });
  await assertSucceeds(batch.commit());

  const teacherDb = testEnv
    .authenticatedContext(TEACHER_UID, { email: "prof@club.pe", email_verified: true })
    .firestore();
  await assertFails(
    teacherDb.collection("auditLogs").doc("log_forged_cms").set({
      actorUid: TEACHER_UID,
      actorEmail: "prof@club.pe",
      action: "UPDATE_WEBSITE_CONTENT",
      entityType: "websiteContent",
      entityId: "main",
      outcome: "SUCCESS",
      createdAt: pastDate(100),
    })
  );
});

test("Phase 2: Legacy bootstrapped admin cannot self-elevate to SUPER_ADMIN or overwrite locked principal code", async () => {
  const SUPER_UID = "super_uid_p2";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("superAdmins").doc(SUPER_UID).set({
      email: "eltails9000@gmail.com",
      grantedByUid: SUPER_UID,
      createdAt: pastDate(10000),
    });
    await db.collection("users").doc(SUPER_UID).set({
      userId: SUPER_UID,
      email: "eltails9000@gmail.com",
      nombres: "Administrador",
      apellidos: "principal",
      role: "SUPER_ADMIN",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("adminAccessCodes").doc("principal_super_admin").set({
      email: "eltails9000@gmail.com",
      codeHash: "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210",
      requireOnLogin: true,
      lockedBySuperAdmin: true,
      updatedByUid: SUPER_UID,
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
  });

  const legacyDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();

  // Cannot create superAdmins doc
  await assertFails(
    legacyDb.collection("superAdmins").doc(ADMIN_UID).set({
      email: ADMIN_EMAIL,
      grantedByUid: ADMIN_UID,
      createdAt: pastDate(100),
    })
  );
  // Cannot self-assign SUPER_ADMIN in users/{uid}
  await assertFails(
    legacyDb.collection("users").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      email: ADMIN_EMAIL,
      nombres: "Legacy",
      apellidos: "Admin",
      role: "SUPER_ADMIN",
      status: "ACTIVE",
      createdAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );
  // Can create normal ADMIN account for self + atomic auditLog
  const batch = legacyDb.batch();
  batch.set(legacyDb.collection("users").doc(ADMIN_UID), {
    userId: ADMIN_UID,
    email: ADMIN_EMAIL,
    nombres: "Legacy",
    apellidos: "Admin",
    role: "ADMIN",
    status: "ACTIVE",
    createdAt: pastDate(100),
    updatedAt: pastDate(100),
  });
  batch.set(legacyDb.collection("admins").doc(ADMIN_UID), {
    email: ADMIN_EMAIL,
    grantedByUid: ADMIN_UID,
    createdAt: pastDate(100),
  });
  batch.set(legacyDb.collection("auditLogs").doc("log_legacy_init"), {
    actorUid: ADMIN_UID,
    actorEmail: ADMIN_EMAIL,
    action: "ACTIVATE_LEGACY_BOOTSTRAPPED_ADMIN",
    entityType: "admins",
    entityId: ADMIN_UID,
    outcome: "SUCCESS",
    createdAt: pastDate(100),
  });
  await assertSucceeds(batch.commit());

  // Once ADMIN, still cannot update own role to SUPER_ADMIN or tamper with eltails9000@gmail.com
  await assertFails(
    legacyDb.collection("users").doc(ADMIN_UID).update({
      role: "SUPER_ADMIN",
      updatedAt: pastDate(50),
    })
  );
  await assertFails(
    legacyDb.collection("users").doc(SUPER_UID).update({
      status: "SUSPENDED",
      updatedAt: pastDate(50),
    })
  );
  await assertFails(
    legacyDb.collection("adminAccessCodes").doc("principal_super_admin").update({
      lockedBySuperAdmin: false,
      codeHash: "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(50),
    })
  );
});

test("Phase 3: Financial isolation — Teacher has ZERO access to studentFees & izipayTransactions; Student cannot self-mark PAGADO or access other student fees", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(TEACHER_UID).set({
      userId: TEACHER_UID,
      email: "prof@club.pe",
      nombres: "Carlos",
      apellidos: "Diaz",
      role: "TEACHER",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "a@club.pe",
      nombres: "Luis",
      apellidos: "Perez",
      role: "STUDENT",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(STUDENT_B_UID).set({
      userId: STUDENT_B_UID,
      email: "b@club.pe",
      nombres: "Ana",
      apellidos: "Lopez",
      role: "STUDENT",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("studentFees").doc("fee_2026_12_a").set({
      studentUid: STUDENT_A_UID,
      studentName: "Luis Perez",
      groupId: "grp_1",
      groupName: "Infantiles A",
      month: 12,
      year: 2026,
      originalAmountPen: 70.0,
      discountAmountPen: 0.0,
      isScholarshipExempt: false,
      finalAmountPen: 70.0,
      dueDate: "2026-12-10",
      status: "PENDIENTE",
      paymentMethod: "NONE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("studentFees").doc("fee_2026_12_b").set({
      studentUid: STUDENT_B_UID,
      studentName: "Ana Lopez",
      groupId: "grp_1",
      groupName: "Infantiles A",
      month: 12,
      year: 2026,
      originalAmountPen: 70.0,
      discountAmountPen: 0.0,
      isScholarshipExempt: false,
      finalAmountPen: 70.0,
      dueDate: "2026-12-10",
      status: "PENDIENTE",
      paymentMethod: "NONE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("izipayTransactions").doc("tx_a").set({
      feeId: "fee_2026_12_a",
      studentUid: STUDENT_A_UID,
      studentName: "Luis Perez",
      orderId: "ORD-001",
      merchantId: "MID123",
      amountPen: 70.0,
      currency: "PEN",
      status: "INITIATED",
      krHashVerified: false,
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    });
  });

  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "prof@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "a@club.pe", email_verified: true }).firestore();

  // Teacher CANNOT read, list, create, or update studentFees or izipayTransactions
  await assertFails(teacherDb.collection("studentFees").get());
  await assertFails(teacherDb.collection("studentFees").doc("fee_2026_12_a").get());
  await assertFails(teacherDb.collection("izipayTransactions").get());
  await assertFails(teacherDb.collection("izipayTransactions").doc("tx_a").get());

  // Student A CANNOT read Student B's fee, CANNOT list unfiltered fees, CANNOT forge PAGADO or alter amounts
  await assertFails(studentADb.collection("studentFees").get());
  await assertFails(studentADb.collection("studentFees").doc("fee_2026_12_b").get());
  await assertSucceeds(studentADb.collection("studentFees").where("studentUid", "==", STUDENT_A_UID).get());
  await assertSucceeds(studentADb.collection("izipayTransactions").where("studentUid", "==", STUDENT_A_UID).get());

  await assertFails(
    studentADb.collection("studentFees").doc("fee_2026_12_a").update({
      status: "PAGADO",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    studentADb.collection("studentFees").doc("fee_2026_12_a").update({
      status: "EN_REVISION",
      finalAmountPen: 1.0,
      paymentMethod: "MANUAL_YAPE_PLIN",
      transactionRef: "OP999",
      receiptNote: "Intento de alterar monto",
      updatedAt: pastDate(500),
    })
  );

  // Student A CAN submit payment receipt -> EN_REVISION only without changing amounts
  await assertSucceeds(
    studentADb.collection("studentFees").doc("fee_2026_12_a").update({
      status: "EN_REVISION",
      paymentMethod: "MANUAL_YAPE_PLIN",
      transactionRef: "OP-123456",
      receiptNote: "Yape adjunto",
      updatedAt: pastDate(400),
    })
  );

  // ALL client writes to izipayTransactions MUST FAIL (even for Admin)
  await assertFails(
    adminDb.collection("izipayTransactions").doc("tx_forged").set({
      feeId: "fee_2026_12_a",
      studentUid: STUDENT_A_UID,
      studentName: "Luis Perez",
      orderId: "ORD-FORGED",
      amountPen: 70.0,
      currency: "PEN",
      status: "PAID",
      krHashVerified: true,
      createdAt: pastDate(200),
      updatedAt: pastDate(200),
    })
  );

  // Admin CAN approve EN_REVISION fee to PAGADO and update appSettings financial config
  await assertSucceeds(
    adminDb.collection("studentFees").doc("fee_2026_12_a").update({
      status: "PAGADO",
      paidAtLabel: "2026-12-16",
      confirmedByUid: ADMIN_UID,
      confirmedByName: "Admin Principal",
      rejectionReason: "",
      updatedAt: pastDate(100),
    })
  );
  await assertSucceeds(
    adminDb.collection("appSettings").doc("main").set({
      timezone: "America/Lima",
      academyName: "Sports Athletic Lambayeque",
      pushConfigured: false,
      emailConfigured: false,
      defaultMonthlyFeePen: 70.0,
      defaultFeeDueDay: 10,
      sportsTopsVisibleToStudents: true,
      sportsTopsVisibleToTeachers: true,
      izipayEnabled: false,
      izipayEnvironment: "PRODUCTION",
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(100),
    })
  );
});

test("Phase 3: Evaluations, training plans, incidents, student requests, notifications, and SPORTS TOPS enforce strict RBAC scoping", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(TEACHER_UID).set({
      userId: TEACHER_UID,
      email: "prof@club.pe",
      nombres: "Carlos",
      apellidos: "Diaz",
      role: "TEACHER",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "a@club.pe",
      nombres: "Luis",
      apellidos: "Perez",
      role: "STUDENT",
      status: "ACTIVE",
      groupId: "grp_1",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(STUDENT_B_UID).set({
      userId: STUDENT_B_UID,
      email: "b@club.pe",
      nombres: "Ana",
      apellidos: "Lopez",
      role: "STUDENT",
      status: "ACTIVE",
      groupId: "grp_2",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("groups").doc("grp_1").set({
      name: "Infantiles A",
      disciplineId: "disc_1",
      categoryId: "cat_1",
      coachUid: TEACHER_UID,
      facilityId: "fac_1",
      capacity: 20,
      studentUids: [STUDENT_A_UID],
      status: "ACTIVE",
      createdAt: pastDate(9000),
      updatedAt: pastDate(9000),
    });
  });

  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "prof@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "a@club.pe", email_verified: true }).firestore();
  const studentBDb = testEnv.authenticatedContext(STUDENT_B_UID, { email: "b@club.pe", email_verified: true }).firestore();

  // Teacher creates evaluation, training plan, and incident for own group
  await assertSucceeds(
    teacherDb.collection("sportEvaluations").doc("eval_1").set({
      studentUid: STUDENT_A_UID,
      studentName: "Luis Perez",
      groupId: "grp_1",
      groupName: "Infantiles A",
      coachUid: TEACHER_UID,
      periodLabel: "2026-12",
      evaluationDate: "2026-12-16",
      technicalScore: 17.0,
      tacticalScore: 16.0,
      physicalScore: 18.0,
      attitudeScore: 19.0,
      overallScore: 17.5,
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    teacherDb.collection("trainingPlans").doc("plan_1").set({
      groupId: "grp_1",
      groupName: "Infantiles A",
      coachUid: TEACHER_UID,
      planDate: "2026-12-17",
      title: "Fundamentos ofensivos",
      objective: "Mejorar pase y desmarque",
      activitiesSummary: "Circuito 3x3",
      durationMinutes: 90,
      status: "ACTIVE",
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    teacherDb.collection("sportIncidents").doc("inc_1").set({
      groupId: "grp_1",
      coachUid: TEACHER_UID,
      incidentDate: "2026-12-16",
      title: "Esguince leve",
      description: "Aplicación de hielo preventivo",
      severity: "LOW",
      status: "OPEN",
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Student A reads own evaluation & active plan; Student B CANNOT read Student A's evaluation or incidents
  await assertSucceeds(studentADb.collection("sportEvaluations").doc("eval_1").get());
  await assertFails(studentBDb.collection("sportEvaluations").doc("eval_1").get());
  await assertFails(studentADb.collection("sportIncidents").doc("inc_1").get());

  // Student A creates PENDING request; cannot self-approve; Admin approves
  await assertSucceeds(
    studentADb.collection("studentRequests").doc("sreq_1").set({
      studentUid: STUDENT_A_UID,
      studentName: "Luis Perez",
      groupId: "grp_1",
      requestType: "ABSENCE_JUSTIFICATION",
      subject: "Cita médica",
      details: "Control odontológico programado",
      relatedDate: "2026-12-18",
      status: "PENDING",
      createdAt: pastDate(400),
      updatedAt: pastDate(400),
    })
  );
  await assertFails(
    studentADb.collection("studentRequests").doc("sreq_1").update({
      status: "APPROVED",
      updatedAt: pastDate(200),
    })
  );
  await assertSucceeds(
    adminDb.collection("studentRequests").doc("sreq_1").update({
      status: "APPROVED",
      resolutionNotes: "Justificación aceptada",
      reviewedByUid: ADMIN_UID,
      reviewedByName: "Admin",
      updatedAt: pastDate(100),
    })
  );

  // SPORTS TOPS: only Admin writes; Student cannot see hidden entries
  await assertFails(
    teacherDb.collection("sportsTopsEntries").doc("top_forged").set({
      studentUid: STUDENT_A_UID,
      displayName: "Luis Perez",
      groupId: "grp_1",
      periodLabel: "2026-12",
      attendanceRate: 100.0,
      constancyStreak: 5,
      punctualityRate: 100.0,
      participationScore: 95.0,
      progressScore: 18.0,
      recognitionsCount: 1,
      visibleToStudents: true,
      visibleToTeachers: true,
      updatedByUid: TEACHER_UID,
      updatedAt: pastDate(100),
    })
  );
  await assertSucceeds(
    adminDb.collection("sportsTopsEntries").doc("top_hidden").set({
      studentUid: STUDENT_A_UID,
      displayName: "Luis Perez",
      groupId: "grp_1",
      periodLabel: "2026-12",
      attendanceRate: 95.0,
      constancyStreak: 4,
      punctualityRate: 100.0,
      participationScore: 90.0,
      progressScore: 17.5,
      recognitionsCount: 1,
      visibleToStudents: false,
      visibleToTeachers: true,
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(100),
    })
  );
  await assertFails(studentADb.collection("sportsTopsEntries").doc("top_hidden").get());
  await assertSucceeds(teacherDb.collection("sportsTopsEntries").doc("top_hidden").get());
});

test("Phase 4: izipayServerSecrets forbids ALL client access; izipayConfigStatus permits ONLY Admin reads and blocks ALL client writes", async () => {
  const SUPER_UID = "super_izipay_uid";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("superAdmins").doc(SUPER_UID).set({
      email: "eltails9000@gmail.com",
      grantedByUid: SUPER_UID,
      createdAt: pastDate(10000),
    });
    await db.collection("users").doc(TEACHER_UID).set({
      userId: TEACHER_UID,
      email: "prof@club.pe",
      nombres: "Carlos",
      apellidos: "Diaz",
      role: "TEACHER",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "a@club.pe",
      nombres: "Luis",
      apellidos: "Perez",
      role: "STUDENT",
      status: "ACTIVE",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("izipayServerSecrets").doc("main").set({
      shopId: "89289758",
      testPasswordEnc: "iv:tag:cipher",
      prodPasswordEnc: "iv:tag:cipher2",
      encryptionAlgorithm: "AES-256-GCM",
      updatedByUid: SUPER_UID,
      updatedAt: pastDate(1000),
    });
    await db.collection("izipayConfigStatus").doc("main").set({
      shopId: "89289758",
      activeEnvironment: "PRODUCTION",
      enabled: true,
      testStatus: "CONFIGURADO",
      prodStatus: "CONFIGURADO",
      overallStatus: "CONFIGURADO",
      updatedByUid: SUPER_UID,
      updatedAt: pastDate(1000),
    });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const superDb = testEnv.authenticatedContext(SUPER_UID, { email: "eltails9000@gmail.com", email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "prof@club.pe", email_verified: true }).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "a@club.pe", email_verified: true }).firestore();

  // izipayServerSecrets MUST reject ALL reads and writes, even for SUPER_ADMIN and ADMIN
  await assertFails(unauthDb.collection("izipayServerSecrets").doc("main").get());
  await assertFails(studentDb.collection("izipayServerSecrets").doc("main").get());
  await assertFails(teacherDb.collection("izipayServerSecrets").doc("main").get());
  await assertFails(adminDb.collection("izipayServerSecrets").doc("main").get());
  await assertFails(superDb.collection("izipayServerSecrets").doc("main").get());
  await assertFails(superDb.collection("izipayServerSecrets").get());
  await assertFails(
    superDb.collection("izipayServerSecrets").doc("main").set({
      shopId: "89289758",
      prodPasswordEnc: "tampered",
      updatedAt: pastDate(100),
    })
  );

  // izipayConfigStatus MUST block unauthenticated, student, and teacher reads
  await assertFails(unauthDb.collection("izipayConfigStatus").doc("main").get());
  await assertFails(studentDb.collection("izipayConfigStatus").doc("main").get());
  await assertFails(teacherDb.collection("izipayConfigStatus").doc("main").get());

  // ADMIN and SUPER_ADMIN CAN read sanitized izipayConfigStatus/main, CANNOT write directly from client
  await assertSucceeds(adminDb.collection("izipayConfigStatus").doc("main").get());
  await assertSucceeds(superDb.collection("izipayConfigStatus").doc("main").get());
  await assertFails(
    superDb.collection("izipayConfigStatus").doc("main").update({
      overallStatus: "CONFIGURADO",
      updatedAt: pastDate(100),
    })
  );
  await assertFails(
    adminDb.collection("izipayConfigStatus").doc("new_doc").set({
      shopId: "89289758",
      activeEnvironment: "TEST",
      enabled: false,
      overallStatus: "PENDIENTE",
    })
  );

  // appSettings/main accepts both TEST and PRODUCTION environment labels from Admin
  await assertSucceeds(
    adminDb.collection("appSettings").doc("main").set({
      timezone: "America/Lima",
      academyName: "Sports Athletic Lambayeque",
      pushConfigured: false,
      emailConfigured: false,
      izipayEnabled: false,
      izipayEnvironment: "TEST",
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(100),
    })
  );
});

test("Part B: fcmTokens owner isolation, read-only notificationDispatchLogs, CATEGORY/DISCIPLINE/SCHEDULED announcements, and reminder settings", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(TEACHER_UID).set({
      userId: TEACHER_UID,
      email: "prof@club.pe",
      nombres: "Carlos",
      apellidos: "Diaz",
      role: "TEACHER",
      status: "ACTIVE",
      disciplineId: "disc_basket",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "a@club.pe",
      nombres: "Luis",
      apellidos: "Perez",
      role: "STUDENT",
      status: "ACTIVE",
      categoryId: "cat_u14",
      disciplineId: "disc_basket",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("users").doc(STUDENT_B_UID).set({
      userId: STUDENT_B_UID,
      email: "b@club.pe",
      nombres: "Sofia",
      apellidos: "Quispe",
      role: "STUDENT",
      status: "ACTIVE",
      categoryId: "cat_u17",
      disciplineId: "disc_voley",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("notificationDispatchLogs").doc("dispatch_1").set({
      recipientUid: STUDENT_A_UID,
      category: "REMINDER",
      dedupeKey: "fee_due_1",
      status: "SENT",
      createdAt: pastDate(1000),
    });
    await db.collection("studentFees").doc("fee_a_1").set({
      studentUid: STUDENT_A_UID,
      studentName: "Luis Perez",
      groupId: "grp_1",
      month: 12,
      year: 2026,
      originalAmountPen: 70.0,
      discountAmountPen: 0.0,
      isScholarshipExempt: false,
      finalAmountPen: 70.0,
      dueDate: "2026-12-20",
      status: "PENDIENTE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
  });

  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "prof@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "a@club.pe", email_verified: true }).firestore();
  const studentBDb = testEnv.authenticatedContext(STUDENT_B_UID, { email: "b@club.pe", email_verified: true }).firestore();

  // 1. users/{uid}/fcmTokens/{tokenId}: owner can write/read/delete; cross-user and spoofed activeUid denied
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).collection("fcmTokens").doc("tokhash1234").set({
      userId: STUDENT_A_UID,
      token: "fcm_token_valid_sample_123456",
      platform: "ANDROID",
      activeUid: STUDENT_A_UID,
      updatedAt: pastDate(100),
    })
  );
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).collection("fcmTokens").doc("tokhash1234").get()
  );
  await assertFails(
    studentBDb.collection("users").doc(STUDENT_A_UID).collection("fcmTokens").doc("tokhash1234").get()
  );
  await assertFails(
    studentBDb.collection("users").doc(STUDENT_B_UID).collection("fcmTokens").doc("tokhash9999").set({
      userId: STUDENT_B_UID,
      token: "fcm_token_valid_sample_999999",
      platform: "ANDROID",
      activeUid: STUDENT_A_UID, // spoofed activeUid must fail
      updatedAt: pastDate(100),
    })
  );
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).collection("fcmTokens").doc("tokhash1234").delete()
  );

  // 2. notificationDispatchLogs: Admin read-only, Teacher/Student denied, ALL client writes denied
  await assertSucceeds(adminDb.collection("notificationDispatchLogs").doc("dispatch_1").get());
  await assertSucceeds(adminDb.collection("notificationDispatchLogs").get());
  await assertFails(teacherDb.collection("notificationDispatchLogs").doc("dispatch_1").get());
  await assertFails(studentADb.collection("notificationDispatchLogs").doc("dispatch_1").get());
  await assertFails(
    adminDb.collection("notificationDispatchLogs").doc("dispatch_forged").set({
      recipientUid: STUDENT_A_UID,
      status: "SENT",
      createdAt: pastDate(100),
    })
  );

  // 3. Targeted & Scheduled Announcements
  await assertSucceeds(
    adminDb.collection("announcements").doc("ann_cat_u14").set({
      title: "Entrenamiento Sub-14",
      body: "Traer camiseta oficial.",
      priority: "IMPORTANT",
      requiresAck: false,
      targetAudience: "CATEGORY",
      targetCategoryId: "cat_u14",
      sendPushNotification: true,
      publishStatus: "PUBLISHED",
      version: 1,
      active: true,
      createdByUid: ADMIN_UID,
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    adminDb.collection("announcements").doc("ann_sched_1").set({
      title: "Aviso Programado",
      body: "Se publicará mañana.",
      priority: "INFO",
      requiresAck: false,
      targetAudience: "ALL",
      sendPushNotification: true,
      publishStatus: "SCHEDULED",
      scheduledAtIso: "2026-12-25T09:00",
      version: 1,
      active: true,
      createdByUid: ADMIN_UID,
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  await assertSucceeds(studentADb.collection("announcements").doc("ann_cat_u14").get());
  await assertFails(studentBDb.collection("announcements").doc("ann_cat_u14").get());
  await assertSucceeds(adminDb.collection("announcements").doc("ann_sched_1").get());
  await assertFails(studentADb.collection("announcements").doc("ann_sched_1").get());
  await assertFails(teacherDb.collection("announcements").doc("ann_sched_1").get());

  // 4. Reminder settings Admin-only & Teacher still blocked from finance
  await assertSucceeds(
    adminDb.collection("appSettings").doc("main").set({
      timezone: "America/Lima",
      academyName: "Sports Athletic Lambayeque",
      pushConfigured: true,
      emailConfigured: false,
      feeRemindersEnabled: true,
      reminderDaysBeforeDue: 3,
      overdueRemindersEnabled: true,
      announcementPushDefaultEnabled: true,
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(100),
    })
  );
  await assertFails(
    teacherDb.collection("appSettings").doc("main").set({
      timezone: "America/Lima",
      academyName: "Sports Athletic Lambayeque",
      pushConfigured: true,
      emailConfigured: false,
      feeRemindersEnabled: false,
      updatedByUid: TEACHER_UID,
      updatedAt: pastDate(50),
    })
  );
  await assertFails(teacherDb.collection("studentFees").doc("fee_a_1").get());
});

test("Concurrent claim race condition: two clients attempting to claim the same pending invite simultaneously (10 iterations)", async () => {
  for (let i = 1; i <= 10; i++) {
    const inviteId = `inv_concurrent_test_${i}`;
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await db.collection("invites").doc(inviteId).set({
        email: "shared@gmail.com",
        nombres: "Shared",
        apellidos: "User",
        role: "STUDENT",
        codeHash: "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
        status: "PENDING",
        createdByUid: ADMIN_UID,
        expiresAt: new Date(Date.now() + 86400000),
        createdAt: pastDate(1000),
        updatedAt: pastDate(1000),
      });
    });

    const client1 = testEnv.authenticatedContext("client_1_uid", { email: "shared@gmail.com", email_verified: true }).firestore();
    const client2 = testEnv.authenticatedContext("client_2_uid", { email: "shared@gmail.com", email_verified: true }).firestore();

    const results = await Promise.allSettled([
      client1.collection("invites").doc(inviteId).update({
        status: "CLAIMED",
        claimedByUid: "client_1_uid",
        updatedAt: pastDate(100),
      }),
      client2.collection("invites").doc(inviteId).update({
        status: "CLAIMED",
        claimedByUid: "client_2_uid",
        updatedAt: pastDate(100),
      })
    ]);

    const successes = results.filter(r => r.status === "fulfilled").length;
    const failures = results.filter(r => r.status === "rejected").length;

    let finalSnap;
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      finalSnap = await db.collection("invites").doc(inviteId).get();
    });

    assert.strictEqual(successes, 1);
    assert.strictEqual(failures, 1);
    assert.strictEqual(finalSnap.data().status, "CLAIMED");
    assert.ok(
      finalSnap.data().claimedByUid === "client_1_uid" || finalSnap.data().claimedByUid === "client_2_uid",
      "claimedByUid must match either client_1_uid or client_2_uid"
    );
  }
});

// ============================================================================
// LIVE SPORTS — Security, Group Isolation, Guest Denial & TOP Approval Tests
// ============================================================================

async function seedLiveSportsFixture() {
  const TEACHER_B_UID = "teacher_uid_2";
  const GUEST_UID = "guest_uid_1";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(TEACHER_UID).set({
      userId: TEACHER_UID,
      email: "profe.a@club.pe",
      nombres: "Profe",
      apellidos: "Alpha",
      role: "TEACHER",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("users").doc(TEACHER_B_UID).set({
      userId: TEACHER_B_UID,
      email: "profe.b@club.pe",
      nombres: "Profe",
      apellidos: "Beta",
      role: "TEACHER",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "stu.a@club.pe",
      nombres: "Mateo",
      apellidos: "Rojas",
      role: "STUDENT",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("users").doc(STUDENT_B_UID).set({
      userId: STUDENT_B_UID,
      email: "stu.b@club.pe",
      nombres: "Sofía",
      apellidos: "Paredes",
      role: "STUDENT",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("users").doc(GUEST_UID).set({
      userId: GUEST_UID,
      email: "invitado@club.pe",
      nombres: "Visitante",
      apellidos: "Uno",
      role: "GUEST",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("groups").doc("grp_a").set({
      name: "Básquet Sub-14",
      disciplineId: "disc_basket",
      categoryId: "cat_u14",
      coachUid: TEACHER_UID,
      coachName: "Profe Alpha",
      facilityId: "fac_1",
      facilityName: "Coliseo",
      capacity: 20,
      studentUids: [STUDENT_A_UID],
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("groups").doc("grp_b").set({
      name: "Vóley Sub-16",
      disciplineId: "disc_volley",
      categoryId: "cat_u16",
      coachUid: TEACHER_B_UID,
      coachName: "Profe Beta",
      facilityId: "fac_1",
      facilityName: "Coliseo",
      capacity: 20,
      studentUids: [STUDENT_B_UID],
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
  });
  return { TEACHER_B_UID, GUEST_UID };
}

function buildLiveSessionPayload(overrides = {}) {
  return {
    title: "Partido Sub-14",
    activityType: "MATCH",
    trackingMode: "STATISTICAL_ONLY",
    status: "DRAFT",
    disciplineId: "disc_basket",
    disciplineName: "Básquetbol",
    groupId: "grp_a",
    groupName: "Básquet Sub-14",
    coachUid: TEACHER_UID,
    coachName: "Profe Alpha",
    sessionDate: "2026-12-17",
    participants: [
      { studentUid: STUDENT_A_UID, studentId: "st_a", displayName: "Mateo Rojas", jerseyNumber: "10" },
    ],
    participantUids: [STUDENT_A_UID],
    elapsedSeconds: 0,
    totalEvents: 0,
    publicVisibility: false,
    aiSummary: "",
    aiTrends: [],
    aiModelUsed: "",
    createdAt: pastDate(200),
    updatedAt: pastDate(200),
    ...overrides,
  };
}

function buildLiveEventPayload(overrides = {}) {
  return {
    sessionId: "live_a_1",
    groupId: "grp_a",
    disciplineId: "disc_basket",
    coachUid: TEACHER_UID,
    studentUid: STUDENT_A_UID,
    studentId: "st_a",
    participantName: "Mateo Rojas",
    jerseyNumber: "10",
    metricKey: "points_2",
    metricLabel: "Puntos (+2)",
    valueDelta: 2,
    note: "Bandeja",
    corrected: false,
    correctionReason: "",
    correctedByUid: "",
    voided: false,
    recordedByUid: TEACHER_UID,
    recordedAt: pastDate(150),
    updatedAt: pastDate(150),
    ...overrides,
  };
}

function buildRankingPayload(overrides = {}) {
  return {
    sessionId: "live_a_1",
    sessionTitle: "Partido Sub-14",
    periodType: "EVENT",
    periodKey: "2026-12-17",
    disciplineId: "disc_basket",
    disciplineName: "Básquetbol",
    groupId: "grp_a",
    groupName: "Básquet Sub-14",
    coachUid: TEACHER_UID,
    participantUids: [STUDENT_A_UID],
    status: "PENDING_APPROVAL",
    publicVisibility: false,
    generatedByAi: true,
    aiModelUsed: "gemini-4-hydrogen",
    overallSummary: "Buen ritmo colectivo.",
    trends: ["Efectividad constante"],
    improvements: ["Rebote defensivo"],
    entries: [
      {
        position: 1,
        studentUid: STUDENT_A_UID,
        studentId: "st_a",
        participantName: "Mateo Rojas",
        jerseyNumber: "10",
        score: 4.5,
        indicators: { points_total: 2 },
        effectivenessPct: 100,
        participationCount: 1,
        performanceSummary: "Sólida participación.",
        positionExplanation: "2 puntos convertidos.",
      },
    ],
    approvedByUid: "",
    approvedByName: "",
    rejectionReason: "",
    createdAt: pastDate(100),
    updatedAt: pastDate(100),
    ...overrides,
  };
}

test("LIVE SPORTS: authorized teacher manages own session lifecycle, logs/corrects events, and writes audit logs", async () => {
  await seedLiveSportsFixture();
  const teacherADb = testEnv.authenticatedContext(TEACHER_UID, { email: "profe.a@club.pe", email_verified: true }).firestore();

  // Create draft
  await assertSucceeds(teacherADb.collection("liveSportsSessions").doc("live_a_1").set(buildLiveSessionPayload()));
  // Public visibility or non-statistical tracking rejected
  await assertFails(teacherADb.collection("liveSportsSessions").doc("live_pub").set(buildLiveSessionPayload({ publicVisibility: true })));
  await assertFails(teacherADb.collection("liveSportsSessions").doc("live_vid").set(buildLiveSessionPayload({ trackingMode: "VIDEO" })));

  // Start LIVE
  await assertSucceeds(
    teacherADb.collection("liveSportsSessions").doc("live_a_1").update({
      status: "LIVE",
      elapsedSeconds: 5,
      startedAt: pastDate(120),
      updatedAt: pastDate(120),
    })
  );

  // Scoped list query succeeds
  await assertSucceeds(teacherADb.collection("liveSportsSessions").where("coachUid", "==", TEACHER_UID).get());
  // Unfiltered list query denied
  await assertFails(teacherADb.collection("liveSportsSessions").get());

  // Record event
  await assertSucceeds(teacherADb.collection("liveSportsEvents").doc("lev_1").set(buildLiveEventPayload()));
  // Non-participant event rejected
  await assertFails(teacherADb.collection("liveSportsEvents").doc("lev_bad").set(buildLiveEventPayload({ studentUid: STUDENT_B_UID })));

  // Correct event requires reason >= 3 chars
  await assertFails(
    teacherADb.collection("liveSportsEvents").doc("lev_1").update({
      valueDelta: 3,
      corrected: true,
      correctedByUid: TEACHER_UID,
      correctionReason: "no",
      correctedAt: pastDate(80),
      updatedAt: pastDate(80),
    })
  );
  await assertSucceeds(
    teacherADb.collection("liveSportsEvents").doc("lev_1").update({
      valueDelta: 3,
      note: "Fue triple",
      voided: false,
      corrected: true,
      correctedByUid: TEACHER_UID,
      correctionReason: "Revisado con planilla",
      correctedAt: pastDate(80),
      updatedAt: pastDate(80),
    })
  );

  // Finish session -> new event rejected afterwards
  await assertSucceeds(
    teacherADb.collection("liveSportsSessions").doc("live_a_1").update({
      status: "FINISHED",
      elapsedSeconds: 600,
      finishedAt: pastDate(50),
      updatedAt: pastDate(50),
    })
  );
  await assertFails(teacherADb.collection("liveSportsEvents").doc("lev_after").set(buildLiveEventPayload()));

  // Audit log allowed for teacher LIVE SPORTS actions; immutable against delete
  await assertSucceeds(
    teacherADb.collection("auditLogs").doc("log_live_1").set({
      actorUid: TEACHER_UID,
      actorEmail: "profe.a@club.pe",
      action: "CREATE_LIVE_SESSION",
      entityType: "liveSportsSessions",
      entityId: "live_a_1",
      previousSummary: "",
      newSummary: "Creada",
      outcome: "SUCCESS",
      createdAt: pastDate(40),
    })
  );
  await assertFails(teacherADb.collection("auditLogs").doc("log_live_1").delete());
});

test("LIVE SPORTS: unauthorized teacher is isolated from another teacher's group, sessions, events, and rankings", async () => {
  const { TEACHER_B_UID } = await seedLiveSportsFixture();
  const teacherADb = testEnv.authenticatedContext(TEACHER_UID, { email: "profe.a@club.pe", email_verified: true }).firestore();
  const teacherBDb = testEnv.authenticatedContext(TEACHER_B_UID, { email: "profe.b@club.pe", email_verified: true }).firestore();

  await assertSucceeds(teacherADb.collection("liveSportsSessions").doc("live_a_1").set(buildLiveSessionPayload()));
  await assertSucceeds(teacherADb.collection("liveSportsEvents").doc("lev_1").set(buildLiveEventPayload()));
  await assertSucceeds(teacherADb.collection("playerRankings").doc("top_a_1").set(buildRankingPayload()));

  // Teacher B cannot create on grp_a or read/update Teacher A's docs
  await assertFails(teacherBDb.collection("liveSportsSessions").doc("live_b_hijack").set(buildLiveSessionPayload({ coachUid: TEACHER_B_UID })));
  await assertFails(teacherBDb.collection("liveSportsSessions").doc("live_a_1").get());
  await assertFails(teacherBDb.collection("liveSportsSessions").where("coachUid", "==", TEACHER_UID).get());
  await assertFails(teacherBDb.collection("liveSportsSessions").doc("live_a_1").update({ status: "LIVE", updatedAt: pastDate(50) }));
  await assertFails(teacherBDb.collection("liveSportsEvents").doc("lev_1").get());
  await assertFails(teacherBDb.collection("liveSportsEvents").doc("lev_b_inject").set(buildLiveEventPayload({ coachUid: TEACHER_B_UID, recordedByUid: TEACHER_B_UID })));
  await assertFails(teacherBDb.collection("playerRankings").doc("top_a_1").get());
  await assertFails(
    teacherBDb.collection("playerRankings").doc("top_a_1").update({
      status: "APPROVED_PUBLISHED",
      approvedByUid: TEACHER_B_UID,
      approvedByName: "Profe Beta",
      approvedAt: pastDate(40),
      rejectionReason: "",
      updatedAt: pastDate(40),
    })
  );
});

test("LIVE SPORTS: TOP rankings require teacher approval, stay hidden until published, and block guests/other students", async () => {
  const { GUEST_UID } = await seedLiveSportsFixture();
  const teacherADb = testEnv.authenticatedContext(TEACHER_UID, { email: "profe.a@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "stu.a@club.pe", email_verified: true }).firestore();
  const studentBDb = testEnv.authenticatedContext(STUDENT_B_UID, { email: "stu.b@club.pe", email_verified: true }).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID, { email: "invitado@club.pe", email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  await assertSucceeds(teacherADb.collection("liveSportsSessions").doc("live_a_1").set(buildLiveSessionPayload()));

  // Cannot create directly as APPROVED_PUBLISHED
  await assertFails(teacherADb.collection("playerRankings").doc("top_auto").set(buildRankingPayload({ status: "APPROVED_PUBLISHED" })));
  // Cannot create as public
  await assertFails(teacherADb.collection("playerRankings").doc("top_pub").set(buildRankingPayload({ publicVisibility: true })));

  // Create provisional PENDING_APPROVAL
  await assertSucceeds(teacherADb.collection("playerRankings").doc("top_a_1").set(buildRankingPayload()));

  // Student A cannot read raw session or PENDING ranking
  await assertFails(studentADb.collection("liveSportsSessions").doc("live_a_1").get());
  await assertFails(studentADb.collection("liveSportsEvents").get());
  await assertFails(studentADb.collection("playerRankings").doc("top_a_1").get());

  // Cannot forge approvedByUid
  await assertFails(
    teacherADb.collection("playerRankings").doc("top_a_1").update({
      status: "APPROVED_PUBLISHED",
      approvedByUid: "someone_else",
      approvedByName: "Fake",
      approvedAt: pastDate(60),
      rejectionReason: "",
      updatedAt: pastDate(60),
    })
  );

  // Owning teacher approves once
  await assertSucceeds(
    teacherADb.collection("playerRankings").doc("top_a_1").update({
      status: "APPROVED_PUBLISHED",
      approvedByUid: TEACHER_UID,
      approvedByName: "Profe Alpha",
      approvedAt: pastDate(60),
      rejectionReason: "",
      updatedAt: pastDate(60),
    })
  );

  // Once APPROVED_PUBLISHED, cannot be altered again
  await assertFails(
    teacherADb.collection("playerRankings").doc("top_a_1").update({
      status: "REJECTED",
      approvedByUid: TEACHER_UID,
      rejectionReason: "Cambiar después",
      updatedAt: pastDate(30),
    })
  );

  // Student A (participant) can read approved ranking via get and scoped list query
  await assertSucceeds(studentADb.collection("playerRankings").doc("top_a_1").get());
  const listSnap = await assertSucceeds(
    studentADb
      .collection("playerRankings")
      .where("status", "==", "APPROVED_PUBLISHED")
      .where("participantUids", "array-contains", STUDENT_A_UID)
      .get()
  );
  assert.strictEqual(listSnap.size, 1);

  // Student B (other group), guest, and unauthenticated users are strictly blocked
  await assertFails(studentBDb.collection("playerRankings").doc("top_a_1").get());
  await assertFails(guestDb.collection("liveSportsSessions").doc("live_a_1").get());
  await assertFails(guestDb.collection("playerRankings").doc("top_a_1").get());
  await assertFails(guestDb.collection("liveSportsSessions").doc("live_guest").set(buildLiveSessionPayload({ coachUid: GUEST_UID })));
  await assertFails(unauthDb.collection("liveSportsSessions").doc("live_a_1").get());
  await assertFails(unauthDb.collection("playerRankings").doc("top_a_1").get());
});

function buildTrainingPlanPayload(overrides = {}) {
  return {
    groupId: "grp_a",
    groupName: "Básquet Sub-14",
    disciplineId: "disc_basket",
    disciplineName: "Básquetbol",
    coachUid: TEACHER_UID,
    coachName: "Profe Alpha",
    planDate: "2026-12-20",
    title: "Transición defensiva y pase",
    objective: "Mejorar retroceso y pase de apertura",
    activitiesSummary: "1. [Calent.] Movilidad (10 min) · 2. [Ejerc.] 3x2 (20 min)",
    instructions: "Priorizar hidratación cada 15 minutos.",
    durationMinutes: 60,
    status: "DRAFT",
    blocks: [
      {
        id: "blk_1",
        order: 0,
        type: "WARMUP",
        name: "Movilidad articular",
        description: "Activación progresiva",
        objective: "Preparar articulaciones",
        durationMinutes: 10,
        material: "Conos",
        instructions: "Ritmo suave",
        difficulty: "BASIC",
        imageKey: "warmup",
        imageUrl: "",
      },
    ],
    isTemplate: false,
    templateName: "",
    sourcePlanId: "",
    aiGenerated: false,
    aiModelUsed: "",
    approvalStatus: "DRAFT",
    approvedByUid: "",
    approvedByName: "",
    cancelReason: "",
    createdAt: pastDate(400),
    updatedAt: pastDate(400),
    ...overrides,
  };
}

test("25. TRAINING PLANNER: AI pending-review guard, templates, cancel/complete, delete, and auditLogs", async () => {
  await seedLiveSportsFixture();
  const teacherADb = testEnv.authenticatedContext(TEACHER_UID, { email: "profe.a@club.pe", email_verified: true }).firestore();

  // AI-generated plan CANNOT be created directly as ACTIVE or pre-APPROVED
  await assertFails(
    teacherADb.collection("trainingPlans").doc("tp_ai_bypass").set(
      buildTrainingPlanPayload({
        aiGenerated: true,
        aiModelUsed: "gemini-4-hydrogen",
        status: "ACTIVE",
        approvalStatus: "APPROVED",
        approvedByUid: TEACHER_UID,
      })
    )
  );
  await assertFails(
    teacherADb.collection("trainingPlans").doc("tp_ai_draft_approved").set(
      buildTrainingPlanPayload({
        aiGenerated: true,
        status: "DRAFT",
        approvalStatus: "APPROVED",
      })
    )
  );

  // AI-generated plan succeeds as DRAFT + PENDING_REVIEW
  await assertSucceeds(
    teacherADb.collection("trainingPlans").doc("tp_ai_1").set(
      buildTrainingPlanPayload({
        aiGenerated: true,
        aiModelUsed: "gemini-4-hydrogen",
        status: "DRAFT",
        approvalStatus: "PENDING_REVIEW",
      })
    )
  );

  // Cannot strip aiGenerated flag or publish ACTIVE without APPROVED, or spoof approvedByUid
  await assertFails(
    teacherADb.collection("trainingPlans").doc("tp_ai_1").update({
      aiGenerated: false,
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    teacherADb.collection("trainingPlans").doc("tp_ai_1").update({
      status: "ACTIVE",
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    teacherADb.collection("trainingPlans").doc("tp_ai_1").update({
      status: "ACTIVE",
      approvalStatus: "APPROVED",
      approvedByUid: "spoofed_uid",
      updatedAt: pastDate(200),
    })
  );

  // Explicit teacher approval publishes AI plan to ACTIVE + APPROVED
  await assertSucceeds(
    teacherADb.collection("trainingPlans").doc("tp_ai_1").update({
      status: "ACTIVE",
      approvalStatus: "APPROVED",
      approvedByUid: TEACHER_UID,
      approvedByName: "Profe Alpha",
      cancelReason: "",
      updatedAt: pastDate(180),
    })
  );

  // Mark completed succeeds
  await assertSucceeds(
    teacherADb.collection("trainingPlans").doc("tp_ai_1").update({
      status: "COMPLETED",
      updatedAt: pastDate(150),
    })
  );

  // Template MUST have status TEMPLATE (never ACTIVE)
  await assertFails(
    teacherADb.collection("trainingPlans").doc("tp_tpl_bad").set(
      buildTrainingPlanPayload({
        isTemplate: true,
        templateName: "Plantilla inválida",
        status: "ACTIVE",
        approvalStatus: "APPROVED",
      })
    )
  );
  await assertSucceeds(
    teacherADb.collection("trainingPlans").doc("tp_tpl_1").set(
      buildTrainingPlanPayload({
        isTemplate: true,
        templateName: "Base Sub-14",
        status: "TEMPLATE",
        approvalStatus: "APPROVED",
      })
    )
  );

  // Cancel requires cancelReason >= 3 chars
  await assertSucceeds(
    teacherADb.collection("trainingPlans").doc("tp_cancel_1").set(
      buildTrainingPlanPayload({ status: "ACTIVE", approvalStatus: "APPROVED" })
    )
  );
  await assertFails(
    teacherADb.collection("trainingPlans").doc("tp_cancel_1").update({
      status: "CANCELLED",
      cancelReason: "no",
      updatedAt: pastDate(120),
    })
  );
  await assertSucceeds(
    teacherADb.collection("trainingPlans").doc("tp_cancel_1").update({
      status: "CANCELLED",
      cancelReason: "Lluvia intensa en cancha",
      updatedAt: pastDate(100),
    })
  );

  // Unexpected fields rejected
  await assertFails(
    teacherADb.collection("trainingPlans").doc("tp_extra_field").set(
      buildTrainingPlanPayload({ injectedRole: "SUPER_ADMIN" })
    )
  );

  // New teacher auditLog actions for trainingPlans succeed
  for (const action of [
    "GENERATE_AI_TRAINING_PLAN",
    "APPROVE_TRAINING_PLAN",
    "SAVE_TRAINING_TEMPLATE",
    "DUPLICATE_TRAINING_PLAN",
    "COMPLETE_TRAINING_PLAN",
    "CANCEL_TRAINING_PLAN",
    "DELETE_TRAINING_PLAN",
  ]) {
    await assertSucceeds(
      teacherADb.collection("auditLogs").doc(`log_tp_${action}`).set({
        actorUid: TEACHER_UID,
        actorEmail: "profe.a@club.pe",
        action,
        entityType: "trainingPlans",
        entityId: "tp_ai_1",
        newSummary: `Test ${action}`,
        outcome: "SUCCESS",
        createdAt: pastDate(50),
      })
    );
  }

  // Delete own draft/template succeeds
  await assertSucceeds(teacherADb.collection("trainingPlans").doc("tp_tpl_1").delete());
});

test("26. TRAINING PLANNER: cross-group teacher isolation and student/guest visibility", async () => {
  const { TEACHER_B_UID, GUEST_UID } = await seedLiveSportsFixture();
  const teacherADb = testEnv.authenticatedContext(TEACHER_UID, { email: "profe.a@club.pe", email_verified: true }).firestore();
  const teacherBDb = testEnv.authenticatedContext(TEACHER_B_UID, { email: "profe.b@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "stu.a@club.pe", email_verified: true }).firestore();
  const studentBDb = testEnv.authenticatedContext(STUDENT_B_UID, { email: "stu.b@club.pe", email_verified: true }).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID, { email: "invitado@club.pe", email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  // Teacher A seeds one ACTIVE, one DRAFT, one AI PENDING_REVIEW, one TEMPLATE, one CANCELLED for grp_a
  await assertSucceeds(
    teacherADb.collection("trainingPlans").doc("tp_a_active").set(
      buildTrainingPlanPayload({ status: "ACTIVE", approvalStatus: "APPROVED" })
    )
  );
  await assertSucceeds(
    teacherADb.collection("trainingPlans").doc("tp_a_draft").set(
      buildTrainingPlanPayload({ status: "DRAFT", approvalStatus: "DRAFT" })
    )
  );
  await assertSucceeds(
    teacherADb.collection("trainingPlans").doc("tp_a_ai_pending").set(
      buildTrainingPlanPayload({ aiGenerated: true, status: "DRAFT", approvalStatus: "PENDING_REVIEW" })
    )
  );
  await assertSucceeds(
    teacherADb.collection("trainingPlans").doc("tp_a_tpl").set(
      buildTrainingPlanPayload({ isTemplate: true, templateName: "Privada", status: "TEMPLATE", approvalStatus: "APPROVED" })
    )
  );
  await assertSucceeds(
    teacherADb.collection("trainingPlans").doc("tp_a_cancelled").set(
      buildTrainingPlanPayload({ status: "CANCELLED", cancelReason: "Mantenimiento" })
    )
  );

  // Teacher B CANNOT create, read, update, or delete plans in Teacher A's group (grp_a)
  await assertFails(
    teacherBDb.collection("trainingPlans").doc("tp_b_hijack").set(
      buildTrainingPlanPayload({ groupId: "grp_a", coachUid: TEACHER_B_UID })
    )
  );
  await assertFails(teacherBDb.collection("trainingPlans").doc("tp_a_active").get());
  await assertFails(teacherBDb.collection("trainingPlans").where("coachUid", "==", TEACHER_UID).get());
  await assertFails(
    teacherBDb.collection("trainingPlans").doc("tp_a_active").update({ title: "Hijacked", updatedAt: pastDate(50) })
  );
  await assertFails(teacherBDb.collection("trainingPlans").doc("tp_a_draft").delete());

  // Teacher A CANNOT move an existing plan into Teacher B's group (grp_b)
  await assertFails(
    teacherADb.collection("trainingPlans").doc("tp_a_draft").update({ groupId: "grp_b", updatedAt: pastDate(50) })
  );

  // Student A CAN read grp_a ACTIVE + APPROVED plan via get and exact repository list query
  await assertSucceeds(studentADb.collection("trainingPlans").doc("tp_a_active").get());
  const studentList = await assertSucceeds(
    studentADb
      .collection("trainingPlans")
      .where("groupId", "==", "grp_a")
      .where("status", "==", "ACTIVE")
      .get()
  );
  assert.strictEqual(studentList.size, 1);

  // Student A CANNOT read DRAFT, AI PENDING_REVIEW, TEMPLATE, or CANCELLED plans
  await assertFails(studentADb.collection("trainingPlans").doc("tp_a_draft").get());
  await assertFails(studentADb.collection("trainingPlans").doc("tp_a_ai_pending").get());
  await assertFails(studentADb.collection("trainingPlans").doc("tp_a_tpl").get());
  await assertFails(studentADb.collection("trainingPlans").doc("tp_a_cancelled").get());

  // Student B (other group) CANNOT read grp_a ACTIVE plan
  await assertFails(studentBDb.collection("trainingPlans").doc("tp_a_active").get());
  await assertFails(
    studentBDb.collection("trainingPlans").where("groupId", "==", "grp_a").where("status", "==", "ACTIVE").get()
  );

  // Student A, guest, and unauthenticated CANNOT write or read restricted plans
  await assertFails(
    studentADb.collection("trainingPlans").doc("tp_stu_create").set(buildTrainingPlanPayload({ coachUid: STUDENT_A_UID }))
  );
  await assertFails(guestDb.collection("trainingPlans").doc("tp_a_active").get());
  await assertFails(unauthDb.collection("trainingPlans").doc("tp_a_active").get());
});

// ============================================================================
// PHASE 2 & 3 — TOURNAMENTS (incl. concurrency) & TEAM MANAGEMENT
// ============================================================================

test("Tournaments: public visibility, admin CRUD, teacher match result & concurrent double-submit", async () => {
  const { TEACHER_B_UID, GUEST_UID } = await seedLiveSportsFixture();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherADb = testEnv.authenticatedContext(TEACHER_UID, { email: "profe.a@club.pe", email_verified: true }).firestore();
  const teacherBDb = testEnv.authenticatedContext(TEACHER_B_UID, { email: "profe.b@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "stu.a@club.pe", email_verified: true }).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID, { email: "invitado@club.pe", email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const baseTournament = {
    name: "Copa Lambayeque 2026",
    disciplineId: "disc_basket",
    disciplineName: "Básquetbol",
    categoryId: "cat_u14",
    categoryName: "Sub-14",
    seasonLabel: "2026",
    format: "LEAGUE",
    status: "DRAFT",
    startDate: "2026-12-20",
    endDate: "2026-12-30",
    venue: "Coliseo Cerrado",
    description: "Torneo interno",
    groupCount: 2,
    pointsWin: 3,
    pointsDraw: 1,
    pointsLoss: 0,
    publicVisible: false,
    createdByUid: ADMIN_UID,
    createdAt: pastDate(2000),
    updatedAt: pastDate(2000),
  };

  // DRAFT cannot be marked publicVisible=true
  await assertFails(adminDb.collection("tournaments").doc("trn_bad").set({ ...baseTournament, publicVisible: true }));
  // Non-admin cannot create tournament
  await assertFails(teacherADb.collection("tournaments").doc("trn_t").set({ ...baseTournament, createdByUid: TEACHER_UID }));
  // Admin creates DRAFT
  await assertSucceeds(adminDb.collection("tournaments").doc("trn_draft").set(baseTournament));
  await assertFails(guestDb.collection("tournaments").doc("trn_draft").get());
  await assertFails(unauthDb.collection("tournaments").doc("trn_draft").get());
  await assertFails(studentADb.collection("tournaments").doc("trn_draft").get());

  // Admin creates public IN_PROGRESS tournament + match linking grp_a (Teacher A)
  await assertSucceeds(adminDb.collection("tournaments").doc("trn_pub").set({ ...baseTournament, status: "IN_PROGRESS", publicVisible: true }));
  await assertSucceeds(unauthDb.collection("tournaments").doc("trn_pub").get());
  await assertSucceeds(guestDb.collection("tournaments").where("publicVisible", "==", true).where("status", "==", "IN_PROGRESS").get());

  await assertSucceeds(
    adminDb.collection("tournamentMatches").doc("tm_1").set({
      tournamentId: "trn_pub",
      tournamentName: "Copa Lambayeque 2026",
      disciplineId: "disc_basket",
      stage: "LEAGUE",
      poolLabel: "",
      roundNumber: 1,
      matchNumber: 1,
      nextMatchId: "",
      nextMatchSlot: "",
      homeTeamId: "tt_a",
      homeTeamName: "SAL Sub-14 A",
      homeGroupId: "grp_a",
      awayTeamId: "tt_b",
      awayTeamName: "SAL Sub-14 B",
      awayGroupId: "grp_b",
      matchDate: "2026-12-20",
      matchTime: "16:00",
      venue: "Coliseo",
      status: "SCHEDULED",
      homeScore: 0,
      awayScore: 0,
      winnerTeamId: "",
      notes: "",
      resultVersion: 0,
      publicVisible: true,
      recordedByUid: "",
      recordedByName: "",
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // Student cannot record match result
  await assertFails(
    studentADb.collection("tournamentMatches").doc("tm_1").update({
      homeScore: 50, awayScore: 40, winnerTeamId: "tt_a", status: "FINISHED", resultVersion: 1, recordedByUid: STUDENT_A_UID, updatedAt: pastDate(100),
    })
  );

  // Concurrent double-result submission by Teacher A (home) & Teacher B (away) using independent transactions
  const submitResult = (db, uid, h, a, winner) =>
    db.runTransaction(async (tx) => {
      const ref = db.collection("tournamentMatches").doc("tm_1");
      const snap = await tx.get(ref);
      if (snap.data().status === "FINISHED") throw new Error("ALREADY_FINISHED");
      tx.update(ref, {
        homeScore: h,
        awayScore: a,
        winnerTeamId: winner,
        status: "FINISHED",
        notes: `by_${uid}`,
        resultVersion: snap.data().resultVersion + 1,
        recordedByUid: uid,
        recordedByName: "Coach",
        updatedAt: pastDate(50),
      });
    });

  const settled = await Promise.allSettled([
    submitResult(teacherADb, TEACHER_UID, 62, 54, "tt_a"),
    submitResult(teacherBDb, TEACHER_B_UID, 48, 59, "tt_b"),
  ]);
  const okCount = settled.filter((r) => r.status === "fulfilled").length;
  const failCount = settled.filter((r) => r.status === "rejected").length;
  assert.strictEqual(okCount, 1, "Exactly one concurrent teacher result submission must succeed");
  assert.strictEqual(failCount, 1, "Second concurrent submission must fail cleanly");

  const finalMatch = await adminDb.collection("tournamentMatches").doc("tm_1").get();
  assert.strictEqual(finalMatch.data().status, "FINISHED");
  assert.strictEqual(finalMatch.data().resultVersion, 1);

  // Neither teacher can overwrite a FINISHED result afterward
  await assertFails(
    teacherADb.collection("tournamentMatches").doc("tm_1").update({
      homeScore: 99, resultVersion: 2, updatedAt: pastDate(10),
    })
  );
  // Admin CAN still correct a finished match
  await assertSucceeds(
    adminDb.collection("tournamentMatches").doc("tm_1").update({
      homeScore: 60, awayScore: 55, winnerTeamId: "tt_a", resultVersion: 2, updatedAt: pastDate(10),
    })
  );
});

test("Team Management: call-ups & lineups draft isolation, cross-group block, published student read", async () => {
  const { TEACHER_B_UID, GUEST_UID } = await seedLiveSportsFixture();
  const teacherADb = testEnv.authenticatedContext(TEACHER_UID, { email: "profe.a@club.pe", email_verified: true }).firestore();
  const teacherBDb = testEnv.authenticatedContext(TEACHER_B_UID, { email: "profe.b@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "stu.a@club.pe", email_verified: true }).firestore();
  const studentBDb = testEnv.authenticatedContext(STUDENT_B_UID, { email: "stu.b@club.pe", email_verified: true }).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID, { email: "invitado@club.pe", email_verified: true }).firestore();

  const callUpDraft = {
    title: "Convocatoria Fecha 1",
    groupId: "grp_a",
    groupName: "Básquet Sub-14",
    disciplineId: "disc_basket",
    coachUid: TEACHER_UID,
    coachName: "Profe Alpha",
    tournamentId: "",
    matchId: "",
    eventDate: "2026-12-21",
    eventTime: "16:00",
    venue: "Coliseo",
    notes: "Traer uniforme",
    participantUids: [STUDENT_A_UID],
    participantNames: ["Mateo Rojas"],
    status: "DRAFT",
    createdAt: pastDate(1000),
    updatedAt: pastDate(1000),
  };

  await assertSucceeds(teacherADb.collection("teamCallUps").doc("cup_1").set(callUpDraft));
  // Cross-group teacher cannot create in grp_a or read cup_1
  await assertFails(teacherBDb.collection("teamCallUps").doc("cup_hijack").set({ ...callUpDraft, coachUid: TEACHER_B_UID }));
  await assertFails(teacherBDb.collection("teamCallUps").doc("cup_1").get());
  // Student A cannot read DRAFT
  await assertFails(studentADb.collection("teamCallUps").doc("cup_1").get());

  // Publish call-up -> Student A can read, Student B & Guest cannot
  await assertSucceeds(teacherADb.collection("teamCallUps").doc("cup_1").update({ status: "PUBLISHED", updatedAt: pastDate(50) }));
  await assertSucceeds(studentADb.collection("teamCallUps").doc("cup_1").get());
  const stuList = await assertSucceeds(
    studentADb.collection("teamCallUps").where("status", "==", "PUBLISHED").where("participantUids", "array-contains", STUDENT_A_UID).get()
  );
  assert.strictEqual(stuList.size, 1);
  await assertFails(studentBDb.collection("teamCallUps").doc("cup_1").get());
  await assertFails(guestDb.collection("teamCallUps").doc("cup_1").get());

  // Lineup draft & publish
  await assertSucceeds(
    teacherADb.collection("teamLineups").doc("lnp_1").set({
      title: "Quinteto Inicial",
      groupId: "grp_a",
      groupName: "Básquet Sub-14",
      disciplineId: "disc_basket",
      coachUid: TEACHER_UID,
      coachName: "Profe Alpha",
      callUpId: "cup_1",
      matchId: "",
      formationLabel: "1-2-2",
      maxStarters: 5,
      participantUids: [STUDENT_A_UID],
      slots: [{ studentUid: STUDENT_A_UID, studentName: "Mateo Rojas", position: "Base", jerseyNumber: "7", isStarter: true, note: "" }],
      notes: "",
      status: "DRAFT",
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(studentADb.collection("teamLineups").doc("lnp_1").get());
  await assertSucceeds(teacherADb.collection("teamLineups").doc("lnp_1").update({ status: "PUBLISHED", updatedAt: pastDate(50) }));
  await assertSucceeds(studentADb.collection("teamLineups").doc("lnp_1").get());
  await assertFails(teacherADb.collection("teamLineups").doc("lnp_1").delete()); // only DRAFT can be deleted by teacher
});

// ============================================================================
// PHASE 4 — PARENT/GUARDIAN PORTAL (Flag, Self-Link Block, Revocation, Isolation)
// ============================================================================

async function seedParentFixture(remoteFlagEnabled) {
  await seedLiveSportsFixture();
  const PARENT_UID = "parent_uid_1";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(PARENT_UID).set({
      userId: PARENT_UID,
      email: "tutor.a@club.pe",
      nombres: "Elena",
      apellidos: "Rojas",
      role: "PARENT",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("appSettings").doc("main").set({
      timezone: "America/Lima",
      academyName: "Sports Athletic Lambayeque",
      pushConfigured: false,
      emailConfigured: false,
      parentPortalEnabled: remoteFlagEnabled,
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(2000),
    });
    await db.collection("students").doc("stu_a").set({
      userId: STUDENT_A_UID, nombres: "Mateo", apellidos: "Rojas", groupId: "grp_a", coachUid: TEACHER_UID, status: "ACTIVE", createdAt: pastDate(4000), updatedAt: pastDate(4000),
    });
    await db.collection("students").doc("stu_b").set({
      userId: STUDENT_B_UID, nombres: "Sofía", apellidos: "Paredes", groupId: "grp_b", coachUid: "teacher_uid_2", status: "ACTIVE", createdAt: pastDate(4000), updatedAt: pastDate(4000),
    });
    await db.collection("attendance").doc("att_a").set({
      sessionId: "s1", sessionDate: "2026-12-17", groupId: "grp_a", studentUid: STUDENT_A_UID, studentName: "Mateo Rojas", coachUid: TEACHER_UID, status: "PRESENT", recordedByUid: TEACHER_UID, createdAt: pastDate(3000), updatedAt: pastDate(3000),
    });
    await db.collection("attendance").doc("att_b").set({
      sessionId: "s2", sessionDate: "2026-12-17", groupId: "grp_b", studentUid: STUDENT_B_UID, studentName: "Sofía Paredes", coachUid: "teacher_uid_2", status: "PRESENT", recordedByUid: "teacher_uid_2", createdAt: pastDate(3000), updatedAt: pastDate(3000),
    });
    await db.collection("studentFees").doc("fee_a").set({
      studentUid: STUDENT_A_UID, studentName: "Mateo Rojas", groupId: "grp_a", month: 12, year: 2026, originalAmountPen: 70, finalAmountPen: 70, dueDate: "2026-12-10", status: "PENDIENTE", createdAt: pastDate(3000), updatedAt: pastDate(3000),
    });
    await db.collection("studentFees").doc("fee_b").set({
      studentUid: STUDENT_B_UID, studentName: "Sofía Paredes", groupId: "grp_b", month: 12, year: 2026, originalAmountPen: 70, finalAmountPen: 70, dueDate: "2026-12-10", status: "PENDIENTE", createdAt: pastDate(3000), updatedAt: pastDate(3000),
    });
  });
  return { PARENT_UID };
}

test("Parent/Guardian: blocks self-linking, blocks reads when flag is OFF, and revocation cuts access immediately", async () => {
  const { PARENT_UID } = await seedParentFixture(false);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const parentDb = testEnv.authenticatedContext(PARENT_UID, { email: "tutor.a@club.pe", email_verified: true }).firestore();
  const linkId = `gl_${PARENT_UID}_${STUDENT_A_UID}`;
  const linkDoc = {
    guardianUid: PARENT_UID, guardianName: "Elena Rojas", guardianEmail: "tutor.a@club.pe",
    studentUid: STUDENT_A_UID, studentName: "Mateo Rojas", relationship: "Madre",
    status: "ACTIVE", verifiedByUid: ADMIN_UID, verifiedByName: "Admin",
    revokedByUid: "", revokedReason: "", notes: "",
    createdAt: pastDate(1000), updatedAt: pastDate(1000),
  };

  // Parent CANNOT self-link
  await assertFails(parentDb.collection("guardianLinks").doc(linkId).set(linkDoc));
  // Admin creates ACTIVE link, but remote flag is OFF -> parent STILL blocked from reading child
  await assertSucceeds(adminDb.collection("guardianLinks").doc(linkId).set(linkDoc));
  await assertSucceeds(parentDb.collection("guardianLinks").where("guardianUid", "==", PARENT_UID).get());
  await assertFails(parentDb.collection("attendance").where("studentUid", "==", STUDENT_A_UID).get());

  // Enable flag -> parent CAN read linked child attendance
  await assertSucceeds(adminDb.collection("appSettings").doc("main").update({ parentPortalEnabled: true, updatedByUid: ADMIN_UID, updatedAt: pastDate(50) }));
  await assertSucceeds(parentDb.collection("attendance").where("studentUid", "==", STUDENT_A_UID).get());

  // Revoke link -> access immediately denied again
  await assertSucceeds(adminDb.collection("guardianLinks").doc(linkId).update({ status: "REVOKED", revokedByUid: ADMIN_UID, revokedReason: "Fin de vínculo", updatedAt: pastDate(10) }));
  await assertFails(parentDb.collection("attendance").doc("att_a").get());
  await assertFails(parentDb.collection("studentFees").where("studentUid", "==", STUDENT_A_UID).get());
});

test("Parent/Guardian: reads ONLY linked child, blocked from unlinked child & all mutations, can record own consent", async () => {
  const { PARENT_UID } = await seedParentFixture(true);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const parentDb = testEnv.authenticatedContext(PARENT_UID, { email: "tutor.a@club.pe", email_verified: true }).firestore();
  const linkId = `gl_${PARENT_UID}_${STUDENT_A_UID}`;
  await assertSucceeds(
    adminDb.collection("guardianLinks").doc(linkId).set({
      guardianUid: PARENT_UID, guardianName: "Elena Rojas", guardianEmail: "tutor.a@club.pe",
      studentUid: STUDENT_A_UID, studentName: "Mateo Rojas", relationship: "Madre",
      status: "ACTIVE", verifiedByUid: ADMIN_UID, verifiedByName: "Admin",
      revokedByUid: "", revokedReason: "", notes: "",
      createdAt: pastDate(1000), updatedAt: pastDate(1000),
    })
  );

  // Linked child readable
  const stuSnap = await assertSucceeds(parentDb.collection("students").where("userId", "==", STUDENT_A_UID).get());
  assert.strictEqual(stuSnap.size, 1);
  const attSnap = await assertSucceeds(parentDb.collection("attendance").where("studentUid", "==", STUDENT_A_UID).get());
  assert.strictEqual(attSnap.size, 1);
  const feeSnap = await assertSucceeds(parentDb.collection("studentFees").where("studentUid", "==", STUDENT_A_UID).get());
  assert.strictEqual(feeSnap.size, 1);

  // Unlinked child strictly denied
  await assertFails(parentDb.collection("students").doc("stu_b").get());
  await assertFails(parentDb.collection("attendance").where("studentUid", "==", STUDENT_B_UID).get());
  await assertFails(parentDb.collection("studentFees").where("studentUid", "==", STUDENT_B_UID).get());

  // Parent strictly read-only on child fees & attendance
  await assertFails(parentDb.collection("studentFees").doc("fee_a").update({ status: "EN_REVISION", updatedAt: pastDate(10) }));
  await assertFails(parentDb.collection("attendance").doc("att_a").update({ status: "EXCUSED", updatedAt: pastDate(10) }));
  await assertFails(parentDb.collection("guardianLinks").doc(linkId).update({ notes: "tamper", updatedAt: pastDate(10) }));

  // Parent CAN record own consent + immutable audit log
  await assertSucceeds(
    parentDb.collection("guardianConsents").doc("gcon_1").set({
      guardianUid: PARENT_UID, guardianEmail: "tutor.a@club.pe", studentUid: STUDENT_A_UID,
      consentVersion: "2026.1", consentSummary: "Solo lectura", accepted: true, acceptedAt: pastDate(50),
    })
  );
  await assertFails(parentDb.collection("guardianConsents").doc("gcon_1").delete());
  await assertSucceeds(
    parentDb.collection("auditLogs").doc("log_p1").set({
      actorUid: PARENT_UID, actorEmail: "tutor.a@club.pe", action: "ACCEPT_GUARDIAN_CONSENT",
      entityType: "guardianConsents", entityId: "gcon_1", outcome: "SUCCESS", createdAt: pastDate(50),
    })
  );
});

test("Achievements & Hall of Fame & Challenges: teacher scoped pending proposal, admin approval, 8 categories, challenge isolation", async () => {
  await seedParentFixture(false);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "teacher@club.pe", email_verified: true }).firestore();
  const studentBDb = testEnv.authenticatedContext(STUDENT_B_UID, { email: "student.b@club.pe", email_verified: true }).firestore();

  const baseAch = {
    studentUid: STUDENT_A_UID, studentName: "Mateo Rojas", groupId: "grp_a", disciplineId: "disc_1",
    title: "Puntualidad Ejemplar", description: "Llegó temprano todo el mes", category: "PUNCTUALITY",
    badgeTier: "GOLD", seasonLabel: "2026", awardedByUid: TEACHER_UID, awardedByName: "Profe",
    awardedDate: "2026-12-17", approvalStatus: "PENDING", published: false, hallOfFame: false,
    createdAt: pastDate(100),
  };

  // Teacher CANNOT auto-publish or promote to Hall of Fame
  await assertFails(teacherDb.collection("studentAchievements").doc("ach_bad1").set({ ...baseAch, approvalStatus: "APPROVED", published: true }));
  await assertFails(teacherDb.collection("studentAchievements").doc("ach_bad2").set({ ...baseAch, hallOfFame: true }));
  // Teacher CANNOT create achievement for another teacher's group
  await assertFails(teacherDb.collection("studentAchievements").doc("ach_bad3").set({ ...baseAch, groupId: "grp_b" }));
  // Teacher CAN propose PENDING achievement for own group using new PUNCTUALITY category
  await assertSucceeds(teacherDb.collection("studentAchievements").doc("ach_1").set(baseAch));
  // Unrelated student CANNOT read pending achievement
  await assertFails(studentBDb.collection("studentAchievements").doc("ach_1").get());

  // Admin approves & promotes to Hall of Fame -> any active student can list Hall of Fame
  await assertSucceeds(adminDb.collection("studentAchievements").doc("ach_1").update({
    approvalStatus: "APPROVED", published: true, hallOfFame: true, approvedByUid: ADMIN_UID, approvedByName: "Admin",
  }));
  const hofSnap = await assertSucceeds(
    studentBDb.collection("studentAchievements")
      .where("hallOfFame", "==", true)
      .where("published", "==", true)
      .where("approvalStatus", "==", "APPROVED")
      .get()
  );
  assert.strictEqual(hofSnap.size, 1);

  // Academy Challenge: teacher creates for own group only; student can read, cannot write
  const chDoc = {
    title: "Reto Asistencia", description: "10 sesiones", scope: "GROUP", status: "ACTIVE",
    groupId: "grp_a", groupName: "Sub-12 A", targetMetric: "Sesiones", targetValue: 10, currentValue: 0,
    unitLabel: "ses", startDate: "2026-12-01", endDate: "2026-12-31", coachUid: TEACHER_UID,
    createdByUid: TEACHER_UID, createdByName: "Profe", createdAt: pastDate(100), updatedAt: pastDate(100),
  };
  await assertFails(teacherDb.collection("academyChallenges").doc("chl_bad").set({ ...chDoc, groupId: "grp_b" }));
  await assertSucceeds(teacherDb.collection("academyChallenges").doc("chl_1").set(chDoc));
  await assertSucceeds(teacherDb.collection("academyChallenges").doc("chl_1").update({ currentValue: 4, updatedAt: pastDate(50) }));
  await assertSucceeds(studentBDb.collection("academyChallenges").get());
  await assertFails(studentBDb.collection("academyChallenges").doc("chl_1").update({ currentValue: 99, updatedAt: pastDate(10) }));
});

test("SPORTS TV: blocks REAL_STREAM with minors or unverified consent, teacher recap-only pending, public/member visibility", async () => {
  await seedParentFixture(false);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "teacher@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "student.a@club.pe", email_verified: true }).firestore();
  const guestDb = testEnv.unauthenticatedContext().firestore();

  const baseTv = {
    title: "Transmisión Sub-12", summary: "Prueba", contentType: "REAL_STREAM", visibility: "PUBLIC",
    groupId: "grp_a", isLiveNow: true, published: true, containsMinors: true, consentVerified: true,
    minorStreamBlocked: true, createdByUid: ADMIN_UID, createdByName: "Admin",
    createdAt: pastDate(100), updatedAt: pastDate(100),
  };
  // Even admin CANNOT create REAL_STREAM containing minors or missing consent
  await assertFails(adminDb.collection("sportsTvItems").doc("stv_minor").set(baseTv));
  await assertFails(adminDb.collection("sportsTvItems").doc("stv_noconsent").set({ ...baseTv, containsMinors: false, consentVerified: false }));
  // Admin CAN create adult verified stream & member-only recap
  await assertSucceeds(adminDb.collection("sportsTvItems").doc("stv_pub").set({ ...baseTv, title: "Charla Adultos", containsMinors: false, consentVerified: true }));
  await assertSucceeds(adminDb.collection("sportsTvItems").doc("stv_mem").set({ ...baseTv, title: "Resumen Interno", contentType: "RECAP_RECORDED", visibility: "MEMBERS", isLiveNow: false, containsMinors: true, consentVerified: false }));

  // Guest reads PUBLIC only, denied MEMBERS
  const pubSnap = await assertSucceeds(guestDb.collection("sportsTvItems").where("published", "==", true).where("visibility", "==", "PUBLIC").get());
  assert.strictEqual(pubSnap.size, 1);
  await assertFails(guestDb.collection("sportsTvItems").doc("stv_mem").get());
  // Active student reads published PUBLIC/MEMBERS items only; broad query without visibility filter is denied when GROUP items exist
  await assertSucceeds(studentADb.collection("sportsTvItems").where("published", "==", true).where("visibility", "in", ["PUBLIC", "MEMBERS"]).get());

  // Teacher CANNOT publish directly or create REAL_STREAM; CAN propose unpublished RECAP_RECORDED for own group
  await assertFails(teacherDb.collection("sportsTvItems").doc("stv_t1").set({ ...baseTv, contentType: "RECAP_RECORDED", published: true, isLiveNow: false, createdByUid: TEACHER_UID }));
  await assertFails(teacherDb.collection("sportsTvItems").doc("stv_t2").set({ ...baseTv, contentType: "REAL_STREAM", containsMinors: false, consentVerified: true, published: false, isLiveNow: false, createdByUid: TEACHER_UID }));
  await assertSucceeds(teacherDb.collection("sportsTvItems").doc("stv_t3").set({
    ...baseTv, title: "Propuesta Resumen", contentType: "RECAP_RECORDED", visibility: "GROUP",
    published: false, isLiveNow: false, createdByUid: TEACHER_UID,
  }));
});

test("Inventory: admin-only isolation, immutable movements, negative stock blocked, and concurrent EXIT race leaves stock 4", async () => {
  await seedParentFixture(false);
  const adminDb1 = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const adminDb2 = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "teacher@club.pe", email_verified: true }).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "student.a@club.pe", email_verified: true }).firestore();

  const itemDoc = {
    name: "Balón Futsal N°4", category: "Balones", quantity: 10, minStock: 3, loanedQuantity: 0,
    condition: "GOOD", active: true, updatedByUid: ADMIN_UID,
    createdAt: pastDate(200), updatedAt: pastDate(200),
  };
  await assertSucceeds(adminDb1.collection("inventoryItems").doc("inv_1").set(itemDoc));

  // Non-admins strictly blocked from reading or writing inventory
  await assertFails(teacherDb.collection("inventoryItems").doc("inv_1").get());
  await assertFails(studentDb.collection("inventoryItems").doc("inv_1").get());
  await assertFails(teacherDb.collection("inventoryItems").doc("inv_2").set(itemDoc));
  // Negative stock strictly blocked by rules even for admin
  await assertFails(adminDb1.collection("inventoryItems").doc("inv_1").update({ quantity: -1, updatedAt: pastDate(100) }));

  // Concurrent EXIT of 6 from stock 10 using two independent transactional clients
  async function attemptExit(dbClient, movId) {
    const ref = dbClient.collection("inventoryItems").doc("inv_1");
    return dbClient.runTransaction(async (tx) => {
      const snap = await tx.get(ref);
      const cur = snap.data().quantity;
      if (cur < 6) throw new Error("INSUFFICIENT_STOCK");
      tx.update(ref, { quantity: cur - 6, updatedAt: pastDate(50) });
      tx.set(dbClient.collection("inventoryMovements").doc(movId), {
        itemId: "inv_1", itemName: "Balón Futsal N°4", movementType: "EXIT",
        quantityDelta: 6, quantityBefore: cur, quantityAfter: cur - 6,
        actorUid: ADMIN_UID, createdAt: pastDate(50),
      });
    });
  }

  const results = await Promise.allSettled([
    attemptExit(adminDb1, "mov_c1"),
    attemptExit(adminDb2, "mov_c2"),
  ]);
  const okCount = results.filter((r) => r.status === "fulfilled").length;
  const failCount = results.filter((r) => r.status === "rejected").length;
  assert.strictEqual(okCount, 1);
  assert.strictEqual(failCount, 1);

  const finalSnap = await adminDb1.collection("inventoryItems").doc("inv_1").get();
  assert.strictEqual(finalSnap.data().quantity, 4);

  // Movements are append-only (update/delete denied even for admin)
  const winningMovId = results[0].status === "fulfilled" ? "mov_c1" : "mov_c2";
  await assertFails(adminDb1.collection("inventoryMovements").doc(winningMovId).update({ quantityDelta: 1 }));
  await assertFails(adminDb1.collection("inventoryMovements").doc(winningMovId).delete());
});

test("QR Attendance: scoped token creation, no student list, expired/revoked blocked, concurrent duplicate check-in allows only 1", async () => {
  await seedParentFixture(false);
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "teacher@club.pe", email_verified: true }).firestore();
  const studentADb1 = testEnv.authenticatedContext(STUDENT_A_UID, { email: "student.a@club.pe", email_verified: true }).firestore();
  const studentADb2 = testEnv.authenticatedContext(STUDENT_A_UID, { email: "student.a@club.pe", email_verified: true }).firestore();
  const studentBDb = testEnv.authenticatedContext(STUDENT_B_UID, { email: "student.b@club.pe", email_verified: true }).firestore();
  const { FieldValue } = studentADb1.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  const futureExp = new Date(Date.now() + 5 * 60_000);
  const baseToken = {
    tokenId: "QRACTIVE001",
    sessionId: "s_qr_1",
    sessionDate: "2026-12-17",
    sessionLabel: "Grupo A · 2026-12-17",
    groupId: "grp_a",
    groupName: "Grupo A",
    coachUid: TEACHER_UID,
    coachName: "Profe A",
    ttlMinutes: 5,
    expiresAt: futureExp,
    revoked: false,
    revokedByUid: "",
    lateAfterSeconds: 0,
    createdAt: serverTs(),
  };

  // Teacher CANNOT create token for another group or with ttl > 15 or expiresAt far in future
  await assertFails(teacherDb.collection("attendanceQrTokens").doc("QRBADGRP01").set({ ...baseToken, tokenId: "QRBADGRP01", groupId: "grp_b" }));
  await assertFails(teacherDb.collection("attendanceQrTokens").doc("QRBADTTL01").set({ ...baseToken, tokenId: "QRBADTTL01", ttlMinutes: 30 }));
  await assertFails(teacherDb.collection("attendanceQrTokens").doc("QRBADEXP01").set({ ...baseToken, tokenId: "QRBADEXP01", expiresAt: new Date(Date.now() + 60 * 60_000) }));

  // Teacher CAN create valid token for own group grp_a
  await assertSucceeds(teacherDb.collection("attendanceQrTokens").doc("QRACTIVE001").set(baseToken));
  await assertSucceeds(teacherDb.collection("auditLogs").doc("log_qr_create").set({
    actorUid: TEACHER_UID, actorEmail: "teacher@club.pe", action: "CREATE_QR_TOKEN",
    entityType: "attendanceQrTokens", entityId: "QRACTIVE001", outcome: "SUCCESS", createdAt: serverTs(),
  }));

  // Students CANNOT list/scrape tokens; member A CAN get; non-member B CANNOT get
  await assertFails(studentADb1.collection("attendanceQrTokens").get());
  await assertSucceeds(studentADb1.collection("attendanceQrTokens").doc("QRACTIVE001").get());
  await assertFails(studentBDb.collection("attendanceQrTokens").doc("QRACTIVE001").get());

  // Seed expired and revoked tokens via admin-bypass fixture
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("attendanceQrTokens").doc("QREXPIRED01").set({
      tokenId: "QREXPIRED01", sessionId: "s_qr_exp", sessionDate: "2026-12-17", groupId: "grp_a",
      coachUid: TEACHER_UID, ttlMinutes: 5, expiresAt: pastDate(60_000), revoked: false, createdAt: pastDate(360_000),
    });
    await db.collection("attendanceQrTokens").doc("QRREVOKED01").set({
      tokenId: "QRREVOKED01", sessionId: "s_qr_rev", sessionDate: "2026-12-17", groupId: "grp_a",
      coachUid: TEACHER_UID, ttlMinutes: 5, expiresAt: futureExp, revoked: true, revokedByUid: TEACHER_UID, createdAt: pastDate(10_000),
    });
  });

  const makeAtt = (sessionId, tokenId, overrides = {}) => ({
    sessionId,
    sessionDate: "2026-12-17",
    groupId: "grp_a",
    studentUid: STUDENT_A_UID,
    studentName: "Mateo Rojas",
    coachUid: TEACHER_UID,
    status: "PRESENT",
    sportObservation: "",
    recordedByUid: STUDENT_A_UID,
    correctionReason: "",
    checkInSource: "QR",
    qrTokenId: tokenId,
    createdAt: serverTs(),
    updatedAt: serverTs(),
    ...overrides,
  });

  // Expired, revoked, non-member, non-deterministic ID, MANUAL spoof, and client-clock backdate MUST fail
  await assertFails(studentADb1.collection("attendance").doc(`att_s_qr_exp_${STUDENT_A_UID}`).set(makeAtt("s_qr_exp", "QREXPIRED01")));
  await assertFails(studentADb1.collection("attendance").doc(`att_s_qr_rev_${STUDENT_A_UID}`).set(makeAtt("s_qr_rev", "QRREVOKED01")));
  await assertFails(studentBDb.collection("attendance").doc(`att_s_qr_1_${STUDENT_B_UID}`).set(makeAtt("s_qr_1", "QRACTIVE001", { studentUid: STUDENT_B_UID, recordedByUid: STUDENT_B_UID })));
  await assertFails(studentADb1.collection("attendance").doc("random_custom_id").set(makeAtt("s_qr_1", "QRACTIVE001")));
  await assertFails(studentADb1.collection("attendance").doc(`att_s_qr_1_${STUDENT_A_UID}`).set(makeAtt("s_qr_1", "QRACTIVE001", { checkInSource: "MANUAL" })));
  await assertFails(studentADb1.collection("attendance").doc(`att_s_qr_1_${STUDENT_A_UID}`).set(makeAtt("s_qr_1", "QRACTIVE001", { createdAt: pastDate(5000) })));

  // Concurrent duplicate check-in by student A from two independent contexts -> exactly 1 fulfilled, 1 rejected
  const detId = `att_s_qr_1_${STUDENT_A_UID}`;
  const race = await Promise.allSettled([
    studentADb1.collection("attendance").doc(detId).set(makeAtt("s_qr_1", "QRACTIVE001")),
    studentADb2.collection("attendance").doc(detId).set(makeAtt("s_qr_1", "QRACTIVE001")),
  ]);
  const fulfilled = race.filter((r) => r.status === "fulfilled").length;
  const rejected = race.filter((r) => r.status === "rejected").length;
  assert.strictEqual(fulfilled, 1, `Expected 1 fulfilled concurrent QR check-in, got ${fulfilled}`);
  assert.strictEqual(rejected, 1, `Expected 1 rejected concurrent QR check-in, got ${rejected}`);

  // Student CANNOT update or delete the recorded attendance; CAN log QR_CHECK_IN audit entry
  await assertFails(studentADb1.collection("attendance").doc(detId).update({ status: "EXCUSED" }));
  await assertFails(studentADb1.collection("attendance").doc(detId).delete());
  await assertSucceeds(studentADb1.collection("auditLogs").doc("log_qr_checkin").set({
    actorUid: STUDENT_A_UID, actorEmail: "student.a@club.pe", action: "QR_CHECK_IN",
    entityType: "attendance", entityId: detId, outcome: "SUCCESS", createdAt: serverTs(),
  }));

  // Teacher CAN revoke own token (cannot unrevoke)
  await assertSucceeds(teacherDb.collection("attendanceQrTokens").doc("QRACTIVE001").update({ revoked: true, revokedByUid: TEACHER_UID }));
  await assertFails(teacherDb.collection("attendanceQrTokens").doc("QRACTIVE001").update({ revoked: false, revokedByUid: "" }));
});

test("Part 3: Expanded userNotifications categories enforce admin/teacher scope and block students", async () => {
  await seedParentFixture(false);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "teacher@club.pe", email_verified: true }).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "student.a@club.pe", email_verified: true }).firestore();
  const { FieldValue } = adminDb.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  const makeNotif = (category, dedupeKey, overrides = {}) => ({
    recipientUid: STUDENT_A_UID,
    title: "Aviso institucional de prueba",
    message: "Contenido informativo válido para el deportista.",
    category,
    isRead: false,
    relatedEntityType: "classSessions",
    relatedEntityId: "ses_1",
    eventDateLabel: "2026-12-20",
    dedupeKey,
    targetTab: "agenda",
    deepLinkEntityId: "",
    createdAt: serverTs(),
    ...overrides,
  });

  // Admin can create notifications with newly expanded categories including TOURNAMENTS & CALL_UPS
  await assertSucceeds(
    adminDb.collection("userNotifications").doc("notif_tournament_created_t1_stu_a").set(makeNotif("TOURNAMENTS", "notif_tournament_created_t1_stu_a"))
  );
  await assertSucceeds(
    adminDb.collection("userNotifications").doc("notif_call_up_published_c1_stu_a").set(makeNotif("CALL_UPS", "notif_call_up_published_c1_stu_a"))
  );

  // Teacher can create newly expanded coaching categories (e.g. TRAININGS, ATTENDANCE, CALL_UPS, VIDEOS)
  await assertSucceeds(
    teacherDb.collection("userNotifications").doc("notif_attendance_recorded_s1_stu_a").set(makeNotif("ATTENDANCE", "notif_attendance_recorded_s1_stu_a", { senderUid: TEACHER_UID, groupId: "grp_a" }))
  );
  await assertSucceeds(
    teacherDb.collection("userNotifications").doc("notif_session_finished_s1_stu_a").set(makeNotif("TRAININGS", "notif_session_finished_s1_stu_a", { senderUid: TEACHER_UID, groupId: "grp_a" }))
  );

  // Teacher CANNOT create TOURNAMENTS or unknown categories, nor inject unlisted fields like priority
  await assertFails(
    teacherDb.collection("userNotifications").doc("notif_teacher_tourn_1").set(makeNotif("TOURNAMENTS", "notif_teacher_tourn_1", { senderUid: TEACHER_UID, groupId: "grp_a" }))
  );
  await assertFails(
    teacherDb.collection("userNotifications").doc("notif_teacher_badcat_1").set(makeNotif("UNKNOWN_CAT", "notif_teacher_badcat_1", { senderUid: TEACHER_UID, groupId: "grp_a" }))
  );
  await assertFails(
    adminDb.collection("userNotifications").doc("notif_extra_field_1").set(makeNotif("TRAININGS", "notif_extra_field_1", { priority: "URGENT" }))
  );

  // Student CANNOT create notifications for anyone (including self)
  await assertFails(
    studentDb.collection("userNotifications").doc("notif_student_forged_1").set(makeNotif("ATTENDANCE", "notif_student_forged_1"))
  );
});

// ============================================================================
// PART 5 — CROSS-MODULE INTEGRATION, AUDIT, CONSENT, FINANCE & INVITE GUARDS
// ============================================================================

test("Part 5: Teacher updates own classSession status, records/corrects attendance with correctionReason, logs matching auditLogs, blocked across groups", async () => {
  await seedParentFixture(false);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "teacher@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "student.a@club.pe", email_verified: true }).firestore();
  const { FieldValue } = teacherDb.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  const makeSession = (groupId, coachUid, participants) => ({
    sessionDate: "2026-12-18",
    startMinutes: 960,
    endMinutes: 1050,
    groupId,
    groupName: groupId === "grp_a" ? "Sub-12 A" : "Sub-12 B",
    coachUid,
    coachName: coachUid === TEACHER_UID ? "Profe A" : "Profe B",
    facilityId: "fac_1",
    facilityName: "Cancha Principal",
    participantUids: participants,
    status: "SCHEDULED",
    notes: "",
    createdAt: pastDate(5000),
    updatedAt: pastDate(5000),
  });

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("classSessions").doc("ses_a").set(makeSession("grp_a", TEACHER_UID, [STUDENT_A_UID]));
    await db.collection("classSessions").doc("ses_b").set(makeSession("grp_b", "teacher_uid_2", [STUDENT_B_UID]));
  });

  // Teacher finishes own session & writes corresponding audit log
  await assertSucceeds(teacherDb.collection("classSessions").doc("ses_a").update({ status: "FINISHED", updatedAt: serverTs() }));
  await assertSucceeds(
    teacherDb.collection("auditLogs").doc("log_ses_fin_a").set({
      actorUid: TEACHER_UID,
      actorEmail: "teacher@club.pe",
      action: "UPDATE_SESSION_STATUS_FINISHED",
      entityType: "classSessions",
      entityId: "ses_a",
      outcome: "SUCCESS",
      createdAt: serverTs(),
    })
  );

  // Teacher blocked from updating another teacher's session
  await assertFails(teacherDb.collection("classSessions").doc("ses_b").update({ status: "FINISHED", updatedAt: serverTs() }));

  // Teacher records manual attendance + logs RECORD_ATTENDANCE
  await assertSucceeds(
    teacherDb.collection("attendance").doc(`ses_a_${STUDENT_A_UID}`).set({
      sessionId: "ses_a",
      sessionDate: "2026-12-18",
      groupId: "grp_a",
      studentUid: STUDENT_A_UID,
      studentName: "Mateo Rojas",
      coachUid: TEACHER_UID,
      status: "PRESENT",
      recordedByUid: TEACHER_UID,
      checkInSource: "MANUAL",
      createdAt: serverTs(),
      updatedAt: serverTs(),
    })
  );
  await assertSucceeds(
    teacherDb.collection("auditLogs").doc("log_att_rec_a").set({
      actorUid: TEACHER_UID,
      actorEmail: "teacher@club.pe",
      action: "RECORD_ATTENDANCE",
      entityType: "attendance",
      entityId: `ses_a_${STUDENT_A_UID}`,
      outcome: "SUCCESS",
      createdAt: serverTs(),
    })
  );

  // Teacher corrects existing attendance with correctionReason + logs CORRECT_ATTENDANCE
  await assertSucceeds(
    teacherDb.collection("attendance").doc("att_a").update({
      status: "LATE",
      correctionReason: "Llegó 5 minutos tarde",
      updatedAt: serverTs(),
    })
  );
  await assertSucceeds(
    teacherDb.collection("auditLogs").doc("log_att_corr_a").set({
      actorUid: TEACHER_UID,
      actorEmail: "teacher@club.pe",
      action: "CORRECT_ATTENDANCE",
      entityType: "attendance",
      entityId: "att_a",
      previousSummary: "PRESENT",
      newSummary: "LATE",
      outcome: "SUCCESS",
      createdAt: serverTs(),
    })
  );

  // Cross-group & cross-student isolation + immutable auditLogs
  await assertFails(teacherDb.collection("attendance").doc("att_b").get());
  await assertFails(teacherDb.collection("attendance").doc("att_b").update({ status: "ABSENT", updatedAt: serverTs() }));
  await assertFails(studentADb.collection("attendance").doc("att_b").get());
  await assertFails(adminDb.collection("auditLogs").doc("log_att_corr_a").update({ outcome: "TAMPERED" }));
  await assertFails(adminDb.collection("auditLogs").doc("log_att_corr_a").delete());
});

test("Part 5: SPORTS TV guardian visibility & consent gating + Base64 externalUrl rejection", async () => {
  const { PARENT_UID } = await seedParentFixture(false);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const parentDb = testEnv.authenticatedContext(PARENT_UID, { email: "tutor.a@club.pe", email_verified: true }).firestore();
  const { FieldValue } = adminDb.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  const makeTv = (title, overrides = {}) => ({
    title,
    summary: "Resumen técnico de sesión formativa",
    contentType: "RECAP_RECORDED",
    visibility: "GROUP",
    groupId: "grp_a",
    groupName: "Sub-12 A",
    externalUrl: "",
    isLiveNow: false,
    published: true,
    containsMinors: true,
    consentVerified: true,
    minorStreamBlocked: true,
    processingStatus: "LOCAL_ONLY",
    storageStatus: "PENDING_BACKEND",
    sharedAcrossDevices: false,
    retentionPolicyDays: 180,
    guardianVisible: true,
    createdByUid: ADMIN_UID,
    createdByName: "Admin",
    createdAt: serverTs(),
    updatedAt: serverTs(),
    ...overrides,
  });

  // Base64 data URI strictly blocked
  await assertFails(
    adminDb.collection("sportsTvItems").doc("stv_b64").set(
      makeTv("Vídeo Base64 inválido", { externalUrl: "data:video/mp4;base64,AAAAIGZ0eXA=" })
    )
  );

  await assertSucceeds(adminDb.collection("sportsTvItems").doc("stv_hidden").set(makeTv("No visible tutor", { guardianVisible: false })));
  await assertSucceeds(adminDb.collection("sportsTvItems").doc("stv_nocons").set(makeTv("Sin consentimiento", { consentVerified: false })));
  await assertSucceeds(adminDb.collection("sportsTvItems").doc("stv_ok").set(makeTv("Autorizado tutor")));

  const filteredQuery = () =>
    parentDb.collection("sportsTvItems")
      .where("published", "==", true)
      .where("groupId", "==", "grp_a")
      .where("guardianVisible", "==", true)
      .where("consentVerified", "==", true)
      .get();

  // While remote parentPortalEnabled is false, parent is denied both get and list
  await assertFails(parentDb.collection("sportsTvItems").doc("stv_ok").get());
  await assertFails(filteredQuery());

  // Enable remote flag -> parent reads ONLY guardianVisible && consentVerified items
  await assertSucceeds(
    adminDb.collection("appSettings").doc("main").update({
      parentPortalEnabled: true,
      updatedByUid: ADMIN_UID,
      updatedAt: serverTs(),
    })
  );
  await assertFails(parentDb.collection("sportsTvItems").doc("stv_hidden").get());
  await assertFails(parentDb.collection("sportsTvItems").doc("stv_nocons").get());
  await assertFails(parentDb.collection("sportsTvItems").where("published", "==", true).get());
  await assertSucceeds(parentDb.collection("sportsTvItems").doc("stv_ok").get());
  const snap = await assertSucceeds(filteredQuery());
  assert.strictEqual(snap.size, 1);
  assert.strictEqual(snap.docs[0].id, "stv_ok");
});

test("Part 5: Inventory movement referenceCode, append-only immutability, and negative quantityAfter block", async () => {
  await seedParentFixture(false);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const { FieldValue } = adminDb.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  const baseMov = {
    itemId: "inv_1",
    itemName: "Balón Básquet N°6",
    movementType: "ENTRY",
    quantityDelta: 4,
    quantityBefore: 6,
    quantityAfter: 10,
    referenceCode: "REF-ING-2026-001",
    actorUid: ADMIN_UID,
    createdAt: serverTs(),
  };

  await assertSucceeds(adminDb.collection("inventoryMovements").doc("mov_ref_1").set(baseMov));
  // Duplicate overwrite, update, and delete strictly denied
  await assertFails(adminDb.collection("inventoryMovements").doc("mov_ref_1").set(baseMov));
  await assertFails(adminDb.collection("inventoryMovements").doc("mov_ref_1").update({ quantityDelta: 9 }));
  await assertFails(adminDb.collection("inventoryMovements").doc("mov_ref_1").delete());
  // Negative quantityAfter and overly long referenceCode denied
  await assertFails(adminDb.collection("inventoryMovements").doc("mov_neg").set({ ...baseMov, movementType: "EXIT", quantityAfter: -1 }));
  await assertFails(adminDb.collection("inventoryMovements").doc("mov_longref").set({ ...baseMov, referenceCode: "R".repeat(65) }));
});

test("Part 5: Tournament match result with lastResultIdempotencyKey allowed once for assigned coach and blocked once FINISHED", async () => {
  await seedParentFixture(false);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "teacher@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "student.a@club.pe", email_verified: true }).firestore();
  const { FieldValue } = teacherDb.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  await assertSucceeds(
    adminDb.collection("tournamentMatches").doc("m_p5_1").set({
      tournamentId: "t_p5_1",
      stage: "LEAGUE",
      homeGroupId: "grp_a",
      awayGroupId: "grp_b",
      status: "SCHEDULED",
      homeScore: 0,
      awayScore: 0,
      resultVersion: 0,
      publicVisible: false,
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  await assertFails(studentADb.collection("tournamentMatches").doc("m_p5_1").update({ homeScore: 99, updatedAt: serverTs() }));
  await assertSucceeds(
    teacherDb.collection("tournamentMatches").doc("m_p5_1").update({
      homeScore: 42,
      awayScore: 38,
      winnerTeamId: "team_a",
      status: "FINISHED",
      resultVersion: 1,
      lastResultIdempotencyKey: "res_key_1",
      recordedByUid: TEACHER_UID,
      recordedByName: "Profe A",
      updatedAt: serverTs(),
    })
  );
  // Second attempt once FINISHED is rejected
  await assertFails(
    teacherDb.collection("tournamentMatches").doc("m_p5_1").update({
      homeScore: 50,
      resultVersion: 2,
      lastResultIdempotencyKey: "res_key_2",
      updatedAt: serverTs(),
    })
  );
});

test("Part 5: Finance isolation — student cannot mark PAGADO, izipayTransactions forbids all client writes, teacher & unauth blocked", async () => {
  await seedParentFixture(false);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "teacher@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "student.a@club.pe", email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const { FieldValue } = studentADb.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  await assertFails(studentADb.collection("studentFees").doc("fee_a").update({ status: "PAGADO", updatedAt: serverTs() }));
  await assertFails(studentADb.collection("studentFees").doc("fee_a").update({ status: "EN_REVISION", finalAmountPen: 1, updatedAt: serverTs() }));
  await assertSucceeds(
    studentADb.collection("studentFees").doc("fee_a").update({
      status: "EN_REVISION",
      paymentMethod: "YAPE",
      transactionRef: "OP-998877",
      receiptNote: "Constancia enviada",
      updatedAt: serverTs(),
    })
  );
  await assertFails(studentADb.collection("studentFees").doc("fee_b").get());

  await assertFails(teacherDb.collection("studentFees").doc("fee_a").get());
  await assertFails(teacherDb.collection("studentFees").get());
  await assertFails(teacherDb.collection("izipayTransactions").get());

  const txPayload = { studentUid: STUDENT_A_UID, feeId: "fee_a", status: "PAID", amountPenCents: 7000, createdAt: serverTs() };
  await assertFails(adminDb.collection("izipayTransactions").doc("tx_p5_1").set(txPayload));
  await assertFails(studentADb.collection("izipayTransactions").doc("tx_p5_2").set(txPayload));
  await assertFails(teacherDb.collection("izipayTransactions").doc("tx_p5_3").set(txPayload));

  // Unauthenticated / expired session denied
  await assertFails(unauthDb.collection("studentFees").doc("fee_a").get());
  await assertFails(unauthDb.collection("userNotifications").get());
  await assertFails(unauthDb.collection("auditLogs").get());
});

test("Part 5: GUEST to PARENT invite claim requires verified email, matching codeHash, and non-expired invite", async () => {
  const GUEST_UID = "guest_parent_1";
  const VALID_HASH = "a".repeat(64);
  const WRONG_HASH = "b".repeat(64);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(GUEST_UID).set({
      userId: GUEST_UID,
      email: "nuevo.tutor@club.pe",
      nombres: "Carlos",
      apellidos: "Mendoza",
      role: "GUEST",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("invites").doc("inv_p1").set({
      email: "nuevo.tutor@club.pe",
      nombres: "Carlos",
      apellidos: "Mendoza",
      role: "PARENT",
      codeHash: VALID_HASH,
      status: "PENDING",
      createdByUid: ADMIN_UID,
      expiresAt: new Date(Date.now() + 3600_000),
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("invites").doc("inv_p_exp").set({
      email: "nuevo.tutor@club.pe",
      nombres: "Carlos",
      apellidos: "Mendoza",
      role: "PARENT",
      codeHash: VALID_HASH,
      status: "PENDING",
      createdByUid: ADMIN_UID,
      expiresAt: pastDate(60_000),
      createdAt: pastDate(120_000),
      updatedAt: pastDate(120_000),
    });
  });

  const unverifiedDb = testEnv.authenticatedContext(GUEST_UID, { email: "nuevo.tutor@club.pe", email_verified: false }).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID, { email: "nuevo.tutor@club.pe", email_verified: true }).firestore();
  const { FieldValue } = guestDb.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  await assertFails(
    unverifiedDb.collection("users").doc(GUEST_UID).update({
      role: "PARENT", inviteId: "inv_p1", accessCodeHash: VALID_HASH, updatedAt: serverTs(),
    })
  );
  await assertFails(
    guestDb.collection("users").doc(GUEST_UID).update({
      role: "PARENT", inviteId: "inv_p1", accessCodeHash: WRONG_HASH, updatedAt: serverTs(),
    })
  );
  await assertFails(
    guestDb.collection("users").doc(GUEST_UID).update({
      role: "PARENT", inviteId: "inv_p_exp", accessCodeHash: VALID_HASH, updatedAt: serverTs(),
    })
  );

  // Valid claim transitions GUEST -> PARENT and marks invite CLAIMED
  await assertSucceeds(
    guestDb.collection("users").doc(GUEST_UID).update({
      role: "PARENT", inviteId: "inv_p1", accessCodeHash: VALID_HASH, updatedAt: serverTs(),
    })
  );
  await assertSucceeds(
    guestDb.collection("invites").doc("inv_p1").update({
      status: "CLAIMED", claimedByUid: GUEST_UID, updatedAt: serverTs(),
    })
  );

  // Newly promoted PARENT still CANNOT auto-link to a student
  await assertFails(
    guestDb.collection("guardianLinks").doc(`gl_${GUEST_UID}_${STUDENT_A_UID}`).set({
      guardianUid: GUEST_UID,
      guardianName: "Carlos Mendoza",
      guardianEmail: "nuevo.tutor@club.pe",
      studentUid: STUDENT_A_UID,
      studentName: "Mateo Rojas",
      relationship: "Padre",
      status: "ACTIVE",
      verifiedByUid: GUEST_UID,
      verifiedByName: "Carlos",
      createdAt: serverTs(),
      updatedAt: serverTs(),
    })
  );
});

test("Part 6: Negative security matrix — cross-group isolation, GROUP videos, javascript URLs, payment/audit/role tampering, and expired invites", async () => {
  await seedParentFixture(false);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "teacher@club.pe", email_verified: true }).firestore();
  const otherTeacherUid = "teacher_other";
  const otherTeacherDb = testEnv.authenticatedContext(otherTeacherUid, { email: "teacher.b@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "student.a@club.pe", email_verified: true }).firestore();
  const studentBDb = testEnv.authenticatedContext(STUDENT_B_UID, { email: "student.b@club.pe", email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const guestDb = testEnv.authenticatedContext("guest_p6", { email: "guest.p6@club.pe", email_verified: true }).firestore();
  const VALID_HASH = "b".repeat(64);
  const { FieldValue } = studentADb.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(otherTeacherUid).set({
      userId: otherTeacherUid, email: "teacher.b@club.pe", nombres: "Coach", apellidos: "B",
      role: "TEACHER", status: "ACTIVE", createdAt: pastDate(100), updatedAt: pastDate(100),
    });
    await db.collection("users").doc("guest_p6").set({
      userId: "guest_p6", email: "guest.p6@club.pe", nombres: "Invitado", apellidos: "P6",
      role: "GUEST", status: "ACTIVE", createdAt: pastDate(100), updatedAt: pastDate(100),
    });
    await db.collection("groups").doc("grp_b").set({
      name: "Sub-14 B", disciplineId: "disc_b", categoryId: "cat_14",
      coachUid: otherTeacherUid, studentUids: [STUDENT_B_UID], active: true,
      createdAt: pastDate(100), updatedAt: pastDate(100),
    });
    await db.collection("sportsTvItems").doc("stv_grp_a").set({
      title: "Recap Privado Grupo A", summary: "Solo grupo A", contentType: "RECAP_RECORDED",
      visibility: "GROUP", groupId: "grp_a", isLiveNow: false, published: true,
      containsMinors: true, consentVerified: true, guardianVisible: false,
      createdByUid: ADMIN_UID, createdByName: "Admin", createdAt: pastDate(100), updatedAt: pastDate(100),
    });
    await db.collection("challengeParticipations").doc("cp_grp_a").set({
      challengeId: "chl_1", groupId: "grp_a", studentUid: STUDENT_A_UID,
      studentName: "Mateo", progressValue: 5, completed: false, note: "",
      updatedByUid: TEACHER_UID, updatedAt: pastDate(100),
    });
    await db.collection("invites").doc("inv_exp_p6").set({
      email: "guest.p6@club.pe", nombres: "Invitado", apellidos: "P6", role: "TEACHER",
      codeHash: VALID_HASH, status: "PENDING", createdByUid: ADMIN_UID,
      expiresAt: new Date(Date.now() - 60_000), createdAt: pastDate(1000), updatedAt: pastDate(1000),
    });
    await db.collection("izipayServerSecrets").doc("main").set({
      testPasswordEnc: "cipher", updatedAt: pastDate(100),
    });
    await db.collection("studentFees").doc("fee_a").set({
      studentUid: STUDENT_A_UID, studentName: "Mateo", month: 12, year: 2026,
      baseAmountPen: 120, discountPen: 0, finalAmountPen: 120, status: "PENDIENTE",
      dueDate: "2026-12-30", createdAt: pastDate(100), updatedAt: pastDate(100),
    });
  });

  // 1. Unauthenticated blocked across private collections
  await assertFails(unauthDb.collection("users").doc(STUDENT_A_UID).get());
  await assertFails(unauthDb.collection("studentFees").doc("fee_a").get());
  await assertFails(unauthDb.collection("izipayServerSecrets").doc("main").get());
  await assertFails(unauthDb.collection("auditLogs").get());

  // 2. Wrong role blocked from admin/teacher writes
  await assertFails(studentADb.collection("groups").doc("grp_hack").set({ name: "Hack", coachUid: STUDENT_A_UID, active: true, createdAt: serverTs(), updatedAt: serverTs() }));
  await assertFails(studentADb.collection("studentFees").doc("fee_hack").set({ studentUid: STUDENT_A_UID, finalAmountPen: 1, status: "PAGADO", createdAt: serverTs(), updatedAt: serverTs() }));

  // 3. Other-group teacher blocked from creating attendance / evaluations / challengeParticipations in grp_a
  await assertFails(otherTeacherDb.collection("attendance").doc("att_cross").set({
    sessionId: "ses_a", sessionDate: "2026-12-18", groupId: "grp_a",
    studentUid: STUDENT_A_UID, studentName: "Mateo", coachUid: otherTeacherUid,
    status: "PRESENT", recordedByUid: otherTeacherUid, createdAt: serverTs(), updatedAt: serverTs(),
  }));
  await assertFails(otherTeacherDb.collection("sportEvaluations").doc("eval_cross").set({
    studentUid: STUDENT_A_UID, studentName: "Mateo", groupId: "grp_a", coachUid: otherTeacherUid,
    periodLabel: "2026-12", evaluationDate: "2026-12-18",
    technicalScore: 10, tacticalScore: 10, physicalScore: 10, attitudeScore: 10, overallScore: 10,
    createdAt: serverTs(), updatedAt: serverTs(),
  }));
  await assertFails(otherTeacherDb.collection("challengeParticipations").doc("cp_grp_a").get());
  await assertFails(otherTeacherDb.collection("challengeParticipations").doc("cp_cross").set({
    challengeId: "chl_1", groupId: "grp_a", studentUid: STUDENT_A_UID,
    studentName: "Mateo", progressValue: 99, completed: true, note: "forged",
    updatedByUid: otherTeacherUid, updatedAt: serverTs(),
  }));

  // 3b. Assigned group teacher CAN manage own group's challengeParticipations
  await assertSucceeds(teacherDb.collection("challengeParticipations").doc("cp_grp_a").get());
  await assertSucceeds(teacherDb.collection("challengeParticipations").doc("cp_grp_a").update({
    challengeId: "chl_1", groupId: "grp_a", studentUid: STUDENT_A_UID,
    studentName: "Mateo", progressValue: 8, completed: false, note: "Avance",
    updatedByUid: TEACHER_UID, updatedAt: serverTs(),
  }));

  // 4. Cross-student reads blocked
  await assertFails(studentBDb.collection("studentFees").doc("fee_a").get());
  await assertFails(studentBDb.collection("challengeParticipations").doc("cp_grp_a").get());

  // 5. GROUP-visibility SPORTS TV video & javascript: URLs blocked
  await assertSucceeds(studentADb.collection("sportsTvItems").doc("stv_grp_a").get());
  await assertSucceeds(teacherDb.collection("sportsTvItems").doc("stv_grp_a").get());
  await assertFails(studentBDb.collection("sportsTvItems").doc("stv_grp_a").get());
  await assertFails(otherTeacherDb.collection("sportsTvItems").doc("stv_grp_a").get());
  await assertFails(adminDb.collection("sportsTvItems").doc("stv_js").set({
    title: "Enlace Inseguro", summary: "Prueba", contentType: "RECAP_RECORDED",
    visibility: "MEMBERS", groupId: "grp_a", externalUrl: "javascript:alert(1)",
    isLiveNow: false, published: false, containsMinors: false, consentVerified: true,
    createdAt: serverTs(), updatedAt: serverTs(),
  }));

  // 6. Role self-elevation & expired invite blocked
  await assertFails(studentADb.collection("users").doc(STUDENT_A_UID).update({ role: "ADMIN", updatedAt: serverTs() }));
  await assertFails(guestDb.collection("users").doc("guest_p6").update({
    role: "TEACHER", inviteId: "inv_exp_p6", accessCodeHash: VALID_HASH, updatedAt: serverTs(),
  }));

  // 7. Payment tampering & secret access blocked
  await assertFails(studentADb.collection("studentFees").doc("fee_a").update({ status: "PAGADO", updatedAt: serverTs() }));
  await assertFails(adminDb.collection("izipayServerSecrets").doc("main").get());
  await assertFails(adminDb.collection("izipayServerSecrets").doc("main").set({ hacked: true }));

  // 8. Audit log spoofing & immutability blocked
  await assertFails(studentADb.collection("auditLogs").doc("log_spoof_1").set({
    actorUid: ADMIN_UID, actorEmail: ADMIN_EMAIL, action: "UPDATE_USER_STATUS",
    entityType: "users", entityId: STUDENT_B_UID, outcome: "SUCCESS", createdAt: serverTs(),
  }));
  await assertFails(studentADb.collection("auditLogs").doc("log_spoof_2").set({
    actorUid: STUDENT_A_UID, actorEmail: "admin@fake.pe", action: "QR_CHECK_IN",
    entityType: "attendance", entityId: "att_x", outcome: "SUCCESS", createdAt: serverTs(),
  }));
  await assertFails(adminDb.collection("auditLogs").doc("log_any").delete());
  await assertFails(adminDb.collection("auditLogs").doc("log_any").update({ outcome: "TAMPERED" }));
});











test("Part 7 regression: announcements SCHEDULED leak, trainingPlans list leak, admin saveGroup batch, and full role panel queries", async () => {
  const superUid = "sup_p7";
  const superEmail = "eltails9000@gmail.com";
  const otherTeacherUid = "teacher_other_p7";
  const parentUid = "parent_p7";
  const guestUid = "guest_p7";

  const superDb = testEnv.authenticatedContext(superUid, { email: superEmail, email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "coach@club.pe", email_verified: true }).firestore();
  const otherTeacherDb = testEnv.authenticatedContext(otherTeacherUid, { email: "other@club.pe", email_verified: true }).firestore();
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "s1@club.pe", email_verified: true }).firestore();
  const parentDb = testEnv.authenticatedContext(parentUid, { email: "parent@club.pe", email_verified: true }).firestore();
  const guestDb = testEnv.authenticatedContext(guestUid, { email: "guest@club.pe", email_verified: true }).firestore();
  const serverTs = () => adminDb.app.firebase.firestore.FieldValue.serverTimestamp();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("superAdmins").doc(superUid).set({ email: superEmail });
    await db.collection("admins").doc(ADMIN_UID).set({ email: ADMIN_EMAIL });
    await db.collection("appSettings").doc("main").set({
      timezone: "America/Lima", academyName: "SAL", pushConfigured: false, emailConfigured: false,
      parentPortalEnabled: false, updatedByUid: superUid, updatedAt: pastDate(100),
    });
    await db.collection("users").doc(superUid).set({
      userId: superUid, email: superEmail, nombres: "Super", apellidos: "Admin",
      role: "SUPER_ADMIN", status: "ACTIVE", activationStatus: "ACTIVATED",
    });
    await db.collection("users").doc(ADMIN_UID).set({
      userId: ADMIN_UID, email: ADMIN_EMAIL, nombres: "Admin", apellidos: "Club",
      role: "ADMIN", status: "ACTIVE", activationStatus: "ACTIVATED",
    });
    await db.collection("users").doc(TEACHER_UID).set({
      userId: TEACHER_UID, email: "coach@club.pe", nombres: "Coach", apellidos: "Uno",
      role: "TEACHER", status: "ACTIVE", activationStatus: "ACTIVATED",
    });
    await db.collection("users").doc(otherTeacherUid).set({
      userId: otherTeacherUid, email: "other@club.pe", nombres: "Coach", apellidos: "Dos",
      role: "TEACHER", status: "ACTIVE", activationStatus: "ACTIVATED",
    });
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID, email: "s1@club.pe", nombres: "Mateo", apellidos: "A",
      role: "STUDENT", status: "ACTIVE", activationStatus: "ACTIVATED", groupId: "",
    });
    await db.collection("users").doc(parentUid).set({
      userId: parentUid, email: "parent@club.pe", nombres: "Tutor", apellidos: "P7",
      role: "PARENT", status: "ACTIVE", activationStatus: "ACTIVATED",
    });
    await db.collection("guardianLinks").doc(`gl_${parentUid}_${STUDENT_A_UID}`).set({
      guardianUid: parentUid, studentUid: STUDENT_A_UID, relationship: "Padre",
      status: "ACTIVE", createdAt: pastDate(100), updatedAt: pastDate(100),
    });
    await db.collection("groups").doc("grp_p7").set({
      name: "Cadetes P7", disciplineId: "disc_1", categoryId: "cat_1",
      coachUid: TEACHER_UID, coachName: "Coach Uno", facilityId: "fac_1", facilityName: "Coliseo",
      capacity: 20, studentUids: [STUDENT_A_UID], status: "ACTIVE",
      createdAt: pastDate(100), updatedAt: pastDate(100),
    });
    await db.collection("announcements").doc("ann_sched_p7").set({
      title: "Programado", body: "No visible aun", priority: "NORMAL", requiresAck: false,
      targetAudience: "ALL", publishStatus: "SCHEDULED", version: 1, active: true,
      createdByUid: ADMIN_UID, createdAt: pastDate(100), updatedAt: pastDate(100),
    });
    await db.collection("announcements").doc("ann_pub_p7").set({
      title: "Publicado", body: "Visible", priority: "NORMAL", requiresAck: false,
      targetAudience: "ALL", publishStatus: "PUBLISHED", version: 1, active: true,
      createdByUid: ADMIN_UID, createdAt: pastDate(100), updatedAt: pastDate(100),
    });
    await db.collection("trainingPlans").doc("tp_pub_p7").set({
      title: "Plan Aprobado", groupId: "grp_p7", coachUid: TEACHER_UID, status: "ACTIVE",
      isTemplate: false, approvalStatus: "APPROVED", createdAt: pastDate(100), updatedAt: pastDate(100),
    });
    await db.collection("trainingPlans").doc("tp_pend_p7").set({
      title: "Plan Pendiente", groupId: "grp_p7", coachUid: TEACHER_UID, status: "ACTIVE",
      isTemplate: false, approvalStatus: "PENDING_REVIEW", createdAt: pastDate(100), updatedAt: pastDate(100),
    });
    await db.collection("trainingPlans").doc("tp_tpl_p7").set({
      title: "Plantilla", groupId: "grp_p7", coachUid: TEACHER_UID, status: "ACTIVE",
      isTemplate: true, approvalStatus: "APPROVED", createdAt: pastDate(100), updatedAt: pastDate(100),
    });
    await db.collection("studentFees").doc("fee_p7").set({
      studentUid: STUDENT_A_UID, studentName: "Mateo", month: 12, year: 2026,
      originalAmountPen: 120, discountAmountPen: 0, finalAmountPen: 120,
      dueDate: "2026-12-30", status: "PENDIENTE", createdAt: pastDate(100), updatedAt: pastDate(100),
    });
  });

  // 1. Both SUPER_ADMIN and bootstrapped ADMIN can create groups atomically with auditLogs
  const adminBatch = adminDb.batch();
  adminBatch.set(adminDb.collection("groups").doc("grp_adm_p7"), {
    name: "Sub 14 P7", disciplineId: "disc_1", categoryId: "cat_1",
    coachUid: TEACHER_UID, coachName: "Coach Uno", facilityId: "fac_1", facilityName: "Coliseo",
    capacity: 18, studentUids: [STUDENT_A_UID], status: "ACTIVE", createdAt: serverTs(), updatedAt: serverTs(),
  });
  adminBatch.set(adminDb.collection("auditLogs").doc("log_adm_grp_p7"), {
    actorUid: ADMIN_UID, actorEmail: ADMIN_EMAIL, action: "CREATE_GROUP",
    entityType: "groups", entityId: "grp_adm_p7", previousSummary: "",
    newSummary: "Grupo Sub 14 P7 (ACTIVE)", outcome: "SUCCESS", createdAt: serverTs(),
  });
  await assertSucceeds(adminBatch.commit());

  const supBatch = superDb.batch();
  supBatch.set(superDb.collection("groups").doc("grp_sup_p7"), {
    name: "Sub 16 P7", disciplineId: "disc_1", categoryId: "cat_1",
    coachUid: TEACHER_UID, coachName: "Coach Uno", facilityId: "fac_1", facilityName: "Coliseo",
    capacity: 22, studentUids: [], status: "ACTIVE", createdAt: serverTs(), updatedAt: serverTs(),
  });
  supBatch.set(superDb.collection("auditLogs").doc("log_sup_grp_p7"), {
    actorUid: superUid, actorEmail: superEmail, action: "CREATE_GROUP",
    entityType: "groups", entityId: "grp_sup_p7", previousSummary: "",
    newSummary: "Grupo Sub 16 P7 (ACTIVE)", outcome: "SUCCESS", createdAt: serverTs(),
  });
  await assertSucceeds(supBatch.commit());

  // 2. Announcements: filtered PUBLISHED queries return ONLY published docs; direct get of SCHEDULED denied
  const tAnnSnap = await assertSucceeds(
    teacherDb.collection("announcements")
      .where("active", "==", true)
      .where("publishStatus", "==", "PUBLISHED")
      .where("targetAudience", "==", "ALL")
      .get()
  );
  assert.deepStrictEqual(tAnnSnap.docs.map((d) => d.id), ["ann_pub_p7"]);
  await assertFails(teacherDb.collection("announcements").doc("ann_sched_p7").get());
  await assertFails(studentADb.collection("announcements").doc("ann_sched_p7").get());

  // 3. trainingPlans: student filtered list returns ONLY APPROVED non-template plans; pending/template denied on get
  const sPlansSnap = await assertSucceeds(
    studentADb.collection("trainingPlans")
      .where("groupId", "==", "grp_p7")
      .where("status", "==", "ACTIVE")
      .where("isTemplate", "==", false)
      .where("approvalStatus", "==", "APPROVED")
      .get()
  );
  assert.deepStrictEqual(sPlansSnap.docs.map((d) => d.id), ["tp_pub_p7"]);
  await assertFails(studentADb.collection("trainingPlans").doc("tp_pend_p7").get());
  await assertFails(studentADb.collection("trainingPlans").doc("tp_tpl_p7").get());

  // 4. Other-group teacher cannot read or tamper with grp_p7 plans or student fees
  await assertFails(otherTeacherDb.collection("trainingPlans").doc("tp_pub_p7").get());
  await assertFails(teacherDb.collection("studentFees").doc("fee_p7").get());

  // 5. PARENT portal remains strictly denied while appSettings.parentPortalEnabled == false
  await assertFails(parentDb.collection("studentFees").doc("fee_p7").get());
  await assertFails(parentDb.collection("attendance").where("studentUid", "==", STUDENT_A_UID).get());

  // 6. GUEST stays blocked from private internal reads
  await assertFails(guestDb.collection("announcements").where("active", "==", true).where("publishStatus", "==", "PUBLISHED").where("targetAudience", "==", "ALL").get());
  await assertFails(guestDb.collection("groups").get());
  await assertFails(guestDb.collection("studentFees").get());
});

// ============================================================================
// USER CREATION QUOTAS & LIMITED CREATOR AUTHORIZATION MATRIX
// ============================================================================

async function seedQuotaActors({ parentPortalEnabled = false } = {}) {
  const SUPER_UID = "super_q_1";
  const PARENT_UID = "parent_q_1";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const now = pastDate(500);
    await db.collection("appSettings").doc("main").set({
      parentPortalEnabled,
      updatedAt: now,
    });
    await db.collection("superAdmins").doc(SUPER_UID).set({
      email: "eltails9000@gmail.com",
      grantedByUid: SUPER_UID,
      createdAt: now,
    });
    await db.collection("admins").doc(ADMIN_UID).set({
      email: ADMIN_EMAIL,
      grantedByUid: SUPER_UID,
      createdAt: now,
    });
    await db.collection("users").doc(SUPER_UID).set({
      userId: SUPER_UID, email: "eltails9000@gmail.com", nombres: "Administrador", apellidos: "principal",
      role: "SUPER_ADMIN", status: "ACTIVE", createdAt: now, updatedAt: now,
    });
    await db.collection("users").doc(ADMIN_UID).set({
      userId: ADMIN_UID, email: ADMIN_EMAIL, nombres: "Admin", apellidos: "Test",
      role: "ADMIN", status: "ACTIVE", createdAt: now, updatedAt: now,
    });
    await db.collection("users").doc(TEACHER_UID).set({
      userId: TEACHER_UID, email: "teacher.q@club.pe", nombres: "Coach", apellidos: "Uno",
      role: "TEACHER", status: "ACTIVE", createdAt: now, updatedAt: now,
    });
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID, email: "student.qa@club.pe", nombres: "Alumno", apellidos: "Uno",
      role: "STUDENT", status: "ACTIVE", createdAt: now, updatedAt: now,
    });
    await db.collection("users").doc(STUDENT_B_UID).set({
      userId: STUDENT_B_UID, email: "student.qb@club.pe", nombres: "Alumno", apellidos: "Dos",
      role: "STUDENT", status: "ACTIVE", createdAt: now, updatedAt: now,
    });
    await db.collection("users").doc(PARENT_UID).set({
      userId: PARENT_UID, email: "parent.q@club.pe", nombres: "Tutor", apellidos: "Uno",
      role: "PARENT", status: "ACTIVE", createdAt: now, updatedAt: now,
    });
  });
  return { SUPER_UID, PARENT_UID };
}

function futureDate(msAhead = 7 * 24 * 3600 * 1000) {
  return new Date(Date.now() + msAhead);
}

async function createLimitedInviteTx(db, creatorUid, creatorRole, inviteId, targetEmail, targetRole = "STUDENT") {
  const { FieldValue } = db.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();
  const quotaRef = db.collection("userCreationQuotas").doc(creatorUid);
  const inviteRef = db.collection("invites").doc(inviteId);
  const auditRef = db.collection("auditLogs").doc(`log_${inviteId}`);

  return db.runTransaction(async (tx) => {
    const qSnap = await tx.get(quotaRef);
    const current = qSnap.exists ? qSnap.data().currentUsers : 0;
    const next = current + 1;
    const quotaData = {
      creatorUid,
      creatorRole,
      maximumUsers: 3,
      currentUsers: next,
      remainingUsers: 3 - next,
      lastInviteId: inviteId,
      lastOperation: "RESERVE",
      createdAt: qSnap.exists ? qSnap.data().createdAt : serverTs(),
      updatedAt: serverTs(),
    };
    if (qSnap.exists) {
      tx.update(quotaRef, quotaData);
    } else {
      tx.set(quotaRef, quotaData);
    }
    tx.set(inviteRef, {
      email: targetEmail,
      nombres: "Invitado",
      apellidos: inviteId,
      role: targetRole,
      codeHash: "a".repeat(64),
      status: "PENDING",
      createdByUid: creatorUid,
      expiresAt: futureDate(),
      createdAt: serverTs(),
      updatedAt: serverTs(),
    });
    tx.set(auditRef, {
      actorUid: creatorUid,
      actorEmail: "",
      action: "CREATE_INVITE",
      entityType: "invites",
      entityId: inviteId,
      newSummary: `Invitación ${targetRole} para ${targetEmail}`,
      outcome: "SUCCESS",
      createdAt: serverTs(),
    });
  });
}

async function revokeLimitedInviteTx(db, actorUid, ownerUid, inviteId) {
  const { FieldValue } = db.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();
  const quotaRef = db.collection("userCreationQuotas").doc(ownerUid);
  const inviteRef = db.collection("invites").doc(inviteId);
  const auditRef = db.collection("auditLogs").doc(`log_rev_${inviteId}_${Date.now()}`);

  return db.runTransaction(async (tx) => {
    const invSnap = await tx.get(inviteRef);
    const qSnap = await tx.get(quotaRef);
    const current = qSnap.exists ? qSnap.data().currentUsers : 0;
    tx.update(inviteRef, { status: "REVOKED", updatedAt: serverTs() });
    if (qSnap.exists && current > 0) {
      const next = current - 1;
      tx.update(quotaRef, {
        currentUsers: next,
        remainingUsers: 3 - next,
        lastInviteId: inviteId,
        lastOperation: "RELEASE",
        updatedAt: serverTs(),
      });
    }
    tx.set(auditRef, {
      actorUid,
      actorEmail: "",
      action: "REVOKE_INVITE",
      entityType: "invites",
      entityId: inviteId,
      newSummary: `Revocada ${inviteId}`,
      outcome: "SUCCESS",
      createdAt: serverTs(),
    });
    return invSnap.data();
  });
}

test("Quota Matrix: ADMIN and SUPER_ADMIN have unlimited invite creation (>3)", async () => {
  const { SUPER_UID } = await seedQuotaActors({ parentPortalEnabled: true });
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_UID, { email: "eltails9000@gmail.com", email_verified: true }).firestore();
  const { FieldValue } = adminDb.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  for (let i = 1; i <= 5; i++) {
    await assertSucceeds(adminDb.collection("invites").doc(`inv_adm_${i}`).set({
      email: `adm.inv${i}@club.pe`, nombres: "User", apellidos: `${i}`, role: "STUDENT",
      codeHash: "c".repeat(64), status: "PENDING", createdByUid: ADMIN_UID,
      expiresAt: futureDate(), createdAt: serverTs(), updatedAt: serverTs(),
    }));
    await assertSucceeds(superDb.collection("invites").doc(`inv_sup_${i}`).set({
      email: `sup.inv${i}@club.pe`, nombres: "Staff", apellidos: `${i}`, role: i === 5 ? "ADMIN" : "TEACHER",
      codeHash: "d".repeat(64), status: "PENDING", createdByUid: SUPER_UID,
      expiresAt: futureDate(), createdAt: serverTs(), updatedAt: serverTs(),
    }));
  }

  // ADMIN still cannot create ADMIN invites
  await assertFails(adminDb.collection("invites").doc("inv_adm_escalate").set({
    email: "evil@club.pe", nombres: "Evil", apellidos: "Admin", role: "ADMIN",
    codeHash: "e".repeat(64), status: "PENDING", createdByUid: ADMIN_UID,
    expiresAt: futureDate(), createdAt: serverTs(), updatedAt: serverTs(),
  }));
});

test("Quota Matrix: TEACHER creates 3 users, 4th blocked, PENDING->CLAIMED does not double-count, PENDING->REVOKED releases 1", async () => {
  await seedQuotaActors({ parentPortalEnabled: true });
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "teacher.q@club.pe", email_verified: true }).firestore();
  const claimedUserDb = testEnv.authenticatedContext("new_student_1", { email: "t1@club.pe", email_verified: true }).firestore();
  const { FieldValue } = teacherDb.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  await assertSucceeds(createLimitedInviteTx(teacherDb, TEACHER_UID, "TEACHER", "inv_t_1", "t1@club.pe", "STUDENT"));
  await assertSucceeds(createLimitedInviteTx(teacherDb, TEACHER_UID, "TEACHER", "inv_t_2", "t2@club.pe", "PARENT"));
  await assertSucceeds(createLimitedInviteTx(teacherDb, TEACHER_UID, "TEACHER", "inv_t_3", "t3@club.pe", "STUDENT"));

  // 4th creation rejected even in atomic transaction
  await assertFails(createLimitedInviteTx(teacherDb, TEACHER_UID, "TEACHER", "inv_t_4", "t4@club.pe", "STUDENT"));

  // Teacher can list ONLY their own invites
  const ownSnap = await assertSucceeds(
    teacherDb.collection("invites").where("createdByUid", "==", TEACHER_UID).get()
  );
  assert.strictEqual(ownSnap.size, 3);

  // Claiming inv_t_1 does NOT consume a second slot (quota stays 3/3)
  await assertSucceeds(claimedUserDb.collection("invites").doc("inv_t_1").update({
    status: "CLAIMED", claimedByUid: "new_student_1", updatedAt: serverTs(),
  }));
  const qAfterClaim = await assertSucceeds(teacherDb.collection("userCreationQuotas").doc(TEACHER_UID).get());
  assert.strictEqual(qAfterClaim.data().currentUsers, 3);
  assert.strictEqual(qAfterClaim.data().remainingUsers, 0);

  // Cannot create 4th even after claim
  await assertFails(createLimitedInviteTx(teacherDb, TEACHER_UID, "TEACHER", "inv_t_4b", "t4b@club.pe", "STUDENT"));

  // Regenerating code on PENDING invite keeps quota at 3/3
  await assertSucceeds(teacherDb.collection("invites").doc("inv_t_2").update({
    codeHash: "f".repeat(64), expiresAt: futureDate(), updatedAt: serverTs(),
  }));
  const qAfterRegen = await assertSucceeds(teacherDb.collection("userCreationQuotas").doc(TEACHER_UID).get());
  assert.strictEqual(qAfterRegen.data().currentUsers, 3);

  // Revoking PENDING inv_t_3 releases 1 slot (3 -> 2)
  await assertSucceeds(revokeLimitedInviteTx(teacherDb, TEACHER_UID, TEACHER_UID, "inv_t_3"));
  const qAfterRevoke = await assertSucceeds(teacherDb.collection("userCreationQuotas").doc(TEACHER_UID).get());
  assert.strictEqual(qAfterRevoke.data().currentUsers, 2);
  assert.strictEqual(qAfterRevoke.data().remainingUsers, 1);

  // Double-revoke is DENIED (already REVOKED, not PENDING)
  await assertFails(revokeLimitedInviteTx(teacherDb, TEACHER_UID, TEACHER_UID, "inv_t_3"));

  // Now teacher can create 1 replacement invite (2 -> 3), then blocked again
  await assertSucceeds(createLimitedInviteTx(teacherDb, TEACHER_UID, "TEACHER", "inv_t_5", "t5@club.pe", "STUDENT"));
  await assertFails(createLimitedInviteTx(teacherDb, TEACHER_UID, "TEACHER", "inv_t_6", "t6@club.pe", "STUDENT"));
});

test("Quota Matrix: STUDENT creates 3, PARENT respects parentPortalEnabled flag, cross-creator isolation and anti-tampering", async () => {
  const { PARENT_UID } = await seedQuotaActors({ parentPortalEnabled: false });
  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID, { email: "student.qa@club.pe", email_verified: true }).firestore();
  const studentBDb = testEnv.authenticatedContext(STUDENT_B_UID, { email: "student.qb@club.pe", email_verified: true }).firestore();
  const parentDb = testEnv.authenticatedContext(PARENT_UID, { email: "parent.q@club.pe", email_verified: true }).firestore();
  const { FieldValue } = studentADb.app.firebase.firestore;
  const serverTs = () => FieldValue.serverTimestamp();

  // PARENT is DENIED while parentPortalEnabled == false
  await assertFails(createLimitedInviteTx(parentDb, PARENT_UID, "PARENT", "inv_p_off", "poff@club.pe", "STUDENT"));
  // STUDENT cannot create PARENT while parentPortalEnabled == false
  await assertFails(createLimitedInviteTx(studentADb, STUDENT_A_UID, "STUDENT", "inv_s_poff", "spoff@club.pe", "PARENT"));

  // STUDENT creates 3 STUDENT invites; 4th denied
  await assertSucceeds(createLimitedInviteTx(studentADb, STUDENT_A_UID, "STUDENT", "inv_s_1", "s1@club.pe", "STUDENT"));
  await assertSucceeds(createLimitedInviteTx(studentADb, STUDENT_A_UID, "STUDENT", "inv_s_2", "s2@club.pe", "STUDENT"));
  await assertSucceeds(createLimitedInviteTx(studentADb, STUDENT_A_UID, "STUDENT", "inv_s_3", "s3@club.pe", "STUDENT"));
  await assertFails(createLimitedInviteTx(studentADb, STUDENT_A_UID, "STUDENT", "inv_s_4", "s4@club.pe", "STUDENT"));

  // Cross-creator read/revoke denied
  await assertFails(studentBDb.collection("invites").doc("inv_s_1").get());
  await assertFails(revokeLimitedInviteTx(studentBDb, STUDENT_B_UID, STUDENT_A_UID, "inv_s_1"));

  // Direct standalone counter tampering denied
  await assertFails(studentADb.collection("userCreationQuotas").doc(STUDENT_A_UID).update({
    currentUsers: 0, remainingUsers: 3, lastOperation: "RELEASE", lastInviteId: "fake_inv", updatedAt: serverTs(),
  }));
  await assertFails(studentADb.collection("userCreationQuotas").doc(STUDENT_A_UID).delete());

  // Privilege escalation denied (cannot invite TEACHER/ADMIN/SUPER_ADMIN)
  await assertFails(createLimitedInviteTx(studentBDb, STUDENT_B_UID, "STUDENT", "inv_esc_t", "et@club.pe", "TEACHER"));
  await assertFails(createLimitedInviteTx(studentBDb, STUDENT_B_UID, "STUDENT", "inv_esc_a", "ea@club.pe", "ADMIN"));
  await assertFails(createLimitedInviteTx(studentBDb, STUDENT_B_UID, "STUDENT", "inv_esc_s", "es@club.pe", "SUPER_ADMIN"));

  // Spoofed creatorRole in quota doc denied
  await assertFails(createLimitedInviteTx(studentBDb, STUDENT_B_UID, "ADMIN", "inv_spoof_role", "sr@club.pe", "STUDENT"));

  // Enable parentPortalEnabled -> PARENT can now create 3 (STUDENT/PARENT), 4th denied
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("appSettings").doc("main").update({ parentPortalEnabled: true });
  });
  await assertSucceeds(createLimitedInviteTx(parentDb, PARENT_UID, "PARENT", "inv_p_1", "p1@club.pe", "STUDENT"));
  await assertSucceeds(createLimitedInviteTx(parentDb, PARENT_UID, "PARENT", "inv_p_2", "p2@club.pe", "PARENT"));
  await assertSucceeds(createLimitedInviteTx(parentDb, PARENT_UID, "PARENT", "inv_p_3", "p3@club.pe", "STUDENT"));
  await assertFails(createLimitedInviteTx(parentDb, PARENT_UID, "PARENT", "inv_p_4", "p4@club.pe", "STUDENT"));
});

test("Quota Matrix: concurrent transactions cannot exceed global limit of 3", async () => {
  await seedQuotaActors({ parentPortalEnabled: true });
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID, { email: "teacher.q@club.pe", email_verified: true }).firestore();

  // Pre-fill 2 slots
  await assertSucceeds(createLimitedInviteTx(teacherDb, TEACHER_UID, "TEACHER", "inv_c_1", "c1@club.pe", "STUDENT"));
  await assertSucceeds(createLimitedInviteTx(teacherDb, TEACHER_UID, "TEACHER", "inv_c_2", "c2@club.pe", "STUDENT"));

  // Fire 2 simultaneous creations competing for slot 3
  const results = await Promise.allSettled([
    createLimitedInviteTx(teacherDb, TEACHER_UID, "TEACHER", "inv_c_race_a", "race.a@club.pe", "STUDENT"),
    createLimitedInviteTx(teacherDb, TEACHER_UID, "TEACHER", "inv_c_race_b", "race.b@club.pe", "STUDENT"),
  ]);

  const fulfilled = results.filter((r) => r.status === "fulfilled").length;
  const rejected = results.filter((r) => r.status === "rejected").length;
  assert.strictEqual(fulfilled, 1, `Expected exactly 1 concurrent winner, got ${fulfilled}`);
  assert.strictEqual(rejected, 1, `Expected exactly 1 concurrent rejection, got ${rejected}`);

  const qSnap = await teacherDb.collection("userCreationQuotas").doc(TEACHER_UID).get();
  assert.strictEqual(qSnap.data().currentUsers, 3);
  assert.strictEqual(qSnap.data().remainingUsers, 0);
});

test("Institutional RBAC: Reviews moderation, submission, and public approved visibility", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const fs = ctx.firestore();
    await fs.collection("users").doc("admin_inst").set({
      userId: "admin_inst", email: "admin@club.pe", role: "ADMIN", status: "ACTIVE", nombres: "Admin", apellidos: "Inst", createdAt: pastDate(), updatedAt: pastDate()
    });
    await fs.collection("admins").doc("admin_inst").set({
      email: "admin@club.pe", grantedByUid: "super", createdAt: pastDate()
    });
    await fs.collection("users").doc("student_inst").set({
      userId: "student_inst", email: "student@club.pe", role: "STUDENT", status: "ACTIVE", nombres: "Estudiante", apellidos: "Inst", createdAt: pastDate(), updatedAt: pastDate()
    });
  });

  const adminDb = testEnv.authenticatedContext("admin_inst", { email: "admin@club.pe", email_verified: true }).firestore();
  const studentDb = testEnv.authenticatedContext("student_inst", { email: "student@club.pe", email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const batch = studentDb.batch();
  batch.set(studentDb.collection("reviews").doc("rev_1"), {
    authorUid: "student_inst",
    authorName: "student",
    authorRole: "STUDENT",
    rating: 5,
    title: "Excelente academia",
    comment: "Muy buenos entrenamientos deportivos",
    status: "PENDING_MODERATION",
    moderationReason: "",
    moderatedByUid: "",
    moderatedByName: "",
    deleteRequested: false,
    createdAt: pastDate(),
    updatedAt: pastDate(),
  });
  batch.set(studentDb.collection("auditLogs").doc("log_rev_1"), {
    actorUid: "student_inst",
    actorEmail: "student@club.pe",
    action: "PUBLISH_REVIEW",
    entityType: "reviews",
    entityId: "rev_1",
    outcome: "Reseña publicada para moderación",
    createdAt: pastDate(),
  });
  await assertSucceeds(batch.commit());

  await assertFails(unauthDb.collection("reviews").doc("rev_1").get());
  await assertSucceeds(studentDb.collection("reviews").doc("rev_1").get());

  const adminBatch = adminDb.batch();
  adminBatch.update(adminDb.collection("reviews").doc("rev_1"), {
    status: "APPROVED",
    moderationReason: "Aprobada por admin",
    moderatedByUid: "admin_inst",
    moderatedByName: "Admin",
    updatedAt: pastDate(),
  });
  adminBatch.set(adminDb.collection("auditLogs").doc("log_mod_rev_1"), {
    actorUid: "admin_inst",
    actorEmail: "admin@club.pe",
    action: "MODERATE_REVIEW",
    entityType: "reviews",
    entityId: "rev_1",
    outcome: "Estado: APPROVED",
    createdAt: pastDate(),
  });
  await assertSucceeds(adminBatch.commit());

  await assertSucceeds(unauthDb.collection("reviews").doc("rev_1").get());
});

test("Institutional RBAC: Complaints user ownership & admin resolution", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const fs = ctx.firestore();
    await fs.collection("users").doc("admin_inst").set({
      userId: "admin_inst", email: "admin@club.pe", role: "ADMIN", status: "ACTIVE", nombres: "Admin", apellidos: "Inst", createdAt: pastDate(), updatedAt: pastDate()
    });
    await fs.collection("admins").doc("admin_inst").set({
      email: "admin@club.pe", grantedByUid: "super", createdAt: pastDate()
    });
    await fs.collection("users").doc("user_a").set({
      userId: "user_a", email: "usera@club.pe", role: "PARENT", status: "ACTIVE", nombres: "Padre", apellidos: "A", createdAt: pastDate(), updatedAt: pastDate()
    });
    await fs.collection("users").doc("user_b").set({
      userId: "user_b", email: "userb@club.pe", role: "PARENT", status: "ACTIVE", nombres: "Padre", apellidos: "B", createdAt: pastDate(), updatedAt: pastDate()
    });
  });

  const adminDb = testEnv.authenticatedContext("admin_inst", { email: "admin@club.pe", email_verified: true }).firestore();
  const userADb = testEnv.authenticatedContext("user_a", { email: "usera@club.pe", email_verified: true }).firestore();
  const userBDb = testEnv.authenticatedContext("user_b", { email: "userb@club.pe", email_verified: true }).firestore();

  const batch = userADb.batch();
  batch.set(userADb.collection("complaints").doc("cmp_1"), {
    trackingCode: "SAL-REC-123456",
    authorUid: "user_a",
    authorName: "Padre A",
    contactMedium: "usera@club.pe",
    complaintType: "CLAIM",
    incidentDate: "2026-12-15",
    relatedService: "Entrenamiento básquet",
    problemDescription: "Disconformidad con el cambio de cancha sin aviso",
    requestedSolution: "Aviso previo de 24 horas",
    status: "RECEIVED",
    assignedAdminUid: "",
    assignedAdminName: "",
    internalNotes: "",
    officialResponse: "",
    createdAt: pastDate(),
    updatedAt: pastDate(),
  });
  batch.set(userADb.collection("auditLogs").doc("log_cmp_1"), {
    actorUid: "user_a",
    actorEmail: "usera@club.pe",
    action: "SUBMIT_COMPLAINT",
    entityType: "complaints",
    entityId: "cmp_1",
    outcome: "Código: SAL-REC-123456",
    createdAt: pastDate(),
  });
  await assertSucceeds(batch.commit());

  await assertSucceeds(userADb.collection("complaints").doc("cmp_1").get());
  await assertFails(userBDb.collection("complaints").doc("cmp_1").get());

  const adminBatch = adminDb.batch();
  adminBatch.update(adminDb.collection("complaints").doc("cmp_1"), {
    status: "ANSWERED",
    internalNotes: "Revisado con profesor de básquet",
    officialResponse: "Se ha establecido el protocolo de 24h de aviso previo.",
    assignedAdminUid: "admin_inst",
    assignedAdminName: "Admin",
    updatedAt: pastDate(),
  });
  adminBatch.set(adminDb.collection("auditLogs").doc("log_admin_cmp_1"), {
    actorUid: "admin_inst",
    actorEmail: "admin@club.pe",
    action: "UPDATE_COMPLAINT",
    entityType: "complaints",
    entityId: "cmp_1",
    outcome: "Estado: ANSWERED",
    createdAt: pastDate(),
  });
  await assertSucceeds(adminBatch.commit());
});

test("Institutional RBAC: Privacy Requests user ownership & admin handling", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const fs = ctx.firestore();
    await fs.collection("users").doc("admin_inst").set({
      userId: "admin_inst", email: "admin@club.pe", role: "ADMIN", status: "ACTIVE", nombres: "Admin", apellidos: "Inst", createdAt: pastDate(), updatedAt: pastDate()
    });
    await fs.collection("admins").doc("admin_inst").set({
      email: "admin@club.pe", grantedByUid: "super", createdAt: pastDate()
    });
    await fs.collection("users").doc("user_p").set({
      userId: "user_p", email: "userp@club.pe", role: "STUDENT", status: "ACTIVE", nombres: "Alumno", apellidos: "P", createdAt: pastDate(), updatedAt: pastDate()
    });
  });

  const adminDb = testEnv.authenticatedContext("admin_inst", { email: "admin@club.pe", email_verified: true }).firestore();
  const userPDb = testEnv.authenticatedContext("user_p", { email: "userp@club.pe", email_verified: true }).firestore();

  const batch = userPDb.batch();
  batch.set(userPDb.collection("privacyRequests").doc("prv_1"), {
    trackingCode: "SAL-PRV-999888",
    userUid: "user_p",
    userEmail: "userp@club.pe",
    userName: "Alumno P",
    userRole: "STUDENT",
    requestType: "DELETE_DATA",
    status: "PENDING",
    details: "Solicito eliminar mis fotos secundarias",
    adminNotes: "",
    handledByUid: "",
    handledByName: "",
    createdAt: pastDate(),
    updatedAt: pastDate(),
  });
  batch.set(userPDb.collection("auditLogs").doc("log_prv_1"), {
    actorUid: "user_p",
    actorEmail: "userp@club.pe",
    action: "SUBMIT_PRIVACY_REQUEST",
    entityType: "privacyRequests",
    entityId: "prv_1",
    outcome: "Tipo: DELETE_DATA",
    createdAt: pastDate(),
  });
  await assertSucceeds(batch.commit());

  await assertSucceeds(userPDb.collection("privacyRequests").doc("prv_1").get());

  const adminBatch = adminDb.batch();
  adminBatch.update(adminDb.collection("privacyRequests").doc("prv_1"), {
    status: "COMPLETED",
    adminNotes: "Datos depurados de acuerdo a ley de protección de datos",
    handledByUid: "admin_inst",
    handledByName: "Admin",
    updatedAt: pastDate(),
  });
  adminBatch.set(adminDb.collection("auditLogs").doc("log_admin_prv_1"), {
    actorUid: "admin_inst",
    actorEmail: "admin@club.pe",
    action: "UPDATE_PRIVACY_REQUEST",
    entityType: "privacyRequests",
    entityId: "prv_1",
    outcome: "Estado: COMPLETED",
    createdAt: pastDate(),
  });
  await assertSucceeds(adminBatch.commit());
});

// ============================================================================
// PHASE 7 — DEFINITIVE RBAC, CASE-INSENSITIVITY, SCOPED MISSING-DOC GETS &
//           6-ROLE POSITIVE/NEGATIVE SECURITY MATRIX
// ============================================================================

test("Phase 7 (RC-1 & RC-1b): Missing websiteContent/main allows signed-in get; missing non-main and adminAccessCodes get stay denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc("stu_p7").set({
      userId: "stu_p7",
      email: "stu.p7@club.pe",
      nombres: "Ana",
      apellidos: "Rios",
      role: "STUDENT",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("users").doc("adm_p7").set({
      userId: "adm_p7",
      email: "adm.p7@club.pe",
      nombres: "Luis",
      apellidos: "Paz",
      role: "ADMIN",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("admins").doc("adm_p7").set({
      email: "adm.p7@club.pe",
      grantedByUid: "super_root",
      createdAt: pastDate(5000),
    });
    await db.collection("adminAccessCodes").doc("code_other").set({
      email: "other.admin@club.pe",
      codeHash: "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
      requireOnLogin: true,
      lockedBySuperAdmin: false,
      updatedByUid: "super_root",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
  });

  const stuDb = testEnv.authenticatedContext("stu_p7", { email: "stu.p7@club.pe", email_verified: true }).firestore();
  const admDb = testEnv.authenticatedContext("adm_p7", { email: "adm.p7@club.pe", email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  // RC-1: signed-in student reading missing websiteContent/main succeeds (returns non-existent snapshot)
  await assertSucceeds(stuDb.collection("websiteContent").doc("main").get());
  // Non-main missing doc and unauthenticated reads remain denied
  await assertFails(stuDb.collection("websiteContent").doc("draft_secret").get());
  await assertFails(unauthDb.collection("websiteContent").doc("main").get());

  // RC-1b: scoped email query succeeds even when empty; blind get on missing doc or other admin code stays denied
  await assertSucceeds(admDb.collection("adminAccessCodes").where("email", "==", "adm.p7@club.pe").limit(1).get());
  await assertFails(admDb.collection("adminAccessCodes").doc("admin_nonexistent").get());
  await assertFails(admDb.collection("adminAccessCodes").doc("code_other").get());
  await assertFails(stuDb.collection("adminAccessCodes").where("email", "==", "other.admin@club.pe").get());
});

test("Phase 7 (RC-2 & RC-4): Unverified SUPER_ADMIN email blocked; verified active ADMIN via users.role works; suspended/self-escalated ADMIN blocked", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc("adm_nodoc").set({
      userId: "adm_nodoc",
      email: "adm.nodoc@club.pe",
      nombres: "Carla",
      apellidos: "Diaz",
      role: "ADMIN",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("users").doc("adm_susp").set({
      userId: "adm_susp",
      email: "adm.susp@club.pe",
      nombres: "Mario",
      apellidos: "Cruz",
      role: "ADMIN",
      status: "SUSPENDED",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
  });

  // RC-2: unverified eltails9000 without claim or superAdmins doc cannot list users or create superAdmins
  const saUnverDb = testEnv.authenticatedContext("sa_unver", { email: "eltails9000@gmail.com", email_verified: false }).firestore();
  await assertFails(saUnverDb.collection("users").get());
  await assertFails(saUnverDb.collection("auditLogs").get());

  // RC-4: verified active ADMIN with users.role == 'ADMIN' (without admins/{uid} doc) can list users & auditLogs
  const admNoDocDb = testEnv.authenticatedContext("adm_nodoc", { email: "adm.nodoc@club.pe", email_verified: true }).firestore();
  await assertSucceeds(admNoDocDb.collection("users").get());
  await assertSucceeds(admNoDocDb.collection("auditLogs").get());

  // Unverified or suspended ADMIN stays blocked
  const admNoDocUnverDb = testEnv.authenticatedContext("adm_nodoc", { email: "adm.nodoc@club.pe", email_verified: false }).firestore();
  const admSuspDb = testEnv.authenticatedContext("adm_susp", { email: "adm.susp@club.pe", email_verified: true }).firestore();
  await assertFails(admNoDocUnverDb.collection("users").get());
  await assertFails(admSuspDb.collection("users").get());

  // Non-admin user cannot self-create with role == 'ADMIN'
  const attackerDb = testEnv.authenticatedContext("atk_1", { email: "atk@club.pe", email_verified: true }).firestore();
  await assertFails(attackerDb.collection("users").doc("atk_1").set({
    userId: "atk_1",
    email: "atk@club.pe",
    nombres: "Bad",
    apellidos: "Actor",
    role: "ADMIN",
    status: "ACTIVE",
    createdAt: pastDate(2000),
    updatedAt: pastDate(2000),
  }));
});

test("Phase 7 (RC-3 & RC-5): Mixed-case token emails work for SUPER_ADMIN, invites, and auditLogs; unverified invite list stays denied", async () => {
  const hash = "1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc("t_mix").set({
      userId: "t_mix",
      email: "t1@sal.test",
      nombres: "Profe",
      apellidos: "Mix",
      role: "TEACHER",
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("invites").doc("inv_mix_1").set({
      email: "newuser@sal.test",
      nombres: "Nuevo",
      apellidos: "Jugador",
      role: "STUDENT",
      codeHash: hash,
      status: "PENDING",
      createdByUid: "sa_mix",
      expiresAt: new Date(Date.now() + 86400000),
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
  });

  // RC-5a: mixed-case SUPER_ADMIN verified email succeeds
  const saMixDb = testEnv.authenticatedContext("sa_mix", { email: "ElTails9000@Gmail.com", email_verified: true }).firestore();
  await assertSucceeds(saMixDb.collection("users").get());

  // RC-3: unverified user cannot list invites
  const newUnverDb = testEnv.authenticatedContext("u_new_1", { email: "newuser@sal.test", email_verified: false }).firestore();
  await assertFails(newUnverDb.collection("invites").where("email", "==", "newuser@sal.test").get());

  // RC-5b: mixed-case verified invitee can get and list their lowercase invite (exact token email equality fails without .lower())
  const newMixDb = testEnv.authenticatedContext("u_new_1", { email: "NewUser@Sal.Test", email_verified: true }).firestore();
  await assertSucceeds(newMixDb.collection("invites").doc("inv_mix_1").get());
  await assertSucceeds(newMixDb.collection("invites").where("email", "==", "newuser@sal.test").get());

  // Another user still cannot read someone else's invite
  const otherDb = testEnv.authenticatedContext("u_other", { email: "other@sal.test", email_verified: true }).firestore();
  await assertFails(otherDb.collection("invites").doc("inv_mix_1").get());

  // RC-5c: mixed-case teacher token email writing lowercase actorEmail to auditLogs succeeds
  const tMixDb = testEnv.authenticatedContext("t_mix", { email: "T1@SAL.TEST", email_verified: true }).firestore();
  await assertSucceeds(tMixDb.collection("auditLogs").doc("log_mix_1").set({
    actorUid: "t_mix",
    actorEmail: "t1@sal.test",
    action: "RECORD_ATTENDANCE",
    entityType: "attendance",
    entityId: "att_1",
    outcome: "SUCCESS",
    createdAt: pastDate(2000),
  }));

  // Audit logs remain strictly append-only (update/delete forbidden even for SUPER_ADMIN) and unreadable to teacher
  await assertFails(tMixDb.collection("auditLogs").get());
  await assertFails(saMixDb.collection("auditLogs").doc("log_mix_1").update({ outcome: "TAMPERED" }));
  await assertFails(saMixDb.collection("auditLogs").doc("log_mix_1").delete());
  // Forged actorUid is rejected
  await assertFails(tMixDb.collection("auditLogs").doc("log_forge").set({
    actorUid: "someone_else",
    actorEmail: "t1@sal.test",
    action: "RECORD_ATTENDANCE",
    entityType: "attendance",
    entityId: "att_2",
    outcome: "SUCCESS",
    createdAt: pastDate(2000),
  }));
});

test("Phase 7 (RC-7, RC-9, RC-11 & reviews): Scoped missing-doc gets, userNotifications recipientUid, parent isolation, and empty reviews list", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("appSettings").doc("main").set({
      timezone: "America/Lima",
      academyName: "SAL",
      pushConfigured: false,
      emailConfigured: false,
      parentPortalEnabled: true,
      updatedByUid: "sa_p7",
      updatedAt: pastDate(5000),
    });
    const seedUser = (uid, email, role) =>
      db.collection("users").doc(uid).set({
        userId: uid,
        email,
        nombres: uid,
        apellidos: "Test",
        role,
        status: "ACTIVE",
        createdAt: pastDate(5000),
        updatedAt: pastDate(5000),
      });
    await seedUser("t_p7", "t.p7@club.pe", "TEACHER");
    await seedUser("t_other", "t.other@club.pe", "TEACHER");
    await seedUser("s_p7", "s.p7@club.pe", "STUDENT");
    await seedUser("s_other", "s.other@club.pe", "STUDENT");
    await seedUser("p_p7", "p.p7@club.pe", "PARENT");
    await seedUser("g_p7", "g.p7@club.pe", "GUEST");

    await db.collection("groups").doc("grp_other").set({
      name: "Sub 17",
      coachUid: "t_other",
      studentUids: ["s_other"],
      status: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("announcements").doc("ann_other_draft").set({
      title: "Interno",
      body: "Solo grupo otro",
      priority: "NORMAL",
      requiresAck: false,
      targetAudience: "GROUP",
      targetGroupId: "grp_other",
      targetUids: ["s_other", "t_other"],
      publishStatus: "PUBLISHED",
      version: 1,
      active: true,
      createdByUid: "t_other",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
    await db.collection("studentAchievements").doc("ach_other_priv").set({
      studentUid: "s_other",
      studentName: "Otro",
      groupId: "grp_other",
      disciplineId: "d1",
      title: "Privado",
      description: "Pendiente",
      category: "ATTENDANCE",
      periodLabel: "2026",
      awardedByUid: "t_other",
      awardedByName: "Otro Coach",
      awardedDate: "2026-05-01",
      badgeTier: "GOLD",
      approvalStatus: "PENDING",
      published: false,
      hallOfFame: false,
      createdAt: pastDate(5000),
    });
    await db.collection("attendanceQrTokens").doc("qr_other_grp").set({
      tokenId: "qr_other_grp",
      sessionId: "ses_1",
      sessionDate: "2026-05-01",
      groupId: "grp_other",
      coachUid: "t_other",
      ttlMinutes: 10,
      expiresAt: new Date(Date.now() + 600000),
      revoked: false,
      createdAt: pastDate(1000),
    });
    await db.collection("guardianLinks").doc("gl_p_p7_s_p7").set({
      guardianUid: "p_p7",
      studentUid: "s_p7",
      status: "ACTIVE",
      relationship: "PADRE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    });
  });

  const tDb = testEnv.authenticatedContext("t_p7", { email: "t.p7@club.pe", email_verified: true }).firestore();
  const sDb = testEnv.authenticatedContext("s_p7", { email: "s.p7@club.pe", email_verified: true }).firestore();
  const pDb = testEnv.authenticatedContext("p_p7", { email: "p.p7@club.pe", email_verified: true }).firestore();
  const gDb = testEnv.authenticatedContext("g_p7", { email: "g.p7@club.pe", email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  // RC-11: missing deterministic docs succeed for idempotent tx.get / QR scan; existing unrelated docs stay DENIED
  await assertSucceeds(tDb.collection("announcements").doc("ann_missing_idemp").get());
  await assertFails(tDb.collection("announcements").doc("ann_other_draft").get());
  await assertSucceeds(tDb.collection("studentAchievements").doc("ach_missing_idemp").get());
  await assertFails(tDb.collection("studentAchievements").doc("ach_other_priv").get());
  await assertSucceeds(sDb.collection("attendanceQrTokens").doc("qr_missing_xyz").get());
  await assertFails(sDb.collection("attendanceQrTokens").doc("qr_other_grp").get());

  // RC-9: userNotifications uses recipientUid (succeeds); wrong field userId or cross-user or unfiltered fails
  await assertSucceeds(sDb.collection("userNotifications").where("recipientUid", "==", "s_p7").get());
  await assertSucceeds(tDb.collection("userNotifications").where("recipientUid", "==", "t_p7").get());
  await assertSucceeds(pDb.collection("userNotifications").where("recipientUid", "==", "p_p7").get());
  await assertFails(sDb.collection("userNotifications").where("userId", "==", "s_p7").get());
  await assertFails(sDb.collection("userNotifications").where("recipientUid", "==", "s_other").get());
  await assertFails(sDb.collection("userNotifications").get());

  // RC-7: parent array-contains on classSessions/playerRankings stays strictly denied; scoped studentFees succeeds for linked child only
  await assertFails(pDb.collection("classSessions").where("participantUids", "array-contains", "s_p7").get());
  await assertFails(pDb.collection("playerRankings").where("participantUids", "array-contains", "s_p7").get());
  await assertSucceeds(pDb.collection("studentFees").where("studentUid", "==", "s_p7").get());
  await assertFails(pDb.collection("studentFees").where("studentUid", "==", "s_other").get());

  // GUEST isolation across restricted collections
  await assertFails(gDb.collection("users").get());
  await assertFails(gDb.collection("students").get());
  await assertFails(gDb.collection("groups").get());
  await assertFails(gDb.collection("studentFees").get());
  await assertFails(gDb.collection("auditLogs").get());

  // Clean reviews list rule: empty APPROVED filter succeeds unauthenticated; unfiltered list denied
  await assertSucceeds(unauthDb.collection("reviews").where("status", "==", "APPROVED").get());
  await assertFails(unauthDb.collection("reviews").get());
});

// ============================================================================
// PHASE 8 — DEFINITIVE FIRESTORE SECURITY, RBAC, ATTENDANCE & NULL-GUARD TESTS
// ============================================================================

async function seedPhase8Base() {
  const SA_EMAIL = "eltails9000@gmail.com";
  const SA_UID = "p8_sa";
  const SA_CLAIM_UID = "p8_sa_claim";
  const SA_DOC_UID = "p8_sa_doc";
  const ADM_A_UID = "p8_admin_a";
  const ADM_B_UID = "p8_admin_b";
  const BOOT_UID = "p8_boot";
  const T1_UID = "p8_t1";
  const T2_UID = "p8_t2";
  const S1_UID = "p8_s1";
  const S2_UID = "p8_s2";
  const P1_UID = "p8_p1";
  const G1_UID = "p8_g1";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const mkUser = (uid, email, role, status = "ACTIVE", extra = {}) => ({
      userId: uid,
      email,
      nombres: "Nombre",
      apellidos: uid,
      role,
      status,
      createdAt: pastDate(20000),
      updatedAt: pastDate(20000),
      ...extra,
    });
    await db.collection("users").doc(SA_UID).set(mkUser(SA_UID, SA_EMAIL, "SUPER_ADMIN", "ACTIVE"));
    await db.collection("superAdmins").doc(SA_UID).set({ email: SA_EMAIL, grantedByUid: SA_UID, createdAt: pastDate(20000) });
    await db.collection("users").doc(ADM_A_UID).set(mkUser(ADM_A_UID, "admin.a@club.pe", "ADMIN", "ACTIVE"));
    await db.collection("admins").doc(ADM_A_UID).set({ email: "admin.a@club.pe", grantedByUid: SA_UID, createdAt: pastDate(20000) });
    await db.collection("users").doc(ADM_B_UID).set(mkUser(ADM_B_UID, "admin.b@club.pe", "ADMIN", "ACTIVE"));
    await db.collection("admins").doc(ADM_B_UID).set({ email: "admin.b@club.pe", grantedByUid: SA_UID, createdAt: pastDate(20000) });
    await db.collection("users").doc(T1_UID).set(mkUser(T1_UID, "t1@club.pe", "TEACHER", "ACTIVE"));
    await db.collection("users").doc(T2_UID).set(mkUser(T2_UID, "t2@club.pe", "TEACHER", "ACTIVE"));
    await db.collection("users").doc(S1_UID).set(mkUser(S1_UID, "s1@club.pe", "STUDENT", "ACTIVE", { groupId: "p8_g1" }));
    await db.collection("users").doc(S2_UID).set(mkUser(S2_UID, "s2@club.pe", "STUDENT", "ACTIVE", { groupId: "p8_g2" }));
    await db.collection("users").doc(P1_UID).set(mkUser(P1_UID, "p1@club.pe", "PARENT", "ACTIVE"));
    await db.collection("users").doc(G1_UID).set(mkUser(G1_UID, "g1@club.pe", "GUEST", "ACTIVE"));

    await db.collection("groups").doc("p8_g1").set({
      name: "Grupo Uno",
      disciplineId: "d1",
      categoryId: "c1",
      coachUid: T1_UID,
      coachName: "Profe Uno",
      facilityId: "f1",
      facilityName: "Coliseo",
      capacity: 20,
      studentUids: [S1_UID],
      status: "ACTIVE",
      createdAt: pastDate(15000),
      updatedAt: pastDate(15000),
    });
    await db.collection("groups").doc("p8_g2").set({
      name: "Grupo Dos",
      disciplineId: "d1",
      categoryId: "c1",
      coachUid: T2_UID,
      coachName: "Profe Dos",
      facilityId: "f1",
      facilityName: "Coliseo",
      capacity: 20,
      studentUids: [S2_UID],
      status: "ACTIVE",
      createdAt: pastDate(15000),
      updatedAt: pastDate(15000),
    });
    await db.collection("classSessions").doc("p8_ses1").set({
      sessionDate: "2026-12-19",
      startMinutes: 960,
      endMinutes: 1020,
      groupId: "p8_g1",
      groupName: "Grupo Uno",
      coachUid: T1_UID,
      coachName: "Profe Uno",
      facilityId: "f1",
      facilityName: "Coliseo",
      status: "SCHEDULED",
      participantUids: [S1_UID],
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
    await db.collection("appSettings").doc("main").set({
      timezone: "America/Lima",
      academyName: "Sports Athletic Lambayeque",
      pushConfigured: false,
      emailConfigured: false,
      maintenanceEnabled: false,
      parentPortalEnabled: false,
      updatedByUid: SA_UID,
      updatedAt: pastDate(10000),
    });
    await db.collection("appSettings").doc("internal").set({
      timezone: "America/Lima",
      academyName: "Internal",
      pushConfigured: false,
      emailConfigured: false,
      updatedByUid: SA_UID,
      updatedAt: pastDate(10000),
    });
  });

  return { SA_EMAIL, SA_UID, SA_CLAIM_UID, SA_DOC_UID, ADM_A_UID, ADM_B_UID, BOOT_UID, T1_UID, T2_UID, S1_UID, S2_UID, P1_UID, G1_UID };
}

test("Phase 8.1: Attendance transaction succeeds when BOTH qrRef and legacyRef are missing", async () => {
  const { T1_UID, S1_UID } = await seedPhase8Base();
  const t1Db = testEnv.authenticatedContext(T1_UID, { email: "t1@club.pe", email_verified: true }).firestore();
  const qrRef = t1Db.collection("attendance").doc(`att_p8_ses1_${S1_UID}`);
  const legacyRef = t1Db.collection("attendance").doc(`p8_ses1_${S1_UID}`);
  const auditRef = t1Db.collection("auditLogs").doc("p8_log_att_1");

  await assertSucceeds(
    t1Db.runTransaction(async (tx) => {
      const qrSnap = await tx.get(qrRef);
      const legSnap = await tx.get(legacyRef);
      assert.strictEqual(qrSnap.exists, false);
      assert.strictEqual(legSnap.exists, false);
      tx.set(legacyRef, {
        sessionId: "p8_ses1",
        sessionDate: "2026-12-19",
        groupId: "p8_g1",
        studentUid: S1_UID,
        studentName: "Alumno Uno",
        coachUid: T1_UID,
        status: "PRESENT",
        recordedByUid: T1_UID,
        checkInSource: "MANUAL",
        createdAt: pastDate(500),
        updatedAt: pastDate(500),
      });
      tx.set(auditRef, {
        actorUid: T1_UID,
        actorEmail: "t1@club.pe",
        action: "RECORD_ATTENDANCE",
        entityType: "attendance",
        entityId: `p8_ses1_${S1_UID}`,
        outcome: "SUCCESS",
        createdAt: pastDate(500),
      });
    })
  );
  const saved = await assertSucceeds(legacyRef.get());
  assert.strictEqual(saved.exists, true);
  assert.strictEqual(saved.data().status, "PRESENT");
});

test("Phase 8.2: Attendance transaction updates qrRef when ONLY qrRef exists and legacyRef is missing", async () => {
  const { T1_UID, S1_UID } = await seedPhase8Base();
  const qrId = `att_p8_ses1_${S1_UID}`;
  const legId = `p8_ses1_${S1_UID}`;
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("attendance").doc(qrId).set({
      sessionId: "p8_ses1",
      sessionDate: "2026-12-19",
      groupId: "p8_g1",
      studentUid: S1_UID,
      studentName: "Alumno Uno",
      coachUid: T1_UID,
      status: "PRESENT",
      recordedByUid: T1_UID,
      checkInSource: "QR",
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    });
  });
  const t1Db = testEnv.authenticatedContext(T1_UID, { email: "t1@club.pe", email_verified: true }).firestore();
  await assertSucceeds(
    t1Db.runTransaction(async (tx) => {
      const qrRef = t1Db.collection("attendance").doc(qrId);
      const legRef = t1Db.collection("attendance").doc(legId);
      const qrSnap = await tx.get(qrRef);
      const legSnap = await tx.get(legRef);
      assert.strictEqual(qrSnap.exists, true);
      assert.strictEqual(legSnap.exists, false);
      tx.update(qrRef, {
        status: "LATE",
        correctionReason: "Llegada tardía verificada",
        recordedByUid: T1_UID,
        updatedAt: pastDate(200),
      });
    })
  );
  const updated = await assertSucceeds(t1Db.collection("attendance").doc(qrId).get());
  assert.strictEqual(updated.data().status, "LATE");
});

test("Phase 8.3: Attendance transaction updates legacyRef when ONLY legacyRef exists and qrRef is missing", async () => {
  const { T1_UID, S1_UID } = await seedPhase8Base();
  const qrId = `att_p8_ses1_${S1_UID}`;
  const legId = `p8_ses1_${S1_UID}`;
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("attendance").doc(legId).set({
      sessionId: "p8_ses1",
      sessionDate: "2026-12-19",
      groupId: "p8_g1",
      studentUid: S1_UID,
      studentName: "Alumno Uno",
      coachUid: T1_UID,
      status: "ABSENT",
      recordedByUid: T1_UID,
      checkInSource: "MANUAL",
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    });
  });
  const t1Db = testEnv.authenticatedContext(T1_UID, { email: "t1@club.pe", email_verified: true }).firestore();
  await assertSucceeds(
    t1Db.runTransaction(async (tx) => {
      const qrRef = t1Db.collection("attendance").doc(qrId);
      const legRef = t1Db.collection("attendance").doc(legId);
      const qrSnap = await tx.get(qrRef);
      const legSnap = await tx.get(legRef);
      assert.strictEqual(qrSnap.exists, false);
      assert.strictEqual(legSnap.exists, true);
      tx.update(legRef, {
        status: "EXCUSED",
        correctionReason: "Justificación médica",
        recordedByUid: T1_UID,
        updatedAt: pastDate(200),
      });
    })
  );
  const updated = await assertSucceeds(t1Db.collection("attendance").doc(legId).get());
  assert.strictEqual(updated.data().status, "EXCUSED");
});

test("Phase 8.4: Attendance transaction handles BOTH qrRef and legacyRef existing deterministically", async () => {
  const { T1_UID, S1_UID } = await seedPhase8Base();
  const qrId = `att_p8_ses1_${S1_UID}`;
  const legId = `p8_ses1_${S1_UID}`;
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const base = {
      sessionId: "p8_ses1",
      sessionDate: "2026-12-19",
      groupId: "p8_g1",
      studentUid: S1_UID,
      studentName: "Alumno Uno",
      coachUid: T1_UID,
      status: "PRESENT",
      recordedByUid: T1_UID,
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    };
    await ctx.firestore().collection("attendance").doc(qrId).set({ ...base, checkInSource: "QR" });
    await ctx.firestore().collection("attendance").doc(legId).set({ ...base, checkInSource: "MANUAL" });
  });
  const t1Db = testEnv.authenticatedContext(T1_UID, { email: "t1@club.pe", email_verified: true }).firestore();
  await assertSucceeds(
    t1Db.runTransaction(async (tx) => {
      const qrRef = t1Db.collection("attendance").doc(qrId);
      const legRef = t1Db.collection("attendance").doc(legId);
      const qrSnap = await tx.get(qrRef);
      const legSnap = await tx.get(legRef);
      assert.strictEqual(qrSnap.exists, true);
      assert.strictEqual(legSnap.exists, true);
      const target = qrSnap.exists ? qrRef : legRef;
      tx.update(target, { status: "LATE", recordedByUid: T1_UID, updatedAt: pastDate(100) });
    })
  );
  const qrUpdated = await assertSucceeds(t1Db.collection("attendance").doc(qrId).get());
  const legUntouched = await assertSucceeds(t1Db.collection("attendance").doc(legId).get());
  assert.strictEqual(qrUpdated.data().status, "LATE");
  assert.strictEqual(legUntouched.data().status, "PRESENT");
});

test("Phase 8.5: Attendance isolates other teachers, other groups, mismatched sessions, and students", async () => {
  const { T1_UID, T2_UID, S1_UID, S2_UID } = await seedPhase8Base();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("attendance").doc(`p8_ses1_${S1_UID}`).set({
      sessionId: "p8_ses1",
      sessionDate: "2026-12-19",
      groupId: "p8_g1",
      studentUid: S1_UID,
      studentName: "Alumno Uno",
      coachUid: T1_UID,
      status: "PRESENT",
      recordedByUid: T1_UID,
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    });
  });
  const t2Db = testEnv.authenticatedContext(T2_UID, { email: "t2@club.pe", email_verified: true }).firestore();
  const s1Db = testEnv.authenticatedContext(S1_UID, { email: "s1@club.pe", email_verified: true }).firestore();

  // T2 cannot read, update, or create attendance for T1's group or session
  await assertFails(t2Db.collection("attendance").doc(`p8_ses1_${S1_UID}`).get());
  await assertFails(t2Db.collection("attendance").doc(`p8_ses1_${S1_UID}`).update({ status: "ABSENT", recordedByUid: T2_UID, updatedAt: pastDate(100) }));
  await assertFails(t2Db.collection("attendance").doc(`p8_ses1_${S2_UID}`).set({
    sessionId: "p8_ses1",
    sessionDate: "2026-12-19",
    groupId: "p8_g1",
    studentUid: S2_UID,
    studentName: "Alumno Dos",
    coachUid: T2_UID,
    status: "PRESENT",
    recordedByUid: T2_UID,
    createdAt: pastDate(100),
    updatedAt: pastDate(100),
  }));
  // T2 cannot attach T1's existing session p8_ses1 to T2's own group p8_g2
  await assertFails(t2Db.collection("attendance").doc(`p8_ses1_spoof`).set({
    sessionId: "p8_ses1",
    sessionDate: "2026-12-19",
    groupId: "p8_g2",
    studentUid: S2_UID,
    studentName: "Alumno Dos",
    coachUid: T2_UID,
    status: "PRESENT",
    recordedByUid: T2_UID,
    createdAt: pastDate(100),
    updatedAt: pastDate(100),
  }));
  // Student cannot get missing attendance or create/alter attendance for another student
  await assertFails(s1Db.collection("attendance").doc("att_missing_check").get());
  await assertFails(s1Db.collection("attendance").doc(`p8_ses1_${S2_UID}`).set({
    sessionId: "p8_ses1",
    sessionDate: "2026-12-19",
    groupId: "p8_g1",
    studentUid: S2_UID,
    studentName: "Alumno Dos",
    coachUid: T1_UID,
    status: "PRESENT",
    recordedByUid: S1_UID,
    createdAt: pastDate(100),
    updatedAt: pastDate(100),
  }));
});

test("Phase 8.6: Suspended SUPER_ADMIN loses privileges across principal email, custom claim, and superAdmins doc", async () => {
  const { SA_EMAIL, SA_UID, SA_CLAIM_UID, SA_DOC_UID } = await seedPhase8Base();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(SA_UID).update({ status: "SUSPENDED" });
    await db.collection("users").doc(SA_CLAIM_UID).set({
      userId: SA_CLAIM_UID, email: "saclaim@club.pe", nombres: "SA", apellidos: "Claim",
      role: "SUPER_ADMIN", status: "SUSPENDED", createdAt: pastDate(5000), updatedAt: pastDate(5000),
    });
    await db.collection("users").doc(SA_DOC_UID).set({
      userId: SA_DOC_UID, email: "sadoc@club.pe", nombres: "SA", apellidos: "Doc",
      role: "SUPER_ADMIN", status: "SUSPENDED", createdAt: pastDate(5000), updatedAt: pastDate(5000),
    });
    await db.collection("superAdmins").doc(SA_DOC_UID).set({ email: "sadoc@club.pe", grantedByUid: SA_UID, createdAt: pastDate(5000) });
  });

  const contexts = [
    testEnv.authenticatedContext(SA_UID, { email: SA_EMAIL, email_verified: true, role: "SUPER_ADMIN" }),
    testEnv.authenticatedContext(SA_CLAIM_UID, { email: "saclaim@club.pe", email_verified: true, role: "SUPER_ADMIN" }),
    testEnv.authenticatedContext(SA_DOC_UID, { email: "sadoc@club.pe", email_verified: true }),
  ];
  for (const ctx of contexts) {
    const db = ctx.firestore();
    await assertFails(db.collection("users").get());
    await assertFails(db.collection("auditLogs").get());
    await assertFails(db.collection("appSettings").doc("internal").get());
    await assertFails(db.collection("superAdmins").doc(SA_UID).get());
  }
  // Suspended verified user can still read own users/{uid} to display BlockedScreen, never self-reactivate
  const saDb = contexts[0].firestore();
  await assertSucceeds(saDb.collection("users").doc(SA_UID).get());
  await assertFails(saDb.collection("users").doc(SA_UID).update({ status: "ACTIVE", updatedAt: pastDate(100) }));
});

test("Phase 8.7: Inactive SUPER_ADMIN loses all privileges and cannot self-reactivate", async () => {
  const { SA_EMAIL, SA_UID } = await seedPhase8Base();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(SA_UID).update({ status: "INACTIVE" });
  });
  const saDb = testEnv.authenticatedContext(SA_UID, { email: SA_EMAIL, email_verified: true, role: "SUPER_ADMIN" }).firestore();
  await assertFails(saDb.collection("users").get());
  await assertFails(saDb.collection("appSettings").doc("main").update({ maintenanceEnabled: true, updatedByUid: SA_UID, updatedAt: pastDate(100) }));
  await assertFails(saDb.collection("users").doc(SA_UID).update({ status: "ACTIVE", updatedAt: pastDate(100) }));
  await assertSucceeds(saDb.collection("users").doc(SA_UID).get());
});

test("Phase 8.8: Unverified SUPER_ADMIN loses privileges across principal email, custom claim, and superAdmins doc", async () => {
  const { SA_EMAIL, SA_UID, SA_CLAIM_UID, SA_DOC_UID } = await seedPhase8Base();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(SA_CLAIM_UID).set({
      userId: SA_CLAIM_UID, email: "saclaim@club.pe", nombres: "SA", apellidos: "Claim",
      role: "SUPER_ADMIN", status: "ACTIVE", createdAt: pastDate(5000), updatedAt: pastDate(5000),
    });
    await db.collection("users").doc(SA_DOC_UID).set({
      userId: SA_DOC_UID, email: "sadoc@club.pe", nombres: "SA", apellidos: "Doc",
      role: "SUPER_ADMIN", status: "ACTIVE", createdAt: pastDate(5000), updatedAt: pastDate(5000),
    });
    await db.collection("superAdmins").doc(SA_DOC_UID).set({ email: "sadoc@club.pe", grantedByUid: SA_UID, createdAt: pastDate(5000) });
  });
  const contexts = [
    testEnv.authenticatedContext(SA_UID, { email: SA_EMAIL, email_verified: false, role: "SUPER_ADMIN" }),
    testEnv.authenticatedContext(SA_CLAIM_UID, { email: "saclaim@club.pe", email_verified: false, role: "SUPER_ADMIN" }),
    testEnv.authenticatedContext(SA_DOC_UID, { email: "sadoc@club.pe", email_verified: false }),
  ];
  for (const ctx of contexts) {
    const db = ctx.firestore();
    await assertFails(db.collection("users").get());
    await assertFails(db.collection("auditLogs").get());
    await assertFails(db.collection("appSettings").doc("internal").get());
    await assertFails(db.collection("superAdmins").doc(SA_UID).get());
  }
});

test("Phase 8.9: Unverified and suspended non-admin users are denied private collections while keeping fcmTokens delete and public reads", async () => {
  const { S1_UID, T1_UID } = await seedPhase8Base();
  const SUSP_UID = "p8_susp_stu";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(SUSP_UID).set({
      userId: SUSP_UID, email: "susp@club.pe", nombres: "Susp", apellidos: "Stu",
      role: "STUDENT", status: "SUSPENDED", createdAt: pastDate(5000), updatedAt: pastDate(5000),
    });
    await db.collection("users").doc(S1_UID).collection("fcmTokens").doc("tok_1").set({
      userId: S1_UID, token: "fcm_token_value_1234567890", platform: "ANDROID", activeUid: S1_UID, updatedAt: pastDate(2000),
    });
    await db.collection("users").doc(SUSP_UID).collection("fcmTokens").doc("tok_s").set({
      userId: SUSP_UID, token: "fcm_token_value_abcdefghij", platform: "ANDROID", activeUid: SUSP_UID, updatedAt: pastDate(2000),
    });
    await db.collection("disciplines").doc("d1").set({ name: "Básquet", active: true, createdAt: pastDate(5000), updatedAt: pastDate(5000) });
    await db.collection("categories").doc("c1").set({ name: "Sub-14", disciplineId: "d1", active: true, createdAt: pastDate(5000), updatedAt: pastDate(5000) });
    await db.collection("facilities").doc("f1").set({ name: "Coliseo", active: true, createdAt: pastDate(5000), updatedAt: pastDate(5000) });
    await db.collection("websiteContent").doc("main").set({
      headline: "SAL", motto: "M", aboutText: "A", contactPhone: "999", instagramHandle: "@sal", venueName: "V",
      published: true, updatedByUid: "p8_sa", updatedAt: pastDate(5000),
    });
    await db.collection("reviews").doc("rev_ok").set({ status: "APPROVED", rating: 5, title: "Bien", comment: "Excelente" });
  });

  const unverifiedS1 = testEnv.authenticatedContext(S1_UID, { email: "s1@club.pe", email_verified: false }).firestore();
  const unverifiedT1 = testEnv.authenticatedContext(T1_UID, { email: "t1@club.pe", email_verified: false }).firestore();
  const suspendedStu = testEnv.authenticatedContext(SUSP_UID, { email: "susp@club.pe", email_verified: true }).firestore();

  for (const db of [unverifiedS1, unverifiedT1, suspendedStu]) {
    await assertFails(db.collection("disciplines").get());
    await assertFails(db.collection("categories").get());
    await assertFails(db.collection("facilities").get());
    await assertFails(db.collection("groups").doc("p8_g1").get());
    await assertFails(db.collection("classSessions").doc("p8_ses1").get());
    await assertFails(db.collection("websiteContent").doc("main").get());
    await assertFails(db.collection("appSettings").doc("internal").get());
    await assertFails(db.collection("scheduleTemplates").get());
    await assertFails(db.collection("events").get());
    // Public reads remain intact
    await assertSucceeds(db.collection("appSettings").doc("main").get());
    await assertSucceeds(db.collection("reviews").doc("rev_ok").get());
  }
  await assertFails(unverifiedS1.collection("users").doc(S1_UID).collection("preferences").doc("main").get());
  await assertFails(suspendedStu.collection("users").doc(SUSP_UID).collection("preferences").doc("main").get());
  await assertFails(suspendedStu.collection("users").doc(SUSP_UID).collection("fcmTokens").doc("tok_new").set({
    userId: SUSP_UID, token: "fcm_token_new_1234567890", platform: "ANDROID", activeUid: SUSP_UID, updatedAt: pastDate(100),
  }));
  await assertFails(unverifiedS1.collection("reviews").doc("rev_unv").set({
    authorUid: S1_UID, authorName: "A", authorRole: "STUDENT", rating: 5, title: "Hola", comment: "Texto de prueba",
    status: "PENDING_MODERATION", moderationReason: "", moderatedByUid: "", moderatedByName: "", deleteRequested: false,
    createdAt: pastDate(100), updatedAt: pastDate(100),
  }));
  // Sign-out cleanup: own fcmToken delete still allowed; verified suspended user can read own profile
  await assertSucceeds(unverifiedS1.collection("users").doc(S1_UID).collection("fcmTokens").doc("tok_1").delete());
  await assertSucceeds(suspendedStu.collection("users").doc(SUSP_UID).collection("fcmTokens").doc("tok_s").delete());
  await assertSucceeds(suspendedStu.collection("users").doc(SUSP_UID).get());
  await assertFails(unverifiedS1.collection("users").doc(S1_UID).get());
});

test("Phase 8.10: Normal ADMIN isolation prevents modifying or deleting another ADMIN or immutable non-admin fields", async () => {
  const { SA_EMAIL, SA_UID, ADM_A_UID, ADM_B_UID, S1_UID } = await seedPhase8Base();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("invites").doc("inv_adm_1").set({
      email: "newadmin@club.pe", nombres: "Nuevo", apellidos: "Admin", role: "ADMIN",
      codeHash: "a".repeat(64), status: "PENDING", createdByUid: SA_UID,
      expiresAt: new Date(Date.now() + 86400000), createdAt: pastDate(1000), updatedAt: pastDate(1000),
    });
  });
  const admADb = testEnv.authenticatedContext(ADM_A_UID, { email: "admin.a@club.pe", email_verified: true }).firestore();
  const saDb = testEnv.authenticatedContext(SA_UID, { email: SA_EMAIL, email_verified: true }).firestore();

  // Normal ADMIN cannot edit ANY field on another ADMIN
  for (const patch of [
    { nombres: "Hackeado" },
    { email: "hack@club.pe" },
    { role: "GUEST" },
    { status: "SUSPENDED" },
    { accessCodeHash: "b".repeat(64) },
    { mustResetAccessCode: true },
    { activationStatus: "PENDING_ACTIVATION" },
    { suspendedReason: "Sabotaje" },
    { inviteId: "inv_fake" },
    { invitedByUid: ADM_A_UID },
  ]) {
    await assertFails(admADb.collection("users").doc(ADM_B_UID).update({ ...patch, updatedAt: pastDate(100) }));
  }
  await assertFails(admADb.collection("users").doc(ADM_B_UID).delete());
  await assertFails(admADb.collection("invites").doc("inv_adm_1").delete());

  // Normal ADMIN cannot alter immutable email / inviteId on non-admin, CAN update allowed fields
  await assertFails(admADb.collection("users").doc(S1_UID).update({ email: "other@club.pe", updatedAt: pastDate(100) }));
  await assertFails(admADb.collection("users").doc(S1_UID).update({ inviteId: "inv_spoof", updatedAt: pastDate(100) }));
  await assertSucceeds(admADb.collection("users").doc(S1_UID).update({ nombres: "Editado", updatedAt: pastDate(100) }));

  // SUPER_ADMIN CAN manage normal ADMIN, while principal SUPER_ADMIN cannot be demoted
  await assertSucceeds(saDb.collection("users").doc(ADM_B_UID).update({ status: "SUSPENDED", updatedAt: pastDate(100) }));
  await assertFails(saDb.collection("users").doc(SA_UID).update({ role: "GUEST", updatedAt: pastDate(100) }));
  await assertSucceeds(saDb.collection("invites").doc("inv_adm_1").delete());
});

test("Phase 8.11: Demoted bootstrapped admin loses all admin privileges even with stale admins doc or ADMIN claim", async () => {
  const { BOOT_UID, SA_UID, S1_UID } = await seedPhase8Base();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOOT_UID).set({
      userId: BOOT_UID, email: ADMIN_EMAIL, nombres: "Legacy", apellidos: "Demoted",
      role: "TEACHER", status: "ACTIVE", createdAt: pastDate(10000), updatedAt: pastDate(10000),
    });
    // Stale legacy grant doc remains in admins/{uid}
    await db.collection("admins").doc(BOOT_UID).set({ email: ADMIN_EMAIL, grantedByUid: SA_UID, createdAt: pastDate(10000) });
    await db.collection("groups").doc("p8_g_boot").set({
      name: "Grupo Boot", disciplineId: "d1", categoryId: "c1", coachUid: BOOT_UID, coachName: "Legacy",
      facilityId: "f1", facilityName: "Coliseo", capacity: 15, studentUids: [S1_UID],
      status: "ACTIVE", createdAt: pastDate(5000), updatedAt: pastDate(5000),
    });
  });

  // Even with stale ADMIN custom claim, demoted users.role == TEACHER denies all admin ops
  const bootDb = testEnv.authenticatedContext(BOOT_UID, { email: ADMIN_EMAIL, email_verified: true, role: "ADMIN" }).firestore();
  await assertFails(bootDb.collection("users").get());
  await assertFails(bootDb.collection("auditLogs").get());
  await assertFails(bootDb.collection("appSettings").doc("internal").get());
  await assertFails(bootDb.collection("adminAccessCodes").doc("principal_super_admin").set({
    email: "eltails9000@gmail.com", codeHash: "c".repeat(64), requireOnLogin: true, lockedBySuperAdmin: false,
    updatedByUid: BOOT_UID, createdAt: pastDate(100), updatedAt: pastDate(100),
  }));
  await assertFails(bootDb.collection("users").doc(BOOT_UID).update({ role: "ADMIN", updatedAt: pastDate(100) }));
  // Still works as a normal TEACHER within own group
  await assertSucceeds(bootDb.collection("groups").doc("p8_g_boot").get());
  await assertFails(bootDb.collection("groups").doc("p8_g1").get());
});

test("Phase 8.12: userNotifications restricts TEACHER to own-group STUDENTS with exact senderUid and allowed categories", async () => {
  const { T1_UID, T2_UID, S1_UID, S2_UID, ADM_A_UID } = await seedPhase8Base();
  const t1Db = testEnv.authenticatedContext(T1_UID, { email: "t1@club.pe", email_verified: true }).firestore();
  const base = (overrides = {}) => ({
    recipientUid: S1_UID,
    senderUid: T1_UID,
    groupId: "p8_g1",
    title: "Entrenamiento hoy",
    message: "Traer indumentaria completa.",
    category: "TRAININGS",
    isRead: false,
    createdAt: pastDate(100),
    ...overrides,
  });

  // Valid own-group STUDENT
  await assertSucceeds(t1Db.collection("userNotifications").doc("n_ok").set(base()));
  // Impersonating another senderUid -> denied
  await assertFails(t1Db.collection("userNotifications").doc("n_imp").set(base({ senderUid: ADM_A_UID })));
  // Missing senderUid or groupId -> denied
  const noSender = base(); delete noSender.senderUid;
  await assertFails(t1Db.collection("userNotifications").doc("n_nosend").set(noSender));
  const noGroup = base(); delete noGroup.groupId;
  await assertFails(t1Db.collection("userNotifications").doc("n_nogrp").set(noGroup));
  // Student in another group -> denied (even with p8_g1 or p8_g2)
  await assertFails(t1Db.collection("userNotifications").doc("n_other1").set(base({ recipientUid: S2_UID, groupId: "p8_g1" })));
  await assertFails(t1Db.collection("userNotifications").doc("n_other2").set(base({ recipientUid: S2_UID, groupId: "p8_g2" })));
  // Admin, self, or other teacher -> denied
  await assertFails(t1Db.collection("userNotifications").doc("n_adm").set(base({ recipientUid: ADM_A_UID })));
  await assertFails(t1Db.collection("userNotifications").doc("n_self").set(base({ recipientUid: T1_UID })));
  await assertFails(t1Db.collection("userNotifications").doc("n_t2").set(base({ recipientUid: T2_UID })));
  // Admin-only categories -> denied
  await assertFails(t1Db.collection("userNotifications").doc("n_fin").set(base({ category: "FINANCIAL" })));
  await assertFails(t1Db.collection("userNotifications").doc("n_admincat").set(base({ category: "ADMINISTRATIVE" })));
  await assertFails(t1Db.collection("userNotifications").doc("n_tourn").set(base({ category: "TOURNAMENTS" })));
});

test("Phase 8.13: userNotifications dedupeKey collision allows idempotent teacher create-if-absent without unauthorized reads", async () => {
  const { T1_UID, T2_UID, S1_UID, S2_UID } = await seedPhase8Base();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("userNotifications").doc("n_t1_existing").set({
      recipientUid: S1_UID, senderUid: T1_UID, groupId: "p8_g1", title: "Ya enviada",
      message: "Original", category: "TRAININGS", isRead: false, createdAt: pastDate(5000),
    });
    await db.collection("userNotifications").doc("n_t2_existing").set({
      recipientUid: S2_UID, senderUid: T2_UID, groupId: "p8_g2", title: "Otro profe",
      message: "Privada", category: "TRAININGS", isRead: false, createdAt: pastDate(5000),
    });
  });
  const t1Db = testEnv.authenticatedContext(T1_UID, { email: "t1@club.pe", email_verified: true }).firestore();

  // Direct overwrite of existing doc triggers update rule -> DENIED for teacher
  await assertFails(t1Db.collection("userNotifications").doc("n_t1_existing").set({
    recipientUid: S1_UID, senderUid: T1_UID, groupId: "p8_g1", title: "Sobrescrita",
    message: "Dup", category: "TRAININGS", isRead: false, createdAt: pastDate(100),
  }));
  // Idempotent tx.get on own sent doc returns exists=true; missing doc returns exists=false; other sender's doc is DENIED
  const ownSnap = await assertSucceeds(t1Db.collection("userNotifications").doc("n_t1_existing").get());
  assert.strictEqual(ownSnap.exists, true);
  const missingSnap = await assertSucceeds(t1Db.collection("userNotifications").doc("n_t1_brand_new").get());
  assert.strictEqual(missingSnap.exists, false);
  await assertFails(t1Db.collection("userNotifications").doc("n_t2_existing").get());

  // Fallback transaction creates brand-new doc cleanly while skipping colliding one
  const createdNew = await assertSucceeds(
    t1Db.runTransaction(async (tx) => {
      const ref = t1Db.collection("userNotifications").doc("n_t1_brand_new");
      if ((await tx.get(ref)).exists) return false;
      tx.set(ref, {
        recipientUid: S1_UID, senderUid: T1_UID, groupId: "p8_g1", title: "Nueva",
        message: "OK", category: "TRAININGS", isRead: false, createdAt: pastDate(100),
      });
      return true;
    })
  );
  assert.strictEqual(createdNew, true);
});

test("Phase 8.14: STUDENT, PARENT, and GUEST cannot create userNotifications; recipient can only toggle isRead", async () => {
  const { S1_UID, P1_UID, G1_UID, T1_UID } = await seedPhase8Base();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("userNotifications").doc("n_s1").set({
      recipientUid: S1_UID, senderUid: T1_UID, groupId: "p8_g1", title: "Aviso",
      message: "Original", category: "TRAININGS", isRead: false, createdAt: pastDate(2000),
    });
  });
  const s1Db = testEnv.authenticatedContext(S1_UID, { email: "s1@club.pe", email_verified: true }).firestore();
  const p1Db = testEnv.authenticatedContext(P1_UID, { email: "p1@club.pe", email_verified: true }).firestore();
  const g1Db = testEnv.authenticatedContext(G1_UID, { email: "g1@club.pe", email_verified: true }).firestore();

  for (const [uid, db] of [[S1_UID, s1Db], [P1_UID, p1Db], [G1_UID, g1Db]]) {
    await assertFails(db.collection("userNotifications").doc(`n_forged_${uid}`).set({
      recipientUid: S1_UID, senderUid: uid, title: "Fake", message: "Fake", category: "SPORTS", isRead: false, createdAt: pastDate(100),
    }));
  }
  // Verified active recipient can flip isRead only, cannot mutate title/message/recipientUid
  await assertSucceeds(s1Db.collection("userNotifications").doc("n_s1").update({ isRead: true }));
  await assertFails(s1Db.collection("userNotifications").doc("n_s1").update({ title: "Editado" }));
  await assertFails(s1Db.collection("userNotifications").doc("n_s1").update({ recipientUid: P1_UID }));
  // Unverified recipient cannot update isRead
  const unvS1 = testEnv.authenticatedContext(S1_UID, { email: "s1@club.pe", email_verified: false }).firestore();
  await assertFails(unvS1.collection("userNotifications").doc("n_s1").update({ isRead: false }));
});

test("Phase 8.15: invites blocks unauthenticated reads, allows missing-doc get for limited creator, denies unrelated/suspended claims", async () => {
  const { SA_UID, T1_UID, G1_UID } = await seedPhase8Base();
  const SUSP_UID = "p8_susp_inv";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(SUSP_UID).set({
      userId: SUSP_UID, email: "susp.inv@club.pe", nombres: "S", apellidos: "I",
      role: "GUEST", status: "SUSPENDED", createdAt: pastDate(5000), updatedAt: pastDate(5000),
    });
    await db.collection("invites").doc("inv_other").set({
      email: "someone@club.pe", nombres: "X", apellidos: "Y", role: "STUDENT",
      codeHash: "d".repeat(64), status: "PENDING", createdByUid: SA_UID,
      expiresAt: new Date(Date.now() + 86400000), createdAt: pastDate(1000), updatedAt: pastDate(1000),
    });
    await db.collection("invites").doc("inv_susp").set({
      email: "susp.inv@club.pe", nombres: "S", apellidos: "I", role: "STUDENT",
      codeHash: "e".repeat(64), status: "PENDING", createdByUid: SA_UID,
      expiresAt: new Date(Date.now() + 86400000), createdAt: pastDate(1000), updatedAt: pastDate(1000),
    });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const t1Db = testEnv.authenticatedContext(T1_UID, { email: "t1@club.pe", email_verified: true }).firestore();
  const g1Db = testEnv.authenticatedContext(G1_UID, { email: "g1@club.pe", email_verified: true }).firestore();
  const suspDb = testEnv.authenticatedContext(SUSP_UID, { email: "susp.inv@club.pe", email_verified: true }).firestore();

  await assertFails(unauthDb.collection("invites").doc("inv_other").get());
  await assertFails(unauthDb.collection("invites").where("email", "==", "someone@club.pe").get());
  const missT1 = await assertSucceeds(t1Db.collection("invites").doc("inv_nonexistent_123").get());
  assert.strictEqual(missT1.exists, false);
  await assertFails(t1Db.collection("invites").doc("inv_other").get());
  await assertFails(g1Db.collection("invites").doc("inv_nonexistent_123").get());
  await assertFails(suspDb.collection("invites").doc("inv_susp").update({
    status: "CLAIMED", claimedByUid: SUSP_UID, updatedAt: pastDate(100),
  }));
});

test("Phase 8.16: Missing-doc allow get sweep across collections produces zero null errors and denies unauthorized probes", async () => {
  const { SA_EMAIL, SA_UID, S1_UID, T1_UID } = await seedPhase8Base();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const s1Db = testEnv.authenticatedContext(S1_UID, { email: "s1@club.pe", email_verified: true }).firestore();
  const t1Db = testEnv.authenticatedContext(T1_UID, { email: "t1@club.pe", email_verified: true }).firestore();
  const saDb = testEnv.authenticatedContext(SA_UID, { email: SA_EMAIL, email_verified: true }).firestore();

  const cols = [
    "students", "teachers", "groups", "classSessions", "attendance",
    "studentFees", "izipayTransactions", "playerRankings", "notificationDeliveries",
    "notificationAcknowledgements", "tournaments", "tournamentTeams", "tournamentMatches",
    "teamCallUps", "teamLineups", "guardianLinks", "guardianConsents",
    "challengeParticipations", "sportsTvItems", "reviews", "complaints",
    "privacyRequests", "events", "enrollmentRequests", "scheduleChangeRequests",
    "userNotifications", "invites",
  ];
  for (const col of cols) {
    await assertFails(unauthDb.collection(col).doc("p8_missing_probe").get());
    const saSnap = await assertSucceeds(saDb.collection(col).doc("p8_missing_probe").get());
    assert.strictEqual(saSnap.exists, false, `Expected missing ${col}`);
  }
  // Authorized self/scoped missing-doc probes
  assert.strictEqual((await assertSucceeds(s1Db.collection("students").doc(S1_UID).get())).exists, false);
  await assertFails(s1Db.collection("students").doc("other_student_uid").get());
  assert.strictEqual((await assertSucceeds(t1Db.collection("playerRankings").doc("p8_missing_rank").get())).exists, false);
  await assertFails(s1Db.collection("playerRankings").doc("p8_missing_rank").get());
});

test("Phase 8.17: appSettings allows main publicly and blocks non-main for unauthenticated, STUDENT, and TEACHER", async () => {
  const { SA_EMAIL, SA_UID, S1_UID, T1_UID } = await seedPhase8Base();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const s1Db = testEnv.authenticatedContext(S1_UID, { email: "s1@club.pe", email_verified: true }).firestore();
  const t1Db = testEnv.authenticatedContext(T1_UID, { email: "t1@club.pe", email_verified: true }).firestore();
  const saDb = testEnv.authenticatedContext(SA_UID, { email: SA_EMAIL, email_verified: true }).firestore();

  await assertSucceeds(unauthDb.collection("appSettings").doc("main").get());
  await assertSucceeds(s1Db.collection("appSettings").doc("main").get());
  await assertSucceeds(t1Db.collection("appSettings").doc("main").get());
  await assertFails(unauthDb.collection("appSettings").doc("internal").get());
  await assertFails(s1Db.collection("appSettings").doc("internal").get());
  await assertFails(t1Db.collection("appSettings").doc("internal").get());
  await assertSucceeds(saDb.collection("appSettings").doc("internal").get());
});

test("Phase 8.18: Public reads remain preserved while private/draft docs and unfiltered lists stay denied", async () => {
  await seedPhase8Base();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("tournaments").doc("t_pub").set({ name: "Copa SAL", publicVisible: true, status: "OPEN", createdAt: pastDate(5000), updatedAt: pastDate(5000) });
    await db.collection("tournaments").doc("t_priv").set({ name: "Interno", publicVisible: false, status: "DRAFT", createdAt: pastDate(5000), updatedAt: pastDate(5000) });
    await db.collection("tournamentTeams").doc("tt_pub").set({ tournamentId: "t_pub", name: "Equipo A", publicVisible: true, createdAt: pastDate(5000) });
    await db.collection("tournamentTeams").doc("tt_priv").set({ tournamentId: "t_priv", name: "Equipo B", publicVisible: false, createdAt: pastDate(5000) });
    await db.collection("tournamentMatches").doc("tm_pub").set({ tournamentId: "t_pub", publicVisible: true, status: "SCHEDULED", createdAt: pastDate(5000) });
    await db.collection("tournamentMatches").doc("tm_priv").set({ tournamentId: "t_priv", publicVisible: false, status: "SCHEDULED", createdAt: pastDate(5000) });
    await db.collection("sportsTvItems").doc("tv_pub").set({ title: "Resumen", published: true, visibility: "PUBLIC", createdAt: pastDate(5000) });
    await db.collection("sportsTvItems").doc("tv_mem").set({ title: "Interno", published: true, visibility: "MEMBERS", createdAt: pastDate(5000) });
    await db.collection("reviews").doc("r_pub").set({ status: "APPROVED", rating: 5, title: "Excelente", comment: "Gran academia" });
    await db.collection("reviews").doc("r_pend").set({ status: "PENDING_MODERATION", rating: 4, title: "Pend", comment: "Esperando" });
  });
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  await assertSucceeds(unauthDb.collection("appSettings").doc("main").get());
  await assertSucceeds(unauthDb.collection("tournaments").doc("t_pub").get());
  await assertSucceeds(unauthDb.collection("tournamentTeams").doc("tt_pub").get());
  await assertSucceeds(unauthDb.collection("tournamentMatches").doc("tm_pub").get());
  await assertSucceeds(unauthDb.collection("sportsTvItems").doc("tv_pub").get());
  await assertSucceeds(unauthDb.collection("reviews").doc("r_pub").get());
  await assertSucceeds(unauthDb.collection("reviews").where("status", "==", "APPROVED").get());

  await assertFails(unauthDb.collection("tournaments").doc("t_priv").get());
  await assertFails(unauthDb.collection("tournamentTeams").doc("tt_priv").get());
  await assertFails(unauthDb.collection("tournamentMatches").doc("tm_priv").get());
  await assertFails(unauthDb.collection("sportsTvItems").doc("tv_mem").get());
  await assertFails(unauthDb.collection("reviews").doc("r_pend").get());
  await assertFails(unauthDb.collection("tournaments").get());
  await assertFails(unauthDb.collection("sportsTvItems").get());
  await assertFails(unauthDb.collection("reviews").get());
});

test("Phase 8.19: appSettings/main public get (missing & existing), non-admin write denials, safe admin init, and overwrite protection", async () => {
  const { SA_EMAIL, SA_UID, S1_UID, T1_UID } = await seedPhase8Base();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const s1Db = testEnv.authenticatedContext(S1_UID, { email: "s1@club.pe", email_verified: true }).firestore();
  const t1Db = testEnv.authenticatedContext(T1_UID, { email: "t1@club.pe", email_verified: true }).firestore();
  const p1Db = testEnv.authenticatedContext("parent_19", { email: "parent19@club.pe", email_verified: true }).firestore();
  const g1Db = testEnv.authenticatedContext("guest_19", { email: "guest19@club.pe", email_verified: true }).firestore();
  const saDb = testEnv.authenticatedContext(SA_UID, { email: SA_EMAIL, email_verified: true }).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("appSettings").doc("main").delete();
    await db.collection("users").doc("parent_19").set({
      userId: "parent_19", email: "parent19@club.pe", nombres: "Padre", apellidos: "Uno",
      role: "PARENT", status: "ACTIVE", createdAt: pastDate(5000), updatedAt: pastDate(5000)
    });
    await db.collection("users").doc("guest_19").set({
      userId: "guest_19", email: "guest19@club.pe", nombres: "Invitado", apellidos: "Uno",
      role: "GUEST", status: "ACTIVE", createdAt: pastDate(5000), updatedAt: pastDate(5000)
    });
    await db.collection("appSettings").doc("internal").set({ secretFlag: true });
  });

  // 1. Missing appSettings/main: unauth & signed-in GET succeeds with exists === false (NOT PERMISSION_DENIED)
  const missingSnap = await assertSucceeds(unauthDb.collection("appSettings").doc("main").get());
  assert.equal(missingSnap.exists, false);
  const missingSignedSnap = await assertSucceeds(s1Db.collection("appSettings").doc("main").get());
  assert.equal(missingSignedSnap.exists, false);

  // 2. Non-main doc & collection list remain strictly denied for non-admins
  for (const d of [unauthDb, s1Db, t1Db, p1Db, g1Db]) {
    await assertFails(d.collection("appSettings").doc("internal").get());
    await assertFails(d.collection("appSettings").get());
  }

  // 3. Unauthorized initialization / writes are denied
  const safeInitPayload = {
    timezone: "America/Lima",
    academyName: "Sports Athletic Lambayeque",
    primaryPhone: "",
    pushConfigured: false,
    emailConfigured: false,
    maintenanceEnabled: false,
    maintenanceMessage: "Estamos realizando mejoras en nuestra plataforma.",
    maintenanceEstimatedReturn: "",
    maintenanceUpdatedByUid: SA_UID,
    maintenanceUpdatedByName: "Administración",
    maintenanceUpdatedAt: pastDate(1000),
    whatsappNumber: "",
    whatsappInitialMessage: "Hola, quisiera obtener información sobre las inscripciones de SPORTS ATHLETIC LAMBAYEQUE.",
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
    parentConsentSummary: "Acceso de solo lectura.",
    updatedByUid: SA_UID,
    updatedAt: pastDate(1000)
  };
  await assertFails(unauthDb.collection("appSettings").doc("main").set({ ...safeInitPayload, updatedByUid: "anon" }));
  await assertFails(s1Db.collection("appSettings").doc("main").set({ ...safeInitPayload, updatedByUid: S1_UID }));
  await assertFails(t1Db.collection("appSettings").doc("main").set({ ...safeInitPayload, updatedByUid: T1_UID }));
  await assertFails(p1Db.collection("appSettings").doc("main").set({ ...safeInitPayload, updatedByUid: "parent_19" }));
  await assertFails(g1Db.collection("appSettings").doc("main").set({ ...safeInitPayload, updatedByUid: "guest_19" }));

  // 4. Authorized SUPER_ADMIN initializes appSettings/main safely + audit log
  await assertSucceeds(saDb.collection("appSettings").doc("main").set(safeInitPayload));
  await assertSucceeds(saDb.collection("auditLogs").doc("log_init_p819").set({
    actorUid: SA_UID,
    actorEmail: SA_EMAIL,
    action: "INIT_APP_SETTINGS",
    entityType: "appSettings",
    entityId: "main",
    previousSummary: "Documento inexistente",
    newSummary: "Inicialización segura",
    outcome: "SUCCESS",
    createdAt: pastDate(1000)
  }));

  // 5. Existing document is readable publicly and by all signed-in roles; delete stays denied even for SUPER_ADMIN
  const pubSnap = await assertSucceeds(unauthDb.collection("appSettings").doc("main").get());
  assert.equal(pubSnap.exists, true);
  assert.equal(pubSnap.data().maintenanceEnabled, false);
  assert.equal(pubSnap.data().whatsappNumber, "");
  assert.equal(pubSnap.data().parentPortalEnabled, false);
  assert.equal(pubSnap.data().izipayEnabled, false);
  await assertSucceeds(t1Db.collection("appSettings").doc("main").get());
  await assertSucceeds(p1Db.collection("appSettings").doc("main").get());
  await assertSucceeds(g1Db.collection("appSettings").doc("main").get());
  await assertFails(saDb.collection("appSettings").doc("main").delete());

  // 6. Admin confirms maintenance + configures WhatsApp; non-admins still blocked from modifying
  await assertSucceeds(saDb.collection("appSettings").doc("main").update({
    maintenanceEnabled: true,
    whatsappNumber: "934349867",
    updatedByUid: SA_UID,
    updatedAt: pastDate(500)
  }));
  await assertFails(s1Db.collection("appSettings").doc("main").update({
    maintenanceEnabled: false,
    updatedByUid: S1_UID,
    updatedAt: pastDate(200)
  }));
  const maintSnap = await assertSucceeds(unauthDb.collection("appSettings").doc("main").get());
  assert.equal(maintSnap.data().maintenanceEnabled, true);
  assert.equal(maintSnap.data().whatsappNumber, "934349867");
});

test("Comprehensive 22-Scenario Suite: Institutional SUPER_ADMIN, RBAC Matrix, and Zero-Trust Enforcement", async () => {
  const INST_SA_UID = "inst_super_admin_uid";
  const INST_SA_EMAIL = "director.lambayeque@sal.pe";
  const PRINCIPAL_UID = "principal_sa_uid";
  const CLAIM_SA_UID = "claim_sa_uid";
  const ADMIN_2_UID = "normal_admin_uid";
  const COACH_UID = "coach_rb_uid";
  const STU_UID = "student_rb_uid";
  const PAR_UID = "parent_rb_uid";
  const GUEST_UID = "guest_rb_uid";
  const SUSP_SA_UID = "suspended_sa_uid";
  const INACT_SA_UID = "inactive_sa_uid";
  const DOWN_SA_UID = "downgraded_principal_uid";
  const ts = pastDate(5000);
  const futureExp = new Date(Date.now() + 7 * 24 * 3600 * 1000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    // 1. Institutional SUPER_ADMIN in users/{uid} WITHOUT custom claim and WITHOUT superAdmins/{uid} doc
    await db.collection("users").doc(INST_SA_UID).set({
      userId: INST_SA_UID, email: INST_SA_EMAIL, nombres: "Director", apellidos: "General",
      role: "SUPER_ADMIN", status: "ACTIVE", activationStatus: "ACTIVATED", createdAt: ts, updatedAt: ts,
    });
    await db.collection("users").doc(ADMIN_2_UID).set({
      userId: ADMIN_2_UID, email: "admin2@sal.pe", nombres: "Admin", apellidos: "Operativo",
      role: "ADMIN", status: "ACTIVE", activationStatus: "ACTIVATED", createdAt: ts, updatedAt: ts,
    });
    await db.collection("users").doc(COACH_UID).set({
      userId: COACH_UID, email: "coach@sal.pe", nombres: "Coach", apellidos: "Uno",
      role: "TEACHER", status: "ACTIVE", activationStatus: "ACTIVATED", createdAt: ts, updatedAt: ts,
    });
    await db.collection("users").doc(STU_UID).set({
      userId: STU_UID, email: "stu@sal.pe", nombres: "Alumno", apellidos: "Uno",
      role: "STUDENT", status: "ACTIVE", activationStatus: "ACTIVATED", createdAt: ts, updatedAt: ts,
    });
    await db.collection("users").doc(PAR_UID).set({
      userId: PAR_UID, email: "par@sal.pe", nombres: "Padre", apellidos: "Uno",
      role: "PARENT", status: "ACTIVE", activationStatus: "ACTIVATED", createdAt: ts, updatedAt: ts,
    });
    await db.collection("users").doc(GUEST_UID).set({
      userId: GUEST_UID, email: "guest@sal.pe", nombres: "Invitado", apellidos: "Uno",
      role: "GUEST", status: "ACTIVE", activationStatus: "ACTIVATED", createdAt: ts, updatedAt: ts,
    });
    // Suspended & Inactive SUPER_ADMIN accounts
    await db.collection("users").doc(SUSP_SA_UID).set({
      userId: SUSP_SA_UID, email: "susp.sa@sal.pe", nombres: "Susp", apellidos: "SA",
      role: "SUPER_ADMIN", status: "SUSPENDED", createdAt: ts, updatedAt: ts,
    });
    await db.collection("users").doc(INACT_SA_UID).set({
      userId: INACT_SA_UID, email: "inact.sa@sal.pe", nombres: "Inact", apellidos: "SA",
      role: "SUPER_ADMIN", status: "INACTIVE", createdAt: ts, updatedAt: ts,
    });
    // Downgraded principal email explicitly assigned STUDENT role
    await db.collection("users").doc(DOWN_SA_UID).set({
      userId: DOWN_SA_UID, email: "eltails9000@gmail.com", nombres: "Degradado", apellidos: "Cuenta",
      role: "STUDENT", status: "ACTIVE", createdAt: ts, updatedAt: ts,
    });
    await db.collection("groups").doc("grp_rb_1").set({
      name: "Sub-15", disciplineId: "disc_1", categoryId: "cat_1",
      coachUid: COACH_UID, coachName: "Coach Uno", facilityId: "fac_1", facilityName: "Coliseo",
      capacity: 20, studentUids: [STU_UID], status: "ACTIVE", createdAt: ts, updatedAt: ts,
    });
    await db.collection("studentFees").doc("fee_rb_1").set({
      studentUid: STU_UID, studentName: "Alumno Uno", groupId: "grp_rb_1", groupName: "Sub-15",
      month: 5, year: 2026, originalAmountPen: 70, finalAmountPen: 70, dueDate: "2026-05-10",
      status: "PENDIENTE", createdAt: ts, updatedAt: ts,
    });
  });

  const instSaDb = testEnv.authenticatedContext(INST_SA_UID, { email: INST_SA_EMAIL, email_verified: true }).firestore();
  const unverifiedSaDb = testEnv.authenticatedContext(INST_SA_UID, { email: INST_SA_EMAIL, email_verified: false }).firestore();
  const suspSaDb = testEnv.authenticatedContext(SUSP_SA_UID, { email: "susp.sa@sal.pe", email_verified: true }).firestore();
  const inactSaDb = testEnv.authenticatedContext(INACT_SA_UID, { email: "inact.sa@sal.pe", email_verified: true }).firestore();
  const downPrincipalDb = testEnv.authenticatedContext(DOWN_SA_UID, { email: "eltails9000@gmail.com", email_verified: true }).firestore();
  const claimSaDb = testEnv.authenticatedContext(CLAIM_SA_UID, { email: "claim.sa@sal.pe", email_verified: true, role: "SUPER_ADMIN" }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_2_UID, { email: "admin2@sal.pe", email_verified: true }).firestore();
  const coachDb = testEnv.authenticatedContext(COACH_UID, { email: "coach@sal.pe", email_verified: true }).firestore();
  const stuDb = testEnv.authenticatedContext(STU_UID, { email: "stu@sal.pe", email_verified: true }).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID, { email: "guest@sal.pe", email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  // S1-S3: Institutional SUPER_ADMIN reads/writes admin collections, invites (including ADMIN), adminAccessCodes, auditLogs, appSettings
  await assertSucceeds(instSaDb.collection("users").get());
  await assertSucceeds(instSaDb.collection("invites").get());
  await assertSucceeds(instSaDb.collection("adminAccessCodes").get());
  await assertSucceeds(instSaDb.collection("auditLogs").get());
  await assertSucceeds(instSaDb.collection("studentFees").get());
  await assertSucceeds(instSaDb.collection("invites").doc("inv_inst_admin").set({
    email: "nuevo.admin@sal.pe", nombres: "Nuevo", apellidos: "Admin", role: "ADMIN",
    codeHash: "a".repeat(64), status: "PENDING", createdByUid: INST_SA_UID, expiresAt: futureExp, createdAt: ts, updatedAt: ts,
  }));
  await assertSucceeds(instSaDb.collection("invites").doc("inv_inst_teacher").set({
    email: "nuevo.profe@sal.pe", nombres: "Nuevo", apellidos: "Profe", role: "TEACHER",
    codeHash: "b".repeat(64), status: "PENDING", createdByUid: INST_SA_UID, expiresAt: futureExp, createdAt: ts, updatedAt: ts,
  }));
  await assertSucceeds(instSaDb.collection("invites").doc("inv_inst_teacher").update({
    status: "REVOKED", updatedAt: pastDate(100),
  }));
  await assertSucceeds(instSaDb.collection("adminAccessCodes").doc("code_inst_1").set({
    email: INST_SA_EMAIL, codeHash: "c".repeat(64), requireOnLogin: true, lockedBySuperAdmin: true,
    updatedByUid: INST_SA_UID, createdAt: ts, updatedAt: ts,
  }));
  await assertSucceeds(instSaDb.collection("auditLogs").doc("log_inst_1").set({
    actorUid: INST_SA_UID, actorEmail: INST_SA_EMAIL, action: "CREATE_INVITE",
    entityType: "invites", entityId: "inv_inst_admin", outcome: "SUCCESS", createdAt: ts,
  }));
  await assertSucceeds(instSaDb.collection("appSettings").doc("main").set({
    timezone: "America/Lima", academyName: "Sports Athletic Lambayeque",
    pushConfigured: false, emailConfigured: false, updatedByUid: INST_SA_UID, updatedAt: ts,
  }));

  // S4: Custom-claim SUPER_ADMIN can create initial own SUPER_ADMIN profile and read users
  await assertSucceeds(claimSaDb.collection("users").doc(CLAIM_SA_UID).set({
    userId: CLAIM_SA_UID, email: "claim.sa@sal.pe", nombres: "Claim", apellidos: "SA",
    role: "SUPER_ADMIN", status: "ACTIVE", createdAt: ts, updatedAt: ts,
  }));

  // S5-S8: Unverified, Suspended, Inactive, and Downgraded SUPER_ADMIN rejected
  await assertFails(unverifiedSaDb.collection("invites").get());
  await assertFails(unverifiedSaDb.collection("users").get());
  await assertFails(suspSaDb.collection("invites").get());
  await assertFails(suspSaDb.collection("users").get());
  await assertFails(inactSaDb.collection("invites").get());
  await assertFails(inactSaDb.collection("users").get());
  await assertFails(downPrincipalDb.collection("users").get());
  await assertFails(downPrincipalDb.collection("invites").get());

  // S9-S10: Normal ADMIN works on operational reads/writes, but blocked from ADMIN invite, tampering SUPER_ADMIN, or locked code
  await assertSucceeds(adminDb.collection("invites").get());
  await assertFails(adminDb.collection("invites").doc("inv_esc_adm").set({
    email: "otra.admin@sal.pe", nombres: "No", apellidos: "Permitido", role: "ADMIN",
    codeHash: "d".repeat(64), status: "PENDING", createdByUid: ADMIN_2_UID, expiresAt: futureExp, createdAt: ts, updatedAt: ts,
  }));
  await assertFails(adminDb.collection("users").doc(INST_SA_UID).update({
    role: "STUDENT", updatedAt: pastDate(50),
  }));
  await assertFails(adminDb.collection("adminAccessCodes").doc("code_inst_1").update({
    codeHash: "e".repeat(64), requireOnLogin: false, lockedBySuperAdmin: false, updatedByUid: ADMIN_2_UID, updatedAt: pastDate(50),
  }));

  // S11-S12: Unauthenticated and TEACHER/STUDENT/GUEST boundaries
  await assertFails(unauthDb.collection("invites").get());
  await assertFails(coachDb.collection("studentFees").get());
  await assertFails(coachDb.collection("users").get());
  await assertSucceeds(stuDb.collection("studentFees").doc("fee_rb_1").get());
  await assertFails(stuDb.collection("studentFees").doc("fee_rb_1").update({ status: "PAGADO", updatedAt: pastDate(50) }));
  await assertFails(guestDb.collection("invites").get());

  // S13-S15: Self role escalation denied, coach group attendance allowed, cross-group/student attendance denied
  await assertFails(stuDb.collection("users").doc(STU_UID).update({ role: "SUPER_ADMIN", updatedAt: pastDate(40) }));
  await assertFails(coachDb.collection("users").doc(COACH_UID).update({ role: "ADMIN", updatedAt: pastDate(40) }));
  await assertSucceeds(coachDb.collection("attendance").doc("att_rb_1").set({
    sessionId: "sess_rb_1", sessionDate: "2026-05-05", groupId: "grp_rb_1",
    studentUid: STU_UID, studentName: "Alumno Uno", coachUid: COACH_UID,
    status: "PRESENT", recordedByUid: COACH_UID, createdAt: pastDate(100), updatedAt: pastDate(100),
  }));
  await assertFails(stuDb.collection("attendance").doc("att_rb_2").set({
    sessionId: "sess_rb_1", sessionDate: "2026-05-05", groupId: "grp_rb_1",
    studentUid: STU_UID, studentName: "Alumno Uno", coachUid: COACH_UID,
    status: "PRESENT", recordedByUid: STU_UID, createdAt: pastDate(100), updatedAt: pastDate(100),
  }));

  // S16-S18: appSettings public read & SUPER_ADMIN update, non-admin denied; invites delete by SUPER_ADMIN vs ADMIN
  await assertSucceeds(unauthDb.collection("appSettings").doc("main").get());
  await assertFails(coachDb.collection("appSettings").doc("main").update({ whatsappNumber: "999999999", updatedByUid: COACH_UID, updatedAt: pastDate(30) }));
  await assertSucceeds(instSaDb.collection("appSettings").doc("main").update({ whatsappNumber: "934349867", updatedByUid: INST_SA_UID, updatedAt: pastDate(20) }));
  await assertFails(adminDb.collection("invites").doc("inv_inst_admin").delete());
  await assertSucceeds(instSaDb.collection("invites").doc("inv_inst_admin").delete());

  // S19-S21: Parent portal disabled flag enforced, quota doc protection, impersonated auditLog denied
  const parDb = testEnv.authenticatedContext(PAR_UID, { email: "par@sal.pe", email_verified: true }).firestore();
  await assertFails(parDb.collection("guardianLinks").doc("gl_1").set({
    parentUid: PAR_UID, studentUid: STU_UID, relationship: "PADRE", status: "ACTIVE", createdAt: pastDate(50), updatedAt: pastDate(50),
  }));
  await assertFails(stuDb.collection("userCreationQuotas").doc(COACH_UID).get());
  await assertFails(stuDb.collection("userCreationQuotas").doc(STU_UID).delete());
  await assertFails(coachDb.collection("auditLogs").doc("log_impersonate").set({
    actorUid: INST_SA_UID, actorEmail: INST_SA_EMAIL, action: "FAKE", entityType: "users", entityId: STU_UID, outcome: "SUCCESS", createdAt: pastDate(10),
  }));

  // S22: Audit log immutability and izipayServerSecrets total client lock even for SUPER_ADMIN
  await assertFails(instSaDb.collection("auditLogs").doc("log_inst_1").update({ outcome: "TAMPERED" }));
  await assertFails(instSaDb.collection("auditLogs").doc("log_inst_1").delete());
  await assertFails(instSaDb.collection("izipayServerSecrets").get());
});

test("Phase 2 Matrix: All 6 roles (SUPER_ADMIN, ADMIN, TEACHER, STUDENT, PARENT, GUEST) against critical Phase 1/2 collections", async () => {
  const ts = pastDate(5000);
  const SA_UID = "p2_sa_uid";
  const ADM_UID = "p2_admin_uid";
  const TCH_UID = "p2_teacher_uid";
  const STU_UID = "p2_student_uid";
  const PAR_UID = "p2_parent_uid";
  const GST_UID = "p2_guest_uid";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("superAdmins").doc(SA_UID).set({ email: "eltails9000@gmail.com", createdAt: ts });
    await db.collection("admins").doc(ADM_UID).set({ email: "admin.p2@sal.pe", createdAt: ts });
    await db.collection("users").doc(SA_UID).set({ userId: SA_UID, email: "eltails9000@gmail.com", nombres: "Super", apellidos: "Admin", role: "SUPER_ADMIN", status: "ACTIVE", createdAt: ts, updatedAt: ts });
    await db.collection("users").doc(ADM_UID).set({ userId: ADM_UID, email: "admin.p2@sal.pe", nombres: "Admin", apellidos: "Ops", role: "ADMIN", status: "ACTIVE", createdAt: ts, updatedAt: ts });
    await db.collection("users").doc(TCH_UID).set({ userId: TCH_UID, email: "tch.p2@sal.pe", nombres: "Coach", apellidos: "Uno", role: "TEACHER", status: "ACTIVE", createdAt: ts, updatedAt: ts });
    await db.collection("users").doc(STU_UID).set({ userId: STU_UID, email: "stu.p2@sal.pe", nombres: "Alumno", apellidos: "Uno", role: "STUDENT", status: "ACTIVE", createdAt: ts, updatedAt: ts });
    await db.collection("users").doc(PAR_UID).set({ userId: PAR_UID, email: "par.p2@sal.pe", nombres: "Padre", apellidos: "Uno", role: "PARENT", status: "ACTIVE", createdAt: ts, updatedAt: ts });
    await db.collection("users").doc(GST_UID).set({ userId: GST_UID, email: "gst.p2@sal.pe", nombres: "Visita", apellidos: "Uno", role: "GUEST", status: "ACTIVE", createdAt: ts, updatedAt: ts });

    await db.collection("appSettings").doc("main").set({
      timezone: "America/Lima", academyName: "Sports Athletic Lambayeque",
      pushConfigured: false, emailConfigured: false, parentPortalEnabled: true,
      updatedByUid: SA_UID, updatedAt: ts,
    });
    await db.collection("guardianLinks").doc(`gl_${PAR_UID}_${STU_UID}`).set({
      guardianUid: PAR_UID, guardianName: "Padre Uno", guardianEmail: "par.p2@sal.pe",
      studentUid: STU_UID, studentName: "Alumno Uno", relationship: "PADRE",
      status: "ACTIVE", verifiedByUid: SA_UID, verifiedByName: "Super Admin",
      createdAt: ts, updatedAt: ts,
    });
    await db.collection("studentFees").doc("fee_p2_1").set({
      studentUid: STU_UID, studentName: "Alumno Uno", month: 12, year: 2026,
      originalAmountPen: 120, finalAmountPen: 120, dueDate: "2026-12-28",
      status: "PENDIENTE", createdAt: ts, updatedAt: ts,
    });
    await db.collection("studentRequests").doc("req_p2_1").set({
      studentUid: STU_UID, studentName: "Alumno Uno", requestType: "JUSTIFICACION",
      subject: "Viaje", details: "Competencia escolar", status: "PENDING",
      createdAt: ts, updatedAt: ts,
    });
    await db.collection("userNotifications").doc("notif_p2_1").set({
      recipientUid: STU_UID, senderUid: SA_UID, title: "Cuota", message: "Detalle",
      category: "GENERAL", isRead: false, createdAt: ts,
    });
    await db.collection("notificationDispatchLogs").doc("dlog_p2_1").set({
      targetUid: STU_UID, status: "SENT", createdAt: ts,
    });
    await db.collection("tournaments").doc("trn_p2_open").set({
      name: "Copa Verano", disciplineId: "disc_1", disciplineName: "Basquet",
      categoryId: "cat_1", categoryName: "U14", seasonLabel: "2026",
      format: "ROUND_ROBIN", status: "OPEN", startDate: "2026-12-20", endDate: "2026-12-30",
      venue: "Coliseo", description: "Torneo oficial", groupCount: 2,
      pointsWin: 3, pointsDraw: 1, pointsLoss: 0, publicVisible: true,
      createdByUid: SA_UID, createdAt: ts, updatedAt: ts,
    });
  });

  const saDb = testEnv.authenticatedContext(SA_UID, { email: "eltails9000@gmail.com", email_verified: true }).firestore();
  const admDb = testEnv.authenticatedContext(ADM_UID, { email: "admin.p2@sal.pe", email_verified: true }).firestore();
  const tchDb = testEnv.authenticatedContext(TCH_UID, { email: "tch.p2@sal.pe", email_verified: true }).firestore();
  const stuDb = testEnv.authenticatedContext(STU_UID, { email: "stu.p2@sal.pe", email_verified: true }).firestore();
  const parDb = testEnv.authenticatedContext(PAR_UID, { email: "par.p2@sal.pe", email_verified: true }).firestore();
  const gstDb = testEnv.authenticatedContext(GST_UID, { email: "gst.p2@sal.pe", email_verified: true }).firestore();
  const unverifiedDb = testEnv.authenticatedContext(SA_UID, { email: "eltails9000@gmail.com", email_verified: false }).firestore();

  // Unverified email (AUTHENTICATION_FAILED gate in rules) is denied even for SUPER_ADMIN
  await assertFails(unverifiedDb.collection("studentFees").get());
  await assertFails(unverifiedDb.collection("users").doc(SA_UID).collection("fcmTokens").doc("a".repeat(32)).set({
    userId: SA_UID, token: "fcm_token_placeholder_0123456789", platform: "ANDROID", activeUid: SA_UID, updatedAt: pastDate(50),
  }));

  // SUPER_ADMIN & ADMIN read all administrative/operational collections cleanly
  for (const privilegedDb of [saDb, admDb]) {
    for (const col of [
      "studentFees", "studentRequests", "userNotifications", "sportsTopsEntries",
      "playerRankings", "teamCallUps", "tournaments", "studentAchievements",
      "sportsTvItems", "notificationDispatchLogs", "announcements", "notificationDeliveries"
    ]) {
      await assertSucceeds(privilegedDb.collection(col).get());
    }
  }

  // Own FCM token 5-field schema succeeds for active verified user, extra fields fail
  await assertSucceeds(
    saDb.collection("users").doc(SA_UID).collection("fcmTokens").doc("a".repeat(32)).set({
      userId: SA_UID, token: "fcm_token_valid_value_1234567890", platform: "ANDROID", activeUid: SA_UID, updatedAt: pastDate(50),
    })
  );
  await assertFails(
    saDb.collection("users").doc(SA_UID).collection("fcmTokens").doc("b".repeat(32)).set({
      userId: SA_UID, token: "fcm_token_valid_value_1234567890", platform: "ANDROID", activeUid: SA_UID, updatedAt: pastDate(50), extraField: true,
    })
  );

  // TEACHER: zero financial/dispatchLog/request access; allowed scoped sportsTopsEntries & tournaments whereIn
  await assertFails(tchDb.collection("studentFees").get());
  await assertFails(tchDb.collection("studentRequests").get());
  await assertFails(tchDb.collection("notificationDispatchLogs").get());
  await assertSucceeds(tchDb.collection("sportsTopsEntries").where("visibleToTeachers", "==", true).get());
  await assertSucceeds(tchDb.collection("tournaments").where("status", "in", ["OPEN", "IN_PROGRESS", "COMPLETED", "CANCELLED"]).get());

  // STUDENT: scoped fees/requests/notifications/callUps/rankings; unscoped list denied
  await assertFails(stuDb.collection("studentFees").get());
  await assertSucceeds(stuDb.collection("studentFees").where("studentUid", "==", STU_UID).get());
  await assertSucceeds(stuDb.collection("studentRequests").where("studentUid", "==", STU_UID).get());
  await assertSucceeds(stuDb.collection("userNotifications").where("recipientUid", "==", STU_UID).get());
  await assertSucceeds(stuDb.collection("teamCallUps").where("status", "in", ["PUBLISHED", "CONFIRMED", "COMPLETED"]).where("participantUids", "array-contains", STU_UID).get());
  await assertSucceeds(stuDb.collection("playerRankings").where("status", "==", "APPROVED_PUBLISHED").where("participantUids", "array-contains", STU_UID).get());

  // PARENT: allowed linked child's fees when guardianLink ACTIVE & parentPortalEnabled; denied other students or dispatchLogs
  await assertSucceeds(parDb.collection("studentFees").where("studentUid", "==", STU_UID).get());
  await assertFails(parDb.collection("studentFees").where("studentUid", "==", "other_student").get());
  await assertFails(parDb.collection("notificationDispatchLogs").get());

  // GUEST: denied private collections; allowed public tournaments & public sportsTvItems queries
  await assertFails(gstDb.collection("studentFees").get());
  await assertFails(gstDb.collection("studentRequests").get());
  await assertFails(gstDb.collection("notificationDispatchLogs").get());
  await assertSucceeds(gstDb.collection("tournaments").where("publicVisible", "==", true).get());
  await assertSucceeds(gstDb.collection("sportsTvItems").where("published", "==", true).where("visibility", "==", "PUBLIC").get());
});






