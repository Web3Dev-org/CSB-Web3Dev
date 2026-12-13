-- =====================================================================
--  Migrare Admin Panel v2 (epic KAN-87) — se rulează peste schema.sql existent
--  MySQL 8.4+
-- =====================================================================

SET NAMES utf8mb4;

-- KAN-89: invalidarea token-urilor JWT la schimbarea parolei
-- (JwtAuthenticationFilter respinge token-urile cu iat < password_changed_at)
ALTER TABLE users
    ADD COLUMN password_changed_at DATETIME NULL
        AFTER last_login_at;

-- KAN-94: trasabilitatea verificării statutului de către admin
ALTER TABLE users
    ADD COLUMN status_verified_at DATETIME NULL
        AFTER status_verified,
    ADD COLUMN status_verified_by BIGINT UNSIGNED NULL
        AFTER status_verified_at,
    ADD CONSTRAINT fk_users_verified_by
        FOREIGN KEY (status_verified_by) REFERENCES users(id);
