import { Router, type RequestHandler } from 'express';
import { z } from 'zod';
import type { DbClient } from '../db/pool.js';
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

const disciplineSchema = z.object({
  id: z.string().trim().min(2).max(80).optional(),
  name: z.string().trim().min(2).max(100),
  slug: z.string().trim().min(2).max(80),
  description: z.string().trim().max(400).optional(),
  iconName: z.string().trim().max(60).optional(),
  monthlyFeePen: z.number().min(0).max(10000).optional(),
  active: z.boolean().optional(),
});

const categorySchema = z.object({
  id: z.string().trim().min(2).max(80).optional(),
  disciplineId: z.string().trim().max(80).optional().nullable(),
  name: z.string().trim().min(2).max(100),
  minAge: z.number().int().min(3).max(99),
  maxAge: z.number().int().min(3).max(99),
  gender: z.string().trim().max(24).optional(),
});

const facilitySchema = z.object({
  id: z.string().trim().min(2).max(80).optional(),
  name: z.string().trim().min(2).max(120),
  address: z.string().trim().max(200).optional(),
  city: z.string().trim().max(80).optional(),
  fieldType: z.string().trim().max(80).optional(),
  capacity: z.number().int().min(1).max(2000).optional(),
});

const groupSchema = z.object({
  id: z.string().trim().min(2).max(80).optional(),
  name: z.string().trim().min(2).max(120),
  disciplineId: z.string().trim().min(2).max(80),
  categoryId: z.string().trim().max(80).optional().nullable(),
  facilityId: z.string().trim().max(80).optional().nullable(),
  teacherUid: z.string().trim().max(128).optional().nullable(),
  scheduleSummary: z.string().trim().max(240).optional(),
  monthlyFeePen: z.number().min(0).max(10000).optional(),
  maxCapacity: z.number().int().min(1).max(200).optional(),
});

const appSettingsUpdateSchema = z.object({
  academyName: z.string().trim().min(2).max(120).optional(),
  timezone: z.string().trim().max(64).optional(),
  primaryPhone: z.string().trim().max(32).optional(),
  maintenanceEnabled: z.boolean().optional(),
  maintenanceMessage: z.string().trim().max(400).optional(),
  maintenanceEstimatedReturn: z.string().trim().max(120).optional(),
  whatsappNumber: z.string().trim().max(32).optional(),
  whatsappInitialMessage: z.string().trim().max(400).optional(),
  officialContactInfo: z.string().trim().max(400).optional(),
  defaultMonthlyFeePen: z.number().min(1).max(10000).optional(),
  defaultFeeDueDay: z.number().int().min(1).max(28).optional(),
  sportsTopsVisibleToStudents: z.boolean().optional(),
  sportsTopsVisibleToTeachers: z.boolean().optional(),
  izipayEnabled: z.boolean().optional(),
  izipayEnvironment: z.enum(['TEST', 'SANDBOX', 'PRODUCTION']).optional(),
  izipayMerchantId: z.string().trim().max(120).optional(),
  izipayPublicKey: z.string().trim().max(240).optional(),
  izipayEndpoint: z.string().trim().max(400).optional(),
  parentPortalEnabled: z.boolean().optional(),
  parentConsentVersion: z.string().trim().max(32).optional(),
  parentConsentSummary: z.string().trim().max(600).optional(),
  feeRemindersEnabled: z.boolean().optional(),
  reminderDaysBeforeDue: z.number().int().min(1).max(15).optional(),
  overdueRemindersEnabled: z.boolean().optional(),
  announcementPushDefaultEnabled: z.boolean().optional(),
}).strict();

const guardianLinkSchema = z.object({
  parentUid: z.string().trim().min(3).max(128),
  studentUid: z.string().trim().min(3).max(128),
  relationship: z.string().trim().max(40).optional(),
  status: z.enum(['PENDING', 'ACTIVE', 'REVOKED']).optional(),
  canViewFinance: z.boolean().optional(),
  canViewAttendance: z.boolean().optional(),
  canViewPerformance: z.boolean().optional(),
});

const guardianConsentSchema = z.object({
  studentUid: z.string().trim().min(3).max(128),
  consentVersion: z.string().trim().min(1).max(32),
  accepted: z.boolean(),
});

