-- Eliminación de cuenta reversible con anonimización diferida.
-- ACTIVE: cuenta normal.
-- DEACTIVATED: el usuario pidió eliminarla; puede reactivarla antes de purge_at.
-- ANONYMIZED: se suprimieron los datos personales; la fila se conserva para no
-- romper el historial de la contraparte ni las referencias financieras.
ALTER TABLE users
    ADD COLUMN account_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN deactivated_at BIGINT NULL,
    ADD COLUMN purge_at BIGINT NULL,
    ADD COLUMN anonymized_at BIGINT NULL;

CREATE INDEX idx_users_account_status ON users (account_status);
CREATE INDEX idx_users_purge ON users (account_status, purge_at);
