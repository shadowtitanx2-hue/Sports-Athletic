import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import http from 'node:http';
import { createDbClient, type DbClient } from '../src/db/pool.js';
import { runMigrations } from '../src/db/migrate.js';
import { loadConfig } from '../src/config.js';
import { createApp } from '../src/app.js';
import { sanitizeAuditText } from '../src/audit/auditService.js';
import { generateSecureAccessCode, sha256Hex } from '../src/auth/ownership.js';
import { migrateFirestoreExportToPostgres, type FirestoreExportBundle } from '../src/migrators/firestoreToPostgresMigrator.js';
import type { TokenVerifier, VerifiedIdentity } from '../src/auth/firebaseAdmin.js';

class MockTokenVerifier implements TokenVerifier {
  private readonly tokens = new Map<string, VerifiedIdentity>();

  register(token: string, identity: VerifiedIdentity) {
    this.tokens.set(token, identity);
  }

  async verifyIdToken(idToken: string): Promise<VerifiedIdentity> {
    const found = this.tokens.get(idToken);
    if (!found) throw new Error('Invalid token');
    return found;
  }
}

async function startTestServer(
  db: DbClient,
  verifier: TokenVerifier,
  extraEnv: Record<string, string> = {},
  rateLimitStore?: { increment(key: string, windowMs: number): Promise<{ count: number; resetAtMs: number }> | { count: number; resetAtMs: number } }
) {
  const config = loadConfig({
    NODE_ENV: 'test',
    PORT: '0',
    PG_TEST_DRIVER: 'pglite',
    QR_SIGNING_SECRET: 'test-secret-minimum-32-characters-long',
    IZIPAY_LIVE_ENABLED: 'false',
    PARENT_PORTAL_ENABLED: 'false',
    RATE_LIMIT_MAX_REQUESTS: '500',
    ...extraEnv,
  });
  const app = createApp({ db, config, tokenVerifier: verifier, rateLimitStore });
  const server = http.createServer(app);
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const port = (server.address() as { port: number }).port;

  return {
    async req(method: string, path: string, token?: string, body?: unknown) {
      const headers: Record<string, string> = {};
      if (token) headers.Authorization = `Bearer ${token}`;
      if (body !== undefined) headers['Content-Type'] = 'application/json';
      const res = await fetch(`http://127.0.0.1:${port}${path}`, {
        method,
        headers,
        body: body !== undefined ? JSON.stringify(body) : undefined,
      });
      const json = (await res.json().catch(() => ({}))) as Record<string, unknown>;
      return { status: res.status, body: json };
    },
    close: () => new Promise<void>((resolve) => server.close(() => resolve())),
  };
}

async function seedFixture(db: DbClient, verifier: MockTokenVerifier) {
  const users: Array<[string, string, string, string]> = [
    ['sa_1', 'sa@example.invalid', 'Super Admin', 'SUPER_ADMIN'],
    ['adm_1', 'adm1@example.invalid', 'Admin One', 'ADMIN'],
    ['adm_2', 'adm2@example.invalid', 'Admin Two', 'ADMIN'],
    ['tea_a', 'teaa@example.invalid', 'Teacher A', 'TEACHER'],
    ['tea_b', 'teab@example.invalid', 'Teacher B', 'TEACHER'],
    ['stu_a', 'stua@example.invalid', 'Juan Carlos Pérez', 'STUDENT'],
    ['stu_b', 'stub@example.invalid', 'María López', 'STUDENT'],
    ['par_ok', 'parok@example.invalid', 'Parent Consented', 'PARENT'],
    ['par_no', 'parno@example.invalid', 'Parent Unconsented', 'PARENT'],
    ['guest_1', 'guest@example.invalid', 'Guest User', 'GUEST'],
  ];
  for (const [uid, email, name, role] of users) {
    await db.query(
      `INSERT INTO users (uid, email, display_name, phone, role, status, email_verified)
       VALUES ($1, $2, $3, '999111222', $4, 'ACTIVE', TRUE)`,
      [uid, email, name, role]
    );
    verifier.register(`tok_${uid}`, {
      uid,
      email,
      emailVerified: true,
      displayName: name,
      tokenIssuedAtSec: 1,
      expiresAtSec: 9999999999,
    });
  }

  await db.query(`INSERT INTO disciplines (id, name, slug) VALUES ('disc_1', 'Fútbol', 'futbol')`);
  await db.query(
    `INSERT INTO categories (id, discipline_id, name) VALUES ('cat_1', 'disc_1', 'Sub-14')`
  );
  await db.query(`INSERT INTO facilities (id, name) VALUES ('fac_1', 'Cancha Principal')`);
  await db.query(
    `INSERT INTO teacher_profiles (uid, full_name, specialty)
     VALUES ('tea_a', 'Teacher A', 'Fútbol'), ('tea_b', 'Teacher B', 'Fútbol')`
  );
  await db.query(
    `INSERT INTO training_groups (id, name, discipline_id, category_id, facility_id, teacher_uid)
     VALUES ('grp_a', 'Grupo A', 'disc_1', 'cat_1', 'fac_1', 'tea_a'),
            ('grp_b', 'Grupo B', 'disc_1', 'cat_1', 'fac_1', 'tea_b')`
  );
  await db.query(
    `INSERT INTO student_profiles (uid, full_name, discipline_id, category_id, group_id)
     VALUES ('stu_a', 'Juan Carlos Pérez', 'disc_1', 'cat_1', 'grp_a'),
            ('stu_b', 'María López', 'disc_1', 'cat_1', 'grp_b')`
  );
  await db.query(
    `INSERT INTO guardian_links (id, parent_uid, student_uid, status, can_view_attendance, can_view_finance, can_view_performance)
     VALUES ('gl_ok', 'par_ok', 'stu_a', 'ACTIVE', TRUE, TRUE, TRUE),
            ('gl_no', 'par_no', 'stu_a', 'ACTIVE', TRUE, TRUE, TRUE)`
  );
  await db.query(
    `INSERT INTO guardian_consents (id, parent_uid, student_uid, consent_version, accepted, accepted_at, revoked_at)
     VALUES ('gc_ok', 'par_ok', 'stu_a', '1.0', TRUE, NOW(), NULL),
            ('gc_rev', 'par_no', 'stu_a', '1.0', TRUE, NOW() - INTERVAL '2 days', NOW() - INTERVAL '1 day')`
  );
}

