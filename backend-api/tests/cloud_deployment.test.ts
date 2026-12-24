import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import http from 'node:http';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseFirebaseServiceAccountFromEnv, type TokenVerifier } from '../src/auth/firebaseAdmin.js';
import { createDbClient } from '../src/db/pool.js';
import { runMigrations } from '../src/db/migrate.js';
import { loadConfig } from '../src/config.js';
import { createApp } from '../src/app.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

test('parseFirebaseServiceAccountFromEnv handles unset, raw JSON with escaped newlines, and base64', () => {
  assert.equal(parseFirebaseServiceAccountFromEnv({}), null);

  const sample = {
    project_id: 'test-project-id',
    client_email: 'firebase-adminsdk@test-project-id.iam.gserviceaccount.com',
    private_key: '-----BEGIN PRIVATE KEY-----\\nFAKE_KEY_LINE\\n-----END PRIVATE KEY-----\\n',
  };

  const fromJson = parseFirebaseServiceAccountFromEnv({
    FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(sample),
  });
  assert.ok(fromJson);
  assert.equal(fromJson.projectId, sample.project_id);
  assert.equal(fromJson.clientEmail, sample.client_email);
  assert.ok(fromJson.privateKey?.includes('\nFAKE_KEY_LINE\n'));

  const encoded = Buffer.from(JSON.stringify(sample), 'utf8').toString('base64');
  const fromBase64 = parseFirebaseServiceAccountFromEnv({
    FIREBASE_SERVICE_ACCOUNT_BASE64: encoded,
  });
  assert.ok(fromBase64);
  assert.equal(fromBase64.projectId, sample.project_id);

  assert.throws(
    () => parseFirebaseServiceAccountFromEnv({ FIREBASE_SERVICE_ACCOUNT_JSON: '{not-json' }),
    /FIREBASE_SERVICE_ACCOUNT_INVALID_JSON/
  );
  assert.throws(
    () => parseFirebaseServiceAccountFromEnv({ FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify({ project_id: 'only-id' }) }),
    /FIREBASE_SERVICE_ACCOUNT_MISSING_FIELDS/
  );
});

test('auth middleware returns 503 AUTH_SERVICE_UNAVAILABLE on server credential/network errors and 401 on invalid tokens', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);

  let mode: 'credential' | 'network' | 'invalid' = 'credential';
  const verifier: TokenVerifier = {
    async verifyIdToken() {
      if (mode === 'credential') {
        const err = new Error('Could not load the default credentials.') as Error & { code?: string };
        err.code = 'app/invalid-credential';
        throw err;
      }
      if (mode === 'network') {
        throw new Error('fetch failed');
      }
      throw new Error('Invalid token signature');
    },
  };

  const config = loadConfig({
    NODE_ENV: 'test',
    ALLOWED_ORIGINS: 'https://allowed.example.invalid',
    QR_SIGNING_SECRET: 'test-qr-secret-key-at-least-32-chars-long',
    APP_CHECK_MODE: 'off',
  });
  const app = createApp({ db, config, tokenVerifier: verifier });
  const server = http.createServer(app);
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address() as { port: number };
  const baseUrl = `http://127.0.0.1:${addr.port}`;

  try {
    mode = 'credential';
    const r1 = await fetch(`${baseUrl}/api/v1/auth/session/ensure`, {
      method: 'POST',
      headers: { Authorization: 'Bearer fake-token' },
    });
    const b1 = (await r1.json()) as { error?: { code?: string } };
    assert.equal(r1.status, 503);
    assert.equal(b1.error?.code, 'AUTH_SERVICE_UNAVAILABLE');

    mode = 'network';
    const r2 = await fetch(`${baseUrl}/api/v1/auth/session/ensure`, {
      method: 'POST',
      headers: { Authorization: 'Bearer fake-token' },
    });
    const b2 = (await r2.json()) as { error?: { code?: string } };
    assert.equal(r2.status, 503);
    assert.equal(b2.error?.code, 'AUTH_SERVICE_UNAVAILABLE');

    mode = 'invalid';
    const r3 = await fetch(`${baseUrl}/api/v1/auth/session/ensure`, {
      method: 'POST',
      headers: { Authorization: 'Bearer bad-token' },
    });
    const b3 = (await r3.json()) as { error?: { code?: string } };
    assert.equal(r3.status, 401);
    assert.equal(b3.error?.code, 'TOKEN_INVALID');

    const health = await fetch(`${baseUrl}/api/v1/health`);
    assert.equal(health.status, 200);
    const hb = (await health.json()) as { status?: string; apiVersion?: string };
    assert.equal(hb.status, 'ok');
    assert.equal(hb.apiVersion, 'v1');
  } finally {
    await new Promise<void>((resolve) => server.close(() => resolve()));
    await db.close();
  }
});

