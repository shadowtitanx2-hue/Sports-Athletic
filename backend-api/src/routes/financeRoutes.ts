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
  isAdminRole,
  isParentPortalEnabled,
  newId,
} from '../auth/ownership.js';
import { requireRoles } from '../middleware/authMiddleware.js';

const createFeeSchema = z.object({
  studentUid: z.string().trim().min(3).max(128),
  groupId: z.string().trim().max(80).optional().nullable(),
  periodKey: z.string().regex(/^\d{4}-\d{2}$/),
  concept: z.string().trim().min(2).max(120),
  amountPen: z.number().positive().max(20000),
  dueDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
});

const submitReceiptSchema = z.object({
  paymentMethod: z.string().trim().min(2).max(40),
  receiptReference: z.string().trim().min(3).max(120),
  receiptUrl: z.string().trim().url().max(400).optional().or(z.literal('')),
  idempotencyKey: z.string().trim().min(4).max(80).optional(),
}).strict();

const adminDecisionSchema = z.object({
  decision: z.enum(['APPROVE', 'REJECT']),
  reason: z.string().trim().max(240).optional(),
  idempotencyKey: z.string().trim().min(4).max(80).optional(),
}).strict();

const createIzipaySessionSchema = z.object({
  feeId: z.string().trim().min(2).max(80),
}).strict();

const verifyIzipaySchema = z.object({
  feeId: z.string().trim().min(2).max(80),
  transactionId: z.string().trim().min(2).max(120),
  krAnswer: z.string().trim().min(2).max(8000),
  krHash: z.string().trim().min(16).max(256),
}).strict();