test('C-1, C-3, C-4, C-5: ownership docente estricto en planes, live sessions, lineups, call-ups, rankings, torneos e incidencias', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockTokenVerifier();
  await seedFixture(db, verifier);

  await db.query(
    `INSERT INTO training_plans (id, group_id, teacher_uid, title, session_date, status)
     VALUES ('plan_a', 'grp_a', 'tea_a', 'Plan A', '2026-12-28', 'DRAFT')`
  );
  await db.query(
    `INSERT INTO live_sports_sessions (id, title, group_id, discipline_id, created_by_uid, status)
     VALUES ('live_a', 'Partido A', 'grp_a', 'disc_1', 'tea_a', 'LIVE')`
  );
  await db.query(
    `INSERT INTO team_call_ups (id, group_id, title, event_date, created_by_uid)
     VALUES ('cup_a', 'grp_a', 'Convocatoria A', '2026-12-29T10:00:00Z', 'tea_a')`
  );
  await db.query(
    `INSERT INTO team_lineups (id, group_id, formation, created_by_uid)
     VALUES ('lnp_a', 'grp_a', '4-3-3', 'tea_a')`
  );
  await db.query(
    `INSERT INTO tournaments (id, name, start_date, created_by_uid) VALUES ('trn_1', 'Copa Norte', '2026-12-28', 'sa_1')`
  );
  await db.query(
    `INSERT INTO tournament_teams (id, tournament_id, name, group_id)
     VALUES ('tt_a', 'trn_1', 'Equipo A', 'grp_a'), ('tt_b', 'trn_1', 'Equipo Rival', NULL)`
  );
  await db.query(
    `INSERT INTO tournament_matches (id, tournament_id, home_team_id, away_team_id, match_date, status, result_version)
     VALUES ('tm_1', 'trn_1', 'tt_a', 'tt_b', '2026-12-29T15:00:00Z', 'SCHEDULED', 1)`
  );
  await db.query(
    `INSERT INTO announcements (id, title, body, audience_role, group_id, published_by_uid)
     VALUES ('ann_a', 'Aviso Grupo A', 'Solo grupo A', 'STUDENT', 'grp_a', 'sa_1')`
  );

  const srv = await startTestServer(db, verifier);
  try {
    // C-1: training plans
    assert.equal((await srv.req('PUT', '/api/v1/sports/training-plans/plan_a', 'tok_tea_b', { title: 'Hack', sessionDate: '2026-12-28' })).status, 403);
    assert.equal((await srv.req('PATCH', '/api/v1/sports/training-plans/plan_a/status', 'tok_tea_b', { status: 'PUBLISHED' })).status, 403);
    assert.equal((await srv.req('DELETE', '/api/v1/sports/training-plans/plan_a', 'tok_tea_b')).status, 403);
    assert.equal((await srv.req('PUT', '/api/v1/sports/training-plans/missing_plan', 'tok_tea_a', { title: 'Missing Plan', sessionDate: '2026-12-28' })).status, 404);
    assert.equal((await srv.req('PUT', '/api/v1/sports/training-plans/plan_a', 'tok_tea_a', { title: 'Plan A Editado', sessionDate: '2026-12-28' })).status, 200);
    assert.equal((await srv.req('DELETE', '/api/v1/sports/training-plans/plan_a', 'tok_tea_a')).status, 200);

    // C-3: live sessions, rankings, achievements, dispatch, tournaments teams, announcement versions
    assert.equal((await srv.req('PATCH', '/api/v1/sports/live-sessions/live_a/status', 'tok_tea_b', { status: 'PAUSED' })).status, 403);
    assert.equal((await srv.req('POST', '/api/v1/sports/live-sessions/live_a/events', 'tok_tea_b', { eventType: 'GOAL' })).status, 403);
    assert.equal((await srv.req('PATCH', '/api/v1/sports/live-sessions/missing_live/status', 'tok_tea_a', { status: 'PAUSED' })).status, 404);
    assert.equal((await srv.req('POST', '/api/v1/sports/live-sessions/live_a/events', 'tok_tea_a', { eventType: 'GOAL', playerUid: 'stu_b' })).status, 403);
    assert.equal((await srv.req('POST', '/api/v1/sports/live-sessions/live_a/events', 'tok_tea_a', { eventType: 'GOAL', playerUid: 'stu_a' })).status, 201);
    assert.equal((await srv.req('PATCH', '/api/v1/sports/live-sessions/live_a/status', 'tok_tea_a', { status: 'PAUSED' })).status, 200);
    assert.equal((await srv.req('POST', '/api/v1/sports/rankings', 'tok_tea_a', { season: '2026', studentUid: 'stu_b', points: 50 })).status, 403);
    assert.equal((await srv.req('POST', '/api/v1/sports/achievements', 'tok_tea_a', { studentUid: 'stu_b', title: 'MVP' })).status, 403);
    assert.equal((await srv.req('POST', '/api/v1/notifications/dispatch', 'tok_tea_a', { targetUids: ['stu_b'], title: 'Hi', body: 'Test' })).status, 403);
    assert.equal((await srv.req('POST', '/api/v1/sports/tournaments/trn_1/teams', 'tok_tea_a', { name: 'Sin Grupo' })).status, 403);
    assert.equal((await srv.req('POST', '/api/v1/sports/tournaments/trn_1/teams', 'tok_tea_a', { name: 'Ajeno', groupId: 'grp_b' })).status, 403);
    assert.equal((await srv.req('GET', '/api/v1/notifications/announcements/ann_a/versions', 'tok_stu_b')).status, 403);
    assert.equal((await srv.req('GET', '/api/v1/notifications/announcements/ann_a/versions', 'tok_tea_b')).status, 403);
    assert.equal((await srv.req('GET', '/api/v1/notifications/announcements/ann_a/versions', 'tok_stu_a')).status, 200);

    // C-4: call-ups & lineups cross-group overwrite and delete ownership
    assert.equal((await srv.req('POST', '/api/v1/sports/call-ups', 'tok_tea_b', { id: 'cup_a', groupId: 'grp_b', title: 'Overwrite', eventDate: '2026-12-29T10:00:00Z' })).status, 403);
    assert.equal((await srv.req('POST', '/api/v1/sports/lineups', 'tok_tea_b', { id: 'lnp_a', groupId: 'grp_b', formation: '5-4-1' })).status, 403);
    assert.equal((await srv.req('DELETE', '/api/v1/sports/lineups/lnp_a', 'tok_tea_b')).status, 403);
    assert.equal((await srv.req('DELETE', '/api/v1/sports/lineups/missing_lnp', 'tok_tea_a')).status, 404);
    assert.equal((await srv.req('DELETE', '/api/v1/sports/lineups/lnp_a', 'tok_tea_a')).status, 200);

    // C-5: tournament match score & incidents ownership
    assert.equal((await srv.req('PATCH', '/api/v1/sports/tournament-matches/tm_1/score', 'tok_tea_b', { homeScore: 2, awayScore: 0, status: 'LIVE', expectedVersion: 1 })).status, 403);
    assert.equal((await srv.req('PATCH', '/api/v1/sports/tournament-matches/tm_1/score', 'tok_tea_a', { homeScore: 1, awayScore: 0, status: 'LIVE', expectedVersion: 1 })).status, 200);
    assert.equal((await srv.req('POST', '/api/v1/sports/incidents', 'tok_tea_a', { studentUid: 'stu_b', groupId: 'grp_a', severity: 'LOW', description: 'Molestia' })).status, 403);
  } finally {
    await srv.close();
    await db.close();
  }
});

