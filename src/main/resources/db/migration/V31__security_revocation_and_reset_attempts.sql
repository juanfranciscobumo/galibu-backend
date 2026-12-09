-- Revocación de sesiones por usuario + intentos de recuperación por token.
ALTER TABLE users
    ADD COLUMN token_version INT NOT NULL DEFAULT 0;

ALTER TABLE password_reset_tokens
    ADD COLUMN failed_attempts INT NOT NULL DEFAULT 0;
