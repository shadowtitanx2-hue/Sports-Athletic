import crypto from 'node:crypto';

export type UserRole =
  | 'SUPER_ADMIN'
  | 'ADMIN'
  | 'TEACHER'
  | 'STUDENT'
  | 'PARENT'
  | 'GUEST';

export type UserStatus = 'ACTIVE' | 'SUSPENDED' | 'PENDING' | 'DISABLED';

export type AppCheckMode = 'off' | 'monitor' | 'enforce';
export type RateLimitStoreKind = 'memory' | 'redis';

export interface EnvConfig {
  nodeEnv: string;
  host: string;
  port: number;
  databaseUrl: string;
  pgSsl: boolean;
  pgSslRejectUnauthorized: boolean;
  pgSslCa: string;
  pgTestDriver: 'pg' | 'pglite';
  firebaseProjectId: string;
  appCheckMode: AppCheckMode;
  allowedOrigins: string[];
  qrSigningSecret: string;
  izipayLiveEnabled: boolean;
  rateLimitWindowMs: number;
  rateLimitMaxRequests: number;
  authRateLimitMaxRequests: number;
  rateLimitStore: RateLimitStoreKind;
  rateLimitAllowMemoryInProd: boolean;
  redisUrl: string;
  redisKeyPrefix: string;
  redisTimeoutMs: number;
  redisTlsRejectUnauthorized: boolean;
  trustProxy: boolean | number | string | string[];
  superAdminRecoveryEnabled: boolean;
}

function parseTrustProxy(raw: string | undefined): boolean | number | string | string[] {
  const val = (raw || '').trim();
  if (!val) return false;
  const lower = val.toLowerCase();
  if (lower === 'false' || lower === '0') return false;
  if (lower === 'true') {
    throw new Error(
      'TRUST_PROXY=true is insecure because it trusts arbitrary forwarding headers; use false, 1..10, or explicit proxy subnets (e.g. loopback)'
    );
  }
  const num = Number(val);
  if (Number.isInteger(num) && num > 0 && num <= 10) return num;
  if (lower === 'loopback' || lower === 'linklocal' || lower === 'uniquelocal') {
    return lower;
  }
  const entries = val
    .split(',')
    .map((s) => s.trim())
    .filter((s) => s.length > 0 && s.toLowerCase() !== 'true');
  if (entries.length > 0 && entries.every((s) => /^[0-9a-fA-F.:/]+$/.test(s))) {
    return entries.length === 1 ? entries[0]! : entries;
  }
  throw new Error(`Invalid TRUST_PROXY configuration: ${val}`);
}

function parseAppCheckMode(raw: string | undefined): AppCheckMode {
  const trimmed = (raw || '').trim();
  if (!trimmed) return 'off';
  const val = trimmed.toLowerCase();
  if (val === 'enforce' || val === 'monitor' || val === 'off') return val;
  throw new Error(
    `Invalid APP_CHECK_MODE configuration: "${trimmed}". Allowed values: off, monitor, enforce.`
  );
}

function parseRateLimitStore(raw: string | undefined): RateLimitStoreKind {
  const trimmed = (raw || '').trim();
  if (!trimmed) return 'memory';
  const val = trimmed.toLowerCase();
  if (val === 'redis' || val === 'memory') return val;
  throw new Error(
    `Invalid RATE_LIMIT_STORE configuration: "${trimmed}". Allowed values: memory, redis.`
  );
}

function parseBooleanFlag(raw: string | undefined, varName: string, defaultValue = false): boolean {
  const trimmed = (raw || '').trim();
  if (!trimmed) return defaultValue;
  const val = trimmed.toLowerCase();
  if (val === 'true') return true;
  if (val === 'false') return false;
  throw new Error(`Invalid ${varName} configuration: "${trimmed}". Allowed values: true, false.`);
}

function parseBindHost(raw: string | undefined): string {
  const host = (raw || '').trim() || '0.0.0.0';
  if (!/^[A-Za-z0-9.:-]+$/.test(host)) {
    throw new Error(`Invalid HOST configuration: "${host}".`);
  }
  return host;
}

export const EXPECTED_FIREBASE_PROJECT_ID = 'gen-lang-client-0793346512';

const FIREBASE_PROJECT_ID_REGEX = /^[a-z][a-z0-9-]{4,62}[a-z0-9]$/;

export function parseFirebaseProjectId(
  raw: string | undefined,
  nodeEnv: string,
  expectedProjectId: string = EXPECTED_FIREBASE_PROJECT_ID
): string {
  const projectId = (raw || '').trim() || expectedProjectId;
  if (!FIREBASE_PROJECT_ID_REGEX.test(projectId)) {
    throw new Error(
      `FIREBASE_PROJECT_ID_INVALID: El valor de FIREBASE_PROJECT_ID ("${projectId}") no tiene un formato válido de proyecto Firebase.`
    );
  }
  if (nodeEnv === 'production' && projectId !== expectedProjectId) {
    throw new Error(
      `FIREBASE_PROJECT_ID_MISMATCH: FIREBASE_PROJECT_ID ("${projectId}") no coincide con el proyecto Firebase esperado ("${expectedProjectId}").`
    );
  }
  return projectId;
}

