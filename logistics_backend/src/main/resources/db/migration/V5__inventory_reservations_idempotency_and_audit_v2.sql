-- Module 1 & 3: Inventory available vs reserved quantities with non-negative checks
ALTER TABLE inventory_items ADD COLUMN available_quantity INT NOT NULL DEFAULT 0;
ALTER TABLE inventory_items ADD COLUMN reserved_quantity INT NOT NULL DEFAULT 0;
UPDATE inventory_items SET available_quantity = stock, reserved_quantity = 0;

ALTER TABLE inventory_items ADD CONSTRAINT chk_inventory_available_non_neg CHECK (available_quantity >= 0);
ALTER TABLE inventory_items ADD CONSTRAINT chk_inventory_reserved_non_neg CHECK (reserved_quantity >= 0);

-- Module 3: Order reservation state and normalized order line items
ALTER TABLE orders ADD COLUMN inventory_item_id BIGINT NULL;
ALTER TABLE orders ADD COLUMN quantity INT NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN reservation_state VARCHAR(24) NOT NULL DEFAULT 'NONE';
ALTER TABLE orders ADD CONSTRAINT fk_order_inventory_item FOREIGN KEY (inventory_item_id) REFERENCES inventory_items(id);
CREATE INDEX idx_orders_inventory_item ON orders (inventory_item_id);

CREATE TABLE order_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    inventory_item_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(10,2) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(255) NULL,
    updated_by VARCHAR(255) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE,
    CONSTRAINT fk_order_items_inventory FOREIGN KEY (inventory_item_id) REFERENCES inventory_items(id),
    CONSTRAINT chk_order_item_qty_pos CHECK (quantity > 0)
);
CREATE INDEX idx_order_items_order ON order_items (order_id);
CREATE INDEX idx_order_items_inventory ON order_items (inventory_item_id);

-- Module 3: Link shipments optionally to an order for dispatch commit / cancel release
ALTER TABLE shipments ADD COLUMN order_id BIGINT NULL;
ALTER TABLE shipments ADD CONSTRAINT fk_shipment_order FOREIGN KEY (order_id) REFERENCES orders(id);
CREATE INDEX idx_shipments_order ON shipments (order_id);

-- Module 2: Idempotency records table with IN_PROGRESS / COMPLETED status & composite uniqueness
CREATE TABLE idempotency_records (
    id BIGINT NOT NULL AUTO_INCREMENT,
    idempotency_key VARCHAR(128) NOT NULL,
    actor_email VARCHAR(255) NOT NULL,
    http_method VARCHAR(16) NOT NULL,
    request_path VARCHAR(255) NOT NULL,
    request_payload_hash VARCHAR(64) NOT NULL,
    status VARCHAR(24) NOT NULL,
    response_status INT NULL,
    response_body TEXT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMP NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_idempotency_key_actor_method_path UNIQUE (idempotency_key, actor_email, http_method, request_path)
);

CREATE INDEX idx_idempotency_records_expires_at ON idempotency_records (expires_at);

INSERT INTO idempotency_records (
    idempotency_key, actor_email, http_method, request_path,
    request_payload_hash, status, response_status, response_body, created_at, expires_at
)
SELECT
    idempotency_key, actor_email, 'POST', endpoint,
    request_hash, 'COMPLETED', response_status, response_body, created_at, expires_at
FROM idempotency_keys;

-- Module 4: Rich immutable operational audit fields
ALTER TABLE operational_audit_history ADD COLUMN correlation_id VARCHAR(64) NULL;
ALTER TABLE operational_audit_history ADD COLUMN idempotency_key VARCHAR(128) NULL;
ALTER TABLE operational_audit_history ADD COLUMN actor_role VARCHAR(32) NULL;
ALTER TABLE operational_audit_history ADD COLUMN previous_version BIGINT NULL;
ALTER TABLE operational_audit_history ADD COLUMN new_version BIGINT NULL;
ALTER TABLE operational_audit_history ADD COLUMN delta_summary VARCHAR(512) NULL;
ALTER TABLE operational_audit_history ADD COLUMN reference_code VARCHAR(128) NULL;

CREATE INDEX idx_op_audit_action_created ON operational_audit_history (action, created_at);
