import { BrowserRouter, Routes, Route, Navigate, useLocation } from 'react-router-dom';
import { AuthProvider, useAuth } from './context/AuthContext';
import { ProtectedRoute } from './components/ProtectedRoute';
import Login from './components/login';
import PortalDashboard from './components/PortalDashboard';
import Navbar from './components/navbar';
import Inventory from './components/inventory';
import Shipments from './components/shipment';
import Orders from './components/orders';
import OAuthCallback from './components/OAuthCallback';
import SecuritySettings from './components/SecuritySettings';
import LandingHome from './components/LandingHome';
import FreightIntroOverlay from './components/FreightIntroOverlay';
import PublicTrack from './components/PublicTrack';
import ErrorBoundary from './components/ErrorBoundary';
import MasterDataManager from './components/MasterDataManager';
import CustomerPortal from './pages/CustomerPortal';
import { PORTAL_ROLES, getPortalDashboardPath } from './utils/portalRoutes';

function PortalHomeRedirect() {
  const { user } = useAuth();
  if (!user) return <Login />;
  return <Navigate to="/" replace />;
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
  const { pathname } = useLocation();
  const isFullBleedPage =
    pathname === '/' || pathname === '/track' || pathname.startsWith('/track/');

  return (
    <div className="relative min-h-screen bg-[#E2E9E2] text-[#0C2A3A] font-sans overflow-x-hidden">
      <Navbar />
      <main className={isFullBleedPage ? 'w-full' : 'w-full pt-4 pb-16'}>
        <div
          className={
            isFullBleedPage
              ? 'w-full'
              : 'max-w-[1280px] mx-auto px-[clamp(1rem,4vw,3rem)] w-full'
          }
        >
          <Routes>
          <Route
            path="/"
            element={
              <>
                <FreightIntroOverlay />
                <LandingHome />
              </>
            }
          />
          <Route path="login" element={<RequireGuest><Login /></RequireGuest>} />
          <Route path="oauth/callback" element={<OAuthCallback />} />
          <Route path="track" element={<PublicTrack />} />
          <Route path="track/:trackingToken" element={<PublicTrack />} />

            <Route element={<ProtectedRoute allowedRoles={[PORTAL_ROLES.CUSTOMER]} />}>
              <Route
                path="customer/dashboard"
                element={<CustomerPortal />}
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
              <Route path="master-data" element={<MasterDataManager />} />
            </Route>

            <Route element={<ProtectedRoute allowWhenPasswordExpired />}>
              <Route path="security" element={<SecuritySettings />} />
            </Route>

            <Route element={<ProtectedRoute allowedRoles={[PORTAL_ROLES.ADMIN, PORTAL_ROLES.OPERATOR]} />}>
              <Route path="inventory" element={<Inventory />} />
            </Route>

            <Route element={<ProtectedRoute />}>
              <Route path="dashboard" element={<PortalDashboard />} />
              <Route path="shipments" element={<Shipments />} />
              <Route path="orders" element={<Orders />} />
              <Route path="*" element={<PortalHomeRedirect />} />
            </Route>
          </Routes>
        </div>
      </main>
    </div>
  );
}

export default function App() {
  return (
    <ErrorBoundary>
      <AuthProvider>
        <BrowserRouter>
          <AppShell />
        </BrowserRouter>
      </AuthProvider>
    </ErrorBoundary>
  );
}