test('render.yaml free blueprint stays strictly free, persistent-safe, and keeps disabled flags off', async () => {
  const renderYamlPath = path.resolve(__dirname, '..', '..', 'render.yaml');
  const content = await fs.readFile(renderYamlPath, 'utf8');
  assert.ok(content.includes('plan: free'));
  assert.ok(content.includes('healthCheckPath: /api/v1/health'));
  assert.ok(content.includes('dockerfilePath: ./backend-api/Dockerfile'));
  assert.ok(!content.includes('\ndatabases:'), 'Must not provision expiring Render free PostgreSQL');
  assert.ok(content.includes('value: "false"') && content.includes('IZIPAY_LIVE_ENABLED'));
  assert.ok(content.includes('SUPER_ADMIN_RECOVERY_ENABLED'));
  assert.ok(content.includes('APP_CHECK_MODE'));
});

test('buildPgSslConfig supports Neon sslmode=require/verify-full and strictly blocks insecure TLS in production', async () => {
  const { buildPgSslConfig } = await import('../src/db/pool.js');
  const neonUrl = 'postgres://user:pass@ep-cool-pooler.us-east-1.aws.neon.tech/neondb?sslmode=require';
  assert.deepEqual(buildPgSslConfig({ ssl: false, databaseUrl: neonUrl, nodeEnv: 'production' }), {
    rejectUnauthorized: true,
  });
  assert.deepEqual(
    buildPgSslConfig({
      ssl: true,
      databaseUrl: neonUrl.replace('sslmode=require', 'sslmode=verify-full'),
      nodeEnv: 'production',
    }),
    { rejectUnauthorized: true }
  );
  assert.throws(
    () =>
      buildPgSslConfig({
        ssl: false,
        databaseUrl: neonUrl,
        rejectUnauthorized: false,
        nodeEnv: 'production',
      }),
    /cannot be false in production/
  );
  assert.throws(
    () =>
      buildPgSslConfig({
        ssl: false,
        databaseUrl: neonUrl.replace('sslmode=require', 'sslmode=no-verify'),
        nodeEnv: 'production',
      }),
    /sslmode=no-verify/
  );
  assert.equal(
    buildPgSslConfig({
      ssl: false,
      databaseUrl: 'postgres://local:pass@127.0.0.1:5432/sports_athletic',
      nodeEnv: 'development',
    }),
    undefined
  );
});

test('buildPgPoolConfig prevents pg from overwriting rejectUnauthorized or CA when DATABASE_URL includes sslmode params', async () => {
  const pgMod = await import('pg');
  const pg = pgMod.default;
  const { buildPgPoolConfig } = await import('../src/db/pool.js');
  const fakeCa = '-----BEGIN CERTIFICATE-----\nMIIFAKECERTDATA==\n-----END CERTIFICATE-----\n';

  // Case 1: Neon sslmode=require + channel_binding=require with custom CA
  const neonUrl =
    'postgres://user:pass@ep-cool-pooler.us-east-1.aws.neon.tech/neondb?sslmode=require&channel_binding=require';
  const poolConfig1 = buildPgPoolConfig(neonUrl, {
    ssl: true,
    rejectUnauthorized: true,
    ca: fakeCa,
    nodeEnv: 'production',
  });
  const parsedUrl1 = new URL(poolConfig1.connectionString!);
  assert.equal(parsedUrl1.searchParams.has('sslmode'), false);
  assert.equal(parsedUrl1.searchParams.get('channel_binding'), 'require');
  const client1 = new pg.Client(poolConfig1);
  assert.deepEqual(client1.connectionParameters.ssl, {
    rejectUnauthorized: true,
    ca: fakeCa,
  });

  // Case 2: uselibpqcompat=true&sslmode=require must NOT downgrade rejectUnauthorized to false
  const compatUrl =
    'postgres://user:pass@ep-cool-pooler.us-east-1.aws.neon.tech/neondb?uselibpqcompat=true&sslmode=require';
  const poolConfig2 = buildPgPoolConfig(compatUrl, {
    ssl: false,
    rejectUnauthorized: true,
    ca: fakeCa,
    nodeEnv: 'production',
  });
  const client2 = new pg.Client(poolConfig2);
  assert.deepEqual(client2.connectionParameters.ssl, {
    rejectUnauthorized: true,
    ca: fakeCa,
  });

  // Case 3: sslmode=verify-full + sslrootcert in URL must not wipe custom CA or rejectUnauthorized
  const rootCertUrl =
    'postgres://user:pass@ep-cool-pooler.us-east-1.aws.neon.tech/neondb?sslmode=verify-full&sslrootcert=/nonexistent/ca.pem';
  const poolConfig3 = buildPgPoolConfig(rootCertUrl, {
    ssl: true,
    rejectUnauthorized: true,
    ca: fakeCa,
    nodeEnv: 'production',
  });
  const client3 = new pg.Client(poolConfig3);
  assert.deepEqual(client3.connectionParameters.ssl, {
    rejectUnauthorized: true,
    ca: fakeCa,
  });

  // Case 4: ssl=no-verify query param must be blocked in production
  assert.throws(
    () =>
      buildPgPoolConfig(
        'postgres://user:pass@ep-cool-pooler.us-east-1.aws.neon.tech/neondb?ssl=no-verify',
        { ssl: false, nodeEnv: 'production' }
      ),
    /cannot be false in production/
  );
});

