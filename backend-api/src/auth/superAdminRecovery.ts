import crypto from 'node:crypto';
import type { DbClient } from '../db/pool.js';
import type { UserRole } from '../config.js';
import { ApiError, Errors } from '../errors.js';
import { recordAuditLog } from '../audit/auditService.js';
import { constantTimeEqualHex, newId, sha256Hex } from './ownership.js';

export const DEFAULT_RECOVERY_TTL_MINUTES = 30;
export const MIN_RECOVERY_TTL_MINUTES = 5;
export const MAX_RECOVERY_TTL_MINUTES = 60;
export const DEFAULT_RECOVERY_MAX_ATTEMPTS = 5;

export function generateSuperAdminRecoveryCode(): string {
  const hex = crypto.randomBytes(18).toString('hex').toUpperCase();
  return `SALSA-${hex.slice(0, 12)}-${hex.slice(12, 24)}-${hex.slice(24, 36)}`;
}

export interface IssueSuperAdminRecoveryOptions {
  enabled: boolean;
  targetEmail: string;
  ttlMinutes?: number;
  maxAttempts?: number;
  issuedByOperator?: string;
  reason?: string;
  correlationId?: string;
}

export interface IssuedSuperAdminRecoveryChallenge {
  challengeId: string;
  targetUid: string;
  targetEmail: string;
  role: 'SUPER_ADMIN';
  status: string;
  recoveryCode: string;
  expiresAt: string;
  maxUses: 1;
  maxAttempts: number;
  revokedChallengesCount: number;
  revokedAdminCodesCount: number;
}

