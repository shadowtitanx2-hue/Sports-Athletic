import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import http from 'node:http';
import net from 'node:net';
import { buildPgSslConfig, createDbClient, type DbClient } from '../src/db/pool.js';
import { runMigrations } from '../src/db/migrate.js';
import { loadConfig } from '../src/config.js';
import { createApp } from '../src/app.js';
import { sanitizeAuditText } from '../src/audit/auditService.js';
import { generateSecureAccessCode, sha256Hex, USER_QUOTA_LIMITS } from '../src/auth/ownership.js';
import { InMemoryRateLimitStore } from '../src/middleware/authMiddleware.js';
import { RedisRateLimitStore } from '../src/middleware/redisRateLimitStore.js';
import type {
  AppCheckVerifier,
  AuthUserRecord,
  TokenVerifier,
  UserLookupService,
  VerifiedAppCheck,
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
  envOverrides: NodeJS.ProcessEnv = {},
  appCheckVerifier?: AppCheckVerifier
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
    appCheckVerifier,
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
    return { status: res.status, headers: res.headers, body: json };
  }

  return {
    req,
    close: async () => {
      await new Promise<void>((resolve) => server.close(() => resolve()));
    },
  };
}

test('SSL confighelper: verifica TLS por defecto, rechaza rejectUnauthorized=false en producción y acepta CA', () => {
  assert.equal(buildPgSslConfig({ ssl: false }), undefined);
  assert.deepEqual(buildPgSslConfig({ ssl: true, nodeEnv: 'production' }), {
    rejectUnauthorized: true,
  });
  assert.throws(
    () => buildPgSslConfig({ ssl: true, rejectUnauthorized: false, nodeEnv: 'production' }),
    /cannot be false in production/
  );
  assert.deepEqual(
    buildPgSslConfig({ ssl: true, rejectUnauthorized: false, nodeEnv: 'development' }),
    { rejectUnauthorized: false }
  );
  assert.deepEqual(
    buildPgSslConfig({ ssl: true, ca: '-----BEGIN CERT-----', nodeEnv: 'production' }),
    { rejectUnauthorized: true, ca: '-----BEGIN CERT-----' }
  );
  assert.throws(
    () =>
      loadConfig({
        NODE_ENV: 'production',
        QR_SIGNING_SECRET: 'a'.repeat(40),
        PG_SSL: 'true',
        PG_SSL_REJECT_UNAUTHORIZED: 'false',
      }),
    /PG_SSL_REJECT_UNAUTHORIZED/
  );
});

test('Transacciones y SAVEPOINTs anidados en PGlite hacen rollback parcial y total correctamente', async () => {
  const db = createDbClient({ driver: 'pglite' });
  try {
    await db.query('CREATE TABLE tx_probe (id TEXT PRIMARY KEY)');

    await assert.rejects(
      db.transaction(async (tx) => {
        await tx.query("INSERT INTO tx_probe (id) VALUES ('outer_rollback')");
        throw new Error('forced_outer_error');
      }),
      /forced_outer_error/
    );
    const afterOuter = await db.query('SELECT * FROM tx_probe');
    assert.equal(afterOuter.rows.length, 0);

    await db.transaction(async (tx) => {
      await tx.query("INSERT INTO tx_probe (id) VALUES ('outer_keep')");
      await assert.rejects(
        tx.transaction(async (nestedTx) => {
          await nestedTx.query("INSERT INTO tx_probe (id) VALUES ('inner_rollback')");
          throw new Error('forced_inner_error');
        }),
        /forced_inner_error/
      );
      await tx.transaction(async (nestedOk) => {
        await nestedOk.query("INSERT INTO tx_probe (id) VALUES ('inner_commit')");
      });
    });

    const finalRows = await db.query<{ id: string }>('SELECT id FROM tx_probe ORDER BY id ASC');
    assert.deepEqual(
      finalRows.rows.map((r) => r.id),
      ['inner_commit', 'outer_keep']
    );
  } finally {
    await db.close();
  }
});

test('Migraciones atómicas: SQL fallido revierte tablas parciales y no registra versión', async () => {
  const tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'sal-mig-atomic-'));
  const db = createDbClient({ driver: 'pglite' });
  try {
    await fs.writeFile(
      path.join(tmpDir, '001_good.sql'),
      'CREATE TABLE good_table (id TEXT PRIMARY KEY);'
    );
    await fs.writeFile(
      path.join(tmpDir, '002_bad.sql'),
      'CREATE TABLE should_rollback (id TEXT PRIMARY KEY); SELECT * FROM missing_table_xyz;'
    );

    await assert.rejects(() => runMigrations(db, tmpDir));

    const migRows = await db.query<{ version: number }>(
      'SELECT version FROM schema_migrations ORDER BY version ASC'
    );
    assert.deepEqual(
      migRows.rows.map((r) => Number(r.version)),
      [1]
    );

    const tables = await db.query<{ table_name: string }>(
      `SELECT table_name FROM information_schema.tables
       WHERE table_schema = 'public' AND table_name IN ('good_table', 'should_rollback')
       ORDER BY table_name ASC`
    );
    assert.deepEqual(
      tables.rows.map((t) => t.table_name),
      ['good_table']
    );
  } finally {
    await db.close();
    await fs.rm(tmpDir, { recursive: true, force: true });
  }
});

