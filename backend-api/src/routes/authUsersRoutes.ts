import { Router, type RequestHandler } from 'express';
import { z } from 'zod';
import type { DbClient } from '../db/pool.js';
import type { UserRole } from '../config.js';
import type { UserLookupService } from '../auth/firebaseAdmin.js';
import { ApiError, Errors } from '../errors.js';
import { recordAuditLog } from '../audit/auditService.js';
import {
  constantTimeEqualHex,
  enforceAndIncrementQuota,
  generateSecureAccessCode,
  isAdminRole,
  newId,
  sha256Hex,
  USER_QUOTA_LIMITS,
} from '../auth/ownership.js';
import { verifySuperAdminRecoveryChallenge } from '../auth/superAdminRecovery.js';
import { requireRoles } from '../middleware/authMiddleware.js';

const updateSelfProfileSchema = z.object({
  displayName: z.string().trim().min(2).max(100).optional(),
  phone: z.string().trim().max(32).optional(),
  photoUrl: z.string().trim().url().max(300).optional().or(z.literal('')),
}).strict();

const redeemCodeSchema = z.object({
  code: z.string().trim().min(4).max(64),
  displayName: z.string().trim().min(2).max(100).optional(),
  phone: z.string().trim().max(32).optional(),
}).strict();

const verifyAccessCodeSchema = z.object({
  code: z.string().trim().min(8).max(64),
  preliminary: z.boolean().optional(),
}).strict();

const createAccessCodeSchema = z.object({
  role: z.enum(['ADMIN', 'TEACHER', 'STUDENT', 'PARENT']),
  targetEmail: z.string().trim().email().max(160).optional().or(z.literal('')),
  targetName: z.string().trim().max(120).optional(),
  groupId: z.string().trim().max(80).optional(),
  disciplineId: z.string().trim().max(80).optional(),
  categoryId: z.string().trim().max(80).optional(),
  maxUses: z.number().int().min(1).max(20).optional(),
  expiresInDays: z.number().int().min(1).max(90).optional(),
}).strict();

const createUserSchema = z.object({
  uid: z.string().trim().min(3).max(128),
  email: z.string().trim().email().max(160),
  displayName: z.string().trim().min(2).max(120),
  phone: z.string().trim().max(32).optional(),
  role: z.enum(['ADMIN', 'TEACHER', 'STUDENT', 'PARENT']),
  groupId: z.string().trim().max(80).optional(),
  disciplineId: z.string().trim().max(80).optional(),
  categoryId: z.string().trim().max(80).optional(),
}).strict();

const updateUserStatusSchema = z.object({
  status: z.enum(['ACTIVE', 'SUSPENDED', 'DISABLED']),
}).strict();

const updateUserRoleSchema = z.object({
  role: z.enum(['ADMIN', 'TEACHER', 'STUDENT', 'PARENT', 'GUEST']),
  reason: z.string().trim().min(3).max(200).optional(),
}).strict();

export interface AuthUsersRoutesOptions {
  superAdminRecoveryEnabled?: boolean;
}

