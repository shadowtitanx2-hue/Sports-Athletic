import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createDbClient, type DbClient } from '../src/db/pool.js';
import { runMigrations } from '../src/db/migrate.js';
import { loadConfig } from '../src/config.js';
import { createApp } from '../src/app.js';
import { generateSecureAccessCode, sha256Hex } from '../src/auth/ownership.js';
import {
  issueSuperAdminRecoveryChallenge,
  verifySuperAdminRecoveryChallenge,
} from '../src/auth/superAdminRecovery.js';
import type {
  AuthUserRecord,
  TokenVerifier,
  UserLookupService,
  VerifiedIdentity,
} from '../src/auth/firebaseAdmin.js';

class MockIdentityProvider implements TokenVerifier, UserLookupService {
  private readonly tokens = new Map<string, VerifiedIdentity>();
  private readonly users = new Map<string, AuthUserRecord>();

  registerToken(token: string, identity: VerifiedIdentity) {
    this.tokens.set(token, identity);
  }

  registerUser(record: AuthUserRecord) {
    this.users.set(record.uid, record);
  }

  async verifyIdToken(idToken: string): Promise<VerifiedIdentity> {
    const found = this.tokens.get(idToken);
    if (!found) throw new Error('Invalid token');
    return found;
  }

  async getUserByUid(uid: string): Promise<AuthUserRecord | null> {
    return this.users.get(uid) ?? null;
  }
}