test('Auditoría: redacta secretos, tokens, passwords, JWTs, códigos y aborta transacción si falla', async () => {
  const redacted = sanitizeAuditText(
    'Bearer abc.def.ghi password=supersecret token:"tok123" accessCode=SAL-ABCD-EFGH eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.sig SAL-1234-5678'
  );
  assert.ok(!redacted.includes('supersecret'));
  assert.ok(!redacted.includes('tok123'));
  assert.ok(!redacted.includes('abc.def.ghi'));
  assert.ok(!redacted.includes('SAL-ABCD-EFGH'));
  assert.ok(!redacted.includes('SAL-1234-5678'));
  assert.ok(!redacted.includes('eyJhbGciOiJIUzI1NiJ9'));
  assert.ok(redacted.includes('[REDACTED]'));
  assert.ok(redacted.includes('[REDACTED_JWT]'));
  assert.ok(redacted.includes('[REDACTED_CODE]'));

  const code = generateSecureAccessCode();
  assert.match(code, /^SAL-[0-9A-F]{8}-[0-9A-F]{8}$/);

  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('sa_aud', 'sa.aud@example.invalid', 'SA Audit', 'SUPER_ADMIN', 'ACTIVE', TRUE),
            ('stu_aud', 'stu.aud@example.invalid', 'Stu Audit', 'STUDENT', 'ACTIVE', TRUE)`
  );
  await db.query(
    `INSERT INTO app_settings (id, academy_name, izipay_enabled, parent_portal_enabled)
     VALUES ('main', 'Audit Test', FALSE, FALSE)
     ON CONFLICT (id) DO NOTHING`
  );
  verifier.registerToken('tok_sa', {
    uid: 'sa_aud',
    email: 'sa.aud@example.invalid',
    emailVerified: true,
    displayName: 'SA Audit',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });

  // Block audit_logs inserts via trigger to prove enclosing transaction rolls back
  await db.exec!(
    `CREATE OR REPLACE FUNCTION fail_audit_insert() RETURNS trigger AS $$
     BEGIN RAISE EXCEPTION 'audit_storage_unavailable'; END;
     $$ LANGUAGE plpgsql;
     CREATE TRIGGER trg_fail_audit BEFORE INSERT ON audit_logs
     FOR EACH ROW EXECUTE FUNCTION fail_audit_insert();`
  );

  const srv = await startServer(db, verifier);
  try {
    const res = await srv.req('PATCH', '/api/v1/users/stu_aud/status', 'tok_sa', {
      status: 'SUSPENDED',
    });
    assert.equal(res.status, 500);
    const checkUser = await db.query<{ status: string }>(
      "SELECT status FROM users WHERE uid = 'stu_aud'"
    );
    assert.equal(checkUser.rows[0]?.status, 'ACTIVE');
  } finally {
    await srv.close();
    await db.close();
  }
});

test('POST /users valida identidad autoritativa en Firebase Admin y respeta emailVerified + cuotas', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('sa_u', 'sa.u@example.invalid', 'SA', 'SUPER_ADMIN', 'ACTIVE', TRUE)`
  );
  verifier.registerToken('tok_sa', {
    uid: 'sa_u',
    email: 'sa.u@example.invalid',
    emailVerified: true,
    displayName: 'SA',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerUser({
    uid: 'fb_unverified',
    email: 'unver@example.invalid',
    emailVerified: false,
    disabled: false,
    displayName: 'Unverified',
  });
  verifier.registerUser({
    uid: 'fb_disabled',
    email: 'dis@example.invalid',
    emailVerified: true,
    disabled: true,
    displayName: 'Disabled',
  });

  // Register enough verified ADMIN candidates to test concurrent quota cap
  for (let i = 1; i <= USER_QUOTA_LIMITS.ADMIN + 2; i++) {
    verifier.registerUser({
      uid: `fb_adm_${i}`,
      email: `adm${i}@example.invalid`,
      emailVerified: true,
      disabled: false,
      displayName: `Admin ${i}`,
    });
  }

  const srv = await startServer(db, verifier);
  try {
    // Missing in Firebase Auth -> 404
    const forged = await srv.req('POST', '/api/v1/users', 'tok_sa', {
      uid: 'nonexistent_uid',
      email: 'fake@example.invalid',
      displayName: 'Fake User',
      role: 'STUDENT',
    });
    assert.equal(forged.status, 404);

    // Disabled in Firebase Auth -> 403
    const disabled = await srv.req('POST', '/api/v1/users', 'tok_sa', {
      uid: 'fb_disabled',
      email: 'dis@example.invalid',
      displayName: 'Disabled User',
      role: 'STUDENT',
    });
    assert.equal(disabled.status, 403);

    // Email mismatch -> 409
    const mismatch = await srv.req('POST', '/api/v1/users', 'tok_sa', {
      uid: 'fb_unverified',
      email: 'other@example.invalid',
      displayName: 'Mismatch User',
      role: 'STUDENT',
    });
    assert.equal(mismatch.status, 409);

    // Quota was NOT incremented by failed attempts
    const qBefore = await db.query<{ students_created: number }>(
      "SELECT students_created FROM user_creation_quotas WHERE scope = 'GLOBAL'"
    );
    assert.equal(Number(qBefore.rows[0]?.students_created ?? 0), 0);

    // Unverified user stored with email_verified = false (NEVER hardcoded true)
    const unverOk = await srv.req('POST', '/api/v1/users', 'tok_sa', {
      uid: 'fb_unverified',
      email: 'unver@example.invalid',
      displayName: 'Unverified User',
      role: 'STUDENT',
    });
    assert.equal(unverOk.status, 201);
    assert.equal(unverOk.body.emailVerified, false);
    const dbUnver = await db.query<{ email_verified: boolean }>(
      "SELECT email_verified FROM users WHERE uid = 'fb_unverified'"
    );
    assert.equal(dbUnver.rows[0]?.email_verified, false);

    // Duplicate UID rejected before incrementing quota
    const dup = await srv.req('POST', '/api/v1/users', 'tok_sa', {
      uid: 'fb_unverified',
      email: 'unver@example.invalid',
      displayName: 'Dup User',
      role: 'STUDENT',
    });
    assert.equal(dup.status, 409);
    const qAfterDup = await db.query<{ students_created: number }>(
      "SELECT students_created FROM user_creation_quotas WHERE scope = 'GLOBAL'"
    );
    assert.equal(Number(qAfterDup.rows[0]?.students_created), 1);

    // Concurrent ADMIN creations never exceed USER_QUOTA_LIMITS.ADMIN
    const results = await Promise.all(
      Array.from({ length: USER_QUOTA_LIMITS.ADMIN + 2 }, (_, idx) =>
        srv.req('POST', '/api/v1/users', 'tok_sa', {
          uid: `fb_adm_${idx + 1}`,
          email: `adm${idx + 1}@example.invalid`,
          displayName: `Admin ${idx + 1}`,
          role: 'ADMIN',
        })
      )
    );
    const createdCount = results.filter((r) => r.status === 201).length;
    const rejectedCount = results.filter((r) => r.status === 403 && (r.body.error as { code: string })?.code === 'QUOTA_EXCEEDED').length;
    assert.equal(createdCount, USER_QUOTA_LIMITS.ADMIN);
    assert.equal(rejectedCount, 2);

    // SUPER_ADMIN escalation via POST /users blocked by strict enum validation
    const esc = await srv.req('POST', '/api/v1/users', 'tok_sa', {
      uid: 'fb_adm_1',
      email: 'adm1@example.invalid',
      displayName: 'Esc',
      role: 'SUPER_ADMIN',
    });
    assert.equal(esc.status, 400);
  } finally {
    await srv.close();
    await db.close();
  }
});

test('POST /auth/invites/claim bloquea ADMIN, colisiones con usuarios existentes, reintentos y correo vacío', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('sa_i', 'sa.i@example.invalid', 'SA', 'SUPER_ADMIN', 'ACTIVE', TRUE),
            ('susp_u', 'susp.u@example.invalid', 'Suspended', 'STUDENT', 'SUSPENDED', TRUE)`
  );
  verifier.registerToken('tok_sa', {
    uid: 'sa_i',
    email: 'sa.i@example.invalid',
    emailVerified: true,
    displayName: 'SA',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_adm_inv', {
    uid: 'new_adm_inv',
    email: 'adm.inv@example.invalid',
    emailVerified: true,
    displayName: 'Adm Inv',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_susp', {
    uid: 'susp_u',
    email: 'susp.u@example.invalid',
    emailVerified: true,
    displayName: 'Suspended',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_direct', {
    uid: 'new_direct_u',
    email: 'direct@example.invalid',
    emailVerified: true,
    displayName: 'Direct',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });

  const srv = await startServer(db, verifier);
  try {
    // 1. ADMIN invite blocked on BOTH /validate and /claim
    const admInv = await srv.req('POST', '/api/v1/auth/invites', 'tok_sa', {
      email: 'adm.inv@example.invalid',
      invitedName: 'Admin Candidate',
      role: 'ADMIN',
    });
    assert.equal(admInv.status, 201);
    const admCode = String(admInv.body.oneTimeAccessCode);

    const valAdm = await srv.req('POST', '/api/v1/auth/invites/validate', 'tok_adm_inv', {
      code: admCode,
    });
    assert.equal(valAdm.status, 403);
    assert.equal((valAdm.body.error as { code: string }).code, 'ADMIN_INVITE_LOCKED');

    const claimAdm = await srv.req('POST', '/api/v1/auth/invites/claim', 'tok_adm_inv', {
      code: admCode,
    });
    assert.equal(claimAdm.status, 403);
    assert.equal((claimAdm.body.error as { code: string }).code, 'ADMIN_INVITE_LOCKED');

    // 2. Existing suspended user CANNOT overwrite role/status via invite claim
    const suspInv = await srv.req('POST', '/api/v1/auth/invites', 'tok_sa', {
      email: 'susp.u@example.invalid',
      invitedName: 'Susp Bypass',
      role: 'TEACHER',
    });
    assert.equal(suspInv.status, 201);
    const claimSusp = await srv.req('POST', '/api/v1/auth/invites/claim', 'tok_susp', {
      code: String(suspInv.body.oneTimeAccessCode),
    });
    assert.equal(claimSusp.status, 409);
    assert.equal((claimSusp.body.error as { code: string }).code, 'USER_ALREADY_EXISTS');

    const suspAfter = await db.query<{ role: string; status: string }>(
      "SELECT role, status FROM users WHERE uid = 'susp_u'"
    );
    assert.equal(suspAfter.rows[0]?.role, 'STUDENT');
    assert.equal(suspAfter.rows[0]?.status, 'SUSPENDED');

    // 3. Invite with empty invited_email rejected even if token hash matches
    const blankCode = generateSecureAccessCode();
    await db.query(
      `INSERT INTO invites (id, token_hash, code_preview, role, invited_email, invited_name, expires_at, created_by_uid)
       VALUES ('inv_blank', $1, $2, 'STUDENT', '', 'No Email', NOW() + INTERVAL '2 days', 'sa_i')`,
      [sha256Hex(blankCode), blankCode.slice(0, 8)]
    );
    const claimBlank = await srv.req('POST', '/api/v1/auth/invites/claim', 'tok_direct', {
      code: blankCode,
    });
    assert.equal(claimBlank.status, 403);
    assert.equal((claimBlank.body.error as { code: string }).code, 'INVITE_EMAIL_REQUIRED');

    // 4. Direct /claim without prior /validate works once; concurrent replay rejected
    const directInv = await srv.req('POST', '/api/v1/auth/invites', 'tok_sa', {
      email: 'direct@example.invalid',
      invitedName: 'Direct Student',
      role: 'STUDENT',
    });
    assert.equal(directInv.status, 201);
    const directCode = String(directInv.body.oneTimeAccessCode);

    const [c1, c2] = await Promise.all([
      srv.req('POST', '/api/v1/auth/invites/claim', 'tok_direct', { code: directCode }),
      srv.req('POST', '/api/v1/auth/invites/claim', 'tok_direct', { code: directCode }),
    ]);
    const statuses = [c1.status, c2.status].sort((a, b) => a - b);
    assert.equal(statuses[0], 200);
    assert.ok(statuses[1] === 403 || statuses[1] === 409);
  } finally {
    await srv.close();
    await db.close();
  }
});

test('CORS devuelve 403, X-Correlation-Id se sanea y rate limiter estricto en auth devuelve 429 con Retry-After', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();

  // Bounded InMemoryRateLimitStore evicts oldest entries cleanly
  const bounded = new InMemoryRateLimitStore(100);
  for (let i = 0; i < 150; i++) {
    bounded.increment(`k_${i}`, 60_000, 1000);
  }

  const srv = await startServer(db, verifier, {
    RATE_LIMIT_MAX_REQUESTS: '50',
    AUTH_RATE_LIMIT_MAX_REQUESTS: '2',
  });
  try {
    // Disallowed CORS origin -> 403 (not 500)
    const corsDenied = await srv.req('GET', '/api/v1/public/app-status', undefined, undefined, {
      Origin: 'https://evil.example.invalid',
    });
    assert.equal(corsDenied.status, 403);
    assert.equal((corsDenied.body.error as { code: string }).code, 'CORS_ORIGIN_NOT_ALLOWED');

    // Invalid X-Correlation-Id replaced with sanitized corr_...
    const corrRes = await srv.req('GET', '/api/v1/public/app-status', undefined, undefined, {
      'X-Correlation-Id': 'bad header <script>',
    });
    const returnedCorr = corrRes.headers.get('x-correlation-id') || '';
    assert.match(returnedCorr, /^corr_[0-9a-f]{16}$/);

    // Strict auth rate limiter caps /auth/session/ensure at 2 requests
    const r1 = await srv.req('POST', '/api/v1/auth/session/ensure');
    const r2 = await srv.req('POST', '/api/v1/auth/session/ensure');
    const r3 = await srv.req('POST', '/api/v1/auth/session/ensure');
    assert.equal(r1.status, 401);
    assert.equal(r2.status, 401);
    assert.equal(r3.status, 429);
    assert.ok(Number(r3.headers.get('retry-after')) >= 1);
  } finally {
    await srv.close();
    await db.close();
  }
});

test('POST /auth/admin-access-codes/verify valida en servidor en tiempo constante, audita fallos y nunca expone code_hash', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('adm_v', 'adm.v@example.invalid', 'Admin Verify', 'ADMIN', 'ACTIVE', TRUE),
            ('adm_other', 'other.adm@example.invalid', 'Other Admin', 'ADMIN', 'ACTIVE', TRUE),
            ('susp_v', 'susp.v@example.invalid', 'Suspended', 'ADMIN', 'SUSPENDED', TRUE)`
  );

  const validCode = generateSecureAccessCode();
  const expiredCode = generateSecureAccessCode();
  await db.query(
    `INSERT INTO admin_access_codes (id, code_hash, code_prefix, role, target_email, status, max_uses, uses_count, expires_at, created_by_uid)
     VALUES ('ac_valid', $1, $2, 'ADMIN', 'adm.v@example.invalid', 'ACTIVE', 5, 0, NOW() + INTERVAL '7 days', 'adm_v'),
            ('ac_expired', $3, $4, 'ADMIN', 'adm.v@example.invalid', 'ACTIVE', 5, 0, NOW() - INTERVAL '1 day', 'adm_v')`,
    [sha256Hex(validCode), validCode.slice(0, 8), sha256Hex(expiredCode), expiredCode.slice(0, 8)]
  );

  verifier.registerToken('tok_adm_v', {
    uid: 'adm_v',
    email: 'adm.v@example.invalid',
    emailVerified: true,
    displayName: 'Admin Verify',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_adm_other', {
    uid: 'adm_other',
    email: 'other.adm@example.invalid',
    emailVerified: true,
    displayName: 'Other Admin',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_susp_v', {
    uid: 'susp_v',
    email: 'susp.v@example.invalid',
    emailVerified: true,
    displayName: 'Suspended',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });

  const srv = await startServer(db, verifier);
  try {
    // Listing codes NEVER exposes code_hash
    const listRes = await srv.req('GET', '/api/v1/auth/admin-access-codes', 'tok_adm_v');
    assert.equal(listRes.status, 200);
    const items = listRes.body.items as Array<Record<string, unknown>>;
    assert.ok(items.length >= 1);
    for (const item of items) {
      assert.equal('code_hash' in item, false);
      assert.equal('codeHash' in item, false);
    }

    // Valid code -> 200
    const okRes = await srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_adm_v', {
      code: validCode,
    });
    assert.equal(okRes.status, 200);
    assert.equal(okRes.body.verified, true);
    assert.equal(okRes.body.codeId, 'ac_valid');
    assert.equal('code_hash' in okRes.body, false);

    // Wrong code -> 403 and persists FAILED_ADMIN_ACCESS_CODE audit log
    const badRes = await srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_adm_v', {
      code: 'SAL-00000000-00000000',
    });
    assert.equal(badRes.status, 403);
    assert.equal((badRes.body.error as { code: string }).code, 'INVALID_ACCESS_CODE');

    // Expired code -> 403
    const expRes = await srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_adm_v', {
      code: expiredCode,
    });
    assert.equal(expRes.status, 403);

    // Another user's email cannot verify adm_v's code -> 403
    const otherRes = await srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_adm_other', {
      code: validCode,
    });
    assert.equal(otherRes.status, 403);

    // Inactive account session/ensure -> 403 + SESSION_DENIED_INACTIVE audit log
    const suspEnsure = await srv.req('POST', '/api/v1/auth/session/ensure', 'tok_susp_v');
    assert.equal(suspEnsure.status, 403);
    assert.equal((suspEnsure.body.error as { code: string }).code, 'ACCOUNT_SUSPENDED');

    const auditRows = await db.query<{ action: string; outcome: string; new_summary: string }>(
      'SELECT action, outcome, new_summary FROM audit_logs ORDER BY created_at ASC'
    );
    const actions = auditRows.rows.map((r) => `${r.action}:${r.outcome}`);
    assert.ok(actions.includes('VERIFY_ADMIN_ACCESS_CODE:SUCCESS'));
    assert.ok(actions.includes('FAILED_ADMIN_ACCESS_CODE:DENIED'));
    assert.ok(actions.includes('SESSION_DENIED_INACTIVE:DENIED'));
    // Plain code never leaks into audit logs
    for (const row of auditRows.rows) {
      assert.ok(!row.new_summary.includes(validCode));
      assert.ok(!row.new_summary.includes(expiredCode));
    }
  } finally {
    await srv.close();
    await db.close();
  }
});

