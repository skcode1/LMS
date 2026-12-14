import React, { useEffect, useMemo, useState } from 'react';
import { NavLink, useLocation, useNavigate } from 'react-router-dom';
import { Menu, X } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { getPortalDashboardPath } from '../utils/portalRoutes';

const PORTAL_LABELS = {
  ADMIN: 'ADMIN PORTAL',
  OPERATOR: 'OPERATOR PORTAL',
  CUSTOMER: 'CUSTOMER PORTAL',
};

export default function Navbar() {
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);
  const { user, logout } = useAuth();
  const { pathname } = useLocation();
  const navigate = useNavigate();

  useEffect(() => {
    setIsMobileMenuOpen(false);
  }, [pathname]);

  const role = user?.role ? String(user.role).toUpperCase() : null;
  const dashboardPath = user ? getPortalDashboardPath(role) : '/dashboard';
  const portalLabel = PORTAL_LABELS[role] || 'CUSTOMER PORTAL';

  const navLinks = useMemo(() => {
    if (!user) return [];
    if (role === 'ADMIN') {
      return [
        { label: 'Home', path: '/' },
        { label: 'Dashboard', path: dashboardPath },
        { label: 'Inventory', path: '/inventory' },
        { label: 'Hubs & Fleet', path: '/master-data' },
        { label: 'Orders', path: '/orders' },
        { label: 'Shipments', path: '/shipments' },
        { label: 'Security', path: '/security' },
      ];
    }
    if (role === 'OPERATOR') {
      return [
        { label: 'Home', path: '/' },
        { label: 'Dashboard', path: dashboardPath },
        { label: 'Inventory', path: '/inventory' },
        { label: 'Orders', path: '/orders' },
        { label: 'Shipments', path: '/shipments' },
        { label: 'Security', path: '/security' },
      ];
    }
    return [
      { label: 'Home', path: '/' },
      { label: 'Customer Portal', path: dashboardPath },
      { label: 'My Orders', path: '/orders' },
      { label: 'Track Shipment', path: '/track' },
      { label: 'Security', path: '/security' },
    ];
  }, [user, role, dashboardPath]);

  const userInitials = useMemo(() => {
    if (!user?.email) return 'VL';
    const local = user.email.split('@')[0] || user.email;
    return local.slice(0, 2).toUpperCase();
  }, [user?.email]);

  const isDashboardRoute =
    pathname === '/dashboard' || pathname.endsWith('/dashboard');

  const getDesktopLinkClass = (link, isActive) => {
    const active =
      link.label === 'Dashboard' || link.label === 'Customer Portal'
        ? isActive || isDashboardRoute
        : isActive;
    return active
      ? 'rounded-lg border border-[#0C2A3A]/25 bg-[#EDF2ED] px-3 py-1.5 text-xs font-semibold text-[#0C2A3A] whitespace-nowrap'
      : 'rounded-lg border border-transparent px-3 py-1.5 text-xs font-medium text-[#0C2A3A]/75 hover:text-[#0C2A3A] hover:bg-[#EDF2ED]/70 transition-colors whitespace-nowrap';
  };

  const getMobileLinkClass = (link, isActive) => {
    const active =
      link.label === 'Dashboard' || link.label === 'Customer Portal'
        ? isActive || isDashboardRoute
        : isActive;
    return active
      ? 'block w-full rounded-lg border border-[#0C2A3A]/25 bg-[#EDF2ED] px-3.5 py-2.5 text-sm font-semibold text-[#0C2A3A]'
      : 'block w-full rounded-lg border border-transparent px-3.5 py-2.5 text-sm font-medium text-[#0C2A3A]/80 hover:text-[#0C2A3A] hover:bg-[#EDF2ED] transition-colors';
  };

  return (
    <header className="sticky top-0 z-40 w-full border-b border-[#C8D4C8] bg-[#F7FAF7]/95 backdrop-blur-sm">
      <nav className="max-w-[1280px] mx-auto px-[clamp(1rem,4vw,3rem)] h-16 flex items-center justify-between gap-4">
        <NavLink to="/" className="flex items-center gap-2.5 select-none shrink-0">
          <span className="inline-flex h-9 w-9 items-center justify-center rounded-lg bg-[#0C2A3A] text-[#F7FAF7] text-xs font-bold tracking-tight shadow-xs">
            VL
          </span>
          <span className="text-base font-bold text-[#0C2A3A] tracking-tight uppercase whitespace-nowrap">
            VIREX LOGI
          </span>
        </NavLink>

        {user && (
          <div className="hidden min-[960px]:flex items-center gap-1 lg:gap-1.5">
            {navLinks.map((link) => (
              <NavLink
                key={link.path}
                to={link.path}
                end={link.path === '/'}
                className={({ isActive }) => getDesktopLinkClass(link, isActive)}
              >
                {link.label}
              </NavLink>
            ))}
          </div>
        )}

        <div className="hidden min-[960px]:flex items-center gap-2.5 shrink-0">
          {!user ? (
            <>
              <button
                type="button"
                onClick={() => navigate('/track')}
                className="h-10 px-4 rounded-xl border border-[#C8D4C8] bg-[#F7FAF7] text-[#0C2A3A] text-xs font-semibold hover:bg-[#EDF2ED] transition-colors whitespace-nowrap"
              >
                Track Shipment
              </button>
              <button
                type="button"
                onClick={() => navigate('/login')}
                className="h-10 px-4 rounded-xl border border-[#C8D4C8] bg-[#EDF2ED] text-[#0C2A3A] text-xs font-semibold hover:bg-[#E2E9E2] transition-colors whitespace-nowrap"
              >
                Dispatch Order
              </button>
              <button
                type="button"
                onClick={() => navigate('/login')}
                className="h-10 px-4 rounded-xl bg-[#0C2A3A] text-[#F7FAF7] text-xs font-semibold tracking-wide hover:bg-[#0C2A3A]/90 transition-colors shrink-0 whitespace-nowrap"
              >
                Portal Login
              </button>
            </>
          ) : (
            <>
              <div className="flex items-center gap-2.5 rounded-xl border border-[#C8D4C8] bg-[#F7FAF7] px-3 py-1.5">
                <div className="h-7 w-7 rounded-lg bg-[#0C2A3A] text-[#F7FAF7] text-xs font-semibold flex items-center justify-center shrink-0">
                  {userInitials}
                </div>
                <div className="min-w-0 leading-tight">
                  <span className="block text-xs font-semibold text-[#0C2A3A] truncate max-w-[150px] xl:max-w-[220px]">
                    {user.email}
                  </span>
                  <span className="block text-[10px] font-medium tracking-[0.08em] uppercase text-[#0C2A3A]/65">
                    {portalLabel}
                  </span>
                </div>
              </div>
              <button
                type="button"
                onClick={logout}
                className="h-10 px-4 rounded-xl bg-[#0C2A3A] text-[#F7FAF7] text-xs font-semibold tracking-wide hover:bg-[#0C2A3A]/90 transition-colors shrink-0 whitespace-nowrap"
              >
                Logout
              </button>
            </>
          )}
        </div>

        <button
          type="button"
          aria-label={isMobileMenuOpen ? 'Close navigation menu' : 'Open navigation menu'}
          aria-expanded={isMobileMenuOpen}
          onClick={() => setIsMobileMenuOpen((prev) => !prev)}
          className="flex items-center justify-center min-[960px]:hidden h-10 w-10 rounded-xl border border-[#C8D4C8] bg-[#F7FAF7] text-[#0C2A3A] hover:bg-[#EDF2ED] transition-colors shrink-0"
        >
          {isMobileMenuOpen ? <X size={18} /> : <Menu size={18} />}
        </button>
      </nav>

      {isMobileMenuOpen && (
        <div
          data-testid="mobile-nav-drawer"
          className="min-[960px]:hidden border-t border-[#C8D4C8] bg-[#F7FAF7] px-[clamp(1rem,4vw,3rem)] py-4 space-y-3"
        >
          {user ? (
            <>
              <div className="space-y-1">
                {navLinks.map((link) => (
                  <NavLink
                    key={link.path}
                    to={link.path}
                    end={link.path === '/'}
                    onClick={() => setIsMobileMenuOpen(false)}
                    className={({ isActive }) => getMobileLinkClass(link, isActive)}
                  >
                    {link.label}
                  </NavLink>
                ))}
              </div>

              <div className="flex items-center gap-2.5 rounded-xl border border-[#C8D4C8] bg-[#EDF2ED] px-3 py-2">
                <div className="h-8 w-8 rounded-lg bg-[#0C2A3A] text-[#F7FAF7] text-xs font-semibold flex items-center justify-center shrink-0">
                  {userInitials}
                </div>
                <div className="min-w-0 leading-tight">
                  <span className="block text-xs font-semibold text-[#0C2A3A] truncate">
                    {user.email}
                  </span>
                  <span className="block text-[10px] font-medium tracking-[0.08em] uppercase text-[#0C2A3A]/65">
                    {portalLabel}
                  </span>
                </div>
              </div>

              <button
                type="button"
                onClick={() => {
                  setIsMobileMenuOpen(false);
                  logout();
                }}
                className="w-full h-10 px-4 rounded-xl bg-[#0C2A3A] text-[#F7FAF7] text-xs font-semibold tracking-wide hover:bg-[#0C2A3A]/90 transition-colors"
              >
                Logout
              </button>
            </>
          ) : (
            <div className="flex flex-col gap-2">
              <button
                type="button"
                onClick={() => {
                  setIsMobileMenuOpen(false);
                  navigate('/track');
                }}
                className="w-full h-10 px-4 rounded-xl border border-[#C8D4C8] bg-[#EDF2ED] text-[#0C2A3A] text-xs font-semibold"
              >
                Track Shipment
              </button>
              <button
                type="button"
                onClick={() => {
                  setIsMobileMenuOpen(false);
                  navigate('/login');
                }}
                className="w-full h-10 px-4 rounded-xl border border-[#C8D4C8] bg-[#F7FAF7] text-[#0C2A3A] text-xs font-semibold"
              >
                Dispatch Order
              </button>
              <button
                type="button"
                onClick={() => {
                  setIsMobileMenuOpen(false);
                  navigate('/login');
                }}
                className="w-full h-10 px-4 rounded-xl bg-[#0C2A3A] text-[#F7FAF7] text-xs font-semibold"
              >
                Portal Login
              </button>
            </div>
          )}
        </div>
      )}
    </header>
  );
}