test('C-2: retos impiden autoverificación estudiantil y auditan revisión docente/admin por grupo', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockTokenVerifier();
  await seedFixture(db, verifier);
  await db.query(
    `INSERT INTO academy_challenges (id, title, created_by_uid) VALUES ('chl_1', 'Dominadas', 'sa_1')`
  );

  const srv = await startTestServer(db, verifier);
  try {
    assert.equal((await srv.req('PATCH', '/api/v1/sports/challenges/chl_1/progress', 'tok_stu_a', { status: 'VERIFIED' })).status, 403);
    assert.equal((await srv.req('PATCH', '/api/v1/sports/challenges/chl_1/progress', 'tok_stu_a', { status: 'REJECTED' })).status, 403);
    assert.equal((await srv.req('PATCH', '/api/v1/sports/challenges/chl_1/progress', 'tok_stu_a', { status: 'SUBMITTED', studentUid: 'stu_b' })).status, 403);
    assert.equal((await srv.req('PATCH', '/api/v1/sports/challenges/chl_1/progress', 'tok_stu_a', { status: 'SUBMITTED', note: 'Video listo' })).status, 200);

    // Teacher B cannot view or review Student A
    const teaBList = await srv.req('GET', '/api/v1/sports/challenges/participations', 'tok_tea_b');
    assert.equal(teaBList.status, 200);
    assert.equal((teaBList.body.items as unknown[]).length, 0);
    assert.equal((await srv.req('PATCH', '/api/v1/sports/challenges/chl_1/progress', 'tok_tea_b', { studentUid: 'stu_a', status: 'VERIFIED' })).status, 403);

    // Teacher A can view and verify Student A with audit log
    const teaAList = await srv.req('GET', '/api/v1/sports/challenges/participations', 'tok_tea_a');
    assert.equal(teaAList.status, 200);
    assert.equal((teaAList.body.items as unknown[]).length, 1);
    assert.equal((await srv.req('PATCH', '/api/v1/sports/challenges/chl_1/progress', 'tok_tea_a', { studentUid: 'stu_a', status: 'VERIFIED' })).status, 200);

    // Student cannot downgrade already VERIFIED participation
    const afterRes = await srv.req('PATCH', '/api/v1/sports/challenges/chl_1/progress', 'tok_stu_a', { status: 'JOINED' });
    assert.equal(afterRes.status, 200);
    assert.equal((afterRes.body.item as { status: string }).status, 'VERIFIED');

    // Audit log recorded
    const aud = await db.query<{ c: string }>(
      "SELECT COUNT(*)::text AS c FROM audit_logs WHERE action = 'CHALLENGE_PARTICIPATION_REVIEWED'"
    );
    assert.equal(Number(aud.rows[0]?.c || '0'), 1);

    // Parent & Guest denied from participations list
    assert.equal((await srv.req('GET', '/api/v1/sports/challenges/participations', 'tok_par_ok')).status, 403);
    assert.equal((await srv.req('GET', '/api/v1/sports/challenges/participations', 'tok_guest_1')).status, 403);
  } finally {
    await srv.close();
    await db.close();
  }
});

