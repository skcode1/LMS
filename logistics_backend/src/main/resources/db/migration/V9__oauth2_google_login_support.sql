-- V9: OAuth2 / Google login support
-- Adds google_id linkage, nullable password for OAuth-only accounts,
-- profile attributes, and email verification flag.

ALTER TABLE users ALTER COLUMN password SET NULL;

ALTER TABLE users ADD COLUMN google_id VARCHAR(255) NULL;
CREATE UNIQUE INDEX users_google_id_idx ON users (google_id);

ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN full_name VARCHAR(255) NULL;
ALTER TABLE users ADD COLUMN picture VARCHAR(500) NULL;
