import crypto from 'node:crypto';
import type { DbClient } from '../db/pool.js';
import type { UserRole } from '../config.js';
import { Errors } from '../errors.js';

export const USER_QUOTA_LIMITS = {
  ADMIN: 5,
  TEACHER: 30,
  STUDENT: 400,
  PARENT: 400,
} as const;

export function newId(prefix: string): string {
  return `${prefix}_${crypto.randomBytes(8).toString('hex')}`;
}

export function sha256Hex(raw: string): string {
  return crypto.createHash('sha256').update(raw).digest('hex');
}

export function constantTimeEqualHex(a: string, b: string): boolean {
  const normA = a.trim().toLowerCase();
  const normB = b.trim().toLowerCase();
  if (normA.length === 0 || normA.length !== normB.length) return false;
  if (!/^[0-9a-f]+$/.test(normA) || !/^[0-9a-f]+$/.test(normB)) return false;
  return crypto.timingSafeEqual(Buffer.from(normA, 'hex'), Buffer.from(normB, 'hex'));
}

export function generateSecureAccessCode(): string {
  const partA = crypto.randomBytes(4).toString('hex').toUpperCase();
  const partB = crypto.randomBytes(4).toString('hex').toUpperCase();
  return `SAL-${partA}-${partB}`;
}

export async function enforceAndIncrementQuota(
  tx: DbClient,
  role: 'ADMIN' | 'TEACHER' | 'STUDENT' | 'PARENT'
): Promise<void> {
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
  await tx.query(
    `UPDATE user_creation_quotas SET ${col} = ${col} + 1, updated_at = NOW() WHERE scope = 'GLOBAL'`
  );
}

export function isAdminRole(role: UserRole): boolean {
  return role === 'SUPER_ADMIN' || role === 'ADMIN';
}

export async function isParentPortalEnabled(db: DbClient): Promise<boolean> {
  const { rows } = await db.query<{ parent_portal_enabled: boolean }>(
    "SELECT parent_portal_enabled FROM app_settings WHERE id = 'main'"
  );
  return Boolean(rows[0]?.parent_portal_enabled);
}

/**
 * Matches assertParentCanAccessStudent: requires the latest guardian_consents
 * record for (parent_uid, student_uid) to have accepted = TRUE and revoked_at IS NULL.
 */
export function activeGuardianConsentExistsSql(parentExpr: string, studentExpr: string): string {
  return `EXISTS (
    SELECT 1 FROM (
      SELECT accepted, revoked_at
      FROM guardian_consents
      WHERE parent_uid = ${parentExpr} AND student_uid = ${studentExpr}
      ORDER BY accepted_at DESC
      LIMIT 1
    ) latest_gc
    WHERE latest_gc.accepted = TRUE AND latest_gc.revoked_at IS NULL
  )`;
}

export async function assertTeacherOwnsGroup(
  db: DbClient,
  teacherUid: string,
  groupId: string
): Promise<void> {
  const { rows } = await db.query<{ teacher_uid: string | null }>(
    'SELECT teacher_uid FROM training_groups WHERE id = $1',
    [groupId]
  );
  const group = rows[0];
  if (!group) {
    throw Errors.notFound('Grupo de entrenamiento no encontrado.');
  }
  if (group.teacher_uid !== teacherUid) {
    throw Errors.forbidden('GROUP_OWNERSHIP_REQUIRED', 'Solo puedes operar sobre grupos asignados a tu cargo.');
  }
}

export async function assertTeacherCanAccessStudent(
  db: DbClient,
  teacherUid: string,
  studentUid: string
): Promise<{ groupId: string | null }> {
  const { rows } = await db.query<{ group_id: string | null; teacher_uid: string | null }>(
    `SELECT sp.group_id, tg.teacher_uid
     FROM student_profiles sp
     LEFT JOIN training_groups tg ON tg.id = sp.group_id
     WHERE sp.uid = $1`,
    [studentUid]
  );
  const row = rows[0];
  if (!row) {
    throw Errors.notFound('Perfil de alumno no encontrado.');
  }
  if (!row.group_id || row.teacher_uid !== teacherUid) {
    throw Errors.forbidden('STUDENT_NOT_IN_TEACHER_GROUP', 'El alumno no pertenece a tus grupos asignados.');
  }
  return { groupId: row.group_id };
}

