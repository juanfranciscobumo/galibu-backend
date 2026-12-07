-- El portafolio puede contener varias URLs de Firebase Storage separadas por '|'.
-- TEXT (~64 KB) se queda corto cuando hay muchas fotos o quedó un valor local
-- largo; ampliar a LONGTEXT evita `Data truncation` en users.work_photos.
SET @col_exists = (
    SELECT COUNT(*)
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'users'
      AND COLUMN_NAME = 'work_photos'
);
SET @col_type = (
    SELECT DATA_TYPE
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'users'
      AND COLUMN_NAME = 'work_photos'
);
SET @ddl = IF(
    @col_exists = 0,
    'ALTER TABLE users ADD COLUMN work_photos LONGTEXT NULL',
    IF(@col_type <> 'longtext', 'ALTER TABLE users MODIFY COLUMN work_photos LONGTEXT NULL', 'SELECT 1')
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
