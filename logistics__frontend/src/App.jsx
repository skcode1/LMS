import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { AuthProvider, useAuth } from './context/AuthContext';
import { ProtectedRoute } from './components/ProtectedRoute';
import Login from './components/login';
import PortalDashboard from './components/PortalDashboard';
import Navbar from './components/navbar';
import Inventory from './components/inventory';
import Shipments from './components/shipment';
import Orders from './components/orders';
import SecuritySettings from './components/SecuritySettings';
import LogisticsCanopyBackground from './components/LogisticsCanopyBackground';
import { PORTAL_ROLES, getPortalDashboardPath } from './utils/portalRoutes';

function PortalHomeRedirect() {
  const { user } = useAuth();
  if (!user) return <Login />;
  if (user.passwordExpired) return <Navigate to="/security" replace />;
  return <Navigate to={getPortalDashboardPath(user.role)} replace />;
}

function RequireAuth({ children }) {
  const { user, loading } = useAuth();
  if (loading) return null;
  if (!user) return <Login />;
  if (user.passwordExpired) return <Navigate to="/security" replace />;
  return children || <PortalHomeRedirect />;
}

function RequireGuest({ children }) {
  const { user, loading } = useAuth();
  if (loading) return null;
  if (user) {
    return <Navigate to={user.passwordExpired ? '/security' : getPortalDashboardPath(user.role)} replace />;
  }
  return children;
}

function AppShell() {
  const { user } = useAuth();

  return (
    <div className="relative min-h-screen bg-transparent text-harbour font-sans">
      <LogisticsCanopyBackground />
      <div className="relative z-10 min-h-screen flex flex-col">
        <Navbar />
        <main
          className={`w-full px-4 sm:px-8 pt-4 pb-20 lg:pb-10 ${
            user ? "lg:pl-24 lg:pr-10" : ""
          }`}
        >
          <div className="max-w-[1160px] mx-auto w-full">
            <Routes>
            <Route path="/" element={<RequireAuth />} />
            <Route path="login" element={<RequireGuest><Login /></RequireGuest>} />

            <Route element={<ProtectedRoute allowedRoles={[PORTAL_ROLES.CUSTOMER]} />}>
              <Route
                path="customer/dashboard"
                element={<PortalDashboard portalRole={PORTAL_ROLES.CUSTOMER} />}
              />
            </Route>

            <Route element={<ProtectedRoute allowedRoles={[PORTAL_ROLES.OPERATOR]} />}>
              <Route
                path="operator/dashboard"
                element={<PortalDashboard portalRole={PORTAL_ROLES.OPERATOR} />}
              />
            </Route>

            <Route element={<ProtectedRoute allowedRoles={[PORTAL_ROLES.ADMIN]} />}>
              <Route
                path="admin/dashboard"
                element={<PortalDashboard portalRole={PORTAL_ROLES.ADMIN} />}
              />
            </Route>

            <Route element={<ProtectedRoute allowWhenPasswordExpired />}>
              <Route path="security" element={<SecuritySettings />} />
            </Route>

            <Route element={<ProtectedRoute />}>
              <Route path="dashboard" element={<PortalHomeRedirect />} />
              <Route path="inventory" element={<Inventory />} />
              <Route path="shipments" element={<Shipments />} />
              <Route path="orders" element={<Orders />} />
              <Route path="*" element={<PortalHomeRedirect />} />
            </Route>
          </Routes>
          </div>
        </main>
      </div>
    </div>
  );
}

export default function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <AppShell />
      </BrowserRouter>
    </AuthProvider>
  );
}
