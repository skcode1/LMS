import React, { useState, useMemo } from 'react';
import { NavLink, useNavigate } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import { getPortalDashboardPath } from "../utils/portalRoutes";
import {
  LogOut,
  Package,
  MapPin,
  ClipboardEdit,
  LayoutDashboard,
  Shield,
  Search,
  Menu,
  X,
  ArrowUpRight
} from "lucide-react";

export default function Navbar() {
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);
  const [quickQuery, setQuickQuery] = useState('');
  const [searchFocused, setSearchFocused] = useState(false);
  const { user, logout } = useAuth();
  const navigate = useNavigate();

  const dashboardPath = user ? getPortalDashboardPath(user.role) : "/dashboard";

  const navLinks = useMemo(() => [
    { icon: <LayoutDashboard size={17} />, label: "Dashboard", path: dashboardPath },
    { icon: <Package size={17} />, label: "Inventory", path: "/inventory" },
    { icon: <ClipboardEdit size={17} />, label: "Orders", path: "/orders" },
    { icon: <MapPin size={17} />, label: "Shipments", path: "/shipments" },
    { icon: <Shield size={17} />, label: "Security", path: "/security" },
  ], [dashboardPath]);

  const quickResults = useMemo(() => {
    const q = quickQuery.trim().toLowerCase();
    if (!q) return navLinks;
    return navLinks.filter((item) => item.label.toLowerCase().includes(q));
  }, [quickQuery, navLinks]);

  const userInitials = useMemo(() => {
    if (!user?.email) return 'VL';
    const local = user.email.split('@')[0] || user.email;
    return local.slice(0, 2).toUpperCase();
  }, [user?.email]);

  return (
    <>
      <header className="sticky top-0 z-40 w-full px-3 sm:px-6 pt-3 pointer-events-none">
        <nav className="pointer-events-auto max-w-[1440px] mx-auto harbour-glass text-[#E2E9E2] border border-[#1E526C]/80 shadow-[0_12px_32px_rgba(12,42,58,0.18)] px-4 sm:px-5 h-14 flex justify-between items-center gap-3">
          <div className="flex items-center gap-3">
            {user && (
              <button
                type="button"
                aria-label="Toggle navigation menu"
                className="lg:hidden p-2 rounded-full text-[#B8C7C0] hover:text-white hover:bg-[#143D52] transition-colors"
                onClick={() => setIsMobileMenuOpen(!isMobileMenuOpen)}
              >
                {isMobileMenuOpen ? <X size={17} /> : <Menu size={17} />}
              </button>
            )}

            <NavLink to={dashboardPath} className="flex items-center gap-2.5 select-none">
              <span className="inline-flex h-8 w-8 items-center justify-center rounded-full bg-[#E2E9E2] text-[#0C2A3A] text-xs font-bold tracking-tight shadow-xs">
                VL
              </span>
              <div className="leading-tight">
                <span className="text-sm font-bold text-[#F7FAF7] tracking-tight uppercase block">
                  VIREX LOGI
                </span>
                <span className="text-[10px] font-medium text-[#8FB0BE] hidden sm:block">
                  Spatial Command
                </span>
              </div>
            </NavLink>
          </div>

          {user && (
            <div className="hidden md:flex flex-1 max-w-sm relative">
              <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 text-[#8FB0BE]" size={14} />
              <input
                type="text"
                value={quickQuery}
                onFocus={() => setSearchFocused(true)}
                onBlur={() => setTimeout(() => setSearchFocused(false), 150)}
                onChange={(e) => setQuickQuery(e.target.value)}
                placeholder="Jump to workspace view..."
                aria-label="Global workspace search"
                className="w-full h-9 pl-9 pr-4 rounded-full bg-[#143D52]/85 border border-[#1E526C] text-xs text-[#F7FAF7] placeholder:text-[#8FB0BE] outline-none focus:border-[#E2E9E2]/60 focus:bg-[#16445C] transition-all"
              />
              {searchFocused && (
                <div className="absolute top-11 left-0 right-0 rounded-2xl bg-[#F7FAF7]/95 backdrop-blur-xl border border-[#C8D4C8] shadow-[0_14px_32px_rgba(12,42,58,0.16)] p-1.5 z-50">
                  {quickResults.length > 0 ? (
                    quickResults.map((item) => (
                      <button
                        key={item.path}
                        type="button"
                        onMouseDown={() => {
                          navigate(item.path);
                          setQuickQuery('');
                          setSearchFocused(false);
                        }}
                        className="w-full flex items-center justify-between px-3 py-2 rounded-xl text-xs font-medium text-[#0C2A3A] hover:bg-[#EDF2ED] transition-colors"
                      >
                        <span className="flex items-center gap-2">
                          <span className="text-[#43606E]">{item.icon}</span>
                          {item.label}
                        </span>
                        <ArrowUpRight size={13} className="text-[#43606E]" />
                      </button>
                    ))
                  ) : (
                    <p className="px-3 py-2 text-xs text-[#43606E]">No matching workspace</p>
                  )}
                </div>
              )}
            </div>
          )}

          <div className="flex items-center gap-2.5">
            {user && (
              <>
                <NavLink
                  to="/security"
                  title="Security & MFA"
                  className={({ isActive }) =>
                    `hidden sm:inline-flex h-9 w-9 rounded-full items-center justify-center border transition-colors ${
                      isActive
                        ? 'bg-[#E2E9E2] text-[#0C2A3A] border-[#E2E9E2]'
                        : 'bg-[#143D52] text-[#E2E9E2] border-[#1E526C] hover:bg-[#16445C]'
                    }`
                  }
                >
                  <Shield size={15} />
                </NavLink>

                <div className="flex items-center gap-2.5 pl-1.5 pr-3 py-1 bg-[#143D52] rounded-full border border-[#1E526C]">
                  <div className="w-7 h-7 bg-[#E2E9E2] text-[#0C2A3A] rounded-full flex items-center justify-center text-[11px] font-bold tracking-tight shrink-0">
                    {userInitials}
                  </div>
                  <div className="hidden sm:flex flex-col leading-tight">
                    <span className="text-xs font-semibold text-[#F7FAF7] max-w-[150px] truncate">{user.email}</span>
                    <span className="text-[10px] font-medium uppercase tracking-wider text-[#B8C7C0]">
                      {user.role} Portal
                    </span>
                  </div>
                </div>
              </>
            )}

            {user && (
              <button
                type="button"
                onClick={logout}
                className="inline-flex items-center gap-1.5 px-3.5 h-9 rounded-full border border-[#1E526C] bg-[#143D52] text-[#E2E9E2] hover:text-white hover:bg-[#16445C] hover:border-[#E2E9E2]/40 text-xs font-medium transition-colors"
              >
                <LogOut size={14} className="text-[#B8C7C0]" />
                <span className="hidden sm:inline">Logout</span>
              </button>
            )}
          </div>
        </nav>

        {user && isMobileMenuOpen && (
          <div className="pointer-events-auto lg:hidden mt-2 mx-auto max-w-[1440px] harbour-glass border border-[#1E526C] p-2.5 flex flex-col gap-1 shadow-xl">
            {navLinks.map((link) => (
              <NavLink
                key={link.path}
                to={link.path}
                onClick={() => setIsMobileMenuOpen(false)}
                className={({ isActive }) => `
                  flex items-center gap-3 px-4 py-2.5 rounded-full text-sm font-medium transition-colors
                  ${isActive ? 'bg-[#E2E9E2] text-[#0C2A3A] font-semibold' : 'text-[#E2E9E2] hover:bg-[#143D52]'}
                `}
              >
                <span>{link.icon}</span>
                <span>{link.label}</span>
              </NavLink>
            ))}
          </div>
        )}
      </header>

      {user && (
        <>
          <aside
            aria-label="Workspace quick dock"
            className="hidden lg:flex flex-col gap-2 fixed left-4 top-24 z-30 p-2 rounded-2xl bg-[#F7FAF7]/85 backdrop-blur-xl border border-[#C8D4C8] shadow-[0_10px_30px_rgba(12,42,58,0.08)]"
          >
            {navLinks.map((link) => (
              <NavLink
                key={link.path}
                to={link.path}
                title={link.label}
                aria-label={link.label}
                className={({ isActive }) => `
                  w-10 h-10 rounded-xl flex items-center justify-center transition-all
                  ${isActive
                    ? 'bg-[#0C2A3A] text-[#E2E9E2] shadow-sm'
                    : 'text-[#43606E] hover:text-[#16445C] hover:bg-[#EDF2ED]'}
                `}
              >
                {link.icon}
              </NavLink>
            ))}
          </aside>

          <nav
            aria-label="Mobile quick dock"
            className="lg:hidden fixed bottom-3 left-3 right-3 z-40 px-2 py-1.5 rounded-full bg-[#F7FAF7]/90 backdrop-blur-xl border border-[#C8D4C8] shadow-[0_10px_30px_rgba(12,42,58,0.14)] flex items-center justify-around"
          >
            {navLinks.map((link) => (
              <NavLink
                key={link.path}
                to={link.path}
                className={({ isActive }) => `
                  flex flex-col items-center justify-center px-3 py-1.5 rounded-full text-[10px] font-semibold transition-all
                  ${isActive ? 'bg-[#0C2A3A] text-[#E2E9E2]' : 'text-[#43606E] hover:text-[#16445C]'}
                `}
              >
                {link.icon}
                <span className="mt-0.5">{link.label}</span>
              </NavLink>
            ))}
          </nav>
        </>
      )}
    </>
  );
}
