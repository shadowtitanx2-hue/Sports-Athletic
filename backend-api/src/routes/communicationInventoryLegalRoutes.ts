import { Router, type RequestHandler } from 'express';
import { z } from 'zod';
import type { DbClient } from '../db/pool.js';
import type { PushDispatcher } from '../auth/firebaseAdmin.js';
import { Errors } from '../errors.js';
import { recordAuditLog } from '../audit/auditService.js';
import {
  assertStudentScopeAccess,
  isAdminRole,
  isParentPortalEnabled,
  newId,
  sha256Hex,
} from '../auth/ownership.js';
import { requireRoles } from '../middleware/authMiddleware.js';

const createAnnouncementSchema = z.object({
  title: z.string().trim().min(2).max(160),
  body: z.string().trim().min(2).max(4000),
  audienceRole: z.enum(['ALL', 'STUDENT', 'TEACHER', 'PARENT', 'ADMIN']).optional(),
  groupId: z.string().trim().max(80).optional(),
  disciplineId: z.string().trim().max(80).optional(),
  categoryId: z.string().trim().max(80).optional(),
  priority: z.enum(['LOW', 'NORMAL', 'HIGH', 'URGENT']).optional(),
  requireAcknowledgement: z.boolean().optional(),
  minReadSeconds: z.number().int().min(0).max(60).optional(),
});

const fcmTokenSchema = z.object({
  token: z.string().trim().min(10).max(512),
  deviceLabel: z.string().trim().max(120).optional(),
});

const createInventoryItemSchema = z.object({
  id: z.string().trim().min(2).max(80).optional(),
  name: z.string().trim().min(2).max(120),
  category: z.string().trim().max(60).optional(),
  facilityId: z.string().trim().max(80).optional().nullable(),
  totalQty: z.number().int().min(0).max(10000),
  condition: z.string().trim().max(40).optional(),
  minThreshold: z.number().int().min(0).max(1000).optional(),
});

const inventoryMovementSchema = z.object({
  itemId: z.string().trim().min(2).max(80),
  movementType: z.enum(['IN', 'OUT', 'LOAN', 'RETURN']),
  quantity: z.number().int().min(1).max(5000),
  borrowerUid: z.string().trim().max(128).optional(),
  notes: z.string().trim().max(300).optional(),
});

const studentRequestSchema = z.object({
  requestType: z.enum(['CONSTANCIA', 'PERMISO', 'CAMBIO_HORARIO', 'OTRO']),
  subject: z.string().trim().min(3).max(160),
  description: z.string().trim().min(5).max(2000),
});

const complaintSchema = z.object({
  category: z.enum(['RECLAMO', 'QUEJA', 'SUGERENCIA']),
  detail: z.string().trim().min(5).max(2000),
});

const privacyRequestSchema = z.object({
  requestType: z.enum(['EXPORT', 'CORRECTION', 'DELETION']),
  reason: z.string().trim().max(600).optional(),
});