export function createAcademyRoutes(db: DbClient, requireActiveUser: RequestHandler): Router {
  const router = Router();

  const APP_SETTINGS_ADMIN_PROJECTION = `
    id, academy_name, timezone, primary_phone, push_configured, email_configured,
    maintenance_enabled, maintenance_message, maintenance_estimated_return,
    whatsapp_number, whatsapp_initial_message, official_contact_info,
    default_monthly_fee_pen, default_fee_due_day,
    sports_tops_visible_to_students, sports_tops_visible_to_teachers,
    izipay_enabled, izipay_environment,
    (izipay_merchant_id <> '' AND izipay_public_key <> '') AS izipay_configured,
    fee_reminders_enabled, reminder_days_before_due, overdue_reminders_enabled,
    announcement_push_default_enabled,
    parent_portal_enabled, parent_consent_version, parent_consent_summary,
    maintenance_updated_by_uid, maintenance_updated_by_name, maintenance_updated_at,
    updated_by_uid, updated_at
  `;

  const APP_SETTINGS_SUPER_ADMIN_PROJECTION = `
    ${APP_SETTINGS_ADMIN_PROJECTION},
    izipay_merchant_id, izipay_public_key, izipay_endpoint
  `;

  // Admin safe settings projection (never returns secrets; Izipay merchant/key/endpoint limited to SUPER_ADMIN)
  router.get('/academy/settings', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const projection =
        req.userCtx!.role === 'SUPER_ADMIN'
          ? APP_SETTINGS_SUPER_ADMIN_PROJECTION
          : APP_SETTINGS_ADMIN_PROJECTION;
      const { rows } = await db.query(`SELECT ${projection} FROM app_settings WHERE id = 'main'`);
      res.json({ settings: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.put('/academy/settings', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const parsed = appSettingsUpdateSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'Configuración inválida.', parsed.error.flatten());
      }
      const d = parsed.data;
      const settings = await db.transaction(async (tx) => {
        const { rows } = await tx.query(
          `UPDATE app_settings SET
            academy_name = COALESCE($1, academy_name),
            timezone = COALESCE($2, timezone),
            primary_phone = COALESCE($3, primary_phone),
            maintenance_enabled = COALESCE($4, maintenance_enabled),
            maintenance_message = COALESCE($5, maintenance_message),
            maintenance_estimated_return = COALESCE($6, maintenance_estimated_return),
            whatsapp_number = COALESCE($7, whatsapp_number),
            whatsapp_initial_message = COALESCE($8, whatsapp_initial_message),
            official_contact_info = COALESCE($9, official_contact_info),
            default_monthly_fee_pen = COALESCE($10, default_monthly_fee_pen),
            default_fee_due_day = COALESCE($11, default_fee_due_day),
            sports_tops_visible_to_students = COALESCE($12, sports_tops_visible_to_students),
            sports_tops_visible_to_teachers = COALESCE($13, sports_tops_visible_to_teachers),
            parent_portal_enabled = COALESCE($14, parent_portal_enabled),
            parent_consent_version = COALESCE($15, parent_consent_version),
            parent_consent_summary = COALESCE($16, parent_consent_summary),
            fee_reminders_enabled = COALESCE($17, fee_reminders_enabled),
            reminder_days_before_due = COALESCE($18, reminder_days_before_due),
            overdue_reminders_enabled = COALESCE($19, overdue_reminders_enabled),
            announcement_push_default_enabled = COALESCE($20, announcement_push_default_enabled),
            izipay_enabled = COALESCE($21, izipay_enabled),
            izipay_environment = COALESCE($22, izipay_environment),
            izipay_merchant_id = COALESCE($23, izipay_merchant_id),
            izipay_public_key = COALESCE($24, izipay_public_key),
            izipay_endpoint = COALESCE($25, izipay_endpoint),
            updated_by_uid = $26,
            updated_at = NOW()
          WHERE id = 'main'
          RETURNING ${
            req.userCtx!.role === 'SUPER_ADMIN'
              ? APP_SETTINGS_SUPER_ADMIN_PROJECTION
              : APP_SETTINGS_ADMIN_PROJECTION
          }`,
          [
            d.academyName ?? null,
            d.timezone ?? null,
            d.primaryPhone ?? null,
            d.maintenanceEnabled ?? null,
            d.maintenanceMessage ?? null,
            d.maintenanceEstimatedReturn ?? null,
            d.whatsappNumber ?? null,
            d.whatsappInitialMessage ?? null,
            d.officialContactInfo ?? null,
            d.defaultMonthlyFeePen ?? null,
            d.defaultFeeDueDay ?? null,
            d.sportsTopsVisibleToStudents ?? null,
            d.sportsTopsVisibleToTeachers ?? null,
            d.parentPortalEnabled ?? null,
            d.parentConsentVersion ?? null,
            d.parentConsentSummary ?? null,
            d.feeRemindersEnabled ?? null,
            d.reminderDaysBeforeDue ?? null,
            d.overdueRemindersEnabled ?? null,
            d.announcementPushDefaultEnabled ?? null,
            d.izipayEnabled ?? null,
            d.izipayEnvironment ?? null,
            d.izipayMerchantId ?? null,
            d.izipayPublicKey ?? null,
            d.izipayEndpoint ?? null,
            req.userCtx!.uid,
          ]
        );
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'APP_SETTINGS_UPDATED',
          entityType: 'APP_SETTINGS',
          entityId: 'main',
          newSummary: `Actualización de configuración institucional por ${req.userCtx!.role}`,
          correlationId: req.correlationId,
        });
        return rows[0];
      });
      res.json({ settings });
    } catch (err) {
      next(err);
    }
  });

  // Disciplines, Categories, Facilities
  router.get('/academy/disciplines', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM disciplines ORDER BY name ASC LIMIT 100');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/academy/disciplines', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const parsed = disciplineSchema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Disciplina inválida.', parsed.error.flatten());
      const d = parsed.data;
      const id = d.id || newId('disc');
      const { rows } = await db.query(
        `INSERT INTO disciplines (id, name, slug, description, icon_name, monthly_fee_pen, active)
         VALUES ($1, $2, $3, $4, $5, $6, $7)
         ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, description = EXCLUDED.description,
           monthly_fee_pen = EXCLUDED.monthly_fee_pen, active = EXCLUDED.active, updated_at = NOW()
         RETURNING *`,
        [id, d.name, d.slug, d.description || '', d.iconName || 'sports', d.monthlyFeePen ?? 120, d.active ?? true]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.post('/academy/categories', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const parsed = categorySchema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Categoría inválida.');
      const d = parsed.data;
      if (d.maxAge < d.minAge) throw Errors.badRequest('VALIDATION_ERROR', 'maxAge debe ser mayor o igual a minAge.');
      const id = d.id || newId('cat');
      const { rows } = await db.query(
        `INSERT INTO categories (id, discipline_id, name, min_age, max_age, gender)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (id) DO UPDATE SET
           discipline_id = EXCLUDED.discipline_id,
           name = EXCLUDED.name,
           min_age = EXCLUDED.min_age,
           max_age = EXCLUDED.max_age,
           gender = EXCLUDED.gender
         RETURNING *`,
        [id, d.disciplineId || null, d.name, d.minAge, d.maxAge, d.gender || 'MIXTO']
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.post('/academy/facilities', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const parsed = facilitySchema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Sede inválida.');
      const d = parsed.data;
      const id = d.id || newId('fac');
      const { rows } = await db.query(
        `INSERT INTO facilities (id, name, address, city, field_type, capacity)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (id) DO UPDATE SET
           name = EXCLUDED.name,
           address = EXCLUDED.address,
           city = EXCLUDED.city,
           field_type = EXCLUDED.field_type,
           capacity = EXCLUDED.capacity
         RETURNING *`,
        [id, d.name, d.address || '', d.city || 'Chiclayo', d.fieldType || '', d.capacity ?? 30]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  // Training groups (scoped by role)
  router.get('/academy/groups', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM training_groups ORDER BY name ASC LIMIT 200');
        return res.json({ items: rows });
      }
      if (ctx.role === 'TEACHER') {
        const { rows } = await db.query('SELECT * FROM training_groups WHERE teacher_uid = $1 ORDER BY name ASC LIMIT 200', [
          ctx.uid,
        ]);
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query(
          `SELECT tg.* FROM training_groups tg
           INNER JOIN student_profiles sp ON sp.group_id = tg.id
           WHERE sp.uid = $1 LIMIT 50`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      if (ctx.role === 'PARENT') {
        if (!(await isParentPortalEnabled(db))) {
          throw Errors.serviceDisabled('PARENT_PORTAL_DISABLED', 'El portal para padres está deshabilitado.');
        }
        const { rows } = await db.query(
          `SELECT DISTINCT tg.* FROM training_groups tg
           INNER JOIN student_profiles sp ON sp.group_id = tg.id
           INNER JOIN guardian_links gl ON gl.student_uid = sp.uid
           WHERE gl.parent_uid = $1
             AND gl.status = 'ACTIVE'
             AND ${activeGuardianConsentExistsSql('gl.parent_uid', 'gl.student_uid')}
           LIMIT 100`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      throw Errors.forbidden();
    } catch (err) {
      next(err);
    }
  });

  router.post('/academy/groups', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const parsed = groupSchema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Grupo inválido.', parsed.error.flatten());
      const d = parsed.data;
      const id = d.id || newId('grp');
      const created = await db.transaction(async (tx) => {
        const { rows } = await tx.query(
          `INSERT INTO training_groups (id, name, discipline_id, category_id, facility_id, teacher_uid, schedule_summary, monthly_fee_pen, max_capacity)
           VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
           ON CONFLICT (id) DO UPDATE SET
             name = EXCLUDED.name,
             discipline_id = EXCLUDED.discipline_id,
             category_id = COALESCE(EXCLUDED.category_id, training_groups.category_id),
             facility_id = COALESCE(EXCLUDED.facility_id, training_groups.facility_id),
             teacher_uid = COALESCE(EXCLUDED.teacher_uid, training_groups.teacher_uid),
             schedule_summary = CASE WHEN EXCLUDED.schedule_summary <> '' THEN EXCLUDED.schedule_summary ELSE training_groups.schedule_summary END,
             monthly_fee_pen = EXCLUDED.monthly_fee_pen,
             max_capacity = EXCLUDED.max_capacity,
             updated_at = NOW()
           RETURNING *`,
          [
            id,
            d.name,
            d.disciplineId,
            d.categoryId || null,
            d.facilityId || null,
            d.teacherUid || null,
            d.scheduleSummary || '',
            d.monthlyFeePen ?? 120,
            d.maxCapacity ?? 25,
          ]
        );
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'GROUP_CREATED',
          entityType: 'TRAINING_GROUP',
          entityId: id,
          newSummary: `Grupo ${d.name} disciplina=${d.disciplineId}`,
          correlationId: req.correlationId,
        });
        return rows[0];
      });
      res.status(201).json({ item: created });
    } catch (err) {
      next(err);
    }
  });

  // Students scoped list & single profile check
  router.get('/academy/students', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM student_profiles ORDER BY full_name ASC LIMIT 500');
        return res.json({ items: rows });
      }
      if (ctx.role === 'TEACHER') {
        const { rows } = await db.query(
          `SELECT sp.* FROM student_profiles sp
           INNER JOIN training_groups tg ON tg.id = sp.group_id
           WHERE tg.teacher_uid = $1 ORDER BY sp.full_name ASC LIMIT 300`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query('SELECT * FROM student_profiles WHERE uid = $1', [ctx.uid]);
        return res.json({ items: rows });
      }
      if (ctx.role === 'PARENT') {
        if (!(await isParentPortalEnabled(db))) {
          throw Errors.serviceDisabled('PARENT_PORTAL_DISABLED', 'El portal para padres está deshabilitado.');
        }
        const { rows } = await db.query(
          `SELECT sp.* FROM student_profiles sp
           INNER JOIN guardian_links gl ON gl.student_uid = sp.uid
           WHERE gl.parent_uid = $1
             AND gl.status = 'ACTIVE'
             AND ${activeGuardianConsentExistsSql('gl.parent_uid', 'gl.student_uid')}
           LIMIT 50`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      throw Errors.forbidden();
    } catch (err) {
      next(err);
    }
  });

  router.get('/academy/students/:studentUid', requireActiveUser, async (req, res, next) => {
    try {
      const studentUid = String(req.params.studentUid);
      await assertStudentScopeAccess(db, req.userCtx!, studentUid, {
        allowTeacher: true,
        parentScope: 'ANY',
      });
      const { rows } = await db.query('SELECT * FROM student_profiles WHERE uid = $1', [studentUid]);
      if (!rows[0]) throw Errors.notFound('Alumno no encontrado.');
      res.json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  router.get('/academy/teachers', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM teacher_profiles ORDER BY full_name ASC LIMIT 200');
        return res.json({ items: rows });
      }
      if (ctx.role === 'TEACHER') {
        const { rows } = await db.query('SELECT * FROM teacher_profiles WHERE uid = $1', [ctx.uid]);
        return res.json({ items: rows });
      }
      throw Errors.forbidden();
    } catch (err) {
      next(err);
    }
  });

  router.get(
    '/academy/enrollment-requests',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN'),
    async (_req, res, next) => {
      try {
        const { rows } = await db.query('SELECT * FROM enrollment_requests ORDER BY created_at DESC LIMIT 200');
        res.json({ items: rows });
      } catch (err) {
        next(err);
      }
    }
  );

  // Guardians portal links & consents
  router.get('/guardians/links', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM guardian_links ORDER BY created_at DESC LIMIT 300');
        return res.json({ items: rows });
      }
      if (ctx.role === 'PARENT') {
        if (!(await isParentPortalEnabled(db))) {
          throw Errors.serviceDisabled('PARENT_PORTAL_DISABLED', 'El portal para padres está deshabilitado.');
        }
        const { rows } = await db.query(
          'SELECT * FROM guardian_links WHERE parent_uid = $1 ORDER BY created_at DESC LIMIT 50',
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      throw Errors.forbidden();
    } catch (err) {
      next(err);
    }
  });

  router.post('/guardians/links', requireActiveUser, requireRoles('SUPER_ADMIN', 'ADMIN'), async (req, res, next) => {
    try {
      const parsed = guardianLinkSchema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Vínculo parental inválido.');
      const d = parsed.data;
      const id = newId('gl');
      const item = await db.transaction(async (tx) => {
        const { rows } = await tx.query(
          `INSERT INTO guardian_links (
             id, parent_uid, student_uid, relationship, status, can_view_finance, can_view_attendance, can_view_performance, approved_by_uid
           ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
           ON CONFLICT (parent_uid, student_uid) DO UPDATE SET
             status = EXCLUDED.status,
             can_view_finance = EXCLUDED.can_view_finance,
             can_view_attendance = EXCLUDED.can_view_attendance,
             can_view_performance = EXCLUDED.can_view_performance,
             approved_by_uid = EXCLUDED.approved_by_uid,
             updated_at = NOW()
           RETURNING *`,
          [
            id,
            d.parentUid,
            d.studentUid,
            d.relationship || 'PADRE_MADRE',
            d.status || 'ACTIVE',
            d.canViewFinance ?? true,
            d.canViewAttendance ?? true,
            d.canViewPerformance ?? true,
            req.userCtx!.uid,
          ]
        );
        await recordAuditLog(tx, {
          actorUid: req.userCtx!.uid,
          actorEmail: req.userCtx!.email,
          actorRole: req.userCtx!.role,
          action: 'GUARDIAN_LINK_UPSERTED',
          entityType: 'GUARDIAN_LINK',
          entityId: rows[0]!.id as string,
          newSummary: `parent=${d.parentUid} student=${d.studentUid} status=${d.status || 'ACTIVE'}`,
          correlationId: req.correlationId,
        });
        return rows[0];
      });
      res.status(201).json({ item });
    } catch (err) {
      next(err);
    }
  });

  router.post('/guardians/consents', requireActiveUser, requireRoles('PARENT'), async (req, res, next) => {
    try {
      if (!(await isParentPortalEnabled(db))) {
        throw Errors.serviceDisabled('PARENT_PORTAL_DISABLED', 'El portal para padres está deshabilitado.');
      }
      const parsed = guardianConsentSchema.safeParse(req.body);
      if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Consentimiento inválido.');
      const d = parsed.data;
      const { rows: links } = await db.query(
        "SELECT id FROM guardian_links WHERE parent_uid = $1 AND student_uid = $2 AND status = 'ACTIVE'",
        [req.userCtx!.uid, d.studentUid]
      );
      if (!links[0]) {
        throw Errors.forbidden('GUARDIAN_LINK_REQUIRED', 'No existe un vínculo activo para este alumno.');
      }
      const id = newId('gc');
      const { rows } = await db.query(
        `INSERT INTO guardian_consents (id, parent_uid, student_uid, consent_version, accepted, accepted_at, revoked_at)
         VALUES ($1, $2, $3, $4, $5, NOW(), CASE WHEN $5 THEN NULL ELSE NOW() END)
         ON CONFLICT (parent_uid, student_uid, consent_version) DO UPDATE SET
           accepted = EXCLUDED.accepted,
           revoked_at = CASE WHEN EXCLUDED.accepted THEN NULL ELSE NOW() END
         RETURNING *`,
        [id, req.userCtx!.uid, d.studentUid, d.consentVersion, d.accepted]
      );
      res.status(201).json({ item: rows[0] });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