async function startServer(
  db: DbClient,
  verifier: MockIdentityProvider,
  envOverrides: NodeJS.ProcessEnv = {}
) {
  const config = loadConfig({
    NODE_ENV: 'test',
    ALLOWED_ORIGINS: 'https://allowed.example.invalid',
    QR_SIGNING_SECRET: 'test-qr-secret-key-at-least-32-chars-long',
    RATE_LIMIT_MAX_REQUESTS: '200',
    AUTH_RATE_LIMIT_MAX_REQUESTS: '50',
    ...envOverrides,
  });
  const app = createApp({
    db,
    config,
    tokenVerifier: verifier,
    userLookup: verifier,
  });
  const server = http.createServer(app);
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address() as { port: number };
  const baseUrl = `http://127.0.0.1:${addr.port}`;

  async function req(
    method: string,
    urlPath: string,
    token?: string,
    body?: unknown,
    headers: Record<string, string> = {}
  ) {
    const finalHeaders: Record<string, string> = {
      'Content-Type': 'application/json',
      ...headers,
    };
    if (token) finalHeaders.Authorization = `Bearer ${token}`;
    const res = await fetch(`${baseUrl}${urlPath}`, {
      method,
      headers: finalHeaders,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
    const json = (await res.json().catch(() => ({}))) as Record<string, unknown>;
    return { status: res.status, body: json };
  }

  return {
    req,
    close: async () => {
      await new Promise<void>((resolve) => server.close(() => resolve()));
    },
  };
}

test('SUPER_ADMIN recovery está deshabilitada por defecto y exige bandera explícita', async () => {
  assert.equal(loadConfig({ NODE_ENV: 'test' }).superAdminRecoveryEnabled, false);
  assert.equal(
    loadConfig({ NODE_ENV: 'test', SUPER_ADMIN_RECOVERY_ENABLED: 'false' }).superAdminRecoveryEnabled,
    false
  );
  assert.equal(
    loadConfig({ NODE_ENV: 'test', SUPER_ADMIN_RECOVERY_ENABLED: 'true' }).superAdminRecoveryEnabled,
    true
  );
  assert.throws(
    () => loadConfig({ NODE_ENV: 'test', SUPER_ADMIN_RECOVERY_ENABLED: 'enabled' }),
    /Invalid SUPER_ADMIN_RECOVERY_ENABLED/
  );

  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('sa_orig_1', 'eltails9000@gmail.com', 'Admin Principal', 'SUPER_ADMIN', 'ACTIVE', TRUE)`
  );
  verifier.registerToken('tok_sa_orig', {
    uid: 'sa_orig_1',
    email: 'eltails9000@gmail.com',
    emailVerified: true,
    displayName: 'Admin Principal',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });

  await assert.rejects(
    () =>
      issueSuperAdminRecoveryChallenge(db, {
        enabled: false,
        targetEmail: 'eltails9000@gmail.com',
      }),
    /SUPER_ADMIN_RECOVERY_DISABLED|deshabilitada/
  );

  const srvDefault = await startServer(db, verifier);
  try {
    const res = await srvDefault.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_orig', {
      code: 'SALSA-1234567890AB-CDEF12345678-90ABCDEF1234',
    });
    assert.equal(res.status, 403);
    assert.equal((res.body.error as { code: string }).code, 'SUPER_ADMIN_RECOVERY_DISABLED');
  } finally {
    await srvDefault.close();
    await db.close();
  }
});

test('Recuperación completa SUPER_ADMIN preserva UID/rol/status, rechaza ataques, limita intentos y registra auditoría sin secretos', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();

  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('sa_orig_uid', 'eltails9000@gmail.com', 'Admin Principal', 'SUPER_ADMIN', 'ACTIVE', TRUE),
            ('adm_user_1', 'shadowtitanx2@gmail.com', 'Admin Dos', 'ADMIN', 'ACTIVE', TRUE),
            ('tea_user_1', 'tea.una@example.invalid', 'Docente Uno', 'TEACHER', 'ACTIVE', TRUE),
            ('stu_user_1', 'stu.uno@example.invalid', 'Alumno Uno', 'STUDENT', 'ACTIVE', TRUE),
            ('par_user_1', 'par.uno@example.invalid', 'Padre Uno', 'PARENT', 'ACTIVE', TRUE),
            ('gst_user_1', 'gst.uno@example.invalid', 'Invitado Uno', 'GUEST', 'ACTIVE', TRUE)`
  );

  // Unicidad a nivel DB: no se puede crear una segunda cuenta SUPER_ADMIN
  await assert.rejects(
    () =>
      db.query(
        `INSERT INTO users (uid, email, display_name, role, status, email_verified)
         VALUES ('sa_second', 'fake.sa@example.invalid', 'Fake SA', 'SUPER_ADMIN', 'ACTIVE', TRUE)`
      ),
    /unique|idx_users_single_super_admin/i
  );

  // Seed existing codes for SUPER_ADMIN (old leaked/lost code) + untouched ADMIN/TEACHER codes
  const oldSaAdminCode = generateSecureAccessCode();
  const intactTeacherCode = generateSecureAccessCode();
  await db.query(
    `INSERT INTO admin_access_codes (id, code_hash, code_prefix, role, target_email, status, max_uses, uses_count, expires_at, created_by_uid)
     VALUES ('ac_old_sa', $1, $2, 'ADMIN', 'eltails9000@gmail.com', 'ACTIVE', 5, 1, NOW() + INTERVAL '7 days', 'sa_orig_uid'),
            ('ac_tea_keep', $3, $4, 'TEACHER', 'tea.una@example.invalid', 'ACTIVE', 3, 0, NOW() + INTERVAL '7 days', 'sa_orig_uid')`,
    [
      sha256Hex(oldSaAdminCode),
      oldSaAdminCode.slice(0, 8),
      sha256Hex(intactTeacherCode),
      intactTeacherCode.slice(0, 8),
    ]
  );

  verifier.registerToken('tok_sa_orig', {
    uid: 'sa_orig_uid',
    email: 'eltails9000@gmail.com',
    emailVerified: true,
    displayName: 'Admin Principal',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_sa_unverified', {
    uid: 'sa_orig_uid',
    email: 'eltails9000@gmail.com',
    emailVerified: false,
    displayName: 'Admin Principal',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_sa_wrong_email', {
    uid: 'sa_orig_uid',
    email: 'attacker@example.invalid',
    emailVerified: true,
    displayName: 'Attacker Email',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_sa_wrong_uid', {
    uid: 'attacker_other_uid',
    email: 'eltails9000@gmail.com',
    emailVerified: true,
    displayName: 'Attacker UID',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_adm_1', {
    uid: 'adm_user_1',
    email: 'shadowtitanx2@gmail.com',
    emailVerified: true,
    displayName: 'Admin Dos',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_stu_1', {
    uid: 'stu_user_1',
    email: 'stu.uno@example.invalid',
    emailVerified: true,
    displayName: 'Alumno Uno',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });

  // Wrong target email rejected at CLI/service issuance
  await assert.rejects(
    () =>
      issueSuperAdminRecoveryChallenge(db, {
        enabled: true,
        targetEmail: 'wrong.sa@example.invalid',
      }),
    /SUPER_ADMIN_EMAIL_MISMATCH|no coincide/i
  );

  // Issue first recovery challenge (TTL 15 min, maxAttempts 3)
  const issued1 = await issueSuperAdminRecoveryChallenge(db, {
    enabled: true,
    targetEmail: '  ELTAILS9000@GMAIL.COM ',
    ttlMinutes: 15,
    maxAttempts: 3,
    issuedByOperator: 'test-operator',
    reason: 'Recuperación de prueba',
  });
  assert.equal(issued1.targetUid, 'sa_orig_uid');
  assert.equal(issued1.targetEmail, 'eltails9000@gmail.com');
  assert.equal(issued1.role, 'SUPER_ADMIN');
  assert.equal(issued1.status, 'ACTIVE');
  assert.equal(issued1.maxUses, 1);
  assert.equal(issued1.revokedAdminCodesCount, 1);
  assert.ok(issued1.recoveryCode.startsWith('SALSA-'));

  // Hash-only storage check in super_admin_recovery_challenges
  const stored1 = await db.query<{ code_hash: string; code_prefix: string; status: string }>(
    'SELECT code_hash, code_prefix, status FROM super_admin_recovery_challenges WHERE id = $1',
    [issued1.challengeId]
  );
  assert.equal(stored1.rows[0]?.code_hash, sha256Hex(issued1.recoveryCode));
  assert.notEqual(stored1.rows[0]?.code_hash, issued1.recoveryCode);
  assert.equal(stored1.rows[0]?.status, 'ACTIVE');

  // Other roles' codes remain completely untouched
  const teaCodeRow = await db.query<{ status: string }>(
    "SELECT status FROM admin_access_codes WHERE id = 'ac_tea_keep'"
  );
  assert.equal(teaCodeRow.rows[0]?.status, 'ACTIVE');

  const issuedSecrets: string[] = [issued1.recoveryCode];
  const srv = await startServer(db, verifier, {
    SUPER_ADMIN_RECOVERY_ENABLED: 'true',
    RATE_LIMIT_MAX_REQUESTS: '300',
    AUTH_RATE_LIMIT_MAX_REQUESTS: '100',
  });

  try {
    // 1. Forbidden bypass routes for SUPER_ADMIN
    const firstSetupDeny = await srv.req('POST', '/api/v1/auth/first-access-setup', 'tok_sa_orig', {
      code: issued1.recoveryCode,
    });
    assert.equal(firstSetupDeny.status, 403);
    assert.equal((firstSetupDeny.body.error as { code: string }).code, 'ROLE_FORBIDDEN');

    const genericRecDeny = await srv.req('POST', '/api/v1/auth/recovery-code/verify', 'tok_sa_orig', {
      code: issued1.recoveryCode,
    });
    assert.equal(genericRecDeny.status, 403);
    assert.equal((genericRecDeny.body.error as { code: string }).code, 'ROLE_FORBIDDEN');

    const resetViaSessionDeny = await srv.req('POST', '/api/v1/users/sa_orig_uid/reset-access', 'tok_sa_orig');
    assert.equal(resetViaSessionDeny.status, 403);
    assert.equal((resetViaSessionDeny.body.error as { code: string }).code, 'SUPER_ADMIN_RECOVERY_DEDICATED_REQUIRED');

    // 2. ADMIN cannot recover SUPER_ADMIN and cannot convert/elevate role
    const adminRecoverSa = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_adm_1', {
      code: issued1.recoveryCode,
    });
    assert.equal(adminRecoverSa.status, 403);
    assert.equal((adminRecoverSa.body.error as { code: string }).code, 'SUPER_ADMIN_ONLY');

    const adminGrantRole = await srv.req('PATCH', '/api/v1/users/adm_user_1/role', 'tok_adm_1', {
      role: 'ADMIN',
    });
    assert.equal(adminGrantRole.status, 403);

    const selfElevateProfile = await srv.req('PATCH', '/api/v1/auth/profile', 'tok_stu_1', {
      role: 'SUPER_ADMIN',
    });
    assert.equal(selfElevateProfile.status, 400);

    const inviteSaDeny = await srv.req('POST', '/api/v1/auth/invites', 'tok_sa_orig', {
      email: 'new.sa@example.invalid',
      invitedName: 'Attempt SA',
      role: 'SUPER_ADMIN',
    });
    assert.equal(inviteSaDeny.status, 400);

    // 3. Unverified email rejected
    const unverifiedRes = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_unverified', {
      code: issued1.recoveryCode,
    });
    assert.equal(unverifiedRes.status, 403);
    assert.equal((unverifiedRes.body.error as { code: string }).code, 'EMAIL_UNVERIFIED');

    // 4. Wrong email rejected
    const wrongEmailRes = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_wrong_email', {
      code: issued1.recoveryCode,
    });
    assert.equal(wrongEmailRes.status, 403);
    assert.equal((wrongEmailRes.body.error as { code: string }).code, 'SUPER_ADMIN_IDENTITY_MISMATCH');

    // 5. Wrong UID rejected (even with matching email!)
    const wrongUidRes = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_wrong_uid', {
      code: issued1.recoveryCode,
    });
    assert.equal(wrongUidRes.status, 403);
    assert.equal((wrongUidRes.body.error as { code: string }).code, 'SUPER_ADMIN_IDENTITY_MISMATCH');

    // 6. Expired challenge rejected and transitioned to EXPIRED
    await db.query(
      "UPDATE super_admin_recovery_challenges SET expires_at = NOW() - INTERVAL '1 minute' WHERE id = $1",
      [issued1.challengeId]
    );
    const expiredRes = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_orig', {
      code: issued1.recoveryCode,
    });
    assert.equal(expiredRes.status, 403);
    assert.equal((expiredRes.body.error as { code: string }).code, 'SUPER_ADMIN_RECOVERY_EXPIRED');

    // 7. Issue second challenge (maxAttempts=2) and trigger brute-force LOCKED
    const issued2 = await issueSuperAdminRecoveryChallenge(db, {
      enabled: true,
      targetEmail: 'eltails9000@gmail.com',
      ttlMinutes: 15,
      maxAttempts: 2,
    });
    issuedSecrets.push(issued2.recoveryCode);

    const bad1 = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_orig', {
      code: 'SALSA-WRONG0000000-WRONG0000000-WRONG0000000',
    });
    assert.equal(bad1.status, 403);
    assert.equal((bad1.body.error as { code: string }).code, 'INVALID_SUPER_ADMIN_RECOVERY_CODE');

    const bad2Lock = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_orig', {
      code: 'SALSA-WRONG0000001-WRONG0000001-WRONG0000001',
    });
    assert.equal(bad2Lock.status, 429);
    assert.equal((bad2Lock.body.error as { code: string }).code, 'SUPER_ADMIN_RECOVERY_LOCKED');

    // Even valid code from locked challenge is rejected
    const afterLockRes = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_orig', {
      code: issued2.recoveryCode,
    });
    assert.equal(afterLockRes.status, 429);
    assert.equal((afterLockRes.body.error as { code: string }).code, 'SUPER_ADMIN_RECOVERY_LOCKED');

    // 8. Issue third valid challenge and verify concurrency -> strictly 1 success, preserves UID/role/status
    const issued3 = await issueSuperAdminRecoveryChallenge(db, {
      enabled: true,
      targetEmail: 'eltails9000@gmail.com',
      ttlMinutes: 15,
      maxAttempts: 5,
    });
    issuedSecrets.push(issued3.recoveryCode);

    const concurrent = await Promise.all(
      Array.from({ length: 4 }, () =>
        srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_orig', {
          code: issued3.recoveryCode,
        })
      )
    );
    const successes = concurrent.filter((r) => r.status === 200);
    const denieds = concurrent.filter((r) => r.status === 403);
    assert.equal(successes.length, 1);
    assert.equal(denieds.length, 3);
    assert.equal(successes[0]!.body.uid, 'sa_orig_uid');
    assert.equal(successes[0]!.body.email, 'eltails9000@gmail.com');
    assert.equal(successes[0]!.body.role, 'SUPER_ADMIN');
    assert.equal(successes[0]!.body.status, 'ACTIVE');
    assert.equal(successes[0]!.body.mustResetAccessCode, false);

    // Reuse fails
    const reuseRes = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_orig', {
      code: issued3.recoveryCode,
    });
    assert.equal(reuseRes.status, 403);
    assert.equal((reuseRes.body.error as { code: string }).code, 'SUPER_ADMIN_RECOVERY_USED');

    // DB integrity: still strictly 1 SUPER_ADMIN, exact same uid/email/status, must_reset_access_code=false
    const saUsers = await db.query<{
      uid: string;
      email: string;
      role: string;
      status: string;
      must_reset_access_code: boolean;
    }>("SELECT uid, email, role, status, must_reset_access_code FROM users WHERE role = 'SUPER_ADMIN'");
    assert.equal(saUsers.rows.length, 1);
    assert.equal(saUsers.rows[0]?.uid, 'sa_orig_uid');
    assert.equal(saUsers.rows[0]?.email, 'eltails9000@gmail.com');
    assert.equal(saUsers.rows[0]?.status, 'ACTIVE');
    assert.equal(saUsers.rows[0]?.must_reset_access_code, false);

    // All other accounts untouched
    const otherUsers = await db.query<{ uid: string; role: string; status: string }>(
      "SELECT uid, role, status FROM users WHERE uid <> 'sa_orig_uid' ORDER BY uid ASC"
    );
    assert.deepEqual(
      otherUsers.rows.map((u) => `${u.uid}:${u.role}:${u.status}`),
      [
        'adm_user_1:ADMIN:ACTIVE',
        'gst_user_1:GUEST:ACTIVE',
        'par_user_1:PARENT:ACTIVE',
        'stu_user_1:STUDENT:ACTIVE',
        'tea_user_1:TEACHER:ACTIVE',
      ]
    );

    // 9. Post-recovery: SUPER_ADMIN ensures session cleanly & configures a new administrative code from panel
    const ensureRes = await srv.req('POST', '/api/v1/auth/session/ensure', 'tok_sa_orig');
    assert.equal(ensureRes.status, 200);
    assert.equal(ensureRes.body.uid, 'sa_orig_uid');
    assert.equal(ensureRes.body.role, 'SUPER_ADMIN');
    assert.equal(ensureRes.body.mustResetAccessCode, false);

    const newAdminCodeRes = await srv.req('POST', '/api/v1/auth/admin-access-codes', 'tok_sa_orig', {
      role: 'ADMIN',
      targetEmail: 'eltails9000@gmail.com',
      maxUses: 5,
      expiresInDays: 30,
    });
    assert.equal(newAdminCodeRes.status, 201);
    const panelAdminCode = String(newAdminCodeRes.body.code);
    issuedSecrets.push(panelAdminCode);

    const verifyNewAdminCode = await srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_sa_orig', {
      code: panelAdminCode,
    });
    assert.equal(verifyNewAdminCode.status, 200);
    assert.equal(verifyNewAdminCode.body.verified, true);
    assert.equal(verifyNewAdminCode.body.consumed, true);

    // 10. Audit logs contain issued, verified & failed events, and ZERO plaintext codes
    const audits = await db.query<{ action: string; outcome: string; previous_summary: string; new_summary: string }>(
      'SELECT action, outcome, previous_summary, new_summary FROM audit_logs'
    );
    const auditPairs = new Set(audits.rows.map((r) => `${r.action}:${r.outcome}`));
    assert.ok(auditPairs.has('SUPER_ADMIN_RECOVERY_ISSUED:SUCCESS'));
    assert.ok(auditPairs.has('SUPER_ADMIN_RECOVERY_VERIFIED:SUCCESS'));
    assert.ok(auditPairs.has('FAILED_SUPER_ADMIN_RECOVERY:DENIED'));

    for (const row of audits.rows) {
      for (const secret of issuedSecrets) {
        assert.ok(!row.new_summary.includes(secret), 'Plaintext code leaked into audit_logs.new_summary');
        assert.ok(!row.previous_summary.includes(secret), 'Plaintext code leaked into audit_logs.previous_summary');
      }
    }
  } finally {
    await srv.close();
    await db.close();
  }
});

