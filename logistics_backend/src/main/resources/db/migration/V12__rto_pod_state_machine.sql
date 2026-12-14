-- V12: Return-to-Origin (RTO) and Proof-of-Delivery (POD) state machine
-- Adds RTO tracking fields to orders and shipments, plus POD fields on shipments

ALTER TABLE orders ADD COLUMN rto_reason VARCHAR(500) NULL;
ALTER TABLE orders ADD COLUMN rto_requested_at TIMESTAMP NULL;
ALTER TABLE orders ADD COLUMN rto_completed_at TIMESTAMP NULL;

ALTER TABLE shipments ADD COLUMN rto_reason VARCHAR(500) NULL;
ALTER TABLE shipments ADD COLUMN rto_requested_at TIMESTAMP NULL;
ALTER TABLE shipments ADD COLUMN rto_completed_at TIMESTAMP NULL;
ALTER TABLE shipments ADD COLUMN pod_notes VARCHAR(500) NULL;
ALTER TABLE shipments ADD COLUMN delivered_by_role VARCHAR(30) NULL;

-- Ensure status columns support all lifecycle values
ALTER TABLE orders MODIFY COLUMN status VARCHAR(30) NOT NULL DEFAULT 'PENDING';
ALTER TABLE shipments MODIFY COLUMN status VARCHAR(30) NOT NULL DEFAULT 'PENDING';

CREATE INDEX idx_orders_rto_requested ON orders (rto_requested_at);
CREATE INDEX idx_shipments_rto_requested ON shipments (rto_requested_at);
CREATE INDEX idx_orders_rto_completed ON orders (rto_completed_at);
CREATE INDEX idx_shipments_rto_completed ON shipments (rto_completed_at);
CREATE INDEX idx_shipments_delivered_by ON shipments (delivered_by_role);
