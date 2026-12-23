import crypto from 'node:crypto';
import { Router, type RequestHandler } from 'express';
import { z } from 'zod';
import type { DbClient } from '../db/pool.js';
import type { EnvConfig } from '../config.js';
import { Errors } from '../errors.js';
import { recordAuditLog } from '../audit/auditService.js';
import {
  activeGuardianConsentExistsSql,
  assertStudentScopeAccess,
  assertTeacherOwnsGroup,
  isAdminRole,
  isParentPortalEnabled,
  newId,
} from '../auth/ownership.js';
import { requireRoles } from '../middleware/authMiddleware.js';

const createSessionSchema = z.object({
  groupId: z.string().trim().min(2).max(80),
  facilityId: z.string().trim().max(80).optional().nullable(),
  sessionDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
  startTime: z.string().regex(/^\d{2}:\d{2}$/),
  endTime: z.string().regex(/^\d{2}:\d{2}$/),
  topic: z.string().trim().max(200).optional(),
});

const cancelSessionSchema = z.object({
  reason: z.string().trim().min(3).max(300),
});

const changeRequestSchema = z.object({
  sessionId: z.string().trim().min(2).max(80),
  requestedDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
  requestedStartTime: z.string().regex(/^\d{2}:\d{2}$/).optional(),
  reason: z.string().trim().min(3).max(300),
});

const manualAttendanceSchema = z.object({
  sessionId: z.string().trim().min(2).max(80),
  studentUid: z.string().trim().min(3).max(128),
  status: z.enum(['PRESENT', 'LATE', 'ABSENT', 'EXCUSED']),
  notes: z.string().trim().max(240).optional(),
});

const issueQrSchema = z.object({
  sessionId: z.string().trim().min(2).max(80),
  ttlMinutes: z.number().int().min(1).max(180).optional(),
});

const qrCheckinSchema = z.object({
  tokenId: z.string().trim().min(4).max(80),
  sessionId: z.string().trim().min(2).max(80),
  nonce: z.string().trim().min(8).max(128),
  signature: z.string().trim().min(16).max(256),
});

function signQrPayload(secret: string, tokenId: string, sessionId: string, groupId: string, nonce: string): string {
  return crypto
    .createHmac('sha256', secret)
    .update(`${tokenId}:${sessionId}:${groupId}:${nonce}`)
    .digest('hex');
}

