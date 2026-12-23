import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import crypto from 'node:crypto';
import { createDbClient, type DbClient } from '../src/db/pool.js';
import { runMigrations } from '../src/db/migrate.js';
import { loadConfig } from '../src/config.js';
import { createApp } from '../src/app.js';
import type { TokenVerifier, VerifiedIdentity } from '../src/auth/firebaseAdmin.js';

class SyntheticTokenVerifier implements TokenVerifier {
  private readonly tokens = new Map<string, VerifiedIdentity>();

  register(token: string, identity: VerifiedIdentity) {
    this.tokens.set(token, identity);
  }

  async verifyIdToken(idToken: string): Promise<VerifiedIdentity> {
    if (idToken === 'tok_expired') throw new Error('Firebase ID token has expired');
    if (idToken === 'tok_revoked') throw new Error('Firebase ID token has been revoked');
    const found = this.tokens.get(idToken);
    if (!found) throw new Error('Invalid Firebase ID token');
    return found;
  }
}

async function seedSyntheticAcademy(db: DbClient, verifier: SyntheticTokenVerifier) {
  const users = [
    { token: 'tok_sa', uid: 'sa_test_1', email: 'sa_test@example.invalid', role: 'SUPER_ADMIN', status: 'ACTIVE', name: 'Super Admin Test' },
    { token: 'tok_adm', uid: 'adm_test_1', email: 'adm_test@example.invalid', role: 'ADMIN', status: 'ACTIVE', name: 'Admin Test' },
    { token: 'tok_tea_a', uid: 'tea_test_a', email: 'tea_a@example.invalid', role: 'TEACHER', status: 'ACTIVE', name: 'Coach A' },
    { token: 'tok_tea_b', uid: 'tea_test_b', email: 'tea_b@example.invalid', role: 'TEACHER', status: 'ACTIVE', name: 'Coach B' },
    { token: 'tok_stu_a', uid: 'stu_test_a', email: 'stu_a@example.invalid', role: 'STUDENT', status: 'ACTIVE', name: 'Alumno A' },
    { token: 'tok_stu_b', uid: 'stu_test_b', email: 'stu_b@example.invalid', role: 'STUDENT', status: 'ACTIVE', name: 'Alumno B' },
    { token: 'tok_par_a', uid: 'par_test_a', email: 'par_a@example.invalid', role: 'PARENT', status: 'ACTIVE', name: 'Padre A' },
    { token: 'tok_susp', uid: 'stu_susp_1', email: 'susp@example.invalid', role: 'STUDENT', status: 'SUSPENDED', name: 'Suspendido' },
  ];

  for (const u of users) {
    await db.query(
      `INSERT INTO users (uid, email, display_name, role, status, email_verified)
       VALUES ($1, $2, $3, $4, $5, TRUE)`,
      [u.uid, u.email, u.name, u.role, u.status]
    );
    verifier.register(u.token, {
      uid: u.uid,
      email: u.email,
      emailVerified: true,
      displayName: u.name,
      tokenIssuedAtSec: Math.floor(Date.now() / 1000),
      expiresAtSec: Math.floor(Date.now() / 1000) + 3600,
    });
  }

  verifier.register('tok_unverified', {
    uid: 'stu_test_a',
    email: 'stu_a@example.invalid',
    emailVerified: false,
    displayName: 'Alumno A',
    tokenIssuedAtSec: Math.floor(Date.now() / 1000),
    expiresAtSec: Math.floor(Date.now() / 1000) + 3600,
  });

  verifier.register('tok_no_profile', {
    uid: 'uid_no_profile',
    email: 'noprof@example.invalid',
    emailVerified: true,
    displayName: 'Sin Perfil',
    tokenIssuedAtSec: Math.floor(Date.now() / 1000),
    expiresAtSec: Math.floor(Date.now() / 1000) + 3600,
  });

  await db.query(
    `INSERT INTO disciplines (id, name, slug, monthly_fee_pen) VALUES ('disc_futbol', 'Fútbol Formativo', 'futbol', 120)`
  );
  await db.query(
    `INSERT INTO facilities (id, name, city, capacity) VALUES ('fac_1', 'Cancha Sintética Norte', 'Chiclayo', 30)`
  );
  await db.query(
    `INSERT INTO teacher_profiles (uid, full_name) VALUES ('tea_test_a', 'Coach A'), ('tea_test_b', 'Coach B')`
  );
  await db.query(
    `INSERT INTO training_groups (id, name, discipline_id, facility_id, teacher_uid)
     VALUES ('grp_a', 'Sub-14 Mañana', 'disc_futbol', 'fac_1', 'tea_test_a'),
            ('grp_b', 'Sub-16 Tarde', 'disc_futbol', 'fac_1', 'tea_test_b')`
  );
  await db.query(
    `INSERT INTO student_profiles (uid, full_name, discipline_id, group_id)
     VALUES ('stu_test_a', 'Alumno A', 'disc_futbol', 'grp_a'),
            ('stu_test_b', 'Alumno B', 'disc_futbol', 'grp_b')`
  );
  await db.query(
    `INSERT INTO class_sessions (id, group_id, facility_id, teacher_uid, session_date, start_time, end_time, status)
     VALUES ('ses_a1', 'grp_a', 'fac_1', 'tea_test_a', '2026-12-23', '09:00', '10:30', 'SCHEDULED'),
            ('ses_b1', 'grp_b', 'fac_1', 'tea_test_b', '2026-12-23', '16:00', '17:30', 'SCHEDULED')`
  );
  await db.query(
    `INSERT INTO student_fees (id, student_uid, group_id, period_key, concept, amount_pen, due_date, status)
     VALUES ('fee_a1', 'stu_test_a', 'grp_a', '2026-12', 'Mensualidad Diciembre', 120.00, '2026-12-05', 'PENDIENTE'),
            ('fee_b1', 'stu_test_b', 'grp_b', '2026-12', 'Mensualidad Diciembre', 120.00, '2026-12-05', 'PENDIENTE')`
  );
  await db.query(
    `INSERT INTO inventory_items (id, name, total_qty, available_qty)
     VALUES ('inv_balon', 'Balón N5 Match', 5, 5)`
  );
  await db.query(
    `INSERT INTO tournaments (id, name, start_date, public_visible, created_by_uid)
     VALUES ('tour_1', 'Copa Lambayeque', '2026-12-28', TRUE, 'adm_test_1')`
  );
  await db.query(
    `INSERT INTO tournament_teams (id, tournament_id, name)
     VALUES ('team_1', 'tour_1', 'Athletic A'), ('team_2', 'tour_1', 'Athletic B')`
  );
  await db.query(
    `INSERT INTO tournament_matches (id, tournament_id, home_team_id, away_team_id, match_date, result_version)
     VALUES ('match_1', 'tour_1', 'team_1', 'team_2', NOW(), 1)`
  );
  await db.query(
    `INSERT INTO app_settings (id, academy_name, izipay_enabled, izipay_merchant_id, parent_portal_enabled)
     VALUES ('main', 'Sports Athletic Test', FALSE, 'SECRET_MERCHANT_SHOULD_NOT_LEAK_PUBLICLY', FALSE)
     ON CONFLICT (id) DO UPDATE SET academy_name = EXCLUDED.academy_name, izipay_merchant_id = EXCLUDED.izipay_merchant_id, parent_portal_enabled = FALSE`
  );
}

