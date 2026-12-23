-- SPORTS ATHLETIC LAMBAYEQUE - Recuperación Segura de Acceso por Cuenta
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS must_reset_access_code BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX IF NOT EXISTS idx_admin_access_codes_target_email_status
    ON admin_access_codes (LOWER(target_email), status);
