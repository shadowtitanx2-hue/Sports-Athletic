import type { DbClient } from '../db/pool.js';

export type FirestoreDocRecord = Record<string, unknown> & { id?: string };

export interface FirestoreExportBundle {
  exportedAtIso?: string;
  sourceProjectId?: string;
  sourceDatabaseId?: string;
  collections: {
    appSettings?: FirestoreDocRecord[];
    websiteContent?: FirestoreDocRecord[];
    users?: FirestoreDocRecord[];
    teacherProfiles?: FirestoreDocRecord[];
    studentProfiles?: FirestoreDocRecord[];
    disciplines?: FirestoreDocRecord[];
    categories?: FirestoreDocRecord[];
    facilities?: FirestoreDocRecord[];
    trainingGroups?: FirestoreDocRecord[];
    invites?: FirestoreDocRecord[];
    adminAccessCodes?: FirestoreDocRecord[];
    guardianLinks?: FirestoreDocRecord[];
    guardianConsents?: FirestoreDocRecord[];
    enrollmentRequests?: FirestoreDocRecord[];
    events?: FirestoreDocRecord[];
    scheduleTemplates?: FirestoreDocRecord[];
    classSessions?: FirestoreDocRecord[];
    scheduleChangeRequests?: FirestoreDocRecord[];
    attendanceRecords?: FirestoreDocRecord[];
    studentFees?: FirestoreDocRecord[];
    izipayTransactions?: FirestoreDocRecord[];
    trainingPlans?: FirestoreDocRecord[];
    sportEvaluations?: FirestoreDocRecord[];
    sportIncidents?: FirestoreDocRecord[];
    studentAchievements?: FirestoreDocRecord[];
    sportsTopsEntries?: FirestoreDocRecord[];
    tournaments?: FirestoreDocRecord[];
    tournamentTeams?: FirestoreDocRecord[];
    tournamentMatches?: FirestoreDocRecord[];
    teamCallUps?: FirestoreDocRecord[];
    teamLineups?: FirestoreDocRecord[];
    academyChallenges?: FirestoreDocRecord[];
    challengeParticipations?: FirestoreDocRecord[];
    sportsTvItems?: FirestoreDocRecord[];
    announcements?: FirestoreDocRecord[];
    announcementVersions?: FirestoreDocRecord[];
    notificationDeliveries?: FirestoreDocRecord[];
    notificationAcknowledgements?: FirestoreDocRecord[];
    notificationPreferences?: FirestoreDocRecord[];
    userNotifications?: FirestoreDocRecord[];
    inventoryItems?: FirestoreDocRecord[];
    inventoryMovements?: FirestoreDocRecord[];
    institutionalDocuments?: FirestoreDocRecord[];
    studentRequests?: FirestoreDocRecord[];
    reviews?: FirestoreDocRecord[];
    complaints?: FirestoreDocRecord[];
    privacyRequests?: FirestoreDocRecord[];
  };
}

export interface MigrationReport {
  startedAtIso: string;
  completedAtIso: string;
  migratedCounts: Record<string, number>;
  skippedCount: number;
  warnings: string[];
}

export interface ParityEntry {
  collection: string;
  table: string;
  sourceCount: number;
  targetCount: number;
  matches: boolean;
}

export interface ParityReport {
  ok: boolean;
  checkedAtIso: string;
  entries: ParityEntry[];
  feesAmountSourcePen: number;
  feesAmountTargetPen: number;
  feesSumMatches: boolean;
}

function asStr(v: unknown, fallback = ''): string {
  if (typeof v === 'string') return v.trim();
  if (typeof v === 'number' || typeof v === 'boolean') return String(v);
  return fallback;
}

function asBool(v: unknown, fallback = false): boolean {
  if (typeof v === 'boolean') return v;
  if (typeof v === 'number') return v !== 0;
  if (typeof v === 'string') return v.toLowerCase() === 'true' || v === '1';
  return fallback;
}

function asNum(v: unknown, fallback = 0): number {
  if (typeof v === 'number' && Number.isFinite(v)) return v;
  if (typeof v === 'string') {
    const parsed = Number(v.trim());
    if (Number.isFinite(parsed)) return parsed;
  }
  return fallback;
}

function toIsoTimestamp(v: unknown, fallbackIso = new Date().toISOString()): string {
  if (!v) return fallbackIso;
  if (typeof v === 'string') {
    const d = new Date(v);
    return Number.isNaN(d.getTime()) ? fallbackIso : d.toISOString();
  }
  if (typeof v === 'number') {
    const ms = v > 1e12 ? v : v * 1000;
    return new Date(ms).toISOString();
  }
  if (typeof v === 'object') {
    const rec = v as Record<string, unknown>;
    const sec = asNum(rec.seconds ?? rec._seconds, NaN);
    if (!Number.isNaN(sec)) {
      return new Date(sec * 1000).toISOString();
    }
  }
  return fallbackIso;
}

function toDateStr(v: unknown, fallbackDate = '2026-01-01'): string {
  const s = asStr(v);
  if (/^\d{4}-\d{2}-\d{2}/.test(s)) return s.slice(0, 10);
  const iso = toIsoTimestamp(v, '');
  if (iso && /^\d{4}-\d{2}-\d{2}/.test(iso)) return iso.slice(0, 10);
  return fallbackDate;
}

