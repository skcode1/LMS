ALTER TABLE locations ADD COLUMN code VARCHAR(64) NULL;
ALTER TABLE locations ADD COLUMN name VARCHAR(150) NULL;
ALTER TABLE locations ADD COLUMN hub_type VARCHAR(32) NOT NULL DEFAULT 'WAREHOUSE';
ALTER TABLE locations ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE locations ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE locations ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE locations ADD COLUMN created_by VARCHAR(255) NULL;
ALTER TABLE locations ADD COLUMN updated_by VARCHAR(255) NULL;
ALTER TABLE locations ADD CONSTRAINT uq_locations_code UNIQUE (code);

ALTER TABLE vehicles ADD COLUMN registration_number VARCHAR(64) NULL;
ALTER TABLE vehicles ADD COLUMN capacity_kg DECIMAL(10,2) NULL;
ALTER TABLE vehicles ADD COLUMN home_hub_code VARCHAR(64) NULL;
ALTER TABLE vehicles ADD CONSTRAINT uq_vehicles_registration UNIQUE (registration_number);
ALTER TABLE vehicles ADD CONSTRAINT chk_vehicles_capacity_pos CHECK (capacity_kg IS NULL OR capacity_kg > 0);

ALTER TABLE inventory_items ADD COLUMN warehouse_code VARCHAR(64) NOT NULL DEFAULT 'GLOBAL';
ALTER TABLE inventory_items ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'INR';
ALTER TABLE inventory_items ADD COLUMN reorder_threshold INT NOT NULL DEFAULT 20;
ALTER TABLE inventory_items ADD CONSTRAINT uq_inventory_sku_warehouse UNIQUE (sku, warehouse_code);
ALTER TABLE inventory_items ADD CONSTRAINT chk_inventory_reorder_non_neg CHECK (reorder_threshold >= 0);