export async function assertParentCanAccessStudent(
  db: DbClient,
  parentUid: string,
  studentUid: string,
  scope: 'FINANCE' | 'ATTENDANCE' | 'PERFORMANCE' | 'ANY'
): Promise<void> {
  const portalEnabled = await isParentPortalEnabled(db);
  if (!portalEnabled) {
    throw Errors.serviceDisabled('PARENT_PORTAL_DISABLED', 'El portal para padres está deshabilitado.');
  }
  const { rows } = await db.query<{
    status: string;
    can_view_finance: boolean;
    can_view_attendance: boolean;
    can_view_performance: boolean;
    consent_accepted: boolean | null;
    consent_revoked_at: string | null;
  }>(
    `SELECT gl.status, gl.can_view_finance, gl.can_view_attendance, gl.can_view_performance,
            gc.accepted AS consent_accepted, gc.revoked_at AS consent_revoked_at
     FROM guardian_links gl
     LEFT JOIN LATERAL (
       SELECT accepted, revoked_at
       FROM guardian_consents
       WHERE parent_uid = gl.parent_uid AND student_uid = gl.student_uid
       ORDER BY accepted_at DESC
       LIMIT 1
     ) gc ON TRUE
     WHERE gl.parent_uid = $1 AND gl.student_uid = $2`,
    [parentUid, studentUid]
  );
  const link = rows[0];
  if (!link || link.status !== 'ACTIVE') {
    throw Errors.forbidden('GUARDIAN_LINK_REQUIRED', 'No tienes vinculación activa con este estudiante.');
  }
  if (!link.consent_accepted || link.consent_revoked_at) {
    throw Errors.forbidden('GUARDIAN_CONSENT_REQUIRED', 'Falta consentimiento parental vigente.');
  }
  if (scope === 'FINANCE' && !link.can_view_finance) {
    throw Errors.forbidden('GUARDIAN_SCOPE_DENIED', 'Sin permiso para consultar finanzas de este alumno.');
  }
  if (scope === 'ATTENDANCE' && !link.can_view_attendance) {
    throw Errors.forbidden('GUARDIAN_SCOPE_DENIED', 'Sin permiso para consultar asistencia de este alumno.');
  }
  if (scope === 'PERFORMANCE' && !link.can_view_performance) {
    throw Errors.forbidden('GUARDIAN_SCOPE_DENIED', 'Sin permiso para consultar rendimiento de este alumno.');
  }
}

export async function assertStudentScopeAccess(
  db: DbClient,
  actor: { uid: string; role: UserRole },
  targetStudentUid: string,
  opts: { allowTeacher?: boolean; parentScope?: 'FINANCE' | 'ATTENDANCE' | 'PERFORMANCE' | 'ANY' | false }
): Promise<void> {
  if (isAdminRole(actor.role)) return;
  if (actor.role === 'STUDENT') {
    if (actor.uid !== targetStudentUid) {
      throw Errors.forbidden('CROSS_STUDENT_DENIED', 'No puedes acceder a información de otro alumno.');
    }
    return;
  }
  if (actor.role === 'PARENT') {
    if (opts.parentScope === false) {
      throw Errors.forbidden('PARENT_ACCESS_DENIED', 'Operación no permitida para apoderados.');
    }
    await assertParentCanAccessStudent(db, actor.uid, targetStudentUid, opts.parentScope || 'ANY');
    return;
  }
  if (actor.role === 'TEACHER') {
    if (!opts.allowTeacher) {
      throw Errors.forbidden('TEACHER_ACCESS_DENIED', 'Rol docente sin acceso a este módulo.');
    }
    await assertTeacherCanAccessStudent(db, actor.uid, targetStudentUid);
    return;
  }
  throw Errors.forbidden('ROLE_FORBIDDEN', 'Acceso denegado para este rol.');
}
