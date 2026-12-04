ALTER TABLE users ADD COLUMN token_version INT NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE user_mfa_recovery_codes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    code_hash VARCHAR(255) NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    used_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_mfa_recovery_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX idx_mfa_recovery_user_used ON user_mfa_recovery_codes (user_id, used);

CREATE TABLE password_history (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_pwd_history_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX idx_pwd_history_user_created ON password_history (user_id, created_at);

ALTER TABLE security_audit_logs ADD COLUMN role VARCHAR(32) NULL;
ALTER TABLE security_audit_logs ADD COLUMN portal_requested VARCHAR(32) NULL;
ALTER TABLE security_audit_logs ADD COLUMN failure_reason VARCHAR(512) NULL;
ALTER TABLE security_audit_logs ADD COLUMN correlation_id VARCHAR(64) NULL;
