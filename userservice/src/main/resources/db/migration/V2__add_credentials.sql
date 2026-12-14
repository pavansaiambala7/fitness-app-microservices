-- Version 2: the user service becomes the identity provider (Keycloak is gone).
--
-- A new migration rather than an edit to V1: V1 may already be applied somewhere, and Flyway
-- refuses to start when an applied migration's checksum changes. Schemas only move forward.

ALTER TABLE users ADD COLUMN password_hash VARCHAR(100);
ALTER TABLE users ADD COLUMN role VARCHAR(16) NOT NULL DEFAULT 'USER';
ALTER TABLE users ADD CONSTRAINT ck_users_role CHECK (role IN ('USER', 'ADMIN'));

-- Email is now the login name: required and unique. The service lower-cases it before saving,
-- so a plain unique constraint is case-insensitive in practice.
ALTER TABLE users ALTER COLUMN email SET NOT NULL;
ALTER TABLE users ADD CONSTRAINT uk_users_email UNIQUE (email);