test('C-6, C-8, C-9, C-11, C-12, C-15 y sanitización de SALSA- en audit logs', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockTokenVerifier();
  await seedFixture(db, verifier);

  await db.query(
    `UPDATE app_settings
     SET izipay_merchant_id = 'MERCHANT_DEMO_1',
         izipay_public_key = 'PUBKEY_DEMO_1',
         izipay_endpoint = 'https://api.micuentaweb.pe'
     WHERE id = 'main'`
  );
  const cAdm = generateSecureAccessCode();
  const cTea = generateSecureAccessCode();
  const cSa = generateSecureAccessCode();
  await db.query(
    `INSERT INTO admin_access_codes (id, code_hash, code_prefix, role, target_email, status, max_uses, uses_count, expires_at, created_by_uid)
     VALUES ('ac_adm2', $1, 'PRE1', 'ADMIN', 'adm2@example.invalid', 'ACTIVE', 1, 0, NOW() + INTERVAL '5 days', 'sa_1'),
            ('ac_tea',  $2, 'PRE2', 'TEACHER', 'teaa@example.invalid', 'ACTIVE', 1, 0, NOW() + INTERVAL '5 days', 'adm_1'),
            ('ac_sa',   $3, 'PRE3', 'ADMIN', 'sa@example.invalid', 'ACTIVE', 1, 0, NOW() + INTERVAL '5 days', 'sa_1')`,
    [sha256Hex(cAdm), sha256Hex(cTea), sha256Hex(cSa)]
  );
  await db.query(
    `INSERT INTO invites (id, code_preview, token_hash, role, invited_email, invited_name, status, expires_at, created_by_uid)
     VALUES ('inv_1', 'SAL-XXXX', 'secret_hash_should_not_leak', 'STUDENT', 'nuevo@example.invalid', 'Nuevo', 'PENDING', NOW() + INTERVAL '5 days', 'adm_1')`
  );
  await db.query(
    `INSERT INTO sports_tops_entries (id, period_key, discipline_id, student_uid, student_name, metric_label, metric_value, rank_position, published)
     VALUES ('top_1', '2026-12', 'disc_1', 'stu_a', 'Juan Carlos Pérez', 'Puntos', 99, 1, TRUE)`
  );

  // Redaction of recovery codes
  const redacted = sanitizeAuditText('Intentó usar SALSA-ABCD-EFGH-1234 y luego salió');
  assert.equal(redacted.includes('SALSA-ABCD-EFGH-1234'), false);
  assert.equal(redacted.includes('[REDACTED_CODE]'), true);

  const srv = await startTestServer(db, verifier);
  try {
    // C-6: ADMIN cannot modify another ADMIN or demote self; omitted phone is preserved
    assert.equal((await srv.req('PUT', '/api/v1/users/adm_2', 'tok_adm_1', { displayName: 'Hijack' })).status, 403);
    assert.equal((await srv.req('PUT', '/api/v1/users/adm_1', 'tok_adm_1', { displayName: 'Admin One', role: 'STUDENT' })).status, 403);
    const selfUpdate = await srv.req('PUT', '/api/v1/users/adm_1', 'tok_adm_1', { displayName: 'Admin Uno' });
    assert.equal(selfUpdate.status, 200);
    assert.equal((selfUpdate.body.user as { phone: string }).phone, '999111222');

    // C-8: /academy/settings masks Izipay identifiers from regular ADMIN, visible to SUPER_ADMIN
    const admSet = await srv.req('GET', '/api/v1/academy/settings', 'tok_adm_1');
    assert.equal(admSet.status, 200);
    const admData = admSet.body.settings as Record<string, unknown>;
    assert.equal(admData.izipay_configured, true);
    assert.equal('izipay_merchant_id' in admData, false);
    assert.equal('izipay_public_key' in admData, false);
    const saSet = await srv.req('GET', '/api/v1/academy/settings', 'tok_sa_1');
    assert.equal(saSet.status, 200);
    const saData = saSet.body.settings as Record<string, unknown>;
    assert.equal(saData.izipay_merchant_id, 'MERCHANT_DEMO_1');

    // C-9: ZodError returns 400 VALIDATION_ERROR instead of 500
    const badStatus = await srv.req('PATCH', '/api/v1/sports/training-plans/nonexistent/status', 'tok_adm_1', { status: 'INVALID_ENUM' });
    assert.equal(badStatus.status, 400);
    assert.equal((badStatus.body.error as { code?: string }).code, 'VALIDATION_ERROR');
    const badRank = await srv.req('POST', '/api/v1/sports/rankings', 'tok_adm_1', { season: 'x', points: -99 });
    assert.equal(badRank.status, 400);
    assert.equal((badRank.body.error as { code?: string }).code, 'VALIDATION_ERROR');

    // C-11: ADMIN only sees own/non-ADMIN codes created by self, never code_hash
    const admCodes = await srv.req('GET', '/api/v1/auth/admin-access-codes', 'tok_adm_1');
    assert.equal(admCodes.status, 200);
    const items = admCodes.body.items as Array<Record<string, unknown>>;
    assert.equal(items.some((r) => r.id === 'ac_adm2'), false);
    assert.equal(items.some((r) => r.id === 'ac_sa'), false);
    assert.equal(items.some((r) => r.id === 'ac_tea'), true);
    assert.equal(items.every((r) => !('code_hash' in r)), true);

    // C-12: GET /auth/invites omits token_hash
    const invites = await srv.req('GET', '/api/v1/auth/invites', 'tok_adm_1');
    assert.equal(invites.status, 200);
    const invItems = invites.body.items as Array<Record<string, unknown>>;
    assert.equal(invItems.length, 1);
    assert.equal('token_hash' in invItems[0]!, false);

    // C-15: public sports-tops masks full student name
    const tops = await srv.req('GET', '/api/v1/public/sports-tops');
    assert.equal(tops.status, 200);
    const topItems = tops.body.items as Array<{ student_name: string }>;
    assert.equal(topItems[0]?.student_name, 'Juan P.');
  } finally {
    await srv.close();
    await db.close();
  }
});