test('runMigrationCli verifyOnly does not execute migrations or create tables when schema is missing', async () => {
  const { executeMigrationRun, findMissingTables, REQUIRED_PARITY_TABLES } = await import(
    '../src/migrators/runMigrationCli.js'
  );
  const db = createDbClient({ driver: 'pglite' });
  const emptyBundle = { collections: {} };

  try {
    await assert.rejects(
      () => executeMigrationRun(db, emptyBundle, true),
      /VERIFY_ONLY_MISSING_TABLES:.*users/
    );

    // Ensure no tables (including schema_migrations) were created
    const { rows } = await db.query<{ table_name: string }>(
      `SELECT table_name
       FROM information_schema.tables
       WHERE table_schema = current_schema() AND table_type = 'BASE TABLE'`
    );
    assert.equal(rows.length, 0, 'verifyOnly must not create any tables');

    // Now migrate in test setup and confirm verifyOnly works read-only
    await runMigrations(db);
    assert.deepEqual(await findMissingTables(db, REQUIRED_PARITY_TABLES), []);
    const verifyResult = await executeMigrationRun(db, emptyBundle, true);
    assert.equal(verifyResult.mode, 'verify-only');
    assert.equal(verifyResult.report, undefined);
    assert.equal(verifyResult.parity.ok, true);
  } finally {
    await db.close();
  }
});

test('connectivity flow: root /health, /api/v1/health, and /api/v1/auth/profile respond on bound interface while closed port triggers ECONNREFUSED', async () => {
  const db = createDbClient({ driver: 'pglite' });
  await runMigrations(db);
  await db.query(
    `INSERT INTO users (uid, email, display_name, role, status, email_verified)
     VALUES ('uid_conn_1', 'atleta@example.com', 'Atleta Test', 'STUDENT', 'ACTIVE', TRUE)`
  );

  const verifier: TokenVerifier = {
    async verifyIdToken() {
      return {
        uid: 'uid_conn_1',
        email: 'atleta@example.com',
        displayName: 'Atleta Test',
        emailVerified: true,
        roleClaim: 'STUDENT',
      };
    },
  };

  const config = loadConfig({
    NODE_ENV: 'test',
    HOST: '127.0.0.1',
    ALLOWED_ORIGINS: 'https://allowed.example.invalid',
    QR_SIGNING_SECRET: 'test-qr-secret-key-at-least-32-chars-long',
    APP_CHECK_MODE: 'off',
  });
  const app = createApp({ db, config, tokenVerifier: verifier });
  const server = http.createServer(app);
  await new Promise<void>((resolve) => server.listen(0, config.host, resolve));
  const addr = server.address() as { port: number };
  const baseUrl = `http://127.0.0.1:${addr.port}`;

  try {
    const rootHealth = await fetch(`${baseUrl}/health`, {
      headers: { Connection: 'close' },
    });
    assert.equal(rootHealth.status, 200);
    assert.equal(((await rootHealth.json()) as { status?: string }).status, 'ok');

    const v1Health = await fetch(`${baseUrl}/api/v1/health`, {
      headers: { Connection: 'close' },
    });
    assert.equal(v1Health.status, 200);
    assert.equal(((await v1Health.json()) as { apiVersion?: string }).apiVersion, 'v1');

    const profileRes = await fetch(`${baseUrl}/api/v1/auth/profile`, {
      headers: {
        Authorization: 'Bearer valid-debug-token',
        Connection: 'close',
      },
    });
    assert.equal(profileRes.status, 200);
    const profileBody = (await profileRes.json()) as { user?: { uid?: string; role?: string } };
    assert.equal(profileBody.user?.uid, 'uid_conn_1');
    assert.equal(profileBody.user?.role, 'STUDENT');
  } finally {
    server.closeAllConnections();
    await new Promise<void>((resolve) => server.close(() => resolve()));
    await db.close();
  }

  await new Promise((resolve) => setTimeout(resolve, 20));

  // After server stops, attempting to reach that closed host:port must reject with ECONNREFUSED
  await assert.rejects(
    () => fetch(`${baseUrl}/api/v1/auth/profile`),
    (err: unknown) => {
      const e = err as {
        code?: string;
        cause?: { code?: string; errors?: Array<{ code?: string }> };
      };
      return (
        e?.code === 'ECONNREFUSED' ||
        e?.cause?.code === 'ECONNREFUSED' ||
        Boolean(e?.cause?.errors?.some((inner) => inner.code === 'ECONNREFUSED'))
      );
    }
  );
});
