# 🚚Logistics Management System

A full-stack, enterprise-grade Logistics Control and Operations Management System built to streamline supply chain tracking, warehouse inventory management, order dispatches, and real-time geospatial telemetry monitoring

---

## 📌 Executive Summary

The system provides real-time operational visibility across supply chain networks. The system features:
- **Telemetry & SLA Monitoring**: Live tracking of active nodes, Redis stream performance, and SLA risk flags
- **Monte Carlo ETA Simulations**: Probabilistic ETA distribution models comparing single-point estimates against statistical confidence intervals
- **Geospatial Vehicle Tracking**: Leaflet-powered maps integrated with Open Source Routing Machine (OSRM) for dynamic route generation and live driver tracking
- **Stock & Inventory Ledger**: Complete SKU asset control, warehouse location mapping, stock threshold badges, and interactive editing
- **Order & Dispatch Ledger**: Transaction tracking, digital fleet slip generation, and order state lifecycle management

---

## 🛠️ Tech Stack & Architecture

### **Frontend**
* **Core Library**: React.js
* **Styling & Icons**: Tailwind CSS, Lucide React
* **Mapping & GIS**: Leaflet, React-Leaflet, OSRM Routing Engine
* **Routing**: React Router DOM

### **Backend**
* **Framework**: Java / Spring Boot
* **Persistence & Sync**: MySQL / H2 Relational Database Engine
* **API Security & CORS**: Configured WebMvc CORS policies targeting client dev endpoints (`http://localhost:5173`)

---

## 🚀 Key Modules & System Capabilities

### 1. Operations Control Dashboard
* **KPI Metrics**: Active shipments count, inventory stock metrics, Redis stream lag indicators, and potential SLA breaches
* **ETA Probability Engine**: Monte Carlo simulation model evaluating arrival windows and confidence intervals
* **Event Stream**: Real-time event log tracking inventory updates, GPS telemetry, route variance recalculations, and admin sessions

### 2. Stock Ledger & Inventory Management
* **Multi-Category Management**: SKU classification across Electronics, Apparel, Home & Kitchen, Beauty, and Grocery
* **Stock Health Tracking**: Automated badge updates for *In Stock*, *Low Stock*, and *Out of Stock* states
* **Inline Operations**: Add, edit, or remove SKUs with real-time stock count sliders and warehouse location assignments
* **Persistence**: Local caching via `localStorage` with relational backend API sync

### 3. Geospatial Shipment Tracking
* **Live Route Engine**: Interactive map rendering with OSRM driving routes and straight-line fallback logic
* **Dynamic Position Interpolation**: Truck position calculates along active polyline routes based on delivery completion progress
* **ETA Prediction Model**: Automated calculation based on remaining distance, average heavy-vehicle speeds (60 km/h), and route progress
* **Order History Timeline**: Step-by-step progress tracking (*Order Created* → *Driver Assigned* → *Dispatched* → *In Transit* → *Delivered*)

### 4. Order & Dispatch Ledger
* **Transaction Tracking**: Log consignee entities, hub locations, dispatch timestamps, and status flags
* **Digital Fleet Slips**: Generate printable dispatch slips with embedded live tracking metadata

---

## 💻 Getting Started

### Prerequisites
- **Node.js**: `v20.0.0` or higher
- **Java Development Kit (JDK)**: `21`
- **Maven**: `3.9+` (or use included `./mvnw`)
- **Docker & Docker Compose**: For containerized MySQL, Redis, backend, and frontend

---

### Active Architecture vs. Legacy Modules
- **Active Backend**: `logistics_backend/` is the active Spring Boot 3.2.5 monolithic backend wired into `docker-compose.yml`.
- **Active Frontend**: `logistics__frontend/` is the React + Vite frontend.
- **Legacy / Archived Modules**: `logistics_backend/logistics_microservices/` (`inventory` and `shipment`) are legacy/archived standalone modules not used by `docker-compose.yml` or the frontend.

---

### Running Locally (Dev Mode)
1. **Start Redis (for Streams + WebSocket Pub/Sub):**
   ```bash
   docker run -d --name lms_redis -p 6379:6379 redis:7-alpine
   ```
2. **Start the Backend (`dev` profile with H2):**
   ```bash
   cd logistics_backend
   cp .env.example .env
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
   ```
3. **Start the Frontend:**
   ```bash
   cd logistics__frontend
   cp .env.example .env
   npm install
   npm run dev
   ```

### Running Full Stack (Docker Compose + MySQL `prod` Profile)
```bash
docker compose up --build
```
- **Frontend**: `http://localhost:5173`
- **Backend API & STOMP WebSocket**: `http://localhost:8080`

### Authentication & Roles

- Public `/login` **Create Account** and `POST /api/auth/register` create `CUSTOMER` accounts only. The public DTO never accepts a role field, and the server explicitly assigns `CUSTOMER`.
- Initial `ADMIN` and `OPERATOR` accounts are created by `DataSeeder` only when the `users` table is empty.
- Ongoing privileged accounts must be created through `POST /api/admin/users` by an authenticated `ROLE_ADMIN` user.
- All roles can use the standard `/login` flow, optional TOTP MFA under `/security`, and role-specific access enforced by Spring Security and REST/STOMP authorization rules.

Production deployments must set `SEED_ADMIN_EMAIL`, `SEED_ADMIN_PASSWORD`, `SEED_OPERATOR_EMAIL`, and `SEED_OPERATOR_PASSWORD` before the first boot. Do not use example or weak seed passwords. Bootstrap passwords must be rotated and MFA enrolled after first sign-in.

See [Role-Based Access & Account Provisioning](docs/ACCESS_AND_PROVISIONING.md) for the role matrix, onboarding flows, provisioning API, audit behavior, and troubleshooting.
