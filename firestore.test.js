const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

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

  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID).firestore();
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
  const teacherDb = testEnv.authenticatedContext(TEACHER_UID).firestore();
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

  const studentADb = testEnv.authenticatedContext(STUDENT_A_UID).firestore();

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

  const teacherDb = testEnv.authenticatedContext(TEACHER_UID).firestore();
  const studentDb = testEnv.authenticatedContext(STUDENT_A_UID).firestore();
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