export async function issueSuperAdminRecoveryChallenge(
  db: DbClient,
  opts: IssueSuperAdminRecoveryOptions
): Promise<IssuedSuperAdminRecoveryChallenge> {
  if (!opts.enabled) {
    throw Errors.forbidden(
      'SUPER_ADMIN_RECOVERY_DISABLED',
      'La recuperación de SUPER_ADMIN está deshabilitada (SUPER_ADMIN_RECOVERY_ENABLED=false).'
    );
  }
  const normalizedTargetEmail = opts.targetEmail.trim().toLowerCase();
  if (!normalizedTargetEmail || !normalizedTargetEmail.includes('@')) {
    throw Errors.badRequest('VALIDATION_ERROR', 'Debe especificarse el correo electrónico exacto del SUPER_ADMIN.');
  }
  const ttlMinutes = Math.trunc(opts.ttlMinutes ?? DEFAULT_RECOVERY_TTL_MINUTES);
  if (
    !Number.isFinite(ttlMinutes) ||
    ttlMinutes < MIN_RECOVERY_TTL_MINUTES ||
    ttlMinutes > MAX_RECOVERY_TTL_MINUTES
  ) {
    throw Errors.badRequest(
      'VALIDATION_ERROR',
      `La expiración debe estar entre ${MIN_RECOVERY_TTL_MINUTES} y ${MAX_RECOVERY_TTL_MINUTES} minutos.`
    );
  }
  const maxAttempts = Math.trunc(opts.maxAttempts ?? DEFAULT_RECOVERY_MAX_ATTEMPTS);
  if (!Number.isFinite(maxAttempts) || maxAttempts < 1 || maxAttempts > 10) {
    throw Errors.badRequest('VALIDATION_ERROR', 'maxAttempts debe estar entre 1 y 10.');
  }

  return db.transaction(async (tx) => {
    const { rows: superAdmins } = await tx.query<{
      uid: string;
      email: string;
      display_name: string;
      role: UserRole;
      status: string;
      email_verified: boolean;
    }>(
      `SELECT uid, email, display_name, role, status, email_verified
       FROM users
       WHERE role = 'SUPER_ADMIN'
       ORDER BY created_at ASC
       FOR UPDATE`
    );

    if (superAdmins.length === 0) {
      throw Errors.notFound('No existe ninguna cuenta SUPER_ADMIN registrada en la base de datos.');
    }
    if (superAdmins.length > 1) {
      throw Errors.conflict(
        'MULTIPLE_SUPER_ADMINS_DETECTED',
        'Integridad comprometida: existen múltiples cuentas SUPER_ADMIN.'
      );
    }

    const sa = superAdmins[0]!;
    const dbEmail = (sa.email || '').trim().toLowerCase();
    if (!dbEmail || dbEmail !== normalizedTargetEmail) {
      await recordAuditLog(tx, {
        actorUid: sa.uid,
        actorEmail: dbEmail,
        actorRole: 'SUPER_ADMIN',
        action: 'SUPER_ADMIN_RECOVERY_ISSUE_DENIED',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: sa.uid,
        outcome: 'DENIED',
        newSummary: 'Emisión offline rechazada: el correo objetivo no coincide con el SUPER_ADMIN registrado',
        correlationId: opts.correlationId,
      });
      throw Errors.forbidden(
        'SUPER_ADMIN_EMAIL_MISMATCH',
        'El correo objetivo no coincide con la cuenta SUPER_ADMIN original registrada.'
      );
    }

    if (sa.status !== 'ACTIVE') {
      throw Errors.forbidden(
        'ACCOUNT_SUSPENDED',
        `La cuenta SUPER_ADMIN original tiene estado ${sa.status} y no puede recuperarse como activa.`
      );
    }

    if (!sa.email_verified) {
      throw Errors.forbidden(
        'EMAIL_UNVERIFIED',
        'La cuenta SUPER_ADMIN original no tiene email_verified=true en base de datos.'
      );
    }

    const revokeChallenges = await tx.query(
      `UPDATE super_admin_recovery_challenges
       SET status = 'REVOKED', updated_at = NOW()
       WHERE target_uid = $1 AND status = 'ACTIVE'`,
      [sa.uid]
    );
    const revokedChallengesCount = revokeChallenges.rowCount ?? 0;

    // Also revoke any old admin_access_codes bound to this email so compromised/lost-device codes cannot be reused.
    const revokeAdminCodes = await tx.query(
      `UPDATE admin_access_codes
       SET status = 'REVOKED'
       WHERE LOWER(TRIM(target_email)) = $1 AND status = 'ACTIVE'`,
      [dbEmail]
    );
    const revokedAdminCodesCount = revokeAdminCodes.rowCount ?? 0;

    // Mark account as requiring one-time recovery verification without altering uid, email, role or status.
    await tx.query(
      `UPDATE users
       SET must_reset_access_code = TRUE, updated_at = NOW()
       WHERE uid = $1 AND role = 'SUPER_ADMIN'`,
      [sa.uid]
    );

    const challengeId = newId('sarec');
    const recoveryCode = generateSuperAdminRecoveryCode();
    const codeHash = sha256Hex(recoveryCode);
    const expiresAt = new Date(Date.now() + ttlMinutes * 60_000).toISOString();
    const operator = (opts.issuedByOperator || 'local-offline-cli').trim().slice(0, 120);
    const reason = (opts.reason || 'Recuperación controlada de SUPER_ADMIN').trim().slice(0, 200);

    await tx.query(
      `INSERT INTO super_admin_recovery_challenges (
         id, target_uid, target_email_normalized, code_hash, code_prefix,
         status, max_uses, uses_count, max_attempts, attempts_count,
         expires_at, issued_by_operator, reason
       ) VALUES ($1, $2, $3, $4, $5, 'ACTIVE', 1, 0, $6, 0, $7, $8, $9)`,
      [
        challengeId,
        sa.uid,
        dbEmail,
        codeHash,
        recoveryCode.slice(0, 10),
        maxAttempts,
        expiresAt,
        operator,
        reason,
      ]
    );

    await recordAuditLog(tx, {
      actorUid: sa.uid,
      actorEmail: dbEmail,
      actorRole: 'SUPER_ADMIN',
      action: 'SUPER_ADMIN_RECOVERY_ISSUED',
      entityType: 'SUPER_ADMIN_RECOVERY',
      entityId: challengeId,
      outcome: 'SUCCESS',
      previousSummary: `revokedChallenges=${revokedChallengesCount} revokedAdminCodes=${revokedAdminCodesCount}`,
      newSummary: `Desafío único SUPER_ADMIN id=${challengeId} uid=${sa.uid} maxUses=1 maxAttempts=${maxAttempts} expira=${expiresAt} operator=${operator}`,
      correlationId: opts.correlationId,
    });

    return {
      challengeId,
      targetUid: sa.uid,
      targetEmail: sa.email,
      role: 'SUPER_ADMIN',
      status: sa.status,
      recoveryCode,
      expiresAt,
      maxUses: 1,
      maxAttempts,
      revokedChallengesCount,
      revokedAdminCodesCount,
    };
  });
}