test('C-7: PARENT requiere portal habilitado y consentimiento activo/no revocado en finanzas, academia, horarios y asistencia', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockTokenVerifier();
  await seedFixture(db, verifier);

  await db.query(
    `INSERT INTO class_sessions (id, group_id, facility_id, teacher_uid, session_date, start_time, end_time, status)
     VALUES ('ses_1', 'grp_a', 'fac_1', 'tea_a', '2026-12-28', '17:00', '18:30', 'SCHEDULED')`
  );
  await db.query(
    `INSERT INTO attendance_records (id, session_id, group_id, student_uid, status, recorded_by_uid)
     VALUES ('att_1', 'ses_1', 'grp_a', 'stu_a', 'PRESENT', 'tea_a')`
  );
  await db.query(
    `INSERT INTO student_fees (id, student_uid, group_id, period_key, concept, amount_pen, due_date, status)
     VALUES ('fee_1', 'stu_a', 'grp_a', '2026-12', 'Mensualidad', 130, '2026-12-30', 'PENDIENTE')`
  );
  await db.query(
    `INSERT INTO izipay_transactions (id, fee_id, student_uid, initiated_by_uid, amount_pen, environment, status, external_order_id)
     VALUES ('izp_1', 'fee_1', 'stu_a', 'stu_a', 130, 'TEST', 'CREATED', 'ORD-1')`
  );

  const srv = await startTestServer(db, verifier);
  try {
    // When parent_portal_enabled = false, /finance/izipay/transactions also fails closed (403 PARENT_PORTAL_DISABLED)
    const disabledTx = await srv.req('GET', '/api/v1/finance/izipay/transactions', 'tok_par_ok');
    assert.equal(disabledTx.status, 403);
    assert.equal((disabledTx.body.error as { code?: string }).code, 'PARENT_PORTAL_DISABLED');

    // Enable parent portal only in this isolated test PGlite DB
    await db.query("UPDATE app_settings SET parent_portal_enabled = TRUE WHERE id = 'main'");

    const endpoints = [
      '/api/v1/finance/fees',
      '/api/v1/finance/izipay/transactions',
      '/api/v1/academy/groups',
      '/api/v1/academy/students',
      '/api/v1/schedules/sessions',
      '/api/v1/attendance/records',
    ];
    for (const ep of endpoints) {
      const revoked = await srv.req('GET', ep, 'tok_par_no');
      assert.equal(revoked.status, 200, `${ep} revoked`);
      assert.equal((revoked.body.items as unknown[]).length, 0, `${ep} revoked must be empty`);

      const ok = await srv.req('GET', ep, 'tok_par_ok');
      assert.equal(ok.status, 200, `${ep} ok`);
      assert.equal((ok.body.items as unknown[]).length > 0, true, `${ep} consented must return row`);
    }
  } finally {
    await srv.close();
    await db.close();
  }
});