export function loadConfig(env: NodeJS.ProcessEnv = process.env): EnvConfig {
  const nodeEnv = env.NODE_ENV?.trim() || 'development';
  const host = parseBindHost(env.HOST);
  const port = Number(env.PORT || 8080);
  const databaseUrl = env.DATABASE_URL?.trim() || '';
  const pgSsl = env.PG_SSL === 'true';
  const rawRejectUnauthorized = env.PG_SSL_REJECT_UNAUTHORIZED?.trim().toLowerCase();
  const pgSslRejectUnauthorized = rawRejectUnauthorized !== 'false';
  if (nodeEnv === 'production' && pgSsl && !pgSslRejectUnauthorized) {
    throw new Error('PG_SSL_REJECT_UNAUTHORIZED cannot be false in production');
  }
  const pgSslCa = env.PG_SSL_CA ? env.PG_SSL_CA.replace(/\\n/g, '\n').trim() : '';
  const pgTestDriver = env.PG_TEST_DRIVER === 'pglite' || !databaseUrl ? 'pglite' : 'pg';
  const firebaseProjectId = parseFirebaseProjectId(env.FIREBASE_PROJECT_ID, nodeEnv);
  const appCheckMode = parseAppCheckMode(env.APP_CHECK_MODE);
  const rawOrigins = env.ALLOWED_ORIGINS?.trim() || 'http://localhost:3000';
  const allowedOrigins = rawOrigins
    .split(',')
    .map((o) => o.trim())
    .filter((o) => o.length > 0 && o !== '*');

  // Never allow insecure default secret in production
  const configuredSecret = env.QR_SIGNING_SECRET?.trim() || '';
  if (nodeEnv === 'production' && configuredSecret.length < 32) {
    throw new Error('QR_SIGNING_SECRET must be at least 32 characters in production');
  }
  const qrSigningSecret =
    configuredSecret.length >= 16
      ? configuredSecret
      : crypto.createHash('sha256').update(`dev-ephemeral-${process.pid}`).digest('hex');

  const rateLimitWindowMs = Number(env.RATE_LIMIT_WINDOW_MS || 60_000);
  const rateLimitMaxRequests = Number(env.RATE_LIMIT_MAX_REQUESTS || 120);
  const authRateLimitMaxRequests = Number(env.AUTH_RATE_LIMIT_MAX_REQUESTS || 20);
  const rateLimitStore = parseRateLimitStore(env.RATE_LIMIT_STORE);
  const rateLimitAllowMemoryInProd = env.RATE_LIMIT_ALLOW_MEMORY_IN_PROD === 'true';
  const redisUrl = env.REDIS_URL?.trim() || '';
  const redisKeyPrefix = env.REDIS_KEY_PREFIX?.trim() || 'sal:rl:';
  const redisTimeoutMs = Number(env.REDIS_TIMEOUT_MS || 2500);
  const redisTlsRejectUnauthorized =
    env.REDIS_TLS_REJECT_UNAUTHORIZED?.trim().toLowerCase() !== 'false';

  if (rateLimitStore === 'redis' && !redisUrl) {
    throw new Error('REDIS_URL is required when RATE_LIMIT_STORE=redis');
  }
  if (nodeEnv === 'production' && /^rediss:\/\//i.test(redisUrl) && !redisTlsRejectUnauthorized) {
    throw new Error('REDIS_TLS_REJECT_UNAUTHORIZED cannot be false in production');
  }
  if (nodeEnv === 'production' && rateLimitStore === 'memory' && !rateLimitAllowMemoryInProd) {
    throw new Error(
      'RATE_LIMIT_STORE=redis is required in production (or explicitly set RATE_LIMIT_ALLOW_MEMORY_IN_PROD=true for single-instance deployments)'
    );
  }

  return {
    nodeEnv,
    host,
    port: Number.isInteger(port) && port > 0 && port <= 65535 ? port : 8080,
    databaseUrl,
    pgSsl,
    pgSslRejectUnauthorized,
    pgSslCa,
    pgTestDriver,
    firebaseProjectId,
    appCheckMode,
    allowedOrigins,
    qrSigningSecret,
    izipayLiveEnabled: env.IZIPAY_LIVE_ENABLED === 'true',
    rateLimitWindowMs: Number.isFinite(rateLimitWindowMs) && rateLimitWindowMs > 0 ? rateLimitWindowMs : 60_000,
    rateLimitMaxRequests: Number.isFinite(rateLimitMaxRequests) && rateLimitMaxRequests > 0 ? rateLimitMaxRequests : 120,
    authRateLimitMaxRequests:
      Number.isFinite(authRateLimitMaxRequests) && authRateLimitMaxRequests > 0 ? authRateLimitMaxRequests : 20,
    rateLimitStore,
    rateLimitAllowMemoryInProd,
    redisUrl,
    redisKeyPrefix,
    redisTimeoutMs: Number.isFinite(redisTimeoutMs) && redisTimeoutMs > 0 ? redisTimeoutMs : 2500,
    redisTlsRejectUnauthorized,
    trustProxy: parseTrustProxy(env.TRUST_PROXY),
    superAdminRecoveryEnabled: parseBooleanFlag(
      env.SUPER_ADMIN_RECOVERY_ENABLED,
      'SUPER_ADMIN_RECOVERY_ENABLED',
      false
    ),
  };
}
