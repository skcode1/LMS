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
    PRIMARY KEY (id),
    CONSTRAINT chk_locations_lat CHECK (latitude BETWEEN -90.0 AND 90.0),
    CONSTRAINT chk_locations_lng CHECK (longitude BETWEEN -180.0 AND 180.0)
);

CREATE TABLE vehicles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    vehicle_code VARCHAR(50) NOT NULL UNIQUE,
    driver_name VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
    phone VARCHAR(20) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE INDEX idx_vehicles_status ON vehicles (status);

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
    CONSTRAINT fk_shipment_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicles(id),
    CONSTRAINT chk_shipments_progress CHECK (progress BETWEEN 0 AND 100)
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
    PRIMARY KEY (id),
    CONSTRAINT chk_inventory_stock_non_neg CHECK (stock >= 0),
    CONSTRAINT chk_inventory_price_non_neg CHECK (price >= 0)
);

CREATE INDEX idx_inventory_warehouse ON inventory_items (warehouse);
CREATE INDEX idx_inventory_category ON inventory_items (category);

CREATE TABLE telemetry_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    type VARCHAR(50) NOT NULL,
    description VARCHAR(200) NOT NULL,
    entity_id VARCHAR(100),
    timestamp DATETIME NOT NULL,
    PRIMARY KEY (id)
);