export function createCommunicationInventoryLegalRoutes(
  db: DbClient,
  requireActiveUser: RequestHandler,
  pushDispatcher?: PushDispatcher
): Router {
  const router = Router();

  // ---------------- COMMUNICATION & NOTIFICATIONS ----------------
  router.get('/notifications/announcements', requireActiveUser, async (req, res, next) => {
    try {
      const { uid, role } = req.userCtx!;
      if (isAdminRole(role)) {
        const { rows } = await db.query(
          'SELECT * FROM announcements ORDER BY published_at DESC LIMIT 100'
        );
        res.json({ items: rows });
        return;
      }
      if (role === 'GUEST') {
        res.json({ items: [] });
        return;
      }
      if (role === 'TEACHER') {
        const { rows } = await db.query(
          `SELECT a.* FROM announcements a
           WHERE (a.audience_role = 'ALL' OR a.audience_role = 'TEACHER')
             AND (
               a.group_id = ''
               OR EXISTS (
                 SELECT 1 FROM training_groups tg
                 WHERE tg.id = a.group_id AND tg.teacher_uid = $1
               )
             )
           ORDER BY a.published_at DESC LIMIT 100`,
          [uid]
        );
        res.json({ items: rows });
        return;
      }
      if (role === 'STUDENT') {
        const { rows } = await db.query(
          `SELECT a.* FROM announcements a
           WHERE (a.audience_role = 'ALL' OR a.audience_role = 'STUDENT')
             AND (
               a.group_id = ''
               OR EXISTS (
                 SELECT 1 FROM student_profiles sp
                 WHERE sp.uid = $1 AND sp.group_id = a.group_id
               )
             )
           ORDER BY a.published_at DESC LIMIT 100`,
          [uid]
        );
        res.json({ items: rows });
        return;
      }
      if (role === 'PARENT') {
        if (!(await isParentPortalEnabled(db))) {
          res.json({ items: [] });
          return;
        }
        const { rows } = await db.query(
          `SELECT a.* FROM announcements a
           WHERE (a.audience_role = 'ALL' OR a.audience_role = 'PARENT')
             AND (
               a.group_id = ''
               OR EXISTS (
                 SELECT 1
                 FROM guardian_links gl
                 INNER JOIN guardian_consents gc
                   ON gc.parent_uid = gl.parent_uid
                  AND gc.student_uid = gl.student_uid
                  AND gc.accepted = TRUE
                  AND gc.revoked_at IS NULL
                 INNER JOIN student_profiles sp ON sp.uid = gl.student_uid
                 WHERE gl.parent_uid = $1
                   AND gl.status = 'ACTIVE'
                   AND sp.group_id = a.group_id
               )
             )
           ORDER BY a.published_at DESC LIMIT 100`,
          [uid]
        );
        res.json({ items: rows });
        return;
      }
      res.json({ items: [] });
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/notifications/announcements',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN'),
    async (req, res, next) => {
      try {
        const parsed = createAnnouncementSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Comunicado inválido.');
        const d = parsed.data;
        const id = newId('ann');
        const groupId = d.groupId?.trim() || '';
        const disciplineId = d.disciplineId?.trim() || '';
        const categoryId = d.categoryId?.trim() || '';

        const item = await db.transaction(async (tx) => {
          if (groupId) {
            const { rows: grpRows } = await tx.query<{ id: string }>(
              'SELECT id FROM training_groups WHERE id = $1',
              [groupId]
            );
            if (!grpRows[0]) throw Errors.notFound('Grupo no encontrado para el comunicado.');
          }

          const { rows } = await tx.query(
            `INSERT INTO announcements (
               id, title, body, audience_role, group_id, priority, require_acknowledgement, min_read_seconds, published_by_uid
             ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9) RETURNING *`,
            [
              id,
              d.title,
              d.body,
              d.audienceRole || 'ALL',
              groupId,
              d.priority || 'NORMAL',
              d.requireAcknowledgement ?? false,
              d.minReadSeconds ?? 5,
              req.userCtx!.uid,
            ]
          );
          await tx.query(
            `INSERT INTO announcement_versions (id, announcement_id, version, title, body, edited_by_uid)
             VALUES ($1, $2, 1, $3, $4, $5)`,
            [newId('av'), id, d.title, d.body, req.userCtx!.uid]
          );

          const audienceFilter = d.audienceRole && d.audienceRole !== 'ALL' ? d.audienceRole : null;
          const portalEnabled = await isParentPortalEnabled(tx);
          let recipients: Array<{ uid: string }> = [];

          if (groupId) {
            const { rows: scopedRows } = await tx.query<{ uid: string }>(
              `SELECT DISTINCT u.uid
               FROM users u
               WHERE u.status = 'ACTIVE'
                 AND u.role <> 'GUEST'
                 AND ($2::boolean = TRUE OR u.role <> 'PARENT')
                 AND (
                   u.role IN ('SUPER_ADMIN', 'ADMIN')
                   OR (
                     ($3::text IS NULL OR u.role = $3)
                     AND (
                       (u.role = 'STUDENT' AND EXISTS (
                         SELECT 1 FROM student_profiles sp WHERE sp.uid = u.uid AND sp.group_id = $1
                       ))
                       OR (u.role = 'TEACHER' AND EXISTS (
                         SELECT 1 FROM training_groups tg WHERE tg.id = $1 AND tg.teacher_uid = u.uid
                       ))
                       OR (u.role = 'PARENT' AND $2::boolean = TRUE AND EXISTS (
                         SELECT 1
                         FROM guardian_links gl
                         INNER JOIN guardian_consents gc
                           ON gc.parent_uid = gl.parent_uid
                          AND gc.student_uid = gl.student_uid
                          AND gc.accepted = TRUE
                          AND gc.revoked_at IS NULL
                         INNER JOIN student_profiles sp ON sp.uid = gl.student_uid
                         WHERE gl.parent_uid = u.uid AND gl.status = 'ACTIVE' AND sp.group_id = $1
                       ))
                     )
                   )
                 )`,
              [groupId, portalEnabled, audienceFilter]
            );
            recipients = scopedRows;
          } else if (categoryId || disciplineId) {
            const { rows: scopedRows } = await tx.query<{ uid: string }>(
              `SELECT DISTINCT u.uid
               FROM users u
               WHERE u.status = 'ACTIVE'
                 AND u.role <> 'GUEST'
                 AND ($3::boolean = TRUE OR u.role <> 'PARENT')
                 AND (
                   u.role IN ('SUPER_ADMIN', 'ADMIN')
                   OR (
                     ($4::text IS NULL OR u.role = $4)
                     AND (
                       (u.role = 'STUDENT' AND EXISTS (
                         SELECT 1 FROM student_profiles sp
                         WHERE sp.uid = u.uid
                           AND ($1 = '' OR sp.category_id = $1)
                           AND ($2 = '' OR sp.discipline_id = $2)
                       ))
                       OR (u.role = 'TEACHER' AND EXISTS (
                         SELECT 1 FROM training_groups tg
                         WHERE tg.teacher_uid = u.uid
                           AND ($1 = '' OR tg.category_id = $1)
                           AND ($2 = '' OR tg.discipline_id = $2)
                       ))
                       OR (u.role = 'PARENT' AND $3::boolean = TRUE AND EXISTS (
                         SELECT 1
                         FROM guardian_links gl
                         INNER JOIN guardian_consents gc
                           ON gc.parent_uid = gl.parent_uid
                          AND gc.student_uid = gl.student_uid
                          AND gc.accepted = TRUE
                          AND gc.revoked_at IS NULL
                         INNER JOIN student_profiles sp ON sp.uid = gl.student_uid
                         WHERE gl.parent_uid = u.uid
                           AND gl.status = 'ACTIVE'
                           AND ($1 = '' OR sp.category_id = $1)
                           AND ($2 = '' OR sp.discipline_id = $2)
                       ))
                     )
                   )
                 )`,
              [categoryId, disciplineId, portalEnabled, audienceFilter]
            );
            recipients = scopedRows;
          } else {
            const { rows: globalRows } = await tx.query<{ uid: string }>(
              `SELECT uid FROM users
               WHERE status = 'ACTIVE'
                 AND role <> 'GUEST'
                 AND ($1::boolean = TRUE OR role <> 'PARENT')
                 AND ($2::text IS NULL OR role = $2 OR role IN ('SUPER_ADMIN', 'ADMIN'))`,
              [portalEnabled, audienceFilter]
            );
            recipients = globalRows;
          }

          for (const rec of recipients) {
            await tx.query(
              `INSERT INTO notification_deliveries (id, announcement_id, recipient_uid, status)
               VALUES ($1, $2, $3, 'SENT') ON CONFLICT DO NOTHING`,
              [newId('nd'), id, rec.uid]
            );
            await tx.query(
              `INSERT INTO user_notifications (id, user_uid, category, title, body, reference_type, reference_id)
               VALUES ($1, $2, 'ANNOUNCEMENT', $3, $4, 'ANNOUNCEMENT', $5)`,
              [newId('un'), rec.uid, d.title, d.body.slice(0, 240), id]
            );
          }
          await recordAuditLog(tx, {
            actorUid: req.userCtx!.uid,
            actorEmail: req.userCtx!.email,
            actorRole: req.userCtx!.role,
            action: 'ANNOUNCEMENT_PUBLISHED',
            entityType: 'ANNOUNCEMENT',
            entityId: id,
            newSummary: `audience=${d.audienceRole || 'ALL'} group=${groupId || 'NONE'} recipients=${recipients.length}`,
            correlationId: req.correlationId,
          });
          return rows[0];
        });

        if (pushDispatcher) {
          const { rows: tokRows } = await db.query<{ raw_token_encrypted: string }>(
            `SELECT DISTINCT ft.raw_token_encrypted
             FROM fcm_tokens ft
             INNER JOIN notification_deliveries nd ON nd.recipient_uid = ft.user_uid
             WHERE nd.announcement_id = $1 AND ft.active = TRUE AND ft.raw_token_encrypted <> ''`,
            [id]
          );
          const tokens = tokRows.map((r) => r.raw_token_encrypted).filter(Boolean);
          if (tokens.length > 0) {
            const result = await pushDispatcher
              .sendToTokens({ tokens, title: d.title, body: d.body.slice(0, 180), data: { announcementId: id } })
              .catch(() => ({ successCount: 0, failureCount: tokens.length }));
            await db.query(
              `INSERT INTO notification_dispatch_logs (id, announcement_id, channel, status, error_code)
               VALUES ($1, $2, 'FCM_PUSH', $3, $4)`,
              [newId('ndl'), id, result.successCount > 0 ? 'SENT' : 'FAILED', `ok=${result.successCount}`]
            );
          }
        }

        res.status(201).json({ item });
      } catch (err) {
        next(err);
      }
    }
  );

  router.post('/notifications/announcements/:id/opened', requireActiveUser, async (req, res, next) => {
    try {
      const announcementId = String(req.params.id);
      const { rows } = await db.query(
        `INSERT INTO notification_deliveries (id, announcement_id, recipient_uid, opened_at, status)
         VALUES ($1, $2, $3, NOW(), 'OPENED')
         ON CONFLICT (announcement_id, recipient_uid) DO UPDATE SET
           opened_at = COALESCE(notification_deliveries.opened_at, NOW()),
           status = CASE WHEN notification_deliveries.status = 'ACKNOWLEDGED' THEN 'ACKNOWLEDGED' ELSE 'OPENED' END
         RETURNING *`,
        [newId('nd'), announcementId, req.userCtx!.uid]
      );
      res.json({ delivery: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  // Enforces minimum reading time (default 5s) server-side before acknowledging critical announcements
  router.post('/notifications/announcements/:id/acknowledge', requireActiveUser, async (req, res, next) => {
    try {
      const announcementId = String(req.params.id);
      const ack = await db.transaction(async (tx) => {
        const { rows: annRows } = await tx.query<{ version: number; min_read_seconds: number }>(
          'SELECT version, min_read_seconds FROM announcements WHERE id = $1',
          [announcementId]
        );
        const ann = annRows[0];
        if (!ann) throw Errors.notFound('Comunicado no encontrado.');
        const { rows: delRows } = await tx.query<{ opened_at: string | null }>(
          'SELECT opened_at FROM notification_deliveries WHERE announcement_id = $1 AND recipient_uid = $2',
          [announcementId, req.userCtx!.uid]
        );
        const openedAt = delRows[0]?.opened_at ? new Date(delRows[0].opened_at).getTime() : 0;
        const elapsedMs = openedAt > 0 ? Date.now() - openedAt : 0;
        if (ann.min_read_seconds > 0 && elapsedMs < ann.min_read_seconds * 1000) {
          throw Errors.badRequest(
            'MIN_READ_TIME_NOT_MET',
            `Debes leer el comunicado al menos ${ann.min_read_seconds} segundos antes de confirmar.`
          );
        }
        await tx.query(
          `UPDATE notification_deliveries SET acknowledged_at = NOW(), status = 'ACKNOWLEDGED'
           WHERE announcement_id = $1 AND recipient_uid = $2`,
          [announcementId, req.userCtx!.uid]
        );
        const { rows } = await tx.query(
          `INSERT INTO notification_acknowledgements (id, announcement_id, user_uid, announcement_version, read_duration_ms)
           VALUES ($1, $2, $3, $4, $5)
           ON CONFLICT (announcement_id, user_uid, announcement_version) DO UPDATE SET acknowledged_at = NOW()
           RETURNING *`,
          [newId('nack'), announcementId, req.userCtx!.uid, ann.version, Math.max(0, elapsedMs)]
        );
        return rows[0];
      });
      res.status(201).json({ acknowledgement: ack });
    } catch (err) {
      next(err);
    }
  });

  router.get('/notifications/inbox', requireActiveUser, async (req, res, next) => {
    try {
      const { rows } = await db.query(
        'SELECT * FROM user_notifications WHERE user_uid = $1 ORDER BY created_at DESC LIMIT 100',
        [req.userCtx!.uid]
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/notifications/preferences', requireActiveUser, async (req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM notification_preferences WHERE uid = $1', [req.userCtx!.uid]);
      res.json({
        preferences: rows[0] || {
          uid: req.userCtx!.uid,
          announcements_push: true,
          schedule_push: true,
          finance_push: true,
          sports_push: true,
          email_digest: false,
        },
      });
    } catch (err) {
      next(err);
    }
  });

  router.put('/notifications/preferences', requireActiveUser, async (req, res, next) => {
    try {
      const schema = z.object({
        announcementsPush: z.boolean().optional(),
        schedulePush: z.boolean().optional(),
        financePush: z.boolean().optional(),
        sportsPush: z.boolean().optional(),
        emailDigest: z.boolean().optional(),
      });
      const parsed = schema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Preferencias inválidas.');
      const d = parsed.data;
      const { rows } = await db.query(
        `INSERT INTO notification_preferences (uid, announcements_push, schedule_push, finance_push, sports_push, email_digest)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (uid) DO UPDATE SET
           announcements_push = COALESCE($2, notification_preferences.announcements_push),
           schedule_push = COALESCE($3, notification_preferences.schedule_push),
           finance_push = COALESCE($4, notification_preferences.finance_push),
           sports_push = COALESCE($5, notification_preferences.sports_push),
           email_digest = COALESCE($6, notification_preferences.email_digest),
           updated_at = NOW()
         RETURNING *`,
        [
          req.userCtx!.uid,
          d.announcementsPush ?? true,
          d.schedulePush ?? true,
          d.financePush ?? true,
          d.sportsPush ?? true,
          d.emailDigest ?? false,
        ]
      );
      res.json({ preferences: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.post('/notifications/fcm-tokens', requireActiveUser, async (req, res, next) => {
    try {
      const parsed = fcmTokenSchema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Token FCM inválido.');
      const tokenHash = sha256Hex(parsed.data.token);
      const id = newId('fcm');
      await db.query(
        `INSERT INTO fcm_tokens (id, user_uid, token_hash, raw_token_encrypted, device_label, active, last_seen_at)
         VALUES ($1, $2, $3, $4, $5, TRUE, NOW())
         ON CONFLICT (user_uid, token_hash) DO UPDATE SET
           active = TRUE,
           device_label = EXCLUDED.device_label,
           last_seen_at = NOW()`,
        [id, req.userCtx!.uid, tokenHash, parsed.data.token, parsed.data.deviceLabel || 'Android']
      );
      res.status(201).json({ registered: true, tokenHash });
    } catch (err) {
      next(err);
    }
  });

  router.delete('/notifications/fcm-tokens', requireActiveUser, async (req, res, next) => {
    try {
      await db.query('UPDATE fcm_tokens SET active = FALSE WHERE user_uid = $1', [req.userCtx!.uid]);
      res.json({ deactivated: true });
    } catch (err) {
      next(err);
    }
  });

  // ---------------- INVENTORY (TRANSACTIONAL STOCK LOCK) ----------------
  router.get(
    '/inventory/items',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (_req, res, next) => {
      try {
        const { rows } = await db.query('SELECT * FROM inventory_items ORDER BY name ASC');
        res.json({ items: rows });
      } catch (err) {
        next(err);
      }
    }
  );

  router.post(
    '/inventory/items',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN'),
    async (req, res, next) => {
      try {
        const parsed = createInventoryItemSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Artículo de inventario inválido.');
        const d = parsed.data;
        const id = d.id || newId('inv');
        const { rows } = await db.query(
          `INSERT INTO inventory_items (id, name, category, facility_id, total_qty, available_qty, condition, min_threshold)
           VALUES ($1, $2, $3, $4, $5, $5, $6, $7)
           ON CONFLICT (id) DO UPDATE SET
             name = EXCLUDED.name,
             category = EXCLUDED.category,
             facility_id = EXCLUDED.facility_id,
             total_qty = EXCLUDED.total_qty,
             available_qty = GREATEST(0, EXCLUDED.total_qty - (inventory_items.total_qty - inventory_items.available_qty)),
             condition = EXCLUDED.condition,
             min_threshold = EXCLUDED.min_threshold,
             updated_at = NOW()
           RETURNING *`,
          [id, d.name, d.category || 'EQUIPAMIENTO', d.facilityId || null, d.totalQty, d.condition || 'BUENO', d.minThreshold ?? 2]
        );
        res.status(201).json({ item: rows[0] });
      } catch (err) {
        next(err);
      }
    }
  );

  router.post(
    '/inventory/movements',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (req, res, next) => {
      try {
        const parsed = inventoryMovementSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Movimiento inválido.');
        const d = parsed.data;

        const result = await db.transaction(async (tx) => {
          const { rows } = await tx.query<{ total_qty: number; available_qty: number }>(
            'SELECT total_qty, available_qty FROM inventory_items WHERE id = $1 FOR UPDATE',
            [d.itemId]
          );
          const item = rows[0];
          if (!item) throw Errors.notFound('Artículo de inventario no encontrado.');

          let nextTotal = item.total_qty;
          let nextAvail = item.available_qty;
          if (d.movementType === 'IN') {
            nextTotal += d.quantity;
            nextAvail += d.quantity;
          } else if (d.movementType === 'OUT') {
            if (item.available_qty < d.quantity) {
              throw Errors.conflict('INSUFFICIENT_STOCK', 'Stock disponible insuficiente.');
            }
            nextTotal -= d.quantity;
            nextAvail -= d.quantity;
          } else if (d.movementType === 'LOAN') {
            if (item.available_qty < d.quantity) {
              throw Errors.conflict('INSUFFICIENT_STOCK', 'Stock disponible insuficiente para préstamo.');
            }
            nextAvail -= d.quantity;
          } else if (d.movementType === 'RETURN') {
            if (item.available_qty + d.quantity > item.total_qty) {
              throw Errors.conflict('RETURN_EXCEEDS_TOTAL', 'La devolución supera el stock total.');
            }
            nextAvail += d.quantity;
          }

          await tx.query(
            'UPDATE inventory_items SET total_qty = $1, available_qty = $2, updated_at = NOW() WHERE id = $3',
            [nextTotal, nextAvail, d.itemId]
          );
          const movId = newId('mov');
          const { rows: movRows } = await tx.query(
            `INSERT INTO inventory_movements (id, item_id, movement_type, quantity, actor_uid, borrower_uid, notes)
             VALUES ($1, $2, $3, $4, $5, $6, $7) RETURNING *`,
            [movId, d.itemId, d.movementType, d.quantity, req.userCtx!.uid, d.borrowerUid || '', d.notes || '']
          );
          await recordAuditLog(tx, {
            actorUid: req.userCtx!.uid,
            actorEmail: req.userCtx!.email,
            actorRole: req.userCtx!.role,
            action: 'INVENTORY_MOVEMENT',
            entityType: 'INVENTORY_ITEM',
            entityId: d.itemId,
            previousSummary: `total=${item.total_qty} avail=${item.available_qty}`,
            newSummary: `type=${d.movementType} qty=${d.quantity} avail=${nextAvail}`,
            correlationId: req.correlationId,
          });
          return { movement: movRows[0], totalQty: nextTotal, availableQty: nextAvail };
        });

        res.status(201).json(result);
      } catch (err) {
        next(err);
      }
    }
  );

  // ---------------- INSTITUTIONAL, LEGAL & IMMUTABLE AUDIT ----------------
  router.get('/institutional/student-requests', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM student_requests ORDER BY created_at DESC LIMIT 200');
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query(
          'SELECT * FROM student_requests WHERE student_uid = $1 ORDER BY created_at DESC LIMIT 100',
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      throw Errors.forbidden();
    } catch (err) {
      next(err);
    }
  });

  router.post('/institutional/student-requests', requireActiveUser, requireRoles('STUDENT'), async (req, res, next) => {
    try {
      const parsed = studentRequestSchema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Solicitud estudiantil inválida.');
      const d = parsed.data;
      await assertStudentScopeAccess(db, req.userCtx!, req.userCtx!.uid, { allowTeacher: false, parentScope: false });
      const id = newId('sreq');
      const { rows } = await db.query(
        `INSERT INTO student_requests (id, student_uid, request_type, subject, description)
         VALUES ($1, $2, $3, $4, $5) RETURNING *`,
        [id, req.userCtx!.uid, d.requestType, d.subject, d.description]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.post('/institutional/complaints', requireActiveUser, async (req, res, next) => {
    try {
      const parsed = complaintSchema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Reclamo o queja inválida.');
      const id = newId('cmp');
      const { rows } = await db.query(
        `INSERT INTO complaints (id, reporter_uid, reporter_name, reporter_email, category, detail)
         VALUES ($1, $2, $3, $4, $5, $6) RETURNING *`,
        [id, req.userCtx!.uid, req.userCtx!.displayName || 'Usuario', req.userCtx!.email, parsed.data.category, parsed.data.detail]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.post('/institutional/privacy-requests', requireActiveUser, async (req, res, next) => {
    try {
      const parsed = privacyRequestSchema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Solicitud de privacidad inválida.');
      const id = newId('prv');
      const item = await db.transaction(async (tx) => {
        const { rows } = await tx.query(
          `INSERT INTO privacy_requests (id, user_uid, request_type, reason)
           VALUES ($1, $2, $3, $4) RETURNING *`,
          [id, req.userCtx!.uid, parsed.data.requestType, parsed.data.reason || '']
        );
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'PRIVACY_REQUEST_CREATED',
          entityType: 'PRIVACY_REQUEST',
          entityId: id,
          newSummary: `type=${parsed.data.requestType}`,
          correlationId: req.correlationId,
        });
        return rows[0];
      });
      res.status(201).json({ item });
    } catch (err) {
      next(err);
    }
  });

  // Read-only audit logs for SUPER_ADMIN / ADMIN; any client write attempt rejected with 403 AUDIT_IMMUTABLE
  router.get('/institutional/audit-logs', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const limit = Math.min(200, Math.max(1, Number(req.query.limit || 100)));
      const { rows } = await db.query('SELECT * FROM audit_logs ORDER BY created_at DESC LIMIT $1', [limit]);
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.all('/institutional/audit-logs*', requireActiveUser, (_req, _res, next) => {
    next(Errors.forbidden('AUDIT_IMMUTABLE', 'Los registros de auditoría son inmutables y generados únicamente por el backend.'));
  });

  return router;
}