async function startTestServer() {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new SyntheticTokenVerifier();
  await seedSyntheticAcademy(db, verifier);
  const config = loadConfig({
    NODE_ENV: 'test',
    PORT: '0',
    PG_TEST_DRIVER: 'pglite',
    QR_SIGNING_SECRET: 'test-qr-secret-minimum-32-chars-ok-12345',
    IZIPAY_LIVE_ENABLED: 'false',
    RATE_LIMIT_MAX_REQUESTS: '500',
  });
  const app = createApp({ db, config, tokenVerifier: verifier });
  const server = http.createServer(app);
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address() as { port: number };
  const baseUrl = `http://127.0.0.1:${addr.port}`;

  async function req(method: string, path: string, token?: string, body?: unknown) {
    const headers: Record<string, string> = {};
    if (token) headers.Authorization = `Bearer ${token}`;
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    const res = await fetch(`${baseUrl}${path}`, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
    const json = (await res.json().catch(() => ({}))) as Record<string, unknown>;
    return { status: res.status, body: json };
  }

  return {
    db,
    baseUrl,
    req,
    close: async () => {
      await new Promise<void>((resolve, reject) => server.close((e) => (e ? reject(e) : resolve())));
      await db.close();
    },
  };
}

test('Suite completa de seguridad e integración PostgreSQL REST v1 (16 escenarios)', async () => {
  const ctx = await startTestServer();
  try {
    // 1. Login válido por rol + auth/session/ensure
    const saSession = await ctx.req('POST', '/api/v1/auth/session/ensure', 'tok_sa');
    assert.equal(saSession.status, 200);
    assert.equal(saSession.body.role, 'SUPER_ADMIN');

    const stuSession = await ctx.req('POST', '/api/v1/auth/session/ensure', 'tok_stu_a');
    assert.equal(stuSession.status, 200);
    assert.equal(stuSession.body.role, 'STUDENT');

    // 2. Token inválido o ausente
    assert.equal((await ctx.req('GET', '/api/v1/auth/profile')).status, 401);
    assert.equal((await ctx.req('GET', '/api/v1/auth/profile', 'tok_invalid_xyz')).status, 401);

    // 3. Token expirado o revocado
    const expRes = await ctx.req('GET', '/api/v1/auth/profile', 'tok_expired');
    assert.equal(expRes.status, 401);
    assert.equal((expRes.body.error as { code: string }).code, 'TOKEN_EXPIRED');

    const revRes = await ctx.req('GET', '/api/v1/auth/profile', 'tok_revoked');
    assert.equal(revRes.status, 401);
    assert.equal((revRes.body.error as { code: string }).code, 'TOKEN_REVOKED');

    // 4. Correo no verificado
    const unvRes = await ctx.req('GET', '/api/v1/auth/profile', 'tok_unverified');
    assert.equal(unvRes.status, 403);
    assert.equal((unvRes.body.error as { code: string }).code, 'EMAIL_UNVERIFIED');

    // 5. Cuenta suspendida en BD
    const suspRes = await ctx.req('GET', '/api/v1/auth/profile', 'tok_susp');
    assert.equal(suspRes.status, 403);
    assert.equal((suspRes.body.error as { code: string }).code, 'ACCOUNT_SUSPENDED');

    // 6. Sin rol/perfil institucional y bloqueo de manipulación de rol desde el cliente
    const noProfRes = await ctx.req('GET', '/api/v1/academy/groups', 'tok_no_profile');
    assert.equal(noProfRes.status, 403);
    assert.equal((noProfRes.body.error as { code: string }).code, 'PROFILE_NOT_FOUND');

    const tamperRes = await ctx.req('PATCH', '/api/v1/auth/profile', 'tok_stu_a', {
      displayName: 'Hacker',
      role: 'SUPER_ADMIN',
    });
    assert.equal(tamperRes.status, 400);

    // 7. Acceso cruzado entre alumnos (stu_test_b intenta ver/pagar cuotas y asistencia de stu_test_a)
    assert.equal((await ctx.req('GET', '/api/v1/finance/fees?studentUid=stu_test_a', 'tok_stu_b')).status, 403);
    assert.equal((await ctx.req('GET', '/api/v1/attendance/records?studentUid=stu_test_a', 'tok_stu_b')).status, 403);
    assert.equal(
      (
        await ctx.req('POST', '/api/v1/finance/fees/fee_a1/receipt', 'tok_stu_b', {
          paymentMethod: 'YAPE',
          receiptReference: 'YAPE-9999',
        })
      ).status,
      403
    );

    // 8. Acceso de padre: bloqueado sin vínculo, sin portal activo y sin consentimiento; permitido tras habilitar y vincular
    assert.equal((await ctx.req('GET', '/api/v1/finance/fees?studentUid=stu_test_a', 'tok_par_a')).status, 403);

    // Habilitar portal parental y crear vínculo solo para stu_test_a
    await ctx.req('PUT', '/api/v1/academy/settings', 'tok_sa', { parentPortalEnabled: true });
    const linkRes = await ctx.req('POST', '/api/v1/guardians/links', 'tok_adm', {
      parentUid: 'par_test_a',
      studentUid: 'stu_test_a',
      status: 'ACTIVE',
      canViewFinance: true,
    });
    assert.equal(linkRes.status, 201);
    // Sigue bloqueado hasta que el padre acepte consentimiento
    assert.equal((await ctx.req('GET', '/api/v1/finance/fees?studentUid=stu_test_a', 'tok_par_a')).status, 403);
    await ctx.req('POST', '/api/v1/guardians/consents', 'tok_par_a', {
      studentUid: 'stu_test_a',
      consentVersion: 'v1',
      accepted: true,
    });
    // Permitido para stu_test_a, prohibido para stu_test_b (cruzado)
    assert.equal((await ctx.req('GET', '/api/v1/finance/fees?studentUid=stu_test_a', 'tok_par_a')).status, 200);
    assert.equal((await ctx.req('GET', '/api/v1/finance/fees?studentUid=stu_test_b', 'tok_par_a')).status, 403);

    // 9. Acceso cruzado de profesor + bloqueo absoluto de profesor en finanzas
    assert.equal((await ctx.req('GET', '/api/v1/finance/fees', 'tok_tea_a')).status, 403);
    assert.equal(
      (
        await ctx.req('POST', '/api/v1/sports/training-plans', 'tok_tea_a', {
          groupId: 'grp_b',
          title: 'Plan Intruso',
          sessionDate: '2026-12-24',
        })
      ).status,
      403
    );
    assert.equal(
      (
        await ctx.req('POST', '/api/v1/attendance/records', 'tok_tea_a', {
          sessionId: 'ses_b1',
          studentUid: 'stu_test_b',
          status: 'PRESENT',
        })
      ).status,
      403
    );

    // 10. Operaciones Admin vs SUPER_ADMIN (ADMIN no puede suspender a SUPER_ADMIN ni crear ADMIN)
    const suspendSa = await ctx.req('PATCH', '/api/v1/users/sa_test_1/status', 'tok_adm', { status: 'SUSPENDED' });
    assert.equal(suspendSa.status, 403);
    assert.equal((suspendSa.body.error as { code: string }).code, 'SUPER_ADMIN_PROTECTED');

    const createAdminByAdmin = await ctx.req('POST', '/api/v1/users', 'tok_adm', {
      uid: 'adm_new_2',
      email: 'adm2@example.invalid',
      displayName: 'Admin 2',
      role: 'ADMIN',
    });
    assert.equal(createAdminByAdmin.status, 403);

    // Activación vía código de acceso sin permitir rol elegido por el cliente
    const codeIssue = await ctx.req('POST', '/api/v1/auth/admin-access-codes', 'tok_adm', {
      role: 'STUDENT',
      targetEmail: 'noprof@example.invalid',
      groupId: 'grp_a',
    });
    assert.equal(codeIssue.status, 201);
    const activateRes = await ctx.req('POST', '/api/v1/auth/first-access-setup', 'tok_no_profile', {
      code: codeIssue.body.code,
      displayName: 'Nuevo Alumno Activado',
    });
    assert.equal(activateRes.status, 201);
    assert.equal(activateRes.body.role, 'STUDENT');

    // 11. GUEST / público: configuración sanitizada sin secretos y rutas privadas devuelven 401
    const pubStatus = await ctx.req('GET', '/api/v1/public/app-status');
    assert.equal(pubStatus.status, 200);
    assert.equal(pubStatus.body.academyName, 'Sports Athletic Test');
    assert.equal('izipayMerchantId' in pubStatus.body, false);
    assert.equal('parentPortalEnabled' in pubStatus.body, false);
    assert.equal((await ctx.req('GET', '/api/v1/academy/settings')).status, 401);

    // 12. Finanzas: envío de comprobante solo mueve a EN_REVISION; admin aprueba a PAGADO con idempotencia; Izipay bloqueado
    const rcpt = await ctx.req('POST', '/api/v1/finance/fees/fee_a1/receipt', 'tok_stu_a', {
      paymentMethod: 'YAPE',
      receiptReference: 'OP-123456',
      idempotencyKey: 'idem-stu-1',
    });
    assert.equal(rcpt.status, 200);
    assert.equal((rcpt.body.item as { status: string }).status, 'EN_REVISION');

    const dec1 = await ctx.req('POST', '/api/v1/finance/fees/fee_a1/decision', 'tok_adm', {
      decision: 'APPROVE',
      idempotencyKey: 'idem-adm-1',
    });
    assert.equal(dec1.status, 200);
    assert.equal((dec1.body.item as { status: string }).status, 'PAGADO');

    // Idempotencia de confirmación repetida
    const dec2 = await ctx.req('POST', '/api/v1/finance/fees/fee_a1/decision', 'tok_adm', {
      decision: 'APPROVE',
      idempotencyKey: 'idem-adm-1',
    });
    assert.equal(dec2.status, 200);
    assert.equal((dec2.body.item as { status: string }).status, 'PAGADO');

    // Izipay LIVE deshabilitado bloquea sesión y verificación
    const izpSess = await ctx.req('POST', '/api/v1/finance/izipay/sessions', 'tok_stu_b', { feeId: 'fee_b1' });
    assert.equal(izpSess.status, 403);
    assert.equal((izpSess.body.error as { code: string }).code, 'IZIPAY_DISABLED');

    // 13. Concurrencia, QR HMAC y bloqueo optimista
    // QR emitido por profesor del grupo A
    const qrTok = await ctx.req('POST', '/api/v1/attendance/qr-tokens', 'tok_tea_a', { sessionId: 'ses_a1' });
    assert.equal(qrTok.status, 201);
    // Alumno del grupo B no puede marcar QR del grupo A
    const wrongGrpQr = await ctx.req('POST', '/api/v1/attendance/qr-checkin', 'tok_stu_b', {
      tokenId: qrTok.body.tokenId,
      sessionId: qrTok.body.sessionId,
      nonce: qrTok.body.nonce,
      signature: qrTok.body.signature,
    });
    assert.equal(wrongGrpQr.status, 403);
    // Alumno del grupo A marca correctamente, y el segundo intento da conflicto 409
    const qrOk = await ctx.req('POST', '/api/v1/attendance/qr-checkin', 'tok_stu_a', {
      tokenId: qrTok.body.tokenId,
      sessionId: qrTok.body.sessionId,
      nonce: qrTok.body.nonce,
      signature: qrTok.body.signature,
    });
    assert.equal(qrOk.status, 201);
    const qrDup = await ctx.req('POST', '/api/v1/attendance/qr-checkin', 'tok_stu_a', {
      tokenId: qrTok.body.tokenId,
      sessionId: qrTok.body.sessionId,
      nonce: qrTok.body.nonce,
      signature: qrTok.body.signature,
    });
    assert.equal(qrDup.status, 409);

    // Inventario concurrente: stock = 5; dos retiros simultáneos de 4 solo permiten UNO y bloquean el otro
    const [m1, m2] = await Promise.all([
      ctx.req('POST', '/api/v1/inventory/movements', 'tok_tea_a', {
        itemId: 'inv_balon',
        movementType: 'LOAN',
        quantity: 4,
      }),
      ctx.req('POST', '/api/v1/inventory/movements', 'tok_tea_b', {
        itemId: 'inv_balon',
        movementType: 'LOAN',
        quantity: 4,
      }),
    ]);
    const statuses = [m1.status, m2.status].sort();
    assert.deepEqual(statuses, [201, 409]);

    // Torneo optimistic lock
    const sc1 = await ctx.req('PATCH', '/api/v1/sports/tournament-matches/match_1/score', 'tok_adm', {
      homeScore: 2,
      awayScore: 1,
      expectedVersion: 1,
    });
    assert.equal(sc1.status, 200);
    const scStale = await ctx.req('PATCH', '/api/v1/sports/tournament-matches/match_1/score', 'tok_adm', {
      homeScore: 3,
      awayScore: 0,
      expectedVersion: 1,
    });
    assert.equal(scStale.status, 409);

    // 14. Auditoría inmutable (cliente no puede escribir ni alterar; DB trigger bloquea UPDATE/DELETE)
    const auditWrite = await ctx.req('POST', '/api/v1/institutional/audit-logs', 'tok_sa', { action: 'FAKE' });
    assert.equal(auditWrite.status, 403);
    assert.equal((auditWrite.body.error as { code: string }).code, 'AUDIT_IMMUTABLE');

    const auditRead = await ctx.req('GET', '/api/v1/institutional/audit-logs?limit=20', 'tok_sa');
    assert.equal(auditRead.status, 200);
    const auditItems = auditRead.body.items as Array<{ id: string }>;
    assert.ok(auditItems.length >= 3);

    await assert.rejects(
      ctx.db.query("UPDATE audit_logs SET outcome = 'ERROR' WHERE id = $1", [auditItems[0]!.id]),
      /immutable/i
    );

    // 15. Integridad referencial PostgreSQL (grupo inexistente bloqueado por FK)
    const badGroupRes = await ctx.req('POST', '/api/v1/academy/groups', 'tok_adm', {
      name: 'Grupo Inválido',
      disciplineId: 'disc_inexistente',
    });
    assert.equal(badGroupRes.status, 400);

    // 16. Tiempo mínimo de lectura (5s) en comunicados críticos y token HMAC manipulado rechazado
    const annRes = await ctx.req('POST', '/api/v1/notifications/announcements', 'tok_adm', {
      title: 'Reglamento 2027',
      body: 'Lectura obligatoria para todos los deportistas.',
      requireAcknowledgement: true,
      minReadSeconds: 5,
    });
    assert.equal(annRes.status, 201);
    const annId = (annRes.body.item as { id: string }).id;
    await ctx.req('POST', `/api/v1/notifications/announcements/${annId}/opened`, 'tok_stu_a');
    const earlyAck = await ctx.req('POST', `/api/v1/notifications/announcements/${annId}/acknowledge`, 'tok_stu_a');
    assert.equal(earlyAck.status, 400);
    assert.equal((earlyAck.body.error as { code: string }).code, 'MIN_READ_TIME_NOT_MET');

    const forgedQr = await ctx.req('POST', '/api/v1/attendance/qr-checkin', 'tok_stu_a', {
      tokenId: qrTok.body.tokenId,
      sessionId: qrTok.body.sessionId,
      nonce: qrTok.body.nonce,
      signature: crypto.randomBytes(32).toString('hex'),
    });
    assert.equal(forgedQr.status, 403);
  } finally {
    await ctx.close();
  }
});
