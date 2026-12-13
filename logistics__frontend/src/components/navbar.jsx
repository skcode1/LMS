import React, { useState, useMemo } from 'react';
import { NavLink, useLocation } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import { getPortalDashboardPath } from "../utils/portalRoutes";
import {
  LogOut,
  LayoutDashboard,
  Menu,
} from "lucide-react";

export default function Navbar() {
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);
  const { user, logout } = useAuth();

  const dashboardPath = user ? getPortalDashboardPath(user.role) : "/dashboard";

  const isAdmin = user?.role === "ADMIN";
  const isPrivileged = isAdmin || user?.role === "OPERATOR";

  const navLinks = useMemo(
    () => [
      { label: "Home", path: "/" },
      { icon: <LayoutDashboard size={16} />, label: "Dashboard", path: dashboardPath },
      ...(isPrivileged ? [{ label: "Inventory", path: "/inventory" }] : []),
      ...(isAdmin ? [{ label: "Hubs & Fleet", path: "/master-data" }] : []),
      { label: "Orders", path: "/orders" },
      { label: "Shipments", path: "/shipments" },
      { label: "Security", path: "/security" },
    ],
    [dashboardPath, isAdmin, isPrivileged]
  );

  const userInitials = useMemo(() => {
    if (!user?.email) return 'VL';
    const local = user.email.split('@')[0] || user.email;
    return local.slice(0, 2).toUpperCase();
  }, [user?.email]);

  const { pathname } = useLocation();
  const isDashboardRoute =
    pathname === "/dashboard" || pathname.endsWith("/dashboard");

  return (
    <>
      <header className="sticky top-0 z-40 w-full border-b border-[#C8D4C8] bg-[#F7FAF7]/95 backdrop-blur-md">
        <nav className="max-w-[1200px] mx-auto px-[clamp(1rem,4vw,3rem)] h-16 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <NavLink to="/" className="flex items-center gap-2 select-none">
              <span className="inline-flex h-9 w-9 items-center justify-center rounded-lg bg-[#0C2A3A] text-[#E2E9E2] text-xs font-bold tracking-tight shadow-sm">
                VL
              </span>
              <span className="text-base font-bold text-[#0C2A3A] tracking-tight uppercase block">
                VIREX LOGI
              </span>
            </NavLink>
          </div>

          {user && (
            <div className="hidden min-[960px]:flex items-center gap-2.5">
              {navLinks.map((link) => (
                <NavLink
                  key={link.path}
                  to={link.path}
                  end={link.path === "/"}
                  className={({ isActive }) => {
                    const active = link.label === "Dashboard" ? isActive || isDashboardRoute : isActive;
                    return active
                      ? "px-2.5 py-1.5 rounded-lg text-xs font-medium transition-colors text-[#0C2A3A] font-semibold border-b-2 border-[#0C2A3A]"
                      : "px-2.5 py-1.5 rounded-lg text-xs font-medium transition-colors text-[#43606E] hover:text-[#0C2A3A] hover:bg-[#EDF2ED]";
                  }}
                >
                  {link.label}
                </NavLink>
              ))}
            </div>
          )}

          <div className="flex items-center gap-2">
            {!user ? (
              <>
                <button type="button" onClick={() => window.location.href = "/track"} className="px-4 h-9 rounded-lg bg-[#F7FAF7] border border-[#C8D4C8] text-[#0C2A3A] text-xs font-medium hover:bg-[#E2E9E2] transition-colors">
                  Track Shipment
                </button>
                <button type="button" onClick={() => window.location.href = "/login"} className="px-4 h-9 rounded-lg bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold transition-colors shadow-xs">
                  Dispatch Order
                </button>
                <button type="button" onClick={() => window.location.href = "/login"} className="px-4 h-9 rounded-lg bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A] text-xs font-medium hover:bg-[#E2E9E2] transition-colors">
                  Portal Login
                </button>
              </>
            ) : (
              <>
                <div className="flex items-center gap-2 px-3 py-1.5 rounded-lg bg-[#EDF2ED] border border-[#C8D4C8] text-xs text-[#0C2A3A]">
                  <div className="w-7 h-7 bg-[#0C2A3A] text-[#E2E9E2] rounded-md flex items-center justify-center text-[11px] font-bold tracking-tight shrink-0">
                    {userInitials}
                  </div>
                  <div className="hidden sm:flex flex-col leading-tight">
                    <span className="font-semibold text-[#0C2A3A]">{user.email}</span>
                    <span className="text-[10px] font-medium uppercase tracking-wider text-[#43606E]">
                      {user.role} Portal
                    </span>
                  </div>
                </div>
                <button type="button" onClick={logout} className="px-4 h-9 rounded-lg bg-[#0C2A3A] text-[#F7FAF7] text-xs font-semibold hover:bg-[#16445C] transition-colors shadow-xs">
                  Logout
                </button>
              </>
            )}
          </div>

          <button
            type="button"
            className="hidden min-[960px]:block p-2.5 rounded-lg text-[#0C2A3A] hover:bg-[#EDF2ED] transition-colors"
            onClick={() => setIsMobileMenuOpen(!isMobileMenuOpen)}
          >
            {isMobileMenuOpen ? <LogOut size={18} /> : <Menu size={18} />}
          </button>
        </nav>
      </header>

      {user && isMobileMenuOpen ? (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#E2E9E2]/95 backdrop-blur-md" onClick={() => setIsMobileMenuOpen(false)}>
          <nav className="max-w-[1280px] mx-auto px-4 sm:px-6 py-8 rounded-2xl bg-[#F7FAF7] border border-[#C8D4C8] shadow-[0_24px_60px_rgba(6,22,32,0.3)] flex flex-col items-center gap-2">
            <button type="button" onClick={() => setIsMobileMenuOpen(false)} className="absolute top-4 right-4 p-2 rounded-lg text-[#0C2A3A] hover:bg-[#EDF2ED] transition-colors">
              <Menu size={18} />
            </button>
            {navLinks.map((link) => (
              <NavLink
                key={link.path}
                to={link.path}
                onClick={() => setIsMobileMenuOpen(false)}
                end={link.path === "/"}
                className={({ isActive }) => {
                  const active = link.label === "Dashboard" ? isActive || isDashboardRoute : isActive;
                  return active
                    ? "w-full px-4 py-2 rounded-lg text-sm font-medium transition-colors text-[#0C2A3A] font-semibold bg-[#EDF2ED]"
                    : "w-full px-4 py-2 rounded-lg text-sm font-medium transition-colors text-[#43606E] hover:text-[#0C2A3A] hover:bg-[#E2E9E2]";
                }}
              >
                {link.label}
              </NavLink>
            ))}
            <div className="mt-4 flex items-center gap-2 px-4 py-1.5 rounded-lg bg-[#EDF2ED] border border-[#C8D4C8] text-xs text-[#0C2A3A]">
              <div className="w-7 h-7 bg-[#0C2A3A] text-[#E2E9E2] rounded-md flex items-center justify-center text-[11px] font-bold tracking-tight shrink-0">
                {userInitials}
              </div>
              <div className="hidden sm:flex flex-col leading-tight">
                <span className="font-semibold text-[#0C2A3A]">{user.email}</span>
                <span className="text-[10px] font-medium uppercase tracking-wider text-[#43606E]">{user.role} Portal</span>
              </div>
            </div>
            <button type="button" onClick={logout} className="w-full px-4 h-9 rounded-lg bg-[#0C2A3A] text-[#F7FAF7] text-xs font-semibold hover:bg-[#16445C] transition-colors shadow-xs mt-3">
              Logout
            </button>
          </nav>
        </div>
      ) : null}
    </>
  );
}
