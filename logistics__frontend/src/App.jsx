import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import 'leaflet-routing-machine/dist/leaflet-routing-machine.css';
import { AuthProvider, useAuth } from './context/AuthContext';
import { ProtectedRoute } from './components/ProtectedRoute';
import Login from './components/login';
import Dashboard from './components/dashboard';
import Navbar from './components/navbar';
import Inventory from './components/inventory';
import Shipments from './components/shipment';
import Orders from './components/orders';

function requireAuth(children) {
  const { user, loading } = useAuth();
  if (loading) return null;
  if (!user) return <Login />;
  return children;
}

function requireGuest(children) {
  const { user, loading } = useAuth();
  if (loading) return null;
  if (user) return <Navigate to="/" replace />;
  return children;
}

export default function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Navbar />
        <Routes>
          <Route path="/" element={requireAuth(<Dashboard />)} />
          <Route path="login" element={requireGuest(<Login />} />
          <Route element={<ProtectedRoute />}>
            <Route path="dashboard" element={<Dashboard />} />
            <Route path="inventory" element={<Inventory />} />
            <Route path="shipments" element={<Shipments />} />
            <Route path="orders" element={<Orders />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}
