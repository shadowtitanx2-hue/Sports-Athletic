import os from 'node:os';
import { loadConfig } from '../config.js';
import { createDbClient } from '../db/pool.js';
import { runMigrations } from '../db/migrate.js';
import {
  DEFAULT_RECOVERY_MAX_ATTEMPTS,
  DEFAULT_RECOVERY_TTL_MINUTES,
  issueSuperAdminRecoveryChallenge,
} from './superAdminRecovery.js';

function getArg(name: string): string | undefined {
  const prefix = `--${name}=`;
  const eqArg = process.argv.find((a) => a.startsWith(prefix));
  if (eqArg) return eqArg.slice(prefix.length);
  const idx = process.argv.indexOf(`--${name}`);
  if (idx !== -1 && idx + 1 < process.argv.length) {
    return process.argv[idx + 1];
  }
  return undefined;
}

function hasFlag(name: string): boolean {
  return process.argv.includes(`--${name}`);
}

async function main() {
  const config = loadConfig();
  if (!config.superAdminRecoveryEnabled) {
    console.error(
      '[SUPER_ADMIN_RECOVERY] Bloqueado: SUPER_ADMIN_RECOVERY_ENABLED debe ser "true" explícitamente en este proceso local.'
    );
    process.exit(1);
  }

  const email = (getArg('email') || '').trim().toLowerCase();
  const confirmed = hasFlag('confirm');
  if (!email || !confirmed) {
    console.error(
      'Uso obligatorio: SUPER_ADMIN_RECOVERY_ENABLED=true npm run recover:super-admin -- --email=<correo_super_admin> --confirm [--ttl-minutes=30] [--reason="..."]'
    );
    process.exit(1);
  }

  if (config.nodeEnv === 'production' && !config.databaseUrl) {
    throw new Error('DATABASE_URL is required when NODE_ENV=production');
  }
  if (!config.databaseUrl) {
    throw new Error(
      'DATABASE_URL no configurado. Esta herramienta local debe ejecutarse contra tu instancia PostgreSQL real.'
    );
  }

  const ttlRaw = getArg('ttl-minutes');
  const maxAttemptsRaw = getArg('max-attempts');
  const ttlMinutes = ttlRaw ? Number(ttlRaw) : DEFAULT_RECOVERY_TTL_MINUTES;
  const maxAttempts = maxAttemptsRaw ? Number(maxAttemptsRaw) : DEFAULT_RECOVERY_MAX_ATTEMPTS;
  const reason = getArg('reason') || 'Recuperación local controlada de SUPER_ADMIN';
  const operator = `${os.userInfo().username}@${os.hostname()}`;

  const db = createDbClient({
    databaseUrl: config.databaseUrl,
    ssl: config.pgSsl,
    sslRejectUnauthorized: config.pgSslRejectUnauthorized,
    sslCa: config.pgSslCa,
    nodeEnv: config.nodeEnv,
    driver: config.pgTestDriver,
  });

  try {
    await runMigrations(db);
    const issued = await issueSuperAdminRecoveryChallenge(db, {
      enabled: config.superAdminRecoveryEnabled,
      targetEmail: email,
      ttlMinutes,
      maxAttempts,
      issuedByOperator: operator,
      reason,
    });

    console.log('');
    console.log('=== DESAFIO DE RECUPERACION SUPER_ADMIN EMITIDO (UN SOLO USO) ===');
    console.log(`Challenge ID        : ${issued.challengeId}`);
    console.log(`UID preservado      : ${issued.targetUid}`);
    console.log(`Correo vinculado    : ${issued.targetEmail}`);
    console.log(`Rol preservado      : ${issued.role}`);
    console.log(`Estado              : ${issued.status}`);
    console.log(`Usos maximos        : ${issued.maxUses}`);
    console.log(`Intentos maximos    : ${issued.maxAttempts}`);
    console.log(`Expira (UTC)        : ${issued.expiresAt}`);
    console.log(`Codigos revocados   : ${issued.revokedChallengesCount} desafios, ${issued.revokedAdminCodesCount} codigos admin`);
    console.log(`CODIGO DE UN USO    : ${issued.recoveryCode}`);
    console.log('==================================================================');
    console.log('IMPORTANTE: El codigo NO se guarda en texto plano en la DB ni en audit_logs.');
    console.log('Al finalizar el ingreso, establece SUPER_ADMIN_RECOVERY_ENABLED=false y reinicia backend-api.');
    console.log('');
  } finally {
    await db.close();
  }
}

main().catch((err) => {
  console.error('[SUPER_ADMIN_RECOVERY_ERROR]', err instanceof Error ? err.message : String(err));
  process.exit(1);
});
