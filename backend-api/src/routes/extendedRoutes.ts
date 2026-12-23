import { Router, type RequestHandler } from 'express';
import { z } from 'zod';
import type { DbClient } from '../db/pool.js';
import { Errors } from '../errors.js';
import { recordAuditLog } from '../audit/auditService.js';
import {
  activeGuardianConsentExistsSql,
  assertTeacherCanAccessStudent,
  assertTeacherOwnsGroup,
  enforceAndIncrementQuota,
  generateSecureAccessCode,
  isAdminRole,
  isParentPortalEnabled,
  newId,
  sha256Hex,
} from '../auth/ownership.js';
import { requireRoles } from '../middleware/authMiddleware.js';

const validateInviteSchema = z.object({
  code: z.string().trim().min(8).max(64),
}).strict();

const claimInviteSchema = z.object({
  code: z.string().trim().min(8).max(64),
  displayName: z.string().trim().min(2).max(120).optional(),
  phone: z.string().trim().max(40).optional(),
}).strict();

interface InviteValidationRow {
  id: string;
  role: string;
  invited_email: string;
  status: string;
  expires_at: string;
}

function validatePendingInviteForIdentity(
  inv: InviteValidationRow | undefined,
  identityEmail: string
): asserts inv is InviteValidationRow & { role: 'TEACHER' | 'STUDENT' | 'PARENT' } {
  if (!inv || inv.status !== 'PENDING' || new Date(inv.expires_at).getTime() <= Date.now()) {
    throw Errors.forbidden('INVALID_INVITE_CODE', 'El código de invitación es inválido, usado o expirado.');
  }
  if (inv.role === 'ADMIN' || inv.role === 'SUPER_ADMIN') {
    throw Errors.forbidden('ADMIN_INVITE_LOCKED', 'Las cuentas administrativas requieren flujo de código administrativo.');
  }
  const invitedEmail = (inv.invited_email || '').trim().toLowerCase();
  if (!invitedEmail) {
    throw Errors.forbidden('INVITE_EMAIL_REQUIRED', 'La invitación no tiene un correo autorizado válido.');
  }
  if (invitedEmail !== identityEmail.trim().toLowerCase()) {
    throw Errors.forbidden('INVITE_EMAIL_MISMATCH', 'El código corresponde a otro correo electrónico.');
  }
}