test('C-10: migrador Firestore rechaza SUPER_ADMIN no autorizado y preserva SUPER_ADMIN existente', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  try {
    await db.query(
      `INSERT INTO users (uid, email, display_name, role, status, email_verified)
       VALUES ('orig_sa', 'orig@example.invalid', 'Original SA', 'SUPER_ADMIN', 'ACTIVE', TRUE)`
    );
    const bundle: FirestoreExportBundle = {
      exportedAtIso: '2026-12-23T00:00:00Z',
      sourceProjectId: 'test-proj',
      collections: {
        users: [
          { uid: 'rogue_sa', email: 'rogue@example.invalid', nombres: 'Rogue', role: 'SUPER_ADMIN', status: 'ACTIVE', emailVerified: true },
          { uid: 'orig_sa', email: 'hijack@example.invalid', nombres: 'Tampered', role: 'GUEST', status: 'SUSPENDED', emailVerified: false },
          { uid: 'stu_new', email: 'stunew@example.invalid', nombres: 'New Student', role: 'STUDENT', status: 'ACTIVE' },
        ],
      },
    };
    await migrateFirestoreExportToPostgres(db, bundle);

    const rogue = await db.query("SELECT uid FROM users WHERE uid = 'rogue_sa'");
    assert.equal(rogue.rows.length, 0);

    const orig = await db.query<{ email: string; role: string; status: string; email_verified: boolean }>(
      "SELECT email, role, status, email_verified FROM users WHERE uid = 'orig_sa'"
    );
    assert.equal(orig.rows[0]?.email, 'orig@example.invalid');
    assert.equal(orig.rows[0]?.role, 'SUPER_ADMIN');
    assert.equal(orig.rows[0]?.status, 'ACTIVE');
    assert.equal(orig.rows[0]?.email_verified, true);

    const stu = await db.query<{ email_verified: boolean }>(
      "SELECT email_verified FROM users WHERE uid = 'stu_new'"
    );
    assert.equal(stu.rows[0]?.email_verified, false);
  } finally {
    await db.close();
  }
});