test('App Check middleware soporta monitor/enforce, protege rutas privadas y deja abiertas rutas públicas', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('stu_ac', 'stu.ac@example.invalid', 'Stu AC', 'STUDENT', 'ACTIVE', TRUE)`
  );
  verifier.registerToken('tok_stu', {
    uid: 'stu_ac',
    email: 'stu.ac@example.invalid',
    emailVerified: true,
    displayName: 'Stu AC',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });

  const mockAppCheck: AppCheckVerifier = {
    async verifyToken(token: string): Promise<VerifiedAppCheck> {
      if (token === 'valid_appcheck_token') {
        return { appId: '1:123456:android:abcdef' };
      }
      if (token === 'outage_token') {
        const err = new Error('network outage') as Error & { code: string };
        err.code = 'app-check/internal-error';
        throw err;
      }
      throw new Error('Invalid App Check token');
    },
  };

  // MONITOR mode logs but does NOT block missing or invalid App Check token
  const monitorSrv = await startServer(db, verifier, { APP_CHECK_MODE: 'monitor' }, mockAppCheck);
  try {
    const resNoHeader = await monitorSrv.req('GET', '/api/v1/auth/profile', 'tok_stu');
    assert.equal(resNoHeader.status, 200);
    const resBadHeader = await monitorSrv.req('GET', '/api/v1/auth/profile', 'tok_stu', undefined, {
      'X-Firebase-AppCheck': 'bad_token',
    });
    assert.equal(resBadHeader.status, 200);
  } finally {
    await monitorSrv.close();
  }

  // ENFORCE mode rejects missing/invalid, returns 503 on outage, accepts valid, and skips public routes
  const enforceSrv = await startServer(db, verifier, { APP_CHECK_MODE: 'enforce' }, mockAppCheck);
  try {
    const pubRes = await enforceSrv.req('GET', '/api/v1/public/app-status');
    assert.equal(pubRes.status, 200);

    const healthRes = await enforceSrv.req('GET', '/api/v1/health');
    assert.equal(healthRes.status, 200);

    const missingRes = await enforceSrv.req('GET', '/api/v1/auth/profile', 'tok_stu');
    assert.equal(missingRes.status, 401);
    assert.equal((missingRes.body.error as { code: string }).code, 'APP_CHECK_REQUIRED');

    const invalidRes = await enforceSrv.req('GET', '/api/v1/auth/profile', 'tok_stu', undefined, {
      'X-Firebase-AppCheck': 'forged_token',
    });
    assert.equal(invalidRes.status, 401);
    assert.equal((invalidRes.body.error as { code: string }).code, 'APP_CHECK_INVALID');

    const outageRes = await enforceSrv.req('GET', '/api/v1/auth/profile', 'tok_stu', undefined, {
      'X-Firebase-AppCheck': 'outage_token',
    });
    assert.equal(outageRes.status, 503);
    assert.equal((outageRes.body.error as { code: string }).code, 'APP_CHECK_UNAVAILABLE');

    const okRes = await enforceSrv.req('GET', '/api/v1/auth/profile', 'tok_stu', undefined, {
      'X-Firebase-AppCheck': 'valid_appcheck_token',
    });
    assert.equal(okRes.status, 200);
  } finally {
    await enforceSrv.close();
    await db.close();
  }
});

test('RedisRateLimitStore habla RESP2 (AUTH, SELECT, EVAL) y loadConfig exige rate limit seguro en producción', async () => {
  // Production config guards
  assert.throws(
    () =>
      loadConfig({
        NODE_ENV: 'production',
        QR_SIGNING_SECRET: 'a'.repeat(40),
        RATE_LIMIT_STORE: 'memory',
      }),
    /RATE_LIMIT_ALLOW_MEMORY_IN_PROD/
  );
  assert.throws(
    () =>
      loadConfig({
        NODE_ENV: 'production',
        QR_SIGNING_SECRET: 'a'.repeat(40),
        RATE_LIMIT_STORE: 'redis',
        REDIS_URL: 'rediss://cache.example.invalid:6380',
        REDIS_TLS_REJECT_UNAUTHORIZED: 'false',
      }),
    /REDIS_TLS_REJECT_UNAUTHORIZED/
  );
  assert.throws(
    () =>
      loadConfig({
        NODE_ENV: 'test',
        QR_SIGNING_SECRET: 'a'.repeat(40),
        RATE_LIMIT_STORE: 'redis',
      }),
    /REDIS_URL/
  );

  // Minimal in-process RESP2 mock TCP server
  const receivedCommands: string[][] = [];
  const counters = new Map<string, number>();

  function parseAllRespCommands(buf: Buffer): { cmds: string[][]; rest: Buffer } {
    const cmds: string[][] = [];
    let offset = 0;
    while (offset < buf.length) {
      if (buf[offset] !== 42) break; // '*'
      const firstLineEnd = buf.indexOf('\r\n', offset);
      if (firstLineEnd === -1) break;
      const count = Number(buf.subarray(offset + 1, firstLineEnd).toString('utf8'));
      let cursor = firstLineEnd + 2;
      const args: string[] = [];
      let complete = true;
      for (let i = 0; i < count; i++) {
        if (cursor >= buf.length || buf[cursor] !== 36) {
          complete = false;
          break;
        }
        const lenEnd = buf.indexOf('\r\n', cursor);
        if (lenEnd === -1) {
          complete = false;
          break;
        }
        const byteLen = Number(buf.subarray(cursor + 1, lenEnd).toString('utf8'));
        const argStart = lenEnd + 2;
        const argEnd = argStart + byteLen;
        if (buf.length < argEnd + 2) {
          complete = false;
          break;
        }
        args.push(buf.subarray(argStart, argEnd).toString('utf8'));
        cursor = argEnd + 2;
      }
      if (!complete) break;
      cmds.push(args);
      offset = cursor;
    }
    return { cmds, rest: buf.subarray(offset) };
  }

  const mockRedis = net.createServer((socket) => {
    let pending = Buffer.alloc(0);
    socket.on('data', (chunk) => {
      pending = Buffer.concat([pending, chunk]);
      const { cmds, rest } = parseAllRespCommands(pending);
      pending = rest;
      for (const cmd of cmds) {
        receivedCommands.push(cmd);
        const op = cmd[0]?.toUpperCase();
        if (op === 'AUTH' || op === 'SELECT') {
          socket.write('+OK\r\n');
        } else if (op === 'EVAL') {
          const key = cmd[3] ?? '';
          const win = Number(cmd[4] ?? 60000);
          const next = (counters.get(key) ?? 0) + 1;
          counters.set(key, next);
          socket.write(`*2\r\n:${next}\r\n:${win}\r\n`);
        } else {
          socket.write('-ERR unknown command\r\n');
        }
      }
    });
  });

  await new Promise<void>((resolve) => mockRedis.listen(0, '127.0.0.1', resolve));
  const port = (mockRedis.address() as { port: number }).port;
  const store = new RedisRateLimitStore({
    redisUrl: `redis://:secretpass@127.0.0.1:${port}/2`,
    keyPrefix: 'sal:test:',
    timeoutMs: 2000,
    nodeEnv: 'test',
  });

  try {
    const h1 = await store.increment('ip:1.2.3.4', 60_000, 1_000);
    const h2 = await store.increment('ip:1.2.3.4', 60_000, 1_000);
    assert.equal(h1.count, 1);
    assert.equal(h2.count, 2);
    assert.equal(h1.resetAt, 61_000);
    assert.deepEqual(receivedCommands[0], ['AUTH', 'secretpass']);
    assert.deepEqual(receivedCommands[1], ['SELECT', '2']);
    assert.equal(receivedCommands[2]?.[0], 'EVAL');
    assert.equal(receivedCommands[2]?.[3], 'sal:test:ip:1.2.3.4');
  } finally {
    await store.close();
    await new Promise<void>((resolve) => mockRedis.close(() => resolve()));
  }
});

