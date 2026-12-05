import React, { useState } from 'react';
import { NavLink } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import { getPortalDashboardPath } from "../utils/portalRoutes";
import {
  LogOut,
  Package,
  MapPin,
  ClipboardEdit,
  LayoutDashboard,
  Shield,
  User,
  Menu,
  X
} from "lucide-react";

export default function Navbar() {
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);
  const { user, logout } = useAuth();

  const dashboardPath = user ? getPortalDashboardPath(user.role) : "/dashboard";

  const navLinks = [
    { icon: <LayoutDashboard size={15} />, label: "Dashboard", path: dashboardPath },
    { icon: <Package size={15} />, label: "Inventory", path: "/inventory" },
    { icon: <MapPin size={15} />, label: "Shipments", path: "/shipments" },
    { icon: <ClipboardEdit size={15} />, label: "Orders", path: "/orders" },
    { icon: <Shield size={15} />, label: "Security", path: "/security" },
  ];

  return (
    <nav className="bg-slate-900 text-slate-300 border-b border-slate-800 sticky top-0 z-40 w-full h-14">
      <div className="max-w-7xl mx-auto h-full px-4 sm:px-6 flex justify-between items-center">
        <div className="flex items-center gap-6">
          <button
            type="button"
            aria-label="Toggle navigation menu"
            className="lg:hidden p-1.5 rounded-md text-slate-400 hover:text-white hover:bg-slate-800 transition-colors"
            onClick={() => setIsMobileMenuOpen(!isMobileMenuOpen)}
          >
            {isMobileMenuOpen ? <X size={18} /> : <Menu size={18} />}
          </button>

          <div className="flex items-center gap-2.5 select-none">
            <span className="inline-flex h-7 w-7 items-center justify-center rounded-md bg-blue-600 text-white text-xs font-bold tracking-tight">
              VL
            </span>
            <span className="text-sm font-bold text-white tracking-tight uppercase">
              VIREX LOGI
            </span>
          </div>

          <div className="hidden lg:flex items-center gap-1 border-l border-slate-800 pl-6 h-14">
            {navLinks.map((link, idx) => (
              <NavLink
                key={idx}
                to={link.path}
                className={({ isActive }) => `
                  h-full flex items-center gap-2 px-3 text-xs font-medium transition-colors border-b-2
                  ${isActive
                    ? 'border-blue-500 text-white bg-slate-800/40'
                    : 'border-transparent text-slate-400 hover:text-slate-100 hover:bg-slate-800/30'}
                `}
              >
                {({ isActive }) => (
                  <>
                    <span className={isActive ? 'text-blue-400' : 'text-slate-500'}>
                      {link.icon}
                    </span>
                    <span>{link.label}</span>
                  </>
                )}
              </NavLink>
            ))}
          </div>
        </div>

        <div className="flex items-center gap-3">
          {user && (
            <div className="flex items-center gap-2.5 px-2.5 py-1 bg-slate-800/80 rounded-lg border border-slate-700/80">
              <div className="w-6 h-6 bg-slate-700 rounded-md flex items-center justify-center text-slate-200">
                <User size={13} />
              </div>
              <div className="hidden sm:flex items-center gap-2">
                <span className="text-xs font-medium text-slate-200 leading-none">{user.email}</span>
                <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide bg-blue-500/15 text-blue-300 border border-blue-500/30">
                  {user.role} Portal
                </span>
              </div>
            </div>
          )}

          <button
            type="button"
            onClick={logout}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-slate-700 bg-slate-800/60 text-slate-200 hover:text-white hover:bg-slate-800 hover:border-slate-600 text-xs font-medium transition-colors"
          >
            <LogOut size={14} className="text-slate-400" />
            <span className="hidden sm:inline">Logout</span>
          </button>
        </div>
      </div>

      {isMobileMenuOpen && (
        <div className="lg:hidden absolute top-14 left-0 w-full bg-slate-900 border-b border-slate-800 py-2 px-4 flex flex-col gap-1 shadow-xl">
          {navLinks.map((link, idx) => (
            <NavLink
              key={idx}
              to={link.path}
              onClick={() => setIsMobileMenuOpen(false)}
              className={({ isActive }) => `
                flex items-center gap-3 px-3 py-2.5 rounded-lg text-sm font-medium transition-colors
                ${isActive ? 'bg-slate-800 text-white' : 'text-slate-300 hover:bg-slate-800/50'}
              `}
            >
              <span className="opacity-80">{link.icon}</span>
              <span>{link.label}</span>
            </NavLink>
          ))}
        </div>
      )}
    </nav>
  );
}
