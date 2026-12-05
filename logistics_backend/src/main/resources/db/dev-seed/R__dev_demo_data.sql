INSERT INTO locations (code, name, hub_type, city, state, latitude, longitude, country, created_by)
SELECT 'DEV-BLR-DC', 'DEV_FIXTURE Bengaluru Hub', 'DISTRIBUTION_CENTER', 'Bengaluru', 'Karnataka', 12.9716, 77.5946, 'IN', 'DEV_FIXTURE'
WHERE NOT EXISTS (SELECT 1 FROM locations WHERE code = 'DEV-BLR-DC' OR LOWER(city) = 'bengaluru');

INSERT INTO locations (code, name, hub_type, city, state, latitude, longitude, country, created_by)
SELECT 'DEV-BOM-DC', 'DEV_FIXTURE Mumbai Hub', 'DISTRIBUTION_CENTER', 'Mumbai', 'Maharashtra', 19.0760, 72.8777, 'IN', 'DEV_FIXTURE'
WHERE NOT EXISTS (SELECT 1 FROM locations WHERE code = 'DEV-BOM-DC' OR LOWER(city) = 'mumbai');

INSERT INTO locations (code, name, hub_type, city, state, latitude, longitude, country, created_by)
SELECT 'DEV-DEL-DC', 'DEV_FIXTURE Delhi Hub', 'DISTRIBUTION_CENTER', 'Delhi', 'Delhi', 28.6139, 77.2090, 'IN', 'DEV_FIXTURE'
WHERE NOT EXISTS (SELECT 1 FROM locations WHERE code = 'DEV-DEL-DC' OR LOWER(city) = 'delhi');

INSERT INTO locations (code, name, hub_type, city, state, latitude, longitude, country, created_by)
SELECT 'DEV-MAA-DC', 'DEV_FIXTURE Chennai Hub', 'DISTRIBUTION_CENTER', 'Chennai', 'Tamil Nadu', 13.0827, 80.2707, 'IN', 'DEV_FIXTURE'
WHERE NOT EXISTS (SELECT 1 FROM locations WHERE code = 'DEV-MAA-DC' OR LOWER(city) = 'chennai');

INSERT INTO vehicles (vehicle_code, registration_number, driver_name, status, phone, vehicle_class, capacity_kg, home_hub_code, created_by)
SELECT 'DEV-TRUCK-001', 'DEV-KA01-0001', 'DEV_FIXTURE Driver 1', 'AVAILABLE', NULL, 'HEAVY_TRUCK', 12000.00, 'DEV-BLR-DC', 'DEV_FIXTURE'
WHERE NOT EXISTS (SELECT 1 FROM vehicles WHERE vehicle_code = 'DEV-TRUCK-001');

INSERT INTO vehicles (vehicle_code, registration_number, driver_name, status, phone, vehicle_class, capacity_kg, home_hub_code, created_by)
SELECT 'DEV-TRUCK-002', 'DEV-TN01-0002', 'DEV_FIXTURE Driver 2', 'AVAILABLE', NULL, 'MEDIUM_VAN', 4500.00, 'DEV-MAA-DC', 'DEV_FIXTURE'
WHERE NOT EXISTS (SELECT 1 FROM vehicles WHERE vehicle_code = 'DEV-TRUCK-002');

INSERT INTO inventory_items (sku, name, variant, brand, category, stock, available_quantity, reserved_quantity, price, warehouse, warehouse_code, location, currency, reorder_threshold, stock_status, created_by)
SELECT 'DEV-SKU-001', 'DEV_FIXTURE Pallet Scanner', 'Standard', 'VirexDev', 'ELECTRONICS', 250, 250, 0, 1299.00, 'DEV_FIXTURE Chennai Hub', 'DEV-MAA-DC', 'Aisle A-01', 'INR', 25, 'IN_STOCK', 'DEV_FIXTURE'
WHERE NOT EXISTS (SELECT 1 FROM inventory_items WHERE sku = 'DEV-SKU-001');

INSERT INTO inventory_items (sku, name, variant, brand, category, stock, available_quantity, reserved_quantity, price, warehouse, warehouse_code, location, currency, reorder_threshold, stock_status, created_by)
SELECT 'DEV-SKU-002', 'DEV_FIXTURE Cold-Chain Crate', '40L', 'VirexDev', 'HOME_KITCHEN', 90, 90, 0, 899.00, 'DEV_FIXTURE Bengaluru Hub', 'DEV-BLR-DC', 'Aisle B-04', 'INR', 20, 'LOW_STOCK', 'DEV_FIXTURE'
WHERE NOT EXISTS (SELECT 1 FROM inventory_items WHERE sku = 'DEV-SKU-002');
