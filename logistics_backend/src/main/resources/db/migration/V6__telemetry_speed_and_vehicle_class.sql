ALTER TABLE telemetry_events ADD COLUMN speed_kmh DOUBLE NULL;
ALTER TABLE telemetry_events ADD COLUMN latitude DOUBLE NULL;
ALTER TABLE telemetry_events ADD COLUMN longitude DOUBLE NULL;
CREATE INDEX idx_telemetry_entity_time ON telemetry_events (entity_id, timestamp);

ALTER TABLE vehicles ADD COLUMN vehicle_class VARCHAR(32) NOT NULL DEFAULT 'HEAVY_TRUCK';