export function createSchedulesAttendanceRoutes(
  db: DbClient,
  config: EnvConfig,
  requireActiveUser: RequestHandler
): Router {
  const router = Router();

  router.get('/schedules/sessions', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM class_sessions ORDER BY session_date DESC, start_time ASC LIMIT 300');
        return res.json({ items: rows });
      }
      if (ctx.role === 'TEACHER') {
        const { rows } = await db.query(
          `SELECT cs.* FROM class_sessions cs
           INNER JOIN training_groups tg ON tg.id = cs.group_id
           WHERE tg.teacher_uid = $1 ORDER BY cs.session_date DESC, cs.start_time ASC LIMIT 200`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query(
          `SELECT cs.* FROM class_sessions cs
           INNER JOIN student_profiles sp ON sp.group_id = cs.group_id
           WHERE sp.uid = $1 ORDER BY cs.session_date DESC, cs.start_time ASC LIMIT 200`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      if (ctx.role === 'PARENT') {
        if (!(await isParentPortalEnabled(db))) {
          throw Errors.serviceDisabled('PARENT_PORTAL_DISABLED', 'El portal para padres está deshabilitado.');
        }
        const { rows } = await db.query(
          `SELECT DISTINCT cs.* FROM class_sessions cs
           INNER JOIN student_profiles sp ON sp.group_id = cs.group_id
           INNER JOIN guardian_links gl ON gl.student_uid = sp.uid
           WHERE gl.parent_uid = $1
             AND gl.status = 'ACTIVE'
             AND ${activeGuardianConsentExistsSql('gl.parent_uid', 'gl.student_uid')}
           ORDER BY cs.session_date DESC, cs.start_time ASC LIMIT 200`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      throw Errors.forbidden();
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/schedules/sessions',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (req, res, next) => {
      try {
        const parsed = createSessionSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Sesión inválida.', parsed.error.flatten());
        const d = parsed.data;
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(db, req.userCtx!.uid, d.groupId);
        }
        const { rows: gRows } = await db.query<{ teacher_uid: string | null; facility_id: string | null }>(
          'SELECT teacher_uid, facility_id FROM training_groups WHERE id = $1',
          [d.groupId]
        );
        const group = gRows[0];
        if (!group) throw Errors.notFound('Grupo no encontrado.');
        const id = newId('ses');
        const { rows } = await db.query(
          `INSERT INTO class_sessions (id, group_id, facility_id, teacher_uid, session_date, start_time, end_time, topic)
           VALUES ($1, $2, $3, $4, $5::date, $6, $7, $8) RETURNING *`,
          [id, d.groupId, d.facilityId ?? group.facility_id, group.teacher_uid, d.sessionDate, d.startTime, d.endTime, d.topic || '']
        );
        res.status(201).json({ item: rows[0] });
      } catch (err) {
        next(err);
      }
    }
  );

  // Atomic session cancellation revoking any active QR tokens for that session
  router.post(
    '/schedules/sessions/:sessionId/cancel',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (req, res, next) => {
      try {
        const sessionId = String(req.params.sessionId);
        const parsed = cancelSessionSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Motivo de cancelación requerido.');

        const updated = await db.transaction(async (tx) => {
          const { rows } = await tx.query<{ id: string; group_id: string; status: string }>(
            'SELECT id, group_id, status FROM class_sessions WHERE id = $1 FOR UPDATE',
            [sessionId]
          );
          const session = rows[0];
          if (!session) throw Errors.notFound('Sesión de clase no encontrada.');
          if (req.userCtx!.role === 'TEACHER') {
            await assertTeacherOwnsGroup(tx, req.userCtx!.uid, session.group_id);
          }
          const { rows: uRows } = await tx.query(
            `UPDATE class_sessions SET status = 'CANCELLED', cancellation_reason = $1, updated_at = NOW()
             WHERE id = $2 RETURNING *`,
            [parsed.data.reason, sessionId]
          );
          await tx.query('UPDATE attendance_qr_tokens SET revoked = TRUE WHERE session_id = $1', [sessionId]);
          await recordAuditLog(tx, {
            actorUid: req.userCtx!.uid,
            actorEmail: req.userCtx!.email,
            actorRole: req.userCtx!.role,
            action: 'CLASS_SESSION_CANCELLED',
            entityType: 'CLASS_SESSION',
            entityId: sessionId,
            previousSummary: `status=${session.status}`,
            newSummary: `status=CANCELLED reason=${parsed.data.reason}`,
            correlationId: req.correlationId,
          });
          return uRows[0];
        });
        res.json({ item: updated });
      } catch (err) {
        next(err);
      }
    }
  );

  router.post(
    '/schedules/change-requests',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (req, res, next) => {
      try {
        const parsed = changeRequestSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Solicitud inválida.');
        const d = parsed.data;
        const { rows: sRows } = await db.query<{ group_id: string }>('SELECT group_id FROM class_sessions WHERE id = $1', [
          d.sessionId,
        ]);
        const ses = sRows[0];
        if (!ses) throw Errors.notFound('Sesión no encontrada.');
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(db, req.userCtx!.uid, ses.group_id);
        }
        const id = newId('scr');
        const { rows } = await db.query(
          `INSERT INTO schedule_change_requests (
             id, session_id, group_id, requested_by_uid, requested_date, requested_start_time, reason
           ) VALUES ($1, $2, $3, $4, $5::date, $6, $7) RETURNING *`,
          [id, d.sessionId, ses.group_id, req.userCtx!.uid, d.requestedDate || null, d.requestedStartTime || '', d.reason]
        );
        res.status(201).json({ item: rows[0] });
      } catch (err) {
        next(err);
      }
    }
  );

  // Scoped attendance history
  router.get('/attendance/records', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      const studentUid = typeof req.query.studentUid === 'string' ? req.query.studentUid.trim() : '';
      if (studentUid) {
        await assertStudentScopeAccess(db, ctx, studentUid, { allowTeacher: true, parentScope: 'ATTENDANCE' });
        const { rows } = await db.query(
          'SELECT * FROM attendance_records WHERE student_uid = $1 ORDER BY recorded_at DESC LIMIT 200',
          [studentUid]
        );
        return res.json({ items: rows });
      }
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM attendance_records ORDER BY recorded_at DESC LIMIT 300');
        return res.json({ items: rows });
      }
      if (ctx.role === 'TEACHER') {
        const { rows } = await db.query(
          `SELECT ar.* FROM attendance_records ar
           INNER JOIN training_groups tg ON tg.id = ar.group_id
           WHERE tg.teacher_uid = $1 ORDER BY ar.recorded_at DESC LIMIT 300`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query(
          'SELECT * FROM attendance_records WHERE student_uid = $1 ORDER BY recorded_at DESC LIMIT 200',
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      if (ctx.role === 'PARENT') {
        if (!(await isParentPortalEnabled(db))) {
          throw Errors.serviceDisabled('PARENT_PORTAL_DISABLED', 'El portal para padres está deshabilitado.');
        }
        const { rows } = await db.query(
          `SELECT ar.* FROM attendance_records ar
           INNER JOIN guardian_links gl ON gl.student_uid = ar.student_uid
           WHERE gl.parent_uid = $1
             AND gl.status = 'ACTIVE'
             AND gl.can_view_attendance = TRUE
             AND ${activeGuardianConsentExistsSql('gl.parent_uid', 'gl.student_uid')}
           ORDER BY ar.recorded_at DESC LIMIT 200`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      throw Errors.forbidden();
    } catch (err) {
      next(err);
    }
  });

  // Manual attendance (ADMIN or assigned TEACHER only)
  router.post(
    '/attendance/records',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (req, res, next) => {
      try {
        const parsed = manualAttendanceSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Registro de asistencia inválido.');
        const d = parsed.data;
        const { rows: sesRows } = await db.query<{ group_id: string; status: string }>(
          'SELECT group_id, status FROM class_sessions WHERE id = $1',
          [d.sessionId]
        );
        const ses = sesRows[0];
        if (!ses) throw Errors.notFound('Sesión no encontrada.');
        if (ses.status === 'CANCELLED') {
          throw Errors.conflict('SESSION_CANCELLED', 'No se puede registrar asistencia en una sesión cancelada.');
        }
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(db, req.userCtx!.uid, ses.group_id);
        }
        const { rows: stuRows } = await db.query<{ group_id: string | null }>(
          'SELECT group_id FROM student_profiles WHERE uid = $1',
          [d.studentUid]
        );
        if (!stuRows[0]) throw Errors.notFound('Alumno no encontrado.');
        if (stuRows[0].group_id !== ses.group_id) {
          throw Errors.badRequest('STUDENT_GROUP_MISMATCH', 'El alumno no pertenece al grupo de la sesión.');
        }
        const id = newId('att');
        const { rows } = await db.query(
          `INSERT INTO attendance_records (id, session_id, group_id, student_uid, status, method, recorded_by_uid, notes)
           VALUES ($1, $2, $3, $4, $5, 'MANUAL', $6, $7)
           ON CONFLICT (session_id, student_uid) DO UPDATE SET
             status = EXCLUDED.status,
             recorded_by_uid = EXCLUDED.recorded_by_uid,
             notes = EXCLUDED.notes,
             updated_at = NOW()
           RETURNING *`,
          [id, d.sessionId, ses.group_id, d.studentUid, d.status, req.userCtx!.uid, d.notes || '']
        );
        res.status(201).json({ item: rows[0] });
      } catch (err) {
        next(err);
      }
    }
  );

  // Issue HMAC-signed short-lived QR attendance token
  router.post(
    '/attendance/qr-tokens',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (req, res, next) => {
      try {
        const parsed = issueQrSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Datos QR inválidos.');
        const { sessionId, ttlMinutes = 30 } = parsed.data;
        const { rows: sesRows } = await db.query<{ group_id: string; status: string }>(
          'SELECT group_id, status FROM class_sessions WHERE id = $1',
          [sessionId]
        );
        const ses = sesRows[0];
        if (!ses) throw Errors.notFound('Sesión no encontrada.');
        if (ses.status === 'CANCELLED') {
          throw Errors.conflict('SESSION_CANCELLED', 'No se puede emitir QR para sesión cancelada.');
        }
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(db, req.userCtx!.uid, ses.group_id);
        }
        const tokenId = newId('qrt');
        const nonce = crypto.randomBytes(16).toString('hex');
        const signature = signQrPayload(config.qrSigningSecret, tokenId, sessionId, ses.group_id, nonce);
        const expiresAt = new Date(Date.now() + ttlMinutes * 60_000).toISOString();

        await db.query(
          `INSERT INTO attendance_qr_tokens (token_id, session_id, group_id, issued_by_uid, nonce, signature, expires_at)
           VALUES ($1, $2, $3, $4, $5, $6, $7)`,
          [tokenId, sessionId, ses.group_id, req.userCtx!.uid, nonce, signature, expiresAt]
        );
        res.status(201).json({ tokenId, sessionId, groupId: ses.group_id, nonce, signature, expiresAt });
      } catch (err) {
        next(err);
      }
    }
  );

  // Student QR self check-in verified cryptographically on backend
  router.post('/attendance/qr-checkin', requireActiveUser, requireRoles('STUDENT'), async (req, res, next) => {
    try {
      const parsed = qrCheckinSchema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Código QR inválido.');
      const d = parsed.data;

      const record = await db.transaction(async (tx) => {
        const { rows: tokRows } = await tx.query<{
          token_id: string;
          session_id: string;
          group_id: string;
          nonce: string;
          signature: string;
          expires_at: string;
          revoked: boolean;
        }>('SELECT * FROM attendance_qr_tokens WHERE token_id = $1 FOR UPDATE', [d.tokenId]);
        const tok = tokRows[0];
        if (!tok || tok.revoked || tok.session_id !== d.sessionId || tok.nonce !== d.nonce) {
          throw Errors.forbidden('QR_INVALID', 'Código QR inválido o revocado.');
        }
        const expectedSig = signQrPayload(
          config.qrSigningSecret,
          tok.token_id,
          tok.session_id,
          tok.group_id,
          tok.nonce
        );
        if (
          d.signature.length !== expectedSig.length ||
          !crypto.timingSafeEqual(Buffer.from(d.signature), Buffer.from(expectedSig))
        ) {
          throw Errors.forbidden('QR_SIGNATURE_INVALID', 'Firma QR no válida.');
        }
        if (new Date(tok.expires_at).getTime() <= Date.now()) {
          throw Errors.forbidden('QR_EXPIRED', 'El código QR ha expirado.');
        }

        const { rows: stuRows } = await tx.query<{ group_id: string | null }>(
          'SELECT group_id FROM student_profiles WHERE uid = $1',
          [req.userCtx!.uid]
        );
        if (!stuRows[0] || stuRows[0].group_id !== tok.group_id) {
          throw Errors.forbidden('STUDENT_NOT_IN_GROUP', 'No estás inscrito en el grupo de esta sesión.');
        }

        const { rows: dup } = await tx.query(
          'SELECT id FROM attendance_records WHERE session_id = $1 AND student_uid = $2',
          [tok.session_id, req.userCtx!.uid]
        );
        if (dup[0]) {
          throw Errors.conflict('ALREADY_CHECKED_IN', 'Ya registraste tu asistencia para esta sesión.');
        }

        const id = newId('att');
        const { rows } = await tx.query(
          `INSERT INTO attendance_records (id, session_id, group_id, student_uid, status, method, qr_token_id, recorded_by_uid)
           VALUES ($1, $2, $3, $4, 'PRESENT', 'QR', $5, $4) RETURNING *`,
          [id, tok.session_id, tok.group_id, req.userCtx!.uid, tok.token_id]
        );
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'QR_CHECKIN_RECORDED',
          entityType: 'ATTENDANCE',
          entityId: id,
          newSummary: `session=${tok.session_id} token=${tok.token_id}`,
          correlationId: req.correlationId,
        });
        return rows[0];
      });

      res.status(201).json({ item: record });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
