import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createDbClient, type DbClient } from '../src/db/pool.js';
import { runMigrations } from '../src/db/migrate.js';
import { loadConfig } from '../src/config.js';
import { createApp } from '../src/app.js';
import type { TokenVerifier, VerifiedIdentity } from '../src/auth/firebaseAdmin.js';
import {
  migrateFirestoreExportToPostgres,
  verifyMigrationParity,
  type FirestoreExportBundle,
} from '../src/migrators/firestoreToPostgresMigrator.js';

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

function buildSampleExport(): FirestoreExportBundle {
  return {
    exportedAtIso: '2026-12-22T12:00:00Z',
    sourceProjectId: 'gen-lang-client-0793346512',
    collections: {
      appSettings: [
        {
          id: 'main',
          academyName: 'Sports Athletic Lambayeque Migrado',
          timezone: 'America/Lima',
          defaultMonthlyFeePen: 130,
          defaultFeeDueDay: 5,
          parentPortalEnabled: true,
        },
      ],
      users: [
        { uid: 'sa_mig_1', email: 'sa.mig@example.invalid', nombres: 'Carlos', apellidos: 'Admin', role: 'SUPER_ADMIN', status: 'ACTIVE', emailVerified: true },
        { uid: 'tea_mig_1', email: 'tea.mig@example.invalid', nombres: 'Luis', apellidos: 'Coach', role: 'TEACHER', status: 'ACTIVE', emailVerified: true },
        { uid: 'stu_mig_1', email: 'stu.mig@example.invalid', nombres: 'Ana', apellidos: 'Lopez', role: 'STUDENT', status: 'ACTIVE', emailVerified: true },
      ],
      disciplines: [
        { id: 'disc_fut', name: 'Fútbol', slug: 'futbol', monthlyFeePen: 130, status: 'ACTIVE' },
      ],
      categories: [
        { id: 'cat_u14', disciplineId: 'disc_fut', name: 'Sub-14', minAge: 12, maxAge: 14, status: 'ACTIVE' },
      ],
      facilities: [
        { id: 'fac_main', name: 'Estadio Norte', address: 'Av. Salaverry 100', district: 'Chiclayo', capacity: 40, status: 'ACTIVE' },
      ],
      teacherProfiles: [
        { uid: 'tea_mig_1', nombres: 'Luis', apellidos: 'Coach', specialty: 'Fútbol Formativo', status: 'ACTIVE' },
      ],
      trainingGroups: [
        { id: 'grp_u14', name: 'Sub-14 A', disciplineId: 'disc_fut', categoryId: 'cat_u14', facilityId: 'fac_main', coachUid: 'tea_mig_1', capacity: 24, status: 'ACTIVE' },
      ],
      studentProfiles: [
        { uid: 'stu_mig_1', nombres: 'Ana', apellidos: 'Lopez', disciplineId: 'disc_fut', categoryId: 'cat_u14', groupId: 'grp_u14', status: 'ACTIVE' },
      ],
      classSessions: [
        { id: 'ses_mig_1', groupId: 'grp_u14', facilityId: 'fac_main', coachUid: 'tea_mig_1', sessionDate: '2026-12-26', startMinutes: 1080, endMinutes: 1170, status: 'SCHEDULED' },
      ],
      attendanceRecords: [
        { id: 'att_mig_1', sessionId: 'ses_mig_1', groupId: 'grp_u14', studentUid: 'stu_mig_1', status: 'PRESENT', checkInSource: 'MANUAL', recordedByUid: 'tea_mig_1' },
      ],
      studentFees: [
        { id: 'fee_mig_1', studentUid: 'stu_mig_1', groupId: 'grp_u14', year: 2026, month: 12, finalAmountPen: 130, dueDate: '2026-12-05', status: 'PAGADO', paymentMethod: 'YAPE' },
      ],
      announcements: [
        { id: 'ann_mig_1', title: 'Bienvenida', body: 'Inicio de temporada 2027.', targetAudience: 'ALL', priority: 'INFO', createdByUid: 'sa_mig_1' },
      ],
      inventoryItems: [
        { id: 'inv_mig_1', name: 'Conos Agilidad', category: 'ENTRENAMIENTO', quantity: 20, loanedQuantity: 4, condition: 'GOOD', minStock: 5 },
      ],
      reviews: [
        { id: 'rev_mig_1', authorUid: 'stu_mig_1', authorName: 'Ana Lopez', rating: 5, comment: 'Excelente formación.', status: 'APPROVED' },
      ],
    },
  };
}