test('C-13: POST /finance/izipay/verify valida existencia, cuota, dueño, orden, monto y evita replay', async () => {
  const prevKey = process.env.IZIPAY_HMAC_KEY;
  process.env.IZIPAY_HMAC_KEY = 'test-hmac-key-for-isolated-unit-test';
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockTokenVerifier();
  await seedFixture(db, verifier);

  await db.query(
    `INSERT INTO student_fees (id, student_uid, group_id, period_key, concept, amount_pen, due_date, status)
     VALUES ('fee_1', 'stu_a', 'grp_a', '2026-12', 'Mensualidad', 130.00, '2026-12-30', 'PENDIENTE'),
            ('fee_2', 'stu_b', 'grp_b', '2026-12', 'Mensualidad', 130.00, '2026-12-30', 'PENDIENTE')`
  );
  await db.query(
    `INSERT INTO izipay_transactions (id, fee_id, student_uid, initiated_by_uid, amount_pen, currency, environment, status, external_order_id)
     VALUES ('izp_1', 'fee_1', 'stu_a', 'stu_a', 130.00, 'PEN', 'TEST', 'CREATED', 'ORD-100')`
  );

  const sign = (payload: Record<string, unknown>) => {
    const krAnswer = JSON.stringify(payload);
    const krHash = crypto.createHmac('sha256', process.env.IZIPAY_HMAC_KEY!).update(krAnswer).digest('hex');
    return { krAnswer, krHash };
  };

  const srv = await startTestServer(db, verifier, { IZIPAY_LIVE_ENABLED: 'true' });
  try {
    const valid = sign({ orderStatus: 'PAID', orderDetails: { orderId: 'ORD-100', orderTotalAmount: 13000, orderCurrency: 'PEN' } });

    assert.equal((await srv.req('POST', '/api/v1/finance/izipay/verify', 'tok_stu_a', { feeId: 'fee_1', transactionId: 'missing', ...valid })).status, 404);
    assert.equal((await srv.req('POST', '/api/v1/finance/izipay/verify', 'tok_stu_a', { feeId: 'fee_2', transactionId: 'izp_1', ...valid })).status, 409);
    assert.equal((await srv.req('POST', '/api/v1/finance/izipay/verify', 'tok_stu_b', { feeId: 'fee_1', transactionId: 'izp_1', ...valid })).status, 403);

    const badOrder = sign({ orderStatus: 'PAID', orderDetails: { orderId: 'ORD-WRONG', orderTotalAmount: 13000, orderCurrency: 'PEN' } });
    assert.equal((await srv.req('POST', '/api/v1/finance/izipay/verify', 'tok_stu_a', { feeId: 'fee_1', transactionId: 'izp_1', ...badOrder })).status, 409);

    const badAmt = sign({ orderStatus: 'PAID', orderDetails: { orderId: 'ORD-100', orderTotalAmount: 100, orderCurrency: 'PEN' } });
    assert.equal((await srv.req('POST', '/api/v1/finance/izipay/verify', 'tok_stu_a', { feeId: 'fee_1', transactionId: 'izp_1', ...badAmt })).status, 409);

    const ok = await srv.req('POST', '/api/v1/finance/izipay/verify', 'tok_stu_a', { feeId: 'fee_1', transactionId: 'izp_1', ...valid });
    assert.equal(ok.status, 200);
    assert.equal(ok.body.status, 'PAID');

    // Replay blocked
    assert.equal((await srv.req('POST', '/api/v1/finance/izipay/verify', 'tok_stu_a', { feeId: 'fee_1', transactionId: 'izp_1', ...valid })).status, 409);
  } finally {
    await srv.close();
    await db.close();
    if (prevKey === undefined) delete process.env.IZIPAY_HMAC_KEY;
    else process.env.IZIPAY_HMAC_KEY = prevKey;
  }
});

test('C-14: rate limiter fail-closed responde 503 RATE_LIMIT_UNAVAILABLE', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockTokenVerifier();
  const srv = await startTestServer(db, verifier, {}, {
    increment() {
      throw new Error('STORE_UNAVAILABLE');
    },
  });
  try {
    const res = await srv.req('GET', '/api/v1/public/app-status');
    assert.equal(res.status, 503);
    assert.equal((res.body.error as { code?: string }).code, 'RATE_LIMIT_UNAVAILABLE');
  } finally {
    await srv.close();
    await db.close();
  }
});

