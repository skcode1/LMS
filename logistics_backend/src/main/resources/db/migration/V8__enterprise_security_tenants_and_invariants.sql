CREATE TABLE organizations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(200) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

INSERT INTO organizations (code, name, active)
VALUES ('DEFAULT', 'Default Enterprise Organization', TRUE);

ALTER TABLE users ADD COLUMN organization_id VARCHAR(64) NOT NULL DEFAULT 'DEFAULT';
CREATE INDEX idx_users_org ON users (organization_id);

ALTER TABLE locations ADD COLUMN organization_id VARCHAR(64) NOT NULL DEFAULT 'DEFAULT';
CREATE INDEX idx_locations_org ON locations (organization_id);

ALTER TABLE vehicles ADD COLUMN organization_id VARCHAR(64) NOT NULL DEFAULT 'DEFAULT';
CREATE INDEX idx_vehicles_org ON vehicles (organization_id);

ALTER TABLE inventory_items ADD COLUMN organization_id VARCHAR(64) NOT NULL DEFAULT 'DEFAULT';
CREATE INDEX idx_inventory_org ON inventory_items (organization_id);

ALTER TABLE orders ADD COLUMN organization_id VARCHAR(64) NOT NULL DEFAULT 'DEFAULT';
ALTER TABLE orders ADD COLUMN owner_user_id BIGINT NULL;
CREATE INDEX idx_orders_org ON orders (organization_id);
CREATE INDEX idx_orders_owner ON orders (organization_id, owner_user_id);

ALTER TABLE shipments ADD COLUMN organization_id VARCHAR(64) NOT NULL DEFAULT 'DEFAULT';
CREATE INDEX idx_shipments_org ON shipments (organization_id);

ALTER TABLE telemetry_events ADD COLUMN organization_id VARCHAR(64) NOT NULL DEFAULT 'DEFAULT';
CREATE INDEX idx_telemetry_org_time ON telemetry_events (organization_id, timestamp);

ALTER TABLE operational_audit_history ADD COLUMN organization_id VARCHAR(64) NOT NULL DEFAULT 'DEFAULT';
CREATE INDEX idx_op_audit_org_created ON operational_audit_history (organization_id, created_at);

ALTER TABLE idempotency_records ADD COLUMN organization_id VARCHAR(64) NOT NULL DEFAULT 'DEFAULT';
CREATE INDEX idx_idempotency_org ON idempotency_records (organization_id, expires_at);

ALTER TABLE security_audit_logs ADD COLUMN organization_id VARCHAR(64) NOT NULL DEFAULT 'DEFAULT';
CREATE INDEX idx_sec_audit_org ON security_audit_logs (organization_id, created_at);

UPDATE inventory_items
SET available_quantity = CASE WHEN available_quantity < 0 THEN 0 ELSE available_quantity END,
    reserved_quantity = CASE WHEN reserved_quantity < 0 THEN 0 ELSE reserved_quantity END;

UPDATE inventory_items
SET stock = available_quantity + reserved_quantity,
    stock_status = CASE
        WHEN available_quantity <= 0 THEN 'OUT_OF_STOCK'
        WHEN available_quantity <= reorder_threshold THEN 'LOW_STOCK'
        ELSE 'IN_STOCK'
    END;

ALTER TABLE inventory_items
    ADD CONSTRAINT chk_inventory_stock_sum CHECK (stock = available_quantity + reserved_quantity);
ALTER TABLE inventory_items
    ADD CONSTRAINT chk_inventory_reserved_le_stock CHECK (reserved_quantity <= stock);
ALTER TABLE inventory_items
    ADD CONSTRAINT chk_inventory_available_le_stock CHECK (available_quantity <= stock);
ALTER TABLE inventory_items
    ADD CONSTRAINT chk_inventory_stock_status_valid CHECK (stock_status IN ('IN_STOCK', 'LOW_STOCK', 'OUT_OF_STOCK'));
ALTER TABLE inventory_items
    ADD CONSTRAINT chk_inventory_stock_status_zero CHECK (
        (available_quantity = 0 AND stock_status = 'OUT_OF_STOCK')
        OR (available_quantity > 0 AND stock_status IN ('IN_STOCK', 'LOW_STOCK'))
    );

UPDATE orders
SET status = UPPER(status),
    reservation_state = UPPER(reservation_state),
    quantity = CASE WHEN quantity < 0 THEN 0 ELSE quantity END;

UPDATE orders
SET reservation_state = 'RELEASED'
WHERE status = 'CANCELLED' AND reservation_state = 'RESERVED';

UPDATE orders
SET reservation_state = 'COMMITTED'
WHERE status = 'DELIVERED' AND reservation_state = 'RESERVED';

ALTER TABLE orders
    ADD CONSTRAINT chk_orders_status CHECK (status IN ('PENDING', 'CONFIRMED', 'IN_TRANSIT', 'DELIVERED', 'CANCELLED'));
ALTER TABLE orders
    ADD CONSTRAINT chk_orders_reservation_state CHECK (reservation_state IN ('NONE', 'RESERVED', 'COMMITTED', 'RELEASED'));
ALTER TABLE orders
    ADD CONSTRAINT chk_orders_quantity_non_neg CHECK (quantity >= 0);
ALTER TABLE orders
    ADD CONSTRAINT chk_orders_cancelled_not_reserved CHECK (NOT (status = 'CANCELLED' AND reservation_state = 'RESERVED'));
ALTER TABLE orders
    ADD CONSTRAINT chk_orders_delivered_not_reserved CHECK (NOT (status = 'DELIVERED' AND reservation_state = 'RESERVED'));

UPDATE shipments
SET status = UPPER(status),
    progress = CASE WHEN status = 'DELIVERED' THEN 100 WHEN status = 'PENDING' THEN 0 ELSE progress END;

ALTER TABLE shipments
    ADD CONSTRAINT chk_shipments_status CHECK (status IN ('PENDING', 'IN_TRANSIT', 'DELIVERED', 'CANCELLED'));
ALTER TABLE shipments
    ADD CONSTRAINT chk_shipments_delivered_progress CHECK (status <> 'DELIVERED' OR progress = 100);
ALTER TABLE shipments
    ADD CONSTRAINT chk_shipments_pending_progress CHECK (status <> 'PENDING' OR progress = 0);