test('Migrador Firestore -> PostgreSQL es idempotente y mantiene paridad exacta', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  try {
    const bundle = buildSampleExport();
    bundle.collections.enrollmentRequests = [
      { id: 'enr_no_phone', applicantName: 'Postulante Sin Telefono', contactEmail: 'post@example.invalid', status: 'PENDING' },
    ];
    const first = await migrateFirestoreExportToPostgres(db, bundle, {
      allowSuperAdminUid: 'sa_mig_1',
      allowSuperAdminEmail: 'sa.mig@example.invalid',
    });
    assert.equal(first.migratedCounts.users, 3);
    assert.equal(first.migratedCounts.studentFees, 1);
    assert.equal(first.warnings.length, 0);

    const enrRow = await db.query<{ applicant_phone: string }>(
      "SELECT applicant_phone FROM enrollment_requests WHERE id = 'enr_no_phone'"
    );
    assert.equal(enrRow.rows[0]?.applicant_phone, '');

    // Segunda ejecución idempotente (sin duplicados ni fallo por FK/PK)
    const second = await migrateFirestoreExportToPostgres(db, bundle, {
      allowSuperAdminUid: 'sa_mig_1',
      allowSuperAdminEmail: 'sa.mig@example.invalid',
    });
    assert.equal(second.migratedCounts.users, 3);

    const parity = await verifyMigrationParity(db, bundle);
    assert.equal(parity.ok, true);
    assert.equal(parity.feesSumMatches, true);
    assert.equal(parity.feesAmountTargetPen, 130);
  } finally {
    await db.close();
  }
});

