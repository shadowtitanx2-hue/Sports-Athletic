import { Router } from 'express';
import { z } from 'zod';
import type { DbClient } from '../db/pool.js';
import { Errors } from '../errors.js';
import { newId } from '../auth/ownership.js';

const enrollmentSchema = z.object({
  applicantName: z.string().trim().min(2).max(120),
  applicantEmail: z.string().trim().email().max(160).optional().or(z.literal('')),
  applicantPhone: z.string().trim().min(6).max(32),
  studentAge: z.number().int().min(3).max(99).optional(),
  disciplineId: z.string().trim().max(80).optional(),
  preferredSchedule: z.string().trim().max(160).optional(),
  notes: z.string().trim().max(500).optional(),
});

function maskPublicStudentName(raw: unknown): string {
  const clean = typeof raw === 'string' ? raw.trim().replace(/\s+/g, ' ') : '';
  if (!clean) return 'Atleta';
  const parts = clean.split(' ');
  const first = parts[0] || 'Atleta';
  if (parts.length === 1) return first;
  const lastInitial = (parts[parts.length - 1] || '').charAt(0).toUpperCase();
  return lastInitial ? `${first} ${lastInitial}.` : first;
}

export function createPublicRoutes(db: DbClient): Router {
  const router = Router();

  router.get('/health', async (_req, res, next) => {
    try {
      await db.query('SELECT 1 AS ok');
      res.json({ status: 'ok', database: db.driverName, apiVersion: 'v1' });
    } catch (err) {
      next(err);
    }
  });

  // Strictly sanitized public projection of app_settings (no secrets, no Izipay keys, no fees/reminders)
  router.get('/public/app-status', async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        `SELECT academy_name, timezone, primary_phone, maintenance_enabled,
                maintenance_message, maintenance_estimated_return,
                whatsapp_number, whatsapp_initial_message, official_contact_info,
                sports_tops_visible_to_students, sports_tops_visible_to_teachers, updated_at
         FROM app_settings WHERE id = 'main'`
      );
      const s = rows[0] || {};
      res.json({
        academyName: s.academy_name ?? 'Sports Athletic Lambayeque',
        timezone: s.timezone ?? 'America/Lima',
        primaryPhone: s.primary_phone ?? '',
        maintenanceEnabled: Boolean(s.maintenance_enabled),
        maintenanceMessage: s.maintenance_message ?? '',
        maintenanceEstimatedReturn: s.maintenance_estimated_return ?? '',
        whatsappNumber: s.whatsapp_number ?? '',
        whatsappInitialMessage: s.whatsapp_initial_message ?? '',
        officialContactInfo: s.official_contact_info ?? '',
        sportsTopsVisibleToStudents: s.sports_tops_visible_to_students ?? true,
        sportsTopsVisibleToTeachers: s.sports_tops_visible_to_teachers ?? true,
        updatedAt: s.updated_at ?? null,
      });
    } catch (err) {
      next(err);
    }
  });

  router.get('/public/website-content', async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        `SELECT id, section, title, subtitle, body, cta_label, cta_url, image_url, sort_order, updated_at
         FROM website_content WHERE published = TRUE ORDER BY sort_order ASC, id ASC LIMIT 100`
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/public/disciplines', async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        `SELECT id, name, slug, description, icon_name, active, monthly_fee_pen
         FROM disciplines WHERE active = TRUE ORDER BY name ASC LIMIT 100`
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/public/categories', async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        `SELECT id, discipline_id, name, min_age, max_age, gender, active
         FROM categories WHERE active = TRUE ORDER BY min_age ASC, name ASC LIMIT 100`
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/public/facilities', async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        `SELECT id, name, address, city, field_type, capacity, active
         FROM facilities WHERE active = TRUE ORDER BY name ASC LIMIT 100`
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/public/events', async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        `SELECT id, title, description, event_date, end_date, location, discipline_id, image_url
         FROM events WHERE public_visible = TRUE ORDER BY event_date ASC LIMIT 100`
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/public/tournaments', async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        `SELECT id, name, discipline_id, category_id, start_date, end_date, location, status
         FROM tournaments WHERE public_visible = TRUE ORDER BY start_date DESC LIMIT 100`
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/public/reviews', async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        `SELECT id, author_name, rating, comment, created_at
         FROM reviews WHERE published = TRUE ORDER BY created_at DESC LIMIT 50`
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/public/sports-tv', async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        `SELECT id, title, description, video_url, thumbnail_url, discipline_id, created_at
         FROM sports_tv_items WHERE public_visible = TRUE ORDER BY created_at DESC LIMIT 50`
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/public/sports-tops', async (_req, res, next) => {
    try {
      const { rows } = await db.query<{
        id: string;
        period_key: string;
        discipline_id: string | null;
        student_name: string;
        metric_label: string;
        metric_value: string | number;
        rank_position: number;
      }>(
        `SELECT id, period_key, discipline_id, student_name, metric_label, metric_value, rank_position
         FROM sports_tops_entries WHERE published = TRUE ORDER BY rank_position ASC LIMIT 50`
      );
      res.json({
        items: rows.map((r) => ({
          ...r,
          student_name: maskPublicStudentName(r.student_name),
        })),
      });
    } catch (err) {
      next(err);
    }
  });

  router.get('/public/institutional-documents', async (_req, res, next) => {
    try {
      const { rows } = await db.query(
        `SELECT id, title, category, content, document_url, version, audience, updated_at
         FROM institutional_documents WHERE published = TRUE AND audience IN ('ALL', 'PUBLIC')
         ORDER BY updated_at DESC LIMIT 100`
      );
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post('/public/enrollment-requests', async (req, res, next) => {
    try {
      const parsed = enrollmentSchema.safeParse(req.body);
      if (!parsed.success) {
        throw Errors.badRequest('VALIDATION_ERROR', 'Datos de inscripción inválidos.', parsed.error.flatten());
      }
      const d = parsed.data;
      const id = newId('enr');
      await db.query(
        `INSERT INTO enrollment_requests (
           id, applicant_name, applicant_email, applicant_phone, student_age,
           discipline_id, preferred_schedule, notes, status
         ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, 'PENDING')`,
        [
          id,
          d.applicantName,
          d.applicantEmail || '',
          d.applicantPhone,
          d.studentAge ?? null,
          d.disciplineId || null,
          d.preferredSchedule || '',
          d.notes || '',
        ]
      );
      res.status(201).json({ id, status: 'PENDING' });
    } catch (err) {
      next(err);
    }
  });

  return router;
}
