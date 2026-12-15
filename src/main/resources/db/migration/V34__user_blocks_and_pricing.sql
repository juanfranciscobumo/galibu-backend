-- Bloqueos administrativos desde el monitor y precio de suscripción por usuario.
-- account_status admite además BLOCKED (bloqueo total, sin auto-reactivación).
ALTER TABLE users
    ADD COLUMN professional_blocked BOOLEAN NOT NULL DEFAULT 0,
    ADD COLUMN blocked_at BIGINT NULL,
    ADD COLUMN blocked_reason VARCHAR(255) NULL,
    ADD COLUMN custom_monthly_price DOUBLE NULL,
    ADD COLUMN custom_yearly_price DOUBLE NULL;