test('Endpoints extendidos REST v1: upserts idempotentes, settings Izipay, invites, live sports, notificaciones y legal', async () => {
  const db: DbClient = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockTokenVerifier();
  const bundle = buildSampleExport();
  await migrateFirestoreExportToPostgres(db, bundle, {
    allowSuperAdminUid: 'sa_mig_1',
    allowSuperAdminEmail: 'sa.mig@example.invalid',
  });

  verifier.register('tok_sa', { uid: 'sa_mig_1', email: 'sa.mig@example.invalid', emailVerified: true, displayName: 'Carlos Admin', tokenIssuedAtSec: 1, expiresAtSec: 9999999999 });
  verifier.register('tok_tea', { uid: 'tea_mig_1', email: 'tea.mig@example.invalid', emailVerified: true, displayName: 'Luis Coach', tokenIssuedAtSec: 1, expiresAtSec: 9999999999 });
  verifier.register('tok_stu', { uid: 'stu_mig_1', email: 'stu.mig@example.invalid', emailVerified: true, displayName: 'Ana Lopez', tokenIssuedAtSec: 1, expiresAtSec: 9999999999 });
  verifier.register('tok_invited', { uid: 'inv_user_1', email: 'invitado@example.invalid', emailVerified: true, displayName: 'Nuevo Invitado', tokenIssuedAtSec: 1, expiresAtSec: 9999999999 });

  const config = loadConfig({ NODE_ENV: 'test', PORT: '0', PG_TEST_DRIVER: 'pglite', QR_SIGNING_SECRET: 'test-secret-minimum-32-characters-long', IZIPAY_LIVE_ENABLED: 'false', RATE_LIMIT_MAX_REQUESTS: '500' });
  const app = createApp({ db, config, tokenVerifier: verifier });
  const server = http.createServer(app);
  await new Promise<void>((r) => server.listen(0, '127.0.0.1', r));
  const port = (server.address() as { port: number }).port;

  async function req(method: string, path: string, token?: string, body?: unknown) {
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
  }

  try {
    // 1. PUT /academy/settings acepta campos Izipay sin error .strict()
    const putSet = await req('PUT', '/api/v1/academy/settings', 'tok_sa', {
      defaultMonthlyFeePen: 140,
      izipayEnabled: false,
      izipayEnvironment: 'TEST',
      izipayMerchantId: '89289758',
      izipayPublicKey: '89289758:testpublickey_demo',
      izipayEndpoint: 'https://api.micuentaweb.pe',
    });
    assert.equal(putSet.status, 200);

    // 2. Upserts idempotentes ON CONFLICT (id) DO UPDATE en catálogos, templates e inventario
    const cat1 = await req('POST', '/api/v1/academy/categories', 'tok_sa', { id: 'cat_u14', name: 'Sub-14 Elite', minAge: 12, maxAge: 14 });
    assert.equal(cat1.status, 201);
    assert.equal((cat1.body.item as { name: string }).name, 'Sub-14 Elite');

    const grp1 = await req('POST', '/api/v1/academy/groups', 'tok_sa', { id: 'grp_u14', name: 'Sub-14 Competitivo', disciplineId: 'disc_fut' });
    assert.equal(grp1.status, 201);

    const inv1 = await req('POST', '/api/v1/inventory/items', 'tok_sa', { id: 'inv_mig_1', name: 'Conos Pro', totalQty: 25, minThreshold: 4 });
    assert.equal(inv1.status, 201);
    assert.equal((inv1.body.item as { available_qty: number }).available_qty, 21);

    const tpl1 = await req('POST', '/api/v1/schedules/templates', 'tok_sa', { id: 'tpl_1', groupId: 'grp_u14', dayOfWeek: 3, startTime: '17:00', endTime: '18:30' });
    assert.equal(tpl1.status, 201);
    const tpl2 = await req('POST', '/api/v1/schedules/templates', 'tok_sa', { id: 'tpl_1', groupId: 'grp_u14', dayOfWeek: 5, startTime: '17:00', endTime: '18:30' });
    assert.equal(tpl2.status, 201);

    // 3. Invitaciones: create -> validate -> regenerate -> claim
    const crtInv = await req('POST', '/api/v1/auth/invites', 'tok_sa', {
      email: 'invitado@example.invalid',
      invitedName: 'Nuevo Invitado',
      role: 'STUDENT',
      groupId: 'grp_u14',
      disciplineId: 'disc_fut',
    });
    assert.equal(crtInv.status, 201);
    const inviteId = String(crtInv.body.id);
    const regInv = await req('POST', `/api/v1/auth/invites/${inviteId}/regenerate`, 'tok_sa');
    assert.equal(regInv.status, 200);
    const freshCode = String(regInv.body.oneTimeAccessCode);

    const valInv = await req('POST', '/api/v1/auth/invites/validate', 'tok_invited', { code: freshCode });
    assert.equal(valInv.status, 200);

    const claimInv = await req('POST', '/api/v1/auth/invites/claim', 'tok_invited', { code: freshCode, displayName: 'Nuevo Invitado' });
    assert.equal(claimInv.status, 200);
    assert.equal((claimInv.body.user as { role: string }).role, 'STUDENT');

    // 4. Horarios batch + reschedule + finanzas batch
    const genSes = await req('POST', '/api/v1/schedules/sessions/generate', 'tok_sa', {
      sessions: [{ templateId: 'tpl_1', groupId: 'grp_u14', sessionDate: '2026-12-27', startTime: '17:00', endTime: '18:30' }],
    });
    assert.equal(genSes.status, 201);
    assert.equal(genSes.body.created, 1);

    const resch = await req('POST', '/api/v1/schedules/sessions/ses_mig_1/reschedule', 'tok_tea', {
      sessionDate: '2026-12-29',
      startTime: '18:30',
      endTime: '20:00',
      reason: 'Cambio de cancha por mantenimiento',
    });
    assert.equal(resch.status, 200);

    const feeBatch = await req('POST', '/api/v1/finance/fees/batch', 'tok_sa', {
      items: [{ studentUid: 'stu_mig_1', groupId: 'grp_u14', periodKey: '2027-01', concept: 'Mensualidad Enero', amountPen: 140, dueDate: '2027-01-05' }],
    });
    assert.equal(feeBatch.status, 201);
    assert.equal(feeBatch.body.created, 1);

    // 5. Deportes LIVE + eventos + retos + tops
    const liveSes = await req('POST', '/api/v1/sports/live-sessions', 'tok_tea', { title: 'Amistoso Sub-14', groupId: 'grp_u14' });
    assert.equal(liveSes.status, 201);
    const liveId = (liveSes.body.item as { id: string }).id;
    assert.equal((await req('PATCH', `/api/v1/sports/live-sessions/${liveId}/status`, 'tok_tea', { status: 'LIVE' })).status, 200);
    assert.equal((await req('POST', `/api/v1/sports/live-sessions/${liveId}/events`, 'tok_tea', { eventType: 'GOAL', playerUid: 'stu_mig_1', playerName: 'Ana Lopez' })).status, 201);

    // 6. Notificaciones dispatch + FCM tokens + Institucional
    const disp = await req('POST', '/api/v1/notifications/dispatch', 'tok_tea', {
      targetUids: ['stu_mig_1'],
      category: 'TRAININGS',
      title: 'Cambio de horario',
      body: 'Tu entrenamiento se movió a las 18:30.',
    });
    assert.equal(disp.status, 201);
    assert.equal(disp.body.delivered, 1);

    assert.equal((await req('POST', '/api/v1/notifications/fcm-tokens', 'tok_stu', { token: 'fcm_device_token_valid_123456', deviceLabel: 'Galaxy A25' })).status, 201);
    assert.equal((await req('DELETE', '/api/v1/notifications/fcm-tokens', 'tok_stu')).status, 200);

    const revRes = await req('POST', '/api/v1/institutional/reviews', 'tok_stu', { rating: 5, comment: 'Muy buenos profesores.' });
    assert.equal(revRes.status, 201);
    const revId = (revRes.body.item as { id: string }).id;
    assert.equal((await req('PATCH', `/api/v1/institutional/reviews/${revId}`, 'tok_sa', { published: true })).status, 200);

    const cmpRes = await req('POST', '/api/v1/institutional/complaints', 'tok_stu', { category: 'RECLAMO', detail: 'Detalle de prueba suficientemente largo.' });
    assert.equal(cmpRes.status, 201);
    const cmpId = (cmpRes.body.item as { id: string }).id;
    assert.equal((await req('PATCH', `/api/v1/institutional/complaints/${cmpId}`, 'tok_sa', { status: 'RESOLVED', resolutionNotes: 'Atendido.' })).status, 200);
  } finally {
    await new Promise<void>((resolve, reject) => server.close((e) => (e ? reject(e) : resolve())));
    await db.close();
  }
});
