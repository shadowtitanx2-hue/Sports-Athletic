import { Router, type RequestHandler } from 'express';
import { z } from 'zod';
import type { DbClient } from '../db/pool.js';
import type { UserRole } from '../config.js';
import { Errors } from '../errors.js';
import { recordAuditLog } from '../audit/auditService.js';
import { isAdminRole, newId, sha256Hex, USER_QUOTA_LIMITS } from '../auth/ownership.js';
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

async function enforceAndIncrementQuota(tx: DbClient, role: 'ADMIN' | 'TEACHER' | 'STUDENT' | 'PARENT') {
  await tx.query(
    `INSERT INTO user_creation_quotas (scope) VALUES ('GLOBAL') ON CONFLICT (scope) DO NOTHING`
  );
  const { rows } = await tx.query<{
    admins_created: number;
    teachers_created: number;
    students_created: number;
    parents_created: number;
  }>('SELECT * FROM user_creation_quotas WHERE scope = $1 FOR UPDATE', ['GLOBAL']);
  const q = rows[0]!;
  if (role === 'ADMIN' && q.admins_created >= USER_QUOTA_LIMITS.ADMIN) {
    throw Errors.forbidden('QUOTA_EXCEEDED', 'Límite de administradores alcanzado.');
  }
  if (role === 'TEACHER' && q.teachers_created >= USER_QUOTA_LIMITS.TEACHER) {
    throw Errors.forbidden('QUOTA_EXCEEDED', 'Límite de profesores alcanzado.');
  }
  if (role === 'STUDENT' && q.students_created >= USER_QUOTA_LIMITS.STUDENT) {
    throw Errors.forbidden('QUOTA_EXCEEDED', 'Límite de alumnos alcanzado.');
  }
  if (role === 'PARENT' && q.parents_created >= USER_QUOTA_LIMITS.PARENT) {
    throw Errors.forbidden('QUOTA_EXCEEDED', 'Límite de padres alcanzado.');
  }
  const col =
    role === 'ADMIN'
      ? 'admins_created'
      : role === 'TEACHER'
      ? 'teachers_created'
      : role === 'STUDENT'
      ? 'students_created'
      : 'parents_created';
  await tx.query(`UPDATE user_creation_quotas SET ${col} = ${col} + 1, updated_at = NOW() WHERE scope = 'GLOBAL'`);
}