test('POST /auth/admin-access-codes/verify restringe a rol ADMIN, no consume en preliminar y respeta max_uses en concurrencia', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('adm_conc', 'adm.conc@example.invalid', 'Admin Conc', 'ADMIN', 'ACTIVE', TRUE),
            ('stu_try', 'stu.try@example.invalid', 'Student Try', 'STUDENT', 'ACTIVE', TRUE)`
  );

  const adminCode = generateSecureAccessCode();
  const teacherCode = generateSecureAccessCode();
  const pendingAdminCode = generateSecureAccessCode();
  await db.query(
    `INSERT INTO admin_access_codes (id, code_hash, code_prefix, role, target_email, status, max_uses, uses_count, expires_at, created_by_uid)
     VALUES ('ac_conc', $1, $2, 'ADMIN', 'adm.conc@example.invalid', 'ACTIVE', 2, 0, NOW() + INTERVAL '7 days', 'adm_conc'),
            ('ac_tea', $3, $4, 'TEACHER', 'adm.conc@example.invalid', 'ACTIVE', 5, 0, NOW() + INTERVAL '7 days', 'adm_conc'),
            ('ac_pend', $5, $6, 'ADMIN', 'pending.adm@example.invalid', 'ACTIVE', 1, 0, NOW() + INTERVAL '7 days', 'adm_conc')`,
    [
      sha256Hex(adminCode),
      adminCode.slice(0, 8),
      sha256Hex(teacherCode),
      teacherCode.slice(0, 8),
      sha256Hex(pendingAdminCode),
      pendingAdminCode.slice(0, 8),
    ]
  );

  verifier.registerToken('tok_adm_conc', {
    uid: 'adm_conc',
    email: 'adm.conc@example.invalid',
    emailVerified: true,
    displayName: 'Admin Conc',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_stu_try', {
    uid: 'stu_try',
    email: 'stu.try@example.invalid',
    emailVerified: true,
    displayName: 'Student Try',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_pend_adm', {
    uid: 'pend_adm',
    email: 'pending.adm@example.invalid',
    emailVerified: true,
    displayName: 'Pending Admin',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });

  const srv = await startServer(db, verifier);
  try {
    // 1. Non-admin code cannot be verified on admin-access-codes/verify
    const nonAdminCodeRes = await srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_adm_conc', {
      code: teacherCode,
    });
    assert.equal(nonAdminCodeRes.status, 403);

    // 2. Non-admin authenticated user cannot verify admin access codes
    const stuRes = await srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_stu_try', {
      code: adminCode,
    });
    assert.equal(stuRes.status, 403);
    assert.equal((stuRes.body.error as { code: string }).code, 'ROLE_FORBIDDEN');

    // 3. Preliminary check for unactivated admin does NOT consume use before /first-access-setup
    const preCheck = await srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_pend_adm', {
      code: pendingAdminCode,
      preliminary: true,
    });
    assert.equal(preCheck.status, 200);
    assert.equal(preCheck.body.consumed, false);

    const beforeSetup = await db.query<{ uses_count: number; status: string }>(
      "SELECT uses_count, status FROM admin_access_codes WHERE id = 'ac_pend'"
    );
    assert.equal(Number(beforeSetup.rows[0]?.uses_count), 0);
    assert.equal(beforeSetup.rows[0]?.status, 'ACTIVE');

    const activatePend = await srv.req('POST', '/api/v1/auth/first-access-setup', 'tok_pend_adm', {
      code: pendingAdminCode,
      displayName: 'Pending Admin',
    });
    assert.equal(activatePend.status, 201);
    assert.equal(activatePend.body.role, 'ADMIN');

    const afterSetup = await db.query<{ uses_count: number; status: string }>(
      "SELECT uses_count, status FROM admin_access_codes WHERE id = 'ac_pend'"
    );
    assert.equal(Number(afterSetup.rows[0]?.uses_count), 1);
    assert.equal(afterSetup.rows[0]?.status, 'USED');

    // 4. Concurrency test: max_uses=2 under 5 simultaneous verifications allows at most 2
    const concurrent = await Promise.all(
      Array.from({ length: 5 }, () =>
        srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_adm_conc', { code: adminCode })
      )
    );
    const okCount = concurrent.filter((r) => r.status === 200).length;
    const deniedCount = concurrent.filter((r) => r.status === 403).length;
    assert.equal(okCount, 2);
    assert.equal(deniedCount, 3);

    const concRow = await db.query<{ uses_count: number; status: string }>(
      "SELECT uses_count, status FROM admin_access_codes WHERE id = 'ac_conc'"
    );
    assert.equal(Number(concRow.rows[0]?.uses_count), 2);
    assert.equal(concRow.rows[0]?.status, 'USED');
  } finally {
    await srv.close();
    await db.close();
  }
});

test('RedisRateLimitStore recupera la conexión tras timeout sin desincronización y maneja errores -ERR por comando', async () => {
  let evalMode: 'timeout_then_late' | 'error_reply' | 'drop_once' | 'normal' = 'timeout_then_late';
  let connectionCount = 0;
  let seq = 0;

  const mockRedis = net.createServer((socket) => {
    connectionCount += 1;
    let pending = Buffer.alloc(0);
    socket.on('data', (chunk) => {
      pending = Buffer.concat([pending, chunk]);
      while (pending.length > 0 && pending[0] === 42) {
        const firstEnd = pending.indexOf('\r\n');
        if (firstEnd === -1) break;
        const count = Number(pending.subarray(1, firstEnd).toString('utf8'));
        let cursor = firstEnd + 2;
        const args: string[] = [];
        let ok = true;
        for (let i = 0; i < count; i++) {
          if (cursor >= pending.length || pending[cursor] !== 36) {
            ok = false;
            break;
          }
          const lenEnd = pending.indexOf('\r\n', cursor);
          if (lenEnd === -1) {
            ok = false;
            break;
          }
          const byteLen = Number(pending.subarray(cursor + 1, lenEnd).toString('utf8'));
          const start = lenEnd + 2;
          const end = start + byteLen;
          if (pending.length < end + 2) {
            ok = false;
            break;
          }
          args.push(pending.subarray(start, end).toString('utf8'));
          cursor = end + 2;
        }
        if (!ok) break;
        pending = pending.subarray(cursor);

        const op = args[0]?.toUpperCase();
        if (op !== 'EVAL') {
          socket.write('+OK\r\n');
          continue;
        }

        if (evalMode === 'timeout_then_late') {
          evalMode = 'normal';
          // Deliberately delay longer than client timeout, then attempt stale response
          setTimeout(() => {
            if (!socket.destroyed) {
              socket.write('*2\r\n:999\r\n:60000\r\n');
            }
          }, 160);
        } else if (evalMode === 'error_reply') {
          evalMode = 'normal';
          socket.write('-ERR simulated script failure\r\n');
        } else if (evalMode === 'drop_once') {
          evalMode = 'normal';
          socket.destroy();
        } else {
          seq += 1;
          socket.write(`*2\r\n:${seq}\r\n:60000\r\n`);
        }
      }
    });
  });

  await new Promise<void>((resolve) => mockRedis.listen(0, '127.0.0.1', resolve));
  const port = (mockRedis.address() as { port: number }).port;
  const store = new RedisRateLimitStore({
    redisUrl: `redis://127.0.0.1:${port}/0`,
    timeoutMs: 70,
    nodeEnv: 'test',
  });

  try {
    // 1. Timeout closes uncertain connection; next call reconnects cleanly and does NOT receive 999
    await assert.rejects(() => store.increment('k_timeout', 60_000, 1000), /REDIS_COMMAND_TIMEOUT/);
    await new Promise((r) => setTimeout(r, 120));
    const afterTimeout = await store.increment('k_ok_1', 60_000, 1000);
    assert.equal(afterTimeout.count, 1);
    assert.equal(connectionCount, 2);

    // 2. -ERR rejects only failing command while preserving usable socket
    evalMode = 'error_reply';
    await assert.rejects(() => store.increment('k_err', 60_000, 1000), /REDIS_ERROR: ERR simulated script failure/);
    const afterErr = await store.increment('k_ok_2', 60_000, 1000);
    assert.equal(afterErr.count, 2);
    assert.equal(connectionCount, 2);

    // 3. Unexpected TCP disconnect triggers reconnect on next call
    evalMode = 'drop_once';
    await assert.rejects(() => store.increment('k_drop', 60_000, 1000));
    const afterDrop = await store.increment('k_ok_3', 60_000, 1000);
    assert.equal(afterDrop.count, 3);
    assert.equal(connectionCount, 3);
  } finally {
    await store.close();
    await new Promise<void>((resolve) => mockRedis.close(() => resolve()));
  }
});

