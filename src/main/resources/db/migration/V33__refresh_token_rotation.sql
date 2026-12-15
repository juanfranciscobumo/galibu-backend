-- Rotación de refresh tokens: jti del refresh vigente por usuario.
-- NULL en cuentas previas a la rotación: se fija en el primer refresh/login.
ALTER TABLE users ADD COLUMN current_refresh_jti VARCHAR(64) NULL;