function minutesToHhMm(v: unknown, fallback = '18:00'): string {
  const s = asStr(v);
  if (/^\d{2}:\d{2}$/.test(s)) return s;
  const mins = asNum(v, -1);
  if (mins >= 0 && mins < 1440) {
    const h = Math.floor(mins / 60).toString().padStart(2, '0');
    const m = Math.floor(mins % 60).toString().padStart(2, '0');
    return `${h}:${m}`;
  }
  return fallback;
}

function normUserRole(raw: unknown): 'SUPER_ADMIN' | 'ADMIN' | 'TEACHER' | 'STUDENT' | 'PARENT' | 'GUEST' {
  const r = asStr(raw, 'GUEST').toUpperCase();
  if (r === 'SUPER_ADMIN' || r === 'ADMIN' || r === 'TEACHER' || r === 'STUDENT' || r === 'PARENT') {
    return r;
  }
  return 'GUEST';
}

function normUserStatus(raw: unknown): 'ACTIVE' | 'SUSPENDED' | 'PENDING' | 'DISABLED' {
  const s = asStr(raw, 'PENDING').toUpperCase();
  if (s === 'ACTIVE' || s === 'SUSPENDED' || s === 'DISABLED') return s;
  return 'PENDING';
}

function docId(doc: FirestoreDocRecord, ...altKeys: string[]): string {
  for (const k of ['id', 'uid', 'userId', ...altKeys]) {
    const v = asStr(doc[k]);
    if (v) return v;
  }
  return '';
}

function buildDisplayName(doc: FirestoreDocRecord): string {
  const direct = asStr(doc.displayName ?? doc.display_name ?? doc.fullName ?? doc.full_name);
  if (direct) return direct;
  return `${asStr(doc.nombres)} ${asStr(doc.apellidos)}`.trim() || 'Usuario';
}

export interface MigrateOptions {
  /** Explicitly authorize migrating a SUPER_ADMIN record matching both UID and email. */
  allowSuperAdminUid?: string;
  allowSuperAdminEmail?: string;
}

/**
 * Idempotent Firestore JSON -> PostgreSQL migrator.
 * Safe to run multiple times (`ON CONFLICT DO UPDATE`) in staging or cutover windows.
 * Never promotes/inserts arbitrary SUPER_ADMIN accounts without explicit opt-in,
 * and never overwrites an existing SUPER_ADMIN row's role/email/status/email_verified.
 */