export function createAuthUsersRoutes(
  db: DbClient,
  verifyTokenOnly: RequestHandler,
  requireActiveUser: RequestHandler,
  userLookup?: UserLookupService,
  options: AuthUsersRoutesOptions = {}
): Router {
  const router = Router();

  // Returns session identity + backend DB profile (authoritative role & status).
  router.post('/auth/session/ensure', verifyTokenOnly, async (req, res, next) => {
    try {
      const identity = req.authIdentity!;
      if (!identity.emailVerified) {
        throw Errors.forbidden('EMAIL_UNVERIFIED', 'Verifica tu correo electrónico para ingresar.');
      }
      const { rows } = await db.query<{
        uid: string;
        email: string;
        display_name: string;
        phone: string;
        photo_url: string;
        role: UserRole;
        status: string;
        email_verified: boolean;
        must_reset_access_code: boolean;
      }>(
        'SELECT uid, email, display_name, phone, photo_url, role, status, email_verified, must_reset_access_code FROM users WHERE uid = $1',
        [identity.uid]
      );
      const user = rows[0];
      if (!user) {
        res.status(200).json({
          needsActivation: true,
          mustResetAccessCode: false,
          uid: identity.uid,
          email: identity.email,
          emailVerified: true,
          role: 'GUEST',
          status: 'PENDING',
        });
        return;
      }
      if (user.status !== 'ACTIVE') {
        try {
          await recordAuditLog(db, {
            actorUid: identity.uid,
            actorEmail: identity.email,
            actorRole: user.role,
            action: 'SESSION_DENIED_INACTIVE',
            entityType: 'USER',
            entityId: identity.uid,
            outcome: 'DENIED',
            newSummary: `Intento de sesión rechazado status=${user.status}`,
            correlationId: req.correlationId,
          });
        } catch {
          // Never mask account suspension denial if audit logging fails.
        }
        throw Errors.forbidden('ACCOUNT_SUSPENDED', `Tu cuenta está en estado ${user.status}.`);
      }
      await db.query(
        'UPDATE users SET email_verified = TRUE, last_login_at = NOW(), updated_at = NOW() WHERE uid = $1',
        [identity.uid]
      );
      res.json({
        needsActivation: false,
        mustResetAccessCode: Boolean(user.must_reset_access_code),
        uid: user.uid,
        email: user.email,
        displayName: user.display_name || identity.displayName,
        phone: user.phone,
        photoUrl: user.photo_url,
        role: user.role,
        status: user.status,
        emailVerified: true,
      });
    } catch (err) {
      next(err);
    }
  });

  type RecoveryOutcome =
    | { outcome: 'PROFILE_NOT_FOUND' }
    | { outcome: 'SUSPENDED'; status: string }
    | { outcome: 'ROLE_FORBIDDEN'; role: UserRole }
    | { outcome: 'INVALID'; codeId: string }
    | { outcome: 'EXHAUSTED'; codeId: string }
    | { outcome: 'EMAIL_MISMATCH'; codeId: string }
    | { outcome: 'ROLE_MISMATCH'; codeId: string }
    | { outcome: 'VERIFIED'; codeId: string; uid: string; email: string; role: UserRole; status: string };

  async function redeemRecoveryCodeForExistingUser(
    tx: DbClient,
    identity: { uid: string; email: string; emailVerified: boolean },
    user: { uid: string; email: string; role: UserRole; status: string },
    rawCode: string,
    correlationId?: string
  ): Promise<RecoveryOutcome> {
    if (user.status !== 'ACTIVE') {
      await recordAuditLog(tx, {
        actorUid: identity.uid,
        actorEmail: identity.email,
        actorRole: user.role,
        action: 'FAILED_RECOVERY_CODE',
        entityType: 'ACCESS_CODE',
        entityId: 'inactive_account',
        outcome: 'DENIED',
        newSummary: `Recuperación rechazada por cuenta en estado ${user.status}`,
        correlationId,
      });
      return { outcome: 'SUSPENDED', status: user.status };
    }
    if (user.role === 'GUEST' || user.role === 'SUPER_ADMIN') {
      await recordAuditLog(tx, {
        actorUid: identity.uid,
        actorEmail: identity.email,
        actorRole: user.role,
        action: 'FAILED_RECOVERY_CODE',
        entityType: 'ACCESS_CODE',
        entityId: user.role === 'SUPER_ADMIN' ? 'super_admin_dedicated_required' : 'guest_role',
        outcome: 'DENIED',
        newSummary:
          user.role === 'SUPER_ADMIN'
            ? 'SUPER_ADMIN debe recuperarse exclusivamente mediante procedimiento dedicado offline'
            : 'Cuenta GUEST no tiene flujo de recuperación institucional',
        correlationId,
      });
      return { outcome: 'ROLE_FORBIDDEN', role: user.role };
    }

    const expectedCodeRole = user.role;
    const codeHash = sha256Hex(rawCode);
    const { rows: codes } = await tx.query<{
      id: string;
      code_hash: string;
      role: 'ADMIN' | 'TEACHER' | 'STUDENT' | 'PARENT';
      target_email: string;
      max_uses: number;
      uses_count: number;
      status: string;
      expires_at: string;
    }>('SELECT * FROM admin_access_codes WHERE code_hash = $1 FOR UPDATE', [codeHash]);

    const code = codes[0];
    if (
      !code ||
      !constantTimeEqualHex(codeHash, code.code_hash) ||
      code.status !== 'ACTIVE' ||
      new Date(code.expires_at).getTime() <= Date.now()
    ) {
      await recordAuditLog(tx, {
        actorUid: identity.uid,
        actorEmail: identity.email,
        actorRole: user.role,
        action: 'FAILED_RECOVERY_CODE',
        entityType: 'ACCESS_CODE',
        entityId: code?.id ?? 'none',
        outcome: 'DENIED',
        newSummary: 'Código de recuperación inválido, revocado o expirado',
        correlationId,
      });
      return { outcome: 'INVALID', codeId: code?.id ?? 'none' };
    }
    if (code.uses_count >= code.max_uses) {
      await recordAuditLog(tx, {
        actorUid: identity.uid,
        actorEmail: identity.email,
        actorRole: user.role,
        action: 'FAILED_RECOVERY_CODE',
        entityType: 'ACCESS_CODE',
        entityId: code.id,
        outcome: 'DENIED',
        newSummary: `Código de recuperación agotado id=${code.id}`,
        correlationId,
      });
      return { outcome: 'EXHAUSTED', codeId: code.id };
    }
    const codeTargetEmail = (code.target_email || '').trim().toLowerCase();
    const callerEmail = (identity.email || '').trim().toLowerCase();
    const accountEmail = (user.email || '').trim().toLowerCase();
    if (
      !identity.emailVerified ||
      !codeTargetEmail ||
      !callerEmail ||
      !accountEmail ||
      codeTargetEmail !== callerEmail ||
      codeTargetEmail !== accountEmail
    ) {
      await recordAuditLog(tx, {
        actorUid: identity.uid,
        actorEmail: identity.email,
        actorRole: user.role,
        action: 'FAILED_RECOVERY_CODE',
        entityType: 'ACCESS_CODE',
        entityId: code.id,
        outcome: 'DENIED',
        newSummary: `Código de recuperación sin correo verificado y vinculado coincidente id=${code.id}`,
        correlationId,
      });
      return { outcome: 'EMAIL_MISMATCH', codeId: code.id };
    }
    if (code.role !== expectedCodeRole) {
      await recordAuditLog(tx, {
        actorUid: identity.uid,
        actorEmail: identity.email,
        actorRole: user.role,
        action: 'FAILED_RECOVERY_CODE',
        entityType: 'ACCESS_CODE',
        entityId: code.id,
        outcome: 'DENIED',
        newSummary: `Rol del código (${code.role}) no coincide con rol de cuenta (${user.role})`,
        correlationId,
      });
      return { outcome: 'ROLE_MISMATCH', codeId: code.id };
    }

    const consume = await tx.query(
      `UPDATE admin_access_codes
       SET uses_count = uses_count + 1,
           status = CASE WHEN uses_count + 1 >= max_uses THEN 'USED' ELSE 'ACTIVE' END,
           used_by_uid = $1,
           used_at = NOW()
       WHERE id = $2
         AND role = $3
         AND status = 'ACTIVE'
         AND uses_count < max_uses
         AND expires_at > NOW()`,
      [identity.uid, code.id, expectedCodeRole]
    );
    if ((consume.rowCount ?? 0) !== 1) {
      await recordAuditLog(tx, {
        actorUid: identity.uid,
        actorEmail: identity.email,
        actorRole: user.role,
        action: 'FAILED_RECOVERY_CODE',
        entityType: 'ACCESS_CODE',
        entityId: code.id,
        outcome: 'DENIED',
        newSummary: `Código de recuperación agotado concurrentemente id=${code.id}`,
        correlationId,
      });
      return { outcome: 'EXHAUSTED', codeId: code.id };
    }

    await tx.query(
      'UPDATE users SET must_reset_access_code = FALSE, last_login_at = NOW(), updated_at = NOW() WHERE uid = $1',
      [identity.uid]
    );

    await recordAuditLog(tx, {
      actorUid: identity.uid,
      actorEmail: identity.email,
      actorRole: user.role,
      action: 'VERIFY_RECOVERY_CODE',
      entityType: 'ACCESS_CODE',
      entityId: code.id,
      outcome: 'SUCCESS',
      newSummary: `Recuperación verificada id=${code.id} rol=${user.role} (sin cambio de rol/estado)`,
      correlationId,
    });

    return {
      outcome: 'VERIFIED',
      codeId: code.id,
      uid: user.uid,
      email: user.email,
      role: user.role,
      status: user.status,
    };
  }

  function throwOnRecoveryFailure(result: RecoveryOutcome): asserts result is Extract<RecoveryOutcome, { outcome: 'VERIFIED' }> {
    switch (result.outcome) {
      case 'VERIFIED':
        return;
      case 'PROFILE_NOT_FOUND':
        throw Errors.forbidden('PROFILE_NOT_FOUND', 'Tu perfil institucional aún no está activado.');
      case 'SUSPENDED':
        throw Errors.forbidden('ACCOUNT_SUSPENDED', `Tu cuenta está en estado ${result.status}.`);
      case 'ROLE_FORBIDDEN':
        throw Errors.forbidden('ROLE_FORBIDDEN', `Rol ${result.role} no autorizado para códigos de recuperación.`);
      case 'EXHAUSTED':
        throw Errors.forbidden('ACCESS_CODE_EXHAUSTED', 'El código de acceso ya alcanzó su límite de usos.');
      case 'EMAIL_MISMATCH':
        throw Errors.forbidden('ACCESS_CODE_EMAIL_MISMATCH', 'Este código pertenece a otro correo autorizado.');
      case 'ROLE_MISMATCH':
        throw Errors.forbidden('ACCESS_CODE_ROLE_MISMATCH', 'Este código no corresponde al rol de tu cuenta.');
      case 'INVALID':
        throw Errors.forbidden('INVALID_ACCESS_CODE', 'El código de acceso no es válido, fue revocado o ha expirado.');
    }
  }

  // First-access / activation via valid admin access code, or recovery verification for reset existing accounts.
  router.post('/auth/first-access-setup', verifyTokenOnly, async (req, res, next) => {
    try {
      const identity = req.authIdentity!;
      if (!identity.emailVerified) {
        throw Errors.forbidden('EMAIL_UNVERIFIED', 'Verifica tu correo antes de activar tu cuenta.');
      }
      const parsed = redeemCodeSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'Código de acceso inválido.', parsed.error.flatten());
      }
      const codeHash = sha256Hex(parsed.data.code);

      const txOutcome = await db.transaction(async (tx) => {
        const { rows: existing } = await tx.query<{
          uid: string;
          email: string;
          role: UserRole;
          status: string;
          must_reset_access_code: boolean;
        }>('SELECT uid, email, role, status, must_reset_access_code FROM users WHERE uid = $1 FOR UPDATE', [identity.uid]);
        if (existing[0]) {
          if (existing[0].role === 'SUPER_ADMIN') {
            await recordAuditLog(tx, {
              actorUid: identity.uid,
              actorEmail: identity.email,
              actorRole: 'SUPER_ADMIN',
              action: 'FAILED_RECOVERY_CODE',
              entityType: 'USER',
              entityId: existing[0].uid,
              outcome: 'DENIED',
              newSummary: 'Intento bloqueado de usar /auth/first-access-setup en cuenta SUPER_ADMIN',
              correlationId: req.correlationId,
            });
            return { kind: 'RECOVERY' as const, recovery: { outcome: 'ROLE_FORBIDDEN' as const, role: 'SUPER_ADMIN' as UserRole } };
          }
          if (existing[0].status !== 'ACTIVE') {
            return { kind: 'RECOVERY' as const, recovery: { outcome: 'SUSPENDED' as const, status: existing[0].status } };
          }
          if (!existing[0].must_reset_access_code) {
            return {
              kind: 'ACTIVATED' as const,
              profile: { uid: existing[0].uid, role: existing[0].role, status: existing[0].status, mustResetAccessCode: false },
            };
          }
          const rec = await redeemRecoveryCodeForExistingUser(tx, identity, existing[0], parsed.data.code, req.correlationId);
          return { kind: 'RECOVERY' as const, recovery: rec };
        }

        const { rows: codes } = await tx.query<{
          id: string;
          code_hash: string;
          role: 'ADMIN' | 'TEACHER' | 'STUDENT' | 'PARENT';
          target_email: string;
          target_name: string;
          group_id: string;
          discipline_id: string;
          category_id: string;
          max_uses: number;
          uses_count: number;
          status: string;
          expires_at: string;
        }>('SELECT * FROM admin_access_codes WHERE code_hash = $1 FOR UPDATE', [codeHash]);

        const code = codes[0];
        if (
          !code ||
          !constantTimeEqualHex(codeHash, code.code_hash) ||
          code.status !== 'ACTIVE' ||
          new Date(code.expires_at).getTime() <= Date.now()
        ) {
          throw Errors.forbidden('INVALID_ACCESS_CODE', 'El código de acceso no es válido o ha expirado.');
        }
        if (code.uses_count >= code.max_uses) {
          throw Errors.forbidden('ACCESS_CODE_EXHAUSTED', 'El código de acceso ya alcanzó su límite de usos.');
        }
        if (code.target_email && code.target_email.toLowerCase() !== identity.email.toLowerCase()) {
          throw Errors.forbidden('ACCESS_CODE_EMAIL_MISMATCH', 'Este código pertenece a otro correo autorizado.');
        }

        await enforceAndIncrementQuota(tx, code.role);

        const displayName =
          parsed.data.displayName || code.target_name || identity.displayName || identity.email.split('@')[0] || 'Usuario';

        await tx.query(
          `INSERT INTO users (uid, email, display_name, phone, role, status, email_verified, must_reset_access_code, created_by_uid, created_via, last_login_at)
           VALUES ($1, $2, $3, $4, $5, 'ACTIVE', TRUE, FALSE, $6, 'ACCESS_CODE', NOW())`,
          [identity.uid, identity.email, displayName, parsed.data.phone || '', code.role, code.id]
        );

        if (code.role === 'STUDENT') {
          await tx.query(
            `INSERT INTO student_profiles (uid, full_name, phone, discipline_id, category_id, group_id)
             VALUES ($1, $2, $3, $4, $5, $6) ON CONFLICT (uid) DO NOTHING`,
            [
              identity.uid,
              displayName,
              parsed.data.phone || '',
              code.discipline_id || null,
              code.category_id || null,
              code.group_id || null,
            ]
          );
        } else if (code.role === 'TEACHER') {
          await tx.query(
            `INSERT INTO teacher_profiles (uid, full_name, phone, discipline_ids)
             VALUES ($1, $2, $3, $4::jsonb) ON CONFLICT (uid) DO NOTHING`,
            [
              identity.uid,
              displayName,
              parsed.data.phone || '',
              JSON.stringify(code.discipline_id ? [code.discipline_id] : []),
            ]
          );
        }

        const consumeUpdate = await tx.query(
          `UPDATE admin_access_codes
           SET uses_count = uses_count + 1,
               status = CASE WHEN uses_count + 1 >= max_uses THEN 'USED' ELSE 'ACTIVE' END,
               used_by_uid = $1,
               used_at = NOW()
           WHERE id = $2
             AND status = 'ACTIVE'
             AND uses_count < max_uses
             AND expires_at > NOW()`,
          [identity.uid, code.id]
        );
        if ((consumeUpdate.rowCount ?? 0) !== 1) {
          throw Errors.forbidden('ACCESS_CODE_EXHAUSTED', 'El código de acceso ya alcanzó su límite de usos.');
        }

        await recordAuditLog(tx, {
          actorUid: identity.uid,
          actorEmail: identity.email,
          actorRole: code.role,
          action: 'USER_ACTIVATED_BY_CODE',
          entityType: 'USER',
          entityId: identity.uid,
          newSummary: `Activado rol=${code.role} con código ${code.id}`,
          correlationId: req.correlationId,
        });

        return {
          kind: 'ACTIVATED' as const,
          profile: { uid: identity.uid, role: code.role as UserRole, status: 'ACTIVE', mustResetAccessCode: false },
        };
      });

      if (txOutcome.kind === 'RECOVERY') {
        throwOnRecoveryFailure(txOutcome.recovery);
        res.status(200).json({
          uid: txOutcome.recovery.uid,
          role: txOutcome.recovery.role,
          status: txOutcome.recovery.status,
          mustResetAccessCode: false,
        });
        return;
      }

      res.status(201).json(txOutcome.profile);
    } catch (err) {
      next(err);
    }
  });

  // Dedicated verification of one-time recovery code for existing accounts (TEACHER/STUDENT/PARENT/ADMIN/SUPER_ADMIN).
  // Preserves uid, email, role and status intact; never elevates privileges.
  router.post('/auth/recovery-code/verify', verifyTokenOnly, async (req, res, next) => {
    try {
      const identity = req.authIdentity!;
      if (!identity.emailVerified) {
        throw Errors.forbidden('EMAIL_UNVERIFIED', 'Verifica tu correo electrónico antes de validar tu código de recuperación.');
      }
      const parsed = verifyAccessCodeSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'El código de recuperación debe tener al menos 8 caracteres.', parsed.error.flatten());
      }

      const result = await db.transaction(async (tx) => {
        const { rows: userRows } = await tx.query<{
          uid: string;
          email: string;
          role: UserRole;
          status: string;
        }>('SELECT uid, email, role, status FROM users WHERE uid = $1 FOR UPDATE', [identity.uid]);
        const existingUser = userRows[0];
        if (!existingUser) {
          return { outcome: 'PROFILE_NOT_FOUND' as const };
        }
        return redeemRecoveryCodeForExistingUser(tx, identity, existingUser, parsed.data.code, req.correlationId);
      });

      throwOnRecoveryFailure(result);
      res.json({
        verified: true,
        codeId: result.codeId,
        uid: result.uid,
        email: result.email,
        role: result.role,
        status: result.status,
        mustResetAccessCode: false,
      });
    } catch (err) {
      next(err);
    }
  });

  // Dedicated independent recovery verification for the single original SUPER_ADMIN account.
  // Disabled by default (SUPER_ADMIN_RECOVERY_ENABLED=false) and never alters uid, email, role, or status.
  router.post('/auth/super-admin-recovery/verify', verifyTokenOnly, async (req, res, next) => {
    try {
      const identity = req.authIdentity!;
      const parsed = verifyAccessCodeSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest(
          'VALIDATION_ERROR',
          'El código de recuperación SUPER_ADMIN debe tener al menos 8 caracteres.',
          parsed.error.flatten()
        );
      }
      const verified = await verifySuperAdminRecoveryChallenge(db, {
        enabled: Boolean(options.superAdminRecoveryEnabled),
        identity,
        rawCode: parsed.data.code,
        correlationId: req.correlationId,
      });
      res.json(verified);
    } catch (err) {
      next(err);
    }
  });

  router.get('/auth/profile', requireActiveUser, async (req, res, next) => {
    try {
      const { rows } = await db.query(
        'SELECT uid, email, display_name, phone, photo_url, role, status, email_verified, must_reset_access_code, created_at FROM users WHERE uid = $1',
        [req.userCtx!.uid]
      );
      res.json({ user: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  // Strict schema: forbids passing role/status on self update (prevents privilege tampering)
  router.patch('/auth/profile', requireActiveUser, async (req, res, next) => {
    try {
      const parsed = updateSelfProfileSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('FORBIDDEN_PROFILE_FIELDS', 'Campos inválidos o protegidos en actualización de perfil.', parsed.error.flatten());
      }
      const d = parsed.data;
      const { rows } = await db.query(
        `UPDATE users
         SET display_name = COALESCE($1, display_name),
             phone = COALESCE($2, phone),
             photo_url = COALESCE($3, photo_url),
             updated_at = NOW()
         WHERE uid = $4
         RETURNING uid, email, display_name, phone, photo_url, role, status`,
        [d.displayName ?? null, d.phone ?? null, d.photoUrl ?? null, req.userCtx!.uid]
      );
      res.json({ user: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/auth/admin-access-codes',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN'),
    async (req, res, next) => {
      try {
        const parsed = createAccessCodeSchema.safeParse(req.body);
        if (!parsed.success) {
          throw Errors.badRequest('VALIDATION_ERROR', 'Solicitud de código inválida.', parsed.error.flatten());
        }
        const d = parsed.data;
        if (d.role === 'ADMIN' && req.userCtx!.role !== 'SUPER_ADMIN') {
          throw Errors.forbidden('SUPER_ADMIN_ONLY', 'Solo SUPER_ADMIN puede emitir códigos para ADMIN.');
        }
        const id = newId('ac');
        const plainCode = generateSecureAccessCode();
        const codeHash = sha256Hex(plainCode);
        const expiresAt = new Date(Date.now() + (d.expiresInDays ?? 7) * 86_400_000).toISOString();

        await db.transaction(async (tx) => {
          await tx.query(
            `INSERT INTO admin_access_codes (
               id, code_hash, code_prefix, role, target_email, target_name, group_id,
               discipline_id, category_id, max_uses, expires_at, created_by_uid
             ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12)`,
            [
              id,
              codeHash,
              plainCode.slice(0, 8),
              d.role,
              (d.targetEmail || '').toLowerCase(),
              d.targetName || '',
              d.groupId || '',
              d.disciplineId || '',
              d.categoryId || '',
              d.maxUses ?? 1,
              expiresAt,
              req.userCtx!.uid,
            ]
          );

          await recordAuditLog(tx, {
            actorUid: req.userCtx!.uid,
            actorEmail: req.userCtx!.email,
            actorRole: req.userCtx!.role,
            action: 'ACCESS_CODE_CREATED',
            entityType: 'ACCESS_CODE',
            entityId: id,
            newSummary: `Código emitido id=${id} rol=${d.role}`,
            correlationId: req.correlationId,
          });
        });

        res.status(201).json({ id, code: plainCode, role: d.role, expiresAt });
      } catch (err) {
        next(err);
      }
    }
  );

  // Server-side constant-time verification of administrative access codes (never exposes code_hash).
  router.post('/auth/admin-access-codes/verify', verifyTokenOnly, async (req, res, next) => {
    try {
      const identity = req.authIdentity!;
      if (!identity.emailVerified) {
        throw Errors.forbidden('EMAIL_UNVERIFIED', 'Verifica tu correo electrónico antes de validar el código administrativo.');
      }
      const parsed = verifyAccessCodeSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'El código de acceso debe tener al menos 8 caracteres.', parsed.error.flatten());
      }
      const normalizedEmail = identity.email.trim().toLowerCase();
      if (!normalizedEmail) {
        throw Errors.forbidden('EMAIL_REQUIRED', 'La cuenta no tiene un correo electrónico verificado asociado.');
      }

      const candidateHash = sha256Hex(parsed.data.code);
      const result = await db.transaction(async (tx) => {
        const { rows: userRows } = await tx.query<{
          uid: string;
          role: UserRole;
          status: string;
          must_reset_access_code: boolean;
        }>(
          'SELECT uid, role, status, must_reset_access_code FROM users WHERE uid = $1 FOR UPDATE',
          [identity.uid]
        );
        const existingUser = userRows[0];
        if (existingUser && existingUser.status !== 'ACTIVE') {
          await recordAuditLog(tx, {
            actorUid: identity.uid,
            actorEmail: normalizedEmail,
            actorRole: existingUser.role,
            action: 'FAILED_ADMIN_ACCESS_CODE',
            entityType: 'ACCESS_CODE',
            entityId: 'inactive_account',
            outcome: 'DENIED',
            newSummary: `Verificación rechazada por cuenta en estado ${existingUser.status}`,
            correlationId: req.correlationId,
          });
          return { outcome: 'SUSPENDED' as const, status: existingUser.status };
        }
        if (existingUser && !isAdminRole(existingUser.role)) {
          await recordAuditLog(tx, {
            actorUid: identity.uid,
            actorEmail: normalizedEmail,
            actorRole: existingUser.role,
            action: 'FAILED_ADMIN_ACCESS_CODE',
            entityType: 'ACCESS_CODE',
            entityId: 'role_forbidden',
            outcome: 'DENIED',
            newSummary: `Verificación administrativa rechazada para rol=${existingUser.role}`,
            correlationId: req.correlationId,
          });
          return { outcome: 'ROLE_FORBIDDEN' as const, role: existingUser.role };
        }
        if (existingUser?.role === 'SUPER_ADMIN' && existingUser.must_reset_access_code) {
          await recordAuditLog(tx, {
            actorUid: identity.uid,
            actorEmail: normalizedEmail,
            actorRole: 'SUPER_ADMIN',
            action: 'FAILED_ADMIN_ACCESS_CODE',
            entityType: 'ACCESS_CODE',
            entityId: 'super_admin_recovery_required',
            outcome: 'DENIED',
            newSummary: 'SUPER_ADMIN en recuperación debe completar /auth/super-admin-recovery/verify',
            correlationId: req.correlationId,
          });
          return { outcome: 'SUPER_ADMIN_RECOVERY_REQUIRED' as const };
        }

        const { rows: codes } = await tx.query<{
          id: string;
          code_hash: string;
          role: 'ADMIN' | 'TEACHER' | 'STUDENT' | 'PARENT';
          max_uses: number;
          uses_count: number;
        }>(
          `SELECT id, code_hash, role, max_uses, uses_count
           FROM admin_access_codes
           WHERE LOWER(target_email) = $1
             AND role = 'ADMIN'
             AND status = 'ACTIVE'
             AND uses_count < max_uses
             AND expires_at > NOW()
           ORDER BY created_at DESC
           FOR UPDATE`,
          [normalizedEmail]
        );

        let matched: { id: string; role: string } | null = null;
        for (const row of codes) {
          if (row.role !== 'ADMIN' || row.uses_count >= row.max_uses) continue;
          if (constantTimeEqualHex(candidateHash, row.code_hash)) {
            matched = { id: row.id, role: row.role };
          }
        }

        const actorRole: UserRole = existingUser?.role ?? 'GUEST';
        if (!matched) {
          await recordAuditLog(tx, {
            actorUid: identity.uid,
            actorEmail: normalizedEmail,
            actorRole,
            action: 'FAILED_ADMIN_ACCESS_CODE',
            entityType: 'ACCESS_CODE',
            entityId: codes[0]?.id ?? 'none',
            outcome: 'DENIED',
            newSummary: 'Intento de verificación con código administrativo inválido o expirado',
            correlationId: req.correlationId,
          });
          return { outcome: 'INVALID' as const };
        }

        // Only consume atomically when verifying an already-active admin session;
        // preliminary checks (or pre-activation flows followed by /first-access-setup) validate without consuming.
        const shouldConsume = Boolean(existingUser) && parsed.data.preliminary !== true;
        if (shouldConsume) {
          const upd = await tx.query(
            `UPDATE admin_access_codes
             SET uses_count = uses_count + 1,
                 status = CASE WHEN uses_count + 1 >= max_uses THEN 'USED' ELSE 'ACTIVE' END,
                 used_by_uid = $1,
                 used_at = NOW()
             WHERE id = $2
               AND role = 'ADMIN'
               AND status = 'ACTIVE'
               AND uses_count < max_uses
               AND expires_at > NOW()`,
            [identity.uid, matched.id]
          );
          if ((upd.rowCount ?? 0) !== 1) {
            await recordAuditLog(tx, {
              actorUid: identity.uid,
              actorEmail: normalizedEmail,
              actorRole,
              action: 'FAILED_ADMIN_ACCESS_CODE',
              entityType: 'ACCESS_CODE',
              entityId: matched.id,
              outcome: 'DENIED',
              newSummary: `Código administrativo agotado id=${matched.id}`,
              correlationId: req.correlationId,
            });
            return { outcome: 'EXHAUSTED' as const };
          }
          await tx.query(
            'UPDATE users SET must_reset_access_code = FALSE, updated_at = NOW() WHERE uid = $1 AND must_reset_access_code = TRUE',
            [identity.uid]
          );
        }

        await recordAuditLog(tx, {
          actorUid: identity.uid,
          actorEmail: normalizedEmail,
          actorRole,
          action: 'VERIFY_ADMIN_ACCESS_CODE',
          entityType: 'ACCESS_CODE',
          entityId: matched.id,
          outcome: 'SUCCESS',
          newSummary: `Código administrativo verificado id=${matched.id} rol=${matched.role} consumed=${shouldConsume}`,
          correlationId: req.correlationId,
        });

        return { outcome: 'VERIFIED' as const, codeId: matched.id, role: matched.role, consumed: shouldConsume };
      });

      if (result.outcome === 'SUSPENDED') {
        throw Errors.forbidden('ACCOUNT_SUSPENDED', `Tu cuenta está en estado ${result.status}.`);
      }
      if (result.outcome === 'ROLE_FORBIDDEN') {
        throw Errors.forbidden('ROLE_FORBIDDEN', `Rol ${result.role} no autorizado para códigos administrativos.`);
      }
      if (result.outcome === 'SUPER_ADMIN_RECOVERY_REQUIRED') {
        throw Errors.forbidden(
          'SUPER_ADMIN_RECOVERY_DEDICATED_REQUIRED',
          'Tu cuenta SUPER_ADMIN tiene una recuperación pendiente; valida el código único mediante el flujo de recuperación SUPER_ADMIN.'
        );
      }
      if (result.outcome === 'EXHAUSTED') {
        throw Errors.forbidden('ACCESS_CODE_EXHAUSTED', 'El código de acceso administrativo ya alcanzó su límite de usos.');
      }
      if (result.outcome !== 'VERIFIED') {
        throw Errors.forbidden('INVALID_ACCESS_CODE', 'El código de acceso administrativo no es válido o ha expirado.');
      }
      res.json({ verified: true, codeId: result.codeId, role: result.role, consumed: result.consumed });
    } catch (err) {
      next(err);
    }
  });

  router.get(
    '/auth/quotas',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER', 'STUDENT', 'PARENT'),
    async (req, res, next) => {
      try {
        const { uid, role } = req.userCtx!;
        if (isAdminRole(role)) {
          const { rows } = await db.query("SELECT * FROM user_creation_quotas WHERE scope = 'GLOBAL'");
          res.json({
            usage: rows[0] || { admins_created: 0, teachers_created: 0, students_created: 0, parents_created: 0 },
            limits: USER_QUOTA_LIMITS,
          });
          return;
        }
        const { rows: countRows } = await db.query<{ used_count: string }>(
          `SELECT (
             (SELECT COUNT(*)::int FROM invites WHERE created_by_uid = $1 AND status IN ('PENDING', 'ACCEPTED')) +
             (SELECT COUNT(*)::int FROM users WHERE created_by_uid = $1 AND uid NOT IN (
               SELECT accepted_by_uid FROM invites WHERE created_by_uid = $1 AND status = 'ACCEPTED' AND accepted_by_uid <> ''
             ))
           ) AS used_count`,
          [uid]
        );
        const currentUsers = Number(countRows[0]?.used_count || 0);
        const maximumUsers = 3;
        const remainingUsers = Math.max(0, maximumUsers - currentUsers);
        res.json({
          scope: uid,
          role,
          currentUsers,
          maximumUsers,
          remainingUsers,
          creatorUsage: {
            scope: uid,
            role,
            currentUsers,
            maximumUsers,
            remainingUsers,
          },
        });
      } catch (err) {
        next(err);
      }
    }
  );

  router.get('/users', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        'SELECT uid, email, display_name, phone, role, status, email_verified, must_reset_access_code, created_at FROM users ORDER BY created_at DESC LIMIT 500'
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/users', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const parsed = createUserSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'Datos de usuario inválidos.', parsed.error.flatten());
      }
      const d = parsed.data;
      if (d.role === 'ADMIN' && req.userCtx!.role !== 'SUPER_ADMIN') {
        throw Errors.forbidden('SUPER_ADMIN_ONLY', 'Solo SUPER_ADMIN puede crear usuarios con rol ADMIN.');
      }

      if (!userLookup) {
        throw new ApiError(
          503,
          'IDENTITY_LOOKUP_UNAVAILABLE',
          'No es posible verificar la identidad en Firebase Auth en este momento.'
        );
      }

      const fbUser = await userLookup.getUserByUid(d.uid);
      if (!fbUser) {
        throw Errors.notFound('El usuario indicado no existe en Firebase Authentication.');
      }
      if (fbUser.disabled) {
        throw Errors.forbidden('FIREBASE_USER_DISABLED', 'La cuenta en Firebase Authentication está deshabilitada.');
      }
      const authoritativeEmail = fbUser.email.trim().toLowerCase();
      if (!authoritativeEmail) {
        throw Errors.badRequest('IDENTITY_MISSING_EMAIL', 'La cuenta en Firebase Auth no tiene un correo electrónico asociado.');
      }
      if (authoritativeEmail !== d.email.toLowerCase()) {
        throw Errors.conflict(
          'IDENTITY_EMAIL_MISMATCH',
          'El correo enviado no coincide con la identidad verificada en Firebase Auth.'
        );
      }

      const created = await db.transaction(async (tx) => {
        const { rows: existing } = await tx.query<{ uid: string }>(
          'SELECT uid FROM users WHERE uid = $1 FOR UPDATE',
          [fbUser.uid]
        );
        if (existing[0]) {
          throw Errors.conflict('DUPLICATE_RECORD', 'Ya existe un perfil institucional para este UID.');
        }

        await enforceAndIncrementQuota(tx, d.role);
        await tx.query(
          `INSERT INTO users (uid, email, display_name, phone, role, status, email_verified, created_by_uid, created_via)
           VALUES ($1, $2, $3, $4, $5, 'ACTIVE', $6, $7, 'ADMIN_PANEL')`,
          [fbUser.uid, authoritativeEmail, d.displayName, d.phone || '', d.role, fbUser.emailVerified, req.userCtx!.uid]
        );
        if (d.role === 'STUDENT') {
          await tx.query(
            `INSERT INTO student_profiles (uid, full_name, phone, discipline_id, category_id, group_id)
             VALUES ($1, $2, $3, $4, $5, $6)`,
            [fbUser.uid, d.displayName, d.phone || '', d.disciplineId || null, d.categoryId || null, d.groupId || null]
          );
        } else if (d.role === 'TEACHER') {
          await tx.query(
            `INSERT INTO teacher_profiles (uid, full_name, phone, discipline_ids)
             VALUES ($1, $2, $3, $4::jsonb)`,
            [fbUser.uid, d.displayName, d.phone || '', JSON.stringify(d.disciplineId ? [d.disciplineId] : [])]
          );
        }
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'USER_CREATED_BY_ADMIN',
          entityType: 'USER',
          entityId: fbUser.uid,
          newSummary: `Usuario ${fbUser.uid} creado con rol ${d.role} emailVerified=${fbUser.emailVerified}`,
          correlationId: req.correlationId,
        });
        return {
          uid: fbUser.uid,
          email: authoritativeEmail,
          role: d.role,
          status: 'ACTIVE',
          emailVerified: fbUser.emailVerified,
        };
      });

      res.status(201).json(created);
    } catch (err) {
      next(err);
    }
  });

  router.patch('/users/:uid/status', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const targetUid = String(req.params.uid);
      const parsed = updateUserStatusSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'Estado inválido.');
      }
      await db.transaction(async (tx) => {
        const { rows } = await tx.query<{ role: UserRole; status: string }>(
          'SELECT role, status FROM users WHERE uid = $1 FOR UPDATE',
          [targetUid]
        );
        const target = rows[0];
        if (!target) throw Errors.notFound('Usuario no encontrado.');
        if (target.role === 'SUPER_ADMIN') {
          throw Errors.forbidden('SUPER_ADMIN_PROTECTED', 'No está permitido suspender ni modificar al SUPER_ADMIN.');
        }
        if (target.role === 'ADMIN' && req.userCtx!.role !== 'SUPER_ADMIN') {
          throw Errors.forbidden('SUPER_ADMIN_ONLY', 'Solo SUPER_ADMIN puede cambiar el estado de un ADMIN.');
        }
        await tx.query('UPDATE users SET status = $1, updated_at = NOW() WHERE uid = $2', [
          parsed.data.status,
          targetUid,
        ]);
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'USER_STATUS_UPDATED',
          entityType: 'USER',
          entityId: targetUid,
          previousSummary: `status=${target.status}`,
          newSummary: `status=${parsed.data.status}`,
          correlationId: req.correlationId,
        });
      });
      res.json({ uid: targetUid, status: parsed.data.status });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/users/:uid/role', requireActiveUser, requireRoles('SUPER_ADMIN'), async (req, res, next) => {
    try {
      const targetUid = String(req.params.uid);
      const parsed = updateUserRoleSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'Rol inválido.');
      }
      await db.transaction(async (tx) => {
        const { rows } = await tx.query<{ role: UserRole }>('SELECT role FROM users WHERE uid = $1 FOR UPDATE', [targetUid]);
        const target = rows[0];
        if (!target) throw Errors.notFound('Usuario no encontrado.');
        if (target.role === 'SUPER_ADMIN') {
          throw Errors.forbidden('SUPER_ADMIN_PROTECTED', 'No se puede degradar el rol de SUPER_ADMIN.');
        }
        await tx.query('UPDATE users SET role = $1, updated_at = NOW() WHERE uid = $2', [parsed.data.role, targetUid]);
        await tx.query(
          `INSERT INTO role_grants (id, target_uid, granted_role, granted_by_uid, reason)
           VALUES ($1, $2, $3, $4, $5)`,
          [newId('rg'), targetUid, parsed.data.role, req.userCtx!.uid, parsed.data.reason || '']
        );
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'USER_ROLE_GRANTED',
          entityType: 'USER',
          entityId: targetUid,
          previousSummary: `role=${target.role}`,
          newSummary: `role=${parsed.data.role}`,
          correlationId: req.correlationId,
        });
      });
      res.json({ uid: targetUid, role: parsed.data.role });
    } catch (err) {
      next(err);
    }
  });

  // Helper check for authenticated self profile queries inside tests
  router.get('/users/:uid', requireActiveUser, async (req, res, next) => {
    try {
      const targetUid = String(req.params.uid);
      if (!isAdminRole(req.userCtx!.role) && req.userCtx!.uid !== targetUid) {
        throw Errors.forbidden('CROSS_USER_DENIED', 'No puedes consultar el perfil de otro usuario.');
      }
      const { rows } = await db.query(
        'SELECT uid, email, display_name, phone, photo_url, role, status, email_verified, must_reset_access_code, created_at FROM users WHERE uid = $1',
        [targetUid]
      );
      if (!rows[0]) throw Errors.notFound('Usuario no encontrado.');
      res.json({ user: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
