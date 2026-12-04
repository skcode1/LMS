ALTER TABLE orders ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN created_by VARCHAR(255) NULL;
ALTER TABLE orders ADD COLUMN updated_by VARCHAR(255) NULL;

ALTER TABLE shipments ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE shipments ADD COLUMN created_by VARCHAR(255) NULL;
ALTER TABLE shipments ADD COLUMN updated_by VARCHAR(255) NULL;

ALTER TABLE inventory_items ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE inventory_items ADD COLUMN created_by VARCHAR(255) NULL;
ALTER TABLE inventory_items ADD COLUMN updated_by VARCHAR(255) NULL;

ALTER TABLE vehicles ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE vehicles ADD COLUMN created_by VARCHAR(255) NULL;
ALTER TABLE vehicles ADD COLUMN updated_by VARCHAR(255) NULL;

CREATE TABLE idempotency_keys (
    id BIGINT NOT NULL AUTO_INCREMENT,
    idempotency_key VARCHAR(128) NOT NULL,
    actor_email VARCHAR(255) NOT NULL,
    endpoint VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    response_status INT NOT NULL,
    response_body TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMP NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_idempotency_actor_endpoint_key UNIQUE (actor_email, endpoint, idempotency_key)
);

CREATE INDEX idx_idempotency_expires_at ON idempotency_keys (expires_at);

CREATE TABLE operational_audit_history (
    id BIGINT NOT NULL AUTO_INCREMENT,
    entity_type VARCHAR(64) NOT NULL,
    entity_id VARCHAR(64) NOT NULL,
    action VARCHAR(64) NOT NULL,
    actor_email VARCHAR(255) NOT NULL,
    previous_state TEXT NULL,
    new_state TEXT NULL,
    summary VARCHAR(512) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE INDEX idx_op_audit_entity_created ON operational_audit_history (entity_type, entity_id, created_at);
CREATE INDEX idx_op_audit_actor_created ON operational_audit_history (actor_email, created_at);
