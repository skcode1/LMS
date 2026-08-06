# 🚚Logistics Management System

A full-stack, enterprise-grade Logistics Control and Operations Management System built to streamline supply chain tracking, warehouse inventory management, order dispatches, and real-time geospatial telemetry monitoring[cite: 1, 3, 4, 6, 8, 9].

---

## 📌 Executive Summary

**VIREX LOGI** provides real-time operational visibility across supply chain networks[cite: 1, 4, 8]. The system features:
- **Telemetry & SLA Monitoring**: Live tracking of active nodes, Redis stream performance, and SLA risk flags[cite: 1].
- **Monte Carlo ETA Simulations**: Probabilistic ETA distribution models comparing single-point estimates against statistical confidence intervals[cite: 1].
- **Geospatial Vehicle Tracking**: Leaflet-powered maps integrated with Open Source Routing Machine (OSRM) for dynamic route generation and live driver tracking[cite: 8].
- **Stock & Inventory Ledger**: Complete SKU asset control, warehouse location mapping, stock threshold badges, and interactive editing[cite: 3].
- **Order & Dispatch Ledger**: Transaction tracking, digital fleet slip generation, and order state lifecycle management[cite: 6].

---

## 🛠️ Tech Stack & Architecture

### **Frontend**
* **Core Library**: React.js[cite: 1, 2, 3, 4, 5, 6, 8]
* **Styling & Icons**: Tailwind CSS, Lucide React[cite: 1, 3, 4, 5, 6, 8]
* **Mapping & GIS**: Leaflet, React-Leaflet, OSRM Routing Engine[cite: 8]
* **Routing**: React Router DOM

### **Backend**
* **Framework**: Java / Spring Boot
* **Persistence & Sync**: MySQL / H2 Relational Database Engine[cite: 1, 9]
* **API Security & CORS**: Configured WebMvc CORS policies targeting client dev endpoints (`http://localhost:5173`)[cite: 9]

---

## 🚀 Key Modules & System Capabilities

### 1. Operations Control Dashboard
* **KPI Metrics**: Active shipments count, inventory stock metrics, Redis stream lag indicators, and potential SLA breaches[cite: 1].
* **ETA Probability Engine**: Monte Carlo simulation model evaluating arrival windows and confidence intervals[cite: 1].
* **Event Stream**: Real-time event log tracking inventory updates, GPS telemetry, route variance recalculations, and admin sessions[cite: 1].

### 2. Stock Ledger & Inventory Management
* **Multi-Category Management**: SKU classification across Electronics, Apparel, Home & Kitchen, Beauty, and Grocery[cite: 3].
* **Stock Health Tracking**: Automated badge updates for *In Stock*, *Low Stock*, and *Out of Stock* states[cite: 3].
* **Inline Operations**: Add, edit, or remove SKUs with real-time stock count sliders and warehouse location assignments[cite: 3].
* **Persistence**: Local caching via `localStorage` with relational backend API sync[cite: 3].

### 3. Geospatial Shipment Tracking
* **Live Route Engine**: Interactive map rendering with OSRM driving routes and straight-line fallback logic[cite: 8].
* **Dynamic Position Interpolation**: Truck position calculates along active polyline routes based on delivery completion progress[cite: 8].
* **ETA Prediction Model**: Automated calculation based on remaining distance, average heavy-vehicle speeds (60 km/h), and route progress[cite: 8].
* **Order History Timeline**: Step-by-step progress tracking (*Order Created* → *Driver Assigned* → *Dispatched* → *In Transit* → *Delivered*)[cite: 8].

### 4. Order & Dispatch Ledger
* **Transaction Tracking**: Log consignee entities, hub locations, dispatch timestamps, and status flags[cite: 6].
* **Digital Fleet Slips**: Generate printable dispatch slips with embedded live tracking metadata[cite: 6].

---

## 💻 Getting Started

### Prerequisites
- **Node.js**: `v18.0.0` or higher
- **Java Development Kit (JDK)**: `17` or higher
- **Maven**: `3.8+`

---

### Backend Installation & Setup

1. **Clone the repository:**
   ```bash
   git clone [https://github.com/skcode1/LMS_by_Mikko.git](https://github.com/skcode1/LMS_by_Mikko.git)
   cd LMS_by_Mikko
