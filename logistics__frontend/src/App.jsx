import React, { useState } from 'react';
import { BrowserRouter, Routes, Route, Navigate, Outlet } from 'react-router-dom';
import 'leaflet-routing-machine/dist/leaflet-routing-machine.css';
// 1. CRITICAL: ALL IMPORTS MUST BE HERE
import Navbar from './components/navbar';
import Dashboard from './components/dashboard';
import Login from './components/login';
import Orders from './components/orders';
import Shipments from './components/shipment'; 
import Inventory from './components/inventory'; // THE MISSING IMPORT

function App() {
  const [isLoggedIn, setIsLoggedIn] = useState(() => {
    return localStorage.getItem('virex_auth') === 'true';
  });

  const handleLogin = () => {
    localStorage.setItem('virex_auth', 'true');
    setIsLoggedIn(true);
  };

  const handleLogout = () => {
    localStorage.removeItem('virex_auth');
    setIsLoggedIn(false);
  };

  return (
    <BrowserRouter>
      <Routes>
        {/* Public Route */}
        <Route 
          path="/" 
          element={
            isLoggedIn ? <Navigate to="/dashboard" replace /> : <Login onLogin={handleLogin} />
          } 
        />

        {/* Protected Routes Wrapper */}
        <Route 
          path="/*" 
          element={
            isLoggedIn ? (
              <DashboardLayout onLogout={handleLogout} />
            ) : (
              <Navigate to="/" replace />
            )
          } 
        >
          {/* Nested Routes render inside the <Outlet /> of DashboardLayout */}
          <Route path="dashboard" element={<Dashboard />} />
          <Route path="inventory" element={<Inventory />} />
          <Route path="shipments" element={<Shipments />} />
          <Route path="orders" element={<Orders />} />
          
          {/* Catch-all for logged-in users */}
          <Route path="*" element={<Navigate to="dashboard" replace />} />
        </Route>
      </Routes>
    </BrowserRouter>
  );
}

/**
 * DashboardLayout
 * This provides the Navbar and Header for every sub-page
 */
function DashboardLayout({ onLogout }) {
  return (
    <div className="min-h-screen w-full bg-slate-50 flex flex-col font-sans overflow-x-hidden">
      <Navbar onLogout={onLogout} />

      <main className="flex-1 p-4 md:p-8 w-full">
        <header className="mb-6 md:mb-10 border-b border-slate-200 pb-6">
          <div className="flex flex-col md:flex-row justify-between items-start md:items-end gap-4">
            <div>
              <h1 className="text-3xl md:text-4xl font-extrabold text-slate-900 tracking-tight">
                Operational Overview
              </h1>
              <p className="text-slate-500 mt-2 text-base md:text-lg italic">
                A resilient, observable platform for end-to-end logistics.
              </p>
            </div>
            
            <div className="flex items-center gap-2 px-4 py-2 bg-green-50 text-green-700 rounded-full border border-green-200 text-sm font-bold shadow-sm w-fit">
              <span className="relative flex h-3 w-3">
                <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-green-400 opacity-75"></span>
                <span className="relative inline-flex rounded-full h-3 w-3 bg-green-500"></span>
              </span>
              Redis Event Backbone: Online
            </div>
          </div>
        </header>

        {/* This is where the Inventory/Dashboard/Orders content appears */}
        <Outlet />
      </main>
    </div>
  );
}

export default App;