test('TRUST_PROXY seguro, rate limiter por identidad verificada, cobertura estricta y transacciones atómicas', async () => {
  assert.throws(() => loadConfig({ NODE_ENV: 'test', TRUST_PROXY: 'true' }), /TRUST_PROXY=true/);
  assert.equal(loadConfig({ NODE_ENV: 'test', TRUST_PROXY: '1' }).trustProxy, 1);
  assert.equal(loadConfig({ NODE_ENV: 'test', TRUST_PROXY: 'loopback' }).trustProxy, 'loopback');

  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('sa_rl', 'sa.rl@example.invalid', 'SA RL', 'SUPER_ADMIN', 'ACTIVE', TRUE),
            ('tea_rl', 'tea.rl@example.invalid', 'Tea RL', 'TEACHER', 'ACTIVE', TRUE)`
  );
  verifier.registerToken('tok_sa_rl', {
    uid: 'sa_rl',
    email: 'sa.rl@example.invalid',
    emailVerified: true,
    displayName: 'SA RL',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerToken('tok_tea_rl', {
    uid: 'tea_rl',
    email: 'tea.rl@example.invalid',
    emailVerified: true,
    displayName: 'Tea RL',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  verifier.registerUser({
    uid: 'stu_target_role',
    email: 'target@example.invalid',
    emailVerified: true,
    disabled: false,
    displayName: 'Target',
  });
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('stu_target_role', 'target@example.invalid', 'Target', 'STUDENT', 'ACTIVE', TRUE)`
  );

  // Part A: Strict verified-UID limiter holds even when TRUST_PROXY=1 sees different client IPs
  const srvRl = await startServer(db, verifier, {
    RATE_LIMIT_MAX_REQUESTS: '100',
    AUTH_RATE_LIMIT_MAX_REQUESTS: '2',
    TRUST_PROXY: '1',
  });
  try {
    const r1 = await srvRl.req(
      'PATCH',
      '/api/v1/users/stu_target_role/role',
      'tok_sa_rl',
      { role: 'TEACHER', reason: 'Promoción' },
      { 'X-Forwarded-For': '198.51.100.1', 'X-User-Id': 'spoofed_other' }
    );
    const r2 = await srvRl.req(
      'PATCH',
      '/api/v1/users/stu_target_role/role',
      'tok_sa_rl',
      { role: 'STUDENT', reason: 'Ajuste' },
      { 'X-Forwarded-For': '198.51.100.2', 'X-User-Id': 'spoofed_other_2' }
    );
    const r3 = await srvRl.req(
      'PATCH',
      '/api/v1/users/stu_target_role/role',
      'tok_sa_rl',
      { role: 'TEACHER', reason: 'Tercer intento' },
      { 'X-Forwarded-For': '198.51.100.3', 'X-User-Id': 'spoofed_other_3' }
    );
    assert.equal(r1.status, 200);
    assert.equal(r2.status, 200);
    assert.equal(r3.status, 429);
  } finally {
    await srvRl.close();
  }

  // Part B: Atomic transactions & audits on invite revoke and manual student creation
  const srvTx = await startServer(db, verifier, {
    RATE_LIMIT_MAX_REQUESTS: '100',
    AUTH_RATE_LIMIT_MAX_REQUESTS: '20',
  });
  try {
    const invRes = await srvTx.req('POST', '/api/v1/auth/invites', 'tok_tea_rl', {
      email: 'rev.me@example.invalid',
      invitedName: 'Revocable',
      role: 'STUDENT',
    });
    assert.equal(invRes.status, 201);
    const invId = String(invRes.body.id);

    const revRes = await srvTx.req('POST', `/api/v1/auth/invites/${invId}/revoke`, 'tok_tea_rl');
    assert.equal(revRes.status, 200);
    assert.equal(revRes.body.revoked, true);

    const manStu = await srvTx.req('POST', '/api/v1/academy/students', 'tok_sa_rl', {
      uid: 'manual_stu_tx',
      fullName: 'Manual Student TX',
    });
    assert.equal(manStu.status, 201);

    const audits = await db.query<{ action: string }>(
      "SELECT action FROM audit_logs WHERE action IN ('USER_ROLE_GRANTED', 'INVITE_REVOKED', 'CREATE_MANUAL_STUDENT')"
    );
    const actionSet = new Set(audits.rows.map((r) => r.action));
    assert.ok(actionSet.has('USER_ROLE_GRANTED'));
    assert.ok(actionSet.has('INVITE_REVOKED'));
    assert.ok(actionSet.has('CREATE_MANUAL_STUDENT'));
  } finally {
    await srvTx.close();
    await db.close();
  }
});

