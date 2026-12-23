import crypto from 'node:crypto';

export type UserRole =
  | 'SUPER_ADMIN'
  | 'ADMIN'
  | 'TEACHER'
  | 'STUDENT'
  | 'PARENT'
  | 'GUEST';

export type UserStatus = 'ACTIVE' | 'SUSPENDED' | 'PENDING' | 'DISABLED';

export interface EnvConfig {
  nodeEnv: string;
  port: number;
  databaseUrl: string;
  pgSsl: boolean;
  pgTestDriver: 'pg' | 'pglite';
  firebaseProjectId: string;
  allowedOrigins: string[];
  qrSigningSecret: string;
  izipayLiveEnabled: boolean;
  rateLimitWindowMs: number;
  rateLimitMaxRequests: number;
}

export function loadConfig(env: NodeJS.ProcessEnv = process.env): EnvConfig {
  const nodeEnv = env.NODE_ENV?.trim() || 'development';
  const port = Number(env.PORT || 8080);
  const databaseUrl = env.DATABASE_URL?.trim() || '';
  const pgSsl = env.PG_SSL === 'true';
  const pgTestDriver = env.PG_TEST_DRIVER === 'pglite' || !databaseUrl ? 'pglite' : 'pg';
  const firebaseProjectId = env.FIREBASE_PROJECT_ID?.trim() || 'gen-lang-client-0793346512';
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

  return {
    nodeEnv,
    port: Number.isFinite(port) && port > 0 ? port : 8080,
    databaseUrl,
    pgSsl,
    pgTestDriver,
    firebaseProjectId,
    allowedOrigins,
    qrSigningSecret,
    izipayLiveEnabled: env.IZIPAY_LIVE_ENABLED === 'true',
    rateLimitWindowMs: Number(env.RATE_LIMIT_WINDOW_MS || 60_000),
    rateLimitMaxRequests: Number(env.RATE_LIMIT_MAX_REQUESTS || 120),
  };
}