export interface VerifySuperAdminRecoveryOptions {
  enabled: boolean;
  identity: {
    uid: string;
    email: string;
    emailVerified: boolean;
  };
  rawCode: string;
  correlationId?: string;
}

export interface VerifiedSuperAdminRecovery {
  verified: true;
  challengeId: string;
  uid: string;
  email: string;
  role: 'SUPER_ADMIN';
  status: string;
  mustResetAccessCode: false;
}

type VerifyOutcome =
  | { outcome: 'VERIFIED'; payload: VerifiedSuperAdminRecovery }
  | { outcome: 'ROLE_FORBIDDEN'; role: UserRole }
  | { outcome: 'INVARIANT_FAILED' }
  | { outcome: 'IDENTITY_MISMATCH' }
  | { outcome: 'SUSPENDED'; status: string }
  | { outcome: 'INVALID' }
  | { outcome: 'EXPIRED' }
  | { outcome: 'EXHAUSTED' }
  | { outcome: 'LOCKED' };

export async function verifySuperAdminRecoveryChallenge(
  db: DbClient,
  opts: VerifySuperAdminRecoveryOptions
): Promise<VerifiedSuperAdminRecovery> {
  if (!opts.enabled) {
    throw Errors.forbidden(
      'SUPER_ADMIN_RECOVERY_DISABLED',
      'La recuperación de SUPER_ADMIN está deshabilitada en este servidor.'
    );
  }
  const callerUid = opts.identity.uid.trim();
  const callerEmail = opts.identity.email.trim().toLowerCase();
  if (!opts.identity.emailVerified || !callerEmail) {
    throw Errors.forbidden(
      'EMAIL_UNVERIFIED',
      'Verifica tu correo electrónico en Firebase Auth antes de validar la recuperación de SUPER_ADMIN.'
    );
  }
  const cleanCode = opts.rawCode.trim();
  const candidateHash = sha256Hex(cleanCode);

  const txResult: VerifyOutcome = await db.transaction(async (tx): Promise<VerifyOutcome> => {
    const { rows: callerRows } = await tx.query<{ uid: string; role: UserRole; status: string }>(
      'SELECT uid, role, status FROM users WHERE uid = $1 FOR UPDATE',
      [callerUid]
    );
    const callerRow = callerRows[0];
    if (callerRow && callerRow.role !== 'SUPER_ADMIN') {
      await recordAuditLog(tx, {
        actorUid: callerUid,
        actorEmail: callerEmail,
        actorRole: callerRow.role,
        action: 'FAILED_SUPER_ADMIN_RECOVERY',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: 'role_forbidden',
        outcome: 'DENIED',
        newSummary: `Cuenta con rol=${callerRow.role} intentó usar recuperación de SUPER_ADMIN`,
        correlationId: opts.correlationId,
      });
      return { outcome: 'ROLE_FORBIDDEN', role: callerRow.role };
    }

    const { rows: superAdmins } = await tx.query<{
      uid: string;
      email: string;
      role: UserRole;
      status: string;
    }>(
      `SELECT uid, email, role, status
       FROM users
       WHERE role = 'SUPER_ADMIN'
       ORDER BY created_at ASC
       FOR UPDATE`
    );

    if (superAdmins.length !== 1) {
      await recordAuditLog(tx, {
        actorUid: callerUid,
        actorEmail: callerEmail,
        actorRole: callerRow?.role ?? 'GUEST',
        action: 'FAILED_SUPER_ADMIN_RECOVERY',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: 'invariant_failed',
        outcome: 'DENIED',
        newSummary: `Recuperación rechazada: cantidad de cuentas SUPER_ADMIN en DB=${superAdmins.length}`,
        correlationId: opts.correlationId,
      });
      return { outcome: 'INVARIANT_FAILED' };
    }

    const sa = superAdmins[0]!;
    const saEmail = (sa.email || '').trim().toLowerCase();
    if (!saEmail || callerUid !== sa.uid || callerEmail !== saEmail) {
      await recordAuditLog(tx, {
        actorUid: callerUid,
        actorEmail: callerEmail,
        actorRole: callerRow?.role ?? 'GUEST',
        action: 'FAILED_SUPER_ADMIN_RECOVERY',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: sa.uid,
        outcome: 'DENIED',
        newSummary: 'Identidad Firebase Auth (UID o correo) no coincide con el SUPER_ADMIN original',
        correlationId: opts.correlationId,
      });
      return { outcome: 'IDENTITY_MISMATCH' };
    }

    if (sa.status !== 'ACTIVE') {
      await recordAuditLog(tx, {
        actorUid: callerUid,
        actorEmail: callerEmail,
        actorRole: 'SUPER_ADMIN',
        action: 'FAILED_SUPER_ADMIN_RECOVERY',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: sa.uid,
        outcome: 'DENIED',
        newSummary: `Recuperación SUPER_ADMIN rechazada por estado=${sa.status}`,
        correlationId: opts.correlationId,
      });
      return { outcome: 'SUSPENDED', status: sa.status };
    }

    const { rows: challenges } = await tx.query<{
      id: string;
      target_uid: string;
      target_email_normalized: string;
      code_hash: string;
      status: 'ACTIVE' | 'USED' | 'REVOKED' | 'EXPIRED' | 'LOCKED';
      max_uses: number;
      uses_count: number;
      max_attempts: number;
      attempts_count: number;
      expires_at: string;
    }>(
      `SELECT id, target_uid, target_email_normalized, code_hash, status,
              max_uses, uses_count, max_attempts, attempts_count, expires_at
       FROM super_admin_recovery_challenges
       WHERE target_uid = $1
       ORDER BY created_at DESC
       LIMIT 1
       FOR UPDATE`,
      [sa.uid]
    );

    const ch = challenges[0];
    if (!ch || ch.status === 'REVOKED') {
      await recordAuditLog(tx, {
        actorUid: callerUid,
        actorEmail: callerEmail,
        actorRole: 'SUPER_ADMIN',
        action: 'FAILED_SUPER_ADMIN_RECOVERY',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: ch?.id ?? 'none',
        outcome: 'DENIED',
        newSummary: 'No existe un desafío de recuperación SUPER_ADMIN activo',
        correlationId: opts.correlationId,
      });
      return { outcome: 'INVALID' };
    }

    if (ch.status === 'USED' || ch.uses_count >= ch.max_uses) {
      await recordAuditLog(tx, {
        actorUid: callerUid,
        actorEmail: callerEmail,
        actorRole: 'SUPER_ADMIN',
        action: 'FAILED_SUPER_ADMIN_RECOVERY',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: ch.id,
        outcome: 'DENIED',
        newSummary: `Desafío SUPER_ADMIN ya utilizado id=${ch.id}`,
        correlationId: opts.correlationId,
      });
      return { outcome: 'EXHAUSTED' };
    }

    if (ch.status === 'LOCKED' || ch.attempts_count >= ch.max_attempts) {
      if (ch.status !== 'LOCKED') {
        await tx.query(
          `UPDATE super_admin_recovery_challenges SET status = 'LOCKED', updated_at = NOW() WHERE id = $1`,
          [ch.id]
        );
      }
      await recordAuditLog(tx, {
        actorUid: callerUid,
        actorEmail: callerEmail,
        actorRole: 'SUPER_ADMIN',
        action: 'FAILED_SUPER_ADMIN_RECOVERY',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: ch.id,
        outcome: 'DENIED',
        newSummary: `Desafío SUPER_ADMIN bloqueado por límite de intentos id=${ch.id}`,
        correlationId: opts.correlationId,
      });
      return { outcome: 'LOCKED' };
    }

    if (ch.status === 'EXPIRED' || new Date(ch.expires_at).getTime() <= Date.now()) {
      if (ch.status === 'ACTIVE') {
        await tx.query(
          `UPDATE super_admin_recovery_challenges SET status = 'EXPIRED', updated_at = NOW() WHERE id = $1`,
          [ch.id]
        );
      }
      await recordAuditLog(tx, {
        actorUid: callerUid,
        actorEmail: callerEmail,
        actorRole: 'SUPER_ADMIN',
        action: 'FAILED_SUPER_ADMIN_RECOVERY',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: ch.id,
        outcome: 'DENIED',
        newSummary: `Desafío SUPER_ADMIN expirado id=${ch.id}`,
        correlationId: opts.correlationId,
      });
      return { outcome: 'EXPIRED' };
    }

    if (
      ch.target_uid !== callerUid ||
      (ch.target_email_normalized || '').trim().toLowerCase() !== callerEmail
    ) {
      await recordAuditLog(tx, {
        actorUid: callerUid,
        actorEmail: callerEmail,
        actorRole: 'SUPER_ADMIN',
        action: 'FAILED_SUPER_ADMIN_RECOVERY',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: ch.id,
        outcome: 'DENIED',
        newSummary: `Desafío SUPER_ADMIN no coincide con UID/correo vinculado id=${ch.id}`,
        correlationId: opts.correlationId,
      });
      return { outcome: 'IDENTITY_MISMATCH' };
    }

    if (!constantTimeEqualHex(candidateHash, ch.code_hash)) {
      const { rows: failUpdate } = await tx.query<{
        attempts_count: number;
        max_attempts: number;
        status: string;
      }>(
        `UPDATE super_admin_recovery_challenges
         SET attempts_count = attempts_count + 1,
             status = CASE WHEN attempts_count + 1 >= max_attempts THEN 'LOCKED' ELSE 'ACTIVE' END,
             last_attempt_at = NOW(),
             updated_at = NOW()
         WHERE id = $1
         RETURNING attempts_count, max_attempts, status`,
        [ch.id]
      );
      const updated = failUpdate[0];
      const isNowLocked = updated?.status === 'LOCKED';
      await recordAuditLog(tx, {
        actorUid: callerUid,
        actorEmail: callerEmail,
        actorRole: 'SUPER_ADMIN',
        action: 'FAILED_SUPER_ADMIN_RECOVERY',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: ch.id,
        outcome: 'DENIED',
        newSummary: `Código de recuperación SUPER_ADMIN inválido id=${ch.id} intento=${updated?.attempts_count ?? 0}/${updated?.max_attempts ?? ch.max_attempts} locked=${isNowLocked}`,
        correlationId: opts.correlationId,
      });
      return isNowLocked ? { outcome: 'LOCKED' } : { outcome: 'INVALID' };
    }

    const consume = await tx.query(
      `UPDATE super_admin_recovery_challenges
       SET uses_count = uses_count + 1,
           status = 'USED',
           used_by_uid = $1,
           used_at = NOW(),
           last_attempt_at = NOW(),
           updated_at = NOW()
       WHERE id = $2
         AND target_uid = $1
         AND status = 'ACTIVE'
         AND uses_count < max_uses
         AND attempts_count < max_attempts
         AND expires_at > NOW()`,
      [callerUid, ch.id]
    );
    if ((consume.rowCount ?? 0) !== 1) {
      await recordAuditLog(tx, {
        actorUid: callerUid,
        actorEmail: callerEmail,
        actorRole: 'SUPER_ADMIN',
        action: 'FAILED_SUPER_ADMIN_RECOVERY',
        entityType: 'SUPER_ADMIN_RECOVERY',
        entityId: ch.id,
        outcome: 'DENIED',
        newSummary: `Desafío SUPER_ADMIN consumido concurrentemente o expirado id=${ch.id}`,
        correlationId: opts.correlationId,
      });
      return { outcome: 'EXHAUSTED' };
    }

    await tx.query(
      `UPDATE super_admin_recovery_challenges
       SET status = 'REVOKED', updated_at = NOW()
       WHERE target_uid = $1 AND status = 'ACTIVE' AND id <> $2`,
      [sa.uid, ch.id]
    );

    // Strictly preserve uid, email, role='SUPER_ADMIN', status='ACTIVE'
    await tx.query(
      `UPDATE users
       SET must_reset_access_code = FALSE,
           email_verified = TRUE,
           last_login_at = NOW(),
           updated_at = NOW()
       WHERE uid = $1 AND role = 'SUPER_ADMIN'`,
      [sa.uid]
    );

    await recordAuditLog(tx, {
      actorUid: sa.uid,
      actorEmail: sa.email,
      actorRole: 'SUPER_ADMIN',
      action: 'SUPER_ADMIN_RECOVERY_VERIFIED',
      entityType: 'SUPER_ADMIN_RECOVERY',
      entityId: ch.id,
      outcome: 'SUCCESS',
      newSummary: `Recuperación SUPER_ADMIN completada id=${ch.id} uid=${sa.uid} (rol y UID preservados sin cambios)`,
      correlationId: opts.correlationId,
    });

    return {
      outcome: 'VERIFIED',
      payload: {
        verified: true,
        challengeId: ch.id,
        uid: sa.uid,
        email: sa.email,
        role: 'SUPER_ADMIN',
        status: sa.status,
        mustResetAccessCode: false,
      },
    };
  });

  switch (txResult.outcome) {
    case 'VERIFIED':
      return txResult.payload;
    case 'ROLE_FORBIDDEN':
      throw Errors.forbidden(
        'SUPER_ADMIN_ONLY',
        `El rol ${txResult.role} no puede ejecutar la recuperación de SUPER_ADMIN.`
      );
    case 'INVARIANT_FAILED':
      throw Errors.forbidden(
        'SUPER_ADMIN_INVARIANT_FAILED',
        'No se encontró una cuenta única SUPER_ADMIN válida en la base de datos.'
      );
    case 'IDENTITY_MISMATCH':
      throw Errors.forbidden(
        'SUPER_ADMIN_IDENTITY_MISMATCH',
        'Tu cuenta de Firebase Auth no coincide con el UID y correo del SUPER_ADMIN original.'
      );
    case 'SUSPENDED':
      throw Errors.forbidden('ACCOUNT_SUSPENDED', `La cuenta está en estado ${txResult.status}.`);
    case 'EXPIRED':
      throw Errors.forbidden(
        'SUPER_ADMIN_RECOVERY_EXPIRED',
        'El código de recuperación SUPER_ADMIN expiró. Genera uno nuevo en consola local.'
      );
    case 'EXHAUSTED':
      throw Errors.forbidden(
        'SUPER_ADMIN_RECOVERY_USED',
        'El código de recuperación SUPER_ADMIN ya fue utilizado.'
      );
    case 'LOCKED':
      throw new ApiError(
        429,
        'SUPER_ADMIN_RECOVERY_LOCKED',
        'Código de recuperación SUPER_ADMIN bloqueado tras demasiados intentos fallidos. Genera un nuevo desafío.'
      );
    case 'INVALID':
      throw Errors.forbidden(
        'INVALID_SUPER_ADMIN_RECOVERY_CODE',
        'El código de recuperación SUPER_ADMIN no es válido o no hay un desafío activo.'
      );
  }
}
