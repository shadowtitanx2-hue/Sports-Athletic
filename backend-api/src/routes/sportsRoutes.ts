import { Router, type RequestHandler } from 'express';
import { z } from 'zod';
import type { DbClient } from '../db/pool.js';
import { Errors } from '../errors.js';
import { recordAuditLog } from '../audit/auditService.js';
import {
  assertStudentScopeAccess,
  assertTeacherCanAccessStudent,
  assertTeacherOwnsGroup,
  isAdminRole,
  newId,
} from '../auth/ownership.js';
import { requireRoles } from '../middleware/authMiddleware.js';

const trainingPlanSchema = z.object({
  groupId: z.string().trim().min(2).max(80),
  title: z.string().trim().min(2).max(160),
  objective: z.string().trim().max(400).optional(),
  microcycle: z.string().trim().max(80).optional(),
  sessionDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
  drills: z.array(z.record(z.string(), z.unknown())).max(30).optional(),
  status: z.enum(['DRAFT', 'PUBLISHED', 'COMPLETED', 'ARCHIVED']).optional(),
});

const evaluationSchema = z.object({
  studentUid: z.string().trim().min(3).max(128),
  groupId: z.string().trim().min(2).max(80),
  technicalScore: z.number().min(0).max(20),
  tacticalScore: z.number().min(0).max(20),
  physicalScore: z.number().min(0).max(20),
  attitudeScore: z.number().min(0).max(20),
  comments: z.string().trim().max(500).optional(),
});

const incidentSchema = z.object({
  studentUid: z.string().trim().min(3).max(128),
  groupId: z.string().trim().min(2).max(80),
  severity: z.enum(['LOW', 'MEDIUM', 'HIGH']),
  category: z.string().trim().max(40).optional(),
  description: z.string().trim().min(3).max(600),
});

const tournamentMatchScoreSchema = z.object({
  homeScore: z.number().int().min(0).max(99),
  awayScore: z.number().int().min(0).max(99),
  status: z.enum(['SCHEDULED', 'LIVE', 'FINISHED', 'POSTPONED']).optional(),
  expectedVersion: z.number().int().min(1),
});

const liveSessionSchema = z.object({
  title: z.string().trim().min(2).max(160),
  groupId: z.string().trim().max(80).optional().nullable(),
  disciplineId: z.string().trim().max(80).optional().nullable(),
  homeTeam: z.string().trim().min(1).max(80).optional(),
  awayTeam: z.string().trim().min(1).max(80).optional(),
});