export async function migrateFirestoreExportToPostgres(
  db: DbClient,
  bundle: FirestoreExportBundle,
  options: MigrateOptions = {}
): Promise<MigrationReport> {
  const startedAtIso = new Date().toISOString();
  const migratedCounts: Record<string, number> = {};
  let skippedCount = 0;
  const warnings: string[] = [];
  const c = bundle.collections || {};
  const allowedSaUid = (options.allowSuperAdminUid || '').trim();
  const allowedSaEmail = (options.allowSuperAdminEmail || '').trim().toLowerCase();

  const bump = (key: string) => {
    migratedCounts[key] = (migratedCounts[key] || 0) + 1;
  };

  await db.transaction(async (tx) => {
    // 1. App settings & website content
    for (const doc of c.appSettings || []) {
      const id = docId(doc) || 'main';
      if (id !== 'main') {
        skippedCount++;
        continue;
      }
      await tx.query(
        `INSERT INTO app_settings (
           id, academy_name, timezone, primary_phone, push_configured, email_configured,
           maintenance_enabled, maintenance_message, maintenance_estimated_return,
           whatsapp_number, whatsapp_initial_message, official_contact_info,
           default_monthly_fee_pen, default_fee_due_day,
           sports_tops_visible_to_students, sports_tops_visible_to_teachers,
           izipay_enabled, izipay_environment, izipay_merchant_id, izipay_public_key, izipay_endpoint,
           fee_reminders_enabled, reminder_days_before_due, overdue_reminders_enabled,
           announcement_push_default_enabled, parent_portal_enabled, parent_consent_version, parent_consent_summary
         ) VALUES (
           'main', $1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15,
           $16, $17, $18, $19, $20, $21, $22, $23, $24, $25, $26, $27
         )
         ON CONFLICT (id) DO UPDATE SET
           academy_name = EXCLUDED.academy_name,
           timezone = EXCLUDED.timezone,
           primary_phone = EXCLUDED.primary_phone,
           maintenance_enabled = EXCLUDED.maintenance_enabled,
           maintenance_message = EXCLUDED.maintenance_message,
           whatsapp_number = EXCLUDED.whatsapp_number,
           default_monthly_fee_pen = EXCLUDED.default_monthly_fee_pen,
           default_fee_due_day = EXCLUDED.default_fee_due_day,
           parent_portal_enabled = EXCLUDED.parent_portal_enabled,
           updated_at = NOW()`,
        [
          asStr(doc.academyName ?? doc.academy_name, 'Sports Athletic Lambayeque'),
          asStr(doc.timezone, 'America/Lima'),
          asStr(doc.primaryPhone ?? doc.primary_phone),
          asBool(doc.pushConfigured ?? doc.push_configured, false),
          asBool(doc.emailConfigured ?? doc.email_configured, false),
          asBool(doc.maintenanceEnabled ?? doc.maintenance_enabled, false),
          asStr(doc.maintenanceMessage ?? doc.maintenance_message, 'Estamos realizando mejoras en la plataforma.'),
          asStr(doc.maintenanceEstimatedReturn ?? doc.maintenance_estimated_return),
          asStr(doc.whatsappNumber ?? doc.whatsapp_number),
          asStr(doc.whatsappInitialMessage ?? doc.whatsapp_initial_message, 'Hola, quiero información.'),
          asStr(doc.officialContactInfo ?? doc.official_contact_info),
          Math.max(1, Math.min(10000, asNum(doc.defaultMonthlyFeePen ?? doc.default_monthly_fee_pen, 120))),
          Math.max(1, Math.min(28, Math.round(asNum(doc.defaultFeeDueDay ?? doc.default_fee_due_day, 5)))),
          asBool(doc.sportsTopsVisibleToStudents ?? doc.sports_tops_visible_to_students, true),
          asBool(doc.sportsTopsVisibleToTeachers ?? doc.sports_tops_visible_to_teachers, true),
          asBool(doc.izipayEnabled ?? doc.izipay_enabled, false),
          (['TEST', 'SANDBOX', 'PRODUCTION'].includes(asStr(doc.izipayEnvironment ?? doc.izipay_environment, 'TEST').toUpperCase())
            ? asStr(doc.izipayEnvironment ?? doc.izipay_environment, 'TEST').toUpperCase()
            : 'TEST'),
          asStr(doc.izipayMerchantId ?? doc.izipay_merchant_id),
          asStr(doc.izipayPublicKey ?? doc.izipay_public_key),
          asStr(doc.izipayEndpoint ?? doc.izipay_endpoint),
          asBool(doc.feeRemindersEnabled ?? doc.fee_reminders_enabled, false),
          Math.max(1, Math.min(15, Math.round(asNum(doc.reminderDaysBeforeDue ?? doc.reminder_days_before_due, 3)))),
          asBool(doc.overdueRemindersEnabled ?? doc.overdue_reminders_enabled, false),
          asBool(doc.announcementPushDefaultEnabled ?? doc.announcement_push_default_enabled, true),
          asBool(doc.parentPortalEnabled ?? doc.parent_portal_enabled, false),
          asStr(doc.parentConsentVersion ?? doc.parent_consent_version, 'v1'),
          asStr(doc.parentConsentSummary ?? doc.parent_consent_summary, 'Autorizo la vinculación y supervisión deportiva.'),
        ]
      );
      bump('appSettings');
    }

    for (const doc of c.websiteContent || []) {
      const id = docId(doc) || 'main';
      await tx.query(
        `INSERT INTO website_content (id, section, title, subtitle, body, cta_label, published)
         VALUES ($1, $2, $3, $4, $5, $6, $7)
         ON CONFLICT (id) DO UPDATE SET
           title = EXCLUDED.title, subtitle = EXCLUDED.subtitle, body = EXCLUDED.body, published = EXCLUDED.published, updated_at = NOW()`,
        [
          id,
          asStr(doc.section, 'HERO'),
          asStr(doc.headline ?? doc.title, 'Sports Athletic Lambayeque'),
          asStr(doc.motto ?? doc.subtitle),
          asStr(doc.aboutText ?? doc.body),
          asStr(doc.ctaLabel, 'Inscribirse'),
          asBool(doc.published, true),
        ]
      );
      bump('websiteContent');
    }

    // 2. Users (must come before profiles & FK children)
    for (const doc of c.users || []) {
      const uid = docId(doc);
      const email = asStr(doc.email).trim().toLowerCase();
      if (!uid || !email) {
        skippedCount++;
        warnings.push(`users: omitted record missing uid/email (${uid || 'no-uid'})`);
        continue;
      }
      const role = normUserRole(doc.role);
      if (role === 'SUPER_ADMIN') {
        const explicitlyAllowed =
          allowedSaUid.length > 0 &&
          allowedSaEmail.length > 0 &&
          uid === allowedSaUid &&
          email === allowedSaEmail;
        if (!explicitlyAllowed) {
          skippedCount++;
          warnings.push(`users: skipped unapproved SUPER_ADMIN record (${uid})`);
          continue;
        }
      }
      const { rows: existingSa } = await tx.query<{ role: string }>(
        'SELECT role FROM users WHERE uid = $1 FOR UPDATE',
        [uid]
      );
      if (existingSa[0]?.role === 'SUPER_ADMIN' && role !== 'SUPER_ADMIN') {
        skippedCount++;
        warnings.push(`users: preserved existing SUPER_ADMIN record (${uid}); refused role change to ${role}`);
        continue;
      }
      await tx.query(
        `INSERT INTO users (uid, email, display_name, phone, role, status, email_verified, created_at, updated_at)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8::timestamptz, $9::timestamptz)
         ON CONFLICT (uid) DO UPDATE SET
           email = CASE WHEN users.role = 'SUPER_ADMIN' THEN users.email ELSE EXCLUDED.email END,
           display_name = EXCLUDED.display_name,
           phone = EXCLUDED.phone,
           role = CASE WHEN users.role = 'SUPER_ADMIN' THEN 'SUPER_ADMIN' ELSE EXCLUDED.role END,
           status = CASE WHEN users.role = 'SUPER_ADMIN' THEN users.status ELSE EXCLUDED.status END,
           email_verified = CASE WHEN users.role = 'SUPER_ADMIN' THEN users.email_verified ELSE EXCLUDED.email_verified END,
           updated_at = NOW()`,
        [
          uid,
          email,
          buildDisplayName(doc),
          asStr(doc.phone),
          role,
          normUserStatus(doc.status),
          asBool(doc.emailVerified ?? doc.email_verified, false),
          toIsoTimestamp(doc.createdAt ?? doc.created_at),
          toIsoTimestamp(doc.updatedAt ?? doc.updated_at),
        ]
      );
      bump('users');
    }

    // 3. Academy base: disciplines, categories, facilities, teachers, groups, students
    for (const doc of c.disciplines || []) {
      const id = docId(doc);
      const name = asStr(doc.name);
      if (!id || !name) { skippedCount++; continue; }
      const slug = asStr(doc.slug) || name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || id;
      await tx.query(
        `INSERT INTO disciplines (id, name, slug, description, active, monthly_fee_pen)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, description = EXCLUDED.description, active = EXCLUDED.active, updated_at = NOW()`,
        [id, name, slug, asStr(doc.description ?? doc.publicInfo), asStr(doc.status, 'ACTIVE').toUpperCase() === 'ACTIVE', Math.max(0, asNum(doc.monthlyFeePen, 120))]
      );
      bump('disciplines');
    }

    for (const doc of c.categories || []) {
      const id = docId(doc);
      const name = asStr(doc.name);
      if (!id || !name) { skippedCount++; continue; }
      const minAge = Math.max(3, Math.min(99, Math.round(asNum(doc.minAge ?? doc.min_age, 5))));
      const maxAge = Math.max(minAge, Math.min(99, Math.round(asNum(doc.maxAge ?? doc.max_age, 18))));
      await tx.query(
        `INSERT INTO categories (id, discipline_id, name, min_age, max_age, gender, active)
         VALUES ($1, $2, $3, $4, $5, $6, $7)
         ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, min_age = EXCLUDED.min_age, max_age = EXCLUDED.max_age, active = EXCLUDED.active`,
        [id, asStr(doc.disciplineId) || null, name, minAge, maxAge, asStr(doc.gender ?? doc.description, 'MIXTO'), asStr(doc.status, 'ACTIVE').toUpperCase() === 'ACTIVE']
      );
      bump('categories');
    }

    for (const doc of c.facilities || []) {
      const id = docId(doc);
      const name = asStr(doc.name);
      if (!id || !name) { skippedCount++; continue; }
      await tx.query(
        `INSERT INTO facilities (id, name, address, city, capacity, active)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, address = EXCLUDED.address, city = EXCLUDED.city, capacity = EXCLUDED.capacity, active = EXCLUDED.active`,
        [id, name, asStr(doc.address), asStr(doc.district ?? doc.city, 'Chiclayo'), Math.max(1, Math.round(asNum(doc.capacity, 30))), asStr(doc.status, 'ACTIVE').toUpperCase() === 'ACTIVE']
      );
      bump('facilities');
    }

    for (const doc of c.teacherProfiles || []) {
      const uid = docId(doc);
      if (!uid) { skippedCount++; continue; }
      await tx.query(
        `INSERT INTO teacher_profiles (uid, full_name, specialty, active)
         VALUES ($1, $2, $3, $4)
         ON CONFLICT (uid) DO UPDATE SET full_name = EXCLUDED.full_name, specialty = EXCLUDED.specialty, active = EXCLUDED.active, updated_at = NOW()`,
        [uid, buildDisplayName(doc), asStr(doc.specialty), asStr(doc.status, 'ACTIVE').toUpperCase() === 'ACTIVE']
      );
      bump('teacherProfiles');
    }

    for (const doc of c.trainingGroups || []) {
      const id = docId(doc);
      const name = asStr(doc.name);
      const disciplineId = asStr(doc.disciplineId ?? doc.discipline_id);
      if (!id || !name || !disciplineId) { skippedCount++; continue; }
      await tx.query(
        `INSERT INTO training_groups (id, name, discipline_id, category_id, facility_id, teacher_uid, schedule_summary, max_capacity, active)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
         ON CONFLICT (id) DO UPDATE SET
           name = EXCLUDED.name, discipline_id = EXCLUDED.discipline_id, category_id = EXCLUDED.category_id,
           facility_id = EXCLUDED.facility_id, teacher_uid = EXCLUDED.teacher_uid,
           schedule_summary = EXCLUDED.schedule_summary, max_capacity = EXCLUDED.max_capacity, active = EXCLUDED.active, updated_at = NOW()`,
        [
          id, name, disciplineId,
          asStr(doc.categoryId ?? doc.category_id) || null,
          asStr(doc.facilityId ?? doc.facility_id) || null,
          asStr(doc.coachUid ?? doc.teacherUid ?? doc.teacher_uid) || null,
          asStr(doc.description ?? doc.scheduleSummary),
          Math.max(1, Math.round(asNum(doc.capacity ?? doc.maxCapacity, 25))),
          asStr(doc.status, 'ACTIVE').toUpperCase() === 'ACTIVE',
        ]
      );
      bump('trainingGroups');
    }

    for (const doc of c.studentProfiles || []) {
      const uid = docId(doc);
      if (!uid) { skippedCount++; continue; }
      const rawStatus = asStr(doc.status ?? doc.enrollmentStatus, 'ACTIVE').toUpperCase();
      const enrollmentStatus = ['ACTIVE', 'PAUSED', 'INACTIVE', 'GRADUATED'].includes(rawStatus) ? rawStatus : 'ACTIVE';
      await tx.query(
        `INSERT INTO student_profiles (uid, full_name, discipline_id, category_id, group_id, enrollment_status)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (uid) DO UPDATE SET
           full_name = EXCLUDED.full_name, discipline_id = EXCLUDED.discipline_id,
           category_id = EXCLUDED.category_id, group_id = EXCLUDED.group_id,
           enrollment_status = EXCLUDED.enrollment_status, updated_at = NOW()`,
        [
          uid,
          buildDisplayName(doc),
          asStr(doc.disciplineId ?? doc.discipline_id) || null,
          asStr(doc.categoryId ?? doc.category_id) || null,
          asStr(doc.groupId ?? doc.group_id) || null,
          enrollmentStatus,
        ]
      );
      bump('studentProfiles');
    }

    for (const doc of c.guardianLinks || []) {
      const id = docId(doc);
      const parentUid = asStr(doc.guardianUid ?? doc.parentUid ?? doc.parent_uid);
      const studentUid = asStr(doc.studentUid ?? doc.student_uid);
      if (!id || !parentUid || !studentUid) { skippedCount++; continue; }
      const st = asStr(doc.status, 'ACTIVE').toUpperCase();
      const normSt = st === 'APPROVED' || st === 'ACTIVE' ? 'ACTIVE' : st === 'REVOKED' ? 'REVOKED' : 'PENDING';
      await tx.query(
        `INSERT INTO guardian_links (id, parent_uid, student_uid, relationship, status, approved_by_uid)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (parent_uid, student_uid) DO UPDATE SET status = EXCLUDED.status, updated_at = NOW()`,
        [id, parentUid, studentUid, asStr(doc.relationship, 'PADRE_MADRE'), normSt, asStr(doc.verifiedByUid)]
      );
      bump('guardianLinks');
    }

    for (const doc of c.guardianConsents || []) {
      const id = docId(doc);
      const parentUid = asStr(doc.guardianUid ?? doc.parentUid);
      const studentUid = asStr(doc.studentUid);
      if (!id || !parentUid || !studentUid) { skippedCount++; continue; }
      await tx.query(
        `INSERT INTO guardian_consents (id, parent_uid, student_uid, consent_version, accepted)
         VALUES ($1, $2, $3, $4, $5)
         ON CONFLICT (parent_uid, student_uid, consent_version) DO UPDATE SET accepted = EXCLUDED.accepted`,
        [id, parentUid, studentUid, asStr(doc.consentVersion, 'v1'), asBool(doc.accepted, true)]
      );
      bump('guardianConsents');
    }

    for (const doc of c.invites || []) {
      const id = docId(doc);
      const hash = asStr(doc.codeHash ?? doc.tokenHash ?? doc.token_hash);
      const email = asStr(doc.email ?? doc.invitedEmail).toLowerCase();
      if (!id || !hash || !email) { skippedCount++; continue; }
      const st = asStr(doc.status, 'PENDING').toUpperCase();
      const normSt = st === 'CLAIMED' ? 'ACCEPTED' : ['PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED'].includes(st) ? st : 'PENDING';
      await tx.query(
        `INSERT INTO invites (id, token_hash, code_preview, role, invited_email, invited_name, group_id, discipline_id, category_id, status, expires_at, created_by_uid)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11::timestamptz, $12)
         ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status`,
        [
          id, hash, asStr(doc.codePreview, 'MIG***'),
          (['ADMIN', 'TEACHER', 'STUDENT', 'PARENT'].includes(asStr(doc.role, 'STUDENT').toUpperCase())
            ? asStr(doc.role, 'STUDENT').toUpperCase()
            : 'STUDENT'),
          email, buildDisplayName(doc),
          asStr(doc.groupId), asStr(doc.disciplineId), asStr(doc.categoryId),
          normSt, toIsoTimestamp(doc.expiresAt, '2027-12-31T23:59:59Z'),
          asStr(doc.createdByUid, 'system_migrator'),
        ]
      );
      bump('invites');
    }

    for (const doc of c.events || []) {
      const id = docId(doc);
      const title = asStr(doc.title);
      if (!id || !title) { skippedCount++; continue; }
      await tx.query(
        `INSERT INTO events (id, title, description, event_date, location, public_visible, created_by_uid)
         VALUES ($1, $2, $3, $4::timestamptz, $5, $6, $7)
         ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, description = EXCLUDED.description, event_date = EXCLUDED.event_date, location = EXCLUDED.location, updated_at = NOW()`,
        [id, title, asStr(doc.description), toIsoTimestamp(doc.eventDate ?? doc.event_date), asStr(doc.location), asBool(doc.publicVisible, true), asStr(doc.createdByUid, 'system_migrator')]
      );
      bump('events');
    }

    for (const doc of c.enrollmentRequests || []) {
      const id = docId(doc);
      const name = buildDisplayName(doc) || asStr(doc.applicantName);
      if (!id || !name) { skippedCount++; continue; }
      const raw = asStr(doc.status, 'PENDING').toUpperCase();
      const status = raw === 'NEW' ? 'PENDING' : ['PENDING', 'CONTACTED', 'APPROVED', 'REJECTED'].includes(raw) ? raw : 'PENDING';
      await tx.query(
        `INSERT INTO enrollment_requests (id, applicant_name, applicant_email, applicant_phone, notes, status)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status`,
        [id, name, asStr(doc.contactEmail ?? doc.applicantEmail), asStr(doc.contactPhone ?? doc.applicantPhone), asStr(doc.message ?? doc.notes), status]
      );
      bump('enrollmentRequests');
    }

    // 4. Schedules & Attendance
    for (const doc of c.scheduleTemplates || []) {
      const id = docId(doc);
      const groupId = asStr(doc.groupId);
      if (!id || !groupId) { skippedCount++; continue; }
      await tx.query(
        `INSERT INTO schedule_templates (id, group_id, facility_id, teacher_uid, day_of_week, start_time, end_time, active, created_by_uid)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
         ON CONFLICT (id) DO UPDATE SET day_of_week = EXCLUDED.day_of_week, start_time = EXCLUDED.start_time, end_time = EXCLUDED.end_time, active = EXCLUDED.active`,
        [
          id, groupId,
          asStr(doc.facilityId) || null,
          asStr(doc.coachUid ?? doc.teacherUid) || null,
          Math.max(1, Math.min(7, Math.round(asNum(doc.dayOfWeek ?? doc.day_of_week, 1)))),
          minutesToHhMm(doc.startTime ?? doc.startMinutes, '18:00'),
          minutesToHhMm(doc.endTime ?? doc.endMinutes, '19:30'),
          asStr(doc.status, 'ACTIVE').toUpperCase() === 'ACTIVE',
          asStr(doc.createdByUid, 'system_migrator'),
        ]
      );
      bump('scheduleTemplates');
    }

    for (const doc of c.classSessions || []) {
      const id = docId(doc);
      const groupId = asStr(doc.groupId);
      if (!id || !groupId) { skippedCount++; continue; }
      const rawSt = asStr(doc.status, 'SCHEDULED').toUpperCase();
      const st = ['SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'].includes(rawSt) ? rawSt : 'SCHEDULED';
      await tx.query(
        `INSERT INTO class_sessions (id, template_id, group_id, facility_id, teacher_uid, session_date, start_time, end_time, status, cancellation_reason, topic)
         VALUES ($1, $2, $3, $4, $5, $6::date, $7, $8, $9, $10, $11)
         ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status, session_date = EXCLUDED.session_date, start_time = EXCLUDED.start_time, end_time = EXCLUDED.end_time, updated_at = NOW()`,
        [
          id, asStr(doc.templateId) || null, groupId,
          asStr(doc.facilityId) || null, asStr(doc.coachUid ?? doc.teacherUid) || null,
          toDateStr(doc.sessionDate ?? doc.session_date, '2026-12-01'),
          minutesToHhMm(doc.startTime ?? doc.startMinutes, '18:00'),
          minutesToHhMm(doc.endTime ?? doc.endMinutes, '19:30'),
          st, asStr(doc.cancelReason), asStr(doc.notes ?? doc.topic),
        ]
      );
      bump('classSessions');
    }

    for (const doc of c.attendanceRecords || []) {
      const id = docId(doc);
      const sessionId = asStr(doc.sessionId);
      const groupId = asStr(doc.groupId);
      const studentUid = asStr(doc.studentUid);
      if (!id || !sessionId || !groupId || !studentUid) { skippedCount++; continue; }
      const rawSt = asStr(doc.status, 'PRESENT').toUpperCase();
      const st = ['PRESENT', 'LATE', 'ABSENT', 'EXCUSED'].includes(rawSt) ? rawSt : 'PRESENT';
      const method = asStr(doc.checkInSource ?? doc.method, 'MANUAL').toUpperCase() === 'QR' ? 'QR' : 'MANUAL';
      await tx.query(
        `INSERT INTO attendance_records (id, session_id, group_id, student_uid, status, method, recorded_by_uid, notes)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
         ON CONFLICT (session_id, student_uid) DO UPDATE SET status = EXCLUDED.status, notes = EXCLUDED.notes, updated_at = NOW()`,
        [id, sessionId, groupId, studentUid, st, method, asStr(doc.recordedByUid, 'system_migrator'), asStr(doc.sportObservation ?? doc.notes)]
      );
      bump('attendanceRecords');
    }

    // 5. Finance
    for (const doc of c.studentFees || []) {
      const id = docId(doc);
      const studentUid = asStr(doc.studentUid ?? doc.student_uid);
      if (!id || !studentUid) { skippedCount++; continue; }
      const year = Math.round(asNum(doc.year, 2026));
      const month = Math.max(1, Math.min(12, Math.round(asNum(doc.month, 12))));
      const periodKey = asStr(doc.periodKey) || `${year}-${String(month).padStart(2, '0')}`;
      const concept = asStr(doc.concept ?? doc.receiptNote) || `Mensualidad ${periodKey}`;
      const amount = Math.max(0.01, asNum(doc.finalAmountPen ?? doc.amountPen ?? doc.amount_pen, 120));
      const rawSt = asStr(doc.status, 'PENDIENTE').toUpperCase();
      const st = ['PENDIENTE', 'EN_REVISION', 'PAGADO', 'VENCIDO', 'RECHAZADO', 'ANULADO'].includes(rawSt) ? rawSt : 'PENDIENTE';
      await tx.query(
        `INSERT INTO student_fees (id, student_uid, group_id, period_key, concept, amount_pen, due_date, status, payment_method, receipt_reference, rejection_reason)
         VALUES ($1, $2, $3, $4, $5, $6, $7::date, $8, $9, $10, $11)
         ON CONFLICT (id) DO UPDATE SET amount_pen = EXCLUDED.amount_pen, status = EXCLUDED.status, payment_method = EXCLUDED.payment_method, updated_at = NOW()`,
        [
          id, studentUid, asStr(doc.groupId) || null, periodKey, concept, amount,
          toDateStr(doc.dueDate ?? doc.due_date, `${periodKey}-05`),
          st, asStr(doc.paymentMethod), asStr(doc.transactionRef), asStr(doc.rejectionReason),
        ]
      );
      bump('studentFees');
    }

    // 6. Sports & Engagement
    for (const doc of c.trainingPlans || []) {
      const id = docId(doc);
      const groupId = asStr(doc.groupId);
      const teacherUid = asStr(doc.coachUid ?? doc.teacherUid);
      const title = asStr(doc.title);
      if (!id || !groupId || !teacherUid || !title) { skippedCount++; continue; }
      const rawSt = asStr(doc.status, 'PUBLISHED').toUpperCase();
      const st = ['DRAFT', 'PUBLISHED', 'COMPLETED', 'ARCHIVED'].includes(rawSt) ? rawSt : 'PUBLISHED';
      await tx.query(
        `INSERT INTO training_plans (id, group_id, teacher_uid, title, objective, session_date, status)
         VALUES ($1, $2, $3, $4, $5, $6::date, $7)
         ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, objective = EXCLUDED.objective, status = EXCLUDED.status, updated_at = NOW()`,
        [id, groupId, teacherUid, title, asStr(doc.objective), toDateStr(doc.planDate ?? doc.sessionDate, '2026-12-01'), st]
      );
      bump('trainingPlans');
    }

    for (const doc of c.tournaments || []) {
      const id = docId(doc);
      const name = asStr(doc.name);
      if (!id || !name) { skippedCount++; continue; }
      const rawSt = asStr(doc.status, 'UPCOMING').toUpperCase();
      const st = rawSt === 'OPEN' ? 'UPCOMING' : ['UPCOMING', 'ACTIVE', 'FINISHED', 'CANCELLED'].includes(rawSt) ? rawSt : 'UPCOMING';
      await tx.query(
        `INSERT INTO tournaments (id, name, discipline_id, category_id, start_date, end_date, location, status, public_visible, created_by_uid)
         VALUES ($1, $2, $3, $4, $5::date, $6::date, $7, $8, $9, $10)
         ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, status = EXCLUDED.status`,
        [id, name, asStr(doc.disciplineId) || null, asStr(doc.categoryId) || null, toDateStr(doc.startDate, '2026-12-01'), doc.endDate ? toDateStr(doc.endDate) : null, asStr(doc.venue ?? doc.location), st, asBool(doc.publicVisible, true), asStr(doc.createdByUid, 'system_migrator')]
      );
      bump('tournaments');
    }

    // 7. Communication, Inventory, Legal
    for (const doc of c.announcements || []) {
      const id = docId(doc);
      const title = asStr(doc.title);
      const body = asStr(doc.body);
      if (!id || !title || !body) { skippedCount++; continue; }
      const rawPri = asStr(doc.priority, 'NORMAL').toUpperCase();
      const pri = rawPri === 'MANDATORY' ? 'URGENT' : rawPri === 'IMPORTANT' ? 'HIGH' : ['LOW', 'NORMAL', 'HIGH', 'URGENT'].includes(rawPri) ? rawPri : 'NORMAL';
      await tx.query(
        `INSERT INTO announcements (id, title, body, audience_role, group_id, priority, require_acknowledgement, version, published_by_uid)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
         ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, body = EXCLUDED.body, version = EXCLUDED.version, updated_at = NOW()`,
        [id, title, body, asStr(doc.targetAudience ?? doc.audienceRole, 'ALL'), asStr(doc.targetGroupId ?? doc.groupId), pri, asBool(doc.requiresAck, false), Math.max(1, Math.round(asNum(doc.version, 1))), asStr(doc.createdByUid, 'system_migrator')]
      );
      bump('announcements');
    }

    for (const doc of c.notificationPreferences || []) {
      const uid = docId(doc);
      if (!uid) { skippedCount++; continue; }
      await tx.query(
        `INSERT INTO notification_preferences (uid, announcements_push, schedule_push, finance_push, sports_push, email_digest)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (uid) DO UPDATE SET
           announcements_push = EXCLUDED.announcements_push, schedule_push = EXCLUDED.schedule_push,
           email_digest = EXCLUDED.email_digest, updated_at = NOW()`,
        [
          uid,
          asBool(doc.allowPush ?? doc.announcementsPush, true),
          asBool(doc.allowNormalInternal ?? doc.schedulePush, true),
          asBool(doc.allowNormalInternal ?? doc.financePush, true),
          asBool(doc.allowNormalInternal ?? doc.sportsPush, true),
          asBool(doc.allowEmail ?? doc.emailDigest, false),
        ]
      );
      bump('notificationPreferences');
    }

    for (const doc of c.inventoryItems || []) {
      const id = docId(doc);
      const name = asStr(doc.name);
      if (!id || !name) { skippedCount++; continue; }
      const total = Math.max(0, Math.round(asNum(doc.quantity ?? doc.totalQty, 0)));
      const loaned = Math.max(0, Math.min(total, Math.round(asNum(doc.loanedQuantity, 0))));
      const avail = Math.max(0, total - loaned);
      await tx.query(
        `INSERT INTO inventory_items (id, name, category, total_qty, available_qty, condition, min_threshold)
         VALUES ($1, $2, $3, $4, $5, $6, $7)
         ON CONFLICT (id) DO UPDATE SET
           name = EXCLUDED.name, total_qty = EXCLUDED.total_qty, available_qty = EXCLUDED.available_qty,
           condition = EXCLUDED.condition, min_threshold = EXCLUDED.min_threshold, updated_at = NOW()`,
        [id, name, asStr(doc.category, 'EQUIPAMIENTO'), total, avail, asStr(doc.condition, 'GOOD'), Math.max(0, Math.round(asNum(doc.minStock, 2)))]
      );
      bump('inventoryItems');
    }

    for (const doc of c.institutionalDocuments || []) {
      const id = docId(doc);
      const title = asStr(doc.title);
      if (!id || !title) { skippedCount++; continue; }
      await tx.query(
        `INSERT INTO institutional_documents (id, title, category, content, document_url, version, audience, published, updated_by_uid)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
         ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, content = EXCLUDED.content, published = EXCLUDED.published, updated_at = NOW()`,
        [id, title, asStr(doc.category, 'REGULATION'), asStr(doc.contentBody ?? doc.content), asStr(doc.externalUrl ?? doc.documentUrl), asStr(doc.versionLabel ?? doc.version, '1.0'), asStr(doc.audience, 'ALL'), asBool(doc.active ?? doc.published, true), asStr(doc.uploadedByUid, 'system_migrator')]
      );
      bump('institutionalDocuments');
    }

    for (const doc of c.reviews || []) {
      const id = docId(doc);
      const comment = asStr(doc.comment);
      if (!id || !comment) { skippedCount++; continue; }
      await tx.query(
        `INSERT INTO reviews (id, author_uid, author_name, rating, comment, published)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT (id) DO UPDATE SET rating = EXCLUDED.rating, comment = EXCLUDED.comment, published = EXCLUDED.published`,
        [id, asStr(doc.authorUid) || null, asStr(doc.authorName, 'Usuario'), Math.max(1, Math.min(5, Math.round(asNum(doc.rating, 5)))), comment, asStr(doc.status).toUpperCase() === 'APPROVED' || asBool(doc.published, false)]
      );
      bump('reviews');
    }
  });

  return {
    startedAtIso,
    completedAtIso: new Date().toISOString(),
    migratedCounts,
    skippedCount,
    warnings,
  };
}

