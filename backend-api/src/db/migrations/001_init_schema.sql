-- SPORTS ATHLETIC LAMBAYEQUE - Esquema Relacional PostgreSQL v1
-- Migración inicial completa (Fases 2, 4, 5 y 6)

CREATE TABLE IF NOT EXISTS schema_migrations (
    version INTEGER PRIMARY KEY,
    name TEXT NOT NULL,
    applied_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- =========================================================
-- 1. IDENTIDAD, ROLES, CUOTAS, INVITACIONES Y CONFIGURACIÓN
-- =========================================================

CREATE TABLE IF NOT EXISTS users (
    uid TEXT PRIMARY KEY,
    email TEXT NOT NULL,
    email_normalized TEXT GENERATED ALWAYS AS (LOWER(TRIM(email))) STORED,
    display_name TEXT NOT NULL DEFAULT '',
    phone TEXT NOT NULL DEFAULT '',
    photo_url TEXT NOT NULL DEFAULT '',
    role TEXT NOT NULL CHECK (role IN ('SUPER_ADMIN', 'ADMIN', 'TEACHER', 'STUDENT', 'PARENT', 'GUEST')),
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('ACTIVE', 'SUSPENDED', 'PENDING', 'DISABLED')),
    email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    created_by_uid TEXT NOT NULL DEFAULT '',
    created_via TEXT NOT NULL DEFAULT 'SELF_SIGNUP',
    last_login_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_users_email_normalized_unique ON users (email_normalized);
CREATE INDEX IF NOT EXISTS idx_users_role_status ON users (role, status);

CREATE TABLE IF NOT EXISTS role_grants (
    id TEXT PRIMARY KEY,
    target_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
    granted_role TEXT NOT NULL CHECK (granted_role IN ('SUPER_ADMIN', 'ADMIN', 'TEACHER', 'STUDENT', 'PARENT', 'GUEST')),
    granted_by_uid TEXT NOT NULL,
    reason TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS user_creation_quotas (
    scope TEXT PRIMARY KEY, -- e.g. 'GLOBAL' o actor uid
    admins_created INTEGER NOT NULL DEFAULT 0 CHECK (admins_created >= 0),
    teachers_created INTEGER NOT NULL DEFAULT 0 CHECK (teachers_created >= 0),
    students_created INTEGER NOT NULL DEFAULT 0 CHECK (students_created >= 0),
    parents_created INTEGER NOT NULL DEFAULT 0 CHECK (parents_created >= 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS admin_access_codes (
    id TEXT PRIMARY KEY,
    code_hash TEXT NOT NULL UNIQUE,
    code_prefix TEXT NOT NULL,
    role TEXT NOT NULL CHECK (role IN ('ADMIN', 'TEACHER', 'STUDENT', 'PARENT')),
    target_email TEXT NOT NULL DEFAULT '',
    target_name TEXT NOT NULL DEFAULT '',
    group_id TEXT NOT NULL DEFAULT '',
    discipline_id TEXT NOT NULL DEFAULT '',
    category_id TEXT NOT NULL DEFAULT '',
    max_uses INTEGER NOT NULL DEFAULT 1 CHECK (max_uses >= 1 AND max_uses <= 100),
    uses_count INTEGER NOT NULL DEFAULT 0 CHECK (uses_count >= 0),
    status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'USED', 'REVOKED', 'EXPIRED')),
    expires_at TIMESTAMPTZ NOT NULL,
    created_by_uid TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    used_by_uid TEXT NOT NULL DEFAULT '',
    used_at TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS invites (
    id TEXT PRIMARY KEY,
    token_hash TEXT NOT NULL UNIQUE,
    code_preview TEXT NOT NULL,
    role TEXT NOT NULL CHECK (role IN ('ADMIN', 'TEACHER', 'STUDENT', 'PARENT')),
    invited_email TEXT NOT NULL,
    invited_name TEXT NOT NULL DEFAULT '',
    group_id TEXT NOT NULL DEFAULT '',
    discipline_id TEXT NOT NULL DEFAULT '',
    category_id TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED')),
    expires_at TIMESTAMPTZ NOT NULL,
    created_by_uid TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    accepted_by_uid TEXT NOT NULL DEFAULT '',
    accepted_at TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS app_settings (
    id TEXT PRIMARY KEY CHECK (id = 'main'),
    academy_name TEXT NOT NULL DEFAULT 'Sports Athletic Lambayeque',
    timezone TEXT NOT NULL DEFAULT 'America/Lima',
    primary_phone TEXT NOT NULL DEFAULT '',
    push_configured BOOLEAN NOT NULL DEFAULT FALSE,
    email_configured BOOLEAN NOT NULL DEFAULT FALSE,
    maintenance_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    maintenance_message TEXT NOT NULL DEFAULT 'Estamos realizando mejoras en la plataforma.',
    maintenance_estimated_return TEXT NOT NULL DEFAULT '',
    whatsapp_number TEXT NOT NULL DEFAULT '',
    whatsapp_initial_message TEXT NOT NULL DEFAULT 'Hola, quiero información para inscribirme en Sports Athletic Lambayeque.',
    official_contact_info TEXT NOT NULL DEFAULT '',
    default_monthly_fee_pen NUMERIC(10, 2) NOT NULL DEFAULT 120.00 CHECK (default_monthly_fee_pen >= 1 AND default_monthly_fee_pen <= 10000),
    default_fee_due_day INTEGER NOT NULL DEFAULT 5 CHECK (default_fee_due_day BETWEEN 1 AND 28),
    sports_tops_visible_to_students BOOLEAN NOT NULL DEFAULT TRUE,
    sports_tops_visible_to_teachers BOOLEAN NOT NULL DEFAULT TRUE,
    izipay_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    izipay_environment TEXT NOT NULL DEFAULT 'TEST' CHECK (izipay_environment IN ('TEST', 'SANDBOX', 'PRODUCTION')),
    izipay_merchant_id TEXT NOT NULL DEFAULT '',
    izipay_public_key TEXT NOT NULL DEFAULT '',
    izipay_endpoint TEXT NOT NULL DEFAULT '',
    fee_reminders_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    reminder_days_before_due INTEGER NOT NULL DEFAULT 3 CHECK (reminder_days_before_due BETWEEN 1 AND 15),
    overdue_reminders_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    announcement_push_default_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    parent_portal_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    parent_consent_version TEXT NOT NULL DEFAULT 'v1',
    parent_consent_summary TEXT NOT NULL DEFAULT 'Autorizo la vinculación y supervisión deportiva de mi menor hijo(a).',
    maintenance_updated_by_uid TEXT NOT NULL DEFAULT '',
    maintenance_updated_by_name TEXT NOT NULL DEFAULT '',
    maintenance_updated_at TIMESTAMPTZ,
    updated_by_uid TEXT NOT NULL DEFAULT '',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO app_settings (id) VALUES ('main') ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS website_content (
    id TEXT PRIMARY KEY,
    section TEXT NOT NULL,
    title TEXT NOT NULL DEFAULT '',
    subtitle TEXT NOT NULL DEFAULT '',
    body TEXT NOT NULL DEFAULT '',
    cta_label TEXT NOT NULL DEFAULT '',
    cta_url TEXT NOT NULL DEFAULT '',
    image_url TEXT NOT NULL DEFAULT '',
    sort_order INTEGER NOT NULL DEFAULT 0,
    published BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by_uid TEXT NOT NULL DEFAULT '',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- =========================================================
-- 2. ACADEMIA BASE: DISCIPLINAS, CATEGORÍAS, SEDES, GRUPOS, PERFILES
-- =========================================================

CREATE TABLE IF NOT EXISTS disciplines (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    slug TEXT NOT NULL UNIQUE,
    description TEXT NOT NULL DEFAULT '',
    icon_name TEXT NOT NULL DEFAULT 'sports',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    monthly_fee_pen NUMERIC(10, 2) NOT NULL DEFAULT 120.00 CHECK (monthly_fee_pen >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS categories (
    id TEXT PRIMARY KEY,
    discipline_id TEXT REFERENCES disciplines(id) ON DELETE SET NULL,
    name TEXT NOT NULL,
    min_age INTEGER NOT NULL DEFAULT 5 CHECK (min_age >= 3 AND min_age <= 99),
    max_age INTEGER NOT NULL DEFAULT 18 CHECK (max_age >= min_age AND max_age <= 99),
    gender TEXT NOT NULL DEFAULT 'MIXTO',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS facilities (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    address TEXT NOT NULL DEFAULT '',
    city TEXT NOT NULL DEFAULT 'Chiclayo',
    field_type TEXT NOT NULL DEFAULT '',
    capacity INTEGER NOT NULL DEFAULT 30 CHECK (capacity >= 1),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS teacher_profiles (
    uid TEXT PRIMARY KEY REFERENCES users(uid) ON DELETE CASCADE,
    full_name TEXT NOT NULL,
    specialty TEXT NOT NULL DEFAULT '',
    phone TEXT NOT NULL DEFAULT '',
    discipline_ids JSONB NOT NULL DEFAULT '[]'::jsonb,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS training_groups (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    discipline_id TEXT NOT NULL REFERENCES disciplines(id) ON DELETE RESTRICT,
    category_id TEXT REFERENCES categories(id) ON DELETE SET NULL,
    facility_id TEXT REFERENCES facilities(id) ON DELETE SET NULL,
    teacher_uid TEXT REFERENCES teacher_profiles(uid) ON DELETE SET NULL,
    schedule_summary TEXT NOT NULL DEFAULT '',
    monthly_fee_pen NUMERIC(10, 2) NOT NULL DEFAULT 120.00 CHECK (monthly_fee_pen >= 0),
    max_capacity INTEGER NOT NULL DEFAULT 25 CHECK (max_capacity >= 1),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_groups_teacher ON training_groups (teacher_uid);

CREATE TABLE IF NOT EXISTS student_profiles (
    uid TEXT PRIMARY KEY REFERENCES users(uid) ON DELETE CASCADE,
    full_name TEXT NOT NULL,
    dni TEXT NOT NULL DEFAULT '',
    birth_date DATE,
    phone TEXT NOT NULL DEFAULT '',
    emergency_contact TEXT NOT NULL DEFAULT '',
    discipline_id TEXT REFERENCES disciplines(id) ON DELETE SET NULL,
    category_id TEXT REFERENCES categories(id) ON DELETE SET NULL,
    group_id TEXT REFERENCES training_groups(id) ON DELETE SET NULL,
    shirt_number INTEGER CHECK (shirt_number IS NULL OR (shirt_number >= 0 AND shirt_number <= 99)),
    position TEXT NOT NULL DEFAULT '',
    enrollment_status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (enrollment_status IN ('ACTIVE', 'PAUSED', 'INACTIVE', 'GRADUATED')),
    joined_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_students_group ON student_profiles (group_id);

CREATE TABLE IF NOT EXISTS guardian_links (
    id TEXT PRIMARY KEY,
    parent_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    relationship TEXT NOT NULL DEFAULT 'PADRE_MADRE',
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACTIVE', 'REVOKED')),
    can_view_finance BOOLEAN NOT NULL DEFAULT TRUE,
    can_view_attendance BOOLEAN NOT NULL DEFAULT TRUE,
    can_view_performance BOOLEAN NOT NULL DEFAULT TRUE,
    approved_by_uid TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (parent_uid, student_uid)
);

CREATE TABLE IF NOT EXISTS guardian_consents (
    id TEXT PRIMARY KEY,
    parent_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    consent_version TEXT NOT NULL,
    accepted BOOLEAN NOT NULL DEFAULT TRUE,
    accepted_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    revoked_at TIMESTAMPTZ,
    UNIQUE (parent_uid, student_uid, consent_version)
);

CREATE TABLE IF NOT EXISTS enrollment_requests (
    id TEXT PRIMARY KEY,
    applicant_name TEXT NOT NULL,
    applicant_email TEXT NOT NULL DEFAULT '',
    applicant_phone TEXT NOT NULL,
    student_age INTEGER CHECK (student_age IS NULL OR (student_age BETWEEN 3 AND 99)),
    discipline_id TEXT REFERENCES disciplines(id) ON DELETE SET NULL,
    preferred_schedule TEXT NOT NULL DEFAULT '',
    notes TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'CONTACTED', 'APPROVED', 'REJECTED')),
    reviewed_by_uid TEXT NOT NULL DEFAULT '',
    reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS events (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    event_date TIMESTAMPTZ NOT NULL,
    end_date TIMESTAMPTZ,
    location TEXT NOT NULL DEFAULT '',
    discipline_id TEXT REFERENCES disciplines(id) ON DELETE SET NULL,
    image_url TEXT NOT NULL DEFAULT '',
    public_visible BOOLEAN NOT NULL DEFAULT TRUE,
    created_by_uid TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- =========================================================
-- 3. HORARIOS, ASISTENCIA Y QR SEGURO
-- =========================================================

CREATE TABLE IF NOT EXISTS schedule_templates (
    id TEXT PRIMARY KEY,
    group_id TEXT NOT NULL REFERENCES training_groups(id) ON DELETE CASCADE,
    facility_id TEXT REFERENCES facilities(id) ON DELETE SET NULL,
    teacher_uid TEXT REFERENCES teacher_profiles(uid) ON DELETE SET NULL,
    day_of_week INTEGER NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    start_time TEXT NOT NULL, -- HH:mm
    end_time TEXT NOT NULL,   -- HH:mm
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by_uid TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS class_sessions (
    id TEXT PRIMARY KEY,
    template_id TEXT REFERENCES schedule_templates(id) ON DELETE SET NULL,
    group_id TEXT NOT NULL REFERENCES training_groups(id) ON DELETE CASCADE,
    facility_id TEXT REFERENCES facilities(id) ON DELETE SET NULL,
    teacher_uid TEXT REFERENCES teacher_profiles(uid) ON DELETE SET NULL,
    session_date DATE NOT NULL,
    start_time TEXT NOT NULL,
    end_time TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    cancellation_reason TEXT NOT NULL DEFAULT '',
    topic TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (group_id, session_date, start_time)
);

CREATE INDEX IF NOT EXISTS idx_class_sessions_date_group ON class_sessions (session_date, group_id);

CREATE TABLE IF NOT EXISTS schedule_exceptions (
    id TEXT PRIMARY KEY,
    template_id TEXT REFERENCES schedule_templates(id) ON DELETE CASCADE,
    group_id TEXT NOT NULL REFERENCES training_groups(id) ON DELETE CASCADE,
    exception_date DATE NOT NULL,
    type TEXT NOT NULL CHECK (type IN ('CANCELLED', 'RESCHEDULED', 'SUBSTITUTE_TEACHER')),
    reason TEXT NOT NULL DEFAULT '',
    new_start_time TEXT NOT NULL DEFAULT '',
    new_end_time TEXT NOT NULL DEFAULT '',
    substitute_teacher_uid TEXT DEFAULT '',
    created_by_uid TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS schedule_change_requests (
    id TEXT PRIMARY KEY,
    session_id TEXT NOT NULL REFERENCES class_sessions(id) ON DELETE CASCADE,
    group_id TEXT NOT NULL REFERENCES training_groups(id) ON DELETE CASCADE,
    requested_by_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
    requested_date DATE,
    requested_start_time TEXT NOT NULL DEFAULT '',
    reason TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    decided_by_uid TEXT NOT NULL DEFAULT '',
    decision_notes TEXT NOT NULL DEFAULT '',
    decided_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS attendance_qr_tokens (
    token_id TEXT PRIMARY KEY,
    session_id TEXT NOT NULL REFERENCES class_sessions(id) ON DELETE CASCADE,
    group_id TEXT NOT NULL REFERENCES training_groups(id) ON DELETE CASCADE,
    issued_by_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
    nonce TEXT NOT NULL,
    signature TEXT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS attendance_records (
    id TEXT PRIMARY KEY,
    session_id TEXT NOT NULL REFERENCES class_sessions(id) ON DELETE CASCADE,
    group_id TEXT NOT NULL REFERENCES training_groups(id) ON DELETE CASCADE,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    status TEXT NOT NULL CHECK (status IN ('PRESENT', 'LATE', 'ABSENT', 'EXCUSED')),
    method TEXT NOT NULL DEFAULT 'MANUAL' CHECK (method IN ('MANUAL', 'QR')),
    qr_token_id TEXT REFERENCES attendance_qr_tokens(token_id) ON DELETE SET NULL,
    recorded_by_uid TEXT NOT NULL,
    notes TEXT NOT NULL DEFAULT '',
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (session_id, student_uid)
);

CREATE INDEX IF NOT EXISTS idx_attendance_student ON attendance_records (student_uid, recorded_at DESC);

-- =========================================================
-- 4. FINANZAS E IZIPAY (BACKEND COMO ÚNICA AUTORIDAD)
-- =========================================================

CREATE TABLE IF NOT EXISTS student_fees (
    id TEXT PRIMARY KEY,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    group_id TEXT REFERENCES training_groups(id) ON DELETE SET NULL,
    period_key TEXT NOT NULL, -- YYYY-MM
    concept TEXT NOT NULL,
    amount_pen NUMERIC(10, 2) NOT NULL CHECK (amount_pen > 0),
    due_date DATE NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDIENTE' CHECK (status IN ('PENDIENTE', 'EN_REVISION', 'PAGADO', 'VENCIDO', 'RECHAZADO', 'ANULADO')),
    payment_method TEXT NOT NULL DEFAULT '',
    receipt_reference TEXT NOT NULL DEFAULT '',
    receipt_url TEXT NOT NULL DEFAULT '',
    receipt_submitted_by_uid TEXT NOT NULL DEFAULT '',
    receipt_submitted_at TIMESTAMPTZ,
    reviewed_by_uid TEXT NOT NULL DEFAULT '',
    reviewed_at TIMESTAMPTZ,
    rejection_reason TEXT NOT NULL DEFAULT '',
    idempotency_key TEXT DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (student_uid, period_key, concept)
);

CREATE INDEX IF NOT EXISTS idx_student_fees_student_status ON student_fees (student_uid, status);

CREATE TABLE IF NOT EXISTS izipay_transactions (
    id TEXT PRIMARY KEY,
    fee_id TEXT NOT NULL REFERENCES student_fees(id) ON DELETE RESTRICT,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    initiated_by_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE RESTRICT,
    amount_pen NUMERIC(10, 2) NOT NULL CHECK (amount_pen > 0),
    currency TEXT NOT NULL DEFAULT 'PEN',
    environment TEXT NOT NULL CHECK (environment IN ('TEST', 'SANDBOX', 'PRODUCTION')),
    status TEXT NOT NULL DEFAULT 'CREATED' CHECK (status IN ('CREATED', 'PENDING', 'PAID', 'FAILED', 'CANCELLED', 'BLOCKED_DISABLED')),
    external_order_id TEXT NOT NULL UNIQUE,
    external_tx_id TEXT NOT NULL DEFAULT '',
    form_token_redacted TEXT NOT NULL DEFAULT '',
    verified_hmac BOOLEAN NOT NULL DEFAULT FALSE,
    verified_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- =========================================================
-- 5. DEPORTES, PLANIFICACIÓN, COMPETENCIAS Y GAMIFICACIÓN
-- =========================================================

CREATE TABLE IF NOT EXISTS training_plans (
    id TEXT PRIMARY KEY,
    group_id TEXT NOT NULL REFERENCES training_groups(id) ON DELETE CASCADE,
    teacher_uid TEXT NOT NULL REFERENCES teacher_profiles(uid) ON DELETE CASCADE,
    title TEXT NOT NULL,
    objective TEXT NOT NULL DEFAULT '',
    microcycle TEXT NOT NULL DEFAULT '',
    session_date DATE NOT NULL,
    drills_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    status TEXT NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'PUBLISHED', 'COMPLETED', 'ARCHIVED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS sport_evaluations (
    id TEXT PRIMARY KEY,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    group_id TEXT NOT NULL REFERENCES training_groups(id) ON DELETE CASCADE,
    teacher_uid TEXT NOT NULL REFERENCES teacher_profiles(uid) ON DELETE RESTRICT,
    evaluated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    technical_score NUMERIC(4, 2) NOT NULL CHECK (technical_score BETWEEN 0 AND 20),
    tactical_score NUMERIC(4, 2) NOT NULL CHECK (tactical_score BETWEEN 0 AND 20),
    physical_score NUMERIC(4, 2) NOT NULL CHECK (physical_score BETWEEN 0 AND 20),
    attitude_score NUMERIC(4, 2) NOT NULL CHECK (attitude_score BETWEEN 0 AND 20),
    overall_score NUMERIC(4, 2) NOT NULL CHECK (overall_score BETWEEN 0 AND 20),
    comments TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS sport_incidents (
    id TEXT PRIMARY KEY,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    group_id TEXT NOT NULL REFERENCES training_groups(id) ON DELETE CASCADE,
    reported_by_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE RESTRICT,
    severity TEXT NOT NULL CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH')),
    category TEXT NOT NULL DEFAULT 'INJURY',
    description TEXT NOT NULL,
    resolved BOOLEAN NOT NULL DEFAULT FALSE,
    resolved_by_uid TEXT NOT NULL DEFAULT '',
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS student_achievements (
    id TEXT PRIMARY KEY,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    title TEXT NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    badge_code TEXT NOT NULL DEFAULT '',
    points INTEGER NOT NULL DEFAULT 10 CHECK (points >= 0),
    awarded_by_uid TEXT NOT NULL,
    awarded_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS sports_tops_entries (
    id TEXT PRIMARY KEY,
    period_key TEXT NOT NULL,
    discipline_id TEXT REFERENCES disciplines(id) ON DELETE SET NULL,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    student_name TEXT NOT NULL,
    metric_label TEXT NOT NULL DEFAULT 'Puntos',
    metric_value NUMERIC(10, 2) NOT NULL DEFAULT 0,
    rank_position INTEGER NOT NULL CHECK (rank_position >= 1),
    published BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS live_sports_sessions (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    group_id TEXT REFERENCES training_groups(id) ON DELETE SET NULL,
    discipline_id TEXT REFERENCES disciplines(id) ON DELETE SET NULL,
    home_team TEXT NOT NULL DEFAULT 'Sports Athletic',
    away_team TEXT NOT NULL DEFAULT 'Rival',
    home_score INTEGER NOT NULL DEFAULT 0 CHECK (home_score >= 0),
    away_score INTEGER NOT NULL DEFAULT 0 CHECK (away_score >= 0),
    period_label TEXT NOT NULL DEFAULT '1T',
    status TEXT NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED', 'LIVE', 'PAUSED', 'FINISHED')),
    created_by_uid TEXT NOT NULL,
    started_at TIMESTAMPTZ,
    ended_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS live_sports_events (
    id TEXT PRIMARY KEY,
    session_id TEXT NOT NULL REFERENCES live_sports_sessions(id) ON DELETE CASCADE,
    minute INTEGER NOT NULL DEFAULT 0 CHECK (minute >= 0),
    event_type TEXT NOT NULL,
    team_side TEXT NOT NULL DEFAULT 'HOME' CHECK (team_side IN ('HOME', 'AWAY', 'NEUTRAL')),
    player_uid TEXT,
    player_name TEXT NOT NULL DEFAULT '',
    detail TEXT NOT NULL DEFAULT '',
    created_by_uid TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS player_rankings (
    id TEXT PRIMARY KEY,
    season TEXT NOT NULL,
    discipline_id TEXT REFERENCES disciplines(id) ON DELETE SET NULL,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    points INTEGER NOT NULL DEFAULT 0,
    matches_played INTEGER NOT NULL DEFAULT 0,
    goals_or_scores INTEGER NOT NULL DEFAULT 0,
    assists INTEGER NOT NULL DEFAULT 0,
    rank_position INTEGER NOT NULL DEFAULT 1,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (season, discipline_id, student_uid)
);

CREATE TABLE IF NOT EXISTS tournaments (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    discipline_id TEXT REFERENCES disciplines(id) ON DELETE SET NULL,
    category_id TEXT REFERENCES categories(id) ON DELETE SET NULL,
    start_date DATE NOT NULL,
    end_date DATE,
    location TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'UPCOMING' CHECK (status IN ('UPCOMING', 'ACTIVE', 'FINISHED', 'CANCELLED')),
    public_visible BOOLEAN NOT NULL DEFAULT TRUE,
    created_by_uid TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS tournament_teams (
    id TEXT PRIMARY KEY,
    tournament_id TEXT NOT NULL REFERENCES tournaments(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    group_id TEXT REFERENCES training_groups(id) ON DELETE SET NULL,
    coach_name TEXT NOT NULL DEFAULT '',
    points INTEGER NOT NULL DEFAULT 0,
    played INTEGER NOT NULL DEFAULT 0,
    wins INTEGER NOT NULL DEFAULT 0,
    draws INTEGER NOT NULL DEFAULT 0,
    losses INTEGER NOT NULL DEFAULT 0,
    goals_for INTEGER NOT NULL DEFAULT 0,
    goals_against INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS tournament_matches (
    id TEXT PRIMARY KEY,
    tournament_id TEXT NOT NULL REFERENCES tournaments(id) ON DELETE CASCADE,
    home_team_id TEXT NOT NULL REFERENCES tournament_teams(id) ON DELETE CASCADE,
    away_team_id TEXT NOT NULL REFERENCES tournament_teams(id) ON DELETE CASCADE,
    match_date TIMESTAMPTZ NOT NULL,
    venue TEXT NOT NULL DEFAULT '',
    home_score INTEGER,
    away_score INTEGER,
    status TEXT NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED', 'LIVE', 'FINISHED', 'POSTPONED')),
    result_version INTEGER NOT NULL DEFAULT 1,
    updated_by_uid TEXT NOT NULL DEFAULT '',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS team_call_ups (
    id TEXT PRIMARY KEY,
    match_id TEXT REFERENCES tournament_matches(id) ON DELETE SET NULL,
    group_id TEXT NOT NULL REFERENCES training_groups(id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    event_date TIMESTAMPTZ NOT NULL,
    location TEXT NOT NULL DEFAULT '',
    player_uids JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_by_uid TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS team_lineups (
    id TEXT PRIMARY KEY,
    call_up_id TEXT REFERENCES team_call_ups(id) ON DELETE SET NULL,
    group_id TEXT NOT NULL REFERENCES training_groups(id) ON DELETE CASCADE,
    formation TEXT NOT NULL DEFAULT '4-3-3',
    starters_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    substitutes_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    notes TEXT NOT NULL DEFAULT '',
    created_by_uid TEXT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS academy_challenges (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    discipline_id TEXT REFERENCES disciplines(id) ON DELETE SET NULL,
    points_reward INTEGER NOT NULL DEFAULT 25 CHECK (points_reward >= 0),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    ends_at TIMESTAMPTZ,
    created_by_uid TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS challenge_participations (
    id TEXT PRIMARY KEY,
    challenge_id TEXT NOT NULL REFERENCES academy_challenges(id) ON DELETE CASCADE,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    status TEXT NOT NULL DEFAULT 'JOINED' CHECK (status IN ('JOINED', 'SUBMITTED', 'VERIFIED', 'REJECTED')),
    evidence_note TEXT NOT NULL DEFAULT '',
    verified_by_uid TEXT NOT NULL DEFAULT '',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (challenge_id, student_uid)
);

CREATE TABLE IF NOT EXISTS sports_tv_items (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    video_url TEXT NOT NULL,
    thumbnail_url TEXT NOT NULL DEFAULT '',
    discipline_id TEXT REFERENCES disciplines(id) ON DELETE SET NULL,
    public_visible BOOLEAN NOT NULL DEFAULT TRUE,
    created_by_uid TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- =========================================================
-- 6. COMUNICACIÓN, INVENTARIO, DOCUMENTOS LEGALES Y AUDITORÍA
-- =========================================================

CREATE TABLE IF NOT EXISTS announcements (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    body TEXT NOT NULL,
    audience_role TEXT NOT NULL DEFAULT 'ALL',
    group_id TEXT NOT NULL DEFAULT '',
    priority TEXT NOT NULL DEFAULT 'NORMAL' CHECK (priority IN ('LOW', 'NORMAL', 'HIGH', 'URGENT')),
    require_acknowledgement BOOLEAN NOT NULL DEFAULT FALSE,
    min_read_seconds INTEGER NOT NULL DEFAULT 5 CHECK (min_read_seconds BETWEEN 0 AND 120),
    version INTEGER NOT NULL DEFAULT 1,
    published_by_uid TEXT NOT NULL,
    published_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS announcement_versions (
    id TEXT PRIMARY KEY,
    announcement_id TEXT NOT NULL REFERENCES announcements(id) ON DELETE CASCADE,
    version INTEGER NOT NULL,
    title TEXT NOT NULL,
    body TEXT NOT NULL,
    edited_by_uid TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (announcement_id, version)
);

CREATE TABLE IF NOT EXISTS notification_deliveries (
    id TEXT PRIMARY KEY,
    announcement_id TEXT NOT NULL REFERENCES announcements(id) ON DELETE CASCADE,
    recipient_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
    opened_at TIMESTAMPTZ,
    acknowledged_at TIMESTAMPTZ,
    status TEXT NOT NULL DEFAULT 'SENT' CHECK (status IN ('SENT', 'OPENED', 'ACKNOWLEDGED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (announcement_id, recipient_uid)
);

CREATE TABLE IF NOT EXISTS notification_acknowledgements (
    id TEXT PRIMARY KEY,
    announcement_id TEXT NOT NULL REFERENCES announcements(id) ON DELETE CASCADE,
    user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
    announcement_version INTEGER NOT NULL,
    read_duration_ms INTEGER NOT NULL DEFAULT 0 CHECK (read_duration_ms >= 0),
    acknowledged_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (announcement_id, user_uid, announcement_version)
);

CREATE TABLE IF NOT EXISTS notification_preferences (
    uid TEXT PRIMARY KEY REFERENCES users(uid) ON DELETE CASCADE,
    announcements_push BOOLEAN NOT NULL DEFAULT TRUE,
    schedule_push BOOLEAN NOT NULL DEFAULT TRUE,
    finance_push BOOLEAN NOT NULL DEFAULT TRUE,
    sports_push BOOLEAN NOT NULL DEFAULT TRUE,
    email_digest BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS user_notifications (
    id TEXT PRIMARY KEY,
    user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
    category TEXT NOT NULL DEFAULT 'GENERAL',
    title TEXT NOT NULL,
    body TEXT NOT NULL,
    reference_type TEXT NOT NULL DEFAULT '',
    reference_id TEXT NOT NULL DEFAULT '',
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_user_notifications_uid ON user_notifications (user_uid, created_at DESC);

CREATE TABLE IF NOT EXISTS fcm_tokens (
    id TEXT PRIMARY KEY,
    user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
    token_hash TEXT NOT NULL,
    raw_token_encrypted TEXT NOT NULL DEFAULT '',
    platform TEXT NOT NULL DEFAULT 'ANDROID',
    device_label TEXT NOT NULL DEFAULT '',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_uid, token_hash)
);

CREATE TABLE IF NOT EXISTS notification_dispatch_logs (
    id TEXT PRIMARY KEY,
    announcement_id TEXT,
    target_uid TEXT NOT NULL DEFAULT '',
    channel TEXT NOT NULL CHECK (channel IN ('FCM_PUSH', 'IN_APP', 'EMAIL')),
    status TEXT NOT NULL CHECK (status IN ('QUEUED', 'SENT', 'FAILED', 'SKIPPED')),
    error_code TEXT NOT NULL DEFAULT '',
    dispatched_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS inventory_items (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    category TEXT NOT NULL DEFAULT 'EQUIPAMIENTO',
    facility_id TEXT REFERENCES facilities(id) ON DELETE SET NULL,
    total_qty INTEGER NOT NULL DEFAULT 0 CHECK (total_qty >= 0),
    available_qty INTEGER NOT NULL DEFAULT 0 CHECK (available_qty >= 0 AND available_qty <= total_qty),
    condition TEXT NOT NULL DEFAULT 'BUENO',
    min_threshold INTEGER NOT NULL DEFAULT 2 CHECK (min_threshold >= 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS inventory_movements (
    id TEXT PRIMARY KEY,
    item_id TEXT NOT NULL REFERENCES inventory_items(id) ON DELETE RESTRICT,
    movement_type TEXT NOT NULL CHECK (movement_type IN ('IN', 'OUT', 'LOAN', 'RETURN', 'ADJUSTMENT')),
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    actor_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE RESTRICT,
    borrower_uid TEXT DEFAULT '',
    notes TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS institutional_documents (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    category TEXT NOT NULL DEFAULT 'REGLAMENTO',
    content TEXT NOT NULL DEFAULT '',
    document_url TEXT NOT NULL DEFAULT '',
    version TEXT NOT NULL DEFAULT '1.0',
    audience TEXT NOT NULL DEFAULT 'ALL',
    published BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by_uid TEXT NOT NULL DEFAULT '',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS student_requests (
    id TEXT PRIMARY KEY,
    student_uid TEXT NOT NULL REFERENCES student_profiles(uid) ON DELETE CASCADE,
    request_type TEXT NOT NULL CHECK (request_type IN ('CONSTANCIA', 'PERMISO', 'CAMBIO_HORARIO', 'OTRO')),
    subject TEXT NOT NULL,
    description TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'IN_REVIEW', 'APPROVED', 'REJECTED')),
    response_notes TEXT NOT NULL DEFAULT '',
    handled_by_uid TEXT NOT NULL DEFAULT '',
    handled_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS reviews (
    id TEXT PRIMARY KEY,
    author_uid TEXT REFERENCES users(uid) ON DELETE SET NULL,
    author_name TEXT NOT NULL,
    rating INTEGER NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment TEXT NOT NULL,
    published BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS complaints (
    id TEXT PRIMARY KEY,
    reporter_uid TEXT REFERENCES users(uid) ON DELETE SET NULL,
    reporter_name TEXT NOT NULL,
    reporter_email TEXT NOT NULL DEFAULT '',
    category TEXT NOT NULL DEFAULT 'RECLAMO' CHECK (category IN ('RECLAMO', 'QUEJA', 'SUGERENCIA')),
    detail TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED')),
    resolution_notes TEXT NOT NULL DEFAULT '',
    resolved_by_uid TEXT NOT NULL DEFAULT '',
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS privacy_requests (
    id TEXT PRIMARY KEY,
    user_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
    request_type TEXT NOT NULL CHECK (request_type IN ('EXPORT', 'CORRECTION', 'DELETION')),
    reason TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'REJECTED')),
    handled_by_uid TEXT NOT NULL DEFAULT '',
    handled_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- =========================================================
-- 7. AUDITORÍA INMUTABLE (SOLO APPEND-ONLY)
-- =========================================================

CREATE TABLE IF NOT EXISTS audit_logs (
    id TEXT PRIMARY KEY,
    actor_uid TEXT NOT NULL,
    actor_email TEXT NOT NULL DEFAULT '',
    actor_role TEXT NOT NULL DEFAULT '',
    action TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    entity_id TEXT NOT NULL,
    previous_summary TEXT NOT NULL DEFAULT '',
    new_summary TEXT NOT NULL DEFAULT '',
    outcome TEXT NOT NULL DEFAULT 'SUCCESS' CHECK (outcome IN ('SUCCESS', 'DENIED', 'ERROR')),
    ip_address TEXT NOT NULL DEFAULT '',
    correlation_id TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_created_at ON audit_logs (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_logs_entity ON audit_logs (entity_type, entity_id);

CREATE OR REPLACE FUNCTION prevent_audit_log_mutation()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'audit_logs is append-only and immutable';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_audit_logs_immutable ON audit_logs;
CREATE TRIGGER trg_audit_logs_immutable
BEFORE UPDATE OR DELETE ON audit_logs
FOR EACH ROW EXECUTE FUNCTION prevent_audit_log_mutation();