export function createSportsRoutes(db: DbClient, requireActiveUser: RequestHandler): Router {
  const router = Router();

  router.get('/sports/training-plans', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM training_plans ORDER BY session_date DESC LIMIT 200');
        return res.json({ items: rows });
      }
      if (ctx.role === 'TEACHER') {
        const { rows } = await db.query('SELECT * FROM training_plans WHERE teacher_uid = $1 ORDER BY session_date DESC', [
          ctx.uid,
        ]);
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query(
          `SELECT tp.* FROM training_plans tp
           INNER JOIN student_profiles sp ON sp.group_id = tp.group_id
           WHERE sp.uid = $1 AND tp.status IN ('PUBLISHED', 'COMPLETED')
           ORDER BY tp.session_date DESC`,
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
    '/sports/training-plans',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (req, res, next) => {
      try {
        const parsed = trainingPlanSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Plan de entrenamiento inválido.');
        const d = parsed.data;
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(db, req.userCtx!.uid, d.groupId);
        }
        const { rows: gRows } = await db.query<{ teacher_uid: string | null }>(
          'SELECT teacher_uid FROM training_groups WHERE id = $1',
          [d.groupId]
        );
        const teacherUid = req.userCtx!.role === 'TEACHER' ? req.userCtx!.uid : gRows[0]?.teacher_uid || req.userCtx!.uid;
        const id = newId('tpl');
        const { rows } = await db.query(
          `INSERT INTO training_plans (id, group_id, teacher_uid, title, objective, microcycle, session_date, drills_json, status)
           VALUES ($1, $2, $3, $4, $5, $6, $7::date, $8::jsonb, $9) RETURNING *`,
          [
            id,
            d.groupId,
            teacherUid,
            d.title,
            d.objective || '',
            d.microcycle || '',
            d.sessionDate,
            JSON.stringify(d.drills || []),
            d.status || 'PUBLISHED',
          ]
        );
        res.status(201).json({ item: rows[0] });
      } catch (err) {
        next(err);
      }
    }
  );

  router.get('/sports/evaluations', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      const studentUid = typeof req.query.studentUid === 'string' ? req.query.studentUid.trim() : '';
      if (studentUid) {
        await assertStudentScopeAccess(db, ctx, studentUid, { allowTeacher: true, parentScope: 'PERFORMANCE' });
        const { rows } = await db.query(
          'SELECT * FROM sport_evaluations WHERE student_uid = $1 ORDER BY evaluated_at DESC LIMIT 100',
          [studentUid]
        );
        return res.json({ items: rows });
      }
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM sport_evaluations ORDER BY evaluated_at DESC LIMIT 200');
        return res.json({ items: rows });
      }
      if (ctx.role === 'TEACHER') {
        const { rows } = await db.query(
          `SELECT se.* FROM sport_evaluations se
           INNER JOIN training_groups tg ON tg.id = se.group_id
           WHERE tg.teacher_uid = $1 ORDER BY se.evaluated_at DESC LIMIT 200`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query(
          'SELECT * FROM sport_evaluations WHERE student_uid = $1 ORDER BY evaluated_at DESC LIMIT 100',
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
    '/sports/evaluations',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (req, res, next) => {
      try {
        const parsed = evaluationSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Evaluación inválida.');
        const d = parsed.data;
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(db, req.userCtx!.uid, d.groupId);
          await assertTeacherCanAccessStudent(db, req.userCtx!.uid, d.studentUid);
        }
        const overall = Number(
          ((d.technicalScore + d.tacticalScore + d.physicalScore + d.attitudeScore) / 4).toFixed(2)
        );
        const id = newId('eval');
        const { rows } = await db.query(
          `INSERT INTO sport_evaluations (
             id, student_uid, group_id, teacher_uid, technical_score, tactical_score,
             physical_score, attitude_score, overall_score, comments
           ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10) RETURNING *`,
          [
            id,
            d.studentUid,
            d.groupId,
            req.userCtx!.uid,
            d.technicalScore,
            d.tacticalScore,
            d.physicalScore,
            d.attitudeScore,
            overall,
            d.comments || '',
          ]
        );
        res.status(201).json({ item: rows[0] });
      } catch (err) {
        next(err);
      }
    }
  );

  router.post(
    '/sports/incidents',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (req, res, next) => {
      try {
        const parsed = incidentSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Incidencia inválida.');
        const d = parsed.data;
        if (req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(db, req.userCtx!.uid, d.groupId);
          await assertTeacherCanAccessStudent(db, req.userCtx!.uid, d.studentUid);
        }
        const id = newId('inc');
        const { rows } = await db.query(
          `INSERT INTO sport_incidents (id, student_uid, group_id, reported_by_uid, severity, category, description)
           VALUES ($1, $2, $3, $4, $5, $6, $7) RETURNING *`,
          [id, d.studentUid, d.groupId, req.userCtx!.uid, d.severity, d.category || 'INJURY', d.description]
        );
        res.status(201).json({ item: rows[0] });
      } catch (err) {
        next(err);
      }
    }
  );

  router.get('/sports/achievements', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      const studentUid = typeof req.query.studentUid === 'string' ? req.query.studentUid.trim() : '';
      if (studentUid) {
        await assertStudentScopeAccess(db, ctx, studentUid, { allowTeacher: true, parentScope: 'PERFORMANCE' });
        const { rows } = await db.query(
          'SELECT * FROM student_achievements WHERE student_uid = $1 ORDER BY awarded_at DESC',
          [studentUid]
        );
        return res.json({ items: rows });
      }
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM student_achievements ORDER BY awarded_at DESC LIMIT 200');
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query(
          'SELECT * FROM student_achievements WHERE student_uid = $1 ORDER BY awarded_at DESC',
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      throw Errors.forbidden();
    } catch (err) {
      next(err);
    }
  });

  // Live sports sessions
  router.get('/sports/live-sessions', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM live_sports_sessions ORDER BY updated_at DESC LIMIT 50');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.post(
    '/sports/live-sessions',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (req, res, next) => {
      try {
        const parsed = liveSessionSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Sesión en vivo inválida.');
        const d = parsed.data;
        if (d.groupId && req.userCtx!.role === 'TEACHER') {
          await assertTeacherOwnsGroup(db, req.userCtx!.uid, d.groupId);
        }
        const id = newId('live');
        const { rows } = await db.query(
          `INSERT INTO live_sports_sessions (id, title, group_id, discipline_id, home_team, away_team, status, created_by_uid, started_at)
           VALUES ($1, $2, $3, $4, $5, $6, 'LIVE', $7, NOW()) RETURNING *`,
          [id, d.title, d.groupId || null, d.disciplineId || null, d.homeTeam || 'Sports Athletic', d.awayTeam || 'Rival', req.userCtx!.uid]
        );
        res.status(201).json({ item: rows[0] });
      } catch (err) {
        next(err);
      }
    }
  );

  // Tournament matches optimistic version lock prevents stale concurrent result overwrite
  router.patch(
    '/sports/tournament-matches/:matchId/score',
    requireActiveUser,
    requireRoles('SUPER_ADMIN', 'ADMIN', 'TEACHER'),
    async (req, res, next) => {
      try {
        const matchId = String(req.params.matchId);
        const parsed = tournamentMatchScoreSchema.safeParse(req.body);
        if (!parsed.success) throw Errors.badRequest('VALIDATION_ERROR', 'Marcador inválido.');
        const d = parsed.data;

        const updated = await db.transaction(async (tx) => {
          const { rows } = await tx.query<{
            id: string;
            result_version: number;
            home_team_id: string;
            away_team_id: string;
          }>(
            'SELECT id, result_version, home_team_id, away_team_id FROM tournament_matches WHERE id = $1 FOR UPDATE',
            [matchId]
          );
          const match = rows[0];
          if (!match) throw Errors.notFound('Partido no encontrado.');
          if (req.userCtx!.role === 'TEACHER') {
            const { rows: teamOwnerRows } = await tx.query<{ owned_count: string }>(
              `SELECT COUNT(*)::text AS owned_count
               FROM tournament_teams tt
               INNER JOIN training_groups tg ON tg.id = tt.group_id
               WHERE tt.id IN ($1, $2) AND tg.teacher_uid = $3`,
              [match.home_team_id, match.away_team_id, req.userCtx!.uid]
            );
            if (Number(teamOwnerRows[0]?.owned_count ?? '0') < 1) {
              throw Errors.forbidden(
                'GROUP_OWNERSHIP_REQUIRED',
                'Solo puedes registrar marcadores de partidos en los que participa un grupo asignado a tu cargo.'
              );
            }
          }
          if (match.result_version !== d.expectedVersion) {
            throw Errors.conflict(
              'OPTIMISTIC_LOCK_CONFLICT',
              `El marcador fue actualizado por otro usuario (versión actual=${match.result_version}).`
            );
          }
          const { rows: uRows } = await tx.query(
            `UPDATE tournament_matches
             SET home_score = $1, away_score = $2, status = $3, result_version = result_version + 1,
                 updated_by_uid = $4, updated_at = NOW()
             WHERE id = $5 RETURNING *`,
            [d.homeScore, d.awayScore, d.status || 'FINISHED', req.userCtx!.uid, matchId]
          );
          await recordAuditLog(tx, {
            actorUid: req.userCtx!.uid,
            actorEmail: req.userCtx!.email,
            actorRole: req.userCtx!.role,
            action: 'TOURNAMENT_MATCH_SCORED',
            entityType: 'TOURNAMENT_MATCH',
            entityId: matchId,
            newSummary: `${d.homeScore}-${d.awayScore} v${match.result_version + 1}`,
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

  router.get('/sports/rankings', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM player_rankings ORDER BY rank_position ASC LIMIT 100');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/sports/challenges', requireActiveUser, async (_req, res, next) => {
    try {
      const { rows } = await db.query('SELECT * FROM academy_challenges WHERE active = TRUE ORDER BY created_at DESC');
      res.json({ items: rows });
    } catch (err) {
      next(err);
    }
  });

  router.get('/sports/call-ups', requireActiveUser, async (req, res, next) => {
    try {
      const ctx = req.userCtx!;
      if (isAdminRole(ctx.role)) {
        const { rows } = await db.query('SELECT * FROM team_call_ups ORDER BY event_date DESC LIMIT 100');
        return res.json({ items: rows });
      }
      if (ctx.role === 'TEACHER') {
        const { rows } = await db.query(
          `SELECT tcu.* FROM team_call_ups tcu
           INNER JOIN training_groups tg ON tg.id = tcu.group_id
           WHERE tg.teacher_uid = $1 ORDER BY tcu.event_date DESC`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      if (ctx.role === 'STUDENT') {
        const { rows } = await db.query(
          `SELECT tcu.* FROM team_call_ups tcu
           INNER JOIN student_profiles sp ON sp.group_id = tcu.group_id
           WHERE sp.uid = $1 ORDER BY tcu.event_date DESC`,
          [ctx.uid]
        );
        return res.json({ items: rows });
      }
      throw Errors.forbidden();
    } catch (err) {
      next(err);
    }
  });

  return router;
}
