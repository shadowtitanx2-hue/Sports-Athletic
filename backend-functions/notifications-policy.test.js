const test = require("node:test");
const assert = require("node:assert/strict");
const {
  isEligibleRecipient,
  resolveChannelId,
  sanitizeLockscreenCopy,
  resolveAllowedByPreferences,
  buildStableDedupeKey,
  buildPushMessagePayload,
  summarizeDispatchResults,
  buildEventCopy,
} = require("./notifications-policy");

const admin1 = { uid: "admin_1", role: "ADMIN", status: "ACTIVE", emailVerified: true };
const admin2 = { uid: "admin_2", role: "ADMIN", status: "ACTIVE", emailVerified: true };
const superAdmin = { uid: "super_1", role: "SUPER_ADMIN", status: "ACTIVE", emailVerified: true };
const teacher = { uid: "teacher_1", role: "TEACHER", status: "ACTIVE", emailVerified: true, groupId: "grp_a" };
const student = { uid: "student_1", role: "STUDENT", status: "ACTIVE", emailVerified: true, groupId: "grp_a" };
const studentOtherGroup = { uid: "student_2", role: "STUDENT", status: "ACTIVE", emailVerified: true, groupId: "grp_b" };
const parent = { uid: "parent_1", role: "PARENT", status: "ACTIVE", emailVerified: true };
const guest = { uid: "guest_1", role: "GUEST", status: "ACTIVE", emailVerified: true };
const unverified = { uid: "unver_1", role: "STUDENT", status: "ACTIVE", emailVerified: false };
const suspended = { uid: "susp_1", role: "STUDENT", status: "SUSPENDED", emailVerified: true };
const inactive = { uid: "inact_1", role: "STUDENT", status: "INACTIVE", emailVerified: true };

test("1. ADMIN creator receives own publication on ALL audience", () => {
  assert.equal(isEligibleRecipient(admin1, { targetAudience: "ALL", creatorUid: "admin_1" }), true);
});

test("2. SUPER_ADMIN creator receives own publication on ALL and scoped audiences", () => {
  assert.equal(isEligibleRecipient(superAdmin, { targetAudience: "ALL", creatorUid: "super_1" }), true);
  assert.equal(isEligibleRecipient(superAdmin, { targetAudience: "GROUP", groupId: "grp_a", creatorUid: "super_1" }), true);
  assert.equal(isEligibleRecipient(superAdmin, { targetAudience: "STUDENTS", creatorUid: "super_1" }), true);
});

test("3. ADMIN_1 publication notifies ADMIN_2", () => {
  assert.equal(isEligibleRecipient(admin2, { targetAudience: "ALL", creatorUid: "admin_1" }), true);
  assert.equal(isEligibleRecipient(admin2, { targetAudience: "GROUP", groupId: "grp_a", creatorUid: "admin_1" }), true);
});

test("4. TEACHER receives publication for ALL and TEACHERS", () => {
  assert.equal(isEligibleRecipient(teacher, { targetAudience: "ALL", creatorUid: "admin_1" }), true);
  assert.equal(isEligibleRecipient(teacher, { targetAudience: "TEACHERS", creatorUid: "admin_1" }), true);
});

test("5. STUDENT receives publication for ALL, STUDENTS, and matching GROUP only", () => {
  assert.equal(isEligibleRecipient(student, { targetAudience: "ALL", creatorUid: "admin_1" }), true);
  assert.equal(isEligibleRecipient(student, { targetAudience: "STUDENTS", creatorUid: "admin_1" }), true);
  assert.equal(isEligibleRecipient(student, { targetAudience: "GROUP", groupId: "grp_a", creatorUid: "admin_1" }), true);
  assert.equal(isEligibleRecipient(studentOtherGroup, { targetAudience: "GROUP", groupId: "grp_a", creatorUid: "admin_1" }), false);
});

test("6. PARENT is excluded when parentPortalEnabled is false and included only when true", () => {
  assert.equal(isEligibleRecipient(parent, { targetAudience: "ALL", parentPortalEnabled: false }), false);
  assert.equal(isEligibleRecipient(parent, { targetAudience: "ALL", parentPortalEnabled: true }), true);
});

test("7-10. GUEST, unverified, suspended, and inactive users are strictly excluded", () => {
  assert.equal(isEligibleRecipient(guest, { targetAudience: "ALL" }), false);
  assert.equal(isEligibleRecipient(unverified, { targetAudience: "ALL" }), false);
  assert.equal(isEligibleRecipient(suspended, { targetAudience: "ALL" }), false);
  assert.equal(isEligibleRecipient(inactive, { targetAudience: "ALL" }), false);
});