test('Rate limiting HTTP por ruta protege /auth/super-admin-recovery/verify contra ráfagas', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('sa_rl_rec', 'eltails9000@gmail.com', 'SA RL', 'SUPER_ADMIN', 'ACTIVE', TRUE)`
  );
  verifier.registerToken('tok_sa_rl', {
    uid: 'sa_rl_rec',
    email: 'eltails9000@gmail.com',
    emailVerified: true,
    displayName: 'SA RL',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });

  await issueSuperAdminRecoveryChallenge(db, {
    enabled: true,
    targetEmail: 'eltails9000@gmail.com',
    maxAttempts: 10,
  });

  const srv = await startServer(db, verifier, {
    SUPER_ADMIN_RECOVERY_ENABLED: 'true',
    RATE_LIMIT_MAX_REQUESTS: '100',
    AUTH_RATE_LIMIT_MAX_REQUESTS: '2',
  });
  try {
    const a1 = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_rl', {
      code: 'SALSA-WRONG1111111-WRONG1111111-WRONG1111111',
    });
    const a2 = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_rl', {
      code: 'SALSA-WRONG2222222-WRONG2222222-WRONG2222222',
    });
    const a3 = await srv.req('POST', '/api/v1/auth/super-admin-recovery/verify', 'tok_sa_rl', {
      code: 'SALSA-WRONG3333333-WRONG3333333-WRONG3333333',
    });
    assert.equal(a1.status, 403);
    assert.equal(a2.status, 403);
    assert.equal(a3.status, 429);
    assert.equal((a3.body.error as { code: string }).code, 'RATE_LIMITED');
  } finally {
    await srv.close();
    await db.close();
  }
});