test('Recuperación segura de acceso por SUPER_ADMIN: revocación, max_uses=1, expiración, preservación de rol/UID/status, anti-escalación y auditoría sin secreto', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();

  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('sa_rec', 'sa.rec@example.invalid', 'Super Admin Rec', 'SUPER_ADMIN', 'ACTIVE', TRUE),
            ('adm_rec', 'adm.rec@example.invalid', 'Admin Rec', 'ADMIN', 'ACTIVE', TRUE),
            ('tea_rec', 'tea.rec@example.invalid', 'Teacher Rec', 'TEACHER', 'ACTIVE', TRUE),
            ('stu_rec', 'stu.rec@example.invalid', 'Student Rec', 'STUDENT', 'ACTIVE', TRUE),
            ('par_rec', 'par.rec@example.invalid', 'Parent Rec', 'PARENT', 'ACTIVE', TRUE),
            ('gst_rec', 'gst.rec@example.invalid', 'Guest Rec', 'GUEST', 'ACTIVE', TRUE),
            ('other_stu', 'other.stu@example.invalid', 'Other Student', 'STUDENT', 'ACTIVE', TRUE)`
  );

  // Pre-seed two ACTIVE codes for tea_rec + one ACTIVE code for other_stu (must remain untouched!)
  const oldTeaCode1 = generateSecureAccessCode();
  const oldTeaCode2 = generateSecureAccessCode();
  const otherStuCode = generateSecureAccessCode();
  await db.query(
    `INSERT INTO admin_access_codes (id, code_hash, code_prefix, role, target_email, status, max_uses, uses_count, expires_at, created_by_uid)
     VALUES ('ac_old_t1', $1, $2, 'TEACHER', 'tea.rec@example.invalid', 'ACTIVE', 5, 0, NOW() + INTERVAL '7 days', 'sa_rec'),
            ('ac_old_t2', $3, $4, 'TEACHER', 'tea.rec@example.invalid', 'ACTIVE', 5, 0, NOW() + INTERVAL '7 days', 'sa_rec'),
            ('ac_other_stu', $5, $6, 'STUDENT', 'other.stu@example.invalid', 'ACTIVE', 1, 0, NOW() + INTERVAL '7 days', 'sa_rec')`,
    [
      sha256Hex(oldTeaCode1),
      oldTeaCode1.slice(0, 8),
      sha256Hex(oldTeaCode2),
      oldTeaCode2.slice(0, 8),
      sha256Hex(otherStuCode),
      otherStuCode.slice(0, 8),
    ]
  );

  const actors: Array<[string, string, string, string]> = [
    ['tok_sa_rec', 'sa_rec', 'sa.rec@example.invalid', 'Super Admin Rec'],
    ['tok_adm_rec', 'adm_rec', 'adm.rec@example.invalid', 'Admin Rec'],
    ['tok_tea_rec', 'tea_rec', 'tea.rec@example.invalid', 'Teacher Rec'],
    ['tok_stu_rec', 'stu_rec', 'stu.rec@example.invalid', 'Student Rec'],
    ['tok_par_rec', 'par_rec', 'par.rec@example.invalid', 'Parent Rec'],
    ['tok_gst_rec', 'gst_rec', 'gst.rec@example.invalid', 'Guest Rec'],
    ['tok_other_stu', 'other_stu', 'other.stu@example.invalid', 'Other Student'],
  ];
  for (const [tok, uid, email, displayName] of actors) {
    verifier.registerToken(tok, {
      uid,
      email,
      emailVerified: true,
      displayName,
      tokenIssuedAtSec: 1,
      expiresAtSec: 9999999999,
    });
  }

  const srv = await startServer(db, verifier, {
    RATE_LIMIT_MAX_REQUESTS: '200',
    AUTH_RATE_LIMIT_MAX_REQUESTS: '100',
  });
  const issuedCodes: string[] = [];

  try {
    // 1. Only SUPER_ADMIN can invoke POST /users/:uid/reset-access
    for (const callerTok of ['tok_adm_rec', 'tok_tea_rec', 'tok_stu_rec', 'tok_par_rec']) {
      const denied = await srv.req('POST', '/api/v1/users/stu_rec/reset-access', callerTok);
      assert.equal(denied.status, 403);
    }

    // GUEST cannot be reset
    const guestReset = await srv.req('POST', '/api/v1/users/gst_rec/reset-access', 'tok_sa_rec');
    assert.equal(guestReset.status, 400);
    assert.equal((guestReset.body.error as { code: string }).code, 'GUEST_RESET_NOT_APPLICABLE');

    // 2. SUPER_ADMIN resets TEACHER -> revokes all 2 previous ACTIVE codes, returns CSPRNG code once, max_uses=1, ~24h exp
    const beforeMs = Date.now();
    const resetTea = await srv.req('POST', '/api/v1/users/tea_rec/reset-access', 'tok_sa_rec');
    assert.equal(resetTea.status, 200);
    assert.equal(resetTea.body.userId, 'tea_rec');
    assert.equal(resetTea.body.email, 'tea.rec@example.invalid');
    assert.equal(resetTea.body.role, 'TEACHER');
    assert.equal(resetTea.body.status, 'ACTIVE');
    assert.equal(resetTea.body.maxUses, 1);
    assert.equal(resetTea.body.revokedPreviousCodesCount, 2);
    const teaNewCode = String(resetTea.body.temporaryAccessCode || '');
    assert.ok(teaNewCode.length >= 16);
    issuedCodes.push(teaNewCode);
    const expDeltaMs = new Date(String(resetTea.body.expiresAt)).getTime() - beforeMs;
    assert.ok(expDeltaMs > 23 * 3600_000 && expDeltaMs <= 24 * 3600_000 + 60_000);

    // Other users' codes and accounts were NOT touched
    const otherCodeRow = await db.query<{ status: string }>(
      "SELECT status FROM admin_access_codes WHERE id = 'ac_other_stu'"
    );
    assert.equal(otherCodeRow.rows[0]?.status, 'ACTIVE');
    const otherUserRow = await db.query<{ must_reset_access_code: boolean; role: string }>(
      "SELECT must_reset_access_code, role FROM users WHERE uid = 'other_stu'"
    );
    assert.equal(otherUserRow.rows[0]?.must_reset_access_code, false);
    assert.equal(otherUserRow.rows[0]?.role, 'STUDENT');

    // Previous codes for tea_rec are REVOKED and rejected
    const oldCodesRows = await db.query<{ id: string; status: string }>(
      "SELECT id, status FROM admin_access_codes WHERE id IN ('ac_old_t1', 'ac_old_t2')"
    );
    assert.ok(oldCodesRows.rows.every((r) => r.status === 'REVOKED'));
    const oldFail = await srv.req('POST', '/api/v1/auth/recovery-code/verify', 'tok_tea_rec', {
      code: oldTeaCode1,
    });
    assert.equal(oldFail.status, 403);
    assert.equal((oldFail.body.error as { code: string }).code, 'INVALID_ACCESS_CODE');

    // Session ensure reflects mustResetAccessCode=true until verified
    const ensureBefore = await srv.req('POST', '/api/v1/auth/session/ensure', 'tok_tea_rec');
    assert.equal(ensureBefore.status, 200);
    assert.equal(ensureBefore.body.mustResetAccessCode, true);
    assert.equal(ensureBefore.body.role, 'TEACHER');

    // 3. TEACHER verifies with /auth/recovery-code/verify concurrently -> strictly 1 success, others fail
    const concTea = await Promise.all(
      Array.from({ length: 4 }, () =>
        srv.req('POST', '/api/v1/auth/recovery-code/verify', 'tok_tea_rec', { code: teaNewCode })
      )
    );
    assert.equal(concTea.filter((r) => r.status === 200).length, 1);
    assert.equal(concTea.filter((r) => r.status === 403).length, 3);

    // Explicit reuse after single use fails
    const reuseTea = await srv.req('POST', '/api/v1/auth/recovery-code/verify', 'tok_tea_rec', {
      code: teaNewCode,
    });
    assert.equal(reuseTea.status, 403);

    // Teacher uid, email, role, status remain intact and mustResetAccessCode is now false
    const ensureAfterTea = await srv.req('POST', '/api/v1/auth/session/ensure', 'tok_tea_rec');
    assert.equal(ensureAfterTea.status, 200);
    assert.equal(ensureAfterTea.body.mustResetAccessCode, false);
    assert.equal(ensureAfterTea.body.role, 'TEACHER');
    assert.equal(ensureAfterTea.body.status, 'ACTIVE');

    // 4. STUDENT verifies via /auth/first-access-setup when reset
    const resetStu = await srv.req('POST', '/api/v1/users/stu_rec/reset-access', 'tok_sa_rec');
    assert.equal(resetStu.status, 200);
    const stuCode = String(resetStu.body.temporaryAccessCode);
    issuedCodes.push(stuCode);

    const stuVerify = await srv.req('POST', '/api/v1/auth/first-access-setup', 'tok_stu_rec', {
      code: stuCode,
    });
    assert.equal(stuVerify.status, 200);
    assert.equal(stuVerify.body.role, 'STUDENT');
    assert.equal(stuVerify.body.mustResetAccessCode, false);

    // Reuse via first-access-setup with clean must_reset_access_code -> cannot re-elevate; cannot claim ADMIN invite either
    const createTeaInvite = await srv.req('POST', '/api/v1/auth/invites', 'tok_sa_rec', {
      email: 'stu.rec@example.invalid',
      invitedName: 'Teacher Escalation Attempt',
      role: 'TEACHER',
    });
    assert.equal(createTeaInvite.status, 201);
    const escInviteCode = String(createTeaInvite.body.oneTimeAccessCode);
    const escClaim = await srv.req('POST', '/api/v1/auth/invites/claim', 'tok_stu_rec', {
      code: escInviteCode,
    });
    assert.equal(escClaim.status, 409);
    assert.equal((escClaim.body.error as { code: string }).code, 'USER_ALREADY_EXISTS');

    // 5. PARENT reset & expired code check
    const resetPar = await srv.req('POST', '/api/v1/users/par_rec/reset-access', 'tok_sa_rec');
    assert.equal(resetPar.status, 200);
    const parCode = String(resetPar.body.temporaryAccessCode);
    const parCodeId = String(resetPar.body.codeId);
    issuedCodes.push(parCode);

    await db.query("UPDATE admin_access_codes SET expires_at = NOW() - INTERVAL '5 minutes' WHERE id = $1", [
      parCodeId,
    ]);
    const parExpired = await srv.req('POST', '/api/v1/auth/recovery-code/verify', 'tok_par_rec', {
      code: parCode,
    });
    assert.equal(parExpired.status, 403);
    assert.equal((parExpired.body.error as { code: string }).code, 'INVALID_ACCESS_CODE');

    // Regenerate for parent & succeed
    const resetPar2 = await srv.req('POST', '/api/v1/users/par_rec/reset-access', 'tok_sa_rec');
    assert.equal(resetPar2.status, 200);
    const parCode2 = String(resetPar2.body.temporaryAccessCode);
    issuedCodes.push(parCode2);
    const parOk = await srv.req('POST', '/api/v1/auth/recovery-code/verify', 'tok_par_rec', {
      code: parCode2,
    });
    assert.equal(parOk.status, 200);
    assert.equal(parOk.body.role, 'PARENT');

    // 6. ADMIN reset -> verified via /auth/admin-access-codes/verify; non-admin cannot use ADMIN code
    const resetAdm = await srv.req('POST', '/api/v1/users/adm_rec/reset-access', 'tok_sa_rec');
    assert.equal(resetAdm.status, 200);
    const admCode = String(resetAdm.body.temporaryAccessCode);
    issuedCodes.push(admCode);

    // TEACHER attempting to verify ADMIN's code via either endpoint fails
    const teaUsingAdmCode = await srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_tea_rec', {
      code: admCode,
    });
    assert.equal(teaUsingAdmCode.status, 403);
    const teaUsingAdmRec = await srv.req('POST', '/api/v1/auth/recovery-code/verify', 'tok_tea_rec', {
      code: admCode,
    });
    assert.equal(teaUsingAdmRec.status, 403);

    const admOk = await srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_adm_rec', {
      code: admCode,
    });
    assert.equal(admOk.status, 200);
    assert.equal(admOk.body.consumed, true);

    const admReuse = await srv.req('POST', '/api/v1/auth/admin-access-codes/verify', 'tok_adm_rec', {
      code: admCode,
    });
    assert.equal(admReuse.status, 403);

    const admProfile = await srv.req('GET', '/api/v1/auth/profile', 'tok_adm_rec');
    assert.equal(admProfile.status, 200);
    assert.equal((admProfile.body.user as { must_reset_access_code: boolean }).must_reset_access_code, false);
    assert.equal((admProfile.body.user as { role: string }).role, 'ADMIN');

    // 7. Audit logs contain reset, verify, failed recovery, and ZERO plaintext codes
    const auditRows = await db.query<{
      actor_uid: string;
      action: string;
      entity_id: string;
      outcome: string;
      previous_summary: string;
      new_summary: string;
    }>('SELECT actor_uid, action, entity_id, outcome, previous_summary, new_summary FROM audit_logs');
    const actionOutcomes = new Set(auditRows.rows.map((r) => `${r.action}:${r.outcome}`));
    assert.ok(actionOutcomes.has('RESET_USER_ACCESS:SUCCESS'));
    assert.ok(actionOutcomes.has('VERIFY_RECOVERY_CODE:SUCCESS'));
    assert.ok(actionOutcomes.has('FAILED_RECOVERY_CODE:DENIED'));
    assert.ok(actionOutcomes.has('VERIFY_ADMIN_ACCESS_CODE:SUCCESS'));

    for (const row of auditRows.rows) {
      for (const secret of [...issuedCodes, oldTeaCode1, oldTeaCode2, otherStuCode]) {
        assert.ok(!row.new_summary.includes(secret), 'Plaintext recovery code leaked in new_summary');
        assert.ok(!row.previous_summary.includes(secret), 'Plaintext recovery code leaked in previous_summary');
      }
    }
  } finally {
    await srv.close();
    await db.close();
  }
});

test('Rechaza APP_CHECK_MODE / RATE_LIMIT_STORE inválidos, falla cerrado ante error de Redis y exige target_email en recuperación', async () => {
  assert.throws(
    () => loadConfig({ NODE_ENV: 'test', APP_CHECK_MODE: 'enforced' }),
    /Invalid APP_CHECK_MODE configuration/
  );
  assert.throws(
    () => loadConfig({ NODE_ENV: 'test', APP_CHECK_MODE: 'bogus' }),
    /Invalid APP_CHECK_MODE configuration/
  );
  assert.throws(
    () => loadConfig({ NODE_ENV: 'test', RATE_LIMIT_STORE: 'memcached' }),
    /Invalid RATE_LIMIT_STORE configuration/
  );
  assert.equal(loadConfig({ NODE_ENV: 'test' }).appCheckMode, 'off');
  assert.equal(loadConfig({ NODE_ENV: 'test' }).rateLimitStore, 'memory');

  // Failing RateLimitStore MUST fail closed (503 RATE_LIMIT_UNAVAILABLE), never bypass rate limiting
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  const verifier = new MockIdentityProvider();
  const appFailClosed = createApp({
    db,
    config: loadConfig({
      NODE_ENV: 'test',
      QR_SIGNING_SECRET: 'test-qr-secret-key-at-least-32-chars-long',
    }),
    tokenVerifier: verifier,
    rateLimitStore: {
      increment() {
        throw new Error('REDIS_DOWN_SIMULATED');
      },
    },
  });
  const failSrv = http.createServer(appFailClosed);
  await new Promise<void>((resolve) => failSrv.listen(0, '127.0.0.1', resolve));
  try {
    const port = (failSrv.address() as { port: number }).port;
    const res = await fetch(`http://127.0.0.1:${port}/api/v1/public/app-status`);
    assert.equal(res.status, 503);
    const body = (await res.json()) as { error?: { code?: string } };
    assert.equal(body.error?.code, 'RATE_LIMIT_UNAVAILABLE');
  } finally {
    await new Promise<void>((resolve) => failSrv.close(() => resolve()));
  }

  // Revoked token code maps to 401 TOKEN_REVOKED, and unbound recovery code (target_email='') is denied
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified, must_reset_access_code)
     VALUES ('stu_bind', 'stu.bind@example.invalid', 'Stu Bind', 'STUDENT', 'ACTIVE', TRUE, TRUE)`
  );
  const unboundCode = generateSecureAccessCode();
  await db.query(
    `INSERT INTO admin_access_codes (id, code_hash, code_prefix, role, target_email, status, max_uses, uses_count, expires_at, created_by_uid)
     VALUES ('ac_unbound', $1, $2, 'STUDENT', '', 'ACTIVE', 1, 0, NOW() + INTERVAL '7 days', 'stu_bind')`,
    [sha256Hex(unboundCode), unboundCode.slice(0, 8)]
  );
  verifier.registerToken('tok_stu_bind', {
    uid: 'stu_bind',
    email: 'stu.bind@example.invalid',
    emailVerified: true,
    displayName: 'Stu Bind',
    tokenIssuedAtSec: 1,
    expiresAtSec: 9999999999,
  });
  const revokingVerifier: TokenVerifier = {
    async verifyIdToken(idToken: string): Promise<VerifiedIdentity> {
      if (idToken === 'tok_revoked_code') {
        const err = new Error('Token failure') as Error & { code: string };
        err.code = 'auth/id-token-revoked';
        throw err;
      }
      return verifier.verifyIdToken(idToken);
    },
  };
  const srv = createApp({
    db,
    config: loadConfig({
      NODE_ENV: 'test',
      QR_SIGNING_SECRET: 'test-qr-secret-key-at-least-32-chars-long',
    }),
    tokenVerifier: revokingVerifier,
  });
  const httpSrv = http.createServer(srv);
  await new Promise<void>((resolve) => httpSrv.listen(0, '127.0.0.1', resolve));
  try {
    const port = (httpSrv.address() as { port: number }).port;
    const revRes = await fetch(`http://127.0.0.1:${port}/api/v1/auth/profile`, {
      headers: { Authorization: 'Bearer tok_revoked_code' },
    });
    const revBody = (await revRes.json()) as { error: { code: string } };
    assert.equal(revRes.status, 401);
    assert.equal(revBody.error.code, 'TOKEN_REVOKED');

    const recRes = await fetch(`http://127.0.0.1:${port}/api/v1/auth/recovery-code/verify`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: 'Bearer tok_stu_bind',
      },
      body: JSON.stringify({ code: unboundCode }),
    });
    const recBody = (await recRes.json()) as { error: { code: string } };
    assert.equal(recRes.status, 403);
    assert.equal(recBody.error.code, 'ACCESS_CODE_EMAIL_MISMATCH');

    // Empty user.email in DB must NOT bypass target_email comparison
    await db.query(
      `INSERT INTO users (uid, email, display_name, role, status, email_verified, must_reset_access_code)
       VALUES ('stu_empty_db_email', '', 'Empty Email', 'STUDENT', 'ACTIVE', TRUE, TRUE)`
    );
    const boundForEmptyUserCode = generateSecureAccessCode();
    await db.query(
      `INSERT INTO admin_access_codes (id, code_hash, code_prefix, role, target_email, status, max_uses, uses_count, expires_at, created_by_uid)
       VALUES ('ac_empty_db_email', $1, $2, 'STUDENT', 'empty.db@example.invalid', 'ACTIVE', 1, 0, NOW() + INTERVAL '7 days', 'stu_bind')`,
      [sha256Hex(boundForEmptyUserCode), boundForEmptyUserCode.slice(0, 8)]
    );
    verifier.registerToken('tok_empty_db_email', {
      uid: 'stu_empty_db_email',
      email: 'empty.db@example.invalid',
      emailVerified: true,
      displayName: 'Empty Email',
      tokenIssuedAtSec: 1,
      expiresAtSec: 9999999999,
    });
    const emptyDbRes = await fetch(`http://127.0.0.1:${port}/api/v1/auth/recovery-code/verify`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: 'Bearer tok_empty_db_email',
      },
      body: JSON.stringify({ code: boundForEmptyUserCode }),
    });
    const emptyDbBody = (await emptyDbRes.json()) as { error: { code: string } };
    assert.equal(emptyDbRes.status, 403);
    assert.equal(emptyDbBody.error.code, 'ACCESS_CODE_EMAIL_MISMATCH');

    // Whitespace + case-insensitive normalization succeeds when all three emails match
    const normCode = generateSecureAccessCode();
    await db.query(
      `INSERT INTO admin_access_codes (id, code_hash, code_prefix, role, target_email, status, max_uses, uses_count, expires_at, created_by_uid)
       VALUES ('ac_norm_email', $1, $2, 'STUDENT', '  Stu.Bind@Example.Invalid  ', 'ACTIVE', 1, 0, NOW() + INTERVAL '7 days', 'stu_bind')`,
      [sha256Hex(normCode), normCode.slice(0, 8)]
    );
    const normRes = await fetch(`http://127.0.0.1:${port}/api/v1/auth/recovery-code/verify`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: 'Bearer tok_stu_bind',
      },
      body: JSON.stringify({ code: normCode }),
    });
    assert.equal(normRes.status, 200);
  } finally {
    await new Promise<void>((resolve) => httpSrv.close(() => resolve()));
    await db.close();
  }
});