test("11. Category channel mapping matches required thematic channels", () => {
  assert.equal(resolveChannelId("ANNOUNCEMENTS"), "announcements_channel");
  assert.equal(resolveChannelId("TRAININGS"), "trainings_channel");
  assert.equal(resolveChannelId("TOURNAMENTS"), "tournaments_channel");
  assert.equal(resolveChannelId("CALL_UPS"), "call_ups_channel");
  assert.equal(resolveChannelId("SPORTS_TV"), "sports_tv_channel");
  assert.equal(resolveChannelId("ADMINISTRATIVE"), "administrative_channel");
  assert.equal(resolveChannelId("GENERAL"), "general_channel");
  assert.equal(resolveChannelId("PAYMENT_CONFIRMATION", true), "fees_privacy_channel");
});

test("12. Stable dedupe keys prevent duplicate retries across events", () => {
  const k1 = buildStableDedupeKey("ANNOUNCEMENT", "ann_123", "v1", "admin_1");
  const k2 = buildStableDedupeKey("ANNOUNCEMENT", "ann_123", "v1", "admin_1");
  const k3 = buildStableDedupeKey("ANNOUNCEMENT", "ann_123", "v2", "admin_1");
  assert.equal(k1, k2);
  assert.notEqual(k1, k3);
});

test("13. Multi-device partial failures clean up only invalid tokens and keep honest status", () => {
  const tokens = [
    { ref: "tok_1", token: "valid_token_aaaaaaaaaaaaaaaa" },
    { ref: "tok_2", token: "stale_token_bbbbbbbbbbbbbbbb" },
    { ref: "tok_3", token: "valid_token_cccccccccccccccc" },
  ];
  const response = {
    responses: [
      { success: true },
      { success: false, error: { code: "messaging/registration-token-not-registered" } },
      { success: true },
    ],
  };
  const summary = summarizeDispatchResults(tokens, response);
  assert.equal(summary.totalTokens, 3);
  assert.equal(summary.acceptedByFcm, 2);
  assert.equal(summary.failedCount, 1);
  assert.equal(summary.invalidTokenCount, 1);
  assert.deepEqual(summary.invalidTokenDocs.map((d) => d.ref), ["tok_2"]);
  assert.equal(summary.status, "PARTIAL_FCM_ACCEPTED");
  assert.match(summary.deliveryNote, /no confirma recepción física/i);
});

test("14. Category preferences allow mandatory notices while respecting muted optional categories", () => {
  assert.equal(resolveAllowedByPreferences({ allowPush: false }, "TOURNAMENTS", false), false);
  assert.equal(resolveAllowedByPreferences({ allowPush: true, mutedCategories: ["SPORTS_TV"] }, "SPORTS_TV", false), false);
  assert.equal(resolveAllowedByPreferences({ allowPush: true, mutedCategories: ["SPORTS_TV"] }, "SPORTS_TV", true), true);
  assert.equal(resolveAllowedByPreferences({ allowPush: true, mutedCategories: ["SPORTS_TV"] }, "TOURNAMENTS", false), true);
});

test("15. Data-only FCM payload carries dedupeKey, high priority, and sanitized lockscreen summary", () => {
  const payload = buildPushMessagePayload({
    targetUid: "student_1",
    dedupeKey: "fee_paid_1",
    eventType: "FEE_PAID",
    entityId: "fee_1",
    title: "Mensualidad confirmada",
    body: "Monto S/ 150.00 pagado",
    category: "PAYMENT_CONFIRMATION",
    targetTab: "PAYMENTS",
    isSensitiveFee: true,
  });
  assert.equal("notification" in payload, false);
  assert.equal(payload.android.priority, "high");
  assert.equal(payload.data.dedupeKey, "fee_paid_1");
  assert.equal(payload.data.sensitiveFee, "true");
  assert.doesNotMatch(payload.data.publicSummary, /150/);
  assert.doesNotMatch(sanitizeLockscreenCopy("CALL_UPS"), /Juan|Pedro|S\//i);
});

test("16. Event copy helpers return clear Spanish titles for sports and training events", () => {
  assert.match(buildEventCopy("TOURNAMENT_PUBLISHED", "Copa Lambayeque").title, /torneo/i);
  assert.match(buildEventCopy("TRAINING_UPDATED", "Sub-15").title, /actualizado/i);
  assert.match(buildEventCopy("TRAINING_CANCELLED", "Sub-15").title, /cancelado/i);
  assert.match(buildEventCopy("CALL_UP_PUBLISHED", "Fecha 3").title, /convocatoria/i);
  assert.match(buildEventCopy("SPORTS_TV_PUBLISHED", "Resumen").title, /SPORTS TV/i);
});