test('GET /api/v1/auth/quotas soporta cuotas personales para TEACHER/STUDENT/PARENT, mantiene global para ADMIN y rechaza GUEST', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockTokenVerifier();
  await seedFixture(db, verifier);

  const srv = await startTestServer(db, verifier);
  try {
    assert.equal((await srv.req('GET', '/api/v1/auth/quotas', 'tok_guest_1')).status, 403);

    const teaQuotaBefore = await srv.req('GET', '/api/v1/auth/quotas', 'tok_tea_a');
    assert.equal(teaQuotaBefore.status, 200);
    assert.equal(teaQuotaBefore.body.currentUsers, 0);
    assert.equal(teaQuotaBefore.body.maximumUsers, 3);
    assert.equal(teaQuotaBefore.body.remainingUsers, 3);
    assert.equal(teaQuotaBefore.body.limits, undefined);

    const createInv = await srv.req('POST', '/api/v1/auth/invites', 'tok_tea_a', {
      email: 'nuevo.alumno@example.invalid',
      invitedName: 'Nuevo Alumno',
      role: 'STUDENT',
    });
    assert.equal(createInv.status, 201);

    const teaQuotaAfter = await srv.req('GET', '/api/v1/auth/quotas', 'tok_tea_a');
    assert.equal(teaQuotaAfter.status, 200);
    assert.equal(teaQuotaAfter.body.currentUsers, 1);
    assert.equal(teaQuotaAfter.body.remainingUsers, 2);

    const stuQuota = await srv.req('GET', '/api/v1/auth/quotas', 'tok_stu_a');
    assert.equal(stuQuota.status, 200);
    assert.equal(stuQuota.body.maximumUsers, 3);

    const parQuota = await srv.req('GET', '/api/v1/auth/quotas', 'tok_par_ok');
    assert.equal(parQuota.status, 200);
    assert.equal(parQuota.body.maximumUsers, 3);

    const admQuota = await srv.req('GET', '/api/v1/auth/quotas', 'tok_adm_1');
    assert.equal(admQuota.status, 200);
    assert.ok(admQuota.body.usage);
    assert.ok(admQuota.body.limits);
  } finally {
    await srv.close();
    await db.close();
  }
});

test('GET/POST /api/v1/notifications/announcements filtra por grupo, rol y portal parental', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockTokenVerifier();
  await seedFixture(db, verifier);

  await db.query(
    `INSERT INTO announcements (id, title, body, audience_role, group_id, published_by_uid)
     VALUES ('ann_stu_a', 'Aviso Alumnos A', 'Solo estudiantes de grupo A', 'STUDENT', 'grp_a', 'sa_1')`
  );

  const srv = await startTestServer(db, verifier);
  try {
    // Unknown group fails closed with 404
    const missingGrp = await srv.req('POST', '/api/v1/notifications/announcements', 'tok_adm_1', {
      title: 'Grupo inexistente',
      body: 'No debe crearse',
      audienceRole: 'ALL',
      groupId: 'grp_missing',
    });
    assert.equal(missingGrp.status, 404);

    // Publish group-scoped announcement for grp_a
    const grpPost = await srv.req('POST', '/api/v1/notifications/announcements', 'tok_adm_1', {
      title: 'Entrenamiento especial Grupo A',
      body: 'Confirmar asistencia para Grupo A',
      audienceRole: 'ALL',
      groupId: 'grp_a',
    });
    assert.equal(grpPost.status, 201);
    const createdAnnId = (grpPost.body.item as { id: string }).id;

    // Fanout only reached stu_a, tea_a, adm_1, sa_1 (not stu_b, tea_b, guest_1, par_ok with portal off)
    const { rows: deliveries } = await db.query<{ recipient_uid: string }>(
      'SELECT recipient_uid FROM notification_deliveries WHERE announcement_id = $1',
      [createdAnnId]
    );
    const recipients = new Set(deliveries.map((r) => r.recipient_uid));
    assert.ok(recipients.has('stu_a'));
    assert.ok(recipients.has('tea_a'));
    assert.ok(recipients.has('adm_1'));
    assert.ok(!recipients.has('stu_b'));
    assert.ok(!recipients.has('tea_b'));
    assert.ok(!recipients.has('guest_1'));
    assert.ok(!recipients.has('par_ok'));

    const stuAList = (await srv.req('GET', '/api/v1/notifications/announcements', 'tok_stu_a')).body.items as Array<{ id: string }>;
    const stuBList = (await srv.req('GET', '/api/v1/notifications/announcements', 'tok_stu_b')).body.items as Array<{ id: string }>;
    const teaAList = (await srv.req('GET', '/api/v1/notifications/announcements', 'tok_tea_a')).body.items as Array<{ id: string }>;
    const teaBList = (await srv.req('GET', '/api/v1/notifications/announcements', 'tok_tea_b')).body.items as Array<{ id: string }>;
    const parList = (await srv.req('GET', '/api/v1/notifications/announcements', 'tok_par_ok')).body.items as Array<{ id: string }>;
    const guestList = (await srv.req('GET', '/api/v1/notifications/announcements', 'tok_guest_1')).body.items as Array<{ id: string }>;

    assert.ok(stuAList.some((a) => a.id === 'ann_stu_a' && a.id !== createdAnnId) && stuAList.some((a) => a.id === createdAnnId));
    assert.equal(stuBList.some((a) => a.id === 'ann_stu_a' || a.id === createdAnnId), false);
    assert.equal(teaAList.some((a) => a.id === createdAnnId), true);
    assert.equal(teaAList.some((a) => a.id === 'ann_stu_a'), false);
    assert.equal(teaBList.some((a) => a.id === createdAnnId || a.id === 'ann_stu_a'), false);
    assert.equal(parList.length, 0);
    assert.equal(guestList.length, 0);
  } finally {
    await srv.close();
    await db.close();
  }
});
