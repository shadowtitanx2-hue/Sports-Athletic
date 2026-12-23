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

export function isAdminRole(role: UserRole): boolean {
  return role === 'SUPER_ADMIN' || role === 'ADMIN';
}

export async function isParentPortalEnabled(db: DbClient): Promise<boolean> {
  const { rows } = await db.query<{ parent_portal_enabled: boolean }>(
    "SELECT parent_portal_enabled FROM app_settings WHERE id = 'main'"
  );
  return Boolean(rows[0]?.parent_portal_enabled);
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
