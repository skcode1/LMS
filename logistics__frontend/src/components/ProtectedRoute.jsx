import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { getPortalDashboardPath } from '../utils/portalRoutes';

export function ProtectedRoute({ children, requiredRole, allowedRoles, allowWhenPasswordExpired = false }) {
  const { user, loading } = useAuth();
  const location = useLocation();

  if (loading) {
    return null;
  }

  if (!user) {
    return <Navigate to="/" replace state={{ from: location }} />;
  }

  if (user.passwordExpired && !allowWhenPasswordExpired) {
    return (
      <Navigate
        to="/security"
        replace
        state={{ passwordExpired: true, from: location }}
      />
    );
  }

  if (user.mfaEnrollmentRequired && !allowWhenPasswordExpired) {
    return (
      <Navigate
        to="/security"
        replace
        state={{ mfaEnrollmentRequired: true, from: location }}
      />
    );
  }

  const permittedRoles = allowedRoles || (requiredRole ? [requiredRole] : null);
  if (permittedRoles && !permittedRoles.includes(user.role)) {
    return (
      <Navigate
        to={getPortalDashboardPath(user.role)}
        replace
        state={{ unauthorizedFrom: location.pathname }}
      />
    );
  }

  return children ? children : <Outlet />;
}
