-- V9: OAuth2 / Google login support
-- Adds google_id linkage, nullable password for OAuth-only accounts,
-- email verification flag, and case-insensitive email uniqueness.

-- Make password nullable so Google-only users do not need a dummy hash
ALTER TABLE users MODIFY COLUMN password VARCHAR(255) NULL;

-- Google subject identifier linkage
ALTER TABLE users ADD COLUMN google_id VARCHAR(255) NULL;
CREATE UNIQUE INDEX IF NOT EXISTS users_google_id_idx ON users (google_id);

-- Email verification flag
ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;

-- Case-insensitive unique email (prevents account splitting between
-- manual signup and Google OAuth across case/whitespace differences)
CREATE UNIQUE INDEX IF NOT EXISTS users_email_lower_idx
    ON users (LOWER(TRIM(email)));
