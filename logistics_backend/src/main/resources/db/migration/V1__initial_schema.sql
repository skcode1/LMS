CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(255) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'CUSTOMER',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE TABLE locations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    city VARCHAR(100) NOT NULL UNIQUE,
    state VARCHAR(100) NOT NULL,
    latitude DOUBLE NOT NULL,
    longitude DOUBLE NOT NULL,
    country VARCHAR(50) NOT NULL DEFAULT 'IN',
    PRIMARY KEY (id)
);

CREATE TABLE vehicles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    vehicle_code VARCHAR(50) NOT NULL UNIQUE,
    driver_name VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
    phone VARCHAR(20),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE TABLE shipments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shipment_code VARCHAR(50) NOT NULL UNIQUE,
    origin VARCHAR(100) NOT NULL,
    destination VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    progress INT NOT NULL DEFAULT 0,
    source_lat DOUBLE,
    source_lng DOUBLE,
    dest_lat DOUBLE,
    dest_lng DOUBLE,
    vehicle_id BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_shipment_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicles(id)
);

CREATE TABLE orders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_reference VARCHAR(50) NOT NULL UNIQUE,
    customer VARCHAR(200) NOT NULL,
    location VARCHAR(200) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    dispatch_date DATETIME NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE TABLE inventory_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    sku VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(200) NOT NULL,
    variant VARCHAR(200),
    brand VARCHAR(100),
    category VARCHAR(50) NOT NULL,
    stock INT NOT NULL DEFAULT 0,
    price DECIMAL(10,2) NOT NULL,
    warehouse VARCHAR(200) NOT NULL,
    location VARCHAR(100) NOT NULL,
    stock_status VARCHAR(20) NOT NULL DEFAULT 'IN_STOCK',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE TABLE telemetry_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    type VARCHAR(50) NOT NULL,
    description VARCHAR(200) NOT NULL,
    entity_id VARCHAR(100),
    timestamp DATETIME NOT NULL,
    PRIMARY KEY (id)
);

-- Seed locations for geocoding (replaces hardcoded cityDatabase)
INSERT INTO locations (city, state, latitude, longitude, country) VALUES
('Bengaluru', 'Karnataka', 12.9716, 77.5946, 'IN'),
('Mumbai', 'Maharashtra', 19.0760, 72.8777, 'IN'),
('Delhi', 'Delhi', 28.6139, 77.2090, 'IN'),
('Chennai', 'Tamil Nadu', 13.0827, 80.2707, 'IN'),
('Hyderabad', 'Telangana', 17.3850, 78.4867, 'IN'),
('Pune', 'Maharashtra', 18.5204, 73.8567, 'IN'),
('Ahmedabad', 'Gujarat', 23.0225, 72.5714, 'IN'),
('Kolkata', 'West Bengal', 22.5726, 88.3639, 'IN');

-- Seed vehicles
INSERT INTO vehicles (vehicle_code, driver_name, status, phone) VALUES
('TRUCK-001', 'Rajesh Kumar', 'AVAILABLE', '+91-9876543210'),
('TRUCK-002', 'Amit Singh', 'AVAILABLE', '+91-9876543211'),
('TRUCK-003', 'Sunil Rao', 'MAINTENANCE', '+91-9876543212');

-- Seed inventory items
INSERT INTO inventory_items (sku, name, variant, brand, category, stock, price, warehouse, location, stock_status) VALUES
('AP-IP15PM-256', 'iPhone 15 Pro Max 256GB', 'Natural Titanium', 'Apple', 'ELECTRONICS', 247, 159999.00, 'Chennai DC', 'Zone A-12', 'IN_STOCK'),
('SA-GS24U-TB', 'Samsung Galaxy S24 Ultra', 'Titanium Black', 'Samsung', 'ELECTRONICS', 189, 129999.00, 'Bengaluru DC', 'Zone B-8', 'IN_STOCK'),
('AP-MBA-M3-16', 'MacBook Air M3 16GB', 'Space Gray', 'Apple', 'ELECTRONICS', 76, 134900.00, 'Mumbai DC', 'Zone C-5', 'LOW_STOCK'),
('RD-OT-BLK-XL', 'Cotton Oversized T-Shirt', 'Black XL', 'Roadster', 'APPAREL', 1247, 599.00, 'Chennai DC', 'Zone F-2', 'IN_STOCK'),
('PH-AFXXL-D7', 'Philips Air Fryer XXL', 'Digital 7.3L', 'Philips', 'HOME_KITCHEN', 89, 16995.00, 'Delhi DC', 'Zone I-6', 'LOW_STOCK'),
('MN-VCS-20E', 'Minimalist Vitamin C Serum', '20% + E Ferulic', 'Minimalist', 'BEAUTY', 987, 699.00, 'Mumbai DC', 'Zone L-3', 'IN_STOCK'),
('IG-BR5-C', 'India Gate Basmati Rice', '5kg Classic', 'India Gate', 'GROCERY', 2567, 749.00, 'Delhi DC', 'Zone N-1', 'IN_STOCK'),
('IK-MALM-QW', 'IKEA MALM Bed Frame', 'Queen White', 'IKEA', 'FURNITURE', 34, 24999.00, 'Bengaluru DC', 'Zone P-4', 'LOW_STOCK');