export function createAuthUsersRoutes(
  db: DbClient,
  verifyTokenOnly: RequestHandler,
  requireActiveUser: RequestHandler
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
      }>('SELECT uid, email, display_name, phone, photo_url, role, status, email_verified FROM users WHERE uid = $1', [
        identity.uid,
      ]);
      const user = rows[0];
      if (!user) {
        res.status(200).json({
          needsActivation: true,
          uid: identity.uid,
          email: identity.email,
          emailVerified: true,
          role: 'GUEST',
          status: 'PENDING',
        });
        return;
      }
      if (user.status !== 'ACTIVE') {
        throw Errors.forbidden('ACCOUNT_SUSPENDED', `Tu cuenta está en estado ${user.status}.`);
      }
      await db.query(
        'UPDATE users SET email_verified = TRUE, last_login_at = NOW(), updated_at = NOW() WHERE uid = $1',
        [identity.uid]
      );
      res.json({
        needsActivation: false,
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

  // First-access / activation via valid admin access code. Client NEVER picks role directly.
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

      const profile = await db.transaction(async (tx) => {
        const { rows: existing } = await tx.query<{ uid: string; role: UserRole; status: string }>(
          'SELECT uid, role, status FROM users WHERE uid = $1 FOR UPDATE',
          [identity.uid]
        );
        if (existing[0]) {
          if (existing[0].status !== 'ACTIVE') {
            throw Errors.forbidden('ACCOUNT_SUSPENDED', 'Tu cuenta no está activa.');
          }
          return existing[0];
        }

        const { rows: codes } = await tx.query<{
          id: string;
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
        if (!code || code.status !== 'ACTIVE' || new Date(code.expires_at).getTime() <= Date.now()) {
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
          `INSERT INTO users (uid, email, display_name, phone, role, status, email_verified, created_by_uid, created_via, last_login_at)
           VALUES ($1, $2, $3, $4, $5, 'ACTIVE', TRUE, $6, 'ACCESS_CODE', NOW())`,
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

        const nextUses = code.uses_count + 1;
        const nextStatus = nextUses >= code.max_uses ? 'USED' : 'ACTIVE';
        await tx.query(
          `UPDATE admin_access_codes SET uses_count = $1, status = $2, used_by_uid = $3, used_at = NOW() WHERE id = $4`,
          [nextUses, nextStatus, identity.uid, code.id]
        );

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

        return { uid: identity.uid, role: code.role as UserRole, status: 'ACTIVE' };
      });

      res.status(201).json(profile);
    } catch (err) {
      next(err);
    }
  });

  router.get('/auth/profile', requireActiveUser, async (req, res, next) => {
    try {
      const { rows } = await db.query(
        'SELECT uid, email, display_name, phone, photo_url, role, status, email_verified, created_at FROM users WHERE uid = $1',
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
        const plainCode = `SAL-${Math.random().toString(36).slice(2, 6).toUpperCase()}-${Math.random().toString(36).slice(2, 6).toUpperCase()}`;
        const codeHash = sha256Hex(plainCode);
        const expiresAt = new Date(Date.now() + (d.expiresInDays ?? 7) * 86_400_000).toISOString();

        await db.query(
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

        await recordAuditLog(db, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'ACCESS_CODE_CREATED',
          entityType: 'ACCESS_CODE',
          entityId: id,
          newSummary: `Código emitido rol=${d.role} prefix=${plainCode.slice(0, 8)}`,
          correlationId: req.correlationId,
        });

        res.status(201).json({ id, code: plainCode, role: d.role, expiresAt });
      } catch (err) {
        next(err);
      }
    }
  );

  router.get('/auth/quotas', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (_req, res, next) => {
    try {
      const { rows } = await db.query("SELECT * FROM user_creation_quotas WHERE scope = 'GLOBAL'");
      res.json({
        usage: rows[0] || { admins_created: 0, teachers_created: 0, students_created: 0, parents_created: 0 },
        limits: USER_QUOTA_LIMITS,
      });
    } catch (err) {
      next(err);
    }
  });

  router.get('/users', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        'SELECT uid, email, display_name, phone, role, status, email_verified, created_at FROM users ORDER BY created_at DESC LIMIT 500'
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

      const created = await db.transaction(async (tx) => {
        await enforceAndIncrementQuota(tx, d.role);
        await tx.query(
          `INSERT INTO users (uid, email, display_name, phone, role, status, email_verified, created_by_uid, created_via)
           VALUES ($1, $2, $3, $4, $5, 'ACTIVE', TRUE, $6, 'ADMIN_PANEL')`,
          [d.uid, d.email.toLowerCase(), d.displayName, d.phone || '', d.role, req.userCtx!.uid]
        );
        if (d.role === 'STUDENT') {
          await tx.query(
            `INSERT INTO student_profiles (uid, full_name, phone, discipline_id, category_id, group_id)
             VALUES ($1, $2, $3, $4, $5, $6)`,
            [d.uid, d.displayName, d.phone || '', d.disciplineId || null, d.categoryId || null, d.groupId || null]
          );
        } else if (d.role === 'TEACHER') {
          await tx.query(
            `INSERT INTO teacher_profiles (uid, full_name, phone, discipline_ids)
             VALUES ($1, $2, $3, $4::jsonb)`,
            [d.uid, d.displayName, d.phone || '', JSON.stringify(d.disciplineId ? [d.disciplineId] : [])]
          );
        }
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'USER_CREATED_BY_ADMIN',
          entityType: 'USER',
          entityId: d.uid,
          newSummary: `Usuario ${d.uid} creado con rol ${d.role}`,
          correlationId: req.correlationId,
        });
        return { uid: d.uid, email: d.email.toLowerCase(), role: d.role, status: 'ACTIVE' };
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
      const { rows } = await db.query<{ role: UserRole; status: string }>(
        'SELECT role, status FROM users WHERE uid = $1',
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
      await db.query('UPDATE users SET status = $1, updated_at = NOW() WHERE uid = $2', [
        parsed.data.status,
        targetUid,
      ]);
      await recordAuditLog(db, {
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
      const { rows } = await db.query<{ role: UserRole }>('SELECT role FROM users WHERE uid = $1', [targetUid]);
      const target = rows[0];
      if (!target) throw Errors.notFound('Usuario no encontrado.');
      if (target.role === 'SUPER_ADMIN') {
        throw Errors.forbidden('SUPER_ADMIN_PROTECTED', 'No se puede degradar el rol de SUPER_ADMIN.');
      }
      await db.transaction(async (tx) => {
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
        'SELECT uid, email, display_name, phone, photo_url, role, status, email_verified, created_at FROM users WHERE uid = $1',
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
