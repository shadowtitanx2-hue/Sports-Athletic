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
