import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { deleteApp, getApps } from 'firebase-admin/app';
import { EXPECTED_FIREBASE_PROJECT_ID, loadConfig, parseFirebaseProjectId } from '../src/config.js';
import {
  FirebaseAdminConfigError,
  getOrInitFirebaseApp,
  parseFirebaseServiceAccountFromEnv,
  resetFirebaseAdminCacheForTests,
  resolveFirebaseAdminConfig,
} from '../src/auth/firebaseAdmin.js';
import { classifyAuthBackendUnavailable } from '../src/middleware/authMiddleware.js';

function createEphemeralRsaPrivateKeyPem(): string {
  const { privateKey } = crypto.generateKeyPairSync('rsa', {
    modulusLength: 2048,
    privateKeyEncoding: { type: 'pkcs8', format: 'pem' },
    publicKeyEncoding: { type: 'spki', format: 'pem' },
  });
  return privateKey;
}

function buildSampleServiceAccount(overrides: Record<string, unknown> = {}) {
  return {
    type: 'service_account',
    project_id: EXPECTED_FIREBASE_PROJECT_ID,
    client_email: `firebase-adminsdk-test@${EXPECTED_FIREBASE_PROJECT_ID}.iam.gserviceaccount.com`,
    private_key: '-----BEGIN PRIVATE KEY-----\\nTEST_BODY_LINE_ONLY\\n-----END PRIVATE KEY-----\\n',
    ...overrides,
  };
}

async function cleanupFirebaseApps(): Promise<void> {
  resetFirebaseAdminCacheForTests();
  await Promise.all(getApps().map((app) => deleteApp(app)));
}

