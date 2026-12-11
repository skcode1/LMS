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

  const liquidGlassStyle = {
    background:
      "linear-gradient(135deg, rgba(247, 250, 247, 0.26) 0%, rgba(226, 233, 226, 0.10) 48%, rgba(247, 250, 247, 0.20) 100%)",
    backdropFilter: "blur(22px) saturate(180%)",
    WebkitBackdropFilter: "blur(22px) saturate(180%)",
    border: "1px solid rgba(247, 250, 247, 0.45)",
    boxShadow:
      "0 14px 38px rgba(6, 22, 32, 0.36), 0 0 24px rgba(226, 233, 226, 0.12), inset 0 1.5px 2px rgba(255, 255, 255, 0.78), inset 0 -1.5px 2px rgba(226, 233, 226, 0.35)",
  };

  const transparentGlassShell = {
    background:
      "linear-gradient(135deg, rgba(247, 250, 247, 0.14) 0%, rgba(226, 233, 226, 0.04) 50%, rgba(247, 250, 247, 0.11) 100%)",
    backdropFilter: "blur(20px) saturate(175%)",
    WebkitBackdropFilter: "blur(20px) saturate(175%)",
    border: "1px solid rgba(247, 250, 247, 0.36)",
    boxShadow:
      "0 12px 32px rgba(6, 22, 32, 0.34), 0 0 20px rgba(226, 233, 226, 0.10), inset 0 1.5px 1.5px rgba(255, 255, 255, 0.72), inset 0 -1px 1.5px rgba(226, 233, 226, 0.28)",
  };

  const iconGlowStyle = {
    filter: "drop-shadow(0 0 6px rgba(247, 250, 247, 0.65))",
  };

  return (
    <>
      <header
        className={`sticky top-0 z-40 w-full px-3 sm:px-6 pt-3 pointer-events-none ${
          user ? "lg:pl-24 lg:pr-6" : ""
        }`}
      >
        <nav
          style={transparentGlassShell}
          className="pointer-events-auto max-w-[1320px] mx-auto w-full rounded-full text-[#F7FAF7] px-4 sm:px-5 h-14 flex justify-between items-center gap-3 transition-all"
        >
          <div className="flex items-center gap-3">
            {user && (
              <button
                type="button"
                aria-label="Toggle navigation menu"
                style={liquidGlassStyle}
                className="lg:hidden p-2.5 rounded-full text-[#F7FAF7] hover:bg-[#F7FAF7]/28 transition-colors"
                onClick={() => setIsMobileMenuOpen(!isMobileMenuOpen)}
              >
                {isMobileMenuOpen ? <X size={17} /> : <Menu size={17} />}
              </button>
            )}

            <NavLink
              to={dashboardPath}
              className="inline-flex items-center gap-2.5 select-none"
            >
              <span
                className="inline-flex h-8 w-8 items-center justify-center rounded-full bg-[#F7FAF7] text-[#0C2A3A] text-xs font-bold tracking-tight shadow-[0_0_16px_rgba(247,250,247,0.65)]"
              >
                VL
              </span>
              <div className="leading-tight">
                <span className="text-sm font-bold text-[#F7FAF7] tracking-tight uppercase block drop-shadow-[0_0_8px_rgba(247,250,247,0.35)]">
                  VIREX LOGI
                </span>
                <span className="text-[10px] font-medium text-[#E2E9E2]/85 hidden sm:block">
                  Spatial Command
                </span>
              </div>
            </NavLink>
          </div>

          {user && (
            <div className="hidden md:flex flex-1 max-w-sm relative">
              <Search style={iconGlowStyle} className="absolute left-3.5 top-1/2 -translate-y-1/2 z-10 pointer-events-none text-[#F7FAF7]" size={14} />
              <input
                type="text"
                value={quickQuery}
                onFocus={() => setSearchFocused(true)}
                onBlur={() => setTimeout(() => setSearchFocused(false), 150)}
                onChange={(e) => setQuickQuery(e.target.value)}
                placeholder="Jump to workspace view..."
                aria-label="Global workspace search"
                className="w-full h-9 pl-9 pr-4 rounded-full bg-[#0C2A3A]/55 backdrop-blur-md border border-[#F7FAF7]/32 text-xs text-[#F7FAF7] placeholder:text-[#E2E9E2]/65 outline-none focus:border-[#F7FAF7]/75 focus:bg-[#0C2A3A]/75 focus:shadow-[0_0_16px_rgba(247,250,247,0.22)] transition-all"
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
                <div
                  className="flex items-center gap-2.5 pl-1.5 pr-4 py-1 rounded-full"
                  style={{
                    borderRadius: "9999px",
                    background: "rgba(247, 250, 247, 0.10)",
                    border: "1px solid rgba(247, 250, 247, 0.34)",
                    boxShadow: "inset 0 1px 1px rgba(255, 255, 255, 0.55)",
                  }}
                >
                  <div
                    className="w-7 h-7 bg-[#F7FAF7] text-[#0C2A3A] rounded-full flex items-center justify-center text-[11px] font-bold tracking-tight shrink-0 shadow-[0_0_12px_rgba(247,250,247,0.5)]"
                  >
                    {userInitials}
                  </div>
                  <div className="hidden sm:flex flex-col leading-tight">
                    <span className="text-xs font-semibold text-[#F7FAF7] max-w-[150px] truncate">
                      {user.email}
                    </span>
                    <span className="text-[10px] font-medium uppercase tracking-wider text-[#E2E9E2]/80">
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
                style={{
                  boxShadow:
                    "0 0 14px rgba(247, 250, 247, 0.16), inset 0 1px 1px rgba(255, 255, 255, 0.65)",
                }}
                className="inline-flex items-center gap-1.5 px-3.5 h-9 rounded-full bg-[#F7FAF7]/15 hover:bg-[#F7FAF7]/28 border border-[#F7FAF7]/45 text-[#F7FAF7] text-xs font-medium transition-all"
              >
                <LogOut style={iconGlowStyle} size={14} className="text-[#F7FAF7]" />
                <span className="hidden sm:inline">Logout</span>
              </button>
            )}
          </div>
        </nav>

        {user && isMobileMenuOpen && (
          <div
            className="pointer-events-auto lg:hidden mt-2 mx-auto max-w-[1320px] rounded-3xl p-2.5 flex flex-col gap-1 transition-all"
            style={transparentGlassShell}
          >
            {navLinks.map((link) => (
              <NavLink
                key={link.path}
                to={link.path}
                onClick={() => setIsMobileMenuOpen(false)}
                className={({ isActive }) => `
                  flex items-center gap-3 px-4 py-2.5 rounded-full text-sm font-medium transition-colors
                  ${isActive
                    ? 'bg-[#F7FAF7] text-[#0C2A3A] font-semibold shadow-[0_0_18px_rgba(247,250,247,0.75)]'
                    : 'text-[#F7FAF7]/90 hover:text-[#F7FAF7] hover:bg-[#F7FAF7]/20 hover:shadow-[0_0_14px_rgba(247,250,247,0.45)]'}
                `}
              >
                <span style={iconGlowStyle}>{link.icon}</span>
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
            style={transparentGlassShell}
            className="hidden lg:flex flex-col gap-2.5 fixed left-4 top-1/2 -translate-y-1/2 z-30 p-2 rounded-full transition-all"
          >
            {navLinks.map((link) => (
              <NavLink
                key={link.path}
                to={link.path}
                title={link.label}
                aria-label={link.label}
                className={({ isActive }) => `
                  w-10 h-10 rounded-full flex items-center justify-center transition-all
                  ${isActive
                    ? 'bg-[#F7FAF7] text-[#0C2A3A] shadow-[0_0_18px_rgba(247,250,247,0.75)]'
                    : 'text-[#F7FAF7]/90 hover:text-[#F7FAF7] hover:bg-[#F7FAF7]/20 hover:shadow-[0_0_14px_rgba(247,250,247,0.45)]'}
                `}
              >
                <span style={iconGlowStyle}>{link.icon}</span>
              </NavLink>
            ))}
          </aside>

          <nav
            aria-label="Mobile quick dock"
            style={transparentGlassShell}
            className="lg:hidden fixed bottom-3 left-3 right-3 z-40 px-2 py-1.5 rounded-full flex items-center justify-around transition-all"
          >
            {navLinks.map((link) => (
              <NavLink
                key={link.path}
                to={link.path}
                className={({ isActive }) => `
                  flex flex-col items-center justify-center px-3 py-1.5 rounded-full text-[10px] font-semibold transition-all
                  ${isActive
                    ? 'bg-[#F7FAF7] text-[#0C2A3A] shadow-[0_0_18px_rgba(247,250,247,0.75)]'
                    : 'text-[#F7FAF7]/90 hover:text-[#F7FAF7] hover:bg-[#F7FAF7]/20 hover:shadow-[0_0_14px_rgba(247,250,247,0.45)]'}
                `}
              >
                <span style={iconGlowStyle}>{link.icon}</span>
                <span className="mt-0.5">{link.label}</span>
              </NavLink>
            ))}
          </nav>
        </>
      )}
    </>
  );
}