export function createExtendedRoutes(
  db: DbClient,
  verifyTokenOnly: RequestHandler,
  requireActiveUser: RequestHandler
): Router {
  const router = Router();

  // ---------------- AUTH / INVITES / QUOTAS ----------------
  const INVITE_SAFE_COLUMNS =
    'id, code_preview, role, invited_email, invited_name, group_id, discipline_id, category_id, status, expires_at, created_by_uid, created_at, accepted_by_uid, accepted_at';

  router.get('/auth/invites', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      const { rows } = isAdminRole(ctx.role)
        ? await db.query(`SELECT ${INVITE_SAFE_COLUMNS} FROM invites ORDER BY created_at DESC LIMIT 200`)
        : await db.query(
            `SELECT ${INVITE_SAFE_COLUMNS} FROM invites WHERE created_by_uid = $1 ORDER BY created_at DESC LIMIT 200`,
            [ctx.uid]
          );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/auth/invites', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const schema = z.object({
        email: z.string().trim().email().max(160),
        invitedName: z.string().trim().min(2).max(160),
        role: z.enum(['ADMIN', 'TEACHER', 'STUDENT', 'PARENT']),
        groupId: z.string().trim().max(80).optional(),
        disciplineId: z.string().trim().max(80).optional(),
        categoryId: z.string().trim().max(80).optional(),
      });
      const parsed = schema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Invitación inválida.', parsed.error.flatten());
      const d = parsed.data;
      if (d.role === 'ADMIN' && req.userCtx!.role !== 'SUPER_ADMIN') {
        throw Errors.forbidden('ADMIN_REQUIRES_SUPER_ADMIN', 'Solo SUPER_ADMIN puede invitar administradores.');
      }
      const id = newId('inv');
      const rawCode = generateSecureAccessCode();
      const expiresAt = new Date(Date.now() + 7 * 86_400_000).toISOString();
      await db.transaction(async (tx) => {
        await tx.query(
          `INSERT INTO invites (id, token_hash, code_preview, role, invited_email, invited_name, group_id, discipline_id, category_id, expires_at, created_by_uid)
           VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11)`,
          [id, sha256Hex(rawCode), rawCode.slice(0, 8), d.role, d.email.toLowerCase(), d.invitedName, d.groupId || '', d.disciplineId || '', d.categoryId || '', expiresAt, req.userCtx!.uid]
        );
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'INVITE_CREATED',
          entityType: 'INVITE',
          entityId: id,
          newSummary: `role=${d.role} email=${d.email.toLowerCase()}`,
          correlationId: req.correlationId,
        });
      });
      res.status(201).json({ id, oneTimeAccessCode: rawCode, email: d.email.toLowerCase(), role: d.role, expiresAt });
    } catch (err) {
      next(err);
    }
  });

  router.post('/auth/invites/:id/revoke', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const id = String(req.params.id);
      await db.transaction(async (tx) => {
        const { rows } = await tx.query<{
          id: string;
          invited_email: string;
          role: string;
          status: string;
          created_by_uid: string;
        }>('SELECT id, invited_email, role, status, created_by_uid FROM invites WHERE id = $1 FOR UPDATE', [id]);
        const inv = rows[0];
        if (!inv) throw Errors.notFound('Invitación no encontrada.');
        if (!isAdminRole(req.userCtx!.role) && inv.created_by_uid !== req.userCtx!.uid) {
          throw Errors.forbidden();
        }
        if (inv.role === 'ADMIN' && req.userCtx!.role !== 'SUPER_ADMIN') {
          throw Errors.forbidden('SUPER_ADMIN_ONLY', 'Solo SUPER_ADMIN puede revocar invitaciones ADMIN.');
        }
        if (inv.status !== 'PENDING') {
          throw Errors.conflict('INVITE_NOT_PENDING', `No se puede revocar una invitación en estado ${inv.status}.`);
        }
        const upd = await tx.query("UPDATE invites SET status = 'REVOKED' WHERE id = $1 AND status = 'PENDING'", [id]);
        if ((upd.rowCount ?? 0) !== 1) {
          throw Errors.conflict('INVITE_NOT_PENDING', 'La invitación cambió de estado concurrentemente.');
        }
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'INVITE_REVOKED',
          entityType: 'INVITE',
          entityId: id,
          previousSummary: `status=${inv.status}`,
          newSummary: `status=REVOKED email=${inv.invited_email}`,
          correlationId: req.correlationId,
        });
      });
      res.json({ revoked: true });
    } catch (err) {
      next(err);
    }
  });

  router.get('/auth/admin-access-codes', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      const cols = 'id, code_prefix, role, target_email, target_name, status, expires_at, created_at';
      const { rows } =
        ctx.role === 'SUPER_ADMIN'
          ? await db.query(`SELECT ${cols} FROM admin_access_codes ORDER BY created_at DESC LIMIT 100`)
          : ctx.role === 'ADMIN'
          ? await db.query(
              `SELECT ${cols} FROM admin_access_codes
               WHERE LOWER(TRIM(target_email)) = LOWER(TRIM($1))
                  OR (created_by_uid = $2 AND role <> 'ADMIN')
               ORDER BY created_at DESC LIMIT 100`,
              [ctx.email, ctx.uid]
            )
          : await db.query(
              `SELECT ${cols} FROM admin_access_codes
               WHERE LOWER(TRIM(target_email)) = LOWER(TRIM($1))
               ORDER BY created_at DESC LIMIT 50`,
              [ctx.email]
            );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  // ---------------- ACADEMY CATALOG & EVENTS ----------------
  router.get('/academy/categories', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM categories ORDER BY min_age ASC, name ASC LIMIT 200');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/academy/facilities', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM facilities ORDER BY name ASC LIMIT 200');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/academy/events', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM events ORDER BY event_date DESC LIMIT 200');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/academy/events', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const schema = z.object({
        id: z.string().trim().max(80).optional(),
        title: z.string().trim().min(2).max(160),
        description: z.string().trim().max(2000).optional(),
        eventDate: z.string().trim().min(10),
        location: z.string().trim().max(200).optional(),
        disciplineId: z.string().trim().max(80).optional().nullable(),
        publicVisible: z.boolean().optional(),
      });
      const parsed = schema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Evento inválido.');
      const d = parsed.data;
      const id = d.id || newId('evt');
      const { rows } = await db.query(
        `INSERT INTO events (id, title, description, event_date, location, discipline_id, public_visible, created_by_uid)
         VALUES ($1, $2, $3, $4::timestamptz, $5, $6, $7, $8)
         ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, description = EXCLUDED.description,
           event_date = EXCLUDED.event_date, location = EXCLUDED.location, public_visible = EXCLUDED.public_visible, updated_at = NOW()
         RETURNING *`,
        [id, d.title, d.description || '', d.eventDate, d.location || '', d.disciplineId || null, d.publicVisible ?? true, req.userCtx!.uid]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/academy/enrollment-requests/:id', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const id = String(req.params.id);
      const status = z.enum(['PENDING', 'CONTACTED', 'APPROVED', 'REJECTED']).parse(req.body?.status);
      const { rows } = await db.query(
        `UPDATE enrollment_requests SET status = $1, reviewed_by_uid = $2, reviewed_at = NOW() WHERE id = $3 RETURNING *`,
        [status, req.userCtx!.uid, id]
      );
      if (!rows[0]) throw Errors.notFound('Solicitud de inscripción no encontrada.');
      res.json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  // ---------------- SCHEDULES & ATTENDANCE EXTRAS ----------------
  router.get('/schedules/templates', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      const { rows } = isAdminRole(ctx.role)
        ? await db.query('SELECT * FROM schedule_templates ORDER BY day_of_week ASC, start_time ASC LIMIT 300')
        : ctx.role === 'TEACHER'
        ? await db.query(
            `SELECT st.* FROM schedule_templates st INNER JOIN training_groups tg ON tg.id = st.group_id WHERE tg.teacher_uid = $1 LIMIT 200`,
            [ctx.uid]
          )
        : await db.query(
            `SELECT st.* FROM schedule_templates st INNER JOIN student_profiles sp ON sp.group_id = st.group_id WHERE sp.uid = $1 LIMIT 100`,
            [ctx.uid]
          );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/schedules/templates', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const schema = z.object({
        id: z.string().trim().max(80).optional(),
        groupId: z.string().trim().min(2).max(80),
        facilityId: z.string().trim().max(80).optional().nullable(),
        teacherUid: z.string().trim().max(128).optional().nullable(),
        dayOfWeek: z.number().int().min(1).max(7),
        startTime: z.string().regex(/^\d{2}:\d{2}$/),
        endTime: z.string().regex(/^\d{2}:\d{2}$/),
      });
      const d = schema.parse(req.body);
      const id = d.id || newId('tmpl');
      const { rows } = await db.query(
        `INSERT INTO schedule_templates (id, group_id, facility_id, teacher_uid, day_of_week, start_time, end_time, created_by_uid)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
         ON CONFLICT (id) DO UPDATE SET
           group_id = EXCLUDED.group_id,
           facility_id = EXCLUDED.facility_id,
           teacher_uid = EXCLUDED.teacher_uid,
           day_of_week = EXCLUDED.day_of_week,
           start_time = EXCLUDED.start_time,
           end_time = EXCLUDED.end_time
         RETURNING *`,
        [id, d.groupId, d.facilityId || null, d.teacherUid || null, d.dayOfWeek, d.startTime, d.endTime, req.userCtx!.uid]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.get('/schedules/change-requests', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const { rows } = isAdminRole(req.userCtx!.role)
        ? await db.query('SELECT * FROM schedule_change_requests ORDER BY created_at DESC LIMIT 200')
        : await db.query('SELECT * FROM schedule_change_requests WHERE requested_by_uid = $1 ORDER BY created_at DESC', [req.userCtx!.uid]);
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/schedules/change-requests/:id/review', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const id = String(req.params.id);
      const approve = Boolean(req.body?.approve);
      const status = approve ? 'APPROVED' : 'REJECTED';
      const { rows } = await db.query(
        `UPDATE schedule_change_requests SET status = $1, decided_by_uid = $2, decided_at = NOW() WHERE id = $3 RETURNING *`,
        [status, req.userCtx!.uid, id]
      );
      if (!rows[0]) throw Errors.notFound('Solicitud de cambio no encontrada.');
      res.json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.get('/attendance/qr-tokens', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const { rows } = isAdminRole(req.userCtx!.role)
        ? await db.query('SELECT * FROM attendance_qr_tokens ORDER BY created_at DESC LIMIT 50')
        : await db.query('SELECT * FROM attendance_qr_tokens WHERE issued_by_uid = $1 ORDER BY created_at DESC LIMIT 50', [req.userCtx!.uid]);
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/attendance/qr-tokens/:tokenId/revoke', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const tokenId = String(req.params.tokenId);
      const { rows } = await db.query<{ group_id: string }>('SELECT group_id FROM attendance_qr_tokens WHERE token_id = $1', [tokenId]);
      if (!rows[0]) throw Errors.notFound('Token QR no encontrado.');
      if (req.userCtx!.role === 'TEACHER') {
        await assertTeacherOwnsGroup(db, req.userCtx!.uid, rows[0].group_id);
      }
      await db.query('UPDATE attendance_qr_tokens SET revoked = TRUE WHERE token_id = $1', [tokenId]);
      res.json({ revoked: true });
    } catch (err) {
      next(err);
    }
  });

  // ---------------- FINANCE BATCH & TRANSACTIONS ----------------
  router.get('/finance/izipay/transactions', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      if (ctx.role === 'TEACHER') throw Errors.forbidden('TEACHER_FINANCE_FORBIDDEN', 'Docentes sin acceso financiero.');
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM izipay_transactions ORDER BY created_at DESC LIMIT 200');
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query(
          'SELECT * FROM izipay_transactions WHERE student_uid = $1 ORDER BY created_at DESC LIMIT 200',
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      if (ctx.role === 'PARENT') {
        if (!(await isParentPortalEnabled(db))) {
          throw Errors.serviceDisabled('PARENT_PORTAL_DISABLED', 'El portal para padres está deshabilitado.');
        }
        const { rows } = await db.query(
          `SELECT it.* FROM izipay_transactions it
           INNER JOIN guardian_links gl ON gl.student_uid = it.student_uid
           WHERE gl.parent_uid = $1
             AND gl.status = 'ACTIVE'
             AND gl.can_view_finance = TRUE
             AND ${activeGuardianConsentExistsSql('gl.parent_uid', 'gl.student_uid')}
           ORDER BY it.created_at DESC LIMIT 200`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      throw Errors.forbidden();
    } catch (err) {
      next(err);
    }
  });

  // ---------------- SPORTS EXTRAS ----------------
  router.get('/sports/incidents', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const { rows } = isAdminRole(req.userCtx!.role)
        ? await db.query('SELECT * FROM sport_incidents ORDER BY created_at DESC LIMIT 200')
        : await db.query(
            `SELECT si.* FROM sport_incidents si INNER JOIN training_groups tg ON tg.id = si.group_id WHERE tg.teacher_uid = $1 ORDER BY si.created_at DESC`,
            [req.userCtx!.uid]
          );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/sports/tournaments', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM tournaments ORDER BY start_date DESC LIMIT 100');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/sports/tournaments/:id/teams', requireActiveUser, async (req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM tournament_teams WHERE tournament_id = $1 ORDER BY points DESC', [String(req.params.id)]);
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/sports/tournament-matches', requireActiveUser, async (req, res, next) => {
    try {
      const tournamentId = typeof req.query.tournamentId === 'string' ? req.query.tournamentId : '';
      const { rows } = tournamentId
        ? await db.query('SELECT * FROM tournament_matches WHERE tournament_id = $1 ORDER BY match_date ASC', [tournamentId])
        : await db.query('SELECT * FROM tournament_matches ORDER BY match_date ASC LIMIT 200');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/sports/lineups', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      const { rows } = isAdminRole(ctx.role)
        ? await db.query('SELECT * FROM team_lineups ORDER BY updated_at DESC LIMIT 100')
        : ctx.role === 'TEACHER'
        ? await db.query(`SELECT tl.* FROM team_lineups tl INNER JOIN training_groups tg ON tg.id = tl.group_id WHERE tg.teacher_uid = $1`, [ctx.uid])
        : await db.query(`SELECT tl.* FROM team_lineups tl INNER JOIN student_profiles sp ON sp.group_id = tl.group_id WHERE sp.uid = $1`, [ctx.uid]);
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/sports/sports-tv', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM sports_tv_items ORDER BY created_at DESC LIMIT 100');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/sports/tops', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM sports_tops_entries ORDER BY rank_position ASC LIMIT 100');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  // ---------------- NOTIFICATIONS & LEGAL EXTRAS ----------------
  router.get('/notifications/deliveries', requireActiveUser, async (req, res, next) => {
    try {
      const { rows } = isAdminRole(req.userCtx!.role)
        ? await db.query('SELECT * FROM notification_deliveries ORDER BY created_at DESC LIMIT 300')
        : await db.query('SELECT * FROM notification_deliveries WHERE recipient_uid = $1 ORDER BY created_at DESC', [req.userCtx!.uid]);
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/notifications/acknowledgements', requireActiveUser, async (req, res, next) => {
    try {
      const { rows } = isAdminRole(req.userCtx!.role)
        ? await db.query('SELECT * FROM notification_acknowledgements ORDER BY acknowledged_at DESC LIMIT 300')
        : await db.query('SELECT * FROM notification_acknowledgements WHERE user_uid = $1 ORDER BY acknowledged_at DESC', [req.userCtx!.uid]);
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/notifications/inbox/:id/read', requireActiveUser, async (req, res, next) => {
    try {
      await db.query('UPDATE user_notifications SET read_at = NOW() WHERE id = $1 AND user_uid = $2', [String(req.params.id), req.userCtx!.uid]);
      res.json({ read: true });
    } catch (err) {
      next(err);
    }
  });

  router.get('/inventory/movements', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM inventory_movements ORDER BY created_at DESC LIMIT 200');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/institutional/documents', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM institutional_documents ORDER BY updated_at DESC');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/institutional/reviews', requireActiveUser, async (req, res, next) => {
    try {
      const { rows } = isAdminRole(req.userCtx!.role)
        ? await db.query('SELECT * FROM reviews ORDER BY created_at DESC LIMIT 200')
        : await db.query('SELECT * FROM reviews WHERE published = TRUE OR author_uid = $1 ORDER BY created_at DESC LIMIT 100', [req.userCtx!.uid]);
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/institutional/complaints', requireActiveUser, async (req, res, next) => {
    try {
      const { rows } = isAdminRole(req.userCtx!.role)
        ? await db.query('SELECT * FROM complaints ORDER BY created_at DESC LIMIT 200')
        : await db.query('SELECT * FROM complaints WHERE reporter_uid = $1 ORDER BY created_at DESC', [req.userCtx!.uid]);
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/institutional/privacy-requests', requireActiveUser, async (req, res, next) => {
    try {
      const { rows } = isAdminRole(req.userCtx!.role)
        ? await db.query('SELECT * FROM privacy_requests ORDER BY created_at DESC LIMIT 200')
        : await db.query('SELECT * FROM privacy_requests WHERE user_uid = $1 ORDER BY created_at DESC', [req.userCtx!.uid]);
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  // ---------------- INVITES VALIDATE / CLAIM / REGENERATE ----------------
  router.post('/auth/invites/validate', verifyTokenOnly, async (req, res, next) => {
    try {
      const identity = req.authIdentity!;
      if (!identity.emailVerified) {
        throw Errors.forbidden('EMAIL_UNVERIFIED', 'Verifica tu correo electrónico para validar la invitación.');
      }
      const parsed = validateInviteSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'Código de invitación inválido.', parsed.error.flatten());
      }
      const codeHash = sha256Hex(parsed.data.code);
      const { rows } = await db.query<{
        id: string;
        role: string;
        invited_email: string;
        invited_name: string;
        group_id: string;
        discipline_id: string;
        category_id: string;
        status: string;
        expires_at: string;
      }>('SELECT id, role, invited_email, invited_name, group_id, discipline_id, category_id, status, expires_at FROM invites WHERE token_hash = $1', [codeHash]);
      const inv = rows[0];
      validatePendingInviteForIdentity(inv, identity.email);
      res.json({ item: inv });
    } catch (err) {
      next(err);
    }
  });

  router.post('/auth/invites/:id/regenerate', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const id = String(req.params.id);
      const responsePayload = await db.transaction(async (tx) => {
        const { rows } = await tx.query<{
          id: string;
          invited_email: string;
          role: string;
          status: string;
          created_by_uid: string;
        }>('SELECT id, invited_email, role, status, created_by_uid FROM invites WHERE id = $1 FOR UPDATE', [id]);
        const inv = rows[0];
        if (!inv) throw Errors.notFound('Invitación no encontrada.');
        if (!isAdminRole(req.userCtx!.role) && inv.created_by_uid !== req.userCtx!.uid) {
          throw Errors.forbidden();
        }
        if (inv.role === 'ADMIN' && req.userCtx!.role !== 'SUPER_ADMIN') {
          throw Errors.forbidden('SUPER_ADMIN_ONLY', 'Solo SUPER_ADMIN puede regenerar códigos ADMIN.');
        }
        if (inv.status !== 'PENDING') {
          throw Errors.conflict('INVITE_NOT_PENDING', 'Solo se pueden regenerar invitaciones pendientes.');
        }
        const rawCode = generateSecureAccessCode();
        const expiresAt = new Date(Date.now() + 7 * 86_400_000).toISOString();
        await tx.query(
          "UPDATE invites SET token_hash = $1, code_preview = $2, expires_at = $3 WHERE id = $4 AND status = 'PENDING'",
          [sha256Hex(rawCode), rawCode.slice(0, 8), expiresAt, id]
        );
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'INVITE_REGENERATED',
          entityType: 'INVITE',
          entityId: id,
          newSummary: `Código regenerado para ${inv.invited_email}`,
          correlationId: req.correlationId,
        });
        return { id, oneTimeAccessCode: rawCode, email: inv.invited_email, role: inv.role, expiresAt };
      });
      res.json(responsePayload);
    } catch (err) {
      next(err);
    }
  });

  router.post('/auth/invites/claim', verifyTokenOnly, async (req, res, next) => {
    try {
      const identity = req.authIdentity!;
      if (!identity.emailVerified) {
        throw Errors.forbidden('EMAIL_UNVERIFIED', 'Verifica tu correo electrónico antes de activar tu invitación.');
      }
      const parsed = claimInviteSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'Código de activación inválido.', parsed.error.flatten());
      }
      const { code, displayName: displayNameInput = '', phone: phoneInput = '' } = parsed.data;
      const codeHash = sha256Hex(code);
      const result = await db.transaction(async (tx) => {
        const { rows: invRows } = await tx.query<{
          id: string;
          role: string;
          invited_email: string;
          invited_name: string;
          group_id: string;
          discipline_id: string;
          category_id: string;
          status: string;
          expires_at: string;
        }>('SELECT * FROM invites WHERE token_hash = $1 FOR UPDATE', [codeHash]);
        const inv = invRows[0];
        validatePendingInviteForIdentity(inv, identity.email);

        // Prevent invite claiming from overwriting an existing, suspended, or privileged account
        const { rows: existingUsers } = await tx.query<{ uid: string; status: string }>(
          'SELECT uid, status FROM users WHERE uid = $1 FOR UPDATE',
          [identity.uid]
        );
        if (existingUsers[0]) {
          throw Errors.conflict(
            'USER_ALREADY_EXISTS',
            'Tu cuenta ya existe en el sistema y no puede ser sobrescrita mediante una invitación.'
          );
        }

        await enforceAndIncrementQuota(tx, inv.role);

        const resolvedName = displayNameInput || inv.invited_name || identity.email.split('@')[0] || 'Usuario';
        await tx.query(
          `INSERT INTO users (uid, email, display_name, phone, role, status, email_verified, created_by_uid, created_via, last_login_at)
           VALUES ($1, $2, $3, $4, $5, 'ACTIVE', TRUE, $6, 'INVITE', NOW())`,
          [identity.uid, identity.email.toLowerCase(), resolvedName, phoneInput, inv.role, inv.id]
        );
        if (inv.role === 'STUDENT') {
          await tx.query(
            `INSERT INTO student_profiles (uid, full_name, phone, discipline_id, category_id, group_id)
             VALUES ($1, $2, $3, $4, $5, $6) ON CONFLICT (uid) DO NOTHING`,
            [identity.uid, resolvedName, phoneInput, inv.discipline_id || null, inv.category_id || null, inv.group_id || null]
          );
        } else if (inv.role === 'TEACHER') {
          await tx.query(
            `INSERT INTO teacher_profiles (uid, full_name, phone, discipline_ids)
             VALUES ($1, $2, $3, $4::jsonb) ON CONFLICT (uid) DO NOTHING`,
            [identity.uid, resolvedName, phoneInput, JSON.stringify(inv.discipline_id ? [inv.discipline_id] : [])]
          );
        }
        const updInv = await tx.query(
          `UPDATE invites SET status = 'ACCEPTED', accepted_by_uid = $1, accepted_at = NOW()
           WHERE id = $2 AND status = 'PENDING'`,
          [identity.uid, inv.id]
        );
        if (updInv.rowCount !== 1) {
          throw Errors.conflict('INVITE_ALREADY_CLAIMED', 'La invitación ya fue utilizada.');
        }
        const { rows: uRows } = await tx.query('SELECT * FROM users WHERE uid = $1', [identity.uid]);
        await recordAuditLog(tx, {
          actorUid: identity.uid,
          actorEmail: identity.email,
          actorRole: inv.role,
          action: 'INVITE_CLAIMED',
          entityType: 'INVITE',
          entityId: inv.id,
          newSummary: `Activado rol=${inv.role} para ${identity.email}`,
          correlationId: req.correlationId,
        });
        return uRows[0];
      });
      res.status(200).json({ user: result });
    } catch (err) {
      next(err);
    }
  });

  router.put('/users/:uid', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const targetUid = String(req.params.uid);
      const schema = z.object({
        displayName: z.string().trim().min(2).max(120),
        phone: z.string().trim().max(40).optional(),
        role: z.enum(['ADMIN', 'TEACHER', 'STUDENT', 'PARENT', 'GUEST']).optional(),
        groupId: z.string().trim().max(80).optional(),
        disciplineId: z.string().trim().max(80).optional(),
        categoryId: z.string().trim().max(80).optional(),
        specialty: z.string().trim().max(160).optional(),
      });
      const parsed = schema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'Datos de usuario inválidos.', parsed.error.flatten());
      }
      const d = parsed.data;
      const updatedUser = await db.transaction(async (tx) => {
        const { rows } = await tx.query<{ role: string }>('SELECT role FROM users WHERE uid = $1 FOR UPDATE', [targetUid]);
        const target = rows[0];
        if (!target) throw Errors.notFound('Usuario no encontrado.');
        if (target.role === 'SUPER_ADMIN' && (req.userCtx!.role !== 'SUPER_ADMIN' || Boolean(d.role))) {
          throw Errors.forbidden('SUPER_ADMIN_PROTECTED', 'No está permitido degradar o modificar al SUPER_ADMIN.');
        }
        if (target.role === 'ADMIN' && req.userCtx!.role !== 'SUPER_ADMIN') {
          if (targetUid !== req.userCtx!.uid) {
            throw Errors.forbidden('SUPER_ADMIN_ONLY', 'Solo SUPER_ADMIN puede modificar otras cuentas ADMIN.');
          }
          if (d.role && d.role !== 'ADMIN') {
            throw Errors.forbidden('SUPER_ADMIN_ONLY', 'Solo SUPER_ADMIN puede cambiar el rol de una cuenta ADMIN.');
          }
        }
        if (d.role === 'ADMIN' && req.userCtx!.role !== 'SUPER_ADMIN') {
          throw Errors.forbidden('SUPER_ADMIN_ONLY', 'Solo SUPER_ADMIN puede asignar el rol ADMIN.');
        }
        const nextRole = target.role === 'SUPER_ADMIN' ? 'SUPER_ADMIN' : (d.role || target.role);
        const { rows: updated } = await tx.query(
          `UPDATE users SET display_name = $1, phone = COALESCE($2, phone), role = $3, updated_at = NOW()
           WHERE uid = $4 RETURNING *`,
          [d.displayName, d.phone ?? null, nextRole, targetUid]
        );
        if (nextRole === 'STUDENT') {
          await tx.query(
            `INSERT INTO student_profiles (uid, full_name, phone, discipline_id, category_id, group_id)
             VALUES ($1, $2, $3, $4, $5, $6)
             ON CONFLICT (uid) DO UPDATE SET
               full_name = EXCLUDED.full_name, phone = EXCLUDED.phone,
               discipline_id = COALESCE(EXCLUDED.discipline_id, student_profiles.discipline_id),
               category_id = COALESCE(EXCLUDED.category_id, student_profiles.category_id),
               group_id = COALESCE(EXCLUDED.group_id, student_profiles.group_id),
               updated_at = NOW()`,
            [targetUid, d.displayName, d.phone || '', d.disciplineId || null, d.categoryId || null, d.groupId || null]
          );
        } else if (nextRole === 'TEACHER') {
          await tx.query(
            `INSERT INTO teacher_profiles (uid, full_name, phone, specialty, discipline_ids)
             VALUES ($1, $2, $3, $4, $5::jsonb)
             ON CONFLICT (uid) DO UPDATE SET
               full_name = EXCLUDED.full_name, phone = EXCLUDED.phone, specialty = EXCLUDED.specialty, updated_at = NOW()`,
            [targetUid, d.displayName, d.phone || '', d.specialty || '', JSON.stringify(d.disciplineId ? [d.disciplineId] : [])]
          );
        }
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'UPDATE_USER_ACCOUNT',
          entityType: 'USER',
          entityId: targetUid,
          previousSummary: `role=${target.role}`,
          newSummary: `Actualizado ${d.displayName} (${nextRole})`,
          correlationId: req.correlationId,
        });
        return updated[0];
      });
      res.json({ user: updatedUser });
    } catch (err) {
      next(err);
    }
  });

  router.post('/users/:uid/reset-access', requireActiveUser, requireRoles('SUPER_ADMIN'), async (req, res, next) => {
    try {
      const targetUid = String(req.params.uid);
      const responsePayload = await db.transaction(async (tx) => {
        const { rows } = await tx.query<{
          uid: string;
          email: string;
          display_name: string;
          role: string;
          status: string;
        }>('SELECT uid, email, display_name, role, status FROM users WHERE uid = $1 FOR UPDATE', [targetUid]);
        const target = rows[0];
        if (!target) throw Errors.notFound('Usuario no encontrado.');
        if (target.role === 'GUEST') {
          throw Errors.badRequest(
            'GUEST_RESET_NOT_APPLICABLE',
            'Las cuentas GUEST no cuentan con acceso institucional asignado para restablecer.'
          );
        }
        if (target.role === 'SUPER_ADMIN') {
          throw Errors.forbidden(
            'SUPER_ADMIN_RECOVERY_DEDICATED_REQUIRED',
            'La cuenta SUPER_ADMIN no puede restablecerse por esta ruta ni convertirse en ADMIN; utiliza el procedimiento offline dedicado.'
          );
        }

        const revokeRes = await tx.query(
          `UPDATE admin_access_codes
           SET status = 'REVOKED'
           WHERE LOWER(target_email) = LOWER($1)
             AND status = 'ACTIVE'`,
          [target.email]
        );
        const revokedPreviousCodesCount = revokeRes.rowCount ?? 0;

        await tx.query(
          'UPDATE users SET must_reset_access_code = TRUE, updated_at = NOW() WHERE uid = $1',
          [targetUid]
        );

        const tempCode = generateSecureAccessCode();
        const id = newId('ac');
        const roleForCode = target.role;
        const expiresAt = new Date(Date.now() + 24 * 3600_000).toISOString();
        await tx.query(
          `INSERT INTO admin_access_codes (
             id, code_hash, code_prefix, role, target_email, target_name,
             max_uses, uses_count, status, expires_at, created_by_uid
           ) VALUES ($1, $2, $3, $4, $5, $6, 1, 0, 'ACTIVE', $7, $8)`,
          [
            id,
            sha256Hex(tempCode),
            tempCode.slice(0, 8),
            roleForCode,
            target.email.toLowerCase(),
            target.display_name,
            expiresAt,
            req.userCtx!.uid,
          ]
        );

        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'RESET_USER_ACCESS',
          entityType: 'USER',
          entityId: targetUid,
          outcome: 'SUCCESS',
          previousSummary: `role=${target.role} status=${target.status} revokedCodes=${revokedPreviousCodesCount}`,
          newSummary: `Código único de recuperación id=${id} emitido para ${target.email} maxUses=1 expira=${expiresAt}`,
          correlationId: req.correlationId,
        });

        return {
          userId: targetUid,
          email: target.email,
          fullName: target.display_name,
          role: target.role,
          status: target.status,
          codeId: id,
          temporaryAccessCode: tempCode,
          maxUses: 1,
          expiresAt,
          revokedPreviousCodesCount,
        };
      });
      res.json(responsePayload);
    } catch (err) {
      next(err);
    }
  });

  // ---------------- ACADEMY STUDENTS, GROUPS, CATALOG & WEBSITE CMS ----------------
  router.post('/academy/students', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const schema = z.object({
        uid: z.string().trim().min(2).max(128),
        fullName: z.string().trim().min(2).max(140),
        groupId: z.string().trim().max(80).optional().nullable(),
        disciplineId: z.string().trim().max(80).optional().nullable(),
        categoryId: z.string().trim().max(80).optional().nullable(),
        phone: z.string().trim().max(40).optional(),
        emergencyContact: z.string().trim().max(160).optional(),
      });
      const d = schema.parse(req.body);
      const item = await db.transaction(async (tx) => {
        const { rows: existingUser } = await tx.query<{ uid: string }>(
          'SELECT uid FROM users WHERE uid = $1 FOR UPDATE',
          [d.uid]
        );
        if (!existingUser[0]) {
          await enforceAndIncrementQuota(tx, 'STUDENT');
          await tx.query(
            `INSERT INTO users (uid, email, display_name, role, status, email_verified, created_by_uid, created_via)
             VALUES ($1, $2, $3, 'STUDENT', 'ACTIVE', TRUE, $4, 'ADMIN_CARD')`,
            [d.uid, `${d.uid}@manual.sal.local`, d.fullName, req.userCtx!.uid]
          );
        }
        const { rows } = await tx.query(
          `INSERT INTO student_profiles (uid, full_name, phone, emergency_contact, discipline_id, category_id, group_id)
           VALUES ($1, $2, $3, $4, $5, $6, $7)
           ON CONFLICT (uid) DO UPDATE SET
             full_name = EXCLUDED.full_name,
             phone = COALESCE(NULLIF(EXCLUDED.phone, ''), student_profiles.phone),
             emergency_contact = COALESCE(NULLIF(EXCLUDED.emergency_contact, ''), student_profiles.emergency_contact),
             discipline_id = EXCLUDED.discipline_id,
             category_id = EXCLUDED.category_id,
             group_id = EXCLUDED.group_id,
             updated_at = NOW()
           RETURNING *`,
          [d.uid, d.fullName, d.phone || '', d.emergencyContact || '', d.disciplineId || null, d.categoryId || null, d.groupId || null]
        );
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: existingUser[0] ? 'UPDATE_STUDENT_PROFILE' : 'CREATE_MANUAL_STUDENT',
          entityType: 'STUDENT_PROFILE',
          entityId: d.uid,
          newSummary: `student=${d.uid} group=${d.groupId || 'none'}`,
          correlationId: req.correlationId,
        });
        return rows[0];
      });
      res.status(201).json({ item });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/academy/groups/:id/status', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const id = String(req.params.id);
      const active = Boolean(req.body?.active);
      const { rows } = await db.query('UPDATE training_groups SET active = $1, updated_at = NOW() WHERE id = $2 RETURNING *', [active, id]);
      if (!rows[0]) throw Errors.notFound('Grupo no encontrado.');
      res.json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.post('/academy/catalog/init', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (_req, res, next) => {
    try {
      await db.transaction(async (tx) => {
        await tx.query(
          `INSERT INTO disciplines (id, name, slug, description, icon_name, monthly_fee_pen)
           VALUES
             ('disc_futbol', 'Fútbol', 'futbol', 'Entrenamiento técnico-táctico de fútbol formativo y competitivo.', 'sports_soccer', 80),
             ('disc_voley', 'Vóley', 'voley', 'Fundamentos de recepción, armado, saque y juego en equipo.', 'sports_volleyball', 80),
             ('disc_basquet', 'Básquetbol', 'basquet', 'Dribbling, tiro, defensa y sistemas de juego.', 'sports_basketball', 80),
             ('disc_funcional', 'Entrenamiento Funcional', 'funcional', 'Acondicionamiento físico, coordinación y prevención de lesiones.', 'fitness_center', 90)
           ON CONFLICT (id) DO NOTHING`
        );
        await tx.query(
          `INSERT INTO categories (id, discipline_id, name, min_age, max_age, gender)
           VALUES
             ('cat_sub10', 'disc_futbol', 'Sub-10', 7, 10, 'MIXTO'),
             ('cat_sub14', 'disc_futbol', 'Sub-14', 11, 14, 'MIXTO'),
             ('cat_sub17', 'disc_futbol', 'Sub-17', 15, 17, 'MIXTO'),
             ('cat_libre', NULL, 'Juvenil / Libre', 15, 29, 'MIXTO')
           ON CONFLICT (id) DO NOTHING`
        );
      });
      res.json({ initialized: true });
    } catch (err) {
      next(err);
    }
  });

  router.get('/academy/website-content', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM website_content ORDER BY sort_order ASC, id ASC');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.put('/academy/website-content', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const schema = z.object({
        id: z.string().trim().max(80).optional(),
        title: z.string().trim().max(200),
        subtitle: z.string().trim().max(300).optional(),
        body: z.string().trim().max(4000).optional(),
        ctaLabel: z.string().trim().max(80).optional(),
        published: z.boolean().optional(),
      });
      const d = schema.parse(req.body);
      const id = d.id || 'main';
      const { rows } = await db.query(
        `INSERT INTO website_content (id, section, title, subtitle, body, cta_label, published, updated_by_uid)
         VALUES ($1, 'HERO', $2, $3, $4, $5, $6, $7)
         ON CONFLICT (id) DO UPDATE SET
           title = EXCLUDED.title, subtitle = EXCLUDED.subtitle, body = EXCLUDED.body,
           cta_label = EXCLUDED.cta_label, published = EXCLUDED.published, updated_by_uid = EXCLUDED.updated_by_uid, updated_at = NOW()
         RETURNING *`,
        [id, d.title, d.subtitle || '', d.body || '', d.ctaLabel || 'Inscribirse', d.published ?? true, req.userCtx!.uid]
      );
      res.json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  // ---------------- SCHEDULES EXTRA MUTATIONS ----------------
  router.post('/schedules/sessions/:sessionId/reschedule', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const sessionId = String(req.params.sessionId);
      const schema = z.object({
        sessionDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
        startTime: z.string().regex(/^\d{2}:\d{2}$/),
        endTime: z.string().regex(/^\d{2}:\d{2}$/),
        reason: z.string().trim().min(3).max(300),
      });
      const d = schema.parse(req.body);
      const updated = await db.transaction(async (tx) => {
        const { rows } = await tx.query<{ group_id: string }>('SELECT group_id FROM class_sessions WHERE id = $1 FOR UPDATE', [sessionId]);
        if (!rows[0]) throw Errors.notFound('Sesión no encontrada.');
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(tx, req.userCtx!.uid, rows[0].group_id);
        }
        const { rows: uRows } = await tx.query(
          `UPDATE class_sessions SET session_date = $1::date, start_time = $2, end_time = $3, status = 'SCHEDULED', updated_at = NOW()
           WHERE id = $4 RETURNING *`,
          [d.sessionDate, d.startTime, d.endTime, sessionId]
        );
        await tx.query(
          `INSERT INTO schedule_exceptions (id, group_id, exception_date, type, reason, new_start_time, new_end_time, created_by_uid)
           VALUES ($1, $2, $3::date, 'RESCHEDULED', $4, $5, $6, $7)`,
          [newId('sexc'), rows[0].group_id, d.sessionDate, d.reason, d.startTime, d.endTime, req.userCtx!.uid]
        );
        return uRows[0];
      });
      res.json({ item: updated });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/schedules/sessions/:sessionId/status', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const sessionId = String(req.params.sessionId);
      const status = z.enum(['SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED']).parse(req.body?.status);
      const updated = await db.transaction(async (tx) => {
        const { rows } = await tx.query<{ group_id: string }>(
          'SELECT group_id FROM class_sessions WHERE id = $1 FOR UPDATE',
          [sessionId]
        );
        if (!rows[0]) throw Errors.notFound('Sesión no encontrada.');
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(tx, req.userCtx!.uid, rows[0].group_id);
        }
        const { rows: uRows } = await tx.query(
          'UPDATE class_sessions SET status = $1, updated_at = NOW() WHERE id = $2 RETURNING *',
          [status, sessionId]
        );
        return uRows[0];
      });
      res.json({ item: updated });
    } catch (err) {
      next(err);
    }
  });

  router.post('/schedules/sessions/generate', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const itemSchema = z.object({
        templateId: z.string().trim().max(80).optional().nullable(),
        groupId: z.string().trim().min(2).max(80),
        facilityId: z.string().trim().max(80).optional().nullable(),
        teacherUid: z.string().trim().max(128).optional().nullable(),
        sessionDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
        startTime: z.string().regex(/^\d{2}:\d{2}$/),
        endTime: z.string().regex(/^\d{2}:\d{2}$/),
      });
      const sessions = z.array(itemSchema).max(200).parse(req.body?.sessions || []);
      let created = 0;
      await db.transaction(async (tx) => {
        for (const s of sessions) {
          const { rowCount } = await tx.query(
            `INSERT INTO class_sessions (id, template_id, group_id, facility_id, teacher_uid, session_date, start_time, end_time)
             VALUES ($1, $2, $3, $4, $5, $6::date, $7, $8)
             ON CONFLICT (group_id, session_date, start_time) DO NOTHING`,
            [newId('ses'), s.templateId || null, s.groupId, s.facilityId || null, s.teacherUid || null, s.sessionDate, s.startTime, s.endTime]
          );
          if ((rowCount || 0) > 0) created++;
        }
      });
      res.status(201).json({ created });
    } catch (err) {
      next(err);
    }
  });

  // ---------------- FINANCE BATCH & TERMS ----------------
  router.post('/finance/fees/batch', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const itemSchema = z.object({
        studentUid: z.string().trim().min(3).max(128),
        groupId: z.string().trim().max(80).optional().nullable(),
        periodKey: z.string().regex(/^\d{4}-\d{2}$/),
        concept: z.string().trim().min(2).max(160),
        amountPen: z.number().positive().max(20000),
        dueDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
      });
      const items = z.array(itemSchema).max(500).parse(req.body?.items || []);
      let created = 0;
      await db.transaction(async (tx) => {
        for (const d of items) {
          const { rowCount } = await tx.query(
            `INSERT INTO student_fees (id, student_uid, group_id, period_key, concept, amount_pen, due_date, status)
             VALUES ($1, $2, $3, $4, $5, $6, $7::date, 'PENDIENTE')
             ON CONFLICT (student_uid, period_key, concept) DO NOTHING`,
            [newId('fee'), d.studentUid, d.groupId || null, d.periodKey, d.concept, d.amountPen, d.dueDate]
          );
          if ((rowCount || 0) > 0) created++;
        }
      });
      res.status(201).json({ created });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/finance/fees/:feeId/terms', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const feeId = String(req.params.feeId);
      const schema = z.object({
        amountPen: z.number().positive().max(20000),
        dueDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
        concept: z.string().trim().max(160).optional(),
      });
      const d = schema.parse(req.body);
      const { rows } = await db.query(
        `UPDATE student_fees SET amount_pen = $1, due_date = $2::date, concept = COALESCE($3, concept), updated_at = NOW()
         WHERE id = $4 RETURNING *`,
        [d.amountPen, d.dueDate, d.concept ?? null, feeId]
      );
      if (!rows[0]) throw Errors.notFound('Cuota no encontrada.');
      res.json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  // ---------------- SPORTS: PLANS, LIVE, RANKINGS, TOURNAMENTS, LINEUPS, ENGAGEMENT ----------------
  router.put('/sports/training-plans/:id', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const id = String(req.params.id);
      const schema = z.object({
        title: z.string().trim().min(2).max(160),
        objective: z.string().trim().max(400).optional(),
        microcycle: z.string().trim().max(80).optional(),
        sessionDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
        drills: z.array(z.record(z.string(), z.unknown())).max(30).optional(),
        status: z.enum(['DRAFT', 'PUBLISHED', 'COMPLETED', 'ARCHIVED']).optional(),
      });
      const d = schema.parse(req.body);
      const updated = await db.transaction(async (tx) => {
        const { rows: existing } = await tx.query<{ teacher_uid: string; group_id: string }>(
          'SELECT teacher_uid, group_id FROM training_plans WHERE id = $1 FOR UPDATE',
          [id]
        );
        if (!existing[0]) throw Errors.notFound('Plan no encontrado.');
        if (req.userCtx!.role === 'TEACHER' && existing[0].teacher_uid !== req.userCtx!.uid) {
          throw Errors.forbidden('PLAN_OWNERSHIP_REQUIRED', 'Solo puedes modificar tus propios planes de entrenamiento.');
        }
        const { rows } = await tx.query(
          `UPDATE training_plans SET title = $1, objective = $2, microcycle = $3, session_date = $4::date,
             drills_json = COALESCE($5::jsonb, drills_json), status = COALESCE($6, status), updated_at = NOW()
           WHERE id = $7 RETURNING *`,
          [d.title, d.objective || '', d.microcycle || '', d.sessionDate, d.drills ? JSON.stringify(d.drills) : null, d.status || null, id]
        );
        return rows[0];
      });
      res.json({ item: updated });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/sports/training-plans/:id/status', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const id = String(req.params.id);
      const status = z.enum(['DRAFT', 'PUBLISHED', 'COMPLETED', 'ARCHIVED']).parse(req.body?.status);
      const updated = await db.transaction(async (tx) => {
        const { rows: existing } = await tx.query<{ teacher_uid: string }>(
          'SELECT teacher_uid FROM training_plans WHERE id = $1 FOR UPDATE',
          [id]
        );
        if (!existing[0]) throw Errors.notFound('Plan no encontrado.');
        if (req.userCtx!.role === 'TEACHER' && existing[0].teacher_uid !== req.userCtx!.uid) {
          throw Errors.forbidden('PLAN_OWNERSHIP_REQUIRED', 'Solo puedes actualizar el estado de tus propios planes.');
        }
        const { rows } = await tx.query(
          'UPDATE training_plans SET status = $1, updated_at = NOW() WHERE id = $2 RETURNING *',
          [status, id]
        );
        return rows[0];
      });
      res.json({ item: updated });
    } catch (err) {
      next(err);
    }
  });

  router.delete('/sports/training-plans/:id', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const id = String(req.params.id);
      await db.transaction(async (tx) => {
        const { rows: existing } = await tx.query<{ teacher_uid: string }>(
          'SELECT teacher_uid FROM training_plans WHERE id = $1 FOR UPDATE',
          [id]
        );
        if (!existing[0]) throw Errors.notFound('Plan no encontrado.');
        if (req.userCtx!.role === 'TEACHER' && existing[0].teacher_uid !== req.userCtx!.uid) {
          throw Errors.forbidden('PLAN_OWNERSHIP_REQUIRED', 'Solo puedes eliminar tus propios planes de entrenamiento.');
        }
        await tx.query('DELETE FROM training_plans WHERE id = $1', [id]);
      });
      res.json({ deleted: true });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/sports/live-sessions/:id/status', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const id = String(req.params.id);
      const status = z.enum(['SCHEDULED', 'LIVE', 'PAUSED', 'FINISHED']).parse(req.body?.status);
      const updated = await db.transaction(async (tx) => {
        const { rows: existing } = await tx.query<{ group_id: string | null; created_by_uid: string }>(
          'SELECT group_id, created_by_uid FROM live_sports_sessions WHERE id = $1 FOR UPDATE',
          [id]
        );
        if (!existing[0]) throw Errors.notFound('Sesión en vivo no encontrada.');
        if (req.userCtx!.role === 'TEACHER' && existing[0].created_by_uid !== req.userCtx!.uid) {
          if (!existing[0].group_id) {
            throw Errors.forbidden('LIVE_SESSION_OWNERSHIP_REQUIRED', 'Solo puedes gestionar tus propias sesiones en vivo.');
          }
          await assertTeacherOwnsGroup(tx, req.userCtx!.uid, existing[0].group_id);
        }
        const { rows } = await tx.query(
          `UPDATE live_sports_sessions
           SET status = $1,
               started_at = CASE WHEN $1 = 'LIVE' AND started_at IS NULL THEN NOW() ELSE started_at END,
               ended_at = CASE WHEN $1 = 'FINISHED' THEN NOW() ELSE ended_at END,
               updated_at = NOW()
           WHERE id = $2 RETURNING *`,
          [status, id]
        );
        return rows[0];
      });
      res.json({ item: updated });
    } catch (err) {
      next(err);
    }
  });

  router.get('/sports/live-sessions/:id/events', requireActiveUser, async (req, res, next) => {
    try {
      const { rows } = await db.query(
        'SELECT * FROM live_sports_events WHERE session_id = $1 ORDER BY created_at DESC LIMIT 200',
        [String(req.params.id)]
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/sports/live-sessions/:id/events', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const sessionId = String(req.params.id);
      const schema = z.object({
        minute: z.number().int().min(0).max(200).optional(),
        eventType: z.string().trim().min(1).max(60),
        teamSide: z.enum(['HOME', 'AWAY', 'NEUTRAL']).optional(),
        playerUid: z.string().trim().max(128).optional().nullable(),
        playerName: z.string().trim().max(120).optional(),
        detail: z.string().trim().max(300).optional(),
      });
      const d = schema.parse(req.body);
      const created = await db.transaction(async (tx) => {
        const { rows: existing } = await tx.query<{ group_id: string | null; created_by_uid: string }>(
          'SELECT group_id, created_by_uid FROM live_sports_sessions WHERE id = $1 FOR UPDATE',
          [sessionId]
        );
        if (!existing[0]) throw Errors.notFound('Sesión en vivo no encontrada.');
        if (req.userCtx!.role === 'TEACHER') {
          if (existing[0].created_by_uid !== req.userCtx!.uid) {
            if (!existing[0].group_id) {
              throw Errors.forbidden('LIVE_SESSION_OWNERSHIP_REQUIRED', 'Solo puedes registrar eventos en tus sesiones en vivo.');
            }
            await assertTeacherOwnsGroup(tx, req.userCtx!.uid, existing[0].group_id);
          }
          if (d.playerUid) {
            await assertTeacherCanAccessStudent(tx, req.userCtx!.uid, d.playerUid);
          }
        }
        const { rows } = await tx.query(
          `INSERT INTO live_sports_events (id, session_id, minute, event_type, team_side, player_uid, player_name, detail, created_by_uid)
           VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9) RETURNING *`,
          [newId('lev'), sessionId, d.minute ?? 0, d.eventType, d.teamSide || 'HOME', d.playerUid || null, d.playerName || '', d.detail || '', req.userCtx!.uid]
        );
        return rows[0];
      });
      res.status(201).json({ item: created });
    } catch (err) {
      next(err);
    }
  });

  router.post('/sports/rankings', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const schema = z.object({
        season: z.string().trim().min(2).max(40),
        disciplineId: z.string().trim().max(80).optional().nullable(),
        studentUid: z.string().trim().min(3).max(128),
        points: z.number().int().min(0).max(100000).optional(),
        matchesPlayed: z.number().int().min(0).max(1000).optional(),
        goalsOrScores: z.number().int().min(0).max(10000).optional(),
        assists: z.number().int().min(0).max(10000).optional(),
        rankPosition: z.number().int().min(1).max(1000).optional(),
      });
      const d = schema.parse(req.body);
      if (req.userCtx!.role === 'TEACHER') {
        await assertTeacherCanAccessStudent(db, req.userCtx!.uid, d.studentUid);
      }
      const id = newId('rnk');
      const { rows } = await db.query(
        `INSERT INTO player_rankings (id, season, discipline_id, student_uid, points, matches_played, goals_or_scores, assists, rank_position)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
         ON CONFLICT (season, discipline_id, student_uid) DO UPDATE SET
           points = EXCLUDED.points, matches_played = EXCLUDED.matches_played,
           goals_or_scores = EXCLUDED.goals_or_scores, assists = EXCLUDED.assists, rank_position = EXCLUDED.rank_position, updated_at = NOW()
         RETURNING *`,
        [id, d.season, d.disciplineId || null, d.studentUid, d.points ?? 0, d.matchesPlayed ?? 0, d.goalsOrScores ?? 0, d.assists ?? 0, d.rankPosition ?? 1]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.post('/sports/tops/recompute', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const schema = z.object({
        periodKey: z.string().trim().min(2).max(40),
        entries: z.array(z.object({
          studentUid: z.string().trim().min(2).max(128),
          studentName: z.string().trim().min(2).max(140),
          disciplineId: z.string().trim().max(80).optional().nullable(),
          metricValue: z.number().min(0),
          rankPosition: z.number().int().min(1),
        })).max(200),
      });
      const d = schema.parse(req.body);
      await db.transaction(async (tx) => {
        await tx.query('DELETE FROM sports_tops_entries WHERE period_key = $1', [d.periodKey]);
        for (const e of d.entries) {
          await tx.query(
            `INSERT INTO sports_tops_entries (id, period_key, discipline_id, student_uid, student_name, metric_label, metric_value, rank_position, published)
             VALUES ($1, $2, $3, $4, $5, 'Puntos', $6, $7, TRUE)`,
            [newId('top'), d.periodKey, e.disciplineId || null, e.studentUid, e.studentName, e.metricValue, e.rankPosition]
          );
        }
      });
      res.status(201).json({ count: d.entries.length });
    } catch (err) {
      next(err);
    }
  });

  router.post('/sports/achievements', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const schema = z.object({
        studentUid: z.string().trim().min(3).max(128),
        title: z.string().trim().min(2).max(160),
        description: z.string().trim().max(400).optional(),
        badgeCode: z.string().trim().max(40).optional(),
        points: z.number().int().min(0).max(1000).optional(),
      });
      const d = schema.parse(req.body);
      if (req.userCtx!.role === 'TEACHER') {
        await assertTeacherCanAccessStudent(db, req.userCtx!.uid, d.studentUid);
      }
      const { rows } = await db.query(
        `INSERT INTO student_achievements (id, student_uid, title, description, badge_code, points, awarded_by_uid)
         VALUES ($1, $2, $3, $4, $5, $6, $7) RETURNING *`,
        [newId('ach'), d.studentUid, d.title, d.description || '', d.badgeCode || 'MEDAL', d.points ?? 10, req.userCtx!.uid]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.post('/sports/tournaments', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const schema = z.object({
        id: z.string().trim().max(80).optional(),
        name: z.string().trim().min(2).max(160),
        disciplineId: z.string().trim().max(80).optional().nullable(),
        categoryId: z.string().trim().max(80).optional().nullable(),
        startDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
        endDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional().nullable(),
        location: z.string().trim().max(160).optional(),
        status: z.enum(['UPCOMING', 'ACTIVE', 'FINISHED', 'CANCELLED']).optional(),
        publicVisible: z.boolean().optional(),
      });
      const d = schema.parse(req.body);
      const id = d.id || newId('trn');
      const { rows } = await db.query(
        `INSERT INTO tournaments (id, name, discipline_id, category_id, start_date, end_date, location, status, public_visible, created_by_uid)
         VALUES ($1, $2, $3, $4, $5::date, $6::date, $7, $8, $9, $10)
         ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, location = EXCLUDED.location, status = EXCLUDED.status, public_visible = EXCLUDED.public_visible
         RETURNING *`,
        [id, d.name, d.disciplineId || null, d.categoryId || null, d.startDate, d.endDate || null, d.location || '', d.status || 'UPCOMING', d.publicVisible ?? true, req.userCtx!.uid]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.post('/sports/tournaments/:id/teams', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const tournamentId = String(req.params.id);
      const schema = z.object({
        name: z.string().trim().min(2).max(120),
        groupId: z.string().trim().max(80).optional().nullable(),
        coachName: z.string().trim().max(120).optional(),
      });
      const d = schema.parse(req.body);
      if (req.userCtx!.role === 'TEACHER') {
        if (!d.groupId) {
          throw Errors.forbidden('GROUP_OWNERSHIP_REQUIRED', 'Debes especificar uno de tus grupos asignados.');
        }
        await assertTeacherOwnsGroup(db, req.userCtx!.uid, d.groupId);
      }
      const { rows } = await db.query(
        `INSERT INTO tournament_teams (id, tournament_id, name, group_id, coach_name)
         VALUES ($1, $2, $3, $4, $5) RETURNING *`,
        [newId('tte'), tournamentId, d.name, d.groupId || null, d.coachName || '']
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.delete('/sports/tournament-teams/:teamId', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      await db.query('DELETE FROM tournament_teams WHERE id = $1', [String(req.params.teamId)]);
      res.json({ deleted: true });
    } catch (err) {
      next(err);
    }
  });

  router.post('/sports/tournament-matches/batch', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const itemSchema = z.object({
        tournamentId: z.string().trim().min(2).max(80),
        homeTeamId: z.string().trim().min(2).max(80),
        awayTeamId: z.string().trim().min(2).max(80),
        matchDate: z.string().trim().min(10),
        venue: z.string().trim().max(160).optional(),
      });
      const matches = z.array(itemSchema).max(200).parse(req.body?.matches || []);
      let created = 0;
      await db.transaction(async (tx) => {
        for (const m of matches) {
          await tx.query(
            `INSERT INTO tournament_matches (id, tournament_id, home_team_id, away_team_id, match_date, venue)
             VALUES ($1, $2, $3, $4, $5::timestamptz, $6)`,
            [newId('tm'), m.tournamentId, m.homeTeamId, m.awayTeamId, m.matchDate, m.venue || '']
          );
          created++;
        }
      });
      res.status(201).json({ created });
    } catch (err) {
      next(err);
    }
  });

  router.post('/sports/call-ups', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const schema = z.object({
        id: z.string().trim().max(80).optional(),
        matchId: z.string().trim().max(80).optional().nullable(),
        groupId: z.string().trim().min(2).max(80),
        title: z.string().trim().min(2).max(160),
        eventDate: z.string().trim().min(10),
        location: z.string().trim().max(160).optional(),
        playerUids: z.array(z.string().trim()).max(50).optional(),
      });
      const d = schema.parse(req.body);
      const id = d.id || newId('cup');
      const item = await db.transaction(async (tx) => {
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(tx, req.userCtx!.uid, d.groupId);
          if (d.id) {
            const { rows: prev } = await tx.query<{ group_id: string }>(
              'SELECT group_id FROM team_call_ups WHERE id = $1 FOR UPDATE',
              [d.id]
            );
            if (prev[0] && prev[0].group_id !== d.groupId) {
              throw Errors.forbidden('GROUP_OWNERSHIP_REQUIRED', 'No puedes sobrescribir convocatorias de otro grupo.');
            }
            if (prev[0]) {
              await assertTeacherOwnsGroup(tx, req.userCtx!.uid, prev[0].group_id);
            }
          }
        }
        const { rows } = await tx.query(
          `INSERT INTO team_call_ups (id, match_id, group_id, title, event_date, location, player_uids, created_by_uid)
           VALUES ($1, $2, $3, $4, $5::timestamptz, $6, $7::jsonb, $8)
           ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, location = EXCLUDED.location, player_uids = EXCLUDED.player_uids
           RETURNING *`,
          [id, d.matchId || null, d.groupId, d.title, d.eventDate, d.location || '', JSON.stringify(d.playerUids || []), req.userCtx!.uid]
        );
        return rows[0];
      });
      res.status(201).json({ item });
    } catch (err) {
      next(err);
    }
  });

  router.post('/sports/lineups', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const schema = z.object({
        id: z.string().trim().max(80).optional(),
        callUpId: z.string().trim().max(80).optional().nullable(),
        groupId: z.string().trim().min(2).max(80),
        formation: z.string().trim().max(40).optional(),
        starters: z.array(z.unknown()).optional(),
        substitutes: z.array(z.unknown()).optional(),
        notes: z.string().trim().max(500).optional(),
      });
      const d = schema.parse(req.body);
      const id = d.id || newId('lnp');
      const item = await db.transaction(async (tx) => {
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(tx, req.userCtx!.uid, d.groupId);
          if (d.id) {
            const { rows: prev } = await tx.query<{ group_id: string }>(
              'SELECT group_id FROM team_lineups WHERE id = $1 FOR UPDATE',
              [d.id]
            );
            if (prev[0] && prev[0].group_id !== d.groupId) {
              throw Errors.forbidden('GROUP_OWNERSHIP_REQUIRED', 'No puedes sobrescribir alineaciones de otro grupo.');
            }
            if (prev[0]) {
              await assertTeacherOwnsGroup(tx, req.userCtx!.uid, prev[0].group_id);
            }
          }
        }
        const { rows } = await tx.query(
          `INSERT INTO team_lineups (id, call_up_id, group_id, formation, starters_json, substitutes_json, notes, created_by_uid)
           VALUES ($1, $2, $3, $4, $5::jsonb, $6::jsonb, $7, $8)
           ON CONFLICT (id) DO UPDATE SET formation = EXCLUDED.formation, starters_json = EXCLUDED.starters_json,
             substitutes_json = EXCLUDED.substitutes_json, notes = EXCLUDED.notes, updated_at = NOW()
           RETURNING *`,
          [id, d.callUpId || null, d.groupId, d.formation || '4-3-3', JSON.stringify(d.starters || []), JSON.stringify(d.substitutes || []), d.notes || '', req.userCtx!.uid]
        );
        return rows[0];
      });
      res.status(201).json({ item });
    } catch (err) {
      next(err);
    }
  });

  router.delete('/sports/lineups/:id', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const id = String(req.params.id);
      await db.transaction(async (tx) => {
        const { rows: existing } = await tx.query<{ group_id: string }>(
          'SELECT group_id FROM team_lineups WHERE id = $1 FOR UPDATE',
          [id]
        );
        if (!existing[0]) throw Errors.notFound('Alineación no encontrada.');
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(tx, req.userCtx!.uid, existing[0].group_id);
        }
        await tx.query('DELETE FROM team_lineups WHERE id = $1', [id]);
      });
      res.json({ deleted: true });
    } catch (err) {
      next(err);
    }
  });

  router.post('/sports/challenges', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const schema = z.object({
        id: z.string().trim().max(80).optional(),
        title: z.string().trim().min(2).max(160),
        description: z.string().trim().max(500).optional(),
        disciplineId: z.string().trim().max(80).optional().nullable(),
        pointsReward: z.number().int().min(0).max(5000).optional(),
      });
      const d = schema.parse(req.body);
      const id = d.id || newId('chl');
      const { rows } = await db.query(
        `INSERT INTO academy_challenges (id, title, description, discipline_id, points_reward, created_by_uid)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, description = EXCLUDED.description
         RETURNING *`,
        [id, d.title, d.description || '', d.disciplineId || null, d.pointsReward ?? 25, req.userCtx!.uid]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.get('/sports/challenges/participations', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM challenge_participations ORDER BY updated_at DESC LIMIT 200');
        return res.json({ items: rows });
      }
      if (ctx.role === 'TEACHER') {
        const { rows } = await db.query(
          `SELECT cp.* FROM challenge_participations cp
           INNER JOIN student_profiles sp ON sp.uid = cp.student_uid
           INNER JOIN training_groups tg ON tg.id = sp.group_id
           WHERE tg.teacher_uid = $1
           ORDER BY cp.updated_at DESC LIMIT 200`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query(
          'SELECT * FROM challenge_participations WHERE student_uid = $1 ORDER BY updated_at DESC LIMIT 100',
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      throw Errors.forbidden();
    } catch (err) {
      next(err);
    }
  });

  router.patch('/sports/challenges/:id/progress', requireActiveUser, async (req, res, next) => {
    try {
      const challengeId = String(req.params.id);
      const schema = z.object({
        status: z.enum(['JOINED', 'SUBMITTED', 'VERIFIED', 'REJECTED']).optional(),
        note: z.string().trim().max(300).optional(),
        studentUid: z.string().trim().min(2).max(128).optional(),
      });
      const parsed = schema.safeParse(req.body ?? {});
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'Progreso de reto inválido.', parsed.error.flatten());
      }
      const ctx = req.userCtx!;
      const status = parsed.data.status ?? 'SUBMITTED';
      const note = parsed.data.note ?? '';
      const isVerifierRole = isAdminRole(ctx.role) || ctx.role === 'TEACHER';

      if (ctx.role === 'STUDENT') {
        if (parsed.data.studentUid && parsed.data.studentUid !== ctx.uid) {
          throw Errors.forbidden('CROSS_STUDENT_DENIED', 'No puedes modificar el progreso de otro estudiante.');
        }
        if (status === 'VERIFIED' || status === 'REJECTED') {
          throw Errors.forbidden('CHALLENGE_SELF_VERIFY_FORBIDDEN', 'Los estudiantes no pueden autoverificar ni rechazar retos.');
        }
        const { rows } = await db.query(
          `INSERT INTO challenge_participations (id, challenge_id, student_uid, status, evidence_note)
           VALUES ($1, $2, $3, $4, $5)
           ON CONFLICT (challenge_id, student_uid) DO UPDATE
             SET status = CASE WHEN challenge_participations.status = 'VERIFIED' THEN 'VERIFIED' ELSE EXCLUDED.status END,
                 evidence_note = EXCLUDED.evidence_note,
                 updated_at = NOW()
           RETURNING *`,
          [newId('chp'), challengeId, ctx.uid, status, note]
        );
        return res.json({ item: rows[0] });
      }

      if (!isVerifierRole) {
        throw Errors.forbidden('ROLE_FORBIDDEN', 'Rol no autorizado para actualizar progreso de retos.');
      }

      const targetStudentUid = parsed.data.studentUid || '';
      if (!targetStudentUid) {
        throw Errors.badRequest('VALIDATION_ERROR', 'Debes indicar studentUid para revisar un reto.');
      }
      const item = await db.transaction(async (tx) => {
        if (ctx.role === 'TEACHER') {
          await assertTeacherCanAccessStudent(tx, ctx.uid, targetStudentUid);
        }
        const { rows: existing } = await tx.query<{ id: string; status: string }>(
          'SELECT id, status FROM challenge_participations WHERE challenge_id = $1 AND student_uid = $2 FOR UPDATE',
          [challengeId, targetStudentUid]
        );
        if (!existing[0]) {
          throw Errors.notFound('Participación en el reto no encontrada.');
        }
        const { rows } = await tx.query(
          `UPDATE challenge_participations
           SET status = $1,
               evidence_note = CASE WHEN $2 <> '' THEN $2 ELSE evidence_note END,
               verified_by_uid = $3,
               updated_at = NOW()
           WHERE challenge_id = $4 AND student_uid = $5
           RETURNING *`,
          [status, note, ctx.uid, challengeId, targetStudentUid]
        );
        await recordAuditLog(tx, {
          actorUid: ctx.uid,
          actorEmail: ctx.email,
          actorRole: ctx.role,
          action: 'CHALLENGE_PARTICIPATION_REVIEWED',
          entityType: 'CHALLENGE_PARTICIPATION',
          entityId: existing[0].id,
          previousSummary: `status=${existing[0].status}`,
          newSummary: `student=${targetStudentUid} status=${status}`,
          correlationId: req.correlationId,
        });
        return rows[0];
      });
      res.json({ item });
    } catch (err) {
      next(err);
    }
  });

  router.post('/sports/sports-tv', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const schema = z.object({
        id: z.string().trim().max(80).optional(),
        title: z.string().trim().min(2).max(160),
        description: z.string().trim().max(500).optional(),
        videoUrl: z.string().trim().url().max(400),
        thumbnailUrl: z.string().trim().max(400).optional(),
        disciplineId: z.string().trim().max(80).optional().nullable(),
        publicVisible: z.boolean().optional(),
      });
      const d = schema.parse(req.body);
      const id = d.id || newId('stv');
      const { rows } = await db.query(
        `INSERT INTO sports_tv_items (id, title, description, video_url, thumbnail_url, discipline_id, public_visible, created_by_uid)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
         ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, description = EXCLUDED.description, video_url = EXCLUDED.video_url, public_visible = EXCLUDED.public_visible
         RETURNING *`,
        [id, d.title, d.description || '', d.videoUrl, d.thumbnailUrl || '', d.disciplineId || null, d.publicVisible ?? true, req.userCtx!.uid]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  // ---------------- NOTIFICATIONS EXTRA & INSTITUTIONAL MODERATION ----------------
  router.get('/notifications/announcements/:id/versions', requireActiveUser, async (req, res, next) => {
    try {
      const announcementId = String(req.params.id);
      const ctx = req.userCtx!;
      const { rows: annRows } = await db.query<{ audience_role: string; group_id: string }>(
        'SELECT audience_role, group_id FROM announcements WHERE id = $1',
        [announcementId]
      );
      const ann = annRows[0];
      if (!ann) throw Errors.notFound('Comunicado no encontrado.');
      if (!isAdminRole(ctx.role)) {
        const audienceAllowed = ann.audience_role === 'ALL' || ann.audience_role === ctx.role;
        if (!audienceAllowed) {
          throw Errors.forbidden('ANNOUNCEMENT_AUDIENCE_DENIED', 'No tienes acceso a las versiones de este comunicado.');
        }
        if (ann.group_id) {
          if (ctx.role === 'TEACHER') {
            await assertTeacherOwnsGroup(db, ctx.uid, ann.group_id);
          } else if (ctx.role === 'STUDENT') {
            const { rows: stuGrp } = await db.query<{ group_id: string | null }>(
              'SELECT group_id FROM student_profiles WHERE uid = $1',
              [ctx.uid]
            );
            if (stuGrp[0]?.group_id !== ann.group_id) {
              throw Errors.forbidden('ANNOUNCEMENT_AUDIENCE_DENIED', 'No perteneces al grupo destinatario de este comunicado.');
            }
          }
        }
      }
      const { rows } = await db.query(
        'SELECT * FROM announcement_versions WHERE announcement_id = $1 ORDER BY version DESC LIMIT 50',
        [announcementId]
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/notifications/announcements/:id/versions', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const id = String(req.params.id);
      const schema = z.object({ title: z.string().trim().min(2).max(160), body: z.string().trim().min(2).max(4000) });
      const d = schema.parse(req.body);
      const nextVersion = await db.transaction(async (tx) => {
        const { rows } = await tx.query<{ version: number }>('SELECT version FROM announcements WHERE id = $1 FOR UPDATE', [id]);
        if (!rows[0]) throw Errors.notFound('Comunicado no encontrado.');
        const ver = rows[0].version + 1;
        await tx.query('UPDATE announcements SET title = $1, body = $2, version = $3, updated_at = NOW() WHERE id = $4', [d.title, d.body, ver, id]);
        await tx.query(
          'INSERT INTO announcement_versions (id, announcement_id, version, title, body, edited_by_uid) VALUES ($1, $2, $3, $4, $5, $6)',
          [newId('av'), id, ver, d.title, d.body, req.userCtx!.uid]
        );
        return ver;
      });
      res.status(201).json({ version: nextVersion });
    } catch (err) {
      next(err);
    }
  });

  router.post('/notifications/dispatch', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'), async (req, res, next) => {
    try {
      const schema = z.object({
        targetUids: z.array(z.string().trim().min(2)).max(500),
        category: z.string().trim().max(40).optional(),
        title: z.string().trim().min(2).max(160),
        body: z.string().trim().min(2).max(500),
        referenceType: z.string().trim().max(60).optional(),
        referenceId: z.string().trim().max(80).optional(),
      });
      const d = schema.parse(req.body);
      let queued = 0;
      await db.transaction(async (tx) => {
        if (req.userCtx!.role === 'TEACHER') {
          for (const uid of d.targetUids) {
            await assertTeacherCanAccessStudent(tx, req.userCtx!.uid, uid);
          }
        }
        for (const uid of d.targetUids) {
          await tx.query(
            `INSERT INTO user_notifications (id, user_uid, category, title, body, reference_type, reference_id)
             VALUES ($1, $2, $3, $4, $5, $6, $7)`,
            [newId('un'), uid, d.category || 'GENERAL', d.title, d.body, d.referenceType || '', d.referenceId || '']
          );
          queued++;
        }
        await tx.query(
          `INSERT INTO notification_dispatch_logs (id, target_uid, channel, status, error_code)
           VALUES ($1, $2, 'IN_APP', 'SENT', $3)`,
          [newId('ndl'), d.targetUids.length === 1 ? d.targetUids[0]! : 'MULTI', `count=${queued}`]
        );
      });
      res.status(201).json({ delivered: queued });
    } catch (err) {
      next(err);
    }
  });

  router.get('/notifications/dispatch-logs', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM notification_dispatch_logs ORDER BY dispatched_at DESC LIMIT 200');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/institutional/documents', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const schema = z.object({
        id: z.string().trim().max(80).optional(),
        title: z.string().trim().min(2).max(160),
        category: z.string().trim().max(40).optional(),
        content: z.string().trim().max(8000).optional(),
        documentUrl: z.string().trim().max(400).optional(),
        version: z.string().trim().max(32).optional(),
        audience: z.string().trim().max(40).optional(),
        published: z.boolean().optional(),
      });
      const d = schema.parse(req.body);
      const id = d.id || newId('doc');
      const { rows } = await db.query(
        `INSERT INTO institutional_documents (id, title, category, content, document_url, version, audience, published, updated_by_uid)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
         ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, content = EXCLUDED.content, document_url = EXCLUDED.document_url,
           version = EXCLUDED.version, audience = EXCLUDED.audience, published = EXCLUDED.published, updated_by_uid = EXCLUDED.updated_by_uid, updated_at = NOW()
         RETURNING *`,
        [id, d.title, d.category || 'REGLAMENTO', d.content || '', d.documentUrl || '', d.version || '1.0', d.audience || 'ALL', d.published ?? true, req.userCtx!.uid]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/institutional/student-requests/:id', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const status = z.enum(['PENDING', 'IN_REVIEW', 'APPROVED', 'REJECTED']).parse(req.body?.status);
      const notes = String(req.body?.responseNotes || '').slice(0, 500);
      const { rows } = await db.query(
        `UPDATE student_requests SET status = $1, response_notes = $2, handled_by_uid = $3, handled_at = NOW()
         WHERE id = $4 RETURNING *`,
        [status, notes, req.userCtx!.uid, String(req.params.id)]
      );
      if (!rows[0]) throw Errors.notFound('Solicitud no encontrada.');
      res.json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.post('/institutional/reviews', requireActiveUser, async (req, res, next) => {
    try {
      const schema = z.object({ rating: z.number().int().min(1).max(5), comment: z.string().trim().min(3).max(1000) });
      const d = schema.parse(req.body);
      const { rows } = await db.query(
        `INSERT INTO reviews (id, author_uid, author_name, rating, comment, published)
         VALUES ($1, $2, $3, $4, $5, FALSE) RETURNING *`,
        [newId('rev'), req.userCtx!.uid, req.userCtx!.displayName || req.userCtx!.email, d.rating, d.comment]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/institutional/reviews/:id', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const published = Boolean(req.body?.published);
      const { rows } = await db.query('UPDATE reviews SET published = $1 WHERE id = $2 RETURNING *', [published, String(req.params.id)]);
      if (!rows[0]) throw Errors.notFound('Reseña no encontrada.');
      res.json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/institutional/complaints/:id', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const status = z.enum(['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED']).parse(req.body?.status);
      const notes = String(req.body?.resolutionNotes || '').slice(0, 1000);
      const { rows } = await db.query(
        `UPDATE complaints SET status = $1, resolution_notes = $2, resolved_by_uid = $3, resolved_at = NOW()
         WHERE id = $4 RETURNING *`,
        [status, notes, req.userCtx!.uid, String(req.params.id)]
      );
      if (!rows[0]) throw Errors.notFound('Reclamo no encontrado.');
      res.json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/institutional/privacy-requests/:id', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const status = z.enum(['PENDING', 'PROCESSING', 'COMPLETED', 'REJECTED']).parse(req.body?.status);
      const { rows } = await db.query(
        `UPDATE privacy_requests SET status = $1, handled_by_uid = $2, handled_at = NOW()
         WHERE id = $3 RETURNING *`,
        [status, req.userCtx!.uid, String(req.params.id)]
      );
      if (!rows[0]) throw Errors.notFound('Solicitud de privacidad no encontrada.');
      res.json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