test('missing credentials in production fails fast instead of falling back to applicationDefault()', () => {
  assert.throws(
    () =>
      resolveFirebaseAdminConfig({
        NODE_ENV: 'production',
        FIREBASE_PROJECT_ID: EXPECTED_FIREBASE_PROJECT_ID,
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_SERVICE_ACCOUNT_MISSING'
  );

  // Whitespace-only env vars must also be treated as missing
  assert.throws(
    () =>
      resolveFirebaseAdminConfig({
        NODE_ENV: 'production',
        FIREBASE_SERVICE_ACCOUNT_JSON: '   ',
        FIREBASE_SERVICE_ACCOUNT_BASE64: '\n\t  ',
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_SERVICE_ACCOUNT_MISSING'
  );

  // Non-production may still resolve to application_default for local ADC usage
  const devResolved = resolveFirebaseAdminConfig({ NODE_ENV: 'development' });
  assert.equal(devResolved.source, 'application_default');
  assert.equal(devResolved.projectId, EXPECTED_FIREBASE_PROJECT_ID);
  assert.equal(devResolved.serviceAccount, null);
});

test('invalid JSON, array, wrong type, and conflicting env vars throw safe specific errors', () => {
  const secretMarker = 'SUPER_SECRET_PRIVATE_KEY_MARKER_DO_NOT_LOG';
  assert.throws(
    () =>
      parseFirebaseServiceAccountFromEnv({
        FIREBASE_SERVICE_ACCOUNT_JSON: `{invalid ${secretMarker}`,
      }),
    (err: unknown) => {
      assert.ok(err instanceof FirebaseAdminConfigError);
      assert.equal(err.code, 'FIREBASE_SERVICE_ACCOUNT_INVALID_JSON');
      assert.ok(!err.message.includes(secretMarker), 'Error must never echo raw JSON content');
      return true;
    }
  );

  assert.throws(
    () =>
      parseFirebaseServiceAccountFromEnv({
        FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(['not', 'an', 'object']),
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_SERVICE_ACCOUNT_INVALID_JSON'
  );

  assert.throws(
    () =>
      parseFirebaseServiceAccountFromEnv({
        FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(
          buildSampleServiceAccount({ type: 'authorized_user' })
        ),
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_SERVICE_ACCOUNT_INVALID_TYPE'
  );

  const validJson = JSON.stringify(buildSampleServiceAccount());
  assert.throws(
    () =>
      parseFirebaseServiceAccountFromEnv({
        FIREBASE_SERVICE_ACCOUNT_JSON: validJson,
        FIREBASE_SERVICE_ACCOUNT_BASE64: Buffer.from(validJson, 'utf8').toString('base64'),
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_CREDENTIALS_CONFLICT'
  );
});

test('invalid Base64 is rejected distinctly while valid multi-line Base64 decodes cleanly', () => {
  const secretMarker = 'NOT_BASE64!!!SECRET';
  assert.throws(
    () =>
      parseFirebaseServiceAccountFromEnv({
        FIREBASE_SERVICE_ACCOUNT_BASE64: secretMarker,
      }),
    (err: unknown) => {
      assert.ok(err instanceof FirebaseAdminConfigError);
      assert.equal(err.code, 'FIREBASE_SERVICE_ACCOUNT_INVALID_BASE64');
      assert.ok(!err.message.includes(secretMarker));
      return true;
    }
  );

  // Bad padding length
  assert.throws(
    () =>
      parseFirebaseServiceAccountFromEnv({
        FIREBASE_SERVICE_ACCOUNT_BASE64: 'abc',
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_SERVICE_ACCOUNT_INVALID_BASE64'
  );

  // Non-UTF8 raw bytes encoded in valid Base64
  assert.throws(
    () =>
      parseFirebaseServiceAccountFromEnv({
        FIREBASE_SERVICE_ACCOUNT_BASE64: Buffer.from([0xff, 0xfe, 0xfd]).toString('base64'),
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_SERVICE_ACCOUNT_INVALID_BASE64'
  );

  // Valid MIME-wrapped Base64 with line breaks and spaces
  const payload = JSON.stringify(buildSampleServiceAccount());
  const rawB64 = Buffer.from(payload, 'utf8').toString('base64');
  const wrappedB64 = rawB64.match(/.{1,32}/g)!.join('\n  ');
  const parsed = parseFirebaseServiceAccountFromEnv({
    FIREBASE_SERVICE_ACCOUNT_BASE64: wrappedB64,
    FIREBASE_PROJECT_ID: EXPECTED_FIREBASE_PROJECT_ID,
  });
  assert.ok(parsed);
  assert.equal(parsed.projectId, EXPECTED_FIREBASE_PROJECT_ID);
});

test('missing required fields, invalid email, and malformed private_key throw safe diagnostics', () => {
  assert.throws(
    () =>
      parseFirebaseServiceAccountFromEnv({
        FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify({ project_id: EXPECTED_FIREBASE_PROJECT_ID }),
      }),
    (err: unknown) => {
      assert.ok(err instanceof FirebaseAdminConfigError);
      assert.equal(err.code, 'FIREBASE_SERVICE_ACCOUNT_MISSING_FIELDS');
      assert.match(err.message, /client_email/);
      assert.match(err.message, /private_key/);
      return true;
    }
  );

  assert.throws(
    () =>
      parseFirebaseServiceAccountFromEnv({
        FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(
          buildSampleServiceAccount({ client_email: 'not-an-email' })
        ),
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_SERVICE_ACCOUNT_INVALID_CLIENT_EMAIL'
  );

  const keyMarker = 'SENSITIVE_TRUNCATED_KEY_MATERIAL';
  assert.throws(
    () =>
      parseFirebaseServiceAccountFromEnv({
        FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(
          buildSampleServiceAccount({ private_key: keyMarker })
        ),
      }),
    (err: unknown) => {
      assert.ok(err instanceof FirebaseAdminConfigError);
      assert.equal(err.code, 'FIREBASE_SERVICE_ACCOUNT_INVALID_PRIVATE_KEY');
      assert.ok(!err.message.includes(keyMarker), 'Error must never leak private_key material');
      return true;
    }
  );

  // Mismatched BEGIN/END headers
  assert.throws(
    () =>
      parseFirebaseServiceAccountFromEnv({
        FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(
          buildSampleServiceAccount({
            private_key: '-----BEGIN PRIVATE KEY-----\\nABC\\n-----END RSA PRIVATE KEY-----',
          })
        ),
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_SERVICE_ACCOUNT_INVALID_PRIVATE_KEY'
  );
});

test('private_key newline normalization handles escaped \\n, double-escaped \\\\n, and CRLF', () => {
  const escaped = '-----BEGIN PRIVATE KEY-----\\nLINE_A\\nLINE_B\\n-----END PRIVATE KEY-----\\n';
  const doubleEscaped = '-----BEGIN PRIVATE KEY-----\\\\nLINE_A\\\\nLINE_B\\\\n-----END PRIVATE KEY-----\\\\n';
  const crlf = '-----BEGIN PRIVATE KEY-----\r\nLINE_A\r\nLINE_B\r\n-----END PRIVATE KEY-----\r\n';
  const escapedCrlf = '-----BEGIN PRIVATE KEY-----\\r\\nLINE_A\\r\\nLINE_B\\r\\n-----END PRIVATE KEY-----\\r\\n';
  const expected = '-----BEGIN PRIVATE KEY-----\nLINE_A\nLINE_B\n-----END PRIVATE KEY-----';

  for (const variant of [escaped, doubleEscaped, crlf, escapedCrlf]) {
    const parsed = parseFirebaseServiceAccountFromEnv({
      FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(
        buildSampleServiceAccount({ private_key: variant })
      ),
    });
    assert.ok(parsed);
    assert.equal(parsed.privateKey, expected);
  }
});

test('incompatible Firebase project ID is rejected in service account and production config', () => {
  assert.throws(
    () =>
      resolveFirebaseAdminConfig({
        NODE_ENV: 'production',
        FIREBASE_PROJECT_ID: EXPECTED_FIREBASE_PROJECT_ID,
        FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(
          buildSampleServiceAccount({ project_id: 'other-firebase-project' })
        ),
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_PROJECT_ID_MISMATCH'
  );

  assert.throws(
    () =>
      resolveFirebaseAdminConfig({
        NODE_ENV: 'production',
        FIREBASE_PROJECT_ID: 'wrong-project-id',
        FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(
          buildSampleServiceAccount({ project_id: 'wrong-project-id' })
        ),
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_PROJECT_ID_MISMATCH'
  );

  assert.throws(
    () =>
      loadConfig({
        NODE_ENV: 'production',
        FIREBASE_PROJECT_ID: 'wrong-project-id',
        QR_SIGNING_SECRET: 'a'.repeat(40),
        RATE_LIMIT_ALLOW_MEMORY_IN_PROD: 'true',
      }),
    /FIREBASE_PROJECT_ID_MISMATCH/
  );

  assert.equal(parseFirebaseProjectId(undefined, 'production'), EXPECTED_FIREBASE_PROJECT_ID);
  assert.throws(() => parseFirebaseProjectId('INVALID SPACE ID', 'development'), /FIREBASE_PROJECT_ID_INVALID/);
});

test('GOOGLE_APPLICATION_CREDENTIALS validates file existence and project compatibility', async () => {
  assert.throws(
    () =>
      resolveFirebaseAdminConfig({
        NODE_ENV: 'production',
        GOOGLE_APPLICATION_CREDENTIALS: path.join(os.tmpdir(), 'does-not-exist-sal-cred.json'),
      }),
    (err: unknown) =>
      err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_CREDENTIALS_FILE_NOT_FOUND'
  );

  const tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'sal-fb-cred-'));
  const credFile = path.join(tmpDir, 'service-account.json');
  try {
    await fs.writeFile(credFile, JSON.stringify(buildSampleServiceAccount()), 'utf8');
    const resolved = resolveFirebaseAdminConfig({
      NODE_ENV: 'production',
      GOOGLE_APPLICATION_CREDENTIALS: credFile,
    });
    assert.equal(resolved.source, 'google_application_credentials_file');
    assert.equal(resolved.projectId, EXPECTED_FIREBASE_PROJECT_ID);

    await fs.writeFile(
      credFile,
      JSON.stringify(buildSampleServiceAccount({ project_id: 'wrong-file-project' })),
      'utf8'
    );
    assert.throws(
      () =>
        resolveFirebaseAdminConfig({
          NODE_ENV: 'production',
          GOOGLE_APPLICATION_CREDENTIALS: credFile,
        }),
      (err: unknown) =>
        err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_PROJECT_ID_MISMATCH'
    );
  } finally {
    await fs.rm(tmpDir, { recursive: true, force: true });
  }
});

test('valid ephemeral credentials initialize Firebase Admin once and reuse singleton instance', async () => {
  await cleanupFirebaseApps();
  try {
    const ephemeralPrivateKey = createEphemeralRsaPrivateKeyPem();
    const env: NodeJS.ProcessEnv = {
      NODE_ENV: 'production',
      FIREBASE_PROJECT_ID: EXPECTED_FIREBASE_PROJECT_ID,
      FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(
        buildSampleServiceAccount({ private_key: ephemeralPrivateKey })
      ),
    };

    const app1 = getOrInitFirebaseApp(env);
    const app2 = getOrInitFirebaseApp(env);
    assert.equal(app1, app2, 'Must reuse existing Firebase Admin App instance');
    assert.equal(getApps().length, 1, 'Must never initialize duplicate Firebase Admin apps');
    assert.equal(app1.options.projectId, EXPECTED_FIREBASE_PROJECT_ID);

    // Requesting a mismatched project ID against the existing singleton must fail clearly
    assert.throws(
      () => getOrInitFirebaseApp(env, { expectedProjectId: 'another-project-id' }),
      (err: unknown) =>
        err instanceof FirebaseAdminConfigError && err.code === 'FIREBASE_PROJECT_ID_MISMATCH'
    );
  } finally {
    await cleanupFirebaseApps();
  }

  // Corrupt PEM body passing envelope regex must still be rejected cleanly by cert() without leaking bytes
  try {
    const corruptMarker = 'CORRUPT_NOT_DER_BYTES_SECRET_MARKER';
    assert.throws(
      () =>
        getOrInitFirebaseApp({
          NODE_ENV: 'production',
          FIREBASE_PROJECT_ID: EXPECTED_FIREBASE_PROJECT_ID,
          FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(
            buildSampleServiceAccount({
              private_key: `-----BEGIN PRIVATE KEY-----\\n${corruptMarker}\\n-----END PRIVATE KEY-----\\n`,
            })
          ),
        }),
      (err: unknown) => {
        assert.ok(err instanceof FirebaseAdminConfigError);
        assert.equal(err.code, 'FIREBASE_SERVICE_ACCOUNT_INVALID_PRIVATE_KEY');
        assert.ok(!err.message.includes(corruptMarker));
        return true;
      }
    );
    assert.equal(getApps().length, 0);
  } finally {
    await cleanupFirebaseApps();
  }
});

test('classifyAuthBackendUnavailable separates config, credential, and network diagnostics safely', () => {
  const cfgErr = new FirebaseAdminConfigError(
    'FIREBASE_SERVICE_ACCOUNT_MISSING',
    'Faltan credenciales de Firebase Admin en producción.'
  );
  assert.deepEqual(classifyAuthBackendUnavailable(cfgErr), {
    category: 'config',
    code: 'FIREBASE_SERVICE_ACCOUNT_MISSING',
    hint: 'verify_firebase_admin_env_vars',
  });

  const credErr = Object.assign(new Error('Could not load the default credentials.'), {
    code: 'app/invalid-credential',
  });
  assert.deepEqual(classifyAuthBackendUnavailable(credErr), {
    category: 'credential',
    code: 'app/invalid-credential',
    hint: 'missing_or_invalid_firebase_service_account_credentials',
  });

  assert.deepEqual(classifyAuthBackendUnavailable(new Error('ETIMEDOUT ENOTFOUND')), {
    category: 'network',
    code: 'network_unavailable',
    hint: 'check_outbound_connectivity_to_google_apis',
  });

  assert.equal(classifyAuthBackendUnavailable(new Error('Invalid token signature')), null);
});