export function createFinanceRoutes(
  db: DbClient,
  config: EnvConfig,
  requireActiveUser: RequestHandler
): Router {
  const router = Router();

  // Strictly block TEACHER from all finance routes
  const denyTeacherMiddleware: RequestHandler = (req, _res, next) => {
    if (req.userCtx?.role === 'TEACHER') {
      return next(Errors.forbidden('TEACHER_FINANCE_FORBIDDEN', 'El rol docente no tiene acceso al módulo financiero.'));
    }
    next();
  };

  router.get('/finance/fees', requireActiveUser, denyTeacherMiddleware, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      const requestedStudent = typeof req.query.studentUid === 'string' ? req.query.studentUid.trim() : '';
      if (requestedStudent) {
        await assertStudentScopeAccess(db, ctx, requestedStudent, { allowTeacher: false, parentScope: 'FINANCE' });
        const { rows } = await db.query(
          'SELECT * FROM student_fees WHERE student_uid = $1 ORDER BY due_date DESC LIMIT 200',
          [requestedStudent]
        );
        return res.json({ items: rows });
      }
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM student_fees ORDER BY due_date DESC LIMIT 500');
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query(
          'SELECT * FROM student_fees WHERE student_uid = $1 ORDER BY due_date DESC LIMIT 200',
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      if (ctx.role === 'PARENT') {
        if (!(await isParentPortalEnabled(db))) {
          throw Errors.serviceDisabled('PARENT_PORTAL_DISABLED', 'El portal para padres está deshabilitado.');
        }
        const { rows } = await db.query(
          `SELECT sf.* FROM student_fees sf
           INNER JOIN guardian_links gl ON gl.student_uid = sf.student_uid
           WHERE gl.parent_uid = $1
             AND gl.status = 'ACTIVE'
             AND gl.can_view_finance = TRUE
             AND ${activeGuardianConsentExistsSql('gl.parent_uid', 'gl.student_uid')}
           ORDER BY sf.due_date DESC LIMIT 200`,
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
    '/finance/fees',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN'),
    async (req, res, next) => {
      try {
        const parsed = createFeeSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Cuota inválida.', parsed.error.flatten());
        const d = parsed.data;
        const id = newId('fee');
        const item = await db.transaction(async (tx) => {
          const { rows } = await tx.query(
            `INSERT INTO student_fees (id, student_uid, group_id, period_key, concept, amount_pen, due_date, status)
             VALUES ($1, $2, $3, $4, $5, $6, $7::date, 'PENDIENTE') RETURNING *`,
            [id, d.studentUid, d.groupId || null, d.periodKey, d.concept, d.amountPen, d.dueDate]
          );
          await recordAuditLog(tx, {
            actorUid: req.userCtx!.uid,
            actorEmail: req.userCtx!.email,
            actorRole: req.userCtx!.role,
            action: 'FEE_CREATED',
            entityType: 'STUDENT_FEE',
            entityId: id,
            newSummary: `student=${d.studentUid} period=${d.periodKey} amount=${d.amountPen}`,
            correlationId: req.correlationId,
          });
          return rows[0];
        });
        res.status(201).json({ item });
      } catch (err) {
        next(err);
      }
    }
  );

  // Student or linked Parent submits voucher/receipt -> strictly sets EN_REVISION (never PAGADO)
  router.post(
    '/finance/fees/:feeId/receipt',
    requireActiveUser,
    requireRoles('STUDENT', 'PARENT', 'ADMIN', 'SUPER_ADMIN'),
    async (req, res, next) => {
      try {
        const feeId = String(req.params.feeId);
        const parsed = submitReceiptSchema.safeParse(req.body);
        if (!parsed.success) {
          throw Errors.badRequest('VALIDATION_ERROR', 'Datos de comprobante inválidos o campos prohibidos.', parsed.error.flatten());
        }
        const d = parsed.data;
        const updated = await db.transaction(async (tx) => {
          const { rows } = await tx.query<{
            id: string;
            student_uid: string;
            status: string;
            idempotency_key: string;
          }>('SELECT id, student_uid, status, idempotency_key FROM student_fees WHERE id = $1 FOR UPDATE', [feeId]);
          const fee = rows[0];
          if (!fee) throw Errors.notFound('Cuota no encontrada.');
          await assertStudentScopeAccess(tx, req.userCtx!, fee.student_uid, {
            allowTeacher: false,
            parentScope: 'FINANCE',
          });
          if (d.idempotencyKey && fee.idempotency_key === d.idempotencyKey && fee.status === 'EN_REVISION') {
            const { rows: cur } = await tx.query('SELECT * FROM student_fees WHERE id = $1', [feeId]);
            return cur[0];
          }
          if (fee.status === 'PAGADO' || fee.status === 'ANULADO') {
            throw Errors.conflict('FEE_FINALIZED', `La cuota ya está en estado ${fee.status}.`);
          }
          const { rows: uRows } = await tx.query(
            `UPDATE student_fees
             SET status = 'EN_REVISION',
                 payment_method = $1,
                 receipt_reference = $2,
                 receipt_url = $3,
                 receipt_submitted_by_uid = $4,
                 receipt_submitted_at = NOW(),
                 idempotency_key = COALESCE($5, idempotency_key),
                 updated_at = NOW()
             WHERE id = $6 RETURNING *`,
            [d.paymentMethod, d.receiptReference, d.receiptUrl || '', req.userCtx!.uid, d.idempotencyKey || null, feeId]
          );
          await recordAuditLog(tx, {
            actorUid: req.userCtx!.uid,
            actorEmail: req.userCtx!.email,
            actorRole: req.userCtx!.role,
            action: 'FEE_RECEIPT_SUBMITTED',
            entityType: 'STUDENT_FEE',
            entityId: feeId,
            previousSummary: `status=${fee.status}`,
            newSummary: `status=EN_REVISION ref=${d.receiptReference}`,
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

  // Admin/SuperAdmin confirms or rejects payment atomically with idempotency
  router.post(
    '/finance/fees/:feeId/decision',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN'),
    async (req, res, next) => {
      try {
        const feeId = String(req.params.feeId);
        const parsed = adminDecisionSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Decisión financiera inválida.');
        const d = parsed.data;
        if (d.decision === 'REJECT' && (!d.reason || d.reason.trim().length < 3)) {
          throw Errors.badRequest('REASON_REQUIRED', 'Debes indicar el motivo al rechazar un comprobante.');
        }

        const updated = await db.transaction(async (tx) => {
          const { rows } = await tx.query<{ id: string; status: string; idempotency_key: string }>(
            'SELECT id, status, idempotency_key FROM student_fees WHERE id = $1 FOR UPDATE',
            [feeId]
          );
          const fee = rows[0];
          if (!fee) throw Errors.notFound('Cuota no encontrada.');
          const targetStatus = d.decision === 'APPROVE' ? 'PAGADO' : 'RECHAZADO';
          if (d.idempotencyKey && fee.idempotency_key === d.idempotencyKey && fee.status === targetStatus) {
            const { rows: cur } = await tx.query('SELECT * FROM student_fees WHERE id = $1', [feeId]);
            return cur[0];
          }
          if (fee.status === 'ANULADO' || (fee.status === 'PAGADO' && d.decision === 'REJECT')) {
            throw Errors.conflict('FEE_FINALIZED', `No se puede revertir una cuota en estado ${fee.status}.`);
          }
          const { rows: uRows } = await tx.query(
            `UPDATE student_fees
             SET status = $1,
                 reviewed_by_uid = $2,
                 reviewed_at = NOW(),
                 rejection_reason = $3,
                 idempotency_key = COALESCE($4, idempotency_key),
                 updated_at = NOW()
             WHERE id = $5 RETURNING *`,
            [
              targetStatus,
              req.userCtx!.uid,
              d.decision === 'REJECT' ? d.reason || '' : '',
              d.idempotencyKey || null,
              feeId,
            ]
          );
          await recordAuditLog(tx, {
            actorUid: req.userCtx!.uid,
            actorEmail: req.userCtx!.email,
            actorRole: req.userCtx!.role,
            action: d.decision === 'APPROVE' ? 'FEE_APPROVED_PAID' : 'FEE_REJECTED',
            entityType: 'STUDENT_FEE',
            entityId: feeId,
            previousSummary: `status=${fee.status}`,
            newSummary: `status=${targetStatus}`,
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

  // Izipay status (read-only safe flags, zero secrets)
  router.get('/finance/izipay/status', requireActiveUser, denyTeacherMiddleware, async (_req, res, next) => {
    try {
      const { rows } = await db.query<{ izipay_enabled: boolean; izipay_environment: string }>(
        "SELECT izipay_enabled, izipay_environment FROM app_settings WHERE id = 'main'"
      );
      const s = rows[0];
      res.json({
        liveEnabled: config.izipayLiveEnabled && Boolean(s?.izipay_enabled),
        environment: s?.izipay_environment || 'TEST',
        available: config.izipayLiveEnabled && Boolean(s?.izipay_enabled),
        reason: !config.izipayLiveEnabled
          ? 'IZIPAY_LIVE_ENABLED está deshabilitado en el servidor.'
          : !s?.izipay_enabled
          ? 'Izipay está desactivado en la configuración institucional.'
          : 'OK',
      });
    } catch (err) {
      next(err);
    }
  });

  // Strictly enforces IZIPAY_LIVE_ENABLED=false guard
  router.post(
    '/finance/izipay/sessions',
    requireActiveUser,
    requireRoles('STUDENT', 'PARENT', 'ADMIN', 'SUPER_ADMIN'),
    async (req, res, next) => {
      try {
        const parsed = createIzipaySessionSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Cuota inválida para Izipay.');
        const { rows: fRows } = await db.query<{ id: string; student_uid: string; amount_pen: string; status: string }>(
          'SELECT id, student_uid, amount_pen, status FROM student_fees WHERE id = $1',
          [parsed.data.feeId]
        );
        const fee = fRows[0];
        if (!fee) throw Errors.notFound('Cuota no encontrada.');
        await assertStudentScopeAccess(db, req.userCtx!, fee.student_uid, {
          allowTeacher: false,
          parentScope: 'FINANCE',
        });

        const { rows: sRows } = await db.query<{ izipay_enabled: boolean; izipay_environment: string }>(
          "SELECT izipay_enabled, izipay_environment FROM app_settings WHERE id = 'main'"
        );
        const settingsEnabled = Boolean(sRows[0]?.izipay_enabled);
        if (!config.izipayLiveEnabled || !settingsEnabled) {
          const txId = newId('izp');
          await db.transaction(async (tx) => {
            await tx.query(
              `INSERT INTO izipay_transactions (
                 id, fee_id, student_uid, initiated_by_uid, amount_pen, environment, status, external_order_id
               ) VALUES ($1, $2, $3, $4, $5, $6, 'BLOCKED_DISABLED', $7)`,
              [
                txId,
                fee.id,
                fee.student_uid,
                req.userCtx!.uid,
                Number(fee.amount_pen),
                sRows[0]?.izipay_environment || 'TEST',
                `ORD-BLK-${txId}`,
              ]
            );
            await recordAuditLog(tx, {
              actorUid: req.userCtx!.uid,
              actorEmail: req.userCtx!.email,
              actorRole: req.userCtx!.role,
              action: 'IZIPAY_CHECKOUT_BLOCKED',
              entityType: 'IZIPAY_TX',
              entityId: txId,
              newSummary: 'Bloqueado: IZIPAY_LIVE_ENABLED=false',
              outcome: 'DENIED',
              correlationId: req.correlationId,
            });
          });
          throw Errors.serviceDisabled(
            'IZIPAY_DISABLED',
            'Los pagos en línea con Izipay están deshabilitados en este entorno.'
          );
        }

        const txId = newId('izp');
        const orderId = `SAL-${Date.now()}-${txId.slice(-6)}`;
        await db.query(
          `INSERT INTO izipay_transactions (
             id, fee_id, student_uid, initiated_by_uid, amount_pen, environment, status, external_order_id
           ) VALUES ($1, $2, $3, $4, $5, $6, 'CREATED', $7)`,
          [txId, fee.id, fee.student_uid, req.userCtx!.uid, Number(fee.amount_pen), sRows[0]!.izipay_environment, orderId]
        );
        res.status(201).json({ transactionId: txId, orderId, amountPen: Number(fee.amount_pen), currency: 'PEN' });
      } catch (err) {
        next(err);
      }
    }
  );

  router.post(
    '/finance/izipay/verify',
    requireActiveUser,
    requireRoles('STUDENT', 'PARENT', 'ADMIN', 'SUPER_ADMIN'),
    async (req, res, next) => {
      try {
        if (!config.izipayLiveEnabled) {
          throw Errors.serviceDisabled('IZIPAY_DISABLED', 'Verificación Izipay bloqueada: IZIPAY_LIVE_ENABLED=false.');
        }
        const parsed = verifyIzipaySchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Datos de verificación inválidos.');
        const d = parsed.data;
        const hmacKey = process.env.IZIPAY_HMAC_KEY?.trim() || '';
        if (!hmacKey) {
          throw Errors.serviceDisabled('IZIPAY_NOT_CONFIGURED', 'Llave HMAC de Izipay no configurada.');
        }

        const expected = crypto.createHmac('sha256', hmacKey).update(d.krAnswer).digest('hex').toLowerCase();
        const provided = d.krHash.trim().toLowerCase();
        const validSig =
          /^[0-9a-f]+$/.test(provided) &&
          provided.length === expected.length &&
          crypto.timingSafeEqual(Buffer.from(provided, 'hex'), Buffer.from(expected, 'hex'));
        if (!validSig) {
          throw Errors.forbidden('IZIPAY_INVALID_SIGNATURE', 'Firma HMAC de pago inválida.');
        }

        let answerObj: Record<string, unknown>;
        try {
          answerObj = JSON.parse(d.krAnswer) as Record<string, unknown>;
        } catch {
          throw Errors.badRequest('VALIDATION_ERROR', 'El contenido krAnswer no es JSON válido.');
        }

        const result = await db.transaction(async (tx) => {
          const { rows } = await tx.query<{
            id: string;
            fee_id: string;
            student_uid: string;
            amount_pen: string;
            currency: string;
            status: string;
            external_order_id: string;
          }>(
            `SELECT id, fee_id, student_uid, amount_pen, currency, status, external_order_id
             FROM izipay_transactions
             WHERE id = $1
             FOR UPDATE`,
            [d.transactionId]
          );
          const izpTx = rows[0];
          if (!izpTx) {
            throw Errors.notFound('Transacción Izipay no encontrada.');
          }
          if (izpTx.fee_id !== d.feeId) {
            throw Errors.conflict('TRANSACTION_FEE_MISMATCH', 'La transacción no corresponde a la cuota indicada.');
          }
          await assertStudentScopeAccess(tx, req.userCtx!, izpTx.student_uid, {
            allowTeacher: false,
            parentScope: 'FINANCE',
          });
          if (izpTx.status === 'PAID' || izpTx.status === 'CANCELLED' || izpTx.status === 'BLOCKED_DISABLED') {
            throw Errors.conflict('TRANSACTION_FINALIZED', `La transacción ya está en estado ${izpTx.status}.`);
          }

          const orderDetails = (answerObj.orderDetails ?? {}) as Record<string, unknown>;
          const answerOrderId = typeof orderDetails.orderId === 'string' ? orderDetails.orderId : '';
          if (answerOrderId !== izpTx.external_order_id) {
            throw Errors.conflict('TRANSACTION_ORDER_MISMATCH', 'La orden del comprobante no coincide con la transacción.');
          }
          const expectedCents = Math.round(Number(izpTx.amount_pen) * 100);
          if (orderDetails.orderTotalAmount !== undefined && Number(orderDetails.orderTotalAmount) !== expectedCents) {
            throw Errors.conflict('TRANSACTION_AMOUNT_MISMATCH', 'El monto informado no coincide con la cuota.');
          }
          if (
            typeof orderDetails.orderCurrency === 'string' &&
            orderDetails.orderCurrency.toUpperCase() !== izpTx.currency.toUpperCase()
          ) {
            throw Errors.conflict('TRANSACTION_CURRENCY_MISMATCH', 'La moneda informada no coincide con la transacción.');
          }

          const answerStatus = typeof answerObj.orderStatus === 'string' ? answerObj.orderStatus.toUpperCase() : '';
          const nextStatus = answerStatus === 'PAID' ? 'PAID' : 'PENDING';
          await tx.query(
            `UPDATE izipay_transactions
             SET status = $1, verified_hmac = TRUE, verified_at = NOW(), updated_at = NOW()
             WHERE id = $2`,
            [nextStatus, izpTx.id]
          );
          await recordAuditLog(tx, {
            actorUid: req.userCtx!.uid,
            actorEmail: req.userCtx!.email,
            actorRole: req.userCtx!.role,
            action: 'IZIPAY_PAYMENT_VERIFIED',
            entityType: 'IZIPAY_TX',
            entityId: izpTx.id,
            newSummary: `fee=${izpTx.fee_id} order=${izpTx.external_order_id} status=${nextStatus}`,
            correlationId: req.correlationId,
          });
          return { transactionId: izpTx.id, status: nextStatus };
        });

        res.json({ verified: true, transactionId: result.transactionId, status: result.status });
      } catch (err) {
        next(err);
      }
    }
  );

  return router;
}
