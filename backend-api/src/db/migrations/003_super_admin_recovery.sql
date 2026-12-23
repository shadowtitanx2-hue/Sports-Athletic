-- SPORTS ATHLETIC LAMBAYEQUE - Recuperación Independiente y Segura de SUPER_ADMIN

-- 1. Garantizar que nunca exista más de una cuenta con rol SUPER_ADMIN en PostgreSQL.
CREATE UNIQUE INDEX IF NOT EXISTS idx_users_single_super_admin
    ON users (role)
    WHERE role = 'SUPER_ADMIN';

-- 2. Tabla dedicada para desafíos temporales de recuperación del SUPER_ADMIN.
--    Permanece aislada de admin_access_codes para no alterar el modelo de ADMIN/TEACHER/STUDENT/PARENT.
CREATE TABLE IF NOT EXISTS super_admin_recovery_challenges (
    id TEXT PRIMARY KEY,
    target_uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE,
    target_email_normalized TEXT NOT NULL,
    code_hash TEXT NOT NULL UNIQUE,
    code_prefix TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'USED', 'REVOKED', 'EXPIRED', 'LOCKED')),
    max_uses INTEGER NOT NULL DEFAULT 1 CHECK (max_uses = 1),
    uses_count INTEGER NOT NULL DEFAULT 0 CHECK (uses_count >= 0 AND uses_count <= 1),
    max_attempts INTEGER NOT NULL DEFAULT 5 CHECK (max_attempts BETWEEN 1 AND 10),
    attempts_count INTEGER NOT NULL DEFAULT 0 CHECK (attempts_count >= 0),
    expires_at TIMESTAMPTZ NOT NULL,
    issued_by_operator TEXT NOT NULL DEFAULT '',
    reason TEXT NOT NULL DEFAULT '',
    used_by_uid TEXT REFERENCES users(uid) ON DELETE SET NULL,
    used_at TIMESTAMPTZ,
    last_attempt_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_sa_recovery_target_uid_status
    ON super_admin_recovery_challenges (target_uid, status, created_at DESC);

CREATE UNIQUE INDEX IF NOT EXISTS idx_sa_recovery_one_active_per_uid
    ON super_admin_recovery_challenges (target_uid)
    WHERE status = 'ACTIVE';