export async function verifyMigrationParity(
  db: DbClient,
  bundle: FirestoreExportBundle
): Promise<ParityReport> {
  const c = bundle.collections || {};
  const checks: Array<{ collection: keyof FirestoreExportBundle['collections']; table: string }> = [
    { collection: 'users', table: 'users' },
    { collection: 'disciplines', table: 'disciplines' },
    { collection: 'trainingGroups', table: 'training_groups' },
    { collection: 'studentProfiles', table: 'student_profiles' },
    { collection: 'teacherProfiles', table: 'teacher_profiles' },
    { collection: 'classSessions', table: 'class_sessions' },
    { collection: 'attendanceRecords', table: 'attendance_records' },
    { collection: 'studentFees', table: 'student_fees' },
    { collection: 'announcements', table: 'announcements' },
    { collection: 'inventoryItems', table: 'inventory_items' },
    { collection: 'reviews', table: 'reviews' },
  ];

  const entries: ParityEntry[] = [];
  for (const ch of checks) {
    const srcDocs = c[ch.collection] || [];
    const sourceCount = srcDocs.length;
    const { rows } = await db.query<{ cnt: string | number }>(`SELECT COUNT(*) AS cnt FROM ${ch.table}`);
    const targetCount = Number(rows[0]?.cnt ?? 0);
    entries.push({
      collection: ch.collection,
      table: ch.table,
      sourceCount,
      targetCount,
      matches: targetCount >= sourceCount,
    });
  }

  const feesAmountSourcePen = (c.studentFees || []).reduce((acc, doc) => {
    const amt = Math.max(0.01, asNum(doc.finalAmountPen ?? doc.amountPen ?? doc.amount_pen, 120));
    return acc + amt;
  }, 0);
  const { rows: sumRows } = await db.query<{ total: string | number | null }>(
    'SELECT COALESCE(SUM(amount_pen), 0) AS total FROM student_fees'
  );
  const feesAmountTargetPen = Number(sumRows[0]?.total ?? 0);
  const feesSumMatches = Math.abs(feesAmountSourcePen - feesAmountTargetPen) < 0.01;

  return {
    ok: entries.every((e) => e.matches) && feesSumMatches,
    checkedAtIso: new Date().toISOString(),
    entries,
    feesAmountSourcePen: Number(feesAmountSourcePen.toFixed(2)),
    feesAmountTargetPen: Number(feesAmountTargetPen.toFixed(2)),
    feesSumMatches,
  };
}
