CREATE TABLE delivery_partners (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id VARCHAR(64) NOT NULL DEFAULT 'DEFAULT',
    partner_code VARCHAR(64) NOT NULL,
    name VARCHAR(160) NOT NULL,
    contact_email VARCHAR(255) NULL,
    contact_phone VARCHAR(30) NULL,
    service_tier VARCHAR(24) NOT NULL DEFAULT 'STANDARD',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(255) NULL,
    updated_by VARCHAR(255) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_delivery_partner_org_code UNIQUE (organization_id, partner_code),
    CONSTRAINT chk_delivery_partner_tier CHECK (service_tier IN ('EXPRESS', 'STANDARD', 'FREIGHT'))
);

CREATE INDEX idx_delivery_partner_org_active ON delivery_partners (organization_id, active);

ALTER TABLE orders ADD COLUMN item_sku VARCHAR(64) NULL;
ALTER TABLE orders ADD COLUMN item_name VARCHAR(160) NULL;
ALTER TABLE orders ADD COLUMN origin_hub VARCHAR(120) NULL;
ALTER TABLE orders ADD COLUMN destination_city VARCHAR(120) NULL;
ALTER TABLE orders ADD COLUMN recipient_name VARCHAR(160) NULL;
ALTER TABLE orders ADD COLUMN recipient_phone VARCHAR(30) NULL;
ALTER TABLE orders ADD COLUMN notes VARCHAR(500) NULL;
ALTER TABLE orders ADD COLUMN cancellation_reason VARCHAR(500) NULL;
ALTER TABLE orders ADD COLUMN cancelled_by_role VARCHAR(30) NULL;
ALTER TABLE orders ADD COLUMN cancelled_at TIMESTAMP NULL;
ALTER TABLE orders ADD COLUMN shipment_id BIGINT NULL;

CREATE INDEX idx_orders_shipment_id ON orders (shipment_id);

ALTER TABLE shipments ADD COLUMN delivery_partner_id BIGINT NULL;
ALTER TABLE shipments ADD CONSTRAINT fk_shipment_delivery_partner FOREIGN KEY (delivery_partner_id) REFERENCES delivery_partners(id);
CREATE INDEX idx_shipments_delivery_partner ON shipments (delivery_partner_id);
